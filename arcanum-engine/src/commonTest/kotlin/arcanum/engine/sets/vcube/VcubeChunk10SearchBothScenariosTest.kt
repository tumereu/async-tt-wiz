package arcanum.engine.sets.vcube

import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** VCUBE chunk 10: a library and graveyard searched together for a number of cards, the rest exiled. */
class VcubeChunk10SearchBothScenariosTest {
    private val winnow = Cards.invent("Winnow to Five", "{B}{B}{B}", "Sorcery", "Search your library and graveyard for five cards and exile the rest. " +
        "Put the chosen cards on top of your library in any order. You lose half your life, rounded up.")
    private fun beast(name: String) = Cards.invent("Vcube Winnowed $name", "{G}", "Creature — Beast", "", "1/1")
    private val lib = listOf("Ant", "Bat", "Cat", "Dog").map(::beast)
    private val grave = listOf("Eel", "Fox", "Gnu").map(::beast)

    private fun Scenario.names(ids: List<arcanum.engine.state.ObjectId>) = ids.map { nameOf(state.objOrThrow(it)) }
    private fun Scenario.libraryOf(player: ScenarioPlayer) = names(state.player(player.id).library)

    private fun Scenario.cast(library: List<String> = lib, graveyard: List<String> = grave) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(winnow)
        alice.library(*library.toTypedArray())
        alice.graveyard(*graveyard.toTypedArray())
        bob.library(beast("Owl"))
        bob.graveyard(beast("Pig"))
        alice.casts(winnow)
        allPass()
    }

    // CR 701.23d, 401.4, 107.1a: five from both zones together, the others exiled at once, the five on top in the order chosen; only the caster's zones
    @Test
    fun fiveFromBothZones() = scenario(players = 3) {
        alice.life = 19
        cast()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, asked.player)
        assertEquals(5 to 5, asked.min to asked.max)
        assertEquals((lib + grave).toSet(), names(asked.options).toSet())
        assertTrue(Host.visible(state, bob.id).none { it in state.player(alice.id).library })
        val five = arrayOf(lib[1], grave[0], lib[3], grave[2], lib[0])
        alice.chooses(*five)
        val order = decision<Decision.ChooseObjects>()
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, order.text)
        assertTrue(order.orders)
        // The others are exiled before the five are put on top (CR 608.2c)
        assertEquals(setOf(lib[2], grave[1]), names(state.exile).toSet())
        val outcome = alice.chooses(*five)
        assertNull(state.pending)
        assertEquals(five.toList(), libraryOf(alice))
        assertEquals(listOf(winnow), names(state.player(alice.id).graveyard))
        assertEquals(9, alice.life)
        assertEquals(1, state.player(bob.id).library.size)
        assertEquals(1, state.player(bob.id).graveyard.size)
        // Nobody else sees which cards lie on top
        for (p in listOf(bob, carol)) assertTrue(Host.visible(state, p.id).none { it in state.player(alice.id).library })
        assertTrue(outcome.changes.filterIsInstance<Change.Shown>().none { it.to == null })
    }

    // CR 701.23d, 609.3: fewer than five in both together: all of them, nothing exiled
    @Test
    fun fewerThanFiveAreAllFound() = scenario {
        cast(lib.take(2), grave.take(1))
        val asked = decision<Decision.ChooseObjects>()
        // Nothing to pick: only their order is asked
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, asked.text)
        assertEquals(setOf(lib[0], lib[1], grave[0]), names(asked.options).toSet())
        alice.chooses(grave[0], lib[0], lib[1])
        assertEquals(listOf(grave[0], lib[0], lib[1]), libraryOf(alice))
        assertEquals(emptyList(), state.exile)
        assertEquals(10, alice.life)
    }

    // CR 701.23f: a search of the library's top four cards instead finds as many of the five as lie there; the rest of the whole library is exiled
    @Test
    fun aSearchOfTheTopFourStillExilesTheRest() = scenario(players = 3) {
        val warden = Cards.invent("Vcube Narrow Warden", "{G}", "Creature — Beast", "If an opponent would search a library, that player searches " +
            "the top four cards of that library instead.", "1/1")
        bob.battlefield(warden)
        cast(lib + listOf(beast("Hen"), beast("Ibis")), emptyList())
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(lib.toSet(), names(asked.options).toSet())
        assertEquals(Decision.ChooseObjects.ORDER_FOUND_ONTO_LIBRARY, asked.text)
        alice.chooses(*lib.reversed().toTypedArray())
        assertEquals(lib.reversed(), libraryOf(alice))
        assertEquals(setOf(beast("Hen"), beast("Ibis")), names(state.exile).toSet())
    }

    // CR 609.3: both zones empty: only the life is lost
    @Test
    fun nothingToFind() = scenario {
        cast(emptyList(), emptyList())
        assertNull(state.pending)
        assertEquals(10, alice.life)
        assertEquals(Zone.Graveyard, state.objOrThrow(card(winnow)).zone)
    }
}
