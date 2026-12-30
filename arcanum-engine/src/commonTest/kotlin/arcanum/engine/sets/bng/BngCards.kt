package arcanum.engine.sets.bng

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer

/** Cards and moves the Born of the Gods (BNG) scenarios share. The cards are invented (D15). */
internal object BngCards {
    /** Sees what enters as an enchantment: a life for each. */
    val tallier = Cards.invent("Shrine Tallier", "{1}{W}", "Creature — Human", "Whenever an enchantment you control enters, you gain 1 life.", "1/1")
    /** Untaps a creature outside the untap step. */
    val rouse = Cards.invent("Rouse the Weary", "{U}", "Instant", "Untap target creature.")
    val scour = Cards.invent("Scour the Marks", "{U}", "Instant", "Remove all counters from target permanent.")
}

/** Plays from the end step of the player before Alice to her upkeep, with [players] in the game: her tapped permanents untap, and the inspired
 * abilities that triggered are on the Stack, or ask for their targets (CR 502.3, 603.3). Call it last in the setup. */
internal fun Scenario.untapsForAlice(players: Int = 2) {
    val before: ScenarioPlayer = if (players == 2) bob else carol
    turn(number = players, active = before, step = TurnStep.End)
    advanceTo(TurnStep.Upkeep, turn = players + 1)
}
