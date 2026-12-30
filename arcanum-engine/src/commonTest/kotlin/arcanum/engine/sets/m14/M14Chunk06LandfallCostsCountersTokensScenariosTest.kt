package arcanum.engine.sets.m14

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Magic 2014 chunk 06 in play: the invented names carry the oracle text of Encroaching Wastes, Shimmering Grotto, Altar's Reap, Wild Guess,
 * Shadowborn Apostle, Phantom Warrior, Cyclops Tyrant, Strionic Resonator, Warden of Evos Isle, Spell Blast, Howl of the Night Pack,
 * Molten Birth and Xathrid Necromancer.
 */
class M14Chunk06LandfallCostsCountersTokensScenariosTest {
    private val farmer = Cards.invent("Hedge Farmer", "{W}", "Creature — Human Peasant", "", "1/1")
    private val hob = Cards.invent("Quarry Hob", "{2}{U}", "Creature — Goblin", "", "2/2")
    private val bogling = Cards.invent("Hollow Bogling", "{1}{R}", "Creature — Goblin", "", "3/1")
    private val gull = Cards.invent("Skerry Gull", "{U}", "Creature — Bird", "Flying", "1/1")
    private val heron = Cards.invent("Drifting Heron", "{2}{U}", "Creature — Bird", "Flying", "2/2")
    private val demon = Cards.invent("Barrow Demon", "{4}{B}{B}", "Creature — Demon", "Flying", "5/5")
    private val raze = Cards.invent("Raze All Things", "{3}{W}{W}", "Sorcery", "Destroy all artifacts and creatures.")
    private val scrapling = Cards.invent("Sooted Scrapling", "{R}", "Creature — Goblin", "When this creature enters, it deals 2 damage to any target.", "1/1")
    private val rain = Cards.invent("Cinder Rain Bolt", "{X}{R}", "Sorcery", "Cinder Rain Bolt deals X damage to any target.")

    private val barrens = Cards.invent("Creeping Barrens", null, "Land", """
        {T}: Add {C}.
        {4}, {T}, Sacrifice this land: Destroy target nonbasic land.
    """)
    private val cavern = Cards.invent("Glimmering Cavern", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
    """)
    private val harvest = Cards.invent("Slab Harvest", "{1}{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Draw two cards.
    """)
    private val hunch = Cards.invent("Reckless Hunch", "{R}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """)
    private val acolyte = Cards.invent("Gloomborn Acolyte", "{B}", "Creature — Human Cleric", """
        A deck can have any number of cards named Gloomborn Acolyte.
        {B}, Sacrifice six creatures named Gloomborn Acolyte: Search your library for a Demon creature card, put it onto the battlefield, then shuffle.
    """, "1/1")
    private val duelist = Cards.invent("Wraithlike Duelist", "{1}{U}{U}", "Creature — Illusion Warrior", "This creature can't be blocked.", "2/2")
    private val despot = Cards.invent("One-Eyed Despot", "{5}{R}", "Creature — Cyclops", """
        Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
        This creature can't block creatures with power 2 or less.
    """, "3/4")
    private val amplifier = Cards.invent("Sonorous Amplifier", "{2}", "Artifact",
        "{2}, {T}: Copy target triggered ability you control. You may choose new targets for the copy. (A triggered ability uses the words \"when,\" \"whenever,\" or \"at.\")")
    private val keeper = Cards.invent("Keeper of Skerry Isle", "{2}{U}", "Creature — Bird Wizard", """
        Flying
        Creature spells with flying you cast cost {1} less to cast.
    """, "2/2")
    private val hex = Cards.invent("Hex Burst", "{X}{U}", "Instant",
        "Counter target spell with mana value X. (For example, if that spell's mana cost is {3}{U}{U}, X is 5.)")
    private val bay = Cards.invent("Bay of the Moonlit Pack", "{6}{G}", "Sorcery", "Create a 2/2 green Wolf creature token for each Forest you control.")
    private val genesis = Cards.invent("Magma Genesis", "{1}{R}{R}", "Sorcery",
        "Create two 1/1 red Elemental creature tokens, then flip a coin. If you win the flip, return Magma Genesis to its owner's hand.")
    private val caller = Cards.invent("Vethrid Corpsecaller", "{2}{B}", "Creature — Human Wizard",
        "Whenever this creature or another Human creature you control dies, create a tapped 2/2 black Zombie creature token.", "2/2")

