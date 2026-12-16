package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test

/** IKO chunk 09: replacement. */
class IkoChunk09ReplacementScenariosTest {
    private val sprite = Cards.invent("Fertile Sprite", "{2}{G}", "Creature — Elemental", """
        This creature enters with two +1/+1 counters on it.
        {1}{G}, Remove a +1/+1 counter from this creature: Target player searches their library for a basic land card, puts it onto the battlefield tapped, then shuffles.
    """.trimIndent(), "0/0")

    /** The counter is removed as a cost; the chosen opponent (not the activator) searches and gets the land tapped, under their control (3 players). */
    // CR 614.1c, 122.6, 701.23a, 602.2
    @Test
    fun targetOpponentSearchesForATappedBasicLand() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(sprite)
        bob.library("Swamp", "Plains")
        alice.casts(sprite)
        allPass()
        expect { sprite.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2 }
        alice.activates(sprite, target = bob.id.value)
        paySuggested()
        resolveAll()
        bob.chooses("Swamp")
        resolveAll()
        expect {
            sprite.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            "Swamp".zone shouldBe Zone.Battlefield
            "Swamp".controller shouldBe bob.id
            "Swamp".tapped shouldBe true
        }
    }
}
