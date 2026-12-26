package org.asyncttwiz.e2e

import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.StackAnimationProbe
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Automatic fault report N9V6GN (0.3.10): "TableScene: table scene not built". A spell's own trigger (Empty the Warrens' storm) landed on
 * the watching player's Stack while the spell itself was still held off it, and the table had no card to draw the trigger with. Alice
 * casts a free Ember Tempest with storm; Bob's phone shows both plays.
 */
class StormShownTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink; StackAnimationProbe.landed = null }

    // HIS-112, HIS-132, TBL-125: the spell and its storm trigger both show and land on Bob's Stack, his table drawn all the while
    @Test fun aSpellsOwnTriggerLandsBeforeItOnADrawnTable() {
        startGame(TestDeck("Tempests", listOf(TestCards.mountain to 20, TestCards.tempest to 20)), TestDeck.thirds(),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always), deal = { a, _ -> "Ember Tempest" in hand(a) })
        for (player in listOf(alice, bob)) HistoryPlaybackPreferences(AppPlatform.current, player.id).showPlaysMillis = 1_500
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        val landed = Collections.synchronizedList(ArrayList<String>())
        StackAnimationProbe.landed = { me, entry -> if (me == bob.id) landed += entry }
        alice.playFromHand("Ember Tempest", this)
        clockInStep {
            waitUntil("the Tempest and its storm resolved on both tables", timeoutSeconds = 90) {
                alice.state.stack.isEmpty() && bob.state.stack.isEmpty() && bob.state.player(alice.me).life == 21 && !bob.shown.behind && bob.shown.show == null
            }
        }
        assertEquals(2, landed.size, "both plays landed on Bob's Stack: $landed")
        assertTrue(faults.none { it.area in setOf("TableScene", "CombatStackPresentation", "TablePresentation") }, "the table was drawn throughout: $faults")
    }
}
