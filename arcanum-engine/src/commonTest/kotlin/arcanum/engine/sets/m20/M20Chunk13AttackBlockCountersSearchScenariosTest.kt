package arcanum.engine.sets.m20

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** M20 chunk 13, played: must-attack and must-block (3 players), a death counter, a power set by a count, the extra trigger from entering, the named search and the reveal of four cards. The cards are invented, with the real cards' oracle text. */
class M20Chunk13AttackBlockCountersSearchScenariosTest {
    private val recluse = Cards.invent("Cragbound Brute M20c13", "{4}{R}", "Creature — Ogre Berserker", "This creature attacks each combat if able.", "6/5")
    private val lure = Cards.invent("Lure Hart M20c13", "{3}{G}", "Creature — Elk", "All creatures able to block this creature do so.", "2/2")
    private val watchman = Cards.invent("Dutiful Watchman M20c13", "{2}{W}", "Creature — Human Soldier", """
        Vigilance (Attacking doesn't cause this creature to tap.)
        When this creature dies, put a +1/+1 counter on target creature you control.
    """.trimIndent(), "3/2")
    private val marshal = Cards.invent("Oakheart Marshal M20c13", "{1}{G}{W}", "Creature — Treefolk Soldier", """
        Oakheart Marshal M20c13's power is equal to the number of creatures you control.
        {3}{G}{W}: Create a 1/1 white Soldier creature token.
    """.trimIndent(), "*/5")
    private val horror = Cards.invent("Swampwood Horror M20c13", "{2}{B}{G}{U}", "Legendary Creature — Elemental Horror", """
        Deathtouch, lifelink
        If a permanent entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
    """.trimIndent(), "3/5")
    private val gladdener = Cards.invent("Hearth Gladdener M20c13", "{1}{W}", "Creature — Human Cleric",
        "Whenever another creature you control enters, you gain 1 life.", "1/1")
    private val stag = Cards.invent("Mossy Stag M20c13", "{3}{G}{G}", "Creature — Elk Spirit", """
        Trample
        When this creature enters, you may search your library and/or graveyard for a card named Tessa, Grove Keeper M20c13, reveal it, and put it into your hand. If you search your library this way, shuffle.
    """.trimIndent(), "3/3")
    private val tessa = Cards.invent("Tessa, Grove Keeper M20c13", "{3}{G}", "Legendary Planeswalker — Tessa", "[+1]: You gain 1 life.", loyalty = "3")
    private val taskmaster = Cards.invent("Gobbo Taskmaster M20c13", "{3}{R}", "Creature — Goblin", """
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        When this creature enters, reveal the top four cards of your library. Put all Goblin cards revealed this way into your hand and the rest on the bottom of your library in any order.
    """.trimIndent(), "2/2")
    private val gobbo = Cards.invent("Tunnel Gobbo M20c13", "{R}", "Creature — Goblin", "", "1/1")
    private val gobbo2 = Cards.invent("Burrow Gobbo M20c13", "{R}", "Creature — Goblin", "", "1/1")
    private val bear = Cards.invent("Hollow Bear M20c13", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Grey Wolf M20c13", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val hound = Cards.invent("Pale Hound M20c13", "{1}{B}", "Creature — Hound", "", "2/2")
    private val bolt = Cards.invent("Sear M20c13", "{R}", "Instant", "Destroy target creature.")

    // CR 508.1d: a creature that attacks each combat if able must attack
    @Test
    fun recluseMustAttackEachCombat() = scenario {
        alice.battlefield(recluse)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
    }

    // CR 509.1c, 102.2: only the defending player's creatures must block it (3 players): bob's two, not carol's
    @Test
    fun everyCreatureAbleToBlockTheLureMust() = scenario(players = 3) {
        alice.battlefield(lure)
        bob.battlefield(bear, wolf)
        carol.battlefield(hound)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lure)
        allPass()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { it.blocks.map { b -> b.blocker }.toSet() == setOf(card(bear), card(wolf)) })
    }

    // CR 700.4, 603.10a, 122.1: its death puts a counter on a creature you control (the only one left)
    @Test
    fun watchmanDiesAndPutsACounterOnAnotherCreature() = scenario {
        alice.battlefield(watchman, bear, "Mountain")
        alice.hand(bolt)
        alice.casts(bolt, target = watchman)
        resolveAll()
        expect {
            watchman.zone shouldBe Zone.Graveyard
            bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 604.3, 208.2: the power follows the number of creatures you control, tokens included; bob's creatures don't count
    @Test
    fun marshalPowerCountsYourCreatures() = scenario {
        alice.battlefield(marshal, bear, "Forest", "Forest", "Forest", "Plains", "Plains")
        bob.battlefield(wolf)
        expect { marshal.power shouldBe 2 }
        alice.activates(marshal, ability = 0)
        resolveAll()
        expect { marshal.power shouldBe 3 }
    }

    // CR 603.2d: the entering creature triggers the watcher twice
    @Test
    fun horrorDoublesTheTriggerOfAnEnteringCreature() = scenario {
        alice.battlefield(horror, gladdener, "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.2d: only abilities of permanents its controller controls trigger an additional time (3 players)
    @Test
    fun horrorDoesNotDoubleAnOpponentsTrigger() = scenario(players = 3) {
        alice.battlefield(horror)
        bob.battlefield(gladdener, "Forest", "Forest")
        bob.hand(bear)
        turn(active = bob)
        bob.casts(bear)
        resolveAll()
        expect { bob.life shouldBe 21 }
    }

    // CR 701.23b, 701.24d: the named planeswalker is found in the library and goes to the hand
    @Test
    fun stagFindsTheNamedCardInTheLibrary() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(stag)
        alice.library(tessa, "Forest")
        alice.casts(stag)
        playOut(tessa, options = listOf("library"))
        expect { tessa.zone shouldBe Zone.Hand }
    }

    // CR 701.20a, 401.4: the top four are revealed, the Goblins go to the hand, the rest to the bottom
    @Test
    fun taskmasterRevealsFourAndTakesTheGoblins() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(taskmaster)
        alice.library(gobbo, "Forest", "Island", gobbo2, "Swamp")
        alice.casts(taskmaster)
        resolveAll()
        expect {
            gobbo.zone shouldBe Zone.Hand
            gobbo2.zone shouldBe Zone.Hand
            "Forest".zone shouldBe Zone.Library
            "Island".zone shouldBe Zone.Library
            "Swamp".zone shouldBe Zone.Library
        }
    }
}
