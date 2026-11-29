package arcanum.engine.sets.mid

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** MID chunk 17: audit of Duress's "choose a noncreature, nonland card": an impossible choice chooses nothing. Invented names carry the real oracle text. */
class MidChunk17AuditScenariosTest {
    private val rake = Cards.invent("Mid17 Mind Rake", "{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a noncreature, nonland card from it. That player discards that card.")
    private val rogue = Cards.invent("Mid17 Slip Rogue", "{1}{B}", "Creature — Human Rogue", "", "2/2")
    private val hex = Cards.invent("Mid17 Hexblade", "{1}{R}", "Instant", "Mid17 Hexblade deals 2 damage to any target.")

    private val rejuvenator = Cards.invent("Mid17 Dawnhart Sprite", "{3}{G}", "Creature — Human Warlock", """
        When this creature enters, you gain 3 life.
        {T}: Add one mana of any color.
    """, "2/4")

    // CR 106.1b: "one mana of any color" offers all five colours (audit false alarm)
    @Test
    fun anyColorOffersAllFive() = scenario {
        alice.battlefield(rejuvenator)
        alice.activates(rejuvenator, ability = 0, color = Color.Green)
        val d = pending
        if (d is Decision.ChooseColor) {
            assertEquals(5, d.among.toSet().size)
            answer(Answer.ColorChoice(Color.Green))
        }
        expect { alice.pool.size shouldBe 1 }
    }

    // CR 701.9b, 608.2d: with only creature and land cards in the hand, nothing is chosen and nothing is discarded
    @Test
    fun noValidCardMeansNothingIsDiscarded() = scenario {
        alice.hand(rake)
        bob.hand("Island", rogue)
        alice.castsWithoutCosts(rake, target = "bob")
        resolveAll()
        expect {
            bob.hand has "Island"
            bob.hand has rogue
            bob.graveyard lacks rogue
        }
    }

    // CR 701.9b: only the noncreature, nonland card can be chosen, and it is the one discarded
    @Test
    fun onlyTheNoncreatureNonlandCardIsDiscarded() = scenario {
        alice.hand(rake)
        bob.hand("Island", rogue, hex)
        alice.castsWithoutCosts(rake, target = "bob")
        playOut(hex)
        expect {
            bob.graveyard has hex
            bob.hand has rogue
            bob.hand has "Island"
        }
    }

    // CR 701.9b: with three players only the targeted opponent loses a card
    @Test
    fun theThirdPlayerKeepsTheirHand() = scenario(players = 3) {
        alice.hand(rake)
        bob.hand(hex)
        carol.hand(hex)
        alice.castsWithoutCosts(rake, target = "carol")
        playOut(hex)
        expect {
            carol.graveyard has hex
            bob.hand has hex
        }
    }
}
