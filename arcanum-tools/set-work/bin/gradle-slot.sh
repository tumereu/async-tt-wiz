#!/usr/bin/env bash
# Runs ./scripts/gradle.sh "$@" once one of the machine-wide heavy-job slots is free, so parallel workers don't run more
# Gradle builds at once than the machine's memory takes. Slots: $ARCANUM_GRADLE_SLOTS (default 2), shared by every
# checkout on this machine through lock files in ~/projects/atw-cache/locks. Waits up to 3 hours.
# A whole :androidApp:testDebugUnitTest (no --tests) also holds the android-suite lock: two of them at once outgrow the
# build cgroup's memory, and the reclaim stalls Robolectric's main thread into AppNotIdle failures.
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
suite=0; filtered=0
for a in "$@"; do
  [[ $a == :androidApp:testDebugUnitTest || $a == androidApp:testDebugUnitTest ]] && suite=1
  [[ $a == --tests || $a == --tests=* ]] && filtered=1
done
if ((suite && !filtered)); then
  exec 8>"$L/android-suite.lock"
  flock -n 8 || { echo "gradle-slot: waiting for another whole androidApp suite to finish" >&2; flock -w 10800 8 || { echo "No android-suite lock for 3 hours" >&2; exit 75; }; }
fi
while :; do
  for ((n = 1; n <= slots; n++)); do
    exec 9>"$L/heavy-$n.lock"
    if flock -n 9; then
      # waits over a minute go to slot-wait.log, so a coordinator can tell whether more slots or fewer workers would help
      ((SECONDS - begin > 60)) && echo "$(date -Is) waited $((SECONDS - begin))s for slot $n of $slots: $PWD" >>"$L/slot-wait.log"
      ((SECONDS - begin > 0)) && echo "gradle-slot: waited $((SECONDS - begin))s for a build slot" >&2
      ./scripts/gradle.sh "$@"; rc=$?; flock -u 9; ((suite && !filtered)) && flock -u 8; exit $rc
    fi
  done
  ((SECONDS > end)) && { echo "No Gradle slot free for 3 hours" >&2; exit 75; }
  sleep 20
done
