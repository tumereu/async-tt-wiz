#!/usr/bin/env bash
# Tests the rotating run (scripts/master-verify.sh) on a throwaway repository with a stub for Gradle's slot command: when a
# run starts, what its result says (the first merge that touched a failure's area), --covers, one runner at a time and
# --stop. The results, the locks and the worktree are the test's own. About half a minute.
#   scripts/master-verify-test.sh
set -u
here=$(cd "$(dirname "$0")/.." && pwd)
root=$(mktemp -d "${TMPDIR:-/tmp}/master-verify-test.XXXXXX") || exit 2
export HOME=$root/home GIT_CONFIG_NOSYSTEM=1 ATW_MASTER_VERIFY=$root/results ATW_LOCKS=$root/locks ATW_MASTER_POLL=1 \
    ATW_MASTER_WORKTREE=$root/verify ATW_GRADLE_SLOT=$root/slot PLAN=$root/plan RUNS=$root/runs
mkdir -p "$HOME"; : >"$PLAN"; : >"$RUNS"
git config --global user.name "Verify Test"
git config --global user.email verify-test@example.invalid
# The stub: notes the run. $PLAN's lines are "<word in the tasks> <how it fails>": test, compile, killed (once) or hang.
cat >"$ATW_GRADLE_SLOT" <<'STUB'
#!/usr/bin/env bash
echo "$(git rev-parse HEAD) $*" >>"$RUNS"
while read -r word how; do
    [[ -n $word && "$*" == *"$word"* ]] || continue
    case $how in
        test) mkdir -p engine/build/test-results/jvmTest
            echo '<testsuite><testcase classname="x.FooTest" name="bar()[jvm]"><failure message="expected 1"/></testcase></testsuite>' >engine/build/test-results/jvmTest/TEST-x.FooTest.xml
            printf "FooTest[jvm] > bar()[jvm] FAILED\n* What went wrong:\nExecution failed for task ':engine:jvmTest'.\n> There were failing tests.\n* What went wrong:\nExecution failed for task ':tools:setSupport'.\n> finished with exit value 1\n" ;;
        compile) printf "e: file://$PWD/app/src/Main.kt:3:1 Unresolved reference 'x'.\n* What went wrong:\nExecution failed for task ':app:compileKotlin'.\n> Compilation error.\n" ;;
        killed) : >"$PLAN"; exit 137 ;;
        hang) trap 'echo stopped >>"$RUNS"; exit 143' TERM; while :; do sleep 0.2; done ;;
    esac
    exit 1
