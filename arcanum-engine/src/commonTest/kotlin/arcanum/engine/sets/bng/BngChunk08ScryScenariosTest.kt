package arcanum.engine.sets.bng

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** Born of the Gods chunk 08 in play: an instant that scries only on its controller's turn, whatever else it did. */
class BngChunk08ScryScenariosTest {
    private val homecoming = Cards.invent("Foretold Homecoming", "{4}{B}{B}{B}", "Instant",
        "Put target creature card from a graveyard onto the battlefield under your control. It gains indestructible. If it's your turn, scry 2.")

    private fun Scenario.ready() {
        alice.battlefield(*Array(8) { "Swamp" })
        alice.hand(homecoming, slay)
        alice.library("Island", "Plains", "Forest")
        bob.library("Plains", "Plains")
        bob.graveyard(ogre)
    }

    // CR 400.7j, 611.2a, 701.22a: the permanent is indestructible, in later turns too; on her turn she scries
    @Test
    fun onYourTurnTheReturnedCreatureIsIndestructibleForGoodAndYouScry() = scenario {
        ready()
        alice.casts(homecoming, target = ogre)
        playOut("Island")
        expect {
            ogre.controller shouldBe alice.id
            alice.library.names shouldBe listOf("Plains", "Forest", "Island")
        }
        alice.casts(slay, target = ogre)
        playOut()
        expect { alice.battlefield has ogre }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre hasKeyword Keyword.Indestructible.kind }
    }

    // CR 608.2c, 102.1: on Bob's turn the same without the scry
    @Test
    fun onAnOpponentsTurnThereIsNoScry() = scenario {
        ready()
        turn(number = 2, active = bob, priority = alice)
        alice.casts(homecoming, target = ogre)
        playOut("Island")
        expect {
            ogre.controller shouldBe alice.id
            ogre hasKeyword Keyword.Indestructible.kind
            alice.library.names shouldBe listOf("Island", "Plains", "Forest")
        }
    }
}
