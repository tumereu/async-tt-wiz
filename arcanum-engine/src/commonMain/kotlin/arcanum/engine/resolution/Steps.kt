package arcanum.engine.resolution

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Modification
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.engine.CardSupport
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Cause
import arcanum.engine.action.PlannedMove
import arcanum.engine.action.Replacement
import arcanum.engine.change.Change
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PayOutcome
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TriggerEvent
import arcanum.engine.view.Subtypes

/** Zone changes collected to happen as one event (CR 608.2c, 608.2e): [moves], binding [postBind] in [scope]. Token creations
 * ([tokens], CR 608.2f) collected likewise are created as one event, then bound to [tokenBind]. */
internal class Batched(
    val scope: Scope, val moves: List<PlannedMove>, val postBind: String?, val noRegeneration: Boolean = false,
    val tokens: List<Actions.TokenRequest> = emptyList(), val tokenBind: String? = null,
    /** khm fixes: the rest of the move's effect, once its objects have moved (what each became). */
    val then: ((arcanum.engine.action.Moved) -> Unit)? = null,
    /** cr 32: a destruction's name for the permanents destroyed "this way", as they were: only those that moved (CR 608.2c, 702.12b). */
    val destroyed: String? = null,
    // cr 64
    /** The spells and abilities countered (CR 701.6a): they leave the Stack at once, [moves] then putting the spells' cards into graveyards. */
    val countered: List<ObjectId> = emptyList(),
) {
    // cr 58
    /** Whose investigation makes these tokens and how many times that player investigated before in the same batch: each time is an event of its own,
     * after the one before (CR 701.16a). */
    var investigated: Pair<PlayerId, Int>? = null
    /** What is done with the tokens once they are created. */
    var created: ((List<ObjectId>) -> Unit)? = null
}

/**
 * Where a resolution (or a replacement's instructions, or "as enters" steps) is: [cause] says who "you" and "this"
 * are, [names] what was bound so far (targets, announced values, earlier binds), [event] the triggering or replaced
 * event, [actor] who performs the current steps (the player of a "may" or a loop over players). [batch] collects zone
 * changes that happen as one event. [entering] is the object an "as enters" step changes (CR 614.12).
 */
internal class Scope(
    val act: Act,
    val cause: Cause,
    var names: Bindings,
    val event: TriggerEvent?,
    var actor: PlayerId = cause.controller,
    var batch: MutableList<Batched>? = null,
    var entering: PlannedMove? = null,
    // cr 33
    /** The board with [entering] as it will exist on the battlefield (CR 614.12), which its "as enters" steps read; null: as it is now. */
    val seen: ((PlannedMove) -> arcanum.engine.query.Board)? = null,
    // cr 64
    /** What [arcanum.api.Objects.Granter] means while a cost is paid, which has no Stack item in [cause]: the object whose effect gave the ability (CR 701.3d). */
    val granter: ObjectId? = null,
) {
    /** emn fixes: the controller of the spell or ability causing a sacrifice or discard now, for "spells and abilities your opponents control can't cause you to
     * sacrifice permanents (discard cards)" ([arcanum.engine.action.Actions.cantBeSacrificed], [arcanum.engine.action.Actions.cantBeMadeToDiscard]). The costs
     * it contains ("you may [X]. If you do", "unless [player] [X]", ward) are its instructions too, which their payer carries out (CR 118.1, 118.12), so one that
     * includes what it can't cause can't be paid (CR 614.17b). Another player's than [cause]'s for a cost to attack or block that player's ability asks. */
    var causedBy: PlayerId = cause.controller

    val you: PlayerId get() = cause.controller
    val self: ObjectId? get() = cause.source

    // cr 59
    /** What already leaves its zone in the event being put together ([batch]): it can't be chosen for another part of it. */
    val leaving: Set<ObjectId> get() = batch?.flatMapTo(HashSet()) { b -> b.moves.map { it.id } }.orEmpty()

    fun eval(dividedShare: Int? = null): Evaluator = Evaluator(entering?.let { m -> seen?.invoke(m) } ?: act.board(), Context(
        you = cause.controller, self = entering?.id ?: cause.source, names = names, event = event, stackItem = cause.item,
        dividedShare = dividedShare, granter = granter,
    ))

    /** The objects [o] means now; "[n] of them at random" is a random pick the host answers (CR 701.20c, D25), made among those that are [able]. */
    fun objects(o: arcanum.api.Objects, able: (ObjectId) -> Boolean = { true }): List<ObjectId> {
        if (o !is arcanum.api.Objects.Random) return eval().objects(o)
        val among = objects(o.of).filter(able)
        val n = value(o.count).coerceAtLeast(0)
        return if (among.size <= n) among else act.randomObjects(actor, self, among, n)
    }
    // reaudit cr 17
    /** The objects [o] means now that an effect can do something to: not a phased-out permanent, however it is named ("it", "this creature";
     * CR 702.26b: it's treated as though it doesn't exist). */
    fun affected(o: arcanum.api.Objects): List<ObjectId> = objects(o).filter { act.state.obj(it)?.phasedOut != true }

    /** The players [p] names, several in turn order from the active player (CR 101.4), in whatever order they were targeted or bound. */
    fun players(p: arcanum.api.Players): List<PlayerId> = eval().players(p).let { all ->
        if (all.size < 2) return all
        val order = act.state.apnap()
        all.sortedBy { player -> order.indexOf(player).let { if (it < 0) order.size else it } }
    }
    fun value(v: arcanum.api.Value): Int = eval().value(v)
    fun holds(c: arcanum.api.Condition): Boolean = eval().holds(c)

    fun bind(name: String?, value: NamedValue) {
        if (name != null) names = names.with(name, value)
    }
}

/**
 * Runs resolution steps (CR 608.2c) in order within one committed step (D31): [Step.Do] performs an effect
 * ([Effects]); the others add choices, conditions and repetition. A decision with no answer yet stops the whole
 * committed step ([arcanum.engine.action.NeedDecision]); it is redone from its start with the answers so far (D29).
 */
internal object Steps {
    fun run(scope: Scope, steps: List<Step>) = steps.forEachIndexed { i, step ->
        val batch = scope.batch
        val after = steps.drop(i + 1)
        // cr 59, CR 608.2c: what a later one of these steps reads by the name it gets as it moves can't wait for the others' moves
        if (batch != null && readLater(steps, i)) try { scope.batch = null; run(scope, step, after) } finally { scope.batch = batch }
        else run(scope, step, after)
    }

    // cr 59
    /** Whether a step after [steps]' step [i] names what that one moves as it is after the move. */
    private fun readLater(steps: List<Step>, i: Int): Boolean {
        if (i >= steps.lastIndex) return false
        fun written(step: Step) = kotlinx.serialization.json.Json.encodeToString(Step.serializer(), step)
        val names = POST_BIND.findAll(written(steps[i])).map { "\"${it.groupValues[1]}\"" }.toSet()
        return names.isNotEmpty() && steps.drop(i + 1).any { later -> written(later).let { text -> names.any { it in text } } }
    }

    /** The names steps give what they moved, in their stored form. */
    private val POST_BIND = Regex("\"postBind\":\"([^\"]+)\"")

    /** trk sweep: whether a step [after] another sacrifices the objects that one chooses, or (avr chunk 04b) picks at random, and names [bind] ("each
     * opponent sacrifices a creature"): one that can't be sacrificed can't be chosen or picked (CR 608.2d, 701.21a). */
    private fun sacrificedNext(bind: String, after: List<Step>): Boolean = after.any { later ->
        // cr 22: "Sacrifice a creature, an artifact, and a land.": each choice is one of those sacrificed together
        ((later as? Step.Do)?.effect as? Effect.Sacrifice)?.objects?.let { of -> val chosen = arcanum.api.Objects.Bound(bind)
            of == chosen || of is arcanum.api.Objects.Union && chosen in of.parts } == true
    }

