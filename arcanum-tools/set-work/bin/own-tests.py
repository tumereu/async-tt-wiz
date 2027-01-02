"""Prints, one per line, the Gradle arguments that run a set's (or rules-fix list's) own JVM tests: those in its sets/<code>
folders and the test classes its branch changed since it left master, in the Arcanum modules and automatum. Used by
set-tests.sh and merge-to-master.sh; run from the worktree root.
  own-tests.py <code>"""
import os, re, subprocess, sys

code = sys.argv[1].lower()
TASKS = {'arcanum-api': 'jvmTest', 'arcanum-parser': 'jvmTest', 'arcanum-engine': 'jvmTest', 'automatum': 'jvmTest',
         'arcanum-tools': 'test'}
changed = subprocess.run(['git', 'diff', '--name-only', 'master...HEAD'], capture_output=True, text=True, check=True).stdout
for module, task in TASKS.items():
    library = module.removeprefix('arcanum-')
    patterns, own = [], f'{module}/src/commonTest/kotlin/arcanum/{library}/sets/{code}/'
    if os.path.isdir(own):
        patterns.append(f'arcanum.{library}.sets.{code}.*')
    for path in changed.splitlines():
        if not re.match(rf'{module}/src/(commonTest|jvmTest|test)/kotlin/.*\.kt$', path) or path.startswith(own) or not os.path.exists(path):
            continue
        source = open(path, encoding='utf8').read()
        package = re.search(r'^package ([\w.]+)', source, re.M)
        patterns += [f'{package[1]}.{name}' if package else name for name in re.findall(r'^(?:internal )?class (\w+Test)\b', source, re.M)]
    if patterns:
        print(f':{module}:{task}', *(word for p in patterns for word in ('--tests', p)), sep='\n')
