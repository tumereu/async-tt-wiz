package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The ZNR kicker cards of chunk 08, played where the kicker changes something the earlier kicker tests didn't: a kicked draw, a mill of half
 * each opponent's own library (three players), the entering creature's haste, a creature that returns unless kicked, a kicked defender that
 * may attack, a kicked "all able to block do so" and an X kicker.
 */
class ZnrChunk08KickerPart2ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val study = Cards.invent("Study of the Depths", "{2}{U}", "Sorcery", """
        Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
        Draw two cards. If this spell was kicked, draw three cards instead.
    """)
    private val roar = Cards.invent("Hollow Roar", "{1}{U}", "Sorcery", """
        Kicker {3}{U}
        Each opponent mills eight cards. If this spell was kicked, instead each opponent mills half their library, rounded up.
    """)
    private val rider = Cards.invent("Pyrefield Rider", "{3}{R}", "Creature — Human Warrior", """
        Kicker {1}{R} (You may pay an additional {1}{R} as you cast this spell.)
        When this creature enters, if it was kicked, it gains haste until end of turn.
    """, "4/3")
    private val charger = Cards.invent("Skyhorn Charger", "{1}{R}{R}", "Creature — Giant Warrior", """
        Kicker {2}
        Trample, haste
        If this creature was kicked, it enters with a +1/+1 counter on it.
        At the beginning of your end step, if this creature doesn't have a +1/+1 counter on it, return it to its owner's hand.
    """, "4/3")
    private val sentinel = Cards.invent("Vaultguard Sentinel", "{3}", "Artifact Creature — Gargoyle", """
        Kicker {4} (You may pay an additional {4} as you cast this spell.)
        Flying, defender
        If this creature was kicked, it enters with two +1/+1 counters on it.
        As long as this creature has a +1/+1 counter on it, it can attack as though it didn't have defender.
    """, "2/3")
    private val mage = Cards.invent("Tangleroot Mage", "{2}{G}", "Creature — Elf Wizard", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        When this creature enters, if it was kicked, all creatures able to block target creature this turn do so.
    """, "2/3")
    private val diver = Cards.invent("Cloudthief Diver", "{1}{U}", "Creature — Merfolk Rogue", """
        Kicker {X}. X can't be 0. (You may pay an additional {X} as you cast this spell.)
        Flying
        When this creature enters, if it was kicked, gain control of target artifact with mana value X or less. If that artifact is an Equipment, attach it to this creature.
    """, "2/1")
    private val surge = Cards.invent("Thicket Surge", "{3}{G}", "Sorcery", """
        Kicker {4} (You may pay an additional {4} as you cast this spell.)
        Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle. If this spell was kicked, put two +1/+1 counters on each creature you control.
    """)
    private val bear = Cards.invent("Ondu Scrapbear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Ondu Scrapwolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val trinket = Cards.invent("Ondu Brasstrinket", "{2}", "Artifact", "")
    private val idol = Cards.invent("Ondu Greatidol", "{5}", "Artifact", "")

    // CR 702.33d: kicked, three cards instead of two (not five)
    @Test
    fun studyKickedDrawsThree() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(study)
        alice.library("Forest", "Forest", "Forest", "Forest")
        alice.casts(study, kicked = 1)
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
    }

    // CR 702.33d
    @Test
    fun studyUnkickedDrawsTwo() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(study)
        alice.library("Forest", "Forest", "Forest", "Forest")
        alice.casts(study, kicked = 0)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 702.33d, 107.1a, 701.17: three players, kicked: each opponent mills half of their own library, rounded up (5 -> 3, 4 -> 2)
    @Test
    fun roarKickedMillsHalfEachOpponentsOwnLibrary() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(roar)
        alice.library("Forest", "Forest")
        bob.library("Island", "Island", "Island", "Island", "Island")
        carol.library("Swamp", "Swamp", "Swamp", "Swamp")
        alice.casts(roar, kicked = 1)
        resolveAll()
        expect {
            alice.library.size shouldBe 2
            bob.library.size shouldBe 2
            carol.library.size shouldBe 2
        }
    }

    // CR 702.33d, 701.17: unkicked, eight each
    @Test
    fun roarUnkickedMillsEightFromEachOpponent() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(roar)
        bob.library("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        carol.library("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.casts(roar, kicked = 0)
        resolveAll()
        expect {
            bob.library.size shouldBe 2
            carol.library.size shouldBe 1
        }
    }

    // CR 702.33d, 611.2a: kicked, the creature gains haste
    @Test
    fun riderKickedGainsHaste() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rider)
        alice.casts(rider, kicked = 1)
        resolveAll()
        expect { rider hasKeyword Keyword.Haste.kind }
    }

    // CR 702.33d: unkicked, no haste
    @Test
    fun riderUnkickedHasNoHaste() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rider)
        alice.casts(rider, kicked = 0)
        resolveAll()
        expect { assertTrue(!rider.view.characteristics!!.abilities.any { it.ability == Keyword.Haste }) }
    }

    // CR 614.1c, 603.4: unkicked, no counter at the beginning of the end step, so it returns to hand
    @Test
    fun chargerUnkickedReturnsAtEndStep() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(charger)
        alice.casts(charger, kicked = 0)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.hand has charger }
    }

    // CR 702.33d, 603.4: kicked, it enters with a +1/+1 counter and stays
    @Test
    fun chargerKickedStays() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(charger)
        alice.casts(charger, kicked = 1)
        resolveAll()
        expect { charger.counters(p1p1) shouldBe 1 }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.battlefield has charger
            charger.power shouldBe 5
        }
    }

    // CR 508.1a, 702.3b: with a +1/+1 counter it can attack despite defender; without, it can't
    @Test
    fun sentinelWithCounterMayAttack() = scenario {
        alice.battlefield(sentinel, counters = listOf(p1p1 to 2))
        advanceTo(TurnStep.DeclareAttackers)
        val attackers = Engine.options(state, alice.id).filterIsInstance<Input.DeclareAttackers>()
        assertTrue(attackers.any { it.attacks.isNotEmpty() })
    }

    @Test
    fun sentinelWithoutCounterCannotAttack() = scenario {
        alice.battlefield(sentinel)
        advanceTo(TurnStep.DeclareAttackers)
        val attackers = Engine.options(state, alice.id).filterIsInstance<Input.DeclareAttackers>()
        assertTrue(attackers.all { it.attacks.isEmpty() })
    }

    // CR 702.33d, 614.1c: kicked, two counters
    @Test
    fun sentinelKickedEntersWithTwoCounters() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(sentinel)
        alice.casts(sentinel, kicked = 1)
        resolveAll()
        expect { sentinel.counters(p1p1) shouldBe 2 }
    }

    // CR 509.1c: kicked, every creature able to block the targeted creature must, so bob's declaration lists both
    @Test
    fun mageKickedForcesTheBlocks() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(mage)
        bob.battlefield(wolf, trinket)
        alice.casts(mage, kicked = 1)
        resolveAll()
        answer(Answer.Targets(listOf(target(bear))))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { it.blocks.map { b -> b.blocker }.toSet() == setOf(card(wolf)) })
    }

    // CR 702.33d, 107.3m: the kicker's X is the X of the enters ability; X = 2 takes the 2-cost artifact, not the 5-cost one (CR 613.1b)
    @Test
    fun diverKickedWithXTwoTakesTheCheapArtifact() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(diver)
        bob.battlefield(trinket, idol)
        alice.casts(diver, kicked = 1, x = 2, target = trinket)
        resolveAll()
        expect {
            alice.battlefield has trinket
            bob.battlefield has idol
        }
    }

    // CR 702.33d, 701.23, 122.1: kicked, both basics enter tapped, then each creature gets two counters
    @Test
    fun surgeKickedAddsCountersToEachCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", bear, wolf)
        alice.hand(surge)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(surge, kicked = 1)
        resolveAll()
        while (pending is arcanum.engine.decision.Decision.ChooseObjects) {
            val d = decision<arcanum.engine.decision.Decision.ChooseObjects>()
            answer(arcanum.engine.decision.Answer.Objects(d.options.take(d.max ?: d.min)))
            resolveAll()
        }
        expect {
            bear.counters(p1p1) shouldBe 2
            wolf.counters(p1p1) shouldBe 2
        }
    }
}