    // cr 67
    /** The mark a step [after] [step] gives what it chooses ("suspect one of the other creatures"): what can't get it can't be chosen (CR 608.2d,
     * 701.60d; [arcanum.engine.action.Actions.canBeMarked]). */
    private fun markedNext(step: Step.Choose, after: List<Step>): arcanum.api.ObjectMark? = after.firstNotNullOfOrNull { later ->
        ((later as? Step.Do)?.effect as? Effect.Mark)?.takeIf { !it.remove && it.objects == arcanum.api.Objects.Bound(step.bind) }?.mark }

    // m14 sweep
    /** The move onto the battlefield a step [after] [step] makes of what it chooses, as the cards are, face up and attached to nothing it names: a card
     * that would stay where it is can't be chosen (CR 303.4g, 608.2d, 614.17d; [Actions.wouldNotEnter]). */
    private fun putThereNext(step: Step.Choose, after: List<Step>): Effect.Move? = after.firstNotNullOfOrNull { later ->
        ((later as? Step.Do)?.effect as? Effect.Move)?.takeIf { it.objects == arcanum.api.Objects.Bound(step.bind) } }?.takeIf { move ->
        move.to.let { it.zone == arcanum.api.Zone.Battlefield && it.attachedTo == null && !it.faceDown && !it.transformed && it.entersAs.isEmpty() } }

    /** One step on its own. [Resolution] runs a resolving spell's or ability's own steps one at a time, so the steps after one of them that chooses
     * ("that player sacrifices a creature or planeswalker of their choice. If the player can't, …") are looked up among them ([afterOwnStep]): what
     * can't be done with a choice isn't offered there either (CR 608.2d, 701.21a, 118.12). */
    fun run(scope: Scope, step: Step) = run(scope, step, after = if (step is Step.Choose || step is Step.Bind) afterOwnStep(scope, step) else emptyList())

    // avr chunk 03b
    /** The step [at] of [process] on its own, as [Resolution] runs a repeated process; returns where the process goes on, null when it has ended. */
    fun runOf(scope: Scope, process: Step.RepeatWhile, at: arcanum.engine.decision.Continuation.Repeating): arcanum.engine.decision.Continuation.Repeating? {
        run(scope, process.steps[at.step], after = process.steps.drop(at.step + 1))
        if (at.step < process.steps.lastIndex) return at.copy(step = at.step + 1)
        return at.copy(times = at.times + 1, step = 0).takeIf { it.times < REPEAT_LIMIT && scope.holds(process.condition) }
    }

    /** akh chunk 05: when [step] is one of the resolving item's own steps ([Resolution.stepsOf], the same step objects), those after it. */
    private fun afterOwnStep(scope: Scope, step: Step): List<Step> {
        val steps = scope.cause.item?.let { Resolution.stepsOf(it) } ?: return emptyList()
        val i = steps.indexOfFirst { it === step }
        return if (i < 0) emptyList() else steps.drop(i + 1)
    }

    /** [after]: the steps after [step] in the same list, which say what a choice is for. */
    private fun run(scope: Scope, step: Step, after: List<Step>) {
        // cr 29, CR 104.1: the game ends at once when a player wins or all but one have lost: no instruction after that is followed
        if (arcanum.engine.setup.GameEnd.over(scope.act.state)) return
        // What the step's changes are made by, for history (D33): this scope's source and Stack item
        val recorder = scope.act.recorder
        val outer = recorder.by
        recorder.by = causedBy(scope, outer)
        try {
            // cr 46, CR 603.2, 603.10d: control of a permanent changed as an earlier instruction was followed, whatever this one does to it (after
            // the last instruction the state-based actions' check notices it)
            if (scope.batch == null && scope.entering == null) {
                arcanum.engine.sba.ControlChanges.notice(recorder)
                // cr 54, CR 702.145c, f: and a daybound or nightbound permanent the instruction before left with the wrong face up transforms
                arcanum.engine.turn.DayNight.atOnce(scope.act)
            }
            when (step) {
                is Step.Choose -> choose(scope, step, after)
                is Step.Bind -> name(scope, step, after)
                else -> runStep(scope, step)
            }
        } finally {
            recorder.by = outer
        }
    }

    private fun causedBy(scope: Scope, outer: arcanum.engine.change.CausedBy?): arcanum.engine.change.CausedBy {
        val cause = scope.cause
        val source = scope.entering?.id ?: cause.source
        if (outer != null && outer.source == source && outer.item == cause.item?.id && outer.controller == cause.controller) return outer
        val name = source?.let { scope.act.view()[it]?.characteristics?.name }
            ?: cause.item?.snapshots?.firstOrNull { it.id == source }?.characteristics?.name
        return arcanum.engine.change.CausedBy(source, name, cause.controller, cause.item?.id)
    }

    private fun runStep(scope: Scope, step: Step) {
        val act = scope.act
        when (step) {
            is Step.Do -> {
                // snc: the counters one instruction puts on several objects are one event (CR 122.6, 603.2c)
                act.recorder.countersTogether { Effects.perform(scope, step.effect) }
                // hob: names the spell's own replacement bound as this effect's event was replaced (CR 614.15)
                if (act.ownInsteadBinds.isNotEmpty()) {
                    act.ownInsteadBinds.forEach { (name, value) -> scope.bind(name, value) }
                    act.ownInsteadBinds.clear()
                }
            }
            // CR 608.2c: the steps' zone changes happen at once
            is Step.Simultaneously -> act.recorder.atOnce { act.recorder.countersTogether { together(scope) { run(scope, step.steps) } } }
            is Step.Bind -> name(scope, step, emptyList())
            // CR 107.3i, 608.2h
            is Step.BindValue -> scope.bind(step.bind, NamedValue.Number(scope.value(step.value)))
            is Step.Pay -> pay(scope, step)
            is Step.Modify -> modify(scope, step.modification)
            is Step.May -> {
                val player = scope.players(step.player).firstOrNull() ?: return
                if (Impossible.cantChoose(scope, player, step.steps, answerRead = false)) return
                if (act.yesNo(player, scope.self, mayText(scope, step))) withActor(scope, player) { run(scope, step.steps) }
            }
            is Step.If -> run(scope, if (scope.holds(step.condition)) step.then else step.otherwise)
            is Step.ForEach -> forEach(scope, step)
            is Step.Repeat -> {
                // Objects named in each repetition gather ("manifest dread X times, then … each of those creatures",
                // CR 701.40e: one at a time); soi fixes: players dealt damage too ([Effect.DealDamage.postBind])
                val gathered = linkedMapOf<String, NamedValue>()
                repeat(scope.value(step.times).coerceAtLeast(0)) {
                    val before = scope.names.values
                    run(scope, step.steps)
                    scope.names.values.forEach { (name, value) ->
                        if ((value is NamedValue.Objects || value is NamedValue.Targets) && before[name] != value)
                            gathered[name] = distinct(group(listOfNotNull(gathered[name], value)) ?: value)
                    }
                }
                gathered.forEach { (name, value) -> scope.bind(name, value) }
            }
            // dsk gaps: "… and repeat this process" (CR 608.2c); a process that would never end stops at a bound
            is Step.RepeatWhile -> {
                var times = 0
                do {
                    run(scope, step.steps)
                    times++
                } while (times < REPEAT_LIMIT && scope.holds(step.condition))
            }
            is Step.Choose -> choose(scope, step, emptyList())
            is Step.Vote -> vote(scope, step)
            // Text a definition couldn't express: not carried out. CardSupport.manualParts names it, so the card isn't supported
            is Step.Manual -> Unit
        }
    }

