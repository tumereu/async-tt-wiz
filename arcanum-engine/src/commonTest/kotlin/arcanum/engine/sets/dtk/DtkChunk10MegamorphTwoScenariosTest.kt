package arcanum.engine.sets.dtk

import arcanum.api.CounterKind
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** DTK chunk 10: a trigger on another permanent being turned face up, if it's a creature. */
class DtkChunk10MegamorphTwoScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val reminder = "(You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its megamorph cost and put a +1/+1 counter on it.)"
    private val ambushers = Cards.invent("Dustroad Ambushers", "{3}{G}", "Creature — Dog Warrior", """
        Whenever another permanent you control is turned face up, if it's a creature, put two +1/+1 counters on it.
        Megamorph {3}{G}{G} $reminder
    """.trimIndent(), "3/3")
    private val charger = Cards.invent("Dunewind Charger", "{4}{W}", "Creature — Beast", "Megamorph {4}{W} $reminder", "3/4")
    private val den = Cards.invent("Hidden Grotto Den", null, "Land", """
        {T}: Add {C}.
        Morph {2} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)
    """.trimIndent())

    /** [player] turns [name] face up for its morph or megamorph cost (CR 702.37e, 116.2b). */
    private fun Scenario.turnUp(name: String, player: ScenarioPlayer = alice) {
        val id = card(name)
        perform(Engine.options(state, player.id).filterIsInstance<Input.Activate>().single { it.source == id })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    private fun plains(count: Int): Array<String> = Array(count) { "Plains" }

    // CR 603.2, 702.37b: the megamorph counter as it turns up, then two more from the trigger
    @Test
    fun anotherCreatureTurnedUpGetsTwoMoreCounters() = scenario {
        alice.battlefield(*plains(5))
        alice.battlefield(ambushers)
        alice.battlefield(charger, faceDown = true)
        turnUp(charger)
        expect { charger.counters(p1p1) shouldBe 1 }
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            charger.counters(p1p1) shouldBe 3
            charger.power shouldBe 6
            ambushers.counters(p1p1) shouldBe 0
        }
    }

    // CR 109.5: "another": its own turning up gives only the megamorph counter
    @Test
    fun turnedUpItselfItDoesNotTrigger() = scenario {
        alice.battlefield(*Array(5) { "Forest" })
        alice.battlefield(ambushers, faceDown = true)
        turnUp(ambushers)
        assertTrue(state.stack.isEmpty())
        expect { ambushers.counters(p1p1) shouldBe 1 }
    }

    // CR 708.2a: face down it has no abilities
    @Test
    fun faceDownItDoesNotTrigger() = scenario {
        alice.battlefield(*plains(5))
        alice.battlefield(ambushers, charger, faceDown = true)
        turnUp(charger)
        assertTrue(state.stack.isEmpty())
        expect { charger.counters(p1p1) shouldBe 1 }
    }

    // CR 603.4: a land turned face up isn't a creature any more, so nothing triggers
    @Test
    fun landTurnedUpDoesNotTrigger() = scenario {
        alice.battlefield(*plains(2))
        alice.battlefield(ambushers)
        alice.battlefield(den, faceDown = true)
        turnUp(den)
        assertTrue(state.stack.isEmpty())
        expect { den.counters(p1p1) shouldBe 0 }
    }

    // CR 109.5: "you control": not a creature another player turns up
    @Test
    fun creatureOfAnotherPlayerDoesNotTrigger() = scenario(players = 3) {
        alice.battlefield(ambushers)
        carol.battlefield(*plains(5))
        carol.battlefield(charger, faceDown = true)
        while (state.priority.holder != carol.id) passPriority()
        turnUp(charger, carol)
        assertTrue(state.stack.isEmpty())
        expect { charger.counters(p1p1) shouldBe 1 }
    }
}
