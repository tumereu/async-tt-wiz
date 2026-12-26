package arcanum.engine.sets.aer

import arcanum.api.Ability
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
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AER chunk 05 in play: the invented names carry the oracle text of Crackdown Construct, Dawnfeather Eagle, Foundry Hornet, Heroic Intervention,
 * Kari Zev's Expertise, Quicksmith Spy and Yahenni's Expertise. The chunk's other cards play as wordings already played and are parser tests only.
 */
class AerChunk05ApplyScenariosTest {
    private val colossus = Cards.invent("Clampdown Colossus", "{4}", "Artifact Creature — Construct",
        "Whenever you activate an ability of an artifact or creature that isn't a mana ability, this creature gets +1/+1 until end of turn.", "2/2")
    private val harrier = Cards.invent("Daybreak Harrier", "{4}{W}", "Creature — Bird", """
        Flying
        When this creature enters, creatures you control get +1/+1 and gain vigilance until end of turn.
    """, "3/3")
    private val wasp = Cards.invent("Smelter Wasp", "{3}{B}", "Creature — Insect", """
        Flying
        When this creature enters, if you control a creature with a +1/+1 counter on it, creatures your opponents control get -1/-1 until end of turn.
    """, "2/3")
    private val interposition = Cards.invent("Gallant Interposition", "{1}{G}", "Instant",
        "Permanents you control gain hexproof and indestructible until end of turn.")
    private val rhee = Cards.invent("Captain Rhee's Expertise", "{1}{R}{R}", "Sorcery", """
        Gain control of target creature or Vehicle until end of turn. Untap it. It gains haste until end of turn.
        You may cast a spell with mana value 2 or less from your hand without paying its mana cost.
    """)
    private val informant = Cards.invent("Swiftforge Informant", "{3}{U}", "Creature — Human Artificer",
        "When this creature enters, target artifact you control gains \"{T}: Draw a card\" for as long as you control this creature.", "2/3")
    private val irsa = Cards.invent("Madame Irsa's Expertise", "{2}{B}{B}", "Sorcery", """
        All creatures get -3/-3 until end of turn.
        You may cast a spell with mana value 3 or less from your hand without paying its mana cost.
    """)

