package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineTableProbe
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.StackAnimationProbe
import org.asyncttwiz.android.TableChangeKind
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.After
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Playtest Q (owner, 2026-11-29: "with multiple triggers on the stack, i suspect some anims play too fast. ex life gain, counters,
 * deaths. these usually feel like they just 'fly by'"): resolutions you can follow one by one. Bob wipes his three Ember Martyrs
 * ("When this creature dies, you gain 2 life."); on Alice's table his three triggers resolve one after another, each life gain
 * shown as its own change (its tag popping) and followed by a beat before the next.
 */
class ResolutionBeatTest : E2e() {
    private val seen = Collections.synchronizedList(ArrayList<String>())

    @After fun forgetProbes() { StackAnimationProbe.beat = null; StackAnimationProbe.resolving = null; EngineTableProbe.tagged = null }

    // TBL-150, HIS-031, TBL-125: the three triggers resolve in order on Alice's table, each gain of Bob's life shown as it resolves
    // (three changes, not one) and each resolution followed by its beat before the next resolves
    @Test fun aChainOfThreeTriggersResolvesWithABeatAfterEach() {
        startGame(TestDeck("Mountains", listOf(TestCards.mountain to 40)), TestDeck("Martyrs", listOf(TestCards.martyr to 30, TestCards.reckoning to 10)), bobStarts = true,
            // STK-185 (owner, 2026-12-23): Bob in Normal is asked their order (Quick would put three life gains, alike in every order, on)
            bobSettings = PlaySettings(mode = org.asyncttwiz.protocol.game.ResponseMode.Normal, assume = org.asyncttwiz.protocol.game.AssumeResolves.Always),
            deal = { _, b -> hand(b).count { it == "Ember Martyr" } >= 3 && "Ember Reckoning" in hand(b) })
        HistoryPlaybackPreferences(AppPlatform.current, alice.id).showPlaysMillis = HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bob.inOwnMain() }
        repeat(3) { i ->
            bob.playFromHand("Ember Martyr", this)
            waitUntil("Martyr ${i + 1} on Bob's battlefield on both tables") {
                bob.field("Ember Martyr", bob.me).size == i + 1 && alice.field("Ember Martyr", bob.me).size == i + 1 &&
                    alice.shown.show == null && bob.inOwnMain()
            }
        }
        val life = bob.state.player(bob.me).life
        StackAnimationProbe.resolving = { me, entries -> if (me == alice.id && entries.isNotEmpty()) seen += "resolves" }
        StackAnimationProbe.beat = { me, _, _ -> if (me == alice.id) seen += "beat" }
        EngineTableProbe.tagged = { me, tags ->
            if (me == alice.id) for (tag in tags) if (tag.change.key.kind == TableChangeKind.LIFE && tag.change.key.target == bob.id) seen += "Bob ${tag.tag}"
        }
        bob.playFromHand("Ember Reckoning", this)
        // CR 603.3b: three sources' triggers: Bob orders them (as they are, OK)
        waitUntil("Bob ordering the Martyrs' triggers", along = listOf(alice)) {
            bob.state.pending?.decision is Decision.OrderTriggers && bob.shows(hasText("Order triggers") and isHeading())
        }
        bob.text("OK").performClick()
        waitUntil("the Martyrs' triggers resolved on Alice's table", timeoutSeconds = 90) {
            alice.state.player(bob.me).life == life + 6 && alice.state.stack.isEmpty() && alice.shown.show == null &&
                seen.count { it.startsWith("Bob ") } == 3 && seen.lastOrNull() == "beat"
        }
        val order = seen.toList()
        val gains = order.indices.filter { order[it].startsWith("Bob ") }
        assertEquals(3, gains.size, "each life gain shown as its own change: $order")
        // Each gain comes with its resolution and is followed by a beat before the next resolution begins
        for ((n, at) in gains.withIndex()) {
            val resolves = order.subList(0, at).lastIndexOf("resolves")
            assertTrue(resolves >= 0 && order.subList(resolves, at).none { it == "beat" || it.startsWith("Bob ") },
                "gain ${n + 1} shown with its resolution, before its beat: $order")
            val next = order.subList(at + 1, order.size).indexOf("resolves").let { if (it < 0) order.size else at + 1 + it }
            assertTrue("beat" in order.subList(at + 1, next), "gain ${n + 1}'s resolution followed by its beat before the next resolves: $order")
        }
        assertTrue(order.subList(0, gains.first()).contains("beat"), "the wipe itself (its creatures dying) followed by a beat: $order")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
