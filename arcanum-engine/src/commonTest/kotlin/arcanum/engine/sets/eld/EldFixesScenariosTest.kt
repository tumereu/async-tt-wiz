package arcanum.engine.sets.eld

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** ELD fixes: the invented names carry the oracle text of The Cauldron of Eternity. */
class EldFixesScenariosTest {
    private val pot = Cards.invent("The Pot of Ages", "{10}{B}{B}", "Legendary Artifact", """
        This spell costs {2} less to cast for each creature card in your graveyard.
        Whenever a creature you control dies, put it on the bottom of its owner's library.
        {2}{B}, {T}, Pay 2 life: Return target creature card from your graveyard to the battlefield. Activate only as a sorcery.
    """)
    private val sway = Cards.invent("Swayed Allegiance", "{2}{U}", "Sorcery", "Gain control of target creature.")
    private val unmaking = Cards.invent("Sudden Unmaking", "{1}{B}", "Instant", "Destroy target creature.")
    private val hireling = Cards.invent("Hulking Hireling", "{2}{R}", "Creature — Ogre", "", "3/3")

    // CR 400.3, 400.6, 603.10a: a creature alice controls but carol owns dies; the trigger is alice's, and the card goes to
    // the bottom of its owner's (carol's) library, never its controller's
    @Test
    fun aStolenCreatureGoesToTheBottomOfItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield(pot, "Island", "Island", "Island", "Swamp", "Swamp")
        alice.hand(sway, unmaking)
        alice.library("Island", "Island")
        carol.library("Swamp", "Swamp")
        carol.battlefield(hireling)
        alice.casts(sway, target = hireling, paying = listOf("Island", "Island#1", "Island#2"))
        resolveAll()
        expect { hireling.controller shouldBe alice.id }
        alice.casts(unmaking, target = hireling, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        assertEquals(card(hireling, zone = Zone.Library), state.player(carol.id).library.last())
        assertEquals(3, state.player(carol.id).library.size)
        assertEquals(2, state.player(alice.id).library.size)
        assertFalse(state.player(carol.id).graveyard.any { nameOf(state.objOrThrow(it)) == hireling })
    }
}