    /** Names the objects [step] does; of a random pick for a sacrifice [after] it, only permanents that can be sacrificed are picked among. */
    private fun name(scope: Scope, step: Step.Bind, after: List<Step>) {
        val sacrificing = step.objects is arcanum.api.Objects.Random && sacrificedNext(step.bind, after)
        val ids = scope.objects(step.objects) { !(sacrificing && arcanum.engine.action.Actions.cantBeSacrificed(scope.act, it, scope.causedBy)) }
        scope.bind(step.bind, NamedValue.Objects(ids, merged = scope.eval().mergedMoved(step.objects)))
    }

    /** [group] with each object and player once. */
    private fun distinct(group: NamedValue): NamedValue = when (group) {
        is NamedValue.Objects -> group.copy(ids = group.ids.distinct())
        is NamedValue.Targets -> NamedValue.Targets(group.refs.distinct())
        else -> group
    }

    // vcube
    /** CR 701.38a: each player votes in turn order from [Step.Vote.startingWith]; the votes given are open to the players still to vote
     * ([Act.voting]), and are recorded together once all are in. Voting isn't targeting (CR 115.10a). cr 66: votes given before a player left the
     * game stand as they were given, theirs and those for what left with them too (CR 800.4i). */
    private fun vote(scope: Scope, step: Step.Vote) {
        val act = scope.act
        val first = scope.players(step.startingWith).firstOrNull() ?: scope.you
        fun words(theirs: Boolean) = arcanum.engine.decision.ChoiceQuestion.vote(scope.cause.words, theirs)
        val votes = act.chosenAlready(scope.self, setOf(words(true), words(false))).map { (voter, chosen) -> arcanum.engine.decision.Vote(voter, chosen.single()) }.toMutableList()
        val toVote = act.state.playersFrom(first) - votes.map { it.voter }.toSet()
        val voters = votes.map { it.voter } + toVote
        val e = scope.eval()
        val options = e.inZonesOf(step.among).filter { act.state.obj(it) != null && e.matches(step.among, it) }
        if (options.isNotEmpty()) toVote.forEach { voter ->
            act.voting = arcanum.engine.decision.Voting(voters, votes.toList())
            // The card's "you" is the player it works for, another than the voter then
            val theirs = voter != scope.you
            val chosen = act.chooseObjects(voter, scope.self, options, 1, 1, words(theirs),
                they = if (theirs) listOf(scope.you) else emptyList()).single()
            votes += arcanum.engine.decision.Vote(voter, chosen)
        }
        act.voting = null
        votes.forEach { act.record(Change.Happened(arcanum.engine.change.GameEvent.Voted(it, e.characteristics(it.choice)?.name))) }
        scope.bind(step.bind, NamedValue.Objects(votes.map { it.choice }))
    }

    /** Runs [block] with [Act.askingSecretly] set when [secret] (a "secretly choose", [Step.Choose.secret]). */
    private inline fun <T> secretly(act: Act, secret: Boolean, block: () -> T): T {
        if (!secret) return block()
        val outer = act.askingSecretly
        act.askingSecretly = true
        try { return block() } finally { act.askingSecretly = outer }
    }

    /** The memory key prefix of the names a [Choice.CardNameAmong] chose before (mh2). */
    private const val CHOSEN_NAMES = "\$chosen-names:"

    /** The most times a [Step.RepeatWhile] repeats in one resolution. */
    const val REPEAT_LIMIT = 1000

    /** The prompt of an optional step (API review 3): its sentence of the resolving ability's printed text. */
    private fun mayText(scope: Scope, step: Step): String {
        // frf chunk 04b: asked after the spell that says it has resolved (a prevention effect's "you may", CR 615.5): the step has its words
        (step as? Step.May)?.text?.let { return it }
        val ability = scope.cause.words
        // A printed "you may cast" of an ability without text of its own (an overloaded spell's "each" version) names the card too, never
        // the stand-in "You may: cast"
        if (!arcanum.engine.decision.Texts.printedMay(ability, step) || arcanum.engine.decision.Texts.sentencesOf(ability) == null)
            castText(scope, step)?.let { return it }
        return arcanum.engine.decision.Texts.may(ability, step)
    }

    /** The question of a cast a keyword action offers (discover, CR 701.57a: "you may cast it without paying its mana cost"),
     * naming the card: the ability's own "you may" sentence asks something else. */
    private fun castText(scope: Scope, step: Step): String? {
        val inner = when (step) { is Step.Pay -> step.steps; is Step.May -> step.steps; else -> return null }
        val cast = (inner.singleOrNull() as? Step.Do)?.effect as? arcanum.api.Effect.Cast ?: return null
        val e = scope.eval()
        val names = scope.objects(cast.objects).mapNotNull { e.characteristics(it)?.name }.ifEmpty { return null }
        return "Cast ${names.joinToString(" and ")}${if (cast.withoutPaying) " without paying its mana cost" else ""}?"
    }

    internal fun withActor(scope: Scope, player: PlayerId, block: () -> Unit) {
        val saved = scope.actor
        scope.actor = player
        try { block() } finally { scope.actor = saved }
    }

    /** Runs [block] with its zone changes collected, then makes them one event (CR 608.2c, 608.2e). */
    fun together(scope: Scope, block: () -> Unit) {
        if (scope.batch != null) return block()
        val batch = mutableListOf<Batched>()
        scope.batch = batch
        // cr 62: what the players tap or untap meanwhile becomes so together (CR 608.2f, 603.2c)
        try { scope.act.recorder.tapsTogether(block) } finally { scope.batch = null }
        flush(scope.act, scope.cause, batch)
    }

    fun flush(act: Act, cause: Cause, batch: List<Batched>) {
        if (batch.isEmpty()) return
        // CR 608.2f: the tokens "for each" creates are created at once, one event ("one or more tokens enter" triggers once)
        // cr 58, CR 701.16a, 608.2f: but the Clues of players who each investigate twice are created one time after another, each time for all of them
        batch.filter { it.tokens.isNotEmpty() }.groupBy { it.investigated?.second ?: 0 }.entries.sortedBy { it.key }.forEach { (_, creating) ->
            val created = Actions.createTokensTogether(act, cause, creating.flatMap { it.tokens })
            var at = 0
            creating.forEach { b ->
                val ids = created.subList(at, at + b.tokens.size).flatten()
                at += b.tokens.size
                b.scope.bind(b.tokenBind, NamedValue.Objects(ids))
                b.created?.invoke(ids)
            }
        }
        val moving = batch.filter { it.tokens.isEmpty() }
        if (moving.isEmpty()) return
        Effects.takeOffStack(act, moving.flatMap { it.countered })
        val moved = Actions.move(act, cause, moving.flatMap { it.moves }, noRegeneration = moving.any { it.noRegeneration })
        moving.forEach { b ->
            b.destroyed?.let { name -> b.scope.bind(name, NamedValue.Objects(b.moves.map { it.id }.filter { it in moved })) }
            b.scope.bind(b.postBind, moved.named(b.moves.map { it.id }))
        }
        moving.forEach { b -> b.then?.invoke(moved) }
    }

