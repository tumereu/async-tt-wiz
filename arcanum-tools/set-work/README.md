# Adding a set to Arcanum: the procedure

This is how one Magic set becomes fully supported: every card reads, is tested and plays by the Comprehensive Rules. It is
written for a Claude Code session in this repository, with default settings, default model and default effort. That
session is the **orchestrator**. It never writes parser or engine code itself. It launches one fresh subagent (Agent tool,
`general-purpose`) per step, reads only their final replies, checks their commits and keeps the steps in order.

Why it is shaped this way: most of a set's cost is long contexts being reread, so work is split into chunks of about 15
cards, each done by a fresh worker that starts from a short plan. Each chunk is one rules area (transform, flashback,
replacements…), so a worker sees several cards exercising the same engine path, which is where existing engine bugs
surface. A worker ends once its chunk is committed with its own tests green. The comparison of every card's model with
master's and the merge to master then run in the background while the next worker builds on that commit, and a failure goes
to a later worker: a lane never waits for builds it doesn't need yet. The whole suites run on master every few merges
(`scripts/master-verify.sh`), so lanes don't each run them.

## Rules that always apply
- **The Comprehensive Rules decide.** Anything found that isn't according to them is fixed: in the parser, the engine or
  the API, whichever card or set it was found in, without asking. Only a product or API-design question goes to the
  project owner.
- **Any number of players.** Engine code and models must be right for 3+ players although the app is two-player now:
  APNAP order, "each opponent", "any opponent may", choices per player.
- **No rarity arguments.** Every card of the set is supported; none is skipped because it's rare or odd.
- **Never commit real card data,** MTGJSON files or the rules text. Tests use invented card names with real oracle
  wording (see AGENTS.md, "Arcanum libraries").
- **Unparsed text stays unparsed.** The parser never guesses.
- One Gradle job at a time per worker, always through `bin/gradle-slot.sh` (machine-wide build slots).
- Nobody loads `AllPrintings.json.gz` in a script of their own: it takes about 4.6 GB outside the builds' memory cap.
  `bin/set-cards.py <CODE> [card name ...]` prints a set's cards from a small per-set extract, written once per set.

## Several sets at once
Each set has its own worktree and orchestrator; the plan and merge steps take turns through machine-wide locks
(`bin/set-plan.sh`, `bin/plan-lock.sh`, `scripts/merge-gate.sh`). About 6 sets at a time is the machine's limit: more
saturates the build slots and memory.
- **Integrate continuously,** so a general fix reaches the other sets within the hour: each chunk starts with
  `bin/sync-master.sh <CODE> <NN>` (brings master in, takes out cards other plans did or are doing) and each finished one
  is checked and merged by `bin/check-and-merge.sh <code> <NN>`. The set isn't in `supported-sets.txt` until its close, so a mid-set merge
  changes no supported set; supported cards changed outside the set must still be named with a reason.
- **The rotating run.** The project's coordinator keeps one `scripts/master-verify.sh` running on the machine: after every
  4 merges it runs the whole suites, setSupport and the app's checks on the newest master, while merges go on, and writes
  a result to `~/projects/atw-cache/master-verify/`. The coordinator sends each failure to the lane that caused it; it goes to
  that lane's next worker ("First fix:"). A red master is acceptable: merges never wait for green, and its failures are fixed
  while new work keeps merging. Lanes never run the whole suites themselves, and no Kotlin/Wasm tests: those run only in a
  release's final check.
- **Before a general engine or parser fix,** check whether another set just fixed the same gap:
  `git log master --oneline -15 -- <file>`.
- **Rulings register** `~/projects/atw-cache/set-plans/rulings.tsv` (`CR<TAB>wording<TAB>reading<TAB>set<TAB>test<TAB>date`),
  shared by all sets: check it before deciding an unclear reading, and append each judgment call. An entry that conflicts
  with what you'd decide isn't decided in a chunk: it goes to `fixes.md`, and the fix step settles it from the CR text,
  corrects the register and changes every test that encodes the other reading.
- **Other sets' cards.** A running set's cards that read but aren't supported yet have no test guarding them, so
  `set-tests.sh --diff` prints `parserDiff cards of other running sets read differently`; each one is checked against its
  text and the rule fixed if it now reads it wrongly.

## One-time setup
Run `arcanum-tools/set-work/bin/setup.sh` from the repository root. Everything it fetches or writes lives in the local data
folder `~/projects/atw-cache` (outside the repository; the Arcanum tools, `scripts/catalog-pin.sh` and the catalog all read it):
- the rules text pinned by `ComprehensiveRules.EFFECTIVE_DATE` (`MagicCompRules-YYYYMMDD.txt`, downloaded from Wizards);
- the MTGJSON `AllPrintings.json.gz` named by `catalog/pin.properties`. MTGJSON only serves its current build, so setup
  downloads it only when its checksum matches the pin. Otherwise moving the pin (`scripts/catalog-pin.sh move`, then
  `setSupport` and `parserDiff` against the new file) is a task of its own, done before any set work;
