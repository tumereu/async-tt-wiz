#!/usr/bin/env bash
# The merge gate: the only way master moves (.githooks/reference-transaction refuses every other update of it).
# Merges <branch> into master in a separate verify worktree, runs the checks below on that merge commit there, and only
# if all pass makes master point at exactly that commit. On a failure master is untouched and the log says what failed.
#   scripts/merge-gate.sh <branch or commit> [-m <merge message>] [--extra '<gradle tasks and options>']... [--light]
# Checks, cheapest first, stopping at the first failure (each a Gradle run through gradle-slot.sh, logged on its own):
#   jvm      the JVM suites of the modules the merge changes and of every module depending on them (the module graph is
#            read from verifyModuleBoundaries in build.gradle.kts; a change outside the modules and docs means all), the
#            engine's long random-game classes left out (scripts/full-verify.sh runs them)
#   extra    each --extra argument, as given (set work's own checks)
#   android  :androidApp:compileDebugAndroidTestKotlin, :androidApp:testDebugUnitTest (screenshots verify there)
#   web      :webApp:webDist, the deployable web client
#   e2e      the e2e smoke set (E2E_SMOKE below) plus the e2e test classes the merge adds or changes
# A conflict only in gallery.tsv (branches append rows there) is resolved by keeping both sides' rows ordered by number
# (scripts/lib/gallery-merge.py), unless both sides used one number; one only in docs/backlog.md by dropping what either
# side deleted; one only on the parser's VERSION line (OracleParser.kt; lanes bump it) by taking the higher plus one; one
# only in the parser's rule lists (Sentences.kt, Phrases.kt; lanes add rules at the same spot) by keeping what both sides
# added, if neither changed or deleted a line there. Conflicts in several of these files are resolved together.
# A conflict only in the generated test-card fixture (tests/fixtures/card-catalog/AllPrintings.json; branches add e2e test
# cards, which renumbers it), alone or with one on the VERSION line, is resolved by taking master's and recording it again
# from the merge's test cards (a Gradle run in the verify worktree before the checks), unless the branch changed one of
# its hand-edited sets (scripts/lib/test-card-fixture.py). When recording fails it stays a conflict (exit 4).
# A merge that changes only documentation (docs/, release/notes/, *.md) runs only checkFeatureCatalog.
# --light (set work's chunk merges, owner 2026-11-23: a chunk adds cards, the app's 30 minutes of checks after each one
# are too slow): only the --extra checks run, no jvm, android, web or e2e stage; the set's close merges with the full
# gate, which runs them all on everything the chunks brought.
# One gate at a time: it holds the merge lock ($ATW_LOCKS/master-merge.lock) from merging to moving master. If the
# checkout that has master checked out has local changes in the merge's way, it retries for 30 minutes.
# The merge train (owner 2026-12-22: with seven lanes merging, gates waited 30-90 minutes for the lock to run 12-20
# minutes of checks): a gate queues its request ($ATW_LOCKS/merge-queue) before it waits for the lock, and the gate that
# takes the lock serves its own request and every other one queued from this repository at once (unless its own is in
# master already or conflicts with it: then it ends at once and the next gate serves them). It merges them one after
# another (each its own merge commit; one that conflicts with those before it goes back to the queue to run alone), runs
# once what each one's own merge calls for (the checks above, each distinct --extra once: one full gate among them
# brings the jvm, android, web and e2e stages), and if all pass moves master to the last merge and writes each
# request's result into the queue. A gate whose request another one served prints the lines written for it and
# exits with its result, as if it had run alone. When the checks fail together and the failure points at one request (see
# culprit), the others are merged and checked again without it, and it runs alone. When it doesn't, each request runs
# alone, as before the train: the serving gate's own at once, every other one by its own gate. A request whose gate stops
# (TaskStop, Ctrl-C, a timeout) before master moves never lands, as before the train: the others are merged and checked
# again without it.
# A gate killed while serving leaves the requests to their own gates, which wait on for the lock (the killed gate's
# builds hold it until they end). Copies of this script from before the train only take the lock, and work alongside.
# Environment: ATW_GATE_WORKTREE (default ~/projects/atw-wt/merge-gate-<repository folder>), ATW_GATE_LOGS (default
# ~/projects/atw-cache/merge-gate; one folder per run), ATW_LOCKS (default ~/projects/atw-cache/locks), ATW_GRADLE_SLOT
# (default arcanum-tools/set-work/bin/gradle-slot.sh: the machine-wide build slots).
# After moving master it pushes master to origin (never forced; a failed push is reported, master stays moved).
# Exit 0 merged (or already in master); 2 usage or setup; 3 master or its checkout not ready; 4 conflict with master;
# 5 a check failed. Its tests: scripts/merge-gate-test.sh.
set -u
gate_lib=$(cd "$(dirname "$0")" && pwd)/lib # this copy's helpers, whatever the merge's tree holds
usage() { sed -n '2,/^set -u/p' "$0" | sed '$d; s/^# \{0,1\}//' >&2; exit 2; }

