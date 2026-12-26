package arcanum.parser.sets.akh

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 12: evasion, uncounterable spells, cost changes, tokens and damage. Invented names, the real cards' oracle text. */
class AkhChunk12CostsTokensDamageTest {
    private val warrior: TokenSpec = creatureToken("Warrior", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Vigilance))
    private val youCastACreatureSpell: Trigger = youCast(creature)

    /** "[Color] creature spells you cast cost {1} less to cast." (CR 601.2f) */
    private fun creatureSpellsCostLess(color: Color): Ability = static(Mechanic.CostChange(
        and(ObjectFilter.OfColor(ColorRef.Literal(color)), creature, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1))))

    /** "This spell costs {[mana]} less to cast [times]" (CR 601.2f) */
    private fun thisCostsLess(mana: String, times: Value = n(1), condition: Condition? = null): Ability =
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse(mana)!!, times)), condition = condition)

    /** "When a Cartouche you control enters, return this enchantment to its owner's hand." */
    private val returnsWithACartouche: Ability = triggered(enters(and(sub("Cartouche"), you)), move(Objects.Self, Zone.Hand))

    // CR 509.1b
    @Test
    fun slitherBlade() = card(
        name = "Dune Slitherer",
        cost = "{U}",
        type = "Creature — Snake Rogue",
        pt = "1/2",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
    )

    // CR 101.2, 113.6 (the first ability works on the Stack), 701.6a
    @Test
    fun prowlingSerpopard() = card(
        name = "Prowling Hoodcat",
        cost = "{1}{G}{G}",
        type = "Creature — Cat Snake",
        pt = "4/3",
        text = """
            This spell can't be countered.
            Creature spells you control can't be countered.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(creature, spellFilter, you))),
    )

    // CR 601.2f, 700.4 (dies)
    @Test
    fun bonePicker() = card(
        name = "Marrow Pecker",
        cost = "{3}{B}",
        type = "Creature — Bird",
        pt = "3/2",
        text = """
            This spell costs {3} less to cast if a creature died this turn.
            Flying, deathtouch
        """,
    ) parsesTo abilities(
        thisCostsLess("{3}", condition = Condition.HappenedThisTurn(
            EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
        Keyword.Flying,
        Keyword.Deathtouch,
    )

    // CR 601.2f, 601.2i (triggers as the spell is cast), 119.3
    @Test
    fun bontusMonument() = card(
        name = "Kemsa's Monument",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            Black creature spells you cast cost {1} less to cast.
            Whenever you cast a creature spell, each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        creatureSpellsCostLess(Color.Black),
        triggered(youCastACreatureSpell, loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 601.2f
    @Test
    fun crypticSerpent() = card(
        name = "Rune-Scaled Serpent",
        cost = "{5}{U}{U}",
        type = "Creature — Serpent",
        pt = "6/5",
        text = "This spell costs {1} less to cast for each instant and sorcery card in your graveyard.",
    ) parsesTo abilities(
        thisCostsLess("{1}", times = count(inYourGraveyard(or(instant, sorcery)))),
    )

    // CR 601.2f, 601.2i, 118.12
    @Test
    fun hazoretsMonument() = card(
        name = "Sekhara's Monument",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            Red creature spells you cast cost {1} less to cast.
            Whenever you cast a creature spell, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        creatureSpellsCostLess(Color.Red),
        triggered(youCastACreatureSpell,
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
    )

    // CR 601.2f, 601.2i, 502.3
    @Test
    fun kefnetsMonument() = card(
        name = "Ibisar's Monument",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            Blue creature spells you cast cost {1} less to cast.
            Whenever you cast a creature spell, target creature an opponent controls doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        creatureSpellsCostLess(Color.Blue),
        triggered(youCastACreatureSpell,
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 601.2f, 601.2i, 111.4
    @Test
    fun oketrasMonument() = card(
        name = "Bastara's Monument",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            White creature spells you cast cost {1} less to cast.
            Whenever you cast a creature spell, create a 1/1 white Warrior creature token with vigilance.
        """,
    ) parsesTo abilities(
        creatureSpellsCostLess(Color.White),
        triggered(youCastACreatureSpell, create(warrior)),
    )

    // CR 601.2f, 601.2i, 611.2a
    @Test
    fun rhonassMonument() = card(
        name = "Kobraxis's Monument",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            Green creature spells you cast cost {1} less to cast.
            Whenever you cast a creature spell, target creature you control gets +2/+2 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        creatureSpellsCostLess(Color.Green),
        triggered(youCastACreatureSpell, pump(target("creature"), 2, 2, has(Keyword.Trample)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 603.6c, 700.4, 111.4
    @Test
    fun doomedDissenter() = card(
        name = "Damned Protester",
        cost = "{1}{B}",
        type = "Creature — Human",
        pt = "1/1",
        text = "When this creature dies, create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
    )

    // CR 603.2c, 122.6: once for each creature counters are put on (oneOrMore without acrossHolders), "that many" = the counters put on that
    // one; audit (unsure) false alarm, also for the player who puts the counters a creature enters with (its controller, CR 122.6a)
    @Test
    fun nestOfScarabs() = card(
        name = "Scarab Warren",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "Whenever you put one or more -1/-1 counters on a creature, create that many 1/1 black Insect creature tokens.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.CountersPut(creature, m1m1, causedBy = you)), oneOrMore = true),
            create(creatureToken("Insect", listOf(Color.Black), 1, 1), count = Value.EventAmount)),
    )

    // CR 603.4 (intervening if), 111.4
    @Test
    fun supplyCaravan() = card(
        name = "Dromedary Train",
        cost = "{4}{W}",
        type = "Creature — Camel",
        pt = "3/5",
        text = "When this creature enters, if you control a tapped creature, create a 1/1 white Warrior creature token with vigilance.",
    ) parsesTo abilities(
        triggered(entersSelf, create(warrior), interveningIf = Condition.Exists(and(tapped, creature, you), atLeast = 1)),
    )

    // CR 603.6a, 111.4, 400.3
    @Test
    fun trialOfStrength() = card(
        name = "Ordeal of Might",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            When this enchantment enters, create a 4/2 green Beast creature token.
            When a Cartouche you control enters, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Beast", listOf(Color.Green), 4, 2))),
        returnsWithACartouche,
    )

    // CR 603.6a, 115.1, 120.1
    @Test
    fun sunscorchedDesert() = card(
        name = "Sunbaked Waste",
        cost = null,
        type = "Land — Desert",
        text = """
            When this land enters, it deals 1 damage to target player or planeswalker.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(1, Recipients(target = "player or planeswalker")), targets = listOf(TargetSlot("player or planeswalker",
            TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
        tapForColorless,
    )

    // CR 603.6a, 115.4, 400.3
    @Test
    fun trialOfZeal() = card(
        name = "Ordeal of Fervor",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, it deals 3 damage to any target.
            When a Cartouche you control enters, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toAny), targets = listOf(anyTarget)),
        returnsWithACartouche,
    )

    // CR 107.3i, 608.2h (X counted as it resolves)
    @Test
    fun warfireJavelineer() = card(
        name = "Warblaze Hurler",
        cost = "{3}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = "When this creature enters, it deals X damage to target creature an opponent controls, where X is the number of instant and sorcery cards in your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, damage(count(inYourGraveyard(or(instant, sorcery))), toObjects(target("creature"))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
