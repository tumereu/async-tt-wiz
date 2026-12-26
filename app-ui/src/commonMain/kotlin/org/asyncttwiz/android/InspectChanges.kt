package org.asyncttwiz.android

import org.asyncttwiz.automatum.ComputedBoard
import org.asyncttwiz.protocol.EnteredTurn
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.PlayZone

/**
 * TBL-104 (owner, 2026-11-06): what Inspect lists under a battlefield card, only what is changed on it or added to it, in
 * this order: its states ("Monstrous", "Ring-bearer: ...", TBL-133), its counters ("+1/+1 counter ×2", "loyalty counter
 * ×4": every counter, the one its corner shows too), damage ("3 damage"), each continuous effect without its
 * source ("+3/+3 until end of turn", "Flying", "Becomes blue": [ComputedBoard.effects], the source kept for pinned mode),
 * what those effects tell it it can't or must do ("Can't block until end of turn", TBL-134), what it is attached to and
 * "Entered this turn". A card with none of them has no lines. A card in exile lists its states and counters (ZON-094, a
 * suspended card's time counters, ZON-091); a spell on the Stack what effects tell it (TBL-134); any card off the battlefield
 * the colour an effect adds to every card (TBL-254), and nothing else.
 */
object InspectChanges {
    fun of(play: TableBoard, viewer: String, cards: List<PlayCard>, names: Map<String, String>): Map<String, List<InspectChange>> {
        val battlefield = play.board.containers.filter { it.zone == PlayZone.BATTLEFIELD }.flatMap { it.cards }.toSet()
        val exile = play.board.containers.filter { it.zone == PlayZone.EXILE }.flatMap { it.cards }.toSet()
        val computed = AutomatumBoards.compute(play, viewer)
        // TBL-254: the colour an effect adds to every card, wherever this one is
        val colors = computed.addedColors(cards.map { it.id }.filter { it !in battlefield }.distinct())
        if (colors.isNotEmpty()) AppLog.info("inspect", "Inspect of ${colors.keys.joinToString()} by ${viewer.take(8)}, off the battlefield: colours added to every card $colors")
        val exiled = cards.filter { it.id in exile }.distinctBy { it.id }.associate { card ->
            card.id to buildList {
                computed.exileStates[card.id].orEmpty().forEach { add(InspectChange(it)) }
                counters(card)
                colors[card.id].orEmpty().forEach { add(InspectChange(it.text, it.source)) }
            }
        }.filterValues { it.isNotEmpty() }
        // A spell on the Stack: its card stays in the zone it was cast from (STK-001); only a card on the Stack has lines here
        val spells = cards.filter { it.id !in exile && it.id !in battlefield }.distinctBy { it.id }.map { it.id }.let { ids ->
            val told = computed.restrictions(ids, viewer, names)
            ids.associateWith { id -> (colors[id].orEmpty() + told[id].orEmpty()).map { InspectChange(it.text, it.source) } }.filterValues { it.isNotEmpty() } }
        val shown = cards.filter { it.id in battlefield }.distinctBy { it.id }
        if (shown.isEmpty()) return exiled + spells
        val ids = shown.map { it.id }
        val effects = computed.effects(ids, viewer, names)
        val states = computed.states(ids, viewer, names)
        val restrictions = computed.restrictions(ids, viewer, names)
        // TBL-104 (owner 2026-11-12: Scheming Fence): what Inspect lists of each card's effects, with their sources, for a problem report
        // TBL-133 (owner 2026-11-16): secret choices with their values, whatever the viewer was shown of them
        val secrets = computed.secrets(ids).takeIf { it.isNotEmpty() }?.let { ", secret choices $it" }.orEmpty()
        // Problem report WGEG3N: the keyword abilities and P/T each card has now, so a report shows what it had (a keyword given
        // by its own ability under a condition is no effect)
        val now = ids.associateWith { id -> computed.cards[id]?.let { "${it.corner} ${it.keywords}" } }
        AppLog.info("inspect", "Inspect of ${ids.joinToString()} by ${viewer.take(8)}: states $states, effects $effects, restrictions $restrictions, " +
            "now $now$secrets, names: ${names.size}")
        return exiled + spells + shown.associate { card ->
            card.id to buildList {
                states[card.id].orEmpty().forEach { add(InspectChange(it.text, it.source)) }
                counters(card)
                card.damage.toIntOrNull()?.takeIf { it > 0 }?.let { add(InspectChange("$it damage")) }
                effects[card.id].orEmpty().forEach { add(InspectChange(it.text, it.source)) }
                restrictions[card.id].orEmpty().forEach { add(InspectChange(it.text, it.source)) }
                when (val to = card.attachedTo) {
                    is MtgRef.Card -> add(InspectChange("Attached to " +
                        if (play.board.cards.firstOrNull { it.id == to.cardId }?.isFaceDown == true) "a face-down card"
                        else StackAbilities.visibleName(play, to.cardId, viewer)))
                    is MtgRef.Player -> add(InspectChange("Attached to ${if (to.accountId == viewer) "you" else org.asyncttwiz.automatum.PlayerNames.of(names, to.accountId, "the opponent", "InspectChanges")}"))
                    else -> Unit
                }
                if (EnteredTurn.marked(play.board, card)) add(InspectChange("Entered this turn"))
            }
        }.filterValues { it.isNotEmpty() }
    }

    /** The card's counters, one line per kind ("+1/+1 counter ×2", "loyalty counter ×4", "time counter ×3"): every counter in
     * words, the one its corner shows too (owner, 2026-11-11). */
    private fun MutableList<InspectChange>.counters(card: PlayCard) {
        ComputedBoard.shownCounters(card.typedCounters).forEach { add(InspectChange(it.words)) }
    }
}
