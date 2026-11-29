package arcanum.engine.sets.afr

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.dungeon.Dungeons
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * AFR chunk 13: venture into the dungeon (CR 701.49), part 2. Invented cards with the real cards' oracle text; the dungeons are the
 * invented ones of AfrSupport.kt.
 */
class AfrChunk13VentureScenariosTest {
    private val crypt = AfrDungeons.crypt
    private val warren = AfrDungeons.warren
    private val stair = AfrDungeons.stair
    private val bear = Cards.invent("Plain Burrow Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Stout Ox Pal", "{2}{G}", "Creature — Ox", "", "2/2")
    private val prick = Cards.invent("Cinder Prick", "{R}", "Instant", "Cinder Prick deals 2 damage to target creature.")

    private val falcon = Cards.invent("Ranger's Falcon", "{W}", "Creature — Bird", """
        Flying
        {3}, {T}, Tap another untapped creature you control: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
    """.trimIndent(), "1/1")
    private val nadir = Cards.invent("Nadir, Selfless Knight", "{2}{W}", "Legendary Creature — Dragon Knight", """
        Vigilance
        Whenever Nadir enters or attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
        Other creatures you control get +1/+1 as long as you've completed a dungeon.
    """.trimIndent(), "3/3")
    private val adventuress = Cards.invent("Triumphant Adventuress", "{W}{B}", "Creature — Human Knight", """
        Deathtouch
        During your turn, this creature has first strike.
        Whenever this creature attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
    """.trimIndent(), "1/1")
    private val varis = Cards.invent("Varis of the Wilds", "{1}{G}{G}", "Legendary Creature — Human Elf Ranger", """
        Reach, ward {1}
        Whenever you cast a creature or planeswalker spell, venture into the dungeon. This ability triggers only once each turn. (To venture into the dungeon, enter the first room or advance to the next room.)
        Whenever you complete a dungeon, create a 2/2 green Wolf creature token.
    """.trimIndent(), "3/3")
    private val trapfinder = Cards.invent("Veteran Trapfinder", "{3}{W}", "Creature — Human Warrior", """
        When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
    """.trimIndent(), "3/4")
    private val malaise = Cards.invent("Yuan-Ti Malaise", "{1}{U}", "Creature — Snake Rogue", """
        This creature can't be blocked as long as it's attacking alone.
        Whenever this creature deals combat damage to a player, venture into the dungeon. (Enter the first room or advance to the next room.)
    """.trimIndent(), "2/1")
    private val zalto = Cards.invent("Zalto of the Embers", "{3}{R}{R}", "Legendary Creature — Giant Barbarian", """
        Trample
        Whenever Zalto is dealt damage, venture into the dungeon. (Enter the first room or advance to the next room.)
    """.trimIndent(), "7/3")
    private val bruiser = Cards.invent("Zombie Bruiser", "{3}{B}{B}", "Creature — Zombie Ogre", """
        At the beginning of your end step, if a creature died this turn, venture into the dungeon. (Enter the first room or advance to the next room.)
    """.trimIndent(), "3/5")

    // Audit (false alarm): CR 602.2b, 118.3, 602.5d: only another untapped creature Alice controls can pay; the Falcon can't tap itself
    // for both parts, and Bob's creature can't pay
    @Test
    fun falconNeedsAnotherCreatureOfAlices() = scenario {
        alice.battlefield(falcon, "Plains", "Plains", "Plains")
        alice.outside(crypt)
        bob.battlefield(bear)
        assertFailsWith<IllegalArgumentException> { alice.activates(falcon) }
    }

    @Test
    fun falconVenturesTappingAnotherCreature() = scenario {
        alice.battlefield(falcon, ox, "Plains", "Plains", "Plains")
        alice.outside(crypt)
        bob.battlefield(bear)
        alice.activates(falcon)
        assertEquals(null, pending)
        settleVenture(crypt)
        expect { falcon.tapped shouldBe true; ox.tapped shouldBe true; bear.tapped shouldBe false; alice.life shouldBe 21 }
    }

