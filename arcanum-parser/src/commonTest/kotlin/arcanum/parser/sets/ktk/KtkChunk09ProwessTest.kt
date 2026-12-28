package arcanum.parser.sets.ktk

import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 09: prowess (CR 702.108) alone and beside other keywords and abilities. */
class KtkChunk09ProwessTest {
    private val prowessText = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"

    @Test
    fun emberfistAdept() = card(
        name = "Emberfist Adept", cost = "{2}{R}", type = "Creature — Efreet Monk", pt = "3/1",
        text = prowessText,
    ) parsesTo abilities(Keyword.Prowess)

    @Test
    fun wyrmfistTwins() = card(
        name = "Wyrmfist Twins", cost = "{3}{R}{R}", type = "Creature — Human Monk", pt = "3/3",
        text = """
            Double strike
            $prowessText
        """,
    ) parsesTo abilities(Keyword.DoubleStrike, Keyword.Prowess)

    // CR 510.3a, 118.12: discarding follows only a draw chosen
    @Test
    fun skyreachElder() = card(
        name = "Skyreach Elder", cost = "{1}{U}", type = "Creature — Human Monk", pt = "1/2",
        text = """
            $prowessText
            Whenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(combatDamageToAPlayer,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
    )

    @Test
    fun skyreachNovice() = card(
        name = "Skyreach Novice", cost = "{1}{W}", type = "Creature — Human Monk", pt = "1/3",
        text = prowessText,
    ) parsesTo abilities(Keyword.Prowess)

    @Test
    fun skyreachLookout() = card(
        name = "Skyreach Lookout", cost = "{2}{U}", type = "Creature — Bird Scout", pt = "2/1",
        text = """
            Flying
            $prowessText
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Prowess)

    @Test
    fun cloisterQuickblade() = card(
        name = "Cloister Quickblade", cost = "{R}", type = "Creature — Human Monk", pt = "1/2",
        text = """
            Haste
            $prowessText
        """,
    ) parsesTo abilities(Keyword.Haste, Keyword.Prowess)

    // CR 113.6g ("can't be countered" works on the Stack), 602.1a (returning lands is a cost)
    @Test
    fun mirrorLakeLeviathan() = card(
        name = "Mirror Lake Leviathan", cost = "{5}{U}{U}", type = "Creature — Leviathan", pt = "6/7",
        text = """
            Flash
            This spell can't be countered.
            $prowessText
            Return three lands you control to their owner's hand: Return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CantBeCountered),
        Keyword.Prowess,
        activated(cost(CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(3)))), move(Objects.Self, Zone.Hand)),
    )

    @Test
    fun rapidsSkydancers() = card(
        name = "Rapids Skydancers", cost = "{5}{U}", type = "Creature — Djinn Monk", pt = "4/5",
        text = """
            Flying
            $prowessText
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Prowess)

    // CR 603.2: two abilities that trigger on the same spell
    @Test
    fun pilgrimOfThePath() = card(
        name = "Pilgrim of the Path", cost = "{1}{W}", type = "Creature — Human Warrior", pt = "2/2",
        text = """
            $prowessText
            Whenever you cast a noncreature spell, this creature gains lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(youCast(noncreatureSpell), gains(Objects.Self, Keyword.Lifelink)),
    )

    @Test
    fun cycloneDisciple() = card(
        name = "Cyclone Disciple", cost = "{4}{U}", type = "Creature — Djinn Monk", pt = "4/2",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            $prowessText
        """,
    ) parsesTo abilities(Keyword.Hexproof, Keyword.Prowess)
}
