"""What failed in one stage of scripts/master-verify.sh, each with the first merge of the run's range that touched the
failing area: the test's own file or the one it tests (FooTest: FooTest.kt and Foo.kt), else its module, else a module
that one depends on. It says where to look first, not who did it: a later merge may have broken it.
  first-merge.py <the tested worktree> <the stage's log> <its start, seconds since 1970> <range's start> <tested commit>
Prints a line per failed test, compile error and failed task (at most 40, then how many more)."""
import glob, os, re, subprocess, sys
import xml.etree.ElementTree as ET

tree, log, start, base, tip = sys.argv[1], open(sys.argv[2], errors='replace').read(), float(sys.argv[3]), *sys.argv[4:6]


def git(*args):
    return subprocess.run(['git', '-C', tree, *args], capture_output=True, text=True, check=True).stdout.splitlines()


text = open(f'{tree}/build.gradle.kts').read()
text = text[text.index('tasks.register("verifyModuleBoundaries")'):]
deps = {}
for module, items in re.findall(r'":([^"]+)" to (?:setOf\(([^)]*)\)|emptySet\(\))', text[:text.index('subprojects.forEach')]):
    deps.setdefault(module.replace(':', '/'), set()).update(d.replace(':', '/') for d in re.findall(r'":([^"]+)"', items))
merges = [(line, git('diff', '--name-only', f'{line.split()[0]}^1', line.split()[0]))
          for line in git('log', '--first-parent', '--reverse', '--format=%h %s', f'{base}..{tip}')]


def below(module):  # the modules it depends on; e2e has no project dependencies but runs them all
    found, todo = set(), set(deps) if module not in deps or module == 'e2e' else set(deps[module])
    while todo:
        found |= todo
        todo = {d for m in todo for d in deps.get(m, ())} - found
    return found - {module}


def first(module, files=()):
    areas = [(f'{", ".join(f.strip("/") for f in files)}', lambda p: ('/' + p).endswith(tuple(files)))] if files else []
    areas.append((module, lambda p: p.startswith(f'{module}/')))
    areas.append((f'what {module} depends on', lambda p: p.startswith(tuple(f'{m}/' for m in below(module)))))
    for area, touches in areas:
        for merge, paths in merges:
            if any(map(touches, paths)):
                return f'first merge touching {area}: {merge}'
    return 'no merge in the range touched it'


lines, tested = [], set()
for path in sorted(p for m in deps for p in glob.glob(f'{tree}/{m}/build/test-results/*/TEST-*.xml')):
    if os.path.getmtime(path) < start:
        continue  # of an earlier run
    module = os.path.relpath(path, tree).split('/build/')[0]
    for case in ET.parse(path).getroot().iter('testcase'):
        problem = case.find('failure') if case.find('failure') is not None else case.find('error')
        if problem is None:
            continue
        tested.add(module)
        name = case.get('classname').rsplit('.', 1)[-1].split('$')[0]
        why = (problem.get('message') or problem.text or '').strip().split('\n')[0][:200]
        lines.append(f'{module} {case.get("classname")} > {case.get("name")}: {why}\n    '
                     + first(module, (f'/{name}.kt', f'/{name.removesuffix("Test")}.kt')))
compiled = dict.fromkeys(re.findall(r'^e: file://(\S+?\.kts?):\d+', log, re.M))
for path in compiled:
    path = path.removeprefix(f'{tree}/')
    module = next((m for m in sorted(deps, key=len, reverse=True) if path.startswith(f'{m}/')), path.split('/')[0])
    lines.append(f'compile error in {path}\n    ' + first(module, (f'/{path}',)))
for task, why in re.findall(r"^Execution failed for task ':([^']+)'[^\n]*\n((?:> [^\n]*\n)?)", log, re.M):
    module, _, name = task.rpartition(':')
    module = module.replace(':', '/')
    if module in tested and 'test' in name.lower() or compiled and name.startswith('compile'):
        continue  # its failed tests or compile errors are listed
    lines.append(f'task :{task} {why.strip()}'.rstrip() + '\n    ' + first(module or '(the root project)'))
print('\n'.join(lines[:40]))
if len(lines) > 40:
    print(f'and {len(lines) - 40} more: see the log')
