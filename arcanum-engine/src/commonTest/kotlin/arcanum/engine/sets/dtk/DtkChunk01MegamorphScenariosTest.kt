package arcanum.engine.sets.dtk

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.tdm.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK chunk 01: megamorph (CR 702.37b) and the abilities that go with it: a card coming back face up or face down, a creature that turns itself
 * face down by leaving and returning, blocks restricted by comparing powers. */
class DtkChunk01MegamorphScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val reminder = "(You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its megamorph cost and put a +1/+1 counter on it.)"
    private val hunter = Cards.invent("Fogscale Hunter", "{1}{G}{G}", "Creature — Dinosaur Beast", """
        Deathtouch
        Whenever a permanent you control is turned face up, you may return this card from your graveyard to the battlefield face up or face down.
        Megamorph {4}{G} $reminder
    """.trimIndent(), "3/3")
    private val shifter = Cards.invent("Tidebreak Shifter", "{U}{U}{U}", "Creature — Elemental", """
        {U}: Exile this creature, then return it to the battlefield face down under its owner's control.
        {1}: This creature gets +1/-1 or -1/+1 until end of turn.
        Megamorph {4}{U} $reminder
    """.trimIndent(), "3/3")
    private val assassin = Cards.invent("Coilfang Assassin", "{1}{B}", "Creature — Human Assassin", """
        Creatures with power greater than this creature's power can't block it.
        Megamorph {2}{B} $reminder
        When this creature is turned face up, destroy target creature with power 3 or less an opponent controls.
    """.trimIndent(), "2/1")
    private val dragon = Cards.invent("Mirewing Dragon", "{5}{B}", "Creature — Dragon", """
        Flying, deathtouch
        Megamorph {5}{B}{B} $reminder
        When this creature is turned face up, put a +1/+1 counter on each other Dragon creature you control.
    """.trimIndent(), "3/3")
    private val warden = Cards.invent("Trail Warden", "{1}{G}", "Creature — Human Warrior", """
        Creatures with power less than this creature's power can't block it.
        Megamorph {1}{G} $reminder
        When this creature is turned face up, return target card from your graveyard to your hand.
    """.trimIndent(), "2/1")
    private val newt = Cards.invent("Sewer Newt", "{U}", "Creature — Salamander", """
        This creature can't be blocked.
        Megamorph {U} $reminder
    """.trimIndent(), "1/1")
    private val unveil = Cards.invent("Unveil the Hidden", "{R}", "Instant", "Turn target face-down creature face up.")

    /** [player] turns [name] face up for its megamorph cost (CR 702.37e, 116.2b). */
    private fun Scenario.turnUp(name: String, player: ScenarioPlayer = alice) {
        val id = card(name)
        perform(Engine.options(state, player.id).filterIsInstance<Input.Activate>().single { it.source == id })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    private fun Scenario.faceDown(name: String): Boolean = state.objOrThrow(card(name)).faceDown
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 702.37b, c, 708.2a: cast for {3} it is a 2/2 with nothing else; turned up for its megamorph cost it gets a +1/+1 counter as it turns, before
    // any player could respond. Its trigger counts only other Dragons its controller has: a face-down one has no subtypes (CR 708.2a)
    @Test
    fun dragonCastFaceDownTurnsUpWithACounterAndGivesOthersTheirs() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 10))
        alice.battlefield(Plain.dragon, Plain.bear)
        alice.battlefield(hunter, faceDown = true)
        carol.battlefield(Plain.whiteDragon)
        alice.hand(dragon)
        alice.casts(dragon, way = alternativeOf(dragon, Keyword.Morph))
        allPass()
        assertTrue(faceDown(dragon))
        expect {
            dragon.power shouldBe 2
            dragon.toughness shouldBe 2
            dragon lacksKeyword Keyword.Flying.kind
        }
        turnUp(dragon)
        expect {
            dragon.counters(p1p1) shouldBe 1
            dragon.power shouldBe 4
            dragon hasKeyword Keyword.Flying.kind
        }
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            dragon.counters(p1p1) shouldBe 1
            Plain.dragon.counters(p1p1) shouldBe 1
            Plain.bear.counters(p1p1) shouldBe 0
            hunter.counters(p1p1) shouldBe 0
            Plain.whiteDragon.counters(p1p1) shouldBe 0
        }
    }

    // CR 702.37b: the counter only if its megamorph cost was paid to turn it up, not when a spell turns it up; the trigger is the same (CR 708.8)
    @Test
    fun turnedUpByASpellItGetsNoCounter() = scenario {
        alice.battlefield("Mountain", Plain.dragon)
        alice.battlefield(dragon, faceDown = true)
        alice.hand(unveil)
        alice.casts(unveil, target = dragon)
        resolveAll()
        assertFalse(faceDown(dragon))
        expect {
            dragon.counters(p1p1) shouldBe 0
            dragon.power shouldBe 3
            Plain.dragon.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.2, 113.6: from the graveyard, when a permanent its owner controls is turned up; face up it is the 3/3, without a counter
    @Test
    fun hunterReturnsFaceUp() = scenario {
        alice.battlefield("Island")
        alice.battlefield(newt, faceDown = true)
        alice.graveyard(hunter)
        turnUp(newt)
        playOut(options = listOf("face up"))
        assertFalse(faceDown(hunter))
        expect {
            alice.battlefield has hunter
            hunter.power shouldBe 3
            hunter hasKeyword Keyword.Deathtouch.kind
            hunter.counters(p1p1) shouldBe 0
        }
    }

    // CR 708.2a, 708.3, 702.37e: face down it is a 2/2 without abilities, and its controller may turn it up for its megamorph cost. On the
    // battlefield its own ability doesn't work (CR 113.6)
    @Test
    fun hunterReturnsFaceDownAndTurnsUpLater() = scenario {
        alice.battlefield("Island", *lands("Forest", 5))
        alice.battlefield(newt, faceDown = true)
        alice.graveyard(hunter)
        turnUp(newt)
        playOut(options = listOf("face down"))
        assertTrue(faceDown(hunter))
        expect {
            hunter.power shouldBe 2
            hunter lacksKeyword Keyword.Deathtouch.kind
        }
        turnUp(hunter)
        assertTrue(state.stack.isEmpty())
        expect {
            hunter.power shouldBe 4
            hunter.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.5, 608.2d: "you may": declined, it stays, and no face is asked for
    @Test
    fun hunterMayStayInTheGraveyard() = scenario {
        alice.battlefield("Island")
        alice.battlefield(newt, faceDown = true)
        alice.graveyard(hunter)
        turnUp(newt)
        playOut(may = false)
        assertTrue(state.stack.isEmpty() && pending == null)
        expect { alice.graveyard has hunter }
    }

    // CR 109.5, 603.2: "a permanent you control": not one another player turns up
    @Test
    fun hunterIgnoresPermanentsOfOtherPlayers() = scenario(players = 3) {
        carol.battlefield("Island")
        carol.battlefield(newt, faceDown = true)
        alice.graveyard(hunter)
        while (state.priority.holder != carol.id) passPriority()
        turnUp(newt, carol)
        assertTrue(state.stack.isEmpty() && pending == null)
        expect { alice.graveyard has hunter }
    }

    // CR 400.7, 708.2a, 702.37b: it leaves its counters behind and is a new face-down 2/2, which can be turned up again
    @Test
    fun shifterReturnsFaceDownAsANewObject() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.battlefield(shifter, counters = listOf(p1p1 to 2))
        alice.activates(shifter, ability = 0)
        resolveAll()
        assertTrue(faceDown(shifter))
        expect {
            shifter.power shouldBe 2
            shifter.counters(p1p1) shouldBe 0
        }
        turnUp(shifter)
        expect {
            shifter.power shouldBe 4
            shifter.counters(p1p1) shouldBe 1
        }
    }

    // CR 108.3, 110.2a: under its owner's control, whoever activated it
    @Test
    fun stolenShifterReturnsToItsOwner() = scenario(players = 3) {
        alice.battlefield(shifter)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(shifter), duration = Duration.Indefinitely)
        carol.battlefield("Island")
        while (state.priority.holder != carol.id) passPriority()
        carol.activates(shifter, ability = 0)
        resolveAll()
        assertTrue(faceDown(shifter))
        expect { shifter.controller shouldBe alice.id }
    }

    // CR 509.1b: a creature with greater power can't block it, one with the same power can; its power is what it is as blockers are declared
    @Test
    fun assassinCantBeBlockedByGreaterPower() = scenario {
        alice.battlefield(assassin)
        bob.battlefield(Plain.ogre, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(assassin)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.ogre to assassin) }
        bob.blocks(Plain.bear to assassin)
    }

    // CR 509.1b, 613.4c: with a +1/+1 counter its power is 3, so a creature with power 3 can block it
    @Test
    fun assassinWithACounterCanBeBlockedByPowerThree() = scenario {
        alice.battlefield(assassin, counters = listOf(p1p1 to 1))
        bob.battlefield(Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(assassin)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.ogre to assassin)
    }

    // CR 115.1, 102.2: any opponent's creature with power 3 or less, never its controller's own
    @Test
    fun assassinTurnedUpDestroysASmallCreatureOfAnyOpponent() = scenario(players = 3) {
        alice.battlefield(Plain.elf, "Swamp", "Swamp", "Swamp")
        alice.battlefield(assassin, faceDown = true)
        bob.battlefield(Plain.bear, Plain.giant)
        carol.battlefield(Plain.ogre)
        turnUp(assassin)
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.ogre))))
        resolveAll()
        expect {
            carol.graveyard has Plain.ogre
            bob.battlefield has Plain.bear
        }
    }

    // CR 509.1b, 702.37b: with its counter it has power 3, so a creature with power 2 can't block it any more, one with power 3 can
    @Test
    fun wardenTurnedUpReturnsACardAndIsBlockedOnlyByAtLeastItsPower() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.battlefield(warden, faceDown = true)
        alice.graveyard(Plain.shock, Plain.study)
        bob.graveyard(Plain.doom)
        bob.battlefield(Plain.bear, Plain.ogre)
        turnUp(warden)
        assertEquals(setOf(target(Plain.shock), target(Plain.study)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.study))))
        resolveAll()
        expect { alice.hand has Plain.study }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warden)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.bear to warden) }
        bob.blocks(Plain.ogre to warden)
    }

    // CR 708.2a, 509.1b, 509.1h: face down it has no ability and can be blocked; turned up after blocks it stays blocked
    @Test
    fun newtBlockedFaceDownStaysBlocked() = scenario {
        alice.battlefield("Island")
        alice.battlefield(newt, faceDown = true)
        bob.battlefield(Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(newt)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.turtle to newt)
        turnUp(newt)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            newt.power shouldBe 2
            bob.life shouldBe 20
        }
        assertEquals(2, state.objOrThrow(card(Plain.turtle)).damage)
    }
}
