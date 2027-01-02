package arcanum.engine.trigger

import arcanum.engine.change.sumSaturated
import arcanum.engine.state.castOrNone
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.KeywordActionKind
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.api.Zone
import arcanum.api.controllerNamed
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.query.Evaluator
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.RoleObjects
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TriggerEvent

/**
 * Matches tagged events (D33) against [EventPattern]s: what triggers wait for (CR 603.2), what replacement effects
 * replace (CR 614), and what "this turn" questions count. Each matching part of a change is one instance, with its
 * objects by role, its players and its amount ([TriggerEvent]).
 *
 * Filters on an object leaving the battlefield (or another public zone) are tested on the object as it was (CR
 * 603.10a), through the evaluator's last known information; on an object entering, as it is now. For a [proposed]
 * event (a replacement deciding whether it applies, CR 614.12), objects are tested as they are before the event.
 */
internal object EventMatcher {
    // dgm
    /**
     * Whether the draw of [card] is the first [player] draws in their own [step] ("except the first one they draw in each of their draw steps",
     * CR 504.1): no other draw of theirs since the step began. A trigger looks at a draw already among the step's events, a replacement at one
     * still to come (CR 603.2, 614.6), so [card], the card drawn as it was in the library, tells which draw is meant; null: no card is there to draw.
     */
    fun firstDrawIn(state: arcanum.engine.state.GameState, step: arcanum.api.TurnStep, player: PlayerId, card: ObjectId?): Boolean {
        if (state.turn.step != step || state.turn.active != player) return false
        val drawn = sinceBegan(state.eventsOf(state.turn.number), step).filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { Meaning.Drew in it.meanings && it.before.owner == player }
        val at = drawn.indexOfLast { it.before.id == card }
        return if (at >= 0) at == 0 else drawn.isEmpty()
    }

    /** The [events] since [step] last began; all of them when it began before them. A step can follow another of its kind (an additional draw
     * step after the draw step, CR 500.8), so its beginning is what says it, not the step before being another. */
    fun sinceBegan(events: List<Change>, step: arcanum.api.TurnStep): List<Change> =
        events.drop(events.indexOfLast { it is Change.Step && Meaning.StepBegan in it.meanings && it.after.step == step } + 1)

    /** [filter] with "spell" read as true: for a cast whose spell is no longer on the Stack (CR 601.2a). */
    private fun castAsSpell(filter: ObjectFilter): ObjectFilter = when (filter) {
        is ObjectFilter.Category -> if (filter.category == arcanum.api.ObjectCategory.Spell) ObjectFilter.Any else filter
        is ObjectFilter.And -> ObjectFilter.And(filter.all.map { castAsSpell(it) })
        is ObjectFilter.Or -> ObjectFilter.Or(filter.any.map { castAsSpell(it) })
        else -> filter
    }

    /** The objects [item], a spell or ability just put on the Stack, targets, of those [filter] says the event is about ("a spell that targets a
     * creature you control": not its other targets); null for none. */
    private fun targetedBy(e: Evaluator, filter: ObjectFilter?, item: arcanum.engine.state.StackItem?): RoleObjects? {
        val about = ((filter as? ObjectFilter.And)?.all ?: listOf(filter)).mapNotNull { (it as? ObjectFilter.Targets)?.objects }.map { e.objects(it).toSet() }
        return item?.targets?.values.orEmpty().flatten().mapNotNull { (it as? TargetRef.Object)?.id }.distinct().filter { id -> about.all { id in it } }
            .takeIf { it.isNotEmpty() }?.let { RoleObjects(EventRole.Targeted, it) }
    }

    fun instances(e: Evaluator, pattern: EventPattern, change: Change, proposed: Boolean = false, door: Int? = null, history: Boolean = false): List<TriggerEvent> =
        // snc: counters put on several objects at once (one event, CR 122.6): every part's occurrences (CR 603.2c)
        if (change is Change.Simultaneous) change.parts.flatMap { instances(e, pattern, it, proposed, door, history) }
        else partInstances(e, pattern, change, proposed, door, history).let { if (history) it else withControllers(e, pattern, it) }

    // m12 sweep
    /** [events] of [pattern], each with who controls the object the pattern names by its controller now, as it happens ([TriggerEvent.controllers], CR 603.2). */
    private fun withControllers(e: Evaluator, pattern: EventPattern, events: List<TriggerEvent>): List<TriggerEvent> {
        val role = (if (events.isEmpty()) null else pattern.controllerNamed) ?: return events
        val controller = arcanum.api.Players.ControllerOf(arcanum.api.Objects.EventObject(role))
        return events.map { it.copy(controllers = e.with(e.ctx.copy(event = it)).players(controller)) }
    }

    /** cr 28: [e] reading the source of [d], damage of the [history], as it was when it dealt it, its controller then too (CR 702.173a, 702.76a,
     * 608.2h): not as it has become since. */
    private fun sourceThen(e: Evaluator, d: arcanum.engine.change.DamageDealt, history: Boolean): Evaluator {
        val seen = d.sourceSeen?.takeIf { history } ?: return e
        val then = seen.characteristics?.let { CharacteristicsThenBoard(e.board, d.source, it) } ?: e.board
        return Evaluator(seen.controller?.let { ControllerThenBoard(then, d.source, it) } ?: then, e.ctx)
    }

    // cr 52
    /** [e] reading the objects of an event of the past as they were then ([seen]), whatever they have become since (CR 608.2i). */
    private fun then(e: Evaluator, seen: List<arcanum.engine.change.SeenThen>): Evaluator = if (seen.isEmpty()) e else
        Evaluator(seen.fold(e.board) { board, s ->
            val was = s.characteristics?.let { CharacteristicsThenBoard(board, s.id, it) } ?: board
            s.controller?.let { ControllerThenBoard(was, s.id, it) } ?: was
        }, e.ctx)

