package arcanum.engine.sets.m20

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** M20 chunk 06, played: a graveyard return limited to permanent cards that went there from the battlefield this turn. The cards are invented, with the real card's oracle text. */
class M20Chunk06MoveScenariosTest {
    private val salvager = Cards.invent("Wreck Salvager", "{3}", "Artifact Creature — Construct", """
        Sacrifice this creature: Choose target permanent card in your graveyard that was put there from the battlefield this turn. Return it to your hand.
    """, "2/1")
    private val smite = Cards.invent("Quiet Smite M20", "{1}{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Hollow Cub M20c6", "{1}{G}", "Creature — Bear", "", "2/2")
    private val oldBear = Cards.invent("Buried Cub M20c6", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 700.4: a card that died this turn went there from the battlefield (CR 400.7)
    @Test
    fun salvagerReturnsWhatDiedThisTurn() = scenario {
        alice.battlefield("Swamp", "Swamp", salvager, bear)
        alice.hand(smite)
        alice.graveyard(oldBear)
        alice.casts(smite, target = bear)
        resolveAll()
        alice.activates(salvager, target = bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has salvager
            alice.graveyard has oldBear
        }
    }

    // CR 700.4, 400.7: a card that was already in the graveyard is no legal target
    @Test
    fun salvagerCannotTakeOlderGraveyardCards() = scenario {
        alice.battlefield(salvager)
        alice.graveyard(oldBear)
        assertFailsWith<IllegalArgumentException> { alice.activates(salvager, target = oldBear) }
    }
}
