package arcanum.engine.sets.emn

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.charm
import arcanum.engine.sets.blb.Blb.frog
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.dgm.payIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** EMN chunk 08's Auras in play (CR 303.4): what they do to the creature, what its controller may do with it, and what happens as they leave. */
class EmnChunk08EnchantScenariosTest {
    private val boon = Cards.invent("Boon of the Hollow Tide", "{2}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +3/-3.
    """)
    private val fetters = Cards.invent("Gagging Fetters", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block.
        {3}{W}{W}, Sacrifice this Aura: Exile enchanted creature.
    """)
    private val creed = Cards.invent("Creed Unshaken", "{3}{W}", "Enchantment — Aura", """
        Enchant creature you control
        When this Aura enters, exile target creature an opponent controls until this Aura leaves the battlefield.
        Enchanted creature gets +2/+2.
    """)
    private val moonstone = Cards.invent("Buried in the Moonstone", "{2}{U}", "Enchantment — Aura", """
        Enchant creature, land, or planeswalker
        Enchanted permanent is a colorless land with "{T}: Add {C}" and loses all other card types and abilities.
    """)
    private val vestment = Cards.invent("Vestment of the Lunar Choir", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and has "{1}, Sacrifice a permanent: This creature gains flying until end of turn."
    """)
    private val fever = Cards.invent("Oracular Fever", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has haste and "{T}, Discard a card: Draw a card."
    """)
    private val devolution = Cards.invent("Sudden Devolution", "{U}", "Enchantment — Aura", """
        Flash
        Enchant creature
        Enchanted creature gets -X/-0, where X is the number of cards in your graveyard.
    """)
    private val bond = Cards.invent("Bond of the Wolfpack", "{4}{G}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, create a 2/2 green Wolf creature token.
        Enchanted creature gets +2/+2.
    """)
    private val grove = Cards.invent("Grove of the First Howl", null, "Legendary Land — Forest", "{T}: You gain 1 life.")

    private val wolf = "Wolf Token"
    private fun lands(name: String, count: Int) = Array(count) { name }

    // CR 704.5f, 704.5m: the 3/3 dies and the Aura follows it
    @Test
    fun theBoonKillsACreatureWithToughnessThree() = scenario {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(boon)
        bob.battlefield(ogre)
        alice.casts(boon, target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            alice.graveyard has boon
        }
    }

    // CR 613.4c
    @Test
    fun theBoonMakesALargerCreatureStrongerAndFrailer() = scenario {
        alice.battlefield(*lands("Swamp", 3), giant)
        alice.hand(boon)
        alice.casts(boon, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 8
            giant.toughness shouldBe 2
        }
    }

    // CR 509.1b; 608.2h: the Aura is sacrificed as a cost, and the creature it enchanted then is exiled, no other
    @Test
    fun theFetteredCreatureCantBlockAndIsExiled() = scenario {
        alice.battlefield(*lands("Plains", 8), mouse)
        alice.hand(fetters)
        bob.battlefield(ogre, bear)
        alice.casts(fetters, target = ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mouse)
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to mouse) }
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(fetters)
        expect {
            alice.graveyard has fetters
            bob.battlefield has ogre
        }
        resolveAll()
        expect {
            bob.exile has ogre
            bob.battlefield has bear
            bob.life shouldBe 19
        }
    }

    // CR 303.4a: a creature an opponent controls isn't a legal target; 610.3, 610.3c: as the enchanted creature leaves, the Aura does too
    // (704.5m) and the exiled creature returns under its owner's control
    @Test
    fun theCreedsExileEndsAsTheAuraLeaves() = scenario {
        alice.battlefield(*lands("Plains", 4), bear)
        alice.hand(creed)
        bob.battlefield("Island", ogre)
        bob.hand(unsummon)
        alice.casts(creed, target = bear)
        allPass()
        targetsIfAsked(ogre)
        resolveAll()
        expect {
            bob.exile has ogre
            bear.power shouldBe 4
            bear.toughness shouldBe 4
        }
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has creed
            bob.battlefield has ogre
        }
    }

    // CR 303.4a, 702.5a
    @Test
    fun theCreedEnchantsOnlyACreatureYouControl() = scenario {
        alice.battlefield(*lands("Plains", 4), bear)
        alice.hand(creed)
        bob.battlefield(ogre)
        assertFailsWith<Throwable> { alice.casts(creed, target = ogre) }
    }

    // CR 610.3b: the Aura left before its ability resolved, so the creature isn't exiled at all
    @Test
    fun theCreedGoneInResponseExilesNothing() = scenario {
        alice.battlefield(*lands("Plains", 4), bear)
        alice.hand(creed)
        bob.battlefield("Island", ogre)
        bob.hand(unsummon)
        alice.casts(creed, target = bear)
        allPass()
        targetsIfAsked(ogre)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.graveyard has creed
            bob.battlefield has ogre
        }
    }

    // CR 205.1a, 205.4b: a land keeps its land type and its supertype; 305.6, 613.1f: its own abilities, the Forest's mana ability too, are gone
    @Test
    fun aLandInTheMoonstoneKeepsItsLandTypeAndSupertype() = scenario {
        alice.battlefield(*lands("Island", 3), grove)
        alice.hand(moonstone)
        alice.casts(moonstone, target = grove, paying = listOf("Island", "Island", "Island"))
        resolveAll()
        expect {
            grove.types shouldBe listOf(CardType.Land)
            grove.subtypes shouldBe listOf(Subtype("Forest"))
            grove.view.characteristics?.supertypes shouldBe listOf(Supertype.Legendary)
            grove.view.characteristics?.abilities?.count { it.ability is Ability.Activated } shouldBe 1
        }
        alice.activates(grove)
        expect { alice.pool.map { it.color } shouldBe listOf<Color?>(null) }
    }

    // CR 303.4c, 704.5m: the former creature can't be enchanted by "enchant creature"; the Moonstone may still enchant a land
    @Test
    fun theMoonstoneShedsAnAuraThatEnchantsCreatures() = scenario {
        alice.battlefield(*lands("Island", 3))
        alice.hand(moonstone)
        bob.battlefield(bear, vestment)
        attach(vestment, bear)
        alice.casts(moonstone, target = bear)
        resolveAll()
        expect {
            bob.graveyard has vestment
            alice.battlefield has moonstone
            bear.types shouldBe listOf(CardType.Land)
            bear.subtypes shouldBe emptyList<Subtype>()
        }
    }

    // CR 602.2, 602.1a: the creature's controller activates the ability and sacrifices a permanent of their own; the Aura's controller can't
    @Test
    fun theVestmentsAbilityBelongsToTheCreaturesController() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(vestment)
        bob.battlefield("Plains", ogre, idol)
        alice.casts(vestment, target = ogre)
        resolveAll()
        alice.passes()
        bob.activates(ogre)
        val d = decision<Decision.ChooseObjects>()
        assertEquals(setOf<String?>("Plains", ogre, idol), d.options.map { nameOf(state.objOrThrow(it)) }.toSet())
        assertEquals(setOf(bob.id), d.options.map { state.objOrThrow(it).owner }.toSet())
        bob.chooses(idol)
        payIfAsked()
        resolveAll()
        expect {
            bob.graveyard has idol
            ogre hasKeyword Keyword.Flying.kind
            ogre.power shouldBe 5
        }
    }

    // CR 113.7a: the Aura itself may be sacrificed: the creature loses +2/+2 but still gains flying
    @Test
    fun theVestmentMayBeSacrificedToItsOwnAbility() = scenario {
        alice.battlefield("Plains", bear, vestment)
        attach(vestment, bear)
        alice.activates(bear, choosing = listOf(vestment))
        resolveAll()
        expect {
            alice.graveyard has vestment
            bear.power shouldBe 2
            bear hasKeyword Keyword.Flying.kind
        }
    }

    // CR 702.10c, 302.6: with haste, a creature that just came may be tapped for the ability
    @Test
    fun theFeverLetsANewCreatureDiscardAndDraw() = scenario {
        alice.battlefield("Mountain")
        alice.battlefield(bear, sick = true)
        alice.hand(fever, charm)
        alice.library("Island")
        alice.casts(fever, target = bear)
        resolveAll()
        alice.activates(bear, choosing = listOf(charm))
        expect {
            alice.graveyard has charm
            bear.tapped shouldBe true
        }
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // CR 602.2: on an opponent's creature the ability is that opponent's, with their hand and library
    @Test
    fun theFeverOnAnOpponentsCreatureIsTheirs() = scenario {
        alice.battlefield("Mountain")
        alice.hand(fever, charm)
        bob.battlefield(frog)
        bob.hand("Forest")
        bob.library("Island")
        alice.casts(fever, target = frog)
        resolveAll()
        alice.passes()
        bob.activates(frog, choosing = listOf("Forest"))
        resolveAll()
        expect {
            bob.graveyard has "Forest"
            bob.hand.names shouldBe listOf("Island")
            alice.hand.names shouldBe listOf(charm)
        }
    }

    // CR 702.8a: cast after attackers are declared; 107.1b, 510.1a: power 3 less Alice's four cards is -1, which deals no damage; Bob's own
    // graveyard doesn't count
    @Test
    fun theDevolutionStopsAnAttacker() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(devolution)
        alice.graveyard("Forest", idol, ponder, bear)
        bob.battlefield(ogre)
        bob.graveyard("Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        bob.passes()
        alice.casts(devolution, target = ogre)
        resolveAll()
        expect {
            ogre.power shouldBe -1
            ogre.toughness shouldBe 3
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 20 }
    }

    // CR 113.7a: the Aura's trigger resolves although the creature and the Aura are gone by then
    @Test
    fun theBondsWolfComesThoughTheCreatureIsGone() = scenario {
        alice.battlefield(*lands("Forest", 5), bear)
        alice.hand(bond)
        bob.battlefield("Island")
        bob.hand(unsummon)
        alice.casts(bond, target = bear)
        allPass()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            stack.size shouldBe 1
        }
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.graveyard has bond
            wolf.power shouldBe 2
            wolf.toughness shouldBe 2
            wolf.colors shouldBe listOf(Color.Green)
        }
    }

    // CR 608.3b: with its target gone the Aura spell doesn't resolve, so it never enters and makes no Wolf
    @Test
    fun theBondWithoutItsTargetMakesNoWolf() = scenario {
        alice.battlefield(*lands("Forest", 5), bear)
        alice.hand(bond)
        bob.battlefield("Mountain")
        bob.hand(shock)
        alice.casts(bond, target = bear)
        alice.passes()
        bob.casts(shock, target = bear)
        resolveAll()
        expect {
            alice.graveyard has bond
            alice.graveyard has bear
            alice.battlefield lacks wolf
        }
    }
}
