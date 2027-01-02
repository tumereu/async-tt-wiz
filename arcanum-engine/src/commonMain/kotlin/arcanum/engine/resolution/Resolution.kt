package arcanum.engine.resolution

import arcanum.engine.state.castOrNone
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Mechanic
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.action.Events
import arcanum.engine.action.NeedDecision
import arcanum.engine.action.PlannedMove
import arcanum.engine.action.Replacements
import arcanum.engine.action.Targeting
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnCount

/**
 * Resolving the top of the Stack (CR 608): checking targets (CR 608.2b), running its steps one committed step at a
 * time ([Continuation.Resolving], D31, D58), effects and their replacements (CR 614, 616; [Continuation.Event]), and
 * the spell's card leaving the Stack (CR 608.2n) or entering the battlefield (CR 608.3).
 *
 * A step that needs a decision is taken back and redone from its start once answered (D29); the steps before it stay
 * done, so a player sees what they drew before choosing what to discard.
 */
internal object Resolution {
    /** Resolves the top object of the Stack (CR 117.4, 608.1). */
    fun resolveTop(recorder: Recorder): Progress {
        val top = recorder.state.topOfStack() ?: return Progress.Done
        val item = recorder.state.stackItems[top] ?: return Progress.Done
        val act = Act(recorder, Asker.NONE)
        var fizzles = false
        val names = start(act, item) { fizzles = true } ?: return if (fizzles) fizzle(recorder, item) else Progress.Done
        return run(recorder, Continuation.Resolving(top, 0, names))
    }

    /**
     * CR 608.2b: a spell or ability that doesn't resolve leaves the Stack; a spell's card goes to its owner's graveyard
     * (or where its permission says) as an event outside resolution ([Events.run]), so a replacement's order waits for
     * its answer.
     */
    private fun fizzle(recorder: Recorder, item: StackItem): Progress {
        val act = Act(recorder, Asker.NONE)
        if (item.kind != StackItemKind.Spell || recorder.state.obj(item.id) == null) {
            finish(act, item, fizzled = true)
            return Progress.Done
        }
        recorder.record(Change.StackItemRemoved(item, null, listOf(Meaning.Fizzled)))
        return Events.run(recorder, arcanum.engine.action.PlannedEvent.Move(listOf(item.id), Zone.Graveyard, listOf(Meaning.Fizzled),
            controller = item.controller, source = item.id))
    }

    fun resume(recorder: Recorder, continuation: Continuation.Resolving, answer: Answer?): Progress {
        return run(recorder, continuation.copy(answers = continuation.answers + listOfNotNull(answer)))
    }

    fun resumeEvent(recorder: Recorder, continuation: Continuation.Event, answer: Answer?): Progress =
        Events.resume(recorder, continuation, answer)

    /** The steps of [item]: those before its modes (a gift, CR 702.174j), the chosen modes' steps in printed order (CR 700.2d, 608.2c),
     * then the common ones (CR 700.2), then those of each card spliced onto it (CR 702.47b). */
    fun stepsOf(item: StackItem): List<Step> {
        val instructions = Replacements.instructionsOf(item.ability) ?: return emptyList()
        return instructions.stepsBeforeModes + item.modes.flatMap { instructions.modes?.options?.getOrNull(it)?.instructions?.steps.orEmpty() } +
            instructions.steps + arcanum.engine.casting.Targets.splicedSteps(instructions).flatMap { it.steps }
    }

    fun causeOf(act: Act, item: StackItem) = Cause(controllerOf(act, item), selfOf(item), item, item.id.toString())

    /** reaudit cr 13, CR 112.2, 109.5: the controller of [item] now, its "you": a spell's (or a copy's) is the player who put it on the Stack
     * ([StackItem.controller]) unless an effect gave another player control of it (its controller after layer 2, CR 613.1b); an ability's
     * stays the player who activated it or controlled its source as it triggered (CR 113.8). */
    fun controllerOf(act: Act, item: StackItem): arcanum.engine.state.PlayerId = controllerOf(act.board(), item)

    fun controllerOf(board: arcanum.engine.query.Board, item: StackItem): arcanum.engine.state.PlayerId =
        if (item.kind == StackItemKind.Spell || item.kind is StackItemKind.SpellCopy) board.controller(item.id) ?: item.controller else item.controller

