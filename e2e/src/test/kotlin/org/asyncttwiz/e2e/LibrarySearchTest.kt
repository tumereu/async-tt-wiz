package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-05 evening (a fetch land): the library search didn't show the effect causing it, said nothing of
 * what was searched, lost its pick when hidden with the eye, and didn't show the library's other cards. Alice plays a
 * Cinder Trail and activates it ({T}, pay 1 life, sacrifice it: search for a basic land card).
 */
class LibrarySearchTest : E2e() {
    private val inPanel = hasAnyAncestor(hasContentDescription("Automatum choice"))

    // STK-056, STK-190, STK-044, STK-178, STK-176: the search panel: the Trail's ability at its right, "Search your library for a basic land card",
    // the Mountains to pick, the other cards under "Other cards"; the pick survives hiding the panel; OK finds the Mountain
    @Test fun aFetchLandsSearchShowsItsSourceAndKeepsItsPick() {
        startGame(TestDeck.trails(), deal = { a, _ -> "Cinder Trail" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Cinder Trail", this)
        waitUntil("the Trail on the battlefield", along = listOf(bob)) { alice.field("Cinder Trail").isNotEmpty() && alice.inOwnMain() }
        val mountains = alice.field("Mountain").size
        alice.battlefieldCard("Cinder Trail").performClick()
        waitUntil("Alice's search", along = listOf(bob)) {
            // Alice passes her own ability on (STK-026) as the main button says
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.shows(hasText("Search your library for a basic land card") and isHeading())
        }
        assertTrue(alice.shows(hasTestTag("choice-source") and hasContentDescription("Cinder Trail")), "the Trail at the right: ${alice.screen()}")
        assertTrue(alice.shows(hasText("Other cards") and isHeading()), "Other cards: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("Storm Spark") and inPanel), "a Storm Spark among the other cards")
        // A Storm Spark can't be picked; a Mountain can, and stays picked while the panel is hidden and shown again
        alice.nodes(hasContentDescription("Storm Spark") and inPanel)[0].performClick()
        alice.nodes(hasContentDescription("Mountain") and inPanel)[0].performClick()
        waitUntil("the Mountain picked") { alice.shows(hasContentDescription("Mountain, chosen") and inPanel) }
        assertFalse(alice.shows(hasContentDescription("Storm Spark, chosen")), "the Spark isn't picked")
        alice.tap("Hide Automatum panel")
        waitUntil("the panel hidden") { !alice.shows(hasContentDescription("Mountain, chosen") and inPanel) && alice.showsControl("Show Automatum panel") }
        alice.tap("Show Automatum panel")
        waitUntil("the pick still there") { alice.shows(hasContentDescription("Mountain, chosen") and inPanel) }
        alice.text("OK").performClick()
        waitUntil("the Mountain found, on the server", along = listOf(bob)) {
            alice.field("Mountain").size == mountains + 1 && alice.field("Cinder Trail").isEmpty() &&
                alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-056, STK-190 (owner, 2026-11-12: Recruiter of the Guard showed no other cards): a trigger's "you may search your library for
    // …" is a search too: titled by what is searched, the library's other cards under "Other cards", dimmed and unselectable
    @Test fun aSearchInsideATriggersSentenceShowsTheOtherCards() {
        startGame(TestDeck("Recruiters", listOf(TestCards.mountain to 14, TestCards.recruiter to 13, TestCards.spark to 13)),
            deal = { a, _ -> "Ember Recruiter" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Recruiter", this)
        waitUntil("the Recruiter's trigger asking", along = listOf(bob)) {
            // Alice passes her own spell and trigger on (STK-026) as the main button says
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.pending?.decision is Decision.May && alice.showsText("Yes")
        }
        // STK-285 (owner, 2026-12-25): the yes or no is titled by what it asks, never "You may"
        assertTrue(alice.shows(hasText("Search your library?") and isHeading()), "titled by its verb: ${alice.screen()}")
        assertFalse(alice.shows(hasText("You may") and isHeading()), "no \"You may\" title: ${alice.screen()}")
        alice.text("Yes").performClick()
        waitUntil("Alice's search: ${alice.screen()}") {
            alice.state.pending?.decision is Decision.ChooseObjects && alice.shows(hasContentDescription("Ember Recruiter") and inPanel)
        }
        assertTrue(alice.shows(hasText("Search your library for a creature card with toughness 2 or less") and isHeading()),
            "titled by what is searched: ${alice.screen()}")
        assertTrue(alice.shows(hasText("Other cards") and isHeading()), "Other cards: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("Storm Spark") and inPanel), "a Storm Spark among the other cards: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("Mountain") and inPanel), "a Mountain among the other cards: ${alice.screen()}")
        alice.nodes(hasContentDescription("Storm Spark") and inPanel)[0].performClick()
        // A Recruiter to find, not the trigger's own source at the panel's right
        alice.nodes(hasContentDescription("Ember Recruiter") and inPanel and !hasTestTag("choice-source"))[0].performClick()
        waitUntil("the Recruiter picked") { alice.shows(hasContentDescription("Ember Recruiter, chosen") and inPanel) }
        assertFalse(alice.shows(hasContentDescription("Storm Spark, chosen")), "the Spark isn't picked")
        val hand = alice.state.player(alice.me).hand.size
        alice.text("OK").performClick()
        waitUntil("the Recruiter found, on the server", along = listOf(bob)) {
            alice.state.player(alice.me).hand.size == hand + 1 && alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-190, STK-242, STK-243, CR 701.23a (owner, 2026-12-24: "If you search the opponent's library, you must be shown the library"): Alice
    // searches Bob's library for a creature card and there is none: nothing is asked, but her panel shows her every card of it, until her OK;
    // Bob, who sees none of it, gets no panel
    @Test fun aSearchOfTheOtherPlayersLibraryThatFindsNothingShowsItsCards() {
        startGame(TestDeck("Raids", listOf(TestCards.mountain to 20, TestCards.raid to 20)),
            TestDeck("Sparks", listOf(TestCards.mountain to 20, TestCards.spark to 20)), deal = { a, _ -> "Zinc Raid" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Zinc Raid", this)
        waitUntil("Alice's panel of Bob's library") {
            if (alice.shows(hasText("Choose target opponent") and isHeading()))
                alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
            // Alice passes her own spell on (STK-026) as the main button says
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.shown.reveal?.choice != null && alice.showsText("No card could be chosen")
        }
        val inAnswered = hasAnyAncestor(hasContentDescription("Choice"))
        assertTrue(alice.shows(hasText("Other cards") and isHeading()), "Other cards: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("Storm Spark") and inAnswered), "a Storm Spark of Bob's library: ${alice.screen()}")
        assertTrue(alice.shows(hasContentDescription("Mountain") and inAnswered), "a Mountain of Bob's library: ${alice.screen()}")
        val shown = alice.shown.reveal?.cards.orEmpty().map { it.value }.toSet()
        assertEquals(alice.state.player(bob.me).library.map(::atw).toSet(), shown, "every card of Bob's library")
        alice.revealOk()
        waitUntil("Alice's panel closed, her spell in her graveyard", along = listOf(bob)) {
            !alice.showsRevealOk() && alice.state.player(alice.me).graveyard.any { cardName(alice.state, it) == "Zinc Raid" } &&
                alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(bob.showsRevealOk(), "Bob's library isn't shown to him: ${bob.screen()}")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
