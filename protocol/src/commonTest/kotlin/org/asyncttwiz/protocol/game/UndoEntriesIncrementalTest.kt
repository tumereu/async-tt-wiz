package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.TurnAction
import arcanum.engine.input.Input
import arcanum.engine.state.CombatState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TurnState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * HIS-099, HIS-119, HIS-273..HIS-278: [UndoEntries.Incremental] (a player's entries worked out for the new events only, owner
 * rule: games reach 10k+ events) gives exactly what [UndoEntries.entriesOf] works out over the whole line from scratch, over
 * long generated histories with many combats and turn-based actions: as events come one by one, older history loaded in front,
 * undos, rewinds and branches, the player's own events on their way, entries far back; and the events it reads per new event
 * stay bounded however long the game.
 */
class UndoEntriesIncrementalTest {
    private val a = PlayerId("a")
    private val b = PlayerId("b")
    private val me = a
    private val all: Set<EntryStep> = setOf(EntryStep.Attackers, EntryStep.Blockers, EntryStep.Damage, EntryStep.Cleanup, EntryStep.Untap)

    // The device's judgments ([GameDevice.realInput], [GameDevice.undoPoint]), from the event alone
    private fun real(e: GameEvent): Boolean {
        if (e.author != me.value || e.assumed != null) return false
        val input = e.engine?.steps?.firstNotNullOfOrNull { it.input } ?: return e.table.isNotEmpty()
        return input !is Input.PassPriority || e.press == MainPress.EndTurn
    }
    private fun point(e: GameEvent): Boolean = real(e) || (e.author == me.value && e.press != null)

    private fun full(line: List<GameEvent>, awaited: EntryStep? = null) = UndoEntries.entriesOf(line, me, ::real, ::point, all, awaited)

    /** A list that counts the events read from it. */
    private class Counting(val inner: List<GameEvent>) : AbstractList<GameEvent>() {
        var reads = 0
        override val size: Int get() = inner.size
        override fun get(index: Int): GameEvent { reads++; return inner[index] }
    }

    /** Events of a two-player game, made up turn by turn: passes into each step (the player's own, their device's by their mode,
     * the other player's assumed), "To combat" and End turn presses, staging, declarations, first-strike and regular damage
     * divisions, cleanup discards, untap choices, and runs of other events between, some long. */
    private class Gen(seed: Int, private val prefix: String, firstTurn: Int = 1) {
        private val rnd = Random(seed)
        private val a = PlayerId("a")
        private val b = PlayerId("b")
        private var n = 0
        private var turn = TurnState(firstTurn, a, TurnStep.PrecombatMain)
        val out = ArrayList<GameEvent>()

        private fun add(author: PlayerId, input: Input?, changes: List<Change> = emptyList(), table: List<TableChange> = emptyList(),
            mode: ResponseMode? = null, press: MainPress? = null, assumedBy: PlayerId? = null) {
            val id = "$prefix${n++}"
            val engine = if (input == null && changes.isEmpty()) null else EnginePart(0, listOf(EngineStep(input, changes, assumedBy)))
            out += GameEvent(id, out.lastOrNull()?.id ?: "root", author.value, engine, table, mode, press)
        }

        private fun to(step: TurnStep, newTurn: Boolean = false): Change.Step {
            val after = if (newTurn) TurnState(turn.number + 1, if (turn.active == a) b else a, step) else turn.copy(step = step)
            return Change.Step(turn, after).also { turn = after }
        }

        private fun other(p: PlayerId) = if (p == a) b else a

        /** [p]'s answer to a decision of theirs that [continuation] belongs to. */
        private fun answer(p: PlayerId, continuation: Continuation, changes: List<Change> = emptyList()) {
            val id = DecisionId("$prefix-d$n")
            add(p, Input.Answer(id, Answer.YesNo(true)),
                listOf(Change.PendingSet(Pending(Decision.May(id, p, null, "x"), continuation), null)) + changes)
        }

