package arcanum.engine.mana

import arcanum.api.Ability
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Value
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.action.NeedDecision
import arcanum.engine.casting.Snapshot
import arcanum.engine.change.Changes
import arcanum.engine.change.DamageDealt
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.query.Evaluator
import arcanum.engine.query.ViewBoard
import arcanum.engine.state.EffectId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

/**
 * What [player]'s life total becomes of the life they gain, lose and pay and the damage they are dealt while they pay (CR 119.3, 119.4, 120.3), as effects now change it: none where they can't
 * gain or lose any (CR 119.7, 119.8), more, less or something else where a replacement or prevention applies (CR 119.10, 614.1a, 615.1), each tried on a copy of the game. Where the player
 * chooses among several of those (CR 616.1), each order that leaves something else of the effects, and of the others the one that leaves them the most life.
 */
internal class LifeTotals(private val snap: Snapshot, private val player: PlayerId) {
    private val events = snap.view.game.rules.mapNotNull { (it.mechanic as? Mechanic.Replacement) }.filter(::aboutLife)
    private val mechanics = snap.view.players[player]?.mechanics.orEmpty().map { it.mechanic }

    /** They can't pay life: they can't lose any (CR 119.8). */
    val cantPay: Boolean = Mechanic.CantLoseLife in mechanics

    /** Life they lose may be more or less than what they pay or an effect says. */
    val lossChanged: Boolean = cantPay || events.any { it.event !is EventPattern.GainLife }

    // ogw fix 11
    /** Damage may be prevented or replaced (CR 614.1a, 615.1): an effect of either, a shield too (CR 615.7), or a player's protection (CR 702.16e). */
    private val damageChanged: Boolean = snap.view.game.rules.any { aboutDamage(it.mechanic) } || snap.state.effects.values.any { e -> e.mechanics.any(::aboutDamage) } ||
        mechanics.any { it is Mechanic.Protection }

    /** What comes of a gain, a loss or damage may depend on the life they have ("while you have 5 or less life"). */
    val varies: Boolean by lazy {
        val rules = snap.view.game.rules.map { it.mechanic }.filter { aboutDamage(it) || aboutLife(it) } + snap.state.effects.values.flatMap { e -> e.mechanics.filter(::aboutDamage) }
        rules.any { m -> m is Mechanic.Replacement && (m.condition != null || m.event is EventPattern.LifeTotalReduced) || LifeAmount.readsLife(m) } || snap.view.objects.values.any { o ->
            o.characteristics?.abilities.orEmpty().any { inst -> (inst.ability as? Ability.Static)?.let { it.condition != null && it.mechanics.any { m -> aboutLife(m) || aboutDamage(m) } } == true }
        }
    }

    /** A gain or loss isn't just the amount it says. */
    val changed: Boolean by lazy { events.isNotEmpty() || Mechanic.CantGainLife in mechanics || lossChanged || varies }

    private val keywords = mutableMapOf<ObjectId, Boolean>()

    /** The damage [s] deals them may take more or less life than it says: what changes damage or the loss of life it is (CR 120.3a), or its source's infect or lifelink (CR 120.3b, f). */
    fun hitsChanged(s: Mana.Source): Boolean = s.hits.isNotEmpty() && (damageChanged || lossChanged || keywords.getOrPut(s.id) {
        snap.view[s.id]?.characteristics?.let { it.hasKeyword(Keyword.Infect) || it.hasKeyword(Keyword.Lifelink) } == true
    })

    /** A question only a rarer effect asks was met: what comes of it isn't known for certain. */
    var unsure = false
        private set

    /** The game as the effects on life and damage are at some point of a payment, but for their life; one of each that is alike ([alike]). */
    class Board(val snap: Snapshot)

    /** Their life at some point of a payment ([total]), with the effects as they are by then: a shield used up is gone (CR 615.7). */
    data class Life(val total: Int, val board: Board)

    private val boards = mutableListOf(Board(snap))

    /** As it is now. */
    val now: Life = Life(snap.state.player(player).life, boards.first())

    private enum class Kind { Gain, Lose, Pay, Hit }

    private data class Asked(val board: Board, val kind: Kind, val n: Int, val source: ObjectId?, val life: Int?)

    private val known = mutableMapOf<Asked, List<Pair<Int, Board>>>()

    /** What may come of gaining [n] life from [source]. */
    fun gain(from: Life, n: Int, source: ObjectId?): List<Life> = come(from, Kind.Gain, n, source, plain = !changed)

    /** What may come of losing [n] life from [source]; [paid]: as they pay it. */
    fun lose(from: Life, n: Int, source: ObjectId?, paid: Boolean): List<Life> = come(from, if (paid) Kind.Pay else Kind.Lose, n, source, plain = !changed)

