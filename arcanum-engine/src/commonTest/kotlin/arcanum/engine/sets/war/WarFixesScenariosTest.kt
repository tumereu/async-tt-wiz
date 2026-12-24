package arcanum.engine.sets.war

import arcanum.api.TurnStep
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** War of the Spark fixes in play: God-Eternal Kefnet's reveal of the first card its controller draws each turn, a choice made as the card
 * is drawn, and its linked trigger copying a revealed instant or sorcery card, the copy cast as the trigger resolves for {2} less while the
 * card stays in the hand; only the first card drawn in a turn, only its controller's (3 players), and only its own reveals trigger it, not
 * miracle's; miracle's reveal is the same choice, declined without a trigger. */
class WarFixesScenariosTest {
    private val tehuti = Cards.invent("God-Eternal Tehuti", "{2}{U}{U}", "Legendary Creature — Zombie God", """
        Flying
        You may reveal the first card you draw each turn as you draw it. Whenever you reveal an instant or sorcery card this way, copy that card and you may cast the copy. That copy costs {2} less to cast.
        When God-Eternal Tehuti dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
    """.trimIndent(), "4/5")
    private val jab = Cards.invent("Cinder Jab WFX", "{2}{R}", "Sorcery", "Cinder Jab WFX deals 3 damage to any target.")
    private val seer = Cards.invent("Ledger Seer WFX", "{0}", "Artifact", "{0}: Draw a card.")
    private val insight = Cards.invent("Sudden Insight WFX", "{3}{U}", "Instant", "You gain 3 life.\nMiracle {U}")

    /** Answers the open question whether the card being drawn is revealed: yes or no (owner, 2026-12-23: a yes or no, one card
     * being drawn at a time, CR 121.2). */
    private fun Scenario.reveal(yes: Boolean) {
        decision<Decision.May>()
        answer(Answer.YesNo(yes))
    }

    /** The sorcery drawn first is revealed: as the trigger resolves its copy is cast in the draw step for {R}, the one Mountain, and deals 3
     * damage; the card itself stays in the hand and no copy is left over. */
    // CR 701.20a, 121.1: revealed as it is drawn, its controller's choice; CR 707.12: the copy is made in the hand and cast while the trigger
    // resolves, timing permissions of its type ignored (CR 608.2g); CR 601.2f, 118.7: {2} less leaves {R}; CR 704.5e: a copy of a card
    // outside the Stack and the battlefield ceases to exist
    @Test
    fun aRevealedSorceryIsCopiedAndTheCopyCastForTwoLess() = scenario {
        alice.battlefield(tehuti, "Mountain")
        alice.library(jab, "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Draw, turn = 3)
        val reveal = decision<Decision.May>()
        assertEquals(alice.id, reveal.player)
        assertEquals(card(tehuti), reveal.source)
        assertEquals(listOf(card(jab)), reveal.about, "asked about the card drawn, shown to its player")
        assertEquals("You may reveal the first card you draw each turn as you draw it.", reveal.text)
        reveal(true)
        resolveAll()
        may(true)
        targets("bob")
        paySuggested()
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.hand.names shouldBe listOf(jab)
            alice.graveyard.names shouldBe emptyList<String>()
        }
        assertEquals(TurnStep.Draw, state.turn.step)
    }

    /** Not revealed, or a land revealed: nothing triggers; the copy declined: none is left in the hand. */
    // CR 701.20a: the reveal is a choice; CR 603.2, 607.2h: only an instant or sorcery card revealed this way triggers; CR 707.12a, 704.5e
    @Test
    fun withoutARevealedInstantOrSorceryNothingIsCopied() = scenario {
        alice.battlefield(tehuti, seer)
        alice.library(jab, "Island", jab, "Island")
        bob.library("Island", "Island")
        alice.activates(seer)
        resolveAll()
        reveal(false)
        assertTrue(state.stack.isEmpty() && pending == null, "declined: no trigger")
        advanceTo(TurnStep.Draw, turn = 3)
        reveal(true)
        resolveAll()
        assertTrue(state.stack.isEmpty() && pending == null, "a land revealed: no trigger")
        alice.activates(seer)
        resolveAll()
        assertTrue(state.stack.isEmpty() && pending == null, "the second card drawn this turn: no reveal")
        expect { alice.hand.names shouldBe listOf(jab, "Island", jab) }
    }

