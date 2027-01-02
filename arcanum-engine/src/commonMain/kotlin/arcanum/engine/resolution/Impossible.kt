package arcanum.engine.resolution

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.engine.action.Actions
import arcanum.engine.action.Knowledge
import arcanum.engine.mana.Mana
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

/**
 * CR 608.2d: "The player can't choose an option that's illegal or impossible": what a choice made during resolution can't be, as everyone can see.
 * What only a hidden card would tell is left to be asked: skipping the question would tell it.
 *
 * m14 fixes 2: what can be impossible is an action on a particular object ("it", "target creature") or on a number of them ("a card"). One on all of a group
 * ("all creatures", "your hand") is done to each object in it as far as that can be done (CR 609.3), and with nothing in the group it is still carried out
 * (CR 701.24d), so it can be chosen, and is done for "if you do" ([doneToAll]).
 */
internal object Impossible {
    /**
     * Whether [steps] can't be chosen by [player], being impossible: not asked then and the choice is no, whichever step asks ("you
     * may …", "you may …. If you do, …", "each player may …"). One place for every such case:
     * - war fixes 3, CR 701.17b: a mill of more cards than their library holds, whatever is done after it.
     * - cr 60, CR 121.2b, 121.3, 121.3a: a draw by who can't draw that many cards, whatever is done after it ("you may draw two cards, then discard a card").
     * - m14 sweep, CR 701.23, 101.2: a search of a library the player can't search, whatever is done after it (it isn't shuffled either).
     * - dtk sweep: when nothing they act on is there or can have it done ([cantBeDone]). m14 sweep: several actions when that goes for each of them; what
     *   only follows from them ("then shuffle", "when you do") is no action to choose.
     *
     * [answerRead]: whether something depends on the choice ("if you do"). Without it, an action alone on all of a group with nothing in it isn't asked about:
     * the answer changes nothing.
     *
     * Not [optional] (what a player is told to do, asked about by "if you do"): only one action alone is judged, the rest is done as far as possible (CR 609.3).
     */
    fun cantChoose(scope: Scope, player: PlayerId, steps: List<Step>, optional: Boolean = true, answerRead: Boolean = true): Boolean {
        // a number named for the steps ([Step.BindValue]) is no action of theirs
        val actions = Mana.numbersInPlace(Instructions(steps = steps)).steps.filterNot { it is Step.BindValue }
        when (val first = (actions.firstOrNull() as? Step.Do)?.effect) {
            is Effect.Mill -> return scope.players(first.players) == listOf(player) &&
                scope.value(first.count) > scope.act.state.cardsIn(Zone.Library, player).size
            is Effect.Search -> return optional && Effects.cantSearch(scope, first)
            is Effect.Draw -> if (optional && cantBeDone(scope, player, first)) return true
            else -> {}
        }
        if (optional) return noneCanBeDone(scope, player, actions, toNone = answerRead || actions.size > 1)
        return (actions.singleOrNull() as? Step.Do)?.let { it.effect !is Effect.Draw && cantBeDone(scope, player, it.effect) } == true
    }

    // avr fixes
    /** [cantChoose], where it may be because of a card only [player] sees (an Aura in their hand, or on top of their library and looked at, with nothing to
     * enchant): asked all the same, with only "no" accepted, when they turned "Skip when I have no choice" off (I-D18). [text]: the question. */
    fun skipped(scope: Scope, player: PlayerId, steps: List<Step>, optional: Boolean = true, answerRead: Boolean = true, text: () -> String): Boolean {
        if (!cantChoose(scope, player, steps, optional, answerRead)) return false
        if (optional && steps.any { step -> ((step as? Step.Do)?.effect as? Effect.Move)?.let { move -> scope.affected(move.objects).any { !seenByAll(scope, it) } } == true }) {
            scope.act.cannotPay(player, scope.self, text(), null, hiddenDecides = true, may = false)
        }
        return true
    }

    // m14 sweep
    /** Whether [steps] hold actions and none of them can be done as things are: since none changes anything, neither does an earlier one for a later.
     * [toNone] as for [cantBeDone]. */
    private fun noneCanBeDone(scope: Scope, player: PlayerId, steps: List<Step>, toNone: Boolean = true): Boolean {
        var actions = false
        var optionChosen = false
        for (step in steps) when (step) {
            is Step.Do -> if (!onlyFollows(step.effect)) {
                if (!cantBeDone(scope, player, step.effect, toNone)) return false
                actions = true
            }
            is Step.If -> {
                val branches = if (optionChosen || step.condition is Condition.Chose) listOf(step.then, step.otherwise)
                    else listOf(if (scope.holds(step.condition)) step.then else step.otherwise)
                if (branches.any { it.isNotEmpty() && !noneCanBeDone(scope, player, it, toNone) }) return false
                actions = true
            }
            is Step.Choose -> when (val choice = step.choice) {
                is Choice.Option -> optionChosen = true
                is Choice.Objects -> if (nothingToChoose(scope, choice)) actions = true else return false
                else -> return false
            }
            // pcube fixes: an action of theirs whose outcome is named for what follows ("you may have it fight target creature. When you do, …")
            is Step.Pay -> if (step.mandatory && step.cost == null && noneCanBeDone(scope, player, step.steps, toNone)) actions = true else return false
            else -> return false
        }
        return actions
    }

