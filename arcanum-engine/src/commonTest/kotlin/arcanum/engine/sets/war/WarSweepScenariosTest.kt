package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * WAR sweep: siblings of the bugs the set's chunks found, played with invented cards. Chunk 04 made "one or more counters are put on" one
 * trigger per event on holders named in the plural and one per holder on "a creature"; chunk 05 made "that many" after an "any number" choice
 * that number, not the trigger's damage; chunk 06 made the counters one damage event puts one event; chunk 08 kept "another target" off the
 * first target; chunk 02 let "put … counters …, then [B]" reach the generic ", then" rule.
 */
class WarSweepScenariosTest {
    private val conduit = Cards.invent("Wsw Spark Conduit", "{3}{R}{R}", "Enchantment",
        "Whenever you put one or more counters on a permanent or player, this enchantment deals that much damage to target opponent, creature an opponent controls, or planeswalker an opponent controls.")
    private val growth = Cards.invent("Wsw Twin Growth", "{G}", "Instant", "Put two +1/+1 counters on target creature.")
    private val bloom = Cards.invent("Wsw Wide Bloom", "{G}", "Instant", "Put a +1/+1 counter on each creature you control.")
    private val raider = Cards.invent("Wsw Hoard Raider", "{2}{R}", "Creature — Human Pirate",
        "Whenever this creature deals combat damage to a player, discard any number of cards, then draw that many cards.", "3/3")
    private val turncoat = Cards.invent("Wsw Turncoat Order", "{R}", "Sorcery",
        "Target creature an opponent controls deals damage equal to its power to another target creature that player controls.")
    private val levy = Cards.invent("Wsw Blood Levy", "{2}{B}", "Sorcery",
        "Each opponent loses 2 life. You gain life equal to the life lost this way.")
    private val watcher = Cards.invent("Wsw Rot Watcher", "{1}{B}", "Enchantment",
        "Whenever one or more -1/-1 counters are put on one or more creatures, you gain 1 life.")
    private val wilt = Cards.invent("Wsw Wilting Breath", "{1}{B}", "Sorcery",
        "Put a -1/-1 counter on each creature your opponents control. Draw a card.")
    private val brawl = Cards.invent("Wsw Pit Brawl", "{G}", "Sorcery", "Target creature you control fights target creature you don't control.")
    private val hound = Cards.invent("Wsw Blight Hound", "{1}{B}", "Creature — Dog", "Wither", "2/2")
    private val jackal = Cards.invent("Wsw Blight Jackal", "{1}{B}", "Creature — Jackal", "Wither", "2/2")
    private val rat = Cards.invent("Wsw Blight Rat", "{1}{B}", "Creature — Rat", "Wither", "1/3")
    private val bear = Cards.invent("Wsw Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("Wsw Ridge Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val ogre = Cards.invent("Wsw Hill Ogre", "{3}{R}", "Creature — Ogre", "", "3/3")
    private val verdict = Cards.invent("Wsw Ossuary Verdict", "{2}{B}{G}", "Enchantment", """
        Whenever one or more cards leave your graveyard, choose one that hasn't been chosen this turn —
        • Draw a card.
        • Create a Treasure token.
        • Create a 2/2 black Zombie Druid creature token.
    """.trimIndent())
    private val purge = Cards.invent("Wsw Grave Purge", "{B}", "Instant", "Exile target player's graveyard.")
    private val exhale = Cards.invent("Wsw Acid Exhale", "{B}", "Instant", """
        As an additional cost to cast this spell, behold a Dragon or pay {1}. (To behold a Dragon, choose a Dragon you control or reveal a Dragon card from your hand.)
        Target creature gets -3/-3 until end of turn.
    """.trimIndent())
    private val drake = Cards.invent("Wsw Ember Drake", "{3}{R}", "Creature — Dragon", "Flying", "3/3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    /** Passes priority until the Stack is empty, answering target decisions with [targets] in turn (players by name), yes to a may, triggers
     * in the order offered and mana with the engine's suggestion. */
    private fun Scenario.resolveWith(vararg targets: String) {
        val queue = ArrayDeque(targets.toList())
        var guard = 0
        while (guard++ < 40) {
            when (val d = pending) {
                is Decision.Targets -> answer(Answer.Targets(listOf(target(queue.removeFirstOrNull() ?: fail("No target given for ${d.slot}")))))
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                null -> if (state.stack.isEmpty()) return else allPass()
                else -> fail("Unexpected decision $d")
            }
        }
    }

    // CR 603.2c, 122.6: "you put one or more counters on a permanent or player": two counters put on one creature at once are one occurrence,
    // one trigger dealing 2 damage (it triggered once for each counter, 1 damage each); 3 players, the second target would be Bob's
    @Test
    fun countersPutOnOneHolderAreOneTrigger() = scenario(players = 3) {
        alice.battlefield(conduit, bear, "Forest")
        alice.hand(growth)
        alice.casts(growth, target = bear)
        resolveWith("carol", "bob")
        expect {
            bear.counters(p1p1) shouldBe 2
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 603.2c: counters put on two creatures at once are two occurrences of "on a permanent": one trigger for each, 1 damage each
    @Test
    fun countersPutOnTwoHoldersAtOnceAreOneTriggerEach() = scenario(players = 3) {
        alice.battlefield(conduit, bear, elk, "Forest")
        alice.hand(bloom)
        alice.casts(bloom)
        resolveWith("carol", "bob")
        expect {
            bear.counters(p1p1) shouldBe 1
            elk.counters(p1p1) shouldBe 1
            carol.life shouldBe 19
            bob.life shouldBe 19
        }
    }

    // CR 608.2c, 701.9a: in a combat damage trigger, "that many" after "discard any number of cards, then" is the cards discarded (one), not
    // the 3 damage dealt
    @Test
    fun thatManyAfterADiscardOfAnyNumberIsTheCardsDiscarded() = scenario {
        alice.battlefield(raider)
        alice.hand("Mountain", "Forest")
        alice.library("Island", "Island", "Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.CombatDamage)
        var guard = 0
        while (guard++ < 20) {
            when (val d = pending) {
                is Decision.ChooseObjects -> alice.chooses("Mountain")
                is Decision.May -> answer(Answer.YesNo(true))
                null -> if (state.stack.isEmpty()) break else allPass()
                else -> fail("Unexpected decision $d")
            }
        }
        expect {
            bob.life shouldBe 17
            alice.graveyard has "Mountain"
            alice.hand.size shouldBe 2
            alice.library.size shouldBe 3
        }
    }

    // CR 115.3: "another target creature that player controls" can't be the first target, and is a creature of the first target's
    // controller (Bob's, not Carol's); 3 players
    @Test
    fun anotherTargetCreatureIsNotTheFirstOne() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(turncoat)
        bob.battlefield(elk, bear)
        carol.battlefield(ogre)
        alice.casts(turncoat)
        val first = pending as? Decision.Targets ?: fail("No target asked: $pending")
        assertEquals(true, target(elk) in first.options && target(ogre) in first.options)
        targets(elk)
        val second = pending as? Decision.Targets ?: fail("No second target asked: $pending")
        assertEquals(false, target(elk) in second.options, "the first target offered again")
        assertEquals(false, target(ogre) in second.options, "a creature of another opponent offered")
        assertEquals(true, target(bear) in second.options)
        targets(bear)
        resolveWith()
        expect { bob.graveyard has bear }
    }

    // CR 603.2c, 700.2: a modal "whenever one or more cards leave your graveyard" triggers once for three cards exiled at once (it triggered
    // once for each card when its modes followed): one mode chosen, one card drawn, no Treasure or Zombie
    @Test
    fun aModalOneOrMoreTriggerTriggersOnceForTheBatch() = scenario {
        alice.battlefield(verdict, "Swamp")
        alice.graveyard("Island", "Island", "Island")
        alice.library("Forest", "Forest", "Forest")
        alice.hand(purge)
        alice.casts(purge, target = "alice")
        var modes = 0
        var guard = 0
        while (guard++ < 30) {
            when (val d = pending) {
                is Decision.Modes -> { modes++; answer(Answer.Modes(listOf(d.options.first { it.available }.index))) }
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                null -> if (state.stack.isEmpty()) break else allPass()
                else -> fail("Unexpected decision $d")
            }
        }
        assertEquals(1, modes, "modes chosen")
        expect {
            alice.exile.size shouldBe 3
            alice.hand.size shouldBe 1
            alice.battlefield.size shouldBe 2
        }
    }

    // CR 701.20a: "If the cost to cast a spell … includes revealing a card, … the card remains revealed from the time the spell … is announced
    // until the time it leaves the stack" (the miracle fix kept a card revealed for its triggers only): the Dragon card beheld from the hand
    // is seen by the other player while the spell is on the Stack, and hidden again once it has resolved
    @Test
    fun aCardRevealedForACostStaysRevealedWhileTheSpellIsOnTheStack() = scenario {
        alice.battlefield("Swamp")
        alice.hand(exhale, drake)
        bob.battlefield(bear)
        alice.casts(exhale, target = bear, option = "Behold", choosing = listOf(drake))
        val revealed = card(drake)
        assertEquals(1, state.stack.size)
        assertTrue(revealed in Host.visible(state, bob.id), "while the spell is on the Stack")
        resolveWith()
        assertTrue(state.stack.isEmpty())
        assertFalse(revealed in Host.visible(state, bob.id), "hidden again once the spell has left the Stack")
        expect {
            bob.graveyard has bear
            alice.hand has drake
        }
    }

    // CR 119.3, 608.2c: "the life lost this way" is all the life the opponents lost: 2 each from two opponents, 4 gained
    @Test
    fun lifeLostThisWayCountsEveryOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(levy)
        alice.casts(levy)
        resolveWith()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 24
        }
    }

    // CR 122.6, 603.2c, 608.2c: a -1/-1 counter on each creature of two opponents at once is one event: "one or more counters are put on one or
    // more creatures" triggers once
    @Test
    fun countersOnEachOpponentsCreaturesAreOneEventThenDraw() = scenario(players = 3) {
        alice.battlefield(watcher, "Swamp", "Swamp")
        alice.hand(wilt)
        alice.library("Island", "Island")
        bob.battlefield(bear, elk)
        carol.battlefield(ogre)
        alice.casts(wilt)
        resolveWith()
        expect {
            bear.counters(m1m1) shouldBe 1
            elk.counters(m1m1) shouldBe 1
            ogre.counters(m1m1) shouldBe 1
            alice.life shouldBe 21
            alice.hand.size shouldBe 1
        }
    }

    // CR 701.14a, 702.80a, 603.2c: two creatures with wither fight: their damage is dealt at once, the -1/-1 counters it puts on both are one
    // event, one trigger
    @Test
    fun witherCreaturesFightingPutTheirCountersAsOneEvent() = scenario {
        alice.battlefield(watcher, hound, "Forest")
        alice.hand(brawl)
        bob.battlefield(rat)
        alice.casts(brawl, targets = listOf(hound, rat))
        resolveWith()
        expect {
            rat.counters(m1m1) shouldBe 2
            hound.counters(m1m1) shouldBe 1
            alice.life shouldBe 21
        }
    }

    // CR 510.2, 702.80a, 603.2c: two attackers with wither dealing combat damage to their blockers at once put their -1/-1 counters as one
    // event: one trigger
    @Test
    fun witherCombatDamageToTwoBlockersIsOneCounterEvent() = scenario {
        alice.battlefield(watcher, hound, jackal)
        bob.battlefield(bear, elk)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound, jackal)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to hound, elk to jackal)
        advanceTo(TurnStep.CombatDamage)
        resolveWith()
        expect {
            bob.graveyard has bear
            elk.counters(m1m1) shouldBe 2
            alice.life shouldBe 21
        }
    }
}
