package org.asyncttwiz.android

import arcanum.engine.EngineProbes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The engine's exact work count (owner, 2026-11-12), so that optimisations already made survive later changes: fixed
 * scenarios on the device's engine path ([EngineGame], the engine thread inline), each with the exact number of full layer
 * runs ([EngineProbes.layersWorkedOut]), state copies ([EngineProbes.statesCopied]) and option searches
 * ([EngineProbes.optionsSearched]) it costs, and the bytes ([org.asyncttwiz.protocol.game.EngineJson]) of the events it stores
 * and of the checkpoint after it. Counted, never timed.
 *
 * The rules for these numbers:
 * - A count going down: update the number in the same commit.
 * - A count going up: the test fails. Find the cause; don't just update the number.
 * - Byte sizes may change only where the stored format changes; give the old and new sizes in the change's report, and
 *   growth over 5% needs the owner's approval.
 * - The boards are dealt as the game's single random stream dealt them ([BenchBoard], [singleStreamDeal]): other opening
 *   hands put other cards on the board and in hand, which moves the counts without any change in the code (HIS-042, HIS-192,
 *   2026-11-15: each player's own stream dealt other hands and moved every count here, down for End turn and the wipe, up
 *   for the cast; dealt as before, the counts were exactly as before). Per-player random indices in the stored line state
 *   added 75 to 107 bytes per scenario.
 */
class EngineWorkCountTest {
    @Before fun clean() = AutomatumBoards.reset()
    @After fun reset() {
        EngineProbes.layersWorkedOut = null; EngineProbes.statesCopied = null; EngineProbes.optionsSearched = null
        AutomatumBoards.reset()
    }

    private data class Work(val layers: Int, val copies: Int, val searches: Int, val eventBytes: Int, val checkpointBytes: Int)

    /** What [op] costs on [game]: the counts while it runs, the bytes of the events it made and of the state after it. */
    private fun counted(game: EngineGame, op: () -> Unit): Work {
        val known = game.read { d -> (d.session.events + d.session.pending).map { it.id }.toSet() }
        var layers = 0
        var copies = 0
        var searches = 0
        EngineProbes.layersWorkedOut = { layers++ }
        EngineProbes.statesCopied = { copies++ }
        EngineProbes.optionsSearched = { searches++ }
        try { op() } finally { EngineProbes.layersWorkedOut = null; EngineProbes.statesCopied = null; EngineProbes.optionsSearched = null }
        return game.read { d ->
            val made = (d.session.events + d.session.pending).filter { it.id !in known }
            assertTrue(made.isNotEmpty(), "no event was made")
            Work(layers, copies, searches, made.sumOf { game.codec.encodeEvent(it).encodeToByteArray().size },
                game.codec.encodeModel(d.model).encodeToByteArray().size)
        }
    }

    /** Fails naming each number that moved, from what to what. */
    private fun assertWork(expected: Work, actual: Work) {
        val moved = listOf(
            Triple("full layer runs", expected.layers, actual.layers),
            Triple("state copies (deepCopy)", expected.copies, actual.copies),
            Triple("option searches", expected.searches, actual.searches),
            Triple("stored events' bytes", expected.eventBytes, actual.eventBytes),
            Triple("checkpoint's bytes", expected.checkpointBytes, actual.checkpointBytes),
        ).filter { it.second != it.third }
        assertTrue(moved.isEmpty(), moved.joinToString("; ") { (name, from, to) ->
            "$name moved from $from to $to (${if (to < from) "down: update the number" else "up: find the cause"})"
        })
    }

