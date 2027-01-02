@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.Attacker
import arcanum.engine.state.CardId
import arcanum.engine.state.CombatState
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TargetRef
import arcanum.engine.state.TurnState
import arcanum.engine.state.of
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * STK-300 (CR 511.1, 602.5b): an ability that can be activated only during the end of combat step could be used only in Control, as Normal and
 * Quick passed the other player's end of combat step. They stop there now, but only while the player can use such an ability.
 */
class EndOfCombatStopTest {
    private val alice = PlayerId("alice")
    private val bob = PlayerId("bob")
    private val dunes = Cards.invent("Stop Dunes", null, "Land — Desert", """
        {T}: Add {C}.
        {T}: This land deals 1 damage to target attacking creature. Activate only during the end of combat step.
    """)
    /** The same without the restriction: usable at the stop after the attack too. */
    private val cliffs = Cards.invent("Stop Cliffs", null, "Land", "{T}: This land deals 1 damage to target attacking creature.")
    private val dasher = Cards.invent("Stop Dasher", "{0}", "Creature — Goblin", "Haste", "1/1")

    /** The end of combat step of [active]'s turn, in which their Dasher attacked ([attacking]), Alice with [land] and priority. */
    private fun endOfCombat(land: String = dunes, tapped: Boolean = false, active: PlayerId = bob, attacking: Boolean = true): GameState {
        fun card(owner: PlayerId, name: String, zone: Zone, time: Long, tapped: Boolean = false) = GameObject(ObjectId.Card(CardId("${owner.value}.$time"), 0),
            owner, controller = owner.takeIf { zone == Zone.Battlefield }, zone = zone, definition = Cards.definition(name), timestamp = time, tapped = tapped)
        val hers = card(alice, land, Zone.Battlefield, 1, tapped)
        val attacker = card(active, dasher, Zone.Battlefield, 2, tapped = attacking)
        val libraries = listOf(card(alice, "Island", Zone.Library, 3), card(bob, "Island", Zone.Library, 4))
        val defender = if (active == bob) alice else bob
        return GameState.of(players = listOf(PlayerState(alice, 20, library = listOf(libraries[0].id)), PlayerState(bob, 20, library = listOf(libraries[1].id))),
            objects = (libraries + hers + attacker).associateBy { it.id }, battlefield = listOf(hers.id, attacker.id),
            turn = TurnState(3, active, TurnStep.EndOfCombat), priority = PriorityState(alice),
            combat = if (attacking) CombatState(listOf(Attacker(attacker.id, TargetRef.Player(defender))), blocksDecided = true) else CombatState())
    }

    private fun passes(mode: ResponseMode, state: GameState) =
        Stops.passes(mode, state, alice) { Host.passCheck(state, alice, EnginePreferences.of(state)).ownSkipOn }

    // STK-300, STK-171, STK-172, HIS-095, HIS-180: Alice's land can shoot Bob's attacker: every mode stops her, her playback too, and his phone on
    // Assume resolves Normal waits for her
    @Test
    fun everyModeStopsWhereTheLandCanBeUsed() {
        val state = endOfCombat()
        for (mode in listOf(ResponseMode.FullControl, ResponseMode.Normal, ResponseMode.AutoSkip)) {
            assertEquals(false, passes(mode, state), "$mode")
            assertTrue(NextStop.stopsAt(state, Input.PassPriority(alice), alice, mode), "$mode's playback")
        }
        assertEquals(false, GameDevice.settingAssumes(AssumeResolves.Normal, state, alice, bob) { false })
    }

    // STK-300: no stop with the land tapped, nothing attacking, in her own turn, or with a land she could have used before
    @Test
    fun nothingToUseOnlyThenIsNoStop() {
        for ((what, state) in listOf("tapped" to endOfCombat(tapped = true), "no attackers" to endOfCombat(attacking = false),
            "her own turn" to endOfCombat(active = alice), "usable at any time" to endOfCombat(land = cliffs))) {
            assertTrue(passes(ResponseMode.Normal, state), "Normal, $what")
            assertTrue(passes(ResponseMode.AutoSkip, state), "Quick, $what")
            assertEquals(false, NextStop.stopsAt(state, Input.PassPriority(alice), alice, ResponseMode.Normal), "playback, $what")
        }
    }

    private fun hand(model: GameModel, p: PlayerId): ObjectId = model.engine.player(p).hand.first()

    // STK-300, TRN-058: a whole turn with both on Quick: Bob's Dasher attacks, the game is Alice's move at his end of combat, her land kills it
    @Test
    fun aQuickPlayerShootsTheAttackerAtTheEndOfCombat() {
        val sim = DeviceSim(EngineGames(5, List(40) { dunes } to List(40) { dasher }))
        sim.start(alice, alwaysAssume = false)
        for (p in listOf(alice, bob)) { sim.device(p).act(sim.keep(p)); sim.settle() }
        val alices = sim.device(alice)
        val bobs = sim.device(bob)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PlayLand(alice, hand(alices.model, alice))))
        sim.settle()
        alices.endTurn(sim.now)
        sim.settle()
        assertEquals(bob to TurnStep.PrecombatMain, bobs.model.engine.turn.let { it.active to it.step }, "${bobs.status}")
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, hand(bobs.model, bob)), follow = sim.flow(bob, kotlin.random.Random(1))))
        sim.settle()
        // Alice's Quick passes by itself: nothing in her hand answers a spell, her land only has its time at the end of combat
        val attacker = bobs.model.engine.battlefield.single { bobs.model.engine.obj(it)?.owner == bob }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(bob)))
        sim.settle()
        assertEquals(TurnStep.DeclareAttackers, bobs.model.engine.turn.step, "${bobs.status}")
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.DeclareAttackers(bob, listOf(Attack(attacker, TargetRef.Player(alice))))))
        sim.settle()
        assertEquals(TurnStep.EndOfCombat, sim.server.state().engine.turn.step, "${alices.status} ${bobs.status}")
        assertEquals(19, alices.model.engine.player(alice).life, "its damage was dealt")
        assertEquals(GameDevice.Status.YourMove, alices.status)
        assertEquals(alice, sim.serverMove(alice))
        val shot = Engine.options(alices.model.engine, alice, EnginePreferences.of(alices.model.engine)).filterIsInstance<Input.Activate>()
            .last()
        assertIs<GameDevice.Acted.Sent>(alices.act(shot) { m ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == alice }?.let { Input.Answer(it.id, Answer.Targets(it.options.take(1))) }
        })
        sim.settle()
        assertTrue(attacker !in sim.server.state().engine.battlefield, "the Dasher died: ${alices.status} ${bobs.status}")
        // STK-213: she acted in this step, so her next pass in it is her own press
        assertEquals(GameDevice.Status.YourMove, alices.status)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(alice)))
        sim.settle()
        val state = sim.server.state().engine
        assertEquals(bob to TurnStep.PostcombatMain, state.turn.active to state.turn.step, "then on to Bob's second main phase: ${bobs.status}")
        assertEquals(emptyList(), sim.leaks)
    }
}
