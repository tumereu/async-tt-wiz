package arcanum.engine.sets.aer

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 10 in play: the invented names carry the oracle text of Implement of Malice, Implement of Examination, Implement of Improvement,
 * Rishkar's Expertise, Sram, Senior Edificer, Aeronaut Admiral, Inspiring Statuary, Merchant's Dockhand, Tezzeret's Simulacrum, Midnight
 * Entourage, Frontline Rebel, Maulfist Revolutionary and Skyship Plunderer. Rogue Refiner and Reservoir Walker play as wordings already played
 * and are parser tests only.
 */
class AerChunk10DrawLifeCountersScenariosTest {
    private val cruelty = Cards.invent("Instrument of Cruelty", "{2}", "Artifact", """
        {B}, Sacrifice this artifact: Target player discards a card. Activate only as a sorcery.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val scrutiny = Cards.invent("Instrument of Scrutiny", "{3}", "Artifact", """
        {U}, Sacrifice this artifact: Draw a card.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val betterment = Cards.invent("Instrument of Betterment", "{1}", "Artifact", """
        {W}, Sacrifice this artifact: You gain 2 life.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val oshka = Cards.invent("Elder Oshka's Expertise", "{4}{G}{G}", "Sorcery", """
        Draw cards equal to the greatest power among creatures you control.
        You may cast a spell with mana value 5 or less from your hand without paying its mana cost.
    """)
    private val torvald = Cards.invent("Torvald, Master Edificer", "{1}{W}", "Legendary Creature — Dwarf Advisor",
        "Whenever you cast an Aura, Equipment, or Vehicle spell, draw a card.", "2/2")
    private val commodore = Cards.invent("Skyway Commodore", "{3}{W}", "Creature — Human Pilot", """
        Flying
        Vehicles you control have flying.
    """, "3/1")
    private val colonnade = Cards.invent("Rousing Colonnade", "{3}", "Artifact",
        "Nonartifact spells you cast have improvise. (Your artifacts can help cast those spells. Each artifact you tap after you're done activating mana abilities pays for {1}.)")
    private val stevedore = Cards.invent("Trader's Stevedore", "{1}", "Artifact Creature — Construct",
        "{3}{U}, {T}, Tap X untapped artifacts you control: Look at the top X cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.", "1/2")
    private val likeness = Cards.invent("Overseer's Likeness", "{3}", "Artifact Creature — Golem",
        "{T}: Target opponent loses 1 life. If you control a Tezzeret planeswalker, that player loses 3 life instead.", "2/3")
    private val retinue = Cards.invent("Twilight Retinue", "{2}{B}{B}", "Creature — Aetherborn Rogue", """
        Other Aetherborn you control get +1/+1.
        Whenever this creature or another Aetherborn you control dies, you draw a card and you lose 1 life.
    """, "3/3")
    private val firebrand = Cards.invent("Barricade Firebrand", "{2}{R}", "Creature — Human Warrior",
        "This creature attacks each combat if able.", "3/3")
    private val insurgent = Cards.invent("Ironfist Insurgent", "{1}{G}{G}", "Creature — Human Warrior", """
        Trample
        When this creature enters or dies, for each kind of counter on target permanent or player, give that permanent or player another counter of that kind.
    """, "3/3")
    private val marauder = Cards.invent("Cloudhull Marauder", "{1}{U}", "Creature — Human Pirate", """
        Flying
        Whenever this creature deals combat damage to a player, for each kind of counter on target permanent or player, give that permanent or player another counter of that kind.
    """, "2/1")

    private val cub = Cards.invent("Aer10 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val ox = Cards.invent("Aer10 Harbor Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Aer10 Ridge Boar", "{3}{G}", "Creature — Boar", "", "4/4")
    private val wurm = Cards.invent("Aer10 Gorge Wurm", "{4}{G}", "Creature — Wurm", "", "5/5")
    private val titan = Cards.invent("Aer10 Canopy Titan", "{5}{G}", "Creature — Giant", "", "6/6")
    private val brute = Cards.invent("Aer10 Rival Brute", "{6}{R}", "Creature — Giant", "", "7/7")
    private val hawk = Cards.invent("Aer10 Cliff Hawk", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val kin = Cards.invent("Aer10 Salon Guest", "{B}", "Creature — Aetherborn", "", "1/1")
    private val cousin = Cards.invent("Aer10 Salon Host", "{1}{B}", "Creature — Aetherborn", "", "2/2")
    private val stranger = Cards.invent("Aer10 Rival Host", "{1}{B}", "Creature — Aetherborn", "", "2/2")
    private val mite = Cards.invent("Aer10 Copper Mite", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val lantern = Cards.invent("Aer10 Tin Lantern", "{1}", "Artifact")
    private val cog = Cards.invent("Aer10 Copper Cog", "{1}", "Artifact")
    private val trinket = Cards.invent("Aer10 Glass Trinket", "{1}", "Artifact")
    private val relic = Cards.invent("Aer10 Dull Relic", "{1}", "Artifact")
    private val rivalGear = Cards.invent("Aer10 Rival Gear", "{1}", "Artifact")
    private val wain = Cards.invent("Aer10 Hay Wain", "{2}", "Artifact — Vehicle",
        "Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)", "3/3")
    private val rivalWain = Cards.invent("Aer10 Rival Wain", "{2}", "Artifact — Vehicle",
        "Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)", "3/3")
    private val blade = Cards.invent("Aer10 Short Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val rivalBlade = Cards.invent("Aer10 Rival Blade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val mantle = Cards.invent("Aer10 Moss Mantle", "{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val courser = Cards.invent("Aer10 Grove Courser", "{2}{G}", "Enchantment Creature — Horse", """
        Bestow {3}{G}
        Enchanted creature gets +2/+2.
    """, "2/2")
    private val overseer = Cards.invent("Aer10 Quiet Overseer", "{3}", "Legendary Planeswalker — Tezzeret", "[+1]: You gain 1 life.", loyalty = "4")
    private val surge = Cards.invent("Aer10 Rising Surge", "{X}{G}", "Sorcery", "You gain X life.")
    private val cut = Cards.invent("Aer10 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val jab = Cards.invent("Aer10 Spark Jab", "{R}", "Instant", "Aer10 Spark Jab deals 1 damage to any target.")
    private val shatter = Cards.invent("Aer10 Loud Shatter", "{R}", "Instant", "Destroy target artifact.")
    private val fell = Cards.invent("Aer10 Last Verdict", "{B}", "Instant", "Destroy target planeswalker.")
    private val heist = Cards.invent("Aer10 Lasting Heist", "{U}", "Instant", "Gain control of target artifact.")
    private val reckoning = Cards.invent("Aer10 Wild Reckoning", "{G}", "Sorcery", "Destroy all creatures.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")
    private val loyalty = CounterKind.Loyalty

    /** Nothing is asked and nothing waits on the Stack. */
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }
    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { id -> state.obj(id)?.let { nameOf(it) } }.toSet()

    // ---- Instrument of Cruelty, of Scrutiny and of Betterment (Implement of Malice, of Examination, of Improvement)

    /** Sacrificed as a cost, the Instrument's own trigger goes on the Stack above the ability: Alice draws first, and then discards that card. */
    // CR 602.2b, 601.2h (the cost is paid first), 603.3, 608.1 (the last put on the Stack resolves first)
    @Test
    fun crueltyDrawsBeforeItsDiscard() = scenario {
        alice.battlefield(cruelty, "Swamp")
        alice.library("Island", "Forest")
        alice.activates(cruelty, target = "alice")
        expect {
            alice.graveyard has cruelty
            stack.size shouldBe 2
        }
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Island")
            stack.size shouldBe 1
        }
        allPass()
        quiet()
        expect {
            alice.hand.isEmpty()
            alice.graveyard has "Island"
        }
    }

    /** Carol is the target and picks the card herself; Bob keeps his hand. */
    // CR 701.9b
    @Test
    fun crueltysTargetChoosesTheCard() = scenario(players = 3) {
        alice.battlefield(cruelty, "Swamp")
        alice.library("Island", "Island")
        bob.hand("Plains", "Swamp")
        carol.hand("Forest", "Mountain")
        alice.activates(cruelty, target = "carol")
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses("Mountain")
        quiet()
        expect {
            carol.hand.names shouldBe listOf("Forest")
            carol.graveyard has "Mountain"
            bob.hand.size shouldBe 2
            alice.hand.size shouldBe 1
        }
    }

    // CR 602.5d: Alice has priority in Bob's main phase, but couldn't cast a sorcery
    @Test
    fun crueltyWaitsForItsControllersMainPhase() = scenario {
        alice.battlefield(cruelty, "Swamp")
        bob.hand("Plains")
        turn(number = 2, active = bob, priority = alice)
        assertFailsWith<IllegalArgumentException> { alice.activates(cruelty, target = "bob") }
        expect { alice.battlefield has cruelty }
    }

    /** Two draws, one from each ability, resolving one after the other. */
    // CR 603.3, 121.2
    @Test
    fun scrutinyDrawsTwiceInAll() = scenario {
        alice.battlefield(scrutiny, "Island")
        alice.library("Forest", "Swamp", "Plains")
        alice.activates(scrutiny)
        expect { alice.hand.isEmpty() }
        allPass()
        expect { alice.hand.names shouldBe listOf("Forest") }
        allPass()
        quiet()
        expect {
            alice.hand has "Swamp"
            alice.library.names shouldBe listOf("Plains")
        }
    }

    /** Destroyed, not sacrificed for its ability: Alice draws and gains no life. */
    // CR 603.6c, 700.4 (from the battlefield, however it got to the graveyard)
    @Test
    fun bettermentDestroyedOnlyDraws() = scenario {
        alice.battlefield(betterment, "Mountain")
        alice.hand(shatter)
        alice.library("Forest", "Forest")
        alice.casts(shatter, target = betterment)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has betterment
            alice.hand.names shouldBe listOf("Forest")
            alice.life shouldBe 20
        }
    }

    /** Bob took Alice's Instrument: he gains the life and draws the card, though it goes to Alice's graveyard. */
    // CR 109.5, 603.3a, 603.10a (its last controller), 404.1 (its owner's graveyard)
    @Test
    fun bettermentServesWhoeverControlledIt() = scenario(players = 3) {
        alice.battlefield(betterment)
        alice.library("Forest", "Forest")
        bob.battlefield("Island", "Plains")
        bob.hand(heist)
        bob.library("Swamp", "Swamp")
        turn(number = 2, active = bob)
        bob.casts(heist, target = betterment)
        resolveAll()
        expect { betterment.controller shouldBe bob.id }
        bob.activates(betterment)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has betterment
            bob.life shouldBe 22
            bob.hand.names shouldBe listOf("Swamp")
            alice.life shouldBe 20
            alice.hand.isEmpty()
        }
    }

    // ---- Elder Oshka's Expertise (Rishkar's Expertise)

    /**
     * Alice's greatest power is her Ox's 3 (Bob's Brute doesn't count), so she draws three cards, and the Wurm among them can be cast at once. The
     * land and the Titan with mana value 6 can't.
     */
    // CR 608.2h, 608.2c (in the order written: the drawn cards are in her hand by then), 608.2g, 202.3, 305.1
    @Test
    fun oshkaCastsACardItJustDrew() = scenario {
        alice.battlefield(cub, ox, *Array(6) { "Forest" })
        alice.hand(oshka, boar)
        alice.library(wurm, "Island", titan, "Swamp")
        bob.battlefield(brute)
        alice.casts(oshka)
        resolveAll()
        assertEquals(setOf<String?>(boar, wurm), offered())
        alice.chooses(wurm)
        assertNull(pending)
        expect {
            wurm.zone shouldBe Zone.Stack
            alice.graveyard has oshka
        }
        resolveAll()
        quiet()
        expect {
            alice.battlefield has wurm
            alice.hand.size shouldBe 3
            alice.hand has boar
            alice.hand has "Island"
            alice.hand has titan
            alice.library.names shouldBe listOf("Swamp")
        }
    }

    /** Without a creature Alice draws nothing; the second sentence still offers a spell, which she declines. */
    // CR 107.1, 608.2c, 608.2d
    @Test
    fun oshkaWithoutACreatureStillOffersASpell() = scenario {
        alice.battlefield(*Array(6) { "Forest" })
        alice.hand(oshka, cub)
        alice.library("Island", "Swamp")
        alice.casts(oshka)
        resolveAll()
        assertEquals(setOf<String?>(cub), offered())
        alice.chooses()
        quiet()
        expect {
            alice.hand.names shouldBe listOf(cub)
            alice.library.size shouldBe 2
        }
    }

    /** Three more Forests don't help: X is 0 for a spell cast without paying its mana cost. */
    // CR 107.3b, 202.3e
    @Test
    fun oshkaCastsAnXSpellWithXZero() = scenario {
        alice.battlefield(*Array(9) { "Forest" })
        alice.hand(oshka, surge)
        alice.casts(oshka)
        resolveAll()
        alice.chooses(surge)
        assertNull(pending)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has surge
            alice.life shouldBe 20
        }
    }

    // ---- Torvald, Master Edificer (Sram, Senior Edificer)

    /** The Aura, the Equipment and the Vehicle each draw a card, before the spell itself resolves; the Cub draws nothing. */
    // CR 601.2i, 603.3
    @Test
    fun torvaldDrawsForAurasEquipmentAndVehicles() = scenario {
        alice.battlefield(torvald, *Array(5) { "Forest" })
        alice.hand(mantle, blade, wain, cub)
        alice.library("Island", "Island", "Island", "Swamp")
        alice.casts(mantle, target = torvald)
        allPass()
        expect {
            alice.hand has "Island"
            mantle.zone shouldBe Zone.Stack
        }
        resolveAll()
        alice.casts(blade)
        resolveAll()
        alice.casts(wain)
        resolveAll()
        alice.casts(cub)
        resolveAll()
        quiet()
        expect {
            alice.battlefield has cub
            alice.hand.names shouldBe listOf("Island", "Island", "Island")
            alice.library.names shouldBe listOf("Swamp")
        }
    }

    // CR 702.103b: cast bestowed, it is an Aura spell
    @Test
    fun torvaldDrawsForABestowedCreatureCard() = scenario {
        alice.battlefield(torvald, *Array(4) { "Forest" })
        alice.hand(courser)
        alice.library("Island", "Island")
        alice.casts(courser, way = alternativeOf(courser, Keyword.Bestow.Kind), target = torvald)
        resolveAll()
        quiet()
        expect {
            alice.hand.names shouldBe listOf("Island")
            torvald.power shouldBe 4
        }
    }

    // CR 702.103a: cast for its mana cost, the same card is a creature spell and no Aura
    @Test
    fun torvaldIgnoresTheSameCardCastAsACreature() = scenario {
        alice.battlefield(torvald, *Array(3) { "Forest" })
        alice.hand(courser)
        alice.library("Island", "Island")
        alice.casts(courser)
        resolveAll()
        quiet()
        expect {
            alice.battlefield has courser
            alice.hand.isEmpty()
        }
    }

    // CR 109.5
    @Test
    fun torvaldIgnoresAnOpponentsEquipment() = scenario {
        alice.battlefield(torvald)
        alice.library("Island", "Island")
        bob.battlefield("Plains")
        bob.hand(rivalBlade)
        turn(number = 2, active = bob)
        bob.casts(rivalBlade)
        resolveAll()
        quiet()
        expect {
            bob.battlefield has rivalBlade
            alice.hand.isEmpty()
        }
    }

    // ---- Skyway Commodore (Aeronaut Admiral)

    /** Alice's Wain has flying even uncrewed, Bob's has none; crewed and attacking, it can be blocked by his Hawk but not his Ox. */
    // CR 611.3a, 301.7, 702.9b, 509.1b
    @Test
    fun commodoresVehicleFliesPastGroundCreatures() = scenario {
        alice.battlefield(commodore, wain, cub)
        bob.battlefield(rivalWain, ox, hawk)
        expect {
            wain hasKeyword Keyword.Flying.kind
            rivalWain lacksKeyword Keyword.Flying.kind
            cub lacksKeyword Keyword.Flying.kind
        }
        alice.activates(wain, choosing = listOf(cub))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wain)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to wain) }
        bob.blocks(hawk to wain)
    }

    /** With the Commodore destroyed after attackers are declared, the Wain is on the ground when Bob blocks. */
    // CR 611.3a (only while the Commodore is on the battlefield), 509.1b
    @Test
    fun commodoresVehicleLandsWhenItLeaves() = scenario {
        alice.battlefield(commodore, wain, cub, "Swamp")
        alice.hand(cut)
        bob.battlefield(ox)
        alice.activates(wain, choosing = listOf(cub))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wain)
        alice.casts(cut, target = commodore)
        resolveAll()
        expect { wain lacksKeyword Keyword.Flying.kind }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to wain)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    // ---- Rousing Colonnade (Inspiring Statuary)

    /** The Colonnade itself, a Lantern and a Mite that came this turn pay the Boar's {3}. */
    // CR 702.126a, 302.6 (improvise isn't a {T} ability, so a summoning-sick artifact creature can be tapped for it)
    @Test
    fun colonnadesArtifactsPayGenericMana() = scenario {
        alice.battlefield(colonnade, lantern, "Forest")
        alice.battlefield(mite, sick = true)
        alice.hand(boar)
        alice.casts(boar, paying = listOf("Forest", colonnade, lantern, mite))
        resolveAll()
        quiet()
        expect {
            alice.battlefield has boar
            colonnade.tapped shouldBe true
            lantern.tapped shouldBe true
            mite.tapped shouldBe true
        }
    }

    // CR 702.126a: "for each generic mana": the {G} has to be mana
    @Test
    fun colonnadesArtifactsCantPayColoredMana() = scenario {
        alice.battlefield(colonnade, lantern, cog)
        alice.hand(cub)
        alice.casts(cub)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 702.126a, 301.1: an artifact creature spell is an artifact spell and gets no improvise
    @Test
    fun colonnadeLeavesOutArtifactCreatureSpells() = scenario {
        alice.battlefield(colonnade, lantern, cog)
        alice.hand(mite)
        alice.casts(mite)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 109.5: "spells you cast": Bob's artifacts don't help Bob
    @Test
    fun colonnadeDoesNothingForAnOpponent() = scenario {
        alice.battlefield(colonnade)
        bob.battlefield(rivalGear, lantern, cog, "Forest")
        bob.hand(boar)
        turn(number = 2, active = bob)
        bob.casts(boar)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // ---- Trader's Stevedore (Merchant's Dockhand)

    /** Three other artifacts tapped: Alice sees three cards, keeps the Swamp and puts the others under her library in the order she picks. */
    // CR 107.3a, 602.2b, 401.4
    @Test
    fun stevedoreLooksAtACardForEachArtifact() = scenario {
        alice.battlefield(stevedore, lantern, cog, trinket, *Array(4) { "Island" })
        alice.library("Forest", "Swamp", "Mountain", "Plains")
        alice.activates(stevedore, x = 3, choosing = listOf(lantern, cog, trinket))
        expect {
            stevedore.tapped shouldBe true
            lantern.tapped shouldBe true
            cog.tapped shouldBe true
            trinket.tapped shouldBe true
        }
        resolveAll()
        assertEquals(setOf<String?>("Forest", "Swamp", "Mountain"), offered())
        alice.chooses("Swamp")
        alice.chooses("Mountain", "Forest")
        quiet()
        expect {
            alice.hand.names shouldBe listOf("Swamp")
            alice.library.names shouldBe listOf("Plains", "Mountain", "Forest")
        }
    }

    /** Only Alice's untapped artifacts are offered: not her tapped Relic, not Bob's Gear, not the Stevedore tapped by its own {T}. */
    // CR 118.3, 602.2b, 601.2h (audit, a false alarm: the model's cost names no controller, but a player taps only what they control)
    @Test
    fun stevedoreTapsOnlyItsControllersUntappedArtifacts() = scenario {
        alice.battlefield(stevedore, lantern, cog, trinket, *Array(4) { "Island" })
        alice.battlefield(relic, tapped = true)
        alice.library("Forest", "Swamp", "Mountain")
        bob.battlefield(rivalGear)
        alice.activates(stevedore, x = 2)
        assertEquals(setOf<String?>(lantern, cog, trinket), offered())
        alice.chooses(lantern, trinket)
        paySuggested()
        resolveAll()
        assertEquals(setOf<String?>("Forest", "Swamp"), offered())
        alice.chooses("Forest")
        quiet()
        expect {
            cog.tapped shouldBe false
            trinket.tapped shouldBe true
            alice.hand.names shouldBe listOf("Forest")
            alice.library.names shouldBe listOf("Mountain", "Swamp")
        }
    }

    // CR 118.3: with two other artifacts X can't be 3
    @Test
    fun stevedoreCantCountItself() = scenario {
        alice.battlefield(stevedore, lantern, cog, *Array(4) { "Island" })
        alice.library("Forest", "Swamp", "Mountain")
        assertFailsWith<IllegalArgumentException> { alice.activates(stevedore, x = 3, choosing = listOf(stevedore, lantern, cog)) }
    }

    // ---- Overseer's Likeness (Tezzeret's Simulacrum)

    /** A Tezzeret under Bob's control doesn't count for Alice. */
    // CR 109.5
    @Test
    fun likenessTakesOneLifeWithoutYourTezzeret() = scenario(players = 3) {
        alice.battlefield(likeness)
        bob.battlefield(overseer, counters = listOf(loyalty to 4))
        alice.activates(likeness, target = "carol")
        resolveAll()
        quiet()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
    }

    // CR 608.2c ("instead": 3, not 1 and then 3)
    @Test
    fun likenessTakesThreeLifeWithYourTezzeret() = scenario {
        alice.battlefield(likeness)
        alice.battlefield(overseer, counters = listOf(loyalty to 4))
        alice.activates(likeness, target = "bob")
        resolveAll()
        quiet()
        expect { bob.life shouldBe 17 }
    }

    /** Alice's Tezzeret is destroyed in response: only 1 life is lost. */
    // CR 608.2h (checked as the ability resolves)
    @Test
    fun likenessChecksForTezzeretAsItResolves() = scenario {
        alice.battlefield(likeness, "Swamp")
        alice.battlefield(overseer, counters = listOf(loyalty to 4))
        alice.hand(fell)
        alice.activates(likeness, target = "bob")
        alice.casts(fell, target = overseer)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has overseer
            bob.life shouldBe 19
        }
    }

    // ---- Twilight Retinue (Midnight Entourage)

    /** Alice's other Aetherborn get +1/+1; the Retinue itself, her Ox and Bob's Aetherborn don't. */
    // CR 613.4c
    @Test
    fun retinueHelpsYourOtherAetherborn() = scenario {
        alice.battlefield(retinue, kin, ox)
        bob.battlefield(stranger)
        expect {
            kin.power shouldBe 2
            kin.toughness shouldBe 2
            retinue.power shouldBe 3
            ox.power shouldBe 3
            stranger.power shouldBe 2
        }
    }

    /** All creatures destroyed at once: the Retinue sees itself and Alice's two other Aetherborn die, not the Ox nor Bob's Aetherborn. */
    // CR 603.10a, 603.2c
    @Test
    fun retinueSeesAetherbornDieTogetherWithIt() = scenario {
        alice.battlefield(retinue, kin, cousin, ox, "Forest")
        alice.hand(reckoning)
        alice.library(*Array(5) { "Island" })
        bob.battlefield(stranger)
        alice.casts(reckoning)
        resolveAll()
        quiet()
        expect {
            alice.battlefield.names shouldBe listOf("Forest")
            alice.hand.size shouldBe 3
            alice.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    /** The damaged Kin outlives the Retinue only until state-based actions are checked: it dies after the Retinue left, so only one card. */
    // CR 704.3, 704.5g, 603.10a (the Retinue was no longer on the battlefield just before the Kin died)
    @Test
    fun retinueMissesTheKinThatDiesAfterIt() = scenario {
        alice.battlefield(retinue, kin, "Mountain", "Swamp")
        alice.hand(jab, cut)
        alice.library(*Array(4) { "Island" })
        alice.casts(jab, target = kin)
        resolveAll()
        expect { alice.battlefield has kin }
        alice.casts(cut, target = retinue)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has retinue
            alice.graveyard has kin
            alice.hand.size shouldBe 1
            alice.life shouldBe 19
        }
    }

    // ---- Barricade Firebrand (Frontline Rebel)

    /** It must attack, but Alice picks whom. */
    // CR 508.1d, 508.1b
    @Test
    fun firebrandAttacksAnyOpponent() = scenario(players = 3) {
        alice.battlefield(firebrand)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        alice.attacks(firebrand, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // CR 508.1a, 302.6: "if able": it came this turn, so nothing requires it
    @Test
    fun firebrandStaysHomeWhileSummoningSick() = scenario {
        alice.battlefield(firebrand, sick = true)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            firebrand.tapped shouldBe false
            bob.life shouldBe 20
        }
    }

    // ---- Ironfist Insurgent (Maulfist Revolutionary)

    /** Carol gets one more poison and one more energy counter; Bob's poison stays. */
    // CR 122.1, 115.1
    @Test
    fun insurgentGivesAPlayerOneMoreOfEachKind() = scenario(players = 3) {
        alice.battlefield(*Array(3) { "Forest" })
        alice.hand(insurgent)
        bob.counters(CounterKind.Poison, 1)
        carol.counters(CounterKind.Poison, 2)
        carol.counters(CounterKind.Energy, 1)
        alice.casts(insurgent)
        resolveAll()
        targets("carol")
        resolveAll()
        quiet()
        expect {
            carol.counters(CounterKind.Poison) shouldBe 3
            carol.counters(CounterKind.Energy) shouldBe 2
            bob.counters(CounterKind.Poison) shouldBe 1
        }
    }

    /** One more of each kind, not one for each counter. */
    // CR 122.1
    @Test
    fun insurgentGivesAPermanentOneMoreOfEachKind() = scenario {
        alice.battlefield(*Array(3) { "Forest" })
        alice.battlefield(ox, counters = listOf(p1p1 to 2, charge to 1))
        alice.hand(insurgent)
        alice.casts(insurgent)
        resolveAll()
        targets(ox)
        resolveAll()
        quiet()
        expect {
            ox.counters(p1p1) shouldBe 3
            ox.counters(charge) shouldBe 2
            ox.power shouldBe 6
        }
    }

    /** As it dies it triggers again; the card in the graveyard is no permanent and can't be the target. Alice's planeswalker gets a loyalty counter. */
    // CR 603.10a, 110.1, 306.5b
    @Test
    fun insurgentsDeathAddsALoyaltyCounter() = scenario {
        alice.battlefield(insurgent, "Swamp")
        alice.battlefield(overseer, counters = listOf(loyalty to 4))
        alice.hand(cut)
        alice.casts(cut, target = insurgent)
        resolveAll()
        expect { alice.graveyard has insurgent }
        val options = decision<Decision.Targets>().options
        assertTrue(target(insurgent) !in options)
        assertTrue(target(overseer) in options && target("alice") in options && target("bob") in options)
        targets(overseer)
        resolveAll()
        quiet()
        expect { overseer.counters(loyalty) shouldBe 5 }
    }

    // ---- Cloudhull Marauder (Skyship Plunderer)

    /** Damage to Bob, a counter for Carol: the target needn't be the player dealt damage. */
    // CR 510.2, 603.2, 115.1
    @Test
    fun marauderPoisonsAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(marauder)
        bob.counters(CounterKind.Poison, 1)
        carol.counters(CounterKind.Poison, 1)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(marauder, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        targets("carol")
        resolveAll()
        quiet()
        expect {
            bob.life shouldBe 18
            bob.counters(CounterKind.Poison) shouldBe 1
            carol.counters(CounterKind.Poison) shouldBe 2
        }
    }

    // CR 120.3c: damage to a planeswalker isn't damage to a player, so nothing triggers
    @Test
    fun marauderIgnoresDamageToAPlaneswalker() = scenario {
        alice.battlefield(marauder)
        bob.battlefield(overseer, counters = listOf(loyalty to 4))
        bob.counters(CounterKind.Poison, 1)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(marauder, defender = overseer)
        advanceTo(TurnStep.EndOfCombat)
        quiet()
        expect {
            overseer.counters(loyalty) shouldBe 2
            bob.counters(CounterKind.Poison) shouldBe 1
        }
    }
}
