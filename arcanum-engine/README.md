# arcanum-engine

The rules engine: computes derived state (layers, P/T, keywords), applies rules where
nothing needs deciding, asks for decisions where something does, and returns
MTG-level changes. It owns the API its callers use and knows nothing about any host
app. Design: `docs/specs/arcanum-automatum.md` §4.1 and §7 (§7.0 is the API, D56–D61).

## Interface

```kotlin
// the core
Engine.view(state): View                         // characteristics after layers (CR 613), rules in force
Engine.options(state, player[, view], prefs[, leftOut]): List<Input> // what a player may do now: exact (every input listed is accepted); leftOut gets why each cast and activation tried isn't listed
Engine.perform(state, input[, view], prefs, trace?): Outcome // Outcome(changes, pending); never writes `state`; trace: see Tracing
Engine.newGame(seats, startingLife, skipFirstDraw, arrangeGraveyards): GameState // a game before it begins; Input.StartGame starts it (CR 103)
Engine.result(state): GameResult?                // Won(player) or Draw once the game is over (CR 104)
Preferences(noSkipWhenNoChoice)                  // the players' settings, given to every call that reads them (see Skip when I have no choice)

// a host's cast and activation screens
CastScreen.finishable(state): Boolean // whether the open cast or activation can still be finished; false only with proof (a bound says true)
CastScreen.finishableWith(state, answer): Boolean // finishable once answer is given to the open decision
CastScreen.payableWithGaps(state): Boolean // whether a bigger X may be possible where a smaller one isn't: a reduction may come to apply to the open cast as its choices are made, mana be spent on it only then, X say what may be chosen for it, or a rule prohibit spells of some mana values
CastScreen.announcedRefusal(state, value): AnnouncedRefusal? // why this X can't be announced where another may be: too few targets with it ("target permanent with mana value X"), nothing to pay with that has it, or the spell prohibited with it
CastScreen.announcedMayPay(state, value): Boolean // false: proof that this X and every larger one can't be paid, even at the most every reduction could take and with all mana a choice may let be spent on it, or as it asks more of something than there is ("Discard X cards")
CastScreen.selection(state, picked): Selection // the candidates that may be picked with these picked, those only their cost leaves out, and whether these are a finished selection, a total reached (CR 601.2c, 601.2f, 701.59a)
CastScreen.castCosts(state): CastCosts // the smallest cost among the ways through the open choices, whether there can be others, Autotap's sources for it, the way to it, and why it can't be cast
CastScreen.fillPayment(state, pinned, removed, exact): List<ManaUse> // the open payment around a player's picks: pinned sources stay (their colour free), exact uses stay as given, removed aren't used, Autotap's order fills in the rest
CastScreen.refusal(state, input[, view]): String?    // why perform refuses a land play, cast or activation at once, without performing it
CastScreen.prohibitions(state, input[, view]): List<String> // for a host's log when a cast is refused with "can't cast it": each rule prohibiting it (CR 101.2), its source card and the spells it names
CastScreen.leftOut(state, input[, view, prefs]): String? // why options leaves out a cast or activation: its refusal, what refuses it as it is begun (targets, NOTHING_TO_TARGET when there is none at all; cost objects), "Not enough mana" (MANA_UNPAYABLE; MANA_BARRED when only some mana, or none, may be spent on it), or no choices lead to its end (NO_WAY)

// combat declarations
CombatDeclarations.attackCosts(state, attacks[, view]): List<CombatCost> // the costs a declaration of attackers asks, each attacker's, X worked out (CR 508.1h)
CombatDeclarations.blockCosts(state, blocks[, view]): List<CombatCost>   // the costs a declaration of blockers asks, each blocker's, X worked out (CR 509.1d)

// a host's Inspect and the rules state it shows
Inspect.explain(state, id): Explanation?          // where one object's characteristics come from, effect by effect
Inspect.explain(state, ids): Map<ObjectId, Explanation> // the same for several objects, one run of the layers
Inspect.restrictions(state, view, id): List<AppliedRestriction> // what continuous effects tell it it can't or must do ("can't block"), from the view at hand
Inspect.events(state): List<LoggedChange>        // the tagged events the state keeps (D33), for a host's history and displays
// the rules state kept for objects, players and the game: typed statuses in the view (stored ones on the state too)
view[id].statuses: List<ObjectStatus>             // ClassLevel (1 for a Class without one stored, CR 717.2), VentureRoom, Goaded, Protector, …
                                                  // Playable (view only): the players who may use a card from outside a hand: a permission lets them cast or
                                                  // play it (how, CR 601.3), or its activated abilities and special actions they may use there (abilities, CR 113.6, 602.2)
view[id].links: List<ObjectLink>                  // the objects linked to it now, both ways, by LinkKind: Remembers/RememberedBy(key) (linked abilities'
                                                  // memory, CR 607.2a: exiled with, imprint, hideaway, craft, chosen), Holds/HeldBy (exiled or phased out
                                                  // until it leaves the battlefield, CR 610.3), Haunts/HauntedBy (CR 702.55b), PairedWith (CR 702.95b)
view.players[p].statuses: List<PlayerStatus>      // Speed, RingTempted, DungeonsCompleted, Designated(designation)
view.game.statuses: List<GameStatus>              // DayNight (CR 732); none while it is neither; view.game.rules: the rules in force
Inspect.lastKnown(state, id): ObjectSnapshot?     // what an object that no longer exists was as it last existed (CR 608.2h): a choice can still offer one (CR 701.44c, d)

// a host running games
Host.visible(state, player[, view]): Set<ObjectId> // the objects whose identity a player may know now (display)
Host.shouldPassFor(state, player[, view], prefs): Boolean // a host passes priority for this player now (I-D3, I-D18)
Host.passCheck(state, player[, view], prefs): PassCheck // shouldPassFor as set and with the player's own skip on, one search
Host.samePosition(a, b): Boolean               // the same game position but for the tagged events, the timestamp counter and library order
Host.decider(state, player): PlayerId          // who makes this player's decisions now (CR 724; see Controlling another player)
Host.revealed(before, changes, viewer[, beforeView, afterView]): Set<CardId> // cards the changes show the viewer at some moment, new to them
Host.unknownOrder(state, player): List<List<ObjectId>> // the library's parts whose order nobody knows (CR 401.2), without what the step waiting on an open decision has read
Host.reorderUnknown(state, player, parts): Change.Reorder? // a host's new random order of those parts, known places kept
Host.askEveryChoice(state, player, on): Change.AskedEveryChoice? // from now on this player is asked choices with one possible answer too (see Every choice asked)
Host.loopKey(state): LoopKey                   // the state without ids, timestamps, history: finding loops (CR 104.4b)
Host.loopKey(state, viewer): LoopKey           // the position as one player could tell it (their hidden cards and every counter left out); place(id) / objectAt(place) find an object in the same place of another state

// which cards the engine plays fully
CardSupport.SUPPORT_VERSION                           // raised when what the engine leaves to the players changes
CardSupport.manualParts(definition): List<String>     // the parts of a card the engine leaves to the players (empty: fully supported)

// tests and measurements
EngineProbes.layersWorkedOut: (() -> Unit)?            // tests and measurements: called each time the layers are worked out in full
EngineProbes.statesCopied: (() -> Unit)?               // tests and measurements: called each time a state is copied (deepCopy)
EngineProbes.optionsSearched: (() -> Unit)?            // tests and measurements: called each time options or a pass check searches

state.apply(change); state.revert(change)        // the only mutators (D56, D59)
state.forgetOlderTurns(); state.rememberOlderTurns(entries); state.rewindTimestampCounter(counter) // a host's housekeeping, not changes

// tests only: @ArcanumTestSetup (opt in per test file; checkArcanumTestSetup fails when main code opts in)
GameState.of(players, objects, …, turn, …): GameState // a test board with these fields
GameState.start(players, life, step): GameState       // a test board at turn 1, nothing in any zone
state.setup.objects[id] = obj; state.setup.turn = …   // the state's fields, writable, outside the rules
```

