package org.asyncttwiz.protocol.game

import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-282 (owner, 2026-12-24: "add the button on Alice's bar after the other player responded inside her repeat: Repeat N more (N = rounds left), once the response is
 * dealt with and that round is finished"): the rounds left of a repeat Bob responded in.
 */
internal class MacroRestTest : MacroTable() {
    private val boon = Cards.invent("Opal Boon", "{0}", "Instant", "You gain 1 life.")

    /** The rounds Alice's bar offers to repeat now. */
    private fun offered(sim: DeviceSim): Int? = sim.device(sim.alice).macroShown()?.run?.rest

    /** Alice's repeat ×[rounds] of the persist loop made while Bob was away; he goes to his first point of round [round], or the [last] one, and answers with [spell]. */
    private fun respondedIn(round: Int, rounds: Int = 5, spell: String = boon, target: String? = null, last: Boolean = false, beforeRecording: (DeviceSim) -> Unit = {}): DeviceSim {
        val sim = repeatedWhileAway(rounds, ResponseMode.FullControl, bob = List(30) { spell }, beforeRecording = beforeRecording)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        if (round > 1) assertTrue(bobs.macro(MacroCommand.Skip(round - 1)))
        val point = points(sim, round).let { if (last) it.last() else it.first() }
        while (bobAt(sim).id != point.id) bobResolves(sim)
        assertNull(offered(sim), "nobody responded yet")
        // From here on his phone waits for her own passes
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never)); sim.settle()
        bobCasts(sim, spell, target)
        sim.settle()
        assertEquals("Bob responded in round $round of $rounds", ended(sim))
        return sim
    }

    /** Both pass over what Bob put on the Stack until it is gone; what Alice had there stays. */
    private fun dealtWith(sim: DeviceSim, spell: String = boon) = bothPass(sim) { m -> m.engine.stack.none { Macros.nameOf(m, it) == spell } }

    // STK-282, STK-252 (owner, 2026-12-24): Bob's Boon in the second of five rounds, over the Altar's ability: nothing is offered while it is on the Stack, nor before she has made what the round
    // still had (its Mender) and it has resolved; then "Repeat 3 more" makes the three that are left, told to Bob as any repeat
    @Test
    fun theRoundsLeftAreOfferedOnceItsRoundIsFinished() {
        val sim = respondedIn(round = 2)
        val alices = sim.device(sim.alice)
        val life = life(sim, sim.alice) - 1
        assertNull(offered(sim), "his Boon is on the Stack")
        assertTrue(!alices.macro(MacroCommand.RepeatRest))
        dealtWith(sim)
        assertEquals(2, sim.server.state().engine.stack.size)
        assertNull(offered(sim), "her Altar's ability and the Revenant's return still resolve")
        bothPass(sim)
        assertTrue(mainOf(sim, sim.alice))
        assertNull(offered(sim), "the Mender of that round is still to come")
        activate(sim, mender, answers(sim))
        assertEquals(3, offered(sim), "${alices.recentRecord(6)}")
        assertEquals("Bob responded in round 2 of 5", ended(sim))
        assertTrue(alices.macro(MacroCommand.RepeatRest), "${alices.recentRecord(5)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertNull(offered(sim))
        assertEquals(life + 5, life(sim, sim.alice), "five rounds in all")
        val marks = sim.server.line().mapNotNull { it.macro }.filter { it.rounds == 3 }
        assertEquals(1, marks.map { it.run }.distinct().size)
        assertEquals(1, marks.count { it.first }, "Bob is told at its first point")
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // STK-282 (owner, 2026-12-24): his Boon over the last ability of the round: all of the round was made before it, so once both have resolved the rest is offered; in the last round nothing is left
    @Test
    fun aResponseAtTheEndOfARound() {
        val sim = respondedIn(round = 2, last = true)
        assertNull(offered(sim))
        dealtWith(sim)
        bothPass(sim)
        assertEquals(3, offered(sim), "${sim.device(sim.alice).recentRecord(6)}")
        val end = respondedIn(round = 3, rounds = 3)
        dealtWith(end)
        bothPass(end)
        activate(end, mender, answers(end))
        assertNull(offered(end))
        assertTrue(!end.device(end.alice).macro(MacroCommand.RepeatRest))
        assertEquals("Bob responded in round 3 of 3", ended(end))
    }

    // STK-282 (owner, 2026-12-24): the round may be finished in another way than it was recorded: in any order, with more done in between. Undone, a step of it is to be done again
    @Test
    fun theRoundIsFinishedInHerOwnWay() {
        val sim = respondedIn(round = 2)
        val alices = sim.device(sim.alice)
        dealtWith(sim)
        bothPass(sim)
        // Another creature sacrificed first
        activate(sim, altar, answers(sim, pup))
        assertNull(offered(sim))
        activate(sim, mender, answers(sim))
        assertEquals(3, offered(sim), "${alices.recentRecord(6)}")
        catchUp(sim, sim.bob); sim.settle()
        assertIs<GameDevice.Undo.Free>(alices.undoTap())
        sim.settle()
        resolve(sim)
        assertNull(offered(sim), "the Mender's step is taken back: ${alices.recentRecord(6)}")
        activate(sim, mender, answers(sim))
        assertEquals(3, offered(sim), "${alices.recentRecord(6)}")
        sound(sim)
    }

    // STK-282 (owner, 2026-12-24): what ends the offer: closing the bar, a recording, another repeat. The macro stays in the list
    @Test
    fun whatEndsTheOffer() {
        for (way in listOf("close", "record", "repeat")) {
            val sim = respondedIn(round = 4)
            val alices = sim.device(sim.alice)
            dealtWith(sim)
            bothPass(sim)
            activate(sim, mender, answers(sim))
            assertEquals(1, offered(sim), "${alices.recentRecord(6)}")
            val saved = alices.settings.macros.single().id
            when (way) {
                "close" -> { assertTrue(alices.macro(MacroCommand.StopRun)); assertNull(alices.macroShown()) }
                "record" -> { assertTrue(alices.macro(MacroCommand.Record)); assertTrue(alices.macro(MacroCommand.StopRecording)); assertNull(alices.macroShown()?.run) }
                else -> { assertTrue(alices.macro(MacroCommand.RepeatSaved(saved, 1))); sim.settle(); assertEquals("Repeated 1 time", ended(sim)) }
            }
            assertNull(offered(sim), way)
            assertTrue(!alices.macro(MacroCommand.RepeatRest), way)
            assertEquals(listOf(saved), alices.settings.macros.map { it.id })
        }
    }

    // STK-252, STK-269, STK-282 (owner, 2026-12-24): what she is told stands before her repeat's bar: its Close closes it alone, the offer there again after it, and a repeat going on goes on
    @Test
    fun aNoticeClosesAlone() {
        var other = ""
        val sim = respondedIn(round = 2) { s ->
            // Another macro: this Cub cast, which it can't be again
            val d = s.device(s.alice)
            meaning = "Exactly this one"
            assertTrue(d.macro(MacroCommand.Record))
            cast(s, pup)
            assertTrue(d.macro(MacroCommand.StopRecording))
            other = d.settings.macros.single().id
            assertTrue(d.macro(MacroCommand.CloseReview))
        }
        val alices = sim.device(sim.alice)
        dealtWith(sim)
        bothPass(sim)
        activate(sim, mender, answers(sim))
        assertEquals(3, offered(sim), "${alices.recentRecord(6)}")
        assertTrue(!alices.macro(MacroCommand.RepeatSaved(other, 1)))
        assertIs<MacroNotice.CantRepeat>(alices.macroShown()?.notice)
        assertTrue(alices.macro(MacroCommand.StopRun))
        assertNull(alices.macroShown()?.notice)
        assertEquals(3, offered(sim), "${alices.recentRecord(6)}")
        assertTrue(alices.macro(MacroCommand.StopRun))
        assertNull(alices.macroShown())

        val going = freeLoop()
        val hers = going.device(going.alice)
        assertTrue(hers.macro(MacroCommand.Repeat(100)), "${refused(going)}")
        hers.advance(going.now)
        assertTrue(!hers.macro(MacroCommand.Record))
        assertIs<MacroNotice.CantRecord>(hers.macroShown()?.notice)
        assertTrue(hers.macro(MacroCommand.StopRun))
        assertNull(hers.macroShown()?.notice)
        assertNull(assertNotNull(hers.macroShown()?.run).ended, "the repeat goes on")
        assertTrue(hers.macro(MacroCommand.StopRun))
        assertNotNull(assertNotNull(hers.macroShown()?.run).ended, "stopped")
    }

    /** Alice's persist loop with a Mender that costs nothing, a round recorded; Bob holds Boons. */
    private fun freeLoop(): DeviceSim {
        val cards = listOf(revenant, altar, freeMender, pup)
        val sim = game(cards + List(9) { pup }, cards, bob = List(30) { boon })
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, answers(sim))
        activate(sim, freeMender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        return sim
    }

    /** Bob, in Control and caught up from here on, waits at each point of what Alice does next. */
    private fun bobWaits(sim: DeviceSim) {
        catchUp(sim, sim.bob)
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
    }

    /** What Alice did reaches Bob; he goes to his first point of the first repeat's round [round] and casts a Boon there. */
    private fun bobRespondsIn(sim: DeviceSim, round: Int) {
        sim.flush(sim.bob); sim.deliver(sim.bob)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        if (round > 1) assertTrue(bobs.macro(MacroCommand.Skip(round - 1)), "${bobs.recentRecord(5)}")
        assertEquals(round, bobAt(sim).macro!!.round)
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never)); sim.settle(only = listOf(sim.bob))
        bobCasts(sim, boon)
        sim.settle()
    }

    // STK-252, STK-282 (owner, 2026-12-24): his response comes after she closed the bar, made another repeat after it, or opened the app anew: her bar tells of the repeat he responded in, and offers
    // what is left of that one. Taken back, everything stands again, the bar as it last was
    @Test
    fun aResponseInARepeatOfBefore() {
        for (since in listOf("closed", "another", "opened")) {
            val sim = recorded(wells = 6, bob = List(30) { boon })
            bobWaits(sim)
            val only = listOf(sim.alice)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(3)), "${refused(sim)}")
            sim.settle(only = only)
            assertEquals("Repeated 3 times", ended(sim))
            val saved = sim.device(sim.alice).settings.macros.single().id
            when (since) {
                "closed" -> { assertTrue(sim.device(sim.alice).macro(MacroCommand.StopRun)); assertNull(sim.device(sim.alice).macroShown()) }
                "another" -> { assertTrue(sim.device(sim.alice).macro(MacroCommand.RepeatSaved(saved, 2)), "${sim.device(sim.alice).recentRecord(5)}"); sim.settle(only = only); assertEquals("Repeated 2 times", ended(sim)) }
                // Opened anew it is in Control until she acts (STK-277), and tells of no repeat
                else -> { sim.load(sim.alice); assertEquals(MacroShown(elsewhere = true), sim.device(sim.alice).macroShown()) }
            }
            val alices = sim.device(sim.alice)
            val whole = sim.server.line().map { it.id }
            bobRespondsIn(sim, 2)
            assertEquals("Bob responded in round 2 of 3", ended(sim), "$since: ${alices.recentRecord(8)}")
            assertNull(offered(sim))
            assertIs<GameDevice.Undo.Free>(sim.device(sim.bob).undoTap())
            sim.settle()
            assertEquals(whole, sim.server.line().map { it.id })
            assertEquals(if (since == "another") "Repeated 2 times" else "Repeated 3 times", ended(sim), "$since: ${alices.recentRecord(8)}")
            bobCasts(sim, boon)
            sim.settle()
            dealtWith(sim)
            bothPass(sim)
            activate(sim, mender, answers(sim))
            assertEquals(1, offered(sim), "$since: ${alices.recentRecord(8)}")
            assertTrue(alices.macro(MacroCommand.RepeatRest), "${alices.recentRecord(5)}")
            sim.settle()
            assertEquals("Repeated 1 time", ended(sim))
            catchUp(sim, sim.bob); sim.settle()
            sound(sim)
        }
    }

    // STK-252, HIS-297 (owner, 2026-12-24): he responds to a Cub she cast before the repeat: nothing of the repeat is there, and her bar says nothing of it until he takes that back
    @Test
    fun aResponseToWhatCameBeforeTheRepeat() {
        val sim = recorded(wells = 4, bob = List(30) { boon })
        bobWaits(sim)
        val alices = sim.device(sim.alice)
        val held = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == pup }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(sim.alice, held))); sim.settle(only = listOf(sim.alice))
        assertTrue(mainOf(sim, sim.alice), "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle(only = listOf(sim.alice))
        assertEquals("Repeated 3 times", ended(sim))
        sim.flush(sim.bob); sim.deliver(sim.bob)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        assertNull(bobAt(sim).macro, "over her Cub")
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never)); sim.settle(only = listOf(sim.bob))
        bobCasts(sim, boon)
        sim.settle()
        assertNull(alices.macroShown(), "${alices.recentRecord(8)}")
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim), "${alices.recentRecord(8)}")
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // STK-282, STK-252 (owner, 2026-12-24): she had stopped the repeat herself before he responded in it: what is left of it is of the rounds made, not of those once asked for
    @Test
    fun onlyTheRoundsMadeOfOneSheStopped() {
        val sim = freeLoop()
        bobWaits(sim)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(100)), "${refused(sim)}")
        alices.advance(sim.now)
        val made = assertNotNull(alices.macroShown()?.run).round - 1
        assertTrue(made in 4..99, "$made rounds made so far")
        assertTrue(alices.macro(MacroCommand.StopRun))
        sim.settle(only = listOf(sim.alice))
        assertEquals("Stopped after $made of 100: you stopped it", ended(sim))
        bobRespondsIn(sim, 2)
        assertEquals("Bob responded in round 2 of 100", ended(sim))
        dealtWith(sim)
        bothPass(sim)
        activate(sim, freeMender, answers(sim))
        assertEquals(made - 2, offered(sim), "${alices.recentRecord(8)}")
    }

    // STK-282 (owner, 2026-12-24): she tapped a Well by hand in the recorded round, for the Mender after it. The round he cut is finished with the Mender, autotapped
    @Test
    fun manaTappedByHandIsNothingToFinish() {
        val cards = listOf(revenant, altar, mender, pup) + List(6) { well }
        val sim = game(cards + List(8) { pup }, cards, List(30) { boon })
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        meaning = "The newest"
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, answers(sim))
        activate(sim, well) { null }
        activate(sim, mender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf(false, true, false), draft(sim).filter { it.input is Input.Activate }.map { it.mana }, "${draft(sim).map { it.text }}")
        bobWaits(sim)
        assertTrue(alices.macro(MacroCommand.Repeat(4)), "${refused(sim)}")
        sim.settle(only = listOf(sim.alice))
        assertEquals("Repeated 4 times", ended(sim))
        bobRespondsIn(sim, 2)
        dealtWith(sim)
        bothPass(sim)
        assertNull(offered(sim), "the Mender of that round is still to come")
        activate(sim, mender, answers(sim))
        assertEquals(2, offered(sim), "${alices.recentRecord(8)}")
        assertTrue(alices.macro(MacroCommand.RepeatRest), "${alices.recentRecord(5)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
    }

    // STK-282, STK-269 (owner, 2026-12-24): offered only where the next round can be made: with the Altar destroyed by his response there is none to make, and the log says why
    @Test
    fun notOfferedWhereTheNextRoundCannotBeMade() {
        val sim = respondedIn(round = 2, spell = snare, target = altar)
        val alices = sim.device(sim.alice)
        dealtWith(sim, snare)
        bothPass(sim)
        activate(sim, mender, answers(sim))
        assertNull(offered(sim))
        assertTrue(alices.recentRecord(12).any { "the rest of the repeat after" in it && altar in it }, "${alices.recentRecord(12)}")
        assertEquals("Bob responded in round 2 of 5", ended(sim))
        assertNotNull(alices.settings.macros.singleOrNull(), "it stays in the list")
    }
}
