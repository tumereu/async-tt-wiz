package org.asyncttwiz.protocol

import kotlin.test.*

/** DRF-333 (owner, 2026-11-30): what "Your picks" of a kept draft shows, made from the pod's draft state. */
class DraftReviewTest {
    private val players = listOf("ann", "bob", "cat")
    private val seed = RandomV1.encodeSeed(ByteArray(32) { it.toByte() })
    private fun cube(size: Int) = List(size) { DraftCubeEntry("card-" + it.toString().padStart(3, '0'), 1) }
    private fun move(state: LimitedDraftState, player: String, action: LimitedAction, card: String? = null, packId: String? = null,
        pile: Int? = null, turn: Int = state.turn, table: Int = 0): LimitedDraftState =
        assertNotNull(LimitedEngine.act(state, LimitedMove(player, action, turn, card, packId, pile, table)).state)
    private fun current(state: LimitedDraftState) = state.queues.entries.first { it.value.isNotEmpty() }.key

    // DRF-335: each Rochester pick shows the pack as it was at your turn: the cards still in it, the one you took marked
    @Test fun rochesterPicksShowThePackLeftAtYourTurn() {
        var state = LimitedEngine.startFromCube(players.take(2), cube(20), DraftSettings.rochester().copy(packsPerPlayer = 1, cardsPerPack = 5), seed)
        val ann = state.seating[0]
        while (!state.finished) {
            val player = current(state)
            val pack = state.packs.first { it.id == state.queues.getValue(player).first() }
            state = move(state, player, LimitedAction.TAKE_CARD, pack.cards.first { it !in pack.picked }, pack.id, turn = pack.picked.size)
        }
        val review = DraftReview.limited(state, ann).map { it as DraftReviewPick.Rochester }
        // Two packs of five in snake order: ann picks 1st, 4th and 5th in her own pack, 2nd and 3rd in the other
        assertEquals(5, review.size)
        val own = state.packs.first { it.opener == ann }
        val first = review.first { it.pack == own.number && it.pick == 1 }
        assertEquals(own.cards, first.cards.map { it.id })
        assertEquals(own.picked[0], first.kept)
        val last = review.first { it.pack == own.number && it.pick == 4 }
        assertEquals(own.picked.drop(3), last.cards.map { it.id })
        assertEquals(own.picked[3], last.kept)
        val other = state.packs.first { it.opener != ann }
        val second = review.first { it.pack == other.number && it.pick == 2 }
        assertEquals(other.cards - other.picked[0], second.cards.map { it.id })
    }

    // DRF-338: each Rotisserie pick names its place in the whole draft and how many picks came before; the pool is the whole board
    @Test fun rotisseriePicksCountThePicksBeforeThem() {
        var state = LimitedEngine.startFromCube(players.take(2), cube(30), DraftSettings.rotisserie().copy(cardsPerPlayer = 5), seed)
        val (ann, bob) = state.seating
        while (!state.finished) {
            val taken = state.log.flatMap { it.cards }.toSet()
            state = move(state, current(state), LimitedAction.TAKE_CARD, state.board.first { it !in taken })
        }
        val review = DraftReview.limited(state, bob).map { it as DraftReviewPick.Rotisserie }
        // Snake: ann, bob, bob, ann, ann, bob, bob, ann, ann, bob
        assertEquals(listOf(2, 3, 6, 7, 10), review.map { it.pick })
        assertEquals(listOf(1, 2, 5, 6, 9), review.map { it.before })
        assertEquals(review.map { state.log[it.before].cards.single() }, review.map { it.card.id })
        assertEquals(state.board, DraftReview.pool(state).map { it.id })
        assertEquals(listOf(1, 4, 5, 8, 9), DraftReview.limited(state, ann).map { (it as DraftReviewPick.Rotisserie).pick })
    }