    // gtc
    /**
     * The names the step at [step] of [item] starts with: as a chosen mode's steps begin, each of its slots kept as
     * "name@position" (casting's targetKey: a name an earlier chosen mode used, CR 700.2d) is bound under its name, so
     * the mode's steps read its own targets (a fused split spell's right half, CR 702.102d).
     * cr 34: as the common steps after the modes begin, the spell's own slots are bound under their names again; as a spliced card's steps begin, only its
     * own slots are, and what the text before it named (the cards it exiled, "if you do") is no longer known by its names (CR 702.47b-d).
     */
    private fun partNames(item: StackItem, step: Int, names: Bindings): Bindings {
        val instructions = Replacements.instructionsOf(item.ability) ?: return names
        if (instructions.modes == null && instructions.spliced.isEmpty()) return names
        val slots = arcanum.engine.casting.Targets.slots(instructions, item.modes)
        /** [n] with the targets of the part at [position] under their slots' names; none for a slot nothing was chosen for. */
        fun bound(n: Bindings, position: Int?): Bindings = slots.filter { position != null && it.modePosition == position && it.key != it.slot.name }
            .fold(n) { all, of -> all.with(of.slot.name, names[of.key] ?: NamedValue.Targets(emptyList())).let { now ->
                // whether they were all legal still, of this part's slot too
                val legal = Evaluator.TARGETS_LEGAL_PREFIX
                if (names[legal + of.key] == null && now[legal + of.slot.name] == null) now
                else now.with(legal + of.slot.name, names[legal + of.key] ?: NamedValue.Number(1)) } }
        val asBegun = item.names.values.keys + item.announced.keys + slots.map { it.key }
        var start = instructions.stepsBeforeModes.size
        item.modes.forEachIndexed { position, index ->
            val steps = instructions.modes?.options?.getOrNull(index)?.instructions?.steps ?: return names
            if (step == start && steps.isNotEmpty()) {
                val begun = if (item.modes.size < 2) names else modeBegins(names, asBegun)
                // The spell's own targets of a name the mode uses too are kept for the steps after the modes
                val kept = instructions.targets.filter { OWN_TARGETS + it.name !in names.values }
                    .fold(begun) { n, own -> names[own.name]?.let { n.with(OWN_TARGETS + own.name, it) } ?: n }
                return bound(kept, position)
            }
            start += steps.size
        }
        if (step == start && instructions.steps.isNotEmpty())
            return instructions.targets.fold(modesDone(names)) { n, own -> names[OWN_TARGETS + own.name]?.let { n.with(own.name, it) } ?: n }
        start += instructions.steps.size
        arcanum.engine.casting.Targets.splicedSteps(instructions).forEach { section ->
            if (step == start) {
                val from = if (!section.begins) names
                    else item.names.values.entries.fold(Bindings(names.values.filterKeys { it in asBegun || it.startsWith("$") && !aboutModes(it) })) { n, (k, v) -> n.with(k, v) }
                // cr 71: its modes don't read what another of them named either
                val isMode = section.part.position != section.part.text
                val begun = when {
                    !isMode -> modesDone(from)
                    instructions.spliced.any { it.modes?.options.orEmpty().size > 1 } -> modeBegins(from, asBegun)
                    else -> from
                }
                // cr 54: a mode of the text reads the text's own targets besides its own
                return bound(bound(begun, section.part.text), section.part.position.takeIf { isMode })
            }
            start += section.steps.size
        }
        return names
    }

    // cr 71
    /** [names] as another of several modes begins: what an earlier one named ("if you don't", "the sacrificed creature") isn't this one's (CR 608.2c, 700.2d), so it is
     * put by for the steps after the modes ([modesDone]); what was named before the modes stays as it was then. [asBegun]: the names the item resolves with. */
    private fun modeBegins(names: Bindings, asBegun: Set<String>): Bindings {
        val own = names.values.filterKeys { it !in asBegun && !it.startsWith("$") }
        if (names[MODES_BEGUN] == null) return own.entries.fold(names.with(MODES_BEGUN, NamedValue.Number(1))) { n, (k, v) -> n.with(BEFORE_MODES + k, v) }
        val made = own.filter { (k, v) -> names[BEFORE_MODES + k] != v }
        val before = names.values.filterKeys { it.startsWith(BEFORE_MODES) }.mapKeys { it.key.removePrefix(BEFORE_MODES) }
        return Bindings(names.values - made.keys + before + made.mapKeys { MADE_BY_MODE + it.key })
    }

    /** [names] as the steps after the modes begin: with what any of the modes named, the last one's where several use a name. */
    private fun modesDone(names: Bindings): Bindings = names.values.entries.fold(names) { n, (key, value) ->
        val name = key.takeIf { it.startsWith(MADE_BY_MODE) }?.removePrefix(MADE_BY_MODE) ?: return@fold n
        if (names[name] == null || names[name] == names[BEFORE_MODES + name]) n.with(name, value) else n
    }

    private fun aboutModes(name: String): Boolean = name == MODES_BEGUN || name.startsWith(BEFORE_MODES) || name.startsWith(MADE_BY_MODE)

    /** In the names of a resolving modal spell or ability: that its modes have begun, and under these and a name what it was before them and what a mode made it. */
    private const val MODES_BEGUN = "\$modes-begun"
    private const val BEFORE_MODES = "\$before-modes:"
    private const val MADE_BY_MODE = "\$made-by-mode:"

    /** Under this and a slot's name, in the names of a resolving modal spell: its own targets of that slot ([partNames]). */
    private const val OWN_TARGETS = "\$own-targets:"

