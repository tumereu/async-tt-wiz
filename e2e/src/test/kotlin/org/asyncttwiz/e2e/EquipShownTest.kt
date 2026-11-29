package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import arcanum.engine.state.GameState
import arcanum.engine.state.TargetRef
import org.asyncttwiz.android.HistoryPlaybackPreferences
import org.asyncttwiz.android.PlayShowProbe
import org.asyncttwiz.android.StackAnimationProbe
import org.asyncttwiz.android.TableBoard
import org.asyncttwiz.android.TableProbes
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
 * Owner playtest 2026-11-29: the owner equipped a creature, and the other player was confused how it happened (did their table
 * show the Equip at all?); and holding the creature equipped with a Final Fantasy Equipment said it gains "Ability" from it, a
 * stand-in for the quoted ability's words. Alice's Mourning Edge (that Equipment's wording, equip {1}) goes on her Ash Hound.
 */
class EquipShownTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() {
        Faults.sink = sink
        PlayShowProbe.listener = null; PlayShowProbe.flight = null
        StackAnimationProbe.landed = null; StackAnimationProbe.resolving = null
        TableProbes.composedWith = null
    }

    private val deck = TestDeck("Edges", listOf(TestCards.mountain to 14, TestCards.ashHound to 13, TestCards.mourningEdge to 13))

    /** Whether [s] has Alice's Mourning Edge attached to a creature. */
    private fun attached(s: GameState?): Boolean = s != null &&
        s.battlefield.any { cardName(s, it) == "Mourning Edge" && s.obj(it)?.attachedTo is TargetRef.Object }

    /** Alice, her Hound and her Mourning Edge on the battlefield in her Main 1 (her Mountain untapped for the equip); [bobAway]:
     * Bob leaves before her first play. Her phone assumes Bob's passes, so nothing waits for him. */
    private fun aliceReadyToEquip(bobAway: Boolean) {
        startGame(deck, TestDeck.thirds(), aliceSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> listOf("Mountain", "Ash Hound", "Mourning Edge").all { it in hand(a) } })
        HistoryPlaybackPreferences(AppPlatform.current, bob.id).showPlaysMillis = HistoryPlaybackPreferences.DEFAULT_SHOW_PLAYS_MILLIS
        bothOpen()
        bothKeep(bobAway = bobAway)
        val along = if (bobAway) emptyList() else listOf(bob)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = along) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ash Hound", this)
        waitUntil("the Hound on the battlefield", along = along) { alice.field("Ash Hound").isNotEmpty() && alice.inOwnMain() && alice.state.stack.isEmpty() }
        alice.playFromHand("Mourning Edge", this)
        waitUntil("the Edge on the battlefield", along = along) { alice.field("Mourning Edge").isNotEmpty() && alice.inOwnMain() && alice.state.stack.isEmpty() }
        if (!bobAway) waitUntil("Bob's table caught up", along = along) {
            bob.field("Mourning Edge", alice.me).isNotEmpty() && !bob.shown.behind && bob.shown.show == null && bob.state.stack.isEmpty()
        }
        waitUntil("Alice's game settled") { alice.settled(this) }
    }

    /** Alice taps her Edge (its Equip, its one use), pays its {1} and picks her Hound; it resolves on her phone. */
    private fun aliceEquips(along: List<E2ePlayer>) {
        val edge = alice.field("Mourning Edge").single()
        val hound = alice.field("Ash Hound").single()
        alice.battlefieldCard("Mourning Edge").performClick()
        waitUntil("the Equip asking for its target") { alice.shows(hasContentDescription("Choose targets")) }
        alice.battlefieldCard("Ash Hound").performClick()
        waitUntil("the Edge on the Hound on Alice's phone", along = along) {
            (alice.state.obj(edge)?.attachedTo as? TargetRef.Object)?.id == hound && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
    }

    /** What Bob's table does from now on, in order: the plays shown (their kind and card), their flights, their landings and
     * the resolutions of its Stack's entries, and the first board drawn with the Edge on a creature. */
    private fun watchBob(): List<String> {
        val seen = Collections.synchronizedList(mutableListOf<String>())
        val edgeCard = atw(alice.field("Mourning Edge").single())
        PlayShowProbe.listener = { me, show, _, _, _ -> if (me == bob.id) seen += "show ${show.kind::class.simpleName} of ${
            if (show.card?.value == edgeCard) "the Edge" else show.card?.value}" }
        PlayShowProbe.flight = { me, show, target, _ -> if (me == bob.id) seen += "flight ${show.kind::class.simpleName} " +
            (if (target == null) "nowhere" else "to the Stack") }
        StackAnimationProbe.landed = { me, _ -> if (me == bob.id) seen += "landed" }
        StackAnimationProbe.resolving = { me, entries -> if (me == bob.id && entries.isNotEmpty()) seen += "resolves" }
        var drawnAttached = false
        TableProbes.composedWith = { me, inputs ->
            if (me == bob.id && !drawnAttached && attached((inputs.getOrNull(1) as? TableBoard)?.engine?.state)) {
                drawnAttached = true
                seen += "drawn attached"
            }
        }
        return seen
    }

    /** On Bob's table the Equip showed as an activated ability of the Edge, flew to the Stack and landed there; it resolved,
     * and only then was the Edge drawn on the Hound (its move onto it). */
    private fun assertBobSawTheEquip(seen: List<String>) {
        val log = seen.toList()
        val show = log.indexOf("show Activated of the Edge")
        assertTrue(show >= 0, "the Equip shown on Bob's table as the Edge's activated ability: $log")
        // From the Equip's show on (a catch-up shows the Hound's and the Edge's casts before it)
        fun after(at: Int, what: String) = log.subList(at, log.size).indexOf(what).let { if (it < 0) -1 else it + at }
        val flight = after(show, "flight Activated to the Stack")
        val landed = after(flight.coerceAtLeast(0), "landed")
        val resolves = after(landed.coerceAtLeast(0), "resolves")
        val drawn = log.indexOf("drawn attached")
        assertTrue(show < flight && flight < landed && landed < resolves && resolves < drawn,
            "shown, flown to the Stack, landed, resolved, then the Edge drawn on the Hound: $log")
        assertTrue(bob.field("Mourning Edge", alice.me).any { (bob.state.obj(it)?.attachedTo as? TargetRef.Object) != null },
            "the Edge on the Hound on Bob's board")
    }

    // HIS-112, STK-058, HIS-030 (owner playtest 2026-11-29): Bob watches live: Alice's Equip shows on his table, flies to the Stack
    // and lands there; once it resolves the Edge moves onto the Hound
    @Test fun anEquipShowsOnTheOtherTableLive() {
        aliceReadyToEquip(bobAway = false)
        val seen = watchBob()
        clockInStep {
            aliceEquips(along = listOf(bob))
            waitUntil("Bob's table past the Equip, the Edge on the Hound", along = listOf(alice)) {
                attached(bob.state) && !bob.shown.behind && bob.shown.show == null && bob.state.stack.isEmpty() && "drawn attached" in seen
            }
        }
        assertBobSawTheEquip(seen)
    }

    // HIS-112, HIS-094, STK-058, HIS-030 (owner playtest 2026-11-29): Bob is away while Alice equips; back, his catch-up playback
    // shows the Equip the same way
    @Test fun anEquipShowsOnTheOtherTableInCatchUpPlayback() {
        aliceReadyToEquip(bobAway = true)
        aliceEquips(along = emptyList())
        waitUntil("all of Alice's on the server") { alice.engine { device.session.pending.isEmpty() } }
        bob.back()
        waitUntil("Bob's catch-up") { bob.status == GameDevice.Status.CatchUp || bob.status is GameDevice.Status.Playing }
        val seen = watchBob()
        clockInStep {
            waitUntil("Bob's playback past the Equip, the Edge on the Hound") {
                if (bob.status == GameDevice.Status.CatchUp && bob.showsWatch()) bob.once { bob.tapToWatch() }
                attached(bob.state) && !bob.shown.behind && bob.shown.show == null && bob.state.stack.isEmpty() && "drawn attached" in seen
            }
        }
        assertBobSawTheEquip(seen)
    }

    // TBL-181, LOB-090 (owner playtest 2026-11-29: "Ability" instead of the quoted ability's words; placeholder text is an error):
    // holding the equipped Hound lists that it gains the Edge's quoted ability, in its words, on both tables; no fault reported
    @Test fun holdingTheEquippedCreatureShowsTheGrantedAbilitysWords() {
        aliceReadyToEquip(bobAway = false)
        aliceEquips(along = listOf(bob))
        run(skip = java.time.Duration.ofMillis(500))
        val words = hasText("If a creature dying causes a triggered ability of this creature or an emblem you own to trigger", substring = true)
        holding(alice.battlefieldCard("Ash Hound")) {
            assertTrue(alice.shows(hasContentDescription("Card inspection content")), alice.screen())
            assertTrue(alice.shows(words), "the granted ability's words on Alice's table: ${alice.screen()}")
            assertTrue(!alice.shows(hasText("\"Ability.\"", substring = true)), "no stand-in: ${alice.screen()}")
        }
        waitUntil("Alice's Hound with its Edge on Bob's table", along = listOf(alice)) {
            bob.showsOnBattlefield("Ash Hound", alice) && attached(bob.state) && !bob.shown.behind && bob.shown.show == null
        }
        holding(bob.battlefieldCard("Ash Hound", alice)) {
            assertTrue(bob.shows(words), "the granted ability's words on Bob's table: ${bob.screen()}")
        }
        assertEquals(emptyList(), faults.filter { "without text" in it.what }, "no placeholder reported")
    }
}