    /**
     * "For each …" (CR 608.2c, 608.2e): once per object or player in turn order. [Step.ForEach.together]: step by step,
     * every player makes that step's choices in turn order, then the step happens for all at once (CR 101.4). Names bound
     * inside are one per value; afterwards each is the group of all of them.
     */
    private fun forEach(scope: Scope, step: Step.ForEach) {
        val values: List<NamedValue> = when (val each = step.each) {
            is Each.Objects -> scope.objects(each.objects).let { ids ->
                // inr chunk 09: "For each creature, its controller sacrifices it unless …" together: the controllers choose in turn order (CR 101.4)
                if (!step.together) ids else {
                    val board = scope.act.board()
                    val order = scope.act.state.playersFrom(scope.act.state.turn.active)
                    ids.sortedBy { id -> board.controller(id)?.let { order.indexOf(it) } ?: order.size }
                }
            }.let { ids ->
                // cr 04, CR 713.8c, e: the cards one merged or melded permanent became are one object that moved, the same done to each of them
                if (scope.eval().mergedMoved(each.objects) && step.steps.none(::casts)) arcanum.engine.query.Merges.units(scope.act.state, ids) else ids.map { listOf(it) }
            }.map { NamedValue.Objects(it, merged = it.size > 1) }
            is Each.Players -> {
                val players = scope.players(each.players)
                val start = step.startingWith?.let { scope.players(it).firstOrNull() } ?: scope.act.state.turn.active
                scope.act.state.playersFrom(start).filter { it in players }.map { NamedValue.Players(listOf(it)) }
            }
        }
        val outer = scope.names
        val scopes = values.map { v ->
            Scope(scope.act, scope.cause, outer.with(step.bind, v), scope.event, actorOf(scope, v), scope.batch, scope.entering, scope.seen)
        }
        val damage = (step.steps.singleOrNull() as? Step.Do)?.effect as? Effect.DealDamage
        var damageNames = emptyMap<String, NamedValue>()
        if (damage != null) {
            // rvr fixes, CR 608.2f: "each of them deals damage …" (or damage to each player, an amount each) is one action on several
            // objects or players, processed simultaneously: one damage event
            damageNames = Effects.dealDamageTogether(scopes, damage)
        } else if (step.together) {
            step.steps.forEachIndexed { i, s -> stepTogether(scope, scopes.filterNot { gone(it, step) }, s, step.bind, step.steps.drop(i + 1)) }
        } else if (step.each is Each.Objects && scopes.size > 1 && step.steps.any(::casts)) {
            // rvr fixes, CR 608.2f: casting each of several objects ("for each card exiled this way, copy it, and you may cast the copy")
            // can't be done simultaneously: the resolving spell's controller chooses the order, one object at a time
            val left = values.indices.toMutableList()
            while (left.isNotEmpty()) {
                val ids = left.map { (values[it] as NamedValue.Objects).ids.single() }
                val next = if (left.size == 1) left.single()
                    else left[ids.indexOf(scope.act.chooseObjects(scope.you, scope.self, ids, 1, 1, "Choose the next card (they're cast in the order you choose)").single())]
                left -= next
                // Its order is chosen as it goes, so what comes after it isn't known: its question is about this object alone (STK-254)
                askingFor(scopes[next], step.bind, listOf(scopes[next])) { run(scopes[next], step.steps) }
            }
        } else {
            // CR 608.2f: "for each of them, create a token …": the tokens are created simultaneously, as one event; cr 14: those of "you may create"
            // too (myriad, CR 702.116a), and when more is done with each ("… that attacks that opponent this turn if able", encore, CR 702.141a), after it
            // dtk fixes 5: a number named before the tokens ([Step.BindValue]) is found with their number
            val creating = step.steps.takeWhile { createsToken(it) || it is Step.BindValue }.dropLastWhile { it is Step.BindValue }
            if (creating.isNotEmpty()) together(scope) { scopes.forEach { it.batch = scope.batch; askingFor(it, step.bind, scopes) { run(it, creating) }; it.batch = null } }
            // cr 53, CR 608.2f, h, 603.2c: counters put on each are put on them all at once, as one event, every number worked out before any is put
            val putting = step.steps.drop(creating.size).takeWhile(::putsCounters)
            putting.forEach { s ->
                val there = scopes.filterNot { gone(it, step) }
                val each = there.map { sc -> (if (s is Step.If) (if (sc.holds(s.condition)) s.then else s.otherwise) else listOf(s)).map { Effects.asResolvesNow(sc, it) } }
                scope.act.recorder.countersTogether { there.forEachIndexed { i, sc -> askingFor(sc, step.bind, scopes) { run(sc, each[i]) } } }
            }
            val rest = step.steps.drop(creating.size + putting.size)
            // cr 31, CR 701.10b, 608.2f: what each object gets first is worked out before any of them has got it
            val first = rest.firstOrNull()?.let { s -> scopes.map { Effects.asResolvesNow(it, s) } }.orEmpty()
            fun eachInTurn() = inOrder(scope, step, scopes, rest) { i, group ->
                val sc = scopes[i]
                if (!gone(sc, step)) askingFor(sc, step.bind, group) { run(sc, listOf(first[i]) + rest.drop(1)) }
            }
            // cr 62, CR 608.2f, 603.2c: tapping or untapping each is done to all of them at once
            if (rest.singleOrNull().let { it is Step.Do && (it.effect is Effect.Tap || it.effect is Effect.Untap) }) scope.act.recorder.tapsTogether(::eachInTurn)
            else if (rest.isNotEmpty()) eachInTurn()
        }
        // Names bound inside the loop become the group of all of them (CR 608.2c)
        var merged = outer
        val inner = scopes.flatMap { sc -> sc.names.values.filter { (k, v) -> k != step.bind && outer[k] != v }.keys }.distinct()
        inner.forEach { name ->
            group(scopes.mapNotNull { sc -> sc.names[name]?.takeIf { it != outer[name] } })?.let { merged = merged.with(name, it) }
        }
        damageNames.forEach { (name, value) -> merged = merged.with(name, value) }
        scope.names = merged
    }

    // cr 77
    /**
     * CR 608.2f: does [one] for each of [scopes], those of the loop [step] over objects, when it can't be done for all at once: those of one controller (or last
     * controller) after those of another, in turn order from the active player, and several of one player's in the order [scope]'s player chooses. That is asked
     * only where it can change what happens: cards revealed from one library "until they reveal a card that shares a card type with it", for objects of
     * different card types. [one] is also given those its questions are asked with, in their order ([askingFor]): itself alone where that is chosen as it goes (STK-259).
     */
    private fun inOrder(scope: Scope, step: Step.ForEach, scopes: List<Scope>, steps: List<Step>, one: (Int, List<Scope>) -> Unit) {
        if (step.each !is Each.Objects || scopes.size < 2) return scopes.indices.forEach { one(it, scopes) }
        val bound = Objects.Bound(step.bind)
        val turnOrder = scope.act.state.playersFrom(scope.act.state.turn.active)
        val byPlayer = scopes.indices.groupBy { i -> scopes[i].eval().players(Players.ControllerOf(bound)).firstOrNull()?.let { turnOrder.indexOf(it) }?.takeIf { it >= 0 } ?: turnOrder.size }
        val reveals = steps.any { s -> ((s as? Step.Do)?.effect as? Effect.RevealUntil)?.let { isAbout(it.filter, bound) } == true }
        val types = if (!reveals) emptyList() else scopes.map { sc -> sc.eval().let { e -> e.objects(bound).flatMap { e.characteristics(it)?.types.orEmpty() }.toSet() } }
        val inTurn = byPlayer.entries.sortedBy { it.key }.map { it.value }
        fun matters(some: List<Int>) = reveals && some.map { types[it] }.distinct().size > 1
        val known = if (inTurn.any(::matters)) null else inTurn.flatten().map { scopes[it] }
        inTurn.forEach { theirs ->
            val left = theirs.toMutableList()
            while (left.isNotEmpty()) {
                val next = if (!matters(left)) left.first() else {
                    // the cards as they are now (exiled), which a player can be shown
                    val cards = left.map { i -> scopes[i].eval().objects(bound).first().let { id -> (id as? ObjectId.Card)?.let { scope.act.state.current(it.card)?.id } ?: id } }
                    left[cards.indexOf(scope.act.chooseObjects(scope.you, scope.self, cards, 1, 1, "Choose the next card (its controller reveals cards for it, one card after another)").single())]
                }
                left -= next
                one(next, known ?: listOf(scopes[next]))
            }
        }
    }

    /** Whether [filter] is about [bound]. */
    private fun isAbout(filter: arcanum.api.ObjectFilter, bound: Objects): Boolean =
        kotlinx.serialization.json.Json.encodeToString(Objects.serializer(), bound) in
            kotlinx.serialization.json.Json.encodeToString(arcanum.api.ObjectFilter.serializer(), filter)

