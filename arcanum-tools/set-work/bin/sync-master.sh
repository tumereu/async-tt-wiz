#!/usr/bin/env bash
# Brings master into set/<code> before a chunk, so general fixes other sets merged reach this set at once: merges master
# if it moved since the branch last took it, then retakes the base snapshot from master (base-snapshot.sh --from master)
# unless the current one is already of that commit, so set-tests.sh --full shows only this branch's changes.
# Run from the set's worktree root. Exit 0 done or nothing to do; 2 not in the set's worktree or uncommitted changes;
# 4 conflict with master (merge aborted: `git merge master`, resolve it, a parser VERSION conflict taking the higher
# number plus one, commit, then run this again); 1 the snapshot failed. A conflict only on the parser's VERSION line
# (OracleParser.kt, that line its only conflict) is resolved so, without stopping (scripts/lib/version-merge.py), and one
# only in the parser's rule lists (Sentences.kt, Phrases.kt) where both sides only added lines by keeping both additions
# (scripts/lib/additions-merge.py), as the merge gate resolves them; also when one merge has both.
#   sync-master.sh <CODE>
set -u
[ $# = 1 ] || { echo "Usage: sync-master.sh <CODE>" >&2; exit 2; }
code=$(echo "$1" | tr 'A-Z' 'a-z'); CODE=$(echo "$1" | tr 'a-z' 'A-Z'); branch=set/$code
T=$(cd "$(dirname "$0")" && pwd)
[ "$(git rev-parse --abbrev-ref HEAD)" = "$branch" ] || { echo "Run it in the worktree of $branch" >&2; exit 2; }
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "Commit first: the worktree has changes" >&2; exit 2; }
resolved() { # the merge's conflicts, when they are all of those kinds: committed, with a line for each
  local file how lines=() lib=$T/../../../scripts/lib kt=arcanum-parser/src/commonMain/kotlin/arcanum/parser
  for file in $(git diff --name-only --diff-filter=U); do
    case $file in
      $kt/OracleParser.kt)
        how=$(python3 "$lib/version-merge.py" "$file") || return 1
        lines+=("Resolved the parser's VERSION conflict with master: $how") ;;
      $kt/Sentences.kt|$kt/Phrases.kt)
        # Master's additions first, as in the gate: when the gate merges this branch while it syncs, both make the same
        # file of the same two commits, and the branch's next merge doesn't clash there again. The order of rules can
        # matter (the first that reads a sentence wins): a wrong one shows up in the parser suites.
        how=$(python3 "$lib/additions-merge.py" --theirs-first "$file") || return 1
        lines+=("Resolved the conflict with master in ${file##*/}: $how") ;;
      *) return 1 ;;
    esac
    git add "$file" || return 1
  done
  [ ${#lines[@]} -gt 0 ] && git commit -q --no-edit && printf '%s\n' "${lines[@]}"
}
if git merge-base --is-ancestor master HEAD; then
  echo "master is already in $branch"
else
  echo "Merging master ($(git rev-parse --short master)) into $branch"
  # diff3: additions-merge.py needs the base part in the markers
  if ! git -c merge.conflictStyle=diff3 merge --no-edit master && ! resolved; then
    git merge --abort
    echo "Conflict with master: run 'git merge master', resolve it (a parser VERSION conflict takes the higher number plus one; rules both sides added to one list all stay, master's first), commit, then run this again" >&2
    exit 4
  fi
fi
# base-snapshot.sh records which commit a --from snapshot is of; retake it only when master differs from that.
ref=$HOME/projects/atw-cache/set-plans/$CODE/parser-base.ref
if [ "$(cat "$ref" 2>/dev/null)" = "$(git rev-parse master)" ]; then
  echo "The base snapshot is already master's"
  exit 0
fi
"$T/base-snapshot.sh" "$CODE" --from master || exit 1
