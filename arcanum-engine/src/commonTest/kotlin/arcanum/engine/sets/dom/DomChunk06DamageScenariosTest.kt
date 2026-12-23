package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test

/**
 * The DOM cards of chunk 06 that give the engine something new, played: the invented names carry the oracle text of Cabal Paladin, Chainer's
 * Torment, Goblin Chainwhirler, Karplusan Hound, Radiating Lightning and The First Eruption.
 */
class DomChunk06DamageScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val templar = Cards.invent("Cinder Vow Templar", "{3}{B}", "Creature — Human Knight",
        "Whenever you cast a historic spell, this creature deals 2 damage to each opponent. (Artifacts, legendaries, and Sagas are historic.)", "4/2")
    private val anguish = Cards.invent("Gravecaller's Anguish", "{3}{B}", "Enchantment — Saga", """
        $sagaReminder
        I, II — This Saga deals 2 damage to each opponent and you gain 2 life.
        III — Create an X/X black Nightmare Horror creature token, where X is half your life total, rounded up. It deals X damage to you.
    """)
    private val lashspinner = Cards.invent("Goblin Lashspinner", "{R}{R}{R}", "Creature — Goblin Warrior", """
        First strike
        When this creature enters, it deals 1 damage to each opponent and each creature and planeswalker they control.
    """, "3/3")
    private val hound = Cards.invent("Ashpeak Hound", "{3}{R}", "Creature — Dog",
        "Whenever this creature attacks, if you control a Chandra planeswalker, this creature deals 2 damage to any target.", "3/3")
    private val branching = Cards.invent("Branching Lightning", "{3}{R}", "Instant",
        "Branching Lightning deals 3 damage to target player and 1 damage to each creature that player controls.")
    private val eruption = Cards.invent("The Elder Eruption", "{2}{R}", "Enchantment — Saga", """
        $sagaReminder
        I — This Saga deals 1 damage to each creature without flying.
        II — Add {R}{R}.
        III — Sacrifice a Mountain. If you do, this Saga deals 3 damage to each creature.
    """)

    private val relic = Cards.invent("Vowkeeper's Relic", "{1}", "Artifact", "")
    private val legend = Cards.invent("Orsa, Vow Herald", "{1}", "Legendary Creature — Human", "", "1/1")
    private val saga = Cards.invent("The Vowkeeper's Tale", "{1}", "Enchantment — Saga", """
        $sagaReminder
        I, II, III — You gain 1 life.
    """)
    private val squire = Cards.invent("Lashspin Squire", "{1}", "Creature — Human", "", "1/1")
    private val knight = Cards.invent("Lashspin Knight", "{1}", "Creature — Human Knight", "", "2/2")
    private val drake = Cards.invent("Lashspin Drake", "{1}", "Creature — Drake", "Flying", "1/1")
    private val pyromancer = Cards.invent("Vessa, Kindled Adept", "{2}{R}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", null)
    private val otherWalker = Cards.invent("Orsa, Ember Sage", "{2}{R}{R}", "Legendary Planeswalker — Jaya", "[+1]: You gain 1 life.", null)

    // CR 700.6 (historic: an artifact, a legendary or a Saga spell), 603.2, 102.2: each opponent is dealt 2 damage for each, not for a plain creature
    @Test
    fun templarTriggersOnHistoricSpells() = scenario(players = 3) {
        alice.battlefield(templar, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(relic, squire, legend, saga)
        alice.casts(relic)
        resolveAll()
        expect { bob.life shouldBe 18; carol.life shouldBe 18; alice.life shouldBe 20 }
        alice.casts(squire)
        resolveAll()
        expect { bob.life shouldBe 18; carol.life shouldBe 18 }
        alice.casts(legend)
        resolveAll()
        expect { bob.life shouldBe 16; carol.life shouldBe 16 }
        alice.casts(saga)
        resolveAll()
        expect { bob.life shouldBe 14; carol.life shouldBe 14 }
    }

    // CR 107.1a (half, rounded up), 608.2c: the token is X/X and it, not the Saga, deals X damage to Alice; its size is fixed as it is created
    // (CR 111.4), so it stays 11/11 when her life drops
    @Test
    fun anguishChapterThreeTokenDealsTheDamage() = scenario {
        alice.life = 21
        loreChapter(anguish, 3)
        playOut()
        expect {
            alice.life shouldBe 10
            "Nightmare Horror Token".power shouldBe 11
            "Nightmare Horror Token".toughness shouldBe 11
            log mentions "Nightmare Horror Token dealt 11 damage"
        }
    }

    // CR 102.2, 120.3, 608.2f: each opponent and each creature and planeswalker any of them controls is dealt 1 damage; Alice's creature isn't
    @Test
    fun lashspinnerHitsEachOpponentAndWhatTheyControl() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", squire)
        alice.hand(lashspinner)
        bob.battlefield(drake)
        bob.battlefield(otherWalker, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(knight)
        alice.casts(lashspinner)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
            bob.graveyard has drake
            otherWalker.counters(CounterKind.Loyalty) shouldBe 2
            carol.battlefield has knight
            card(knight).view.obj?.damage shouldBe 1
            alice.battlefield has squire
            card(squire).view.obj?.damage shouldBe 0
        }
    }

    // CR 603.4: the attack trigger needs a Chandra planeswalker; with one, it deals 2 damage to the chosen target
    @Test
    fun houndDealsDamageOnlyWithAChandra() = scenario {
        alice.battlefield(hound, pyromancer, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(squire)
        turn(step = TurnStep.BeginningOfCombat)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        playOut(squire)
        expect { bob.graveyard has squire }
    }

    // CR 603.4: another planeswalker type doesn't count, so nothing triggers
    @Test
    fun houndDoesNothingWithoutAChandra() = scenario {
        alice.battlefield(hound, otherWalker, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(squire)
        turn(step = TurnStep.BeginningOfCombat)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound)
        expect { stack.isEmpty() }
    }

    // CR 115.1, 120.3: "that player" is the target player: Bob and his creature are dealt damage, Carol's and Alice's creatures aren't
    @Test
    fun branchingLightningHitsOnlyTheTargetPlayersCreatures() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", squire)
        alice.hand(branching)
        bob.battlefield(drake)
        carol.battlefield(knight)
        alice.casts(branching, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 20
            bob.graveyard has drake
            card(knight).view.obj?.damage shouldBe 0
            card(squire).view.obj?.damage shouldBe 0
        }
    }

    // CR 715.3b: chapter I deals 1 damage to each creature without flying, whoever controls it
    @Test
    fun eruptionChapterOneSparesFlyers() = scenario {
        alice.battlefield(squire)
        bob.battlefield(drake)
        loreChapter(eruption, 1)
        playOut()
        expect {
            alice.graveyard has squire
            bob.battlefield has drake
        }
    }

    // CR 701.21a, 608.2c: with a Mountain to sacrifice, chapter III deals 3 damage to each creature
    @Test
    fun eruptionChapterThreeSacrificesAMountain() = scenario {
        alice.battlefield("Mountain", "Forest", knight)
        bob.battlefield(drake)
        loreChapter(eruption, 3)
        playOut("Mountain")
        expect {
            alice.graveyard has "Mountain"
            alice.battlefield has "Forest"
            alice.graveyard has knight
            bob.graveyard has drake
        }
    }

    // CR 608.2c: "If you do": with no Mountain nothing is sacrificed, so no damage is dealt
    @Test
    fun eruptionChapterThreeWithoutAMountainDealsNoDamage() = scenario {
        alice.battlefield("Forest", knight)
        bob.battlefield(drake)
        loreChapter(eruption, 3)
        playOut()
        expect {
            alice.battlefield has "Forest"
            alice.battlefield has knight
            bob.battlefield has drake
        }
    }
}
