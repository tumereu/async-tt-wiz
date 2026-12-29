package org.asyncttwiz.e2e

import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.PlayShowProbe
import org.asyncttwiz.android.StackAnimationProbe
import org.asyncttwiz.android.TableItemKind
import org.asyncttwiz.appui.AppPlatform
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.PlayZone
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
 * Automatic fault report N9V6GN (0.3.10): "TableScene: table scene not built". A spell's own trigger (Empty the Warrens' storm) landed on
 * the watching player's Stack while the spell itself was still held off it (it then landed first), and the table had no card to draw the trigger with. Alice
 * casts a free Ember Tempest with storm; Bob's phone shows both plays.
 */
class StormShownTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink; StackAnimationProbe.landed = null; PlayShowProbe.flight = null }

    // HIS-112, HIS-132, TBL-125: the spell and its storm trigger both show and land on Bob's Stack, his table drawn all the while
    @Test fun aSpellAndItsOwnTriggerLandOnADrawnTable() {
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

    // HIS-134, HIS-231, HIS-137, CR 702.40a, 603.3b, 707.10 (problem report SW4863; owner 2026-12-29: whatever the middle pile shows is dealt onto the
    // Stack from its top, so its last ends as the Stack's top): Alice casts three free Ember Tempests. Each spell lands on Bob's Stack
    // before its storm trigger, and the third's two copies, put on the Stack in one go, land in the order they went on it, on both tables
    @Test fun aSpellLandsBeforeItsStormAndTheCopiesInTheirOrder() {
        startGame(TestDeck("Tempests", listOf(TestCards.mountain to 10, TestCards.tempest to 30)), TestDeck.thirds(),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always), deal = { a, _ -> hand(a).count { it == "Ember Tempest" } >= 3 })
        for (player in listOf(alice, bob)) HistoryPlaybackPreferences(AppPlatform.current, player.id).showPlaysMillis = 1_000
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        class Flight(val me: String, val show: GameDevice.PlayShow, val onto: String?)
        val flights = Collections.synchronizedList(ArrayList<Flight>())
        PlayShowProbe.flight = { me, show, _, scene -> flights += Flight(me, show,
            scene.items.lastOrNull { it.zone == PlayZone.STACK && it.kind == TableItemKind.CARD }?.cardId) }
        // 1 life a spell and a copy: 1, then 2, then 3
        for (life in listOf(21, 23, 26)) {
            alice.playFromHand("Ember Tempest", this)
            clockInStep {
                waitUntil("the Tempest, its storm and its copies resolved on both tables ($life life)", timeoutSeconds = 120) {
                    alice.state.stack.isEmpty() && bob.state.stack.isEmpty() && bob.state.player(alice.me).life == life && !bob.shown.behind &&
                        bob.shown.show == null && alice.shown.show == null && alice.inOwnMain()
                }
            }
        }
        val bobs = flights.filter { it.me == bob.id }.groupBy { it.show.event }.values
        val casts = bobs.filter { group -> group.any { it.show.kind == GameDevice.PlayKind.Cast } }
        assertEquals(3, casts.size, "three casts on Bob's table")
        for (cast in casts) {
            assertEquals(listOf(GameDevice.PlayKind.Cast, GameDevice.PlayKind.Triggered), cast.map { it.show.kind }.take(2), "the spell first, then its storm")
            assertEquals(listOf(null, "entry:${cast[0].show.entry}"), cast.map { it.onto }.take(2), "the storm onto the spell")
        }
        for (player in listOf(alice, bob)) {
            val copies = flights.filter { it.me == player.id && it.show.kind == GameDevice.PlayKind.Copied }.groupBy { it.show.event }.values.single { it.size == 2 }
            val (first, second) = copies
            fun made(f: Flight) = f.show.entry.toString().filter(Char::isDigit).toLong()
            assertTrue(made(first) < made(second), "${player.name}: the copy put on the Stack first lands first: ${copies.map { it.show.entry }}")
            assertEquals("entry:${first.show.entry}", second.onto, "${player.name}: the other lands on it")
        }
    }
}
