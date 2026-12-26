package org.asyncttwiz.android

import arcanum.api.Zone
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import org.asyncttwiz.android.EngineScene.Card
import org.asyncttwiz.android.EngineScene.Companion.ALICE
import org.asyncttwiz.android.EngineScene.Companion.BOB
import org.asyncttwiz.android.EngineScene.Companion.NAMES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * STK-057, STK-220, STK-131 (CR 112.2, 109.5; push review 2026-12-24): what the table says of a spell another player gained control of: who
 * cast it stays, while "you" on the card, its colour and whose entry it is are its controller's.
 */
class StolenSpellTest {
    private val usurp = Card("Borrowed Moment", "{0}", "Instant",
        "Choose target spell, then flip a coin. If you win the flip, gain control of that spell and you may choose new targets for it. If you lose the flip, counter that spell.")
    private val tithe = Card("Lent Tithe", "{0}", "Sorcery", "Each opponent loses 2 life and you gain 2 life.")

    /** Bob's turn: his Lent Tithe is on the Stack and Alice, who won the flip of her Borrowed Moment, controls it; Bob holds priority. */
    private fun stolen(): Pair<EngineScene, ObjectId> {
        val scene = EngineScene(active = BOB)
        val (hers) = scene.put(ALICE, Zone.Hand, usurp)
        val (his) = scene.put(BOB, Zone.Hand, tithe)
        scene.cast(BOB, his)
        scene.pass()
        scene.cast(ALICE, hers)
        (scene.state.pending?.decision as? Decision.Targets)?.let { scene.answer(Answer.Targets(listOf(it.options.first()))) }
        scene.pass()
        scene.pass()
        if (scene.state.pending?.decision is Decision.May) scene.answer(Answer.YesNo(false))
        return scene to scene.state.stack.single()
    }

    // STK-057, STK-220: Bob reads that he cast it and that "you" is Alice now; to her it is her own entry, which has no line
    @Test fun theStackLineNamesTheNewControllerForYou() {
        val (scene, spell) = stolen()
        val board = scene.board(BOB)
        assertEquals(ALICE, board.board.stackEffects.single().controller)
        assertEquals("You cast Lent Tithe · each opponent loses 2 life and you (Alice) gain 2 life", StackLine.text(board, BOB, NAMES))
        assertEquals(ALICE, assertNotNull(StackLine.pieces(board, BOB, NAMES)).single { it.text == "Alice" }.controller, "in her colour")
        assertNull(StackLine.text(scene.board(ALICE), ALICE, NAMES), "her own")
        val entry = scene.board(ALICE).let { play -> assertNotNull(StackLine.entryPieces(play, play.board.stackEffects.single().id, ALICE, NAMES)).plain() }
        assertEquals("Bob cast Lent Tithe · each opponent loses 2 life and you gain 2 life", entry, "$spell as she reads it")
    }
}
