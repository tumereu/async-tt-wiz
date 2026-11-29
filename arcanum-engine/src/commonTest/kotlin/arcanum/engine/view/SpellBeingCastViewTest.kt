package arcanum.engine.view

import arcanum.api.Ability
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The view of a card while it is being cast: already a spell on the Stack (CR 601.2a), so continuous effects that apply to
 * spells apply to it (CR 613.1) as its costs are determined (CR 601.2b). */
class SpellBeingCastViewTest {
    private val defiler = Cards.invent("Hallowed Despoiler", "{3}{W}{W}", "Creature — Phyrexian Human", """
        As an additional cost to cast white permanent spells, you may pay 2 life. Those spells cost {W} less to cast if you paid life this way. This effect reduces only the amount of white mana you pay.
    """, "5/5")
    private val knight = Cards.invent("Hallowed Test Knight", "{1}{W}{W}", "Creature — Human Knight", "", "2/2")

    // CR 601.2a, 601.2b, 613.1f: while the Knight is cast (its optional costs asked), the view of it has the optional additional
    // cost the Despoiler gives white permanent spells
    @Test
    fun theViewOfASpellBeingCastIncludesAGrantedOptionalAdditionalCost() = scenario {
        alice.battlefield(defiler, "Plains", "Plains")
        alice.hand(knight)
        alice.casts(knight)
        assertIs<Decision.May>(pending, "the Despoiler's cost is asked: $pending")
        val announcing = assertIs<Continuation.Announcing>(state.pending?.continuation)
        val card = assertIs<Announced.Spell>(announcing.what).card
        assertEquals(Zone.Stack, state.obj(card)?.zone)
        val abilities = assertNotNull(Engine.view(state)[card]?.characteristics).abilities
        val granted = abilities.filter { it.origin is AbilityOrigin.FromAbility }
        assertTrue(granted.any { inst ->
            (inst.ability as? Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.AdditionalCost && it.optional }
        }, "the granted optional cost is the spell's: $abilities")
    }
}
