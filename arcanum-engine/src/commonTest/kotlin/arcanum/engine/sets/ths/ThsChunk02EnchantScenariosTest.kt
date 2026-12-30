package arcanum.engine.sets.ths

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Chunk 2 of THS, the Auras: a draw for the dead creature's controller, an Aura that follows its creature back from the graveyard, a land of every
 * basic type, a scry for the Aura's controller, an Aura for your own Mountain, a pump the creature's controller activates, and the Trials. */
class ThsChunk02EnchantScenariosTest {
    private val loom = Cards.invent("Loom Already Cut", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, draw a card.
        When enchanted creature dies, its controller draws a card.
    """)
    private val boon = Cards.invent("Boon of Undying Breath", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        When enchanted creature dies, return that card to the battlefield under its owner's control. Return this card to the battlefield attached to that creature at the beginning of the next end step.
    """)
    private val nearness = Cards.invent("Arbor Queen's Nearness", "{1}{G}", "Enchantment — Aura", """
        Enchant land
        When this Aura enters, draw a card.
        Enchanted land is every basic land type in addition to its other types.
    """)
    private val rivulet = Cards.invent("Rivulet Shape", "{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't be blocked.
        Whenever enchanted creature attacks, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
    """)
    private val shackled = Cards.invent("Shackled to the Crag", "{W}", "Enchantment — Aura", """
        Enchant Mountain you control
        When this Aura enters, exile target creature an opponent controls until this Aura leaves the battlefield. (That creature returns under its owner's control.)
    """)
    private val mantle = Cards.invent("Wyrmhide Mantle", "{R}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has "{R}: This creature gets +1/+0 until end of turn."
    """)
    private val erebron = Cards.invent("Trial of Erebron", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
        When you sacrifice this Aura, target player discards two cards.
    """)
    private val pyrrhon = Cards.invent("Trial of Pyrrhon", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Whenever enchanted creature attacks, put a +1/+1 counter on it. Then if it has three or more +1/+1 counters on it, sacrifice this Aura.
        When you sacrifice this Aura, it deals 3 damage to any target.
    """)

    // what they are played with
    private val muster = Cards.invent("Hoplite Muster Ths", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val coercion = Cards.invent("Oracle's Coercion Ths", "{U}", "Sorcery", "Gain control of target creature.")
    private val dawn = Cards.invent("Ruinous Dawn Ths", "{3}{W}", "Sorcery", "Destroy all nonland permanents.")
    private val quarry = Cards.invent("Twin Crystal Quarry", null, "Land", "{T}: Add {C}{C}.")
    private val ridge = Cards.invent("Basalt Ridge Ths", null, "Land — Mountain")
    private val seep = Cards.invent("Mire Seep Ths", "{B}", "Enchantment — Aura", "Enchant land\nEnchanted land is a Swamp.")
    private val unravel = Cards.invent("Unravelled Hymn Ths", "{W}", "Instant", "Destroy target enchantment.")
    private val voyage = Cards.invent("Homeward Current Ths", "{U}", "Instant", "Return target creature to its owner's hand.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val soldier = "Soldier Token"

    private fun Scenario.host(aura: String): TargetRef? = state.objOrThrow(card(aura)).attachedTo
    private fun Scenario.libraries(vararg players: ScenarioPlayer) = players.forEach { it.library(*Array(6) { "Plains" }) }

    // ---- When enchanted creature dies, its controller draws a card.

    // CR 303.4e, 603.10a: the Aura's controller draws as it enters, the creature's as it dies
    @Test
    fun theDeadCreaturesControllerDraws() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.hand(loom, unmaking)
        bob.battlefield(calf)
        alice.castsWithoutCosts(loom, target = calf)
        playOut()
        expect {
            alice.hand.names.sortedBy { it } shouldBe listOf("Plains", unmaking).sorted()
            bob.hand.size shouldBe 0
        }
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Plains")
            bob.hand.names shouldBe listOf("Plains")
            carol.hand.size shouldBe 0
            loom.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2h: who last controlled it, neither its owner nor the Aura's controller; CR 700.4: returned to hand it didn't die
    @Test
    fun whoControlledItAsItDiedDraws() {
        for (killed in listOf(true, false)) scenario(players = 3) {
            libraries(alice, bob, carol)
            carol.battlefield(loom)
            bob.battlefield(calf)
            attach(loom, calf)
            alice.hand(coercion, unmaking, voyage)
            alice.castsWithoutCosts(coercion, target = calf)
            playOut()
            alice.castsWithoutCosts(if (killed) unmaking else voyage, target = calf)
            playOut()
            expect {
                alice.hand.names.count { it == "Plains" } shouldBe if (killed) 1 else 0
                bob.hand.names shouldBe if (killed) emptyList() else listOf(calf)
                carol.hand.size shouldBe 0
            }
        }
    }

    // ---- The Boon: the creature comes back at once, the Aura at the next end step

    // CR 400.7f, 400.7j, 603.7: attached to the creature it returned, and again the next time
    @Test
    fun theBoonFollowsItsCreatureBackEachTime() = scenario {
        libraries(alice, bob)
        alice.battlefield(calf, ogre, boon)
        attach(boon, calf)
        alice.hand(unmaking)
        bob.hand(unmaking)
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        expect {
            alice.battlefield has calf
            boon.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { boon.zone shouldBe Zone.Battlefield }
        assertEquals(TargetRef.Object(card(calf)), host(boon))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(unmaking, target = calf)
        playOut()
        expect {
            alice.battlefield has calf
            boon.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.End, turn = 2)
        playOut()
        assertEquals(TargetRef.Object(card(calf)), host(boon))
    }

    // CR 303.4i, 111.7: a token that died doesn't come back, so there is nothing to attach the Aura to: it stays in the graveyard, and its controller
    // isn't asked for another creature
    @Test
    fun aTokenLeavesTheBoonInTheGraveyard() = scenario {
        alice.battlefield(ogre)
        alice.hand(muster, boon, unmaking)
        bob.battlefield(behemoth)
        alice.castsWithoutCosts(muster)
        playOut()
        alice.castsWithoutCosts(boon, target = soldier)
        playOut()
        alice.castsWithoutCosts(unmaking, target = soldier)
        playOut()
        advanceTo(TurnStep.End)
        allPass()
        expect {
            pending shouldBe null
            boon.zone shouldBe Zone.Graveyard
        }
    }

    // CR 303.4i, 400.7: the creature it returned as is gone by the end step, dead or back in the hand
    @Test
    fun theBoonStaysWhenTheReturnedCreatureIsGone() {
        for (answer in listOf(unmaking, voyage)) scenario {
            alice.battlefield(calf, ogre, boon)
            attach(boon, calf)
            alice.hand(unmaking, answer)
            alice.castsWithoutCosts(unmaking, target = calf)
            playOut()
            alice.castsWithoutCosts(answer, target = calf)
            playOut()
            advanceTo(TurnStep.End)
            allPass()
            expect {
                pending shouldBe null
                calf.zone shouldBe if (answer == unmaking) Zone.Graveyard else Zone.Hand
                boon.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 110.2a, 303.4e: the creature returns under its owner's control, not that of the player who controlled it; the Aura under that of the
    // player whose trigger returns it
    @Test
    fun theCreatureReturnsToItsOwnerAndTheBoonToItsController() = scenario(players = 3) {
        alice.battlefield(boon)
        carol.battlefield(calf)
        attach(boon, calf)
        bob.hand(coercion)
        alice.hand(unmaking)
        bob.castsWithoutCosts(coercion, target = calf)
        playOut()
        expect { calf.controller shouldBe bob.id }
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            calf.controller shouldBe carol.id
            boon.controller shouldBe alice.id
        }
        assertEquals(TargetRef.Object(card(calf)), host(boon))
    }

    // CR 603.7b, 513.2: dead during an end step, the Aura waits for the next turn's; CR 603.10a: it triggers too when it is destroyed with its creature
    @Test
    fun destroyedTogetherInAnEndStepTheBoonReturnsInTheNext() = scenario {
        libraries(alice, bob)
        alice.battlefield(calf, boon)
        attach(boon, calf)
        alice.hand(dawn)
        advanceTo(TurnStep.End)
        alice.castsWithoutCosts(dawn)
        playOut()
        expect {
            alice.battlefield has calf
            boon.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.End, turn = 2)
        playOut()
        assertEquals(TargetRef.Object(card(calf)), host(boon))
    }

    // ---- Every basic land type

    // CR 305.6, 305.7: the land gains the five types with their mana abilities, keeps its own ability, and its controller taps it; without the Aura it is
    // what it was
    @Test
    fun theLandHasEveryBasicTypeAndItsOwnAbility() {
        for (own in listOf(true, false)) scenario {
            turn(number = 2, active = bob)
            alice.battlefield(nearness)
            alice.hand(unravel)
            bob.battlefield(quarry)
            bob.hand(votary)
            attach(nearness, quarry)
            expect { quarry.subtypes.toSet() shouldBe listOf("Plains", "Island", "Swamp", "Mountain", "Forest").map { Subtype(it) }.toSet() }
            if (own) {
                bob.activates(quarry)
                assertEquals(2, bob.pool.size)
            } else {
                bob.casts(votary, paying = listOf("$quarry:U"))
                playOut()
                expect { bob.battlefield has votary }
            }
            alice.castsWithoutCosts(unravel, target = nearness)
            playOut()
            expect { quarry.subtypes shouldBe emptyList() }
        }
    }

    // ---- Unblockable, and a scry for the Aura's controller

    // CR 303.4e, 509.1b, 603.3a: whoever attacks with the creature, the Aura's controller scries
    @Test
    fun theRivuletsControllerScriesAsAnotherPlayersCreatureAttacks() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(rivulet)
        alice.library("Island", "Forest")
        bob.battlefield(calf)
        bob.library("Swamp", "Mountain")
        carol.battlefield(ogre)
        attach(rivulet, calf)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(calf, defender = "carol")
        playOut("Island")
        expect {
            alice.library.names shouldBe listOf("Forest", "Island")
            bob.library.names shouldBe listOf("Swamp", "Mountain")
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { carol.blocks(ogre to calf) }
    }

    // ---- Enchant Mountain you control

    // CR 702.5a, 115.1b: neither another player's Mountain nor a land of yours that isn't one
    @Test
    fun onlyYourOwnMountainCanBeEnchanted() {
        for ((land, legal) in listOf("Mountain" to true, "Plains" to false, ridge to false)) scenario {
            alice.battlefield("Plains", "Mountain")
            alice.hand(shackled)
            bob.battlefield(ridge, ogre)
            if (legal) {
                alice.casts(shackled, target = land, paying = listOf("Plains"))
                playOut(ogre)
                expect { bob.exile has ogre }
                assertEquals(TargetRef.Object(card("Mountain")), host(shackled))
            } else assertFails { alice.casts(shackled, target = land, paying = listOf("Plains")) }
        }
    }

    // CR 303.4c, 704.5m, 305.7: the land is a Swamp and no Mountain any more, so the Aura goes; CR 610.3: the creature returns to its owner
    @Test
    fun theCreatureReturnsWhenTheLandIsNoMountainAnyMore() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(shackled, seep)
        carol.battlefield(ogre)
        alice.castsWithoutCosts(shackled, target = "Mountain")
        playOut(ogre)
        expect { carol.exile has ogre }
        alice.castsWithoutCosts(seep, target = "Mountain")
        playOut()
        expect {
            shackled.zone shouldBe Zone.Graveyard
            carol.battlefield has ogre
        }
    }

    // ---- An ability the creature has

    // CR 303.4e, 602.2: the creature's controller activates it, the Aura's controller can't
    @Test
    fun theMantledCreaturesControllerPumpsIt() = scenario {
        libraries(alice, bob)
        alice.battlefield("Mountain")
        alice.hand(mantle)
        bob.battlefield(calf, "Mountain")
        alice.castsWithoutCosts(mantle, target = calf)
        playOut()
        expect { alice.hand.names shouldBe listOf("Plains") }
        assertFails { alice.activates(calf) }
        alice.passes()
        bob.activates(calf)
        playOut()
        expect {
            calf.power shouldBe 3
            calf.toughness shouldBe 2
        }
    }

    // ---- The Trials

    // CR 608.2c, 603.2, 701.9b: at the third counter the Aura is sacrificed, and any player may be its trigger's target, who chooses the two cards
    @Test
    fun theThirdCounterMakesAPlayerDiscardTwo() = scenario(players = 3) {
        alice.battlefield(erebron)
        alice.battlefield(calf, counters = listOf(p1p1 to 2))
        attach(erebron, calf)
        carol.hand("Island", "Forest", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, defender = "bob")
        playOut("carol", "Island", "Swamp")
        expect {
            calf.counters(p1p1) shouldBe 3
            erebron.zone shouldBe Zone.Graveyard
            carol.hand.names shouldBe listOf("Forest")
        }
    }

    // CR 303.4e, 701.21a, 113.7a: on another player's creature it is still the Aura's controller who sacrifices it and picks the target; the Aura deals
    // the damage from the graveyard
    @Test
    fun theTrialOnAnOpponentsCreatureServesItsController() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(pyrrhon)
        bob.battlefield(calf, counters = listOf(p1p1 to 2))
        bob.battlefield(votary)
        attach(pyrrhon, calf)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(calf)
        playOut(votary)
        expect {
            calf.counters(p1p1) shouldBe 3
            pyrrhon.zone shouldBe Zone.Graveyard
            votary.zone shouldBe Zone.Graveyard
        }
    }

    // CR 704.5m, 701.21a: put into the graveyard because its creature died, the Aura wasn't sacrificed: no damage
    @Test
    fun aTrialWhoseCreatureDiedWasNotSacrificed() = scenario {
        alice.battlefield(pyrrhon)
        alice.battlefield(calf, counters = listOf(p1p1 to 2))
        attach(pyrrhon, calf)
        bob.hand(unmaking)
        bob.battlefield("Swamp", "Swamp", votary)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        alice.passes()
        bob.casts(unmaking, target = calf)
        playOut(votary)
        expect {
            pyrrhon.zone shouldBe Zone.Graveyard
            bob.battlefield has votary
        }
        assertTrue(state.stack.isEmpty() && pending == null)
    }
}
