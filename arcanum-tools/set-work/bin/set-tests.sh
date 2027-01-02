#!/usr/bin/env bash
# Runs a set's parser and engine tests in one Gradle call (through gradle-slot.sh) and prints only counts and failures.
#   set-tests.sh <code> [extra --tests patterns...]   the set's own tests: its sets/<code> folders and the test classes its branch
#                                                     changed (own-tests.py), e.g. set-tests.sh inr '*MechanicWordingsTest*'
#   set-tests.sh <code> --diff                        the same, plus parserDiff (which cards read differently than at the base
#                                                     snapshot), InventedNamesTest (invented card names are global) and the
#                                                     automatum compile: a chunk's check, run by check-and-merge.sh
#   set-tests.sh <code> --full [--long]               --diff with the whole API, parser and engine suites; --long adds the engine's
#                                                     long random-game and fuzz classes. No step asks for it: the rotating run on
#                                                     master (scripts/master-verify.sh) runs them all
# Before the set's own parser test folder exists, a quick run runs the whole parser suite (about a minute).
# Extra test patterns apply to the engine only once the set's own engine tests exist.
# Fails when a suite it ran executed no tests, even if Gradle passed.
# Exit 6: everything passed but the comparison's gate (a supported or cube card's model changed, or a card stopped being read):
# each such card is to be checked against its text, and is listed until it has a reason (model-changes.py).
# Run from the worktree root. --diff compares with the newest state of master that the commit contains, whose snapshot it
# takes first (base-snapshot.sh; usually from its cache); the parserDiff output goes to <plan>/full-run/, or the folder
# $ATW_DIFF_OUT (replaced each run). Its summary
# also names held-out cards read differently that belong to another running set (a plan without DONE whose
# coordinator-log.md changed in the last 3 days), so a rule change touching another set's cards is seen.
set -u
[ $# -ge 1 ] || { echo "Usage: set-tests.sh <code> [--diff|--full [--long]] ['<test pattern>' ...]" >&2; exit 2; }
code=$(echo "$1" | tr 'A-Z' 'a-z'); CODE=$(echo "$1" | tr 'a-z' 'A-Z'); shift
diff=0; full=0; long=0; extra=()
for a in "$@"; do case "$a" in --diff) diff=1 ;; --full) diff=1 full=1 ;; --long) long=1 ;; *) extra+=(--tests "$a") ;; esac; done
skip=(); [ $long = 1 ] || skip=(-Parcanum.skipLongTests=true)
T=$(cd "$(dirname "$0")" && pwd); plan=$HOME/projects/atw-cache/set-plans/$CODE
log=$(mktemp); trap 'rm -f "$log"' EXIT
out=${ATW_DIFF_OUT:-$plan/full-run}
if [ $diff = 1 ]; then
  base=$(git rev-list --first-parent master | grep -m1 -xFf <(git rev-list HEAD)) || { echo "No commit of master in this branch" >&2; exit 2; }
  rm -rf "$out"; mkdir -p "$out"
  "$T/base-snapshot.sh" "$CODE" --from "$base" || exit $?
  cp "$HOME/projects/atw-cache/snapshot-cache/$(git rev-parse "$base^{tree}").snapshot" "$out/base.snapshot" || exit 1
fi
rm -rf arcanum-api/build/test-results/jvmTest arcanum-parser/build/test-results/jvmTest arcanum-engine/build/test-results/jvmTest arcanum-tools/build/test-results/test/TEST-arcanum.tools.InventedNamesTest.xml
ran=(arcanum-parser)
if [ $full = 1 ]; then
  ran=(arcanum-api arcanum-parser arcanum-engine)
  tasks=("${skip[@]}" :arcanum-api:jvmTest :arcanum-parser:jvmTest :arcanum-engine:jvmTest "${extra[@]}" :arcanum-tools:test)