# The e2e smoke set: the core loop, a combat with its close animation (CMB-001), undo, the catch-up and the rewind on
# return, and the web client (WebGameFlowTest: a game's turns in the browser against a phone).
E2E_SMOKE=(
    org.asyncttwiz.e2e.CoreLoopTest
    org.asyncttwiz.e2e.CombatAnimationTest
    org.asyncttwiz.e2e.QuickUndoTest
    org.asyncttwiz.e2e.CatchUpPlaybackTest
    org.asyncttwiz.e2e.RewindOnReturnTest
    org.asyncttwiz.e2e.WebSmokeTest
    org.asyncttwiz.e2e.WebGameFlowTest
)
# Each module's JVM suite; modules without one are covered by the android, web and e2e checks.
declare -A SUITE=(
    [:core]=:core:jvmTest [:protocol]=:protocol:jvmTest [:client-storage]=:client-storage:test
    [:automatum]=:automatum:jvmTest [:catalog]=:catalog:jvmTest [:server]=:server:test
    [:arcanum-api]=:arcanum-api:jvmTest [:arcanum-parser]=:arcanum-parser:jvmTest
    [:arcanum-engine]=:arcanum-engine:jvmTest [:arcanum-tools]=:arcanum-tools:test
    [:app-engine]=:app-engine:test [:app-ui]=:app-ui:test
)

tip=; message=; extras=(); light=
while [ $# -gt 0 ]; do
    case $1 in
        -m|--message) [ $# -ge 2 ] || usage; message=$2; shift 2 ;;
        --extra) [ $# -ge 2 ] || usage; extras+=("$2"); shift 2 ;;
        --light) light=1; shift ;;
        -h|--help|-*) usage ;;
        *) [ -z "$tip" ] || usage; tip=$1; shift ;;
    esac
done
[ -n "$tip" ] || usage

common=$(git rev-parse --path-format=absolute --git-common-dir) || exit 2
main=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
tip_sha=$(git rev-parse -q --verify "$tip^{commit}") || { echo "merge-gate: no branch or commit '$tip'" >&2; exit 2; }
if git show-ref -q --verify "refs/heads/$tip"; then label="Merge branch '$tip'"; else label="Merge $(git rev-parse --short "$tip_sha")"; fi
[ -n "$message" ] && label=$message
wt=${ATW_GATE_WORKTREE:-$HOME/projects/atw-wt/merge-gate-$(basename "$main")}
locks=${ATW_LOCKS:-$HOME/projects/atw-cache/locks}
slug=$(printf '%s' "$tip" | tr -c 'A-Za-z0-9._-' '-')
run=${ATW_GATE_LOGS:-$HOME/projects/atw-cache/merge-gate}/$(date +%Y%m%d-%H%M%S)-$slug
mkdir -p "$run" "$locks" || exit 2
log=$run/gate.log
# The gate.log of each request this gate serves, its own first: what it says goes to all of them.
L=("$log")
say() { echo "merge-gate: $*" | tee -a "${L[@]}"; }
tell() { # tell <the request's place in L> <line>: a line for that request's gate only
    if [ "$1" = 0 ]; then echo "merge-gate: $2" | tee -a "$log"; else echo "merge-gate: $2" >>"${L[$1]}"; fi
}
begin=$SECONDS

