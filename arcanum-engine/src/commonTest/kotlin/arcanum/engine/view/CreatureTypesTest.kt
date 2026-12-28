package arcanum.engine.view

import arcanum.api.Subtype
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** The engine's creature types are the ones the parser knows, which a player's picker offers (CR 205.3e, 205.3m). */
class CreatureTypesTest {
    // CR 205.3m
    @Test
    fun theyAreTheParsersCreatureTypes() {
        val parsers = OracleParser.subtypes.map { Subtype(it.replace('’', '\'')) }.filter { Subtypes.kindOf(it) == SubtypeKind.Creature }.toSet()
        assertEquals(parsers, Subtypes.creatureTypes)
    }

    @Test
    fun noneIsInAnotherList() = assertEquals(emptyList(), Subtypes.creatureTypes.filter { Subtypes.kindOf(it) != SubtypeKind.Creature })
}
