package org.asyncttwiz.protocol.game

import arcanum.engine.Host
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerId
import arcanum.engine.state.status

/**
 * The engine state behind a board shown for a game played on engine state (I-D54 item 2, I-D56 step C): a snapshot of
 * the full information [state] and the [table] state at the shown point, and who looks at it ([viewer]; I-D27: what is
 * shown comes from [Host.visible]; [visible], when given, is what it gives [viewer] on [state] as it is now, so it isn't
 * worked out again). Equal only to itself.
 *
 * Every engine reader of a board ([org.asyncttwiz.protocol.BoardState.engine]) takes its state from here: the full
 * state, of which a player is shown only what [visible] allows (hidden information is display). [everyChoice]: whether the
 * game asks [actor] every choice of theirs as they act next ([GameDevice.everyChoice]); null: as [state] has it. [actor]: whose device shows it, another
 * player than [viewer] while they see the table from the side of the player whose decisions they make ([GameDevice.seat]).
 */
class EngineView(state: GameState, val table: TableState, val viewer: PlayerId, visible: Set<ObjectId>? = null, everyChoice: Boolean? = null,
    val actor: PlayerId = viewer) {
    /** The full information state (a snapshot: never changed). */
    val state: GameState = state.deepCopy()

    /** The state [actor]'s own next action begins from: [state], asked every choice or not as their event will have it ([EventBuilder.everyChoice]). What the
     * table works out ahead of the action (a cast, a declaration) runs on it, so it meets the same questions. */
    val acting: GameState = everyChoice?.let { Host.askEveryChoice(this.state, actor, it) }
        ?.let { change -> this.state.deepCopy().also { copy -> copy.apply(change) } } ?: this.state

    /** A copy of the full information state. */
    fun copy(): GameState = state.deepCopy()

    /** Whether [viewer] may see [id] (I-D27 display rule). */
    fun visible(id: ObjectId): Boolean = id in visibleIds
    private val visibleIds: Set<ObjectId> by lazy { visible ?: Host.visible(state, viewer) }

    /** SYS-074: the merged creature whose own card and topmost other one [card] is one of, with the other one: on the table the two carry each other's
     * picture, so that the card in front shows the creature. Null for any other card. */
    private fun swapped(card: CardId): Pair<GameObject, CardId>? = state.battlefield.firstNotNullOfOrNull { id ->
        val o = state.obj(id) ?: return@firstNotNullOfOrNull null
        val top = o.statuses.status<ObjectStatus.Merged>()?.above?.firstOrNull()?.id?.card ?: return@firstNotNullOfOrNull null
        when (card) { o.card -> o to top; top -> o to o.card; else -> null }
    }

    /** The table's card that carries the picture of [card] ([swapped]; the other way round, the card whose picture the table's [card] carries). */
    fun pictured(card: CardId): CardId = swapped(card)?.second ?: card

    /** TBL-255 (CR 708.5, 731.2e): whether [viewer] may know the card whose picture the table's card [id] carries: a merged creature's cards are each face up or down
     * by themselves. */
    fun pictureVisible(id: ObjectId.Card): Boolean {
        val (whole, other) = swapped(id.card) ?: return visible(id)
        if (other == whole.card) return whole.ownCardSeen(visibleIds)
        val top: ObjectId? = whole.statuses.status<ObjectStatus.Merged>()?.above?.firstOrNull()?.id
        return top != null && top in visibleIds
    }
}
