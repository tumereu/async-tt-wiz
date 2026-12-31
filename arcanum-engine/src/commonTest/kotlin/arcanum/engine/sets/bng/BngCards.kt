package arcanum.engine.sets.bng

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.sets.ltr.playOut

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

/** Plain creatures and moves of the chunk 06 and 07 scenarios. */
internal object BngPlain {
    val bear = Cards.invent("Polisward Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    val ox = Cards.invent("Polisward Ox", "{G}", "Creature — Ox", "", "1/1")
    val ogre = Cards.invent("Polisward Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    val hawk = Cards.invent("Polisward Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    val goblin = Cards.invent("Polisward Goblin", "{R}", "Creature — Goblin", "", "1/1")
    val golem = Cards.invent("Polisward Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    val wolf = Cards.invent("Polisward Wolf", "{G}", "Creature — Wolf", "", "2/2")
    val rat = Cards.invent("Polisward Rat", "{B}", "Creature — Rat", "", "1/1")
    val study = Cards.invent("Polisward Study", "{U}", "Sorcery", "Draw a card.")
    val slay = Cards.invent("Polisward Doom", "{B}", "Instant", "Destroy target creature.")
    val unbind = Cards.invent("Unbind the Charm", "{G}", "Instant", "Destroy target enchantment.")
    val balm = Cards.invent("Polisward Balm", "{W}", "Instant", "You gain 3 life.")
    val jolt = Cards.invent("Polisward Jolt", "{R}", "Instant", "Polisward Jolt deals 2 damage to target creature.")
}

/** Each blocker to attacker pair [player] is offered now, by name (CR 509.1b). */
internal fun Scenario.pairsOf(player: ScenarioPlayer): Set<Pair<String, String>> {
    fun name(id: arcanum.engine.state.ObjectId) = view()[id]!!.characteristics!!.name!!
    return arcanum.engine.Engine.options(state, player.id).filterIsInstance<arcanum.engine.input.Input.DeclareBlockers>()
        .flatMap { d -> d.blocks.map { name(it.blocker) to name(it.attacker) } }.toSet()
}

/** [attacker] attacks [defender] with [names] in turn 1 (Alice) or 2, and the declare blockers step begins. */
internal fun Scenario.attacksToBlocks(attacker: ScenarioPlayer, vararg names: String, defender: ScenarioPlayer? = null) {
    if (attacker != alice) turn(number = 2, active = attacker)
    advanceTo(TurnStep.DeclareAttackers)
    attacker.attacks(*names, defender = defender?.id?.value)
    playOut()
    advanceTo(TurnStep.DeclareBlockers)
}