    /** Whether there is life for [n] (CR 119.4), and what may come of paying it; none where there isn't. */
    fun pay(from: Life, n: Int, source: ObjectId?): List<Life> = if (n <= 0) listOf(from) else if (from.total < n || cantPay) emptyList() else lose(from, n, source, paid = true)

    /** What may come of using [s] (its costs, then its damage, losses and gains); none where there isn't life for its costs (CR 119.4), unless [anyLife]. */
    fun after(from: Life, s: Mana.Source, anyLife: Boolean = false): List<Life> {
        var lives = listOf(from)
        fun each(amounts: List<Int>, read: List<LifeAmount>?, next: (Life, Int) -> List<Life>) {
            for (i in amounts.indices) lives = best(lives.flatMap { l -> next(l, read?.get(i)?.at(l.total) ?: amounts[i]) })
        }
        fun pay(l: Life, n: Int) = if (anyLife && n > 0) lose(l, n, s.id, paid = true) else pay(l, n, s.id)
        if (s.reads == null) each(listOf(s.life), null, ::pay) else {
            each(listOf(s.sureLife), null, ::pay)
            each(s.reads.pays.map { it.now }, s.reads.pays, ::pay)
        }
        val changed = hitsChanged(s)
        each(s.hits, s.reads?.hits) { l, n -> come(l, Kind.Hit, n, s.id, plain = !changed) }
        each(s.losses, s.reads?.losses) { l, n -> lose(l, n, s.id, paid = false) }
        each(s.gains, s.reads?.gains) { l, n -> gain(l, n, s.id) }
        return lives
    }

    /** Whether [costs] can be paid one after the other from [life] (CR 119.4, 601.2h), [alive]: with life left. */
    fun pays(life: Life, costs: List<LifeAmount>, alive: Boolean = false): Boolean {
        if (costs.isEmpty()) return !alive || life.total > 0
        return pay(life, costs.first().at(life.total), null).any { pays(it, costs.drop(1), alive) }
    }

    /** [s] may leave them more life than it takes from them. */
    fun mayGive(s: Mana.Source): Boolean = s.gains.isNotEmpty() || hitsChanged(s) && s.hits.any { back(it, s.id, now.total) > 0 }

    private fun back(n: Int, source: ObjectId, life: Int): Int =
        come(now.copy(total = life), Kind.Hit, n, source, plain = false).maxOfOrNull { it.total - life } ?: 0

    /** At least the life all of [sources] may make them gain in one payment. */
    fun mostGained(sources: List<Mana.Source>): Long {
        if (sources.any { it.unknown && mayGain(it) }) return Int.MAX_VALUE.toLong()
        val gaining = sources.filter { !it.unknown && mayGive(it) }
        if (gaining.isEmpty()) return 0
        if (varies || gaining.any { it.reads != null }) return Int.MAX_VALUE.toLong()
        return Mana.groupsOf(gaining).sumOf { same -> same.maxOf { s ->
            (s.gains.sumOf { n -> gain(now, n, s.id).maxOf { it.total - now.total }.toLong() }.coerceAtLeast(0) +
                (if (hitsChanged(s)) s.hits.sumOf { back(it, s.id, now.total).coerceAtLeast(0).toLong() } else 0L)) * s.limit
        } }
    }

    private fun mayGain(s: Mana.Source): Boolean =
        "-life\"" in kotlinx.serialization.json.Json.encodeToString(arcanum.api.Instructions.serializer(), s.ability.instructions)

    /** Of [lives] with the same effects left the one with the most life; each where how much there is decides what comes of the next. */
    private fun best(lives: List<Life>): List<Life> = if (lives.size < 2) lives else if (varies) lives.distinct() else
        lives.groupBy { it.board }.values.map { same -> same.maxBy { it.total } }

    private fun come(from: Life, kind: Kind, n: Int, source: ObjectId?, plain: Boolean): List<Life> {
        if (n <= 0) return listOf(from)
        if (plain) return listOf(from.copy(total = Mana.plus(from.total, if (kind == Kind.Gain) n.toLong() else -n.toLong())))
        return known.getOrPut(Asked(from.board, kind, n, source, if (varies) from.total else null)) { tried(from, kind, n, source) }
            .map { (more, board) -> Life(Mana.plus(from.total, more.toLong()), board) }
    }

