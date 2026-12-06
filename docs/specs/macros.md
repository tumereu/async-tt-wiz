# Macros: recording a loop and repeating it (owner, 2026-12-06)

Approved in discussion with the owner on 2026-12-06 (synergy cube games have many loops). Replaces the backlog item
"Repeating a loop" (2026-11-14). Built after autoplay (`docs/specs/autoplay.md`), whose remembered answers keep the
other player's triggers from stopping a loop. Needs heavy e2e coverage and the owner's manual testing on the dev
environment before any prod release. Delete this file once built; the behaviour then lives in the catalog.

## What it is in the rules

1. A macro is a shortcut (CR 732.2a): "this sequence of actions, N times". It assumes the other players pass at every
   point of every round, as premoves do (I-D57). Another player may shorten it by acting at a point inside it; the
   rounds after that point are taken back, as a broken assumption is.

## Recording

2. Table actions → "Record macro" starts a recording. You play the loop's first round for real, as usual; a band says
   "Recording · <n> steps" with Stop.
3. At each choice made while recording (a target, a card, token or permanent to choose or sacrifice, a card in a
   graveyard, a mode, a "you may", a number) a qualifier chip appears under it saying how later rounds will choose. It
   is never a question: it starts at a guess, and a tap on it changes it, then or in the review (point 4). The guess:
   an object an earlier step of this round made → "Made this round"; an object that was there before the round →
   "This exact one"; modes, yes/no and numbers → "The same answer". Choices:
   - "This exact one": that very object, a token as well as a card, following a card through zone changes (a persist
     creature that died and returned, a land sacrificed and returned, an artifact recycled through the graveyard;
     CR 400.7); a token that has left the battlefield is gone (CR 704.5d), so the macro stops there;
   - "Made this round": the object a given earlier step of the same round created ("the token step 2 made");
   - "Newest to enter" / "Oldest": among the objects that fit, by when they entered their zone;
   - "Named <name>": any object with that name, cards and tokens alike;
   - "Any that fits": any legal one, picked the same way on every device;
   - "Ask me": the macro stops there each round and asks;
   - for modes, yes/no and numbers: "The same answer".
4. Stop opens a review panel: the recorded steps, each drawn with its cards and tokens (cards as cards), each choice
   with its qualifier, still changeable; a choice where other qualifiers would pick differently next round is marked,
   so the guesses worth a look stand out; then "Repeat ×N" (a number, at most 200) or Cancel. The recorded round stays played
   either way.
5. A recorded macro stays saved for the game: Table actions → Macros lists them, to repeat again (with a new N) or
   delete. A rematch starts with none.

## Repeating

6. Each round is worked out before it is applied, and applied only if every step works with its qualifiers. The macro
   stops before the first round that differs: an action no longer legal, a choice its qualifier can't make, a new
   question no step answers, a random result or drawn card leading down a different path, a cost no longer payable.
   The game log says why and after how many rounds ("Stopped after 37 of 100: step 3, no token made this round to
   sacrifice").
7. Other players' questions inside the loop (their "you may" triggers and the like) are answered by their autoplay
   (`docs/specs/autoplay.md`); without one, the macro waits there for them, as a premove would.
8. Undo takes back a whole macro as one step.

## Watching it

9. The other player's catch-up playback shows a macro as one band, "Alice repeats a 6-step macro ×100", with
   "round 12 / 100", "Skip to end", "Skip 10" and "Stop here". Stop here shortens it (point 1): they act at that
   point, and the rounds after it are taken back.

## Limits

10. At most 200 rounds per repeat. Large numbers (life, damage, counters, mana) never overflow.
11. Later, only if needed: folding a macro's rounds into one event when the game tree gets heavy, and counted token
    piles for very many tokens.

## Test loops (invented cards, modelled on the owner's synergy cube)

- A persist creature, a sacrifice outlet and a way to remove its -1/-1 counter ("This exact one").
- A land sacrificed and returned from the graveyard ("This exact one").
- An untapper on creature or artifact entering (a Blasting Station-like or Krark-Clan Ironworks-like engine) with
  artifact tokens and artifacts recycled through the graveyard, several cards and tokens in one round ("Made this
  round", "Newest to enter", "Named …").
- Each loop: repeated to the end; stopped by a changed state; shortened by the other player's Stop here; with the
  other player's autoplay answering their trigger; undone as one step.
