package arcanum.engine.sets.znr

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.api.TurnStep
import kotlin.test.Test

/**
 * The ZNR mill cards of chunk 10 that give the engine something new: "its controller mills" (the target's controller, not the caster) and a
 * Rogue attack trigger that mills each opponent (three players) beside a static bonus that counts any opponent's graveyard.
 */
class ZnrChunk10MillScenariosTest {
    private val grasp = Cards.invent("Frozen Clutch", "{2}{U}", "Instant", """
        Tap target creature. Its controller mills two cards. That creature doesn't untap during its controller's next untap step.
        Draw a card.
    """)
    private val thief = Cards.invent("Soaring Mind Thief", "{U}{B}", "Creature — Human Rogue", """
        Flash
        Flying
        As long as an opponent has eight or more cards in their graveyard, Rogues you control get +1/+0.
        Whenever one or more Rogues you control attack, each opponent mills two cards.
    """, "1/3")
    private val rogue = Cards.invent("Alley Cutpurse", "{1}{B}", "Creature — Human Rogue", "", "2/2")
    private val bear = Cards.invent("Ondu Scrapbear", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 701.17a, 109.4, 608.2c: the creature's controller (carol), not the caster or another opponent, mills; the caster draws
    @Test
    fun graspMillsTheCreaturesController() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(grasp)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest", "Forest", "Forest")
        carol.library("Forest", "Forest", "Forest", "Forest")
        carol.battlefield(bear)
        alice.casts(grasp, target = bear)
        resolveAll()
        expect {
            carol.library.size shouldBe 2
            carol.graveyard.size shouldBe 2
            bob.library.size shouldBe 4
            alice.library.size shouldBe 1
            alice.hand.size shouldBe 1
            bear.tapped shouldBe true
        }
    }

    // CR 603.2c, 701.17a, 611.3a: one attack trigger mills both opponents two cards each; carol's eight cards give the Rogues +1/+0
    @Test
    fun thiefMillsEachOpponentAndAnyOpponentsEightCardsPumpRogues() = scenario(players = 3) {
        alice.battlefield(thief, rogue)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest", "Forest")
        carol.library("Forest", "Forest", "Forest")
        carol.graveyard("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        expect {
            thief.power shouldBe 2
            rogue.power shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thief, rogue, defender = "bob")
        resolveAll()
        expect {
            bob.library.size shouldBe 1
            carol.library.size shouldBe 1
            alice.library.size shouldBe 2
        }
    }
}
