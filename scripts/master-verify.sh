#!/usr/bin/env bash
# The rotating full run on master (owner, 2027-01-02). Set chunks and rules-fix lists merge with their own tests only
# (merge-to-master.sh); this runner watches origin/master, and once N such merges (merge commits of set/* branches) have
# landed since the last commit it tested, it tests the newest commit in its own worktree while merges go on. It never
# moves master, and sends nothing: whoever coordinates reads the result files and routes the failures.
#   setsid nohup scripts/master-verify.sh [--every N] [--from <commit>] [--once] >/dev/null 2>&1 &
#       --every N  a run every N set merges (default 4)
#       --from     where the first run's range starts when no green run is there yet (default: N set merges back)
#       --once     ends instead of waiting when no run is due
#   scripts/master-verify.sh --stop              stops the runner and its build; an unfinished run leaves no result
#   scripts/master-verify.sh --status            whether it runs, what it tests, and the newest result
#   scripts/master-verify.sh --covers <commit>   exit 0, naming the result, when a green run covers the commit (a set is
#                                                done once one covers its close), else 1
# A run, each stage a Gradle run through gradle-slot.sh, the later ones also when an earlier one failed:
#   arcanum  the whole API, parser and engine JVM suites with the long random games, the tools' tests, setSupport,
#            :automatum:jvmTest and :app-engine:test
#   android  :androidApp:testDebugUnitTest (EngineWorkCountTest is in it)
#   e2e      the merge gate's smoke set (scripts/lib/e2e-smoke.sh), which also builds the web client
# Kotlin/Wasm tests run only in a release's final check (scripts/full-verify.sh). Two whole androidApp suites can't run at
# once, so that merges don't wait for this one, the android stage first lets the full gates that are queued or running
# finish (an hour at most).
# Results: $ATW_MASTER_VERIFY (default ~/projects/atw-cache/master-verify): <time>-<commit>.txt per run (green or FAILED,
# the commit, the range since the last green run with its merges, the stages, and each failure with the first merge in the
# range that touched its area), running.txt while one runs, runner.log, and logs/<time>-<commit>/.
# One runner at a time on the machine. The first run starts at once. Its worktree ($ATW_MASTER_WORKTREE, default
# ~/projects/atw-wt/master-verify-<repository folder>) is kept between runs.
# Exit 0; 1 see --covers; 2 usage or setup; 3 another runner is there. Its tests: scripts/master-verify-test.sh.
set -u
usage() { sed -n '2,/^set -u/p' "$0" | sed '$d; s/^# \{0,1\}//' >&2; exit 2; }
lib=$(cd "$(dirname "$0")" && pwd)/lib
every=4 from= once= action=run covers=
while [ $# -gt 0 ]; do
    case $1 in
        --every) [[ ${2:-} =~ ^[1-9][0-9]*$ ]] || usage; every=$2; shift 2 ;;
        --from) [ $# -ge 2 ] || usage; from=$2; shift 2 ;;
        --covers) [ $# -ge 2 ] || usage; action=covers covers=$2; shift 2 ;;
        --once) once=1; shift ;;
        --stop|--status) action=${1#--}; shift ;;
        *) usage ;;
    esac
done
out=${ATW_MASTER_VERIFY:-$HOME/projects/atw-cache/master-verify}
locks=${ATW_LOCKS:-$HOME/projects/atw-cache/locks}
poll=${ATW_MASTER_POLL:-60}
mkdir -p "$out/logs" "$locks" || exit 2
results() { ls "$out" | grep -E '^[0-9]{8}-[0-9]{6}-[0-9a-f]+\.txt$' | sort -r; } # newest first
field() { sed -n "s/^$2: //p" "$out/$1" | head -1; } # field <result> <name>
runner() { ! flock -n "$locks/master-verify.lock" true && cat "$out/runner.pid" 2>/dev/null; } # the running runner's pid

