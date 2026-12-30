package arcanum.engine.sets.bng

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Born of the Gods chunk 04 in play: heroic, "Whenever you cast a spell that targets this creature" (CR 601.2c, 601.2i). The invented names carry the
 * oracle text of Akroan Conscriptor, Ashiok's Adept, Hero of Iroas, Hero of Leina Tower, Meletis Astronomer and Mindreaver.
 */
class BngChunk04HeroicScenariosTest {
    private val pilferer = Cards.invent("Dream Pilferer", "{U}{U}", "Creature — Human Wizard", """
        Heroic — Whenever you cast a spell that targets this creature, exile the top three cards of target player's library.
        {U}{U}, Sacrifice this creature: Counter target spell with the same name as a card exiled with this creature.
    """, "2/1")
    private val persuader = Cards.invent("Citadel Persuader", "{4}{R}", "Creature — Human Shaman",
        "Heroic — Whenever you cast a spell that targets this creature, gain control of another target creature until end of turn. Untap that creature. It gains haste until end of turn.", "3/2")
    private val adept = Cards.invent("Adept of Bleak Visions", "{2}{B}", "Creature — Human Wizard",
        "Heroic — Whenever you cast a spell that targets this creature, each opponent discards a card.", "1/3")
    private val threads = Cards.invent("Hero of the Votive Threads", "{1}{W}", "Creature — Human Soldier", """
        Aura spells you cast cost {1} less to cast.
        Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on this creature.
    """, "2/2")
    private val gate = Cards.invent("Hero of the Watchtower Gate", "{G}", "Creature — Human Warrior",
        "Heroic — Whenever you cast a spell that targets this creature, you may pay {X}. If you do, put X +1/+1 counters on this creature.", "1/1")
    private val stargazer = Cards.invent("Stargazer of the Academy", "{1}{U}", "Creature — Human Wizard",
        "Heroic — Whenever you cast a spell that targets this creature, look at the top three cards of your library. You may reveal an enchantment card from among them and put it into your hand. Put the rest on the bottom of your library in any order.", "1/3")
    private val ballad = Cards.invent("Ballad of Warding", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)

    /** Three players: Alice's pump on the Pilferer exiles the top three cards of Bob's library, Steppe Balm among them, and resolves; Carol has a
     * Steppe Balm and a Steppe Spark in hand and the mana for either. */
    private fun Scenario.bobsLibraryIsPilfered() {
        alice.battlefield(pilferer, "Forest", "Island", "Island")
        alice.hand(Plain.pump)
        bob.library(Plain.ogre, Plain.heal, "Swamp", Plain.shock)
        carol.battlefield("Plains", "Mountain")
        carol.hand(Plain.heal, Plain.shock)
        alice.casts(Plain.pump, target = pilferer)
        playOut("bob")
    }

    /** Priority goes from Alice to Carol, who casts [name] and passes it on to Alice. */
    private fun Scenario.carolCasts(name: String, target: String? = null) {
        alice.passes()
        bob.passes()
        carol.casts(name, target = target)
        carol.passes()
    }

    private fun Scenario.exiledBalmGoesToTheGraveyard() =
        change(Changes.move(state, listOf(card(Plain.heal, owner = bob, zone = Zone.Exile)), Zone.Graveyard))

    // CR 607.2a, 201.2a, 701.6a: any player's spell with the name of a card it exiled, whoever's library that came from; 602.2b: the target is
    // chosen before the creature is sacrificed, and 608.2b, 113.7a: what the gone creature exiled still counts
    @Test
    fun thePilfererCountersANamesakeOfACardItExiled() = scenario(players = 3) {
        bobsLibraryIsPilfered()
        expect {
            bob.exile.size shouldBe 3
            bob.library.names shouldBe listOf(Plain.shock)
        }
        carolCasts(Plain.heal)
        alice.activates(pilferer, target = Plain.heal)
        playOut()
        expect {
            carol.graveyard has Plain.heal
            carol.life shouldBe 20
            alice.graveyard has pilferer
            bob.exile.size shouldBe 3
        }
    }

    // CR 201.2a, 602.2b: the fourth card wasn't exiled, so its namesake is no legal target
    @Test
    fun thePilfererCantTargetASpellOfAnotherName() = scenario(players = 3) {
        bobsLibraryIsPilfered()
        carolCasts(Plain.shock, target = "bob")
        assertFails { alice.activates(pilferer, target = Plain.shock) }
    }

    // CR 607.2a: a card exiled some other way isn't exiled with it
    @Test
    fun thePilfererKnowsOnlyWhatItExiledItself() = scenario(players = 3) {
        alice.battlefield(pilferer, "Island", "Island")
        alice.exile(Plain.heal)
        carol.battlefield("Plains")
        carol.hand(Plain.heal)
        carolCasts(Plain.heal)
        assertFails { alice.activates(pilferer, target = Plain.heal) }
    }

