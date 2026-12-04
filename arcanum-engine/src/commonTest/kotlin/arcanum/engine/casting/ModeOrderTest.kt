package arcanum.engine.casting

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The chosen modes of a spell or ability are done in the order the card prints them, whatever order they were picked in
 * (CR 700.2d, 608.2c): their targets asked, their costs paid, their steps resolved and a modal trigger's targets kept each
 * under its own key.
 */
class ModeOrderTest {
    private val twinning = Cards.invent("Ember Twinning", "{1}", "Sorcery", """
        Choose two —
        • You gain life equal to the number of cards in your hand.
        • Draw two cards.
    """)
    private val tapOrDraw = Cards.invent("Twofold Snare", "{1}", "Sorcery", """
        Choose two —
        • Tap target creature.
        • Target player draws a card.
    """)
    private val season = Cards.invent("Time of Many Sparks", "{1}", "Sorcery", """
        Choose up to five {P} worth of modes. You may choose the same mode more than once.
        {P} — Tap target creature.
        {P}{P} — You gain life equal to the number of tapped creatures.
        {P}{P}{P} — Draw a card.
    """)
    private val herald = Cards.invent("Herald of Twin Orders", "{1}", "Creature — Human Soldier", """
        When this creature enters, choose two —
        • Tap target creature.
        • Target creature gets +2/+0 until end of turn.
        • You gain 1 life.
    """, "1/1")
    private val keeper = Cards.invent("Keeper of Lost Pages", "{1}", "Creature — Human Wizard", """
        When this creature enters, choose one or more —
        • Exile target card from a graveyard.
        • Return target card from your graveyard to your hand.
        • You gain 1 life.
    """, "1/1")
    private val spree = Cards.invent("Spree of Ledger Fire", "{R}", "Instant", """
        Spree (Choose one or more additional costs.)
        + {1} — You gain life equal to the number of cards in your hand.
        + {2} — Draw two cards.
    """.trimIndent())
    private val bear = Cards.invent("Moss Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Ordered Brute", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val relic = Cards.invent("Ordered Relic", "{1}", "Artifact")
    private val tome = Cards.invent("Worn Tome", "{1}", "Artifact")

    // CR 700.2d, 608.2c: tapped "draw" first, the life mode still comes first: life equal to the hand before the draw
    @Test
    fun modesTappedOutOfOrderAreDoneInPrintedOrder() = scenario {
        alice.battlefield("Mountain")
        alice.hand(twinning, "Forest", "Forest")
        alice.library("Island", "Island")
        alice.casts(twinning, modes = listOf(1, 0))
        expect { assertEquals(listOf(0, 1), state.stackItems.values.single().modes) }
        allPass()
        expect {
            alice.life shouldBe 22
            alice.hand.size shouldBe 4
        }
    }

    // CR 601.2c, 700.2d: picked "player draws" first, the creature mode's target is still asked first
    @Test
    fun targetsAreAskedInPrintedOrder() = scenario {
        alice.battlefield("Mountain")
        alice.hand(tapOrDraw)
        bob.battlefield(bear)
        bob.library("Island")
        alice.casts(tapOrDraw)
        answer(Answer.Modes(listOf(1, 0)))
        val first = decision<Decision.Targets>()
        assertEquals(listOf(TargetRef.Object(card(bear))), first.options.filterIsInstance<TargetRef.Object>())
        answer(Answer.Targets(listOf(target(bear))))
        answer(Answer.Targets(listOf(target("bob"))))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        expect {
            bear.tapped shouldBe true
            bob.hand.size shouldBe 1
        }
    }

    // CR 700.2d, 700.2i: picked [2, 0, 0], done as [0, 0, 2]: each tap with its own target, then the draw
    @Test
    fun aRepeatedModeStaysTogetherInPrintedOrder() = scenario {
        alice.battlefield("Mountain")
        alice.hand(season)
        alice.library("Island")
        bob.battlefield(bear, ogre)
        alice.casts(season, targets = listOf(bear, ogre), modes = listOf(2, 0, 0))
        expect { assertEquals(listOf(0, 0, 2), state.stackItems.values.single().modes) }
        allPass()
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe true
            alice.hand.size shouldBe 1
        }
    }

    // CR 700.2d, 603.3c: a modal trigger's two "target creature" modes, picked out of order, keep a target each: one creature tapped,
    // the other +2/+0 (the first target was overwritten by the second before)
    @Test
    fun aModalTriggersTwoSameKindTargetsAreKeptApart() = scenario {
        alice.battlefield("Mountain", bear)
        alice.hand(herald)
        bob.battlefield(ogre)
        alice.casts(herald)
        allPass()
        answer(Answer.Modes(listOf(1, 0)))
        answer(Answer.Targets(listOf(target(ogre))))
        answer(Answer.Targets(listOf(target(bear))))
        allPass()
        expect {
            ogre.tapped shouldBe true
            bear.tapped shouldBe false
            bear.power shouldBe 4
            ogre.power shouldBe 4
        }
    }

    // CR 700.2d, 603.3c: two "target card" modes of a trigger (worded like Sentinel of Lost Lore's): each acts on its own card
    @Test
    fun aModalTriggersTwoTargetCardsAreKeptApart() = scenario {
        alice.battlefield("Mountain")
        alice.graveyard(tome)
        alice.hand(keeper)
        bob.graveyard(relic)
        alice.casts(keeper)
        allPass()
        answer(Answer.Modes(listOf(1, 0)))
        // The return's only legal target, Alice's own card, is chosen by itself (P5)
        answer(Answer.Targets(listOf(target(relic))))
        allPass()
        expect {
            relic.zone shouldBe Zone.Exile
            tome.zone shouldBe Zone.Hand
        }
    }

    // CR 702.172a, 700.2d: spree's modes picked out of order: both costs paid, the life mode done before the draw
    @Test
    fun spreeModesPickedOutOfOrderAreDoneInPrintedOrder() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(spree, "Forest")
        alice.library("Island", "Island")
        alice.casts(spree, modes = listOf(1, 0))
        expect { assertEquals(listOf(0, 1), state.stackItems.values.single().modes) }
        allPass()
        expect {
            alice.life shouldBe 21
            alice.hand.size shouldBe 3
            state.battlefield.count { state.obj(it)?.tapped == true } shouldBe 4
        }
    }
}