    /** cr 34, CR 601.2d: [item] for its step [step]: with only the divided shares of the part that step belongs to when another part divides something too, so
     * that an object two parts target gets each one's own share. */
    private fun partOf(item: StackItem, step: Int): StackItem {
        if (item.divided.map { it.slot }.distinct().size < 2) return item
        val instructions = Replacements.instructionsOf(item.ability) ?: return item
        val slots = arcanum.engine.casting.Targets.slots(instructions, item.modes)
        var start = instructions.stepsBeforeModes.size
        val sizes = item.modes.mapIndexed { p, index -> p to (instructions.modes?.options?.getOrNull(index)?.instructions?.steps?.size ?: 0) } +
            (null to instructions.steps.size) + arcanum.engine.casting.Targets.splicedSteps(instructions).map { it.part.position to it.steps.size }
        val part = if (step < start) null else sizes.firstOrNull { (_, size) -> start += size; step < start }?.first
        val own = slots.filter { it.modePosition == part }.map { it.key }
        return item.copy(divided = item.divided.filter { it.slot in own })
    }

    /** What "this" is while [item] resolves: a copy of a spell is its own object (CR 707.10), not the card it copies;
     * an ability's is its source (a copy of an ability has the original's source, CR 707.10b). */
    fun selfOf(item: StackItem): arcanum.engine.state.ObjectId =
        if (item.kind is StackItemKind.SpellCopy) item.id else item.source ?: item.id

    internal fun run(recorder: Recorder, start: Continuation.Resolving): Progress {
        var c = start
        while (true) {
            val item = c.left ?: recorder.state.stackItems[c.item] ?: return Progress.Done
            val steps = stepsOf(item)
            // jou fixes 3: a step that has done something already as it asked ([Continuation.Resolving.kept]) is redone on the game as it was, and only what is new passed on
            val done = c.kept
            val on = if (done.isEmpty()) recorder else Recorder(arcanum.engine.casting.AfterMana.before(recorder.state, done, c.keptFrom), prefs = recorder.prefs).also { it.asked = recorder.asked }
            c = c.copy(kept = emptyList(), keptFrom = 0)
            fun passOn() { if (on !== recorder) arcanum.engine.casting.AfterMana.passOn(recorder, done, on) }
            val mark = on.changes.size
            val counter = on.state.timestampCounter
            val asking = c.repeating?.let { "${c.step}r${it.times}.${it.step}" } ?: c.step
            val act = Act(on, Asker(c.answers, "${c.item}/$asking")).also { it.resolving = item; it.searches = c.searches }
            try {
                // dsk gaps: "Do this only once each turn" (CR 603.2h): once its action was taken this turn, it does nothing
                val once = (item.ability as? Ability.Triggered)?.takeIf { it.actionOncePerTurn } != null
                if (once && c.step == 0 && arcanum.engine.trigger.Triggers.actionTaken(on.state, item.source, item.origin, item.controller)) {
                    passOn()
                    c = c.copy(step = steps.size)
                    continue
                }
                // cr 49, CR 610.3: an "until" return a player leaving the game caused that asked something as it entered ([GameEnd.concede]): before the
                // step goes on; its answers are its own
                if (on.state.triggered.any { it.oneShot }) {
                    arcanum.engine.trigger.Triggers.runOneShots(act)
                    passOn()
                    c = c.copy(answers = c.answers.filterIsInstance<Answer.Given>())
                    continue
                }
                if (c.step < steps.size) {
                    val scope = Scope(act, causeOf(act, partOf(item, c.step)), partNames(item, c.step, c.names), item.event)
                    chooseDefending(scope, item, steps[c.step])
                    // avr chunk 03b, CR 608.2c: a repeated process is carried out step by step too, so what one of them did is seen while the next asks
                    val process = (steps[c.step] as? Step.RepeatWhile)?.takeIf { !once && it.steps.isNotEmpty() }
                    val repeating = if (process != null) Steps.runOf(scope, process, c.repeating ?: Continuation.Repeating()) else null.also { Steps.run(scope, steps[c.step]) }
                    if (once && c.step == actionStep(steps) && actionDone(steps[c.step], scope, changedSince(on, mark))) {
                        actionTakenBy(act, item)
                    }
                    // CR 701.20a, 701.20e: what the step showed a player stays shown to them for the steps left
                    c = c.copy(shown = arcanum.engine.action.Knowledge.shownSoFar(on, mark, c.shown))
                    // Its card may have left the Stack (CR 400.7): the item stays with the flow for the steps left
                    val left = c.left ?: item.takeIf { it.id !in on.state.stackItems }
                    c = c.copy(step = if (repeating == null) c.step + 1 else c.step, repeating = repeating, names = scope.names, answers = emptyList(), left = left, searches = act.searches)
                    passOn()
                } else {
                    if (c.left == null) finish(act, item, fizzled = false)
                    passOn()
                    return Progress.Done
                }
            } catch (n: NeedDecision) {
                // CR 701.20a: what the step revealed before it stopped stays revealed while the decision waits
                val reveals = arcanum.engine.action.Knowledge.revealsSince(on, mark)
                val kept = arcanum.engine.casting.AfterMana.keep(on, mark)
                passOn()
                return Progress.Waiting(Pending(n.decision, c.copy(kept = kept, keptFrom = if (kept.isEmpty()) 0 else counter), reveals, n.about, act.answeredFor.toList(), n.secret, n.group, act.voting, act.separating))
            }
        }
    }

