package arcanum.parser.sets.kld

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 09: permanents that enter tapped, always, for the opponents only, or unless you control few other lands (CR 614.1c). */
class KldChunk09ReplacementTest {
    /** "This land enters tapped unless you control two or fewer other lands." and its two colors. */
    private fun fastLand(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control two or fewer other lands.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(
        static(
            Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.EntersTapped)),
            condition = Condition.Not(Condition.Compare(count(and(another, land, you)), Comparison.AtMost, n(2))),
        ),
        addEither(a, b),
    )

    /** "This land enters tapped." and its two colors. */
    private fun tapLand(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    // CR 614.1c, 603.6a
    @Test
    fun provostsEdict() = card(
        name = "Provosts' Edict",
        cost = "{W}",
        type = "Enchantment",
        text = """
            Creatures your opponents control enter tapped.
            Whenever a creature an opponent controls enters, you gain 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(creatureOpponentControls, to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
        triggered(enters(creatureOpponentControls), gainLife(1)),
    )

    // CR 614.1c
    @Test
    fun gloamreedFen() = fastLand("Gloamreed Fen", "B", "G")

    // CR 614.1c
    @Test
    fun glasshouseRefuge() = fastLand("Glasshouse Refuge", "G", "U")

    // CR 614.1c
    @Test
    fun hushedCloister() = fastLand("Hushed Cloister", "W", "B")

    // CR 614.1c
    @Test
    fun rousingOverlook() = fastLand("Rousing Overlook", "R", "W")

    // CR 614.1c
    @Test
    fun copperfallChannel() = fastLand("Copperfall Channel", "U", "R")

    // CR 614.1c
    @Test
    fun marblecutPit() = tapLand("Marblecut Pit", "R", "W")

    // CR 614.1c
    @Test
    fun fernshadeBrook() = tapLand("Fernshade Brook", "G", "U")

    // CR 614.1c, 107.14; CR 602.5, 605.1a: no exception for mana abilities, so they can't be activated either (manaAbilities = true)
    @Test
    fun stasisSnareEngine() = card(
        name = "Stasis Snare Engine",
        cost = "{3}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            When this artifact enters, you get {E}{E} (two energy counters).
            {T}, Pay {E}: Tap target creature or planeswalker. Its activated abilities can't be activated this turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        entersGetEnergy(2),
        activated(
            cost(tap, payEnergy(1)),
            tapIt(target("permanent")),
            untilEndOfTurn(target("permanent"), Mechanic.CantBeActivated(manaAbilities = true)),
            targets = listOf(slot("permanent", or(creature, planeswalker))),
        ),
    )

    // CR 614.1c, 611.3a: the condition is checked continuously
    @Test
    fun foundryBruiser() = card(
        name = "Foundry Bruiser",
        cost = "{1}{B}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = """
            This creature enters tapped.
            This creature has menace as long as you control an artifact.
        """,
    ) parsesTo abilities(
        entersTapped,
        static(has(Keyword.Menace), condition = Condition.Exists(and(artifact, you), atLeast = 1)),
    )
}
