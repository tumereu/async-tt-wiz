package arcanum.parser.sets.dka

import arcanum.api.Affected
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 07: milling, lands with a second ability, additional costs, and effects until end of turn. */
class DkaChunk07MillCostsPumpsTest {
    private val eachOfYours = Objects.Each(creatureYouControl)
    private val sacrificed = Objects.Bound("sacrificed")
    private val cantBlock = Mechanic.CantBlock(attackers = ObjectFilter.Any)

    // ---- Mill (CR 701.17)

    // CR 603.6a, 701.17a, 702.93a
    @Test
    fun gravewrightsColossus() = card(
        name = "Gravewright's Colossus",
        cost = "{4}{U}{U}",
        type = "Creature — Zombie Horror",
        pt = "5/5",
        text = """
            When this creature enters, target player mills five cards.
            Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, mill(5, Players.Target("player")), targets = listOf(targetPlayer)),
        Keyword.Undying,
    )

    // CR 510.3a, 701.17a: "that player" is the player dealt the damage
    @Test
    fun keeningWisp() = card(
        name = "Keening Wisp",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "1/1",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, that player mills two cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, mill(2, Players.EventPlayer)),
    )

    // CR 608.2c: one spell, its instructions in order; you draw, whoever milled
    @Test
    fun mindRinse() = card(
        name = "Mind Rinse",
        cost = "{U}",
        type = "Instant",
        text = """
            Target player mills two cards.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(mill(2, Players.Target("player")), draw(1), targets = listOf(targetPlayer)),
    )

    // ---- Lands with a second ability (CR 602.1, 605.1a)

    // CR 602.2b, 118.3
    @Test
    fun gallowsThicket() = card(
        name = "Gallows Thicket",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}{B}{G}, {T}, Sacrifice a creature: Draw a card.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}{B}{G}"), tap, sacrificeA(creature)), draw(1)),
    )

    // CR 608.2c: picked at random as the ability resolves, not a target
    @Test
    fun mourningFen() = card(
        name = "Mourning Fen",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}, {T}, Sacrifice this land: Return a creature card at random from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{3}"), tap, sacrificeSelf),
            Step.Bind(Objects.Random(Objects.Each(inYourGraveyard(creature)), n(1)), "chosen"),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 611.2c, 702.2, 702.15
    @Test
    fun cryptOfTheSeraph() = card(
        name = "Crypt of the Seraph",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}{W}{B}, {T}: Creatures you control gain deathtouch and lifelink until end of turn.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}{W}{B}"), tap), gains(eachOfYours, Keyword.Deathtouch, Keyword.Lifelink)),
    )

    // ---- Additional costs (CR 118.8, 601.2b)

    // CR 608.2h: the sacrificed creature's power as it last existed on the battlefield
    @Test
    fun castDownTheFallen() = card(
        name = "Cast Down the Fallen",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Cast Down the Fallen deals damage equal to the sacrificed creature's power to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(damage(power(sacrificed), toAny), targets = listOf(anyTarget)),
    )

    // CR 614.1d
    @Test
    fun necklessStitchwork() = card(
        name = "Neckless Stitchwork",
        cost = "{2}{U}",
        type = "Creature — Zombie Warrior",
        pt = "3/6",
        text = """
            As an additional cost to cast this spell, exile a creature card from your graveyard.
            This creature enters tapped.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)))),
        entersTapped,
    )

    // ---- Effects on creatures (CR 611.2)

    // CR 611.2c, 613.4c
    @Test
    fun braceTheGates() = card(
        name = "Brace the Gates",
        cost = "{2}{W}",
        type = "Instant",
        text = "Creatures you control get +0/+4 until end of turn.",
    ) parsesTo abilities(
        spell(pump(eachOfYours, 0, 4)),
    )

    // CR 611.2a, 613.1b: no duration is stated, so the control lasts for the rest of the game
    @Test
    fun charmerOfCrowds() = card(
        name = "Charmer of Crowds",
        cost = "{3}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = "{T}: Gain control of target creature with power less than or equal to the number of creatures you control.",
    ) parsesTo abilities(
        activated(cost(tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.AtMost, count(creatureYouControl)))))),
    )

    // CR 702.8a, 603.6a
    @Test
    fun thornpackLeader() = card(
        name = "Thornpack Leader",
        cost = "{3}{G}",
        type = "Creature — Wolf",
        pt = "3/3",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 608.2h: whether the sacrificed creature was a Human as it last existed; CR 702.12a
    @Test
    fun emberwrathCountess() = card(
        name = "Emberwrath Countess",
        cost = "{2}{B}{R}",
        type = "Creature — Vampire Noble",
        pt = "4/1",
        text = """
            Flying, haste
            Sacrifice a creature: This creature gains indestructible until end of turn. If the sacrificed creature was a Human, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        activated(cost(sacrificeA(creature, preBind = "sacrificed")),
            gains(Objects.Self, Keyword.Indestructible),
            ifThen(Condition.ObjectMatches(sacrificed, sub("Human")), counters(Objects.Self))),
    )

    // CR 608.2h
    @Test
    fun emberwrathInquisitor() = card(
        name = "Emberwrath Inquisitor",
        cost = "{2}{B}",
        type = "Creature — Vampire",
        pt = "2/1",
        text = "Sacrifice a creature: This creature gains flying until end of turn. If the sacrificed creature was a Human, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(creature, preBind = "sacrificed")),
            gains(Objects.Self, Keyword.Flying),
            ifThen(Condition.ObjectMatches(sacrificed, sub("Human")), counters(Objects.Self))),
    )

    // CR 603.6a, 613.4c
    @Test
    fun fenbogBonehurler() = card(
        name = "Fenbog Bonehurler",
        cost = "{4}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "When this creature enters, target creature gets -2/-2 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), -2, -2), targets = listOf(slot("creature", creature))),
    )

    // CR 115.6 (up to two targets: none, one or two), 509.1b
    @Test
    fun crimsonWarmarshal() = card(
        name = "Crimson Warmarshal",
        cost = "{5}{R}",
        type = "Creature — Vampire Warrior",
        pt = "4/4",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            When this creature enters, up to two target creatures can't block this turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf, untilEndOfTurn(target("creatures"), cantBlock), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 611.2c, 613.4c
    @Test
    fun moonscaleWyrm() = card(
        name = "Moonscale Wyrm",
        cost = "{3}{R}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            {R}: Each creature you control gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{R}"), pump(eachOfYours, 1, 0)),
    )

    // CR 702.93a
    @Test
    fun restlessMalice() = card(
        name = "Restless Malice",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gains undying until end of turn. (When it dies, if it had no +1/+1 counters on it, return it to the battlefield under its " +
            "owner's control with a +1/+1 counter on it.)",
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Undying), targets = listOf(slot("creature", creature))),
    )
}
