package arcanum.engine.sets.stx

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * STX chunk 13: a counter that exiles what it counters, a spell that exiles itself and four copies for a search (three players), two different
 * targets for damage, a delayed trigger for each blocker, discarding any number then drawing that many, a count of the graveyard after it, and
 * two statics that hold only for attackers or on your own turn. Invented cards with the real cards' oracle text.
 */
class StxChunk13CounterDamageDestroyDiscardDrawGainScenariosTest {
    private val rebuff = Cards.invent("Rebuff Notion", "{1}{U}", "Instant",
        "Counter target creature or planeswalker spell unless its controller pays {3}. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.")
    private val descent = Cards.invent("Wyrm's Descent", "{2}{R}", "Sorcery", """
        Wyrm's Descent deals 3 damage to each opponent. You may exile this spell and four cards named Wyrm's Descent from your graveyard. If you do, search your library for a Dragon creature card, put it onto the battlefield, then shuffle.
        A deck can have any number of cards named Wyrm's Descent.
    """)
    private val greeting = Cards.invent("Blasting Greeting", "{7}{R}", "Instant",
        "Blasting Greeting deals 5 damage to any target and 3 damage to any other target. Add {R}{R}{R}.")
    private val purge = Cards.invent("Warden Purge", "{2}{B}{B}", "Sorcery", """
        Destroy target creature or planeswalker.
        Whenever a creature blocks this turn, its controller loses 1 life.
    """)
    private val kindle = Cards.invent("Kindle the Past", "{2}{R}{R}", "Sorcery — Lesson",
        "Discard any number of cards, then draw that many cards. Then if there are seven or more cards in your graveyard, create a 3/2 red and white Spirit creature token.")
    private val historian = Cards.invent("Edge Chronicler", "{R/W}{R/W}{R/W}{R/W}", "Creature — Human Cleric",
        "Attacking creatures you control have double strike.", "2/3")
    private val zealot = Cards.invent("Siphon Zealot", "{1}{B}", "Creature — Human Warlock",
        "During your turn, this creature has lifelink.", "2/2")
    private val hexer = Cards.invent("Hopeful Hexer", "{2}{B}", "Creature — Human Warlock",
        "When this creature dies, if it had a +1/+1 counter on it, draw a card.", "2/3")
    private val smite = Cards.invent("Plain Smite", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Quiet Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dull Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val dragon = Cards.invent("Cinder Dragon", "{4}{R}", "Creature — Dragon", "", "4/4")
    private val bolt = Cards.invent("Spark Bolt", "{R}", "Instant", "Spark Bolt deals 1 damage to any target.")

    // CR 118.12, 614.1a: bob can't pay {3}: the creature spell is countered and goes to exile
    @Test
    fun rebuffExilesAnUnpaidCreatureSpell() = scenario {
        bob.battlefield("Forest", "Forest")
        bob.hand(bear)
        alice.battlefield("Island", "Island")
        alice.hand(rebuff)
        turn(active = bob)
        bob.casts(bear)
        bob.passes()
        alice.casts(rebuff, target = bear)
        resolveAll()
        if (pending is Decision.May) bob.answers(Answer.YesNo(false))
        resolveAll()
        expect {
            bear.zone shouldBe arcanum.api.Zone.Exile
            bob.graveyard lacks bear
        }
    }

    // CR 118.12: paying {3} saves the spell, which resolves normally
    @Test
    fun rebuffDoesNothingWhenThreeIsPaid() = scenario {
        bob.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        bob.hand(bear)
        alice.battlefield("Island", "Island")
        alice.hand(rebuff)
        turn(active = bob)
        bob.casts(bear)
        bob.passes()
        alice.casts(rebuff, target = bear)
        resolveAll()
        if (pending is Decision.May) bob.answers(Answer.YesNo(true))
        if (pending is Decision.ManaPayment) playOut()
        resolveAll()
        expect { bear.zone shouldBe arcanum.api.Zone.Battlefield }
    }

    // CR 115.1, 601.2c: an instant isn't a creature or planeswalker spell
    @Test
    fun rebuffCantTargetAnInstantSpell() = scenario {
        bob.battlefield("Mountain")
        bob.hand(bolt)
        alice.battlefield("Island", "Island")
        alice.hand(rebuff)
        turn(active = bob)
        bob.casts(bolt, target = "alice")
        bob.passes()
        assertFailsWith<IllegalArgumentException> { alice.casts(rebuff, target = bolt) }
    }

    // CR 118.12, 100.2a, 120.3: three players, each opponent takes 3; with four copies in the graveyard the spell and they are exiled and a Dragon fetched
    @Test
    fun descentHurtsEachOpponentAndFetchesADragonWithFourCopies() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(descent)
        alice.graveyard(descent, descent, descent, descent)
        alice.library(bear, dragon)
        alice.casts(descent)
        playOut("Cinder Dragon")
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 20
            dragon.zone shouldBe arcanum.api.Zone.Battlefield
            alice.exile.names.count { it == "Wyrm's Descent" } shouldBe 5
        }
    }

    // CR 118.12: without four copies in the graveyard the cost can't be paid, so only the damage happens
    @Test
    fun descentWithoutCopiesOnlyDamages() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(descent)
        alice.graveyard(descent, descent)
        alice.library(dragon)
        alice.casts(descent)
        playOut("Cinder Dragon")
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            dragon.zone shouldBe arcanum.api.Zone.Library
            alice.graveyard.names.count { it == "Wyrm's Descent" } shouldBe 3
        }
    }

    // CR 115.3, 120.3, 106.4: 5 to one target, 3 to another one (three players), then {R}{R}{R} in the pool
    @Test
    fun greetingHitsTwoDifferentTargetsAndAddsMana() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(greeting)
        alice.casts(greeting, targets = listOf("bob", "carol"))
        resolveAll()
        expect {
            bob.life shouldBe 15
            carol.life shouldBe 17
            alice.pool.size shouldBe 3
        }
    }

    // CR 115.3: the two targets must differ
    @Test
    fun greetingCantTargetTheSameOneTwice() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(greeting)
        assertFailsWith<IllegalArgumentException> { alice.casts(greeting, targets = listOf("bob", "bob")) }
    }

    // CR 603.7c, 509.1, 119.3: the creature dies; each creature that blocks this turn costs its controller 1 life (three players: only the blocker's controller)
    @Test
    fun purgeDestroysAndPunishesBlockers() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", ox)
        bob.battlefield(bear, dragon)
        alice.hand(purge)
        alice.casts(purge, target = dragon)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to ox)
        resolveAll()
        expect {
            dragon.zone shouldBe arcanum.api.Zone.Graveyard
            bob.life shouldBe 19
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 701.9, 608.2c: discard two of three cards, draw that many (two); two cards in the graveyard are too few for the Spirit
    @Test
    fun kindleDiscardsAnyNumberAndDrawsThatMany() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(kindle, "Island", "Swamp", "Forest")
        alice.library("Plains", "Plains", "Plains")
        alice.casts(kindle)
        playOut("Island", "Swamp")
        expect {
            alice.graveyard has "Island"
            alice.graveyard has "Swamp"
            alice.hand.names.count { it == "Plains" } shouldBe 2
            alice.hand has "Forest"
            alice.battlefield.names.count { (it ?: "").contains("Spirit") } shouldBe 0
        }
    }

    // CR 701.9, 608.2c, 608.2n: seven cards in the graveyard as it resolves (the spell itself is still on the stack) make the Spirit
    @Test
    fun kindleMakesASpiritWithSevenCardsInTheGraveyard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(kindle, "Island")
        alice.graveyard("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.library("Plains")
        alice.casts(kindle)
        playOut("Island")
        expect {
            alice.graveyard.names.size shouldBe 8
            alice.battlefield.names.count { (it ?: "").contains("Spirit") } shouldBe 1
        }
    }

    // CR 506.4, 702.4, 611.3: only the attacking creature has double strike, and only while attacking
    @Test
    fun historianGivesDoubleStrikeToAttackersOnly() = scenario {
        alice.battlefield(historian, bear, ox)
        expect {
            bear lacksKeyword Keyword.DoubleStrike
            ox lacksKeyword Keyword.DoubleStrike
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        expect {
            bear hasKeyword Keyword.DoubleStrike
            ox lacksKeyword Keyword.DoubleStrike
            historian lacksKeyword Keyword.DoubleStrike
        }
    }

    // CR 611.3, 702.15: lifelink during your own turn only
    @Test
    fun zealotHasLifelinkOnlyOnItsControllersTurn() = scenario {
        alice.battlefield(zealot)
        expect { zealot hasKeyword Keyword.Lifelink }
        turn(number = 2, active = bob)
        expect { zealot lacksKeyword Keyword.Lifelink }
    }

    // CR 603.4, 603.10a: the dying creature had a +1/+1 counter: its controller draws; one without it draws nothing
    @Test
    fun hexerDrawsOnlyWithACounter() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.battlefield(hexer, counters = listOf(arcanum.api.CounterKind.PowerToughness(1, 1) to 1))
        alice.library("Island", "Island")
        alice.hand(smite)
        alice.casts(smite, target = hexer)
        resolveAll()
        expect { alice.hand has "Island" }
    }

    @Test
    fun hexerWithoutACounterDrawsNothing() = scenario {
        alice.battlefield("Swamp", hexer)
        alice.library("Island", "Island")
        alice.hand(smite)
        alice.casts(smite, target = hexer)
        resolveAll()
        expect { alice.hand.size shouldBe 0 }
    }
}
