package org.asyncttwiz.e2e

import androidx.compose.ui.test.performClick
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.PER_OBJECT_LATER
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Prod problem report 6QKG9L (0.3.9, 2026-12-14, Killing Wave: "does not show which i am choosing nor what my opponent chose (board
 * or log)"): "For each creature, its controller sacrifices it unless they pay X life" asks once per creature, but the game log read
 * only "AngryPickle chose" for each answer, never which creature or what was chosen.
 */
class EachCreatureChoiceTest : E2e() {
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink }

    // HIS-289, HIS-288: Alice casts her two free creatures, then her free Ember Culling; she pays 2 life for the first creature asked
    // about and not for the other. The answer that ends it names both creatures with how each came out, in both players' game logs
    @Test fun theLogNamesEachCreatureWithItsAnswer() {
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
        val paid = mutableListOf<String>()
        val declined = mutableListOf<String>()
        waitUntil("both questions answered, the Culling resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            val pending = alice.state.pending
            if (pending?.decision is Decision.May && pending.decision.player == alice.me && alice.showsText("Yes") && alice.showsText("No")) {
                val about = pending.about.map { cardName(alice.state, it).toString() }
                alice.once {
                    // The first creature asked about is paid for, the second not
                    if (paid.isEmpty()) { paid += about; alice.text("Yes").performClick() } else { declined += about; alice.text("No").performClick() }
                }
            }
            alice.state.stack.isEmpty() && alice.state.pending == null && paid.isNotEmpty() && declined.isNotEmpty() &&
                alice.engine { device.session.pending.isEmpty() }
        }
        val kept = paid.single()
        val lost = declined.single()
        assertTrue(alice.field(kept).isNotEmpty() && alice.field(lost).isEmpty(), "$kept kept, $lost sacrificed")
        alice.openGameLog(this)
        waitUntil("Alice's log naming each creature: ${alice.gameLogLines()}") {
            alice.gameLogLines().any { "your $kept: paid 2 life" in it && "your $lost: sacrificed" in it && it.startsWith("You chose") }
        }
        waitUntil("Bob caught up") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.state.stack.isEmpty() && bob.state.player(alice.me).life == 18
        }
        bob.openGameLog(this)
        waitUntil("Bob's log naming each of her creatures: ${bob.gameLogLines()}") {
            bob.gameLogLines().any { "${alice.name}'s $kept: paid 2 life" in it && "${alice.name}'s $lost: sacrificed" in it &&
                it.startsWith("${alice.name} chose") }
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-254 (owner, 2026-12-15): Alice's Ember Hoarder enters with three +1/+1 counters and she moves some onto her other creatures: how many
    // is asked for one creature at a time in the rows, the first with its own number controls while the second waits "Later"; she moves one
    // onto the first and two onto the second. HIS-289: the answer that ends it names both creatures with their numbers in the game log
    @Test fun howManyCountersIsAskedOneCreatureAtATime() {
        startGame(TestDeck("Hoarders", listOf(TestCards.mountain to 14, TestCards.oneType to 9, TestCards.twoTypes to 9, TestCards.hoarder to 8)),
            TestDeck.glimmers(), deal = { a, _ -> listOf("Lone Goat", "Elf Bear", "Ember Hoarder").all { it in hand(a) } })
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
        alice.playFromHand("Ember Hoarder", this)
        val asked = mutableListOf<String>()
        waitUntil("both numbers answered, the trigger resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            val pending = alice.state.pending
            val decision = pending?.decision
            if (decision is Decision.May && decision.player == alice.me && alice.showsText("Yes")) alice.once { alice.text("Yes").performClick() }
            if (decision is Decision.ChooseNumber && decision.player == alice.me) {
                val about = cardName(alice.state, pending.about.single()).toString()
                if (about !in asked && alice.shows(androidx.compose.ui.test.hasContentDescription("$about, asked now")) &&
                    alice.shows(androidx.compose.ui.test.hasContentDescription("Value 0"))) alice.once {
                    if (asked.isEmpty()) assertTrue(alice.showsText(PER_OBJECT_LATER), "the other creature waits: ${alice.screen()}")
                    asked += about
                    repeat(asked.size) { alice.tap("One more") }
                    waitUntil("$about: ${asked.size}") { alice.shows(androidx.compose.ui.test.hasContentDescription("Value ${asked.size}")) }
                    // The number's OK is on the main button (TRN-063)
                    alice.node(androidx.compose.ui.test.hasTestTag("main-button")).performClick()
                }
            }
            alice.state.stack.isEmpty() && alice.state.pending == null && asked.size == 2 && alice.engine { device.session.pending.isEmpty() }
        }
        fun moved(name: String) = alice.state.obj(alice.field(name).single())?.counters
            ?.firstOrNull { it.kind == arcanum.api.CounterKind.PowerToughness(1, 1) }?.count ?: 0
        assertTrue(moved(asked[0]) == 1 && moved(asked[1]) == 2, "one and two counters moved: ${alice.screen()}")
        alice.openGameLog(this)
        waitUntil("Alice's log naming each creature with its number: ${alice.gameLogLines()}") {
            alice.gameLogLines().any { "your ${asked[0]}: 1" in it && "your ${asked[1]}: 2" in it && it.startsWith("You chose") }
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-254, STK-256, STK-257, LOB-090 (owner, 2026-12-15): Alice's panel lists her two creatures, answered one at a time: the first asked now (no
    // Remember), the second "Later"; once paid, the first row says "pay 2 life" while the second is asked. Bob's phone then shows one panel
    // "Alice chose · Ember Culling" with both creatures and their answers, until his own OK; no fault as it opens (fault report T2RDKG:
    // "PerObjectReveal: player without a name", from the app log's line of the panel)
    @Test fun theChooserAnswersOneAtATimeAndTheOtherSeesEveryAnswer() {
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
        val asked = mutableListOf<String>()
        waitUntil("both questions answered, the Culling resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" && alice.state.pending == null) alice.once { alice.tap("Resolve") }
            val pending = alice.state.pending
            if (pending?.decision is Decision.May && pending.decision.player == alice.me && alice.showsText("Yes") && alice.showsText("No")) {
                val about = cardName(alice.state, pending.about.single()).toString()
                if (about !in asked && alice.shows(androidx.compose.ui.test.hasContentDescription("$about, asked now"))) alice.once {
                    assertFalse(alice.showsText("Remember"), "no Remember on a question asked for each creature: ${alice.screen()}")
                    if (asked.isEmpty()) {
                        assertTrue(alice.showsText(PER_OBJECT_LATER), "the other creature waits: ${alice.screen()}")
                        asked += about
                        alice.text("Yes").performClick()
                    } else {
                        assertTrue(alice.showsText("pay 2 life"), "the first creature's row says its answer: ${alice.screen()}")
                        asked += about
                        alice.text("No").performClick()
                    }
                }
            }
            alice.state.stack.isEmpty() && alice.state.pending == null && asked.size == 2 && alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.showsRevealOk(), "Alice gave every answer: no panel of hers: ${alice.screen()}")
        val title = "${alice.name} chose · Ember Culling"
        waitUntil("Bob's panel of every creature's answer: ${bob.screen()}") {
            if (bob.showsWatch()) bob.once { bob.tapToWatch() }
            bob.showsText(title) && bob.showsText("paid 2 life") && bob.showsText("sacrificed") && bob.showsRevealOk()
        }
        assertTrue(bob.showsText(asked[0]) && bob.showsText(asked[1]), "both creatures in his panel: ${bob.screen()}")
        assertTrue(org.asyncttwiz.android.AppLog.text().lines().any { "per-object answers panel by [${alice.id.take(8)}]" in it }, "the panel in the app log")
        assertEquals(emptyList(), faults.filter { "without a name" in it.toString() }.map { it.toString() }, "every player named, in the log too")
        bob.revealOk()
        waitUntil("Bob's panel closed") { !bob.showsText(title) }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }
}
