package arcanum.engine.casting

import arcanum.engine.state.castOrNone
import arcanum.api.KeywordKind
import arcanum.api.PlayKind
import arcanum.api.Zone
import arcanum.engine.Options
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.AnnounceStage
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Choices
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PriorityState

/**
 * Playing lands (CR 305), casting spells (CR 601.2) and activating abilities (CR 602.2, 605, 606), and special
 * actions (CR 116.2): announcing, modes, X, targets, costs and mana payment ([arcanum.engine.mana]), each choice a
 * decision ([Continuation.Announcing]); cancelling rewinds the whole cast with [Change.Reverted] (D58).
 *
 * A spell's card moves to the Stack first (CR 601.2a); its [arcanum.engine.state.StackItem] is added with
 * [Meaning.Cast] once all choices are made and the costs paid (CR 601.2i), so "becomes cast" is that change. An
 * activated ability's item is added the same way with [Meaning.Activated], after a [Change.Happened]
 * ([arcanum.engine.change.GameEvent.Activated]). Mana abilities don't use the Stack (CR 605.3b).
 */
internal object Casting {
    /**
     * Why [input] (a land play, cast or activation) can't be begun on [snap]'s state with nothing open: the refusal its
     * flow below throws before it does anything, word for word ([arcanum.engine.CastScreen.refusal]); null when it may be
     * begun, or for other inputs.
     */
    fun refusal(snap: Snapshot, input: Input): String? = when (input) {
        is Input.PlayLand -> Legality.cantPlayLand(snap, input.player, input.card, input.face)?.let { "Can't play that land: $it" }
        is Input.Cast -> Legality.cantCast(snap, input.player, input.card, input.way)?.let { "Can't cast that: $it" }
        is Input.Activate -> when (val instance = Legality.instance(snap, input.source, input.ability)) {
            null -> "${input.source} has no ability ${input.ability.key}"
            else -> Legality.cantActivate(snap, input.player, input.source, instance)?.let { "Can't activate that: $it" }
        }
        else -> null
    }