case $action in
    covers)
        commit=$(git rev-parse -q --verify "$covers^{commit}") || { echo "master-verify: no commit '$covers'" >&2; exit 2; }
        for r in $(results); do
            [ "$(field "$r" result)" = green ] && git merge-base --is-ancestor "$commit" "$(field "$r" commit)" 2>/dev/null &&
                { echo "covered by the green run $out/$r"; exit 0; }
        done
        echo "no green run covers $(git rev-parse --short "$commit") yet"
        exit 1 ;;
    stop)
        pid=$(runner) || { echo "master-verify: not running"; exit 0; }
        kill "$pid" && until flock -w 60 "$locks/master-verify.lock" true; do echo "master-verify: waiting for $pid to stop"; done
        echo "master-verify: stopped"
        exit 0 ;;
    status)
        if pid=$(runner); then echo "running (pid $pid)"; else echo "not running"; fi
        cat "$out/running.txt" 2>/dev/null
        r=$(results | head -1)
        [ -z "$r" ] || { echo "newest result: $out/$r"; cat "$out/$r"; }
        exit 0 ;;
esac

common=$(git rev-parse --path-format=absolute --git-common-dir) || exit 2
main=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
wt=${ATW_MASTER_WORKTREE:-$HOME/projects/atw-wt/master-verify-$(basename "$main")}
[ -z "$from" ] || from=$(git rev-parse -q --verify "$from^{commit}") || { echo "master-verify: no such commit (--from)" >&2; exit 2; }
# shellcheck source=scripts/lib/e2e-smoke.sh
. "$lib/e2e-smoke.sh" || exit 2
exec 9>"$locks/master-verify.lock"
flock -n 9 || { echo "master-verify: already running (pid $(cat "$out/runner.pid" 2>/dev/null))" >&2; exit 3; }
echo $$ >"$out/runner.pid"
say() { echo "$(date '+%F %T') $*" | tee -a "$out/runner.log"; }
build=
finish() {
    [ -z "$build" ] || { kill "$build" 2>/dev/null; wait "$build" 2>/dev/null; } # gradle-slot.sh stops its build and frees the slot
    rm -f "$out/runner.pid" "$out/running.txt"
}
trap finish EXIT
trap 'say "stopped"; exit 143' TERM INT HUP

