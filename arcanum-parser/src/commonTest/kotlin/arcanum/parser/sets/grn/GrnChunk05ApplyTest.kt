package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 05: power/toughness changes and keywords until end of turn: three target words on one spell, cast triggers pumping by a
 * spell's mana value, a once-each-turn discard cost, creatures with defender that can't block, a pay-or-not attack trigger, guildmages,
 * two split cards. The test cards are invented, with the real cards' oracle text. */
class GrnChunk05ApplyTest {
    private val creatureSlot = slot("creature", creature)
    private val instantOrSorcery = or(instant, sorcery)
    private val thatSpell = Objects.EventObject(EventRole.Object)

    // CR 115.3: three instances of "target", so three slots; the same creature may be chosen for each
    @Test
    fun bountyOfMight() = card(
        name = "Thrice-Blessed Vigor",
        cost = "{4}{G}{G}",
        type = "Instant",
        text = """
            Target creature gets +3/+3 until end of turn.
            Target creature gets +3/+3 until end of turn.
            Target creature gets +3/+3 until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 3, 3),
            pump(target("second creature"), 3, 3),
            pump(target("third creature"), 3, 3),
            targets = listOf(creatureSlot, slot("second creature", creature), slot("third creature", creature)),
        ),
    )

    // CR 602.1, 611.2c (the creatures you control as it resolves), 702.19a; CR 111.1 (a token with vigilance)
    @Test
    fun conclaveGuildmage() = card(
        name = "Grovewarden Guildmage",
        cost = "{G}{W}",
        type = "Creature — Elf Cleric",
        pt = "2/2",
        text = """
            {G}, {T}: Creatures you control gain trample until end of turn.
            {5}{W}, {T}: Create a 2/2 green and white Elf Knight creature token with vigilance.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{G}"), tap), gains(Objects.Each(creatureYouControl), Keyword.Trample)),
        activated(cost(mana("{5}{W}"), tap), create(creatureToken("Elf Knight", listOf(Color.Green, Color.White), 2, 2, listOf(Keyword.Vigilance)))),
    )

    // CR 603.2, 202.3: X is the cast spell's mana value
    @Test
    fun erraticCyclops() = card(
        name = "Wild-Eyed Cyclops",
        cost = "{3}{R}",
        type = "Creature — Cyclops Shaman",
        pt = "0/8",
        text = """
            Trample
            Whenever you cast an instant or sorcery spell, this creature gets +X/+0 until end of turn, where X is that spell's mana value.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(youCast(instantOrSorcery), untilEndOfTurn(Objects.Self,
            Mechanic.ModifyPowerToughness(Value.Of(NumericProperty.ManaValue, thatSpell, Combine.Single), n(0)))),
    )

    // CR 602.5b: once each turn; CR 701.9a: the discarded card is a creature card from your hand
    @Test
    fun erstwhileTrooper() = card(
        name = "Bygone Trooper",
        cost = "{1}{B}{G}",
        type = "Creature — Zombie Soldier",
        pt = "2/2",
        text = "Discard a creature card: This creature gets +2/+2 and gains trample until end of turn. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(CostPart.Discard(CostObjects.Choose(creature, count = n(1)))), pump(Objects.Self, 2, 2, has(Keyword.Trample)),
            rules = anyTime.copy(perTurn = 1)),
    )

    // CR 603.2
    @Test
    fun fireUrchin() = card(
        name = "Ember Urchin",
        cost = "{1}{R}",
        type = "Creature — Elemental",
        pt = "1/3",
        text = """
            Trample
            Whenever you cast an instant or sorcery spell, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(youCast(instantOrSorcery), pump(Objects.Self, 1, 0)),
    )

    // CR 509.1b, 611.2c (not a change of characteristics: every creature with defender this turn)
    @Test
    fun goblinLocksmith() = card(
        name = "Goblin Latchpicker",
        cost = "{1}{R}",
        type = "Creature — Goblin Rogue",
        pt = "2/1",
        text = "Whenever this creature attacks, creatures with defender can't block this turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(Objects.Each(and(creature, kw(Keyword.Defender))), Mechanic.CantBlock(attackers = ObjectFilter.Any))),
    )

