package org.asyncttwiz.android

import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.automatum.boundary.CastAnswer
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ZON-082, STK-140 (problem report 9RSRF5, "kicker ticking in cast panel misses latency hiding"): a tap on an extra's box in a hand
 * card's cast panel changed it only once Automatum had worked the tap out, half a second later on a phone. The box (a multikicker's
 * ×N, its "−") changes the moment it is tapped; taps made while Automatum works wait their turn, as taps on the payment do, and one
 * Automatum then refuses goes back with the reason in the panel. Here the work is held until the test lets it through, as a slow
 * worker thread would.
 */
class CastExtraTapTest {
    /** The work the cast panel asked for, waiting to be let through in order. */
    private val waiting = ArrayDeque<() -> Unit>()
    /** The next step let through is refused, as Automatum refuses a choice it doesn't allow. */
    private var refuseNext = false

    /** Another permanent's extra is offered ahead of the card's own (as a Defiler on the battlefield gives it, ZON-108): the
     * answers show it first, and the steps asked carry its count, which the engine (without that permanent here) is not given. */
    private var granted = false
    private val grantedChip = org.asyncttwiz.automatum.CastExtraChip("Pay 2 life", null, null, repeatable = false, affordable = true,
        full = "From Ember Defiler: As an additional cost to cast red permanent spells, you may pay 2 life.", key = "granted#0")

    private fun withGranted(answer: CastAnswer): CastAnswer {
        val show = answer as? CastAnswer.Show ?: return answer
        val hand = show.panel.hand?.takeIf { granted } ?: return answer
        return CastAnswer.Show(show.panel.copy(hand = hand.copy(extras = listOf(grantedChip) + hand.extras, times = listOf(0) + hand.times)))
    }

    private fun withoutGranted(request: org.asyncttwiz.automatum.boundary.CastRequest): org.asyncttwiz.automatum.boundary.CastRequest {
        if (!granted) return request
        return when (val op = request.op) {
            is org.asyncttwiz.automatum.boundary.CastOp.HandChoice -> request.copy(op = op.copy(times = op.times.drop(1), keys = op.keys?.drop(1)))
            is org.asyncttwiz.automatum.boundary.CastOp.Follow -> request.copy(op = op.copy(hand = op.hand?.let { it.copy(times = it.times.drop(1), keys = it.keys?.drop(1)) }))
            else -> request
        }
    }

    private fun letThrough() { while (waiting.isNotEmpty()) waiting.removeFirst()() }

    private fun logged(text: String) = AppLog.text().lines().any { text in it }