    /** The attackers declared by [c], a declaration of the turn's past, and what they attacked as they were as they became attacking creatures: recorded
     * after it and what triggered on it ([arcanum.engine.change.GameEvent.AttackedWithPower]); none while that hasn't been, and they are what they were. */
    private fun declaredThen(e: Evaluator, c: Change.Combat): List<arcanum.engine.change.GameEvent.AttackedWithPower> {
        val log = e.board.state.log
        val at = log.indexOfLast { it.change === c }.takeIf { it >= 0 } ?: log.indexOfLast { it.change == c }
        if (at < 0) return emptyList()
        // cr 94: an attacker's own attack trigger is logged between them (CR 603.2)
        return (at + 1 until log.size).asSequence().map { log[it].change }.takeWhile { it !is Change.Combat }
            .mapNotNull { (it as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.AttackedWithPower }.toList()
    }

    /** Whether what [filter] says of an object can't have changed since an event of the past: any object, or that very one. */
    private fun timeless(filter: ObjectFilter?): Boolean = filter == null || filter == ObjectFilter.Any || filter is ObjectFilter.Is

    private fun partInstances(e: Evaluator, pattern: EventPattern, change: Change, proposed: Boolean, door: Int?, history: Boolean): List<TriggerEvent> = when (pattern) {
        is EventPattern.ZoneChange -> {
            // tmt backfill: an object that left its zone is tested as it last existed, its controller too (CR 603.10a,
            // 608.2h), whichever board asks: "if a permanent left the battlefield under your control this turn" in a
            // static ability's condition
            val back = Evaluator(LastKnownBoard(e.board), e.ctx)
            // reaudit2 fixes 05: an object leaving the battlefield is tested against the battlefield as it was just before the event,
            // with the others that left it at the same time (CR 603.10a)
            val left = if (proposed || history) emptyList() else moves(change).filter { it.from == Zone.Battlefield }.map { it.before.id }
            // cr 20
            val cardWise = !proposed && eachCard(pattern)
            moves(change).flatMap { if (proposed || it.parts.isEmpty()) listOf(it) else if (cardWise) components(it) else listOf(permanentLeft(it)) }.filter { m ->
                // mkm fix: an event of the history is about the object as it was then: one that entered and is still there is
                // read as it entered (CR 603.4, 708.2a: a creature that entered face down and was turned face up later still
                // entered face down)
                // reaudit cr 07, CR 700.11: or the card as it was put there ("a permanent card put into your graveyard")
                // cr 46: so is what is put into a graveyard or exile "from anywhere" (CR 603.6c, 603.10): the card there, not the permanent it was
                val put = !proposed && fromAnywhere(pattern)
                val tested = if (pattern.asPut || put || cardWise && m.before.merged) m.after.id else if (leavesGraveyard(pattern)) m.before.id else tested(m, pattern.from, proposed)
                // cr 46: with what it was then ([Entered]), whatever it has become since
                val asOf = if (history && tested == m.after.id && m.to == Zone.Battlefield) (m.entered ?: Entered.printed(m.after).also { e.board.readingEntered() }).let { was ->
                    Evaluator(if (was == null) back.board else CharacteristicsThenBoard(back.board, tested, was), back.ctx.copy(asOf = m.after)) }
                    else if (left.isNotEmpty() && m.from == Zone.Battlefield) back.with(back.ctx.copy(lookedBack = left)) else back
                // vcube chunk 04: a card moved within its library (scry, "put that card on the bottom") changes no zone (CR 400.7, 401.2); vcube
                // sweep: nor does a card in exile that is exiled (CR 400.8)
                (m.from != m.to || m.from != Zone.Library && m.from != Zone.Exile) &&
                    (pattern.from == null || m.from == pattern.from) && (pattern.to == null || m.to == pattern.to) &&
                    (pattern.notTo == null || m.to != pattern.notTo) &&
                    (pattern.notFrom == null || m.from != pattern.notFrom) &&
                    (!pattern.resolving || Meaning.Resolved in m.meanings) &&
                    // lci: moved to pay that keyword's cost (CR 702.167a)
                    (pattern.forCost == null || m.meanings.any { it is Meaning.PaidFor && it.keyword == pattern.forCost }) &&
                    // hou chunk 06: "and it wasn't cycled": not the discard paying a cycling cost (CR 702.29c, 702.29f)
                    (!pattern.notCycled || Meaning.Cycled !in m.meanings) &&
                    (asOf.matches(pattern.objects, tested) ||
                    cardWise && m.before.merged && pattern.from == Zone.Battlefield && !history && back.board.state.obj(tested) == null && componentMatches(back, pattern.objects, m) ||
                    // ltr chunk 08: a named object ("When you play a card this way") is the object that moved, before it moved (CR 400.7)
                    (pattern.objects is ObjectFilter.Is && !proposed && back.matches(pattern.objects, m.before.id)) ||
                    // rvr: a card leaving the library is a new object where it went, and a move out of a hidden zone doesn't look back
                    // ("when this card is put into your graveyard from your library": the card in the graveyard, CR 400.7, 603.10)
                    (pattern.objects is ObjectFilter.Is && !proposed && m.from == Zone.Library && back.matches(pattern.objects, m.after.id)))
            }.map { moveEvent(e, it, proposed, pattern.from, EventRole.After.takeIf { _ -> pattern.asPut || !proposed && fromAnywhere(pattern) || cardWise && it.before.merged }) }
        }
        is EventPattern.Cast -> if (isCast(change)) {
            val item = (change as Change.StackItemAdded).item
            // otj: as it was cast, also for a cast this turn whose spell has left the Stack ("if you haven't cast a spell from your hand
            // this turn", CR 601.2a)
            val from = e.castFrom(item.id)
            // fra backfill: an earlier cast this turn, counted for "your first … spell each turn" once that spell has
            // left the Stack, was a spell as it was cast (CR 601.2a)
            val spell = if (e.board.state.stackItems.containsKey(item.id)) pattern.spell else castAsSpell(pattern.spell)
            // dmu fixes: and the objects it targeted as it was cast, read later as last known if they have left (CR 601.2c, 608.2h)
            // ogw sweep: only those the event is about ("a spell that targets a creature you control": not the other targets it has)
            // vow chunk 01: a named object ("you play a card exiled with this creature") is the card that was cast, before it moved to the
            // Stack (CR 400.7)
            val before = (item.id as? ObjectId.Card)?.takeIf { pattern.spell is ObjectFilter.Is && it.zoneChanges > 0 }?.let { ObjectId.Card(it.card, it.zoneChanges - 1) }
            if ((e.matches(spell, item.id) || before != null && e.matches(pattern.spell, before)) && e.matches(pattern.by, item.controller) &&
                (pattern.from == null || from == pattern.from))
                listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(item.id))) +
                    listOfNotNull(targetedBy(e, pattern.spell, item)), listOf(item.controller))) else emptyList()
        } else emptyList()
        is EventPattern.Activate -> ((change as? Change.Happened)?.event as? GameEvent.Activated)?.let { a ->
            // fra: only loyalty abilities, and only those whose cost removed enough loyalty counters (CR 606.4)
            val kindMatches = when (pattern.kind) {
                null -> true
                arcanum.api.AbilityKind.Loyalty -> a.loyalty != null
                arcanum.api.AbilityKind.Mana -> a.manaAbility
                else -> true
            } && (pattern.removedLoyaltyAtLeast == null || (a.loyalty ?: 0) <= -pattern.removedLoyaltyAtLeast!!)
            // dft: only abilities with the label ("an exhaust ability", CR 702.177a)
            val labelMatches = pattern.label == null || pattern.label == a.label
            // otj: "an ability that targets a creature or player": the ability on the Stack, its targets chosen (CR 602.2b)
            val abilityMatches = pattern.ability?.let { f -> a.item?.let { e.matches(f, it) } == true } ?: true
            if (kindMatches && labelMatches && abilityMatches && (pattern.manaAbilities || !a.manaAbility) && e.matches(pattern.source, a.source) && e.matches(pattern.by, a.player))
                // gtc backfill: the activated ability is the event's object ("copy that ability", like the spell of a cast
                // event); its source is the source (CR 113.7)
                // vcube sweep: and the objects it targeted as it was activated, those the event is about, as for a spell cast (CR 602.2b, 608.2h)
                listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(a.item ?: a.source)), RoleObjects(EventRole.Source, listOf(a.source))) +
                    listOfNotNull(targetedBy(e, pattern.ability, a.item?.let { e.board.state.stackItems[it] })),
                    listOf(a.player))) else null
        }.orEmpty()
        is EventPattern.Damage -> (change as? Change.Damage)?.dealt.orEmpty().filter { d ->
            // ltr chunk 07: "is dealt excess damage" (CR 120.4a): only the part over lethal, its amount the excess
            (!pattern.excess || d.excess > 0) && (pattern.combat == null || pattern.combat == d.combat) &&
                sourceThen(e, d, history).matches(pattern.source, d.source) &&
                recipient(if (history) then(e, listOfNotNull(d.recipientSeen)) else e, pattern.to, d.recipient)
        }.let { parts ->
            // rvr fixes: one occurrence per source and recipient, per recipient ("is dealt damage") or per source ("deals damage"),
            // as the wording says (CR 603.2c); a group's amount is its total
            when (pattern.per) {
                arcanum.api.DamageOccurrence.SourceAndRecipient -> parts.map { listOf(it) }
                arcanum.api.DamageOccurrence.Recipient -> parts.groupBy { it.recipient }.values.toList()
                arcanum.api.DamageOccurrence.Source -> parts.groupBy { it.source }.values.toList()
            }
        }.map { group ->
            val recipients = group.map { it.recipient }.distinct()
            TriggerEvent(
                objects = listOf(RoleObjects(EventRole.Source, group.map { it.source }.distinct())) +
                    recipients.filterIsInstance<TargetRef.Object>().map { it.id }.takeIf { it.isNotEmpty() }
                        ?.let { listOf(RoleObjects(EventRole.Object, it)) }.orEmpty(),
                players = recipients.filterIsInstance<TargetRef.Player>().map { it.id },
                amount = group.sumSaturated { if (pattern.excess) it.excess else it.amount },
            )
        }
        // dom chunk 05: "a white instant or sorcery spell causes you to gain life": only the gains its resolution makes, by its effect or by
        // damage it deals with lifelink (CR 119.9, 702.15b)
        is EventPattern.GainLife -> if (!causedBy(e, change, pattern.causedBy)) emptyList() else life(e, change, pattern.players, Meaning.LifeGained)
        is EventPattern.LoseLife -> life(e, change, pattern.players, Meaning.LifeLost)
        is EventPattern.PayLife -> life(e, change, pattern.players, Meaning.LifePaid)
        // mid fixes: a life total reduced to the number or less (CR 614.1a); the proposed reduction is the whole event's (Actions.reduceLife)
        is EventPattern.LifeTotalReduced -> (change as? Change.Life)?.takeIf { it.after < it.before && it.after <= pattern.toAtMost }
            ?.let { life(e, it, pattern.players, Meaning.LifeLost) }.orEmpty()
        is EventPattern.Draw -> moves(change).filter { Meaning.Drew in it.meanings && e.matches(pattern.players, it.before.owner) &&
                (pattern.exceptFirstIn?.let { step -> !firstDrawIn(e.board.state, step, it.before.owner, it.before.id) } ?: true) }
            // iko: only a draw that spell or ability caused (CR 614.1a), which is the event's source
            .filter { causedBy(e, change, pattern.causedBy) }
            .map { m -> TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(m.after.id))) +
                listOfNotNull((change as? Change.ZoneChange)?.by?.item?.let { RoleObjects(EventRole.Source, listOf(it)) }), listOf(m.before.owner)) }
        is EventPattern.Discard -> moves(change).filter {
            Meaning.Discarded in it.meanings && e.matches(pattern.players, it.before.owner) && e.matches(pattern.cards, it.before.id) &&
                (pattern.to == null || pattern.to == it.to)
        }.filter { causedBy(e, change, pattern.causedBy) }.map { m ->
            // m20 sweep: the spell or ability that caused the discard is the event's source ("that player" of "when a spell or ability an
            // opponent controls causes you to discard this card": its controller, CR 115.10, 608.2h)
            val event = moveEvent(e, m, proposed, Zone.Hand, EventRole.Before)
            event.copy(objects = event.objects + listOfNotNull((change as? Change.ZoneChange)?.by?.item?.let { RoleObjects(EventRole.Source, listOf(it)) }))
        }
        // mkm chunk 14: the object is gone, so it is tested as it last existed, its controller too (CR 608.2h, 603.10a): "if you've
        // sacrificed an artifact this turn" in a static ability's condition
        // emn: "while casting a spell with emerge": the spell its controller was casting as they sacrificed it (CR 601.2)
        is EventPattern.Sacrifice -> moves(change).filter { Meaning.Sacrificed in it.meanings && Evaluator(LastKnownBoard(e.board), e.ctx).matches(pattern.objects, it.before.id) }
            .filter { m -> pattern.whileCasting == null || m.meanings.any { it is Meaning.WhileCasting && Evaluator(LastKnownBoard(e.board), e.ctx).matches(pattern.whileCasting!!, it.spell) } }
            .map { m -> moveEvent(e, m, proposed, Zone.Battlefield, EventRole.Before) }
        // mh2: a creature sacrificed as an exploit ability of an object matching [exploiter] resolves (CR 702.110b)
        is EventPattern.Exploits -> (change as? Change.ZoneChange)?.takeIf { c -> exploitedBy(e, c, pattern.exploiter, history) }?.let { c ->
            moves(c).filter { Meaning.Sacrificed in it.meanings && (pattern.exploited == null ||
                Evaluator(LastKnownBoard(e.board), e.ctx).matches(pattern.exploited!!, it.before.id)) }.map { m ->
                val event = moveEvent(e, m, proposed, Zone.Battlefield, EventRole.Before)
                event.copy(objects = event.objects + RoleObjects(EventRole.Source, listOfNotNull(c.by?.source)))
            }
        }.orEmpty()
        is EventPattern.Destroyed -> moves(change).filter { Meaning.Destroyed in it.meanings && Evaluator(LastKnownBoard(e.board), e.ctx).matches(pattern.objects, it.before.id) &&
            causedBy(e, change, pattern.causedBy) }
            .map { m -> moveEvent(e, m, proposed, Zone.Battlefield, EventRole.Before) }
        // aer chunk 02: a countered spell or ability leaves the Stack once (its card's move to a graveyard is a second change of the same event,
        // which would trigger again); by a spell or ability matching causedBy (CR 701.6a)
        is EventPattern.Countered -> (change as? Change.StackItemRemoved)?.takeIf { Meaning.Countered in it.meanings && e.matches(pattern.objects, it.item.id) &&
            causedBy(e, change, pattern.causedBy) }
            // m12 sweep: what countered it is the event's source where its controller is named ("a spell or ability an opponent controls counters ...")
            ?.let { c -> listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(c.item.id))) +
                listOfNotNull(c.by?.item?.takeIf { pattern.controllerNamed == EventRole.Source }?.let { RoleObjects(EventRole.Source, listOf(it)) }),
                listOf(e.controllerOf(c.item.id) ?: c.item.controller))) }.orEmpty()
        // vow chunk 01: a named object ("a card exiled with this creature") is the card before it moved (CR 400.7)
        is EventPattern.PlayLand -> moves(change).filter { Meaning.PlayedLand in it.meanings &&
            (e.matches(pattern.lands, it.after.id) || pattern.lands is ObjectFilter.Is && e.matches(pattern.lands, it.before.id)) &&
            e.matches(pattern.players, it.after.controller ?: it.after.owner) &&
            // spm: "play a land from exile", "from anywhere other than your hand"
            (pattern.from == null || it.from == pattern.from) && (pattern.notFrom == null || it.from != pattern.notFrom) }
            .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.after.id))), listOf(it.after.controller ?: it.after.owner)) }
        is EventPattern.CountersPut -> (if (causedBy(e, change, pattern.causedBy) && reaches(change, pattern.reaching) && (!pattern.byEffect || byEffect(change)))
            counters(e, change, pattern.objects, pattern.kind, put = true, last = false) else emptyList()) + enteredWithCounters(e, change, pattern)
        is EventPattern.CountersRemoved -> counters(e, change, pattern.objects, pattern.kind, put = false, last = pattern.last)
        is EventPattern.PlayerCountersPut -> (change as? Change.Counters)?.let { c ->
            val holder = c.holder as? TargetRef.Player ?: return@let null
            val delta = (c.after?.count ?: 0) - (c.before?.count ?: 0)
            if (delta > 0 && (pattern.kind == null || pattern.kind == c.kind) && e.matches(pattern.players, holder.id) && causedBy(e, change, pattern.causedBy))
                listOf(TriggerEvent(players = listOf(holder.id), amount = delta)) else null
        }.orEmpty()
        // mh3: counters paid or lost by a player ("you've paid or lost four or more {E} this turn", CR 107.14)
        is EventPattern.PlayerCountersRemoved -> (change as? Change.Counters)?.let { c ->
            val holder = c.holder as? TargetRef.Player ?: return@let null
            val delta = (c.before?.count ?: 0) - (c.after?.count ?: 0)
            if (delta > 0 && (pattern.kind == null || pattern.kind == c.kind) && e.matches(pattern.players, holder.id))
                listOf(TriggerEvent(players = listOf(holder.id), amount = delta)) else null
        }.orEmpty()
        // ogw fixes: "tap a land for {C}": the tap itself, as for any mana; whether it made some of that type is known once its ability has resolved ([Triggers.resolveManaTriggers])
        is EventPattern.Tap -> (change as? Change.Status)?.takeIf { it.flag == StatusFlag.Tapped && !it.before && it.after }?.let { c ->
            val tappedForMana = Meaning.ManaAdded in c.meanings
            // msh: tapped to pay a keyword's cost (CR 702.194a)
            val paid = c.meanings.firstOrNull { it is Meaning.PaidFor && it.keyword == pattern.forCost } as? Meaning.PaidFor
            val forCost = pattern.forCost == null || paid != null
            // dft: the Vehicle crewed or the Mount saddled is the event's source ("that Mount or Vehicle", CR 702.122b, 702.171c)
            // woe: tapped by a player's effect or cost ("Whenever you tap ...")
            val byOk = pattern.by == null || c.by?.let { e.matches(pattern.by!!, it.controller) } == true
            // rna: "if it isn't being declared as an attacker" (CR 508.1f)
            val declaredOk = pattern.declaredAsAttacker == null || pattern.declaredAsAttacker == (Meaning.DeclaredAsAttacker in c.meanings)
            if ((pattern.forMana == null && !forMana(pattern) || tappedForMana == forMana(pattern)) && forCost && byOk && declaredOk && e.matches(pattern.objects, c.id))
                listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(c.id))) + listOfNotNull(paid?.source?.let { RoleObjects(EventRole.Source, listOf(it)) }),
                    listOfNotNull(e.controllerOf(c.id)))) else null
        }.orEmpty()
        // ltr chunk 13: CR 715.2c
        is EventPattern.FinalChapterResolves -> ((change as? Change.Happened)?.event as? GameEvent.FinalChapterResolved)
            ?.takeIf { e.matches(pattern.sagas, it.saga) }?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.saga))), listOfNotNull(e.controllerOf(it.saga)))) }.orEmpty()
        // ltr chunk 12: a permanent phasing in (CR 702.26c)
        is EventPattern.PhaseIn -> (change as? Change.Status)?.takeIf { it.flag == StatusFlag.PhasedOut && it.before && !it.after }?.let { c ->
            if (e.matches(pattern.objects, c.id)) listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(c.id))), listOfNotNull(e.controllerOf(c.id)))) else null
        }.orEmpty()
        is EventPattern.Untap -> (change as? Change.Status)?.takeIf { it.flag == StatusFlag.Tapped && it.before && !it.after }?.let { c ->
            if (e.matches(pattern.objects, c.id)) listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(c.id))))) else null
        }.orEmpty()
        is EventPattern.Attack -> attacks(e, change, pattern, history)
        is EventPattern.Block -> blocks(e, change, pattern, history)
        is EventPattern.BecomesBlocked -> becomesBlocked(e, change, pattern)
        // CR 509.3g: when blockers are declared and the attacker has none (CR 509.1h)
        is EventPattern.AttacksUnblocked -> (change as? Change.Combat)?.takeIf { it.after?.blocksDecided == true && it.before?.blocksDecided != true }?.after
            ?.attackers.orEmpty().filter { !it.blocked && e.matches(pattern.attacker, it.id) &&
                // dgm: "attacks a player and isn't blocked"
                (pattern.target?.let { t -> recipient(e, t, it.target) } ?: true) }
            .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.id))), listOfNotNull(defendingPlayer(e, it.target))) }
        is EventPattern.BecomesTarget -> targeted(change).flatMap { (item, refs) ->
            refs.filterIsInstance<TargetRef.Object>().map { it.id }.distinct()
                .filter { e.matches(pattern.objects, it) && e.matches(pattern.by, item) }
                .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it)), RoleObjects(EventRole.Source, listOf(item)))) } +
                // msh: "a player or permanent becomes the target of …"
                (pattern.players?.let { players -> refs.filterIsInstance<TargetRef.Player>().map { it.id }.distinct()
                    .filter { e.matches(players, it) && e.matches(pattern.by, item) }
                    .map { TriggerEvent(listOf(RoleObjects(EventRole.Source, listOf(item))), listOf(it)) } }.orEmpty())
        }
        // msh, lci: conniving and exploring are only replaced here (CR 614.1a, see Effects); "whenever … explores" is KeywordActionDone
        is EventPattern.Connive, is EventPattern.Explore -> emptyList()
        is EventPattern.CreateToken -> (change as? Change.Created)?.takeIf { Meaning.TokenCreated in it.meanings }?.objects.orEmpty()
            .filter { e.matches(pattern.tokens, it.obj.id) }
            .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.obj.id))), listOfNotNull(it.obj.controller ?: it.obj.owner)) }
        // fin: control passing between players (CR 613.1b)
        is EventPattern.ControlChange -> ((change as? Change.Happened)?.event as? GameEvent.ControlChanged)?.takeIf { c ->
            (pattern.from == null || e.matches(pattern.from!!, c.from)) && (pattern.to == null || e.matches(pattern.to!!, c.to)) && e.matches(pattern.objects, c.id)
        }?.let { c -> listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(c.id))), listOf(c.to))) }.orEmpty()
        // fin: a player losing the game (CR 104.3)
        is EventPattern.LoseGame -> (change as? Change.Lost)?.takeIf { it.before == null && it.after != null && e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player))) }.orEmpty()
        // fin: a mill about to happen (replacements of it, CR 614.1a)
        is EventPattern.Mill -> ((change as? Change.Happened)?.event as? GameEvent.Milling)?.takeIf { e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player), amount = it.count)) }.orEmpty()
        is EventPattern.Transform -> (change as? Change.Face)?.takeIf { Meaning.Transformed in it.meanings && e.matches(pattern.objects, it.id) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.id))))) }.orEmpty()
        is EventPattern.TurnedFaceUp -> (change as? Change.Status)?.takeIf {
            // jou fixes: a permanent (CR 708.8): not a card in a hand drawn face down (CR 121.8); cr 94, CR 109.2: nor one in exile (played from there, or
            // "Turn the exiled card face up")
            it.flag == StatusFlag.FaceDown && it.before && !it.after &&
                (e.board.state.obj(it.id)?.zone ?: e.board.snapshot(it.id)?.zone).let { z -> z != Zone.Hand && z != Zone.Exile } && e.matches(wasFaceDown(pattern.objects), it.id)
        }?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.id))),
            // CR 702.37f, 702.168e: the X of the morph or disguise cost it was turned up for
            x = it.meanings.filterIsInstance<Meaning.CostX>().firstOrNull()?.x)) }.orEmpty()
        is EventPattern.Search -> ((change as? Change.Happened)?.event as? GameEvent.Searched)
            ?.takeIf { e.matches(pattern.players, it.player) && (!pattern.ownLibrary || it.library == it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player))) }.orEmpty()
        // war fixes: once for each card revealed (CR 701.20a); "this way": only a reveal this object's own ability made (CR 607.2h)
        is EventPattern.Reveal -> (change as? Change.Happened)?.takeIf { c -> !pattern.thisWay || c.by?.source != null && c.by.source == e.ctx.self }
            ?.let { c -> (c.event as? GameEvent.Revealed)?.takeIf { e.matches(pattern.players, it.player) } }
            ?.let { r -> r.ids.filter { e.matches(pattern.cards, it) }.map { id -> TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(id))), listOf(r.player)) } }
            .orEmpty()
        is EventPattern.StepBegins -> (change as? Change.Step)?.takeIf {
            Meaning.StepBegan in it.meanings && it.after.step == pattern.step && e.matches(pattern.whose, it.after.active)
        }?.let { listOf(TriggerEvent(players = listOf(it.after.active))) }.orEmpty()
        is EventPattern.StepEnds -> (change as? Change.Step)?.takeIf {
            it.before.step == pattern.step && (it.after.step != it.before.step || it.after.number != it.before.number) &&
                e.matches(pattern.whose, it.before.active)
        }?.let { listOf(TriggerEvent(players = listOf(it.before.active))) }.orEmpty()
        is EventPattern.Copy -> ((change as? Change.Happened)?.event as? GameEvent.Copied)
            ?.takeIf { e.matches(pattern.by, it.player) && e.matches(pattern.spell, it.copy) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.copy))), listOf(it.player))) }.orEmpty()
        // CR 701.22d, 701.25d
        // CR 700.13: casting a spell, activating an ability or putting a triggered ability on the Stack that targets an opponent, a
        // permanent, spell or ability an opponent controls, or a card in an opponent's graveyard ([Crimes.committed], decided as it
        // was put on the Stack: its targets may have left or changed control since)
        is EventPattern.CommitCrime -> (change as? Change.StackItemAdded)
            ?.takeIf { Meaning.Crime in it.meanings && e.matches(pattern.players, it.item.controller) }
            ?.let { listOf(TriggerEvent(players = listOf(it.item.controller))) }.orEmpty()
        // trk: CR 700.17: a player faces a dilemma when they choose one or more modes for a spell or ability as it is cast, activated or
        // put on the Stack (CR 601.2b, 602.2b, 603.3c); a copy's modes are copied, not chosen (CR 707.10), and a fused split spell's
        // halves aren't modes (CR 702.102d)
        is EventPattern.FaceDilemma -> (change as? Change.StackItemAdded)
            ?.takeIf { it.meanings.any { m -> m == Meaning.Cast || m == Meaning.Activated || m == Meaning.Triggered } }
            // the player who chose the modes faces it, the controller unless another player chose them (CR 700.2e)
            // cr 54: so are those of a fused spell's right half or of a card spliced onto the spell (CR 702.47b)
            ?.takeIf { c -> (c.item.modes.isNotEmpty() || arcanum.engine.casting.Targets.splicedModes(c.item) > 0) &&
                e.matches(pattern.players, c.item.modesChooser ?: c.item.controller) }
            ?.let { listOf(TriggerEvent(players = listOf(it.item.modesChooser ?: it.item.controller))) }.orEmpty()
        is EventPattern.Attach -> {
            fun attached(id: ObjectId, onto: TargetRef): TriggerEvent? {
                val to = (onto as? TargetRef.Object)?.id
                // vcube chunk 02: nor is a card in a graveyard an Aura enchants (CR 109.2)
                if (to != null && e.board.state.obj(to)?.let { it.zone != Zone.Battlefield } == true) return null
                // cr 21: a player isn't "a creature" or "a permanent" (a Curse put onto one)
                return if (e.matches(pattern.objects, id) && (if (to == null) pattern.to == ObjectFilter.Any else e.matches(pattern.to, to)))
                    TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(id))) + listOfNotNull(to?.let { RoleObjects(EventRole.To, listOf(it)) })) else null
            }
            (change as? Change.Attached)?.takeIf { it.after != null && it.after != it.before }?.let { c -> listOfNotNull(attached(c.id, c.after!!)) }
                // otj chunk 12r: an Aura or Equipment that enters attached to something becomes attached to it as it enters (CR 303.4a, 303.4f,
                // 603.2e)
                ?: moves(change).filter { it.to == Zone.Battlefield && it.after.attachedTo != null }.mapNotNull { attached(it.after.id, it.after.attachedTo!!) }
        }
        // cr 21: nor does what stops enchanting a player become unattached "from a creature" or "from a permanent"
        is EventPattern.Unattach -> unattached(e, change, pattern)
            .filter { pattern.from == ObjectFilter.Any || it.objects.any { o -> o.role == EventRole.From } }
        is EventPattern.RollDie -> ((change as? Change.Happened)?.event as? GameEvent.DieRolled)
            ?.takeIf { e.matches(pattern.players, it.player) }?.let { rolled ->
                val event = TriggerEvent(players = listOf(rolled.player), amount = rolled.results.sum(), rolls = rolled.results.map { r -> r + rolled.modifier })
                // afr: "When you roll a natural 20": once for each die whose natural result is that number (CR 706.2)
                if (pattern.natural == null) listOf(event) else List(rolled.results.count { r -> r == pattern.natural }) { event }
            }.orEmpty()
        is EventPattern.FlipCoin -> ((change as? Change.Happened)?.event as? GameEvent.CoinFlipped)
            // dom chunk 03: a flip that cares only about heads or tails is won by nobody (CR 705.2)
            ?.takeIf { e.matches(pattern.players, it.player) && (!pattern.won || (it.won && it.called)) /* mh2 */ }?.let { listOf(TriggerEvent(players = listOf(it.player))) }.orEmpty()
        // CR 702.29c: the card discarded to pay a cycling cost, seen as it was in the hand
        is EventPattern.Cycle -> moves(change).filter {
            Meaning.Cycled in it.meanings && e.matches(pattern.players, it.before.owner) &&
                (e.matches(pattern.cards, it.before.id) || e.matches(pattern.cards, it.after.id))
        }.map { m -> moveEvent(e, m, proposed, Zone.Hand, EventRole.Before).copy(x = m.meanings.filterIsInstance<Meaning.CostX>().firstOrNull()?.x) }
        // CR 702.122e: "becomes crewed" is a crew ability of it resolving; it is a crew ability as it was activated, even if the Vehicle
        // has since lost crew (CR 113.7a)
        is EventPattern.Crewed -> (change as? Change.StackItemRemoved)?.takeIf { Meaning.Resolved in it.meanings }?.item
            ?.takeIf { it.kind == arcanum.engine.state.StackItemKind.Activated }?.let { item ->
                val vehicle = item.source ?: return@let null
                if (item.keyword is arcanum.api.Keyword.Crew && e.matches(pattern.objects, vehicle))
                    listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(vehicle))), listOf(item.controller))) else null
            }.orEmpty()
        // CR 702.171b: it becomes saddled (the saddle ability resolving marks it)
        // CR 700.14: the mana a player spent to cast spells this turn reaches the amount with this payment
        is EventPattern.Expend -> ((change as? Change.Happened)?.event as? GameEvent.SpentOnSpells)
            ?.takeIf { it.before < pattern.amount && it.after >= pattern.amount && e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player), amount = pattern.amount)) }.orEmpty()
        // CR 732.1a: day becomes night, or night becomes day
        is EventPattern.DayNightChanges -> ((change as? Change.Happened)?.event as? GameEvent.DayNightChanged)
            ?.takeIf { pattern.toNight == null || pattern.toNight == it.night }?.let { listOf(TriggerEvent()) }.orEmpty()
        // blb: CR 702.174c, 701.61a, 717.2a
        // tla: CR 701.65b, 701.66b, 702.189b, 701.67c
        // tla: CR 603.2: a triggered ability of a matching source triggered on that source attacking
        is EventPattern.AbilityTriggers -> ((change as? Change.Happened)?.event as? GameEvent.AbilityTriggered)
            // stx chunk 08: a permanent entering caused it (CR 603.2)
            ?.takeIf { (it.attack && pattern.cause is EventPattern.Attack || it.entering && (pattern.cause as? EventPattern.ZoneChange)?.to == arcanum.api.Zone.Battlefield) &&
                e.matches(pattern.source, it.source) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.item)), RoleObjects(EventRole.Source, listOf(it.source))))) }.orEmpty()
        // CR 702.140d: a spell merged with a creature as a resolving mutating creature spell
        is EventPattern.Mutates -> ((change as? Change.Happened)?.event as? GameEvent.Mutated)
            ?.takeIf { e.matches(pattern.objects, it.permanent) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.permanent))))) }.orEmpty()
        // CR 702.154a, c: an attacker enlisted a creature; the creature enlisted is the other combatant
        is EventPattern.Enlists -> ((change as? Change.Happened)?.event as? GameEvent.Enlisted)
            ?.takeIf { e.matches(pattern.objects, it.attacker) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.attacker)), RoleObjects(EventRole.OtherCombatant, listOf(it.enlisted))))) }.orEmpty()
        // dtk chunk 07, CR 701.14a, 603.2c: each creature that fought, once
        is EventPattern.Fights -> ((change as? Change.Happened)?.event as? GameEvent.Fought)?.let { f ->
            listOf(f.first, f.second).distinct().filter { e.matches(pattern.objects, it) }.map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it)))) }
        }.orEmpty()
        // CR 701.54d: the Ring tempted a player; the creature chosen is the event's object
        is EventPattern.RingTempts -> ((change as? Change.Happened)?.event as? GameEvent.RingTempted)
            ?.takeIf { e.matches(pattern.players, it.player) && (!pattern.chosen || it.bearer != null) }
            ?.let { listOf(TriggerEvent(listOfNotNull(it.bearer?.let { b -> RoleObjects(EventRole.Object, listOf(b)) }), listOf(it.player))) }.orEmpty()
        // CR 309.7
        is EventPattern.CompletesDungeon -> ((change as? Change.Happened)?.event as? GameEvent.CompletedDungeon)
            ?.takeIf { e.matches(pattern.players, it.player) }?.let { listOf(TriggerEvent(players = listOf(it.player))) }.orEmpty()
        // vcube: CR 726.1, 726.3: also as the monarch leaves the game (726.4)
        is EventPattern.BecomesMonarch -> (change as? Change.PlayerStatusChanged)
            ?.takeIf { it.before == null && it.after == arcanum.engine.state.PlayerStatus.Designated(arcanum.api.Designation.Monarch) && e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player))) }.orEmpty()
        is EventPattern.BecomesLevel -> ((change as? Change.Happened)?.event as? GameEvent.BecameLevel)
            ?.takeIf { it.level == pattern.level && e.matches(pattern.objects, it.id) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.id))))) }.orEmpty()
        // CR 709.5h, i: given an unlocked designation; "this door" is the half the ability is printed on ([door])
        is EventPattern.Unlock -> ((change as? Change.Happened)?.event as? GameEvent.Unlocked)
            ?.takeIf { (!pattern.fully || it.fully) && (!pattern.thisDoor || door == null || it.door == door) && e.matches(pattern.objects, it.id) }
            ?.let { listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.id))), listOf(it.player))) }.orEmpty()
        // CR 701.62b: once the whole action is done
        is EventPattern.ManifestDread -> ((change as? Change.Happened)?.event as? GameEvent.ManifestedDread)
            ?.takeIf { e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(listOfNotNull(it.manifested?.let { m -> RoleObjects(EventRole.Object, listOf(m)) },
                RoleObjects(EventRole.Rest, it.rest)), listOf(it.player))) }.orEmpty()
        is EventPattern.KeywordActionDone -> keywordActionDone(e, change, pattern.action, pattern.players, pattern.objects, pattern.revealed)
        is EventPattern.GotMark -> gotMark(e, change, pattern.mark, pattern.objects)
        // CR 701.22a, d: once per scry that put one or more cards on the bottom
        is EventPattern.ScriedToBottom -> ((change as? Change.Happened)?.event as? GameEvent.ScriedToBottom)
            ?.takeIf { e.matches(pattern.players, it.player) }
            ?.let { listOf(TriggerEvent(players = listOf(it.player), amount = it.count)) }.orEmpty()
    }

    /** [action] done by a player matching [players], with objects matching [objects], those tested as they last existed if they have left
     * (CR 701.44c, 701.50b). */
    private fun keywordActionDone(e: Evaluator, change: Change, action: KeywordActionKind, players: PlayerFilter?, objects: ObjectFilter?,
                                  revealed: ObjectFilter?): List<TriggerEvent> {
        val done = ((change as? Change.Happened)?.event as? GameEvent.KeywordActionDone)?.takeIf { it.action == action } ?: return emptyList()
        if (players != null && !e.matches(players, done.player)) return emptyList()
        val back = Evaluator(LastKnownBoard(e.board), e.ctx)
        // lci: "explores a land card": the revealed card, where it went (CR 701.44a)
        if (revealed != null && done.revealed?.let { back.matches(revealed, it) } != true) return emptyList()
        val named = if (objects == null) done.objects else done.objects.filter { back.matches(objects, it) }
        if (objects != null && named.isEmpty()) return emptyList()
        return listOf(TriggerEvent(if (named.isEmpty()) emptyList() else listOf(RoleObjects(EventRole.Object, named)), listOf(done.player), done.amount))
    }

    /** An object matching [objects] that didn't have [mark] gains it: as a status it gets (every mark set on a permanent goes through
     * [arcanum.engine.action.Actions.tapStatus]), or with a move (a foretold card exiled, a Room half unlocked as it enters, CR 702.143c, 709.5d). */
    private fun gotMark(e: Evaluator, change: Change, mark: arcanum.api.ObjectMark, objects: ObjectFilter): List<TriggerEvent> = when (change) {
        is Change.Status -> if (change.flag == StatusFlag.Marked(mark) && !change.before && change.after && e.matches(objects, change.id))
            listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(change.id))), listOfNotNull(e.controllerOf(change.id)),
                x = change.meanings.filterIsInstance<Meaning.CostX>().firstOrNull()?.x)) else emptyList()
        is Change.ZoneChange -> change.moves.filter { mark in it.after.marks && mark !in it.before.marks && e.matches(objects, it.after.id) }
            .map { TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(it.after.id))), listOf(it.after.heldBy)) }
        else -> emptyList()
    }

    /** A spell's cast event (CR 601.2i): the Stack item of a cast spell put on the Stack, tagged [Meaning.Cast]. */
    // cr 68
    /** [filter] for a permanent turned face up: "face-down" says what it was as it was turned (CR 708.8). */
    private fun wasFaceDown(filter: ObjectFilter): ObjectFilter = when (filter) {
        ObjectFilter.HasStatus(arcanum.api.Status.FaceDown) -> ObjectFilter.Any
        is ObjectFilter.And -> ObjectFilter.And(filter.all.map(::wasFaceDown))
        is ObjectFilter.Or -> ObjectFilter.Or(filter.any.map(::wasFaceDown))
        is ObjectFilter.Not -> ObjectFilter.Not(wasFaceDown(filter.filter))
        else -> filter
    }

    fun isCast(change: Change): Boolean = change is Change.StackItemAdded && Meaning.Cast in change.meanings

    fun castObject(change: Change): ObjectId? = (change as? Change.StackItemAdded)?.item?.id

    /** Zone-change parts of [change]: moves, and tokens and emblems coming into existence (CR 111.1, 603.6a). */
    private fun moves(change: Change): List<Move> = when (change) {
        // reaudit cr 17, CR 603.6c, 702.26k: a phased-out permanent leaves only as a player leaves the game, and that isn't a zone change
        // to any ability
        is Change.ZoneChange -> if (change.moves.none(::phasedOutLeaving)) change.moves else change.moves.filterNot(::phasedOutLeaving)
        is Change.Created -> change.objects.filterNot { it.entersSilently }.map { p ->
            // A created token comes from nowhere; its "before" is itself, never matched as a leaving object.
            Move(p.obj.copy(zone = Zone.Outside), p.obj, -1, p.index, change.meanings + Meaning.Entered, countersBy = p.countersBy, entered = p.entered)
        }
        else -> emptyList()
    }

    // cr 57
    /** [change] as the second one-shot effect of an "until" sees it (CR 610.3): it is no ability that triggers, so what 702.26k and 603.6c say of those
     * doesn't hold for it: a phased-out permanent leaving the game with its owner has left the battlefield. */
    fun forUntil(change: Change): Change = if (change !is Change.ZoneChange || change.moves.none(::phasedOutLeaving)) change
        else change.copy(moves = change.moves.map { m -> if (phasedOutLeaving(m)) m.copy(before = m.before.copy(phasedOut = false)) else m })

    private fun phasedOutLeaving(m: Move): Boolean = m.from == Zone.Battlefield && m.before.phasedOut

    // cr 20
    /** Whether [pattern] is about a card being put into a zone, from anywhere (never a leaves-the-battlefield ability, CR 603.6c) or, cr 50, from the
     * battlefield, which each card of a merged or melded permanent is (CR 713.8, 713.8e, 731.3); one about a permanent leaving the battlefield ("dies")
     * happens once. cr 57: a card's own "When this card is put into a graveyard from anywhere" is about that one component of them. */
    fun eachCard(pattern: EventPattern.ZoneChange): Boolean = (pattern.from == null || pattern.from == Zone.Battlefield) && pattern.to != null && pattern.to != Zone.Battlefield &&
        (aCard(pattern.objects) || fromAnywhere(pattern) && itself(pattern.objects))

    private fun itself(filter: ObjectFilter): Boolean = filter == ObjectFilter.Is(arcanum.api.Objects.Self) || filter is ObjectFilter.And && filter.all.any(::itself)

    // cr 46
    /** Whether [pattern] is about something put into a graveyard or exile "from anywhere", which never looks back in time (CR 603.6c, 603.10); an
     * object put into a hand or library that all players could see does (CR 603.10a). */
    fun fromAnywhere(pattern: EventPattern.ZoneChange): Boolean = pattern.from == null && (pattern.to == Zone.Graveyard || pattern.to == Zone.Exile)

    // cr 50
    /** Whether component [card] of the merged permanent [m] moved is one [filter] ([aCard]) is about, seen from just before the event, where the card isn't
     * there yet: a card, and the rest as the permanent last was (CR 603.10a). */
    private fun componentMatches(back: Evaluator, filter: ObjectFilter, m: Move): Boolean {
        fun rest(f: ObjectFilter): ObjectFilter = when (f) {
            is ObjectFilter.Category -> if (f.category == arcanum.api.ObjectCategory.Card) ObjectFilter.Any else f
            is ObjectFilter.And -> ObjectFilter.And(f.all.map { rest(it) })
            is ObjectFilter.Or -> ObjectFilter.Or(f.any.map { rest(it) })
            else -> f
        }
        return !m.after.isToken && back.matches(rest(filter), m.before.id)
    }

    private fun aCard(filter: ObjectFilter): Boolean = when (filter) {
        is ObjectFilter.Category -> filter.category == arcanum.api.ObjectCategory.Card
        is ObjectFilter.And -> filter.all.any { aCard(it) }
        is ObjectFilter.Or -> filter.any.isNotEmpty() && filter.any.all { aCard(it) }
        else -> false
    }

    /** The merged permanent's move [m] as one move for each object it became. */
    fun components(m: Move): List<Move> = listOf(m.copy(parts = emptyList())) + m.parts.map { m.copy(after = it.obj, toIndex = it.index, parts = emptyList()) }

    /** The merged permanent's move [m] as the permanent's: with its components going to different zones (CR 731.3e), a token goes where its token
     * components do. */
    private fun permanentLeft(m: Move): Move = if (!m.before.isToken || m.after.isToken) m
        else m.parts.firstOrNull { it.obj.isToken }?.let { token ->
            m.copy(after = token.obj, toIndex = token.index, parts = m.parts.map { if (it === token) arcanum.engine.change.Placed(m.after, m.toIndex) else it }) } ?: m

    /** Leaving the battlefield and the other public-zone moves of CR 603.10a look back; entering looks at the new object. */
    /** The object a move pattern tests: as it was for leaving the battlefield and moves "from" a zone, but the permanent
     * as it entered for entering the battlefield, also "from your hand" (CR 603.6a, 603.10a). */
    private fun tested(m: Move, from: Zone?, proposed: Boolean): ObjectId =
        if (proposed || m.from == Zone.Battlefield || (from != null && m.to != Zone.Battlefield)) m.before.id else m.after.id

    /** cr 06, CR 603.10a: [pattern] is a card leaving a graveyard (wherever it goes), tested as it was there; not one entering the
     * battlefield from a graveyard (CR 603.6a). */
    fun leavesGraveyard(pattern: EventPattern): Boolean = pattern is EventPattern.ZoneChange && pattern.from == Zone.Graveyard && pattern.to != Zone.Battlefield

    private fun moveEvent(e: Evaluator, m: Move, proposed: Boolean, from: Zone?, objectRole: EventRole? = null): TriggerEvent {
        val tested = tested(m, from, proposed)
        // isd sweep: a permanent entering is the player's it enters under the control of (CR 110.2), who may not be the card's owner
        // or the controller it had in its previous zone; cr 48, CR 608.3a: nor the player who cast a spell another gained control of
        val player = (if (m.to == Zone.Battlefield) m.after.heldBy else null) ?: m.seen?.controller ?: m.before.controller ?: m.before.owner
        return TriggerEvent(
            objects = listOf(
                RoleObjects(EventRole.Object, listOf(when (objectRole) { EventRole.Before -> m.before.id; EventRole.After -> m.after.id; else -> tested })),
                RoleObjects(EventRole.Before, listOf(m.before.id)),
                // cr 04, CR 713.8c, 731.3c: a merged or melded permanent's other cards too
                RoleObjects(EventRole.After, listOf(m.after.id) + (if (m.from == Zone.Battlefield) m.parts.map { it.obj.id } else emptyList())),
            ) + listOfNotNull(
                // avr chunk 01, CR 303.4a, 608.2h: what an Aura or Equipment entered attached to, whatever it is attached to later
                (m.after.attachedTo as? TargetRef.Object)?.takeIf { m.to == Zone.Battlefield }?.let { RoleObjects(EventRole.To, listOf(it.id)) },
            ),
            players = listOf(player),
        )
    }

    /** Whether [pattern] is about tapping for mana, or for mana of a type (CR 106.12). */
    fun forMana(pattern: EventPattern.Tap): Boolean = pattern.forMana == true || pattern.producing != null || pattern.producingColor != null

    /** The types of mana (null: colorless) one of which a permanent has to produce to be tapped for mana as [pattern] says (CR 106.12a: "for {C}", dmr: "of the chosen color"); null: any mana. */
    fun producing(e: Evaluator, pattern: EventPattern.Tap): Set<arcanum.api.Color?>? =
        pattern.producing?.symbols?.map { (it as? arcanum.api.ManaSymbol.Colored)?.color }?.toSet() ?: pattern.producingColor?.let { e.colors(it).toSet() }

    private fun life(e: Evaluator, change: Change, players: PlayerFilter, meaning: Meaning): List<TriggerEvent> {
        val c = change as? Change.Life ?: return emptyList()
        if (meaning !in c.meanings || !e.matches(players, c.player)) return emptyList()
        return listOf(TriggerEvent(players = listOf(c.player), amount = kotlin.math.abs(c.after - c.before)))
    }

    private fun counters(e: Evaluator, change: Change, objects: ObjectFilter, kind: arcanum.api.CounterKind?, put: Boolean, last: Boolean): List<TriggerEvent> {
        val c = change as? Change.Counters ?: return emptyList()
        val holder = c.holder as? TargetRef.Object ?: return emptyList()
        val delta = (c.after?.count ?: 0) - (c.before?.count ?: 0)
        if ((put && delta <= 0) || (!put && delta >= 0)) return emptyList()
        if (kind != null && kind != c.kind) return emptyList()
        if (last && c.after != null) return emptyList()
        // the holder as it was as the counters changed: its controller then (CR 608.2h), as it last existed if it has left since
        val then = c.controller?.let { Evaluator(ControllerThenBoard(LastKnownBoard(e.board), holder.id, it), e.ctx) } ?: e
        if (!then.matches(objects, holder.id)) return emptyList()
        return listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(holder.id))), listOfNotNull(c.controller ?: e.controllerOf(holder.id)),
            kotlin.math.abs(delta), counterKinds = listOf(c.kind)))
    }

    /**
     * ltr: CR 122.6, 122.6a: counters a permanent is given as it enters (a move onto the battlefield, a token created with counters) are
     * counters put on it, one event per kind, by its controller unless the effect names who puts them; "enters with" is itself an effect
     * (CR 614.1c). A [EventPattern.CountersPut.causedBy] naming the player who puts them tests that controller; one naming a spell or
     * ability tests what moved the permanent.
     */
    private fun enteredWithCounters(e: Evaluator, change: Change, pattern: EventPattern.CountersPut): List<TriggerEvent> =
        moves(change).filter { it.after.zone == Zone.Battlefield && it.before.zone != Zone.Battlefield && it.after.counters.isNotEmpty() }.flatMap { m ->
            val controller = m.after.heldBy
            // cr 44: how many of a kind the players that filter names put: the controller all but what an effect had others put
            val putters = (pattern.causedBy as? arcanum.api.ObjectFilter.ControlledBy)?.players
            fun put(kind: arcanum.api.CounterKind, count: Int): Int {
                if (putters == null) return count
                val others = m.countersBy.filter { it.kind == kind }
                return (if (e.matches(putters, controller)) count - others.sumOf { it.count } else 0) + others.filter { e.matches(putters, it.player) }.sumOf { it.count }
            }
            if (putters == null && pattern.causedBy != null && !causedBy(e, change, pattern.causedBy) || !e.matches(pattern.objects, m.after.id)) return@flatMap emptyList()
            m.after.counters.filter { it.count > 0 && (pattern.kind == null || pattern.kind == it.kind) && (pattern.reaching == null || it.count >= pattern.reaching!!) }
                .map { it.kind to put(it.kind, it.count) }.filter { (_, n) -> n > 0 }
                .map { (kind, n) -> TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(m.after.id))), listOf(controller), n, counterKinds = listOf(kind)) }
        }

    /** msh: whether the counters put make the count reach [reaching] ("the fourth plan counter is put"): fewer before, at least that
     * many after. */
    private fun reaches(change: Change, reaching: Int?): Boolean {
        if (reaching == null) return true
        val c = change as? Change.Counters ?: return false
        return (c.before?.count ?: 0) < reaching && (c.after?.count ?: 0) >= reaching
    }

    /** blb: whether counters were put by an effect of a spell or ability matching [filter] (its Stack item; "you put": one
     * you control). Counters with no cause (a cost, a rule) match no filter. */
    /** mh2: [change] is made by an exploit triggered ability (CR 702.110a) whose source matches [exploiter]. mh1 chunk 05: in [history]
     * ("if it exploited that creature" after the exploit ability resolved) the ability is read from the log as it was put on the Stack. */
    private fun exploitedBy(e: Evaluator, change: Change.ZoneChange, exploiter: arcanum.api.ObjectFilter, history: Boolean): Boolean {
        val by = change.by ?: return false
        val item = by.item ?: return false
        val stackItem = e.board.state.stackItems[item]
            ?: (if (history) e.board.state.log.lastOrNull { (it.change as? Change.StackItemAdded)?.item?.id == item }?.let { (it.change as Change.StackItemAdded).item } else null)
            ?: return false
        if (!e.matchesAbility(arcanum.api.ObjectFilter.AbilityOf(kind = arcanum.api.AbilityKind.Triggered, keyword = arcanum.api.Keyword.Exploit), stackItem)) return false
        val source = by.source ?: return false
        return e.matches(exploiter, source) || e.board.state.obj(source) == null && exploiter == arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self) && source == e.ctx.self
    }

    /** fdn: counters put by an effect: not paid as a cost (CR 118.3) and not by a turn-based action, which has no source (CR 715.3b). */
    private fun byEffect(change: Change): Boolean =
        change is Change.Counters && arcanum.engine.change.Meaning.Paid !in change.meanings && change.by?.source != null

    private fun causedBy(e: Evaluator, change: Change, filter: arcanum.api.ObjectFilter?): Boolean {
        // rtr chunk 06: also a move's cause (a discard caused by a spell or ability)
        // dom chunk 05: also a gain of life's cause
        // aer chunk 02: also what countered a spell or ability
        val by = when (change) {
            is Change.Counters -> change.by; is Change.ZoneChange -> change.by; is Change.Life -> change.by; is Change.StackItemRemoved -> change.by; else -> null
        }
        // cr 08: "if you would put counters" is about the player who puts them, not the controller of the effect: the player a permanent enters
        // under for the counters it enters with (CR 122.6a)
        if (by != null && change is Change.Counters && filter is arcanum.api.ObjectFilter.ControlledBy) return e.matches(filter.players, by.controller)
        return causedBy(e, by, filter)
    }

    /** Whether the spell or ability [by] names, or its controller, matches [filter] (null: any cause; no cause: none), as it is or as it last
     * existed; reaudit cr 07: also for a draw from an empty library, which has no event to name it (CR 614.11). */
    fun causedBy(e: Evaluator, by: arcanum.engine.change.CausedBy?, filter: arcanum.api.ObjectFilter?): Boolean {
        if (filter == null) return true
        by ?: return false
        by.item?.let { item -> if (e.board.state.stackItems[item] != null || e.board.state.obj(item) != null) return e.matches(filter, item) }
        return filter is arcanum.api.ObjectFilter.ControlledBy && e.matches(filter.players, by.controller)
    }

    private fun recipient(e: Evaluator, filter: RecipientFilter, ref: TargetRef): Boolean = when (ref) {
        is TargetRef.Object -> if (filter.objects == null) filter.players == null else e.matches(filter.objects!!, ref.id)
        is TargetRef.Player -> if (filter.players == null) filter.objects == null else e.matches(filter.players!!, ref.id)
    }

    /** The defending player of an attack on [target] (CR 506.2, 310.9d): a battle's protector, a planeswalker's controller. */
    private fun defendingPlayer(e: Evaluator, target: TargetRef): PlayerId? =
        arcanum.engine.combat.Battles.defender(e.board.state, e.board, target)

    private fun attacks(now: Evaluator, change: Change, pattern: EventPattern.Attack, history: Boolean): List<TriggerEvent> {
        val c = change as? Change.Combat ?: return emptyList()
        if (Meaning.AttackersDeclared !in c.meanings) return emptyList()
        // cr 52, CR 508.6, 608.2i: an attack earlier in the turn is one of what attacked as it was declared, its controller the attacking player
        val recorded by lazy { declaredThen(now, c) }
        val e = if (!history || timeless(pattern.attacker) && timeless(pattern.others)) now else then(now, recorded.mapNotNull { it.seen })
        val before = c.before?.attackers.orEmpty().map { it.id }.toSet()
        val declared = c.after?.attackers.orEmpty().filter { it.id !in before }
        // CR 506.5: "attacks alone": the only creature declared as an attacker; reaudit cr 01: CR 506.6: "attacks a player alone": no other
        // creature is declared attacking that player, whatever else attacks
        val aPlayerAlone = pattern.alone && pattern.target?.let { it.players != null && it.objects == null } == true
        if (pattern.alone && !aPlayerAlone && declared.size != 1) return emptyList()
        fun alone(a: arcanum.engine.state.Attacker) = !aPlayerAlone || (a.target is TargetRef.Player && declared.none { it.id != a.id && it.target == a.target })
        // gtc chunk 01: battalion, "this creature and at least two other creatures attack": declared together (CR 508.1a)
        if (declared.size < 1 + pattern.withOthers) return emptyList()
        // mom: "at least one other creature token": the others counted must match too
        fun withOthers(a: arcanum.engine.state.Attacker) = pattern.others == null ||
            declared.count { it.id != a.id && e.matches(pattern.others!!, it.id) } >= pattern.withOthers
        // cr 52: and what it attacked was controlled by whoever controlled it then
        fun attacked(a: arcanum.engine.state.Attacker): Boolean {
            val target = pattern.target ?: return true
            val controller = a.targetController.takeIf { history } ?: return recipient(e, target, a.target)
            // cr 94, CR 802.3: and was what it was then: a planeswalker that is none any more was attacked as one
            recorded.firstOrNull { it.attacker == a.id }?.target?.let { return recipient(then(e, listOf(it)), target, a.target) }
            return recipient(Evaluator(ControllerThenBoard(e.board, (a.target as TargetRef.Object).id, controller), e.ctx), target, a.target)
        }
        return declared.filter { a -> e.matches(pattern.attacker, a.id) && attacked(a) && withOthers(a) && alone(a) }
            .map { a ->
                TriggerEvent(
                    objects = listOf(RoleObjects(EventRole.Object, listOf(a.id))) +
                        listOfNotNull((a.target as? TargetRef.Object)?.let { RoleObjects(EventRole.Defender, listOf(it.id)) }),
                    players = listOfNotNull(a.defender.takeIf { history } ?: defendingPlayer(e, a.target)),
                )
            }
    }

    private fun blocks(now: Evaluator, change: Change, pattern: EventPattern.Block, history: Boolean): List<TriggerEvent> {
        val c = change as? Change.Combat ?: return emptyList()
        if (Meaning.BlockersDeclared !in c.meanings) return emptyList()
        // cr 52, CR 608.2i: "was blocked by a legendary creature this turn": one that was legendary then
        val e = if (!history || timeless(pattern.blocker) && timeless(pattern.attacker)) now else then(now, c.seen)
        val before = c.before?.blockers.orEmpty().map { it.id }.toSet()
        return c.after?.blockers.orEmpty().filter { it.id !in before && e.matches(pattern.blocker, it.id) }.flatMap { b ->
            val attackers = b.attackers.filter { e.matches(pattern.attacker, it) }
            when {
                // CR 509.3a: "whenever ~ blocks" also when what it was chosen to block left combat as the costs to block were paid (CR 509.1f, g)
                b.attackers.isEmpty() && !pattern.perAttacker && pattern.attacker == ObjectFilter.Any ->
                    listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(b.id)))))
                attackers.isEmpty() -> emptyList()
                pattern.perAttacker -> attackers.map { a ->
                    TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(b.id)), RoleObjects(EventRole.OtherCombatant, listOf(a))))
                }
                else -> listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(b.id)), RoleObjects(EventRole.OtherCombatant, attackers))))
            }
        }
    }

    private fun becomesBlocked(e: Evaluator, change: Change, pattern: EventPattern.BecomesBlocked): List<TriggerEvent> {
        // CR 509.3c: an attacker that was unblocked (or not yet either) and is blocked after the change
        val c = change as? Change.Combat ?: return emptyList()
        val wasBlocked = c.before?.attackers.orEmpty().filter { it.blocked }.map { it.id }.toSet()
        // CR 509.3d: "becomes blocked by a creature" triggers for each creature blocking it as it becomes blocked, and for each creature
        // newly blocking it after that (one put onto the battlefield blocking it, CR 509.4)
        if (pattern.perBlocker) return c.after?.attackers.orEmpty().filter { it.blocked && e.matches(pattern.attacker, it.id) }.flatMap { a ->
            val before = if (a.id !in wasBlocked) emptySet() else c.before?.blockers.orEmpty().filter { a.id in it.attackers }.map { it.id }.toSet()
            c.after?.blockers.orEmpty().filter { a.id in it.attackers && it.id !in before && e.matches(pattern.blocker, it.id) }.map { b ->
                TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(a.id)), RoleObjects(EventRole.OtherCombatant, listOf(b.id))))
            }
        }
        // CR 509.3e: "becomes blocked by one or more colorless creatures" triggers once, when the first such creature blocks it: also one put
        // onto the battlefield blocking an attacker that other creatures blocked already
        // bfz sweep, CR 509.1h, 802.4: with several defending players an attacker becomes blocked only once the last of them has declared, so blockers
        // another player declared before that don't make it already blocked by them
        val alreadySo = if (pattern.blocker == ObjectFilter.Any) wasBlocked else c.before?.blockers.orEmpty().filter { e.matches(pattern.blocker, it.id) }
            .flatMap { it.attackers }.filter { it in wasBlocked }.toSet()
        return c.after?.attackers.orEmpty().filter { it.blocked && it.id !in alreadySo && e.matches(pattern.attacker, it.id) }.flatMap { a ->
            val blockers = c.after?.blockers.orEmpty().filter { a.id in it.attackers && e.matches(pattern.blocker, it.id) }.map { it.id }
            // cr 49, CR 509.3c: "becomes blocked" by whatever blocked it, also blockers that left combat before the last declaration, or an effect
            if (blockers.isEmpty() && pattern.blocker != ObjectFilter.Any) return@flatMap emptyList()
            listOf(TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(a.id))) + listOfNotNull(blockers.takeIf { it.isNotEmpty() }?.let { RoleObjects(EventRole.OtherCombatant, it) })))
        }
    }

    /** Spells and abilities put on the Stack (or changing targets) and what they target (CR 115.1). */
    private fun targeted(change: Change): List<Pair<ObjectId, List<TargetRef>>> = when (change) {
        is Change.StackItemAdded -> listOf(change.item.id to change.item.targets.values.flatten())
        is Change.StackItemUpdated -> {
            val old = change.before.targets.values.flatten().toSet()
            listOf(change.after.id to change.after.targets.values.flatten().filter { it !in old })
        }
        else -> emptyList()
    }.filter { it.second.isNotEmpty() }

    private fun unattached(e: Evaluator, change: Change, pattern: EventPattern.Unattach): List<TriggerEvent> {
        fun unattachedFrom(id: ObjectId, from: TargetRef): TriggerEvent? {
            val fromId = (from as? TargetRef.Object)?.id
            // vcube chunk 02: a card in a graveyard an Aura enchanted isn't a permanent (CR 109.2); cr 50: nor is one that has left the battlefield: what was
            // attached to it became unattached as it left (below), not when it is put into the graveyard or its attachment is cleared
            if (fromId != null && e.board.state.obj(fromId)?.zone != Zone.Battlefield) return null
            if (!e.matches(pattern.objects, id) || (fromId != null && !e.matches(pattern.from, fromId))) return null
            return TriggerEvent(listOf(RoleObjects(EventRole.Object, listOf(id))) + listOfNotNull(fromId?.let { RoleObjects(EventRole.From, listOf(it)) }))
        }
        if (change is Change.Attached) {
            val from = change.before ?: return emptyList()
            if (change.after == from) return emptyList()
            // reaudit cr 17, CR 702.26j: one becoming unattached as it phases in
            if (e.board.state.obj(change.id)?.phasedOut == true) return emptyList()
            return listOfNotNull(unattachedFrom(change.id, from))
        }
        // rix chunk 02: an Aura, Equipment or Fortification that leaves the battlefield while attached becomes unattached from what it was
        // attached to (CR 701.3d), seen as it was just before (CR 603.10c); cr 50: and so does one that stays as the permanent it was attached to leaves
        // (a phased-out one doesn't, CR 702.26b, i)
        val leaving = moves(change).filter { it.from == Zone.Battlefield }.map { it.before }
        val hosts = leaving.map { it.id }.toSet()
        val left = leaving.filter { it.attachedTo != null }.map { it.id to it.attachedTo!! }
        val staying = if (hosts.isEmpty()) emptyList() else e.board.state.phasedIn.filter { it !in hosts }.mapNotNull { id ->
            e.board.state.obj(id)?.attachedTo?.takeIf { (it as? TargetRef.Object)?.id in hosts }?.let { id to it } }
        return (left + staying).mapNotNull { (id, from) -> unattachedFrom(id, from) }
    }

    /** Copies of spells are put on the Stack too; only cast spells count as cast (CR 707.10a). */
    @Suppress("unused")
    private fun isCopy(change: Change): Boolean =
        change is Change.StackItemAdded && change.item.kind is StackItemKind.SpellCopy
}

