#!/usr/bin/env bash
# Every suite AGENTS.md lists, then the full e2e run, on a commit (default master) in a verify worktree, with the logs in
# <log folder>. It is a release's final check (a release needs it green on its branch). The Kotlin/Wasm test runs and
# parseParity are part of it only there (owner, 2027-01-02); master's rotating runs are scripts/master-verify.sh's.
#   scripts/full-verify.sh <log folder> [<commit, default master>] [--long]
#     --long  adds the Kotlin/Wasm test runs, with the engine's three long random-game classes
#             (-Parcanum.wasmLongGames=true), and parseParity; a release branch (release/<version>) always runs them
#             (owner, 2026-12-01)
# Logs: suites.log and e2e.log (each ends with its exit code), and summary.txt. The worktree is detached at the commit
# and kept between runs ($ATW_VERIFY_WORKTREE, default ~/projects/atw-wt/full-verify-<repository folder>). Builds go
# through the machine-wide heavy-build slots ($ATW_GRADLE_SLOT, default arcanum-tools/set-work/bin/gradle-slot.sh).
# :arcanum-tools:setSupport and :arcanum-tools:parseParity read the pinned MTGJSON file (scripts/catalog-pin.sh verify).
# The e2e run starts even when the suites failed. A run that ran out of memory, was killed or hit a stale Kotlin cache runs once more by itself (the
# summary says so); failing tests don't.
# Exit 0 all green; 1 something failed (see summary.txt); 2 usage or setup.
set -u
usage() { sed -n '2,/^set -u/p' "$0" | sed '$d; s/^# \{0,1\}//' >&2; exit 2; }
logs=; ref=master; wasm=()
# what runs on Kotlin/Wasm; the web client's build (:webApp:webDist) is in every run
wasm_tests=(:core:wasmJsNodeTest :protocol:wasmJsNodeTest :automatum:wasmJsNodeTest :arcanum-api:wasmJsNodeTest
    :arcanum-parser:wasmJsNodeTest :arcanum-engine:wasmJsNodeTest :app-engine:wasmJsNodeTest :app-ui:wasmJsBrowserTest
    :arcanum-tools:parseParity -Parcanum.wasmLongGames=true)
for a in "$@"; do
    case $a in
        --long) wasm=("${wasm_tests[@]}") ;;
        -h|--help|-*) usage ;;
        *) if [ -z "$logs" ]; then logs=$a; elif [ "$ref" = master ]; then ref=$a; else usage; fi ;;
    esac
