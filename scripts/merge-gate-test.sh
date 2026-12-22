#!/usr/bin/env bash
# Tests the merge gate's train (scripts/merge-gate.sh): gates queued for the merge lock together, served by the one that
# takes it, on a throwaway repository. Gradle's slot command is a stub (it notes each stage: the lanes in the merge it runs
# on and its tasks; it fails while the merge holds a FAIL file and sleeps while $SLOW holds seconds), and so is pgrep (no
# Kotlin daemon is ever stopped); HOME, the locks, the logs and the verify worktree are the test's own, so the real gate,
# its lock and the build slots are never touched. A stage takes about 10 s (the gate looks at a running build every 10 s),
# about 3 minutes in all. A failed run keeps its folder (named at the end) for a look.
# The cases version, version_other and sync test the parser VERSION conflict's resolution, in the gate and in set work's
# sync-master.sh (a set branch's worktree; its base snapshot is already master's, so no snapshot is taken).
#   scripts/merge-gate-test.sh [case...]    cases: two three conflict red crash stop old version version_other sync
#                                           (default: all)
set -u
here=$(cd "$(dirname "$0")/.." && pwd)
gate_script=$here/scripts/merge-gate.sh
root=$(mktemp -d "${TMPDIR:-/tmp}/merge-gate-test.XXXXXX") || exit 2
path0=$PATH
export GIT_CONFIG_NOSYSTEM=1
failures=0
declare -A pid rc

