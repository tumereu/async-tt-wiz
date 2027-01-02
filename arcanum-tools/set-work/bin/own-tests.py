"""Prints, one per line, the Gradle arguments that run a set's (or rules-fix list's) own JVM tests, for set-tests.sh: those
in its sets/<code> folders and the test classes its branch changed since it left master (scripts/lib/changed-tests.py),
in the Arcanum modules and automatum. Run from the worktree root.
  own-tests.py <code>"""
import os, subprocess, sys

code = sys.argv[1].lower()
MODULES = ('arcanum-api', 'arcanum-parser', 'arcanum-engine', 'arcanum-tools', 'automatum')
patterns, own = [], []
for library in ('parser', 'engine'):
    folder = f'arcanum-{library}/src/commonTest/kotlin/arcanum/{library}/sets/{code}/'
    if os.path.isdir(folder):
        patterns.append(f'arcanum-{library}=arcanum.{library}.sets.{code}.*')
        own.append(folder)
changed = subprocess.run(['git', 'diff', '--name-only', 'master...HEAD'], capture_output=True, text=True, check=True).stdout
paths = [p for p in changed.splitlines() if p.startswith(tuple(f'{m}/' for m in MODULES)) and not p.startswith(tuple(own))]
here = os.path.dirname(os.path.abspath(__file__))
sys.exit(subprocess.run([sys.executable, '-I', f'{here}/../../../scripts/lib/changed-tests.py', '.', *patterns],
                        input='\n'.join(paths), text=True).returncode)
