package arcanum.engine.sets.eld

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** ELD chunk 16: a named-card search of the library and/or graveyard that shuffles only if the library was searched, and a power equal to the
 * number of cards in hand. */
class EldChunk16ScenariosTest {
    private val stalwarts = Cards.invent("Quillan's Stalwarts", "{4}{R}", "Creature — Human Knight", """
        When this creature enters, you may search your library and/or graveyard for a card named Quillan, Brave Spellsmith, reveal it, and put it into your hand. If you search your library this way, shuffle.
    """.trimIndent(), "5/2")
    private val quillan = Cards.invent("Quillan, Brave Spellsmith", "{1}{R}", "Legendary Creature — Human Wizard", "", "2/2")
    private val elwen = Cards.invent("Syr Elwen, the Keen", "{3}{U}{U}", "Legendary Creature — Human Knight", """
        Syr Elwen's power is equal to the number of cards in your hand.
        When Syr Elwen enters, draw a card.
        Spells your opponents cast that target Syr Elwen cost {2} more to cast.
    """.trimIndent(), "*/4")
    private val filler = Cards.invent("Eld16 Filler", "{1}", "Artifact", "")

    private fun Scenario.castStalwarts() {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(stalwarts)
        alice.casts(stalwarts)
        resolveAll()
        answer(Answer.YesNo(true))
    }

    // CR 701.23a (search which zones), 701.24a: the card found in the graveyard still comes with a shuffle when the library was searched too
    @Test
    fun searchingLibraryAndGraveyardShufflesEvenWhenTheCardIsInTheGraveyard() = scenario(seed = 3) {
        alice.graveyard(quillan)
        alice.library("Plains", "Island", "Swamp", "Mountain", "Forest", "Plains", "Island", "Swamp")
        val before = state.player(alice.id).library
        castStalwarts()
        answer(Answer.Option("library and graveyard"))
        if (pending is Decision.ChooseObjects) alice.chooses(quillan)
        resolveAll()
        assertNotEquals(before, state.player(alice.id).library)
        expect { alice.hand has quillan }
    }

    // CR 701.23a, 701.24a: only the graveyard searched: the card is taken and the library is left as it was
    @Test
    fun searchingOnlyTheGraveyardTakesTheCardWithoutShuffling() = scenario(seed = 3) {
        alice.graveyard(quillan)
        alice.library("Plains", "Island", "Swamp", "Mountain", "Forest", "Plains", "Island", "Swamp")
        val before = state.player(alice.id).library
        castStalwarts()
        answer(Answer.Option("graveyard"))
        if (pending is Decision.ChooseObjects) alice.chooses(quillan)
        resolveAll()
        assertEquals(before, state.player(alice.id).library)
        expect { alice.hand has quillan }
    }

    // CR 701.23a: the card named is in the library: only that card is found, then the library is shuffled
    @Test
    fun searchingTheLibraryFindsTheNamedCardOnly() = scenario(seed = 3) {
        alice.library("Plains", "Island", quillan, "Swamp", "Mountain", "Forest", "Plains", "Island", "Swamp")
        castStalwarts()
        answer(Answer.Option("library"))
        if (pending is Decision.ChooseObjects) alice.chooses(quillan)
        resolveAll()
        expect { alice.hand has quillan; alice.hand.names.size shouldBe 1 }
    }

    // CR 604.3, 208.3, 121.1: the power is the number of cards in its controller's hand, now (the draw from the enter trigger counts); 3 players: only alice's hand
    @Test
    fun powerFollowsTheCardsInHandAndTheEnterTriggerDraws() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(elwen, filler, filler)
        alice.library("Plains", "Plains", "Plains")
        bob.hand(filler, filler, filler, filler)
        alice.casts(elwen)
        resolveAll()
        expect { elwen.power shouldBe 3; elwen.toughness shouldBe 4 }
    }
}
