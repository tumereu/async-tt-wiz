package arcanum.engine.resolution

import arcanum.engine.change.sumSaturated
import arcanum.engine.change.timesSaturated
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.status
import arcanum.engine.state.turned
import arcanum.engine.state.withStatus
import arcanum.engine.state.copyOfCard
import arcanum.engine.state.deathtouchDamage
import arcanum.engine.state.goadedBy
import arcanum.engine.state.lastTransformed
import arcanum.engine.state.mergedBelow
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.KeywordActionKind
import arcanum.api.kind
import arcanum.api.KeywordExpansions
import arcanum.api.Layout
import arcanum.api.ManaKind
import arcanum.api.ManaSymbol
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.action.Actions
import arcanum.engine.action.Cause
import arcanum.engine.action.PlannedMove
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.DamageDealt
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Placed
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Evaluator
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.GameObject
import arcanum.engine.state.ManaUnit
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TokenIds
import arcanum.engine.trigger.Triggers

/**
 * Every one-shot [Effect] of arcanum-api (CR 610), performed through the event pipeline ([Actions]). Objects that left
 * their zone can be read (last known information, CR 608.2h) but not acted on (CR 400.7). Effects that produce objects
 * bind them ([Effect] KDoc): `bind`, or `preBind`/`postBind` around a zone change (D21).
 */
