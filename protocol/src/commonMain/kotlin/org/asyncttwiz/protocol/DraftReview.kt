package org.asyncttwiz.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DRF-333 (owner, 2026-11-30: "you need to see the whole grid as it was when you were picking"): one of the drafter's own
 * picks of a kept Winston, Winchester, Grid, Rochester or Rotisserie draft (LOB-279) with what they could choose from at
 * that moment, for "Your picks" in Stats' Drafts (LOB-281).
 */
@Serializable sealed interface DraftReviewPick {
    /**
     * DRF-334: Grid [number] (one-based across the draft) as it was when the drafter picked: its nine [slots] (a card
     * taken before carries its picker; the cards taken after show untaken; an empty position has no card) and the
     * selections made on this board up to the drafter's own, oldest first: the drafter's is the last.
     */
    @Serializable @SerialName("grid") data class Grid(val number: Int, val slots: List<GridPublicSlot>,
        val picks: List<GridPublicPickLog>) : DraftReviewPick

    /** DRF-335: Rochester pack [pack] (its number) at the drafter's pick [pick] (one-based in the pack): the [cards] still in
     * it, as opened, and the one they [kept]. */
    @Serializable @SerialName("rochester") data class Rochester(val pack: Int, val pick: Int, val cards: List<DraftCopy>,
        val kept: String) : DraftReviewPick

    /** DRF-336: the drafter's Winchester pick [pick] (one-based, of their own) at table [table] (zero-based): every pile then
     * ([piles], one per pile, empty ones included), the one taken marked. */
    @Serializable @SerialName("winchester") data class Winchester(val pick: Int, val table: Int,
        val piles: List<DraftReviewPile>) : DraftReviewPick

    /** DRF-337: the drafter's Winston pick [pick] (one-based, of their own) at table [table]: each pile they looked at in that
     * turn, in order, as they saw it ([piles], the taken one marked), and the card drawn from the stack ([drawn]) after
     * passing them all. */
    @Serializable @SerialName("winston") data class Winston(val pick: Int, val table: Int, val piles: List<DraftReviewPile>,
        val drawn: DraftCopy? = null) : DraftReviewPick

    /** DRF-338: the drafter's Rotisserie pick [pick] (one-based, of the whole draft): the [card] taken, with [before] picks of
     * the draft made before it; the cards still free then are the kept draft's pool without those picks' cards. */
    @Serializable @SerialName("rotisserie") data class Rotisserie(val pick: Int, val card: DraftCopy, val before: Int) : DraftReviewPick
}

/** One pile of a Winston or Winchester pick (DRF-336, DRF-337): its zero-based number, its cards bottom first, and whether
 * the drafter took it. */
@Serializable data class DraftReviewPile(val pile: Int, val cards: List<DraftCopy>, val taken: Boolean = false)

/** DRF-333: what "Your picks" needs of a draft, made by the server from the pod's draft state when a draft is kept. */
object DraftReview {
    /** [player]'s own picks of a Rochester, Rotisserie, Winston or Winchester draft, in order; none for Sealed. */
    fun limited(state: LimitedDraftState, player: String): List<DraftReviewPick> {
        val copies = state.copies.associateBy { it.id }
        val own = state.log.withIndex().filter { it.value.player == player }
        return when (state.settings.mode) {
            DraftMode.ROCHESTER -> own.mapNotNull { (_, take) ->
                val pack = state.packs.firstOrNull { it.id == take.packId } ?: return@mapNotNull null
                val card = take.cards.single()
                val at = pack.picked.indexOf(card).takeIf { it >= 0 } ?: return@mapNotNull null
                val gone = pack.picked.take(at).toSet()
                DraftReviewPick.Rochester(pack.number, at + 1, pack.cards.filter { it !in gone }.map(copies::getValue), card)
            }
            DraftMode.ROTISSERIE -> own.map { (index, take) ->
                DraftReviewPick.Rotisserie(index + 1, copies.getValue(take.cards.single()), index)
            }
            DraftMode.WINCHESTER -> own.mapIndexed { number, (_, take) ->
                DraftReviewPick.Winchester(number + 1, take.table, take.piles.map { pile ->
                    DraftReviewPile(pile.pile, pile.cards.map(copies::getValue), taken = pile.pile == take.pile)
                })
            }
            DraftMode.WINSTON -> own.mapIndexed { number, (_, take) ->
                DraftReviewPick.Winston(number + 1, take.table, take.piles.map { pile ->
                    DraftReviewPile(pile.pile, pile.cards.map(copies::getValue), taken = !take.fromStack && pile.pile == take.pile)
                }, drawn = take.cards.singleOrNull()?.takeIf { take.fromStack }?.let(copies::getValue))
            }
            else -> emptyList()
        }
    }

    /** Rotisserie: the whole face-up pool, in dealt order (DRF-338: what was free at each pick); empty for the other modes. */
    fun pool(state: LimitedDraftState): List<DraftCopy> {
        if (state.settings.mode != DraftMode.ROTISSERIE) return emptyList()
        val copies = state.copies.associateBy { it.id }
        return state.board.map(copies::getValue)
    }

    /** DRF-334: [player]'s own picks of a Grid draft, in order, each grid as it was when they picked. */
    fun grid(state: GridState, player: String): List<DraftReviewPick> {
        val view = GridEngine.publicView(state, player)
        val boards = (view.grids + view.finishedGrids).associateBy { it.id }
        val stages = boards.mapValues { (_, board) -> gridBoardStages(board, view.log) }
        return view.log.filter { it.player == player && it.line != null }.mapNotNull { mine ->
            val board = boards[mine.gridId] ?: return@mapNotNull null
            val stage = stages.getValue(mine.gridId).firstOrNull { mine in it.picks } ?: return@mapNotNull null
            val picks = stage.picks.take(stage.picks.indexOf(mine) + 1).map { it.copy(discarded = emptyList()) }
            val taken = picks.flatMap { pick -> pick.kept.map { it.id } }.toSet()
            DraftReviewPick.Grid(board.number, stage.slots.map { slot ->
                if (slot.pickedBy != null && slot.copy?.id !in taken) GridPublicSlot(slot.copy, null, slot.refill) else slot
            }, picks)
        }
    }
}

/** Every card this pick shows (DRF-333): the definitions a kept draft sends with it, the art the view prefetches. */
val DraftReviewPick.cards: List<DraftCopy> get() = when (this) {
    is DraftReviewPick.Grid -> slots.mapNotNull { it.copy } + picks.flatMap { it.kept }
    is DraftReviewPick.Rochester -> cards
    is DraftReviewPick.Winchester -> piles.flatMap { it.cards }
    is DraftReviewPick.Winston -> piles.flatMap { it.cards } + listOfNotNull(drawn)
    is DraftReviewPick.Rotisserie -> listOf(card)
}