else
  # the tasks with their --tests filters, the extra patterns added to the parser's and the engine's; no parser tests of its
  # own yet: the whole parser suite
  own=$(python3 -I "$T/own-tests.py" "$code") || exit 2
  tasks=(); tools=0 # a changed long class runs: left out, its filter would match nothing and fail
  grep -qx :arcanum-parser:jvmTest <<<"$own" || tasks+=(:arcanum-parser:jvmTest "${extra[@]}")
  while read -r word; do
    [ -n "$word" ] || continue
    tasks+=("$word")
    case $word in
      :arcanum-parser:jvmTest) tasks+=("${extra[@]}") ;;
      :arcanum-engine:jvmTest) tasks+=("${extra[@]}"); ran+=(arcanum-engine) ;;
      :arcanum-tools:test) tools=1 ;;
    esac
  done <<<"$own"
  # last when the branch changed tests of its own there, so that InventedNamesTest below joins their filters
  [ $diff = 0 ] || [ $tools = 1 ] || tasks+=(:arcanum-tools:test)
fi
if [ $diff = 1 ]; then
  # automatum switches exhaustively on engine types, and invented names are global: each has broken master after a set merged
  tasks+=(--tests arcanum.tools.InventedNamesTest :automatum:compileKotlinJvm
    :arcanum-tools:parserDiff --args="compare $out/base.snapshot" -PparserOutputs="$out")
fi
tasks+=(--continue)
"$T/gradle-slot.sh" "${tasks[@]}" >"$log" 2>&1
rc=$?
# Kotlin's incremental caches sometimes fail with "FqNames can't be derived": rerun once without incremental compilation
if grep -q "FqNames can't be derived\|Could not perform incremental compilation" "$log"; then
  echo "(incremental compile glitch: rerunning once with kotlin.incremental=false)"
  "$T/gradle-slot.sh" -Pkotlin.incremental=false -Pkotlin.incremental.multiplatform=false "${tasks[@]}" >"$log" 2>&1
  rc=$?
fi
# A run's compiles together can outgrow the Kotlin daemon's heap (2026-12-28): once more, where what
# already passed counts as up to date and only the rest compiles
if [ $rc != 0 ] && grep -q "Not enough memory to run compilation\|java.lang.OutOfMemoryError\|GC overhead limit exceeded" "$log"; then
  echo "(the compiler ran out of memory: running the rest once more)"
  "$T/gradle-slot.sh" "${tasks[@]}" >"$log" 2>&1
  rc=$?
fi
grep -E "^e: |error:|Compilation error|BUILD (SUCCESSFUL|FAILED)|No tests found|Execution failed for task" "$log" | head -20
# a build that died without naming an error (killed, or its daemon lost) printed only "0 tests, 0 failed" (2026-12-28)
if [ $rc != 0 ] && ! grep -qE "^e: |BUILD FAILED" "$log"; then
  echo "Gradle ended with exit $rc without a result: the tests did not run. The end of its output:"; tail -15 "$log"
fi
[ $diff = 1 ] && python3 -I "$T/set-cards.py" "$CODE" --names >/dev/null
python3 -I - "$CODE" "$out" "$full" "${ran[*]}" "$diff" <<'EOF'
import glob,sys,re,os,gzip,json,time
import xml.etree.ElementTree as ET
code,out,full,ran,diff=sys.argv[1],sys.argv[2],sys.argv[3]=='1',sys.argv[4].split(),sys.argv[5]=='1'
empty=[]
def executed(root): return sum(tc.find('skipped') is None for tc in root.iter('testcase'))
def finish():
    if empty: print(f'FAILED: 0 tests ran in {", ".join(empty)}, so this run checks nothing there; see any Gradle errors above, else run it again')
    sys.exit(1 if empty else 0)
