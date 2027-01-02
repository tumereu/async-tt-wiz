package arcanum.engine.sets.pcube

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.api.CounterKind
import arcanum.api.Players
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.modes
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.goadedBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Peasant Cube chunk 05: enters triggers and spells. */
class PcubeChunk05EntersTriggersAndSpellsScenariosTest {
    private val denial = Cards.invent("Resounding Denial", "{1}{U}", "Instant",
        "Return target nonland permanent and all other permanents with the same name as that permanent to their owners' hands.")
    private val adept = Cards.invent("Stillmind Adept", "{4}{W}", "Creature — Gith Monk", """
        Flash
        Flying
        Psychic Defense — When this creature enters, tap all creatures you don't control.
    """, "3/2")
    private val paragon = Cards.invent("Argent Vow Paragon", "{4}{W}", "Creature — Astartes Knight", """
        Flash
        Rites of Banishment — When this creature enters, destroy target attacking creature. If that creature is a Demon, exile it instead.
    """, "4/4")
    private val march = Cards.invent("Wilds on the March", "{3}{G}{G}", "Sorcery", """
        Creatures you control gain vigilance and trample until end of turn. Roll a d20.
        1—9 | Creatures you control get +2/+2 until end of turn.
        10—19 | Put two +1/+1 counters on each creature you control.
        20 | Put four +1/+1 counters on each creature you control.
    """)
    private val riddler = Cards.invent("Basalt Riddler", "{7}", "Artifact Creature — Sphinx", """
        Flying
        When this creature enters, choose an opponent. If that player has more cards in hand than you, draw cards equal to the difference.
    """, "4/4")
    private val drillmaster = Cards.invent("Drillmaster of the Ninth", "{4}{R}", "Creature — Alien Soldier", """
        Trample, haste
        Battalion — Whenever this creature and at least two other creatures attack, for each opponent, goad up to one target creature that player controls. Those creatures can't block this turn. (Until your next turn, they attack each combat if able and attack a player other than you if able.)
    """, "5/5")
    private val prankster = Cards.invent("Cindertail Prankster", "{2}{R}", "Creature — Devil", """
        During your turn, this creature has first strike.
        Whenever another creature dies, this creature deals 1 damage to target player or planeswalker.
    """, "3/2")
    private val bailiff = Cards.invent("Toll-House Bailiff", "{1}{W}", "Creature — Human Advisor", """
        When this creature enters, choose one —
        • Tax — Until your next turn, spells your opponents cast cost {1} more to cast.
        • Arrest — Detain target creature an opponent controls. (Until your next turn, that creature can't attack or block and its activated abilities can't be activated.)
    """, "2/2")
    private val ruinarch = Cards.invent("Ruinarch, Last Engine", "{4}{B}{B}", "Legendary Artifact Creature — Robot Villain", """
        Menace (This creature can't be blocked except by two or more creatures.)
        When Ruinarch enters, each opponent sacrifices a creature of their choice.
        {2}{B}, Discard this card: Each opponent sacrifices a creature of their choice.
    """, "6/5")