    /** In a game of three, the reveal is asked of Tehuti's controller only, and also for the first card they draw in another player's turn. */
    // CR 701.20a, 121.1: "the first card you draw each turn", each turn, yours only; CR 707.12: the copy cast as the trigger resolves
    @Test
    fun onlyItsControllersFirstDrawEachTurnInAnyTurn() = scenario(players = 3) {
        alice.battlefield(tehuti, seer, "Mountain")
        alice.library(jab, "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        turn(number = 2, active = bob, step = TurnStep.Upkeep)
        advanceTo(TurnStep.Draw)
        assertNull(pending, "bob's draw: nobody is asked")
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(seer)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        reveal(true)
        resolveAll()
        may(true)
        targets("carol")
        paySuggested()
        resolveAll()
        expect { carol.life shouldBe 17 }
    }

    /** The card revealed as it is drawn is seen by the other player while the triggers its reveals caused wait to be put on the Stack and
     * while they are on it, and is hidden again once both have left it. */
    // CR 701.20a: "If revealing a card causes a triggered ability to trigger, the card remains revealed until that triggered ability leaves
    // the stack"; CR 603.3b: its controller orders the two triggers
    @Test
    fun theRevealedCardStaysRevealedUntilItsTriggersLeaveTheStack() = scenario {
        alice.battlefield(tehuti, "Island")
        alice.library(insight, "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Draw, turn = 3)
        reveal(true)
        reveal(true)
        val drawn = card(insight)
        val order = decision<Decision.OrderTriggers>()
        assertTrue(drawn in Host.visible(state, bob.id), "while its triggers wait to be put on the Stack")
        answer(Answer.Order(order.triggers.indices.toList()))
        assertEquals(2, state.stack.size)
        assertTrue(drawn in Host.visible(state, bob.id), "while they are on the Stack")
        resolveAll()
        may(false)
        assertEquals(1, state.stack.size)
        assertTrue(drawn in Host.visible(state, bob.id), "while one of them is still on the Stack")
        resolveAll()
        may(false)
        assertTrue(state.stack.isEmpty())
        assertFalse(drawn in Host.visible(state, bob.id), "hidden again")
        expect { alice.hand.names shouldBe listOf(insight) }
    }

    /** A miracle card drawn first with Tehuti in play: two reveals, each its own ability's; Tehuti's alone triggers only Tehuti, miracle's
     * alone only the miracle trigger, and miracle's declined triggers nothing. */
    // CR 607.2h, 603.11: each trigger is linked to the static ability printed with it and sees only its reveals; CR 701.20c: a revealed card
    // may be revealed again; CR 702.94a: miracle's reveal is its owner's choice as the card is drawn
    @Test
    fun eachRevealTriggersOnlyItsOwnLinkedAbility() = scenario {
        alice.battlefield(tehuti, seer, "Island")
        alice.library(insight, insight, "Island")
        bob.library("Island", "Island")
        alice.activates(seer)
        resolveAll()
        val own = decision<Decision.May>()
        val drawn = kotlin.test.assertNotNull(own.source)
        assertEquals(arcanum.api.Zone.Library, state.obj(drawn)?.zone, "miracle's own reveal first, of the card itself as it was in the library")
        assertEquals(emptyList(), own.about)
        assertEquals("You may reveal this card as you draw it.", own.text)
        reveal(false)
        val tehutis = decision<Decision.May>()
        assertEquals(card(tehuti), tehutis.source)
        assertEquals(listOf(drawn), tehutis.about, "the same one card, asked again for Tehuti's reveal (CR 701.20c)")
        reveal(true)
        resolveAll()
        may(false)
        assertTrue(state.stack.isEmpty() && pending == null, "Tehuti's trigger only, its copy not cast")
        advanceTo(TurnStep.Draw, turn = 3)
        reveal(true)
        reveal(false)
        resolveAll()
        may(true)
        paySuggested()
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.hand.names shouldBe listOf(insight)
            alice.graveyard.names shouldBe listOf(insight)
        }
    }
}
