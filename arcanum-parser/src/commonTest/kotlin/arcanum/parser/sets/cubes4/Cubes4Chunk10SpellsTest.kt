package arcanum.parser.sets.cubes4

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Ability
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.m12.*
import kotlin.test.Test

/** CUBES4 chunk 10: spells. */
class Cubes4Chunk10SpellsTest {
    private val x: Value = Value.Announced("X")

    /** "Counter target spell unless its controller pays [cost]." (CR 118.12a) */
    private fun counterUnlessPays(cost: String): Array<Step> = arrayOf(
        Step.Pay(manaCost(cost), payer = Players.ControllerOf(target("spell")), bind = "paid"),
        ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))))

    // CR 107.3a, 608.2c: "all other creatures": all but the tokens it made
    @Test
    fun regimentsUprising() = card(
        name = "Regiment's Uprising",
        cost = "{X}{W}{W}",
        type = "Sorcery",
        text = "Create X 1/1 white Soldier creature tokens. If X is 5 or more, destroy all other creatures.",
    ) parsesTo abilities(
        spell(
            create(soldier, x, bind = "tokens"),
            ifThen(Condition.Compare(x, Comparison.AtLeast, n(5)), destroy(Objects.Each(and(creature, not(ObjectFilter.Is(Objects.Bound("tokens"))))))),
            announced = listOf("X"),
        ),
    )

    // CR 702.29c, 118.12a
    @Test
    fun entangleThePlot() = card(
        name = "Entangle the Plot",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Counter target spell unless its controller pays {3}.
            Cycling {2}{U} ({2}{U}, Discard this card: Draw a card.)
            When you cycle this card, you may counter target spell unless its controller pays {1}.
        """,
    ) parsesTo abilities(
        spell(*counterUnlessPays("{3}"), targets = listOf(slot("spell", spellFilter))),
        Keyword.Cycling(manaCost("{2}{U}")),
        triggered(on(EventPattern.Cycle(ObjectFilter.Is(Objects.Self), PlayerFilter.You)), Step.May(counterUnlessPays("{1}").toList(), player = Players.You),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 701.6a, 608.2b
    @Test
    fun brushAside() = card(
        name = "Brush the Idea Aside",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 101.4, 701.21a: each player chooses their own, all sacrificed at once
    @Test
    fun guiltlessOffering() = card(
        name = "Guiltless Offering",
        cost = "{B}",
        type = "Sorcery",
        text = "Each player sacrifices a creature of their choice.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), min = n(1), max = n(1)),
                bind = "sacrificed", chooser = Players.Bound("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
    )

    // CR 120.1: one damage event for both
    @Test
    fun ogrishBombardment() = card(
        name = "Ogrish Bombardment",
        cost = "{1}{R}{R}",
        type = "Instant",
        text = """
            Ogrish Bombardment deals 2 damage to any target and 3 damage to you.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(atOnce(damage(2, toAny), damage(3, Recipients(players = Players.You))), draw(1), targets = listOf(anyTarget)),
    )

    // CR 601.2d, 702.35a
    @Test
    fun furiousOutburst() = card(
        name = "Furious Outburst",
        cost = "{1}{R}{R}{R}",
        type = "Instant",
        text = """
            Furious Outburst deals 4 damage divided as you choose among any number of targets.
            Madness {1}{R}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
        """,
    ) parsesTo abilities(
        spell(damage(Value.DividedShare, toAny), targets = listOf(anyTarget.copy(min = n(0), max = null, divided = n(4)))),
        Keyword.Madness(manaCost("{1}{R}{R}")),
    )

    // CR 305.2
    @Test
    fun scoutTheVale() = card(
        name = "Scout the Vale",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            You may play an additional land this turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(1)), Affected.Players(Players.You), Duration.EndOfTurn)), draw(1)),
    )

    // CR 608.2c, 701.20e, 401.4: looked at after the damage; one to the hand, the rest to the bottom in any order
    @Test
    fun oracularSurge() = card(
        name = "Oracular Surge",
        cost = "{3}{U}{R}",
        type = "Instant",
        text = "Oracular Surge deals 4 damage to any target. Look at the top four cards of your library. Put one of those cards into your hand and the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        spell(
            damage(4, toAny),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1),
            targets = listOf(anyTarget),
        ),
    )

    // CR 702.34a
    @Test
    fun bestialAmbush() = card(
        name = "Bestial Ambush",
        cost = "{2}{G}{G}{G}",
        type = "Instant",
        text = """
            Create a 4/4 green Beast creature token.
            Flashback {2}{G}{G}{G} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Beast", listOf(Color.Green), 4, 4))),
        Keyword.Flashback(manaCost("{2}{G}{G}{G}")),
    )

    // CR 700.2, 615.7
    @Test
    fun gentleOintment() = card(
        name = "Gentle Ointment",
        cost = "{W}",
        type = "Instant",
        text = """
            Choose one —
            • Target player gains 3 life.
            • Prevent the next 3 damage that would be dealt to any target this turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(gainLife(3, Players.Target("player")), targets = listOf(targetPlayer)),
            mode(doing(Effect.PreventDamage(toAny, n(3), from = ObjectFilter.Any, duration = Duration.EndOfTurn)), targets = listOf(anyTarget)),
        ))),
    )
}
