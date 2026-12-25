package arcanum.engine.sets.ogw

import arcanum.api.CardType
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Inspect
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** OGW chunk 02 in play, the creatures: what a creature's own text does when its event is replaced, answered or shared with others. */
class OgwChunk02CreaturesScenariosTest {
    private val breaker = Cards.invent("Axiom Breaker", "{4}{C}", "Creature — Eldrazi", """
        Trample, haste
        Whenever this creature becomes the target of a spell an opponent controls, counter that spell unless its controller discards a card.
    """, "5/5")
    private val shifter = Cards.invent("Substance Shifter", "{2}{C}", "Creature — Eldrazi",
        "When this creature dies, reveal the top card of your library. You may put that card onto the battlefield if it's a permanent card with mana value 3 or less. " +
            "Otherwise, put that card into your hand.", "3/2")
    private val envoy = Cards.invent("Grovespeaker Envoy", "{1}{G}", "Creature — Elf Druid Ally", """
        Vigilance
        As long as you control six or more lands, this creature and land creatures you control get +2/+2.
    """, "2/3")
    private val grove = Cards.invent("Thornwood Grove", null, "Land Creature — Forest Dryad", "", "1/1")
    private val varkesh = Cards.invent("Varkesh, Betrayer of Blood", "{2}{B}{B}", "Legendary Creature — Vampire Warrior", """
        Lifelink
        If a nontoken creature an opponent controls would die, instead exile that card and create a 2/2 black Zombie creature token.
        {2}{B}, Sacrifice another Vampire or Zombie: Put two +1/+1 counters on Varkesh.
    """, "3/4")
    private val reckoning = Cards.invent("Hollow Reckoning", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val shepherd = Cards.invent("Mourning Shepherd", "{1}{W}", "Creature — Human Cleric",
        "Whenever another creature you control leaves the battlefield, you gain 1 life.", "1/1")
    private val vigil = Cards.invent("Vigil of Arrivals", "{1}{W}", "Enchantment", "Whenever one or more creatures you control enter, you gain 1 life.")
    private val butcher = Cards.invent("Altar Butcher", "{1}{B}", "Creature — Human Rogue", """
        Whenever you sacrifice a creature, you gain 1 life.
        Sacrifice another creature: This creature gets +1/+0 until end of turn.
    """, "1/1")
    private val weaver = Cards.invent("Semblance Weaver", "{6}{C}", "Creature — Eldrazi",
        "At the beginning of combat on your turn, reveal the top card of your library. If a creature card is revealed this way, you may have creatures you control " +
            "other than this creature become copies of that card until end of turn. You may put that card on the bottom of your library.", "8/8")
    private val trailblazer = Cards.invent("Hushed Trailblazer", "{6}", "Creature — Eldrazi", "{C}: Target creature can't block this creature this turn.", "5/5")
    private val ondra = Cards.invent("Marshal Ondra", "{4}{W}", "Legendary Creature — Human Ally", """
        When Marshal Ondra enters, you may search your library for an Ally creature card, reveal it, put it into your hand, then shuffle.
        {W}{U}{B}{R}{G}: Ally creatures you control get +X/+X until end of turn, where X is the number of colors among those creatures.
    """, "3/4")
    private val skirmisher = Cards.invent("Allied Skirmisher", "{R}{G}", "Creature — Human Warrior Ally", "", "2/2")
    private val shieldbearer = Cards.invent("Allied Shieldbearer", "{U}", "Creature — Human Soldier Ally", "", "1/1")
    private val horror = Cards.invent("Aping Horror", "{2}", "Creature — Eldrazi",
        "Whenever another colorless creature you control enters, you may have this creature's base power and toughness become equal to that creature's power and " +
            "toughness until end of turn.", "2/1")

    // CR 118.12a, 701.6a, 115.1: the spell's controller, one of two opponents, may discard a card to keep it from being countered; a spell of the creature's own
    // controller doesn't trigger it
    @Test
    fun aSpellIsCounteredUnlessItsControllerDiscards() {
        fun Scenario.carolDooms() {
            alice.battlefield(breaker)
            carol.battlefield("Swamp")
            carol.hand(Plain.doom, "Island")
            turn(number = 3, active = carol)
            carol.casts(Plain.doom, target = breaker)
            resolveAll()
            assertEquals(carol.id, decision<Decision.May>().player)
        }
        scenario(players = 3) {
            carolDooms()
            yes(false)
            expect {
                alice.battlefield has breaker
                carol.graveyard.names shouldBe listOf(Plain.doom)
                carol.hand has "Island"
            }
        }
        scenario(players = 3) {
            carolDooms()
            yes()
            expect {
                alice.graveyard has breaker
                carol.hand.isEmpty()
            }
        }
        scenario {
            alice.battlefield(breaker, "Forest")
            alice.hand(Plain.pump)
            alice.casts(Plain.pump, target = breaker)
            assertEquals(1, state.stack.size)
            resolveAll()
            expect { breaker.power shouldBe 6 }
        }
    }

    // CR 608.2c, 110.4a, 202.3: a permanent card of mana value 3 or less may go onto the battlefield; it goes to the hand when it isn't put there, is too big, or
    // isn't a permanent card, which leaves nothing to ask
    @Test
    fun theRevealedCardGoesOntoTheBattlefieldOrIntoTheHand() {
        fun Scenario.shifterDies(top: String) {
            alice.battlefield(shifter)
            alice.library(top, "Island")
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            turn(number = 2, active = bob)
            bob.casts(Plain.doom, target = shifter)
            resolveAll()
        }
        scenario {
            shifterDies(Plain.bear)
            yes()
            expect {
                Plain.bear.controller shouldBe alice.id
                alice.hand.isEmpty()
            }
        }
        scenario {
            shifterDies(Plain.bear)
            yes(false)
            expect { alice.hand.names shouldBe listOf(Plain.bear) }
        }
        for (top in listOf(Plain.giant, Plain.shock)) scenario {
            shifterDies(top)
            assertNull(pending)
            expect { alice.hand.names shouldBe listOf(top) }
        }
    }

    // CR 611.3a, 613.4c: with six lands it and its controller's land creatures get +2/+2, once also when it is a land creature itself; the sixth land may be one of
    // them, an opponent's land creature gets nothing
    @Test
    fun thisCreatureAndLandCreaturesGrowOnce() {
        scenario(players = 3) {
            alice.battlefield(envoy, grove, Plain.bear, "Forest", "Forest", "Forest", "Forest", "Forest")
            carol.battlefield(grove)
            expect {
                (envoy.power to envoy.toughness) shouldBe (4 to 5)
                (card(grove, 0).power to card(grove, 0).toughness) shouldBe (3 to 3)
                card(grove, 1).power shouldBe 1
                Plain.bear.power shouldBe 2
            }
        }
        scenario {
            alice.battlefield(envoy, "Forest", "Forest", "Forest", "Forest", "Forest")
            effect(alice, Mechanic.SetTypes(add = listOf(CardType.Land)), on = listOf(envoy))
            expect { (envoy.power to envoy.toughness) shouldBe (4 to 5) }
        }
        scenario {
            alice.battlefield(envoy, "Forest", "Forest", "Forest", "Forest", "Forest")
            expect { envoy.power shouldBe 2 }
        }
    }

    // CR 614.6, 603.10a: the exiled creatures still leave the battlefield in the event that destroys them all, so each Shepherd sees the other and the token leave,
    // and Varkesh, dying with them, still replaces it (CR 616.1); the Zombies come at once (CR 608.2f); a token is no nontoken creature: it dies and brings none
    @Test
    fun creaturesExiledInsteadOfDyingLeaveTogether() = scenario(players = 3) {
        alice.battlefield(varkesh, vigil)
        alice.hand(reckoning)
        bob.battlefield(shepherd, shepherd)
        bob.hand(Blb.rabbitCall)
        carol.battlefield(Plain.bear)
        bob.castsWithoutCosts(Blb.rabbitCall)
        playOut()
        assertEquals(1, tokens("Rabbit Token").size)
        alice.castsWithoutCosts(reckoning)
        playOut()
        assertEquals(3, tokens("Zombie Token").size)
        expect {
            alice.graveyard has varkesh
            bob.exile.names shouldBe listOf(shepherd, shepherd)
            carol.exile.names shouldBe listOf(Plain.bear)
            listOf(alice, bob, carol).map { it.life } shouldBe listOf(21, 24, 20)
        }
    }

    // CR 701.21a, 614.6: a sacrificed creature is still sacrificed when it is exiled instead of put into the graveyard
    @Test
    fun aCreatureExiledInsteadWasStillSacrificed() = scenario(players = 3) {
        alice.battlefield(varkesh)
        bob.battlefield(butcher, Plain.bear)
        turn(number = 2, active = bob)
        bob.activates(butcher, choosing = listOf(Plain.bear))
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            bob.exile has Plain.bear
            bob.life shouldBe 21
            butcher.power shouldBe 2
        }
    }

