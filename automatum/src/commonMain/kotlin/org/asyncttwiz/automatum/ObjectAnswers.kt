package org.asyncttwiz.automatum

import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Value
import arcanum.engine.Pending
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StackItem

/**
 * Problem report 6QKG9L (Killing Wave, owner 2026-12-14): the decisions a "for each" step asks once per object (CR 608.2c: "For
 * each creature, its controller sacrifices it unless they pay X life", one question per creature in turn order, CR 101.4), each
 * with the objects it is about ([Pending.about]) and its answer, from the engine's [Pending.answered]. The data a host shows
 * them with: the open one's panel, and every object's answer once given (the game log, HIS-091).
 */
object ObjectAnswers {
    /** One per-object decision: the objects it is [about], the [decision], its [answer] (null while it is open). */
    data class Entry(val about: List<ObjectId>, val decision: Decision, val answer: Answer?)

    /** The per-object decisions of the step [state] waits in: those it answered, then the open one (no answer yet); empty when
     * its open decision is no per-object one. */
    fun open(state: GameState): List<Entry> {
        val pending = state.pending ?: return emptyList()
        if (pending.about.isEmpty()) return emptyList()
        return earlier(pending) + Entry(pending.about, pending.decision, null)
    }

    /** The per-object decisions of [before]'s step once [answer] answered its open one: those answered before, then that one
     * (when it is a per-object one). */
    fun answered(before: Pending, answer: Answer): List<Entry> =
        earlier(before) + listOfNotNull(Entry(before.about, before.decision, answer).takeIf { before.about.isNotEmpty() })

    private fun earlier(pending: Pending): List<Entry> = pending.answered.map { Entry(it.about, it.decision, it.answer) }

    /** Whether [after] (the decision open next, or null) still asks in the same step as [before] once [before]'s decision is
     * answered: its earlier answers go on from [before]'s. */
    fun sameStep(before: Pending, after: Pending?): Boolean {
        if (after == null) return false
        val n = before.answered.size
        return after.answered.size > n && after.answered.take(n) == before.answered && sameFlow(before.continuation, after.continuation)
    }

    private fun sameFlow(a: Continuation, b: Continuation): Boolean = when (a) {
        is Continuation.Resolving -> b is Continuation.Resolving && a.item == b.item && a.step == b.step
        else -> a::class == b::class
    }

    /** The Stack item [pending] resolves, when it resolves one: in [state], else as it left the Stack during its resolution. */
    fun item(pending: Pending, state: GameState?): StackItem? {
        val c = pending.continuation as? Continuation.Resolving ?: return null
        return state?.stackItems?.get(c.item) ?: c.left
    }

    /**
     * A cost to pay in a few words, its amounts as [item] announced them ("4 life" for "pay X life" cast with X = 4, "{2}",
     * "4 life and {1}"); a part without words of its own by its kind ("sacrifice").
     */
    fun costWords(cost: Cost, item: StackItem?): String = cost.parts.joinToString(" and ") { part ->
        when (part) {
            is CostPart.Mana -> part.cost.toString()
            is CostPart.PayLife -> amount(part.amount, item)?.let { "$it life" } ?: "life"
            else -> CombatFlow.costLabel(Cost(listOf(part))).replaceFirstChar { it.lowercase() }
        }
    }

    private fun amount(value: Value, item: StackItem?): Int? = when (value) {
        is Value.Fixed -> value.value
        is Value.Announced -> item?.announced?.get(value.name)
        else -> null
    }
}