        /** Events of no group: the other player's passes, staging and answers, the player's own other table events and passes,
         * their passes the other player assumed; now and then a long run of them. */
        private fun noise(max: Int) {
            val k = if (rnd.nextInt(150) == 0) 150 + rnd.nextInt(500) else rnd.nextInt(max + 1)
            repeat(k) {
                when (rnd.nextInt(6)) {
                    0 -> add(b, Input.PassPriority(b))
                    1 -> add(b, null, table = listOf(TableChange.AttackDraft(null, emptyList())))
                    2 -> add(a, null, table = listOf(TableChange.AttackDraft(null, emptyList()), TableChange.BlockDraft(null, emptyList())))
                    3 -> answer(b, Continuation.TurnBased(TurnAction.CombatDamage(false, attackers = emptyList())))
                    4 -> add(a, Input.PassPriority(a))
                    else -> add(b, Input.PassPriority(a), assumedBy = b)
                }
            }
        }

        /** Both players' passes, in either order, the last moving the game into [step]. */
        private fun into(step: TurnStep, newTurn: Boolean = false) {
            val p = turn.active
            val first = if (rnd.nextBoolean()) p else other(p)
            pass(first)
            pass(other(first), to(step, newTurn))
        }

        private fun pass(p: PlayerId, change: Change? = null, press: MainPress? = null) {
            val changes = listOfNotNull(change)
            when (rnd.nextInt(4)) {
                0 -> add(other(p), Input.PassPriority(p), changes, assumedBy = other(p))
                1 -> add(p, Input.PassPriority(p), changes, mode = ResponseMode.FullControl, press = press)
                else -> add(p, Input.PassPriority(p), changes, press = press)
            }
        }

        fun turn() {
            val p = turn.active
            if (rnd.nextInt(6) == 0) answer(p, Continuation.TurnBased(TurnAction.Untap()))
            into(TurnStep.Upkeep)
            noise(3)
            into(TurnStep.Draw)
            noise(3)
            into(TurnStep.PrecombatMain)
            noise(8)
            if (rnd.nextInt(5) < 4) combat(p)
            into(TurnStep.PostcombatMain)
            noise(6)
            if (p == a && rnd.nextInt(3) == 0) {
                // End turn: its first pass with the press, the rest made by the device
                add(a, Input.PassPriority(a), press = MainPress.EndTurn)
                add(b, Input.PassPriority(b), listOf(to(TurnStep.End)))
                add(a, Input.PassPriority(a))
                add(b, Input.PassPriority(b), listOf(to(TurnStep.Cleanup)))
            } else {
                into(TurnStep.End)
                noise(3)
                pass(p)
                pass(other(p), to(TurnStep.Cleanup))
            }
            if (rnd.nextInt(4) == 0) answer(p, Continuation.TurnBased(TurnAction.CleanupDiscard()))
            noise(2)
            add(other(p), Input.PassPriority(other(p)), listOf(to(TurnStep.Untap, newTurn = true)))
        }

        private fun combat(p: PlayerId) {
            val o = other(p)
            // To combat, or passes into beginning of combat and from it (in Control or not)
            if (rnd.nextBoolean()) add(p, Input.PassPriority(p), listOf(to(TurnStep.BeginningOfCombat)), press = MainPress.ToCombat)
            else into(TurnStep.BeginningOfCombat)
            noise(2)
            into(TurnStep.DeclareAttackers)
            repeat(rnd.nextInt(4)) { add(p, null, table = listOf(TableChange.AttackDraft(null, emptyList()))); noise(1) }
            add(p, Input.DeclareAttackers(p, emptyList()))
            if (rnd.nextInt(4) == 0) answer(p, Continuation.Event(emptyList(), planned = arcanum.engine.action.PlannedEvent.DeclareAttackers(emptyList(), p)))
            noise(3)
            into(TurnStep.DeclareBlockers)
            repeat(rnd.nextInt(4)) { add(o, null, table = listOf(TableChange.BlockDraft(null, emptyList()))); noise(1) }
            add(o, Input.DeclareBlockers(o, emptyList()))
            noise(3)
            into(TurnStep.CombatDamage)
            if (rnd.nextInt(3) == 0) {
                // First strike: a division, then the passes on to the regular damage step (CR 510.4), another division
                answer(p, Continuation.TurnBased(TurnAction.CombatDamage(true, attackers = emptyList())))
                pass(p)
                add(o, Input.PassPriority(o), listOf(Change.Combat(CombatState(firstStrikeStep = true), CombatState(firstStrikeStep = false))))
                answer(p, Continuation.TurnBased(TurnAction.CombatDamage(false, attackers = emptyList())))
            } else if (rnd.nextBoolean()) answer(p, Continuation.TurnBased(TurnAction.CombatDamage(false, attackers = emptyList())))
            noise(2)
            into(TurnStep.EndOfCombat)
        }

