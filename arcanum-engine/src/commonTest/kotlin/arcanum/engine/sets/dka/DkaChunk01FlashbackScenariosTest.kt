package arcanum.engine.sets.dka

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** DKA chunk 01: spells that do more when cast from a graveyard, cast from the hand and with flashback (CR 702.34a, 608.2c), a creature its
 * owner takes back, and the whole hand discarded. Invented names carry the real cards' oracle text. */
class DkaChunk01FlashbackScenariosTest {
    private val tail = "(You may cast this card from your graveyard for its flashback cost. Then exile it.)"

    private val ambition = Cards.invent("Waxing Ambition", "{4}{B}", "Sorcery", """
        Search your library for a card and put that card into your hand. If this spell was cast from a graveyard, instead search your library for two cards and put those cards into your hand. Then shuffle.
        Flashback {7}{B} $tail
    """)
    private val confusion = Cards.invent("Swelling Confusion", "{X}{U}", "Sorcery", """
        Target player mills X cards. If this spell was cast from a graveyard, that player mills twice that many cards instead.
        Flashback {X}{U} $tail
    """)
    private val savagery = Cards.invent("Swelling Savagery", "{2}{G}{G}", "Sorcery", """
        Put five +1/+1 counters on target creature. If this spell was cast from a graveyard, put ten +1/+1 counters on that creature instead.
        Flashback {5}{G}{G} $tail
    """)
    private val devotion = Cards.invent("Swelling Devotion", "{3}{W}{W}", "Sorcery", """
        Create five 1/1 white Human creature tokens. If this spell was cast from a graveyard, create ten of those tokens instead.
        Flashback {7}{W}{W} $tail
    """)
    private val clasp = Cards.invent("Rescuing Clasp", "{U}", "Instant", """
        Return target creature you own to your hand.
        Flashback {W} $tail
    """)
    private val insight = Cards.invent("Fractured Insight", "{2}{R}", "Sorcery", """
        Discard all the cards in your hand, then draw that many cards.
        Flashback {5}{R} $tail
    """)
    private val instincts = Cards.invent("Huntmaster's Instincts", "{1}{G}", "Sorcery", """
        Reveal the top four cards of your library. Put a creature card from among them into your hand and the rest into your graveyard.
        Flashback {2}{U} $tail
    """)

    private val bear = Cards.invent("Dka01 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka01 Ox", "{2}", "Creature — Ox", "", "2/4")
    private val seize = Cards.invent("Dka01 Seize", "{2}{U}", "Sorcery", "Gain control of target creature.")
    private val snuff = Cards.invent("Dka01 Snuff", "{B}", "Instant", "Destroy target creature.")
    private val echo = Cards.invent("Dka01 Echo", "{1}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.tappedLands() = state.battlefield.count { state.obj(it)?.tapped == true }

    // ---- Search

    // CR 701.23d: a plain number of cards must be found
    @Test
    fun ambitionFromTheHandFindsOneCard() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(ambition)
        alice.library("Island", bear, ox, "Plains")
        alice.casts(ambition)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(1 to 1, asked.min to asked.max)
        alice.chooses(ox)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(ox)
            alice.library.size shouldBe 3
            ambition.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2c: two instead of one, not three; CR 701.23d: no fewer; CR 702.34a: exiled
    @Test
    fun ambitionFromTheGraveyardFindsTwoCards() = scenario {
        alice.battlefield(*lands("Swamp", 8))
        alice.graveyard(ambition)
        alice.library("Island", bear, ox, "Plains")
        alice.casts(ambition)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(2 to 2, asked.min to asked.max)
        assertFails { alice.chooses(ox) }
        alice.chooses(ox, bear)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(ox, bear)
            alice.library.size shouldBe 2
            ambition.zone shouldBe Zone.Exile
        }
        assertEquals(8, tappedLands())
    }

