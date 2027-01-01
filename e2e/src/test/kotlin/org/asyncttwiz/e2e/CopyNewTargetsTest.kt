package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.CHOICE_SOURCE_NAME_TAG
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Problem report N6J6XR (owner playtest, 2026-12-25): Alice's Ember Gambler won its flip and copied her Ember Finale, whose target was an instant card in
 * her graveyard: she was never asked for the copy's new targets though another card there was legal too (CR 707.10c, the copy's X taken as 0,
 * CR 707.10), and the kicker question of the card cast as the Finale resolved had no text at all.
 */
class CopyNewTargetsTest : E2e() {
    private val deck = TestDeck("Finales", listOf(TestCards.shard to 9, TestCards.gambler to 5, TestCards.sifter to 5, TestCards.finale to 5,
        TestCards.jab to 8, TestCards.tonic to 8))

    /** Alice has [shards] Ember Shards out and an Ember Jab and an Ember Tonic in her graveyard, an Ember Finale in hand; [gambler]: and her Ember Gambler
     * out, whose next flip is won. */
    private fun finaleReady(gambler: Boolean, shards: Int = 2) {
        // Bob holds a free Glimmer: he could respond, so Alice's copy stays on the Stack until he passes. With seven Mountains his Quick passes by
        // itself (HIS-176) and the copy resolves at once, never seen waiting there (full run, 2026-12-31)
        startGame(deck, TestDeck.glimmers(), deal = { a, b -> "Idle Glimmer" in hand(b) &&
            hand(a).count { it == "Ember Shard" } >= shards && "Ember Sifter" in hand(a) && "Ember Finale" in hand(a) &&
                (!gambler || "Ember Gambler" in hand(a) && coinFlips(a, 1).single()) && library(a).take(2).toSet() == setOf("Ember Jab", "Ember Tonic")
        })
        bothOpen()
        bothKeep(bobAway = false)
        for (card in List(shards) { "Ember Shard" } + listOfNotNull("Ember Sifter", "Ember Gambler".takeIf { gambler })) {
            val before = alice.field(card).size
            alice.playFromHand(card, this)
            waitUntil("$card on Alice's battlefield", along = listOf(bob)) {
                if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                alice.field(card).size == before + 1 && alice.state.stack.isEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
            }
        }
        assertEquals(2, alice.state.player(alice.me).graveyard.size, "the Jab and the Tonic milled")
    }

    /** Alice casts her Finale for X = 1 at the Jab in her graveyard. */
    private fun castsTheFinale() {
        alice.playFromHand("Ember Finale", this)
        waitUntil("the cast panel, X at 0: ${alice.screen()}") { alice.shows(hasContentDescription("Value 0")) }
        alice.tap("One more")
        waitUntil("X at 1") { alice.shows(hasContentDescription("Value 1")) }
        alice.tap("Cast")
        waitUntil("the target bar: ${alice.screen()}") { alice.shows(hasContentDescription("Choose targets")) }
        picks("Ember Jab")
        // The slot for a sorcery card, if asked: there is none
        waitUntil("the Finale cast (${alice.stepArrow()}): ${alice.screen()}", along = listOf(bob)) {
            // An "up to one" slot ends with the main button once its pick is made
            if (alice.state.stack.isEmpty() && alice.stepArrow() in setOf("Done", "OK", "Next", "Cast")) alice.once { alice.tap(alice.stepArrow()!!) }
            alice.state.stack.isNotEmpty()
        }
    }

    /** Alice opens her glowing graveyard and picks [card] there (never the card of that name in her hand). */
    private fun picks(card: String) {
        val inPile = hasContentDescription("Graveyard panel: $card", substring = true)
        fun laidOut() = alice.shows(inPile) && alice.nodes(inPile)[0].fetchSemanticsNode().boundsInRoot.let { it.width > 0f && it.height > 0f }
        if (!laidOut()) alice.node(hasContentDescription("${alice.name} graveyard, ", substring = true)).performClick()
        waitUntil("$card in the open graveyard: ${alice.screen()}") { laidOut() }
        alice.nodes(inPile)[0].performClick()
    }

