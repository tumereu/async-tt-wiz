package arcanum.engine.action

import arcanum.api.Keyword
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.spm.alternativeOf
import arcanum.engine.setup.Seat
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CR 404.3: the owner of cards put into one graveyard at the same time arranges them, in a game whose host turned that on. */
class GraveyardOrderTest {
    private val wipe = Cards.invent("Graveorder Wipe", "{W}", "Sorcery", "Destroy all creatures.")
    private val scorch = Cards.invent("Graveorder Scorch", "{R}", "Sorcery", "Graveorder Scorch deals 3 damage to each creature.")
    private val grind = Cards.invent("Graveorder Grind", "{U}", "Sorcery", "Target player mills three cards.")
    private val empty = Cards.invent("Graveorder Emptying", "{B}", "Sorcery", "Each player discards two cards.")
    private val toll = Cards.invent("Graveorder Toll", "{B}", "Sorcery", "Each player sacrifices two creatures.")
    private val price = Cards.invent("Graveorder Price", "{B}", "Sorcery", "As an additional cost to cast this spell, sacrifice two creatures.\nDraw a card.")
    private val seize = Cards.invent("Graveorder Seizure", "{R}", "Sorcery", "Gain control of target creature.")
    private val warren = Cards.invent("Graveorder Warren", "{G}", "Sorcery", "Create a 1/1 green Squirrel creature token.")
    private val surveyor = Cards.invent("Graveorder Survey", "{U}", "Sorcery", "Surveil 3.")
    private val void = Cards.invent("Graveorder Void", "{2}", "Artifact", "If a creature an opponent controls would die, exile it instead.")

    private val ant = Cards.invent("Graveorder Ant", "{G}", "Creature — Insect", "", "1/1")
    private val bat = Cards.invent("Graveorder Bat", "{G}", "Creature — Bat", "", "1/1")
    private val cat = Cards.invent("Graveorder Cat", "{G}", "Creature — Cat", "", "1/1")
    private val dog = Cards.invent("Graveorder Dog", "{G}", "Creature — Dog", "", "1/1")
    private val eel = Cards.invent("Graveorder Eel", "{G}", "Creature — Fish", "", "1/1")
    private val yak = Cards.invent("Graveorder Yak", "{G}", "Creature — Ox", "Mutate {G}\nVigilance", "2/2")

    private fun Scenario.arranging() { state._arrangesGraveyards = true }
    private fun Scenario.lands(vararg names: String) = alice.battlefield(*names)
    /** [player]'s graveyard, the top card first. */
    private fun Scenario.pile(player: ScenarioPlayer) = state.player(player.id).graveyard.reversed().map { nameOf(state.objOrThrow(it)) }
    private fun Scenario.order(): Decision.ChooseObjects = decision<Decision.ChooseObjects>().also {
        assertEquals(Decision.ChooseObjects.ORDER_INTO_GRAVEYARD, it.text)
        assertTrue(it.orders)
    }
    private fun Scenario.offered() = order().options.map { nameOf(state.objOrThrow(it)) }

    // CR 404.3, 101.4: each owner in turn order, only their own cards, whoever controlled them; one card is nothing to arrange
    @Test
    fun eachOwnerArrangesTheirOwnInTurnOrder() = scenario(players = 3) {
        arranging()
        lands("Plains", "Mountain")
        alice.battlefield(ant, bat)
        bob.battlefield(cat, dog, eel)
        carol.battlefield(yak)
        alice.hand(wipe, seize)
        alice.casts(seize, target = cat)
        repeat(3) { passPriority() }
        alice.casts(wipe)
        repeat(3) { passPriority() }
        assertEquals(alice.id, order().player)
        assertEquals(listOf(bat, ant), offered(), "as they would lie without being asked, and not the cat she controls")
        alice.chooses(ant, bat)
        assertEquals(bob.id, order().player)
        assertEquals(setOf(cat, dog, eel), offered().toSet())
        bob.chooses(dog, cat, eel)
        assertNull(pending)
        assertEquals(listOf(wipe, ant, bat, seize), pile(alice), "the spell is put there afterwards (CR 608.2n)")
        assertEquals(listOf(dog, cat, eel), pile(bob))
        assertEquals(listOf(yak), pile(carol))
    }

    // CR 404.3, 704.3: state-based actions are one event
    @Test
    fun creaturesDyingToStateBasedActions() = scenario {
        arranging()
        lands("Mountain")
        bob.battlefield(ant, bat, cat)
        bob.graveyard(eel)
        alice.hand(scorch)
        alice.casts(scorch)
        repeat(2) { passPriority() }
        assertEquals(bob.id, order().player)
        assertNull(order().source)
        bob.chooses(bat, cat, ant)
        assertEquals(listOf(bat, cat, ant, eel), pile(bob))
    }

