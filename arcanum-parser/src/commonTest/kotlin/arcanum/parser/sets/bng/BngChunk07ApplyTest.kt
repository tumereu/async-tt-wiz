package arcanum.parser.sets.bng

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 07: what spells and abilities make of creatures for a while (CR 611.2). */
class BngChunk07ApplyTest {
    private val oneCreature = listOf(slot("creature", creature))

    // CR 611.2c
    @Test
    fun phalanxOfTheRedWalls() = card(
        name = "Phalanx of the Red Walls",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "3/3",
        text = """
            Vigilance
            {2}{R}: Creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(manaCost("{2}{R}"), pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // CR 700.5
    @Test
    fun guiseOfTheHydra() = card(
        name = "Guise of the Hydra",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +X/+X until end of turn, where X is your devotion to green. " +
            "(Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Value.Devotion(listOf(Color.Green), Players.You).let { Mechanic.ModifyPowerToughness(it, it) }),
            targets = oneCreature),
    )

    // CR 118.3, 701.26a: tapping as a cost is always of one's own untapped permanents ([CostPart.TapObjects])
    @Test
    fun blightwoodOfTheMarsh() = card(
        name = "Blightwood of the Marsh",
        cost = "{2}{B}",
        type = "Creature — Zombie Treefolk",
        pt = "0/5",
        text = """
            Defender
            {B}, Tap another untapped creature you control: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{B}"), CostPart.TapObjects(CostObjects.Choose(and(another, creature), count = n(1)))), pump(Objects.Self, 1, 1)),
    )

    // CR 509.1c
    @Test
    fun markOfTheCull() = card(
        name = "Mark of the Cull",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Target creature blocks this turn if able.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Any)), targets = oneCreature),
    )

    // CR 608.2c
    @Test
    fun thumbToTheEye() = card(
        name = "Thumb to the Eye",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets -1/-1 until end of turn. If it's a Cyclops, destroy it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), -1, -1), ifThen(Condition.ObjectMatches(target("creature"), sub("Cyclops")), destroy(target("creature"))),
            targets = oneCreature),
    )

    // CR 602.5b, 611.2d
    @Test
    fun tombpickerSpider() = card(
        name = "Tombpicker Spider",
        cost = "{3}{G}",
        type = "Creature — Spider",
        pt = "2/4",
        text = """
            Reach
            {3}{B}: This creature gets +X/+X until end of turn, where X is the number of creature cards in your graveyard. Activate only once each turn.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(manaCost("{3}{B}"), untilEndOfTurn(Objects.Self, count(inYourGraveyard(creature)).let { Mechanic.ModifyPowerToughness(it, it) }),
            rules = anyTime.copy(perTurn = 1)),
    )

    // CR 613.1f, 510.3a
    @Test
    fun prowessOfTheHuntress() = card(
        name = "Prowess of the Huntress",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Until end of turn, target creature gets +3/+3 and gains trample and \"Whenever this creature deals combat damage to a player, draw that many cards.\"",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.Trample, triggered(combatDamageToAPlayer, doing(Effect.Draw(Players.You, Value.EventAmount))))),
            targets = oneCreature),
    )

    // CR 615.1a, 305.2, 114.2
    @Test
    fun kessaTheRisingTide() = card(
        name = "Kessa, the Rising Tide",
        cost = "{2}{G}{U}",
        type = "Legendary Planeswalker — Kiora",
        loyalty = "2",
        text = """
            [+1]: Until your next turn, prevent all damage that would be dealt to and dealt by target permanent an opponent controls.
            [−1]: Draw a card. You may play an additional land this turn.
            [−5]: You get an emblem with "At the beginning of your end step, create a 9/9 blue Kraken creature token."
        """,
    ) parsesTo ObjectFilter.Is(target("permanent")).let {
        abilities(
            loyalty(1, doing(Effect.ApplyMechanics(listOf(
                Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = it))),
                Mechanic.Prevention(EventPattern.Damage(it, RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any))),
            ), null, Duration.UntilYourNextTurn)), targets = listOf(slot("permanent", and(permanentFilter, opponents)))),
            loyalty(-1, draw(1), doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(1)), Affected.Players(Players.You), Duration.EndOfTurn))),
            loyalty(-5, doing(Effect.CreateEmblem(listOf(triggered(yourEndStep, create(creatureToken("Kraken", listOf(Color.Blue), 9, 9)))), Players.You))),
        )
    }

    // CR 611.2c, 115.4
    @Test
    fun volleyOfSparks() = card(
        name = "Volley of Sparks",
        cost = "{3}{R}",
        type = "Instant",
        text = "Until end of turn, creatures you control gain \"{T}: This creature deals 1 damage to any target.\"",
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget)))),
    )

    // CR 115.6
    @Test
    fun mayhemAndMerriment() = card(
        name = "Mayhem and Merriment",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Up to two target creatures each get +4/+4 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 4, 4), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    @Test
    fun ardorOfMortals() = card(
        name = "Ardor of Mortals",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gets +1/+1 and gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Lifelink)), targets = oneCreature),
    )

    @Test
    fun resolveOfMortals() = card(
        name = "Resolve of Mortals",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +1/+1 and gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Indestructible)), targets = oneCreature),
    )

    // CR 400.3, 613.1f
    @Test
    fun helixOfWithdrawal() = card(
        name = "Helix of Withdrawal",
        cost = "{U}",
        type = "Instant",
        text = "Until end of turn, target creature gains \"{T}: Return target nonland permanent to its owner's hand.\"",
    ) parsesTo abilities(
        spell(gains(target("creature"), activated(cost(tap), move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter))))),
            targets = oneCreature),
    )
}
