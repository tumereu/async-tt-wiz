#!/usr/bin/env bash
# Checks a finished chunk and merges it to master in the background, so the set's lane starts its next worker at once
# (owner, 2027-01-02): chunks stack on set/<code>, and their checks catch up, as the rotating run does on master.
#   check-and-merge.sh <code> <NN>      in the set's worktree, once the worker's chunk is committed: notes the commit, starts
#                                       its job detached and says whether the next worker may start. <NN> names the chunk
#                                       (03, 07r) or other work (fixes-1, sweep)
#   check-and-merge.sh --wait <code>    waits until a job ends and prints every result not printed by it before; at once
#                                       when there is one, or when no job runs
#   check-and-merge.sh --status <code>  one line per job, and the changed cards without a reason; exit 0 when none runs,
#                                       every chunk is in master and no such card is left, else 1
#   check-and-merge.sh --explain <code> "<reason>" "<card>" ...   why those cards' listed changes are right (model-changes.py)
# A job: set-tests.sh <code> --diff on that commit, in a worktree of the lane's own (<wt>-check; its builds are kept between
# jobs), then, if it passed, that commit through the merge gate (scripts/merge-gate.sh). Jobs take turns in the order
# they were started: one check and one merge at a time in a lane, a check beside the merge of the chunk before it.
# A chunk whose check fails isn't merged. The chunks after it contain it, so they fail with it until one brings the fix,
# and that one's merge brings them all. Cards whose models changed (the comparison's supported, cube, no longer read, read
# differently) don't hold the merge: the result lists them, for the next worker to check. The supported, cube and no longer
# read ones stay listed until each has a reason; until then --status and the set's close (merge-to-master.sh) fail.
# A job is the folder <plan>/checks/<number>-<NN>: commit, pid, step, check.log, merge.log, diff/parser-diff.txt and, at the
# end, result, whose first line also goes to <plan>/coordinator-log.md. One that was killed (a reboot) has no result and
# shows as stopped: start it again. To stop one: kill -- -$(cat <its folder>/pid).
# Exit 2: usage or setup, nothing started. Its tests: scripts/check-and-merge-test.sh.
set -u
T=$(cd "$(dirname "$0")" && pwd)
poll=${ATW_CHECK_POLL:-20} retry=${ATW_CHECK_RETRY:-300} # seconds
most=3 # chunks in flight in a lane, the one being written included

usage() { sed -n '2,/^set -u/p' "$0" | sed '$d; s/^# \{0,1\}//' >&2; exit 2; }
plan_of() { # the set's code and folders
  [[ $1 =~ ^[A-Za-z0-9]+$ ]] || usage
  code=$(echo "$1" | tr 'A-Z' 'a-z'); CODE=$(echo "$1" | tr 'a-z' 'A-Z')
  plan=$HOME/projects/atw-cache/set-plans/$CODE checks=$HOME/projects/atw-cache/set-plans/$CODE/checks
  [ -d "$plan" ] || { echo "check-and-merge.sh: no plan $plan" >&2; exit 2; }
}
jobs_of_set() { ls -d "$checks"/[0-9]*-* 2>/dev/null; } # in the order they were started
# A job holds the lock on its alive file while it runs; the builds it starts don't inherit it (their daemons live on).
runs() { [ ! -e "$1/result" ] && ! flock -n "$1/alive" true; }
running() { local d; for d in $(jobs_of_set); do ! runs "$d" || echo "$d"; done; }
title() { echo "$(basename "$1" | cut -d- -f2-) ($(cut -c1-9 "$1/commit"))"; }
in_master() { git merge-base --is-ancestor "$(cat "$1/commit")" master; }
state() {
  if [ ! -e "$1/result" ]; then
    if runs "$1"; then echo "$(title "$1"): $(cat "$1/step")"
    elif [ -e "$1/result" ]; then head -1 "$1/result"
    elif in_master "$1"; then echo "$(title "$1"): stopped, but in master"
    else echo "$(title "$1"): STOPPED without a result: start it again"; fi
  elif ! grep -q '^[^:]*: merged' "$1/result" && in_master "$1"; then echo "$(head -1 "$1/result") (in master since, with a later one)"
  else head -1 "$1/result"; fi
}

start() { # start <NN>
  local branch root last job n
  [[ $1 =~ ^[A-Za-z0-9][A-Za-z0-9-]*$ ]] || usage
  branch=$(git rev-parse --abbrev-ref HEAD); root=$(git rev-parse --show-toplevel)
  case $branch in "set/$code"|"set/$code"-*) ;; *) echo "Run it in the worktree of set/$code" >&2; exit 2 ;; esac
  [ -z "$(git status --porcelain)" ] || { echo "Commit first: the worktree has changes or untracked files" >&2; exit 2; }
  for job in $(running); do
    [ "$(basename "$job" | cut -d- -f2-)" != "$1" ] || { echo "$1 is being checked already ($job)" >&2; exit 2; }
  done
  last=$(running | tail -1)
  n=$(jobs_of_set | wc -l)
  job=$checks/$(printf %03d $((n + 1)))-$1
  mkdir -p "$checks" && mkdir "$job" || exit 2
  git rev-parse HEAD >"$job/commit"
  echo "$branch" >"$job/branch"; echo "$last" >"$job/after"; echo "waiting for its turn" >"$job/step"
  exec 5>"$job/alive"; flock 5
  setsid nohup "$T/check-and-merge.sh" --job "$code" "$job" "${ATW_CHECK_WORKTREE:-$(dirname "$root")/set-$code-check}" >"$job/job.log" 2>&1 </dev/null &
  echo $! >"$job/pid"
  exec 5>&-
  echo "Started the check and merge of $(title "$job"): $job"
  n=$(running | wc -l)
  if [ "$n" -lt $most ]; then echo "$n in the background: start the next worker now"
  else echo "$n in the background: start the next worker when one has ended (check-and-merge.sh --wait $code)"; fi
}

