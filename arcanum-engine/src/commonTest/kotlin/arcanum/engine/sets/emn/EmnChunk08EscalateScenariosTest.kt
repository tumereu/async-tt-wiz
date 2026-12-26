package arcanum.engine.sets.emn

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.charm
import arcanum.engine.sets.blb.Blb.frog
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.p1p1
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.rat
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * EMN chunk 08's escalate spells in play (CR 702.120): each mode beyond the first adds the escalate cost, paid here with exactly the lands,
 * cards or creatures it needs, and the chosen modes happen in the printed order, each with its own targets.
 */
class EmnChunk08EscalateScenariosTest {
    private val escalateText = "(Pay this cost for each mode chosen beyond the first.)"
    private val compact = Cards.invent("Hallowed Compact", "{1}{W}", "Instant", """
        Escalate {2} $escalateText
        Choose one or more —
        • Target player gains 4 life.
        • Untap up to two target creatures.
        • Target opponent sacrifices an attacking creature of their choice.
    """)
    private val grace = Cards.invent("Loaned Grace", "{2}{W}", "Instant", """
        Escalate {1}{W} $escalateText
        Choose one or both —
        • Creatures you control get +2/+0 until end of turn.
        • Creatures you control get +0/+2 until end of turn.
    """)
    private val spite = Cards.invent("Loaned Spite", "{R}", "Instant", """
        Escalate {3} $escalateText
        Choose one or both —
        • Target creature gets +3/+0 until end of turn.
        • Target creature gains first strike until end of turn.
    """)
    private val malice = Cards.invent("Loaned Malice", "{B}", "Instant", """
        Escalate {2} $escalateText
        Choose one or both —
        • Target creature gets +1/+1 until end of turn.
        • Target creature gets -1/-1 until end of turn.
    """)
    private val cruelty = Cards.invent("Shared Cruelty", "{1}{B}", "Sorcery", """
        Escalate—Discard a card. $escalateText
        Choose one or more —
        • Target opponent reveals their hand. You choose an instant or sorcery card from it. That player discards that card.
        • Target creature gets -2/-2 until end of turn.
        • Target opponent loses 2 life and you gain 2 life.
    """)
    private val defiance = Cards.invent("Shared Defiance", "{1}{R}{R}", "Sorcery", """
        Escalate {1} $escalateText
        Choose one or more —
        • Target player discards all the cards in their hand, then draws that many cards.
        • Shared Defiance deals 4 damage to target creature.
        • Shared Defiance deals 3 damage to target opponent or planeswalker.
    """)
    private val labor = Cards.invent("Shared Labor", "{1}{W}{W}", "Sorcery", """
        Escalate—Tap an untapped creature you control. $escalateText
        Choose one or more —
        • Destroy target creature with power 4 or greater.
        • Destroy target enchantment.
        • Put a +1/+1 counter on each creature target player controls.
    """)
    private val untamed = Cards.invent("Untamed Compact", "{2}{R}", "Instant", """
        Escalate {1} $escalateText
        Choose one or more —
        • Creatures target player controls gain trample until end of turn.
        • Untamed Compact deals 2 damage to target creature.
        • Untamed Compact deals 1 damage to each creature target opponent controls.
    """)

    private val toll = Cards.invent("Fenwater Toll", "{2}", "Artifact", "Spells your opponents cast cost {1} more to cast.")
    private val whisper = Cards.invent("Twofold Whisper", "{U}{U}", "Instant", "Copy target instant or sorcery spell you control.")
    private val whim = Cards.invent("Costless Whim", "{R}", "Sorcery", "You may cast an instant or sorcery spell from your hand without paying its mana cost.")
    private val seer = Cards.invent("Mossgate Seer", "{1}{U}", "Legendary Planeswalker — Oracle", "[+1]: You gain 1 life.", loyalty = "5")

    private fun lands(name: String, count: Int) = Array(count) { name }

    /** How many untapped [land]s the player controls: none left, when the whole cost was theirs to pay. */
    private fun Scenario.untapped(player: ScenarioPlayer, land: String): Int =
        state.battlefield.map { state.objOrThrow(it) }.count { it.owner == player.id && nameOf(it) == land && !it.tapped }

