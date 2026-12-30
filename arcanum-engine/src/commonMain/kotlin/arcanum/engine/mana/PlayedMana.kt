package arcanum.engine.mana

import arcanum.api.ManaCost
import arcanum.api.Zone
import arcanum.engine.action.Act
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Payment
import arcanum.engine.casting.Snapshot
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId

// ogw fix 14
/**
 * Mana abilities activated for a payment one after the other by really playing them, each on a copy of the game (CR 601.2g, 605.3a): for boards where a triggered mana ability does more, or
 * triggers less, than the payment's search reads from its text ([Mana.Source.played], CR 605.1b, 605.4a), whatever that is. Every choice such an ability asks [player] is tried.
 */
internal class PlayedMana(
    start: Snapshot, private val player: PlayerId, private val steps: Steps,
    /** Objects told apart from others just like them: those a payment names. */
    named: Set<ObjectId>,
    /** The pool mana that may be spent. */
    funds: List<Int> = start.state.player(player).manaPool.indices.toList(),
    /** The label of the ability whose activation is paid for, where [start] doesn't have it on the Stack (CR 702.177b). */
    private val begun: arcanum.api.AbilityLabel? = null,
    /** The ways to pay a mana ability's own cost, which takes mana as the spending says, from the pool of a board (its indices, among those of the funds). */
    private val ways: (Board, ManaCost, Mana.Spending) -> List<List<Int>>,
) {
    /** The activations a payment's boards may take together. */
    class Steps(var left: Int = MOST)

    /** The [use] activated, as it was given, and the pool mana its own cost took. */
    class Step(val use: ManaUse.Ability, val spent: List<Int>)

    /** The game once [uses] have been activated in that order, what they chose said in them; [funds]: the pool mana the payment may spend by then, each with its place in the pool as the payment
     * began ([from], null: made since); [spent]: the places of what is gone by then; [path]: the uses as they were given. */
    class Board(val snap: Snapshot, val uses: List<ManaUse.Ability>, val path: List<Step>, val funds: List<Int>, val from: List<Int?>, val spent: Set<Int>, val key: Any,
        /** The board it was played on; null for the first. */
        val before: Board? = null) {
        internal val next = mutableMapOf<ManaUse.Ability, List<Board>>()
    }

    /** Something that could decide the payment wasn't tried: not finding one proves nothing. */
    var unsure = false
        private set

    private val prefs = start.prefs
    private val began = start.state
    /** The objects of the start by what they are: those just alike, which nothing else tells apart, are one kind. */
    private val kinds: Map<ObjectId, Any> = run {
        val said = listOf(began.effects.values, began.delayedTriggers.values, began.stackItems.values, began.combat, began.statuses, began.triggered,
            began.objects.values.map { listOf(it.attachedTo, it.linked, it.statuses) }).toString()
        began.battlefield.associateWith { id -> if (id in named || id.toString() in said) id else listOf(plain(began.objOrThrow(id)), start.view[id]?.summoningSick, Mana.manaAbilities(start, id).map { Legality.manaUsesLeft(start, id, it) }) }
    }
    private val known = mutableMapOf<Any, Board>()

    val root = Board(start, emptyList(), emptyList(), funds, funds, emptySet(), keyOf(began, funds))

    /** [o] but for what tells it from one just alike without a difference to a payment: since when it is there, and how often it was used in earlier turns. */
    private fun plain(o: GameObject): Any = o.copy(id = ObjectId.Card(NOBODY, 0), timestamp = 0, controlSince = o.controlSince?.copy(turn = 0, upkeeps = null),
        uses = if (o.uses.activations.isEmpty()) o.uses else o.uses.copy(activations = o.uses.activations.filter { it.turn == began.turn.number }))

    /** What tells the game in [state] from the others a payment may come to: not which of several alike was used, nor in which order, where that is all the difference. */
    fun keyOf(state: GameState, funds: List<Int>): Any {
        val changed = mutableListOf<Pair<Any?, Any?>>()
        state.objects.forEach { (id, o) -> began.objects[id].let { was -> if (was !== o && was != o) changed += (if (was == null) null else kinds[id] ?: id) to plain(o) } }
        began.objects.keys.forEach { id -> if (id !in state.objects) changed += (kinds[id] ?: id) to null }
        val pool = state.player(player).manaPool.withIndex().map { (i, u) -> (if (u.restriction == null) u.copy(source = null, sourceThen = null) else u) to (i in funds) }
        return listOf(changed.counts(), pool.counts(), state.players.map { it.copy(manaPool = emptyList(), library = emptyList(), hand = emptyList(), graveyard = emptyList()) }, state.effects.values.toList(),
            state.delayedTriggers.keys.toList(), state.statuses, state.triggered.size, state.log.size)
    }

    private fun <T> List<T>.counts(): Map<T, Int> = groupingBy { it }.eachCount()

    /** What may come of activating [use] on [board]; none when it can't be. */
    fun after(board: Board, use: ManaUse.Ability): List<Board> = board.next.getOrPut(use) {
        val found = mutableListOf<Board>()
        play(board, use, use, emptyList(), found)
        found.distinctBy { it.key }
    }

    private fun play(board: Board, given: ManaUse.Ability, use: ManaUse.Ability, answers: List<Answer>, into: MutableList<Board>) {
        var way = 0
        var most = 1
        while (way < most) {
            if (steps.left-- <= 0) { unsure = true; return }
            val recorder = Recorder(board.snap.state.deepCopy(), board.snap.view, prefs).also { it.trial = true }
            var spent = emptyList<Int>()
            try {
                val funds = Payment.playForMana(Act(recorder, Asker(answers, "played")).also { it.underway = 1 }, player, use, board.funds, begun) { owns, spending ->
                    val all = owns.flatMap { ways(board, it, spending) }.let { if (owns.size == 1) it else it.distinct() }
                    most = maxOf(most, all.size)
                    all.getOrNull(way)?.also { spent = it }
                }
                into += made(board, given, use, spent, recorder.state, funds)
            } catch (e: IllegalArgumentException) {
                // it can't be activated or paid for this way
            } catch (need: NeedDecision) {
                asked(board, given, use, answers, need.decision, recorder, into)
            }
            way++
        }
    }

    private fun made(board: Board, given: ManaUse.Ability, use: ManaUse.Ability, spent: List<Int>, state: GameState, funds: List<Int>): Board {
        val pool = board.snap.state.player(player).manaPool
        val left = pool.filterIndexed { i, _ -> i !in spent }
        // a triggered ability had some of the pool paid: which of it isn't told apart
        val same = state.player(player).manaPool.take(left.size) == left
        val from = if (same) board.funds.zip(board.from).filter { it.first !in spent }.map { it.second }.let { of -> List(funds.size) { of.getOrNull(it) } } else List(funds.size) { null }
        val gone = board.spent + board.funds.zip(board.from).filter { !same || it.first in spent }.mapNotNull { it.second }
        val key = keyOf(state, funds)
        return known.getOrPut(key) { Board(Snapshot(state, prefs, trial = true), board.uses + use, board.path + Step(given, spent), funds, from, gone, key, board) }
    }

    /** [decision], asked as [use] is played after [answers], answered each way it can be. */
    private fun asked(board: Board, given: ManaUse.Ability, use: ManaUse.Ability, answers: List<Answer>, decision: Decision, recorder: Recorder, into: MutableList<Board>) {
        fun go(answer: Answer) = play(board, given, use, answers + answer, into)
        if (answers.size + use.triggered.size - given.triggered.size >= MAX_ASKED) { unsure = true; return }
        when (decision) {
            is Decision.May -> (if (decision.payable) listOf(true, false) else listOf(false)).forEach { go(Answer.YesNo(it)) }
            is Decision.ChooseReplacement -> decision.options.forEach { go(Answer.Replacement(it.index)) }
            is Decision.ChoosePlayer -> decision.options.forEach { go(Answer.Player(it)) }
            // CR 605.4a: a colour a triggered mana ability asks is said with the activation
            is Decision.ChooseColor -> (decision.among + if (decision.colorless) listOf(null) else emptyList()).forEach { play(board, given, use.triggering(it), answers, into) }
            is Decision.ChooseColors -> decision.among.forEach { play(board, given, use.triggering(it), answers, into) }
            is Decision.ChooseObjects -> if (decision.min > 1 || decision.total != null) {
                unsure = true
                go(Answer.Objects(decision.options.take(decision.min)))
            } else {
                // one of those alike stands for the others; what was used up by then before what wasn't
                val each = decision.options.sortedBy { recorder.state.obj(it)?.tapped != true }.distinctBy { id -> kinds[id]?.takeIf { it !is ObjectId }?.let { it to recorder.state.obj(id)?.tapped } ?: id }
                if (each.size > MAX_OBJECTS || (decision.max ?: decision.options.size) > 1) unsure = true
                each.take(MAX_OBJECTS).forEach { go(Answer.Objects(listOf(it))) }
                if (decision.min == 0) go(Answer.Objects(emptyList()))
            }
            is Decision.ManaPayment -> {
                val mana = Mana.Spending(Snapshot(recorder.state, prefs, trial = true), player, null, xCost = decision.xCost, colorlessCost = arcanum.api.ManaSymbol.Colorless in decision.cost.symbols).pool()
                val paid = if (decision.player == player) Mana.assignments(Mana.needs(decision.cost), mana, stopped = { unsure = true }) else emptyList()
                paid.forEach { of -> go(Answer.ManaPayment(of.map { mana[it].use })) }
                // with other mana abilities: they could have been activated before, but for what is made only now
                if (paid.isEmpty()) { unsure = true; if (decision.suggestion.isNotEmpty()) go(Answer.ManaPayment(decision.suggestion)) }
            }
            else -> unsure = true
        }
    }

    /** The first board, trying the uses [choices] gives in its order, of which [pays] is true; null when there is none, or none was found ([unsure]). */
    fun search(choices: (Board) -> List<ManaUse.Ability>, pays: (Board) -> Boolean): Board? {
        val seen = mutableSetOf<Any>()
        fun go(board: Board): Board? {
            if (!seen.add(board.key)) return null
            if (pays(board)) return board
            for (use in choices(board)) for (next in after(board, use)) {
                go(next)?.let { return it }
                if (steps.left <= 0) { unsure = true; return null }
            }
            return null
        }
        return go(root)
    }

    /** The first board of which [pays] is true once all of [uses] have been activated, the orders nearest to theirs first, or only [inOrder]. */
    fun all(uses: List<ManaUse.Ability>, inOrder: Boolean = false, pays: (Board) -> Boolean): Board? {
        fun left(board: Board): List<ManaUse.Ability> = uses.toMutableList().also { of -> board.path.forEach { of.remove(it.use) } }
        return search({ board -> left(board).let { if (inOrder) it.take(1) else it.distinct() } }) { left(it).isEmpty() && pays(it) }
    }

    /** Whether every one of [ids] that [board]'s game began with is still where it was, and one that was untapped still is. */
    fun kept(board: Board, ids: Set<ObjectId>, untapped: Boolean = false): Boolean = ids.all { id ->
        val was = began.obj(id) ?: return@all true
        val now = board.snap.state.obj(id) ?: return@all false
        now.zone == was.zone && (!untapped || was.zone != Zone.Battlefield || was.tapped || !now.tapped)
    }

    private companion object {
        /** Playing one activation counts as ten of a search's 3000 steps. */
        const val MOST = 300
        /** The most choices followed for one activation. */
        const val MAX_ASKED = 6
        /** The most objects one choice is tried with. */
        const val MAX_OBJECTS = 8
        val NOBODY = arcanum.engine.state.CardId("")
    }
}
