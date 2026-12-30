package arcanum.engine.sets.bng

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Born of the Gods chunk 03 in play: tribute (CR 702.104) and what each creature does when it wasn't paid. The invented names carry the oracle text of
 * Fanatic of Xenagos, Flame-Wreathed Phoenix, Nessian Wilds Ravager, Oracle of Bones, Pharagax Giant, Shrike Harpy and Siren of the Fanged Coast.
 */
class BngChunk03TributeScenariosTest {
    private val roc = Cards.invent("Ember-Wreathed Roc", "{2}{R}{R}", "Creature — Phoenix", """
        Flying
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, it gains haste and "When this creature dies, return it to its owner's hand."
    """, "3/3")
    private val ravager = Cards.invent("Tallgrass Ravager", "{4}{G}{G}", "Creature — Hydra", """
        Tribute 6 (As this creature enters, an opponent of your choice may put six +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, you may have this creature fight another target creature. (Each deals damage equal to its power to the other.)
    """, "6/6")
    private val zealot = Cards.invent("Zealot of the Wild Hunt", "{1}{R}{G}", "Creature — Centaur Warrior", """
        Trample
        Tribute 1 (As this creature enters, an opponent of your choice may put a +1/+1 counter on it.)
        When this creature enters, if tribute wasn't paid, it gets +1/+1 and gains haste until end of turn.
    """, "3/3")
    private val seer = Cards.invent("Seer of Cracked Bones", "{2}{R}{R}", "Creature — Minotaur Shaman", """
        Haste
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, you may cast an instant or sorcery spell from your hand without paying its mana cost.
    """, "3/1")
    private val giant = Cards.invent("Canyon Strider Giant", "{4}{R}", "Creature — Giant", """
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, this creature deals 5 damage to each opponent.
    """, "3/3")
    private val harpy = Cards.invent("Talon-Shriek Harpy", "{3}{B}{B}", "Creature — Harpy", """
        Flying
        Tribute 2 (As this creature enters, an opponent of your choice may put two +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, target opponent sacrifices a creature of their choice.
    """, "2/2")
    private val siren = Cards.invent("Siren of the Jagged Reef", "{3}{U}{U}", "Creature — Siren", """
        Flying
        Tribute 3 (As this creature enters, an opponent of your choice may put three +1/+1 counters on it.)
        When this creature enters, if tribute wasn't paid, gain control of target creature.
    """, "1/1")
    private val recall = Cards.invent("Ashen Recall", "{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    /** The open choice of an opponent is answered with [opponent], who pays the tribute or not (CR 702.104a). */
    private fun Scenario.tribute(opponent: ScenarioPlayer, paid: Boolean) {
        assertEquals(alice.id, decision<Decision.ChoosePlayer>().player)
        alice.answers(Answer.Player(opponent.id))
        assertEquals(opponent.id, decision<Decision.May>().player)
        opponent.answers(Answer.YesNo(paid))
    }

    /** Alice casts [name] and it resolves; [opponent] is chosen for its tribute. */
    private fun Scenario.castsWithTribute(name: String, opponent: ScenarioPlayer, paid: Boolean) {
        alice.casts(name)
        playOut()
        tribute(opponent, paid)
    }

    // CR 702.104b, 702.10b: tribute not paid, it attacks the turn it came; 611.2a: the abilities have no duration, so a turn later it still has haste
    // and returns to its owner's hand as it dies
    @Test
    fun theRocAttacksAtOnceAndReturnsWhenItDiesALaterTurn() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(roc)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        bob.library("Island")
        castsWithTribute(roc, bob, paid = false)
        playOut()
        expect { roc.power shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(roc, defender = "carol")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            carol.life shouldBe 17
            roc hasKeyword Keyword.Haste.kind
        }
        bob.casts(Plain.doom, target = roc)
        playOut()
        expect {
            alice.hand has roc
            alice.graveyard.isEmpty()
        }
    }

