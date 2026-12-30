package arcanum.engine.sets.ths

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** THS fixes: "For each creature exiled this way, its controller ..." once for each, by who last controlled it (CR 608.2c, 608.2h). */
class ThsForEachFixesScenariosTest {
    private val purge = Cards.invent("Purge of the Pale Host", "{W}{W}", "Sorcery",
        "Exile all white creatures. For each creature exiled this way, its controller draws a card.")
    private val toll = Cards.invent("Toll of the Pale Host", "{W}{W}", "Sorcery",
        "Exile all white creatures. For each creature exiled this way, its controller loses 1 life.")
    private val mercy = Cards.invent("Mercy of the Pale Host", "{W}{W}", "Sorcery",
        "Exile all white creatures. For each creature exiled this way, its controller may draw a card.")
    private val muster = Cards.invent("Muster of the Pale Host", "{W}{W}", "Sorcery",
        "Exile all artifacts and creatures. For each creature exiled this way, its controller creates a 1/1 white Soldier creature token.")
    private val claim = Cards.invent("Wrongful Claim", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")
    private val hoplite = Cards.invent("Blanched Hoplite", "{W}", "Creature — Human Soldier", "", "1/1")
    private val acolyte = Cards.invent("Blanched Acolyte", "{1}{W}", "Creature — Human Cleric", "", "1/2")
    private val sentry = Cards.invent("Rustmind Sentry", "{2}", "Artifact", "")

    /** [spell] in Alice's hand. Two white creatures of Alice's and three of Bob's, one of which Alice owns; Carol has a red one. Bob's were there first. */
    private fun Scenario.board(spell: String) {
        players.forEach { it.library(*Array(8) { "Island" }) }
        bob.battlefield(hoplite, hoplite)
        alice.battlefield(acolyte, hoplite, hoplite)
        carol.battlefield(ogre)
        bob.hand(claim)
        alice.hand(spell)
        bob.castsWithoutCosts(claim, target = acolyte)
        playOut()
        expect { acolyte.controller shouldBe bob.id }
    }
    private fun Scenario.castsAndResolves(name: String) {
        alice.castsWithoutCosts(name)
        playOut()
    }
    private fun Scenario.hands() = players.map { state.player(it.id).hand.size }

    // CR 121.1, 608.2h: each player for their own, one they controlled but didn't own included
    @Test
    fun eachDrawsForTheirOwn() = scenario(players = 3) {
        board(purge)
        castsAndResolves(purge)
        assertEquals(listOf(2, 3, 0), hands())
        expect {
            acolyte.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Battlefield
        }
    }

    @Test
    fun eachLosesLifeForTheirOwn() = scenario(players = 3) {
        board(toll)
        castsAndResolves(toll)
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    /** Who is asked by [mercy], in order; each draws for the first creature they are asked about only. */
    private fun Scenario.askedByMercy(): List<PlayerId> {
        alice.castsWithoutCosts(mercy)
        resolve()
        val asked = mutableListOf<PlayerId>()
        while (pending is Decision.May) {
            val may = decision<Decision.May>()
            answer(Answer.YesNo(may.player !in asked))
            asked += may.player
        }
        assertEquals(listOf(1, 1, 0), hands())
        return asked
    }

    // CR 101.4, 121.2c: in turn order
    @Test
    fun eachChoosesForTheirOwnInTurnOrder() = scenario(players = 3) {
        board(mercy)
        assertEquals(listOf(alice.id, alice.id, bob.id, bob.id, bob.id), askedByMercy())
    }

    // CR 101.4, 121.2c: from the active player on, whoever cast it
    @Test
    fun theActivePlayerChoosesFirst() = scenario(players = 3) {
        turn(2, active = bob)
        board(mercy)
        assertEquals(listOf(bob.id, bob.id, bob.id, alice.id, alice.id), askedByMercy())
    }

    // CR 608.2c: nothing for the artifact
    @Test
    fun tokensOnlyForTheCreatures() = scenario(players = 3) {
        carol.battlefield(sentry)
        board(muster)
        castsAndResolves(muster)
        val tokens = state.battlefield.filter { state.objOrThrow(it).token }.groupingBy { view()[it]!!.controller }.eachCount()
        assertEquals(mapOf<PlayerId?, Int>(alice.id to 2, bob.id to 3, carol.id to 1), tokens)
    }
}
