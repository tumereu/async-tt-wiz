package arcanum.engine.sets.znr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/**
 * The ZNR landfall cards of chunk 02 that give the engine something new, played: the invented names carry the oracle text of Moraug, Fury of
 * Akoum, Nissa of Shadowed Boughs, Omnath, Locus of Creation and Brushfire Elemental.
 */
class ZnrChunk02LandfallScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val horde = Cards.invent("Horde of Akoum", "{4}{R}{R}", "Legendary Creature — Minotaur Warrior", """
        Each creature you control gets +1/+0 for each time it has attacked this turn.
        Landfall — Whenever a land you control enters, if it's your main phase, there's an additional combat phase after this phase. At the beginning of that combat, untap all creatures you control.
    """, "6/6")
    private val witch = Cards.invent("Wilderness Witch", "{2}{B}{G}", "Legendary Planeswalker — Nissa", """
        Landfall — Whenever a land you control enters, put a loyalty counter on Wilderness Witch.
        [+1]: Untap target land you control. You may have it become a 3/3 Elemental creature with haste and menace until end of turn. It's still a land.
        [−5]: You may put a creature card with mana value less than or equal to the number of lands you control onto the battlefield from your hand or graveyard with two +1/+1 counters on it.
    """, loyalty = "4")
    private val locus = Cards.invent("Locus of Akoum", "{R}{G}{W}{U}", "Legendary Creature — Elemental", """
        When Locus of Akoum enters, draw a card.
        Landfall — Whenever a land you control enters, you gain 4 life if this is the first time this ability has resolved this turn. If it's the second time, add {R}{G}{W}{U}. If it's the third time, Locus of Akoum deals 4 damage to each opponent and each planeswalker you don't control.
    """, "4/4")
    private val whelp = Cards.invent("Scorched Whelp", "{R}{G}", "Creature — Elemental", """
        Haste
        This creature can't be blocked by creatures with power 2 or less.
        Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
    """, "1/1")
    private val trip = Cards.invent("Akoum Field Trip", "{G}", "Instant", "You may put a land card from your hand onto the battlefield.")
    private val walker = Cards.invent("Akoum Test Walker", "{3}{U}", "Legendary Planeswalker — Test", "[+1]: Draw a card.", loyalty = "5")
    private val walkerB = Cards.invent("Akoum Bob Walker", "{3}{U}", "Legendary Planeswalker — Test", "[+1]: Draw a card.", loyalty = "5")
    private val walkerC = Cards.invent("Akoum Carol Walker", "{3}{U}", "Legendary Planeswalker — Test", "[+1]: Draw a card.", loyalty = "5")
    private val giant = Cards.invent("Akoum Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val hound = Cards.invent("Akoum Hound", "{1}{R}", "Creature — Dog", "", "2/2")
    private val bear = Cards.invent("Akoum Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Akoum Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val grizzly = Cards.invent("Akoum Grizzly", "{2}{G}", "Creature — Bear", "", "3/3")
    private val farmland = Cards.invent("Akoum Farmland", null, "Land", "{T}: Add {G}.")
    private val barrens = Cards.invent("Akoum Barrens", null, "Land", "{T}: Add {C}.")
    private val landlord = Cards.invent("Akoum Landlord", "{3}{R}{G}", "Legendary Creature — Human Noble", """
        Whenever Akoum Landlord deals combat damage to a player, untap all lands you control. After this phase, there is an additional combat phase. Only land creatures can attack during that combat phase.
    """, "5/4")

    // CR 613.4c, 506.3: the pump counts each time the creature was declared an attacker this turn (+1 after one attack, +2 after two)
    @Test
    fun hordePumpsByTheTimesACreatureAttacked() = scenario {
        alice.battlefield(horde, hound)
        advanceTo(TurnStep.DeclareAttackers)
        expect { card(hound).power shouldBe 2 }
        alice.attacks(hound)
        expect { card(hound).power shouldBe 3 }
    }

    // CR 500.8, 505.1, 603.4, 603.7: a land entering in the second main phase adds a combat phase, whose beginning untaps the creatures
    @Test
    fun landfallInAMainPhaseAddsACombatAndUntaps() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(horde, hound)
        alice.hand(farmland)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        expect { hound.tapped shouldBe true }
        advanceTo(TurnStep.PostcombatMain)
        alice.plays(farmland)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        expect {
            hound.tapped shouldBe false
            card(hound).power shouldBe 3
        }
        alice.attacks(hound)
        expect { card(hound).power shouldBe 4 }
    }

    // CR 500.8, 603.7, 603.7b: two lands entering in one main phase add two combat phases (the later added first); each untap is a
    // delayed trigger at the beginning of its own combat, so the creatures untap at both, not twice at the first
    @Test
    fun twoAddedCombatsEachUntapAtTheirOwnBeginning() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(horde, hound, "Forest")
        alice.hand(farmland, trip, barrens)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        advanceTo(TurnStep.PostcombatMain)
        alice.plays(farmland)
        resolveAll()
        alice.casts(trip)
        resolveAll()
        alice.chooses(barrens)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        expect { hound.tapped shouldBe false }
        alice.attacks(hound)
        expect { hound.tapped shouldBe true }
        advanceTo(TurnStep.EndOfCombat)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        expect { hound.tapped shouldBe false }
        alice.attacks(hound)
        expect { card(hound).power shouldBe 5 }
    }

    // CR 500.8, 611.2a: "Only land creatures can attack during that combat phase" restricts only the phase it adds: a land in the first main
    // phase adds combat A; the Landlord's damage there adds combat B (only land creatures attack); the turn's own combat comes next, with no
    // main phase between, and the Hound attacks in it
    @Test
    fun onlyLandCreaturesRestrictsOnlyTheAddedCombat() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(horde, landlord, hound)
        alice.hand(farmland)
        alice.plays(farmland)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(landlord)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect { bob.life shouldBe 14 } // 5 power +1 from the Horde (it attacked once)
        advanceTo(TurnStep.DeclareAttackers)
        // combat B: the untapped Hound and Horde aren't land creatures, so nobody can attack and the empty declaration is made at once
        expect {
            hound.tapped shouldBe false
            (state.turn.phaseKey != null) shouldBe true
            state.combat?.attackers.orEmpty().isEmpty() shouldBe true
        }
        assertFails { alice.attacks(hound) }
        advanceTo(TurnStep.EndOfCombat)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        expect { hound.tapped shouldBe true }
    }

    // CR 505.1, 603.4: in a combat phase (not a main phase) the condition fails: nothing triggers worth an extra combat
    @Test
    fun noExtraCombatOutsideAMainPhase() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(horde, hound, "Forest")
        alice.hand(trip, farmland)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        alice.casts(trip)
        resolveAll()
        alice.chooses(farmland)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        allPass()
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
    }

    // CR 603.2, 608.2h: the first land gains 4 life; the second resolution adds {R}{G}{W}{U}; the third deals 4 to each opponent and to every
    // planeswalker alice doesn't control (three players: both opponents, both of their planeswalkers, not her own)
    @Test
    fun thirdLandfallHitsEachOpponentAndTheirPlaneswalkers() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(locus, "Forest", "Forest", "Forest")
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(walkerB, counters = listOf(CounterKind.Loyalty to 5))
        carol.battlefield(walkerC, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(farmland, barrens, "Forest", trip, trip)
        alice.plays(farmland)
        resolveAll()
        expect { alice.life shouldBe 24 }
        alice.casts(trip)
        resolveAll()
        alice.chooses(barrens)
        resolveAll()
        val order = listOf(Color.Red, Color.Green, Color.White, Color.Blue)
        assertEquals(order, state.player(alice.id).manaPool.map { it.color }.sortedBy { order.indexOf(it) })
        expect { alice.life shouldBe 24 }
        alice.casts(trip)
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 16
            alice.life shouldBe 24
            walkerB.counters(CounterKind.Loyalty) shouldBe 1
            walkerC.counters(CounterKind.Loyalty) shouldBe 1
            walker.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 306.5b, 701.26b, 613.1d, 205.1b: the landfall adds a loyalty counter; [+1] untaps the land and it becomes a 3/3 Elemental land creature
    @Test
    fun plusOneAnimatesAnUntappedLand() = scenario {
        alice.battlefield(witch, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Forest", tapped = true)
        alice.hand(farmland)
        alice.plays(farmland)
        resolveAll()
        expect { witch.counters(CounterKind.Loyalty) shouldBe 5 }
        alice.activates(witch, ability = 0, target = "Forest")
        resolveAll()
        may(true)
        resolveAll()
        expect {
            "Forest".tapped shouldBe false
            card("Forest").power shouldBe 3
            "Forest" hasKeyword Keyword.Haste.kind
            "Forest" hasKeyword Keyword.Menace.kind
            check(card("Forest").view.characteristics!!.types.map { it.toString() }.any { "Land" in it }) { "still a land" }
        }
    }

    // CR 122.6 (enters with counters), 607 n/a: [-5] puts a creature card of mana value at most the lands controlled onto the battlefield with two
    // +1/+1 counters, from the graveyard here; the 5-mana card is too big for four lands
    @Test
    fun minusFivePutsACreatureCardOntoTheBattlefieldWithCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(witch, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(farmland)
        alice.graveyard(ogre, giant)
        alice.plays(farmland)
        resolveAll()
        alice.activates(witch, ability = 1)
        resolveAll()
        alice.chooses(ogre)
        resolveAll()
        expect {
            ogre.zone shouldBe Zone.Battlefield
            ogre.counters(p1p1) shouldBe 2
            giant.zone shouldBe Zone.Graveyard
        }
    }

    // CR 509.1b: a creature with power 2 or less can't block it; a 3-power one can; landfall gives +2/+2 (CR 613.4c)
    @Test
    fun whelpCantBeBlockedBySmallCreatures() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(whelp)
        bob.battlefield(bear, grizzly)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(whelp)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to whelp) }
        expect { check(state.combat?.blockers.isNullOrEmpty()) { "the 2/2 blocked" } }
        bob.blocks(grizzly to whelp)
        expect { check(!state.combat?.blockers.isNullOrEmpty()) { "the 3/3 couldn't block" } }
    }

    @Test
    fun whelpGrowsWithLandfall() = scenario {
        alice.battlefield(whelp)
        alice.hand(farmland)
        alice.plays(farmland)
        resolveAll()
        expect { card(whelp).power shouldBe 3 }
    }
}
