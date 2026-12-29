package arcanum.engine.sets.dtk

import arcanum.api.Zone
import arcanum.engine.action.Knowledge
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK chunk 14: a permanent that lets its controller look at face-down creatures, and every player's tokens shrunk. */
class DtkChunk14LifeLookPtMoveScenariosTest {
    private val keeper = Cards.invent("Keeper of the Lantern", "{1}", "Artifact Creature — Golem",
        "You may look at face-down creatures you don't control any time.", "1/2")
    private val blight = Cards.invent("Virulent Blight", "{2}{B}", "Enchantment", "Creature tokens get -2/-2.")
    private val muster = Cards.invent("Dtk14 Muster", "{W}", "Instant", "Create two 1/1 white Soldier creature tokens.")
    private val den = Cards.invent("Dtk14 Den", "{G}", "Instant", "Create a 3/3 green Beast creature token.")
    private val bear = Cards.invent("Dtk14 Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 708.5: only its controller, and only while it is on the battlefield
    @Test
    fun theKeepersControllerLooksAtFaceDownCreatures() = scenario(players = 3) {
        alice.battlefield(keeper)
        bob.battlefield(bear, faceDown = true)
        val hidden = card(bear)
        assertTrue(Knowledge.lookable(state, view()).contains(hidden to alice.id))
        assertFalse(Knowledge.lookable(state, view()).contains(hidden to carol.id))
        move(keeper, Zone.Graveyard)
        assertFalse(Knowledge.lookable(state, view()).contains(hidden to alice.id))
    }

    // CR 613.4c, 704.5f: an opponent's tokens too, nontoken creatures not
    @Test
    fun theBlightShrinksEveryPlayersTokens() = scenario {
        alice.battlefield(blight)
        bob.battlefield(bear, "Plains", "Forest")
        bob.hand(muster, den)
        turn(active = bob)
        bob.casts(muster)
        playOut()
        bob.casts(den)
        playOut()
        assertEquals(0, tokens("Soldier Token").size)
        assertEquals(1, tokens("Beast Token").size)
        expect {
            "Beast Token".power shouldBe 1
            bear.power shouldBe 2
        }
    }
}
