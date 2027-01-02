package org.asyncttwiz.protocol.game

import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent.PilePicked
import arcanum.engine.state.CardId
import arcanum.engine.state.ObjectId
import kotlinx.serialization.Serializable

/**
 * STK-297: the piles picked at random by one spell or ability ([item]; null: none known), one of each player's (CR 700.3), as the panel
 * shows them ([GameDevice.Reveal.piles]): the [picks] in the order made.
 */
@Serializable
data class PilePicks(val picks: List<PilePicked>, val item: ObjectId?) {
    /** The cards of all the piles, each once. */
    val cards: List<CardId> get() = picks.flatMap { it.separated.piles.flatten() }.mapNotNull { (it as? ObjectId.Card)?.card }.distinct()

    /** Every player's piles and the pick, for the logs, which name the cards only by id. */
    val said: String get() = picks.joinToString("; ") { p -> "${p.separated.player.value.take(8)} ${p.separated.piles}, Pile ${p.picked + 1} picked" }

    companion object {
        /** The picks made in [event], those of one spell or ability together. */
        fun madeIn(event: GameEvent): List<PilePicks> = event.engine?.changes.orEmpty().filterIsInstance<Change.Happened>()
            .mapNotNull { c -> (c.event as? PilePicked)?.let { c.by?.item to it } }
            .groupBy({ it.first }, { it.second }).map { (item, picks) -> PilePicks(picks, item) }
    }
}
