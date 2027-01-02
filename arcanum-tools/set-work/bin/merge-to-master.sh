#!/usr/bin/env bash
# Merges set/<code> into master through the merge gate (scripts/merge-gate.sh, the only way master moves), in its light mode
# (owner, 2027-01-02): on the merge, in the gate's verify worktree, only the set's own tests run (its sets/<code> folders and
# the test classes its branch changed, own-tests.py) and automatum's compile (it switches exhaustively on engine types, and
# a master that doesn't compile stops everyone). Everything else, the whole parser and engine suites, setSupport and the
# app's checks, runs in the rotating run on master every few merges (scripts/master-verify.sh). One gate runs at a time
# (the merge lock ~/projects/atw-cache/locks/master-merge.lock), and gates waiting for it are served together.
#   merge-to-master.sh <code> --chunk   an accepted green chunk, or a list of rules fixes
#   merge-to-master.sh <code>           the set's close: also setSupport for this set (or card list)
# After merging, set/<code> is fast-forwarded to the merge (its tree is master's) and the base snapshot is retaken from
# it, so the next chunk's comparison shows only its changes.
# Run from the set's worktree root. Exit 0 merged; 2 usage or setup; 3 master or its checkout not ready (retry in a few
# minutes); 4 conflict with master (resolve it through sync-master.sh, rerun set-tests.sh <code> --diff, then run this
# again); 5 checks failed on the merge (fix them on the branch; the gate's log names them);
# 1 merged, but the snapshot failed (sync-master.sh retakes it).
set -u
mode=close
case "$#:${2:-}" in 1:) ;; 2:--chunk) mode=chunk ;; *) echo "Usage: merge-to-master.sh <code> [--chunk]" >&2; exit 2 ;; esac
code=$(echo "$1" | tr 'A-Z' 'a-z'); CODE=$(echo "$1" | tr 'a-z' 'A-Z'); branch=set/$code
T=$(cd "$(dirname "$0")" && pwd)
[ "$(git rev-parse --abbrev-ref HEAD)" = "$branch" ] || { echo "Run it in the worktree of $branch" >&2; exit 2; }
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "Commit first: the worktree has changes" >&2; exit 2; }
own=$(python3 -I "$T/own-tests.py" "$code") || exit 2
extras=(--light --extra "-Parcanum.skipLongTests=true :automatum:compileKotlinJvm ${own//$'\n'/ } --continue")
[ $mode = chunk ] || extras+=(--extra ":arcanum-tools:setSupport -Psets=$CODE")
root=$(git rev-parse --show-toplevel)
"$root/scripts/merge-gate.sh" "$branch" "${extras[@]}"
rc=$?
case $rc in
  0) ;;
  4) echo "Conflict with master" >&2; exit 4 ;;
  5) echo "Checks failed on the merge with master: the gate's log above names them; fix them on $branch" >&2; exit 5 ;;
  *) exit $rc ;;
esac
merged=$(git rev-parse master)
git merge-base --is-ancestor HEAD "$merged" || { echo "$branch is not in master after the gate" >&2; exit 3; }
git merge -q --ff-only "$merged" || exit 1
echo "Merged $branch into master: $(git rev-parse --short "$merged")"
# The merged commit's tree is this branch's: its snapshot is the base the next chunk compares against (master may move on
# meanwhile; sync-master.sh brings that in and retakes the snapshot).
"$T/base-snapshot.sh" "$CODE" --from "$merged" || exit 1
