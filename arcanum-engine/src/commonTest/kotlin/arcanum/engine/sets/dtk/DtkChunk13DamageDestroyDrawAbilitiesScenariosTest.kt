package arcanum.engine.sets.dtk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK chunk 13: a Dragon killed by the spell that asks for one, Dragons targeted by opponents, walls attacking with their toughness, a sweep
 * that counts the others twice, a loyalty ability making mana, a creature untapped for its own ability, hexproof lost by attacking. */
class DtkChunk13DamageDestroyDrawAbilitiesScenariosTest {
    private val rage = Cards.invent("Sorrin's Rage", "{4}{R}", "Instant",
        "Sorrin's Rage deals 5 damage to any target. If you control no Dragons, Sorrin's Rage deals 2 damage to you.")
    private val stormcrag = Cards.invent("Stormcrag Regent", "{2}{R}{R}", "Creature — Dragon", """
        Flying
        Whenever a Dragon you control becomes the target of a spell or ability an opponent controls, this creature deals 3 damage to that player.
    """, "4/4")
    private val rampart = Cards.invent("Rampart Formation", "{1}{G}", "Enchantment", """
        Each creature you control assigns combat damage equal to its toughness rather than its power.
        {G}: Target creature with defender can attack this turn as though it didn't have defender.
        {2}{G}: Creatures you control get +0/+1 until end of turn.
    """)
    private val doomcaller = Cards.invent("Doomcaller Regent", "{5}{B}{B}", "Creature — Dragon", """
        Flying
        When this creature enters, if you cast it from your hand and there are five or more other creatures on the battlefield, destroy all other creatures.
    """, "5/6")
    private val sorrin = Cards.invent("Sorrin Unbroken", "{2}{G}{U}{R}", "Legendary Planeswalker — Sorrin", """
        [+1]: Draw a card, then add one mana of any color.
        [−2]: Create a 4/4 red Dragon creature token with flying.
        [−8]: Search your library for any number of Dragon creature cards, put them onto the battlefield, then shuffle.
    """, loyalty = "4")
    private val scribe = Cards.invent("Breeze Scribe", "{2}{U}", "Creature — Human Monk", """
        {U}, {T}: Draw a card, then discard a card.
        Whenever you cast a noncreature spell, untap this creature.
    """, "2/1")
    private val ojuran = Cards.invent("Dragonlord Ojuran", "{3}{W}{U}", "Legendary Creature — Elder Dragon", """
        Flying
        Dragonlord Ojuran has hexproof as long as it's untapped.
        Whenever Dragonlord Ojuran deals combat damage to a player, look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
    """, "5/4")
    private val spark = Cards.invent("Dtk13 Spark", "{R}", "Instant", "Dtk13 Spark deals 1 damage to target creature.")
    private val lull = Cards.invent("Dtk13 Lull", "{U}", "Instant", "Tap up to two target creatures.")
    private val salve = Cards.invent("Dtk13 Salve", "{U}", "Instant", "You gain 1 life.")
    private val dragon = Cards.invent("Dtk13 Dragon", "{5}{R}", "Creature — Dragon", "", "5/5")
    private val wall = Cards.invent("Dtk13 Wall", "{1}{G}", "Creature — Wall", "Defender", "0/4")
    private val bear = Cards.invent("Dtk13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val pup = Cards.invent("Dtk13 Pup", "{R}", "Creature — Dog", "", "1/1")
    private val ox = Cards.invent("Dtk13 Ox", "{3}{W}", "Creature — Ox", "", "2/4")

    // CR 608.2c, 704.3: the Dragon dealt lethal damage is still there while the spell resolves
    @Test
    fun aDragonTheRageKillsStillCounts() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", dragon)
        alice.hand(rage)
        alice.casts(rage, target = dragon)
        playOut()
        expect {
            alice.graveyard has dragon
            alice.life shouldBe 20
        }
    }

