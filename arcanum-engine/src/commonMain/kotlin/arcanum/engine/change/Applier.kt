package arcanum.engine.change

import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameStatus
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.deathtouchDamage
import arcanum.engine.state.flag
import arcanum.engine.state.status
import arcanum.engine.state.statusOf
import arcanum.engine.state.withStatus
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.LoggedChange
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef

/**
 * Applies and reverts [Change]s on a [GameState] (D56, D59). Every change checks that the state holds its
 * before-values, so a change made for another state fails loudly instead of corrupting this one.
 */
internal object Applier {
    fun apply(state: GameState, change: Change) {
        state.viewCache?.changed(change)
        when (change) {
            is Change.Reverted -> revert(state, change.change)
            else -> {
                applyState(state, change)
                if (change.isEvent) state._log.add(LoggedChange(state.turn.number, change))
            }
        }
    }

    fun revert(state: GameState, change: Change) {
        state.viewCache?.changed(change)
        when (change) {
            is Change.Reverted -> apply(state, change.change)
            else -> {
                // Changes are taken back last first, so an event's entry is the log's last. Once the host dropped its
                // turn's entries (GameState.forgetOlderTurns), every later entry has been taken back before it and the
                // log is empty: there is nothing to take off, and the change still reverts.
                if (change.isEvent && state.log.isNotEmpty()) {
                    val last = state.log.last()
                    check(last.change == change) { "Reverting a change that isn't the last logged event: $change" }
                    state._log.removeAt(state.log.lastIndex)
                }
                applyState(state, change.inverse())
            }
        }
    }

