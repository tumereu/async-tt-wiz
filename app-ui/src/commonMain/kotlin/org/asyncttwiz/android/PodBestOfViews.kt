package org.asyncttwiz.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.BestOf
import org.asyncttwiz.protocol.MatchScore
import org.asyncttwiz.protocol.PodMatch

/**
 * Pod match length (owner, 2026-12-14): the words of a pod's best-of matches, a reminder only (nothing is ever refused by
 * it): the setting (DRF-342), the lobby's score (LOB-284), the result dialog's line (TRN-169) and Ready's question once the
 * match is won (LOB-285).
 */
object PodBestOfText {
    const val MATCH_LENGTH = "Match length"
    fun label(bestOf: Int) = "Best of $bestOf"

    /** "2–1": the match winner's wins first. */
    private fun score(score: MatchScore, winner: String): String {
        val loser = score.wins.keys.firstOrNull { it != winner }
        return "${score.wins(winner)}–${loser?.let(score::wins) ?: 0}"
    }

    /** "You" for [viewer], else the player's name. */
    private fun who(account: String, viewer: String, names: Map<String, String>) =
        if (account == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, account, "The other player", "PodBestOfText")

    /** LOB-284: the lobby's score line, [viewer] first: "Match (best of 3): You 1–0 Bob", with " · Bob won the match" once
     * decided. */
    fun lobby(match: PodMatch, viewer: String, opponent: String, names: Map<String, String>): String {
        val score = match.score
        val line = "Match (${label(match.bestOf).lowercase()}): You ${score.wins(viewer)}–${score.wins(opponent)} ${who(opponent, viewer, names)}"
        val winner = score.winner ?: return line
        return "$line · ${who(winner, viewer, names)} won the match"
    }

    /** TRN-169: the result dialog's line on the game that decided the match ([playId], counted even before its record is
     * written: [winner], null a draw): "You won the match 2–1", "Bob won the match 2–1"; null on any other game. */
    fun result(match: PodMatch, playId: String?, winner: String?, viewer: String, names: Map<String, String>): String? {
        playId ?: return null
        val counted = match.with(playId, winner)
        if (!counted.decidedBy(playId)) return null
        val score = counted.score
        val winner = score.winner ?: return null
        return "${who(winner, viewer, names)} won the match ${score(score, winner)}"
    }

    /** LOB-285: Ready's question once the match is decided: "Bob already won the match 2–1. Play another game anyway? It
     * won't change the result."; null while it isn't. */
    fun readyQuestion(match: PodMatch, viewer: String, names: Map<String, String>): String? {
        val score = match.score
        val winner = score.winner ?: return null
        return "${who(winner, viewer, names)} already won the match ${score(score, winner)}. Play another game anyway? " +
            "It won't change the result."
    }
}

/**
 * DRF-342 (owner, 2026-12-14): "Match length" with Best of 1 | Best of 3 | Best of 5, the chosen one marked; [change] null
 * shows it greyed (fixed once the pod is made, and in a pod game's lobby).
 */
@Composable
fun MatchLengthRow(bestOf: Int, change: ((Int) -> Unit)?, tag: String = "match-length") {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag)) {
        Text(PodBestOfText.MATCH_LENGTH, style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            BestOf.CHOICES.forEachIndexed { index, choice ->
                SegmentedButton(choice == bestOf, { change?.invoke(choice) }, SegmentedButtonDefaults.itemShape(index, BestOf.CHOICES.size),
                    Modifier.testTag("$tag-$choice"), enabled = change != null) {
                    Text(PodBestOfText.label(choice), maxLines = 1)
                }
            }
        }
    }
}