    // CR 608.2c: an opponent's Dragon doesn't count
    @Test
    fun theRageBurnsAPlayerWithoutDragons() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rage)
        bob.battlefield(dragon)
        alice.casts(rage, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 18
        }
    }

    // CR 603.2c, 115.1: once for each Dragon targeted, the damage to the one player who targeted it; your own spells don't count
    @Test
    fun targetingDragonsHurtsTheOpponentWhoDidIt() = scenario(players = 3) {
        alice.battlefield(stormcrag, dragon, ox, "Mountain")
        alice.hand(spark)
        carol.battlefield("Island", "Mountain")
        carol.hand(lull, spark)
        turn(active = carol)
        carol.casts(lull, targets = listOf(stormcrag, dragon))
        playOut()
        expect { carol.life shouldBe 14 }
        carol.casts(spark, target = ox)
        playOut()
        carol.passes()
        alice.casts(spark, target = dragon)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 14
        }
    }

    // CR 510.1a, 702.3b
    @Test
    fun aWallAttacksWithItsToughness() = scenario {
        alice.battlefield(rampart, wall, "Forest", "Forest", "Forest", "Forest")
        alice.activates(rampart, ability = 0, target = wall)
        playOut()
        alice.activates(rampart, ability = 1)
        playOut()
        hits(wall)
        expect { bob.life shouldBe 15 }
    }

    // CR 603.4: five others, whoever controls them
    @Test
    fun theDoomcallerDestroysFiveOthers() = scenario {
        alice.battlefield(*Array(7) { "Swamp" }, bear, ox)
        alice.hand(doomcaller)
        bob.battlefield(bear, ox, pup)
        alice.casts(doomcaller)
        playOut()
        expect {
            alice.battlefield has doomcaller
            listOf(bear, ox).forEach { alice.graveyard has it }
            listOf(bear, ox, pup).forEach { bob.graveyard has it }
        }
    }

    // CR 603.4: with only four others left as the ability resolves, it does nothing
    @Test
    fun theDoomcallerCountsAgainOnResolution() = scenario {
        alice.battlefield(*Array(7) { "Swamp" }, bear, ox)
        alice.hand(doomcaller)
        bob.battlefield(bear, ox, pup, "Mountain")
        bob.hand(spark)
        alice.casts(doomcaller)
        allPass()
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.casts(spark, target = pup)
        playOut()
        expect {
            bob.graveyard has pup
            listOf(bear, ox).forEach { alice.battlefield has it }
            listOf(bear, ox).forEach { bob.battlefield has it }
        }
    }

    // CR 605.1a: a loyalty ability is never a mana ability: it uses the Stack, and the colour is chosen as it resolves
    @Test
    fun sorrinDrawsThenAddsMana() = scenario {
        alice.battlefield(sorrin, counters = listOf(CounterKind.Loyalty to 4))
        alice.library("Island", "Island")
        alice.activates(sorrin)
        assertEquals(1, state.stack.size)
        assertTrue(alice.pool.isEmpty())
        playOut()
        answer(Answer.ColorChoice(Color.Green))
        assertEquals(listOf<Color?>(Color.Green), alice.pool.map { it.color })
        expect {
            alice.hand has "Island"
            sorrin.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 602.5a, 603.2: untapped by its own trigger, it is activated a second time
    @Test
    fun theScribeUntapsForASecondLook() = scenario {
        alice.battlefield(scribe, "Island", "Island", "Island")
        alice.hand(salve)
        alice.library("Plains", "Forest", "Swamp")
        alice.activates(scribe)
        playOut("Plains")
        expect { scribe.tapped shouldBe true }
        alice.casts(salve)
        playOut()
        expect { scribe.tapped shouldBe false }
        alice.activates(scribe)
        playOut("Forest")
        expect {
            alice.graveyard has "Plains"
            alice.graveyard has "Forest"
            alice.library.names shouldBe listOf("Swamp")
        }
    }

    // CR 702.11b, 611.3a: hexproof only while untapped; CR 401.4: its controller picks the order of the cards put on the bottom
    @Test
    fun ojuranLosesHexproofByAttacking() = scenario {
        alice.battlefield(ojuran, ox)
        alice.library("Forest", "Swamp", "Mountain", "Plains", "Island")
        bob.battlefield("Mountain", "Mountain")
        bob.hand(spark, spark)
        alice.passes()
        bob.casts(spark)
        assertFalse(target(ojuran) in decision<Decision.Targets>().options)
        playOut(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ojuran)
        alice.passes()
        bob.casts(spark, target = ojuran)
        playOut()
        expect { ojuran.view.obj?.damage shouldBe 1 }
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        alice.chooses("Swamp")
        alice.chooses("Mountain", "Forest")
        resolveAll()
        expect {
            bob.life shouldBe 15
            alice.hand has "Swamp"
            alice.library.names shouldBe listOf("Plains", "Island", "Mountain", "Forest")
        }
    }
}
