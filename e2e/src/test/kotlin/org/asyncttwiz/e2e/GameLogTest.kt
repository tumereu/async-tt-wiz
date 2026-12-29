package org.asyncttwiz.e2e

import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import org.asyncttwiz.protocol.game.GameDevice
import androidx.compose.ui.test.performMouseInput
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The game log (owner, 2026-11-20: a text log of the game's events, keeping the players' colours): Table actions → Game log
 * lists the timeline's events as lines, the newest at the bottom; a line opens timeline mode at its event.
 */
class GameLogTest : E2e() {
    // HIS-239, HIS-241, TRN-010: on Bob's phone, after Alice played a Mountain: her play is the log's newest line, the same
    // texts the timeline has; tapping it closes the log and opens timeline mode there, its event text saying it (HIS-076)
    @Test fun theLogOnAPhone() {
        startGame(deal = { a, _ -> "Mountain" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on both tables", along = listOf(alice)) {
            alice.field("Mountain").isNotEmpty() && bob.showsOnBattlefield("Mountain", alice) && bob.settled(this)
        }
        bob.openGameLog(this)
        waitUntil("Alice's play in Bob's log") { bob.gameLogLines().lastOrNull() == "${alice.name} played Mountain" }
        val lines = bob.gameLogLines()
        val timeline = bob.game!!.let { g -> org.asyncttwiz.android.EngineTimeline().events(g, names()) }.map { it.description }
        assertEquals(timeline, lines, "the log is the timeline's events, oldest first")
        assertTrue("You kept" in lines && "${alice.name} kept" in lines, "both keeps in Bob's log: $lines")
        bob.control("${alice.name} played Mountain").performClick()
        waitUntil("Bob in timeline mode at Alice's play") {
            !bob.shows(hasTestTag("game-log")) && bob.showsTimelineLook() && bob.showsText("${alice.name} played Mountain")
        }
    }

    // HIS-239, HIS-241, WEB-015: on the desktop table the same: Table actions → Game log over the table, a click on a line
    // opens timeline mode there
    @Config(qualifiers = "w1440dp-h900dp-land-mdpi")
    @Test fun theLogOnTheDesktop() {
        startGame(aliceDesktop = true, deal = { a, _ -> "Mountain" in hand(a) })
        bothOpen()
        assertTrue(alice.shows(hasTestTag("phase-track")), "Alice's table in the desktop layout: ${alice.screen()}")
        alice.control("Keep").performMouseInput { click() }
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        waitUntil("Alice's game settled") { alice.settled(this) }
        alice.handCard("Mountain").performMouseInput { click() }
        waitUntil("the Mountain raised in Alice's hand") { alice.raisedInHand() == "Mountain" && alice.settled(this) }
        alice.handCard("Mountain").performMouseInput { click() }
        waitUntil("the Mountain on Alice's battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.openGameLog(this)
        waitUntil("her play in Alice's log") { alice.gameLogLines().lastOrNull() == "You played Mountain" }
        alice.control("You played Mountain").performMouseInput { click() }
        waitUntil("Alice in timeline mode at her play") {
            !alice.shows(hasTestTag("game-log")) && alice.showsTimelineLook() && alice.showsControl("Exit timeline")
        }
    }

    // HIS-243, HIS-244, HIS-062, HIS-240 (owner 2026-11-21: event texts name their targets, "very valuable information"): Alice manifests
    // the top card of her library and casts Ember Boon at that face-down creature: her log names the card she may look at,
    // Bob's reads only "Alice's face-down creature", never what it is
    @Test fun aTargetInBothLogs() {
        startGame(TestDeck("Summons", listOf(TestCards.mountain to 20, TestCards.summons to 10, TestCards.boon to 10)),
            deal = { a, _ -> "Ember Summons" in hand(a) && "Ember Boon" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Summons", this)
        aliceResolves("a face-down creature on Alice's battlefield") { alice.state.battlefield.any { alice.state.obj(it)?.faceDown == true } }
        val manifested = alice.state.battlefield.first { alice.state.obj(it)?.faceDown == true }
        val name = cardName(alice.state, manifested)!!
        alice.playFromHand("Ember Boon", this)
        waitUntil("Alice's target bar or the Boon cast: ${alice.screen()}", along = listOf(bob)) {
            alice.shows(hasContentDescription("Choose targets")) || alice.state.stack.isNotEmpty()
        }
        if (alice.shows(hasContentDescription("Choose targets"))) alice.battlefieldCard("Covered card").performClick()
        aliceResolves("the Boon resolved") { alice.state.obj(manifested)?.counters.orEmpty().isNotEmpty() }
        waitUntil("Bob's table settled after the Boon", along = listOf(alice)) {
            bob.state.obj(manifested)?.counters.orEmpty().isNotEmpty() && bob.settled(this)
        }
        alice.openGameLog(this)
        waitUntil("the Boon's target in Alice's log: ${alice.gameLogLines()}") {
            "You cast Ember Boon targeting your face-down $name" in alice.gameLogLines()
        }
        bob.openGameLog(this)
        waitUntil("the Boon's target in Bob's log: ${bob.gameLogLines()}") {
            "${alice.name} cast Ember Boon targeting ${alice.name}'s face-down creature" in bob.gameLogLines()
        }
        val boon = bob.gameLogLines().single { it.startsWith("${alice.name} cast Ember Boon") }
        assertTrue(name !in boon.removePrefix("${alice.name} cast Ember Boon"), "the face-down card isn't named to Bob: $boon")
    }

    // HIS-246, HIS-249, HIS-062 (owner 2026-11-22, F6): Alice casts Drowsy Pup, then Idle Glimmer and Ember Quake: under the
    // Quake's line both logs say the Pup died and both players lost 1 life, with the totals after; under the Glimmer's, Alice's
    // log names the card she drew and Bob's only counts it; nothing hidden was shown
    @Test fun whatAResolutionCausedInBothLogs() {
        startGame(TestDeck("Quake", listOf(TestCards.mountain to 25, TestCards.drowsy to 5, TestCards.quake to 5, TestCards.glimmer to 5)),
            deal = { a, _ -> listOf("Drowsy Pup", "Ember Quake", "Idle Glimmer").all { it in hand(a) } })
        bothOpen()
        bothKeep(bobAway = false)
        val me = arcanum.engine.state.PlayerId(alice.account.id)
        alice.playFromHand("Drowsy Pup", this)
        aliceResolves("the Pup on Alice's battlefield") { alice.field("Drowsy Pup").isNotEmpty() }
        val before = alice.state.player(me).hand.toSet()
        alice.playFromHand("Idle Glimmer", this)
        aliceResolves("the Glimmer's card drawn") { alice.state.player(me).hand.any { it !in before } }
        val drawn = alice.state.player(me).hand.first { it !in before }.let { cardName(alice.state, it)!! }
        alice.playFromHand("Ember Quake", this)
        aliceResolves("the Quake resolved") { alice.field("Drowsy Pup").isEmpty() && alice.state.player(me).life == 19 }
        waitUntil("Bob's table settled after the Quake", along = listOf(alice)) { bob.state.player(me).life == 19 && bob.settled(this) }
        fun under(rows: List<String>, line: String): Set<String> =
            rows.dropWhile { it != line }.drop(1).takeWhile { it.startsWith("  ") }.map { it.trim() }.toSet()
        alice.openGameLog(this)
        waitUntil("the Quake's lines in Alice's log: ${alice.gameLogRows()}") {
            under(alice.gameLogRows(), "Ember Quake resolved") == setOf("Drowsy Pup died", "You lost 1 life (19)", "${bob.name} lost 1 life (19)")
        }
        assertEquals(setOf("You drew $drawn"), under(alice.gameLogRows(), "Idle Glimmer resolved"), "${alice.gameLogRows()}")
        bob.openGameLog(this)
        waitUntil("the Quake's lines in Bob's log: ${bob.gameLogRows()}") {
            under(bob.gameLogRows(), "Ember Quake resolved") == setOf("Drowsy Pup died", "You lost 1 life (19)", "${alice.name} lost 1 life (19)")
        }
        val glimmer = under(bob.gameLogRows(), "Idle Glimmer resolved")
        assertEquals(setOf("${alice.name} drew a card"), glimmer, "Bob reads only a count of Alice's draw: ${bob.gameLogRows()}")
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty(), "${alice.leaks.leaks} ${bob.leaks.leaks}")
    }

    // HIS-244, HIS-062 (problem report CEAT8F: an old cast read "targeting a card" with a "target that is nowhere" fault): Alice makes an
    // Elemental token with Ember Herald and Bob kills it with Ember Flick; turns later, opened again (its texts made anew), Bob's
    // log still names the token as it was: "You cast Ember Flick targeting Alice's Elemental Token", and no fault is reported
    @Test fun anOldTargetKeepsItsNameAfterTurns() {
        startGame(TestDeck("Heralds", listOf(TestCards.mountain to 20, TestCards.herald to 20)),
            TestDeck("Flicks", listOf(TestCards.mountain to 20, TestCards.flick to 20)),
            deal = { a, b -> "Mountain" in hand(a) && "Ember Herald" in hand(a) && "Ember Flick" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("Alice's Mountain", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Herald", this)
        aliceResolves("Alice's Elemental token") { alice.field("Elemental Token").size == 1 }
        alice.hold(requireNotNull(alice.stepArrow()))
        bobPlaysToHisMain("Bob's Main 1 with Alice's token there") { bob.field("Elemental Token", alice.me).size == 1 }
        val faultLine = "target that is nowhere"
        val faultsBefore = org.asyncttwiz.android.AppLog.text().lines().count { faultLine in it }
        bob.playFromHand("Ember Flick", this)
        waitUntil("Bob's target bar") { bob.shows(androidx.compose.ui.test.hasText("Choose any target") and androidx.compose.ui.test.isHeading()) }
        bob.battlefieldCard("Elemental Token", owner = alice).performClick()
        waitUntil("the token gone", along = listOf(alice)) {
            if (bob.stepArrow() == "Resolve") bob.once { bob.tap("Resolve") }
            bob.field("Elemental Token", alice.me).isEmpty() && bob.state.stack.isEmpty() && bob.inOwnMain()
        }
        val flicked = bob.state.turn.number
        // Two turn changes on: Bob ends his turn, Alice hers, back to Bob's next Main 1
        waitUntil("Bob's game settled", along = listOf(alice)) { bob.settled(this) }
        bob.hold(requireNotNull(bob.stepArrow()))
        bobPlaysToHisMain("Bob's next turn") { bob.state.turn.number >= flicked + 2 }
        waitUntil("Bob's game settled", along = listOf(alice)) { bob.settled(this) }
        bob = restart(bob)
        bob.openGame(game, this)
        waitUntil("Bob's game settled after opening it again", along = listOf(alice)) { bob.settled(this) }
        bob.openGameLog(this)
        waitUntil("the Flick's target in Bob's log: ${bob.gameLogLines()}") {
            "You cast Ember Flick targeting ${alice.name}'s Elemental Token" in bob.gameLogLines()
        }
        assertEquals(faultsBefore, org.asyncttwiz.android.AppLog.text().lines().count { faultLine in it }, "no fault reported")
    }

    // HIS-246, HIS-248, HIS-254, HIS-062, CR 603.7d, 106.3 (fault reports XHRUM5 "trigger source without a name" and 2CYVZ5 "mana source
    // without a name"): Alice casts Ember Prelude in her Main 1; its delayed trigger adds {C}{C} in her Main 2, after the spell has
    // left, and she spends that mana on a Two Pence. Turns later, opened again (its texts made anew), her log names the Prelude in
    // both lines, and no fault is reported
    @Test fun aDelayedTriggersSpellKeepsItsNameAfterTurns() {
        startGame(TestDeck("Preludes", listOf(TestCards.mountain to 10, TestCards.prelude to 15, TestCards.twoPence to 15)), TestDeck.thirds(),
            deal = { a, b -> "Ember Prelude" in hand(a) && "Two Pence" in hand(a) && "Mountain" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        fun faults() = org.asyncttwiz.android.AppLog.text().lines().count { "source without a name" in it }
        val faultsBefore = faults()
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() }
        alice.playFromHand("Ember Prelude", this)
        aliceResolves("the Prelude resolved") { alice.state.player(alice.me).life == 21 }
        fun mainTwo() = alice.state.turn.active == alice.me && alice.state.turn.step == arcanum.api.TurnStep.PostcombatMain
        waitUntil("Alice's Main 2, the Prelude's mana in her pool", timeoutSeconds = 120, along = listOf(bob)) {
            if (!(mainTwo() && alice.state.player(alice.me).manaPool.isNotEmpty()) && alice.status == GameDevice.Status.YourMove &&
                alice.engine { device.session.pending.isEmpty() })
                alice.stepArrow()?.takeIf { it != "End turn" }?.let { arrow -> alice.once { alice.tap(arrow) } }
            mainTwo() && alice.state.player(alice.me).manaPool.size == 2 && alice.state.stack.isEmpty()
        }
        alice.playFromHand("Two Pence", this)
        waitUntil("the Two Pence resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.stack.isEmpty() && alice.state.player(alice.me).manaPool.isEmpty() && alice.state.player(alice.me).graveyard.any { cardName(alice.state, it) == "Two Pence" }
        }
        val cast = alice.state.turn.number
        waitUntil("Alice's game settled", along = listOf(bob)) { alice.settled(this) }
        alice.hold(requireNotNull(alice.stepArrow()))
        bobPlaysToHisMain("Bob's Main 1") { bob.state.turn.number > cast }
        // A land, or he would have a card to discard as his turn ends
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        waitUntil("Bob's game settled", along = listOf(alice)) { bob.settled(this) }
        bob.hold(requireNotNull(bob.stepArrow()))
        waitUntil("Alice's next Main 1", timeoutSeconds = 120, along = listOf(bob)) {
            if (alice.status == GameDevice.Status.CatchUp) alice.once { alice.tapToWatch() }
            alice.inOwnMain() && alice.state.turn.number >= cast + 2
        }
        waitUntil("Alice's game settled", along = listOf(bob)) { alice.settled(this) }
        alice = restart(alice)
        alice.openGame(game, this)
        waitUntil("Alice's game settled after opening it again", along = listOf(bob)) { alice.settled(this) }
        alice.openGameLog(this)
        waitUntil("the Prelude named in Alice's log: ${alice.gameLogRows()}") {
            val rows = alice.gameLogRows()
            rows.any { "Ember Prelude's ability triggered" in it } && rows.any { "Paid with Ember Prelude" in it }
        }
        assertEquals(faultsBefore, faults(), "no fault reported")
    }

    // HIS-244 (fault PHKN2U: "Stack target without a name", the line reading "targeting a spell or ability"): as the CEAT8F case,
    // with a target on the Stack: Alice (Control mode, STK-036) copies her Ember Herald's trigger with Ember Kindler, its target
    // that trigger; turns later, opened again (its texts made anew, the engine having forgotten the trigger), Bob's log still
    // names it by its source: "Alice activated Ember Kindler's ability targeting Ember Herald's ability", and no fault is reported
    @Test fun anOldStackTargetKeepsItsNameAfterTurns() {
        startGame(TestDeck("Kindled heralds", listOf(TestCards.mountain to 14, TestCards.herald to 13, TestCards.kindler to 13)),
            aliceSettings = org.asyncttwiz.protocol.game.PlaySettings(mode = org.asyncttwiz.protocol.game.ResponseMode.FullControl),
            deal = { a, b -> "Mountain" in hand(a) && "Ember Herald" in hand(a) && "Ember Kindler" in hand(a) && "Mountain" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        fun top() = alice.state.let { s -> s.stack.lastOrNull()?.let { s.stackItems[it]?.kind } }
        fun aliceToMain(what: String, done: () -> Boolean) = waitUntil(what, along = listOf(bob)) {
            if (alice.state.pending == null && alice.state.priority.holder == alice.me && alice.status == GameDevice.Status.YourMove &&
                alice.engine { device.session.pending.isEmpty() } && !(alice.inOwnMain() && alice.state.stack.isEmpty()))
                alice.stepArrow()?.takeIf { it in listOf("Pass", "Next", "Resolve") }?.let { arrow -> alice.once { alice.tap(arrow) } }
            done()
        }
        aliceToMain("Alice's Main 1") { alice.inOwnMain() }
        alice.playFromHand("Mountain", this)
        aliceToMain("Alice's Mountain") { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Kindler", this)
        aliceToMain("the Kindler on Alice's battlefield") { alice.field("Ember Kindler").isNotEmpty() && alice.inOwnMain() && alice.state.stack.isEmpty() }
        alice.playFromHand("Ember Herald", this)
        waitUntil("the Herald's trigger on the Stack, Alice holding priority", along = listOf(bob)) {
            if (top() == arcanum.engine.state.StackItemKind.Spell && alice.state.pending == null && alice.state.priority.holder == alice.me &&
                alice.status == GameDevice.Status.YourMove && alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            top() == arcanum.engine.state.StackItemKind.Triggered && alice.state.priority.holder == alice.me && alice.state.pending == null
        }
        waitUntil("the trigger's play landed on Alice's Stack") { alice.shown.show == null && alice.settled(this) }
        alice.battlefieldCard("Ember Kindler").performClick()
        waitUntil("the Kindler's ability on the Stack") {
            if (alice.shows(hasContentDescription("Choose targets"))) alice.once {
                if (alice.showsText("Top · Ember Herald's ability")) alice.text("Top · Ember Herald's ability").performClick()
                else alice.nodes(hasContentDescription("Triggered ability, Ember Herald", substring = true)).onFirst().performClick()
            }
            top() == arcanum.engine.state.StackItemKind.Activated
        }
        aliceToMain("everything resolved: two Elemental tokens") {
            if (alice.state.pending?.decision is arcanum.engine.decision.Decision.May) alice.once { alice.text("No").performClick() }
            alice.field("Elemental Token").size == 2 && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        waitUntil("Alice's game settled") { alice.settled(this) }
        val activated = alice.state.turn.number
        alice.hold(requireNotNull(alice.stepArrow()))
        val faultLine = "Stack target without a name"
        val faultsBefore = org.asyncttwiz.android.AppLog.text().lines().count { faultLine in it }
        // Two turn changes on: Bob's turn, then Alice's, back to Bob's next Main 1
        bobPlaysToHisMain("Bob's Main 1") { bob.state.turn.number > activated }
        // His Mountain played, he ends his turn with seven cards (no discard)
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        waitUntil("Bob's game settled", along = listOf(alice)) { bob.settled(this) }
        bob.hold(requireNotNull(bob.stepArrow()))
        bobPlaysToHisMain("Bob's next turn") { bob.state.turn.number >= activated + 3 }
        waitUntil("Bob's game settled", along = listOf(alice)) { bob.settled(this) }
        bob = restart(bob)
        bob.openGame(game, this)
        waitUntil("Bob's game settled after opening it again", along = listOf(alice)) { bob.settled(this) }
        bob.openGameLog(this)
        waitUntil("the Kindler's target in Bob's log: ${bob.gameLogLines()}") {
            "${alice.name} activated Ember Kindler's ability targeting Ember Herald's ability" in bob.gameLogLines()
        }
        assertEquals(faultsBefore, org.asyncttwiz.android.AppLog.text().lines().count { faultLine in it }, "no fault reported")
    }

    /** Bob plays Alice's turn back and answers its stops (her pauses his phone was assumed to pass) up to his Main 1 (as
     * StackClarityTest), until [done]. */
    private fun bobPlaysToHisMain(what: String, done: () -> Boolean) = waitUntil(what, timeoutSeconds = 120, along = listOf(alice)) {
        val inBobsMain = bob.state.turn.active == bob.me && bob.state.turn.step == arcanum.api.TurnStep.PrecombatMain
        when (bob.status) {
            org.asyncttwiz.protocol.game.GameDevice.Status.CatchUp -> bob.once { bob.tapToWatch() }
            // The button may already show his Main 1 (a tap there would leave it): only a stop's answer is tapped
            is org.asyncttwiz.protocol.game.GameDevice.Status.Stopped -> if (!inBobsMain) bob.stepArrow()?.takeIf { it != "To combat" }
                ?.let { label -> bob.once { bob.tap(label) } }
            else -> {}
        }
        bob.inOwnMain() && done()
    }

    /** Alice plays on to her Main 1 with an empty Stack, tapping Resolve where her phone stops. */
    private fun aliceResolves(what: String, done: () -> Boolean) = waitUntil(what, along = listOf(bob)) {
        if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
        done() && alice.state.stack.isEmpty() && alice.inOwnMain()
    }

    private fun names() = mapOf(alice.account.id to alice.name, bob.account.id to bob.name)
}
