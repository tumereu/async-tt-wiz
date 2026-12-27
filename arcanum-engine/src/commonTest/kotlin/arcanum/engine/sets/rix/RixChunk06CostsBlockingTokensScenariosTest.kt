package arcanum.engine.sets.rix

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * The RIX chunk 06 cards that give the engine something new, in play: the invented names carry the oracle text of Nezahal, Primal
 * Tide and Mist-Cloaked Herald. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class RixChunk06CostsBlockingTokensScenariosTest {
    private val nezahal = Cards.invent("Nezahal, Tide Everlasting", "{5}{U}{U}", "Legendary Creature — Elder Dinosaur", """
        This spell can't be countered.
        You have no maximum hand size.
        Whenever an opponent casts a noncreature spell, draw a card.
        Discard three cards: Exile Nezahal. Return it to the battlefield tapped under its owner's control at the beginning of the next end step.
    """, "7/7")
    private val herald = Cards.invent("Mistveil Herald", "{U}", "Creature — Merfolk Warrior", "This creature can't be blocked.", "1/1")
    private val insight = Cards.invent("Rix06 Flash of Insight", "{U}", "Instant", "Draw a card.")
    private val cub = Cards.invent("Rix06 Trail Cub", "{1}{G}", "Creature — Bear", "", "2/2")

    private fun Scenario.discardThreeToExile() {
        alice.hand("Island", "Forest", "Mountain")
        alice.activates(nezahal, choosing = listOf("Island", "Forest", "Mountain"))
        playOut()
    }

    // CR 603.2, 102.3: each opponent's noncreature spell draws a card; a creature spell or the controller's own spell doesn't
    @Test
    fun nezahalDrawsForEachOpponentsNoncreatureSpell() = scenario(players = 3) {
        alice.battlefield(nezahal)
        alice.library("Island", "Island", "Island", "Island")
        // cards for their own draws: they would lose drawing from an empty library, and the game would be over (CR 104.1, 704.5b)
        bob.library("Island")
        carol.library("Island")
        alice.hand(insight)
        bob.hand(insight, cub)
        carol.hand(insight)
        bob.castsWithoutCosts(insight)
        playOut()
        carol.castsWithoutCosts(insight)
        playOut()
        expect { alice.hand.names shouldBe listOf(insight, "Island", "Island") }
        bob.castsWithoutCosts(cub)
        playOut()
        alice.castsWithoutCosts(insight)
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Island", "Island", "Island")
            alice.library.names shouldBe listOf("Island")
        }
    }

    // CR 602.1a (discarding three cards is the cost), 603.7a, 603.7b: back tapped under its owner's control at the
    // beginning of the next end step, as a new object (CR 400.7)
    @Test
    fun nezahalExilesItselfAndReturnsTappedAtTheNextEndStep() = scenario {
        alice.battlefield(nezahal)
        discardThreeToExile()
        expect {
            nezahal.zone shouldBe Zone.Exile
            alice.hand.isEmpty()
            alice.graveyard.names.sortedBy { it } shouldBe listOf("Forest", "Island", "Mountain")
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            nezahal.zone shouldBe Zone.Battlefield
            card(nezahal).tapped shouldBe true
            alice.battlefield has nezahal
        }
    }

    // CR 603.7a, 603.7b: created during an end step, after it began, so it triggers at the following turn's end step
    @Test
    fun nezahalExiledDuringTheEndStepWaitsForTheNextOne() = scenario {
        alice.battlefield(nezahal)
        bob.library("Island", "Island")
        turn(step = TurnStep.End)
        discardThreeToExile()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { nezahal.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.End, turn = 2)
        playOut()
        expect {
            nezahal.zone shouldBe Zone.Battlefield
            alice.battlefield has nezahal
        }
    }

    // CR 509.1b: no creature can block it
    @Test
    fun heraldCantBeBlocked() = scenario {
        alice.battlefield(herald)
        bob.battlefield(cub)
        turn(step = TurnStep.PrecombatMain)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(herald)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(cub to herald) }
    }
}
