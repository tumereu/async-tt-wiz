package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.AccountIdentity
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

    /** LOB-284: the lobby's score bar in words, as it is read out, [viewer] first: "Match (best of 3): You 1–0 Bob", with " · Bob won the
     * match" once decided. */
    fun lobby(match: PodMatch, viewer: String, opponent: String, names: Map<String, String>): String {
        val score = match.score
        val line = "Match (${label(match.bestOf).lowercase()}): You ${score.wins(viewer)}–${score.wins(opponent)} ${who(opponent, viewer, names)}"
        val winner = score.winner ?: return line
        return "$line · ${who(winner, viewer, names)} won the match"
    }

    /** LOB-284: what the score bar's tab says: the game played now or next ("Game 3 · Best of 3"; a draw was a game too), once the match is
     * decided who won it ("Best of 3 · Bob won the match"). */
    fun tab(match: PodMatch, viewer: String, names: Map<String, String>): String {
        val winner = match.score.winner ?: return "Game ${match.games.size + 1} · ${label(match.bestOf)}"
        return "${label(match.bestOf)} · ${who(winner, viewer, names)} won the match"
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

/** The winner's score on the settled bar's teal. */
private val WinnerGold = Color(0xffffd54f)

/**
 * LOB-284 (owner, 2026-12-25): a pod game's match score, one bar at the top of its lobby: you at its left end and the other player at its
 * right, each end edged in their colour, the games won in big digits in its middle, and a tab under it ([PodBestOfText.tab]). The middle
 * is plain while the match is open and fills teal once it is decided, the winner's number in gold. Its colours are the theme's, so it
 * reads on a dark one too.
 */
@Composable
fun MatchScoreBar(match: PodMatch, viewer: AccountIdentity, opponent: AccountIdentity, names: Map<String, String>, modifier: Modifier = Modifier) {
    val score = match.score
    val colors = MaterialTheme.colorScheme
    val words = PodBestOfText.lobby(match, viewer.accountId, opponent.accountId, names)
    Column(modifier.fillMaxWidth().testTag("lobby-match-score").semantics(mergeDescendants = true) { contentDescription = words },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(colors.surface)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(avatarColor(viewer.accountId)))
            Row(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(viewer, size = 30.dp)
                Text("You", style = MaterialTheme.typography.titleMedium, color = colors.onSurface, maxLines = 1)
            }
            Row(Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).background(if (score.decided) colors.primary else colors.surfaceVariant)
                .border(1.5.dp, if (score.decided) colors.primary else colors.outlineVariant, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ink = if (score.decided) colors.onPrimary else colors.onSurface
                val digits = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum")
                @Composable fun won(account: String) = Text("${score.wins(account)}", Modifier.testTag("match-wins-$account"),
                    color = if (score.winner == account) WinnerGold else ink, style = digits, maxLines = 1)
                won(viewer.accountId)
                Text("–", color = ink, style = digits)
                won(opponent.accountId)
            }
            Row(Modifier.weight(1f).padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Text(opponent.username, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Avatar(opponent, size = 30.dp)
            }
            Box(Modifier.width(6.dp).fillMaxHeight().background(avatarColor(opponent.accountId)))
        }
        Surface(Modifier.offset(y = (-1).dp), shape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp), color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            Text(PodBestOfText.tab(match, viewer.accountId, names), Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}
