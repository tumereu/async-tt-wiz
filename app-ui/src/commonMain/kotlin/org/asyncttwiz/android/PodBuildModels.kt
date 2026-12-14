package org.asyncttwiz.android

import org.asyncttwiz.protocol.*

data class PodBuildTile(
    val digest: String,
    val copyIds: List<String>,
    val definition: CardDefinition?,
    val colors: Set<DraftColor>,
)

fun podBuildColumns(
    build: PodDeckBuild,
    category: PodDeckCategory,
    copies: Map<String, DraftCopy>,
    definitions: Map<String, CardDefinition>,
    columns: Int,
): List<List<PodBuildTile>> {
    val tiles = build.copies.filter { it.category == category }.groupBy {
        copies[it.copyId]?.definition ?: "missing:${it.copyId}"
    }.map { (digest, entries) ->
        PodBuildTile(digest, entries.map { it.copyId }, definitions[digest],
            copies[entries.first().copyId]?.colors.orEmpty())
    }
    val grouped = tiles.groupBy { it.definition?.let { card -> PodDeckColumns.bucket(columns, card) } ?: 1 }
    return PodDeckColumns.buckets(columns).indices.map { index ->
        grouped[index].orEmpty().sortedWith { a, b ->
            val first = a.definition
            val second = b.definition
            if (first == null && second == null) a.digest.compareTo(b.digest)
            else if (first == null) 1
            else if (second == null) -1
            else PodDeckColumns.comparator { card -> if (card === first) a.colors else b.colors }.compare(first, second)
        }
    }
}

fun podBuildCount(build: PodDeckBuild, category: PodDeckCategory): Int =
    build.copies.count { it.category == category }

/** "Main X + Y = Z": X nonland pool cards, Y every land in Main (drafted lands and basics). */
fun podBuildMainTitle(build: PodDeckBuild, copies: Map<String, DraftCopy>, definitions: Map<String, CardDefinition>): String =
    podBuildLandTitle("Main", build, PodDeckCategory.MAIN, build.basics, copies, definitions)

/** Same nonland + lands split as Main; a plain count while Side has no lands at all. DRF-094, DRF-025 (owner, 2026-12-04): with
 * a [sideboardLimit] it ends with " / limit", the total compared with it being the one the deck rules count. */
fun podBuildSideTitle(build: PodDeckBuild, copies: Map<String, DraftCopy>, definitions: Map<String, CardDefinition>,
    sideboardLimit: Int? = null): String =
    podBuildLandTitle("Side", build, PodDeckCategory.SIDE, build.sideBasics, copies, definitions) +
        (sideboardLimit?.let { " / $it" } ?: "")

/** The section's drafted lands, basics apart. */
private fun podBuildDraftedLands(build: PodDeckBuild, category: PodDeckCategory, copies: Map<String, DraftCopy>,
    definitions: Map<String, CardDefinition>): Int = build.copies.filter { it.category == category }
    .count { entry -> copies[entry.copyId]?.definition?.let(definitions::get)?.let(::podStatsIsLand) == true }

/** DRF-103: the basics dialog's "Basics N · Lands M" of the section it edits, every land of the section in M. */
fun podBuildBasicsLine(build: PodDeckBuild, category: PodDeckCategory, copies: Map<String, DraftCopy>,
    definitions: Map<String, CardDefinition>): String {
    val basics = if (category == PodDeckCategory.SIDE) build.sideBasics else build.basics
    return "Basics ${basics.total} · Lands ${podBuildDraftedLands(build, category, copies, definitions) + basics.total}"
}

private fun podBuildLandTitle(label: String, build: PodDeckBuild, category: PodDeckCategory, basics: PodDeckBasics,
    copies: Map<String, DraftCopy>, definitions: Map<String, CardDefinition>): String {
    val cards = build.copies.filter { it.category == category }
    val drafted = podBuildDraftedLands(build, category, copies, definitions)
    val lands = drafted + basics.total
    return if (category == PodDeckCategory.SIDE && lands == 0L) "$label ${cards.size}"
        else "$label ${cards.size - drafted} + $lands = ${cards.size + basics.total}"
}

