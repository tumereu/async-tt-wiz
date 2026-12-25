package arcanum.engine.mana

import arcanum.api.Ability
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.action.NeedDecision
import arcanum.engine.casting.Snapshot
import arcanum.engine.change.Changes
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId

/**
 * What [player]'s life total becomes of the life they gain and lose while they pay (CR 119.3, 119.4), as effects now change it: none where they can't gain or lose any
 * (CR 119.7, 119.8), more, less or something else where a replacement applies (CR 119.10, 614.1a), each tried on a copy of the game. Where the player chooses among several
 * replacements (CR 616.1), the order that leaves them the most life.
 */
internal class LifeTotals(private val snap: Snapshot, private val player: PlayerId) {
    private val events = snap.view.game.rules.mapNotNull { (it.mechanic as? Mechanic.Replacement) }.filter(::aboutLife)
    private val mechanics = snap.view.players[player]?.mechanics.orEmpty().map { it.mechanic }

    /** Life they lose may be more or less than what they pay or an effect says. */
    val lossChanged: Boolean = Mechanic.CantLoseLife in mechanics || events.any { it.event !is EventPattern.GainLife }

    /** What comes of a gain or loss may depend on the life they have ("while you have 5 or less life"). */
    private val varies: Boolean by lazy {
        events.any { it.condition != null || it.event is EventPattern.LifeTotalReduced } || snap.view.objects.values.any { o ->
            o.characteristics?.abilities.orEmpty().any { inst -> (inst.ability as? Ability.Static)?.let { it.condition != null && it.mechanics.any(::aboutLife) } == true }
        }
    }

    /** A gain or loss isn't just the amount it says. */
    val changed: Boolean by lazy { events.isNotEmpty() || Mechanic.CantGainLife in mechanics || lossChanged || varies }

    private val known = mutableMapOf<List<Any?>, Int>()

    /** The life they have more after gaining [n] from [source] with [life] life. */
    fun gained(n: Int, source: ObjectId?, life: Int): Int = if (n <= 0) 0 else if (!changed) n else
        change("gain", n, source, life) { act, cause -> Actions.gainLife(act, cause, player, n) }

    /** The life they have less after losing [n] life from [source] with [life] life; [paid]: as they pay it. */
    fun lost(n: Int, source: ObjectId?, life: Int, paid: Boolean): Int = if (n <= 0) 0 else if (!changed) n else
        -change(if (paid) "pay" else "lose", n, source, life) { act, cause -> if (paid) Actions.payLife(act, cause, player, n) else Actions.loseLife(act, cause, player, n) }

    /** At least the life all of [sources] may make them gain in one payment. */
    fun mostGained(sources: List<Mana.Source>): Long {
        if (sources.any { it.unknown && mayGain(it) }) return Int.MAX_VALUE.toLong()
        val gaining = sources.filter { it.gains.isNotEmpty() && !it.unknown }
        if (gaining.isEmpty()) return 0
        if (varies) return Int.MAX_VALUE.toLong()
        val life = snap.state.player(player).life
        return Mana.groupsOf(gaining).sumOf { same -> same.maxOf { s -> s.gains.sumOf { gained(it, s.id, life).toLong() }.coerceAtLeast(0) * s.limit } }
    }

    private fun mayGain(s: Mana.Source): Boolean =
        "-life\"" in kotlinx.serialization.json.Json.encodeToString(arcanum.api.Instructions.serializer(), s.ability.instructions)

    private fun change(kind: String, n: Int, source: ObjectId?, life: Int, make: (Act, Cause) -> Unit): Int =
        known.getOrPut(listOf(kind, n, source, if (varies) life else null)) {
            val has = if (varies) life else snap.state.player(player).life
            fun best(answers: List<Answer>): Int {
                val state = snap.state.deepCopy()
                val before = state.player(player).life
                if (before != has) state.apply(Changes.life(state, player, has - before))
                val act = Act(Recorder(state, if (before == has) snap.view else null, snap.prefs), Asker(answers, "life"))
                val asked = try {
                    make(act, Cause(player, source, key = "life:$kind"))
                    null
                } catch (need: NeedDecision) {
                    need.decision
                }
                val next = if (answers.size >= MAX_ASKED) emptyList() else when (asked) {
                    is Decision.ChooseReplacement -> asked.options.map { Answer.Replacement(it.index) }
                    is Decision.May -> listOf(Answer.YesNo(true), Answer.YesNo(false))
                    else -> emptyList()
                }
                return next.maxOfOrNull { best(answers + it) } ?: (state.player(player).life - has)
            }
            best(emptyList())
        }

    private companion object {
        /** The most choices among replacements followed for one gain or loss. */
        const val MAX_ASKED = 5

        fun aboutLife(m: Mechanic): Boolean = m == Mechanic.CantGainLife || m == Mechanic.CantLoseLife || m is Mechanic.Replacement &&
            (m.event is EventPattern.GainLife || m.event is EventPattern.LoseLife || m.event is EventPattern.PayLife || m.event is EventPattern.LifeTotalReduced)
    }
}
