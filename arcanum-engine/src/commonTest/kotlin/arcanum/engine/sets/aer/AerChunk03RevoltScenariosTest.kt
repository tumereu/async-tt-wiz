package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 03 in play, revolt (CR 207.2c): the invented names carry the oracle text of Aid from the Cowl, Call for Unity, Decommission, Hidden
 * Herbalists, Renegade Rallier, Deadeye Harpooner, Greenwheel Liberator, Narnam Renegade and Solemn Recruit. The chunk's other cards play as
 * wordings already played and are parser tests only.
 */
class AerChunk03RevoltScenariosTest {
    private val gift = Cards.invent("Gift from the Undercroft", "{3}{G}{G}", "Enchantment",
        "Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, reveal the top card of your library. If it's a permanent card, you may put it onto the battlefield. Otherwise, you may put it on the bottom of your library.")
    private val rally = Cards.invent("Rally the Districts", "{3}{W}{W}", "Enchantment", """
        Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, put a unity counter on this enchantment.
        Creatures you control get +1/+1 for each unity counter on this enchantment.
    """)
    private val strip = Cards.invent("Strip for Scrap", "{2}{W}", "Instant", """
        Destroy target artifact or enchantment.
        Revolt — If a permanent left the battlefield under your control this turn, you gain 3 life.
    """)
    private val gardeners = Cards.invent("Secluded Gardeners", "{1}{G}", "Creature — Human Druid",
        "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, add {G}{G}.", "2/2")
    private val regrouper = Cards.invent("Outlaw Regrouper", "{1}{G}{W}", "Creature — Human Warrior",
        "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, return target permanent card with mana value 2 or less from your graveyard to the battlefield.", "3/2")
    private val lancer = Cards.invent("Keeneyed Lancer", "{2}{W}", "Creature — Dwarf Warrior",
        "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, destroy target tapped creature an opponent controls.", "2/2")
    private val emancipator = Cards.invent("Millwheel Emancipator", "{1}{G}", "Creature — Elf Warrior",
        "Revolt — This creature enters with two +1/+1 counters on it if a permanent left the battlefield under your control this turn.", "2/1")
    private val outlaw = Cards.invent("Thornwood Outlaw", "{G}", "Creature — Elf Warrior", """
        Deathtouch
        Revolt — This creature enters with a +1/+1 counter on it if a permanent left the battlefield under your control this turn.
    """, "1/2")
    private val enlistee = Cards.invent("Somber Enlistee", "{1}{W}{W}", "Creature — Dwarf Warrior", """
        Double strike
        Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, put a +1/+1 counter on this creature.
    """, "2/2")

