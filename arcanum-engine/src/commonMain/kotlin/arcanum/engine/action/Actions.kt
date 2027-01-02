package arcanum.engine.action

import arcanum.engine.change.plusSaturated
import arcanum.engine.change.sumSaturated
import arcanum.engine.change.timesSaturated
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.castOrNone
import arcanum.engine.state.dealtCombatDamage
import arcanum.engine.state.dealtDamage
import arcanum.engine.state.deathtouchDamage
import arcanum.engine.state.flippedStatus
import arcanum.engine.state.gaining
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mergedBelow
import arcanum.engine.state.withStatus
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CopyException
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.causedBy
import arcanum.engine.change.DamageDealt
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.change.Placed
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.resolution.Scope
import arcanum.engine.resolution.Steps
import arcanum.engine.state.Bindings
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.RoleObjects
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TokenIds
import arcanum.engine.state.TriggerEvent

private fun manifests(mark: arcanum.api.ObjectMark) = mark == arcanum.api.ObjectMark.Manifested || mark == arcanum.api.ObjectMark.Cloaked

/**
 * One object's planned zone change before replacements (CR 400.7, 614): where it goes, at which [position], under whose
 * [controller] onto the battlefield (CR 110.2a), tapped, face down, with [counters] (CR 122.6), with its [meanings]
 * (D33), attached to [attachTo] (an Aura, CR 303.4f), with its back face up ([transformed]) or attacking.
 */
internal data class PlannedMove(
    val id: ObjectId,
    val to: Zone,
    val position: Changes.Position? = null,
    val controller: PlayerId? = null,
    val tapped: Boolean = false,
    val faceDown: Boolean = false,
    val counters: List<Pair<CounterKind, Int>> = emptyList(),
    val meanings: List<Meaning> = emptyList(),
    val attachTo: TargetRef? = null,
    // m14 sweep
    /** All an effect attaches it to when they are several, [attachTo] the first: its controller chooses one as it enters (CR 301.5c, 303.4d). */
    val attachAmong: List<TargetRef> = emptyList(),
    val transformed: Boolean = false,
    // cr 54
    /** [transformed] only because it is night and it has daybound as it enters (CR 702.145b): judged again once it enters as a copy (CR 616.1c, d, f). */
    val byNight: Boolean = false,
    val attacking: TargetRef? = null,
    /** rvr: the attacking creature it enters blocking (CR 509.4). */
    val blocking: ObjectId? = null,
    /** Set by "as enters" steps and modifications (CR 614.12): card memory, copy, extra abilities. */
    val memory: Bindings = Bindings.EMPTY,
    val copyOf: Pair<ObjectId, List<CopyException>>? = null,
    /** mh3: how long the copy effect of [copyOf] lasts (null: for good). */
    val copyDuration: Duration? = null,
    // cr 12
    /** The copy effects it enters with before [copyOf]'s, which lasts only [copyDuration]: what each copies, with its exceptions and duration (an
     * "as this enters, it becomes a copy … until end of turn" ability got by entering as a copy, CR 707.5). */
    val copiesUnder: List<Triple<ObjectId, List<CopyException>, Duration?>> = emptyList(),
    /** Those of [counters] that [copyOf]'s effect gives: they aren't put if another copy effect applies after it (CR 707.9e). */
    val copyCounters: List<Pair<CounterKind, Int>> = emptyList(),
    // cr 48
    /** The ability linked to [copyOf]'s effect ("When you do, exile that card", CR 603.11): it triggers as the permanent enters, unless another copy
     * effect applies after that one (CR 707.9g). */
    val copyTrigger: WaitingTrigger? = null,
    val abilities: List<arcanum.api.Ability> = emptyList(),
    /** Put into a library in a random order together with the other moves so marked: their places are known as a group
     * only ([LibraryPlaces.group]). */
    val randomOrder: Boolean = false,
    // dsk gaps
    /** What the instruction says it is as it enters the battlefield (CR 611.2e): applied as it enters. */
    val entersAs: List<Mechanic> = emptyList(),
    // reaudit cr 10
    /** What an "as ~ enters" ability that sets its power and toughness makes it ("it becomes your choice of a 3/3 creature with flying, …"): part
     * of its copiable values (CR 613.2a, 707.2), as [Copiable.formOf] writes it. */
    val form: List<CopyException> = emptyList(),
    // fra
    /** Marks it enters with ("enters prepared", CR 723.3a). cr 51: a manifested or cloaked card's ([faceDownMarks]) are there as it enters. */
    val marks: List<arcanum.api.ObjectMark> = emptyList(),
    // mid chunk 10
    /** Objects keeping the object it becomes as card memory under each key ([Modification.ChangeDestination.remember], CR 607.2a). */
    val rememberedBy: List<Pair<ObjectId, String>> = emptyList(),
    // m19
    /** Onto the battlefield face down with these characteristics ([arcanum.api.Destination.faceDownAs], CR 708.2). */
    val faceDownAs: arcanum.api.FaceDefinition? = null,
    // cr 03
    /** Counters a player other than the one it enters under puts on it as it enters ("That player may put …" of tribute, CR 122.6a): kind,
     * number and that player. */
    val countersBy: List<Triple<CounterKind, Int, PlayerId>> = emptyList(),
    // cr 44
    /** Marks it enters with only if that player puts counters of that kind on it ([Modification.EntersMarked.ifPut]), known once replacements of
     * their being put have applied. */
    val marksIfPut: List<Triple<arcanum.api.ObjectMark, CounterKind, PlayerId>> = emptyList(),
    // cr 04
    /** cr 32: a meld card melding with this other card, in exile (CR 701.42a, 713.6): it enters with its back face up, not transformed (CR 713.1c),
     * as one permanent with the other card, merged under it. */
    val meldingWith: ObjectId? = null,
    // cr 20
    /** How the components that are cards of a merged permanent that is a token move, when a replacement of a "card" being put into a zone applies
     * to them only (CR 731.3e), and that replacement's other instructions about them ([CardsApart]). Null: as the permanent does. */
    val cards: CardsApart? = null,
    // emn
    /** Its owner reveals it as it goes there ([Modification.ChangeDestination.reveal], CR 701.20a). */
    val reveal: Boolean = false,
    // cr 42
    /** The player who put the permanent spell on the Stack, when another gained control of it: its controller by default (CR 110.2b), while it enters under
     * [controller], the spell's controller, by the effect that goes on applying to it (CR 608.3a, 400.7a). */
    val defaultController: PlayerId? = null,
) {
    // cr 51
    /** Those of [marks] that say what a card put onto the battlefield face down is, turned so before it is put there (CR 701.40a, 701.58a: with ward {2}
     * when cloaked): replacements, prohibitions and triggers of its entering see them. None anywhere else (CR 701.40f, 701.58f). */
    val faceDownMarks: List<arcanum.api.ObjectMark> get() = if (to != Zone.Battlefield || !faceDown) emptyList() else marks.filter(::manifests)

    /** Entering under [player]'s control instead. */
    fun under(player: PlayerId): PlannedMove = copy(controller = player, defaultController = null)

    // cr 63
    /** Going to [zone] instead: a move onto the battlefield without what it would have entered with, as or attached to, when that isn't the battlefield, for
     * it never enters (CR 614.6). Its counters are the caller's. */
    fun notEntering(zone: Zone): PlannedMove = if (to != Zone.Battlefield || zone == Zone.Battlefield) this else copy(
        copyOf = null, copyDuration = null, copiesUnder = emptyList(), copyCounters = emptyList(), copyTrigger = null, abilities = emptyList(),
        entersAs = emptyList(), form = emptyList(), memory = Bindings.EMPTY, countersBy = emptyList(), marksIfPut = emptyList(),
        marks = marks.filter { zone in arcanum.api.MarkRules.of(it).zones })
}

/** cr 20: [move]: the card components' own move (CR 731.3e); [then]: what follows in each "instead" that made it, which knows them by a name. */
internal class CardsApart(val move: PlannedMove, val then: List<Pair<Actions.GoesOn, TriggerEvent>>)

/** cr 04: what [Actions.move] moved: old id → new id of each object, and the other cards a merged or melded permanent became ([parts], by the
 * permanent's old id). An effect that finds the new object finds [all] of them (CR 713.8c, 731.3c). */
internal class Moved(private val now: Map<ObjectId, ObjectId>, val parts: Map<ObjectId, List<ObjectId>>) : Map<ObjectId, ObjectId> by now {
    fun all(id: ObjectId): List<ObjectId> = listOfNotNull(now[id]) + parts[id].orEmpty()

    // cr 44
    /** What an effect names [ids] once they moved: [all] of them, one object for each of [ids] (CR 713.8e). */
    fun named(ids: List<ObjectId>): NamedValue.Objects = NamedValue.Objects(ids.flatMap(::all), merged = ids.any { parts[it].orEmpty().isNotEmpty() })

    /** This but for [ids]. */
    fun without(ids: Set<ObjectId>): Moved = if (ids.isEmpty()) this else Moved(now - ids, parts - ids)
}

/**
 * The event pipeline (spec §7.3): every game action an effect, a state-based action or a turn-based action performs
 * goes through here, so replacement and prevention effects (CR 614–616) apply and every result is a reversible change
 * with its Magic meaning (D33, D59). Each function returns what actually happened.
 */
internal object Actions {
    // ---- Zone changes (CR 400.7)

