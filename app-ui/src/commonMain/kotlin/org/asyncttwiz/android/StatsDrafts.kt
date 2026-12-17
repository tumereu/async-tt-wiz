package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong
import org.asyncttwiz.protocol.*

/** LOB-280: the kept drafts [opponent] (an account id; null: All) was in, in their order. */
fun statsDrafts(drafts: List<DraftRecordSummary>, opponent: String?): List<DraftRecordSummary> =
    if (opponent == null) drafts else drafts.filter { draft -> draft.players.any { it.accountId == opponent } }

/** LOB-280: a kept draft's second line, its set's name and the date its drafter's own draft was done, "Test Set · 26 Nov 2026". */
fun statsDraftLine(draft: DraftRecordSummary): String =
    listOfNotNull(draft.source.setName ?: draft.source.setCode, draftDate(draft).takeIf { it.isNotEmpty() }).joinToString(" · ")

/** LOB-286: the colours' names, in [DraftColours] order. */
val STATS_DRAFT_COLOURS = listOf("White", "Blue", "Black", "Red", "Green", "Colourless")

/** LOB-286 (owner, 2026-12-17): the colours' mana symbols, in [DraftColours] order: W U B R G and the colourless {C}. */
val STATS_DRAFT_SYMBOLS = DraftColours.ORDER.map { it.toString() } + "C"

/** LOB-286: one colour's line of "Picks by colour", shown by its mana [symbol]: [picks] drafted cards of that colour (a multicoloured
 * card in each of its colours), [main] of them to Main; [share] its whole percentage of all the drafted cards, [toMain] of its own that
 * went to Main (null: none to count). */
data class StatsDraftColour(val name: String, val symbol: String, val picks: Int, val main: Int, val share: Int?, val toMain: Int?)

private fun percent(part: Int, whole: Int): Int? = if (whole == 0) null else (part * 100.0 / whole).roundToLong().toInt()

/** LOB-286: a whole percentage as shown, "—" without one. */
fun statsPercent(value: Int?): String = value?.let { "$it%" } ?: "—"

/**
 * LOB-286, LOB-287 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): "Picks by colour" of the submitted
 * pod [decks] after a draft (not Sealed), the pods [opponent] (an account id; null: All) was in only: each colour's share of the drafted
 * cards (the cards of that colour of all of them, so the shares may add up past 100%) and how many of its own went to Main; null
 * without any such deck (nothing shown).
 */
fun statsDraftColours(decks: List<PodDeckColours>, opponent: String?): List<StatsDraftColour>? {
    val counted = decks.filter { it.mode != DraftMode.SEALED && (opponent == null || opponent in it.members) }
    if (counted.isEmpty()) return null
    val main = IntArray(DraftColours.COUNT); val side = IntArray(DraftColours.COUNT)
    for (deck in counted) for (colour in 0 until DraftColours.COUNT) {
        main[colour] += deck.main.getOrElse(colour) { 0 }; side[colour] += deck.side.getOrElse(colour) { 0 }
    }
    val all = counted.sumOf { it.cards }
    return STATS_DRAFT_COLOURS.mapIndexed { colour, name ->
        val picks = main[colour] + side[colour]
        StatsDraftColour(name, STATS_DRAFT_SYMBOLS[colour], picks, main[colour], percent(picks, all), percent(main[colour], picks))
    }
}

/**
 * LOB-280 (owner, 2026-11-26): Stats' Drafts tab: the drafts the server keeps for you (LOB-279), newest first, [opponent]'s
 * only with one chosen; a tap opens one's draft history (LOB-281) with card ratings read through [filters].
 */
@Composable
fun StatsDraftsTab(history: HistoryController, me: String, opponent: String?, filters: PodCardFilters?, modifier: Modifier) {
    LaunchedEffect(Unit) { history.loadDrafts() }
    val list = history.drafts
    var open by remember { mutableStateOf<DraftRecordSummary?>(null) }
    val all = list.value
    if (all == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (list.failed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Your drafts couldn't be loaded.")
                TextButton(history::loadDrafts, Modifier.testTag("stats-drafts-retry")) { ButtonLabel("refresh", "Retry") }
            } else CircularProgressIndicator()
        }
        return
    }
    val drafts = remember(all, opponent) { statsDrafts(all, opponent) }
    val decks = history.draftDecks
    val colours = remember(decks, opponent) { statsDraftColours(decks, opponent) }
    LaunchedEffect(colours) {
        AppLog.info("history", "Picks by colour (${opponent?.take(8) ?: "All"}): " + (colours?.joinToString { "${it.name} ${it.picks} " +
            "(${statsPercent(it.share)}, ${it.main} to Main)" }?.let { "$it of ${decks.filter { d -> d.mode != DraftMode.SEALED && (opponent == null || opponent in d.members) }.sumOf { d -> d.cards }} cards" }
            ?: "none of ${decks.size} submitted decks counted"))
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp).testTag("stats-drafts"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // LOB-286: the colours first
        colours?.let { StatsDraftColours(it) }
        if (drafts.isEmpty()) Text("No drafts yet. Drafts with card ratings show here once your own draft is done.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (draft in drafts) StatsDraftRow(draft) {
            AppLog.info("history", "Kept draft ${draft.id.take(8)} opened: pod ${draft.podId.take(8)} '${draft.podName}'")
            open = draft
            if (history.draftRecords[draft.id]?.value == null) history.loadDraft(draft.id)
            // LOB-281 (owner, 2026-11-30): its card ratings too, before the dialog first shows
            podBotRatingsSet(draft.source)?.let { filters?.loadRatings(it) }
        }
    }
    open?.let { draft -> StatsDraftHistory(draft, history.draftRecords[draft.id], me, filters, { history.loadDraft(draft.id) }) { open = null } }
}

