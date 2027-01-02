package arcanum.engine.view

import arcanum.api.Ability
import arcanum.api.isManaAbility
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Layer
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.Timing
import arcanum.api.Zone
import arcanum.api.ActivationRules
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.engine.change.plusSaturated
import arcanum.engine.change.timesSaturated
import arcanum.engine.query.Board
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItemKind

/**
 * The layer system (CR 613): works out every object's characteristics from the state. Layer 1 is [Copiable]; layers
 * 2–7 apply continuous effects from static abilities of objects where they function (CR 113.6), from effect objects,
 * and from counters, layer by layer:
 *
 * - within a layer, characteristic-defining abilities first (CR 613.3, 613.4a), then by dependency (CR 613.8) and
 *   timestamp (CR 613.7);
 * - an effect that started applying in an earlier layer keeps its affected set and keeps applying even if its ability
 *   is gone (CR 613.6);
 * - a static ability's effect has its object's timestamp, or its grant's if later (CR 613.7a);
 * - after layer 4, subtypes that no longer correspond to a type go (CR 205.3d) and lands get the mana abilities of
 *   their basic land types (CR 305.6);
 * - keyword abilities expand into their abilities as they are gained (D38).
 *
 * Dependency (CR 613.8a) is decided the way the rule says: an effect depends on another in the same layer if applying
 * the other would change whether it exists, what it applies to, or what it does to them.
 */
internal object Layers {
    /**
     * For tests: every shortcut taken to save work (a view kept across changes, an effect's resolution or the effects
     * of a layer kept across steps, a dependency not tried) is checked against working it out in full.
     */
    internal var checkShortcuts = false

    fun view(state: GameState): View {
        val cache = state.viewCache ?: return LayerRun(state).run()
        cache.view?.let { kept ->
            if (checkShortcuts) check(kept == LayerRun(state).run()) { "A kept view differs from the state's" }
            return kept
        }
        val run = LayerRun(state)
        return run.run().also { cache.set(it, readsLog = run.reads.log, readsEntered = run.reads.entered) }
    }

    /** [Explanation] of object [id] (spec §7.1): the layers worked out afresh, recording each effect that changed it. */
    fun explain(state: GameState, id: ObjectId): Explanation? = explain(state, listOf(id))[id]

    /** [Explanation]s of the objects [ids] that have characteristics, from one run of the layers. */
    fun explain(state: GameState, ids: Collection<ObjectId>): Map<ObjectId, Explanation> {
        if (ids.isEmpty()) return emptyMap()
        val run = LayerRun(state, traced = ids.toSet())
        val view = run.run()
        return ids.distinct().mapNotNull { id ->
            val base = run.base[id] ?: return@mapNotNull null
            val characteristics = view[id]?.characteristics ?: return@mapNotNull null
            val steps = run.trace[id].orEmpty().toList()
            id to Explanation(id, base, steps, characteristics, applied(state, steps), run.copies(id))
        }.toMap()
    }

    /** [steps] by the effect that made them, in the order each was first applied, with what made it and how long it
     * lasts. */
    private fun applied(state: GameState, steps: List<ExplainedEffect>): List<AppliedEffect> =
        steps.groupBy { it.source }.map { (source, own) ->
            val (madeBy, duration) = when (source) {
                is EffectSource.StaticAbility -> source.obj to null
                is EffectSource.Counters -> source.obj to null
                is EffectSource.EffectObject -> state.effects[source.effect].let { it?.source to it?.duration }
            }
            AppliedEffect(source, madeBy, duration, own.first().timestamp, own)
        }

    /** The layer a mechanic applies in; a characteristic-defining P/T applies in 7a (CR 613.4a). */
    fun layerOf(mechanic: Mechanic, characteristicDefining: Boolean): Layer? = when {
        mechanic is Mechanic.SetPowerToughness && characteristicDefining -> Layer.PowerToughnessDefining
        else -> mechanic.layer
    }

    /** Mechanics with a scope of their own: game rules (CR 613.11), not applied to the static ability's object. */
    fun isRule(mechanic: Mechanic): Boolean = mechanic is Mechanic.Replacement || mechanic is Mechanic.Prevention ||
        mechanic is Mechanic.CostChange || mechanic is Mechanic.TriggersAdditionalTime || mechanic is Mechanic.DamageCantBePrevented ||
        mechanic is Mechanic.EventDoesntTrigger || // fra
        mechanic is Mechanic.AdditionalCostOf || // otj
        mechanic == Mechanic.PermanentsCantPhaseIn // trk

    /** Whether an effect object still applies: its "for as long as" condition holds and what it lasts until is still
     * there (CR 611.2b, 610.3). Ending it is a change made by the flow that notices; the view doesn't wait for that. */
    fun active(state: GameState, board: Board, effect: EffectObject): Boolean = when (val d = effect.duration) {
        // mkm fix: tracked continuously, never through last known information: "for as long as this artifact remains tapped" ends
        // once it leaves the battlefield (CR 611.2b, 400.7: it is a new object), though it left tapped
        // reaudit cr 17, CR 702.26f: one tracking a permanent ends as it phases out, no longer seeing it
        is Duration.AsLongAs -> Evaluator(arcanum.engine.trigger.CurrentBoard(board), Context(effect.controller, effect.source, followed(state, effect)))
            .let { it.holds(d.condition) && !tracksPhasedOut(state, it, d.condition) }
        is Duration.UntilLeaves -> Evaluator(board, Context(effect.controller, effect.source, effect.names)).objects(d.objects)
            .any { state.obj(it)?.zone == Zone.Battlefield }
        // fra: while the card is where it was, or on the Stack being cast but not cast yet (CR 601.2a, 601.2i)
        is Duration.UntilCast -> ((d.objects as? arcanum.api.Objects.Bound)?.let { (effect.names[it.name] as? arcanum.engine.state.NamedValue.Objects)?.ids }
            ?: Evaluator(board, Context(effect.controller, effect.source, effect.names)).objects(d.objects)).any { id ->
            // being cast: on the Stack, not yet become cast (the provisional Stack item a cast's plan reads isn't that, CR 601.2i)
            state.obj(id) != null || (id as? ObjectId.Card)?.next()?.let { n -> state.obj(n)?.zone == Zone.Stack && state.log.none { entry ->
                (entry.change as? arcanum.engine.change.Change.StackItemAdded)?.let { it.item.id == n && arcanum.engine.change.Meaning.Cast in it.meanings } == true
            } } == true
        }
        // vow: "during that turn": only while the extra turn of that name is the current turn (CR 500.7, 611.2a)
        is Duration.DuringTurn -> (effect.names[d.turn] as? arcanum.engine.state.NamedValue.Name)?.name.let { it != null && it == state.turn.extraTurnKey }
        // znr: "during that combat phase": only while the additional phase of that name is under way (CR 500.8, 611.2a)
        is Duration.DuringPhase -> (effect.names[d.phase] as? arcanum.engine.state.NamedValue.Name)?.name.let { it != null && it == state.turn.phaseKey }
        // reaudit: "during your next turn": only in a later turn than the one it was made in, and only that player's (the effect ends with
        // that turn, Steps.cleanup; CR 611.2a)
        is Duration.DuringNextTurnOf -> effect.createdTurn < state.turn.number &&
            state.turn.active in Evaluator(board, Context(effect.controller, effect.source, effect.names)).players(d.players)
        else -> true
    }

    /** Whether [condition] of a "for as long as" duration tracks a phased-out permanent (CR 702.26f); of alternatives, only when each does. */
    private fun tracksPhasedOut(state: GameState, e: Evaluator, condition: arcanum.api.Condition): Boolean = when (condition) {
        is arcanum.api.Condition.ObjectMatches -> e.objects(condition.objects).any { state.obj(it)?.phasedOut == true }
        is arcanum.api.Condition.And -> condition.all.any { tracksPhasedOut(state, e, it) }
        is arcanum.api.Condition.Or -> condition.any.isNotEmpty() && condition.any.all { tracksPhasedOut(state, e, it) }
        is arcanum.api.Condition.Not -> tracksPhasedOut(state, e, condition.condition)
        else -> false
    }

    /** An effect on a spell and the permanent it becomes (CR 400.7d): its names mean whichever of the two exists now. */
    private fun followed(state: GameState, effect: EffectObject): arcanum.engine.state.Bindings {
        if (effect.names[arcanum.engine.resolution.Effects.FOLLOWS_SPELL] == null) return effect.names
        return arcanum.engine.state.Bindings(effect.names.values.mapValues { (_, v) ->
            if (v is arcanum.engine.state.NamedValue.Objects) v.copy(ids = v.ids.filter { state.obj(it) != null || it in state.stackItems })
            else v
        })
    }

    /** The intrinsic mana ability of a basic land type (CR 305.6): "{T}: Add [mana symbol]." */
    fun landAbility(landType: Subtype, color: Color): AbilityInstance = AbilityInstance(
        Ability.Activated(
            cost = Cost(listOf(CostPart.TapSelf)),
            instructions = Instructions(steps = listOf(Step.Do(Effect.AddMana(
                ManaProduction(ManaKind.Fixed(ManaCost(listOf(ManaSymbol.Colored(color))))), players = Players.You,
            )))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You),
        ),
        AbilityOrigin.LandType(landType),
    )