internal object Effects {
    fun perform(scope: Scope, effect: Effect) {
        val act = scope.act
        val cause = scope.cause
        // m14 fixes 2, CR 118.12: done to all of a group, it is done also when nothing is in the group
        if (Impossible.doneToAll(effect) && !Impossible.cantBeDone(scope, scope.actor, effect)) act.actionsBegun++
        when (effect) {
            is Effect.DealDamage -> dealDamage(scope, effect)
            is Effect.Fight -> {
                // CR 701.14: each deals damage equal to its power to the other, as one event
                val a = scope.affected(effect.first).firstOrNull { creatureOnBattlefield(scope, it) }
                val b = scope.affected(effect.second).firstOrNull { creatureOnBattlefield(scope, it) }
                if (a != null && b != null) {
                    val e = scope.eval()
                    // dtk chunk 07: "Whenever a creature you control fights"
                    act.record(Change.Happened(arcanum.engine.change.GameEvent.Fought(a, b)))
                    val power = e.property(arcanum.api.NumericProperty.Power, a)
                    // CR 701.14c: fighting itself, it deals damage to itself once, twice its power
                    val result = Actions.damage(act, cause, if (a == b) listOf(DamageDealt(a, TargetRef.Object(a), power.timesSaturated(2))) else listOf(
                        DamageDealt(a, TargetRef.Object(b), power),
                        DamageDealt(b, TargetRef.Object(a), e.property(arcanum.api.NumericProperty.Power, b)),
                    ))
                    // tla: the damage the first dealt to the second, and its excess (CR 120.4a)
                    effect.bind?.let { bind ->
                        scope.bind(bind, NamedValue.Number(result.dealt.filter { it.source == a && it.recipient == TargetRef.Object(b) }.sumSaturated { it.amount }))
                        scope.bind(Evaluator.EXCESS_PREFIX + bind, NamedValue.Number(result.excessTo[TargetRef.Object(b)] ?: 0))
                    }
                } else effect.bind?.let { bind ->
                    scope.bind(bind, NamedValue.Number(0))
                    scope.bind(Evaluator.EXCESS_PREFIX + bind, NamedValue.Number(0))
                }
            }
            is Effect.Destroy -> {
                // avr fixes, CR 608.2d, 702.12b: "destroy one of those permanents at random" is one instruction: a permanent that can't be destroyed isn't
                // picked. One picked by an instruction before ("Choose a creature at random …. Destroy that creature.") may be
                val ids = onBattlefield(scope, effect.objects) { act.state.obj(it)?.zone == Zone.Battlefield && act.view()[it]?.has { m -> m == Mechanic.Indestructible } != true }
                scope.bind(effect.preBind, NamedValue.Objects(ids))
                val batch = scope.batch
                if (batch != null) {
                    val view = act.view()
                    // CR 122.1c: shield counters replace the destruction as the batch moves (Actions.move)
                    val ok = ids.filter { id -> view[id]?.has { it == Mechanic.Indestructible } != true }
                    batch += Batched(scope, ok.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Destroyed)) }, effect.postBind, effect.noRegeneration,
                        then = { moved -> destroyedIntoGraveyard(scope, effect, moved) }, destroyed = effect.preBind)
                } else {
                    val moved = Actions.destroy(act, cause, ids, effect.noRegeneration)
                    scope.bind(effect.preBind, NamedValue.Objects(moved.keys.toList()))
                    scope.bind(effect.postBind, NamedValue.Objects(moved.values.toList()))
                    destroyedIntoGraveyard(scope, effect, moved)
                }
            }
            is Effect.Sacrifice -> {
                // CR 701.21a: a player sacrifices only permanents they control (a delayed "sacrifice it" does nothing once
                // another player has gained control of it)
                val by = effect.by?.let { scope.players(it).toSet() }
                val ids = onBattlefield(scope, effect.objects).filter { by == null || act.controllerOf(it) in by }
                // hou sweep: one that can't be sacrificed wasn't (CR 101.2): it isn't among those "sacrificed this way"
                val able = ids.filter { id -> !Actions.cantBeSacrificed(act, id, scope.causedBy) }
                scope.bind(effect.preBind, NamedValue.Objects(able))
                moveOrBatch(scope, able.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Sacrificed)) }, effect.postBind)
            }
            is Effect.Move -> move(scope, effect)
            is Effect.Draw -> {
                // reaudit2 fixes 05: the number determined for the draw, for a later "that many" (CR 608.2h); cr 63: once, before anyone draws (here and below)
                val count by lazy { scope.value(effect.count).coerceAtLeast(0) } // cr 30, CR 107.1b
                scope.players(effect.players).forEach { p ->
                    scope.bind(effect.countBind, NamedValue.Number(count))
                    val drawn = Actions.draw(act, cause, p, count)
                    scope.bind(effect.preBind, NamedValue.Objects(drawn.keys.toList()))
                    scope.bind(effect.postBind, NamedValue.Objects(drawn.values.toList()))
                }
            }
            is Effect.Discard -> discard(scope, effect)
            is Effect.Mill -> {
                // cr 59, CR 101.4, 608.2f, 603.2c: the players mill at the same time, one event
                val count by lazy { scope.value(effect.count) }
                val moves = scope.players(effect.players).flatMap { p -> Actions.milling(act, cause, p, count, taken = scope.leaving) }
                scope.bind(effect.preBind, NamedValue.Objects(moves.map { it.id }))
                moveOrBatch(scope, moves, effect.postBind)
            }
            is Effect.Scry -> {
                val count by lazy { scope.value(effect.count) }
                scope.players(effect.players).forEach { p -> scry(scope, p, count, effect.bind) }
            }
            is Effect.Surveil -> {
                val count by lazy { scope.value(effect.count) }
                scope.players(effect.players).forEach { p -> surveil(scope, p, count, effect.bind, effect.onTop) }
            }
            is Effect.Search -> search(scope, effect)
            is Effect.Shuffle -> {
                val players = scope.players(effect.library)
                fun shuffle(player: PlayerId) = Actions.shuffle(act, player, effect.except?.let { scope.objects(it) }.orEmpty(), scope.self)
                // cr 65, CR 608.2c, 701.24a: cards an instruction before put into a library (or took out of it) whose move still waits for the other
                // players' are moved before it is shuffled
                val waiting = players.filter { p -> scope.batch.orEmpty().any { b -> b.moves.any { m -> act.state.obj(m.id).let { it?.owner == p && (m.to == Zone.Library || it.zone == Zone.Library) } } } }
                (players - waiting.toSet()).forEach(::shuffle)
                if (waiting.isNotEmpty()) scope.batch?.add(Batched(scope, emptyList(), null, then = { waiting.forEach(::shuffle) }))
            }
            is Effect.Reorder -> reorder(scope, effect)
            is Effect.Reveal -> {
                val ids = scope.objects(effect.objects)
                act.show(scope.actor, ids, public = true)
                if (ids.isNotEmpty()) act.record(Change.Happened(GameEvent.Revealed(revealer(scope, ids), ids)))
                scope.bind(effect.bind, NamedValue.Objects(ids))
            }
            is Effect.LookAt -> {
                val ids = scope.objects(effect.objects)
                act.show(scope.players(effect.players).firstOrNull() ?: scope.actor, ids, look = true)
                scope.bind(effect.bind, NamedValue.Objects(ids))
            }
            is Effect.GainLife -> {
                val amount by lazy { scope.value(effect.amount) }
                val total = scope.players(effect.players).sumSaturated { Actions.gainLife(act, cause, it, amount) }
                scope.bind(effect.bind, NamedValue.Number(total))
            }
            is Effect.LoseLife -> {
                val amount by lazy { scope.value(effect.amount) }
                val total = scope.players(effect.players).sumSaturated { Actions.loseLife(act, cause, it, amount) }
                scope.bind(effect.bind, NamedValue.Number(total))
            }
            // CR 119.5: setting a life total is gaining or losing the difference
            is Effect.SetLife -> {
                val amount by lazy { scope.value(effect.amount) }
                scope.players(effect.players).forEach { p ->
                    val diff = amount - act.state.player(p).life
                    if (diff > 0) Actions.gainLife(act, cause, p, diff) else if (diff < 0) Actions.loseLife(act, cause, p, -diff)
                }
            }
            is Effect.PutCounters -> putCounters(scope, effect)
            // CR 122.1, 702.62a: counters come off objects in any zone (time counters on a suspended card in exile)
            is Effect.RemoveCounters -> {
                var removed = 0
                // rna chunk 07a: "remove any number of +1/+1 counters from among creatures you control": that many in all, the effect's controller
                // picking each counter where there is a choice (CR 608.2d), as many as there are when fewer (CR 609.3)
                val counted = arcanum.engine.casting.CounterCosts.counted(effect.amount)
                if (effect.distributed) {
                    val ids = onBattlefield(scope, effect.objects)
                    val available = ids.sumOf { id -> act.state.objOrThrow(id).counters.filter { effect.kind == null || it.kind == effect.kind }.sumOf { maxOf(it.count, 0) } }
                    removed = Actions.removeChosenCountersAmong(act, scope.you, scope.self, ids, minOf(scope.value(effect.amount), available), distributed = true,
                        kind = effect.kind, counted = counted)
                    effect.bind?.let { scope.bind(it, NamedValue.Number(removed)) }
                    return
                }
                scope.affected(effect.objects).distinct().filter { act.state.obj(it) != null }.forEach { id ->
                    // CR 608.2d: of no named kind, the effect's controller chooses which counters (mh3 chunk 11, mom)
                    removed += Actions.removeChosenCounters(act, scope.you, scope.self, id, effect.kind, scope.value(effect.amount), counted = counted)
                }
                // mh3 chunk 12: a player's counters ("… from another target permanent or opponent"), of a kind the effect's controller chooses
                // when they have several (CR 122.1, 608.2d)
                effect.players?.let { scope.players(it) }.orEmpty().distinct().forEach { p ->
                    // m19: removing at least all of them ("Target opponent loses all counters") leaves nothing to choose (CR 608.2d)
                    val matching = act.state.player(p).counters.filter { it.count > 0 && (effect.kind == null || it.kind == effect.kind) }
                    if (matching.size > 1 && scope.value(effect.amount) >= matching.sumOf { it.count }) {
                        matching.forEach { removed += Actions.removeCounters(act, TargetRef.Player(p), it.kind, it.count) }
                        return@forEach
                    }
                    repeat(scope.value(effect.amount)) {
                        val have = act.state.player(p).counters.filter { it.count > 0 && (effect.kind == null || it.kind == effect.kind) }.map { it.kind }
                        if (have.isEmpty()) return@forEach
                        val chooser = cause?.controller ?: act.state.turn.active
                        val kind = if (have.size == 1 && !(effect.kind == null && counted && act.asksEvery(chooser))) have.single() else {
                            val labels = have.map { counterLabel(it) }
                            have[labels.indexOf(act.chooseOption(chooser, null, labels,
                                text = "Choose the kind of counter to remove")).coerceAtLeast(0)]
                        }
                        removed += Actions.removeCounters(act, TargetRef.Player(p), kind, 1)
                    }
                }
                // gtc: "Draw that many cards": the number actually removed
                effect.bind?.let { scope.bind(it, NamedValue.Number(removed)) }
            }
            is Effect.GivePlayerCounters -> {
                val amount by lazy { scope.value(effect.amount) }
                scope.players(effect.players).forEach { p -> Actions.putCounters(act, cause, TargetRef.Player(p), effect.kind, amount) }
            }
            // ktk fixes, CR 701.19a: a regenerated permanent's controller taps it, whoever's effect regenerates it
            is Effect.Tap -> if (effect.objects == Objects.Bound(Actions.REGENERATED)) onBattlefield(scope, effect.objects).forEach { id ->
                Actions.tap(act, listOf(id), true, cause = scope.cause.copy(controller = act.controllerOf(id) ?: scope.cause.controller)) }
                else Actions.tap(act, onBattlefield(scope, effect.objects), true, cause = scope.cause)
            is Effect.Untap -> Actions.tap(act, onBattlefield(scope, effect.objects), false)
            is Effect.Attach -> {
                // CR 701.3b: what can't legally be attached to it doesn't move
                // (several at once: their new timestamps in APNAP order, CR 613.7m)
                // m14 fixes, CR 301.5c, 303.4d: to be attached to more than one (two tokens made instead of one), each goes to the one its
                // controller chooses, all chosen before any moves
                val hosts = recipients(scope, effect.to)
                Actions.inTimestampOrder(act.state, onBattlefield(scope, effect.objects), act::controllerOf)
                    .mapNotNull { id -> hostOf(scope, id, hosts)?.let { id to it } }.let { moving -> Actions.attachTogether(act, moving) }
            }
            is Effect.Unattach -> Actions.attachTogether(act, onBattlefield(scope, effect.objects).map { it to null })
            // CR 701.28: only a transforming double-faced permanent transforms; it gets a new timestamp (CR 613.7g). What
            // represents it decides, not its copiable values (CR 712.7): a double-faced token does, a copy on a one-faced card doesn't
            is Effect.Transform -> {
                // cr 66, CR 701.27a, 603.10: judged before any of them transforms, and all transform at once
                val transformed = Actions.inTimestampOrder(act.state, onBattlefield(scope, effect.objects), act::controllerOf).filter { canTransform(scope, it) }
                if (transformed.isNotEmpty()) turnOver(act, transformed)
                // mid fixes: "if this creature didn't transform this way" (CR 701.27d)
                effect.bind?.let { scope.bind(it, NamedValue.Objects(transformed)) }
            }
            // CR 707.3, 110.5: a flip card flips, and so does a permanent that's a copy of one; the status is the object's own, and
            // what isn't a flip card keeps the face it has up (CR 712.6c)
            is Effect.Flip -> onBattlefield(scope, effect.objects).forEach { id ->
                val o = act.state.objOrThrow(id)
                if (act.view()[id]?.copiable?.faceUp?.layout != Layout.Flip || o.flipped) return@forEach
                act.record(if (o.definition.layout == Layout.Flip) Change.Face(id, 0, 1, listOf(Meaning.Flipped))
                    else Change.Status(id, StatusFlag.Flipped, false, true, listOf(Meaning.Flipped)))
            }
            // CR 116.2b, j: every way a permanent or a conspiracy in the command zone is turned face up, special actions included (CR 702.37e, 702.106c)
            is Effect.TurnFaceUp -> act.recorder.turnedTogether { // cr 66, CR 603.10: all at once
              val turned = mutableListOf<ObjectId>()
              Actions.inTimestampOrder(act.state, scope.affected(effect.objects).distinct().filter { act.state.obj(it)?.zone.let { z ->
                z == Zone.Battlefield || z == Zone.Command || z == Zone.Exile } }, act::controllerOf).map { it to
                (act.state.objOrThrow(it).zone != Zone.Exile && act.view()[it]?.has { m -> m == Mechanic.CantBeTurnedFaceUp } == true) }.forEach { (id, cant) ->
                val o = act.state.objOrThrow(id)
                if (!o.faceDown) return@forEach
                // mh3 chunk 12: "Turn the exiled card face up." a card exiled face down: everyone sees it (CR 406.3, 708.8)
                if (o.zone == Zone.Exile) {
                    act.show(o.owner, listOf(id), public = true)
                    act.record(Change.Status(id, StatusFlag.FaceDown, true, false, listOf(Meaning.TurnedFaceUp)))
                    return@forEach
                }
                if (cant) return@forEach
                // CR 708.8: turned face up, everyone sees it; ktk fixes 3, CR 731.2f: every face-down card of it
                act.record(Change.Shown(null, o.faceDownCards))
                // CR 701.40g, 701.58g: a manifested or cloaked instant or sorcery card is revealed and left face down; nothing triggers
                if (spellCardFaceDown(act.state.objOrThrow(id))) {
                    act.record(Change.Happened(GameEvent.Revealed(o.controller ?: o.owner, o.faceDownCards)))
                    return@forEach
                }
                // CR 702.37f, 702.168e: the X of the cost it was turned up for, read by its turned-face-up abilities
                val x = effect.x?.let { Meaning.CostX(scope.value(it)) }
                // cr 73: and, for as long as it is this object, by its other abilities ("As this creature is turned face up, …" too)
                arcanum.engine.change.Changes.status(act.state, id, arcanum.engine.state.ObjectStatus.TurnedUpX.KEY, x?.let { arcanum.engine.state.ObjectStatus.TurnedUpX(it.x) })
                    ?.let(act::record)
                act.record(Change.Status(id, StatusFlag.FaceDown, true, false, listOfNotNull(Meaning.TurnedFaceUp, x)))
                componentsTurned(act, id)
                // CR 708.2a: face down again later, by an effect that lists no characteristics, it is a plain 2/2 (no disguise's ward)
                arcanum.engine.change.Changes.status(act.state, id, arcanum.engine.state.ObjectStatus.TurnedFaceUp.key, arcanum.engine.state.ObjectStatus.TurnedFaceUp)?.let(act::record)
                // CR 701.40a, 701.58a: what lasts only while it is face down ends
                o.marks.filter { arcanum.api.MarkClear.TurnedFaceUp in arcanum.api.MarkRules.of(it).clears }.forEach { Actions.tapStatus(act, id, StatusFlag.Marked(it), false) }
                // CR 613.7f: it gets a new timestamp
                act.record(Change.Restamped(id, o.timestamp, act.state.nextTimestamp()))
                effect.counters.forEach { c -> Actions.putCounters(act, cause, TargetRef.Object(id), c.kind, scope.value(c.amount)) }
                turned += id
              }
              turned.forEach { id ->
                // mkm: CR 614.1e: "As this creature is turned face up, …" happens as it turns, before anything sees it face up
                asTurnedFaceUp(scope, id)
                // CR 702.106c: a conspiracy's hidden agenda reveals the chosen name
                arcanum.engine.conspiracy.Conspiracies.revealed(act, id)
              }
            }
            is Effect.TurnFaceDown -> Actions.inTimestampOrder(act.state, onBattlefield(scope, effect.objects), act::controllerOf).forEach { id ->
                val o = act.state.objOrThrow(id)
                if (o.faceDown) return@forEach
                // cr 04, CR 712.13, 713.7: double-faced permanents and meld cards can't be turned face down
                // ktk fixes 3, CR 731.2j: nor can a merged permanent with a double-faced component
                if ((listOf(o.definition) + (o.mergedAbove + o.mergedBelow).map { it.definition })
                    .any { it.layout == Layout.Transform || it.layout == Layout.ModalDoubleFaced || it.layout is Layout.Meld }) return@forEach
                act.record(Change.Status(id, StatusFlag.FaceDown, false, true, listOf(Meaning.TurnedFaceDown)))
                componentsTurned(act, id)
                act.record(Change.Restamped(id, o.timestamp, act.state.nextTimestamp()))
            }
            is Effect.PhaseOut -> {
                // mh2: "until this enchantment leaves the battlefield": if it already left, nothing phases out (CR 610.3)
                val until = effect.untilLeaves?.let { scope.objects(it) }
                if (until != null && until.none { act.state.obj(it)?.zone == Zone.Battlefield }) { scope.bind(effect.bind, NamedValue.Objects(emptyList())); return }
                // m21: what is attached to them phases out with them, indirectly, also when it would phase out directly too (CR 702.26g-h)
                val all = onBattlefield(scope, effect.objects)
                val indirect = arcanum.engine.action.Phasing.attachedTo(act.state, all)
                val phased = all - indirect
                // reaudit cr 01: each phases in during the untap step of the player who controls it now (CR 502.1, 702.26a)
                val controllers = phased.associateWith { act.controllerOf(it) }
                val seen = (phased + indirect).associateWith { act.snapshot(it) } // cr 67
                act.recorder.atOnce { // cr 45, CR 603.8
                    arcanum.engine.action.Phasing.phaseOutIndirectly(act.recorder, indirect, seen)
                    phased.forEach {
                        Actions.tapStatus(act, it, StatusFlag.PhasedOut, true, listOf(Meaning.PhasedOut))
                        controllers[it]?.let { p -> arcanum.engine.action.Phasing.phasedOutUnder(act.recorder, it, p) }
                        arcanum.engine.action.Phasing.seenAs(act.recorder, it, seen[it])
                        if (until != null) arcanum.engine.change.Changes.status(act.state, it, arcanum.engine.state.ObjectStatus.HeldPhasedOut.key, arcanum.engine.state.ObjectStatus.HeldPhasedOut)?.let(act::record)
                    }
                }
                // dmu: "It can't phase in for as long as you control this Saga" (CR 611.2b: if you no longer control it, the hold does nothing)
                effect.whileYouControl?.let { scope.objects(it).firstOrNull() }?.let { source ->
                    val held = arcanum.engine.state.ObjectStatus.HeldPhasedOutWhile(source, scope.you)
                    phased.forEach { arcanum.engine.change.Changes.status(act.state, it, held.key, held)?.let(act::record) }
                }
                scope.bind(effect.bind, NamedValue.Objects(phased))
                if (until != null && phased.isNotEmpty()) createDelayed(scope,
                    Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound(UNTIL_SOURCE)), from = Zone.Battlefield)),
                    Instructions(steps = listOf(Step.Do(Effect.PhaseIn(Objects.Bound(UNTIL_RETURNED))))),
                    duration = null, repeats = false,
                    extra = mapOf(UNTIL_SOURCE to NamedValue.Objects(until), UNTIL_RETURNED to NamedValue.Objects(phased)), oneShot = true)
            }
            // mh2: phasing in (CR 702.26c)
            // trk: not while "Permanents can't phase in" applies (CR 101.2)
            // m21: nor while an effect says it can't phase in (CR 702.26a)
            is Effect.PhaseIn -> scope.objects(effect.objects).filter { act.state.obj(it)?.phasedOut == true && !cantPhaseIn(act.state, it) }
                .takeIf { act.view().game.rules.none { it.mechanic == Mechanic.PermanentsCantPhaseIn } }.orEmpty().also { phasing ->
                act.recorder.atOnce { // cr 45, CR 603.8
                    phasing.forEach {
                        arcanum.engine.action.Phasing.unattachFromGone(act.recorder, it)
                        Actions.tapStatus(act, it, StatusFlag.PhasedOut, false, listOf(Meaning.PhasedIn))
                        arcanum.engine.change.Changes.status(act.state, it, arcanum.engine.state.ObjectStatus.HeldPhasedOut.key, null)?.let(act::record)
                        arcanum.engine.change.Changes.status(act.state, it, arcanum.engine.state.ObjectStatus.HeldPhasedOutWhile.KEY, null)?.let(act::record)
                        arcanum.engine.change.Changes.status(act.state, it, arcanum.engine.state.ObjectStatus.PhasedOutUnder.KEY, null)?.let(act::record)
                        arcanum.engine.action.Phasing.seenAs(act.recorder, it, null)
                    }
                    // m21: what phased out with them phases in with them (CR 702.26g)
                    arcanum.engine.action.Phasing.phaseInAttached(act.recorder, phasing)
                }
            }
            // A mark goes only where it can live (a warped or plotted card in exile, CR 702.185b, 702.170c; a suspected permanent, 701.60b)
            is Effect.Mark -> {
                val zones = arcanum.api.MarkRules.of(effect.mark).zones
                scope.affected(effect.objects).filter { act.state.obj(it)?.zone in zones }.distinct()
                    // mkm: "can't become suspected" (CR 701.60a): giving it the mark does nothing; taking it off still works
                    .filter { effect.remove || act.view()[it]?.has { m -> m == Mechanic.CantBecomeMarked(effect.mark) } != true }
                    .forEach { Actions.setMark(act, it, effect.mark, !effect.remove, listOfNotNull(effect.cost)) }
            }
            is Effect.GiveDesignation -> scope.players(effect.players).firstOrNull()?.let { p -> designate(scope, p, effect.designation) }
            is Effect.CreateToken -> createToken(scope, effect)
            is Effect.CopySpell -> copySpell(scope, effect)
            is Effect.CopyCard -> copyCards(scope, effect)
            is Effect.CopyNamedCard -> copyNamedCard(scope, effect)
            is Effect.DoubleX -> doubleX(scope, effect)
            is Effect.Counter -> counter(scope, scope.objects(effect.objects))
            is Effect.AddMana -> scope.players(effect.players).forEach { p -> addMana(scope, p, effect.mana) }
            is Effect.ApplyMechanics -> applyMechanics(scope, effect.mechanics, effect.affects, effect.duration, effect.uses, perEvent = effect.perEvent)
            is Effect.PreventDamage -> preventDamage(scope, effect)
            is Effect.RemoveFromCombat -> removeFromCombat(scope, onBattlefield(scope, effect.objects))
            is Effect.RemoveAllDamage -> onBattlefield(scope, effect.objects).forEach { id ->
                val o = act.state.objOrThrow(id)
                // cr 25: the marked damage only: what a source with deathtouch dealt still counts at the next check (CR 701.69a, 704.5h)
                if (o.damage > 0) act.record(Change.DamageMarked(id, o.damage, 0, o.deathtouchDamage, o.deathtouchDamage))
            }
            is Effect.CreateDelayedTrigger -> createDelayed(scope, effect.trigger, effect.instructions, effect.duration, effect.repeats, laterTurn = effect.laterTurn,
                inTurn = effect.inTurn?.let { (scope.names.values[it] as? NamedValue.Name)?.name ?: return },
                inPhase = effect.inPhase?.let { (scope.names.values[it] as? NamedValue.Name)?.name ?: return }, interveningIf = effect.interveningIf, text = effect.text)
            is Effect.RollDie -> {
                val player = scope.players(effect.players).firstOrNull() ?: scope.actor
                // afr: "instead roll that many dice plus one and ignore the lowest roll", once for each such replacement (CR 614.1a, 706.6)
                val linked = mutableListOf<arcanum.engine.decision.WaitingTrigger>()
                val extra = arcanum.engine.action.Replacements.apply(act, scope.cause, 0, player, null,
                    proposed = { Change.Happened(GameEvent.DieRolled(player, effect.sides, emptyList())) },
                    modify = { k, r, _ -> if (arcanum.api.Modification.RollExtraIgnoreLowest in r.mechanic.modify) k + 1 else k },
                    instead = { r, instance -> Actions.runInstead(act, r, instance) }, linked = linked) ?: 0
                arcanum.engine.action.Replacements.addLinked(act, linked)
                val rolled = (act.random(player, scope.self, RandomKind.Die(effect.sides, effect.count + extra)) as Answer.DieRolls).results
                // CR 706.6: the ignored rolls never happened (ties for the lowest are the same number, whichever is ignored)
                val rolls = rolled.toMutableList().apply { repeat(extra) { minOrNull()?.let { low -> remove(low) } } }
                // afr: the instruction's modifier makes the result from the natural result (CR 706.2); the event keeps both
                val modifier = effect.modifier?.let { scope.value(it) } ?: 0
                act.record(Change.Happened(GameEvent.DieRolled(player, effect.sides, rolls, modifier)))
                scope.bind(effect.bind, NamedValue.Rolls(rolls, modifier))
            }
            is Effect.FlipCoin -> {
                val player = scope.players(effect.players).firstOrNull() ?: scope.actor
                // mh2: "Flip that many coins": the wins and losses counted (CR 705); cr 12: "flip a coin for each creature", one each
                val each = effect.forEach?.let { scope.objects(it) }
                if (each != null || effect.count != null) {
                    val flips = flip(scope, player, each?.size ?: scope.value(effect.count!!).coerceAtLeast(0), effect.called)
                    if (each != null) {
                        val (heads, tails) = each.zip(flips).partition { it.second }
                        scope.bind(effect.headsBind, NamedValue.Objects(heads.map { it.first }))
                        scope.bind(effect.tailsBind, NamedValue.Objects(tails.map { it.first }))
                    }
                    scope.bind(effect.bind, NamedValue.Flips(flips.count { it }, flips.count { !it }))
                    return
                }
                // rna chunk 07a: "flip a coin until you lose a flip": one after another while each is won (CR 705)
                if (effect.untilLost) {
                    var won = 0
                    while (flip(scope, player, 1, effect.called).single()) won++
                    scope.bind(effect.bind, NamedValue.Flips(won, 1))
                    return
                }
                scope.bind(effect.bind, NamedValue.Flip(flip(scope, player, 1, effect.called).single()))
            }
            is Effect.ExchangeControl -> exchangeControl(scope, effect)
            is Effect.MoveCounters -> {
                val to = onBattlefield(scope, effect.to).firstOrNull() ?: return
                // ltr chunk 03: "of each kind not on Goldberry"
                val except = effect.exceptKindsOn?.let { onBattlefield(scope, it) }.orEmpty()
                    .flatMap { id -> act.state.obj(id)?.counters.orEmpty().filter { it.count > 0 }.map { it.kind } }.toSet()
                var moved = 0
                // cr 08: CR 122.5: nothing moves, and no counter is removed, when it is the same object, can't have the counters put on it or
                // has left the battlefield
                onBattlefield(scope, effect.from).filter { it != to }.forEach { from ->
                    val movable = act.state.objOrThrow(from).counters.filter { it.count > 0 }.map { it.kind }
                        .filter { it !in except && Actions.canPutCounters(act, cause, TargetRef.Object(to), it) }
                    val kinds = effect.kind?.let { k -> listOf(k).filter { it in movable } } ?: movable
                    if (effect.chosen) {
                        // ltr chunk 03: "Move one or more counters": how many of each kind, at least [amount] in all (CR 122.5)
                        val atLeast = scope.value(effect.amount)
                        kinds.forEachIndexed { i, k ->
                            val have = act.state.objOrThrow(from).counters(k)
                            val laterHave = kinds.drop(i + 1).sumOf { act.state.objOrThrow(from).counters(it) }
                            val min = (atLeast - moved - laterHave).coerceIn(0, have)
                            val n = act.chooseNumber(cause?.controller ?: act.state.turn.active, cause?.source, min, have)
                            if (n > 0) {
                                val removed = Actions.removeCounters(act, TargetRef.Object(from), k, n)
                                Actions.putCounters(act, cause, TargetRef.Object(to), k, removed)
                                moved += removed
                            }
                        }
                    } else if (effect.kind == null && effect.inAll) {
                        // mh3 chunk 11: "Move a counter from …": that many in all, each of a kind its controller chooses (CR 608.2d)
                        repeat(scope.value(effect.amount)) {
                            val have = act.state.objOrThrow(from).counters.filter { it.count > 0 && it.kind in movable }.map { it.kind }
                            if (have.isEmpty()) return@repeat
                            val labels = have.map { counterLabel(it) }
                            val chosen = act.chooseOption(cause?.controller ?: act.state.turn.active, from, labels, text = "Choose the kind of counter to move")
                            val k = have[labels.indexOf(chosen).coerceAtLeast(0)]
                            val removed = Actions.removeCounters(act, TargetRef.Object(from), k, 1)
                            Actions.putCounters(act, cause, TargetRef.Object(to), k, removed)
                            moved += removed
                        }
                    } else kinds.forEach { k ->
                        val n = Actions.removeCounters(act, TargetRef.Object(from), k, scope.value(effect.amount))
                        Actions.putCounters(act, cause, TargetRef.Object(to), k, n)
                        moved += n
                    }
                }
                effect.bind?.let { scope.bind(it, arcanum.engine.state.NamedValue.Number(moved)) }
            }
            // ltr chunk 11: one counter of each kind the triggering event put
            is Effect.PutEventCounterKinds -> {
                val kinds = scope.event?.counterKinds.orEmpty()
                onBattlefield(scope, effect.objects).forEach { id -> kinds.forEach { k -> Actions.putCounters(act, cause, TargetRef.Object(id), k, 1) } }
            }
            // snc chunk 08: each kind among those objects as it resolves, then one counter of it on one of the others, the controller's choice
            is Effect.PutCounterKindsAmong -> {
                val kinds = onBattlefield(scope, effect.among).flatMap { id -> act.state.obj(id)?.counters.orEmpty().filter { it.count > 0 }.map { it.kind } }.distinct()
                val chooser = cause?.controller ?: act.state.turn.active
                kinds.forEach { k ->
                    val chosen = act.chooseObjects(chooser, scope.self, onBattlefield(scope, effect.onto), 1, 1, "Put a ${counterLabel(k)} counter on").firstOrNull()
                        ?: return@forEach
                    Actions.putCounters(act, cause, TargetRef.Object(chosen), k, 1)
                }
            }
            is Effect.ChangeTargets -> changeTargets(scope, effect)
            is Effect.SeparatePiles -> separatePiles(scope, effect)
            is Effect.Remember -> {
                val ids = scope.objects(effect.objects)
                // stx fixes: on other objects (a token this ability created keeps the card it exiled, CR 607.2a)
                if (effect.on == null) remember(scope, effect.key, ids, effect.replace)
                else for (holder in scope.objects(effect.on!!)) remember(scope, effect.key, ids, effect.replace, holder)
            }
            // blb: CR 717.2a, b: the level is a designation of the permanent, kept as its status
            is Effect.SetClassLevel -> onBattlefield(scope, effect.objects).forEach { id ->
                val o = act.state.obj(id) ?: return@forEach
                val before = o.statuses.firstOrNull { it is arcanum.engine.state.ObjectStatus.ClassLevel }
                val after = arcanum.engine.state.ObjectStatus.ClassLevel(effect.level)
                if (before != after) {
                    act.record(Change.ObjectStatusChanged(id, before, after))
                    act.record(Change.Happened(GameEvent.BecameLevel(id, effect.level)))
                }
            }
            is Effect.Forget -> forget(scope, effect.key, effect.objects?.let { scope.objects(it) })
            // mid chunk 09: a number noted for the source (CR 607.1), as it enters kept with the entering object (CR 614.12)
            is Effect.Note -> note(scope, effect.key, arcanum.engine.state.NamedValue.Number(scope.eval().value(effect.value)))
            // CR 500.7: the most recently created extra turn is taken first
            is Effect.ExtraTurn -> scope.players(effect.players).forEach { p ->
                val turn = act.state.turn
                // dmr: a named extra turn ("that turn"), its name unique in this game
                val key = effect.mark?.let { "turn ${act.state.nextTimestamp()}.${turn.extraTurns.size}" }
                key?.let { scope.bind(effect.mark, NamedValue.Name(it)) }
                val keys = if (key == null && turn.extraTurnKeys.isEmpty()) emptyList()
                    else listOf(key) + turn.extraTurns.indices.map { turn.extraTurnKeys.getOrNull(it) }
                act.record(Changes.step(act.state, turn.copy(extraTurns = listOf(p) + turn.extraTurns, extraTurnKeys = keys)))
            }
            // gtc: CR 500.8: added directly after this phase, before phases added earlier
            is Effect.ExtraCombat -> {
                if (effect.untapAttackers) {
                    val attacked = scope.eval().each(arcanum.api.ObjectFilter.ThisTurn(arcanum.api.EventPattern.Attack(arcanum.api.ObjectFilter.Any)))
                    Actions.tap(act, attacked.filter { act.state.obj(it)?.zone == Zone.Battlefield }, false)
                }
                val added = listOf(arcanum.api.TurnStep.BeginningOfCombat) + if (effect.followedByMain) listOf(arcanum.api.TurnStep.PostcombatMain) else emptyList()
                // znr: a named combat phase ("that combat"), its name unique in this game, for a delayed trigger or an effect waiting for it
                val mark = effect.mark ?: effect.onlyAttackers?.let { ONLY_ATTACKERS_PHASE }
                val key = mark?.let { "phase ${act.state.nextTimestamp()}.${act.state.turn.extraPhases.size}" }
                key?.let { scope.bind(mark, NamedValue.Name(it)) }
                act.record(Changes.step(act.state, act.state.turn.withExtraPhases(added, listOf(key))))
                // tla: "Only land creatures can attack during that combat phase": the others can't attack during that phase only (znr: not
                // in a combat phase that follows it before a main phase, CR 500.8, 611.2a)
                effect.onlyAttackers?.let { only ->
                    applyMechanics(scope, listOf(Mechanic.CantAttack()), arcanum.api.Affected.Objects(arcanum.api.Objects.Each(arcanum.api.ObjectFilter.Not(only))),
                        Duration.DuringPhase(mark!!), null)
                }
            }
            // mh3: CR 500.8: an additional phase (a beginning phase: from its untap step) directly after this phase, before phases added earlier
            is Effect.AdditionalPhase -> act.record(Changes.step(act.state, act.state.turn.withExtraPhases(listOf(effect.firstStep))))
            // fin: CR 500.9: an additional step right after this one, before those added earlier
            is Effect.AdditionalStep -> if (effect.afterPhase) {
                // otj: CR 500.10: each one a phase of its own after this phase, holding only that step (Steps.afterPhase)
                val n = scope.value(effect.count).coerceAtLeast(0)
                act.record(Changes.step(act.state, act.state.turn.withExtraPhases(List(n) { effect.step })))
            } else act.record(Changes.step(act.state, act.state.turn.copy(extraSteps = listOf(effect.step) + act.state.turn.extraSteps)))
            // fin: CR 725.1a, b: waiting triggers cease to exist and every other object on the Stack is exiled; the resolving one is exiled as it
            // leaves ([Resolution.finish]) and the turn goes on from its cleanup step ([arcanum.engine.turn.Steps.endTheTurn])
            Effect.EndTurn -> {
                // CR 725.1a; an "until" return still waiting (CR 610.3) is no triggered ability
                act.state.triggered.toList().let { waiting -> if (waiting.any { !it.oneShot }) act.record(Change.TriggersWaiting(waiting, waiting.filter { it.oneShot })) }
                // cr 57, CR 725.1b, 603.2c: every spell on the Stack is exiled in one event, the resolving one too (it finishes resolving afterwards)
                fun card(id: ObjectId) = act.state.obj(id) != null && act.state.stackItems[id]?.kind == arcanum.engine.state.StackItemKind.Spell
                val spells = act.state.stack.filter(::card)
                act.state.stack.filter { it != scope.cause.item?.id }.forEach { id ->
                    val item = act.state.stackItems[id] ?: return@forEach
                    act.record(Change.StackItemRemoved(item, if (card(id)) null else act.state.stack.indexOf(id), listOf(arcanum.engine.change.Meaning.Exiled)))
                }
                if (spells.isNotEmpty()) Actions.moveTo(act, cause, spells, Zone.Exile, listOf(arcanum.engine.change.Meaning.Exiled))
                act.record(Changes.step(act.state, act.state.turn.copy(endingTurn = true)))
            }
            // vow: CR 732.1: it becomes day or night (from the other one, an event, CR 732.1a), and daybound and nightbound permanents transform as
            // it does, before the next instruction (CR 702.145b, e)
            is Effect.BecomeDayOrNight -> arcanum.engine.turn.DayNight.set(act, if (effect.night) Evaluator.NIGHT else Evaluator.DAY)
            // sos: each skip passes over one more of that player's turns (CR 614.10)
            is Effect.SkipNextTurn -> scope.players(effect.players).forEach { p ->
                act.record(Changes.step(act.state, act.state.turn.withSkippedTurn(p, scope.self)))
            }
            // CR 701.10f… exchanging life totals: each gains or loses the difference (CR 119.5)
            is Effect.ExchangeLife -> {
                scope.bind(effect.lostBind, NamedValue.Number(0))
                val (a, b) = lifeExchanged(scope, effect) ?: return
                val la = act.state.player(a).life
                val lb = act.state.player(b).life
                act.recorder.atOnce { // cr 45, CR 701.12, 603.8
                    val before = act.recorder.changes.size
                    setLife(scope, a, lb)
                    // cr 31, CR 701.12c: what the first player really lost, after what replaced or modified their gain or loss
                    scope.bind(effect.lostBind, NamedValue.Number(act.recorder.changes.drop(before).filterIsInstance<Change.Life>()
                        .filter { it.player == a && Meaning.LifeLost in it.meanings }.sumOf { (it.before - it.after).coerceAtLeast(0) }))
                    setLife(scope, b, la)
                }
            }
            // inr chunk 08: "Exchange target opponent's life total with this creature's toughness." (CR 701.12g; nothing without both, 701.12a)
            is Effect.ExchangeLifeWithStat -> {
                val (p, id) = lifeExchangedWithStat(scope, effect) ?: return
                val life = act.state.player(p).life
                val stat = scope.value(Value.Of(effect.property, effect.creature, arcanum.api.Combine.Single))
                act.recorder.atOnce { // cr 45, CR 701.12, 603.8
                    setLife(scope, p, stat)
                    val set = if (effect.property == arcanum.api.NumericProperty.Power) Mechanic.SetPowerToughness(Value.Fixed(life), null)
                        else Mechanic.SetPowerToughness(null, Value.Fixed(life))
                    applyMechanics(scope, listOf(set), Affected.Objects(effect.creature), Duration.Indefinitely, null, locked = listOf(id))
                }
            }
            is Effect.SpellGets -> scope.objects(effect.objects).forEach { id ->
                // CR 400.7d: the effect follows the spell onto the battlefield
                val next = (id as? ObjectId.Card)?.next()
                // Names of the spell also name the permanent it becomes, for the duration ("until you lose control of
                // the spell or the permanent it becomes"); the view reads them as whichever of the two exists
                val follow = if (next == null) emptyMap() else scope.names.values
                    .filterValues { it is NamedValue.Objects && id in it.ids }
                    .mapValues { (_, v) -> NamedValue.Objects((v as NamedValue.Objects).ids + next) } +
                    (FOLLOWS_SPELL to NamedValue.Objects(listOf(id, next)))
                applyMechanics(scope, effect.mechanics, null, effect.duration ?: Duration.Indefinitely, null,
                    locked = listOfNotNull(id, next), extra = follow)
            }
            is Effect.WinGame -> scope.players(effect.players).forEach { winner ->
                // cr 29, CR 104.5: a player who has lost has left the game and can't win it
                if (act.state.player(winner).lost) return@forEach
                // CR 104.2b: an effect can't make a player win who can't win
                if (act.view().players[winner]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantWinGame }) return@forEach
                // aer chunk 02: CR 104.1: the game ends at once with that winner. The others are recorded as having lost, but no effect makes them lose:
                // neither "You can't lose the game" nor "If you would lose the game, instead …" stops it
                act.state.players.filter { it.id != winner && !it.lost }.forEach { act.record(Change.Lost(it.id, null, lossReason(scope))) }
            }
            is Effect.LoseGame -> loseGame(listOf(scope), effect)
            is Effect.Cast -> Casts.castByEffect(scope, effect)
            // CR 603.12: "when you do" triggers now and goes on the Stack the next time a player would get priority; as a delayed trigger does, it
            // counts from now for transforming its source (CR 701.27g)
            is Effect.ReflexiveTrigger -> Triggers.addWaiting(act.recorder, listOf(WaitingTrigger(
                controller = scope.you, ability = arcanum.api.Ability.Triggered(Trigger.On(emptyList()), effect.instructions,
                    text = arcanum.engine.decision.Texts.reflexive(scope.cause.words, effect.instructions)),
                origin = null, source = scope.self, sourceSeen = scope.self?.let { act.snapshot(it) }, event = scope.event ?: arcanum.engine.state.TriggerEvent(),
                names = scope.names, delayedSince = act.state.timestampCounter,
            )))
            is Effect.RevealUntil -> revealUntil(scope, effect)
            // CR 702.55a, b: the card is exiled haunting the creature (its memory under the keyword's id)
            // cr 69, CR 731.3c, 713.8c: every card a merged or melded permanent became, each haunting it
            is Effect.Haunt -> scope.objects(effect.card).filter { act.state.obj(it)?.zone == Zone.Graveyard }.takeIf { it.isNotEmpty() }?.let { cards ->
                val creature = scope.objects(effect.creature).firstOrNull()
                val moved = Actions.move(act, scope.cause, cards.map { PlannedMove(it, Zone.Exile, meanings = listOf(Meaning.Exiled)) })
                cards.mapNotNull { moved[it] }.filter { act.state.obj(it)?.zone == Zone.Exile }.forEach { exiled ->
                    if (creature != null) act.record(Change.Memory(exiled, arcanum.api.Keyword.Haunt.id, null, arcanum.engine.state.NamedValue.Objects(listOf(creature))))
                }
            }
            // CR 702.95a, c: soulbond's pairing
            is Effect.Pair -> scope.affected(effect.objects).firstOrNull()?.let { first ->
                arcanum.engine.soulbond.Soulbond.pair(act, scope.actor, scope.self, first, scope.affected(effect.with))
            }
            is Effect.CreateEmblem -> scope.players(effect.players).forEach { p -> createEmblem(scope, p, effect.abilities) }
            is Effect.Action -> {
                // cr 55, CR 608.2c, 701.53a, 701.54a: "you incubate 2" said of each opponent's choice is done by the controller
                val doer = effect.by?.let { scope.players(it).firstOrNull() ?: return } ?: scope.actor
                Steps.withActor(scope, doer) { keywordAction(scope, effect.action, effect.bind) }
            }
            // CR 709.5f: the chooser picks a locked door of each (or the door named)
            is Effect.UnlockDoor -> {
                val unlocked = onBattlefield(scope, effect.objects).filter { id ->
                    val locked = arcanum.engine.room.Rooms.locked(act.view()[id])
                    val door = effect.door?.takeIf { it in locked } ?: when (locked.size) {
                        0 -> null
                        else -> if (effect.door == null) chooseDoor(scope, effect.chooser, id, locked, "Unlock which door?") else null
                    } ?: return@filter false
                    arcanum.engine.room.Rooms.unlock(act, id, door, scope.players(effect.chooser).firstOrNull())
                    true
                }
                scope.bind(effect.bind, NamedValue.Objects(unlocked))
            }
            // CR 709.5g
            is Effect.LockDoor -> onBattlefield(scope, effect.objects).forEach { id ->
                val o = act.state.objOrThrow(id)
                if (!arcanum.engine.room.Rooms.isRoom(act.view()[id]?.copiable)) return@forEach
                val open = listOf(arcanum.api.Door.Left, arcanum.api.Door.Right).filter { arcanum.engine.room.Rooms.unlocked(o, it) }
                if (open.isEmpty()) return@forEach
                val door = chooseDoor(scope, effect.chooser, id, open, "Lock which door?")
                arcanum.engine.room.Rooms.lock(act, id, door)
            }
            // The counters [of] has (as it last existed), each kind and number, put on each object
            // msh: "For each kind of counter on target permanent or player, give that permanent or player another counter of that kind"
            // (as proliferate does for one chosen permanent or player, CR 701.34a)
            is Effect.OneMoreCounterOfEachKind -> Actions.recipientsOf(scope.eval(), effect.recipients).forEach { ref ->
                val kinds = when (ref) {
                    is TargetRef.Object -> act.state.obj(ref.id)?.takeIf { it.zone == Zone.Battlefield }?.counters?.map { it.kind }.orEmpty()
                    is TargetRef.Player -> act.state.player(ref.id).counters.map { it.kind }
                }
                if (!effect.orRemove) kinds.distinct().forEach { Actions.putCounters(act, cause, ref, it, 1) }
                // neo chunk 09: each kind on it as this resolves, its controller choosing for each: one more, or one fewer (CR 608.2d)
                else kinds.distinct().forEach { k ->
                    val put = "Put a ${counterLabel(k)} counter"
                    val chosen = act.chooseOption(cause?.controller ?: act.state.turn.active, scope.self, listOf(put, "Remove a ${counterLabel(k)} counter"))
                    if (chosen == put) Actions.putCounters(act, cause, ref, k, 1) else Actions.removeCounters(act, ref, k, 1)
                }
            }
            // one: "choose a counter on target permanent. Put an additional counter of that kind on that permanent" (CR 122.1, 122.6)
            is Effect.OneMoreCounterOfChosenKind -> Actions.recipientsOf(scope.eval(), effect.recipients).forEach { ref ->
                val kinds = when (ref) {
                    is TargetRef.Object -> act.state.obj(ref.id)?.takeIf { it.zone == Zone.Battlefield }?.counters?.map { it.kind }.orEmpty()
                    is TargetRef.Player -> act.state.player(ref.id).counters.map { it.kind }
                }.distinct()
                if (kinds.isEmpty()) return@forEach
                val labels = kinds.map { counterLabel(it) }
                val chosen = kinds[labels.indexOf(act.chooseOption(scope.actor, scope.self, labels, text = "Choose a kind of counter")).coerceAtLeast(0)]
                Actions.putCounters(act, cause, ref, chosen, 1)
            }
            // msh: CR 724.1: control of a player during their next turn, waiting until they actually take one; the host asks
            // Host.decider who makes their decisions
            is Effect.ControlNextTurn -> {
                val controller = scope.players(effect.controller).firstOrNull() ?: return
                scope.players(effect.players).forEach { p ->
                    val control = arcanum.engine.state.PlayerControl(p, controller, combatOnly = effect.combatPhase, thenExtraTurn = effect.thenExtraTurn)
                    val turn = act.state.turn
                    // tla: only their next combat phase (CR 724.2), this turn's too: it waits until one begins (turn/Steps)
                    act.record(Changes.step(act.state, turn.copy(controlNext = turn.controlNext + control)))
                }
            }
            // CR 702.179c: speed increases (from none to the amount), at most 4
            is Effect.IncreaseSpeed -> {
                val amount by lazy { scope.value(effect.amount) }
                scope.players(effect.players).forEach { p -> arcanum.engine.turn.Speed.set(act, p, arcanum.engine.turn.Speed.of(act.state, p) + amount) }
            }
            // dft: speed goes down, not below the floor; no speed stays none (CR 702.179)
            is Effect.ReduceSpeed -> {
                val amount by lazy { scope.value(effect.amount) }
                scope.players(effect.players).forEach { p ->
                    val speed = arcanum.engine.turn.Speed.of(act.state, p)
                    if (speed > effect.atLeast) arcanum.engine.turn.Speed.set(act, p, maxOf(effect.atLeast, speed - amount))
                }
            }
            is Effect.PutCountersOf -> {
                val board = scope.eval().board
                val counters = scope.objects(effect.of).flatMap { id -> act.state.obj(id)?.counters ?: board.snapshot(id)?.counters.orEmpty() }
                onBattlefield(scope, effect.objects).forEach { to ->
                    counters.forEach { c -> if (c.count > 0) Actions.putCounters(act, cause, TargetRef.Object(to), c.kind, c.count) }
                }
            }
        }
    }

    /** One coin flip by [player] (CR 705): whether they won it. */
    /**
     * CR 701.20a: who reveals [ids]. Cards revealed from one player's hand or library are revealed by that player, the
     * subject of every such wording ("Target player reveals their hand", "Reveal the top card of your library"), whoever
     * controls the effect; anything else (cards in public zones, a face-down permanent, several players' cards) by the
     * resolving ability's player.
     */
    private fun revealer(scope: Scope, ids: List<ObjectId>): PlayerId {
        val owners = ids.map { id ->
            val o = scope.act.state.obj(id) ?: return scope.actor
            if (o.zone != Zone.Hand && o.zone != Zone.Library) return scope.actor
            o.owner
        }.distinct()
        return owners.singleOrNull() ?: scope.actor
    }

    /** [count] coins [player] flips by one instruction: of each whether it was won, or, not [called], whether it came up heads (nobody wins or
     * loses such a flip, CR 705.2, unless an effect says so, 705.3). */
    private fun flip(scope: Scope, player: PlayerId, count: Int, called: Boolean): List<Boolean> {
        if (count <= 0) return emptyList()
        val act = scope.act
        // fin: "those coins come up heads and you win those flips": a replacement of the flip (CR 705.2, 614.1a); cr 12: of all the coins
        // flipped together, so decided once, before any of them is flipped (CR 705.3)
        val linked = mutableListOf<arcanum.engine.decision.WaitingTrigger>()
        val wins = arcanum.engine.action.Replacements.apply(act, scope.cause, false, player, null,
            proposed = { w -> if (w) null else Change.Happened(GameEvent.CoinFlipped(player, false, called)) },
            modify = { w, r, _ -> w || r.mechanic.modify.any { it == arcanum.api.Modification.WinFlips } },
            instead = { r, instance -> Actions.runInstead(act, r, instance) }, linked = linked) ?: false
        arcanum.engine.action.Replacements.addLinked(act, linked)
        return List(count) {
            val won = wins || (act.random(player, scope.self, RandomKind.CoinFlip) as Answer.CoinFlip).won
            act.record(Change.Happened(GameEvent.CoinFlipped(player, won, called || wins)))
            won
        }
    }

    /** one: a counter kind as a player reads it among options ("+1/+1", "loyalty", "oil", "flying"); written out, not the class's name,
     * which a shrunk Android build renames, as the options must match on every device (RuntimeNamesTest). */
    fun counterLabel(kind: arcanum.api.CounterKind): String = when (kind) {
        is arcanum.api.CounterKind.PowerToughness -> "${if (kind.power < 0) "${kind.power}" else "+${kind.power}"}/${if (kind.toughness < 0) "${kind.toughness}" else "+${kind.toughness}"}"
        is arcanum.api.CounterKind.Named -> kind.name
        is arcanum.api.CounterKind.Keyword -> kind.keyword.id
        arcanum.api.CounterKind.Shield -> "shield"
        arcanum.api.CounterKind.Stun -> "stun"
        arcanum.api.CounterKind.Finality -> "finality"
        arcanum.api.CounterKind.Rad -> "rad"
        arcanum.api.CounterKind.Hone -> "hone"
        arcanum.api.CounterKind.Time -> "time"
        arcanum.api.CounterKind.Level -> "level"
        arcanum.api.CounterKind.Loyalty -> "loyalty"
        arcanum.api.CounterKind.Lore -> "lore"
        arcanum.api.CounterKind.Defense -> "defense"
        arcanum.api.CounterKind.Poison -> "poison"
        arcanum.api.CounterKind.Energy -> "energy"
    }

    private fun chooseDoor(scope: Scope, chooser: Players, id: ObjectId, doors: List<arcanum.api.Door>, text: String): arcanum.api.Door {
        val player = scope.players(chooser).firstOrNull() ?: scope.actor
        val names = scope.act.view()[id]?.copiable?.faceUp?.faces.orEmpty()
        val options = doors.map { names.getOrNull(arcanum.engine.room.Rooms.face(it))?.name ?: it.toString() }
        val chosen = scope.act.chooseOption(player, id, options)
        return doors[options.indexOf(chosen).coerceAtLeast(0)]
    }

    // ---- Helpers

    /** ktk fixes 3, CR 731.2f: as merged permanent [id] turns face up or down, every component of it lies as it does from now on. */
    private fun componentsTurned(act: arcanum.engine.action.Act, id: ObjectId) {
        val turned = act.state.obj(id)?.statuses?.status<arcanum.engine.state.ObjectStatus.Merged>()?.turned() ?: return
        arcanum.engine.change.Changes.status(act.state, id, turned.key, turned)?.let(act::record)
    }

    /** CR 701.40g, 701.58g: [o] is a manifested or cloaked permanent represented by an instant or sorcery card (a split card by either half);
     * ktk fixes 3, CR 731.2g: or a face-down merged permanent with one, however it came to be face down (what merges with a permanent is a creature card). */
    private fun spellCardFaceDown(o: arcanum.engine.state.GameObject): Boolean {
        if (ObjectMark.Manifested !in o.marks && ObjectMark.Cloaked !in o.marks && !o.merged) return false
        val definition = o.definition
        val faces = if (definition.layout == Layout.Split) definition.faces else definition.faces.take(1)
        return faces.any { f -> f.types.any { it == CardType.Instant || it == CardType.Sorcery } }
    }

    /** The current phased-in objects among [objects] on the battlefield (CR 400.7: stale ids can't be acted on). */
    /** Those of [objects] on the battlefield; a random pick among them only from those that are [able]. */
    private fun onBattlefield(scope: Scope, objects: Objects, able: (ObjectId) -> Boolean = { true }): List<ObjectId> =
        scope.affected(objects, able).filter { scope.act.state.obj(it)?.zone == Zone.Battlefield }.distinct()

    /** Those of [hosts] that [attachment], on the battlefield, can legally be attached to as they are (CR 701.3a, b). */
    private fun hostsFor(scope: Scope, attachment: ObjectId, hosts: List<TargetRef>): List<TargetRef> = hosts.distinct().filter {
        TargetRef.Object(attachment) != it && arcanum.engine.sba.StateBasedActions.canBeAttached(scope.act, attachment, it) }

    // m14 fixes
    /** The one of [hosts] an effect attaches [attachment] to: of several it can be attached to, the one its controller chooses (CR 301.5c, 301.6,
     * 303.4d, 608.2d); null when it can be attached to none (CR 701.3b). */
    private fun hostOf(scope: Scope, attachment: ObjectId, hosts: List<TargetRef>): TargetRef? {
        val act = scope.act
        val legal = hostsFor(scope, attachment, hosts)
        if (legal.size < 2) return legal.firstOrNull()
        return Actions.chooseHost(act, act.controllerOf(attachment) ?: return null, attachment, legal, arcanum.engine.decision.Texts.sentence(scope.cause, "attach", "Attach"))
    }

    /** m14 chunk 02: whether [attach] would attach nothing: no host, or nothing that can be attached to it (CR 608.2d, 701.3b). */
    internal fun attachesNothing(scope: Scope, attach: Effect.Attach): Boolean {
        val hosts = recipients(scope, attach.to)
        return onBattlefield(scope, attach.objects).none { hostsFor(scope, it, hosts).isNotEmpty() }
    }

    /** Whether [id] is on the battlefield and not phased out (CR 702.26b). */
    private fun phasedIn(act: arcanum.engine.action.Act, id: ObjectId): Boolean = act.state.obj(id)?.let { it.zone == Zone.Battlefield && !it.phasedOut } == true

    internal fun creatureOnBattlefield(scope: Scope, id: ObjectId): Boolean =
        scope.act.state.obj(id)?.zone == Zone.Battlefield && scope.act.view()[id]?.characteristics?.isType(CardType.Creature) == true

    internal fun recipients(scope: Scope, r: arcanum.api.Recipients): List<TargetRef> =
        Actions.recipientsOf(scope.eval(), r).filter { it !is TargetRef.Object || scope.act.state.obj(it.id)?.phasedOut != true }

    private fun moveOrBatch(scope: Scope, moves: List<PlannedMove>, postBind: String?) {
        val batch = scope.batch
        if (batch != null) {
            batch += Batched(scope, moves, postBind)
            return
        }
        val moved = Actions.move(scope.act, scope.cause, moves)
        scope.bind(postBind, moved.named(moves.map { it.id }))
    }

    /** The two players whose life totals [effect] would exchange now; null when the whole exchange can't be completed, so that nothing of it happens
     * (CR 701.12a): one of them isn't there, or (mh3 sweep) can't gain or lose the life it takes (CR 119.7, 119.8, 701.12c). */
    fun lifeExchanged(scope: Scope, effect: Effect.ExchangeLife): Pair<PlayerId, PlayerId>? {
        val a = scope.players(effect.first).firstOrNull() ?: return null
        val b = scope.players(effect.second).firstOrNull() ?: return null
        val diff = scope.act.state.player(b).life - scope.act.state.player(a).life
        return (a to b).takeIf { canExchangeLife(scope.act, a, diff) && canExchangeLife(scope.act, b, -diff) }
    }

    /** The player and the creature [effect] would exchange a life total and a power or toughness of; null when that can't be completed (CR 701.12a, g),
     * as for [lifeExchanged]. cr 31, CR 208.3: a permanent that is no longer a creature has no power or toughness to exchange. */
    fun lifeExchangedWithStat(scope: Scope, effect: Effect.ExchangeLifeWithStat): Pair<PlayerId, ObjectId>? {
        val player = scope.players(effect.player).firstOrNull() ?: return null
        val creature = onBattlefield(scope, effect.creature).firstOrNull()?.takeIf { creatureOnBattlefield(scope, it) } ?: return null
        val stat = scope.value(Value.Of(effect.property, effect.creature, arcanum.api.Combine.Single))
        return (player to creature).takeIf { canExchangeLife(scope.act, player, stat - scope.act.state.player(player).life) }
    }

    /** mh3 sweep: whether [player]'s life total may change by [diff] in an exchange: not up when they can't gain life, not down when they
     * can't lose life (CR 119.7, 119.8). */
    private fun canExchangeLife(act: arcanum.engine.action.Act, player: PlayerId, diff: Int): Boolean = when {
        diff > 0 -> act.view().players[player]?.mechanics.orEmpty().none { it.mechanic == Mechanic.CantGainLife }
        diff < 0 -> !Actions.cantLoseLife(act, player)
        else -> true
    }

    private fun setLife(scope: Scope, player: PlayerId, to: Int) {
        val diff = (to.toLong() - scope.act.state.player(player).life).coerceIn(-Int.MAX_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        if (diff > 0) Actions.gainLife(scope.act, scope.cause, player, diff) else if (diff < 0) Actions.loseLife(scope.act, scope.cause, player, -diff)
    }

    /** [player] loses the game by an effect, when nothing stops or replaces it (true); leaving it is the caller's part. */
    // cr 52
    /** The players [effect] names in any of [scopes] lose the game (CR 104.3e), as one action. cr 29, CR 104.5, 800.4a: those who lost together leave the
     * game at once, before the next instruction (not a state-based action). */
    fun loseGame(scopes: List<Scope>, effect: Effect.LoseGame) {
        val losing = scopes.flatMap { sc -> sc.players(effect.players).map { sc to it } }.distinctBy { it.second }
        val lost = losing.filter { (sc, player) -> lose(sc, player) }.map { it.second }
        val act = scopes.firstOrNull()?.act ?: return
        if (!arcanum.engine.setup.GameEnd.over(act.state)) lost.forEach { arcanum.engine.setup.GameEnd.leave(act.recorder, it) }
    }

    private fun lose(scope: Scope, player: PlayerId): Boolean {
        val act = scope.act
        if (act.state.player(player).lost) return false
        if (act.view().players[player]?.mechanics.orEmpty().any { it.mechanic == Mechanic.CantLoseGame }) return false
        act.record(Actions.loss(act, scope.cause, player, lossReason(scope)) ?: return false)
        return true
    }

    /** CR 104.3e: the loss names the effect's source, as the name it had while its instructions run. */
    private fun lossReason(scope: Scope) = arcanum.engine.setup.LossReason.Effect(
        scope.act.recorder.by?.name ?: scope.cause.source?.let { scope.act.view()[it]?.characteristics?.name })

    // ---- Damage

    private fun dealDamage(scope: Scope, effect: Effect.DealDamage) {
        val act = scope.act
        val told = damageParts(scope, effect)
        // rna chunk 09: the amount determined for the damage, before prevention and replacement, for a later "that much" (CR 608.2h)
        scope.bind(effect.amountBind, NamedValue.Number(told.sumSaturated { it.amount }))
        val parts = effect.excessTo?.let { redirectExcess(scope, told, it) } ?: told
        effect.postBind?.let { scope.bind(it, NamedValue.Objects(emptyList())) }
        if (parts.isEmpty() && scope.objects(effect.source).isEmpty()) return
        val result = Actions.damage(act, scope.cause, parts, effect.cantBePrevented)
        damageNames(effect, result).forEach { (name, value) -> scope.bind(name, value) }
    }

    /** What [effect] names of the damage it dealt, [result]. */
    private fun damageNames(effect: Effect.DealDamage, result: Actions.DamageResult): Map<String, NamedValue> = buildMap {
        // vow fixes: the objects actually dealt damage, after prevention and replacement (CR 120.1, 615.1a); soi chunk 06: and the players
        effect.postBind?.let { bind ->
            val dealt = result.dealt.map { it.recipient }.distinct()
            put(bind, if (dealt.any { it is TargetRef.Player }) NamedValue.Targets(dealt) else NamedValue.Objects(dealt.mapNotNull { (it as? TargetRef.Object)?.id }))
        }
        effect.bind?.let { bind ->
            put(bind, NamedValue.Number(result.total))
            put(Evaluator.EXCESS_PREFIX + bind, NamedValue.Number(result.excess))
        }
    }

    /**
     * ltr: "excess damage is dealt to … instead" (CR 120.4a): the damage event is modified first, before prevention and replacement
     * effects apply to it: of the damage to each permanent, what is beyond lethal damage for a creature (its toughness less the damage
     * marked on it and dealt to it earlier in this event; 1 from a source with deathtouch), beyond a planeswalker's loyalty or beyond a
     * battle's defense (the greatest excess for a permanent of several of these types) is dealt to [to] instead, in the same event.
     */
    private fun redirectExcess(
        scope: Scope, parts: List<DamageDealt>, to: arcanum.api.Recipients, dealtBefore: MutableMap<ObjectId, Int> = mutableMapOf(),
    ): List<DamageDealt> {
        val act = scope.act
        val view = act.view()
        val board = act.board()
        val instead by lazy { recipients(scope, to) }
        return parts.flatMap { part ->
            val r = part.recipient as? TargetRef.Object ?: return@flatMap listOf(part)
            val c = view[r.id]?.characteristics ?: return@flatMap listOf(part)
            val o = act.obj(r.id) ?: return@flatMap listOf(part)
            val before = dealtBefore[r.id] ?: 0
            dealtBefore[r.id] = before + part.amount
            val deathtouch = board.characteristics(part.source)?.keywords.orEmpty().any { it.kind == arcanum.api.Keyword.Deathtouch }
            val upTo = listOfNotNull(
                if (!c.isType(CardType.Creature)) null else ((view[r.id]?.lethalDamageMeasure ?: 0) - o.damage - before).coerceAtLeast(0).let { if (deathtouch) minOf(1, it) else it },
                if (!c.isType(CardType.Planeswalker)) null else (o.counters(CounterKind.Loyalty) - before).coerceAtLeast(0),
                if (!c.isType(CardType.Battle)) null else (o.counters(CounterKind.Defense) - before).coerceAtLeast(0),
            ).minOrNull() ?: return@flatMap listOf(part)
            val excess = (part.amount - upTo).coerceAtLeast(0)
            if (excess == 0) listOf(part) else listOf(part.copy(amount = upTo)) + instead.map { DamageDealt(part.source, it, excess) }
        }
    }

    /**
     * The damage [effect] would deal in [scope]: its source to each recipient (a divided share each, CR 601.2d), every amount it deals at once
     * ([Effect.DealDamage.also], CR 608.2f). A recipient of two of the amounts ("2 damage to any target and 1 damage to each creature target
     * opponent controls") is dealt their sum: one source's damage to one recipient, which a replacement effect changes once (CR 614.5).
     */
    private fun damageParts(scope: Scope, effect: Effect.DealDamage): List<DamageDealt> {
        val sources = scope.objects(effect.source)
        // m14 sweep: "it" is each of the tokens a replacement made instead of the one (CR 608.2c, 614.1a), each dealing its own damage at once (CR 608.2f)
        val token = effect.source as? Objects.Bound
        if (token != null && sources.size > 1 && !scope.eval().mergedMoved(token)) return sources.flatMap { id ->
            damageParts(Scope(scope.act, scope.cause, scope.names.with(token.name, NamedValue.Objects(listOf(id))), scope.event, scope.actor, scope.batch, scope.entering, scope.seen), effect) }
        val source = sources.firstOrNull() ?: return emptyList()
        val divided = scope.cause.item?.divided.orEmpty()
        val parts = effect.parts.flatMap { part ->
            recipients(scope, part.to).map { r ->
                val share = divided.firstOrNull { it.target == r }?.amount
                DamageDealt(source, r, scope.eval(dividedShare = share).value(part.amount))
            }
        }
        if (effect.also.isEmpty()) return parts
        // CR 107.1b: an amount below 0 is 0, taking nothing from the other
        return parts.groupBy { it.recipient }.map { (_, own) -> own.first().copy(amount = own.sumSaturated { it.amount.coerceAtLeast(0) }) }
    }

    /** rvr fixes, CR 608.2f: one action on several objects, "each deals damage …", is processed simultaneously: the damage of every
     * one of [scopes] (a loop over the objects) is dealt as one event, so a "whenever … is dealt damage" ability triggers once. soi fixes: gives what [effect] names, of the
     * whole event ("each creature dealt damage this way", CR 608.2c): a recipient several of the sources dealt damage to is one. */
    fun dealDamageTogether(scopes: List<Scope>, effect: Effect.DealDamage): Map<String, NamedValue> {
        val dealtBefore = mutableMapOf<ObjectId, Int>()
        val told = scopes.map { s -> s to damageParts(s, effect) }
        val parts = told.flatMap { (s, parts) -> effect.excessTo?.let { redirectExcess(s, parts, it, dealtBefore) } ?: parts }
        val first = scopes.firstOrNull()
        val result = if (first == null || parts.isEmpty()) Actions.DamageResult(emptyList(), 0) else Actions.damage(first.act, first.cause, parts, effect.cantBePrevented)
        // As told, before prevention and replacement (CR 608.2h)
        val amount = effect.amountBind?.let { mapOf(it to NamedValue.Number(told.sumSaturated { (_, parts) -> parts.sumSaturated { p -> p.amount } })) }.orEmpty()
        return amount + damageNames(effect, result)
    }

    // dsk gaps
    /**
     * "Copy them" (CR 707.12): a copy of each card, created in the zone the card is in (as the last object there) and
     * owned by the player instructed to create it (CR 112.2a), with the card's copiable values (CR 707.2). The copies
     * are named for the "cast the copies" after it; those not cast cease to exist when state-based actions are next
     * checked (CR 704.5e).
     */
    /** mh2: a copy of a card by name, made in exile from the card the host gives ([Decision.NamedCard]), everyone seeing it. */
    /** mh1 chunk 06b: "double the value of X" of a spell on the Stack (CR 107.3): its announced X and the X of its cast facts, which its mana
     * value (CR 202.3e) and the permanent it becomes (CR 107.3m) read; a spell without an X announced is left alone. */
    private fun doubleX(scope: Scope, effect: Effect.DoubleX) {
        val act = scope.act
        scope.objects(effect.objects).forEach { id ->
            val item = act.state.stackItems[id] ?: return@forEach
            val x = item.announced["X"] ?: return@forEach
            act.record(Change.StackItemUpdated(item, item.copy(announced = item.announced + ("X" to x * 2), cast = item.cast?.let { c -> c.copy(x = c.x?.times(2)) })))
            act.state.obj(id)?.cast?.let { facts -> act.record(Change.CastFactsChanged(id, facts, facts.copy(x = (facts.x ?: x) * 2))) }
        }
    }

    private fun copyNamedCard(scope: Scope, effect: Effect.CopyNamedCard) {
        val act = scope.act
        val name = (scope.names[effect.name] as? NamedValue.Name)?.name ?: return scope.bind(effect.bind, NamedValue.Objects(emptyList()))
        val owner = scope.players(effect.owner).firstOrNull() ?: scope.actor
        // reaudit cr 16, CR 800.4d
        if (act.state.hasLeft(owner)) return scope.bind(effect.bind, NamedValue.Objects(emptyList()))
        val definition = (act.ask { Decision.NamedCard(it, owner, scope.self, name) } as Answer.NamedCard).definition
        val creator = TokenIds.created("named-copy", act.state.nextTimestamp())
        val copy = GameObject(id = ObjectId.Card(TokenIds.token(creator, 0), 0), owner = owner, zone = Zone.Exile, definition = definition,
            statuses = listOf(arcanum.engine.state.ObjectStatus.CopyOfCard), timestamp = act.state.nextTimestamp())
        act.record(Change.Created(listOf(Placed(copy, act.state.exile.size)), listOf(Meaning.CardCopied)))
        scope.bind(effect.bind, NamedValue.Objects(listOf(copy.id)))
    }

    /** What a copy made by [copyCards] is of, and the zone it is created in; [gained]: abilities that are copiable values besides the definition's. */
    private class Copied(val zone: Zone, val definition: arcanum.api.CardDefinition, val gained: List<arcanum.api.Ability> = emptyList())

    private fun copyCards(scope: Scope, effect: Effect.CopyCard) {
        val act = scope.act
        val owner = scope.players(effect.owner).firstOrNull() ?: scope.actor
        // reaudit cr 16, CR 800.4d: nothing is created that a player who has left the game would own
        if (act.state.hasLeft(owner)) return scope.bind(effect.bind, NamedValue.Objects(emptyList()))
        val creator = TokenIds.created("copy", act.state.nextTimestamp())
        val first = act.state.nextTimestamp()
        // trk: "Copy that card X times": X copies of each card
        val times = scope.value(effect.times).coerceAtLeast(0)
        val copies = scope.objects(effect.objects).mapNotNull { id ->
            // A card outside the battlefield and the Stack has its printed copiable values
            act.state.obj(id)?.let { Copied(it.zone, it.definition) }
                // cr 37, CR 702.192a, 608.2h: "create a copy of this object in exile", the spell as it last was on the Stack, wherever its card is now
                ?: arcanum.engine.paradigm.Paradigm.lastValues(scope.names, id)?.let { Copied(Zone.Exile, it.definition, it.gained) }
        }.flatMap { card -> List(times) { card } }.mapIndexed { i, card ->
            GameObject(
                id = ObjectId.Card(TokenIds.token(creator, i), 0), owner = owner, zone = card.zone,
                definition = card.definition, statuses = listOfNotNull(arcanum.engine.state.ObjectStatus.CopyOfCard,
                    arcanum.engine.state.ObjectStatus.GainedInCopying(card.gained).takeIf { card.gained.isNotEmpty() }).sortedBy { it.key }, timestamp = first + i,
            )
        }
        if (copies.isNotEmpty()) {
            val placed = copies.groupBy { it.zone to it.owner }.flatMap { (where, group) ->
                val start = act.state.zone(where.first, where.second).size
                group.mapIndexed { i, o -> Placed(o, start + i) }
            }
            act.record(Change.Created(placed, listOf(Meaning.CardCopied)))
        }
        scope.bind(effect.bind, NamedValue.Objects(copies.map { it.id }))
    }

    // ---- Zone changes

    private fun move(scope: Scope, effect: Effect.Move) {
        val act = scope.act
        val e = scope.eval()
        val dest = effect.to
        val named = scope.affected(effect.objects).distinct()
        val ids = named.filter { act.state.obj(it) != null }
        // emn chunk 07, CR 707.10a, 704.5e: a copy of a spell (no card) returned, exiled or put into a library ceases to exist; one that moves itself as
        // it resolves does so once it has resolved
        val spellCopies = named.filter { act.state.obj(it) == null && act.state.stackItems[it]?.kind is StackItemKind.SpellCopy && it != scope.cause.item?.id }
        if (untilHappened(scope, effect)) return
        scope.bind(effect.preBind, NamedValue.Objects(ids + spellCopies))
        val from = ids.firstOrNull()?.let { act.state.obj(it)?.zone }
        val controller = dest.controller?.let { e.players(it).firstOrNull() } ?: scope.actor
        // m14 sweep: of several (two tokens made instead of one), the one each one's controller chooses as it enters
        val hosts = dest.attachedTo?.let { recipients(scope, it) }.orEmpty().distinct()
        val attachTo = hosts.firstOrNull()
        val counters = dest.counters.map { it.kind to e.value(it.amount) }
        // CR 508.4: "attacking" chosen by each creature's controller as it enters (asked per creature, in the moves below)
        val asksEach = dest.attacking == arcanum.api.AttackTarget.Chosen || dest.attacking is arcanum.api.AttackTarget.PlayerOrTheirPlaneswalker
        val attacking = dest.attacking?.takeIf { !asksEach }?.let { attackTarget(scope, it) }
        val blocking = dest.blocking?.let { e.objects(it).firstOrNull() }
        var ordered = ids
        // cr 04, CR 713.8a, 731.3a: the cards of a merged or melded permanent, which its owner arranges with the others ([arrangeMerged])
        fun components(id: ObjectId): List<ObjectId> = act.state.obj(id)?.let { it.mergedAbove + it.mergedBelow }.orEmpty().filterNot { it.token }.map { it.id }
        val arranged = mutableListOf<List<ObjectId>>()
        val place = dest.beneathTop?.let { e.value(it).coerceAtLeast(0) } ?: dest.libraryPosition
        // vcube fixes, CR 401.7: where each card of several put deep into a library goes, as they move there one after another
        val deep = HashMap<ObjectId, Changes.Position>()
        if (dest.randomOrder && ids.size > 1) {
            ordered = act.randomObjects(scope.actor, scope.self, ids, ids.size)
        } else if (dest.zone == Zone.Library && place != null && !dest.randomOrder && (ids.size > 1 || ids.any { components(it).isNotEmpty() })) {
            // CR 401.4: cards put into one position of a library at once are arranged by their owner (first: topmost);
            // each move goes to the bottom below the last, or to the top above it
            // m15 chunk 04, CR 101.4: several owners arrange theirs in turn order
            // avr chunk 02, CR 108.2b, 111.7: tokens and copies of cards aren't cards, so nobody arranges them; they go there beneath the cards
            val turnOrder = act.state.playersFrom(act.state.turn.active)
            ordered = ids.groupBy { act.state.obj(it)!!.owner }.entries.sortedBy { turnOrder.indexOf(it.key) }.flatMap { (owner, objects) ->
                val cards = objects.flatMap { listOf(it).filter(act.state::isCard) + components(it) }
                // vcube chunk 04: a library with fewer cards than the position: on its bottom (CR 401.7)
                // (vcube fixes: counted without the cards moved, some of which may lie in that library)
                val bottom = place < 0 || place > 0 && act.state.zone(Zone.Library, owner).count { it !in objects } <= place
                val order = act.order(owner, scope.self, cards, when {
                    bottom -> "Order on the bottom, first on top"
                    // vcube chunk 10: the cards a search just found
                    act.searches.any { it.searcher == owner && it.library == owner && it.found.containsAll(cards) } ->
                        arcanum.engine.decision.Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY
                    else -> "Order, first on top"
                })
                if (objects.any { components(it).isNotEmpty() }) arranged += order
                val chosen = order.filter { it in objects }
                val others = objects.filterNot { it in chosen }
                val moved = (if (bottom) chosen else chosen.reversed()).also { moving ->
                    if (place <= 0) return@also
                    others.forEach { deep[it] = Changes.Position.Bottom }
                    if (bottom) return@also moving.forEach { deep[it] = Changes.Position.Bottom }
                    // Right after the [place]th card that stays, whichever of the moved ones still lie above it in that library
                    val library = act.state.zone(Zone.Library, owner).toMutableList()
                    for (id in moving) {
                        library.remove(id)
                        var staying = 0
                        val at = library.indexOfFirst { it !in objects && ++staying == place } + 1
                        library.add(at, id)
                        deep[id] = Changes.Position.At(at)
                    }
                }
                if (place == 0) others + moved else moved + others
            }
        }
        val position = place?.let { Actions.libraryPosition(it) }
        val moves = ordered.map { id ->
            val from = act.state.obj(id)!!.zone
            // ecl: "under their owners' control": each card under its own owner's (CR 110.2)
            val mover = if (dest.zone != Zone.Battlefield) null else (dest.controller as? arcanum.api.Players.OwnerOf)
                ?.takeIf { id in e.objects(it.objects) }?.let { act.state.obj(id)?.owner } ?: controller
            // cr 71: so for "that player or a planeswalker they control" (CR 702.116a)
            val attacks = dest.attacking?.takeIf { asksEach && dest.zone == Zone.Battlefield && arcanum.engine.combat.Combat.toEnter(act.state) != null }
                ?.let { attackTarget(scope, it, mover ?: controller) } ?: attacking
            PlannedMove(
                id, dest.zone, deep[id] ?: position, mover,
                tapped = dest.tapped, faceDown = dest.faceDown, counters = counters, meanings = meaningsOf(from, dest.zone),
                // m15 chunk 04, CR 303.4i: attached to nothing there is (phased out, gone): what can never be a host, so an Aura stays where it is and
                // its controller chooses nothing else for it
                attachTo = attachTo ?: TargetRef.Object(id).takeIf { dest.attachedTo != null }, attachAmong = hosts, transformed = dest.transformed, attacking = attacks, blocking = blocking,
                randomOrder = dest.randomOrder && dest.zone == Zone.Library && ids.size > 1,
                entersAs = if (dest.zone == Zone.Battlefield) dest.entersAs else emptyList(),
                faceDownAs = dest.faceDownAs?.takeIf { dest.faceDown && dest.zone == Zone.Battlefield },
                // lci: what the ability kept for the permanent ("the exiled cards used to craft it", CR 702.167c, 607.2a)
                memory = if (dest.zone != Zone.Battlefield) arcanum.engine.state.Bindings.EMPTY
                    else arcanum.engine.state.Bindings(dest.keeps.mapNotNull { k -> scope.names[k]?.let { k to it } }.toMap()),
            )
        } + spellCopies.map { PlannedMove(it, dest.zone) }
        val batch = scope.batch
        if (batch != null) {
            // khm fixes: what follows the move ("until … leaves the battlefield", CR 610.3) follows the joint move too ("For each opponent, exile
            // a creature card they revealed this way until Valki leaves the battlefield", CR 101.4)
            batch += Batched(scope, moves, effect.postBind, then = { result -> arrived(scope, effect, ordered, spellCopies, result); moved(scope, effect, from, moves.flatMap { result.all(it.id) }, arranged) })
            return
        }
        val moved = act.keepingOnTop(effect.keptOnTop?.let { scope.objects(it) }.orEmpty()) { Actions.move(act, scope.cause, moves) }
        val after = moves.flatMap { moved.all(it.id) }
        scope.bind(effect.postBind, moved.named(moves.map { it.id }))
        arrived(scope, effect, ordered, spellCopies, moved)
        moved(scope, effect, from, after, arranged)
    }

    /** hou fixes: [Effect.Move.arrivedOnly]: of the objects [ids] that [effect] moved, its names keep only those now in the zone it moves them to: one a
     * replacement effect sent elsewhere wasn't "exiled this way" (CR 608.2c, 614.6). [copies]: copies of spells, gone once they left the Stack (CR 707.10a). */
    private fun arrived(scope: Scope, effect: Effect.Move, ids: List<ObjectId>, copies: List<ObjectId>, moved: arcanum.engine.action.Moved) {
        findElsewhere(scope, effect, ids, moved)
        if (!effect.arrivedOnly && effect.arrivedBind == null) return
        val there = ids.associateWith { id -> moved.all(id).filter { scope.act.state.obj(it)?.zone == effect.to.zone } }.filterValues { it.isNotEmpty() }
        val before = NamedValue.Objects(there.keys.toList() + copies.filter { scope.act.state.stackItems[it] == null })
        scope.bind(effect.arrivedBind, before)
        if (!effect.arrivedOnly) return
        scope.bind(effect.preBind, before)
        scope.bind(effect.postBind, moved.named(there.keys.toList()).copy(ids = there.values.flatten()))
    }

    /** dka: [Effect.Destroy.arrivedOnly]: of the permanents [effect] destroyed ([moved]: old id to new), its names keep only those put into a graveyard
     * (CR 608.2c, 614.6), a token too, which is there until state-based actions are checked (CR 111.7). */
    private fun destroyedIntoGraveyard(scope: Scope, effect: Effect.Destroy, moved: Map<ObjectId, ObjectId>) {
        if (!effect.arrivedOnly) return
        val ids = (scope.names[effect.preBind ?: effect.postBind ?: return] as? NamedValue.Objects)?.ids.orEmpty()
        val there = moved.filter { (before, after) -> (before in ids || after in ids) && scope.act.state.obj(after)?.zone == Zone.Graveyard }
        scope.bind(effect.preBind, NamedValue.Objects(there.keys.toList()))
        scope.bind(effect.postBind, NamedValue.Objects(there.values.toList()))
    }

    /** hou fixes, CR 400.7j: a card among [ids] that a replacement effect sent to another public zone than [effect] moves it to is found there by the rest
     * of the effect: the names it had follow it ("If you didn't put the revealed card onto the battlefield this way, put it into your hand"). Not a
     * permanent or a spell: what is said of it later ("its controller") is about it as it last existed (CR 608.2h). */
    private fun findElsewhere(scope: Scope, effect: Effect.Move, ids: List<ObjectId>, moved: arcanum.engine.action.Moved) {
        val state = scope.act.state
        val elsewhere = ids.mapNotNull { id ->
            val now = moved[id]?.let { state.obj(it) }?.takeIf { it.zone != effect.to.zone && it.zone != Zone.Hand && it.zone != Zone.Library } ?: return@mapNotNull null
            val from = arcanum.engine.query.Lki.move(state, id)?.before?.zone
            if (from == null || from == Zone.Battlefield || from == Zone.Stack) null else id to now.id
        }.toMap()
        if (elsewhere.isEmpty()) return
        scope.names = arcanum.engine.state.Bindings(scope.names.values.mapValues { (_, v) ->
            if (v is NamedValue.Objects && v.ids.any { it in elsewhere }) v.copy(ids = v.ids.map { elsewhere[it] ?: it }) else v
        })
    }

    /** What [effect] does once its objects have moved and become [after] (CR 400.7), the first of them from [from]; [arranged]: the orders their
     * owners chose for the cards of merged permanents and those put into a library with them. */
    private fun moved(scope: Scope, effect: Effect.Move, from: Zone?, after: List<ObjectId>, arranged: List<List<ObjectId>>) {
        val dest = effect.to
        if (dest.zone == Zone.Library) arrangeMerged(scope, after, arranged, dest.randomOrder)
        // dgm backfill: cards put onto the battlefield by a name the effect chose ("Put a creature card from a graveyard onto the
        // battlefield under your control. It gains haste") are found there by the rest of the effect (CR 400.7, 608.2c)
        val bound = effect.objects as? Objects.Bound
        if (effect.postBind == null && bound != null && dest.zone == Zone.Battlefield && after.isNotEmpty()) scope.bind(bound.name, NamedValue.Objects(after))
        // CR 610.3: when that object leaves the battlefield, or that event happens, a second one-shot effect returns the cards right after that
        // event, without the Stack (kept as a one-shot delayed trigger, D19)
        fun returnWhen(event: EventPattern, sources: List<ObjectId>) = createDelayed(scope, Trigger.On(event),
            Instructions(steps = listOf(Step.Do(Effect.Move(Objects.Bound(UNTIL_RETURNED), arcanum.api.Destination(
                from ?: Zone.Battlefield,
                controller = Players.OwnerOf(Objects.Bound(UNTIL_RETURNED))), postBind = "returned"))) +
                // snc: "When an exiled card enters under your control this way, …" (CR 603.12)
                effect.whenReturned?.steps.orEmpty()),
            duration = null, repeats = false,
            extra = mapOf(UNTIL_SOURCE to NamedValue.Objects(sources), UNTIL_RETURNED to NamedValue.Objects(after)), oneShot = true)
        if (after.isEmpty()) return
        effect.untilLeaves?.let { returnWhen(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound(UNTIL_SOURCE)), from = Zone.Battlefield), scope.objects(it)) }
        effect.untilEvent?.let { returnWhen(it, listOfNotNull(scope.self)) }
    }

    /** CR 610.3a, b: whether what [effect] moves its objects "until" has already happened, so nothing moves: the object that is to leave the battlefield has;
     * vcube: the same for "until an opponent becomes the monarch". */
    fun untilHappened(scope: Scope, effect: Effect.Move): Boolean =
        effect.untilLeaves?.let { of -> scope.objects(of).none { scope.act.state.obj(it)?.zone == Zone.Battlefield } } == true ||
            effect.untilEvent?.let { happenedSinceTriggered(scope, it) } == true

    /** CR 610.3a, b: whether [event] has happened since the resolving triggered ability triggered, or since the resolving spell or activated ability
     * was put on the Stack. */
    private fun happenedSinceTriggered(scope: Scope, event: EventPattern): Boolean {
        val state = scope.act.state
        val events = state.eventsOf(state.turn.number)
        val since = (scope.names[arcanum.engine.trigger.Triggers.TRIGGERED_AT] as? NamedValue.Number)?.value
            ?: events.indexOfLast { c -> c is Change.StackItemAdded && c.item.id == scope.cause.item?.id }.takeIf { it >= 0 } ?: return false
        val e = scope.eval()
        return events.drop(since).any { arcanum.engine.trigger.EventMatcher.instances(e, event, it, history = true).isNotEmpty() }
    }

    /** cr 04, CR 713.8a, 731.3a, 401.4: a merged or melded permanent put into its owner's library became several cards there: with the others put
     * there they lie in the order their owner chose ([arranged], the objects they were), or in a [random] one. */
    private fun arrangeMerged(scope: Scope, after: List<ObjectId>, arranged: List<List<ObjectId>>, random: Boolean) {
        val act = scope.act
        fun place(owner: arcanum.engine.state.PlayerId, order: List<ObjectId>) {
            val library = act.state.player(owner).library.toList()
            val next = order.iterator()
            val now = library.map { if (it in order) next.next() else it }
            if (now != library) act.record(Change.Reorder(Zone.Library, owner, library, now))
        }
        val put = after.mapNotNull { act.state.obj(it) }.filter { it.zone == Zone.Library }
        if (random) {
            if (arcanum.engine.query.Merges.units(act.state, put.map { it.id }).all { it.size == 1 }) return
            put.groupBy({ it.owner }, { it.id }).forEach { (owner, cards) ->
                place(owner, act.randomObjects(owner, scope.self, cards, cards.size))
                arcanum.engine.action.LibraryPlaces.group(act.recorder, cards)
            }
        } else arranged.forEach { order ->
            val cards = order.mapNotNull { was -> put.firstOrNull { it.card == (was as? ObjectId.Card)?.card } }
            val owner = cards.firstOrNull()?.owner ?: return@forEach
            act.show(owner, cards.map { it.id })
            place(owner, cards.map { it.id })
        }
    }

    /** An "until it leaves the battlefield" return's names (CR 610.3): the object it waits for, and the objects it returns
     * ([arcanum.engine.view.ObjectLinks] reads them). */
    internal const val UNTIL_SOURCE = "\$until-source"
    internal const val UNTIL_RETURNED = "\$until-returned"

    /** CR 508.4: [player] chooses what a creature they control put onto the battlefield attacking attacks: a defending player, a
     * planeswalker a defending player controls or a battle one protects (asked only when there is more than one, any number of players). cr 62: null for any
     * player but the attacking player, whose creature is never attacking (CR 506.3b). */
    internal fun chosenAttackTarget(act: arcanum.engine.action.Act, player: PlayerId, source: ObjectId?): TargetRef? {
        if (player != act.state.turn.active || arcanum.engine.combat.Combat.toEnter(act.state) == null) return null
        val options = arcanum.engine.combat.CombatRules.attackTargets(arcanum.engine.casting.Snapshot(act.state), player)
        return act.chooseOne(player, source, ATTACKING_SLOT, options)
    }

    /** The [arcanum.engine.decision.Decision.Targets] slot of [chosenAttackTarget]. */
    const val ATTACKING_SLOT = "attacking"

    /** [attacker]: who controls the creature that attacks (mid chunk 09: the token's controller, not the player a "for each opponent" loop is
     * at, CR 508.4). */
    private fun attackTarget(scope: Scope, target: arcanum.api.AttackTarget, attacker: PlayerId = scope.actor): TargetRef? = when (target) {
        arcanum.api.AttackTarget.Chosen -> chosenAttackTarget(scope.act, attacker, scope.self)
        is arcanum.api.AttackTarget.SameAs -> {
            // CR 702.49c, 508.4a: when that attacked nothing any more, this isn't attacking
            arcanum.engine.combat.Combat.lastTarget(scope.act.state, scope.objects(target.objects))
        }
        is arcanum.api.AttackTarget.These -> recipients(scope, target.recipients).firstOrNull()
        // bro sweep: myriad, "attacking that player or a planeswalker they control": its controller chooses among those it could attack
        // (CR 702.116a, 508.4; neither left, CR 508.4a: not attacking)
        is arcanum.api.AttackTarget.PlayerOrTheirPlaneswalker -> playerOrPlaneswalker(scope.act, attacker, scope.self, scope.players(target.players).toSet())
    }

    /** What a creature [attacker] controls attacks among [players] and the planeswalkers they control. */
    private fun playerOrPlaneswalker(act: arcanum.engine.action.Act, attacker: PlayerId, source: ObjectId?, players: Set<PlayerId>): TargetRef? =
        act.chooseOne(attacker, source, ATTACKING_SLOT, arcanum.engine.combat.CombatRules.attackTargets(arcanum.engine.casting.Snapshot(act.state, viewOf = { act.view() }), attacker)
            .filter { ref -> when (ref) {
                is TargetRef.Player -> ref.id in players
                is TargetRef.Object -> act.controllerOf(ref.id) in players && act.view()[ref.id]?.characteristics?.isType(CardType.Planeswalker) == true
            } })

    /** What a move means by where it goes (D33). */
    fun meaningsOf(from: Zone, to: Zone): List<Meaning> = buildList {
        if (to == Zone.Hand && from == Zone.Battlefield) add(Meaning.ReturnedToHand)
        if (to == Zone.Library) add(Meaning.PutIntoLibrary)
    }

    private fun discard(scope: Scope, effect: Effect.Discard) {
        val act = scope.act
        val discarded = mutableListOf<ObjectId>()
        // war chunk 05: a player a spell or ability of this controller can't make discard keeps their cards (CR 701.9a, 101.2)
        val shielded = { p: PlayerId -> Actions.cantBeMadeToDiscard(act, p, scope.causedBy) }
        if (effect.objects != null) {
            discarded += scope.objects(effect.objects!!).filter { act.state.obj(it)?.let { o -> o.zone == Zone.Hand && !shielded(o.owner) } == true }
        } else scope.players(effect.players).filterNot(shielded).let { players -> players.forEach { p ->
            val hand = act.state.cardsIn(Zone.Hand, p).let { cards -> scope.leaving.let { gone -> cards.filter { it !in gone } } }
            val n = scope.value(effect.count).coerceAtLeast(0) // cr 30, CR 107.1b
            discarded += if (effect.random) {
                if (hand.size <= n) hand else (act.random(p, scope.self, RandomKind.Objects(hand, n)) as Answer.RandomObjects).chosen
            } else {
                if (effect.filter != ObjectFilter.Any) act.show(p, hand)
                val e = scope.eval()
                // I-D18: "discard a creature card" decided by cards only the player sees
                val hidden = act.hiddenDecides(p, hand) { e.identityDecides(effect.filter, it) }
                val options = hand.filter { e.matches(effect.filter, it) }
                act.chooseObjects(p, scope.self, options, n, n, "Discard", hidden).also { chosen ->
                    // CR 404.3: with others to choose before the cards move, those chosen are arranged with the choice
                    if ((players.size > 1 || scope.batch != null) && (options.size > n || act.asksEvery(p))) act.arrangeAhead(p, scope.self, chosen)
                }
            }
        } }
        scope.bind(effect.preBind, NamedValue.Objects(discarded))
        moveOrBatch(scope, discarded.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Discarded)) }, effect.postBind)
    }

    /** CR 701.22: look at the top N, put any number on the bottom in any order and the rest on top in any order. */
    private fun scry(scope: Scope, player: PlayerId, count: Int, bind: String?) {
        val n = count.coerceAtLeast(0) // cr 30, CR 107.1b
        val act = scope.act
        val top = act.state.cardsIn(Zone.Library, player).take(n)
        // CR 701.22b, d: scrying 0 is no event; scrying with no library is, the actions being impossible
        if (top.isEmpty()) {
            if (n > 0) act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Scry, player, amount = 0)))
            return
        }
        act.show(player, top)
        val chosen = act.chooseObjects(player, scope.self, top, 0, top.size, "Put on the bottom")
        val kept = act.order(player, scope.self, top.filter { it !in chosen }, "Order on top, first on top")
        val bottom = act.order(player, scope.self, chosen, "Order on the bottom, first on top")
        val rest = act.state.player(player).library.filter { it !in top }
        val after = kept + rest + bottom
        if (after != act.state.player(player).library) act.record(Change.Reorder(Zone.Library, player, act.state.player(player).library, after))
        act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Scry, player, amount = top.size)))
        // bro chunk 05: "whenever you choose to put one or more cards on the bottom of your library while scrying" (CR 701.22a, d)
        if (bottom.isNotEmpty()) act.record(Change.Happened(GameEvent.ScriedToBottom(player, bottom.size)))
        scope.bind(bind, NamedValue.Objects(bottom))
    }

    /** CR 701.25: look at the top N, put any number into the graveyard and the rest on top in any order. */
    private fun surveil(scope: Scope, player: PlayerId, count: Int, bind: String?, onTop: String? = null) {
        val act = scope.act
        val n = lookedAtCount(scope, KeywordActionKind.Surveil, player, count.coerceAtLeast(0)) // cr 30, CR 107.1b
        val top = act.state.cardsIn(Zone.Library, player).take(n)
        // CR 701.25c, d: surveilling 0 is no event; surveilling with no library is, the actions being impossible
        if (top.isEmpty()) {
            if (n > 0) act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Surveil, player, amount = 0)))
            scope.bind(onTop, NamedValue.Objects(emptyList()))
            return
        }
        act.show(player, top)
        val toGraveyard = act.chooseObjects(player, scope.self, top, 0, top.size, "Put into your graveyard")
        val kept = top.filter { it !in toGraveyard }
        // CR 608.2f, 101.4: chosen before anything moves, then all of it happens at once
        val ordered = act.order(player, scope.self, kept, "Order on top, first on top")
        // reaudit7 cr 23, CR 701.24g: a shuffle a replacement makes of the move into the graveyard leaves the cards put on top there
        val moved = act.keepingOnTop(kept) { Actions.moveTo(act, scope.cause, toGraveyard, Zone.Graveyard) }
        val library = act.state.player(player).library
        if (ordered != kept && act.state.cardsIn(Zone.Library, player).take(kept.size) == kept) {
            act.record(Change.Reorder(Zone.Library, player, library, ordered + library.filter { it !in kept }))
        }
        act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Surveil, player, amount = top.size)))
        scope.bind(bind, NamedValue.Objects(moved.values.toList()))
        scope.bind(onTop, NamedValue.Objects(ordered))
    }

    /**
     * grn chunk 04: how many cards [player] looks at to [kind] (scry or surveil) [count], after replacements of that action that change the number
     * ("You may look at an additional two cards each time you surveil": [arcanum.api.Modification.AddAmount], optional), each applying once
     * (CR 614.5, 616.1). Doing it 0 times is no event to replace (CR 701.22c, 701.25c).
     */
    private fun lookedAtCount(scope: Scope, kind: KeywordActionKind, player: PlayerId, count: Int): Int {
        val act = scope.act
        if (count <= 0 || arcanum.engine.action.Replacements.candidates(act, scope.cause)
                .none { (it.mechanic.event as? EventPattern.KeywordActionDone)?.action == kind }) return count
        val linked = mutableListOf<arcanum.engine.decision.WaitingTrigger>()
        val n = arcanum.engine.action.Replacements.apply(act, scope.cause, count, player, null,
            proposed = { k -> if (k <= 0) null else Change.Happened(GameEvent.KeywordActionDone(kind, player, amount = k)) },
            modify = { k, r, _ -> Actions.modifyAmount(act, k, r) },
            instead = { r, instance -> Actions.runInstead(act, r, instance) }, linked = linked) ?: 0
        arcanum.engine.action.Replacements.addLinked(act, linked)
        return n.coerceAtLeast(0)
    }

    /** mh3 fixes: "Search your library and/or graveyard": [searcher] chooses which of [zones] to search, one or more (CR 701.23a). */
    private fun searchedZones(scope: Scope, searcher: PlayerId, zones: List<Zone>): List<Zone> {
        if (zones.size < 2) return zones
        val subsets = (1 until (1 shl zones.size)).map { bits -> zones.filterIndexed { i, _ -> bits and (1 shl i) != 0 } }.sortedBy { it.size }
        val names = subsets.associateBy { subset -> subset.joinToString(" and ") { zoneWord(it) } }
        val chosen = scope.act.chooseOption(searcher, scope.self, names.keys.toList(), text = "Search which?")
        return names.getValue(chosen)
    }

    private fun zoneWord(zone: Zone): String = when (zone) {
        Zone.Library -> "library"
        Zone.Graveyard -> "graveyard"
        Zone.Hand -> "hand"
        Zone.Outside -> "outside the game"
        else -> zone.toString().lowercase()
    }

    /** CR 701.23: the searcher looks at the zones and finds up to N matching cards. In a hidden zone cards of a stated quality needn't be found
     * (701.23b); those in a public zone must be, and so must cards when only a quantity is asked for ("three cards", 701.23d): that many, or as
     * many as there are, unless the instruction itself allows fewer ("up to", [Effect.Search.min]). */
    private fun search(scope: Scope, effect: Effect.Search) {
        val act = scope.act
        val searcher = scope.players(effect.searcher).firstOrNull() ?: scope.actor
        val found = mutableListOf<ObjectId>()
        scope.players(effect.library).forEach { owner ->
            // war chunk 03: a library its searcher can't search (Ashiok, Dream Render) isn't searched; a graveyard or hand still is, and the
            // instruction's other parts (a shuffle) still happen (CR 101.2, 609.3)
            val allowed = effect.zones.filter { it != Zone.Library || !cantSearchLibrary(act, searcher, owner, scope.cause.controller) }
            if (allowed.isEmpty()) return@forEach
            val zones = if (effect.zonesChosen) searchedZones(scope, searcher, allowed) else allowed
            // CR 701.23h: several searches of a library before it is shuffled are one search, for all those cards: a card is found once
            val before = act.searches.firstOrNull { it.searcher == searcher && it.library == owner }
            // akh: "that player searches the top four cards of that library instead" (CR 701.23f): only that many from the top are searched
            // cr 65: the same ones by every instruction of one search, though some have left the library since (CR 701.23h)
            val only = if (Zone.Library !in zones) null else if (before != null) before.only
                else searchedTop(scope, searcher, owner)?.let { act.state.cardsIn(Zone.Library, owner).take(it) }
            val cards = zones.flatMap { z -> act.state.cardsIn(z, owner).let { if (z == Zone.Library && only != null) it.filter { id -> id in only } else it } }
            act.show(searcher, cards)
            if (Zone.Library in zones && before == null) act.record(Change.Happened(GameEvent.Searched(searcher, owner)))
            zones.forEach { z -> scope.bind(Evaluator.SEARCHED_PREFIX + (effect.bind ?: "") + ":" + z, NamedValue.Number(1)) }
            val e = scope.eval()
            var options = cards.filter { it !in before?.found.orEmpty() && e.matches(effect.filter, it) && !arcanum.engine.dungeon.Dungeons.neverBroughtIn(act.state.obj(it)) &&
                (!effect.differentNames || e.canDiffer(arcanum.api.SharedQuality.Name, it)) }
            val max = scope.value(effect.max).coerceAtLeast(0) // cr 30, CR 107.1b
            val least = effect.min?.let { scope.value(it) } ?: max
            val quantityOnly = effect.filter == ObjectFilter.Any || effect.filter == ObjectFilter.Category(arcanum.api.ObjectCategory.Card)
            val mustFind = options.filter { id ->
                when (act.state.obj(id)?.zone) {
                    Zone.Outside, null -> false // CR 701.23j: "may choose"
                    Zone.Library, Zone.Hand -> quantityOnly
                    else -> true
                }
            }
            // of cards that must differ, one of each number, or as many as have no name in common (cr 55, CR 201.2a, b, 709.4a)
            fun kind(id: ObjectId): Any = effect.differentIn?.let { e.property(it, id) } ?: id
            fun alike(a: ObjectId, b: ObjectId) = kind(a) == kind(b) || effect.differentNames && e.shares(arcanum.api.SharedQuality.Name, a, b)
            val min = if (effect.totalAtMost != null) 0 else minOf(least, max,
                if (effect.differentNames) e.mostDiffering(arcanum.api.SharedQuality.Name, mustFind) else mustFind.distinctBy(::kind).size)
            // cr 43 (owner, 2026-12-24), CR 701.23a: a search looks at every card in the zone: those of another player's library or hand, which
            // the searcher can't look at otherwise, are shown beside the choice, also when nothing there can be found or what is found is in
            // another searched zone and nothing is asked ([GameEvent.ChosenWithoutAsking]). Their own library needs no showing
            val shows = owner != searcher && cards.isNotEmpty() && zones.any { it == Zone.Library || it == Zone.Hand }
            val chosen = act.chooseObjects(searcher, scope.self, options, min, max,
                arcanum.engine.decision.Texts.sentence(scope.cause, "search", "Search"),
                others = if (shows) cards - options.toSet() else emptyList(), among = shows)
            if (min > 0 && chosen.size < least) {
                require(mustFind.all { id -> chosen.any { alike(id, it) } }) { "A matching card in a public zone must be found (CR 701.23b)" }
            }
            if (Zone.Library in zones) act.searches = act.searches - listOfNotNull(before).toSet() +
                arcanum.engine.decision.LibrarySearch(searcher, owner, before?.found.orEmpty() + chosen, only)
            if (effect.differentNames) {
                require(e.allDiffer(arcanum.api.SharedQuality.Name, chosen)) { "The cards must have different names" }
            }
            // dmu: "with different powers" (D32: a rule-breaking answer is refused)
            effect.differentIn?.let { property ->
                val values = chosen.map { e.property(property, it) }
                require(values.distinct().size == values.size) { "The cards must differ in that number" }
            }
            // rvr: "with total mana value 6 or less" (D32: a rule-breaking answer is refused)
            effect.totalAtMost?.let { limit ->
                require(chosen.sumOf { e.property(limit.property, it) } <= scope.value(limit.atMost)) { "The found cards' total is more than allowed" }
            }
            options = chosen
            found += options
        }
        if (effect.reveal && found.isNotEmpty()) act.record(Change.Happened(GameEvent.Revealed(searcher, found)))
        scope.bind(effect.bind, NamedValue.Objects(found))
    }

    /** akh: how many cards from the top of [owner]'s library [searcher] searches, by the replacements of that search ([Modification.SearchTopCards],
     * CR 614.1a, 701.23f; the fewest when several apply, each applying once, CR 614.5); null: the whole library. */
    private fun searchedTop(scope: Scope, searcher: PlayerId, owner: PlayerId): Int? {
        val act = scope.act
        val linked = mutableListOf<arcanum.engine.decision.WaitingTrigger>()
        val top = arcanum.engine.action.Replacements.apply(act, scope.cause, Int.MAX_VALUE, searcher, null,
            proposed = { Change.Happened(GameEvent.Searched(searcher, owner)) },
            modify = { n, r, _ -> r.mechanic.modify.filterIsInstance<arcanum.api.Modification.SearchTopCards>().fold(n) { k, m -> minOf(k, m.count) } },
            instead = { r, instance -> Actions.runInstead(act, r, instance) }, linked = linked)
        arcanum.engine.action.Replacements.addLinked(act, linked)
        return top?.takeIf { it != Int.MAX_VALUE }
    }

    /** war chunk 03: whether [searcher] can't search [owner]'s library for a spell or ability [causer] controls ([Mechanic.CantSearchLibraries] on
     * the searcher, CR 701.23, 101.2). */
    private fun cantSearchLibrary(act: arcanum.engine.action.Act, searcher: PlayerId, owner: PlayerId, causer: PlayerId): Boolean =
        act.view().players[searcher]?.mechanics.orEmpty().any { applied ->
            val m = applied.mechanic as? Mechanic.CantSearchLibraries ?: return@any false
            (!m.ownLibraryOnly || owner == searcher) && (!m.onlyCausedByThemselves || causer == searcher)
        }

    // m14 sweep
    /** Whether [effect] searches only libraries and its searcher can't search any of them. */
    internal fun cantSearch(scope: Scope, effect: Effect.Search): Boolean {
        val searcher = scope.players(effect.searcher).firstOrNull() ?: scope.actor
        return effect.zones.all { it == Zone.Library } && scope.players(effect.library).let { owners ->
            owners.isNotEmpty() && owners.all { cantSearchLibrary(scope.act, searcher, it, scope.cause.controller) } }
    }

    /** "Put them back in any order" (CR 401.4): the chooser's order, first on top. */
    private fun reorder(scope: Scope, effect: Effect.Reorder) {
        val act = scope.act
        val ids = scope.objects(effect.objects).filter { act.state.obj(it)?.zone == Zone.Library }
        if (ids.size < 2) return
        val owner = act.state.objOrThrow(ids.first()).owner
        val chooser = scope.players(effect.chooser).firstOrNull() ?: scope.actor
        val order = act.order(chooser, scope.self, ids, "Order, first on top")
        val library = act.state.player(owner).library
        val positions = library.indices.filter { library[it] in ids }
        val after = library.toMutableList()
        positions.forEachIndexed { i, pos -> after[pos] = order[i] }
        if (after != library) act.record(Change.Reorder(Zone.Library, owner, library, after))
    }

    private fun revealUntil(scope: Scope, effect: Effect.RevealUntil) {
        // mom: "each player exiles cards from the top of their library until …": each library in turn, APNAP order (CR 101.4); the found
        // and the other cards of every library together
        val found = mutableListOf<ObjectId>()
        val rest = mutableListOf<ObjectId>()
        for (owner in scope.players(effect.library)) {
            val (f, r) = revealUntilIn(scope, effect, owner)
            found += f
            rest += r
        }
        scope.bind(effect.foundBind, NamedValue.Objects(found))
        scope.bind(effect.restBind, NamedValue.Objects(rest))
    }

    /** One library's part of [revealUntil]: the found and the other cards turned over, where they ended up. */
    private fun revealUntilIn(scope: Scope, effect: Effect.RevealUntil, owner: PlayerId): Pair<List<ObjectId>, List<ObjectId>> {
        val act = scope.act
        val library = act.state.cardsIn(Zone.Library, owner)
        val wanted = scope.value(effect.count)
        // sos: "until you exile cards with total mana value 4 or greater": until the matching cards' total reaches it
        val total = effect.totalAtLeast?.let { scope.value(it.atLeast) }
        var sum = 0
        fun enough(found: Int) = if (total != null) sum >= total else found >= wanted
        val allFound = mutableListOf<ObjectId>()
        val allRest = mutableListOf<ObjectId>()
        var left = library
        while (left.isNotEmpty() && !enough(allFound.size)) {
            val turned = mutableListOf<ObjectId>()
            val found = mutableListOf<ObjectId>()
            val before = sum
            for (id in left) {
                if (enough(allFound.size + found.size)) break
                // Each card is looked at or revealed as it is turned over, so the cards below the last one stay hidden
                act.show(owner, listOf(id), public = effect.reveal)
                turned += id
                if (scope.eval().matches(effect.filter, id)) {
                    found += id
                    effect.totalAtLeast?.let { t -> sum += scope.eval().property(t.property, id) }
                }
            }
            if (effect.reveal) act.record(Change.Happened(GameEvent.Revealed(owner, turned)))
            val rest = turned.filter { it !in found }
            val into = effect.into
            if (into == null) return found to rest
            val amounts = found.associateWith { id -> effect.totalAtLeast?.let { scope.eval().property(it.property, id) } ?: 0 }
            // hou fixes: "until you exile a nonland card": a card a replacement effect sent elsewhere wasn't exiled (CR 614.6), so it is neither the
            // card found nor one of the others exiled, and the process goes on with the cards below
            val moved = Actions.moveTo(act, scope.cause, turned, into).filterValues { act.state.obj(it)?.zone == into }
            sum = before + found.filter { it in moved }.sumOf { amounts.getValue(it) }
            allFound += found.mapNotNull { moved[it] }
            allRest += rest.mapNotNull { moved[it] }
            left = left.drop(turned.size).filter { act.state.obj(it)?.zone == Zone.Library }
        }
        return allFound to allRest
    }

    // ---- Counters

    private fun putCounters(scope: Scope, effect: Effect.PutCounters) {
        val act = scope.act
        // hou chunk 12: the player told to put them puts them, not the spell's controller (CR 122.6)
        val cause = effect.by?.let { scope.players(it).firstOrNull() }?.let { scope.cause.copy(controller = it) } ?: scope.cause
        val ids = scope.affected(effect.objects).filter { act.state.obj(it) != null }.distinct()
        val divided = scope.cause.item?.divided.orEmpty()
        if (effect.distributed && divided.isEmpty() && ids.size > 1) {
            // CR 608.2d: distributed as the controller chooses, at least one each
            val total = scope.value(effect.amount)
            // emn fixes: none to distribute, so none is put and nothing is asked
            if (total <= 0) return scope.bind(effect.postBind, NamedValue.Objects(emptyList()))
            val shares = (act.ask { id ->
                arcanum.engine.decision.Decision.Divide(id, scope.you, scope.self, total, ids.map { TargetRef.Object(it) }, 1)
            } as Answer.Division).shares
            val put = Actions.putCountersTogether(act, shares.map { s -> Actions.CountersPut(cause, s.target, effect.kind, s.amount) }) // cr 67
            val got = shares.filterIndexed { i, _ -> put[i] > 0 }
            scope.bind(effect.postBind, NamedValue.Objects(got.mapNotNull { (it.target as? TargetRef.Object)?.id }))
            return
        }
        // eoe: the amount is worked out once, before any counter is put ("put X +1/+1 counters on each creature you control, where X is
        // this creature's power", CR 608.2h), unless each object has its own divided share
        val once = if (divided.isEmpty()) scope.value(effect.amount) else null
        // reaudit2: the objects counters were actually put on ("If you put +1/+1 counters on five Dragons this way", CR 609.3, 603.12)
        // cr 67, CR 608.2f: on all of them at once: what they get isn't changed by what the others got
        val put = Actions.putCountersTogether(act, ids.map { id ->
            val share = divided.firstOrNull { it.target == TargetRef.Object(id) }?.amount
            Actions.CountersPut(cause, TargetRef.Object(id), effect.kind, once ?: scope.eval(dividedShare = share).value(effect.amount))
        })
        val got = ids.filterIndexed { i, _ -> put[i] > 0 }
        scope.bind(effect.postBind, NamedValue.Objects(got))
    }

    // ---- Tokens, copies, emblems

    private fun createToken(scope: Scope, effect: Effect.CreateToken) {
        val act = scope.act
        val e = scope.eval()
        // CR 608.2b, 609.3: a copy of an object that's undefined (an illegal target, nothing exiled) with no last known information: no token
        // cr 63, CR 607.3: of each of them, when "the exiled card" is several cards
        val copied = (effect.token as? arcanum.api.TokenSpec.CopyOf)?.let { e.objects(it.objects).distinct() }.orEmpty()
        val each = (if (copied.size > 1) copied.mapNotNull { Actions.copyValues(act, e, it, effect.token as arcanum.api.TokenSpec.CopyOf) }
            else listOfNotNull(Actions.tokenValues(act, e, effect.token)))
        val count = e.value(effect.count).coerceAtLeast(0) // cr 30, CR 107.1b
        val hosts = effect.attachedTo?.let { recipients(scope, it) }.orEmpty().distinct()
        val attachTo = hosts.firstOrNull()
        // woe chunk 01: an Aura token to be created attached to an object or player that is undefined (no target chosen, or the target
        // became illegal) isn't created (CR 303.4i); m15 sweep: any other token is, unattached (CR 301.5e, 303.4h)
        val made = if (effect.attachedTo == null || attachTo != null) each
            else each.filterNot { values -> values.faces.getOrNull(values.up)?.subtypes.orEmpty().any { it.name == "Aura" } }
        if (made.isEmpty()) {
            scope.bind(effect.bind, NamedValue.Objects(emptyList()))
            return
        }
        // CR 608.2f: "each player creates …" creates every player's tokens at once, one event
        // afr chunk 08: counters the tokens enter with, by the effect itself (CR 122.6)
        val withCounters = effect.counters.map { it.kind to e.value(it.amount) }.filter { it.second > 0 }
        // CR 508.4: with "attacking" alone each token's controller chooses what it attacks, as it is created
        val chosen = effect.attacking == arcanum.api.AttackTarget.Chosen
        val players = scope.players(effect.controller)
        // cr 71, CR 702.116a: so with "that player or a planeswalker they control", that player being known now
        val whose = (effect.attacking as? arcanum.api.AttackTarget.PlayerOrTheirPlaneswalker)?.let { scope.players(it.players).toSet() }
        val attacks: ((PlayerId) -> TargetRef?)? = when {
            chosen -> { p -> chosenAttackTarget(act, p, scope.self) }
            whose != null -> { p -> playerOrPlaneswalker(act, p, scope.self, whose) }
            else -> effect.attacking?.let { attackTarget(scope, it, players.firstOrNull() ?: scope.actor) }?.let { to -> { _ -> to } }
        }
        val blocking = effect.blocking?.let { e.objects(it).firstOrNull() } // bng chunk 05a, CR 509.4
        val requests = players.flatMap { p -> made.map { values -> Actions.TokenRequest(values, count, p, effect.tapped, attachTo, withCounters, marks = effect.marks, attacking = attacks, attachAmong = hosts,
            blocking = blocking) } }
        val batch = scope.batch
        if (batch != null) {
            // "for each …, create …": created with the other tokens of the loop, as one event; bound when they are
            batch += Batched(scope, emptyList(), null, tokens = requests, tokenBind = effect.bind)
            return
        }
        scope.bind(effect.bind, NamedValue.Objects(Actions.createTokensTogether(act, scope.cause, requests).flatten()))
    }

    /** Whether the permanent [id] can transform as [scope]'s effect tells it to (CR 701.27). */
    internal fun canTransform(scope: Scope, id: ObjectId): Boolean {
        val act = scope.act
        // emn chunk 05, CR 701.27g: a permanent's own activated or triggered ability transforms it only if it hasn't transformed since
        // the ability was put on the Stack (a delayed triggered ability: since it was created)
        val ownAbility = scope.cause.item?.takeIf { it.ability is arcanum.api.Ability.Activated || it.ability is arcanum.api.Ability.Triggered }
        val o = act.state.objOrThrow(id)
        // CR 701.27, 101.2: "can't transform" wins over the instruction
        if (act.view()[id]?.has { it == Mechanic.CantTransform } == true) return false
        if (ownAbility != null && ownAbility.source == id && (o.lastTransformed ?: 0L) > (ownAbility.delayedSince ?: ownAbility.timestamp)) return false
        // cr 04, CR 712.12a: a face-down double-faced permanent can't transform
        if (o.faceDown) return false
        // mid sweep: daybound and nightbound say "This permanent can't transform except due to its daybound (nightbound) ability"
        // (CR 702.145b, e): only day and night transform it ([arcanum.engine.turn.DayNight.check])
        if (act.view()[id]?.characteristics?.abilities.orEmpty().any { it.ability == arcanum.api.Keyword.Daybound || it.ability == arcanum.api.Keyword.Nightbound }) return false
        // msh: a modal double-faced permanent transforms too (CR 701.27a); no permanent into an instant or sorcery face (701.27e)
        val layout = o.definition.layout
        if (layout != Layout.Transform && layout != Layout.ModalDoubleFaced) return false
        val other = o.definition.faces.getOrNull(1 - o.face) ?: return false
        if (arcanum.api.CardType.Instant in other.types || arcanum.api.CardType.Sorcery in other.types) return false
        return true
    }

    /** emn chunk 05: the double-faced permanents [ids] transform (CR 701.27a), by an effect or by day and night: each with its other face up, a new timestamp
     * (CR 613.7g), when it did kept on it (CR 701.27g), and what it does as it transforms ([asTransforms]). cr 66: one event, which triggers look for
     * once everything they do as they transform is done ([arcanum.engine.change.Recorder.turnedTogether]). */
    internal fun turnOver(act: arcanum.engine.action.Act, ids: List<ObjectId>) = act.recorder.turnedTogether {
        ids.forEach { id ->
            val o = act.state.objOrThrow(id)
            val ts = act.state.nextTimestamp()
            act.record(Change.Face(id, o.face, 1 - o.face, listOf(Meaning.Transformed)))
            act.record(Change.Restamped(id, o.timestamp, ts))
            val status = arcanum.engine.state.ObjectStatus.LastTransformed(ts)
            arcanum.engine.change.Changes.status(act.state, id, status.key, status)?.let(act::record)
        }
        ids.forEach { asTransforms(act, it) }
    }

    /** CR 707.10: a copy of a spell or ability is put on the Stack (not cast); it may get new targets. */
    /** fin: "As this creature transforms into [name], …": the face it transformed into does it as it transforms (CR 614.1c, as with "as
     * enters", 614.12), before anything sees the permanent transformed; choices it remembers are kept on the permanent. Also when day or
     * night transforms it (mid chunk 02, [arcanum.engine.turn.DayNight.check]). */
    internal fun asTransforms(act: arcanum.engine.action.Act, id: ObjectId) {
        val controller = act.controllerOf(id) ?: return
        asItTurns(act, id, controller, "transforms:$id") { r -> r.modify.filterIsInstance<arcanum.api.Modification.AsTransforms>().flatMap { it.steps } }
    }

    /** mkm: "As this creature is turned face up, …" (CR 614.1e): its now face-up characteristics' replacements of the turning do their steps
     * as part of it, not on the Stack. */
    private fun asTurnedFaceUp(scope: Scope, id: ObjectId) {
        val act = scope.act
        val controller = act.controllerOf(id) ?: return
        asItTurns(act, id, controller, "turned-face-up:$id") { r ->
            if (r.event != arcanum.api.EventPattern.TurnedFaceUp(arcanum.api.ObjectFilter.Is(Objects.Self))) emptyList()
            else r.modify.filterIsInstance<arcanum.api.Modification.AsTurnedFaceUp>().flatMap { it.steps }
        }
    }

    /** What each ability of [id] has it do as it turns over ([steps] of its replacements, CR 614.1c, e), its questions in that ability's words. */
    private fun asItTurns(act: arcanum.engine.action.Act, id: ObjectId, controller: PlayerId, key: String, steps: (Mechanic.Replacement) -> List<arcanum.api.Step>) {
        act.view()[id]?.characteristics?.abilities.orEmpty().mapNotNull { it.ability as? arcanum.api.Ability.Static }.forEach { static ->
            val does = static.mechanics.filterIsInstance<Mechanic.Replacement>().flatMap(steps)
            if (does.isEmpty()) return@forEach
            val says = static.text?.let { arcanum.api.Ability.Spell(arcanum.api.Instructions(steps = does), text = it) }
            Steps.run(Scope(act, arcanum.engine.action.Cause(controller, id, key = key, says = says), arcanum.engine.state.Bindings.EMPTY, null), does)
        }
    }

    /**
     * fin: "meld them into [name]" (CR 701.42a, 713.1): the two exiled cards of a meld pair, owned by one player, become one permanent
     * under that player's control with the combined back face up: the card whose back face is [KeywordAction.Meld.into] enters with that
     * face up and, in the same event (cr 32, CR 713.6), the other one merged under it ([arcanum.engine.state.GameObject.mergedBelow]: both leave the battlefield together, as two
     * cards, CR 713.8). Any other pair stays where it is (CR 701.42c).
     */
    private fun meld(scope: Scope, action: arcanum.api.KeywordAction.Meld) {
        val act = scope.act
        val cards = scope.objects(action.objects).mapNotNull { act.state.obj(it) }.filter { it.zone == Zone.Exile && !it.token }.distinctBy { it.id }
        if (cards.size != 2 || cards[0].owner != cards[1].owner) return
        val top = cards.firstOrNull { it.definition.layout is Layout.Meld && it.definition.faces.getOrNull(1)?.name == action.into } ?: return
        val other = cards.first { it.id != top.id }
        val partner = (top.definition.layout as Layout.Meld).partner
        if (other.definition.layout !is Layout.Meld || other.definition.faces.firstOrNull()?.name != partner) return
        // bro: "It enters tapped and attacking." (CR 508.4)
        val attacking = action.attacking?.let { if (it == arcanum.api.AttackTarget.Chosen) chosenAttackTarget(act, top.owner, scope.self) else attackTarget(scope, it) }
        Actions.move(act, scope.cause, listOf(PlannedMove(top.id, Zone.Battlefield, controller = top.owner, meldingWith = other.id,
            tapped = action.tapped, attacking = attacking)))
    }

    private fun copySpell(scope: Scope, effect: Effect.CopySpell) {
        val act = scope.act
        val controller = scope.players(effect.controller).firstOrNull() ?: scope.you
        // reaudit cr 16, CR 800.4b: no copy goes on the Stack under a player who has left the game
        if (act.state.hasLeft(controller)) return scope.bind(effect.bind, NamedValue.Objects(emptyList()))
        val copies = mutableListOf<ObjectId>()
        scope.objects(effect.objects).forEach { id ->
            // epic: a spell that has left the Stack, as it last was there (CR 702.50a)
            // khm sweep: one that has left the Stack since ("Whenever you cast …, copy that spell" after it was countered), as it last
            // existed there (CR 608.2h, 707.10)
            val original = act.state.stackItems[id] ?: scope.names.values.values.filterIsInstance<NamedValue.Spell>()
                .firstOrNull { it.item.id == id }?.item ?: arcanum.engine.query.Lki.stackItem(act.state, id) ?: return@forEach
            // sos: "This spell can't be copied." (CR 707.10): no copy is created
            // ori chunk 01: one countered or otherwise gone from the Stack since, as it last was there (CR 608.2h)
            // (ori sweep: whatever made it so)
            if (act.board().hasMechanic(id) { it == Mechanic.CantBeCopied }) return@forEach
            // fin: "This ability can't be copied" (CR 707.10)
            if ((original.ability as? arcanum.api.Ability.Activated)?.rules?.cantBeCopied == true) return@forEach
            // inr chunk 09: a copy for each object the spell could target, each targeting only that object (CR 707.10d)
            effect.forEachCouldTarget?.let { each ->
                val one = newCopy(scope, id, original, act.state.nextTimestamp(), controller, effect)
                val retargeting = Retargeting(act, one, controller, Retargeting.withCopy(act, one))
                val on = scope.objects(each).mapNotNull { candidate -> retargeting.allOn(TargetRef.Object(candidate))?.let { candidate to it } }.toMap()
                // The copies go on the Stack in the order of their controller's choice (CR 707.10d, 405.3): first chosen, lowest
                act.order(controller, scope.self, on.keys.toList(), "Order the copies: the first one chosen goes on the Stack first").forEach { candidate ->
                    copies += addCopy(scope, newCopy(scope, id, original, act.state.nextTimestamp(), controller, effect), on.getValue(candidate))
                }
                return@forEach
            }
            val copy = newCopy(scope, id, original, act.state.nextTimestamp(), controller, effect)
            // CR 707.10c: the copy's new targets are chosen before it is put on the Stack, so the questions name the spell or ability
            // it copies (still on the Stack), or what copies it once that has left (epic, CR 702.50a); the copy's own id stays its
            // "this" for what may be targeted
            val asking = id.takeIf { it in act.state.stackItems } ?: scope.self ?: copy.id
            val targets = if (!effect.newTargets) null
                else Retargeting(act, copy, controller, Retargeting.withCopy(act, copy)).chooseNewForCopy(controller, asking, "Choose new targets for the copy?")
            copies += addCopy(scope, copy, targets)
        }
        scope.bind(effect.bind, NamedValue.Objects(copies))
    }

    // mh3 chunk 07
    /** The target slot of an Aura spell [id]'s enchant keyword (CR 303.4a, bestowed 702.103b) when [slot] is it: a copy of the Aura spell
     * may get a new object or player to enchant (CR 707.10c), and whose target is checked again as it resolves (CR 608.3b). */
    internal fun enchantSlotOf(act: arcanum.engine.action.Act, id: ObjectId, slot: String): arcanum.api.TargetSlot? {
        if (slot != arcanum.api.Keyword.Enchant.SLOT) return null
        // ori sweep: a spell gone from the Stack since, as it last was there (CR 608.2h)
        val gone = arcanum.engine.query.Lki.find(act.state, id)?.takeIf { it.zone == Zone.Stack }
        if (act.state.obj(id)?.bestowed == true || gone?.cast?.alternative?.keyword == arcanum.api.Keyword.Bestow.Kind)
            return arcanum.api.TargetSlot(slot, arcanum.api.TargetKind.Objects(arcanum.api.ObjectFilter.Type(CardType.Creature)), Value.Fixed(1), Value.Fixed(1))
        val enchant = (act.view()[id]?.characteristics ?: gone?.characteristics)?.keywords?.let(::enchants) ?: return null
        return arcanum.api.TargetSlot(slot, enchant, Value.Fixed(1), Value.Fixed(1))
    }

    // cr 25
    /** What an Aura spell with [keywords] may target: what all its enchant abilities allow (CR 702.5c); null without one. */
    internal fun enchants(keywords: List<arcanum.api.Keyword>): arcanum.api.TargetKind? {
        val all = keywords.filterIsInstance<arcanum.api.Keyword.Enchant>().map { it.what }.distinct()
        if (all.size <= 1) return all.singleOrNull()
        val objects = all.map { when (it) { is arcanum.api.TargetKind.Objects -> it.filter; is arcanum.api.TargetKind.Either -> it.objects; is arcanum.api.TargetKind.Players -> null } }
        val players = all.map { when (it) { is arcanum.api.TargetKind.Players -> it.filter; is arcanum.api.TargetKind.Either -> it.players; is arcanum.api.TargetKind.Objects -> null } }
        val objectFilter = if (null in objects) null else arcanum.api.ObjectFilter.And(objects.filterNotNull())
        val playerFilter = if (null in players) null else arcanum.api.PlayerFilter.And(players.filterNotNull())
        return when {
            objectFilter != null && playerFilter != null -> arcanum.api.TargetKind.Either(objectFilter, playerFilter)
            playerFilter != null -> arcanum.api.TargetKind.Players(playerFilter)
            // no object and no player meets them all
            else -> arcanum.api.TargetKind.Objects(objectFilter ?: arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Any))
        }
    }

    /** The copy of [original] (the spell or ability [id]) that [effect] puts onto the Stack under [controller] at [ts], with its targets (CR 707.10). */
    private fun newCopy(scope: Scope, id: ObjectId, original: StackItem, ts: Long, controller: PlayerId, effect: Effect.CopySpell): StackItem {
        val act = scope.act
        // spm: the copy's exceptions, after those of a copy it copies (CR 707.9b)
        val kind = if (original.kind == StackItemKind.Spell || original.kind is StackItemKind.SpellCopy) {
            val copied = (original.kind as? StackItemKind.SpellCopy)?.copied ?: id
            // snc fixes: "has starting loyalty X" is worked out now and kept (CR 707.9b)
            val except = effect.except.map { x ->
                if (x is arcanum.api.CopyException.Loyalty && x.loyalty !is Value.Fixed) arcanum.api.CopyException.Loyalty(Value.Fixed(scope.value(x.loyalty))) else x
            }
            StackItemKind.SpellCopy(copied, (original.kind as? StackItemKind.SpellCopy)?.except.orEmpty() + except,
                // CR 707.10g, 709.5b: its faces, for the token it becomes even if that spell has left the Stack by then; cr 54, CR 608.2h: or already has
                values = (arcanum.engine.view.Copiable(act.state).let { c -> c.values(copied) ?: (original.kind as? StackItemKind.SpellCopy)?.values ?: c.lastKnown(copied) })
                    ?.takeIf { it.faces.size > 1 })
        } else original.kind
        val snapshots = (original.snapshots + listOfNotNull(act.snapshot(id) ?: arcanum.engine.query.Lki.find(act.state, id))).let { all ->
            // cr 34, CR 707.2: with the spell's own copiable values, for when it has left the Stack
            val copied = (kind as? StackItemKind.SpellCopy)?.copied ?: return@let all
            val copiable = arcanum.engine.view.Copiable(act.state)
            all.map { s -> if (s.id != copied) s else arcanum.engine.view.Copiable.keepingValues(s, copiable.values(copied) ?: copiable.lastKnown(copied)) }
        }
        // emn: a copy of a delayed triggered ability is created now (CR 701.27g)
        return original.copy(id = ObjectId.StackItem("copy:$ts"), kind = kind, controller = controller, snapshots = snapshots, timestamp = ts, delayedSince = null,
            cast = if (kind is StackItemKind.SpellCopy) copiedFacts(original.cast ?: act.state.obj(id)?.cast
                // ori sweep: a card countered or otherwise gone from the Stack since: X, the kicker … as it last was there (CR 608.2h)
                ?: arcanum.engine.query.Lki.find(act.state, id)?.cast) else null, copyOf = id)
    }

    /** Puts [new] with [targets] (null: those it has) onto the Stack. */
    private fun addCopy(scope: Scope, new: StackItem, targets: Retargeting.Chosen?): ObjectId {
        val copy = if (targets == null) new else new.copy(targets = targets.targets, targetPlayers = targets.players,
            divided = movedShares(new.divided, new.targets, targets.targets)) // cr 05: CR 115.7f, 707.10c
        scope.act.record(Change.StackItemAdded(copy, scope.act.state.stack.size, listOf(arcanum.engine.change.Meaning.Copied)))
        scope.act.record(Change.Happened(GameEvent.Copied(copy.controller, copy.id, scope.self)))
        return copy.id
    }

    /** CR 707.10: a copy of a spell copies X, the modes chosen and the additional and alternative costs paid (and the
     * objects used to pay them); it isn't cast, so it wasn't cast from anywhere and no mana was spent to cast it (the
     * Dawnglow Infusion example). */
    private fun copiedFacts(of: arcanum.engine.state.CastFacts?) = arcanum.engine.state.CastFacts(
        x = of?.x, paid = of?.paid.orEmpty(), alternative = of?.alternative, prototypedAsWell = of?.prototypedAsWell == true, modesChosen = of?.modesChosen.orEmpty(),
        paidWith = of?.paidWith ?: arcanum.engine.state.Bindings.EMPTY,
        paidWithThen = of?.paidWithThen.orEmpty(),
        // snc sweep: also the opponent chosen for a gift (an additional cost, CR 702.174a) and casting both halves (fuse, CR 702.102a): decisions
        // made for the original (CR 707.10)
        chosenPlayer = of?.chosenPlayer,
    )

    /** CR 701.6: a countered spell goes to its owner's graveyard; an ability or copy just leaves the Stack. Spells that
     * and abilities that can't be countered aren't (CR 101.2). cr 22: several countered by one instruction are countered at once, their cards put
     * into graveyards in one event (CR 608.2f, 603.2c). */
    fun counter(scope: Scope, ids: List<ObjectId>) {
        val act = scope.act
        // m12: nor by a spell or ability such as this one ("can't be countered by blue or black spells"), judged as it resolves
        val countered = ids.distinct().filter { it in act.state.stackItems && !arcanum.engine.action.Targeting.cantBeCounteredBy(act, it, scope.cause) }
        // cr 64, CR 608.2e, f: with the others countered in the same step of a "together" loop
        scope.batch?.let { batch ->
            if (countered.isNotEmpty()) batch += Batched(scope, countered.filter { act.state.obj(it) != null }.map { PlannedMove(it, Zone.Graveyard, meanings = listOf(Meaning.Countered)) },
                null, countered = countered)
            return
        }
        takeOffStack(act, countered)
        val cards = countered.filter { act.state.obj(it) != null }
        if (cards.isNotEmpty()) Actions.moveTo(act, scope.cause, cards, Zone.Graveyard, listOf(Meaning.Countered))
    }

    /** The [countered] spells and abilities leave the Stack, before the spells' cards are put into graveyards. */
    fun takeOffStack(act: arcanum.engine.action.Act, countered: List<ObjectId>) = countered.filter { it in act.state.stackItems }.forEach { id ->
        val index = act.state.stack.indexOf(id).takeIf { act.state.obj(id) == null }
        act.record(Change.StackItemRemoved(act.state.stackItems.getValue(id), index, listOf(Meaning.Countered)))
    }

    private fun createEmblem(scope: Scope, player: PlayerId, abilities: List<arcanum.api.Ability>) {
        val act = scope.act
        if (act.state.hasLeft(player)) return // reaudit cr 16, CR 800.4d
        val ts = act.state.nextTimestamp()
        val o = GameObject(
            id = ObjectId.Card(TokenIds.token(TokenIds.created("emblem", ts), 0), 0), owner = player, controller = player,
            zone = Zone.Command, definition = CardDefinition(Layout.Normal, listOf(FaceDefinition("Emblem", abilities = abilities))),
            token = false, timestamp = ts,
            // khm: the object whose ability created it, for its abilities linked to that object's (CR 607.1d); "As Tibalt enters, you get an
            // emblem": the permanent it becomes (CR 400.7, 614.12)
            statuses = listOfNotNull(scope.self?.let { self -> scope.entering?.takeIf { it.id == self }?.let { (self as? ObjectId.Card)?.next() } ?: self }
                ?.let { arcanum.engine.state.ObjectStatus.CreatedBy(it) }),
        )
        act.record(Change.Created(listOf(Placed(o, act.state.command.size)), emptyList()))
    }

    // ---- Mana (CR 106)

    /** snc fixes: the source of the mana [scope] adds (CR 106.3: the spell, or the ability's source) as it produces it, and whether
     * that mana is snow (CR 107.4h: a snow spell's or permanent's). */
    private fun producing(scope: Scope): Pair<arcanum.engine.view.Characteristics?, Boolean> {
        val e = scope.eval()
        val then = scope.self?.let { id -> (e.characteristics(id) ?: e.board.snapshot(id)?.characteristics)?.copy(abilities = emptyList(), identity = null) }
        return then to (then?.supertypes?.contains(arcanum.api.Supertype.Snow) == true)
    }

    // ogw fixes
    /** [amount] mana of the type [player] chooses among [types], colorless (null) being one of them ("any type", CR 106.1b). */
    private fun manaOfOneType(act: arcanum.engine.action.Act, player: PlayerId, source: ObjectId?, types: List<Color?>, amount: Int): List<Color?> =
        if (amount <= 0 || types.isEmpty()) emptyList() else act.chooseManaType(player, source, types.filterNotNull(), colorless = null in types).let { type -> List(amount) { type } }

    private fun addMana(scope: Scope, player: PlayerId, production: arcanum.api.ManaProduction) {
        val act = scope.act
        val e = scope.eval()
        val colors: List<Color?> = when (val kind = production.kind) {
            is ManaKind.Fixed -> {
                val one = kind.mana.symbols.flatMap { symbol ->
                    when (symbol) {
                        is ManaSymbol.Colored -> listOf(symbol.color)
                        is ManaSymbol.Generic -> List(symbol.amount) { null }
                        ManaSymbol.Colorless -> listOf(null)
                        else -> emptyList()
                    }
                }
                val times = kind.times?.let { e.value(it) } ?: 1
                List(times.coerceAtLeast(0)) { one }.flatten() // cr 30, CR 107.1b: a negative amount is none
            }
            is ManaKind.Choose -> {
                // cr 30, CR 106.5: no color among those it says (the colors of a colorless card): mana of an undefined type, so none
                val among = kind.colors?.flatMap { e.colors(it) }?.distinct() ?: Color.all
                val amount = e.value(kind.amount).coerceAtLeast(0) // CR 107.1b
                if (among.isEmpty() || amount == 0) return
                // war chunk 04: "two mana of different colors": a colour each, all different (CR 106.1a); (owner, 2026-12-23) chosen at once
                else if (kind.combination && kind.different) minOf(amount, among.size).coerceAtLeast(0).let { n -> act.chooseColors(player, scope.self, among, n, n) }
                else if (kind.combination) List(amount) { act.chooseColor(player, scope.self, among) }
                else (if (among.size == 1 && arcanum.engine.mana.Mana.colorSaid(kind)) among.single() else act.chooseColor(player, scope.self, among)).let { c -> List(amount) { c } }
            }
            is ManaKind.SameAsProduced -> {
                val amount = e.value(kind.amount)
                // dgm: "one mana of any type that land produced": the types the mana ability that tapped the permanent made; ogw chunk 07: that one's
                // only, not those of mana an earlier one left in the pool (CR 106.12a), and none when it made none
                val tapped = scope.event?.objects?.firstOrNull { it.role == arcanum.api.EventRole.Object }?.ids?.firstOrNull()
                manaOfOneType(act, player, scope.self, tapped?.let { act.madeByTapping(it) }.orEmpty().map { it.color }.distinct(), amount)
            }
            // rna fixes: not a mana ability (a spell's, a targeted trigger's): the types those objects could produce, colourless among them
            // (CR 106.7), none when they could produce none
            is ManaKind.AsCouldProduce -> manaOfOneType(act, player, scope.self,
                arcanum.engine.mana.Mana.couldProduce(arcanum.engine.casting.Snapshot(act.state, viewOf = { act.view() }), e, kind.filter), e.value(kind.amount))
            // ecl: CR 105.4, 106.1: one mana of each colour among the objects
            is ManaKind.EachColorAmong -> e.objects(kind.objects).flatMap { e.characteristics(it)?.colors.orEmpty() }.distinct()
        }
        if (colors.isEmpty()) return
        val (then, snow) = producing(scope)
        val units = colors.map { ManaUnit(it, scope.self, snow = snow, sourceThen = then, restriction = production.restriction, spellGets = production.spellGets,
            keptUntil = production.keptUntil, whenSpent = production.whenSpent, spellGetsIf = production.spellGetsIf, spellGetsUntil = production.spellGetsUntil,
            onlyCostsWithX = production.onlyCostsWithX, notForGeneric = production.notForGeneric, alsoCostsWithColorless = production.alsoCostsWithColorless,
            words = production.words) }
        if (act.producing?.add(scope.self, player, units) == true) return
        act.record(Changes.manaPool(act.state, player, act.state.player(player).manaPool + units, listOf(Meaning.ManaAdded)))
    }

    // ---- Continuous effects (CR 611)

    // gtc
    /** "Becomes a copy of …, except it has this ability" (CR 707.9b): the ability resolving, as the effect is created. */
    private fun thisAbility(scope: Scope, m: Mechanic): Mechanic {
        if (m !is Mechanic.CopyOf || arcanum.api.CopyException.ThisAbility !in m.except) return m
        val ability = scope.cause.item?.ability?.takeIf { it !is arcanum.api.Ability.Spell }
        return m.copy(except = m.except.mapNotNull { x ->
            if (x == arcanum.api.CopyException.ThisAbility) ability?.let { arcanum.api.CopyException.AddAbilities(listOf(it)) } else x
        })
    }

    /**
     * Creates an effect object (CR 611.2, D19): characteristic and control changes lock their affected objects now (CR
     * 611.2c); numbers that don't depend on the affected object are fixed now (CR 608.2h); the names used are frozen (D37).
     */
    fun applyMechanics(
        scope: Scope, mechanics: List<Mechanic>, affects: Affected?, duration: Duration, uses: Int?,
        locked: List<ObjectId>? = null, amountLeft: Int? = null, extra: Map<String, NamedValue> = emptyMap(), perEvent: Boolean = false,
    ) {
        val act = scope.act
        val e = scope.eval()
        // afr fixes: "Those creatures don't untap during their controllers' next untap steps": each object's effect lasts through its own
        // controller's next untap step, so a group with several controllers gets one effect per object (CR 611.2, 502.3)
        val perController = ((duration as? Duration.ThroughNextStep)?.whose as? arcanum.api.Players.ControllerOf)?.objects
        if (perController != null && locked == null && affects is Affected.Objects && affects.objects == perController) {
            // ths fixes 2: "Creatures don't untap during their controllers' next untap steps": a rule about whatever is a creature that player controls in
            // each player's next untap step, permanents that arrive later too (CR 611.2c, 502.3). What changes characteristics or control in the same effect
            // is about the objects there now. A group the text fixes ("tap all creatures. Those creatures …") is named before ([Objects.Bound])
            val (changes, rules) = mechanics.partition { it.layer != null }
            if (perController is Objects.Each && rules.isNotEmpty()) {
                val whose = arcanum.api.Players.Bound(EACH_PLAYER)
                val theirs = Objects.Each(ObjectFilter.And(listOf(perController.filter, ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.Is(whose)))))
                act.state.players.filter { !it.lost }.forEach { p ->
                    applyMechanics(scope, rules, Affected.Objects(theirs), Duration.ThroughNextStep(duration.step, whose),
                        uses, amountLeft = amountLeft, extra = extra + (EACH_PLAYER to NamedValue.Players(listOf(p.id))), perEvent = perEvent)
                }
                if (changes.isNotEmpty()) applyMechanics(scope, changes, affects, duration, uses, amountLeft = amountLeft, extra = extra, perEvent = perEvent)
                return
            }
            val ids = e.objects(perController)
            // ths sweep: one object or none too for what this object is attached to ("tap enchanted creature. It doesn't untap ..."), which it may leave or move from before then
            if (ids.size > 1 || perController is Objects.Each || perController is Objects.AttachedTo) {
                val one = Objects.Bound(EACH_OBJECT)
                ids.forEach { id ->
                    // ths fixes 2: what changes characteristics is locked to that object (CR 611.2c); its name is known to the effect only
                    applyMechanics(scope, mechanics, Affected.Objects(one), Duration.ThroughNextStep(duration.step, arcanum.api.Players.ControllerOf(one)),
                        uses, locked = listOf(id).takeIf { mechanics.any { it.layer != null } }, amountLeft = amountLeft, extra = extra + (EACH_OBJECT to NamedValue.Objects(listOf(id))), perEvent = perEvent)
                }
                return
            }
        }
        var names = extra.entries.fold(scope.names) { n, (k, v) -> n.with(k, v) }
        // fin: "that player" of the trigger's event, for an effect that lasts after the trigger has resolved
        scope.event?.players?.takeIf { it.isNotEmpty() }?.let { names = names.with(arcanum.engine.query.Evaluator.EVENT_PLAYERS, NamedValue.Players(it)) }
        // inr chunk 05: and its objects, for an effect that names them after the trigger has resolved ("it doesn't untap during its
        // controller's next untap step", CR 608.2h)
        scope.event?.objects?.forEach { r -> names = names.with(arcanum.engine.query.Evaluator.eventObjects(r.role), NamedValue.Objects(r.ids)) }
        // gtc backfill: a copy of the object an event names ("become a copy of that card", the card put into a graveyard) is
        // found now and kept by name (D37): the event is gone when the copy effect is applied later (CR 707.2)
        val fixed = mechanics.map { fix(e, it) }.map { thisAbility(scope, it) }.mapIndexed { index, m ->
            abilitiesAsResolved(e, m) { ability, from -> names = names.with(arcanum.engine.query.GrantedMemory.lentAs(index, ability), NamedValue.Option(from.toString())) }
        }.map { m ->
            if (m !is Mechanic.CopyOf || !m.objects.toString().contains("EventObject")) return@map m
            val of = e.objects(m.objects).firstOrNull() ?: return@map m
            names = names.with(COPY_OF, NamedValue.Objects(listOf(of)))
            m.copy(objects = Objects.Bound(COPY_OF))
        }.map { m ->
            // CR 608.2h, 611.2c: the new controller is found as the effect begins and kept by name ("that player gains control of …",
            // "the player with the most life gains control of …": a later life change doesn't move it again)
            if (m !is Mechanic.ControlledBy || m.players is arcanum.api.Players.Bound) return@map m
            names = names.with(NEW_CONTROLLER, NamedValue.Players(e.players(m.players)))
            m.copy(players = arcanum.api.Players.Bound(NEW_CONTROLLER))
        }
        // hou fixes, CR 400.7j: "Exile the top card of your library. You may play that card this turn." finds the card in the public zone a
        // replacement effect put it into instead (one that moves later is a new object, CR 400.7)
        // hou fixes: not among "cards exiled with this permanent", the ones it keeps: those are only the cards really exiled (CR 607.2a, 614.6)
        if (affects is Affected.Objects && affects.objects !is Objects.Remembered && mechanics.any { it is Mechanic.MayPlay && it.from == Zone.Exile }) {
            // hou fixes: a card in a zone the effect names itself has its permission there ("Mill a card. You may play that card this turn.", CR 701.17c)
            val named = mechanics.mapNotNull { (it as? Mechanic.MayPlay)?.from }
            val elsewhere = e.objects(affects.objects).filter { id -> act.state.obj(id)?.zone.let { (it == Zone.Graveyard || it == Zone.Command) && it !in named } }
            if (elsewhere.isNotEmpty()) names = names.with(PLAYED_FROM_ELSEWHERE, NamedValue.Objects(elsewhere))
        }
        val layered = fixed.any { it.layer != null }
        // Objects named by the effect itself: its rules that aren't layer effects find them through a frozen name
        // rna chunk 06a: a number in the affected objects' filter is fixed now too ([Value.AsResolved]: "creatures … with power less than or equal
        // to that number can't block this turn", CR 608.2h, 611.2d); which objects match is still judged as the game goes on (CR 611.2c)
        var affected = affects?.let { fixAsResolved(e, it, Affected.serializer()) }
        if (locked != null && affects == null) {
            names = names.with(LOCKED, NamedValue.Objects(locked))
            affected = Affected.Objects(Objects.Bound(LOCKED))
        }
        // fin: CR 400.7j: a target the effect moved to a public zone ("return target card to the battlefield. It gains haste") is found
        // as the new object
        val lockedObjects = (locked ?: if (layered && affects is Affected.Objects) e.objects(affects.objects).map { id ->
            // cr 71, CR 109.2, 400.7: a target permanent an earlier instruction put anywhere else is "that land" no more: nothing happens to the card it is
            // (awaken, CR 702.113a); what is about that card names it as the card moved
            if (affects.objects is Objects.Target) arcanum.engine.query.Lki.newObject(act.state, id)?.takeIf { now ->
                act.state.obj(now)?.zone == Zone.Battlefield || arcanum.engine.query.Lki.move(act.state, id)?.before?.zone != Zone.Battlefield } ?: id
            else id
        } else null)?.let { followingSpells(act.state, it) }
            // reaudit cr 17, CR 702.26e: nor is a phased-out permanent, unless the effect is about it being phased out
            ?.filter { act.state.obj(it)?.phasedOut != true || Mechanic.CantPhaseIn in fixed }
        val lockedPlayers = (affects as? Affected.Players)?.let { e.players(it.players) }
        // CR 707.2b: a copy effect has the original's copiable values as it starts; changing the original later doesn't change it
        val copiedValues = fixed.filterIsInstance<Mechanic.CopyOf>().firstOrNull()?.let { copy ->
            arcanum.engine.view.Copiable(act.state).forCopyEffect(copy, scope.you, scope.self, names)
        }
        val made = Changes.effect(act.state) { ts ->
            EffectObject(
                id = EffectId("E$ts"), mechanics = fixed, affects = affected, locked = lockedObjects, lockedPlayers = lockedPlayers,
                source = scope.self, controller = scope.you, timestamp = ts, createdTurn = act.state.turn.number, duration = duration,
                usesLeft = uses, amountLeft = amountLeft, names = names, copiedValues = copiedValues, usesPerEvent = perEvent && uses != null,
                text = if (fixed.any { it is Mechanic.Replacement || it is Mechanic.Prevention }) arcanum.engine.decision.Texts.replacement(scope.cause) else null,
            )
        }
        act.record(made)
        leaveOutNotGained(act, listOf(made.effect.id))
    }

    // bng sweep
    /** CR 113.11: what the effects [made], just created by a spell, an ability or an entering, would add to an object that can't have it is no part of them
     * for that object, so it doesn't get it later either; what else they do applies. Judged on the game with them in force: a creature they give another
     * player, or make of a land, is that player's creature as they begin. */
    fun leaveOutNotGained(act: arcanum.engine.action.Act, made: List<EffectId>) {
        fun gives(m: Mechanic, kind: arcanum.api.KeywordKind) =
            m is Mechanic.GainAbilitiesOf || m is Mechanic.GainAbilities && m.abilities.any { (it as? arcanum.api.Keyword)?.kind == kind }
        made.mapNotNull { act.state.effects[it] }.filter { e -> e.mechanics.any { it is Mechanic.GainAbilities || it is Mechanic.GainAbilitiesOf } }.forEach { e ->
            val not = e.locked.orEmpty().mapNotNull { id ->
                val kinds = act.view()[id]?.cantHave.orEmpty().filter { kind -> e.mechanics.any { gives(it, kind) } }
                if (kinds.isEmpty()) null else arcanum.engine.state.NotGained(id, kinds)
            }
            if (not.isNotEmpty()) act.record(Change.EffectUpdated(e, e.copy(notGained = not)))
        }
    }

    /** m21: an effect says [id] can't phase in ([Mechanic.CantPhaseIn]): the permanents it names, phased out as they are (CR 702.26a,
     * 702.26c). */
    fun cantPhaseIn(state: arcanum.engine.state.GameState, id: ObjectId): Boolean = state.effects.values.any { e ->
        Mechanic.CantPhaseIn in e.mechanics && id in (e.locked ?: (e.affects as? Affected.Objects)?.let {
            arcanum.engine.casting.Snapshot(state).evaluator(e.controller, e.source, e.names).objects(it.objects) }.orEmpty())
    }

    /** The cards a permission to play them from exile lets be played from the zone they were put into instead (CR 400.7j). */
    const val PLAYED_FROM_ELSEWHERE = "\$played-from-elsewhere"
    private const val LOCKED = "\$affected"
    private const val EACH_OBJECT = "\$each-object"
    private const val EACH_PLAYER = "\$each-player"
    private const val COPY_OF = "\$copy-of"
    private const val NEW_CONTROLLER = "\$new-controller"
    /** znr: the name of an additional combat phase an "only X can attack during that combat phase" restriction lasts for. */
    private const val ONLY_ATTACKERS_PHASE = "\$only-attackers-phase"

    /** Marks an effect on a spell and the permanent it becomes ([Effect.SpellGets], CR 400.7d): its names hold both. */
    const val FOLLOWS_SPELL = "\$follows-spell"

    /** reaudit cr 13, CR 400.7a, 110.2b, 112.4: the objects an effect is locked to ([ids]), each spell's card on the Stack followed by the object it
     * becomes next, so a change of a permanent spell's characteristics or controller goes on applying to the permanent that spell becomes. The
     * view applies it to that next object only as that permanent, on the battlefield ([arcanum.engine.view.Layers]): not to the card a countered
     * spell becomes in a graveyard (CR 400.7). */
    fun followingSpells(state: arcanum.engine.state.GameState, ids: List<ObjectId>): List<ObjectId> {
        if (ids.none { spellCard(state, it) }) return ids
        return ids.flatMap { id -> if (spellCard(state, id)) listOf(id, (id as ObjectId.Card).next()) else listOf(id) }.distinct()
    }

    private fun spellCard(state: arcanum.engine.state.GameState, id: ObjectId): Boolean =
        id is ObjectId.Card && state.obj(id)?.zone == Zone.Stack && state.stackItems[id]?.kind == arcanum.engine.state.StackItemKind.Spell

    /** reaudit cr 13, CR 400.7, 400.7a: whether [id], locked by an effect ([locked]) as the object a spell's card becomes next ([followingSpells],
     * the cast-time grants that follow a spell too), is that card somewhere it isn't followed: neither the permanent the spell became nor a spell
     * cast from where the card was (CR 400.7g), but the card a countered spell became in a graveyard, a hand or exile. */
    fun followedElsewhere(state: arcanum.engine.state.GameState, locked: List<ObjectId>?, id: ObjectId): Boolean {
        val card = id as? ObjectId.Card ?: return false
        if (locked == null || card.zoneChanges == 0 || ObjectId.Card(card.card, card.zoneChanges - 1) !in locked) return false
        val zone = state.obj(id)?.zone
        return zone != Zone.Battlefield && zone != Zone.Stack
    }


    /** hou chunk 06: a [Mechanic.GainAbilitiesOf] fixed as the effect is created ([Mechanic.GainAbilitiesOf.asResolved]): the keyword abilities of
     * its kinds its objects have now, each instance as it is ("hexproof from white" stays that, CR 702.11d), kept for the effect's duration
     * whatever later happens to those objects (CR 608.2h, 611.2c). dka: or the activated abilities they have now, or had as they last existed (a spell that
     * has left the Stack): [lent] is told which object each came from, by its place among the abilities gained. */
    private fun abilitiesAsResolved(e: Evaluator, m: Mechanic, lent: (ability: Int, from: ObjectId) -> Unit): Mechanic {
        if (m !is Mechanic.GainAbilitiesOf || !m.asResolved) return m
        val kinds = m.onlyKeywords ?: return Mechanic.GainAbilities(e.objects(m.objects).flatMap { from ->
            val has = e.characteristics(from)
            arcanum.engine.view.lentAbilities(m, e, from, has?.abilities.orEmpty()) { e.controllerOf(from) }.map { inst ->
                // a keyword's activated ability has no words of its own: the keyword's, which its new object doesn't have
                val ability = inst.ability
                from to if (ability is arcanum.api.Ability.Activated && ability.text == null)
                    ability.copy(text = arcanum.engine.decision.Texts.of(ability, inst.origin, has)) else ability
            }
        }.mapIndexed { i, (from, ability) -> ability.also { lent(i, from) } })
        return Mechanic.GainAbilities(e.objects(m.objects).flatMap { id ->
            e.characteristics(id)?.abilities.orEmpty().mapNotNull { (it.ability as? arcanum.api.Keyword)?.takeIf { k -> k.kind in kinds } }
        }.distinct())
    }

    /** Fixes a mechanic's numbers when they don't depend on each affected object (CR 608.2h, 611.2c). */
    private fun fix(e: Evaluator, mechanic: Mechanic): Mechanic = fixOwn(e, fixAsResolved(e, mechanic))

    /** eld chunk 04b: each [Value.AsResolved] in [mechanic] fixed now (CR 608.2h, 611.2c), the rest of the mechanic read as the game goes on. */
    private fun fixAsResolved(e: Evaluator, mechanic: Mechanic): Mechanic = fixAsResolved(e, mechanic, Mechanic.serializer())

    /** Each [Value.AsResolved] in [item] fixed now (CR 608.2h, 611.2c); rna chunk 06a: a mechanic's or the affected objects' filter's. cr 73, CR 702.165a: not one
     * of an effect in an ability it gives: that number is found as that ability resolves, each time. */
    private fun <T> fixAsResolved(e: Evaluator, item: T, serializer: kotlinx.serialization.KSerializer<T>): T {
        if (!item.toString().contains("AsResolved(")) return item
        val json = kotlinx.serialization.json.Json.encodeToJsonElement(serializer, item)
        fun walk(el: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = when (el) {
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(el.map(::walk))
            is kotlinx.serialization.json.JsonObject -> when ((el["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content) {
                "value-as-resolved" -> {
                    val v = kotlinx.serialization.json.Json.decodeFromJsonElement(Value.serializer(), el)
                    kotlinx.serialization.json.Json.encodeToJsonElement(Value.serializer(), Value.Fixed(e.value(v)))
                }
                // an effect of its own ([Effect.ApplyMechanics], [Effect.SpellGets]), made later
                "apply", "spell-gets" -> el
                else -> kotlinx.serialization.json.JsonObject(el.mapValues { walk(it.value) })
            }
            else -> el
        }
        return kotlinx.serialization.json.Json.decodeFromJsonElement(serializer, walk(json))
    }

    private fun fixOwn(e: Evaluator, mechanic: Mechanic): Mechanic = when (mechanic) {
        is Mechanic.ModifyPowerToughness -> {
            // cr 30, CR 107.1b: a negative X is 0 ([Evaluator.modifier])
            fun fixed(v: Value) = if (mentionsAffected(v)) v else Value.Fixed(e.modifier(v, mechanic.multiplied))
            mechanic.copy(power = fixed(mechanic.power), toughness = fixed(mechanic.toughness))
        }
        is Mechanic.SetPowerToughness -> Mechanic.SetPowerToughness(mechanic.power?.let { fixValue(e, it) }, mechanic.toughness?.let { fixValue(e, it) })
        // znr chunk 07b: "You may play X additional lands this turn": X as it resolves (CR 608.2h)
        is Mechanic.ExtraLandPlays -> mechanic.copy(amount = mechanic.amount?.let { Value.Fixed(e.value(it)) })
        // sos: "that creature enters with X additional +1/+1 counters, where X is the number of colors of mana spent to cast it": X fixed as
        // the effect is created (CR 608.2h)
        is Mechanic.Replacement -> mechanic.copy(modify = mechanic.modify.map { m ->
            if (m is arcanum.api.Modification.EntersWithCounters) m.copy(amount = fixValue(e, m.amount))
            // otj: "it deals that much damage plus X instead" made by an ability: X as it resolved (CR 608.2h); the replaced event's
            // own amount is read as it happens
            else if (m is arcanum.api.Modification.AddAmount && !mentionsEvent(m.amount) && !mentionsAffected(m.amount)) m.copy(amount = Value.Fixed(e.modifier(m.amount)))
            else m
        })
        // woe chunk 08: "Spells you cast this turn … cost {X} less to cast, where X is the amount of life you lost this turn": X found as the
        // ability resolves (CR 608.2h), unless it is about the spell being cast
        is Mechanic.CostChange -> if (mentionsAffected(mechanic.change.times) || mechanic.change.times.toString().contains("Tested")) mechanic
            else mechanic.copy(change = when (val c = mechanic.change) {
                is arcanum.api.CostChange.Less -> c.copy(times = fixValue(e, c.times))
                is arcanum.api.CostChange.More -> c.copy(times = fixValue(e, c.times))
            })
        // "Protection from the color of your choice": the colour chosen now (CR 608.2h), not looked up later
        is Mechanic.GainAbilities -> Mechanic.GainAbilities(mechanic.abilities.flatMap { a ->
            // m15 fixes: several colours are one protection from each, separate abilities (CR 702.16h, i): "each of that creature's colors" too, those
            // it has now or last had (CR 608.2h)
            val from = (a as? arcanum.api.Keyword.Protection)?.from
            val each = when {
                from is ObjectFilter.OfColor && from.color is arcanum.api.ColorRef.Chosen -> from.color
                from is ObjectFilter.Shares && from.quality == arcanum.api.SharedQuality.Color && !from.each -> arcanum.api.ColorRef.Of(from.objects)
                else -> null
            }
            when {
                a !is arcanum.api.Keyword.Protection -> listOf(a)
                each != null -> e.colors(each).map { a.copy(from = ObjectFilter.OfColor(arcanum.api.ColorRef.Literal(it))) }
                else -> listOf(a.copy(from = fixChosen(e, a.from)))
            }
        })
        else -> mechanic
    }

    /** [filter] with the color, card type or subtype chosen as the effect began in place of the choice's name (CR 608.2h). */
    private fun fixChosen(e: Evaluator, filter: ObjectFilter): ObjectFilter = when (filter) {
        is ObjectFilter.OfColor -> if (filter.color !is arcanum.api.ColorRef.Chosen) filter else {
            val colors = e.colors(filter.color).map { ObjectFilter.OfColor(arcanum.api.ColorRef.Literal(it)) }
            colors.singleOrNull() ?: ObjectFilter.Or(colors)
        }
        // cr 67: "protection from the card type of your choice" (CR 702.16a)
        is ObjectFilter.Type -> if (filter.cardType !is arcanum.api.CardTypeRef.Chosen) filter
            else e.cardTypes(filter.cardType).map { filter.copy(cardType = arcanum.api.CardTypeRef.Literal(it)) }.let { it.singleOrNull() ?: ObjectFilter.Or(it) }
        is ObjectFilter.Sub -> if (filter.subtype !is arcanum.api.SubtypeRef.Chosen) filter
            else e.subtypes(filter.subtype).map { ObjectFilter.Sub(arcanum.api.SubtypeRef.Literal(it)) }.let { it.singleOrNull() ?: ObjectFilter.Or(it) }
        is ObjectFilter.And -> ObjectFilter.And(filter.all.map { fixChosen(e, it) })
        is ObjectFilter.Or -> ObjectFilter.Or(filter.any.map { fixChosen(e, it) })
        is ObjectFilter.Not -> ObjectFilter.Not(fixChosen(e, filter.filter))
        else -> filter
    }

    /** cr 31: [step] with the numbers of its power and toughness changes worked out now, for a loop whose repetitions are one action on several
     * objects (CR 608.2f): "Double the power and toughness of each creature you control" reads each before any is doubled (CR 701.10b). */
    fun asResolvesNow(scope: Scope, step: arcanum.api.Step): arcanum.api.Step {
        // dtk fixes 5: and a number each of them names
        if (step is arcanum.api.Step.BindValue) return step.copy(value = Value.Fixed(scope.value(step.value)))
        // cr 53, CR 608.2h: and how many counters each gets (a share of what is divided stays each target's own)
        ((step as? arcanum.api.Step.Do)?.effect as? Effect.PutCounters)?.let { put ->
            return if (scope.cause.item?.divided.orEmpty().isNotEmpty()) step else step.copy(effect = put.copy(amount = fixValue(scope.eval(), put.amount)))
        }
        val effect = (step as? arcanum.api.Step.Do)?.effect as? Effect.ApplyMechanics ?: return step
        if (effect.mechanics.none { it is Mechanic.ModifyPowerToughness || it is Mechanic.SetPowerToughness }) return step
        val e = scope.eval()
        return step.copy(effect = effect.copy(mechanics = effect.mechanics.map {
            if (it is Mechanic.ModifyPowerToughness || it is Mechanic.SetPowerToughness) fix(e, it) else it
        }))
    }

    private fun fixValue(e: Evaluator, value: Value): Value =
        if (value is Value.Fixed || mentionsAffected(value)) value else Value.Fixed(e.value(value))

    private fun mentionsAffected(value: Value): Boolean = value.toString().contains("Affected")

    /** The value reads the replaced or triggering event ("that much damage"): worked out as that event happens, not fixed now. */
    private fun mentionsEvent(value: Value): Boolean = value.toString().contains("Event")

    /** "Prevent the next N damage" (CR 615.7, D26): a shield effect object whose amount goes down as it prevents. */
    private fun preventDamage(scope: Scope, effect: Effect.PreventDamage) {
        // avr chunk 04a: "you and/or permanents you control": one shield for whatever that is as the damage would be dealt (CR 615.7, 611.2c); one of 0 does nothing
        effect.covers?.let { covers ->
            val amount = scope.value(effect.amount)
            if (amount > 0) applyMechanics(scope, listOf(Mechanic.Prevention(EventPattern.Damage(effect.from, covers, combat = effect.combat),
                additional = effect.additional, bind = effect.bind)), null, effect.duration, null, amountLeft = amount)
            return
        }
        val targets = recipients(scope, effect.to)
        // dmr: "Prevent the next 5 damage … to any number of targets, divided as you choose": each target its own shield of its share (CR 601.2d, 615.7)
        val divided = scope.cause.item?.divided.orEmpty()
        if (divided.isNotEmpty()) {
            targets.forEach { r -> shield(scope, effect, listOf(r), scope.eval(dividedShare = divided.firstOrNull { it.target == r }?.amount).value(effect.amount)) }
            return
        }
        shield(scope, effect, targets, scope.value(effect.amount))
    }

    private fun shield(scope: Scope, effect: Effect.PreventDamage, targets: List<TargetRef>, amount: Int) {
        // bng, CR 608.2b, 615.7: nothing to shield (its only target illegal by now), or a shield of 0, does nothing
        if (targets.isEmpty() || amount <= 0) return
        val objects = targets.filterIsInstance<TargetRef.Object>().map { it.id }
        val players = targets.filterIsInstance<TargetRef.Player>().map { it.id }
        val saved = scope.names
        scope.names = scope.names.with(SHIELDED, NamedValue.Objects(objects)).with(SHIELDED_PLAYERS, NamedValue.Players(players))
        val pattern = EventPattern.Damage(effect.from, RecipientFilter(
            objects = ObjectFilter.Is(Objects.Bound(SHIELDED)), players = PlayerFilter.Is(Players.Bound(SHIELDED_PLAYERS))), combat = effect.combat)
        // rvr fixes, CR 614.9: a redirection shield's new recipients are fixed as it resolves
        val redirect = effect.redirectTo?.let { to ->
            val refs = recipients(scope, to)
            scope.names = scope.names.with(REDIRECT_TO, NamedValue.Objects(refs.filterIsInstance<TargetRef.Object>().map { it.id }))
                .with(REDIRECT_TO_PLAYERS, NamedValue.Players(refs.filterIsInstance<TargetRef.Player>().map { it.id }))
            arcanum.api.Recipients(objects = Objects.Bound(REDIRECT_TO), players = Players.Bound(REDIRECT_TO_PLAYERS))
        }
        applyMechanics(scope, listOf(Mechanic.Prevention(pattern, additional = effect.additional, redirectTo = redirect, bind = effect.bind)), null, effect.duration, null,
            amountLeft = amount)
        scope.names = saved
    }

    private const val SHIELDED = "\$shielded"
    private const val SHIELDED_PLAYERS = "\$shielded-players"
    private const val REDIRECT_TO = "\$redirect-to"
    private const val REDIRECT_TO_PLAYERS = "\$redirect-to-players"

    /** CR 701.19a: "The next time it would be destroyed this turn, instead remove all damage marked on it and its
     * controller taps it. If it's an attacking or blocking creature, remove it from combat." (D26) */
    private fun regenerate(scope: Scope, ids: List<ObjectId>) {
        ids.forEach { id ->
            val saved = scope.names
            scope.names = scope.names.with(Actions.REGENERATED, NamedValue.Objects(listOf(id)))
            val it = Objects.Bound(Actions.REGENERATED)
            applyMechanics(scope, listOf(Mechanic.Replacement(EventPattern.Destroyed(ObjectFilter.Is(it)), instead = Instructions(steps = listOf(
                Step.Do(Effect.RemoveAllDamage(it)), Step.Do(Effect.Tap(it)), Step.Do(Effect.RemoveFromCombat(it)))))),
                null, Duration.EndOfTurn, uses = 1)
            scope.names = saved
        }
    }

    private fun createDelayed(
        scope: Scope, trigger: Trigger, instructions: Instructions, duration: Duration?, repeats: Boolean,
        extra: Map<String, NamedValue> = emptyMap(), oneShot: Boolean = false, laterTurn: Boolean = false, inTurn: String? = null,
        inPhase: String? = null, interveningIf: arcanum.api.Condition? = null, text: String? = null,
    ) {
        val act = scope.act
        val names = extra.entries.fold(scope.names) { n, (k, v) -> n.with(k, v) }
        // CR 603.7c: the objects it refers to are fixed now
        val refs = names.values.values.flatMap { v ->
            when (v) {
                is NamedValue.Objects -> v.ids
                is NamedValue.Targets -> v.refs.filterIsInstance<TargetRef.Object>().map { it.id }
                else -> emptyList()
            }
        }.distinct()
        val ts = act.state.nextTimestamp()
        // eoe: created as a permanent enters (CR 608.3g, warp): its source is the permanent, the object the entering one becomes
        val source = scope.entering?.let { (it.id as? ObjectId.Card)?.next() } ?: scope.self
        act.record(Change.DelayedTriggerAdded(DelayedTrigger(
            id = EffectId("D$ts"), trigger = trigger, instructions = instructions, duration = duration, repeats = repeats,
            source = source, controller = scope.you, timestamp = ts,
            createdTurn = act.state.turn.number, names = names,
            // An object that already left (a countered spell) is kept as it last existed (CR 608.2h), not read later from
            // a log the host may have trimmed; its source too (CR 603.7d: a spell leaves the Stack right after creating it)
            snapshots = (refs + listOfNotNull(source)).distinct().mapNotNull { act.snapshot(it) ?: arcanum.engine.query.Lki.find(act.state, it) },
            oneShot = oneShot, laterTurn = laterTurn, inTurn = inTurn, inPhase = inPhase, interveningIf = interveningIf,
            text = text ?: arcanum.engine.decision.Texts.delayedTrigger(scope.cause.words, trigger, scope.cause.item?.modes.orEmpty()),
        )))
    }

    private fun removeFromCombat(scope: Scope, ids: List<ObjectId>) {
        val act = scope.act
        val combat = act.state.combat ?: return
        val gone = ids.toSet()
        val after = combat.copy(
            attackers = combat.attackers.filter { it.id !in gone },
            blockers = combat.blockers.filter { it.id !in gone }.map { b -> b.copy(attackers = b.attackers.filter { it !in gone }) },
        )
        if (after != combat) act.record(Change.Combat(combat, after, listOf(arcanum.engine.change.Meaning.RemovedFromCombat)))
    }

    /** What [effect] exchanges the control of, each with its controller now: permanents or spells on the Stack ("exchange control of this creature and that
     * spell", CR 112.2); null when it can't (CR 701.12a, b), so that no part of the exchange happens: one is gone, or one player controls both. */
    internal fun exchanged(scope: Scope, effect: Effect.ExchangeControl): List<Pair<ObjectId, PlayerId>>? =
        listOf(effect.first, effect.second).map { of ->
            scope.affected(of).firstOrNull { scope.act.state.obj(it)?.zone == Zone.Battlefield || spellOnStack(scope.act.state, it) }
                ?.let { id -> scope.act.controllerOf(id)?.let { id to it } } ?: return null
        }.takeIf { (a, b) -> a.second != b.second }

    private fun spellOnStack(state: arcanum.engine.state.GameState, id: ObjectId): Boolean = state.stackItems[id]?.kind.let {
        it == arcanum.engine.state.StackItemKind.Spell || it is arcanum.engine.state.StackItemKind.SpellCopy }

    /** CR 701.12: nothing happens unless both can be exchanged; each gets a control effect for good. bng: a spell's goes on for the permanent it becomes
     * (CR 400.7a). */
    private fun exchangeControl(scope: Scope, effect: Effect.ExchangeControl) {
        val (first, second) = exchanged(scope, effect) ?: return
        val (a, ca) = first
        val (b, cb) = second
        scope.act.recorder.atOnce { // cr 45, CR 701.12, 603.8
            applyMechanics(scope, listOf(Mechanic.ControlledBy(Players.Bound(EXCHANGE))), null, Duration.Indefinitely, null, locked = listOf(a),
                extra = mapOf(EXCHANGE to NamedValue.Players(listOf(cb))))
            applyMechanics(scope, listOf(Mechanic.ControlledBy(Players.Bound(EXCHANGE))), null, Duration.Indefinitely, null, locked = listOf(b),
                extra = mapOf(EXCHANGE to NamedValue.Players(listOf(ca))))
        }
    }

    private const val EXCHANGE = "\$new-controller"

    /** CR 115.7: new targets for a spell or ability on the Stack ([Retargeting]). cr 05: "change a target … to" one object changes one target only
     * (115.7b), "change the target" each to another legal target or none (115.7a), "choose new targets" keeps any of them, even
     * illegal ones (115.7d); only the final set is judged (115.7e), and a divided amount stays with the targets' places (115.7f). */
    private fun changeTargets(scope: Scope, effect: Effect.ChangeTargets) {
        val act = scope.act
        val chooser = scope.players(effect.chooser).firstOrNull() ?: scope.actor
        val fixed = effect.to?.let { scope.objects(it).firstOrNull() ?: return }
        scope.objects(effect.objects).forEach { id ->
            val item = act.state.stackItems[id] ?: return@forEach
            // reaudit cr 13, CR 112.2, 115.7: legal for its controller now (one who just gained control of it, "and you may choose new targets for it")
            val retargeting = Retargeting(act, item, Resolution.controllerOf(act, item)) { refs ->
                // mh2: "The new targets can't be you or a permanent you control"
                effect.notTo?.let { not -> refs.filter { ref -> !excluded(scope, not, ref) } } ?: refs
            }
            val now = when {
                fixed != null -> retargeting.changeOneTo(TargetRef.Object(fixed), chooser, id)
                effect.atRandom -> retargeting.atRandom(chooser, id)
                effect.optional -> retargeting.chooseNew(chooser, id, "Choose new targets?")
                else -> retargeting.changeAll(chooser, id)
            }
            if (now != retargeting.current) act.record(Change.StackItemUpdated(item, item.copy(targets = now.targets, targetPlayers = now.players,
                divided = movedShares(item.divided, item.targets, now.targets))))
        }
    }

    /** cr 45: a divided amount after its targets changed (CR 115.7f, 707.10c): the division stays with the targets' places, so the target now at a place has the
     * share of the one that was there, also when that one is now at another place (CR 115.7e: two targets swapped). */
    internal fun movedShares(divided: List<arcanum.engine.state.DividedShare>, before: Map<String, List<TargetRef>>,
                             after: Map<String, List<TargetRef>>): List<arcanum.engine.state.DividedShare> {
        if (divided.isEmpty() || before == after) return divided
        return divided.filter { it.slot !in after } + after.flatMap { (slot, refs) ->
            val shares = divided.filter { it.slot == slot }
            refs.mapIndexedNotNull { place, ref ->
                val was = before[slot].orEmpty().getOrNull(place) ?: return@mapIndexedNotNull null
                shares.firstOrNull { it.target == was }?.let { arcanum.engine.state.DividedShare(slot, ref, it.amount) }
            }
        }
    }

    /** mh2: whether [ref] matches [filter] (an object its objects, a player its players). */
    private fun excluded(scope: Scope, filter: arcanum.api.RecipientFilter, ref: TargetRef): Boolean {
        val e = scope.eval()
        return when (ref) {
            is TargetRef.Object -> filter.objects?.let { e.matches(it, ref.id) } == true
            is TargetRef.Player -> filter.players?.let { e.matches(it, ref.id) } == true
        }
    }

    private fun separatePiles(scope: Scope, effect: Effect.SeparatePiles) {
        val act = scope.act
        val ids = scope.objects(effect.objects)
        val separator = scope.players(effect.separator).firstOrNull() ?: scope.actor
        val chooser = scope.players(effect.chooser).firstOrNull() ?: scope.actor
        act.show(separator, ids)
        val first = act.chooseObjects(separator, scope.self, ids, 0, ids.size, if (effect.faceDownPile) "Face-up pile" else "First pile")
        val second = ids.filter { it !in first }
        // hob: one pile face down: the face-up pile is shown to everyone, the other stays hidden (CR 701.20)
        if (effect.faceDownPile && first.isNotEmpty()) {
            act.show(separator, first, public = true)
            act.record(Change.Happened(GameEvent.Revealed(separator, first)))
        }
        // The chooser sees the piles: the cards of a face-up pile, how many cards a face-down pile holds
        val chosen = act.chooseOption(chooser, scope.self, listOf("first", "second"),
            piles = arcanum.engine.decision.Decision.Piles(first, second, secondFaceDown = effect.faceDownPile))
        scope.bind(effect.chosenBind, NamedValue.Objects(if (chosen == "first") first else second))
        scope.bind(effect.otherBind, NamedValue.Objects(if (chosen == "first") second else first))
    }

    /** Card memory of the source (CR 607.2a): adds up unless replaced. */
    private fun remember(scope: Scope, name: String, ids: List<ObjectId>, replace: Boolean, holder: ObjectId? = null) {
        val act = scope.act
        // ala chunk 01: as the source enters, kept with the entering object, as a [note] is (CR 614.12, 400.7): "each creature it devoured" (CR 702.82b)
        val entering = scope.entering
        if (holder == null && entering != null) {
            val kept = (entering.memory[name] as? NamedValue.Objects)?.ids.orEmpty()
            scope.entering = entering.copy(memory = entering.memory.with(name, NamedValue.Objects(if (replace) ids else (kept + ids).distinct())))
            return
        }
        val self = holder ?: scope.self ?: return
        val o = act.state.obj(self) ?: return
        val key = if (self == scope.self) arcanum.engine.query.GrantedMemory.ownKey(scope.names, name) else name
        val before = o.linked[key]
        val old = (before as? NamedValue.Objects)?.ids.orEmpty()
        val after = NamedValue.Objects(if (replace) ids else (old + ids).distinct())
        if (after != before) act.record(Change.Memory(self, key, before, after))
    }

    /** mid chunk 09: [value] noted as the source's card memory under [name], replacing what was there; as the source enters, kept with the
     * entering object, as an "as enters" choice is (CR 614.12, 400.7). */
    private fun note(scope: Scope, name: String, value: arcanum.engine.state.NamedValue) {
        val entering = scope.entering
        if (entering != null) { scope.entering = entering.copy(memory = entering.memory.with(name, value)); return }
        val self = scope.self ?: return
        val key = arcanum.engine.query.GrantedMemory.ownKey(scope.names, name)
        val o = scope.act.state.obj(self) ?: return
        if (o.linked[key] != value) scope.act.record(Change.Memory(self, key, o.linked[key], value))
    }

    private fun forget(scope: Scope, name: String, ids: List<ObjectId>?) {
        val act = scope.act
        val self = scope.self ?: return
        val o = act.state.obj(self) ?: return
        val key = arcanum.engine.query.GrantedMemory.ownKey(scope.names, name)
        val before = o.linked[key] ?: return
        val after = if (ids == null) null else (before as? NamedValue.Objects)?.let { it.copy(ids = it.ids - ids.toSet()) }
        act.record(Change.Memory(self, key, before, after))
    }

    /** CR 726.1, 727.1: one monarch, one player with the initiative. */
    private fun designate(scope: Scope, player: PlayerId, designation: Designation) {
        val act = scope.act
        // vcube sweep, CR 800.4a: a player who has left the game can't become the monarch or take the initiative; whoever has it keeps it
        if (act.state.player(player).lost) return
        // CR 726.3, 727.3: only one player is the monarch or has the initiative; cr 20, CR 702.131c, 702.195b: any number have the city's blessing
        // or an enduring story, each for the rest of the game
        if (designation == Designation.Monarch || designation == Designation.Initiative)
            act.state.players.filter { it.id != player && designation in it.designations }.forEach {
                act.record(arcanum.engine.change.Changes.designation(it.id, designation, false))
            }
        if (designation !in act.state.player(player).designations) act.record(arcanum.engine.change.Changes.designation(player, designation, true))
        // CR 727.2, 727.5: taking the initiative triggers, also for the player who has it
        if (designation == Designation.Initiative) act.record(Change.Happened(GameEvent.TookInitiative(player)))
    }

    // ---- Keyword actions (CR 701)

    /**
     * Conniving (CR 701.50): one permanent at a time. CR 701.50c: several at once: the first player in APNAP order who controls (or last
     * controlled, CR 701.50b) one of them chooses which connives next, until each has. CR 701.50e: conniving 0 is no event, nothing happens.
     * [bind] names those that connived (cr 66: none at 0, nor one whose conniving was replaced, CR 614.6).
     */
    private fun connive(scope: Scope, action: KeywordAction.Connive, bind: String?) {
        val act = scope.act
        // cr 32, CR 701.50d, 608.2h: N is determined once, before any card is drawn
        val n = scope.value(action.count)
        if (n <= 0) return scope.bind(bind, NamedValue.Objects(emptyList()))
        val counted = action.copy(count = Value.Fixed(n))
        val from = act.recorder.changes.size
        var left = scope.objects(action.objects).distinct()
        while (true) {
            val owned = left.mapNotNull(lastControlled(scope))
            val chooser = act.state.apnap().firstOrNull { p -> owned.any { it.first == p } } ?: owned.firstOrNull()?.first ?: break
            val theirs = owned.filter { it.first == chooser }.flatMap { it.second }
            // Ones that left get no counter, and their controller draws and discards the same whichever goes first, so nothing is asked about them alone
            val conniver = if (theirs.size == 1 || theirs.none { act.state.obj(it)?.zone == Zone.Battlefield }) theirs.first()
                else act.chooseObjects(chooser, scope.self, theirs, 1, 1, "Which one connives next?").single()
            conniveOne(scope, counted, chooser, conniver)
            left = left - conniver
            // cr 31, CR 701.50c, 603.2c: one after another: each puts its counters as an event of its own
            if (left.isNotEmpty()) act.recorder.nextCountersEvent()
        }
        scope.bind(bind, NamedValue.Objects(act.recorder.changes.drop(from).mapNotNull { (it as? Change.Happened)?.event as? GameEvent.KeywordActionDone }
            .filter { it.action == KeywordActionKind.Connive }.flatMap { it.objects }.distinct()))
    }

    /**
     * One permanent, [controller]'s, connives, with its replacements (CR 614.1a, 701.50a; msh): an "If a creature you control would connive, instead …"
     * that applies to it (of several, the one [controller] chooses, CR 616.1) does the replacement's instructions instead, with it as the event's object; a replacement doesn't apply again to the
     * connive it brings (CR 614.5). Otherwise the plain expansion runs for it alone and it has connived (CR 701.50f).
     */
    private fun conniveOne(scope: Scope, action: KeywordAction.Connive, controller: PlayerId, id: ObjectId) {
        val act = scope.act
        val applied = replacing(scope, id, controller, "connive") { (it as? arcanum.api.EventPattern.Connive)?.objects }
        if (applied == null) {
            val one = scope.names.with(CONNIVER, NamedValue.Objects(listOf(id)))
            val single = action.copy(objects = Objects.Bound(CONNIVER))
            val inner = Scope(act, scope.cause, one, scope.event, scope.actor)
            val done = doers(inner, single)
            Steps.run(inner, KeywordExpansions.expand(single)!!)
            done.forEach { (player, objects) -> act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Connive, player, objects))) }
            return
        }
        replaceWith(scope, applied, id, "connive")
    }

    /** The replacement of [verb] (a [arcanum.api.Mechanic.Replacement] with instructions whose event [objects] reads, CR 614.1a) that applies next
     * to [id], other than one already applied to this event (CR 614.5); cr 32: of several different ones, the one [controller], who controls or last
     * controlled it, chooses (CR 616.1e, f). */
    private fun replacing(scope: Scope, id: ObjectId, controller: PlayerId, verb: String,
        objects: (arcanum.api.EventPattern) -> arcanum.api.ObjectFilter?): arcanum.engine.action.Replacement? {
        val act = scope.act
        val event = arcanum.engine.state.TriggerEvent(listOf(arcanum.engine.state.RoleObjects(arcanum.api.EventRole.Object, listOf(id))), listOf(controller))
        val applying = arcanum.engine.action.Replacements.candidates(act, null).filter { r ->
            val filter = objects(r.mechanic.event) ?: return@filter false
            r.mechanic.instead != null && scope.names[replacedGuard(r, verb)] == null &&
                Evaluator(act.board(), arcanum.engine.query.Context(r.controller, r.source, r.names)).matches(filter, id)
        }
        return if (applying.isEmpty()) null else arcanum.engine.action.Replacements.choose(act, applying.map { it to event }, controller, id).first
    }

    /** Does [applied]'s instructions instead, with [id] as the event's object and the replacement marked as applied to it. */
    private fun replaceWith(scope: Scope, applied: arcanum.engine.action.Replacement, id: ObjectId, verb: String) {
        val act = scope.act
        val event = arcanum.engine.state.TriggerEvent(listOf(arcanum.engine.state.RoleObjects(arcanum.api.EventRole.Object, listOf(id))), listOfNotNull(act.controllerOf(id)))
        val names = scope.names.with(applied.names).with(replacedGuard(applied, verb), NamedValue.Number(1))
        Steps.run(Scope(act, Cause(applied.controller, applied.source, key = "$verb:$id",
            says = arcanum.engine.action.Replacements.says(applied, applied.mechanic.instead!!.steps)), names, event), applied.mechanic.instead!!.steps)
    }

    private fun replacedGuard(applied: arcanum.engine.action.Replacement, verb: String) = "\$$verb-replaced:${applied.source}:${applied.origin}"
    /**
     * cr 24, CR 701.63a, 101.4, 608.2e: [action]'s permanents endure at the same time: each one's controller (or last controller), in APNAP order,
     * chooses for each of theirs; then those chosen for get their counters, and the Spirits for the others (and for those that couldn't get any) are
     * created together.
     */
    private fun endureTogether(scope: Scope, action: KeywordAction.Endure) {
        val act = scope.act
        val n = scope.value(action.count)
        if (n <= 0) return // CR 701.63b
        val owned = scope.objects(action.objects).distinct().mapNotNull(lastControlled(scope))
        val enduring = act.state.apnap().flatMap { p -> owned.filter { it.first == p } }
        val counters = enduring.filter { (p, ids) ->
            act.chooseOption(p, ids.single(), listOf(KeywordExpansions.ENDURE_COUNTERS, KeywordExpansions.ENDURE_SPIRIT)) == KeywordExpansions.ENDURE_COUNTERS
        }.map { (p, ids) -> p to ids.single() }
        // hou fixes: each permanent's controller puts the counters on it (CR 701.63a), whoever controls the effect
        val got = counters.filter { (p, id) -> phasedIn(act, id) /* CR 702.26b */ &&
            Actions.putCounters(act, scope.cause.copy(controller = p), TargetRef.Object(id), CounterKind.PowerToughness(1, 1), n) > 0 }.map { it.second }.toSet()
        val values = Actions.tokenValues(act, scope.eval(), KeywordExpansions.enduredSpirit(Value.Fixed(n)))
        val spirits = enduring.filter { it.second.single() !in got }.groupBy { it.first }.map { (p, theirs) -> Actions.TokenRequest(values!!, theirs.size, p) }
        if (spirits.isNotEmpty()) Actions.createTokensTogether(act, scope.cause, spirits)
        enduring.forEach { (p, ids) -> act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Endure, p, ids))) }
    }

    private const val CONNIVER = "\$conniver"

    /** ecl: the creatures [player] could blight (CR 701.68a): creatures they control that -1/-1 counters can be put on (cr 25, CR 701.68b). */
    fun blightable(scope: Scope, player: arcanum.engine.state.PlayerId, amount: Int): List<ObjectId> =
        creaturesOf(scope, player).filter { amount <= 0 || Actions.canPutCounters(scope.act, scope.cause.copy(controller = player), TargetRef.Object(it), CounterKind.PowerToughness(-1, -1)) }

    private fun creaturesOf(scope: Scope, player: arcanum.engine.state.PlayerId): List<ObjectId> {
        val e = scope.eval()
        return scope.act.state.phasedIn.filter { e.controllerOf(it) == player && e.characteristics(it)?.isType(arcanum.api.CardType.Creature) == true }
    }

    /** fra: what [player] can behold (CR 701.4a): matching cards in their hand and permanents they control. */
    fun beholdable(scope: Scope, player: arcanum.engine.state.PlayerId, filter: arcanum.api.ObjectFilter): List<ObjectId> {
        val e = scope.eval()
        val state = scope.act.state
        return (state.cardsIn(Zone.Hand, player) + state.phasedIn.filter { e.controllerOf(it) == player }).filter { e.matches(filter, it) }
    }

    /**
     * Does [action], then records that it is done ([GameEvent.KeywordActionDone]), for every verb, so a new verb needs nothing here. Who did it
     * and with what is worked out first (an amount can change as the action happens). A few say so themselves, as they know more:
     * [KeywordAction.Explore], [KeywordAction.Connive] and [KeywordAction.Blight] per permanent, as each is done; [KeywordAction.ManifestDread] per player;
     * [KeywordAction.Airbend], [KeywordAction.Earthbend], [KeywordAction.Forage] and [KeywordAction.CollectEvidence] only when they happened
     * (CR 701.65b, 701.66b, 701.61a, 701.59b);
     * [KeywordAction.Foretell] with the card as it is in exile (CR 702.143c).
     */
    private fun keywordAction(scope: Scope, action: KeywordAction, bind: String?) {
        // cr 52, CR 107.1b, 608.2h: "discover X" with a negative X is discover 0; X is worked out once
        if (action is KeywordAction.Discover && action.count !is Value.Fixed)
            return keywordAction(scope, action.copy(count = Value.Fixed(scope.value(action.count).coerceAtLeast(0))), bind)
        // Connive goes one permanent at a time and says so for each (CR 701.50c)
        if (action is KeywordAction.Connive) return connive(scope, action, bind)
        // cr 24: several permanents endure together, each its controller's choice (CR 701.63a)
        if (action is KeywordAction.Endure && scope.objects(action.objects).distinct().size > 1) return endureTogether(scope, action)
        // soi chunk 03: investigating twice is investigating, then investigating again (CR 701.16a): each Clue is created by itself, so "whenever one or more
        // tokens you control enter" triggers for each of them and what replaces creating tokens applies to each; how often is worked out first
        if (action is KeywordAction.Investigate && action.count != Value.Fixed(1)) {
            val clues = mutableListOf<ObjectId>()
            repeat(scope.value(action.count)) {
                scope.bind(bind, NamedValue.Objects(emptyList()))
                keywordAction(scope, KeywordAction.Investigate(Value.Fixed(1)), bind)
                (bind?.let { scope.names.values[it] } as? NamedValue.Objects)?.let { clues += it.ids }
            }
            // soi sweep: "those tokens" are the Clues of every time (CR 608.2c), none for no time
            scope.bind(bind, NamedValue.Objects(clues))
            return
        }
        // afr: a player who can't do it ("can't venture into the dungeon more than once each turn") doesn't, and it isn't done (CR 101.2)
        if (scope.act.view().players[scope.actor]?.mechanics.orEmpty().any { (it.mechanic as? arcanum.api.Mechanic.CantDoKeywordAction)?.action == action.kind }) return
        val done = when (action) {
            is KeywordAction.Explore, is KeywordAction.Blight, is KeywordAction.ManifestDread, is KeywordAction.Airbend, is KeywordAction.Earthbend,
            KeywordAction.Forage, KeywordAction.Foretell, is KeywordAction.CollectEvidence -> emptyList()
            else -> doers(scope, action)
        }
        // lci: a discover's N is the event's amount ("discover again for the same value", CR 701.57a)
        val amount = (action as? KeywordAction.Discover)?.let { scope.value(it.count) }
        repeat(times(scope, action, done)) { again ->
            // cr 31, CR 701.34a, 603.2c: proliferating twice is two proliferations, each putting its counters as an event of its own
            if (again > 0) scope.act.recorder.nextCountersEvent()
            performKeywordAction(scope, action, bind)
            done.forEach { (player, objects) -> scope.act.record(Change.Happened(GameEvent.KeywordActionDone(action.kind, player, objects, amount = amount))) }
        }
    }

    /**
     * one: how many times a keyword action one player does with no object is done, after replacements of doing it ("If you would proliferate,
     * proliferate twice instead", CR 614.1a): each applies once (CR 614.5), so two of them make four. Other actions are done once.
     */
    private fun times(scope: Scope, action: KeywordAction, done: List<Pair<PlayerId, List<ObjectId>>>): Int {
        val player = done.singleOrNull()?.takeIf { it.second.isEmpty() }?.first ?: return 1
        val act = scope.act
        if (arcanum.engine.action.Replacements.candidates(act, scope.cause).none { (it.mechanic.event as? arcanum.api.EventPattern.KeywordActionDone)?.action == action.kind }) return 1
        val linked = mutableListOf<arcanum.engine.decision.WaitingTrigger>()
        val times = arcanum.engine.action.Replacements.apply(act, scope.cause, 1, player, null,
            proposed = { n -> if (n <= 0) null else Change.Happened(GameEvent.KeywordActionDone(action.kind, player, emptyList())) },
            modify = { n, r, _ -> Actions.modifyAmount(act, n, r) },
            instead = { r, instance -> Actions.runInstead(act, r, instance) }, linked = linked) ?: 0
        arcanum.engine.action.Replacements.addLinked(act, linked)
        return times.coerceAtLeast(0)
    }

    /** One [GameEvent.KeywordActionDone] each: who does [action], and to or with what. */
    private fun doers(scope: Scope, action: KeywordAction): List<Pair<PlayerId, List<ObjectId>>> = when (action) {
        // CR 701.50e: conniving 0 is no event; CR 701.50b: one that has left connives as it last existed
        is KeywordAction.Connive -> if (scope.value(action.count) <= 0) emptyList() else scope.objects(action.objects).distinct().mapNotNull(lastControlled(scope))
        // CR 701.63b: enduring 0 is nothing
        is KeywordAction.Endure -> if (scope.value(action.count) <= 0) emptyList() else scope.objects(action.objects).distinct().mapNotNull(lastControlled(scope))
        // CR 701.43c: only what is on the battlefield can be exerted
        is KeywordAction.Exert -> onBattlefield(scope, action.objects).mapNotNull(lastControlled(scope))
        // CR 701.3d: only what is attached is unattached
        is KeywordAction.Unattach -> onBattlefield(scope, action.objects).filter { scope.act.state.obj(it)?.attachedTo != null }.map { scope.actor to listOf(it) }
        is KeywordAction.Goad -> onBattlefield(scope, action.objects).map { scope.actor to listOf(it) }
        is KeywordAction.Detain -> onBattlefield(scope, action.objects).map { scope.actor to listOf(it) }
        is KeywordAction.Regenerate -> onBattlefield(scope, action.objects).map { scope.actor to listOf(it) }
        is KeywordAction.Monstrosity, is KeywordAction.Adapt ->
            listOfNotNull(scope.self?.takeIf { phasedIn(scope.act, it) }).mapNotNull(lastControlled(scope))
        else -> listOf(scope.actor to emptyList())
    }

    /** [id] with who controls it, or who last did if it has left (CR 701.44c, 701.50b). */
    private fun lastControlled(scope: Scope): (ObjectId) -> Pair<PlayerId, List<ObjectId>>? = { id ->
        (scope.act.controllerOf(id) ?: arcanum.engine.query.Lki.find(scope.act.state, id)?.let { it.controller ?: it.owner })?.let { it to listOf(id) }
    }

    /** CR 701.57c: the discovered card of a discover done in [scope]: the final card exiled when its mana value is [upTo] or less, so also the
     * land the library ended with, which is neither cast nor put into the hand. */
    private fun discovered(scope: Scope, upTo: Int): List<ObjectId> {
        fun named(name: String) = (scope.names.values[name] as? NamedValue.Objects)?.ids.orEmpty()
        return named("discovered").ifEmpty {
            named("discover-rest").takeLast(1).filter { scope.eval().property(arcanum.api.NumericProperty.ManaValue, it) <= upTo }
        }
    }

    // cr 58
    /** One investigation of a player in a loop whose tokens are created together ([batch]): the Clue is created with those of the other players investigating
     * as often, after the one of that player's investigation before (CR 701.16a, 608.2f), and [bind] names it then. */
    private fun investigateTogether(scope: Scope, batch: MutableList<Batched>, action: KeywordAction.Investigate, bind: String?) {
        val from = batch.size
        val time = batch.count { it.investigated?.first == scope.actor }
        scope.bind(bind, NamedValue.Objects(emptyList()))
        Steps.run(Scope(scope.act, if (scope.actor == scope.you) scope.cause else scope.cause.copy(controller = scope.actor), scope.names, scope.event, scope.actor, batch,
            scope.entering), KeywordExpansions.expand(action)!!)
        batch.drop(from).forEach { made ->
            made.investigated = scope.actor to time
            made.created = { ids -> scope.bind(bind, NamedValue.Objects((bind?.let { scope.names.values[it] } as? NamedValue.Objects)?.ids.orEmpty() + ids)) }
        }
    }

    private fun performKeywordAction(scope: Scope, action: KeywordAction, bind: String?) {
        val act = scope.act
        // tla: CR 701.65a: exile them; each card exiled may be cast by its owner for {2} for as long as it stays exiled
        if (action is KeywordAction.Airbend) return airbend(scope, action, bind)
        // tla: CR 701.66a, b: the land, its counters and the delayed return; earthbending happens as that trigger is created
        if (action is KeywordAction.Earthbend) {
            // cr 67: the number is fixed as it starts, before the land is a creature too (CR 608.2h)
            KeywordExpansions.expand(action.copy(amount = Value.Fixed(scope.value(action.amount))))?.let { Steps.run(scope, it) }
            val land = scope.objects(arcanum.api.Objects.Target(action.slot))
            scope.bind(bind, NamedValue.Objects(land))
            if (land.isNotEmpty()) act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Earthbend, scope.actor, land)))
            return
        }
        if (action is KeywordAction.Investigate && scope.batch != null) return investigateTogether(scope, scope.batch!!, action, bind)
        // mkm chunk 02, lci: what a keyword action is made of is done by the player doing it, its "you" (CR 701.16a: "Each player who controls
        // the most creatures investigates": each of them creates their own Clue, CR 111.2; "Then that player discovers X" discovers from that
        // player's library and that player casts the card, CR 701.57a)
        val performed = if (scope.actor == scope.you) scope
            else Scope(scope.act, scope.cause.copy(controller = scope.actor), scope.names, scope.event, scope.actor, scope.batch, scope.entering)
        // cr 67, CR 701.71a, 608.2h: how much to empower Jace is one number, fixed as it starts: the token it creates doesn't count
        KeywordExpansions.expand(if (action is KeywordAction.EmpowerJace) KeywordAction.EmpowerJace(Value.Fixed(performed.value(action.count))) else action)?.let { made ->
            // soi sweep: the bind of investigating names the Clue its expansion creates
            val steps = if (action !is KeywordAction.Investigate || bind == null) made
                else made.map { st -> ((st as? Step.Do)?.effect as? Effect.CreateToken)?.let { Step.Do(it.copy(bind = bind)) } ?: st }
            if (scope.actor == scope.you && !(action is KeywordAction.Discover && bind != null)) return Steps.run(scope, steps)
            val discoverUpTo = (action as? KeywordAction.Discover)?.let { scope.value(it.count) }
            Steps.run(performed, steps)
            scope.names = performed.names
            // lci: CR 701.57c: the bind names the discovered card, which the expansion found
            if (discoverUpTo != null) scope.bind(bind, NamedValue.Objects(discovered(performed, discoverUpTo)))
            return
        }
        val cause = scope.cause
        // hou fixes: the player doing the action puts its counters ("its controller amasses", CR 122.6, 701.34a, 701.47a, 701.56a), whoever controls the effect
        val putter = if (scope.actor == scope.you) cause else cause.copy(controller = scope.actor)
        when (action) {
            // CR 701.34a: choose any number of permanents and/or players with counters; give each another of each kind
            KeywordAction.Proliferate -> {
                val objects = act.state.phasedIn.filter { act.state.obj(it)!!.counters.isNotEmpty() }
                val players = act.state.apnap().filter { act.state.player(it).counters.isNotEmpty() }
                val options = objects.map { TargetRef.Object(it) } + players.map { TargetRef.Player(it) }
                if (options.isEmpty()) return
                val chosen = act.chooseTargets(scope.actor, scope.self, "proliferate", options, 0, options.size)
                chosen.forEach { ref ->
                    val kinds = when (ref) {
                        is TargetRef.Object -> act.state.objOrThrow(ref.id).counters.map { it.kind }
                        is TargetRef.Player -> act.state.player(ref.id).counters.map { it.kind }
                    }
                    kinds.forEach { Actions.putCounters(act, putter, ref, it, 1) }
                }
            }
            // CR 701.36a: choose a creature token you control and create a copy of it; cr 48, CR 731.2d: a merged permanent is one if its topmost component is
            KeywordAction.Populate -> {
                val e = scope.eval()
                val tokens = act.state.phasedIn.filter { act.state.obj(it)!!.isToken && e.controllerOf(it) == scope.actor &&
                    e.characteristics(it)?.isType(CardType.Creature) == true }
                val chosen = act.chooseObjects(scope.actor, scope.self, tokens, 1, 1, "Populate").firstOrNull() ?: return
                scope.bind(POPULATED, NamedValue.Objects(listOf(chosen)))
                val values = Actions.tokenValues(act, scope.eval(), arcanum.api.TokenSpec.CopyOf(Objects.Bound(POPULATED))) ?: return
                scope.bind(bind, NamedValue.Objects(Actions.createTokens(act, cause, values, 1, scope.actor)))
            }
            // CR 701.44c: one no longer on the battlefield explores too, as it last existed. CR 701.44d: several at once: the first player in APNAP
            // order who controls (or last controlled) one of them chooses which explores next, until each has
            is KeywordAction.Explore -> {
                var left = scope.objects(action.objects).distinct().filter { act.state.obj(it).let { o -> o == null || o.zone == Zone.Battlefield } }
                while (true) {
                    val owned = left.mapNotNull(lastControlled(scope))
                    val chooser = act.state.apnap().firstOrNull { p -> owned.any { it.first == p } } ?: owned.firstOrNull()?.first ?: break
                    val theirs = owned.filter { it.first == chooser }.flatMap { it.second }
                    // Ones that left get no counter and reveal the same cards whichever goes first, so nothing is asked about them alone
                    val explorer = if (theirs.none { act.state.obj(it)?.zone == Zone.Battlefield }) theirs.first()
                        else act.chooseObjects(chooser, scope.self, theirs, 1, 1, "Which one explores next?").single()
                    // lci: "If a creature you control would explore, instead …" (CR 614.1a), once per replacement (CR 614.5)
                    val applied = replacing(scope, explorer, chooser, "explore") { (it as? arcanum.api.EventPattern.Explore)?.objects }
                    if (applied == null) explore(scope, explorer, chooser) else replaceWith(scope, applied, explorer, "explore")
                    left = left - explorer
                    // cr 31, CR 701.44d, 603.2c: one after another: each puts its counter as an event of its own
                    if (left.isNotEmpty()) act.recorder.nextCountersEvent()
                }
            }
            // CR 701.47a: put counters on an Army you control, or create a 0/0 Army token first
            is KeywordAction.Amass -> {
                // CR 701.47a: "If you don't control an Army creature, create a 0/0 black [subtype] Army creature token. Choose an Army
                // creature you control." Only creatures count (a kindred Army isn't one), and the choice comes after the creation: a token
                // created as something else instead (CR 614.1a) or not at all leaves nothing to choose, so no counters are put
                fun armies(): List<ObjectId> {
                    val e = scope.eval()
                    return act.state.phasedIn.filter { e.controllerOf(it) == scope.actor &&
                        e.characteristics(it)?.let { c -> c.isType(CardType.Creature) && c.hasSubtype(arcanum.api.Subtype("Army")) } == true }
                }
                val count = scope.eval().value(action.count) // the action's number, fixed as it starts (CR 608.2h)
                if (armies().isEmpty()) Actions.createTokens(act, cause, arcanum.engine.state.CopiableValues.of(FaceDefinition("${action.subtype.name} Army Token",
                    colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature),
                    subtypes = listOf(action.subtype, arcanum.api.Subtype("Army")), power = arcanum.api.PrintedNumber.Fixed(0),
                    toughness = arcanum.api.PrintedNumber.Fixed(0))), 1, scope.actor)
                val army = armies().takeIf { it.isNotEmpty() }?.let { act.chooseObjects(scope.actor, scope.self, it, 1, 1, "Amass").first() }
                if (army != null) {
                    Actions.putCounters(act, putter, TargetRef.Object(army), CounterKind.PowerToughness(1, 1), count)
                    // hob: "If it isn't a [subtype], it becomes a [subtype] in addition to its other types" (for good)
                    if (act.state.obj(army)?.zone == Zone.Battlefield && scope.eval().characteristics(army)?.hasSubtype(action.subtype) != true)
                        applyMechanics(scope, listOf(Mechanic.SetTypes(addSubtypes = listOf(arcanum.api.SubtypeRef.Literal(action.subtype)))), null,
                            Duration.Indefinitely, null, locked = listOf(army))
                }
                // CR 701.47c: "the Army you amassed" is the chosen creature, whether or not it got counters
                scope.bind(bind, NamedValue.Objects(listOfNotNull(army)))
            }
            // mom chunk 03: CR 701.53a: create an Incubator token (CR 111.10i) that enters with N +1/+1 counters on it
            is KeywordAction.Incubate -> {
                val e = scope.eval()
                val token = Actions.createTokens(act, cause, Actions.tokenValues(act, e, arcanum.api.TokenSpec.Predefined("Incubator"))!!, 1, scope.actor,
                    withCounters = listOf(CounterKind.PowerToughness(1, 1) to e.value(action.count).coerceAtLeast(0)))
                scope.bind(bind, NamedValue.Objects(token))
            }
            // fra: CR 701.4a: reveal a matching card from your hand or choose a matching permanent you control; ecl: N different ones
            is KeywordAction.Behold -> {
                val options = beholdable(scope, scope.actor, action.filter)
                val n = scope.value(action.count)
                val chosen = act.chooseObjects(scope.actor, scope.self, options, n, n, "Behold")
                val revealed = chosen.filter { act.state.obj(it)?.zone == Zone.Hand }
                if (revealed.isNotEmpty()) act.record(Change.Happened(arcanum.engine.change.GameEvent.Revealed(scope.actor, revealed)))
                scope.bind(bind, NamedValue.Objects(chosen))
            }
            is KeywordAction.Goad -> onBattlefield(scope, action.objects).forEach { id ->
                val o = act.state.objOrThrow(id)
                if (scope.you !in o.goadedBy) act.record(Change.ObjectUpdated(o, arcanum.engine.state.ObjectStatus.Goaded(o.goadedBy + scope.you).let { o.withStatus(it.key, it) }))
            }
            // CR 701.37a: if it isn't monstrous, put N +1/+1 counters on it and it becomes monstrous
            is KeywordAction.Monstrosity -> scope.self?.takeIf { phasedIn(act, it) }?.let { id ->
                if (ObjectMark.Monstrous in act.state.objOrThrow(id).marks) return
                val n = scope.value(action.count)
                Actions.putCounters(act, cause, TargetRef.Object(id), CounterKind.PowerToughness(1, 1), n)
                // CR 701.37c: what other abilities of it mean by X, as it became monstrous
                Actions.tapStatus(act, id, StatusFlag.Marked(ObjectMark.Monstrous), true, listOf(Meaning.CostX(n)))
            }
            // CR 701.46a: if it has no +1/+1 counters, put N on it
            is KeywordAction.Adapt -> scope.self?.takeIf { phasedIn(act, it) }?.let { id ->
                // rna chunk 07a: "The next time target creature adapts this turn, it adapts as though it had no +1/+1 counters on it": such an
                // effect applies to this adapt, counters or not, and is used up by it
                val asThoughNone = act.view()[id]?.mechanics.orEmpty().filter { it.mechanic == Mechanic.AdaptsAsThoughNoCounters }
                asThoughNone.mapNotNull { it.effect }.distinct().forEach { arcanum.engine.action.Replacements.useUpEffect(act, it) }
                if (asThoughNone.isNotEmpty() || act.state.objOrThrow(id).counters(CounterKind.PowerToughness(1, 1)) == 0)
                    Actions.putCounters(act, cause, TargetRef.Object(id), CounterKind.PowerToughness(1, 1), scope.value(action.count))
            }
            is KeywordAction.Double -> when (val what = action.what) {
                is arcanum.api.Doubled.Counters -> onBattlefield(scope, what.objects).forEach { id ->
                    act.state.objOrThrow(id).counters.filter { what.kind == null || it.kind == what.kind }.forEach { c ->
                        Actions.putCounters(act, putter, TargetRef.Object(id), c.kind, c.count)
                    }
                }
                is arcanum.api.Doubled.Life -> scope.players(what.players).forEach { Actions.gainLife(act, cause, it, act.state.player(it).life) }
                // cr 31, CR 701.10b, 608.2f: every power read before any is doubled
                is arcanum.api.Doubled.Power -> onBattlefield(scope, what.objects).map { id ->
                    id to scope.eval().property(arcanum.api.NumericProperty.Power, id)
                }.forEach { (id, power) ->
                    applyMechanics(scope, listOf(Mechanic.ModifyPowerToughness(Value.Fixed(power), Value.Fixed(0))), null, Duration.EndOfTurn, null, locked = listOf(id))
                }
                // CR 701.10f (was cited as 701.10e): each of them adds an additional amount of mana equal to the amount of each type they have; snc fixes: the added
                // mana's source is this spell or ability's (CR 106.3), and it is snow only if that source is (CR 107.4h)
                is arcanum.api.Doubled.Mana -> scope.players(what.players).forEach { p ->
                    val pool = act.state.player(p).manaPool
                    val (then, snow) = producing(scope)
                    val added = pool.map { arcanum.engine.state.ManaUnit(it.color, scope.self, snow = snow, sourceThen = then) }
                    // cr 59, CR 106.12b: a mana ability's own, which what replaces the mana of a permanent tapped for it changes too
                    if (added.isNotEmpty() && act.producing?.add(scope.self, p, added) != true)
                        act.record(Changes.manaPool(act.state, p, pool + added, listOf(arcanum.engine.change.Meaning.ManaAdded)))
                }
            }
            is KeywordAction.Regenerate -> regenerate(scope, onBattlefield(scope, action.objects))
            // CR 701.3d: it stops being attached
            is KeywordAction.Unattach -> Actions.attachTogether(act, onBattlefield(scope, action.objects).map { it to null })
            // CR 701.43: it won't untap during its controller's next untap step
            is KeywordAction.Exert -> onBattlefield(scope, action.objects).forEach { id ->
                val controller = act.controllerOf(id) ?: return@forEach
                scope.bind(EXERTED, NamedValue.Players(listOf(controller)))
                applyMechanics(scope, listOf(Mechanic.DoesntUntap), null,
                    Duration.ThroughNextStep(arcanum.api.TurnStep.Untap, Players.Bound(EXERTED)), null, locked = listOf(id))
            }
            // CR 701.35a: tapped down; can't attack or block and its activated abilities can't be activated until your next turn
            is KeywordAction.Detain -> onBattlefield(scope, action.objects).let { ids ->
                if (ids.isNotEmpty()) applyMechanics(scope, listOf(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any),
                    Mechanic.CantBeActivated(manaAbilities = true)), null, Duration.UntilYourNextTurn, null, locked = ids)
            }
            // CR 701.40a, c: the top card of the library onto the battlefield face down as a 2/2 creature, one card at a time;
            // CR 701.58a: cloaked, it also has ward {2}
            is KeywordAction.Manifest -> action.cards?.let { faceDownCards(scope, scope.objects(it), ObjectMark.Manifested, bind) }
                ?: scope.bind(bind, NamedValue.Objects(manifest(scope, scope.value(action.count), ObjectMark.Manifested)))
            is KeywordAction.Cloak -> action.cards?.let { faceDownCards(scope, scope.objects(it), ObjectMark.Cloaked, bind) }
                ?: scope.bind(bind, NamedValue.Objects(manifest(scope, scope.value(action.count), ObjectMark.Cloaked)))
            // CR 701.56a: for each suspended card you own and each permanent you control with a time counter on it, you may add or
            // remove a time counter
            KeywordAction.TimeTravel -> {
                val e = scope.eval()
                val suspended = act.state.exile.filter { id -> act.state.obj(id)?.let { it.owner == scope.actor && it.counters(CounterKind.Time) > 0 &&
                    e.characteristics(id)?.abilities.orEmpty().any { a -> a.ability is arcanum.api.Keyword.Suspend } } == true }
                val permanents = act.state.phasedIn.filter { e.controllerOf(it) == scope.actor && act.state.obj(it)!!.counters(CounterKind.Time) > 0 }
                (suspended + permanents).forEach { id ->
                    val choice = act.chooseOption(scope.actor, id, listOf(TIME_ADD, TIME_REMOVE, TIME_NEITHER))
                    when (choice) {
                        TIME_ADD -> Actions.putCounters(act, putter, TargetRef.Object(id), CounterKind.Time, 1)
                        TIME_REMOVE -> Actions.removeCounters(act, TargetRef.Object(id), CounterKind.Time, 1)
                    }
                }
            }
            // blb: CR 701.61a: exile three cards from your graveyard or sacrifice a Food; nothing if neither can be done
            KeywordAction.Forage -> if (Costs.canPay(scope, scope.actor, arcanum.api.Cost(listOf(arcanum.engine.casting.Costs.forage)))) {
                Costs.pay(scope, scope.actor, arcanum.api.Cost(listOf(arcanum.engine.casting.Costs.forage)))
                act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Forage, scope.actor)))
            }
            is KeywordAction.ManifestDread -> scope.players(action.players).forEach { p -> manifestDread(scope, p, bind) }
            // ecl: CR 701.68a: each player puts N -1/-1 counters on a creature they control; the creature chosen is "the blighted creature"
            // (701.68c); cr 58: a player told to blight who controls none, or to blight 0, still has, with nothing put (701.68d)
            is KeywordAction.Blight -> {
                val n = scope.value(action.count)
                // cr 67, CR 101.4, 608.2e: several players choose in turn order, then all the counters are put at once
                val chosen = scope.players(action.players).map { p ->
                    // cr 25: told to blight, a player whose creatures all can't get the counters still does, with nothing put (CR 701.68d)
                    val options = blightable(scope, p, n).ifEmpty { creaturesOf(scope, p) }
                    p to if (n <= 0 || options.isEmpty()) null else act.chooseObjects(p, scope.self, options, 1, 1, "Blight $n").firstOrNull()
                }
                // cr 25: the player who blights puts the counters ("if you would put", CR 701.68a), not the one whose ability says so
                Actions.putCountersTogether(act, chosen.mapNotNull { (p, id) ->
                    id?.let { Actions.CountersPut(cause.copy(controller = p), TargetRef.Object(it), CounterKind.PowerToughness(-1, -1), n) } })
                chosen.forEach { (p, id) -> act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Blight, p, listOfNotNull(id)))) }
                val blighted = chosen.mapNotNull { it.second }
                scope.bind(bind, NamedValue.Objects(blighted))
            }
            // CR 701.54: the Ring tempts the player doing it
            KeywordAction.TheRingTemptsYou -> arcanum.engine.ring.TheRing.tempt(act, cause, scope.actor)
            // CR 701.49: venture into the dungeon, or into [quality] (701.49d)
            KeywordAction.Venture -> arcanum.engine.dungeon.Dungeons.venture(act, cause, scope.actor, null)
            is KeywordAction.VentureInto -> arcanum.engine.dungeon.Dungeons.venture(act, cause, scope.actor, action.dungeons)
            is KeywordAction.Meld -> meld(scope, action)
            // CR 702.143a, b: exile this card from its owner's hand face down; it becomes foretold
            KeywordAction.Foretell -> scope.self?.let { id -> scope.bind(bind, NamedValue.Objects(listOfNotNull(arcanum.engine.foretell.Foretell.exile(act, cause, id)))) }
            // Done above by what they are made of ([KeywordExpansions.expand]) or their own code
            is KeywordAction.Investigate, is KeywordAction.Connive, is KeywordAction.Discover, KeywordAction.Learn, is KeywordAction.Bolster, is KeywordAction.Support,
            is KeywordAction.Endure, is KeywordAction.EmpowerJace, KeywordAction.Recruit, is KeywordAction.Airbend, is KeywordAction.Earthbend ->
                error("$action is done by its expansion")
            // CR 701.59a: exile any number of cards from your graveyard with total mana value N or greater: one selection, exiled together
            // (a cost on casting or activating is the exile it is, casting's Costs.asCostPart); CR 701.59b: with no way to reach N, none
            is KeywordAction.CollectEvidence -> {
                val needed = scope.value(action.amount)
                val graveyard = act.state.cardsIn(Zone.Graveyard, scope.actor).toList()
                val property = arcanum.api.NumericProperty.ManaValue
                val e = scope.eval()
                if (graveyard.sumOf { e.property(property, it) } < needed) scope.bind(bind, NamedValue.Objects(emptyList()))
                else {
                    val chosen = act.chooseReaching(scope.actor, scope.self, graveyard, if (needed > 0) 1 else 0,
                        arcanum.api.Total(property, arcanum.api.Value.Fixed(needed)), evidenceText(needed))
                    collected(scope, chosen, bind)
                }
            }
        }
    }

    // cr 68
    internal fun evidenceText(needed: Int): String = "Exile to collect evidence $needed"

    /** The actor collects evidence by exiling [chosen] (CR 701.59a), named [bind]. */
    internal fun collected(scope: Scope, chosen: List<ObjectId>, bind: String?) {
        val moved = Actions.moveTo(scope.act, scope.cause, chosen, Zone.Exile)
        scope.bind(bind, NamedValue.Objects(chosen.mapNotNull { moved[it] }))
        scope.act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.CollectEvidence, scope.actor)))
    }

    /** CR 701.44a: [controller] reveals their top card; a land goes to their hand, otherwise a +1/+1 counter on [explorer] (none if it has left, CR
     * 701.44c) and they may put the card into their graveyard. CR 701.44b: it has explored once that is done, even if some of it was impossible. */
    private fun explore(scope: Scope, explorer: ObjectId, controller: PlayerId) {
        val act = scope.act
        // hou fixes: "that player puts a +1/+1 counter on the exploring permanent": its controller, whoever controls the effect
        fun counter() { if (phasedIn(act, explorer)) Actions.putCounters(act, scope.cause.copy(controller = controller), TargetRef.Object(explorer), CounterKind.PowerToughness(1, 1), 1) }
        val top = act.state.cardsIn(Zone.Library, controller).firstOrNull()
        var revealed = top
        if (top == null) counter()
        else {
            act.show(controller, listOf(top), public = true)
            act.record(Change.Happened(GameEvent.Revealed(controller, listOf(top))))
            if (scope.eval().characteristics(top)?.isType(CardType.Land) == true) revealed = Actions.moveTo(act, scope.cause, listOf(top), Zone.Hand)[top] ?: top
            else {
                counter()
                if (act.yesNo(controller, explorer, "Put it into your graveyard?")) revealed = Actions.moveTo(act, scope.cause, listOf(top), Zone.Graveyard)[top] ?: top
            }
        }
        act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Explore, controller, listOf(explorer), revealed = revealed)))
    }

    /** CR 701.40a, c, 701.58a, c: the actor's top card onto the battlefield face down, [count] times one at a time, each [mark]ed
     * (manifested, cloaked); the permanents made. */
    private fun manifest(scope: Scope, count: Int, mark: ObjectMark): List<ObjectId> {
        val act = scope.act
        return (1..count).mapNotNull {
            val top = act.state.cardsIn(Zone.Library, scope.actor).firstOrNull() ?: return@mapNotNull null
            Actions.move(act, scope.cause, listOf(PlannedMove(top, Zone.Battlefield, controller = scope.actor, faceDown = true, marks = listOf(mark))))[top]
                ?.takeIf { act.state.obj(it)?.zone == Zone.Battlefield }
        }
    }

    /** CR 701.40a, 701.58a, e, f: [cards] (from a hand, any player's library, exile: "each manifest two cards from their hands", "cloak the
     * top card of that player's library") onto the battlefield face down, each [mark]ed, under the control of the player doing it: the
     * actor, or for cards from a hand their owner ("each manifest two cards from their hands"); a card that doesn't arrive isn't manifested
     * or cloaked (701.40f, 701.58f). Cards of a library go one at a time (701.40e, 701.58e), others all at once, with those of the other
     * players of a "together" loop (608.2e, f). [bind] names the permanents made. */
    private fun faceDownCards(scope: Scope, cards: List<ObjectId>, mark: ObjectMark, bind: String?) {
        val act = scope.act
        val there = cards.distinct().filter { id -> act.state.obj(id)?.let { it.zone != Zone.Battlefield && it.zone != Zone.Stack } == true }
        fun planned(id: ObjectId): PlannedMove {
            val o = act.state.objOrThrow(id)
            return PlannedMove(id, Zone.Battlefield, controller = if (o.zone == Zone.Hand) o.owner else scope.actor, faceDown = true, marks = listOf(mark))
        }
        fun arrived(card: ObjectId, moved: arcanum.engine.action.Moved): ObjectId? =
            moved[card]?.takeIf { act.state.obj(it)?.zone == Zone.Battlefield }
        val (fromLibrary, others) = there.partition { act.state.objOrThrow(it).zone == Zone.Library }
        val single = fromLibrary.mapNotNull { arrived(it, Actions.move(act, scope.cause, listOf(planned(it)))) }
        fun finish(moved: arcanum.engine.action.Moved?) =
            scope.bind(bind, NamedValue.Objects(single + others.mapNotNull { card -> moved?.let { arrived(card, it) } }))
        val batch = scope.batch
        when {
            others.isEmpty() -> finish(null)
            batch != null -> batch += Batched(scope, others.map(::planned), null, then = ::finish)
            else -> finish(Actions.move(act, scope.cause, others.map(::planned)))
        }
    }

    private const val TIME_ADD = "add a time counter"
    private const val TIME_REMOVE = "remove a time counter"
    private const val TIME_NEITHER = "neither"

    /**
     * CR 701.62a: [player] looks at the top two cards of their library, manifests one (CR 701.40a: face down as a 2/2,
     * [ObjectMark.Manifested]) and puts the other into their graveyard; then the manifest-dread event (701.62b).
     */
    private fun manifestDread(scope: Scope, player: PlayerId, bind: String?) {
        val act = scope.act
        val top = act.state.cardsIn(Zone.Library, player).take(2)
        act.show(player, top)
        val chosen = act.chooseObjects(player, scope.self, top, 1, 1, "Manifest which card?")
        val moved = if (chosen.isEmpty()) emptyMap() else Actions.move(act, scope.cause, chosen.map {
            PlannedMove(it, Zone.Battlefield, controller = player, faceDown = true, marks = listOf(ObjectMark.Manifested))
        })
        val manifested = chosen.firstOrNull()?.let { moved[it] }?.takeIf { act.state.obj(it)?.zone == Zone.Battlefield }
        // cr 24, CR 701.62a, 701.40f: the cards not manifested: also the chosen one, when it can't enter the battlefield
        val rest = top.filter { act.state.obj(it)?.zone == Zone.Library }
        // only cards really put there are "put into your graveyard this way": not one exiled instead (CR 614.6)
        val graveyard = Actions.moveTo(act, scope.cause, rest, Zone.Graveyard).values.filter { act.state.obj(it)?.zone == Zone.Graveyard }
        act.record(Change.Happened(GameEvent.ManifestedDread(player, manifested, graveyard)))
        act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.ManifestDread, player, listOfNotNull(manifested))))
        scope.bind(bind, NamedValue.Objects(listOfNotNull(manifested)))
    }

    /** tla: CR 701.65a: [action]'s objects are exiled; for each card exiled, an effect lets its owner cast it from exile by paying {2}
     * rather than its mana cost for as long as it stays there (a new object leaving exile, the effect has nothing left to apply to). */
    private fun airbend(scope: Scope, action: KeywordAction.Airbend, bind: String?) {
        val act = scope.act
        // cr 24: a copy of a spell is a spell too (CR 707.10): exiled, it ceases to exist (CR 707.10a), so there is no card to cast
        val copies = scope.affected(action.objects).filter { act.state.stackItems[it]?.kind is arcanum.engine.state.StackItemKind.SpellCopy && act.state.obj(it) == null }.distinct()
        val ids = scope.affected(action.objects).filter { act.state.obj(it)?.let { o -> o.zone == Zone.Battlefield || o.zone == Zone.Stack } == true }.distinct() + copies
        if (ids.isEmpty()) { scope.bind(bind, NamedValue.Objects(emptyList())); return }
        val moved = Actions.move(act, scope.cause, ids.map { PlannedMove(it, Zone.Exile, meanings = listOf(Meaning.Exiled)) })
        val exiled = ids.flatMap { moved.all(it) }.filter { act.state.obj(it)?.zone == Zone.Exile && act.state.obj(it)?.token == false }
        exiled.forEach { card ->
            val owner = act.state.obj(card)!!.owner
            act.record(arcanum.engine.change.Changes.effect(act.state) { ts ->
                arcanum.engine.state.EffectObject(
                    id = arcanum.engine.state.EffectId("E$ts"),
                    mechanics = listOf(Mechanic.MayPlay(Zone.Exile, arcanum.api.PlayKind.Cast, cost = arcanum.api.Cost.mana(arcanum.api.ManaCost.parse("{2}")!!),
                        holder = arcanum.api.PlayerFilter.You)),
                    affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Self), locked = listOf(card), source = card,
                    controller = owner, timestamp = ts, createdTurn = act.state.turn.number,
                    duration = Duration.Indefinitely,
                )
            })
        }
        scope.bind(bind, moved.named(ids).copy(ids = exiled))
        // CR 701.65b: only when one or more objects were exiled, tokens and copies of spells included
        if (copies.any { act.state.stackItems[it] == null } || ids.any { id -> moved.all(id).any { act.state.obj(it)?.zone == Zone.Exile } })
            act.record(Change.Happened(GameEvent.KeywordActionDone(KeywordActionKind.Airbend, scope.actor, exiled)))
    }

    private const val POPULATED = "\$populated"
    private const val EXERTED = "\$exerted"
}
