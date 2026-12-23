package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Core Set 2019 sweep: the siblings of the engine and parser fixes the set's chunks made, each played on another path than the card
 * that found the fix. An ability of "an artifact" or "a creature" is one of a permanent (CR 109.2), whatever kind of rule names it; a
 * per-player target slot leaves out only the player with nothing to choose, on a spell too (CR 601.2c); a player's hexproof gained for a
 * turn is hexproof (CR 702.11c); removing all counters asks nothing (CR 122.1). The cards are invented.
 */
class M19SweepScenariosTest {
    private val sprite = Cards.invent("Gearbane Sprite M19sw", "{1}{G}", "Creature — Ouphe", "Activated abilities of artifacts can't be activated.", "2/2")
    private val pump = Cards.invent("Brass Pump M19sw", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val drone = Cards.invent("Scrapwing Drone M19sw", "{3}", "Artifact Creature — Thopter", """
        Flying
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """, "1/1")
    private val banner = Cards.invent("Drillmaster Banner M19sw", "{2}", "Artifact",
        "Activated abilities of creatures you control cost {1} less to activate. This effect can't reduce the mana in that cost to less than one mana.")
    private val scout = Cards.invent("Cyclewing Scout M19sw", "{3}{U}", "Creature — Bird", """
        Flying
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """, "2/2")
    private val mule = Cards.invent("Lean Mule M19sw", "{1}{G}", "Creature — Ox", "{2}: This creature gets +1/+1 until end of turn.", "2/2")
    private val hollow = Cards.invent("Thornkeep Hollow M19sw", null, "Land",
        "{T}: Add {G}. Spend this mana only to cast creature spells or activate abilities of creatures.")
    private val vault = Cards.invent("Foundry Vault M19sw", null, "Land",
        "{T}: Add {C}. Spend this mana only to cast artifact spells or activate abilities of artifacts.")
    private val censer = Cards.invent("Brass Censer M19sw", "{1}", "Artifact", "{1}, Sacrifice this artifact: You gain 2 life.")
    private val warden = Cards.invent("Echo Warden M19sw", "{2}{W}", "Creature — Human Advisor",
        "If a triggered ability of a creature you control triggers, that ability triggers an additional time.", "2/3")
    private val ashfall = Cards.invent("Ashfall Cycler M19sw", "{4}{R}", "Creature — Elemental", """
        When you cycle this card, you gain 2 life.
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """, "4/4")
    private val keeper = Cards.invent("Mournful Keeper M19sw", "{1}{B}", "Creature — Human", "When this creature dies, you gain 2 life.", "1/1")
    private val prick = Cards.invent("Cinder Prick M19sw", "{R}", "Instant", "Cinder Prick M19sw deals 3 damage to target creature.")
    private val abolisher = Cards.invent("Gatewarden Abolisher M19sw", "{W}", "Creature — Human Cleric",
        "During your turn, your opponents can't cast spells or activate abilities of artifacts, creatures, or enchantments.", "1/2")
    private val larceny = Cards.invent("Brazen Larceny M19sw", "{4}{U}{U}", "Sorcery",
        "For each opponent, gain control of target permanent that player controls.")
    private val ox = Cards.invent("Furrow Ox M19sw", "{1}{G}", "Creature — Ox", "", "2/2")
    private val veil = Cards.invent("Veil of Quiet M19sw", "{G}", "Instant", "You gain hexproof until end of turn.")
    private val spire = Cards.invent("Spyglass Spire M19sw", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Until end of turn, your opponents and creatures your opponents control with hexproof can be the targets of spells and abilities you control as though they didn't have hexproof.
    """)
    private val hex = Cards.invent("Withering Hex M19sw", "{B}", "Instant", "Target player loses 2 life.")
    private val imp = Cards.invent("Hexbreaker Imp M19sw", "{1}{B}", "Creature — Imp", "Sacrifice this creature: Remove all counters from target permanent.", "1/1")

    // CR 109.2: "artifacts" are artifact permanents, so an artifact card's cycling in the hand stays possible (CR 702.29a) while the
    // artifact on the battlefield can't be activated (CR 602.5)
    @Test
    fun artifactLockLeavesCyclingAnArtifactCardInTheHand() = scenario {
        alice.battlefield(sprite, pump, "Island")
        alice.hand(drone)
        alice.library("Plains")
        val options = Engine.options(state, alice.id).filterIsInstance<Input.Activate>()
        assertTrue(options.none { it.source == card(pump) }, "the artifact on the battlefield can't be activated")
        assertTrue(options.any { it.source == card(drone) }, "cycling the artifact card in the hand stays possible")
        alice.activates(drone)
        resolveAll()
        expect { alice.hand has "Plains" }
    }

    // CR 109.2, 601.2f: "creatures you control" are creature permanents, so a creature card's cycling costs its full {2} while the
    // creature on the battlefield pays {1} less
    @Test
    fun creatureCostReductionSkipsCyclingACreatureCard() = scenario {
        alice.battlefield(banner, "Forest", "Island")
        alice.hand(scout)
        alice.library("Plains")
        alice.activates(scout)
        resolveAll()
        expect {
            alice.hand has "Plains"
            "Forest".tapped shouldBe true
            "Island".tapped shouldBe true
        }
    }

    // CR 109.2, 601.2f: the reduction applies to the creature on the battlefield ({2} for {1})
    @Test
    fun creatureCostReductionAppliesOnTheBattlefield() = scenario {
        alice.battlefield(banner, mule, "Forest", "Island")
        alice.activates(mule)
        resolveAll()
        expect {
            mule.power shouldBe 3
            listOf("Forest".tapped, "Island".tapped).count { it } shouldBe 1
        }
    }

    // CR 109.2, 106.6: mana spendable only on abilities of creatures can't pay a creature card's cycling in the hand
    @Test
    fun creatureOnlyManaCantPayCyclingACreatureCard() = scenario {
        alice.battlefield(hollow)
        alice.hand(scout)
        alice.library("Plains")
        alice.activates(scout)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{2} only from mana for creature spells and creatures' abilities")
    }

    // CR 109.2, 106.6, 602.2b: the ability is an artifact's as it is activated, so mana for "abilities of artifacts" pays a cost that also
    // sacrifices that artifact (the costs are paid in any order, CR 601.2h)
    @Test
    fun artifactOnlyManaPaysAnAbilityThatSacrificesTheArtifact() = scenario {
        alice.battlefield(vault, censer)
        alice.activates(censer, paying = listOf(vault))
        resolveAll()
        expect {
            alice.graveyard has censer
            alice.life shouldBe 22
        }
    }

    // CR 109.2, 603.2d: a cycled creature card's trigger isn't a triggered ability of a creature you control, so it triggers once
    @Test
    fun triggerDoublerIgnoresACycledCreatureCard() = scenario {
        alice.battlefield(warden, "Mountain")
        alice.hand(ashfall)
        alice.library("Plains")
        alice.activates(ashfall)
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.life shouldBe 22
        }
    }

    // CR 603.10a, 603.2d: a creature you control that dies was a creature permanent as its dies trigger triggered, so that trigger still
    // triggers an additional time
    @Test
    fun triggerDoublerStillDoublesADyingCreaturesTrigger() = scenario {
        alice.battlefield(warden, keeper, "Mountain")
        alice.hand(prick)
        alice.casts(prick, target = keeper)
        resolveAll()
        expect {
            alice.graveyard has keeper
            alice.life shouldBe 24
        }
    }

    // CR 109.2: during Alice's turn Bob can't activate his creature's ability, but he can still cycle a creature card in his hand
    @Test
    fun opponentsLockLeavesCyclingACreatureCardDuringYourTurn() = scenario {
        alice.battlefield(abolisher)
        bob.battlefield(mule, "Forest", "Island")
        bob.hand(scout)
        bob.library("Plains")
        alice.passes()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.Activate>()
        assertTrue(options.none { it.source == card(mule) }, "Bob's creature's ability can't be activated during Alice's turn")
        bob.activates(scout)
        resolveAll()
        expect { bob.hand has "Plains" }
    }

    // CR 601.2c (rulings register 601.2c, 603.3d: one target for each player who has one): Bob controls nothing, so only Carol's permanent
    // is a target and the spell can be cast; Alice gains control of it (CR 3+ players)
    @Test
    fun perOpponentTargetSpellSkipsAnOpponentWithNoPermanent() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(larceny)
        carol.battlefield(ox)
        alice.casts(larceny, target = ox)
        playOut()
        expect {
            alice.graveyard has larceny
            ox.controller shouldBe alice.id
        }
    }

    // CR 702.11c, 702.11b: a player's hexproof gained until end of turn is hexproof, so Bob's land lifts it for Bob's spells only; Carol
    // still can't target Alice (3 players)
    @Test
    fun hexproofGainedForTheTurnIsLiftedForTheLiftersSpellsOnly() = scenario(players = 3) {
        alice.battlefield("Forest")
        alice.hand(veil)
        bob.battlefield(spire, "Plains", "Swamp")
        bob.hand(hex)
        carol.battlefield("Swamp")
        carol.hand(hex)
        alice.casts(veil)
        playOut()
        alice.passes()
        bob.activates(spire, ability = 1, paying = listOf("Plains"))
        resolveAll()
        alice.passes()
        bob.passes()
        assertFailsWith<IllegalArgumentException> { carol.casts(hex, target = "alice") }
    }

    // CR 702.11c, 702.11b: Bob's spell can target Alice through her hexproof gained this turn
    @Test
    fun hexproofGainedForTheTurnCanBeLiftedByTheTower() = scenario(players = 3) {
        alice.battlefield("Forest")
        alice.hand(veil)
        bob.battlefield(spire, "Plains", "Swamp")
        bob.hand(hex)
        alice.casts(veil)
        playOut()
        alice.passes()
        bob.activates(spire, ability = 1, paying = listOf("Plains"))
        resolveAll()
        alice.passes()
        bob.casts(hex, target = "alice")
        playOut()
        expect { alice.life shouldBe 18 }
    }

    // CR 122.1, 608.2d: removing all counters from a permanent with two kinds takes both and asks nothing
    @Test
    fun removingAllCountersOfSeveralKindsAsksNothing() = scenario {
        alice.battlefield(imp)
        bob.battlefield(ox, counters = listOf(CounterKind.PowerToughness(1, 1) to 2, CounterKind.Named("oil") to 1))
        alice.activates(imp, target = ox)
        resolveAll()
        assertNull(pending)
        expect {
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            ox.counters(CounterKind.Named("oil")) shouldBe 0
        }
    }
}
