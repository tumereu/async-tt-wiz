package arcanum.engine.sets.cubes4

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Cubes4 chunk 01 in play: a land that returns a land (itself too), a land used up by its counters, a land whose damage waits for the end of
 * combat step (CR 511), and lands and artifacts with one more ability.
 */
class Cubes4Chunk01LandsAndArtifactsScenariosTest {
    private val chancery = Cards.invent("Ivory Tide Chancery", null, "Land", """
        This land enters tapped.
        When this land enters, return a land you control to its owner's hand.
        {T}: Add {W}{U}.
    """)
    private val woodpile = Cards.invent("Hazel Woodpile", null, "Land", """
        This land enters tapped with two depletion counters on it.
        {T}, Remove a depletion counter from this land: Add {G}{G}. If there are no depletion counters on this land, sacrifice it.
    """)
    private val dunes = Cards.invent("Scorching Dunes", null, "Land — Desert", """
        {T}: Add {C}.
        {T}: This land deals 1 damage to target attacking creature. Activate only during the end of combat step.
    """)
    private val mire = Cards.invent("Sinking Mire", null, "Land", """
        {T}: Add {C}.
        {T}, Sacrifice this land: Target attacking creature without flying gets -1/-2 until end of turn.
    """)
    private val gate = Cards.invent("Serpent Gate", null, "Land — Gate", """
        {T}: Add {C}.
        {2}, {T}: Target creature gets +X/+X until end of turn, where X is the number of Gates you control. Activate only as a sorcery.
    """)
    private val effigy = Cards.invent("Warding Effigy", "{2}", "Artifact", """
        This artifact enters tapped.
        {T}: Add {C}.
        {2}: This artifact becomes a 2/2 Golem artifact creature until end of turn.
    """)
    private val keepsake = Cards.invent("Kindred's Keepsake", "{3}", "Artifact", """
        {T}: Add one mana of any color.
        {4}, {T}: Each player who controls a permanent named Kindred's Keepsake draws a card.
    """)
    private val quiver = Cards.invent("Barbed Quiver", "{4}", "Artifact", """
        This artifact enters with three arrowhead counters on it.
        At the beginning of your upkeep, if there are no arrowhead counters on this artifact, sacrifice it.
        {T}, Remove an arrowhead counter from this artifact: Put a -1/-1 counter on target creature.
    """)
    private val scout = Cards.invent("Cubes4 Scout", "{W}", "Creature — Human Scout", "", "2/1")
    private val bear = Cards.invent("Cubes4 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hawk = Cards.invent("Cubes4 Hawk", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val wall = Cards.invent("Cubes4 Wall", "{1}{W}", "Creature — Wall", "Defender", "0/5")

    private val depletion = CounterKind.Named("depletion")
    private val arrowhead = CounterKind.Named("arrowhead")

    /** What [player] may pick as the target of [land]'s second ability. */
    private fun Scenario.targetsOf(player: ScenarioPlayer, land: String): Set<Any> {
        player.activates(land, ability = 1)
        return decision<Decision.Targets>().options.toSet()
    }

    // CR 614.1d, 603.6a, 608.2d: the land is chosen as the trigger resolves, the new land among them
    @Test
    fun chanceryEntersTappedAndReturnsAChosenLand() = scenario {
        alice.battlefield("Island", "Plains")
        bob.battlefield("Forest")
        alice.hand(chancery)
        alice.plays(chancery)
        resolveAll()
        assertEquals(setOf(card("Island"), card("Plains"), card(chancery)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses("Island")
        expect {
            chancery.tapped shouldBe true
            alice.hand has "Island"
            alice.battlefield has "Plains"
        }
    }

    // CR 609.3: with no other land it returns itself
    @Test
    fun chanceryAloneReturnsItself() = scenario {
        bob.battlefield("Forest")
        alice.hand(chancery)
        alice.plays(chancery)
        playOut(chancery)
        expect {
            alice.hand has chancery
            bob.battlefield has "Forest"
        }
    }

    // CR 614.1c
    @Test
    fun woodpileEntersTappedWithItsCounters() = scenario {
        alice.hand(woodpile)
        alice.plays(woodpile)
        expect {
            woodpile.tapped shouldBe true
            woodpile.counters(depletion) shouldBe 2
        }
    }

    // CR 605.3b, 608.2c: {G}{G} each time, sacrificed only with its last counter
    @Test
    fun woodpileIsSacrificedWithItsLastCounter() = scenario {
        alice.battlefield(woodpile, counters = listOf(depletion to 1))
        alice.activates(woodpile)
        expect {
            alice.pool.size shouldBe 2
            alice.graveyard has woodpile
        }
    }

    @Test
    fun woodpileStaysWhileItHasCounters() = scenario {
        alice.battlefield(woodpile, counters = listOf(depletion to 2))
        alice.activates(woodpile)
        expect {
            alice.pool.size shouldBe 2
            woodpile.counters(depletion) shouldBe 1
        }
    }

    // CR 511.1, 511.3: after combat damage the attacker is still an attacking creature, so the land finishes it; its damage was dealt
    @Test
    fun dunesKillTheAttackerAfterItsDamage() = scenario {
        alice.battlefield(scout)
        bob.battlefield(dunes)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scout)
        advanceTo(TurnStep.EndOfCombat)
        alice.passes()
        bob.activates(dunes, ability = 1, target = scout)
        playOut()
        expect {
            alice.graveyard has scout
            bob.life shouldBe 18
            dunes.tapped shouldBe true
        }
    }

    // CR 511.1: whoever's turn it is; only attacking creatures, not a blocker, are targets
    @Test
    fun dunesReachOnlyAttackersOnYourTurnToo() = scenario {
        alice.battlefield(dunes, bear, scout)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to bear)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(setOf<Any>(target(bear)), targetsOf(alice, dunes))
    }

    // CR 602.5b: in no other step, before or after
    @Test
    fun dunesWaitForTheEndOfCombatStep() {
        for (step in listOf(TurnStep.DeclareAttackers, TurnStep.CombatDamage, TurnStep.PostcombatMain)) scenario {
            alice.battlefield(bear)
            bob.battlefield(dunes)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(bear)
            advanceTo(step)
            alice.passes()
            assertFails { bob.activates(dunes, ability = 1, target = bear) }
            expect { card(bear).view.obj!!.damage shouldBe 0 }
        }
    }

    // CR 506.2, 511.1: a third player's land reaches a creature attacking someone else
    @Test
    fun dunesReachACreatureAttackingAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(scout)
        carol.battlefield(dunes)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scout, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        alice.passes()
        bob.passes()
        carol.activates(dunes, ability = 1, target = scout)
        playOut()
        expect {
            alice.graveyard has scout
            bob.life shouldBe 18
        }
    }

