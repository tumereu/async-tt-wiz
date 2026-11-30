package org.asyncttwiz.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.*

/**
 * DRF-333 (owner, 2026-11-30): "Your picks" of a Winston, Winchester, Grid, Rochester or Rotisserie draft kept in Stats
 * (LOB-281): the kept draft's [record] and its drafter [me], whose own picks it lists with what they could choose from.
 */
class PodYourPicks(val record: DraftRecord, val me: AccountIdentity)

/** How many of the best-rated cards still free a Rotisserie pick of "Your picks" shows (DRF-338). */
const val POD_REVIEW_ROTISSERIE_BEST = 15

/** DRF-333: a pick's header in "Your picks": "Grid 4/18 · Your pick", "Pack 2 · Pick 3", "Pick 12" ("Pick 5 · Table 2" at one of
 * several Winston or Winchester tables). */
fun podReviewHeader(pick: DraftReviewPick, settings: DraftSettings): String {
    fun table(index: Int) = if (settings.tables > 1) " · Table ${index + 1}" else ""
    return when (pick) {
        is DraftReviewPick.Grid -> "Grid ${pick.number}/${settings.grids} · Your pick"
        is DraftReviewPick.Rochester -> "Pack ${pick.pack} · Pick ${pick.pick}"
        is DraftReviewPick.Winchester -> "Pick ${pick.pick}" + table(pick.table)
        is DraftReviewPick.Winston -> "Pick ${pick.pick}" + table(pick.table)
        is DraftReviewPick.Rotisserie -> "Pick ${pick.pick}"
    }
}

/** DRF-336, DRF-337: a pile's label in "Your picks": "Pile 2 · 3 cards · taken" (Winchester), "Pile 1 · passed" (Winston). */
fun podReviewPileLabel(pile: DraftReviewPile, winston: Boolean): String = "Pile ${pile.pile + 1}" + when {
    winston -> if (pile.taken) " · taken" else " · passed"
    else -> " · ${pile.cards.size} ${if (pile.cards.size == 1) "card" else "cards"}" + if (pile.taken) " · taken" else ""
}

