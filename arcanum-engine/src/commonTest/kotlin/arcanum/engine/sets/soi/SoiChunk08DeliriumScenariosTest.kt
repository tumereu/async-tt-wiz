package arcanum.engine.sets.soi

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.delirious
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.mire
import arcanum.engine.sets.soi.Soi.peatHeron
import arcanum.engine.sets.soi.Soi.renna
import arcanum.engine.sets.soi.Soi.sentry
import arcanum.engine.sets.soi.Soi.threeTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Shadows over Innistrad chunk 08 (more delirium) in play: when each condition is checked (as a spell resolves, as an ability triggers, resolves
 * or is activated, between two combat damage steps), and targets of the opponent whose upkeep it is.
 */
class SoiChunk08DeliriumScenariosTest {
    private val reasonlessVigor = Cards.invent("Reasonless Vigor", "{3}{G}", "Instant", """
        Put two +1/+1 counters on target creature.
        Delirium — Put three +1/+1 counters on that creature instead if there are four or more card types among cards in your graveyard.
    """)
    private val mindfenFiend = Cards.invent("Mindfen Fiend", "{2}{B}{B}", "Creature — Demon", """
        Flying, trample
        When this creature enters, mill four cards.
        Delirium — At the beginning of your upkeep, you lose 4 life unless there are four or more card types among cards in your graveyard.
    """, "4/5")
    private val compulsiveTanner = Cards.invent("Compulsive Tanner", "{1}{G}", "Creature — Human Rogue", """
        When this creature enters, put a +1/+1 counter on target creature.
        Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, put a +1/+1 counter on target creature.
    """, "1/1")
    private val harvesterOfPaleWings = Cards.invent("Harvester of Pale Wings", "{3}{W}{W}", "Creature — Angel", """
        Flying
        Delirium — Sacrifice another creature: This creature gets +2/+1 until end of turn. Activate only if there are four or more card types among cards in your graveyard.
    """, "3/3")
    private val cinderManedLycan = Cards.invent("Cinder-Maned Lycan", "{R}{R}", "Creature — Wolf Horror", """
        First strike
        Delirium — This creature has double strike as long as there are four or more card types among cards in your graveyard.
    """, "2/2")
    private val gluttedGrubwurm = Cards.invent("Glutted Grubwurm", "{2}{G}{G}", "Creature — Wurm", """
        Trample
        Delirium — At the beginning of your upkeep, if there are four or more card types among cards in your graveyard, put three +1/+1 counters on this creature.
    """, "3/3")
    private val destrierOfTheAshes = Cards.invent("Destrier of the Ashes", "{3}{B}", "Creature — Nightmare Horse",
        "Delirium — {1}{B}: This creature gets +1/+1 until end of turn. Activate only if there are four or more card types among cards in your graveyard.", "3/3")
    private val molarThief = Cards.invent("Molar Thief", "{2}{B}", "Creature — Human Rogue", """
        When this creature enters, target creature an opponent controls gets -1/-1 until end of turn.
        Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, target creature that player controls gets -1/-1 until end of turn.
    """, "3/2")
    private val prankishShade = Cards.invent("Prankish Shade", "{W}", "Creature — Spirit", """
        Flying
        When this creature enters, tap target creature an opponent controls.
        Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, tap target creature that player controls.
    """, "1/1")
    private val crossTheWildwood = Cards.invent("Cross the Wildwood", "{G}", "Sorcery", """
        Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
        Delirium — If there are four or more card types among cards in your graveyard, instead search your library for a creature or land card, reveal it, put it into your hand, then shuffle.
    """)

    private val plusOne = CounterKind.PowerToughness(1, 1)

    /** The open target decision offers exactly the creatures [names]. */
    private fun Scenario.offers(vararg names: String) =
        assertEquals(names.map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())

    /** The names of the cards the open search offers. */
    private fun Scenario.found(): Set<String> =
        decision<Decision.ChooseObjects>().options.map { state.obj(it)!!.definition.faces.first().name }.toSet()