    // CR 508.1k, 702.9a, 704.5f
    @Test
    fun mireSinksAnAttackerWithoutFlying() = scenario {
        alice.battlefield(bear, hawk, scout)
        bob.battlefield(mire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, hawk)
        alice.passes()
        assertEquals(setOf<Any>(target(bear)), targetsOf(bob, mire))
        targets(bear)
        playOut()
        expect {
            alice.graveyard has bear
            bob.graveyard has mire
            alice.battlefield has hawk
        }
    }

    // CR 608.2h: the Gates you control, this one too; not another player's
    @Test
    fun gateCountsYourGates() = scenario {
        alice.battlefield(gate, gate, "Forest", "Forest", bear)
        bob.battlefield(gate)
        alice.activates(gate, ability = 1, target = bear, paying = listOf("Forest", "Forest"))
        playOut()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
        }
    }

    // CR 614.1d, 205.1b, 611.2a: tapped as it enters; an artifact creature for the turn
    @Test
    fun effigyEntersTappedAndWakesForATurn() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(effigy)
        alice.casts(effigy, paying = listOf("Forest", "Forest"))
        resolveAll()
        expect { effigy.tapped shouldBe true }
        alice.activates(effigy, ability = 1)
        playOut()
        expect {
            effigy.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            effigy.subtypes shouldBe listOf(Subtype("Golem"))
            effigy.power shouldBe 2
            effigy.toughness shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { effigy.types shouldBe listOf(CardType.Artifact) }
    }

    // CR 201.3, 121.2: one card each, however many they control, and only for those with one
    @Test
    fun keepsakeDrawsForEachPlayerWithOne() = scenario(players = 3) {
        alice.battlefield(keepsake, keepsake, "Forest", "Forest", "Forest", "Forest")
        bob.battlefield(quiver)
        carol.battlefield(keepsake)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island") }
        alice.activates(keepsake, ability = 1, paying = listOf("Forest", "Forest", "Forest", "Forest"))
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Island")
            bob.hand.isEmpty()
            carol.hand.names shouldBe listOf("Island")
        }
    }

    // CR 122.1a, 603.4: the last arrowhead shot, it goes at your next upkeep, not before
    @Test
    fun quiverIsSacrificedAtYourUpkeepOnceEmpty() = scenario {
        alice.battlefield(quiver, counters = listOf(arrowhead to 1))
        bob.battlefield(bear)
        listOf(alice, bob).forEach { it.library("Island", "Island", "Island") }
        alice.activates(quiver, target = bear)
        playOut()
        expect { bear.toughness shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { quiver.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { alice.graveyard has quiver }
    }

    @Test
    fun quiverWithArrowheadsStays() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(quiver)
        listOf(alice, bob).forEach { it.library("Island", "Island", "Island") }
        alice.casts(quiver)
        resolveAll()
        expect { quiver.counters(arrowhead) shouldBe 3 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(state.stack.isEmpty())
        advanceTo(TurnStep.Draw, turn = 3)
        expect { quiver.zone shouldBe Zone.Battlefield }
    }
}
