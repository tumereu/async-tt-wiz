package arcanum.engine.turn

import arcanum.api.Ability
import arcanum.api.Designation
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.state.RoleObjects
import arcanum.engine.state.TriggerEvent
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.state.GameState
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin

/**
 * The monarch (CR 726): the player with [Designation.Monarch], at most one (726.3). Being the monarch gives two inherent triggered abilities with
 * no source, controlled by the player who was the monarch as they triggered (726.2), found by [inherent] with [RULE] as their origin.
 */
internal object Monarch {
    /** The origin of the monarch's inherent abilities on the Stack (CR 726.2): a rule's, with no source. */
    val RULE: AbilityOrigin.Rule = AbilityOrigin.Rule("monarch")

    /** CR 726.2: "At the beginning of the monarch's end step, that player draws a card." */
    private val DRAWS = Ability.Triggered(Trigger.On(emptyList()), Instructions(steps = listOf(Step.Do(Effect.Draw(Players.You, Value.Fixed(1))))),
        text = "At the beginning of the monarch's end step, that player draws a card.")

    /** CR 726.2: "Whenever a creature deals combat damage to the monarch, its controller becomes the monarch.": the creature's controller as this
     * resolves, or its last one if it left the battlefield (CR 608.2h). */
    private val PASSES = Ability.Triggered(Trigger.On(emptyList()), Instructions(steps = listOf(
        Step.Do(Effect.GiveDesignation(Players.ControllerOf(Objects.EventObject(EventRole.Source)), Designation.Monarch)))),
        text = "Whenever a creature deals combat damage to the monarch, its controller becomes the monarch.")

    /** The monarch's inherent abilities [change] triggers. */
    fun inherent(state: GameState, change: Change): List<WaitingTrigger> {
        val monarch = state.players.firstOrNull { !it.lost && Designation.Monarch in it.designations }?.id ?: return emptyList()
        return when (change) {
            is Change.Step -> if (Meaning.StepBegan in change.meanings && change.after.step == TurnStep.End && change.after.active == monarch)
                listOf(WaitingTrigger(monarch, DRAWS, RULE, null)) else emptyList()
            // Combat damage is dealt by creatures only (CR 510.1); each triggers it (CR 603.2c)
            is Change.Damage -> change.dealt.filter { it.combat && it.amount > 0 && it.recipient == TargetRef.Player(monarch) }.map { d ->
                WaitingTrigger(monarch, PASSES, RULE, null, event = TriggerEvent(listOf(RoleObjects(EventRole.Source, listOf(d.source)))),
                    snapshots = listOfNotNull(d.sourceSeen))
            }
            else -> emptyList()
        }
    }
}