    // CR 404.3, 701.17a: the milled cards; nobody else is shown them before they are in the graveyard
    @Test
    fun milledCards() = scenario {
        arranging()
        lands("Island")
        bob.library(ant, bat, cat, dog)
        alice.hand(grind)
        alice.casts(grind, target = bob.id.value)
        repeat(2) { passPriority() }
        assertEquals(bob.id, order().player)
        val open = order().options
        assertTrue(arcanum.engine.Host.visible(state, alice.id).none { it in open }, "hidden from the other player while asked")
        assertTrue(state.pending!!.reveals.isEmpty())
        assertEquals(listOf(cat, bat, ant), offered())
        bob.chooses(ant, cat, bat)
        assertEquals(listOf(ant, cat, bat), pile(bob))
        assertEquals(listOf(dog), state.player(bob.id).library.map { nameOf(state.objOrThrow(it)) })
    }

    // CR 404.3, 701.9, 101.4: who chooses what they discard arranges it with that choice, whoever still has to choose; who has no choice (Alice's
    // whole hand) arranges it as the cards go there
    @Test
    fun discardedCards() = scenario(players = 3) {
        arranging()
        lands("Swamp")
        alice.hand(empty, ant, bat)
        bob.hand(cat, dog, eel)
        carol.hand(yak)
        alice.casts(empty)
        repeat(3) { passPriority() }
        bob.chooses(cat, eel)
        assertEquals(bob.id, order().player)
        assertEquals(listOf(cat, eel), offered(), "as he chose them")
        assertTrue(arcanum.engine.Host.visible(state, alice.id).none { it in order().options }, "still hidden from the others")
        bob.chooses(eel, cat)
        assertEquals(alice.id, order().player)
        alice.chooses(bat, ant)
        assertNull(pending)
        assertEquals(listOf(empty, bat, ant), pile(alice))
        assertEquals(listOf(eel, cat), pile(bob))
        assertEquals(listOf(yak), pile(carol))
    }

    // CR 404.3, 101.4: each of several choosing players arranges their own once
    @Test
    fun severalPlayersChooseAndArrangeTheirDiscards() = scenario(players = 3) {
        arranging()
        lands("Swamp")
        alice.hand(empty, ant, bat, yak)
        bob.hand(cat, dog, eel)
        alice.casts(empty)
        repeat(3) { passPriority() }
        alice.chooses(ant, yak)
        assertEquals(alice.id, order().player)
        alice.chooses(yak, ant)
        bob.chooses(dog, cat)
        assertEquals(bob.id, order().player)
        bob.chooses(cat, dog)
        assertNull(pending, "nothing asked a second time")
        assertEquals(listOf(empty, yak, ant), pile(alice))
        assertEquals(listOf(cat, dog), pile(bob))
    }

    // CR 404.3, 701.21a: sacrificed together, also a creature its owner lost control of
    @Test
    fun sacrificedCreatures() = scenario(players = 3) {
        arranging()
        lands("Swamp", "Mountain")
        alice.battlefield(ant)
        bob.battlefield(bat, cat, dog)
        carol.battlefield(eel)
        alice.hand(seize, toll)
        alice.casts(seize, target = bat)
        repeat(3) { passPriority() }
        alice.casts(toll)
        repeat(3) { passPriority() }
        assertEquals(bob.id, order().player)
        assertEquals(setOf(bat, cat, dog), offered().toSet())
        bob.chooses(cat, bat, dog)
        assertEquals(listOf(cat, bat, dog), pile(bob))
    }

    // CR 404.3, 601.2h: a cost puts them there at the same time too
    @Test
    fun aCostsSacrifices() = scenario {
        arranging()
        lands("Swamp")
        alice.battlefield(ant, bat)
        alice.library("Island")
        alice.hand(price)
        alice.casts(price)
        assertEquals(alice.id, order().player)
        alice.chooses(ant, bat)
        assertEquals(listOf(ant, bat), pile(alice))
        assertEquals(1, state.stack.size)
    }

    // CR 701.25a: those surveilled into the graveyard, after the choice of which
    @Test
    fun surveilledCards() = scenario {
        arranging()
        lands("Island")
        alice.library(ant, bat, cat)
        alice.hand(surveyor)
        alice.casts(surveyor)
        repeat(2) { passPriority() }
        alice.chooses(ant, cat)
        alice.chooses(ant, cat)
        assertEquals(listOf(surveyor, ant, cat), pile(alice))
    }