        fun events(count: Int): List<GameEvent> {
            while (out.size < count) turn()
            return out.subList(0, count).toList()
        }
    }

    private fun awaitedAt(rnd: Random): EntryStep? = if (rnd.nextInt(5) == 0) all.toList()[rnd.nextInt(all.size)] else null

    // HIS-119, HIS-273..HIS-278: as each event comes, the same entries as worked out from scratch
    @Test
    fun eachNewEventGivesTheEntriesFromScratch() {
        val line = Gen(1, "e").events(4000)
        val kept = UndoEntries.Incremental()
        val rnd = Random(7)
        var seen = 0
        for (size in 1..line.size) {
            val prefix = line.subList(0, size)
            val awaited = awaitedAt(rnd)
            val got = kept.of(prefix, me, ::real, ::point, all, awaited)
            assertEquals(full(prefix, awaited), got, "after event ${size - 1}")
            seen = got.size
        }
        assertTrue(seen > 40, "the history has many entries ($seen)")
        assertTrue(full(line).values.toSet() == all, "every kind of entry is there: ${full(line).values.toSet()}")
    }

    // HIS-119 (owner rule: games reach 10k+ events): the events read for each new event stay bounded however long the game
    @Test
    fun theWorkPerNewEventIsBounded() {
        val line = Gen(2, "e").events(15_000)
        val kept = UndoEntries.Incremental()
        val rnd = Random(3)
        var most = 0
        for (size in 1..line.size) {
            val view = Counting(line.subList(0, size))
            val awaited = awaitedAt(rnd)
            val got = kept.of(view, me, ::real, ::point, all, awaited)
            if (size > 4 * UndoEntries.STABLE) most = maxOf(most, view.reads)
            if (size % 500 == 0 || size == line.size) assertEquals(full(line.subList(0, size), awaited), got, "after event ${size - 1}")
        }
        assertTrue(most < 5 * UndoEntries.STABLE, "at most ${5 * UndoEntries.STABLE} events read for a new event (of ${line.size}), read $most")
    }

    // HIS-005, HIS-099: older history loaded in front: the entries of the whole line, its older part worked out once
    @Test
    fun olderHistoryLoadedInFront() {
        for (seed in 1..6) {
            val line = Gen(10 + seed, "e").events(9000)
            val kept = UndoEntries.Incremental()
            val rnd = Random(seed)
            var start = line.size - 1500
            var end = line.size - 300
            val first = line.subList(start, end)
            assertEquals(full(first), kept.of(first, me, ::real, ::point, all, null))
            while (start > 0) {
                // A page loaded (a small one at times, its edge anywhere in a combat), and new events at the end now and then
                val was = start
                start = maxOf(0, start - if (rnd.nextBoolean()) 1 + rnd.nextInt(40) else 300 + rnd.nextInt(1500))
                if (rnd.nextBoolean()) end = minOf(line.size, end + rnd.nextInt(30))
                val shown = Counting(line.subList(start, end))
                val awaited = awaitedAt(rnd)
                assertEquals(full(shown.inner, awaited), kept.of(shown, me, ::real, ::point, all, awaited), "seed $seed, from $start to $end")
                // The page's events and those near the ends read, not the whole line
                assertTrue(shown.reads < 3 * (was - start) + 8 * UndoEntries.STABLE, "${shown.reads} events read for a page of ${was - start}")
            }
        }
    }

