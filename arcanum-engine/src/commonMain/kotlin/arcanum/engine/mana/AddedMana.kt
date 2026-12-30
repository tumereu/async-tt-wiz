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
import arcanum.engine.query.Evaluator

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
