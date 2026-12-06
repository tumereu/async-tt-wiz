# Autoplay: remembered answers (owner, 2026-12-06)

Approved in discussion with the owner on 2026-12-06. Replaces the backlog wishes "Automatic answers" (2026-11-12) and
"Remembered trigger orders" (2026-11-06). Delete this file once built; the behaviour then lives in the catalog.

## Why

A "you may" of yours (say, "you may untap it when a creature enters") is a hard stop for the other player while you are
away: nothing assumes choices. Autoplay lets you answer such repeated questions once for the rest of the game, and the
other player's device then answers them for you, as it passes for you where you could only pass (STK-026).

## What is remembered

1. **"You may" answers.** The question shows a "Remember" switch. On, your answer (yes or no) is remembered for that
   ability. Only the yes or no is remembered: whatever a yes then asks (targets, cards, a payment) is still asked as
   usual (Quick may still answer a one-answer question, SYS-063).
2. **Trigger orders.** The order-of-triggers question (STK-183, STK-185) shows the same "Remember" switch. On, that
   group of triggers is remembered as "I don't care", with the order you sent locked. Later, when all the triggers you
   are asked to order belong to a remembered group, they go on the Stack in that group's order, without asking.
   - If several remembered groups hold them all, the smallest (most specific) group decides; between groups of the
     same size, the one remembered last.
   - Remembering a group identical to one already remembered replaces it.
3. **What counts as the same ability:** the same ability of a card with the same name, or of a token of that card.
   Where that is too coarse for a player, they don't use autoplay there.

## Who answers, and where it is kept

4. Autoplay is part of your settings for that game, kept on the server like your response mode (SYS-071, SYS-173):
   outside undo, rewinds and the game's history, and turning "Remember" on or clearing an entry is no event. Undo never
   forgets or restores remembered answers.
5. Whichever device runs the step answers a remembered question for you, the other player's too while you are away,
   as your own answer. The other player never sees your autoplay settings, only their effects, as with Quick.
6. **Control** (STK-036) always asks: in Control nothing is autoplayed, on any device, and the remembered answers wait
   unused until you leave Control.
7. Your catch-up playback (HIS-095) doesn't stop at an autoplayed answer (Control excepted, which stops as it does
   today); the game log shows it as your answer.

## Seeing and clearing them

8. Table actions (TRN-010) gets "Autoplay": the list of this game's remembered answers and trigger groups, each drawn
   with its card(s) (cards as cards) and its answer or order, each with its own clear button.

## Scope

9. Remembered answers belong to one game. A rematch starts with none.

## Catalog entries this changes

- STK-185 ("always asked their order, in every response mode"): except a group autoplay covers (point 2).
- TRN-010 (Table actions): gains Autoplay (point 8).
- HIS-095 (catch-up playback stops): not at autoplayed answers outside Control (point 7).
- New entries for points 1–9. STK-172 and SYS-063 (Quick never answers trigger orders) stay: Quick itself doesn't
  change.
