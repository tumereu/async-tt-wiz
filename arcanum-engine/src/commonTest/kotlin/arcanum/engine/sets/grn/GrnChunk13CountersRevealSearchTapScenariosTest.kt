package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** GRN chunk 13, played: charge counters from instants and sorceries only, removed to draw or to deal 5 damage; a defender that
 * attacks once surveil gives it a third +1/+1 counter; tapping any number of untapped Gates to draw and a Gate entering; tapping up
 * to two creatures of two opponents (3 players); both modes of "choose one or both" on one creature. The cards are invented, with
 * the real cards' oracle text. */
class GrnChunk13CountersRevealSearchTapScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val study = Cards.invent("Sparkmind's Study", "{U}{R}", "Enchantment", """
        Whenever you cast an instant or sorcery spell, put a charge counter on this enchantment.
        {1}{U}, Remove two charge counters from this enchantment: Draw a card.
        {1}{R}, Remove five charge counters from this enchantment: It deals 5 damage to any target.
    """)
    private val wisp = Cards.invent("Mindbound Wisp", "{U}", "Creature — Spirit", """
        Defender
        Whenever you surveil, put a +1/+1 counter on this creature.
        As long as this creature has three or more +1/+1 counters on it, it can attack as though it didn't have defender.
    """, "2/2")
    private val meeting = Cards.invent("Guild Conclave Meeting", "{2}{U}", "Enchantment", """
        When this enchantment enters, you may tap any number of untapped Gates you control. Draw a card for each Gate tapped this way.
        Whenever a Gate you control enters, draw a card.
    """)
    private val packOx = Cards.invent("Meddling Pack-Ox", "{4}{W}", "Creature — Beast", """
        Vigilance
        When this creature enters, tap up to two target creatures your opponents control.
    """, "3/3")
    private val ambush = Cards.invent("Elegant Ambush", "{2}{U}{B}", "Instant", """
        Choose one or both —
        • Tap target creature.
        • Target creature gets -2/-4 until end of turn.
    """)
    private val gate = Cards.invent("Grn Thirteen Gate", null, "Land — Gate", "{T}: Add {U}.")
    private val musing = Cards.invent("Grn Thirteen Musing", "{U}", "Instant", "Draw a card.")
    private val lesson = Cards.invent("Grn Thirteen Lesson", "{U}", "Sorcery", "Draw a card.")
    private val glimpse = Cards.invent("Grn Thirteen Glimpse", "{U}", "Instant", "Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)")
    private val bear = Cards.invent("Grn Thirteen Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Grn Thirteen Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val rhino = Cards.invent("Grn Thirteen Rhino", "{3}{G}", "Creature — Rhino", "", "4/5")

    // CR 601.2i, 603.2: an instant and a sorcery each add a charge counter, a creature spell doesn't; CR 602.1a, 118.3: removing two pays the draw
    @Test
    fun studyCountsInstantsAndSorceriesAndDrawsForTwoCounters() = scenario {
        alice.battlefield(study, "Island", "Island", "Island", "Island", "Forest", "Forest")
        alice.hand(musing, lesson, bear)
        alice.library("Plains", "Plains", "Plains")
        alice.casts(musing)
        resolveAll()
        alice.casts(lesson)
        resolveAll()
        alice.casts(bear)
        resolveAll()
        expect { study.counters(charge) shouldBe 2 }
        alice.activates(study, ability = 0)
        resolveAll()
        expect {
            study.counters(charge) shouldBe 0
            alice.hand.size shouldBe 3
        }
    }

    // CR 118.3, 602.2b: four charge counters can't pay "remove five"; five can, and the enchantment deals the 5 damage (CR 120.3)
    @Test
    fun studyNeedsFiveCountersForFiveDamage() = scenario {
        alice.battlefield(study, "Mountain", "Mountain", counters = listOf(charge to 4))
        assertFails { alice.activates(study, ability = 1, target = "bob") }
    }

    // CR 602.2b, 120.3
    @Test
    fun studyRemovesFiveCountersToDealFiveDamage() = scenario {
        alice.battlefield(study, "Mountain", "Mountain", counters = listOf(charge to 5))
        alice.activates(study, ability = 1, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 15
            study.counters(charge) shouldBe 0
        }
    }

    // CR 702.3b: with two +1/+1 counters it still can't attack
    @Test
    fun wispWithTwoCountersCantAttack() = scenario {
        alice.battlefield(wisp, counters = listOf(p1p1 to 2))
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(wisp) }
    }

    // CR 701.25 (surveil), 603.2: surveilling gives the third counter, then it attacks as though it didn't have defender (CR 702.3b)
    @Test
    fun wispAttacksAfterSurveilGivesTheThirdCounter() = scenario {
        alice.battlefield(wisp, "Island", counters = listOf(p1p1 to 2))
        alice.hand(glimpse)
        alice.library("Plains", "Plains")
        alice.casts(glimpse)
        resolveAll()
        chooseNone()
        playOut()
        expect { wisp.counters(p1p1) shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wisp)
        expect {
            wisp.tapped shouldBe true
            wisp.power shouldBe 5
        }
    }

    // CR 701.26a, 608.2c: only untapped Gates are offered; it draws one card for each Gate tapped; CR 603.2: a Gate entering draws one more
    @Test
    fun meetingDrawsForEachGateTappedAndForAGateEntering() = scenario {
        alice.battlefield("Island", "Island", "Island", gate, gate)
        alice.battlefield(gate, tapped = true)
        alice.hand(meeting, gate)
        alice.library("Plains", "Plains", "Plains", "Plains")
        alice.casts(meeting, paying = listOf("Island", "Island#1", "Island#2"))
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(gate, 0), card(gate, 1)), choice.options.toSet())
        answer(Answer.Objects(choice.options))
        playOut()
        expect { alice.hand.size shouldBe 3 }
        alice.plays(gate)
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.library.size shouldBe 1
        }
    }

    // CR 115.1, 601.2c: the two targets may be creatures of two different opponents, never alice's own; CR 701.26a
    @Test
    fun packOxTapsACreatureOfEachOpponent() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", rhino)
        alice.hand(packOx)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.casts(packOx)
        resolveAll()
        assertEquals(setOf(target(bear), target(ogre)), decision<Decision.Targets>().options.toSet())
        playOut(bear, ogre)
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe true
            rhino.tapped shouldBe false
        }
    }

    // CR 700.2, 115.3: both modes may target the same creature; it is tapped and gets -2/-4
    @Test
    fun ambushUsesBothModesOnOneCreature() = scenario {
        alice.battlefield("Island", "Island", "Swamp", "Swamp")
        alice.hand(ambush)
        bob.battlefield(rhino)
        alice.casts(ambush, modes = listOf(0, 1), targets = listOf(rhino, rhino))
        resolveAll()
        expect {
            rhino.tapped shouldBe true
            rhino.power shouldBe 2
            rhino.toughness shouldBe 1
        }
    }

    // CR 700.2, 115.3: each mode's target is chosen on its own: one creature is tapped, another gets -2/-4
    @Test
    fun ambushTapsOneCreatureAndShrinksAnother() = scenario {
        alice.battlefield("Island", "Island", "Swamp", "Swamp")
        alice.hand(ambush)
        bob.battlefield(bear, rhino)
        alice.casts(ambush, modes = listOf(0, 1), targets = listOf(bear, rhino))
        resolveAll()
        expect {
            bear.tapped shouldBe true
            bear.power shouldBe 2
            rhino.tapped shouldBe false
            rhino.power shouldBe 2
            rhino.toughness shouldBe 1
        }
    }
}
