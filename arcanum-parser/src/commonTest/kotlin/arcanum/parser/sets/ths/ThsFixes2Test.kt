package arcanum.parser.sets.ths

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS fixes 2: who doesn't untap during the next untap step: whatever fits the words then, or the ones they name now (CR 611.2c, 502.3). */
class ThsFixes2Test {
    private fun sorcery(name: String, text: String, vararg steps: Step, targets: List<arcanum.api.TargetSlot> = emptyList()) =
        card(name = name, cost = "{2}{U}", type = "Sorcery", text = text) parsesTo abilities(spell(*steps, targets = targets))
    private fun held(objects: Objects, whose: Players = Players.ControllerOf(objects)) =
        doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(objects), Duration.ThroughNextStep(TurnStep.Untap, whose)))
    private val those = Objects.Bound("those")
    private val attackingCreature = and(ObjectFilter.HasStatus(arcanum.api.Status.Attacking), creature)
    private val blockingCreature = and(ObjectFilter.HasStatus(arcanum.api.Status.Blocking), creature)

    // CR 611.2c: a rule about every creature by then
    @Test
    fun creaturesDontUntapNext() {
        for (text in listOf("Creatures don't untap during their controllers' next untap steps.", "All creatures don't untap during their controllers' next untap steps.",
            "Creatures don't untap during their controller's next untap step.", "Each creature doesn't untap during its controller's next untap step."))
            sorcery("Long Winter of Skola", text, held(Objects.Each(creature)))
    }

    // CR 608.2c: the creatures told to tap, named before they are tapped
    @Test
    fun thoseCreaturesDontUntapNext() = sorcery("Hour of Stone Sleep", "Tap all creatures. Those creatures don't untap during their controllers' next untap steps.",
        Step.Bind(Objects.Each(creature), "tapped"), tapIt(Objects.Bound("tapped")), held(Objects.Bound("tapped")))

    // CR 611.2c, 511.3: no creature is attacking or blocking in an untap step: the ones that are as it resolves
    @Test
    fun attackingCreaturesDontUntapNext() {
        sorcery("Grasping Undertow Ths", "Each attacking creature doesn't untap during its controller's next untap step.", Step.Bind(Objects.Each(attackingCreature), "those"), held(those))
        sorcery("Grasping Spores Ths", "Each attacking creature and each blocking creature doesn't untap during its controller's next untap step.",
            Step.Bind(Objects.Each(ObjectFilter.Or(listOf(attackingCreature, blockingCreature))), "those"), held(those))
    }

    // CR 611.2c, 502.3: what that player controls in their next untap step
    @Test
    fun whatTargetPlayerControlsDoesntUntapNext() {
        val player = Players.Target("player")
        sorcery("Dormant Season", "Lands target player controls don't untap during their next untap step.",
            held(Objects.Each(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(player)))), whose = player),
            targets = listOf(arcanum.api.TargetSlot("player", TargetKind.Players(PlayerFilter.Any), n(1), n(1))))
    }
}
