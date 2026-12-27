package arcanum.engine.action

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * STK-293 (owner, 2026-12-27), CR 616.1e, f, 702.82a: a creature with devour entering while another of its player's creatures has an ability that changes how
 * creatures enter: they choose the order only where that ability is a drawback for them, since sacrificing its creature first spares them it; a bonus applies
 * first unasked.
 */
class DevourOrderScenariosTest {
    private val drake = Cards.invent("Order Drake", "{3}{R}", "Creature — Dragon",
        "Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)", "3/3")
    private val dozer = Cards.invent("Order Dozer", "{1}{G}", "Creature — Bear", "Creatures you control enter tapped.", "2/2")
    private val elder = Cards.invent("Order Elder", "{1}{G}", "Creature — Elf", "Each other creature you control enters with an additional +1/+1 counter on it.", "1/1")
    private val blight = Cards.invent("Order Blight", "{1}{B}", "Creature — Horror", "Each other creature you control enters with an additional -1/-1 counter on it.", "1/1")
    private val pillow = Cards.invent("Order Pillow", "{1}", "Artifact", "Creatures you control enter tapped.")

    private fun Scenario.first(source: String): Decision.ChooseReplacement {
        val d = assertIs<Decision.ChooseReplacement>(pending, "the order is asked")
        answer(Answer.Replacement(d.options.single { it.source == card(source) }.index))
        return d
    }

    // STK-293, CR 616.1f: the Dozer sacrificed first, its ability no longer applies: the Drake enters untapped; the other way round it enters tapped
    @Test fun aDrawbackIsAskedAndDevouredItNoLongerApplies() {
        for (devourFirst in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(dozer)
            alice.hand(drake)
            alice.castsWithoutCosts(drake)
            resolve()
            assertEquals(alice.id, first(if (devourFirst) drake else dozer).player)
            playOut(dozer)
            val entered = state.objOrThrow(card(drake))
            assertEquals(!devourFirst, entered.tapped, "devour first: $devourFirst")
            expect { drake.power shouldBe 4 }
        }
    }

    // STK-293: counters that make it smaller are a drawback too: devoured first they don't come
    @Test fun countersThatShrinkItAreADrawback() {
        for (devourFirst in listOf(true, false)) scenario {
            alice.battlefield(blight)
            alice.hand(drake)
            alice.castsWithoutCosts(drake)
            resolve()
            first(if (devourFirst) drake else blight)
            playOut(blight)
            expect { drake.power shouldBe if (devourFirst) 4 else 3 }
        }
    }

    // STK-293: the Elder's additional counter comes first unasked, and the Elder may still be devoured: both counters
    @Test fun aBonusIsntAsked() = scenario {
        alice.battlefield(elder)
        alice.hand(drake)
        alice.castsWithoutCosts(drake)
        resolve()
        assertIs<Decision.ChooseObjects>(pending, "what to devour, no order")
        playOut(elder)
        expect { drake.power shouldBe 5 }
    }

    // STK-293: with both, the bonus applies first unasked, then the order of the drawback and devour is asked
    @Test fun aBonusBesideADrawbackStillComesFirst() = scenario {
        alice.battlefield(elder, dozer)
        alice.hand(drake)
        alice.castsWithoutCosts(drake)
        resolve()
        assertEquals(setOf(card(dozer), card(drake)), first(drake).options.map { it.source }.toSet())
        playOut(elder, dozer)
        assertFalse(state.objOrThrow(card(drake)).tapped)
        expect { drake.power shouldBe 6 }
    }

    // STK-293: what devour can't sacrifice (an artifact, another player's creature) makes no order to choose
    @Test fun whatCantBeDevouredIsntAsked() = scenario(players = 3) {
        alice.battlefield(pillow, elder)
        bob.battlefield(dozer)
        alice.hand(drake)
        alice.castsWithoutCosts(drake)
        resolve()
        assertIs<Decision.ChooseObjects>(pending)
        playOut()
        assertTrue(state.objOrThrow(card(drake)).tapped)
    }

    // STK-293, CR 111.2: a token created with devour asks the same
    @Test fun aTokenWithDevourAsksToo() = scenario {
        val call = Cards.invent("Order Call", "{3}{R}", "Sorcery", "Create a 1/1 red Dragon creature token with devour 1.")
        alice.battlefield(dozer)
        alice.hand(call)
        alice.castsWithoutCosts(call)
        resolve()
        val d = assertIs<Decision.ChooseReplacement>(pending, "the order is asked")
        answer(Answer.Replacement(d.options.single { it.source != card(dozer) }.index))
        playOut(dozer)
        val token = state.battlefield.single { state.objOrThrow(it).isToken }
        assertFalse(state.objOrThrow(token).tapped)
        assertEquals(2, view()[token]!!.power)
    }
}