parser=arcanum-parser/src/commonMain/kotlin/arcanum/parser/OracleParser.kt
parser_kt() { # parser_kt <version> <other>: the parser's file with that VERSION and, well apart from it, another line
    printf 'object OracleParser {\n    const val VERSION: Int = %s\n' "$1"
    printf '    // line %s\n' 1 2 3 4 5 6 7 8
    printf '    val other = "%s"\n}\n' "$2"
}
setup() { # setup <case>: the case's own folders, stubs and throwaway repository: master with the modules :core and
    # :app-ui (which depends on it), docs, an origin and the master hook; lanes are branched in the worktree work
    c=$root/$1
    mkdir -p "$c/home" "$c/bin" "$c/out" "$c/hooks"
    export HOME=$c/home ATW_LOCKS=$c/locks ATW_GATE_LOGS=$c/logs ATW_GATE_WORKTREE=$c/verify ATW_GRADLE_SLOT=$c/bin/slot
    export STAGES=$c/stages SLOW=$c/slow PATH=$c/bin:$path0
    git config --global user.name "Gate Test"
    git config --global user.email gate-test@example.invalid
    cat >"$c/bin/slot" <<'EOF'
#!/usr/bin/env bash
shift # the gate's Kotlin daemon options
echo "$(find . -name 'lane-*' -not -path './.git/*' | sed 's|.*/lane-||; s|\..*||' | sort | xargs) | $*" >>"$STAGES"
[ ! -s "$SLOW" ] || sleep "$(cat "$SLOW")"
[ ! -e FAIL ] || { echo "org.example.LaneTest > breaks FAILED"; exit 1; }
echo "BUILD SUCCESSFUL"
EOF
    printf '#!/bin/sh\nexit 1\n' >"$c/bin/pgrep"
    chmod +x "$c/bin/slot" "$c/bin/pgrep"
    git init -q -b master "$c/repo"
    mkdir -p "$c/repo/core" "$c/repo/app-ui" "$c/repo/docs"
    cat >"$c/repo/build.gradle.kts" <<'EOF'
tasks.register("verifyModuleBoundaries") {
    doLast {
        val expected = mapOf(
            ":core" to emptySet(),
            ":app-ui" to setOf(":core"),
        )
        subprojects.forEach { }
    }
}
EOF
    echo core >"$c/repo/core/core.txt"
    echo shared >"$c/repo/core/same.txt"
    echo ui >"$c/repo/app-ui/ui.txt"
    mkdir -p "$c/repo/$(dirname "$parser")" && parser_kt 10 base >"$c/repo/$parser"
    echo notes >"$c/repo/docs/notes.md"
    git -C "$c/repo" add -A && git -C "$c/repo" commit -q -m start && git -C "$c/repo" tag start
    git init -q --bare "$c/origin.git"
    git -C "$c/repo" remote add origin "$c/origin.git" && git -C "$c/repo" push -q origin master
    cp "$here/.githooks/reference-transaction" "$c/hooks/" && git -C "$c/repo" config core.hooksPath "$c/hooks"
    git -C "$c/repo" worktree add -q --detach "$c/work" master
    pid=() rc=()
    echo "$1:"
}
lane() { # lane <name> <path[=text]>...: the branch lane/<name> off master, adding or changing those files
    local name=$1 f; shift
    git -C "$c/work" checkout -q -B "lane/$name" master
    for f in "$@"; do
        mkdir -p "$c/work/$(dirname "${f%%=*}")"
        echo "${f#*=}" >"$c/work/${f%%=*}"
    done
    git -C "$c/work" add -A && git -C "$c/work" commit -q -m "lane $name"
}
gate() { # gate <name> <gate arguments...>: a gate for lane/<name> from the main checkout, in the background ($script:
    # another copy of the gate)
    local name=$1; shift
    (cd "$c/repo" && exec "${script:-$gate_script}" "lane/$name" "$@") >"$c/out/$name" 2>&1 9>&- &
    pid[$name]=$!
}
hold() { mkdir -p "$ATW_LOCKS" && exec 9>"$ATW_LOCKS/master-merge.lock" && flock 9; } # the merge lock, so gates queue
let_go() { flock -u 9; exec 9>&-; }
until_true() { # until_true <seconds> <command...>
    local end=$((SECONDS + $1)); shift
    until "$@"; do [ $SECONDS -lt $end ] || return 1; sleep 0.2; done
}
queued() { [ "$(ls "$ATW_LOCKS/merge-queue" 2>/dev/null | wc -l)" -ge "$1" ]; }
await() { # await <name>...: each gate's exit code into rc; a gate still running after 3 minutes is stopped
    local name end=$((SECONDS + 180))
    for name in "$@"; do
        while kill -0 "${pid[$name]}" 2>/dev/null && [ $SECONDS -lt $end ]; do sleep 0.5; done
        kill -0 "${pid[$name]}" 2>/dev/null && kill "${pid[$name]}"
        wait "${pid[$name]}" 2>/dev/null
        rc[$name]=$?
    done
}
check() { # check <what> <command...>
    if "${@:2}"; then echo "  ok    $1"; else echo "  FAIL  $1"; failures=$((failures + 1)); fi
}
exits() { [ "${rc[$1]}" = "$2" ]; }
in_master() { git -C "$c/repo" merge-base --is-ancestor "lane/$1" master; }
said() { grep -qF -- "$2" "$c/out/$1"; }
ends_merged() { # the gate's last lines are a merge's, as before the train
    tail -3 "$c/out/$1" | head -1 | grep -qx "merge-gate: master is now [0-9a-f]*: Merge branch 'lane/$1'" &&
        tail -2 "$c/out/$1" | head -1 | grep -qx 'merge-gate: pushed master to origin' &&
        tail -1 "$c/out/$1" | grep -qx 'merge-gate: total [0-9]*m [0-9]*s'
}
merges() { [ "$(git -C "$c/repo" log --first-parent --format=%s start..master | sort | xargs -d '\n')" = "$*" ]; }
first_parents() { [ "$(git -C "$c/repo" rev-list --first-parent --count start..master)" = "$1" ]; }
stages() { [ "$(cat "$STAGES" 2>/dev/null)" = "$(printf '%s\n' "$@")" ]; }
lanes_tested() { [ "$(sed 's/ | .*//' "$STAGES")" = "$(printf '%s\n' "$@")" ]; }
pushed() { [ "$(git -C "$c/origin.git" rev-parse master)" = "$(git -C "$c/repo" rev-parse master)" ]; }
drained() { [ -z "$(ls -A "$ATW_LOCKS/merge-queue")" ]; }
checked_out() { [ "$(git -C "$c/repo" rev-parse HEAD)" = "$(git -C "$c/repo" rev-parse master)" ] && [ -z "$(git -C "$c/repo" status --porcelain)" ]; }

case_two() { # two chunks with the same checks, queued together: one run, both merged
    setup two
    lane a core/lane-a.txt
    lane b core/lane-b.txt
    hold
    gate a --light --extra ":core:jvmTest"
    gate b --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await a b
    check "both exit 0" eval 'exits a 0 && exits b 0'
    check "both in master, one merge commit each" eval "in_master a && in_master b && first_parents 2 && merges \"Merge branch 'lane/a' Merge branch 'lane/b'\""
    check "their one shared check ran once, on both merges" stages "a b | :core:jvmTest"
    check "each gate ends as alone (master is now, pushed, total)" eval 'ends_merged a && ends_merged b'
    short=$(git -C "$c/repo" rev-parse --short master)
    check "both name the master they made" eval 'said a "master is now $short:" && said b "master is now $short:"'
    check "master pushed, its checkout following it, the queue empty" eval 'pushed && checked_out && drained'
    gate a --light --extra ":core:jvmTest"
    await a
    check "a gate of a merged branch exits 0: already in master" eval 'exits a 0 && said a "lane/a is already in master"'
}

