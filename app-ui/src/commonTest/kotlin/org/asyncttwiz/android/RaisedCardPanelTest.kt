package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-023, STK-040, STK-140, STK-155 (push review 2026-12-24): the cast panel a tap on the raised hand card opens stops before the payment
 * until Cast: a tap on a mode in it marks the mode and shows what pays. A cast begun from a chip still goes out at once.
 */
class RaisedCardPanelTest {
    private val charm = Card("Cinder Charm", "{R}", "Instant", "Choose one —\n• Cinder Charm deals 1 damage to any target.\n• You gain 2 life.")
    private val jolt = Card("Cinder Jolt", "{R}", "Instant", "Kicker {4}\nCinder Jolt deals 1 damage to any target.")
    private val burst = Card("Ember Burst", "{X}{R}", "Sorcery", "You gain X life.")
    private val mountain = Card("Mountain", null, "Basic Land — Mountain")
    private val gain = Answer.Modes(listOf(1))
    private val damage = Answer.Modes(listOf(0))
    private val sent = mutableListOf<List<Input>>()

    /** Alice's cast of [card] with [lands] Mountains, begun by [begin]. */
    private fun cast(card: Card, lands: Int = 1, begin: CastController.(String) -> Boolean): CastController {
        val scene = EngineScene()
        repeat(lands) { scene.put(ALICE, Zone.Battlefield, mountain) }
        val (id) = scene.put(ALICE, Zone.Hand, card)
        val play = scene.board(ALICE)
        return CastController(ALICE, { play }, { }, engineSend = { sent += it; null }).also { assertTrue(it.begin(id.card.value)) }
    }

    private fun life(player: String) = TableItem("life/$player", TableBounds(0f, 0f, 10f, 10f), "Life", "20", owner = player, kind = TableItemKind.LIFE)
    private fun CastController.pending() = flow?.pending

    // STK-023, STK-040: the life mode tapped: nothing goes out, the Mountain pays and Cast is ready; another mode can still be tapped; Cast sends it
    @Test fun aTapOnAModeWaitsForCast() {
        val cast = cast(charm) { startFromHand(it) }
        assertNotNull(cast.hand, "the raised card's panel")
        assertIs<Decision.Modes>(cast.pending())
        assertTrue(cast.answer(gain))
        assertEquals(emptyList(), sent, "nothing goes out on the tap")
        assertIs<Decision.ManaPayment>(cast.pending())
        assertTrue(cast.paid, "the Mountain pays")
        // Changed in place to the mode with a target and back: still nothing goes out
        assertTrue(cast.change(0, damage))
        assertIs<Decision.Targets>(cast.pending())
        assertTrue(cast.back(0))
        assertTrue(cast.answer(gain))
        assertEquals(emptyList(), sent)
        assertTrue(cast.cast())
        assertEquals(gain, sent.single().filterIsInstance<Input.Answer>().first { it.answer is Answer.Modes }.answer)
        assertNull(cast.flow, "sent, the panel is gone")
    }

    // STK-155: a mode with a target goes on to it, and the last target picked on the table sends the spell
    @Test fun theLastTargetStillSendsIt() {
        val cast = cast(charm) { startFromHand(it) }
        assertTrue(cast.answer(damage))
        assertTrue(cast.targeting)
        assertEquals(emptyList(), sent)
        assertTrue(cast.tapTarget(life(BOB)))
        assertEquals(1, sent.size)
    }

    // STK-155, STK-149, ZON-113: the targets glow while the panel still offers its extras: one tapped then sends the spell too
    @Test fun aTargetTappedWhileThePanelOffersItsExtrasSendsIt() {
        val cast = cast(jolt) { startFromHand(it) }
        assertTrue(cast.choosing, "the panel still offers the kicker")
        assertIs<Decision.Targets>(cast.pending())
        assertTrue(cast.tapTarget(life(BOB)))
        assertEquals(1, sent.size)
    }

    // STK-140, STK-024: what Cast answers itself goes on and out: an X set to 1 with two Mountains
    @Test fun castAnswersAnXAndSendsIt() {
        val cast = cast(burst, lands = 2) { startFromHand(it) }
        assertIs<Decision.Announce>(cast.pending())
        cast.press { cast.answer(Answer.Number(1)) }
        assertEquals(1, sent.size)
    }

    // STK-023, ZON-111: from its chip the same tap still casts it at once
    @Test fun fromAChipAModeStillCastsAtOnce() {
        val cast = cast(charm) { start(it) }
        assertNull(cast.hand, "no raised card's panel")
        assertIs<Decision.Modes>(cast.pending())
        assertTrue(cast.answer(gain))
        assertEquals(1, sent.size)
    }
}
