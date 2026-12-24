package arcanum.parser.sets.rna

import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 10: permanents that enter tapped: the five Gates, the five lands that enter tapped unless 2 life is paid, a Gate that is
 * sacrificed unless {1} is paid, and a creature that enters tapped and returns from the graveyard on your turn after an opponent lost life. */
class RnaChunk10ReplacementTest {
    /** "As this land enters, you may pay 2 life. If you don't, it enters tapped." (CR 614.1c, 614.12, 119.4) */
    private val payTwoOrTapped = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(cost = Cost(listOf(CostPart.PayLife(Value.Fixed(2)))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.Modify(Modification.EntersTapped))),
        )))))

    private fun gate(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    // CR 614.1c, 614.12: these lands' mana comes from their basic land types (CR 305.6); the reminder text is no ability
    private fun payLifeLand(name: String, type: String, reminder: String) = card(
        name = name,
        cost = null,
        type = type,
        text = """
            $reminder
            As this land enters, you may pay 2 life. If you don't, it enters tapped.
        """,
    ) parsesTo abilities(payTwoOrTapped)

    // CR 614.1c, 106.1: enters tapped; a choice of two colors
    @Test
    fun azoriusGuildgate() = gate("Lawkeeper's Archway", "W", "U")

    // CR 614.1c, 106.1
    @Test
    fun gruulGuildgate() = gate("Stompclan Archway", "R", "G")

    // CR 614.1c, 106.1
    @Test
    fun orzhovGuildgate() = gate("Tithehall Archway", "W", "B")

    // CR 614.1c, 106.1
    @Test
    fun rakdosGuildgate() = gate("Carnival Archway", "B", "R")

    // CR 614.1c, 106.1
    @Test
    fun simicGuildgate() = gate("Biolab Archway", "G", "U")

    // CR 614.1c, 614.12
    @Test
    fun bloodCrypt() = payLifeLand("Gutter Reliquary", "Land — Swamp Mountain", "({T}: Add {B} or {R}.)")

    // CR 614.1c, 614.12
    @Test
    fun breedingPool() = payLifeLand("Brood Basin", "Land — Forest Island", "({T}: Add {G} or {U}.)")

    // CR 614.1c, 614.12
    @Test
    fun godlessShrine() = payLifeLand("Faithless Ossuary", "Land — Plains Swamp", "({T}: Add {W} or {B}.)")

    // CR 614.1c, 614.12
    @Test
    fun hallowedFountain() = payLifeLand("Consecrated Wellspring", "Land — Plains Island", "({T}: Add {W} or {U}.)")

    // CR 614.1c, 614.12
    @Test
    fun stompingGround() = payLifeLand("Thundering Steppe", "Land — Mountain Forest", "({T}: Add {R} or {G}.)")

    // CR 614.1c (enters tapped), 603.6a and 118.12a (the enters trigger: sacrifice it unless {1} is paid), 106.1 (any color)
    @Test
    fun gatewayPlaza() = card(
        name = "Guildmeet Square",
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            When this land enters, sacrifice it unless you pay {1}.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf,
            Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You)))),
        activated(cost(tap), add(arcanum.api.ManaKind.Choose(n(1)))),
    )

    // CR 614.1c: a creature that enters tapped; CR 602.5b, 113.6k: the return functions only in the graveyard, during your turn, after an
    // opponent lost life this turn (CR 119.3)
    @Test
    fun gutterbones() = card(
        name = "Sewer Bones",
        cost = "{B}",
        type = "Creature — Skeleton Warrior",
        text = """
            This creature enters tapped.
            {1}{B}: Return this card from your graveyard to your hand. Activate only during your turn and only if an opponent lost life this turn.
        """,
        pt = "2/1",
    ) parsesTo abilities(
        entersTapped,
        activated(manaCost("{1}{B}"), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard),
            rules = anyTime.copy(condition = Condition.And(listOf(Condition.YourTurn,
                Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events))))),
    )
}