    private val cub = Cards.invent("Aer05 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val pup = Cards.invent("Aer05 Cinder Pup", "{1}{R}", "Creature — Dog", "", "2/2")
    private val ox = Cards.invent("Aer05 Harbor Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val hawk = Cards.invent("Aer05 Cliff Hawk", "{1}{W}", "Creature — Bird", "", "1/1")
    private val ogre = Cards.invent("Aer05 Mire Ogre", "{2}{B}", "Creature — Ogre", "", "3/3")
    private val brute = Cards.invent("Aer05 Mire Brute", "{3}{B}", "Creature — Giant", "", "4/4")
    private val mourner = Cards.invent("Aer05 Quiet Mourner", "{B}", "Creature — Human Cleric", "When this creature dies, you gain 1 life.", "1/1")
    private val shaman = Cards.invent("Aer05 Sprig Shaman", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val prism = Cards.invent("Aer05 Pale Prism", "{2}", "Artifact", "{T}: Add {C}.")
    private val chime = Cards.invent("Aer05 Tower Chime", "{1}", "Artifact", "{T}: You gain 1 life.")
    private val wafer = Cards.invent("Aer05 Oat Wafer", "{1}", "Artifact", "Sacrifice this artifact: You gain 1 life.")
    private val lantern = Cards.invent("Aer05 Tin Lantern", "{1}", "Artifact")
    private val cog = Cards.invent("Aer05 Copper Cog", "{1}", "Artifact")
    private val wain = Cards.invent("Aer05 Hay Wain", "{2}", "Artifact — Vehicle",
        "Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)", "3/3")
    private val strider = Cards.invent("Aer05 Scrap Strider", "{4}", "Artifact Creature — Construct",
        "Cycling {W} ({W}, Discard this card: Draw a card.)", "4/4")
    private val spring = Cards.invent("Aer05 Healing Spring", null, "Land", """
        {T}: Add {C}.
        {T}: You gain 1 life.
    """)
    private val cut = Cards.invent("Aer05 Clean Cut", "{B}", "Instant", "Destroy target creature.")
    private val jab = Cards.invent("Aer05 Spark Jab", "{R}", "Instant", "Aer05 Spark Jab deals 1 damage to any target.")
    private val reckoning = Cards.invent("Aer05 Wild Reckoning", "{G}", "Sorcery", "Destroy all creatures.")
    private val heist = Cards.invent("Aer05 Lasting Heist", "{U}", "Instant", "Gain control of target artifact.")
    private val whim = Cards.invent("Aer05 Passing Whim", "{U}", "Instant", "Gain control of target creature until end of turn.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun Scenario.quiet() { assertNull(pending); assertTrue(state.stack.isEmpty()) }
    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { id -> state.obj(id)?.let { nameOf(it) } }.toSet()

    // ---- Clampdown Colossus (Crackdown Construct)

    /** The Prism's and the Shaman's mana abilities are activated and nothing triggers. */
    // CR 605.1a (audit: EventPattern.Activate leaves mana abilities out by itself)
    @Test
    fun colossusIgnoresManaAbilities() = scenario {
        alice.battlefield(colossus, prism, shaman)
        alice.activates(prism)
        alice.activates(shaman)
        quiet()
        expect {
            prism.tapped shouldBe true
            shaman.tapped shouldBe true
            colossus.power shouldBe 2
        }
    }

    /** Crewing the Wain grows it before the Wain is crewed; an artifact sacrificed to pay for its own ability was an artifact all the same. */
    // CR 602.2b, 601.2i (it triggers once the ability is activated, its costs paid), 603.3, 702.122a, 113.7a (last known information)
    @Test
    fun colossusGrowsWithCrewAndASacrificedArtifact() = scenario {
        alice.battlefield(colossus, wain, cub, wafer)
        alice.activates(wain, choosing = listOf(cub))
        expect { stack.names shouldBe listOf("ability of $wain", "ability of $colossus") }
        resolveAll()
        expect {
            colossus.power shouldBe 3
            colossus.toughness shouldBe 3
        }
        alice.activates(wafer)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.graveyard has wafer
            colossus.power shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { colossus.power shouldBe 2 }
    }

    /** A land's ability, the cycling ability of an artifact creature card in hand and an ability Bob activates don't grow it. */
    // CR 109.2 (an artifact or creature is such a permanent), 109.5 ("you")
    @Test
    fun colossusIgnoresLandsCardsAndOpponents() = scenario(players = 3) {
        alice.battlefield(colossus, spring, "Plains")
        alice.hand(strider)
        alice.library("Island")
        bob.battlefield(chime)
        alice.activates(spring, ability = 1)
        resolveAll()
        alice.activates(strider)
        resolveAll()
        alice.passes()
        bob.activates(chime)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand has "Island"
            alice.graveyard has strider
            bob.life shouldBe 21
            colossus.power shouldBe 2
        }
    }

    // ---- Daybreak Harrier (Dawnfeather Eagle)

    /** Alice's Ox and the Harrier itself grow; the Hawk she casts afterwards and Bob's Ogre don't. The Ox attacks without tapping. */
    // CR 611.2c (the set is fixed as the effect begins), 702.20b, 514.2
    @Test
    fun harrierLiftsTheCreaturesThereAsItResolves() = scenario {
        alice.battlefield(ox, *Array(7) { "Plains" })
        alice.hand(harrier, hawk)
        bob.battlefield(ogre)
        alice.casts(harrier)
        resolveAll()
        alice.casts(hawk)
        resolveAll()
        expect {
            ox.power shouldBe 4
            ox.toughness shouldBe 4
            ox hasKeyword Keyword.Vigilance.kind
            harrier.power shouldBe 4
            harrier hasKeyword Keyword.Vigilance.kind
            hawk.power shouldBe 1
            hawk lacksKeyword Keyword.Vigilance.kind
            ogre.power shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        expect { ox.tapped shouldBe false }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ox.power shouldBe 3
            ox lacksKeyword Keyword.Vigilance.kind
        }
    }

    // ---- Smelter Wasp (Foundry Hornet)

    /** With a counter on Alice's Ox, both opponents' creatures shrink: the Hawk and the Mourner die, the Ogre is 2/2. Her own Cub is untouched. */
    // CR 603.4, 704.5f
    @Test
    fun waspShrinksEachOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.battlefield(cub, *Array(4) { "Swamp" })
        alice.hand(wasp)
        bob.battlefield(hawk, ogre)
        carol.battlefield(mourner)
        alice.casts(wasp)
        resolveAll()
        expect {
            bob.graveyard has hawk
            carol.graveyard has mourner
            ogre.power shouldBe 2
            ogre.toughness shouldBe 2
            cub.toughness shouldBe 1
            ox.power shouldBe 4
        }
    }

    /** Only Bob has a creature with a +1/+1 counter: the ability doesn't trigger at all. */
    // CR 603.4 (the condition is checked as it would trigger), 109.5
    @Test
    fun waspNeedsItsControllersCounter() = scenario {
        alice.battlefield(cub, *Array(4) { "Swamp" })
        alice.hand(wasp)
        bob.battlefield(ogre, counters = listOf(p1p1 to 1))
        bob.battlefield(hawk)
        alice.casts(wasp)
        allPass()
        quiet()
        expect {
            alice.battlefield has wasp
            bob.battlefield has hawk
        }
    }

    /** Alice's only creature with a counter dies with the ability on the Stack: it does nothing. */
    // CR 603.4 (checked again as it resolves)
    @Test
    fun waspChecksAgainAsItResolves() = scenario {
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.battlefield(*Array(5) { "Swamp" })
        alice.hand(wasp, cut)
        bob.battlefield(hawk)
        alice.casts(wasp)
        allPass()
        expect { stack.names shouldBe listOf("ability of $wasp") }
        alice.casts(cut, target = ox)
        resolveAll()
        quiet()
        expect {
            alice.graveyard has ox
            bob.battlefield has hawk
            hawk.toughness shouldBe 1
        }
    }

    // ---- Gallant Interposition (Heroic Intervention)

    /** Creatures, artifacts and lands Alice controls as it resolves are indestructible; the Cub she casts later dies with the opponents' creatures. */
    // CR 611.2c, 702.12b, 514.2
    @Test
    fun interpositionSavesThePermanentsThereAsItResolves() = scenario(players = 3) {
        alice.battlefield(ox, lantern, *Array(4) { "Forest" })
        alice.hand(interposition, cub, reckoning)
        bob.battlefield(ogre)
        carol.battlefield(hawk)
        alice.casts(interposition)
        resolveAll()
        alice.casts(cub)
        resolveAll()
        expect {
            lantern hasKeyword Keyword.Hexproof.kind
            lantern hasKeyword Keyword.Indestructible.kind
            "Forest" hasKeyword Keyword.Indestructible.kind
            cub lacksKeyword Keyword.Indestructible.kind
            ogre lacksKeyword Keyword.Indestructible.kind
        }
        alice.casts(reckoning)
        resolveAll()
        expect {
            alice.battlefield has ox
            alice.graveyard has cub
            bob.graveyard has ogre
            carol.graveyard has hawk
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            ox lacksKeyword Keyword.Hexproof.kind
            ox lacksKeyword Keyword.Indestructible.kind
        }
    }

    /** Bob can't target Alice's Ox any more, only the Cub that came later and his own Ogre. */
    // CR 702.11b
    @Test
    fun interpositionStopsOpponentsTargeting() = scenario {
        alice.battlefield(ox, *Array(3) { "Forest" })
        alice.hand(interposition, cub)
        bob.battlefield(ogre, "Swamp")
        bob.hand(cut)
        alice.casts(interposition)
        resolveAll()
        alice.casts(cub)
        resolveAll()
        alice.passes()
        bob.casts(cut)
        assertEquals(setOf(target(cub), target(ogre)), decision<Decision.Targets>().options.toSet())
        targets(cub)
        playOut()
        expect {
            alice.battlefield has ox
            alice.graveyard has cub
        }
    }

    // ---- Captain Rhee's Expertise (Kari Zev's Expertise)

    /**
     * Alice takes Carol's tapped Wain and casts the Pup for nothing as the Expertise resolves; the Ogre costs too much and the land is no spell.
     * The Pup crews the Wain, which came under her control this turn but has haste, and hits Bob. At the end of the turn it is Carol's again.
     */
    // CR 301.7, 613.1b, 702.10b, 608.2g (no player gets priority, the spell waits on the Stack), 601.3e, 514.2
    @Test
    fun rheeBorrowsAVehicleAndCastsASpellForFree() = scenario(players = 3) {
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(rhee, pup, jab, ogre, "Island")
        bob.battlefield(ox)
        carol.battlefield(wain, tapped = true)
        alice.casts(rhee, target = wain)
        resolveAll()
        assertEquals(setOf<String?>(pup, jab), offered())
        alice.chooses(pup)
        assertNull(pending)
        expect {
            stack.names shouldBe listOf(pup)
            alice.graveyard has rhee
            wain.controller shouldBe alice.id
            wain.tapped shouldBe false
            wain hasKeyword Keyword.Haste.kind
        }
        resolveAll()
        expect { alice.battlefield has pup }
        alice.activates(wain, choosing = listOf(pup))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wain, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            wain.controller shouldBe carol.id
            alice.hand has jab
        }
    }

    /** Alice may leave the Pup in her hand. */
    // CR 608.2d
    @Test
    fun rheesFreeSpellMayBeDeclined() = scenario {
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(rhee, pup)
        bob.battlefield(ox)
        alice.casts(rhee, target = ox)
        resolveAll()
        assertEquals(setOf<String?>(pup), offered())
        alice.chooses()
        quiet()
        expect {
            ox.controller shouldBe alice.id
            alice.hand.names shouldBe listOf(pup)
        }
    }

    /** Bob destroys his Ox in response: the Expertise doesn't resolve, so no spell is cast either. */
    // CR 608.2b
    @Test
    fun rheeWithoutItsTargetCastsNothing() = scenario {
        alice.battlefield(*Array(3) { "Mountain" })
        alice.hand(rhee, pup)
        bob.battlefield(ox, "Swamp")
        bob.hand(cut)
        alice.casts(rhee, target = ox)
        alice.passes()
        bob.casts(cut, target = ox)
        resolveAll()
        quiet()
        expect {
            alice.hand.names shouldBe listOf(pup)
            alice.graveyard has rhee
        }
    }

    // ---- Swiftforge Informant (Quicksmith Spy)

    /** Whether [name] has an activated ability. */
    private fun Scenario.hasActivated(name: String): Boolean =
        view()[card(name)]!!.characteristics!!.abilities.any { it.ability is Ability.Activated }

    /** The Lantern draws Alice a card, keeps the ability when Carol takes it, and loses it as the Informant dies. */
    // CR 113.10, 611.2b (only the Informant's control matters), 611.2c (the object stays affected whoever controls it)
    @Test
    fun informantsArtifactDrawsWhileAliceControlsTheInformant() = scenario(players = 3) {
        alice.battlefield(lantern, cog, *Array(4) { "Island" })
        alice.hand(informant)
        alice.library("Forest")
        bob.battlefield("Swamp")
        bob.hand(cut)
        carol.battlefield("Island")
        carol.hand(heist)
        alice.casts(informant)
        resolveAll()
        targets(lantern)
        resolveAll()
        assertFalse(hasActivated(cog))
        alice.activates(lantern)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            lantern.tapped shouldBe true
        }
        alice.passes()
        bob.passes()
        carol.casts(heist, target = lantern)
        resolveAll()
        expect { lantern.controller shouldBe carol.id }
        assertTrue(hasActivated(lantern))
        alice.passes()
        bob.casts(cut, target = informant)
        resolveAll()
        expect { alice.graveyard has informant }
        assertFalse(hasActivated(lantern))
    }

