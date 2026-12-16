package arcanum.engine.sets.eld

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ELD chunk 10: an upkeep trigger that makes each player draw and lose life, played with three players. */
class EldChunk10DrawScenariosTest {
    private val crusader = Cards.invent("Stormblade Crusader", "{B}{R}", "Creature — Human Knight", """
        Menace
        At the beginning of your upkeep, each player draws a card and loses 1 life.
    """, "2/2")

    // CR 101.4, 121.1, 119.3, 503.1: all three players draw one card and lose 1 life; Bob and Carol also drew in their own turns 2 and 3 draw steps (Alice skipped hers on turn 1)
    @Test
    fun everyPlayerDrawsAndLosesLife() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library("Island", "Forest", "Plains", "Swamp") }
        alice.battlefield(crusader)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 2
            alice.life shouldBe 19
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }
}