/** LOB-286: "Picks by colour": a line per colour, by its mana symbol (owner, 2026-12-17), its share of the picks as a bar (the largest
 * the full width) and a percentage, then its Main percentage, under the two columns' names. */
@Composable
private fun StatsDraftColours(colours: List<StatsDraftColour>) {
    // The bars against the largest share, so the colours compare at a glance
    val largest = (colours.maxOf { it.share ?: 0 }).coerceAtLeast(1)
    OutlinedCard(Modifier.fillMaxWidth().testTag("stats-draft-colours")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Picks by colour", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                for (column in listOf("Picks", "Main")) Text(column, Modifier.width(StatsColourValueWidth),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
            }
            for (colour in colours) Row(Modifier.fillMaxWidth().testTag("stats-draft-colour-${colour.name}").semantics(mergeDescendants = true) {
                    contentDescription = "${colour.name}: ${statsPercent(colour.share)} of picks, ${statsPercent(colour.toMain)} to Main"
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(18.dp)) { CardSymbol(colour.symbol) }
                Box(Modifier.weight(1f).height(12.dp)) {
                    val fraction = (colour.share ?: 0).toFloat() / largest
                    if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight()
                        .background(SeriesYou, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                }
                Text(statsPercent(colour.share), Modifier.width(StatsColourValueWidth), style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                Text(statsPercent(colour.toMain), Modifier.width(StatsColourValueWidth), style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.End)
            }
        }
    }
}

private val StatsColourValueWidth = 44.dp