    /** What [Effect]s only go with another action: done after nothing, they are nothing a player would choose to do. */
    private fun onlyFollows(effect: Effect): Boolean = effect is Effect.Shuffle || effect is Effect.Remember || effect is Effect.Forget || effect is Effect.Note ||
        effect is Effect.ReflexiveTrigger || effect is Effect.CreateDelayedTrigger

    /** Whether [choice] must find an object and there is none, among objects everyone sees. */
    private fun nothingToChoose(scope: Scope, choice: Choice.Objects): Boolean {
        val e = scope.eval()
        if (choice.from != null || choice.orReferredTo || e.value(choice.min) < 1) return false
        if (e.looksIn(choice.filter).any { it == Zone.Hand || it == Zone.Library || it == Zone.Outside }) return false
        return e.each(choice.filter).none { scope.act.state.obj(it) != null || it in scope.act.state.stackItems }
    }

    // m14 fixes 2
    /** Whether [objects] are all of a group described ("all creatures you control", "your hand", "all Equipment attached to it"), not particular ones ("it",
     * "that creature", "the exiled card") nor a number of them ("the top card of your library", "a card at random"). */
    private fun allOf(objects: Objects): Boolean = when (objects) {
        is Objects.Each, is Objects.Where, is Objects.AttachmentsOf, is Objects.PaidWith -> true
        is Objects.Except -> allOf(objects.base)
        is Objects.Union -> objects.parts.any(::allOf)
        else -> false
    }

    /** The objects [effect] does something to, each by itself. Not cards to cast, which one player picks among, nor counters put on or removed "from among". */
    private fun actedOn(effect: Effect): Objects? = when (effect) {
        is Effect.Move -> effect.objects
        is Effect.Destroy -> effect.objects
        is Effect.Sacrifice -> effect.objects
        is Effect.Discard -> effect.objects
        is Effect.Reveal -> effect.objects
        is Effect.LookAt -> effect.objects
        is Effect.Tap -> effect.objects
        is Effect.Untap -> effect.objects
        is Effect.Attach -> effect.objects
        is Effect.Unattach -> effect.objects
        is Effect.Transform -> effect.objects
        is Effect.TurnFaceUp -> effect.objects
        is Effect.PhaseOut -> effect.objects
        is Effect.PutCounters -> effect.objects.takeIf { !effect.distributed }
        is Effect.RemoveCounters -> effect.objects.takeIf { !effect.distributed }
        is Effect.MoveCounters -> effect.from
        is Effect.Counter -> effect.objects
        is Effect.DealDamage -> effect.parts.mapNotNull { it.to.objects }.let { if (it.isEmpty()) null else Objects.Union(it) }
        is Effect.Action -> (effect.action as? KeywordAction.Goad)?.objects
        else -> null
    }

    /** Whether [effect] is done to all of a group: once carried out it was done, to however many objects (CR 118.12, 608.2f). */
    fun doneToAll(effect: Effect): Boolean = actedOn(effect)?.let(::allOf) == true

    /** Whether [effect] is done to all of a group in which there is nothing (left) to do it to: no object, or only tapped ones to tap (CR 701.26a, b). */
    private fun doneToNone(scope: Scope, effect: Effect): Boolean {
        val objects = actedOn(effect)?.takeIf(::allOf) ?: return false
        val tapped = when (effect) { is Effect.Tap -> true; is Effect.Untap -> false; else -> null }
        return scope.affected(objects).none { tapped == null || scope.act.state.obj(it)?.tapped == !tapped }
    }

    // avr chunk 03b
    /** Whether the card [id], which [player] sees, would stay where it is though [move] has them put it onto the battlefield (CR 303.4g, i, 614.17d). avr fixes:
     * in any zone: one revealed or looked at in a library too. One they don't see is asked about: not asking would tell what it is. */
    private fun staysWhereItIs(scope: Scope, player: PlayerId, move: Effect.Move, id: ObjectId): Boolean {
        val to = move.to
        if (to.zone != Zone.Battlefield || to.faceDown || to.transformed || to.entersAs.isNotEmpty()) return false
        if (scope.act.state.obj(id) == null || !seenBy(scope, player, id)) return false
        return Actions.wouldNotEnter(scope.act, id, to.controller?.let { scope.players(it).firstOrNull() } ?: player,
            to.attachedTo?.let { Effects.recipients(scope, it) })
    }