    // HIS-099, HIS-273..HIS-278: undos and rewinds (the head moves back), branches (the line changes after a point), the
    // player's own events on their way dropped or confirmed: the entries are always those of the line now
    @Test
    fun undosRewindsAndBranches() {
        for (seed in 1..8) {
            val rnd = Random(100 + seed)
            val main = Gen(20 + seed, "m").events(6000)
            var line: List<GameEvent> = main.subList(0, 1000)
            var branches = 0
            val kept = UndoEntries.Incremental()
            repeat(120) { round ->
                line = when (rnd.nextInt(5)) {
                    // New events, a few or a burst (a reconnect)
                    0, 1 -> {
                        val more = if (rnd.nextInt(6) == 0) 200 + rnd.nextInt(1500) else 1 + rnd.nextInt(20)
                        val from = line.last()
                        val tail = if (from.id.startsWith("m")) main.subList(main.indexOf(from) + 1, minOf(main.size, main.indexOf(from) + 1 + more))
                            else Gen(seed * 1000 + round, "b$round-", 500).events(more)
                        line + tail
                    }
                    // Undo or rewind: the head back a little or far (past entries more than 800 back)
                    2 -> line.subList(0, maxOf(1, line.size - listOf(1, 3, 20, 300, 700, 900, 1700, 2600)[rnd.nextInt(8)]))
                    // A branch: back, then a different line (the player's events on their way, rejected and made again)
                    else -> {
                        val back = maxOf(1, line.size - listOf(1, 2, 10, 120, 850, 2000)[rnd.nextInt(6)])
                        branches++
                        line.subList(0, back) + Gen(seed * 1000 + round, "b$round-", 400 + round).events(1 + rnd.nextInt(900))
                    }
                }
                val awaited = awaitedAt(rnd)
                assertEquals(full(line, awaited), kept.of(line, me, ::real, ::point, all, awaited), "seed $seed, round $round, ${line.size} events")
            }
            assertTrue(branches > 10)
        }
    }

    // HIS-099, HIS-119, HIS-273: the player's own events on their way (shown at the end of the line): confirmed as they are,
    // or dropped and made again after a lost race, with the state awaiting their action or not
    @Test
    fun ownEventsOnTheirWay() {
        val rnd = Random(5)
        val main = Gen(30, "m").events(8000)
        val kept = UndoEntries.Incremental()
        var confirmed = 1000
        var round = 0
        while (confirmed < 7000) {
            val waiting = main.subList(confirmed, confirmed + 1 + rnd.nextInt(8))
            val shown = main.subList(0, confirmed) + waiting
            val awaited = awaitedAt(rnd)
            assertEquals(full(shown, awaited), kept.of(shown, me, ::real, ::point, all, awaited), "$confirmed confirmed, ${waiting.size} on their way")
            if (rnd.nextInt(3) == 0) {
                // Dropped: the other player's events came first; the player's made again on them, new events
                val theirs = Gen(round, "t$round-", 700).events(1 + rnd.nextInt(5))
                val again = waiting.mapIndexed { i, e -> e.copy(id = "r$round-$i") }
                val after = main.subList(0, confirmed) + theirs + again
                assertEquals(full(after, awaited), kept.of(after, me, ::real, ::point, all, awaited), "round $round: made again")
                // Back on the main line (the test's line goes on from it)
                assertEquals(full(shown, null), kept.of(shown, me, ::real, ::point, all, null))
            }
            confirmed += waiting.size
            round++
        }
    }

