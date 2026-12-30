package arcanum.engine.casting

import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.engine.query.Evaluator
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

/** One target slot of a spell or ability as cast: [key] is where its targets are kept in the Stack item. [modePosition]: the part of it whose slot it is,
 * the chosen mode at that position, or the text of a card spliced onto it ([Targets.splicedPosition]); null for its own. */
internal data class SlotOf(val key: String, val slot: TargetSlot, val modePosition: Int?)

/**
 * Choosing targets (CR 115, 601.2c): the slots of a spell or ability with its chosen modes, and which objects and
 * players are legal for a slot: matching its filter, not the spell itself (CR 115.5), different from the slots it
 * must differ from, and not protected from it (hexproof, shroud, protection; CR 702.11, 702.18, 702.16).
 */
internal object Targets {
    /** The slots of [instructions] with [modes] chosen: its own first, then each chosen mode's, in printed order (CR 700.2d, 608.2c), then those of the
     * cards spliced onto it (CR 702.47d). */
    fun slots(instructions: Instructions, modes: List<Int>): List<SlotOf> {
        val own = instructions.targets.map { SlotOf(it.name, it, null) }
        val options = instructions.modes?.options.orEmpty()
        val fromModes = modes.flatMapIndexed { position, index ->
            options.getOrNull(index)?.instructions?.targets.orEmpty().map { slot ->
                SlotOf(targetKey(instructions, modes, position, slot.name), slot, position)
            }
        }
        // cr 34, CR 702.47d: each spliced card's under a key of its own, so its targets are chosen and kept apart from any other of the same name
        val fromSpliced = instructions.spliced.flatMapIndexed { i, part -> part.targets.map { SlotOf(splicedKey(i, it.name), it, splicedPosition(i)) } }
        return own + fromModes + fromSpliced
    }

    /** [SlotOf.modePosition] of the slots of the [index]th card spliced onto a spell: below those of modes. */
    fun splicedPosition(index: Int): Int = -1 - index

    /** Where the targets of the [index]th spliced card's slot [slotName] are kept ([SlotOf.key]). */
    fun splicedKey(index: Int, slotName: String): String = "$slotName@splice$index"

    // cr 42
    /** The [targets] the slot [of], one of [slots], reads as those of the others: each by its key, and those of its own mode by their names too, as each time
     * a mode is chosen it has targets of its own (CR 700.2d). */
    fun others(of: SlotOf, slots: List<SlotOf>, targets: Map<String, List<TargetRef>>): Map<String, List<TargetRef>> = targets - of.key +
        slots.filter { of.modePosition != null && it.modePosition == of.modePosition && it.key != of.key }.mapNotNull { s -> targets[s.key]?.let { s.slot.name to it } }

    // jou chunk 05
    /** What [slot] is about, serialized: what [isAbout] looks in. */
    fun written(slot: TargetSlot): String =
        kotlinx.serialization.json.Json.encodeToString(TargetSlot.serializer(), slot.copy(name = "", distinctFrom = emptyList(), span = null))

    /** Whether a serialized slot or filter is about the targets of the slot named [name] ([arcanum.api.Objects.Target], [arcanum.api.Players.Target]), or about whether some
     * slots' are legal ([arcanum.api.Condition.TargetsLegal]). The name alone says nothing: "creature" is a card type too. */
    fun isAbout(written: String, name: String): Boolean = "\"slot\":\"$name\"" in written || "\"slots\":[" in written

    /** Whether what [later] can target depends on the targets chosen for [earlier]: it is about them, or must differ from them ("another target creature"). */
    fun readsTargetsOf(later: SlotOf, earlier: SlotOf): Boolean = earlier.slot.name in later.slot.distinctFrom || earlier.key in later.slot.distinctFrom ||
        written(later.slot).let { isAbout(it, earlier.slot.name) || isAbout(it, earlier.key) }

    /** Whether [ref] is a legal target for [slot] of the spell or ability [item] (from [source]) controlled by [player]. */
    fun isLegal(snap: Snapshot, eval: Evaluator, item: ObjectId, source: ObjectId?, slot: TargetSlot, ref: TargetRef): Boolean = when (ref) {
        is TargetRef.Object -> {
            val filter = when (val what = slot.what) {
                is TargetKind.Objects -> what.filter
                is TargetKind.Either -> what.objects
                is TargetKind.Players -> null
            }
            filter != null && ref.id != item && exists(snap, ref.id) && eval.matches(filter, ref.id) && !protectedFrom(snap, ref, item, source)
        }
        is TargetRef.Player -> {
            val filter = when (val what = slot.what) {
                is TargetKind.Players -> what.filter
                is TargetKind.Either -> what.players
                is TargetKind.Objects -> null
            }
            filter != null && !snap.state.player(ref.id).lost && eval.matches(filter, ref.id) && !protectedFrom(snap, ref, item, source)
        }
    }

    private fun exists(snap: Snapshot, id: ObjectId): Boolean =
        snap.state.obj(id)?.let { !it.phasedOut } ?: (id in snap.state.stackItems)