set_merges() { git log --first-parent --merges --format='%H %s' "$@" | grep -E "^[0-9a-f]+ Merge branch 'set/"; } # newest first
checkout() { # the worktree at the commit, its build outputs kept
    git worktree prune
    if [ ! -e "$wt/.git" ]; then
        git worktree add -q --detach "$wt" "$1"
    else
        [ "$(git -C "$wt" rev-parse --path-format=absolute --git-common-dir 2>/dev/null)" = "$common" ] ||
            { say "$wt is not a worktree of this repository (set ATW_MASTER_WORKTREE)"; return 1; }
        git -C "$wt" reset -q --hard && git -C "$wt" clean -qfd && git -C "$wt" checkout -q --detach "$1"
    fi
}
gradle() { # gradle <log> <arguments...>: one build, which waits for a slot as long as it takes
    local log=$1 rc; shift
    while :; do
        (cd "$wt" && exec "${ATW_GRADLE_SLOT:-$wt/arcanum-tools/set-work/bin/gradle-slot.sh}" "$@") >"$log" 2>&1 9>&- &
        build=$!
        wait "$build"; rc=$?
        build=
        [ $rc = 75 ] || return $rc
        say "no room for a build in 3 hours: waiting on"
    done
}
# A build that was killed, ran out of memory or met what an earlier run left in the kept worktree says nothing about
# master: once more, as in the merge gate.
excuse() { # excuse <log> <exit code>: why it isn't master's fault
    if [ "$2" = 137 ] || [ "$2" = 143 ] || grep -q -e 'Not enough memory to run compilation' \
        -e 'Gradle build daemon disappeared unexpectedly' -e 'java.lang.OutOfMemoryError' "$1"; then echo "it ran out of memory or was killed"
    elif grep -q "^e: file://$wt/androidApp/build/generated/.*Unresolved reference" "$1"; then echo "androidApp compiled against stale app-ui output"
    elif grep -q -e 'Timeout waiting to lock .*cache' "$1"; then echo "Gradle's shared cache was locked"
    else return 1; fi
}
stage() { # stage <name> <gradle arguments...>: its line goes to $stages, its failures to $failures
    local name=$1 log=$logs/$1.log begin t0=$SECONDS rc why; shift
    say "[$name] $*"
    begin=$(date +%s)
    gradle "$log" --continue "$@"; rc=$?
    if [ $rc != 0 ] && why=$(excuse "$log" $rc); then
        say "[$name] $why (exit $rc): once more"
        mv "$log" "$log.first"
        find "$wt" -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        [[ $why != *app-ui* ]] || rm -rf "$wt/app-ui/build" "$wt/androidApp/build"
        begin=$(date +%s)
        gradle "$log" --continue "$@"; rc=$?
    fi
    stages+="$name: $([ $rc = 0 ] && echo green || echo "FAILED (exit $rc)") in $(( (SECONDS - t0) / 60 )) min"$'\n'
    say "[$name] exit $rc"
    [ $rc != 0 ] || return 0
    failures+="[$name]"$'\n'"$(python3 "$lib/first-merge.py" "$wt" "$log" "$begin" "$range" "$commit" 2>&1)"$'\n'
    why=$(excuse "$log" $rc) && failures+="$why, twice: master isn't tested there"$'\n'
    [ "$name" != e2e ] || cp -r "$wt/e2e/build/e2e/failures" "$logs/e2e-failures" 2>/dev/null
}
gates() { # a full merge gate is queued or running
    local dir
    for dir in "$locks"/merge-queue/*/; do
        [ -e "$dir/alive" ] && [ ! -e "$dir/light" ] && ! flock -n "$dir/alive" true && return 0
    done
    return 1
}
verify() { # verify <commit>: one run
    local name logs stages= failures= range r end t0=$SECONDS started args=() class
    commit=$1 started=$(date '+%F %T')
    name=$(date +%Y%m%d-%H%M%S)-$(git rev-parse --short "$commit")
    logs=$out/logs/$name
    range=
    for r in $(results); do [ "$(field "$r" result)" = green ] && { range=$(field "$r" commit); break; }; done
    [ -n "$range" ] || range=$from
    [ -n "$range" ] || range=$(set_merges "$commit" | sed -n "$((every + 1))s/ .*//p")
    [ -n "$range" ] || range=$(git rev-list --first-parent "$commit" | tail -1)
    mkdir -p "$logs"
    checkout "$commit" || { say "could not check out $commit in $wt"; exit 2; }
    printf 'testing since %s: %s\nlogs: %s\n' "$started" "$(git log -1 --format='%h %s' "$commit")" "$logs" >"$out/running.txt"
    say "testing $(git log -1 --format='%h %s' "$commit"), logs: $logs"
    stage arcanum :arcanum-api:jvmTest :arcanum-parser:jvmTest :arcanum-engine:jvmTest :arcanum-tools:test \
        :arcanum-tools:setSupport :automatum:jvmTest :app-engine:test
    end=$((SECONDS + 3600))
    while gates && [ $SECONDS -lt $end ]; do sleep "$poll" 9>&- & wait $!; done
    stage android :androidApp:testDebugUnitTest
    for class in "${E2E_SMOKE[@]}"; do args+=(--tests "$class"); done
    stage e2e :e2e:test "${args[@]}"
    {
        echo "result: $([ -z "$failures" ] && echo green || echo FAILED)"
        echo "commit: $commit"
        echo "range: $(git rev-parse --short "$range")..$(git rev-parse --short "$commit")"
        echo "time: $started, $(( (SECONDS - t0) / 60 )) min"
        printf '%s' "$stages"
        [ -z "$failures" ] || printf '\nfailures (logs: %s):\n%s' "$logs" "$failures"
        printf '\nmerges covered:\n'
        git log --first-parent --format='%h %s' "$range..$commit"
    } >"$logs/result.txt"
    rm -f "$out/running.txt"
    mv "$logs/result.txt" "$out/$name.txt"
    say "$(field "$name.txt" result): $out/$name.txt"
    # shellcheck disable=SC2012 # names of our own
    ls -d "$out"/logs/*/ | head -n -20 | xargs -r rm -rf
}

say "watching origin/master, a run every $every set merges (pid $$)"
while :; do
    git fetch -q origin master 2>/dev/null # the gate's pushes move origin/master here anyway
    head=$(git rev-parse -q --verify refs/remotes/origin/master) || { say "no origin/master"; exit 2; }
    newest=$(results | head -1)
    last=; [ -z "$newest" ] || last=$(field "$newest" commit)
    if [ -z "$last" ] || [ "$(set_merges "$last..$head" | wc -l)" -ge "$every" ]; then
        verify "$head"
        continue
    fi
    [ -z "$once" ] || exit 0
    sleep "$poll" 9>&- & wait $!
done
