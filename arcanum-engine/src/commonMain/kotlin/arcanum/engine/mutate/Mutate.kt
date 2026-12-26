package arcanum.engine.mutate

import arcanum.engine.state.withStatus
import arcanum.engine.state.castOrNone
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mergedBelow
import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.action.Act
import arcanum.engine.action.Targeting
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Placed
import arcanum.engine.state.Bindings
import arcanum.engine.state.CopiableValues
import arcanum.engine.state.GameObject
import arcanum.engine.state.MergedPart
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TokenIds

/**
 * Mutate (CR 702.140) and merging (CR 731): a spell cast for its mutate cost is a mutating creature spell that targets a non-Human
 * creature with the same owner ([slot]); as it resolves with that target legal it merges with the creature, on top or under as its
 * controller chooses, instead of entering ([resolve]). The merged permanent is the same object (CR 731.2c) and keeps its other
 * components in [GameObject.mergedAbove] / [GameObject.mergedBelow]: its characteristics are the topmost component's, its abilities
 * every component's (layer 1, [arcanum.engine.view.Copiable]); as it leaves the battlefield every component goes to the new zone
 * ([arcanum.engine.change.Move.parts]).
 */
internal object Mutate {
    const val SLOT: String = "mutate"
    const val ON_TOP: String = "on top"
    const val UNDER: String = "under"

    /** CR 702.140a: "targets a non-Human creature with the same owner as this spell". */
    val slot: TargetSlot = slotFor(Players.OwnerOf(Objects.Self))

    /** The [slot] of a copy not on the Stack yet: its owner will be who puts it there, "you" (CR 707.10). */
    val slotOfNewCopy: TargetSlot = slotFor(Players.You)

