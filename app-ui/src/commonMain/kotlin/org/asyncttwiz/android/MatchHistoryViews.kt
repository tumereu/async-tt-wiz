package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.*
import org.asyncttwiz.storage.ArtworkReference

/** Game history's result colours (spec §3.3): Win green, Loss red, Draw grey; Unfinished is outlined. */
val WinGreen = Color(0xff2e7d32)
val LossRed = Color(0xffc62828)
val DrawGrey = Color(0xff6b7280)

/** How a match ended, short (a row): the loser's reason by the rules, Conceded, Agreed, the draw's kind, or Unfinished. */
fun matchEndText(record: MatchRecord): String = when (val ending = record.ending) {
    MatchEnding.ByRules -> record.players.firstNotNullOfOrNull { it.lossCause }?.let(::lossCauseText) ?: "By the rules"
    is MatchEnding.Conceded -> "Conceded"
    is MatchEnding.Agreed -> "Agreed"
    is MatchEnding.Draw -> if (ending.loop) "Loop" else "Both lost"
    MatchEnding.Unfinished -> "Unfinished"
}

/** Why a player lost by the rules. */
fun lossCauseText(cause: LossCause): String = when (cause) {
    LossCause.ZeroLife -> "Life 0"
    LossCause.EmptyLibrary -> "Empty library"
    LossCause.Poison -> "10 poison"
    is LossCause.CardEffect -> cause.card ?: "A card's effect"
}

/** How a match ended, in full (its details): who, why, and an agreement's reason. */
fun matchEndDetail(record: MatchRecord, me: String): String {
    fun name(accountId: String) = if (accountId == me) "You" else record.player(accountId)?.account?.username
        ?: org.asyncttwiz.protocol.Faults.placeholder("matchEndDetail", "match player without a name", "Opponent", mapOf("player" to accountId))
    return when (val ending = record.ending) {
        MatchEnding.ByRules -> record.players.mapNotNull { p -> p.lossCause?.let { p to it } }.joinToString("; ") { (loser, cause) ->
            val who = name(loser.account.accountId)
            when (cause) {
                LossCause.ZeroLife -> "$who reached 0 life"
                LossCause.EmptyLibrary -> "$who drew from an empty library"
                LossCause.Poison -> "$who got 10 poison counters"
                is LossCause.CardEffect -> "$who lost to ${cause.card ?: "a card's effect"}"
            }
        }.ifEmpty { "By the rules" }
        is MatchEnding.Conceded -> "${name(ending.by)} conceded"
        is MatchEnding.Agreed -> "Agreed" + (ending.reason.takeIf { it.isNotBlank() }?.let { " · “$it”" } ?: "")
        is MatchEnding.Draw -> if (ending.loop) "Draw · a loop nobody could stop" else "Draw · everyone lost at once"
        MatchEnding.Unfinished -> "Unfinished · the game was deleted while in play"
    }
}

/** A result chip: Win green, Loss red, Draw grey, Unfinished outlined (§3.3). */
@Composable
fun ResultChip(result: SuggestedResult?, finished: Boolean, modifier: Modifier = Modifier) {
    val (text, color) = when {
        !finished -> "Unfinished" to null
        result == SuggestedResult.WIN -> "Win" to WinGreen
        result == SuggestedResult.LOSS -> "Loss" to LossRed
        else -> "Draw" to DrawGrey
    }
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = color ?: Color.Transparent,
        border = if (color == null) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium,
            color = if (color == null) MaterialTheme.colorScheme.onSurfaceVariant else Color.White, fontWeight = FontWeight.SemiBold)
    }
}