/** A [base] board that answers for an object that has left its zone as it last existed: its controller then (CR 608.2h).
 * The finished view reads objects that way already; the board the layers are worked out on doesn't. */
internal class LastKnownBoard(private val base: arcanum.engine.query.Board) : arcanum.engine.query.Board by base {
    override fun controller(id: ObjectId): PlayerId? = base.controller(id)
        ?: if (base.state.obj(id) == null && id !in base.state.stackItems) { base.readingLog(); base.snapshot(id)?.let { it.controller ?: it.owner } } else null
}

/** A [base] board without last known information: an object that has left its zone is gone (a "for as long as" duration
 * tracking it ends, CR 611.2b, 400.7). */
internal class CurrentBoard(private val base: arcanum.engine.query.Board) : arcanum.engine.query.Board by base {
    override fun snapshot(id: ObjectId): arcanum.engine.state.ObjectSnapshot? = null
}

/** snc fixes: a [base] board on which [id]'s characteristics are [characteristics]: what it was as an earlier event happened (a mana's
 * source as it produced the mana, CR 106.3). */
internal class CharacteristicsThenBoard(private val base: arcanum.engine.query.Board, private val id: ObjectId,
    private val characteristics: arcanum.engine.view.Characteristics) : arcanum.engine.query.Board by base {
    override fun characteristics(id: ObjectId): arcanum.engine.view.Characteristics? = if (id == this.id) characteristics else base.characteristics(id)
}

/** A [base] board on which [id]'s controller is [controller]: the controller it had as an earlier event happened (CR 608.2h). */
internal class ControllerThenBoard(private val base: arcanum.engine.query.Board, private val id: ObjectId, private val controller: PlayerId) :
    arcanum.engine.query.Board by base {
    override fun controller(id: ObjectId): PlayerId? = if (id == this.id) controller else base.controller(id)
}