    // CR 701.23d: as many as there are
    @Test
    fun ambitionFromTheGraveyardFindsTheOnlyCardLeft() = scenario {
        alice.battlefield(*lands("Swamp", 8))
        alice.graveyard(ambition)
        alice.library(ox)
        alice.casts(ambition)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(ox)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(ox)
            ambition.zone shouldBe Zone.Exile
        }
    }

    // ---- Mill

    // CR 107.3a, 701.17a: X from the hand, twice X with flashback, whose own {X} is paid (CR 601.2b); only the target mills
    @Test
    fun confusionMillsXFromTheHandAndTwiceXFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 6))
        alice.hand(confusion)
        alice.library(*lands("Plains", 8))
        bob.library(*lands("Plains", 8))
        carol.library(*lands("Plains", 8))
        alice.casts(confusion, target = "carol", x = 2)
        resolveAll()
        expect {
            carol.graveyard.size shouldBe 2
            confusion.zone shouldBe Zone.Graveyard
        }
        assertEquals(3, tappedLands())
        alice.casts(confusion, target = "carol", x = 2)
        resolveAll()
        expect {
            carol.graveyard.size shouldBe 6
            bob.graveyard.size shouldBe 0
            alice.graveyard.size shouldBe 0
            confusion.zone shouldBe Zone.Exile
        }
        assertEquals(6, tappedLands())
    }

    // CR 701.17b: no more than there are, and an empty library alone loses nothing (CR 704.5b)
    @Test
    fun confusionMillsAShortLibraryWhole() = scenario {
        alice.battlefield(*lands("Island", 3))
        alice.graveyard(confusion)
        bob.library(*lands("Plains", 3))
        alice.casts(confusion, target = "bob", x = 2)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 3
            bob.library.size shouldBe 0
            bob.life shouldBe 20
        }
    }

    // CR 707.10: a copy isn't cast, from a graveyard or anywhere, and has the same X: 2 cards from it, 4 from the flashed-back spell
    @Test
    fun aCopyOfAFlashedBackConfusionMillsOnlyX() = scenario {
        alice.battlefield(*lands("Island", 5))
        alice.graveyard(confusion)
        alice.hand(echo)
        bob.library(*lands("Plains", 10))
        alice.casts(confusion, target = "bob", x = 2)
        alice.casts(echo, target = confusion)
        resolve()
        decision<Decision.May>() // new targets for the copy
        answer(Answer.YesNo(false))
        resolve()
        expect { bob.graveyard.size shouldBe 2 }
        resolveAll()
        expect { bob.graveyard.size shouldBe 6 }
    }

    // ---- Counters and tokens

    // CR 608.2c: five or ten, never both; any creature may be the target
    @Test
    fun savageryPutsFiveCountersFromTheHandAndTenFromTheGraveyard() = scenario {
        alice.battlefield(ox, *lands("Forest", 11))
        bob.battlefield(bear)
        alice.hand(savagery)
        alice.casts(savagery, target = bear)
        resolveAll()
        expect {
            bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 5
            savagery.zone shouldBe Zone.Graveyard
        }
        alice.casts(savagery, target = ox)
        resolveAll()
        expect {
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe 10
            ox.power shouldBe 12
            bear.power shouldBe 7
            savagery.zone shouldBe Zone.Exile
        }
    }

    // CR 608.2b, 702.34a: with its target gone it does nothing, and is still exiled
    @Test
    fun savageryWithoutItsTargetIsStillExiled() = scenario {
        alice.battlefield(*lands("Forest", 7))
        bob.battlefield(bear, "Swamp")
        bob.hand(snuff)
        alice.graveyard(savagery)
        alice.casts(savagery, target = bear)
        alice.passes()
        bob.casts(snuff, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            savagery.zone shouldBe Zone.Exile
        }
    }

    // CR 111.1, 608.2c
    @Test
    fun devotionMakesFiveHumansFromTheHandAndTenFromTheGraveyard() = scenario {
        alice.battlefield(*lands("Plains", 14))
        alice.hand(devotion)
        alice.casts(devotion)
        resolveAll()
        assertEquals(5, tokens("Human Token").size)
        alice.casts(devotion)
        resolveAll()
        assertEquals(15, tokens("Human Token").size)
        expect { devotion.zone shouldBe Zone.Exile }
    }

    // ---- To the hand

    // CR 108.3, 400.3: the creature Alice owns, under Bob's control; not one Bob owns, even while Alice controls it; CR 118.9: for {W}
    @Test
    fun claspTakesBackACreatureAliceOwnsWhoeverControlsIt() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(ox, "Plains")
        alice.graveyard(clasp)
        bob.battlefield(bear, *lands("Island", 3))
        bob.hand(seize)
        effect(alice, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(bear), duration = arcanum.api.Duration.Indefinitely)
        bob.casts(seize, target = ox)
        resolveAll()
        expect {
            ox.controller shouldBe bob.id
            bear.controller shouldBe alice.id
        }
        bob.passes()
        carol.passes()
        alice.casts(clasp)
        (pending as? Decision.Targets)?.let { asked ->
            assertTrue(target(ox) in asked.options && target(bear) !in asked.options, "${asked.options}")
            alice.answers(Answer.Targets(listOf(target(ox))))
        }
        if (pending is Decision.ManaPayment) paySuggested()
        resolveAll()
        expect {
            alice.hand has ox
            alice.battlefield has bear
            clasp.zone shouldBe Zone.Exile
        }
    }

    // CR 608.2c, 701.9a: every card of the hand, and as many drawn
    @Test
    fun insightDiscardsTheWholeHandAndDrawsAsMany() = scenario {
        alice.battlefield(*lands("Mountain", 6))
        alice.graveyard(insight)
        alice.hand(bear, ox, snuff)
        alice.library(*lands("Plains", 5))
        alice.casts(insight)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Plains", "Plains", "Plains")
            alice.graveyard.names.toSet() shouldBe setOf<String?>(bear, ox, snuff)
            alice.library.size shouldBe 2
            insight.zone shouldBe Zone.Exile
        }
    }

    // CR 608.2d: with two creature cards one must be taken (no "you may")
    @Test
    fun instinctsTakesExactlyOneCreatureCard() = scenario {
        alice.battlefield(*lands("Forest", 2))
        alice.hand(instincts)
        alice.library("Island", bear, ox, "Plains", "Swamp")
        alice.casts(instincts)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(1 to 1, asked.min to asked.max)
        assertEquals(2, asked.options.size)
        alice.chooses(ox)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(ox)
            alice.graveyard.names.toSet() shouldBe setOf("Island", bear, "Plains", instincts)
            alice.library.names shouldBe listOf("Swamp")
        }
    }

    // CR 609.3: with no creature card among them all four go to the graveyard
    @Test
    fun instinctsWithoutACreatureCardPutsAllIntoTheGraveyard() = scenario {
        alice.battlefield("Island", "Forest", "Forest")
        alice.graveyard(instincts)
        alice.library("Island", "Plains", "Swamp", "Mountain", ox)
        alice.casts(instincts)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard.size shouldBe 4
            alice.library.names shouldBe listOf(ox)
            instincts.zone shouldBe Zone.Exile
        }
    }
}
