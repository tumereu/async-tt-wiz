# Set work: techniques

General know-how from earlier sets' workers, still true. Card names here are generic descriptions, not real cards. Helper
signatures are in `<plan>/helpers.md`; set-specific helpers live in each set's `<Code>Cards.kt` (parser) and
`<Code>Support.kt` or `<Code>Scenarios.kt` (engine).

## Parser modelling
- Where a rule goes: a single-sentence whole-ability rule at the top of `Sentences.effectRules` (the set's `<set>Effect`
  hook); a wording of several sentences read as one in the set's `<set>Whole`, which sees only bodies with ". " inside;
  a static line that becomes several abilities in `Sentences.multi`. A new table line or slot beats a new rule.
  `Sentences.effectRules` is at the JVM method size limit: add nothing to it; a new set's single-sentence hook is called
  from the end of the latest set's hook (`<set>Effect`), whole static lines from the end of `Sentences.static`.
- "it" follows `context.it`: a rule that moves or exiles an object sets it (`Bound("exiled")`), so a later "it", "that
  card" or "If it's a X" reads the new object (CR 400.7); a return to the battlefield binds `Bound("returned")`. In "When
  this enters", "it" is `EventObject(After)`. After a Move of a target, event object or this card to the battlefield
  without a bind, `Sentences.followTargetsToBattlefield` points later steps at the new permanent (CR 400.7j): such a rule
  needs no own `postBind`. After a sentence puts one chosen or found card onto the battlefield, "it" is that permanent
  (`Sentences.nameTargetPutOntoBattlefield`), never the card it was.
- "that many"/"that much" binds the nearest amount an earlier part of the same ability defines (`context.thatMuch`, e.g.
  "sacrifice any number of ..., then draw that many") before the trigger event's amount: new rules read it through
  `Context.thatMany()`, never `Value.EventAmount`. "pay {2}{R} any number of times" = `CostPart.Mana(timesChosenAs = ...)`.
- "If you do" after a step that can fail (a mandatory exile, move or sacrifice): bind the moved objects (`postBind`) and
  check `Condition.NonEmpty`. A mandatory `Step.Pay` counts as paid even when nothing moved, so `Did` is wrong there.
- "You may pay/sacrifice/discard ... If you do" = `Step.Pay(mandatory = false, ...)` + `Step.If(Did)`; audits calling it
  unclear are false alarms. Its rest is read sentence by sentence, every later sentence belongs to it. After any sentence
  creating exactly one token a later "it" is that token (bound `token`, CR 608.2c), the source of "It deals ..." too.
- "<effect> unless you <cost>" = `Step.Pay(cost, payer = You, bind = "paid")` + `If(Not(Did("paid")), [effect])`. A cost
  part choosing objects spans only the objects' phrase ("two creatures"): audits saying its verb is missing are false alarms.