- `all-card-names.txt` (every real card name, so tests' invented names can be checked against it), rebuilt when it is older
  than AllPrintings;
- the lock folder for the build slots.

## Choosing the set
`python3 -I arcanum-tools/set-work/bin/next-set.py` lists the candidate sets newest first, marks the supported ones and
marks `NEXT` on the set to take. Candidates are released paper sets that players draft: expansion and core sets, plus other
sets sold in draft or play boosters (masters, Modern Horizons), with at least 150 cards in their base set (MTGJSON's
`baseSetSize`), so Jumpstart, small supplements and bonus sheets don't count. They are sets of tournament-legal cards (at
least 90% legal or restricted in Vintage, never set type `funny` or `memorabilia`): Un-sets, collector editions and
playtest grab-bags aren't candidates. Sets not released yet, sets without cards and online-only sets are left out. The
order only keeps progress easy to follow; it needn't be exact.

## Card lists
Single cards from any printings are done the same way as a set: `<plan>/names.txt` makes `<CODE>` a card list (one name per
line, a card's whole name or its front face's; `#` comments; `== Title` starts a group, and each group becomes one chunk).
`<CODE>` must not be a real set's code. Every step and script below takes it like a set's; only the close differs: the names
go into `supported-cards.txt` after a blank line, under a comment naming the list (later sets' plans show it), not into `supported-sets.txt`; `setSupport` checks them only
with `-Psets=<CODE>` (`merge-to-master.sh` does so at the close); and the release note is the coordinator's.

## Steps
Below, `<code>` is the set code in lower case, `<CODE>` in upper case, `<plan>` is `~/projects/atw-cache/set-plans/<CODE>`,
`bin/` is `arcanum-tools/set-work/bin/`, and `<wt>` the set's worktree. Prompts are in [prompts.md](prompts.md); fill in
the brackets (`<wt>` and `<plan>` as absolute paths) and send them exactly.

1. **Worktree.** `git worktree add ~/projects/atw-wt/set-<code> -b set/<code> master`. All workers work there, one at a time.
2. **Plan.** In `<wt>`: `bin/set-plan.sh <CODE>` (coveredShapes, then setPlan, under the plan lock). It writes `<plan>`: `plan.tsv` (each card `UNREAD`, `TEST`,
   `REPEAT`, `SUPPORTED` or `COMES`), `chunks/NN.md`, `digest.md`, `difficult.md` (over-inclusive warnings), `notes.md` and `audit/`.
   `coveredShapes` writes one machine-wide file (`~/projects/atw-cache/set-plans/covered-shapes.tsv`), so sets take turns
   through the lock, and a set started from the same sources as the last run reuses its file.
   No card is done twice: a card done with an earlier card list (`supported-cards.txt`) or printed in a supported set (every
   printing has the same oracle text, and `setSupport` checks it there) is `SUPPORTED`, and one in the chunks or names of
   another plan without a `DONE` file `COMES` with that plan. Both get no chunk and no audit. `left-out.md` lists them as this
   set prints them; count them in the plan's summary. The set can't close before the plans its `COMES` cards come with have
   done them (`setSupport` names what is missing).
3. **Starting point.** In `<wt>`: `bin/base-snapshot.sh <CODE> --from master` (the parser's model of every local card, to
   `<plan>/parser-base.snapshot`; it marks the plan as started, and each chunk's check takes a new one of the master it has).
4. **Worker aids.** `python3 -I bin/chunk-pointers.py <wt> <plan>` adds, per card, the most alike existing parser test and
   engine scenario as `file:line`. `python3 -I bin/helper-index.py <wt> <plan>` writes `<plan>/helpers.md`, the test
   helpers' signatures and the engine scenario API workers call, including the most recently worked set's helper file
   (the `sets/*/*Cards.kt` most recently changed in git; give a set code as a third argument to choose another) and each
   shared scenario driver of the set packages (`resolveAll`, `playOut`...) once, with the file and line to import it from.
   General techniques of earlier sets are in [techniques.md](techniques.md), which every worker reads; `<plan>/notes.md` starts empty and collects this set's.
5. **Audit.** A cheap model rereads every card that already reads, so misreads in cards no test would look at come to light.
   `audit/seeded.tsv` names entries made deliberately wrong; auditors never see it.
   - Calibrate on `audit/batch-01.md`: run the audit prompt twice, with `model: haiku` and `model: sonnet`, renaming
     `audit/results-01.tsv` after each run to `audit/calibration-01-haiku.tsv` or `audit/calibration-01-sonnet.tsv`, then
     `python3 -I bin/audit-score.py <plan>`; copy the chosen model's file back to `audit/results-01.tsv`. Keep Haiku if it
     calls at least 90% of the seeded entries `incorrect` and at most 10% of its other `incorrect` calls are false alarms
     (check those against the oracle text and the CR); otherwise Sonnet.
   - Run the remaining batches with the chosen model, one fresh agent each.
   - `python3 -I bin/audit-apply.py <plan>` writes each real `incorrect` or `unsure` finding into its card's chunk entry as an
     `Audit (...)` line; flagged `REPEAT` cards become `TEST` in a new chunk.
6. **Chunks**, one worker at a time, in chunk order, with the chunk prompt. Model: test-only chunks → sonnet; otherwise
   default model if more than 5 unread, or more than 2 cards in "## Cards", or a rules-heavy theme (conditions, effects,
   copies, replacements, layers, storm, meld); otherwise sonnet. Run `python3 -I bin/chunk-models.py <plan>` instead of
   reading `difficult.md`: it prints each chunk's cards, unread, cards in `difficult.md`'s "## Cards", whether it is
   test-only ("mechanical"), its theme and the model by this rule; pass `model: sonnet` for sonnet, nothing for default.
   Each worker starts with `bin/sync-master.sh <CODE> <NN>` (its prompt says so), so it works on current master. It also runs
   `bin/chunk-recheck.py`, as plans made days apart drift: a card supported by now, or in the chunks of another plan that has
   started, leaves the chunk, with a line in the chunk file and the log saying where it went.
   After each reply:
   - `git -C <wt> status --short` must be empty, and the reply must name a commit and say that `bin/set-tests.sh <code>` was
     green on it; otherwise send the worker back to finish.
   - `bin/check-and-merge.sh <code> <NN>` in `<wt>`: it returns at once and, detached, runs `set-tests.sh <code> --diff` on that
     commit in a worktree of its own (`<wt>-check`) and then merges that commit to master through the merge gate, one check and
     one merge at a time, in chunk order.
   - Start the next chunk's worker at once, from the branch's newest commit: chunks stack. At most 3 are in flight, the
     running worker's included; with 3 in the background (the script says so) wait for one to end.
   - Keep one `bin/check-and-merge.sh --wait <code>` running in the background: it ends when a job does and prints its result
     (`--status <code>` lists all). What it hands on goes into the "First:" line of the next worker you start; the worker
     running now isn't disturbed, and later chunks don't wait:
     - `FAILED its check` (not merged) or `FAILED its merge: a check failed`: the failures. The chunks stacked on it fail with
       the same ones until the fix is in; the merge of the chunk that has the fix brings them all to master.
     - `conflict with master`: nothing to hand on, as the next worker's `sync-master.sh` meets it and resolves it.
     - `cards read differently` (merged or not): the lines. Each card is checked against its text, and the rule fixed if it's
       read wrongly. Supported and cube cards and cards no longer read stay listed until each has a reason
       (`bin/check-and-merge.sh --explain <code> "<reason>" "<card>" ...`, run by the worker that checked them).
     With no chunk left to run, a fix worker gets just that.
   - Stop the worker (TaskStop), even if it says it is waiting for background work: a finished worker woken later by a
     leftover background command rereads its whole context each time.
   - Note the chunk's result in `<plan>/coordinator-log.md`: cards done/left, commit, and from the reply: engine or parser
     bugs found and fixed, misreads, uncertain rulings, API changes, changed test expectations.
   - Cards left because the worker ran out of room go to `<plan>/chunks/NNr.md` (copy their sections) and run next.
   - A card a worker left unread and named with what it would take, a rules question it couldn't settle, or a gap it
     noticed but didn't fix, goes to `<plan>/fixes.md`.
7. **Review of Sonnet's parser work** (when Sonnet did parser chunks, not only test-only ones): one default-model agent with
   the Sonnet review prompt checks about 20 models from those chunks, all their newly read cards first. Findings go to
   `fixes.md`. A Sonnet-made misread means the next set gives Sonnet fewer parser chunks.
8. **Fix chunk.** One default-model worker with the fix prompt fixes everything in `fixes.md` (rulings-register conflicts
   included) and every unfixed "found" item of the log. If it leaves items, run fresh fix workers with the remaining ones
   until none are left.
9. **Bug-class sweep.** One default-model worker with the sweep prompt takes each engine and parser fix of the set, names
   its root cause, probes the sibling code paths with failing-first tests and fixes what fails. One card's bug is often a
   whole class (a spell handles something a triggered ability doesn't); this step finds the rest before a card does.

   Fix and sweep workers start with `sync-master.sh` too, and each of their replies is checked and merged like a chunk's
   (`bin/check-and-merge.sh <code> fixes-1`, `sweep`).
10. **Close.** Once `bin/check-and-merge.sh --status <code>` exits 0 (no job left, every chunk in master, every
    listed changed card with a reason; `merge-to-master.sh` refuses the close without them) and nothing it handed on is open. In `<wt>`:
    - `bin/sync-master.sh <CODE>` (a conflict: resolve it as it says, then run it again).
    - `bin/set-tests.sh <code> --diff`, then `bin/plan-lock.sh bin/gradle-slot.sh :arcanum-tools:setPlan --args=<CODE>`:
      0 unread.
    - Add the set to `arcanum-tools/src/main/resources/arcanum/tools/supported-sets.txt` (code and name, sorted) and, in
      the same commit, its release note `release/notes/<YYYY-MM-DD>-set-<name-slug>.txt` holding one line
      `set: <full name as in supported-sets.txt>`. Run `bin/gradle-slot.sh :arcanum-tools:setSupport -Psets=<CODE>`: every card
      of the set must pass.
    - `bin/gradle-slot.sh :arcanum-tools:viewerKeyFuzz -Psets=<CODE>`: seeded turns with the set's cards on twin boards that
      differ only in the opponent's hidden cards; it fails where a player's key stays equal while something they may see
      differs (a value `Host.loopKey` with a viewer leaves out). Fix it in the engine (`Loops`) like any rules finding.
    - Quality sample: one default-model agent with the quality-sample prompt reads 15-30 random `REPEAT` cards (they got no
      test of their own) and plays 4-5. A real defect means `REPEAT` was too loose for that kind of card: fix it, and test
      the set's remaining `REPEAT` cards of that kind.
    - Fold the set's new general techniques from `<plan>/notes.md` into [techniques.md](techniques.md): at most about 10
      new lines, rewriting a line rather than appending when it is superseded, no set history and no real card names;
      in the closing commit.
    - Accept: every check green, every changed supported card named with a reason, nothing left in `fixes.md`. Then merge
      `set/<code>` to master by the project's merge rule (here: sets merge as soon as they are accepted) with
      `bin/merge-to-master.sh <code>` (in `<wt>`; the chunk merge's checks plus the set's `setSupport`).
    - The set is done once a rotating run covers that merge with no failure traced to the set, other failures or not:
      `scripts/master-verify.sh --covers <merge commit>` says so (exit 0). Don't wait for it with a running agent; a failure the run finds in the set's work is fixed and merged like a
      chunk, and the next run has to cover that merge. Then write `<plan>/DONE` (one line: merge commit, date, set, card
      counts; `set-tests.sh` stops watching the set's cards) and remove the worktree and `<wt>-check`.

## While it runs
- **Time.** A chunk takes 10-80 minutes: test-only chunks about 10-25, heavy parser chunks 45-80. A 300-card set takes
  roughly a day of wall time; chunks run one at a time because they share one worktree and the build slots.
- **Running times, roughly:** `coveredShapes` 6-8 minutes, `setPlan` under a minute, `base-snapshot.sh` 1-2 minutes,
  `set-tests.sh` 1-3 minutes, with `--diff` a minute or two more. A merge takes a few minutes, its wait for the
  merge lock aside (the merge gate: everything compiles, and the tests the merge adds or changes pass). `sync-master.sh` takes
  seconds, unless the generated test-card fixture conflicts with master: it is then recorded again, a build that can wait an
  hour for a slot, so run it in the background; stopped midway, `git merge --abort` and run it again.
- Gradle (through `gradle-slot.sh`) waits silently for a free build slot: no output for a while isn't a hang.
- **Context.** Workers stop at about 250k context and report what's left. If one goes far past it, tell it to commit at
  the next green point and report the rest; the rest becomes a new chunk.
- **Stop and look** when a worker leaves red tests or uncommitted work it says it can't fix, when two workers in a row
  finish no card, or when one says the API lacks a concept many remaining cards need. Difficult cards and found bugs are
  not stop reasons: they are collected and fixed.
- **Your own context.** Read only workers' final replies, the log and small files; never transcripts, diffs or source.

## Cost tracking (optional, local)
`python3 -I bin/set-cost.py <code>` sums the weighted tokens (input 1, output 5, cache read 0.1, cache creation 1.25) of every
agent whose prompt starts `SET-WORK <code>`, from the local Claude Code transcripts, per agent and in total. Two measured
sets for reference: Foundations (517 cards, 111 unread at the start) about 33M; Innistrad Remastered (297 cards, 89 unread,
many double-faced and meld cards) about 38M for its agents, sweep included, plus about 3M of the orchestrator's own turns. Rules-heavy unread cards cost about 200-250k each;
test-only cards on Sonnet about 30k.