    private val bear = Cards.invent("Mossback Cub P05", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Furrow Ox P05", "{2}{W}", "Creature — Ox", "", "2/4")
    private val wolf = Cards.invent("Thicket Wolf P05", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val elf = Cards.invent("Dewdrop Elf P05", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val sentry = Cards.invent("Gate Sentry P05", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")
    private val fiend = Cards.invent("Cellar Fiend P05", "{3}{B}", "Creature — Demon", "Indestructible", "4/4")
    private val golem = Cards.invent("Lasting Golem P05", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val twin = Cards.invent("Second Cub P05", "{1}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val slay = Cards.invent("Quick Slaying P05", "{W}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("Pocket Spark P05", "{R}", "Instant", "Pocket Spark P05 deals 1 damage to any target.")
    private val gift = Cards.invent("Shared Notes P05", "{U}", "Instant", "Target player draws two cards.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.fillLibraries(vararg players: ScenarioPlayer) = players.forEach { it.library(*lands("Forest", 8)) }

    /** Passes until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    // ---- The target and every permanent with its name, returned

    // CR 201.2a, 400.3, 115.10: every permanent with the name, whoever controls it, to its owner's hand; only one of them is a target
    @Test
    fun denialReturnsEveryCopyToItsOwner() = scenario(players = 3) {
        alice.battlefield("Island", "Island", bear, ox)
        alice.hand(denial)
        bob.battlefield(bear, ox)
        carol.battlefield(bear, bear)
        alice.casts(denial, target = bear)
        playOut()
        expect {
            alice.hand.names shouldBe listOf(bear)
            bob.hand.names shouldBe listOf(bear)
            carol.hand.names shouldBe listOf(bear, bear)
            alice.battlefield has ox
            bob.battlefield has ox
        }
    }

    // CR 400.3, 110.2: a stolen one goes to its owner's hand, not its controller's
    @Test
    fun denialReturnsAStolenOneToItsOwner() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(denial)
        carol.battlefield(bear)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(bear))
        alice.casts(denial, target = bear)
        playOut()
        expect {
            carol.hand.names shouldBe listOf(bear)
            bob.hand.isEmpty()
        }
    }

    // CR 111.7, 707.2: a token copy has the name too, and ceases to exist in the hand
    @Test
    fun denialReturnsATokenCopyToo() = scenario {
        alice.battlefield(*lands("Island", 4), bear)
        alice.hand(twin, denial)
        alice.casts(twin, target = bear)
        playOut()
        expect { alice.battlefield.size shouldBe 6 }
        alice.casts(denial, target = bear)
        playOut()
        expect {
            alice.hand.names shouldBe listOf(bear)
            alice.battlefield.size shouldBe 4
        }
    }

    // CR 708.2a, 201.2a: a face-down permanent has no name, so nothing has the same name as it
    @Test
    fun denialTakesAFaceDownTargetAlone() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(denial)
        bob.battlefield(bear, bear, faceDown = true)
        alice.casts(denial, target = bear)
        playOut()
        expect {
            bob.hand.names shouldBe listOf(bear)
            bob.battlefield.names shouldBe listOf(bear)
        }
    }

    // CR 608.2b: with its only target gone it doesn't resolve, and the other copies stay
    @Test
    fun denialDoesNothingWithoutItsTarget() = scenario {
        alice.battlefield("Island", "Island", "Plains")
        alice.hand(denial, slay)
        bob.battlefield(bear, bear)
        alice.casts(denial, target = bear, paying = listOf("Island", "Island#1"))
        alice.casts(slay, target = bear)
        playOut()
        expect {
            bob.hand.isEmpty()
            bob.graveyard.names shouldBe listOf(bear)
            bob.battlefield.names shouldBe listOf(bear)
        }
    }

    // ---- Psychic Defense

    // CR 603.6a, 701.26a: every creature you don't control, each player's, those there as it resolves
    @Test
    fun adeptTapsEveryoneElsesCreatures() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5), bear)
        alice.hand(adept)
        bob.battlefield(ox)
        bob.hand(elf)
        carol.battlefield(wolf)
        advanceTo(TurnStep.BeginningOfCombat)
        untilPriority(alice)
        alice.casts(adept)
        playOut()
        expect {
            ox.tapped shouldBe true
            wolf.tapped shouldBe true
            bear.tapped shouldBe false
            adept.tapped shouldBe false
        }
        move(elf, Zone.Battlefield)
        expect { elf.tapped shouldBe false }
    }

    // CR 506.4: a tapped attacker stays in combat and deals its damage
    @Test
    fun adeptDoesNotStopCreaturesAlreadyAttacking() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5))
        alice.hand(adept)
        bob.battlefield(sentry)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(sentry)
        expect { sentry.tapped shouldBe false }
        untilPriority(alice)
        alice.casts(adept)
        playOut()
        expect { sentry.tapped shouldBe true }
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 18 }
    }

    // ---- Rites of Banishment

    /** Bob attacks with [attackers]; Alice flashes the Paragon in and its trigger targets [chosen]. */
    private fun Scenario.banish(chosen: String, vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(*attackers)
        untilPriority(alice)
        alice.casts(paragon)
        playOut()
        if (attackers.size > 1) {
            assertEquals(attackers.map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
            playOut(chosen)
        }
    }

    // CR 115.1, 508.1k: an attacking creature only; a non-Demon is destroyed
    @Test
    fun paragonDestroysAnAttacker() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5))
        alice.hand(paragon)
        bob.battlefield(bear, fiend, ox)
        banish(bear, bear, fiend)
        expect {
            bob.graveyard.names shouldBe listOf(bear)
            bob.battlefield has fiend
            bob.exile.isEmpty()
        }
    }

    // CR 608.2c, 702.12b: a Demon is exiled, which indestructible doesn't stop
    @Test
    fun paragonExilesAnIndestructibleDemon() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5))
        alice.hand(paragon)
        bob.battlefield(bear, fiend)
        banish(fiend, bear, fiend)
        expect {
            bob.exile.names shouldBe listOf(fiend)
            bob.battlefield has bear
        }
    }

    // CR 702.12b: an indestructible creature that isn't a Demon stays
    @Test
    fun paragonDoesNotDestroyAnIndestructibleNonDemon() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5))
        alice.hand(paragon)
        bob.battlefield(golem)
        banish(golem, golem)
        expect { bob.battlefield has golem }
    }

    // CR 608.2h, 613.1d: a creature that is a Demon now is exiled, whatever its card says
    @Test
    fun paragonExilesACreatureMadeADemon() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Plains", 5))
        alice.hand(paragon)
        bob.battlefield(bear)
        effect(bob, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Demon")))), on = listOf(bear))
        banish(bear, bear)
        expect { bob.exile.names shouldBe listOf(bear) }
    }

    // ---- A roll for the whole team

    private fun marchRolls(result: Int, power: Int, counters: Int) = scenario {
        alice.battlefield(*lands("Forest", 5), bear, ox)
        alice.hand(march)
        bob.battlefield(wolf)
        random(Answer.DieRolls(listOf(result)))
        alice.casts(march)
        playOut()
        expect {
            bear.power shouldBe power
            bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe counters
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe counters
            bear hasKeyword Keyword.Vigilance.kind
            ox hasKeyword Keyword.Trample.kind
            wolf.power shouldBe 2
            wolf lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 706.3a: the one result rolled
    @Test
    fun marchPumpsOnNineOrLess() = marchRolls(9, power = 4, counters = 0)

    // CR 706.3a, 122.1a
    @Test
    fun marchPutsTwoCountersOnTen() = marchRolls(10, power = 4, counters = 2)

    // CR 706.3a, 122.1a
    @Test
    fun marchPutsFourCountersOnTwenty() = marchRolls(20, power = 6, counters = 4)

    // ---- Choose an opponent, draw the difference

    /** Alice holds one card once the Riddler is cast, Bob five, Carol two; its trigger waits for its choice. */
    private fun riddlerAsks(block: Scenario.() -> Unit) = scenario(players = 3) {
        fillLibraries(alice, bob, carol)
        alice.battlefield(*lands("Island", 7))
        alice.hand(riddler, bear)
        bob.hand(*lands("Plains", 5))
        carol.hand("Plains", "Plains")
        alice.casts(riddler)
        playOut()
        block()
    }

    // CR 608.2d: any opponent may be chosen, not only one with more cards
    @Test
    fun riddlerDrawsTheDifferenceToTheChosenOpponent() = riddlerAsks {
        assertEquals(listOf(bob.id, carol.id), decision<Decision.ChoosePlayer>().options)
        answer(Answer.Player(bob.id))
        expect { alice.hand.size shouldBe 5 }
    }

    // CR 608.2h: one more card than hers, one card
    @Test
    fun riddlerDrawsOneForCarol() = riddlerAsks {
        answer(Answer.Player(carol.id))
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 608.2c: an opponent with no more cards than you: no draw
    @Test
    fun riddlerDrawsNothingWhenTheOpponentHasNoMore() = scenario(players = 3) {
        fillLibraries(alice, bob, carol)
        alice.battlefield(*lands("Island", 7))
        alice.hand(riddler, bear, ox)
        bob.hand("Plains")
        carol.hand(*lands("Plains", 4))
        alice.casts(riddler)
        playOut()
        answer(Answer.Player(bob.id))
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 608.2h: the hands are counted as it resolves, after the responses to it; the only opponent isn't asked about
    @Test
    fun riddlerCountsTheHandsAsItResolves() = scenario {
        fillLibraries(alice, bob)
        alice.battlefield(*lands("Island", 8))
        alice.hand(riddler, gift)
        bob.hand("Plains")
        alice.casts(riddler)
        allPass()
        alice.casts(gift, target = "bob")
        playOut()
        expect {
            bob.hand.size shouldBe 3
            alice.hand.size shouldBe 3
        }
    }

    // ---- Battalion: a creature of each opponent goaded

    // CR 601.2c, 509.1b, 701.15b: one of Bob's and one of Carol's can't block; on his turn Bob's must attack, and not Alice
    @Test
    fun drillmasterGoadsACreatureOfEachOpponent() = scenario(players = 3) {
        fillLibraries(alice, bob, carol)
        alice.battlefield(drillmaster, bear, ox)
        bob.battlefield(wolf, sentry)
        carol.battlefield(elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drillmaster, bear, ox, defender = "bob")
        playOut(wolf, elf)
        assertEquals(listOf(alice.id), state.objOrThrow(card(wolf)).goadedBy)
        assertEquals(listOf(alice.id), state.objOrThrow(card(elf)).goadedBy)
        assertEquals(emptyList(), state.objOrThrow(card(sentry)).goadedBy)
        expect {
            elf hasMechanic { it is Mechanic.CantBlock }
            sentry lacksMechanic { it is Mechanic.CantBlock }
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(wolf to bear) }
        bob.blocks(sentry to ox)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        expect { wolf lacksMechanic { it is Mechanic.CantBlock } }
        assertFailsWith<IllegalArgumentException> { bob.attacks() }
        assertFailsWith<IllegalArgumentException> { bob.attacks(wolf, defender = "alice") }
        bob.attacks(wolf, defender = "carol")
    }

    // CR 115.6: up to one for each: none of Carol's
    @Test
    fun drillmasterMaySpareAnOpponent() = scenario(players = 3) {
        alice.battlefield(drillmaster, bear, ox)
        bob.battlefield(wolf)
        carol.battlefield(elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drillmaster, bear, ox, defender = "bob")
        playOut(wolf)
        assertEquals(listOf(alice.id), state.objOrThrow(card(wolf)).goadedBy)
        assertEquals(emptyList(), state.objOrThrow(card(elf)).goadedBy)
    }

    // ---- First strike on your turn; another creature dies

    // CR 611.3a: only while it is your turn
    @Test
    fun pranksterHasFirstStrikeOnYourTurnOnly() = scenario {
        fillLibraries(alice, bob)
        alice.battlefield(prankster)
        expect { prankster hasKeyword Keyword.FirstStrike.kind }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { prankster lacksKeyword Keyword.FirstStrike.kind }
    }

    // CR 603.2, 700.4: an opponent's creature dying counts; its own death doesn't
    @Test
    fun pranksterStingsWhenAnotherCreatureDies() = scenario(players = 3) {
        alice.battlefield(prankster, "Plains", "Plains")
        alice.hand(slay, slay)
        bob.battlefield(bear)
        alice.casts(slay, target = bear)
        playOut("carol")
        expect { carol.life shouldBe 19 }
        alice.casts(slay, target = prankster)
        allPass()
        assertTrue(state.stack.isEmpty() && pending == null)
    }

    // ---- Tax or arrest

    // CR 601.2f, 611.2a: each opponent's spells cost {1} more until Alice's next turn; hers don't
    @Test
    fun bailiffTaxesEachOpponentUntilYourNextTurn() = scenario(players = 3) {
        fillLibraries(alice, bob, carol)
        alice.battlefield("Plains", "Plains", "Mountain")
        alice.hand(bailiff, spark)
        bob.battlefield("Mountain")
        bob.hand(spark)
        carol.battlefield("Mountain", "Mountain")
        carol.hand(spark)
        alice.casts(bailiff, paying = listOf("Plains", "Plains#1"))
        playOut()
        modes(0)
        playOut()
        alice.casts(spark, target = "bob")
        playOut()
        expect { bob.life shouldBe 19 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertTrue(Engine.options(state, bob.id).none { it is Input.Cast }, "one land doesn't pay {R} and the {1} more")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.casts(spark, target = "alice")
        playOut()
        expect { alice.life shouldBe 19 }
        assertEquals(2, tappedOf(carol))
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        untilPriority(bob)
        bob.casts(spark, target = "alice")
        playOut()
        expect { alice.life shouldBe 18 }
    }

    // CR 611.2a, 601.2f: the tax is the resolved ability's, so it stays when the creature has gone, and two of them add up
    @Test
    fun bailiffsTaxesAddUpAndOutlastThem() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.hand(bailiff, bailiff, slay)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(spark)
        alice.casts(bailiff)
        playOut()
        modes(0)
        playOut()
        alice.casts(slay, target = bailiff)
        playOut()
        alice.casts(bailiff)
        playOut()
        modes(0)
        playOut()
        alice.passes()
        bob.casts(spark, target = "alice")
        playOut()
        expect { alice.life shouldBe 19 }
        assertEquals(3, tappedOf(bob))
    }

    // CR 701.35a: no attacking, blocking or activated abilities, mana abilities included, until the detaining player's next turn
    @Test
    fun bailiffArrestsACreature() = scenario {
        fillLibraries(alice, bob)
        alice.battlefield("Plains", "Plains")
        alice.hand(bailiff)
        bob.battlefield(elf)
        alice.casts(bailiff)
        playOut()
        modes(1)
        playOut(elf)
        expect {
            elf hasMechanic { it is Mechanic.CantAttack }
            elf hasMechanic { it is Mechanic.CantBlock }
            elf hasMechanic { it == Mechanic.CantBeActivated(manaAbilities = true) }
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { elf lacksMechanic { it is Mechanic.CantAttack } }
    }

    // CR 700.2b: a mode without a legal target can't be chosen
    @Test
    fun bailiffCannotArrestWithoutAnOpponentsCreature() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(bailiff)
        alice.casts(bailiff)
        playOut()
        assertEquals(listOf(true, false), decision<Decision.Modes>().options.map { it.available })
    }

    // ---- Each opponent sacrifices, from the battlefield or the hand

    // CR 701.21a: each opponent chooses one of their own; Alice's creatures stay
    @Test
    fun ruinarchMakesEachOpponentSacrifice() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 6), wolf)
        alice.hand(ruinarch)
        bob.battlefield(bear)
        carol.battlefield(ox, elf)
        alice.casts(ruinarch)
        playOut()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        playOut(elf)
        expect {
            bob.graveyard.names shouldBe listOf(bear)
            carol.graveyard.names shouldBe listOf(elf)
            carol.battlefield has ox
            alice.battlefield has wolf
        }
    }

    // CR 113.6, 602.2b: activated from the hand, the discard paid as a cost; it never entered, so nothing else triggers
    @Test
    fun ruinarchDiscardedMakesEachOpponentSacrifice() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(ruinarch)
        bob.battlefield(bear)
        carol.battlefield(ox, elf)
        alice.activates(ruinarch)
        expect {
            alice.graveyard has ruinarch
            bob.battlefield has bear
        }
        playOut(ox)
        expect {
            bob.graveyard.names shouldBe listOf(bear)
            carol.graveyard.names shouldBe listOf(ox)
            carol.battlefield has elf
        }
    }
}
