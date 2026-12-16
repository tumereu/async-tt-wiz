package arcanum.engine.sets.thb

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input

import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 14 of THB: an additional land play, a first strike that depends on whose turn it is, granted trample, affinity for
 * enchantments, a creature every blocker must block, and devotion draining several opponents. */
class ThbChunk14DrawLifeKeywordsScenariosTest {
    private val dryad = Cards.invent("Thb14 Dryad", "{2}{G}", "Enchantment Creature — Nymph Dryad", """
        You may play an additional land on each of your turns.
        Lands you control are every basic land type in addition to their other types.
    """.trimIndent(), "2/4")
    private val hoplite = Cards.invent("Thb14 Hoplite", "{1}{W}", "Creature — Human Soldier", """
        During your turn, this creature has first strike.
        This creature gets +1/+0 as long as you control an Elspeth planeswalker.
    """.trimIndent(), "2/1")
    private val elspeth = Cards.invent("Thb14 Elspeth", "{3}{W}{W}", "Legendary Planeswalker — Elspeth", "", loyalty = "4")
    private val forerunner = Cards.invent("Thb14 Forerunner", "{4}{G}", "Enchantment Creature — Beast", """
        Trample
        Other creatures you control have trample.
    """.trimIndent(), "5/3")
    private val giant = Cards.invent("Thb14 Giant", "{6}{U}", "Creature — Giant", "Affinity for enchantments", "5/6")
    private val chimera = Cards.invent("Thb14 Chimera", "{5}{G}{G}", "Creature — Chimera", """
        All creatures able to block this creature do so.
        When this creature dies, draw three cards.
    """.trimIndent(), "8/5")
    private val merchant = Cards.invent("Thb14 Merchant", "{3}{B}{B}", "Creature — Zombie", """
        When this creature enters, each opponent loses X life, where X is your devotion to black. You gain life equal to the life lost this way.
    """.trimIndent(), "2/4")
    private val lampad = Cards.invent("Thb14 Lampad", "{1}{B}", "Enchantment Creature — Nymph", "", "1/3")
    private val shrine = Cards.invent("Thb14 Shrine", "{2}", "Enchantment", "")
    private val bear = Cards.invent("Thb14 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Thb14 Wolf", "{2}{G}", "Creature — Wolf", "", "3/3")

    // CR 305.2: the second land play is allowed only with the extra land play, and a third is not
    @Test
    fun anAdditionalLandPlay() = scenario {
        alice.battlefield(dryad)
        alice.hand("Forest", "Mountain", "Plains")
        alice.plays("Forest")
        alice.plays("Mountain")
        assertFailsWith<Throwable> { alice.plays("Plains") }
        expect {
            alice.battlefield has "Forest"
            alice.battlefield has "Mountain"
        }
    }

    // CR 611.3a, 613.1f: first strike only in its controller's turn; CR 613.4c: +1/+0 only with an Elspeth planeswalker
    @Test
    fun hopliteHasFirstStrikeOnlyInYourTurn() = scenario {
        alice.battlefield(hoplite)
        expect { hoplite hasKeyword Keyword.FirstStrike.kind }
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = bob)
        expect { hoplite lacksKeyword Keyword.FirstStrike.kind }
    }

    @Test
    fun hopliteGainsPowerWithAnElspeth() = scenario {
        alice.battlefield(hoplite)
        bob.battlefield(elspeth)
        expect { hoplite.power shouldBe 2 }
        alice.battlefield(elspeth)
        expect { hoplite.power shouldBe 3 }
    }

    // CR 613.1f: every other creature you control has trample, the opponent's do not
    @Test
    fun forerunnerGivesOthersTrample() = scenario {
        alice.battlefield(forerunner, bear)
        bob.battlefield(wolf)
        expect {
            bear hasKeyword Keyword.Trample.kind
            wolf lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 702.41a: each enchantment you control (a creature that isn't one doesn't count) makes it cost {1} less
    @Test
    fun affinityForEnchantments() = scenario {
        alice.battlefield(shrine, shrine, shrine, bear, "Island", "Island", "Island", "Island")
        alice.hand(giant)
        alice.casts(giant)
        playOut()
        expect { giant.zone shouldBe Zone.Battlefield }
    }

    @Test
    fun twoEnchantmentsAreNotEnoughForFourLands() = scenario {
        alice.battlefield(shrine, shrine, bear, "Island", "Island", "Island", "Island")
        alice.hand(giant)
        alice.casts(giant)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }

    // CR 509.1c: every creature able to block it must
    @Test
    fun chimeraMustBeBlockedByEveryone() = scenario {
        alice.battlefield(chimera)
        bob.battlefield(bear, wolf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(chimera)
        allPass()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { it.blocks.map { b -> b.blocker }.toSet() == setOf(card(bear), card(wolf)) })
    }

    // CR 700.5, 119.3, 608.2c: devotion counts the entering creature too (BB) and a hybrid-free {B} permanent; every opponent loses
    // X, and "the life lost this way" is the total of all of them
    @Test
    fun merchantDrainsEveryOpponentAndGainsTheTotal() = scenario(players = 3) {
        alice.battlefield(lampad)
        alice.hand(merchant)
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.casts(merchant)
        playOut()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 26
        }
    }
}
