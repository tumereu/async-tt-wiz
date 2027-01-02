package arcanum.engine.resolution

import arcanum.engine.state.castOrNone
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.PlayKind
import arcanum.api.Zone
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.LaterTargets
import arcanum.engine.action.PlannedMove
import arcanum.engine.action.Targeting
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ModeOption
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnCount
import arcanum.engine.view.AbilityOrigin

/**
 * Casting from an effect ([Effect.Cast]: cascade, rebound, suspend, madness, "you may cast it", CR 608.2g): each card
 * is cast with the casting flow's own plan ([arcanum.engine.casting.Casting.castByEffect]) on the effect's terms; one
 * that can't be cast (no legal targets, a cost it can't pay) isn't, and is left out of [Effect.Cast.bind] so the
 * effect's "if you don't" part applies to it. A land is played instead when the effect says play (CR 305.1). Of several, the caster
 * chooses the order (CR 608.2g).
 * [announceOrNull] chooses a triggered ability's modes and targets as it is put on the Stack (CR 603.3d).
 */
internal object Casts {
    fun castByEffect(scope: Scope, effect: Effect.Cast) {
        val act = scope.act
        val caster = scope.players(effect.caster).firstOrNull() ?: scope.actor
        // reaudit cr 16, CR 800.4b: nothing goes on the Stack or the battlefield under a player who has left the game
        if (act.state.hasLeft(caster)) return scope.bind(effect.bind, NamedValue.Objects(emptyList()))
        val cast = mutableListOf<ObjectId>()
        val all = scope.objects(effect.objects).filter { canBeOnStack(act.state, it) }
        // neo fixes: "a creature spell from among …": the caster chooses among the cards that would make such a spell, a face-down card only if
        // they may look at it (CR 406.3b)
        val seen by lazy { arcanum.engine.action.Knowledge.visible(act.state, act.view(), caster) }
        val play = effect.how == PlayKind.Play
        // the ways it may be cast that make a spell the effect allows; [named]: its faces by name, else null for any when the effect allows any spell
        fun ways(id: ObjectId, within: Pair<arcanum.api.NumericProperty, Int>? = null, named: Boolean = effect.resultingSpell != null || within != null) = Ways(
            if (named) matchingFaces(scope, effect.resultingSpell, id, caster, within, play) else null,
            fusedFits(scope, effect.resultingSpell, id, caster, within), prototypeFits(scope, effect.resultingSpell, id, caster, within),
            // an alternative cost, so not on terms that are one already (CR 118.9a)
            !effect.withoutPaying && effect.cost == null && bestowFits(scope, effect.resultingSpell, id, caster, within),
            !effect.withoutPaying && effect.cost == null && faceDownFits(scope, effect.resultingSpell, id, caster, within))
        // cr 42: [now]: with the targets and costs it needs there too, or as a land
        fun castable(id: ObjectId, within: Pair<arcanum.api.NumericProperty, Int>?, now: Boolean): Boolean {
            val o = act.state.obj(id) ?: return false
            if (o.faceDown && id !in seen) return false
            val ways = ways(id, within, named = true)
            if (ways.none) return false
            return !now || play && landFaces(act, caster, id).any { ways.has(it) } || canBeCast(scope, effect, caster, id, ways)
        }
        // cr 42: which to cast is a choice as [arcanum.api.Step.Choose]'s is: asked in the card's words, also with nothing to choose when cards only the
        // caster sees decide that (I-D18); from among a group of cards, with those of them that can't be cast
        val group = isGroup(effect.objects)
        val tried = mutableSetOf<ObjectId>()
        fun choose(from: List<ObjectId>, max: Int?, within: Pair<arcanum.api.NumericProperty, Int>? = null): List<ObjectId> {
            // CR 601.2c, 601.2h: one to cast now is one that can be; of several chosen together, one may need another on the Stack first
            val options = from.filter { castable(it, within, now = max == 1) }
            val hidden = act.hiddenDecides(caster, from) { true }
            // with nothing more to cast after the first choice there is no other one, for the hosts either
            if (options.isEmpty() && tried.isNotEmpty() && !act.asksAnyway(caster, hidden)) return emptyList()
            val others = if (!group) emptyList() else all.filter { id -> id is ObjectId.Card && id !in options &&
                act.state.obj(id)?.let { o -> o.zone != Zone.Battlefield && o.zone != Zone.Stack && (!o.faceDown || id in seen) } == true }
            return act.chooseObjects(caster, scope.self, options, 0, max, arcanum.engine.decision.ChoiceQuestion.of(scope.cause, effect), hidden, others,
                among = group)
        }
        // reaudit fixes 12: "up to two … spells with total mana value 6 or less": one at a time, in the order the caster chooses (CR 608.2g),
        // each within what the spells cast before left of the total, judged as the spell it would be (CR 601.3e); cr 42: so is one spell from each of
        // several players' zones, no other of that player's after it; a zone's cards are those there now (one discarded for the spell before it too)
        if (effect.totalAtMost != null || effect.onePerOwner) {
            var left = effect.totalAtMost?.let { scope.eval().value(it.atMost) } ?: 0
            val most = if (effect.anyNumber) Int.MAX_VALUE else effect.upTo ?: Int.MAX_VALUE
            val owners = mutableSetOf<PlayerId>()
            while (cast.size < most) {
                val open = if (tried.isEmpty()) all else scope.objects(effect.objects).filter { id -> id !in tried && canBeOnStack(act.state, id) && act.state.obj(id)?.let { it.owner !in owners } == true }
                val within = effect.totalAtMost?.let { it.property to left }
                val id = choose(open, 1, within).singleOrNull() ?: break
                tried += id
                val owner = act.state.obj(id)?.owner
                val spell = castOne(scope, effect, caster, id, ways(id, within, named = true))?.spell ?: continue
                cast += spell
                effect.totalAtMost?.let { left -= scope.eval().property(it.property, spell) }
                if (effect.onePerOwner && owner != null) owners += owner
            }
            scope.bind(effect.bind, NamedValue.Objects(cast))
            return
        }
        // cr 42: chosen together, then again among the cards there now when one came there meanwhile that can be cast (returned to the hand for a cost:
        // the caster casts one after the other, CR 608.2g), or when one couldn't be cast: it never was, so of "up to two" it doesn't count (CR 601.2e, 734.1)
        val chosen = effect.upTo != null || effect.anyNumber
        val known = all.toMutableSet()
        var open = all
        var played = 0
        while (true) {
            val room = if (effect.anyNumber) null else effect.upTo?.let { it - played }
            val candidates = if (chosen) choose(open, room) else all
            // CR 608.2g: a player told or allowed to cast more than one spell during a resolution casts them in the order of their choice
            val ordered = if (candidates.size > 1) act.order(caster, scope.self, candidates, "Order to cast, first cast first") else candidates
            for (id in ordered) {
                // reaudit fixes 02: only the faces that make such a spell may be cast (CR 601.3e, 709.3a, 712.8c, 716.3a)
                castOne(scope, effect, caster, id, ways(id))?.let { played++; cast += listOfNotNull(it.spell) }
            }
            tried += candidates
            if (!chosen || played == effect.upTo) break
            open = scope.objects(effect.objects).filter { it !in tried && canBeOnStack(act.state, it) }
            val came = open.filter { known.add(it) }
            if (came.none { castable(it, null, now = true) } && (room == null || candidates.size < room)) break
        }
        scope.bind(effect.bind, NamedValue.Objects(cast))
    }

