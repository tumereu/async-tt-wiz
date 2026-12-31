package org.asyncttwiz.android

import arcanum.api.Color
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
 * STK-023, STK-040, STK-140, STK-155 (problem report JHP5PK; owner, 2026-12-31): the cast panel a tap on the raised hand card opens sends the
 * cast as soon as an answer leaves only the payment, Autotap paying, as from a chip. It waits for Cast only where the player pays by hand.
 */
class RaisedCardPanelTest {
    private val charm = Card("Cinder Charm", "{R}", "Instant", "Choose one —\n• Cinder Charm deals 1 damage to any target.\n• You gain 2 life.")
    private val jolt = Card("Cinder Jolt", "{R}", "Instant", "Kicker {4}\nCinder Jolt deals 1 damage to any target.")
    private val burst = Card("Ember Burst", "{X}{R}", "Sorcery", "You gain X life.")
    private val blast = Card("Cinder Blast", "{X}{R}", "Sorcery", "Kicker {1}\nYou gain X life.")
    private val dasher = Card("Ember Dasher", "{R}", "Creature — Goblin", "Kicker {1}\nDash {1}{R}", "2", "1")
    private val hydra = Card("Ember Hydra", "{R}", "Creature — Hydra", "Multikicker {1}\nDash {1}{R}", "1", "1")
    private val refuge = Card("Ember Refuge", null, "Land", "This land enters tapped. As it enters, choose a color.\n{T}: Add one mana of the chosen color.")
    private val mountain = Card("Mountain", null, "Basic Land — Mountain")
    private val gain = Answer.Modes(listOf(1))
    private val damage = Answer.Modes(listOf(0))
    private val sent = mutableListOf<List<Input>>()

    /** Alice's cast of [card] with [lands] Mountains, begun by [begin]; [autotap]: her "Autotap mana sources". */
    private fun cast(card: Card, lands: Int = 1, autotap: Boolean = true, begin: CastController.(String) -> Boolean): CastController {
        val scene = EngineScene()
        repeat(lands) { scene.put(ALICE, Zone.Battlefield, mountain) }
        val (id) = scene.put(ALICE, Zone.Hand, card)
        val play = scene.board(ALICE)
        return CastController(ALICE, { play }, { }, engineSend = { sent += it; null }).also {
            it.autotap = autotap
            assertTrue(it.begin(id.card.value))
        }
    }

    private fun life(player: String) = TableItem("life/$player", TableBounds(0f, 0f, 10f, 10f), "Life", "20", owner = player, kind = TableItemKind.LIFE)
    private fun CastController.pending() = flow?.pending

    // STK-023, STK-024, STK-040 (JHP5PK): the life mode tapped: the Mountain pays and it goes out with no further press
    @Test fun aTapOnAModeSendsIt() {
        val cast = cast(charm) { startFromHand(it) }
        assertNotNull(cast.hand, "the raised card's panel")
        assertIs<Decision.Modes>(cast.pending())
        assertTrue(cast.answer(gain))
        assertEquals(gain, sent.single().filterIsInstance<Input.Answer>().first { it.answer is Answer.Modes }.answer)
        assertTrue(sent.single().filterIsInstance<Input.Answer>().any { it.answer is Answer.ManaPayment }, "Autotap paid")
        assertNull(cast.flow, "sent, the panel is gone")
    }

    // STK-023, CR 614.12a (JHP5PK): a land's colour tapped plays it at once, nothing being left to pay, whether Autotap is on or off
    @Test fun aTapOnALandsColourPlaysIt() {
        for (autotap in listOf(true, false)) {
            sent.clear()
            val cast = cast(refuge, lands = 0, autotap = autotap) { startFromHand(it) }
            assertIs<Decision.ChooseColor>(cast.pending())
            assertTrue(cast.answer(Answer.ColorChoice(Color.Green)))
            assertIs<Input.PlayLand>(sent.single().first())
            assertNull(cast.flow, "played, the panel is gone")
        }
    }

    // STK-023, STK-135 (JHP5PK: "Ready to cast." for a land): a land's panel says play throughout, a spell's cast
    @Test fun aLandsPanelSaysPlay() {
        val land = assertNotNull(cast(refuge) { startFromHand(it) }.flow)
        assertEquals(listOf("Play Ember Refuge", "Ready to play.", "play panel"), listOf(castTitle(land, "Ember Refuge"), readyText(land), panelName(land)))
        val spell = assertNotNull(cast(charm) { startFromHand(it) }.flow)
        assertEquals(listOf("Cast Cinder Charm", "Ready to cast.", "cast panel"), listOf(castTitle(spell, "Cinder Charm"), readyText(spell), panelName(spell)))
    }

    // STK-023, STK-163, STK-024: with Autotap off the mode only leaves the payment open; a Mountain tapped pays it, and Cast sends it
    @Test fun withAutotapOffItWaitsForCast() {
        val cast = cast(charm, autotap = false) { startFromHand(it) }
        assertTrue(cast.answer(gain))
        assertEquals(emptyList(), sent, "nothing goes out on the tap")
        assertIs<Decision.ManaPayment>(cast.pending())
        assertEquals(false, cast.paid, "nothing is chosen first")
        assertTrue(cast.tapSource(cast.payableSources().single()))
        assertTrue(cast.paid)
        assertEquals(emptyList(), sent)
        assertTrue(cast.cast())
        assertEquals(1, sent.size)
    }

