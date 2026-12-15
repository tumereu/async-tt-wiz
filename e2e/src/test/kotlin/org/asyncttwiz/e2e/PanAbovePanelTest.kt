package org.asyncttwiz.e2e

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.AppLog
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.assertTrue

/**
 * Owner report (2026-12-15): "when a panel is open, you can pan the field further so that you can see basically anything, i.e.
 * extend the pan limit by the panel's height. I think this got regressed." In portrait a question about one of your creatures
 * covers your own battlefield: the board must pan up until it sits above the panel. On the owner's phone's size and density
 * (360 x 792 dp, 3x) and in landscape.
 */
class PanAbovePanelTest : E2e() {
    /** Alice has her two free creatures on the battlefield and her Ember Culling asks about the first of them ("pay 2 life?"). */
    private fun aliceAsked() {
        startGame(TestDeck("Cullings", listOf(TestCards.mountain to 14, TestCards.oneType to 9, TestCards.twoTypes to 9, TestCards.culling to 8)),
            TestDeck.glimmers(), deal = { a, _ -> listOf("Lone Goat", "Elf Bear", "Ember Culling").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        for (creature in listOf("Lone Goat", "Elf Bear")) {
            alice.playFromHand(creature, this)
            waitUntil("her $creature on the battlefield", along = listOf(bob)) {
                if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                alice.field(creature).isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
            }
        }
        alice.playFromHand("Ember Culling", this)
        waitUntil("the Culling's question on Alice's phone", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            val pending = alice.state.pending
            pending?.decision is Decision.May && pending.decision.player == alice.me && alice.showsText("Yes") &&
                alice.shows(hasContentDescription(QUESTION)) && alice.settled(this)
        }
    }

    /**
     * Alice zooms in (her battlefields taller than their room: without the panel's room her land row would stop under the panel),
     * then her finger drags the table from above the open question far up and lifts. Her battlefield's bottom ends on the panel's
     * top, and the pan's start and end with the panel's room reached the app log.
     */
    private fun theBoardPansAboveTheQuestion() {
        val panel = alice.described(QUESTION).fetchSemanticsNode().boundsInRoot
        val table = alice.described("Shared table").fetchSemanticsNode().boundsInRoot
        repeat(3) { alice.tableStep("Zoom in"); run() }
        waitUntil("Alice's table settled") { alice.settled(this) }
        val before = alice.battlefieldBounds(alice)
        assertTrue(before.bottom > panel.top + 20f, "the panel ($panel) covers the bottom of Alice's battlefield: $before")
        // Right of the panel in landscape (at most 420 dp wide from the left), above it in portrait
        val start = Offset(if (panel.right < table.right - 60f) (panel.right + table.right) / 2 - table.left else table.width / 2,
            minOf(panel.top - 30f, table.height * .5f) - table.top)
        fun panLines() = AppLog.text().lines().filter { "with a panel open over the table's bottom" in it }
        val earlier = panLines().size
        alice.described("Shared table").performTouchInput {
            down(start)
            repeat(30) { moveBy(Offset(0f, -table.height / 40f)) }
            up()
        }
        run(skip = Duration.ofSeconds(2))
        waitUntil("Alice's table settled") { alice.settled(this) }
        val after = alice.battlefieldBounds(alice)
        assertTrue(after.bottom <= panel.top + 1f && after.bottom >= panel.top - table.height * .03f,
            "Alice's battlefield ends at (a few dp above) the question panel's top (${panel.top}): $after")
        val logged = panLines().drop(earlier)
        assertTrue(logged.any { "Pan starts" in it } && logged.any { "Pan ends" in it && "settles at" in it },
            "the pan's start and end with the panel's room in the app log: $logged")
    }

    // SYS-150, SYS-041, TBL-001 (owner-reported 2026-12-15): in portrait on the owner's phone's size, with the question open over
    // her own battlefield, Alice pans the battlefield up until its bottom (her land row) sits above the panel; answering it then
    // still works
    @Config(qualifiers = "w360dp-h792dp-port-xxhdpi")
    @Test fun inPortraitTheBoardPansAboveAnOpenQuestion() {
        aliceAsked()
        theBoardPansAboveTheQuestion()
        alice.text("Yes").performClick()
        waitUntil("the next question or the Culling resolved", along = listOf(bob)) {
            alice.state.pending?.about?.isNotEmpty() == true || alice.state.stack.isEmpty()
        }
        assertTrue(!alice.refusalSeen, "nothing refused: ${alice.shownTexts.takeLast(4)}")
    }

    // SYS-150, SYS-041, TBL-238 (owner-reported 2026-12-15): in landscape too, the question standing on the bottom bar, Alice pans
    // her battlefield up until it ends above the panel
    @Config(qualifiers = "w892dp-h412dp-land-xxhdpi")
    @Test fun inLandscapeTheBoardPansAboveAnOpenQuestion() {
        aliceAsked()
        theBoardPansAboveTheQuestion()
    }

    private companion object {
        /** The question panel's description ([org.asyncttwiz.android.AutomatumDockPanel] of the choice panels). */
        const val QUESTION = "Automatum choice"
    }
}
