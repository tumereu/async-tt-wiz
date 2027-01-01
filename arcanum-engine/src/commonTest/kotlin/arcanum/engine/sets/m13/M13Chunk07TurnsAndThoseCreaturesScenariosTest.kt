package arcanum.engine.sets.m13

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic 2013 chunk 07 in play: the invented names carry the oracle text of Serra Avenger and Thundermaw Hellkite. */
class M13Chunk07TurnsAndThoseCreaturesScenariosTest {
    private val avenger = Cards.invent("Dawnbound Avenger", "{W}{W}", "Creature — Angel", """
        You can't cast Dawnbound Avenger during your first, second, or third turns of the game.
        Flying, vigilance
    """, "3/3")
    private val moment = Cards.invent("Lingering Moment", "{1}{U}", "Sorcery", "Take an extra turn after this one.")
    private val galewyrm = Cards.invent("Skybreaker Galewyrm", "{3}{R}{R}", "Creature — Dragon", """
        Flying
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        When this creature enters, it deals 1 damage to each creature with flying your opponents control. Tap those creatures.
    """, "5/5")
    private val ownFalcon = Cards.invent("Windward Falcon", "{2}{W}", "Creature — Bird", "Flying", "1/3")
    private val bobFalcon = Cards.invent("Harborwatch Falcon", "{2}{W}", "Creature — Bird", "Flying", "1/3")
    private val carolFalcon = Cards.invent("Skerry Falcon", "{2}{W}", "Creature — Bird", "Flying", "1/3")
    private val ogre = Cards.invent("Mudflat Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")

    /** Each player has the Avenger in hand, the mana for it, and enough cards to draw. */
    private fun Scenario.avengers() = players.forEach {
        it.battlefield("Plains", "Plains")
        it.hand(avenger)
        it.library(*Array(12) { "Plains" })
    }

    /** Goes to [player]'s main phase of turn [turn]: whether they may cast the Avenger then. */
    private fun Scenario.mayCastOn(turn: Int, player: ScenarioPlayer): Boolean {
        advanceTo(TurnStep.PrecombatMain, turn = turn)
        assertEquals(player.id, state.turn.active)
        return avenger in castable(player)
    }

    // ---- Dawnbound Avenger (Serra Avenger)

    // CR 601.3: with three players taking turns in order, Alice's turns are 1, 4, 7 and 10
    @Test
    fun theFourthTurnInTheRegularOrder() = scenario(players = 3) {
        avengers()
        assertFalse(avenger in castable(alice))
        assertFalse(mayCastOn(4, alice))
        assertFalse(mayCastOn(7, alice))
        assertTrue(mayCastOn(10, alice))
    }

    // CR 500.7: Alice's turns are 1, 2 (extra), 4 and 6, Bob's 3, 5, 7 and 9
    @Test
    fun anExtraTurnIsOneOfYourTurnsAndOfNobodyElses() = scenario {
        avengers()
        alice.hand(moment)
        alice.castsWithoutCosts(moment)
        playOut()
        assertFalse(mayCastOn(4, alice))
        assertTrue(mayCastOn(6, alice))
        assertFalse(mayCastOn(7, bob))
        assertTrue(mayCastOn(9, bob))
        bob.casts(avenger)
        playOut()
        expect { bob.battlefield has avenger }
    }

    // CR 500.11, 614.10: Bob skips his first turn, which he never began: his turns are 3, 5, 7 and 9, Alice's 1, 2, 4 and 6
    @Test
    fun aSkippedTurnIsNotOneOfYourTurns() = scenario {
        avengers()
        turn(number = 1)
        state._turn = state.turn.copy(skippedTurns = listOf(bob.id))
        assertFalse(mayCastOn(4, alice))
        assertTrue(mayCastOn(6, alice))
        assertFalse(mayCastOn(7, bob))
        assertTrue(mayCastOn(9, bob))
    }

    // CR 800.4: once Bob has left, Alice's turns are 1, 3, 5 and 7, Carol's 2, 4, 6 and 8
    @Test
    fun turnsGoOnBeingCountedAfterAPlayerLeft() = scenario(players = 3) {
        avengers()
        perform(Input.Concede(bob.id))
        assertFalse(mayCastOn(5, alice))
        assertFalse(mayCastOn(6, carol))
        assertTrue(mayCastOn(7, alice))
        assertTrue(mayCastOn(8, carol))
    }

    // ---- Skybreaker Galewyrm (Thundermaw Hellkite)

    // CR 608.2c, 120.3, 701.26a: each opponent's creatures with flying are damaged and tapped; the Galewyrm, Alice's own Falcon and the Ogre aren't
    @Test
    fun itTapsTheCreaturesItDamagedNotItself() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", ownFalcon)
        alice.hand(galewyrm)
        bob.battlefield(bobFalcon, ogre)
        carol.battlefield(carolFalcon)
        alice.casts(galewyrm)
        playOut()
        assertEquals(listOf(0, 0, 1, 0, 1), listOf(galewyrm, ownFalcon, bobFalcon, ogre, carolFalcon).map { state.obj(card(it))!!.damage })
        expect {
            galewyrm.tapped shouldBe false
            ownFalcon.tapped shouldBe false
            bobFalcon.tapped shouldBe true
            ogre.tapped shouldBe false
            carolFalcon.tapped shouldBe true
        }
    }
}