    /** Alice's cast panel of her [card], opened from her hand with one Mountain out ({R} to spend), its work held. */
    private fun panel(card: String, extras: Int = 1): CastController {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(card, "Mountain"))))
        kit.opening()
        kit.playLand()
        val f = kit.scenario.f
        val game = EngineGame(f.game.id, f.a, f.base, kit.scenario.sim.snapshot(f.a), worker = HostWorker)
        val local = LocalCastPort(game.me) { work: () -> CastAnswer, done: (CastAnswer) -> Unit ->
            waiting.addLast {
                val answer = work()
                done(if (refuseNext) CastAnswer.Refuse(CastController.NOT_ALLOWED).also { refuseNext = false } else withGranted(answer))
            }
        }
        val port = object : CastPort by local {
            override fun ask(request: org.asyncttwiz.automatum.boundary.CastRequest, play: TableBoard?, stacks: () -> List<List<String>>?,
                done: (CastAnswer) -> Unit) = local.ask(withoutGranted(request), play, stacks, done)
        }
        val cast = CastController(game.me, { game.play() }, { }, shake = { _, _ -> }, engineSend = { null }, port = port)
        val s = game.shown!!.engine
        val id = s.player(PlayerId(game.me)).hand.first { s.obj(it)?.definition?.faces?.first()?.name == card }
        assertTrue(cast.startFromHand((id as ObjectId.Card).card.value), "the cast panel opens")
        letThrough()
        assertEquals(List(extras) { 0 }, assertNotNull(cast.hand, "the panel with its extras").times)
        return cast
    }

    // ZON-082, STK-140 (problem report 9RSRF5): the Kit's Offspring box is checked the moment it is tapped, while Automatum works it
    // out; tapped again meanwhile it is unchecked at once, that tap waiting its turn; let through, Automatum has worked out both
    @Test fun anExtrasBoxChangesAtOnceAndATapMeanwhileWaitsItsTurn() {
        val cast = panel(Choices.KIT)
        assertTrue(cast.handExtra(0), "the box tapped")
        assertTrue(cast.busy, "Automatum works it out")
        assertEquals(listOf(1), cast.hand!!.times, "checked at once")
        assertTrue(cast.handExtra(0), "tapped again meanwhile")
        assertEquals(listOf(0), cast.hand!!.times, "unchecked at once")
        letThrough()
        assertFalse(cast.busy)
        assertEquals(listOf(0), cast.hand!!.times, "both worked out: off")
        assertTrue(cast.handExtra(0))
        assertEquals(listOf(1), cast.hand!!.times, "checked at once")
        letThrough()
        assertEquals(listOf(1), cast.hand!!.times, "worked out: on")
        assertNull(cast.notice)
        // Each tap in the log, with how long it waited and how long Automatum took
        assertTrue(logged("Cast panel: extra Offspring + tapped (on → off), shown at once"), "the tap logged")
        assertTrue(logged("Cast panel: extra Offspring + (on → off) taken after waiting "), "the tap taken logged")
        assertTrue(logged("Cast panel: extra Offspring + (off → on) worked out in "), "its step's time logged")
    }

    // ZON-082, STK-140: the Hatchling's multikicker counts up at once; a tap made meanwhile beyond what the mana pays shows ×2, then
    // goes back once Automatum has worked out the one before it, the panel saying why; its "−" counts down at once
    @Test fun aCountBeyondWhatTheManaPaysGoesBackWithWhy() {
        val cast = panel(Choices.HATCHLING)
        // Owner 2026-12-01: as the card says it, never "Kicker" (CR 702.33c)
        assertEquals("Multikicker", cast.hand!!.extras.single().name)
        assertTrue(cast.handExtra(0))
        assertEquals(listOf(1), cast.hand!!.times, "×1 at once")
        assertTrue(cast.handExtra(0), "once more meanwhile")
        assertEquals(listOf(2), cast.hand!!.times, "×2 at once")
        letThrough()
        assertFalse(cast.busy)
        assertEquals(listOf(1), cast.hand!!.times, "back to ×1: one Mountain pays one")
        assertEquals("Multikicker {R} ×2 can't be paid now.", cast.notice, "as its chip names it")
        assertFalse(cast.handExtra(0), "not counted up again: it can't be paid")
        assertEquals(listOf(1), cast.hand!!.times)
        assertTrue(cast.handLess(0))
        assertEquals(listOf(0), cast.hand!!.times, "its − at once")
        letThrough()
        assertEquals(listOf(0), cast.hand!!.times)
        assertNull(cast.notice)
    }

    // STK-140, STK-024 (owner, 2026-12-27): taps on the payment while Automatum works out a step wait their turn too and are taken when it is done
    @Test fun aTapOnThePaymentMeanwhileWaitsItsTurn() {
        val cast = panel(Choices.HATCHLING)
        assertTrue(cast.handExtra(0))
        letThrough()
        val mountain = cast.payableSources().single()
        val paying = cast.paySources()
        assertTrue(cast.tapSource(mountain))
        assertTrue(cast.busy, "Automatum works the tap out")
        assertTrue(cast.tapSource(mountain), "a second tap is taken")
        assertTrue(cast.tapSource(mountain), "and a third")
        letThrough()
        assertFalse(cast.busy)
        assertEquals(setOf(mountain) - paying, cast.paySources(), "all three applied, one after the other")
        assertEquals(listOf(1), cast.hand!!.times)
    }

    // ZON-082, STK-140: a tap Automatum refuses goes back with Automatum's reason in the panel, the extras' taps made after it with it
    @Test fun aTapAutomatumRefusesGoesBackWithTheReason() {
        val cast = panel(Choices.KIT)
        refuseNext = true
        assertTrue(cast.handExtra(0))
        assertEquals(listOf(1), cast.hand!!.times, "checked at once")
        assertTrue(cast.handExtra(0))
        assertTrue(cast.handExtra(0))
        assertEquals(listOf(1), cast.hand!!.times, "unchecked and checked again at once")
        letThrough()
        assertFalse(cast.busy)
        assertEquals(listOf(0), cast.hand!!.times, "back to what Automatum worked out")
        assertEquals(CastController.NOT_ALLOWED, cast.notice)
        assertTrue(logged("the 2 extras' taps after it with it"), "the taps dropped with it logged")
    }

    // ZON-082, STK-140: with one Mountain the Pairling's kicker and offspring can't both be paid. With the kicker on, its box tapped
    // off and then the offspring's tapped meanwhile: the offspring's tap waits for the kicker's to be worked out (which lets it be
    // paid) instead of being turned down on what the panel said before
    @Test fun aTapMeanwhileIsJudgedOnWhatTheTapBeforeItLeaves() {
        val cast = panel(Choices.PAIRLING, extras = 2)
        assertTrue(cast.handExtra(0), "the kicker on")
        letThrough()
        assertEquals(listOf(1, 0), cast.hand!!.times)
        assertFalse(cast.hand!!.extras[1].affordable, "the offspring can't be paid besides it")
        assertFalse(cast.handExtra(1), "not turned on: it can't be paid now")
        assertTrue(cast.handExtra(0), "the kicker off")
        assertTrue(cast.busy, "Automatum works it out")
        assertTrue(cast.handExtra(1), "the offspring tapped meanwhile")
        assertEquals(listOf(0, 1), cast.hand!!.times, "both shown at once")
        letThrough()
        assertFalse(cast.busy)
        assertEquals(listOf(0, 1), cast.hand!!.times, "worked out: the offspring on")
        assertNull(cast.notice)
    }

    // ZON-082, ZON-108, STK-140: a tap waiting its turn finds its extra by the engine's name for it, not by its place in the panel. The
    // Kit's Offspring checked, then unchecked meanwhile; as Automatum works out the first, another permanent's extra comes in ahead
    // of it: the waiting tap still unchecks the Offspring (by its place it would have checked the other). Then that extra is tapped
    // while the Offspring's next tap is worked out and goes away meanwhile: its tap is dropped, the log saying why
    @Test fun aWaitingTapFindsItsExtraWhenTheExtrasBeforeItChange() {
        val cast = panel(Choices.KIT)
        val offspring = cast.hand!!.extras.single().key
        assertTrue(cast.handExtra(0), "the Offspring checked")
        assertTrue(cast.handExtra(0), "and unchecked meanwhile")
        granted = true
        letThrough()
        assertEquals(listOf("granted#0", offspring), cast.hand!!.extras.map { it.key }, "the other extra ahead of the Offspring")
        assertEquals(listOf(0, 0), cast.hand!!.times, "the waiting tap unchecked the Offspring, nothing else")
        assertTrue(cast.handExtra(1), "the Offspring checked again")
        assertTrue(cast.handExtra(0), "the other extra tapped meanwhile")
        assertEquals(listOf(1, 1), cast.hand!!.times, "both shown at once")
        granted = false
        letThrough()
        assertEquals(listOf(offspring), cast.hand!!.extras.map { it.key }, "the other extra gone")
        assertEquals(listOf(1), cast.hand!!.times, "the Offspring on; the gone extra's tap dropped")
        assertTrue(logged("(granted#0) not taken after waiting "), "the dropped tap logged")
        assertTrue(logged("that extra is no longer offered"), "with why")
    }
}
