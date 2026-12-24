package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 10: create-token. Creature tokens made by spells, activated abilities, enters/dies/upkeep/cast triggers and Saga chapters
 * (CR 111.1, 111.4), a token copy of the source (CR 707.2, 111.1), and costs that tap X Knights or exile a card from your graveyard (CR 118.3).
 */
class DomChunk10CreateTokenTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val knight = creatureToken("Knight", listOf(Color.White), 2, 2, abilities = listOf(Keyword.Vigilance))
    private val saproling = creatureToken("Saproling", listOf(Color.Green), 1, 1)
    private val historic = or(artifact, legendary, sub("Saga"))
    private val yourUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.You)

    // CR 702.20 (vigilance), 111.4; CR 107.3a, 601.2b: X is chosen as the ability is activated, so "power X or less" restricts its target
    // (CR 601.2c) and the cost taps exactly X Knights (CR 118.3)
    @Test
    fun aryelKnightOfWindgrace() = card(
        name = "Selvane, Knight of Gracewind",
        cost = "{2}{W}{B}",
        type = "Legendary Creature — Human Knight",
        pt = "4/4",
        text = """
            Vigilance
            {2}{W}, {T}: Create a 2/2 white Knight creature token with vigilance.
            {B}, {T}, Tap X untapped Knights you control: Destroy target creature with power X or less.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(mana("{2}{W}"), tap), create(knight)),
        Ability.Activated(cost(mana("{B}"), tap, CostPart.TapObjects(CostObjects.Choose(sub("Knight"), count = Value.Announced("X")))),
            Instructions(targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.AtMost, Value.Announced("X"))))),
                steps = listOf(destroy(target("creature"))), announced = listOf("X")), anyTime),
    )

    // CR 700.4, 603.6c: a leaves-the-battlefield trigger of the creature dying
    @Test
    fun deathbloomThallid() = card(
        name = "Gravebloom Sporeling",
        cost = "{2}{B}",
        type = "Creature — Fungus",
        pt = "3/2",
        text = "When this creature dies, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(saproling)),
    )

    // CR 118.3, 406.1: the exiled card comes from your own graveyard; CR 701.21a: sacrificing two Saprolings is a cost
    @Test
    fun fungalPlots() = card(
        name = "Mycelial Tillage",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            {1}{G}, Exile a creature card from your graveyard: Create a 1/1 green Saproling creature token.
            Sacrifice two Saprolings: You gain 2 life and draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)), create(saproling)),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(sub("Saproling"), count = n(2)))), gainLife(2), draw(1)),
    )

    // CR 714.2b, 714.3b (chapter abilities); CR 611.2c: III affects only the Knights you control as it resolves
    @Test
    fun historyOfBenalia() = card(
        name = "Chronicle of Valemark",
        cost = "{1}{W}{W}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Create a 2/2 white Knight creature token with vigilance.
            III — Knights you control get +2/+1 until end of turn.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), create(knight)),
        chapter(3, pump(Objects.Each(and(sub("Knight"), you)), 2, 1)),
    )

    // CR 700.6 (historic), 603.2; CR 608.2c: "If you do" checks the optional payment; CR 707.2, 111.1: a token copy of this creature
    @Test
    fun mishrasSelfReplicator() = card(
        name = "Thranwright Self-Copier",
        cost = "{5}",
        type = "Artifact Creature — Assembly-Worker",
        pt = "2/2",
        text = "Whenever you cast a historic spell, you may pay {1}. If you do, create a token that's a copy of this creature. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(youCast(historic),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(TokenSpec.CopyOf(Objects.Self)))),
    )

    // CR 714.2b; CR 111.4: a token with a quoted trigger; CR 701.21a: "If you can't" = no other creature was sacrificed; CR 608.2c: "this
    // token" is the damage source
    @Test
    fun riteOfBelzenlok() = card(
        name = "Ritual of the Hollow Pit",
        cost = "{2}{B}{B}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Create two 0/1 black Cleric creature tokens.
            III — Create a 6/6 black Demon creature token with flying, trample, and "At the beginning of your upkeep, sacrifice another creature. If you can't, this token deals 6 damage to you."
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), create(creatureToken("Cleric", listOf(Color.Black), 0, 1), n(2))),
        chapter(3, create(creatureToken("Demon", listOf(Color.Black), 6, 6, abilities = listOf(
            Keyword.Flying,
            Keyword.Trample,
            triggered(yourUpkeep,
                Step.Choose(arcanum.api.Choice.Objects(and(another, creature, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                ifThen(Condition.Not(Condition.NonEmpty("sacrificed")), damage(6, Recipients(players = Players.You)))),
        )), bind = "token")),
    )

    // CR 603.6a; CR 701.21a: sacrificing a Goblin is a cost; CR 115.4 (any target)
    @Test
    fun siegeGangCommander() = card(
        name = "Warband Rabble-Chief",
        cost = "{3}{R}{R}",
        type = "Creature — Goblin",
        pt = "2/2",
        text = """
            When this creature enters, create three 1/1 red Goblin creature tokens.
            {1}{R}, Sacrifice a Goblin: This creature deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(3))),
        activated(cost(mana("{1}{R}"), sacrificeA(sub("Goblin"))), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 111.1, 111.4
    @Test
    fun sporeSwarm() = card(
        name = "Sporecloud Burst",
        cost = "{3}{G}",
        type = "Instant",
        text = "Create three 1/1 green Saproling creature tokens.",
    ) parsesTo abilities(
        spell(create(saproling, n(3))),
    )

    // CR 503.1a, 603.2: "each upkeep" triggers in every player's upkeep, the token made under its controller's control
    @Test
    fun verdantForce() = card(
        name = "Evergrove Titan",
        cost = "{5}{G}{G}{G}",
        type = "Creature — Elemental",
        pt = "7/7",
        text = "At the beginning of each upkeep, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), create(saproling)),
    )

    // CR 603.6a
    @Test
    fun yavimayaSapherd() = card(
        name = "Llanowood Sporeherd",
        cost = "{2}{G}",
        type = "Creature — Fungus",
        pt = "2/2",
        text = "When this creature enters, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(saproling)),
    )
}
