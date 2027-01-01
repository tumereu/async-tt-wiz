package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.Mechanic
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Comprehensive Rules review fixes, lane 2 batch 60: the creature types an effect sets replace those the objects had, unless "They're still lands." has
 * them keep all their types (CR 205.1a, b). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes60Test {
    private fun types(text: String): Mechanic.SetTypes =
        OracleParser.parse(OracleCard(name = "Shifting Notion P60", manaCost = "{4}{R}", typeLine = "Sorcery", text = text)).abilities
            .filterIsInstance<Ability.Spell>().single().instructions.steps.mapNotNull { ((it as? Step.Do)?.effect as? Effect.ApplyMechanics)?.mechanics }
            .flatten().filterIsInstance<Mechanic.SetTypes>().single()
    private fun creature(vararg subtypes: String, replaceTypes: Boolean, replaceSubtypes: Boolean) = Mechanic.SetTypes(add = listOf(CardType.Creature),
        addSubtypes = subtypes.map { SubtypeRef.Literal(Subtype(it)) }, replaceTypes = replaceTypes, replaceSubtypes = replaceSubtypes)

    // CR 205.1a
    @Test
    fun aNamedCreatureTypeReplacesTheOldOnes() = assertEquals(creature("Dragon", replaceTypes = true, replaceSubtypes = true),
        types("All creatures you control become 4/4 Dragon creatures with flying until end of turn."))

    // CR 205.1b
    @Test
    fun whatIsStillALandKeepsItsTypes() = assertEquals(creature("Elemental", replaceTypes = false, replaceSubtypes = false),
        types("All lands you control become 2/2 Elemental creatures until end of turn. They're still lands."))

    // Naming no creature type, it sets none
    @Test
    fun withNoCreatureTypeNamedNoneIsReplaced() = assertEquals(creature(replaceTypes = true, replaceSubtypes = false),
        types("All lands you control become 1/1 creatures until end of turn."))
}