/** DRF-338: [rank] as "Best available", "2nd best available", "7th best available". */
fun podReviewRankText(rank: Int): String {
    if (rank == 1) return "Best available"
    val suffix = if (rank % 100 in 11..13) "th" else when (rank % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$rank$suffix best available"
}

/** DRF-338: a Rotisserie pick's view: the [best] rated cards still free then, best first, whether the pick is among them
 * ([pickShown]) and its [rank] among all the free cards by rating (null for a card without a rating). */
data class PodReviewRotisserie(val best: List<DraftCopy>, val rank: Int?, val pickShown: Boolean)

/**
 * DRF-338: what Rotisserie [pick] of [record] shows with card [ratings]: the [POD_REVIEW_ROTISSERIE_BEST] best-rated cards free
 * at that pick (the kept pool without the cards of the picks made before it) and the pick's rank among the free cards; null
 * without ratings (only the pick shows).
 */
fun podReviewRotisserie(pick: DraftReviewPick.Rotisserie, record: DraftRecord, definitions: Map<String, CardDefinition>,
    ratings: PodHistoryRatings?): PodReviewRotisserie? {
    if (ratings == null) return null
    val gone = record.takes.take(pick.before).flatMap { take -> take.cards.mapNotNull { it?.id } }.toSet()
    val free = record.pool.filter { it.id !in gone }
    fun rating(copy: DraftCopy) = ratings.rating(definitions[copy.definition])
    val best = ratings.byRating(free.filter { rating(it) != null }) { definitions[it.definition] }.take(POD_REVIEW_ROTISSERIE_BEST)
    val rank = rating(pick.card)?.let { mine -> 1 + free.count { (rating(it) ?: Int.MIN_VALUE) > mine } }
    return PodReviewRotisserie(best, rank, best.any { it.id == pick.card.id })
}

/** DRF-333: a pick's header with a Rotisserie pick's rank ("Pick 12 · 7th best available", DRF-338). */
fun podReviewHeader(pick: DraftReviewPick, settings: DraftSettings, rotisserie: PodReviewRotisserie?): String =
    podReviewHeader(pick, settings) + (rotisserie?.rank?.let { " · ${podReviewRankText(it)}" } ?: "")

/** DRF-070: every card "Your picks" shows, pick by pick (a Rotisserie's free cards are its pool). */
fun podReviewPrefetchCards(review: PodYourPicks): List<DraftCopy> = review.record.review.flatMap { it.cards } + review.record.pool

/**
 * DRF-333: "Your picks": each of your picks in order under its header (a divider between them) with what you could choose from
 * then, your pick marked as kept (green border and ✓); with card [ratings] each rated card's chip, the citation first
 * (DRF-317) and with [byRating] each pack's and pile's cards best first (DRF-316). Holding a card inspects it ([preview]).
 */
@Composable
fun PodYourPicksList(review: PodYourPicks, definitions: Map<String, CardDefinition>, ratings: PodHistoryRatings?,
    byRating: PodHistoryRatings?, preview: PodLimitedPreview, modifier: Modifier = Modifier) {
    val record = review.record
    val settings = record.summary.settings
    val members = record.summary.players
    val colors = remember(record) { podGridColors(record.history.seating, review.me.accountId) }
    val rotisserie = remember(record, definitions, ratings) {
        record.review.associateWith { pick -> (pick as? DraftReviewPick.Rotisserie)?.let { podReviewRotisserie(it, record, definitions, ratings) } }
    }
    LazyVerticalGrid(GridCells.Fixed(4), modifier.fillMaxWidth().testTag("pod-your-picks-cards"),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // DRF-317 (owner, 2026-11-25): 17Lands asks for a citation in sight wherever its numbers show
        if (ratings != null) item(span = { GridItemSpan(maxLineSpan) }, key = "ratings-citation") { PodRatingsCitation() }
        if (record.review.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
            Text("No picks yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        record.review.forEachIndexed { index, pick ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "header-$index") {
                Column {
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(podReviewHeader(pick, settings, rotisserie[pick]), Modifier.testTag("pod-your-picks-header-$index"),
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            val tag = "pod-your-picks-$index"
            fun LazyGridScope.cards(cards: List<DraftCopy>, kept: (DraftCopy) -> Boolean, key: String, sort: Boolean = true) =
                items(if (sort) podHistoryRatingOrder(cards, definitions, byRating) else cards, key = { "$key-${it.id}" }) { copy ->
                    PodHistoryCard(copy, definitions[copy.definition], PodPickMark.KEEP.takeIf { kept(copy) }, false, false,
                        "$tag-${copy.id}", preview, ratings)
                }
            fun LazyGridScope.label(text: String, key: String) = item(span = { GridItemSpan(maxLineSpan) }, key = key) {
                Text(text, Modifier.padding(top = 2.dp).testTag(key), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (pick) {
                is DraftReviewPick.Grid -> item(span = { GridItemSpan(maxLineSpan) }, key = "$tag-grid") {
                    PodGridReviewBoard(pick, definitions, members, colors, ratings, "$tag-grid",
                        inspect = { copy, open -> preview.hold(copy, open) }, inspectScroll = { preview.scroll.dispatchRawDelta(it) })
                }
                // DRF-335: the pack's cards at your turn, sorted like Build columns
                is DraftReviewPick.Rochester -> cards(podHistoryOrder(pick.cards, definitions), { it.id == pick.kept }, tag)
                is DraftReviewPick.Winchester -> pick.piles.filter { it.cards.isNotEmpty() }.forEach { pile ->
                    label(podReviewPileLabel(pile, winston = false), "$tag-pile-${pile.pile}")
                    cards(pile.cards, { pile.taken }, "$tag-pile-${pile.pile}")
                }
                is DraftReviewPick.Winston -> {
                    pick.piles.forEach { pile ->
                        label(podReviewPileLabel(pile, winston = true), "$tag-pile-${pile.pile}")
                        cards(pile.cards, { pile.taken }, "$tag-pile-${pile.pile}")
                    }
                    pick.drawn?.let { drawn ->
                        label("Top of the stack · taken", "$tag-drawn")
                        cards(listOf(drawn), { true }, "$tag-drawn")
                    }
                }
                is DraftReviewPick.Rotisserie -> {
                    val shown = rotisserie[pick]
                    // DRF-338: the best-rated cards free then, best first, your pick among them or after them
                    if (shown != null) cards(shown.best, { it.id == pick.card.id }, "$tag-best", sort = false)
                    if (shown == null || !shown.pickShown) {
                        if (shown != null) label("Your pick", "$tag-pick")
                        cards(listOf(pick.card), { true }, "$tag-pick")
                    }
                }
            }
        }
    }
}
