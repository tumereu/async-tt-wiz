package arcanum.parser.sets.jou

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CostChange
import arcanum.api.DefinitionChecks
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Value
import arcanum.parser.OracleParser
import arcanum.parser.cube.card
import kotlin.test.Test
import kotlin.test.assertEquals

/** JOU sweep: a cost that counts targets counts the spell's, whatever its slots are named (CR 601.2c, 601.2f). */
class JouSweepTest {
    // Slots of cards in graveyards, of players, of spells and of several kinds beside each other: none of them is guessed from a noun
    @Test
    fun aCostPerTargetNamesNoSlot() {
        listOf(
            "Return up to two target creature cards from your graveyard to your hand.",
            "Any number of target players each draw a card.",
            "Destroy target artifact and target creature.",
            "Destroy up to one target artifact, up to one target creature, and up to one target enchantment.",
            "Any number of target creatures each get +2/+2 until end of turn.\nTarget player draws a card.",
        ).forEach { does ->
            val face = OracleParser.parse(card("Jou Sweep Volley", "{G}", "Sorcery", "Strive — This spell costs {1}{G} more to cast for each target beyond the first.\n$does"))
            assertEquals(emptyList(), face.abilities.filterIsInstance<Ability.Unparsed>(), does)
            assertEquals(emptyList(), DefinitionChecks.problems(CardDefinition(Layout.Normal, listOf(face))), does)
            val more = (face.abilities.first() as Ability.Static).mechanics.filterIsInstance<Mechanic.CostChange>().single().change as CostChange.More
            assertEquals(Value.Max(listOf(Value.Fixed(0), Value.Difference(Value.TargetsOf(arcanum.api.Objects.Self), Value.Fixed(1)))), more.times, does)
        }
    }
}
