package arcanum.engine.sets.reaudit2

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.eoe.EoeExtras
import arcanum.engine.sets.eoe.EoeSet
import arcanum.engine.sets.eoe.resolveAll
import arcanum.engine.sets.eoe.warpWay
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.GameStatus
import arcanum.engine.state.TargetRef
import arcanum.engine.turn.DayNight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 36, played: daybound and nightbound permanents transform as it becomes night or day (CR 702.145b, e), which
 * is no state-based action in the cleanup step (CR 514.3a), foretold cards are revealed as their owner leaves or the game ends (CR 702.143f), a warped card is
 * its owner's to cast (CR 702.185a), and a creature that left stations as it last would have (CR 702.184c). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes36ScenariosTest {
    private val caller = Cards.inventFaces("Transform",
        face("Packmoon Caller C36", "{1}{R}{G}", "Creature — Human Werewolf",
            "At the beginning of your upkeep, if you control three or more Wolves and/or Werewolves, it becomes night. Then transform any number of Human Werewolves you control.\nDaybound",
            "3/3", null, null),
        face("Packmoon Ravager C36", null, "Creature — Werewolf", "Nightbound", "5/5", null, "R"))
    private val lout = Cards.inventFaces("Transform",
        face("Barley Lout C36", "{1}{G}", "Creature — Human Werewolf", "Daybound", "1/1", null, null),
        face("Barley Howler C36", null, "Creature — Werewolf", "Nightbound", "4/4", null, "G"))
    private val curse = Cards.inventFaces("Transform",
        face("Curse of Marshworms C36", "{2}{B}", "Enchantment — Aura Curse",
            "Enchant player\nAs this permanent transforms into Curse of Marshworms C36, attach it to a player.\nDaybound", null, null, null),
        face("Marshworm Lurker C36", null, "Creature — Leech Horror", "Nightbound", "4/4", null, "B"))
    private val wolf = Cards.invent("Lean Wolf C36", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val giant = Cards.invent("Slatehide Giant C36", "{4}{R}", "Creature — Giant", "", "3/6")
    private val calm = Cards.invent("Still Calm C36", "{W}", "Instant", "You gain 1 life.")
    private val dusk = Cards.invent("Biting Dusk C36", "{G}", "Instant",
        "It becomes night. Target creature you control deals damage equal to its power to target creature you don't control.")
    private val dawn = Cards.invent("Sudden Dawn C36", "{W}", "Instant", "It becomes day.")
    private val numb = Cards.invent("Numbing Tide C36", "{U}", "Instant", "Target creature loses all abilities until end of turn.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Island" }) }

    private fun Scenario.night() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = true)))

    private fun Scenario.day() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = false)))

    private fun Scenario.face(name: String) = state.objOrThrow(card(name)).face

    // ---- 1. Transforming as it becomes night or day (CR 702.145b, e)

    // CR 502.2, 702.145e: night becomes day in the untap step and the Ravager is the Caller again before the upkeep begins: its ability triggers
    @Test
    fun asDayComesInTheUntapStepTheFrontFacesUpkeepAbilityTriggers() = scenario {
        libraries()
        alice.battlefield(caller, wolf, lout)
        bob.battlefield("Plains", "Plains")
        bob.hand(calm, calm)
        night()
        settle()
        assertEquals(1, face(caller))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        repeat(2) { bob.casts(calm); playOut() }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(Evaluator.DAY, DayNight.of(state))
        assertEquals(0 to 0, face(caller) to face(lout))
        assertEquals(1, state.stack.size)
        resolveAll()
        if (pending is Decision.ChooseObjects) answer(Answer.Objects(emptyList()))
        assertEquals(Evaluator.NIGHT, DayNight.of(state))
        assertEquals(1 to 1, face(caller) to face(lout))
    }

    // CR 502.2, 702.145b: day becomes night in the untap step: the front face's upkeep ability is gone before the upkeep begins
    @Test
    fun asNightComesInTheUntapStepTheFrontFacesUpkeepAbilityDoesntTrigger() = scenario {
        libraries()
        alice.battlefield(caller, wolf, lout, "Plains")
        alice.hand(calm)
        day()
        settle()
        alice.casts(calm)
        playOut()
        advanceTo(TurnStep.End, turn = 2)
        assertEquals(Evaluator.DAY, DayNight.of(state))
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(Evaluator.NIGHT, DayNight.of(state))
        assertEquals(1, face(caller))
        assertTrue(state.stack.isEmpty())
    }

    // CR 608.2c, 702.145b: the spell's next instruction finds the back face: 4 damage, not 1
    @Test
    fun itTransformsBeforeTheNextInstruction() = scenario {
        libraries()
        alice.battlefield(lout)
        bob.battlefield(giant)
        alice.hand(dusk)
        day()
        settle()
        alice.castsWithoutCosts(dusk, targets = listOf(lout, giant))
        playOut()
        assertEquals(1, face(lout))
        assertEquals(4, state.objOrThrow(card(giant)).damage)
    }

    // CR 701.27i, 502.2: what a permanent does as it transforms in the untap step is asked there, and the step goes on
    @Test
    fun aCurseTransformingInTheUntapStepAsksWhomToEnchant() = scenario(players = 3) {
        libraries()
        alice.battlefield(curse, lout)
        carol.battlefield("Forest", tapped = true)
        bob.battlefield("Plains", "Plains")
        bob.hand(calm, calm)
        night()
        settle()
        // Bob casts two spells in his turn (Carol's untap step makes it day), Alice's Curse asks in it
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        repeat(2) { bob.casts(calm); playOut() }
        while (pending == null) passPriority()
        assertEquals(TurnStep.Untap to 3, state.turn.step to state.turn.number)
        assertEquals(alice.id, decision<Decision.ChoosePlayer>().player)
        answer(Answer.Player(bob.id))
        assertEquals(TurnStep.Upkeep, state.turn.step)
        assertEquals(TargetRef.Player(bob.id), state.objOrThrow(card(curse)).attachedTo)
        assertEquals(0 to 0, face(curse) to face(lout))
        expect { "Forest".tapped shouldBe false }
    }

    // ---- 2. Transforming in the cleanup step is no state-based action (CR 514.3a, 702.145f)

    /** Alice's [name], back face up at night, loses its abilities for the turn, then it becomes day; the turn's steps to its end, with nobody getting
     * priority in the cleanup step. */
    private fun Scenario.transformsInCleanup(name: String) {
        libraries()
        alice.battlefield(name, "Island", "Plains")
        alice.hand(numb, dawn)
        night()
        settle()
        alice.casts(numb, target = name)
        playOut()
        alice.casts(dawn)
        playOut()
        assertEquals(1, face(name))
        while (state.turn.number == 1 && pending == null) {
            assertNotEquals(TurnStep.Cleanup, state.turn.step, "priority in the cleanup step")
            if (state.priority.holder == null) declareNone() else passPriority()
        }
    }

    @Test
    fun transformingInTheCleanupStepGivesNobodyPriority() = scenario(players = 3) {
        transformsInCleanup(lout)
        assertEquals(0, face(lout))
        assertEquals(bob.id, state.turn.active)
    }

    // the same when it asks something as it transforms
    @Test
    fun aChoiceAsItTransformsInTheCleanupStepGivesNobodyPriority() = scenario(players = 3) {
        transformsInCleanup(curse)
        assertEquals(TurnStep.Cleanup, state.turn.step)
        decision<Decision.ChoosePlayer>()
        answer(Answer.Player(carol.id))
        assertEquals(TargetRef.Player(carol.id), state.objOrThrow(card(curse)).attachedTo)
        assertEquals(2 to TurnStep.Upkeep, state.turn.number to state.turn.step)
    }

    // ---- 3. Foretold cards are revealed (CR 702.143f)

    private val tidings = Cards.invent("Buried Tidings C36", "{3}{U}{U}", "Instant", "Draw three cards.\nForetell {1}{U}")

    private fun Scenario.revealed() = applied.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Revealed>()

    private fun Scenario.aliceForetells() {
        libraries()
        alice.battlefield("Island", "Island")
        alice.hand(tidings)
        alice.takesSpecialAction(tidings, "foretell")
        assertTrue(revealed().isEmpty())
    }

    @Test
    fun aLeavingPlayersForetoldCardsAreRevealed() = scenario(players = 3) {
        aliceForetells()
        val foretold = card(tidings)
        perform(Input.Concede(alice.id))
        assertEquals(listOf(GameEvent.Revealed(alice.id, listOf(foretold))), revealed())
    }

    @Test
    fun foretoldCardsAreRevealedAsTheGameEnds() = scenario {
        aliceForetells()
        val foretold = card(tidings)
        perform(Input.Concede(bob.id))
        assertEquals(listOf(GameEvent.Revealed(alice.id, listOf(foretold))), revealed())
    }

    // ---- 4. Warp (CR 702.185a)

    private val drifter = Cards.invent("Starlane Drifter C36", "{1}{R}", "Creature — Human Pilot", "Warp {R}", "3/2")
    private val heist = Cards.invent("Spell Heist C36", "{4}{U}{U}", "Instant", "Gain control of target spell.")

    private fun Scenario.castable(player: ScenarioPlayer) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(drifter) }

    // its owner may cast the exiled card, not the player who controlled the spell as it resolved
    @Test
    fun aWarpedCardIsItsOwnersToCast() = scenario(players = 3) {
        libraries()
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield("Mountain", "Mountain")
        alice.hand(drifter)
        bob.hand(heist)
        alice.casts(drifter, way = warpWay(drifter))
        bob.castsWithoutCosts(heist, target = drifter)
        resolveAll()
        expect { drifter.controller shouldBe bob.id }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { drifter.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(false, castable(bob))
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(true, castable(alice))
    }

    private val mimic = Cards.invent("Mirrorwarp Mimic C36", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of a creature on the battlefield.\nWarp {1}{U}", "0/0")

    // CR 608.3g: entering as a copy it is exiled too (already worked)
    @Test
    fun aWarpedCreatureEnteringAsACopyIsExiled() = scenario {
        libraries()
        alice.battlefield("Island", "Island")
        bob.battlefield(giant)
        alice.hand(mimic)
        val mine = card(mimic)
        alice.casts(mimic, way = warpWay(mimic))
        playOut(giant)
        val copy = state.battlefield.map { state.objOrThrow(it) }.single { it.owner == alice.id && it.definition.faces.first().name == mimic }
        assertNotEquals(mine, copy.id)
        assertEquals(3, view()[copy.id]?.characteristics?.power)
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.exile has mimic }
    }

    // ---- 5. Stationing with a creature that has left (CR 702.184c, 608.2h)

    private val slay = Cards.invent("Clean Slaying C36", "{1}{B}", "Instant", "Destroy target creature.")

    /** The charge counters Alice's Spacecraft gets from the 0/4 Wall she tapped, [slain] destroyed by Bob in response. */
    private fun stationed(vararg slain: String): Int {
        var counters = -1
        scenario(players = 3) {
            alice.battlefield(EoeExtras.shuttle, EoeExtras.wall, EoeSet.loomworkSentinel)
            bob.hand(*Array(slain.size) { slay })
            alice.activates(EoeExtras.shuttle, choosing = listOf(EoeExtras.wall))
            slain.forEach { bob.castsWithoutCosts(slay, target = it); allPass() }
            resolveAll()
            counters = state.objOrThrow(card(EoeExtras.shuttle)).counters(EoeExtras.charge)
        }
        return counters
    }

    @Test
    fun aCreatureThatLeftStationsWithItsToughness() = assertEquals(4, stationed(EoeExtras.wall))

    // the rule gone before the Wall: its power, 0; gone after it: the Wall last existed under the rule
    @Test
    fun whetherTheRuleAppliedIsWhatItLastWas() =
        assertEquals(0 to 4, stationed(EoeSet.loomworkSentinel, EoeExtras.wall) to stationed(EoeExtras.wall, EoeSet.loomworkSentinel))
}