    private val cub = Cards.invent("Aer03 Moss Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Aer03 Harbor Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val hawk = Cards.invent("Aer03 Cliff Hawk", "{1}{W}", "Creature — Bird", "", "1/1")
    private val lantern = Cards.invent("Aer03 Tin Lantern", "{1}", "Artifact")
    private val cut = Cards.invent("Aer03 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val lure = Cards.invent("Aer03 Lasting Lure", "{U}", "Instant", "Gain control of target creature.")
    private val slip = Cards.invent("Aer03 Brief Absence", "{W}", "Instant", "Exile target creature you control, then return that card to the battlefield under its owner's control.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val unity = CounterKind.Named("unity")
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }

    /** Alice loses her Cub and goes to her end step, where the Gift's trigger reveals [top]. */
    private fun Scenario.giftReveals(top: String) {
        alice.battlefield(gift, cub, "Swamp")
        alice.hand(cut)
        alice.library(top, "Island")
        alice.casts(cut, target = cub)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
    }

    // ---- Gift from the Undercroft (Aid from the Cowl)

    /** The Ox revealed is put onto the battlefield: nothing more is asked. */
    // CR 608.2c, 110.4b
    @Test
    fun giftPutsAPermanentCardOntoTheBattlefield() = scenario {
        giftReveals(ox)
        may(true)
        quiet()
        expect {
            alice.battlefield has ox
            alice.library.names shouldBe listOf("Island")
        }
    }

    /** Alice doesn't want the Ox on the battlefield: she may put it on the bottom, and does. */
    // CR 608.2c (rulings register: "Otherwise" after "you may put it" is every card not put there)
    @Test
    fun giftOffersTheBottomForADeclinedPermanentCard() = scenario {
        giftReveals(ox)
        may(false)
        may(true)
        quiet()
        expect { alice.library.names shouldBe listOf("Island", ox) }
    }

    /** An instant can't be put onto the battlefield: only the bottom is offered, and declined the card stays on top. */
    // CR 110.4b, 608.2c
    @Test
    fun giftLeavesADeclinedInstantOnTop() = scenario {
        giftReveals(slip)
        may(false)
        quiet()
        expect {
            alice.library.names shouldBe listOf(slip, "Island")
            alice.battlefield lacks slip
        }
    }

    // ---- Rally the Districts (Call for Unity)

    /** The second unity counter makes Alice's Ox 5/5; Bob's Hawk stays 1/1. */
    // CR 603.4, 613.4c
    @Test
    fun rallyGrowsItsControllersCreatures() = scenario {
        alice.battlefield(rally, counters = listOf(unity to 1))
        alice.battlefield(ox, cub, "Swamp")
        alice.hand(cut)
        bob.battlefield(hawk)
        expect { ox.power shouldBe 4 }
        alice.casts(cut, target = cub)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            rally.counters(unity) shouldBe 2
            ox.power shouldBe 5
            ox.toughness shouldBe 5
            hawk.power shouldBe 1
        }
    }

    // ---- Strip for Scrap (Decommission)

    /** Alice's own Lantern, destroyed by the first sentence, has left by the time the second one looks. */
    // CR 608.2c (instructions in the order written)
    @Test
    fun stripCountsTheArtifactItDestroyed() = scenario {
        alice.battlefield(lantern, "Plains", "Plains", "Plains")
        alice.hand(strip)
        alice.casts(strip, target = lantern)
        resolveAll()
        expect {
            alice.graveyard has lantern
            alice.life shouldBe 23
        }
    }

    /** Bob's Lantern left under Bob's control: Alice gains nothing. */
    // CR 608.2c
    @Test
    fun stripGainsNothingForAnOpponentsArtifact() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(strip)
        bob.battlefield(lantern)
        alice.casts(strip, target = lantern)
        resolveAll()
        expect {
            bob.graveyard has lantern
            alice.life shouldBe 20
        }
    }

    // ---- Secluded Gardeners (Hidden Herbalists)

    /** The trigger uses the Stack, and its {G}{G} casts a Cub without a land. */
    // CR 605.1b (not a mana ability: it doesn't trigger from mana), 106.4
    @Test
    fun gardenersManaComesFromTheStackAndCastsASpell() = scenario {
        alice.battlefield(hawk, "Swamp", "Forest", "Forest")
        alice.hand(cut, gardeners, cub)
        alice.casts(cut, target = hawk)
        resolveAll()
        alice.casts(gardeners)
        allPass()
        assertEquals(1, state.stack.size)
        assertEquals(0, alice.pool.size)
        allPass()
        assertEquals(2, alice.pool.size)
        alice.casts(cub)
        resolveAll()
        assertEquals(0, alice.pool.size)
        expect { alice.battlefield has cub }
    }

    // ---- Outlaw Regrouper (Renegade Rallier)

