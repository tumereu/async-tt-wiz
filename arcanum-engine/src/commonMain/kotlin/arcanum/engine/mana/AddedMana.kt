package arcanum.engine.mana

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Step
import arcanum.api.isManaAbility
import arcanum.engine.action.Act
import arcanum.engine.action.Asker
import arcanum.engine.action.Cause
import arcanum.engine.action.NeedDecision
import arcanum.engine.casting.Snapshot
import arcanum.engine.change.Recorder
import arcanum.engine.query.Evaluator
import arcanum.engine.resolution.Scope
import arcanum.engine.resolution.Steps
import arcanum.engine.state.Bindings
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId

// cr 53
/**
 * The mana an ability would add if it resolved now (CR 106.7: "any type of mana that an ability of that permanent would produce"): any ability's, a
 * triggered one's ("When this land enters, add one mana of any color.") or a loyalty ability's too, not only a mana ability's.
 */
internal object AddedMana {
    /** What the activated or triggered ability [ability] adds as [eval], its source's evaluator, reads the game now, one for each way it may go: what it may add counts, and each of
     * its modes; a part whose "if" doesn't hold adds nothing (CR 603.4). */
    fun of(ability: Ability, eval: Evaluator): List<List<ManaProduction>> = when (ability) {
        is Ability.Activated -> of(ability.instructions, eval)
        is Ability.Triggered -> if (couldAdd(ability.instructions) && ability.interveningIf?.let { eval.holds(it) } != false) of(ability.instructions, eval) else emptyList()
        else -> emptyList()
    }

    // cr 61
    /** [ability], an instruction of which comes before one that adds mana ("Put a charge counter on this artifact. Add X mana of any one color, …"), in parts: each such later
     * instruction as an ability of its own, with the game as those before it would leave it (CR 608.2c, 106.7) and the names they gave; the rest as a first part. An
     * instruction that asks a player something isn't followed: it stays with the parts after it, which read that it may have been. [ability] as it is where nothing comes
     * before its mana. */
    fun inOrder(ability: Ability, snap: Snapshot, controller: PlayerId, id: ObjectId, names: Bindings): List<Part> {
        val whole = listOf(Part(ability, snap, names))
        val instructions = when (ability) {
            is Ability.Activated -> ability.instructions
            is Ability.Triggered -> ability.instructions
            else -> return whole
        }
        val steps = instructions.steps
        fun adds(step: Step) = visit(listOf(step)) { null }.any { it.isNotEmpty() }
        fun reads(step: Step) = step is Step.Choose || step is Step.BindValue
        val first = steps.indexOfFirst { !reads(it) && !adds(it) }
        if (instructions.modes != null || instructions.stepsBeforeModes.isNotEmpty() || first < 0 || steps.drop(first).none(::adds)) return whole
        if ((ability as? Ability.Triggered)?.interveningIf?.let { snap.evaluator(controller, self = id, names = names).holds(it) } == false) return emptyList()
        fun of(steps: List<Step>): Ability = when (ability) {
            is Ability.Activated -> ability.copy(instructions = instructions.copy(steps = steps))
            else -> (ability as Ability.Triggered).copy(instructions = instructions.copy(steps = steps), interveningIf = null)
        }
        val recorder = Recorder(snap.state.deepCopy(), snap.view, snap.prefs)
        val act = Act(recorder, Asker.NONE)
        val scope = Scope(act, Cause(controller, id, key = "could:$id"), names, null)
        // what the parts still to come are read with: the choices, and what wasn't followed
        val open = steps.take(first).filterTo(mutableListOf()) { it is Step.Choose }
        val parts = mutableListOf(Part(of(steps.take(first)), snap, names))
        steps.drop(first).forEach { step ->
            if (adds(step)) parts += Part(of(open + step), Snapshot(recorder.state.deepCopy(), snap.prefs), scope.names)
            if (step is Step.Do && step.effect is Effect.AddMana) return@forEach
            val mark = recorder.changes.size
            val before = scope.names
            try {
                if (step is Step.Choose) open += step else Steps.run(scope, listOf(step))
            } catch (_: NeedDecision) {
                recorder.rollback(mark)
                scope.names = before
                open += step
            }
        }
        return parts
    }

