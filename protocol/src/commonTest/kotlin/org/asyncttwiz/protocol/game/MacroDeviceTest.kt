package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Macros (owner, 2026-12-06): a round of Alice's own actions recorded and repeated as a shortcut (CR 732.2a), Bob's passes assumed
 * as premoves; each round worked out before it is made, stopping before the first that differs; Undo takes a repeat back whole;
 * Bob's Stop here in playback shortens it; Bob's autoplay answers his trigger inside it.
 */
class MacroDeviceTest {
    private val revenant = Cards.invent("Opal Revenant", "{0}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "2/2")
    private val altar = Cards.invent("Opal Altar", "{0}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    private val mender = Cards.invent("Opal Mender", "{0}", "Artifact", "{1}: Remove a -1/-1 counter from target creature.")
    private val freeMender = Cards.invent("Opal Salvemender", "{0}", "Artifact", "{0}: Remove a -1/-1 counter from target creature.")
    private val well = Cards.invent("Opal Well", "{0}", "Artifact", "{T}: Add {C}.")
    private val pup = Cards.invent("Opal Cub", "{0}", "Creature — Dog", "", "1/1")
    private val witness = Cards.invent("Opal Witness", "{0}", "Enchantment", "Whenever a creature enters, you may gain 1 life.")
    private val station = Cards.invent("Opal Station", "{0}", "Artifact",
        "{T}, Sacrifice an artifact: You gain 1 life.\nWhenever an artifact you control enters, you may untap this artifact.")
    private val recycler = Cards.invent("Opal Recycler", "{0}", "Artifact",
        "Whenever an artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Thopter artifact creature token with flying.")
    private val crane = Cards.invent("Opal Crane", "{0}", "Artifact", "{1}: Return target artifact card from your graveyard to the battlefield.")
    private val trinket = Cards.invent("Opal Trinket", "{0}", "Artifact", "")
    private val ruins = Cards.invent("Opal Ruins", null, "Land", "{T}: Add {R}.")
    private val pit = Cards.invent("Opal Pit", "{0}", "Artifact", "Sacrifice a land: You gain 1 life.")
    private val excavator = Cards.invent("Opal Excavator", "{0}", "Artifact", "{1}: Return target land card from your graveyard to the battlefield.")

    private fun names(sim: DeviceSim, p: PlayerId): List<String> = sim.device(p).model.let { m ->
        m.engine.player(p).hand.map { Macros.nameOf(m, it) } }

    private fun onField(m: GameModel, name: String): ObjectId = m.engine.battlefield.first { Macros.nameOf(m, it) == name }

    private fun mainOf(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.let {
        it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.pending == null }

    /** A game where Alice holds every card of [needed] (the first seed that deals them), both kept, in Alice's turn 1. */
    private fun game(alice: List<String>, needed: List<String>, bob: List<String> = List(30) { pup }, hand: Int = alice.size - 3): DeviceSim {
        for (seed in 1L..200L) {
            val sim = DeviceSim(EngineGames(seed, alice to bob))
            sim.start(sim.alice, handSizes = mapOf(sim.alice to hand))
            val held = names(sim, sim.alice).toMutableList()
            if (!needed.all { held.remove(it) }) continue
            for (p in listOf(sim.alice, sim.bob)) { assertIs<GameDevice.Acted.Sent>(sim.device(p).act(sim.keep(p))); sim.settle() }
            assertTrue(mainOf(sim, sim.alice), "Alice's main")
            return sim
        }
        error("No seed deals $needed")
    }

    private fun cast(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        val card = d.model.engine.player(sim.alice).hand.first { Macros.nameOf(d.model, it) == name }
        assertIs<GameDevice.Acted.Sent>(d.act(Input.Cast(sim.alice, card)), "cast $name: ${d.recentRecord(4)}")
        sim.settle()
        resolve(sim)
    }

    /** Alice presses Resolve over her spells, abilities and triggers where her device doesn't pass by itself, answering her own
     * "you may" yes; Bob answers his question. */
    private fun resolve(sim: DeviceSim) {
        val d = sim.device(sim.alice)
        repeat(20) {
            bobAnswers(sim)
            // Her own "you may untap" answered yes
            (d.model.engine.pending?.decision as? Decision.May)?.takeIf { it.player == sim.alice }?.let { may ->
                assertIs<GameDevice.Acted.Sent>(d.act(Input.Answer(may.id, Answer.YesNo(true))), "may: ${d.status} ${d.recentRecord(5)}"); sim.settle(); return@repeat }
            val st = d.model.engine
            if (st.stack.isEmpty() || st.pending != null || st.priority.holder != sim.alice || d.status != GameDevice.Status.YourMove) return
            assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(sim.alice)), "pass: ${d.recentRecord(5)}")
            sim.settle()
        }
    }

    /** Alice's answers in her flows: the Revenant to sacrifice or target, the suggested payment. */
    private fun answers(sim: DeviceSim, target: String = "Opal Revenant"): (GameModel) -> Input? = { m ->
        val d = m.engine.pending?.decision
        fun named(id: ObjectId) = Macros.nameOf(m, id).startsWith(target)
        if (d == null || d.player != sim.alice || d is Decision.Random) null else when (d) {
            is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.first(::named))))
            is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { named(it.id) })))
            is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
            else -> null
        }
    }

    private fun activate(sim: DeviceSim, source: String, follow: (GameModel) -> Input?) {
        val d = sim.device(sim.alice)
        val s = d.model.engine
        val id = onField(d.model, source)
        val input = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == id }
        assertIs<GameDevice.Acted.Sent>(d.act(input, follow = follow), "activate $source")
        sim.settle()
        resolve(sim)
    }

    private fun life(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.player(p).life

    /** [p]'s device shown up to the head, confirming the other player's assumptions about them on the way. */
    private fun catchUp(sim: DeviceSim, p: PlayerId) {
        val d = sim.device(p)
        repeat(50) {
            if (!d.session.behind) return
            if (d.status == GameDevice.Status.CatchUp) d.play()
            (d.status as? GameDevice.Status.Stopped)?.let { d.act(it.assumed) } ?: d.playToStop()
            sim.settle()
        }
    }

    /** Bob answers his Witness's "you may gain 1 life" yes with Remember on, when it is asked. */
    private fun bobAnswers(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        val asked = (bobs.model.engine.pending?.decision as? Decision.May)?.takeIf { it.player == sim.bob } ?: return
        val entry = assertNotNull(Autoplays.entry(bobs.model, asked, Answer.YesNo(true)))
        bobs.settings(bobs.settings.copy(autoplay = bobs.settings.autoplay.with(entry)))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(asked.id, Answer.YesNo(true))))
        sim.settle()
        catchUp(sim, sim.alice)
        sim.settle()
    }

    /** The persist loop's game: Alice casts the Revenant, the Altar, the Mender and [wells] Wells, then records one round:
     * the Altar sacrificing the Revenant (it persists back with a -1/-1 counter), the Mender removing the counter. */
    private fun recorded(wells: Int, bob: List<String> = List(30) { pup }, beforeRecording: (DeviceSim) -> Unit = {}): DeviceSim {
        // A Cub beside the Revenant makes the Altar's sacrifice a choice
        val cards = listOf(revenant, altar, mender, pup) + List(wells) { well }
        val sim = game(cards + List(8) { pup }, cards, bob)
        for (name in cards) cast(sim, name)
        beforeRecording(sim)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(6)}")
        activate(sim, altar, answers(sim))
        bobAnswers(sim)
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Altar: stack ${sim.server.state().engine.stack}, " +
            "priority ${sim.server.state().engine.priority}, ${alices.status}, ${alices.recentRecord(8)}")
        activate(sim, mender, answers(sim))
        bobAnswers(sim)
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Mender")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(6)}")
        return sim
    }

    // STK-246, STK-247, STK-249, CR 732.2a, CR 400.7 (Macros, owner 2026-12-06, spec points 2-4): the recorded round's steps, each object guessed "This
    // exact one" (all there before the round: the Revenant's card followed through its persist return), the payment "Any that fits"
    @Test
    fun recordingGuessesQualifiers() {
        val sim = recorded(wells = 2)
        val draft = assertNotNull(sim.device(sim.alice).macroShown()?.recording)
        assertTrue(draft.reviewing)
        val kinds = draft.steps.map { it.kind }
        assertEquals("Activate", kinds.first())
        assertTrue("ChooseObjects" in kinds && "Targets" in kinds, "$kinds")
        val objects = draft.steps.flatMap { it.slots }
        assertTrue(objects.isNotEmpty() && objects.all { it.qualifier is Qualifier.ThisExact }, "${objects.map { "${it.name} ${it.qualifier}" }}")
        // CR 400.7: the Revenant sacrificed and the one targeted after its return are two objects of one card
        val revenants = objects.filter { it.name == revenant }.map { it.recorded as ObjectId.Card }
        assertEquals(2, revenants.size)
        assertEquals(revenants[0].card, revenants[1].card)
        assertTrue(revenants[0] != revenants[1])
        // Spec point 4: the sacrifice had the Cub beside it, so other qualifiers would choose otherwise: marked
        assertTrue(draft.steps.first { it.kind == "ChooseObjects" }.slots.single().differs)
        draft.steps.firstOrNull { it.kind == "ManaPayment" }?.let { assertEquals(Qualifier.AnyFits, it.answer) }
    }

    // STK-251, STK-248, STK-252, HIS-280, CR 732.2a, CR 400.7 (spec points 6, 10): repeated to the end: each round sacrifices the same Revenant card and removes
    // its counter; every event carries the repeat's mark, the last one "Repeated 3 times"
    @Test
    fun repeatedToTheEnd() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
        sim.settle()
        assertEquals(before + 3, life(sim, sim.alice))
        val marked = sim.server.line().filter { it.macro != null }
        assertTrue(marked.isNotEmpty())
        assertEquals(setOf(1, 2, 3), marked.map { it.macro!!.round }.toSet())
        assertEquals(MacroEnd.Done, marked.last().macro!!.end)
        assertEquals("Repeated 3 times", Macros.ended(marked.last().macro!!))
        assertEquals(1, sim.device(sim.alice).settings.macros.size, "saved for the game")
        assertNull(alices.macroShown()?.recording)
        assertEquals("Repeated 3 times", alices.macroShown()?.run?.waiting)
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // STK-251, STK-252, HIS-280, spec point 6: stopped by a changed state: the Wells run out, so the round after the last payable one isn't made; the
    // round before it says why on its last event ("Stopped after 2 of 10: step …, its cost can no longer be paid" or the engine's
    // refusal of the activation)
    @Test
    fun stoppedWhenTheCostCanNoLongerBePaid() {
        // One Well pays the recorded round; two more pay two rounds
        val sim = recorded(wells = 3)
        val alices = sim.device(sim.alice)
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(10)))
        sim.settle()
        assertEquals(before + 2, life(sim, sim.alice))
        val last = sim.server.line().last { it.macro != null }.macro!!
        val ended = assertNotNull(Macros.ended(last))
        assertTrue(ended.startsWith("Stopped after 2 of 10: step "), ended)
        assertEquals(ended, alices.macroShown()?.run?.waiting)
    }

    // HIS-281, STK-250, spec point 8: Undo takes back the whole repeat as one step, to just before its first round
    @Test
    fun undoTakesBackTheWholeRepeat() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val start = sim.server.head
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
        sim.settle()
        assertEquals(before + 3, life(sim, sim.alice))
        assertEquals(start, alices.undoTarget())
        assertIs<GameDevice.Undo.Free>(alices.undo())
        sim.settle()
        assertEquals(start, sim.server.head)
        assertEquals(before, life(sim, sim.alice))
        // STK-250: repeated again from the saved macros on the line the undo left due (its first event starts it, reshuffling)
        assertTrue(alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 2)), "${alices.recentRecord(4)}")
        sim.settle()
        assertEquals(before + 2, life(sim, sim.alice))
        assertEquals(MacroEnd.Done, sim.server.line().last { it.macro != null }.macro!!.end)
    }

    // HIS-279, STK-252, CR 732.2a, spec points 1, 9: Bob's playback shows the repeat as one band and doesn't stop at his assumed passes;
    // his Stop here stops before his next point inside it, and acting there (an answer other than the assumed pass) branches:
    // the rounds after it are taken back, and Alice's device ends the repeat
    @Test
    fun stopHereShortensTheRepeat() {
        val sim = recorded(wells = 6)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl))
        sim.settle()
        // Bob away while Alice repeats
        assertTrue(alices.macro(MacroCommand.Repeat(5)))
        sim.settle(only = listOf(sim.alice))
        val total = life(sim, sim.alice)
        sim.flush(sim.bob)
        sim.deliver(sim.bob)
        val band = assertNotNull(bobs.macroShown()?.playback, "Bob's band: ${bobs.status}")
        assertEquals(5, band.rounds)
        // In Control his playback would stop at every assumed pass; inside the repeat it doesn't
        assertIs<GameDevice.Status.Playing>(bobs.status)
        // Skip 1, then Stop here
        assertTrue(bobs.macro(MacroCommand.Skip(1)))
        assertEquals(2, bobs.macroShown()?.playback?.round)
        assertTrue(bobs.macro(MacroCommand.StopHere))
        bobs.playToStop()
        val stop = assertIs<GameDevice.Status.Stopped>(bobs.status)
        assertEquals(2, stop.event.macro?.round)
        // Bob acts there: he casts a Cub instead of passing (a branch)
        val cub = bobs.model.engine.player(sim.bob).hand.firstOrNull { Macros.nameOf(bobs.model, it) == pup }
        val acted = if (cub != null && Engine.options(bobs.model.engine, sim.bob, EnginePreferences.of(bobs.model.engine)).any { it == Input.Cast(sim.bob, cub) })
            bobs.act(Input.Cast(sim.bob, cub)) else null
        if (acted == null) {
            // No instant-speed action: his concession is a branch too (CR 104.3a)
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Concede(sim.bob)))
        } else assertIs<GameDevice.Acted.Sent>(acted)
        sim.settle()
        assertTrue(life(sim, sim.alice) < total, "rounds after Bob's point taken back: ${life(sim, sim.alice)} vs $total")
        assertTrue(sim.branches > 0)
        assertNull(alices.macroShown()?.run?.takeIf { it.waiting == null }, "Alice's repeat over")
    }

    // STK-251, STK-237, spec point 7: Bob's Witness asks "you may gain 1 life" each time the Revenant returns; his remembered yes
    // (autoplay) answers it inside the loop, so the repeat runs to the end while he is away
    @Test
    fun theOtherPlayersAutoplayAnswersInsideTheLoop() {
        val sim = recorded(wells = 4, bob = List(30) { witness }) { s ->
            // Alice ends her turn; Bob casts his Witness in his turn, remembering yes to its question; back to Alice's turn 3
            s.device(s.alice).endTurn(s.now); s.settle()
            assertTrue(mainOf(s, s.bob), "Bob's main: ${s.server.state().engine.turn}")
            val bobs = s.device(s.bob)
            val w = bobs.model.engine.player(s.bob).hand.first()
            assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(s.bob, w))); s.settle()
            bobs.endTurn(s.now); s.settle()
            catchUp(s, s.alice)
            assertTrue(mainOf(s, s.alice), "Alice's main again: ${s.server.state().engine.turn}")
        }
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        // During the recording Bob was asked as the Revenant returned, and remembered his yes
        assertTrue(bobs.settings.autoplay.remembered.isNotEmpty(), "Bob remembered his yes")
        val bobLife = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
        sim.settle(only = listOf(sim.alice))
        assertEquals(bobLife + 3, life(sim, sim.bob), "his remembered yes given each round")
        assertEquals(MacroEnd.Done, sim.server.line().last { it.macro != null }.macro!!.end)
    }

    /** The artifact loop's game: Alice casts the Station, the Recycler, the Crane, the Trinket and [wells] Wells, then records one
     * round: the Station sacrificing the Trinket (the Recycler makes a Thopter, whose entering untaps the Station), the Station
     * sacrificing that Thopter (another one made), the Crane returning the Trinket from her graveyard. */
    private fun artifacts(wells: Int): DeviceSim {
        val cards = listOf(station, recycler, crane, trinket) + List(wells) { well }
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(6)}")
        activate(sim, station, answers(sim, trinket))
        activate(sim, station, answers(sim, "Thopter"))
        activate(sim, crane, answers(sim, trinket))
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(6)}")
        return sim
    }

    private fun thopters(sim: DeviceSim) = sim.server.state().let { m -> m.engine.battlefield.count { Macros.nameOf(m, it).startsWith("Thopter") } }

    /** The steps of the recording under review. */
    private fun draft(sim: DeviceSim) = assertNotNull(sim.device(sim.alice).macroShown()?.recording).steps

    /** The step sacrificing the Thopter and its slot. */
    private fun thopterChoice(sim: DeviceSim): Int = draft(sim).indexOfFirst { s -> s.kind == "ChooseObjects" && s.slots.single().token }

    // STK-247, STK-248, STK-249, CR 732.2a, CR 400.7 (spec point 3): several cards and tokens in a round: the Thopter the first Station activation made
    // is guessed "Made this round", the Trinket returned from the graveyard "This exact one"; repeated, each round makes a Thopter
    // more and gains 2 life
    @Test
    fun artifactLoopMadeThisRound() {
        val sim = artifacts(wells = 4)
        val steps = draft(sim)
        // STK-249: a "you may" step reads its question without its full stop, then the answer
        assertTrue(steps.any { it.kind == "May" && it.text.endsWith("untap this artifact: Yes") } && steps.none { ".:" in it.text }, "${steps.map { it.text }}")
        val sacrifice = steps[thopterChoice(sim)].slots.single()
        assertIs<Qualifier.MadeThisRound>(sacrifice.qualifier)
        assertTrue(Qualifier.Newest in sacrifice.choices && Qualifier.Named(sacrifice.name) in sacrifice.choices)
        // Spec point 4: "Oldest" would choose another artifact: marked
        assertTrue(sacrifice.differs)
        val returned = steps.last { it.kind == "Targets" }.slots.single()
        assertEquals(trinket, returned.name)
        assertIs<Qualifier.ThisExact>(returned.qualifier)
        val life = life(sim, sim.alice)
        val tokens = thopters(sim)
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(2)))
        sim.settle()
        assertEquals(life + 4, life(sim, sim.alice))
        assertEquals(tokens + 2, thopters(sim))
        assertEquals(MacroEnd.Done, sim.server.line().last { it.macro != null }.macro!!.end)
    }

    // STK-248, spec point 3: "Newest to enter" and "Named Thopter" choose a Thopter as well
    @Test
    fun artifactLoopNewestAndNamed() {
        for (pick in listOf<(String) -> Qualifier>({ Qualifier.Newest }, { Qualifier.Named(it) })) {
            val sim = artifacts(wells = 3)
            val i = thopterChoice(sim)
            val q = pick(draft(sim)[i].slots.single().name)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.SetQualifier(i, 0, q)))
            assertEquals(q, draft(sim)[i].slots.single().qualifier)
            val life = life(sim, sim.alice)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(2)))
            sim.settle()
            assertEquals(life + 4, life(sim, sim.alice), "with $q")
        }
    }

    // STK-248, STK-252, CR 704.5d, CR 400.7 (spec point 3): "This exact one" on the Thopter the recorded round sacrificed: a token that left the
    // battlefield ceased to exist, so the first round stops at that step and nothing of it is made
    @Test
    fun aTokenThatLeftIsGone() {
        val sim = artifacts(wells = 3)
        val i = thopterChoice(sim)
        val slot = draft(sim)[i].slots.single()
        assertTrue(sim.device(sim.alice).macro(MacroCommand.SetQualifier(i, 0, Qualifier.ThisExact(slot.recorded))))
        val life = life(sim, sim.alice)
        val head = sim.server.head
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(5)))
        sim.settle()
        // HIS-280: nothing of the round made; its stop told on an event of its own
        assertEquals(head, sim.server.line().last().parentId, "nothing of the round made")
        assertNull(sim.server.line().last().engine)
        assertEquals(life, life(sim, sim.alice))
        val ended = assertNotNull(sim.device(sim.alice).macroShown()?.run?.waiting)
        // A token named "… Token" isn't called a token twice
        assertEquals("Stopped after 0 of 5: step ${i + 1}, the ${slot.name}${if (slot.name.endsWith(" Token")) "" else " token"} is gone", ended)
    }

    // STK-248, CR 400.7 (spec point 3): a land sacrificed and returned from the graveyard: "This exact one" follows the Ruins card
    @Test
    fun landLoopThisExactOne() {
        val cards = listOf(pit, excavator, ruins) + List(4) { well }
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards - ruins) cast(sim, name)
        val alices = sim.device(sim.alice)
        val r = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == ruins }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PlayLand(sim.alice, r)))
        sim.settle()
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, pit, answers(sim, ruins))
        activate(sim, excavator, answers(sim, ruins))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val target = draft(sim).last { it.kind == "Targets" }.slots.single()
        assertEquals(ruins, target.name)
        assertIs<Qualifier.ThisExact>(target.qualifier)
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)))
        sim.settle()
        assertEquals(life + 3, life(sim, sim.alice))
        assertTrue(sim.server.state().let { m -> m.engine.battlefield.any { Macros.nameOf(m, it) == ruins } }, "the Ruins back on the battlefield")
    }

    // STK-248, STK-251, STK-252 (spec point 3): "Ask me" on the Altar's sacrifice: each round stops at that step and waits for
    // Alice's own answer, then goes on
    @Test
    fun askMeWaitsForTheAnswerEachRound() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val choice = draft(sim).indexOfFirst { it.kind == "ChooseObjects" }
        assertTrue(alices.macro(MacroCommand.SetQualifier(choice, 0, Qualifier.AskMe)))
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(2)))
        repeat(2) { round ->
            sim.settle()
            val run = assertNotNull(alices.macroShown()?.run, "round ${round + 1}")
            assertTrue(run.waiting?.startsWith("it asks you at step ${choice + 1}") == true, "${run.waiting}")
            val d = assertIs<Decision.ChooseObjects>(alices.model.engine.pending?.decision)
            val revenantNow = d.options.first { Macros.nameOf(alices.model, it) == revenant }
            assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(d.id, Answer.Objects(listOf(revenantNow)))))
        }
        sim.settle()
        assertEquals(before + 2, life(sim, sim.alice))
        assertEquals("Repeated 2 times", alices.macroShown()?.run?.waiting)
        // Each round's steps line up with the recorded ones: her answer and the pass her device folded in after it count as the
        // steps they answer, so each round makes the recorded passes, no more
        val passes = alices.settings.macros.single().steps.count { it.kind == "Pass" }
        val repeated = sim.server.line().dropWhile { it.macro == null }
        assertEquals(2 * passes, repeated.flatMap { it.engine?.steps.orEmpty() }.count { it.assumedBy == null && it.input == Input.PassPriority(sim.alice) })
        assertTrue(mainOf(sim, sim.alice), "the rounds end where the recorded one did")
    }

    // HIS-280, STK-252 (spec point 6): a round that waited for Alice's "Ask me" answer and then can't go on (no Well left to pay the
    // Mender) tells why in the game log too: on an event of its own, "Stopped after 2 of 3: step …"
    @Test
    fun aStopAfterAWaitIsToldInTheLog() {
        val sim = recorded(wells = 3)
        val alices = sim.device(sim.alice)
        val choice = draft(sim).indexOfFirst { it.kind == "ChooseObjects" }
        assertTrue(alices.macro(MacroCommand.SetQualifier(choice, 0, Qualifier.AskMe)))
        assertTrue(alices.macro(MacroCommand.Repeat(3)))
        repeat(3) {
            sim.settle()
            val d = alices.model.engine.pending?.decision as? Decision.ChooseObjects ?: return@repeat
            assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(d.id, Answer.Objects(listOf(d.options.first { Macros.nameOf(alices.model, it) == revenant })))))
        }
        sim.settle()
        val last = sim.server.line().last { it.macro != null }
        val ended = assertNotNull(Macros.ended(assertNotNull(last.macro)))
        assertTrue(ended.startsWith("Stopped after 2 of 3: step "), ended)
        assertEquals(ended, alices.macroShown()?.run?.waiting)
        assertNull(last.engine, "told on an event of its own")
    }

    // STK-251, STK-252 (spec point 6): a question no longer asked: with the Cub gone the Altar's sacrifice has one choice (the
    // engine makes it), so the recorded step answering it finds no question: the repeat stops before its first round
    @Test
    fun aQuestionNoLongerAskedStops() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val choice = draft(sim).indexOfFirst { it.kind == "ChooseObjects" }
        activate(sim, altar, answers(sim, pup))
        val head = sim.server.head
        assertTrue(alices.macro(MacroCommand.Repeat(3)))
        sim.settle()
        // HIS-280: nothing of the round made; its stop told on an event of its own
        assertEquals(head, sim.server.line().last().parentId, "nothing of the round made")
        assertNull(sim.server.line().last().engine)
        val ended = assertNotNull(alices.macroShown()?.run?.waiting)
        assertTrue(ended.startsWith("Stopped after 0 of 3: step ${choice + 1}, no question to answer"), ended)
    }

    // STK-253, STK-251 (spec points 10, 11): a repeat of 200 rounds (the most; 201 refused) made and played back on the other
    // device, its size and time measured for the log (no timing asserted): the events it makes and what they cost
    @Test
    fun twoHundredRounds() {
        val cards = listOf(revenant, altar, freeMender)
        val sim = game(cards + List(10) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}")
        activate(sim, altar, answers(sim))
        activate(sim, freeMender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(4)}")
        assertTrue(!alices.macro(MacroCommand.Repeat(Macros.MAX_ROUNDS + 1)), "201 rounds refused")
        val life = life(sim, sim.alice)
        val events = sim.server.line().size
        val clock = kotlin.time.TimeSource.Monotonic
        val start = clock.markNow()
        assertTrue(alices.macro(MacroCommand.Repeat(Macros.MAX_ROUNDS)), "${alices.recentRecord(4)}")
        sim.settle(rounds = 400, only = listOf(sim.alice))
        val made = clock.markNow()
        assertEquals(life + Macros.MAX_ROUNDS, life(sim, sim.alice))
        val count = sim.server.line().size - events
        val bytes = sim.server.line().takeLast(count).sumOf { sim.server.history.codec.encodeEvent(it).toString().length }
        sim.flush(sim.bob)
        sim.deliver(sim.bob)
        sim.device(sim.bob).macro(MacroCommand.Skip(null))
        val shown = clock.markNow()
        assertEquals(sim.server.head, sim.device(sim.bob).session.localHead, "Bob's playback skipped to its end")
        println("Macro 200 rounds: $count events (${count / Macros.MAX_ROUNDS} a round), $bytes bytes encoded; made and taken by the " +
            "simulated server in ${made - start}, skipped through on the other device in ${shown - made}")
    }
}
