package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.afr.AfrDungeons.crypt
import arcanum.engine.sets.afr.AfrDungeons.map
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * AFR chunk 10: a reduction of coloured mana only, room abilities triggering an additional time, playing a card from outside the game,
 * returning the cards exiled with a sacrificed artifact, targets with different mana values and a life total set to the starting one,
 * tapping this and a target that each skip their own controller's next untap, and life lost this turn as an amount. Invented cards with
 * the real cards' oracle text.
 */
class AfrChunk10PermissionsTapsAndRoomsScenariosTest {
    private val minstrel = Cards.invent("Minstrel Class", "{R}{G}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        Legendary creatures you control enter with an additional +1/+1 counter on them.
        {R}{G}: Level 2
        Legendary spells you cast cost {R}{G} less to cast. This effect reduces only the amount of colored mana you pay.
        {3}{R}{G}: Level 3
        Whenever you cast a legendary spell, exile the top two cards of your library. You may play them this turn.
    """.trimIndent())
    private val knight = Cards.invent("Afr10 Legend Knight", "{2}{R}", "Legendary Creature — Human Knight", "", "2/2")
    private val ilsa = Cards.invent("Ilsa Varnet, Tomb Delver", "{1}{W}{U}", "Legendary Creature — Human Wizard",
        "Room abilities of dungeons you own trigger an additional time.", "2/3")
    private val wish = Cards.invent("Wish Upon a Star", "{2}{R}", "Sorcery", "You may play a card you own from outside the game this turn.")
    private val bear = Cards.invent("Afr10 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("Afr10 Plain Cub", "{G}", "Creature — Bear", "", "1/1")
    private val satchel = Cards.invent("Satchel of Endless Folds", "{1}", "Artifact", """
        Whenever you discard a card, exile that card from your graveyard.
        {2}, {T}: Draw a card, then discard a card.
        {4}, {T}, Sacrifice this artifact: Return all cards exiled with this artifact to their owner's hand.
    """.trimIndent())
    private val rest = Cards.invent("Restful Night", "{X}{G}{G}{G}", "Sorcery",
        "Return X target cards with different mana values from your graveyard to your hand. If eight or more cards were returned to your hand this way, your life total becomes equal to your starting life total. Exile Restful Night.")
    private val byValue = (0..7).map { mv -> Cards.invent("Afr10 Relic $mv", if (mv == 0) "{0}" else "{$mv}", "Artifact", "") }
    private val relicTwin = Cards.invent("Afr10 Relic Twin", "{1}", "Artifact", "")
    private val snapjaw = Cards.invent("Abyssal Snapjaw", "{1}{U}{U}", "Creature — Dragon Turtle", """
        Flash
        Drag Below — When this creature enters, tap it and up to one target creature an opponent controls. They don't untap during their controllers' next untap steps.
    """.trimIndent(), "3/5")
    private val tome = Cards.invent("Tome of Grim Shadows", "{B}{B}{B}", "Legendary Artifact — Book", """
        At the beginning of your end step, if you lost 2 or more life this turn, create a 2/2 black Zombie creature token.
        {T}, Exile Tome of Grim Shadows and artifacts you control named Orb of Malgrath and Claw of Malgrath: Create Malgrath, a legendary 8/8 black Zombie God creature token with indestructible and all triggered abilities of the exiled cards.
    """.trimIndent())
    private val bleed = Cards.invent("Afr10 Bleed", "{B}", "Instant", "You lose 1 life.")

    private fun Scenario.castOptions(player: ScenarioPlayer) = Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { it.card }

    // CR 601.2f: {R}{G} less takes off the {R} of {2}{R}; "only colored mana": no generic mana for the missing {G} (unlike CR 118.7b), so
    // both lands pay the {2}
    @Test
    fun minstrelLevelTwoReducesOnlyColoredMana() = scenario {
        alice.battlefield(minstrel, "Mountain", "Forest", "Plains", "Island")
        alice.hand(knight)
        alice.activates(minstrel, ability = 0)
        playOut()
        alice.casts(knight)
        playOut()
        expect {
            alice.battlefield has knight
            "Plains".tapped shouldBe true
            "Island".tapped shouldBe true
        }
    }

    // CR 603.2d: the room ability triggers twice (two lives); CR 309.6: the dungeon is completed once both have left the Stack
    @Test
    fun ilsaDoublesRoomAbilitiesOfHerControllersDungeons() = scenario {
        alice.battlefield(ilsa, "Plains")
        alice.hand(map)
        alice.outside(crypt)
        completeWithMap(crypt)
        expect { alice.life shouldBe 22 }
        kotlin.test.assertEquals(1, arcanum.engine.dungeon.Dungeons.completed(state, alice.id))
    }

    // CR 603.2d: only dungeons Ilsa's controller owns ("dungeons you own")
    @Test
    fun ilsaDoesntDoubleAnOpponentsRooms() = scenario {
        bob.battlefield(ilsa)
        alice.battlefield("Plains")
        alice.hand(map)
        alice.outside(crypt)
        completeWithMap(crypt)
        expect { alice.life shouldBe 21 }
    }

    // CR 400.11a: one card from outside the game this turn (611.2a); after it, no other
    @Test
    fun wishPlaysOneCardFromOutsideTheGame() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest", "Forest")
        alice.hand(wish)
        alice.outside(bear, cub)
        assertTrue(card(bear) !in castOptions(alice))
        alice.casts(wish)
        playOut()
        assertTrue(card(bear) in castOptions(alice) && card(cub) in castOptions(alice))
        alice.casts(bear)
        playOut()
        expect { alice.battlefield has bear }
        assertTrue(card(cub) !in castOptions(alice))
    }

    // CR 607.2a: the cards the discard trigger exiled are linked to the sacrifice ability; the artifact sacrificed as a cost still finds them
    // (CR 608.2h)
    @Test
    fun satchelReturnsWhatItExiledAfterBeingSacrificed() = scenario {
        alice.battlefield(satchel, "Plains", "Plains", "Plains", "Plains")
        alice.hand(bear)
        alice.library(cub, "Plains", "Plains")
        bob.library("Island", "Island")
        alice.activates(satchel, ability = 0)
        resolveAll()
        alice.chooses(bear)
        resolveAll()
        expect { alice.exile has bear }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(satchel, ability = 1)
        resolveAll()
        expect { alice.hand has bear; alice.graveyard has satchel; alice.exile lacks bear }
    }

    // CR 601.2c: X targets with different mana values; eight returned, the life total becomes the starting 20 (CR 119.5, 103.4)
    @Test
    fun restfulNightReturnsEightAndResetsLife() = scenario {
        alice.battlefield(*Array(11) { "Forest" })
        alice.hand(rest)
        alice.graveyard(*byValue.toTypedArray())
        alice.life = 5
        alice.casts(rest, x = 8, targets = byValue)
        playOut()
        expect {
            byValue.forEach { alice.hand has it }
            alice.life shouldBe 20
            alice.exile has rest
        }
    }

    // CR 601.2c: two cards with the same mana value can't both be targets
    @Test
    fun restfulNightNeedsDifferentManaValues() = scenario {
        alice.battlefield(*Array(5) { "Forest" })
        alice.hand(rest)
        alice.graveyard(byValue[1], relicTwin)
        assertFailsWith<IllegalArgumentException> { alice.casts(rest, x = 2, targets = listOf(byValue[1], relicTwin)) }
    }

    // CR 502.3: each stays tapped through its own controller's next untap step: Bob's creature in his turn, the Snapjaw in Alice's next
    @Test
    fun snapjawAndItsTargetSkipTheirOwnControllersNextUntap() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(snapjaw)
        alice.library("Island", "Island")
        bob.battlefield(bear)
        bob.library("Island", "Island")
        alice.casts(snapjaw)
        resolveAll()
        playOut(bear)
        expect { snapjaw.tapped shouldBe true; bear.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { bear.tapped shouldBe true; snapjaw.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { snapjaw.tapped shouldBe true; bear.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { bear.tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { snapjaw.tapped shouldBe false }
    }

    private fun Scenario.tomeAfterLosing(times: Int) {
        alice.battlefield(tome, "Swamp", "Swamp")
        alice.hand(*Array(times) { bleed })
        alice.library("Swamp")
        bob.library("Island")
        repeat(times) { alice.casts(bleed); playOut() }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
    }

    // CR 603.4, 119.3: 2 life lost this turn makes a Zombie
    @Test
    fun tomeMakesAZombieAfterTwoLifeLost() = scenario {
        tomeAfterLosing(2)
        expect { alice.battlefield has "Zombie Token" }
    }

    // CR 603.4: 1 life lost isn't enough
    @Test
    fun tomeMakesNothingAfterOneLifeLost() = scenario {
        tomeAfterLosing(1)
        expect { alice.battlefield lacks "Zombie Token" }
    }
}