    /** Any nonbasic land is a legal target, itself too; it's sacrificed as the cost, before the other land is destroyed. */
    // CR 205.4c, 601.2c, 602.2b
    @Test
    fun barrensDestroysANonbasicLand() = scenario {
        alice.battlefield(barrens, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(cavern, "Island")
        alice.activates(barrens, ability = 1)
        assertEquals(setOf(target(barrens), target(cavern)), decision<Decision.Targets>().options.toSet())
        targets(cavern)
        playOut()
        expect {
            alice.graveyard has barrens
            bob.graveyard has cavern
            bob.battlefield has "Island"
            "Plains".tapped shouldBe true
        }
    }

    /** The land itself can't make any of the {4}: it is tapped for the cost's {T}. */
    // CR 601.2h, 602.2b
    @Test
    fun barrensDoesntPayForItself() = scenario {
        alice.battlefield(barrens, "Plains", "Plains", "Plains")
        bob.battlefield(cavern)
        alice.activates(barrens, ability = 1, target = cavern)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    /** With another land's mana it makes any colour; alone it makes only {C}. */
    // CR 605.1a, 118.3
    @Test
    fun cavernFiltersAnotherLandsMana() {
        for (help in listOf(false, true)) scenario {
            alice.battlefield(cavern)
            if (help) alice.battlefield("Plains")
            alice.hand(gull)
            assertEquals(if (help) listOf<String?>(gull) else emptyList(), castable())
            if (!help) return@scenario
            alice.activates(cavern, ability = 1, color = Color.Blue)
            assertEquals(1, alice.pool.size)
            expect {
                cavern.tapped shouldBe true
                "Plains".tapped shouldBe true
            }
        }
    }

    /** The creature is sacrificed to cast it, so it is gone before the cards are drawn; another player's creature doesn't pay. */
    // CR 601.2b, 601.2h, 701.21a
    @Test
    fun harvestTakesACreatureOfYours() = scenario {
        alice.battlefield("Swamp", "Swamp", farmer)
        alice.hand(harvest)
        alice.library("Island", "Forest", "Mountain")
        bob.battlefield(hob)
        alice.casts(harvest)
        expect {
            stack.names shouldBe listOf(harvest)
            alice.graveyard has farmer
            alice.hand.isEmpty()
        }
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Island", "Forest")
            hob.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2h, 118.3
    @Test
    fun harvestNeedsACreatureOfYours() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(harvest)
        bob.battlefield(hob)
        assertEquals(emptyList(), castable())
        assertFails { alice.casts(harvest) }
    }

    /** Being cast it is on the Stack, so it can't be the card discarded. */
    // CR 601.2a, 601.2h
    @Test
    fun hunchNeedsAnotherCardToDiscard() {
        for (others in listOf(emptyList(), listOf(demon))) scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(hunch, *others.toTypedArray())
            alice.library("Island", "Forest", "Mountain")
            assertEquals(if (others.isEmpty()) emptyList() else listOf<String?>(hunch), castable())
            if (others.isEmpty()) return@scenario
            alice.casts(hunch)
            expect { alice.graveyard.names shouldBe listOf(demon) }
            resolveAll()
            expect { alice.hand.names shouldBe listOf("Island", "Forest") }
        }
    }

    // CR 201.2, 701.21a, 701.23a: just that name, six of your own; only a Demon creature card is found
    @Test
    fun sixAcolytesBringADemon() = scenario(players = 3) {
        alice.battlefield(acolyte, acolyte, acolyte, acolyte, acolyte, acolyte, farmer, "Swamp")
        alice.library(hob, demon, "Island")
        bob.battlefield(acolyte)
        alice.activates(acolyte, choosing = List(6) { acolyte })
        expect {
            alice.battlefield lacks acolyte
            alice.battlefield has farmer
            bob.battlefield has acolyte
        }
        resolveAll()
        assertFails { alice.chooses(hob) }
        alice.chooses(demon)
        expect {
            alice.battlefield has demon
            demon.tapped shouldBe false
            alice.library.size shouldBe 2
        }
    }

    // CR 118.3, 701.21a: five of yours and another player's sixth don't pay
    @Test
    fun fiveAcolytesDont() = scenario {
        alice.battlefield(acolyte, acolyte, acolyte, acolyte, acolyte, "Swamp")
        alice.library(demon)
        bob.battlefield(acolyte)
        assertFails { alice.activates(acolyte) }
    }

    // CR 509.1b
    @Test
    fun duelistIsNeverBlocked() = scenario {
        alice.battlefield(duelist, hob)
        bob.battlefield(farmer, heron)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(duelist, hob)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(heron to duelist) }
        bob.blocks(farmer to hob)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 509.1b: power 3 may be blocked, power 2 may not
    @Test
    fun despotBlocksOnlyTheStrong() = scenario {
        alice.battlefield(hob, bogling)
        bob.battlefield(despot)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hob, bogling)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(despot to hob) }
        bob.blocks(despot to bogling)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            alice.graveyard has bogling
        }
    }

    /** The copy is Alice's and goes at Carol, the ability it copied still at Bob; the copied ability's source deals both. */
    // CR 707.10, 707.10c
    @Test
    fun amplifierCopiesATriggerWithANewTarget() = scenario(players = 3) {
        alice.battlefield(amplifier, "Mountain", "Island", "Island")
        alice.hand(scrapling)
        alice.casts(scrapling)
        allPass()
        targets("bob")
        expect { stack.names shouldBe listOf("ability of $scrapling") }
        alice.activates(amplifier)
        answer(Answer.Targets(decision<Decision.Targets>().options.also { assertEquals(1, it.size) }))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolve()
        may(true)
        targets("carol")
        expect {
            stack.size shouldBe 2
            bob.life shouldBe 20
        }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
            amplifier.tapped shouldBe true
        }
    }

    // CR 602.2b, 601.2c: a trigger another player controls is no target
    @Test
    fun amplifierCantCopyAnothersTrigger() = scenario {
        alice.battlefield(amplifier, "Island", "Island")
        bob.battlefield("Mountain")
        bob.hand(scrapling)
        turn(number = 2, active = bob)
        bob.casts(scrapling)
        allPass()
        targets("alice")
        bob.passes()
        assertFails { alice.activates(amplifier) }
    }

    /** {1} less for each Keeper of yours, only for creature spells with flying, and never the {U}. */
    // CR 601.2f, 118.7c
    @Test
    fun keeperMakesYourFlyersCheaper() {
        fun castableWith(islands: Int, keepers: Int, theirs: Int = 0): List<String?> {
            var found: List<String?> = emptyList()
            scenario {
                repeat(islands) { alice.battlefield("Island") }
                repeat(keepers) { alice.battlefield(keeper) }
                repeat(theirs) { bob.battlefield(keeper) }
                alice.hand(gull, heron, hob)
                found = castable()
            }
            return found
        }
        assertEquals(listOf<String?>(gull, heron), castableWith(islands = 2, keepers = 1))
        assertEquals(listOf<String?>(gull), castableWith(islands = 1, keepers = 1))
        assertEquals(listOf<String?>(gull, heron), castableWith(islands = 1, keepers = 2))
        assertEquals(emptyList(), castableWith(islands = 0, keepers = 2))
        assertEquals(listOf<String?>(gull), castableWith(islands = 2, keepers = 0, theirs = 1))
    }

    // CR 202.3e: the {X} of a spell on the Stack counts as the X announced for it
    @Test
    fun hexCountersASpellOfExactlyThatManaValue() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(rain)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(hex)
        alice.casts(rain, target = "bob", x = 2)
        alice.passes()
        bob.casts(hex, target = rain, x = 3)
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.graveyard has rain
            bob.graveyard has hex
        }
    }

    // CR 601.2c
    @Test
    fun hexWithAnotherXHasNoTarget() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(rain)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(hex)
        alice.casts(rain, target = "bob", x = 2)
        alice.passes()
        assertFails { bob.casts(hex, target = rain, x = 2) }
    }

    // CR 205.3i, 305.6: your Forests only, tapped ones too
    @Test
    fun bayCountsYourForests() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", tapped = true)
        alice.battlefield("Plains")
        alice.hand(bay)
        bob.battlefield("Forest")
        alice.castsWithoutCosts(bay)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Wolf Token" } shouldBe 3 }
    }

    // CR 705.2, 608.2n: won, it goes to the hand; lost, to the graveyard as any sorcery
    @Test
    fun genesisComesBackOnAWonFlip() {
        for (won in listOf(true, false)) scenario {
            alice.battlefield("Mountain", "Mountain", "Mountain")
            alice.hand(genesis)
            random(Answer.CoinFlip(won))
            alice.casts(genesis)
            resolveAll()
            assertEquals(2, tokens("Elemental Token").size)
            expect { genesis.zone shouldBe if (won) Zone.Hand else Zone.Graveyard }
        }
    }

    /** Dying together with it, your other Human still counts, as the Corpsecaller itself does; a Goblin or another player's Human doesn't. */
    // CR 603.10a, 110.5b
    @Test
    fun corpsecallerSeesHumansDyingWithIt() = scenario {
        alice.battlefield(caller, farmer, hob)
        alice.hand(raze)
        bob.battlefield(farmer)
        alice.castsWithoutCosts(raze)
        resolveAll()
        val zombies = tokens("Zombie Token")
        assertEquals(2, zombies.size)
        expect {
            zombies.forEach {
                CardRef(it, "Zombie").controller shouldBe alice.id
                CardRef(it, "Zombie").tapped shouldBe true
            }
        }
    }
}
