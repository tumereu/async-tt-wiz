# Choices among revealed cards, answered or not (owner, 2026-12-06)

Approved in discussion with the owner on 2026-12-06, from prod report 5HZ5J7 (Dread Fugue: the only card that could be
chosen was taken without a word, CR 609.3, and players expect the panel they know from their own choices). Delete this
file once built; the behaviour then lives in the catalog.

Applies to every choice among cards revealed or shown as a reveal (HIS-110, HIS-114, HIS-233, and the looks and mills of
STK-224). Targets are out of scope: their arrows already show what was chosen.

## A "choice" is a whole answer

1. A choice is one full combination the rules allow ("choose two" when exactly two can be chosen is one choice, both
   cards). A choice is answered without asking only when exactly one combination is legal: by Automatum in every
   response mode (as today), and by Quick (SYS-063) under the same rule.

## The chooser's panel

2. The chooser always gets the one panel of STK-224 and STK-225, also when the choice was answered without asking:
   - the cards that can be chosen, then the group's other cards under "Other cards", as a search shows them (STK-190);
   - a choice answered without asking (only one legal, or Quick) shows its cards with the same selection border a
     tapped pick has;
   - when nothing can be chosen, every card is under "Other cards" with the line "No card could be chosen".
3. An answered panel needs only OK, which acknowledges it: local and non-blocking like a reveal's OK (HIS-153, HIS-154).
   Nothing waits for it on the other player's device.

## The other players' panel

4. Every other player who may see the cards gets the same panel too, the revealing player included (today their own
   hand opens nothing for them, HIS-155): the cards as the chooser saw them, with the chooser's answer bordered once it
   is made. Besides showing what was picked, it tells the revealing player that the opponent saw their cards. Its OK is
   local and non-blocking as well.

## Random picks

5. A card picked at random ("discard a card at random") shows in the same panels with a border of its own, not the
   choice's, since nobody chose it: the colour is settled with the owner in the gallery.

## Catalog entries this changes

- HIS-155 (your own cards open no panel): not for a choice another player makes among them (point 4).
- STK-224, STK-225: also when the choice is answered without asking (point 2).
- SYS-063, STK-172 (Quick answers one-answer questions): "one answer" means one legal combination (point 1).
- New entries for points 1–5.