    // HIS-274, HIS-099: an entry more than 800 events back stays while its declaration does, and goes when an undo takes the
    // declaration back (the pass alone is no entry), back again when the declaration is made again
    @Test
    fun anEntryFarBackGoesWithItsDeclaration() {
        val events = ArrayList<GameEvent>()
        fun add(e: GameEvent) { events += e }
        var n = 0
        fun ev(author: PlayerId, input: Input?, table: List<TableChange> = emptyList(), changes: List<Change> = emptyList()) =
            GameEvent("x${n++}", events.lastOrNull()?.id ?: "root", author.value,
                if (input == null && changes.isEmpty()) null else EnginePart(0, listOf(EngineStep(input, changes))), table)
        repeat(50) { add(ev(b, Input.PassPriority(b))) }
        val t = TurnState(3, b, TurnStep.DeclareAttackers)
        val entry = ev(a, Input.PassPriority(a), changes = listOf(Change.Step(t, t.copy(step = TurnStep.DeclareBlockers))))
        add(entry)
        repeat(250) { add(ev(b, Input.PassPriority(b))) }
        val staging = events.size
        repeat(3) { add(ev(a, null, listOf(TableChange.BlockDraft(null, emptyList())))) }
        add(ev(a, Input.DeclareBlockers(a, emptyList())))
        val declared = events.size
        repeat(600) { add(ev(b, Input.PassPriority(b))) }
        val kept = UndoEntries.Incremental()
        for (size in 1..events.size) kept.of(events.subList(0, size), me, ::real, ::point, all, null)
        assertEquals(mapOf(entry.id to EntryStep.Blockers), kept.of(events, me, ::real, ::point, all, null), "more than 800 back")
        // Undo to before the declaration, the staging kept: the entry stays (more staging may follow)
        val undone = events.subList(0, declared - 1)
        assertEquals(full(undone), kept.of(undone, me, ::real, ::point, all, null))
        assertEquals(mapOf(entry.id to EntryStep.Blockers), kept.of(undone, me, ::real, ::point, all, null))
        // Undo to before the staging: the pass alone is no entry, unless the state awaits the blocks
        val before = events.subList(0, staging)
        assertEquals(emptyMap(), kept.of(before, me, ::real, ::point, all, null))
        assertEquals(mapOf(entry.id to EntryStep.Blockers), kept.of(before, me, ::real, ::point, all, EntryStep.Blockers))
        // The other player's events then, and the blocks after all
        val later = ArrayList(before).apply { repeat(100) { add(ev(b, Input.PassPriority(b))) } }
        assertEquals(emptyMap(), kept.of(later, me, ::real, ::point, all, null))
        later += ev(a, Input.DeclareBlockers(a, emptyList()))
        // The pass is more than 300 events before them: still found (the search looks back 400)
        assertEquals(mapOf(entry.id to EntryStep.Blockers), kept.of(later, me, ::real, ::point, all, null))
        assertEquals(full(later), kept.of(later, me, ::real, ::point, all, null))
    }

    // HIS-273 (fault SGR8DR: "undo midway without an entry" when the entry lay before the device's loaded events): a search that
    // reaches the first event it is given finds nothing without a fault (the entry may lie before them); a long run of the other
    // player's events with nothing of the player's is still one
    @Test
    fun theStartOfTheEventsHeldIsNoFault() {
        var n = 0
        fun ev(author: PlayerId, input: Input?, table: List<TableChange> = emptyList()) = GameEvent("y${n++}", "p", author.value,
            input?.let { EnginePart(0, listOf(EngineStep(it, emptyList()))) }, table)
        val held = List(20) { ev(b, Input.PassPriority(b)) } + List(2) { ev(a, null, listOf(TableChange.BlockDraft(null, emptyList()))) }
        val atStart = assertIs<UndoEntries.Found.None>(UndoEntries.entry(held, 20, EntryStep.Blockers, me, ::point))
        assertFalse(atStart.fault, atStart.why)
        val long = List(500) { ev(b, Input.PassPriority(b)) } + List(2) { ev(a, null, listOf(TableChange.BlockDraft(null, emptyList()))) }
        val far = assertIs<UndoEntries.Found.None>(UndoEntries.entry(long, 500, EntryStep.Blockers, me, ::point))
        assertTrue(far.fault, far.why)
    }
}
