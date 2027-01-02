#!/usr/bin/env bash
# Runs ./scripts/gradle.sh "$@" once the machine has room for one more Gradle build, so parallel workers don't run more at
# once than its memory takes. Shared by every checkout on this machine through $ATW_LOCKS (default
# ~/projects/atw-cache/locks). Waits up to 3 hours.
# Room is counted in memory, not in a number of builds: a build asks for its peak, $need GB (see below), and starts when
# that plus what the running ones asked for fits $L/build-memory-gb (default 28), and that plus what the build cgroup
# really uses fits the cgroup's cap ($cap). The first is more than the cap because peaks are short and seldom meet: two
# large builds side by side, each peaking at 10-12 GB, used 13 GB on average and 20 at most; a small one beside them cost
# the merge gate its compiler within the hour (2027-01-02), so that no longer fits. It starts in one of 5 slots
# ($L/heavy-<n>.lock, held while it runs; $L/heavy-<n>.need says what it asked for).
# Waiters take turns by their tickets in $L/queue, oldest first; the merge gate (one at a time, under the merge lock) is
# always first. Every caller gets the same limits: when each brought its own (ARCANUM_GRADLE_SLOTS, now ignored), a
# waiter that could only try taken slots held up everyone behind it for hours with other slots free (2027-01-01).
# A whole :androidApp:testDebugUnitTest (no --tests) also holds the android-suite lock: two of them at once stalled
# Robolectric's main thread into AppNotIdle failures. While another one runs, a waiting one lets the others pass.
# Each slot has a Gradle and a Kotlin daemon of its own. Kotlin reuses any running daemon with enough heap, whatever the
# JVM arguments name it, unless its run files are in another folder: lanes compiled in the merge gate's daemon, filled
# its heap, and lost their builds each time the gate stopped it (a third of all reruns, 2027-01-01). A build starts with a
# fresh Kotlin daemon, stopped after it; idle slots' Gradle daemons are stopped when another build starts.
# A build whose output stands still for 30 minutes with no test or tool process running is stopped as hung (one held a
# slot for 4 hours, 2027-01-01).
# A release's full verify holds every other build while it runs (see held below).
# Run from the repository (or worktree) root. Its tests: scripts/gradle-slot-test.sh.
#   gradle-slot.sh <gradle tasks and options>
set -u
if [ ! -x ./scripts/gradle.sh ] || [ ! -f ./settings.gradle.kts ]; then
  echo "gradle-slot.sh: run it from the repository root (no ./scripts/gradle.sh in $PWD)" >&2
  exit 2
fi
L=${ATW_LOCKS:-$HOME/projects/atw-cache/locks}
Q=$L/queue
mkdir -p "$Q"
slots=5
total=$(cat "$L/build-memory-gb" 2>/dev/null); [[ $total =~ ^[1-9][0-9]*$ ]] || total=28
cap=24
poll=${ATW_SLOT_POLL:-5} stall=${ATW_BUILD_STALL:-1800}
begin=$SECONDS; end=$((SECONDS + 10800))

# What the build asks for, in GB, and its Kotlin daemon's heap. Large: anything that compiles the app, the server or Wasm,
# and runs of everything. Small: the Arcanum and shared modules' compiles, whole suites and tools. Compiling the whole
# parser and engine test suites, the largest small one, takes 4.1 GB for the Kotlin daemon (at most 2.7 GB of its heap in
# use after a collection) and under 1 for Gradle's; their three test JVMs, which run once the Kotlin daemon has shut
# itself down (gradle.properties), take less (measured 2027-01-02). With 2800 MB that compile spent its time collecting
# garbage: when the suites have grown so far that 3500 does too, raise it, and need with it.
# Gradle's own heap, $own: no build here had more than 430 MB in use in it, but R8 (release builds) needs gradle.properties' 3g.
need=5 heap=3500m own=1536m suite=0 filtered=0 option=
for a in "$@"; do
  if [ "$option" = --tests ]; then option=$a; continue; fi
  option=$a
  case $a in
    --tests|--tests=*) filtered=1 ;;
    :androidApp:testDebugUnitTest|androidApp:testDebugUnitTest) suite=1 need=12 heap=7g ;;
    *Release*|*PersonalTest*) need=12 heap=7g own=3g ;;
    -*) ;;
    *[wW]asm*|*webApp:*|*e2e:*|*androidApp:*|*app-ui:*|*app-engine:*|*server:*|*client-storage:*) need=12 heap=7g ;;
    test|jvmTest|check|build|assemble*) need=12 heap=7g ;;
  esac