case_three() { # a docs-only full gate, a light chunk and a full gate together: the union of their checks
    setup three
    lane c docs/lane-c.md
    lane d core/lane-d.txt
    lane e app-ui/lane-e.txt
    hold
    gate c
    gate d --light --extra ":core:jvmTest"
    gate e --extra ":app-ui:check"
    check "all three queued" until_true 20 queued 3
    let_go
    await c d e
    check "all exit 0" eval 'exits c 0 && exits d 0 && exits e 0'
    check "all in master, one merge commit each" eval "in_master c && in_master d && in_master e && first_parents 3 && merges \"Merge branch 'lane/c' Merge branch 'lane/d' Merge branch 'lane/e'\""
    check "each gate ends as alone" eval 'ends_merged c && ends_merged d && ends_merged e'
    check "every stage on all three merges" lanes_tested "c d e" "c d e" "c d e" "c d e" "c d e" "c d e" "c d e"
    tasks=$(sed 's/^.* | //' "$STAGES" | cut -d' ' -f1-2)
    check "catalog (docs), jvm of the full gate's module, both extras, android, web, e2e" eval \
        '[ "$(sed -n "1,2p;5,7p" <<<"$tasks")" = "$(printf "%s\n" checkFeatureCatalog "-Parcanum.skipLongTests=true :app-ui:test" \
            ":androidApp:compileDebugAndroidTestKotlin :androidApp:testDebugUnitTest" :webApp:webDist ":e2e:test --tests")" ] &&
         [ "$(sed -n 3,4p <<<"$tasks" | sort)" = "$(printf "%s\n" :app-ui:check :core:jvmTest)" ]'
    check "master pushed, the queue empty" eval 'pushed && drained'
}

case_conflict() { # two chunks changing one line: the second goes back to run alone, and then conflicts with master
    setup conflict
    lane f core/same.txt="from f" core/lane-f.txt
    lane g core/same.txt="from g" core/lane-g.txt
    hold
    gate f --light --extra ":core:jvmTest"
    gate g --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await f g
    if exits f 0; then won=f lost=g; else won=g lost=f; fi
    check "one exits 0, the other 4" eval 'exits $won 0 && exits $lost 4'
    check "only the first in master" eval 'in_master $won && ! in_master $lost && first_parents 1'
    check "the second sent back to run alone, then its own conflict with master" eval \
        'said $lost "conflicts with master and the merges before it" && said $lost "conflict with master in: core/same.txt" &&
         tail -1 "$c/out/$lost" | grep -qx "merge-gate: master untouched: merge master into lane/$lost, resolve, and run the gate again"'
    check "one check run, on the first alone" stages "$won | :core:jvmTest"
    check "the first ends as alone, the queue empty" eval 'ends_merged $won && drained'
}

case_red() { # the checks fail together: each runs alone; the good one merges, the bad one fails as before the train
    setup red
    lane h core/lane-h.txt
    lane i core/lane-i.txt FAIL
    hold
    gate h --light --extra ":core:jvmTest"
    gate i --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await h i
    check "h exits 0, i 5" eval 'exits h 0 && exits i 5'
    check "only h in master" eval 'in_master h && ! in_master i && first_parents 1'
    # Alone: h, then i on master with h; or i first, then h.
    runs=$(sed 's/ | .*//' "$STAGES" | paste -sd,)
    check "checked together, then each alone" eval '[ "$runs" = "h i,h,h i" ] || [ "$runs" = "h i,i,h" ]'
    check "i's gate says the joint failure, its own, and ends as alone" eval \
        'said i "the checks failed on the 2 merges together" && said i "org.example.LaneTest > breaks FAILED" &&
         tail -2 "$c/out/i" | head -1 | grep -q "^merge-gate: master untouched (" &&
         tail -1 "$c/out/i" | grep -qx "merge-gate: total [0-9]*m [0-9]*s"'
    check "h ends as alone, the queue empty" eval 'ends_merged h && drained'
}