- A delayed trigger made by a triggered ability ("return it at the beginning of the next end step") has its own event:
  bind the outer event's object first (`Step.Bind(EventObject(After), "<name>")`) and use `Bound` inside (CR 603.7c);
  a step-begins delayed trigger does it itself (`Sentences.delayedEventReferences`: the target named before, else a
  `Step.Bind` of the event role), so a rule reading it needs no own bind. An "if" right after its event ("at the
  beginning of the next end step, if those cards remain exiled") is `CreateDelayedTrigger.interveningIf` (CR 603.4). A
  sentence after one that makes a delayed trigger keeps the outer "it" (what the delayed body binds exists only as that
  trigger resolves); "[A] at end of combat, then [B]." puts both in the delayed trigger.
- "[A], then [B]" where A moves a target to exile, graveyard or battlefield binds the moved object (`Sentences.
  movedTargetThen`): "it"/"that card" in B is it (CR 400.7j). "Its mana value" after "you may put target ... If you do"
  is the target (CR 608.2h).
- "That creature" after a sacrifice is the sacrifice's bound object, last known information (CR 608.2h). After "gain
  control of target X" it is that target; "sacrifice/exile it (that token) at the next end step" after creating a token is
  the token; in an attach trigger it is the creature attached to (`EventRole.To`), not whatever is attached at resolution.
  An intervening "if it has ..." after "another creature enters/attacks" or in a cast trigger (the spell,
  `EventObject(Object)`) is the event object, not this object. A "when you <action> this card" trigger's `Self` is the
  card where the action put it (cycling: the graveyard card).
- "choose a kind of counter ... that it doesn't have" and "N different counters from among a, b, and c": one `Choose` per
  pick, later options `Choice.Option.available` only while unchosen (none left = nothing chosen); "your choice of a X
  counter, a Y counter, or a Z counter" is a Choose Option + If chain. Keyword counters ("a first strike counter") read in
  the put-counter regexes and count as the keyword for "each creature with <keyword>".
- "for each 1 damage prevented this way" = `Mechanic.Prevention.bind` read as `Value.Bound` (0 for unpreventable damage, CR
  615.12). "The revealed card's power" after a reveal cost = `Bound("revealed")`; "the creature tapped to pay this spell's
  additional cost" binds `OracleParser.TAPPED_FOR_COST`.
- A change to a shared rule's `context.it` or binds can silently break other sets' cards that use it (copy-with-exception
  rules did): give a wording of one card its own rule in the set's whole hook, and run the full parser suite before merging.
- Number readers in `Sentences` take the ability's context (`context.value(text)`, not `Values.value`). In a trigger about
  another object whose text never names this object, "its power/toughness/mana value" (where X and intervening ifs too)
  and "it deals damage" are the trigger's object, as it last existed if it left (`Sentences.itsOfTheTriggerObject`,
  `otherEventObject`; CR 608.2c, 603.10a); after "put a +1/+1 counter on this creature" a later "it" is this creature
  (`context.it = Self`), and so is "it" after a condition naming this object ("if this enchantment isn't a creature,
  it ..."), unless the condition itself is about "it"/"its". Right after a move or destroy of a target, "its <number>" is the target as it last existed
  (CR 608.2h). In a self-enters/leaves trigger "that creature"/"its controller" after a target is the target
  (`Context.targetInSelfZoneChange`); a self-dies trigger's "X is its power" is `EventObject(Before)` and its "you may exile
  this card" the graveyard card (`SelfAfter`, CR 400.7), so a later "When you do" can happen.
- "It" as an instruction's subject ("It deals damage equal to its power to ...") has one reading, `Sentences.itSubject`
  (the trigger's other object, else what the instructions named or targeted before, else this object; CR 608.2c, 608.2h),
  asked before a rule adds its own target slots; "its <number>" reads `Context.its()`. New rules use both. `its()` reads
  `lastKnown` only when it matches `context.it`: a rule naming an object for a later "its <number>" (a sacrificed one)
  sets both. "that player" in a spell with one object target is that target's controller (`thatPlayerOfTheTarget`).
- "that spell" in a cast-or-copy trigger is `EventObject(EventRole.Object)`. "Each opponent may X. If they don't/do, Y" runs
  Y per opponent inside the loop, whatever Y's subject (CR 608.2c). "for each ..., <one token/draw/damage/life/mill/discard/
  counter instruction>" is that instruction with the count as its amount (`Sentences.scaledByCount`), never a `Repeat`.
- "you may choose two" = `Modes.optional`; distinct per-mode targets via `renameTargetSlot` + `distinctFrom`. "If X, A. B
  instead if Y." = `If(X, If(Y, B, otherwise A))`. "N minus <value>" clamps at 0 (CR 107.1b). "Choose a X, then <mass
  verb> all other Y" spares the chosen (`Not(Is(Bound("chosen")))`); "that player" after it is the chosen one's controller.
- An additional cost's objects read by the spell's own cast trigger need a `KeywordExpansions.COST_NAMES` name. A token
  that keeps the card its creating ability exiled: `Effect.Remember(on = token)`. "a permanent entering causes a triggered
  ability to trigger" = `EventPattern.AbilityTriggers(cause = ZoneChange(to = Battlefield))`.
- A reflexive "When you do" needs its action done (CR 603.12): `Blb.DO_THEN_WHEN_YOU_DO`'s `done` list gives the action a
  postBind + `If(NonEmpty)` (add there any action that can do nothing: an empty library mills and draws nothing, CR
  701.17b); an "any number"/"up to N" choice is `If(NonEmpty(bind))`, an attach `If(Exists(...))`, a search
  `If(Searched(...))`. Moves, token creations and payments that move something must also have got there, not been replaced
  (CR 603.2g, 614.6): `Sentences.onlyWhenItHappened` adds that to all of them. "You may X. If you do, Y. If you don't, Z." is one `If(Did, then = Y, otherwise = Z)`.
- An exile on a card that refers to cards "exiled with" it remembers them (`Sentences.remembersExile`, CR 607.2a), a
  replacement's exiles too (`ChangeDestination.remember`); on a transforming card every exile on either face links to
  "exiled with" on the other (one object, CR 607.1b). "target card exiled with <self>" needs `InZone(Exile)` or the engine
  looks only on the battlefield. A number kept for later ("the chosen number", noted as it enters) is `Effect.Note(key,
  value)` read by `Value.Remembered(key)`; "the chosen <noun>" after "As ... enters, choose <noun>" is
  `Objects.Remembered("chosen")`. A card filter of a cost or a graveyard move needs no `Category(Card)`.
- "that creature"/"it" in a damage trigger goes through `Sentences.damageThatRole` (the damaged one when this object dealt
  it, the source when only it is named a creature); in a block trigger it is `EventRole.OtherCombatant`. "Blocks a Y"
  triggers are `perAttacker`, "becomes blocked by a Y" `perBlocker` (CR 509.3b-c). "That player" of a permanent entering
  is its controller, of a card put into a graveyard that graveyard's owner (CR 110.2, 404.1). After "Choose target
  opponent." a later "that player controls" is the chosen player; after "Exile target card from a graveyard." "it" is the
  target and "that player" its owner. "That player" in a trigger on what a spell or ability "an opponent controls" did
  (targeted you, made you discard) is that source's controller, `ControllerOf(EventObject(Source))`, not the event's
  player; in "an opponent attacks" it is `Players.Active` (CR 506.2: the attack event's player defends).
- "If you don't ..."/"If they do ..."/"you may play that card" after an optional action needs that action recorded: make
  it `Step.Pay(mandatory = false, bind = ...)` (or a bound May), never a bare May the later sentence can't see (CR 608.2c).
  "Target opponent may have this deal N damage to them. If they don't, ..." is a `Step.Pay` with that player as payer,
  done once the damage is proposed, prevented or not (CR 118.12 checks the choice, not what happened).
- "this card from your graveyard" in an ability whose trigger or cost puts it there (dies, put into a graveyard from
  anywhere, discard, sacrifice) works outside the graveyard (CR 113.6m) and means the new object
  (`selfAfterInGraveyard`, CR 400.7); a leaves-the-battlefield trigger stays graveyard-only.
- In "a X card or a Y card with mana value N or less" the qualifier belongs to the last alternative only; in "nonland
  permanent or card in a graveyard with mana value N or less" the zone belongs to "card" only and the "with" to both, and
  the engine looks in each alternative's zone under such conditions too (`Evaluator.mixedZones`, CR 115.1). A may-play or
  cast-free static's affected filter never keeps `Category(Spell)`: in a hand or library it matches nothing (CR 601.2a).
  `Effect.Cast.resultingSpell` may keep it: the engine drops it while judging the card before the cast (CR 601.2a).
- "As long as <condition>, <several statics on one line>" gives each static the condition. "<noun> with the greatest
  power/toughness/mana value among <objects>" is a noun. "It gains haste" with no duration lasts indefinitely.
- An exile cost's `remember` key is a bound name of its ability: "cards exiled with this" after "Exile this and N other X"
  is `Bound("exiled")`. "The next time one or more X enter this turn, each enters with ..." is a shield used once per
  event, every object of the move included (`Effect.ApplyMechanics.perEvent`, CR 616.1).
- A spell's own cost per target (strive) counts `Value.TargetsOf(Objects.Self)`, never a slot by a guessed name: a wrong
  name counts 0 and nothing is charged. "costs {1} less for each target" counts `Value.TargetsOf(Objects.Tested)` ("for each
  <types> it targets" counts objects, each once, and needs a bound in `Plan`); a number fixed as the spell's casting
  finishes is `Value.AsCast(value)` (CR 601.2i). A modal triggered ability in parser tests is `Ability.Triggered(trigger,
  Instructions(modes = ...))`, not the `triggered()` helper.
- An Aura's "when enchanted creature dies" trigger: "this card" is `Objects.SelfAfter` (the Aura in the graveyard is a new
  object). In an ability an Aura or Equipment grants, its own name is `Objects.Granter`.
- "where X is" inside a quoted ability (an emblem, a granted ability) belongs to that ability, not the outer one; at top
  level the clause is cut before the Whole/Effect rules run: read X from `context.definedX` and match the sentence without it.
- Mode labels ("• <Name> — ...") and flavor words before a plain ability ("<Name> — ...") are flavor words: add them to
  `RulesWords.flavorWords` (an activated ability gets its as `abilityWord`; one inside a die row is stripped too). Titles and dotted abbreviations
  (Dr., Capt., U.S.S.) don't end sentences; a legendary name also answers to first+last word or title+last name.
- "X enters tapped/untapped" triggers are `ZoneChange(And(subject, [Not] HasStatus(Tapped)))`; both replacements apply in
  the chosen order, last wins. Player-bound results that outlast the resolution ("that opponent" after a control change, a
  permission only that player holds) bind the player with a one-player `ForEach(..., bind = ...)`, a single
  `ApplyMechanics` inside allowed (CR 608.2h).
- An emblem or token that "remembers" its creator (CR 607.1d): `Objects.Remembered(key, ofCreator = true)`; the quoted text
  is read with `Sentences(creator = <card names>)`. A cast from several zones for free is `Effect.Cast(Each(Or(zones) &
  OwnedBy), upTo = 1, resultingSpell = ...)`, so face-down exiled cards are offered too.
- Every copy keeps the original's targets ("Copy target ... spell", "copy it", "copy this spell", copies in delayed
  triggers and repeats); only a following "You may choose new targets" sets `newTargets` (CR 707.10, 707.10c).
- "If ... would ... this turn, ... instead." or "Until end of turn, if ... instead." inside an effect is a replacement
  lasting until end of turn; an amount in it ("plus X") is fixed as the effect resolves (CR 608.2h).
- "permanent spell" and "permanent card" (in a graveyard, hand, library) mean permanent types (CR 110.4a-b), never
  `Category(Permanent)`, which matches only the battlefield: go through `Filters.noun`/`Filters.spellKind`, a searched
  card's noun through `Filters.searchedCard`. An ability's source named by a card type ("activated abilities of
  artifacts", "abilities of creatures you control cost {1} less") is a permanent unless the words say card, spell,
  source or permanent (CR 109.2): every rule naming one reads it with `Filters.abilitySource`/`abilitySourceOf`.
- Ability-word patterns accept digits ("Descend 4 — ..."); "<player> <keyword action>s" = `ForEach` over that player.
- A trigger with several events ("when you cycle this card or cycle another card") works in each event's own zone
  (`Functioning.eventZones`, CR 113.6): the self event from hand or stack, the other object's only on the battlefield.
  When each event is about another object, "it"/"that creature" is a role all of them have (`Sentences.sharedRole`:
  `Object` for "enters or dies" and "enters or is turned face up", CR 603.2); with an event of this object it is this.
- A cost that exiles the card from the graveyard, or a graveyard-return activated ability, needs no `functionsIn`;
  "When you cast this spell" reads with `functionsIn = null`.
- Number words: `Numbers.WORD_PATTERN` (a..twenty), never a hand-written "one|two|..." list. Any additional cost that
  names X announces X (`ADDITIONAL_COST_X`, CR 601.2b), unless "where X is ..." sets it (CR 107.3c). "any number of target X" divided has min 0.
- A rule that adds a target slot reads everything else first: giving up afterwards leaks the slot into the next rule;
  a rule group called through `Sentences.attempt(context) { ... }` gives back the slots of a failed rule.
  The parser leaves an ability with an unused target slot unread (`DefinitionChecks.unusedTargetSlots`, CR 115.1).
- "Until your next turn, X." reads as "X until your next turn."; an untargeted "you may return a <card> from your graveyard" is Choose 0..1, not May.
- "enchanted player" = `Players.AttachedTo(Objects.Self)`; "Curses attached to you" = `ObjectFilter.Attached(toPlayers =
  ...)`. "<cost part choosing one object> and pay its mana cost" = `CostPart.ManaCostOf(Bound)`; a token's text naming
  the card that made it = `Objects.Creator`, kept by copies (CR 201.5a).
- Slot names: one target card is `card`, "up to two target creature cards" is `cards`; a second and third "target
  creature" are `second creature`, `third creature`, without `distinctFrom` (one creature may be each, CR 115.3);
  "and/or" slots take the last noun ("artifacts"); "creature or planeswalker you don't control" is
  `permanent`; "player or planeswalker" is `TargetKind.Either(planeswalker, PlayerFilter.Any)`.
- "you don't control" = `ControlledBy(PlayerFilter.Not(You))`; "that player controls" in a trigger = `ControlledBy(
  PlayerFilter.Is(Players.EventPlayer))`, in a spell or activated ability the chosen or targeted player (no event, CR
  608.2c: `DefinitionChecks.readsEventPlayerWithoutEvent` refuses one there, `thatPlayerOfTheTarget` reads the target's
  controller); "its controller creates" = `CreateToken(controller = Players.ControllerOf(target(slot)))`. "its controller"
  of a creature that died is its last controller on the battlefield (`EventObject(Before)`, CR 603.10a), not the owner.
- "that player"/"they" of a trigger is someone as of the event (CR 603.2): `Players.EventPlayer` where the event is about that
  player, `Players.EventController` where it names them only through an object ("a spell an opponent controls", ward); "its
  controller" stays `ControllerOf`, whoever it is later.
- An X only some colours may pay is generic mana of its own, `ManaSymbol.GenericOf(colors)` (CR 107.4b): count with
  `ManaCost.genericMana`, show with `ManaCost.shown()`.
- `And` filter order matters for equality: "another" (`Not(Is(Self))`) first, status words (attacking, tapped) before the
  type, then power, then control. Copy the order from the nearest test.
- A tap or sacrifice cost "an untapped creature you control" = `CostObjects.Choose(creature, n)`: control and untapped are
  implicit, not in the filter; a source tapped by the same cost's {T} can't also be the tapped creature (`tappedByCost`).
- Ability words: `abilityWord = "<word>"` on the static, spell or triggered ability; a condition on a trigger is
  `interveningIf` ("if you control ..."), a "while" on an attack trigger is `triggersOnlyIf`. A spell's own ability-word
  paragraph ("<Word> — If ..., X.") is a second spell ability with that `abilityWord` (the engine merges a spell's spell
  abilities); "deals N instead if ..." is one `Step.If`. "target <subtype>" slots are named after the subtype.
- "you may <a choice you make>" (put counters on a creature you control) = `Choose` zero-or-one, not `May` + `Choose`;
  when another player makes the choice ("you may have target opponent sacrifice") it stays `May` (CR 608.2d).
- "you may look ... If you do, ..." is one `Step.May`: a `Step.Pay(steps = [LookAt])` never counts as done.
- A delayed "return the exiled card" made by the ability that exiled it reads `Bound("exiled")` (the source may be gone).
  Steps on what an until-leaves return brings back are `Effect.Move.whenReturned` (bound `returned`, CR 400.7, 610.3).
- "If [condition settled at cast: main phase, kicked, paid], [targeted effect]": those target slots
  are `onlyIf` (CR 601.2c). In "If kicked, ... instead", a slot only one version names is `onlyIf` that version (kicked or
  not); one both name stays unconditional. "Kicker {A} and/or {B}" is two kicker costs, "kicked twice" `Paid(times = 2)`.
  "(its|this spell's) <keyword> cost was paid" = `Condition.Paid(kind, Self)` for any keyword (`KeywordKind.byId`); not
  madness or miracle, cast by their own trigger's `Effect.Cast`, which records no keyword.
- "deals damage equal to N ... and you gain that much life" binds `DealDamage.amountBind` (the amount told, before
  prevention and replacement, CR 608.2h); `DealDamage.bind` is the damage actually dealt ("the damage dealt this way").
- "<player> skips their next <step> step" = `ApplyMechanics(SkipStep, Players(p), Indefinitely, uses = 1)`; each skip
  uses up the oldest such effect (CR 614.10a).
- Type-setting (CR 205.1a-b): "becomes a ... creature" replaces card types; "artifact creature", "still a <type>" and "in
  addition to its other types" keep all prior types and subtypes; "[creature type] artifact creature" replaces creature
  types only (`replaceSubtypes` is per kind), also beside "still a land"; a copy exception "it's a ... creature" sets types.
- "other target"/"another target X card" after an earlier target in the same zone is `distinctFrom` that slot, even with a
  different filter (CR 115.3), not `Not(Is(Self))`; "any other target" with no object target before it is other than this
  object. A condition judged "as you cast" is `Condition.AsCast` (copies aren't cast); a spell's own cost reduction may
  read its cast choices. "deals damage to each <players> equal to <... that player ...>" = `ForEach(Each.Players(...),
  "player", together = true)` with the amount's event player `Bound("player")`.
- Replacements: "dealt damage this way would die this turn, exile it instead" covers only objects actually dealt damage
  (prevented damage isn't dealt, CR 615.1a): any "a creature dealt damage this way" is `DealDamage.postBind`, never
  `Objects.Target`; "if you would pay life" is `EventPattern.PayLife` with a
  `Replacement.condition`, payability stays CR 119.4; mana multipliers are a `Replacement` on `Tap(forMana = true)`.
- "mana spent to activate this ability" = `Value.ManaSpent(of = Objects.ThisAbility)`; "as though it were mana of any
  color" = `MayPlay.manaAsAnyColorOnly` (can't pay {C}), "of any type" `manaAsAnyColor` (CR 106.1b); "mana from a X"
  judges the source as it made the mana (CR 106.3). "play one of those cards" = `MayPlay(total = 1)`.
- A target "of an opponent's choice" is `TargetSlot.chosenBy`; "the next N damage ... is dealt to X instead" is
  `Effect.PreventDamage.redirectTo` (a redirection, so unpreventable damage moves too, CR 614.9).
- Damage triggers pick `EventPattern.Damage.per` (CR 603.2c): `Recipient` for "X is dealt damage", `Source` for "X deals
  [combat] damage" with no recipient, default `SourceAndRecipient` for "a source deals damage to Y".
- "each other player" / "for each other player" is every player but you (`PlayerFilter.Not(You)`), never "opponent":
  teammates are other players but not opponents (CR 102.3). "Two or more creatures died" and "for each creature that
  died this turn" count objects (`Measure.Objects`), not events: one zone change of several objects is one event, so
  `Measure.Events` fits only "if ... this turn" conditions (CR 700.4).
- "you cast it [from your hand]" = `Condition.CastFrom(zone, of, by = You[, owner = You])` (CR 601.2a; "your hand" is a
  card you own, CR 400.3); a passive "it was cast" leaves both null. Cast events and statics: "from your hand"
  `Filters.castFromOwn(spell)`, "anywhere other than your (their) hand" `Filters.notFromOwnHand(owner)`.
- "secretly choose A, B, or C" = `Step.Choose(..., secret = true)` (the engine keeps who knows it); "Reveal the <choice>
  you chose" is a cost, `CostPart.RevealChoice`, unpayable without a choice.
- A battle (Siege) test card is built with `OracleCard(name, cost, type, text, defense = "5")`: `card()` has no defense.
  `OracleCard` takes power and toughness separately: a "4/4" passed as power leaves toughness 0 (`inventFaces` refuses it).
- "you may pay {X}. If you do, ... X ..." keeps `Pay(Mana {X})` with X chosen as it is paid (CR 107.3f), X life, lands or
  cards too; in a trigger, X is the earlier cost's only when that cost had an X (`Sentences.choosesX`, CR 107.3m).
  "search your library and/or graveyard" = `Effect.Search(zonesChosen = true)` (the engine asks `ChooseOption` first, shuffles only a
  searched library). "When you do, if ..." puts the same If on the reflexive trigger (CR 603.4).
- "If that creature/it was a <noun>" in a leaves-the-battlefield trigger, or after returning a target to hand or library,
  reads last known information (`EventObject(Before)`, CR 603.10a, 608.2h); "If it was a <... card>" stays the card.
- "of the chosen type" is a card type when the card says "choose a card type", else a creature type. "If it doesn't, ..."
  after an If is its otherwise; "If ..., sacrifice it at the next end step" checks the condition on resolution, outside
  the delayed trigger.
- A token defined only by reminder text ("Create a X token. (It's a 2/2 ... with \"...\")") = `Sentences.reminderTokens`.
- An imperative "Sacrifice it/this/the token" = `Effect.Sacrifice(by = Players.You)` (only what you control, CR 701.21a);
  `by = null` = each permanent's own controller ("its controller sacrifices it", objects a player chose).
- A spell's static ability that sets up a delayed trigger (dash, blitz, "if you cast it any time a sorcery couldn't have
  been cast ... sacrifices it") is `Mechanic.DelayedTriggerAsEnters`, made as the permanent enters (CR 608.3g), never a
  trigger of the permanent (it would be lost with its abilities). "life lost this way" binds the LoseLife before it.
- "during their last turn" = `PlayerFilter.LastTurn(event)` (CR 800.4i): with 3+ players a player's last turn can be
  older than the game's previous turn (`GameState.logNeededFrom`). Attacks on a battle: the protector is the defending
  player (CR 506.2; `Battles.defender`, `ObjectFilter.ProtectedBy`).
- "up to one target X, up to one target player, and/or ..." = min-0 slots and one `DealDamage` with `Recipients(objects =
  Union, players)`. "If a <kind> card was milled this way" = any milled card of that kind, wherever it went (CR 701.17c).
- A joint loop creates everything at once, so another player who does a keyword action several times is `Step.Repeat(count,
  ForEach(player, together, one action))`. A later paragraph naming what an earlier one did reads with it (`afterParagraphs`).
- "Search ... for any number of cards with the same name" is `Effect.Search.min` 0, "for all cards" `min` null: as many as can be found.
- "Choose a number between A and B." binds `thatMuch = Bound("number")`; "During that turn, X." after an extra turn =
  mark the turn (`markExtraTurn`) + `Duration.DuringTurn(mark)`, not a delayed upkeep trigger. "it's night/day" are
  `Condition.IsNight/IsDay`; daybound/nightbound are plain keywords (the engine runs day/night). "If your life total would
  be reduced to N or less" is `EventPattern.LifeTotalReduced`, judged once per event however many sources deal damage.
  Lifelink gains are one life-gain event per source (its damage to all recipients summed), combat or not, so "whenever
  you gain life" triggers and "if you would gain life" replacements apply per source (CR 120.3f, 702.15b, 119.10).
- Die rolls: a results table ("N—M | ...") after "roll a dN" is read by `Sentences.dieResults` into the rolling ability,
  each row `If(Compare(Bound("roll"), ...))`; "You may roll again." wraps roll and table in `Step.RepeatWhile` (CR 706.3c).
- "Those creatures don't untap during their controllers' next untap steps" of a group: `ThroughNextStep(ControllerOf(group))`;
  the engine splits it into one effect per object, each ending at its own controller's step (CR 611.2, 502.3). A group the text
  fixes is named first (`Step.Bind`, then `Bound`); `Objects.Each` there is a rule about whatever fits then, later arrivals too (CR 611.2c).
- "Choose one. If this spell was kicked, choose any number instead." = modes with `maxIfCount` + `upToMaxIf`; "Choose one
  that hasn't been chosen this turn" = `Modes.onlyUnchosenThisTurn`. "You may draw. If you do, discard" = `Step.Pay(steps,
  payer)` with no cost. "the first time each turn" = `Trigger.On(..., nthThisTurn = 1)`.
- A cost "Remove all <kind> counters from this" = `CostPart.RemoveCounters(bind = "removed")`, its "that much" =
  `Value.Bound("removed")`. "Sacrifice N <plural>" binds `sacrificed` for a later "for each ... sacrificed this way".
- "you and <player> each <verb>" is one `ForEach` over `Players.Each(Or(You, Is(<player>)))` (CR 608.2f), not two steps;
  "each opponent <verb>s ..." over a bound set is `ForEach(together)` with `Players.Bound`, never `Players.Affected`.
- "that combat" = `Effect.ExtraCombat(mark = name)` + `CreateDelayedTrigger(inPhase = name)` / `Duration.DuringPhase(name)`.
- A `modify` hook in a rule file returns a new list, never `steps` itself (the caller clears it first).
- "You can't choose X as this spell's target as you cast it" = `Mechanic.CantChooseAsTarget` (`TargetSlot.notChosen`). A
  cost-change wording about spells that target this creature carries `Category(Spell)`: the engine applies cost filters to
  abilities too, so without it an ability targeting the creature is taxed as well.
- "they can't phase in" = `ApplyMechanics([Mechanic.CantPhaseIn], Bound("phased"), duration)` after a `PhaseOut` that binds
  `phased`; attached Auras and Equipment phase with their permanent (CR 702.26g). "That player puts that card onto the
  battlefield, then shuffles the rest" after a reveal-until reads the permanent's controller; "If you search your library
  this way, shuffle." after a "You may search" sentence joins that May.
- An ability another object grants reads that object's choices first (the `$memory-of` name in the granted ability's
  names); test a grant with a granter whose choice differs from the creature's own. Protection "from the chosen name/color"
  granted by another permanent judges damage with the granter's names, like targeting and blocking.
- "enchanted/equipped X" beside or instead of a bare noun (indefinite: "an enchanted creature", "enchanted creatures or
  artifacts") is any X with an Aura/Equipment attached; "this creature or enchanted creature" stays definite. A
  host that left yields its last-known attachments (`Objects.AttachmentsOf`). "Each X's host choice" for several Auras =
  `ForEach(together = true)` of a `Choose` over `AttachableBy(Bound(aura))` + `Move(attachedTo = ...)`.
- A choice of what to attach, or of what to attach it to, is always filtered: `ObjectFilter.AttachableTo(hosts)`,
  `ObjectFilter.AttachableBy(attachment)`, `PlayerFilter.AttachableBy` (`Sentences.attachableTo`, `attachableBy`; CR 701.3b).
- An activation cost's {X} that the text defines ("X is the ...") is `CostPart.Mana.x`, never announced (CR 107.3c).
- Devotion: "your devotion to X" is `Value.DevotionTo`; a permanent that raises it is `Mechanic.DevotionIncrease`, read
  from the abilities after layer 3 (`Board.devotionAbilities`, CR 700.5a). A mana ability whose amount names a colour
  chosen by its own `Choose(Color)` step is `Mana.perChosenColor`. The cube check refuses a `Compare` of a `Count`:
  use `Exists` ("cards in a single graveyard").
- Subtype-aware wordings ("a <subtype> planeswalker") read only subtypes the parser knows: an invented subtype leaves the
  sentence unread, so a test card uses a real one.
- Untargeted "a/another <noun>" as the object of an instruction ("deal 2 damage to another creature you control",
  "another creature you control gets +2/+2") = `Choose` one as it resolves + `Bound("chosen")`, never `Each` (CR 608.2d).
- A leading modifier before an or-list of types (a colour, tapped/untapped, token/nontoken, snow, colorless,
  attacking/blocking, legendary/nonlegendary, a subtype such as "Adventure") applies to every alternative of the list,
  card types and subtypes mixed or plural too ("attacking creature or Vehicle", CR 205.4e); one with its own article
  ("or a Vehicle") stands alone.
- "Choose <card type> or <card type>. ... of the chosen type" = `Type(Chosen("type"))`, not a subtype (CR 205.2a); "As
  this enters, choose <card type list>" is `Choice.CardType`, never an object choice.
- In a filter's number ("with mana value less than or equal to its power") "its" is `Objects.Tested`; `Value.AsResolved`
  inside an `ApplyMechanics` mechanic or its affected filter is fixed as the effect is created, while the filter stays a
  rule judged as the turn goes on (CR 611.2c). "Cast it without paying its mana cost" with no
  zone named = `AlternativeCost(Cost(empty), withoutPaying = true)` over `WasCast()`.
- Adventure cards parse per face; "a creature spell that has an Adventure" = `ObjectFilter.HasAdventure`. "Your commander"
  = `ObjectFilter.CommanderOf(You)` (matches nothing: no commanders).
- "You may <cost> rather than pay ~'s crew/equip/... cost" = `Mechanic.AbilityAlternativeCost(AbilityOf(source = Is(Self),
  keyword), cost)`. "N damage to A and M damage to B" is one `DealDamage` with `also` (CR 608.2f). "[A] unless [player] has
  ~ deal N damage to them" = `Choice.Option("damage", ...)` + `If(Chose)`.
- After a sentence with one object target, "its power", "if it has/was ..." is that target's (`itsOfTheTargetBefore`), and
  "if it was kicked/cast" too (`howTheTargetBeforeWasCast`), unread where it may be this object's own (CR 608.2c).
- "Instead of putting it into your graveyard" about a discard = `EventPattern.Discard.to = Graveyard`; "instead of putting
  it anywhere else" leaves it null and still applies after another replacement (CR 616.1f).
- In a spell or a noncreature permanent's ability, "Other ..." after an instruction on a group is other than that group as
  it was before the instruction: the group is bound first (`Sentences.otherThanTheGroupBefore`, CR 608.2c), and a group a
  later "those"/"they" names is bound the same way (`Sentences.namingTheGroupOnce`). Never repeat the group's filter.
  After an instruction on targets, a spell's "other"/"another target" (a later paragraph or mode included) is other than
  all those targets: `Sentences.otherInSpell` does it for every effect, so a new effect needs no line of its own.
- "... instead of one" after a condition changes the step before it (a `<set>Modify` rule). "Discard your hand" names its
  cards (`Effect.Discard.objects`): the count beside it isn't used. A graveyard cost names no owner: only the payer's cards
  are offered; a "tap two untapped X" cost likewise needs no untapped filter.
- "This combat" = `Condition.HappenedThisCombat` (creatures that died or left combat count); "the name of a card revealed
  this way" = `Choice.CardName.from`.
- "If you would create a token" = `OwnedBy(You)` (the creator owns it, CR 111.2); "would be created under your control" =
  `ControlledBy(You)`. "The exiled cards" on either face of a double-faced card are linked to the exile on the other
  (`OracleParser.rememberLinkedExiles`, CR 607.1b).
- "If <condition>, instead only ..." replaces the whole sentence before it; "you may ... instead" keeps the old instruction
  when declined (CR 608.2c).
- "Can't be activated" without "unless they're mana abilities" stops mana abilities too (CR 605.1a). "A permanent is put into
  a graveyard" is from the battlefield; "a spell you control is put into a graveyard" isn't, and stays unread.
- A set's `<set>Effect`/`<set>Modify` hook sees "You may pay X. If you do, ..." as one merged sentence: keep a rule's groups
  free of "." and of a leading If/When, or it swallows the payment (CR 118.12).
- "Each player [chooses], then all at once" (CR 101.4) = `Step.ForEach(Each.Players(...), "player", together = true, steps =
  [Choose(chooser = Bound("player")), Do(...)])`: every choice first, then one event. A vote = `Step.Vote` + `Objects.MostVotes`.
- "Until <event>" on an exile = `Effect.Move.untilEvent` (CR 610.3). "Just beneath the top N cards" = `Destination.beneathTop`.
- An enchant ability may name a zone other than the battlefield (`StateBasedActions.enchantedZones`).
- A wording that reads the order of a graveyard ("the top creature card of your graveyard") uses `Objects.TopOfGraveyard`;
  a new selector of that kind must also be known to protocol's `GraveyardOrder`, or games never ask for the order (CR 404.3).
- "Those permanents" of a "whenever you cast a spell that targets ..." trigger = `EventObject(Targeted)`, never `TargetedBy`:
  the spell may be countered first. A copy of something that died is `EventObject(Before)` (`Sentences.copiedAsItDied`).
- "If that X is Y, it deals/gets ... instead": every rule that sets "it" goes through `Sentences.insteadText`, a new one too,
  or "it" names X instead of the source. Moving a card between zones as a cost ("put a card an opponent owns from exile into
  that player's graveyard") = `CostPart.PutIntoGraveyard`. "Can't play lands" = `CantPlayLands(asPlayed = true)`, which
  judges the face played; "land cards" judges the card.
- Before adding or widening a rule on "that creature", "it" or "attach this ...", grep the older rules that read the same words
  and run their test classes: the new rule can take over another set's sentence and point at the trigger's object. "That
  creature" is the one an earlier step put there or manifested (`Sentences.putThere`), else the target, else the event's (CR 608.2c).
- A sentence after a delayed trigger ("When you do, ...", "That creature gains ...") belongs inside that trigger (CR 603.7a, 603.12);
  one that names a target of its own belongs to the spell (`Sentences.delayedAndAfter`).
- "For each X, <something about it>" ("its controller", "that creature", "it") is done once per object, by its last controller when it
  is gone (`Sentences.eachOnItsOwn`), never shortened to "count times": that is right only when the words don't speak of the object.
- A rule widened for one sentence also reads it inside "for each", "if" and "when": the full run only lists newly read held-out cards,
  so read those models each time; no test guards them.
- A keyword's quality (one landwalk, one protection, hexproof from one thing) is part of the filter: `Filters.hasKeyword(keyword)`,
  never `HasKeyword(keyword.kind)` alone. "Protection from each color" is one ability per color (CR 702.16h), so losing one leaves the rest.
- X in any trigger on casting, entering or cycling this object is the spell's own X (`CastX(Self)`, `Sentences.readsTheSpellsX`), not an
  announced one. "The rest" is what the earlier sentences saw less what they picked: a rule that finds or reveals sets `context.seen` and `picked`.
- In an Equipment's or Aura's ability, "it"/"its" after an instruction naming only the equipped or enchanted creature is that creature
  (`Sentences.attachedNamed`, CR 608.2c); "[A], then [B] if C" asks C about B alone (`M13.THEN_ONE_IF`).
- A widened rule may also get half a sentence from the "[A] and [B]." splitter: a clause read without a duration must be a
  sentence of its own; a leading "Until ...," is put on every part (`lastingAsLongAsTheRest`, CR 611.2a).
- "that player or that planeswalker's controller" is one `Players.Each(Or(Is(Target), Is(ControllerOf(Target))))`, also as a chooser.
- "The exiled card(s)"/"cards exiled with this" stays a bare `Objects.Remembered("exiled")`: the engine reads only those still
  in exile (CR 607.2a, 400.7), so a rule wraps nothing in `InZone(Exile)` except "same name as" (`Sentences.sameNameAsStillExiled`).
- "Lose K and can't have or gain K" = `Mechanic.CantHaveAbility`; an effect that would add K then is without it for good (CR 113.11).
- "Starting with you, each player [makes several choices]" = `Step.ForEach` of players with `startingWith`, not `together`,
  holding only `Choose` steps (`DefinitionChecks` allows just that); a name bound in it then holds every player's objects.
- "If a source/creature would deal damage ..., prevent that damage and [effect]": `Prevention.perSource` (once for each source);
  "If damage would be dealt ..." stays once per event. A shield's "If damage is prevented this way": `PreventDamage.additional`.
- `InZone(Graveyard)` matches cards, never tokens: "if that [permanent] is put into a graveyard this way" is
  `Effect.Destroy(preBind, arrivedOnly = true)` and a count of that name. "Return each card put into a graveyard this way" does
  mean cards: `Where(Bound, InZone(Graveyard))`.
- An ability lent by another object (borrowed, granted, gained as an effect resolved) stays its keyword's and says the whole keyword
  line: ask `View.keywordOf` and `Texts.lent`, never the ability's own keyword field; costs paid for the object don't count
  for it (`GrantedMemory.fromAnother`, CR 607.5).

## Engine scenarios
- All setup (`battlefield`, `hand`, `library`, `life`, `turn`, `attach`, `effect`, `put`) comes before the first move;
  afterwards only `move(name, zone)`, which fires no triggers: kill a creature with a damage spell to see a dies trigger.
  Face-down in exile: `put(alice, listOf(x), Zone.Exile, faceDown = true)`; another player's permanent: `effect(carol,
  Mechanic.ControlledBy(Players.You), on = listOf(x), duration = Duration.Indefinitely)`; it is summoning sick for its new
  controller (its `controlSince`): a second `effect(... GainAbilities(listOf(Keyword.Haste)) ...)` lets it attack.
- `turn(step = Upkeep)` or `turn(step = End)` fires none of that step's triggers: start in `PrecombatMain` and
  `advanceTo(Upkeep, turn = n)` / `advanceTo(TurnStep.End)`. "In your opening hand": `table(cards(...))` + `startGame`. Going past
  turn 1 needs a library for each player who draws (an empty library loses the game).
- Opponent's turn: `turn(number = 2, active = bob)`, or `priority = alice` to act in it. After any resolution the active
  player gets priority (CR 117.3b): on your turn `alice.passes()` before the opponent acts; with 3 players priority then
  goes in turn order from the active player (bob active: carol, then alice). `Engine.options(state, p.id)` is empty
  without priority: to act in another player's step, `while (state.priority.holder != carol.id) passPriority()` first.
- `casts(...)` answers targets in slot order, `modes`, `x`, `kicked` (0 declines; without it a kicker card stops at a May
  and later expectations can pass vacuously: assert the spell resolved), `option` ("A or B" costs), `choosing` (cost
  objects), `paying` ("name#1" = the second land of that name). Leftover decisions stay open for `answer(...)`.
  `kicked = 2` answers both Mays of a two-kicker card; to kick only one, answer the Mays by hand. With `kicked` and no
  targets `Decision.Targets` stays open and shows only the slots of the version cast (CR 702.33g): check its `slot`. Several "up to one"
  slots: `while (pending is Decision.Targets) answer(Answer.Targets(emptyList()))`, then pay.
- Blocks by several same-named creatures: `perform(Input.DeclareBlockers(id, listOf(Block(card(x), card(y, 1)), ...)))`; a name alone
  means the first. Which of several "you may pay" triggers is asked: `Decision.May.text`.
- `battlefield(x, sick = true)` counts from the turn set so far: `turn(...)` first.
- Casting never throws for missing mana, and `Engine.options` lists unaffordable activations: test "can't pay" with
  `decision<Decision.ManaPayment>().suggestion` empty. A spell
  with no legal target throws `IllegalArgumentException`, as does casting without permission, a failed activation
  condition, or a cost with no object to sacrifice or discard; the refused cast or activation can leave its `Targets` or
  `ManaPayment` open, so test one refusal per scenario, as its last move. A cost reduction shows in the lands tapped after the cast. Casting for a cost without X answers X = 0 by
  itself (CR 107.3b): no `x`. Test a target limit through `decision<Decision.Targets>().max`, not by over-supplying targets.
- Auto-answers: a cast's or a trigger's lone legal target (a trigger's May is then pending: `playOut(picks)`), a lone
  sacrifice or discard choice, a scry of a one-card library and a cast with one possible payment ask nothing; add a
  second option to test the decision. An activated ability's targets and a trigger's "up to one" slot are asked even
  with one option: `Answer.Targets(decision<Decision.Targets>().options)`. An "up to N" slot with no legal target asks
  nothing and `casts(target = x)` drops an illegal x silently: test a filter with a legal card beside it. A lone target
  that may or may not be auto-picked: `(pending as? Decision.Targets)?.let { answer(...) }`. A search filter: check
  `assertFails { chooses(<not allowed>) }` before the right choice.
  A `Choice.Objects` with fewer cards available than its minimum takes them all without asking (CR 609.3).
  Searches always ask `chooses(...)`. A "library and/or graveyard" search first asks `ChooseOption` with lowercase labels: `playOut(..., options = listOf("graveyard"))`. An optional "you may pay" asks `YesNo`, then `ManaPayment` even for one land.
- A trigger with targets or a "may": `resolveAll()` after the cast, then `Answer.Targets`, `allPass()`, then
  `Answer.YesNo`; an empty optional slot is `Answer.Targets(emptyList())`. `resolve()` resolves one item, to act before a
  trigger resolves. Modes of a triggered ability with no legal target are unavailable (CR 700.2b). Two triggers at once
  ask `Decision.OrderTriggers` before any target, even when one will have no legal target (CR 603.3b, 603.3d).
  Casting several chosen cards asks "Order to cast" (`chooses(a, b)` again); several copies ask "Choose the next card" with
  ids no name shows: answer `ChooseObjects` with `options.first()`. Answering a cast's `Targets` or `Division` by hand leaves its `ManaPayment` open: finish with `playOut()`. Which ways a card can be
  cast now (free casts, permissions): `Engine.options(state, p.id).filterIsInstance<Input.Cast>()` lists payable ones.
- `activates(name, ability = i)` counts activated abilities only, mana abilities included, from 0 (a planeswalker's
  loyalty abilities in printed order). A planeswalker needs `battlefield(x, counters = listOf(CounterKind.Loyalty to n))`;
  a loyalty expectation is `name.counters(CounterKind.Loyalty)` (`.loyalty` is null on the battlefield view);
  a 0/0 X creature needs +1/+1 counters; a tap ability can't be activated twice a turn.
  Crew: `activates(vehicle, ability = <crew>, choosing = listOf(...))`, then `resolve()` puts a "becomes crewed" trigger
  on the Stack; reconfigure is #0 (attach, target) and #1 (unattach). A +1/+1 counter at setup makes a creature modified.
- An "exile any number of <color> cards" additional cost asks `ChooseObjects` even with none (`alice.chooses()`, then the
  `ManaPayment` suggestion); a one-of additional cost is a `ChooseOption` ("Tap", "Pay {1}").
- Combat with a trampler or several blockers needs `divideAsSuggested()` once `pending is Decision.Divide` (pass until
  then); trample excess is power minus blocker toughness. An unblockable attacker skips the declare-blockers step.
  Attack after `advanceTo(TurnStep.DeclareAttackers)`; check "can't block" with `assertFailsWith` on `blocks`. A defender
  with no creatures gets no blockers decision (don't call `blocks`). "Assign as though it weren't blocked" asks
  `Decision.Divide` with blocker and player in `among`: all to one, a split throws (CR 510.1c).
- Names: `name.zone` needs a unique name; a card in several zones (a token copy sharing a name) is ambiguous. Library
  fillers are basic lands (only the five basic land types have test cards). Tokens are named "<Subtype> Token". A copied permanent keeps
  its own name in `battlefield.names`: read its characteristics instead.
- Several players: "any opponent may" asks `decision<Decision.May>().player` in turn order; a pile split asks the
  separator `ChooseObjects`, then the chooser `Answer.Option("first"/"second")`; several copies of a spell are ordered by
  their controller (`ChooseObjects`).
- Several defenders: `perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(a), TargetRef.Player(bob.id)), ...)))`;
  `attach(curse, "bob")` attaches to a player; at a planeswalker `TargetRef.Object(card(pw, owner = bob))`, then answer
  an attack tax's `ManaPayment`. "Each opponent sacrifices ... of their choice": `playOut(<name>)` answers each pick. Random results: `random({ _ -> Answer.RandomObjects(listOf(card(x))) })`,
  `random(Answer.CoinFlip(true))` (heads; an uncalled heads/tails flip is won by nobody, CR 705.2).
- A card with several ways to cast it (two flashback permissions): `casts(card, way = Engine.options(...).way)`;
  `castsOf(player, name)` lists another player's ways. Pick a printed permission by `(way.permission?.ability as?
  AbilityOrigin.Printed)?.index`; one granted by another card has `way.alternative is AbilityOrigin.FromAbility`.
- "A source of your choice" may be a spell: `alice.chooses(spell)`. A damage source: `log mentions "<Name> dealt N
  damage"`. Two same-named permanents: `card(name, 0/1)`. An exile-from-graveyard cost is chosen after the mana
  payment: `activates`, then `playOut()`, not `choosing`. Flash over your own spell: `casts(a)`, then `casts(b)`.
