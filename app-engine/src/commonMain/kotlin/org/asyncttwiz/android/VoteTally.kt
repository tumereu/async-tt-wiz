package org.asyncttwiz.android

import arcanum.engine.decision.Vote
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.automatum.PlayerNames

/**
 * STK-291 (owner, 2026-12-25): the votes given (CR 701.38a) as the votes panel lists them: one row per permanent voted for, the most votes
 * first, those with as many in the order of their first vote.
 */
data class VoteTally(val rows: List<Row>) {
    /** One permanent's votes: [voters] in the order they voted, one who voted twice twice. */
    data class Row(val choice: ObjectId, val voters: List<PlayerId>) {
        /** "2 votes: Alice, you" for [viewer]. */
        fun words(viewer: PlayerId, names: Map<String, String>): String = "${voters.size} ${if (voters.size == 1) "vote" else "votes"}: " +
            voters.joinToString { if (it == viewer) "you" else PlayerNames.of(names, it.value, "the other player", "VoteTally") }
    }

    /** The rows in a few words, for the log. */
    val said: String get() = rows.joinToString { r -> "${r.choice}: ${r.voters.map { it.value.take(8) }}" }

    companion object {
        fun of(votes: List<Vote>): VoteTally =
            VoteTally(votes.groupBy { it.choice }.map { (choice, given) -> Row(choice, given.map { it.voter }) }.sortedByDescending { it.voters.size })
    }
}
