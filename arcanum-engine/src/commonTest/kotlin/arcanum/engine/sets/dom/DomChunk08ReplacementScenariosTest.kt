package arcanum.engine.sets.dom

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/**
 * The DOM card of chunk 08 that gives the engine something new, played: the invented name carries the oracle text of Traxos, Scourge of
 * Kroog (the chunk's lands and Damping Sphere play exactly as the DMR scenarios of the same texts).
 */
class DomChunk08ReplacementScenariosTest {
    private val vorgath = Cards.invent("Vorgath, Bane of Kalvar", "{4}", "Legendary Artifact Creature — Dragon Construct", """
        Trample
        Vorgath enters tapped and doesn't untap during your untap step.
        Whenever you cast a historic spell, untap Vorgath. (Artifacts, legendaries, and Sagas are historic.)
    """.trimIndent(), "7/7")
    private val footman = Cards.invent("Kalvar Footman", "{1}", "Creature — Human Soldier", "", "1/1")
    private val captain = Cards.invent("Kalvar Captain Ysolde", "{1}", "Legendary Creature — Human Soldier", "", "1/1")
    private val trinket = Cards.invent("Kalvar Trinket", "{1}", "Artifact", "")

    // CR 614.1c: it enters tapped; CR 700.6, 603.2: a nonhistoric spell doesn't untap it, a legendary (nonartifact) spell does
    @Test
    fun entersTappedAndUntapsOnlyForAHistoricSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(vorgath, footman, captain)
        alice.casts(vorgath)
        resolveAll()
        expect { vorgath.tapped shouldBe true }
        alice.casts(footman)
        resolveAll()
        expect {
            alice.battlefield has footman
            vorgath.tapped shouldBe true
        }
        alice.casts(captain)
        resolveAll()
        expect {
            alice.battlefield has captain
            vorgath.tapped shouldBe false
        }
    }

    // CR 502.3: it stays tapped through its controller's untap step; CR 700.6: an artifact spell cast in the next main phase untaps it
    @Test
    fun staysTappedThroughTheUntapStepUntilAnArtifactSpell() = scenario {
        alice.battlefield(vorgath, tapped = true)
        alice.battlefield("Mountain")
        alice.hand(trinket)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { vorgath.tapped shouldBe true }
        alice.casts(trinket)
        resolveAll()
        expect {
            alice.battlefield has trinket
            vorgath.tapped shouldBe false
        }
    }
}
