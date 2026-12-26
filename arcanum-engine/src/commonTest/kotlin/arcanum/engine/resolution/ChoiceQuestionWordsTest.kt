package arcanum.engine.resolution

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * STK-260 (independent review, 2026-12-24): a choice of cards or permanents made while something resolves asks with the card's own sentence
 * for that choice (CR 608.2c, 608.2d): not the sentence that chose the targets, not another choice's, and never a bare "Choose".
 */
class ChoiceQuestionWordsTest {
    private val cards = (1..4).map { Cards.invent("Worded Test Leaf $it", "{0}", "Sorcery", "") }
    private val elk = Cards.invent("Worded Test Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val hare = Cards.invent("Worded Test Hare", "{G}", "Creature — Rabbit", "", "1/1")

    private fun Scenario.question() = decision<Decision.ChooseObjects>().text

    // STK-260, CR 601.2c, 608.2d: the targets were chosen as the spell was cast; the question is the other player's choice among them
    @Test fun theOtherPlayersChoiceAmongTheTargetsAsksInItsOwnSentence() = scenario {
        val trial = Cards.invent("Worded Test Trial", "{R}", "Sorcery",
            "Choose two target creatures controlled by the same opponent. That player chooses one of those creatures. Worded Test Trial deals 5 damage to that creature, and the other can't block this turn.")
        alice.battlefield("Mountain")
        alice.hand(trial)
        bob.battlefield(elk, hare)
        alice.casts(trial, targets = listOf(elk, hare))
        allPass()
        assertEquals("That player chooses one of those creatures.", question())
        bob.chooses(elk)
        expect { bob.graveyard has elk }
    }

    // STK-260, CR 608.2d: with neither "choose" nor "you may" in the text, the sentence that says what is done with the card asks; STK-054,
    // CR 401.4: the rest then goes to the bottom, and the order asked for is said to be there (it was asked "on top"), the first highest
    @Test fun aCardPickedFromThoseLookedAtAsksWithWhatIsDoneWithIt() = scenario {
        val reading = Cards.invent("Worded Test Reading", "{U}", "Instant",
            "Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.")
        alice.battlefield("Island")
        alice.hand(reading)
        alice.library(cards[0], cards[1], cards[2], "Forest")
        alice.casts(reading)
        allPass()
        assertEquals("Put one of them into your hand and the rest on the bottom of your library in any order.", question())
        alice.chooses(cards[1])
        assertEquals("Order on the bottom, first on top", question())
        alice.chooses(cards[2], cards[0])
        expect {
            alice.hand has cards[1]
            alice.library.names shouldBe listOf("Forest", cards[2], cards[0])
        }
    }

    // STK-260, CR 608.2c: two choices, only the first said with "choose": each asks in its own sentence
    @Test fun eachOfTwoChoicesAsksInItsOwnSentence() = scenario {
        val rebuke = Cards.invent("Worded Test Rebuke", "{B}", "Sorcery",
            "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. Put a +1/+1 counter on a creature you control.")
        alice.battlefield("Swamp", elk, hare)
        alice.hand(rebuke)
        bob.hand(cards[0], cards[1])
        alice.casts(rebuke, target = "bob")
        allPass()
        assertEquals("You choose a nonland card from it.", question())
        alice.chooses(cards[0])
        assertEquals("Put a +1/+1 counter on a creature you control.", question())
        alice.chooses(hare)
        expect {
            bob.graveyard has cards[0]
            card(hare).power shouldBe 2
        }
    }

    // STK-285, CR 608.2d: only the first of two "you may" sentences is a yes or no (the second lets the card be played later): it asks in its own sentence
    @Test fun aYesOrNoAsksInTheSentenceOfWhatItDoes() = scenario {
        val scout = Cards.invent("Worded Test Scout", "{0}", "Creature — Human Scout",
            "When this creature enters, you may exile the top card of your library. You may play that card this turn.", "1/1")
        alice.hand(scout)
        alice.library(cards[0], cards[1])
        alice.casts(scout)
        allPass()
        allPass()
        assertEquals("When this creature enters, you may exile the top card of your library.", decision<Decision.May>().text)
    }

    // STK-260, CR 608.2c: what is drawn and discarded isn't what the later choice is about
    @Test fun aChoiceAfterADrawAsksInItsOwnSentence() = scenario {
        val frenzy = Cards.invent("Worded Test Frenzy", "{U}", "Instant", "Draw two cards, then discard two cards. Untap up to three lands.")
        alice.battlefield("Island", "Forest")
        alice.hand(frenzy, cards[0])
        alice.library(cards[1], cards[2], cards[3])
        alice.casts(frenzy)
        allPass()
        alice.chooses(cards[0], cards[1])
        assertEquals("Untap up to three lands.", question())
        alice.chooses("Island")
        assertEquals(false, state.objOrThrow(card("Island")).tapped)
    }

    // STK-260, CR 701.23a: with a search in the same sentence only what is done with the found cards is quoted: the question isn't the search's
    @Test fun aChoiceAmongFoundCardsLeavesTheSearchOut() = scenario {
        val harvest = Cards.invent("Worded Test Harvest", "{G}", "Sorcery",
            "Search your library for up to two basic land cards, reveal those cards, put one onto the battlefield tapped and the other into your hand, then shuffle.")
        alice.battlefield("Forest")
        alice.hand(harvest)
        alice.library("Island", "Swamp", cards[0])
        alice.casts(harvest)
        allPass()
        alice.chooses("Island", "Swamp")
        assertEquals("Put one onto the battlefield tapped and the other into your hand, then shuffle.", question())
        alice.chooses("Swamp")
        expect {
            alice.battlefield has "Swamp"
            alice.hand has "Island"
        }
    }

    // STK-260, CR 700.2: a mode's choice asks with the mode's own sentence, and one after the modes with its own
    @Test fun aModesChoiceAsksInTheModesWords() = scenario {
        val charm = Cards.invent("Worded Test Charm", "{G}", "Instant", """
            Choose one —
            • Choose a creature you control. Put a +1/+1 counter on it.
            • You gain 4 life.
        """)
        alice.battlefield("Forest", elk, hare)
        alice.hand(charm)
        alice.casts(charm, modes = listOf(0))
        allPass()
        assertEquals("Choose a creature you control.", question())
        alice.chooses(hare)
        expect { card(hare).power shouldBe 2 }
    }

    // STK-260, CR 601.2f: a choice made with a spell's costs asks with the sentence of that cost
    @Test fun aChoiceMadeWithTheCostsAsksInTheCostsSentence() = scenario {
        val pull = Cards.invent("Worded Test Pull", "{0}", "Instant", """
            As an additional cost to cast this spell, choose a creature you control or a warped creature card you own in exile.
            Worded Test Pull deals damage equal to the power of the chosen creature or card to target creature.
        """.trimIndent())
        alice.battlefield(elk, hare)
        alice.hand(pull)
        bob.battlefield("Elvish Seer")
        alice.casts(pull, target = "Elvish Seer")
        assertEquals("As an additional cost to cast this spell, choose a creature you control or a warped creature card you own in exile.", question())
        alice.chooses(elk)
        allPass()
        expect { bob.graveyard has "Elvish Seer" }
    }

    // STK-260, CR 605.3b: a mana ability's choice, made as it is activated, asks with its own sentence
    @Test fun aManaAbilitysChoiceAsksInItsOwnSentence() = scenario {
        val cantor = Cards.invent("Worded Test Cantor", "{2}{G}", "Creature — Elf Druid",
            "{T}: Reveal any number of cards with {X} in their mana cost in your hand. Add {C}{C} for each card revealed this way.", "2/2")
        val surge = Cards.invent("Worded Test Surge", "{X}{R}", "Sorcery", "Worded Test Surge deals X damage to any target.")
        alice.battlefield(cantor)
        alice.hand(surge)
        alice.activates(cantor)
        assertEquals("{T}: Reveal any number of cards with {X} in their mana cost in your hand.", question())
        alice.chooses(surge)
        assertEquals(2, alice.pool.size)
    }

    // STK-054, CR 401.4, 601.2h: cards put on the bottom together to pay an activation are ordered there, and the question says so
    @Test fun aCostPuttingCardsOnTheBottomAsksForTheirOrderThere() = scenario {
        val warden = Cards.invent("Worded Test Warden", "{G}", "Creature — Spirit",
            "Put two cards from your graveyard on the bottom of your library: This creature gets +1/+1 until end of turn.", "1/1")
        alice.battlefield(warden)
        alice.graveyard(cards[0], cards[1], cards[2])
        alice.library("Forest")
        alice.activates(warden, choosing = listOf(cards[0], cards[1]))
        assertEquals("Order on the bottom, first on top", question())
        alice.chooses(cards[1], cards[0])
        expect { alice.library.names shouldBe listOf("Forest", cards[1], cards[0]) }
    }

    // STK-260, CR 608.2c, 608.2g: which of the exiled cards to cast is asked by the effect that lets her cast them: the choice before it isn't about that
    @Test fun aChoiceBeforeACastAsksInItsOwnSentence() = scenario {
        val rally = Cards.invent("Worded Test Rally", "{R}", "Sorcery", "Sacrifice any number of creatures, then exile the top X cards of your library, where X is " +
            "their total power. You may cast any number of instant and/or sorcery spells from among the exiled cards without paying their mana costs.")
        alice.battlefield("Mountain", elk, hare)
        alice.hand(rally)
        alice.library(cards[0], "Forest", cards[1], "Forest")
        alice.casts(rally)
        allPass()
        assertEquals("Sacrifice any number of creatures, then exile the top X cards of your library, where X is their total power.", question())
        alice.chooses(elk)
        assertEquals("You may cast any number of instant and/or sorcery spells from among the exiled cards without paying their mana costs.", question())
        alice.chooses(cards[1])
        expect {
            alice.graveyard has elk
            alice.exile has cards[0]
            alice.library.size shouldBe 1
        }
    }

    // STK-260, CR 608.2c, 608.2g: nor is the one after it
    @Test fun aChoiceAfterACastAsksInItsOwnSentence() = scenario {
        val breach = Cards.invent("Worded Test Breach", "{G}", "Sorcery", "Exile cards from the top of your library until you exile two nonland cards with mana value 4 or less. " +
            "You may cast one of those two cards without paying its mana cost. Put one of them into your hand. " +
            "Then put the other cards exiled this way on the bottom of your library in a random order.")
        alice.battlefield("Forest")
        alice.hand(breach)
        alice.library("Forest", cards[0], cards[1], "Island")
        alice.casts(breach)
        allPass()
        assertEquals("You may cast one of those two cards without paying its mana cost.", question())
        alice.chooses()
        assertEquals("Put one of them into your hand.", question())
        alice.chooses(cards[1])
        expect {
            alice.hand has cards[1]
            alice.exile.size shouldBe 0
        }
    }
}
