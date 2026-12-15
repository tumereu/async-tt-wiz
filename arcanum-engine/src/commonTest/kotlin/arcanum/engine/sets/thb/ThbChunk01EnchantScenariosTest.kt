package arcanum.engine.sets.thb

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 1 of THB: Auras with granted abilities that count down and destroy the Aura, doubling counters on the enchanted creature, a card-type
 * loss, the enchanted creature's controller as the one who is hurt or sacrifices, a creature returned under the Aura's controller, tokens when the
 * Aura goes to the graveyard, additional mana from an enchanted land, and an Aura with escape. */
class ThbChunk01EnchantScenariosTest {
    private val task = CounterKind.Named("task")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val pall = Cards.invent("Thb Pall of the Starved", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        This Aura enters with four task counters on it.
        Enchanted creature can't attack or block. It loses all abilities and has "{T}: Remove a task counter from Thb Pall of the Starved. Then if it has no task counters on it, destroy Thb Pall of the Starved."
    """)
    private val groves = Cards.invent("Thb Groves of Growth", "{2}{G}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, put a +1/+1 counter on enchanted creature.
        At the beginning of your upkeep, double the number of +1/+1 counters on enchanted creature.
    """)
    private val hallowed = Cards.invent("Thb Hallowed of the Deep", "{3}{U}", "Enchantment — Aura", """
        Enchant creature or enchantment
        Enchanted permanent is an enchantment and loses all other card types. (It still has its abilities, but it's no longer a creature.)
    """)
    private val morph = Cards.invent("Thb Morph to Minnow", "{2}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature loses all abilities and is a blue Fish with base power and toughness 0/1.
    """)
    private val dirge = Cards.invent("Thb Dirge of Doom", "{2}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +3/+3 and attacks each combat if able.
        When enchanted creature dies, this Aura deals 3 damage to that creature's controller.
    """)
    private val toll = Cards.invent("Thb Endless Toll", "{2}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has "At the beginning of your upkeep, sacrifice a creature."
    """)
    private val cloak = Cards.invent("Thb Cloak of the Howl", "{3}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +4/+4.
        When this Aura is put into a graveyard from the battlefield, create two 2/2 green Wolf creature tokens.
    """)
    private val servant = Cards.invent("Thb Servant's Return", "{2}{B}", "Enchantment — Aura", """
        Flash
        Enchant creature
        When enchanted creature dies, return that card to the battlefield under your control.
    """)
    private val haven = Cards.invent("Thb Haven of the Willow", "{1}{G}", "Enchantment — Aura", """
        Enchant land
        Whenever enchanted land is tapped for mana, its controller adds an additional {G}.
        {4}{G}, Sacrifice this Aura: Create a 2/2 green Wolf creature token. Activate only during your turn.
    """)
    private val scorn = Cards.invent("Thb Scorn of the Minotaur", "{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/-1.
        Escape—{2}{B}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)