    // CR 702.104b, 603.4: tribute paid, its ability doesn't even trigger; it is a 5/5 without haste and stays in the graveyard when it dies
    @Test
    fun theRocWithTributePaidStaysDead() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(roc)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        castsWithTribute(roc, bob, paid = true)
        assertTrue(state.stack.isEmpty())
        expect {
            roc.power shouldBe 5
            roc lacksKeyword Keyword.Haste.kind
        }
        alice.passes()
        bob.casts(Plain.doom, target = roc)
        playOut()
        expect { alice.graveyard has roc }
    }

    // CR 603.3, 113.2c: killed with its enters trigger still on the Stack, it never got the ability that returns it
    @Test
    fun theRocKilledBeforeItGainsTheAbilitiesStaysDead() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(roc)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        castsWithTribute(roc, bob, paid = false)
        expect { state.stack.size shouldBe 1 }
        alice.passes()
        bob.casts(Plain.doom, target = roc)
        playOut()
        expect {
            alice.graveyard has roc
            alice.hand.isEmpty()
        }
    }

    // CR 603.3a, 400.3: Alice controls Bob's Roc as it dies, so the trigger is hers, and the card goes to its owner's hand
    @Test
    fun theRocOfAnotherPlayerReturnsToItsOwnersHand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(recall, Plain.doom)
        bob.graveyard(roc)
        alice.casts(recall, target = roc)
        playOut()
        tribute(carol, paid = false)
        playOut()
        expect { roc.controller shouldBe alice.id }
        alice.casts(Plain.doom, target = roc)
        playOut()
        expect {
            bob.hand has roc
            alice.hand.isEmpty()
        }
    }

    // CR 701.14a, 115.1: Bob is the opponent chosen for tribute, and the Ravager may fight any other creature, here Carol's
    @Test
    fun theRavagerFightsACreatureOfAnotherOpponent() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(ravager)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        castsWithTribute(ravager, bob, paid = false)
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
        playOut(Plain.ogre)
        expect {
            carol.graveyard has Plain.ogre
            bob.battlefield has Plain.bear
        }
        assertEquals(3, state.objOrThrow(card(ravager)).damage)
    }

    // CR 603.5: the controller decides as the ability resolves; no fight, no damage
    @Test
    fun theRavagerNeedNotFight() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(ravager)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        castsWithTribute(ravager, bob, paid = false)
        playOut(Plain.ogre, may = false)
        expect { carol.battlefield has Plain.ogre }
        assertEquals(0, state.objOrThrow(card(ravager)).damage)
    }

    // CR 702.104b: tribute paid, a 12/12 that doesn't trigger
    @Test
    fun theRavagerWithTributePaidIsATwelveTwelve() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(ravager)
        carol.battlefield(Plain.ogre)
        castsWithTribute(ravager, carol, paid = true)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            ravager.power shouldBe 12
            ravager.toughness shouldBe 12
            carol.battlefield has Plain.ogre
        }
    }

    // CR 603.3d: with no other creature there is no target ("another"), so the ability is removed from the Stack
    @Test
    fun theRavagerAloneHasNothingToFight() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(ravager)
        castsWithTribute(ravager, bob, paid = false)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect { ravager.power shouldBe 6 }
    }

    // CR 514.2: +1/+1 and haste end with the turn
    @Test
    fun theZealotAttacksForFourTheTurnItComes() = scenario(players = 3) {
        alice.battlefield("Mountain", "Forest", "Forest")
        alice.hand(zealot)
        bob.library("Island")
        castsWithTribute(zealot, carol, paid = false)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(zealot, defender = "bob")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            bob.life shouldBe 16
            zealot.power shouldBe 3
            zealot lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 608.2g, 118.9: an instant or sorcery from the hand, not the creature card, cast while the ability resolves; no mana is left to pay for it
    @Test
    fun theSeerCastsASpellForFree() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(seer, Plain.shock, Plain.bear)
        castsWithTribute(seer, bob, paid = false)
        playOut(Plain.bear, Plain.shock, "carol")
        expect {
            carol.life shouldBe 18
            alice.graveyard has Plain.shock
            alice.hand has Plain.bear
        }
    }

    // CR 120.1: 5 damage to each opponent, the one who declined and the other
    @Test
    fun theGiantDamagesEachOpponent() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(giant)
        castsWithTribute(giant, bob, paid = false)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 15
            carol.life shouldBe 15
        }
    }

    // CR 603.3d, 701.21a: the target opponent needn't be the one chosen for tribute, and chooses which of their creatures to sacrifice
    @Test
    fun theHarpysTargetOpponentChoosesWhatToSacrifice() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(harpy)
        bob.battlefield(Plain.elf)
        carol.battlefield(Plain.bear, Plain.ogre)
        castsWithTribute(harpy, bob, paid = false)
        playOut("carol")
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(Plain.bear)
        playOut()
        expect {
            carol.graveyard has Plain.bear
            carol.battlefield has Plain.ogre
            bob.battlefield has Plain.elf
        }
    }

    // CR 611.2a: control with no duration outlasts the turn and the Siren herself
    @Test
    fun theSirenKeepsTheCreatureForGood() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 5))
        alice.hand(siren)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        bob.library("Island")
        carol.battlefield(Plain.ogre)
        castsWithTribute(siren, bob, paid = false)
        playOut(Plain.ogre)
        expect { Plain.ogre.controller shouldBe alice.id }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(Plain.doom, target = siren)
        playOut()
        expect {
            siren.zone shouldBe Zone.Graveyard
            Plain.ogre.controller shouldBe alice.id
        }
    }
}
