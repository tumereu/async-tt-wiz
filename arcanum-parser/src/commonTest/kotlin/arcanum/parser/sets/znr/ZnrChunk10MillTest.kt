package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 10: mill cards and the Pathway lands. Invented names, the real cards' oracle text. */
class ZnrChunk10MillTest {
    private val opponentHasEightInGraveyard = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
        and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 8)))), atLeast = 1)
    private val rogue = sub("Rogue")

    private fun landFace(name: String, color: String) = card(
        name = name, cost = null, type = "Land", text = "{T}: Add {$color}.",
    ) to abilities(activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))))

    // CR 701.17a (mill), 302.6 / 502.3 (doesn't untap), 608.2c
    @Test
    fun frozenClutch() = card(name = "Frozen Clutch", cost = "{2}{U}", type = "Instant",
        text = """
            Tap target creature. Its controller mills two cards. That creature doesn't untap during its controller's next untap step.
            Draw a card.
        """) parsesTo abilities(spell(
        doing(Effect.Tap(target("creature"))),
        mill(2, Players.ControllerOf(target("creature"))),
        doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")), Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
        draw(1),
        targets = listOf(slot("creature", creature))))

    // CR 510.2, 701.17a, 602.5b (activate only if)
    @Test
    fun skyThiefMerfolk() = card(name = "Sky Thief Merfolk", cost = "{U}", type = "Creature — Merfolk Rogue", pt = "1/1",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, that player mills a card.
            Sacrifice this creature: Draw a card. Activate only if an opponent has eight or more cards in their graveyard.
        """) parsesTo abilities(Keyword.Flying,
        triggered(combatDamageToAPlayer, doing(Effect.Mill(Players.EventPlayer, n(1)))),
        activated(cost(sacrificeSelf), draw(1), rules = ActivationRules(Timing.Any, PlayerFilter.You, condition = opponentHasEightInGraveyard)))

    // CR 701.9a, 701.17a, 119.3
    @Test
    fun mindSiphon() = card(name = "Mind Siphon", cost = "{2}{B}", type = "Sorcery",
        text = "Target opponent discards two cards, mills a card, and loses 1 life. You gain 1 life.") parsesTo abilities(
        spell(discard(2, Players.Target("opponent")), mill(1, Players.Target("opponent")), loseLife(1, Players.Target("opponent")), gainLife(1),
            targets = listOf(targetOpponent)))

    // CR 603.2, 701.17a
    @Test
    fun nimbusSkydancer() = card(name = "Nimbus Skydancer", cost = "{2}{B}", type = "Creature — Human Rogue", pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, target opponent mills two cards.
        """) parsesTo abilities(Keyword.Flash, Keyword.Flying,
        triggered(entersSelf, mill(2, Players.Target("opponent")), targets = listOf(targetOpponent)))

    // CR 508.1c, 509.1b (can't attack or block unless), 701.17a
    @Test
    fun hollowGolem() = card(name = "Hollow Golem", cost = "{3}", type = "Artifact Creature — Golem", pt = "6/6",
        text = """
            This creature can't attack or block unless an opponent has eight or more cards in their graveyard.
            {2}, {T}: Target player mills two cards.
        """) parsesTo abilities(
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(opponentHasEightInGraveyard)),
        activated(Cost(listOf(mana("{2}"), tap)), mill(2, Players.Target("player")), targets = listOf(targetPlayer)))

    // CR 602.2b, 701.26a (a tap cost taps only untapped permanents you control, so the filter names the kind alone; audit false alarm), 701.17a
    @Test
    fun shadowStinger2() = card(name = "Night Stinger", cost = "{2}{B}", type = "Creature — Vampire Rogue", pt = "1/4",
        text = """
            Tap another untapped Rogue you control: This creature gains deathtouch until end of turn.
            Whenever this creature deals combat damage to a player, that player mills three cards.
        """) parsesTo abilities(
        activated(Cost(listOf(CostPart.TapObjects(CostObjects.Choose(and(another, rogue), count = Value.Fixed(1))))), gains(Objects.Self, Keyword.Deathtouch)),
        triggered(combatDamageToAPlayer, doing(Effect.Mill(Players.EventPlayer, n(3)))))

    // CR 611.3a (a static ability), 508.1m ("one or more … attack"), 701.17a
    @Test
    fun soaringMindThief() = card(name = "Soaring Mind Thief", cost = "{U}{B}", type = "Creature — Human Rogue", pt = "1/3",
        text = """
            Flash
            Flying
            As long as an opponent has eight or more cards in their graveyard, Rogues you control get +1/+0.
            Whenever one or more Rogues you control attack, each opponent mills two cards.
        """) parsesTo abilities(Keyword.Flash, Keyword.Flying,
        static(pt(1, 0), affects = Objects.Each(and(rogue, you)), condition = opponentHasEightInGraveyard),
        triggered(Trigger.On(EventPattern.Attack(and(rogue, you)), oneOrMore = true), mill(2, Players.Each(PlayerFilter.Opponent))))

    // CR 603.2, 608.2c ("its controller" is the target's controller), 701.17a
    @Test
    fun zulaDuelist() = card(name = "Zula Duelist", cost = "{U}", type = "Creature — Human Rogue", pt = "1/1",
        text = """
            Flash
            When this creature enters, up to one target creature gets -2/-0 until end of turn. Its controller mills two cards.
        """) parsesTo abilities(Keyword.Flash,
        triggered(entersSelf, pump(target("creature"), -2, 0), mill(2, Players.ControllerOf(target("creature"))),
            targets = listOf(slot("creature", creature, min = 0))))

    // CR 712.2, 305.2 (Pathways)
    @Test
    fun branchPathway() = cardFaces(Layout.ModalDoubleFaced, landFace("Branchloft Rise", "G"), landFace("Boulderloft Rise", "W"))

    @Test
    fun clearPathway() = cardFaces(Layout.ModalDoubleFaced, landFace("Clearwater Rise", "U"), landFace("Murkwater Rise", "B"))

    // CR 712.2, 712.8 (a land's back face), 305.7
    @Test
    fun tangledFlora() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Tangled Floraform", cost = "{1}{G}", type = "Creature — Elemental", pt = "1/1", text = "{T}: Add {G}.")
            to abilities(activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}")!!)))),
        card(name = "Tangled Dale", cost = null, type = "Land", text = """
            This land enters tapped.
            {T}: Add {G}.
        """) to abilities(entersTapped, activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}")!!)))),
    )
}