    /** cr 29, CR 104.5, 800.4a: whether the player this [scope] of the loop [step] over players is for has lost, and so left, since it began. */
    private fun gone(scope: Scope, step: Step.ForEach): Boolean = step.each is Each.Players &&
        (scope.names[step.bind] as? NamedValue.Players)?.ids?.singleOrNull()?.let { scope.act.state.player(it).lost } == true

    /** Whether [step] is one instruction to put counters, or that where a condition holds. */
    private fun putsCounters(step: Step): Boolean = when (step) {
        is Step.Do -> step.effect is Effect.PutCounters
        is Step.If -> (step.then + step.otherwise).isNotEmpty() && listOf(step.then, step.otherwise).all { it.size <= 1 && it.all { s -> (s as? Step.Do)?.effect is Effect.PutCounters } }
        else -> false
    }

    /** Whether [step] only creates tokens, or only may. */
    private fun createsToken(step: Step): Boolean = when (step) {
        is Step.Do -> step.effect is arcanum.api.Effect.CreateToken
        is Step.May -> step.steps.isNotEmpty() && step.steps.all(::createsToken)
        is Step.Simultaneously -> step.steps.isNotEmpty() && step.steps.all(::createsToken) // cr 64
        else -> false
    }

    /** One step of a "together" loop for every player's [scopes]. "Each player may search …, put them onto the
     * battlefield, then shuffle": each decides in turn order (CR 101.4), then those who do take the inner steps one by
     * one together, so the cards are put onto the battlefield before anyone shuffles. */
    private fun stepTogether(scope: Scope, scopes: List<Scope>, s: Step, bind: String, after: List<Step> = emptyList()) {
        // ecl: "each opponent exiles cards … until …": a process each player repeats on their own, its moves done one by one (CR 608.2c)
        if (s is Step.RepeatWhile) { scopes.forEach { askingFor(it, bind, scopes) { run(it, listOf(s)) } }; return }
        if (s is Step.May) {
            val doing = scopes.filter { sc ->
                val player = sc.players(s.player).firstOrNull() ?: return@filter false
                if (Impossible.cantChoose(sc, player, s.steps, answerRead = false)) return@filter false
                askingFor(sc, bind, scopes) { sc.act.yesNo(player, sc.self, mayText(sc, s)) }
            }
            s.steps.forEachIndexed { i, inner -> stepTogether(scope, doing, inner, bind, s.steps.drop(i + 1)) }
            return
        }
        if (damageTogether(scopes, s) || lossTogether(scopes, s)) return
        // cr 52, CR 608.2f, 608.2h: whom of them "if" is true for is known before anything is done for any of them
        val held = (s as? Step.If)?.takeIf { scopes.size > 1 }?.let { i -> scopes.map { if (it.holds(i.condition)) i.copy(condition = TRUE) else i.copy(condition = arcanum.api.Condition.Not(TRUE)) } }
        val each = held ?: scopes.map { Effects.asResolvesNow(it, s) }
        together(scope) { scopes.forEachIndexed { i, sc -> sc.batch = scope.batch; askingFor(sc, bind, scopes) { run(sc, each[i], after) }; sc.batch = null } }
    }

    /** soi sweep, CR 608.2f: the damage one step of a "together" loop deals for each of [scopes] ("Each opponent may sacrifice a creature. This spell deals 3
     * damage to each opponent who didn't.": those its condition holds for) is one event, as that of a loop of damage alone is. False when [s] is
     * another step, or its damage is named for each of them ([Effect.DealDamage.bind]): nothing is done then. */
    private fun damageTogether(scopes: List<Scope>, s: Step): Boolean {
        val (dealing, damage) = onlyDoing(scopes, s) { e -> (e as? Effect.DealDamage)?.takeIf { it.bind == null && it.postBind == null && it.amountBind == null } } ?: return false
        Effects.dealDamageTogether(dealing, damage)
        return true
    }

    /** cr 52, CR 104.5, 608.2f, 800.4a: likewise the players who lose the game by one step of a "together" loop ("Each opponent who doesn't control … loses the
     * game.") are worked out before any has lost, and leave the game together. */
    private fun lossTogether(scopes: List<Scope>, s: Step): Boolean {
        val (losing, loss) = onlyDoing(scopes, s) { it as? Effect.LoseGame } ?: return false
        Effects.loseGame(losing, loss)
        return true
    }

    /** Those of several [scopes] for which [s] does the one effect [of] accepts, and that effect: [s] does nothing else, or nothing but where its condition holds;
     * null when it is another step. */
    private fun <E : Effect> onlyDoing(scopes: List<Scope>, s: Step, of: (Effect) -> E?): Pair<List<Scope>, E>? {
        if (scopes.size < 2) return null
        fun only(steps: List<Step>): E? = (steps.singleOrNull() as? Step.Do)?.effect?.let(of)
        return when (s) {
            is Step.Do -> only(listOf(s))?.let { scopes to it }
            is Step.If -> when {
                s.otherwise.isEmpty() -> only(s.then)?.let { e -> scopes.filter { it.holds(s.condition) } to e }
                s.then.isEmpty() -> only(s.otherwise)?.let { e -> scopes.filterNot { it.holds(s.condition) } to e }
                else -> null
            }
            else -> null
        }
    }

    /** What always holds. */
    private val TRUE = arcanum.api.Condition.And(emptyList())

    /** ogw chunk 02: [steps] one after another, each for all of [scopes] at once, its zone changes and tokens one event (CR 608.2f): what a replacement
     * does instead for several objects of one event (CR 614.6). [scope]: the replacement's own. */
    fun runTogether(scope: Scope, scopes: List<Scope>, steps: List<Step>) {
        if (scopes.size == 1) return run(scopes.single(), steps)
        steps.forEachIndexed { i, step -> stepTogether(scope, scopes, step, bind = "", after = steps.drop(i + 1)) }
    }

    /**
     * Problem report 6QKG9L (Killing Wave): runs [block] for the repetition of a "for each" step [sc] is, its object or player
     * bound as [bind]: a decision [block] asks is asked for that repetition's objects ([arcanum.engine.Pending.about]: "For each
     * creature, its controller sacrifices it unless they pay X life" asks about one creature at a time, CR 608.2c), an inner "for
     * each" of objects for its own ([arcanum.engine.action.Act.askingAbout]). A repetition for a player names none: the decision's
     * player is that player. [all]: every repetition of the step, in its order, whose objects are the group the decision is one of
     * ([arcanum.engine.Pending.group]).
     */
    private fun <T> askingFor(sc: Scope, bind: String, all: List<Scope>, block: () -> T): T {
        val ids = (sc.names[bind] as? NamedValue.Objects)?.ids.orEmpty()
        if (ids.isEmpty()) return block()
        val outer = sc.act.askingAbout
        val outerGroup = sc.act.askingGroup
        sc.act.askingAbout = ids
        sc.act.askingGroup = all.map { (it.names[bind] as? NamedValue.Objects)?.ids.orEmpty() }.filter { it.isNotEmpty() }
        try { return block() } finally { sc.act.askingAbout = outer; sc.act.askingGroup = outerGroup }
    }

    /** Whether [step] casts something (a spell cast while another resolves, CR 608.2g). */
    private fun casts(step: Step): Boolean = when (step) {
        is Step.Do -> step.effect is Effect.Cast
        is Step.May -> step.steps.any(::casts)
        else -> false
    }

    private fun actorOf(scope: Scope, value: NamedValue): PlayerId =
        (value as? NamedValue.Players)?.ids?.firstOrNull() ?: scope.actor

