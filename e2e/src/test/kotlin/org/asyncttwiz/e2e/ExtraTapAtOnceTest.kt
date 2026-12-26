package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import org.asyncttwiz.android.AutomatumWork
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Problem report 9RSRF5 ("kicker ticking in cast panel misses latency hiding"): in a hand card's cast panel a tap on an extra's box
 * changed it only once Automatum had worked the tap out, half a second later on a phone. Alice has two Ember Shards out and opens her
 * Ember Clan's cast panel; she taps its Kicker box three times while the Automatum worker is busy (held here, as a slow phone's is):
 * each tap checks or unchecks the box at once, the taps after the first waiting their turn. Let through, Automatum has worked all
 * three out, and Cast casts the Clan kicked, both Shards paying.
 */
class ExtraTapAtOnceTest : E2e() {
    private val kicker = hasContentDescription("Extra Kicker {1}")

    /** The Kicker box's state as Alice's cast panel says it ("on", "off"). */
    private fun E2ePlayer.kickerBox(): String? = nodes(kicker).fetchSemanticsNodes().singleOrNull()
        ?.config?.getOrNull(SemanticsProperties.StateDescription)

    private fun E2ePlayer.payment(): String? = nodes(hasContentDescription("Payment: ", substring = true)).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    /** The cast panel's Cast button: the smallest clickable node holding the word "Cast". */
    private fun E2ePlayer.castButton(): androidx.compose.ui.semantics.SemanticsNode =
        nodes(hasClickAction() and hasAnyDescendant(hasText("Cast"))).fetchSemanticsNodes().minBy { it.size.width * it.size.height }

    // ZON-082, STK-140 (problem report 9RSRF5): the Kicker box changes the moment it is tapped, Automatum still working the taps out
    @Test fun theKickerBoxChangesTheMomentItIsTapped() {
        startGame(TestDeck("Shard clans", listOf(TestCards.shard to 30, TestCards.clan to 10)),
            deal = { a, _ -> hand(a).count { it == "Ember Shard" } >= 2 && "Ember Clan" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        repeat(2) { n ->
            alice.playFromHand("Ember Shard", this)
            waitUntil("${n + 1} Shards out", along = listOf(bob)) {
                alice.field("Ember Shard").size == n + 1 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
            }
        }
        alice.playFromHand("Ember Clan", this)
        waitUntil("the Clan's cast panel: ${alice.screen()}") { alice.shows(kicker) && alice.settled(this) }
        assertEquals("off", alice.kickerBox())
        // The Automatum worker busy while the taps come: each tap's step waits behind it
        val held = CountDownLatch(1)
        AutomatumWork.Background.run({ held.await(30, TimeUnit.SECONDS) }) { }
        val seen = mutableListOf<String?>()
        try {
            repeat(3) {
                alice.node(kicker).performClick()
                seen += alice.kickerBox()
            }
        } finally {
            held.countDown()
        }
        assertEquals<List<String?>>(listOf("on", "off", "on"), seen, "the box as each tap left it, Automatum still busy")
        val drained = AtomicBoolean(false)
        AutomatumWork.Background.run({ }) { drained.set(true) }
        // forTap: the Automatum worker's queue done too, so each tap waiting is worked out before the payment is read
        waitUntil("the three taps worked out, the kicker paid by both Shards: ${alice.payment()}") {
            drained.get() && alice.settled(this, forTap = true) && alice.kickerBox() == "on" && alice.payment()?.split(", ")?.size == 2
        }
        val cast = alice.castButton()
        alice.node(androidx.compose.ui.test.SemanticsMatcher("Cast button") { it.id == cast.id }).performClick()
        waitUntil("the Clan cast kicked", along = listOf(bob)) {
            alice.field("Ember Clan").isNotEmpty() && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(2, alice.field("Ember Shard").count { alice.state.obj(it)?.tapped == true }, "kicked: both Shards paid")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
