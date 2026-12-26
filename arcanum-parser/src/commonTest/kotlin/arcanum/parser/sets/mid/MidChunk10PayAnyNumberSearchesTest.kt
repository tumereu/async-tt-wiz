package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 10: costs paid any number of times with a reflexive trigger (the Adversaries), mana for disturb costs, each player's search, a
 * replacement's exile linked to a later return, revealing until X cards, filters with a mana ability or either of two keywords, every spell
 * uncounterable, a cast-from-graveyard trigger beside an enters trigger. Invented names, the real cards' oracle text. */
class MidChunk10PayAnyNumberSearchesTest {
    private val times = Value.Bound("times")
    private val spell = ObjectFilter.Category(ObjectCategory.Spell)

    /** "you may pay [cost] any number of times" (0 = not paid; at most what can be paid, CR 118.3). */
    private fun payAnyNumberOfTimes(cost: String) =
        Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse(cost)!!, timesChosenAs = "times"))), payer = Players.You, mandatory = true, bind = "paid")

    /** "When you pay this cost one or more times, …": one reflexive trigger for any number of payments (CR 603.12a). */
    private fun whenPaid(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        ifThen(Condition.Compare(times, Comparison.AtLeast, n(1)), reflexive(*steps, targets = targets))

    private fun upToThatMany(name: String, filter: ObjectFilter) = TargetSlot(name, TargetKind.Objects(filter), min = n(0), max = times)

    // CR 603.12a: one reflexive trigger however many times the cost is paid; CR 707.12: copies of cards, cast without paying (CR 118.9)
    @Test
    fun bloodswornContender() = card(
        name = "Bloodsworn Contender",
        cost = "{1}{R}",
        type = "Creature — Vampire",
        pt = "2/2",
        text = """
            Haste
            When this creature enters, you may pay {2}{R} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then exile up to that many target instant and/or sorcery cards with mana value 3 or less from your graveyard and copy them. You may cast any number of the copies without paying their mana costs.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf,
            payAnyNumberOfTimes("{2}{R}"),
            whenPaid(
                counters(Objects.Self, times),
                move(target("cards"), Zone.Exile, postBind = "exiled"),
                doing(Effect.CopyCard(Objects.Bound("exiled"), Players.You, bind = "copies")),
                Step.ForEach(Each.Objects(Objects.Bound("copies")), bind = "copy", steps = listOf(
                    Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), player = Players.You))),
                targets = listOf(upToThatMany("cards", inYourGraveyard(or(instant, sorcery), manaValue(Comparison.AtMost, 3)))))),
    )

    // CR 603.12a; CR 122.1: named counters; CR 611.3a: a static ability counting them
    @Test
    fun valorousContender() = card(
        name = "Valorous Contender",
        cost = "{1}{W}",
        type = "Creature — Human Scout",
        pt = "3/1",
        text = """
            Lifelink
            When this creature enters, you may pay {1}{W} any number of times. When you pay this cost one or more times, put that many valor counters on this creature.
            Creatures you control get +1/+1 for each valor counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf, payAnyNumberOfTimes("{1}{W}"), whenPaid(counters(Objects.Self, times, CounterKind.Named("valor")))),
        static(Mechanic.ModifyPowerToughness(Value.Of(NumericProperty.Counters(CounterKind.Named("valor")), Objects.Self, Combine.Single),
            Value.Of(NumericProperty.Counters(CounterKind.Named("valor")), Objects.Self, Combine.Single)),
            affects = Objects.Each(and(creature, you))),
    )

    // CR 603.12a; CR 115.1: up to that many targets; CR 205.1b: "still lands" keeps their types; CR 611.2a: for good
    @Test
    fun wildpackContender() = card(
        name = "Wildpack Contender",
        cost = "{2}{G}",
        type = "Creature — Wolf",
        pt = "4/3",
        text = """
            Trample
            When this creature enters, you may pay {1}{G} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then up to that many target lands you control become 3/3 Wolf creatures with haste that are still lands.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf,
            payAnyNumberOfTimes("{1}{G}"),
            whenPaid(
                counters(Objects.Self, times),
                doing(Effect.ApplyMechanics(listOf(
                    Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Wolf")))),
                    Mechanic.SetPowerToughness(n(3), n(3)),
                    Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(target("lands")), Duration.Indefinitely)),
                targets = listOf(upToThatMany("lands", and(land, you))))),
    )

    // CR 603.12a; CR 702.26: phasing; CR 115.3: "other" than this creature
    @Test
    fun veilshadeContender() = card(
        name = "Veilshade Contender",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, you may pay {1}{U} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then up to that many other target artifacts, creatures, and/or enchantments phase out.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf,
            payAnyNumberOfTimes("{1}{U}"),
            whenPaid(
                counters(Objects.Self, times),
                doing(Effect.PhaseOut(target("permanent"))),
                targets = listOf(upToThatMany("permanent", and(another, or(artifact, creature, enchantment)))))),
    )

    // CR 603.12a; CR 702.147: decayed; "twice that many" (CR 107.1)
    @Test
    fun rotswornContender() = card(
        name = "Rotsworn Contender",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = """
            Deathtouch
            When this creature enters, you may pay {2}{B} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then create twice that many 2/2 black Zombie creature tokens with decayed. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(entersSelf,
            payAnyNumberOfTimes("{2}{B}"),
            whenPaid(
                counters(Objects.Self, times),
                create(creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed)), Value.Times(times, 2)))),
    )

    // CR 106.6: a mana restriction; CR 702.146a, 118.9: a disturb cost is an alternative cost of casting the spell
    @Test
    fun lidlessWatcher() = card(
        name = "Lidless Watcher",
        cost = "{1}{U}",
        type = "Creature — Homunculus",
        pt = "2/1",
        text = "{T}: Add {U}. Spend this mana only to pay a disturb cost or cast an instant or sorcery spell.",
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{U}")!!), restriction = or(
            and(spell, ObjectFilter.WasPaid(Keyword.Disturb.Kind, times = 1)),
            and(spell, or(instant, sorcery)))), Players.You))),
    )

    // CR 701.23a: each player searches, in turn order, then all at once (CR 101.4, 608.2e)
    @Test
    fun plainOfWreckage() = card(
        name = "Plain of Wreckage",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice this land: Destroy target nonbasic land an opponent controls. Each player searches their library for a basic land card, puts it onto the battlefield, then shuffles.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You))),
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            destroy(target("land")),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
                doing(Effect.Search(Players.Bound("player"), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.Bound("player"))),
                move(Objects.Bound("found"), Zone.Battlefield),
                doing(Effect.Shuffle(Players.Bound("player")))), together = true),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land, opponents)))),
    )

    // CR 614.1a, 700.4: an opponent's creature that would die is exiled instead; CR 607.2a: "exiled with" it are the cards that replacement
    // exiled; CR 400.7: they return as new objects, which gain decayed for good (CR 611.2a)
    @Test
    fun mirelaGraveRecaller() = card(
        name = "Mirela, Grave Recaller",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Human Wizard",
        pt = "4/4",
        text = """
            If a creature an opponent controls would die, exile it instead.
            At the beginning of your upkeep, put all creature cards exiled with Mirela onto the battlefield under your control. They gain decayed. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(creatureOpponentControls, from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile), remember = "exiled")))),
        triggered(yourUpkeep,
            move(Objects.Where(Objects.Remembered("exiled"), creature), Zone.Battlefield, controller = Players.You, postBind = "returned"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Decayed))), Affected.Objects(Objects.Bound("returned")), Duration.Indefinitely))),
    )

    // CR 701.20a: revealing until X matching cards; X of the spell cast (CR 107.3, 603.6a "When you cast"); CR 604.3: */* from the graveyard
    @Test
    fun oldBramblehands() = card(
        name = "Old Bramblehands",
        cost = "{X}{B}{G}",
        type = "Legendary Creature — Horror",
        pt = "*/*",
        text = """
            When you cast this spell, reveal cards from the top of your library until you reveal X creature cards. Put all creature cards revealed this way into your graveyard, then put the rest on the bottom of your library in a random order.
            Old Bramblehands's power and toughness are each equal to the number of creature cards in your graveyard.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            doing(Effect.RevealUntil(creature, Players.You, Value.CastX(Objects.Self), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Graveyard),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            functionsIn = null),
        static(Mechanic.SetPowerToughness(count(inYourGraveyard(creature)), count(inYourGraveyard(creature))), characteristicDefining = true),
    )

    // CR 701.23a; CR 605.1a: an artifact with a mana ability; the qualifier belongs to its own alternative
    @Test
    fun starsilverLatch() = card(
        name = "Starsilver Latch",
        cost = "{2}",
        type = "Artifact",
        text = "{1}, {T}, Sacrifice this artifact: Search your library for an artifact card with a mana ability or a basic land card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, sacrificeSelf),
            search(or(and(artifact, ObjectFilter.HasAbilityKind(AbilityKind.Mana)), basicLand()), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 701.23a; CR 702.34a, 702.146a: a card with either keyword
    @Test
    fun spectralHearse() = card(
        name = "Spectral Hearse",
        cost = "{4}{U}{U}",
        type = "Creature — Spirit",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, you may search your library for a card with flashback or disturb, put it into your graveyard, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(
            search(and(cardFilter, or(kw(Keyword.Flashback.Kind), kw(Keyword.Disturb.Kind)))),
            move(Objects.Bound("found"), Zone.Graveyard),
            shuffle), player = Players.You)),
    )

    // CR 701.6: no spell can be countered; CR 702.34a: flashback granted, its cost the card's mana cost (layer 6)
    @Test
    fun corvinAcolyteOfTheTide() = card(
        name = "Corvin, Acolyte of the Tide",
        cost = "{3}{U}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/4",
        text = """
            Spells can't be countered.
            Each instant and sorcery card in your graveyard has flashback. The flashback cost is equal to that card's mana cost.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered, affects = Objects.Each(spell)),
        static(Mechanic.GainAbilities(listOf(Keyword.Flashback(Cost(listOf(CostPart.ItsManaCost))))),
            affects = Objects.Each(inYourGraveyard(or(instant, sorcery)))),
    )

    // CR 603.2: one ability, two trigger events; CR 601.2a: cast from your graveyard
    @Test
    fun gloomyRookery() = card(
        name = "Gloomy Rookery",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "When this enchantment enters and whenever you cast a spell from your graveyard, create a 1/1 blue Bird creature token with flying and \"This token can block only creatures with flying.\"",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.Cast(ObjectFilter.OwnedBy(PlayerFilter.You), by = PlayerFilter.You, from = Zone.Graveyard))),
            create(creatureToken("Bird", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying,
                static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying)))))), bind = "token")),
    )

    // CR 701.9a: a discard trigger for either kind of card
    @Test
    fun wreckageGleaners() = card(
        name = "Wreckage Gleaners",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "1/2",
        text = """
            When this creature enters, draw a card, then discard a card.
            Whenever you discard a Spirit card or a card with disturb, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), discard(1)),
        triggered(on(EventPattern.Discard(or(sub("Spirit"), and(cardFilter, kw(Keyword.Disturb.Kind))), PlayerFilter.You)),
            counters(Objects.Self)),
    )
}