    /** One name's values in several loops or scopes as one: the group of all of them. */
    fun group(parts: List<NamedValue>): NamedValue? {
        if (parts.isEmpty()) return null
        return when (val first = parts.firstOrNull { it is NamedValue.Targets } ?: parts.first()) {
            is NamedValue.Objects -> parts.filterIsInstance<NamedValue.Objects>().let { all -> NamedValue.Objects(all.flatMap { it.ids }, merged = all.any { it.merged }) }
            is NamedValue.Players -> NamedValue.Players(parts.filterIsInstance<NamedValue.Players>().flatMap { it.ids }.distinct())
            // soi chunk 06: what damage was dealt to can be objects in one repetition, players too in another ([Effect.DealDamage.postBind])
            is NamedValue.Targets -> NamedValue.Targets(parts.flatMap { p ->
                when (p) {
                    is NamedValue.Targets -> p.refs
                    is NamedValue.Objects -> p.ids.map { TargetRef.Object(it) }
                    is NamedValue.Players -> p.ids.map { TargetRef.Player(it) }
                    else -> emptyList()
                }
            })
            is NamedValue.Number -> NamedValue.Number(parts.filterIsInstance<NamedValue.Number>().sumOf { it.value })
            // mh2: "a type chosen this way", each player having chosen one
            is NamedValue.SubtypeValue -> parts.flatMap { (it as? NamedValue.SubtypeValue)?.let { v -> listOf(v.subtype) } ?: (it as? NamedValue.Subtypes)?.subtypes.orEmpty() }
                .distinct().let { if (it.size == 1) first else NamedValue.Subtypes(it) }
            // "If you do" after a loop: whether anyone did
            is NamedValue.Payment -> parts.firstOrNull { (it as? NamedValue.Payment)?.outcome == PayOutcome.Paid } ?: first
            else -> parts.last()
        }
    }

    /** A choice made during resolution (CR 608.2d): bound as [Step.Choose.bind], kept as card memory when [Step.Choose.remember]. */
    /** [after]: the steps after it: an object they can't do with what they do with the choice isn't offered (CR 608.2d; [sacrificedNext], [putThereNext],
     * [Impossible.possible]). */
    /** khm: "choose 1, 2, or 3 at random": one of the numbers or options, picked by the host's randomness as a die's result is (D25), each
     * equally likely; no die is rolled (CR 706), so nothing that counts rolls sees it. Null: nothing to pick from. */
    /** The options of [choice] that can be chosen now: those whose [Choice.Option.available] condition holds (iko: "a kind of counter
     * … that this creature doesn't have on it"). */
    private fun offered(choice: Choice.Option, e: arcanum.engine.query.Evaluator): List<String> =
        choice.available?.let { conditions -> choice.options.filterIndexed { i, _ -> e.holds(conditions[i]) } } ?: choice.options

    private fun chosenAtRandom(act: Act, player: PlayerId, source: ObjectId?, choice: Choice, e: arcanum.engine.query.Evaluator): NamedValue? {
        val options: List<NamedValue> = when (choice) {
            is Choice.Number -> {
                val min = e.value(choice.min)
                val max = e.value(choice.max ?: error("A number chosen at random needs a greatest number"))
                (min..max).map { NamedValue.Number(it) }
            }
            is Choice.Option -> offered(choice, e).map { NamedValue.Option(it) }
            // vcube chunk 01: "choose an opponent at random": a lone player needs no randomness
            is Choice.Player -> act.state.apnap().filter { e.matches(choice.filter, it) }.map { NamedValue.Players(listOf(it)) }
                .let { if (it.size == 1) return it.single() else it }
            else -> error("$choice can't be chosen at random")
        }
        if (options.isEmpty()) return null
        val pick = (act.random(player, source, arcanum.engine.decision.RandomKind.Die(options.size, 1)) as arcanum.engine.decision.Answer.DieRolls).results.single()
        // bng chunk 05c, CR 700.3: which of the player's piles it was, for the hosts to show
        (choice as? Choice.Option)?.piles?.map { e.objects(it) }?.let { piles ->
            act.record(Change.Happened(arcanum.engine.change.GameEvent.PilePicked(arcanum.engine.decision.SeparatedPiles(player, piles), pick - 1,
                piles.flatten().map { id -> e.characteristics(id)?.name?.takeIf { it.isNotEmpty() } })))
        }
        return options[pick - 1]
    }

