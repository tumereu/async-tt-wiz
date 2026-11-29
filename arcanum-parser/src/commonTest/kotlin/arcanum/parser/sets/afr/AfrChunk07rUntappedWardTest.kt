package arcanum.parser.sets.afr

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.gtc.combatDamageToPlayer
import kotlin.test.Test

/** AFR chunk 07r: ward with a cost only while untapped, and a draw topped up to a hand size after it. Invented names, real oracle text. */
class AfrChunk07rUntappedWardTest {
    // CR 702.21a: ward {4} while untapped (CR 611.3a); CR 608.2c: "Then if" is checked after the first draw, the difference to three
    @Test
    fun iymrithDesertDoom() = card(
        name = "Vyrmeth, Dune Ruin",
        cost = "{3}{U}{U}",
        type = "Legendary Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            Vyrmeth has ward {4} as long as it's untapped.
            Whenever Vyrmeth deals combat damage to a player, draw a card. Then if you have fewer than three cards in hand, draw cards equal to the difference.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Ward(Cost.mana(ManaCost.parse("{4}")!!))), condition = Condition.ObjectMatches(Objects.Self, not(tapped))),
        triggered(combatDamageToPlayer, draw(1),
            Step.If(Condition.Compare(Value.HandSize(Players.You), Comparison.Less, n(3)),
                then = listOf(Step.Do(Effect.Draw(Players.You, Value.Difference(n(3), Value.HandSize(Players.You))))))),
    )
}
