package arcanum.engine.sets.znr

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** ZNR chunk 14: the audit-doubted basic Forest, played: an invented basic land with the Forest subtype and only its reminder text. */
class ZnrChunk14AuditScenariosTest {
    private val homestead = Cards.invent("Verdant Homestead", null, "Basic Land — Forest", "({T}: Add {G}.)")
    private val sprout = Cards.invent("Akoum Sprout", "{G}", "Creature — Plant", "", "1/1")

    // CR 305.6: the Forest subtype gives the land "{T}: Add {G}." although no ability is printed: it pays the Sprout's {G}
    @Test
    fun basicForestTapsForGreenFromItsSubtype() = scenario {
        alice.battlefield(homestead)
        alice.hand(sprout)
        alice.casts(sprout, paying = listOf("Verdant Homestead"))
        resolveAll()
        expect {
            alice.battlefield has sprout
            homestead.tapped shouldBe true
        }
    }
}
