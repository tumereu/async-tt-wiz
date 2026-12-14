package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Autoplay (owner, 2026-12-06): a remembered "you may" of Alice's is answered by whichever device runs the step, Bob's too
 * while she is away, as her own answer: Bob's game doesn't wait for her there. In Control nothing is autoplayed: his device
 * waits for her.
 */
class AutoplayDeviceTest {
    private val watcher = arcanum.engine.cards.Cards.invent("Opal Watcher", "{0}", "Enchantment", "Whenever an opponent casts a spell, you may gain 1 life.")
    private val pup = arcanum.engine.cards.Cards.invent("Opal Pup", "{0}", "Creature — Dog", "", "1/1")

    private fun life(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.player(p).life

    /**
     * Alice casts an Opal Watcher in her turn 1 and ends it; in his turn 2 Bob casts an Opal Pup and Alice, online, answers the
     * Watcher's "you may gain 1 life" yes with Remember on. Alice then leaves, in [aliceMode], and Bob casts a second Pup.
     */
    private fun secondPup(aliceMode: ResponseMode, cast: Boolean = true): DeviceSim {
        val sim = DeviceSim(EngineGames(7, List(40) { watcher } to List(40) { pup }))
        val alice = sim.alice; val bob = sim.bob
        sim.start(alice)
        for (p in listOf(alice, bob)) { assertIs<GameDevice.Acted.Sent>(sim.device(p).act(sim.keep(p))); sim.settle() }
        val alices = sim.device(alice)
        fun mainOf(p: PlayerId) = sim.server.state().engine.let { it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.pending == null }
        assertTrue(mainOf(alice), "Alice's main: ${sim.server.state().engine.turn}")
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(alice, alices.model.engine.player(alice).hand.first())))
        sim.settle()
        assertEquals(1, sim.server.state().engine.battlefield.size, "the Watcher on the battlefield")
        alices.endTurn(sim.now)
        sim.settle()
        assertTrue(mainOf(bob), "Bob's main: ${sim.server.state().engine.turn}")
        val bobs = sim.device(bob)
        // STK-213: after his cast Bob presses Resolve over the Watcher's trigger himself
        fun bobResolves(only: List<PlayerId>) {
            repeat(10) {
                val s = bobs.model.engine
                if (s.stack.isEmpty() || s.pending != null || s.priority.holder != bob || bobs.status != GameDevice.Status.YourMove) return
                assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(bob)))
                sim.settle(only = only)
            }
        }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, bobs.model.engine.player(bob).hand.first())))
        sim.settle()
        bobResolves(listOf(alice, bob))
        val may = assertIs<Decision.May>(alices.model.engine.pending?.decision, "Alice asked: ${alices.status}")
        assertIs<GameDevice.Status.Waiting>(bobs.status, "Bob waits for her: nothing remembered")
        val entry = assertIs<Remembered.May>(Autoplays.entry(alices.model, may, Answer.YesNo(true)))
        alices.settings(alices.settings.copy(autoplay = alices.settings.autoplay.with(entry)))
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(may.id, Answer.YesNo(true))))
        sim.settle()
        bobResolves(listOf(alice, bob))
        assertEquals(21, life(sim, alice))
        assertEquals(entry, bobs.opponentAutoplay.remembered.single(), "Bob's device learnt her autoplay")
        if (aliceMode != alices.settings.mode) { alices.settings(alices.settings.copy(mode = aliceMode)); sim.settle() }
        assertTrue(mainOf(bob), "Bob's main again")
        if (!cast) return sim
        // Alice leaves: only Bob's device runs
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, bobs.model.engine.player(bob).hand.first())))
        sim.settle(only = listOf(bob))
        bobResolves(listOf(bob))
        return sim
    }

    // STK-237, STK-026 (Autoplay, owner 2026-12-06): Alice away, Bob's device gives her remembered yes for her (an assumption of her
    // answer, made on his device), and his game goes on to his main phase without waiting for her
    @Test
    fun theOtherPlayersDeviceGivesARememberedAnswer() {
        val sim = secondPup(ResponseMode.AutoSkip)
        assertEquals(22, life(sim, sim.alice), "her remembered yes gained the life")
        val answered = sim.server.line().last { e -> e.engine?.steps.orEmpty().any { (it.input as? Input.Answer)?.answer is Answer.YesNo } }
        assertEquals(sim.bob.value, answered.author, "made on Bob's device")
        assertEquals(sim.bob, answered.assumed?.assumedBy, "Bob's assumption of her answer")
        assertEquals(Answer.YesNo(true), (answered.assumed?.input as? Input.Answer)?.answer)
        assertTrue(sim.device(sim.bob).status !is GameDevice.Status.Waiting, "Bob doesn't wait: ${sim.device(sim.bob).status}")
        assertEquals(false, sim.serverWaits()[sim.alice], "the game doesn't wait for Alice")
    }

    // STK-238, STK-036: Alice in Control: nothing is autoplayed, Bob's device waits for her answer
    @Test
    fun controlAsksAnyway() {
        val sim = secondPup(ResponseMode.FullControl)
        assertEquals(21, life(sim, sim.alice))
        val wait = assertIs<GameDevice.Status.Waiting>(sim.device(sim.bob).status)
        assertIs<GameDevice.Wait.Choosing>(wait.reason)
        assertEquals(true, sim.serverWaits()[sim.alice], "the game waits for Alice")
    }

    /** Alice comes back after [secondPup] in [mode]: her device loaded and played back to its first stop. */
    private fun aliceBack(mode: ResponseMode): DeviceSim {
        val sim = secondPup(ResponseMode.AutoSkip)
        val alice = sim.alice
        if (mode != sim.device(alice).settings.mode) { sim.device(alice).settings(sim.device(alice).settings.copy(mode = mode)); sim.flush(alice) }
        sim.load(alice)
        sim.device(alice).play()
        sim.device(alice).playToStop()
        return sim
    }

    // HIS-095, STK-237 (Autoplay, owner 2026-12-06): outside Control Alice's catch-up playback doesn't stop at the answer Bob's device
    // gave for her
    @Test
    fun playbackOutsideControlDoesntStopAtARememberedAnswer() {
        val sim = aliceBack(ResponseMode.AutoSkip)
        val alices = sim.device(sim.alice)
        val status = alices.status
        assertTrue(status !is GameDevice.Status.Stopped, "no stop: $status")
        // Played back past it: her local head is at or after the event of the answer assumed for her
        val answered = sim.server.line().last { e -> (e.assumed?.input as? Input.Answer)?.answer == Answer.YesNo(true) }
        val line = sim.server.line().map { it.id }
        assertTrue(line.indexOf(alices.session.localHead) >= line.indexOf(answered.id),
            "local head ${alices.session.localHead} past ${answered.id}")
    }

    // HIS-095, STK-237, STK-238: in Control her playback stops before it, as at her decisions; answering otherwise there branches
    @Test
    fun playbackInControlStopsAtARememberedAnswerAndMayBranch() {
        val sim = aliceBack(ResponseMode.FullControl)
        val alices = sim.device(sim.alice)
        // Control stops at Bob's assumed passes too: she confirms them on to the answer given for her
        repeat(20) {
            val at = alices.status as? GameDevice.Status.Stopped ?: return@repeat
            if (at.assumed !is Input.PassPriority) return@repeat
            alices.act(at.assumed)
            sim.settle(only = listOf(sim.alice))
            alices.playToStop()
        }
        val stop = assertIs<GameDevice.Status.Stopped>(alices.status)
        assertEquals(Answer.YesNo(true), (stop.assumed as Input.Answer).answer)
        val may = assertIs<Decision.May>(alices.model.engine.pending?.decision)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(may.id, Answer.YesNo(false))))
        sim.settle(only = listOf(sim.alice))
        assertEquals(21, life(sim, sim.alice), "her no on a new line: the life not gained")
    }

    // STK-236 (Autoplay): the same account on a second device: an entry remembered there reaches this one with the server's update, so
    // a settings change made here later doesn't wipe it
    @Test
    fun aSecondDeviceOfTheSamePlayerLearnsTheirAutoplay() {
        val sim = DeviceSim(EngineGames(7, List(40) { watcher } to List(40) { pup }))
        val alice = sim.alice
        sim.start(alice)
        val phone = sim.device(alice)
        val browser = sim.load(alice)
        val entry = Remembered.May(AbilityKey(watcher, "Whenever an opponent casts a spell, you may gain 1 life."), "Gain 1 life?", true)
        phone.change(SettingsChange.Remember(entry))
        sim.flushOther(alice, phone)
        sim.deliver(alice)
        assertEquals(listOf<Remembered>(entry), browser.settings.autoplay.remembered, "the browser learnt it")
        browser.change(SettingsChange.Mode(ResponseMode.Normal))
        sim.flush(alice)
        assertEquals(listOf<Remembered>(entry), sim.settings.getValue(alice).autoplay.remembered, "kept on the server")
        assertEquals(ResponseMode.Normal, sim.settings.getValue(alice).mode)
    }

    // Autoplay (owner 2026-12-06): Bob's device assumes Alice's remembered yes while her clear of it is reaching the server first: the
    // server refuses it as her autoplay changed, Bob's device drops it quietly (no note) and waits for her answer
    @Test
    fun anAssumptionOnAnOldCopyIsDroppedQuietly() {
        val sim = secondPup(ResponseMode.AutoSkip, cast = false)
        val alice = sim.alice; val bob = sim.bob
        val alices = sim.device(alice); val bobs = sim.device(bob)
        bobs.notes()
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, bobs.model.engine.player(bob).hand.first())))
        sim.flush(bob); sim.deliver(bob)
        sim.automatically { bobs.advance(sim.now) }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(bob)))
        sim.automatically { bobs.advance(sim.now) }
        // Her clear reaches the server before Bob's assumption does
        alices.change(SettingsChange.Forget(alices.settings.autoplay.remembered.single()))
        sim.flush(alice)
        sim.flush(bob)
        sim.settle(only = listOf(bob))
        assertTrue(bobs.repro(sim.server.history.codec).log.any { "their autoplay changed" in it }, "the refusal logged")
        assertTrue(bobs.notes().none { it is GameDevice.Note.Refused }, "no refusal shown to Bob")
        assertEquals(21, life(sim, alice), "nothing gained for her: her clear stands")
        assertIs<GameDevice.Status.Waiting>(bobs.status, "Bob waits for her own answer")
    }

    // STK-236 (merge gate 2026-12-06): an update the server made before it took this device's own Remember still holds the list before
    // it: the device keeps its change instead of undoing it until the server's answer comes; a later change from the server is taken
    @Test
    fun anUpdateOlderThanTheDevicesOwnChangeDoesntUndoIt() {
        val sim = DeviceSim(EngineGames(7, List(40) { watcher } to List(40) { pup }))
        val alice = sim.alice; val bob = sim.bob
        sim.start(alice)
        val phone = sim.device(alice)
        val entry = Remembered.May(AbilityKey(watcher, "Whenever an opponent casts a spell, you may gain 1 life."), "Gain 1 life?", true)
        phone.change(SettingsChange.Remember(entry))
        // Bob's settings change reaches the server first: its update to Alice holds her list before the Remember
        sim.device(bob).change(SettingsChange.ToggleAutotap)
        sim.flush(bob)
        sim.deliver(alice)
        assertEquals(listOf<Remembered>(entry), phone.settings.autoplay.remembered, "kept while on its way")
        sim.flush(alice)
        sim.deliver(alice)
        assertEquals(listOf<Remembered>(entry), phone.settings.autoplay.remembered, "answered by the server")
        // Another change from the server after that (her other device's clear) is taken
        sim.settings[alice] = sim.settings.getValue(alice).copy(autoplay = Autoplay())
        sim.device(bob).change(SettingsChange.ToggleAutotap)
        sim.flush(bob)
        sim.deliver(alice)
        assertEquals(emptyList(), phone.settings.autoplay.remembered, "her other device's clear taken")
    }
}
