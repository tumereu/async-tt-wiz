"""Resolves a merge conflict in the parser's OracleParser.kt, used by scripts/merge-gate.sh and
arcanum-tools/set-work/bin/sync-master.sh. Every lane bumps `const val VERSION: Int = N` when the parser changes, so two
lanes' merges clash on that one line. When it is the file's only conflict (one hunk, each side just the VERSION line),
VERSION becomes the higher of the two plus one and the file is written; it prints "VERSION <ours> and <theirs> -> <new>".
Anything else conflicting in the file: exit 1, the file untouched.
  version-merge.py <OracleParser.kt>"""
import re, sys

path = sys.argv[1]
text = open(path).read()
# Ours, then an optional base part (diff3, zdiff3), then theirs.
hunk = re.compile(r'^<<<<<<<[^\n]*\n(.*?)(?:^\|\|\|\|\|\|\|[^\n]*\n.*?)?^=======\n(.*?)^>>>>>>>[^\n]*\n', re.S | re.M)
version = re.compile(r'(\s*const val VERSION: Int = )(\d+)\s*\n?')

hunks = list(hunk.finditer(text))
if len(hunks) != 1:
    sys.exit(f"{path}: {len(hunks)} conflicts, not the VERSION line alone")
m = hunks[0]
ours, theirs = version.fullmatch(m.group(1)), version.fullmatch(m.group(2))
if not ours or not theirs:
    sys.exit(f"{path}: the conflict is not the VERSION line alone")
new = max(int(ours.group(2)), int(theirs.group(2))) + 1
text = text[:m.start()] + f"{ours.group(1)}{new}\n" + text[m.end():]
if re.search(r'^(<<<<<<<|\|\|\|\|\|\|\||=======|>>>>>>>)', text, re.M):
    sys.exit(f"{path}: conflict markers outside the VERSION conflict")
open(path, 'w').write(text)
print(f"VERSION {ours.group(2)} and {theirs.group(2)} -> {new}")
