#!/usr/bin/env bash
# Tests set work's build slots (arcanum-tools/set-work/bin/gradle-slot.sh) on a throwaway checkout whose Gradle is a stub,
# with locks, a queue and a memory reading of the test's own: no real build, slot or daemon is touched. The cases run side
# by side, about 20 seconds in all. A failed run keeps its folder (named at the end) for a look.
#   scripts/gradle-slot-test.sh [case...]    cases: room default order gate suite real lost lost_twice stale hung silent_test
#                                            other_heap stopped old (default: all)
set -u
here=$(cd "$(dirname "$0")/.." && pwd)
slot_script=$here/arcanum-tools/set-work/bin/gradle-slot.sh
small=":arcanum-tools:setPlan" # asks for 5 GB
large=":webApp:webDist" # asks for 7 GB

setup() { # setup <case>: its checkout (the stub notes each run's name, sleeps $SLEEP s and does what the file plan's next line says)
    c=$root/$1
    mkdir -p "$c/repo/scripts" "$c/locks" "$c/cgroup"
    export ATW_LOCKS=$c/locks ATW_SLOT_POLL=0.2 ATW_BUILD_CGROUP=$c/cgroup
    echo "anon 0" >"$c/cgroup/memory.stat"
    echo 14 >"$c/locks/build-memory-gb"
    : >"$c/repo/settings.gradle.kts"
    echo "org.gradle.jvmargs=-Xmx3g" >"$c/repo/gradle.properties"
    cat >"$c/repo/scripts/gradle.sh" <<'EOF'
#!/usr/bin/env bash
c=$(dirname "$ATW_LOCKS")
printf '%s\n' "$*" >>"$c/args"
echo "start $NAME" >>"$c/events"
plan=$(head -1 "$c/plan-$NAME" 2>/dev/null); sed -i 1d "$c/plan-$NAME" 2>/dev/null
case $plan in
    lost) echo "e: Connection to the Kotlin daemon has been unexpectedly lost."; exit 1 ;;
    stale) echo "e: Incremental compilation failed"; exit 1 ;;
    hang) exec sleep 60 ;;
    *) sleep "${SLEEP:-0.1}"; echo "BUILD SUCCESSFUL" ;;
esac
echo "end $NAME" >>"$c/events"
EOF
    chmod +x "$c/repo/scripts/gradle.sh"
}
build() { # build <name> <tasks...>: in the background, its output in $c/<name>.out and its exit code in $c/<name>.rc
    local name=$1; shift
    (cd "${DIR:-$c/repo}" && NAME=$name "$slot_script" "$@" >"$c/$name.out" 2>&1; echo $? >"$c/$name.rc") &
}
until_true() { local i; for ((i = 0; i < 100; i++)); do eval "$1" && return 0; sleep 0.1; done; return 1; }
started() { grep -qx "start $1" "$c/events" 2>/dev/null; }
exits() { until_true "[ -s $c/$1.rc ]" && [ "$(cat "$c/$1.rc")" = "$2" ]; }
runs() { [ "$(grep -cx "start $1" "$c/events")" = "$2" ]; }
check() { if eval "$2"; then echo "ok    $name: $1"; else echo "FAIL  $name: $1"; bad=1; fi; }
SLEEP=; export SLEEP