    // cr 61
    /** Whether [id] is there to be cast: a token that has left the battlefield stays in the zone it is in (CR 111.8), so it can't be put on the Stack. */
    fun canBeOnStack(state: arcanum.engine.state.GameState, id: ObjectId): Boolean = state.obj(id)?.let { !it.token } == true

    /** Whether [objects] are a group of cards, as [arcanum.api.Choice.Objects.from] is: those an earlier step named ("from among them": looked at, revealed,
     * exiled) or the source keeps ("exiled with ~"), not a zone's. */
    private fun isGroup(objects: arcanum.api.Objects): Boolean = when (objects) {
        is arcanum.api.Objects.Bound, is arcanum.api.Objects.Remembered -> true
        is arcanum.api.Objects.Union -> objects.parts.all(::isGroup)
        is arcanum.api.Objects.Where -> isGroup(objects.objects)
        is arcanum.api.Objects.Except -> isGroup(objects.base)
        else -> false
    }

    /** How a card may be cast by an effect for some spells only, by the spell each way makes of it (CR 601.3e): as one of [faces] (null: any), and
     * [fused], [prototyped] or [bestowed], or [faceDown] with morph or disguise. */
    private class Ways(val faces: List<Int>?, val fused: Boolean, val prototyped: Boolean, val bestowed: Boolean, val faceDown: Boolean) {
        val none: Boolean get() = faces != null && faces.isEmpty() && !fused && !prototyped && !bestowed && !faceDown

