package arcanum.engine.sets.ktk

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.tdm.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 01: morph for mana and for revealing a card (CR 702.37), and creatures whose abilities work as they are turned face up or come
 * back face down. */
class KtkChunk01MorphScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val reminder = "(You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)"
    private val skulkers = Cards.invent("Gorge Skulkers", "{4}{R}", "Creature — Human Rogue", "Morph {3}{R} $reminder", "5/2")
    private val slitter = Cards.invent("Merciless Slitter", "{B}", "Creature — Human Assassin", """
        Deathtouch
        Morph—Reveal a black card in your hand. $reminder
        When this creature is turned face up, target player loses 2 life.
    """.trimIndent(), "1/1")
    private val hydra = Cards.invent("Cowled Hydra", "{X}{G}{G}", "Creature — Snake Hydra", """
        This creature enters with X +1/+1 counters on it.
        When this creature dies, create a 1/1 green Snake creature token for each +1/+1 counter on it.
        Morph {3}{G}{G}
        As this creature is turned face up, put five +1/+1 counters on it.
    """.trimIndent(), "0/0")
    private val provocateur = Cards.invent("Mocking Provocateur", "{1}{R}", "Creature — Goblin Rogue", """
        Morph {2}{R} $reminder
        When this creature is turned face up, if it's your turn, gain control of another target creature until end of turn. Untap that creature. It gains haste until end of turn.
    """.trimIndent(), "2/1")
    private val spellthief = Cards.invent("Fen Spellthief", "{3}{U}", "Creature — Snake Wizard", """
        Morph {4}{U}{U} $reminder
        When this creature is turned face up, counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard. You may cast that card without paying its mana cost for as long as it remains exiled.
    """.trimIndent(), "3/3")
    private val phoenix = Cards.invent("Emberfall Phoenix", "{2}{R}{R}", "Creature — Phoenix", """
        Flying
        When this creature dies, return it to the battlefield face down under your control.
        Morph {4}{R}{R} $reminder
        When this creature is turned face up, it deals 2 damage to each player.
    """.trimIndent(), "4/1")

    private fun turnUps(s: Scenario, name: String, player: ScenarioPlayer): List<Input.Activate> =
        Engine.options(s.state, player.id).filterIsInstance<Input.Activate>().filter { it.source == s.card(name) }

    /** [player] turns [name] face up for its morph cost (CR 702.37e, 116.2b). */
    private fun Scenario.turnUp(name: String, player: ScenarioPlayer = alice) {
        perform(turnUps(this, name, player).single())
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    private fun Scenario.faceDown(name: String): Boolean = state.objOrThrow(card(name)).faceDown
    private fun Scenario.free(player: ScenarioPlayer): List<Input.Cast> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { state.obj(it.card)?.zone == Zone.Exile }
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 702.37c, e, 116.2b, 708.8: cast for {3}, a 2/2; turned up after blocks without the stack, it stays blocked and deals its own damage
    @Test
    fun skulkersTurnedUpAfterBlocks() = scenario {
        alice.battlefield(*lands("Mountain", 4))
        alice.battlefield(skulkers, faceDown = true)
        bob.battlefield(Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skulkers)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.turtle to skulkers)
        expect { skulkers.power shouldBe 2 }
        turnUp(skulkers)
        assertTrue(state.stack.isEmpty())
        advanceTo(TurnStep.EndOfCombat)
        expect {
            skulkers.power shouldBe 5
            bob.graveyard has Plain.turtle
            alice.battlefield has skulkers
            bob.life shouldBe 20
        }
    }

    // CR 702.37c, e, 701.20a: cast face down with three lands of any kind; turning it up costs only showing a black card, which stays in the hand
    @Test
    fun slitterTurnedUpByRevealingABlackCard() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3))
        alice.hand(slitter, Plain.doom, Plain.shock)
        alice.casts(slitter, way = alternativeOf(slitter, Keyword.Morph))
        allPass()
        assertTrue(faceDown(slitter))
        expect { slitter lacksKeyword Keyword.Deathtouch.kind }
        val shown = card(Plain.doom)
        turnUp(slitter)
        assertFalse(faceDown(slitter))
        assertTrue(state.eventsOf(state.turn.number).any { ((it as? Change.Happened)?.event as? GameEvent.Revealed)?.ids == listOf(shown) })
        playOut("carol")
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.hand has Plain.doom
            alice.hand has Plain.shock
            slitter hasKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 118.3: without a black card in hand the cost can't be paid; its own card on the battlefield and another player's hand don't count
    @Test
    fun slitterNeedsABlackCardInItsControllersHand() = scenario {
        alice.battlefield(slitter, faceDown = true)
        alice.hand(Plain.shock)
        bob.hand(Plain.doom)
        assertEquals(emptyList(), turnUps(this, slitter, alice))
    }

    // CR 701.20a, 601.2h: which of two black cards is shown is its player's choice
    @Test
    fun slitterAsksWhichBlackCardToReveal() = scenario {
        alice.battlefield(slitter, faceDown = true)
        alice.hand(Plain.doom, slitter)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(slitter, zone = Zone.Battlefield) })
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(Plain.doom)
        playOut("bob")
        expect { bob.life shouldBe 18 }
    }

    // CR 614.1e, 704.5f: the counters are there as it turns up, so it never is a 0/0; CR 603.10a: a Snake for each counter it had as it died
    @Test
    fun hydraTurnedUpGetsFiveCountersAndLeavesSnakes() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.battlefield(hydra, faceDown = true)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        turnUp(hydra)
        expect {
            hydra.counters(p1p1) shouldBe 5
            hydra.power shouldBe 5
        }
        alice.passes()
        bob.casts(Plain.doom, target = hydra)
        resolveAll()
        expect { alice.graveyard has hydra }
        assertEquals(5, snakes())
    }

    // CR 107.3m, 614.1c: cast face up, X counters; dying it leaves X Snakes
    @Test
    fun hydraCastForX() = scenario {
        alice.battlefield(*lands("Forest", 4))
        alice.battlefield("Swamp")
        alice.hand(hydra, Plain.doom)
        alice.casts(hydra, x = 2, paying = lands("Forest", 4).toList())
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 2 }
        alice.casts(Plain.doom, target = hydra)
        resolveAll()
        assertEquals(2, snakes())
    }

    // CR 708.2a, 603.10a: dying face down it had no abilities, whatever counters were on it
    @Test
    fun hydraDyingFaceDownLeavesNothing() = scenario {
        alice.battlefield("Swamp")
        alice.battlefield(hydra, faceDown = true, counters = listOf(p1p1 to 2))
        alice.hand(Plain.doom)
        alice.casts(Plain.doom, target = hydra)
        resolveAll()
        expect { alice.graveyard has hydra }
        assertEquals(0, snakes())
    }

    private fun Scenario.snakes(): Int = tokens("Snake Token").size

    // CR 603.4, 115.3: on its controller's turn, another creature is theirs until end of turn, untapped and with haste
    @Test
    fun provocateurStealsOnItsControllersTurn() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 3))
        alice.battlefield(provocateur, faceDown = true)
        alice.library("Mountain")
        carol.battlefield(Plain.ogre, tapped = true)
        bob.battlefield(Plain.bear)
        bob.library("Island")
        turnUp(provocateur)
        assertEquals(setOf(target(Plain.ogre), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.ogre))))
        resolveAll()
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.ogre.controller shouldBe carol.id }
    }

    // CR 603.4: on another player's turn the ability doesn't trigger
    @Test
    fun provocateurDoesNothingOnAnotherTurn() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.battlefield(provocateur, faceDown = true)
        bob.battlefield(Plain.ogre)
        turn(number = 2, active = bob, priority = alice)
        turnUp(provocateur)
        assertFalse(faceDown(provocateur))
        assertTrue(pending == null && state.stack.isEmpty())
    }

    // CR 614.15, 118.9, 611.2: the countered instant is exiled; only the ability's controller may cast it, free, later too, and then it is a
    // new object that goes to its owner's graveyard (CR 400.7)
    @Test
    fun spellthiefKeepsAnInstant() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 6))
        alice.battlefield(spellthief, faceDown = true)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        turn(number = 2, active = bob)
        bob.casts(Plain.shock, target = "alice")
        while (state.priority.holder != alice.id) passPriority()
        turnUp(spellthief)
        playOut(Plain.shock)
        expect {
            bob.exile has Plain.shock
            alice.life shouldBe 20
        }
        assertEquals(emptyList(), free(bob))
        while (state.priority.holder != alice.id) passPriority()
        assertTrue(free(alice).isNotEmpty())
        alice.casts(Plain.shock, target = "carol", way = free(alice).first().way)
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.graveyard has Plain.shock
        }
    }

    // CR 708.3, 708.2a, 603.10a: it comes back face down with no abilities; dying that way it stays dead
    @Test
    fun phoenixReturnsFaceDownOnce() = scenario {
        alice.battlefield("Swamp", "Swamp", phoenix)
        alice.hand(Plain.doom, Plain.doom)
        alice.casts(Plain.doom, target = phoenix)
        resolveAll()
        assertTrue(faceDown(phoenix))
        expect {
            phoenix.power shouldBe 2
            phoenix lacksKeyword Keyword.Flying.kind
        }
        alice.casts(Plain.doom, target = phoenix)
        resolveAll()
        expect { alice.graveyard has phoenix }
    }

    // CR 110.2a, 603.3a: "under your control" is whoever controlled it as it died, who may turn it up (CR 702.37e); 2 damage to each player
    @Test
    fun stolenPhoenixReturnsToTheOneWhoControlledIt() = scenario(players = 3) {
        alice.battlefield(phoenix)
        bob.battlefield(*lands("Mountain", 6))
        carol.battlefield("Swamp")
        carol.hand(Plain.doom)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(phoenix))
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(Plain.doom, target = phoenix)
        resolveAll()
        assertTrue(faceDown(phoenix))
        expect { phoenix.controller shouldBe bob.id }
        assertEquals(emptyList(), turnUps(this, phoenix, alice))
        while (state.priority.holder != bob.id) passPriority()
        turnUp(phoenix, bob)
        resolveAll()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 18
            carol.life shouldBe 18
            phoenix hasKeyword Keyword.Flying.kind
        }
    }
}
