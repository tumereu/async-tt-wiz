# Zones

Hand, library, graveyard and exile piles and their view, moving cards between zones, and hidden information.

## How it works

Each player has a hand, a library, a graveyard and an exile pile. Your hand row shows your cards face up and keeps
their order; the other player's hand shows only card backs and a count. The piles show only their top card with a
count, and a library shows no card face, except its top card to a player an ability lets look at it. Graveyards and exiles are public: a tap opens a search view of
either player's that you may look through freely, without the other player knowing. Nobody moves cards between zones by
hand: Automatum moves them as the rules say, and a drag only means what it means to Automatum. Your own library's menu
also lets you look through your deck as you play it, which changes nothing in the game.

## Hands

- **ZON-001** Your hand row shows your cards face up. The other player's hand shows card backs, but for a turn or combat of theirs you control (TRN-172). (r64)
- **ZON-125** In portrait the other player's hand is a small fan of card backs in their life and pile row, after their piles (their dungeon too) and never over them, with its count at its right; it has no row of its own (the battlefields take that room). (r64, owner 2026-11-29)
- **ZON-126** In landscape (phone layout) the other player's hand is their hand row in the top bar, looking just like yours (TBL-009); on the desktop table it is the same small fan as in portrait, with its count in their seat header, after their piles (WEB-016). (r64)
- **ZON-127** Holding one of the other player's hand cards inspects it as a covered card (TBL-109); cards of their hand that are revealed or looked at open in a panel (HIS-110). A look at a hand ("Look at target player's hand.") opens a panel above the looker's hand titled "You look at Bob's hand" with its cards and OK, and one above the hand's owner's titled "Alice looks at your hand" with the cards looked at, each with the reveal's stops, refusals and OK; not when a choice of the looker's shows those cards (STK-225). (r64; owner, 2026-12-01)
- **ZON-144** A look at cards of a library ("Look at the top card of your library. If it's a snow card, …") opens a panel above the looker's hand titled "You look at the top card of your library" ("the top 3 cards", "Bob's library") with the cards and OK, unless a question or choice of theirs shows those cards; nobody else gets a panel, the library's owner neither. (owner, 2026-12-25)
- **ZON-145** A look at a face-down creature ("Look at target face-down creature.") opens such a panel for the looker alone, titled "You look at Bob's face-down creature", with the card's front and OK; none when they may see that card anyway. (KTK fixes)
- **ZON-002** A hand keeps its card order: hand cards slide aside when cards come or go, and a hand is never reordered (ZON-081). (r45)
- **ZON-081** Your hand row keeps every card at its full size and never reorders: a drag that starts on it and first moves sideways pans the hand, one that first moves up or down drags the card (ZON-077). In landscape your hand is a fan instead (ZON-138), where a sideways drag turns it (ZON-139). (r44, owner 2026-11-25)
- **ZON-128** A hand wider than its row pans between its ends, stretching past an end like a rubber band and springing back on release (TBL-014); a hand that fits springs back to the middle. (r44)
- **ZON-138** In landscape (phone layout) your hand is a fan like the desktop table's (WEB-073), between your piles and the controls: its cards turned a little either way and overlapping, standing over the battlefield with the bottom fifth of each below the screen's bottom, without the hand row's background; your cards from other zones at its right end after the divider (ZON-079), the hand's count at its right end in the bottom bar. Portrait keeps its row. (owner 2026-11-25)
- **ZON-139** As many cards as fit with at least 20 dp of each in view (about 10 on an 892 dp wide screen with 1× hand cards) make a still fan; with more, a sideways drag turns the hand's cards like a wheel through that many places, your cards from other zones staying at its right end. A flick carries it on a little, slowing down, and it always comes to rest on a whole card; cards turned away sink below the screen's bottom along the fan's curve, without fading. It stops at its ends (the first card no further right than the fan's right end, the last no further left than its left end), never goes round, and the hand keeps its order (ZON-081). Once the hand fits again the fan forgets its turn. (owner 2026-11-25)
- **ZON-140** A turning fan shows a small "+N" (white on dark teal) at the bottom of each end with N cards turned away there; the hand's count stays as it is. (owner 2026-11-25)
- **ZON-141** In the fan, up or down drags a card (ZON-077), and a tap, a double-tap and a hold do what they do in the row (ZON-079, ZON-004, TBL-104). A raised card stays raised while the fan turns: turned away, it stands popped out over the fan's end it went past. (owner 2026-11-25)
- **ZON-142** A card drawn into a turning fan lands in its place in the hand's order; when that place is turned away the "+N" counts it, and the fan never turns by itself. (owner 2026-11-25)
- **ZON-003** Holding a finger on an empty part of a hand previews nothing. (r28)

## Piles on the table

