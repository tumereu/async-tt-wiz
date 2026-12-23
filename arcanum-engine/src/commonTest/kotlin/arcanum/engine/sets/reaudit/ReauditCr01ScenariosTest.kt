package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.GameStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 01 (push 2026-12-22), played: the turn structure and combat (CR 500–511) against the Comprehensive Rules:
 * extra turns and the turn order after them (CR 500.7), skipped turns and steps (CR 500.11, 614.10), the untap step's order and whose
 * permanents its rules are about (CR 502), Sagas without chapter abilities (CR 505.4), attacking alone (CR 506.5, 506.6), "can't attack
 * alone" with requirements (CR 508.1d), a planeswalker changing control while attacked (CR 506.4) and attackers that left combat
 * (CR 508.8). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr01ScenariosTest {
    private val stolenMoment = Cards.invent("Stolen Moment C01", "{1}{U}", "Instant", "Take an extra turn after this one.")
    private val hourglass = Cards.invent("Hourglass Gambit C01", "{3}{U}", "Sorcery", "Target player takes two extra turns after this one.")
    private val drifter = Cards.invent("Flickering Drifter C01", "{1}{U}", "Creature — Spirit", "Phasing", "2/2")
    private val fade = Cards.invent("Fade from Sight C01", "{U}", "Instant", "Target creature phases out.")
    private val muse = Cards.invent("Seedtime Muse C01", "{3}{G}{G}", "Creature — Spirit",
        "Untap all permanents you control during each other player's untap step.", "2/4")
    private val vines = Cards.invent("Binding Vines C01", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val frostOrb = Cards.invent("Frost Orb C01", "{2}", "Artifact", "Players can't untap more than one land during their untap steps.")
    private val sentinel = Cards.invent("Drowsy Sentinel C01", "{2}{W}", "Creature — Human Soldier",
        "You may choose not to untap this creature during your untap step.", "2/3")
    private val chronicle = Cards.invent("Chronicle of Tides C01", "{2}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter.)
        I — You gain 1 life.
        II — You gain 2 life.
        III — You gain 3 life.
    """)
    private val raider = Cards.invent("Lone Raider C01", "{2}{B}", "Creature — Human Rogue", "This creature can't be blocked as long as it's attacking alone.", "3/2")
    private val smite = Cards.invent("Sudden Smite C01", "{1}{B}", "Instant", "Destroy target creature.")
    private val rally = Cards.invent("Rally the Reserves C01", "{1}{W}", "Instant", "Create a 1/1 white Soldier creature token that's tapped and attacking.")
    private val ambush = Cards.invent("Sudden Ambush C01", "{2}{G}", "Instant", "Create a 3/3 green Beast creature token that's tapped and attacking.")
    private val warden = Cards.invent("Gate Warden C01", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val duelist = Cards.invent("Duel Master C01", "{3}{W}", "Legendary Creature — Human Samurai",
        "Whenever a creature you control attacks a player alone, it gains double strike until end of turn.", "2/3")
    private val wolf = Cards.invent("Pack Wolf C01", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val hound = Cards.invent("Clinging Hound C01", "{1}{R}", "Creature — Dog", """
        This creature attacks each combat if able.
        This creature can't attack alone.
    """, "3/3")
    private val compulsion = Cards.invent("Warlord's Compulsion C01", "{2}{R}", "Enchantment", "Creatures your opponents control attack each combat if able.")
    private val stillness = Cards.invent("Frozen Hours C01", "{1}{U}", "Enchantment", "Skip your untap step.")
    private val hush = Cards.invent("Hushed Mornings C01", "{1}{W}", "Enchantment", "Skip your upkeep step.")
    private val chanter = Cards.invent("Dawn Chanter C01", "{1}{W}", "Creature — Human Cleric", "At the beginning of your upkeep, you gain 1 life.", "1/1")
    private val howler = Cards.invent("Dusk Howler C01", "{2}{R}", "Creature — Wolf",
        "Whenever day becomes night or night becomes day, this creature deals 1 damage to each opponent.", "2/2")
    private val seize = Cards.invent("Seize the Banner C01", "{1}{R}", "Instant", "Gain control of target permanent until end of turn. Untap it.")
    private val brute = Cards.invent("Hill Brute C01", "{3}{R}", "Creature — Giant", "", "4/4")
    private val pw = "Ignia, Acolyte of Embers"

    private fun Scenario.libraries(count: Int = 8) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.activeAt(turns: IntRange) = turns.map { n -> advanceTo(TurnStep.Upkeep, turn = n); state.turn.active }
    private fun Scenario.tapped(name: String, owner: ScenarioPlayer) = cards(name, owner = owner, zone = Zone.Battlefield).map { it.tapped }
    private fun Scenario.phasedOut(name: String) = state.objOrThrow(card(name)).phasedOut

    // CR 500.7: an extra turn Alice takes during Bob's turn comes directly after it, and the turn order then goes on from Bob's turn: her
    // own next turn still comes, then Bob's
    @Test
    fun anExtraTurnTakenInAnotherPlayersTurnLeavesTheTurnOrderAfterIt() = scenario {
        libraries()
        alice.battlefield("Island", "Island")
        alice.hand(stolenMoment)
        turn(2, active = bob, step = TurnStep.End, priority = alice)
        alice.casts(stolenMoment)
        playOut()
        assertEquals(listOf(alice.id), state.turn.extraTurns)
        assertEquals(listOf(alice.id, alice.id, bob.id), activeAt(3..5))
    }

    // CR 500.7: the two extra turns Alice gives Bob come directly after her turn; then the turn order goes on from her turn: Bob's own
    // turn, then Carol's
    @Test
    fun twoExtraTurnsForAnotherPlayerThenTheOrderGoesOnFromTheTurnTheyFollow() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(hourglass)
        alice.casts(hourglass, target = "bob")
        playOut()
        assertEquals(listOf(bob.id, bob.id, bob.id, carol.id, alice.id), activeAt(2..6))
    }

    // CR 614.10, 614.10a: a skip of Bob's next turn replaces the first turn he would take, the extra turn queued after Alice's: his own
    // turn comes next, the extra turn never begins, and the skip is used up
    @Test
    fun skippingTheNextTurnSkipsAQueuedExtraTurn() = scenario {
        libraries()
        state._turn = state.turn.copy(extraTurns = listOf(bob.id), skippedTurns = listOf(bob.id))
        assertEquals(listOf(bob.id, alice.id, bob.id), activeAt(2..4))
        assertEquals(0, state.ledgers[bob.id]?.get(Evaluator.EXTRA_TURN_BEGUN) ?: 0)
        assertEquals(emptyList(), state.turn.skippedTurns)
    }

    // CR 502.1, 702.26a: Bob's creature that Alice controls phases out under her control during Bob's turn; it phases in during her untap
    // step, not during the untap step of Bob (whom it entered under), and she still controls it
    @Test
    fun aPermanentPhasesInDuringTheUntapStepOfThePlayerItPhasedOutUnder() = scenario {
        libraries()
        bob.battlefield(wolf)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(wolf), duration = Duration.Indefinitely)
        alice.battlefield("Island")
        alice.hand(fade)
        turn(2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.casts(fade, target = wolf)
        playOut()
        assertTrue(phasedOut(wolf))
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertFalse(phasedOut(wolf), "it phased out under Alice's control")
        expect { wolf.controller shouldBe alice.id }
    }

    // CR 502.1, 702.26a: Bob's creature with phasing under Alice's control phases out in her untap step, and phases in only in her next one,
    // not in Bob's or Carol's
    @Test
    fun aStolenCreatureWithPhasingPhasesInOnlyInItsControllersUntapStep() = scenario(players = 3) {
        libraries()
        bob.battlefield(drifter)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(drifter), duration = Duration.Indefinitely)
        turn(1, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertTrue(phasedOut(drifter), "it phased out in Alice's untap step")
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(phasedOut(drifter), "not in Bob's untap step")
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertFalse(phasedOut(drifter), "in Alice's next untap step")
        expect { drifter.controller shouldBe alice.id }
    }

    // CR 502.3: in Bob's untap step, Alice's permanents untap through "untap all permanents you control during each other player's untap
    // step": "doesn't untap during its controller's untap step" and "you may choose not to untap this creature during your untap step"
    // are about Alice's own untap step, and "players can't untap more than one land during their untap steps" limits only Bob's lands, of
    // which Bob chooses one
    @Test
    fun anotherPlayersPermanentsUntappingInThisUntapStepAreFreeOfItsChoicesAndLimits() = scenario(players = 3) {
        libraries()
        alice.battlefield(muse)
        alice.battlefield("Forest", "Forest", sentinel, warden, tapped = true)
        alice.battlefield(vines)
        attach(vines, warden)
        bob.battlefield(frostOrb)
        bob.battlefield("Island", "Island", tapped = true)
        advanceTo(TurnStep.Untap, turn = 2)
        val limit = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, limit.player)
        assertEquals(cards("Island", owner = bob, zone = Zone.Battlefield).map { it.id }.toSet(), limit.options.toSet())
        bob.chooses("Island")
        assertEquals(listOf(false, false), tapped("Forest", alice))
        assertEquals(listOf(false), tapped(sentinel, alice))
        assertEquals(listOf(false), tapped(warden, alice))
        assertEquals(listOf(false, true), tapped("Island", bob).sorted())
    }

    // CR 505.4, 715.3c: a Saga that has lost its chapter abilities gets no lore counter as the precombat main phase begins; once it has them
    // again it goes on from its next chapter
    @Test
    fun aSagaWithoutChapterAbilitiesGetsNoLoreCounter() = scenario {
        libraries()
        alice.battlefield(chronicle, counters = listOf(CounterKind.Lore to 1))
        turn(1, step = TurnStep.Upkeep)
        effect(bob, Mechanic.LoseAbilities(), on = listOf(chronicle))
        advanceTo(TurnStep.PrecombatMain)
        expect { chronicle.counters(CounterKind.Lore) shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        playOut()
        expect {
            chronicle.counters(CounterKind.Lore) shouldBe 2
            alice.life shouldBe 22
        }
    }

    // CR 506.5: a creature is attacking alone when no other creature is attacking, whatever was declared: with its fellow attacker destroyed
    // before blocks, "can't be blocked as long as it's attacking alone" applies, and Bob has no block to declare
    @Test
    fun aCreatureLeftAttackingAloneIsAttackingAlone() = scenario {
        alice.battlefield(raider, "Thicketwood Elves")
        bob.battlefield(warden, "Swamp", "Swamp")
        bob.hand(smite)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider, "Thicketwood Elves")
        alice.passes()
        bob.casts(smite, target = "Thicketwood Elves")
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertTrue(Engine.options(state, bob.id).none { it is Input.DeclareBlockers && it.blocks.isNotEmpty() })
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }

    // CR 506.5: declared alone, it isn't attacking alone once a token is put onto the battlefield attacking: it can be blocked
    @Test
    fun aCreatureDeclaredAloneIsntAttackingAloneWithATokenAttackingToo() = scenario {
        alice.battlefield(raider, "Plains", "Plains")
        alice.hand(rally)
        bob.battlefield(warden)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        alice.casts(rally)
        playOut()
        assertEquals(2, state.combat!!.attackers.size)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(warden to raider)
        assertTrue(state.combat!!.attackers.first { it.id == card(raider) }.blocked)
    }

    // CR 506.6: with three players, one creature attacking Bob and another attacking Carol each attacks a player alone: both trigger
    @Test
    fun eachCreatureAttacksItsPlayerAlone() = scenario(players = 3) {
        alice.battlefield(duelist, wolf, warden)
        advanceTo(TurnStep.DeclareAttackers)
        perform(arcanum.engine.input.Input.DeclareAttackers(alice.id, listOf(
            arcanum.engine.input.Attack(card(wolf), arcanum.engine.state.TargetRef.Player(bob.id)),
            arcanum.engine.input.Attack(card(warden), arcanum.engine.state.TargetRef.Player(carol.id)),
        )))
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 16
        }
    }

    // CR 506.6: two creatures attacking the same player don't attack that player alone
    @Test
    fun twoCreaturesAttackingOnePlayerDontAttackItAlone() = scenario(players = 3) {
        alice.battlefield(duelist, wolf, warden)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wolf, warden, defender = "bob")
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 16 }
    }

    // CR 508.1c, 508.1d: a creature that must attack but can't attack alone must attack with company: with a creature free to join it,
    // declaring no attackers obeys fewer requirements than can be obeyed
    @Test
    fun aCreatureThatCantAttackAloneMustAttackWithCompany() = scenario {
        alice.battlefield(hound, wolf)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        alice.attacks(hound, wolf)
        assertEquals(2, state.combat!!.attackers.size)
    }

    // CR 508.1c, 508.1d: both must attack, one of them can't attack alone (first on the battlefield): the most requirements are obeyed by
    // both attacking, so the other alone is refused
    @Test
    fun theMostRequirementsCountAttackersThatMendCantAttackAlone() = scenario {
        bob.battlefield(compulsion)
        alice.battlefield(hound, wolf)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(wolf) }
        alice.attacks(hound, wolf)
        assertEquals(2, state.combat!!.attackers.size)
    }

    // CR 500.11, 614.10, 702.26m: "Skip your untap step.": in his turn Bob's permanents don't untap and his permanent with phasing doesn't
    // phase out
    @Test
    fun skippingTheUntapStepSkipsUntappingAndPhasing() = scenario {
        libraries()
        bob.battlefield(stillness, drifter)
        bob.battlefield("Island", tapped = true)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { "Island".tapped shouldBe true }
        assertFalse(phasedOut(drifter))
    }

    // CR 500.10, 500.11, 614.10: "Skip your upkeep step." skips an additional upkeep step too: its "at the beginning of your upkeep"
    // abilities don't trigger
    @Test
    fun skippingTheUpkeepStepSkipsAdditionalUpkeepSteps() = scenario {
        alice.battlefield(hush, chanter)
        state._turn = state.turn.withExtraPhases(listOf(TurnStep.Upkeep))
        advanceTo(TurnStep.BeginningOfCombat)
        playOut()
        expect { alice.life shouldBe 20 }
    }

    // CR 502.1, 502.2, 732.2: in the untap step phasing comes before the day/night check: Bob's creature that phased out under him phases
    // in, then it becomes night (Alice cast no spells), and its "whenever day becomes night" ability triggers
    @Test
    fun dayBecomesNightAfterPhasingInTheUntapStep() = scenario(players = 3) {
        libraries()
        bob.battlefield(howler, "Island")
        bob.hand(fade)
        change(Change.GameStatusChanged(null, GameStatus.DayNight(night = false)))
        alice.passes()
        bob.casts(fade, target = howler)
        playOut()
        assertTrue(phasedOut(howler))
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut()
        assertEquals(Evaluator.NIGHT, arcanum.engine.turn.DayNight.of(state))
        expect {
            alice.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 506.4, 506.4c, 802.2a: Alice gains control of the planeswalker her creature attacks: it is removed from combat, so the unblocked
    // attacker deals no combat damage, and Alice doesn't become a defending player
    @Test
    fun anAttackedPlaneswalkerChangingControlIsRemovedFromCombat() = scenario {
        alice.battlefield(brute, warden, "Mountain", "Mountain")
        alice.hand(seize)
        bob.battlefield(pw, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = pw)
        alice.casts(seize, target = pw)
        playOut()
        expect { pw.controller shouldBe alice.id }
        assertTrue(state.combat!!.attackers.single().targetRemoved)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            pw.counters(CounterKind.Loyalty) shouldBe 4
            bob.life shouldBe 20
        }
    }

    // CR 508.8: the declare blockers and combat damage steps happen when a creature was declared as an attacker, even though it has since
    // left combat: a token put onto the battlefield attacking in the declare blockers step deals its combat damage
    @Test
    fun theCombatStepsHappenAfterTheDeclaredAttackerLeft() = scenario {
        alice.battlefield("Thicketwood Elves", "Forest", "Forest", "Forest")
        alice.hand(ambush)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(smite)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Thicketwood Elves")
        alice.passes()
        bob.casts(smite, target = "Thicketwood Elves")
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        alice.casts(ambush)
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }
}