    // CR 709.1: two halves, each its own spell
    @Test
    fun integrityIntervention() = cardFaces(
        Layout.Split,
        card(
            name = "Probity",
            cost = "{R/W}",
            type = "Instant",
            text = "Target creature gets +2/+2 until end of turn.",
        ) to abilities(
            spell(pump(target("creature"), 2, 2), targets = listOf(creatureSlot)),
        ),
        card(
            name = "Interdiction",
            cost = "{2}{R}{W}",
            type = "Instant",
            text = "Interdiction deals 3 damage to any target and you gain 3 life.",
        ) to abilities(
            spell(damage(3, toAny), gainLife(3), targets = listOf(anyTarget)),
        ),
    )

    // CR 608.2h: the count is taken as it resolves
    @Test
    fun mightOfTheMasses() = card(
        name = "Strength of Throngs",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +1/+1 until end of turn for each creature you control.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl))),
            targets = listOf(creatureSlot)),
    )

    // CR 603.6a
    @Test
    fun rubblebeltBoar() = card(
        name = "Rubblefield Boar",
        cost = "{3}{R}",
        type = "Creature — Boar",
        pt = "3/3",
        text = "When this creature enters, target creature gets +2/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 0), targets = listOf(creatureSlot)),
    )

    // CR 508.1m, 117.12 (pay as it resolves); "it" is this creature
    @Test
    fun skylineScout() = card(
        name = "Rooftop Scout",
        cost = "{1}{W}",
        type = "Creature — Human Scout",
        pt = "2/1",
        text = "Whenever this creature attacks, you may pay {1}{W}. If you do, it gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost(mana("{1}{W}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), gains(Objects.Self, Keyword.Flying))),
    )

    // CR 603.2, 509.1b
    @Test
    fun smeltWardMinotaur() = card(
        name = "Forge-Ward Minotaur",
        cost = "{2}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = "Whenever you cast an instant or sorcery spell, target creature an opponent controls can't block this turn.",
    ) parsesTo abilities(
        triggered(youCast(instantOrSorcery),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 709.1; CR 702.2 (deathtouch)
    @Test
    fun statusStatue() = cardFaces(
        Layout.Split,
        card(
            name = "Stature",
            cost = "{B/G}",
            type = "Instant",
            text = "Target creature gets +1/+1 and gains deathtouch until end of turn.",
        ) to abilities(
            spell(pump(target("creature"), 1, 1, has(Keyword.Deathtouch)), targets = listOf(creatureSlot)),
        ),
        card(
            name = "Statuary",
            cost = "{2}{B}{G}",
            type = "Instant",
            text = "Destroy target artifact, creature, or enchantment.",
        ) to abilities(
            spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, creature, enchantment)))),
        ),
    )

    // CR 702.110a (menace), 611.2c
    @Test
    fun swarmGuildmage() = card(
        name = "Hive Guildmage",
        cost = "{B}{G}",
        type = "Creature — Elf Shaman",
        pt = "2/2",
        text = """
            {4}{B}, {T}: Creatures you control get +1/+0 and gain menace until end of turn. (They can't be blocked except by two or more creatures.)
            {1}{G}, {T}: You gain 2 life.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{4}{B}"), tap), pump(Objects.Each(creatureYouControl), 1, 0, has(Keyword.Menace))),
        activated(cost(mana("{1}{G}"), tap), gainLife(2)),
    )

    // CR 608.2h: the attacking creatures you control are counted as it resolves
    @Test
    fun takeHeart() = card(
        name = "Gather Heart",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. You gain 1 life for each attacking creature you control.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), Step.Do(Effect.GainLife(Players.You, count(and(attacking, creature, you)))),
            targets = listOf(creatureSlot)),
    )

    // CR 603.6a
    @Test
    fun tenthDistrictGuard() = card(
        name = "Ninth District Guard",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "When this creature enters, target creature gets +0/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 0, 1), targets = listOf(creatureSlot)),
    )

    // CR 602.2b, 601.2c: the target is chosen before the sacrifice is paid, so "another" excludes this creature
    @Test
    fun torchCourier() = card(
        name = "Brand Courier",
        cost = "{R}",
        type = "Creature — Goblin",
        pt = "1/1",
        text = """
            Haste
            Sacrifice this creature: Another target creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(sacrificeSelf), gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 508.1m, 611.2c
    @Test
    fun vedalkenMesmerist() = card(
        name = "Vedalken Beguiler",
        cost = "{1}{U}",
        type = "Creature — Vedalken Wizard",
        pt = "2/1",
        text = "Whenever this creature attacks, target creature an opponent controls gets -2/-0 until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, pump(target("creature"), -2, 0), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
