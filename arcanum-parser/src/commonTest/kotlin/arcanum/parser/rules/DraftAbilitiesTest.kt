package arcanum.parser.rules

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Abilities that act only during a draft (CR 905.2: "Some cards have abilities that function during the draft"; drafting a card
 * face up, CR 905.2c): read as abilities that do nothing in a game, so the card plays by its other abilities (Cogwork Librarian's
 * wordings).
 */
class DraftAbilitiesTest {
    /** An ability that works in no zone of a game. */
    private val draftOnly = Ability.Static(emptyList(), Affected.Objects(Objects.Self), functionsIn = emptyList())

    // CR 905.2, 905.2c: both draft lines are read, each an ability working in no zone of a game; the card's other ability still reads
    @Test
    fun gearboundArchivist() = card(
        name = "Gearbound Archivist",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        text = """
            Flying
            Draft this card face up.
            As you draft a card, you may draft an additional card from that booster pack. If you do, put this card into that booster pack.
        """,
        pt = "3/3",
    ) parsesTo abilities(Keyword.Flying, draftOnly, draftOnly)

    // CR 905.2, 905.2c: the same lines naming the card by its name
    @Test
    fun gearboundCataloguerByName() = card(
        name = "Gearbound Cataloguer",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        text = """
            Draft Gearbound Cataloguer face up.
            As you draft a card, you may draft an additional card from that booster pack. If you do, put Gearbound Cataloguer into that booster pack.
        """,
        pt = "3/3",
    ) parsesTo abilities(draftOnly, draftOnly)

    // CR 905.2c: a draft line naming another card isn't read as this card's
    @Test
    fun anotherCardsNameIsNotRead() {
        val face = OracleParser.parse(card(name = "Gearbound Sorter", cost = "{4}", type = "Artifact Creature — Construct",
            text = "Draft Cogwheel Sage face up.", pt = "3/3"))
        assertTrue(face.abilities.single() is Ability.Unparsed, "${face.abilities}")
    }
}