case_room() { # builds start while their memory fits, whatever slots the caller names
    echo 15 >"$c/locks/build-memory-gb"
    export SLEEP=4 ARCANUM_GRADLE_SLOTS=1
    build a $small; build b $small; build d $small; build e $small
    until_true '[ "$(grep -c start "$c/events")" = 3 ]'; sleep 0.5
    check "three small ones run at once, the fourth waits" '[ "$(grep -c start "$c/events")" = 3 ]'
    wait
    check "then it runs too" '[ "$(grep -c end "$c/events")" = 4 ]'
    check "each slot has its own daemons' folder" '[ "$(grep -o "kotlin-[0-9]" "$c/args" | sort -u | wc -l)" = 3 ]'
    check "nothing is left behind" '[ -z "$(ls "$c/locks/queue")$(ls "$c/locks" | grep -e need -e gradle-out)" ]'
}
case_default() { # with no setting: four small ones fit beside a large one, nothing beside four large ones
    rm "$c/locks/build-memory-gb"; export SLEEP=4
    build a $large; build b $small; build d $small; build g $small; build h $small
    check "a large and four small ones run at once" 'until_true "started a && started b && started d && started g && started h"'
    wait
    build e $large; build f $large; build i $large; build j $large; until_true 'started e && started f && started i && started j'
    build small $small; sleep 0.8
    check "a small one waits for four large ones" '! started small'
    wait
}
case_order() { # a large build that has no room yet isn't passed by later small ones
    export SLEEP=5
    build a $large; build b $small; until_true 'started a && started b'
    build big $large; until_true '[ "$(ls "$c/locks/queue" | wc -l)" = 1 ]'; build late $small
    wait
    check "the larger, older one started first" '[ "$(grep start "$c/events" | tail -2 | xargs)" = "start big start late" ]'
}
case_gate() { # the merge gate goes ahead of those waiting
    export SLEEP=5
    mkdir "$c/merge-gate-x"; cp -r "$c/repo/." "$c/merge-gate-x"
    build a $large; build b $large; until_true 'started a && started b'
    build waiting $large; until_true '[ "$(ls "$c/locks/queue" | wc -l)" = 1 ]'; DIR=$c/merge-gate-x build gate $large
    wait
    check "it started before the one that waited longer" '[ "$(grep start "$c/events" | sed -n 3p)" = "start gate" ]'
}
case_suite() { # a second whole androidApp suite waits for the first, and lets others pass
    export SLEEP=4
    build a :androidApp:testDebugUnitTest; until_true 'started a'
    build b :androidApp:testDebugUnitTest; sleep 0.5; build small $small
    check "the other build passed it" 'until_true "started small" && ! started b'
    wait
    check "it ran after the first" 'exits b 0 && grep -q "another whole androidApp suite" "$c/b.out"'
}
case_real() { # memory really in use counts, but never stops the only build
    echo "anon $((20 * 2 ** 30))" >"$c/cgroup/memory.stat"
    export SLEEP=4
    build a $small; until_true 'started a'; build b $small; sleep 0.8
    check "one runs, the other waits for it" 'started a && ! started b'
    wait
    check "then it runs" 'exits b 0'
}
case_lost() { # a lost Kotlin daemon: once more, without clearing anything
    printf 'lost\n' >"$c/plan-a"; mkdir -p "$c/repo/core/build/classes"
    build a $small; wait
    check "ran twice, passes" 'exits a 0 && runs a 2'
    check "says why, and keeps what was compiled" 'grep -q "lost mid-compile: running once more" "$c/a.out" && [ -d "$c/repo/core/build/classes" ]'
}
case_lost_twice() {
    printf 'lost\nlost\n' >"$c/plan-a"
    build a $small; wait
    check "fails after the second time" 'exits a 1 && runs a 2 && grep -q "again: failing" "$c/a.out"'
}
case_stale() { # stale incremental caches: cleared, once more
    printf 'stale\n' >"$c/plan-a"; mkdir -p "$c/repo/core/build/kotlin"
    build a $small; wait
    check "ran twice without the caches, passes" 'exits a 0 && runs a 2 && [ ! -d "$c/repo/core/build/kotlin" ]'
}
case_hung() { # no output and no test running: stopped, once more
    export ATW_BUILD_STALL=2
    printf 'hang\n' >"$c/plan-a"
    build a $small; wait
    check "stopped and ran again" 'exits a 0 && runs a 2 && grep -q "stopped the build as hung" "$c/a.out"'
    check "slot-wait.log says so" 'grep -q "stopped a hung build" "$c/locks/slot-wait.log"'
}
case_silent_test() { # a silent build with a test JVM running is left alone
    export ATW_BUILD_STALL=1 SLEEP=4
    # a stand-in for the slot's Gradle daemon, with a child that stands for the test JVM
    mkdir -p "$c/bin"; ln -s "$(command -v bash)" "$c/bin/java"
    "$c/bin/java" -c 'sleep 25; :' "-XX:ErrorFile=$c/locks/kotlin-1/hs_err_%p.log" -Xmx1536m GradleDaemon &
    local daemon=$!
    build a $small
    check "it ran to its end, once" 'exits a 0 && runs a 1'
    pkill -P $daemon; kill $daemon
}
case_other_heap() { # an idle Gradle daemon the build can't use, its heap being another, is stopped
    mkdir -p "$c/bin"; ln -s "$(command -v bash)" "$c/bin/java"
    "$c/bin/java" -c 'sleep 25; :' "-XX:ErrorFile=$c/locks/kotlin-1/hs_err_%p.log" -Xmx2g GradleDaemon &
    local daemon=$!
    build a $small
    check "it is gone when the build has run" 'exits a 0 && ! kill -0 '$daemon' 2>/dev/null'
    pkill -P $daemon; kill $daemon 2>/dev/null
}
case_stopped() { # stopping gradle-slot.sh stops its build and frees the slot
    printf 'hang\n' >"$c/plan-a"
    build a $small; until_true 'started a'
    pkill -TERM -P "$(jobs -p | head -1)" # the script, in the background shell that runs it
    wait
    check "the build is gone and the slot free" 'flock -n "$c/locks/heavy-1.lock" true && [ -z "$(ls "$c/locks/queue")$(ls "$c/locks" | grep -e need -e gradle-out)" ]'
}
case_old() { # tickets and slots of copies of the script from before: their tickets aren't waited for, a slot held empty counts nothing
    : >"$c/locks/queue/1-$$"
    flock "$c/locks/heavy-1.lock" sleep 8 & echo "0 $!" >"$c/locks/heavy-1.need"
    sleep 0.3; export SLEEP=3
    build a $large; build b $large
    check "both large ones run" 'until_true "started a && started b"'
    wait
}

if [ "${1:-}" = --one ]; then # one case, in a process of its own
    root=$2 name=$3 bad=0
    setup "$name"; mkdir -p "$c/locks/queue"
    "case_$name"
    exit $bad
fi
[ $# -gt 0 ] || set -- room default order gate suite real lost lost_twice stale hung silent_test other_heap stopped old
root=$(mktemp -d "${TMPDIR:-/tmp}/gradle-slot-test.XXXXXX") || exit 2
pids=()
for t in "$@"; do "$0" --one "$root" "$t" & pids+=($!); done
failures=0
for p in "${pids[@]}"; do wait "$p" || failures=$((failures + 1)); done
if [ $failures = 0 ]; then rm -rf "$root"; echo "all passed"; else echo "$failures of $# cases failed; see $root"; exit 1; fi
