package arcanum.engine.sets.ogw

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer

/** Plain supporting cards shared by the Oath of the Gatewatch card scenarios (invented, D15). */
internal object OgwPlain {
    /** A basic land without a basic land type, for colourless mana (CR 107.4c, 305.6). */
    val barren = Cards.invent("Barrenfield", null, "Basic Land", "{T}: Add {C}.")
    /** The name of the tokens "1/1 colorless Eldrazi Scion creature token" makes (CR 111.4). */
    const val SCION = "Eldrazi Scion Token"
}

/** The cards [player] may cast now, as the engine offers them, each once. */
internal fun Scenario.castable(player: ScenarioPlayer = alice): List<String?> =
    Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }.distinct()

/** The objects whose activated abilities [player] may activate now, as the engine offers them, once for each ability. */
internal fun Scenario.activatable(player: ScenarioPlayer = alice): List<String?> =
    Engine.options(state, player.id).filterIsInstance<Input.Activate>().map { nameOf(state.objOrThrow(it.source)) }