    private fun Scenario.offered(): List<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }

    // CR 702.120a: {1}{W} and {2} twice; 700.2c: a target for each mode; 701.21a: the targeted opponent chooses, among their attacking creatures only
    @Test
    fun theCompactWithAllThreeModesOnAnOpponentsTurn() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 6))
        alice.battlefield(bear, mouse, frog, tapped = true)
        alice.hand(compact)
        bob.battlefield(ogre, boar, giant)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, boar, defender = "alice")
        bob.passes()
        carol.passes()
        alice.casts(compact, modes = listOf(0, 1, 2), targets = listOf("carol", bear, mouse, "bob"))
        assertEquals(0, untapped(alice, "Plains"))
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(ogre, boar), offered().toSet())
        bob.chooses(boar)
        expect {
            carol.life shouldBe 24
            alice.life shouldBe 20
            bear.tapped shouldBe false
            mouse.tapped shouldBe false
            frog.tapped shouldBe true
            bob.graveyard has boar
            bob.battlefield has ogre
            bob.battlefield has giant
        }
    }

    // CR 601.2c, 609.3: an opponent without attacking creatures is a legal target and sacrifices nothing; one mode costs no escalate
    @Test
    fun theCompactTakesNoCreatureThatIsntAttacking() = scenario {
        alice.battlefield(*lands("Plains", 2))
        alice.hand(compact)
        bob.battlefield(ogre)
        alice.casts(compact, modes = listOf(2), target = "bob")
        assertEquals(0, untapped(alice, "Plains"))
        resolveAll()
        expect {
            bob.battlefield has ogre
            alice.graveyard has compact
        }
    }

    // CR 601.2f: the escalate cost is part of the total cost, which the Toll raises once, not once a mode; 611.2c: a creature that comes later
    // gets nothing
    @Test
    fun theGraceWithBothModesUnderACostIncrease() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 8), bear, mouse)
        alice.hand(grace, rabbitCall)
        bob.battlefield(toll)
        carol.battlefield(ogre)
        alice.casts(grace, modes = listOf(0, 1))
        assertEquals(2, untapped(alice, "Plains"))
        resolveAll()
        alice.casts(rabbitCall)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            mouse.power shouldBe 3
            mouse.toughness shouldBe 3
            "Rabbit Token".power shouldBe 1
            "Rabbit Token".toughness shouldBe 1
            ogre.power shouldBe 3
        }
    }

    // CR 700.2d: the two modes may have one target; 510.4: 5 first-strike damage kills the 5/5 before it deals any
    @Test
    fun theSpiteWithBothModesOnOneBlockedAttacker() = scenario {
        alice.battlefield(*lands("Mountain", 4), bear)
        alice.hand(spite)
        bob.battlefield(giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        bob.blocks(giant to bear)
        alice.casts(spite, modes = listOf(0, 1), targets = listOf(bear, bear))
        assertEquals(0, untapped(alice, "Mountain"))
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has giant
            alice.battlefield has bear
        }
    }

    // CR 608.2b: with one target gone the other mode still happens
    @Test
    fun theSpiteWithOneTargetGone() = scenario {
        alice.battlefield(*lands("Mountain", 4), bear, mouse)
        alice.hand(spite)
        bob.battlefield("Island")
        bob.hand(unsummon)
        alice.casts(spite, modes = listOf(0, 1), targets = listOf(bear, mouse))
        alice.passes()
        bob.casts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.hand has bear
            mouse hasKeyword Keyword.FirstStrike.kind
            mouse.power shouldBe 1
        }
    }

    // CR 608.2c, 704.3: a 1/1 given +1/+1 and -1/-1 by one spell lives
    @Test
    fun theMaliceWithBothModesOnOneCreature() = scenario {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(malice)
        bob.battlefield(mouse)
        alice.casts(malice, modes = listOf(0, 1), targets = listOf(mouse, mouse))
        assertEquals(0, untapped(alice, "Swamp"))
        resolveAll()
        expect {
            bob.battlefield has mouse
            mouse.power shouldBe 1
            mouse.toughness shouldBe 1
        }
    }

    // CR 700.2g, 707.10: a copy has the same modes and targets, and nobody pays for them again
    @Test
    fun aCopyOfTheMaliceHasBothModes() = scenario {
        alice.battlefield(*lands("Swamp", 3), *lands("Island", 2), bear)
        alice.hand(malice, whisper)
        bob.battlefield(ogre)
        alice.casts(malice, modes = listOf(0, 1), targets = listOf(bear, ogre), paying = listOf("Swamp", "Swamp", "Swamp"))
        alice.casts(whisper, target = malice)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            ogre.power shouldBe 1
            ogre.toughness shouldBe 1
        }
    }

    // CR 702.120a: one discard for two modes; 700.2c: each mode's own opponent; 701.20a: only an instant or sorcery card is chosen, by the caster
    @Test
    fun theCrueltyWithTwoOpponents() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 2))
        alice.hand(cruelty, idol, charm)
        bob.hand(shock, ponder, bear, "Forest")
        alice.casts(cruelty, modes = listOf(0, 2), targets = listOf("bob", "carol"), choosing = listOf(idol))
        expect {
            alice.graveyard.names shouldBe listOf(idol)
            alice.hand.names shouldBe listOf(charm)
        }
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(shock, ponder), offered().toSet())
        alice.chooses(ponder)
        expect {
            bob.graveyard.names shouldBe listOf(ponder)
            bob.life shouldBe 20
            carol.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 118.9d, 601.2f: cast without paying its mana cost, it still costs a discard for the second mode
    @Test
    fun theCrueltyCastForFreeStillCostsADiscard() = scenario {
        alice.battlefield("Mountain")
        alice.hand(whim, cruelty, idol, charm)
        bob.battlefield(rat)
        alice.casts(whim)
        allPass()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        if (pending is Decision.ChooseObjects) alice.chooses(cruelty)
        answer(Answer.Modes(listOf(1, 2)))
        // the only creature and the only opponent are targeted without asking (I-D18)
        assertEquals(setOf<String?>(idol, charm), offered().toSet())
        alice.chooses(idol)
        expect {
            alice.hand.names shouldBe listOf(charm)
            alice.graveyard has idol
            stack.names shouldBe listOf(cruelty)
        }
        resolveAll()
        expect {
            bob.graveyard has rat
            bob.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // CR 601.2h: with one card to discard, three modes can't be paid for
    @Test
    fun theCrueltyNeedsACardForEachFurtherMode() = scenario {
        alice.battlefield(*lands("Swamp", 2))
        alice.hand(cruelty, idol)
        bob.battlefield(rat)
        assertFailsWith<Throwable> {
            alice.casts(cruelty, modes = listOf(0, 1, 2), targets = listOf("bob", rat, "bob"), choosing = listOf(idol, idol))
        }
    }

    // CR 701.9, 608.2c: the whole hand is discarded, then as many cards drawn; 120.3c: 3 damage to a planeswalker removes three loyalty counters
    @Test
    fun theDefianceTurnsOverAHandAndHurtsAPlaneswalker() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(defiance, idol, charm, bear)
        alice.library("Forest", "Island", "Swamp", "Plains")
        carol.battlefield(seer, counters = listOf(CounterKind.Loyalty to 5))
        alice.casts(defiance, modes = listOf(0, 2), targets = listOf("alice", seer))
        assertEquals(0, untapped(alice, "Mountain"))
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>("Forest", "Island", "Swamp")
            alice.library.names shouldBe listOf("Plains")
            alice.graveyard.names.toSet() shouldBe setOf<String?>(idol, charm, bear, defiance)
            seer.loyalty shouldBe 2
            carol.life shouldBe 20
        }
    }

    // CR 609.3: an empty hand discards nothing, so nothing is drawn
    @Test
    fun theDefianceOnAnEmptyHand() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(defiance)
        bob.library("Forest", "Island")
        alice.casts(defiance, modes = listOf(0), target = "bob")
        resolveAll()
        expect {
            bob.hand.isEmpty()
            bob.library.size shouldBe 2
        }
    }

    // CR 702.120a, 302.6: untapped creatures, also ones that just came, are tapped for the second and third mode; a tapped one can't be;
    // the +1/+1 counters come to tapped creatures too
    @Test
    fun theLaborTapsACreatureForEachFurtherMode() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.battlefield(bear, frog, sick = true)
        alice.battlefield(ogre)
        alice.battlefield(mouse, tapped = true)
        alice.hand(labor)
        bob.battlefield(boar, charm, rat)
        alice.casts(labor, modes = listOf(0, 1, 2), targets = listOf(boar, charm, "alice"))
        // the escalate cost is paid twice, a creature each time
        assertEquals(setOf<String?>(bear, frog, ogre), offered().toSet())
        alice.chooses(bear)
        assertEquals(setOf<String?>(frog, ogre), offered().toSet())
        alice.chooses(frog)
        payIfAsked()
        expect {
            bear.tapped shouldBe true
            frog.tapped shouldBe true
            ogre.tapped shouldBe false
        }
        resolveAll()
        expect {
            bob.graveyard has boar
            bob.graveyard has charm
            listOf(bear, frog, ogre, mouse).map { it.counters(p1p1) } shouldBe listOf(1, 1, 1, 1)
            rat.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2h: no untapped creature, no second mode; the first needs none
    @Test
    fun theLaborWithoutAnUntappedCreature() {
        fun board(then: Scenario.() -> Unit) = scenario {
            alice.battlefield(*lands("Plains", 3))
            alice.battlefield(mouse, tapped = true)
            alice.hand(labor)
            bob.battlefield(boar, charm)
            then()
        }
        board {
            alice.casts(labor, modes = listOf(0), targets = listOf(boar))
            resolveAll()
            expect { bob.graveyard has boar }
        }
        board { assertFailsWith<Throwable> { alice.casts(labor, modes = listOf(0, 1), targets = listOf(boar, charm), choosing = listOf(mouse)) } }
    }

    // CR 702.120a, 608.2c: 2 and then 1 damage kill the 3/3, and the 1/1 blocker dies; 702.19d: the blocked Giant, now with trample and no
    // blocker left, deals all its damage to the player; the third player's creature isn't hurt
    @Test
    fun theUntamedCompactWithAllThreeModesInCombat() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 5), giant)
        alice.hand(untamed)
        bob.battlefield(ogre, mouse)
        carol.battlefield(frog)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant, defender = "bob")
        allPass()
        bob.blocks(mouse to giant)
        alice.casts(untamed, modes = listOf(0, 1, 2), targets = listOf("alice", ogre, "bob"))
        assertEquals(0, untapped(alice, "Mountain"))
        resolveAll()
        expect {
            bob.graveyard has ogre
            bob.graveyard has mouse
            carol.battlefield has frog
            giant hasKeyword Keyword.Trample.kind
        }
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 15 }
    }
}
