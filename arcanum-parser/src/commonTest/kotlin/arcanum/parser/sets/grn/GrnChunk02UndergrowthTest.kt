package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** GRN chunk 02: undergrowth, an ability word (CR 207.2c: no rules meaning of its own) before abilities that count the creature cards in
 * your graveyard (only your own, CR 404.1), as the ability resolves or the spell is cast (CR 608.2h, 601.2f). The test cards are invented,
 * with the real cards' oracle text. */
class GrnChunk02UndergrowthTest {
    private val word = "Undergrowth"
    private val creatureCards: Value = count(inYourGraveyard(creature))
    private val creatureSlot = slot("creature", creature)
    private fun Ability.Static.undergrowth() = copy(abilityWord = word)
    private fun Ability.Spell.undergrowth() = copy(abilityWord = word)
    /** "This creature enters with ... +1/+1 counters on it" as many as the creature cards in your graveyard as it enters (CR 614.1c, 122.6). */
    private val entersWithCountersForCreatureCards = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersWithCounters(p1p1, creatureCards)))).undergrowth()

    // CR 120.3, 608.2h: one amount of damage, 1 times the creature cards in your graveyard as the trigger resolves; "it" is this creature
    // (CR 603.6a: a self-enters trigger); a target opponent (CR 115.1)
    @Test
    fun lotlethGiant() = card(
        name = "Rotfield Colossus",
        cost = "{6}{B}",
        type = "Creature — Zombie Giant",
        pt = "6/5",
        text = "Undergrowth — When this creature enters, it deals 1 damage to target opponent for each creature card in your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(creatureCards, Recipients(players = Players.Target("opponent"))), targets = listOf(targetOpponent),
            abilityWord = word),
    )

    // CR 614.1c, 122.6: the counters as it enters, one for each creature card in your graveyard then; CR 702.10a (haste)
    @Test
    fun golgariRaiders() = card(
        name = "Loamcrypt Marauders",
        cost = "{3}{G}",
        type = "Creature — Elf Warrior",
        pt = "0/0",
        text = """
            Haste
            Undergrowth — This creature enters with a +1/+1 counter on it for each creature card in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        entersWithCountersForCreatureCards,
    )

    // CR 603.2, 601.2i: "When you cast this spell" triggers on the stack (the spell resolves after it); CR 701.20a: the top X cards
    // revealed, X the creature cards in your graveyard; "may put ... from among them" is a choice of up to one green permanent card
    // (CR 110.4a: artifact, battle, creature, enchantment, land or planeswalker card) with mana value at most X; CR 401.4: the rest on
    // the bottom in a random order
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun hatcherySpider() = card(
        name = "Broodwarren Spider",
        cost = "{5}{G}{G}",
        type = "Creature — Spider",
        pt = "5/7",
        text = """
            Reach
            Undergrowth — When you cast this spell, reveal the top X cards of your library, where X is the number of creature cards in your graveyard. You may put a green permanent card with mana value X or less from among them onto the battlefield. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            Step.Bind(Objects.Each(inYourGraveyard(creature)), "counted"),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, Value.Count(Objects.Where(Objects.Bound("counted"), ObjectFilter.Category(ObjectCategory.Card))), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(and(ObjectFilter.OfColor(Color.Green), permanentCard, ObjectFilter.ManaValue(Comparison.AtMost, Value.Count(Objects.Where(Objects.Bound("counted"), ObjectFilter.Category(ObjectCategory.Card))))),
                n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            abilityWord = word),
    )

    // CR 111.1, 608.2h: as many 1/1 black and green Insect tokens as creature cards in your graveyard as it resolves, made at once
    // (CR 608.2f); "Izoni" is this creature (CR 201.5c); CR 118.3, 602.2: sacrificing another creature (not this one) is part of the cost.
    // Audit (incorrect) of its cost span, a false alarm: a cost part that chooses objects is placed at the objects' phrase ("a creature" in
    // "Sacrifice a creature", CostSpansTest), only a part of the source itself takes its verb ("Sacrifice this artifact"); so the sacrifice
    // of another creature sits at "another creature", after "{B}{G}" (CR 602.1a: the cost is everything before the colon)
    @Test
    fun izoniThousandEyed() {
        val printed = card(
            name = "Yzalla, Hundred-Gazed",
            cost = "{2}{B}{B}{G}{G}",
            type = "Legendary Creature — Elf Shaman",
            pt = "2/3",
            text = """
                Undergrowth — When Yzalla enters, create a 1/1 black and green Insect creature token for each creature card in your graveyard.
                {B}{G}, Sacrifice another creature: You gain 1 life and draw a card.
            """,
        )
        printed parsesTo abilities(
            triggered(entersSelf, create(creatureToken("Insect", listOf(Color.Black, Color.Green), 1, 1), creatureCards), abilityWord = word),
            activated(cost(mana("{B}{G}"), sacrificeA(and(another, creature))), gainLife(1), draw(1)),
        )
        val activated = OracleParser.parse(printed).abilities.filterIsInstance<Ability.Activated>().single()
        assertEquals(listOf("{B}{G}", "another creature"), activated.cost.spans.map { it.of(activated.text!!) })
    }

    // CR 119.3, 608.2h: one life gain of 1 times the creature cards in your graveyard as the trigger resolves
    @Test
    fun kraulForagers() = card(
        name = "Tunnelhive Gleaners",
        cost = "{4}{G}",
        type = "Creature — Insect Scout",
        pt = "4/4",
        text = "Undergrowth — When this creature enters, you gain 1 life for each creature card in your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You, creatureCards)), abilityWord = word),
    )

    // CR 701.23a, 608.2h: the search's limit is the creature cards in your graveyard as it resolves; a black card (CR 105.2) revealed
    // (CR 701.20a), put into your hand, then the library shuffled (CR 701.24a)
    @Test
    fun mausoleumSecrets() = card(
        name = "Ossuary Confidences",
        cost = "{1}{B}",
        type = "Instant",
        text = "Undergrowth — Search your library for a black card with mana value less than or equal to the number of creature cards in your graveyard, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            search(and(ObjectFilter.OfColor(Color.Black), ObjectFilter.ManaValue(Comparison.AtMost, creatureCards)), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ).undergrowth(),
    )

    // CR 601.2f, 118.7: the generic part of the cost is {1} less for each creature card in your graveyard as the total cost is
    // determined; CR 603.6a, 115.1: a target land card in your graveyard returned to the battlefield
    @Test
    fun molderhulk() = card(
        name = "Mulchbrute",
        cost = "{7}{B}{G}",
        type = "Creature — Fungus Zombie",
        pt = "6/6",
        text = """
            Undergrowth — This spell costs {1} less to cast for each creature card in your graveyard.
            When this creature enters, return target land card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, creatureCards))).undergrowth(),
        triggered(entersSelf, move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(land)))),
    )

    // CR 702.111a (menace), 611.2c, 608.2h: the target gains menace and gets +X/+0 until end of turn, X the creature cards in your graveyard
    // as the trigger resolves
    @Test
    fun moodmarkPainter() = card(
        name = "Gloomsign Artisan",
        cost = "{2}{B}{B}",
        type = "Creature — Human Shaman",
        pt = "2/3",
        text = "Undergrowth — When this creature enters, target creature gains menace and gets +X/+0 until end of turn, where X is the number of creature cards in your graveyard. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        triggered(entersSelf, untilEndOfTurn(target("creature"), has(Keyword.Menace), Mechanic.ModifyPowerToughness(creatureCards, n(0))),
            targets = listOf(creatureSlot), abilityWord = word),
    )

    // CR 611.2c, 608.2h: -X/-X until end of turn, X the creature cards in your graveyard as it resolves; CR 614.1a, 700.4: a replacement
    // until end of turn, the target exiled instead of dying, whatever kills it this turn
    @Test
    fun necroticWound() = card(
        name = "Putrid Laceration",
        cost = "{B}",
        type = "Instant",
        text = "Undergrowth — Target creature gets -X/-X until end of turn, where X is the number of creature cards in your graveyard. If that creature would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(creatureCards, -1), Value.Times(creatureCards, -1))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn)),
            targets = listOf(creatureSlot),
        ).undergrowth(),
    )

    // CR 614.1c, 122.6: "a number of +1/+1 counters equal to the number of creature cards" is the same as "a counter for each" of them
    @Test
    fun rhizomeLurcher() = card(
        name = "Rootcrawl Shambler",
        cost = "{2}{B}{G}",
        type = "Creature — Fungus Zombie",
        pt = "2/2",
        text = "Undergrowth — This creature enters with a number of +1/+1 counters on it equal to the number of creature cards in your graveyard.",
    ) parsesTo abilities(
        entersWithCountersForCreatureCards,
    )

    // CR 702.20a (vigilance), 611.2c, 608.2h: +X/+X with X fixed as the trigger resolves; CR 509.1b: at most one blocker
    @Test
    fun vigorsporeWurm() = card(
        name = "Thrivespore Wurm",
        cost = "{5}{G}",
        type = "Creature — Wurm",
        pt = "6/4",
        text = """
            Undergrowth — When this creature enters, target creature gains vigilance and gets +X/+X until end of turn, where X is the number of creature cards in your graveyard.
            This creature can't be blocked by more than one creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, untilEndOfTurn(target("creature"), has(Keyword.Vigilance), Mechanic.ModifyPowerToughness(creatureCards, creatureCards)),
            targets = listOf(creatureSlot), abilityWord = word),
        static(Mechanic.MaximumBlockers(1)),
    )
}
