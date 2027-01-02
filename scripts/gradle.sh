#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# This WSL host needs IPv4-scoped tooling sockets. Do not alter the product network
# stack or machine-wide settings; test/worker JVMs inherit only this invocation.
if grep -qi microsoft /proc/sys/kernel/osrelease 2>/dev/null; then
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.net.preferIPv4Stack=true"
fi
# glibc keeps freed native memory in up to 96 pools on this machine (8 a core): 0.6-0.7 GB in each of androidApp's test
# JVMs (2027-01-02).
export MALLOC_ARENA_MAX=${MALLOC_ARENA_MAX:-2}
# Run builds (and the Gradle/Kotlin daemons and test JVMs they start) in their own capped user slice, so
# memory pressure kills a build instead of the whole terminal session that launched it.
# ATW_NO_BUILD_SLICE=1 opts out. OOMPolicy=continue: an OOM kill ends only the killed process, not the whole scope, since
# the Gradle and Kotlin daemons other builds share live in the scope of whichever build started them.
if [[ -z ${ATW_NO_BUILD_SLICE:-} ]] && ! grep -q atw-build.slice /proc/self/cgroup 2>/dev/null &&
    command -v systemd-run >/dev/null && systemctl --user cat atw-build.slice >/dev/null 2>&1; then
    exec systemd-run --user --scope --quiet --collect --slice=atw-build.slice -p OOMPolicy=continue ./gradlew "$@"
fi
exec ./gradlew "$@"
