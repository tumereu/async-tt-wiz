package org.asyncttwiz.protocol.game

import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The review of a macro (owner, 2026-12-24): however it is left the macro is kept, with what she hasn't said yet (STK-249, STK-250), and it says at once whether
 * the next round can be made here, after each meaning changed and as the board changes (STK-269).
 */
internal class MacroReviewTest : MacroTable() {
    /** Alice's Nest and Altar on the table, a round recorded: two Dogs made, one of them sacrificed, what she means by it not said. */
    private fun recordedUnsaid(): DeviceSim {
        val cards = listOf(nest, altar)
        val sim = game(cards + List(10) { golem }, cards, hand = 6)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, nest) { null }
        use(sim, altar, follow = answers(sim, "Dog"))
        assertNotNull(asked(sim), "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        return sim
    }

    private fun review(sim: DeviceSim): MacroDraft = assertNotNull(sim.device(sim.alice).macroShown()?.recording, "${sim.device(sim.alice).recentRecord(5)}")

    // STK-249, STK-250, STK-268, STK-269 (owner, 2026-12-24): she stopped recording without saying which Dog she means and closes the review: the macro is in the list with that question open. Its
    // Repeat opens the review at it; answered, the macro repeats, and nothing is open any more
    @Test
    fun aReviewClosedKeepsWhatIsStillToBeSaid() {
        val sim = recordedUnsaid()
        val alices = sim.device(sim.alice)
        val ask = assertNotNull(review(sim).ask)
        assertNull(review(sim).refused, "no reason while a question is open")
        assertTrue(!alices.macro(MacroCommand.Repeat(2)), "not before it is said")
        assertTrue(alices.macro(MacroCommand.CloseReview))
        assertNull(alices.macroShown())
        sim.settle()
        // Whatever waited for her answer goes on
        resolve(sim)
        assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        val kept = alices.settings.macros.single()
        assertEquals(listOf(ask.step to ask.slots), kept.open.map { it.step to it.slots })
        // Her settings hold it: the game opened again has it with its question
        val opened = sim.load(sim.alice)
        assertEquals(kept, opened.settings.macros.single())
        val head = sim.server.head
        assertTrue(opened.macro(MacroCommand.RepeatSaved(kept.id, 2)))
        sim.settle()
        assertEquals(head, sim.server.head, "nothing made yet")
        assertEquals(Triple(true, kept.id, ask), review(sim).let { Triple(it.reviewing, it.saved, it.ask) })
        assertEquals(2, review(sim).rounds, "as asked for in the list")
        val newest = review(sim).steps[ask.step].picks.single { it.slots == ask.slots }.readings.first { Macros.label(it) == "The newest" }
        assertTrue(opened.macro(MacroCommand.SetQualifier(ask.step, ask.slots, newest)))
        assertNull(review(sim).ask)
        assertNull(review(sim).refused)
        assertEquals(2, review(sim).rounds)
        assertEquals(emptyList(), opened.settings.macros.single().open)
        assertEquals(kept.id, opened.settings.macros.single().id)
        assertTrue(opened.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        // One Dog left of each round
        assertEquals(3, tokens(sim))
        sound(sim)
    }

    // STK-249, STK-250 (owner, 2026-12-24): her app is closed with the review open: opened again, the macro is in the list with what is still to be said
    @Test
    fun aReviewOpenAsTheAppClosesIsKeptToo() {
        val sim = recordedUnsaid()
        sim.settle()
        val ask = assertNotNull(review(sim).ask)
        val opened = sim.load(sim.alice)
        // Nothing of the review is left; in Control until she acts (STK-277)
        assertEquals(MacroShown(elsewhere = true), opened.macroShown())
        assertEquals(listOf(ask.step to ask.slots), opened.settings.macros.single().open.map { it.step to it.slots })
    }

    // STK-249, STK-250 (owner, 2026-12-24): a new recording, another macro opened and one repeated from the list each close an open review, whose macro stays in the list, the newest last
    @Test
    fun anOpenReviewIsClosedByWhatComesNext() {
        val sim = game(listOf(chime, altar) + List(10) { pup }, listOf(chime, altar), hand = 6)
        for (name in listOf(chime, altar)) cast(sim, name)
        val alices = sim.device(sim.alice)
        fun record() { assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}"); activate(sim, chime) { null }; assertTrue(alices.macro(MacroCommand.StopRecording)) }
        record()
        assertEquals(listOf(review(sim).saved), alices.settings.macros.map { it.id }, "in the list as its review opens")
        record()
        val first = alices.settings.macros.first().id
        assertTrue(alices.macro(MacroCommand.Review(first)))
        assertEquals(first, review(sim).saved)
        val (_, second) = alices.settings.macros.map { it.id }
        record()
        assertTrue(alices.macro(MacroCommand.RepeatSaved(second, 1)), "${alices.recentRecord(4)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))
        assertNull(alices.macroShown()?.recording)
        assertEquals(listOf(first, second), alices.settings.macros.map { it.id }.take(2))
        assertEquals(3, alices.settings.macros.size)
        assertEquals(3, sim.settings.getValue(sim.alice).macros.size, "the server has them")
    }

    // STK-269, STK-249 (owner, 2026-12-24): recorded with her only Well, the next round can't be paid: the review says so at once, and no more once another Well is on the table. A meaning no round
    // can go by is told as it is chosen, and gone with a better one. Nothing of it is made or in the game log
    @Test
    fun theReviewSaysAtOnceWhetherTheNextRoundFits() {
        val cards = listOf(chanter, well)
        val sim = game(cards + List(8) { well }, cards, hand = 6)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, chanter, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("step 1, not enough mana for $chanter's ability", refused(sim))
        assertTrue(!alices.macro(MacroCommand.Repeat(10)))
        cast(sim, well)
        assertNull(refused(sim), "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))

        val dogs = recordedUnsaid()
        val hers = dogs.device(dogs.alice)
        val ask = assertNotNull(review(dogs).ask)
        fun reading(label: String) = review(dogs).steps[ask.step].picks.single { it.slots == ask.slots }.readings.first { Macros.label(it, review(dogs).steps) == label }
        val head = dogs.server.head
        assertTrue(hers.macro(MacroCommand.SetQualifier(ask.step, ask.slots, reading("Exactly this one"))))
        assertEquals("step 3, the Dog Token is gone", refused(dogs))
        assertTrue(hers.macro(MacroCommand.SetQualifier(ask.step, ask.slots, reading("The newest"))))
        assertNull(refused(dogs), "${hers.recentRecord(5)}")
        assertTrue(dogs.server.line().dropWhile { it.id != head }.none { it.macro != null }, "looked at only")
    }

    // STK-278, STK-251, STK-249 (owner, 2026-12-24: "count only real steps"): in Control she passes over the Revenant's trigger and the Altar's ability: the round has the five things she did and
    // chose, its passes one line between them, and every number told is one of those
    @Test
    fun onlyWhatSheDidIsCounted() {
        val sim = recorded(wells = 3)
        val alices = sim.device(sim.alice)
        val steps = draft(sim)
        assertTrue(steps.count { it.input is Input.PassPriority } >= 3, "${steps.map { it.text }}")
        assertEquals(5, Macros.count(steps), "${steps.map { it.text }}")
        val lines = Macros.lines(steps)
        assertEquals((1..Macros.count(steps)).toList(), lines.filterIsInstance<MacroLine.Step>().map { it.number })
        assertEquals(listOf("$revenant's ability and $altar's ability resolve", "$mender's ability resolves"), lines.filterIsInstance<MacroLine.Passes>().map { it.text })
        assertTrue(alices.macro(MacroCommand.Repeat(10)))
        sim.settle()
        // Her second action, after the Altar's activation and what it sacrificed
        assertEquals("Stopped after 2 of 10: step 3, not enough mana for $mender's ability", ended(sim))
        assertEquals(setOf(Macros.count(steps)), sim.server.line().mapNotNull { it.macro?.steps }.toSet())
        assertIs<MacroEnd.Stopped>(sim.server.line().last { it.macro != null }.macro?.end)
    }
}
