package arcanum.engine.sets.m14

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/** Magic 2014 chunk 10 in play: repeats the audit doubted. The invented names carry the oracle text of Darksteel Ingot and Frost Breath. */
class M14Chunk10AuditScenariosTest {
    private val hob = Cards.invent("Quarry Hob", "{2}{U}", "Creature — Goblin", "", "2/2")
    private val farmer = Cards.invent("Hedge Farmer", "{W}", "Creature — Human Peasant", "", "1/1")
    private val scatter = Cards.invent("Scatter the Relic", "{R}", "Instant", "Destroy target artifact.")
    private val ingot = Cards.invent("Nightsteel Ingot", "{3}", "Artifact", """
        Indestructible (Effects that say "destroy" don't destroy this artifact.)
        {T}: Add one mana of any color.
    """)
    private val breath = Cards.invent("Rime Breath", "{2}{U}", "Instant",
        "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.")

    // CR 106.1b, 605.3b, 702.12b
    @Test
    fun ingotGivesAnyColorAndCantBeDestroyed() {
        for (color in Color.all) scenario {
            alice.battlefield(ingot)
            bob.hand(scatter)
            bob.castsWithoutCosts(scatter, target = ingot)
            resolveAll()
            alice.activates(ingot)
            assertEquals(Color.all.toSet(), decision<Decision.ChooseColor>().among.toSet())
            answer(Answer.ColorChoice(color))
            assertEquals(listOf<Color?>(color), alice.pool.map { it.color })
            expect {
                ingot.zone shouldBe Zone.Battlefield
                bob.graveyard has scatter
            }
        }
    }

    private fun Scenario.upkeepOf(turn: Int, tappedHob: Boolean, tappedFarmer: Boolean) {
        advanceTo(TurnStep.Upkeep, turn = turn)
        expect {
            hob.tapped shouldBe tappedHob
            farmer.tapped shouldBe tappedFarmer
        }
    }

    // CR 502.3, 611.2c: with two controllers each creature misses its own controller's next untap step, and only that one
    @Test
    fun breathHoldsEachForItsOwnControllersUntapStep() = scenario(players = 3) {
        for (p in listOf(alice, bob, carol)) p.library(*Array(6) { "Island" })
        alice.battlefield("Island", "Island", "Island")
        alice.hand(breath)
        bob.battlefield(hob)
        carol.battlefield(farmer)
        alice.casts(breath, targets = listOf(hob, farmer))
        resolveAll()
        expect {
            hob.tapped shouldBe true
            farmer.tapped shouldBe true
        }
        upkeepOf(turn = 2, tappedHob = true, tappedFarmer = true)
        upkeepOf(turn = 3, tappedHob = true, tappedFarmer = true)
        upkeepOf(turn = 4, tappedHob = true, tappedFarmer = true)
        upkeepOf(turn = 5, tappedHob = false, tappedFarmer = true)
        upkeepOf(turn = 6, tappedHob = false, tappedFarmer = false)
    }
}