    // CR 608.2c, 611.2c, 707.2: every other creature she controls becomes a copy of the revealed card, also once that card has gone to the bottom; the Weaver and an
    // opponent's creature don't; a card that is no creature leaves only the bottom to choose
    @Test
    fun theOthersBecomeTheRevealedCreature() {
        scenario(players = 3) {
            alice.battlefield(weaver, Plain.bear, Plain.turtle)
            bob.battlefield(Plain.elf)
            alice.library(Plain.ogre, "Island")
            advanceTo(TurnStep.BeginningOfCombat)
            resolveAll()
            yes()
            yes()
            expect {
                listOf(Plain.bear, Plain.turtle, weaver, Plain.elf).map { it.view.characteristics?.name } shouldBe listOf(Plain.ogre, Plain.ogre, weaver, Plain.elf)
                listOf(Plain.bear, Plain.turtle, weaver, Plain.elf).map { it.power } shouldBe listOf(3, 3, 8, 1)
                alice.library.names shouldBe listOf("Island", Plain.ogre)
            }
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect { listOf(Plain.bear, Plain.turtle).map { it.power } shouldBe listOf(2, 1) }
        }
        scenario {
            alice.battlefield(weaver, Plain.bear)
            alice.library("Forest", "Island")
            advanceTo(TurnStep.BeginningOfCombat)
            resolveAll()
            yes()
            assertNull(pending)
            expect {
                alice.library.names shouldBe listOf("Island", "Forest")
                Plain.bear.power shouldBe 2
            }
        }
    }