`options` lists what can be begun: `perform` accepts every input it lists, and an open decision lists an answer whenever one is found
(random results and named cards, `Decision.NamedCard`, are the host's, D25). Answers are listed to every player (P7), except answers
naming cards hidden from that player (P7); for choices of several
objects, targets or modes a working sample is listed, not every combination. A cast or activation is listed when it can
be begun, everything known at its start can be done (its first targets, the objects its costs use, a mode with what it
needs), a payment may exist for its mana cost as it stands then (X as 0; every mana ability, convoke and delve counted) and its next
decisions have answers that lead to its end. **It is left out only with proof**: every combination of targets, objects and modes, every X
and every set of mana abilities has been tried; a search stopped by a bound lists it ("seems castable"), so a listed cast can end in a
payment only a player's own picks can make, or none. A false approval costs a look, a false denial loses a game action. Inside a cast or
activation only answers after which it can still be finished are listed, so no decision it reaches is a
dead end; X is listed at the least values that work, up to what can be paid. Whether a payment exists is `Mana.verdict`
(found, none, or maybe when a bound stopped it or a source can't be read); `Mana.suggest` (Autotap, `Decision.ManaPayment.suggestion`) is a
convenience in its order (pool; no side effects; damage or life; sacrifices; a lethal source last) and may find nothing where a way exists.
Within those tiers it keeps options open: of the payments with no more of the later tiers, the one whose leftover sources can still make the
mana of the most of the payer's other spells and abilities (hand cards, cards playable from other zones, permanents' activated abilities, any
timing), ties and a candidate space past its bound keeping the plain order; `Decision.ManaPayment.keptOpen` says what it kept beside the plain
order (or that the bound was hit), for a host's logs.
A payment names every mana ability it uses (CR 605.3a), with what its activation asks in `ManaUse.Ability.answers` (the objects its cost uses, an
amount, a combination's colours) and in `ManaUse.Ability.triggered` the colours of the triggered mana abilities it sets off (CR 605.4a; null: colorless, where a type of mana is chosen, CR 106.1b; one not said is asked, at once, never on the Stack); the payment runs them in an order that works, whatever order they are listed in, an ability's own mana coming from
what the payment has by then. `Decision.ManaPayment.options` leaves a mana ability out only when its cost certainly can't be paid: too few
objects for a part, or cards in the graveyard short of a total (collect evidence, CR 701.59a), while no other mana ability the payer could use first
might bring more into that zone. `OptionsFuzzTest` checks the contract on
seeded random games of cube cards, failing on any open player decision without a listed answer (a payment apart); `NoFalseDenialFuzzTest` tries each card left out on generated boards without bounds: no way may exist. `revert` takes changes back last first; after a host drops older turns' events
(`GameState.forgetOlderTurns`) undo still reaches those turns, but "this turn" questions there see none of their events.

- `state/` — `GameState` (serializable; read-only outside the engine: internal constructor and setters, fields read as
  `List` and `Map`, changed only by `apply` and `revert`; inside, mutable collections copied once per `perform`): players in turn order with their zones,
  life, counters, mana pool (each `ManaUnit` with its source, snow, riders and `words`, the printed words of its riders from the ability that
  made it, CR 106.6, for hosts to show; `hasRiders`); every card/token object by `ObjectId` (`Card(card, zoneChanges)`
  or `StackItem(id)`, D21/D35) with owner, controller, zone, face, status, counters, damage,
  attachment, timestamp (D34), control start (CR 302.6), marks, linked-ability memory (`linked`, CR 607; an ability another object
  gave reads that object's memory first, so an Aura's "enchanted creature has protection from the chosen color" is the Aura's choice,
  CR 607.1a, 607.2d; abilities acquired by becoming a copy keep and read theirs under keys of their own, CR 607.5), how it was cast
  (`cast: CastFacts?`, D22) and its statuses; every object has its definition (full information); Stack items with targets, modes, X,
  names and snapshots, and for a copy of a spell or ability what it was copied from (`StackItem.copyOf`, CR 707.10; it is put on
  the Stack with `Meaning.Copied`, and `GameEvent.Copied.by` names the copier), and for targets chosen for each of several players the player each was chosen for (`StackItem.targetPlayers`,
  CR 601.2c, 608.2b); effect objects (an effect made by a triggered ability keeps its event's objects and players, `EffectObject.eventObjects(role)` and `eventPlayers`, CR 608.2h) and delayed triggers (D19, D26); turn, step, priority; the game's statuses; the open `Pending`.
  Statuses (`ObjectStatus`, `PlayerStatus`, `GameStatus`: sealed, serializable, one of each key per holder in key order, stored only
  when not at their default) hold the mechanics the engine codes by hand with their values (speed, the Ring, designations, day and
  night, a Class's level, a venture marker, goad, a battle's protector, merged components, soulbond pairs, …); each family changes
  by its own `Change` (`ObjectStatusChanged`, `PlayerStatusChanged`, `GameStatusChanged`), how an object was cast by
  `CastFactsChanged`, a player's loss by `Lost` (its `LossReason`). Internal to the engine: the history (the tagged event log,
  D33, which a host reads with `Inspect.events`; card-defined ledgers, D22) and the engine's bookkeeping (the timestamp counter,
  readable as `timestampCounter`; `inputCount`, the inputs performed so far (`Change.InputCounted`, the first change of every
  input's outcome, taken back with it); triggers waiting; library places; empty-library draws; mana spent on spells this turn;
  each object's per-turn use counts, `Change.UsesCounted`). `TokenIds`: v5 UUID ids of tokens, emblems and card copies, from
  the creation's timestamp, so every host derives the same ones.
  Each library's known places (bookkeeping, CR 401.2): cards put at a known place, looked at or
  revealed where they lie, and random-order groups; a shuffle forgets them. Kept by the engine as it records changes
  (`Change.LibraryPlaces`); with full information the engine records what a player looked at as `Change.Shown`
  (changes nothing; `Host.revealed` reads it).
- `change/` — `Change` (sealed, serializable): every change carries before- and after-values
  and its `Meaning`s (cast, died, sacrificed, …); events are logged for "this turn" questions.
  `Change.Reverted` takes a change back inside a batch (cancelling a cast). `Changes` builds
  changes from the state they apply to (a zone change makes new ids and timestamps). Changes made by a spell's or
  ability's instructions carry `CausedBy` (its source, the name it had, controller, Stack item) for history lines;
  damage carries its source as it was (`DamageDealt.sourceSeen`).
- `input/` — `Input`: `PlayLand`, `Cast(card, way)`, `Activate`, `PassPriority`,
  `DeclareAttackers`, `DeclareBlockers`, `Answer`, `Cancel(player)`, `StartGame(options)`, `Concede`,
  `SetupAnswer(player, answer)` (see Starting and ending a game), and the host's `MandatoryLoop` (see Loops) and
  `AgreedResult(result)`. Each names the acting player (answers excepted: anyone may answer, P7); only the player
  casting or activating may cancel.
- `decision/` — `Decision` (data only, with id and deciding player) and its `Answer`. A `DecisionId` names what is
  asked, of whom, and the input count before it, nothing else: state-based actions, triggers, timestamps and a host's
  reorder of a library don't change it, so the same question asked again after an undo (the changes reverted) has the
  same id on every host, and any input in between gives it another;
  `Continuation`, the open flow the host stores opaquely (D58). Decisions carry text for people (`Texts`): a "you
  may", a choice or a cost to pay reads as the sentence of the ability's printed text, modes and triggers to order
  as their printed lines (with the trigger's `AbilityOrigin`, and its `event` when one ability triggered on several), replacements to order as their ability's text; plain
  words where a definition has no text. A cost's choice of objects while casting or activating names the printed part
  it pays (`Decision.ChooseObjects.cost`, a `CostPartAt`: the part's index in the activated ability's own cost, or in the
  cost a spell's additional or alternative cost ability states), so a host can show its phrase (`Cost.spans`).
  A decision a "for each" step asks once per object (CR 608.2c: "For each creature, its controller sacrifices it unless
  they pay X life") names that repetition's objects in `Pending.about`, and `Pending.answered` (`AnsweredFor`) lists
  the per-object decisions its step answered before it, so a host shows every object's answer; `Pending.group` lists
  the objects of every repetition of that step in its order, so a host can show those still to come; `Pending.secret` marks
  a secret choice ("secretly choose"), whose answer a host shows only to its chooser. A repetition whose order is chosen as it
  goes (each copy cast in turn, CR 608.2f) has only its own objects in `Pending.group`. A choice's question is its
  `Step.Choose.text` when the definition gives one ("Choose an artifact you control." of "a permanent of each permanent
  type"), else its ability's sentence saying "choose", else its "may" sentence; `Decision.ChooseObjects.they` are the players
  its "they" means when not the chooser (`Step.Choose.they`), and `named` puts a host's names for them in brackets after it
  ("… the nonland permanents they (Bob) control."). Several different colours are one `Decision.ChooseColors` of `min` to `max`
  answered at once with `Answer.Colors` ("two mana of different colors", "choose two colors", "the color or colors of your choice",
  CR 105.1, 106.1a), asked only when there is a choice. A choice of a type of mana ("any type that land produced", "any type that a land you
  control could produce") is a `Decision.ChooseColor` that also offers colorless when that is one of the types (`colorless`, answered with
  `Answer.Colorless`, CR 106.1b); a choice of a colour never does (CR 105.4). Which target "change a target of target spell or ability to this creature"
  changes is a `Decision.Targets` of slot `Decision.Targets.CHANGED_TARGET` (CR 115.7b), its `source` the spell or ability whose
  target changes, so a host can name what it changes to: the source of the ability resolving.
- `view/` — `View`/`ObjectView`/`Characteristics` (`View.abilityMechanics`: the rules applied to abilities on the Stack, `View.cantBeCountered`; `ObjectView.base`: the values after layer 1 only, to compare
  with), `AbilityOrigin` (an ability's path, D42/D44); `Explanation` (`Inspect.explain`, a host's Inspect): the values
  after layer 1, then each continuous effect that changed the object in the order applied, with its layer, timestamp,
  values before and after and its `EffectSource` (a static ability, an effect object, counters), and the same steps
  by effect (`Explanation.effects`, `AppliedEffect`: one entry per effect with its steps in every layer, the object that
  made it and its duration, so a host can list "+3/+3 and trample until end of turn" and name the source on request),
  and the copy effects that made the layer-1 values (`Explanation.copies`, `AppliedCopy`: source, the object that made it,
  duration, the object copied and the copied values' name, CR 613.2a, 707.2; none face down), for "Copy of Ember Cub";
  `Characteristics.identity`: the host's identity of the printed face the copiable values came from (`FaceDefinition.identity`),
  carried by every copy (spell copies, token copies, copy effects, card copies, CR 707.2, 707.10) and by last known
  information, none face down (CR 708.2a): what a host draws an object or a copy as, without guessing by name;
  `Inspect.explain(state, ids)` explains several objects from one run of the layers;
  `AppliedRestriction` (`Inspect.restrictions`): a rule a continuous effect puts on an object beyond its characteristics
  (CR 113.12), with plain words, the object that made it and its duration, read from `ObjectView.mechanics`; the object's
  own printed text and what a keyword means aren't listed (the host lists the keyword); the players its card's player words
  resolve to are `players`, and `named` puts a host's names for them in brackets after those words ("other than you (Alice)");
  the layer system (`Layers`, `Copiable`; `ObjectView.copiable` is an object's whole copiable values, `CopiableValues`, CR 707.2:
  layout and all faces, what a Room's doors and a prepare spell work by on a copy too, CR 709.5b, 723.2b, and what a token copy holds
  in its definition, CR 707.8a; designations and status stay on the object, and what can transform or meld goes by its own
  definition, CR 712.7; `CopiableValues.gained` holds abilities in no face: what a split card gains in copying, CR 707.9a, and a merged permanent's other components', CR 702.140e;
  `CopiableValues.faceParts` is a layout per face: a token copy of a double-faced permanent that copies a Room, a prepare creature or
  another multi-part object has that layout and those parts on each face and transforms between them, CR 707.8a, 712.6, kept on the
  token as `ObjectStatus.FaceParts`; `CopiableValues.faceUp` is the face up alone, what its rules read), where abilities function (`Functioning`, CR 113.6),
  subtype lists (CR 205.3); `KeywordMeanings`: a keyword's abilities, its expansion or, for a keyword not automated
  yet (none today), abilities with a `Manual` step at its natural moment (cast, enters, attacks, dies, …), which
  `CardSupport.manualParts` names, so no keyword is silently taken as supported (D61).
  `ViewCache`: inside `perform` and `options` the engine's own working copy keeps its view until a change that can
  make it differ (a host's state never caches; `Engine.view` works it out afresh). A host that keeps a state's view
  itself passes it in instead: `perform`'s `view` (the given state's), the `options`, `passCheck`, `shouldPassFor`,
  `visible` and `revealed` overloads (a search then starts from it; `passCheck`'s search and its check of hidden cards
  share one view either way); and
  `Outcome.view` hands back the working copy's view of the state after the changes when it was kept to the end (not
  serialised, not part of equality), so a host applying the changes needn't work it out again. `Outcome.notes` (likewise
  not serialised) says in plain words what the call decided by itself that a player might have been asked, for a host's log.
  `view/KeptViewsTest` checks each of these against `Engine.view` worked out afresh. `CastScreen.refusal` gives the
  reason `perform` refuses a land play, cast or activation before doing anything (the same text from the same checks,
  `Casting.refusal`) without copying the state, so a host greys out what it can't offer without trying each one
  (`casting/RefusalTest` compares it with `perform`'s refusals). Within a layer, dependencies are
  tried only for pairs where one can exist (CR 613.8a) and resolutions are kept until the board changes in what they read.
- `query/` — `Evaluator`: what objects, players, filters, values and conditions of a definition
  mean in a game; `History` answers "this turn" questions from the log.
- `setup/` — starting and ending a game: `Seat` (player, deck, sideboard), `StartOptions`, the setup stages
  (`Continuation.Setup`), `GameResult` and `GameState.result`, conceding and players leaving (CR 800.4).
- `casting/`, `resolution/`, `trigger/`, `sba/`, `combat/`, `turn/`, `mana/` — one object each
  that `Perform` (the `perform` flow: input, then state-based actions and triggers until
  nothing happens, then priority, CR 117.5) calls.

## Starting and ending a game

`Engine.newGame(seats)` makes the state before the game: each seat's deck is its library in the order given, its
sideboard is outside the game (CR 103.2a), life is the starting life (CR 103.4), and the starting player skips their
first draw in a two-player game (CR 103.8). With `arrangeGraveyards` the owners of two or more cards put into one graveyard at the
same time arrange them (CR 404.3), in turn order, whatever put them there: a `Decision.ChooseObjects` of all of them, `orders` true, its
text `ORDER_INTO_GRAVEYARD`, the first chosen on top. Tokens and copies aren't cards and aren't asked about; the order offered is the one
made without asking; cards from a hidden zone are shown by the question to their owner only. Where several players choose what they discard, each
arranges the cards right after choosing them, so a host can ask both on one screen. Off (the default) nobody is asked. Cards a search
just found that go on top of the searcher's library (CR 401.4) are ordered with the text `ORDER_FOUND_ONTO_LIBRARY` instead. `Input.StartGame(StartOptions(…))` then runs CR 103 as stages, each
committed once done (D58) and redone with its answers when it waits (D29): the starting player (given, chosen by a given
chooser, or chosen by a player a host-answered die roll picks, CR 103.1); companion reveals in turn order when the deck
meets the condition (CR 103.2b; one counting from the format's minimum deck size needs `StartOptions.minimumDeckSize`,
else it is left to the player); a player whose companion the host asked for beforehand (`StartOptions.companions`, none
included) isn't asked, and `Companions.met` tells a host whether a deck may have one before any game; the host's shuffles (D25); opening hands; mulligans (CR 103.5: declarations in turn
order, mulligans at once, then each puts as many cards on the bottom as mulligans taken, the first free in multiplayer,
103.5c, or as `StartOptions.freeFirstMulligan` says; actions "any time you could mulligan", 103.5b, and starting hand sizes, 103.5a: see Status); opening-hand actions
(CR 103.6a); turn 1 from its upkeep with priority.

With `StartOptions.simultaneousMulligans` (a host variant for players who don't sit together) each player's mulligans
are their own: every declaration is taken as soon as it is made, in the order made, not in rounds (a mulligan at once,
then that player's bottom choice, then their next declaration). The open decision is the next in turn order of a player
who hasn't kept, and any other player who hasn't kept gives theirs ahead with `Input.SetupAnswer(player, answer)` (listed
by `options`); the open decision is then asked again with a new id. Each player draws only from their own library, so
the hands come out as an order of declarations by the rules would give them.
A companion to be asked about (CR 103.2b) is then the first question of that player's own opening
(`Mulligans.companions`), with every hand drawn, so nobody else waits for it.

`Input.AgreedResult(result)` ends the game as the players agreed, at once, also while a decision is open (an announced
cast is cancelled): a draw (CR 104.4i), or a win, every other remaining player conceding (CR 104.3a); the host vouches
for the agreement, as for a mandatory loop, and `options` never lists it.

`Input.Concede(player)` is accepted at any time (CR 104.3a). `GameState.result` is `Won` when one player is left
(CR 104.2a) and `Draw` when the last players lose at once (CR 104.4a); then `options` are empty and `perform` refuses
input. In a game that goes on, a player who lost or conceded leaves it (CR 800.4a): their objects leave the game, what
they control is exiled, their abilities on the Stack and waiting triggers go, their face-down permanents and spells are
revealed (CR 708.9),
priority they held passes on, their turn goes on without them (CR 800.4j), and their decisions are made by others or not at
all (CR 800.4f–h, see Status).

Why each player lost is kept with them: `PlayerState.loss` (a sealed `LossReason`, null while they haven't lost; `lost` reads it),
set and taken back with the `Change.Lost` that carries it as its after-value: `ZeroLife` (CR 704.5a), `EmptyLibrary` (704.5b), `Poison`
(704.5c), `Effect(card)` (an effect said they lose, or that another player wins, naming its source, CR 104.3e, 104.2b),
`Conceded` (CR 104.3a), `Agreed` (`Input.AgreedResult`) and `Loop` (a mandatory loop's draw, CR 104.4b). A player who
loses to several state-based actions at once gets the first listed in CR 704.5; in a draw by everyone losing at once
(CR 104.4a) each keeps their own.

## Loops

- **Safety cap:** one `perform` call makes at most `Loops.MAX_ROUNDS` rounds of state-based actions and triggers (200)
  and `Loops.MAX_CHANGES` changes (20,000, checked between rounds); then it stops with the loop choice ("Possible
  loop: …", `Continuation.Loop(LoopStop.Cap)`) instead of hanging on a chain of mandatory triggers that never gives
  priority. No cube, Bloomburrow or Duskmourn scenario needs more than a handful of rounds.
- **The loop choice** is a `Decision.ChooseOption` with options `LoopStop.CONTINUE` and `LoopStop.DRAW` and a `text`
  saying why: Continue goes on (at the cap, with the next round in a new call); Draw logs `GameEvent.MandatoryLoop`
  and every remaining player leaves the game together (`GameResult.Draw`, CR 104.4b).
- **Mandatory loops (CR 104.4b, 733.4):** the engine can't see what happens between calls, so the host finds them. A
  host passing for players (`shouldPassFor`) keeps `Host.loopKey` of each state it passes in with something on the
  Stack (the state as JSON without its log, ledgers, "this turn" counts of uses, the input count and timestamps, cards by name, ids
  replaced by their place in the zones; hashed); meeting a key again with only such passes since, it performs
  `Input.MandatoryLoop`. The engine waits on the loop choice saying the game is in a loop that makes it a draw
  (`LoopStop.Mandatory(key)`). A loop through an optional action (a pass with something else to do, a decision
  answered) isn't one.

## Hidden information

The state always has full information, as a host knows the game (D60's per-viewer states were removed in the API
rework, 2026-11-12). Hidden information is display: what a host shows each player.

- **What each player may see:** `Host.visible(state, player)`: public cards, their own hand and cards outside the
  game, face-down cards they control, cards an ability lets them look at any time (CR 401.5; a library's new top card only
  once the spell or ability whose casting or activation changed it has been cast or activated). A face-down permanent
  is a nameless 2/2 creature for everyone (CR 708.2a). `options` offers another player no answer naming cards hidden
  from them (P7). A pending decision over cards hidden from others (a search's matches) is shown only to its player.
- **What a player looked at:** an effect that looks at hidden cards (a search, scry, surveil, look, reveal, the cards of
  a choice among hidden cards) records a `Change.Shown(to, ids)` (`to` null: everyone) for exactly those cards; a
  reveal-until turns over one card at a time. `Host.revealed(before, changes, viewer)` tells a host which cards some
  changes showed a player that they couldn't see before. A choice "from among" a group of cards lists the group's cards
  it can't choose in `Decision.ChooseObjects.others` (and is marked `among`), so a host can show the whole group with the choice.
  A choice of cards is made without asking only when exactly one combination is legal (CR 609.3: all the options when they are
  no more than the minimum, or none when nothing can be chosen); "up to", a "you may" or more options than are chosen always ask.
  A group choice made without asking records `Change.Happened(GameEvent.ChosenWithoutAsking(player, chosen, options, others, text))`,
  no event (nothing triggers on it, and it counts as nothing done), so a host can show the choice its chooser wasn't asked.
  A search of another player's library or hand is such a group choice, with every card searched, also when none can be found (CR 701.23a);
  a player's search of their own library isn't.
- **The pile choice** (two separated piles, an `Effect.SeparatePiles`) is a `Decision.ChooseOption` with options "first" and
  "second" and `piles` naming both piles' cards, `secondFaceDown` when the second is face down: a host shows the face-up piles'
  cards and only the count of a face-down one, whose cards only the separator has seen.
- **More piles than two** (each player separates their permanents into three, CR 700.3) are made a pile a question, a
  `Decision.ChooseObjects` for each but the last, which is the rest; `Pending.separating` has meanwhile the piles the players before
  made and those made so far, which everyone may see. A pile picked at random is recorded as
  `Change.Happened(GameEvent.PilePicked(separated, picked, names))`, no event (nothing triggers on it), so a host can show the pick.
- **A way to pay that is the only one** ("you may remove a loyalty counter from a planeswalker you control rather than pay ~'s crew cost",
  too weak to crew it) is taken without asking, but for one that removes a loyalty counter (`casting/Answers.askedAnyway`): the player is asked
  with every way as an option, `Decision.ChooseOption.unpayable` naming those that can't be paid now, which are refused. A host may answer it
  itself for a player who doesn't want to be asked, and an activation is cancelled rather than answered to pay nothing.
- **An activation cost that may be free** ("You may pay {0} rather than pay the equip cost", CR 118.9b): `Engine.options` lists an `Input.Activate` for each cost,
  `paying` naming it, so nothing is asked; `CastScreen.activations` lists them all, payable or not, for a host to grey one. An `Activate` that names
  no cost asks which one is paid, as other alternative activation costs do.
- **A card by name:** "create a copy of the card with the chosen name" asks the host for that card
  (`Decision.NamedCard`, answered `Answer.NamedCard(definition)`, like a random result): the engine has no cards of its own.
- Foretelling (CR 702.143) is a special action the rules give a card in a hand (`AbilityOrigin.Rule("foretell")`), taken
  without revealing the card; the foretold card is face down in exile, `ObjectMark.Foretold`, known to its owner only
  (`Knowledge.mayKnow`).

## Controlling another player (CR 724)

`Effect.ControlNextTurn` records `PlayerControl(player, controller, combatOnly)` in `TurnState.controlNext`; as that player's
next turn actually begins it becomes `TurnState.controlled` (724.1; the last one created wins, 724.1a; a skipped turn isn't
taken, so it waits, 724.1b), until the next turn begins; "during their next combat phase" (724.2) applies only in the next combat phase
they have, one still to come this turn or an additional one (500.8) included, and ends with it. The controlled player stays the active player
and every decision, option and input stays theirs (`Decision.player`, `Input.player`), so only their resources pay (724.3,
724.5a). The engine's part for a host:

- `Host.decider(state, player)`: who makes `player`'s decisions now: the controller, else `player` (a controller goes on
  making their own, 724.8; a player controlling themselves decides as usual, 724.9; nobody controls a player who left).
- `Host.visible(state, controller)` adds what the controlled player may see of objects in the game (their hand, face-down
  permanents they control, cards they may look at), not their cards outside the game (724.4); `Host.revealed` counts what they look at. `Knowledge.privateTo` (the
  "skip when I have no choice" rule) still counts only a player's own sight.
- `Host.shouldPassFor` follows the decider's "Skip when I have no choice" setting.

What a host does (ATW does, its catalog's TRN-172 to TRN-176): route each decision of the controlled player and their priority,
casts, activations, attacks and blocks to the decider (`options(state, player)` are offered to the decider, inputs performed as
`player`); show the decider the controlled player's hidden cards (`visible`); never let the controller concede
for them (724.6: `Input.Concede` only from the player themself) or make choices no rule or object calls for (724.5b); and show
both players who is controlling whom while `GameState.control` (the control in force now, a combat's only in that combat) is there.

## Skip when I have no choice (I-D18)

Each player has a setting the host passes with every call that reads it, `Preferences.noSkipWhenNoChoice` (on by default:
nobody listed) to `Engine.options`, `Engine.perform`, `Host.shouldPassFor` and `Host.passCheck`; every host that performs for the
same players must give the same preferences. The engine never passes priority by itself: a host asks
`Host.shouldPassFor(state, player, prefs)` after each outcome and performs `PassPriority` while it says so. It is true when the
player holds priority, nothing is pending and `options` offers nothing but passing (mana abilities aside); on, that is
enough; off, only when the player has no card only they may see (`Knowledge.privateTo`: hand, face-down permanents and
spells, cards only they may look at; not cards outside the game), so an instant they can't afford is theirs to pass
with, and an empty hand isn't.

Inside a flow, a question with nothing to choose ("you may discard a land card" with no land card in hand, "choose a
creature card in your hand" with none, a choice the rules force, CR 609.3) is skipped on; off, when the skip depends on
the player's hidden cards, they are asked it: the choice with only its forced answer (`ChooseObjects` offering exactly
the forced cards, none or all, as min and max), or a cost they can't pay as `Decision.May(payable = false)`, only "no"
accepted. A skip depends on hidden cards when a card of the choice's pool in a hidden zone (hand, outside the game, a
library card only they may look at; a face-down permanent is a public 2/2, CR 708.2a) could be offered or not depending
on what card it is (`Evaluator.identityDecides`: types, colours, names, abilities, P/T and mana value could go either
way; zone, owner, controller, status and counters are read). Skips that depend on nothing hidden ("discard a card" with one card in hand, "sacrifice a creature"
with one creature, a search of a library nobody sees) stay automatic either way (P5). Covered: choices of objects during
resolution (`Step.Choose`), of the cards an effect lets a player cast (`Effect.Cast`), discards with a filter, costs paid on resolution and their choices, the companion reveal at
the start; not casting and activating, which the player does themselves.

### Every choice asked

A choice with a single possible answer that depends on nothing hidden is the engine's to make (P5). `Host.askEveryChoice(state, player, on)` gives the
change after which it is asked of that player all the same, for a host that needs each choice as such: when a player's play is recorded to be made again on
another board, the same choice may have more answers there. It is kept in the state (`GameState.askedEveryChoice`), so every copy of the game asks alike, and
follows the decider while a player is controlled. Null while a decision is open: its step is redone with the answers so far and has to ask the same.

Asked then: objects, targets, a player, a colour, a number, a type or an option of which only one can be chosen, all of a group where as many must be, the only
payable half of "A or B", the only face or cost a spell an effect casts can be cast with where its card has several, each counter a text says to remove "a" or "N"
of, and "you may pay" a cost that can't be paid (`payable = false`). A target "of an
opponent's choice" is that opponent's choice, so it is their setting that counts. Still not asked: anything with nothing to choose, who makes a choice when only
one player could, the order of one thing, which half of a cost no other is left for ("remove all counters"), damage that can be divided one way only, an X that
can only be 0, a card's only face, mana "of the chosen color", and whatever a mana ability needs while it pays for something.

Every answer, a player's or the host's, is checked against its decision before anything happens (`AnswerCheck`: kind,
allowed values, counts, uniqueness, zones): a wrong one is refused with
`IllegalArgumentException`. A card name is checked only as far as the engine can know cards it hasn't met: a basic land
card's name is refused where the choice excludes it ("other than a basic land card name", "a nonland card name",
CR 201.4a); other names a choice excludes are for the host's card catalog to keep out.

## Tracing

`Engine.perform(state, input, trace)` reports each call to an `EngineTrace` sink for a host's logs and bug reports: one
`TraceEntry` after the call, `Performed` (the input, number of changes, rounds of state-based actions and triggers, the
pending decision's shape `PendingShape`, a loop stop, whether the game ended, microseconds) or `Refused` (the input, the
exception's message and class; the exception is still thrown). Entries are serializable, so a host can keep them with a
report and replay their inputs on a saved state. The default `EngineTrace.None` reads no clock and makes no entry.

## Status

- Done: the API types, game state, reversible changes (apply/revert tested for every kind),
  the derived view: layers 1 (copy effects with exceptions, face down, split cards), 2, 4
  (incl. CR 305.6/305.7 land types and 205.3d), 5, 6 (granted and lost abilities, keyword
  counters, keyword expansions with label rules), 7a–7d with counters; CDAs first,
  timestamps and dependencies (CR 613.6–613.8); static abilities where they function,
  their conditions; effect objects; rules that are not characteristics per object, player
  and game.
- Done, the game flow: `options` (exact, see above); priority
  (CR 117) and steps with their turn-based actions (untap with phasing and stun; attached Auras and Equipment phase out and in
  with their permanent, `ObjectStatus.PhasedOutIndirectly`, CR 702.26g; the draw and
  the first-turn skip flag `GameState.skipFirstDraw`, cleanup discard (through the event pipeline, so madness
  applies) and damage removal, another cleanup step after priority in one (CR 514.3a),
  durations ending, mana emptying), N players and extra turns; playing lands (extra land plays,
  permissions, modal double-faced lands); casting (CR 601.2) and activating (CR 602, 606) as a
  continuation: modes, optional costs, X, targets with hexproof/shroud/protection, division,
  "A or B" costs, objects for costs, mana payment with a suggested tapping (§7.8; convoke and delve when mana alone doesn't pay), cancel; the
  events of paying (sacrifice, discard, exile, return, mill, counters put, delve's exile; what one
  instruction of a cost sacrifices or exiles together is one event, CR 608.2f) go through
  the event pipeline, so replacements apply (unearth, madness, counter replacements), and a
  replacement decision while paying waits (`Choices.paying`, D29);
  objects a cost takes that a mana ability of the same payment may bring first (an artifact sacrificed for mana, then exiled from the graveyard; a card
  drawn, then discarded) are chosen after the mana (601.2g before 601.2h, `casting/AfterMana.kt`): what the mana abilities did stays done while that is
  asked (`Paying.kept`, `Continuation.Resolving.kept` for a spell cast within a resolution), and the answer redoes the payment on the game as it was
  before and passes on only what is new; whether a payment leaves enough is found by trying payments, so a spell with too few objects before the mana
  is castable when one brings the rest, and Autotap suggests such a one;
  alternative costs and permissions (evoke, flashback, escape, overload, retrace, morph, "rather
  than pay"), bestow (an Aura spell and permanent while bestowed, a creature once it stops being, CR 702.103b, e, f),
  splice (CR 702.47: cards in hand offered as the spell is cast, by an effect or overloaded too, their text followed after its own as parts
  of their own, `Instructions.spliced`, in an order the player chooses, their costs added; a modal text's modes chosen for it, and its other abilities the spell's too (`Instructions.splicedAbilities`); onto
  an overloaded spell its "target" becomes "each" too, `Keyword.Splice.overloaded`, CR 613.8a), collect evidence as a cost (CR 701.59a), convoke, delve, cost changes (CR 118.7; "the next … spell" effects apply to and are used up by the spells they wait for,
  CR 611.2f; all coloured mana reduced comes off together, from as many of the cost's symbols as can be, CR 601.2f, 118.13a), Phyrexian, hybrid, snow,
  restricted mana; an ability activated for an alternative cost when its own can't be paid (CR 118.9, 602.2b);
  mana abilities without the Stack (their other effects at once, what they ask stopping the activation, which is redone with
  the answers, D29; "in any combination of colors" asks a colour per mana, "of different colors" all of its colours at once), triggered mana abilities at
  once (CR 605.4a); special actions (CR 116: `casting/SpecialActions` lists what the rules give an object: unlocking a door, turning a manifested or cloaked card or a face-down card's own way up, foretelling; those of keywords are its abilities; any of them pays its cost and runs its steps through the step runner without the Stack, and every way of turning face up is one `Effect.TurnFaceUp`, which ends what `MarkClear.TurnedFaceUp` says); combat:
  declarations with their restrictions and as many requirements as they allow (CR 508.1d, 509.1c; goaded creatures
  attack, a player other than the goader if able, until the goader's next turn, CR 701.15; each "must be blocked (by an Eldrazi) if
  able" is a requirement of its own, and the blockers offered show every way to obey them, `CombatRules.blockDeclarations`),
  the last blockers declaration making attackers blocked or unblocked in the same change (CR 509.1h),
  removal from combat checked after every event (CR 506.4; an attacked planeswalker or battle that leaves or stops being
  one leaves its attackers attacking nothing, CR 506.4c), first/double strike steps, trample,
  deathtouch, lifelink, infect, wither, toxic, dividing damage as its controller chooses whenever
  more than one division is legal (CR 510.1c–d, 702.19b; `Decision.Divide.suggested` gives one). A spell becomes cast with the
  `StackItemAdded` carrying `Meaning.Cast`; mode targets with a repeated slot name are kept
  under `name@position` (`targetKey`).
- Done, what happens (`action/`, `resolution/`, `trigger/`, `sba/`): the event pipeline
  (`Actions`; every game action of effects, state-based and turn-based actions): zone changes
  with new ids, last known information and "as enters" steps, counters a permanent or token enters
  with put on it through counter replacements (CR 122.6, one entry per kind), damage with
  protection, prevention effects and shields (amounts left, "can't be prevented"), infect, wither,
  deathtouch, lifelink, toxic and excess, all that one instruction deals being one event, a recipient of two of its amounts dealt their
  sum (CR 608.2f, 614.5); life (paying life is losing it, through life-loss replacements, CR 119.4), counters, tapping, tokens (D35 ids), draws,
  mills, discards (cards put into one library position together in their owner's order, CR
  401.4), host-ordered shuffles (D25; the random decision names the whole library as it is shuffled, `RandomKind.Objects.library`); mana costs paid while resolving
  ("unless … pays", ward) with a payment decision, not asked when they can't be paid (CR
  118.3). Replacement effects
  (CR 614, 616): own replacements first, control, copy, transformed, then the affected player's
  order when it matters, prevention effects among them (CR 616.1: not asked when one prevents all
  and the others only change the amount, or when only prevention is left: shields last; identical effects, two copies of
  one card under one controller, are one option and never asked among themselves, `Outcome.notes` saying so); each once per event, a one-use prevention used up by all of it (CR 615.8); "instead" (one that goes on with the moving object, "exile it instead and create …", changes where it goes in that same event, CR 614.6), modifications, optional ones, linked
  "when applied" triggers (not when a later replacement put the card elsewhere: a madness card on top of the library isn't cast, CR 603.11), one-use shields and
  regeneration (D26); a shield several sources deal damage to at once prevents what the effects before it leave of all their damage,
  its player asked, a source at a time, only when it matters which (CR 615.7, 616.1f), a shield counter all of it (CR 122.1c); damage a
  redirection moved keeps the replacements already applied (CR 614.5) and stays combat damage if it was (CR 614.9), and
  damage that can't be prevented uses up no prevention effect nor triggers "when damage is prevented this way" (CR 615.12, 615.13);
  an entering object, a token too, is judged by replacements as it will exist (controller, face down, a copy, back face, what the
  instruction makes it, its own static abilities, counters and choices so far, CR 614.12, 611.2e), a
  move that can't happen takes only self-replacements (CR 614.17c), and a move's objects are left out of choices and of cards taken
  from a library while its replacements apply (CR 614.13a, b); a token enters under another's control or as a copy first (CR
  616.1b, c), by its own "enter as a copy of" too when it has one there (a token copy of a clone card; an exception for a mark, as
  "if this creature was embalmed", only with that mark, CR 614.12, 702.128b), then as its other replacements have it, in its
  controller's order where that matters (CR 616.1e). Resolution (CR 608): target
  re-check and fizzling (the card leaving through `Events.run`, so a replacement's order waits), partial
  legality, every `Step` and every `Effect` (keyword actions
  without a table entry are done directly or by hand), effect objects with locked sets (CR
  611.2c), delayed and reflexive triggers (snapshots of objects that already left, CR 608.2h), "until"
  returns as a one-shot effect right after the event without the Stack (CR 610.3), copies of spells (a spell of its own:
  "this spell" is the copy, with its own facts — X, modes, costs paid copied; not cast, no mana spent; moved, it ceases
  to exist, CR 707.10, 707.10a; a copy of a permanent spell becomes a token as it resolves, not "created", with the
  copy's facts, CR 707.10f, 608.3f, 111.13), redirection only to a permanent still a creature, planeswalker or battle (CR
  614.9), casting from an
  effect (CR 608.2g) with the casting flow's own plan (face, modes, optional costs, X, targets, cost objects, mana;
  without paying its mana cost with the X of that cost 0, CR 107.3b, one only in an additional cost chosen all the same, CR 107.3a; for another cost such
  as madness; or for its own or an alternative cost the
  card has or another object gives it, within its limit each turn, the player choosing which (CR 601.2b, 118.9; none
  when the effect's terms are one, CR 118.9a, none face down, no warp or sneak cost, CR 702.185a, 702.190a, none of another face; bestowed it is judged as
  the Aura spell, CR 702.103d); offered are only the faces and costs it can be cast with, a single one taken, and with none it isn't cast and nothing is
  asked; nor is it cast with an X that makes it a spell its player can't cast, CR 601.2e; an X is asked for between the least and the most the card allows and that can be paid, CR 107.3a,
  601.2h; the keyword whose cost it is cast for known from the start, CR 601.2b; "a spell from among them" chosen among the cards that can be
  cast, each judged as the spell it would be, CR 601.3e; of several, cast one after the other, one that came there meanwhile may be the next, CR 608.2g;
  told to play one, as a land or a spell, whichever its player chooses of what it can be now, CR 712.9, 716.3), the card going to the graveyard/exile/battlefield (an
  Adventure to exile, castable from there as the creature, CR 716.4); mana paid on resolution as a
  `ManaPayment` decision, asked only when a payment is found (CR 118.3); an X nothing defines chosen by the payer as they pay, up
  to the most they may pay, and read as X by the rest (CR 107.3f); "its mana cost" the source's (X as 0 unless it is a spell, CR
  107.3h; none is unpayable, CR 118.6). Permanents enter with their printed
  loyalty or defense (CR 306.5b, 310.4b); Sagas get lore counters as they enter and after the
  draw step (CR 715.3); levelers' level abilities count level counters (CR 711). A step that needs a decision is
  taken back and redone with the answers so far (D29); earlier steps stay done (D31).
  A card drawn while a spell is being cast or an ability activated is face down in the hand, in nobody's `Host.visible`, until that is done; then it is
  turned up (`Change.Status`) and what reveals it as it is drawn (miracle) asks or happens, the spell cast whatever is answered (`PlannedEvent.RevealDrawn`,
  CR 121.8). `Input.Cancel` isn't offered, and is refused, once the payment has shown a card from a library (CR 734.1).
  Triggers: detection as each event is recorded, looking back for CR 603.10a events (objects new with such an event
  see only its parts that don't look back, and "from anywhere" abilities the others' moves, CR 603.6c; permanents there before
  and after see both, each part on its own board), batches,
  "nth this turn" (counting batches for "one or more"), per-turn limits (counting waiting triggers),
  intervening and trigger-only conditions (an object that left is in no zone, CR 400.7), state triggers (also a
  state true only for a moment while something resolves, CR 603.8),
  chapters, "triggers an additional time"; keyword events: cycling (the card discarded for a cycling cost, also a
  discard, triggering from where it went, CR 702.29c–d), becoming crewed (a crew ability resolving, CR 702.122e),
  becoming saddled (saddle marks it until the cleanup step, CR 702.171), expending (the mana spent on spells this turn
  reaching N, CR 700.14), and every keyword action done and mark gained: `Effects.keywordAction` records `GameEvent.KeywordActionDone` for every
  verb once the rules say it counts as done (explore, CR 701.44b, c, several at once in the order the first player in APNAP order chooses, 701.44d; connive the same way, 701.50c; discover, 701.57b; proliferate with nothing to choose, 701.34a; scry and surveil
  with no library, 701.22d, 701.25d; collecting evidence or foraging as a cost; foretelling, 702.143c), and a mark gained is seen in
  `Change.Status` or a move (`EventPattern.GotMark`). Waiting triggers in `GameState.triggered`, put on
  the Stack in APNAP order with their order (not asked when it can't matter, `Interchangeable`), modes ("not chosen (this turn)")
  and targets, once state-based actions find nothing more (CR 704.3); those that trigger on another ability triggering in a second part (CR 603.3b).
  State-based actions (CR 704.5a–q,
  v, Sagas 715.4) as one event, the legend rule as a decision. `History`: "this turn" counts.
  Events outside resolution (land plays, the draw step's draw, combat damage) go through
  `Events.run` and wait with `Continuation.Event`.
- Skipped turns and steps (`Steps`, CR 614.10): where an effect that skips each of them and one that skips only the next would both skip the same
  one, its player is asked which does (`Decision.ChooseReplacement`, `TurnAction.Skip`, CR 616.1), and the other waits (614.10a).
- Done, the game around it (`setup/`): starting a game (CR 103) with companions, London mulligans and opening-hand
  actions ("you may begin the game with it on the battlefield", CR 103.6a), conceding,
  the end of the game (CR 104) and players leaving a multiplayer game (CR 800.4a, j, k).
- Done, Duskmourn (`room/`, scenarios in `commonTest/…/sets/dsk/`): Rooms (CR 709.5: casting a door unlocks it,
  locked halves lose their text, unlocking as a special action, unlock and full-unlock triggers), manifest dread and
  turning a manifested card face up, impending, survival, delirium, eerie, behold as a cost, "must be blocked if
  able", "can't attack or block alone", untapping in other players' untap steps, no loss at 0 life, a set maximum
  hand size, hexproof and ward set aside, targets with one controller, choices "with different" qualities; an
  alternative cost another object gives the spells its controller casts from a zone, once each turn (the spell is
  tested as cast from where its card was, CR 601.2a); "Do this only once each turn" (CR 603.2h); "It's an
  enchantment" applying as the permanent returns (CR 611.2e); prevention effects with an additional effect, also for
  damage that can't be prevented and in the affected player's order (CR 615.5, 615.12, 616.1); "repeat this
  process"; copies of cards created in their zone and cast, ceasing to exist elsewhere than the Stack and the
  battlefield (CR 707.12, 704.5e).
- Done, Bloomburrow (scenarios in `commonTest/…/sets/blb/`): offspring, gift (the promised player, gift targets only
  when promised, "whenever you give a gift"), forage as an effect and as a cost, Class levels, pawprint modes, valiant
  and expend, counters put by your effects, leaving the battlefield without dying, a spell's static ability reading its
  own targets for its cost (CR 601.2f); losing all abilities and base power and toughness until your next turn, a land
  type for as long as a counter stays, the first instant or sorcery each turn costing less, a repeating delayed trigger
  that blinks a creature, entering as a copy within the mana spent, one card of each card type (an object standing for
  one of its types), a punisher repeated per counter, exiled cards played until your next end step; "this turn"
  conditions of static abilities read spells that have resolved as they last existed (CR 608.2h); finality counters (CR 122.1h), emblems' static abilities (CR 114.4), the nth
  spell of a kind cast this turn (the spell a permanent was judged as that permanent), spells with {X} in their mana
  costs, creatures tapped rather than paying an activated ability's mana.
- Done, Return to Ravnica (scenarios in `commonTest/…/sets/rtr/`): all 254 cards play. Detain, populate, overload (the
  "each" text, X announced for it too), scavenge, unleash; costs to attack ("can't attack you unless their controller pays
  {X} for each", CR 508.1h: the mana is paid as attackers are declared, a declaration that can't be paid isn't made or
  offered, CR 508.1d); costs of objects that share a quality (two cards with the same name); a spell exiled from the Stack
  as a cost; a discard caused by an opponent's spell or ability (its cause is part of the proposed event, so replacements
  see it); "a creature that dealt damage this turn" (the event role); two colours chosen and the spell's colours among
  them counted.
- Done, Gatecrash and Dragon's Maze (scenarios in `commonTest/…/sets/gtc/` and `sets/dgm/`): all cards play. Battalion,
  bloodrush, extort and evolve ("this creature evolves"), cipher (the card exiled encoded as the spell resolves, the
  creature's granted trigger reading the effect's names: a granted triggered ability sees the names of the effect that
  granted it), fuse (both halves of a split card cast from the hand as one spell, `CastWay.fused`: both halves'
  characteristics on the Stack, each half's targets kept apart as two modes, a mode's own slots bound under their names
  as its steps begin); additional combat phases (CR 500.8, `TurnState.extraPhases`); text-changing effects (layer 3,
  colour words and basic land types, CR 612); targets chosen at random (the host rolls among the legal ones); "can only
  attack alone"; "attacks a player and isn't blocked"; draws replaced except the draw step's first; "a counter is put"
  triggering once per counter; counters removed from among several creatures; "enters as a Mutant" for tokens too;
  "except it has this ability"; a triggered mana ability adding a type the land produced.
- Done, Reality Fracture (scenarios in `commonTest/…/sets/fra/`): all 285 cards play. Preparation cards (`prepare/`, CR
  723: becoming prepared makes the prepare spell's copy in exile, which its controller may cast while the permanent stays
  prepared, and casting it unprepares the permanent; the copy goes as the permanent stops being prepared), empower Jace,
  beholding as a cost paid on resolution, split second, loyalty abilities at instant speed, planeswalkers kept at 0 loyalty,
  "the legend rule doesn't apply", entering that doesn't trigger, negative power assigning damage, hexproof until combat damage,
  "last turn" questions, "the next spell can't be countered" applied to that spell, one target for each opponent in triggered
  abilities too, a token replacement, an effect lasting until a card is cast (through its casting), copies of cards cast as
  permanent spells becoming tokens (CR 111.13), the game ending when a player wins (CR 104.2b), "if it wasn't attacking" as
  it last existed, and counters put naming who put them.
- Done, The Hobbit (scenarios in `commonTest/…/sets/hob/`): all 193 cards play. Storied (the enduring story given with the
  state-based actions' checks, any time its condition holds, CR 702.195a, c), recruit, amass making the Army the named subtype
  (CR 701.47a) and done by another player, hone counters (CR 122.1j), a free alternative cost for the first equip ability each turn,
  the sources of the mana spent on a spell ("mana from a Treasure"), attack batches by total power, permissions that work only while
  a condition holds, two piles with the face-up one revealed, a permission's cost reading the spell it lets be cast ("life equal to
  its mana value"), names a spell's own replacement binds read by its later steps ("exile it instead … you may cast that card"),
  and "the nth draw each turn" counted per player.
- Done, Marvel Super Heroes (scenarios in `commonTest/…/sets/msh/`): all 281 cards play. Power-up's cost reduced by the
  permanent's mana cost the turn it entered (hybrid symbols too, CR 702.193b) and its extra uses, teamwork tapping creatures by total
  power (CR 702.194), connive and its replacement, plan counters, harness and ∞, sneak (castable in your declare blockers step, entering
  tapped and attacking what the returned creature attacked, CR 702.190), "choose up to X" modes, targets with a total mana value,
  "can't become untapped", damage that heals other damage, ward paid with poison counters, modal double-faced cards that transform
  (CR 701.27a), and alternative costs for "the next spell" effects (a card tested as the spell it would be, CR 601.2a). Controlling
  another player's next turn (CR 724): see Controlling another player.
- Done, Secrets of Strixhaven (scenarios in `commonTest/…/sets/sos/`): all 271 cards play. Paradigm (the names of spells that
  resolved this game kept per player in the player ledger, CR 702.192a), increment, converge and opus (mana spent and its colours),
  infusion, repartee, stun counters, casualty and miracle (also when another object gives them; a spell has the abilities other objects
  give it as its costs are determined, CR 601.2a–b), skipped turns (CR 614.10: `TurnState.skippedTurns`), "can't be copied", exiling
  until a total mana value, "until the end of their next turn" for another player, and 2ˣ.
- Done, Teenage Mutant Ninja Turtles (scenarios in `commonTest/…/sets/tmt/`): all 190 cards play. Mutagen tokens, sneak's "if
  his sneak cost was paid" (this turn too), sneak given to cards in a graveyard and casting them from there only with it (the alternative
  cost the card had where it was cast from is kept as it moves to the Stack, CR 601.2a, b; `MayPlay.viaAlternative` is enforced),
  disappear, the card types among spells cast this turn (`Measure.Distinct`), creatures that crewed a Vehicle this turn (tapping for a
  crew cost is recorded with `Meaning.Crewed`, CR 702.122b), an equip cost paid once each turn, searching outside the game.
- Done, learn (CR 701.48a, `view/LearnTest`; `SUPPORT_VERSION` 11): played by its expansion, a host bringing the player's cards outside
  the game in `Seat.sideboard`. A Lesson, a discard to draw, or nothing, asked once, and with no card to discard she may still take a
  Lesson, or choose none; the chosen Lesson is revealed and nothing else of those cards is shown (the rules above: hidden until revealed, and a controlling player doesn't see them, CR 724.4).
- Done, collecting evidence as it resolves (CR 701.59a, b; `casting/GeneralSpecialActionsTest`): one `Decision.ChooseObjects` of any number
  of the graveyard's cards, with its `total`, exiled together. An answer below the total is refused, `CastScreen.selection` is done only
  from the total on, and it is asked whenever there is anything to choose, even when only all the cards reach the total. With no way to
  reach it nothing is exiled and no `KeywordActionDone` is recorded.
- Done, Lorwyn Eclipsed (scenarios in `commonTest/…/sets/ecl/`): all 273 cards play. Blight as a cost (the source may blight itself;
  not payable without a creature, CR 701.68b), as an optional or alternative additional cost and as an effect for each player; behold
  of several objects; "behold … and exile it" with the exiled card kept by the permanent the spell becomes (cost-kept cards become its
  card memory, CR 607.2a); a creature type chosen with the costs and read by later cost parts and the spell; mana of each colour among
  permanents; X limited by a value as it is announced; losing all creature types; targets that share a quality; cards returned "under
  their owners' control" each under its own owner; counters on a card a replacement exiles ("with a dream counter on it"); and repeated
  processes inside each-player loops done one by one ("until they have exiled cards with total mana value 5").
- Done, Marvel's Spider-Man (scenarios in `commonTest/…/sets/spm/`): all 193 cards play. Web-slinging (also given to legendary spells by
  another permanent: a keyword with an alternative cost given to spells is on the cards as the spells they would be, CR 601.2a, b) and
  "the returned creature" read by the permanent; mayhem with and without a cost and given to graveyard cards at their mana costs;
  modified permanents; copies of spells with exceptions (layer 1, the token a permanent spell's copy becomes too); an entering copy's
  linked trigger naming the copied card; the excess damage of a fight; lands played from a zone; triggers on any of the first n events;
  turn counts (from the latest turn each player began); unspent mana of a colour kept; mana of any type for spells cast with a permission
  (`MayPlay.manaAsAnyColor`); targets with different names; suspected creatures (menace and can't block, CR 701.60c).
- Done, Avatar: The Last Airbender (scenarios in `commonTest/…/sets/tla/`): all 281 cards play (another player's next combat phase or
  turn controlled, CR 724, and foretell, CR 702.143, are the engine's since 2026-11-03). Airbend (the owner may cast the card from exile
  for {2}), earthbend (the land returns tapped when it dies or is exiled), waterbend
  costs paid by tapping artifacts and creatures (only the waterbend cost's generic mana), firebending's mana kept until end of combat,
  unspent mana kept or turned red, the bend triggers, triggered abilities of attackers copied, names set by effects, extra combats for
  some attackers, mana of any type spent through a permission, a spell's own "as though it had flash" from the hand, the spell being
  cast counted as the next one cast ("the first … spell you cast each turn costs less"), what a sacrificed Aura enchanted and the
  counters of a permanent that left read as they last were, and a {T} cost's source not suggested for its mana.
- Done, Aetherdrift (scenarios in `commonTest/…/sets/dft/`): every non-trivial card plays (each file names the cards that only repeat a
  played template). Crew and saddle counted with `NumericProperty.PowerFor` (toughness or "as though its power were 2 greater"), creatures
  tapped for a crew or saddle cost recorded with the permanent they paid for (`Meaning.PaidFor.source`, the event's source role: "that Mount
  or Vehicle"), attacking while saddled, activations recorded with their ability's label ("whenever you activate an exhaust ability") and
  exhaust abilities activated again while `Mechanic.AsThoughNotActivated` applies, speed read (`Value.Speed`) and reduced, the X of a
  cycling {X} kept on the discard (`Meaning.CostX`) for "when you cycle this card" (`Value.EventX`; the X of a morph or disguise cost
  likewise on turning face up, CR 702.37f, 702.168e), planeswalkers that can't be attacked,
  and creature cards with no abilities.
- Done, Edge of Eternities (scenarios in `commonTest/…/sets/eoe/`): all 261 cards play. Warp (from the hand only, unless a permission
  says so: cast from the graveyard, or a warp another permanent gives the spell, which the spell keeps once cast), the warped card's
  later permission from exile, "a spell was warped this turn" and void; station (the creature's power or toughness) and striations;
  Lander tokens; devour of a kind ("devour land 3"); draw replacements that add to or multiply the number drawn (CR 121.2a); objects
  chosen as a cost (tapped or sacrificed with the costs); delayed triggers that wait for a later turn; permissions that change a
  spell's cost or make lands enter tapped; and counters put on each of several objects counted once before any is put (CR 608.2h).
- Done, Tarkir: Dragonstorm (scenarios in `commonTest/…/sets/tdm/`): every non-trivial card plays. Omen spells are shuffled into
  their owner's library as they resolve (CR 721.3d); endure by any permanent, its controller choosing counters or the Spirit; the clan
  chosen as a Siege enters, each clan's ability working only when chosen; a spell cast as though it had flash only by paying the
  additional cost that gives it flash; what has dealt any damage remembered; and a cost that names an announced X ("Sacrifice a creature
  you control with mana value X") checked once X is announced (CR 601.2b).
- Done, Modern Horizons 2 (scenarios in `commonTest/…/sets/mh2/`): every non-trivial card plays (each file names the cards that only
  repeat a played template). Phasing out until a permanent leaves (not phasing in at untap), coin flips counted and reacted to,
  exploit triggers, "could produce", targets reselected at random among the allowed ones (the host rolls a die), trample over
  planeswalkers (lethal damage to the planeswalker is its loyalty, CR 702.19c), "isn't legendary", additional loyalty costs, a
  triggered ability's "choose both instead" judged as it is put on the Stack, exiling a card from any graveyard as a cost (the filter
  naming the owner) kept as the permanent's memory, a keyword ability of a source that left read as it last existed (modular), the
  creature types each player chose in one loop gathered, and a copy of a card by a chosen name: the host gives the card
  (`Decision.NamedCard`), the copy is made in exile and may be cast.
- Done, The Lord of the Rings: Tales of Middle-earth (scenarios in `commonTest/…/sets/ltr/`): every non-trivial card plays (each file
  names the cards that only repeat a played template). The Ring as the player's emblem (CR 701.54) in many shapes; equip at instant
  speed by a player's permission; a legendary instant or sorcery needing a legendary creature or planeswalker (CR 205.4e); an untap
  replaced by removing a counter; counters moved by a chosen number of each kind; excess damage (CR 120.4a: lethal damage the toughness
  less marked damage, 1 with deathtouch, a planeswalker's loyalty) with "is dealt excess damage" triggers; a delayed trigger on a
  named object moved to the battlefield; a creature type noted once per source; the kinds of counters an event put; permanents phasing
  in seeing their own phase-in event; the final chapter ability of a Saga resolving as an event; abilities gained except mana
  abilities; and copies that lose their other card types.
- Done, Final Fantasy (scenarios in `commonTest/…/sets/fin/`): every card plays (templates repeated elsewhere in the set played once in
  `FinTemplatesScenariosTest`). Ending the turn (CR 725.1: the Stack exiled, straight to cleanup); additional steps after the current one
  (CR 500.9); meld (the two exiled cards one permanent, back face up, both cards leaving together; its mana value the total of the
  front faces); a player's protection (targeting and damage); mill and coin-flip replacements; "as this transforms into" steps; control
  changes noticed as events (`sba/ControlChanges`: also as effects end in cleanup, before delayed triggers of the same duration end,
  and moving who has controlled the permanent continuously, CR 302.6); "that player" of a trigger kept in the effects it creates;
  "tap a land for {C}" seen as its mana is added; the target an effect moved found as the new object (CR 400.7j); attachments of a
  host that left as it last existed; damage kept in cleanup; a batch trigger's "that many" counting its events; and a land
  adventurer played from exile after its Adventure (CR 716.3d).
- Done, the other supported sets (`arcanum-tools/src/main/resources/arcanum/tools/supported-sets.txt`), added by set work
  (`arcanum-tools/set-work/`; scenarios in `commonTest/…/sets/<code>/`; every card passes `:arcanum-tools:setSupport`).
- Done, keywords that used to be by hand (2026-11-03, scenarios in `view/AutomatedKeywords*Test`, `casting/ForetellTest`,
  `casting/AlternativeWaysTest`, `turn/ControlPlayerTest`, `turn/DayNightAndSpeedTest`): the expansions of `KeywordExpansionsMore`
  (arcanum-api README) and engine code for foretell (`foretell/Foretell`: the special action; what can change its cost and timing is in its
  KDoc), what marks let be cast from exile (`foretell/MarkCasts`, read from `MarkRules`: foretold, for any foretell cost it had as it was foretold,
  has printed, has now in exile, or an effect gave it as it became foretold (`Effect.Mark.cost`, CR 702.143d; "its mana cost reduced by {2}" is
  `CostPart.ItsManaCostLess`), CR 702.143a, e; plotted, free on a later turn as a sorcery, CR 702.170d; a prepared permanent's copy, CR 723.3c), the turn a mark was
  gained in one record (`ObjectStatus.MarksGained`), disguise and cloak (face-down with ward
  {2}, `Copiable.faceDown`; not once turned face up, `ObjectStatus.TurnedFaceUp`, CR 708.2a), manifest (a manifested or cloaked instant or
  sorcery card an effect would turn face up is revealed and stays face down, CR 701.40g, 701.58g), static copy effects (the values fixed as
  each first applies, `ObjectStatus.FixedCopies`, recorded with the checks before priority by `view/StaticCopies`, CR 707.2c), backup (the abilities printed below it, `KeywordMeanings.faceDependent`), entwine (every
  mode may be chosen), prototype (copiable values, CR 719.3), aftermath (each half from its zone), a permission that casts
  transformed (disturb, CR 712.8a), day and night (`turn/DayNight`: `GameStatus.DayNight`, untap check CR 732.2, daybound and nightbound
  transforming in the same moment, no state-based action, and entering transformed), speed (`turn/Speed`: `PlayerStatus.Speed`, start your engines! as a state-based action, the
  inherent trigger (702.179d) as a sourceless waiting trigger of origin `AbilityOrigin.Rule("speed")`, only in its controller's turn,
  only below max speed (an intervening if, CR 603.4) and only once each turn, max speed), compleated (Phyrexian symbols paid with
  life, `CastFacts.phyrexianPaidWithLife`), read ahead (the lore counters chosen as it enters; only that chapter triggers that
  turn), doubling mana, time travel, and controlling another player (above).
- Done, by-hand mechanics, second round (2026-11-03, scenarios in `ring/TheRingTest`, `combat/EnlistTest`, `soulbond/SoulbondTest`,
  `resolution/HauntTest`, `casting/ReadWordingsScenariosTest`): the Ring tempting you (`ring/TheRing`, CR 701.54: the emblem The Ring
  with the abilities its temptation count gives, `Value.RingTemptations`; the Ring-bearer, `ObjectMark.RingBearer`, ended by another
  choice or another player gaining control; `EventPattern.RingTempts`, the chosen creature as its object); enlist (CR 702.154, an
  optional cost to attack, CR 508.1g: `Attack.enlisted` names the creatures tapped, one per enlist ability, checked with the
  declaration; the linked trigger reads `EventPattern.Enlists`; `options` lists a declaration with each attacker enlisting what it can;
  two enlist abilities on one creature both trigger for each creature enlisted, a simplification of 702.154d);
  soulbond (`soulbond/Soulbond`, CR 702.95: `Effect.Pair`, `ObjectFilter.Paired`, `Objects.PairedWith`, the pair kept as both
  creatures' `ObjectStatus.PairedWith` and ended with the state-based actions, 702.95e); haunt (CR 702.55: `Effect.Haunt` exiles the card haunting the target, kept as
  `Objects.LinkedTo(haunt)`; a spell's own trigger on leaving the Stack is found on its card). The parser reads their wordings
  and spree and tiered modes, "partner with", "if this spell was bargained", "if tribute wasn't paid" and "If [this] would be put
  into a graveyard from anywhere, exile it instead".
- Done, by-hand mechanics, third round (2026-11-03, scenarios in `mutate/MutateTest`, `epic/EpicTest`, `casting/AssistTest`, `dungeon/VentureTest`, `combat/BandingTest`, `conspiracy/HiddenAgendaTest`): mutate and merged permanents
  (`mutate/Mutate`, CR 702.140, 731: the mutate cost is an alternative cost whose spell targets a non-Human creature with the
  same owner; resolving with that target legal it merges on top or under as its controller chooses, `GameEvent.Mutated` and
  `EventPattern.Mutates`, else it enters as a creature spell, 702.140b; the merged permanent stays the same object, keeping its
  other components in its `ObjectStatus.Merged(above, below)` as `MergedPart`s: layer 1 gives it the topmost component's
  characteristics and every component's abilities, `AbilityOrigin.Printed.card` naming the component, and a token only when the
  topmost is one, 731.2d; leaving the battlefield each component becomes its own object in the new zone, `Move.parts`, right
  after its own card, 731.3; merged on top of a face-down permanent it is face up and its card shown to everyone, 731.2e;
  the merge is a copy effect timestamped as the objects merge, `MergedPart.timestamp`, applied in timestamp order among the
  permanent's copy effects, so a later one overrides it, 613.7; a copy of a merged permanent copies the topmost card with every
  component's abilities, 707.2).
  Effects that find "it" after a merged or melded permanent leaves find every card it became (`Moved.all`, `Lki.newObjects`,
  `EventRole.After`; 731.3c, 713.8c), which count as one object that moved (`ObjectStatus.ComponentOf`, `Merges.units`, 713.8e);
  put into a library, their owner arranges them (731.3a, 713.8a).
  "A card is put into [zone] from anywhere" happens for each card (`EventMatcher.components`; 731.3, 713.8), "dies" once; the cards of a merged
  permanent that is a token are moved by a replacement of a "card" being put into a zone, its tokens go where the permanent does
  (`CardsApart`, 731.3e). In a graveyard they lie its own card first: their owner arranges them only with `arrangeGraveyards` (404.3).
  A copy of a mutating spell merges as a token component (`Mutate.resolveCopy`, 707.10, 731.2d), and effects on the spell follow it onto the merged
  permanent (`Mutate.follow`, 702.140f). Not done: turning a merged permanent face down (731.2f, j). Epic (`epic/Epic`, CR 702.50, scenarios in
  `epic/EpicTest`): as a spell with epic finishes resolving, an effect object that its controller can't cast spells and a repeating
  delayed trigger at each of their upkeeps that copies the spell as it last was on the Stack (`NamedValue.Spell`: its choices
  and snapshot), except for its epic ability (`CopyException.WithoutKeyword`), new targets allowed. Paradigm (`paradigm/Paradigm`, CR 702.192)
  is done the same way, for copies too: the spell is exiled, and the first of its name makes the trigger that copies it into exile. Assist (CR 702.132, scenarios in
  `casting/AssistTest`): with the costs, the caster may choose another player (`Decision.ChooseOption`, "nobody" or a player),
  who chooses how much of the total cost's generic mana to pay (`ChooseNumber`) and pays it with their own mana (`ManaPayment`
  of that player, kept in `Choices.assist`); the caster pays the rest (`Plan.manaToPay`). The assisting player spends their mana
  to cast the spell, so mana restricted to such spells pays (CR 106.6); one who leaves the game before the cast finishes pays
  nothing and nobody else is asked (CR 800.4f): the caster pays the whole cost. Venturing into the dungeon and the initiative (`dungeon/Dungeons`, CR 309, 701.49,
  727, scenarios in `dungeon/VentureTest`): a dungeon card the player owns outside the game is put into the command zone with the venture marker (the dungeon's `ObjectStatus.VentureRoom`) on its topmost room; each
  venture follows an arrow (the owner choosing among several) and the room's ability triggers, controlled by the owner; from the
  bottommost room venturing completes it and starts a new one, and a dungeon on its bottommost room whose room ability has left the
  Stack is completed as a state-based action (CR 309.6): back outside the game, `GameEvent.CompletedDungeon`, counted in the player's
  `PlayerStatus.DungeonsCompleted`. "Venture into Undercity" only chooses Undercity dungeons, and a dungeon with `Mechanic.OnlyVentureInto` ("You can't
  enter this dungeon unless you "venture into Undercity."", CR 701.49d) is never chosen by a plain venture; its
  `ObjectStatus.VentureRoom` says which room a dungeon's marker is on (a host's display). Every room effect of the dungeons in the card data is carried out
  (scenarios on invented rooms with the printed templates in `dungeon/DungeonRoomsTest`; `SUPPORT_VERSION` 9). The initiative's three inherent triggers (CR 727.2: upkeep, combat
  damage to its holder, taking it, `GameEvent.TookInitiative` also when retaken, 727.5) are sourceless waiting triggers of origin `AbilityOrigin.Rule("initiative")`; when
  its holder leaves the game the active player (or, the active player leaving or gone, the next player in turn order after them) takes it (727.4).
  Banding (`combat/Banding`, CR 702.22, scenarios in `combat/BandingTest`): attackers declared with the same `Attack.band` form an
  attacking band (creatures with banding and at most one without, one target; kept as `Attacker.band` for the combat); a creature
  blocking a member blocks the whole band; the defending player assigns the damage of an attacker blocked by a creature with banding,
  the active player that of a blocker blocking one. `options` lists a declaration with one band of the attackers that can form it. "Bands with
  other" isn't an API keyword yet. Hidden agenda and double agenda (`conspiracy/Conspiracies`, CR 702.106, 103.2e, 905.4,
  scenarios in `conspiracy/HiddenAgendaTest`): with `StartOptions.conspiracies` (a Conspiracy Draft game) each player in turn order
  may put conspiracy cards from outside the game into the command zone, those with hidden agenda face down with their owner's
  secretly chosen name(s) as memory under "name" (what "the chosen name" reads; double agenda's second name counts too); the
  keyword expands to the special action turning it face up (CR 116.2j). Only the owner may look at it.
  A player leaving the game reveals their face-down conspiracies (702.106e).
- Done, engine lane 4 (2026-11-03, scenarios in `combat/CombatCostsTest`): costs to attack of any kind (`Mechanic.AttackCost`:
  sacrificing, tapping, life, … with the mana, CR 508.1h–j) and costs to block (`Mechanic.BlockCost`, CR 509.1d–f), paid as the
  declaration is made (`PlannedEvent.DeclareAttackers` / `DeclareBlockers`, waiting for the payment's choices, D29); a declaration
  that can't be paid isn't made or offered, and a requirement never makes a creature pay one (CR 508.1d, 509.1c). The attackers
  without vigilance and the creatures enlisted are tapped before the costs are paid (508.1f, g), so none of them taps for mana
  towards them; parts using up objects need different objects (two "sacrifice a land" take two lands), and a part that can't be
  paid in full refuses the declaration (508.1j: no partial payments). Optional "as it
  attacks" costs (`Mechanic.AsAttacks`, CR 508.1g: exert, 701.43d) are chosen with the declaration (`Attack.paying`, their origins),
  paid with the other costs, and their "when you do" triggers (CR 607.2h). Exert and other keyword actions as costs of activated
  abilities are done as the action, the source as "this" (CR 701.43a, b); an exerted permanent's "doesn't untap" now ends after its
  controller's next untap step (the step's player read with the effect's names). `options` lists, beside the plain declarations, one
  with every optional cost paid, one with enlisting and one with a band.
  Battles (`combat/Battles`, CR 310, scenarios in `combat/BattleTest`): a battle's protector (`ObjectStatus.Protector`) is chosen as
  it enters by its controller (a Siege's among their opponents, 310.12a; one with no battle type is its controller's, 310.9a) and
  by the state-based actions when it has none or one who can't be (704.5x, y; none possible: the graveyard). Battles are attack
  targets of players their protector defends against, a Siege of its own controller's too, never of the protector (310.9b, 508.1b);
  the protector is the defending player of those attacks and the only one who blocks them (310.9c, d, `Players.DefendingPlayerOf`); effects name it with `Players.ProtectorOf` (310.8).
  A Siege has the intrinsic trigger of 310.12b (`AbilityOrigin.Rule("siege")`: exiled, then it may be cast transformed without
  paying its mana cost, `Effect.Cast.transformed`) and waits for it at 0 defense (704.5v).
  `Trigger.On.during` (scenarios in `trigger/NthDuringStepTest`): "the nth … during each of your draw steps" counts only the events
  since that step began, and triggers only in it. Copy effects of static abilities (`view/Copiable`, CR 613.2a, 707.2, scenarios in
  `view/StaticCopyTest`): a permanent's printed static ability with `Mechanic.CopyOf` applies in layer 1 to what its `affects`
  names while its condition holds, both read on the copiable values, in timestamp order with the effect objects' copies (a static
  copy ability a copy effect gives isn't one, and one doesn't see its own result while it finds what it affects).
  What an "as ~ enters" ability with a power and toughness makes its object (`Copiable.formOf`, CR 613.2a) is a copy effect of the object's own
  values with exceptions, named `Copiable.FORM`: copies have it, while `ObjectView.base` and `Layers.explain` show it as a change.
  Starting a game (scenarios in `setup/MulliganActionsTest`): actions "any time you could mulligan" (CR 103.5b,
  `Mechanic.WhenYouCouldMulligan` of cards in the hand) are further options of each declaration (`Setup.USE` and the card's name;
  `Decision.ChooseOption.naming` says which card, so other players aren't listed answers naming a card hidden from them, P7):
  the action is taken, then the player declares, in any round; the starting hand size is a player's own
  (`StartOptions.handSizes`, CR 103.5a) or everyone's, changed by `Mechanic.StartingHandSize` effects (a conspiracy in the command
  zone), for draws, mulligans and the zero-card limit. Decisions of a player who left (`setup/LeftPlayers`, CR 800.4f–h,
  scenarios in `setup/LeftPlayersTest`): every question a flow asks goes through `Act.ask`, which decides one of a player who
  left: a cost they'd choose whether to pay isn't paid, without asking (800.4f); another choice an object asks of them is made by
  a player its controller chooses (another opponent of the controller if possible; one possible player: no question, 800.4g);
  a choice the rules ask (no object, or its controller left too) by the next player in turn order (800.4h). With a
  decision open as a player leaves, the step that asks is redone at once without them: "until … leaves the battlefield" returns
  happen first (610.3), the answers already given are used again for the same questions and dropped with what they were about
  (`Answer.Given`, engine-only), and what is still to be decided is asked, of whoever decides it now. A cast or activation being
  announced isn't redone: a payment (`ManaPayment`) is never handed to another player (800.4f), and another player's cast asking
  the one who left goes on with its next question (assist: the caster pays it all).
- By hand still: nothing is asked by hand any more (`Decision.Manual` is no longer asked; the type stays until the owner agrees
  its removal). What the engine doesn't carry out, `CardSupport.manualParts` names, so such a card isn't supported:
  - Keywords: none (`KeywordMeanings.moments` is empty; "bands with other" and the other keywords the API doesn't list aren't
    read).
  - `Step.Manual` (does nothing when run) and `CostPart.Manual` (can't be paid on resolution); no card the parser reads has
    either (an unreadable dungeon room leaves the dungeon unread).
  - Parser side (`Ability.Unparsed`, not the engine's): keyword actions and wordings it doesn't read yet (the modal haunt trigger,
    "whenever you choose a creature as your Ring-bearer" (`EventPattern.RingTempts.chosen`) and "your Ring-bearer" as an object
    are read since the third round; exert, costs to attack and block, "any time you could mulligan", starting hand sizes, "is a
    copy of" / "are copies of" and the keyword actions explore, monstrosity, adapt, support, learn, discover, manifest, cloak,
    time travel and goad since the lane wordings round, played parsed in `casting/ReadLaneWordingsScenariosTest`; "whenever you
    exert a creature" and "becomes monstrous" since the generic trigger events, `EventPattern.KeywordActionDone` and `GotMark`).
- Not yet, around the game:
  team and other variant starts; restarting a game (CR 104.1).

## Tests

`commonTest` has a scenario harness and the invented cube cards by name:

```kotlin
@Test
fun anthemPumpsOtherElves() = scenario {
    // CR 613.4c
    alice.battlefield("Elvish Hierophant", "Elvish Seer")
    bob.battlefield("Umbral Elves")
    expect {
        "Elvish Seer".power shouldBe 2
        "Umbral Elves".power shouldBe 1
    }
}
```

Setup (`alice.battlefield/hand/library/graveyard/exile`, `life`, `counters`, `turn(…)`,
`attach`, `effect`, N players), moves (`alice.casts(…, target = …, x, modes, kicked, option,
choosing, paying)`, `activates`, `plays`, `passPriority()`, `allPass()`, `advanceTo(step)`
(declaring no attackers or blockers on the way), `answers`, `attacks`, `blocks`, hand-made
`change`/`move`), expectations (`expect { … }`). A card name means the card where the move looks for it (`casts`: the
player's hand first; `activates`: their permanents; targets, attacks and expectations: the battlefield, then the Stack;
choices: the decision's options, a name given twice meaning two cards); elsewhere a name in several zones fails unless
`card(name, zone = …)` or an index says which. `effect(…)` locks its objects as a resolution does. Random results are scripted with
`random(…)` or seeded; the harness is the host, and answers a named card (`Decision.NamedCard`) from the test cards. Scenarios about resolution can skip casting: `alice.castsWithoutCosts(…)`,
`activatesWithoutCosts(…)`, then `resolve()` / `resolveStack()` / `settle()` / `beginStep(…)`
run resolution, state-based actions and triggers without priority. Every scenario checks D59:
reverting all its changes restores the state after setup.

`cube/Chunk*ScenariosTest.kt` play each invented cube card the way a player would (cast with its
costs, abilities activated, triggers triggered) and check the outcome a Magic player expects.

`review/Review2LongGames.kt` plays whole games from `Engine.newGame` with random 40-card cube decks by a seeded random
policy over `Engine.options`, checking D56/D58/D59 and zone, id, counter and timestamp invariants after every input. Some
seeds run in the normal suite, more with `-Parcanum.longGames=N` (`-Parcanum.longGames.players=3`,
`-Parcanum.longGames.from=S`, `-Parcanum.longGames.malformed=true` to also try odd answers of every kind at every
decision) and `--tests '*Review2LongGamesJvmTest*'`. `review/Review2HiddenInfoTest` plays what each player is shown;
`hidden/SkipWhenNoChoiceTest` the "Skip when I have no choice" setting (I-D18) both ways; `decision/AnswerCheckTest` the
answer checks. `review/Review*Test.kt` are the adversarial
reviews' scenarios; failing ones are `@Ignore`d with their finding number. Review 3 adds four themed 40-card cube decks (`Review3Decks`), their long games (`-Parcanum.review3.games=N --tests '*Review3CubeDecksJvmTest*'`)
and printed timings on large boards (`-Parcanum.review3.perf=true --tests '*Review3PerformanceJvmTest*' -i`).
`view/ShortcutsTest` plays games with `Layers.checkShortcuts`, which checks every view kept, every resolution kept and
every dependency not tried against working it out in full.

The cube cards come from the parser's `cube/Chunk*Test.kt` files, copied by a test into
`cards/CubeCardTexts.kt`; after the parser tests change, regenerate with
`./scripts/gradle.sh :arcanum-engine:jvmTest -Parcanum.regenerate=true --tests '*CubeCardsInSyncTest*'`.
`cards/InventedCards.kt` holds hand-written definitions for structures the cube lacks.

## Rules

- Decisions are data, not callbacks: the engine keeps no session between calls.
- No hidden memory: anything to remember is returned to the caller as a visible object.
- Tests cite Comprehensive Rules numbers of the pinned version (`// CR 613.4c`).
- Generic MTG code: no dependency on any ATW module (the parser is a test-only dependency);
  Kotlin Multiplatform common code.