    // CR 701.49a (enters trigger), 309.7, 611.3a: completing the dungeon boosts the others, not Nadir; CR 508.1m: attacking ventures again
    @Test
    fun nadirVenturesOnEnteringAndAttackingAndBoostsOthers() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains")
        alice.hand(nadir)
        alice.outside(crypt, warren)
        alice.library(*Array(4) { "Plains" })
        bob.library(*Array(4) { "Island" })
        expect { bear.power shouldBe 2 }
        alice.casts(nadir)
        settleVenture(crypt)
        assertEquals(1, Dungeons.completed(state, alice.id))
        expect { bear.power shouldBe 3; bear.toughness shouldBe 3; nadir.power shouldBe 3; alice.life shouldBe 21 }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(nadir)
        settleVenture(warren)
        assertEquals(2, Dungeons.completed(state, alice.id))
        expect { alice.life shouldBe 22 }
    }

    // CR 611.3a ("during your turn"), 702.7: first strike only on its controller's turn
    @Test
    fun adventuressHasFirstStrikeOnlyDuringItsControllersTurn() = scenario {
        alice.battlefield(adventuress)
        expect { adventuress hasKeyword Keyword.FirstStrike.kind; adventuress hasKeyword Keyword.Deathtouch.kind }
    }

    @Test
    fun adventuressHasNoFirstStrikeDuringTheOpponentsTurn() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(adventuress)
        expect { adventuress lacksKeyword Keyword.FirstStrike.kind; adventuress hasKeyword Keyword.Deathtouch.kind }
    }

    @Test
    fun adventuressVenturesWhenAttacking() = scenario {
        alice.battlefield(adventuress)
        alice.outside(crypt)
        bob.library(*Array(4) { "Island" })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(adventuress)
        settleVenture(crypt)
        expect { alice.life shouldBe 21 }
    }

    // CR 603.2c (once each turn): the second creature spell ventures no further; CR 309.6 the two-room dungeon stays at its first room
    @Test
    fun varisVenturesOnlyOnceEachTurn() = scenario {
        alice.battlefield(varis, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(bear, ox)
        alice.outside(stair)
        alice.casts(bear)
        settleVenture(stair)
        expect { alice.life shouldBe 21 }
        alice.casts(ox)
        settleVenture()
        expect { alice.life shouldBe 21; alice.battlefield has ox }
    }

    // CR 309.7 (completing), 603.2: completing a dungeon makes a 2/2 Wolf
    @Test
    fun varisMakesAWolfWhenADungeonIsCompleted() = scenario {
        alice.battlefield(varis, "Forest", "Forest")
        alice.hand(bear)
        alice.outside(crypt)
        alice.casts(bear)
        settleVenture(crypt)
        assertEquals(1, Dungeons.completed(state, alice.id))
        expect { alice.battlefield has "Wolf Token" }
    }

    @Test
    fun trapfinderVenturesWhenItEnters() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(trapfinder)
        alice.outside(crypt)
        alice.casts(trapfinder)
        settleVenture(crypt)
        expect { alice.life shouldBe 21; alice.battlefield has trapfinder }
    }

    // CR 506.5, 509.1b: unblockable only when it attacks alone; with another attacker Bob may block it
    @Test
    fun malaiseCantBeBlockedAttackingAloneAndVentures() = scenario {
        alice.battlefield(malaise)
        bob.battlefield(bear)
        alice.outside(crypt)
        bob.library(*Array(4) { "Island" })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(malaise)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to malaise) }
        advanceTo(TurnStep.EndOfCombat)
        settleVenture(crypt)
        expect { bob.life shouldBe 18; alice.life shouldBe 21 }
    }

    @Test
    fun malaiseCanBeBlockedWhenAnotherCreatureAttacksToo() = scenario {
        alice.battlefield(malaise, ox)
        bob.battlefield(bear)
        bob.library(*Array(4) { "Island" })
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(malaise, ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to malaise)
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.graveyard has malaise; bob.life shouldBe 18 }
    }

    // CR 120.3, 603.2: damage from Bob's spell is one occurrence; Alice, its controller, ventures
    @Test
    fun zaltoVenturesWhenDealtDamage() = scenario {
        alice.battlefield(zalto)
        alice.outside(crypt)
        bob.battlefield("Mountain")
        bob.hand(prick)
        alice.passes()
        bob.casts(prick, target = zalto)
        settleVenture(crypt)
        expect { alice.life shouldBe 21; bob.life shouldBe 20; alice.battlefield has zalto }
    }

    // CR 603.4: the end-step trigger needs a creature to have died this turn, checked when the step begins and again on resolution
    @Test
    fun bruiserVenturesOnlyWhenACreatureDiedThisTurn() = scenario {
        alice.battlefield(bruiser, "Mountain")
        alice.outside(crypt)
        advanceTo(TurnStep.End)
        settleVenture()
        expect { alice.life shouldBe 20 }
    }

    @Test
    fun bruiserVenturesAfterACreatureDied() = scenario {
        alice.battlefield(bruiser, "Mountain")
        alice.hand(prick)
        alice.outside(crypt)
        bob.battlefield(bear)
        alice.casts(prick, target = bear)
        resolveAll()
        expect { bob.graveyard has bear }
        advanceTo(TurnStep.End)
        settleVenture(crypt)
        expect { alice.life shouldBe 21 }
    }
}
