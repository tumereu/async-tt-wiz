package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** AKH chunk 08: -1/-1 counters put on your own and other creatures. */
class AkhChunk08PutCountersScenariosTest {
    private val minusOne = CounterKind.PowerToughness(-1, -1)

    private val initiate = Cards.invent("Conduit Initiate", "{1}{G}", "Creature — Human Druid", """
        When this creature enters, put three -1/-1 counters on target creature you control.
        {T}, Remove a -1/-1 counter from this creature: Add one mana of any color.
    """.trimIndent(), "3/4")
    private val scarab = Cards.invent("Ruinous Scarab", "{3}{B}{G}", "Creature — Insect", """
        When this creature enters, put a -1/-1 counter on target creature you control.
        Whenever this creature attacks, remove a -1/-1 counter from target creature you control and put a -1/-1 counter on up to one target creature defending player controls.
    """.trimIndent(), "4/5")
    private val nefret = Cards.invent("Nefret, Vizier of Venoms", "{B}{G}", "Legendary Creature — Human Cleric", """
        Whenever Nefret deals combat damage to a player, you may put a -1/-1 counter on target creature.
        Whenever you put one or more -1/-1 counters on a creature, create a 1/1 green Snake creature token with deathtouch.
    """.trimIndent(), "2/2")
    private val influence = Cards.invent("Seshet's Influence", "{4}{B}{B}", "Sorcery",
        "Put a -1/-1 counter on each creature you don't control. You may search your library and/or graveyard for a card named Seshet, Death Wielder, reveal it, and put it into your hand. If you search your library this way, shuffle.")
    private val seshet = Cards.invent("Seshet, Death Wielder", "{5}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+2]: Put a -1/-1 counter on up to one target creature.
        [−3]: Destroy target creature with a -1/-1 counter on it.
        [−10]: Return all creature cards from your graveyard to the battlefield.
    """.trimIndent(), loyalty = "5")
    private val torment = Cards.invent("Exquisite Torment", "{2}{B}", "Instant", "Distribute two -1/-1 counters among one or two target creatures.")

    private val dart = Cards.invent("Akh08 Wither Dart", "{B}", "Instant", "Put a -1/-1 counter on target creature.")
    private val ox = Cards.invent("Akh08 Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val heron = Cards.invent("Akh08 Heron", "{2}{U}", "Creature — Bird", "", "2/2")
    private val elf = Cards.invent("Akh08 Elf", "{1}{G}", "Creature — Elf", "", "3/3")

    // CR 603.3d, 122.1: its own enters trigger may target it; three -1/-1 counters make the 3/4 a 0/1 (CR 613.4c)
    @Test
    fun initiatePutsThreeCountersOnItself() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.battlefield(elf)
        alice.hand(initiate)
        alice.casts(initiate)
        resolveAll()
        targets(initiate)
        resolveAll()
        expect {
            initiate.counters(minusOne) shouldBe 3
            initiate.power shouldBe 0
            initiate.toughness shouldBe 1
            elf.counters(minusOne) shouldBe 0
        }
    }

    // CR 605.1a, 118.3: removing a -1/-1 counter from itself pays for one mana of the chosen color, and the creature grows (CR 613.4c)
    @Test
    fun initiateRemovesACounterForManaOfAnyColor() = scenario {
        alice.battlefield(initiate, counters = listOf(minusOne to 3))
        alice.activates(initiate, color = Color.Blue)
        expect {
            initiate.counters(minusOne) shouldBe 2
            initiate.power shouldBe 1
            initiate.tapped shouldBe true
            alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Blue)
        }
    }

    // CR 508.5: with three players only the attacked player's creatures may be the second target (CR 115.1); one counter moves from yours
    @Test
    fun scarabMovesACounterOntoACreatureOfTheDefendingPlayer() = scenario(players = 3) {
        alice.battlefield(scarab)
        alice.battlefield(elf, counters = listOf(minusOne to 1))
        bob.battlefield(ox)
        carol.battlefield(heron)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scarab, defender = "bob")
        while (pending !is Decision.Targets) resolve()
        targets(elf)
        val second = decision<Decision.Targets>()
        assertEquals(listOf(target(ox)), second.options)
        assertEquals(0, second.min)
        targets(ox)
        resolveAll()
        expect {
            elf.counters(minusOne) shouldBe 0
            ox.counters(minusOne) shouldBe 1
            heron.counters(minusOne) shouldBe 0
        }
    }

    // CR 115.6: "up to one" chosen as none; the counter is still removed from the first target
    @Test
    fun scarabRemovesACounterWithNoSecondTarget() = scenario {
        alice.battlefield(scarab)
        alice.battlefield(elf, counters = listOf(minusOne to 1))
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scarab)
        while (pending !is Decision.Targets) resolve()
        targets(elf)
        targets()
        resolveAll()
        expect {
            elf.counters(minusOne) shouldBe 0
            ox.counters(minusOne) shouldBe 0
        }
    }

    // CR 510.3a, 603.2c: combat damage to a player, then the counter it puts makes a Snake (CR 111.1)
    @Test
    fun nefretsCombatDamageCounterMakesASnake() = scenario {
        alice.battlefield(nefret)
        bob.battlefield(ox)
        hits(nefret, picks = listOf(ox))
        expect {
            bob.life shouldBe 18
            ox.counters(minusOne) shouldBe 1
            tokens("Snake Token").size shouldBe 1
        }
    }

    // CR 122.6, 603.2c: counters divided among two creatures are one occurrence for each creature (rulings register, SNC): two Snakes;
    // counters an opponent's spell puts make none ("you put")
    @Test
    fun nefretMakesASnakeForEachCreatureYouPutCountersOn() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(nefret)
        alice.hand(torment)
        bob.battlefield("Swamp")
        bob.battlefield(ox, heron)
        bob.hand(dart)
        alice.casts(torment, targets = listOf(ox, heron))
        playOut()
        expect {
            ox.counters(minusOne) shouldBe 1
            heron.counters(minusOne) shouldBe 1
            tokens("Snake Token").size shouldBe 2
        }
        alice.passes()
        bob.casts(dart, target = nefret)
        resolveAll()
        expect {
            nefret.counters(minusOne) shouldBe 1
            tokens("Snake Token").size shouldBe 2
            stack.isEmpty()
        }
    }

    // CR 122.6, 603.2c: with three players a counter on each creature you don't control, a Snake for each; CR 701.23a: the named card found
    // in the graveyard, no shuffle needed
    @Test
    fun influenceHitsEachOpponentsCreaturesAndFindsTheWalkerInTheGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.battlefield(nefret)
        alice.hand(influence)
        alice.graveyard(seshet)
        bob.battlefield(ox)
        carol.battlefield(heron)
        alice.casts(influence)
        playOut(seshet, options = listOf("graveyard"))
        expect {
            ox.counters(minusOne) shouldBe 1
            heron.counters(minusOne) shouldBe 1
            nefret.counters(minusOne) shouldBe 0
            tokens("Snake Token").size shouldBe 2
            seshet.zone shouldBe Zone.Hand
        }
    }

    // CR 606.4, 115.1, 608.2b: -3 may target only a creature with a -1/-1 counter on it
    @Test
    fun seshetDestroysOnlyACreatureWithACounter() = scenario {
        alice.battlefield(seshet, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(ox, counters = listOf(minusOne to 1))
        bob.battlefield(heron)
        alice.activates(seshet, ability = 1)
        assertEquals(listOf(target(ox)), decision<Decision.Targets>().options)
        targets(ox)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Graveyard
            heron.zone shouldBe Zone.Battlefield
            seshet.counters(CounterKind.Loyalty) shouldBe 2
        }
    }
}
