package arcanum.parser.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals

/** Comprehensive Rules review fixes, lane 2 batch 68: "each of that creature's colors" after exiling it. Invented cards. */
class Reaudit2CrFixes68Test {
    // CR 702.16i, 608.2h: the creature that was exiled, as it last was, not the card in exile
    @Test
    fun theColorsAreThoseOfTheCreatureThatWasExiled() {
        val text = "Exile target creature an opponent controls. Creatures you control gain protection from each of that creature's colors until end of turn."
        val effects = OracleParser.parse(OracleCard(name = "Hue Banishment P68", manaCost = "{1}{W}", typeLine = "Sorcery", text = text)).abilities
            .filterIsInstance<Ability.Spell>().single().instructions.steps.map { (it as Step.Do).effect }
        val exiled = Objects.Bound((effects.first() as Effect.Move).preBind!!)
        val gained = (effects.last() as Effect.ApplyMechanics).mechanics.filterIsInstance<Mechanic.GainAbilities>().single().abilities
        assertEquals(listOf<Ability>(Keyword.Protection(ObjectFilter.Shares(SharedQuality.Color, exiled))), gained)
    }
}