/** LOB-280: one kept draft: the pod's name, then its set and date. */
@Composable
private fun StatsDraftRow(draft: DraftRecordSummary, open: () -> Unit) {
    OutlinedCard(onClick = open, modifier = Modifier.fillMaxWidth().testTag("stats-draft-${draft.id}")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(draft.podName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statsDraftLine(draft), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** LOB-281 (owner, 2026-11-30): what a kept draft's dialog shows: [Loading] until both the draft and its set's card ratings
 * are read, [Failed] (with Retry) when either can't be, then [Ready]: the whole draft at once, with its ratings. */
sealed class StatsDraftReview {
    data object Loading : StatsDraftReview()
    /** [text]: what couldn't be read; [draft]: the kept draft itself (else its card ratings). */
    data class Failed(val text: String, val draft: Boolean) : StatsDraftReview()
    data class Ready(val record: DraftRecord, val ratings: DraftBotRatings) : StatsDraftReview()
}

/** LOB-281: the dialog's words when the kept draft itself can't be read: the Picks' or the draft history's. */
fun statsDraftFailure(mode: DraftMode) = if (podHasPicksView(mode)) "Couldn't load the picks" else "Couldn't load the draft history"

/** LOB-281 (owner, 2026-11-30): the dialog's words when the card ratings can't be read (no card records here yet, or reading
 * them failed). */
const val STATS_DRAFT_RATINGS_FAILURE = "Couldn't load the card ratings"

/**
 * LOB-281 (owner, 2026-11-30): what kept draft [draft]'s dialog shows with its [record] read so far and its set's card
 * ratings as card records gave them ([ratings], by set code: no entry while being read, null for none); [readsRatings]:
 * whether this device reads card ratings at all. The draft failing comes first, then its ratings; then either on its way.
 */
fun statsDraftReview(draft: DraftRecordSummary, record: HistoryList<DraftRecord>?, readsRatings: Boolean,
    ratings: Map<String, DraftBotRatings?>): StatsDraftReview {
    val value = record?.value
    if (value == null && record?.failed == true) return StatsDraftReview.Failed(statsDraftFailure(draft.settings.mode), draft = true)
    // A kept draft always has a set with ratings (LOB-279); without one, or without card records to read them from, none come
    val set = podBotRatingsSet(draft.source)
    if (set == null || !readsRatings || (set in ratings && ratings[set] == null))
        return StatsDraftReview.Failed(STATS_DRAFT_RATINGS_FAILURE, draft = false)
    val table = ratings[set]
    return if (value == null || table == null) StatsDraftReview.Loading else StatsDraftReview.Ready(value, table)
}

/**
 * LOB-281: kept draft [draft]'s draft history, the pod's own dialog (DRF-165, Arena's DRF-289; Winston, Winchester, Grid,
 * Rochester and Rotisserie its Picks, DRF-160, with "Your picks" first, DRF-333) on what the server kept ([record], read on
 * opening): its seating and players, and its card ratings (DRF-315: the draft was kept for having them; asked for through
 * [filters] by the caller as it opens). Owner, 2026-11-30: "Loading…" until both the draft and its ratings are read, then all
 * of it at once; either failing says so with Retry.
 */
@Composable
fun StatsDraftHistory(draft: DraftRecordSummary, record: HistoryList<DraftRecord>?, me: String, filters: PodCardFilters?,
    retry: () -> Unit, dismiss: () -> Unit) {
    // The tap opening it asked for its card ratings (StatsDraftsTab), so a failure of an earlier opening isn't shown first
    val set = podBotRatingsSet(draft.source)
    val review = statsDraftReview(draft, record, filters?.readsRatings == true, filters?.ratings.orEmpty())
    val ready = review as? StatsDraftReview.Ready
    val failed = review as? StatsDraftReview.Failed
    val table = ready?.ratings
    val ratings = remember(table) { table?.let(::PodHistoryRatings) }
    LaunchedEffect(draft.id, review::class, failed?.text) {
        AppLog.info("history", "Kept draft ${draft.id.take(8)} history: " + when (review) {
            is StatsDraftReview.Ready -> "shown with card ratings ($ratings)"
            is StatsDraftReview.Loading -> "Loading… until " + listOfNotNull("the draft".takeIf { record?.value == null },
                "card ratings of $set".takeIf { set != null && filters?.ratings?.get(set) == null }).joinToString(" and ") + " read"
            is StatsDraftReview.Failed -> "'${review.text}': " + when {
                review.draft -> "the draft couldn't be read"
                set == null -> "its pod isn't of one set with card ratings"
                filters?.readsRatings != true -> "no card records here"
                else -> "card records gave no ratings of $set (not installed yet, or the read failed)"
            }
        })
    }
    val again = {
        AppLog.info("history", "Kept draft ${draft.id.take(8)}: Retry after '${failed?.text}'")
        if (record?.failed == true) retry()
        if (set != null) filters?.loadRatings(set)
    }
    val value = ready?.record
    val failure = failed?.text ?: statsDraftFailure(draft.settings.mode)
    // LOB-281 (owner, 2026-11-27): Winston, Winchester, Grid, Rochester and Rotisserie open their own Picks (DRF-160)
    if (podHasPicksView(draft.settings.mode)) {
        val picks = remember(value, me) { value?.let { podOpponentPicks(it, me) } }
        val definitions = remember(value) { value?.history?.definitions.orEmpty().associate { it.digest to it.definition } }
        // DRF-333 (owner, 2026-11-30): only the kept draft's dialog has "Your picks"; the pod's own Picks (DRF-160) don't
        val yourPicks = remember(value, me, ratings) {
            if (value == null || ratings == null) null
            else PodYourPicks(value, value.summary.players.firstOrNull { it.accountId == me } ?: AccountIdentity(me, "You"), ratings)
        }
        LaunchedEffect(draft.id, value != null) {
            if (value != null) AppLog.info("history", "Kept draft ${draft.id.take(8)} picks (${draft.settings.mode.name.lowercase()}): " +
                "${value.takes.size} takes, ${picks.orEmpty().joinToString { "${it.account.accountId.take(8)} ${it.cards.size} (${it.cards.count { c -> c == null }} unseen)" }}; " +
                "Your picks: ${value.review.size}" +
                if (value.pool.isEmpty()) "" else ", a pool of ${value.pool.size}")
        }
        PodPicksDialog(picks, definitions, ratings, failed = failed != null, retry = again, yourPicks = yourPicks, failure = failure,
            dismiss = dismiss)
        return
    }
    val columns = rememberPodHistoryColumns(podHistoryPackSize(draft.settings, draft.source))
    PodHistoryDialog(draft.podId, value?.history, failed != null, emptyMap(), columns.count, draft.players, me, again,
        arena = draft.settings.takeIf { it.mode == DraftMode.ARENA }?.let { it to draft.source.kind }, ratings = ratings,
        failure = failure, dismiss = dismiss)
}