done <"$PLAN"
STUB
chmod +x "$ATW_GRADLE_SLOT"
git init -q -b master "$root/repo"; cd "$root/repo" || exit 2
mkdir -p api engine tools app/src docs
cat >build.gradle.kts <<'KTS'
tasks.register("verifyModuleBoundaries") {
    val expected = mapOf(
        ":api" to emptySet(),
        ":engine" to setOf(":api"),
        ":tools" to setOf(":engine"),
        ":app" to setOf(":engine"),
        ":e2e" to emptySet(),
    )
    subprojects.forEach { }
}
KTS
for m in api engine tools app docs; do echo start >$m/file.txt; done
git add -A && git commit -q -m start
git init -q --bare "$root/origin.git" && git remote add origin "$root/origin.git" && git push -q origin master
merge() { # merge <branch> <path>: a merge of that branch, changing the path, onto master and origin
    git checkout -q -B "$1" master && echo "$1" >>"$2" && git add -A && git commit -q -m "$1" && git checkout -q master &&
        git merge -q --no-ff -m "Merge branch '$1'" "$1" && git push -q origin master
}
verify() { "$here/scripts/master-verify.sh" "$@" >>"$root/out" 2>&1; }
merge_of() { git log --format=%H --fixed-strings --grep "Merge branch '$1'" -1 master; }
newest() { ls "$ATW_MASTER_VERIFY"/*.txt | tail -1; }
count() { ls "$ATW_MASTER_VERIFY" | grep -c '^2.*\.txt$'; }
says() { grep -qF -- "$1" "$(newest)"; }
until_true() { local end=$((SECONDS + 20)); until eval "$1"; do [ $SECONDS -lt $end ] || return 1; sleep 0.2; done; }
failures=0
check() { if eval "$2"; then echo "  ok    $1"; else echo "  FAIL  $1"; failures=$((failures + 1)); fi; }

merge set/old docs/file.txt
verify --every 2 --once
first=$(git rev-parse master)
check "the first run starts at once, four stages, green" '[ "$(count)" = 1 ] && says "result: green" && [ "$(wc -l <"$RUNS")" = 4 ]'
check "no Kotlin/Wasm tests in it" '! grep -qi wasm "$RUNS"'
check "--covers: the tested commit" 'verify --covers master'

merge set/a api/file.txt; merge fix/docs docs/file.txt
verify --every 2 --once
check "one merge and one of documentation only: no run" '[ "$(count)" = 1 ]'
check "--covers: not the new ones" '! verify --covers master'

merge fix/app app/file.txt; mkdir -p e2e/src/test/kotlin/x; merge set/b engine/file.txt; merge set/c e2e/src/test/kotlin/x/FlowTest.kt
sleep 1; echo ':arcanum-engine:jvmTest test' >"$PLAN"
verify --every 2 --once
check "more merges: one run, at the newest commit" '[ "$(count)" = 2 ] && says "commit: $(git rev-parse master)"'
check "the range is since the green run" 'says "range: $(git rev-parse --short "$first")..$(git rev-parse --short master)" && says "set/a" && says "fix/app"'
check "FAILED, the other stages still ran" 'says "result: FAILED" && says "arcanum: FAILED" && says "android: green" && says "e2e: green"'
check "the e2e test class changed since, beside the smoke set" 'grep -q "e2e:test .*CoreLoopTest.* --tests x.FlowTest" "$RUNS"'
check "the test, with the first merge that touched its module" \
    'grep -A1 -F "engine x.FooTest > bar()[jvm]: expected 1" "$(newest)" | grep -q "touching engine: .*set/b"'
check "the failed task, through the module's dependencies" \
    'grep -A1 "task :tools:setSupport" "$(newest)" | grep -q "tools depends on: .*set/a" && ! says "task :engine:jvmTest"'
check "--covers after a failed run: not the set a failure is traced to, nor what is no set's" \
    '! verify --covers "$(merge_of set/b)" && grep -q "not covered: .* has for set/b" "$root/out" && ! verify --covers "$(merge_of fix/app)"'
check "--covers after a failed run: a set without a failure of its own" 'verify --covers "$(merge_of set/c)"'

merge set/d api/file.txt; merge set/e api/file.txt
sleep 1; echo ':androidApp: compile' >"$PLAN"
verify --every 2 --once
check "a compile error, its file's module, its task not again; the range still since the green run" \
    'grep -A1 -F "compile error in app/src/Main.kt" "$(newest)" | grep -q "touching app: .*fix/app" && ! says "task :app"'

merge set/f api/file.txt; merge set/g api/file.txt
sleep 1; echo ':e2e:test killed' >"$PLAN"; : >"$RUNS"
verify --every 2 --once
check "a killed build runs once more: green" 'says "result: green" && [ "$(grep -c e2e:test "$RUNS")" = 2 ] && verify --covers master'

echo ':arcanum-engine:jvmTest hang' >"$PLAN"; : >"$RUNS"
"$here/scripts/master-verify.sh" --every 2 >>"$root/out" 2>&1 &
merge set/h api/file.txt; merge set/i api/file.txt
check "the watching runner starts by itself when they land" 'until_true "[ -s \"$RUNS\" ]"'
verify --once
check "a second runner is refused" '[ $? = 3 ]'
verify --stop
check "--stop stops the runner and its build, without a result" \
    'wait; grep -q stopped "$RUNS" && [ "$(count)" = 4 ] && [ ! -e "$ATW_MASTER_VERIFY/running.txt" ] && "$here/scripts/master-verify.sh" --status | grep -q "^not running"'

if [ $failures = 0 ]; then rm -rf "$root"; echo "all passed"; else echo "$failures failed; see $root"; exit 1; fi
