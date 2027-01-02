#!/usr/bin/env bash
# Brings master into set/<code> before a chunk, so general fixes other sets merged reach this set at once: merges master
# if it moved since the branch last took it, then retakes the base snapshot from master (base-snapshot.sh --from master)
# unless the current one is already of that commit, so set-tests.sh --diff shows only this branch's changes.
# Run from the set's worktree root. Exit 0 done or nothing to do; 2 not in the set's worktree or uncommitted changes;
# 4 conflict with master (merge aborted: `git merge master`, resolve it, a parser VERSION conflict taking the higher
# number plus one, commit, then run this again); 1 the snapshot or the chunk check failed. A conflict only on the parser's VERSION line
# (OracleParser.kt, that line its only conflict) is resolved so, without stopping (scripts/lib/version-merge.py), and one
# only in the parser's rule lists (Sentences.kt, Phrases.kt) where both sides only added lines by keeping both additions
# (scripts/lib/additions-merge.py), as the merge gate resolves them; also when one merge has both.
# When both sides raised the VERSION to the same number (no conflict), it is raised past both (scripts/lib/version-both.py).
# One only in the generated test-card fixture (tests/fixtures/card-catalog/AllPrintings.json), alone or with one on the
# VERSION line, is resolved as in the gate too: master's is taken and recorded again from the merge's test cards, unless
# the branch changed one of its hand-edited sets (scripts/lib/test-card-fixture.py). That is a build, which can wait an
# hour for a slot ($ATW_GRADLE_SLOT, default gradle-slot.sh); if it fails, 4 as for any other conflict, saying why.
# With a chunk's number (03, 03a), a worker's start on it: cards another plan did or is doing leave it (chunk-recheck.py).
#   sync-master.sh <CODE> [<chunk>]
set -u
[ $# = 1 ] || [ $# = 2 ] || { echo "Usage: sync-master.sh <CODE> [<chunk>]" >&2; exit 2; }
chunk=${2:-}
code=$(echo "$1" | tr 'A-Z' 'a-z'); CODE=$(echo "$1" | tr 'a-z' 'A-Z'); branch=set/$code
T=$(cd "$(dirname "$0")" && pwd)
# set/<code>-next: the next chunk's worktree, while set/<code> waits in the merge queue
[ "$(git rev-parse --abbrev-ref HEAD)" = "$branch-next" ] && branch=$branch-next
[ "$(git rev-parse --abbrev-ref HEAD)" = "$branch" ] || { echo "Run it in the worktree of $branch or $branch-next" >&2; exit 2; }
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "Commit first: the worktree has changes" >&2; exit 2; }
resolved() { # the merge's conflicts, when they are all of those kinds: committed, with a line for each
  local file files how lines=() lib=$T/../../../scripts/lib kt=arcanum-parser/src/commonMain/kotlin/arcanum/parser
  local fixture=tests/fixtures/card-catalog/AllPrintings.json record= log
  files=$(git diff --name-only --diff-filter=U)
  if grep -qxF "$fixture" <<<"$files"; then
    record=1
    for file in $files; do case $file in "$fixture"|$kt/OracleParser.kt) ;; *) return 1 ;; esac; done
  fi
  for file in $files; do
    [ "$file" != "$fixture" ] || continue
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
  if [ -n "$record" ]; then # last, as it compiles the merge
    python3 "$lib/test-card-fixture.py" theirs || return 1
    log=$(git rev-parse --path-format=absolute --git-dir)/record-test-cards.log
    echo "The test-card fixture conflicts with master: recording it again (a build; it can wait long for a slot; log: $log)"
    # --rerun: Gradle doesn't know that the test writes the file, so after an earlier recording from the same master and
    # cards it would call the task up to date and leave master's copy. Staged even when recording failed, or aborting the
    # merge would refuse to touch it.
    "${ATW_GRADLE_SLOT:-$T/gradle-slot.sh}" :androidApp:testDebugUnitTest --rerun -PtestCards=record --tests '*TestCardsFixtureTest*' >"$log" 2>&1
    how=$?
    git add "$fixture" || return 1
    if [ $how != 0 ]; then
      { grep -E ' FAILED$|^e: ' "$log" | grep -v '^> Task' | head -20; sed -n '/^\* What went wrong:/,/^\* Try:/p' "$log" | head -30
        echo "Recording the test-card fixture again failed (exit $how; the whole log: $log)"; } >&2
      return 1
    fi
    lines+=("Re-recorded the test-card fixture after a conflict with master")
  fi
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
  # Both sides raising the parser's VERSION to one number merge without a conflict: raised past both, the merge amended.
  how=$(python3 "$T/../../../scripts/lib/version-both.py" .) || echo "Checking the parser's VERSION after the merge failed; check it by hand" >&2
  [ -z "$how" ] || echo "Raised the parser's VERSION, both sides had the same: $how"
fi
# After the merge, which brings the newest supported-cards.txt.
if [ -n "$chunk" ]; then python3 -I "$T/chunk-recheck.py" "$CODE" "$chunk" || exit 1; fi
# base-snapshot.sh records which commit a --from snapshot is of; retake it only when master differs from that.
ref=$HOME/projects/atw-cache/set-plans/$CODE/parser-base.ref
if [ "$(cat "$ref" 2>/dev/null)" = "$(git rev-parse master)" ]; then
  echo "The base snapshot is already master's"
  exit 0
fi
"$T/base-snapshot.sh" "$CODE" --from master || exit 1
