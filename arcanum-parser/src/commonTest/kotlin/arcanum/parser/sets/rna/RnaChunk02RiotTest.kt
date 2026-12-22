package arcanum.parser.sets.rna

import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 02: riot (CR 702.136) and the other abilities of the chunk's riot creatures. */
class RnaChunk02RiotTest {
    private val riot = "Riot (This creature enters with your choice of a +1/+1 counter or haste.)"

    // CR 702.136a; CR 702.19 (trample); CR 702.11b-c: hexproof on this permanent and on you, both only during your turn (CR 611.3a)
    @Test
    fun gruulHexwarden() = card(
        name = "Gruul Hexwarden", cost = "{1}{R}{G}", type = "Creature — Ogre Warrior", pt = "3/3",
        text = """
            $riot
            Trample
            During your turn, you and this creature have hexproof.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Keyword.Trample,
        playerStatic(Mechanic.CantBeTargeted(by = opponents, hexproof = true), condition = Condition.YourTurn),
        static(has(Keyword.Hexproof), condition = Condition.YourTurn),
    )

    // CR 702.136a; CR 508.1 (attack trigger), 701.9a: "you may discard a card. If you do" is an optional cost-like action (CR 608.2c)
    @Test
    fun burningBoughVandal() = card(
        name = "Burning-Bough Vandal", cost = "{2}{R}", type = "Creature — Human Rogue", pt = "2/1",
        text = """
            $riot
            Whenever this creature attacks, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        triggered(attacksSelf, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
    )

    // CR 702.136a; CR 509.1b: a creature that can't block, any opponent's creature as the target
    @Test
    fun clangorShaman() = card(
        name = "Clangor Shaman", cost = "{2}{R}", type = "Creature — Goblin Shaman", pt = "1/1",
        text = """
            $riot
            Whenever this creature attacks, target creature an opponent controls can't block this turn.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        triggered(attacksSelf, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 702.136a; CR 702.19 (trample); CR 602.1 (an activated ability), 611.2a (until end of turn)
    @Test
    fun frenziedLynxbeast() = card(
        name = "Frenzied Lynxbeast", cost = "{2}{R}{G}", type = "Creature — Cat Beast", pt = "3/3",
        text = """
            $riot
            Trample
            {4}{R}{G}: This creature gets +3/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Keyword.Trample,
        activated(manaCost("{4}{R}{G}"), pump(Objects.Self, 3, 0)),
    )

    // CR 702.136a; CR 702.111a (menace)
    @Test
    fun ghorClanSmasher() = card(
        name = "Ghor-Clan Smasher", cost = "{3}{R}", type = "Creature — Human Warrior", pt = "2/2",
        text = """
            $riot
            Menace (This creature can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Keyword.Menace,
    )

    // CR 702.136a; CR 115.3 ("another target creature you control" can't be this creature), 608.2h, 611.2c: X is this creature's power,
    // found once as the trigger resolves
    @Test
    fun gruulBeastcaller() = card(
        name = "Gruul Beastcaller", cost = "{3}{G}", type = "Creature — Human Shaman", pt = "2/2",
        text = """
            $riot
            Whenever this creature attacks, another target creature you control gets +X/+0 until end of turn, where X is this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(Objects.Self), n(0))),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 702.136a
    @Test
    fun rampagingRendtusk() = card(
        name = "Rampaging Rendtusk", cost = "{4}{G}", type = "Creature — Beast", pt = "4/4",
        text = riot,
    ) parsesTo abilities(Keyword.Riot)

    // CR 702.136a; CR 702.9 (flying); CR 601.2d, 602.2b: 2 damage divided among one or two targets as it's activated; CR 602.5b: only while
    // this creature has a +1/+1 counter on it
    @Test
    fun skarrganPyrewing() = card(
        name = "Skarrgan Pyrewing", cost = "{3}{R}{R}", type = "Creature — Dragon", pt = "4/4",
        text = """
            $riot
            Flying
            {3}{R}: This creature deals 2 damage divided as you choose among one or two targets. Activate only if this creature has a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Keyword.Flying,
        activated(manaCost("{3}{R}"), damage(Value.DividedShare, Recipients(target = "any")),
            targets = listOf(TargetSlot("any", anyTarget.what, min = n(1), max = n(2), divided = n(2))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1)))),
    )

    // CR 702.136a; CR 702.19 (trample)
    @Test
    fun wreckingBehemoth() = card(
        name = "Wrecking Behemoth", cost = "{5}{G}{G}", type = "Creature — Beast", pt = "6/6",
        text = """
            $riot
            Trample
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Keyword.Trample,
    )

    // CR 702.136a
    @Test
    fun zhurTaaScrapper() = card(
        name = "Zhur-Taa Scrapper", cost = "{R}{G}", type = "Creature — Goblin Berserker", pt = "2/2",
        text = riot,
    ) parsesTo abilities(Keyword.Riot)
}