    private fun tried(from: Life, kind: Kind, n: Int, source: ObjectId?): List<Pair<Int, Board>> {
        val board = from.board.snap
        val before = board.state.player(player).life
        val has = if (varies) from.total else before
        val found = LinkedHashMap<Board, Int>()
        fun go(answers: List<Answer>) {
            val state = board.state.deepCopy()
            if (before != has) state.apply(Changes.life(state, player, has - before))
            val act = Act(Recorder(state, if (before == has) board.view else null, snap.prefs), Asker(answers, "life"))
            val cause = Cause(player, source, key = "life:$kind")
            val asked = try {
                when (kind) {
                    Kind.Gain -> Actions.gainLife(act, cause, player, n)
                    Kind.Lose -> Actions.loseLife(act, cause, player, n)
                    Kind.Pay -> Actions.payLife(act, cause, player, n)
                    Kind.Hit -> Actions.damage(act, cause, listOf(DamageDealt(source!!, TargetRef.Player(player), n)))
                }
                null
            } catch (need: NeedDecision) {
                need.decision
            }
            val next = if (answers.size >= MAX_ASKED) emptyList() else when (asked) {
                is Decision.ChooseReplacement -> asked.options.map { Answer.Replacement(it.index) }
                is Decision.May -> listOf(Answer.YesNo(true), Answer.YesNo(false))
                else -> emptyList()
            }
            if (asked != null && next.isEmpty()) unsure = true
            if (next.isEmpty()) {
                val more = state.player(player).life - has
                val left = boardOf(state)
                if (found[left].let { it == null || it < more }) found[left] = more
            } else next.forEach { go(answers + it) }
        }
        go(emptyList())
        return found.map { (left, more) -> more to left }
    }

    /** The one of [boards] [state] is like, as itself when it is the first such. */
    private fun boardOf(state: GameState): Board = boards.firstOrNull { alike(it.snap.state, state) } ?: Board(Snapshot(state, snap.prefs)).also { boards += it }

    /** Whether what changes life and damage is the same in [a] and [b], as far as a payment goes: their effects, objects and players, but not the life of [player] nor which sources have dealt damage. */
    private fun alike(a: GameState, b: GameState): Boolean {
        // what reads a condition may read what has happened
        if (varies && a.log.size != b.log.size) return false
        if (a.effects != b.effects || a.objects.size != b.objects.size) return false
        if (a.players.zip(b.players).any { (x, y) -> (if (x.id == player) x.copy(life = y.life) else x) != y }) return false
        return a.objects.all { (id, x) -> b.objects[id]?.let { y -> x === y || undealt(x) == undealt(y) } == true }
    }

    private fun undealt(o: GameObject): GameObject = o.copy(statuses = o.statuses.filter { it != ObjectStatus.DealtDamage })

    private companion object {
        /** The most choices among replacements followed for one gain or loss. */
        const val MAX_ASKED = 5

        fun aboutLife(m: Mechanic): Boolean = m == Mechanic.CantGainLife || m == Mechanic.CantLoseLife || m is Mechanic.Replacement &&
            (m.event is EventPattern.GainLife || m.event is EventPattern.LoseLife || m.event is EventPattern.PayLife || m.event is EventPattern.LifeTotalReduced)

        fun aboutDamage(m: Mechanic): Boolean = m is Mechanic.Prevention || (m as? Mechanic.Replacement)?.event is EventPattern.Damage
    }
}

// ogw fix 12
/** An amount of life or damage in a payment: as much as it is with the life the payer has as it is paid or dealt (CR 119.4, 601.2h, 608.2h): [now], and with other life than now [at] it. */
internal class LifeAmount private constructor(val now: Int, private val read: ((Int) -> Int)?) {
    /** It may be another amount with another life total ("half your life"). */
    val varies: Boolean get() = read != null
    private val known = mutableMapOf<Int, Int>()

    fun at(life: Int): Int = read?.let { known.getOrPut(life) { it(life) } } ?: now

    companion object {
        fun of(n: Int) = LifeAmount(n, null)

        /** [parts] at once. */
        fun sum(parts: List<LifeAmount>) = LifeAmount(parts.sumOf { it.now }, if (parts.none { it.varies }) null else { life -> parts.sumOf { it.at(life) } })

        /** [amount] as [eval] reads it on the board of [state], paid by [player]. */
        fun of(state: GameState, player: PlayerId, eval: Evaluator, amount: Value): LifeAmount {
            val now = eval.value(amount).coerceAtLeast(0)
            if (amount is Value.Fixed || !readsLife(amount)) return of(now)
            val has = state.player(player).life
            return LifeAmount(now) { life ->
                if (life == has) now else {
                    val then = state.deepCopy()
                    then.apply(Changes.life(then, player, life - then.player(player).life))
                    Evaluator(ViewBoard(then, Snapshot(then).view), eval.ctx).value(amount).coerceAtLeast(0)
                }
            }
        }

        /** Whether [amount] reads a life total, or a characteristic, which may. */
        private fun readsLife(amount: Value): Boolean =
            kotlinx.serialization.json.Json.encodeToString(Value.serializer(), amount).let { "\"life\"" in it || "\"of\"" in it }

        /** Whether [m] reads a life total. */
        fun readsLife(m: Mechanic): Boolean = "\"life\"" in kotlinx.serialization.json.Json.encodeToString(Mechanic.serializer(), m)
    }
}
