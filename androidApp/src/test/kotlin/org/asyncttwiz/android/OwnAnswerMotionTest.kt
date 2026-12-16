package org.asyncttwiz.android

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.hasContentDescription
import arcanum.engine.decision.Answer
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * TBL-040, TRN-165 (owner report, prod game bb8ece48, 0.3.9: the other player's "each player chooses up to one permanent …
 * Exile those permanents." exiled the owner's own choice with seemingly no animation): the board of the player's own answer is
 * shown at once (SYS-025) on the board's node, before its event. It took over the transition shown before it, so after a skip
 * (the main button's, which stops the table's motion) or an opening (a jump) the table drew it in place: the card jumped to its
 * new zone, and the whole outcome published after it was the same board, so nothing moved at all. The answer's board brings a
 * transition of its own, and its cards fly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class OwnAnswerMotionTest {
    @get:Rule val compose = createComposeRule()

    @After fun forget() { AutomatumBoards.reset(); EngineShownProbe.all = null }

    // TBL-040: nothing skipped, her discard's card flies to the graveyard
    @Test fun yourOwnAnswerAnimates() = discard { _, _ -> }

    // TBL-040, TRN-165: Alice's table skipped what still played (the main button's skip stops the motion); her discard's card
    // flies to the graveyard
    @Test fun yourOwnAnswerAfterASkipAnimates() = discard { _, table -> table { it.stopMotion() } }

    // TBL-040: Alice's table opened again at her discard (a load: a jump); her discard's card flies to the graveyard
    @Test fun yourOwnAnswerRightAfterOpeningAnimates() = discard { kit, _ ->
        kit.scenario.sim.flush(kit.f.a)
        kit.scenario.sim.load(kit.f.a)
    }

    /**
     * Alice at her cleanup's discard, her table given each transition as [EngineTableScreen] gives it ([TableChanges]); [before]
     * then skips (on her table) or opens the game again; she discards. The board her answer shows at once brings a transition of
     * its own that animates, and the table draws the card on its way.
     */
    private fun discard(before: (EngineTableKit, table: ((TableChanges) -> Unit) -> Unit) -> Unit) {
        val kit = EngineTableKit(EngineCombatScenario(worker = { EarlyBoards }))
        // What Alice's table was given, in order, up to her answer's early board (replayed on the table drawn below)
        val given = ArrayList<(TableChanges) -> Unit>()
        val changes = TableChanges()
        fun table(op: (TableChanges) -> Unit) { given += op; op(changes) }
        var applied = -1L
        var early: EngineGame.Shown? = null
        var earlyGiven = 0
        var earlyAnimates: Boolean? = null
        // EngineTableScreen: each new transition applied once, by its serial
        EngineShownProbe.all = { me, shown, _ ->
            if (me == kit.f.a) {
                shown.transition?.takeIf { it.serial != applied }?.let { t ->
                    applied = t.serial
                    table { it.applyEngine(t.cursor, t.jump, t.changes, t.shuffled) }
                }
                if (shown.ownActionShown && early == null) {
                    early = shown
                    earlyGiven = given.size
                    earlyAnimates = changes.animates(shown.board.nodeId)
                }
            }
        }
        val decision = kit.toAliceDiscard()
        before(kit, ::table)
        val shownBefore = assertNotNull(kit.alice.shown)
        val discard = assertIs<arcanum.engine.decision.Decision.ChooseObjects>(kit.state().pending?.decision, "Alice's discard open")
        assertEquals(decision.id, discard.id)
        val card = kit.state().player(kit.me).hand.first()
        val id = kit.atw(card)
        assertIs<GameDevice.Acted.Made>(kit.alice.act(Input.Answer(discard.id, Answer.Objects(listOf(card)))), "Alice discards")
        val answer = assertNotNull(early, "the discard's own board shown at once")
        assertTrue(id in answer.board.board.containers.single { it.zone == PlayZone.GRAVEYARD && it.accountId == kit.f.a }.cards,
            "the early board has the card in the graveyard")
        val drawn = TableChanges()
        given.take(earlyGiven).forEach { it(drawn) }
        assertInTransit(kit, shownBefore.board, answer.board, id, drawn)
        assertEquals(true, earlyAnimates, "the early board animates on Alice's table (transition ${answer.transition?.serial}, " +
            "the board before's ${shownBefore.transition?.serial})")
        val t = assertNotNull(answer.transition)
        assertFalse(t.jump, "not a jump")
    }

    /** [id] drawn on its way from [from] to [to] on Alice's table, with [changes] as its runtime's. */
    private fun assertInTransit(kit: EngineTableKit, from: TableBoard, to: TableBoard, id: String, changes: TableChanges) {
        val state = mutableStateOf(from)
        compose.setContent { MaterialTheme {
            TableSurface(kit.f.game, state.value, kit.f.a, false, Modifier.fillMaxSize(), runtime = TableRuntimeHooks(changes = changes))
        } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        // The card leaves Alice's hand row for her graveyard's pile, drawn as itself only on its way there: a card of its name
        // off the hand row's line (the hand's other cards slide along it). Several of her hand cards may have its name
        val name = TablePresentation.scene(kit.f.game, from, kit.f.a, 412f, 892f, false, appearance = PhoneCardAppearance).items
            .first { it.cardId == id && it.zone == PlayZone.HAND }.label.substringBefore(",")
        fun named(): List<Rect> = compose.onAllNodes(hasContentDescription("$name,", substring = true)).fetchSemanticsNodes()
            .map { it.boundsInRoot }.filter { it.width > 0f }
        val handRow = named().map { it.top }.toSet()
        compose.runOnIdle { state.value = to }
        // BoxWithConstraints subcomposes on Android's layout traversal, not on the test clock
        repeat(2) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(48); compose.waitForIdle()
        val during = named().filter { it.top !in handRow }
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        val end = named().filter { it.top !in handRow }
        compose.mainClock.autoAdvance = true
        assertTrue(during.isNotEmpty(), "the card drawn on its way to the graveyard 48 ms into the scene (hand row at $handRow)")
        assertTrue(end.isEmpty(), "the card in the graveyard's pile at the end: $end")
    }

    /** Inline, as [EngineWorker.Direct], but an own action's early board shows at its performed point (SYS-025), as on a phone. */
    private object EarlyBoards : EngineWorker by EngineWorker.Direct {
        override fun early(work: (release: (() -> Unit)?) -> Unit, released: () -> Unit) {
            var told = false
            work { if (!told) { told = true; released() } }
            if (!told) released()
        }
    }
}
