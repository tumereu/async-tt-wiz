package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The ZNR effect cards of chunk 06, played: the invented names carry the oracle text of Verazol, the Split Current, Iridescent Hornbeetle,
 * Relic Robber, Shatterskull Smashing, Sizzling Barrage, Sea Gate Restoration and Shadows' Verdict.
 */
class ZnrChunk06EffectsAndPartyScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val varnoth = Cards.invent("Varnoth, the Twin Current", "{X}{G}{U}", "Legendary Creature — Serpent", """
        Varnoth enters with a +1/+1 counter on it for each mana spent to cast it.
        Whenever you cast a kicked spell, you may remove two +1/+1 counters from Varnoth. If you do, copy that spell. You may choose new targets for the copy. (A copy of a permanent spell becomes a token.)
    """, "0/0")
    private val dungbeetle = Cards.invent("Prismatic Dungbeetle", "{4}{G}", "Creature — Insect",
        "At the beginning of your end step, create a 1/1 green Insect creature token for each +1/+1 counter you've put on creatures under your control this turn.", "3/4")
    private val pilferer = Cards.invent("Trinket Pilferer", "{2}{R}", "Creature — Goblin Rogue", """
        Haste
        Whenever this creature deals combat damage to a player, that player creates a 0/1 colorless Goblin Construct artifact creature token with "This token can't block" and "At the beginning of your upkeep, this token deals 1 damage to you."
    """, "2/2")
    private val cragsplitter = Cards.inventFaces("ModalDoubleFaced",
        face("Cragsplitter Blow", "{X}{R}{R}", "Sorcery",
            "Cragsplitter Blow deals X damage divided as you choose among up to two target creatures and/or planeswalkers. If X is 6 or more, Cragsplitter Blow deals twice X damage divided as you choose among them instead.",
            null, null, null),
        face("Cragsplitter, the Anvil Pass", null, "Land", """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {R}.
        """, null, null, null),
    )
    private val reprisal = Cards.invent("Scorching Reprisal", "{1}{R}", "Instant", "Scorching Reprisal deals 4 damage to target creature that blocked this turn.")
    private val tidegate = Cards.inventFaces("ModalDoubleFaced",
        face("Tidegate Renewal", "{4}{U}{U}{U}", "Sorcery",
            "Draw cards equal to the number of cards in your hand plus one. You have no maximum hand size for the rest of the game.", null, null, null),
        face("Tidegate, Restored", null, "Land", """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {U}.
        """, null, null, null),
    )
    private val judgment = Cards.invent("Gloom's Judgment", "{3}{B}{B}", "Sorcery",
        "Exile all creatures and planeswalkers with mana value 3 or less from the battlefield and all creature and planeswalker cards with mana value 3 or less from all graveyards.")

    private val insight = Cards.invent("Hammerpass Insight", "{1}{U}", "Sorcery", """
        Kicker {1}
        Draw a card.
    """)
    private val blessing = Cards.invent("Hammerpass Blessing", "{G}", "Instant", "Put two +1/+1 counters on target creature.")
    private val bear = Cards.invent("Hammerpass Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val whelp = Cards.invent("Hammerpass Whelp", "{1}{R}", "Creature — Dragon", "", "2/2")
    private val ox = Cards.invent("Hammerpass Ox", "{3}{G}", "Creature — Ox", "", "5/5")
    private val grower = Cards.invent("Thornback Grower", "{1}{G}", "Creature — Plant", "{1}, Put a +1/+1 counter on this creature: This creature gains trample until end of turn.", "1/1")
    private val colossus = Cards.invent("Hammerpass Colossus", "{5}{G}", "Creature — Giant", "", "7/7")
    private val sentinel = Cards.invent("Hammerpass Sentinel", "{2}", "Artifact Creature — Golem", "", "0/4")
    private val spark = Cards.invent("Hammerpass Spark", "{R}", "Instant", "Draw a card.")
    private val scholar = Cards.invent("Hammerpass Scholar", "{2}{U}", "Legendary Planeswalker — Hammerpass", "[+1]: Draw a card.", loyalty = "3")

    // CR 601.2h, 107.3: X = 2 and {G}{U}: four mana spent, four counters as it enters (CR 614.1c)
    @Test
    fun varnothEntersWithACounterForEachManaSpent() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island")
        alice.hand(varnoth)
        alice.casts(varnoth, x = 2)
        resolveAll()
        expect {
            varnoth.counters(p1p1) shouldBe 4
            varnoth.power shouldBe 4
        }
    }

    // CR 702.33d, 118.3, 707.10: a kicked spell; two of three counters removed, the spell copied: two cards drawn
    @Test
    fun varnothCopiesAKickedSpellForTwoCounters() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.battlefield(varnoth, counters = listOf(p1p1 to 3))
        alice.library("Island", "Island", "Island")
        alice.hand(insight)
        alice.casts(insight, kicked = 1)
        playOut()
        expect {
            alice.graveyard has insight
            varnoth.counters(p1p1) shouldBe 1
            alice.hand.size shouldBe 2
        }
    }

    // CR 118.3: with one counter the two can't be removed: no copy, one card drawn
    @Test
    fun varnothWithOneCounterCannotCopy() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.battlefield(varnoth, counters = listOf(p1p1 to 1))
        alice.library("Island", "Island", "Island")
        alice.hand(insight)
        alice.casts(insight, kicked = 1)
        playOut()
        expect {
            alice.graveyard has insight
            varnoth.counters(p1p1) shouldBe 1
            alice.hand.size shouldBe 1
        }
    }

    // CR 122.6 (entering with counters is putting them), 608.2h: two counters by a spell on alice's Bear, two as Varnoth (X = 0) enters: four
    // Insects; the two put on bob's Ox aren't on a creature under her control
    @Test
    fun dungbeetleCountsCountersPutOnYourCreaturesThisTurn() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(dungbeetle, bear, "Forest", "Forest", "Forest", "Island")
        bob.battlefield(ox)
        alice.hand(blessing, "Hammerpass Blessing", varnoth)
        alice.casts(blessing, target = bear, paying = listOf("Forest#0"))
        resolveAll()
        alice.casts(blessing, target = ox, paying = listOf("Forest#1"))
        resolveAll()
        alice.casts(varnoth, x = 0)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 2
            ox.counters(p1p1) shouldBe 2
            varnoth.counters(p1p1) shouldBe 2
            alice.battlefield.names.count { it == "Insect Token" } shouldBe 4
        }
    }

    // CR 122.6, 118.3, 602.2b: a +1/+1 counter put on a creature as a cost is put by its controller too: two activations, two Insects
    @Test
    fun dungbeetleCountsCountersPutAsACost() = scenario {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(dungbeetle, grower, "Forest", "Forest")
        alice.activates(grower, paying = listOf("Forest#0"))
        resolveAll()
        alice.activates(grower, paying = listOf("Forest#1"))
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            grower.counters(p1p1) shouldBe 2
            alice.battlefield.names.count { it == "Insect Token" } shouldBe 2
        }
    }

    // CR 603.2, 111.1: carol (three players) was dealt the damage: she creates the token; its upkeep trigger deals 1 damage to its controller
    // ("you" in the token's ability, CR 109.5)
    @Test
    fun pilfererGivesTheDamagedPlayerAConstructThatPingsThem() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.battlefield(pilferer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pilferer, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            carol.life shouldBe 18
            carol.battlefield has "Goblin Construct Token"
            bob.battlefield lacks "Goblin Construct Token"
            alice.battlefield lacks "Goblin Construct Token"
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            carol.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // CR 601.2d, 107.3a: X = 6, so twice X (12) is divided as it is cast: 7 and 5 kill the 7/7 and the 5/5
    @Test
    fun cragsplitterDividesTwiceXWhenXIsSixOrMore() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(colossus, ox)
        alice.hand(cragsplitter)
        alice.casts("Cragsplitter Blow", targets = listOf(colossus, ox), x = 6)
        assertTrue(pending is Decision.Divide, "pending: $pending")
        answer(Answer.Division(listOf(Share(target(colossus), 7), Share(target(ox), 5))))
        playOut()
        expect {
            bob.graveyard has colossus
            bob.graveyard has ox
        }
    }

    // CR 601.2d: X = 5 is divided as it is (4 and 1): the 5/5 survives with 4 damage
    @Test
    fun cragsplitterDividesXWhenXIsBelowSix() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(bear, ox)
        alice.hand(cragsplitter)
        alice.casts("Cragsplitter Blow", targets = listOf(ox, bear), x = 5)
        assertTrue(pending is Decision.Divide, "pending: $pending")
        assertFails { answer(Answer.Division(listOf(Share(target(ox), 8), Share(target(bear), 2)))) }
        answer(Answer.Division(listOf(Share(target(ox), 4), Share(target(bear), 1))))
        playOut()
        expect {
            bob.battlefield has ox
            ox.view.obj?.damage shouldBe 4
            bob.battlefield has bear
        }
    }

    // CR 509.1a: only the creature that blocked is a legal target, not the attacker it blocked nor a creature that didn't block
    @Test
    fun reprisalTargetsOnlyACreatureThatBlockedThisTurn() = scenario {
        alice.battlefield(sentinel, "Mountain", "Mountain")
        bob.battlefield(ox, bear)
        alice.hand(reprisal)
        assertFailsWith<IllegalArgumentException> { alice.casts(reprisal) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sentinel)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to sentinel)
        advanceTo(TurnStep.EndOfCombat)
        alice.casts(reprisal)
        assertEquals(listOf(target(bear)), decision<Decision.Targets>().options)
        targets(bear)
        playOut()
        expect {
            bob.graveyard has bear
            bob.battlefield has ox
            alice.battlefield has sentinel
        }
    }

    // CR 608.2h: the spell has left the hand as it resolves: three cards in hand, four drawn
    @Test
    fun tidegateDrawsTheCardsInHandPlusOne() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(tidegate, spark, "Island", "Forest")
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts("Tidegate Renewal")
        resolveAll()
        expect {
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2c, 202.3: every creature and planeswalker of mana value 3 or less on the battlefield and every such card in any graveyard,
    // exiled at once; the Ox (mana value 4) and the instant card stay
    @Test
    fun judgmentExilesSmallPermanentsAndCardsFromEveryGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", bear)
        bob.battlefield(ox)
        bob.battlefield(scholar, counters = listOf(CounterKind.Loyalty to 3))
        bob.graveyard(whelp, spark)
        carol.graveyard(colossus, "Hammerpass Bear")
        alice.hand(judgment)
        alice.casts(judgment)
        resolveAll()
        expect {
            alice.exile has bear
            bob.exile has scholar
            bob.exile has whelp
            bob.graveyard has spark
            bob.battlefield has ox
            carol.graveyard has colossus
            carol.exile has bear
        }
    }
}