done
((filtered)) && suite=0
((suite)) && need=14 # its four test JVMs: 13.3 GB in the merge gate (2027-01-02)
case " $* " in *" help "|*" checkFeatureCatalog ") [[ " $* " == *" :"* ]] || need=3 ;; esac # these compile nothing
((need <= total)) || need=$total
((need <= cap)) || need=$cap

gradle_daemon() { pgrep -f -- "^[^ ]*/java .*-XX:ErrorFile=$L/kotlin-$1/.*GradleDaemon"; }
daemons() { gradle_daemon "$1"; kotlin_daemon "$1"; } # daemons <slot>: its Gradle and Kotlin daemons
kotlin_daemon() { pgrep -f -- "^[^ ]*/java .*KotlinCompileDaemon.*$L/kotlin-$1( |\$)"; }
stop() { # stop <pids...>: waits until they're gone
  local i
  [ $# -gt 0 ] && kill "$@" 2>/dev/null || return 0
  for ((i = 0; i < 20; i++)); do kill -0 "$@" 2>/dev/null || return 0; sleep 0.5; done
  kill -9 "$@" 2>/dev/null
}

# While a release's full verify runs (scripts/full-verify.sh on release/<version>), every other build waits for it,
# merge gates too: it names itself in $L/release-hold. That wait doesn't count toward the 3 hours.
held() {
  local pid
  [ -e "$L/release-hold" ] || return 1
  [[ $PWD == */full-verify-* ]] && return 1
  pid=$(cut -d' ' -f1 "$L/release-hold" 2>/dev/null)
  if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then return 0; fi
  rm -f "$L/release-hold"; return 1
}

# The ticket says what its build needs, or "pass" while it can't start whatever room there is, so the others go by. An
# empty one is from a copy of this script from before 2027-01-02: those look only at the locks.
order=; [[ $PWD == */merge-gate-* ]] && order=0
ticket=$Q/$order$(date +%s%N)-$$
echo "$need" >"$ticket"
slot= build= out=
finish() {
  rm -f "$ticket"
  [ -z "$build" ] || kill "$build" 2>/dev/null # stopped itself (Ctrl-C, TaskStop): the build doesn't go on without it
  [ -z "$out" ] || rm -f "$out" "$out.hung" "$out.pipe"
  [ -z "$slot" ] || rm -f "$L/heavy-$slot.need"
}
trap finish EXIT
trap 'exit 143' TERM INT HUP
my_turn() { # no older ticket waits for room; tickets of processes that have gone are cleared
  local t state
  for t in "$Q"/*; do
    [ "$t" = "$ticket" ] && return 0
    kill -0 "${t##*-}" 2>/dev/null || { rm -f "$t"; continue; }
    state=$(cat "$t" 2>/dev/null)
    [ -z "$state" ] || [ "$state" = pass ] || return 1
  done
}
# Takes a slot (fd 9, its lock) if there is room. Only one waiter looks at a time (fd 5).
admit() {
  local n asked pid used=0 running=0 real free=()
  for ((n = 1; n <= slots; n++)); do
    if flock -n "$L/heavy-$n.lock" true; then free+=("$n"); continue; fi
    asked= pid=
    read -r asked pid 2>/dev/null <"$L/heavy-$n.need"
    # held by an older copy of this script, which doesn't say
    { [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; } || asked=10
    used=$((used + asked))
    ((asked == 0)) || running=$((running + 1)) # 0: a slot held to keep it empty
  done
  ((${#free[@]})) || return 1
  # Nobody builds in the other free slots: their idle Gradle daemons only hold memory.
  # shellcheck disable=SC2046 # pids, one word each
  for n in "${free[@]:1}"; do stop $(daemons "$n"); done
  if ((running)); then
    real=$(awk '$1 == "anon" {print int($2 / 2^30)}' "${ATW_BUILD_CGROUP:-/sys/fs/cgroup/user.slice/user-$UID.slice/user@$UID.service/atw.slice/atw-build.slice}/memory.stat" 2>/dev/null)
    # shellcheck disable=SC2046
    ((used + need <= total && ${real:-0} + need <= cap)) || { stop $(daemons "${free[0]}"); return 1; }
  fi
  ((suite)) && { flock -n 8 || return 1; }
  exec 9>"$L/heavy-${free[0]}.lock"
  flock -n 9 || { ((suite)) && flock -u 8; return 1; }
  slot=${free[0]}
  echo "$need $$" >"$L/heavy-$slot.need"
  rm -f "$ticket"
}
((suite)) && exec 8>"$L/android-suite.lock"
exec 5>"$L/admit.lock"
told=
tell() { [ "$told" = "$1" ] || echo "gradle-slot: waiting $1" >&2; told=$1; }
while :; do
  if held; then
    tell "for the release's full verify to finish ($L/release-hold)"
    end=$((SECONDS + 10800)); sleep "$poll"; continue
  fi
  if ((suite)) && ! { flock -n 8 && flock -u 8; }; then
    tell "for another whole androidApp suite to finish"
    echo pass >"$ticket"
  else
    [ "$(cat "$ticket")" = "$need" ] || echo "$need" >"$ticket"
    if my_turn && flock -w 30 5; then
      admit; rc=$?
      flock -u 5
      [ $rc = 0 ] && break
    fi
  fi
  ((SECONDS > end)) && { echo "No room for a Gradle build (or android-suite lock not free) for 3 hours" >&2; exit 75; }
  sleep "$poll"
done
exec 5>&-
# waits over a minute go to slot-wait.log, so a coordinator can tell whether more memory or fewer workers would help
((SECONDS - begin > 60)) && echo "$(date -Is) waited $((SECONDS - begin))s for slot $slot ($need GB): $PWD" >>"$L/slot-wait.log"
((SECONDS - begin > 0)) && echo "gradle-slot: waited $((SECONDS - begin))s for a build slot" >&2

mkdir -p "$L/kotlin-$slot" "$L/gradle-$slot"
jvmargs=$(sed -n "s/^org\.gradle\.jvmargs=//p" gradle.properties | sed "s/-Xmx[^ ]*/-Xmx$own/")
# An idle Gradle daemon with another heap can't be used by this build: it only holds memory.
for p in $(gradle_daemon "$slot"); do
  tr '\0' '\n' 2>/dev/null <"/proc/$p/cmdline" | grep -qxF -- "-Xmx$own" || stop "$p"
done
# The slot's Gradle daemon is found only through a registry of its own: in the shared one, builds took over each other's
# daemons, and the Kotlin connections left in them (the Kotlin folder, a -D, doesn't keep daemons apart). The error
# file's name marks it on its command line, which shows no -D.
# ATW_KOTLIN_MARK: JVM arguments by which a caller (the merge gate, the full verify) finds its own Kotlin daemon.
# No fallback: without its daemon Kotlin compiled inside Gradle's smaller heap, which ran out after minutes or hours, or
# "passed" with no classes and so no tests (2026-12-24); now the build fails at once and runs again below.
set -- "-Dorg.gradle.daemon.registry.base=$L/gradle-$slot" \
  "-Dorg.gradle.jvmargs=$jvmargs -XX:ErrorFile=$L/kotlin-$slot/hs_err_%p.log -Dkotlin.daemon.custom.run.files.path.for.tests=$L/kotlin-$slot" \
  "-Pkotlin.daemon.jvmargs=-Xmx$heap -XX:+UseG1GC${ATW_KOTLIN_MARK:+ $ATW_KOTLIN_MARK}" -Pkotlin.daemon.useFallbackStrategy=false "$@"

working() { # a test JVM, or a tool the build started, is running: silence is no hang
  local g c
  for g in $(gradle_daemon "$slot"); do
    for c in $(pgrep -P "$g"); do
      ps -o args= -p "$c" | grep -qvE 'KotlinCompileDaemon|Gradle Worker Daemon|aapt2' && return 0
    done
  done
  return 1
}
watch_output() { # stops the build when it hangs
  local p
  while sleep $((stall > 120 ? 10 : 1)); do
    # When memory runs out, the kernel should kill a lane's build before the merge gate's: lanes' daemons are marked for it
    # (oom_score_adj 500), and the slot's Gradle daemon the gate takes over can be a lane's.
    [ -z "$order" ] || for p in $(daemons "$slot"); do echo 0 >"/proc/$p/oom_score_adj"; done
    (($(date +%s) - $(stat -c %Y "$out") < stall)) && continue
    working && continue
    : >"$out.hung"
    # shellcheck disable=SC2046
    stop $(daemons "$slot") "$build"
    return
  done
}
out=$(mktemp "$L/gradle-out.XXXXXX")
run() { # one Gradle run, its output also in $out; sets rc
  local watcher copy
  # shellcheck disable=SC2046
  stop $(kotlin_daemon "$slot")
  rm -f "$out.hung" "$out.pipe"; mkfifo "$out.pipe"
  tee "$out" <"$out.pipe" & copy=$!
  ./scripts/gradle.sh "$@" >"$out.pipe" 2>&1 & build=$!
  watch_output >/dev/null 2>&1 5>&- 6>&- 7>&- 8>&- 9>&- & watcher=$!
  wait "$build"; rc=$?
  build=
  pkill -P "$watcher" 2>/dev/null; kill "$watcher" 2>/dev/null
  wait "$copy"
  [ ! -e "$out.hung" ] || [ "$rc" != 0 ] || rc=1
}
broken() { # the run was stopped as hung, or lost a daemon; says so
  if [ -e "$out.hung" ]; then
    echo "$(date -Is) stopped a hung build, no output for $((stall / 60)) minutes (slot $slot): $PWD" >>"$L/slot-wait.log"
    why="no output for $((stall / 60)) minutes and no test running: stopped the build as hung"
  elif grep -q 'Connection to the Kotlin daemon has been unexpectedly lost' "$out"; then why="the Kotlin daemon was lost mid-compile"
  elif grep -q 'Gradle build daemon disappeared unexpectedly' "$out"; then why="the Gradle daemon was lost"
  else return 1; fi
}
run "$@"
again=
if broken; then
  echo "gradle-slot: $why: running once more" >&2
  again=1
  run "$@"
fi
# Stale Kotlin incremental caches ("Incremental compilation failed", or compile errors after a compile was cut off) say
# nothing about the change: cleared, and the build runs once more, as the merge gate does (workers lost hours to it, 2026-12-24).
if [ "$rc" != 0 ] && ! broken && { grep -q 'Incremental compilation failed' "$out" || { [ -n "$again" ] && grep -q '^e: ' "$out"; }; }; then
  echo "gradle-slot: stale Kotlin build cache: clearing build/kotlin and build/classes and running once more" >&2
  find . \( -path '*/build/kotlin' -o -path '*/build/classes' \) -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
  run "$@"
fi
if broken; then
  echo "gradle-slot: $why again: failing" >&2
  [ "$rc" != 0 ] || rc=1
fi
# shellcheck disable=SC2046
stop $(kotlin_daemon "$slot")
exit "$rc"
