@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.ControlSince
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import arcanum.engine.state.start
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * STK-172, SYS-063, STK-185 (owner, 2026-12-23): Quick puts a player's triggers on the Stack without asking their order only when every
 * order ends the same ([TriggerOrders]); an order that changes anything, a question met on the way, or more than four triggers are
 * asked. Alice attacks with her creatures at her beginning of combat; the triggers are hers.
 */
class QuickTriggerOrderTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val gale = Cards.invent("Wearying Gale", "{1}{W}", "Enchantment", "Whenever a creature attacks, it gets -1/-0 until end of turn.")
    private val cub = Cards.invent("Hillside Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val scout = Cards.invent("Tidewatch Scout", "{1}{U}", "Creature — Merfolk Scout",
        "Whenever this creature attacks, draw a card.\nWhenever this creature attacks, mill a card.", "1/3")
    private val envoy = Cards.invent("Mercyward Envoy", "{1}{W}", "Creature — Human Cleric",
        "Whenever this creature attacks, target player gains 1 life.\nWhenever this creature attacks, you gain 1 life.", "1/1")
    private val moth = Cards.invent("Stray Moth Token", null, "Creature — Insect", "Flying", "1/1")
    private val book = Cards.invent("Stray Page", "{U}", "Sorcery", "Draw a card.")
    private val rune = Cards.invent("Stray Rune", "{R}", "Instant", "Stray Rune deals 1 damage to any target.")

    /** Alice's [permanents] on the battlefield (her creatures there since before this turn; the moths are tokens) and libraries of different cards, at her
     * beginning of combat with priority. */
    private fun board(vararg permanents: String): GameModel {
        val state = GameState.start(listOf(alice, bob), step = TurnStep.BeginningOfCombat)
        var time = 0L
        permanents.forEachIndexed { i, name ->
            val id = ObjectId.Card(CardId("alice.$i"), 0)
            state.setup.objects[id] = GameObject(id, alice, alice, Zone.Battlefield, Cards.definition(name), timestamp = ++time,
                controlSince = ControlSince(alice, 0), token = name == moth)
            state.setup.battlefield += id
        }
        for (p in listOf(alice, bob)) {
            val library = List(6) { i -> ObjectId.Card(CardId("${p.value}.library.$i"), 0) }
            library.forEachIndexed { i, id ->
                state.setup.objects[id] = GameObject(id, p, null, Zone.Library, Cards.definition(if (i % 2 == 0) book else rune), timestamp = ++time)
            }
            state.setup.player(p) { it.copy(library = library) }
        }
        state.setup.timestampCounter = time
        return GameModel(state)
    }

    /** Alice attacks Bob with her creatures of [board]: the decision then open. */
    private fun attack(model: GameModel): Decision? {
        val builder = EventBuilder(model, "attack", "", alice.value)
        builder.perform(Input.PassPriority(alice))
        builder.perform(Input.PassPriority(bob))
        val creatures = model.engine.battlefield.filter { model.engine.obj(it)!!.definition.faces.first().power != null }
        builder.perform(Input.DeclareAttackers(alice, creatures.map { Attack(it, TargetRef.Player(bob)) }))
        builder.build()
        return model.engine.pending?.decision
    }

    // STK-185, STK-172, SYS-063, CR 603.3b: three attackers' "-1/-0" from one ability are about different creatures, so the engine asks
    // their order; every order ends the same, so Quick answers it with the engine's order and says so, the six orders compared
    @Test
    fun everyOrderEndingTheSameIsQuicksToAnswer() {
        val model = board(gale, cub, cub, cub)
        val order = assertIs<Decision.OrderTriggers>(attack(model), "the order of the three triggers is asked")
        assertEquals(3, order.triggers.size)
        assertTrue(order.triggers.all { it.event != null }, "each says what it is about")
        val before = model.copy()
        val judged = WhoActs.quickJudged(model, order)
        assertEquals(Input.Answer(order.id, Answer.Order(order.triggers.map { it.index })), judged.answer, judged.why)
        assertTrue(judged.why.startsWith("every order of its 3 triggers ends the same (6 orders compared: "), judged.why)
        assertTrue(model.sameAs(before), "judging changed nothing")
        assertEquals(judged, WhoActs.quickJudged(model, order), "judged again the same")
        assertEquals(judged.answer, WhoActs.quickAnswer(model.copy(), order), "the same on a copy, as another device or the server judges it")
    }

    // STK-185, CR 603.3b: one ability's triggers about two tokens of a kind that have an ability of their own (each with its token's timestamp, which nobody can tell)
    // are exactly the same: they go on the Stack without a question, in every response mode
    @Test
    fun triggersAboutTwoTokensAlikeAreNotAsked() {
        val model = board(gale, moth, moth)
        assertNull(attack(model))
        assertEquals(2, model.engine.stack.size)
    }

    // STK-185: "draw a card" and "mill a card" of one creature: drawn first, the top card goes to the hand; milled first, to the
    // graveyard: the orders end differently, so the player is asked
    @Test
    fun anOrderThatChangesSomethingIsAsked() {
        val model = board(scout)
        val order = assertIs<Decision.OrderTriggers>(attack(model))
        val judged = WhoActs.quickJudged(model, order)
        assertNull(judged.answer, judged.why)
        assertTrue(judged.why.contains("end differently"), judged.why)
    }

    // STK-185: a trigger whose target is chosen as it goes on the Stack (CR 603.3d) is asked: the order can't be played out without it
    @Test
    fun aQuestionOnTheWayIsAsked() {
        val model = board(envoy)
        val order = assertIs<Decision.OrderTriggers>(attack(model))
        val judged = WhoActs.quickJudged(model, order)
        assertNull(judged.answer, judged.why)
        assertTrue(judged.why.contains("Targets asked on the way"), judged.why)
    }

    // STK-185: five triggers (120 orders) are more than Quick compares: asked
    @Test
    fun overFourTriggersAreAsked() {
        val model = board(gale, cub, cub, cub, cub, cub)
        val order = assertIs<Decision.OrderTriggers>(attack(model))
        assertEquals(5, order.triggers.size)
        val judged = WhoActs.quickJudged(model, order)
        assertNull(judged.answer)
        assertEquals("5 triggers, more than 4 to compare", judged.why)
    }
}