done
[ -n "$logs" ] || usage
hold=
case $ref in release/*|origin/release/*) wasm=("${wasm_tests[@]}"); hold=1 ;; esac
mkdir -p "$logs" && logs=$(cd "$logs" && pwd) || exit 2
commit=$(git rev-parse -q --verify "$ref^{commit}") || { echo "full-verify: no commit '$ref'" >&2; exit 2; }
common=$(git rev-parse --path-format=absolute --git-common-dir) || exit 2
main=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
wt=${ATW_VERIFY_WORKTREE:-$HOME/projects/atw-wt/full-verify-$(basename "$main")}
git worktree prune
if [ ! -e "$wt/.git" ]; then
    git worktree add -q --detach "$wt" "$commit" || exit 2
else
    [ "$(git -C "$wt" rev-parse --path-format=absolute --git-common-dir 2>/dev/null)" = "$common" ] ||
        { echo "full-verify: $wt is not a worktree of this repository (set ATW_VERIFY_WORKTREE)" >&2; exit 2; }
    git -C "$wt" reset -q --hard && git -C "$wt" clean -qfd && git -C "$wt" checkout -q --detach "$commit" || exit 2
fi
slot=${ATW_GRADLE_SLOT:-$wt/arcanum-tools/set-work/bin/gradle-slot.sh}
# Its own Kotlin daemon (the merge gate has its own too): in the shared one, other builds wear the heap down until the
# web build's Wasm compile runs out of memory. It holds its heap until it idles out, so it stops with the run (left
# running beside other builds, the gate's filled the build slice's memory cap, 2026-11-24).
kotlin="-Pkotlin.daemon.jvmargs=-Xmx6g -Datw.kotlin.daemon=full-verify"
stop_kotlin_daemon() { pgrep -f -- '^[^ ]*/java .*-Datw.kotlin.daemon=full-verify .*KotlinCompileDaemon' | xargs -r kill; }
# A release branch's run holds every other build on the machine's slots for its length (gradle-slot.sh waits while
# $holdfile names a live process): beside the lanes, their gates and other sessions, the 0.3.14 verify lost its build to
# memory twice and took 6 hours (2026-12-31).
holdfile=$HOME/projects/atw-cache/locks/release-hold
[ -z "$hold" ] || { echo "$$ $commit" >"$holdfile"; echo "full-verify: holding other builds while this release run lasts ($holdfile)"; }
finish() { stop_kotlin_daemon; [ -z "$hold" ] || { [ "$(cut -d' ' -f1 "$holdfile" 2>/dev/null)" = "$$" ] && rm -f "$holdfile"; }; }
trap finish EXIT
lost() { # lost <log>: the run lost the Kotlin daemon the last time (gradle-slot.sh runs it once more by itself)
    awk '/^gradle-slot: .*running once more/ {lost = 0} /Connection to the Kotlin daemon has been unexpectedly lost/ {lost = 1}
        END {exit !lost}' "$1"
}
# run <log> <gradle arguments...>: one Gradle run (--continue: what passed is up to date, so a retry runs only the rest).
# A failure that says nothing about the commit runs it once more, as the merge gate's stages do: a stale Kotlin
# incremental cache in the kept worktree, or a build that ran out of memory or was killed (the machine busy with other
# builds; the build slice's memory cap kills with exit 137, a stop is 143). Failing tests never run again.
run() {
    local log=$1; shift
    local name t0=$SECONDS rc
    name=$(basename "$log" .log)
    "$slot" "$kotlin" --continue "$@" > "$log" 2>&1
    rc=$?
    # A Kotlin daemon killed mid-compile makes the plugin compile without it, which can succeed with no classes, so the
    # tests after it run none and the run passes (2026-12-24): once more with the caches and classes cleared, and losing
    # the daemon again fails the run.
    if lost "$log"; then
        echo "full-verify: [$name] the Kotlin daemon was lost mid-compile after $(( (SECONDS - t0) / 60 ))m: clearing build/kotlin and build/classes and running it once more (first log: $log.daemon-lost)" | tee -a "$summary"
        mv "$log" "$log.daemon-lost"
        stop_kotlin_daemon
        find "$wt" \( -path '*/build/kotlin' -o -path '*/build/classes' \) -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        "$slot" "$kotlin" --continue "$@" > "$log" 2>&1
        rc=$?
        if lost "$log"; then
            echo "full-verify: [$name] the Kotlin daemon was lost mid-compile again: failing, as its tests may not have run" | tee -a "$summary"
            [ $rc != 0 ] || rc=1
        fi
    fi
    if [ $rc != 0 ] && grep -q 'Incremental compilation failed' "$log"; then
        echo "full-verify: [$name] stale Kotlin build cache after $(( (SECONDS - t0) / 60 ))m: clearing build/kotlin and running it once more (first log: $log.stale-cache)" | tee -a "$summary"
        mv "$log" "$log.stale-cache"
        find "$wt" -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        "$slot" "$kotlin" --continue "$@" > "$log" 2>&1
        rc=$?
    elif [ $rc = 137 ] || [ $rc = 143 ] || { [ $rc != 0 ] && grep -q -e 'Not enough memory to run compilation' \
            -e 'Gradle build daemon disappeared unexpectedly' -e 'java.lang.OutOfMemoryError' "$log"; }; then
        echo "full-verify: [$name] the build ran out of memory or was killed (exit $rc) after $(( (SECONDS - t0) / 60 ))m: stopping its Kotlin daemon, clearing build/kotlin and running it once more (first log: $log.out-of-memory)" | tee -a "$summary"
        mv "$log" "$log.out-of-memory"
        # Its Kotlin daemon keeps its worn heap between runs, so a retry in it runs out again: stop it first.
        stop_kotlin_daemon
        # A compile killed halfway leaves the incremental caches broken: the retry then fails on "Unresolved reference"s
        # to classes that are there (merge gate, 2026-11-24), so they're cleared too.
        find "$wt" -path '*/build/kotlin' -type d -prune -not -path '*/node_modules/*' -exec rm -rf {} +
        "$slot" "$kotlin" --continue "$@" > "$log" 2>&1
        rc=$?
    fi
    return $rc
}
cd "$wt" || exit 2
summary=$logs/summary.txt
echo "full-verify of $(git log -1 --format='%h %s' "$commit") in $wt, started $(date '+%F %T')" | tee "$summary"
t0=$SECONDS
run "$logs/suites.log" :protocol:jvmTest :core:jvmTest :client-storage:test :server:test :androidApp:testDebugUnitTest \
    :androidApp:assembleDebug :webApp:webDist :arcanum-api:jvmTest :arcanum-parser:jvmTest :arcanum-engine:jvmTest \
    :arcanum-tools:test :automatum:jvmTest :catalog:jvmTest :arcanum-tools:setSupport :androidApp:compileDebugAndroidTestKotlin \
    :app-engine:test :app-ui:test verifyModuleBoundaries "${wasm[@]}"
suites=$?
echo "SUITES rc=$suites" >> "$logs/suites.log"
echo "suites: $([ $suites = 0 ] && echo green || echo "FAILED (exit $suites)") in $(( (SECONDS - t0) / 60 )) min" | tee -a "$summary"
[ $suites = 0 ] || grep -E ' FAILED$|^> Task .* FAILED' "$logs/suites.log" | head -40 | tee -a "$summary"
t1=$SECONDS
run "$logs/e2e.log" :e2e:test
e2e=$?
echo "E2E rc=$e2e" >> "$logs/e2e.log"
echo "e2e: $([ $e2e = 0 ] && echo green || echo "FAILED (exit $e2e)") in $(( (SECONDS - t1) / 60 )) min" | tee -a "$summary"
[ $e2e = 0 ] || { grep -E ' FAILED$' "$logs/e2e.log" | head -40; echo "failure screens and app logs: $wt/e2e/build/e2e/failures/"; } | tee -a "$summary"
[ $suites = 0 ] && [ $e2e = 0 ]
