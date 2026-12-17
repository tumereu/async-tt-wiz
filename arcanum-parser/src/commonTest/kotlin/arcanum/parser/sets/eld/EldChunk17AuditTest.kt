package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 17: two audited cards: an optional sacrifice with "otherwise", and a sacrificed creature's last-known toughness. */
class EldChunk17AuditTest {
    // CR 118.12 (optional payment), 608.2c (otherwise). Audit "pay has no optional marker" was a false alarm: mandatory = false is the default marker
    @Test
    fun insatiableAppetite() = card(
        name = "Ravenous Whim",
        cost = "{1}{G}",
        type = "Instant",
        text = "You may sacrifice a Food. If you do, target creature gets +5/+5 until end of turn. Otherwise, that creature gets +3/+3 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Pay(cost(sacrificeA(aFood)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(target("creature"), 5, 5), otherwise = listOf(pump(target("creature"), 3, 3))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2h and 603.10a (last known information of the sacrificed creature), 111.10b
    @Test
    fun witchsOven() = card(
        name = "Gourmand's Hearth",
        cost = "{1}",
        type = "Artifact",
        text = "{T}, Sacrifice a creature: Create a Food token. If the sacrificed creature's toughness was 4 or greater, create two Food tokens instead.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeA(creature, preBind = "sacrificed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("sacrificed"), ObjectFilter.Toughness(Comparison.AtLeast, n(4))),
                create(food, n(2)), otherwise = listOf(createFood))),
    )
}
