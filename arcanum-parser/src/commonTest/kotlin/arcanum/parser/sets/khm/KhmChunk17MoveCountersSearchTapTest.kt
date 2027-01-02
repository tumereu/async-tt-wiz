package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.paidInto
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 17: move, put counters, reflexive trigger, remove counters, search, tap, untap. Invented names, the real cards' oracle text. */
class KhmChunk17MoveCountersSearchTapTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val snow: ObjectFilter = ObjectFilter.Super(Supertype.Snow)
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val creatureInYourGraveyard = inYourGraveyard(creature)
    private val elves = count(and(sub("Elf"), you))
    private val found = Objects.Bound("found")
    private fun payThenIfDid(cost: Cost, vararg then: Step) = listOf(Step.Pay(cost, payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), *then))

    // CR 602.5b (activation restriction), 700.4 (events), 113.6m (works in the graveyard), 119.4 (pay life)
    @Test
    fun cleavingReaper() = card(
        name = "Khm17 Pale Reaper", cost = "{3}{B}{B}", type = "Creature — Angel Berserker", pt = "5/3",
        text = """
            Flying, trample
            Pay 3 life: Return this card from your graveyard to your hand. Activate only if you had an Angel or Berserker enter the battlefield under your control this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        activated(cost(CostPart.PayLife(n(3))), move(Objects.Self, Zone.Hand),
            rules = ActivationRules(
                condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(or(sub("Angel"), sub("Berserker")), you), to = Zone.Battlefield),
                    atLeast = 1, measure = Measure.Events),
                timing = Timing.Any, activatedBy = PlayerFilter.You),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 700.4 (tapped by any means), 701.21a (sacrifice), 122.1: tap trigger with a target chosen when it goes on the stack, counter on this creature
    @Test
    fun immersturmPredator() = card(
        name = "Khm17 Dusk Drake", cost = "{2}{B}{R}", type = "Creature — Vampire Dragon", pt = "3/3",
        text = """
            Flying
            Whenever this creature becomes tapped, exile up to one target card from a graveyard and put a +1/+1 counter on this creature.
            Sacrifice another creature: This creature gains indestructible until end of turn. Tap it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))),
            move(target("card"), Zone.Exile, postBind = "exiled"), counters(Objects.Self),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard)), min = 0))),
        activated(cost(sacrificeA(and(another, creature))), gains(Objects.Self, Keyword.Indestructible), tapIt(Objects.Self)),
    )

    // CR 603.12 / 118.12 ("you may" exile as the effect, "if you do"), 115.1 (target chosen on putting the trigger on the stack)
    @Test
    fun masterSkald() = card(
        name = "Khm17 Shield Elder", cost = "{4}{W}", type = "Creature — Dwarf Warrior", pt = "4/4",
        text = "When this creature enters, you may exile a creature card from your graveyard. If you do, return target artifact or enchantment card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            *payThenIfDid(Cost(listOf(CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard))), move(target("card"), Zone.Hand)).toTypedArray(),
            targets = listOf(slot("card", inYourGraveyard(or(artifact, enchantment))))),
    )

    // CR 700.2: modal spell, 115.3 (a target slot for each mode), 205.3m (share a creature type)
    @Test
    fun raiseTheDraugr() = card(
        name = "Khm17 Call the Fallen", cost = "{1}{B}", type = "Instant",
        text = """
            Choose one —
            • Return target creature card from your graveyard to your hand.
            • Return two target creature cards that share a creature type from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", creatureInYourGraveyard))),
            mode(move(target("creature cards"), Zone.Hand),
                targets = listOf(TargetSlot("creature cards", TargetKind.Objects(creatureInYourGraveyard), min = n(2), max = n(2), sharing = SharedQuality.CreatureType))),
        ),
    )

    // CR 700.2d (one or both), 701.24 (library position: the owner chooses top or bottom), 115.3
    @Test
    fun runAshore() = card(
        name = "Khm17 Tide Reversal", cost = "{4}{U}{U}", type = "Instant",
        text = """
            Choose one or both —
            • The owner of target nonland permanent puts it on their choice of the top or bottom of their library.
            • Return target nonland permanent to its owner's hand.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(
                Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.OwnerOf(target("permanent"))),
                ifThen(Condition.Chose("position", "top"),
                    move(target("permanent"), Zone.Library, position = 0),
                    otherwise = listOf(move(target("permanent"), Zone.Library, position = -1))),
                targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
            mode(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
            min = 1, max = 2))),
    )

    // CR 714 (Saga chapters), 610.3 (until the end of your next turn), 603.7 (delayed trigger lasting the turn), 702.1 (cast triggers)
    @Test
    fun showdownOfTheSkalds() = card(
        name = "Khm17 Parley of Axes", cost = "{2}{R}{W}", type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Exile the top four cards of your library. Until the end of your next turn, you may play those cards.
            II, III — Whenever you cast a spell this turn, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        chapter(1, move(Objects.LibraryCards(Players.You, n(4), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.UntilEndOfYourNextTurn))),
        chapters(listOf(2, 3), doing(Effect.CreateDelayedTrigger(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)),
            Instructions(targets = listOf(slot("creature", creatureYouControl)), steps = listOf(counters(target("creature")))),
            duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 603.2 (second spell each turn), 122.1 (counters), 611.2 (gains menace until end of turn)
    @Test
    fun bloodskyBerserker() = card(
        name = "Khm17 Gore Raider", cost = "{1}{B}", type = "Creature — Human Berserker", pt = "1/1",
        text = "Whenever you cast your second spell each turn, put two +1/+1 counters on this creature. It gains menace until end of turn. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2),
            counters(Objects.Self, 2), gains(Objects.Self, Keyword.Menace)),
    )

    // CR 603.2 (second spell each turn), 122.1, 611.2
    @Test
    fun infernalPet() = card(
        name = "Khm17 Brimstone Imp", cost = "{2}{B}", type = "Creature — Imp", pt = "2/2",
        text = "Whenever you cast your second spell each turn, put a +1/+1 counter on this creature and it gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2),
            counters(Objects.Self), gains(Objects.Self, Keyword.Flying)),
    )

    // CR 714, 603.12 (reflexive trigger: "when you do"), 701.21a (you sacrifice only your own permanent), 608.2h
    @Test
    fun kardursViciousReturn() = card(
        name = "Khm17 Chieftain's Revenge", cost = "{2}{B}{R}", type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — You may sacrifice a creature. When you do, this Saga deals 3 damage to any target.
            II — Each player discards a card.
            III — Return target creature card from your graveyard to the battlefield. Put a +1/+1 counter on it. It gains haste until your next turn.
        """,
    ) parsesTo abilities(
        chapter(1, *payThenIfDid(Cost(listOf(sacrificeA(creature))), reflexive(damage(3, toAny), targets = listOf(anyTarget))).toTypedArray()),
        chapter(2, discard(1, Players.Each(PlayerFilter.Any))),
        chapter(3, move(target("card"), Zone.Battlefield, postBind = "returned"), counters(Objects.Bound("returned")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(Objects.Bound("returned")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("card", creatureInYourGraveyard))),
    )

    // CR 603.12 (reflexive trigger), 205.3m (shares a creature type with the exiled card, as it was exiled), 603.6d: enters or dies
    @Test
    fun resplendentMarshal() = card(
        name = "Khm17 Radiant Herald", cost = "{1}{W}{W}", type = "Creature — Angel Warrior", pt = "3/3",
        text = """
            Flying
            When this creature enters or dies, you may exile another creature card from your graveyard. When you do, put a +1/+1 counter on each creature you control other than this creature that shares a creature type with the exiled card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard))),
            Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Choose(and(another, creature), n(1)), from = Zone.Graveyard, postBind = "exiled"))),
                payer = Players.You, bind = "paid"),
            ifThen(paidInto(Zone.Exile, moved = "exiled"),
                reflexive(counters(Objects.Each(and(creature, you, another, ObjectFilter.Shares(SharedQuality.CreatureType, Objects.Bound("exiled")))))))),
    )

    // CR 700.2, 122.1 (remove counters), 107.3 (X is the number of Elves you control), 613.4c / 611.2 (-X/-X until end of turn)
    @Test
    fun thornmantleStriker() = card(
        name = "Khm17 Briar Cutter", cost = "{4}{B}", type = "Creature — Elf Rogue", pt = "4/3",
        text = """
            When this creature enters, choose one —
            • Remove X counters from target permanent, where X is the number of Elves you control.
            • Target creature an opponent controls gets -X/-X until end of turn, where X is the number of Elves you control.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(doing(Effect.RemoveCounters(target("permanent"), null, elves)), targets = listOf(slot("permanent", permanentFilter))),
            mode(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(elves, -1), Value.Times(elves, -1))),
                targets = listOf(slot("creature", creatureOpponentControls))),
        ),
    )

    // CR 701.23 (search your library for a basic land), 701.20 (reveal), 701.24 (shuffle); the second ability's target slots in text order (CR 115.1)
    @Test
    fun pathToTheWorldTree() = card(
        name = "Khm17 Road to the Ash", cost = "{1}{G}", type = "Enchantment",
        text = """
            When this enchantment enters, search your library for a basic land card, reveal it, put it into your hand, then shuffle.
            {2}{W}{U}{B}{R}{G}, Sacrifice this enchantment: You gain 2 life and draw two cards. Target opponent loses 2 life. This enchantment deals 2 damage to up to one target creature. You create a 2/2 green Bear creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, search(basicLand(), reveal = true), move(found, Zone.Hand), shuffle),
        activated(cost(mana("{2}{W}{U}{B}{R}{G}"), sacrificeSelf),
            gainLife(2), draw(2),
            loseLife(2, Players.Target("opponent")),
            damage(2, toObjects(target("creature"))),
            create(creatureToken("Bear", listOf(Color.Green), 2, 2)),
            targets = listOf(targetOpponent, slot("creature", creature, min = 0))),
    )

    // CR 701.23, 603.6c (leaves-the-battlefield trigger), 208.1 (power or toughness)
    @Test
    fun rootlessYew() = card(
        name = "Khm17 Barkless Elm", cost = "{3}{G}{G}", type = "Creature — Treefolk", pt = "5/4",
        text = "When this creature dies, search your library for a creature card with power or toughness 6 or greater, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(diesSelf,
            search(and(creature, or(power(Comparison.AtLeast, 6), ObjectFilter.Toughness(Comparison.AtLeast, n(6)))), reveal = true),
            move(found, Zone.Hand), shuffle),
    )

    // CR 701.23b (and/or: the zones searched are chosen), 701.24d (shuffle only if the library was searched), 118.9 (alternative cost for Rune spells you cast)
    @Test
    fun runeforgeChampion() = card(
        name = "Khm17 Glyph Smith", cost = "{2}{W}", type = "Creature — Dwarf Warrior", pt = "2/3",
        text = """
            When this creature enters, you may search your library and/or graveyard for a Rune card, reveal it, and put it into your hand. If you search your library this way, shuffle.
            You may pay {1} rather than pay the mana cost for Rune spells you cast.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, sub("Rune"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(found, Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
        static(Mechanic.AlternativeCost(cost = manaCost("{1}")), affects = Objects.Each(and(sub("Rune"), ObjectFilter.WasCast()))),
    )

    // CR 701.23, 205.4g (snow), 613.4c (+1/+0 for each other snow permanent you control)
    @Test
    fun spiritOfTheAldergard() = card(
        name = "Khm17 Frostwood Spirit", cost = "{3}{G}", type = "Snow Creature — Bear Spirit", pt = "0/4",
        text = """
            When this creature enters, search your library for a snow land card, reveal it, put it into your hand, then shuffle.
            This creature gets +1/+0 for each other snow permanent you control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, search(and(snow, land), reveal = true), move(found, Zone.Hand), shuffle),
        static(Mechanic.ModifyPowerToughness(count(and(another, snow, permanentFilter, you)), n(0))),
    )

    // CR 107.4h ({S}), 701.26a (tap)
    @Test
    fun icebindPillar() = card(
        name = "Khm17 Rimeward Column", cost = "{2}{U}", type = "Snow Artifact",
        text = "{S}, {T}: Tap target artifact or creature. ({S} can be paid with one mana from a snow source.)",
    ) parsesTo abilities(
        activated(cost(mana("{S}"), tap), tapIt(target("permanent")), targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 701.26b (untap), 205.4g (snow land)
    @Test
    fun sculptorOfWinter() = card(
        name = "Khm17 Thaw Shaper", cost = "{1}{G}", type = "Snow Creature — Elf Rogue", pt = "2/2",
        text = "{T}: Untap target snow land.",
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("land")), targets = listOf(slot("land", and(snow, land)))),
    )

    // CR 603.4 (intervening if), 104.2b (win the game): both conditions hold, "and have no cards in hand" shares the subject "you" (before, the
    // second condition was dropped and the card won with cards in hand)
    @Test
    fun barrenVictory() = card(
        name = "Khm17 Empty Triumph", cost = "{4}{W}{W}", type = "Enchantment",
        text = "At the beginning of your upkeep, if you control no permanents other than this enchantment and have no cards in hand, you win the game.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.WinGame(Players.You)),
            interveningIf = Condition.And(listOf(
                Condition.Not(Condition.Exists(and(permanentFilter, another, you), atLeast = 1)),
                Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1))))),
    )
}