    private fun applyState(state: GameState, change: Change) {
        when (change) {
            is Change.ZoneChange -> change.moves.forEach { move ->
                // CR 731.3: a merged permanent's components arrive as their own objects; taken back, they leave again first
                val splits = move.before.merged
                if (!splits) move.parts.reversed().forEach { remove(state, it.obj, it.index) }
                remove(state, move.before, move.fromIndex)
                insert(state, move.after, move.toIndex)
                if (splits) move.parts.forEach { insert(state, it.obj, it.index) }
            }
            is Change.Created -> change.objects.forEach { insert(state, it.obj, it.index) }
            is Change.Removed -> change.objects.forEach { remove(state, it.obj, it.index) }
            is Change.Status -> updateObject(state, change.id) { o ->
                check(o.has(change.flag) == change.before) { "Status ${change.flag} of ${change.id} isn't ${change.before}" }
                o.with(change.flag, change.after)
            }
            is Change.Face -> updateObject(state, change.id) { o ->
                check(o.face == change.before) { "Face of ${change.id} isn't ${change.before}" }
                o.copy(face = change.after)
            }
            is Change.Simultaneous -> change.parts.forEach { applyState(state, it) }
            is Change.Counters -> {
                change.after?.let { stamp(state, it.timestamp) }
                when (val holder = change.holder) {
                    is TargetRef.Object -> updateObject(state, holder.id) { o ->
                        check(o.counters.entry(change.kind) == change.before) { "Counters ${change.kind} of ${holder.id} aren't ${change.before}" }
                        o.copy(counters = o.counters.replaced(change.kind, change.after))
                    }
                    is TargetRef.Player -> state.updatePlayer(holder.id) { p ->
                        check(p.counters.entry(change.kind) == change.before) { "Counters ${change.kind} of ${holder.id} aren't ${change.before}" }
                        p.copy(counters = p.counters.replaced(change.kind, change.after))
                    }
                }
            }
            is Change.Damage, is Change.Happened -> Unit
            is Change.DamageMarked -> updateObject(state, change.id) { o ->
                check(o.damage == change.before && o.deathtouchDamage == change.deathtouchBefore) { "Damage on ${change.id} isn't ${change.before}" }
                val damaged = o.copy(damage = change.after)
                if (change.deathtouchAfter == change.deathtouchBefore) damaged
                else damaged.withStatus(ObjectStatus.DeathtouchDamage.key, flag(ObjectStatus.DeathtouchDamage, change.deathtouchAfter))
            }
            is Change.Life -> state.updatePlayer(change.player) { p ->
                check(p.life == change.before) { "Life of ${change.player} isn't ${change.before}" }
                p.copy(life = change.after)
            }
            is Change.ManaPool -> state.updatePlayer(change.player) { p ->
                check(p.manaPool == change.before) { "Mana pool of ${change.player} isn't ${change.before}" }
                p.copy(manaPool = change.after)
            }
            is Change.StackItemAdded -> {
                check(change.item.id !in state.stackItems) { "Stack item ${change.item.id} exists already" }
                state._stackItems[change.item.id] = change.item
                change.index?.let { state._stack.add(it, change.item.id) }
                stamp(state, change.item.timestamp)
            }
            is Change.StackItemRemoved -> {
                check(state.stackItems[change.item.id] == change.item) { "Stack item ${change.item.id} isn't as expected" }
                state._stackItems.remove(change.item.id)
                change.index?.let {
                    check(state.stack.getOrNull(it) == change.item.id) { "Stack position $it isn't ${change.item.id}" }
                    state._stack.removeAt(it)
                }
            }
            is Change.StackItemUpdated -> {
                check(state.stackItems[change.before.id] == change.before) { "Stack item ${change.before.id} isn't as expected" }
                state._stackItems.remove(change.before.id)
                state._stackItems[change.after.id] = change.after
            }
            is Change.EffectAdded -> {
                check(change.effect.id !in state.effects) { "Effect ${change.effect.id} exists already" }
                state._effects[change.effect.id] = change.effect
                stamp(state, change.effect.timestamp)
            }
            is Change.EffectRemoved -> {
                check(state.effects[change.effect.id] == change.effect) { "Effect ${change.effect.id} isn't as expected" }
                state._effects.remove(change.effect.id)
            }
            is Change.EffectUpdated -> {
                check(state.effects[change.before.id] == change.before) { "Effect ${change.before.id} isn't as expected" }
                state._effects.remove(change.before.id)
                state._effects[change.after.id] = change.after
            }
            is Change.DelayedTriggerAdded -> {
                check(change.trigger.id !in state.delayedTriggers) { "Delayed trigger ${change.trigger.id} exists already" }
                state._delayedTriggers[change.trigger.id] = change.trigger
                stamp(state, change.trigger.timestamp)
            }
            is Change.DelayedTriggerRemoved -> {
                check(state.delayedTriggers[change.trigger.id] == change.trigger) { "Delayed trigger ${change.trigger.id} isn't as expected" }
                state._delayedTriggers.remove(change.trigger.id)
            }
            is Change.Attached -> updateObject(state, change.id) { o ->
                check(o.attachedTo == change.before && o.timestamp == change.timestampBefore) { "${change.id} isn't attached to ${change.before}" }
                stamp(state, change.timestampAfter)
                o.copy(attachedTo = change.after, timestamp = change.timestampAfter)
            }
            is Change.Restamped -> updateObject(state, change.id) { o ->
                check(o.timestamp == change.before) { "Timestamp of ${change.id} isn't ${change.before}" }
                stamp(state, change.after)
                o.copy(timestamp = change.after)
            }
            is Change.Memory -> updateObject(state, change.id) { o ->
                check(o.linked[change.key] == change.before) { "Memory ${change.key} of ${change.id} isn't ${change.before}" }
                val values = o.linked.values - change.key
                o.copy(linked = arcanum.engine.state.Bindings(if (change.after == null) values else values + (change.key to change.after)))
            }
            is Change.CastFactsChanged -> updateObject(state, change.id) { o ->
                check(o.cast == change.before) { "Cast facts of ${change.id} aren't as expected" }
                o.copy(cast = change.after)
            }
            is Change.UsesCounted -> updateObject(state, change.id) { o ->
                check(o.uses == change.before) { "Use counts of ${change.id} aren't as expected" }
                o.copy(uses = change.after)
            }
            is Change.ObjectStatusChanged -> updateObject(state, change.id) { o ->
                val key = change.key
                check(o.statuses.statusOf(key, ObjectStatus::key) == change.before) { "Status $key of ${change.id} isn't ${change.before}" }
                o.withStatus(key, change.after)
            }
            is Change.ControlStart -> updateObject(state, change.id) { o ->
                check(o.controlSince == change.before) { "Control start of ${change.id} isn't ${change.before}" }
                o.copy(controlSince = change.after)
            }
            is Change.ObjectUpdated -> {
                check(change.before.id == change.after.id && change.before.zone == change.after.zone) { "An update can't move an object" }
                updateObject(state, change.before.id) { o ->
                    check(o == change.before) { "${change.before.id} isn't as expected" }
                    change.after
                }
                // CR 731.2a: a merge's timestamp is given as the objects merge
                change.after.statuses.status<ObjectStatus.Merged>()?.let { m -> (m.above + m.below).forEach { stamp(state, it.timestamp) } }
            }
            is Change.Step -> {
                check(state.turn == change.before) { "Turn isn't ${change.before}" }
                state._turn = change.after
            }
            is Change.Priority -> {
                check(state.priority == change.before) { "Priority isn't ${change.before}" }
                state._priority = change.after
            }
            is Change.Combat -> {
                check(state.combat == change.before) { "Combat isn't ${change.before}" }
                state._combat = change.after
            }
            is Change.Ledger -> {
                val ledger = state.ledgers[change.player].orEmpty()
                check((ledger[change.key] ?: 0) == change.before) { "Ledger ${change.key} of ${change.player} isn't ${change.before}" }
                val after = if (change.after == 0) ledger - change.key else ledger + (change.key to change.after)
                state._ledgers = if (after.isEmpty()) state._ledgers - change.player else state._ledgers + (change.player to after)
            }
            is Change.Lost -> state.updatePlayer(change.player) { p ->
                check(p.loss == change.before) { "Loss of ${change.player} isn't ${change.before}" }
                p.copy(loss = change.after)
            }
            is Change.PlayerStatusChanged -> state.updatePlayer(change.player) { p ->
                val key = change.key
                check(p.statuses.statusOf(key, PlayerStatus::key) == change.before) { "Status $key of ${change.player} isn't ${change.before}" }
                p.copy(statuses = p.statuses.withStatus(key, change.after, PlayerStatus::key))
            }
            is Change.GameStatusChanged -> {
                val key = change.key
                check(state.statuses.statusOf(key, GameStatus::key) == change.before) { "Game status $key isn't ${change.before}" }
                state._statuses = state.statuses.withStatus(key, change.after, GameStatus::key)
            }
            is Change.EmptyLibraryDraw -> {
                check((change.player in state.emptyDraws) == change.before) { "Empty draw of ${change.player} isn't ${change.before}" }
                state._emptyDraws = if (change.after) state.emptyDraws + change.player else state.emptyDraws - change.player
            }
            is Change.AskedEveryChoice -> {
                check((change.player in state.askedEveryChoice) == change.before) { "${change.player} asked every choice isn't ${change.before}" }
                state._askedEveryChoice = if (change.after) state.askedEveryChoice + change.player else state.askedEveryChoice - change.player
            }
            is Change.SpentCounted -> {
                check(state.spent[change.player] == change.before) { "Spent on spells of ${change.player} isn't ${change.before}" }
                state._spent = if (change.after == null) state._spent - change.player else state._spent + (change.player to change.after)
            }
            is Change.Shuffle -> {
                val library = state.player(change.player).library
                check(library == change.before.map { it.id }) { "Library of ${change.player} isn't as expected" }
                change.before.forEach { check(state._objects.remove(it.id) == it) { "${it.id} isn't as expected" } }
                change.after.forEach { state._objects[it.id] = it }
                state.setZone(arcanum.api.Zone.Library, change.player, change.after.map { it.id })
            }
            is Change.Reorder -> {
                check(state.zone(change.zone, change.owner) == change.before) { "${change.zone} isn't in the expected order" }
                state.setZone(change.zone, change.owner, change.after)
            }
            is Change.LibraryPlaces -> {
                check(state.libraryPlaces(change.player) == change.before) { "Library places of ${change.player} aren't as expected" }
                state._libraryPlaces = if (change.after.isEmpty()) state._libraryPlaces - change.player
                    else state._libraryPlaces + (change.player to change.after)
            }
            is Change.Shown -> Unit
            is Change.TriggersWaiting -> {
                check(state.triggered == change.before) { "Waiting triggers aren't as expected" }
                state._triggered = change.after.toMutableList()
            }
            is Change.InputCounted -> {
                check(state.inputCount == change.before) { "The input count isn't ${change.before}" }
                state._inputCount = change.after
            }
            is Change.PendingSet -> {
                check(state.pending == change.before) { "Pending isn't as expected" }
                state._pending = change.after
            }
            is Change.Reverted -> error("Reverted is handled by apply and revert")
        }
    }