    private fun aliceResolvesUntil(what: String, done: () -> Boolean) = waitUntil("$what: ${alice.screen()}", along = listOf(bob)) {
        if (!done() && alice.state.pending == null && alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
        done()
    }

    // STK-288, CR 707.10, 707.10c
    @Test fun aCopysNewTargetsAreAskedAmongAllItsXAllows() {
        finaleReady(gambler = true)
        castsTheFinale()
        aliceResolvesUntil("a question of Alice's") { alice.state.pending?.decision?.player == alice.me && alice.current() }
        val top = alice.state.stack.last()
        assertEquals(StackItemKind.Triggered, alice.state.stackItems[top]?.kind, "asked as the Gambler's trigger makes the copy, " +
            "not only as the copy resolves: ${alice.state.pending?.decision}")
        waitUntil("asked whether to: ${alice.screen()}") { alice.showsText("Choose new targets for the copy?", substring = true) }
        alice.text("Yes").performClick()
        waitUntil("the copy's target bar, asking as the Finale's did: ${alice.screen()}") {
            alice.shows(hasContentDescription("Choose targets")) && alice.showsText("Choose up to one target instant card", substring = true)
        }
        val asked = alice.state.pending?.decision as Decision.Targets
        assertEquals(alice.state.player(alice.me).graveyard.toSet(), asked.options.map { (it as TargetRef.Object).id }.toSet(), "the Jab and the Tonic")
        picks("Ember Tonic")
        waitUntil("the copy on the Stack at the Tonic: ${alice.screen()}") {
            alice.state.stack.size == 2 && alice.state.pending == null && alice.state.stackItems.getValue(alice.state.stack.last()).targets.values.flatten() ==
                alice.named(alice.state.player(alice.me).graveyard, "Ember Tonic").map { TargetRef.Object(it) }
        }
        aliceResolvesUntil("what the copy casts") { alice.state.pending?.decision is Decision.ChooseObjects && alice.shows(hasContentDescription("Automatum choice")) }
        assertEquals(alice.named(alice.state.player(alice.me).graveyard, "Ember Tonic"), (alice.state.pending?.decision as Decision.ChooseObjects).options)
    }

    // STK-181, STK-226, STK-285, LOB-090
    @Test fun theKickerOfACardCastAsSomethingResolvesIsAskedInWords() {
        // Two Shards pay the Finale, the third can pay the kicker (one that can't be paid isn't asked)
        finaleReady(gambler = false, shards = 3)
        castsTheFinale()
        aliceResolvesUntil("what the Finale casts") { alice.state.pending?.decision is Decision.ChooseObjects && alice.shows(hasContentDescription("Automatum choice")) }
        assertTrue(alice.showsText("You may cast up to one target instant card", substring = true), "its own sentence: ${alice.screen()}")
        // The panel's "About:" shows the target too: the one to pick is the last
        val jabs = alice.nodes(hasContentDescription("Ember Jab"))
        jabs[jabs.fetchSemanticsNodes().size - 1].performClick()
        waitUntil("the Jab picked: ${alice.screen()}") { alice.shows(hasContentDescription("Ember Jab, chosen", substring = true)) }
        alice.tap("OK")
        waitUntil("the kicker's question: ${alice.screen()}") {
            alice.state.pending?.decision is Decision.May && alice.shows(hasText("Kicker") and isHeading())
        }
        assertTrue(alice.shows(hasTestTag(CHOICE_SOURCE_NAME_TAG) and hasText("Ember Jab")), "the spell being cast named: ${alice.screen()}")
        assertTrue(alice.showsText("Ember Jab deals 1 damage to any target.", substring = true), "its text: ${alice.screen()}")
        assertFalse(alice.shows(hasContentDescription("Hidden card")), "never a card back: ${alice.screen()}")
    }
}