await() { # await <file>: until the job before this one has it, or runs no more
  local before; before=$(cat "$job/after")
  [ -n "$before" ] || return 0
  until [ -e "$before/$1" ] || ! runs "$before"; do sleep "$poll" 5>&-; done
}
end() { # end <its outcome> [<log to hand on>]
  local line explain
  line="$(title "$job"): $1"
  explain=$(grep -E '^parserDiff .*: [1-9][0-9]*( |$)' "$job/check.log" 2>/dev/null)
  {
    echo "$line"
    [ -z "${2:-}" ] || { echo "the end of $2:"; tail -60 "$2"; }
    [ -z "$explain" ] || [ "${2:-}" = "$job/check.log" ] ||
      printf 'cards read differently, each to check against its text (whole list: %s):\n%s\n' "$job/diff/parser-diff.txt" "$explain"
  } >"$job/.result"
  rm -f "$job"/diff/*.snapshot
  echo "- $(date '+%F %H:%M') check-and-merge $line$([ -z "$explain" ] || echo "; cards read differently to check: $job/result")" >>"$plan/coordinator-log.md"
  mv "$job/.result" "$job/result"
  exit 0
}
run() { # the detached job, in the folder $job, its check in the worktree $wt
  local commit name main rc tries
  commit=$(cat "$job/commit"); name=$(basename "$job" | cut -d- -f2-)
  main=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
  cd "$main" || exit 2
  await checked
  echo "checking" >"$job/step"
  git worktree prune
  if [ ! -e "$wt/.git" ]; then git worktree add -q --detach "$wt" "$commit"
  else git -C "$wt" reset -q --hard && git -C "$wt" clean -qfd && git -C "$wt" checkout -q --detach "$commit"; fi 5>&- ||
    end "FAILED, no check worktree at $wt" "$job/job.log"
  tries=0
  while :; do
    (cd "$wt" && ATW_DIFF_OUT=$job/diff arcanum-tools/set-work/bin/set-tests.sh "$code" --diff) >"$job/check.log" 2>&1 5>&-
    rc=$?
    case $rc in
      75) echo "no room for a build in 3 hours: waiting on" ;;
      137|143) [ $((tries++)) = 0 ] || break; echo "the build was killed: once more" ;;
      *) break ;;
    esac
  done
  case $rc in 0|6) ;; *) end "FAILED its check (set-tests.sh --diff, exit $rc), not merged" "$job/check.log" ;; esac
  echo "checked, waiting to merge" >"$job/step"
  : >"$job/checked"
  await result
  echo "merging" >"$job/step"
  for tries in 1 2 3 4 5 6; do
    "$main/scripts/merge-gate.sh" "$commit" -m "Merge branch '$(cat "$job/branch")' ($name)" >"$job/merge.log" 2>&1 5>&-
    rc=$?
    [ $rc = 3 ] && [ "$tries" != 6 ] || break
    sleep "$retry" 5>&- # master's checkout wasn't ready
  done
  case $rc in
    0) end "merged$(git log --first-parent --merges -n 200 --format='%h %P' master | awk -v c="$commit" '$3 == c { print " as " $1; exit }')" ;;
    4) end "FAILED its merge: conflict with master (the next worker's sync-master.sh meets it)" "$job/merge.log" ;;
    5) end "FAILED its merge: a check failed on the merge with master" "$job/merge.log" ;;
    *) end "FAILED its merge (merge-gate.sh exit $rc)" "$job/merge.log" ;;
  esac
}

case "${1:-}:$#" in
  --job:4) plan_of "$2"; job=$3 wt=$4; run ;;
  --wait:2)
    plan_of "$2"
    while :; do
      before=$(running); shown=
      for d in $(jobs_of_set); do
        [ ! -e "$d/seen" ] && ! grep -qxF "$d" <<<"$before" || continue
        shown=1; : >"$d/seen"
        if [ -e "$d/result" ]; then cat "$d/result"; else state "$d"; fi
      done
      [ -z "$shown" ] && [ -n "$before" ] || break
      sleep "$poll"
    done
    echo "$(running | wc -l) in the background" ;;
  --status:2)
    plan_of "$2"
    open=0
    for d in $(jobs_of_set); do
      state "$d"
      ! runs "$d" && in_master "$d" || open=1
    done
    python3 -I "$T/model-changes.py" open "$CODE" || open=1
    exit $open ;;
  --explain:[4-9]|--explain:[1-9][0-9]*)
    plan_of "$2"; shift 2
    python3 -I "$T/model-changes.py" explain "$CODE" "$@" ;;
  -*|:*) usage ;;
  *:2) plan_of "$1"; start "$2" ;;
  *) usage ;;
esac
