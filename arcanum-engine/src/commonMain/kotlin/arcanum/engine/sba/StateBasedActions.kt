package arcanum.engine.sba

import arcanum.engine.state.castOrNone
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.deathtouchDamage
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.action.PlannedMove
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Meaning
import arcanum.engine.change.Placed
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.query.Context
import arcanum.engine.state.PlayerId
import arcanum.engine.state.ObjectId
import arcanum.engine.state.heldPhasedOutWhile
import arcanum.engine.state.TargetRef

/**
 * State-based actions (CR 704): checked whenever a player would get priority, all at once, repeated until none apply
 * (CR 704.3, through [arcanum.engine.Perform.settle]); the legend rule asks which to keep ([Continuation.StateBased]).
 * All the actions of one check happen as one event where they move objects (CR 704.3).
 */
internal object StateBasedActions {
    /** Performs every state-based action that applies, once (CR 704.3); [Progress.Done] when none did. */
    fun check(recorder: Recorder): Progress = run(recorder, emptyList())

    fun resume(recorder: Recorder, continuation: Continuation.StateBased, answer: Answer?): Progress =
        run(recorder, continuation.answers + listOfNotNull(answer))

    private fun run(recorder: Recorder, answers: List<Answer>): Progress {
        val mark = recorder.changes.size
        val besides = recorder.besides
        val act = Act(recorder, Asker(answers, arcanum.engine.casting.askerPrefix(recorder.state, "sba")))
        return try {
            once(act)
            Progress.Done
        } catch (n: NeedDecision) {
            recorder.rollback(mark)
            recorder.besides = besides
            Progress.Waiting(Pending(n.decision, Continuation.StateBased(answers = answers)))
        }
    }

    /**
     * one sweep: a "for as long as" effect ends once its condition no longer holds, and stays ended (CR 611.2b). The view judges the condition
     * before applying the layers, so a condition another effect falsifies ("for as long as you control this creature" after an opponent gains
     * control of it, CR 613.1b) is judged here with every continuous effect applied. cr 49: so does what holds a permanent phased out ([arcanum.engine.action.Phasing.heldWhile]).
     */
    private fun endLapsedDurations(act: Act) {
        val state = act.state
        val lasting = state.effects.values.filter { it.duration is arcanum.api.Duration.AsLongAs }
        // cr 49: "It can't phase in for as long as you control this Saga", kept on what is held
        val held = state.battlefield.filter { state.obj(it)?.heldPhasedOutWhile != null }
        if (lasting.isEmpty() && held.isEmpty()) return
        val board = arcanum.engine.query.ViewBoard(state, act.view())
        lasting.filter { !arcanum.engine.view.Layers.active(state, board, it) }.forEach { act.record(arcanum.engine.change.Change.EffectRemoved(it)) }
        held.filter { !arcanum.engine.action.Phasing.heldWhile(state, board, it) }.forEach { id ->
            arcanum.engine.change.Changes.status(state, id, arcanum.engine.state.ObjectStatus.HeldPhasedOutWhile.KEY, null)?.let(act::record)
        }
    }