    // End turn on EndTurnBenchmark's heavy board (about 44 permanents a side), from Alice's first main phase. STK-185 (owner,
    // 2026-12-23): Quick puts her two Imps' end step triggers on without asking their order (either order ends the same, each order
    // played out on a copy of the game), so End turn no longer stops at that question: it goes on into Bob's turn (his passes assumed,
    // PLAYS_ON) to his upkeep, where the order of his three Clerics' triggers is his own question (this device doesn't know him to be
    // on Quick, SYS-206). Its work grew with the turn it now covers and that judgement (layer runs 31 to 86, state copies 73 to 137,
    // option searches 10 to 16) and so did its events' bytes, more events in the same format (18,020 to 54,805); the checkpoint, now
    // of a new turn, shrank (176,389 to 91,860). CR 702.30a (reaudit CR fixes 17): each stored turn state counts the upkeep steps each
    // player has had (TurnState.upkeeps, for echo; 53 bytes, 94 once both have had one): 54,805 to 55,694 and 91,860 to 93,108
    // CR 103.8a (reaudit CR fixes 29): turn 1 has no draw step, so the game before has one step and its passes fewer
    // (476 bytes of the checkpoint's log; shorter counts in the events): 55,694 to 55,686 and 93,108 to 92,632
    // CR 208.4b, 608.2h (reaudit CR fixes 61): last known information of a creature whose power is modified keeps its base power
    // (ObjectSnapshot.basePower, 14 bytes each: 18 in the events, 10 in the checkpoint): 55,686 to 55,938 and 92,632 to 92,772
    @Test fun endTurnOnTheHeavyBoard() {
        val board = BenchBoard("heavy", BenchBoard.HEAVY)
        val game = board.game()
        val work = counted(game) { game.endTurn() }
        val at = game.read { d ->
            val s = d.model.engine
            fun who(p: PlayerId?) = when (p) { PlayerId(board.a) -> "Alice"; PlayerId(board.b) -> "Bob"; else -> "$p" }
            "turn ${s.turn.number} ${s.turn.step}, ${who(s.turn.active)}'s, priority ${who(s.priority.holder)}, decision ${s.pending?.decision?.kind}, " +
                "stack ${s.stack.size}"
        }
        assertEquals("turn 2 Upkeep, Bob's, priority null, decision OrderTriggers, stack 0", at, "where End turn stops")
        assertWork(Work(layers = 86, copies = 137, searches = 16, eventBytes = 55_938, checkpointBytes = 92_772), work)
    }