    // avr fixes
    /** Whether [player] sees what the card [id] is: where it lies (CR 400.2, 401.5), or shown to them or to everyone as this resolves (CR 701.20a, e). */
    private fun seenBy(scope: Scope, player: PlayerId, id: ObjectId): Boolean =
        scope.act.shownSoFar().any { (it.to == null || it.to == player) && id in it.ids } || id in Knowledge.visible(scope.act.state, scope.act.view(), player)

    private fun seenByAll(scope: Scope, id: ObjectId): Boolean = scope.act.state.players.filter { !it.lost }.all { seenBy(scope, it.id, id) }

    /**
     * Whether one [effect] can't be done at all by [player], as they can see (m14 fixes 2: one done to all of a group with nothing in it can be, [toNone]):
     * - dtk sweep: a cast, a look ("You may look at each face-down creature …" with none), a move, a destruction, a sacrifice, a tap or untap of what has
     *   left or never was (CR 400.7), damage when nothing would be dealt any (frf chunk 04b; what has left, has phased out or is no longer a creature,
     *   planeswalker or battle, CR 120.1a, 702.26b), a fight without both creatures (CR 701.14b).
     * - m14 chunk 02, CR 701.3b: an attachment to what none of the objects can be attached to.
     * - m14 sweep: a tap of what isn't untapped or an untap of what isn't tapped (CR 701.26a, b), a sacrifice of what can't be sacrificed or is another's
     *   (CR 701.21a), counters on what can't have them, or taken or moved from what has none (CR 122.5, 122.6), a transformation of what can't transform
     *   (CR 701.27a), an exchange that can't be completed (CR 701.12a, b; of life totals, CR 701.12c, g), a draw by who can't draw that many (CR 121.2b, 121.3, 121.3a; an empty library
     *   doesn't matter), a discard from an empty hand, a life change of who can't have it (CR 119.7, 119.8), a copy of a spell that can't be copied
     *   (CR 707.10), a change to what has left (CR 400.7).
     *
     * - avr chunk 03b: [player] putting a card they see onto the battlefield that would stay where it is: an Aura with nothing to enchant (CR 303.4g, 608.2d).
     *
     * - avr sweep: an Aura put there attached to what it can't enchant or to what has left (CR 303.4i), and an exile "until" what has already happened (CR 610.3a, b).
     *
     * A card the text names that is there is asked about even when it can't be cast, and so are cards to cast or move looked for in a zone ("a spell from
     * your hand"): skipping those would tell what a hidden card is.
     */
    fun cantBeDone(scope: Scope, player: PlayerId, effect: Effect, toNone: Boolean = true): Boolean {
        if (toNone && doneToNone(scope, effect)) return false
        val act = scope.act
        val state = act.state
        fun lookedFor(objects: Objects) =
            objects is Objects.Each || objects is Objects.Where || objects is Objects.Except || objects is Objects.Union || objects is Objects.Random
        fun permanents(objects: Objects) = scope.affected(objects).filter { state.obj(it)?.zone == Zone.Battlefield }
        fun counters(id: ObjectId, kind: CounterKind?) = state.obj(id)?.counters.orEmpty().any { it.count > 0 && (kind == null || it.kind == kind) }
        fun canGet(ids: List<ObjectId>, kind: CounterKind) = ids.any { state.obj(it) != null && Actions.canPutCounters(act, scope.cause, TargetRef.Object(it), kind) }
        fun players(who: arcanum.api.Players, able: (PlayerId) -> Boolean) = scope.players(who).let { it.isNotEmpty() && it.none(able) }
        fun rules(player: PlayerId, rule: Mechanic) = act.view().players[player]?.mechanics.orEmpty().any { it.mechanic == rule }
        return when (effect) {
            is Effect.Cast -> !lookedFor(effect.objects) && scope.objects(effect.objects).none { Casts.canBeOnStack(state, it) }
            is Effect.LookAt -> scope.objects(effect.objects).isEmpty()
            is Effect.Move -> Effects.untilHappened(scope, effect) || !lookedFor(effect.objects) && scope.affected(effect.objects).filter { state.obj(it) != null || it in state.stackItems }.let { there ->
                there.all { staysWhereItIs(scope, player, effect, it) } }
            is Effect.Destroy -> permanents(effect.objects).isEmpty()
            is Effect.Sacrifice -> {
                val by = effect.by?.let { scope.players(it).toSet() }
                permanents(effect.objects).none { (by == null || act.controllerOf(it) in by) && !Actions.cantBeSacrificed(act, it, scope.causedBy) }
            }
            is Effect.Tap -> permanents(effect.objects).none { state.obj(it)?.tapped == false }
            is Effect.Untap -> permanents(effect.objects).none { state.obj(it)?.tapped == true && act.view()[it]?.has { m -> m == Mechanic.CantBecomeUntapped } != true }
            is Effect.DealDamage -> effect.parts.none { part -> Effects.recipients(scope, part.to).any { Actions.canBeDealtDamage(act, it) } }
            is Effect.Attach -> Effects.attachesNothing(scope, effect)
            is Effect.Unattach -> permanents(effect.objects).none { state.obj(it)?.attachedTo != null }
            is Effect.Fight -> listOf(effect.first, effect.second).any { side -> scope.affected(side).none { Effects.creatureOnBattlefield(scope, it) } }
            is Effect.PutCounters -> !canGet(scope.affected(effect.objects), effect.kind)
            is Effect.RemoveCounters -> effect.players == null && scope.affected(effect.objects).none { counters(it, effect.kind) }
            is Effect.MoveCounters -> permanents(effect.to).firstOrNull().let { to -> to == null || permanents(effect.from).none { it != to && counters(it, null) } }
            is Effect.Transform -> permanents(effect.objects).none { Effects.canTransform(scope, it) }
            is Effect.TurnFaceUp -> scope.affected(effect.objects).none { state.obj(it)?.faceDown == true }
            is Effect.ExchangeControl -> Effects.exchanged(scope, effect) == null
            is Effect.ExchangeLife -> Effects.lifeExchanged(scope, effect) == null
            is Effect.ExchangeLifeWithStat -> Effects.lifeExchangedWithStat(scope, effect) == null
            is Effect.Draw -> scope.value(effect.count).let { n -> n > 0 && players(effect.players) { Actions.canDraw(act, it, n) } }
            is Effect.Discard -> effect.objects == null && players(effect.players) {
                state.cardsIn(Zone.Hand, it).isNotEmpty() && !Actions.cantBeMadeToDiscard(act, it, scope.causedBy) }
            is Effect.GainLife -> players(effect.players) { !rules(it, Mechanic.CantGainLife) }
            is Effect.LoseLife -> players(effect.players) { !rules(it, Mechanic.CantLoseLife) }
            is Effect.CopySpell -> scope.objects(effect.objects).let { ids -> ids.isNotEmpty() && ids.all { id ->
                act.board().hasMechanic(id) { it == Mechanic.CantBeCopied } ||
                    (state.stackItems[id]?.ability as? arcanum.api.Ability.Activated)?.rules?.cantBeCopied == true } }
            is Effect.Counter -> scope.objects(effect.objects).none { it in state.stackItems }
            is Effect.ChangeTargets -> scope.objects(effect.objects).none { it in state.stackItems }
            // "this creature gets +1/+1", "gain control of it": what the text itself names
            is Effect.ApplyMechanics -> (effect.affects as? Affected.Objects)?.objects?.let { of ->
                (of == Objects.Self || of is Objects.Target || of is Objects.EventObject || of is Objects.Bound) &&
                    scope.affected(of).none { state.obj(it) != null || it in state.stackItems } } == true
            // cr 67, CR 701.60d: what is suspected can't become suspected again
            is Effect.Mark -> !effect.remove && scope.affected(effect.objects).none { Actions.canBeMarked(act, it, effect.mark) }
            is Effect.Action -> (effect.action as? KeywordAction.Goad)?.let { permanents(it.objects).isEmpty() } == true
            else -> false
        }
    }

    // m14 sweep
    /** Those of the option choice [step] that can be done: an option whose own part of the steps [after] the choice ("if you chose …") can't be done isn't
     * offered ("tap or untap target creature": only what it isn't already, CR 701.26a, b); one nothing after it does anything for is. */
    fun possible(scope: Scope, player: PlayerId, step: Step.Choose, options: List<String>, after: List<Step>): List<String> {
        val parts = after.takeWhile { ((it as? Step.If)?.condition as? Condition.Chose)?.name == step.bind }.map { it as Step.If }
        if (parts.isEmpty()) return options
        return options.filterNot { option ->
            val does = parts.flatMap { if ((it.condition as Condition.Chose).option == option) it.then else it.otherwise }
            does.isNotEmpty() && noneCanBeDone(scope, player, does)
        }
    }
}