- Set support files hold shared drivers (`resolveAll`, `playOut`, `ownAlternative` for an alternative cost); import the
  one `helpers.md` lists under "Shared scenario drivers" (its package, file and line) rather than copying it.
- Counters: proliferate is `decision<Decision.Targets>()` with slot "proliferate" (asks nothing when nothing has a
  counter); player counters at setup `bob.counters(CounterKind.Poison, 3)`; named kinds `CounterKind.Named("oil")`. A
  trigger's `Modes` decision is asked even when only one mode is available.
  A Saga chapter with targets after `loreChapter`: `while (pending !is Decision.Targets) resolve()`.
- First or double strike: `hits(...)` stops after the first damage step, `advanceTo(TurnStep.EndOfCombat)` for the
  second. A spell's divided amount has no suggestion: `answer(Answer.Division(listOf(Share(target(a), 2), ...)))`.
- Objects that left are judged by last known information: a token "copy of it" copies the last known copiable values (a
  clone copies what it copied, CR 707.2); events and this-turn history read a gone object as it last was, controller and
  marks included, and an entered object as it entered (face down stays face down, CR 608.2h, 603.4); a copy of nothing (no
  object, no last known information) creates no token (CR 609.3). A rule about a spell or permanent that may have left
  ("can't be copied") is kept in `ObjectSnapshot` and asked with `Board.hasMechanic`. "For as long as" durations never read it: they end when
  the object leaves (CR 611.2b). Test with 3 players and a control change (setup's `effect(... ControlledBy ...)`, above).
- Damage results (life loss, infect/toxic poison, wither and infect -1/-1 counters) go through `Actions.loseLife` and
  `Actions.putCounters` with the source's controller as giver, so replacements apply (CR 120.3, 614.1a); a replacement
  that multiplies or raises an amount touches only the part of the event it names.
- Costs: each object pays one sacrifice/exile/discard/return part and one tap part only, and an activation with no
  distinct assignment isn't offered (CR 601.2h, 602.2b): test multi-material costs with a creature of two types.
- Target-group limits (single graveyard, same controller, sharing, different) are one check for spells, activated and
  triggered abilities, copies and changed targets; a trigger with no legal group is removed (CR 603.3d). A divided
  amount caps its slot's targets at the amount (CR 601.2d); zero targets for "up to" stays legal (CR 115.6). Test them on a
  trigger too. A per-player slot ("for each opponent, ... target permanent that player controls") skips a player with
  nothing to target while another has one, on spells and abilities alike (CR 601.2c). A mark is read with
  `state.obj(card(x))?.marks?.contains(ObjectMark.Suspected)`.
- A step that runs without priority (untap-step choices, end-step triggers): loop `resolve()` while `pending == null`.
  After answering a resolving trigger, `while (state.stack.isNotEmpty() && pending == null) allPass()`: a plain `allPass()`
  on an empty Stack moves to the next step. Same-kind replacements ask `Decision.ChooseReplacement` (`Answer.Replacement(i)`).
  Die results: `random(Answer.DieRolls(listOf(n)))` before the move, one value per die; a `Step.Choose(atRandom = true)`
  takes the same answer (no die event); for a `Choice.Number` `DieRolls(listOf(k))` is the k-th number of the range. Players picked at random take it too, one value
  per pick in turn order. `playOut` doesn't answer `Decision.ChooseCardType` (`Answer.CardTypeChoice`);
  `Answer.SubtypeChoice`, `Answer.ColorChoice` likewise by hand. Untargeted "distribute N counters among" asks
  `Decision.Divide`: `playOut` takes the suggestion, answer by hand for another split. A player who lost takes their cards
  out of the game (CR 800.4a).
- A refused mode of a `Decision.Modes` leaves it open: test it with `decision<Decision.Modes>().options[i].available`, not
  `assertFails`. "Pay any amount of {R}" asks `decision<Decision.ChooseNumber>()`: `answer(Answer.Number(n))`, `paySuggested()`.
- Day/night turns with `change(Change.GameStatusChanged(GameStatus.DayNight(night = true), GameStatus.DayNight(night =
  false)))` + `settle()`; it stays day into the next turn when the active player casts a spell (CR 732.2a). A refused X
  answer leaves `Decision.Announce` open (check `.min`); "pay ... any number of times" is `Answer.Number(n)`, then pay.
- Battles: with 3 players a Siege asks `ChoosePlayer` (its protector) on cast or at the first `passPriority()`; `settle()`
  leaves no priority holder, so in combat scenarios skip it. "One or more ... deal combat damage to a player or battle"
  batches, and counts "first time each turn", per player or per battle (`Triggers.batchKey`, CR 603.2c, 310.6).
- Removing counters of no named kind asks the remover which, one `ChooseOption` per counter (`Actions.removeChosenCounters`,
  CR 608.2d, 118.3), for effects and costs alike (a cast's cost: before paying, `Question.CounterPick`); "remove N counters from among creatures" is answered by
  `activates(card, choosing = listOf(...))`.
- `paying = listOf("<source>:G")` picks a source and colour, granted mana abilities included; an ability on the Stack as a
  target: `state.stack.first { state.stackItems[it]?.source == card(name) }`.
- Keywords: `x hasKeyword Keyword.Flying.kind` / `lacksKeyword`; a token id is wrapped with `CardRef(id, label)`;
  subtypes via `x.view.characteristics!!.hasSubtype(Subtype("Elf"))`; damage via `x.view.obj?.damage`.
- A scry or optional payment inside a resolving spell can leave a decision open before triggers (scry: `Answer.Objects(
  emptyList())`); a mana ability with a colour choice asks colour and payment in either order: answer what is pending.
- A transformed or disturbed permanent from the start: `battlefield(card)` + `backFaceUp(card)` (+ `attach` for an Aura
  face); a back face cast from the graveyard is a plain `casts(front, ...)`. Cast/play events name the card before it
  moved (cast from exile still matches what was remembered there). In exile `Engine.options` offers a creature only at
  sorcery timing: test "who may play it" with an instant.
- An Adventure face: `casts("Face", way = CastWay(face = 1))`; a player target needs `target = "bob"` even with one
  opponent. Saga chapter II after I: `loreChapter(saga, n)`, then `advanceTo(PrecombatMain, turn = 5)`. A read ahead
  Saga's chapter is `answers(Answer.Number(n))` after the first `allPass()`.
- A `ForEach` whose only step is `DealDamage` is one damage event (CR 608.2f); a `ForEach` that casts copies asks the
  controller the order one at a time: answer with `alice.chooses(name)`.
- Player names in `target(...)`/`defender =` are lowercase ("carol"); `card(x)` inside `expect {}` is a
  CardRef. `battlefield(...)` doesn't apply "enters with N counters": pass `counters =` (it applies to every card of
  that call: give the one card its own call). Coin flips: `scenario(seed = n)`.
- "Put onto the battlefield tapped and attacking" (or a token "that's attacking") asks its controller `Decision.Targets`
  slot "attacking", once per object, when several players, planeswalkers or battles could be attacked (CR 508.4). A mana
  ability's choice of objects counting its mana is asked on activation.
- Engine facts: a search for N plain cards in a hidden zone finds min(N, available) (CR 701.23d), so give the library
  more cards when the test needs the choice; a spell's second paragraph read as another `Ability.Spell` is one spell, so
  with its target gone none of it happens (CR 608.2b); entering replacements a static grants on the battlefield (riot)
  apply as a card enters (CR 614.12); tokens and spell copies enter by a path of their own (`Actions.prepareTokens`,
  `modifyTokenEntering`), so test a new entering rule with a token too (CR 701.7b); tokens still ignore "as enters" choices; a cost or effect moving a library card makes an ability no mana ability
  (CR 605.1a); an "instead" replacement of one card in a multi-card move replaces only that card (CR 614.6); a resolving
  instant that moves itself stays there, not in the graveyard (CR 608.2n); a card cast out of an until-leaves exile is a
  new object, so the exiler leaving returns nothing (CR 400.7); a stolen spell's permanent is its new controller's while
  `CastFacts.caster` stays (CR 110.2b); an Equipment that becomes a land falls off (CR 704.5n).
- `castsWithoutCosts` skips target legality and doesn't use up "the next spell" effects: test those with `casts(name)` and
  `decision<Decision.Targets>().options`. Castability: `Engine.options(state, id).filterIsInstance<Input.Cast>()` (`casts`
  starts even an unaffordable cast); activatability: `.any { it is Input.Activate && it.source == card(x) }` while that
  player holds priority (assert the controller's is listed, or the test is vacuous). `paying = listOf("Island")` may pick
  another player's Island.
- Reveal as drawn (miracle, "reveal the first card you draw") = `Mechanic.RevealFirstDraw` + a linked `Reveal(thisWay =
  true)` trigger (CR 607.2h): `Actions.draw` asks `ChooseObjects` of the card still in the library (`chooses(name)`).
  Mandatory or on your own turns only: its two flags. A card drawn while a spell is cast or an ability activated stays face
  down until then (CR 121.8, `Act.underway`): whatever pays costs in an `Act` of its own passes `underway` on.
- Targets that depend on each other (a later slot's filter names an earlier slot's target) are offered only where they fit
  together, for spells, abilities, modes and new targets (`action/LaterTargets.kt`); no card needs code of its own.
- What a cost takes is asked after the payment's mana abilities only when one may bring more of it (`casting/AfterMana.kt`).

- Effects that change how a dying object triggers (one that stops it, one that makes it trigger an additional time) are
  judged with the board just before the deaths as well (CR 603.10a): a doubler dying in the same wrath still doubles.
- Adamant and other mana-spent conditions follow exactly the lands put out: give exactly the lands the cost needs. An
  order of several cards onto the top or bottom of a library is answered with `alice.chooses(top, next, ...)`.
- One permanent pays once: for mana in one of the ways that could tap it (`Mana.oncePerObject`), and for one part of a cost
  paid as something resolves (CR 118.3); probe both with a single object that fits two parts. An optional extra cost that
  can't be met is `Decision.May.payable == false`. "Left under your control" judges the last controller, not the owner.
- Engine code about *cards* of a hand, library, graveyard or exile uses `state.cardsIn(zone, owner)`: a token or copy may
  lie there (CR 109.2a). A copy of a spell has no `state.obj`, only its `stackItems` entry (CR 707.10a).
- Nothing is asked where only choosing nothing is possible (X = 0, "up to 0"): no `targets()`/`chooseNone()` there.
- `Engine.options` offers sample blocks only: test a double block with `blocks(a to x, b to x)`, a forbidden one with
  `assertFailsWith`.
- The payment search and tapping by hand must agree; test both (castable, and the suggested payment carried out). What may pay
  a cost is `Mana.Spending`, a mana ability's own cost apart (`Mana.Spendings.own`, `Mana.activationMana` as changed); what
  replaces a tapped permanent's mana is `Mana.tapReplacements`; life is followed in order (`Mana.Source`, `LifeTotals`); a
  triggered mana ability doing more than adding fixed mana is played on copies (`mana/PlayedMana.kt`): one more case is one
  line in the table of `OgwTriggeredManaPlayedScenariosTest`. A source without such effects must cost the search nothing.
- An "instead" that starts by moving the object itself (`Actions.goesOn`) happens in the same event: what leaves together
  sees each other leave. A one-use prevention covers everything its source deals in one event (CR 614.6, 615.8).
- Several control or copy replacements on one entering card or token: the affected player orders them, and each still
  applies (`Replacements.choose`, CR 616.1b, c, f).
- A trigger with one legal target takes it without asking: give the board two to assert `Decision.Targets`. An unaffordable
  cast doesn't throw: assert through `Engine.options`.
- A `Condition.Compare` on a single object's number is false when there is no such object; "you control the <noun> with the
  greatest ..." is false with none. One damage instruction deals to each recipient once (`Actions.recipientsOf`, CR 120.1).
- A "becomes untapped" trigger is played from the player before's End step: `advanceTo(Upkeep, turn = n)`, `resolveAll()`.
- `paying = listOf("Mountain")` is always the first one, even when tapped; the next is `"Mountain#1"`.
- Cards exiled face down together are one pile: a player who can't look gets a random one of it (`Answer.RandomObjects`,
  CR 406.4), and none has a type for a choice, even for a player who may look (CR 406.3a). Judge a play of one face up.
- What "becomes blocked by one or more X" sees is per attacker: with several defending players, blockers declared earlier
  against other attackers or by another player must not count (CR 509.3e, 802.4). Play such triggers with 3 players.
- What can't be chosen as an effect resolves (CR 608.2d) is decided in one place, the engine's `Impossible.kt`: `cantBeDone` per
  effect for "you may", "you may. If you do" and "each player may", `possible` for options ("tap or untap" offers only what can
  be done, one left is taken unasked). A new case goes there; what only a hidden card would tell is still asked.
  Only an action on a particular object or a number of them can be impossible. One on all of a group ("all creatures", "your hand")
  can be chosen with nothing in the group, and "if you do" is then true (CR 118.12, 701.24d): a new effect goes in its `actedOn` too.
- An ability is its keyword's by what it was when it triggered or was activated (`StackItem.keyword`, CR 113.7a), never by what
  its source has now; a face-down permanent's own actions by the abilities it would have face up (`Board.faceUpAbilities`).
- A trigger of "the next turn's upkeep" or "your next turn" has `laterTurn = true` and also a duration ending with that turn
  (`UntilEndOfNextTurnOf`), or it waits for a later turn when that one has no such step (CR 603.7b, 614.10a). Play it with
  the step skipped, and with an extra one in the same turn.
- Where several replacements or preventions could apply and one is used up, the affected player chooses (CR 616.1e:
  `Replacements.pick`; ones alike by `AlikeEffects` aren't asked about); declining an optional one leaves the others (CR 616.1f).
- Who may look at a hidden card is `Host.visible`: the app draws from it, never from who holds or owns the card. Once a
  player may look at a card exiled face down, they may keep looking (CR 406.3). Each card of a merged permanent has its own side.
- With no legal attacker the engine declares none itself: give a creature that must fail to block a second legal attacker, so
  the declaration is still asked for. An unpaid cast just stays open and looks like a missing effect: count its mana.
- Tokens are made by `Change.Created`, not `Change.ZoneChange`: play every "entering" wording (static, replacement, trigger) with a token too.
- `playOut(unwanted, wanted)` proves a filter in one line: the unwanted name would be taken if it were offered.
- Several players doing one thing (owners arranging libraries, targeted players discarding) are asked in turn order (CR 101.4), however
  the effect found them: name them out of turn order in the scenario.
- Every resolved or fizzled spell sets out for the graveyard; what flashback, jump-start, an Adventure or an Omen do then are
  ordinary replacements its controller orders (CR 616.1e), so "exile it instead" beside one asks `ChooseReplacement`.
- A question asked with nothing on the Stack (a prevention's or replacement's "you may", "as enters", "when you do") takes its
  words from `Cause.says`: give it to any new `Cause(...)` that runs steps, `text` to a new `WaitingTrigger` ability or rule-made
  replacement, and `Step.May.text` where the step's own words are needed. Players never see stand-in text: probe it.
- Who declares attacks or blocks is `Host.decider`; `Input.DeclareBlockers.player` stays the defending player. App code asks
  `CombatChoices.declaring` (who) and `.side` (whose creatures), never `player == me`.
- Test what a lent keyword does (attack with haste, be blocked with flying), not only `hasKeyword`. Cards a cost exiled are kept as
  they were (`CastFacts.paidWithThen`), so `Objects.PaidWith` can be asked turns later.
- `advanceTo` fails on an open decision: a question asked while combat damage is dealt needs a loop that passes on by hand.
- Never derive whose or which turn it was from `turn.number`: extra and skipped turns and players who left break it; use
  `TurnState.turnsBegunBy(player, seats)` and `previousTurnStarted` (CR 500.7).
- Put everything on the board and in hands before the first cast or pass: later setup throws "Setup comes before the first move".
- A delayed trigger's words on the Stack come from `Texts.delayedTrigger`; one a keyword's expansion makes has no sentence of its own:
  give it `Effect.CreateDelayedTrigger.text`. Play a described group with none, one and several members: "one" can take another path.
- What was chosen before costs are paid is judged again after: an attacker or blocker that left to pay never attacked or blocked
  (CR 508.1k, 509.1g), while a target sacrificed to pay did become the target (CR 601.2c). Probe costs that take the chosen object.
- What a permanent enters as (attacking, blocking, prepared, tribute paid) is part of entering: its own enters "if" must see it.
- Whether something can be targeted: cast without a target, then look at `decision<Decision.Targets>().options`. A player
  without creatures is never asked to block. Setup (`battlefield`, `library`, `turn`) comes before the first move.
- A reveal made with an open decision is in the log only once that decision is answered: check what is visible meanwhile.

## Test conventions
- Tokens made by one effect (a `ForEach` of only `CreateToken`, a together batch, "each player creates") enter as one
  event, so "one or more tokens enter" triggers once (CR 608.2f); so are counters put by one instruction, once per holder
  unless `Trigger.On.acrossHolders` (CR 122.6, 603.2c). `DefinitionChecks` demands `together = true` on every
  `ForEach` over players.
- A card drawn or returned while a decision of the same resolution is open is a new id the scenario's names don't show:
  pick it by `(id as ObjectId.Card).card` or answer `Answer.Objects((pending as Decision.ChooseObjects).options)`. After
  `castsWithoutCosts` whose trigger needs targets, drive with the shared `playOut(picks)`, not `resolveAll`.
- Invented names are global across the whole engine suite: grep `invent("<Name>"` and `all-card-names.txt` first.
- Invented lands take cost `null`; invented planeswalker text needs "[+1]: ..." loyalty prefixes; change cost and
  subtypes only where it doesn't affect play.
- An invented spell needs a mana cost (`{0}` for a free one): a spell with no mana cost can't be cast for it (CR 118.6).
- A card of several faces: `Cards.inventFaces(layout, face(...), ...)` (colour indicator last) and `cardFaces(...)` in
  parser tests; a meld pair is `Cards.inventFaces("Meld:<partner>", front, back)` for both cards.
- A predefined token (Treasure, Powerstone, ...) on the battlefield from the start: `Cards.define("<X> Proxy", ...)` of
  `PredefinedTokens.face("<X>")`; created ones are named "<X> Token". A proxy isn't a token: test token wordings with real ones.
- Invented engine cards name themselves in full in their text ("When <Full Name> enters"); `chooses(...)` takes plain names.
- A restricted-mana "can't pay" test: `perform(Input.Cast(...))`, then `decision<Decision.ManaPayment>()` has no `ManaUse.Pool`.
- One cycle of near-identical cards (e.g. lands that enter tapped unless a condition holds): one private helper in the
  chunk's test file, one test per card.
- In one Gradle call, `--tests` applies to the task just before it; `bin/set-tests.sh` handles this. A failing
  `parsesTo`'s full expected and actual are in `arcanum-parser/build/test-results/jvmTest/TEST-*.xml`: diff them by tokens.
- Sibling misreads: `<plan>/parser-base.snapshot` holds every card's model JSON (fifth tab column); a `python3 -I`
  scan of it finds every card with the same wrong shape in seconds, e.g. a `{"type":"bound","name":N}` with no binder
  (`bind`, `*Bind`, `announced`) in the same card. Without Gradle, dump one card's model in a second: a java single-file
  source calling `arcanum.parser.OracleParser.INSTANCE.parse(new arcanum.parser.OracleCard(name, cost, type, text, p, t,
  null, null, null))` and printing it, run with `java` from `arcanum-tools/build/explain-java.txt` on `explain-classpath.txt`
  with `arcanum-parser/build/classes/kotlin/jvm/main` in place of its parser jar (the jar is stale between explain runs).
- Tests compile on Kotlin/Wasm too (only a release's final check compiles and runs them): give a shared
  `listOf(CardType.A, CardType.B)` val its type, `List<CardType>`.
- "... this way" names what really arrived (CR 614.6), in every zone. In parser tests: `.thisWay()` is the move's own name,
  `.thisWayAsItWas(name)` a `preBind` (the old objects: only to count or check), `.thisWayNow(name)` a `postBind` (the new
  objects: whenever something is done to them, CR 400.7j). Never act on a `preBind` name: nothing is found, nothing fails.
- "That card"/"it" follows a card a replacement effect sent to another public zone (CR 400.7j); "remains exiled", "from
  exile" and "the exiled card" don't. "If you didn't put it there" asks about arrival, "if you do"/"when you do" about the
  action (CR 603.12); a delayed "return it" looks only where the object is expected (CR 603.7c).
- What is asked about an object just sacrificed or destroyed is answered from last known information (CR 608.2h): `preBind`; its
  part in combat (attacking, alone, blocking, blocked, unblocked) from `ObjectSnapshot.inCombatOf`: a new combat question about a
  creature that left gets a field there. Nothing is determined about a target gone before the spell resolves (CR 608.2b).
- A player the words name as putting counters is `Effect.PutCounters.by` (CR 122.6), also inside keyword actions.
- A change to how a shared phrase is modelled moves many sets' tests at once: have a fresh reader check the changed
  expectations against the card texts before merging; bent expectations are where a real break hides.
- After a global replace in a rule file read `git diff | grep "^-"`: a stray one breaks other sets' rules, which only the full run shows.
- When builds wait long for a slot, write chunks without building, one fresh worker after the other on one branch, and build
  them together: the queued build takes whatever the worktree holds when it starts. Instead of running the parser, compare a
  read card's expected abilities with its model in `<plan>/parser-base.snapshot`, then judge both against the text.
- Two lanes of one set share the base snapshot and `full-run/`: join their branches before the last run, one `--diff` for both.
- A scenario's defender with no creature that could block declares nothing: `bob.blocks()` then fails, so give them one.
