package org.asyncttwiz.e2e

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import org.asyncttwiz.android.AppLog
import org.asyncttwiz.android.PanToChoicesPreferences
import org.asyncttwiz.android.WindowSide
import org.asyncttwiz.android.hiddenChoicesTag
import org.asyncttwiz.appui.AppPlatform
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-12-24: cards to pick for a choice may lie under its own panel. The battlefields' border glows violet on the side toward
 * them with how many there are, and with Settings → Table → "Pan to show choices" (a trial, off by default) the table pans to them by
 * itself and back once the choice is made. On the owner's phone's size and density.
 */
@Config(qualifiers = "w360dp-h792dp-port-xxhdpi")
class PanToChoicesTest : E2e() {
    private val setting get() = PanToChoicesPreferences(AppPlatform.current)
    private val glow = hasTestTag(hiddenChoicesTag(WindowSide.Bottom))
    private val density get() = alice.activity.resources.displayMetrics.density

    @After fun off() { setting.enabled = false }

    private fun start() = startGame(TestDeck("Boons", listOf(TestCards.mountain to 10, TestCards.oneType to 10, TestCards.twoTypes to 10,
        TestCards.boon to 10)), TestDeck.glimmers(), deal = { a, _ -> listOf("Lone Goat", "Elf Bear", "Ember Boon").all { it in hand(a) } })

    /** Alice's Elf Bear, one row lower on her battlefield than her Goat. */
    private fun bear(): Rect = alice.battlefieldCard("Elf Bear").fetchSemanticsNode().boundsInRoot
    private fun bar(): Rect = alice.described("Choose targets").fetchSemanticsNode().boundsInRoot

    /** Alice's finger drags the table [by] px down (up when negative), from the middle of what shows of Bob's empty battlefield. */
    private fun drag(by: Float) {
        val table = alice.described("Shared table").fetchSemanticsNode().boundsInRoot
        val empty = alice.battlefieldNodes(bob).first { it.height > 0f }.center
        alice.described("Shared table").performTouchInput {
            down(Offset(empty.x - table.left, empty.y - table.top))
            repeat(20) { moveBy(Offset(0f, by / 20)) }
            up()
        }
        waitUntil("Alice's table settled") { alice.settled(this) }
    }

    /** Both open the game and keep; Alice has her two free creatures out and pans her table, zoomed in, until her Bear stands just above
     * her hand, where a bar will open, her Goat higher up. Where the Bear stands then. */
    private fun bearLow(): Rect {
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
        repeat(3) { alice.tableStep("Zoom in"); run() }
        // Zooming in keeps the middle where it is: her creatures, at the left, went out of view
        alice.tableStep("Pan left")
        waitUntil("Alice's table settled") { alice.settled(this) }
        val low = alice.battlefieldBounds().bottom - 6 * density
        drag(low - bear().bottom)
        assertEquals(low, bear().bottom, 2f, "her Bear just above her hand: ${alice.screen()}")
        return bear()
    }

    private fun castsBoon() {
        alice.playFromHand("Ember Boon", this)
        waitUntil("Alice's target bar") { alice.shows(hasContentDescription("Choose targets")) }
    }

    /** Alice taps her Bear, the Boon's target, and the Boon resolves. */
    private fun picksTheBear() {
        alice.battlefieldCard("Elf Bear").performClick()
        waitUntil("the +1/+1 counter on her Bear: ${alice.screen()}", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.obj(alice.field("Elf Bear").single())?.counters.orEmpty().isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // SYS-212, SYS-213, SYS-214, SYS-150: Alice turns the setting on in Settings → Table; her Boon's target bar opens over her Bear: the
    // table pans up by itself until the Bear stands above it, she taps it, and once the bar has closed the table is back where she had it
    @Test fun theTablePansToATargetUnderTheBarAndBack() {
        setting.enabled = false
        start()
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-SETTINGS")) }
        alice.tagged("menu-SETTINGS").performClick()
        waitUntil("Alice's settings") { alice.shows(hasTestTag("pan-to-choices-setting")) }
        assertTrue(alice.shows(hasTestTag("pan-to-choices-setting") and isOff()), "off by default")
        alice.tagged("pan-to-choices-setting").performScrollTo().performClick()
        waitUntil("the switch on") { alice.shows(hasTestTag("pan-to-choices-setting") and isOn()) }
        assertTrue(setting.enabled, "kept on the device")
        alice.activity.onBackPressedDispatcher.onBackPressed()
        val before = bearLow()
        castsBoon()
        waitUntil("the Bear above the target bar") { bear().bottom <= bar().top }
        assertTrue(before.center.y > bar().top, "the bar (${bar()}) stands over where the Bear was: $before")
        waitUntil("no glow, both creatures in view") { !alice.shows(glow) }
        assertTrue("Pan to show choices: the table pans for the cast of" in AppLog.text(), "the app log says so")
        picksTheBear()
        waitUntil("the table back where Alice had it, the Bear at $before") { abs(bear().top - before.top) < 2f && abs(bear().left - before.left) < 2f }
    }

    // TBL-250, TBL-251, SYS-150: with the setting off the table stays put as the bar opens over her Bear; the bar's top edge glows with "+1" until
    // Alice has panned the Bear above it, and after her choice the table stays where she left it
    @Test fun aTargetUnderTheBarGlowsUntilPannedIntoView() {
        setting.enabled = false
        start()
        val before = bearLow()
        assertFalse(alice.shows(glow), "no choice, no glow")
        castsBoon()
        waitUntil("the glow with the Bear's one: ${alice.screen()}") { alice.shows(glow and hasText("+1")) }
        assertEquals(before.top, bear().top, 2f, "nothing moved")
        val badge = alice.node(glow).fetchSemanticsNode().boundsInRoot
        assertTrue(badge.bottom <= bar().top + 1f && badge.bottom > bar().top - 20 * density, "just above the bar (${bar()}): $badge")
        drag(bar().top - 8 * density - bear().bottom)
        waitUntil("no glow, both creatures in view") { !alice.shows(glow) }
        val hers = bear()
        assertTrue(hers.bottom <= bar().top, "above the bar (${bar()}): $hers")
        picksTheBear()
        assertEquals(hers.top, bear().top, 2f, "the table stays where she left it")
    }
}
