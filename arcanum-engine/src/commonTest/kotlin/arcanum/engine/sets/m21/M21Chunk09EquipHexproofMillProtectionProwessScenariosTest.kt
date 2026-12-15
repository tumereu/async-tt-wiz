package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 9 of M21: Equipment, hexproof from, mill, protection and prowess cards, played. */
class M21Chunk09EquipHexproofMillProtectionProwessScenariosTest {
    private val soul = CounterKind.Named("soul")
    private val scythe = Cards.invent("Reaper's Soulblade", "{1}{B}", "Artifact — Equipment", """
        This Equipment enters with a soul counter on it.
        Equipped creature gets +1/+1 for each soul counter on this Equipment.
        Whenever equipped creature dies, put a soul counter on this Equipment.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val sword = Cards.invent("Iron Shortblade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val harbinger = Cards.invent("Thornback Forerunner", "{1}{G}{G}", "Creature — Beast", """
        Hexproof from black
        Whenever this creature deals combat damage to a player or planeswalker, look at that many cards from the top of your library. You may reveal a creature card or Garruk planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """.trimIndent(), "4/3")
    private val grub = Cards.invent("Gravepit Grub", "{3}{B}", "Creature — Insect", """
        This creature gets +X/+0, where X is the greatest power among creature cards in your graveyard.
        When this creature enters, mill four cards. (Put the top four cards of your library into your graveyard.)
    """.trimIndent(), "0/5")
    private val tutelage = Cards.invent("Mind-Drain Tutelage", "{2}{U}", "Enchantment", """
        When this enchantment enters, draw a card, then discard a card.
        Whenever you draw a card, target opponent mills two cards. (They put the top two cards of their library into their graveyard.)
    """.trimIndent())
    private val draught = Cards.invent("Twin Draught", "{2}{U}", "Sorcery", "Draw two cards.")
    private val enforcer = Cards.invent("Cutpurse Initiate", "{B}", "Creature — Human Rogue", """
        Flash
        Whenever this creature or another Rogue you control enters, each opponent mills two cards.
        As long as an opponent has eight or more cards in their graveyard, this creature gets +2/+1 and has deathtouch.
    """.trimIndent(), "1/1")
    private val angel = Cards.invent("Gilded Archangel", "{3}{W}{W}", "Creature — Angel",
        "Flying, first strike, lifelink, protection from Demons and from Dragons", "5/5")
    private val captain = Cards.invent("Shieldbearer Captain", "{3}{W}", "Creature — Human Knight", """
        Vigilance, protection from multicolored
        When this creature enters, put a +1/+1 counter on target creature you control.
        Whenever this creature or another creature you control dies, if it had a +1/+1 counter on it, create a 2/2 white Knight creature token with vigilance.
    """.trimIndent(), "3/4")
    private val masticore = Cards.invent("Warded Masticore", "{3}", "Artifact Creature — Masticore", """
        As an additional cost to cast this spell, discard a card.
        Protection from planeswalkers
        {1}: This creature deals 1 damage to target planeswalker.
        {3}: This creature gains indestructible until end of turn.
    """.trimIndent(), "3/4")
    private val immolator = Cards.invent("Emberbolt Adept", "{1}{R}", "Creature — Human Wizard", """
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        {R}, Sacrifice this creature: It deals damage equal to its power to target creature or planeswalker.
    """.trimIndent(), "2/2")
    private val surge = Cards.invent("Surgewing Elemental", "{3}{U}{U}", "Creature — Elemental", """
        This spell costs {2}{U} less to cast if you've cast an instant or sorcery spell this turn.
        Flying
        Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        When this creature enters, scry 2.
    """.trimIndent(), "3/3")
    private val gold = Cards.invent("Dusk-Dawn Duelist", "{W}{B}", "Creature — Human Knight", "", "2/2")
    private val spark = Cards.invent("Ember Lash Jab", "{R}", "Instant", "Ember Lash Jab deals 2 damage to target creature.")

    // CR 614.1c (enters with a counter), 613.4c (+1/+1 for each), 702.6a (equip), 603.10a (leaves-the-battlefield look back): the Equipment grows when its creature dies
    @Test
    fun scytheGrowsWhenTheEquippedCreatureDies() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", Plain.bear)
        alice.hand(scythe, Plain.doom)
        alice.casts(scythe)
        resolveAll()
        expect { scythe.counters(soul) shouldBe 1 }
        alice.activates(scythe, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 3
        }
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            scythe.counters(soul) shouldBe 2
        }
    }

    // CR 702.6a, 301.5c: moving the Equipment to another creature takes the bonus from the first one
    @Test
    fun shortbladeGivesPlusOneAndMovesOn() = scenario {
        alice.battlefield("Plains", "Plains", sword, Plain.bear, Plain.ogre)
        alice.activates(sword, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.power shouldBe 3 }
        alice.activates(sword, target = Plain.ogre)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 2
            Plain.ogre.power shouldBe 4
        }
    }

    // CR 510.2, 603.2, 701.20a: look at as many cards as damage dealt, take the creature, the rest go to the bottom
    @Test
    fun harbingerTakesACreatureFromTheTopAfterHittingAPlayer() = scenario {
        alice.battlefield(harbinger)
        alice.library("Forest", "Island", Plain.bear, "Mountain", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(harbinger)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        alice.chooses(Plain.bear)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.hand has Plain.bear
            alice.library.size shouldBe 4
        }
    }

    // CR 702.11d: hexproof from black: a black spell can't target it, a red one can
    @Test
    fun harbingerCantBeTargetedByBlackButByRed() = scenario {
        alice.battlefield(harbinger)
        bob.battlefield("Swamp", "Mountain")
        bob.hand(Plain.doom, spark)
        alice.passes()
        assertFailsWith<Throwable> { bob.casts(Plain.doom, target = harbinger) }
        bob.casts(spark, target = harbinger)
        resolveAll()
        expect { harbinger.view.obj!!.damage shouldBe 2 }
    }

    // CR 604.3, 613.4c: X is the greatest power among creature cards in your graveyard; the four milled cards count once milled
    @Test
    fun grubCountsTheBestCreatureInTheGraveyardIncludingMilledOnes() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(grub)
        alice.graveyard(Plain.bear)
        alice.library(Plain.ogre, "Forest", "Island", "Mountain", "Swamp")
        alice.casts(grub)
        expect { alice.graveyard.size shouldBe 1 }
        resolveAll()
        expect {
            alice.graveyard.size shouldBe 5
            grub.power shouldBe 3
            grub.toughness shouldBe 5
        }
    }

    // CR 121.2 (cards are drawn one at a time), 701.17a: each card drawn mills two; with three players the target opponent is chosen
    @Test
    fun tutelageMillsTwoPerCardDrawn() = scenario(players = 3) {
        alice.battlefield(tutelage, "Island", "Island", "Island")
        alice.hand(draught)
        alice.library("Forest", "Plains", "Mountain")
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        carol.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(draught)
        playOut("bob")
        expect {
            alice.hand.size shouldBe 2
            bob.graveyard.size shouldBe 4
            carol.graveyard.size shouldBe 0
        }
    }

    // CR 701.17a, 603.2 (the trigger's controller's opponents), 101.4: every opponent mills, for itself and for another Rogue; CR 604.2 the
    // static ability checks any opponent
    @Test
    fun enforcerMillsEveryOpponentAndGrowsWhenOneHasEightCards() = scenario(players = 3) {
        alice.hand(enforcer)
        alice.battlefield("Swamp")
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        carol.library("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        bob.graveyard("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(enforcer)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 8
            carol.graveyard.size shouldBe 2
            enforcer.power shouldBe 3
            enforcer.toughness shouldBe 2
            enforcer hasKeyword Keyword.Deathtouch
        }
    }

    // CR 604.2: no opponent has eight cards, so it stays a 1/1
    @Test
    fun enforcerStaysSmallWithoutEightCards() = scenario(players = 3) {
        alice.hand(enforcer)
        alice.battlefield("Swamp")
        bob.library("Forest", "Forest", "Forest")
        carol.library("Island", "Island", "Island")
        alice.casts(enforcer)
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 2
            enforcer.power shouldBe 1
        }
    }

    // CR 702.16b-e: protection from Dragons stops a Dragon from blocking the angel, any other flyer may
    @Test
    fun angelCantBeBlockedByADragon() = scenario {
        alice.battlefield(angel)
        bob.battlefield(Plain.dragon, Plain.flyer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(angel)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.dragon to angel) }
        bob.blocks(Plain.flyer to angel)
        advanceTo(TurnStep.EndOfCombat)
        expect { Plain.flyer.toughness shouldBe 2 }
    }

    // CR 702.16c (can't be blocked), 702.16e (damage prevented), 603.10a (last known information of the +1/+1 counter), 700.4 (dies):
    // a multicoloured creature can't block the Captain, and its dying with a counter makes a Knight
    @Test
    fun captainMakesAKnightWhenACounteredCreatureDiesAndIgnoresMulticoloredBlockers() = scenario {
        alice.battlefield(captain, Plain.bear)
        bob.battlefield(gold, Plain.elf)
        alice.hand(Plain.growth, Plain.doom)
        alice.castsWithoutCosts(Plain.growth, target = Plain.bear)
        resolveAll()
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            alice.battlefield has "Knight Token"
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(gold to captain) }
    }

    // CR 601.2b, 118.8 (an additional cost), 701.8a (discard is from the hand): the discard comes from the hand, with no other card it can't be cast
    @Test
    fun masticoreNeedsACardToDiscardFromHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(masticore, Plain.bear)
        alice.graveyard(Plain.ogre)
        alice.casts(masticore)
        playOut(Plain.bear)
        expect {
            alice.graveyard has Plain.bear
            alice.battlefield has masticore
        }
    }

    @Test
    fun masticoreCantBeCastWithOnlyItselfInHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(masticore)
        alice.graveyard(Plain.ogre)
        assertFailsWith<Throwable> { alice.casts(masticore) }
    }

    // CR 702.16e: its own damage to a planeswalker works; CR 120.3c, 306.8: loyalty counters are removed for damage to a planeswalker
    @Test
    fun masticorePingsAPlaneswalker() = scenario {
        alice.battlefield(masticore, "Swamp")
        bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(masticore, target = Plain.walker)
        resolveAll()
        expect { Plain.walker.counters(CounterKind.Loyalty) shouldBe 2 }
    }

    // CR 702.108a (prowess), 608.2h / 112.7a (last known information): sacrificed with a prowess boost, it deals its boosted power
    @Test
    fun immolatorDealsItsProwessBoostedPowerWhenSacrificed() = scenario {
        alice.battlefield(immolator, "Mountain", "Mountain", "Mountain")
        alice.hand(Plain.heal)
        bob.battlefield(Plain.giant)
        alice.castsWithoutCosts(Plain.heal)
        resolveAll()
        expect { immolator.power shouldBe 3 }
        alice.activates(immolator, target = Plain.giant)
        resolveAll()
        expect {
            Plain.giant.view.obj!!.damage shouldBe 3
            alice.graveyard has immolator
        }
    }

    // CR 601.2f (cost reduction), 702.108a, 701.22a (scry): after an instant the elemental costs {U}{U}, and scry 2 follows it entering
    @Test
    fun surgewingCostsLessAfterAnInstantAndScries() = scenario {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(surge, Plain.heal)
        alice.library("Forest", "Swamp")
        alice.casts(Plain.heal, paying = listOf("Plains"))
        resolveAll()
        alice.casts(surge)
        playOut()
        expect {
            alice.battlefield has surge
            alice.life shouldBe 22
        }
    }

    // CR 601.2f: with no instant or sorcery cast this turn it costs the full {3}{U}{U}, which three lands can't pay
    @Test
    fun surgewingCostsFullWithoutAnInstant() = scenario {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(surge)
        alice.casts(surge)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{3}{U}{U} can't be paid with three lands")
    }
}
