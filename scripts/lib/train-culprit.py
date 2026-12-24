"""Names the request that broke a merge train's check, used by scripts/merge-gate.sh: the only one whose merge changes a
file that the failure names. Files are named in the failed stage's log by
- a failed test: its own file and the one it tests, by name (FooTest: FooTest.kt and Foo.kt);
- a compile error: the file it is in;
- a check of the repository's own (a task of the root project, such as checkFeatureCatalog): those in its message.
A named file that several of the merges change says nothing, nor does one that none of them changes (an old test broken
by a change elsewhere). It is a guess, and a wrong one costs a run of the checks but merges nothing untested: every
request still has to pass them.
Stdin has a line "<the request's place in the train> <path>" for every path each merge changes. Prints that place and
the files that gave it away; exit 1, printing nothing, when they point at no request or at more than one.
  train-culprit.py <the failed stage's log> <the verify worktree>"""
import re, sys

log, worktree = open(sys.argv[1], errors='replace').read(), sys.argv[2]
named = set()
failed = re.findall(r'^([\w.$]+)(?:\[\w+\])? > .* FAILED$', log, re.M)  # FooTest[jvm] > bar()[jvm] FAILED
failed += re.findall(r'^([\w.$]+)\.[^.\n]+\[wasmJs, .* FAILED$', log, re.M)  # a.b.FooTest.bar[wasmJs, node] FAILED
for test in failed:
    name = test.rsplit('.', 1)[-1].split('$')[0]
    named |= {f'/{name}.kt', f'/{name.removesuffix("Test")}.kt'}
# Only a root task's message: a compiler's own crash names files of the compiler.
for message in re.findall(r"^\* What went wrong:\nExecution failed for task ':\w+'[^\n]*\n(.*?)^\* Try:", log, re.S | re.M):
    named |= {'/' + file for file in re.findall(r'[\w./-]+\.(?:md|kts?|txt|properties)\b', message)}
compiled = {path.removeprefix(worktree + '/') for path in re.findall(r'^e: file://(\S+?\.kts?):\d+', log, re.M)}

merges = {}
for line in sys.stdin:
    place, path = line.rstrip('\n').split(' ', 1)
    merges.setdefault(path, set()).add(place)
blamed = {}
for path, places in merges.items():
    if len(places) == 1 and (path in compiled or ('/' + path).endswith(tuple(named))):
        blamed.setdefault(*places, []).append(path)
if len(blamed) != 1:
    sys.exit(1)
[(place, files)] = blamed.items()
print(place, ', '.join(files[:3]) + (f' and {len(files) - 3} more' if len(files) > 3 else ''))
