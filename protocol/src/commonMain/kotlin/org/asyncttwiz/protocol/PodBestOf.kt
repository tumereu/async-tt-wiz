package org.asyncttwiz.protocol

import kotlinx.serialization.Serializable

/**
 * Pod match length (owner, 2026-12-14, DRF-342): a pod's games are played as matches of best of 1, 3 or 5. A match is one
 * pod game's lobby (one challenge, "<pod> #N") and its games are the matches recorded in it ([MatchRecord]s, played one
 * after another in that lobby). It is a reminder only, never enforced: more games stay playable once a player has won the
 * match, but they no longer count (DRF-235). A draw counts for neither player.
 */
object BestOf {
    /** The lengths a pod offers, and the default for new pods (and for pods made before the setting, V105). */
    val CHOICES = listOf(1, 3, 5)
    const val DEFAULT = 3

    fun valid(bestOf: Int): Boolean = bestOf in CHOICES

    /** The games a player must win to win a best-of-[bestOf] match. */
    fun needed(bestOf: Int): Int = bestOf / 2 + 1

    /**
     * The score of a best-of-[bestOf] match whose finished games' winners (null: a draw) are [winners], oldest first: each
     * player's wins up to the game that decided it ([MatchScore.winner], the first to [needed] wins), games after that not
     * counted.
     */
    fun score(bestOf: Int, winners: List<String?>): MatchScore {
        val wins = mutableMapOf<String, Int>()
        winners.forEachIndexed { index, winner ->
            if (winner != null) {
                val now = (wins[winner] ?: 0) + 1
                wins[winner] = now
                if (now >= needed(bestOf)) return MatchScore(bestOf, wins, index + 1, winner)
            }
        }
        return MatchScore(bestOf, wins, winners.size, null)
    }
}

/**
 * A pod match's score ([BestOf.score]): each player's game [wins] (players without one absent), the [counted] games (the
 * first games up to the one that decided it; draws included, counting for nobody), and the match's [winner] once decided.
 */
data class MatchScore(val bestOf: Int, val wins: Map<String, Int>, val counted: Int, val winner: String? = null) {
    val decided: Boolean get() = winner != null
    fun wins(account: String): Int = wins[account] ?: 0
}

/**
 * DRF-342, LOB-284: a pod game's match as its [GameSummary] carries it: the pod's match length ([bestOf]) and the game's
 * finished games, oldest first (its finished [MatchRecord]s: Unfinished ones never count).
 */
@Serializable data class PodMatch(val bestOf: Int, val games: List<PodMatchGame> = emptyList()) {
    val score: MatchScore get() = BestOf.score(bestOf, games.map { it.winner })

    /** The score with the game played as [playId] counted too, ending with [winner] (null: a draw), unless it already is. */
    fun with(playId: String?, winner: String?): PodMatch =
        if (playId == null || games.any { it.playId == playId }) this else copy(games = games + PodMatchGame(playId, winner))

    /** TRN-169: whether the game played as [playId] (one of [games]) is the one that decided the match. */
    fun decidedBy(playId: String): Boolean {
        val score = score
        return score.decided && games.indexOfFirst { it.playId == playId } == score.counted - 1
    }
}

/** One finished game of a [PodMatch]: its play and its [winner] (null: a draw). */
@Serializable data class PodMatchGame(val playId: String, val winner: String? = null)