    private fun choose(scope: Scope, step: Step.Choose, after: List<Step>) {
        val act = scope.act
        // inr sweep: "an opponent chooses" with several opponents: the controller picks which one chooses (CR 102.3), not the first
        val chooser = scope.players(step.chooser).let { all -> act.whoChooses(scope.you, scope.self, all) } ?: return
        val e = scope.eval()
        val source = scope.self
        // 6QKG9L: a secret choice's decision says so (Pending.secret), so a host shows its answer only to who knows it
        val value: NamedValue = secretly(act, step.secret) { if (step.atRandom) chosenAtRandom(act, chooser, source, step.choice, e) ?: return else when (val choice = step.choice) {
            is Choice.Color -> {
                val among = choice.among?.flatMap { e.colors(it) }?.distinct() ?: Color.all
                if (among.isEmpty()) return
                NamedValue.Colors(listOf(act.chooseColor(chooser, source, among)))
            }
            // rtr chunk 09: "choose two colors": different colours; m20 chunk 02b: "the color or colors of your choice": one to five;
            // (owner, 2026-12-23) chosen at once (CR 105.1)
            is Choice.Colors -> NamedValue.Colors(act.chooseColors(chooser, source, Color.all, choice.min, choice.count))
            Choice.CreatureType -> NamedValue.SubtypeValue(act.chooseSubtype(chooser, source, null))
            // ltr chunk 10: "a creature type that hasn't been noted for this Saga": the types noted before are kept by the source
            Choice.CreatureTypeUnchosen -> {
                val key = arcanum.engine.query.GrantedMemory.ownKey(scope.names, CHOSEN_NAMES + step.bind)
                val before = (source?.let { act.state.obj(it) }?.linked?.get(key) as? NamedValue.Subtypes)?.subtypes.orEmpty()
                val chosen = act.chooseSubtype(chooser, source, null)
                require(chosen !in before) { "$chosen was noted before" }
                source?.let { act.state.obj(it) }?.let { o -> act.record(Change.Memory(o.id, key, o.linked[key], NamedValue.Subtypes(before + chosen))) }
                NamedValue.SubtypeValue(chosen)
            }
            // ecl: one of the listed creature types
            is Choice.CreatureTypeAmong -> NamedValue.SubtypeValue(act.chooseSubtype(chooser, source, choice.among))
            Choice.BasicLandType -> NamedValue.SubtypeValue(act.chooseSubtype(chooser, source, Subtypes.basicLandTypes.keys.toList()))
            is Choice.CardType -> NamedValue.CardTypeValue(act.chooseCardType(chooser, source, choice.among ?: ALL_TYPES))
            // ori: the name of one of some cards: the card is picked, then the half of a split one (CR 201.4b)
            is Choice.CardName -> NamedValue.Name(choice.from?.let { among ->
                val cards = e.objects(among)
                val (options, others) = cards.partition { e.matches(choice.filter, it) }
                val card = act.chooseObjects(chooser, source, options, 1, 1, step.text ?: arcanum.engine.decision.ChoiceQuestion.of(scope.cause, step),
                    others = others, among = true).singleOrNull() ?: return
                act.chooseOption(chooser, source, e.namesOf(card).ifEmpty { return })
            } ?: act.chooseCardName(chooser, source, choice.filter))
            is Choice.Number -> NamedValue.Number(act.chooseNumber(chooser, source, e.value(choice.min), choice.max?.let { e.value(it) }))
            is Choice.Player -> {
                val options = act.state.apnap().filter { e.matches(choice.filter, it) }
                NamedValue.Players(listOfNotNull(act.choosePlayer(chooser, source, options)))
            }
            is Choice.Objects -> {
                val from = choice.from?.let { e.objects(it) }
                if (from != null) act.show(chooser, from)
                // I-D18: whether cards only the chooser sees decide what is offered (filled in first when unknown)
                // cr 33, CR 614.13a, 702.38a: as a permanent enters, not another object entering (or leaving a zone) with it
                val pool = (from ?: e.inZonesOf(choice.filter).filter { scope.entering == null || it !in act.changingZones }).filter { isThere(act, it) }
                // cr 08: "a source of your choice": also what something waiting refers to, gone or not (CR 609.7a)
                val referred = if (choice.orReferredTo) Referred.objects(act.state).filter { it !in pool } else emptyList()
                // owner, 2026-12-27: a wish doesn't offer a conspiracy or dungeon card, which it can't bring into the game; that it is one only the chooser may see
                val hidden = act.hiddenDecides(chooser, pool) { e.identityDecides(choice.filter, it) || arcanum.engine.dungeon.Dungeons.neverBroughtIn(act.state.obj(it)) }
                val e2 = scope.eval()
                val sacrificing = sacrificedNext(step.bind, after)
                val putThere = putThereNext(step, after)
                val marked = markedNext(step, after)
                val options = pool.filter { isThere(act, it) && e2.matches(choice.filter, it) &&
                    !arcanum.engine.dungeon.Dungeons.neverBroughtIn(act.state.obj(it)) &&
                    !(sacrificing && arcanum.engine.action.Actions.cantBeSacrificed(act, it, scope.causedBy)) &&
                    (marked == null || arcanum.engine.action.Actions.canBeMarked(act, it, marked)) &&
                    !(putThere != null && arcanum.engine.action.Actions.wouldNotEnter(act, it, putThere.to.controller?.let { c -> scope.players(c).firstOrNull() } ?: scope.actor)) &&
                    (choice.oneEach == null || choice.oneEach!!.any { f -> e2.matches(f, it) }) &&
                    // cr 38, CR 201.2b: "with different names": not one that has no name
                    (choice.distinct == null || e2.canDiffer(choice.distinct!!, it)) } + referred
                // gtc, dgm: "an artifact and a land": one object for each, all different, as many as can be (CR 701.21a, 609.3)
                val oneEach = choice.oneEach?.let { filters -> { ids: List<ObjectId> -> standingForOneEach(e2, filters, ids) } }
                // emn fixes, I-D18: with nothing to choose from, the number asked for stands: that none fits may be the chooser's to know
                val most = oneEach?.invoke(options)?.takeIf { it > 0 }
                // "from among them": the group's cards it can't choose, shown to the chooser with the options (not permanents or
                // spells, which the table shows where they are)
                val others = from.orEmpty().filter { it is ObjectId.Card && it !in options && !arcanum.engine.dungeon.Dungeons.neverBroughtIn(act.state.obj(it)) &&
                    act.state.obj(it)?.zone.let { z -> z != null && z != arcanum.api.Zone.Battlefield && z != arcanum.api.Zone.Stack } }.distinct()
                fun ask() = act.chooseObjects(chooser, source, options, most ?: e2.value(choice.min), most ?: choice.max?.let { e2.value(it) },
                    step.text ?: arcanum.engine.decision.ChoiceQuestion.of(scope.cause, step), hidden, others, among = from != null,
                    // iko: "they" in the question's words is another player than the chooser (Mythic Reckoning's "you choose … for each player")
                    they = step.they?.let { scope.players(it) }.orEmpty())
                val chosen = choice.pile?.let { act.makePile(chooser, it, options, ::ask) } ?: ask()
                oneEach?.let { stand -> require(stand(chosen) == chosen.size) { "Each chosen object must stand for a different one of those asked for" } }
                // "with different powers": no two chosen share the quality (D32: a rule-breaking answer is refused)
                choice.distinct?.let { quality ->
                    require(e2.allDiffer(quality, chosen)) { "The chosen objects must differ in $quality" }
                }
                // blb gaps: "for each card type, … a card of that type": each chosen object stands for a value of its own
                choice.onePer?.let { quality ->
                    require(e2.eachStandsForOne(quality, chosen)) { "Each chosen object must stand for a different $quality" }
                }
                // fra: "with total mana value 6 or less"
                choice.totalAtMost?.let { limit ->
                    require(chosen.sumOf { e2.property(limit.property, it) } <= e2.value(limit.atMost)) { "The chosen objects' total is more than allowed" }
                }
                // cr 08: a permanent spell chosen as a source is also the permanent it becomes (CR 609.7a)
                NamedValue.Objects(if (choice.orReferredTo) chosen + chosen.mapNotNull { Referred.becomes(act.state, act.view(), it) } else chosen)
            }
            is Choice.Option -> NamedValue.Option(act.chooseOption(chooser, source, Impossible.possible(scope, step, offered(choice, e), after).ifEmpty { return }))
            // mh2: "Choose a card name that hasn't been chosen from among …": the names chosen before are kept by the source
            is Choice.CardNameAmong -> {
                val key = arcanum.engine.query.GrantedMemory.ownKey(scope.names, CHOSEN_NAMES + step.bind)
                val before = (source?.let { act.state.obj(it) }?.linked?.get(key) as? NamedValue.Names)?.names.orEmpty()
                val options = if (choice.unchosen) choice.names.filter { it !in before } else choice.names
                if (options.isEmpty()) return
                val name = act.chooseOption(chooser, source, options)
                require(name in options) { "Not one of $options" }
                if (choice.unchosen) source?.let { act.state.obj(it) }?.let { o ->
                    act.record(Change.Memory(o.id, key, o.linked[key], NamedValue.Names(before + name)))
                }
                NamedValue.Name(name)
            }
        } }
        scope.bind(step.bind, value)
        if (step.remember) {
            // mkm fix: a secret choice is marked known only to its chooser until revealed (Secrets)
            val marker = if (step.secret) NamedValue.Players(listOf(chooser)) else null
            val entering = scope.entering
            if (entering != null) scope.entering = entering.copy(memory = entering.memory.with(step.bind, value)
                .let { m -> if (marker != null) m.with(arcanum.engine.state.Secrets.markerKey(step.bind), marker) else m })
            else source?.let { id -> act.state.obj(id)?.let { o ->
                val kept = arcanum.engine.query.GrantedMemory.ownKey(scope.names, step.bind)
                act.record(Change.Memory(id, kept, o.linked[kept], value))
                val key = arcanum.engine.state.Secrets.markerKey(kept)
                if (marker != null) act.record(Change.Memory(id, key, o.linked[key], marker))
            } }
        }
    }

    /** gtc, dgm: how many of [ids] can each stand for a different one of [filters] ([Choice.Objects.oneEach]): a largest matching of
     * the filters to the objects each matches (CR 701.21a: one permanent sacrificed as "an artifact" can't also be "a land"). */
    private fun standingForOneEach(e: Evaluator, filters: List<arcanum.api.ObjectFilter>, ids: List<ObjectId>): Int {
        val matches = filters.map { f -> ids.filter { e.matches(f, it) } }
        val holder = mutableMapOf<ObjectId, Int>()
        fun place(slot: Int, tried: MutableSet<ObjectId>): Boolean = matches[slot].any { id ->
            tried.add(id) && (holder[id]?.let { other -> place(other, tried) } ?: true).also { placed -> if (placed) holder[id] = slot }
        }
        return filters.indices.count { place(it, mutableSetOf()) }
    }

    // cr 47
    /** Whether [id] is an object of the game now: also a copy of a spell on the Stack, which has no card (CR 707.10). */
    private fun isThere(act: Act, id: ObjectId): Boolean =
        act.state.obj(id) != null || act.state.stackItems[id]?.kind is arcanum.engine.state.StackItemKind.SpellCopy