    /**
     * grn fixes: whether the spell or ability [item] could target [candidate] now ("other creatures that spell could target"): a legal
     * target ([isLegal]) for each target it was put on the Stack with, every instance of the word "target" it has a target for (CR 707.10d,
     * 115.3), as its controller would choose it. One that has left the Stack is judged as it last existed there (CR 608.2h).
     */
    fun couldTarget(board: arcanum.engine.query.Board, item: ObjectId, candidate: ObjectId): Boolean {
        val state = board.state
        val spell = state.stackItems[item] ?: arcanum.engine.query.Lki.stackItem(state, item) ?: return false
        val instructions = arcanum.engine.action.Replacements.instructionsOf(spell.ability) ?: return false
        val slots = slots(instructions, spell.modes).filter { spell.targets[it.key].orEmpty().isNotEmpty() }
        if (slots.isEmpty()) return false
        val view = (board as? arcanum.engine.query.ViewBoard)?.view ?: (board as? ViewBoard)?.view ?: arcanum.engine.view.Layers.view(state)
        val snap = Snapshot(state, viewOf = { view })
        val eval = snap.evaluator(spell.controller, self = spell.source, names = spell.names, stackItem = spell)
        return slots.all { isLegal(snap, eval, item, spell.source, it.slot, TargetRef.Object(candidate)) }
    }

    /** Every legal target of [slot] now (CR 601.2c). */
    fun options(snap: Snapshot, eval: Evaluator, item: ObjectId, source: ObjectId?, slot: TargetSlot): List<TargetRef> {
        val objects = when (val what = slot.what) {
            is TargetKind.Objects -> eval.each(what.filter)
            is TargetKind.Either -> eval.each(what.objects)
            is TargetKind.Players -> emptyList()
        }.map { TargetRef.Object(it) }
        val players = snap.state.players.filterNot { it.lost }.map { TargetRef.Player(it.id) }
        // m21: "You can't choose an untapped creature as this spell's target as you cast it" (CR 601.2c): only as it is chosen, never as it resolves
        val unchosen = slot.notChosen
        return (objects + players).filter { isLegal(snap, eval, item, source, slot, it) &&
            (unchosen == null || it !is TargetRef.Object || !eval.matches(unchosen, it.id)) }
    }

    /**
     * Hexproof, shroud (CR 702.11b, 702.18a: "can't be the target of spells or abilities [matching]", checked against the
     * spell or ability itself and, for "hexproof from", its source) and protection (CR 702.16b: against the spell or the
     * ability's source).
     */
    /** [applied] comes from a hexproof keyword's expansion (CR 702.11), or is a player's hexproof (702.11c, m19). */
    fun fromHexproof(view: arcanum.engine.view.View, applied: arcanum.engine.view.AppliedMechanic): Boolean {
        if ((applied.mechanic as? Mechanic.CantBeTargeted)?.hexproof == true) return true
        val expansion = applied.origin as? arcanum.engine.view.AbilityOrigin.Expansion ?: return false
        val holder = applied.source ?: return false
        return view[holder]?.characteristics?.abilities.orEmpty().any {
            it.origin == expansion.keyword && (it.ability as? arcanum.api.Keyword)?.kind == arcanum.api.Keyword.Hexproof
        }
    }

    fun protectedFrom(snap: Snapshot, ref: TargetRef, item: ObjectId, source: ObjectId?): Boolean {
        val mechanics = when (ref) {
            is TargetRef.Object -> snap.view[ref.id]?.mechanics.orEmpty()
            is TargetRef.Player -> snap.view.players[ref.id]?.mechanics.orEmpty()
        }
        val sourceObject = source ?: item
        // CR 702.11b: "as though they didn't have hexproof": the restriction of their hexproof keywords doesn't apply
        val ignoringHexproof = mechanics.any { applied ->
            val m = applied.mechanic as? Mechanic.TargetableDespiteHexproof ?: return@any false
            m.by == null || snap.evaluator(applied.controller, self = applied.source, names = applied.names).matches(m.by!!, item)
        }
        return mechanics.any { applied ->
            if (ignoringHexproof && fromHexproof(snap.view, applied)) return@any false
            val e = snap.evaluator(applied.controller, self = applied.source ?: (ref as? TargetRef.Object)?.id, names = applied.names)
            when (val m = applied.mechanic) {
                is Mechanic.CantBeTargeted -> e.matches(m.by, item) && (m.fromSource == null || e.matches(m.fromSource!!, sourceObject))
                is Mechanic.Protection -> e.matches(m.from, sourceObject)
                else -> false
            }
        }
    }
}

/**
 * Where the targets of a slot are kept in a Stack item ([arcanum.engine.state.StackItem.targets]): the slot's name,
 * except that a mode chosen at [position] whose slot name an earlier chosen mode (or an earlier time of a repeated
 * mode) already used keeps them under "name@position" (CR 700.2, 700.2d). Resolution reads a mode's slots the same way.
 */
internal fun targetKey(instructions: Instructions, modes: List<Int>, position: Int, slotName: String): String {
    val options = instructions.modes?.options.orEmpty()
    val usedBefore = instructions.targets.any { it.name == slotName } ||
        modes.take(position).any { index -> options.getOrNull(index)?.instructions?.targets.orEmpty().any { it.name == slotName } }
    return if (usedBefore) "$slotName@$position" else slotName
}

/** For decisions: the players of [ids]. */
internal fun players(ids: List<PlayerId>) = ids.map { TargetRef.Player(it) }
