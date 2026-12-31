#!/usr/bin/env bash
# Runs ./scripts/gradle.sh "$@" once one of the machine-wide heavy-job slots is free, so parallel workers don't run more
# Gradle builds at once than the machine's memory takes. Slots: $ARCANUM_GRADLE_SLOTS (default 2), shared by every
# checkout on this machine through lock files in ~/projects/atw-cache/locks. Waits up to 3 hours.
# A whole :androidApp:testDebugUnitTest (no --tests) also holds the android-suite lock: two of them at once outgrow the
# build cgroup's memory, and the reclaim stalls Robolectric's main thread into AppNotIdle failures. It is taken only once a
# slot is free, and the slot given back while another suite runs: a suite waiting in the slot queue with the lock held
# kept the merge gate's suite waiting an hour (2026-12-23).
# Waiters take turns: each writes a ticket in $L/queue, and only the oldest few (one per slot) may try the slots, so a
# build can't lose every 20-second race for hours while newer ones win (a set lane waited 3 hours and timed out,
# 2026-12-23).
# A release's full verify holds every other build while it runs (see held below).
# Run from the repository (or worktree) root.
#   gradle-slot.sh <gradle tasks and options>
set -u
if [ ! -x ./scripts/gradle.sh ] || [ ! -f ./settings.gradle.kts ]; then
  echo "gradle-slot.sh: run it from the repository root (no ./scripts/gradle.sh in $PWD)" >&2
  exit 2
fi
slots=${ARCANUM_GRADLE_SLOTS:-2}
[[ $slots =~ ^[1-9][0-9]*$ ]] || { echo "gradle-slot.sh: ARCANUM_GRADLE_SLOTS must be a positive number, not '$slots'" >&2; exit 2; }
L=$HOME/projects/atw-cache/locks
mkdir -p "$L"
begin=$SECONDS; end=$((SECONDS + 10800))
suite=0; filtered=0; heldtold=0
for a in "$@"; do
  [[ $a == :androidApp:testDebugUnitTest || $a == androidApp:testDebugUnitTest ]] && suite=1
  [[ $a == --tests || $a == --tests=* ]] && filtered=1
done
((suite && !filtered)) && exec 8>"$L/android-suite.lock"
told=0
# The shared Kotlin daemon (5 GB heap) outgrew its heap after hours of three set lanes' builds and failed compiles with
# "GC overhead limit exceeded" (2026-12-16). Before a build, a bloated one (resident past 6 GB) is restarted, but only when
# no other Gradle build outside the merge gate (which compiles with a daemon of its own) is running and could be using it.
restart_bloated_kotlin_daemon() {
  local p d kb
  for p in $(pgrep -f -- 'gradle-wrapper\.jar'); do
    d=$(readlink "/proc/$p/cwd" 2>/dev/null) || continue
    [[ $d == */merge-gate-* ]] || return 0
  done
  for p in $(pgrep -f -- '^[^ ]*/java .*KotlinCompileDaemon'); do
    ps -o args= -p "$p" 2>/dev/null | grep -q -- '-Datw.kotlin.daemon=merge-gate' && continue
    kb=$(ps -o rss= -p "$p" 2>/dev/null) && [ "${kb:-0}" -gt 6291456 ] || continue
    echo "gradle-slot: restarting the shared Kotlin daemon (pid $p, $((kb / 1048576)) GB resident, past its heap)" >&2
    echo "$(date -Is) restarted the shared Kotlin daemon (pid $p, ${kb} kB): $PWD" >>"$L/slot-wait.log"
    kill "$p"
  done
}
Q=$L/queue
mkdir -p "$Q"
ticket=$Q/$(date +%s%N)-$$
: >"$ticket"
trap 'rm -f "$ticket"' EXIT
# 0 when this ticket is among the oldest $slots live ones; tickets of processes that have gone are cleared. The merge
# gate (one at a time, under the merge lock) doesn't queue: it may have a slot of its own (ATW_GRADLE_SLOT).
my_turn() {
  [[ $PWD == */merge-gate-* ]] && return 0
  local t pid ahead=0
  for t in "$Q"/*; do
    [ "$t" = "$ticket" ] && break
    pid=${t##*-}
    if kill -0 "$pid" 2>/dev/null; then ((ahead++)); else rm -f "$t"; fi
  done
  ((ahead < slots))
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
while :; do
  if held; then
    ((heldtold)) || echo "gradle-slot: waiting for the release's full verify to finish ($L/release-hold)" >&2
    heldtold=1; end=$((SECONDS + 10800)); sleep 20; continue
  fi
  my_turn || { ((SECONDS > end)) && { echo "No Gradle slot free for 3 hours" >&2; exit 75; }; sleep 20; continue; }
  for ((n = 1; n <= slots; n++)); do
    exec 9>"$L/heavy-$n.lock"
    if flock -n 9; then
      if ((suite && !filtered)) && ! flock -n 8; then
        flock -u 9
        ((told)) || echo "gradle-slot: waiting for another whole androidApp suite to finish" >&2
        told=1; break
      fi
      # waits over a minute go to slot-wait.log, so a coordinator can tell whether more slots or fewer workers would help
      ((SECONDS - begin > 60)) && echo "$(date -Is) waited $((SECONDS - begin))s for slot $n of $slots: $PWD" >>"$L/slot-wait.log"
      ((SECONDS - begin > 0)) && echo "gradle-slot: waited $((SECONDS - begin))s for a build slot" >&2
      rm -f "$ticket"
      restart_bloated_kotlin_daemon
      # Stale Kotlin incremental caches ("Incremental compilation failed") say nothing about the change: the caches are
      # cleared and the build runs once more in the same slot, as the merge gate does (workers lost hours to it, 2026-12-24).
      out=$(mktemp "$L/gradle-out.XXXXXX")
      ./scripts/gradle.sh "$@" 2>&1 | tee "$out"; rc=${PIPESTATUS[0]}
      # A Kotlin daemon killed mid-compile makes the plugin compile without it, which can succeed with no classes, so the
      # tests after it run none and the build passes (2026-12-24): once more with the caches and classes cleared, and
      # losing the daemon again fails the build.
      if grep -q 'Connection to the Kotlin daemon has been unexpectedly lost' "$out"; then
        echo "gradle-slot: the Kotlin daemon was lost mid-compile (its fallback compile can leave no classes and run no tests): clearing build/kotlin and build/classes and running once more" >&2
        find . \( -path '*/build/kotlin' -o -path '*/build/classes' \) -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        ./scripts/gradle.sh "$@" 2>&1 | tee "$out"; rc=${PIPESTATUS[0]}
        if grep -q 'Connection to the Kotlin daemon has been unexpectedly lost' "$out"; then
          echo "gradle-slot: the Kotlin daemon was lost mid-compile again: failing, as the tests may not have run" >&2
          [ "$rc" != 0 ] || rc=1
        fi
      fi
      if [ "$rc" != 0 ] && grep -q 'Incremental compilation failed' "$out"; then
        echo "gradle-slot: stale Kotlin build cache: clearing build/kotlin and running once more" >&2
        find . -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        ./scripts/gradle.sh "$@"; rc=$?
      fi
      rm -f "$out"
      flock -u 9; ((suite && !filtered)) && flock -u 8; exit $rc
    fi
  done
  ((SECONDS > end)) && { echo "No Gradle slot (or android-suite lock) free for 3 hours" >&2; exit 75; }
  sleep 20
done