    private fun slotFor(owner: Players): TargetSlot = TargetSlot(SLOT, TargetKind.Objects(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature),
        ObjectFilter.Not(ObjectFilter.Sub(SubtypeRef.Literal(Subtype("Human")))),
        ObjectFilter.OwnedBy(PlayerFilter.Is(owner))))), min = Value.Fixed(1), max = Value.Fixed(1))

    /** A mutating creature spell (CR 702.140a): cast for its mutate cost, on the Stack. */
    fun mutating(o: GameObject): Boolean = o.zone == Zone.Stack && o.castOrNone.alternative?.keyword == Keyword.Mutate.Kind

    /** cr 14: a copy of a mutating creature spell, which is one too (CR 707.10: it copies the alternative cost and the target). */
    fun mutatingCopy(item: StackItem): Boolean = item.kind is StackItemKind.SpellCopy && item.cast?.alternative?.keyword == Keyword.Mutate.Kind

    /**
     * CR 702.140b, c: as the mutating creature spell [card] resolves, if its target is legal it merges with it (its [controller] as it resolves
     * choosing on top or under, reaudit cr 13, CR 112.2) rather than entering; returns false when the target is illegal and it resolves as a
     * creature spell.
     */
    fun resolve(act: Act, item: StackItem, card: GameObject, controller: arcanum.engine.state.PlayerId): Boolean {
        val target = target(act, item, controller) ?: return false
        val onTop = placed(act, item, target, controller)
        val spell = act.state.objOrThrow(card.id)
        // CR 731.2a: the merge is a copy effect timestamped as the objects merge
        val part = MergedPart(spell.id, spell.owner, spell.definition, spell.face, spell.token, spell.copyOfCard, act.state.nextTimestamp())
        // CR 731.2b: it leaves the Stack and becomes part of the permanent, which hasn't entered
        act.record(Change.Removed(listOf(Placed(spell, act.state.stack.indexOf(spell.id))), listOf(Meaning.Merged)))
        merge(act, item.id, target.id, part, onTop)
        return true
    }

    /** cr 14: [resolve] for a copy of a mutating creature spell, still on the Stack, with the copiable [values] of the token it becomes: a component of the
     * merged permanent (CR 702.140c, 707.10f, 731.2d), owned by who put the copy on the Stack. */
    fun resolveCopy(act: Act, item: StackItem, values: CopiableValues, controller: arcanum.engine.state.PlayerId): Boolean {
        val target = target(act, item, controller) ?: return false
        val onTop = placed(act, item, target, controller)
        val part = MergedPart(ObjectId.Card(TokenIds.token("merged:${item.id}", 0), 0), item.controller, values.definition, values.up, token = true,
            timestamp = act.state.nextTimestamp())
        act.record(Change.StackItemRemoved(item, act.state.stack.indexOf(item.id), listOf(Meaning.Resolved, Meaning.Merged)))
        merge(act, item.id, target.id, part, onTop)
        return true
    }

    /** The creature [item] merges with, while it is a legal target (CR 702.140b, c). */
    private fun target(act: Act, item: StackItem, controller: arcanum.engine.state.PlayerId): GameObject? {
        val ref = item.targets[SLOT]?.singleOrNull() as? TargetRef.Object ?: return null
        if (!Targeting.legal(act, slot, ref, controller, item.id, item.names, item)) return null
        return act.state.obj(ref.id)?.takeIf { it.zone == Zone.Battlefield }
    }

    /** The [controller]'s choice, as it resolves, of on top or under. */
    private fun placed(act: Act, item: StackItem, target: GameObject, controller: arcanum.engine.state.PlayerId): Boolean {
        val onTop = act.chooseOption(controller, item.id, listOf(ON_TOP, UNDER)) == ON_TOP
        // CR 731.2e: merged on top of a face-down permanent, it is face up (not turned face up): its own card is seen, as its
        // abilities now count
        if (onTop && target.faceDown) act.show(target.owner, listOf(target.id), public = true)
        return onTop
    }

    private fun merge(act: Act, spell: ObjectId, permanent: ObjectId, part: MergedPart, onTop: Boolean) {
        val now = act.state.objOrThrow(permanent)
        val merged = if (onTop) arcanum.engine.state.ObjectStatus.Merged(listOf(part) + now.mergedAbove, now.mergedBelow)
            else arcanum.engine.state.ObjectStatus.Merged(now.mergedAbove, now.mergedBelow + part)
        act.record(Change.ObjectUpdated(now, now.withStatus(merged.key, merged).let { if (onTop) it.copy(faceDown = false) else it }))
        follow(act, spell, now.id)
        act.record(Change.Happened(GameEvent.Mutated(now.id, part.id, onTop)))
    }

    /**
     * cr 14, CR 702.140f: every effect that refers to or modifies the mutating creature spell refers to or modifies the mutated permanent from now on:
     * continuous effects locked to the spell and the permanent it would have become (haste from the mana spent on it, CR 106.6a; "it gains …" of a
     * cast trigger), and the names delayed triggers know it by.
     */
    private fun follow(act: Act, spell: ObjectId, permanent: ObjectId) {
        val was = setOfNotNull(spell, (spell as? ObjectId.Card)?.next())
        fun moved(ids: List<ObjectId>): List<ObjectId> = if (ids.none { it in was }) ids else ids.map { if (it in was) permanent else it }.distinct()
        fun renamed(names: Bindings): Bindings = Bindings(names.values.mapValues { (_, v) -> when (v) {
            is NamedValue.Objects -> NamedValue.Objects(moved(v.ids))
            is NamedValue.Targets -> NamedValue.Targets(v.refs.map { r -> if (r is TargetRef.Object && r.id in was) TargetRef.Object(permanent) else r }.distinct())
            else -> v
        } })
        act.state.effects.values.toList().forEach { e ->
            val after = e.copy(locked = e.locked?.let { moved(it) }, names = renamed(e.names))
            if (after != e) act.record(Change.EffectUpdated(e, after))
        }
        act.state.delayedTriggers.values.toList().forEach { t ->
            val after = t.copy(names = renamed(t.names))
            if (after != t) {
                act.record(Change.DelayedTriggerRemoved(t))
                act.record(Change.DelayedTriggerAdded(after))
            }
        }
    }
}