    // cr 77
    /**
     * CR 508.5a, 802.2a: "defending player" in an ability that triggered on creatures attacking several players ("whenever you attack, defending player loses 2 life")
     * is one of them, which its controller chooses before the first [step] that says it; the rest of the ability means the same one ([Evaluator.DEFENDING_PLAYER]).
     * Where a target was chosen by it ("target creature defending player controls"), it is the player that target is or belongs to.
     */
    private fun chooseDefending(scope: Scope, item: StackItem, step: Step) {
        val event = scope.event ?: return
        if (event.objects.sumOf { if (it.role == arcanum.api.EventRole.Object) it.ids.size else 0 } < 2 || scope.names[Evaluator.DEFENDING_PLAYER] != null) return
        val json = kotlinx.serialization.json.Json
        val said = json.encodeToString(arcanum.api.Players.serializer(), Evaluator.DEFENDING_ATTACKERS)
        if (said !in json.encodeToString(Step.serializer(), step)) return
        val act = scope.act
        val all = scope.players(Evaluator.DEFENDING_ATTACKERS)
        if (all.size < 2) return
        val e = scope.eval()
        val targeted = Targeting.slotsOf(act, item).filter { said in arcanum.engine.casting.Targets.written(it.slot) }.flatMap { item.targets[it.key].orEmpty() }
            .mapNotNull { ref -> when (ref) {
                is TargetRef.Player -> ref.id
                is TargetRef.Object -> if (act.state.obj(ref.id)?.zone == Zone.Graveyard) e.ownerOf(ref.id) else e.controllerOf(ref.id)
            } }
        val here = all.filterNot { act.state.player(it).lost }.ifEmpty { return }
        val among = here.filter { it in targeted }.ifEmpty { here }
        val chosen = if (among.size == 1) among.single() else (act.ask { arcanum.engine.decision.Decision.ChoosePlayer(it, scope.you, scope.self, among) } as Answer.Player).player
        require(chosen in among) { "Not a defending player: $chosen" }
        scope.names = scope.names.with(Evaluator.DEFENDING_PLAYER, NamedValue.Players(listOf(chosen)))
    }

    // dsk gaps
    /** The step that is the action of a "Do this only once each turn" ability (CR 603.2h): its first optional part, or
     * its last step when it has none. */
    private fun actionStep(steps: List<Step>): Int =
        steps.indexOfFirst { (it is Step.Pay && !it.mandatory) || it is Step.May }.takeIf { it >= 0 } ?: steps.lastIndex

    /** Whether the action [step] was taken: a payment made, a "you may" that did something, any other step done. */
    /** Whether [recorder] recorded a change since [mark], a choice made without asking aside (a host's record: nothing was done). */
    private fun changedSince(recorder: Recorder, mark: Int): Boolean = recorder.changes.subList(mark.coerceAtMost(recorder.changes.size), recorder.changes.size)
        .any { c -> (c as? arcanum.engine.change.Change.Happened)?.event?.onlyRecorded != true }

    private fun actionDone(step: Step, scope: Scope, changed: Boolean): Boolean = when (step) {
        is Step.Pay -> (step.bind?.let { scope.names[it] } as? NamedValue.Payment)?.outcome == arcanum.engine.state.PayOutcome.Paid ||
            (step.bind == null && changed)
        is Step.May -> changed
        else -> true
    }

    // ogw fix 14
    /** Runs [step], number [at] of the [steps] of a triggered mana ability that says "Do this only once each turn" (CR 603.2h, 605.4a), counting its action as taken when it was. */
    fun runCounted(scope: Scope, steps: List<Step>, at: Int, source: arcanum.engine.state.ObjectId?, origin: arcanum.engine.view.AbilityOrigin?, controller: arcanum.engine.state.PlayerId) {
        val mark = scope.act.recorder.changes.size
        Steps.run(scope, steps[at])
        if (at == actionStep(steps) && actionDone(steps[at], scope, changedSince(scope.act.recorder, mark))) actionTakenBy(scope.act, source, origin, controller)
    }

    /** Counts the action of [item]'s ability as taken this turn by its controller. */
    private fun actionTakenBy(act: Act, item: StackItem) = actionTakenBy(act, item.source, item.origin, item.controller)

    private fun actionTakenBy(act: Act, source: arcanum.engine.state.ObjectId?, origin: arcanum.engine.view.AbilityOrigin?, controller: arcanum.engine.state.PlayerId) {
        if (origin != null && source != null) arcanum.engine.trigger.Triggers.takeAction(act.recorder, source, origin, controller)
    }