    // CR 111.7, 108.2b: a token isn't a card: it isn't arranged, and leaves the graveyard at the next check; CR 614.6: a card a replacement
    // sends elsewhere isn't among those arranged
    @Test
    fun onlyCardsThatArriveAreArranged() = scenario {
        arranging()
        lands("Plains", "Forest")
        alice.battlefield(ant, void)
        bob.battlefield(bat, cat)
        alice.hand(warren, wipe)
        alice.casts(warren)
        repeat(2) { passPriority() }
        alice.casts(wipe)
        repeat(2) { passPriority() }
        assertNull(pending)
        assertEquals(listOf(wipe, ant, warren), pile(alice))
        assertTrue(pile(bob).isEmpty())
    }

    // CR 404.3, 111.7: a token dying among the cards takes nothing away from their order
    @Test
    fun aTokenAmongThem() = scenario {
        arranging()
        lands("Plains", "Forest")
        alice.battlefield(ant, bat, cat)
        alice.hand(warren, wipe)
        alice.casts(warren)
        repeat(2) { passPriority() }
        alice.casts(wipe)
        repeat(2) { passPriority() }
        assertEquals(setOf(ant, bat, cat), offered().toSet())
        alice.chooses(bat, ant, cat)
        assertEquals(listOf(wipe, bat, ant, cat, warren), pile(alice))
    }

    // CR 731.3a: a merged permanent's cards are arranged with the others that arrive
    @Test
    fun aMergedPermanentsCards() = scenario {
        arranging()
        lands("Forest", "Plains")
        alice.battlefield(ant, bat)
        alice.hand(yak, wipe)
        alice.casts(yak, way = alternativeOf(yak, Keyword.Mutate.Kind), target = ant)
        repeat(2) { passPriority() }
        while (pending is Decision.ChooseOption) alice.answers(Answer.Option(decision<Decision.ChooseOption>().options.first()))
        alice.casts(wipe)
        repeat(2) { passPriority() }
        val three = order()
        assertEquals(3, three.options.size)
        val cards = three.options.map { (it as arcanum.engine.state.ObjectId.Card).card }
        val wanted = listOf(three.options[1], three.options[2], three.options[0])
        alice.answers(Answer.Objects(wanted))
        val pile = state.player(alice.id).graveyard.reversed().map { (it as arcanum.engine.state.ObjectId.Card).card }
        assertEquals(listOf(cards[1], cards[2], cards[0]), pile.drop(1))
    }

    // Every card once
    @Test
    fun anAnswerNamesEveryCardOnce() = scenario {
        arranging()
        lands("Plains")
        alice.battlefield(ant, bat)
        alice.hand(wipe)
        alice.casts(wipe)
        repeat(2) { passPriority() }
        val open = order()
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Objects(open.options.take(1))) }
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Objects(listOf(open.options[0], open.options[0]))) }
        alice.chooses(bat, ant)
    }

    // The order changes only where the cards lie: the same events in the same order as without the question
    @Test
    fun offNobodyIsAskedAndTheEventIsTheSame() {
        fun played(on: Boolean): Pair<List<String>, List<String?>> {
            lateinit var result: Pair<List<String>, List<String?>>
            scenario(players = 3) {
                if (on) arranging()
                lands("Plains")
                alice.battlefield(ant, bat)
                bob.battlefield(cat, dog)
                alice.hand(wipe)
                alice.casts(wipe)
                repeat(3) { passPriority() }
                if (on) repeat(2) { order(); answer(Answer.Objects(order().options)) } else assertNull(pending)
                val moved = applied.filterIsInstance<arcanum.engine.change.Change.ZoneChange>().flatMap { it.moves }.map { "${it.before.id} ${it.toIndex}" }
                result = moved to (pile(alice) + pile(bob))
            }
            return result
        }
        assertEquals(played(on = false), played(on = true), "the order offered is the one made without asking")
    }

    // Off by default, and then no part of a stored state
    @Test
    fun aGameSaysWhetherItAsks() {
        val seats = listOf("Alice", "Bob").map { Seat(PlayerId(it), emptyList()) }
        val json = Json { encodeDefaults = false }
        val off = Engine.newGame(seats)
        assertFalse(off.arrangesGraveyards)
        assertFalse("arrangesGraveyards" in json.encodeToString(GameState.serializer(), off))
        val on = Engine.newGame(seats, arrangeGraveyards = true)
        assertTrue(json.decodeFromString(GameState.serializer(), json.encodeToString(GameState.serializer(), on)).arrangesGraveyards)
        assertTrue(on.deepCopy().arrangesGraveyards)
    }
}
