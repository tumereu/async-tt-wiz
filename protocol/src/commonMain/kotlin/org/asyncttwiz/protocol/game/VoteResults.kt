package org.asyncttwiz.protocol.game

import arcanum.engine.change.Change
import arcanum.engine.decision.Vote
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlinx.serialization.Serializable

/**
 * STK-291 (owner, 2026-12-25): a finished vote (CR 701.38) as the votes panel shows it ([GameDevice.Reveal.votes]): the [votes] in the order
 * given; [item] is the Stack item that called it (null: none known); [names] what was voted for is called, by object, as it may be gone (a token),
 * and [owners] whose it was when it moved in the same event.
 */
@Serializable
data class VoteResult(val votes: List<Vote>, val item: ObjectId?, val names: Map<ObjectId, String> = emptyMap(),
    val owners: Map<ObjectId, PlayerId> = emptyMap()) {
    /** The cards voted for, each once, in the order of their first vote. */
    val cards: List<CardId> get() = votes.mapNotNull { (it.choice as? ObjectId.Card)?.card }.distinct()

    companion object {
        /** The votes finished in [event], in order: those recorded one after another by one Stack item are one vote. */
        fun endedIn(event: GameEvent): List<VoteResult> {
            val found = ArrayList<VoteResult>()
            for (step in event.engine?.steps.orEmpty()) {
                var open = false
                for (change in step.changes) {
                    val voted = (change as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.Voted
                    if (voted == null) { open = false; continue }
                    val item = change.by?.item
                    val named = voted.name?.let { mapOf(voted.vote.choice to it) }.orEmpty()
                    if (open && found.last().item == item) found[found.lastIndex] = found.last().let { it.copy(votes = it.votes + voted.vote, names = it.names + named) }
                    else found += VoteResult(listOf(voted.vote), item, named)
                    open = true
                }
            }
            if (found.isEmpty()) return found
            val owned = event.engine?.steps.orEmpty().flatMap { it.changes }.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
                .associate { it.before.id as ObjectId to it.before.owner }
            return found.map { r -> r.copy(owners = r.votes.mapNotNull { v -> owned[v.choice]?.let { v.choice to it } }.toMap()) }
        }

        /** Whether [player] gave the last of [result]'s votes in [event], having seen every vote before it. */
        fun gaveLast(event: GameEvent, result: VoteResult, player: PlayerId): Boolean =
            result.votes.last().voter == player && event.engine?.steps.orEmpty().any { step ->
                val answer = step.input as? Input.Answer ?: return@any false
                step.assumedBy == null && step.changes.any { c -> (c as? Change.PendingSet)?.before?.let { p ->
                    p.decision.id == answer.decision && p.decision.player == player && p.voting != null } == true }
            }
    }
}
