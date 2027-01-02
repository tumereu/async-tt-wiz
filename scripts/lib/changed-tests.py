"""Prints, one per line, the Gradle arguments that run the JVM test classes among the changed files given on stdin (paths
from the repository's root), nothing when there are none: used by scripts/merge-gate.sh (the files a merge changes) and
set work's own-tests.py. A changed screenshot or gallery row counts as AutomatumGalleryTest's. Left out: e2e tests,
on-device tests and those of Kotlin/Wasm only.
  changed-tests.py <worktree root> [<module>=<test pattern>...]    the patterns run too"""
import os, re, sys

TASKS = {'jvmTest': ('core', 'protocol', 'catalog', 'automatum', 'arcanum-api', 'arcanum-parser', 'arcanum-engine'),
         'test': ('arcanum-tools', 'server'),
         'testAndroidHostTest': ('client-storage', 'app-engine', 'app-ui'),
         'testDebugUnitTest': ('androidApp',)}
root, patterns = sys.argv[1], {}
for argument in sys.argv[2:]:
    module, pattern = argument.split('=', 1)
    patterns.setdefault(module, {})[pattern] = None
for path in sys.stdin.read().splitlines():
    module, _, rest = path.partition('/')
    if module == 'androidApp' and rest.startswith('src/test/screenshots/'):
        patterns.setdefault(module, {})['*.AutomatumGalleryTest'] = None
    if not re.match(r'src/(commonTest|jvmTest|androidHostTest|test)/kotlin/.*\.kt$', rest) or module == 'e2e' \
            or not os.path.exists(f'{root}/{path}'):
        continue
    source = open(f'{root}/{path}', encoding='utf8').read()
    package = re.search(r'^package ([\w.]+)', source, re.M)
    for name in re.findall(r'^(?:internal )?class (\w+Test)\b', source, re.M):
        patterns.setdefault(module, {})[f'{package[1]}.{name}' if package else name] = None
for task, modules in TASKS.items():
    for module in modules:
        if module in patterns:
            print(f':{module}:{task}', *(word for p in patterns[module] for word in ('--tests', p)), sep='\n')