        fun has(face: Int): Boolean = faces == null || face in faces

        /** With [face] the only one. */
        fun only(face: Int) = Ways(listOf(face), fused, prototyped, bestowed, faceDown = false)

        /** Only face down. */
        fun onlyFaceDown() = Ways(emptyList(), fused = false, prototyped = false, bestowed = false, faceDown = faceDown)
    }

    /** What [castOne] did with a card: cast it as [spell], or played it as a land (null). */
    private class Played(val spell: ObjectId?)

    /** One of [Effect.Cast.objects], [id], cast by [caster] in one of these [ways], or played as a land when [Effect.Cast.how] says play; null when
     * it could be neither. cr 42: a card that could be either is the player's choice: a land with an Adventure (CR 716.3), a modal
     * double-faced card with a land face (CR 712.9); so is which land, when both its faces are. Told to cast it, only a spell it makes counts (CR 716.3a). */
    private fun castOne(scope: Scope, effect: Effect.Cast, caster: PlayerId, id: ObjectId, ways: Ways): Played? {
        val act = scope.act
        // woe chunk 04: a card that can't be cast this way isn't shown (a face-down card goes on hidden)
        if (ways.none) return null
        val o = act.state.obj(id) ?: return null
        val lands = if (effect.how == PlayKind.Play) landFaces(act, caster, id).filter { ways.has(it) } else emptyList()
        if (lands.isNotEmpty()) {
            // Only what can be cast is offered beside the land
            val castable = arcanum.engine.casting.Legality.castableFaces(o).filter { face -> face !in lands && ways.has(face) &&
                canBeCast(scope, effect, caster, id, ways.only(face)) }
            val either = (lands + castable).sorted()
            // cr 44, CR 702.37c: a land with morph may be cast face down instead
            val faceDown = ways.faceDown && canBeCast(scope, effect, caster, id, ways.onlyFaceDown())
            val names = either.map { o.definition.faces[it].name } + if (faceDown) listOf("${o.definition.faces.first().name} (cast face down)") else emptyList()
            // It is played either way, so everyone sees it as the player chooses; cr 44: not when it could be cast face down
            act.show(caster, listOf(id), public = !faceDown)
            // A card's only face is no choice, for a player asked every choice either (Act.asksEvery)
            val name = if (names.size == 1 && arcanum.engine.casting.Legality.castableFaces(o).size == 1) names.single() else act.chooseOption(caster, id, names)
            if (faceDown && name == names.last()) return castAs(act, scope, effect, caster, id, ways.onlyFaceDown())?.let(::Played)
            val face = either.getOrNull(names.indexOf(name)) ?: throw IllegalArgumentException("Not one of $names")
            if (face !in lands) return castAs(act, scope, effect, caster, id, ways.only(face))?.let(::Played)
            playLand(scope, caster, id, face)
            return Played(null)
        }
        val mark = act.recorder.changes.size
        // cr 44, CR 708.4: one that may be cast face down is seen only by its caster until it is on the Stack face up
        act.show(caster, listOf(id), public = !ways.faceDown)
        // A card that turns out not to be castable isn't shown: a hidden one stays hidden
        castAs(act, scope, effect, caster, id, ways)?.let { return Played(it) }
        act.recorder.rollback(mark)
        return null
    }