    private fun stamp(state: GameState, timestamp: Long) {
        if (timestamp > state.timestampCounter) state._timestampCounter = timestamp
    }

    private fun insert(state: GameState, obj: GameObject, index: Int) {
        check(obj.id !in state.objects) { "Object ${obj.id} exists already" }
        // One entry per counter kind (CR 122.1): counters of a kind add up
        check(obj.counters.distinctBy { it.kind }.size == obj.counters.size) { "Object ${obj.id} has two entries of one counter kind: ${obj.counters}" }
        val zone = state.zone(obj.zone, obj.owner)
        check(index in 0..zone.size) { "Position $index is outside ${obj.zone} (size ${zone.size})" }
        state._objects[obj.id] = obj
        state.setZone(obj.zone, obj.owner, zone.toMutableList().apply { add(index, obj.id) })
        stamp(state, obj.timestamp)
    }

    private fun remove(state: GameState, obj: GameObject, index: Int) {
        check(state.objects[obj.id] == obj) { "Object ${obj.id} isn't as expected:\n  ${state.objects[obj.id]}\n  $obj" }
        val zone = state.zone(obj.zone, obj.owner)
        check(zone.getOrNull(index) == obj.id) { "Position $index of ${obj.zone} isn't ${obj.id}" }
        state._objects.remove(obj.id)
        state.setZone(obj.zone, obj.owner, zone.toMutableList().apply { removeAt(index) })
    }