    fun playLand(recorder: Recorder, input: Input.PlayLand): Progress {
        val snap = recorder.snapshot()
        refusal(snap, input)?.let { throw IllegalArgumentException(it) }
        val s = recorder.state
        // CR 305.1: a special action; the land simply enters the battlefield (CR 712.8: with the face played up)
        val turn = s.turn
        recorder.record(Changes.step(s, turn.copy(landsPlayed = turn.landsPlayed + (input.player to (turn.landsPlayed[input.player] ?: 0) + 1))))
        // The face played is up as it enters, so that face's "as this land enters" applies (CR 712.8, 614.12)
        s.obj(input.card)?.let { if (input.face != it.face) recorder.record(Change.Face(input.card, it.face, input.face)) }
        // Through the event pipeline: "enters tapped", "as this land enters" choices (CR 614.12); a choice waits
        // eoe: "Each land played this way enters tapped" (the permission it is played with, CR 614.1c)
        val fromHand = s.obj(input.card)?.let { it.zone == Zone.Hand && it.owner == input.player } == true
        val permitted = if (fromHand) null else Legality.permissions(snap, input.player, input.card, PlayKind.Play).firstOrNull()
        val mayPlay = permitted?.second?.mechanic as? arcanum.api.Mechanic.MayPlay
        val tapped = mayPlay?.landsEnterTapped == true
        // dmu: a "once during each of your turns" permission is used up by a land played with it, and what it gives the land applies as it
        // enters (Serra Paragon, CR 305.1, 611.2e)
        if (permitted != null && mayPlay?.perTurn != null) Payment.countPermissionUse(recorder, permitted.first)
        // snc: "you may play one of those cards": a land played with it uses the permission up as a spell cast with it would (CR 305.1, 611.2a)
        if (permitted != null && mayPlay?.total != null) permitted.first.effect?.let { recorder.state.effects[it] }?.let { e ->
            recorder.record(Change.EffectUpdated(e, e.copy(usesLeft = (e.usesLeft ?: mayPlay.total!!) - 1)))
        }
        if (permitted != null && mayPlay != null && mayPlay.spellGets.isNotEmpty()) {
            val next = (input.card as ObjectId.Card).next()
            recorder.record(Changes.effect(recorder.state) { t ->
                // khm chunk 11: the card as it moves too, so a replacement of its entering applies ("If you do, it enters tapped", CR 614.1c)
                EffectObject(EffectId("permission:${input.card}"), mayPlay.spellGets, affects = null, locked = listOf(input.card, next), source = null,
                    controller = input.player, timestamp = t, createdTurn = s.turn.number, duration = arcanum.api.Duration.Indefinitely,
                    names = Bindings(mapOf(arcanum.engine.resolution.Effects.FOLLOWS_SPELL to NamedValue.Objects(listOf(next)))))
            })
        }
        val entering = arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.Move(listOf(input.card), Zone.Battlefield,
            listOf(Meaning.PlayedLand), under = input.player, tapped = tapped, controller = input.player, source = input.card))
        if (entering is Progress.Waiting) return entering
        keepPriority(recorder, input.player)
        return Progress.Done
    }

    fun cast(recorder: Recorder, input: Input.Cast, from: Int = recorder.changes.size): Progress {
        val snap = recorder.snapshot()
        refusal(snap, input)?.let { throw IllegalArgumentException(it) }
        // dmr: whether a sorcery could have been cast as the casting begins (CR 307.1), before the card is on the Stack
        val atSorceryTiming = Legality.sorceryTiming(snap, input.player)
        val o = recorder.state.objOrThrow(input.card)
        val fromHand = o.zone == Zone.Hand && o.owner == input.player
        val permitted = if (fromHand && input.way.permission == null) null
            else Legality.permission(snap, input.player, input.card, input.way, PlayKind.Cast)
        val way = input.way.copy(permission = permitted?.first)
        val alternative = Legality.alternative(snap, input.card, way, input.player)
        val faceDown = alternative?.second?.faceDown == true
        val start = from
        // CR 601.2a: the card moves to the Stack and becomes the topmost object there
        recorder.record(Changes.move(recorder.state, listOf(input.card), Zone.Stack, controller = input.player, faceDown = faceDown))
        val onStack = (input.card as ObjectId.Card).next()
        // CR 702.146a, 712.8a: a double-faced card cast transformed (disturb) is its back face on the Stack and enters that way
        val castTransformed = (permitted?.second?.mechanic as? arcanum.api.Mechanic.MayPlay)?.transformed == true &&
            o.definition.layout == arcanum.api.Layout.Transform && o.definition.faces.size > 1
        val face = if (castTransformed) 1 else way.face
        if (face != recorder.state.objOrThrow(onStack).face) recorder.record(Change.Face(onStack, recorder.state.objOrThrow(onStack).face, face))
        // dsk gaps: from here on it is a spell being cast from where it was (CR 601.2a), so "a spell you cast from exile"
        // is known as its costs are determined (CR 601.2b, f)
        recorder.state.objOrThrow(onStack).let { moved ->
            arcanum.engine.change.Changes.cast(recorder.state, onStack, moved.castOrNone.copy(castFrom = o.zone, fused = way.fused, prototypedAsWell = way.prototyped,
                // dmr: "If you cast it any time a sorcery couldn't have been cast" (CR 307.1)
                outsideSorceryTiming = !atSorceryTiming,
                // khm chunk 01: "if this spell was foretold" (CR 702.143c)
                marksAsCast = o.marks))?.let(recorder::record)
        }
        var names = Bindings.EMPTY
        if (faceDown) names = names.with(FACE_DOWN, NamedValue.Option(alternative!!.second.keyword?.id ?: "morph"))
        // gtc: a fused split spell is both halves, left then right (CR 702.102d): as its two "modes", both chosen
        if (way.fused) names = names.with(Plan.MODES_ASKED, NamedValue.Number(1))
        val c = Continuation.Announcing(input.player, Announced.Spell(onStack, way, permitted?.second?.mechanic as? arcanum.api.Mechanic.MayPlay,
            alternativeAsCast = alternative?.second,
            permissionKeyword = (permitted?.first?.ability as? arcanum.engine.view.AbilityOrigin.Expansion)?.root?.let { root ->
                (snap.view[input.card]?.characteristics?.abilities?.firstOrNull { it.origin == root }?.ability as? arcanum.api.Keyword)?.kind }), AnnounceStage.Modes,
            Choices(names = names, modes = if (way.fused) listOf(0, 1) else emptyList(), from = o.zone))
        return advance(recorder, c, start)
    }

    fun activate(recorder: Recorder, input: Input.Activate, from: Int = recorder.changes.size): Progress {
        val snap = recorder.snapshot()
        refusal(snap, input)?.let { throw IllegalArgumentException(it) }
        val instance = checkNotNull(Legality.instance(snap, input.source, input.ability))
        return advance(recorder, activating(recorder.state, input.player, input.source, instance), from)
    }

    /** [player]'s activation of [instance] of [source], nothing chosen for it yet. CR 602.2a: the ability is created on the Stack (its item is added
     * once its costs are paid). */
    internal fun activating(state: arcanum.engine.state.GameState, player: arcanum.engine.state.PlayerId, source: ObjectId,
                            instance: arcanum.engine.view.AbilityInstance): Continuation.Announcing =
        Continuation.Announcing(player, Announced.Ability(source, instance.origin, instance.ability), AnnounceStage.Modes,
            Choices(item = "a${state.nextTimestamp()}.${state.stack.size}"))

    fun resume(recorder: Recorder, continuation: Continuation.Announcing, answer: Answer): Progress {
        val start = recorder.changes.size
        // A payment that waited for a decision is redone with the answers so far (D29)
        continuation.choices.paying?.let { paying ->
            return Payment.finish(recorder, continuation.copy(choices = continuation.choices.copy(paying = null)), paying.uses, start,
                paying.answers + answer)
        }
        val plan = Plan(recorder.state, continuation)
        val q = plan.next() ?: throw IllegalStateException("Nothing was asked")
        if (q is Question.Pay) {
            val uses = (answer as? Answer.ManaPayment)?.uses ?: throw IllegalArgumentException("Expected a mana payment")
            return Payment.finish(recorder, continuation, uses, start)
        }
        val choices = Answers.apply(plan, q, answer)
        return advance(recorder, continuation.copy(choices = choices), start)
    }

    /** [Input.Cancel]: [player] takes back their open cast or activation, everything it did, last first (CR 601.2,
     * D58). Only the player casting or activating it may. */
    fun cancel(recorder: Recorder, continuation: Continuation, player: arcanum.engine.state.PlayerId): Progress {
        val open = continuation as? Continuation.Announcing
            ?: throw IllegalArgumentException("Only a cast or an activation can be cancelled")
        require(open.player == player) { "Only ${open.player} can cancel what they are casting or activating, not $player" }
        open.made.asReversed().forEach { recorder.record(Change.Reverted(it)) }
        return Progress.Done
    }

    /** Asks the next question, answering those with one possible answer (P5), or finishes when nothing is left. */
    internal fun advance(recorder: Recorder, start: Continuation.Announcing, from: Int): Progress {
        var c = start
        while (true) {
            val plan = Plan(recorder.state, c)
            // CR 118.6: attempting to pay an unpayable cost is illegal: the input (or the answer that made it so) is refused
            plan.unpayable?.let { throw IllegalArgumentException(it) }
            // rvr fixes, CR 601.2e, 601.3a: the spell as proposed so far (its X announced, CR 202.3e) must not be one the player is
            // prohibited from casting; beginning to cast it was allowed only because the choices could make it legal
            if (Legality.prohibitedAsProposed(plan))
                throw IllegalArgumentException("Can't cast that: a rule prohibits casting it as proposed")
            val q = plan.next() ?: return Payment.finish(recorder, c, emptyList(), from)
            // CR 601.2c, 601.2h: without enough legal targets or objects to pay with, it can't be cast or activated:
            // the input (or answer) is refused; an open cast can still be cancelled. Everything known so far is checked,
            // not only the next question, so a cast isn't begun that can't be finished.
            plan.blocker(q)?.let { throw IllegalArgumentException(it) }
            when {
                q is Question.Target && q.options.size < q.min ->
                    throw IllegalArgumentException("Not enough legal targets for ${q.slot.key}: ${q.options.size} of ${q.min}")
                q is Question.Objects && q.choice.options.size < q.choice.min ->
                    throw IllegalArgumentException("Not enough to ${q.choice.text.lowercase()}: ${q.choice.options.size} of ${q.choice.min}")
                q is Question.OneOf && q.part.options.none { option -> Answers.payable(plan, option.parts) } ->
                    throw IllegalArgumentException("None of ${q.labels} can be paid")
            }
            val auto = Answers.automatic(plan, q)
            if (auto != null) {
                c = c.copy(choices = Answers.apply(plan, q, auto))
                continue
            }
            val decision = plan.decision(q, decisionId(recorder.state, c.player, "cast:${q.stage}:${q.kind}"))
            return Progress.Waiting(Pending(decision, c.copy(stage = q.stage, made = c.made + recorder.madeSince(from))))
        }
    }

    /**
     * [player] casts [card] while a spell or ability resolves (CR 608.2g): the steps of CR 601.2a–i on the same [Plan] as
     * [cast], on the effect's terms: without paying its mana cost ([withoutPaying], an alternative cost, CR 118.9; the X
     * of its mana cost is then 0, CR 107.3b), for [cost] instead of its mana cost ([keyword]'s: madness, CR 702.35a), or else for its own mana cost or an
     * alternative cost the player announces ([chooseWay], CR 601.2b). Its face is chosen when it has several to
     * cast (CR 709.3, 716.3, 712.8), by an effect for some spells only one that makes such a spell ([onlyFaces], [fusedAllowed], [prototypedAllowed],
     * [bestowedAllowed]); modes, optional and additional costs, X, targets, objects for costs and mana are
     * asked with [act]'s decisions, redone with their answers (D29); a target slot with only as many legal targets as it needs takes them without asking (P5). Nobody gets priority afterwards.
     * Returns the spell, or null when it can't be cast (a prohibition, too few legal targets or objects for its costs, no
     * mana to pay with; CR 101.2, 601.2c, 601.2h, 118.3): then nothing about it happened and the card stays where it is.
     */
    fun castByEffect(act: arcanum.engine.action.Act, player: arcanum.engine.state.PlayerId, card: ObjectId,
                     withoutPaying: Boolean, cost: arcanum.api.Cost?, transformed: Boolean = false, manaAsAnyType: Boolean = false,
                     costChange: arcanum.api.CostChange? = null, onlyFaces: List<Int>? = null, keyword: KeywordKind? = null,
                     fusedAllowed: Boolean = false, prototypedAllowed: Boolean = true, bestowedAllowed: Boolean = true): ObjectId? {
        val o = act.state.obj(card) ?: return null
        val snap = Snapshot(act.state)
        // fin: "mana of any type can be spent to cast that spell" (CR 609.4b)
        val terms = arcanum.api.Mechanic.MayPlay(o.zone, PlayKind.Cast, cost = cost, withoutPaying = withoutPaying && cost == null,
            holder = arcanum.api.PlayerFilter.You, manaAsAnyColor = manaAsAnyType,
            // stx: "It costs {4} less to cast this way" (CR 601.2f)
            costChange = costChange, viaAlternative = keyword)
        // CR 712.8a: cast transformed, a transforming double-faced card is its back face (a Siege, CR 310.12b)
        val castTransformed = transformed && o.definition.layout == arcanum.api.Layout.Transform && o.definition.faces.size > 1
        val all = waysByEffect(snap, player, o, terms, if (castTransformed) listOf(1) else Legality.castableFaces(o), onlyFaces,
            fused = fusedAllowed && !castTransformed, prototyped = prototypedAllowed && !castTransformed, bestowed = bestowedAllowed)
        if (all.isEmpty()) return null
        val mark = act.recorder.changes.size
        fun cannot(): ObjectId? {
            act.recorder.rollback(mark)
            return null
        }
        val onStack = (card as ObjectId.Card).next()
        fun propose(way: CastWay): Continuation.Announcing {
            // CR 601.2a: the card moves to the Stack with the face cast up
            act.record(Changes.move(act.state, listOf(card), Zone.Stack, controller = player))
            val now = act.state.objOrThrow(onStack)
            if (way.face != now.face) act.record(Change.Face(onStack, now.face, way.face))
            // As for a cast with priority: from here on it is a spell cast from where its card was (CR 601.2a), so an
            // alternative cost for "a spell you cast from exile" still applies as its costs are determined (CR 601.2b, f)
            arcanum.engine.change.Changes.cast(act.state, onStack, now.castOrNone.copy(castFrom = o.zone, fused = way.fused, prototypedAsWell = way.prototyped,
                // dmr: no player has priority while something resolves, so no sorcery could have been cast (CR 307.1, 608.2)
                outsideSorceryTiming = true,
                // khm chunk 01: "if this spell was foretold" (CR 702.143c)
                marksAsCast = o.marks))?.let(act::record)
            // gtc: a fused split spell is both halves, left then right (CR 702.102d): as its two "modes", both chosen
            return Continuation.Announcing(player, Announced.Spell(onStack, way, terms, byEffect = true),
                AnnounceStage.Modes, if (!way.fused) Choices(from = o.zone)
                    else Choices(names = Bindings.EMPTY.with(Plan.MODES_ASKED, NamedValue.Number(1)), modes = listOf(0, 1), from = o.zone))
        }
        // cr 41, CR 601.2c, e, h: of several ways, one that can't be gone on with whatever is chosen (no legal target, too few objects to pay with) is
        // no choice: announcing it would only be taken back (CR 734.1)
        val ways = if (all.size == 1) all else all.filter { (way, _) ->
            val plan = Plan(act.state, propose(way))
            (plan.blocker() == null && plan.unpayable == null && !Legality.prohibitedAsProposed(plan)).also { act.recorder.rollback(mark) }
        }
        if (ways.isEmpty()) return null
        var c = propose(chooseWay(act, snap, player, o, terms, ways))
        var asked = false
        while (true) {
            val plan = Plan(act.state, c)
            val q = plan.next()
            // Blocked from the start, it can't be cast; blocked by an answer, that answer is refused (CR 601.2, 734)
            plan.blocker(q)?.let { why -> if (asked) throw IllegalArgumentException(why) else return cannot() }
            // isd: an unpayable cost (CR 118.6) can't be paid: the spell isn't cast, or the answer that made it so is refused
            plan.unpayable?.let { why -> if (asked) throw IllegalArgumentException(why) else return cannot() }
            // cr 41, CR 601.2e, 601.3a: as in [advance], the spell as proposed so far (its X announced, CR 202.3e) must be one the player may cast
            if (Legality.prohibitedAsProposed(plan)) {
                if (asked) throw IllegalArgumentException("Can't cast that: a rule prohibits casting it as proposed") else return cannot()
            }
            if (q == null) break
            if (q is Question.Pay) {
                // CR 118.3: a cost that can't be paid isn't; the spell then can't be cast
                if (!arcanum.engine.mana.Mana.mayPay(plan.snap, player, q.cost, plan.itemId, plan.manaWays, !plan.cantSpendMana, plan.manaAsAnyColor, plan.reserved, xCost = plan.total.hasX, lifeBarred = plan.lifeBarred, manaFrom = plan.manaFrom)) return cannot()
                val uses = (act.ask { plan.decision(q, it) } as? Answer.ManaPayment)?.uses
                    ?: throw IllegalArgumentException("Expected a mana payment")
                Payment.finish(act.recorder, c, uses, mark)
                return onStack
            }
            val answer = Answers.automatic(plan, q) ?: forcedByEffect(q) ?: if (q is Question.Announce) {
                // soi chunk 04, CR 107.3a, 601.2h, 734.1: a value that can't be paid, or that the card doesn't allow, would only be taken back: the least and
                // the most that can be are the question's, and when none can be, the spell can't be cast (CR 118.3)
                val values = announceable(act.state, plan.c, plan.xMaximum(), q)
                if (values.none()) return cannot()
                act.ask { id ->
                    (plan.decision(q, id) as Decision.Announce).copy(min = values.first(), max = values.last().takeIf { it < X_BOUND })
                }.also { asked = true }
            } else act.ask { plan.decision(q, it) }.also { asked = true }
            c = c.copy(choices = Answers.apply(plan, q, answer))
        }
        Payment.finish(act.recorder, c, emptyList(), mark)
        return onStack
    }

    /**
     * cr 41: the ways [player] may cast [o] by an effect on its [terms] (CR 601.2a, b, 608.2g), each with the alternative cost it announces, if any: as
     * one of its [faces] that make a spell the effect allows ([onlyFaces], null: any, CR 601.3e) or, when that allows it, [fused] (cr 03, CR 702.102a: only
     * from its caster's hand, its mana value the halves' combined, CR 709.4d), for its mana cost or what the effect says it costs, or an alternative
     * cost ([Legality.alternativesByEffect]). When the effect allows that spell, [prototyped] too, on any terms: prototype is no alternative cost but
     * another set of characteristics (cr 15, CR 702.160a, 719.3), so other alternative costs may pay for it ([CastWay.prototyped]); and [bestowed]: the
     * Aura spell it is then is what must be allowed, not the card's creature spell (CR 702.103b, d). Every one a spell no rule keeps them from casting.
     */
    private fun waysByEffect(snap: Snapshot, player: arcanum.engine.state.PlayerId, o: arcanum.engine.state.GameObject, terms: arcanum.api.Mechanic.MayPlay,
                             faces: List<Int>, onlyFaces: List<Int>?, fused: Boolean, prototyped: Boolean,
                             bestowed: Boolean): List<Pair<CastWay, arcanum.api.Mechanic.AlternativeCost?>> = buildList {
        fun may(face: Int, prototyped: Boolean = false) = Legality.cantCastByEffect(snap, player, o.id, face, terms, prototyped = prototyped) == null
        val bestow = arcanum.api.Keyword.Bestow.Kind
        faces.forEach { face ->
            val fits = onlyFaces == null || face in onlyFaces
            if (fits && may(face)) add(CastWay(face) to null)
            val prototype = Legality.prototypeCost(o)?.takeIf { prototyped && face == 0 && may(face, prototyped = true) }
            prototype?.let { (keyword, origin) -> add(CastWay(face, alternative = origin) to
                arcanum.api.Mechanic.AlternativeCost(arcanum.api.Keyword.Prototype.Kind, keyword.cost)) }
            Legality.alternativesByEffect(snap, player, o.id, face, terms).filter { (_, m) -> if (m.keyword == bestow) bestowed else fits }
                .forEach { (inst, m) -> add(CastWay(face, alternative = inst.origin) to m) }
            if (prototype != null) Legality.alternativesByEffect(snap, player, o.id, face, terms, prototyped = true)
                .forEach { (inst, m) -> add(CastWay(face, alternative = inst.origin, prototyped = true) to m) }
        }
        if (fused && o.zone == Zone.Hand && o.owner == player && Legality.fusable(o) && o.definition.faces.indices.all { may(it) }) {
            add(CastWay(fused = true) to null)
            // cr 03: a fused spell is both halves as they are: not for a cost that makes it something else
            Legality.alternativesByEffect(snap, player, o.id, 0, terms).filter { (_, m) -> m.keyword != bestow }
                .forEach { (inst, m) -> add(CastWay(alternative = inst.origin, fused = true) to m) }
        }
    }

    /**
     * The one of [ways] to cast [o] by an effect [player] announces: first the face, when it has several to cast (CR 709.3, 716.3, 712.8), then what they
     * pay (CR 601.2b, 118.9): its mana cost, or an alternative cost of the card's own or that another object gives the spells its controller casts, or, on
     * the effect's own cost ([terms], itself an alternative cost, CR 118.9a), whether they cast it prototyped (cr 15). Asked only where there are several.
     */
    private fun chooseWay(act: arcanum.engine.action.Act, snap: Snapshot, player: arcanum.engine.state.PlayerId, o: arcanum.engine.state.GameObject,
                          terms: arcanum.api.Mechanic.MayPlay, ways: List<Pair<CastWay, arcanum.api.Mechanic.AlternativeCost?>>): CastWay {
        fun <T> choose(options: List<Pair<String, T>>): T {
            if (options.size == 1) return options.single().second
            val labels = options.map { it.first }
            val chosen = labels.indexOf(act.chooseOption(player, o.id, labels))
            require(chosen >= 0) { "Not a way to cast it: $labels" }
            return options[chosen].second
        }
        val spell = choose(ways.groupBy { (way, _) -> way.face to way.fused }.map { (spell, its) ->
            (if (spell.second) fusedName(o) else o.definition.faces[spell.first].name) to its })
        return choose(spell.map { (way, cost) ->
            // a fused spell's mana cost is both halves' (CR 709.4b, d), as the card in the hand has it
            val manaCost = if (way.fused) snap.view[o.id]?.characteristics?.manaCost else o.definition.faces[way.face].manaCost
            fun described(cost: arcanum.api.Cost) = arcanum.engine.resolution.Costs.describe(cost)
            val label = if (terms.withoutPaying || terms.cost != null) Legality.prototypeCost(o)?.first?.takeIf { cost != null }
                    ?.let { "Cast it prototyped (${described(it.cost)}, ${it.power}/${it.toughness})" } ?: "Cast it normally ($manaCost)"
                else if (cost == null) if (manaCost != null) "Pay its mana cost $manaCost" else "Pay no mana cost"
                else {
                    val by = (way.alternative as? arcanum.engine.view.AbilityOrigin.FromAbility)?.source?.let { snap.view[it]?.characteristics?.name }
                    val what = cost.keyword?.let { "${it.id.replace('-', ' ').replaceFirstChar { c -> c.uppercase() }} ${described(cost.cost)}" }
                        ?: "Pay ${described(cost.cost)} rather than its mana cost"
                    (if (way.prototyped) "Prototype: $what" else what) + (if (by != null) " ($by)" else "")
                }
            label to way
        })
    }

    /** The name a fused split spell is offered by: both halves' names, "Reel // Rend (fused)" (CR 702.102a). */
    private fun fusedName(o: arcanum.engine.state.GameObject): String = o.definition.faces.joinToString(" // ") { it.name } + " (fused)"

    /**
     * soi chunk 04: the values that can be announced for [q] in the cast [c], least first, up to [X_BOUND]: an X within the card's own limit [xMaximum] ("X
     * can't be greater than …", CR 107.3a), with mana that may pay for it ([Options.manaMayPay]: once there is none, none pays for a larger value), and with
     * enough of what else the cost asks ("pay X life", "sacrifice a creature with mana value X": [Plan.blocker], CR 118.3).
     */
    private fun announceable(state: arcanum.engine.state.GameState, c: Continuation.Announcing, xMaximum: Int?, q: Question.Announce): Sequence<Int> =
        (q.min..minOf(xMaximum.takeIf { q.name == "X" } ?: X_BOUND, X_BOUND)).asSequence()
            .map { it to Plan(state, c.copy(choices = c.choices.copy(announced = c.choices.announced + (q.name to it)))) }
            .takeWhile { (_, announced) -> Options.manaMayPay(announced) }
            .filter { (_, announced) -> announced.blocker(null) == null }
            .map { (value, _) -> value }

    /** The largest value tried for one announced in a cast by an effect, as for a cost paid on resolution. */
    private const val X_BOUND = 99

    /** Answers a spell cast by an effect takes without asking: a target slot with no more legal targets than it needs takes them all (P5, as a
     * trigger's does). */
    private fun forcedByEffect(q: Question): Answer? =
        if (q is Question.Target && q.options.isNotEmpty() && q.options.size <= q.min) Answer.Targets(q.options) else null

    /** CR 117.3c: a player who casts, activates or takes a special action receives priority afterwards. */
    internal fun keepPriority(recorder: Recorder, player: arcanum.engine.state.PlayerId) {
        val after = PriorityState(player, 0)
        if (recorder.state.priority != after) recorder.record(Changes.priority(recorder.state, after, listOf(Meaning.PriorityGranted)))
    }

    /** Card memory key of a spell cast face down: the keyword's id (morph). */
    const val FACE_DOWN = "\$face-down"

    /** The keyword kind named by its [id]. */
    fun keywordKind(id: String): KeywordKind? = KeywordKind.all.firstOrNull { it.id == id }
}