    // On the heavy board, Alice casts Storm Spark at Bob's Thornback Brute: she chooses its target; the device pays its
    // mana (the one payment there is) and makes the steps after it by itself, and the spell resolves
    @Test fun aCastWithATargetAndPayment() {
        val board = BenchBoard("heavy", BenchBoard.HEAVY, hand = listOf(BenchCard.SPARK to 1))
        val game = board.game()
        val a = PlayerId(board.a)
        val (spark, brute) = game.read { d ->
            val s = d.model.engine
            s.player(a).hand.first { s.obj(it)?.definition == BenchCard.SPARK.definition } to
                s.battlefield.first { s.obj(it)?.controller == PlayerId(board.b) && s.obj(it)?.definition == BenchCard.BRUTE.definition }
        }
        val work = counted(game) {
            game.act(Input.Cast(a, spark))
            while (true) {
                val answer = when (val d = game.read { it.model.engine.pending?.decision } ?: break) {
                    is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(brute))))
                    is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                    else -> error("unexpected $d")
                }
                game.act(answer)
            }
        }
        game.read { d ->
            val s = d.model.engine
            assertEquals(listOf("Storm Spark"), s.player(a).graveyard.map { s.obj(it)?.definition?.faces?.first()?.name }, "Storm Spark resolved")
            assertTrue(s.stack.isEmpty(), "the Stack is empty")
        }
        // Problem report WGEG3N (CR 700.13): the Spark at Bob's Brute is a crime, decided as it goes on the Stack from the controller
        // its target has then (layer 2): the layer runs for that view (747 to 749), and the
        // stored crime marker, 17 bytes in its event and in the checkpoint's log (26,754 to 26,771 and 172,631 to 172,648).
        // CR 106.3 (SNC fixes 4): each mana keeps its source as it was when it made the mana (ManaUnit.sourceThen, the cast's
        // CastFacts.manaSourcesThen), the Mountain's characteristics in its events and checkpoint (26,771 to 27,805, 172,648 to 173,551)
        // CR 201.2, 601.2i (AKH, "you've cast another spell named ... this game"): the count of spells cast this game is kept by the name each
        // was cast with, since a card asking may come into the game after the cast: ":Storm Spark" in its key, 12 bytes in its event and in
        // the checkpoint (27,805 to 27,817, 173,551 to 173,563)
        // CR 702.30a (reaudit CR fixes 17): the upkeep count in the checkpoint's turn states (TurnState.upkeeps, 6 of 53 bytes): 173,563 to 173,881
        // CR 103.8a (reaudit CR fixes 29): turn 1 has no draw step, so the game before has one step and its passes fewer:
        // 27,817 to 27,806 and 173,881 to 173,405
        // CR 608.2i (reaudit CR fixes 52): damage keeps what the creature it was dealt to was then (DamageDealt.recipientSeen, the Brute's controller and
        // characteristics), 612 bytes in its event and in the checkpoint's log: 27,806 to 28,418 and 173,405 to 174,017
        assertWork(Work(layers = 749, copies = 1_008, searches = 12, eventBytes = 28_418, checkpointBytes = 174_017), work)
    }

    // MassDeathTriggersScenariosTest's 30-creature board wipe: Alice with four Plains, a Ledger of Debts and 15 creatures,
    // Bob with 15; Alice casts the wipe and passes until its 30 death triggers have resolved
    @Test fun aBoardWipeOfThirtyCreatures() {
        val ledger = BenchCard("Ledger of Debts", "{1}{B}{B}", "Enchantment",
            "Whenever a creature dies, each opponent loses 1 life and you gain 1 life.")
        val wipe = BenchCard("Last Reckoning", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
        val plains = BenchCard("Plains", null, "Basic Land — Plains")
        val pup = BenchCard("Cinder Pup", "{R}", "Creature — Elemental Dog", "", "1", "1")
        val board = BenchBoard("wipe", listOf(plains to 4, ledger to 1, pup to 15), hand = listOf(wipe to 1), life = 40,
            other = listOf(pup to 15))
        val game = board.game()
        val a = PlayerId(board.a)
        val wipeId = game.read { d -> d.model.engine.player(a).hand.first { d.model.engine.obj(it)?.definition == wipe.definition } }
        val work = counted(game) {
            game.act(Input.Cast(a, wipeId))
            while (true) {
                val d = game.read { it.model.engine.pending?.decision } ?: break
                check(d is Decision.ManaPayment) { "unexpected $d" }
                game.act(Input.Answer(d.id, Answer.ManaPayment(d.suggestion)))
            }
            var passes = 0
            while (game.read { it.model.engine.stack.isNotEmpty() } && passes++ < 200) {
                check(game.shown?.status == GameDevice.Status.YourMove) { "status ${game.shown?.status}" }
                game.pass()
            }
        }
        game.read { d ->
            val s = d.model.engine
            assertTrue(s.stack.isEmpty(), "the Stack emptied")
            assertEquals(10, s.player(PlayerId(board.b)).life)
            assertEquals(70, s.player(a).life)
        }
        // CR 106.3 (SNC fixes 4): the four Plains' characteristics kept with their mana and in the wipe's cast facts
        // (ManaUnit.sourceThen, CastFacts.manaSourcesThen): 362,348 to 366,092 and 298,518 to 301,814
        // CR 201.2, 601.2i (AKH): the wipe counted by its name, ":Last Reckoning", 15 bytes: 366,092 to 366,107 and 301,814 to 301,829
        // CR 702.30a (reaudit CR fixes 17): the upkeep count in the checkpoint's turn states (TurnState.upkeeps, 6 of 53 bytes): 301,829 to 302,147
        // CR 103.8a (reaudit CR fixes 29): turn 1 has no draw step, so the game before has one step and its passes fewer:
        // 366,107 to 366,096 and 302,147 to 301,671
        assertWork(Work(layers = 599, copies = 728, searches = 67, eventBytes = 366_096, checkpointBytes = 301_671), work)
    }
}