/** DRF-166: the card showing as the deck's cover: the chosen one while it is in Main or Side, else the first of them. */
fun podBuildCover(choices: List<String>, chosen: String?): String? = chosen?.takeIf { it in choices } ?: choices.firstOrNull()

fun podBuildSubmitEnabled(
    build: PodDeckBuild, copies: Map<String, DraftCopy>, sideboardLimit: Int?, editable: Boolean, canSubmit: Boolean,
): Boolean = editable && canSubmit && PodDeckRules.validate(build, copies.keys.toList(), sideboardLimit).isEmpty()

/** DRF-119 (owner, 2026-11-21, MT74XQ): why Submit stays locked while your own draft isn't done, in plain words, under
 * Build's deck; the deck rules' problems keep their own warning (DRF-094). */
fun podSubmitWaitText(wait: PodDraftWait): String = when (wait) {
    PodDraftWait.Picks -> "Submit opens after your last pick"
    PodDraftWait.Cards -> "Submit opens when your last cards arrive"
    PodDraftWait.Piles -> "Submit opens once the last pile is taken"
}

/** What Build's Submit is now and why (DRF-119, DRF-094), for the app log: each change of it is logged. */
fun podBuildSubmitState(build: PodDeckBuild, copies: Map<String, DraftCopy>, sideboardLimit: Int?, editable: Boolean,
    canSubmit: Boolean, submitted: Boolean, draftWait: PodDraftWait?): String {
    val issues = PodDeckRules.validate(build, copies.keys.toList(), sideboardLimit)
    return when {
        submitted -> "submitted"
        draftWait != null -> "locked, your own draft isn't done: \"${podSubmitWaitText(draftWait)}\""
        !canSubmit -> "locked, the draft isn't done"
        !editable -> "locked while a change is unconfirmed"
        issues.isNotEmpty() -> "locked by the deck rules: ${issues.joinToString { podBuildIssueText(it, sideboardLimit) }}"
        else -> "open"
    }
}

/** DRF-094: why a section's header warns, by the very rules Submit goes by ([podBuildSubmitEnabled], DRF-119); null when it
 * doesn't. Main warns under its minimum, Side over its limit. */
fun podBuildHeaderWarning(category: PodDeckCategory, build: PodDeckBuild, copies: Map<String, DraftCopy>, sideboardLimit: Int?): String? {
    val issue = when (category) {
        PodDeckCategory.MAIN -> PodDeckIssue.MAIN_TOO_SMALL
        PodDeckCategory.SIDE -> PodDeckIssue.SIDEBOARD_LIMIT
        PodDeckCategory.MAYBE -> return null
    }
    return issue.takeIf { it in PodDeckRules.validate(build, copies.keys.toList(), sideboardLimit) }?.let { podBuildIssueText(it, sideboardLimit) }
}

fun podBuildIssueText(issue: PodDeckIssue, sideboardLimit: Int?): String = when (issue) {
    PodDeckIssue.MAIN_TOO_SMALL -> "Main needs 40 cards"
    PodDeckIssue.DECK_TOO_LARGE -> "Main + Side including basics exceeds ${DeckValidation.MAX_CARDS} cards"
    PodDeckIssue.SIDEBOARD_LIMIT -> "Side exceeds its limit of $sideboardLimit cards"
    PodDeckIssue.NEGATIVE_BASICS -> "Basic counts must be at least 0"
    PodDeckIssue.UNKNOWN_COPY -> "Deck contains a card outside your pool"
    PodDeckIssue.DUPLICATE_COPY -> "A pool copy is used more than once"
    PodDeckIssue.MISSING_COPY -> "Every pool copy needs a category"
}

fun PodDeckCategory.podBuildLabel(): String = when (this) {
    PodDeckCategory.MAIN -> "Main"
    PodDeckCategory.SIDE -> "Side"
    PodDeckCategory.MAYBE -> "Maybe"
}

fun PodDeckBasics.podBuildValues(): List<Int> = listOf(plains, island, swamp, mountain, forest)

fun PodDeckBasics.podBuildAdjust(index: Int, delta: Int): PodDeckBasics {
    val values = podBuildValues().toMutableList()
    values[index] = (values[index].toLong() + delta).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    return PodDeckBasics(values[0], values[1], values[2], values[3], values[4])
}
