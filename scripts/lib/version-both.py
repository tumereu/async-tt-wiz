"""Raises the parser's VERSION after a merge where both sides raised it to the same number. Git merges two equal
changes of the `const val VERSION: Int = N` line without a conflict, so version-merge.py never runs, and the merged
parser would differ from both sides' under one number (clients cache card definitions by VERSION). Run on a merge
commit just made (HEAD with two parents, not pushed yet): when both parents changed VERSION since their merge base and
the merge's is not above both, it becomes the higher of the two plus one, the merge commit is amended, and it prints
"VERSION <ours> and <theirs> -> <new>". Otherwise nothing changes and nothing is printed.
  version-both.py <worktree>"""
import re, subprocess, sys

wt = sys.argv[1]
parser = 'arcanum-parser/src/commonMain/kotlin/arcanum/parser/OracleParser.kt'
version = re.compile(r'^(\s*const val VERSION: Int = )(\d+)\s*$', re.M)

def git(*args):
    return subprocess.run(['git', '-C', wt, *args], capture_output=True, text=True, check=True).stdout

def at(commit):
    m = version.search(git('show', f'{commit}:{parser}'))
    return int(m.group(2)) if m else None

parents = git('rev-list', '--parents', '-n', '1', 'HEAD').split()[1:]
if len(parents) != 2:
    sys.exit(0)
base = git('merge-base', *parents).strip()
old, ours, theirs, merged = at(base), at(parents[0]), at(parents[1]), at('HEAD')
if None in (old, ours, theirs, merged) or ours == old or theirs == old or merged > max(ours, theirs):
    sys.exit(0)
new = max(ours, theirs) + 1
path = f'{wt}/{parser}'
text = open(path).read()
open(path, 'w').write(version.sub(lambda m: f'{m.group(1)}{new}', text, count=1))
git('add', parser)
git('commit', '-q', '--amend', '--no-edit')
print(f"VERSION {ours} and {theirs} -> {new}")