    // DRF-336: each Winchester pick shows every pile as it was then, the one taken marked, and its table
    @Test fun winchesterPicksShowEveryPileAtTheTake() {
        var state = LimitedEngine.startFromCube(players.take(2), cube(30), DraftSettings.winchester().copy(packsPerPlayer = 1, cardsPerPack = 6), seed)
        val ann = state.seating[0]
        val seen = mutableListOf<List<List<String>>>()
        while (!state.finished) {
            val player = current(state)
            if (player == ann) seen += state.piles
            val pile = state.piles.indexOfLast { it.isNotEmpty() }
            state = move(state, player, LimitedAction.TAKE_PILE, pile = pile)
        }
        val review = DraftReview.limited(state, ann).map { it as DraftReviewPick.Winchester }
        assertEquals(seen.size, review.size)
        assertEquals((1..seen.size).toList(), review.map { it.pick })
        assertEquals(seen, review.map { pick -> pick.piles.map { pile -> pile.cards.map { it.id } } })
        assertTrue(review.all { pick -> pick.piles.count { it.taken } == 1 && pick.piles.single { it.taken }.cards == pick.piles.last { it.cards.isNotEmpty() }.cards })
        assertTrue(review.all { it.table == 0 })
    }

    // DRF-337: each Winston pick shows the piles you looked at in that turn, as you saw them, the taken one marked, or the card you
    // drew from the stack after passing them all
    @Test fun winstonPicksShowThePilesYouLookedAt() {
        var state = LimitedEngine.startFromCube(players.take(2), cube(20), DraftSettings.winston().copy(packsPerPlayer = 1, cardsPerPack = 10), seed)
        val (x, y) = state.seating
        val pile0 = state.piles[0]
        state = move(state, x, LimitedAction.PASS_PILE, pile = 0)
        val pile1 = state.piles[1]
        state = move(state, x, LimitedAction.TAKE_PILE, pile = 1)
        val looked = (0..2).map { pile -> state.piles[pile].also { state = move(state, y, LimitedAction.PASS_PILE, pile = pile) } }
        val drawn = state.pools.getValue(y).single()
        val first = DraftReview.limited(state, x).single() as DraftReviewPick.Winston
        assertEquals(DraftReviewPick.Winston(1, 0, listOf(DraftReviewPile(0, pile0.map(::copy)), DraftReviewPile(1, pile1.map(::copy), taken = true))), first)
        val blind = DraftReview.limited(state, y).single() as DraftReviewPick.Winston
        assertEquals(DraftReviewPick.Winston(1, 0, looked.mapIndexed { pile, cards -> DraftReviewPile(pile, cards.map(::copy)) }, copy(drawn)), blind)
        // The next turn looks afresh
        assertEquals(emptyList(), state.looked)
    }

    private fun copy(id: String) = DraftCopy(id, id.substringBefore(":copy:"))

    // DRF-334: each Grid pick shows the grid as it was when you picked: the lines taken before you with their pickers, your line
    // with you, the cards taken after you untaken
    @Test fun gridPicksShowTheBoardAsItWasAtYourPick() {
        var state = GridEngine.start(players.take(2), cube(60), DraftSettings.grid().copy(grids = 2), seed)
        val picks = mutableListOf<GridPick>()
        while (!state.finished) {
            val (player, queue) = state.queues.entries.first { it.value.isNotEmpty() }
            val grid = state.grids.single { it.id == queue.first() }
            val line = GridLineType.entries.flatMap { type -> (0..2).map { GridLine(type, it) } }
                .first { line -> line.positions().any { grid.positions[it] != null } }
            picks += GridPick(player, grid.id, line)
            state = assertNotNull(GridEngine.pick(state, GridPick(player, grid.id, line)).state)
        }
        val ann = state.seating[0]
        val review = DraftReview.grid(state, ann).map { it as DraftReviewPick.Grid }
        assertEquals(picks.count { it.player == ann }, review.size)
        val copies = state.copies.associateBy { it.id }
        for (pick in review) {
            val grid = state.grids.single { it.number == pick.number }
            val log = state.log.filter { it.gridId == grid.id }
            val mine = log.indexOfFirst { it.player == ann }
            assertEquals(log.take(mine + 1).map { it.player to it.line }, pick.picks.map { it.player to it.line })
            // Taken before you or by you: with the picker; taken after you: untaken, in place
            for ((index, entry) in log.withIndex()) {
                val positions = entry.line!!.positions().filter { position -> pick.slots[position].copy?.id in entry.kept }
                assertEquals(entry.kept.size, positions.size)
                for (position in positions) assertEquals(if (index <= mine) entry.player else null, pick.slots[position].pickedBy)
            }
            assertEquals(9, pick.slots.count { it.copy != null })
            assertTrue(pick.slots.all { it.copy == null || copies.getValue(it.copy!!.id) == it.copy })
        }
    }
}