for mod in (('arcanum-api',) if full else ())+('arcanum-parser','arcanum-engine'):
    n=f=done=0;fails=[]
    for x in glob.glob(f'{mod}/build/test-results/jvmTest/*.xml'):
        r=ET.parse(x).getroot(); done+=executed(r)
        for tc in r.iter('testcase'):
            n+=1
            e=tc.find('failure') if tc.find('failure') is not None else tc.find('error')
            if e is not None:
                f+=1; msg=(e.get('message') or e.text or '').strip().splitlines()
                fails.append(f"  {tc.get('classname').split('.')[-1]}.{tc.get('name')}: {' | '.join(msg[:3])[:400]}")
    print(f'{mod}: {n} tests, {f} failed')
    # a killed or failed build leaves no results, which must not read as a pass (2026-12-28)
    if n==0 and (full or os.path.isdir(f'{mod}/src/commonTest/kotlin/{mod.replace("-","/")}/sets/{code.lower()}')):
        print(f'  NOT RUN: {mod} left no test results (killed or failed before it ran?); this is not a pass')
    if fails: print('\n'.join(fails[:25]))
    if mod in ran and not done: empty.append(mod)
if diff:
    x='arcanum-tools/build/test-results/test/TEST-arcanum.tools.InventedNamesTest.xml'
    if not os.path.exists(x) or not executed(ET.parse(x).getroot()): empty.append('InventedNamesTest')
    if not os.path.exists(x): print('InventedNamesTest: no result (see Gradle errors above)')
    else:
        bad=[(tc.find('failure').get('message') or '')[:600] for tc in ET.parse(x).getroot().iter('testcase') if tc.find('failure') is not None]
        print('InventedNamesTest:', 'ok' if not bad else '\n  '.join(['FAILED']+bad))
    p=os.path.join(out,'parser-diff.txt')
    if not os.path.exists(p): print('parserDiff: no output (see Gradle errors above)'); finish()
    secs={};cur=None
    for l in open(p):
        if l.strip() and not l.startswith(' '): cur=l.strip(); secs[cur]=[]
        elif re.match(r'  \S',l) and cur: secs[cur].append(re.sub(r' (at \d+|\[held-out\])$','',l.strip()))
    mine={c['name'] for c in json.load(open(os.path.expanduser(f'~/projects/atw-cache/set-plans/{code}/cards.json'),encoding='utf8'))}
    for s,names in secs.items():
        if s.startswith('Supported sets'):
            other=[x for x in names if x not in mine]
            print(f'parserDiff supported cards changed outside {code}: {len(other)}', ', '.join(other[:30]))
        elif s.startswith('Cube') or s.startswith('Any card, stopped'):
            print(f'parserDiff {s.split(":")[0]}: {len(names)}', ', '.join(names[:30]))
        elif s.startswith('Held out, read differently'):
            print(f'parserDiff held-out read differently: {len(names)} (review these):', ', '.join(names[:40]))
            plans=os.path.expanduser('~/projects/atw-cache/set-plans'); now=time.time(); watched={}
            for d in sorted(glob.glob(f'{plans}/*/')):
                other=os.path.basename(d.rstrip('/')); log=os.path.join(d,'coordinator-log.md')
                if other==code or os.path.exists(os.path.join(d,'DONE')) or not os.path.exists(os.path.join(d,'cards.json')): continue
                if not os.path.exists(log) or now-os.path.getmtime(log)>3*86400: continue
                theirs={c['name'] for c in json.load(open(os.path.join(d,'cards.json'),encoding='utf8'))}
                hit=[x for x in names if x in theirs]
                if hit: watched[other]=hit
            n=sum(len(v) for v in watched.values())
            print(f'parserDiff cards of other running sets read differently: {n}', ' '.join(f'({o}: {", ".join(v[:15])})' for o,v in watched.items()))
    print('full diff:',p)
finish()
EOF
summary=$?
if [ $rc != 0 ] && [ $summary = 0 ] && [ -f "$out/parser-diff.txt" ] && [ $diff = 1 ] &&
  [ "$(grep -o "Execution failed for task '[^']*'" "$log" | sort -u)" = "Execution failed for task ':arcanum-tools:parserDiff'" ]; then
  python3 -I "$T/model-changes.py" list "$CODE" "$out" "$(git rev-parse HEAD)" && rc=6
fi
[ $rc != 0 ] || rc=$summary
exit $rc
