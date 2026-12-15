package org.asyncttwiz.protocol.game

import arcanum.engine.Pending
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.Serializable

/**
 * STK-257 (owner, 2026-12-15, problem report 6QKG9L): the answers of a question asked once per object ("For each creature, its
 * controller sacrifices it unless they pay X life", [Pending.about]) once every object's is in, as the other players' panel shows
 * them ([GameDevice.Reveal.answers]): one [PerObjectRow] per object asked about, in the order asked.
 */
@Serializable
data class PerObjectAnswers(val rows: List<PerObjectRow>) {
    /** The players who answered, in the order they first did (each answers for their own objects, in turn order). */
    val choosers: List<PlayerId> get() = rows.map { it.decision.player }.distinct()
}

/**
 * One object's answer of [PerObjectAnswers]: the objects it was asked [about] (as they were then) and their [cards], the [decision]
 * and its [answer]; [secret] when it was a secret choice (its answer shown only to its chooser, TBL-193); [sacrificed] when the
 * object was sacrificed as the step ended ("sacrifices it unless they pay": nothing was paid).
 */
@Serializable
data class PerObjectRow(val about: List<ObjectId>, val cards: List<CardId>, val decision: Decision, val answer: Answer,
    val secret: Boolean = false, val sacrificed: Boolean = false)

/** STK-257: a question asked once per object, worked out from the engine's [Pending.about] and [Pending.answered]. */
object PerObjectSteps {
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

    /** A step's per-object question answered to its end in an event: its [answers] and the Stack item it resolved, [item] (null: none). */
    data class Ended(val answers: PerObjectAnswers, val item: ObjectId?)

    /**
     * STK-257: the per-object questions [event] answered to their end (the answer to the last object's, after which its step asks no
     * more), in order: every object's answer, those of its step before it ([Pending.answered]) first.
     */
    fun endedIn(event: GameEvent): List<Ended> {
        val steps = event.engine?.steps.orEmpty()
        if (steps.none { (it.input as? Input.Answer) != null }) return emptyList()
        val sacrificed = event.engine?.changes.orEmpty().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { Meaning.Sacrificed in it.meanings }.mapTo(HashSet()) { it.before.id }
        return steps.mapNotNull { step ->
            val answer = step.input as? Input.Answer ?: return@mapNotNull null
            val sets = step.changes.filterIsInstance<Change.PendingSet>()
            val before = sets.firstNotNullOfOrNull { it.before?.takeIf { p -> p.decision.id == answer.decision } } ?: return@mapNotNull null
            // The decision open once the step is done (the answer may close it first and its step then open the next)
            if (before.about.isEmpty() || sameStep(before, sets.last().after)) return@mapNotNull null
            val rows = before.answered.map { row(it.about, it.decision, it.answer, it.secret, sacrificed) } +
                row(before.about, before.decision, answer.answer, before.secret, sacrificed)
            Ended(PerObjectAnswers(rows), (before.continuation as? Continuation.Resolving)?.item)
        }
    }

    private fun row(about: List<ObjectId>, decision: Decision, answer: Answer, secret: Boolean, sacrificed: Set<ObjectId>) =
        PerObjectRow(about, about.mapNotNull { (it as? ObjectId.Card)?.card }.distinct(), decision, answer, secret, about.any { it in sacrificed })
}
