package org.asyncttwiz.android

import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.PlayZone

/**
 * TBL-150 (playtest Q, owner 2026-11-29: "being able to see all resolve one by one with the beat"): whether going from [before]
 * to [after] (a Stack entry resolving) changed something the table shows besides the Stack itself: a card moved, tapped, turned,
 * made or gone, its counters, damage or what it is attached to; a player's life or counters; a battlefield card's computed P/T,
 * counters or marks. Only such a resolution gets the beat after it.
 */
fun resolutionVisible(before: TableBoard, after: TableBoard): Boolean {
    if (players(before.board) != players(after.board)) return true
    if (cards(before.board) != cards(after.board)) return true
    return computed(before) != computed(after)
}

private fun players(board: BoardState) = board.players.associate { it.accountId to listOf(it.life, it.counters, it.typedCounters) }

/** What the table draws of each card off the Stack (a card leaving the Stack shows as appearing where it goes). */
private fun cards(board: BoardState): Map<String, List<Any?>> {
    val stack = board.containers.filter { it.zone == PlayZone.STACK }.mapTo(HashSet()) { it.id }
    return board.cards.filter { it.containerId !in stack }.associate {
        it.id to listOf(it.containerId, it.faceId, it.covered, it.tapped, it.counters, it.typedCounters, it.damage, it.attachedTo, it.token)
    }
}

private fun computed(play: TableBoard) = play.values?.computed?.cards.orEmpty().mapValues { (_, c) ->
    listOf(c.power, c.toughness, c.counters, c.states, c.gained, c.lost, c.keywords)
}

/**
 * HIS-023, TBL-150 (playtest Q review): timeline mode Auto's wait at [cursor]: the History playback pause, plus the beat of the board
 * shown ([shown]: its node and beat) when it is the cursor's; null while the cursor's board isn't shown yet (the browser's engine
 * side answers later). No beat before Auto's [first] step after it turns on.
 */
fun reviewAutoDelay(cursor: String, shown: Pair<String, Long>?, pauseMillis: Long, first: Boolean): Long? {
    if (shown?.first != cursor) return null
    return pauseMillis + if (first) 0L else shown.second
}

/**
 * TBL-150 (playtest Q): the beat timeline mode's Auto keeps after showing [now] when it comes from [before] by a resolution that
 * changed something you can see (an entry left the Stack, [resolutionVisible]), at Card move speed [multiplier]; else 0.
 */
fun reviewBeatMillis(before: TableBoard?, now: TableBoard, multiplier: Float): Long {
    if (before == null || before.nodeId == now.nodeId) return 0L
    val stack = org.asyncttwiz.protocol.CombatStackRules.stack(now.board).cards.toSet()
    val gone = org.asyncttwiz.protocol.CombatStackRules.stack(before.board).cards.filter { it !in stack }
    return if (gone.isNotEmpty() && resolutionVisible(before, now)) StackSchedule.beatMillis(multiplier) else 0L
}