    // STK-023, STK-163, STK-024: sources tapped on the table before the mode: the payment is the player's, so it waits for Cast
    @Test fun withSourcesPickedOnTheTableItWaitsForCast() {
        val cast = cast(charm, lands = 2) { startFromHand(it) }
        val another = cast.payableSources().first { it !in cast.paySources() }
        assertTrue(cast.tapSource(another))
        assertTrue(cast.custom)
        assertTrue(cast.answer(gain))
        assertEquals(emptyList(), sent, "nothing goes out on the tap")
        assertIs<Decision.ManaPayment>(cast.pending())
        assertEquals(setOf(another), cast.paySources())
        assertTrue(cast.cast())
        assertEquals(1, sent.size)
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

    /** The raised [card]'s panel with [lands] Mountains (their ids), its steps worked out only as they are let through, as on a slow phone. */
    private inner class SlowPanel(card: Card, lands: Int) {
        private val waiting = ArrayDeque<() -> Unit>()
        val lands: List<String>
        val cast: CastController
        init {
            val scene = EngineScene()
            this.lands = List(lands) { scene.put(ALICE, Zone.Battlefield, mountain).single().card.value }
            val (id) = scene.put(ALICE, Zone.Hand, card)
            val play = scene.board(ALICE)
            cast = CastController(ALICE, { play }, { }, engineSend = { sent += it; null },
                port = LocalCastPort(ALICE) { work, done -> waiting.addLast { done(work()) } })
            assertTrue(cast.startFromHand(id.card.value))
            letThrough()
        }
        fun x(value: Int) = cast.preview(assertIs<Decision.Announce>(cast.pending()), value)
        /** Each step waiting (and those they lead to) let through: the costs the panel showed after each. */
        fun letThrough(): List<String> = buildList {
            while (waiting.isNotEmpty()) { waiting.removeFirst()(); add(cast.payment?.cost.toString()) }
        }
    }

    // STK-024, STK-138, ZON-082 (found 2026-12-24): X at 2 of five Mountains, then the kicker ticked: {2}{R} and its {1} are paid by four, and by three
    // with it off again. The panel went over to what pays X = 0 under the 2 it still had; that never shows now, not even in between
    @Test fun anExtraTickedIsPaidBesideTheXBeingSet() {
        val panel = SlowPanel(blast, lands = 5)
        val cast = panel.cast
        panel.x(2)
        assertEquals(listOf("{2}{R}"), panel.letThrough())
        assertTrue(cast.handExtra(0))
        assertEquals(listOf("{2}{R}", "{3}{R}"), panel.letThrough(), "then X = 2 and the kicker")
        assertEquals(listOf(1), cast.hand?.times)
        assertEquals(4, cast.mana.size)
        assertTrue(cast.handExtra(0))
        assertEquals(listOf("{3}{R}", "{2}{R}"), panel.letThrough(), "then X = 2 alone again")
        assertEquals(3, cast.mana.size)
    }

    // STK-024, STK-138 (found 2026-12-24): a Mountain tapped right after X was raised to 1, before what pays that is worked out: it is part of X = 1's payment
    @Test fun aSourceTappedRightAfterTheXPaysForThatX() {
        val panel = SlowPanel(burst, lands = 3)
        val cast = panel.cast
        assertEquals("{R}", cast.payment?.cost.toString())
        val another = panel.lands.first { it !in cast.paySources() }
        panel.x(1)
        assertTrue(cast.tapSource(another))
        assertEquals("{1}{R}", panel.letThrough().last())
        assertEquals(2, cast.mana.size)
        assertTrue(another in cast.paySources(), "the one tapped pays")
        assertTrue(cast.paid)
    }

    /** The raised [card]'s panel with [lands] Mountains, its extra paid [times] times, then changed to dash: how often it is paid now. */
    private fun dashed(card: Card, lands: Int, times: Int): List<Int> {
        val cast = cast(card, lands) { startFromHand(it) }
        repeat(times) { assertTrue(cast.handExtra(0), "paid once more") }
        assertEquals(listOf(times), cast.hand?.times)
        val dash = assertNotNull(cast.hand).ways.indexOfFirst { it.name.startsWith("Dash") }
        assertTrue(cast.handWay(dash))
        assertEquals(dash, cast.hand?.way)
        assertEquals(emptyList(), sent, "nothing goes out")
        return assertNotNull(cast.hand).times
    }

    // ZON-113, STK-137 (owner, 2026-12-24: keep extras that still fit), CR 702.33a, 702.109a: a kicker turned on stays on as the way changes to dash, which
    // three Mountains still pay with it; two don't, so it goes off
    @Test fun anotherWayKeepsAnExtraThatCanStillBePaid() {
        assertEquals(listOf(1), dashed(dasher, lands = 3, times = 1))
        assertEquals(listOf(0), dashed(dasher, lands = 2, times = 1))
    }

    // ZON-113, CR 702.33c: of an extra paid several times only what can't be paid with the new way goes: four Mountains pay {R} with three multikicks, and dash's
    // {1}{R} with two
    @Test fun anotherWayKeepsAsManyTimesAsCanBePaid() {
        assertEquals(listOf(2), dashed(hydra, lands = 4, times = 3))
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
