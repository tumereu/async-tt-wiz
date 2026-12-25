# Backlog

Changes the owner wants but that are not built yet. The feature catalog
(`docs/features/`) describes the app as it is; this file holds what should change.

- Entries are added only with the owner's approval, one line each, naming the
  catalog entries they would change.
- Building an entry deletes it from here and updates the catalog in the same commit.
- A larger change has its spec in `docs/specs/`; building it moves the behaviour into the catalog and deletes the spec.

## Ready to build

Owner, 2026-12-24:

- See a macro's steps while the other player repeats it (HIS-279, STK-246): a tap on the notice over your main button opens the steps of the macro, read only, as its own player reviews them.

Owner, 2026-12-14:

- Companions (HIS-091, HIS-112): companions are not properly supported yet. When companion support is built, putting your companion into your hand (the special action of CR 702.139c) gets its own event text and play shown ("Bob put <card> into their hand"), instead of today's generic "Bob used <card>" play shown (which logs a fault, `PlayShows.special`) and "activated <card>'s ability" log line; `CastFlow.specialActionDone` has no companion case yet.

After 0.3.5 (owner, 2026-11-27):

- See a Stack entry's targets again (STK-018, STK-058, STK-126): holding an entry in the Stack list (on its text part, so holding its card still inspects it, TBL-104) fades the Stack list out while held and draws that entry's target arrows and highlights on the table, so any entry's targets can be looked up again, not only the top one's.

Full-verify findings before 0.3.4 (owner, 2026-11-26: test failures go to the backlog, the release goes ahead):

- E2E race in `MainPhaseUndoTest.whenTheOtherPlayerHasSeenItsPassesUndoIsStillFree` (HIS-076, HIS-168): Bob's phone shows Alice's undo (logged), but under load his table plays on to her next pass before the test reads `transition.undone`; the test should keep the undo it saw as it passed (a first try with an `everyRun` hook still failed alone: find why).
- Older-history stall in timeline mode (HIS-005; found by `TimelineWholeGameTest` under load): a page holding only events the strip doesn't show asked for no further page; the fix (also ask after each board published) is on branch `fix/older-history-stall`, to gate after the release.

### Earlier

Playtest and gallery notes (owner, 2026-11-11):

- Engine non-null hygiene (owner, 2026-11-11, lower priority): the engine's ~107 `!!` are read in the owner's engine review (Needs discussion), not swept blindly.

Queue (owner, 2026-11-09 evening), in any order: the items below. The evidence selection's running total is not wanted for now (owner).

Parser report decisions (owner, 2026-11-09, relayed by session async-tt-wiz-74), queued after the engine items; not built ahead of them without asking the owner:

- Support set by set, the rest (SYS-082 is built: the catalog's marks count a card as supported by a printing in a supported set or on the single-card list, `arcanum-tools/src/main/resources/arcanum/tools/supported-cards.txt`, first the owner's Powered Synergy Cube; the server's set pods and the app follow them). Still to do: compare the list with the owner's own edited prod cube, in case they changed anything else; and check how a game or a draft already holding cards that are no longer supported behaves, raising that with the owner rather than deciding. This changes what players can use: catalog entries change and e2e covers it.

Old forms only read now, found at the wipe (2026-11-09; read, not run; can be done any time after the wipe release):

- `EngineEventText.hidden`'s line-only branch (a rewind's own line start): no game holds such an event after V74 and no caller found makes one. `GameDevice.finish` and `Authority.make` don't refuse one, though: a draft sent empty while a line is due would make it, so refuse that first. Its test `anOldRewindLineStartIsShownNowhere` names HIS-086, whose entry stays as it is; agree with the owner how that test goes.

## Waiting for a repro or more detail (owner playtests, from 2026-11-05)

Each owner-reported bug gets an e2e test that fails before the fix.

