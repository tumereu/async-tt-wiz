package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Comprehensive Rules review fixes, lane 2 batch 50: what spells "you cast" are given is for the spells you cast, not for a copy, which isn't cast (CR 707.10),
 * and also for one another player gained control of (CR 601.2i). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes50Test {
    private val youCast = ObjectFilter.WasCast(by = PlayerFilter.You)
    private val spell = ObjectFilter.Category(ObjectCategory.Spell)
    private val instantOrSorcery = ObjectFilter.Or(listOf(ObjectFilter.Type(CardType.Instant), ObjectFilter.Type(CardType.Sorcery)))

    private fun enchantment(name: String, text: String) = card(name = name, cost = "{2}{G}", type = "Enchantment", text = text)
    private fun gives(mechanic: Mechanic, vararg spells: ObjectFilter) =
        Ability.Static(listOf(mechanic), affects = Affected.Objects(Objects.Each(ObjectFilter.And(spells.toList()))))
    private fun has(keyword: Keyword) = Mechanic.GainAbilities(listOf(keyword))

    @Test
    fun creatureSpellsYouCastHave() = enchantment("Valley Choir P50", "Creature spells you cast have offspring {2}.") parsesTo
        abilities(gives(has(Keyword.Offspring(Cost.mana(ManaCost.parse("{2}")!!))), ObjectFilter.Type(CardType.Creature), spell, youCast))

    @Test
    fun instantAndSorcerySpellsYouCastHave() = enchantment("Tempest Rostrum P50", "Instant and sorcery spells you cast have storm.") parsesTo
        abilities(gives(has(Keyword.Storm), instantOrSorcery, spell, youCast))

    @Test
    fun spellsYouCastFromExileHave() = enchantment("Exiles' Muster P50", "Spells you cast from exile have convoke.") parsesTo
        abilities(gives(has(Keyword.Convoke), spell, ObjectFilter.WasCast(from = Zone.Exile, by = PlayerFilter.You)))

    @Test
    fun creatureSpellsYouCastCantBeCountered() = enchantment("Sheltering Thicketry P50", "Creature spells you cast can't be countered.") parsesTo
        abilities(gives(Mechanic.CantBeCountered, ObjectFilter.Type(CardType.Creature), spell, youCast))

    // CR 112.2: "you control" is another matter: copies and spells gained control of too
    @Test
    fun creatureSpellsYouControlCantBeCountered() = enchantment("Sheltering Canopy P50", "Creature spells you control can't be countered.") parsesTo
        abilities(gives(Mechanic.CantBeCountered, ObjectFilter.Type(CardType.Creature), spell, ObjectFilter.ControlledBy(PlayerFilter.You)))
}
