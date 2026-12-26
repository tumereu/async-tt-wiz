package arcanum.api

import kotlin.test.Test
import kotlin.test.assertEquals

/** [AsCastReferences]: the "as it was cast" conditions an invented card asks, its own and the ones it grants. */
class AsCastReferencesTest {
    private val yourTurn: Condition = Condition.YourTurn
    /** "When this creature enters, if you cast it during your turn, ..." (the condition only matters here) */
    private val entersIfCast = Ability.Triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)),
        Instructions(steps = emptyList()), interveningIf = Condition.AsCast(yourTurn))
    private fun face(vararg abilities: Ability) = FaceDefinition("Hall Mentor", ManaCost.parse("{2}{W}"), types = listOf(CardType.Enchantment),
        abilities = abilities.toList())

    // CR 601.2i, 400.7d: its own enters trigger asks how its spell was cast
    @Test fun itsOwnAbilityCounts() {
        assertEquals(listOf(yourTurn), AsCastReferences.of(face(entersIfCast)))
    }

    // CR 400.7b, 613.1f: "Creatures you control have \"When this creature enters, if you cast it ...\"": the granted ability counts too
    @Test fun aGrantedAbilityCounts() {
        val grants = Ability.Static(listOf(Mechanic.GainAbilities(listOf(entersIfCast))),
            Affected.Objects(Objects.Each(ObjectFilter.ControlledBy(PlayerFilter.You))))
        assertEquals(listOf(yourTurn), AsCastReferences.of(CardDefinition(Layout.Normal, listOf(face(grants)))))
        assertEquals(emptyList(), AsCastReferences.of(face()))
    }
}
