package org.asyncttwiz.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * DRF-069: a member's choice made before Confirm in a draft mode without pack marks: private local intent, kept on the server
 * per member and draft attempt (like [DraftMarks]) so it survives tab switches, app restarts and the member's other devices.
 * Each choice names the turn it was made at; once that turn has moved on it is no longer possible and is dropped
 * ([unavailable]). A restored choice is never confirmed by itself.
 */
@Serializable sealed interface DraftChoice {
    /** Grid (DRF-083): [line] of grid [gridId], chosen while [picks] selections had been made on it. */
    @Serializable @SerialName("line") data class Line(val gridId: String, val picks: Int, val line: GridLine) : DraftChoice
    /**
     * Rotisserie (DRF-152, DRF-164): [card] of the pool at the draft's [turn], to pick on your turn or to queue on another's.
     * Rochester (DRF-155): [card] of pack [packId] at that pack's [turn] (its picks so far).
     */
    @Serializable @SerialName("card") data class Card(val turn: Int, val card: String, val packId: String? = null) : DraftChoice
    /** Winchester (DRF-159): [pile] of table [table] (zero-based), at that table's [turn]. */
    @Serializable @SerialName("pile") data class Pile(val table: Int, val turn: Int, val pile: Int) : DraftChoice

    /**
     * Why this choice can no longer be made in the caller's [grid] or [limited] view of the draft (the grid, pack, pile or
     * turn moved on), in words for the logs; null while it still can.
     */
    fun unavailable(grid: PodGridView?, limited: LimitedView?): String? = when (this) {
        is Line -> {
            val head = grid?.publicView?.grids?.firstOrNull { it.id == grid.mine.headGridId && it.currentPlayer == grid.mine.player }
            val board = grid?.publicView?.grids?.firstOrNull { it.id == gridId }
            when {
                grid == null -> "not a Grid draft"
                board == null -> "grid $gridId is no longer open"
                head?.id != gridId -> "grid ${board.number} is not your pick now"
                grid.publicView.log.count { it.gridId == gridId } != picks -> "grid ${board.number} moved on"
                line.positions().none { board.positions.getOrNull(it) != null } -> "${line.type.name.lowercase()} ${line.index + 1} " +
                    "of grid ${board.number} is empty"
                else -> null
            }
        }
        is Card -> when {
            limited == null || limited.finished -> "the draft is over"
            packId == null -> when {
                limited.mode != DraftMode.ROTISSERIE -> "not a Rotisserie draft"
                limited.turn != turn -> "the turn moved on (turn $turn, now ${limited.turn})"
                limited.board.none { it.copy.id == card && it.pickedBy == null } -> "card $card is taken"
                limited.currentPlayer != limited.player && limited.pickQueue.any { it.id == card } -> "card $card is already queued"
                else -> null
            }
            else -> {
                val pack = limited.packs.firstOrNull { it.id == packId }
                when {
                    limited.mode != DraftMode.ROCHESTER -> "not a Rochester draft"
                    pack == null -> "pack $packId is no longer open"
                    pack.picks != turn -> "pack ${pack.number} moved on (pick $turn, now ${pack.picks})"
                    pack.currentPlayer != limited.player -> "pack ${pack.number} is not your pick"
                    pack.slots.none { it.copy.id == card && it.pickedBy == null } -> "card $card is taken"
                    else -> null
                }
            }
        }
        is Pile -> {
            val at = limited?.tables?.getOrNull(table)
            when {
                limited == null || limited.finished -> "the draft is over"
                limited.mode != DraftMode.WINCHESTER -> "not a Winchester draft"
                at == null -> "no table ${table + 1}"
                at.turn != turn -> "table ${table + 1} moved on (turn $turn, now ${at.turn})"
                at.currentPlayer != limited.player -> "table ${table + 1} is not your pick"
                at.piles.getOrNull(pile).isNullOrEmpty() -> "pile ${pile + 1} of table ${table + 1} is empty"
                else -> null
            }
        }
    }

    /** The choice in brief, for the logs: "grid row 2", "card c1 at turn 4", "table 1 pile 3". */
    fun describe(): String = when (this) {
        is Line -> "${line.type.name.lowercase()} ${line.index + 1} of grid $gridId at pick $picks"
        is Card -> "card $card" + (packId?.let { " of pack $it" } ?: "") + " at turn $turn"
        is Pile -> "pile ${pile + 1} of table ${table + 1} at turn $turn"
    }
}

/**
 * PUT /v1/pods/{id}/draft/choice (DRF-069): saves the caller's unconfirmed Grid, Rochester, Rotisserie or Winchester choice
 * for the current attempt; null clears it. Refused (409 choice_unavailable) when it is no longer possible; latest wins. Not
 * request-identified, like [SetPodDraftMarks]: it is local intent, cleared by the caller's next move there.
 */
@Serializable data class SetPodDraftChoice(val draftAttemptId: String, val choice: DraftChoice? = null)