    // CR 608.2n: the instant is still on the Stack as it counts, not the fourth type in your graveyard
    @Test
    fun vigorDoesNotCountItself() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", drudge)
        alice.hand(reasonlessVigor)
        alice.graveyard(*threeTypes)
        alice.casts(reasonlessVigor, target = drudge)
        resolveAll()
        expect {
            alice.graveyard has reasonlessVigor
            drudge.counters(plusOne) shouldBe 2
        }
    }

    // CR 608.2c: three instead of two, not five
    @Test
    fun vigorPutsThreeCountersWithDelirium() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", drudge)
        alice.hand(reasonlessVigor)
        alice.graveyard(*delirious)
        alice.casts(reasonlessVigor, target = drudge)
        resolveAll()
        expect { drudge.counters(plusOne) shouldBe 3 }
    }

    @Test
    fun fiendMillsAndTakesFourLifeEachUpkeep() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(mindfenFiend)
        alice.library("Forest", "Forest", "Forest", drudge, "Island")
        bob.library("Forest", "Forest")
        alice.casts(mindfenFiend)
        resolveAll()
        expect {
            alice.graveyard.names.toSet() shouldBe setOf<String?>("Forest", drudge)
            alice.graveyard.size shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(0, state.stack.size)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            alice.life shouldBe 16
            bob.life shouldBe 20
        }
    }

    // CR 603.4: "unless" isn't an intervening "if": it triggers with delirium too, and what counts is the graveyard as it resolves
    @Test
    fun fiendTakesLifeWhenDeliriumIsGoneAsItResolves() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(mindfenFiend)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(1, state.stack.size)
        move(damp, Zone.Exile)
        resolveAll()
        expect { alice.life shouldBe 16 }
    }

    @Test
    fun fiendSparesYouWhenYouReachDeliriumInResponse() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(mindfenFiend)
        alice.graveyard(*threeTypes)
        alice.hand(damp)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(1, state.stack.size)
        move(damp, Zone.Graveyard)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 603.4: checked as the upkeep begins: reaching delirium later in that upkeep is too late
    @Test
    fun grubwurmDoesNotTriggerWithoutDelirium() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(gluttedGrubwurm)
        alice.graveyard(*threeTypes)
        alice.hand(damp)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(0, state.stack.size)
        move(damp, Zone.Graveyard)
        settle()
        assertEquals(0, state.stack.size)
        expect { gluttedGrubwurm.counters(plusOne) shouldBe 0 }
    }

    @Test
    fun grubwurmGrowsWithDelirium() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(gluttedGrubwurm)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { listOf(gluttedGrubwurm.power, gluttedGrubwurm.toughness) shouldBe listOf<Int?>(6, 6) }
    }

    // CR 603.4: and again as it resolves
    @Test
    fun grubwurmStaysSmallWhenDeliriumIsGoneAsItResolves() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(gluttedGrubwurm)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(1, state.stack.size)
        move(damp, Zone.Exile)
        resolveAll()
        expect { gluttedGrubwurm.counters(plusOne) shouldBe 0 }
    }

    // CR 503.1a, 115.1: any creature as a target, in each opponent's upkeep and not in yours
    @Test
    fun tannerGrowsACreatureInEachOpponentsUpkeep() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", drudge)
        alice.hand(compulsiveTanner)
        alice.graveyard(*delirious)
        bob.battlefield(fenHeron)
        for (player in listOf(bob, carol)) player.library("Forest", "Forest")
        alice.casts(compulsiveTanner)
        resolveAll()
        offers(compulsiveTanner, drudge, fenHeron)
        targets(compulsiveTanner)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        offers(compulsiveTanner, drudge, fenHeron)
        targets(drudge)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        targets(compulsiveTanner)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertNull(pending)
        assertEquals(0, state.stack.size)
        expect {
            compulsiveTanner.counters(plusOne) shouldBe 2
            drudge.counters(plusOne) shouldBe 1
            fenHeron.counters(plusOne) shouldBe 0
        }
    }

    // CR 603.4, 115.1: any opponent's creature on entering, then only one of the opponent whose upkeep it is
    @Test
    fun thiefWeakensACreatureOfTheOpponentWhoseUpkeepItIs() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(molarThief)
        alice.graveyard(*delirious)
        bob.battlefield(drudge, fenHeron)
        carol.battlefield(peatHeron, sentry)
        for (player in listOf(bob, carol)) player.library("Forest", "Forest")
        alice.casts(molarThief)
        resolveAll()
        offers(drudge, fenHeron, peatHeron, sentry)
        targets(peatHeron)
        resolveAll()
        expect { carol.graveyard has peatHeron }
        advanceTo(TurnStep.Upkeep, turn = 2)
        offers(drudge, fenHeron)
        targets(drudge)
        resolveAll()
        expect { listOf(drudge.power, drudge.toughness) shouldBe listOf<Int?>(1, 1) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            listOf(drudge.power, drudge.toughness) shouldBe listOf<Int?>(2, 2)
            carol.battlefield has sentry
        }
    }

    // CR 603.4, 502.3: nothing in Bob's upkeep without delirium; in Carol's, after her untap step, one of her creatures
    @Test
    fun shadeTapsACreatureOfTheOpponentWhoseUpkeepItIs() = scenario(players = 3) {
        alice.battlefield("Plains")
        alice.hand(prankishShade, damp)
        alice.graveyard(*threeTypes)
        bob.battlefield(drudge)
        carol.battlefield(peatHeron, sentry)
        for (player in listOf(bob, carol)) player.library("Forest", "Forest")
        alice.casts(prankishShade)
        resolveAll()
        offers(drudge, peatHeron, sentry)
        targets(peatHeron)
        resolveAll()
        expect { peatHeron.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertNull(pending)
        assertEquals(0, state.stack.size)
        move(damp, Zone.Graveyard)
        advanceTo(TurnStep.Upkeep, turn = 3)
        offers(peatHeron, sentry)
        targets(sentry)
        resolveAll()
        expect {
            sentry.tapped shouldBe true
            peatHeron.tapped shouldBe false
            drudge.tapped shouldBe false
        }
    }

    // CR 602.5: checked before the cost is paid: the creature it would sacrifice doesn't bring the missing type
    @Test
    fun harvesterCannotSacrificeItsWayToDelirium() = scenario {
        alice.battlefield(harvesterOfPaleWings, drudge, fenHeron)
        alice.graveyard("Swamp", lantern, damp)
        alice.hand(dirge)
        assertFailsWith<IllegalArgumentException> { alice.activates(harvesterOfPaleWings, choosing = listOf(drudge)) }
        move(dirge, Zone.Graveyard)
        alice.activates(harvesterOfPaleWings)
        assertEquals(setOf(drudge, fenHeron), found())
        alice.chooses(drudge)
        expect { alice.graveyard has drudge }
        resolveAll()
        expect {
            listOf(harvesterOfPaleWings.power, harvesterOfPaleWings.toughness) shouldBe listOf<Int?>(5, 4)
            alice.battlefield has fenHeron
        }
    }

    // CR 602.5: only activating needs delirium: what is on the Stack resolves without it, a further activation is refused
    @Test
    fun destrierKeepsTheActivationsMadeWithDelirium() = scenario {
        alice.battlefield(destrierOfTheAshes, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(*delirious)
        alice.activates(destrierOfTheAshes)
        alice.activates(destrierOfTheAshes)
        assertEquals(2, state.stack.size)
        move(damp, Zone.Exile)
        resolveAll()
        expect { listOf(destrierOfTheAshes.power, destrierOfTheAshes.toughness) shouldBe listOf<Int?>(5, 5) }
        assertFailsWith<IllegalArgumentException> { alice.activates(destrierOfTheAshes) }
    }

    // CR 702.4b: damage in both combat damage steps
    @Test
    fun lycanStrikesTwiceWithDelirium() = scenario {
        alice.battlefield(cinderManedLycan)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderManedLycan)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 702.4d: double strike gained after its first-strike damage lets it deal damage again
    @Test
    fun lycanReachingDeliriumAfterFirstStrikeDamageStrikesAgain() = scenario {
        alice.battlefield(cinderManedLycan)
        alice.graveyard(*threeTypes)
        alice.hand(damp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderManedLycan)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 18 }
        move(damp, Zone.Graveyard)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 702.4c: double strike lost during the first combat damage step: no damage in the second
    @Test
    fun lycanLosingDeliriumAfterFirstStrikeDamageStopsThere() = scenario {
        alice.battlefield(cinderManedLycan)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinderManedLycan)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 18 }
        move(damp, Zone.Exile)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 701.23a, 608.2n: a basic land card only; the sorcery on the Stack is no fourth type in your graveyard
    @Test
    fun crossingWithoutDeliriumFindsABasicLand() = scenario {
        alice.battlefield("Forest")
        alice.hand(crossTheWildwood)
        alice.graveyard(*threeTypes)
        alice.library("Plains", "Island", mire, drudge, renna)
        alice.casts(crossTheWildwood)
        allPass()
        assertEquals(setOf("Plains", "Island"), found())
        alice.chooses("Island")
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.names shouldBe listOf("Island")
            alice.library.size shouldBe 4
        }
    }

    // CR 608.2c: one search instead of the other, for any land or a creature
    @Test
    fun crossingWithDeliriumFindsACreatureOrAnyLand() = scenario {
        alice.battlefield("Forest")
        alice.hand(crossTheWildwood)
        alice.graveyard(*delirious)
        alice.library("Plains", "Island", mire, drudge, renna)
        alice.casts(crossTheWildwood)
        allPass()
        assertEquals(setOf("Plains", "Island", mire, drudge), found())
        alice.chooses(drudge)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.names shouldBe listOf(drudge)
            alice.library.size shouldBe 4
        }
    }
}