    /**
     * Before the steps (CR 608.2b): targets no longer legal are left out, and a spell or ability all of whose targets
     * are illegal doesn't resolve; a triggered ability's intervening "if" is checked again (CR 603.4). Returns the names
     * the steps start with, or null when it was removed instead.
     */
    private fun start(act: Act, item: StackItem, fizzles: () -> Unit): Bindings? {
        val source = selfOf(item)
        // reaudit cr 13, CR 112.2, 608.2b: targets are checked for the spell's controller now (a player who gained control of it)
        val controller = controllerOf(act, item)
        // cr 77: a "defending player" chosen for the ability that created this one isn't this one's
        var names = if (Evaluator.DEFENDING_PLAYER in item.names.values) Bindings(item.names.values - Evaluator.DEFENDING_PLAYER) else item.names
        item.announced.forEach { (name, value) -> names = names.with(name, NamedValue.Number(value)) }
        var anyTargets = false
        var anyLegal = false
        // A slot's filter may name another slot's target ("artifact card in that player's graveyard")
        val chosenNames = item.targets.entries.fold(item.names) { n, (k, v) -> n.with(k, NamedValue.Targets(v)) }
        // gtc: a mode's slot kept as "name@position" is checked against that mode's slot (a fused spell's halves, CR 702.102d); mh3 fixes: an Aura
        // spell's enchant target is checked for legality too, not only that it still exists (CR 608.3b, 303.4a)
        val slots = Targeting.slotsOf(act, item).associateBy { it.key }
        item.targets.forEach { (slotName, chosen) ->
            if (chosen.isEmpty()) return@forEach
            anyTargets = true
            // Repeated modes keep their slots as "name@position" (casting's targetKey): bound under the name too
            val baseName = slotName.substringBefore('@')
            val slotOf = slots[slotName]
            val slot = slotOf?.slot
            // cr 34, CR 700.2d, 702.47d: a slot of a mode or a spliced card reads those of its own part by their names
            val read = if (slotOf?.modePosition == null) chosenNames
                else arcanum.engine.casting.Targets.others(slotOf, slots.values.toList(), item.targets).entries.fold(chosenNames) { n, (k, v) -> n.with(k, NamedValue.Targets(v)) }
            val chosenFor = item.targetPlayers[slotName]
            val legal = chosen.filterIndexed { i, ref ->
                if (slot == null) when (ref) {
                    is TargetRef.Object -> act.state.obj(ref.id) != null || ref.id in act.state.stackItems
                    is TargetRef.Player -> !act.state.player(ref.id).lost
                } else Targeting.legal(act, slot, ref, controller, source, read, item, chosenFor?.getOrNull(i))
            }
            if (legal.isNotEmpty()) anyLegal = true
            names = names.with(slotName, NamedValue.Targets(legal))
            // cr 54, CR 608.2b, c: "if both targets are still legal"
            if (legal.size < chosen.size) names = names.with(Evaluator.TARGETS_LEGAL_PREFIX + slotName, NamedValue.Number(0))
            if (baseName != slotName && names[baseName] == null) names = names.with(baseName, NamedValue.Targets(legal))
        }
        // cr 03, CR 702.103c: a copy of a bestowed Aura spell is one too, by its own cast facts (it has no card)
        val bestowedCopy = item.kind is StackItemKind.SpellCopy && item.cast?.alternative?.keyword == arcanum.api.Keyword.Bestow.Kind
        if (anyTargets && !anyLegal && (act.state.obj(item.id)?.bestowed == true || bestowedCopy)) {
            // CR 702.103e, 608.3b: a bestowed Aura spell whose target is illegal resolves as a creature spell (a copy becomes a token, 608.3f)
            if (bestowedCopy) act.record(Change.StackItemUpdated(item, item.copy(cast = item.cast?.copy(alternative = null))))
            else arcanum.engine.sba.StateBasedActions.Bestow.cease(act, item.id)
        } else if (anyTargets && !anyLegal && (act.state.obj(item.id)?.let { arcanum.engine.mutate.Mutate.mutating(it) } == true ||
                arcanum.engine.mutate.Mutate.mutatingCopy(item))) {
            // CR 702.140b: a mutating creature spell whose target is illegal resolves as a creature spell
        } else if (anyTargets && !anyLegal) {
            // CR 608.2b: it doesn't resolve; a spell goes to its owner's graveyard
            fizzles()
            return null
        }
        val e = act.evaluator(Context(controller, source, names, event = item.event, stackItem = item))
        (item.ability as? Ability.Triggered)?.interveningIf?.let { condition ->
            if (!e.holds(condition)) {
                act.record(Change.StackItemRemoved(item, act.state.stack.indexOf(item.id), emptyList()))
                return null
            }
        }
        // "If this is the second time this ability has resolved this turn" counts this resolution
        item.origin?.let { origin ->
            val turn = act.state.turn.number
            val key = origin.key
            val o = act.state.obj(source)
            if (o == null) {
                // cr 63, CR 113.7a: the source has left, which changes nothing about the ability: its resolutions and activations this turn are the turn's events
                var resolved = 1
                var activated = 0
                act.state.eventsOf(turn).forEach { c ->
                    if (c is Change.StackItemRemoved && Meaning.Resolved in c.meanings && c.item.source == source && c.item.origin?.key == key) resolved++
                    val use = (c as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.Activated
                    if (use != null && use.source == source && use.ability == key) activated++
                }
                names = names.with(Evaluator.USES_RESOLVED, NamedValue.Number(resolved)).with(Evaluator.USES_ACTIVATED, NamedValue.Number(activated))
                return@let
            }
            val count = (o.uses.resolutions.firstOrNull { it.key == key && it.turn == turn }?.count ?: 0) + 1
            val resolutions = o.uses.resolutions.filterNot { it.key == key && it.turn == turn } + TurnCount(key, turn, count)
            act.record(arcanum.engine.change.Changes.uses(act.state, source, o.uses.copy(resolutions = resolutions)))
            names = names.with(Evaluator.USES_RESOLVED, NamedValue.Number(count))
            val activated = o.uses.activations.firstOrNull { it.key == key && it.turn == turn }?.count ?: 0
            names = names.with(Evaluator.USES_ACTIVATED, NamedValue.Number(activated))
        }
        return names
    }

    /**
     * blb: CR 702.174c: a player gives a gift as an instant or sorcery spell they control whose gift was promised
     * resolves, or as the gift trigger of a permanent they control resolves (the triggered ability of the gift keyword's
     * expansion, [arcanum.api.KeywordExpansions]).
     */
    private fun givesGift(act: Act, item: StackItem): Boolean {
        if (item.kind == StackItemKind.Spell || item.kind is StackItemKind.SpellCopy) {
            val types = act.view()[item.id]?.characteristics?.types.orEmpty()
            if (types.none { it == arcanum.api.CardType.Instant || it == arcanum.api.CardType.Sorcery }) return false
            val facts = item.cast ?: act.state.obj(item.id)?.cast ?: return false
            return facts.paid.any { it.keyword == arcanum.api.Keyword.Gift.Kind && it.times > 0 }
        }
        // cr 19: known by the gift trigger's own intervening if, wherever its source is by now: a token that has ceased to exist too (CR 704.5d, 608.2h)
        val paid = (item.ability as? arcanum.api.Ability.Triggered)?.interveningIf as? arcanum.api.Condition.Paid ?: return false
        return item.origin is arcanum.engine.view.AbilityOrigin.Expansion && paid.keyword == arcanum.api.Keyword.Gift.Kind
    }

    /** tla: whether [item] is the triggered ability of a firebending keyword's expansion (CR 702.189a), printed, granted or
     * (cr 37) gained with all of another object's triggered abilities. */
    private fun isFirebending(item: StackItem): Boolean {
        val origin = generateSequence(item.origin) { (it as? arcanum.engine.view.AbilityOrigin.Borrowed)?.origin }.lastOrNull()
        if (origin !is arcanum.engine.view.AbilityOrigin.Expansion) return false
        val ability = item.ability as? arcanum.api.Ability.Triggered ?: return false
        val add = (ability.instructions.steps.singleOrNull() as? arcanum.api.Step.Do)?.effect as? arcanum.api.Effect.AddMana ?: return false
        val kind = add.mana.kind as? arcanum.api.ManaKind.Fixed ?: return false
        return add.mana.keptUntil == arcanum.api.Duration.EndOfCombat && kind.mana == arcanum.api.ManaCost.parse("{R}") &&
            ability.trigger == arcanum.api.Trigger.On(arcanum.api.EventPattern.Attack(arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self)))
    }

