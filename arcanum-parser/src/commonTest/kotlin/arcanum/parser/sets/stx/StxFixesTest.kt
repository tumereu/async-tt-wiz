package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** STX fixes: zone phrases bound to the alternative they name. */
class StxFixesTest {
    // CR 115.1, 109.2, 405.1: "nonland permanent or card in a graveyard": "in a graveyard" belongs to "card" only (a permanent is on
    // the battlefield); the mana value applies to both alternatives
    @Test
    fun aPermanentOrCardInAGraveyardWithManaValue() = card(
        name = "Archive Purge Test",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target nonland permanent or card in a graveyard with mana value 2 or less.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile),
            targets = listOf(slot("card", and(or(and(nonland, permanentFilter), and(cardFilter, inZone(Zone.Graveyard))),
                manaValue(Comparison.AtMost, 2))))),
    )

    // CR 115.1, 109.2: the same without the mana value
    @Test
    fun aPermanentOrCardInAGraveyard() = card(
        name = "Curriculum Purge",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target nonland permanent or card in a graveyard.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile),
            targets = listOf(slot("card", or(and(nonland, permanentFilter), and(cardFilter, inZone(Zone.Graveyard)))))),
    )
}
