package arcanum.engine.view

import arcanum.engine.state.castOrNone
import arcanum.engine.state.fixedCopies
import arcanum.engine.state.gainedInCopying
import arcanum.engine.state.createdBy
import arcanum.engine.state.faceParts
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mutations
import arcanum.engine.state.status
import arcanum.engine.state.turnedFaceUp
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CopyException
import arcanum.api.CounterKind
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.KeywordExpansions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.PrintedNumber
import arcanum.api.Zone
import arcanum.engine.query.Board
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.CopiableValues
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItemKind

/**
 * Layer 1 (CR 613.2): an object's copiable values. Start from what is printed (the face that is up; both halves of a
 * split card outside the Stack, CR 709.4), apply copy effects in timestamp order with their exceptions (layer 1a,
 * CR 707.2, 707.9), then the face-down values (layer 1b, CR 708.2a). The whole values, layout and all faces, are
 * [CopiableValues]; the faces an object has characteristics from now are [faces].
 */
internal class Copiable(private val state: GameState, val reads: ViewReads = ViewReads(),
    /** cr 77: whether every copy effect is taken as lasting ([stillLasts]). */
    private val allLast: Boolean = false) {
    private val memo = mutableMapOf<ObjectId, Worked?>()
    /** Of the objects an "as ~ enters" ability made something ([FORM]): what they are without that. */
    private val beforeForm = mutableMapOf<ObjectId, Worked>()

    /** An object's whole copiable [values] and, of them, the [faces] whose characteristics it has now, before its doors lock. */
    private class Worked(val values: CopiableValues, val faces: List<IndexedFace>, private val beforeBestow: List<IndexedFace>? = null) {
        fun map(change: (FaceDefinition) -> FaceDefinition) =
            Worked(values.mapFaces(change), faces.map { if (it.gained) it else it.copy(face = change(it.face)) })

        /** cr 03, CR 702.103b, 707.2: a bestowed Aura spell or permanent: its characteristics are the Aura's, its copiable values the card's
         * (the bestow change is a type-changing effect, not copied). */
        fun withBestow() = Worked(values, faces.map { if (it.gained) it else it.copy(face = Copiable.bestowed(it.face)) }, faces)

        /** Without the bestow change: what a copy of a bestowed Aura spell starts from (CR 702.103c: it is bestowed while it is itself). */
        fun withoutBestow() = beforeBestow?.let { Worked(values, it) } ?: this

        /** With the exceptions of a copy effect (CR 707.9b). */
        fun except(except: List<CopyException>): Worked {
            if (except.isEmpty()) return this
            val excepted = exceptions(values, except)
            return Worked(excepted, faces.filterNot { it.gained }.map { it.copy(face = exceptions(it.face, onEachFace(values.faceUp.layout, except))) } + gainedPart(excepted))
        }
    }

    /** The faces whose characteristics an object has, with their face index (for ability origins). Null: unknown. */
    fun faces(id: ObjectId): List<IndexedFace>? {
        val worked = worked(id, emptySet()) ?: return null
        // CR 709.5: a Room's locked halves have no name, mana cost or rules text
        return state.obj(id)?.let { arcanum.engine.room.Rooms.lockedHalves(it, worked.values, worked.faces) } ?: worked.faces
    }

    /** reaudit cr 10: the [faces] of an object an "as ~ enters" ability made something with a power and toughness (CR 613.2a) as they are without that,
     * which hosts show as a change to it; null for any other object. */
    fun facesBeforeForm(id: ObjectId): List<IndexedFace>? = worked(id, emptySet())?.let { beforeForm[id]?.faces }

    /** The effect objects that made [id] that ([facesBeforeForm]), in timestamp order. */
    fun formsOn(id: ObjectId): List<EffectObject> = copyEffectsOn(id).filter { isForm(it.second) }.map { it.first }

    /** An object's whole copiable values (CR 707.2). Null: unknown. */
    fun values(id: ObjectId): CopiableValues? = worked(id, emptySet())?.values

    /** The values a copy effect fixes as it starts, copying [id] (CR 707.2b); of an object that has left its zone, as it last existed
     * there (CR 608.2h). Null: unknown. */
    fun forCopyEffect(id: ObjectId): CopiableValues? = values(id)?.let { copiedByEffect(it, flipped = false) } ?: lastKnownForCopyEffect(id)

    /** The values [copy], a copy effect being created for [you] by [self] with [names], fixes as it starts (CR 707.2b), the object
     * copied found as the effect would find it. Null: it copies nothing known. */
    fun forCopyEffect(copy: Mechanic.CopyOf, you: PlayerId, self: ObjectId?, names: arcanum.engine.state.Bindings): CopiableValues? =
        Evaluator(PrintedBoard(state, this), Context(you = you, self = self, names = names)).objects(copy.objects).firstOrNull()
            ?.let { id -> forCopyEffect(id) }

    /** khm chunk 10: the values a copy effect fixes copying [id], an object that has left its zone ("Return target creature to its owner's
     * hand. You may have Shapeshifters you control become copies of that creature"): as it last existed there (CR 608.2h, 707.2b). */
    private fun lastKnownForCopyEffect(id: ObjectId): CopiableValues? = lastKnown(id)?.let { copiedByEffect(it, flipped = false) }

    /** The copiable values of [id], an object that has left its zone, as it last existed there (CR 608.2h). Null: it left no zone known. */
    fun lastKnown(id: ObjectId): CopiableValues? {
        val m = arcanum.engine.query.Lki.move(state, id) ?: return null
        return m.seen?.copiable ?: plain(m.before)
    }

    /**
     * The values of a token that's a copy of [id] (CR 707.2, 111.3), or that a copy of a permanent spell becomes (CR 707.10f, g).
     * A double-faced permanent or card gives a double-faced token, each face the copiable values of the same face and the same
     * face up (CR 707.8a), a multi-part object's layout and parts on each face too ([CopiableValues.faceParts]), but an object that
     * only copies a double-faced permanent doesn't (the rule's example of Clone), and a
     * meld card or a melded permanent gives its face up (CR 707.8); the token enters unflipped (CR 110.5b) and with neither half
     * unlocked (CR 709.5d). Null: unknown.
     */
    fun forToken(id: ObjectId): CopiableValues? {
        val values = values(id) ?: return null
        return shapedForToken(state.obj(id), values)
    }

    /**
     * The values of a token that's a copy of [id] as it last existed in the zone it left (CR 707.2, 608.2h): of a permanent that left the
     * battlefield, what a copy effect or its face-down status made it there, not the card it is now. Null: it left no zone known.
     */
    fun lastKnownForToken(id: ObjectId): CopiableValues? {
        val m = arcanum.engine.query.Lki.move(state, id) ?: return null
        return shapedForToken(m.before, m.seen?.copiable ?: plain(m.before))
    }

    private fun shapedForToken(o: GameObject?, values: CopiableValues): CopiableValues {
        val printed = o?.definition?.takeIf { !o.faceDown && !o.merged && doubleFaced(it.layout) && it.faces.size > 1 }
        // A double-faced permanent under a copy effect: each of its faces has what the effect gives (CR 707.8a), a multi-part object's
        // layout and parts too (a Room, a prepare creature: a layout per face, CR 712.6)
        if (printed != null && !doubleFaced(values.layout)) {
            val face = values.copy(up = 0)
            if (face.layout == Layout.Normal && face.faces.size == 1)
                return CopiableValues(printed.layout, printed.faces.map { face.faces.single() }, o.face, face.gained, face.createdBy)
            return CopiableValues(printed.layout, emptyList(), o.face, face.gained, face.createdBy).withFaceParts(printed.faces.map { face.definition })
        }
        return when (values.layout) {
            is Layout.Meld -> faceUp(values)
            Layout.Flip, Layout.Split -> values.copy(up = 0)
            else -> values
        }
    }

    private fun worked(id: ObjectId, visiting: Set<ObjectId>): Worked? {
        memo[id]?.let { return it }
        if (id in visiting) return null
        val result = compute(id, visiting + id)
        // Values worked out while a static copy finds what it affects leave that copy out: not kept
        if (evaluating.isEmpty()) memo[id] = result
        return result
    }

    private fun compute(id: ObjectId, visiting: Set<ObjectId>): Worked? {
        state.stackItems[id]?.kind?.let { kind ->
            // CR 707.10: a copy of a spell copies the original's copiable values
            if (kind is StackItemKind.SpellCopy) {
                val original = worked(kind.copied, visiting)?.withoutBestow()
                val last = if (original != null) null else state.stackItems[id]?.snapshots?.firstOrNull { it.id == kind.copied }
                val copy = (original ?: last?.let { ofSpellThatLeft(it, kind) })
                    // spm: its own exceptions (CR 707.9b)
                    ?.except(kind.except)
                // cr 03, CR 702.103c, e: a copy of a bestowed Aura spell is a bestowed Aura spell until it ceases to be (its own cast facts)
                val bestowed = (original != null || last?.copiable != null) && state.stackItems[id]?.cast?.alternative?.keyword == arcanum.api.Keyword.Bestow.Kind
                return if (bestowed) copy?.withBestow() else copy
            }
        }
        val o = state.obj(id) ?: return null
        // CR 613.2b, 708.2a: face down, its copiable values are the face-down values whatever it is
        if (o.faceDown) return Worked(CopiableValues.of(faceDown(o)), listOf(IndexedFace(0, faceDown(o))))
        val definition = o.definition
        var worked = CopiableValues(definition.layout, definition.faces, o.face, o.gainedInCopying, o.createdBy, o.faceParts).let { Worked(it, inEffect(it, o)) }
        // CR 719.3: cast prototyped, on the Stack and the battlefield its mana cost, colour, power and toughness are its prototype's
        if (o.castOrNone.prototyped && (o.zone == Zone.Stack || o.zone == Zone.Battlefield))
            worked = worked.map(::prototyped)
        // CR 731.2a, 702.140e: a merged permanent has the characteristics of its topmost component and the abilities of all, a
        // copy effect timestamped as the objects merged (the latest merge)
        // fin: a melded permanent has only the combined back face's characteristics (CR 713.5c); cr 45: and those of what has merged with it since
        val merges = o.mutations
        var mergeDue = merges.isNotEmpty()
        val mergedAt = merges.maxOfOrNull { it.timestamp } ?: 0
        // CR 613.2a, 613.7, 707.2: copy effects (the merge among them) in timestamp order: a later copy effect overrides the merge
        var unformed: Worked? = null
        copyEffectsOn(id).forEach { (effect, copy) ->
            if (mergeDue && effect.timestamp > mergedAt) { worked = merged(o, worked); mergeDue = false }
            if (isForm(copy)) {
                if (unformed == null) unformed = worked
                worked = worked.except(copy.except)
                return@forEach
            }
            val copied = effect.copiedValues?.let { fixed -> copiedByEffect(fixed, o.flipped).let { Worked(it, inEffect(it, o)) } }
                ?: copiedLive(effect, copy, o, visiting)
            if (copied != null) {
                worked = copied.except(copy.except)
                unformed = null
            }
        }
        unformed?.let { beforeForm[id] = it } ?: beforeForm.remove(id)
        if (mergeDue) worked = merged(o, worked)
        // CR 702.103b: a bestowed spell or permanent is an Aura enchantment with enchant creature (cr 03: not a copiable value, CR 707.2)
        if (o.bestowed) worked = worked.withBestow()
        return worked
    }

    /** The faces of [values] whose characteristics [o] has: the one up, and what it gained in copying, in neither half. Of a
     * double-faced object whose faces are multi-part, the parts of the face up, by their index in that face (CR 712.6). */
    private fun inEffect(values: CopiableValues, o: GameObject): List<IndexedFace> {
        val up = values.faceUp
        // CR 707.3, 110.5: a flip card face is the version its object's flipped status picks
        val upIndex = if (up !== values && up.layout == Layout.Flip && o.flipped) 1 else up.up
        return when {
            // CR 709.4: a split card outside the Stack has both halves' characteristics; a fused split spell too (709.4d)
            up.layout == Layout.Split && (o.zone != Zone.Stack || o.castOrNone.fused) -> up.faces.mapIndexed { i, f -> IndexedFace(i, f) }
            else -> listOfNotNull(up.faces.getOrNull(upIndex)?.let { IndexedFace(upIndex, it) })
        } + gainedPart(values)
    }

    /** CR 731.2a, 702.140e: the topmost component's faces, then the other components' abilities ([IndexedFace.abilitiesOnly]). In its
     * copiable values those are [CopiableValues.gained] with its own card on top, its faces as printed, so no face or door decides
     * whether it has them; with another card on top that card's face holds them all. It is one object, not double-faced (CR 701.27h). */
    private fun merged(o: GameObject, own: Worked): Worked {
        fun part(p: arcanum.engine.state.MergedPart): IndexedFace? =
            p.definition.faces.getOrNull(p.face)?.let { IndexedFace(p.face, it, card = p.id.card) }
        val top = o.mergedAbove.firstOrNull()?.let { listOfNotNull(part(it)) } ?: own.faces
        // cr 45: a melded permanent's other meld card gives nothing of its own (CR 713.5c)
        // ktk fixes 3, CR 731.2e, 708.2: nor does a component lying face down under a face-up one, which has no characteristics to give
        val others = o.mutations.drop(if (o.mergedAbove.isEmpty()) 0 else 1).filterNot(o::faceDown).mapNotNull(::part) +
            (if (o.mergedAbove.isEmpty() || o.ownCardFaceDown) emptyList() else own.faces)
        val all = top + others.map { it.copy(abilitiesOnly = true) }
        if (o.mergedAbove.isEmpty() && !doubleFaced(own.values.layout))
            return Worked(own.values.copy(gained = own.values.gained + others.flatMap { it.face.abilities }), all)
        return Worked(copiedFace(all)?.let(CopiableValues::of) ?: own.values, all)
    }

    /** The copy effects that apply to [id] now, in timestamp order (CR 613.2a, 613.7), as [Layers.explain] lists them: none for an
     * object face down (CR 708.2a). */
    fun copiesOn(id: ObjectId): List<AppliedCopy> {
        val o = state.obj(id) ?: return emptyList()
        if (o.faceDown) return emptyList()
        return copyEffectsOn(id).filterNot { isForm(it.second) }.map { (effect, copy) ->
            val static = staticCopies.firstOrNull { effect.id == arcanum.engine.state.EffectId("static-copy:${it.source.id}:${it.index}") }
            val original = (copy.objects as? arcanum.api.Objects.Bound)?.let { (effect.names[it.name] as? arcanum.engine.state.NamedValue.Objects)?.ids?.firstOrNull() }
                ?: Evaluator(PrintedBoard(state, this), Context(you = effect.controller, self = effect.source, names = effect.names)).objects(copy.objects).firstOrNull()
            val values = (effect.copiedValues ?: original?.let(::values))?.let { copiedByEffect(it, o.flipped) }
            AppliedCopy(
                source = if (static != null) EffectSource.StaticAbility(static.source.id, AbilityOrigin.Printed(static.source.face, static.index))
                    else EffectSource.EffectObject(effect.id),
                madeBy = effect.source, duration = if (static != null) null else effect.duration, timestamp = effect.timestamp,
                original = original, name = values?.faces?.getOrNull(values.up)?.name?.takeIf { it.isNotEmpty() },
            )
        }
    }

    /** The copy effects on [id] in timestamp order (CR 613.7): effect objects locked on it, and static abilities of permanents
     * whose `affects` include it ([staticCopies]), as effect objects of the ability's timestamp. */
    private fun copyEffectsOn(id: ObjectId): List<Pair<EffectObject, Mechanic.CopyOf>> =
        // CR 611.2b: a copy effect lasting "for as long as" a condition holds stops applying as soon as it doesn't (the view doesn't wait for
        // the flow that notices to end the effect object)
        (state.effects.values.filter { it.locked?.contains(id) == true && stillLasts(it) &&
            !arcanum.engine.resolution.Effects.followedElsewhere(state, it.locked, id) }
            .flatMap { e -> e.mechanics.filterIsInstance<Mechanic.CopyOf>().map { e to it } } + staticCopiesOn(id))
            .sortedBy { it.first.timestamp }

    private var judgingDuration = false

    // cr 77
    /** Who controls each object after layer 2, for the durations of copy effects ([stillLasts]), worked out as though each of those effects lasts. */
    private val controllers: Map<ObjectId, PlayerId> by lazy { LayerRun(state, reads = reads, copiesLast = true).controllers() }

    /** Whether a copy effect's "for as long as" condition holds. The condition is judged on the board as printed; while it is, the copy
     * effects it reads about are taken as lasting, which ends the loop of a condition about a permanent that is itself copied.
     * cr 77, CR 611.2b, 613.1b: who controls a permanent is what the effects that change it make it ("for as long as you control this creature"). */
    private fun stillLasts(effect: EffectObject): Boolean {
        if (effect.duration !is arcanum.api.Duration.AsLongAs || judgingDuration || allLast) return true
        judgingDuration = true
        try { return Layers.active(state, PrintedBoard(state, this, controllers), effect) } finally { judgingDuration = false }
    }

    /** A static ability with a copy effect (CR 613.2a, 707.2: "… is a copy of …") printed on [source], a permanent. */
    private class StaticCopy(val source: GameObject, val index: Int, val ability: Ability.Static, val copy: Mechanic.CopyOf)

    /** Static abilities with copy effects among the permanents' printed abilities (an ability a copy effect gives isn't one). */
    private val staticCopies: List<StaticCopy> by lazy {
        state.battlefield.mapNotNull { state.obj(it) }.filter { !it.phasedOut && !it.ownCardFaceDown && !it.faceDown }.flatMap { o ->
            o.definition.faces.getOrNull(o.face)?.abilities.orEmpty().mapIndexedNotNull { i, a ->
                (a as? Ability.Static)?.let { s -> s.mechanics.filterIsInstance<Mechanic.CopyOf>().firstOrNull()?.let { StaticCopy(o, i, s, it) } }
            }
        }
    }

    /** The static copies being worked out now: one read again while its own affected objects are found doesn't apply. */
    private val evaluating = mutableSetOf<StaticCopy>()

    /** The static copy effects that apply to [id] (CR 613.2a): the ability's condition holds and its `affects` include [id], both
     * read on the copiable values (layer 1 comes first, CR 613.8 aside). The copied values are those it fixed as it first started to
     * apply ([GameObject.fixedCopies], CR 707.2c), or, until that is kept, those the object copied has now. */
    private fun staticCopiesOn(id: ObjectId): List<Pair<EffectObject, Mechanic.CopyOf>> {
        val fixed = state.obj(id)?.fixedCopies.orEmpty()
        return applyingOn(id).map { sc ->
            val controller = sc.source.controller ?: sc.source.owner
            EffectObject(
                id = arcanum.engine.state.EffectId("static-copy:${sc.source.id}:${sc.index}"), mechanics = listOf(sc.copy),
                affects = sc.ability.affects, locked = listOf(id), source = sc.source.id, controller = controller,
                timestamp = sc.source.timestamp, createdTurn = 0, duration = arcanum.api.Duration.Indefinitely,
                copiedValues = fixed.firstOrNull { it.source == sc.source.id && it.ability == sc.index }?.values,
            ) to sc.copy
        }
    }

    /** The static copies whose condition holds and whose `affects` include [id]. */
    private fun applyingOn(id: ObjectId): List<StaticCopy> {
        if (staticCopies.isEmpty()) return emptyList()
        return staticCopies.filter { it !in evaluating }.filter { sc ->
            evaluating += sc
            try {
                val e = Evaluator(PrintedBoard(state, this), Context(you = sc.source.controller ?: sc.source.owner, self = sc.source.id))
                val affected = (sc.ability.affects as? arcanum.api.Affected.Objects)?.let { e.objects(it.objects) }.orEmpty()
                id in affected && sc.ability.condition?.let { !e.holds(it) } != true
            } finally {
                evaluating -= sc
            }
        }
    }

    /**
     * CR 707.2c: the fixed copies [id] should keep now: those it has of static copy effects that still apply, and, for each that
     * applies without one, the values the object it copies has now (a copy effect finding nothing fixes nothing). Null when the
     * permanents have no static copy effect and [id] keeps none.
     */
    fun fixedCopiesNow(id: ObjectId): List<arcanum.engine.state.FixedCopy>? {
        val o = state.obj(id) ?: return null
        if (staticCopies.isEmpty() && o.fixedCopies.isEmpty()) return null
        return applyingOn(id).mapNotNull { sc ->
            o.fixedCopies.firstOrNull { it.source == sc.source.id && it.ability == sc.index } ?: run {
                val controller = sc.source.controller ?: sc.source.owner
                val original = Evaluator(PrintedBoard(state, this), Context(you = controller, self = sc.source.id)).objects(sc.copy.objects).firstOrNull()
                original?.takeIf { it != id }?.let(::forCopyEffect)?.let { arcanum.engine.state.FixedCopy(sc.source.id, sc.index, it) }
            }
        }
    }

    /** What copying the original gives [o] while the effect is read each time ([EffectObject.copiedValues] not fixed). */
    private fun copiedLive(effect: EffectObject, copy: Mechanic.CopyOf, o: GameObject, visiting: Set<ObjectId>): Worked? {
        val evaluator = Evaluator(PrintedBoard(state, this), Context(you = effect.controller, self = effect.source, names = effect.names))
        // cr 03: a bestowed Aura copied is the card it is (CR 702.103b, 707.2: the bestow change isn't copied)
        val original = worked(evaluator.objects(copy.objects).firstOrNull() ?: return null, visiting)?.withoutBestow() ?: return null
        val values = copiedByEffect(original.values, o.flipped)
        // Halves, flip versions and what is in no face come from the values themselves; else it has what the original has
        val own = values.layout == Layout.Split || values.layout == Layout.Flip || values.gained.isNotEmpty() || values.faceParts.isNotEmpty()
        return Worked(values, if (own) inEffect(values, o) else original.faces)
    }

    companion object {
        /** reaudit cr 10: the name a copiable effect of an "as ~ enters" ability keeps its object under (CR 613.2a): a copy effect of the object's own
         * values, [Mechanic.CopyOf.except] what the ability made it ("a 3/3 creature with flying"). */
        const val FORM = "\$form"

        /** Whether [copy] is such an effect: it copies nothing else. */
        fun isForm(copy: Mechanic.CopyOf): Boolean = (copy.objects as? arcanum.api.Objects.Bound)?.name == FORM

        /** What an "as ~ enters" ability makes its object with [mechanics], as exceptions to its copiable values, numbers read by [value]; null when it
         * doesn't set power and toughness (then it isn't a copiable effect, CR 613.2a) or does something copiable values can't hold. */
        fun formOf(mechanics: List<Mechanic>, value: (arcanum.api.Value) -> Int): List<CopyException>? {
            if (mechanics.none { it is Mechanic.SetPowerToughness && it.power != null && it.toughness != null }) return null
            return mechanics.map { m ->
                when (m) {
                    is Mechanic.SetPowerToughness -> CopyException.PowerToughness(value(m.power ?: return null), value(m.toughness ?: return null))
                    is Mechanic.GainAbilities -> CopyException.AddAbilities(m.abilities)
                    is Mechanic.SetTypes -> if (m.remove.isNotEmpty() || m.removeSubtypes.isNotEmpty()) return null
                        else CopyException.Types(m.add, m.addSubtypes, m.addSupertypes, m.removeSupertypes, m.replaceSubtypes, m.replaceTypes)
                    else -> return null
                }
            }
        }

        // cr 34
        /** What a copy of a spell, [kind], has once that spell has left the Stack, [last] being the spell as it last was there (CR 707.10, 608.2h): its
         * copiable values ([keepingValues]), not what other effects made it (CR 707.2). */
        private fun ofSpellThatLeft(last: arcanum.engine.state.ObjectSnapshot, kind: StackItemKind.SpellCopy): Worked? {
            val c = last.characteristics ?: return null
            val values = last.copiable ?: kind.values ?: return Worked(CopiableValues.of(c.asFace()), listOf(IndexedFace(0, c.asFace())))
            val up = values.faceUp
            // CR 709.4d: a fused split spell has both halves' characteristics
            val faces = if (up.layout == Layout.Split && c.name.orEmpty().contains(" // ")) up.faces.mapIndexed { i, f -> IndexedFace(i, f) }
                else listOf(up.faces.getOrNull(up.up)?.let { IndexedFace(up.up, it) } ?: IndexedFace(0, c.asFace()))
            return Worked(values, faces + gainedPart(values))
        }

        /** [last], a spell as it is or last was on the Stack, with its copiable [values] when its characteristics don't say them: another effect
         * changed its colours, types, name, abilities or size, which a copy of it doesn't have (CR 707.2). */
        fun keepingValues(last: arcanum.engine.state.ObjectSnapshot, values: CopiableValues?): arcanum.engine.state.ObjectSnapshot {
            val c = last.characteristics ?: return last
            if (last.copiable != null || values == null || values.faces.size != 1) return last
            val face = values.faces.single()
            val own = initial(null, listOf(IndexedFace(0, face)), null)
            fun Characteristics.printed() = abilities.filter { it.origin is AbilityOrigin.Printed }.map { it.ability }
            val same = c.name == own.name && c.manaCost == own.manaCost && c.colors.toSet() == own.colors.toSet() && c.supertypes == own.supertypes &&
                c.types == own.types && c.subtypes == own.subtypes && c.power == own.power && c.toughness == own.toughness && c.printed() == own.printed()
            return if (same) last else last.copy(copiable = values)
        }

        // khm sweep
        /** The characteristics a copy of a spell, [item], had as it ceased to exist (CR 707.10, 707.10a): the copiable values of the
         * spell it copied as that was when copied, with the copy's exceptions; for its last known information (CR 608.2h). */
        fun ofCopyThatLeft(item: arcanum.engine.state.StackItem): Characteristics? {
            val kind = item.kind as? StackItemKind.SpellCopy ?: return null
            val worked = item.snapshots.firstOrNull { it.id == kind.copied }?.let { ofSpellThatLeft(it, kind) }?.except(kind.except) ?: return null
            return initial(null, worked.faces, item.timestamp)
        }

        // bro chunk 03
        /** [except] with [CopyException.OwnPowerToughness] fixed to [own]'s power and toughness, the entering object's as it enters
         * (its prototype's when cast prototyped, CR 719.3b; CR 707.9b). */
        fun ownPowerToughness(except: List<CopyException>, own: Characteristics?): List<CopyException> =
            if (CopyException.OwnPowerToughness !in except) except else except.mapNotNull { x ->
                if (x != CopyException.OwnPowerToughness) x
                else CopyException.PowerToughness(own?.power ?: return@mapNotNull null, own.toughness ?: return@mapNotNull null)
            }
        // akh chunk 04
        /** [except] with each [CopyException.IfMarked] judged by [marks], those the object entering as the copy has as it enters: its exceptions
         * when it has the mark ("if this creature was embalmed", CR 702.128b, 707.9b), else none. */
        fun forMarks(except: List<CopyException>, marks: List<arcanum.api.ObjectMark>): List<CopyException> =
            if (except.none { it is CopyException.IfMarked }) except else except.flatMap { x ->
                if (x is CopyException.IfMarked) (if (x.mark in marks) forMarks(x.then, marks) else emptyList()) else listOf(x)
            }
        /** [o]'s copiable values from its card alone (or its face-down values, CR 708.2a), before copy effects and the rest of layer 1:
         * what [arcanum.engine.state.ObjectSnapshot.copiable] is compared with. */
        fun plain(o: GameObject): CopiableValues =
            if (o.faceDown) CopiableValues.of(faceDown(o))
            else CopiableValues(o.definition.layout, o.definition.faces, o.face, o.gainedInCopying, o.createdBy, o.faceParts)

        /** A merged permanent's [faces] as one face (CR 707.2): the first face, with the abilities of its other components (CR
         * 731.2a, 702.140e: they are part of its copiable values). */
        private fun copiedFace(faces: List<IndexedFace>): FaceDefinition? {
            val main = faces.firstOrNull { !it.abilitiesOnly }?.face ?: return null
            val others = faces.filter { it.abilitiesOnly }.flatMap { it.face.abilities }
            return if (others.isEmpty()) main else main.copy(abilities = main.abilities + others)
        }

        /** Whether [layout] is that of a card that can turn over to its other face (CR 712.7). */
        private fun doubleFaced(layout: Layout) = layout == Layout.Transform || layout == Layout.ModalDoubleFaced

        /** The face up's values (CR 707.8): of a double-faced object whose faces are multi-part, that face's layout and parts. cr 94, CR 731.2a, 702.140e:
         * with the abilities it has from what is merged under it (a creature mutated under a melded permanent), which are copiable too. */
        private fun faceUp(values: CopiableValues) = if (values.faceParts.isNotEmpty()) values.faceUp
            else CopiableValues.of(values.faces.getOrElse(values.up) { FaceDefinition("") }.let { it.copy(abilities = it.abilities + values.gained) })

        /**
         * What a copy effect takes from [values]: of a double-faced object, the face up (CR 707.8); of a flip card both
         * versions, the copy's own [flipped] status choosing (CR 707.2, 707.3); else all of them: a split card's halves (CR
         * 709.5b) and the alternative characteristics of an Adventure, an Omen or a prepare spell (CR 716.2b, 721.2b, 723.2b).
         */
        fun copiedByEffect(values: CopiableValues, flipped: Boolean): CopiableValues {
            val copied = if (doubleFaced(values.layout) || values.layout is Layout.Meld) faceUp(values) else values
            return if (copied.layout == Layout.Flip) copied.copy(up = if (flipped) 1 else 0) else copied
        }

        /**
         * CR 707.9: the exceptions of a copy effect, on each face. A prepare spell's characteristics ignore them (CR 723.3c). An
         * ability a split card gains in copying is in neither half (CR 707.9a, 709.5): it is held once, in [CopiableValues.gained].
         */
        fun exceptions(values: CopiableValues, except: List<CopyException>): CopiableValues {
            // A layout per face (CR 712.6): each face's parts as that layout has them; what is in none of them, once
            if (values.faceParts.isNotEmpty()) {
                val parts = values.faceParts.map { exceptions(CopiableValues(it.layout, it.faces, gained = values.gained), except) }
                return values.withFaceParts(parts.map { it.definition }).copy(gained = (parts.getOrNull(values.up) ?: parts.first()).gained)
            }
            val faces = values.faces.mapIndexed { i, f -> if (values.layout == Layout.Prepare && i > 0) f else exceptions(f, onEachFace(values.layout, except)) }
            return values.copy(faces = faces, gained = except.fold(values.gained) { gained, e -> when (e) {
                is CopyException.AddAbilities -> if (values.layout == Layout.Split) gained + e.abilities else gained
                is CopyException.WithoutKeyword -> gained.filterNot { it is Keyword && it.kind == e.keyword }
                else -> gained
            } })
        }

        private fun onEachFace(layout: Layout, except: List<CopyException>) =
            if (layout == Layout.Split) except.filterNot { it is CopyException.AddAbilities } else except

        /** What [values] gained in copying as a part of its own, after its faces: [AbilityOrigin.Printed] names it by a face index no face has. */
        private fun gainedPart(values: CopiableValues): List<IndexedFace> = if (values.gained.isEmpty()) emptyList()
            else listOf(IndexedFace(maxOf(values.faces.size, values.faceParts.maxOfOrNull { it.faces.size } ?: 0),
                FaceDefinition("", abilities = values.gained), abilitiesOnly = true, gained = true))

        /** CR 708.2a: a 2/2 face-down creature with no text, no name, no subtypes and no mana cost. */
        val FACE_DOWN = FaceDefinition(
            name = "", types = listOf(CardType.Creature), power = PrintedNumber.Fixed(2), toughness = PrintedNumber.Fixed(2),
        )

        /** CR 719.3b: [face] with its prototype's mana cost, power and toughness, and the colour of that mana cost (CR 202.2). */
        fun prototyped(face: FaceDefinition): FaceDefinition {
            val p = face.abilities.filterIsInstance<arcanum.api.Keyword.Prototype>().firstOrNull() ?: return face
            val cost = p.cost.parts.filterIsInstance<arcanum.api.CostPart.Mana>().firstOrNull()?.cost ?: return face
            return face.copy(manaCost = cost, colorIndicator = null, power = PrintedNumber.Fixed(p.power), toughness = PrintedNumber.Fixed(p.toughness))
        }

        /** CR 702.168a, 701.58a: a disguised or cloaked face-down object is a 2/2 creature with ward {2}. */
        val FACE_DOWN_WARD = FACE_DOWN.copy(abilities = listOf(arcanum.api.Keyword.Ward(arcanum.api.Cost.mana(arcanum.api.ManaCost.parse("{2}")!!))))

        /** reaudit cr 13, CR 406.3a, 315.5b: a card face down outside the battlefield and the Stack (exiled face down, foretold, a hidden agenda
         * conspiracy) has no characteristics. */
        val NO_CHARACTERISTICS = FaceDefinition(name = "")

        /** The face-down values of [o] (CR 708.2a): with ward {2} while it is cloaked, or face down since it was cast disguised (not
         * once it has been turned face up: face down again, it is a plain 2/2); m19: the characteristics the instruction that put it
         * onto the battlefield face down listed (CR 708.2), until it is turned face up. These are a face-down permanent's or spell's: one
         * anywhere else has none ([NO_CHARACTERISTICS]). */
        fun faceDown(o: arcanum.engine.state.GameObject): FaceDefinition =
            if (o.zone != Zone.Battlefield && o.zone != Zone.Stack) NO_CHARACTERISTICS
            else o.statuses.status<arcanum.engine.state.ObjectStatus.FaceDownAs>()?.takeIf { !o.turnedFaceUp }?.face
                ?: if (arcanum.api.ObjectMark.Cloaked in o.marks ||
                (o.castOrNone.alternative?.keyword == arcanum.api.Keyword.Disguise.Kind && !o.turnedFaceUp)) FACE_DOWN_WARD
            else FACE_DOWN

        /** CR 702.103b: "becomes an Aura enchantment and gains enchant creature" (no longer a creature, nor of a creature
         * type). */
        fun bestowed(face: FaceDefinition): FaceDefinition = face.copy(
            types = listOf(CardType.Enchantment),
            subtypes = face.subtypes.filter { Subtypes.kindOf(it) != SubtypeKind.Creature && it.name != "Aura" } + arcanum.api.Subtype("Aura"),
            abilities = face.abilities + Keyword.Enchant(arcanum.api.TargetKind.Objects(arcanum.api.ObjectFilter.Type(CardType.Creature))),
        )

        /** CR 707.9: an exception becomes part of the copiable values; one that provides a characteristic leaves out the copied
         * object's characteristic-defining abilities that define it (CR 707.9d). */
        fun exceptions(face: FaceDefinition, except: List<CopyException>): FaceDefinition =
            applied(withoutDefining(face, definedBy(except)), except)

        /** The layers of the characteristics [except] provides (CR 707.9d): power and toughness, colours (with "in addition to its other
         * colors" too: only types added "in addition to its other types" keep their defining abilities), subtypes when they are set. */
        private fun definedBy(except: List<CopyException>): Set<arcanum.api.Layer> = except.flatMapTo(mutableSetOf()) { e ->
            when (e) {
                is CopyException.PowerToughness, CopyException.OwnPowerToughness -> listOf(arcanum.api.Layer.PowerToughnessDefining)
                is CopyException.Colors -> listOf(arcanum.api.Layer.Color)
                is CopyException.Types -> if (e.replaceSubtypes || e.replaceTypes) listOf(arcanum.api.Layer.Type) else emptyList()
                else -> emptyList()
            }
        }

        /** [face] without its characteristic-defining abilities (CR 604.3) that define a characteristic of [layers]; a defining keyword
         * (changeling, devoid) by what it expands to. */
        private fun withoutDefining(face: FaceDefinition, layers: Set<arcanum.api.Layer>): FaceDefinition {
            if (layers.isEmpty()) return face
            fun defines(a: Ability.Static) = a.characteristicDefining && a.mechanics.any { Layers.layerOf(it, true) in layers }
            val kept = face.abilities.mapNotNull { a ->
                when {
                    a is Ability.Static && defines(a) -> a.mechanics.filterNot { Layers.layerOf(it, true) in layers }
                        .takeIf { it.isNotEmpty() }?.let { a.copy(mechanics = it) }
                    a is Keyword && KeywordExpansions.expand(a).orEmpty().any { it is Ability.Static && defines(it) } -> null
                    else -> a
                }
            }
            return if (kept == face.abilities) face else face.copy(abilities = kept)
        }

        private fun applied(face: FaceDefinition, except: List<CopyException>): FaceDefinition = except.fold(face) { f, e ->
            when (e) {
                is CopyException.Name -> f.copy(name = e.name)
                is CopyException.Types -> f.copy(
                    // ltr chunk 13: "it loses all other card types": only the added types and the subtypes that go with them (CR 205.1b)
                    types = if (e.replaceTypes) e.add.distinct() else (f.types + e.add).distinct(),
                    // woe fixes: setting both card types and creature types ("it's a legendary Human Mercenary Villain creature") replaces the
                    // creature types too (CR 205.1a)
                    // emn chunk 13: a type it already has is listed once (a Spirit copied as "a Spirit in addition to its other types", CR 205.1b)
                    subtypes = ((if (e.replaceTypes) f.subtypes.filter { s -> Subtypes.kindOf(s).types.any { it in e.add } }
                        else f.subtypes).let { kept -> if (e.replaceSubtypes) kept.filter { Subtypes.kindOf(it) != SubtypeKind.Creature } else kept } +
                        e.addSubtypes.mapNotNull { (it as? arcanum.api.SubtypeRef.Literal)?.subtype }).distinct(),
                    supertypes = ((f.supertypes + e.addSupertypes).distinct() - e.removeSupertypes.toSet()),
                )
                // one chunk 07: the final colours are the copiable value, whatever the mana cost says (CR 707.9b)
                is CopyException.Colors -> ((if (e.add) colorsOf(f) else emptyList<Color>()) + e.colors.mapNotNull { (it as? arcanum.api.ColorRef.Literal)?.color })
                    .distinct().let { colors -> f.copy(colorIndicator = colors, colors = colors) }
                is CopyException.PowerToughness -> f.copy(power = PrintedNumber.Fixed(e.power), toughness = PrintedNumber.Fixed(e.toughness))
                // cr 40, CR 702.165c: above a backup ability, which grants only what is printed below it: not what the copy effect gives
                is CopyException.AddAbilities -> f.copy(abilities = if (f.abilities.any { (it as? Keyword)?.kind in KeywordMeanings.faceDependent })
                    e.abilities + f.abilities else f.abilities + e.abilities)
                is CopyException.WithoutKeyword -> f.copy(abilities = f.abilities.filterNot { it is Keyword && it.kind == e.keyword })
                is CopyException.ManaCostOf -> f.copy(manaCost = e.cost)
                // gtc chunk 12: replaced by the ability itself as the copy effect is created (CR 707.9b)
                CopyException.ThisAbility -> f
                // bro: replaced by fixed values as the object enters as a copy (CR 707.9b)
                CopyException.OwnPowerToughness -> f
                // snc fixes: fixed as the copy is made (Effects.addCopy, CR 707.9b, 306.5b)
                is CopyException.Loyalty -> (e.loyalty as? arcanum.api.Value.Fixed)?.let { f.copy(loyalty = PrintedNumber.Fixed(it.value)) } ?: f
                // khm chunk 05: only when the copy is that type so far (CR 707.9b)
                is CopyException.IfType -> if (e.cardType in f.types) exceptions(f, e.then) else f
                // akh chunk 04: judged by the marks of the object entering as the copy as it enters ([forMarks]); none known here
                is CopyException.IfMarked -> f
            }
        }

        /** CR 202.2, 204: colours from the mana cost and colour indicator. */
        fun colorsOf(face: FaceDefinition): List<Color> {
            face.colors?.let { set -> return Color.all.filter { it in set } }
            val fromCost = face.manaCost?.symbols.orEmpty().flatMap { Evaluator.symbolColors(it) }
            return Color.all.filter { it in fromCost || it in face.colorIndicator.orEmpty() }
        }

        /** An object's characteristics before layers 2–7, from its copiable faces. */
        fun initial(o: GameObject?, faces: List<IndexedFace>, timestamp: Long?): Characteristics {
            val merged = faces.filterNot { it.abilitiesOnly }.map { it.face }
            val onBattlefield = o?.zone == Zone.Battlefield
            // Every object's starting values are worked out for each view (a library's cards too): one face, the usual
            // case, takes its values as they are; each face's colours are worked out once
            val single = merged.singleOrNull()
            return Characteristics(
                name = if (single != null) single.name.ifEmpty { null }
                    else merged.map { it.name }.filter { it.isNotEmpty() }.joinToString(" // ").ifEmpty { null },
                manaCost = when {
                    single != null -> single.manaCost
                    merged.all { it.manaCost == null } -> null
                    else -> ManaCost(merged.flatMap { it.manaCost?.symbols.orEmpty() })
                },
                colors = if (single != null) colorsOf(single)
                    else merged.flatMapTo(HashSet()) { colorsOf(it) }.let { all -> Color.all.filter { it in all } },
                supertypes = merged.flatMapDistinct { it.supertypes },
                types = merged.flatMapDistinct { it.types },
                subtypes = merged.flatMapDistinct { it.subtypes },
                power = merged.firstNotNullOfOrNull { it.power }?.let(::number),
                toughness = merged.firstNotNullOfOrNull { it.toughness }?.let(::number),
                // CR 306.5c, 310.4c: on the battlefield, loyalty and defense are the counters
                loyalty = if (onBattlefield && merged.any { it.loyalty != null }) o.counters(CounterKind.Loyalty)
                    else merged.firstNotNullOfOrNull { it.loyalty }?.let(::number),
                defense = if (onBattlefield && merged.any { it.defense != null }) o.counters(CounterKind.Defense)
                    else merged.firstNotNullOfOrNull { it.defense }?.let(::number),
                abilities = expand(faces.flatMap { f ->
                    f.face.abilities.mapIndexed { i, a -> AbilityInstance(a, AbilityOrigin.Printed(f.index, i, f.card), timestamp) }
                }),
                identity = single?.identity ?: merged.firstNotNullOfOrNull { it.identity },
            )
        }

        /** [part] of every face, each value once: one face's list as it is when it can't hold a value twice. */
        private inline fun <T> List<FaceDefinition>.flatMapDistinct(part: (FaceDefinition) -> List<T>): List<T> {
            val single = singleOrNull() ?: return flatMap(part).distinct()
            val values = part(single)
            return if (values.size < 2) values else values.distinct()
        }

        /** A printed number before characteristic-defining abilities (CR 208.2a): `*` counts as its addend, X as 0. */
        fun number(printed: PrintedNumber): Int = when (printed) {
            is PrintedNumber.Fixed -> printed.value
            is PrintedNumber.Star -> printed.plus
            PrintedNumber.X -> 0
        }

        /**
         * Each ability with its keyword's expansion after it (D18, D38: keywords expand while the view is derived) and
         * the rules of its label ([KeywordExpansions.withLabelRules]). A keyword without an expansion gets abilities that
         * stop with a manual step at its natural moment ([KeywordMeanings]).
         */
        fun expand(instances: List<AbilityInstance>, depth: Int = 0): List<AbilityInstance> = instances.flatMapIndexed { i, inst ->
            val ability = KeywordExpansions.withLabelRules(inst.ability)
            val head = if (ability == inst.ability) inst else inst.copy(ability = ability)
            if (ability is Keyword && depth < 3) {
                // CR 702.165a, c: the abilities printed below it (backup), on the same face of the same card
                val on = inst.origin as? AbilityOrigin.Printed
                val below = if (ability.kind in KeywordMeanings.faceDependent)
                    instances.drop(i + 1).filter { x -> (x.origin as? AbilityOrigin.Printed)?.let { on == null || it.face == on.face && it.card == on.card } == true }
                        .map { it.ability } else emptyList()
                val expansion = KeywordMeanings.expand(ability, below)
                    .mapIndexed { i, a -> AbilityInstance(a, AbilityOrigin.Expansion(inst.origin, i), inst.timestamp) }
                listOf(head) + expand(expansion, depth + 1)
            } else listOf(head)
        }

        private fun Characteristics.asFace() = FaceDefinition(
            name = name ?: "", manaCost = manaCost, colorIndicator = colors, supertypes = supertypes, types = types,
            subtypes = subtypes, power = power?.let { PrintedNumber.Fixed(it) }, toughness = toughness?.let { PrintedNumber.Fixed(it) },
            abilities = abilities.filter { it.origin is AbilityOrigin.Printed }.map { it.ability }, identity = identity,
        )
    }
}

