package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import kotlin.test.Test

/** AKH chunk 07: -1/-1 counters put and removed, cards cycled or discarded, abilities activated. */
class AkhChunk07CountersAndDiscardsScenariosTest {
    private val minusOne = CounterKind.PowerToughness(-1, -1)
    private val flood = CounterKind.Named("flood")

    private val scorpion = Cards.invent("Spiritsting Scorpion", "{3}{B}", "Creature — Scorpion Demon", """
        When this creature enters, put two -1/-1 counters on target creature you control.
        When this creature dies, you may put a -1/-1 counter on target creature for each -1/-1 counter on this creature.
    """.trimIndent(), "4/5")
    private val bounty = Cards.invent("Bounty of the Floodplain", "{2}{G}{U}", "Enchantment",
        "At the beginning of your first main phase, remove all flood counters from this enchantment. If no counters were removed this way, put a flood counter on this enchantment and draw a card. Otherwise, add {C}{G}{U}.")
    private val greatmaw = Cards.invent("Stubborn Greatmaw", "{2}{G}", "Creature — Hippo", """
        When this creature enters, put two -1/-1 counters on target creature you control.
        Whenever you put one or more -1/-1 counters on this creature, remove a -1/-1 counter from another target creature you control.
    """.trimIndent(), "4/5")
    private val echo = Cards.invent("Echo of the Tomb", "{1}{B}", "Instant",
        "Return to your hand all cards in your graveyard that you cycled or discarded this turn.")
    private val tutor = Cards.invent("Stern Tutor", "{1}{R}", "Creature — Human Cleric",
        "Whenever an opponent activates an ability of an artifact, creature, or land on the battlefield, if it isn't a mana ability, this creature deals 2 damage to that player.", "2/2")

    private val spike = Cards.invent("Akh07 Spike", "{R}", "Instant", "Akh07 Spike deals 3 damage to target creature.")
    private val dart = Cards.invent("Akh07 Wither Dart", "{B}", "Instant", "Put a -1/-1 counter on target creature.")
    private val sift = Cards.invent("Akh07 Sift", "{1}", "Sorcery", "Draw a card, then discard a card.")
    private val strider = Cards.invent("Akh07 Dune Strider", "{3}{B}", "Creature — Beast", """
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """.trimIndent(), "3/3")
    private val ox = Cards.invent("Akh07 Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val heron = Cards.invent("Akh07 Heron", "{2}{U}", "Creature — Bird", "", "2/2")
    private val elf = Cards.invent("Akh07 Elf", "{1}{G}", "Creature — Elf", "", "3/3")
    private val brawler = Cards.invent("Akh07 Brawler", "{1}{R}", "Creature — Human Warrior", "{1}: This creature gets +1/+0 until end of turn.", "2/2")

    // CR 603.10a, 608.2h: the dies trigger counts the two -1/-1 counters its own enters trigger put on it, as it last existed on the battlefield
    @Test
    fun scorpionPutsOnItsTargetAsManyCountersAsItDiedWith() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        alice.hand(scorpion, spike)
        bob.battlefield(ox)
        alice.casts(scorpion, paying = listOf("Swamp", "Swamp#1", "Swamp#2", "Swamp#3"))
        resolveAll()
        targetsIfAsked(scorpion)
        resolveAll()
        expect { scorpion.counters(minusOne) shouldBe 2 }
        alice.casts(spike, target = scorpion)
        resolveAll()
        targetsIfAsked(ox)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            scorpion.zone shouldBe Zone.Graveyard
            ox.counters(minusOne) shouldBe 2
            ox.power shouldBe 1
        }
    }

    // CR 505.1a, 609.3: with no flood counter none is removed, so a flood counter and a card; the next turn the one counter is removed: {C}{G}{U}
    // (CR 608.2c, 106.4)
    @Test
    fun bountyDrawsWhenNoCounterIsRemovedAndAddsManaWhenOneIs() = scenario {
        turn(number = 2, active = alice, step = TurnStep.Upkeep)
        alice.battlefield(bounty)
        alice.library("Island", "Forest", "Swamp", "Plains")
        bob.library("Plains", "Plains")
        advanceTo(TurnStep.PrecombatMain)
        resolveAll()
        expect {
            bounty.counters(flood) shouldBe 1
            alice.hand.names.toSet() shouldBe setOf("Island", "Forest")
            alice.pool.size shouldBe 0
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        resolveAll()
        expect {
            bounty.counters(flood) shouldBe 0
            alice.hand.size shouldBe 3
            alice.pool.map { it.color }.toSet() shouldBe setOf<Color?>(null, Color.Green, Color.Blue)
            alice.pool.size shouldBe 3
        }
    }

    // CR 122.6: its own enters trigger putting -1/-1 counters on it is "you put"; an opponent's spell putting one is not (no trigger)
    @Test
    fun greatmawMovesACounterOffAnotherCreatureOnlyWhenYouPutCountersOnIt() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(elf, counters = listOf(minusOne to 2))
        alice.hand(greatmaw)
        bob.battlefield("Swamp")
        bob.hand(dart)
        alice.casts(greatmaw)
        resolveAll()
        targets(greatmaw)
        resolveAll()
        targetsIfAsked(elf)
        resolveAll()
        expect {
            greatmaw.counters(minusOne) shouldBe 2
            elf.counters(minusOne) shouldBe 1
        }
        alice.passes()
        bob.casts(dart, target = greatmaw)
        resolveAll()
        expect {
            greatmaw.counters(minusOne) shouldBe 3
            elf.counters(minusOne) shouldBe 1
            stack.isEmpty()
        }
    }

    // CR 702.29a, 400.7: the card cycled and the card discarded this turn return; the spell that resolved and a card put there earlier stay
    @Test
    fun echoReturnsOnlyTheCardsCycledOrDiscardedThisTurn() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(strider, sift, echo, ox)
        alice.graveyard(heron)
        alice.library("Island", "Island", "Island")
        alice.activates(strider)
        resolveAll()
        alice.casts(sift)
        resolveAll()
        alice.chooses(ox)
        resolveAll()
        expect { alice.graveyard.names.toSet() shouldBe setOf(heron, strider, sift, ox) }
        alice.casts(echo)
        resolveAll()
        expect {
            alice.hand has strider
            alice.hand has ox
            alice.graveyard.names.toSet() shouldBe setOf(heron, sift, echo)
        }
    }

    // CR 602.1, 605.1a, 603.4: an ability of a creature on the battlefield triggers it, a land's mana ability and cycling from the hand don't;
    // "that player" is the opponent who activated it, not the other one
    @Test
    fun tutorDamagesTheOpponentWhoActivatesANonManaAbilityOfAPermanent() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(tutor)
        bob.battlefield(brawler)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(strider)
        bob.library("Plains", "Plains")
        bob.activates("Mountain")
        expect { stack.isEmpty() }
        bob.activates(strider)
        resolveAll()
        expect {
            bob.life shouldBe 20
            bob.hand has "Plains"
        }
        bob.activates(brawler)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 20
            brawler.power shouldBe 3
        }
    }
}