    /**
     * Moves objects as one event (one tagged zone change, D44), each after its replacements (CR 614): a different
     * destination, entering tapped or with counters, "as enters" steps (CR 614.12), regeneration shields replacing
     * destruction (CR 701.19a), "instead" effects. Stale ids are skipped (CR 400.7). Returns old id → new id of each
     * object that moved.
     */
    fun move(act: Act, cause: Cause?, moves: List<PlannedMove>, noRegeneration: Boolean = false): Moved {
        val planned = whileCasting(act, moves)
        val linked = mutableListOf<WaitingTrigger>()
        // CR 614.6: an "instead" replacing one object's move replaces only that part of the event: its instructions run after the
        // other objects have moved (a shuffle among them would otherwise make the library cards still to be milled new objects)
        val insteads = mutableListOf<Pair<Replacement, TriggerEvent>>()
        // ogw chunk 02, CR 614.6: one that goes on with the object itself ("instead exile that card and create …") changes where it goes in this same event,
        // sacrificed or destroyed as it was to be, so what leaves together sees each other leave (CR 603.10a); its other instructions follow the event
        val goingOn = LinkedHashMap<String, GoesOn>()
        // CR 707.10a: a copy of a spell put into another zone ceases to exist (no card moves)
        planned.forEach { pm ->
            val copy = act.state.stackItems[pm.id]?.takeIf { it.kind is arcanum.engine.state.StackItemKind.SpellCopy && act.obj(pm.id) == null }
            if (copy != null && pm.to != Zone.Stack) {
                act.record(Change.StackItemRemoved(copy, act.state.stack.indexOf(pm.id), pm.meanings + Meaning.CeasedToExist))
            }
        }
        // neo fixes: per-event shields applied to any object of this event, used up once when all are replaced (CR 614.1, 616.1)
        val eventUses = mutableSetOf<arcanum.engine.state.EffectId>()
        // rna chunk 02: whether a static ability in force grants an ability that changes how its holder enters (CR 614.12)
        val granting by lazy { grantsEntering(act.view()) }
        // reaudit cr 07, CR 614.17c, 614.15: a move onto the battlefield that can't happen ("Permanent cards in graveyards can't enter the
        // battlefield") is replaced by self-replacement effects only: no "as enters" step, shield or "exile it instead" applies, and it doesn't happen
        // cr 24, CR 614.17d: judged as the permanent it would be there with what has modified how it enters so far (a face-down 2/2 creature, CR
        // 701.40f, 701.58f)
        val prohibitions = enteringProhibitions(act)
        // reaudit cr 07, CR 614.13a, b: while this event's replacements are applied, its objects are left out of choices and of cards milled or
        // exiled from the top of a library
        val outerChanging = act.changingZones
        act.changingZones = outerChanging + planned.map { it.id }
        // cr 70, CR 614.6: the moves a replacement adds to the event in place of one of them (umbra armor's Aura, destroyed instead), each with the
        // replacements that led to it, which don't apply to it again (CR 614.5)
        val joined = LinkedHashMap<ObjectId, PlannedMove>()
        val ledTo = HashMap<ObjectId, Set<String>>()
        fun replacing(event: List<PlannedMove>): List<PlannedMove> = inChoosingOrder(act, event, asked = { askedFirst(act, cause, it, granting || grantsItself(act, it)) }) { plan ->
            val o = act.obj(plan.id) ?: return@inChoosingOrder null
            // emn chunk 01: CR 111.8: a token that has left the battlefield stays in the zone it is in
            if (o.token && o.zone != Zone.Battlefield) return@inChoosingOrder null
            if (underLeftPlayer(act, plan)) return@inChoosingOrder null
            val pm = atNight(act, o, faceEntering(plan, o) ?: return@inChoosingOrder null)
            // reaudit cr 07, CR 614.12: entering, it is judged by other objects' replacements as it will exist on the battlefield ("Creatures your
            // opponents control enter tapped"): under the player it enters under, face down, as the copy it enters as, back face up; cr 41: as what the
            // instruction says it is ("It's an enchantment.", CR 611.2e), with its own static abilities, what was chosen for them as it enters and the
            // continuous effects in force there; worked out once for each way it may enter, when one of them reads it
            val willExist = HashMap<List<Any?>, Pair<arcanum.engine.view.View, ObjectId>?>()
            val existing = { m: PlannedMove -> willExist.getOrPut(shape(m)) {
                entered(act, o, m)?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch) to id } } }
            val asEntering = { m: PlannedMove ->
                if (m.to != Zone.Battlefield) act.board()
                // cr 14: a copy's types are the copied object's ("if it's entering as a creature", sunburst, ignoring type-changing effects, CR 702.44a, 707.2)
                else EnteringBoard(act.board(), m.id, m.controller ?: o.owner, types = {
                    enteringFace(act, o, m.copy(entersAs = emptyList()))?.let { f -> m.copyOf?.let { (_, except) -> arcanum.engine.view.Copiable.exceptions(f, except) } ?: f }?.types
                }) { existing(m)?.let { (view, id) -> view[id] } }
            }
            // rna chunk 02: and the replacements of its entering that other objects' static abilities would grant it there (CR 614.12), worked
            // out once for each way it may enter; cr 41: or the instruction ("It gains riot")
            // cr 69, CR 400.7a, 613.1f, 614.12: entering as a copy, face down or back face up, its replacements in force now don't apply ([skip]): those an effect
            // or another object gave it ("it gains sunburst") are offered as it will exist there too, where it still has them
            val reshaped = { m: PlannedMove -> m.to == Zone.Battlefield && (m.faceDown || m.copyOf != null || backUp(o, m)) }
            val gained by lazy { act.view()[pm.id]?.characteristics?.abilities.orEmpty().any { given(it.origin) && changesEntering(it.ability) } }
            val granted = { m: PlannedMove ->
                if (m.to != Zone.Battlefield || !granting && !givenEntering(m.entersAs) && m.abilities.none(::changesEntering) && !grantsItself(act, m) &&
                    !(reshaped(m) && gained)) emptyList<Replacement>()
                else existing(m)?.let { (view, id) -> grantedEntering(act, m, view, id, hadToo = reshaped(m)) }.orEmpty()
            }
            // reaudit cr 10, CR 614.12: and those of its own abilities it won't have there ("Creatures lose all abilities", a nonbasic land that is a
            // Mountain, CR 305.7) don't apply
            // (warp's exile is the spell's: its ability functions on the Stack, CR 702.185a)
            val spells by lazy { act.view()[pm.id]?.characteristics?.abilities.orEmpty()
                .filter { (it.ability as? arcanum.api.Ability.Static)?.functionsIn?.contains(Zone.Stack) == true }.map { it.origin.key } }
            val lost = { r: Replacement, m: PlannedMove ->
                m.to == Zone.Battlefield && r.source == m.id && r.effect == null && !r.own && !r.key.startsWith(GRANTED) && selfEntering(r.mechanic.event) &&
                    stripsEntering(act, o.definition, m.entersAs) && r.origin !in spells && existing(m)?.let { (view, id) -> !hasThere(view, id, r) } == true
            }
            // mh3 chunk 09: entering transformed, it is checked as it will exist, back face up (CR 614.12, 712.11a): the back face's own "enters
            // with" replacements apply ("Ral enters with an additional loyalty counter …"), the front face's don't
            val back = if (pm.to == Zone.Battlefield && backUp(o, pm) && o.face == 0)
                o.definition.faces.getOrNull(1) else null
            val backOwn = back?.let { ownRules(it) }.orEmpty().mapIndexed { i, (r, text) ->
                Replacement(r, pm.controller ?: o.owner, pm.id, arcanum.engine.state.Bindings.EMPTY, null, own = false, key = "back:${pm.id}:$i/${r.hashCode()}", text = text)
            }
            // cr 18, CR 614.12, 110.2, 109.5: entering under another player than its controller now, the conditions of its own replacements are that
            // player's too ("if an opponent was dealt damage this turn", bloodthirst): judged for them here, not as the rules now in force hold them
            val conditional by lazy { act.view()[pm.id]?.characteristics?.abilities.orEmpty()
                .filter { (it.ability as? arcanum.api.Ability.Static)?.condition != null && ruled(it.ability as arcanum.api.Ability.Static).any { r -> selfEntering(r.event) } } }
            // cr 50, CR 614.5: one given to it that [granted] offers as it will exist is that same ability: once
            val underAnother = { m: PlannedMove -> m.to == Zone.Battlefield && m.controller != null && m.controller != (act.controllerOf(m.id) ?: o.owner) }
            val rejudged = { m: PlannedMove -> if (!underAnother(m)) emptyList() else granted(m).mapNotNull { it.origin }.toSet().let { given ->
                conditional.filter { it.origin.key !in given } }.flatMap { a ->
                ruled(a.ability as arcanum.api.Ability.Static).filter { selfEntering(it.event) }.map { r ->
                    Replacement(r, m.controller!!, m.id, arcanum.engine.query.GrantedMemory.names(act.state, m.id, a.origin), null, own = false,
                        key = "$REJUDGED${m.id}:${a.origin.key}/${r.hashCode()}", origin = a.origin.key,
                        text = arcanum.engine.decision.Texts.of(a.ability, a.origin, act.view()[m.id]?.characteristics))
                }
            } }
            // mh3 sweep: entering face down (manifested, cast face down) it has no abilities as it will exist: none of its own "enters with"
            // replacements apply (CR 614.12, 708.2a, 701.40a)
            val enteringFaceDown = pm.to == Zone.Battlefield && pm.faceDown
            val used = ledTo[pm.id].orEmpty().toMutableSet()
            // rtr chunk 06: the proposed move names its cause, for "a spell or ability an opponent controls causes you to discard"
            val proposed = { m: PlannedMove -> Changes.move(act.state, listOf(m.id), m.to, meanings = m.meanings).let { c ->
                if (cause == null) c else c.causedBy(arcanum.engine.change.CausedBy(cause.source, null, cause.controller, cause.item?.id)) } }
            // cr 57, CR 616.1, 731.3e: a replacement of a "card" that applies only to the components of a token that are cards is one of the choices
            val withCards = o.zone == Zone.Battlefield && tokenWithCards(o)
            val asCards by lazy { testedAsCards(act, pm.id) }
            val toCards = mutableSetOf<String>()
            fun cardsTested(m: PlannedMove) = withCards && m.cards == null && m.to != Zone.Battlefield
            fun onlyCards(r: Replacement, m: PlannedMove) = cardsTested(m) && Replacements.matches(act, r, proposed(m)).isEmpty()
            Replacements.apply(
                act, cause, pm, affected = act.controllerOf(pm.id) ?: o.owner, about = pm.id,
                proposed = proposed,
                modify = { m, r, instance ->
                    if (onlyCards(r, m)) {
                        toCards += r.key
                        return@apply m.copy(cards = modifyMove(act, m, r, linked)?.let { moved -> CardsApart(moved, listOfNotNull(goingOn[r.key]?.let { it to instance })) })
                    }
                    goingOn[r.key]?.moves?.add(m.id to instance)
                    // cr 54, CR 616.1c, d, f: whether it enters back face up at night is judged as the copy it enters as
                    modifyMove(act, m, r, linked, asEntering)?.let { now -> if (now.copyOf == m.copyOf || now.to != Zone.Battlefield) now
                        else atNight(act, o, if (now.byNight) now.copy(transformed = false, byNight = false) else now) }
                },
                instead = { r, instance -> joining(act, r, pm.id)?.let { (with, rest) ->
                    if (planned.none { it.id == with.id } && with.id !in joined) { joined[with.id] = with; ledTo[with.id] = used + r.key }
                    insteads += rest to instance
                } ?: run { insteads += r to instance } },
                linked = linked,
                board = { m -> if (cardsTested(m)) asCards else asEntering(m) },
                // CR 701.19c: "can't be regenerated"
                // cr 54, CR 707.2: entering as a copy it has none of its back face's either
                skip = { r, m -> cardsTested(m) && r.mechanic.instead != null && goesOn(act, r, m.id) == null && onlyCards(r, m) || r.key.startsWith("back:") && (m.copyOf != null || !backUp(o, m)) || isRegeneration(r) && (noRegeneration && pm.id !in joined || act.view()[pm.id]?.has { it == Mechanic.CantBeRegenerated } == true) ||
                    (back != null || enteringFaceDown || m.copyOf != null) && r.source == pm.id && r.effect == null && !r.key.startsWith("back:") &&
                    !r.key.startsWith("copy:") && !r.key.startsWith(GRANTED) && selfEntering(r.mechanic.event) ||
                    m.to == Zone.Battlefield && !r.own && prohibited(m, prohibitions, asEntering) || lost(r, m) ||
                    // emn: "you may … put it on top of your library instead" of a card already going there changes nothing: not asked again
                    r.mechanic.optional && r.mechanic.modify.size == 1 && sendsTo(r)?.let { it.to == arcanum.api.Destination(m.to, libraryPosition = it.to.libraryPosition) &&
                        m.position == it.to.libraryPosition?.let { p -> libraryPosition(p) } && m.reveal == it.reveal && it.remember == null } == true ||
                    // cr 70, CR 702.84a, 406.3: "exile it instead of putting it anywhere else" changes nothing about a move to exile, face down as it may be
                    m.to == Zone.Exile && exilesInstead(r) ||
                    r.source == m.id && r.effect == null && !r.own && !r.key.startsWith(REJUDGED) && !r.key.startsWith(GRANTED) && underAnother(m) &&
                        selfEntering(r.mechanic.event) && conditional.any { it.origin.key == r.origin } },
                extra = backOwn + shieldCounterReplacement(act, pm) + asItResolves(act, pm),
                more = { m -> copiedOwn(act, o, m) + granted(m) + rejudged(m) + regained(act, o, m) { existing(m) } },
                eventUses = eventUses,
                // cr 03, CR 614.12, 110.2: its own replacements of its entering are applied by the player it enters under (tribute's "choose an
                // opponent", a Clone's "you may"), not by its owner where it is now
                adjust = { r, m -> if (m.to == Zone.Battlefield && m.controller != null && r.source == m.id && r.effect == null && !r.own)
                    r.copy(controller = m.controller) else goesOn(act, r, m.id)?.let { on ->
                        r.copy(mechanic = r.mechanic.copy(instead = null, modify = listOf(goingOn.getOrPut(r.key) { on }.to)), rest = on.rest)
                    } ?: r },
                used = used,
                // emn, CR 603.11, 702.35a: madness's "when this card is exiled this way" only if it is: another replacement may put it elsewhere after it
                stands = { r, m -> sendsTo(r)?.let { it.to.zone == (if (r.key in toCards) m?.cards?.move else m)?.to } ?: true },
            )?.let { m -> m.copy(cards = cardsApart(act, cause, o, m, proposed, linked, used, eventUses)) }
        }
        val replaced = try {
            replacing(planned).toMutableList().also { all ->
                var done = 0
                while (done < joined.size) {
                    val now = joined.values.drop(done)
                    done = joined.size
                    act.changingZones = outerChanging + planned.map { it.id } + joined.keys
                    all += replacing(now)
                }
            }
        } finally { act.changingZones = outerChanging }
        Replacements.endEvent(act, eventUses)
        val mergedOrders = mutableListOf<List<ObjectId>>()
        // CR 303.4f, g, i: what each Aura put onto the battlefield (not resolving as an Aura spell) will enchant
        // one: "Permanent cards in graveyards can't enter the battlefield": such a card stays where it is (CR 101.2)
        val final = enteringProhibitions(act).let { now -> replaced.filterNot { m -> m.to == Zone.Battlefield && prohibited(m, now) {
                EnteringBoard(act.board(), it.id, it.controller ?: act.state.objOrThrow(it.id).owner) {
                    entered(act, act.state.objOrThrow(it.id), it)?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch)[id] } } } } }
            .filterNot { underLeftPlayer(act, it) }
            .mapNotNull { pm -> act.state.objOrThrow(pm.id).let { o -> faceEntering(pm, o)?.let { atNight(act, o, it) } } }
            // cr 61, CR 303.4f, 101.4: the player each Aura enters under chooses, the active player first, then the others in turn order
            .let { moves -> inChoosingOrder(act, moves, asked = { it.controller }) { auraEntering(act, it) } }
            .let { arrangeInLibraries(act, cause, planned, it, mergedOrders) }
        // cr 03, CR 701.3d, 702.103f: a bestowed Aura attached to a permanent that leaves the battlefield becomes unattached as it leaves and
        // ceases to be bestowed at once, not at the next check of state-based actions
        val leaving = final.filter { it.to != Zone.Battlefield && act.state.obj(it.id)?.zone == Zone.Battlefield }.map { it.id }.toSet()
        linked += final.filter { it.to == Zone.Battlefield }.mapNotNull { it.copyTrigger }
        // emn, CR 701.20a, 701.9c: a card put into a hidden zone revealed ("you may reveal that card and put it on top of your library"); as they were
        // moved, not as their owner arranged them there (CR 401.4). cubes4 chunk 07: every card of a merged permanent (CR 731.3e), those everyone saw
        // where they were said apart; one that lay face down there is revealed as it leaves anyway (CR 708.9, [commitMoves])
        val revealed = final.filter { it.reveal || it.cards?.move?.reveal == true }.map { it.id }.toSet()
        val seen = planned.filter { it.id in revealed }.flatMap { Knowledge.publicCards(act.state.objOrThrow(it.id)) }.map { it.next() }.toSet()
        val turnedUp = planned.filter { it.id in revealed }.map { act.state.objOrThrow(it.id) }.filter { it.zone == Zone.Battlefield || it.zone == Zone.Stack }
            .flatMap { it.faceDownCards }.map { it.next() }.toSet()
        val result = commitMoves(act, cause, final, linked, arrangeInGraveyards(act, cause, final))
        planned.filter { it.id in revealed }.flatMap { m -> result.all(m.id).mapNotNull { act.state.obj(it) } }
            .filterNot { Knowledge.public(it) || it.isToken || it.id in turnedUp }.groupBy({ it.owner }, { it.id }).forEach { (owner, ids) ->
                act.record(Change.Happened(arcanum.engine.change.GameEvent.Revealed(owner, ids, public = ids.filter { it in seen }))) }
        arrangeMerged(act, final.flatMap { result.all(it.id) }, mergedOrders)
        arcanum.engine.sba.StateBasedActions.Bestow.hostsLeft(act.recorder, leaving)
        final.forEach { pm -> pm.rememberedBy.forEach { (keeper, key) -> result.all(pm.id).filter { act.state.obj(it)?.zone == pm.to }.forEach { remember(act, keeper, key, it) } } }
        final.forEach { pm -> pm.cards?.let { cardsMoved(act, it, result.all(pm.id)) } }
        insteads.forEach { (r, instance) -> runInstead(act, r, instance) }
        goingOn.values.forEach { goOn(act, it, result) }
        final.filter { it.randomOrder }.mapNotNull { result[it.id] }.filter { act.state.obj(it)?.zone == Zone.Library }
            .takeIf { it.size > 1 }?.let { LibraryPlaces.group(act.recorder, it) }
        sagasEnter(act, cause, final.filter { it.to == Zone.Battlefield }.mapNotNull { result[it.id] })
        Replacements.addLinked(act, linked)
        // CR 610.3: "until" returns happen right after the event, without the Stack
        if (result.isNotEmpty()) arcanum.engine.trigger.Triggers.runOneShots(act)
        // cr 70: what moved of what the instruction moved: an Aura destroyed in place of a creature isn't "destroyed this way"
        return result.without(joined.keys)
    }

    // cr 70
    /** Whether [r] only has what leaves a zone for anywhere go to exile (unearth's, flashback's "exile it instead of putting it anywhere else"). */
    private fun exilesInstead(r: Replacement): Boolean = (r.mechanic.event as? arcanum.api.EventPattern.ZoneChange)?.let { it.to == null } == true && r.mechanic.instead == null &&
        r.mechanic.whenApplied == null && r.rest.isEmpty() && (r.mechanic.modify.singleOrNull() as? Modification.ChangeDestination)
            ?.let { it == Modification.ChangeDestination(arcanum.api.Destination(Zone.Exile)) } == true

    /** CR 614.6, 608.2f, 704.3: what [r], an "instead" replacing something else's part of an event, destroys or sacrifices of its own source (umbra armor's "destroy
     * this Aura", CR 702.89a; "instead sacrifice this Aura and …") happens in that same event: that move and the rest of its instructions, which
     * follow the event; null when it does neither, or its source can't be destroyed or sacrificed. */
    private fun joining(act: Act, r: Replacement, replaced: ObjectId): Pair<PlannedMove, Replacement>? {
        val source = r.source?.takeIf { it != replaced && act.obj(it)?.zone == Zone.Battlefield } ?: return null
        val steps = r.mechanic.instead!!.steps
        val own = steps.firstOrNull { (it as? arcanum.api.Step.Do)?.effect.let { e -> e == arcanum.api.Effect.Destroy(Objects.Self) || e == arcanum.api.Effect.Sacrifice(Objects.Self) } } ?: return null
        val destroyed = (own as arcanum.api.Step.Do).effect is arcanum.api.Effect.Destroy
        if (if (destroyed) act.view()[source]?.has { it == Mechanic.Indestructible } == true
            else act.controllerOf(source) != r.controller || cantBeSacrificed(act, source, r.controller)) return null
        return PlannedMove(source, Zone.Graveyard, meanings = listOf(if (destroyed) Meaning.Destroyed else Meaning.Sacrificed)) to
            r.copy(mechanic = r.mechanic.copy(instead = r.mechanic.instead!!.copy(steps = steps - own)))
    }

    // cr 22
    /** [each] of [moves], one event, in the order the choices about them are made: the active player's objects first, then each other player's in turn
     * order (CR 616.1, 101.4), one player's as given; an object is its controller's (else its owner's), one entering the battlefield the player's it
     * enters under. cr 51: where these are two players, it is the one's who is [asked] first about it: which replacement applies first is its owner's
     * choice, those made as it enters the other's. The results in the order of [moves]. */
    private fun inChoosingOrder(act: Act, moves: List<PlannedMove>, asked: (PlannedMove) -> PlayerId?, each: (PlannedMove) -> PlannedMove?): List<PlannedMove> {
        if (moves.size < 2) return moves.mapNotNull(each)
        val order = act.state.apnap()
        fun turn(m: PlannedMove): Int {
            val now = act.controllerOf(m.id) ?: act.obj(m.id)?.owner
            val player = if (m.to != Zone.Battlefield || m.controller == null || m.controller == now) now else asked(m) ?: m.controller
            return order.indexOf(player).let { if (it < 0) order.size else it }
        }
        return moves.withIndex().sortedBy { (_, m) -> turn(m) }.map { (i, m) -> i to each(m) }.sortedBy { it.first }.mapNotNull { it.second }
    }

    // cr 51
    /**
     * Who is asked first about [m], a card entering the battlefield under another player than its owner or controller now: which of several replacements
     * applies first is chosen by that one (CR 616.1), the rest by the player it enters under (CR 614.12a). Found by moving it alone on a copy of the
     * game, only where two effects or more could apply to it; null: that isn't so, or nothing is asked.
     */
    private fun askedFirst(act: Act, cause: Cause?, m: PlannedMove, granting: Boolean): PlayerId? {
        val here = act.changingZones
        val could = Replacements.candidates(act, cause).count { r -> r.mechanic.event is arcanum.api.EventPattern.ZoneChange && (r.source == m.id || r.source !in here) }
        if (could + (if (granting) 1 else 0) < 2) return null
        val alone = Act(Recorder(act.state.deepCopy(), act.view(), act.recorder.prefs), Asker(emptyList(), "who"))
        alone.replacing += act.replacing
        alone.changingZones = here
        return try { move(alone, cause, listOf(m)); null } catch (asks: NeedDecision) { asks.decision.player }
    }

    /** CR 702.145b: [m] with [o], a double-faced card entering the battlefield at night, entering transformed if it has daybound there (CR 614.12): not one that
     * won't ("Creatures lose all abilities", cr 54: a copy of something without it), but one that enters as a copy of something with it. */
    private fun atNight(act: Act, o: GameObject, m: PlannedMove): PlannedMove {
        if (m.to != Zone.Battlefield || m.faceDown || m.transformed || m.meldingWith != null || !arcanum.engine.turn.DayNight.mayEnterTransformed(act.state, o)) return m
        val daybound = if (m.copyOf == null && (!stripsEntering(act, o.definition, m.entersAs) || !printsDaybound(o))) printsDaybound(o)
            else entered(act, o, m)?.let { (scratch, id) ->
                arcanum.engine.Engine.view(scratch)[id]?.characteristics?.abilities.orEmpty().any { it.ability == Keyword.Daybound } } ?: printsDaybound(o)
        return if (daybound) m.copy(transformed = true, byNight = true) else m
    }

    private fun printsDaybound(o: GameObject): Boolean = o.definition.faces.firstOrNull()?.abilities.orEmpty().any { it == Keyword.Daybound }

    // cr 20
    /** Whether [o] is a merged permanent that is a token with components that are cards (CR 731.2d, 731.3e). */
    private fun tokenWithCards(o: GameObject): Boolean = o.isToken && (o.mergedAbove + o.mergedBelow).let { parts -> parts.isNotEmpty() && (!o.token || parts.any { !it.token }) }

    /**
     * CR 731.3e: [m] moves [o], a merged permanent that is a token: the replacements of a "card" being put into that zone, which don't apply to
     * the permanent, applied to its components that are cards, on from what one chosen before those of the permanent made of it ([PlannedMove.cards]); null when
     * none does. An "exile it instead" with more instructions moves them as its first instruction says, the rest following ([cardsMoved]).
     */
    private fun cardsApart(act: Act, cause: Cause?, o: GameObject, m: PlannedMove, proposed: (PlannedMove) -> Change, linked: MutableList<WaitingTrigger>,
        used: MutableSet<String>, eventUses: MutableSet<EffectId>): CardsApart? {
        if (o.zone != Zone.Battlefield || m.to == Zone.Battlefield || !tokenWithCards(o)) return null
        val asCards = testedAsCards(act, m.id)
        val then = m.cards?.then.orEmpty().toMutableList()
        val goes = HashMap<String, GoesOn>()
        val start = m.cards?.move ?: m
        val moved = Replacements.apply(
            act, cause, start, affected = act.controllerOf(m.id) ?: o.owner, about = m.id, proposed = proposed,
            modify = { now, r, instance ->
                goes[r.key]?.let { then += it to instance }
                modifyMove(act, now, r, linked)
            },
            instead = { _, _ -> }, linked = linked, board = { asCards },
            skip = { r, _ -> r.mechanic.instead != null && goesOn(act, r, m.id) == null || Replacements.matches(act, r, proposed(m)).isNotEmpty() },
            adjust = { r, _ -> goesOn(act, r, m.id)?.let { on -> r.copy(mechanic = r.mechanic.copy(instead = null, modify = listOf(goes.getOrPut(r.key) { on }.to)), rest = on.rest) } ?: r },
            used = used, eventUses = eventUses, stands = { r, now -> sendsTo(r)?.let { it.to.zone == now?.to } ?: true },
        ) ?: return m.cards
        return if (moved === m) null else CardsApart(moved, then)
    }

    /** The board on which [permanent], a merged permanent that is a token, is tested for its components that are cards (CR 731.3e). */
    private fun testedAsCards(act: Act, permanent: ObjectId): arcanum.engine.query.Board = object : arcanum.engine.query.Board by act.board() {
        override fun testedAsCard(id: ObjectId) = id == permanent
    }

    /** CR 731.3e: once the cards among [became] (what a merged permanent became) have moved by [cards]: they are remembered, and the rest of each
     * "instead" follows. */
    private fun cardsMoved(act: Act, cards: CardsApart, became: List<ObjectId>) {
        val ids = became.filter { id -> act.state.obj(id)?.let { !it.isToken && it.zone == cards.move.to } == true }
        cards.move.rememberedBy.forEach { (keeper, key) -> ids.forEach { remember(act, keeper, key, it) } }
        cards.then.forEach { (on, instance) -> doInstead(act, on.r) { cause ->
            listOf(Scope(act, cause, on.r.names, instance)).onEach { scope -> scope.bind(on.name, NamedValue.Objects(ids)); Steps.run(scope, on.rest) } } }
    }

    /** CR 731.3e: [move] of a merged permanent that is a token with its components that are cards moved by [cards] instead; the token components go
     * where the permanent does ([position]). [state]: just before the move. */
    private fun splitCards(state: arcanum.engine.state.GameState, move: Move, cards: PlannedMove, position: Changes.Position, exiledBy: arcanum.engine.state.ObjectStatus?): Move {
        val placed = mutableMapOf<Pair<Zone, PlayerId>, Int>()
        fun index(o: GameObject, at: Changes.Position): Int {
            val before = placed.getOrElse(o.zone to o.owner) { 0 }
            placed[o.zone to o.owner] = before + 1
            val size = state.zone(o.zone, o.owner).size
            return before + when (at) {
                Changes.Position.Top -> if (o.zone == Zone.Library) 0 else size
                Changes.Position.Bottom -> size
                is Changes.Position.At -> at.index.coerceIn(0, size)
            }
        }
        fun put(o: GameObject): Pair<GameObject, Int> {
            if (o.isToken) return o to index(o, position)
            val stamp = o.timestamp
            var card = o.copy(zone = cards.to, faceDown = cards.faceDown, marks = cards.marks.distinct(),
                counters = if (cards.to != Zone.Exile) emptyList() else cards.counters.filter { it.second > 0 }.groupBy({ it.first }, { it.second })
                    .map { (kind, n) -> CounterEntry(kind, n.sum(), stamp) })
            if (cards.to == Zone.Exile && exiledBy != null) card = card.withStatus(exiledBy.key, exiledBy)
            return card to index(card, cards.position ?: if (cards.to == Zone.Library) Changes.Position.Top else Changes.Position.Bottom)
        }
        val (after, toIndex) = put(move.after)
        return move.copy(after = after, toIndex = toIndex, parts = move.parts.map { p -> put(p.obj).let { (o, at) -> arcanum.engine.change.Placed(o, at) } })
    }

    /** emn, CR 601.2: [moves], what the player casting a spell ([Act.casting]) sacrifices meanwhile marked so. */
    private fun whileCasting(act: Act, moves: List<PlannedMove>): List<PlannedMove> {
        val (player, spell) = act.casting ?: return moves
        return moves.map { m -> if (Meaning.Sacrificed in m.meanings && act.controllerOf(m.id) == player) m.copy(meanings = m.meanings + Meaning.WhileCasting(spell)) else m }
    }

    /** emn: where [r] puts what it applies to instead, if that is what it changes. */
    private fun sendsTo(r: Replacement): Modification.ChangeDestination? = r.mechanic.modify.firstNotNullOfOrNull { it as? Modification.ChangeDestination }

    /**
     * emn, CR 401.4: cards that replacements put into one place of a library as part of one event (two discarded cards both put on top of it) are
     * arranged by their owner: [moves] in the order that puts them there so, each move going to the top above the last, or to the bottom below it. What the
     * [planned] event itself puts into a library was arranged before.
     */
    private fun arrangeInLibraries(act: Act, cause: Cause?, planned: List<PlannedMove>, moves: List<PlannedMove>,
                                   mergedOrders: MutableList<List<ObjectId>>): List<PlannedMove> {
        val there = planned.filter { it.to == Zone.Library }.map { it.id }.toSet()
        // cubes4 chunk 07, CR 713.8a, 731.3a, 731.3e: the cards of a merged or melded permanent are arranged with the others; avr chunk 02: tokens and copies
        // of cards aren't cards to arrange (CR 108.2b)
        fun cards(m: PlannedMove) = act.state.objOrThrow(m.id).let { o -> listOfNotNull(o.id.takeIf { !o.token && !o.copyOfCard }) +
            (o.mergedAbove + o.mergedBelow).filter { !it.token && !it.copyOfCard }.map { it.id } }
        val together = moves.filter { m -> m.id !in there }.mapNotNull { m -> (m.cards?.move ?: m).takeIf { it.to == Zone.Library }?.position?.let { m to it } }
            .groupBy({ (m, at) -> act.state.objOrThrow(m.id).owner to at }, { it.first }).mapValues { (_, ms) -> ms.flatMap(::cards) }.filterValues { it.size > 1 }
        if (together.isEmpty()) return moves
        // m15 sweep, CR 101.4: several owners arrange theirs in turn order
        val turnOrder = act.state.apnap()
        val arranged = together.entries.sortedBy { turnOrder.indexOf(it.key.first) }.associate { (at, cards) ->
            val bottom = at.second == Changes.Position.Bottom
            val order = act.order(at.first, cause?.source, cards, if (bottom) "Order on the bottom, first on top" else "Order, first on top")
            val moved = (if (bottom) order else order.reversed()).mapNotNull { id -> moves.firstOrNull { it.id == id && it.to == Zone.Library } }
            // A permanent's cards arrive one under another: put where they were arranged once they are there ([arrangeMerged])
            if (moved.size < order.size) mergedOrders += order
            at to ArrayDeque(moved)
        }
        val ordered = arranged.values.flatMap { q -> q.map { it.id } }.toSet()
        return moves.map { m -> if (m.to != Zone.Library || m.id !in ordered) m else arranged[act.state.objOrThrow(m.id).owner to m.position]?.removeFirst() ?: m }
    }

    /** cr 04, CR 713.8a, 731.3a, 401.4: a merged or melded permanent put into its owner's library became several cards there: with the others put there
     * ([after]) they lie in the order their owner chose ([arranged], the objects they were). */
    fun arrangeMerged(act: Act, after: List<ObjectId>, arranged: List<List<ObjectId>>) {
        val put = after.mapNotNull { act.state.obj(it) }.filter { it.zone == Zone.Library }
        arranged.forEach { order ->
            val cards = order.mapNotNull { was -> put.firstOrNull { it.card == (was as? ObjectId.Card)?.card } }
            val owner = cards.firstOrNull()?.owner ?: return@forEach
            act.show(owner, cards.map { it.id })
            placeInLibrary(act, owner, cards.map { it.id })
        }
    }

    /** cr 04: the cards [order], all in [owner]'s library, in that order in the places they now have together. */
    fun placeInLibrary(act: Act, owner: PlayerId, order: List<ObjectId>) {
        val library = act.state.player(owner).library.toList()
        val next = order.iterator()
        val now = library.map { if (it in order) next.next() else it }
        if (now != library) act.record(Change.Reorder(Zone.Library, owner, library, now))
    }

    /**
     * CR 404.3: cards that [moves], one event, put into one graveyard are arranged by their owner: for each owner of two or more, those cards
     * (as the objects they are now) in the order they will lie in, topmost first. Owners are asked in APNAP order (CR 101.4), each about their own
     * cards, once everything else about the event is settled. A merged or melded permanent's cards are arranged with the others (CR 713.8a, 731.3a);
     * tokens and copies of cards aren't cards (CR 108.2b, 109.1). Empty, and nobody asked, unless the game says so ([arcanum.engine.state.GameState.arrangesGraveyards]).
     */
    private fun arrangeInGraveyards(act: Act, cause: Cause?, moves: List<PlannedMove>): Map<PlayerId, List<ObjectId>> {
        if (!act.state.arrangesGraveyards) return emptyMap()
        val arriving = moves.flatMap { m ->
            val o = act.state.objOrThrow(m.id)
            val cards = listOfNotNull((o.owner to o.id).takeIf { !o.token && !o.copyOfCard }) +
                (o.mergedAbove + o.mergedBelow).filter { !it.token && !it.copyOfCard }.map { it.owner to it.id }
            if ((m.cards?.move?.to ?: m.to) == Zone.Graveyard) cards else emptyList()
        }.groupBy({ it.first }, { it.second })
        // Offered as they would lie without being asked: the last one put there on top
        return act.state.apnap().mapNotNull { owner -> arriving[owner]?.takeIf { it.size > 1 }?.let { cards ->
            owner to (act.arrangedAhead(owner, cards) ?: act.order(owner, cause?.source, cards.reversed(), Decision.ChooseObjects.ORDER_INTO_GRAVEYARD)) } }.toMap()
    }

    /** [moves], applied one after another, with the cards of [arranged] ([arrangeInGraveyards]) put where they lie in that order: the moves and
     * their order stay as they are, only the places in the graveyards change. A token among them keeps its place. */
    private fun placedAsArranged(moves: List<Move>, arranged: Map<PlayerId, List<ObjectId>>): List<Move> {
        if (arranged.isEmpty()) return moves
        val arriving = moves.flatMap { mv -> listOf(mv.after) + mv.parts.map { it.obj } }.filter { it.zone == Zone.Graveyard }.groupBy({ it.owner }, { it.id })
        // Each arriving object's place among those arriving in its graveyard, the bottommost first
        val place = HashMap<ObjectId, Int>()
        arranged.forEach { (owner, order) ->
            val cards = order.map { (it as ObjectId.Card).next() }
            val bottomUp = cards.reversed().iterator()
            arriving[owner].orEmpty().map { if (it in cards) bottomUp.next() else it }.forEachIndexed { i, id -> place[id] = i }
        }
        val there = HashMap<PlayerId, MutableList<Int>>()
        fun index(o: GameObject, at: Int): Int {
            val own = place[o.id] ?: return at
            val before = there.getOrPut(o.owner) { mutableListOf() }
            // Those already there lie together at the end of the graveyard
            return (at - before.size + before.count { it < own }).also { before += own }
        }
        return moves.map { mv -> mv.copy(toIndex = index(mv.after, mv.toIndex), parts = mv.parts.map { it.copy(index = index(it.obj, it.index)) }) }
    }

    /**
     * CR 715.3a, b: the lore counters of each Saga among [entered], permanents that have just entered the battlefield in one event, moved there
     * ([move]) or created as tokens ([createTokensTogether]; CR 111.6: a Saga token is a Saga): one, or with read ahead the number its controller
     * chooses between one and its final chapter number (CR 702.155b). They are put by an effect (a replacement effect, CR 614.1c), so "if an
     * effect would put counters" replacements apply, and its chapter abilities trigger (CR 715.2b, 122.6). cr 15: an ability the Saga has: one
     * that enters without its abilities ("Creatures lose all abilities") gets none (CR 715.3a, 614.12); Sagas entering together get theirs in one
     * event (CR 603.2c).
     */
    private fun sagasEnter(act: Act, cause: Cause?, entered: List<ObjectId>) = act.recorder.countersTogether {
        // cr 57, CR 101.4, 616.1: the active player says a number for each of theirs first, then each other player in turn order
        val order = act.state.apnap()
        entered.filter { !lostAllAbilities(act.view()[it]) }.filter { act.state.obj(it)?.zone == Zone.Battlefield && act.view()[it]?.characteristics?.subtypes?.any { s -> s.name == "Saga" } == true }
            .sortedBy { saga -> order.indexOf(act.controllerOf(saga)).let { if (it < 0) order.size else it } }
            .map { saga ->
                val chars = act.view()[saga]?.characteristics
                val final = chars?.abilities.orEmpty().mapNotNull { ((it.ability as? arcanum.api.Ability.Triggered)?.trigger as? arcanum.api.Trigger.Chapter)
                    ?.chapters?.maxOrNull() }.maxOrNull()
                val readAhead = chars?.hasKeyword(arcanum.api.Keyword.ReadAhead) == true && final != null && final > 1
                val controller = act.controllerOf(saga) ?: act.state.objOrThrow(saga).owner
                Triple(saga, controller, if (readAhead) act.chooseNumber(controller, saga, 1, final) else null)
            }.forEach { (saga, controller, number) ->
                val lore = number ?: 1
                // cr 52, CR 122.6a: its controller puts them, whoever controls the effect it enters by
                val put = putCounters(act, cause ?: Cause(controller, saga, key = "enters:$saga"), TargetRef.Object(saga), CounterKind.Lore, lore, putter = controller)
                val token = if (act.state.obj(saga)?.isToken == true) " token" else ""
                act.recorder.notes += "Saga$token $saga (${act.view()[saga]?.characteristics?.name}) entered with $put lore counter(s) of $lore${if (number != null) " chosen (read ahead)" else ""} " +
                    "(CR 715.3a, b)"
            }
    }

    /** cr 15: whether an effect made [shown] lose all its abilities, those its subtypes give it among them: none of those it has before
     * continuous effects are left. A land that only became a basic land type lost the abilities of its rules text and old land types (CR 305.7),
     * not what another subtype gives it. */
    private fun lostAllAbilities(shown: arcanum.engine.view.ObjectView?): Boolean {
        val base = shown?.base ?: return false
        val now = shown.characteristics ?: return false
        if (base.abilities.isEmpty() || now.subtypes.any { it in arcanum.engine.view.Subtypes.basicLandTypes && it !in base.subtypes }) return false
        val left = now.abilities.map { it.origin }.toSet()
        return base.abilities.none { it.origin in left }
    }

    /** cr 04, CR 712.11a: whether [o] enters the battlefield by [m] with its back face up: put there transformed or converted, a double-faced card
     * (a modal one too); or melding (CR 713.6). */
    private fun backUp(o: GameObject, m: PlannedMove): Boolean =
        !m.faceDown && (m.meldingWith != null || m.transformed && (o.definition.layout == Layout.Transform || o.definition.layout == Layout.ModalDoubleFaced))

    /**
     * cr 04: [m] as far as the face [o] would enter the battlefield with allows it: a card that isn't double-faced isn't put there transformed
     * (CR 712.11a; a meld card isn't one, CR 713.1), and none enters face up as an instant or sorcery (CR 304.4, 307.4, 712.11b). It stays where
     * it is (null); one on the Stack is put into its owner's graveyard instead. reaudit cr 13: nor does a conspiracy card leave the command zone
     * or come into the game (CR 315.3, [arcanum.engine.conspiracy.Conspiracies.staysPut]), nor a dungeon card but by venturing (CR 309.2c, d,
     * [arcanum.engine.dungeon.Dungeons.staysPut]).
     */
    private fun faceEntering(m: PlannedMove, o: GameObject): PlannedMove? {
        if (arcanum.engine.conspiracy.Conspiracies.staysPut(o, m.to) || arcanum.engine.dungeon.Dungeons.staysPut(o, m.to)) return null
        if (m.to != Zone.Battlefield || m.faceDown) return m
        val back = backUp(o, m)
        val face = o.definition.faces.getOrNull(if (back) 1 else o.face)
        val spellFace = face != null && (CardType.Instant in face.types || CardType.Sorcery in face.types)
        if ((back || !m.transformed) && !spellFace) return m
        return if (o.zone == Zone.Stack) PlannedMove(m.id, Zone.Graveyard, meanings = m.meanings) else null
    }

    /** What a permanent entering the battlefield ends up attached to ([host], null = unattached); [enters] false = it doesn't enter. */
    internal class Entering(val enters: Boolean, val host: TargetRef?)

    /**
     * CR 303.4f, g, h, i, 301.5e, 301.6: the attachment of a permanent about to enter the battlefield, [named] being what the
     * effect putting it there attaches it to. An Aura (other than a resolving Aura spell) is attached to what the effect names when
     * it can legally enchant that, else to the object or player its controller chooses as it enters, without targeting, among those
     * it can legally enchant (its enchant abilities, protection, not what enters with it); with nothing legal it doesn't enter. An
     * Equipment or Fortification that is not an Aura enters unattached unless it can legally be attached to what is named. Any other
     * permanent enters unattached. [board] sees the entering permanent when it is a token not yet created. cr 57, CR 303.4f, 614.12: whether it is a
     * creature, an Aura or an Equipment is judged as it will be [there], attached to the host given, with the continuous effects in force; null: as [face] says.
     * Not [choose]: only whether it enters, nobody asked.
     */
    internal fun entering(
        act: Act, id: ObjectId, controller: PlayerId, face: arcanum.api.FaceDefinition, named: TargetRef?,
        board: arcanum.engine.query.Board = act.board(), choose: Boolean = true, there: (TargetRef?) -> arcanum.engine.view.Characteristics? = { null },
    ): Entering {
        val will = if (named != null || face.subtypes.any { it.name == "Aura" }) there(named) else null
        val types = will?.types ?: face.types
        val subtypes = will?.subtypes ?: face.subtypes
        val aura = CardType.Enchantment in types && subtypes.any { it.name == "Aura" }
        // cr 21, CR 303.4d, 301.5c, 301.6: one that's also a creature can't be attached, but for an Equipment with reconfigure; cr 30, CR 310.10:
        // nor any battle
        val creature = CardType.Creature in types
        val battle = CardType.Battle in types
        if (!aura) {
            if (named == null || battle) return Entering(true, null)
            val host = (named as? TargetRef.Object)?.id
            val hostChars = host?.let { act.view()[it]?.characteristics }
            val legal = host != null && host != id && act.state.obj(host)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true &&
                arcanum.engine.sba.StateBasedActions.equipsOrFortifies(subtypes, creature, will?.hasKeyword(Keyword.Reconfigure) ?: face.abilities.any { it is Keyword.Reconfigure }, hostChars) { face.abilities.any { a ->
                    (a as? arcanum.api.Ability.Static)?.mechanics.orEmpty().any { m ->
                        m is Mechanic.CanAttachTo && Evaluator(board, Context(controller, id)).matches(m.what, host)
                    }
                } } && face.abilities.all { a ->
                // dtk chunk 07: "can be attached only to ..."
                (a as? arcanum.api.Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.CanAttachOnlyTo>()
                    .all { Evaluator(board, Context(controller, id)).matches(it.what, host) }
            } && !arcanum.engine.sba.StateBasedActions.protectedFrom(act, named, id, board)
            return Entering(true, if (legal) named else null)
        }
        val enchant = face.abilities.filterIsInstance<Keyword.Enchant>().map { it.what }
        // one that is a creature only while it is unattached can be attached
        fun legal(host: TargetRef) = !battle && arcanum.engine.sba.StateBasedActions.canEnchant(act, id, controller, enchant, host, board) &&
            !(creature && (named != null || there(host)?.isType(CardType.Creature) != false))
        if (named != null) return if (legal(named)) Entering(true, named) else Entering(false, null)
        // vcube chunk 02: also cards of a zone its enchant ability names ("enchant creature card in a graveyard")
        val elsewhere = (arcanum.engine.sba.StateBasedActions.enchantedZones(enchant) - Zone.Battlefield)
            .flatMap { zone -> act.state.players.flatMap { act.state.zone(zone, it.id) }.distinct() }
        val objects = (act.state.phasedIn + elsewhere).filter { legal(TargetRef.Object(it)) }
        val players = act.state.players.map { it.id }.filter { legal(TargetRef.Player(it)) }
        if (!choose) return Entering(objects.isNotEmpty() || players.isNotEmpty(), null)
        val chosen = when {
            objects.isEmpty() && players.isEmpty() -> null
            players.isEmpty() -> act.chooseObjects(controller, id, objects, 1, 1, "Enchant").firstOrNull()?.let { TargetRef.Object(it) }
            objects.isEmpty() -> act.choosePlayer(controller, id, players)?.let { TargetRef.Player(it) }
            else -> act.chooseTargets(controller, id, Keyword.Enchant.SLOT, objects.map { TargetRef.Object(it) } + players.map { TargetRef.Player(it) }, 1, 1)
                .firstOrNull()
        }
        return Entering(chosen != null, chosen)
    }

    /** CR 303.4f–i, 303.4h, 301.5e, 301.6 for a planned move onto the battlefield: see [entering]. An Aura that doesn't enter stays in
     * its zone (null), from the Stack it goes to its owner's graveyard instead; a resolving Aura spell already names what it targeted. */
    private fun auraEntering(act: Act, m: PlannedMove): PlannedMove? {
        if (m.to != Zone.Battlefield) return m
        val o = act.state.obj(m.id) ?: return m
        // m15 chunk 04, CR 303.4i: named as its own host: what the effect attaches it to isn't there
        val undefined = m.attachTo == TargetRef.Object(m.id)
        if (o.zone == Zone.Stack && m.attachTo != null && !undefined) return m
        val face = enteringFace(act, o, m) ?: return if (undefined) m.copy(attachTo = null) else m
        val r = enteringOneOf(m.attachAmong, m.attachTo, act, m.controller ?: o.owner, m.id) { named -> enters(act, o, m, face, named) }
        if (r.enters) return if (r.host == m.attachTo) m else m.copy(attachTo = r.host)
        return if (o.zone == Zone.Stack) m.notEntering(Zone.Graveyard).copy(to = Zone.Graveyard, attachTo = null, controller = null) else null
    }

    /** [entering] for the card [o] that [m] moves with [face] up, attached to [named]. */
    private fun enters(act: Act, o: GameObject, m: PlannedMove, face: arcanum.api.FaceDefinition, named: TargetRef?, choose: Boolean = true): Entering {
        val player = m.controller ?: o.owner
        // cr 61, CR 303.4f, 614.12, 702.16c: what it may enchant, protection included, is judged of the Aura it will be there (a copy's colours, its controller)
        val board = EnteringBoard(act.board(), m.id, player) { entered(act, o, m)?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch)[id] } }
        return entering(act, m.id, player, face, named, board, choose = choose, there = { host -> entered(act, o, m)?.let { (scratch, id) ->
            scratch._objects[id] = scratch.objOrThrow(id).copy(attachedTo = host.takeIf { it != TargetRef.Object(m.id) })
            arcanum.engine.Engine.view(scratch)[id]?.characteristics } })
    }

    // m14 sweep
    /** [entering] ([enters], given what it is attached to) for what an effect attaches to [named], or to the several of [among]: its controller chooses one of
     * those it can be attached to (CR 301.5c, 303.4d); to none of them, it is as with one it can't be attached to (CR 301.5e, 303.4i). */
    private fun enteringOneOf(among: List<TargetRef>, named: TargetRef?, act: Act, controller: PlayerId, id: ObjectId, enters: (TargetRef?) -> Entering): Entering {
        if (among.size < 2) return enters(named)
        val legal = among.filter { host -> enters(host).let { it.enters && it.host == host } }
        return enters(when (legal.size) { 0 -> named; 1 -> legal.single(); else -> chooseHost(act, controller, id, legal, "Attach") })
    }

    /** The one of several [hosts], objects or players, that [chooser] has [attachment] attached to. */
    fun chooseHost(act: Act, chooser: PlayerId, attachment: ObjectId, hosts: List<TargetRef>, text: String): TargetRef? {
        val objects = hosts.mapNotNull { (it as? TargetRef.Object)?.id }
        val players = hosts.mapNotNull { (it as? TargetRef.Player)?.id }
        return when {
            players.isEmpty() -> act.chooseObjects(chooser, attachment, objects, 1, 1, text).firstOrNull()?.let { TargetRef.Object(it) }
            objects.isEmpty() -> act.choosePlayer(chooser, attachment, players)?.let { TargetRef.Player(it) }
            else -> act.chooseTargets(chooser, attachment, Keyword.Enchant.SLOT, hosts, 1, 1).firstOrNull()
        }
    }

    /** Whether the card [id], put onto the battlefield under [controller]'s control as it is, would stay in its zone: an Aura with nothing to enchant
     * (CR 303.4g), or a card an effect keeps from entering (CR 614.17d). */
    fun wouldNotEnter(act: Act, id: ObjectId, controller: PlayerId): Boolean {
        val o = act.state.obj(id)?.takeIf { it.zone != Zone.Battlefield && it.zone != Zone.Stack } ?: return false
        val m = PlannedMove(id, Zone.Battlefield, controller = controller)
        if (prohibited(m, enteringProhibitions(act)) { EnteringBoard(act.board(), id, controller) { entered(act, o, m)?.let { (scratch, there) -> arcanum.engine.Engine.view(scratch)[there] } } }) return true
        val face = enteringFace(act, o, m) ?: return false
        return !enters(act, o, m, face, named = null, choose = false).enters
    }

    /** mh3 sweep: entering as a copy, it is checked as it will exist (CR 614.12, 707.2): the copied object's own "enters with" replacements
     * (with the copy's exceptions) apply to it ("This creature enters with two +1/+1 counters on it"); cr 12: a copied "enter as a copy of"
     * too (CR 707.5, the 707.9e example), each copied object's once (CR 614.5). */
    private fun copiedOwn(act: Act, o: GameObject, m: PlannedMove): List<Replacement> {
        val (of, except) = m.copyOf ?: return emptyList()
        val face = enteringFace(act, o, m)?.let { arcanum.engine.view.Copiable.exceptions(it, except) } ?: return emptyList()
        return (ownEntering(face) + ownEnteringAsCopy(face)).mapIndexed { i, (r, text) ->
            Replacement(r, m.controller ?: o.owner, m.id, arcanum.engine.query.GrantedMemory.OF_A_COPY, null, own = false, key = "copy:${m.id}:$of:$i/${r.hashCode()}", text = text)
        }
    }

    // cr 33
    /** CR 614.12: the replacements of [o]'s entering by its own abilities that it hasn't got where it is now ("Cards in graveyards lose all abilities")
     * but will have on the battlefield it enters as [m] says ([there]). */
    private fun regained(act: Act, o: GameObject, m: PlannedMove, there: () -> Pair<arcanum.engine.view.View, ObjectId>?): List<Replacement> {
        if (m.to != Zone.Battlefield || m.faceDown || m.copyOf != null || backUp(o, m)) return emptyList()
        val face = o.definition.faces.getOrNull(o.face) ?: return emptyList()
        val has = act.view()[o.id]?.characteristics?.abilities ?: return emptyList()
        val lost = face.abilities.filter { a -> changesEntering(a) && has.none { it.ability == a } }.ifEmpty { return emptyList() }
        val rules = ownRules(face.copy(abilities = lost)).map { it.first }
        val (view, id) = there() ?: return emptyList()
        return rules.mapIndexed { i, r -> Replacement(r, m.controller ?: o.owner, m.id, Bindings.EMPTY, null, own = false, key = "regained:${m.id}:$i/${r.hashCode()}",
            text = arcanum.engine.decision.Texts.of(lost.first())) }.filter { hasThere(view, id, it) }
    }

    /** Keys of [grantedEntering]'s replacements. */
    private const val GRANTED = "granted:"

    /** cr 18: keys of an entering object's own conditional replacements judged for the player it enters under. */
    private const val REJUDGED = "under:"

    /** rna chunk 02: whether a static ability of an object where it works grants an ability that changes how its holder enters ("Nontoken
     * creatures you control have riot"): only then is an entering object worked out as it will exist ([grantedEntering]). */
    private fun grantsEntering(view: arcanum.engine.view.View): Boolean = view.objects.values.any { ov ->
        ov.characteristics?.abilities.orEmpty().any { instance ->
            val static = instance.ability as? arcanum.api.Ability.Static
            static != null && (ov.zone == Zone.Battlefield || ov.zone == Zone.Command || static.functionsIn?.contains(ov.zone) == true) &&
                givenEntering(static.mechanics)
        }
    }

    // cr 56
    /** CR 614.12: whether an ability of the object [m] moves, as it enters (the copy it enters as, what it has gained where it is), may give that object an
     * ability that changes how it enters ("Creatures you control have riot." on a creature). */
    private fun grantsItself(act: Act, m: PlannedMove): Boolean {
        if (m.to != Zone.Battlefield || m.faceDown) return false
        val face = act.state.obj(m.id)?.let { enteringFace(act, it, m) }?.let { f -> m.copyOf?.let { (_, except) -> arcanum.engine.view.Copiable.exceptions(f, except) } ?: f }
        return grantsEntering(face?.abilities.orEmpty()) || m.copyOf == null && grantsEntering(act.view()[m.id]?.characteristics?.abilities.orEmpty().map { it.ability })
    }

    /** cr 56: whether one of [abilities] gives an ability that changes how its holder enters. */
    private fun grantsEntering(abilities: List<arcanum.api.Ability>): Boolean = abilities.any { it is arcanum.api.Ability.Static && givenEntering(it.mechanics) }

    /** cr 41: whether [mechanics], what an effect makes of an object as it enters, give it an ability that changes how it enters. */
    private fun givenEntering(mechanics: List<Mechanic>): Boolean = mechanics.any { m -> m is Mechanic.GainAbilities && m.abilities.any(::changesEntering) }

    private fun changesEntering(ability: arcanum.api.Ability): Boolean = when (ability) {
        is Keyword -> arcanum.api.KeywordExpansions.expand(ability).orEmpty().any(::changesEntering)
        is arcanum.api.Ability.Static -> ability.mechanics.any { it is Mechanic.Replacement && selfEntering(it.event) }
        else -> false
    }

    /**
     * rna chunk 02: entering, it is checked as it will exist (CR 614.12): the replacements of its entering that other objects' static
     * abilities would grant it on the battlefield apply too ("Nontoken creatures you control have riot": a second riot on a creature with
     * its own, each working separately, CR 702.136b). Its own ones are candidates already: they work wherever it is (CR 113.6h), and so
     * are those it has now from an effect or ability that also gives them to the permanent it becomes (a spell that gained riot, CR
     * 400.7d). Worked out on a copy of the game with it moved there under the player, face down, transformed or as the copy the move says
     * by now. [hadToo]: also those it has now, where they aren't candidates as they are.
     */
    private fun grantedEntering(act: Act, m: PlannedMove, there: arcanum.engine.view.View, id: ObjectId, hadToo: Boolean): List<Replacement> {
        val had = if (hadToo) emptySet() else act.view().game.rules.filter { it.source == m.id }.mapNotNull { it.origin?.key }.toSet()
        return grantedThere(there, id, m.id).filter { it.origin !in had }
    }

    /** The replacements of its own entering that other objects' abilities or effects give [id] on the battlefield it is on in [there], as those
     * of [entering], the object that is entering. */
    private fun grantedThere(there: arcanum.engine.view.View, id: ObjectId, entering: ObjectId): List<Replacement> = there.game.rules.mapNotNull { applied ->
        val r = applied.mechanic as? Mechanic.Replacement ?: return@mapNotNull null
        if (applied.source != id || !given(applied.origin) || !selfEntering(r.event) || r.instead != null ||
            r.modify.any { it is Modification.EntersAsCopy }) return@mapNotNull null
        Replacement(r, applied.controller, entering, applied.names, null, own = false, key = "$GRANTED$entering:${applied.origin?.key}/${r.hashCode()}",
            origin = applied.origin?.key, text = arcanum.engine.decision.Texts.of(null, applied.origin, there[id]?.characteristics))
    }

    private fun given(origin: arcanum.engine.view.AbilityOrigin?): Boolean =
        origin?.root.let { it is arcanum.engine.view.AbilityOrigin.FromAbility || it is arcanum.engine.view.AbilityOrigin.FromEffect }

    /** reaudit cr 10, CR 614.12: whether a continuous effect in force, or an ability of the object entering ([definition]), can take away an ability that
     * changes how its holder enters: only then is an entering object with one worked out as it will exist. A spell's or ability's effect on
     * objects affects only those it found (CR 611.2c). cr 41: or [entersAs], what the instruction says it is ("and it loses all other abilities"). */
    private fun stripsEntering(act: Act, definition: arcanum.api.CardDefinition, entersAs: List<Mechanic> = emptyList()): Boolean {
        val entering by lazy { definition.faces.flatMap { it.abilities }.filterIsInstance<Keyword>().filter(::changesEntering).map { it.kind }.toSet() }
        fun strips(m: Mechanic): Boolean = when (m) {
            is Mechanic.LoseAbilities -> m.keyword == null || m.keyword in entering
            is Mechanic.CantHaveAbility -> m.keyword in entering
            // CR 305.7
            is Mechanic.SetTypes -> m.replaceSubtypes && m.addSubtypes.any { it !is arcanum.api.SubtypeRef.Literal || it.subtype in arcanum.engine.view.Subtypes.basicLandTypes }
            else -> false
        }
        fun strips(a: arcanum.api.Ability) = a is arcanum.api.Ability.Static && a.mechanics.any(::strips)
        return act.view().objects.values.any { ov -> ov.characteristics?.abilities.orEmpty().any { inst -> strips(inst.ability) &&
                (ov.zone == Zone.Battlefield || ov.zone == Zone.Command || (inst.ability as arcanum.api.Ability.Static).functionsIn?.contains(ov.zone) == true) } } ||
            act.state.effects.values.any { it.locked == null && it.mechanics.any(::strips) } || definition.faces.any { f -> f.abilities.any(::strips) } ||
            entersAs.any(::strips)
    }

    /** Whether [id], on the battlefield in [there], has the ability of its own that [r] comes from. */
    private fun hasThere(there: arcanum.engine.view.View, id: ObjectId, r: Replacement): Boolean = there[id]?.characteristics?.abilities.orEmpty().any { a ->
        if (r.origin != null) a.origin.key == r.origin
        else !given(a.origin) && (a.ability as? arcanum.api.Ability.Static)?.let { r.mechanic in ruled(it) } == true
    }

    /** cr 32: [o], a meld card's permanent, with [other], the other card of its pair, merged under it (CR 713.6). */
    private fun melded(o: GameObject, other: GameObject): GameObject = arcanum.engine.state.ObjectStatus.Merged(o.mergedAbove, o.mergedBelow +
        arcanum.engine.state.MergedPart(other.id as ObjectId.Card, other.owner, other.definition, 0, other.token, other.copyOfCard)).let { o.withStatus(it.key, it) }

    /** CR 709.5d: [after], the permanent [before] becomes: a Room enters with the half cast as a spell unlocked. */
    private fun castHalfUnlocked(before: GameObject, after: GameObject): GameObject =
        if (before.zone != Zone.Stack || !arcanum.engine.room.Rooms.isRoom(before.definition)) after
        else after.copy(marks = after.marks + arcanum.api.ObjectMark.Unlocked(arcanum.engine.room.Rooms.door(before.face)))

    /** A copy of the game with [o] moved onto the battlefield as [m] says by now: under the player, face down, transformed, as the copy it
     * enters as or as what the instruction says it is, tapped, with its counters and what was chosen for it; with the id it has there. */
    private fun entered(act: Act, o: GameObject, m: PlannedMove): Pair<arcanum.engine.state.GameState, ObjectId>? {
        val next = (m.id as? ObjectId.Card)?.next() ?: return null
        val scratch = act.state.deepCopy()
        // cr 41, CR 613.7n: the effects that say what it is come after its own abilities, as [commitMoves] makes them; those giving it abilities under
        // ids of their own here, so that a replacement they give it keeps its key when it is worked out again
        val stamp = scratch.nextTimestamp()
        var effectStamp = stamp
        fun effect(made: (Long) -> EffectObject) = scratch.apply(Change.EffectAdded(made(++effectStamp)))
        m.copyOf?.let { (of, except) ->
            effect { ts -> lockedEffect("E$ts", listOf(Mechanic.CopyOf(Objects.Bound(COPIED), except)), next, m.controller, ts,
                act, Bindings.EMPTY.with(COPIED, NamedValue.Objects(listOf(of))), copied = arcanum.engine.view.Copiable(scratch).forCopyEffect(of)) }
        }
        if (m.form.isNotEmpty()) effect { ts -> formEffect("E$ts", m.form, next, m.controller, ts, act) }
        if (m.abilities.isNotEmpty()) effect { ts -> lockedEffect("enters:abilities", listOf(Mechanic.GainAbilities(m.abilities)), next, m.controller, ts, act) }
        if (m.entersAs.isNotEmpty()) effect { ts -> lockedEffect("enters:as", m.entersAs, next, m.controller, ts, act) }
        val zc = Changes.move(scratch, listOf(m.id), Zone.Battlefield, controller = m.defaultController ?: m.controller, tapped = m.tapped, faceDown = m.faceDown,
            meanings = m.meanings, counters = (m.counters + m.countersBy.map { it.first to it.second }).filter { it.second > 0 })
        val moved = zc.moves.single().let { mv ->
            var after = mv.after.copy(timestamp = stamp)
            if (m.defaultController != null && m.controller != null) after = after.copy(controlSince = act.state.turn.controlStarts(m.controller))
            if (m.memory.values.isNotEmpty()) after = after.copy(linked = m.memory)
            if (m.faceDown) m.faceDownAs?.let { face -> after = arcanum.engine.state.ObjectStatus.FaceDownAs(face).let { after.withStatus(it.key, it) } }
            if (m.faceDownMarks.isNotEmpty()) after = after.copy(marks = after.marks + m.faceDownMarks)
            if (backUp(o, m)) after = after.copy(face = 1)
            after = castHalfUnlocked(o, after)
            m.meldingWith?.let { act.state.obj(it) }?.let { after = melded(after, it) }
            mv.copy(after = after)
        }
        scratch.apply(Change.ZoneChange(listOf(moved)))
        return scratch to moved.after.id
    }

    // cr 24
    /** An ability in force saying that cards ("Creature cards in graveyards and libraries") can't enter the battlefield (CR 614.17d): which ones, for whom. */
    private class EnteringProhibition(val cards: Objects, val context: Context)

    private fun enteringProhibitions(act: Act): List<EnteringProhibition> = act.view().objects.values.filter { it.obj?.phasedOut != true }.flatMap { ov ->
        ov.characteristics?.abilities.orEmpty().mapNotNull { inst ->
            val a = inst.ability as? arcanum.api.Ability.Static ?: return@mapNotNull null
            val cards = (a.affects as? arcanum.api.Affected.Objects)?.objects ?: return@mapNotNull null
            if (Mechanic.CantEnterBattlefield !in a.mechanics || ov.zone !in (a.functionsIn ?: setOf(Zone.Battlefield))) return@mapNotNull null
            val context = Context(you = ov.controller ?: ov.owner, self = ov.id, names = arcanum.engine.query.GrantedMemory.names(act.state, ov.id, inst.origin))
            if (a.condition?.let { Evaluator(act.board(), context).holds(it) } == false) null else EnteringProhibition(cards, context)
        }
    }

    /** cr 24, CR 614.17d: whether one of [prohibitions] keeps the object [m] moves from entering the battlefield: the card where it is, with the
     * characteristics it would have there ([entering]). */
    private fun prohibited(m: PlannedMove, prohibitions: List<EnteringProhibition>, entering: (PlannedMove) -> arcanum.engine.query.Board): Boolean =
        prohibitions.isNotEmpty() && prohibited(m.id, prohibitions, entering(m))

    // cr 58
    /** Whether an effect keeps the land [card] from entering the battlefield as [player] plays it with its [face] up ("Permanent cards in graveyards can't
     * enter the battlefield"), judged as the permanent it would be there (CR 614.17d): playing it is putting it onto the battlefield, so it can't be played
     * (CR 101.2, 116.2a). */
    fun cantEnterAsPlayed(snap: arcanum.engine.casting.Snapshot, player: PlayerId, card: ObjectId, face: Int): Boolean {
        if (snap.view.objects.values.none { ov -> ov.characteristics?.abilities.orEmpty().any {
                (it.ability as? arcanum.api.Ability.Static)?.mechanics?.contains(Mechanic.CantEnterBattlefield) == true } }) return false
        val act = Act(arcanum.engine.change.Recorder(snap.state.deepCopy(), snap.view, snap.prefs), Asker.NONE)
        arcanum.engine.casting.Casting.faceUpToPlay(act.recorder, card, face)
        val o = act.state.obj(card) ?: return false
        return prohibited(PlannedMove(card, Zone.Battlefield, controller = player, meanings = listOf(Meaning.PlayedLand)), enteringProhibitions(act)) { m ->
            EnteringBoard(act.board(), m.id, player) { entered(act, o, m)?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch)[id] } } }
    }

    /** The same of [id], a card or a token ([prepareTokens]), as [board] shows it entering. */
    private fun prohibited(id: ObjectId, prohibitions: List<EnteringProhibition>, board: arcanum.engine.query.Board): Boolean = prohibitions.any { p ->
        val e = Evaluator(board, p.context)
        when (val cards = p.cards) {
            is Objects.Each -> e.matches(cards.filter, id)
            else -> id in e.objects(cards)
        }
    }

    /** cr 41: what of [m] decides what the object will be on the battlefield ([entered]), what has modified how it enters so far included (CR 614.12). */
    private fun shape(m: PlannedMove): List<Any?> = listOf(m.controller, m.tapped, m.counters, m.countersBy, m.faceDown, m.faceDownAs, m.faceDownMarks, m.transformed, m.meldingWith,
        m.copyOf, m.form, m.abilities, m.entersAs, m.memory)

    /** aer: [o] put onto the battlefield by [m], already there under the id it will have, and a board with it as it will exist (CR 614.12). */
    private fun onceEntered(act: Act, o: GameObject, m: PlannedMove): Pair<GameObject, arcanum.engine.query.Board> {
        val player = m.controller ?: o.owner
        val there = o.copy(id = (m.id as ObjectId.Card).next(), zone = Zone.Battlefield, controller = player, counters = emptyList(),
            tapped = m.tapped, faceDown = m.faceDown)
        return there to EnteringBoard(ProposedBoard(act.board(), mapOf(there.id to there)), there.id, player) {
            entered(act, o, m)?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch)[id] }
        }
    }

    /** mh3 sweep: [face]'s own replacements of its entering the battlefield (CR 614.1c, 614.12), other than copy effects, each with the text players
     * read for it. */
    private fun ownEntering(face: arcanum.api.FaceDefinition): List<Pair<Mechanic.Replacement, String?>> =
        ownReplacements(face).filter { (r, _) -> r.modify.none { mod -> mod is Modification.EntersAsCopy } }

    // cr 12
    /** [face]'s own "enter as a copy of" (CR 614.1c, 707.5). */
    private fun ownEnteringAsCopy(face: arcanum.api.FaceDefinition): List<Pair<Mechanic.Replacement, String?>> =
        ownReplacements(face).filter { (r, _) -> r.modify.any { mod -> mod is Modification.EntersAsCopy } }

    private fun ownReplacements(face: arcanum.api.FaceDefinition): List<Pair<Mechanic.Replacement, String?>> =
        ownRules(face).filter { (r, _) -> r.instead == null }

    private fun ownRules(face: arcanum.api.FaceDefinition): List<Pair<Mechanic.Replacement, String?>> =
        // cr 03: a keyword's too (tribute, CR 702.104a: a copy has it as it enters, CR 614.12, 707.2)
        face.abilities.flatMap { a -> (if (a is Keyword) arcanum.api.KeywordExpansions.expand(a).orEmpty() else listOf(a))
            .filterIsInstance<arcanum.api.Ability.Static>().flatMap { ruled(it) }.filter { selfEntering(it.event) }
            .map { it to arcanum.engine.decision.Texts.of(a) } }

    /** cr 18: the replacements of [static], each applying only while the ability's own condition holds (bloodthirst: "If an opponent was dealt damage
     * this turn", CR 702.54a; "enters tapped unless …"): judged as the event would happen (CR 614.12). */
    private fun ruled(static: arcanum.api.Ability.Static): List<Mechanic.Replacement> = static.mechanics.filterIsInstance<Mechanic.Replacement>().map { r ->
        val condition = static.condition ?: return@map r
        r.copy(condition = r.condition?.let { arcanum.api.Condition.And(listOf(condition, it)) } ?: condition)
    }

    private fun selfEntering(event: arcanum.api.EventPattern) =
        event is arcanum.api.EventPattern.ZoneChange && event.objects == arcanum.api.ObjectFilter.Is(Objects.Self) && event.to == Zone.Battlefield

    /** Names a regeneration shield keeps its creature under (D26). */
    const val REGENERATED = "\$regenerated"

    fun isRegeneration(r: Replacement): Boolean = r.names[REGENERATED] != null

    private fun modifyMove(act: Act, m: PlannedMove, r: Replacement, linked: MutableList<WaitingTrigger>,
                           seen: ((PlannedMove) -> arcanum.engine.query.Board)? = null): PlannedMove? {
        var move = m
        // spm: the entering permanent's own replacements read the names its spell's keyword costs made ("the returned creature")
        val names = if (m.memory.values.isEmpty() || r.source != m.id) r.names else Bindings(m.memory.values + r.names.values)
        // fdn chunk 11b: "enters with a counter for each creature of the chosen type": the type was chosen as it enters, its memory is on the move
        // afr chunk 03: the event's object is the object moving ("for each mana from a Treasure spent to cast them", CR 614.1c, 106.3)
        val e = Evaluator(act.board(), Context(you = r.controller, self = r.source ?: m.id, names = names,
            enteringMemory = m.memory.takeIf { r.source == m.id && it.values.isNotEmpty() },
            event = arcanum.engine.state.TriggerEvent(objects = listOf(arcanum.engine.state.RoleObjects(arcanum.api.EventRole.After, listOf(m.id))))))
        for (mod in r.mechanic.modify) {
            move = when (mod) {
                Modification.Skip -> return null
                is Modification.ChangeDestination -> move.notEntering(mod.to.zone).copy(
                    to = mod.to.zone,
                    position = mod.to.libraryPosition?.let { libraryPosition(it) },
                    tapped = move.tapped || mod.to.tapped, faceDown = mod.to.faceDown, transformed = mod.to.transformed,
                    reveal = mod.reveal,
                    // ecl: "exile that card with a dream counter on it" (CR 122.1)
                    // ori sweep: not those it would have entered the battlefield with, which it doesn't (CR 614.1c, 614.6)
                    counters = move.counters.takeIf { move.to != Zone.Battlefield || mod.to.zone == Zone.Battlefield }.orEmpty() + mod.to.counters.map { it.kind to e.value(it.amount) },
                    // mid chunk 10: "exile it instead" linked to "cards exiled with Gisa" (CR 607.2a)
                    rememberedBy = move.rememberedBy + listOfNotNull(mod.remember?.let { key -> r.source?.let { it to arcanum.engine.query.GrantedMemory.ownKey(r.names, key) } }),
                ).let { there -> mod.to.controller?.let { e.players(it).firstOrNull() }?.let { there.under(it) } ?: there }
                // CR 616.1e, 616.1f: "enters tapped" and "enters untapped" both apply, in the order the affected object's controller
                // chose; the last one applied decides
                Modification.EntersTapped -> if (move.to == Zone.Battlefield) move.copy(tapped = true) else move
                is Modification.EntersWithCounters -> if (move.to == Zone.Battlefield && entersAs(act, move, mod.ifEntersAs, r.controller))
                    // cr 58, CR 614.12: counted for the permanent as it will exist ("for each other creature you control that shares a creature type with it")
                    move.copy(counters = move.counters + (mod.kind to (seen?.let { Evaluator(it(move), e.ctx) } ?: e).value(mod.amount))) else move
                // rna chunk 06b: "enters under the control of an opponent of your choice": a player an "as enters" choice of this replacement chose
                // just before, kept on the move's memory (CR 614.12a)
                is Modification.EntersUnderControlOf -> (if (move.memory == m.memory) e else e.with(e.ctx.copy(enteringMemory = move.memory)))
                    .players(mod.players).firstOrNull()?.let { move.under(it) } ?: move
                is Modification.EntersWithAbilities -> move.copy(abilities = move.abilities + mod.abilities)
                // gtc chunk 12: "enters … as a Mutant in addition to its other types" (CR 614.12)
                is Modification.EntersAs -> if (move.to == Zone.Battlefield) move.copy(entersAs = move.entersAs + mod.mechanics) else move
                is Modification.EntersAsCopy -> {
                    // khm fixes: "they enter as copies of the chosen creature" after it has left: as it last existed (CR 608.2h, 707.2)
                    val gone = (mod.of as? arcanum.api.ObjectFilter.Is)?.let { e.objects(it.objects) }.orEmpty()
                        .filter { act.state.obj(it) == null && arcanum.engine.query.Lki.move(act.state, it) != null }
                    val options = (e.each(mod.of) + gone).distinct().filter { it != move.id }
                    val chooser = r.controller
                    val chosen = act.chooseObjects(chooser, move.id, options, if (mod.optional) 0 else 1, 1, "Enter as a copy of")
                    chosen.firstOrNull()?.let { of ->
                        // spm: "When you do, exile that card": the linked trigger knows the object copied (CR 603.12)
                        val bind = mod.bind
                        val then = r.mechanic.whenApplied
                        val trigger = if (bind == null || then == null) null else WaitingTrigger(controller = r.controller,
                            ability = Replacements.whenApplied(r, then), origin = null, source = r.source,
                            names = r.names.with(bind, NamedValue.Objects(listOf(of))))
                        asCopy(act, move, of, mod, e, r.controller).copy(copyTrigger = trigger)
                    } ?: move
                }
                is Modification.AsEnters -> Steps.asEnters(act, r, move, mod.steps, seen) ?: return null
                // fra: "enters prepared" (CR 723.3a)
                // otj: a resolving spell exiled instead "becomes plotted" there (CR 702.170c): wherever the mark can live
                is Modification.EntersMarked -> if (move.to !in arcanum.api.MarkRules.of(mod.mark).zones) move
                    else mod.ifPut?.let { move.copy(marksIfPut = move.marksIfPut + Triple(mod.mark, it, r.controller)) } ?: move.copy(marks = move.marks + mod.mark)
                // Amounts, recipients and extra tokens don't apply to a zone change.
                is Modification.MultiplyAmount, is Modification.DivideAmount, is Modification.AddAmount, is Modification.ChangeRecipient,
                is Modification.AlsoCreate, is Modification.CreateInstead, is Modification.CreateInsteadChosen, Modification.HealsOtherDamage,
                is Modification.RaiseAmountTo, is Modification.ProducesInstead, is Modification.ReduceLifeTo -> move
                // fin: "Lands you control enter untapped" (CR 614.1d), in the chosen order with "enters tapped" (CR 616.1e)
                Modification.EntersUntapped -> if (move.to == Zone.Battlefield) move.copy(tapped = false) else move
                // trk: "instead it enters tapped and attacking": its controller chooses what it attacks as it enters (CR 508.4)
                Modification.EntersAttacking -> if (move.to != Zone.Battlefield || move.attacking != null || arcanum.engine.combat.Combat.toEnter(act.state) == null) move
                    else move.copy(attacking = arcanum.engine.resolution.Effects.chosenAttackTarget(act, move.controller ?: act.controllerOf(move.id)
                        ?: act.state.obj(move.id)!!.owner, r.source))
                // fin: transforming and coin flips aren't zone changes
                is Modification.AsTransforms, is Modification.AsTurnedFaceUp, Modification.WinFlips, Modification.RollExtraIgnoreLowest,
                is Modification.SearchTopCards -> move
            }
        }
        return move
    }

    /** mid chunk 10: [keeper] keeps [moved] as card memory under [key], added to what it kept (CR 607.2a); nothing when either is gone. */
    private fun remember(act: Act, keeper: ObjectId, key: String, moved: ObjectId) {
        val o = act.state.obj(keeper) ?: return
        val before = o.linked[key]
        val after = arcanum.engine.state.NamedValue.Objects(((before as? arcanum.engine.state.NamedValue.Objects)?.ids.orEmpty() + moved).distinct())
        if (after != before) act.record(Change.Memory(keeper, key, before, after))
    }

    fun libraryPosition(position: Int): Changes.Position = when {
        position < 0 -> Changes.Position.Bottom
        position == 0 -> Changes.Position.Top
        else -> Changes.Position.At(position)
    }

    /** Runs a replacement's "instead" instructions with the replaced event's objects (CR 614.1a). */
    fun runInstead(act: Act, r: Replacement, instance: TriggerEvent) = doInstead(act, r) { cause ->
        listOf(Scope(act, cause, r.names, instance)).onEach { Steps.run(it, r.mechanic.instead!!.steps) }
    }

    /** Runs what [r] does instead: [run], which returns the scopes it used. */
    private fun doInstead(act: Act, r: Replacement, run: (Cause) -> List<Scope>) {
        val cause = Cause(r.controller, r.source, key = "instead:${act.state.nextTimestamp()}", says = Replacements.says(r, r.mechanic.instead?.steps.orEmpty()))
        // CR 614.5: it doesn't apply again to the events its own instructions make
        val added = act.replacing.add(r.key)
        try {
            val scopes = run(cause)
            // hob: what the spell's own replacement named is the spell's to read afterwards
            if (r.own) scopes.flatMap { it.names.values.entries }.filter { (name, value) -> r.names.values[name] != value }.groupBy({ it.key }, { it.value })
                .forEach { (name, values) -> Steps.group(values)?.let { act.ownInsteadBinds[name] = it } }
        } finally {
            if (added) act.replacing.remove(r.key)
        }
    }

    /** ogw chunk 02: a replacement [r] whose "instead" goes on with the moving object itself: [to] where, what its instructions call it there ([name]) and the
     * [rest] of them, for the [moves] of an event it changed (each object with its part of the event). */
    internal class GoesOn(val r: Replacement, val to: Modification.ChangeDestination, val name: String?, val rest: List<arcanum.api.Step>) {
        val moves = mutableListOf<Pair<ObjectId, TriggerEvent>>()
    }

    /** ogw chunk 02: [r]'s [GoesOn] for the moving object [id] ("instead exile that card and create …", "reveal it and shuffle it into its owner's library
     * instead"); null when it does anything else first, or leaves the object in its zone. */
    private fun goesOn(act: Act, r: Replacement, id: ObjectId): GoesOn? {
        val steps = r.mechanic.instead?.steps ?: return null
        val effects = steps.map { (it as? arcanum.api.Step.Do)?.effect }
        fun itself(objects: Objects) = objects == Objects.EventObject(arcanum.api.EventRole.Before) || objects == Objects.Self && r.source == id
        val reveals = effects.takeWhile { it is arcanum.api.Effect.Reveal && it.bind == null && itself(it.objects) }.size
        val move = effects.getOrNull(reveals) as? arcanum.api.Effect.Move ?: return null
        if (!itself(move.objects) || move != arcanum.api.Effect.Move(move.objects, move.to, postBind = move.postBind)) return null
        if (move.to.zone == Zone.Battlefield || move.to.zone == act.obj(id)?.zone) return null
        return GoesOn(r, Modification.ChangeDestination(move.to, reveal = reveals > 0), move.postBind, steps.drop(reveals + 1))
    }

    /** ogw chunk 02: once the event has happened, the rest of what [on]'s replacement does instead, for all the objects whose move it changed ([result]) at once:
     * the tokens created for each of them are one event (CR 614.6, 608.2f). */
    private fun goOn(act: Act, on: GoesOn, result: Moved) {
        if (on.moves.isEmpty()) return
        doInstead(act, on.r) { cause ->
            on.moves.map { (id, instance) -> Scope(act, cause, on.r.names, instance).apply { bind(on.name, result.named(listOf(id))) } }
                .also { Steps.runTogether(Scope(act, cause, on.r.names, null), it, on.rest) }
        }
    }

    /** Makes one zone-change event of [moves] (stamped in order, D34), with what everyone saw of each object. */
    private fun commitMoves(act: Act, cause: Cause?, planned: List<PlannedMove>, linked: MutableList<WaitingTrigger>,
        arranged: Map<PlayerId, List<ObjectId>> = emptyMap()): Moved {
        if (planned.isEmpty()) return Moved(emptyMap(), emptyMap())
        // The counters each permanent enters with, after the replacements on counters being put (CR 122.6)
        val others = mutableMapOf<ObjectId, List<arcanum.engine.change.CountersPutBy>>()
        val moves = planned.map { m -> if (m.to != Zone.Battlefield) m else {
            val put = enteringCounters(act, cause, m, linked)
            others[m.id] = put.others
            m.copy(counters = put.all, countersBy = emptyList(), marks = m.marks + put.marks(m.marksIfPut, m.controller ?: act.state.objOrThrow(m.id).owner), marksIfPut = emptyList())
        } }
        // CR 310.9a, 310.12a: as a battle enters, its controller chooses its protector
        val protectors = moves.mapNotNull { m -> enteringFace(act, act.state.objOrThrow(m.id), m)?.takeIf { CardType.Battle in it.types }?.let { face ->
            arcanum.engine.combat.Battles.protectorAsEnters(act, m.id, m.controller ?: act.state.objOrThrow(m.id).owner, face.subtypes)?.let { m.id to it }
        } }.toMap()
        // reaudit cr 10, CR 613.7m: objects moving together are timestamped in APNAP order of their controllers (owners elsewhere than on the
        // battlefield and the Stack), one player's in the order given (D34); CR 613.7n: the effects that say what one is come after its own abilities
        val order = act.state.apnap()
        val first = act.state.nextTimestamp()
        val stamps = moves.sortedBy { m -> order.indexOf(m.controller?.takeIf { m.to == Zone.Battlefield || m.to == Zone.Stack } ?: act.state.objOrThrow(m.id).owner)
            .let { if (it < 0) order.size else it } }.mapIndexed { i, m -> m.id to first + i }.toMap()
        // bfz, CR 406.4: cards exiled face down together are one pile
        val pile = arcanum.engine.state.ObjectStatus.FaceDownPile(first).takeIf { moves.count { m -> m.to == Zone.Exile && m.faceDown } > 1 }
        var effectStamp = first + moves.size
        val effects = mutableListOf<EffectId>()
        fun effect(made: (Long) -> EffectObject) = made(effectStamp++).let { effects += it.id; act.record(Change.EffectAdded(it)) }
        val scratch = act.state.deepCopy()
        val all = mutableListOf<Move>()
        // Copy effects and extra abilities exist as the object enters (CR 614.12, 707.4), so its own enters triggers see them.
        moves.forEach { m ->
            val next = (m.id as ObjectId.Card).next()
            m.copiesUnder.forEach { (of, except, lasting) ->
                effect { ts -> lockedEffect("E$ts", listOf(Mechanic.CopyOf(Objects.Bound(COPIED), except)), next, m.controller, ts, act,
                    Bindings.EMPTY.with(COPIED, NamedValue.Objects(listOf(of))),
                    copied = arcanum.engine.view.Copiable(act.state).forCopyEffect(of), duration = lasting ?: Duration.Indefinitely) }
            }
            m.copyOf?.let { (of, except) ->
                effect { ts -> lockedEffect("E$ts", listOf(Mechanic.CopyOf(Objects.Bound(COPIED), except)), next, m.controller, ts, act,
                    Bindings.EMPTY.with(COPIED, NamedValue.Objects(listOf(of))),
                    // CR 707.2, 731.2a: a merged permanent's copiable values include every component's abilities
                    copied = arcanum.engine.view.Copiable(act.state).forCopyEffect(of), duration = m.copyDuration ?: Duration.Indefinitely) }
            }
            // reaudit cr 10, CR 613.2a: "As ~ enters, it becomes …" with a power and toughness is a copiable effect
            if (m.form.isNotEmpty() && m.to == Zone.Battlefield) effect { ts -> formEffect("E$ts", m.form, next, m.controller, ts, act) }
            if (m.abilities.isNotEmpty()) effect { ts ->
                lockedEffect("E$ts", listOf(Mechanic.GainAbilities(m.abilities)), next, m.controller, ts, act)
            }
            // dsk gaps: "It's an enchantment." of the instruction that puts it there applies as it enters (CR 611.2e)
            if (m.entersAs.isNotEmpty() && m.to == Zone.Battlefield) effect { ts ->
                lockedEffect("E$ts", m.entersAs, next, m.controller, ts, act)
            }
        }
        val snapshots = moves.associate { it.id to act.snapshot(it.id) }
        // cr 32, CR 701.42a, 713.6: the other card of a meld pair becomes part of the permanent as it enters: it is out of exile by then
        val partners = moves.filter { it.to == Zone.Battlefield }.mapNotNull { m -> m.meldingWith?.let { act.state.obj(it) } }.associateBy { it.id }
        partners.values.forEach { o ->
            val gone = Change.Removed(listOf(Placed(o, act.state.positionOf(o.id))), listOf(Meaning.Merged))
            act.record(gone)
            scratch.apply(gone)
        }
        moves.forEach { m ->
            val before = scratch.objOrThrow(m.id)
            val toBattlefield = m.to == Zone.Battlefield
            val zc = Changes.move(
                scratch, listOf(m.id), m.to, position = m.position ?: if (m.to == Zone.Library) Changes.Position.Top else Changes.Position.Bottom,
                controller = m.defaultController ?: m.controller, tapped = m.tapped && toBattlefield, meanings = m.meanings,
                // jou fixes, CR 121.8: a card drawn while a spell is being cast or an ability activated is kept face down
                faceDown = m.faceDown || act.underway > 0 && m.to == Zone.Hand && Meaning.Drew in m.meanings,
                counters = if (toBattlefield || m.to == Zone.Exile) m.counters.filter { it.second > 0 } else emptyList(),
            )
            val moved = zc.moves.single().let { mv ->
                var after = mv.after
                // cr 48, CR 608.3a, 110.2b: a spell another player gained control of enters under that player's control, whoever controls it by default
                if (toBattlefield && m.defaultController != null && m.controller != null) after = after.copy(controlSince = act.state.turn.controlStarts(m.controller))
                if (m.memory.values.isNotEmpty()) after = after.copy(linked = m.memory)
                protectors[m.id]?.let { if (toBattlefield) after = after.withStatus(arcanum.engine.state.ObjectStatus.Protector(it).key, arcanum.engine.state.ObjectStatus.Protector(it)) }
                // m19: face down with the characteristics the instruction listed, as it enters (CR 708.2)
                m.faceDownAs?.takeIf { toBattlefield && m.faceDown }?.let { face ->
                    after = arcanum.engine.state.ObjectStatus.FaceDownAs(face).let { after.withStatus(it.key, it) }
                }
                if (m.faceDownMarks.isNotEmpty()) after = after.copy(marks = after.marks + m.faceDownMarks)
                // bng chunk 03, CR 603.4, 614.12, 702.104b: a mark that only conditions read ("tribute paid") is there as it enters, so "if tribute wasn't
                // paid" is false as its enters trigger would trigger
                if (toBattlefield) after = after.copy(marks = (after.marks + m.marks.filterIsInstance<arcanum.api.ObjectMark.Named>()).distinct())
                if (toBattlefield && m.attachTo != null) after = after.copy(attachedTo = m.attachTo)
                if (toBattlefield && backUp(before, m)) after = after.copy(face = 1)
                if (toBattlefield) partners[m.meldingWith]?.let { after = melded(after, it) }
                if (toBattlefield) after = castHalfUnlocked(before, after)
                if (!toBattlefield && m.to != Zone.Stack) after = after.copy(controller = null)
                // snc fixes: who controlled the spell or ability that exiled it ("if it was exiled by an ability you controlled", CR 113.8)
                val exiledBy = if (m.to == Zone.Exile && cause != null) exiledBy(scratch, cause) else null
                exiledBy?.let { after = after.withStatus(it.key, it) }
                if (m.to == Zone.Exile && m.faceDown) pile?.let { after = after.withStatus(it.key, it) }
                // Marks it gets as it goes elsewhere than the battlefield (foretold: exiled face down, CR 702.143a)
                val marks = m.marks.filterNot(::manifests)
                if (!toBattlefield && marks.isNotEmpty()) {
                    after = after.copy(marks = (after.marks + marks).distinct())
                    marks.forEach { mark -> gained(act, m.id, mark, emptyList())?.let { record ->
                        after = after.withStatus(arcanum.engine.state.ObjectStatus.MarksGained(emptyList()).key, after.gaining(record)) } }
                }
                val stamp = stamps.getValue(m.id)
                after = after.copy(timestamp = stamp, counters = after.counters.map { it.copy(timestamp = stamp) })
                mv.copy(after = after, seen = snapshots[m.id], countersBy = others[m.id].orEmpty(), parts = mv.parts.map { p ->
                    // cr 50, CR 731.3c, d, 713.8d: with the counters the permanent's own card is exiled with, each component a card of its own
                    p.copy(obj = p.obj.copy(timestamp = stamp, counters = if (m.to == Zone.Exile) after.counters else p.obj.counters)
                        .let { if (exiledBy == null) it else it.withStatus(exiledBy.key, exiledBy) }) })
            }.let { mv ->
                if (m.cards == null) mv else splitCards(scratch, mv, m.cards.move, m.position ?: if (m.to == Zone.Library) Changes.Position.Top else Changes.Position.Bottom,
                    if (m.cards.move.to == Zone.Exile && cause != null) exiledBy(scratch, cause) else null)
            }
            scratch.apply(Change.ZoneChange(listOf(moved)))
            all += moved
        }
        // Put onto the battlefield attacking (CR 508.4): not declared as an attacker.
        // CR 508.4a: never attacking a player who left the game, or a planeswalker or battle no longer there to be attacked
        val attackers = if (arcanum.engine.combat.Combat.toEnter(act.state) == null) emptyList() else
            moves.filter { it.attacking != null && it.to == Zone.Battlefield && arcanum.engine.combat.Combat.canEnterAttacking(act, it.attacking!!) }
                .map { m -> arcanum.engine.combat.Combat.attacker(act.state, act.board(), all.first { it.before.id == m.id }.after.id, m.attacking!!) }
        val enters = Change.ZoneChange(placedAsArranged(all, arranged))
        val blocking = moves.filter { it.blocking != null && it.to == Zone.Battlefield }
        val marked = moves.filter { m -> m.to == Zone.Battlefield && m.marks.any { it !is arcanum.api.ObjectMark.Named } }
        if (attackers.isEmpty() && blocking.isEmpty() && marked.isEmpty()) act.record(enters) else act.recorder.entersWith {
            act.record(enters)
            entersAttacking(act, attackers)
            // rvr: put onto the battlefield blocking an attacking creature (CR 509.4). Recorded once it is on the battlefield, so "becomes blocked by a
            // creature" sees the creature (CR 509.3d)
            blocking.forEach { m ->
                entersBlocking(act, all.first { it.before.id == m.id }.after.id, m.blocking!!, m.controller ?: act.state.obj(m.id)?.owner ?: return@forEach)
            }
            // fra: marks it enters with; becoming prepared makes its prepare spell's copy (CR 723.3a, c)
            marked.forEach { m ->
                val after = all.first { it.before.id == m.id }.after.id
                m.marks.distinct().filterNot { it is arcanum.api.ObjectMark.Named }.forEach { mark -> setMark(act, after, mark, true) }
            }
        }
        arcanum.engine.resolution.Effects.leaveOutNotGained(act, effects)
        // cr 04, CR 708.9: a face-down permanent leaving the battlefield, or a face-down spell leaving the Stack other than onto the battlefield, is
        // revealed by its owner as it moves; face up in a public zone everyone sees it anyway
        // ktk fixes 3: and so is a face-down component of a merged permanent, face up or down; a face-up one was seen all along (CR 731.2e)
        all.filter { (it.before.zone == Zone.Battlefield || it.before.zone == Zone.Stack) && it.after.zone != Zone.Battlefield && it.after.zone != Zone.Stack }
            .flatMap { mv -> val hidden = mv.before.faceDownCards.map { it.next() }
                if (hidden.isEmpty()) emptyList() else (listOf(mv.after) + mv.parts.map { it.obj }).filter { it.id in hidden && !Knowledge.public(it) } }
            .filterNot { it.isToken }
            .groupBy({ it.owner }, { it.id }).forEach { (owner, ids) -> act.record(Change.Happened(arcanum.engine.change.GameEvent.Revealed(owner, ids))) }
        arcanum.engine.room.Rooms.enteredUnlocked(act, all.filter { it.before.zone == Zone.Stack && it.after.zone == Zone.Battlefield }.map { it.after.id })
        // CR 400.7: a spell whose card left the Stack is no longer a spell (one resolving keeps its item in its
        // continuation, Continuation.Resolving.left)
        all.filter { it.before.zone == Zone.Stack && it.after.zone != Zone.Stack }.forEach { mv ->
            act.state.stackItems[mv.before.id]?.let { act.record(Change.StackItemRemoved(it, null)) }
        }
        return Moved(all.associate { it.before.id to it.after.id }, all.filter { it.parts.isNotEmpty() }.associate { mv -> mv.before.id to mv.parts.map { it.obj.id } })
    }

    /** The object a permanent enters as a copy of, among its copy effect's names. */
    const val COPIED = "\$copied"

    /** snc fixes: the [arcanum.engine.state.ObjectStatus.ExiledBy] of a card [cause] exiles: its controller, and whether it is a spell (its
     * stack item, or its source on the Stack as a spell) rather than an ability (an activated or triggered ability, a cost of one, a
     * static ability's effect; CR 113.8, 109.5). */
    private fun exiledBy(state: arcanum.engine.state.GameState, cause: Cause): arcanum.engine.state.ObjectStatus.ExiledBy {
        fun isSpell(kind: arcanum.engine.state.StackItemKind?) = kind == arcanum.engine.state.StackItemKind.Spell || kind is arcanum.engine.state.StackItemKind.SpellCopy
        val spell = cause.item?.let { isSpell(it.kind) } ?: cause.source?.let { isSpell(state.stackItems[it]?.kind) } ?: false
        return arcanum.engine.state.ObjectStatus.ExiledBy(cause.controller, spell)
    }

    /**
     * CR 122.6, 614.1c: the counters a permanent enters with (its own "enters with", printed loyalty or defense, an effect's
     * "with a counter on it") are put on it as it enters, so replacements of counters being put apply, one event per
     * kind (CR 614.16), tested on the permanent as it would exist on the battlefield (CR 614.12).
     */
    private fun enteringCounters(act: Act, cause: Cause?, m: PlannedMove, linked: MutableList<WaitingTrigger>): EnteringCounters {
        val o = act.state.objOrThrow(m.id)
        val all = m.counters.filter { it.second > 0 } + printedCounters(act, o, m)
        if (all.isEmpty() && m.countersBy.none { it.second > 0 }) return EnteringCounters(emptyList(), emptyList())
        // aer: which may be a copy, or a creature by another permanent's effect
        val (entering, board) = onceEntered(act, o, m.copy(counters = emptyList(), countersBy = emptyList()))
        // cr 03, CR 122.6a: those another player puts (tribute's opponent) are put by that player
        return EnteringCounters(if (all.isEmpty()) emptyList() else countersAsPut(act, cause, entering, board, all, linked), putBy(m.countersBy).flatMap { (putter, counters) ->
            countersAsPut(act, Cause(putter, cause?.source ?: m.id, cause?.item, cause?.key ?: "enters:${m.id}"), entering, board, counters, linked, putter)
                .map { (kind, n) -> arcanum.engine.change.CountersPutBy(kind, n, putter) }
        })
    }

    /** cr 44: the counters a permanent enters with, replacements applied: those its controller puts ([own]) and those [others] do (CR 122.6a). */
    private class EnteringCounters(private val own: List<Pair<CounterKind, Int>>, val others: List<arcanum.engine.change.CountersPutBy>) {
        /** How many of each kind. */
        val all: List<Pair<CounterKind, Int>> = (own + others.map { it.kind to it.count }).groupBy({ it.first }, { it.second }).map { (kind, ns) -> kind to ns.sum() }

        /** The marks of [ifPut] it gets under [controller]: that player did put counters of that kind on it. */
        fun marks(ifPut: List<Triple<arcanum.api.ObjectMark, CounterKind, PlayerId>>, controller: PlayerId): List<arcanum.api.ObjectMark> =
            ifPut.filter { (_, kind, player) -> player == controller && own.any { it.first == kind && it.second > 0 } ||
                others.any { it.kind == kind && it.player == player && it.count > 0 } }.map { it.first }
    }

    /** cr 03: [countersBy] by the player who puts them. */
    private fun putBy(countersBy: List<Triple<CounterKind, Int, PlayerId>>): Map<PlayerId, List<Pair<CounterKind, Int>>> =
        countersBy.filter { it.second > 0 }.groupBy({ it.third }, { it.first to it.second })

    /** The [counters] (several of one kind add up) put on [entering] as it enters, after replacements (CR 122.6), which see it on [board] as it will
     * exist. cr 08: [putter] puts them, the player it enters under unless the effect names another, whoever controls the effect (CR 122.6a). */
    private fun countersAsPut(
        act: Act, cause: Cause?, entering: GameObject, board: arcanum.engine.query.Board, counters: List<Pair<CounterKind, Int>>,
        linked: MutableList<WaitingTrigger>, putter: PlayerId = entering.controller ?: entering.owner,
    ): List<Pair<CounterKind, Int>> {
        val holder = TargetRef.Object(entering.id)
        return counters.groupBy({ it.first }, { it.second }).mapNotNull { (kind, amounts) ->
            val final = Replacements.apply(act, cause, amounts.sum(), entering.controller ?: entering.owner, entering.id,
                // CR 614.1c: "enters with counters" is itself an effect (a replacement effect), so "an effect would put counters" replacements apply
                proposed = { n -> if (n <= 0) null else Change.Counters(holder, kind, null, CounterEntry(kind, n, act.state.nextTimestamp())).causedBy(
                    arcanum.engine.change.CausedBy(cause?.source ?: entering.id, null, putter, cause?.item?.id)) },
                modify = { n, r, _ -> modifyAmount(act, n, r) },
                instead = { r, instance -> runInstead(act, r, instance) }, linked = linked, board = { board })
            final?.takeIf { it > 0 }?.let { kind to it }
        }
    }

    /** CR 306.5b, 310.4b: a planeswalker enters with loyalty counters equal to its printed loyalty, a battle with defense
     * counters equal to its printed defense (the face that enters, or what it enters as a copy of; cr 21: X is the one chosen for the spell it
     * was as it resolved, CR 107.3m, else 0). */
    private fun printedCounters(act: Act, o: GameObject, m: PlannedMove): List<Pair<CounterKind, Int>> {
        val face = enteringFace(act, o, m) ?: return emptyList()
        val x = if (o.zone == Zone.Stack) o.castOrNone.x ?: 0 else 0
        fun amount(n: arcanum.api.PrintedNumber?) = printedNumber(n, x)
        // CR 702.150a: compleated: two fewer for each Phyrexian symbol paid with life
        val compleated = if (face.abilities.any { it == arcanum.api.Keyword.Compleated }) 2 * o.castOrNone.phyrexianPaidWithLife else 0
        return listOfNotNull(
            (CounterKind.Loyalty to amount(face.loyalty) - compleated).takeIf { CardType.Planeswalker in face.types && it.second > 0 },
            (CounterKind.Defense to amount(face.defense)).takeIf { CardType.Battle in face.types && it.second > 0 },
        )
    }

    /** cr 21: how many counters the printed loyalty or defense [n] stands for, a printed X being [x] (CR 107.3m, 306.5b). */
    private fun printedNumber(n: arcanum.api.PrintedNumber?, x: Int): Int = when (n) {
        is arcanum.api.PrintedNumber.Fixed -> n.value
        arcanum.api.PrintedNumber.X -> x
        else -> 0
    }

    /** The face [o] enters the battlefield with in [m] (the one up, or what it enters as a copy of); null when it doesn't
     * enter face up. */
    private fun enteringFace(act: Act, o: GameObject, m: PlannedMove): arcanum.api.FaceDefinition? {
        if (m.to != Zone.Battlefield || m.faceDown) return null
        return (m.copyOf?.let { (of, _) -> arcanum.engine.view.Copiable(act.state)
            // khm fixes: an object that has left, as it last existed (CR 608.2h). cr 44, CR 707.2: its copiable values, not all it is now: a copy of a
            // bestowed Aura is the creature card, which enchants nothing (CR 702.103b)
            .forCopyEffect(of)?.faceUp?.let { v -> v.faces.getOrNull(v.up) } }
            ?: o.definition.faces.getOrNull(if (backUp(o, m)) 1 else o.face))
            ?.let { withEntersAs(if (m.form.isEmpty()) it else arcanum.engine.view.Copiable.exceptions(it, m.form), m.entersAs) }
    }

    /** khm chunk 08: [face] with the types and abilities the effect putting it onto the battlefield gives it as it enters ("return it to the
     * battlefield. It's an Aura enchantment with enchant Forest you control and …"), so an Aura it becomes is attached as it enters (CR 303.4f,
     * 614.12). */
    private fun withEntersAs(face: arcanum.api.FaceDefinition, entersAs: List<Mechanic>): arcanum.api.FaceDefinition = entersAs.fold(face) { f, m ->
        when (m) {
            is Mechanic.SetTypes -> {
                val added = m.addSubtypes.filterIsInstance<arcanum.api.SubtypeRef.Literal>().map { it.subtype }
                val removed = m.removeSubtypes.filterIsInstance<arcanum.api.SubtypeRef.Literal>().map { it.subtype }
                // cr 67: as the continuous effect changes them (CR 205.1a, b): "a Borg artifact creature" is still an Aura or a Siege
                val types = arcanum.engine.view.TypeChanges.types(f.types, m.add, m.replaceTypes, m.remove)
                f.copy(types = types, subtypes = arcanum.engine.view.TypeChanges.subtypes(f.types, types, f.subtypes, added, m.replaceSubtypes, removed))
            }
            is Mechanic.GainAbilities -> f.copy(abilities = f.abilities + m.abilities)
            else -> f
        }
    }

    /** [m] entering as a copy of [of] by [mod], with the counters it enters with as a copy and tapped if it enters tapped as a copy (CR 614.1c, 707.9b). */
    fun asCopy(act: Act, m: PlannedMove, of: ObjectId, mod: Modification.EntersAsCopy, e: Evaluator, controller: PlayerId): PlannedMove {
        // lci: "enter tapped as a copy of": tapped only as a copy; mh3: a copy effect that lasts until end of turn
        // bro chunk 03: "its power and toughness are equal to this creature's" fixed as it enters (CR 707.9b, 719.3b)
        // akh chunk 04: an exception for a mark only if it enters with that mark (CR 707.9b); cr 12: its own as the copy it already enters as
        // (CR 614.12)
        val marked = arcanum.engine.view.Copiable.forMarks(mod.except, m.marks)
        val own = if (CopyException.OwnPowerToughness !in marked) null else if (m.copyOf == null) e.characteristics(m.id)
            else act.state.obj(m.id)?.let { entered(act, it, m) }?.let { (scratch, id) -> arcanum.engine.Engine.view(scratch)[id]?.characteristics }
        val except = arcanum.engine.view.Copiable.ownPowerToughness(marked, own)
        // cr 12: another copy effect after one: the counters the earlier one's exception gives aren't put (CR 707.9e); one that lasts only for a
        // while leaves the earlier copy under it
        val copy = m.copy(copyOf = of to except, copyDuration = mod.duration, tapped = m.tapped || mod.tapped,
            counters = m.copyCounters.fold(m.counters) { left, c -> left - c }, copyCounters = emptyList(), copyTrigger = null,
            copiesUnder = m.copyOf?.takeIf { mod.duration != null }?.let { (was, how) -> m.copiesUnder + Triple(was, how, m.copyDuration) }.orEmpty())
        val counters = mod.withCounters.filter { copy.to == Zone.Battlefield && entersAs(act, copy, it.ifEntersAs, controller) &&
                // snc chunk 08: "if you control that creature": the object copied (CR 614.1c)
                it.ifCopied.let { f -> f == null || e.matches(f, of) } }.map { it.kind to e.value(it.amount) } +
            // trk chunk 10: the counters the copied permanent has, each kind (CR 614.1c)
            (if (mod.copiedCounters && copy.to == Zone.Battlefield) act.state.obj(of)?.counters.orEmpty().filter { it.count > 0 }.map { it.kind to it.count } else emptyList())
        return if (counters.isEmpty()) copy else copy.copy(counters = copy.counters + counters, copyCounters = counters)
    }

    /** rvr chunk 04: whether [m] enters as an object matching [filter] (null: any), as it will exist on the battlefield (CR 614.12, 707.9b). */
    fun entersAs(act: Act, m: PlannedMove, filter: arcanum.api.ObjectFilter?, controller: PlayerId): Boolean {
        if (filter == null) return true
        if (m.to != Zone.Battlefield) return false
        val (entering, board) = onceEntered(act, act.state.objOrThrow(m.id), m)
        return Evaluator(board, Context(you = controller, self = entering.id)).matches(filter, entering.id)
    }

    /** reaudit cr 10, CR 613.2a: the copiable effect of an "as ~ enters" ability that made [on] what [form] says ([PlannedMove.form]): layer 1 applies
     * it to the object's own copiable values. */
    private fun formEffect(id: String, form: List<CopyException>, on: ObjectId, controller: PlayerId?, ts: Long, act: Act) =
        lockedEffect(id, listOf(Mechanic.CopyOf(Objects.Bound(arcanum.engine.view.Copiable.FORM), form)), on, controller, ts, act,
            Bindings.EMPTY.with(arcanum.engine.view.Copiable.FORM, NamedValue.Objects(listOf(on))))

    private fun lockedEffect(
        id: String, mechanics: List<Mechanic>, on: ObjectId, controller: PlayerId?, ts: Long, act: Act,
        names: Bindings = Bindings.EMPTY, copied: arcanum.engine.state.CopiableValues? = null, duration: Duration = Duration.Indefinitely,
    ) = EffectObject(
        id = EffectId(id), mechanics = mechanics, affects = Affected.Objects(Objects.Self), locked = listOf(on), source = on,
        controller = controller ?: act.state.turn.active, timestamp = ts, createdTurn = act.state.turn.number,
        duration = duration, names = names, copiedValues = copied,
    )

    /** Destroys [ids] (CR 701.8): indestructible permanents aren't (CR 702.12b); regeneration shields replace it (CR
     * 701.19a) unless [noRegeneration] (CR 701.19c). */
    fun destroy(act: Act, cause: Cause?, ids: List<ObjectId>, noRegeneration: Boolean = false, extra: List<Meaning> = emptyList()): Map<ObjectId, ObjectId> {
        val view = act.view()
        val destroyable = ids.distinct().filter { id ->
            act.obj(id)?.zone == Zone.Battlefield && view[id]?.has { it == Mechanic.Indestructible } != true
        }
        return move(act, cause, destroyable.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Destroyed) + extra) }, noRegeneration)
    }

    /** CR 122.1c: the shield counters on a permanent that would be destroyed as the result of an effect make one replacement effect, "instead
     * remove a shield counter from it" (only that: the damage marked stays). It is one of the event's replacements, so beside a
     * regeneration shield the permanent's controller chooses which applies first (CR 616.1e). Destruction by state-based actions (lethal
     * damage, deathtouch) is a game rule, not an effect (CR 701.8b, 704.5g-h): no shield counter replaces it. */
    private fun shieldCounterReplacement(act: Act, pm: PlannedMove): List<Replacement> {
        if (Meaning.Destroyed !in pm.meanings || Meaning.StateBased in pm.meanings) return emptyList()
        val o = act.obj(pm.id)?.takeIf { it.zone == Zone.Battlefield && it.counters.any { c -> c.kind == CounterKind.Shield && c.count > 0 } }
            ?: return emptyList()
        val mechanic = Mechanic.Replacement(arcanum.api.EventPattern.Destroyed(arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self)),
            instead = arcanum.api.Instructions(steps = listOf(arcanum.api.Step.Do(arcanum.api.Effect.RemoveCounters(arcanum.api.Objects.Self,
                CounterKind.Shield, arcanum.api.Value.Fixed(1))))))
        return listOf(Replacement(mechanic, act.controllerOf(pm.id) ?: o.owner, pm.id, Bindings.EMPTY, null, own = false,
            key = "shield-counter-destroy:${pm.id}", text = "Remove a shield counter instead"))
    }

    /** frf fixes: whether [o], a spell, is one its own rules send elsewhere than its owner's graveyard as it resolves ([asItResolves]). */
    internal fun replacesItsGraveyard(o: GameObject): Boolean = o.zone == Zone.Stack && o.face == 1 &&
        (o.definition.layout == arcanum.api.Layout.Adventure || o.definition.layout == arcanum.api.Layout.Omen)

    /**
     * frf fixes, CR 716.3d, 721.3d: "instead of putting a spell that was cast as an Adventure into its owner's graveyard as it resolves, its
     * controller exiles it", and that player may play it while it stays exiled, not as an Adventure (fin: a land card, a Town, is played
     * as a land); an Omen's controller shuffles it into its owner's library instead. Each is one of the event's replacements, so beside
     * another ("put that card into your hand instead", flashback's exile) the spell's controller chooses which applies first (CR 616.1e).
     */
    private fun asItResolves(act: Act, pm: PlannedMove): List<Replacement> {
        if (pm.to != Zone.Graveyard || Meaning.Resolved !in pm.meanings) return emptyList()
        val o = act.obj(pm.id)?.takeIf(::replacesItsGraveyard) ?: return emptyList()
        val adventure = o.definition.layout == arcanum.api.Layout.Adventure
        val play = if (CardType.Land in o.definition.faces.first().types) arcanum.api.PlayKind.Play else arcanum.api.PlayKind.Cast
        fun step(effect: arcanum.api.Effect) = arcanum.api.Step.Do(effect)
        val exiled = Objects.Bound(EXILED_ADVENTURE)
        val steps = if (adventure) listOf(step(arcanum.api.Effect.Move(Objects.Self, arcanum.api.Destination(Zone.Exile), postBind = EXILED_ADVENTURE)),
            // "For as long as that card remains exiled": not one yet another replacement put elsewhere
            arcanum.api.Step.If(arcanum.api.Condition.ObjectMatches(exiled, arcanum.api.ObjectFilter.InZone(Zone.Exile)), listOf(step(arcanum.api.Effect.ApplyMechanics(
                listOf(Mechanic.MayPlay(Zone.Exile, play, holder = arcanum.api.PlayerFilter.You,
                    resultingSpell = arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype("Adventure"))))),
                arcanum.api.Affected.Objects(exiled), Duration.Indefinitely)))))
            // CR 701.24c: that library is shuffled wherever the card went
            else listOf(step(arcanum.api.Effect.Move(Objects.Self, arcanum.api.Destination(Zone.Library))),
                step(arcanum.api.Effect.Shuffle(arcanum.api.Players.OwnerOf(Objects.Self))))
        val mechanic = Mechanic.Replacement(arcanum.api.EventPattern.ZoneChange(arcanum.api.ObjectFilter.Is(Objects.Self), from = Zone.Stack,
            to = Zone.Graveyard, resolving = true), instead = arcanum.api.Instructions(steps = steps))
        return listOf(Replacement(mechanic, act.controllerOf(pm.id) ?: o.owner, pm.id, Bindings.EMPTY, null, own = false,
            key = "as-it-resolves:${pm.id}", text = when {
                !adventure -> "Shuffle it into its owner's library"
                play == arcanum.api.PlayKind.Play -> "Exile it. You may play it later from exile."
                else -> "Exile it. You may cast it later from exile."
            }))
    }

    private const val EXILED_ADVENTURE = "\$adventure"

    /** Sacrifices [ids] (CR 701.21): only permanents, and not those that can't be sacrificed; [by] is the controller of the spell or ability
     * causing it, a cost it contains included (CR 118.1); null: none. */
    fun sacrifice(act: Act, cause: Cause?, ids: List<ObjectId>, by: PlayerId? = cause?.controller): Moved {
        val ok = ids.distinct().filter { act.obj(it)?.zone == Zone.Battlefield && !cantBeSacrificed(act, it, by) }
        return moveTo(act, cause, ok, Zone.Graveyard, listOf(Meaning.Sacrificed))
    }

    /** Whether [id] can't be sacrificed (CR 701.21a): [Mechanic.CantBeSacrificed], or (inr chunk 09) [Mechanic.CantBeSacrificedBy] whose
     * players, seen from the controller of the ability giving it, include [by], the controller of the spell or ability sacrificing it. */
    fun cantBeSacrificed(act: Act, id: ObjectId, by: PlayerId?): Boolean {
        val view = act.view()[id] ?: return false
        if (view.has { it == Mechanic.CantBeSacrificed }) return true
        return by != null && sacrificeShielded(view.mechanics, by) { act.evaluator(Context(you = it)) }
    }

    /** emn fixes: whether a permanent with [mechanics] can't be sacrificed because of a spell or ability [by] controls ([Mechanic.CantBeSacrificedBy], its players seen
     * from the controller of the ability giving it, [seenBy]). */
    fun sacrificeShielded(mechanics: List<arcanum.engine.view.AppliedMechanic>, by: PlayerId, seenBy: (PlayerId) -> arcanum.engine.query.Evaluator): Boolean =
        mechanics.any { a -> (a.mechanic as? Mechanic.CantBeSacrificedBy)?.let { seenBy(a.controller).matches(it.controllers, by) } == true }

    /** emn fixes: [sacrificeShielded] of a player with [mechanics] and their discarding ([Mechanic.CantBeMadeToDiscardBy]). */
    fun discardShielded(mechanics: List<arcanum.engine.view.AppliedMechanic>, by: PlayerId, seenBy: (PlayerId) -> arcanum.engine.query.Evaluator): Boolean =
        mechanics.any { a -> (a.mechanic as? Mechanic.CantBeMadeToDiscardBy)?.let { seenBy(a.controller).matches(it.controllers, by) } == true }

    /** war chunk 05: whether [player] can't be made to discard cards by a spell or ability [by] controls ([Mechanic.CantBeMadeToDiscardBy], its
     * players seen from the controller of the ability giving it, CR 701.9a, 101.2), for a cost it contains either (CR 118.1, 614.17b). */
    fun cantBeMadeToDiscard(act: Act, player: PlayerId, by: PlayerId): Boolean =
        discardShielded(act.view().players[player]?.mechanics.orEmpty(), by) { act.evaluator(Context(you = it)) }

    /** Moves [ids] to their owners' [to] (CR 400.3). */
    fun moveTo(
        act: Act, cause: Cause?, ids: List<ObjectId>, to: Zone, meanings: List<Meaning> = emptyList(),
        controller: PlayerId? = null, position: Changes.Position? = null,
    ): Moved = move(act, cause, ids.map { PlannedMove(it, to, position, controller, meanings = meanings) })

    // ---- Damage (CR 120)

    /** What a damage event did: the damage each part actually dealt after prevention and replacement, and the excess
     * over lethal per recipient (CR 120.4a). */
    data class DamageResult(
        val dealt: List<DamageDealt>, val excess: Int,
        // tla
        /** The excess damage dealt to each recipient (CR 120.4a). */
        val excessTo: Map<TargetRef, Int> = emptyMap(),
    ) {
        val total: Int get() = dealt.sumSaturated { it.amount }
    }

    /**
     * Deals [parts] as one damage event (CR 120, D44): replacement and prevention effects (redirection, doubling, CR
     * 614.9; protection CR 702.16e, prevention effects and shields CR 615) in the order the affected player chooses when
     * it matters (CR 616.1), prevention not when it can't be prevented (CR 615.12).
     * Results (CR 120.3): life loss or poison (infect, CR 702.90b) for players; damage or −1/−1 counters (wither, infect)
     * for creatures; loyalty and defense counters removed from planeswalkers and battles; lifelink life gain (CR 702.15b);
     * toxic poison counters (CR 702.164c).
     */
    fun damage(act: Act, cause: Cause?, parts: List<DamageDealt>, cantBePrevented: Boolean = false): DamageResult {
        val linked = mutableListOf<WaitingTrigger>()
        // ogw chunk 02, CR 615.8: "The next time that creature would deal damage, prevent that damage" is used up by the whole event, not by its first part
        val eventUses = mutableSetOf<EffectId>()
        // dsk gaps: prevention effects' additional effects, done immediately after the damage event (CR 615.5)
        val afterwards = mutableListOf<() -> Unit>()
        val prevented = mutableMapOf<String, Int>()
        // cr 69, CR 702.64b: by effect, source and recipient, the damage a "prevent N of that damage" was applied to and how much of it that prevented
        val eachPrevented = mutableMapOf<Triple<String, ObjectId, TargetRef>, Pair<Int, Int>>()
        // rvr fixes: damage a redirection shield moved to another recipient, its replacements applied in turn (CR 614.9, 616.1); reaudit cr 07,
        // CR 614.5: still part of the event, so with the replacements already applied to it, which don't apply again
        val redirected = mutableListOf<Pair<DamageDealt, Set<String>>>()
        // cr 60, CR 120.1a: no damage is dealt to what is no creature, planeswalker or battle: there is nothing to replace or prevent, nor lifelink
        val proposedParts = parts.filter { it.amount > 0 && canBeDealtDamage(act, it.recipient) }
        // grn fixes, CR 118.12: damage proposed is damage the player had it deal, however much of it is then prevented or replaced; aer fixes: 0 damage
        // too, which deals none (CR 120.8) but was chosen as much as a cost of 0 is paid (CR 118.5)
        if (parts.any { canBeDealtDamage(act, it.recipient) }) act.actionsBegun++
        // cr 41, CR 122.1c, 615.13: a shield counter's prevention effect prevents all the damage dealt to its permanent at once, though the counter goes
        // with the first of it
        val counters = shieldCounters(act)
        // cr 41, CR 616.1f, 615.7: [part] after its replacement and prevention effects, up to a shield whose turn it is ([DamagePart.shield]): that one
        // waits for the other damage of the event
        fun replace(part: DamagePart) {
            part.shield = null
            val damage = part.left ?: return
            part.left = Replacements.apply(
                act, cause, damage, affectedBy(act, damage.recipient), damage.source,
                proposed = { d -> Change.Damage(listOf(d)) },
                modify = { d, r, instance ->
                    if (r.prevention == null) modifyDamage(act, d, r)
                    else prevent(act, d, r, r.prevention, cantBePrevented || unpreventable(act, d), instance, afterwards, prevented, eachPrevented, redirected, part.used)
                },
                instead = { r, instance -> runInstead(act, r, instance) },
                linked = linked,
                eventUses = eventUses,
                // CR 615.12: damage that can't be prevented isn't, but a prevention effect's additional effect still
                // applies to it, once (615.12a)
                // snc sweep: a shield counter's "and remove a shield counter from it" is such an additional effect (CR 122.1c)
                // bng: a shield with an amount does its additional effect only for damage it prevented ("If damage is prevented this way")
                skip = { r, d -> r.prevention != null && (!r.prevention.hasAdditional || isShield(r)) && r.prevention !is Prevention.ShieldCounter &&
                    (cantBePrevented || unpreventable(act, d)) ||
                    notLess(act, d, r) },
                extra = preventions(act, counters),
                used = part.used,
                // reaudit cr 07, CR 615.12, 615.8: a prevention effect applied to damage that can't be prevented prevents none and isn't used up
                keep = { r, d -> r.prevention != null && (cantBePrevented || unpreventable(act, d)) },
                // cr 60, CR 616.1, 616.1f, 614.9: once redirected, the player it would be dealt to now, or its permanent's controller, chooses
                affectedNow = { d -> affectedBy(act, d.recipient) },
                hold = { (r, _), matching -> isShield(r).also { if (it) { part.shield = r; part.open = matching.map { m -> m.first } } } },
            )
        }
        val all = proposedParts.mapTo(mutableListOf()) { DamagePart(it) }
        var going = all.toList()
        // cr 51, CR 616.1, 101.4: the choices about one event's damage: the active player's first, then each other player's in turn order
        val turnOrder = act.state.apnap()
        while (going.isNotEmpty()) {
            going.sortedBy { part -> turnOrder.indexOf(part.left?.let { affectedBy(act, it.recipient) }).let { if (it < 0) turnOrder.size else it } }.forEach { replace(it) }
            // damage moved to another recipient first goes as far too: a shield's turn is for all it may prevent at once
            going = redirected.filter { it.first.amount > 0 }.map { (d, already) -> DamagePart(d, already.toMutableSet()) }
            redirected.clear()
            all += going
            if (going.isNotEmpty()) continue
            // the oldest of the shields waited for prevents its share of what the effects before it left of each part's damage; the parts then go on
            val waiting = all.filter { it.shield != null }
            val shield = waiting.mapNotNull { it.shield }.minByOrNull { act.state.effects[(it.prevention as Prevention.Shield).effect]?.timestamp ?: 0L } ?: break
            going = waiting.filter { it.shield?.key == shield.key }
            val shares = shieldShares(act, shield, going, waiting - going.toSet())
            going.forEachIndexed { i, part ->
                part.used += shield.key
                part.left = prevent(act, part.left!!, shield, shield.prevention!!, false, TriggerEvent(), afterwards, prevented, eachPrevented, redirected, part.used, shares[i])
            }
        }
        Replacements.endEvent(act, eventUses)
        val after = all.mapNotNull { it.left }.filter { canBeDealtDamage(act, it.recipient) && it.amount > 0 }
        if (after.isEmpty()) {
            afterwards.forEach { it() }
            return DamageResult(emptyList(), 0)
        }
        val view = act.view()
        val board = act.board()
        // ltr chunk 07: the excess of each part (CR 120.4a), parts to the same permanent counted in order; cr 08: all the sources' damage
        // together, against a creature's lethal damage, a planeswalker's loyalty and a battle's defense, the greatest where it is several of
        // them (CR 120.10): a part's excess is what it adds to that
        // cr 58, CR 702.2c: any combat damage from a source with deathtouch is lethal damage for the others' too: it is counted first, 1 of it lethal
        // and the rest excess, so all the combat damage of the others is
        val dealtTo = mutableMapOf<ObjectId, DealtSoFar>()
        val deadly = after.map { it.source }.distinct().filter { s -> board.characteristics(s)?.keywords.orEmpty().any { it.kind == Keyword.Deathtouch } }.toSet()
        val excesses = IntArray(after.size)
        after.indices.sortedBy { !after[it].combat || after[it].source !in deadly }.forEach { i ->
            val d = after[i]
            excesses[i] = (d.recipient as? TargetRef.Object)?.let { r ->
                val c = view[r.id]?.characteristics ?: return@let 0
                val o = act.obj(r.id) ?: return@let 0
                val before = dealtTo[r.id] ?: DealtSoFar()
                val deathtouch = d.source in deadly
                // iko sweep: lethal damage measured as for the damage itself (by power under LethalDamageByPower, CR 120.4a, 120.6)
                val overLethal = if (!c.isType(CardType.Creature)) 0 else {
                    val lethal = if (before.deathtouch) 0 else ((view[r.id]?.lethalDamageMeasure ?: c.toughness ?: 0) - o.damage - before.amount).coerceAtLeast(0)
                    before.overLethal.plusSaturated((d.amount - (if (deathtouch) minOf(1, lethal) else lethal)).coerceAtLeast(0))
                }
                val amount = before.amount.plusSaturated(d.amount)
                val now = DealtSoFar(amount, overLethal, maxOf(overLethal,
                    if (c.isType(CardType.Planeswalker)) amount - o.counters(CounterKind.Loyalty) else 0,
                    if (c.isType(CardType.Battle)) amount - o.counters(CounterKind.Defense) else 0), before.deathtouch || deathtouch && d.combat)
                dealtTo[r.id] = now
                now.excess - before.excess
            } ?: 0
        }
        val dealt = after.mapIndexed { i, d ->
            // cr 52, CR 608.2i: and the recipient, for what looks back at the damage later
            val dealtTo = (d.recipient as? TargetRef.Object)?.id?.let { id -> view[id]?.let { arcanum.engine.change.SeenThen(id, it.controller, it.characteristics) } }
            d.copy(sourceSeen = d.sourceSeen ?: act.snapshot(d.source), excess = excesses[i], recipientSeen = dealtTo)
        }
        act.record(Change.Damage(dealt))
        // fra: what has dealt combat damage remembers it ("as long as they haven't dealt combat damage yet")
        // tdm: and what has dealt any damage ("as long as it hasn't dealt damage yet")
        dealt.map { it.source }.distinct().forEach { source ->
            val o = act.obj(source) ?: return@forEach
            val combat = dealt.any { it.source == source && it.combat }
            var after = o
            if (!o.dealtDamage) after = after.withStatus(arcanum.engine.state.ObjectStatus.DealtDamage.key, arcanum.engine.state.ObjectStatus.DealtDamage)
            if (combat && !o.dealtCombatDamage) after = after.withStatus(arcanum.engine.state.ObjectStatus.DealtCombatDamage.key, arcanum.engine.state.ObjectStatus.DealtCombatDamage)
            if (after != o) act.record(Change.ObjectUpdated(o, after))
        }
        // afr close: one life-gain event per lifelink source, its damage to every recipient of this event summed (CR 120.3f, 702.15b,
        // 119.10), so "whenever you gain life" triggers and "if you would gain life" replacements see each source's gain on its own
        val lifelink = linkedMapOf<ObjectId, Pair<PlayerId, Int>>()
        val lifeLosses = linkedMapOf<PlayerId, MutableList<LifeLoss>>()
        // war chunk 06: the counters one damage event puts or removes (loyalty from a planeswalker dealt damage by several attackers at once,
        // -1/-1 and poison counters of wither and infect) are one event, so "whenever one or more loyalty counters are removed from …"
        // triggers once (CR 120.3, 510.2, 603.2c)
        act.recorder.countersTogether { dealt.forEach { d ->
            val source = board.characteristics(d.source)
            val keywords = source?.keywords.orEmpty().map { it.kind }.toSet()
            // lci sweep: CR 120.3b, d, g: the source's controller gives or puts the counters its damage causes, through the replacements of
            // counters being put ("If you would put one or more counters on a permanent or player, … twice that many", CR 614.1a, 122.6)
            val giver = board.controller(d.source)?.let { ctl ->
                // cr 70, CR 614.16, 510.2, 120.3d: those of combat damage are put by no effect, so they name no source, whoever controls the creature
                if (cause != null && cause.controller == ctl) cause else Cause(ctl, d.source.takeIf { cause == null || cause.source != null }, key = "${cause?.key ?: "damage"}:${d.source}")
            } ?: cause
            when (val r = d.recipient) {
                is TargetRef.Player -> {
                    // CR 120.3b, 702.164c, 614.1a: the poison counters are given through putCounters, so "if you would get poison counters"
                    // replacements and "can't get poison counters" apply to damage as to effects
                    if (Keyword.Infect in keywords) putCounters(act, giver, r, CounterKind.Poison, d.amount)
                    // CR 120.3a: damage dealt to a player causes that player to lose that much life, so life-loss replacements apply
                    // (lci chunk 09: "If an opponent would lose life …, they lose twice that much life instead"); mh3: a player who can't
                    // lose life keeps their life total (CR 119.8, in lifeLoss); mid fixes: the losses of one damage event reduce the life
                    // total together (CR 510.2, 614.1a: "If your life total would be reduced to 0 or less"), made below
                    else lifeLoss(act, cause, r.id, d.amount, listOf(Meaning.LifeLost))?.let { lifeLosses.getOrPut(r.id) { mutableListOf() } += it }
                    val toxic = source?.keywords.orEmpty().filterIsInstance<Keyword.Toxic>().sumOf { it.amount }
                    if (d.combat && toxic > 0) putCounters(act, giver, r, CounterKind.Poison, toxic)
                }
                is TargetRef.Object -> {
                    val o = act.obj(r.id) ?: return@forEach
                    val c = view[r.id]?.characteristics
                    if (c?.isType(CardType.Creature) == true) {
                        if (Keyword.Wither in keywords || Keyword.Infect in keywords) {
                            // CR 122.6, 614.1: the counters are put on it, so effects that change counters being put apply
                            putCounters(act, giver, r, CounterKind.PowerToughness(-1, -1), d.amount)
                            if (Keyword.Deathtouch in keywords) {
                                val now = act.obj(r.id)!!
                                act.record(Change.DamageMarked(r.id, now.damage, now.damage, now.deathtouchDamage, true))
                            }
                        } else act.record(Changes.damageMarked(act.state, r.id, d.amount, deathtouch = Keyword.Deathtouch in keywords))
                    }
                    if (c?.isType(CardType.Planeswalker) == true) {
                        val loyalty = o.counters(CounterKind.Loyalty)
                        act.record(Changes.counters(act.state, r, CounterKind.Loyalty, -minOf(d.amount, loyalty)))
                    }
                    if (c?.isType(CardType.Battle) == true) {
                        val defense = o.counters(CounterKind.Defense)
                        act.record(Changes.counters(act.state, r, CounterKind.Defense, -minOf(d.amount, defense)))
                    }
                }
            }
            if (Keyword.Lifelink in keywords) {
                val controller = board.controller(d.source) ?: return@forEach
                lifelink[d.source] = controller to ((lifelink[d.source]?.second ?: 0) + d.amount)
            }
        } }
        // cr 40, CR 120.4c, d, 120.3f: the gains are results of the same event, so what looks at the life total it would leave ("damage that would
        // reduce your life total to less than 1", "if your life total would be reduced to 0 or less") sees them too
        val gains = lifelink.values.mapNotNull { (player, amount) -> lifeGain(act, cause, player, amount)?.let { player to it } }
        lifeLosses.forEach { (player, losses) ->
            reduceLife(act, cause, player, losses, byDamage = true, gained = gains.filter { it.first == player }.sumSaturated { it.second.amount })
        }
        gains.forEach { (player, gain) -> makeGain(act, player, gain) }
        Replacements.addLinked(act, linked)
        afterwards.forEach { it() }
        return DamageResult(dealt, dealt.sumSaturated { it.excess }, dealt.groupingBy { it.recipient }.fold(0) { n, d -> n.plusSaturated(d.excess) })
    }

    /** cr 41: one source's damage to one recipient, as the event's replacement and prevention effects leave it so far (null: none is left); [used]: those
     * already applied to it (CR 614.5). */
    private class DamagePart(var left: DamageDealt?, val used: MutableSet<String> = mutableSetOf()) {
        /** The shield whose turn it is (CR 616.1f), waiting for the event's other damage (CR 615.7), and all the effects that could apply then. */
        var shield: Replacement? = null
        var open: List<Replacement> = emptyList()
    }

    /** A prevention effect with an amount, used up as it prevents (CR 615.7); not a redirection (CR 614.9). */
    private fun isShield(r: Replacement): Boolean = r.prevention is Prevention.Shield && !r.prevention.isRedirect

    /** cr 08: the damage one event's parts so far deal to a permanent, [overLethal] as a creature and [excess], the greatest excess for its
     * card types (CR 120.10); [deathtouch]: some of it combat damage from a source with
     * deathtouch (CR 702.2c). */
    private data class DealtSoFar(val amount: Int = 0, val overLethal: Int = 0, val excess: Int = 0, val deathtouch: Boolean = false)

    /** The player a damage event to [recipient] affects (CR 616.1): that player, or the permanent's controller. */
    private fun affectedBy(act: Act, recipient: TargetRef): PlayerId = when (recipient) {
        is TargetRef.Player -> recipient.id
        is TargetRef.Object -> act.controllerOf(recipient.id) ?: act.state.turn.active
    }

    /**
     * reaudit cr 07, CR 615.7: a shield ("Prevent the next 3 damage that would be dealt to you this turn") that two or more sources would deal
     * damage to at once, more than it can prevent, prevents the damage its player (the shielded permanent's controller) chooses, cr 46: any amount
     * of each source's: what it prevents is divided among them when the choice matters, and avr chunk 04a: each source's part among the recipients, where it
     * damages several the shield covers. Returns how much of each of [hit] [shield] prevents. cr 41: that is what the effects applied before the shield leave of the damage (CR 616.1f), and nothing is asked when the shields whose
     * turn comes next prevent the rest of it, whichever this one prevents; [others] is the damage waiting for another shield.
     */
    private fun shieldShares(act: Act, shield: Replacement, hit: List<DamagePart>, others: List<DamagePart>): List<Int> {
        fun left(r: Replacement): Int = act.state.effects[(r.prevention as Prevention.Shield).effect]?.amountLeft ?: 0
        val parts = hit.map { it.left!! }
        val total = parts.sumSaturated { it.amount }
        val covered = hit.all { part -> part.open.all(::isShield) } && hit.first().open.filter { r ->
            hit.all { part -> part.open.any { it.key == r.key } } && others.none { part -> part.open.any { it.key == r.key } } }.sumOf(::left) >= total
        val ask = parts.distinctBy { it.source to it.recipient }.size > 1 && total > left(shield) && !covered
        val chooser = affectedBy(act, parts.first().recipient)
        fun known(id: ObjectId?): ObjectId? = id?.takeIf { act.state.obj(it) != null || it in act.state.stackItems }
        // as much as it can of one after another: of the damage each source deals, what the player chose
        fun inTurn(most: List<Int>, amount: Int): List<Int> { var left = amount; return most.map { minOf(left, it).also { share -> left -= share } } }
        // [amount] divided among [most], the damage by source or by recipient, as the player chooses
        fun divided(most: Map<TargetRef, Int>, amount: Int, source: ObjectId?, prompt: String): Map<TargetRef, Int> {
            fun shares(amounts: List<Int>) = most.keys.zip(amounts) { ref, n -> arcanum.engine.decision.Share(ref, n) }
            return (act.ask { id ->
                arcanum.engine.decision.Decision.Divide(id, chooser, source, amount, most.keys.toList(), minEach = 0,
                    suggested = shares(inTurn(most.values.toList(), amount)), most = shares(most.values.toList()), prompt = prompt)
            } as arcanum.engine.decision.Answer.Division).shares.associate { it.target to it.amount }
        }
        val shares = if (!ask) inTurn(parts.map { it.amount }, left(shield)) else {
            val sources = parts.groupBy { it.source }.mapValues { (_, dealt) -> dealt.sumSaturated { it.amount } }
            val ofSource: Map<TargetRef, Int> = if (sources.size == 1) mapOf(TargetRef.Object(sources.keys.single()) to left(shield)) else
                divided(sources.entries.associate { (id, n) -> TargetRef.Object(id) to n }, left(shield), known(shield.source),
                    "How much of the damage from each source is prevented? ${left(shield)} in all.")
            // avr chunk 04a: a shield over several recipients ("you and/or permanents you control"): what it prevents of a source's damage is then divided
            // among those that source damages, where that matters
            val chosen = mutableMapOf<Pair<ObjectId, TargetRef>, Int>()
            sources.forEach { (id, dealt) ->
                val amount = ofSource[TargetRef.Object(id)] ?: 0
                val most = parts.filter { it.source == id }.groupBy { it.recipient }.mapValues { (_, to) -> to.sumSaturated { it.amount } }
                val to = if (most.size == 1 || amount == 0 || amount >= dealt) most.keys.zip(inTurn(most.values.toList(), amount)).toMap() else
                    divided(most, amount, known(id), "How much of the damage from ${act.view()[id]?.characteristics?.name ?: "this source"} to each is prevented? $amount in all.")
                to.forEach { (recipient, n) -> chosen[id to recipient] = n }
            }
            parts.map { p -> minOf(chosen[p.source to p.recipient] ?: 0, p.amount).also { chosen[p.source to p.recipient] = (chosen[p.source to p.recipient] ?: 0) - it } }
        }
        if (parts.size > 1) act.recorder.notes += "Shield ${shield.key} of $chooser divided among simultaneous damage (CR 615.7${if (ask) "" else ", nothing to choose"}): " +
            parts.indices.joinToString { i -> "${shares[i]} of ${parts[i].amount} from ${parts[i].source} to ${parts[i].recipient}" }
        return shares
    }

    private fun recipientExists(act: Act, ref: TargetRef): Boolean = when (ref) {
        is TargetRef.Player -> !act.state.player(ref.id).lost
        is TargetRef.Object -> act.obj(ref.id)?.zone == Zone.Battlefield
    }

    /** CR 120.1, 120.1a: whether [ref] can be dealt damage. CR 614.9: a redirection does nothing if one of its permanents is no longer on the
     * battlefield or no longer a battle, creature or planeswalker, or one of its players has left the game. */
    internal fun canBeDealtDamage(act: Act, ref: TargetRef): Boolean = recipientExists(act, ref) && when (ref) {
        is TargetRef.Player -> true
        is TargetRef.Object -> act.view()[ref.id]?.characteristics.let { c ->
            c != null && (c.isType(CardType.Creature) || c.isType(CardType.Planeswalker) || c.isType(CardType.Battle))
        }
    }

    /** lci: a replacement raising damage to an amount applies only while the damage is less (CR 614.1a, 616.1f). */
    private fun notLess(act: Act, d: DamageDealt, r: Replacement): Boolean {
        val raise = r.mechanic.modify.filterIsInstance<Modification.RaiseAmountTo>().firstOrNull() ?: return false
        return d.amount >= Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names)).value(raise.amount)
    }

    private fun modifyDamage(act: Act, d: DamageDealt, r: Replacement): DamageDealt? {
        var damage = d
        val e = Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names))
        for (mod in r.mechanic.modify) {
            damage = when (mod) {
                Modification.Skip -> return null
                is Modification.MultiplyAmount -> damage.copy(amount = damage.amount.timesSaturated(mod.factor))
                // khm chunk 08: "half that damage, rounded down/up" (CR 107.1a)
                is Modification.DivideAmount -> damage.copy(amount = divide(damage.amount, mod))
                is Modification.AddAmount -> damage.copy(amount = damage.amount.plusSaturated(e.modifier(mod.amount)))
                // lci: "an amount … less than Ojer's power … deals damage equal to Ojer's power instead" (CR 614.1a)
                is Modification.RaiseAmountTo -> damage.copy(amount = maxOf(damage.amount, e.value(mod.amount)))
                is Modification.ChangeRecipient -> recipientsOf(e, mod.to).firstOrNull()
                    ?.takeIf { canBeDealtDamage(act, damage.recipient) && canBeDealtDamage(act, it) }
                    ?.let { damage.copy(recipient = it) } ?: damage
                // msh: "instead that damage is dealt, but all other damage already dealt to him is healed" (CR 701.69a): the damage
                // marked before this event is removed as it is dealt
                Modification.HealsOtherDamage -> {
                    (damage.recipient as? TargetRef.Object)?.let { r -> act.obj(r.id) }?.let { o ->
                        // cr 25: healing removes marked damage only: it has still been dealt damage by a source with deathtouch (CR 701.69a, 704.5h)
                        if (o.damage > 0) act.record(Change.DamageMarked(o.id, o.damage, 0, o.deathtouchDamage, o.deathtouchDamage))
                    }
                    damage
                }
                else -> damage
            }
        }
        return damage
    }

    /** The objects and players of [recipients]. */
    fun recipientsOf(e: Evaluator, recipients: arcanum.api.Recipients): List<TargetRef> =
        // kld sweep: each recipient once, also one that is both the target and of the group ("target player or planeswalker and each creature
        // that planeswalker's controller controls", the planeswalker a creature too, CR 120.1)
        (recipients.target?.let { slot ->
            when (val v = e.ctx.names[slot]) {
                is NamedValue.Targets -> v.refs
                is NamedValue.Objects -> v.ids.map { TargetRef.Object(it) }
                is NamedValue.Players -> v.ids.map { TargetRef.Player(it) }
                else -> emptyList()
            }
        }.orEmpty() + recipients.objects?.let { e.objects(it).map { id -> TargetRef.Object(id) } }.orEmpty() +
            recipients.players?.let { e.players(it).map { p -> TargetRef.Player(p) } }.orEmpty()).distinct()

    /** CR 615.12: damage an effect says can't be prevented. */
    private fun unpreventable(act: Act, d: DamageDealt): Boolean {
        val board = act.board()
        val proposed = Change.Damage(listOf(d))
        return act.view().game.rules.any { applied ->
            val m = applied.mechanic as? Mechanic.DamageCantBePrevented ?: return@any false
            arcanum.engine.trigger.EventMatcher.instances(Evaluator(board, Context(applied.controller, applied.source, applied.names)),
                m.event, proposed, proposed = true).isNotEmpty()
        }
    }

    /** snc: the prevention effect of the shield counters on each permanent (CR 122.1c). */
    private fun shieldCounters(act: Act): List<Replacement> =
        act.view().objects.values.filter { o -> act.obj(o.id)?.counters.orEmpty().any { it.kind == CounterKind.Shield } }.map { o ->
            Replacement(Mechanic.Replacement(arcanum.api.EventPattern.Damage(arcanum.api.ObjectFilter.Any, arcanum.api.RecipientFilter())),
                o.controller ?: act.obj(o.id)!!.owner, o.id, Bindings.EMPTY, null, own = false, key = "shield-counter:${o.id}",
                prevention = Prevention.ShieldCounter(TargetRef.Object(o.id)), text = "Prevent that damage and remove a shield counter")
        }

    /** The prevention effects in force (CR 615), as candidates among the replacements of a damage event (CR 616.1):
     * protection of each permanent (CR 702.16e), [counters] ([shieldCounters]), prevention effects, and shields with an amount, oldest first (D26). */
    private fun preventions(act: Act, counters: List<Replacement>): List<Replacement> {
        val view = act.view()
        val anyDamage = arcanum.api.EventPattern.Damage(arcanum.api.ObjectFilter.Any, arcanum.api.RecipientFilter())
        val protection = view.objects.values.flatMap { o ->
            o.mechanics.mapIndexedNotNull { i, a ->
                val p = a.mechanic as? Mechanic.Protection ?: return@mapIndexedNotNull null
                Replacement(Mechanic.Replacement(anyDamage), a.controller, o.id, Bindings.EMPTY, null, own = false,
                    key = "protection:${o.id}:$i", prevention = Prevention.Protection(p.from, TargetRef.Object(o.id), a.source ?: o.id, a.names))
            }
        } + counters + view.players.values.flatMap { pv ->
            // fin: a player with protection (CR 702.16e)
            pv.mechanics.mapIndexedNotNull { i, a ->
                val p = a.mechanic as? Mechanic.Protection ?: return@mapIndexedNotNull null
                Replacement(Mechanic.Replacement(anyDamage), pv.id, null, Bindings.EMPTY, null, own = false,
                    key = "protection:${pv.id}:$i", prevention = Prevention.Protection(p.from, TargetRef.Player(pv.id), a.source, a.names))
            }
        }
        val keys = Replacements.Keys()
        val effects = view.game.rules.mapNotNull { applied ->
            val m = applied.mechanic as? Mechanic.Prevention ?: return@mapNotNull null
            if (applied.effect != null && act.state.effects[applied.effect]?.amountLeft != null) return@mapNotNull null
            Replacement(Mechanic.Replacement(m.event), applied.controller, applied.source, applied.names, applied.effect, own = false,
                key = keys.of("prevent:${applied.effect?.value ?: applied.source}:${applied.origin?.key}/${m.hashCode()}"),
                prevention = Prevention.Amount(m.each, m.additional, m.bind, m.perSource),
                text = arcanum.engine.decision.Texts.of(null, applied.origin, applied.source?.let { view[it]?.characteristics }),
                said = applied.effect?.let { act.state.effects[it]?.text })
        }
        val shields = act.state.effects.values.filter { it.amountLeft != null }.sortedBy { it.timestamp }.mapNotNull { shield ->
            val m = shield.mechanics.filterIsInstance<Mechanic.Prevention>().firstOrNull() ?: return@mapNotNull null
            Replacement(Mechanic.Replacement(m.event), shield.controller, shield.source, shield.names, null, own = false,
                key = "shield:${shield.id.value}", prevention = Prevention.Shield(shield.id, m.redirectTo, m.additional, m.bind),
                // ktk sweep: what a choice among them says (CR 616.1e)
                text = "${if (m.redirectTo == null) "Prevent" else "Redirect"} the next ${shield.amountLeft} damage")
        }
        return protection + effects + shields
    }

    /** How much of [damage] a "prevent [each] of that damage" effect prevents, none if [each] comes out below zero; rix chunk 03: [each] may read
     * the damage's own amount ("prevent all but 1 of that damage", Value.EventAmount, CR 615.1a). */
    fun preventedOf(act: Act, r: Replacement, damage: Int, instance: TriggerEvent, each: arcanum.api.Value): Int =
        maxOf(0, Evaluator(act.board(), Context(r.controller, r.source, r.names, event = instance.copy(amount = damage))).value(each))

    /** Applies prevention effect [r] to [d] (CR 615): what is left of the damage, or null when none is. Damage that
     * [cantBePrevented] is left as it is (CR 615.12). An additional effect is queued in [afterwards] (CR 615.5): once for all the
     * simultaneous damage the same effect applies to ([prevented] adds up its amount by effect), unless it reads the damage event's own
     * objects, which differ part by part, or is about the damage of each source ([Mechanic.Prevention.perSource]; dmr chunk 04: "prevent that damage.
     * Remove a +1/+1 counter" blocked by two creatures removes one;
     * CR 615.13: a prevention effect is applied to one or more simultaneous damage events). */
    private fun prevent(
        act: Act, d: DamageDealt, r: Replacement, p: Prevention, cantBePrevented: Boolean, instance: TriggerEvent,
        afterwards: MutableList<() -> Unit>, prevented: MutableMap<String, Int>, eachPrevented: MutableMap<Triple<String, ObjectId, TargetRef>, Pair<Int, Int>>,
        redirected: MutableList<Pair<DamageDealt, Set<String>>>, used: Set<String>, share: Int? = null,
    ): DamageDealt? {
        // cr 69, CR 702.64b, 615.13: what one source deals to one recipient at one time is one amount, also where part of it was redirected there: [Prevention.Amount.each]
        // is worked out for all of it so far, less what was already prevented of it. Worked out once for [d]: its additional effect reads it too
        val ofThis: Int? by lazy {
            (p as? Prevention.Amount)?.each?.let { each ->
                val key = Triple(r.key, d.source, d.recipient)
                val (before, already) = eachPrevented[key] ?: (0 to 0)
                val whole = before.plusSaturated(d.amount)
                val now = (minOf(whole, preventedOf(act, r, whole, instance, each)) - already).coerceIn(0, d.amount)
                eachPrevented[key] = whole to already + now
                now
            }
        }
        // rvr fixes, CR 614.9: a redirection shield moves up to its amount left to its new recipient, even damage that can't be prevented;
        // it does nothing while either recipient can't be dealt damage that way
        if (p is Prevention.Shield && p.redirectTo != null) {
            val shield = act.state.effects[p.effect] ?: return d
            val has = shield.amountLeft ?: return d
            val to = recipientsOf(Evaluator(act.board(), Context(r.controller, r.source, shield.names)), p.redirectTo).firstOrNull()
                ?.takeIf { canBeDealtDamage(act, d.recipient) && canBeDealtDamage(act, it) } ?: return d
            val moved = minOf(has, d.amount)
            if (has - moved <= 0) act.record(Change.EffectRemoved(shield, listOf(Meaning.ShieldUsed)))
            else act.record(Change.EffectUpdated(shield, shield.copy(amountLeft = has - moved)))
            // cr 41, CR 614.9: the same damage, so combat damage too
            redirected += d.copy(recipient = to, amount = moved) to used.toSet()
            return if (d.amount > moved) d.copy(amount = d.amount - moved) else null
        }
        if (p is Prevention.Amount && p.additional != null) {
            val steps = p.additional.steps
            val once = "EventObject(" !in steps.toString()
            // bng sweep, CR 615.10: "If a source would deal damage to you, …": the damage of each of several sources at once is an event of its own
            val key = if (p.perSource) "${r.key}:${d.source}:${d.recipient}" else r.key
            val first = !once || key !in prevented
            prevented[key] = (prevented[key] ?: 0) + d.amount
            // iko chunk 04: the damage it actually prevents, none of damage that can't be prevented (CR 615.5, 615.12), named for "for each 1
            // damage prevented this way"
            val actually = if (cantBePrevented) 0 else ofThis ?: d.amount
            val preventedKey = "$key:prevented"
            prevented[preventedKey] = (prevented[preventedKey] ?: 0) + actually
            // reaudit cr 07, CR 615.13, 603.12: "When damage is prevented this way, …" triggers only when the effect prevented some damage, none
            // of damage that can't be prevented (CR 615.12), and its "that much" is the damage prevented
            val reflexive = steps.isNotEmpty() && steps.all { ((it as? arcanum.api.Step.Do)?.effect) is arcanum.api.Effect.ReflexiveTrigger }
            if (first) afterwards += {
                val c = Cause(r.controller, r.source, key = "prevented:${act.state.nextTimestamp()}", says = Replacements.says(r, steps))
                val amount = when {
                    reflexive -> if (once) prevented[preventedKey] ?: actually else actually
                    once -> prevented[key] ?: d.amount
                    else -> d.amount
                }
                val names = p.bind?.let { r.names.with(it, arcanum.engine.state.NamedValue.Number(if (once) prevented[preventedKey] ?: actually else actually)) } ?: r.names
                if (!reflexive || amount > 0) arcanum.engine.resolution.Steps.run(arcanum.engine.resolution.Scope(act, c, names, instance.copy(amount = amount)), steps)
                else act.recorder.notes += "No damage prevented by ${r.key}, so its \"when damage is prevented this way\" doesn't trigger (CR 615.13)"
            }
        }
        if (p is Prevention.ShieldCounter) {
            // CR 122.1c: the one prevention effect removes a single shield counter however many sources hit at once; also from damage that
            // can't be prevented, which is dealt all the same (CR 615.12, snc sweep)
            if (prevented.put(r.key, 1) == null) act.record(Changes.counters(act.state, p.recipient, CounterKind.Shield, -1))
            return if (cantBePrevented) d else null
        }
        if (cantBePrevented) return d
        val left = when (p) {
            is Prevention.Protection -> 0
            is Prevention.ShieldCounter -> 0
            is Prevention.Amount -> ofThis?.let { d.amount - it } ?: 0
            is Prevention.Shield -> {
                val shield = act.state.effects[p.effect] ?: return d
                val has = shield.amountLeft ?: return d
                // reaudit cr 07, CR 615.7: no more than this damage's share of a shield hit by several sources at once
                val stopped = minOf(has, d.amount, share ?: has)
                if (stopped <= 0) return d
                if (has - stopped <= 0) act.record(Change.EffectRemoved(shield, listOf(Meaning.ShieldUsed)))
                else act.record(Change.EffectUpdated(shield, shield.copy(amountLeft = has - stopped)))
                p.additional?.let { afterShield(act, r, p, it.steps, stopped, instance, afterwards, prevented) }
                d.amount - stopped
            }
        }
        return if (left > 0) d.copy(amount = left) else null
    }

    /** bng, CR 615.5, 615.7: the additional effect of shield [r] ("If damage is prevented this way, …"), queued in [afterwards] once for all the damage it
     * prevents of the event ([stopped] of this part of it; [prevented] adds them up by effect). */
    private fun afterShield(
        act: Act, r: Replacement, p: Prevention.Shield, steps: List<arcanum.api.Step>, stopped: Int, instance: TriggerEvent,
        afterwards: MutableList<() -> Unit>, prevented: MutableMap<String, Int>,
    ) {
        val key = "${r.key}:prevented"
        val before = prevented[key]
        prevented[key] = (before ?: 0).plusSaturated(stopped)
        if (before != null) return
        afterwards += {
            val total = prevented.getValue(key)
            val names = p.bind?.let { r.names.with(it, NamedValue.Number(total)) } ?: r.names
            act.recorder.notes += "Shield ${r.key} of ${r.controller} prevented $total of the event's damage, and does its additional effect (CR 615.5)"
            val cause = Cause(r.controller, r.source, key = "prevented:${act.state.nextTimestamp()}", says = Replacements.says(r, steps))
            arcanum.engine.resolution.Steps.run(arcanum.engine.resolution.Scope(act, cause, names, instance.copy(amount = total)), steps)
        }
    }

    // ---- Life (CR 119)

    /** [player] gains [amount] life (CR 119.3) unless they can't (CR 119.7); returns the life actually gained. */
    fun gainLife(act: Act, cause: Cause?, player: PlayerId, amount: Int): Int =
        lifeGain(act, cause, player, amount)?.let { makeGain(act, player, it) } ?: 0

    // cr 40
    /** The life one source has a player gain, after its replacements (CR 119.10), not yet gained ([makeGain]). */
    private class LifeGain(val amount: Int, val linked: List<WaitingTrigger>)

    private fun makeGain(act: Act, player: PlayerId, gain: LifeGain): Int {
        if (gain.amount > 0) act.record(Changes.life(act.state, player, gain.amount, listOf(Meaning.LifeGained)))
        Replacements.addLinked(act, gain.linked)
        return gain.amount
    }

    /** What [player] would gain of [amount] life after the replacements of that gain; null when they can't gain any. */
    private fun lifeGain(act: Act, cause: Cause?, player: PlayerId, amount: Int): LifeGain? {
        if (amount <= 0 || act.state.player(player).lost) return null
        if (act.view().players[player]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantGainLife }) return null
        act.actionsBegun++
        val linked = mutableListOf<WaitingTrigger>()
        val final = Replacements.apply(act, cause, amount, player, null,
            proposed = { n -> Changes.life(act.state, player, n, listOf(Meaning.LifeGained)) },
            modify = { n, r, _ -> modifyAmount(act, n, r) },
            instead = { r, instance -> runInstead(act, r, instance) }, linked = linked) ?: 0
        return LifeGain(final.coerceAtLeast(0), linked)
    }

    /** [player] loses [amount] life (CR 119.3); returns the life actually lost. */
    fun loseLife(act: Act, cause: Cause?, player: PlayerId, amount: Int, meanings: List<Meaning> = listOf(Meaning.LifeLost)): Int =
        reduceLife(act, cause, player, listOfNotNull(lifeLoss(act, cause, player, amount, meanings)))

    /** mid fixes: one source's loss of life, after the replacements of that source's loss (CR 119.10), not yet made ([reduceLife]). */
    class LifeLoss(val amount: Int, val meanings: List<Meaning>, val linked: List<WaitingTrigger>)

    /** The loss of [amount] life [player] would have from one source after its replacements (doubling, "instead", CR 119.10, 614.1a); null:
     * none. The replacements of their life total being reduced wait for the whole event ([reduceLife]). */
    private fun lifeLoss(act: Act, cause: Cause?, player: PlayerId, amount: Int, meanings: List<Meaning>): LifeLoss? {
        if (amount <= 0 || act.state.player(player).lost) return null
        // mh3: CR 119.8
        if (cantLoseLife(act, player)) return null
        act.actionsBegun++
        val linked = mutableListOf<WaitingTrigger>()
        val final = Replacements.apply(act, cause, amount, player, null,
            proposed = { n -> Changes.life(act.state, player, -n, meanings) },
            modify = { n, r, _ -> modifyAmount(act, n, r) },
            instead = { r, instance -> runInstead(act, r, instance) }, linked = linked,
            skip = { r, _ -> r.mechanic.event is arcanum.api.EventPattern.LifeTotalReduced }) ?: 0
        return LifeLoss(final, meanings, linked)
    }

    /**
     * mid fixes: [player] loses the life of [losses], those of one event (several sources' combat damage at once, CR 510.2), each recorded
     * as its own loss (CR 119.10), unless an "instead" replacement of their life total being reduced by them all applies ("If your life
     * total would be reduced to 0 or less, instead …", CR 614.1a, [EventPattern.LifeTotalReduced]): then none of it is lost. Returns the
     * life lost. [gained]: the life the same event has them gain (lifelink, CR 120.4d), which the reduction is what is left after.
     */
    private fun reduceLife(act: Act, cause: Cause?, player: PlayerId, losses: List<LifeLoss>, byDamage: Boolean = false, gained: Int = 0): Int {
        val total = losses.sumSaturated { it.amount.coerceAtLeast(0) }
        // mh1 chunk 06a: a replacement of a reduction by damage only ("damage that would reduce your life total …", CR 120.3a) leaves other
        // losses alone
        fun applies(r: Replacement) = (r.mechanic.event as? arcanum.api.EventPattern.LifeTotalReduced)?.let { !it.byDamage || byDamage } == true
        var replaced = false
        var final = total
        if (total > 0 && Replacements.candidates(act, cause).any { applies(it) }) {
            val linked = mutableListOf<WaitingTrigger>()
            val life = act.state.player(player).life.plusSaturated(gained)
            // mh1 chunk 06a: "… reduces it to 1 instead": the reduction leaves that much life (CR 614.1a)
            val result = Replacements.apply(act, cause, total, player, null,
                proposed = { n -> Changes.life(act.state, player, gained - n, listOf(Meaning.LifeLost)) },
                modify = { n, r, _ -> r.mechanic.modify.filterIsInstance<Modification.ReduceLifeTo>().fold(n) { a, m -> minOf(a, (life - m.life).coerceAtLeast(0)) } },
                instead = { r, instance -> runInstead(act, r, instance) }, linked = linked,
                skip = { r, _ -> !applies(r) })
            replaced = result == null
            final = result ?: 0
            Replacements.addLinked(act, linked)
        }
        // mh1 chunk 06a: a smaller reduction takes off the last sources' losses first; each loss stays its own (CR 119.10)
        var left = final
        if (!replaced) losses.forEach { val amount = minOf(it.amount, left); if (amount > 0) { left -= amount; act.record(Changes.life(act.state, player, -amount, it.meanings)) } }
        losses.forEach { Replacements.addLinked(act, it.linked) }
        return if (replaced) 0 else final
    }

    /**
     * aer chunk 02: [player] would lose the game for [reason] (CR 104.3): the loss, for the caller to record, or null when a replacement took its
     * place ("If you would lose the game, instead …", CR 614.1a, [arcanum.api.EventPattern.LoseGame]) and its instructions have run.
     */
    fun loss(act: Act, cause: Cause?, player: PlayerId, reason: arcanum.engine.setup.LossReason): Change.Lost? {
        val linked = mutableListOf<WaitingTrigger>()
        val lost = Replacements.apply(act, cause, Change.Lost(player, null, reason), player, null, proposed = { it }, modify = { lost, _, _ -> lost },
            instead = { r, instance -> runInstead(act, r, instance) }, linked = linked)
        Replacements.addLinked(act, linked)
        return lost
    }

    /** mh3: [player] can't lose life (CR 119.8). */
    fun cantLoseLife(act: Act, player: PlayerId): Boolean =
        act.view().players[player]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantLoseLife }

    /** [player] pays [amount] life (CR 119.4): they lose that much life, so replacements of life loss and "whenever you
     * lose life" apply; the payment is made whatever the replacements do to the loss. Returns the life actually lost. */
    fun payLife(act: Act, cause: Cause?, player: PlayerId, amount: Int): Int =
        loseLife(act, cause, player, amount, listOf(Meaning.LifePaid, Meaning.LifeLost))

    /** khm chunk 08: [n] divided as [mod] says, rounded down or up (CR 107.1a). */
    private fun divide(n: Int, mod: Modification.DivideAmount): Int = if (mod.roundUp) n.plusSaturated(mod.divisor - 1) / mod.divisor else n / mod.divisor

    /** One replacement's change to an amount (doubling, "plus one", skipping: null). */
    fun modifyAmount(act: Act, n: Int, r: Replacement): Int? {
        var amount = n
        val e = Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names))
        r.mechanic.modify.forEach { mod ->
            amount = when (mod) {
                Modification.Skip -> return null
                is Modification.MultiplyAmount -> amount.timesSaturated(mod.factor)
                // khm chunk 08: "half that many …, rounded down" (CR 107.1a)
                is Modification.DivideAmount -> divide(amount, mod)
                is Modification.AddAmount -> amount.plusSaturated(e.modifier(mod.amount))
                else -> amount
            }
        }
        return amount
    }

    // ---- Counters (CR 122)

    /** Puts [amount] counters of [kind] on [holder] (CR 122.6), after replacements ("one more", "twice that many");
     * returns how many were put. */
    fun putCounters(act: Act, cause: Cause?, holder: TargetRef, kind: CounterKind, amount: Int, meanings: List<Meaning> = emptyList(), putter: PlayerId? = null): Int =
        proposeCounters(act, cause, holder, kind, amount, meanings, putter)?.invoke() ?: 0

    // cr 67
    /** Counters of [kind] to put on [holder], [amount] of them, for [putCountersTogether]. */
    class CountersPut(val cause: Cause?, val holder: TargetRef, val kind: CounterKind, val amount: Int)

    /** Puts the counters of each of [puts] at once (CR 608.2e, f): what replaces or forbids each is judged before any is put. Returns how many each put. */
    fun putCountersTogether(act: Act, puts: List<CountersPut>): List<Int> =
        puts.map { proposeCounters(act, it.cause, it.holder, it.kind, it.amount) }.map { it?.invoke() ?: 0 }

    /** Works out what [putCounters] puts, after replacements, and gives what puts it and says how many; null when none can be put at all. */
    private fun proposeCounters(act: Act, cause: Cause?, holder: TargetRef, kind: CounterKind, amount: Int, meanings: List<Meaning> = emptyList(),
                                putter: PlayerId? = null): (() -> Int)? {
        // cr 52: [putter] puts them where that isn't who controls the effect
        fun by(c: Change.Counters): Change = if (cause == null) c else c.causedBy(arcanum.engine.change.CausedBy(cause.source, null, putter ?: cause.controller, cause.item?.id))
        if (amount <= 0) return null
        if (holder is TargetRef.Object && act.obj(holder.id) == null) return null
        // one: "you can't get additional poison counters this turn" (CR 101.2: a "can't" wins)
        if (holder is TargetRef.Player && act.view().players[holder.id]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantGetCounters(kind) }) return null
        // cr 47, CR 118.11, 118.12: put as far as "if you do" asks, though replacements leave none of them; not where an effect says they can't be put
        if (canPutCounters(act, cause, holder, kind)) act.actionsBegun++
        val affected = when (holder) {
            is TargetRef.Player -> holder.id
            is TargetRef.Object -> act.controllerOf(holder.id) ?: act.state.turn.active
        }
        val linked = mutableListOf<WaitingTrigger>()
        val final = Replacements.apply(act, cause, amount, affected, (holder as? TargetRef.Object)?.id,
            // blb: the proposed change names its cause, for "counters you would put" (EventPattern.CountersPut.causedBy)
            // fdn: and whether it is paid as a cost (EventPattern.CountersPut.byEffect)
            proposed = { n -> by(Changes.counters(act.state, holder, kind, n, meanings.filter { it == arcanum.engine.change.Meaning.Paid })) },
            modify = { n, r, _ -> modifyAmount(act, n, r) },
            instead = { r, instance -> runInstead(act, r, instance) }, linked = linked) ?: 0
        return {
            // fra: the counters put name their cause too ("whenever you put one or more loyalty counters on a planeswalker")
            if (final > 0) act.record(by(Changes.counters(act.state, holder, kind, final, meanings)))
            Replacements.addLinked(act, linked)
            final.coerceAtLeast(0)
        }
    }

    // cr 08
    /** Whether counters of [kind] can be put on [holder] (CR 122.5): no effect says they can't ("can't have counters put on it"). */
    fun canPutCounters(act: Act, cause: Cause?, holder: TargetRef, kind: CounterKind): Boolean {
        // hou sweep: a player who can't get them, as [putCounters]
        if (holder is TargetRef.Player && act.view().players[holder.id]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantGetCounters(kind) }) return false
        val one = Changes.counters(act.state, holder, kind, 1, emptyList()).let { c ->
            if (cause == null) c else c.causedBy(arcanum.engine.change.CausedBy(cause.source, null, cause.controller, cause.item?.id)) }
        return Replacements.candidates(act, cause).none { r -> !r.mechanic.optional && Modification.Skip in r.mechanic.modify && Replacements.matches(act, r, one).isNotEmpty() }
    }

    /** Removes up to [amount] counters of [kind] from [holder]; returns how many were removed. */
    fun removeCounters(act: Act, holder: TargetRef, kind: CounterKind, amount: Int, meanings: List<Meaning> = emptyList()): Int {
        val has = when (holder) {
            is TargetRef.Object -> act.obj(holder.id)?.counters(kind) ?: 0
            is TargetRef.Player -> act.state.player(holder.id).counters(kind)
        }
        val n = minOf(has, amount)
        if (n > 0) act.record(Changes.counters(act.state, holder, kind, -n, meanings))
        return n
    }

    /**
     * Removes [amount] counters from object [id]: of [kind], or, with [kind] null ("remove up to three counters from target
     * creature"), counters of any kinds [chooser] chooses one at a time as the effect applies (CR 608.2d, 609.3: no choice when
     * one kind is there or every counter goes; [counted]: see [removeChosenCountersAmong]). Returns the number removed.
     */
    fun removeChosenCounters(act: Act, chooser: PlayerId, source: ObjectId?, id: ObjectId, kind: CounterKind?, amount: Int,
                             meanings: List<Meaning> = emptyList(), counted: Boolean = false): Int {
        if (kind != null) return removeCounters(act, TargetRef.Object(id), kind, amount, meanings)
        val total = act.obj(id)?.counters?.sumOf { maxOf(it.count, 0) } ?: 0
        return removeChosenCountersAmong(act, chooser, source, listOf(id), minOf(amount, total), distributed = false, meanings, counted = counted)
    }

    /**
     * Removes exactly [amount] counters of any kinds (rna: of [kind] only, when given) from each of [ids] (or, [distributed], from among
     * them), [chooser] picking each counter where there is a choice ([arcanum.engine.casting.CounterCosts], CR 118.3, 608.2d). Removes
     * nothing when there aren't enough. [counted]: the text says how many ("a counter", "two counters"), so a [chooser] who is asked every choice
     * ([Act.asksEvery]) picks each, not when it says all of them. Returns the number removed.
     */
    fun removeChosenCountersAmong(act: Act, chooser: PlayerId, source: ObjectId?, ids: List<ObjectId>, amount: Int, distributed: Boolean,
                                  meanings: List<Meaning> = emptyList(), kind: CounterKind? = null, counted: Boolean = false): Int {
        val picks = mutableListOf<String>()
        while (true) {
            when (val progress = arcanum.engine.casting.CounterCosts.progress(act.state, ids, amount, distributed, picks, kind, counted && act.asksEvery(chooser)) { id ->
                act.view()[id]?.characteristics?.name ?: id.toString()
            }) {
                is arcanum.engine.casting.CounterCosts.Progress.Ask ->
                    picks += act.chooseOption(chooser, source, progress.labels, text = "Choose a counter to remove")
                is arcanum.engine.casting.CounterCosts.Progress.Done ->
                    return progress.removals.sumOf { (id, k, count) -> removeCounters(act, TargetRef.Object(id), k, count, meanings) }
                arcanum.engine.casting.CounterCosts.Progress.Unpayable -> return 0
            }
        }
    }

    // ---- Tapping (CR 701.26)

    fun tap(act: Act, ids: List<ObjectId>, tapped: Boolean, meanings: List<Meaning> = emptyList(), cause: Cause? = null): List<ObjectId> = act.recorder.tapsTogether {
        ids.distinct().filter { act.obj(it)?.zone == Zone.Battlefield && act.obj(it)?.tapped != tapped }.filter {
            // msh: "can't become untapped"
            tapped || act.view()[it]?.has { m -> m == Mechanic.CantBecomeUntapped } != true
        }.filter {
            // CR 122.1d: a permanent with a stun counter that would become untapped loses a stun counter instead
            if (tapped || act.obj(it)!!.counters(CounterKind.Stun) == 0) true else {
                act.record(Changes.counters(act.state, TargetRef.Object(it), CounterKind.Stun, -1))
                false
            }
        }.onEach {
            // woe: the tap names the player who did it (EventPattern.Tap.by, CR 701.26a)
            act.record(Changes.tap(act.state, it, tapped, meanings).let { c ->
                if (cause == null) c else c.causedBy(arcanum.engine.change.CausedBy(cause.source, null, cause.controller, cause.item?.id)) })
        }
    }

    // reaudit cr 16
    /** CR 800.4b: whether [m] would put its object onto the battlefield or the Stack under the control of a player who has left the game:
     * it stays in its zone. */
    private fun underLeftPlayer(act: Act, m: PlannedMove): Boolean = (m.to == Zone.Battlefield || m.to == Zone.Stack) &&
        (m.controller ?: act.obj(m.id)?.owner)?.let { act.state.hasLeft(it) } == true

    // ---- Tokens (CR 111)

    /**
     * Creates [count] tokens with the copiable values [values] (one face, or a copy's layout and all its faces with the face
     * up, CR 707.8a, 709.5b) under [controller]'s control as one event (CR 111.2), after replacements on creating tokens
     * ("twice that many", "those tokens plus …", CR 614.1) and on entering. Their card ids are name-based from [cause]
     * (D35). Returns the new ids.
     *
     * [fromSpellCopy]: a copy of a permanent spell becoming a token as it resolves (CR 111.13, 608.3f, 707.10f), with
     * the copy's facts; it isn't "created", so replacements and triggers on creating tokens don't see it.
     *
     * [withCounters]: counters each token enters with by the effect itself ("an Incubator token that enters with N +1/+1 counters on it",
     * CR 701.53a), put on it as it enters with any others, so replacements on putting counters see them (CR 122.6).
     *
     * [defaultController]: with [fromSpellCopy], the player who put the copy on the Stack, its owner, when another gained control of it
     * ([PlannedMove.defaultController]).
     *
     * [attacking], [memory]: as in [TokenRequest].
     */
    fun createTokens(
        act: Act, cause: Cause, values: arcanum.engine.state.CopiableValues, count: Int, controller: PlayerId, tapped: Boolean = false,
        attachTo: TargetRef? = null, fromSpellCopy: arcanum.engine.state.CastFacts? = null, withCounters: List<Pair<CounterKind, Int>> = emptyList(),
        defaultController: PlayerId? = null, attacking: ((PlayerId) -> TargetRef?)? = null, memory: Bindings = Bindings.EMPTY,
    ): List<ObjectId> = createTokensTogether(act, cause, listOf(TokenRequest(values, count, controller, tapped, attachTo, withCounters, defaultController,
        attacking = attacking, memory = memory)), fromSpellCopy).single()

    /** One creation of [count] tokens with [values] under [controller]'s control, for [createTokensTogether]. */
    class TokenRequest(
        val values: arcanum.engine.state.CopiableValues, val count: Int, val controller: PlayerId, val tapped: Boolean = false,
        val attachTo: TargetRef? = null, val withCounters: List<Pair<CounterKind, Int>> = emptyList(), val defaultController: PlayerId? = null,
        /** akh chunk 04: the marks each token has as it is created (embalmed, CR 702.128b), before the replacements of its entering (CR 614.12). */
        val marks: List<arcanum.api.ObjectMark> = emptyList(),
        // cr 55
        /** For tokens created attacking (CR 508.4): what each one attacks, asked with its controller once for each token. */
        val attacking: ((PlayerId) -> TargetRef?)? = null,
        /** What a permanent spell keeps for the permanent it becomes, of the spell a copy of one was (CR 400.7d, 707.10). */
        val memory: Bindings = Bindings.EMPTY,
        // m14 sweep
        /** As [PlannedMove.attachAmong], for each token. */
        val attachAmong: List<TargetRef> = emptyList(),
        // bng chunk 05a
        /** The attacking creature they are created blocking (CR 509.4). */
        val blocking: ObjectId? = null,
    )

    /** The tokens of one player's [TokenRequest]s as they will be created, replacements applied. */
    private class PreparedTokens(
        val tokens: List<GameObject>, val entersAs: Map<ObjectId, List<Mechanic>>, val forms: Map<ObjectId, List<CopyException>>, val linked: List<WaitingTrigger>,
        /** trk: tokens a replacement has enter attacking (CR 508.4). */
        val entersAttacking: List<ObjectId> = emptyList(),
        /** cr 44: the counters other players put on them ([Placed.countersBy]). */
        val countersBy: Map<ObjectId, List<arcanum.engine.change.CountersPutBy>> = emptyMap(),
        /** cr 46: the copy effects they enter with that last only for a while. */
        val copying: Map<ObjectId, List<LastingCopy>> = emptyMap(),
        /** cr 64: which of the event's requests each is of. */
        val requestOf: Map<ObjectId, Int> = emptyMap(),
    )

    // cr 64
    /** [count] tokens with [values] that would be created, as part of the event's request number [request]. */
    private data class TokenSpecs(val values: arcanum.engine.state.CopiableValues, val count: Int, val request: Int)

    /** cr 46: a token entering as a copy of [of] with [except], for [duration] only ("become a copy … until end of turn", CR 707.5, 614.12). */
    private class LastingCopy(val of: ObjectId, val except: List<CopyException>, val duration: Duration)

    /**
     * Creates the tokens of every one of [requests] as one event (CR 608.2f: "for each of them, create a token", "each player
     * creates …" are processed simultaneously; CR 111.2). cr 64: what replaces creating tokens applies once to all those one player would create (CR 614.5,
     * 701.7a: "those tokens plus an additional Food token" adds one Food), and the players make their choices about theirs in APNAP order (CR 616.1, 101.4).
     * Returns the new ids per request, in order, a token added by a replacement with the first request it was added to.
     */
    fun createTokensTogether(
        act: Act, cause: Cause, requests: List<TokenRequest>, fromSpellCopy: arcanum.engine.state.CastFacts? = null,
    ): List<List<ObjectId>> {
        var skip = 0
        val order = act.state.apnap()
        val eventUses = mutableSetOf<arcanum.engine.state.EffectId>()
        val added = mutableSetOf<String>()
        // reaudit cr 16, CR 800.4b, d: no token is created under the control of a player who has left the game
        val prepared = requests.withIndex().filter { (_, r) -> r.count > 0 && !act.state.hasLeft(r.controller) }
            .groupBy { (_, r) -> r.controller to (r.defaultController ?: r.controller) }.entries
            .sortedBy { (of, _) -> order.indexOf(of.first).let { if (it < 0) order.size else it } }
            .mapNotNull { (_, theirs) -> prepareTokens(act, cause, theirs, fromSpellCopy, skip, eventUses, added)
                ?.also { p -> skip = (p.tokens.maxOf { it.timestamp } - act.state.nextTimestamp() + 1).toInt() } }
        Replacements.endEvent(act, eventUses)
        val made = prepared.flatMap { p -> p.tokens.map { p.requestOf.getValue(it.id) to it } }.groupBy({ it.first }, { it.second })
        val all = stampedInTurnOrder(act, requests.indices.flatMap { made[it].orEmpty() })
        if (all.isEmpty()) return requests.map { emptyList() }
        val start = act.state.battlefield.size
        // reaudit cr 10, CR 613.2a: what an "as ~ enters" ability made one is there as it enters, as for a card
        var stamp = all.maxOf { it.timestamp }
        // cr 46: so is what it is a copy of for a while
        prepared.forEach { p -> p.tokens.forEach { t -> p.copying[t.id].orEmpty().forEach { copy -> stamp += 1
            act.record(Change.EffectAdded(lockedEffect("E$stamp", listOf(Mechanic.CopyOf(Objects.Bound(COPIED), copy.except)), t.id, t.controller ?: t.owner, stamp, act,
                Bindings.EMPTY.with(COPIED, NamedValue.Objects(listOf(copy.of))), copied = arcanum.engine.view.Copiable(act.state).forCopyEffect(copy.of), duration = copy.duration))) } } }
        prepared.forEach { p -> p.tokens.forEach { t -> p.forms[t.id]?.let { form -> stamp += 1
            act.record(Change.EffectAdded(formEffect("E$stamp", form, t.id, t.controller ?: t.owner, stamp, act))) } } }
        // cr 46, cr 47, CR 603.6a, 603.6b, 614.12: and what a replacement effect has it enter as (riot's haste, "enters as a Mutant in addition to its
        // other types"): what triggers on its entering sees it
        val effects = mutableListOf<EffectId>()
        prepared.forEach { p -> p.tokens.forEach { t -> p.entersAs[t.id]?.let { mechanics -> stamp += 1
            effects += EffectId("E$stamp")
            act.record(Change.EffectAdded(lockedEffect("E$stamp", mechanics, t.id, t.controller ?: t.owner, stamp, act))) } } }
        // reaudit cr 13, CR 111.13, 400.7a, 110.2b: a copy of a permanent spell becoming a token: what effects of resolved spells and abilities
        // changed of the copy, or the control they gave of it, goes on applying to the token, as it enters
        if (fromSpellCopy != null) cause.item?.id?.takeIf { it is ObjectId.StackItem }?.let { copy ->
            val token = all.singleOrNull()?.id ?: return@let
            followingCopy(act, copy, token).forEach { act.record(it) }
            // cr 47, CR 400.7c, 609.7a: what prevents or replaces damage from the copy goes on applying to the token's
            act.state.effects.values.filter { e -> e.mechanics.any { it is Mechanic.Prevention || it is Mechanic.Replacement } }.forEach { e ->
                val names = e.names.values.mapValues { (_, v) -> if (v is NamedValue.Objects && copy in v.ids) v.copy(ids = v.ids + token) else v }
                if (names != e.names.values) act.record(Change.EffectUpdated(e, e.copy(names = e.names.copy(values = names))))
            }
        }
        // cr 42, CR 110.2b: a copy another player gained control of entered under that player by the effect that goes on applying to it; by default it is
        // under who put it on the Stack; cr 48, CR 608.3a: who never controlled the token (its controlSince stays the other player's)
        val byDefault = requests.singleOrNull()?.let { r -> r.defaultController?.let { p -> all.map { t ->
            if (t.controller == r.controller) t.copy(controller = p) else t } } } ?: all
        val countersBy = prepared.flatMap { it.countersBy.entries }.associate { it.key to it.value }
        // cr 62, CR 506.3a, b, f: the tokens as they will exist, each a creature of the attacking player's or not: one that isn't has nothing to attack chosen
        val there by lazy { arcanum.engine.casting.Snapshot(act.state.deepCopy().also { it.apply(Change.Created(byDefault.mapIndexed { i, o -> Placed(o, start + i) })) }) }
        val toAttack = prepared.flatMapTo(HashSet()) { it.entersAttacking }
        val attackers = requests.flatMapIndexed { i, r ->
            made[i]?.let { tokens -> tokensAttacking(act, cause, tokens, toAttack, r.attacking) { arcanum.engine.combat.Combat.canBeAttacker(there, it) } }.orEmpty() }
        // bng sweep, CR 723.3a, c: a token that enters prepared becomes it as a card does, with its prepare spell's copy
        fun castsCopy(mark: arcanum.api.ObjectMark) = arcanum.api.MarkRules.of(mark).permission == arcanum.api.MarkPermission.CastCopy
        act.recorder.entersWith {
            act.record(Change.Created(byDefault.mapIndexed { i, o -> Placed(if (o.marks.any(::castsCopy)) o.copy(marks = o.marks.filterNot(::castsCopy)) else o, start + i, countersBy[o.id].orEmpty()) },
                if (fromSpellCopy != null) listOf(Meaning.Resolved, Meaning.Entered) else listOf(Meaning.TokenCreated, Meaning.Entered)))
            entersAttacking(act, attackers)
            // bng chunk 05a: recorded once they are on the battlefield, so "becomes blocked by a creature" sees them (CR 509.3d)
            requests.forEachIndexed { i, r -> r.blocking?.let { attacker -> made[i].orEmpty().forEach { entersBlocking(act, it.id, attacker, it.controller ?: it.owner) } } }
            byDefault.forEach { o -> o.marks.filter(::castsCopy).forEach { setMark(act, o.id, it, true) } }
        }
        arcanum.engine.resolution.Effects.leaveOutNotGained(act, effects)
        prepared.forEach { p -> Replacements.addLinked(act, p.linked) }
        // CR 715.3a, b, 111.6: a Saga token enters with its lore counters, as a Saga card does
        sagasEnter(act, cause, all.map { it.id })
        return requests.indices.map { i -> made[i].orEmpty().map { it.id } }
    }

    /** Those of [attackers], just put onto the battlefield, that can be attacking creatures are (CR 508.4): a creature and no battle, under the attacking
     * player's control; anything else never is one (CR 506.3a, b, f). Recorded with their entering ([arcanum.engine.change.Recorder.entersWith]), so what
     * triggers on it finds them attacking ("if it's attacking", CR 603.4). */
    private fun entersAttacking(act: Act, attackers: List<arcanum.engine.state.Attacker>) {
        if (attackers.isEmpty()) return
        val combat = arcanum.engine.combat.Combat.toEnter(act.state) ?: return
        val snap = arcanum.engine.casting.Snapshot(act.state)
        val able = attackers.filter { arcanum.engine.combat.Combat.canBeAttacker(snap, it.id) }
        if (able.isNotEmpty()) act.record(Change.Combat(act.state.combat, arcanum.engine.combat.Combat.withAttackers(combat, able)))
    }

    /** [id], just put onto the battlefield under [controller]'s control, is blocking [attacking] (CR 509.4, 509.1h), when it can be: that creature still
     * attacks and [controller] is the defending player for it (CR 506.3e, 509.4a), and [id] is a creature and no battle (CR 506.3a, f). */
    private fun entersBlocking(act: Act, id: ObjectId, attacking: ObjectId, controller: PlayerId) {
        val combat = act.state.combat ?: return
        if (!arcanum.engine.combat.Combat.belongsInCombat(arcanum.engine.casting.Snapshot(act.state), id, controller)) return
        val attacker = combat.attackers.firstOrNull { it.id == attacking } ?: return
        // cr 95, CR 506.3e, 506.4c: once the planeswalker or battle it attacked was removed from combat it attacks nothing, whoever defended against it
        if (attacker.targetRemoved) return
        if ((attacker.defender ?: arcanum.engine.combat.Battles.defender(act.state, act.board(), attacker.target)) != controller) return
        // cr 33, CR 702.22h: the attacker's whole band becomes blocked by it
        val blocker = arcanum.engine.combat.Banding.blocks(combat, arcanum.engine.state.Blocker(id, listOf(attacker.id), controller))
        act.record(Change.Combat(combat, combat.copy(
            attackers = combat.attackers.map { if (it.id in blocker.attackers) it.copy(blocked = true) else it },
            blockers = combat.blockers + blocker)))
    }

    // cr 55
    /**
     * Those of [tokens], created together, that enter attacking (CR 508.4): those a replacement has do so ([entering]: "instead it enters tapped and attacking"; trk), each
     * attacking what its controller chooses, and with [attacking] every other one what that says, where one still can
     * ([arcanum.engine.combat.Combat.canEnterAttacking]); not declared as attackers. They become attackers as they are created ([entersAttacking]).
     */
    private fun tokensAttacking(
        act: Act, cause: Cause, tokens: List<GameObject>, entering: Set<ObjectId>, attacking: ((PlayerId) -> TargetRef?)?, canBeAttacker: (ObjectId) -> Boolean,
    ): List<arcanum.engine.state.Attacker> {
        if (arcanum.engine.combat.Combat.toEnter(act.state) == null) return emptyList()
        fun attack(token: GameObject, target: (PlayerId) -> TargetRef?): arcanum.engine.state.Attacker? =
            if (!canBeAttacker(token.id)) null else target(token.controller ?: token.owner)?.takeIf { arcanum.engine.combat.Combat.canEnterAttacking(act, it) }
                ?.let { arcanum.engine.combat.Combat.attacker(act.state, act.board(), token.id, it) }
        return tokens.filter { it.id in entering }
            .mapNotNull { t -> attack(t) { arcanum.engine.resolution.Effects.chosenAttackTarget(act, it, cause.source) } } +
            (if (attacking == null) emptyList() else tokens.filter { it.id !in entering }.mapNotNull { attack(it, attacking) })
    }

    // cr 48
    /** What has the effects on [copy], a copy of a permanent spell, apply to [token], what it becomes, too (CR 111.13, 400.7a). */
    private fun followingCopy(act: Act, copy: ObjectId, token: ObjectId): List<Change.EffectUpdated> =
        act.state.effects.values.filter { it.locked?.contains(copy) == true }.map { e -> Change.EffectUpdated(e, e.copy(locked = e.locked.orEmpty() + token)) }

    /** reaudit cr 10, CR 613.7m: [tokens] created together with their timestamps in APNAP order of their controllers, one player's as created. */
    private fun stampedInTurnOrder(act: Act, tokens: List<GameObject>): List<GameObject> {
        if (tokens.distinctBy { it.controller }.size < 2) return tokens
        val order = act.state.apnap()
        val stamps = tokens.map { it.timestamp }.sorted()
        val stampOf = tokens.sortedBy { t -> order.indexOf(t.controller).let { if (it < 0) order.size else it } }.mapIndexed { i, t -> t.id to stamps[i] }.toMap()
        return tokens.map { t -> val stamp = stampOf.getValue(t.id)
            t.copy(timestamp = stamp, counters = t.counters.map { it.copy(timestamp = stamp) }) }
    }

    /** reaudit cr 10, CR 613.7m, 101.4: [ids] in the order they get new timestamps when they get them together (attached, transformed, turned face up or
     * down): the active player's first, then each other player's in turn order, one player's as given. */
    fun inTimestampOrder(state: arcanum.engine.state.GameState, ids: List<ObjectId>, controllerOf: (ObjectId) -> PlayerId?): List<ObjectId> {
        if (ids.size < 2) return ids
        val order = state.apnap()
        return ids.sortedBy { id -> order.indexOf(controllerOf(id) ?: state.obj(id)?.owner).let { if (it < 0) order.size else it } }
    }

    /** cr 41: a token entering as its replacement effects make it so far ([prepareTokens]): [o] with the counters it enters with, those another player
     * puts on it ([countersBy], CR 122.6a), the effects ([entersAs]) and the form it enters with, and whether it enters attacking (CR 508.4). */
    private data class TokenEntering(
        val o: GameObject, val entersAs: List<Mechanic> = emptyList(), val form: List<CopyException> = emptyList(),
        val countersBy: List<Triple<CounterKind, Int, PlayerId>> = emptyList(), val attacking: Boolean = false,
        /** As [PlannedMove.marksIfPut]. */
        val marksIfPut: List<Triple<arcanum.api.ObjectMark, CounterKind, PlayerId>> = emptyList(),
    ) {
        /** The token as it will be on the battlefield so far (CR 614.12): with all the counters it enters with, one entry for each kind. */
        fun there(): GameObject = o.copy(counters = (o.counters.map { it.kind to it.count } + countersBy.map { it.first to it.second })
            .groupBy({ it.first }, { it.second }).map { (kind, ns) -> CounterEntry(kind, ns.sum(), o.timestamp) }.filter { it.count > 0 })
    }

    /** cr 41: [token] once [r], a replacement of its entering, has applied to it (CR 614.1c, 616.1f); null: it doesn't enter. */
    private fun modifyTokenEntering(act: Act, token: TokenEntering, r: Replacement, board: arcanum.engine.query.Board): TokenEntering? {
        // gtc: "this creature" of another permanent's replacement is that permanent (Master Biomancer's power)
        val e = Evaluator(board, Context(you = r.controller, self = r.source ?: token.o.id, names = r.names,
            enteringMemory = token.o.linked.takeIf { r.source == token.o.id && it.values.isNotEmpty() }))
        var now = token
        for (mod in r.mechanic.modify) {
            val o = now.o
            now = when (mod) {
                Modification.EntersTapped -> now.copy(o = o.copy(tapped = true))
                // reaudit cr 07, CR 614.1d: "Lands you control enter untapped"; cr 41, CR 616.1e: with "enters tapped", the last one applied decides
                Modification.EntersUntapped -> now.copy(o = o.copy(tapped = false))
                is Modification.EntersWithCounters -> if (mod.ifEntersAs.let { it != null && !e.matches(it, o.id) }) now
                    // cr 53, CR 107.1b: a negative number of them is none, and takes nothing from the others it enters with
                    else e.value(mod.amount).let { n -> if (n <= 0) now else now.copy(o = o.copy(counters = o.counters + CounterEntry(mod.kind, n, o.timestamp))) }
                Modification.Skip -> return null
                // ori: "if a creature would enter and it wasn't cast, exile it instead" (CR 701.7b, 614.6): it never enters the battlefield, and a
                // token anywhere else ceases to exist (CR 704.5d), so none is made
                is Modification.ChangeDestination -> if (mod.to.zone == Zone.Battlefield) now else return null
                // cr 22: its own "enters under the control of an opponent of your choice" (CR 616.1b, 614.12a): the player its "as enters" choice of
                // this replacement chose just before, kept on the token's memory
                is Modification.EntersUnderControlOf -> e.with(e.ctx.copy(enteringMemory = o.linked)).players(mod.players).firstOrNull()?.let { p ->
                    now.copy(o = o.copy(controller = p, controlSince = act.state.turn.controlStarts(p))) } ?: now
                is Modification.EntersAs -> now.copy(entersAs = now.entersAs + mod.mechanics)
                is Modification.EntersWithAbilities -> now.copy(entersAs = now.entersAs + Mechanic.GainAbilities(mod.abilities))
                // trk: "instead it enters tapped and attacking" (CR 508.4): chosen as the tokens are created
                Modification.EntersAttacking -> now.copy(attacking = now.attacking || arcanum.engine.combat.Combat.toEnter(act.state) != null)
                // cr 03: "as enters" steps of its own (tribute: an opponent chosen may put counters on it, CR 702.104a, 614.12), run as for a
                // card entering: what they give it (tapped, counters, marks, what was chosen, abilities and effects as it enters) is its
                is Modification.AsEnters -> {
                    val moved = arcanum.engine.resolution.Steps.asEnters(act, r, PlannedMove(o.id, Zone.Battlefield, controller = o.controller ?: o.owner,
                        tapped = o.tapped, memory = o.linked), mod.steps, seen = {
                            // cr 33: the token isn't there yet: on the board as it is by then, with the token as it will exist
                            EnteringBoard(ProposedBoard(act.board(), mapOf(o.id to now.there())), o.id, o.controller ?: o.owner, characteristics = { board.characteristics(o.id) })
                        }) ?: return null
                    now.copy(
                        o = o.copy(tapped = moved.tapped, marks = (o.marks + moved.marks).distinct(), linked = moved.memory,
                            counters = o.counters + moved.counters.filter { it.second > 0 }.map { (kind, n) -> CounterEntry(kind, n, o.timestamp) }),
                        entersAs = now.entersAs + moved.entersAs + listOfNotNull(Mechanic.GainAbilities(moved.abilities).takeIf { moved.abilities.isNotEmpty() }),
                        form = now.form + moved.form, countersBy = now.countersBy + moved.countersBy, marksIfPut = now.marksIfPut + moved.marksIfPut)
                }
                // cr 03: a mark it enters with (echo due, CR 702.30a), as a card's
                is Modification.EntersMarked -> if (Zone.Battlefield !in arcanum.api.MarkRules.of(mod.mark).zones) now
                    else mod.ifPut?.let { now.copy(marksIfPut = now.marksIfPut + Triple(mod.mark, it, r.controller)) }
                        ?: now.copy(o = o.copy(marks = (o.marks + mod.mark).distinct()))
                else -> now
            }
        }
        return now
    }

    /**
     * [createTokensTogether] up to recording the event, for [requests], those of it under one player's control, with their places among all of them; [skip]
     * timestamps are left for tokens prepared before these in the same event. [eventUses]: the per-event shields the whole event uses. cr 64: [added]: the
     * replacements that added a fixed number of tokens to the event, which another player's tokens don't make add them again (CR 614.5).
     */
    private fun prepareTokens(
        act: Act, cause: Cause, requests: List<IndexedValue<TokenRequest>>, fromSpellCopy: arcanum.engine.state.CastFacts?, skip: Int,
        eventUses: MutableSet<arcanum.engine.state.EffectId>, added: MutableSet<String>,
    ): PreparedTokens? {
        val controller = requests.first().value.controller
        val owner = requests.first().value.let { it.defaultController ?: it.controller }
        val requested = requests.associate { (i, r) -> i to r }
        act.actionsBegun++
        val linked = mutableListOf<WaitingTrigger>()
        // D35: from the timestamp, not the cause's key
        val creator = TokenIds.created("token", act.state.nextTimestamp() + skip)
        // rix chunk 03, CR 616.1b, 616.1f: under whose control the tokens would be created is replaced first ("each token that would be created
        // under an opponent's control … is created under your control instead"); the replacements after it see them under that player (a
        // "tokens created under your control" doubler); who creates them still owns them (CR 111.2)
        var under = controller
        val controlApplied = mutableSetOf<String>()
        fun made(f: arcanum.engine.state.CopiableValues, id: ObjectId.Card, timestamp: Long, r: TokenRequest) = GameObject(
            id = id, owner = owner, controller = under,
            zone = Zone.Battlefield, definition = f.definition, face = f.up, token = true, tapped = r.tapped,
            timestamp = timestamp, controlSince = act.state.turn.controlStarts(under), attachedTo = r.attachTo,
            cast = arcanum.engine.state.castFacts(fromSpellCopy), linked = r.memory,
            // akh chunk 04: embalmed as it is created (CR 702.128b), so its own replacements of its entering see it (CR 614.12)
            marks = r.marks.filter { Zone.Battlefield in arcanum.api.MarkRules.of(it).zones }.distinct(),
            statuses = listOfNotNull(arcanum.engine.state.ObjectStatus.GainedInCopying(f.gained).takeIf { f.gained.isNotEmpty() },
                // isd: what its abilities' "Gutter Grime" means: the object that created it, or the original's creator for a copy (CR 201.5a)
                (f.createdBy ?: cause.source)?.let { arcanum.engine.state.ObjectStatus.CreatedBy(it) },
                // CR 707.8a, 712.6: a double-faced copy whose faces are multi-part holds each face's layout and parts
                arcanum.engine.state.ObjectStatus.FaceParts(f.faceParts).takeIf { f.faceParts.isNotEmpty() }).sortedBy { it.key },
        )
        fun planned(specs: List<TokenSpecs>): List<GameObject> {
            var n = 0
            val first = act.state.nextTimestamp() + skip
            return specs.flatMap { spec -> List(spec.count) { spec } }.map { spec ->
                val i = n++
                made(spec.values, ObjectId.Card(TokenIds.token(creator, i), 0), first + i, requested.getValue(spec.request))
            }
        }
        val initially = requests.map { (i, r) -> TokenSpecs(r.values, r.count, i) }
        // cr 64, CR 614.5, 701.7a: one event for all of them, which each replacement applies to once
        val specs = if (fromSpellCopy != null) initially else Replacements.apply(act, cause, initially, controller, null,
            proposed = { s -> Change.Created(planned(s).mapIndexed { i, o -> Placed(o, act.state.battlefield.size + i) }) },
            modify = { s, r, _ ->
                var result: List<TokenSpecs>? = s
                // Whether tokens of these values match the replacement's event ("creature tokens")
                fun matches(spec: TokenSpecs): Boolean {
                    val pattern = r.mechanic.event as? arcanum.api.EventPattern.CreateToken ?: return true
                    val probe = planned(listOf(spec.copy(count = 1))).single()
                    return Evaluator(ProposedBoard(act.board(), mapOf(probe.id to probe)),
                        Context(you = r.controller, self = r.source, names = r.names)).matches(pattern.tokens, probe.id)
                }
                // "That many" (CR 614.1a): the tokens this event would create so far; cr 63: of those the replacement is about
                val e = Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names,
                    event = arcanum.engine.state.TriggerEvent(amount = s.sumSaturated { if (matches(it)) it.count else 0 })))
                var declined = false
                r.mechanic.modify.forEach { mod ->
                    result = when (mod) {
                        Modification.Skip -> null
                        // lci: "three times that many of those tokens" multiplies only the tokens the event names ("creature tokens",
                        // CR 614.1a)
                        is Modification.MultiplyAmount -> result?.map { if (matches(it)) it.copy(count = it.count.timesSaturated(mod.factor)) else it }
                        is Modification.AddAmount -> result?.map { if (matches(it)) it.copy(count = it.count + e.modifier(mod.amount)) else it }
                        // a copy of nothing adds no token (CR 609.3)
                        is Modification.AlsoCreate -> tokenValues(act, e, mod.token)?.let { v -> result?.let { all ->
                            // they come with the first ones it is about, after them
                            val of = (all.firstOrNull(::matches) ?: all.firstOrNull())?.request ?: requests.first().index
                            if (mod.count is arcanum.api.Value.Fixed) added += r.key
                            val at = all.indexOfLast { it.request == of } + 1
                            all.take(at) + TokenSpecs(v, e.value(mod.count), of) + all.drop(at)
                        } } ?: result
                        // fra: the matching tokens are created as another token instead, as many (CR 614.1a); as a copy of nothing, none (CR 609.3)
                        is Modification.CreateInstead -> result?.mapNotNull { if (matches(it)) tokenValues(act, e, mod.token)?.let { v -> it.copy(values = v) } else it }
                        // snc: the replacement's controller chooses which token, once for the event (CR 614.1a); an optional one ("you may
                        // instead") offers keeping the event's own tokens in the same question (CR 614.5: declined, it isn't applied, Replacements.apply)
                        is Modification.CreateInsteadChosen -> {
                            val options = mod.tokens.mapNotNull { tokenValues(act, e, it) }
                            val labels = options.mapIndexed { i, v -> v.faces.first().name.let { n -> if (options.count { o -> o.faces.first().name == n } > 1) "$n ${i + 1}" else n } }
                            val keep = if (r.mechanic.optional) listOf(Replacements.KEEP_ORIGINAL_TOKENS) else emptyList()
                            val answer = if (options.isEmpty()) null else act.chooseOption(r.controller, r.source, keep + labels, text = "Create which tokens instead?")
                            if (answer == Replacements.KEEP_ORIGINAL_TOKENS) { declined = true; result }
                            else {
                                val chosen = answer?.let { options[labels.indexOf(it)] }
                                result?.mapNotNull { if (matches(it)) chosen?.let { v -> it.copy(values = v) } else it }
                            }
                        }
                        is Modification.EntersTapped -> result
                        is Modification.EntersUnderControlOf -> {
                            e.players(mod.players).firstOrNull()?.let { under = it }
                            controlApplied += r.key
                            result
                        }
                        else -> result
                    }
                }
                // declined: the event exactly as it was, which Replacements.apply reads as not applied
                if (declined) s else result
            },
            instead = { r, instance -> runInstead(act, r, instance) },
            linked = linked,
            board = { s -> ProposedBoard(act.board(), planned(s).associateBy { it.id }) },
            // neo fixes: an "enters with/tapped" replacement is applied by the entering pass below, as the tokens will exist (CR 614.12);
            // applied here too it changed nothing and used up a "next time" shield before it could add its counters
            skip = { r, _ -> r.mechanic.event is arcanum.api.EventPattern.ZoneChange && r.mechanic.instead == null },
            used = added.toMutableSet(),
        ) ?: return null
        var tokens = planned(specs)
        val requestOf: Map<ObjectId, Int> = tokens.map { it.id }.zip(specs.flatMap { spec -> List(spec.count) { spec.request } }).toMap()
        // Replacements on entering (CR 614.12): "enters tapped", "with counters", tested on the tokens as they would be
        val proposedBoard = { ProposedBoard(act.board(), tokens.associateBy { it.id }) }
        // gtc: "enters … as a Mutant in addition to its other types" (CR 614.1c): an effect from as it enters
        val entersAs = LinkedHashMap<ObjectId, List<Mechanic>>()
        val forms = LinkedHashMap<ObjectId, List<CopyException>>()
        val putByOthers = mutableMapOf<ObjectId, List<arcanum.engine.change.CountersPutBy>>()
        // reaudit cr 10, CR 614.12: a token is checked as it will exist, with what other permanents' abilities give it ("Other Goblins you control have
        // riot") and without what they take from it: worked out once for tokens alike
        // cr 48, CR 614.12, 111.13, 112.4: and with the effects on the copy of a spell it was, which go on applying to it
        val copy = if (fromSpellCopy == null) null else cause.item?.id?.takeIf { it is ObjectId.StackItem }
        val onCopy = if (copy == null) emptyList() else act.state.effects.values.filter { it.locked?.contains(copy) == true }
        val granting = grantsEntering(act.view()) || onCopy.any { givenEntering(it.mechanics) }
        fun strips(definition: arcanum.api.CardDefinition) = onCopy.isNotEmpty() || stripsEntering(act, definition)
        val willExist = HashMap<List<Any?>, Pair<arcanum.engine.view.View, ObjectId>>()
        fun existing(s: TokenEntering): Pair<arcanum.engine.view.View, ObjectId> {
            val t = s.there()
            return willExist.getOrPut(listOf(t.definition, t.face, t.controller, t.statuses, t.tapped, t.counters.map { it.kind to it.count }, t.linked, t.attachedTo, s.entersAs, s.form)) {
                val scratch = act.state.deepCopy()
                var stamp = t.timestamp
                if (s.form.isNotEmpty()) scratch.apply(Change.EffectAdded(formEffect("enters:form", s.form, t.id, t.controller, ++stamp, act)))
                if (s.entersAs.isNotEmpty()) scratch.apply(Change.EffectAdded(lockedEffect("enters:as", s.entersAs, t.id, t.controller, ++stamp, act)))
                copy?.let { c -> followingCopy(act, c, t.id).forEach { scratch.apply(it) } }
                scratch.apply(Change.Created(listOf(Placed(t, scratch.battlefield.size))))
                arcanum.engine.Engine.view(scratch) to t.id
            }
        }
        val entersAttacking = LinkedHashSet<ObjectId>()
        val underneath = HashMap<ObjectId, GameObject>()
        val lasting = HashMap<ObjectId, List<LastingCopy>>()
        val prohibitions = enteringProhibitions(act)
        tokens = tokens.mapNotNull { unshaped ->
            val request = requested.getValue(requestOf.getValue(unshaped.id))
            // reaudit cr 07, CR 616.1b, c, 614.1c, 614.12: first under whose control it enters and what it enters as a copy of ("Creatures you
            // control enter as a copy of this creature"); the rest then apply to the token as these make it (CR 616.1f)
            val early = mutableSetOf<String>()
            var shaped = unshaped
            fun asCreated(o: GameObject) = ProposedBoard(act.board(), tokens.associateBy { it.id } + (o.id to o))
            // aer: and as it will exist, with its own static abilities and the continuous effects there (CR 614.12)
            fun boardWith(o: GameObject) = EnteringBoard(asCreated(o), o.id, o.controller ?: controller) { existing(TokenEntering(o)).let { (view, id) -> view[id] } }
            // cr 18: a condition of the token's own ability, for the token as it will exist (bloodthirst, CR 702.54a, 614.12)
            fun holds(r: Replacement, o: GameObject) = r.mechanic.condition?.let {
                Evaluator(boardWith(o), Context(you = r.controller, self = o.id, names = r.names)).holds(it) } ?: true
            // rix sweep, CR 616.1b, c: which of several is the choice of the player the token would enter under
            // cr 51: [own]: the token's own replacements that may be of that kind
            fun firstOf(own: List<Replacement> = emptyList(), kind: (Modification) -> Boolean): Replacement? = (Replacements.candidates(act, cause) + own).filter { r ->
                r.key !in early && r.key !in controlApplied && !r.mechanic.optional && r.mechanic.instead == null && r.mechanic.modify.any(kind)
            }.mapNotNull { r -> Replacements.matches(act, r, Change.Created(listOf(Placed(shaped, 0))), boardWith(shaped)).firstOrNull()?.let { r to it } }
                .ifEmpty { null }?.let { Replacements.choose(act, it, shaped.controller ?: controller, cause.source).first }
            // cr 12: and its own "enter as a copy of", as created or as the copy it enters as by now (a token that's a copy of a Clone, CR 707.5),
            // each copied object's once (CR 614.5); a later copy effect replaces the counters an earlier one's exception gives (CR 707.9e)
            // cr 46: with a copy effect that lasts only for a while, what the token is after it ([shaped] is what it enters as)
            var copying: ObjectId? = null
            var copyCounters = emptyList<Pair<CounterKind, Int>>()
            // cr 48, CR 707.9g: the ability linked to the last copy effect only
            var copyTrigger: WaitingTrigger? = null
            var afterwards: GameObject? = null
            var forNow = emptyList<LastingCopy>()
            // cr 51, CR 616.1b, 614.12a: its own "enters under the control of an opponent of your choice", as created or as the copy it enters as by now
            fun ownControl(): List<Replacement> = shaped.definition.faces.getOrNull(shaped.face)?.let { ownEntering(it) }.orEmpty().withIndex()
                .filter { (_, ruled) -> ruled.first.modify.any { it is Modification.EntersUnderControlOf } }
                .map { (i, ruled) -> Replacement(ruled.first, shaped.controller ?: controller, shaped.id, Bindings.EMPTY, null, own = false,
                    key = "token:${shaped.id}:control:$copying:$i", text = ruled.second) }
                .let { own -> if (own.isEmpty() || !strips(shaped.definition)) own
                    else existing(TokenEntering(shaped)).let { (view, id) -> own.filter { hasThere(view, id, it) } } }
            while (true) {
                // rix sweep, CR 616.1f: each such effect in turn, as those before it leave the token's controller (Alice's takes Carol's token, then
                // Carol's applies to a token that would enter under an opponent of hers), as for a card; cr 51: again after each copy effect
                val control = firstOf(ownControl()) { it is Modification.EntersUnderControlOf }
                if (control != null) {
                    early += control.key
                    Replacements.useUp(act, control, eventUses)
                    // what an own one has the player choose as it enters is kept on the token ([modifyTokenEntering])
                    if (control.source == shaped.id && control.effect == null)
                        shaped = modifyTokenEntering(act, TokenEntering(shaped), control, boardWith(shaped))?.o ?: return@mapNotNull null
                    else {
                        val e = Evaluator(boardWith(shaped), Context(you = control.controller, self = control.source ?: shaped.id, names = control.names))
                        control.mechanic.modify.filterIsInstance<Modification.EntersUnderControlOf>().firstNotNullOfOrNull { e.players(it.players).firstOrNull() }
                            ?.let { p -> shaped = shaped.copy(controller = p, controlSince = act.state.turn.controlStarts(p)) }
                    }
                    continue
                }
                val r = firstOf { it is Modification.EntersAsCopy }
                    ?: shaped.definition.faces.getOrNull(shaped.face)?.let { ownEnteringAsCopy(it) }.orEmpty().withIndex().firstNotNullOfOrNull { (i, ruled) ->
                        val own = ruled.first
                        Replacement(own, shaped.controller ?: controller, shaped.id, Bindings.EMPTY, null, own = true, key = "token:${shaped.id}:$copying:$i")
                            .takeIf { it.key !in early && holds(it, shaped) &&
                                // not one it won't have on the battlefield ("Creatures lose all abilities", CR 614.12)
                                (!strips(shaped.definition) || existing(TokenEntering(shaped)).let { (view, id) -> hasThere(view, id, it) }) }
                    } ?: break
                early += r.key
                Replacements.useUp(act, r, eventUses)
                val mod = r.mechanic.modify.filterIsInstance<Modification.EntersAsCopy>().first()
                val e = Evaluator(asCreated(shaped), Context(you = r.controller, self = r.source ?: shaped.id, names = r.names))
                // cr 12: not another token created with it, which isn't on the battlefield yet; asked for by what creates it, as it doesn't exist yet
                val of = act.chooseObjects(r.controller, r.source.takeIf { it != shaped.id } ?: cause.source,
                    e.each(mod.of).filter { id -> tokens.none { it.id == id } }.distinct(), if (mod.optional) 0 else 1, 1,
                    "Enter as a copy of").firstOrNull()
                // the copied object's copiable values become the token's (CR 707.2, 111.10), as for a token created as a copy; akh chunk 04: the
                // exceptions for a mark it has as it enters (an embalmed token, CR 702.128b, 707.9b) only then
                val except = arcanum.engine.view.Copiable.ownPowerToughness(arcanum.engine.view.Copiable.forMarks(mod.except, shaped.marks),
                    e.characteristics(shaped.id))
                // cr 71, CR 707.8a: with a set of its own it enters as a copy, as a card does: of a double-faced permanent only the face that is up, and it can't transform
                val copied = of?.let { arcanum.engine.view.Copiable(act.state).forCopyEffect(it) }?.let { arcanum.engine.view.Copiable.exceptions(it, except) }
                if (copied != null) {
                    val duration = mod.duration
                    if (duration == null) { afterwards = null; forNow = emptyList() }
                    else { afterwards = afterwards ?: shaped; forNow = forNow + LastingCopy(of, except, duration) }
                    // cr 50, CR 607.2i, 607.5: what was paid as the spell was cast was for the abilities it had, not for those the token copies
                    val cast = shaped.cast?.let { c -> c.copy(paid = emptyList(), alternative = c.alternative?.takeIf { it.instance == null }) }
                    shaped = made(copied, shaped.id, shaped.timestamp, request).copy(cast = arcanum.engine.state.castFacts(cast),
                        controller = shaped.controller, controlSince = shaped.controlSince, tapped = shaped.tapped || mod.tapped)
                    copying = of
                    val asCopy = Evaluator(boardWith(shaped), Context(you = r.controller, self = r.source ?: shaped.id, names = r.names))
                    copyCounters = mod.withCounters.filter { c -> c.ifEntersAs.let { f -> f == null || asCopy.matches(f, shaped.id) } &&
                        c.ifCopied.let { f -> f == null || asCopy.matches(f, of) } }.map { it.kind to asCopy.value(it.amount) } +
                        (if (mod.copiedCounters) act.state.obj(of)?.counters.orEmpty().map { it.kind to it.count } else emptyList())
                    // "When you do, exile that card": the linked trigger knows the object copied (CR 603.12)
                    val bind = mod.bind
                    val then = r.mechanic.whenApplied
                    copyTrigger = if (bind == null || then == null) null else WaitingTrigger(controller = r.controller,
                        ability = Replacements.whenApplied(r, then), origin = null, source = r.source,
                        names = r.names.with(bind, NamedValue.Objects(listOf(of))))
                }
                act.recorder.notes += "Token ${shaped.id} enters as a copy of $of (CR 614.1c, 616.1c)"
            }
            val t = shaped
            // cr 77, CR 800.4b: nor is one created that a replacement effect would put under the control of a player who has left the game
            if (act.state.hasLeft(t.controller ?: controller)) return@mapNotNull null
            // snc fixes: a planeswalker or battle token enters with its printed loyalty or defense too (CR 306.5b, 310.4b, 111.10: the copy
            // of a planeswalker spell becoming a token; its X is the copied spell's, CR 107.3m)
            val printed = t.definition.faces.getOrNull(t.face)?.let { f ->
                listOfNotNull(
                    printedNumber(f.loyalty, t.castOrNone.x ?: 0).takeIf { CardType.Planeswalker in f.types && it > 0 }?.let { CounterKind.Loyalty to it },
                    printedNumber(f.defense, t.castOrNone.x ?: 0).takeIf { CardType.Battle in f.types && it > 0 }?.let { CounterKind.Defense to it })
            }.orEmpty()
            val initial = t.copy(counters = (printed + request.withCounters + copyCounters).filter { it.second > 0 }.groupBy({ it.first }, { it.second })
                .map { (kind, ns) -> CounterEntry(kind, ns.sum(), t.timestamp) })
            // mh3 sweep: and the token's own "enters with" replacements, as it will exist (a copy of a creature with "This creature enters with
            // two +1/+1 counters on it", CR 614.12, 111.10)
            val own = t.definition.faces.getOrNull(t.face)?.let { ownEntering(it) }.orEmpty().mapIndexed { i, (r, text) ->
                Replacement(r, t.controller ?: controller, t.id, arcanum.engine.state.Bindings.EMPTY, null, own = false, key = "token:${t.id}:$i/${r.hashCode()}", text = text)
            }.let { own -> if (own.isEmpty() || !strips(t.definition)) own else existing(TokenEntering(t)).let { (view, id) -> own.filter { hasThere(view, id, it) } } }
            // cr 41, CR 616.1e, f, 701.7b: they and other objects' apply one at a time as for a card entering, in the order its controller chooses where
            // it matters ("Lands you control enter untapped." and the token's own "This land enters tapped."), each judged on the token as those before it
            // and the continuous effects there make it. neo fixes: a shield ("the next time …") is used by each token it applies to, a per-event one
            // once for all of them (CR 614.1, 616.1). cr 18: asked for by what creates the token, as it doesn't exist yet
            val seenAs = { s: TokenEntering -> EnteringBoard(asCreated(s.there()), t.id, s.o.controller ?: controller) { existing(s).let { (view, id) -> view[id] } } }
            // ori sweep, CR 614.17d: a token, or a copy of a permanent spell, can't enter where a card like it couldn't: none is made
            fun barred(s: TokenEntering) = prohibitions.isNotEmpty() && prohibited(t.id, prohibitions, seenAs(s))
            val entering = Replacements.apply(act, cause, TokenEntering(initial), t.controller ?: controller, cause.source,
                proposed = { s -> Change.Created(listOf(Placed(s.there(), 0))) },
                modify = { s, r, _ -> modifyTokenEntering(act, s, r, seenAs(s)) },
                instead = { _, _ -> }, linked = linked, board = seenAs,
                skip = { r, s -> barred(s) || !Replacements.changesTokenEntering(r.mechanic) },
                // cr 22, CR 110.2: its own replacements are applied by the player it enters under by now
                adjust = { r, s -> if (r.source == t.id && r.effect == null) r.copy(controller = s.o.controller ?: controller) else r },
                extra = own,
                // cr 56, CR 614.12: its own abilities may give it one too
                more = { s -> if (granting || givenEntering(s.entersAs) || grantsEntering(s.there().definition.faces.getOrNull(s.o.face)?.abilities.orEmpty())) existing(s).let { (view, id) -> grantedThere(view, id, t.id) } else emptyList() },
                eventUses = eventUses, used = early,
                token = t.id,
            )?.takeUnless { barred(it) } ?: return@mapNotNull null
            copyTrigger?.let { linked += it }
            if (entering.entersAs.isNotEmpty()) entersAs[t.id] = entering.entersAs
            if (entering.form.isNotEmpty()) forms[t.id] = entering.form
            if (entering.attacking) entersAttacking += t.id
            afterwards?.let { underneath[t.id] = it; lasting[t.id] = forNow }
            val o = entering.o
            val countersBy = entering.countersBy
            // CR 122.6: the counters it enters with are put on it (several of one kind add up); cr 03, CR 122.6a: those another player puts
            // (tribute's opponent) by that player
            val bare = o.copy(counters = emptyList())
            val board = seenAs(entering.copy(o = bare, countersBy = emptyList()))
            if (o.counters.isEmpty() && countersBy.isEmpty()) o else {
                val put = EnteringCounters(if (o.counters.isEmpty()) emptyList() else countersAsPut(act, cause, bare, board, o.counters.map { it.kind to it.count }, linked),
                    putBy(countersBy).flatMap { (putter, counters) -> countersAsPut(act, cause.copy(controller = putter), bare, board, counters, linked, putter)
                        .map { (kind, n) -> arcanum.engine.change.CountersPutBy(kind, n, putter) } })
                if (put.others.isNotEmpty()) putByOthers[t.id] = put.others
                o.copy(counters = put.all.map { (kind, n) -> CounterEntry(kind, n, o.timestamp) }, marks = (o.marks + put.marks(entering.marksIfPut, o.controller ?: o.owner)).distinct())
            }
        }
        // CR 303.4f–i, 303.4h, 301.5e: what each token is attached to as it is created; an Aura with nothing to enchant isn't created
        tokens = tokens.mapNotNull { t ->
            val printed = t.definition.faces.getOrNull(t.face) ?: return@mapNotNull t
            // cr 03, CR 702.103c, 608.3f: the token a copy of a bestowed Aura spell becomes is a bestowed Aura, attached as one
            val face = if (t.bestowed) arcanum.engine.view.Copiable.bestowed(printed) else printed
            // cr 48, CR 608.3f: a copy of an Aura spell becomes attached to what it was just found to target legally, as the spell itself does ([auraEntering])
            if (copy != null && t.attachedTo != null && face.subtypes.any { it.name == "Aura" }) return@mapNotNull t
            val r = enteringOneOf(requested.getValue(requestOf.getValue(t.id)).attachAmong, t.attachedTo, act, t.controller ?: t.owner, t.id) { named -> entering(act, t.id, t.controller ?: t.owner, face, named, proposedBoard()) { host ->
                existing(TokenEntering(t.copy(attachedTo = host), entersAs = entersAs[t.id].orEmpty(), form = forms[t.id].orEmpty())).let { (view, id) -> view[id]?.characteristics } } }
            if (!r.enters) null else if (r.host == t.attachedTo) t else t.copy(attachedTo = r.host)
        }
        // CR 310.9a, 310.12a, 111.6: as a battle token enters, its controller chooses its protector, as for a battle card ([commitMoves])
        tokens = tokens.map { t ->
            val face = t.definition.faces.getOrNull(t.face)?.takeIf { CardType.Battle in it.types } ?: return@map t
            arcanum.engine.combat.Battles.protectorAsEnters(act, t.id, t.controller ?: t.owner, face.subtypes)
                ?.let { p -> arcanum.engine.state.ObjectStatus.Protector(p).let { t.withStatus(it.key, it) } } ?: t
        }
        if (tokens.isEmpty()) return null
        // cr 46: a token that is a copy only for a while has its own copiable values under that effect (CR 613.2a, 707.2)
        tokens = tokens.map { t -> underneath[t.id]?.let { was -> withValuesOf(t, was) } ?: t }
        return PreparedTokens(tokens, entersAs, forms, linked, entersAttacking.filter { id -> tokens.any { it.id == id } }, putByOthers, lasting, requestOf)
    }

    /** cr 46: [t] with the copiable values [was] was created with. */
    private fun withValuesOf(t: GameObject, was: GameObject): GameObject {
        fun copied(s: arcanum.engine.state.ObjectStatus) = s is arcanum.engine.state.ObjectStatus.GainedInCopying || s is arcanum.engine.state.ObjectStatus.CreatedBy ||
            s is arcanum.engine.state.ObjectStatus.FaceParts
        return t.copy(definition = was.definition, face = was.face, cast = was.cast, statuses = (t.statuses.filterNot(::copied) + was.statuses.filter(::copied)).sortedBy { it.key })
    }

    /** The values a token that's a copy of [id] gets (CR 707.2): as it is, or as it last existed if it has left its zone or the
     * instructions being run moved it from the battlefield ("destroy it … create a token that's a copy of it", CR 608.2h), unless [asCard]. */
    private fun copiedForToken(act: Act, id: ObjectId, asCard: Boolean = false): arcanum.engine.state.CopiableValues? {
        val copiable = arcanum.engine.view.Copiable(act.state)
        if (act.state.obj(id) == null && id !in act.state.stackItems) return copiable.lastKnownForToken(id) ?: copiable.forToken(id)
        val item = act.recorder.by?.item
        if (asCard || item == null || act.state.obj(id)?.zone.let { it == null || it == Zone.Battlefield || it == Zone.Stack }) return copiable.forToken(id)
        val log = act.state.log
        // the move that made it, looked for only since the instructions' Stack item was put on the Stack
        for (i in log.indices.reversed()) {
            when (val change = log[i].change) {
                is Change.StackItemAdded -> if (change.item.id == item) break
                is Change.ZoneChange -> change.moves.firstOrNull { it.after.id == id }?.let { move ->
                    return if (move.from == Zone.Battlefield && change.by?.item == item) copiable.lastKnownForToken(move.before.id) ?: copiable.forToken(id)
                        else copiable.forToken(id)
                }
                else -> Unit
            }
        }
        return copiable.forToken(id)
    }

    /** The copiable values of a token spec (CR 111.4, 111.10, 707.2): a copy's are its layout and all its faces (CR 707.8a, 709.5b).
     * Null for a copy of nothing: the object it refers to is undefined (an illegal target, nothing exiled) and has no last known
     * information, so no token is created (CR 608.2b, 609.3). */
    fun tokenValues(act: Act, e: Evaluator, spec: arcanum.api.TokenSpec): arcanum.engine.state.CopiableValues? = when (spec) {
        is arcanum.api.TokenSpec.Defined -> arcanum.engine.state.CopiableValues.of(spec.face.copy(
            power = spec.power?.let { arcanum.api.PrintedNumber.Fixed(e.value(it)) } ?: spec.face.power,
            toughness = spec.toughness?.let { arcanum.api.PrintedNumber.Fixed(e.value(it)) } ?: spec.face.toughness,
            // afr fixes: "and all triggered abilities of the exiled cards": theirs as the token is created (CR 111.3, 707.2)
            abilities = spec.face.abilities + spec.triggeredAbilitiesOf?.let { of ->
                e.objects(of).flatMap { id -> e.characteristics(id)?.abilities.orEmpty().map { it.ability }.filterIsInstance<arcanum.api.Ability.Triggered>() }
            }.orEmpty(),
        ))
        is arcanum.api.TokenSpec.Predefined -> {
            val front = arcanum.api.PredefinedTokens.face(spec.name) ?: FaceDefinition("${spec.name} Token")
            // mom chunk 03: a double-faced token (CR 111.10i), front face up
            val back = arcanum.api.PredefinedTokens.back(spec.name)
            if (back == null) arcanum.engine.state.CopiableValues.of(front) else arcanum.engine.state.CopiableValues(arcanum.api.Layout.Transform, listOf(front, back))
        }
        is arcanum.api.TokenSpec.CopyOf -> e.objects(spec.objects).firstOrNull()?.let { copyValues(act, e, it, spec) }
    }

    /** [tokenValues] of a token that's a copy of [of], one of [spec]'s objects; null when there is none to create. */
    fun copyValues(act: Act, e: Evaluator, of: ObjectId, spec: arcanum.api.TokenSpec.CopyOf): arcanum.engine.state.CopiableValues? {
        val values = copiedForToken(act, of, spec.asCard)?.takeIf { v -> v.faces.isNotEmpty() }
            ?: e.characteristics(of)?.let { c -> arcanum.engine.state.CopiableValues.of(FaceDefinition(c.name ?: "Copy", c.manaCost, c.colors,
                c.supertypes, c.types, c.subtypes, c.power?.let { arcanum.api.PrintedNumber.Fixed(it) }, c.toughness?.let { arcanum.api.PrintedNumber.Fixed(it) }, identity = c.identity)) }
        return values?.let { arcanum.engine.view.Copiable.exceptions(it, spec.except) }?.takeUnless { v ->
            // cr 60, CR 111.5, 304.4, 307.4: nor is one created that would be a copy of an instant or sorcery card
            v.faces.getOrNull(v.up)?.types.orEmpty().any { it == CardType.Instant || it == CardType.Sorcery } }
    }

    // ---- Library, hand and graveyard

    /**
     * [player] draws [count] cards, one at a time (CR 121.2), each after replacements ("skip that draw", dredge, CR
     * 121.6). Drawing from an empty library is remembered for the state-based action (CR 704.5b). A card drawn while a spell is being cast or an
     * ability activated ([Act.underway]) is kept face down (CR 121.8). Returns the cards drawn.
     */
    fun draw(act: Act, cause: Cause?, player: PlayerId, count: Int): Map<ObjectId, ObjectId> {
        val drawn = LinkedHashMap<ObjectId, ObjectId>()
        repeat(drawCount(act, cause, player, count)) {
            // cr 29, CR 104.1, 104.5, 800.4a: a player who has lost draws nothing, nor does anyone once the game has ended
            if (act.state.player(player).lost || arcanum.engine.setup.GameEnd.over(act.state)) return drawn
            val max = act.view().players[player]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.MaxDrawsPerTurn)?.count }.minOrNull()
            if (max != null && drawsThisTurn(act, player) >= max) return drawn
            act.actionsBegun++
            val top = act.state.cardsIn(Zone.Library, player).firstOrNull()
            // CR 614.11: an "instead" replacement of the draw applies with no card to draw ("you win the game instead")
            if (top == null && Replacements.replaceEmptyDraw(act, cause, player) { r, instance -> runInstead(act, r, instance) }) return@repeat
            if (top == null) {
                // CR 121.4, 704.5b
                if (player !in act.state.emptyDraws) act.record(Change.EmptyLibraryDraw(player, false, true))
                return drawn
            }
            val moved = move(act, cause, listOf(PlannedMove(top, Zone.Hand, meanings = listOf(Meaning.Drew))))
            drawn += moved
            moved[top]?.let { card ->
                if (act.obj(card)?.let { it.zone == Zone.Hand && it.faceDown } != true) revealAsDrawn(act, player, top, card)
                else drawsThisTurn(act, player).let { n -> act.drawnFaceDown += DrawnFaceDown(player, top, card, first = n == 1, reveals = if (n == 1) revealsGiven(act, player) else emptyList()) }
            }
        }
        return drawn
    }

    /** war fixes: [card], just drawn into [player]'s hand ([drawn]: the card as it was in the library), as it is drawn: if it's the first card
     * they draw in this turn, each [Mechanic.RevealFirstDraw] that applies reveals it, if they choose to (CR 701.20a, 701.20c; jou: without
     * asking when it is mandatory, and one of their own turns only not in another player's), as that
     * ability's reveal ([arcanum.engine.change.CausedBy.source] and ability: only that object's "Whenever you reveal … this way" linked to it triggers on
     * it, CR 607.2h; of two miracles each one's own, CR 607.5): the card's own, working in the hand (miracle, CR 702.94a), then those on the player (God-Eternal Kefnet). A draw outside a
     * turn (the opening hand, CR 103.5) or one a replacement sent elsewhere reveals nothing. Each is asked as a yes or no about the card as it
     * was in the library, an object of the position the decision waits in (the draw is redone once answered, D29): only that one card can be
     * offered, cards being drawn one at a time (CR 121.2); miracle's of the card itself (its source), another's of its ability's object about
     * the card ([Decision.May.about]); no text names it. */
    private fun revealAsDrawn(act: Act, player: PlayerId, drawn: ObjectId, card: ObjectId) {
        if (act.state.turn.number < 1 || act.state.obj(card)?.zone != Zone.Hand) return
        val reveals = revealsItself(act, card) + revealsGiven(act, player)
        if (reveals.isNotEmpty() && drawsThisTurn(act, player) == 1) offerReveals(act, player, card, reveals, asked = drawn)
    }

    /** The abilities of [card] itself, working in the hand, that reveal it as it is drawn (miracle, CR 702.94a). cr 54: of several miracles each asks with its
     * own cost, for only the one that revealed it triggers. */
    private fun revealsItself(act: Act, card: ObjectId): List<DrawReveal> {
        val c = act.view()[card]?.characteristics ?: return emptyList()
        val own = c.abilities.flatMap { a -> (a.ability as? arcanum.api.Ability.Static)?.takeIf { it.functionsIn?.contains(Zone.Hand) == true }?.mechanics.orEmpty()
            .filterIsInstance<Mechanic.RevealFirstDraw>().filter { !it.yourTurnsOnly || act.state.turn.active == act.obj(card)?.owner }.map { it to a.origin } }
        return own.map { (reveal, origin) ->
            val miracle = if (own.size < 2) null else (origin as? arcanum.engine.view.AbilityOrigin.Expansion)?.keyword
                ?.let { k -> c.abilities.firstOrNull { it.origin == k }?.ability as? Keyword.Miracle }
            DrawReveal(reveal, card, c.name, origin, miracle?.let { "${it.kind.text} ${arcanum.engine.resolution.Costs.describe(it.cost)}" })
        }
    }

    /** The abilities on [player] that reveal the first card they draw in this turn. */
    private fun revealsGiven(act: Act, player: PlayerId): List<DrawReveal> = act.view().let { view ->
        view.players[player]?.mechanics.orEmpty().mapNotNull { m -> (m.mechanic as? Mechanic.RevealFirstDraw)?.let { r ->
            m.source?.takeIf { !r.yourTurnsOnly || act.state.turn.active == player }?.let { DrawReveal(r, it, view[it]?.characteristics?.name, m.origin) } } }
    }

    /** Each of [reveals] reveals [card], just drawn, if [player] chooses to or it is mandatory; [asked]: the card as the object of the position the
     * question waits in. */
    private fun offerReveals(act: Act, player: PlayerId, card: ObjectId, reveals: List<DrawReveal>, asked: ObjectId) = reveals.forEach { (reveal, source, name, ability, which) ->
        val itself = source == card
        // The ability's own "you may" sentence (miracle's, CR 702.94a, as it asks of this one card)
        val text = if (itself) "You may reveal this card as you draw it.${which?.let { " ($it)" }.orEmpty()}" else "You may reveal the first card you draw each turn as you draw it."
        if (!reveal.mandatory && !act.yesNo(player, if (itself) asked else source, text, about = if (itself) emptyList() else listOf(asked))) return@forEach
        act.record(Change.Happened(arcanum.engine.change.GameEvent.Revealed(player, listOf(card)),
            arcanum.engine.change.CausedBy(source, act.view()[source]?.characteristics?.name ?: name, player, ability = ability)))
    }

    // jou fixes
    /** CR 121.8: turns up the cards drawn and kept face down since the spells and abilities now cast or activated began to be ([Act.underway]), all at
     * once; none while another is still being cast or activated. Returns those still in their owners' hands: what reveals them as they are drawn does
     * it after this ([revealDrawn]). One a cost took from the hand meanwhile was face up from then on, where it went. */
    fun turnUpDrawn(act: Act): List<DrawnFaceDown> {
        if (act.underway > 0 || act.drawnFaceDown.isEmpty()) return emptyList()
        val cards = act.drawnFaceDown.filter { act.obj(it.card)?.zone == Zone.Hand }
        act.drawnFaceDown.clear()
        cards.forEach { act.record(Change.Status(it.card, StatusFlag.FaceDown, before = true, after = false)) }
        return cards
    }

    /** CR 121.8: "it's revealed after the spell becomes cast or the ability becomes activated": the reveals of [cards] ([turnUpDrawn]) as they were
     * drawn, in that order: the abilities on their players then, and the cards' own, which they have again face up. [committed]: the
     * draws are done whatever is asked; else a question is redone from before them (D29), where the card is still in the library. */
    fun revealDrawn(act: Act, cards: List<DrawnFaceDown>, committed: Boolean = true) = cards.filter { it.first && act.obj(it.card)?.zone == Zone.Hand }.forEach {
        offerReveals(act, it.player, it.card, revealsItself(act, it.card) + it.reveals, asked = if (committed) it.card else it.drawn)
    }

    /** eoe: replacements that refer to the number of cards drawn ("you draw that many cards plus one instead") modify an instruction to
     * draw before its individual draws (CR 121.2a, 616.1g). */
    private fun drawCount(act: Act, cause: Cause?, player: PlayerId, count: Int): Int {
        if (count <= 0) return count
        var n = count
        Replacements.candidates(act, cause).forEach { r ->
            val pattern = r.mechanic.event as? arcanum.api.EventPattern.Draw ?: return@forEach
            if (r.mechanic.modify.isEmpty() || r.mechanic.instead != null ||
                r.mechanic.modify.any { it !is Modification.AddAmount && it !is Modification.MultiplyAmount && it !is Modification.DivideAmount }) return@forEach
            val e = Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names))
            if (!e.matches(pattern.players, player)) return@forEach
            n = modifyAmount(act, n, r) ?: n
        }
        return n
    }

    // m14 sweep
    /** Whether [player] can draw [count] cards, as far as effects saying how many cards they can draw go (CR 121.2b, 121.3: an empty library doesn't matter). */
    fun canDraw(act: Act, player: PlayerId, count: Int): Boolean {
        val max = act.view().players[player]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.MaxDrawsPerTurn)?.count }.minOrNull() ?: return true
        return drawsThisTurn(act, player) + count <= max
    }

    private fun drawsThisTurn(act: Act, player: PlayerId): Int = act.state.eventsOf(act.state.turn.number).count { c ->
        c is Change.ZoneChange && c.moves.any { Meaning.Drew in it.meanings && it.before.owner == player }
    }

    /** [player] mills [count] (CR 701.17): the top cards into the graveyard as one event. */
    fun mill(act: Act, cause: Cause?, player: PlayerId, count: Int): Map<ObjectId, ObjectId> = move(act, cause, milling(act, cause, player, count))

    // cr 59
    /** The moves of [player] milling [count] cards, for one event with those of other players (CR 101.4, 608.2f); [taken]: cards of theirs already among them. */
    fun milling(act: Act, cause: Cause?, player: PlayerId, count: Int, taken: Set<ObjectId> = emptySet()): List<PlannedMove> {
        // fin: replacements of the mill itself ("they mill that many cards plus four instead", CR 614.1a)
        val linked = mutableListOf<WaitingTrigger>()
        val n = if (count <= 0) 0 else Replacements.apply(act, cause, count, player, null,
            proposed = { k -> Change.Happened(arcanum.engine.change.GameEvent.Milling(player, k)) },
            modify = { k, r, _ -> modifyAmount(act, k, r) },
            instead = { r, instance -> runInstead(act, r, instance) }, linked = linked) ?: 0
        Replacements.addLinked(act, linked)
        // reaudit cr 07, CR 614.13b: not a card entering the battlefield from that library as this is done
        val cards = act.state.cardsIn(Zone.Library, player).filter { it !in act.changingZones && it !in taken }.take(n.coerceAtLeast(0))
        return cards.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Milled)) }
    }

    /** Discards [ids] (CR 701.9) as one event; replacements (madness) apply per card. */
    fun discard(act: Act, cause: Cause?, ids: List<ObjectId>): Map<ObjectId, ObjectId> =
        moveTo(act, cause, ids.filter { act.obj(it)?.zone == Zone.Hand }, Zone.Graveyard, listOf(Meaning.Discarded))

    /**
     * Shuffles [player]'s library (CR 701.24): the host decides the order (D25); the cards become new objects (D38),
     * except [kept], which stay on top as they were (CR 701.24b, D45).
     */
    fun shuffle(act: Act, player: PlayerId, kept: List<ObjectId> = emptyList(), source: ObjectId? = null) {
        val library = act.state.player(player).library
        act.searches = act.searches.filter { it.library != player } // CR 701.23h: a search after the shuffle is another search
        val left = kept + act.keptOnTop // CR 701.24b, g
        val shuffled = library.filter { it !in left }
        val order = if (shuffled.size <= 1) shuffled else act.randomObjects(player, source, shuffled, shuffled.size, library = library)
        val before = library.map { act.state.objOrThrow(it) }
        val after = library.filter { it in left }.map { act.state.objOrThrow(it) } +
            order.map { act.state.objOrThrow(it).let { o -> o.copy(id = o.id.next()) } }
        act.record(Change.Shuffle(player, before, after))
    }

    // ---- Attaching (CR 701.3)

    fun attach(act: Act, id: ObjectId, to: TargetRef?) {
        val o = act.obj(id) ?: return
        if (o.attachedTo == to) return
        act.record(Change.Attached(id, o.attachedTo, to, o.timestamp, if (to == null) o.timestamp else act.state.nextTimestamp()))
        // cr 03, CR 702.103f: a bestowed Aura that becomes unattached ceases to be bestowed at once
        if (to == null && o.bestowed) arcanum.engine.sba.StateBasedActions.Bestow.cease(act, id)
    }

    // cr 64
    /** Each of [moving] becomes attached to its host, or unattached (null), at the same time (CR 701.3a, 608.2f): what triggers on that is looked for once,
     * with all of them where they are by then ([Recorder.attachedTogether]). */
    fun attachTogether(act: Act, moving: List<Pair<ObjectId, TargetRef?>>) {
        if (moving.size < 2) return moving.forEach { (id, host) -> attach(act, id, host) }
        act.recorder.attachedTogether { moving.forEach { (id, host) -> attach(act, id, host) } }
    }

    /** [given]: costs of the mark's keyword the effect gives as the mark is gained (CR 702.143d), kept with the others it has. */
    fun tapStatus(act: Act, id: ObjectId, flag: StatusFlag, on: Boolean, meanings: List<Meaning> = emptyList(), given: List<arcanum.api.Cost> = emptyList()) {
        val o = act.obj(id) ?: return
        val now = when (flag) {
            StatusFlag.Tapped -> o.tapped
            StatusFlag.FaceDown -> o.faceDown
            StatusFlag.PhasedOut -> o.phasedOut
            is StatusFlag.Marked -> flag.mark in o.marks
            StatusFlag.Flipped -> o.flippedStatus
        }
        if (now != on) act.record(Change.Status(id, flag, now, on, meanings))
        // A mark whose turn is kept (CR 702.143d, 702.170d: a card that became foretold or plotted is castable on later turns)
        if (on && now != on && flag is StatusFlag.Marked) gained(act, id, flag.mark, given)?.let { record ->
            val marked = act.state.objOrThrow(id)
            arcanum.engine.change.Changes.status(act.state, id, arcanum.engine.state.ObjectStatus.MarksGained(emptyList()).key, marked.gaining(record))?.let(act::record)
        }
    }

    // cr 67
    /** Whether [id] can be given [mark] now: it is where objects have that mark, no effect says it can't, and it doesn't have one that can't be given again
     * (CR 701.60a, d, 723.3a; [arcanum.api.MarkRule.onlyOnce]). */
    fun canBeMarked(act: Act, id: ObjectId, mark: arcanum.api.ObjectMark): Boolean {
        val o = act.state.obj(id) ?: return false
        val rule = arcanum.api.MarkRules.of(mark)
        return o.zone in rule.zones && !o.phasedOut && !(rule.onlyOnce && mark in o.marks) &&
            act.view()[id]?.has { it == Mechanic.CantBecomeMarked(mark) } != true
    }

    /** [id] gets or loses [mark]: a mark that gives a copy to cast does that as it is gained and lost (prepared, CR 723.3a–c). */
    fun setMark(act: Act, id: ObjectId, mark: arcanum.api.ObjectMark, on: Boolean, given: List<arcanum.api.Cost> = emptyList()) {
        if (arcanum.api.MarkRules.of(mark).permission == arcanum.api.MarkPermission.CastCopy) {
            if (on) arcanum.engine.prepare.Prepare.becomePrepared(act, id) else arcanum.engine.prepare.Prepare.unprepare(act, id)
        } else tapStatus(act, id, StatusFlag.Marked(mark), on, given = given)
    }

    /** The record of [id] gaining [mark] now ([arcanum.api.MarkRule.recordsTurn]), with the costs it has now of the keyword the mark's
     * permission names and those the effect gives ([given], CR 702.143d); null for a mark whose turn isn't kept. */
    private fun gained(act: Act, id: ObjectId, mark: arcanum.api.ObjectMark, given: List<arcanum.api.Cost>): arcanum.engine.state.MarkGained? {
        val rule = arcanum.api.MarkRules.of(mark)
        if (!rule.recordsTurn) return null
        val keyword = ((rule.permission as? arcanum.api.MarkPermission.CastCard)?.cost as? arcanum.api.MarkCost.OfKeyword)?.keyword
        val costs = keyword?.let { kind -> act.view()[id]?.characteristics?.abilities.orEmpty().mapNotNull { (it.ability as? Keyword)?.takeIf { k -> k.kind == kind } as? arcanum.api.HasCost }.map { it.cost } }
        return arcanum.engine.state.MarkGained(mark, act.state.turn.number, (costs.orEmpty() + if (keyword != null) given else emptyList()).distinct())
    }
}