    /** The Informant dies with its ability on the Stack: the duration never starts. */
    // CR 611.2b
    @Test
    fun informantGoneBeforeItsAbilityResolvesGivesNothing() = scenario {
        alice.battlefield(lantern, cog, *Array(4) { "Island" })
        alice.hand(informant)
        bob.battlefield("Swamp")
        bob.hand(cut)
        alice.casts(informant)
        resolveAll()
        targets(lantern)
        alice.passes()
        bob.casts(cut, target = informant)
        resolveAll()
        quiet()
        expect { alice.graveyard has informant }
        assertFalse(hasActivated(lantern))
    }

    /** Bob borrows the Informant until end of turn: the ability is gone, and doesn't come back with the Informant. */
    // CR 611.2b (the duration has ended), 514.2
    @Test
    fun informantBorrowedEndsTheAbilityForGood() = scenario {
        alice.battlefield(lantern, cog, *Array(4) { "Island" })
        alice.hand(informant)
        bob.battlefield("Island")
        bob.hand(whim)
        alice.casts(informant)
        resolveAll()
        targets(lantern)
        resolveAll()
        assertTrue(hasActivated(lantern))
        alice.passes()
        bob.casts(whim, target = informant)
        resolveAll()
        expect { informant.controller shouldBe bob.id }
        assertFalse(hasActivated(lantern))
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { informant.controller shouldBe alice.id }
        assertFalse(hasActivated(lantern))
    }

