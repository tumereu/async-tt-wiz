package org.asyncttwiz.android

import org.asyncttwiz.appui.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The main button's skip (owner 2026-11-19): what a press waiting for its skip's board does, and what a skip leaves on the table. */
class MainButtonSkipTest {
    // TRN-166: the press is made after the skip only when the main button still says what was pressed there and isn't greyed;
    // otherwise only the skip was made (a reveal's panel, the other player's move arrived meanwhile)
    @Test fun thePressIsMadeAfterItsSkipOnlyWhereTheButtonStillSaysTheSame() {
        var made = 0
        val resolve = MainPress("Resolve", true, { made++ }, null)
        assertTrue(madeAfterSkip("Resolve", resolve))
        assertFalse(madeAfterSkip("Resolve", MainPress("End turn", true, {}, null)), "the button says something else there")
        assertFalse(madeAfterSkip("Resolve", MainPress("Resolve", false, {}, null)), "greyed there")
        assertFalse(madeAfterSkip("Resolve", null), "nothing on the button there")
        assertEquals(0, made, "deciding makes nothing")
    }

    // TRN-119, TRN-164 (owner 2026-12-04, R1): at a point ahead (a rest point, where the phone's own steps land) the button shows
    // the press itself only for Resolve and the step presses; a choice or a declaration there shows Skip
    @Test fun aheadOnlyResolveAndStepPressesShowThemselves() {
        fun skip(step: AutomatumStep, flowOpen: Boolean = false) = mainSkipReason(false, null, ahead = true, unknown = false,
            revealOnWay = false, arrow = true, step = step, flowOpen = flowOpen, holds = true)
        for (step in listOf(AutomatumStep.Pass, AutomatumStep.Next, AutomatumStep.ToCombat, AutomatumStep.EndTurn, AutomatumStep.ToEndStep,
            AutomatumStep.Resolve)) assertEquals(null, skip(step), "${step.label} shows itself")
        assertEquals("Next waits ahead (a choice)", skip(AutomatumStep.Waiting, flowOpen = true))
        assertEquals("No attack waits ahead (a declaration)", skip(AutomatumStep.Attack(0)))
        assertEquals("Block (1) waits ahead (a declaration)", skip(AutomatumStep.Block(1)))
        // TRN-163: on the live board (only the table's animations to skip) a declaration shows itself as ever
        assertEquals(null, mainSkipReason(false, null, ahead = false, unknown = false, revealOnWay = false, arrow = true,
            step = AutomatumStep.Attack(0), flowOpen = false, holds = true))
    }

    // TRN-119, TRN-166 (owner 2026-12-04, R1, DE-1, DE-2): a landing that can't be foreseen, and a reveal on the way to the point
    // ahead, show Skip whatever waits there (an Assume, the quiet status); where nothing at all is held there, nothing shows
    @Test fun anUnknownLandingAndARevealOnTheWayShowSkip() {
        assertEquals("where the phone's own steps land can't be foreseen", mainSkipReason(false, null, ahead = true, unknown = true,
            revealOnWay = false, arrow = false, step = AutomatumStep.Next, flowOpen = false, holds = false))
        assertEquals("a reveal on the way", mainSkipReason(false, null, ahead = true, unknown = false, revealOnWay = true, arrow = false,
            step = AutomatumStep.Next, flowOpen = false, holds = true))
        assertEquals(null, mainSkipReason(false, null, ahead = true, unknown = false, revealOnWay = false, arrow = false,
            step = AutomatumStep.Next, flowOpen = false, holds = true), "the quiet status or an Assume shows as itself")
    }

    // TRN-165, TBL-152 (C, owner 2026-12-04; problem report U93P7L): a choice of the player's waiting only for the animations
    // leading to it shows Skip (never a greyed Next that only shakes); a panel's go-on on the button is never Skip
    @Test fun aChoiceAheadShowsSkipAndAPanelsGoOnNever() {
        assertEquals("a choice of the player's waits for what leads to it (the board's steps)", mainSkipReason(false, "the board's steps",
            ahead = false, unknown = false, revealOnWay = false, arrow = true, step = AutomatumStep.Waiting, flowOpen = true, holds = true))
        assertEquals(null, mainSkipReason(true, "the board's steps", ahead = true, unknown = true, revealOnWay = true, arrow = true,
            step = AutomatumStep.Waiting, flowOpen = true, holds = true))
    }

    // TBL-201, TBL-208, TRN-165: the skip draws the table where it is without moving (the next scene doesn't animate), while the
    // change tags and flashes showing stay as they are
    @Test fun aSkipStopsTheMotionAndLeavesTheFlashes() {
        var time = 0L
        val changes = TableChanges { time }
        val life = TableChange(TableChangeKey("life/bob", TableChangeKind.LIFE), listOf(BigInteger("-3")))
        changes.applyEngine("e1", jump = false, listOf(life), emptySet())
        assertTrue(changes.animates("e1"), "the board's own events animate")
        time = 200
        changes.stopMotion()
        assertFalse(changes.animates("e1"), "after the skip the scene is drawn at once")
        assertTrue(changes.active.containsKey(life.key), "the flash stays")
    }

    // TBL-040, TRN-165 (owner report, prod game bb8ece48): a skip, or a load's jump, stops only what played then: a board brought
    // later with a transition of its own on the same node (the player's own answer's early board) animates again
    @Test fun aNewTransitionAfterASkipOrALoadAnimatesAgain() {
        val changes = TableChanges { 0L }
        changes.applyEngine("e1", jump = false, emptyList(), emptySet())
        changes.stopMotion()
        assertFalse(changes.animates("e1"), "skipped: drawn at once")
        changes.applyEngine("e1", jump = false, emptyList(), emptySet())
        assertTrue(changes.animates("e1"), "the next transition on the same node animates")
        changes.applyEngine("e1", jump = true, emptyList(), emptySet())
        assertFalse(changes.animates("e1"), "a load: drawn at once")
        changes.applyEngine("e1", jump = false, emptyList(), emptySet())
        assertTrue(changes.animates("e1"), "the next transition after the load animates")
    }
}
