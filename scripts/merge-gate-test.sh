#!/usr/bin/env bash
# Tests the merge gate's train (scripts/merge-gate.sh): gates queued for the merge lock together, served by the one that
# takes it, on a throwaway repository. Gradle's slot command is a stub (it notes each stage: the lanes in the merge it runs
# on and its tasks; it fails while the merge holds a FAIL file or the lane that $BREAKS names, and sleeps while $SLOW holds
# seconds), and so is pgrep (it finds only the pids in $DAEMONS, the case daemon's stand-ins, so no real Kotlin daemon is
# ever stopped); HOME, the locks, the logs and the verify worktree are the test's own, so the real gate, its lock and the build slots are never touched. A stage takes about 10 s (the gate looks
# at a running build every 10 s), about 6 minutes in all; runs of different cases can go side by side. A failed run keeps
# its folder (named at the end) for a look.
# The cases version to sync test how the parser's conflicts are resolved (its VERSION, rules both sides added to a list),
# in the gate and in set work's sync-master.sh (a set branch's worktree; its base snapshot is already master's, so no
# snapshot is taken). The cases fixture and sync_fixture test how the generated test-card fixture is recorded again, in both
# (the slot stub records it, from the files e2e/card-*; it fails while $NORECORD exists).
#   scripts/merge-gate-test.sh [case...]    cases: two three conflict red culprit culprit_own culprit_names crash stop
#                                           old version version_other sentences sentences_version additions sync
#                                           daemon_lost daemon fixture sync_fixture (default: all)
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
sentences=${parser%/*}/Sentences.kt
phrases=${parser%/*}/Phrases.kt
rules_kt() { # rules_kt <rule>...: one of the parser's rule lists, with those rules
    printf 'class Rules {\n    val all = listOf(\n'
    printf '        %s,\n' "$@"
    printf '    )\n}\n'
}
rules_in() { git -C "$c/repo" show "$1:$2" | sed -n 's/^        \(.*\),$/\1/p' | xargs; } # rules_in <branch> <list's file>
fixture=tests/fixtures/card-catalog/AllPrintings.json
fixture_json() { # fixture_json <hand-edited set's text> [e2e card's file name]...: the test-card fixture, as recorded
    python3 -c 'import json, sys
print(json.dumps({"meta": 1, "data": {"E2E": [f"{i + 1} e2e/{n}" for i, n in enumerate(sorted(sys.argv[2:]))], "TST": sys.argv[1]}}, indent=1))' "$@"
}
setup() { # setup <case>: the case's own folders, stubs and throwaway repository: master with the modules :core and
    # :app-ui (which depends on it), docs, an origin and the master hook; lanes are branched in the worktree work
    c=$root/$1
    mkdir -p "$c/home" "$c/bin" "$c/out" "$c/hooks"
    export HOME=$c/home ATW_LOCKS=$c/locks ATW_GATE_LOGS=$c/logs ATW_GATE_WORKTREE=$c/verify ATW_GRADLE_SLOT=$c/bin/slot
    export STAGES=$c/stages SLOW=$c/slow BREAKS=$c/breaks LOST=$c/lost NORECORD=$c/norecord DAEMONS=$c/daemons PATH=$c/bin:$path0
    git config --global user.name "Gate Test"
    git config --global user.email gate-test@example.invalid
    cat >"$c/bin/slot" <<'EOF'
#!/usr/bin/env bash
# $DAEMONS: the pids of stand-ins for Kotlin daemons; while it exists, a build whose own has gone starts one
if [ -e "$DAEMONS" ] && ! { [ -s "$DAEMONS.own" ] && kill -0 "$(cat "$DAEMONS.own")" 2>/dev/null; }; then
    # shellcheck disable=SC2086 # the daemon's arguments, one word each
    setsid bash -c 'sleep 120; :' daemon $ATW_KOTLIN_MARK >/dev/null 2>&1 6>&- 7>&- &
    echo $! | tee "$DAEMONS.own" >>"$DAEMONS"
fi
[[ $1 != -Pkotlin.daemon.jvmargs=* ]] || shift # from a copy of the gate from before 2027-01-02
lanes=$(find . -name 'lane-*' -not -path './.git/*' | sed 's|.*/lane-||; s|\..*||' | sort | xargs)
echo "$lanes | $*" >>"$STAGES"
if [[ " $* " == *" -PtestCards=record "* ]]; then
    [[ " $* " == *" --rerun "* ]] || exit 1
    python3 - <<'PY' || exit 1
import glob, json
path = "tests/fixtures/card-catalog/AllPrintings.json"
root = json.load(open(path))
root["data"]["E2E"] = [f"{i + 1} {name}" for i, name in enumerate(sorted(glob.glob("e2e/card-*")))]
open(path, "w").write(json.dumps(root, indent=1) + "\n")
PY
    [ ! -e "$NORECORD" ] || { echo "TestCardsFixtureTest > theFixtureHoldsTheTestCards FAILED"; exit 1; }
fi
[ ! -s "$SLOW" ] || sleep "$(cat "$SLOW")"
[ ! -e FAIL ] || { echo "org.example.LaneTest > breaks FAILED"; exit 1; }
# $BREAKS: a lane, then what a build with it in the merge prints
if [ -s "$BREAKS" ] && read -r lane line <"$BREAKS" && [[ " $lanes " == *" $lane "* ]]; then echo "$line"; exit 1; fi
# $LOST: how many more runs lose the Kotlin daemon mid-compile, whose fallback compile then "succeeds"
if [ -s "$LOST" ] && [ "$(cat "$LOST")" -gt 0 ]; then
    echo $(($(cat "$LOST") - 1)) >"$LOST"
    echo "w: Connection to the Kotlin daemon has been unexpectedly lost. Using fallback strategy."
fi
echo "BUILD SUCCESSFUL"
EOF
    printf '#!/bin/sh\ncat "$DAEMONS" 2>/dev/null\n' >"$c/bin/pgrep"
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
    rules_kt draw gain >"$c/repo/$sentences"
    rules_kt creature land >"$c/repo/$phrases"
    mkdir -p "$c/repo/e2e" "$c/repo/$(dirname "$fixture")" && fixture_json byhand >"$c/repo/$fixture"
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
    lane e app-ui/lane-e.txt "app-ui/src/commonTest/kotlin/x/LaneETest.kt=class LaneETest" "e2e/src/test/kotlin/x/LaneEFlowTest.kt=class LaneEFlowTest"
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
    check "every stage on all three merges" lanes_tested "c d e" "c d e" "c d e" "c d e" "c d e"
    tasks=$(sed 's/^.* | //' "$STAGES")
    check "everything compiles, the catalog check with it" eval 'sed -n 1p <<<"$tasks" | grep -q "^checkFeatureCatalog .*:androidApp:compileDebugUnitTestKotlin" &&
         sed -n 2p <<<"$tasks" | grep -q "^:webApp:compileKotlinWasmJs "'
    check "the test the full gate's merge adds, not the e2e one, then both extras; no whole suite" eval \
        '[ "$(sed -n 3p <<<"$tasks")" = ":app-ui:testAndroidHostTest --tests LaneETest --continue" ] &&
         [ "$(sed -n "4,\$p" <<<"$tasks" | sort)" = "$(printf "%s\n" :app-ui:check :core:jvmTest)" ]'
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

case_red() { # the checks fail together on a test neither lane changes, so which one broke it can't be told: each runs
    # alone; the good one merges, the bad one fails as before the train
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

pointed() { # pointed <own|other> <what the build prints, %s: the lane>: three lanes queued together, whose checks fail on
    # what only one of them changes, the serving gate's own request or another one's: the other two merge together first,
    # then that one runs alone. Sets server (the serving gate's pid), bad (that lane) and good (the others)
    local name whose
    bad= good=()
    for name in r s t; do lane $name core/lane-$name.txt "core/src/Lane${name^}Test.kt"; done
    echo 6 >"$SLOW"
    hold
    for name in r s t; do gate $name --light --extra ":core:jvmTest"; done
    check "all three queued" until_true 20 queued 3
    let_go
    check "the serving gate's check started" until_true 30 test -s "$STAGES"
    server=$(cut -d' ' -f1 "$ATW_LOCKS"/merge-queue/*/claim 2>/dev/null | head -1)
    for name in r s t; do
        if [ "${pid[$name]}" = "$server" ]; then whose=own; else whose=other; fi
        if [ -z "$bad" ] && [ $whose = "$1" ]; then bad=$name; else good+=("$name"); fi
    done
    # shellcheck disable=SC2059 # the lane goes into the text
    printf "$bad $2\n" "${bad^}" >"$BREAKS"
    rm -f "$SLOW"
    await r s t
    check "that one exits 5, the others 0" eval 'exits $bad 5 && exits ${good[0]} 0 && exits ${good[1]} 0'
    check "only the others in master, one merge commit each, pushed" eval \
        'in_master ${good[0]} && in_master ${good[1]} && ! in_master $bad && first_parents 2 && pushed'
    check "checked together, then the others together, then that one alone on master with them" lanes_tested "r s t" "${good[*]}" "r s t"
    for name in r s t; do
        check "$name's gate says who broke what" said $name "the checks failed on the 3 merges together, and only Merge branch 'lane/$bad' changes what failed (core/src/Lane${bad^}Test.kt)"
    done
    check "the others end as alone" eval 'ends_merged ${good[0]} && ends_merged ${good[1]}'
    check "that one ends as a gate whose check failed, the queue empty" eval \
        'tail -2 "$c/out/$bad" | head -1 | grep -q "^merge-gate: master untouched (" && tail -1 "$c/out/$bad" | grep -qx "merge-gate: total [0-9]*m [0-9]*s" && drained'
}
case_culprit() { # a failed test only another gate's request changes
    setup culprit
    pointed other "Lane%sTest[jvm] > reads()[jvm] FAILED"
    check "the serving gate went on with the other one" eval 'grep -h "serves the 2 requests" "$c/out/${good[0]}" | grep -qF "the gate of pid $server "'
}
case_culprit_own() { # a compile error in a file only the serving gate's own request changes: another gate serves the others
    setup culprit_own
    pointed own "e: file://$ATW_GATE_WORKTREE/core/src/Lane%sTest.kt:3:5 Unresolved reference 'read'."
    check "another gate served the others" eval 'grep -qh "serves the 2 requests" "$c/out/${good[0]}" && ! grep -h "serves the 2 requests" "$c/out/${good[0]}" | grep -qF "the gate of pid $server "'
}
case_culprit_names() { # whom a failed stage's log points at: the only request changing a file that it names
    setup culprit_names
    points() { # points <answer, nothing when it can't be told> <line of the log>...
        printf '%s\n' "${@:2}" >"$c/log"
        [ "$(printf '%s\n' "0 core/src/Both.kt" "1 core/src/Both.kt" "0 core/src/AlphaTest.kt" "1 core/src/BetaTest.kt" "1 core/src/Gamma.kt" "0 docs/features/table.md" |
            python3 "$here/scripts/lib/train-culprit.py" "$c/log" /verify)" = "$1" ]
    }
    local wrong=("* What went wrong:" "Execution failed for task ':checkFeatureCatalog' (registered in build file 'build.gradle.kts').")
    check "a failed test" points "1 core/src/BetaTest.kt" "BetaTest[jvm] > reads()[jvm] FAILED"
    check "a failed test on Kotlin/Wasm" points "1 core/src/BetaTest.kt" "org.example.BetaTest.reads[wasmJs, node] FAILED"
    check "a failed test of a file it changes" points "1 core/src/Gamma.kt" "org.example.GammaTest > reads FAILED"
    check "a compile error" points "0 core/src/AlphaTest.kt" "e: file:///verify/core/src/AlphaTest.kt:3:5 Unresolved reference 'read'."
    check "the catalog check, by the page's name" points "0 docs/features/table.md" "${wrong[@]}" "> TBL-001 is defined in both table.md and zones.md" "* Try:"
    check "not a file both change" points "" "e: file:///verify/core/src/Both.kt:3:5 Unresolved reference 'read'."
    check "not a test neither changes" points "" "org.example.OtherTest > reads FAILED"
    check "not two requests" points "" "AlphaTest[jvm] > reads()[jvm] FAILED" "BetaTest[jvm] > reads()[jvm] FAILED"
    check "not a compiler's crash, which names its own files" points "" "* What went wrong:" "Execution failed for task ':core:compileKotlinJvm'." "> at Gamma.kt:12" "* Try:"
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

case_sentences() { # two chunks adding rules at the same spot of the parser's lists, queued together: both additions stay
    setup sentences
    local want="draw gain bExile scry aMill, creature land bOrc aElf"
    lane a "$sentences=$(rules_kt draw gain aMill scry)" "$phrases=$(rules_kt creature land aElf)" core/lane-a.txt
    lane b "$sentences=$(rules_kt draw gain bExile scry)" "$phrases=$(rules_kt creature land bOrc)" core/lane-b.txt
    lane d "$sentences=$(rules_kt draw gains dDig)"
    hold
    gate a --light --extra ":core:jvmTest"
    gate b --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await a b
    check "both exit 0, both in master, one merge commit each, checked together" eval \
        'exits a 0 && exits b 0 && in_master a && in_master b && first_parents 2 && lanes_tested "a b"'
    [[ $(git -C "$c/repo" log --first-parent --reverse --format=%s start..master | head -1) == *lane/b* ]] ||
        want="draw gain aMill scry bExile, creature land aElf bOrc"
    check "both lists hold both lanes' rules, the first merge's first, and the one both added once" eval \
        '[ "$(rules_in master "$sentences"), $(rules_in master "$phrases")" = "$want" ]'
    check "the serving gate says so, a line for each file" eval \
        'cat "$c/out/a" "$c/out/b" | grep -qx "merge-gate: resolved $sentences: both sides. additions kept in 1 place, 1 rule both added kept once" &&
         cat "$c/out/a" "$c/out/b" | grep -qx "merge-gate: resolved $phrases: both sides. additions kept in 1 place"'
    gate d --light --extra ":core:jvmTest"
    await d
    check "a rule both had changed by one side: still a conflict with master" eval \
        'exits d 4 && ! in_master d && said d "conflict with master in: $sentences" && [ "$(wc -l <"$STAGES")" = 1 ]'
}

case_sentences_version() { # added rules and the VERSION in one merge: both are resolved, or neither when one can't be
    setup sentences_version
    lane a "$sentences=$(rules_kt draw gain aMill)" "$parser=$(parser_kt 11 base)" core/lane-a.txt
    lane b "$sentences=$(rules_kt draw gain bExile)" "$parser=$(parser_kt 12 base)" core/lane-b.txt
    lane d "$sentences=$(rules_kt draw gains)" "$parser=$(parser_kt 14 base)"
    hold
    gate a --light --extra ":core:jvmTest"
    gate b --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await a b
    check "both exit 0, both in master, checked together" eval 'exits a 0 && exits b 0 && in_master a && in_master b && lanes_tested "a b"'
    check "VERSION 13 and both lanes' rules" eval 'version_is 13 && [ "$(rules_in master "$sentences" | tr " " "\n" | sort | xargs)" = "aMill bExile draw gain" ]'
    check "the serving gate says how each file was resolved" eval \
        'cat "$c/out/a" "$c/out/b" | grep -q "merge-gate: resolved $parser: VERSION 1[12] and 1[12] -> 13" &&
         cat "$c/out/a" "$c/out/b" | grep -q "merge-gate: resolved $sentences: both sides. additions kept in 1 place"'
    gate d --light --extra ":core:jvmTest"
    await d
    check "a changed rule beside a VERSION that could be resolved: 4, naming both files, neither said resolved" eval \
        'exits d 4 && ! in_master d && said d "conflict with master in: $parser $sentences" && ! said d "resolved"'
}

case_additions() { # additions-merge.py itself, on git's own merges of three texts (base, ours, theirs)
    setup additions
    merging() { # merging <base> <ours> <theirs> [option]: its exit code; the file is $c/f.kt, what it said $c/said
        printf '%s\n' "$1" >"$c/base.kt"; printf '%s\n' "$2" >"$c/f.kt"; printf '%s\n' "$3" >"$c/theirs.kt"
        git merge-file -q ${markers---diff3} "$c/f.kt" "$c/base.kt" "$c/theirs.kt"
        cp "$c/f.kt" "$c/conflict.kt"
        python3 "$here/scripts/lib/additions-merge.py" "${@:4}" "$c/f.kt" >"$c/said" 2>&1
    }
    makes() { merging "${@:2}" && [ "$(cat "$c/f.kt")" = "$1" ]; }                                  # makes <file> <base> <ours> <theirs> [option]
    leaves() { ! merging "${@:2}" && cmp -s "$c/f.kt" "$c/conflict.kt" && grep -qF -- "$1" "$c/said"; } # leaves <why> <base> <ours> <theirs>
    check "ours, then theirs" makes "$(rules_kt draw a b)" "$(rules_kt draw)" "$(rules_kt draw a)" "$(rules_kt draw b)"
    check "--theirs-first: theirs, then ours" makes "$(rules_kt draw b a)" "$(rules_kt draw)" "$(rules_kt draw a)" "$(rules_kt draw b)" --theirs-first
    check "a line one side deleted: for a person" leaves "changed or deleted" "$(rules_kt draw gain)" "$(rules_kt draw)" "$(rules_kt draw gain b)"
    markers= check "markers without the base part: for a person" leaves "without its base part" "$(rules_kt draw)" "$(rules_kt draw a)" "$(rules_kt draw b)"

    # A rule both added is kept once, whatever comment it has; lines inside different rules that are alike stay.
    rule() { printf '    // %s\n    %s.match(s)?.let { m ->\n        val n = number(m) ?: return null\n        return %s(n)\n    }\n' "$@"; }
    check "a rule both added: once" makes "$(rule a MILL mill; rule a SCRY scry; rule b EXILE exile; echo end)" end \
        "$(rule a MILL mill; rule a SCRY scry; echo end)" "$(rule b SCRY scry; rule b EXILE exile; echo end)"
    check "a rule both added, each its own way: for a person" leaves "SCRY.match(s)?.let { m ->" end "$(rule a SCRY scry; echo end)" "$(rule b SCRY scryTwo; echo end)"

    # Git shows a rule added to a function and a new function after it as one addition that ends inside the new function.
    list() { printf '    fun %s(s: String): Step? {\n' "$1"; printf '        %s(s)?.let { return it }\n' "${@:2}"; printf '        return null\n    }\n'; }
    check "ours ends inside a new function: theirs goes first" makes "$(list modify old b a; list aEffect a2)" \
        "$(list modify old)" "$(list modify old a; list aEffect a2)" "$(list modify old b)"
    check "both end inside new functions: for a person" leaves "close something they didn't open" \
        "$(list modify old)" "$(list modify old a; list aEffect a2)" "$(list modify old b; list bEffect b2)"
    check "a line going on with the statement above it: for a person" leaves "don't begin alike" \
        "$(printf 'val a = text\n    .trim()\nend')" "$(printf 'val a = text\n    .trim()\n    .lowercase()\nend')" "$(printf 'val a = text\n    .trim()\nval b = 1\nend')"

    # A base line neither side touched, inside the conflict (git cuts conflicts closer; other tools don't).
    printf '%s\n' '<<<<<<< ours' '    a,' '    kept,' '    c,' '||||||| base' '    kept,' '=======' '    b,' '    kept,' '    d,' '>>>>>>> theirs' >"$c/f.kt"
    python3 "$here/scripts/lib/additions-merge.py" "$c/f.kt" >/dev/null
    check "additions around a line both kept" eval '[ "$(xargs <"$c/f.kt")" = "a, b, kept, c, d," ]'
}

case_sync() { # sync-master.sh merging master into a set branch: a clash on VERSION or of added rules is resolved, anything
    # more stops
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
    to_master "$sentences=$(rules_kt draw gain masters)"
    set_branch jkl "$sentences=$(rules_kt draw gain jkl)" "$parser=$(parser_kt 14 base)"
    git -C "$c/repo" branch lane/jkl set/jkl
    check "added rules and VERSION: merged with master, a line for each" eval '[ "$(sync_rc jkl)" = 0 ] && set_version jkl 15 &&
        git -C "$c/set-jkl" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-jkl" status --porcelain)" ] &&
        grep -qx "Resolved the parser.s VERSION conflict with master: VERSION 14 and 11 -> 15" "$out-jkl" &&
        grep -qx "Resolved the conflict with master in Sentences.kt: both sides. additions kept in 1 place" "$out-jkl"'
    check "master's rules first" eval '[ "$(rules_in set/jkl "$sentences")" = "draw gain masters jkl" ]'
    gate jkl --light --extra ":core:jvmTest" # the branch as it was before the sync: the gate was merging it meanwhile
    await jkl
    echo next >"$c/set-jkl/core/next.txt" && git -C "$c/set-jkl" add -A && git -C "$c/set-jkl" commit -qm "set jkl, next chunk"
    check "the gate made the same files of the same two commits, so the branch's next merge is clean" eval 'exits jkl 0 &&
        git -C "$c/repo" diff --quiet master set/jkl -- "$sentences" "$parser" &&
        git -C "$c/repo" merge-tree --write-tree master set/jkl >/dev/null'
    set_branch mno "$sentences=$(rules_kt draw gains mno)" "$parser=$(parser_kt 12 base)"
    check "a rule both had changed by the branch: 4, the merge aborted, nothing said resolved" eval '[ "$(sync_rc mno)" = 4 ] && set_version mno 12 &&
        ! git -C "$c/set-mno" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-mno" status --porcelain)" ] && ! grep -q "^Resolved" "$out-mno"'
}

case_daemon_lost() { # a build that lost its Kotlin daemon mid-compile passes without its tests: it runs once more, and
    # losing the daemon again fails the gate
    setup daemon_lost
    lane a core/lane-a.txt
    echo 1 >"$LOST"
    gate a --light --extra ":core:jvmTest"
    await a
    check "a lost daemon: the check ran twice, then merged" eval 'exits a 0 && in_master a && stages "a | :core:jvmTest" "a | :core:jvmTest"'
    check "it says why it ran again" said a "the Kotlin daemon was lost mid-compile"
    lane b core/lane-b.txt
    echo 2 >"$LOST" && : >"$STAGES"
    gate b --light --extra ":core:jvmTest"
    await b
    check "lost twice: exit 5, not merged" eval 'exits b 5 && ! in_master b'
    check "it says the tests may not have run" said b "lost mid-compile again"
}

case_daemon() { # every build starts with a fresh Kotlin daemon: the gate stops its own of the build before, and no other
    setup daemon
    local other own
    bash -c 'sleep 120; :' daemon -Datw.kotlin.daemon=merge-gate "-Datw.kotlin.daemon.worktree=$ATW_GATE_WORKTREE-other" 9>&- &
    other=$!
    echo $other >"$DAEMONS"
    lane a core/lane-a.txt
    gate a --light --extra ":core:jvmTest" --extra ":core:compileKotlinWasmJs"
    await a
    check "both stages ran, merged" eval 'exits a 0 && in_master a && stages "a | :core:jvmTest" "a | :core:compileKotlinWasmJs"'
    mapfile -t own < <(sed 1d "$DAEMONS")
    check "each stage had a daemon of its own" [ ${#own[@]} = 2 ]
    check "it says which it stopped, once" eval '[ "$(grep -c "stopped the gate.s Kotlin daemon" "$c/out/a")" = 1 ] && said a "(pid ${own[0]},"'
    check "none of them is left after the gate" eval '! kill -0 ${own[0]} 2>/dev/null && until_true 5 eval "! kill -0 ${own[1]} 2>/dev/null"'
    check "another worktree's daemon still runs" kill -0 $other
    kill $other
}

case_fixture() { # lanes adding test cards, queued together: the fixture is recorded again on the merge, also beside VERSION
    setup fixture
    lane a "$fixture=$(fixture_json byhand card-a)" e2e/card-a
    lane b "$fixture=$(fixture_json byhand card-b)" e2e/card-b "$parser=$(parser_kt 12 base)"
    lane d "$fixture=$(fixture_json byhand card-d)" e2e/card-d "$parser=$(parser_kt 14 base)"
    lane e "$fixture=$(fixture_json byhand card-e)" e2e/card-e core/same.txt="from e"
    lane f "$fixture=$(fixture_json "by f" card-f)" e2e/card-f
    lane g "$fixture=$(fixture_json byhand card-g)" e2e/card-g "$sentences=$(rules_kt draw gain gDig)"
    local said="merge-gate: Re-recorded the test-card fixture after a conflict with master" name before
    hold
    gate a --light --extra ":core:jvmTest"
    gate b --light --extra ":core:jvmTest"
    check "both queued" until_true 20 queued 2
    let_go
    await a b
    check "both exit 0, both in master, one merge commit each, pushed" eval 'exits a 0 && exits b 0 && in_master a && in_master b && first_parents 2 && pushed'
    check "master's fixture holds both cards" eval '[ "$(git -C "$c/repo" show "master:$fixture")" = "$(fixture_json byhand card-a card-b)" ]'
    check "recorded once, before the one shared check" eval '[ "$(grep -c testCards=record "$STAGES")" = 1 ] && [ "$(wc -l <"$STAGES")" = 2 ] && tail -1 "$STAGES" | grep -q ":core:jvmTest"'
    check "both gates say so" eval 'grep -qx "$said" "$c/out/a" && grep -qx "$said" "$c/out/b"'
    : >"$NORECORD"
    before=$(git -C "$c/repo" rev-parse master)
    gate d --light --extra ":core:jvmTest"
    await d
    check "recording fails: 4, saying why, master untouched" eval 'exits d 4 && said d "recording the test-card fixture again after a conflict with master failed" &&
        said d "theFixtureHoldsTheTestCards FAILED" && ! said d "Re-recorded" && ! said d "resolved" && [ "$(git -C "$c/repo" rev-parse master)" = "$before" ]'
    rm -f "$NORECORD"
    gate d --light --extra ":core:jvmTest"
    await d
    check "with the parser's VERSION: both resolved" eval 'exits d 0 && in_master d && version_is 15 && grep -qx "$said" "$c/out/d" && said d "VERSION 12 and 14 -> 15" &&
        [ "$(git -C "$c/repo" show "master:$fixture")" = "$(fixture_json byhand card-a card-b card-d)" ]'
    to_master core/same.txt="from master" "$sentences=$(rules_kt draw gain masters)"
    : >"$STAGES"
    for name in e f g; do gate $name --light --extra ":core:jvmTest"; await $name; done
    check "with another file clashing: 4, naming both, nothing recorded" eval 'exits e 4 && said e "conflict with master in: core/same.txt $fixture"'
    check "a hand-edited set the branch changed: 4, naming it" eval 'exits f 4 && said f "the branch changed what isn'"'"'t recorded from TestCards (set TST)"'
    check "with the parser's rule lists: 4" eval 'exits g 4 && said g "$fixture"'
    check "no build for any of them, the queue empty" eval '[ ! -s "$STAGES" ] && drained'
}

case_sync_fixture() { # the same in sync-master.sh
    setup sync_fixture
    local sync=$here/arcanum-tools/set-work/bin/sync-master.sh out=$c/out/sync said="Re-recorded the test-card fixture after a conflict with master"
    set_branch() { # set_branch <code> <path=text>...: set/<code> off start in its own worktree, its base snapshot master's
        local code=$1 f; shift
        git -C "$c/repo" worktree add -q -b "set/$code" "$c/set-$code" start
        for f in "$@"; do mkdir -p "$c/set-$code/$(dirname "${f%%=*}")"; echo "${f#*=}" >"$c/set-$code/${f%%=*}"; done
        git -C "$c/set-$code" add -A && git -C "$c/set-$code" commit -qm "set $code"
        mkdir -p "$HOME/projects/atw-cache/set-plans/${code^^}"
        git -C "$c/repo" rev-parse master >"$HOME/projects/atw-cache/set-plans/${code^^}/parser-base.ref"
    }
    sync_rc() { (cd "$c/set-$1" && "$sync" "${1^^}") >"$out-$1" 2>&1; echo $?; }
    synced() { git -C "$c/set-$1" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-$1" status --porcelain)" ]; }
    aborted() { ! git -C "$c/set-$1" merge-base --is-ancestor master HEAD && [ -z "$(git -C "$c/set-$1" status --porcelain)" ]; }
    mkdir -p "$c/repo/e2e"
    to_master "$fixture=$(fixture_json "by master" card-m)" e2e/card-m "$parser=$(parser_kt 11 base)" core/same.txt="from master"
    set_branch abc "$fixture=$(fixture_json byhand card-a)" e2e/card-a
    : >"$NORECORD"
    check "recording fails: 4, saying why, the merge aborted" eval '[ "$(sync_rc abc)" = 4 ] && aborted abc && grep -q "^Recording the test-card fixture again failed" "$out-abc" && ! grep -qx "$said" "$out-abc"'
    rm -f "$NORECORD"
    check "the fixture only: merged, both cards, master's hand-edited set, said so" eval '[ "$(sync_rc abc)" = 0 ] && synced abc && grep -qx "$said" "$out-abc" &&
        [ "$(cat "$c/set-abc/$fixture")" = "$(fixture_json "by master" card-a card-m)" ]'
    set_branch def "$fixture=$(fixture_json byhand card-d)" e2e/card-d "$parser=$(parser_kt 14 base)"
    check "with the parser's VERSION: both resolved" eval '[ "$(sync_rc def)" = 0 ] && synced def && grep -qx "$said" "$out-def" &&
        grep -q "VERSION 14 and 11 -> 15" "$out-def" && [ "$(cat "$c/set-def/$fixture")" = "$(fixture_json "by master" card-d card-m)" ]'
    : >"$STAGES"
    set_branch ghi "$fixture=$(fixture_json byhand card-g)" e2e/card-g core/same.txt="from ghi"
    check "with another file: 4, the merge aborted" eval '[ "$(sync_rc ghi)" = 4 ] && aborted ghi'
    set_branch jkl "$fixture=$(fixture_json "by jkl" card-j)" e2e/card-j
    check "a hand-edited set the branch changed: 4, naming it" eval '[ "$(sync_rc jkl)" = 4 ] && aborted jkl && grep -q "(set TST)" "$out-jkl"'
    check "no build for either" eval '[ ! -s "$STAGES" ]'
}

all=(two three conflict red culprit culprit_own culprit_names crash stop old version version_other sentences sentences_version
    additions sync daemon_lost daemon fixture sync_fixture)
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
