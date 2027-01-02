package arcanum.engine.casting

import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.engine.query.Evaluator
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

/** One target slot of a spell or ability as cast: [key] is where its targets are kept in the Stack item. [modePosition]: the part of it whose slot it is,
 * the chosen mode at that position, or a part of the text of a card spliced onto it ([Targets.SplicedPart.position]); null for its own. [textPosition]: for a
 * mode of a spliced text, the position of that text, whose own slots it reads too. */
internal data class SlotOf(val key: String, val slot: TargetSlot, val modePosition: Int?, val textPosition: Int? = null)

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
        val fromSpliced = splicedParts(instructions).flatMap { part ->
            part.instructions.targets.map { SlotOf(part.key(it.name), it, part.position, part.text.takeIf { t -> t != part.position }) } }
        return own + fromModes + fromSpliced
    }

    /** A part of what the cards spliced onto a spell add to it, with targets and self-replacements of its own ([instructions]): the text of a card, or a mode
     * chosen for one. [position]: its [SlotOf.modePosition], below those of the spell's own modes; [text]: that of the text it is in. */
    data class SplicedPart(val position: Int, val text: Int, val instructions: Instructions) {
        /** Where the targets of its slot [slotName] are kept ([SlotOf.key]). */
        fun key(slotName: String): String = "$slotName@splice${-1 - position}"
    }

    fun splicedParts(instructions: Instructions): List<SplicedPart> = if (instructions.spliced.isEmpty()) emptyList() else buildList {
        instructions.spliced.forEach { text ->
            val at = -1 - size
            add(SplicedPart(at, at, text))
            text.modes?.options.orEmpty().forEach { add(SplicedPart(-1 - size, at, it.instructions)) }
        }
    }

    /** The steps that follow each other of one [part] of the cards spliced onto a spell; [begins]: the first ones of that card's text. */
    data class SplicedSteps(val part: SplicedPart, val steps: List<Step>, val begins: Boolean)

    /** What the cards spliced onto a spell do, in order (CR 702.47b): of each what is before its modes, the modes chosen for it, then what is after them. */
    fun splicedSteps(instructions: Instructions): List<SplicedSteps> = splicedParts(instructions).groupBy { it.text }.values.flatMap { parts ->
        val text = parts.first()
        (listOf(text to text.instructions.stepsBeforeModes) + parts.drop(1).map { it to it.instructions.steps } + (text to text.instructions.steps))
            .filter { it.second.isNotEmpty() }.mapIndexed { i, (part, steps) -> SplicedSteps(part, steps, begins = i == 0) }
    }

    /** cr 54: how many modes were chosen for the text of the cards spliced onto [item] (CR 700.2, 702.47b), besides its own ([arcanum.engine.state.StackItem.modes]). */
    fun splicedModes(item: arcanum.engine.state.StackItem): Int =
        arcanum.engine.action.Replacements.instructionsOf(item.ability)?.spliced.orEmpty().sumOf { it.modes?.options.orEmpty().size }

    // cr 42
    /** The [targets] the slot [of], one of [slots], reads as those of the others: each by its key, and those of its own mode by their names too, as each time
     * a mode is chosen it has targets of its own (CR 700.2d); a mode of a spliced text those of that text too. */
    fun others(of: SlotOf, slots: List<SlotOf>, targets: Map<String, List<TargetRef>>): Map<String, List<TargetRef>> = targets - of.key +
        slots.filter { of.textPosition != null && it.modePosition == of.textPosition }.mapNotNull { s -> targets[s.key]?.let { s.slot.name to it } } +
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

    // cr 68
    /** The players a protection ability [from] them names ("protection from each of your opponents"), as whose spells and abilities it keeps off, whoever
     * controls an ability's source (CR 702.16k, 113.8); null for any other quality. */
    fun fromPlayers(from: ObjectFilter): ObjectFilter? = when (from) {
        is ObjectFilter.ControlledBy -> from
        is ObjectFilter.Or -> from.any.mapNotNull(::fromPlayers).takeIf { it.isNotEmpty() }?.let { ObjectFilter.Or(it) }
        else -> null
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
                is Mechanic.Protection -> e.matches(m.from, sourceObject) || fromPlayers(m.from)?.let { e.matches(it, item) } == true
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