exec 7>"$locks/master-merge.lock" || exit 2
say "waiting for the merge lock ($locks/master-merge.lock)"
shown=$(wc -l <"$log")
# The request, queued for whichever gate takes the lock first: a folder of plain files, written beside the queue and
# moved in whole. This gate holds the lock on its alive file while it runs: a request whose alive file is free has no
# gate waiting for it any more.
queue=$locks/merge-queue
req=$queue/$(date +%Y%m%d-%H%M%S-%N)-$$
new=$queue/.${req##*/}
{ mkdir -p "$new" && exec 6>"$new/alive" && flock -n 6; } || exit 2
printf '%s\n' "$tip_sha" >"$new/tip"
printf '%s\n' "$tip" >"$new/name"
printf '%s\n' "$label" >"$new/label"
printf '%s\n' "$common" >"$new/repository"
printf '%s\n' "$log" >"$new/log"
date +%s >"$new/start"
[ -z "$light" ] || : >"$new/light"
[ ${#extras[@]} = 0 ] || printf '%s\n' "${extras[@]}" >"$new/extras"
# --light without --extra fails unless the merge is documentation only: such a request runs alone, as before the train.
[ -z "$light" ] || [ ${#extras[@]} -gt 0 ] || : >"$new/alone"
serving=; claimed=()
# The Kotlin daemon this gate's builds started, by its pid: the one whose own arguments name this gate's verify worktree
# (see stage), so never a worker's, or that of a gate with another worktree.
gate_daemon() {
    local p
    for p in $(pgrep -f -- '^[^ ]*/java .*-Datw.kotlin.daemon=merge-gate .*KotlinCompileDaemon'); do
        tr '\0' '\n' 2>/dev/null <"/proc/$p/cmdline" | grep -qxF -- "-Datw.kotlin.daemon.worktree=$wt" && echo "$p"
    done
}
finish() { # on every exit: the request leaves the queue; a serving gate hands back the requests it took and didn't finish
    local dir
    for dir in "${claimed[@]}"; do [ -e "$dir/result" ] || rm -f "$dir/claim"; done
    rm -rf "$req"
    # The gate's own Kotlin daemon (see stage) holds its 5 GB heap until it idles out; left running beside the workers'
    # builds it filled the build slice's memory cap and stalled every build for an hour (2026-11-24), so it stops with
    # the gate.
    [ -z "$serving" ] || gate_daemon | xargs -r kill
}
trap finish EXIT
mv "$new" "$req" || { rm -rf "$new"; exit 2; }

flush() { # onto this gate's output: the lines a gate serving its request wrote to its log since the last look
    local lines; lines=$(wc -l <"$log")
    [ "$lines" -le "$shown" ] || sed -n "$((shown + 1)),${lines}p" "$log"
    shown=$lines
}
answered() { # when another gate has served the request: its lines, and its result as this gate's exit code
    [ -e "$req/result" ] || return 1
    flush
    local rc; rc=$(sed -n 's/^rc=//p' "$req/result")
    exit "${rc:-2}"
}
waiting() { # waiting <queued request's folder>: its gate is still there (it holds the lock on the folder's alive file)
    [ -d "$1" ] && ! flock -n "$1/alive" true 2>/dev/null
}
orphaned() { # when the gate serving the request has stopped without its result (killed): this gate runs it itself, once it
    # has the lock (the stopped gate's builds can hold the lock until they end)
    local server its
    read -r server its 2>/dev/null <"$req/claim" || return 0
    ! waiting "$its" && [ ! -e "$req/result" ] || return 0
    rm -f "$req/claim"
    say "the gate serving this request (pid $server) stopped before its end: this gate runs it itself"
    shown=$(wc -l <"$log")
}
take() { # waits for the merge lock; with it this gate serves its own request, and the others queued that can go with it
    until flock -w 10 7; do
        answered
        flush
        orphaned
    done
    answered
    flush
    orphaned
    serving=1
    rm -f "$req/claim"
    base=$(git rev-parse refs/heads/master)
    if git merge-base --is-ancestor "$tip_sha" "$base"; then say "$tip is already in master"; exit 0; fi
}
take

fresh() { # the verify worktree at master: detached, kept between runs (its build outputs make the next run incremental)
    git worktree prune
    if [ ! -e "$wt/.git" ]; then
        say "creating the verify worktree $wt"
        git worktree add -q --detach "$wt" "$base" >>"$log" 2>&1 || { say "could not create $wt"; exit 2; }
    else
        [ "$(git -C "$wt" rev-parse --path-format=absolute --git-common-dir 2>/dev/null)" = "$common" ] ||
            { say "$wt is not a worktree of this repository (set ATW_GATE_WORKTREE)"; exit 2; }
        git -C "$wt" merge --abort >/dev/null 2>&1
        { git -C "$wt" reset -q --hard && git -C "$wt" clean -qfd && git -C "$wt" checkout -q --detach "$base"; } >>"$log" 2>&1 ||
            { say "could not reset $wt to master"; exit 2; }
    fi
}
gallery=androidApp/src/test/screenshots/gallery.tsv
backlog=docs/backlog.md
parser=arcanum-parser/src/commonMain/kotlin/arcanum/parser/OracleParser.kt
sentences=${parser%/*}/Sentences.kt
phrases=${parser%/*}/Phrases.kt
fixture=tests/fixtures/card-catalog/AllPrintings.json
# Branches add gallery rows at the end, so they clash there; both sides' rows are kept, ordered by number, unless both
# used one number (a person picks then). Branches delete the backlog items they built, so neighbouring deletions clash; a
# line either side deleted goes, one either side added stays. Lanes bump the parser's VERSION, so they clash on that line:
# when it is the file's only conflict, VERSION becomes the higher of the two plus one (scripts/lib/version-merge.py). Set
# lanes add their rules at the same spot of the parser's long lists: when neither side changed or deleted a line there,
# both additions are kept, master's (and those of the merges before this one) first (scripts/lib/additions-merge.py). The
# first rule that reads a sentence wins, so that order can be wrong: the parser suites, which run on the merge, show it.
# The test-card fixture is generated from the e2e tests' TestCards, and cards are renumbered when one is added: master's
# copy is taken (scripts/lib/test-card-fixture.py) and recorded again, last, as that compiles the merge. Only alone or
# beside the parser's VERSION: with any other file the merge is left for a person.
# A conflict in any other file (or anything else in these) leaves the merge for a person.
resolved() {
    local file files how line lines=() record=
    files=$(git -C "$wt" diff --name-only --diff-filter=U)
    for file in $files; do
        case $file in "$gallery"|"$backlog"|"$parser"|"$sentences"|"$phrases") ;; "$fixture") record=1 ;; *) return 1 ;; esac
    done
    if [ -n "$record" ]; then
        for file in $files; do case $file in "$fixture"|"$parser") ;; *) return 1 ;; esac; done
    fi
    for file in $files; do
        [ "$file" != "$fixture" ] || continue
        case $file in
            "$gallery") python3 "$wt/scripts/lib/gallery-merge.py" "$wt/$gallery" 2>>"$log" || return 1
                how="both sides' rows kept, ordered by number" ;;
            "$backlog") git -C "$wt" checkout -q --conflict=diff3 -- "$backlog" &&
                python3 "$wt/scripts/lib/backlog-merge.py" "$wt/$backlog" 2>>"$log" || return 1
                how="both sides' built items gone, new items kept" ;;
            "$parser") how=$(python3 "$gate_lib/version-merge.py" "$wt/$parser" 2>>"$log") || return 1 ;;
            *) how=$(python3 "$gate_lib/additions-merge.py" "$wt/$file" 2>>"$log") || return 1 ;;
        esac
        git -C "$wt" add "$file" || return 1
        lines+=("resolved $file: $how")
    done
    if [ -n "$record" ]; then
        how=$(cd "$wt" && python3 "$gate_lib/test-card-fixture.py" ours 2>&1) || { say "$how"; return 1; }
        # --rerun: Gradle doesn't know that the test writes the file, so after an earlier recording from the same master
        # and cards it would call the task up to date and leave master's copy. Staged even when recording failed, or
        # aborting the merge would refuse to touch it.
        stage fixture :androidApp:testDebugUnitTest --rerun -PtestCards=record --tests '*TestCardsFixtureTest*'
        how=$?
        git -C "$wt" add "$fixture" || return 1
        [ $how = 0 ] || { say "recording the test-card fixture again after a conflict with master failed (see $broke)"; return 1; }
        lines+=("Re-recorded the test-card fixture after a conflict with master")
    fi
    for line in "${lines[@]}"; do say "$line"; done # not before every file is: a merge left for a person has none resolved
}
# Both sides raising the parser's VERSION to one number merge without a conflict: it is raised past both
# (scripts/lib/version-both.py), the merge commit amended.
versions() {
    local how
    how=$(python3 "$gate_lib/version-both.py" "$wt" 2>>"$log") || { say "checking the parser's VERSION after the merge failed (see $log)"; return 0; }
    [ -z "$how" ] || say "raised the parser's VERSION, both sides had the same: $how"
}
merged() { # merged <commit> <message>: the commit merged onto the verify worktree's HEAD; after a conflict the worktree
    # is back where it was, $conflicts names the files and $clash says why gallery.tsv's rows couldn't be kept
    conflicts=; clash=
    # diff3: additions-merge.py needs the base part in the markers. Asking for it afterwards (git checkout
    # --conflict=diff3) merges the file again with another diff algorithm, which can cut the conflicts elsewhere.
    git -C "$wt" -c merge.conflictStyle=diff3 merge -q --no-ff --no-edit -m "$2" "$1" >>"$log" 2>&1 && { versions; return 0; }
    conflicts=$(git -C "$wt" diff --name-only --diff-filter=U | tr '\n' ' ')
    { resolved && git -C "$wt" commit -q --no-edit >>"$log" 2>&1; } && { versions; return 0; }
    clash=$(tail -1 "$log" | grep '^gallery.tsv:')
    git -C "$wt" merge --abort >/dev/null 2>&1
    return 1
}
own() { # this gate's own merge onto master in a fresh verify worktree, or exit 4
    fresh
    merged "$tip_sha" "$label" && return 0
    say "conflict with master in: $conflicts"
    [ -z "$clash" ] || say "$clash"
    say "master untouched: merge master into $tip, resolve, and run the gate again"
    exit 4
}
answer() { # answer <queued request> <exit code>: its gate shows its log's new lines and exits with the code
    { printf 'rc=%s\nmaster=%s\n' "$2" "$(git rev-parse refs/heads/master)" >"$1/.result" && mv "$1/.result" "$1/result"; } 2>/dev/null
}

back() { { : >"$1/alone"; rm -f "$1/claim"; } 2>/dev/null; } # back <queued request>: to the queue, to run alone

# The requests served: B their queue folders (this gate's own first), C the merge commits from master on (C[i+1] is
# B[i]'s merge), L their logs. What each one asks is read from its folder once, when it is picked up, into these maps by
# folder: its gate can stop later and take the folder with it.
declare -A tip_of msg_of log_of start_of extras_of light_of
tip_of[$req]=$tip_sha msg_of[$req]=$label log_of[$req]=$log light_of[$req]=$light
extras_of[$req]=$(printf '%s\n' "${extras[@]}")
pickup() { # the other requests queued from this repository, into B (none when this one runs alone)
    local dir
    [ ! -e "$req/alone" ] || return 0
    for dir in "$queue"/*/; do
        dir=${dir%/}
        [ -d "$dir" ] && [ "$dir" != "$req" ] || continue
        waiting "$dir" || { rm -rf "$dir"; continue; } # its gate has stopped
        [ ! -e "$dir/result" ] && [ ! -e "$dir/alone" ] && [ "$(cat "$dir/repository" 2>/dev/null)" = "$common" ] || continue
        { printf '%s %s\n' $$ "$req" >"$dir/.claim" && mv "$dir/.claim" "$dir/claim"; } 2>/dev/null || continue
        claimed+=("$dir")
        { tip_of[$dir]=$(cat "$dir/tip") msg_of[$dir]=$(cat "$dir/label") log_of[$dir]=$(cat "$dir/log")
          start_of[$dir]=$(cat "$dir/start") extras_of[$dir]=$(cat "$dir/extras") light_of[$dir]=$([ -e "$dir/light" ] && echo 1); } 2>/dev/null
        # One whose gate stopped while it was read is left out.
        [ -n "${tip_of[$dir]}" ] && [ -n "${msg_of[$dir]}" ] && [ -n "${log_of[$dir]}" ] && [ -n "${start_of[$dir]}" ] &&
            waiting "$dir" || continue
        if git merge-base --is-ancestor "${tip_of[$dir]}" "$base"; then
            echo "merge-gate: $(cat "$dir/name" 2>/dev/null) is already in master" >>"${log_of[$dir]}"
            answer "$dir" 0
        else
            B+=("$dir")
        fi
    done
}
logs() { local dir; L=(); for dir in "${B[@]}"; do L+=("${log_of[$dir]}"); done; }
join() { # the others in B merged in turn onto this gate's own merge; one that conflicts goes back to the queue, to run alone
    local dir rest=("${B[@]:1}")
    B=("$req") C=("$base" "$(git -C "$wt" rev-parse HEAD)")
    for dir in "${rest[@]}"; do
        if merged "${tip_of[$dir]}" "${msg_of[$dir]}"; then
            B+=("$dir") C+=("$(git -C "$wt" rev-parse HEAD)")
        else
            say "${msg_of[$dir]} conflicts with master and the merges before it (in: ${conflicts% }): back to the queue, to run alone"
            back "$dir"
        fi
    done
    logs
    merge=${C[-1]}
}
testing() { # the merges being tested
    local i last=$((${#B[@]} - 1))
    [ $last = 0 ] || say "the gate of pid $$ serves the ${#B[@]} requests that were waiting for the lock: merged one after another, each its own merge commit, then checked together"
    for i in "${!B[@]}"; do
        say "testing ${msg_of[${B[$i]}]}: $(git rev-parse --short "${C[$i]}") + $(git rev-parse --short "${tip_of[${B[$i]}]}") = $(git rev-parse --short "${C[$((i + 1))]}")$([ "$i" = $last ] && echo " in $wt")"
    done
    say "logs: $run"
}

# Which modules a merge changes, and every module depending on them.
graph_of() { # graph_of <changed paths...>: DOCS when they are documentation only, else the modules
    python3 - "$wt/build.gradle.kts" "$@" <<'PY'
import re, sys
text = open(sys.argv[1]).read()
block = text[text.index('tasks.register("verifyModuleBoundaries")'):]
block = block[:block.index("subprojects.forEach")]
# Both maps (dependencies, and those allowed only in tests): a test-only dependency's change reaches those tests too.
deps = {}
for module, items in re.findall(r'"(:[^"]+)" to (?:setOf\(([^)]*)\)|emptySet\(\))', block):
    deps.setdefault(module, set()).update(re.findall(r'"(:[^"]+)"', items))
modules = set(deps) | {d for ds in deps.values() for d in ds}
dirs = sorted(((m[1:].replace(":", "/") + "/", m) for m in modules), key=lambda p: -len(p[0]))
docs = lambda p: p.startswith(("docs/", "release/notes/")) or p.endswith(".md")
touched, everything, onlydocs = set(), False, True
for path in sys.argv[2:]:
    if docs(path):
        continue
    onlydocs = False
    owner = next((m for d, m in dirs if path.startswith(d)), None)
    if owner is None:
        everything = True
    else:
        touched.add(owner)
if onlydocs:
    print("DOCS")
    sys.exit()
affected = set(modules) if everything else set(touched)
while True:
    more = {m for m, ds in deps.items() if ds & affected} - affected
    if not more:
        break
    affected |= more
print(" ".join(sorted(affected)))
PY
}

slot=${ATW_GRADLE_SLOT:-$wt/arcanum-tools/set-work/bin/gradle-slot.sh}
n=0
broke= # the log of the stage that failed last
# Over a long gate the gate's own Kotlin daemon can outgrow its heap and spend its time collecting garbage: a
# compile hung on it for 1h40m, another failed "GC overhead limit exceeded" (2026-12-15, three set lanes at once);
# 5 GB ran out compiling the whole parser and engine test suites while set lanes built (2026-12-22), so 7 GB.
gate_daemon_bloated() { # resident past 8 GB: the 7 GB heap full, plus the JVM's own memory
    local p kb
    for p in $(gate_daemon); do
        kb=$(ps -o rss= -p "$p" 2>/dev/null) && [ "${kb:-0}" -gt 8388608 ] && return 0
    done
    return 1
}
# A stage that compiles another target set (the Wasm compiles after the JVM suites) in the daemon of the stage before starts
# with that one's heap still full and outgrew the 7 GB: 20-30 minutes lost per light gate, or killed by the kernel
# (2026-12-28). So every build of the gate starts with a fresh daemon.
stop_daemon() { # stops the gate's own Kotlin daemon, if there is one, says so, and waits for its memory to be free
    local p kb i
    for p in $(gate_daemon); do
        kb=$(ps -o rss= -p "$p" 2>/dev/null) || continue
        kill "$p" 2>/dev/null || continue
        for ((i = 0; i < 30; i++)); do kill -0 "$p" 2>/dev/null || break; sleep 1; done
        ! kill -0 "$p" 2>/dev/null || kill -9 "$p" 2>/dev/null # full of garbage collection, it may not get to stopping
        say "[$name] stopped the gate's Kotlin daemon of the build before (pid $p, $((kb / 1024)) MB resident): this build starts with a fresh heap"
    done
}
run_slot() { # run_slot <gradle arguments...>: the stage's build, into $out, with a fresh Kotlin daemon; one that
    # stays bloated for 3 minutes is stopped, so the build fails like a killed daemon and gets the out-of-memory retry
    # instead of hanging
    stop_daemon
    (cd "$wt" && "$slot" "$@") >"$out" 2>&1 &
    local pid=$! hot=0
    while kill -0 "$pid" 2>/dev/null; do
        sleep 10
        if gate_daemon_bloated; then hot=$((hot + 1)); else hot=0; fi
        if [ $hot -ge 18 ]; then
            say "[$name] the gate's Kotlin daemon has been past its heap for 3 minutes: stopping it"
            gate_daemon | xargs -r kill
            hot=0
        fi
    done
    wait "$pid"
}
lost() { # lost <log>: the build lost the Kotlin daemon, in its last run (gradle-slot.sh runs it once more by itself)
    awk '/^gradle-slot: .*running once more/ {lost = 0} /Connection to the Kotlin daemon has been unexpectedly lost/ {lost = 1}
        END {exit !lost}' "$1"
}
stage() { # stage <name> <gradle arguments...>: fails (after saying why) when the build fails
    local name=$1; shift
    n=$((n + 1))
    local out=$run/$n-$name.log t0=$SECONDS rc
    say "[$name] gradle $*"
    # The gate compiles with a Kotlin daemon of its own: sharing the machine's daemon with workers' builds ran it out of
    # memory on the web build (2026-11-19), a failure that says nothing about the branch.
    set -- "-Pkotlin.daemon.jvmargs=-Xmx7g -Datw.kotlin.daemon=merge-gate -Datw.kotlin.daemon.worktree=$wt" "$@"
    run_slot "$@"
    rc=$?
    # A Kotlin daemon killed mid-compile (the build slice's memory cap) makes the plugin fall back to compiling without
    # it, and that compile can succeed with no classes at all: the test task after it then runs no tests and the build
    # still passes (2026-12-24). So a run whose log says so runs once more, with the Kotlin caches and compiled classes
    # cleared (or the empty output counts as up to date); losing the daemon again fails the stage.
    if lost "$out"; then
        say "[$name] the Kotlin daemon was lost mid-compile after $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s (its fallback compile can leave no classes and run no tests): clearing build/kotlin and build/classes and running the stage once more"
        mv "$out" "$out.daemon-lost"
        stop_daemon # before its files are cleared
        find "$wt" \( -path '*/build/kotlin' -o -path '*/build/classes' \) -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        run_slot "$@"
        rc=$?
        if lost "$out"; then
            say "[$name] the Kotlin daemon was lost mid-compile again: failing the stage, as its tests may not have run"
            [ $rc != 0 ] || rc=1
        fi
    fi
    # The kept worktree's Kotlin incremental caches can go stale after a large merge ("Incremental compilation failed");
    # that says nothing about the branch, so the caches are cleared and the stage runs once more, its time included.
    if [ $rc != 0 ] && grep -q 'Incremental compilation failed' "$out"; then
        say "[$name] stale Kotlin build cache after $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s: clearing build/kotlin and running the stage once more"
        mv "$out" "$out.stale-cache"
        find "$wt" -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        run_slot "$@"
        rc=$?
    fi
    # The kept worktree's androidApp can compile against stale app-ui output: "Unresolved reference" in its generated
    # sources to app-ui classes that are there (2026-12-17, twice; clearing build/kotlin or the generated sources alone
    # didn't help), so both modules' build folders are cleared and the stage runs once more, its time included.
    if [ $rc != 0 ] && grep -q "^e: file://$wt/androidApp/build/generated/.*Unresolved reference" "$out"; then
        say "[$name] androidApp compiled against stale app-ui output after $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s: clearing app-ui/build and androidApp/build and running the stage once more"
        mv "$out" "$out.stale-app-ui"
        rm -rf "$wt/app-ui/build" "$wt/androidApp/build"
        run_slot "$@"
        rc=$?
    fi
    # Also after a stale-cache rerun: that rerun can be the one that runs out of memory (2026-12-15).
    if [ $rc != 0 ] && { [ $rc = 137 ] || [ $rc = 143 ] ||
        grep -q -e 'Not enough memory to run compilation' -e 'Gradle build daemon disappeared unexpectedly' -e 'java.lang.OutOfMemoryError' "$out"; }; then
        # The compiler or the Gradle daemon ran out of memory or was killed (the machine busy with other builds): one more
        # run, its time included.
        say "[$name] the build ran out of memory or its daemon was killed after $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s: running the stage once more"
        mv "$out" "$out.out-of-memory"
        stop_daemon # before its files are cleared
        # A compile killed halfway leaves the incremental caches broken: the retry then fails on "Unresolved reference"s
        # to classes that are there (2026-11-24), so they're cleared too.
        find "$wt" -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        run_slot "$@"
        rc=$?
    elif [ $rc != 0 ] && grep -q -e 'Timeout waiting to lock artifact cache' -e 'Timeout waiting to lock cache directory' \
        -e 'Timeout waiting to lock file hash cache' "$out"; then
        # Another build (a worker's, through a long test run) held Gradle's shared cache lock past Gradle's own wait
        # (2026-11-25, three times in a row): that says nothing about the branch, so the stage runs again every 2 minutes
        # while the lock stays taken, up to 30 minutes, its time included.
        local tries=0 owner
        while [ $rc != 0 ] && [ $tries -lt 15 ] && grep -q -e 'Timeout waiting to lock artifact cache' \
            -e 'Timeout waiting to lock cache directory' -e 'Timeout waiting to lock file hash cache' "$out"; do
            tries=$((tries + 1))
            owner=$(sed -n 's/^ *Owner PID: \([0-9]*\).*/\1/p' "$out" | head -1)
            say "[$name] Gradle's shared cache was locked by another build (pid ${owner:-?}) after $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s: running the stage again in 2 minutes (try $tries)"
            mv "$out" "$out.cache-locked-$tries"
            sleep 120
            run_slot "$@"
            rc=$?
        done
    fi
    local waited; waited=$(sed -n 's/^gradle-slot: waited \([0-9]*\)s.*/\1/p' "$out" | head -1)
    say "[$name] $([ $rc = 0 ] && echo passed || echo "FAILED (exit $rc)") in $(( (SECONDS - t0) / 60 ))m $(( (SECONDS - t0) % 60 ))s${waited:+ (${waited}s of it waiting for a build slot)}"
    [ $rc = 0 ] && return 0
    broke=$out
    {
        echo "---- $out (failed tests and Gradle's reason; the whole log is there)"
        grep -E ' FAILED$|^e: ' "$out" | grep -v '^> Task' | head -40
        sed -n '/^\* What went wrong:/,/^\* Try:/p' "$out" | head -30
        [ "$name" = e2e ] && echo "e2e failure screens and app logs: $wt/e2e/build/e2e/failures/"
    } | tee -a "${L[@]}"
    return 1
}
checks() { # what the merges call for: each request's checks as chosen for its own merge (see the top), each stage once;
    # fails at the first failing stage
    local i dir graph whose docs= full= modules= x m path class
    local -a changed mine xs=() touched=() suites=() e2e=("${E2E_SMOKE[@]}") args=()
    local -A have=()
    for i in "${!B[@]}"; do
        dir=${B[$i]}
        mapfile -t changed < <(git diff --name-only "${C[$i]}" "${C[$((i + 1))]}")
        graph=$(graph_of "${changed[@]}") || { say "could not read the module graph from build.gradle.kts"; exit 2; }
        whose=; [ ${#B[@]} = 1 ] || whose="${msg_of[$dir]}: "
        mine=(); [ -z "${extras_of[$dir]}" ] || mapfile -t mine <<<"${extras_of[$dir]}"
        if [ "$graph" = DOCS ]; then
            say "${whose}documentation only: the catalog check"
            docs=1
            continue
        elif [ -n "${light_of[$dir]}" ]; then
            [ ${#mine[@]} -gt 0 ] || { say "--light needs at least one --extra check"; exit 2; }
            say "${whose}light (a set's chunk): only the given checks; the set's close runs the full gate"
        else
            say "${whose}changed modules and their dependents: ${graph:-none}"
            full=1 modules="$modules $graph"
            touched+=("${changed[@]}")
        fi
        for x in "${mine[@]}"; do [ -n "${have[$x]:-}" ] || { have[$x]=1; xs+=("$x"); }; done
    done
    [ -z "$docs" ] || stage catalog checkFeatureCatalog || return 1
    if [ -n "$full" ]; then
        # shellcheck disable=SC2086 # the modules, one word each
        for m in $(printf '%s\n' $modules | LC_ALL=C sort -u); do [ -z "${SUITE[$m]:-}" ] || suites+=("${SUITE[$m]}"); done
        [ ${#suites[@]} = 0 ] || stage jvm -Parcanum.skipLongTests=true "${suites[@]}" || return 1
    fi
    for x in "${xs[@]}"; do
        # shellcheck disable=SC2086 # one --extra holds several Gradle words
        stage extra $x || return 1
    done
    [ -n "$full" ] || return 0
    stage android :androidApp:compileDebugAndroidTestKotlin :androidApp:testDebugUnitTest || return 1
    stage web :webApp:webDist || return 1
    for path in "${touched[@]}"; do
        [[ $path == e2e/src/test/kotlin/*Test.kt && -f $wt/$path ]] || continue
        class=${path#e2e/src/test/kotlin/}; class=${class%.kt}; class=${class//\//.}
        [[ " ${e2e[*]} " == *" $class "* ]] || e2e+=("$class")
    done
    for class in "${e2e[@]}"; do args+=(--tests "$class"); done
    stage e2e :e2e:test "${args[@]}"
}
failed() { # this gate's own merge failed a check
    say "master untouched ($(git rev-parse --short "$base")); the merge stays checked out in $wt for a look"
    say "total $(( (SECONDS - begin) / 60 ))m $(( (SECONDS - begin) % 60 ))s"
    exit 5
}
# Which request broke the checks they all failed together: the only one whose own merge changes a file the failure names,
# by a failed test (its file, or the one it tests), a compile error or a check of the repository's own; its place in B and
# those files. Fails when that can't be told, or more than one could be it (scripts/lib/train-culprit.py). It is a guess:
# about one failure in five names such a file at all, most are old tests that none of the merges changed. A wrong guess
# costs one more run and merges nothing untested, as the others and the one left out all still have to pass.
culprit() {
    local i
    for i in "${!B[@]}"; do git diff --name-only "${C[$i]}" "${C[$((i + 1))]}" | sed "s/^/$i /"; done |
        python3 "$gate_lib/train-culprit.py" "$broke" "$wt" 2>>"$log"
}
aside() { # this gate's own request broke the checks: the lock goes to the others' gates, one of which serves the rest of
    # them together, and this gate waits for it again, to run alone
    local dir
    for dir in "${claimed[@]}"; do rm -f "$dir/claim"; done
    : >"$req/alone"
    claimed=() B=("$req")
    logs
    serving=
    shown=$(wc -l <"$log")
    flock -u 7
    sleep 2 # those waiting for the lock get it first
    take
}

# Every check passed: master moves to exactly the tested commit, through the checkout that has master checked out (so
# its files follow), or directly when none has. Not while the gate of a request in the batch has stopped (TaskStop,
# Ctrl-C, a timeout): its merge must not land, as before the train (9).
advance() {
    local holder dir what=$label
    [ ${#B[@]} = 1 ] || what="$label and $((${#B[@]} - 1)) more"
    for _ in $(seq 1 60); do
        for dir in "${B[@]:1}"; do waiting "$dir" || return 9; done
        if [ "$(git rev-parse refs/heads/master)" != "$base" ]; then
            say "master moved during the checks without the gate (now $(git rev-parse --short refs/heads/master)): nothing merged; run the gate again"
            return 3
        fi
        holder=$(git worktree list --porcelain | awk '/^worktree /{w=substr($0, 10)} $0 == "branch refs/heads/master" {print w}')
        if [ -z "$holder" ]; then
            ATW_MERGE_GATE_SHA=$merge git update-ref -m "merge-gate: $what" refs/heads/master "$merge" "$base" >>"$log" 2>&1 && return 0
        elif [ ! -e "$(git -C "$holder" rev-parse --git-path MERGE_HEAD)" ] &&
             ATW_MERGE_GATE_SHA=$merge git -C "$holder" merge -q --ff-only "$merge" >>"$log" 2>&1; then
            return 0
        fi
        say "the checkout of master (${holder:-none}) is not ready (a merge in progress, or local changes in the merge's way); retrying in 30 s"
        sleep 30
    done
    [ "$(git rev-parse refs/heads/master)" = "$merge" ] && return 0
    say "gave up after 30 minutes: master untouched; the tested merge is $merge"
    return 3
}

own
B=("$req")
pickup
logs
join
testing
while :; do
    if checks; then
        advance
        rc=$?
        [ $rc = 0 ] && break
        if [ $rc = 3 ]; then
            for dir in "${B[@]:1}"; do answer "$dir" 3; done
            exit 3
        fi
        # 9: the stopped gates' merges are left out; the others are merged again without them and checked again.
        kept=("$req")
        for dir in "${B[@]:1}"; do
            if waiting "$dir"; then kept+=("$dir"); else say "${msg_of[$dir]} is left out: its gate has stopped; the others are merged again without it and checked again"; fi
        done
        B=("${kept[@]}")
    elif [ ${#B[@]} = 1 ]; then
        failed
    elif read -r at files < <(culprit); then
        say "the checks failed on the ${#B[@]} merges together, and only ${msg_of[${B[$at]}]} changes what failed ($files): the others are merged again without it and checked again, and it runs alone"
        if [ "$at" = 0 ]; then
            aside
        else
            back "${B[$at]}"
            unset "B[$at]"
            B=("${B[@]}")
        fi
    else
        # Which merge broke them is unknown: each request runs alone, as before the train.
        say "the checks failed on the ${#B[@]} merges together: each request runs alone now, as before the train, the serving gate's (pid $$) first, the others each by its own gate"
        for dir in "${B[@]:1}"; do back "$dir"; done
        B=("$req")
    fi
    logs
    own
    join
    testing
done
for i in "${!B[@]}"; do tell "$i" "master is now $(git rev-parse --short "$merge"): ${msg_of[${B[$i]}]}"; done
# Origin is the backup (AGENTS.md: push after every commit)
if git push --quiet origin refs/heads/master:refs/heads/master >>"$log" 2>&1; then
    say "pushed master to origin"
else
    say "pushing master to origin failed (see $log); push it by hand: git push origin master"
fi
for i in "${!B[@]}"; do
    [ "$i" = 0 ] && continue
    took=$(( $(date +%s) - ${start_of[${B[$i]}]} ))
    tell "$i" "total $((took / 60))m $((took % 60))s"
    answer "${B[$i]}" 0
done
tell 0 "total $(( (SECONDS - begin) / 60 ))m $(( (SECONDS - begin) % 60 ))s"