    // CR 607.2a: every resolution of its heroic ability counts, the first one's cards too after a second
    @Test
    fun thePilfererRemembersEveryBatch() = scenario(players = 3) {
        alice.battlefield(pilferer, "Forest", "Forest", "Island", "Island")
        alice.hand(Plain.pump, Plain.growth)
        bob.library(Plain.heal, "Swamp", "Swamp")
        carol.library("Island", "Island", "Island")
        carol.battlefield("Plains")
        carol.hand(Plain.heal)
        alice.casts(Plain.pump, target = pilferer)
        playOut("bob")
        alice.casts(Plain.growth, target = pilferer)
        playOut("carol")
        expect {
            bob.exile.size shouldBe 3
            carol.exile.size shouldBe 3
        }
        carolCasts(Plain.heal)
        alice.activates(pilferer, target = Plain.heal)
        playOut()
        expect { carol.life shouldBe 20 }
    }

    // CR 607.2a, 400.7: a card that left exile isn't a card exiled with it any more
    @Test
    fun thePilfererForgetsACardThatLeftExile() = scenario(players = 3) {
        bobsLibraryIsPilfered()
        exiledBalmGoesToTheGraveyard()
        carolCasts(Plain.heal)
        assertFails { alice.activates(pilferer, target = Plain.heal) }
    }

    // CR 608.2b: it leaves exile with the ability on the Stack: the target is illegal, and the spell resolves
    @Test
    fun theSpellResolvesIfTheNamesakeLeavesExileFirst() = scenario(players = 3) {
        bobsLibraryIsPilfered()
        carolCasts(Plain.heal)
        alice.activates(pilferer, target = Plain.heal)
        exiledBalmGoesToTheGraveyard()
        playOut()
        expect {
            alice.graveyard has pilferer
            carol.life shouldBe 22
        }
    }

    // CR 608.2c, 611.2a, 514.2: Carol's tapped creature untaps under Alice's control with haste, attacks, and goes back as the turn ends
    @Test
    fun thePersuaderBorrowsAnotherCreature() = scenario(players = 3) {
        alice.battlefield(persuader, "Forest")
        alice.hand(Plain.pump)
        bob.battlefield(Plain.bear)
        bob.library("Island")
        carol.battlefield(Plain.ogre, tapped = true)
        alice.casts(Plain.pump, target = persuader)
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
        playOut(Plain.ogre)
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste.kind
            persuader.power shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, defender = "carol")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            carol.life shouldBe 17
            Plain.ogre.controller shouldBe carol.id
        }
    }

    // CR 701.9b, 601.2i: each opponent chooses a card of their own, before the spell that triggered it resolves
    @Test
    fun theAdeptMakesEachOpponentDiscard() = scenario(players = 3) {
        alice.battlefield(adept, "Forest")
        alice.hand(Plain.pump, "Forest")
        bob.hand("Island")
        carol.hand(Plain.bear, Plain.ogre)
        alice.casts(Plain.pump, target = adept)
        while (pending == null) allPass()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(Plain.bear)
        expect {
            bob.graveyard has "Island"
            carol.graveyard has Plain.bear
            carol.hand has Plain.ogre
            alice.hand has "Forest"
            state.stack.size shouldBe 1
        }
    }

    // CR 601.2f: a {1}{W} Aura for {W}; 303.4a: an Aura spell targets, so casting it on the Hero is heroic
    @Test
    fun theHeroOfThreadsTakesAnAuraForLess() = scenario {
        alice.battlefield(threads, "Plains")
        alice.hand(ballad)
        alice.casts(ballad, target = threads)
        playOut()
        expect {
            ballad.zone shouldBe Zone.Battlefield
            threads.counters(Plain.p1p1) shouldBe 1
            threads.power shouldBe 4
        }
    }

    // CR 107.3f: X is chosen as it is paid
    @Test
    fun theHeroOfTheGatePaysForCounters() = scenario {
        alice.battlefield(gate, "Forest", "Forest", "Forest")
        alice.hand(Plain.pump)
        alice.casts(Plain.pump, target = gate)
        resolveAll()
        may(true)
        answer(Answer.Number(2))
        playOut()
        expect {
            gate.counters(Plain.p1p1) shouldBe 2
            gate.power shouldBe 4
        }
    }

    // CR 118.12: paying is optional; not paid, no counters
    @Test
    fun theHeroOfTheGateNeedNotPay() = scenario {
        alice.battlefield(gate, "Forest", "Forest", "Forest")
        alice.hand(Plain.pump)
        alice.casts(Plain.pump, target = gate)
        resolveAll()
        may(false)
        playOut()
        expect {
            gate.counters(Plain.p1p1) shouldBe 0
            gate.power shouldBe 2
        }
    }

    // CR 701.20a, 401.4: only an enchantment card may be taken; the rest go to the bottom
    @Test
    fun theStargazerTakesAnEnchantment() = scenario {
        alice.battlefield(stargazer, "Forest")
        alice.hand(Plain.pump)
        alice.library(Plain.bear, Plain.charm, "Island", Plain.shock)
        alice.casts(Plain.pump, target = stargazer)
        resolveAll()
        assertFails { alice.chooses(Plain.bear) }
        alice.chooses(Plain.charm)
        playOut()
        expect {
            alice.hand has Plain.charm
            alice.library.names.first() shouldBe Plain.shock
            alice.library.names.toSet() shouldBe setOf(Plain.shock, Plain.bear, "Island")
        }
    }
}