- Fix: the "Rest → <target>" combat quick action declares the attack; it must only stage the remaining attackers (CMB-028; no entry change). It did not reproduce in 3 scenarios: keep it until it happens again with more detail.
- Cost phrase highlight (STK-047; owner 2026-11-12, Demonmail Hauberk's "Sacrifice a creature" while picking the sacrifice): didn't reproduce on 2026-11-12 (the parser's spans and the pick bar light "a creature" as STK-047 says). Owner 2026-11-13: wait until it happens again; it may have been a misreading of the UI or a UX problem that further playtesting shows.
- Stack ability token (STK-046): its art is clipped with black at the bottom; the owner describes it later (holding it to inspect is covered by e2e StackAbilityTest).
- Parked until the owner has tested 0.3.0: the bubbles saying why something shook may get in the way; maybe the shake alone is enough (TBL-212).
- Parked until the owner has tested 0.3.0: a stack whose cards are all tapped counts "0/3" (TBL-054).
- Parked until the owner has tested 0.3.0: the desktop quick look works on every draft card (every mode's cards and the Picks dialog), not only the pack you pick from (WEB-117).

## Specified, not started



- Booster randomness check (owner 2026-11-13; lowest priority, after all other queued work, for peace of mind): a sealed DFT pod in prod ("Vroom vroooomm!", 9 packs) gave one pool Lifecraft Engine ×3, Demonic Junker ×2, Full Throttle ×2. The recipe and sheet weights were checked (MTGJSON play booster, rares weight 8, mythics 4, seed from SecureRandom through RandomV1's SHA-256 stream), and the pattern is about 1 in 230 for a pool of 12 rares, so nothing points at a bug. Check the real generator statistically anyway: generate about 100,000 DFT sealed pools (9 packs) with `SetBoosters.generate` from the pinned catalog's DFT recipe, test each sheet's card frequencies against its weights (chi-squared per sheet, rare-or-mythic split, wildcard and foil slot rarities), test independence between packs and slots (no correlation between consecutive draws), and report where the observed pool falls in the distribution of repeats. A JVM tool or test reading the local pinned MTGJSON file (no real card data committed); report the numbers to the owner in plain words. No code change unless the check finds a fault.

## Needs discussion

- Replays reveal decks before a later match of the same lobby or pod — discuss options (owner, 2026-11-29): a replay opens as soon as its match ended (HIS-260) and shows both hands from the opening (HIS-263), so watching match 1 shows the other player's deck before match 2 of the same lobby or pod. Accepted for now.
- Which entry does a Stack-targeting entry point to (owner, 2026-11-27): in a long Stack (say 20 effects) a spell or ability that targets another Stack entry only rings the Stack (STK-126), and the Stack list names its target in words (STK-018); there is no way to see at a glance which entry it is. Discuss how to show it.
- Own-picks history for the other modes (owner, 2026-11-25): Winston, Winchester, Grid, Rochester and Rotisserie's History icon opens only the opponents' picks (DRF-160), not your own picks with what you were offered as Booster's (DRF-207) and Arena's (DRF-289) do; discuss giving them that.
- Owner's own review of the Arcanum engine (owner, 2026-11-11): the owner reads the engine code by hand and discusses improvements with Claude, looking for things that slipped in while unreviewed, like the per-creature `Engine.combatCost`. The public API part was discussed on 2026-11-12 and settled in the engine API rework (merged 2026-11-12). Still open: reading the engine's code itself, including its ~107 `!!`. Nothing there is changed before that discussion.


- Warn before a useless ability (report 82PG8P): warn, never block, before paying for an ability that would do nothing right now (Frodo's first ability when he is no longer a Citizen; legal, checked when it resolves, and the type may still change in response).

- Arcanum engine: a streaming `perform` — called with a state, it returns a channel/stream of updates (changes in order, decisions as they come) instead of one finished `Outcome`, so the host can show the quick first results at once and keep the UI responsive while a long chain (many triggers, state-based actions, loops) resolves. A candidate fix for UI-feels-slow cases; keep every update reversible (D59) and the engine stateless; undo mid-stream = discard the stream's remaining updates and revert the applied ones (owner, 2026-11-04). Architecture check (2026-11-04) recommends not now: it speeds up only long chains (board wipe, big turn changes, 40–80 ms on the Pi), and on a tentative line nothing may be shown before the whole outcome passed the information rule; if the own-action measurements (SYS-030) still show chains as the slow cases, a plain callback on `perform` handing over changes as they are recorded rather than a channel. Owner to decide.
- The step arrow's pass worked out ahead of time (optional, decided later; owner 2026-11-06: not now, after the End turn speed work): while the player looks at the board, the idle engine thread works out their step-arrow pass on a probe, so the tap only applies the result (frame-fast passes, some battery cost). Decide on the own-action measurements (SYS-030).

- Summoning-sick permanents in the same battlefield group as their non-sick copies (owner idea, 2026-11-07; owner testing first): one group regardless of sickness with a "2 sick" badge, attacks picking a non-sick member first, so groups don't reshuffle after the turn.

- Choosing hand cards in the hand itself (owner, 2026-11-24; discuss and analyse first, not to be built now): when a choice asks for cards from your hand (a discard while something resolves, a cost discarding or exiling a hand card), picking them straight from the hand row might be better than picking them in the choice panel. General rule meanwhile (owner): whenever you can't interact with your hand cards, they are dimmed (ZON-095), never during animations: avoiding flicker matters more. Questions for the analysis: how chosen cards look in the hand, how a choice with a count (discard two) or a minimum/maximum is confirmed, how it works with the hand band scrolled or crowded, on the desktop, and for choices that mix hand cards with cards from other zones.

- Rule references the compiler can check (owner, 2026-11-15; parked, to think about, not now): replace plain-text `// CR 613.4c` citations with annotations naming the rule number, store each cited rule's text or a checksum of it, and have a build job list which rules the code relies on and which of them changed when the Comprehensive Rules pin moves, so a renumbered or reworded rule can't go unnoticed (today's citations are comments the compiler doesn't check; the 2026-11-15 pin move uses a one-off citation delta tool in arcanum-tools instead).

## Needs design

- Stats colours (owner, 2026-11-19): separate stats for cast costs and for cast costs + abilities (colour identity), instead of today's one view by colour identity (DRF-230, DRF-117).
- Multicolour cards in the Stats colours (owner, 2026-11-19): show split colours, or add a multicolour card to each of its colours' stats, instead of one Multicolor bucket (DRF-230, DRF-117).

## Later (nice to have)

- Undo warning after a branch past the other's request (HIS-210, HIS-251; owner 2026-12-12, polish): when your Undo discards the other player's premoves and their undo request, the Undo dialog's library-reshuffle warning still counts their discarded part as taken back; it should count only what is really undone.

- OM1's bonus sheet (owner, 2026-11-25): OM1 packs use the Arena recipe, whose bonus slot (1 in 24 packs) draws from 40 OMB cards; 14 aren't supported yet (Mindbreak Trap, Opposition Agent, Wedding Ring, Hex, Tangle and others), so under the bonus-sheet rule the whole sheet is left out and the slot becomes a common. Kept out for now; revisit when more sets are supported (support the 14, or drop only unsupported bonus cards).

- Choose a card's printing (art) in decks and cubes.

- Desktop zoom range (owner, 2026-11-25): if the 4× desktop battlefield cards turn out a problem, allow zooming further in both directions, past today's least 0.325× and largest 2× (WEB-084, TBL-010). Not a blocker.