    /** [id] cast by [caster] on [effect]'s terms in one of these [ways], [by] asking what the cast asks; null when it can't be cast. */
    private fun castAs(by: Act, scope: Scope, effect: Effect.Cast, caster: PlayerId, id: ObjectId, ways: Ways): ObjectId? {
        // mh3 chunk 02: the cost's amounts are the resolving ability's, fixed now, as the casting plan doesn't know the ability's names (CR 608.2h)
        val e = scope.eval()
        // cr 73, CR 601.2f, 719.3b: but what is about the card cast ("an amount of {E} equal to its mana value") is the spell's, which the card is as the total
        // cost is determined: a prototyped one's, an Adventure's, a half's
        fun amount(v: arcanum.api.Value): arcanum.api.Value = when {
            v is arcanum.api.Value.Of && e.objects(v.objects) == listOf(id) -> v.copy(objects = arcanum.api.Objects.Affected)
            v is arcanum.api.Value.Times -> v.copy(value = amount(v.value))
            else -> arcanum.api.Value.Fixed(e.value(v))
        }
        val cost = effect.cost?.let { c -> c.copy(parts = c.parts.map { p -> when (p) {
            is arcanum.api.CostPart.PayEnergy -> p.copy(amount = amount(p.amount))
            is arcanum.api.CostPart.PayLife -> p.copy(amount = amount(p.amount))
            else -> p
        } }) }
        return arcanum.engine.casting.Casting.castByEffect(by, caster, id, effect.withoutPaying, cost, effect.transformed, effect.manaAsAnyType, effect.costChange,
            onlyFaces = ways.faces, keyword = effect.keyword, fusedAllowed = ways.fused, prototypedAllowed = ways.prototyped, bestowedAllowed = ways.bestowed,
            faceDownAllowed = ways.faceDown)
    }

    /** Whether [castAs] would cast it: not without a legal target or the objects or mana for a cost it needs (CR 601.2c, 601.2h, 118.3). Tried on a copy of
     * the game, where a question means the cast goes on. */
    private fun canBeCast(scope: Scope, effect: Effect.Cast, caster: PlayerId, id: ObjectId, ways: Ways): Boolean {
        val act = scope.act
        val copy = Act(arcanum.engine.change.Recorder(act.state.deepCopy(), act.view(), act.recorder.prefs),
            // cr 54: with what players who left had paid to assist with it
            if (act.asker.assisted.isEmpty()) arcanum.engine.action.Asker.NONE else arcanum.engine.action.Asker(act.asker.assisted, "none"))
        return try {
            castAs(copy, scope, effect, caster, id, ways) != null
        } catch (asks: arcanum.engine.action.NeedDecision) {
            true
        } catch (refused: IllegalArgumentException) {
            false
        }
    }

    private fun landFaces(act: Act, caster: PlayerId, id: ObjectId): List<Int> =
        arcanum.engine.casting.Legality.landFacesByEffect(arcanum.engine.casting.Snapshot(act.state, viewOf = { act.view() }), caster, id)

    /** [caster] plays the land [id] as its [face] while a spell or ability resolves (CR 608.2g): it counts as a land play (CR 305.2a, 305.3). */
    private fun playLand(scope: Scope, caster: PlayerId, id: ObjectId, face: Int) {
        val act = scope.act
        val turn = act.state.turn
        act.record(arcanum.engine.change.Changes.step(act.state, turn.copy(landsPlayed = turn.landsPlayed + (caster to (turn.landsPlayed[caster] ?: 0) + 1))))
        arcanum.engine.casting.Casting.faceUpToPlay(act.recorder, id, face)
        Actions.move(act, scope.cause, listOf(PlannedMove(id, Zone.Battlefield, controller = caster, meanings = listOf(Meaning.PlayedLand))))
    }

    /** cr 03: whether [id], a split card with fuse in [caster]'s hand, may be cast with both halves by this effect (CR 702.102a): the fused
     * split spell, its characteristics both halves' combined (CR 709.4d), judged as [matchingFaces] judges a face. */
    private fun fusedFits(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                          within: Pair<arcanum.api.NumericProperty, Int>? = null): Boolean {
        val act = scope.act
        val o = act.state.obj(id) ?: return false
        if (o.zone != arcanum.api.Zone.Hand || o.owner != caster || !arcanum.engine.casting.Legality.fusable(o)) return false
        if (given == null && within == null) return true
        val e = scope.eval()
        val filter = given?.let { arcanum.engine.casting.Legality.asResultingSpell(it) }
        return arcanum.engine.casting.Legality.asSpellMatches(act.state, caster, id, 0, fused = true) { board, spell ->
            val on = arcanum.engine.query.Evaluator(board, e.ctx)
            (filter == null || on.matches(filter, spell)) && (within == null || on.property(within.first, spell) <= within.second)
        }
    }