case_crash() { # the serving gate is killed mid-check: the other gate notices and runs its own request
    setup crash
    lane j core/lane-j.txt
    lane k core/lane-k.txt
    echo 6 >"$SLOW"
    hold
    gate j --light --extra ":core:jvmTest"
    gate k --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    check "the serving gate's check started" until_true 30 test -s "$STAGES"
    server=$(cut -d' ' -f1 "$ATW_LOCKS"/merge-queue/*/claim 2>/dev/null | head -1)
    if [ "$server" = "${pid[j]}" ]; then killed=j kept=k; else killed=k kept=j; fi
    kill -9 "$server"
    rm -f "$SLOW"
    await j k
    check "the server killed, the other exits 0" eval 'exits $killed 137 && exits $kept 0'
    check "the other noticed and gated itself" said "$kept" "(pid $server) stopped before its end"
    check "only the other in master" eval 'in_master $kept && ! in_master $killed && first_parents 1'
    check "checked together (killed), then the other alone" lanes_tested "j k" "$kept"
    check "it ends as alone; the killed gate's request dropped" eval 'ends_merged $kept && drained'
}

case_stop() { # a queued gate is stopped (TaskStop, Ctrl-C, a timeout) while its request is checked with another one:
    # its merge never lands, as before the train
    setup stop
    lane p core/lane-p.txt
    lane q core/lane-q.txt
    echo 6 >"$SLOW"
    hold
    gate p --light --extra ":core:jvmTest"
    gate q --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    check "the serving gate's check started" until_true 30 test -s "$STAGES"
    taken=$(dirname "$(ls "$ATW_LOCKS"/merge-queue/*/claim 2>/dev/null | head -1)")
    if [ "${taken##*-}" = "${pid[p]}" ]; then stopped=p kept=q; else stopped=q kept=p; fi
    kill -TERM "${pid[$stopped]}"
    rm -f "$SLOW"
    await p q
    check "the stopped gate ended by its signal, the serving one exits 0" eval 'exits $stopped 143 && exits $kept 0'
    check "only the serving gate's branch in master, pushed" eval 'in_master $kept && ! in_master $stopped && first_parents 1 && pushed'
    check "checked together, then merged again without the stopped one and checked again" lanes_tested "p q" "$kept"
    check "the serving gate says the stopped one is left out" said "$kept" "lane/$stopped' is left out: its gate has stopped"
    check "it ends as alone, the queue empty" eval 'ends_merged $kept && drained'
}