    private fun once(act: Act) {
        act.recorder.besides {
            endLapsedDurations(act)
            // fin: control changes made by continuous effects (CR 613.1b)
            ControlChanges.notice(act.recorder)
        }
        val state = act.state
        val pre = act.view()
        // hob: storied (CR 702.195a): a static ability, not a state-based action, but checked with them: any time its condition
        // holds, its player gets the designation at once, for the rest of the game; the checks then run again, so continuous
        // effects apply before triggers are looked for (702.195c)
        state.players.filter { !it.lost }.forEach { p ->
            pre.players[p.id]?.mechanics.orEmpty().mapNotNull { (it.mechanic as? Mechanic.GetsDesignation)?.designation }.distinct()
                .filter { it !in state.player(p.id).designations }
                .forEach { act.recorder.besides { act.record(arcanum.engine.change.Changes.designation(p.id, it, true)) } }
        }
        // CR 702.179a: start your engines! gives a player with no speed speed 1 (a state-based action)
        arcanum.engine.turn.Speed.check(act, pre)
        // CR 702.145c, d, f, g: day or night for daybound and nightbound permanents, and their transforming (at once, checked here)
        act.recorder.besides { arcanum.engine.turn.DayNight.check(act, pre) }
        // CR 701.54a: a Ring-bearer another player gained control of stops being one (checked here, as the designation ends at once)
        act.recorder.besides { arcanum.engine.ring.TheRing.check(act, pre) }
        // CR 702.95e: also after changes made by hand (D42), which don't pass through the engine's events
        act.recorder.besides { arcanum.engine.soulbond.Soulbond.unpairWhatEnded(act.recorder) }
        // CR 309.6: a dungeon whose venture marker is on its bottommost room, its room ability gone, is completed
        arcanum.engine.dungeon.Dungeons.check(act)
        // mid chunk 02: the view again after the checks above changed anything (day or night transforming permanents, CR 702.145c, f): the
        // state-based actions judge the permanents as they now are (a Curse face attached as it transformed is an Aura, not a creature)
        val view = act.view()
        val toGraveyard = mutableListOf<ObjectId>()
        val destroyed = mutableListOf<ObjectId>()
        val unattach = mutableListOf<ObjectId>()
        val unbestow = mutableListOf<ObjectId>()
        val cancelling = mutableListOf<ObjectId>()
        val sacrificed = mutableListOf<ObjectId>()

        // CR 704.5a, b, c: a player with 0 or less life, who drew from an empty library, or with 10 or more poison
        // counters loses (unless they can't, CR 104.3b)
        // fra: once one player is left (another won the game, CR 104.2b) the game is over (CR 104.1): nobody loses after
        val over = state.players.count { !it.lost } <= 1
        // Each loser's reason is the first of these that holds (LossReason)
        val losers = if (over) emptyList() else state.players.filter { p ->
            !p.lost && view.players[p.id]?.mechanics.orEmpty().none { it.mechanic == Mechanic.CantLoseGame }
        }.mapNotNull { p ->
            when {
                // "You don't lose the game for having 0 or less life."
                p.life <= 0 && view.players[p.id]?.mechanics.orEmpty().none { it.mechanic == Mechanic.NoLossForZeroLife } ->
                    p.id to arcanum.engine.setup.LossReason.ZeroLife
                p.id in state.emptyDraws -> p.id to arcanum.engine.setup.LossReason.EmptyLibrary
                p.counters(CounterKind.Poison) >= 10 -> p.id to arcanum.engine.setup.LossReason.Poison
                else -> null
            }
        }
        val emptyDraws = state.emptyDraws

        // CR 704.5d: a token in a zone other than the battlefield ceases to exist
        val strayTokens = state.objects.values.filter { it.token && it.zone != Zone.Battlefield } +
            // dsk gaps: CR 704.5e: a copy of a card in a zone other than the Stack or the battlefield ceases to exist
            state.objects.values.filter { it.copyOfCard && it.zone != Zone.Battlefield && it.zone != Zone.Stack &&
                !arcanum.engine.prepare.Prepare.keptInExile(state, it) } // fra: CR 723.3c

        val battlefield = state.battlefield.filter { state.obj(it)?.phasedOut == false }
        battlefield.forEach { id ->
            val o = state.objOrThrow(id)
            val c = view[id]?.characteristics ?: return@forEach
            if (c.isType(CardType.Creature)) {
                val toughness = c.toughness ?: 0
                when {
                    // CR 704.5f: toughness 0 or less: put into the graveyard (not destroyed)
                    toughness <= 0 -> toGraveyard += id
                    // CR 704.5g, h: lethal damage, or any damage from a source with deathtouch: destroyed; iko: lethal damage measured
                    // against its power instead ([arcanum.api.Mechanic.LethalDamageByPower]), still only once damage is marked; cr 08: damage
                    // with deathtouch from a source with wither or infect too, though none is marked (CR 120.3d, 702.2b)
                    o.damage > 0 && o.damage >= (view[id]?.lethalDamageMeasure ?: toughness) || o.deathtouchDamage -> destroyed += id
                }
            }
            // CR 704.5i: a planeswalker with 0 loyalty
            // fra: "Planeswalkers you control aren't put into their owners' graveyards for having 0 loyalty."
            if (c.isType(CardType.Planeswalker) && o.counters(CounterKind.Loyalty) <= 0 &&
                view[id]?.has { it == Mechanic.NoGraveyardForZeroLoyalty } != true) toGraveyard += id
            // CR 704.5v, w: a battle with 0 defense (a Siege not while an ability of its own that triggered waits or is on the Stack)
            if (c.isType(CardType.Battle) && o.counters(CounterKind.Defense) <= 0 && !arcanum.engine.combat.Battles.siegeWaits(state, view, id))
                toGraveyard += id
            // CR 704.5m: an Aura attached to an illegal object or player, or not attached
            // cr 12, CR 303.4d: an Aura that's also a creature first becomes unattached (704.5p, below), then, not attached, is put there too
            // cr 30, CR 310.10, 704.5p: a battle too, whatever else it is
            val unattachable = c.isType(CardType.Creature) || c.isType(CardType.Battle)
            if (c.subtypes.any { it.name == "Aura" } && (!unattachable || o.attachedTo == null)) {
                // CR 702.103f: a bestowed Aura attached illegally or unattached becomes unattached and stops being
                // bestowed (an exception to 704.5m)
                if (!auraLegal(act, id)) { if (o.bestowed) unbestow += id else toGraveyard += id }
            } else if (o.attachedTo != null) {
                // CR 704.5n, p: Equipment or Fortification attached illegally, or anything else attached, becomes unattached
                val host = (o.attachedTo as? TargetRef.Object)?.id
                val hostChars = host?.let { view[it]?.characteristics }
                // cr 50, CR 301.5c, 702.26b: nor to a phased-out permanent, which is treated as though it didn't exist
                val legal = host != null && state.obj(host)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true && !unattachable &&
                    equipsOrFortifies(c.subtypes, creature = false, reconfigure = false, hostChars) { canAttachTo(act, id, host) } && allowedOnto(act, id, host) && !protectedFrom(act, TargetRef.Object(host), id)
                if (!legal) unattach += id
            }
            // CR 704.5q: +1/+1 and -1/-1 counters annihilate
            val plus = o.counters(CounterKind.PowerToughness(1, 1))
            val minus = o.counters(CounterKind.PowerToughness(-1, -1))
            if (plus > 0 && minus > 0) cancelling += id
            // CR 715.4: a Saga with lore counters at least its final chapter, and no chapter ability waiting or on the Stack
            if (c.subtypes.any { it.name == "Saga" }) {
                val final = c.abilities.mapNotNull { ((it.ability as? Ability.Triggered)?.trigger as? Trigger.Chapter)?.chapters?.maxOrNull() }.maxOrNull()
                val busy = state.stackItems.values.any { it.source == id && (it.ability as? Ability.Triggered)?.trigger is Trigger.Chapter } ||
                    state.triggered.any { it.source == id && (it.ability as? Ability.Triggered)?.trigger is Trigger.Chapter }
                if (final != null && o.counters(CounterKind.Lore) >= final && !busy &&
                    // cr 22, CR 101.2, 701.21a: one that can't be sacrificed stays
                    !Actions.cantBeSacrificed(act, id, null)) sacrificed += id
            }
        }

        // cr 52, CR 101.4, 704.3: the choices this check asks for, each player's: they are made in APNAP order, whatever they are about
        val choices = mutableListOf<Pair<PlayerId, () -> Unit>>()
        // CR 704.5x, y: battles without an appropriate protector get one; with none possible, they go to the graveyard
        arcanum.engine.combat.Battles.protectorChoices(act, view, battlefield).forEach { c ->
            choices += c.controller to { if (!c.choose()) toGraveyard += c.battle }
        }

        // woe chunk 01: CR 303.7a, 704.5z: of the Roles one player controls attached to one permanent, all but the one with the newest
        // timestamp go to their owners' graveyards (an Aura gets a new timestamp as it becomes attached, CR 613.7e)
        battlefield.mapNotNull { id ->
            val o = state.objOrThrow(id)
            val host = (o.attachedTo as? TargetRef.Object)?.id ?: return@mapNotNull null
            if (view[id]?.characteristics?.subtypes?.any { it.name == "Role" } != true) return@mapNotNull null
            Triple(id, host, view[id]?.controller ?: o.controller ?: o.owner)
        }.groupBy { it.second to it.third }.values.filter { it.size >= 2 }.forEach { roles ->
            val newest = roles.maxBy { state.objOrThrow(it.first).timestamp }.first
            toGraveyard += roles.map { it.first }.filter { it != newest }
        }

        // CR 704.5j: a player with two or more legendary permanents with the same name chooses one; the rest go
        // fra: permanents the "legend rule" doesn't apply to
        battlefield.filter { view[it]?.characteristics?.supertypes?.contains(Supertype.Legendary) == true &&
            view[it]?.has { m -> m == Mechanic.LegendRuleDoesntApply } != true }
            .groupBy { view[it]?.controller ?: state.objOrThrow(it).owner }
            .flatMap { (player, legends) -> sameNamed(legends) { view[it]?.characteristics?.name }.map { (name, ids) -> (player to name) to ids } }
            .forEach { (key, ids) ->
                choices += key.first to {
                    val kept = (act.ask { Decision.LegendRule(it, key.first, null, key.second, ids) } as Answer.Keep).kept
                    require(kept in ids) { "Keep one of $ids" }
                    toGraveyard += ids.filter { it != kept }
                }
            }
        // cr 29, CR 101.4: the active player chooses first, then the others in turn order, each knowing the choices before
        choices.sortedBy { (player, _) -> state.apnap().indexOf(player) }.forEach { (_, choose) -> choose() }

        // cr 73, CR 704.3, 704.5b: these attempts are checked now; one the instructions replacing a loss make is for the next check
        emptyDraws.forEach { p -> act.record(Change.EmptyLibraryDraw(p, true, false)) }
        // aer chunk 02: CR 614.1a, 704.7: "If you would lose the game, instead exile this creature and …": one replacement for every reason the
        // player would lose now. Its instructions run first; an object they moved isn't there for this check's other actions (a creature with
        // lethal damage exiled so isn't destroyed: a move skips what is gone, the rest is for what is still [there])
        // ala chunk 02a, CR 704.5b: what this check has seen is done with before those instructions: a draw from an empty library they make ("instead …
        // draw seven cards") came after it, so the next check sees it
        emptyDraws.forEach { p -> act.record(Change.EmptyLibraryDraw(p, true, false)) }
        val lost = losers.mapNotNull { (player, reason) -> Actions.loss(act, null, player, reason) }
        // CR 704.3: all at once
        lost.forEach(act::record)
        if (strayTokens.isNotEmpty()) act.record(Change.Removed(strayTokens.map { Placed(it, state.positionOf(it.id)) }
            .sortedByDescending { it.index }.let { placed -> recomputeIndexes(act, placed) }))
        val graveyard = toGraveyard.distinct()
        val destroyable = destroyed.distinct().filter { it !in graveyard && view[it]?.has { m -> m == Mechanic.Indestructible } != true }
        val moves = graveyard.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.StateBased)) } +
            destroyable.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.StateBased, Meaning.Destroyed)) } +
            sacrificed.filter { it !in graveyard && it !in destroyable }.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.StateBased, Meaning.Sacrificed)) }
        // cr 12, CR 704.8: the permanents that leave are moved before this check's other actions are recorded, so what is known of them (undying's
        // +1/+1 counter, the Equipment attached to them) is from before any of those: only what is still there loses counters or is unattached
        if (moves.isNotEmpty()) Actions.move(act, null, moves)
        fun there(id: ObjectId) = act.state.obj(id)?.zone == Zone.Battlefield
        cancelling.filter(::there).forEach { id ->
            val plus = CounterKind.PowerToughness(1, 1)
            val minus = CounterKind.PowerToughness(-1, -1)
            val n = act.state.objOrThrow(id).let { minOf(it.counters(plus), it.counters(minus)) }
            if (n > 0) listOf(plus, minus).forEach { act.record(Changes.counters(act.state, TargetRef.Object(id), it, -n, listOf(Meaning.StateBased))) }
        }
        Actions.attachTogether(act, unattach.filter(::there).map { it to null })
        unbestow.filter(::there).forEach { id ->
            if (act.state.objOrThrow(id).attachedTo != null) Actions.attach(act, id, null)
            Bestow.cease(act, id)
        }
        // cr 08: damage from a source with deathtouch counts only for the check after it (CR 704.5h): a creature it didn't destroy (an
        // indestructible one) isn't destroyed for it later
        act.state.battlefield.mapNotNull { act.state.obj(it) }.filter { it.deathtouchDamage }.forEach {
            act.record(Change.DamageMarked(it.id, it.damage, it.damage, true, false))
        }
    }

    /** CR 702.103e–g: what stops a bestowed Aura or Aura spell being bestowed. */
    object Bestow {
        /** It ceases to be bestowed: the effect making it an Aura ends (it is a creature again). */
        fun cease(act: Act, id: ObjectId) = cease(act.recorder, id)

        fun cease(recorder: arcanum.engine.change.Recorder, id: ObjectId) {
            val o = recorder.state.objOrThrow(id)
            if (o.bestowed) arcanum.engine.change.Changes.cast(recorder.state, id, o.castOrNone.copy(alternative = null))?.let(recorder::record)
        }

        // cr 44
        /** What was bestowed on [hosts], permanents that have just left the battlefield, becomes unattached and ceases to be bestowed at once, not
         * at the next check of state-based actions (CR 701.3d, 702.103f). One that is phased out does as it phases in (CR 702.103g). */
        fun hostsLeft(recorder: arcanum.engine.change.Recorder, hosts: Collection<ObjectId>) {
            if (hosts.isEmpty()) return
            val s = recorder.state
            s.phasedIn.filter { b -> s.obj(b)?.let { o -> o.bestowed && (o.attachedTo as? TargetRef.Object)?.id in hosts } == true }.forEach { id ->
                val o = s.objOrThrow(id)
                recorder.record(Change.Attached(id, o.attachedTo, null, o.timestamp, o.timestamp))
                cease(recorder, id)
            }
        }
    }

    // cr 38
    /** CR 704.5j, 201.2a: the groups of two or more of one player's [legends] with the same name, each with the name they share. A permanent with two names
     * (a Room with both doors unlocked, CR 709.5) is in a group for each: one that shares its left half's name and one that shares its right half's don't
     * have the same name as each other. The same permanents sharing both names are one group. */
    private fun sameNamed(legends: List<ObjectId>, nameOf: (ObjectId) -> String?): List<Pair<String, List<ObjectId>>> {
        val byName = LinkedHashMap<String, MutableList<ObjectId>>()
        legends.forEach { id -> nameOf(id)?.split(" // ")?.filter { it.isNotEmpty() }?.distinct()?.forEach { byName.getOrPut(it) { mutableListOf() } += id } }
        return byName.entries.filter { it.value.size >= 2 }.groupBy({ it.value.toList() }, { it.key }).map { (ids, names) -> names.joinToString(" // ") to ids }
    }

    /** Removing several objects from the same zone: each [Placed] index is its position once the ones before it in the
     * list are gone (removal applies in order). */
    private fun recomputeIndexes(act: Act, placed: List<Placed>): List<Placed> {
        val scratch = act.state.deepCopy()
        return placed.map { p ->
            val index = scratch.zone(p.obj.zone, p.obj.owner).indexOf(p.obj.id)
            val result = Placed(p.obj, index)
            scratch.apply(Change.Removed(listOf(result)))
            result
        }
    }

    /** CR 303.4d, 704.5m: an Aura is legal attached to what its enchant ability allows. */
    private fun auraLegal(act: Act, id: ObjectId): Boolean {
        val o = act.state.objOrThrow(id)
        val host = o.attachedTo ?: return false
        val view = act.view()
        val enchant = view[id]?.mechanics.orEmpty().mapNotNull { a -> (a.mechanic as? Mechanic.CanEnchant)?.what }
        return canEnchant(act, id, view[id]?.controller ?: o.owner, enchant, host, staying = true)
    }

    /** rvr fixes, CR 701.3a, b: whether the permanent [id] can be attached to [host] as it is: an Aura as its enchant abilities allow, an
     * Equipment to a creature (or as its abilities allow, CR 301.5c), a Fortification to a land (CR 301.6), without protection from it
     * (CR 702.16c, d). cr 21: nothing else can be, nor an Aura or Fortification that's also a creature (CR 303.4d, 301.6), nor an Equipment
     * that's one, unless it has reconfigure (CR 301.5c); cr 30: nor any battle (CR 310.10). */
    internal fun canBeAttached(act: Act, id: ObjectId, host: TargetRef): Boolean {
        val view = act.view()
        val c = view[id]?.characteristics ?: return false
        if (c.isType(CardType.Battle)) return false
        val creature = c.isType(CardType.Creature)
        if (c.subtypes.any { it.name == "Aura" }) return !creature && canEnchant(act, id, view[id]?.controller ?: act.state.objOrThrow(id).owner,
            view[id]?.mechanics.orEmpty().mapNotNull { a -> (a.mechanic as? Mechanic.CanEnchant)?.what }, host)
        val hostId = (host as? TargetRef.Object)?.id ?: return false
        val hostChars = view[hostId]?.characteristics
        return hostId != id && act.state.obj(hostId)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true &&
            equipsOrFortifies(c.subtypes, creature, c.hasKeyword(arcanum.api.Keyword.Reconfigure), hostChars) { canAttachTo(act, id, hostId) } && allowedOnto(act, id, hostId) && !protectedFrom(act, host, id)
    }

    // cr 40
    /** Whether an artifact with [subtypes], no Aura and no battle, can be attached to a permanent with the characteristics [host]: an Equipment only
     * to a creature or what its abilities allow ([otherHost], CR 301.5), a Fortification only to a land (CR 301.6), so one that is both only to what
     * is both; also being a [creature] only an Equipment with [reconfigure] (CR 301.5c, 301.6); what is neither to nothing (CR 701.3b). */
    internal fun equipsOrFortifies(subtypes: List<arcanum.api.Subtype>, creature: Boolean, reconfigure: Boolean, host: arcanum.engine.view.Characteristics?,
                                   otherHost: () -> Boolean): Boolean {
        val equipment = subtypes.any { it.name == "Equipment" }
        val fortification = subtypes.any { it.name == "Fortification" }
        return (equipment || fortification) && !(creature && (fortification || !reconfigure)) &&
            (!equipment || host?.isType(CardType.Creature) == true || otherHost()) && (!fortification || host?.isType(CardType.Land) == true)
    }

    /**
     * CR 303.4d, 303.4f, 704.5m: whether Aura [aura], controlled by [controller] and with enchant abilities allowing
     * [enchant], can be attached to [host]: a permanent, or a card in a zone [enchant] names (not a phased-out one, CR 702.26b) other than itself or a player still in the game, each of [enchant]
     * allowing it, without protection from the Aura (CR 702.16c). Also asked of an Aura about to enter (CR 303.4f, i).
     * [staying]: whether the Aura attached to it may stay (see [protectedFrom]).
     */
    internal fun canEnchant(
        act: Act, aura: ObjectId, controller: PlayerId, enchant: List<TargetKind>, host: TargetRef,
        board: arcanum.engine.query.Board = act.board(), staying: Boolean = false,
    ): Boolean {
        val e = arcanum.engine.query.Evaluator(board, Context(controller, aura))
        return when (host) {
            // vcube chunk 02: a card in the zone its enchant abilities name ("enchant creature card in a graveyard", CR 303.4a, 303.4c), else a permanent
            is TargetRef.Object -> act.state.obj(host.id)?.let { !it.phasedOut && it.zone in enchantedZones(enchant) } == true && host.id != aura && enchant.all { what ->
                when (what) {
                    is TargetKind.Objects -> e.matches(what.filter, host.id)
                    is TargetKind.Either -> e.matches(what.objects, host.id)
                    is TargetKind.Players -> false
                }
            }
            is TargetRef.Player -> !act.state.player(host.id).lost && enchant.all { what ->
                when (what) {
                    is TargetKind.Players -> e.matches(what.filter, host.id)
                    is TargetKind.Either -> e.matches(what.players, host.id)
                    is TargetKind.Objects -> false
                }
            }
        } && !protectedFrom(act, host, aura, board, staying)
    }

    // vcube chunk 02
    /** The zones an object that an Aura with [enchant] can enchant may be in: those all of its enchant abilities name (CR 702.5c), the battlefield
     * for one that names none (CR 109.2). */
    internal fun enchantedZones(enchant: List<TargetKind>): Set<Zone> = enchant.map { what ->
        when (what) {
            is TargetKind.Objects -> arcanum.engine.query.Evaluator.zonesIn(what.filter)
            is TargetKind.Either -> arcanum.engine.query.Evaluator.zonesIn(what.objects)
            is TargetKind.Players -> emptySet()
        }.ifEmpty { setOf(Zone.Battlefield) }
    }.reduceOrNull { a, b -> a intersect b } ?: setOf(Zone.Battlefield)

    /** CR 702.16c, d: a permanent or player with protection can't be enchanted by an Aura, or equipped or fortified by
     * an Equipment or Fortification, with that quality. [staying]: asked by the state-based action of an Aura attached to it, which
     * a protection that doesn't remove such Auras leaves (CR 702.16n); others of its protections act as normal. */
    internal fun protectedFrom(act: Act, host: TargetRef, attachment: ObjectId, board: arcanum.engine.query.Board = act.board(), staying: Boolean = false): Boolean {
        val mechanics = when (host) {
            is TargetRef.Object -> act.view()[host.id]?.mechanics.orEmpty()
            is TargetRef.Player -> act.view().players[host.id]?.mechanics.orEmpty()
        }
        return mechanics.any { a ->
            val p = a.mechanic as? Mechanic.Protection ?: return@any false
            // m21 fixes: the protection's own names (a granted keyword reads its granter's choice, CR 607.2d)
            val e = arcanum.engine.query.Evaluator(board, Context(a.controller, a.source ?: (host as? TargetRef.Object)?.id, a.names))
            e.matches(p.from, attachment) && !(staying && p.sparing?.let { e.matches(it, attachment) } == true)
        }
    }

    /** dtk chunk 07: whether [attachment]'s own restrictions ([Mechanic.CanAttachOnlyTo]) let it be attached to [host] (CR 301.5c, 701.3a). */
    private fun allowedOnto(act: Act, attachment: ObjectId, host: ObjectId): Boolean =
        act.view()[attachment]?.mechanics.orEmpty().all { a ->
            val m = a.mechanic as? Mechanic.CanAttachOnlyTo ?: return@all true
            act.evaluator(Context(a.controller, attachment)).matches(m.what, host)
        }

    private fun canAttachTo(act: Act, equipment: ObjectId, host: ObjectId): Boolean =
        act.view()[equipment]?.mechanics.orEmpty().any { a ->
            val m = a.mechanic as? Mechanic.CanAttachTo ?: return@any false
            act.evaluator(Context(a.controller, equipment)).matches(m.what, host)
        }
}
