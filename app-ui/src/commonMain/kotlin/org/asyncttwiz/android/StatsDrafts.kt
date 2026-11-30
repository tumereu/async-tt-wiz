package org.asyncttwiz.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.*

/** LOB-280: the kept drafts [opponent] (an account id; null: All) was in, in their order. */
fun statsDrafts(drafts: List<DraftRecordSummary>, opponent: String?): List<DraftRecordSummary> =
    if (opponent == null) drafts else drafts.filter { draft -> draft.players.any { it.accountId == opponent } }

/** LOB-280: a kept draft's second line, its set's name and the date its drafter's own draft was done, "Test Set · 26 Nov 2026". */
fun statsDraftLine(draft: DraftRecordSummary): String =
    listOfNotNull(draft.source.setName ?: draft.source.setCode, draftDate(draft).takeIf { it.isNotEmpty() }).joinToString(" · ")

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
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp).testTag("stats-drafts"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