    /**
     * The item leaves the Stack (CR 608.2n): an instant or sorcery card goes to its owner's graveyard (or where its
     * permission says, flashback CR 702.34a); a permanent spell enters the battlefield under its controller's control,
     * an Aura attached to what it targeted (CR 608.3, 303.4f); abilities and copies just leave.
     */
    internal fun finish(act: Act, item: StackItem, fizzled: Boolean) {
        // sos: paradigm reads which names resolved earlier this game (CR 702.192a): counted once the spell has finished resolving
        val resolvedNames = if (fizzled || (item.kind != StackItemKind.Spell && item.kind !is StackItemKind.SpellCopy)) emptyList()
            else act.view()[item.id]?.characteristics?.name?.split(" // ").orEmpty()
        // reaudit cr 13, CR 112.2: resolved by its controller as it resolves
        val resolver = controllerOf(act, item)
        finishLeaving(act, item, fizzled)
        resolvedNames.forEach { name ->
            val key = arcanum.engine.query.Evaluator.resolvedKey(name)
            val before = act.state.ledgers[resolver]?.get(key) ?: 0
            act.record(Change.Ledger(resolver, key, before, before + 1))
        }
    }

    /** dmr sweep: the delayed triggered abilities the resolving permanent spell's static abilities create as the permanent it becomes
     * enters ([Mechanic.DelayedTriggerAsEnters], CR 608.3g: dash, blitz, warp), read from the spell, controlled by its controller as it resolves
     * (CR 603.7d); "this" in them is the spell, [arcanum.api.Objects.SelfAfter] the permanent. Each is made with its timestamp once the
     * permanent has entered. cr 28, CR 608.3f, 707.10: for a copy of a spell too, whose token isn't its next object, so that is named to them. */
    private fun delayedAsEnters(act: Act, item: StackItem): List<(Long, ObjectId) -> Change> {
        val wanted = act.view()[item.id]?.characteristics?.abilities.orEmpty().flatMap { inst ->
            (inst.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.DelayedTriggerAsEnters>().map { Triple(inst.origin, inst.ability, it) } }
        if (wanted.isEmpty()) return emptyList()
        val controller = controllerOf(act, item)
        val snapshot = act.snapshot(item.id)
        // cr 49, CR 702.152b: the condition of a keyword's own ability (its cost was paid) is about that instance of the keyword
        return wanted.filter { (origin, _, m) -> m.condition?.let { act.evaluator(Context(controller, item.id, origin = origin)).holds(it) } ?: true }.map { (_, ability, m) -> { ts: Long, entered: ObjectId ->
            Change.DelayedTriggerAdded(arcanum.engine.state.DelayedTrigger(
                id = arcanum.engine.state.EffectId("D$ts"), trigger = m.trigger, instructions = m.instructions, source = item.id,
                controller = controller, timestamp = ts, createdTurn = act.state.turn.number, snapshots = listOfNotNull(snapshot),
                names = if (item.kind is StackItemKind.SpellCopy) Bindings.EMPTY.with(arcanum.engine.query.Evaluator.SELF_AFTER, NamedValue.Objects(listOf(entered))) else Bindings.EMPTY,
                // ths fixes 2, CR 603.7a
                text = m.text ?: arcanum.engine.decision.Texts.delayedTrigger(ability, m.trigger)))
        } }
    }

    /** What the creature returned for the sneak cost of [item] attacked (CR 702.190b), or null when that is gone. */
    private fun sneakTarget(act: Act, item: StackItem): TargetRef? = (item.names[arcanum.api.KeywordExpansions.SNEAK_RETURNED] as? NamedValue.Objects)?.ids
        ?.let { returned -> arcanum.engine.combat.Combat.lastTarget(act.state, returned) }

    // cr 55
    /** What the permanent that permanent spell [item] becomes keeps of the objects its costs were paid with (CR 400.7d), a copy of it those of the original
     * (CR 707.10): cards a cost kept for it (ecl: "the exiled card", CR 607.2a) and the names a keyword's cost made (spm: "the returned creature" of
     * web-slinging). */
    private fun memoryOf(item: StackItem): Bindings = Bindings(item.names.values.filterKeys { it.startsWith(arcanum.engine.casting.Payment.REMEMBERED) }
        .mapKeys { it.key.removePrefix(arcanum.engine.casting.Payment.REMEMBERED) } +
        item.names.values.filterKeys { it in arcanum.api.KeywordExpansions.COST_NAMES })

    private fun finishLeaving(act: Act, item: StackItem, fizzled: Boolean) {
        val meaning = if (fizzled) Meaning.Fizzled else Meaning.Resolved
        // reaudit cr 13, CR 112.2: its controller as it resolves, and what it does as theirs (before it leaves the Stack)
        val cause = causeOf(act, item)
        // cr 50, CR 725.1b: the spell that ended the turn has been exiled with everything else on the Stack ([Effect.EndTurn]): none of its later instructions (cipher, epic, paradigm)
        // are followed, and nothing it does as it finishes resolving (an Adventure, an Omen, the graveyard) happens
        if (!fizzled && act.state.turn.endingTurn && item.kind == StackItemKind.Spell) {
            act.record(Change.StackItemRemoved(item, null, listOf(meaning)))
            if (act.state.obj(item.id) != null) Actions.move(act, null, listOf(PlannedMove(item.id, Zone.Exile, meanings = listOf(Meaning.Exiled))))
            return
        }
        // CR 702.50a: epic's spell abilities, the last of the spell's instructions
        if (!fizzled) arcanum.engine.epic.Epic.resolves(act, item, cause.controller)
        // cr 37, CR 702.192a: paradigm's spell abilities, of a copy of the spell too
        val paradigm = !fizzled && arcanum.engine.paradigm.Paradigm.resolves(act, item, cause.controller)
        val card = act.state.obj(item.id)
        if (!fizzled && givesGift(act, item)) act.record(Change.Happened(arcanum.engine.change.GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.GiveGift, cause.controller)))
        // ltr chunk 13: CR 715.2c: the final chapter ability of a Saga resolved
        if (!fizzled) (item.ability as? Ability.Triggered)?.trigger?.let { it as? arcanum.api.Trigger.Chapter }?.let { chapter ->
            val saga = item.source ?: return@let
            val final = (act.view()[saga]?.characteristics ?: arcanum.engine.query.Lki.find(act.state, saga)?.characteristics)?.abilities.orEmpty()
                .mapNotNull { ((it.ability as? Ability.Triggered)?.trigger as? arcanum.api.Trigger.Chapter)?.chapters?.maxOrNull() }.maxOrNull()
            val number = item.event?.amount
            if (final != null && (number == final || (number == null && final in chapter.chapters)))
                act.record(Change.Happened(arcanum.engine.change.GameEvent.FinalChapterResolved(saga)))
        }
        // tla: CR 702.189b: a firebending ability its controller controls resolved
        if (!fizzled && isFirebending(item)) act.record(Change.Happened(arcanum.engine.change.GameEvent.KeywordActionDone(arcanum.api.KeywordActionKind.Firebend, item.controller)))
        if (item.kind is StackItemKind.SpellCopy && !fizzled && card == null) {
            // CR 707.10f, 608.3f: a copy of a permanent spell becomes a token permanent as it resolves
            val c = act.view()[item.id]?.characteristics
            val values = arcanum.engine.view.Copiable(act.state).forToken(item.id)?.takeIf { it.faces.isNotEmpty() }
            if (c != null && values != null && PERMANENT_TYPES.any { c.isType(it) }) {
                // cr 48, CR 400.7b, 702.140f: first what static abilities gave it, which the permanent it merges with keeps too
                arcanum.engine.casting.KeptGrants.asItResolves(act.recorder, item.id, becomes = item.id, item.controller)
                // cr 14, CR 702.140c, 707.10: a copy of a mutating creature spell with a legal target merges with it instead
                if (arcanum.engine.mutate.Mutate.mutatingCopy(item) && arcanum.engine.mutate.Mutate.resolveCopy(act, item, values, cause.controller)) return
                val attachTo = if (c.subtypes.any { it.name == "Aura" }) item.targets.values.flatten().firstOrNull() else null
                val delayed = delayedAsEnters(act, item)
                act.record(Change.StackItemRemoved(item, act.state.stack.indexOf(item.id), listOf(meaning)))
                // CR 110.2b, 111.13: under the player who put the copy on the Stack by default; an effect that gave another player control of
                // it, or changed it, goes on applying to the token ([Actions.createTokensTogether])
                // cr 37, CR 707.10, 702.190b: the copy's sneak cost was paid too, with the creature returned for the original
                val sneaked = item.cast?.alternative?.keyword == arcanum.api.Keyword.Sneak.Kind
                val attacking = if (sneaked) sneakTarget(act, item) else null
                val tokens = Actions.createTokens(act, cause, values, 1, cause.controller, tapped = sneaked, attachTo = attachTo,
                    fromSpellCopy = item.cast, defaultController = item.controller, attacking = attacking?.let { to -> { _ -> to } }, memory = memoryOf(item))
                tokens.forEach { token ->
                    if (act.state.obj(token)?.zone == Zone.Battlefield) delayed.forEach { act.record(it(act.state.nextTimestamp(), token)) } }
                return
            }
        }
        if (item.kind != StackItemKind.Spell || card == null) {
            act.record(Change.StackItemRemoved(item, act.state.stack.indexOf(item.id).takeIf { it >= 0 && card == null }, listOf(meaning)))
            return
        }
        val c = act.view()[item.id]?.characteristics
        val permanent = c != null && PERMANENT_TYPES.any { c.isType(it) }
        if (permanent && !fizzled) (item.id as? ObjectId.Card)?.let {
            arcanum.engine.casting.KeptGrants.asItResolves(act.recorder, it, becomes = it.next(), item.controller) }
        act.record(Change.StackItemRemoved(item, null, listOf(meaning)))
        if (permanent && !fizzled) {
            // CR 702.140c: a mutating creature spell with a legal target merges with it instead of entering
            if (arcanum.engine.mutate.Mutate.mutating(card) && arcanum.engine.mutate.Mutate.resolve(act, item, card, cause.controller)) return
            val attachTo = if (c.subtypes.any { it.name == "Aura" }) item.targets.values.flatten().firstOrNull() else null
            // msh: sneak (CR 702.190b): tapped and attacking what the returned creature attacked
            val sneaked = card.castOrNone.alternative?.keyword == arcanum.api.Keyword.Sneak.Kind
            val attacking = if (sneaked) sneakTarget(act, item) else null
            // CR 708.4: a face-down spell enters face down
            val delayed = delayedAsEnters(act, item)
            // CR 608.3a, 110.2b: under the spell's controller: the player who put it on the Stack by default, and an effect that gave another
            // player control of the spell (or changed it) goes on applying to the permanent (CR 400.7a; Effects.applyMechanics follows it)
            val entered = Actions.move(act, null, listOf(PlannedMove(item.id, Zone.Battlefield, controller = cause.controller, defaultController = item.controller,
                meanings = listOf(Meaning.Resolved), attachTo = attachTo, faceDown = card.faceDown, tapped = sneaked, attacking = attacking, memory = memoryOf(item))))[item.id]
            if (entered != null && act.state.obj(entered)?.zone == Zone.Battlefield) delayed.forEach { act.record(it(act.state.nextTimestamp(), entered)) }
            // ori sweep, CR 608.3e: one that can't be put onto the battlefield goes to its owner's graveyard
            if (act.state.obj(item.id)?.zone == Zone.Stack) Actions.move(act, cause, listOf(PlannedMove(item.id, Zone.Graveyard, meanings = listOf(meaning))))
            return
        }
        // cr 37, CR 702.192a: "Exile this spell", an instruction of its own: nothing replaces a move to the graveyard, as it never goes there
        if (paradigm) {
            Actions.move(act, cause, listOf(PlannedMove(item.id, Zone.Exile, meanings = listOf(meaning))))
            return
        }
        // CR 608.2n, frf sweep: it sets out for its owner's graveyard, and flashback's exile (CR 702.34a), an Adventure's ([Actions.asItResolves]) and any
        // other effect sending it elsewhere are replacements its controller orders (CR 616.1e)
        Actions.move(act, null, listOf(PlannedMove(item.id, Zone.Graveyard, meanings = listOf(meaning))))
    }

    private val PERMANENT_TYPES = listOf<CardType>(CardType.Artifact, CardType.Battle, CardType.Creature, CardType.Enchantment,
        CardType.Land, CardType.Planeswalker)
}
