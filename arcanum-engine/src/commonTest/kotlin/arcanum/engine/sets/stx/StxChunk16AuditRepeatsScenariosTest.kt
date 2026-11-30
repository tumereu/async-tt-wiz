package arcanum.engine.sets.stx

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * STX chunk 16: the audit's doubts about two cards. Invented cards with the real cards' oracle text.
 */
class StxChunk16AuditRepeatsScenariosTest {
    private val plotter = Cards.invent("Whisper Plotter", "{1}{R}", "Creature — Human Shaman",
        "Whenever this creature attacks, you may pay {1} and discard a card. If you do, draw a card.\n" +
            "Whenever you discard one or more nonland cards, you may exile one of them from your graveyard. If you do, you may cast it this turn.", "2/2")
    private val brew = Cards.invent("Reluctant Brew", "{B}", "Creature — Frog",
        "Menace\n{2}{B}, Exile this card from your graveyard: You draw a card and you lose 1 life.", "1/1")
    private val purge = Cards.invent("Hasty Purge", "{R}", "Sorcery", "You discard two cards.")
    private val bolt = Cards.invent("Spark Bolt", "{R}", "Instant", "Spark Bolt deals 1 damage to any target.")
    private val hound = Cards.invent("Lean Hound", "{1}{R}", "Creature — Dog", "", "2/1")

    // CR 603.10 / 701.9a: "one of them" are the nonland cards just discarded; the land and the card already in the graveyard are not offered
    @Test
    fun plotterExilesOnlyAJustDiscardedNonlandCardAndMayCastIt() = scenario {
        alice.battlefield(plotter, "Mountain", "Mountain", "Mountain")
        alice.hand(purge, bolt, "Mountain")
        alice.graveyard(hound)
        alice.casts(purge)
        playOut(bolt, "Mountain")
        expect {
            alice.exile has bolt
            alice.graveyard has hound
            alice.graveyard has "Mountain"
        }
        alice.casts(bolt, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 19
        }
    }

    // CR 508.1m, 117.12 / 608.2c: pay {1} and discard a card on attack; only then draw (the discard also triggers the exile, so the discarded card is in exile)
    @Test
    fun plotterAttackLoots() = scenario {
        alice.battlefield(plotter, "Mountain")
        alice.hand(hound)
        alice.library("Mountain", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(plotter)
        playOut(hound)
        expect {
            alice.hand.size shouldBe 1
            alice.exile has hound
        }
    }

    // CR 113.6m, 602.2: the graveyard ability is used from the graveyard, exiling the card as a cost
    @Test
    fun brewWorksFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(brew)
        alice.library("Mountain", "Mountain")
        alice.activates(brew)
        playOut()
        expect {
            alice.exile has brew
            alice.hand.size shouldBe 1
            alice.life shouldBe 19
        }
    }
}