    /** cr 15: whether [id], a prototype card, may be cast prototyped by this effect (CR 719.3, 702.160a): the prototyped spell, its mana
     * cost, colour, power and toughness its prototype's, judged as [matchingFaces] judges a face (CR 719.3a, 601.3e). */
    private fun prototypeFits(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                              within: Pair<arcanum.api.NumericProperty, Int>? = null): Boolean {
        val o = scope.act.state.obj(id) ?: return false
        return arcanum.engine.casting.Legality.prototype(o) && changedFits(scope, given, id, caster, within, arcanum.api.Keyword.Prototype.Kind)
    }

    /** cr 41: whether [id], a card with bestow, may be cast bestowed by this effect, as far as the spell it then is goes: an Aura spell, no creature
     * spell (CR 702.103b, d, 601.3e). */
    private fun bestowFits(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                           within: Pair<arcanum.api.NumericProperty, Int>? = null): Boolean =
        scope.act.view()[id]?.characteristics?.abilities.orEmpty().any { it.ability is arcanum.api.Keyword.Bestow } &&
            changedFits(scope, given, id, caster, within, arcanum.api.Keyword.Bestow.Kind)

    /** cr 44: whether [id], a card with morph or disguise, may be cast face down by this effect, as far as the 2/2 creature spell it then is goes
     * (CR 702.37c, 702.168b, 601.3e). */
    private fun faceDownFits(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                             within: Pair<arcanum.api.NumericProperty, Int>? = null): Boolean =
        arcanum.engine.casting.Legality.alternativeCosts(arcanum.engine.casting.Snapshot(scope.act.state, viewOf = { scope.act.view() }), id, caster)
            .firstOrNull { it.second.faceDown }?.second?.keyword?.let { changedFits(scope, given, id, caster, within, it, faceDown = true) } == true

    /** Whether the spell [id] is when [caster] casts it by [keyword], which changes its characteristics ([faceDown]: morph, disguise), matches [given] and
     * is [within] a total. */
    private fun changedFits(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                            within: Pair<arcanum.api.NumericProperty, Int>?, keyword: arcanum.api.KeywordKind, faceDown: Boolean = false): Boolean {
        if (given == null && within == null) return true
        val e = scope.eval()
        val filter = given?.let { arcanum.engine.casting.Legality.asResultingSpell(it) }
        return arcanum.engine.casting.Legality.asSpellMatches(scope.act.state, caster, id, 0, faceDown = faceDown, alternative = keyword) { board, spell ->
            val on = arcanum.engine.query.Evaluator(board, e.ctx)
            (filter == null || on.matches(filter, spell)) && (within == null || on.property(within.first, spell) <= within.second)
        }
    }

    /** The faces [id] can be cast as by [caster] that would make a spell matching [given] ("if the resulting spell's mana value is less", "an
     * instant or sorcery spell with mana value less than or equal to that damage"): each judged with the characteristics it would have
     * on the Stack, an Adventure, one half of a split card or the face of a modal double-faced card cast (reaudit fixes 02, CR 601.3e,
     * 709.3a, 712.8c, 716.3a); a card exiled face down is cast face up (CR 601.2a, 708.2: face down it has no mana cost). reaudit fixes 12:
     * a land's face only when [play] ("play a land or cast a spell …"): it is played, never cast (CR 305.9), cr 42: and only while [caster] could
     * play it ([arcanum.engine.casting.Legality.landFacesByEffect]); [within]: that spell's property at most that much (a total's rest). */
    private fun matchingFaces(scope: Scope, given: arcanum.api.ObjectFilter?, id: ObjectId, caster: PlayerId,
                              within: Pair<arcanum.api.NumericProperty, Int>? = null, play: Boolean = false): List<Int> {
        val act = scope.act
        val o = act.state.obj(id) ?: return emptyList()
        val lands = if (play) landFaces(act, caster, id) else emptyList()
        val faces = arcanum.engine.casting.Legality.castableFaces(o).filter { face -> CardType.Land !in o.definition.faces[face].types || face in lands }
        if (given == null && within == null) return faces
        val e = scope.eval()
        val filter = given?.let { arcanum.engine.casting.Legality.asResultingSpell(it) }
        return faces.filter { face ->
            arcanum.engine.casting.Legality.asSpellMatches(act.state, caster, id, face) { board, spell ->
                val on = arcanum.engine.query.Evaluator(board, e.ctx)
                (filter == null || on.matches(filter, spell)) && (within == null || on.property(within.first, spell) <= within.second)
            }
        }
    }