/** A face and its index on the card; [card]: of another component of a merged permanent, [abilitiesOnly]: only its abilities
 * count (CR 702.140e); [gained]: no face but what it gained in copying ([CopiableValues.gained]). */
internal data class IndexedFace(
    val index: Int, val face: FaceDefinition,
    val card: arcanum.engine.state.CardId? = null, val abilitiesOnly: Boolean = false, val gained: Boolean = false,
)

/** The board as printed (copiable values only): what copy effects look at to find their original. */
internal class PrintedBoard(override val state: GameState, private val copiable: Copiable,
    /** cr 77: who controls the permanents and spells where effects count (layer 2); null: by default. */
    private val controllers: Map<ObjectId, PlayerId>? = null) : Board {
    override fun characteristics(id: ObjectId): Characteristics? =
        copiable.faces(id)?.let { Copiable.initial(state.obj(id), it, state.obj(id)?.timestamp) }

    override fun controller(id: ObjectId): PlayerId? = controllers?.get(id) ?: state.obj(id)?.let { it.controller ?: it.owner }
        ?: state.stackItems[id]?.controller

    override fun readingEntered() {
        copiable.reads.entered = true
    }

    override fun readingLog() {
        copiable.reads.log = true
    }
}

/** Whether the ability is an instant's or sorcery's (CR 113.6: they work on the Stack). */
internal fun Characteristics.isInstantOrSorcery(): Boolean = isType(CardType.Instant) || isType(CardType.Sorcery)

internal fun Ability.isStatic(): Boolean = this is Ability.Static
