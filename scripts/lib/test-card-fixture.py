"""First half of resolving a merge conflict in the test-card fixture (tests/fixtures/card-catalog/AllPrintings.json), used
by scripts/merge-gate.sh and arcanum-tools/set-work/bin/sync-master.sh. Its sets E2E and M21 are generated from the e2e
tests' TestCards and renumbered whenever cards are added, so two branches adding cards clash there: this writes master's
copy into the worktree, and the caller records those two sets again from the merge's TestCards. The other sets are edited
by hand, so where the branch changed one of them (or anything else in the file) and master doesn't have the same, taking
master's copy would lose that: exit 1, the file untouched.
  test-card-fixture.py ours|theirs    which side of the merge in the current directory's repository is master"""
import json, subprocess, sys

PATH = "tests/fixtures/card-catalog/AllPrintings.json"
RECORDED = ("E2E", "M21")


def side(stage):
    return subprocess.run(["git", "show", f":{stage}:{PATH}"], capture_output=True, check=True).stdout


def by_hand(text):
    """What no recording writes: the sets edited by hand, by code, and the rest of the file."""
    root = json.loads(text)
    data = root.pop("data")
    return {"the file outside its sets": root, **{f"set {code}": data[code] for code in data if code not in RECORDED}}


master, branch = (2, 3) if sys.argv[1] == "ours" else (3, 2)
try:
    text = side(master)
    ours, theirs = by_hand(text), by_hand(side(branch))
except (subprocess.CalledProcessError, ValueError, KeyError) as error:
    sys.exit(f"{PATH}: a side of the merge is missing or unreadable ({error})")
try:
    base = by_hand(side(1))
except (subprocess.CalledProcessError, ValueError, KeyError):
    base = {} # several merge bases that clash themselves: then the branch must have what master has
lost = [key for key in sorted({*base, *theirs}) if theirs.get(key) not in (base.get(key), ours.get(key))]
if lost:
    sys.exit(f"{PATH}: the branch changed what isn't recorded from TestCards ({', '.join(lost)})")
open(PATH, "wb").write(text)