    /** blb gaps 2: the replacement effect finality counters create (CR 122.1h). */
    val FINALITY = Mechanic.Replacement(
        arcanum.api.EventPattern.ZoneChange(arcanum.api.ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
        modify = listOf(arcanum.api.Modification.ChangeDestination(arcanum.api.Destination(Zone.Exile))),
    )

    val ORDER: List<Layer> = listOf(
        Layer.Control, Layer.Text, Layer.Type, Layer.Color, Layer.Ability,
        Layer.PowerToughnessDefining, Layer.PowerToughnessSet, Layer.PowerToughnessModify, Layer.PowerToughnessSwitch,
    )
}

/** One object's characteristics part-way through the layers. */
internal data class Partial(
    val chars: Characteristics,
    val controller: PlayerId?,
    /** Keywords it can't have (CR 613.1f). */
    val cantHave: Set<KeywordKind> = emptySet(),
    /** vcube: [ObjectView.coloredWithAll]. */
    val coloredWithAll: ColoredWithAll? = null,
)

/** The board part-way through the layers: the evaluator reads characteristics as far as they are worked out. */
internal class WorkBoard(
    override val state: GameState, val work: MutableMap<ObjectId, Partial>, val reads: ViewReads = ViewReads(),
    /** isd: a token's creator from its copiable values (layer 1 done first, CR 613.2a, 201.5a). */
    private val creators: (ObjectId) -> ObjectId? = { null },
) : Board {
    override fun createdBy(id: ObjectId): ObjectId? = creators(id) ?: super.createdBy(id)

    // blb gaps: an object that has left its zone reads as it last existed (CR 608.2h), as in the finished view: "if you
    // cast an instant or sorcery spell this turn" tests the spell after it resolved
    override fun characteristics(id: ObjectId): Characteristics? = work[id]?.chars
        ?: if (state.obj(id) == null && id !in state.stackItems) {
            // frf chunk 02: a card exiled for delve is kept with the permanent it paid for: no log read
            (arcanum.engine.query.Lki.paidCard(state, id) ?: run { readingLog(); snapshot(id) })?.characteristics
        } else null

    override fun controller(id: ObjectId): PlayerId? {
        val o = state.obj(id) ?: return work[id]?.controller ?: state.stackItems[id]?.controller
        // CR 108.4a: off the battlefield and the Stack, the owner answers for a card
        return if (o.zone == Zone.Battlefield || o.zone == Zone.Stack) work[id]?.controller ?: o.controller ?: o.owner else o.owner
    }

    /** Set when the evaluator reads a power or toughness (the dependency check of [LayerRun], CR 613.8a). */
    var powerToughnessRead = false

    override fun readingPowerToughness() {
        powerToughnessRead = true
    }

    override fun readingEntered() {
        reads.entered = true
    }

    override fun readingLog() {
        reads.log = true
    }

    /** lci: each creature's base power, once layer 7b is done (CR 208.4b). */
    var basePowers: Map<ObjectId, Int> = emptyMap()

    // cr 61: of one that left its zone, as it last was there (CR 608.2h)
    override fun basePower(id: ObjectId): Int? = basePowers[id]
        ?: if (state.obj(id) == null && id !in work && id !in state.stackItems) { readingLog(); snapshot(id)?.basePower } else null

    /** thb fixes: the devotion-modifying abilities as layer 3 left them, once it is done (CR 700.5a). */
    var devotionAbilities: Map<ObjectId, List<AbilityInstance>>? = null

    override fun devotionAbilities(id: ObjectId): List<AbilityInstance>? = devotionAbilities?.let { it[id].orEmpty() }

    fun copy(): WorkBoard = WorkBoard(state, LinkedHashMap(work), reads, creators).also { it.basePowers = basePowers; it.devotionAbilities = devotionAbilities }
}

/** A continuous effect (CR 611) while the layers are worked out. */
internal class ContinuousEffect(
    val key: String,
    val timestamp: Long,
    /** From a characteristic-defining ability (CR 604.3). */
    val cda: Boolean,
    val mechanics: List<Mechanic>,
    val you: PlayerId,
    val self: ObjectId?,
    val names: Bindings,
    val affects: Affected?,
    /** Affected objects fixed when it was created (effect objects, CR 611.2c). */
    val locked: List<ObjectId>?,
    val condition: Condition?,
    /** For a static ability: the ability and where it is. */
    val holder: ObjectId?,
    val instance: AbilityInstance?,
    val effect: EffectId?,
    /** reaudit cr 10, CR 613.7a: among the abilities of one object with the same timestamp (it got a new one): its own before those granted to it,
     * these in the order they were granted (the grant's timestamp; -1: its own). */
    val granted: Long = -1,
    /** cr 19: the origin of the ability it gives, when it is a static ability's grant that goes on ([EffectObject.grantedAs]). */
    val keeps: AbilityOrigin? = null,
) {
    // cr 63
    /** The same effect with [player] as its "you". */
    fun under(player: PlayerId) = ContinuousEffect(key, timestamp, cda, mechanics, player, self, names, affects, locked, condition, holder, instance, effect, granted, keeps)

    fun mechanicsIn(layer: Layer) = mechanics.withIndex().filter { Layers.layerOf(it.value, cda) == layer }

    /** Everything it is made of, for [Layers.checkShortcuts]'s comparisons. */
    fun parts() = listOf(key, timestamp, cda, mechanics, you, self, names, affects, locked, condition, holder, instance, effect, granted, keeps)
}

/** What applying an effect would do in one layer: whether it exists, what it applies to, and to each what. */
private data class Resolved(val exists: Boolean, val affected: Set<ObjectId>, val ops: Map<ObjectId, List<Op>>)

/** One concrete change to a [Partial], with every value worked out. */
private sealed interface Op {
    data class Control(val player: PlayerId) : Op
    data class Types(
        val add: List<CardType>, val addSubtypes: List<Subtype>, val addSupertypes: List<Supertype>,
        val remove: List<CardType>, val replaceTypes: Boolean, val replaceSubtypes: Boolean,
        // mh2: "isn't legendary" (CR 205.4)
        val removeSupertypes: List<Supertype> = emptyList(),
        // afr: "it isn't an Equipment" (CR 205.1a)
        val removeSubtypes: List<Subtype> = emptyList(),
    ) : Op
    data object AllCreatureTypes : Op
    /** ecl: no creature types (layer 4). */
    data object LoseAllCreatureTypes : Op
    /** fin: no land types (layer 4). */
    data object LoseAllLandTypes : Op
    /** vcube: [withAll], the object whose effect colors every object of the game ([ColoredWithAll]). */
    data class Colors(val colors: List<Color>, val add: Boolean, val withAll: ObjectId? = null) : Op {
        fun on(before: List<Color>): List<Color> = Color.all.filter { it in colors || (add && it in before) }
    }
    data class Gain(val abilities: List<AbilityInstance>) : Op
    /** rix chunk 03: [exceptMana], all but the mana abilities (CR 605.1a, 605.1b). */
    /** m15 fixes: [quality], only those of [keyword] of this quality (CR 702.16g, h). */
    data class Lose(val keyword: KeywordKind?, val exceptMana: Boolean = false, val quality: arcanum.api.ObjectFilter? = null) : Op
    data class CantHave(val keyword: KeywordKind) : Op
    data class SetPT(val power: Int?, val toughness: Int?) : Op
    data class ModifyPT(val power: Int, val toughness: Int) : Op
    data object Switch : Op
    // dgm
    /** CR 612: a colour word or basic land type word in its rules text (and a land type in its type line) becomes another. */
    data class Text(val from: TextChange.Word, val to: TextChange.Word) : Op
    /** tla: a name set by an effect (CR 612.8). */
    data class Name(val name: String) : Op
}

private class Started(val effect: ContinuousEffect, val affected: Set<ObjectId>)

internal class LayerRun(
    private val state: GameState, private val traced: Set<ObjectId> = emptySet(),
    /** What this run read beyond objects and characteristics (kept with the view, [ViewCache]). */
    val reads: ViewReads = ViewReads(),
    /** cr 77: whether copy effects are taken as lasting, whatever their durations say ([controllers]). */
    copiesLast: Boolean = false,
) {
    /** For [Layers.explain]: each [traced] object's characteristics after layer 1, and each effect that changed them. */
    var base: Map<ObjectId, Characteristics> = emptyMap()
        private set
    val trace = HashMap<ObjectId, MutableList<ExplainedEffect>>()
    /** Every object's characteristics after layer 1 ([ObjectView.base]). */
    private var initial: Map<ObjectId, Characteristics> = emptyMap()
    private val copiable = Copiable(state, reads, copiesLast)

    /** For [Layers.explain]: the copy effects that apply to [id] (layer 1). */
    fun copies(id: ObjectId): List<AppliedCopy> = copiable.copiesOn(id)
    private val started = LinkedHashMap<String, Started>()
    private val withCounters: List<arcanum.engine.state.GameObject> by lazy { state.objects.values.filter { it.counters.isNotEmpty() } }
    /** The permanents, not phased out, with a mark that gives abilities ([arcanum.api.MarkRules]), in the battlefield's order. */
    private val markGiving: List<Pair<ObjectId, arcanum.api.MarkRule>> by lazy {
        state.battlefield.flatMap { id ->
            val o = state.obj(id)?.takeIf { !it.phasedOut } ?: return@flatMap emptyList()
            o.marks.map { arcanum.api.MarkRules.of(it) }.filter { it.abilities.isNotEmpty() }.map { id to it }
        }
    }

    // cr 77
    /** Who controls each permanent and spell once layer 2 is done (CR 613.1b), without the layers after it. */
    fun controllers(): Map<ObjectId, PlayerId> {
        val board = WorkBoard(state, initialWork(), reads) { copiable.values(it)?.createdBy }
        runLayer(board, Layer.Control)
        return board.work.entries.mapNotNull { (id, partial) -> partial.controller?.let { id to it } }.toMap()
    }

    fun run(): View {
        arcanum.engine.EngineProbes.layersWorkedOut?.invoke()
        val board = WorkBoard(state, initialWork(), reads) { copiable.values(it)?.createdBy }
        // reaudit cr 10: what an object's "as ~ enters" ability made it (CR 613.2a) is copiable, but shown as a change to what it is
        initial = board.work.mapValues { (id, partial) -> copiable.facesBeforeForm(id)?.let { faces -> state.obj(id)?.let { Copiable.initial(it, faces, it.timestamp) } } ?: partial.chars }
        if (traced.isNotEmpty()) {
            base = traced.mapNotNull { id -> initial[id]?.let { id to it } }.toMap()
            traced.forEach { id -> traceForm(id, initial[id] ?: return@forEach, board.work[id]?.chars ?: return@forEach) }
        }
        Layers.ORDER.forEach { layer ->
            runLayer(board, layer)
            // thb fixes: devotion sees the permanents as they are after layers 1–3 (CR 700.5a)
            if (layer == Layer.Text) board.devotionAbilities = board.work.mapNotNull { (id, p) ->
                p.chars.abilities.filter { inst -> (inst.ability as? arcanum.api.Ability.Static)?.mechanics?.any { it is Mechanic.DevotionIncrease } == true }
                    .takeIf { it.isNotEmpty() }?.let { id to it }
            }.toMap()
            if (layer == Layer.Type) afterTypes(board)
            // lci: base power is the power after layer 7b (CR 208.4b, 613.4b); effects in 7c and later read it from here
            if (layer == Layer.PowerToughnessSet) board.basePowers = board.work.mapNotNull { (id, p) ->
                p.chars.takeIf { CardType.Creature in it.types }?.let { id to (it.power ?: 0) } }.toMap()
        }
        finishPowerToughness(board)
        return collect(board)
    }

    // ---- Layer 1 and the starting values

    private fun initialWork(): MutableMap<ObjectId, Partial> {
        val work = LinkedHashMap<ObjectId, Partial>()
        state.objects.values.forEach { o ->
            val faces = copiable.faces(o.id) ?: return@forEach
            val controller = if (o.zone == Zone.Battlefield || o.zone == Zone.Stack) o.controller ?: o.owner else null
            work[o.id] = Partial(Copiable.initial(o, faces, o.timestamp), controller)
        }
        state.stackItems.values.filter { it.kind is StackItemKind.SpellCopy }.forEach { item ->
            val faces = copiable.faces(item.id) ?: return@forEach
            work[item.id] = Partial(Copiable.initial(null, faces, item.timestamp), item.controller)
        }
        // cr 54, CR 702.47c, 612.10: a spell (a copy of it too, CR 707.10) has the text of the cards spliced onto it, not a copiable value; the abilities
        // besides its instructions
        state.stackItems.values.forEach { item ->
            val spliced = (item.ability as? arcanum.api.Ability.Spell)?.instructions?.splicedAbilities.orEmpty().ifEmpty { return@forEach }
            val p = work[item.id] ?: return@forEach
            work[item.id] = p.copy(chars = p.chars.copy(abilities = p.chars.abilities +
                Copiable.expand(spliced.mapIndexed { i, a -> AbilityInstance(a, AbilityOrigin.Spliced(i), item.timestamp) })))
        }
        return work
    }

    // ---- Layers 2–7

    private fun runLayer(board: WorkBoard, layer: Layer) {
        val applied = mutableSetOf<String>()
        val resolved = Resolutions(board, layer)
        var gathered: List<ContinuousEffect>? = null
        var gatherReadsPowerToughness = false
        while (true) {
            val all = gathered?.also { kept -> if (Layers.checkShortcuts) checkGathered(kept, board, layer) } ?: run {
                board.powerToughnessRead = false
                gather(board, layer).also { gathered = it; gatherReadsPowerToughness = board.powerToughnessRead }
            }
            val candidates = all.filter { it.key !in applied }
            if (candidates.isEmpty()) return
            // CR 613.3, 613.4a: characteristic-defining abilities first
            val pool = candidates.filter { it.cda }.ifEmpty { candidates }
            val next = pickNext(board, layer, pool, resolved)
            val result = resolved[next]
            if (next.key !in started && result.exists) started[next.key] = Started(next, result.affected)
            val changed = changesBoard(board, result)
            val before = if (traced.isEmpty()) null else traced.mapNotNull { id -> board.work[id]?.let { id to it } }
            apply(board, result)
            before?.forEach { (id, partial) -> record(layer, next, id, partial, board.work.getValue(id)) }
            applied += next.key
            // What was worked out on the board before stays true unless it read what this effect changed
            if (changed) {
                val powerToughnessOnly = result.isPowerToughnessOnly()
                if (!powerToughnessOnly || gatherReadsPowerToughness) gathered = null
                resolved.changed(powerToughnessOnly)
            }
        }
    }

    /** For [Layers.explain]: what an "as ~ enters" ability of [id] changed from [before] to [after] ([Copiable.formsOn]), by kind of change. */
    private fun traceForm(id: ObjectId, before: Characteristics, after: Characteristics) {
        val form = copiable.formsOn(id).lastOrNull() ?: return
        if (before == after) return
        val types = before.copy(types = after.types, subtypes = after.subtypes, supertypes = after.supertypes, allCreatureTypes = after.allCreatureTypes)
        val abilities = types.copy(abilities = after.abilities)
        listOf(Triple(Layer.Type, before, types), Triple(Layer.Ability, types, abilities), Triple(Layer.PowerToughnessSet, abilities, after))
            .filter { (_, from, to) -> from != to }.forEach { (layer, from, to) ->
                trace.getOrPut(id) { mutableListOf() } += ExplainedEffect(layer, EffectSource.EffectObject(form.id), form.timestamp, from, to)
            }
    }

    private fun record(layer: Layer, e: ContinuousEffect, id: ObjectId, before: Partial, after: Partial) {
        if (before == after) return
        val instance = e.instance
        val source = when {
            e.effect != null -> EffectSource.EffectObject(e.effect)
            instance?.origin is AbilityOrigin.FromCounter -> {
                val kind = (instance.origin as AbilityOrigin.FromCounter).kind
                EffectSource.Counters(e.self!!, kind, state.obj(e.self)?.counters?.firstOrNull { it.kind == kind }?.count ?: 0)
            }
            e.holder != null && instance != null -> EffectSource.StaticAbility(e.holder, instance.origin, e.cda)
            else -> return
        }
        trace.getOrPut(id) { mutableListOf() } += ExplainedEffect(layer, source, e.timestamp, before.chars, after.chars,
            before.controller.takeIf { before.controller != after.controller },
            after.controller.takeIf { before.controller != after.controller })
    }

    /** What each effect does on the board as it is now ([resolve]), kept until the board changes in what it read. */
    private inner class Resolutions(private val board: WorkBoard, private val layer: Layer) {
        private val known = HashMap<String, Resolved>()
        private val readsPowerToughness = HashSet<String>()

        operator fun get(e: ContinuousEffect): Resolved = known[e.key]?.also { kept ->
            if (Layers.checkShortcuts) {
                val read = board.powerToughnessRead
                check(kept == resolve(board, e, layer)) { "A kept resolution of ${e.key} differs from the board's" }
                board.powerToughnessRead = read
            }
        } ?: run {
            board.powerToughnessRead = false
            resolve(board, e, layer).also {
                known[e.key] = it
                if (board.powerToughnessRead) readsPowerToughness += e.key
                board.powerToughnessRead = false
            }
        }

        fun readsPowerToughness(e: ContinuousEffect): Boolean = e.key in readsPowerToughness

        /** The board changed: only power and toughness, or more. */
        fun changed(powerToughnessOnly: Boolean) {
            if (powerToughnessOnly) known.keys.removeAll(readsPowerToughness) else known.clear()
            readsPowerToughness.retainAll(known.keys)
        }
    }

    /** CR 613.8: the next effect to apply: one that depends on no other effect still waiting (except through a
     * dependency loop, CR 613.8b), the earliest timestamp first (CR 613.7).
     *
     * Whether b depends on a is tried out: b resolved after a was applied, against b alone. A pair is tried only when
     * applying a changes the board, and not when a changes only power and toughness and b's existence, affected set
     * and values read none (most of layer 7). */
    private fun pickNext(board: WorkBoard, layer: Layer, pool: List<ContinuousEffect>, resolved: Resolutions): ContinuousEffect {
        val byTimestamp = pool.sortedWith(compareBy({ it.timestamp }, { it.granted }, { it.key }))
        if (pool.size == 1) return pool.single()
        val beyondPowerToughness = pool.filterNot { a -> resolved[a].isPowerToughnessOnly() }.filter { a -> changesBoard(board, resolved[a]) }
        val changes by lazy { pool.filter { a -> a in beyondPowerToughness || changesBoard(board, resolved[a]) } }
        val dependsOn = pool.associate { b ->
            val bAlone = resolved[b]
            b.key to (if (resolved.readsPowerToughness(b)) changes else beyondPowerToughness).filter { a ->
                a !== b && tried(board, resolved[a]) { resolve(board, b, layer) } != bAlone
            }.map { it.key }.toSet()
        }
        if (Layers.checkShortcuts) {
            val tried = pool.associate { b ->
                b.key to pool.filter { a ->
                    a !== b && run {
                        val after = board.copy()
                        apply(after, resolve(board, a, layer))
                        resolve(after, b, layer) != resolve(board, b, layer)
                    }
                }.map { it.key }.toSet()
            }
            check(tried == dependsOn) { "Dependencies without trying every pair $dependsOn differ from $tried" }
        }
        fun reaches(from: String, to: String): Boolean {
            val seen = mutableSetOf(from)
            val queue = ArrayDeque(listOf(from))
            while (queue.isNotEmpty()) {
                val k = queue.removeAt(0)
                if (k == to && k != from) return true
                dependsOn[k].orEmpty().forEach { if (it == to) return true; if (seen.add(it)) queue.add(it) }
            }
            return false
        }
        val ready = byTimestamp.filter { b -> dependsOn[b.key].orEmpty().all { a -> reaches(a, b.key) } }
        return ready.firstOrNull() ?: byTimestamp.first()
    }

    /**
     * [block] on [board] with [resolved] applied, as on a copy of it with it applied (the dependency check, CR 613.8a):
     * applied in place and taken back after, so nothing is copied; the board, and whether it read a power or toughness,
     * are as before afterwards.
     */
    private inline fun <T> tried(board: WorkBoard, resolved: Resolved, block: () -> T): T {
        val saved = resolved.ops.keys.mapNotNull { id -> board.work[id]?.let { id to it } }
        val read = board.powerToughnessRead
        board.powerToughnessRead = false
        try {
            apply(board, resolved)
            return block()
        } finally {
            for ((id, partial) in saved) board.work[id] = partial
            board.powerToughnessRead = read
        }
    }

    /** [Layers.checkShortcuts]: the effects gathered for [layer] earlier are those gathered now. */
    private fun checkGathered(kept: List<ContinuousEffect>, board: WorkBoard, layer: Layer) {
        val read = board.powerToughnessRead
        val now = gather(board, layer)
        board.powerToughnessRead = read
        check(kept.map { it.parts() }.toSet() == now.map { it.parts() }.toSet()) { "The effects kept for $layer differ from the board's" }
    }

    /** Whether applying [resolved] would change any object's characteristics or controller on [board]. */
    private fun changesBoard(board: WorkBoard, resolved: Resolved): Boolean = resolved.ops.any { (id, ops) ->
        val partial = board.work[id] ?: return@any false
        ops.isNotEmpty() && ops.fold(partial) { p, op -> applyOp(board, id, p, op) } != partial
    }

    private fun Resolved.isPowerToughnessOnly(): Boolean =
        ops.values.all { ops -> ops.all { it is Op.SetPT || it is Op.ModifyPT || it is Op.Switch } }

    /** Every continuous effect with a mechanic in [layer], as the board is now; effects that already started keep
     * applying (CR 613.6). */
    private fun gather(board: WorkBoard, layer: Layer): List<ContinuousEffect> {
        val found = LinkedHashMap<String, ContinuousEffect>()
        started.values.forEach { s -> if (s.effect.mechanicsIn(layer).isNotEmpty()) found[s.effect.key] = s.effect }
        staticEffects(board).forEach { e ->
            if (e.key !in found && e.mechanicsIn(layer).isNotEmpty() && conditionHolds(board, e)) found[e.key] = e
        }
        effectObjects(board).forEach { e -> if (e.key !in found && e.mechanicsIn(layer).isNotEmpty()) found[e.key] = e }
        counterEffects(board, layer).forEach { e -> if (e.key !in found) found[e.key] = e }
        markEffects(board, layer).forEach { e -> if (e.key !in found) found[e.key] = e }
        return found.values.toList()
    }

    /** [staticEffects] of each object, with the characteristics (by identity) they were found from in this run: an
     * object's effects change only with its own characteristics or controller, as its [Partial] does. */
    private val staticsOf = HashMap<ObjectId, Pair<Partial, List<ContinuousEffect>>>()

    /** Static abilities of objects where they function (CR 113.6), not phased out (CR 702.26b). */
    private fun staticEffects(board: WorkBoard): List<ContinuousEffect> = board.work.flatMap { (id, partial) ->
        // Most objects have no static ability: nothing to look up for them
        if (partial.chars.abilities.none { it.ability is Ability.Static }) return@flatMap emptyList()
        staticsOf[id]?.let { (from, effects) ->
            if (from === partial) {
                if (Layers.checkShortcuts) check(effects.map { it.parts() } == staticEffects(board, id, partial).map { it.parts() }) {
                    "The static effects kept for $id differ from the board's"
                }
                return@flatMap effects
            }
        }
        staticEffects(board, id, partial).also { staticsOf[id] = partial to it }
    }

    private fun staticEffects(board: WorkBoard, id: ObjectId, partial: Partial): List<ContinuousEffect> {
        val o = state.obj(id)
        // cr 69, CR 707.10, 702.61a: a copy of a spell, no card but a spell on the Stack, has the abilities that function there too
        val copy = if (o == null) state.stackItems[id]?.takeIf { it.kind is StackItemKind.SpellCopy } ?: return emptyList() else null
        if (o?.phasedOut == true) return emptyList()
        val zone = o?.zone ?: Zone.Stack
        val stamp = o?.timestamp ?: copy!!.timestamp
        val you = board.controller(id) ?: o?.owner ?: copy!!.controller
        return partial.chars.abilities.mapNotNull { instance ->
            val ability = instance.ability as? Ability.Static ?: return@mapNotNull null
            // blb gaps 2: emblems' abilities work in the command zone (CR 114.4), static ones too
            if (zone != Zone.Command && zone !in Functioning.zones(ability, partial.chars.isInstantOrSorcery())) return@mapNotNull null
            ContinuousEffect(
                key = "s:$id:${instance.origin.key}",
                // CR 613.7a: the object's timestamp, or the grant's if later
                timestamp = maxOf(stamp, instance.timestamp ?: 0),
                // afr chunk 09: an ability another effect or object grants (or an object grants itself) defines nothing: it applies in its
                // ordinary layer by timestamp (CR 604.3a(2), (4))
                cda = ability.characteristicDefining && instance.origin !is AbilityOrigin.FromEffect && instance.origin !is AbilityOrigin.FromAbility,
                // m21 fixes: a granted ability reads its granter's choices (CR 607.1a, 607.2d)
                mechanics = ability.mechanics, you = you, self = id, names = arcanum.engine.query.GrantedMemory.names(state, id, instance.origin),
                affects = ability.affects, locked = null, condition = ability.condition,
                holder = id, instance = instance, effect = null,
                granted = if (instance.origin.isOwn()) -1 else instance.timestamp ?: 0,
            )
        }
    }

    private fun effectObjects(board: WorkBoard): List<ContinuousEffect> = state.effects.values
        .filter { Layers.active(state, board, it) }
        .map { e ->
            ContinuousEffect(
                key = "e:${e.id.value}", timestamp = e.timestamp, cda = false, mechanics = e.mechanics, you = e.controller,
                self = e.source, names = e.names, affects = e.affects, locked = e.locked, condition = null,
                holder = null, instance = null, effect = e.id, keeps = e.grantedAs,
            )
        }

    /** CR 613.4c, 613.1f, 613.7c: P/T counters in 7c and keyword counters in layer 6, at the counters' timestamps. */
    /** The abilities a mark gives ([arcanum.api.MarkRule.abilities]: a suspected permanent's menace and "can't block", CR 701.60c), at the
     * object's timestamp: not from an ability of it, so "loses all abilities" before it doesn't remove them and one after it does. */
    private fun markEffects(board: WorkBoard, layer: Layer): List<ContinuousEffect> = if (layer != Layer.Ability) emptyList() else
        markGiving.filter { (id, _) -> id in board.work }.map { (id, rule) ->
            val o = state.obj(id)!!
            ContinuousEffect(
                key = "${rule.name}:$id", timestamp = o.timestamp, cda = false, mechanics = listOf(Mechanic.GainAbilities(rule.abilities)),
                you = board.controller(id) ?: o.owner, self = id, names = Bindings.EMPTY, affects = Affected.Objects(Objects.Self), locked = null,
                condition = null, holder = null, instance = AbilityInstance(arcanum.api.Ability.Unparsed(rule.name), AbilityOrigin.Rule(rule.name)), effect = null,
            )
        }

    // The objects with counters, in the board's order (the work's keys are the state's objects in order, then the copies
    // of spells on the Stack, which have no counters); only they are looked at
    private fun counterEffects(board: WorkBoard, layer: Layer): List<ContinuousEffect> = withCounters.flatMap { o ->
        val id = o.id
        if (id !in board.work || o.phasedOut) return@flatMap emptyList()
        o.counters.mapNotNull { entry ->
            val mechanic = when (val kind = entry.kind) {
                is CounterKind.PowerToughness -> if (layer == Layer.PowerToughnessModify && o.zone == Zone.Battlefield) {
                    Mechanic.ModifyPowerToughness(arcanum.api.Value.Fixed(kind.power.timesSaturated(entry.count)), arcanum.api.Value.Fixed(kind.toughness.timesSaturated(entry.count)))
                } else null
                is CounterKind.Keyword -> if (layer == Layer.Ability) {
                    (kind.keyword as? Keyword)?.let { Mechanic.GainAbilities(listOf(it)) }
                } else null
                // hob: CR 122.1j: a hone counter on an Equipment gives +1/+0 to the creature it's attached to
                CounterKind.Hone -> if (layer == Layer.PowerToughnessModify && o.zone == Zone.Battlefield && o.attachedTo != null) {
                    Mechanic.ModifyPowerToughness(arcanum.api.Value.Fixed(entry.count), arcanum.api.Value.Fixed(0))
                } else null
                else -> null
            } ?: return@mapNotNull null
            ContinuousEffect(
                key = "c:$id:${entry.kind}", timestamp = entry.timestamp, cda = false, mechanics = listOf(mechanic),
                you = board.controller(id) ?: o.owner, self = id, names = Bindings.EMPTY,
                affects = Affected.Objects(if (entry.kind == CounterKind.Hone) Objects.AttachedTo(Objects.Self) else Objects.Self), locked = null, condition = null, holder = null,
                instance = AbilityInstance(arcanum.api.Ability.Unparsed("counter"), AbilityOrigin.FromCounter(entry.kind)), effect = null,
            )
        }
    }

    private fun evaluator(board: Board, e: ContinuousEffect, affected: ObjectId? = null) =
        Evaluator(board, Context(you = e.you, self = e.self, names = e.names, affected = affected, origin = e.instance?.origin))

    private fun conditionHolds(board: WorkBoard, e: ContinuousEffect): Boolean =
        e.condition?.let { evaluator(board, e).holds(it) } ?: true

    /** Whether a static ability's effect still exists on this board: its object still has the ability where it
     * functions and its condition holds. */
    private fun exists(board: WorkBoard, e: ContinuousEffect): Boolean {
        if (e.key in started) return true
        val holder = e.holder ?: return true
        val partial = board.work[holder] ?: return false
        val instance = e.instance ?: return true
        if (partial.chars.abilities.none { it.origin == instance.origin && it.ability == instance.ability }) return false
        // cr 69: a copy of a spell on the Stack too
        val zone = state.obj(holder)?.zone ?: Zone.Stack.takeIf { state.stackItems[holder]?.kind is StackItemKind.SpellCopy } ?: return false
        // blb gaps 2: emblems' abilities work in the command zone (CR 114.4)
        if (zone != Zone.Command && zone !in Functioning.zones(instance.ability, partial.chars.isInstantOrSorcery())) return false
        return conditionHolds(board, e)
    }

    private fun affected(board: WorkBoard, e: ContinuousEffect): Set<ObjectId> {
        started[e.key]?.let { return it.affected }
        // cr 19, CR 400.7b: a grant goes on only on the spell and the permanent it becomes, not on its card anywhere else
        val ids = (if (e.keeps == null) e.locked else e.locked?.filter { id -> state.obj(id)?.zone.let { it == null || it == Zone.Battlefield || it == Zone.Stack } }) ?: when (val a = e.affects) {
            // spm: a keyword with an alternative cost given to spells is on the cards as the spells they would be (CR 601.2a, b)
            is Affected.Objects -> if (e.mechanics.isNotEmpty() && e.mechanics.all { grantsAlternativeCost(it) })
                // cr 73: a card not on the Stack as its owner would cast it ("spells you cast" are no other player's), [arcanum.engine.casting.Legality.alternativeCosts] asks
                // for any other caster
                evaluator(board, e).let { ev -> state.players.flatMap { p -> ev.with(ev.ctx.copy(prospectiveCast = true, caster = p.id)).objects(a.objects)
                    .filter { id -> state.obj(id).let { it?.zone != Zone.Battlefield && (it == null || it.zone == Zone.Stack || it.owner == p.id) } } } }.distinct()
                else permanentsOnly(a.objects, evaluator(board, e).objects(a.objects))
            else -> emptyList()
        }
        // reaudit cr 13: a followed spell's card applies only as the permanent it became
        return ids.filter { it in board.work && state.obj(it)?.phasedOut != true && !arcanum.engine.resolution.Effects.followedElsewhere(state, e.locked, it) }
            .toSet()
    }

    /** cr 63: [e] with its "you" as it is on [board]: a static ability's is its object's controller, whom an effect of layer 2 applied since it was
     * gathered may have changed (CR 109.5, 613.8a: "You control enchanted creature" depends on what gives another player control of the Aura). */
    private fun current(board: WorkBoard, e: ContinuousEffect): ContinuousEffect {
        val you = e.holder?.let { board.controller(it) } ?: return e
        return if (you == e.you) e else e.under(you)
    }

    private fun resolve(board: WorkBoard, asGathered: ContinuousEffect, layer: Layer): Resolved {
        val e = current(board, asGathered)
        if (!exists(board, e)) return Resolved(false, emptySet(), emptyMap())
        val affected = affected(board, e)
        val mechanics = e.mechanicsIn(layer)
        val ops = affected.associateWith { id -> mechanics.mapNotNull { (index, m) -> op(board, e, index, m, id) } }
        return Resolved(true, affected, ops)
    }

    private fun op(board: WorkBoard, e: ContinuousEffect, index: Int, mechanic: Mechanic, id: ObjectId): Op? {
        val ev = evaluator(board, e, affected = id)
        return when (mechanic) {
            // reaudit cr 16, CR 800.4a, b: nothing gives control to a player who has left the game
            is Mechanic.ControlledBy -> ev.players(mechanic.players).firstOrNull()?.takeUnless { state.hasLeft(it) }?.let { Op.Control(it) }
            is Mechanic.SetTypes -> Op.Types(
                mechanic.add, mechanic.addSubtypes.flatMap { ev.subtypes(it) }, mechanic.addSupertypes, mechanic.remove,
                mechanic.replaceTypes, mechanic.replaceSubtypes, mechanic.removeSupertypes, mechanic.removeSubtypes.flatMap { ev.subtypes(it) },
            )
            Mechanic.AllCreatureTypes -> Op.AllCreatureTypes
            Mechanic.LoseAllCreatureTypes -> Op.LoseAllCreatureTypes
            Mechanic.LoseAllLandTypes -> Op.LoseAllLandTypes
            is Mechanic.SetColors -> Op.Colors(mechanic.colors.flatMap { ev.colors(it) }.distinct(), mechanic.add,
                withAll = e.self.takeIf { mechanic.add && (e.affects as? Affected.Objects)?.objects == arcanum.api.EveryObject.objects })
            is Mechanic.GainAbilities -> Op.Gain(Copiable.expand(mechanic.abilities.mapIndexed { i, ability ->
                AbilityInstance(ability, grantOrigin(e, index, i), e.timestamp)
            }).withoutNotGained(e, id))
            is Mechanic.GainAbilitiesOf -> Op.Gain(ev.objects(mechanic.objects).flatMap { from ->
                // frf chunk 02: a card exiled to pay for the spell this was, as it last existed (CR 607.2q)
                lentAbilities(mechanic, ev, from, (board.work[from]?.chars ?: arcanum.engine.query.Lki.paidCard(state, from)?.characteristics)?.abilities.orEmpty()) {
                    board.controller(from) ?: state.obj(from)?.owner
                }.map { AbilityInstance(it.ability, AbilityOrigin.Borrowed(from, it.origin), e.timestamp) }
                // frf chunk 02: a keyword gained this way does all it means, as one of GainAbilities (haste attacks at once, CR 702.10b; flying evades, 702.9b)
            }.let { if (mechanic.onlyKeywords == null) it else Copiable.expand(it) }.withoutNotGained(e, id))
            is Mechanic.LoseAbilities -> Op.Lose(mechanic.keyword, mechanic.exceptMana, mechanic.quality?.let { arcanum.engine.query.KeywordQualities.read(ev, it) })
            is Mechanic.CantHaveAbility -> Op.CantHave(mechanic.keyword)
            is Mechanic.SetPowerToughness -> Op.SetPT(mechanic.power?.let { ev.value(it) }, mechanic.toughness?.let { ev.value(it) })
            is Mechanic.ModifyPowerToughness -> Op.ModifyPT(ev.modifier(mechanic.power, mechanic.multiplied), ev.modifier(mechanic.toughness, mechanic.multiplied))
            Mechanic.SwitchPowerToughness -> Op.Switch
            // tla: layer 3, a name set by an effect (CR 612.8)
            is Mechanic.SetName -> Op.Name(mechanic.name)
            // dgm: layer 3, text-changing effects (CR 612)
            is Mechanic.ChangeText -> {
                fun word(w: arcanum.api.TextWord): TextChange.Word? = when (w) {
                    is arcanum.api.TextWord.ColorWord -> ev.colors(w.color).firstOrNull()?.let { TextChange.Word.ColorWord(it) }
                    is arcanum.api.TextWord.LandType -> ev.subtypes(w.subtype).firstOrNull()?.let { TextChange.Word.LandType(it) }
                }
                val from = word(mechanic.from)
                val to = word(mechanic.to)
                if (from == null || to == null || from == to) null else Op.Text(from, to)
            }
            // Layer 1 (copy) is worked out by Copiable.
            else -> null
        }
    }

    private fun grantOrigin(e: ContinuousEffect, mechanic: Int, index: Int): AbilityOrigin = when {
        e.keeps != null -> e.keeps
        e.effect != null -> AbilityOrigin.FromEffect(e.effect, mechanic, index)
        e.instance?.origin is AbilityOrigin.FromCounter -> e.instance.origin
        e.holder != null && e.instance != null -> AbilityOrigin.FromAbility(e.holder, e.instance.origin, mechanic, index)
        // What a mark gives: the rules give it to the object itself
        e.instance?.origin is AbilityOrigin.Rule && e.self != null -> AbilityOrigin.FromAbility(e.self, e.instance.origin, mechanic, index)
        else -> AbilityOrigin.FromEffect(EffectId(e.key), mechanic, index)
    }

    /** cr 19: whether an effect object goes on giving what a static ability gave ([EffectObject.grantedAs]). */
    private val keepsGrants: Boolean = state.effects.values.any { it.grantedAs != null }

    private fun apply(board: WorkBoard, resolved: Resolved) {
        resolved.ops.forEach { (id, ops) ->
            val partial = board.work[id] ?: return@forEach
            board.work[id] = ops.fold(partial) { p, op -> applyOp(board, id, p, op) }
        }
    }

    private fun applyOp(board: WorkBoard, id: ObjectId, p: Partial, op: Op): Partial {
        val c = p.chars
        return when (op) {
            is Op.Control -> p.copy(controller = op.player)
            is Op.Types -> {
                val types = TypeChanges.types(c.types, op.add, op.replaceTypes, op.remove)
                val subtypes = TypeChanges.subtypes(c.types, types, c.subtypes, op.addSubtypes, op.replaceSubtypes, op.removeSubtypes)
                val noCreatureTypes = (c.types - types.toSet()).isNotEmpty() && SubtypeKind.Creature.types.none { it in types }
                val replacesCreatureTypes = op.replaceSubtypes && op.addSubtypes.any { Subtypes.kindOf(it) == SubtypeKind.Creature }
                // CR 305.7: a land whose subtype is set to basic land types loses the abilities from its rules text and
                // old land types (it gets the new types' mana abilities after layer 4)
                val setsBasicLandType = op.replaceSubtypes && op.addSubtypes.any { it in Subtypes.basicLandTypes }
                val abilities = if (setsBasicLandType && CardType.Land in types) c.abilities.filterNot { it.origin.isOwn() } else c.abilities
                p.copy(chars = c.copy(
                    types = types, subtypes = subtypes, supertypes = (c.supertypes + op.addSupertypes).distinct() - op.removeSupertypes.toSet(),
                    allCreatureTypes = c.allCreatureTypes && !replacesCreatureTypes && !noCreatureTypes, abilities = abilities,
                ))
            }
            Op.AllCreatureTypes -> p.copy(chars = c.copy(allCreatureTypes = true))
            // ecl: its creature types (also every creature type from changeling) are gone; other subtypes stay
            Op.LoseAllCreatureTypes -> p.copy(chars = c.copy(allCreatureTypes = false, subtypes = c.subtypes.filterNot { Subtypes.kindOf(it) == SubtypeKind.Creature }))
            Op.LoseAllLandTypes -> p.copy(chars = c.copy(subtypes = c.subtypes.filterNot { Subtypes.kindOf(it) == SubtypeKind.Land }))
            is Op.Colors -> p.copy(chars = c.copy(colors = op.on(c.colors)), coloredWithAll = when {
                // No color chosen (CR 607.2d): nothing is added
                op.withAll != null && op.colors.isEmpty() -> p.coloredWithAll
                op.withAll != null -> ColoredWithAll(p.coloredWithAll?.otherwise ?: c.colors, p.coloredWithAll?.by.orEmpty() + op.withAll)
                else -> p.coloredWithAll?.let { it.copy(otherwise = op.on(it.otherwise)) }
            })
            // bng chunk 05a, CR 113.11: a keyword it can't have isn't gained, nor are the abilities the keyword stands for
            // cr 19, CR 400.7b: a grant that goes on applying and the static ability it came from give the same ability once
            is Op.Gain -> p.copy(chars = c.copy(abilities = c.abilities + p.cantHave.fold(op.abilities) { given, kind -> given.without(kind) }
                .filterNot { keepsGrants && c.abilities.any { had -> had.origin == it.origin } }))
            is Op.Lose -> p.copy(chars = c.copy(abilities = when {
                op.keyword != null && op.quality != null -> (p.controller ?: state.objOrThrow(id).owner).let { controller -> c.abilities.withoutThose { inst ->
                    arcanum.engine.query.KeywordQualities.isOf(board, state, id, controller, inst, op.keyword, op.quality) } }
                op.keyword != null -> c.abilities.without(op.keyword)
                op.exceptMana -> c.abilities.filter { it.ability.isManaAbility() }
                else -> emptyList()
            }))
            is Op.CantHave -> p.copy(chars = c.copy(abilities = c.abilities.without(op.keyword)), cantHave = p.cantHave + op.keyword)
            is Op.SetPT -> p.copy(chars = c.copy(power = op.power ?: c.power, toughness = op.toughness ?: c.toughness))
            is Op.ModifyPT -> p.copy(chars = c.copy(power = (c.power ?: 0).plusSaturated(op.power), toughness = (c.toughness ?: 0).plusSaturated(op.toughness)))
            Op.Switch -> p.copy(chars = c.copy(power = c.toughness, toughness = c.power))
            is Op.Name -> p.copy(chars = c.copy(name = op.name))
            is Op.Text -> {
                // dgm: CR 612.2: a basic land type word in the type line too
                val subtypes = if (op.from is TextChange.Word.LandType && op.to is TextChange.Word.LandType)
                    c.subtypes.map { if (it == op.from.subtype) op.to.subtype else it }.distinct() else c.subtypes
                p.copy(chars = c.copy(subtypes = subtypes, abilities = c.abilities.map { it.copy(ability = TextChange.ability(it.ability, op.from, op.to)) }))
            }
        }
    }

    /** CR 205.3d: drop subtypes that no longer correspond to a type; CR 305.6: lands have the mana ability of each
     * basic land type they have. */
    private fun afterTypes(board: WorkBoard) {
        board.work.replaceEach { _, p ->
            val c = p.chars
            val subtypes = c.subtypes.filter { s -> Subtypes.kindOf(s).types.any { it in c.types } }
            val allCreatureTypes = c.allCreatureTypes && SubtypeKind.Creature.types.any { it in c.types }
            val landAbilities = if (CardType.Land in c.types) {
                subtypes.mapNotNull { s -> Subtypes.basicLandTypes[s]?.let { Layers.landAbility(s, it) } }
            } else emptyList()
            // CR 310.12b: a Siege has the intrinsic trigger of its last defense counter
            val siege = listOfNotNull(arcanum.engine.combat.Battles.siegeAbility.takeIf {
                CardType.Battle in c.types && arcanum.engine.combat.Battles.SIEGE in subtypes })
            val kept = c.abilities.filterNot { it.origin is AbilityOrigin.LandType || it.origin == arcanum.engine.combat.Battles.SIEGE_RULE }
            // Every object passes here in each view (a library's cards too): one this changes nothing on is kept as it is
            if (subtypes.size == c.subtypes.size && allCreatureTypes == c.allCreatureTypes && kept.size == c.abilities.size &&
                landAbilities.isEmpty() && siege.isEmpty()) p
            else p.copy(chars = c.copy(
                subtypes = subtypes, allCreatureTypes = allCreatureTypes,
                abilities = kept + landAbilities + siege,
            ))
        }
    }

    /** CR 208.3: a noncreature permanent has no power or toughness; a creature without them has 0. */
    private fun finishPowerToughness(board: WorkBoard) {
        board.work.replaceEach { id, p ->
            val c = p.chars
            val onBattlefield = state.obj(id)?.zone == Zone.Battlefield
            when {
                CardType.Creature in c.types -> p.copy(chars = c.copy(power = c.power ?: 0, toughness = c.toughness ?: 0))
                onBattlefield -> p.copy(chars = c.copy(power = null, toughness = null))
                else -> p
            }
        }
    }

    // ---- Rules that are not characteristics (D24, CR 613.10, 613.11)

    /** fin: abilities players gain ("you have protection from …"): players have no layers, the keywords apply to them as rules. */
    private fun forPlayers(e: ContinuousEffect, mechanic: Mechanic): Boolean = e.affects is Affected.Players && mechanic is Mechanic.GainAbilities

    /** dmu: activated abilities that cost more to activate in addition to their other costs (CR 602.2b, 601.2f): the parts join each such
     * ability's cost, so every way of activating it, mana payment included, pays them. */
    private fun withAdditionalCosts(chars: Characteristics, mechanics: List<AppliedMechanic>?): Characteristics {
        val adds = mechanics.orEmpty().mapNotNull { it.mechanic as? Mechanic.AdditionalActivationCost }
        if (adds.isEmpty()) return chars
        return chars.copy(abilities = chars.abilities.map { inst ->
            val a = inst.ability as? Ability.Activated ?: return@map inst
            val parts = adds.filter { !it.manaAbilitiesOnly || a.isManaAbility() }.flatMap { it.cost.parts }
            if (parts.isEmpty()) inst else inst.copy(ability = a.copy(cost = a.cost.copy(parts = a.cost.parts + parts)))
        })
    }

    private fun collect(board: WorkBoard): View {
        val objectMechanics = LinkedHashMap<ObjectId, MutableList<AppliedMechanic>>()
        val playerMechanics = LinkedHashMap<PlayerId, MutableList<AppliedMechanic>>()
        // cr 22: and on abilities on the Stack, which aren't among the board's objects
        val abilityMechanics = LinkedHashMap<ObjectId, MutableList<AppliedMechanic>>()
        val rules = mutableListOf<AppliedMechanic>()

        fun place(e: ContinuousEffect, mechanic: Mechanic, lockedPlayers: List<PlayerId>?) {
            val applied = AppliedMechanic(mechanic, e.you, e.timestamp, source = e.self, origin = e.instance?.origin,
                effect = e.effect, names = e.names)
            val affects = e.affects
            when {
                // fra: an effect on a spell and the permanent it becomes ("the next spell you cast this turn can't be countered",
                // CR 400.7d) applies to the objects it locked
                !Layers.isRule(mechanic) && affects == null && e.locked != null -> e.locked!!
                    .filter { it in board.work && !arcanum.engine.resolution.Effects.followedElsewhere(state, e.locked, it) }
                    .forEach { objectMechanics.getOrPut(it) { mutableListOf() } += applied }
                Layers.isRule(mechanic) || affects == null || affects is Affected.NextSpells -> rules += applied
                affects is Affected.Players -> (lockedPlayers ?: evaluator(board, e).players(affects.players)).forEach { p ->
                    val list = playerMechanics.getOrPut(p) { mutableListOf() }
                    // fin: "You have protection from …": the player has the keyword's protection (CR 702.16b, e)
                    if (mechanic is Mechanic.GainAbilities) mechanic.abilities.filterIsInstance<arcanum.api.Keyword.Protection>()
                        .forEach { k -> list += applied.copy(mechanic = Mechanic.Protection(k.from, k.sparing)) }
                    else list += applied
                }
                affects is Affected.Objects -> placedOn(board, e, mechanic, affects.objects)
                    .forEach { id ->
                        if (id in board.work) { if (state.obj(id)?.phasedOut != true) objectMechanics.getOrPut(id) { mutableListOf() } += applied }
                        else if (id in state.stackItems) abilityMechanics.getOrPut(id) { mutableListOf() } += applied
                    }
            }
        }

        staticEffects(board).forEach { e ->
            val mechanics = e.mechanics.filter { Layers.layerOf(it, e.cda) == null || forPlayers(e, it) }
            if (mechanics.isEmpty()) return@forEach
            val affects = e.affects
            if (affects is Affected.Players && e.condition != null) {
                // A condition about the affected player ("each player who has cast a nonartifact spell this turn can't
                // cast …"): checked for each player it would apply to
                val players = evaluator(board, e).players(affects.players).filter { p ->
                    Evaluator(board, Context(you = e.you, self = e.self, names = e.names, affectedPlayer = p)).holds(e.condition)
                }
                mechanics.forEach { place(e, it, players) }
            } else if (conditionHolds(board, e)) mechanics.forEach { place(e, it, null) }
        }
        effectObjects(board).forEach { e ->
            val effect = state.effects.getValue(e.effect!!)
            effect.mechanics.filter { it.layer == null || forPlayers(e, it) }.forEach { place(e, it, effect.lockedPlayers) }
        }
        // blb gaps 2: one or more finality counters on a permanent create one replacement effect, "If this permanent would
        // be put into a graveyard from the battlefield, exile it instead" (CR 122.1h); it doesn't come from an ability, so
        // losing all abilities doesn't stop it
        state.battlefield.forEach { id ->
            val o = state.obj(id) ?: return@forEach
            if (o.phasedOut || o.counters(CounterKind.Finality) == 0) return@forEach
            rules += AppliedMechanic(Layers.FINALITY, board.work[id]?.controller ?: o.controller ?: o.owner, o.timestamp, source = id)
        }
        // What marks let be cast from exile (CR 702.143a, 702.170d, 723.3c)
        arcanum.engine.foretell.MarkCasts.permissions(state, { board.work[it]?.controller },
            { id -> board.work[id]?.chars?.abilities.orEmpty().map { it.ability } }).forEach { (id, applied) ->
            if (id in board.work) objectMechanics.getOrPut(id) { mutableListOf() } += applied
        }

        val evaluator = Evaluator(board, Context(you = state.turn.active))
        val objects = LinkedHashMap<ObjectId, ObjectView>()
        val links = ObjectLinks.of(state)
        state.objects.values.forEach { o ->
            val controller = board.work[o.id]?.controller
            objects[o.id] = ObjectView(
                id = o.id, owner = o.owner, controller = controller, zone = o.zone,
                characteristics = board.work[o.id]?.chars?.let { withAdditionalCosts(it, objectMechanics[o.id]) }, mechanics = objectMechanics[o.id].orEmpty(),
                summoningSick = evaluator.summoningSick(o, controller), obj = o, base = initial[o.id], copiable = copiable.values(o.id),
                basePower = board.basePowers[o.id], statuses = viewStatuses(o, board.work[o.id]?.chars, evaluator), links = links[o.id].orEmpty(),
                coloredWithAll = board.work[o.id]?.coloredWithAll, cantHave = board.work[o.id]?.cantHave.orEmpty(),
            )
        }
        state.stackItems.values.filter { it.kind is StackItemKind.SpellCopy }.forEach { item ->
            objects[item.id] = ObjectView(
                id = item.id, owner = item.controller, controller = board.work[item.id]?.controller ?: item.controller,
                zone = Zone.Stack, characteristics = board.work[item.id]?.chars, mechanics = objectMechanics[item.id].orEmpty(),
                summoningSick = false, obj = null, base = initial[item.id], copiable = copiable.values(item.id),
                coloredWithAll = board.work[item.id]?.coloredWithAll,
            )
        }
        val players = state.players.associate { it.id to PlayerView(it.id, it.life, playerMechanics[it.id].orEmpty(), it.statuses) }
        return playable(View(objects, players, GameView(state.statuses, rules), board.devotionAbilities.orEmpty(), abilityMechanics))
    }

    /**
     * [view] with [arcanum.engine.state.ObjectStatus.Playable] on each card outside a hand, the Stack and the battlefield that a
     * player may use from where it is: a permission in it lets them cast or play it from there
     * ([arcanum.engine.casting.Legality.permissions], what its cast and land play check, only for cards with a
     * [arcanum.api.Mechanic.MayPlay]), or they may use one of its activated abilities or special actions there
     * ([arcanum.engine.casting.Legality.cantUse] on [arcanum.engine.casting.Legality.activatable], what its activation checks
     * first, of the objects [arcanum.engine.Engine.options] tries, [arcanum.engine.casting.Legality.abilitySources]). Read from
     * [view] itself (no layers worked out again). A permission's or an ability's condition may read the tagged events: the
     * view is then kept as one that read them ([ViewCache]).
     */
    private fun playable(view: View): View {
        fun offZone(o: ObjectView?) = o != null && o.obj != null && o.zone != Zone.Hand && o.zone != Zone.Stack && o.zone != Zone.Battlefield
        val held = view.objects.values.filter { o -> offZone(o) && o.mechanics.any { it.mechanic is arcanum.api.Mechanic.MayPlay } }
        val players = state.players.filter { !it.lost }.map { it.id }
        // CR 113.6, 602.2: cards outside the hand, the Stack and the battlefield with abilities or special actions to use there
        val sources = players.associateWith { player ->
            // otj: a library's top card only when one of its keywords works there (CR 702.170f)
            arcanum.engine.casting.Legality.abilitySources(state, player).filter { id ->
                val o = view.objects[id]
                offZone(o) && (o!!.zone != Zone.Library || o.mechanics.any { it.mechanic is arcanum.api.Mechanic.KeywordFunctionsIn })
            }
        }
        if (held.isEmpty() && sources.values.all { it.isEmpty() }) return view
        if (held.any { o -> o.mechanics.any { (it.mechanic as? arcanum.api.Mechanic.MayPlay)?.condition != null } }) reads.all()
        val snap = arcanum.engine.casting.Snapshot(state) { view }
        val uses = HashMap<ObjectId, MutableMap<arcanum.engine.state.PlayerId, List<AbilityOrigin>>>()
        for ((player, ids) in sources) for (id in ids) {
            val usable = arcanum.engine.casting.Legality.activatable(snap, id).filter { instance ->
                val ability = instance.ability
                if ((ability as? arcanum.api.Ability.Activated)?.rules?.condition != null || (ability as? arcanum.api.Ability.SpecialAction)?.condition != null) reads.all()
                arcanum.engine.casting.Legality.cantUse(snap, player, id, instance) == null
            }
            if (usable.isNotEmpty()) uses.getOrPut(id) { HashMap() }[player] = usable.map { it.origin }
        }
        val permitted = held.associate { o ->
            val playedAsLand = arcanum.engine.casting.Legality.landFaces(snap, o.id).isNotEmpty()
            o.id to players.associateWith { player ->
                // reaudit fixes 22: a permission for some spells only names a card one of whose ways of casting may make such a spell (CR
                // 601.3e); cr 43: one to play it as a land names it when it can be (CR 305.1, 712.9), whatever spells it is for, and one to cast
                // it when it can be cast some way: a land with an Adventure or disguise too (CR 716.3a, 702.168b), no other land (CR 305.9)
                val kinds = arcanum.engine.casting.Legality.permissions(snap, player, o.id, arcanum.api.PlayKind.Cast)
                    .filter { (_, applied) -> arcanum.engine.casting.Legality.permitsSomeSpell(snap, player, o.id, applied) }
                    .map { (it.second.mechanic as arcanum.api.Mechanic.MayPlay).how }
                when {
                    playedAsLand && arcanum.engine.casting.Legality.permissions(snap, player, o.id, arcanum.api.PlayKind.Land).isNotEmpty() -> arcanum.api.PlayKind.Play
                    arcanum.api.PlayKind.Play in kinds -> arcanum.api.PlayKind.Play
                    kinds.isNotEmpty() -> arcanum.api.PlayKind.Cast
                    else -> null
                }
            }
        }
        val objects = LinkedHashMap(view.objects)
        for (id in permitted.keys + uses.keys) {
            val by = players.mapNotNull { player ->
                val how = permitted[id]?.get(player)
                val abilities = uses[id]?.get(player).orEmpty()
                if (how == null && abilities.isEmpty()) null else arcanum.engine.state.PlayableBy(player, how, abilities)
            }
            val o = objects.getValue(id)
            if (by.isNotEmpty()) objects[id] = o.copy(statuses = (o.statuses + arcanum.engine.state.ObjectStatus.Playable(by)).sortedBy { it.key })
        }
        return view.copy(objects = objects)
    }

    /** [o]'s statuses with those the view derives: level 1 for a Class on the battlefield, a copy too, that has gained none (CR 717.2a, d). */
    private fun viewStatuses(o: arcanum.engine.state.GameObject, chars: Characteristics?, e: Evaluator): List<arcanum.engine.state.ObjectStatus> {
        val echoes = if (o.zone != Zone.Battlefield) emptyList() else chars?.abilities.orEmpty().filter { it.ability is arcanum.api.Keyword.Echo }.map { it.origin }
        if (echoes.isNotEmpty() && echoDue(o.id, echoes, e))
            return (o.statuses + arcanum.engine.state.ObjectStatus.EchoDue).sortedBy { it.key }
        if (o.zone != Zone.Battlefield || o.statuses.any { it is arcanum.engine.state.ObjectStatus.ClassLevel } ||
            arcanum.api.Subtype("Class") !in chars?.subtypes.orEmpty()) return o.statuses
        return (o.statuses + arcanum.engine.state.ObjectStatus.ClassLevel(1)).sortedBy { it.key }
    }

    /** reaudit cr 17: whether the echo of [id], a permanent with echo, is still to be asked for ([arcanum.engine.state.ObjectStatus.EchoDue]):
     * in its controller's upkeep, not once the ability of one of its [echoes] has left the Stack since that upkeep began. */
    private fun echoDue(id: ObjectId, echoes: List<AbilityOrigin>, e: Evaluator): Boolean {
        if (!e.matches(arcanum.api.ObjectFilter.HasStatus(arcanum.api.Status.CameUnderControlSinceLastUpkeep), id)) return false
        if (state.turn.step != arcanum.api.TurnStep.Upkeep || state.turn.active != e.controllerOf(id)) return true
        reads.log = true
        val events = state.eventsOf(state.turn.number)
        val began = events.indexOfLast { it is arcanum.engine.change.Change.Step && it.after.upkeeps != it.before.upkeeps }
        return events.drop(began + 1).none { change ->
            change is arcanum.engine.change.Change.StackItemRemoved && change.item.source == id &&
                (change.item.origin as? AbilityOrigin.Expansion)?.keyword in echoes
        }
    }

    // vcube chunk 02
    /** "Enchanted creature gets …" is about a permanent (CR 109.2): a card in a graveyard an Aura enchants isn't affected. */
    private fun permanentsOnly(objects: arcanum.api.Objects, ids: List<ObjectId>): List<ObjectId> =
        if (objects is arcanum.api.Objects.AttachedTo) ids.filter { state.obj(it)?.zone == Zone.Battlefield } else ids

    /** The objects a rule applies to; a permission "any player may …" ([arcanum.api.Players.Holder]) to the cards each
     * player could use it for. */
    private fun placedOn(board: WorkBoard, e: ContinuousEffect, mechanic: Mechanic, objects: arcanum.api.Objects): List<ObjectId> {
        val eval = evaluator(board, e)
        // dsk gaps: an alternative cost for spells cast from a zone is on the cards there, as the spells they would be
        // (CR 601.2a), and on the spell being cast
        if (mechanic is Mechanic.AlternativeCost) return eval.with(eval.ctx.copy(prospectiveCast = true)).objects(objects)
            .filter { state.obj(it)?.zone != Zone.Battlefield }
        if (mechanic !is Mechanic.MayPlay) return permanentsOnly(objects, eval.objects(objects))
        return state.players.flatMap { p -> eval.with(eval.ctx.copy(holder = p.id)).objects(objects) }.distinct()
    }

    /** spm: abilities given are all keywords that are alternative costs (web-slinging): the spells get them as they are cast. */
    private fun grantsAlternativeCost(mechanic: Mechanic): Boolean = mechanic is Mechanic.GainAbilities && mechanic.abilities.isNotEmpty() &&
        mechanic.abilities.all { a -> a is Keyword && arcanum.api.KeywordExpansions.expand(a).orEmpty().any { e -> e is Ability.Static && e.mechanics.any { it is Mechanic.AlternativeCost } } }

    private fun AbilityOrigin.isOwn(): Boolean = when (root) {
        is AbilityOrigin.Printed, is AbilityOrigin.LandType, is AbilityOrigin.Spliced -> true
        else -> false
    }

    // bng sweep
    /** Without those [id] couldn't have as the effect [e], of a resolved spell or ability, began (CR 113.11). */
    private fun List<AbilityInstance>.withoutNotGained(e: ContinuousEffect, id: ObjectId): List<AbilityInstance> =
        e.effect?.let { state.effects[it] }?.notGained.orEmpty().filter { it.id == id }.flatMap { it.keywords }.fold(this) { given, kind -> given.without(kind) }

    /** Without keyword [kind] and the abilities of its expansion. */
    private fun List<AbilityInstance>.without(kind: KeywordKind): List<AbilityInstance> = withoutThose { (it.ability as? Keyword)?.kind == kind }

    /** Without the keywords [lost] says and the abilities of their expansions. */
    private fun List<AbilityInstance>.withoutThose(lost: (AbilityInstance) -> Boolean): List<AbilityInstance> {
        val removed = filter(lost).map { it.origin }.toSet()
        return if (removed.isEmpty()) this else filterNot { it.origin.comesFrom(removed) }
    }

    /** This origin is one of [origins] or part of the expansion of one. */
    private fun AbilityOrigin.comesFrom(origins: Set<AbilityOrigin>): Boolean =
        this in origins || (this is AbilityOrigin.Expansion && keyword.comesFrom(origins))
}

/** [MutableMap] has no common `replaceAll` (`java.util.Map.replaceAll` is JVM-only): replaces each value by [f]. */
private inline fun <K, V> MutableMap<K, V>.replaceEach(f: (K, V) -> V) {
    for (entry in entries) entry.setValue(f(entry.key, entry.value))
}

/** What [mechanic] gives of [abilities], those of the object [from], controlled by [controller]: each as its new object has it, with the origin it has on [from].
 * dka: an ability a keyword stands for has no words of its own, and its new object doesn't have the keyword: it says the keyword's ("Equip {2}", CR 702.6a). */
internal fun lentAbilities(
    mechanic: Mechanic.GainAbilitiesOf, ev: Evaluator, from: ObjectId, abilities: List<AbilityInstance>, controller: () -> PlayerId?,
): List<AbilityInstance> = abilities
    // tla: triggered abilities too when the mechanic says so; neo: only keyword abilities of the kinds it names (CR 702.16a, 702.11e)
    .filter { mechanic.onlyKeywords?.let { kinds -> (it.ability as? arcanum.api.Keyword)?.kind in kinds }
        ?: (it.ability is Ability.Activated || (mechanic.triggered && it.ability is Ability.Triggered)) }
    .filter { !mechanic.exceptLoyalty || (it.ability as? Ability.Activated)?.cost?.parts.orEmpty().none { p -> p is CostPart.Loyalty } }
    // ltr chunk 13: "except mana abilities" (CR 605.1a)
    .filter { !mechanic.exceptMana || !it.ability.isManaAbility() }
    // rvr: "all loyalty abilities of" (CR 606.2)
    .filter { !mechanic.onlyLoyalty || (it.ability as? Ability.Activated)?.cost?.parts.orEmpty().any { p -> p is CostPart.Loyalty } }
    // cr 37, CR 702.186b, 702.178a: "∞ — [ability]" and "Max speed — [ability]" give their own object the ability, only while it is harnessed or its
    // controller has max speed: gained then, without that condition
    .filter { inst -> arcanum.api.KeywordExpansions.labelGrant(inst.ability)?.let { grant ->
        ev.with(ev.ctx.copy(self = from, you = controller() ?: ev.ctx.you)).holds(grant) } ?: true }
    // lci: "You may activate each of those abilities only once each turn" (CR 602.5b)
    .map { it.copy(ability = worded(limited(arcanum.api.KeywordExpansions.withoutLabelGrant(it.ability), mechanic.perTurn)) {
        arcanum.engine.decision.Texts.lent(it.origin, abilities) }) }

/** dka: [ability] with [text] as its words when it has none. */
private fun worded(ability: Ability, text: () -> String?): Ability = when {
    ability is Ability.Activated && ability.text == null -> ability.copy(text = text())
    ability is Ability.Triggered && ability.text == null -> ability.copy(text = text())
    else -> ability
}

/** lci: [ability] activated at most [perTurn] times each turn (its own limit too, if lower; CR 602.5b). */
private fun limited(ability: arcanum.api.Ability, perTurn: Int?): arcanum.api.Ability =
    if (perTurn == null || ability !is arcanum.api.Ability.Activated) ability
    else ability.copy(rules = ability.rules.copy(perTurn = minOf(ability.rules.perTurn ?: perTurn, perTurn)))
