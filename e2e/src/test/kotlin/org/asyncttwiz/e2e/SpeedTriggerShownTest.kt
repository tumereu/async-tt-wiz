package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.state.PlayerStatus
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.PLAY_SHOW_TAG
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-12-14 (prod 0.3.9): speed's increase (start your engines!, CR 702.179d), a triggered ability with no source,
 * was shown large in the middle of the table (HIS-112) as "Ability's ability", and no fault was reported. Alice has an Ember Racer
 * out and burns Bob with her phone assuming his passes, so the Spark and the speed increase resolve at once, nobody stopping; both
 * tables show the speed increase by its rule's name, "Speed's ability" (STK-022), never a stand-in.
 */
class SpeedTriggerShownTest : E2e() {
    private val faults = Collections.synchronizedList(ArrayList<Fault>())
    private var sink: ((Fault) -> Unit)? = null

    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink }

    /** Every play shown's words each table showed, in order (each once). */
    private val shown = Collections.synchronizedMap(LinkedHashMap<String, MutableList<String>>())

    private fun look(player: E2ePlayer) {
        val words = player.nodes(hasTestTag(PLAY_SHOW_TAG)).fetchSemanticsNodes().mapNotNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        }
        val seen = shown.getOrPut(player.name) { ArrayList() }
        for (w in words) if (seen.lastOrNull() != w) seen += w
    }

    private fun E2ePlayer.speed(): Int = state.player(alice.me).statuses.filterIsInstance<PlayerStatus.Speed>().singleOrNull()?.value ?: 0

    // STK-022, HIS-112, CR 702.179d: the speed increase shown in the middle of both tables is named "Speed's …"
    @Test fun theSpeedIncreaseShownInTheMiddleIsNamedSpeed() {
        startGame(TestDeck.racers(), TestDeck.sparks(), aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> listOf("Mountain", "Ember Racer", "Storm Spark").all { it in hand(a) } })
        for (player in listOf(alice, bob)) HistoryPlaybackPreferences(AppPlatform.current, player.id).showPlaysMillis = 1_500
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Racer", this)
        waitUntil("the Racer on the battlefield, speed 1, both tables caught up", timeoutSeconds = 90, along = listOf(bob)) {
            alice.field("Ember Racer").isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain() && alice.speed() == 1 &&
                bob.field("Ember Racer", owner = alice.me).isNotEmpty() && !bob.shown.behind && bob.shown.show == null
        }
        alice.playFromHand("Storm Spark", this)
        waitUntil("Alice's target bar") { alice.shows(hasText("Choose any target") and isHeading()) }
        clockInStep {
            alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick()
            waitUntil("the Spark and the speed increase resolved on both tables, each table done showing", timeoutSeconds = 90) {
                look(alice)
                look(bob)
                alice.speed() == 2 && bob.speed() == 2 && alice.state.stack.isEmpty() && bob.state.stack.isEmpty() &&
                    bob.state.player(bob.me).life == 17 && !bob.shown.behind && bob.shown.show == null && alice.shown.show == null &&
                    (shown[alice.name].orEmpty() + shown[bob.name].orEmpty()).none { it.isEmpty() } &&
                    !alice.shows(hasTestTag(PLAY_SHOW_TAG)) && !bob.shows(hasTestTag(PLAY_SHOW_TAG))
            }
        }
        val log = shown.toMap()
        // Alice's table shows her own trigger from a board its entry isn't on yet (named from the play itself), Bob's as its Stack
        // line names it ("Speed's triggered ability · …", STK-057)
        assertTrue(log[alice.name].orEmpty().any { it.startsWith("Speed's ") }, "Alice's own trigger shown by its rule's name: $log")
        assertTrue(log[bob.name].orEmpty().any { it.startsWith("Speed's ") }, "Alice's trigger shown on Bob's table by its rule's name: $log")
        assertTrue(log.values.flatten().none { "Ability's ability" in it }, "no stand-in name: $log")
        assertEquals(emptyList(), faults.filter { it.key.startsWith("PlayShows") || it.key.startsWith("StackAbilit") }, "no stand-in reported")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "${alice.leaks.leaks} ${bob.leaks.leaks}")
    }
}