case_old() { # a gate from before the train takes the lock beside two queued ones
    setup old
    train=$(git -C "$here" log --format=%H -S merge-queue -- scripts/merge-gate.sh | tail -1)
    if [ -n "$train" ]; then git -C "$here" show "$train^:scripts/merge-gate.sh"; else git -C "$here" show HEAD:scripts/merge-gate.sh; fi >"$c/old-gate.sh"
    chmod +x "$c/old-gate.sh"
    lane l core/lane-l.txt
    lane m core/lane-m.txt
    lane o core/lane-o.txt
    hold
    script=$c/old-gate.sh gate l --light --extra ":core:jvmTest"
    gate m --light --extra ":core:jvmTest"
    gate o --light --extra ":core:jvmTest"
    check "two queued, the old one waiting for the lock" eval 'until_true 20 queued 2 && until_true 20 said l "waiting for the merge lock"'
    let_go
    await l m o
    check "the old copy has no queue" eval '! grep -q merge-queue "$c/old-gate.sh"'
    check "all exit 0" eval 'exits l 0 && exits m 0 && exits o 0'
    check "all in master, one merge commit each" eval 'in_master l && in_master m && in_master o && first_parents 3'
    check "two runs: the old gate's and the two queued together" eval '[ "$(wc -l <"$STAGES")" = 2 ] &&
        [ "$(sed -n "2s/ | .*//p" "$STAGES")" = "l m o" ] && grep -qx "m o | :core:jvmTest\|l | :core:jvmTest" "$STAGES"'
    check "each ends as alone, the queue empty" eval 'ends_merged l && ends_merged m && ends_merged o && drained'
}

to_master() { # to_master <path=text>...: a commit on master in the main checkout (past its hook: only the gate moves it)
    local f
    for f in "$@"; do echo "${f#*=}" >"$c/repo/${f%%=*}"; done
    git -C "$c/repo" add -A && ATW_MASTER_OVERRIDE=1 git -C "$c/repo" commit -qm master 2>/dev/null
}
version_is() { [ "$(git -C "$c/repo" show "master:$parser" | sed -n 's/.*VERSION: Int = //p')" = "$1" ]; }

case_version() { # two chunks bumping the parser's VERSION, queued together: the second merge takes the higher plus one
    setup version
    lane v "$parser=$(parser_kt 11 base)" core/lane-v.txt
    lane w "$parser=$(parser_kt 12 base)" core/lane-w.txt
    hold
    gate v --light --extra ":core:jvmTest"
    gate w --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await v w
    check "both exit 0" eval 'exits v 0 && exits w 0'
    check "both in master, one merge commit each, checked together" eval 'in_master v && in_master w && first_parents 2 && lanes_tested "v w"'
    check "master's VERSION is 13, the rest of the file as both had it" eval 'version_is 13 && git -C "$c/repo" show "master:$parser" | grep -qx "    val other = \"base\""'
    check "the serving gate says how VERSION was resolved" eval \
        'cat "$c/out/v" "$c/out/w" | grep -q "merge-gate: resolved $parser: VERSION 1[12] and 1[12] -> 13"'
    check "the queue empty, master pushed" eval 'drained && pushed'
}

case_version_other() { # the parser's VERSION and another line of it both clash: still a conflict with master
    setup version_other
    lane x "$parser=$(parser_kt 11 x)"
    lane y "$parser=$(parser_kt 12 y)"
    gate x --light --extra ":core:jvmTest"
    await x
    gate y --light --extra ":core:jvmTest"
    await y
    check "x exits 0, y 4" eval 'exits x 0 && exits y 4'
    check "only x in master, VERSION 11" eval 'in_master x && ! in_master y && version_is 11'
    check "y names the parser's conflict" said y "conflict with master in: $parser"
    lane z "$parser=$(parser_kt 13 x)" core/same.txt="from z"
    to_master "$parser=$(parser_kt 12 x)" core/same.txt="from master"
    gate z --light --extra ":core:jvmTest"
    await z
    check "VERSION alone in the parser but another file clashing: 4, naming both" eval \
        'exits z 4 && ! in_master z && said z "conflict with master in: $parser core/same.txt"'
}

case_sync() { # sync-master.sh merging master into a set branch: a VERSION-only clash is resolved, anything more stops
    setup sync
    local sync=$here/arcanum-tools/set-work/bin/sync-master.sh out=$c/out/sync f
    set_branch() { # set_branch <code> <path=text>...: set/<code> off start in its own worktree, its base snapshot master's
        local code=$1 f; shift
        git -C "$c/repo" worktree add -q -b "set/$code" "$c/set-$code" start
        for f in "$@"; do echo "${f#*=}" >"$c/set-$code/${f%%=*}"; done
        git -C "$c/set-$code" add -A && git -C "$c/set-$code" commit -qm "set $code"
        mkdir -p "$HOME/projects/atw-cache/set-plans/${code^^}"
        git -C "$c/repo" rev-parse master >"$HOME/projects/atw-cache/set-plans/${code^^}/parser-base.ref"
    }
    sync_rc() { (cd "$c/set-$1" && "$sync" "${1^^}") >"$out-$1" 2>&1; echo $?; }
    set_version() { [ "$(sed -n 's/.*VERSION: Int = //p' "$c/set-$1/$parser")" = "$2" ]; }
    to_master "$parser=$(parser_kt 11 base)" core/same.txt="from master"
    set_branch abc "$parser=$(parser_kt 14 base)" core/set-abc.txt=abc
    check "VERSION only: merged with master, VERSION 15, said so" eval '[ "$(sync_rc abc)" = 0 ] && set_version abc 15 &&
        git -C "$c/set-abc" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-abc" status --porcelain)" ] &&
        grep -qx "Resolved the parser.s VERSION conflict with master: VERSION 14 and 11 -> 15" "$out-abc"'
    to_master "$parser=$(parser_kt 11 master)"
    set_branch def "$parser=$(parser_kt 12 def)"
    check "VERSION and another line of the parser: 4, the merge aborted" eval '[ "$(sync_rc def)" = 4 ] && set_version def 12 &&
        ! git -C "$c/set-def" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-def" status --porcelain)" ]'
    set_branch ghi "$parser=$(parser_kt 12 base)" core/same.txt="from ghi"
    check "VERSION and another file: 4, the merge aborted" eval '[ "$(sync_rc ghi)" = 4 ] && set_version ghi 12 &&
        ! git -C "$c/set-ghi" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-ghi" status --porcelain)" ]'
}

all=(two three conflict red crash stop old version version_other sync)
cases=("$@")
[ $# -gt 0 ] || cases=("${all[@]}")
for name in "${cases[@]}"; do
    declare -F "case_$name" >/dev/null || { echo "no case $name (cases: ${all[*]})" >&2; exit 2; }
    "case_$name"
done
if [ $failures = 0 ]; then
    rm -rf "$root"
    echo "all passed"
else
    echo "$failures failed; the cases' repositories, gate outputs (out/) and logs are in $root"
    exit 1
fi
