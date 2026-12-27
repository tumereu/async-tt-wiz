package arcanum.engine.sets.soi

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario

/** Plain invented cards of the Shadows over Innistrad scenarios (D15), one of each card type, for delirium. */
internal object Soi {
    val drudge: String = Cards.invent("Bogside Drudge", "{1}{B}", "Creature — Zombie", pt = "2/2")
    val hauler: String = Cards.invent("Moorland Hauler", "{2}{W}", "Creature — Human", pt = "2/3")
    val fenHeron: String = Cards.invent("Fen Heron", "{U}", "Creature — Bird", "Flying", "1/1")
    val peatHeron: String = Cards.invent("Peat Heron", "{U}", "Creature — Bird", "Flying", "1/1")
    val lantern: String = Cards.invent("Guttering Lantern", "{1}", "Artifact")
    val damp: String = Cards.invent("Creeping Damp", "{1}{B}", "Enchantment")
    /** Two card types on one card. */
    val sentry: String = Cards.invent("Rust-Eaten Sentry", "{2}", "Artifact Creature — Construct", pt = "2/1")
    val dirge: String = Cards.invent("Tolling Dirge", "{B}", "Sorcery", "Each player loses 1 life.")
    val mire: String = Cards.invent("Saltgrass Mire", null, "Land", "{T}: Add {B}.")
    val renna: String = Cards.invent("Lantern Keeper Renna", "{3}{W}", "Legendary Planeswalker — Renna", "[+1]: You gain 1 life.", loyalty = "3")

    /** A graveyard with three card types (land, creature, artifact), and with four: delirium. */
    val threeTypes: Array<String> = arrayOf("Swamp", hauler, lantern)
    val delirious: Array<String> = arrayOf("Swamp", hauler, lantern, damp)
}

/** The numbers (values of X) the open question offers Alice. */
internal fun Scenario.offeredNumbers(): List<Int> =
    Engine.options(state, alice.id).mapNotNull { ((it as? Input.Answer)?.answer as? Answer.Number)?.value }
