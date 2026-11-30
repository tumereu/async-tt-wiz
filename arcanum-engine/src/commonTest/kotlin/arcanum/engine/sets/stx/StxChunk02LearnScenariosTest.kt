package arcanum.engine.sets.stx

import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.tdm.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * STX chunk 02: learn (CR 701.48a) and the cards around it: a replacement of learning that works from the graveyard (CR 614.1a, 113.6),
 * a sacrifice that learns as it dies, a spell or permanent returned to its owner's hand, an optional reach. Invented cards with the real
 * cards' oracle text.
 */
class StxChunk02LearnScenariosTest {
    private val learnWords = "(You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)"
    private val cram = Cards.invent("Cram Lesson", "{1}{B/G}", "Sorcery", "You gain 4 life.\nLearn. $learnWords")
    private val phoenix = Cards.invent("Fetching Firebird", "{3}{R}", "Creature — Phoenix", """
        Flying, haste
        When this creature enters, if you cast it, learn. $learnWords
        As long as this card is in your graveyard, if you would learn, you may instead return this card to the battlefield.
    """, "2/2")
    private val strix = Cards.invent("Dream Hawk", "{2}{U}", "Creature — Bird Illusion", """
        Flying
        When this creature becomes the target of a spell, sacrifice it.
        When this creature dies, learn. $learnWords
    """, "3/2")
    private val dispute = Cards.invent("Scholarly Quarrel", "{R}", "Instant", """
        Target creature blocks this turn if able. You may have it gain reach until end of turn.
        Learn. $learnWords
    """)
    private val divide = Cards.invent("Divide by One", "{2}{U}", "Instant", """
        Return target spell or permanent with mana value 1 or greater to its owner's hand.
        Learn. $learnWords
    """)
    private val lesson = Cards.invent("Lesson in Brevity", "{U}", "Sorcery — Lesson", "Draw a card.")
    private val zap = Cards.invent("Brisk Zap", "{R}", "Instant", "This spell deals 2 damage to target creature.")
    private val big = Cards.invent("Grand Reverie Instant", "{5}", "Instant", "You gain 2 life.")
    private val bear = Cards.invent("Grizzled Scholar Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 614.1a, 614.6: the replaced learning doesn't happen (no Lesson, no rummage); CR 113.6: the card works from the graveyard
    @Test
    fun phoenixReturnsInsteadOfLearning() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(cram)
        alice.graveyard(phoenix)
        alice.outside(lesson)
        alice.casts(cram)
        playOut(may = true)
        expect {
            phoenix.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
            alice.life shouldBe 24
        }
        assertTrue(pending == null)
    }

    // CR 614.1a: "may": declining leaves the learning to happen, and the card stays in the graveyard
    @Test
    fun decliningTheReturnLearns() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(cram)
        alice.graveyard(phoenix)
        alice.outside(lesson)
        alice.casts(cram)
        playOut(lesson, may = false, options = listOf("a Lesson"))
        expect {
            phoenix.zone shouldBe Zone.Graveyard
            alice.hand has lesson
        }
    }

    // CR 603.1, 603.2: Bob's spell targets the Hawk; its trigger makes Alice sacrifice it; it dying makes her learn (CR 700.4)
    @Test
    fun targetedByASpellItIsSacrificedAndLearns() = scenario {
        alice.battlefield(strix)
        alice.outside(lesson)
        bob.battlefield("Mountain")
        bob.hand(zap)
        alice.passes()
        bob.casts(zap, target = strix)
        playOut(lesson, options = listOf("a Lesson"))
        expect {
            strix.zone shouldBe Zone.Graveyard
            alice.hand has lesson
        }
    }

    // CR 202.3, 115.1: a land has mana value 0, so the one legal target (chosen on its own) is the Bear, and Alice's spell on the stack is
    // another kind of legal target
    @Test
    fun divideReturnsAPermanentWithManaValueOneOrMore() = scenario {
        alice.battlefield("Island", "Island", "Island", "Mountain", bear)
        alice.hand(divide)
        alice.casts(divide, target = bear)
        playOut(options = listOf("nothing"))
        expect {
            alice.hand has bear
            alice.battlefield has "Mountain"
        }
    }

    // CR 608.2b, 112.1: a spell returned to its owner's hand doesn't resolve, so Bob doesn't gain life
    @Test
    fun divideReturnsASpell() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(divide)
        bob.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        bob.hand(big)
        alice.passes()
        bob.casts(big)
        bob.passes()
        alice.casts(divide, target = big)
        playOut(options = listOf("nothing"))
        expect {
            bob.hand has big
            bob.life shouldBe 20
        }
    }

    // CR 611.2a, 702.17: the reach is optional; with "may" yes the target has reach until end of turn
    @Test
    fun disputeMayGiveReach() = scenario {
        alice.battlefield("Mountain")
        alice.hand(dispute)
        bob.battlefield(bear)
        alice.casts(dispute, target = bear)
        playOut(options = listOf("nothing"))
        expect { bear hasKeyword Keyword.Reach.kind }
    }

    @Test
    fun disputeMayDeclineReach() = scenario {
        alice.battlefield("Mountain")
        alice.hand(dispute)
        bob.battlefield(bear)
        alice.casts(dispute, target = bear)
        playOut(may = false, options = listOf("nothing"))
        expect { bear lacksKeyword Keyword.Reach.kind }
    }
}
