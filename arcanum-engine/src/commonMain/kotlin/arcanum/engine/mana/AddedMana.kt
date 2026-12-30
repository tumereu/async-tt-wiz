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
    /** What the activated or triggered ability [ability] adds as [eval], its source's evaluator, reads the game now: what it may add counts, and each of its modes;
     * a part whose "if" doesn't hold adds nothing (CR 603.4). */
    fun of(ability: Ability, eval: Evaluator): List<ManaProduction> = when (ability) {
        is Ability.Activated -> of(ability.instructions, eval)
        is Ability.Triggered -> if (couldAdd(ability.instructions) && ability.interveningIf?.let { eval.holds(it) } != false) of(ability.instructions, eval) else emptyList()
        else -> emptyList()
    }

    /** Those of [abilities] that aren't activated mana abilities, which are read as they are activated ([Mana.yieldsEach]). */
    fun others(abilities: List<Ability>): List<Ability> = abilities.filter { it is Ability.Triggered || it is Ability.Activated && !it.isManaAbility() }

    private fun of(instructions: Instructions, eval: Evaluator): List<ManaProduction> {
        if (!couldAdd(instructions)) return emptyList()
        val now = Mana.numbersInPlace(instructions)
        // What the ability itself has done, or who has chosen what, by then isn't known ("You may discard a card. If you do, add {R}."): it may have
        val own = BINDS.findAll(kotlinx.serialization.json.Json.encodeToString(Instructions.serializer(), now)).map { "\"${it.groupValues[1]}\"" }.toSet()
        fun holds(condition: Condition): Boolean? =
            if (kotlinx.serialization.json.Json.encodeToString(Condition.serializer(), condition).let { text -> own.any { it in text } }) null else eval.holds(condition)
        val steps = now.stepsBeforeModes + now.steps
        val colors = steps.filterIsInstance<Step.Choose>().mapNotNull { s -> (s.choice as? Choice.Color)?.let { s.bind to it.among } }.toMap()
        return visit(steps, ::holds).map { made -> made.copy(kind = chosenAny(made.kind, colors)) } + now.modes?.options.orEmpty().flatMap { of(it.instructions, eval) }
    }

    /** [kind] of the colour the ability has its controller choose first ([chosen]: among which, null: all) as a choice among those. */
    private fun chosenAny(kind: ManaKind, chosen: Map<String, List<ColorRef>?>): ManaKind {
        val name = ((kind as? ManaKind.Choose)?.colors?.singleOrNull() as? ColorRef.Chosen)?.name ?: return kind
        return if (name in chosen) kind.copy(colors = chosen[name]) else kind
    }

    /** The names steps give what they did or chose, in an ability's stored form. */
    private val BINDS = Regex("\"[a-zA-Z]*[bB]ind\":\"([^\"]+)\"")

    /** Whether any step of [instructions] adds mana, whatever the conditions. */
    private fun couldAdd(instructions: Instructions): Boolean =
        visit(instructions.stepsBeforeModes + instructions.steps) { null }.isNotEmpty() || instructions.modes?.options.orEmpty().any { couldAdd(it.instructions) }

    /** The mana [steps] add, those inside others included; [holds]: whether a condition does, null: both ways are read. */
    private fun visit(steps: List<Step>, holds: (Condition) -> Boolean?): List<ManaProduction> = steps.flatMap { step ->
        when (step) {
            is Step.Do -> listOfNotNull((step.effect as? Effect.AddMana)?.mana)
            is Step.Simultaneously -> visit(step.steps, holds)
            is Step.Pay -> visit(step.steps, holds)
            is Step.May -> visit(step.steps, holds)
            is Step.If -> when (holds(step.condition)) {
                true -> visit(step.then, holds)
                false -> visit(step.otherwise, holds)
                null -> visit(step.then + step.otherwise, holds)
            }
            is Step.ForEach -> visit(step.steps, holds)
            is Step.Repeat -> visit(step.steps, holds)
            is Step.RepeatWhile -> visit(step.steps, holds)
            else -> emptyList()
        }
    }
}
