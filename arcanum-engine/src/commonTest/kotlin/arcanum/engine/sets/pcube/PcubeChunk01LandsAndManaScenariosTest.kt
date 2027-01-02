package arcanum.engine.sets.pcube

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Peasant Cube chunk 01: lands and mana. */
class PcubeChunk01LandsAndManaScenariosTest {
    private val city = Cards.invent("City of Verdigris", null, "Land", """
        Whenever this land becomes tapped, it deals 1 damage to you.
        {T}: Add one mana of any color.
    """)
    private val moot = Cards.invent("Gossamer Moot", null, "Land", """
        This land enters tapped.
        {T}: Add {U}.
        {1}{U}: This land becomes a 2/1 blue Faerie creature with flying until end of turn. It's still a land.
    """)
    private val hamlet = Cards.invent("Thornback Hamlet", null, "Land", """
        This land enters tapped.
        {T}: Add {G}.
        {1}{G}: This land becomes a 3/3 green Ape creature with trample until end of turn. It's still a land. (It can deal excess combat damage to the player or planeswalker it's attacking.)
    """)
    private val orchard = Cards.invent("Mirefen Orchard", null, "Land", """
        This land enters tapped.
        When this land enters, return a land you control to its owner's hand.
        {T}: Add {B}{G}.
    """)
    private val nursery = Cards.invent("Tidefen Nursery", null, "Land", """
        This land enters tapped.
        When this land enters, return a land you control to its owner's hand.
        {T}: Add {G}{U}.
    """)
    private val graves = Cards.invent("Hollowmarch Graves", null, "Land", """
        {T}: Add {C}.
        {5}, {T}, Exile this land: Target creature's owner shuffles it into their library.
    """)
    private val acre = Cards.invent("Bountiful Acre", "{1}{G}", "Enchantment — Aura", """
        Enchant land
        Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
    """)
    private val bulwark = Cards.invent("Rootbound Bulwark", "{1}{G}", "Creature — Plant Wall", """
        Defender
        Put a -0/-1 counter on this creature: Add {G}. Activate only once each turn.
    """, "0/5")
    private val pathfinder = Cards.invent("Serpentkin Pathfinder", "{1}{G}", "Creature — Snake Shaman",
        "Sacrifice this creature: Search your library for a basic land card, put that card onto the battlefield tapped, then shuffle.", "1/1")
    private val ogre = Cards.invent("Pcube01 Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val cub = Cards.invent("Pcube01 Cub", "{G}", "Creature — Bear", "", "1/1")
    private val tapping = Cards.invent("Pcube01 Tapping", "{U}", "Instant", "Tap target permanent.")
    private val seizure = Cards.invent("Pcube01 Seizure", "{R}", "Instant", "Gain control of target creature.")
    private val m0m1 = CounterKind.PowerToughness(0, -1)

    // ---- The land that hurts

    // CR 603.3, 605.3b: tapped for mana during the cast, its trigger goes on the Stack above the spell and resolves first
    @Test
    fun verdigrisHurtsBeforeTheSpellItPaidFor() = scenario {
        alice.battlefield(city)
        alice.hand(LtrPlain.heal)
        alice.casts(LtrPlain.heal, paying = listOf("$city:W"))
        expect {
            stack.size shouldBe 2
            alice.life shouldBe 20
        }
        allPass()
        expect {
            stack.size shouldBe 1
            alice.life shouldBe 19
        }
        allPass()
        expect { alice.life shouldBe 21 }
    }

    // CR 603.2e, 109.5: an opponent's spell tapping it does the same, to its controller; tapped already it doesn't become tapped
    @Test
    fun verdigrisHurtsItsControllerWhoeverTapsIt() = scenario(players = 3) {
        alice.battlefield(city)
        bob.hand(tapping, tapping)
        bob.castsWithoutCosts(tapping, target = city)
        playOut()
        expect {
            city.tapped shouldBe true
            alice.life shouldBe 19
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
        bob.castsWithoutCosts(tapping, target = city)
        playOut()
        expect { alice.life shouldBe 19 }
    }

    // ---- Lands that become creatures

    // CR 614.1c: each enters tapped
    @Test
    fun theCreatureLandsEnterTapped() {
        for (land in listOf(moot, hamlet)) scenario {
            alice.hand(land)
            alice.plays(land)
            expect {
                land.tapped shouldBe true
                land.types shouldBe listOf(CardType.Land)
                stack.isEmpty()
            }
        }
    }

    // CR 205.1b, 613.1d-f, 613.4b: still a land, now blue too; CR 702.9b: a creature without flying or reach can't block it; CR 514.2: only this turn
    @Test
    fun theMootFliesAndIsALandAgainNextTurn() = scenario {
        alice.battlefield(moot, "Island", "Island")
        bob.battlefield(cub, LtrPlain.hawk)
        alice.activates(moot, ability = 1, paying = listOf("Island", "Island"))
        playOut()
        expect {
            moot.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            moot.subtypes shouldBe listOf(Subtype("Faerie"))
            moot.colors shouldBe listOf(Color.Blue)
            moot.power shouldBe 2
            moot.toughness shouldBe 1
            moot hasKeyword Keyword.Flying
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(moot)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(cub to moot) }
        bob.blocks()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            moot.types shouldBe listOf(CardType.Land)
            moot.subtypes shouldBe emptyList()
            moot.colors shouldBe emptyList()
            moot lacksKeyword Keyword.Flying
        }
    }

    // CR 601.2g, 602.2b: its own mana may pay for it: it becomes a tapped creature
    @Test
    fun theMootPaysForItself() = scenario {
        alice.battlefield(moot, "Island")
        alice.activates(moot, ability = 1, paying = listOf("Island", moot))
        playOut()
        expect {
            moot.power shouldBe 2
            moot.tapped shouldBe true
        }
    }

    // CR 702.19b: 1 damage is lethal for the blocker, the other 2 reach Bob
    @Test
    fun theHamletTramplesOver() = scenario {
        alice.battlefield(hamlet, "Forest", "Forest")
        bob.battlefield(cub)
        alice.activates(hamlet, ability = 1, paying = listOf("Forest", "Forest"))
        playOut()
        expect {
            hamlet.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            hamlet.colors shouldBe listOf(Color.Green)
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hamlet)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(cub to hamlet)
        fightOut()
        expect {
            bob.graveyard has cub
            bob.life shouldBe 18
            alice.battlefield has hamlet
        }
    }

    // ---- Lands that return a land

    // CR 608.2d: chosen as it resolves among the lands you control, a tapped one and the Orchard itself too, no opponent's
    @Test
    fun theOrchardReturnsALandYouControl() = scenario(players = 3) {
        alice.battlefield("Forest", tapped = true)
        alice.battlefield(cub)
        alice.hand(orchard)
        bob.battlefield("Island")
        alice.plays(orchard)
        expect { orchard.tapped shouldBe true }
        allPass()
        val options = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }
        assertEquals(setOf<String?>("Forest", orchard), options.toSet())
        alice.chooses("Forest")
        playOut()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.battlefield has orchard
            alice.battlefield lacks "Forest"
            bob.battlefield has "Island"
        }
    }

    // CR 608.2d: not a "may": with no other land it returns itself
    @Test
    fun theNurseryAloneReturnsItself() = scenario {
        alice.hand(nursery)
        bob.battlefield("Island")
        alice.plays(nursery)
        playOut(nursery)
        expect {
            alice.hand.names shouldBe listOf(nursery)
            alice.battlefield.isEmpty()
            stack.isEmpty()
        }
    }

    // CR 106.1, 605.3b: both mana at once
    @Test
    fun theReturningLandsMakeTwoMana() = scenario {
        alice.battlefield(orchard, nursery)
        alice.activates(orchard)
        expect { alice.pool.map { it.color }.toSet() shouldBe setOf(Color.Black, Color.Green) }
        alice.activates(nursery)
        expect { alice.pool.mapNotNull { it.color }.groupingBy { it }.eachCount() shouldBe mapOf(Color.Black to 1, Color.Green to 2, Color.Blue to 1) }
    }

    // ---- The land that shuffles a creature away

    // CR 400.3, 701.24a: a creature Carol took from Bob goes into Bob's library; the Graves are exiled as a cost
    @Test
    fun theGravesShuffleACreatureIntoItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield(graves, *Array(5) { "Swamp" })
        bob.battlefield(ogre)
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island")
        carol.hand(seizure)
        carol.castsWithoutCosts(seizure, target = ogre)
        playOut()
        expect { ogre.controller shouldBe carol.id }
        alice.activates(graves, ability = 1, target = ogre, paying = List(5) { "Swamp" })
        expect { alice.exile.names shouldBe listOf(graves) }
        playOut()
        expect {
            bob.library has ogre
            bob.library.size shouldBe 4
            carol.library.size shouldBe 2
            carol.battlefield lacks ogre
        }
    }

    // CR 602.2b, 601.2h: the land's own {T} is in the cost, so it can't make one of the {5}
    @Test
    fun theGravesNeedFiveOtherMana() {
        for ((swamps, offered) in listOf(4 to 1, 5 to 2)) scenario {
            alice.battlefield(graves, *Array(swamps) { "Swamp" })
            bob.battlefield(ogre)
            assertEquals(offered, activatable().count { it == graves }, "$swamps Swamps")
        }
    }

    // CR 608.2b: the target gone, the ability doesn't resolve and nobody shuffles; the cost stays paid
    @Test
    fun theGravesWithTheirTargetGone() = scenario {
        alice.battlefield(graves, *Array(5) { "Swamp" })
        bob.battlefield(ogre)
        bob.library("Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.activates(graves, ability = 1, target = ogre, paying = List(5) { "Swamp" })
        move(ogre, Zone.Graveyard)
        playOut()
        expect {
            bob.graveyard has ogre
            bob.library.names shouldBe listOf("Plains", "Island", "Swamp", "Mountain", "Forest")
            alice.exile has graves
        }
    }

    // ---- The Aura on a land

    // CR 303.4a, 608.3c, 605.4a: cast on a Forest, which then gives {G} and one mana of a color chosen at once, off the Stack
    @Test
    fun theAcreAddsAnyColor() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(acre)
        alice.casts(acre, target = "Forest", paying = listOf("Forest#1", "Forest#2"))
        playOut()
        expect { alice.battlefield has acre }
        alice.activates("Forest", color = Color.Blue)
        expect {
            alice.pool.map { it.color } shouldBe listOf(Color.Green, Color.Blue)
            stack.isEmpty()
        }
    }

    // CR 106.12a, 605.1b: on an opponent's land that opponent gets the mana and chooses its color
    @Test
    fun theAcreOnAnOpponentsLandIsTheirs() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(acre)
        bob.battlefield("Island")
        attach(acre, "Island")
        bob.activates("Island")
        assertEquals(bob.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Red))
        expect {
            bob.pool.map { it.color } shouldBe listOf(Color.Blue, Color.Red)
            alice.pool.size shouldBe 0
            carol.pool.size shouldBe 0
        }
    }

    // ---- The Wall that grows mana

    // CR 302.6: no {T} in the cost, so it pays the turn it came; CR 602.5b: once each turn, an opponent's turn too
    @Test
    fun theBulwarkPaysOnceEachTurn() = scenario {
        alice.battlefield(bulwark, sick = true)
        alice.hand(LtrPlain.squirrel)
        alice.casts(LtrPlain.squirrel, paying = listOf(bulwark))
        playOut()
        expect {
            alice.battlefield has LtrPlain.squirrel
            bulwark.counters(m0m1) shouldBe 1
            bulwark.power shouldBe 0
            bulwark.toughness shouldBe 4
            bulwark.tapped shouldBe false
        }
        assertTrue(bulwark !in activatable())
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        assertTrue(bulwark in activatable())
        alice.activates(bulwark)
        expect {
            alice.pool.map { it.color } shouldBe listOf(Color.Green)
            bulwark.counters(m0m1) shouldBe 2
            bulwark.toughness shouldBe 3
        }
        assertTrue(bulwark !in activatable())
    }

    // CR 704.3, 704.5f: the last counter pays, and the Wall dies only once the spell is cast
    @Test
    fun theBulwarksLastCounterStillPays() = scenario {
        alice.battlefield(bulwark, counters = listOf(m0m1 to 4))
        alice.hand(LtrPlain.squirrel)
        alice.casts(LtrPlain.squirrel, paying = listOf(bulwark))
        expect {
            alice.graveyard has bulwark
            stack has LtrPlain.squirrel
        }
        playOut()
        expect { alice.battlefield has LtrPlain.squirrel }
    }

    // ---- The blocker that fetches a land

    // CR 509.1h, 510.1c: the Ogre stays blocked with its blocker sacrificed, so Alice takes nothing; CR 701.23a: only basic land cards are
    // found; CR 305.4: put onto the battlefield tapped, in an opponent's turn
    @Test
    fun thePathfinderBlocksAndThenFetches() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(pathfinder)
        alice.library("Forest", city, "Island", cub)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(pathfinder to ogre)
        bob.passes()
        alice.activates(pathfinder)
        expect { alice.graveyard has pathfinder }
        allPass()
        val options = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }
        assertEquals(setOf<String?>("Forest", "Island"), options.toSet())
        alice.chooses("Forest")
        playOut()
        expect {
            alice.battlefield has "Forest"
            "Forest".tapped shouldBe true
            alice.library.size shouldBe 3
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            bob.battlefield has ogre
        }
    }
}