    /** The Cub that just died and the land card can come back; the mana value 3 Ox and the instant can't, nor can Bob's Hawk. */
    // CR 110.4b, 202.3a, 115.1
    @Test
    fun regrouperReturnsACheapPermanentCard() = scenario {
        alice.battlefield(cub, "Swamp", "Forest", "Plains", "Plains")
        alice.hand(cut, regrouper)
        alice.graveyard(ox, "Mountain")
        bob.graveyard(hawk)
        alice.casts(cut, target = cub)
        resolveAll()
        alice.casts(regrouper)
        resolveAll()
        assertEquals(setOf(target(cub), target("Mountain")), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target("Mountain"))))
        resolveAll()
        quiet()
        expect {
            alice.battlefield has "Mountain"
            "Mountain".tapped shouldBe false
            alice.graveyard has cub
        }
    }

    // ---- Keeneyed Lancer (Deadeye Harpooner)

    /** Tapped creatures of either opponent are legal targets, Alice's own tapped Cub and Carol's untapped Outlaw aren't. */
    // CR 603.4, 115.1
    @Test
    fun lancerDestroysATappedCreatureOfAnyOpponent() = scenario(players = 3) {
        alice.battlefield(lantern, enlistee, "Swamp", "Plains", "Plains", "Plains")
        alice.battlefield(cub, tapped = true)
        alice.hand(cut, lancer)
        bob.battlefield(hawk, tapped = true)
        carol.battlefield(ox, tapped = true)
        carol.battlefield(outlaw)
        alice.casts(cut, target = enlistee)
        resolveAll()
        alice.casts(lancer)
        resolveAll()
        assertEquals(setOf(target(hawk), target(ox)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        quiet()
        expect {
            carol.graveyard has ox
            bob.battlefield has hawk
        }
    }

    /** Only a creature of Bob's left this turn: the Lancer doesn't trigger. */
    // CR 603.4
    @Test
    fun lancerDoesNotTriggerForAnOpponentsDeparture() = scenario {
        alice.battlefield("Swamp", "Plains", "Plains", "Plains")
        alice.hand(cut, lancer)
        bob.battlefield(hawk, tapped = true)
        bob.battlefield(cub)
        alice.casts(cut, target = cub)
        resolveAll()
        alice.casts(lancer)
        allPass()
        quiet()
        expect {
            alice.battlefield has lancer
            bob.battlefield has hawk
        }
    }

    // ---- Millwheel Emancipator (Greenwheel Liberator)

    /** Bob's Ox, taken by Alice, dies: it left under her control, whoever owns it. */
    // CR 603.10a (its controller as it last existed on the battlefield), 614.1c, 614.12
    @Test
    fun emancipatorCountsAStolenCreature() = scenario(players = 3) {
        alice.battlefield("Island", "Swamp", "Forest", "Forest")
        alice.hand(lure, cut, emancipator)
        bob.battlefield(ox)
        alice.casts(lure, target = ox)
        resolveAll()
        alice.casts(cut, target = ox)
        resolveAll()
        alice.casts(emancipator)
        resolveAll()
        expect {
            bob.graveyard has ox
            emancipator.counters(p1p1) shouldBe 2
            emancipator.power shouldBe 4
        }
    }

    /** Alice's Ox, taken by Bob, dies: it goes to her graveyard but left under Bob's control. */
    // CR 603.10a, 614.12
    @Test
    fun emancipatorDoesNotCountACreatureAnOpponentTook() = scenario(players = 3) {
        alice.battlefield(ox, "Swamp", "Forest", "Forest")
        alice.hand(cut, emancipator)
        bob.battlefield("Island")
        bob.hand(lure)
        alice.passes()
        bob.casts(lure, target = ox)
        resolveAll()
        alice.casts(cut, target = ox)
        resolveAll()
        alice.casts(emancipator)
        resolveAll()
        expect {
            alice.graveyard has ox
            emancipator.counters(p1p1) shouldBe 0
        }
    }

    // ---- Thornwood Outlaw (Narnam Renegade)

    /** Exiled and returned, the Outlaw has itself left the battlefield this turn when it enters again. */
    // CR 400.7, 608.2c, 614.12
    @Test
    fun outlawCountsItsOwnDeparture() = scenario {
        alice.battlefield(outlaw, "Plains")
        alice.hand(slip)
        alice.casts(slip, target = outlaw)
        resolveAll()
        expect {
            alice.battlefield has outlaw
            outlaw.counters(p1p1) shouldBe 1
            outlaw.toughness shouldBe 3
        }
    }

    // ---- Somber Enlistee (Solemn Recruit)

    /** The counter of turn 1's end step counts in both of turn 3's combat damage steps. */
    // CR 702.4b, 603.4, 613.4c
    @Test
    fun enlisteeStrikesTwiceWithItsCounter() = scenario {
        alice.battlefield(enlistee, cub, "Swamp")
        alice.hand(cut)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.casts(cut, target = cub)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { enlistee.counters(p1p1) shouldBe 1 }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(enlistee)
        advanceTo(TurnStep.EndOfCombat, turn = 3)
        expect { bob.life shouldBe 14 }
    }
}
