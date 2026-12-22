package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** GRN chunk 04, played: triggered abilities: an intervening "if" comparing the creature entering or dying with this one, a counter cap
 * checked again on resolution, an optional fight with the chosen target, an upkeep exile or sacrifice, combat damage triggers that exile
 * with hit counters, steal a face-down card or redraw the hand, planeswalker conditions, and a loyalty ability counting the graveyard.
 * The cards are invented, with the real cards' oracle text. */
class GrnChunk04TriggersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val hit = CounterKind.Named("hit")
    private val collector = Cards.invent("Hide Collector", "{G}", "Creature — Elf Warrior", """
        Whenever another creature you control enters or dies, if that creature's power is greater than this creature's, put a +1/+1 counter on this creature.
        As long as this creature has three or more +1/+1 counters on it, it has trample.
    """, "1/1")
    private val kin = Cards.invent("Boilover Kin", "{1}{R}", "Creature — Elemental", """
        Whenever you cast a red spell, if this creature has fewer than three +1/+1 counters on it, put a +1/+1 counter on this creature.
        Remove three +1/+1 counters from this creature: Add {R}{R}{R}.
    """, "1/1")
    private val harpooner = Cards.invent("Bog Harpooner", "{1}{G}", "Creature — Insect Warrior", """
        Reach
        Undergrowth — When this creature enters, choose up to one target creature you don't control with flying. This creature gets +X/+0 until end of turn, where X is the number of creature cards in your graveyard, then you may have this creature fight that creature.
    """, "3/2")
    private val troll = Cards.invent("Ossuary Troll", "{1}{B}{G}", "Creature — Troll", """
        Trample
        At the beginning of your upkeep, exile a creature card from your graveyard. If you do, put a +1/+1 counter on this creature. Otherwise, sacrifice it.
        {B}{G}, Discard a creature card: Put a +1/+1 counter on this creature.
    """, "4/4")
    private val agent = Cards.invent("Shadowknife Agent", "{1}{U}{B}", "Creature — Human Assassin",
        "As long as you've surveilled this turn, this creature has deathtouch and \"Whenever this creature deals combat damage to a player, you draw a card.\"",
        "2/3")
    private val ixtra = Cards.invent("Ixtra, the Quieter", "{2}{U}{B}", "Legendary Creature — Vampire Assassin", """
        Ixtra can't be blocked.
        Whenever Ixtra deals combat damage to a player, exile target creature that player controls and put a hit counter on that card. That player loses the game if they own three or more exiled cards with hit counters on them. Ixtra's owner shuffles Ixtra into their library.
    """, "3/5")
    private val thief = Cards.invent("Thief of Reason", "{1}{U}{B}", "Creature — Specter", """
        Flying
        Whenever this creature deals combat damage to a player, look at the top three cards of that player's library, exile one of them face down, then put the rest into their graveyard. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.
    """, "2/2")
    private val gorger = Cards.invent("Tome Gorger", "{5}{R}", "Creature — Beast", """
        Trample
        Whenever this creature deals combat damage to a player, you may discard all the cards in your hand. If you do, draw that many cards.
    """, "4/5")
    private val arcbinder = Cards.invent("Ral's Arcbinder", "{2}{U}{R}", "Creature — Lizard Wizard", """
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        Whenever this creature attacks, if you control a Ral planeswalker, this creature gets +1/+0 for each card in your hand until end of turn.
    """, "3/3")
    private val sisska = Cards.invent("Sisska, Marble Gorgon", "{5}{B}{G}", "Legendary Planeswalker — Vraska", """
        [+2]: Put a +1/+1 counter on up to one target creature. That creature gains menace until end of turn.
        [−3]: Destroy target creature.
        [−10]: For each creature card in your graveyard, put a +1/+1 counter on each creature you control.
    """, loyalty = "5")
    private val acolyte = Cards.invent("Acolyte of Vraska", "{1}{B}{G}", "Creature — Zombie Soldier",
        "When this creature dies, if you control a Vraska planeswalker, you gain life equal to this creature's power.", "3/3")
    private val ral = Cards.invent("Ral, Storm Herald", "{2}{U}{R}", "Legendary Planeswalker — Ral", "[+1]: You gain 1 life.", loyalty = "4")
    private val glider = Cards.invent("Fen Glider", "{U}", "Creature — Bird", "Flying", "1/1")
    private val gull = Cards.invent("Ember Gull", "{R}", "Creature — Bird", "Flying", "1/1")
    private val glance = Cards.invent("Murky Glance", "{U}", "Instant", "Surveil 1.")

    // CR 603.4, 603.6a: a creature of Alice's entering with more power than the Collector has adds a counter (then 2/2); one entering with
    // the same power doesn't trigger, nor does an opponent's
    @Test
    fun collectorGrowsWhenAStrongerCreatureOfYoursEnters() = scenario {
        alice.battlefield(collector)
        alice.hand(LtrPlain.bear, LtrPlain.knight)
        bob.hand(LtrPlain.ogre)
        alice.castsWithoutCosts(LtrPlain.bear)
        resolveAll()
        expect { collector.counters(p1p1) shouldBe 1 }
        alice.castsWithoutCosts(LtrPlain.knight)
        resolveAll()
        bob.castsWithoutCosts(LtrPlain.ogre)
        resolveAll()
        expect {
            collector.counters(p1p1) shouldBe 1
            collector.power shouldBe 2
        }
    }

    // CR 603.10a, 603.4: a dying creature's power is the one it last had on the battlefield (5); CR 613.4c: three counters give it trample
    @Test
    fun collectorGrowsWhenAStrongerCreatureDiesAndTramplesAtThreeCounters() = scenario {
        alice.battlefield(collector, counters = listOf(p1p1 to 2))
        alice.battlefield(LtrPlain.giant)
        alice.hand(LtrPlain.doom)
        expect { collector lacksKeyword Keyword.Trample }
        alice.castsWithoutCosts(LtrPlain.doom, target = LtrPlain.giant)
        resolveAll()
        expect {
            alice.graveyard has LtrPlain.giant
            collector.counters(p1p1) shouldBe 3
            collector hasKeyword Keyword.Trample
        }
    }

    // CR 603.4: both red spells trigger while the Kin has two counters, but the trigger resolving second finds three and adds none; a blue
    // spell doesn't trigger
    @Test
    fun kinStopsAtThreeCounters() = scenario {
        alice.battlefield(kin, counters = listOf(p1p1 to 2))
        alice.hand(LtrPlain.notes, LtrPlain.zap, LtrPlain.zap)
        alice.library(LtrPlain.ogre)
        alice.castsWithoutCosts(LtrPlain.notes)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.castsWithoutCosts(LtrPlain.zap, target = "bob")
        alice.castsWithoutCosts(LtrPlain.zap, target = "bob")
        expect { stack.size shouldBe 4 }
        resolveAll()
        expect { kin.counters(p1p1) shouldBe 3 }
        assertEquals(16, bob.life)
    }

    // CR 605.1a, 106.4: removing the three counters is a mana ability's cost; the mana goes to Alice's pool
    @Test
    fun kinRemovesThreeCountersForThreeRedMana() = scenario {
        alice.battlefield(kin, counters = listOf(p1p1 to 3))
        alice.activates(kin)
        expect { kin.counters(p1p1) shouldBe 0 }
        assertEquals(3, alice.pool.size)
    }

    // CR 115.1: only a creature with flying an opponent controls can be the target; CR 608.2h: X counts Alice's creature cards (2) as the
    // ability resolves; CR 701.14a: the 5/2 Harpooner and the 1/1 Glider deal damage to each other
    @Test
    fun harpoonerPumpsThenFightsTheChosenFlyer() = scenario(players = 3) {
        alice.battlefield(LtrPlain.hawk)
        alice.graveyard(LtrPlain.bear, LtrPlain.elf, "Forest")
        alice.hand(harpooner)
        bob.battlefield(glider, LtrPlain.ogre)
        carol.battlefield(gull)
        alice.castsWithoutCosts(harpooner)
        resolve()
        assertEquals(setOf(target(glider), target(gull)), decision<Decision.Targets>().options.toSet())
        playOut(glider)
        expect {
            bob.graveyard has glider
            harpooner.power shouldBe 5
            harpooner.view.obj?.damage shouldBe 1
            alice.battlefield has harpooner
        }
    }

    // "up to one": with no target chosen the Harpooner still gets +X/+0 (X = 1) and fights nothing (CR 701.14b)
    @Test
    fun harpoonerWithoutATargetStillGetsTheBonus() = scenario {
        alice.graveyard(LtrPlain.bear)
        alice.hand(harpooner)
        bob.battlefield(LtrPlain.ogre)
        alice.castsWithoutCosts(harpooner)
        playOut()
        expect {
            harpooner.power shouldBe 4
            harpooner.view.obj?.damage shouldBe 0
            bob.battlefield has LtrPlain.ogre
        }
    }

    // CR 608.2b: its only target gone, the ability doesn't resolve: no +X/+0
    @Test
    fun harpoonerGetsNothingWhenItsTargetIsGone() = scenario {
        alice.graveyard(LtrPlain.bear)
        alice.hand(harpooner, LtrPlain.doom)
        bob.battlefield(glider)
        alice.castsWithoutCosts(harpooner)
        resolve()
        answer(Answer.Targets(listOf(target(glider))))
        alice.castsWithoutCosts(LtrPlain.doom, target = glider)
        playOut()
        expect {
            bob.graveyard has glider
            harpooner.power shouldBe 3
        }
    }

    // CR 503.1a, 608.2c: the creature card exiled from Alice's graveyard gives the Troll its counter
    @Test
    fun trollExilesACreatureCardAndGrows() = scenario {
        alice.battlefield(troll)
        alice.graveyard(LtrPlain.bear, "Forest")
        aliceUpkeep()
        playOut(LtrPlain.bear)
        expect {
            alice.exile has LtrPlain.bear
            alice.graveyard has "Forest"
            troll.counters(p1p1) shouldBe 1
            troll.power shouldBe 5
        }
    }

    // CR 608.2c: with no creature card in Alice's graveyard nothing is exiled, so she sacrifices the Troll
    @Test
    fun trollIsSacrificedWithoutACreatureCard() = scenario {
        alice.battlefield(troll)
        alice.graveyard("Forest")
        aliceUpkeep()
        playOut()
        expect {
            alice.graveyard has troll
            alice.graveyard has "Forest"
        }
    }

    // CR 611.3a: the abilities apply only once Alice has surveilled this turn (CR 701.25a); then the granted trigger draws on combat damage
    @Test
    fun agentGetsDeathtouchAndTheDrawAfterASurveil() = scenario {
        alice.battlefield(agent)
        alice.hand(glance)
        alice.library(LtrPlain.ogre, LtrPlain.bear)
        expect { agent lacksKeyword Keyword.Deathtouch }
        alice.castsWithoutCosts(glance)
        playOut()
        expect {
            agent hasKeyword Keyword.Deathtouch
            alice.library.size shouldBe 2
        }
        hits(agent)
        expect {
            alice.hand has LtrPlain.ogre
            alice.library.size shouldBe 1
        }
    }

    // CR 115.1: the target is a creature the damaged player (Carol) controls; CR 122.1, 400.7: the hit counter goes on the card in exile;
    // CR 104.3e: Carol now owns three exiled cards with hit counters (Bob's own doesn't count for her) and loses; CR 701.24a: Ixtra is
    // shuffled into Alice's library
    @Test
    fun ixtraExilesWithAHitCounterAndTheThirdLoses() = scenario(players = 3) {
        alice.battlefield(ixtra)
        alice.library(LtrPlain.ogre, LtrPlain.ogre)
        bob.battlefield(LtrPlain.orc)
        carol.battlefield(LtrPlain.bear, LtrPlain.elf)
        put(carol, listOf(LtrPlain.knight, LtrPlain.goblin), Zone.Exile, counters = listOf(hit to 1))
        put(bob, listOf(LtrPlain.human), Zone.Exile, counters = listOf(hit to 1))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ixtra, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.CombatDamage)
        assertEquals(setOf(target(LtrPlain.bear), target(LtrPlain.elf)), decision<Decision.Targets>().options.toSet())
        playOut(LtrPlain.bear)
        assertTrue(state.player(carol.id).lost)
        assertFalse(state.player(bob.id).lost)
        expect {
            alice.library has ixtra
            alice.library.size shouldBe 3
        }
    }

    // CR 104.3e: two exiled cards with hit counters aren't enough; the new one has its counter
    @Test
    fun ixtraSecondHitCounterDoesNotLose() = scenario {
        alice.battlefield(ixtra)
        bob.battlefield(LtrPlain.ogre)
        put(bob, listOf(LtrPlain.knight), Zone.Exile, counters = listOf(hit to 1))
        hits(ixtra, picks = listOf(LtrPlain.ogre))
        assertFalse(state.player(bob.id).lost)
        expect {
            bob.exile has LtrPlain.ogre
            LtrPlain.ogre.counters(hit) shouldBe 1
            alice.library has ixtra
            alice.battlefield lacks ixtra
        }
    }

    // CR 603.3d: the player dealt damage controls no creature, so the trigger has no target and is removed: Ixtra isn't shuffled away
    @Test
    fun ixtraStaysWhenThePlayerHasNoCreature() = scenario {
        alice.battlefield(ixtra)
        hits(ixtra)
        expect {
            alice.battlefield has ixtra
            stack.size shouldBe 0
        }
        assertEquals(17, bob.life)
    }

    // CR 406.3: Alice looked at the card she exiled face down, so she may go on looking at it (Bob may not); CR 601.2a, 609.4b: she casts
    // it with mana of any type (two Islands for a green spell); the others go to Bob's graveyard
    @Test
    fun thiefExilesOneFaceDownAndCastsItWithAnyMana() = scenario {
        alice.battlefield(thief, "Island", "Island")
        bob.library(LtrPlain.zap, LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf)
        hits(thief, picks = listOf(LtrPlain.bear))
        expect {
            bob.graveyard has LtrPlain.zap
            bob.graveyard has LtrPlain.ogre
            bob.library.size shouldBe 1
            LtrPlain.bear.zone shouldBe Zone.Exile
        }
        assertTrue(state.objOrThrow(card(LtrPlain.bear)).faceDown)
        val view = arcanum.engine.Engine.view(state)
        assertEquals(true, card(LtrPlain.bear) in arcanum.engine.action.Knowledge.visible(state, view, alice.id))
        assertEquals(false, card(LtrPlain.bear) in arcanum.engine.action.Knowledge.visible(state, view, bob.id))
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(LtrPlain.bear, way = permitted(LtrPlain.bear), paying = listOf("Island", "Island#1"))
        resolveAll()
        expect {
            alice.battlefield has LtrPlain.bear
            LtrPlain.bear.controller shouldBe alice.id
        }
    }

    // CR 701.9a, 121.2: all three cards discarded, then three drawn
    @Test
    fun gorgerRedrawsTheWholeHand() = scenario {
        alice.battlefield(gorger)
        alice.hand(LtrPlain.notes, LtrPlain.zap, "Island")
        alice.library(LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf, LtrPlain.giant)
        hits(gorger)
        expect {
            alice.graveyard has LtrPlain.notes
            alice.graveyard has LtrPlain.zap
            alice.graveyard has "Island"
            alice.hand.size shouldBe 3
            alice.hand has LtrPlain.elf
            alice.library.size shouldBe 1
        }
    }

    // CR 701.9a: with an empty hand there is nothing to discard, so "that many" is none and nothing is drawn
    @Test
    fun gorgerWithAnEmptyHandDrawsNothing() = scenario {
        alice.battlefield(gorger)
        alice.library(LtrPlain.bear, LtrPlain.ogre)
        hits(gorger)
        expect {
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 2
        }
    }

    // CR 603.4: with a Ral planeswalker, the attack trigger counts Alice's three cards in hand as it resolves (CR 608.2h); without one it
    // doesn't trigger
    @Test
    fun arcbinderGetsAPointPerCardInHandWithRal() = scenario {
        alice.battlefield(arcbinder)
        alice.battlefield(ral, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(LtrPlain.notes, LtrPlain.zap, "Island")
        unblocked(arcbinder)
        expect { arcbinder.power shouldBe 6 }
    }

    @Test
    fun arcbinderWithoutRalGetsNothing() = scenario {
        alice.battlefield(arcbinder)
        alice.hand(LtrPlain.notes, LtrPlain.zap, "Island")
        unblocked(arcbinder)
        expect { arcbinder.power shouldBe 3 }
    }

    // CR 603.10a: the power the Acolyte last had on the battlefield (4, with its counter); CR 603.4: only while Alice controls a Vraska
    @Test
    fun acolyteGainsItsPowerWithAVraska() = scenario {
        alice.battlefield(sisska, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(acolyte, counters = listOf(p1p1 to 1))
        alice.hand(LtrPlain.doom)
        alice.castsWithoutCosts(LtrPlain.doom, target = acolyte)
        resolveAll()
        expect { alice.graveyard has acolyte }
        assertEquals(24, alice.life)
    }

    @Test
    fun acolyteWithoutVraskaGainsNothing() = scenario {
        alice.battlefield(acolyte)
        alice.hand(LtrPlain.doom)
        alice.castsWithoutCosts(LtrPlain.doom, target = acolyte)
        resolveAll()
        assertEquals(20, alice.life)
    }

    // CR 608.2h: three creature cards in Alice's graveyard (not the land) put three counters on each creature she controls, none on Bob's;
    // CR 704.5i: Sisska, left with no loyalty, goes to the graveyard
    @Test
    fun sisskaUltimateCountsTheCreatureCardsInYourGraveyard() = scenario {
        alice.battlefield(sisska, counters = listOf(CounterKind.Loyalty to 10))
        alice.battlefield(LtrPlain.knight, LtrPlain.goblin)
        alice.graveyard(LtrPlain.bear, LtrPlain.elf, LtrPlain.ogre, "Forest")
        bob.battlefield(LtrPlain.orc)
        alice.activates(sisska, ability = 2)
        resolveAll()
        expect {
            LtrPlain.knight.counters(p1p1) shouldBe 3
            LtrPlain.goblin.counters(p1p1) shouldBe 3
            LtrPlain.orc.counters(p1p1) shouldBe 0
            alice.graveyard has sisska
        }
    }
}
