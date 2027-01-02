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
import arcanum.engine.input.Permission
import arcanum.engine.state.Bindings
import arcanum.engine.state.CastFacts
import arcanum.engine.state.EffectId
import arcanum.engine.state.EffectObject
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PriorityState
import arcanum.engine.view.AppliedMechanic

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
            else -> Legality.cantActivate(snap, input.player, input.source, instance, input.paying)?.let { "Can't activate that: $it" }
        }
        else -> null
    }

    fun playLand(recorder: Recorder, input: Input.PlayLand): Progress {
        val snap = recorder.snapshot()
        refusal(snap, input)?.let { throw IllegalArgumentException(it) }
        val with = landPermissions(snap, input.player, input.card)
        if (with.size > 1) {
            // cr 51, CR 117.3c: as for a land whose entering waits
            keepPriority(recorder, input.player)
            return arcanum.engine.action.Events.run(recorder, arcanum.engine.action.PlannedEvent.PlayLand(input.card, input.face, input.player))
        }
        return arcanum.engine.action.Events.run(recorder, landPlayed(recorder, input, with.firstOrNull()))
    }

    // cr 56
    /**
     * The permissions [player] may choose among to play the land [card] with, where it isn't in their hand (CR 305.1, 611.3d): each is an effect of its own,
     * and only the one the land is played with has its terms apply or its uses counted. Of those with the same terms the oldest, and none with uses to
     * count where one gives the land the same without them: there is nothing to choose between them.
     */
    private fun landPermissions(snap: Snapshot, player: arcanum.engine.state.PlayerId, card: ObjectId): List<Pair<Permission, AppliedMechanic>> {
        if (snap.state.obj(card)?.let { it.zone == Zone.Hand && it.owner == player } == true) return emptyList()
        fun terms(p: Pair<Permission, AppliedMechanic>) = p.second.mechanic as arcanum.api.Mechanic.MayPlay
        fun gives(p: Pair<Permission, AppliedMechanic>) = terms(p).let { m -> listOf(m.landsEnterTapped, m.spellGets, if (m.spellGets.isEmpty()) null else p.second.names) }
        fun counted(p: Pair<Permission, AppliedMechanic>) = terms(p).let { it.perTurn != null || it.total != null }
        val all = Legality.permissions(snap, player, card, PlayKind.Play)
        val free = all.filterNot(::counted).distinctBy(::gives)
        return all.filter { p -> if (counted(p)) free.none { gives(it) == gives(p) } else p in free }
            // An effect whose uses are counted over its whole duration may have fewer left than another like it
            .distinctBy { p -> if (terms(p).total != null) p.first else listOf(gives(p), terms(p).perTurn) }
    }

    /** [event], a land played with the permission its player chooses of several ([landPermissions]): what is left to do; null when it can't be played any more. */
    fun landPlay(act: arcanum.engine.action.Act, event: arcanum.engine.action.PlannedEvent.PlayLand): arcanum.engine.action.PlannedEvent? {
        val snap = act.recorder.snapshot()
        val input = Input.PlayLand(event.controller, event.card, event.face)
        if (refusal(snap, input) != null) return null
        val with = landPermissions(snap, event.controller, event.card)
        val names = with.map { (permission, _) ->
            permission.source?.let { id -> snap.view[id]?.characteristics?.name ?: arcanum.engine.query.Lki.find(snap.state, id)?.characteristics?.name }
                ?: permission.effect?.let { snap.state.effects[it]?.text }
                ?: "Another effect".also { act.recorder.notes += "No name for $permission, which lets ${event.card} be played" }
        }
        val options = names.mapIndexed { i, name -> if (names.count { it == name } == 1) name else "$name (${names.take(i + 1).count { it == name }})" }
        val chosen = options.indexOf(act.chooseOption(event.controller, event.card, options, text = PLAY_WITH))
        return landPlayed(act.recorder, input, with.getOrNull(chosen))
    }

    /** The [Decision.ChooseOption.text] of the choice of the permission a land is played with; the options are the names of the objects that give them. */
    const val PLAY_WITH = "Play it with which effect?"

    /** What playing the land of [input] with permission [permitted] (null: from its player's hand) does before it moves (CR 305.1), recorded; its move. */
    private fun landPlayed(recorder: Recorder, input: Input.PlayLand, permitted: Pair<Permission, AppliedMechanic>?): arcanum.engine.action.PlannedEvent.Move {
        val s = recorder.state
        // CR 305.1: a special action; the land simply enters the battlefield (CR 712.8: with the face played up)
        val turn = s.turn
        recorder.record(Changes.step(s, turn.copy(landsPlayed = turn.landsPlayed + (input.player to (turn.landsPlayed[input.player] ?: 0) + 1))))
        faceUpToPlay(recorder, input.card, input.face)
        // Through the event pipeline: "enters tapped", "as this land enters" choices (CR 614.12); a choice waits
        // eoe: "Each land played this way enters tapped" (the permission it is played with, CR 614.1c)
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
        // cr 51, CR 117.3c, 117.4: nobody has passed since this action, also while the land entering waits for a choice
        keepPriority(recorder, input.player)
        return arcanum.engine.action.PlannedEvent.Move(listOf(input.card), Zone.Battlefield,
            listOf(Meaning.PlayedLand), under = input.player, tapped = tapped, controller = input.player, source = input.card)
    }

    /** The land [card] as it is played: the [face] played is up as it enters, and one exiled face down is turned face up before it's played (CR 712.8,
     * 406.3a), so that this face's "as this land enters" and "enters tapped" apply (CR 614.12). */
    fun faceUpToPlay(recorder: Recorder, card: ObjectId, face: Int) {
        val o = recorder.state.obj(card) ?: return
        if (o.faceDown) recorder.record(Change.Status(card, arcanum.engine.state.StatusFlag.FaceDown, before = true, after = false))
        if (face != o.face) recorder.record(Change.Face(card, o.face, face))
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
        // CR 702.146a, 712.8a: a double-faced card cast transformed (disturb) is its back face on the Stack and enters that way
        val castTransformed = (permitted?.second?.mechanic as? arcanum.api.Mechanic.MayPlay)?.transformed == true &&
            o.definition.layout == arcanum.api.Layout.Transform && o.definition.faces.size > 1
        val face = if (castTransformed) 1 else way.face
        // cr 62, CR 601.3d: judged before the card is on the Stack, which may end the condition ("if you have seven or more cards in hand")
        val asThoughFlash = Legality.begunAsThoughFlash(snap, input.player, input.card, way, face, faceDown)
        val start = from
        // CR 601.2a: the card moves to the Stack and becomes the topmost object there
        recorder.record(Changes.move(recorder.state, listOf(input.card), Zone.Stack, controller = input.player, faceDown = faceDown))
        val onStack = (input.card as ObjectId.Card).next()
        if (face != recorder.state.objOrThrow(onStack).face) recorder.record(Change.Face(onStack, recorder.state.objOrThrow(onStack).face, face))
        // dsk gaps: from here on it is a spell being cast from where it was (CR 601.2a), so "a spell you cast from exile"
        // is known as its costs are determined (CR 601.2b, f)
        recorder.state.objOrThrow(onStack).let { moved ->
            arcanum.engine.change.Changes.cast(recorder.state, onStack, moved.castOrNone.copy(castFrom = o.zone, castBy = CastFacts.castBy(input.player, o.owner), fused = way.fused, prototypedAsWell = way.prototyped,
                // dmr: "If you cast it any time a sorcery couldn't have been cast" (CR 307.1)
                outsideSorceryTiming = !atSorceryTiming,
                // khm chunk 01: "if this spell was foretold" (CR 702.143c)
                marksAsCast = o.marks))?.let(recorder::record)
        }
        permitted?.first?.ability?.root?.let { KeptGrants.asProposed(recorder, snap, input.card, onStack, it, input.player) }
        var names = Bindings.EMPTY
        if (faceDown) names = names.with(FACE_DOWN, NamedValue.Option(alternative!!.second.keyword?.id ?: "morph"))
        val c = Continuation.Announcing(input.player, Announced.Spell(onStack, way, permitted?.second?.mechanic as? arcanum.api.Mechanic.MayPlay,
            alternativeAsCast = alternative?.second,
            permissionKeyword = (permitted?.first?.ability as? arcanum.engine.view.AbilityOrigin.Expansion)?.root?.let { root ->
                (snap.view[input.card]?.characteristics?.abilities?.firstOrNull { it.origin == root }?.ability as? arcanum.api.Keyword)?.kind },
            cardAsThoughFlash = asThoughFlash), AnnounceStage.Modes,
            Choices(names = names, from = o.zone))
        return advance(recorder, c, start)
    }

    fun activate(recorder: Recorder, input: Input.Activate, from: Int = recorder.changes.size): Progress {
        val snap = recorder.snapshot()
        refusal(snap, input)?.let { throw IllegalArgumentException(it) }
        val instance = checkNotNull(Legality.instance(snap, input.source, input.ability))
        val begun = activating(recorder.state, input.player, input.source, instance)
        // CR 601.2b, 118.9b: the cost announced with it
        val said = input.paying?.let { cost -> Plan(recorder.state, begun).activationCosts().indexOfFirst { it.parts == cost.parts } }
        return advance(recorder, if (said == null) begun else begun.copy(choices = begun.choices.copy(
            names = begun.choices.names.with(Plan.ALTERNATIVE_CHOSEN, NamedValue.Number(said)))), from)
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
                paying.answers + answer, paying.kept, paying.keptFrom)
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

    // jou fixes 3
    /** [open], whose payment asks after its mana abilities, as another player leaves the game (CR 800.4a): what it had done is taken back already; it is paid the same way without them
     * and asks again, or asks for its mana anew when that doesn't pay any more. */
    fun payAgain(recorder: Recorder, open: Continuation.Announcing): Progress {
        val from = recorder.changes.size
        val paying = open.choices.paying!!
        val c = open.copy(choices = open.choices.copy(paying = null))
        return try {
            Payment.finish(recorder, c, paying.uses, from, paying.answers)
        } catch (refused: IllegalArgumentException) {
            recorder.rollback(from)
            recorder.keepUpTo = null
            recorder.notes += "Paid anew after a player left: ${refused.message}"
            advance(recorder, c, from)
        }
    }

    // jou fixes
    /** Whether the open cast or activation [open] can still be taken back: not once its payment, stopped by a question, showed a player a card from a
     * library or a random result (a mana ability that has resolved draws one, CR 605.3b, 734.1). One drawn while a spell is being cast or another ability activated is
     * face down (CR 121.8): taken back, it is on top of the library again, seen by nobody. */
    fun canCancel(open: Continuation.Announcing): Boolean = open.choices.paying?.seen != true

    /** [Input.Cancel]: [player] takes back their open cast or activation, everything it did, last first (CR 601.2,
     * D58). Only the player casting or activating it may. */
    fun cancel(recorder: Recorder, continuation: Continuation, player: arcanum.engine.state.PlayerId): Progress {
        val open = continuation as? Continuation.Announcing
            ?: throw IllegalArgumentException("Only a cast or an activation can be cancelled")
        require(open.player == player) { "Only ${open.player} can cancel what they are casting or activating, not $player" }
        open.made.asReversed().forEach { recorder.record(Change.Reverted(it)) }
        // cr 94, CR 104.3a: a player who left the game meanwhile has left it all the same
        open.left.forEach { arcanum.engine.setup.GameEnd.concedes(recorder, it) }
        return Progress.Done
    }

    // cr 94
    /** [open] as another player has left the game (CR 800.4a; their leaving is in its [Continuation.Announcing.made]): it asks what is still to be decided among what
     * there is now. When it can't be completed any more, all of it is taken back (CR 734.1): the spell was the leaver's or a cost needs what has gone, or too few
     * legal targets are left. */
    fun goOn(recorder: Recorder, open: Continuation.Announcing): Progress {
        val from = recorder.changes.size
        val why = try {
            val spell = (open.what as? Announced.Spell)?.card
            if (spell == null || recorder.state.obj(spell)?.zone == Zone.Stack)
                return if (open.choices.paying != null) payAgain(recorder, open) else advance(recorder, open, from)
            "the spell left the game"
        } catch (refused: IllegalArgumentException) {
            refused.message
        }
        recorder.rollback(from)
        recorder.keepUpTo = null
        recorder.notes += "Taken back after a player left: $why"
        return cancel(recorder, open, open.player)
    }

    /** Asks the next question, answering those with one possible answer (P5) unless the player is asked those too ([Answers.askedAnyway]), or finishes when
     * nothing is left. */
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
                q is Question.Target && q.options.size < q.min -> throw IllegalArgumentException(plan.tooFewTargets(q))
                q is Question.Objects && q.choice.options.size < q.choice.min ->
                    throw IllegalArgumentException("Not enough to ${q.choice.text.lowercase()}: ${q.choice.options.size} of ${q.choice.min}")
                q is Question.OneOf && q.part.options.none { option -> Answers.payable(plan, option.parts) } ->
                    throw IllegalArgumentException("None of ${q.labels} can be paid")
            }
            val auto = Answers.automatic(plan, q, recorder.prefs)?.takeIf { !Answers.askedAnyway(plan, q) }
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
     * alternative cost the player announces ([waysByEffect], CR 601.2b). Its face is chosen when it has several to
     * cast (CR 709.3, 716.3, 712.8), by an effect for some spells only one that makes such a spell ([onlyFaces], [fusedAllowed], [prototypedAllowed],
     * [bestowedAllowed], [faceDownAllowed]), and what it is cast for when there are several costs, among those with which it can be cast; modes, optional and additional costs, X, targets,
     * objects for costs and mana are asked with [act]'s decisions, redone with their answers (D29); a target slot with only as many legal targets as it needs takes them without asking (P5; but
     * [Answers.askedAnyway]). Nobody gets priority afterwards.
     * Returns the spell, or null when it can't be cast (a prohibition, too few legal targets or objects for its costs, no
     * mana to pay with; CR 101.2, 601.2c, 601.2h, 118.3): then nothing about it happened and the card stays where it is.
     */
    fun castByEffect(act: arcanum.engine.action.Act, player: arcanum.engine.state.PlayerId, card: ObjectId,
                     withoutPaying: Boolean, cost: arcanum.api.Cost?, transformed: Boolean = false, manaAsAnyType: Boolean = false,
                     costChange: arcanum.api.CostChange? = null, onlyFaces: List<Int>? = null, keyword: KeywordKind? = null,
                     fusedAllowed: Boolean = false, prototypedAllowed: Boolean = true, bestowedAllowed: Boolean = true,
                     faceDownAllowed: Boolean = true): ObjectId? {
        val o = act.state.obj(card) ?: return null
        val snap = Snapshot(act.state)
        // fin: "mana of any type can be spent to cast that spell" (CR 609.4b)
        val terms = arcanum.api.Mechanic.MayPlay(o.zone, PlayKind.Cast, cost = cost, withoutPaying = withoutPaying && cost == null,
            holder = arcanum.api.PlayerFilter.You, manaAsAnyColor = manaAsAnyType,
            // stx: "It costs {4} less to cast this way" (CR 601.2f)
            costChange = costChange, viaAlternative = keyword)
        // CR 712.8a: cast transformed, a transforming double-faced card is its back face (a Siege, CR 310.12b)
        val castTransformed = transformed && o.definition.layout == arcanum.api.Layout.Transform && o.definition.faces.size > 1
        val ways = waysByEffect(act, snap, player, o, terms, if (castTransformed) listOf(1) else Legality.castableFaces(o), onlyFaces,
            fused = fusedAllowed && !castTransformed, prototyped = prototypedAllowed && !castTransformed, bestowed = bestowedAllowed, faceDown = faceDownAllowed)
        if (ways.isEmpty()) return null
        // cr 54, CR 800.4f, 702.132a: what a player who assisted with it and left since had paid stays paid; nobody else is asked to
        val helped = act.asker.assisted.firstOrNull { it.question.source == (card as? ObjectId.Card)?.next() }
        val assist = helped?.let { paid ->
            val cost = (paid.question as arcanum.engine.decision.Decision.ManaPayment).cost
            arcanum.engine.decision.Assisting(paid.question.player, cost.symbols.sumOf { (it as? arcanum.api.ManaSymbol.Generic)?.amount ?: 0 }, emptyList(), paid.spent)
        }
        /** CR 601.2a: the card moves to the Stack with the face cast up. */
        fun begin(recorder: Recorder, offered: Offered): Continuation.Announcing {
            val way = offered.way
            // cr 44, CR 702.37c, 708.4: face down for morph's or disguise's {3}, as in [cast]
            val faceDown = offered.alternative?.faceDown == true
            recorder.record(Changes.move(recorder.state, listOf(card), Zone.Stack, controller = player, faceDown = faceDown))
            val onStack = (card as ObjectId.Card).next()
            val now = recorder.state.objOrThrow(onStack)
            if (way.face != now.face) recorder.record(Change.Face(onStack, now.face, way.face))
            // As for a cast with priority: from here on it is a spell cast from where its card was (CR 601.2a), so an
            // alternative cost for "a spell you cast from exile" still applies as its costs are determined (CR 601.2b, f)
            Changes.cast(recorder.state, onStack, now.castOrNone.copy(castFrom = o.zone, castBy = CastFacts.castBy(player, o.owner), fused = way.fused, prototypedAsWell = way.prototyped,
                // dmr: no player has priority while something resolves, so no sorcery could have been cast (CR 307.1, 608.2)
                outsideSorceryTiming = true,
                // khm chunk 01: "if this spell was foretold" (CR 702.143c)
                marksAsCast = o.marks))?.let { recorder.record(it) }
            return Continuation.Announcing(player, Announced.Spell(onStack, way, terms, byEffect = true, alternativeAsCast = offered.alternative),
                AnnounceStage.Modes, if (faceDown) Choices(names = Bindings.EMPTY.with(FACE_DOWN, NamedValue.Option(offered.alternative?.keyword?.id ?: "morph")), from = o.zone)
                    else Choices(from = o.zone))
                .let { c -> if (assist == null) c else c.copy(choices = c.choices.copy(assist = assist)) }
        }
        // Of several, only those the spell can be cast in are offered (CR 601.2c, 601.2h, 608.2d): they can't take the choice back, and in another the spell wouldn't be cast
        val open = if (ways.size == 1) ways else ways.filter { offered ->
            val looking = Recorder(act.state.deepCopy(), act.view(), act.recorder.prefs)
            val c = begin(looking, offered)
            val none = look(looking.state, looking.prefs, c) as? Ways.None
            // For a host's log: they aren't told of a way that isn't offered
            if (none != null) act.recorder.notes += "${offered.name} isn't offered for \"${offered.cost}\": it can't be cast that way (${none.why})"
            none == null
        }
        if (open.isEmpty()) return null
        /** Asked only where the card itself has several, though only one of them is left ([arcanum.engine.action.Act.chooseOption]). */
        fun choose(all: List<Offered>, left: List<Offered>, text: (Offered) -> String): String =
            if (all.distinctBy(text).size == 1) text(all.first()) else act.chooseOption(player, card, left.map(text).distinct())
        val name = choose(ways, open) { it.name }
        val asIt = open.filter { it.name == name }
        require(asIt.isNotEmpty()) { "Not a face of ${o.definition.faces.firstOrNull()?.name}" }
        val payment = choose(ways.filter { it.name == name }, asIt) { it.cost }
        val offered = requireNotNull(asIt.firstOrNull { it.cost == payment }) { "Not a way to pay for it: ${asIt.map { it.cost }}" }
        val mark = act.recorder.changes.size
        fun cannot(why: String): ObjectId? {
            act.recorder.rollback(mark)
            act.recorder.notes += "${offered.name} isn't cast, as it can't be: $why"
            return null
        }
        var c = begin(act.recorder, offered)
        // for another player leaving in the same resolution
        helped?.let { act.recorder.asked?.add(it) }
        val onStack = (card as ObjectId.Card).next()
        // Whether the last question asked has an answer known to get the spell cast ([look]): one that doesn't is then refused (CR 601.2, 734.1), for they can still give
        // that one. Else the spell isn't cast, as when it is blocked from the start: they can't cancel it, as a cast with priority, and would be left with a question
        // that takes no answer
        var another = { false }
        // cr 52, CR 800.4f: nor one asked to assist who has left since: what was answered can't be answered again
        fun blocked(why: String, plan: Plan? = null): ObjectId? = if (another() && plan?.assistingLeft != true) throw IllegalArgumentException(why) else cannot(why)
        while (true) {
            val plan = Plan(act.state, c)
            val q = plan.next()
            // isd: an unpayable cost (CR 118.6) can't be paid either
            (plan.blocker(q) ?: plan.unpayable ?: prohibited(plan))?.let { why -> return blocked(why, plan) }
            if (q == null) break
            if (q is Question.Pay) {
                // CR 118.3: a cost that can't be paid isn't: the spell then can't be cast, or not with the kicker or the X they said
                if (!mayPay(plan)) return blocked(NO_MANA, plan)
                val uses = (act.ask { plan.decision(q, it) } as? Answer.ManaPayment)?.uses
                    ?: throw IllegalArgumentException("Expected a mana payment")
                Payment.finishWithin(act, c, uses)
                return onStack
            }
            val only = Answers.automatic(plan, q, act.recorder.prefs) ?: forcedByEffect(q)
            if (only != null && !Answers.askedAnyway(plan, q)) {
                // The only targets there are may not go together (CR 601.2c)
                c = c.copy(choices = try { Answers.apply(plan, q, only) } catch (refused: IllegalArgumentException) { return blocked(refused.message ?: NO_ANSWER) })
                continue
            }
            val here = c
            // Nothing is asked for a spell that can't be cast whatever they answer. Seen again each time this is redone with more answers (D29): those may be to what the effect asks after it
            val ahead = look(act.state, act.recorder.prefs, here)
            if (ahead is Ways.None) return blocked(ahead.why)
            val answer = act.ask { id ->
                val d = plan.decision(q, id).let { d ->
                    // soi chunk 04, CR 107.3a, 601.2h: the least and the most that can be paid, and that the card allows, are the question's
                    if (d is Decision.Announce && q is Question.Announce) announceable(act.state, here, plan.xMaximum(), q).toList()
                        .let { if (it.isEmpty()) d else d.copy(min = it.first(), max = it.last().takeIf { most -> most < X_BOUND }) } else d
                }
                // An optional cost whose mana isn't there can only be declined, as one with too few objects ([Decision.May.payable], CR 601.2b, 601.2h); a splice cost too (CR 702.47a)
                if (d is Decision.May && (q is Question.OptionalCost || q is Question.Splice) && d.payable && look(act.state, act.recorder.prefs, here.copy(choices = Answers.apply(plan, q, Answer.YesNo(true)))) is Ways.None)
                    d.copy(payable = false) else d
            }
            // cr 51, CR 702.132a, 601.2h: a player chosen to assist may pay any amount: with too little of it the spell isn't cast
            another = { ahead == Ways.Known && q !is Question.AssistAmount }
            c = c.copy(choices = Answers.apply(plan, q, answer))
            // but no more than they can pay (CR 118.3)
            if (q is Question.AssistAmount) Plan(act.state, c).let { then -> require((then.next() as? Question.AssistPay)?.let(then::mayAssist) != false) { NO_MANA } }
        }
        Payment.finishWithin(act, c, emptyList())
        return onStack
    }

    /** One [way] an effect's spell may be cast ([castByEffect]): as [name], for [cost], both as the player is asked about them; [alternative]: that cost unless it is its mana cost. */
    private class Offered(val name: String, val cost: String, val way: CastWay, val alternative: arcanum.api.Mechanic.AlternativeCost?)

    /** What [look] finds of the ways through the questions still to come. */
    private sealed interface Ways {
        /** With some answers the spell is cast. */
        data object Known : Ways
        /** Whatever is answered it can't be cast: [why], and whether with some answers it is for mana they can't pay ([mana]). */
        data class None(val why: String, val mana: Boolean = false) : Ways
        /** No such answers were found, but there are others than those tried. */
        data object Unsure : Ways
    }

    /**
     * Whether the spell an effect casts can still be cast from [start] on (CR 601.2c, 601.2h, 118.3): with [Answers.tries] of each question still to come, in every combination, until
     * one gets to the end; the others end blocked ([Plan.blocker], [Plan.slotWithoutTargets]), prohibited (CR 601.2e) or at mana that can't be paid. At most [MAX_LOOKS] are tried.
     */
    private fun look(state: arcanum.engine.state.GameState, prefs: arcanum.engine.Preferences, start: Continuation.Announcing): Ways {
        var looks = 0
        fun from(plan: Plan): Ways {
            looks++
            val q = plan.next()
            (plan.blocker(q) ?: plan.unpayable ?: plan.slotWithoutTargets(q) ?: prohibited(plan))?.let { return Ways.None(it) }
            if (q == null) return Ways.Known
            if (q is Question.Pay) return if (mayPay(plan)) Ways.Known else Ways.None(NO_MANA, mana = true)
            if (q is Question.AssistPay && !plan.mayAssist(q)) return Ways.None(NO_MANA, mana = true)
            // No target or object is tried where the mana isn't there whatever is still chosen (CR 601.2h), as for a cast with priority
            if (!arcanum.engine.Options.payableYet(plan)) return Ways.None(NO_MANA, mana = true)
            val tries = (Answers.automatic(plan, q, prefs) ?: forcedByEffect(q))?.let { Answers.Tries(sequenceOf(it)) } ?: Answers.tries(plan, q)
            var why = NO_ANSWER
            var mana = false
            var unsure = false
            var rest = tries.rest
            for (answer in tries.answers) {
                if (looks >= MAX_LOOKS) return Ways.Unsure
                val choices = try { Answers.apply(plan, q, answer) } catch (refused: IllegalArgumentException) {
                    looks++
                    why = refused.message ?: why
                    continue
                }
                val then = Plan(state, plan.c.copy(choices = choices))
                // Nor is a bigger X, once it asks more of something than there is, or one's own mana isn't there at the best that can come of the rest
                if (tries.rising && !arcanum.engine.Options.mayPayAnnounced(then)) {
                    val more = then.tooMuchAnnounced
                    if (why == NO_ANSWER) why = then.blocker()?.takeIf { more } ?: NO_MANA
                    mana = mana || !more
                    rest = Answers.Tries.Rest.None
                    break
                }
                when (val ways = from(then)) {
                    Ways.Known -> return ways
                    Ways.Unsure -> unsure = true
                    is Ways.None -> {
                        why = ways.why
                        mana = mana || ways.mana
                        // Unless a bigger one may cost less, or let more mana be spent on it (CR 106.6, 202.3e, 601.2f)
                        if (ways.mana && tries.rising && !then.payableWithGaps) break
                    }
                }
            }
            val all = when (rest) {
                Answers.Tries.Rest.None -> true
                Answers.Tries.Rest.More -> !mana
                Answers.Tries.Rest.Open -> false
            }
            return if (all && !unsure) Ways.None(why, mana) else Ways.Unsure
        }
        return from(Plan(state, start))
    }

    /** Why the spell of [plan] can't be cast as it is proposed so far, or null: a rule prohibits it (CR 601.2e, 601.3a; [Legality.prohibitedAsProposed]). */
    private fun prohibited(plan: Plan): String? = if (Legality.prohibitedAsProposed(plan)) PROHIBITED else null

    /** Whether the mana asked of [plan]'s player for a spell an effect casts could be paid now (CR 118.3): with what they have, what their permanents make and the spell's
     * other ways. */
    private fun mayPay(plan: Plan): Boolean = AfterMana.payable(plan) && plan.owedTaps() != null && plan.waysToPay.any { cost -> arcanum.engine.mana.Mana.mayPay(plan.snap, plan.player, cost, plan.itemId, plan.manaWays, !plan.cantSpendMana,
        plan.manaAsAnyColor, plan.reserved, xCost = plan.total.hasX, lifeBarred = plan.lifeBarred, manaFrom = plan.manaFrom, colorlessCost = plan.total.hasColorless) }

    /** How many questions and answers [look] looks at. */
    private const val MAX_LOOKS = 200

    private const val PROHIBITED = "A rule prohibits casting it as proposed"
    private const val NO_MANA = "There isn't enough mana to cast it that way"
    private const val NO_ANSWER = "There is nothing to choose that works"

    /**
     * cr 41: the ways [player] may cast [o] by an effect on its [terms] (CR 601.2a, b, 608.2g), each with the alternative cost it announces, if any: as
     * one of its [faces] that make a spell the effect allows ([onlyFaces], null: any, CR 601.3e) or, when that allows it, [fused] (cr 03, CR 702.102a: only
     * from its caster's hand, its mana value the halves' combined, CR 709.4d), for its mana cost or what the effect says it costs, or an alternative
     * cost ([Legality.alternativesByEffect]). When the effect allows that spell, [prototyped] too, on any terms: prototype is no alternative cost but
     * another set of characteristics (cr 15, CR 702.160a, 719.3), so other alternative costs may pay for it ([CastWay.prototyped]); and [bestowed]: the
     * Aura spell it is then is what must be allowed, not the card's creature spell (CR 702.103b, d); cr 44: and [faceDown], the 2/2 creature spell morph
     * and disguise make of it (CR 702.37c, 702.168b), of a land card too. Every one a spell no rule keeps them from casting.
     */
    private fun waysByEffect(act: arcanum.engine.action.Act, snap: Snapshot, player: arcanum.engine.state.PlayerId, o: arcanum.engine.state.GameObject, terms: arcanum.api.Mechanic.MayPlay,
                             faces: List<Int>, onlyFaces: List<Int>?, fused: Boolean, prototyped: Boolean,
                             bestowed: Boolean, faceDown: Boolean): List<Offered> = buildList {
        /** Whether no rule keeps them from casting it as its [face]. A host's log says which one does: they aren't told of a half that isn't offered. */
        fun may(face: Int, prototyped: Boolean = false): Boolean {
            val why = Legality.cantCastByEffect(snap, player, o.id, face, terms, prototyped = prototyped) ?: return true
            val f = o.definition.faces.getOrNull(face)
            if (f != null && arcanum.api.CardType.Land !in f.types) act.recorder.notes += "${f.name} isn't offered to cast: $why"
            return false
        }
        fun offer(way: CastWay, cost: arcanum.api.Mechanic.AlternativeCost? = null) { add(offered(snap, o, terms, way, cost)) }
        val bestow = arcanum.api.Keyword.Bestow.Kind
        faces.forEach { face ->
            val fits = onlyFaces == null || face in onlyFaces
            if (fits && may(face)) offer(CastWay(face))
            val prototype = Legality.prototypeCost(o)?.takeIf { prototyped && face == 0 && may(face, prototyped = true) }
            prototype?.let { (keyword, origin) -> offer(CastWay(face, alternative = origin),
                arcanum.api.Mechanic.AlternativeCost(arcanum.api.Keyword.Prototype.Kind, keyword.cost)) }
            Legality.alternativesByEffect(snap, player, o.id, face, terms).filter { (_, m) -> if (m.keyword == bestow) bestowed else if (m.faceDown) faceDown else fits }
                .forEach { (inst, m) -> offer(CastWay(face, alternative = inst.origin), m) }
            if (prototype != null) Legality.alternativesByEffect(snap, player, o.id, face, terms, prototyped = true)
                .forEach { (inst, m) -> offer(CastWay(face, alternative = inst.origin, prototyped = true), m) }
        }
        if (fused && o.zone == Zone.Hand && o.owner == player && Legality.fusable(o) &&
            Legality.cantCastFusedByEffect(snap, player, o.id, terms)?.also { act.recorder.notes += "${fusedName(o)} isn't offered to cast: $it" } == null) {
            offer(CastWay(fused = true))
            // cr 03: a fused spell is both halves as they are: not for a cost that makes it something else
            Legality.alternativesByEffect(snap, player, o.id, 0, terms, fused = true).filter { (_, m) -> m.keyword != bestow }
                .forEach { (inst, m) -> offer(CastWay(alternative = inst.origin, fused = true), m) }
        }
    }

    /**
     * How [way] to cast [o] by an effect, for [cost] unless that is its mana cost, is offered: as the name of its face, both halves' for a fused spell (CR 709.3, 716.3, 712.8), and by what they
     * pay (CR 601.2b, 118.9): its mana cost, or an alternative cost of the card's own or that another object gives the spells its controller casts, or, on
     * the effect's own cost ([terms], itself an alternative cost, CR 118.9a), whether they cast it prototyped (cr 15).
     */
    private fun offered(snap: Snapshot, o: arcanum.engine.state.GameObject, terms: arcanum.api.Mechanic.MayPlay, way: CastWay, cost: arcanum.api.Mechanic.AlternativeCost?): Offered {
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
                (if (way.prototyped) "Prototype: $what" else if (cost.faceDown) "$what, face down" else what) + (if (by != null) " ($by)" else "")
            }
        return Offered(if (way.fused) fusedName(o) else o.definition.faces[way.face].name, label, way, cost)
    }

    /** The name a fused split spell is offered by: both halves' names, "Reel // Rend (fused)" (CR 702.102a). */
    private fun fusedName(o: arcanum.engine.state.GameObject): String = o.definition.faces.joinToString(" // ") { it.name } + " (fused)"

    /**
     * soi chunk 04: the values that can be announced for [q] in the cast [c], least first, up to [X_BOUND]: an X within the card's own limit [xMaximum] ("X
     * can't be greater than …", CR 107.3a), which may be paid ([Options.mayPayAnnounced]: once one can't be, no larger one can), and with
     * enough of what else the cost asks ("pay X life", "sacrifice a creature with mana value X": [Plan.blocker], CR 118.3).
     */
    private fun announceable(state: arcanum.engine.state.GameState, c: Continuation.Announcing, xMaximum: Int?, q: Question.Announce): Sequence<Int> =
        (q.min..minOf(xMaximum.takeIf { q.name == "X" } ?: X_BOUND, X_BOUND)).asSequence()
            .map { it to Plan(state, c.copy(choices = c.choices.copy(announced = c.choices.announced + (q.name to it)))) }
            .takeWhile { (_, announced) -> Options.mayPayAnnounced(announced) }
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
