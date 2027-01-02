#!/usr/bin/env bash
# Tests set work's background check and merge of chunks (arcanum-tools/set-work/bin/check-and-merge.sh) on a throwaway
# repository, with stubs for set-tests.sh and the merge gate; then the real set-tests.sh --diff with a stub for Gradle's slot
# command: which commit of master it compares with, and its exit codes. HOME is the test's own. About half a minute.
#   scripts/check-and-merge-test.sh
set -u
here=$(cd "$(dirname "$0")/.." && pwd)
root=$(mktemp -d "${TMPDIR:-/tmp}/check-and-merge-test.XXXXXX") || exit 2
export HOME=$root/home GIT_CONFIG_NOSYSTEM=1 ATW_CHECK_POLL=0.2 ATW_CHECK_RETRY=0.2 CONTROL=$root/control RUNS=$root/runs
plan=$HOME/projects/atw-cache/set-plans/ABC
bin=arcanum-tools/set-work/bin
mkdir -p "$plan" "$CONTROL"; : >"$RUNS"
git config --global user.name "Chunk Test"
git config --global user.email chunk-test@example.invalid
git init -q -b master "$root/repo"; cd "$root/repo" || exit 2
mkdir -p $bin scripts/lib
cp "$here/$bin/"{check-and-merge.sh,merge-to-master.sh,model-changes.py} $bin/
# The check: a commit with the file broken fails; $CONTROL/hold-check holds it. It leaves a daemon behind, as Gradle does.
cat >$bin/set-tests.sh <<'STUB'
#!/usr/bin/env bash
echo "check $(cat chunk) $*" >>"$RUNS"
while [ -e "$CONTROL/hold-check" ]; do sleep 0.1; done
sleep 60 >/dev/null 2>&1 &
echo $! >>"$CONTROL/daemons"
mkdir -p "$ATW_DIFF_OUT" && : >"$ATW_DIFF_OUT/base.snapshot" && : >"$ATW_DIFF_OUT/parser-diff.txt"
[ ! -e broken ] || { echo "FooTest.bar: expected 1"; exit 1; }
if [ -e changed ]; then echo "parserDiff supported cards changed outside ABC: 2 Ox, Elk"; exit 6; fi
echo "parserDiff supported cards changed outside ABC: 0 "
STUB
# The gate: $CONTROL/gate holds its next exit code other than 0, $CONTROL/hold-gate holds it.
cat >scripts/merge-gate.sh <<'STUB'
#!/usr/bin/env bash
echo "gate $(git show "$1:chunk") $2 $3" >>"$RUNS"
while [ -e "$CONTROL/hold-gate" ]; do sleep 0.1; done
if [ -e "$CONTROL/gate" ]; then rc=$(cat "$CONTROL/gate"); rm "$CONTROL/gate"; echo "merge-gate: said no"; exit "$rc"; fi
git merge -q --no-ff -m "$3" "$1"
STUB
chmod +x $bin/*.sh scripts/*.sh
echo 0 >chunk; git add -A; git commit -q -m start
git worktree add -q -b set/abc "$root/set-abc"
lane=$root/set-abc
chunk() { # chunk <NN> [<file to add, or -file to remove>]: the worker's commit, then its check and merge started
    cd "$lane" && echo "$1" >chunk || return 1
    case ${2:-} in "") ;; -*) rm "${2#-}" ;; *) : >"$2" ;; esac
    git add -A && git commit -q -m "chunk $1" && $bin/check-and-merge.sh abc "$1" >"$root/said" 2>&1
}
tool() { (cd "$lane" && $bin/check-and-merge.sh "$@") >"$root/out" 2>&1; }
until_true() { local end=$((SECONDS + 20)); until eval "$1"; do [ $SECONDS -lt $end ] || return 1; sleep 0.1; done; }
result() { cat "$plan"/checks/*-"$1"/result 2>/dev/null; }
in_master() { git -C "$root/repo" log --first-parent --format=%s master | grep -qx "Merge branch 'set/abc' ($1)"; }
failures=0
check() { if eval "$2"; then echo "  ok    $1"; else echo "  FAIL  $1"; failures=$((failures + 1)); fi; }

: >"$CONTROL/hold-check"
chunk 01
check "started in the background, the next worker may start" 'grep -q "start the next worker now" "$root/said" && until_true "grep -q \"check 01 abc --diff\" \"\$RUNS\""'
chunk 02
check "a second one waits for its turn" 'grep -q "start the next worker now" "$root/said" && sleep 1 && ! grep -q "check 02" "$RUNS"'
chunk 03
check "three in flight: wait" 'grep -q "3 in the background: start the next worker when" "$root/said"'
check "one chunk twice at once: refused" '! tool abc 03 && grep -q "being checked already" "$root/out"'
check "--status while they run: exit 1" '! tool --status abc && grep -q "^01 (.*): checking" "$root/out" && grep -q "^03 (.*): waiting" "$root/out"'
: >"$CONTROL/hold-gate"; rm "$CONTROL/hold-check"
check "the next check runs beside the merge, the next merge waits for it" \
    'until_true "grep -q \"check 03\" \"\$RUNS\"" && sleep 1 && [ "$(grep -c ^gate "$RUNS")" = 1 ]'
rm "$CONTROL/hold-gate"
check "--wait returns with a result" 'tool --wait abc && grep -q "^01 (.*): merged as [0-9a-f]" "$root/out"'
check "all merged, in order, each with its own merge" 'until_true "result 03 | grep -q merged" && in_master 01 && in_master 03 &&
    [ "$(grep ^gate "$RUNS" | cut -d" " -f2 | xargs)" = "01 02 03" ]'
check "--wait then prints the rest, and nothing twice" 'tool --wait abc && grep -q "^03 .*merged" "$root/out" && ! grep -q "^01 " "$root/out" &&
    tool --wait abc && [ "$(cat "$root/out")" = "0 in the background" ]'
check "--status when all are in master: exit 0" 'tool --status abc'
check "a line each in the coordinator's log" '[ "$(grep -c "check-and-merge 0[123] (.*): merged" "$plan/coordinator-log.md")" = 3 ]'
check "the snapshots are gone, the report kept" '[ ! -e "$plan"/checks/001-01/diff/base.snapshot ] && [ -e "$plan"/checks/001-01/diff/parser-diff.txt ]'

chunk 04 broken; chunk 05 -broken
check "a failed check: not merged, the end of its log; the one with the fix merges both" \
    'until_true "result 05 | grep -q merged" && result 04 | grep -q "FAILED its check" && result 04 | grep -q "FooTest.bar" && ! in_master 04 && in_master 05'
check "--status says so: exit 0" 'tool --status abc && grep -q "^04 .*FAILED.*in master since" "$root/out"'
chunk 06 changed
check "changed cards: merged, and listed to check" 'until_true "result 06 | grep -q Elk" && in_master 06 && result 06 | grep -q "each to check against its text"'
echo 4 >"$CONTROL/gate"; chunk 07
check "a conflict with master: said so" 'until_true "result 07 | grep -q \"conflict with master\"" && result 07 | grep -q "said no" && ! tool --status abc'
echo 3 >"$CONTROL/gate"; chunk fixes-1
check "master's checkout not ready: tried again" 'until_true "result fixes-1 | grep -q merged" && tool --status abc'
: >"$CONTROL/hold-check"; chunk 08; : >"$lane/left"
check "an untracked file: refused" '! tool abc 09 && grep -q "Commit first" "$root/out"'
rm "$lane/left"
until_true 'grep -q "check 08" "$RUNS"'; chunk 09
kill -- "-$(cat "$plan"/checks/*-08/pid)"; rm "$CONTROL/hold-check"
check "one that was killed doesn't hold the next" 'until_true "result 09 | grep -q merged"'
check "it shows as stopped" 'tool --status abc; grep -q "^08 (.*): stopped, but in master" "$root/out"'
xargs kill <"$CONTROL/daemons" 2>/dev/null

# The real set-tests.sh: the slot stub's snapshot is the commit it is taken of.
git init -q -b master "$root/diff"; cd "$root/diff" || exit 2
mkdir -p $bin scripts/lib arcanum-parser
cp "$here/$bin/"*.{sh,py} $bin/; cp "$here/scripts/lib/changed-tests.py" scripts/lib/
cat >$bin/gradle-slot.sh <<'STUB'
#!/usr/bin/env bash
for a in "$@"; do case $a in -PparserOutputs=*) out=${a#*=} ;; esac; done
if [[ " $* " == *" --args=snapshot "* ]]; then git rev-parse HEAD | tee "$out/parser-models.snapshot" >>"$RUNS"; echo "Parsed 1 cards"; exit 0; fi
results() { mkdir -p "$1" && echo '<testsuite><testcase classname="x.T" name="t"/></testsuite>' >"$1/$2"; }
printf '#\nid\tOx\tsupported\tread\t%s\n' "${MODEL:-a}" >"$out/base.current.snapshot"
results arcanum-parser/build/test-results/jvmTest TEST-x.T.xml
results arcanum-tools/build/test-results/test TEST-arcanum.tools.InventedNamesTest.xml
changed=0; [ -z "${FAILS:-}" ] || changed=1
printf 'Supported sets, changed: %s\n' "$changed" >"$out/parser-diff.txt"
[ $changed = 0 ] || echo "  Ox at 1" >>"$out/parser-diff.txt"
for task in ${FAILS:-}; do printf "* What went wrong:\nExecution failed for task '%s'.\n" "$task"; done
[ -z "${FAILS:-}" ] || { echo "BUILD FAILED in 1s"; exit 1; }
STUB
printf '#!/bin/sh\n' >scripts/gradle.sh; chmod +x scripts/gradle.sh $bin/*.sh; : >settings.gradle.kts
echo '*.xml' >.gitignore
echo '[{"name": "Elk"}]' >"$plan/cards.json"
git add -A; git commit -q -m start
git checkout -q -b set/abc; git commit -q --allow-empty -m one
git checkout -q master; git commit -q --allow-empty -m other; synced=$(git rev-parse master)
echo x >file; git add file; git commit -q -m "synced"; synced=$(git rev-parse master)
git checkout -q set/abc; git merge -q --no-edit master; one=$(git rev-parse HEAD)
git checkout -q master; echo y >file; git commit -qam later; git merge -q --no-ff -m "Merge branch 'set/abc' (01)" "$one"
git checkout -q set/abc; git commit -q --allow-empty -m two
set_tests() { ATW_DIFF_OUT=$root/diff-out $bin/set-tests.sh abc --diff >"$root/out" 2>&1; echo $?; }
: >"$RUNS"
check "--diff compares with the newest state of master in the commit" '[ "$(set_tests)" = 0 ] && [ "$(cat "$root/diff-out/base.snapshot")" = "$synced" ]'
check "the next one has that snapshot from the cache" '[ "$(set_tests)" = 0 ] && [ "$(wc -l <"$RUNS")" = 1 ]'
check "only the comparison's gate failed: exit 6, the card named" \
    'export FAILS=:arcanum-tools:parserDiff; [ "$(set_tests)" = 6 ] && grep -q "changed outside ABC: 1 Ox" "$root/out"'
explain() { $bin/check-and-merge.sh --explain abc "$@" >"$root/out" 2>&1; }
closes() { (cd "$lane" && $bin/merge-to-master.sh abc) >"$root/out" 2>&1; }
check "the changed card is listed without a reason: --status and the close fail, naming it" \
    '! tool --status abc && grep -q "Ox (supported" "$root/out" && ! closes && grep -q "Ox (supported" "$root/out" && grep -q "can.t close" "$root/out"'
check "no reason, or a card that isn't listed: refused" '! explain " " Ox && ! explain why Elk && ! tool --status abc'
check "with a reason: both pass, also when the same change is found again" \
    'explain "its text says so" Ox && [ "$(set_tests)" = 6 ] && tool --status abc && closes'
check "its model changed again: listed again" 'export MODEL=b; [ "$(set_tests)" = 6 ] && ! tool --status abc && explain "the fix" Ox && tool --status abc'
check "a test failed too: not 6" 'export FAILS=":arcanum-parser:jvmTest :arcanum-tools:parserDiff"; [ "$(set_tests)" = 1 ]'

if [ $failures = 0 ]; then rm -rf "$root"; echo "all passed"; else echo "$failures failed; see $root"; exit 1; fi
