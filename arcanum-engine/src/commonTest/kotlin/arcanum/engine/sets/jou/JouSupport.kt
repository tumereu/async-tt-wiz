package arcanum.engine.sets.jou

import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer

/** How many permanents [player] controls are tapped: with untapped lands only, what a cast cost. */
internal fun Scenario.tappedOf(player: ScenarioPlayer): Int =
    state.battlefield.count { state.obj(it)?.tapped == true && state.obj(it)?.controller == player.id }

/** [player] casts [name] choosing none of its "any number of" targets (CR 115.6), paid as suggested. */
internal fun Scenario.castsAtNothing(player: ScenarioPlayer, name: String) {
    player.casts(name)
    if (pending is Decision.Targets) answer(Answer.Targets(emptyList()))
    (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
}