    private val bear = Cards.invent("Thb Aura Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Aura Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val hawk = Cards.invent("Thb Aura Hawk", "{1}{U}", "Creature — Bird", "Flying", "2/2")
    private val kill = Cards.invent("Thb Aura Culling", "{0}", "Instant", "Destroy target creature.")

    // CR 614.1c, 122.1, 613.1f: it enters with four task counters; the creature loses flying and can't attack or block
    @Test
    fun pallEntersWithFourTaskCountersAndStripsTheCreature() = scenario {
        alice.battlefield("Plains", "Plains")
        bob.battlefield(hawk)
        alice.hand(pall)
        alice.casts(pall, target = hawk)
        playOut()
        expect {
            pall.counters(task) shouldBe 4
            hawk lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 113.10, 602.2, 701.34: the creature's controller activates the ability the Aura gave; one counter comes off and the Aura stays
    @Test
    fun pallLosesATaskCounterEachTimeTheCreatureTaps() = scenario {
        alice.battlefield(pall, counters = listOf(task to 3))
        bob.battlefield(hawk)
        attach(pall, hawk)
        turn(priority = bob)
        bob.activates(hawk)
        playOut()
        expect {
            pall.counters(task) shouldBe 2
            pall.zone shouldBe Zone.Battlefield
            hawk.tapped shouldBe true
        }
    }

    // CR 608.2c, 704.5: with the last counter removed the Aura is destroyed
    @Test
    fun pallIsDestroyedWhenTheLastTaskCounterComesOff() = scenario {
        alice.battlefield(pall, counters = listOf(task to 1))
        bob.battlefield(hawk)
        attach(pall, hawk)
        turn(priority = bob)
        bob.activates(hawk)
        playOut()
        expect {
            pall.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.10e: the one counter it puts on entering is doubled at each of the controller's upkeeps
    @Test
    fun grovesDoublesTheCountersOnEnchantedCreatureEachUpkeep() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(bear, counters = listOf(p1p1 to 2))
        alice.hand(groves)
        alice.library(ogre, ogre)
        bob.library(ogre, ogre)
        alice.casts(groves, target = bear)
        playOut()
        expect { bear.counters(p1p1) shouldBe 3 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            bear.counters(p1p1) shouldBe 6
            bear.power shouldBe 8
        }
    }

    // CR 205.1a, 613.1d: the creature is an enchantment only, its creature types go with its card type, and it keeps its abilities
    @Test
    fun hallowedMakesTheCreatureAnEnchantmentOnly() = scenario {
        alice.battlefield(hallowed, hawk)
        attach(hallowed, hawk)
        expect {
            hawk.types shouldBe listOf(CardType.Enchantment)
            hawk.subtypes shouldBe emptyList()
            hawk hasKeyword Keyword.Flying.kind
            hawk.power shouldBe null
        }
    }

    // CR 205.1a, 613.1d-f, 613.4b: a creature that is a Fish only: its Bird type and flying are gone, blue, 0/1
    @Test
    fun morphMakesTheCreatureABlueFish() = scenario {
        alice.battlefield(morph, hawk)
        attach(morph, hawk)
        expect {
            hawk.types shouldBe listOf(CardType.Creature)
            hawk.subtypes shouldBe listOf(Subtype("Fish"))
            hawk.colors shouldBe listOf(Color.Blue)
            hawk lacksKeyword Keyword.Flying.kind
            hawk.power shouldBe 0
            hawk.toughness shouldBe 1
        }
    }

    // CR 603.10a, 120.3: the damage goes to the controller of the creature that died (bob), not to the Aura's controller
    @Test
    fun dirgeHurtsTheDeadCreaturesController() = scenario {
        alice.battlefield(dirge)
        bob.battlefield(bear)
        attach(dirge, bear)
        bob.hand(kill)
        turn(priority = bob)
        expect { bear.power shouldBe 5 }
        bob.casts(kill, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            dirge.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // CR 603.10a, 400.7, 110.2: the card returns under the Aura's controller's control
    @Test
    fun servantReturnsTheCreatureUnderItsControllersControl() = scenario {
        alice.battlefield(servant)
        bob.battlefield(bear)
        attach(servant, bear)
        bob.hand(kill)
        turn(priority = bob)
        bob.casts(kill, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.controller shouldBe alice.id
        }
    }

    // CR 603.6c, 700.4: the Aura going to the graveyard because its creature died makes two Wolves for the Aura's controller
    @Test
    fun cloakMakesWolvesWhenItsCreatureDies() = scenario {
        alice.battlefield(cloak)
        bob.battlefield(bear)
        attach(cloak, bear)
        bob.hand(kill)
        turn(priority = bob)
        expect { bear.power shouldBe 6 }
        bob.casts(kill, target = bear)
        playOut()
        expect {
            cloak.zone shouldBe Zone.Graveyard
            assertEquals(2, alice.battlefield.names.count { it == "Wolf Token" })
            assertEquals(0, bob.battlefield.names.count { it == "Wolf Token" })
        }
    }

    // CR 113.10, 603.2: with three players only the enchanted creature's controller (carol) sacrifices at her own upkeep, and she picks which
    @Test
    fun tollMakesTheEnchantedCreaturesControllerSacrificeAtTheirUpkeep() = scenario(players = 3) {
        alice.battlefield(toll, bear)
        carol.battlefield(ogre, hawk)
        attach(toll, ogre)
        alice.library(bear, bear)
        bob.library(bear, bear)
        carol.library(bear, bear)
        turn(number = 2, active = carol, step = TurnStep.Untap)
        advanceTo(TurnStep.Upkeep)
        playOut(hawk)
        expect {
            hawk.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 106.12a, 605.1b: tapping bob's enchanted Forest adds {G} and the additional {G} to bob, not to the Aura's controller
    @Test
    fun havenAddsAnAdditionalManaForTheLandsController() = scenario {
        alice.battlefield(haven)
        bob.battlefield("Forest")
        attach(haven, "Forest")
        turn(priority = bob)
        bob.activates("Forest")
        playOut()
        expect {
            assertEquals(2, bob.pool.size)
            assertEquals(0, alice.pool.size)
        }
    }

    // CR 602.5d, 701.21a: on its controller's turn, paying {4}{G} and sacrificing the Aura (not the land) makes a Wolf for alice
    @Test
    fun havenSacrificesForAWolfOnItsControllersTurn() = scenario {
        alice.battlefield(haven, "Island", "Island", "Island", "Island", "Forest")
        bob.battlefield("Forest")
        attach(haven, "Forest")
        alice.activates(haven)
        playOut()
        expect {
            haven.zone shouldBe Zone.Graveyard
            "Forest".zone shouldBe Zone.Battlefield
            assertEquals(1, alice.battlefield.names.count { it == "Wolf Token" })
        }
    }

    // CR 602.5d: on bob's turn alice may not activate it
    @Test
    fun havenCantBeSacrificedOnAnotherPlayersTurn() = scenario {
        alice.battlefield(haven, "Island", "Island", "Island", "Island", "Forest")
        bob.battlefield("Forest")
        attach(haven, "Forest")
        turn(active = bob, priority = alice)
        assertFailsWith<Throwable> { alice.activates(haven) }
        expect { haven.zone shouldBe Zone.Battlefield }
    }

    // CR 702.138a, 303.4, 613.4c: cast from the graveyard by exiling two other cards, it enters attached to the creature it was cast on
    @Test
    fun scornIsCastWithEscapeFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield(bear)
        alice.graveyard(scorn, "Island", "Forest")
        alice.casts(scorn, target = bear, choosing = listOf("Island", "Forest"))
        playOut()
        expect {
            scorn.zone shouldBe Zone.Battlefield
            bear.power shouldBe 4
            bear.toughness shouldBe 1
            alice.exile has "Island"
            alice.exile has "Forest"
        }
    }
}