    private val ALL_TYPES = listOf<CardType>(CardType.Artifact, CardType.Battle, CardType.Creature, CardType.Enchantment, CardType.Instant,
        CardType.Kindred, CardType.Land, CardType.Planeswalker, CardType.Sorcery)

    /**
     * A cost paid on resolution (CR 118.12, D40): the payer chooses to pay it (unless [Step.Pay.mandatory]) if they can
     * pay all of it (CR 601.2h); the outcome is bound as paid, declined or couldn't pay.
     */
    private fun pay(scope: Scope, step: Step.Pay) {
        // "any opponent may …": each in turn order until one pays (CR 101.4)
        val payers = scope.players(step.payer).ifEmpty { listOf(scope.actor) }
        var outcome: PayOutcome = PayOutcome.CouldNotPay
        for (payer in payers) {
            when (payOne(scope, step, payer)) {
                PayOutcome.Paid -> { outcome = PayOutcome.Paid; break }
                PayOutcome.Declined -> outcome = PayOutcome.Declined
                PayOutcome.CouldNotPay -> {}
            }
        }
        scope.bind(step.bind, NamedValue.Payment(outcome))
    }

    private fun payOne(scope: Scope, step: Step.Pay, payer: PlayerId): PayOutcome {
        val act = scope.act
        val cost = step.cost?.let { Costs.spelledOut(scope, it) }
        step.payerBind?.let { scope.bind(it, NamedValue.Players(listOf(payer))) }
        return if (cost != null) {
            val text = arcanum.engine.decision.Texts.pay(scope.cause.words, "Pay ${Costs.describe(cost)}?")
            // I-D18: whether cards only the payer sees decide if it can be paid (filled in first when unknown)
            val hidden = Costs.hiddenDecides(scope, payer, cost)
            val payable = Costs.canPay(scope, payer, cost)
            when {
                !payable -> PayOutcome.CouldNotPay.also { act.cannotPay(payer, scope.self, text, cost, hidden, may = !step.mandatory) }
                !step.mandatory && !act.yesNo(payer, scope.self, text, cost) -> PayOutcome.Declined
                else -> { withActor(scope, payer) { Costs.pay(scope, payer, cost) }; PayOutcome.Paid }
            }
        } else {
            if (Impossible.cantChoose(scope, payer, step.steps, optional = !step.mandatory)) PayOutcome.CouldNotPay
            else if (!step.mandatory && !act.yesNo(payer, scope.self, mayText(scope, step))) PayOutcome.Declined
            else {
                val mark = act.recorder.changes.size
                val begun = act.actionsBegun
                // cr 59: what moves with the other players' objects is recorded only once all of them have decided (CR 101.4)
                val waiting = scope.batch?.size ?: 0
                val chosenBefore = step.steps.filterIsInstance<Step.Choose>().associate { it.bind to scope.names[it.bind] }
                withActor(scope, payer) { run(scope, step.steps) }
                // CR 608.2c: "if you do" asks whether the action was performed, not whether it was chosen: steps that made no
                // event (what they move or sacrifice is gone) and chose nothing weren't done. cr 05: a draw is done once begun, from an
                // empty library or replaced too (CR 121.3, 118.11, 118.12); grn fixes: so is damage the player had the source deal, prevented
                // or replaced too ("Target opponent may have this deal 4 damage to them. If they don't, …", CR 118.12, 615.1)
                if (didSomething(act, mark) || choseSomething(scope, chosenBefore) || act.actionsBegun > begun ||
                    scope.batch.orEmpty().drop(waiting).any { it.moves.isNotEmpty() || it.tokens.isNotEmpty() || it.countered.isNotEmpty() }) PayOutcome.Paid
                else PayOutcome.CouldNotPay
            }
        }
    }

    /** Whether the changes recorded since [mark] include an event (D33: an object moved, created, tapped or given
     * counters, damage, life, an effect, a reveal, a search, …), not only bookkeeping: an action was performed (CR 608.2c). */
    private fun didSomething(act: Act, mark: Int): Boolean =
        act.recorder.changes.subList(mark.coerceAtMost(act.recorder.changes.size), act.recorder.changes.size).any { it.isEvent }

    /** Whether a choice whose names had the values [before] chose something ("You may choose a nonland card from it. If you do, …": the
     * choosing is the action, CR 608.2c). */
    private fun choseSomething(scope: Scope, before: Map<String, NamedValue?>): Boolean = before.any { (bind, was) ->
        when (val v = scope.names[bind]) {
            null, was -> false
            is NamedValue.Objects -> v.ids.isNotEmpty()
            is NamedValue.Players -> v.ids.isNotEmpty()
            is NamedValue.Targets -> v.refs.isNotEmpty()
            else -> true
        }
    }

    /** "As ~ enters" (CR 614.12): changes how [Scope.entering] enters. */
    private fun modify(scope: Scope, modification: Modification) {
        val m = scope.entering ?: return
        val e = scope.eval()
        scope.entering = when (modification) {
            Modification.EntersTapped -> m.copy(tapped = true)
            is Modification.EntersWithCounters -> if (!arcanum.engine.action.Actions.entersAs(scope.act, m, modification.ifEntersAs, scope.actor)) m
                // cr 03, CR 122.6a: a player the effect names to put them ("That player may put …", tribute: a step acting for them) is their
                // putter; otherwise the permanent's controller is
                else if (scope.actor != scope.cause.controller && scope.actor != (m.controller ?: scope.act.state.obj(m.id)?.owner))
                    m.copy(countersBy = m.countersBy + Triple(modification.kind, e.value(modification.amount), scope.actor))
                else m.copy(counters = m.counters + (modification.kind to e.value(modification.amount)))
            // cr 03: the marks it enters with ("tribute paid", CR 702.104b)
            // cr 44: with counters it asks for, only once those are known to be put
            is Modification.EntersMarked -> if (m.to !in arcanum.api.MarkRules.of(modification.mark).zones) m
                else modification.ifPut?.let { m.copy(marksIfPut = m.marksIfPut + Triple(modification.mark, it, scope.actor)) } ?: m.copy(marks = m.marks + modification.mark)
            is Modification.EntersUnderControlOf -> e.players(modification.players).firstOrNull()?.let { m.under(it) } ?: m
            is Modification.EntersWithAbilities -> m.copy(abilities = m.abilities + modification.abilities)
            // mh3: what it enters as, chosen as it enters ("it becomes your choice of a 3/3 creature with flying, …", CR 614.12)
            // reaudit cr 10: with a power and toughness it is part of its copiable values (CR 613.2a)
            is Modification.EntersAs -> if (m.to != arcanum.api.Zone.Battlefield) m
                else arcanum.engine.view.Copiable.formOf(modification.mechanics) { e.value(it) }?.let { m.copy(form = m.form + it) }
                    ?: m.copy(entersAs = m.entersAs + modification.mechanics)
            is Modification.EntersAsCopy -> {
                val options = e.each(modification.of).filter { it != m.id }
                scope.act.chooseObjects(scope.actor, m.id, options, if (modification.optional) 0 else 1, 1, "Enter as a copy of")
                    .firstOrNull()?.let { arcanum.engine.action.Actions.asCopy(scope.act, m, it, modification, e, scope.actor) } ?: m
            }
            is Modification.ChangeDestination -> m.copy(to = modification.to.zone)
            Modification.Skip -> null
            else -> m
        }
    }

    /** Runs "as enters" [steps] of replacement [r] for [move] (CR 614.12); null when it no longer enters. */
    fun asEnters(act: Act, r: Replacement, move: PlannedMove, steps: List<Step>, seen: ((PlannedMove) -> arcanum.engine.query.Board)? = null): PlannedMove? {
        val cause = Cause(r.controller, move.id, key = "enters:${move.id}", says = arcanum.engine.action.Replacements.says(r, steps))
        val scope = Scope(act, cause, r.names, null, entering = move, seen = seen)
        run(scope, steps)
        return scope.entering
    }
}