    /**
     * Modes (CR 700.2) and targets (CR 601.2c) for [instructions] of a triggered ability controlled by [controller];
     * with [required], null when a target slot that needs a target has none (it is then removed from the Stack,
     * CR 603.3d). [watch] is given the chosen modes and the targets map, filled in as each slot is chosen, before any
     * target is asked: what was chosen so far when a decision interrupts it.
     */
    fun announceOrNull(
        act: Act, controller: PlayerId, source: ObjectId?, instructions: Instructions, names: Bindings, self: ObjectId?, required: Boolean,
        event: arcanum.engine.state.TriggerEvent? = null,
        watch: ((List<Int>, Map<String, List<TargetRef>>) -> Unit)? = null,
        // mh3: the kind of the ability being put on the Stack (a trigger, CR 603.3d)
        pendingKind: arcanum.api.AbilityKind? = null,
        // trk fixes: told the player who chose the modes when not [controller] (CR 700.2e)
        modesChosenBy: ((PlayerId) -> Unit)? = null,
        // reaudit cr 10: told the player each target of a per-player slot (by its key) was chosen for (StackItem.targetPlayers)
        targetsChosenFor: ((String, List<PlayerId>) -> Unit)? = null,
    ): Pair<List<Int>, Map<String, List<TargetRef>>>? {
        fun together(slots: List<arcanum.engine.casting.SlotOf>): LaterTargets {
            fun reading(p: PlayerId?, seen: Map<String, List<TargetRef>>) = act.evaluator(arcanum.engine.query.Context(controller, source,
                seen.entries.fold(names) { b, (k, v) -> b.with(k, arcanum.engine.state.NamedValue.Targets(v)) }, event = event, slotPlayer = p))
            return LaterTargets(slots, playersFor = { f -> act.state.playersFrom(controller).filter { reading(null, emptyMap()).matches(f, it) } },
                options = { s, p, seen -> Targeting.options(act, s.slot, controller, source, reading(p, seen).ctx.names, seen, self, event = event, slotPlayer = p,
                    pendingKind = pendingKind) },
                evaluator = ::reading)
        }
        val modes = instructions.modes?.let { m ->
            // "Choose one that hasn't been chosen (this turn)": modes this object chose before aren't available
            val o = source?.let { act.state.obj(it) }
            val turn = act.state.turn.number
            val used = buildSet {
                if (m.onlyUnchosen) addAll(o?.castOrNone?.modesChosen.orEmpty())
                if (m.onlyUnchosenThisTurn) o?.uses?.modeTurns.orEmpty().filter { it.turn == turn }.forEach { add(it.key.toInt()) }
            }
            val ev = act.evaluator(arcanum.engine.query.Context(controller, source, names, event = event))
            // CR 700.2b: a mode that couldn't choose its targets can't be chosen; with too few left, the ability is removed from the Stack
            // jou chunk 05: chosen together, as one may be about another's targets or must differ from them (CR 601.2c)
            val illegal = if (!required) emptySet() else m.options.indices.filterTo(mutableSetOf()) { i ->
                !together(arcanum.engine.casting.Targets.slots(instructions, listOf(i))).canAllBeChosen()
            }
            if (m.options.size - (used + illegal).size < m.min) return null
            // stx: "you may choose two": none (the ability is then removed from the Stack, CR 700.2b) or exactly that many
            if (m.optional && !(act.ask { Decision.May(it, controller, source, "Choose ${m.min} modes?") } as Answer.YesNo).yes) return null
            val options = m.options.mapIndexed { i, mode -> ModeOption(i, mode.text, available = i !in used && i !in illegal, pawprints = mode.pawprints) }
            // mh2: "choose one. If …, choose both instead" on a triggered ability, judged as it is put on the Stack (CR 700.2, 603.3c)
            val raised = m.maxIf?.let { ev.holds(it) } == true
            val printed = if (raised) m.maxIfCount ?: m.max else m.max
            // msh: "choose up to X": at most that many
            val max = m.maxCount?.let { minOf(printed, maxOf(m.min, ev.value(it))) } ?: printed
            // reaudit fixes 02: "choose any number instead" may be none (CR 107.1c)
            val min = if (raised && m.minIfCount != null) m.minIfCount!! else if (raised && m.min == m.max && !m.upToMaxIf) max else m.min
            // emn fixes: with no mode to choose ("choose up to X", X = 0) nobody is asked
            val none = max <= 0 || min <= 0 && options.none { it.available }
            // CR 700.2e: another player may choose the modes ("an opponent chooses one —"); of several who could, the controller picks one
            val chooser = if (none || m.chooser == arcanum.api.Players.You) controller else ev.players(m.chooser).let { among ->
                if (among.size > 1) (act.ask { Decision.ChoosePlayer(it, controller, source, among) } as Answer.Player).player.also { p ->
                    require(p in among) { "Not a player to choose the modes: $p" }
                } else among.singleOrNull() ?: controller
            }
            if (chooser != controller) modesChosenBy?.invoke(chooser)
            // jou sweep, CR 700.2b: no more modes than can have their targets together ("Each mode must target a different player"); too few for the least, the ability is removed
            fun fit(some: List<Int>) = !required || together(arcanum.engine.casting.Targets.slots(instructions, some)).canAllBeChosen()
            val most = if (none) max else LaterTargets.mostModes(instructions, options.filter { it.available }.map { it.index }, max, ::fit)
            if (!none && most < min) return null
            val chosen = if (none) emptyList() else if (used.isEmpty() && min == most && most == m.options.size && !m.repeatable) options.map { it.index }
                else (act.ask { Decision.Modes(it, chooser, source, options, min, most, m.repeatable, m.pawprintLimit) } as Answer.Modes).chosen
            require(chosen.size <= most) { "At most $most modes" }
            require(chosen.none { it in used }) { "Mode already chosen: $chosen" }
            require(chosen.none { it in illegal }) { "Mode without legal targets: $chosen" }
            require(most == max || fit(chosen.sorted())) { "Modes without legal targets together: $chosen" }
            // emn fixes, CR 603.3c, 700.2b: with no mode chosen the ability is removed from the Stack
            if (required && chosen.isEmpty()) return null
            if (o != null && (m.onlyUnchosen || m.onlyUnchosenThisTurn) && chosen.isNotEmpty()) {
                arcanum.engine.change.Changes.cast(act.state, o.id, o.castOrNone.copy(modesChosen = (o.castOrNone.modesChosen + chosen).distinct()))?.let(act::record)
                act.record(arcanum.engine.change.Changes.uses(act.state, o.id, o.uses.copy(
                    modeTurns = o.uses.modeTurns.filter { it.turn == turn } + chosen.distinct().map { TurnCount(it.toString(), turn, 1) })))
            }
            // CR 700.2d, 608.2c: the modes are done (and their targets chosen) in the order the card prints them, whatever order they were picked in
            chosen.sorted()
        }.orEmpty()
        // CR 700.2d: a slot whose name an earlier chosen mode already used is kept as "name@position", as for a spell, so two
        // chosen modes' targets of the same kind don't overwrite each other
        val slots = arcanum.engine.casting.Targets.slots(instructions, modes)
        // jou chunk 05, CR 601.2c, 603.3d: a target is offered only where the slots after it can still have theirs ("target permanent an opponent controls that
        // shares a card type with it"); where they can't whatever is chosen, the ability is removed before anything is asked
        val together = if (slots.size > 1) together(slots) else null
        if (required && together?.canAllBeChosen() == false) return null
        val targets = LinkedHashMap<String, List<TargetRef>>()
        watch?.invoke(modes, targets)
        // A triggered ability's targets may depend on its event ("with lesser mana value", CR 603.3d)
        val e = act.evaluator(arcanum.engine.query.Context(controller, source, names, event = event))
        // inr: a later slot sees the targets chosen for the earlier ones ("up to one target creature that player or that
        // planeswalker's controller controls", CR 601.2c, 603.3d)
        // jou chunk 05, CR 700.2d: a mode's slot reads the targets of its own mode's slots by their names
        fun named(seen: Map<String, List<TargetRef>>) = seen.entries.fold(names) { b, (k, v) -> b.with(k, arcanum.engine.state.NamedValue.Targets(v)) }
        for (slotOf in slots) {
            val slot = slotOf.slot
            val seen = arcanum.engine.casting.Targets.others(slotOf, slots, targets)
            // The choice made must leave enough for the later slots, as a group must keep its slot's limits
            fun leavesEnough(player: PlayerId?, chosen: List<TargetRef>) = require(!required || together == null || together.leavesEnough(slotOf, player, targets + (slotOf.key to chosen))) {
                "No legal targets are left for the rest: choose other targets" }
            // fra: one choice for each player of a per-player slot ("for each opponent, up to one target creature that player
            // controls", CR 601.2c), all under the slot's name
            slot.perPlayer?.let { f ->
                val chosenAll = mutableListOf<TargetRef>()
                val chosenFor = mutableListOf<PlayerId>()
                for (p in act.state.playersFrom(controller).filter { e.matches(f, it) }) {
                    val legal = Targeting.options(act, slot, controller, source, named(seen), seen, self, event = event, slotPlayer = p, pendingKind = pendingKind)
                    val pe = e.with(e.ctx.copy(slotPlayer = p))
                    val max = Targeting.maxTargets(slot, pe)
                    val (options, min) = pe.value(slot.min).let { least ->
                        if (!required || together == null) legal to least else together.leavingEnough(slotOf, p, targets + (slotOf.key to chosenAll), legal, least, max) }
                    // m19: "for each player, choose target permanent that player controls": a player with nothing to choose gets no target,
                    // the others still do (CR 601.2c, 603.3d)
                    if (options.isEmpty()) continue
                    if ((!Targeting.possible(slot, options, min, pe) || (max != null && min > max)) && required) return null
                    val chosen = when {
                        options.size > min -> Targeting.choose(act, controller, source, slot, options, min, max, pe)
                        act.asksEvery(controller) -> act.chooseTargets(controller, source, slot.name, options, options.size, options.size)
                        else -> options
                    }
                    chosenAll += chosen
                    chosen.forEach { _ -> chosenFor += p }
                    leavesEnough(p, chosenAll)
                }
                // ... but with no target for any player, a required slot can't be chosen at all (CR 603.3d)
                if (chosenAll.isEmpty() && required && e.value(slot.min) > 0) return null
                if (chosenAll.isNotEmpty()) {
                    targets[slotOf.key] = chosenAll
                    targetsChosenFor?.invoke(slotOf.key, chosenFor)
                }
                continue
            }
            val legal = Targeting.options(act, slot, controller, source, named(seen), seen, self, event = event, pendingKind = pendingKind)
            val max = Targeting.maxTargets(slot, e)
            val (options, min) = e.value(slot.min).let { least ->
                if (!required || together == null) legal to least else together.leavingEnough(slotOf, null, targets, legal, least, max) }
            // CR 603.3d: too few legal targets, or no group of them within the slot's limits on each other (CR 601.2c), or a divided
            // amount too small to give each of the fewest targets one (CR 601.2d)
            if ((!Targeting.possible(slot, options, min, e) || (max != null && min > max)) && required) return null
            // P5: no decision when every legal target must be chosen, nor when none can be ("up to X", X = 0); a player asked every
            // choice is asked the first of these (Host.askEveryChoice): whoever chooses it
            val choosers = slot.chosenBy?.let { by -> act.state.playersFrom(controller).filter { e.matches(by, it) }.ifEmpty { null } } ?: listOf(controller)
            val chosen = when {
                max != null && max <= 0 -> emptyList()
                options.size <= min -> if (options.isEmpty() || slot.atRandom || choosers.none { act.asksEvery(it) }) options
                    else (act.whoChooses(controller, source, choosers) ?: controller).let { by ->
                        if (act.asksEvery(by)) act.chooseTargets(by, source, slot.name, options, options.size, options.size) else options }
                // dgm: "target … chosen at random": the host picks one (a die with a side for each legal target)
                slot.atRandom -> listOfNotNull(options.getOrNull((act.random(controller, source,
                    arcanum.engine.decision.RandomKind.Die(options.size, 1)) as Answer.DieRolls).results.single() - 1))
                // rvr fixes: "target … of an opponent's choice": the controller picks which opponent, who chooses it (CR 601.2c; 801.5a's example)
                slot.chosenBy != null -> act.chooseTargets(act.whoChooses(controller, source, choosers) ?: controller, source, slot.name, options, min, max)
                else -> act.chooseTargets(controller, source, slot.name, options, min, max)
            }
            // mkm fixes: one controller or owner, shared or different qualities, a total: as for a spell (CR 603.3d, 601.2c)
            Targeting.groupRefusal(slot, chosen, e)?.let { throw IllegalArgumentException(it) }
            leavesEnough(null, chosen)
            if (chosen.isNotEmpty()) targets[slotOf.key] = chosen
        }
        return modes to targets
    }
}