- **ZON-031** Library, graveyard and exile piles show only their top card at single-card size, with a card count. (r45)
- **ZON-012** A library pile never shows a card face to either player (no "known card" marker), except a top card someone may look at (ZON-143). (r45; problem report 22C24A, 2026-11-30)
- **ZON-143** While an ability lets you look at the top card of your library (CR 401.5: "You may look at the top card of your library any time"), your Library pile shows that card face up to you with the eye in its corner, and the new top card after every draw or other change, also while a choice is pending; holding the pile previews it as a graveyard's top card (ZON-032). A top card played revealed shows so to both players. While a spell is being cast or an ability activated, a top card that changed meanwhile (a Bird cast from the top) stays hidden until the spell has been cast (CR 401.5). (problem report 22C24A, 2026-11-30)
- **ZON-030** A graveyard or exile pile shows its newest card on top; removing it shows the next one down, and cards arriving together land in order so the last one is on top (milling 3 puts the third on top), unless their owner is asked to order them (STK-289). (r27; owner, 2026-12-25)
- **ZON-092** An exile pile holding a card with counters (a suspended card's time counters, say) carries a small marker at its top-right corner, opposite its count: a violet dot ringed in white with a white centre. (r58)
- **ZON-032** Holding a graveyard or exile pile previews its top card. (r8)

## Library menu

- **ZON-078** Tapping a library opens its menu; double-tapping one does nothing (nothing is drawn by hand, SYS-069). (r45)
- **ZON-129** The Library menu shows what Automatum offers for the library's top card (playing or casting it from the top, as a card that lets you play lands from the top of your library allows), one row each with the card's name ("Play · Forest", "Cast · Storm Spark"), used as in a card menu (TBL-126); a land there that an effect keeps from entering the battlefield has its "Play" greyed (TBL-252). (r45, owner 2026-12-31)
- **ZON-130** Your own Library's menu also always has the View deck cell (ZON-093), the other player's never. When Automatum offers nothing for the other player's Library, tapping it opens no menu and it shakes (TBL-118). (r45)

## View deck

- **ZON-093** View deck, a cell in your own Library's menu (greyed only when you have no cards in the game), opens a panel "Deck" with your deck as you play it: your own cards in the game (no tokens; the deck you play with, no sideboard). Looking only: nothing in the game changes and no event is made. (r60)
- **ZON-131** The Deck panel is a sheet as the Stack list is, closed by a borderless X at its top right as the Source dialog is. (r60)
- **ZON-132** The Deck panel shows the cards as pictures in the deck views' type groups (SYS-051, "Creatures · 12"; cards by name, ×N for copies) at the Panels card size (TBL-034) as every card panel's, as many per row as fit. Holding a card inspects it. (r60)
- **ZON-133** Two chips at the Deck panel's top switch between "All · N" (the whole deck, the start) and "Still in library · N" (the deck without the cards you have seen leave your library: those you can see now in your hand, on the battlefield, in a graveyard or exile; a card that left face down unseen stays in it), never in library order. (r60)

## Library order

- **ZON-023** Library order is hidden: a card put on top or bottom of a library, or looked at and left in place, keeps that place until the library is shuffled, so draws and other top-end actions take it first. Nothing on the table shows which places are known (ZON-012). (r53)
- **ZON-024** A new line of play reshuffles the unknown parts of both libraries, known places kept (HIS-042): drawing, undoing and drawing again gives a new card, the same one while the game's "Reshuffle libraries on undo" is off (LOB-282). (r48; owner, 2026-11-26)

## Graveyard and exile

- **ZON-033** Tapping either player's graveyard or exile opens its search view at once, also while reviewing the timeline or while a result is pending (looking has no game effect); another tap on it closes the view, and an empty pile shakes instead. Nothing moves a pile's cards by hand. (r61)
- **ZON-035** Double-tapping a graveyard or exile pile leaves its search view open: the first tap opened it, the second does nothing more. (r61)
- **ZON-036** Graveyards and exiles are public, so looking through either player's is free: the view is personal, records no history and is never shown to the opponent. (r45)

## The graveyard and exile view

- **ZON-037** The view groups cards under coloured type headers with counts like "Creature (3)" (non-empty types only), types in the shared order (SYS-051), names alphabetical, copies grouped ×N. (r35)
- **ZON-049** The graveyard/exile view's cards sit in up to 3 columns, left to right then down; a partial last row starts at the left. (r45)
- **ZON-061** A drag on empty space in the view, a double-tap-drag anywhere in it or two fingers scroll it; there is no selection box. (r45)
- **ZON-058** Tapping a card in the graveyard/exile view opens its card menu (TBL-116): what Automatum offers for it (a flashback cast, say) as rows, nothing else; something it offers but can't do now (a flashback card that can't be cast now) is a greyed row saying why (TBL-123); a card Automatum offers nothing for opens no menu. Holding it inspects it (TBL-104). (r52; owner, 2026-11-27)
- **ZON-094** A card in the exile view shows its state as a word on its chip before its counters, and as a line in Inspect (TBL-104): "Plotted", "Foretold" (also on a card exiled face down: that it is foretold is public, what it is stays hidden) or "Warped"; copies with a different state keep their own places. (r60)
- **ZON-091** A card in the exile view shows its counters, any kind, as a battlefield card does: bubbles on its art (TBL-135, a plain "3" for three time counters), sized with the card; copies with different counters keep their own places. Holding it lists them (TBL-104). (r71)
- **ZON-038** The view closes on ✕, on a tap outside it, or when its pile empties. (r45)

## Moving cards

- **ZON-077** A drag is what it means to Automatum: a hand card dropped on the Battlefield or the Stack is played or cast as by a double-tap (ZON-004), one card at a time; a creature dropped in the combat area joins the declaration (CMB-028). (r53)
- **ZON-134** Nothing is placed by hand (TBL-004): a drag that starts on a battlefield card pans the table unless the combat area is there to take it, and a card dropped back on its own Battlefield or into its hand returns without a shake. (r53)
- **ZON-135** Any other drag (to another zone, from a pile or panel, the Stack's entry, several hand cards, a creature that can't join) is refused: the card goes back and shakes (TBL-118). (r53)
- **ZON-046** Cards moving between any piles (library, graveyard, exile; yours or the opponent's) fly across the table. (r45)
- **ZON-071** Leaving the battlefield untaps a card and resets its P/T changes, counters and face (back to front); face down survives only a move to exile. (r46)

## Hidden information

- **ZON-073** Library cards are hidden from everyone, hand cards are seen only by their holder, and face-up graveyard, exile, battlefield cards and Stack entries are public; face-down cards show backs everywhere. (r35)
