package org.asyncttwiz.protocol

import kotlinx.serialization.Serializable

/**
 * LOB-286 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): one submitted pod deck's drafted cards (the
 * member's whole pool) by colour, in [DraftColours] order: [main] how many of each went to Main (a drafted basic land in the basics too,
 * DRF-093), [side] how many didn't (Side and Maybe), a multicoloured card counted in each of its colours; [cards] how many cards were
 * counted, each once (the whole a colour's share is of). The server keeps it from the submit on, also after the pod is deleted.
 * [podId] the pod's, which may be gone; [mode] the pod's draft mode (null: not known, a deck kept before 2026-12-15 from its draft
 * deck alone); [submittedAt] (ISO-8601) when it was submitted; [members] the account ids of the pod's members then.
 */
@Serializable data class PodDeckColours(val podId: String, val mode: DraftMode?, val submittedAt: String, val members: List<String>,
    val main: List<Int>, val side: List<Int>, val cards: Int)

/** LOB-286: a submitted deck's counts ([PodDeckColours.main], [PodDeckColours.side], [PodDeckColours.cards]). */
data class DraftColourCounts(val main: List<Int>, val side: List<Int>, val cards: Int)

/**
 * LOB-286: the colours Stats counts drafted cards in, by the card's colours (CR 105.2, 202.2: its mana cost's coloured symbols,
 * CR 204: its colour indicator; a split card's both halves, CR 709.4; an adventurer card its own, CR 715.4; a double-faced card its
 * front face's, CR 712.8a): each of the five colours it has (a multicoloured card in each of them, owner 2026-12-17), or [COLOURLESS]
 * with none (lands and artifacts without coloured symbols). Not the colour identity: a land that taps for {G} is colourless.
 */
object DraftColours {
    /** The five colours' letters, in their counts' order. */
    const val ORDER = "WUBRG"
    /** The counts' number: the five colours' (0 white … 4 green), then [COLOURLESS]'s. */
    const val COUNT = 6
    const val COLOURLESS = 5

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

    /** The counts [card] goes in: each of its colours' (0 white … 4 green), or [COLOURLESS] alone. */
    fun places(card: CardDefinition): List<Int> = colours(card).map { ORDER.indexOf(it) }.ifEmpty { listOf(COLOURLESS) }

    /**
     * A submitted [build]'s Main and not-Main counts per colour of its drafter's [pool] (copy ids), [places] giving a copy's
     * (null: a copy whose card isn't known, left out): Main its Main copies and the drafted basic lands in its basics
     * ([PodDeckBuild.landed]), the rest of the pool not; a multicoloured card in each of its colours.
     */
    fun counts(build: PodDeckBuild, pool: List<String>, places: (String) -> List<Int>?): DraftColourCounts {
        val main = IntArray(COUNT); val side = IntArray(COUNT)
        var cards = 0
        val inMain = build.copies.filter { it.category == PodDeckCategory.MAIN }.map { it.copyId }.toSet() + build.landed
        for (copy in pool) {
            val at = places(copy) ?: continue
            cards++
            for (place in at) if (copy in inMain) main[place]++ else side[place]++
        }
        return DraftColourCounts(main.toList(), side.toList(), cards)
    }
}