    // CR 509.1b: the target can't block this creature but may block another one, and others may block this one; its state says which creature it can't block, for as
    // long as there is one (CR 400.7)
    @Test
    fun theTargetCantBlockThisCreature() = scenario {
        alice.battlefield(trailblazer, Plain.bear, OgwPlain.barren)
        bob.battlefield(Plain.ogre, Plain.turtle)
        alice.activates(trailblazer, target = Plain.ogre)
        resolveAll()
        assertEquals(listOf("Can't block $trailblazer"), Inspect.restrictions(state, view(), card(Plain.ogre)).map { it.text })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(trailblazer, Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.ogre to trailblazer) }
        bob.blocks(Plain.ogre to Plain.bear, Plain.turtle to trailblazer)
        move(trailblazer, Zone.Graveyard)
        assertEquals(emptyList(), Inspect.restrictions(state, view(), card(Plain.ogre)).map { it.text })
    }

    // CR 608.2h, 611.2c, 105.2: X is counted once, over the Allies its controller controls as it resolves (white, red and green), and stays when one of them leaves
    @Test
    fun theColorsAmongTheAlliesAreCountedOnce() = scenario(players = 3) {
        alice.battlefield(ondra, skirmisher, Plain.turtle, "Plains", "Island", "Swamp", "Mountain", "Forest")
        bob.battlefield(shieldbearer, "Swamp")
        bob.hand(Plain.doom)
        alice.activates(ondra)
        resolveAll()
        expect { listOf(ondra, skirmisher, Plain.turtle, shieldbearer).map { it.power } shouldBe listOf(6, 5, 1, 1) }
        alice.passes()
        bob.casts(Plain.doom, target = skirmisher)
        resolveAll()
        expect { (ondra.power to ondra.toughness) shouldBe (6 to 7) }
    }

    // CR 608.2h, 613.4b, 613.4c: the entering creature's power and toughness, as it last was when it is gone, become the base ones, under the +1/+1 counter
    @Test
    fun theHorrorTakesTheSizeOfACreatureThatIsGone() = scenario {
        alice.battlefield(horror, counters = listOf(Plain.p1p1 to 1))
        alice.battlefield("Island", "Island", "Island")
        alice.hand(Plain.golem)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.casts(Plain.golem)
        allPass()
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        yes()
        expect {
            alice.graveyard has Plain.golem
            (horror.power to horror.toughness) shouldBe (4 to 4)
        }
    }
}