    private fun updateObject(state: GameState, id: ObjectId, change: (GameObject) -> GameObject) {
        val o = state.objects[id] ?: error("No object $id")
        state._objects[id] = change(o)
    }

    private fun GameObject.has(flag: StatusFlag): Boolean = when (flag) {
        StatusFlag.Tapped -> tapped
        StatusFlag.FaceDown -> faceDown
        StatusFlag.PhasedOut -> phasedOut
        is StatusFlag.Marked -> flag.mark in marks
        StatusFlag.Flipped -> statuses.status<ObjectStatus.Flipped>() != null
    }

    private fun GameObject.with(flag: StatusFlag, on: Boolean): GameObject = when (flag) {
        StatusFlag.Tapped -> copy(tapped = on)
        StatusFlag.FaceDown -> copy(faceDown = on)
        StatusFlag.PhasedOut -> copy(phasedOut = on)
        is StatusFlag.Marked -> copy(marks = (if (on) marks + flag.mark else marks - flag.mark).sortedBy { it.toString() })
        StatusFlag.Flipped -> withStatus(ObjectStatus.Flipped.key, flag(ObjectStatus.Flipped, on))
    }

    private fun List<CounterEntry>.entry(kind: arcanum.api.CounterKind) = firstOrNull { it.kind == kind }

    /** Sets or removes the entry of [kind]; entries stay in one canonical order (timestamp, then kind), so taking a
     * change back gives the same list. */
    private fun List<CounterEntry>.replaced(kind: arcanum.api.CounterKind, entry: CounterEntry?): List<CounterEntry> =
        (filter { it.kind != kind } + listOfNotNull(entry)).sortedWith(compareBy({ it.timestamp }, { it.kind.toString() }))
}
