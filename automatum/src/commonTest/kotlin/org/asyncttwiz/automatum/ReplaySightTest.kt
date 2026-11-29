@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.change.Change
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.CardVisibility
import org.asyncttwiz.protocol.game.EnginePart
import org.asyncttwiz.protocol.game.EngineStep
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.TableState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Replays (owner, 2026-11-29): a replay shows what at least one player could see at each moment, and nothing else. */
class ReplaySightTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val bob get() = table.bob

    private fun board(model: GameModel, event: GameEvent?, viewer: String = alice): BoardState =
        EngineProjection.project(table.base(), model, viewer, event?.id ?: "root", sight = ReplaySight.of(model, event)).board

    private fun BoardState.card(id: String) = cards.single { it.id == id }

    // HIS-263: both hands show face up, from either seat; library cards nobody saw stay covered
    @Test fun aCardOnePlayerSawShowsAndALibraryCardNobodySawDoesNot() {
        val (aliceCard) = table.put(alice, Zone.Hand, "Storm Spark")
        val (bobCard) = table.put(bob, Zone.Hand, "Mountain")
        val (aliceTop) = table.put(alice, Zone.Library, "Island")
        val (bobTop) = table.put(bob, Zone.Library, "Island")
        val model = GameModel(table.state(), TableState())
        for (viewer in listOf(alice, bob)) {
            val board = board(model, null, viewer)
            assertFalse(board.card(aliceCard).covered, "Alice's hand card shows (seat $viewer)")
            assertFalse(board.card(bobCard).covered, "Bob's hand card shows (seat $viewer)")
            assertTrue(CardVisibility.isVisibleFaceUp(board, board.card(aliceCard), viewer), "drawn face up (seat $viewer)")
            assertTrue(CardVisibility.isVisibleFaceUp(board, board.card(bobCard), viewer), "drawn face up (seat $viewer)")
            assertFalse(CardVisibility.isVisibleFaceUp(board, board.card(aliceTop), viewer))
            assertTrue(board.card(aliceTop).covered, "nobody saw Alice's library card")
            assertTrue(board.card(bobTop).covered, "nobody saw Bob's library card")
        }
        // A live board still shows each player only their own hand
        val live = EngineProjection.project(table.base(), model, alice, "root").board
        assertTrue(live.card(bobCard).covered)
        assertFalse(CardVisibility.isVisibleFaceUp(live, live.card(bobCard), alice))
    }

    // HIS-263, CR 701.22a: the cards a player looks at (a scry) show at that moment, while they are where they were looked at;
    // the library card below them, which nobody saw, stays covered; once the look is over they are hidden again
    @Test fun cardsAPlayerLookedAtShowWhileTheyAreLookedAt() {
        table.put(alice, Zone.Battlefield, "Island")
        val (scry) = table.put(alice, Zone.Hand, "Foretell the Way")
        val (first, second, third) = table.put(alice, Zone.Library, "Mountain", "Island", "Storm Spark")
        table.put(bob, Zone.Library, "Island")
        var state: GameState = castWithSuggestion(table.state(), scry)
        // Both pass: it resolves and asks Alice how to order the top two (the scry's look)
        var last: List<Change> = emptyList()
        repeat(4) {
            if (state.pending != null) return@repeat
            val holder = assertNotNull(state.priority.holder)
            last = perform(state, Input.PassPriority(holder)).also { state = it.first }.second
        }
        assertNotNull(state.pending, "the scry's choice waits")
        val event = GameEvent("look", "cast", alice, EnginePart(0, listOf(EngineStep(Input.PassPriority(PlayerId(bob)), last))))
        val model = GameModel(state, TableState())
        val looking = board(model, event, bob)
        assertFalse(looking.card(first).covered, "Alice looks at her top card")
        assertFalse(looking.card(second).covered, "and the one under it")
        assertTrue(looking.card(third).covered, "nobody saw the third")
        assertTrue(CardVisibility.isVisibleFaceUp(looking, looking.card(first), bob), "drawn face up on Alice's library")
        // She keeps both on top (none to the bottom, then their order): the look is over; an event after it shows them covered
        // again, the order of a library being hidden
        repeat(3) {
            val choice = state.pending?.decision as? arcanum.engine.decision.Decision.ChooseObjects ?: return@repeat
            val answer = if (choice.min == 0) emptyList() else choice.options
            state = perform(state, Input.Answer(choice.id, arcanum.engine.decision.Answer.Objects(answer))).first
        }
        assertEquals(null, state.pending, "the scry is done")
        val after = GameModel(state, TableState())
        val later = board(after, GameEvent("later", "look", bob), bob)
        assertTrue(later.card(second).covered, "nobody looks at it any more")
        assertTrue(later.card(third).covered)
    }

    private fun perform(state: GameState, input: Input): Pair<GameState, List<Change>> {
        val s = state.deepCopy()
        val outcome = Engine.perform(s.deepCopy(), input)
        outcome.changes.forEach { s.apply(it) }
        return s to outcome.changes
    }

    /** Alice casts [card] from her hand, paid with the suggestion: the state after the cast. */
    private fun castWithSuggestion(state: GameState, card: String): GameState {
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(card).first(), CastFlow.Seeds(table::seed))
        val payment = flow.pending as arcanum.engine.decision.Decision.ManaPayment
        return flow.sending(payment.suggestion).cast.working
    }
}
