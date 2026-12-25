package arcanum.engine.sets.dom

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test

/**
 * The DOM cards of chunks 15 and 16 that give the engine something new, played: the invented names carry the oracle text of Kazarov,
 * Sengir Pureblood, The Eldest Reborn, Drudge Sentinel, Time of Ice, Naban, Dean of Iteration and Gilded Lotus (the other attack
 * requirements, counters, reveals, taps and untaps play exactly as earlier sets' scenarios).
 */
class DomChunk15AttackCountersTapUntapScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val kazarov = Cards.invent("Vethrin, Bloodline Heir", "{5}{B}{B}", "Legendary Creature — Vampire", """
        Flying
        Whenever a creature an opponent controls is dealt damage, put a +1/+1 counter on Vethrin.
        {3}{R}: Vethrin deals 2 damage to target creature.
    """.trimIndent(), "4/4")
    private val eldest = Cards.invent("The Elder Returned", "{4}{B}", "Enchantment — Saga", """
        $sagaReminder
        I — Each opponent sacrifices a creature or planeswalker of their choice.
        II — Each opponent discards a card.
        III — Put target creature or planeswalker card from a graveyard onto the battlefield under your control.
    """.trimIndent())
    private val sentinel = Cards.invent("Crypt Picket", "{2}{B}", "Creature — Skeleton Warrior",
        "{3}: Tap this creature. It gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)", "2/1")
    private val frost = Cards.invent("Season of Frost", "{3}{U}", "Enchantment — Saga", """
        $sagaReminder
        I, II — Tap target creature an opponent controls. It doesn't untap during its controller's untap step for as long as you control this Saga.
        III — Return all tapped creatures to their owners' hands.
    """.trimIndent())
    private val naban = Cards.invent("Orrin, Dean of Recursion", "{1}{U}", "Legendary Creature — Human Wizard",
        "If a Wizard you control entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.", "2/1")
    private val corolla = Cards.invent("Gilded Corolla", "{5}", "Artifact", "{T}: Add three mana of any one color.")

    private val tremor = Cards.invent("Cinderwash Tremor", "{1}{R}", "Sorcery", "Cinderwash Tremor deals 2 damage to each creature.")
    private val hymn = Cards.invent("Wardbreak Hymn", "{1}{W}", "Instant", "Destroy target enchantment.")
    private val bear = Cards.invent("Glimmerhide Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Glimmerhide Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elk = Cards.invent("Glimmerhide Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val sage = Cards.invent("Vessa, Glimmer Sage", "{2}{W}", "Legendary Planeswalker — Vessa", "[+1]: You gain 1 life.", loyalty = "3")
    private val apprentice = Cards.invent("Inkwell Apprentice", "{1}{U}", "Creature — Human Wizard", "When this creature enters, draw a card.", "1/1")
    private val cub = Cards.invent("Inkwell Cub", "{1}{U}", "Creature — Cat", "When this creature enters, draw a card.", "1/1")
    private val herald = Cards.invent("Inkwell Herald", "{1}{W}", "Enchantment", "Whenever a creature enters, you gain 1 life.")

    // CR 603.2, 120.3: one damage event dealing damage to two opponents' creatures triggers once for each of them; damage to Alice's own
    // creatures (Vethrin included) doesn't trigger (three players)
    @Test
    fun kazarovGrowsForEachOpponentsCreatureDealtDamage() = scenario(players = 3) {
        alice.battlefield(kazarov, ogre)
        bob.battlefield(bear)
        carol.battlefield(elk)
        alice.hand(tremor)
        alice.castsWithoutCosts(tremor)
        playOut()
        expect { kazarov.counters(p1p1) shouldBe 2 }
    }

    // CR 602.2, 120.3: its own damage to an opponent's creature triggers it, to Alice's own creature it doesn't
    @Test
    fun kazarovsOwnDamageToAnOpponentsCreatureTriggers() = scenario {
        alice.battlefield(kazarov, bear)
        bob.battlefield(ogre)
        alice.activatesWithoutCosts(kazarov, target = bear)
        playOut()
        expect { kazarov.counters(p1p1) shouldBe 0 }
        alice.activatesWithoutCosts(kazarov, target = ogre)
        playOut()
        expect { kazarov.counters(p1p1) shouldBe 1 }
    }

    // CR 714.2b, 701.21a: each opponent sacrifices one creature or planeswalker they control, chosen by them (three players)
    @Test
    fun eldestRebornChapterOneEachOpponentSacrificesOfTheirChoice() = scenario(players = 3) {
        bob.battlefield(bear)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(ogre)
        loreChapter(eldest, 1)
        playOut(sage)
        expect {
            bob.battlefield has bear
            bob.graveyard has sage
            carol.graveyard has ogre
        }
    }

    // CR 714.2b, 110.2 (under Alice's control), 306.5b (a planeswalker enters with its printed loyalty), 714.4 (sacrificed after III)
    @Test
    fun eldestRebornChapterThreeTakesAPlaneswalkerFromAnOpponentsGraveyard() = scenario(players = 3) {
        carol.graveyard(sage)
        loreChapter(eldest, 3)
        playOut(sage)
        expect {
            alice.battlefield has sage
            sage.controller shouldBe alice.id
            sage.counters(CounterKind.Loyalty) shouldBe 3
            alice.graveyard has eldest
        }
    }

    // CR 701.26a: an already tapped creature can't be tapped again, but the ability still gives it indestructible (CR 608.2c, 702.12b)
    @Test
    fun drudgeSentinelGainsIndestructibleWhenAlreadyTapped() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(sentinel, tapped = true)
        alice.activates(sentinel)
        resolveAll()
        expect {
            sentinel.tapped shouldBe true
            sentinel hasKeyword Keyword.Indestructible
        }
    }

    // CR 701.26a, 702.12b: untapped, it becomes tapped and indestructible until end of turn (CR 514.2)
    @Test
    fun drudgeSentinelTapsItselfAndGainsIndestructible() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(sentinel)
        alice.activates(sentinel)
        resolveAll()
        expect {
            sentinel.tapped shouldBe true
            sentinel hasKeyword Keyword.Indestructible
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { sentinel lacksKeyword Keyword.Indestructible }
    }

    // CR 714.2b, 502.3: the tapped creature stays tapped in its controller's untap step while Alice controls the Saga; Bob's other
    // permanents untap
    @Test
    fun timeOfIceHoldsTheCreatureTappedThroughItsUntapStep() = scenario {
        bob.battlefield(bear)
        bob.battlefield(ogre, tapped = true)
        loreChapter(frost, 1)
        playOut(bear)
        expect { bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe false
        }
    }

    // CR 611.2b: "for as long as you control this Saga" ends when the Saga leaves, so the creature untaps in the next untap step
    @Test
    fun timeOfIceLetsTheCreatureUntapOnceTheSagaIsGone() = scenario {
        bob.battlefield(bear)
        alice.hand(hymn)
        loreChapter(frost, 1)
        playOut(bear)
        alice.castsWithoutCosts(hymn, target = frost)
        playOut()
        expect { alice.graveyard has frost }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { bear.tapped shouldBe false }
    }

    // CR 714.2b: every tapped creature returns to its owner's hand, Alice's own included; untapped ones stay; CR 714.4 (sacrificed)
    @Test
    fun timeOfIceChapterThreeReturnsAllTappedCreatures() = scenario {
        alice.battlefield(ogre, tapped = true)
        bob.battlefield(bear, tapped = true)
        bob.battlefield(elk)
        loreChapter(frost, 3)
        playOut()
        expect {
            alice.hand has ogre
            bob.hand has bear
            bob.battlefield has elk
            alice.graveyard has frost
        }
    }

    // CR 603.2d: a Wizard entering makes Alice's enters triggers trigger twice (its own and another permanent's); a non-Wizard doesn't, and
    // an opponent's permanent's trigger triggers once
    @Test
    fun nabanDoublesTriggersOfAWizardEnteringOnly() = scenario {
        alice.battlefield(naban, herald)
        bob.battlefield(herald)
        alice.hand(apprentice, cub)
        alice.library("Island", "Island", "Island", "Island", "Island")
        alice.castsWithoutCosts(apprentice)
        playOut()
        expect {
            alice.hand.size shouldBe 3
            alice.life shouldBe 22
            bob.life shouldBe 21
        }
        alice.castsWithoutCosts(cub)
        playOut()
        expect {
            alice.hand.size shouldBe 3
            alice.life shouldBe 23
            bob.life shouldBe 22
        }
    }

    // chunk 16 (audit: false alarm): CR 106.1b, 605.1a: "three mana of any one color" is one colour chosen once, all three mana of it
    @Test
    fun gildedLotusAddsThreeManaOfTheOneChosenColor() = scenario {
        alice.battlefield(corolla)
        alice.activates(corolla)
        pending?.let { answer(Answer.ColorChoice(Color.Green)) }
        expect { alice.pool.map { it.color } shouldBe listOf(Color.Green, Color.Green, Color.Green) }
    }
}
