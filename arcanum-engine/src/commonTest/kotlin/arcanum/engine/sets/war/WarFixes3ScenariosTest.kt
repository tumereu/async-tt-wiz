package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * WAR fixes, round 3, played with invented cards: "Mill three cards. When you do, …" triggers only when a card was milled (and "Draw four
 * cards. When you do, …" only when a card was drawn), and "you may mill three cards" can't be chosen with fewer cards in the library.
 */
class WarFixes3ScenariosTest {
    private val patrol = Cards.invent("Wfx Wickward Patrol", "{4}{B}{B}", "Creature — Rat Warlock",
        "When this creature enters, mill three cards. When you do, target creature an opponent controls gets -X/-X until end of turn, where X is the greatest mana value among cards in your graveyard.",
        "5/3")
    private val wader = Cards.invent("Wfx Silt Wader", "{1}{B}", "Creature — Zombie", "When this creature enters, you may mill three cards.", "2/1")
    private val heirs = Cards.invent("Wfx Twin Heirs", "{1}{U}{R}", "Legendary Planeswalker — Will Rowan", """
        [+1]: Draw a card, then discard a card.
        [+1]: Target creature gets +2/+0 and gains first strike and trample until end of turn.
        [−8]: Draw four cards. When you do, Wfx Twin Heirs deals damage to any target equal to the number of cards in your hand.
    """, loyalty = "5")
    private val seraph = Cards.invent("Wfx Undying Seraph", "{4}{W}{W}", "Creature — Angel", """
        Flying
        You can't lose the game and your opponents can't win the game.
    """, "4/4")

    // CR 701.17a-b, 603.12: with an empty library Alice mills as many cards as possible, none: no card was milled, so the reflexive trigger
    // doesn't trigger and no target is asked (the giant already in her graveyard would have given -5/-5 to Bob's ogre)
    @Test
    fun wickwardPatrolWithAnEmptyLibraryMillsNothingAndTriggersNothing() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(Plain.giant)
        alice.hand(patrol)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.elf)
        alice.casts(patrol)
        playOut(Plain.ogre)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.battlefield has patrol
            alice.graveyard.size shouldBe 1
            bob.battlefield has Plain.ogre
            Plain.ogre.power shouldBe 3
            carol.battlefield has Plain.elf
        }
    }

    // CR 701.17b, 603.12: told to mill three with one card in her library, Alice mills that one, so a card was milled and the reflexive
    // trigger triggers; X is that card's mana value (CR 608.2h, as the reflexive trigger resolves)
    @Test
    fun wickwardPatrolMillingOneOfThreeStillTriggers() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.library(Plain.bear)
        alice.hand(patrol)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.elf)
        alice.casts(patrol)
        playOut(Plain.ogre)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.graveyard has Plain.bear
            alice.library.size shouldBe 0
            Plain.ogre.power shouldBe 1
            Plain.ogre.toughness shouldBe 1
            carol.battlefield has Plain.elf
        }
    }

    // CR 701.17b: a player can't mill more cards than their library holds and, given the choice to, can't choose to: with two cards there,
    // "you may mill three cards" isn't offered and nothing is milled
    @Test
    fun siltWaderCantChooseToMillMoreThanTheLibraryHolds() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.library("Island", "Island")
        alice.hand(wader)
        alice.casts(wader)
        resolve()
        resolve()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.library.size shouldBe 2
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 701.17a-b: with three cards there the mill is offered, and choosing it mills all three
    @Test
    fun siltWaderMillsThreeWhenTheLibraryHoldsThree() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.library("Island", "Island", "Island")
        alice.hand(wader)
        alice.casts(wader)
        resolve()
        resolve()
        answer(Answer.YesNo(true))
        assertTrue(state.stack.isEmpty())
        expect {
            alice.library.size shouldBe 0
            alice.graveyard.size shouldBe 3
        }
    }

    // CR 121.1, 121.4, 603.12: Alice (who can't lose the game) is told to draw four with an empty library: she attempts the draw but puts no
    // card into her hand, so no card was drawn and the reflexive trigger doesn't trigger (three cards in her hand would have killed the ogre)
    @Test
    fun twinHeirsDrawingFromAnEmptyLibraryTriggersNothing() = scenario {
        alice.battlefield(heirs, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(seraph)
        alice.hand("Island", "Island", "Island")
        bob.battlefield(Plain.ogre)
        alice.activates(heirs, ability = 2)
        playOut(Plain.ogre)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            bob.battlefield has Plain.ogre
            alice.hand.size shouldBe 3
        }
    }

    // CR 121.2, 603.12: with one card in her library she draws that one (the other three draws find none), so a card was drawn and the
    // reflexive trigger deals 4, the four cards now in her hand
    @Test
    fun twinHeirsDrawingOneOfFourStillTriggers() = scenario {
        alice.battlefield(heirs, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(seraph)
        alice.hand("Island", "Island", "Island")
        alice.library("Island")
        bob.battlefield(Plain.giant)
        alice.activates(heirs, ability = 2)
        playOut(Plain.giant)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.hand.size shouldBe 4
            Plain.giant.view.obj?.damage shouldBe 4
        }
    }
}
