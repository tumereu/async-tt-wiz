package org.asyncttwiz.protocol

import kotlinx.serialization.Serializable

/**
 * LOB-286 (owner, 2026-12-14): one submitted pod deck's drafted cards (the member's whole pool) by colour group, in
 * [DraftColours] order: [main] how many of each went to Main (a drafted basic land in the basics too, DRF-093), [side] how many
 * didn't (Side and Maybe). The server keeps it from the submit on, also after the pod is deleted. [podId] the pod's, which may
 * be gone; [mode] the pod's draft mode (null: not known, a deck kept before 2026-12-15 from its draft deck alone); [submittedAt]
 * (ISO-8601) when it was submitted; [members] the account ids of the pod's members then.
 */
@Serializable data class PodDeckColours(val podId: String, val mode: DraftMode?, val submittedAt: String, val members: List<String>,
    val main: List<Int>, val side: List<Int>)

/**
 * LOB-286: the colour groups Stats counts drafted cards in, by the card's colours (CR 105.2, 202.2: its mana cost's coloured
 * symbols, CR 204: its colour indicator; a split card's both halves, CR 709.4; an adventurer card its own, CR 715.4;
 * a double-faced card its front face's, CR 712.8a): one colour is that colour's group, two or more [MULTICOLOUR], none
 * (lands and artifacts without coloured symbols) [COLOURLESS]. Not the colour identity: a land that taps for {G} is colourless.
 */
object DraftColours {
    private const val ORDER = "WUBRG"
    /** The groups' count, and the two after the five colours' (0 white … 4 green). */
    const val COUNT = 7
    const val MULTICOLOUR = 5
    const val COLOURLESS = 6

    /** [card]'s colours as WUBRG letters. */
    fun colours(card: CardDefinition): String {
        val face = card.faces.firstOrNull() ?: return ""
        // A split card has both halves' characteristics (CR 709.4); an adventurer's Adventure doesn't count
        val split = card.layout == "split" || card.layout == "aftermath"
        val texts = listOf(face.manaCost, face.colorIndicator.orEmpty()) +
            if (split) face.parts.flatMap { listOf(it.manaCost, it.colorIndicator.orEmpty()) } else emptyList()
        // Mana symbols' letters ({W}, {W/U}, {2/R}, {G/P}) and a colour indicator's letters alike
        return ORDER.filter { letter -> texts.any { letter in it } }
    }

    /** [card]'s group (0 white … 4 green, [MULTICOLOUR], [COLOURLESS]). */
    fun group(card: CardDefinition): Int {
        val colours = colours(card)
        return when (colours.length) { 0 -> COLOURLESS; 1 -> ORDER.indexOf(colours[0]); else -> MULTICOLOUR }
    }

    /**
     * A submitted [build]'s Main and not-Main counts per group of its drafter's [pool] (copy ids), [group] giving a copy's
     * (null: a copy whose card isn't known, left out): Main its Main copies and the drafted basic lands in its basics
     * ([PodDeckBuild.landed]), the rest of the pool not.
     */
    fun counts(build: PodDeckBuild, pool: List<String>, group: (String) -> Int?): Pair<List<Int>, List<Int>> {
        val main = IntArray(COUNT); val side = IntArray(COUNT)
        val inMain = build.copies.filter { it.category == PodDeckCategory.MAIN }.map { it.copyId }.toSet() + build.landed
        for (copy in pool) {
            val at = group(copy) ?: continue
            if (copy in inMain) main[at]++ else side[at]++
        }
        return main.toList() to side.toList()
    }
}