    // ---- Madame Irsa's Expertise (Yahenni's Expertise)

    /**
     * Every creature gets -3/-3, then Alice casts the Ogre for nothing (the Brute's mana value is 4). The Ox and her Mourner die only once the
     * Expertise has resolved, so the Mourner's ability is above the Ogre and resolves first; the Ogre enters too late to shrink.
     */
    // CR 608.2g, 704.3, 704.4, 704.5f, 603.3 (the trigger goes above the spell cast during the resolution), 611.2c
    @Test
    fun irsaShrinksAllCreaturesButTheOneCastForFree() = scenario(players = 3) {
        alice.battlefield(mourner, *Array(4) { "Swamp" })
        alice.hand(irsa, ogre, brute)
        bob.battlefield(ox)
        carol.battlefield(colossus, counters = listOf(p1p1 to 2))
        alice.casts(irsa)
        resolveAll()
        assertEquals(setOf<String?>(ogre), offered())
        alice.chooses(ogre)
        assertNull(pending)
        expect {
            ogre.zone shouldBe Zone.Stack
            stack.names shouldBe listOf(ogre, "ability of $mourner")
            alice.graveyard has mourner
            bob.graveyard has ox
            colossus.power shouldBe 1
            colossus.toughness shouldBe 1
        }
        allPass()
        expect {
            alice.life shouldBe 21
            ogre.zone shouldBe Zone.Stack
        }
        resolveAll()
        expect {
            ogre.power shouldBe 3
            ogre.toughness shouldBe 3
            alice.hand.names shouldBe listOf(brute)
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { colossus.power shouldBe 4 }
    }
}
