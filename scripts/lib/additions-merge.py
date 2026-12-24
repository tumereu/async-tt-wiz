"""Resolves a merge conflict where both sides only added lines, used by scripts/merge-gate.sh and
arcanum-tools/set-work/bin/sync-master.sh for the parser's long rule lists (Sentences.kt, Phrases.kt): parallel set lanes
add rules at the same spot of one list, so their merges clash there although neither touches the other's lines.
When neither side changed or deleted a base line in any of the file's conflicts, both additions are kept, ours then
theirs (--theirs-first: theirs then ours), the file is written, and it prints what it kept. Anything else: exit 1 with
the reason, the file untouched, for a person. The file must hold diff3-style markers (git -c merge.conflictStyle=diff3
merge).

The first rule that reads a sentence wins, so the order can matter: a wrong one shows up in the parser suites, which run
on the merge. What would compile and might not show there is looked at here, by the lines' indentation:
- Both additions begin at the same indentation, else they are for a person: one that begins deeper goes on with the
  statement above it (`.trim()`), and would go on with the other side's addition instead.
- The one that goes first closes only what it opened. Git can show a rule added at the end of a function and a new
  function after it as one addition, from inside the first to inside the second: anything put after it would land in the
  new function. When only the other addition is whole, that one goes first; when neither is, they are for a person.
- A rule both sides added is kept once. A rule is a line at the additions' own indentation, with the comments above it
  and the deeper lines under it; lines inside rules are never compared, as most functions end in the same `return null`.
  The same line with something else under it is for a person.
  additions-merge.py [--theirs-first] <file>"""
import difflib, re, sys

path = sys.argv[-1]
theirs_first = '--theirs-first' in sys.argv[1:-1]
text = open(path).read()
# Ours, the base part, then theirs.
hunk = re.compile(r'^<<<<<<< [^\n]*\n(.*?)^\|\|\|\|\|\|\|[^\n]*\n(.*?)^=======\n(.*?)^>>>>>>> [^\n]*\n', re.S | re.M)
once = 0  # rules both sides added


def person(why):
    sys.exit(f"{path}: {why}")


def indent(line):
    return len(line) - len(line.lstrip())


def closes(line):
    return line.lstrip()[0] in '})]'


def added(base, side):
    """What a side adds before each line of the base, and after the last one."""
    places = [[] for _ in range(len(base) + 1)]
    for change, at, _, start, end in difflib.SequenceMatcher(None, base, side, autojunk=False).get_opcodes():
        if change == 'insert':
            places[at] = side[start:end]
        elif change != 'equal':
            person("one side changed or deleted a line both had")
    return places


def rules(lines, level):
    """The rules in an addition, each as its first line of code and all of its lines, the comments above it included."""
    found = []
    for line in lines:
        inside = not line.strip() or indent(line) > level or closes(line)
        if not found or found[-1][0] and not inside:
            found.append(['', []])
        if not found[-1][0] and not inside and line.lstrip()[0] not in '/@':
            found[-1][0] = line
        found[-1][1].append(line)
    return found


def body(rule):
    line, lines = rule
    return ''.join(lines[lines.index(line):]).rstrip()


def both(first, second):
    """Two additions at one place as one."""
    global once
    starts = [next((line for line in part if line.strip()), None) for part in (first, second)]
    if None in starts:  # only one side adds something here
        return second if starts[0] is None else first
    level = indent(starts[0])
    if indent(starts[1]) != level or closes(starts[0]) or closes(starts[1]):
        person("the two additions don't begin alike")
    whole = [all(indent(line) >= level for line in part if line.strip()) for part in (first, second)]
    if not whole[0]:
        first, second, whole = second, first, whole[::-1]
    if not whole[0]:
        person("both additions close something they didn't open")
    kept, known = list(first), {rule[0]: body(rule) for rule in rules(first, level) if rule[0]}
    for rule in rules(second, level):
        if rule[0] not in known:
            kept += rule[1]
        elif whole[1] and body(rule) == known[rule[0]]:
            once += 1
        else:
            person(f"both sides added {rule[0].strip()[:80]!r}, with something else under it")
    return kept


def resolve(conflict):
    ours, base, theirs = (part.splitlines(True) for part in conflict.groups())
    first, second = (theirs, ours) if theirs_first else (ours, theirs)
    lines = []
    for at, additions in enumerate(zip(added(base, first), added(base, second))):
        lines += both(*additions) + base[at:at + 1]
    return ''.join(lines)


text, conflicts = hunk.subn(resolve, text)
if not conflicts or re.search(r'^(<<<<<<<|\|\|\|\|\|\|\||=======|>>>>>>>)', text, re.M):
    person("a conflict without its base part")
open(path, 'w').write(text)
print(f"both sides' additions kept in {conflicts} place{'s' * (conflicts > 1)}" +
      (f", {once} rule{'s' * (once > 1)} both added kept once" if once else ""))