/** A deck in a record: its cover and name, or "Deck" with the placeholder picture while hidden (LOB-042). */
@Composable
fun MatchDeckLine(deck: MatchDeck?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DeckThumbnail(deck?.cover?.let { ArtworkReference(it.scryfallId, 0, "small", it.imageUri) }, deck?.name ?: "Deck", 20.dp, 28.dp)
        Text(deck?.name ?: "Deck", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One record as a row (§3.3): date, the opponent's avatar and name, the result chip, turns, how it ended, both decks,
 * and the pod's name for pod matches. */
@Composable
fun MatchRow(record: MatchRecord, me: String, open: () -> Unit) {
    val opponent = record.opponent(me)
    OutlinedCard(onClick = open, modifier = Modifier.fillMaxWidth().testTag("match-${record.id}")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                opponent?.let { Avatar(it.account, size = 28.dp) }
                Column(Modifier.weight(1f)) {
                    Text(opponent?.account?.username ?: "", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${matchDate(record)} · T${record.turns} · ${matchEndText(record)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // HIS-264: a match whose replay is kept
                if (record.replay) Icon(Icons.Outlined.Replay, "Replay kept",
                    Modifier.size(18.dp).testTag("match-replay-${record.id}"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                ResultChip(record.player(me)?.result, record.finished)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MatchDeckLine(record.player(me)?.deck, Modifier.weight(1f))
                Text("vs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MatchDeckLine(opponent?.deck, Modifier.weight(1f))
            }
            record.podName?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

/** A record's details (§3.3): everything it holds, including mulligans, final life, duration, play/draw, the reason, and
 * Open deck for the viewer's own deck while it is saved ([openDeck]); HIS-264: Watch replay while its replay is kept
 * ([watchReplay]: the replay opens; HIS-265, owner 2026-12-01: the caller hides the details while it is open and shows them
 * again once it closes). */
@Composable
fun MatchDetailsDialog(record: MatchRecord, me: String, openDeck: ((String) -> Unit)?, watchReplay: (() -> Unit)? = null, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, modifier = Modifier.testTag("match-details"),
        confirmButton = { TextButton(dismiss) { Text("Close") } },
        dismissButton = if (record.replay && watchReplay != null) ({
            FilledTonalButton(watchReplay, Modifier.testTag("watch-replay")) {
                Icon(Icons.Outlined.PlayCircle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Watch replay")
            }
        }) else null,
        title = { Text(record.gameName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultChip(record.player(me)?.result, record.finished)
                    Text("${matchDate(record)} · ${record.turns} turns · ${matchDuration(record)}", style = MaterialTheme.typography.bodySmall)
                }
                Text(matchEndDetail(record, me), style = MaterialTheme.typography.bodyMedium)
                record.podName?.let { Text("Pod: $it", style = MaterialTheme.typography.bodySmall) }
                HorizontalDivider()
                for (player in listOf(record.player(me), record.opponent(me)).filterNotNull()) {
                    val own = player.account.accountId == me
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Avatar(player.account, size = 24.dp)
                            Text(if (own) "You" else player.account.username, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(if (player.onThePlay) "On the play" else "On the draw", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(listOfNotNull(player.mulligans?.let { "Mulligans: $it" }, player.finalLife?.let { "Final life: $it" })
                            .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MatchDeckLine(player.deck, Modifier.weight(1f))
                            val deck = player.deck
                            if (own && deck != null && deck.openable && openDeck != null)
                                TextButton({ dismiss(); openDeck(deck.sourceId) }) { Text("Open deck") }
                        }
                    }
                }
            }
        })
}

/** A game lobby's History tab (§3.1): this game's matches newest first, or "No finished matches yet." */
@Composable
fun GameHistoryList(list: HistoryList<List<MatchRecord>>?, me: String, open: (MatchRecord) -> Unit, modifier: Modifier = Modifier) {
    val records = list?.value
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            records == null && list?.failed == true -> Text("History couldn't be loaded.", style = MaterialTheme.typography.bodyMedium)
            records == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            records.isEmpty() -> Text("No finished matches yet.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> records.forEach { record -> MatchRow(record, me) { open(record) } }
        }
    }
}

/** A pod's standings (§3.2, DRF-235): each member's best-of matches won and lost, the games that count in brackets, best first. */
@Composable
fun PodStandings(standings: List<MatchStats.Standing>) {
    OutlinedCard(Modifier.fillMaxWidth().testTag("pod-standings")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row { Text("Player", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text(STANDINGS_HEADER, style = MaterialTheme.typography.labelMedium) }
            standings.forEachIndexed { index, standing ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${index + 1}.", Modifier.width(24.dp), style = MaterialTheme.typography.bodySmall)
                    Avatar(standing.account, size = 24.dp)
                    Text(standing.account.username, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(standing.text, Modifier.testTag("pod-standing-${standing.account.accountId}"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** A pod's match (§3.2): "<name> vs <name>", the result or its status, turns and how it ended; no deck information. */
@Composable
fun PodMatchRow(players: List<AccountIdentity>, status: String, detail: String, tag: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(players.joinToString(" vs ") { it.username }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(status, style = MaterialTheme.typography.labelLarge)
    }
}

/** A finished pod match's status: "<name> won", "Draw" or "Unfinished". */
fun podMatchStatus(record: MatchRecord): String = when {
    !record.finished -> "Unfinished"
    else -> record.players.firstOrNull { it.result == SuggestedResult.WIN }?.let { "${it.account.username} won" } ?: "Draw"
}

/** DRF-235: the Standings' header over its "2–1 (5–3)" column: matches won–lost, then games won–lost. */
const val STANDINGS_HEADER = "Matches (games)"

/** The pod's standings and matches under its members (DRF-121; spec §3.2). */
@Composable
fun PodMatchesSection(detail: PodDetail, matches: HistoryList<PodMatches>?) {
    val value = matches?.value ?: return
    Text("Standings", style = MaterialTheme.typography.titleMedium)
    // DRF-297, DRF-301: bots play no games, so they have no standing
    PodStandings(MatchStats.standings(value.records, podPeople(detail), detail.bestOf))
    Text("Matches", style = MaterialTheme.typography.titleMedium)
    if (value.records.isEmpty() && value.playing.isEmpty())
        Text("No matches yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    value.playing.forEach { game ->
        PodMatchRow(game.players, "In play", "Turn ${game.turn}", "pod-match-playing-${game.gameId}")
    }
    value.records.forEach { record ->
        PodMatchRow(record.players.map { it.account }, podMatchStatus(record), "${matchDate(record)} · T${record.turns} · ${matchEndText(record)}",
            "pod-match-${record.id}")
    }
}