    /** A part of an [ability] ([inOrder]) with the game it is read in and the names in force. */
    class Part(val ability: Ability, val snap: Snapshot, val names: Bindings)

    /** Whether [ability] may add mana but is no activated mana ability. */
    fun isOther(ability: Ability): Boolean = ability is Ability.Triggered || ability is Ability.Activated && !ability.isManaAbility()

    private fun of(instructions: Instructions, eval: Evaluator): List<List<ManaProduction>> {
        // "{T}: Add {G}.", nothing else to read
        if (instructions.modes == null && instructions.stepsBeforeModes.isEmpty() && instructions.steps.all { it is Step.Do && it.effect is Effect.AddMana })
            return listOf(instructions.steps.map { ((it as Step.Do).effect as Effect.AddMana).mana })
        if (!couldAdd(instructions)) return emptyList()
        val now = Mana.numbersInPlace(instructions)
        // What the ability itself has done, or who has chosen what, by then isn't known ("You may discard a card. If you do, add {R}."): it may have
        val own = BINDS.findAll(kotlinx.serialization.json.Json.encodeToString(Instructions.serializer(), now)).map { "\"${it.groupValues[1]}\"" }.toSet()
        fun holds(condition: Condition): Boolean? =
            if (kotlinx.serialization.json.Json.encodeToString(Condition.serializer(), condition).let { text -> own.any { it in text } }) null else eval.holds(condition)
        val steps = now.stepsBeforeModes + now.steps
        val colors = steps.filterIsInstance<Step.Choose>().mapNotNull { s -> (s.choice as? Choice.Color)?.let { s.bind to it.among } }.toMap()
        return visit(steps, ::holds).map { way -> way.map { made -> made.copy(kind = chosenAny(made.kind, colors)) } } + now.modes?.options.orEmpty().flatMap { of(it.instructions, eval) }
    }

    /** [kind] of the colour the ability has its controller choose first ([chosen]: among which, null: all) as a choice among those. */
    private fun chosenAny(kind: ManaKind, chosen: Map<String, List<ColorRef>?>): ManaKind {
        val refs = (kind as? ManaKind.Choose)?.colors ?: return kind
        if (refs.none { it is ColorRef.Chosen && it.name in chosen }) return kind
        return kind.copy(colors = refs.flatMap { r -> if (r is ColorRef.Chosen && r.name in chosen) chosen[r.name] ?: return kind.copy(colors = null) else listOf(r) })
    }

    /** The names steps give what they did or chose, in an ability's stored form. */
    private val BINDS = Regex("\"[a-zA-Z]*[bB]ind\":\"([^\"]+)\"")

    /** Whether any step of [instructions] adds mana, whatever the conditions. */
    private fun couldAdd(instructions: Instructions): Boolean =
        visit(instructions.stepsBeforeModes + instructions.steps) { null }.any { it.isNotEmpty() } || instructions.modes?.options.orEmpty().any { couldAdd(it.instructions) }

    /** The mana [steps] add together, those inside others included, one for each way they may go ("you may …"); [holds]: whether a condition does, null: both ways are read. */
    private fun visit(steps: List<Step>, holds: (Condition) -> Boolean?): List<List<ManaProduction>> = steps.fold(NOTHING) { ways, step ->
        val more = when (step) {
            is Step.Do -> listOf(listOfNotNull((step.effect as? Effect.AddMana)?.mana))
            is Step.Simultaneously -> visit(step.steps, holds)
            is Step.Pay -> visit(step.steps, holds) + NOTHING
            is Step.May -> visit(step.steps, holds) + NOTHING
            is Step.If -> when (holds(step.condition)) {
                true -> visit(step.then, holds)
                false -> visit(step.otherwise, holds)
                null -> visit(step.then, holds) + visit(step.otherwise, holds)
            }
            is Step.ForEach -> visit(step.steps, holds)
            is Step.Repeat -> visit(step.steps, holds)
            is Step.RepeatWhile -> visit(step.steps, holds)
            else -> NOTHING
        }
        if (more == NOTHING) ways else ways.flatMap { way -> more.map { way + it } }.distinct().take(MAX_WAYS)
    }

    private val NOTHING: List<List<ManaProduction>> = listOf(emptyList())
    private const val MAX_WAYS = 64
}
