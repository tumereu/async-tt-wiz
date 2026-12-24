package arcanum.engine.sets.reaudit5

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.action.PlannedMove
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.setup.LossReason
import arcanum.engine.state.PlayerControl
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 5 batch 16 (push 2026-12-22): a player leaving a game that goes on (CR 800.4), blockers and combat
 * damage with several defending players (CR 802.4, 802.5) and controlling another player (CR 724). Each scenario fails before its fix
 * unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit5CrFixes16ScenariosTest {
    private val bear = Cards.invent("Bramble Bear C16", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Cragside Ogre C16", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Hollow Wolf C16", "{1}{G}", "Creature — Wolf", "", "2/1")
    private val gift = Cards.invent("Unasked Bequest C16", "{U}", "Sorcery", "Target opponent gains control of target permanent you control.")
    private val swap = Cards.invent("Switched Places C16", "{4}{U}", "Sorcery", "Exchange control of two target creatures.")
    private val seize = Cards.invent("Lasting Command C16", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")
    private val borrow = Cards.invent("Borrowed Fury C16", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")
    private val theft = Cards.invent("Barrow Theft C16", "{2}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")

    private fun Scenario.controllerOf(name: String): PlayerId? = view()[card(name, zone = Zone.Battlefield)]?.controller

    // ---- 1. The effects that give the leaving player control end, whoever made them; the others go on (CR 800.4a)

    // CR 800.4a: Bob's effect gave Alice his Bear: as she leaves, it ends and the Bear is Bob's again, not exiled
    @Test
    fun anotherPlayersGiftReturnsAsTheRecipientLeaves() = scenario(players = 3) {
        bob.battlefield(bear)
        bob.hand(gift)
        bob.castsWithoutCosts(gift, targets = listOf("alice", bear))
        playOut()
        assertEquals(alice.id, controllerOf(bear))
        perform(Input.Concede(alice.id))
        expect { bob.battlefield has bear }
        assertEquals(bob.id, controllerOf(bear))
        assertTrue(state.effects.isEmpty())
    }

    // CR 800.4a: Carol's exchange gave Alice and Bob each other's creatures: it gave Carol nothing, so it goes on as she leaves
    @Test
    fun anExchangeBetweenOthersOutlivesItsMaker() = scenario(players = 4) {
        alice.battlefield(bear)
        bob.battlefield(ogre)
        carol.hand(swap)
        carol.castsWithoutCosts(swap, targets = listOf(bear, ogre))
        playOut()
        assertEquals(bob.id to alice.id, controllerOf(bear) to controllerOf(ogre))
        perform(Input.Concede(carol.id))
        assertEquals(bob.id to alice.id, controllerOf(bear) to controllerOf(ogre))
    }

    // CR 800.4a: Alice's exchange gave Bob her Bear: as Bob leaves, his Ogre goes with him and the Bear is hers again
    @Test
    fun anExchangedCreatureComesBackAsItsNewControllerLeaves() = scenario(players = 3) {
        alice.battlefield(bear)
        bob.battlefield(ogre)
        alice.hand(swap)
        alice.castsWithoutCosts(swap, targets = listOf(bear, ogre))
        playOut()
        perform(Input.Concede(bob.id))
        assertEquals(alice.id, controllerOf(bear))
        expect { alice.battlefield lacks ogre }
    }

    // ---- 2. The last defending player to declare leaves: the declarations made stand (CR 800.4a, 509.1h, 802.4)

    private val wall = Cards.invent("Palisade Wall C16", "{1}{W}", "Creature — Wall", "Defender", "0/4")
    private val fox = Cards.invent("Slipaway Fox C16", "{1}{W}", "Creature — Fox", "Whenever this creature attacks a player and isn't blocked, you gain 2 life.", "1/1")

    // CR 509.1h, 510.1c: Bob's Wall blocked the Ogre before Carol conceded: the Ogre is blocked and hits the Wall, not Bob; the Fox attacking
    // Bob isn't blocked, which triggers
    @Test
    fun blocksStandAsTheLastDefenderLeaves() = scenario(players = 3) {
        alice.battlefield(ogre, bear, fox)
        bob.battlefield(wall)
        carol.battlefield(wolf)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(ogre), TargetRef.Player(bob.id)), Attack(card(fox), TargetRef.Player(bob.id)),
            Attack(card(bear), TargetRef.Player(carol.id)))))
        allPass()
        bob.blocks(wall to ogre)
        assertNull(state.priority.holder)
        perform(Input.Concede(carol.id))
        val combat = assertNotNull(state.combat)
        assertTrue(combat.blocksDecided)
        assertEquals(setOf(card(ogre)), combat.attackers.filter { it.blocked }.map { it.id }.toSet())
        assertEquals(alice.id, state.priority.holder)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 19
        }
        assertEquals(3, state.objOrThrow(card(wall)).damage)
    }

    private val shackles = Cards.invent("Iron Tether C16", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block unless its controller pays {3}.
    """)

    // CR 800.4a, 509.1d: a player who leaves while paying to block declares nothing: the game goes on without that payment
    @Test
    fun leavingWhilePayingToBlock() = scenario(players = 3) {
        alice.battlefield(ogre)
        bob.battlefield(wall, shackles, "Plains", "Plains", "Plains")
        attach(shackles, wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "bob")
        allPass()
        bob.blocks(wall to ogre)
        assertNotNull(pending)
        perform(Input.Concede(bob.id))
        assertNull(pending)
        assertEquals(alice.id, state.priority.holder)
        assertEquals(true, state.combat?.blocksDecided)
    }

    // ---- 3. "Until … leaves the battlefield" returns are no triggered abilities (CR 610.3, 800.4a, 800.4d)

    private val priest = Cards.invent("Gatekeeping Priest C16", "{1}{W}", "Creature — Human Cleric",
        "When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.", "2/2")
    private val stasis = Cards.invent("Hushed Stasis C16", "{1}{W}{W}", "Enchantment",
        "When this enchantment enters, untap all creatures, then those creatures phase out until this enchantment leaves the battlefield. " +
            "Put a time counter on this enchantment for each creature that phased out this way.")

    // CR 610.3, 610.3c: Alice's Priest leaves the game with her: Bob's Bear returns under his control
    @Test
    fun whatALeavingPlayerExiledReturns() = scenario(players = 3) {
        alice.hand(priest)
        bob.battlefield(bear)
        alice.castsWithoutCosts(priest)
        playOut(bear)
        expect { bob.exile has bear }
        perform(Input.Concede(alice.id))
        expect { bob.battlefield has bear }
        assertEquals(bob.id, controllerOf(bear))
        assertTrue(state.delayedTriggers.isEmpty() && state.triggered.isEmpty())
    }

    // CR 610.3, 702.26: likewise what phased out until her enchantment leaves phases in
    @Test
    fun whatALeavingPlayerPhasedOutPhasesIn() = scenario(players = 3) {
        alice.hand(stasis)
        bob.battlefield(bear)
        alice.castsWithoutCosts(stasis)
        playOut()
        assertTrue(state.objOrThrow(card(bear)).phasedOut)
        perform(Input.Concede(alice.id))
        assertTrue(!state.objOrThrow(card(bear)).phasedOut)
    }

    // ---- 4. Nothing is created or put onto the battlefield for a player who left (CR 800.4b, 800.4d)

    private val grudge = Cards.invent("Grudge Bearer C16", "{2}{R}", "Creature — Human",
        "Whenever this creature deals combat damage to a player, that player creates a 1/1 red Goblin creature token.", "3/3")
    private val warden = Cards.invent("Hearthside Warden C16", "{W}", "Creature — Human Cleric", "Whenever another creature enters, you gain 1 life.", "1/1")

    // CR 800.4b: the damage kills Bob: his token isn't created, so Carol's Warden sees nothing enter
    @Test
    fun noTokenForAPlayerWhoLeft() = scenario(players = 3) {
        alice.battlefield(grudge)
        carol.battlefield(warden)
        change(Changes.life(state, bob.id, -17))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grudge, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        assertTrue(state.player(bob.id).lost)
        assertTrue(applied.none { it is Change.Created })
        expect { carol.life shouldBe 20 }
    }

    // Not a fix: the same trigger gives a player still in the game the token
    @Test
    fun theDamagedPlayerCreatesTheToken() = scenario(players = 3) {
        alice.battlefield(grudge)
        carol.battlefield(warden)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grudge, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.battlefield has "Goblin Token"
            carol.life shouldBe 21
        }
    }

    // CR 800.4b: an object that would be put onto the battlefield or the Stack under the control of a player who left stays where it is
    @Test
    fun nothingEntersUnderAPlayerWhoLeft() = scenario(players = 3) {
        carol.graveyard(bear)
        val s = state.deepCopy()
        s.apply(Change.Lost(bob.id, null, LossReason.Conceded))
        val act = Act(Recorder(s), Asker(emptyList(), "test"))
        listOf(Zone.Battlefield, Zone.Stack).forEach { to ->
            assertTrue(Actions.move(act, null, listOf(PlannedMove(card(bear), to, controller = bob.id))).isEmpty())
            assertEquals(Zone.Graveyard, act.state.objOrThrow(card(bear)).zone)
        }
    }

    // ---- 5. Who chooses for a player who left: the controller of the ability asking decides (CR 800.4g)

    private val remains = Cards.invent("Telltale Remains C16", "{2}{U}", "Creature — Spirit",
        "When this creature dies, reveal the top two cards of your library. An opponent chooses one of them. Put that card into your hand and exile the other with a silver counter on it.", "2/2")

    // CR 800.4g: the ability's source is gone, yet Alice controls the ability: the other opponent, Bob, chooses, not Alice
    @Test
    fun theOtherOpponentChoosesForADiesTrigger() = scenario(players = 3) {
        alice.battlefield(remains)
        alice.library("Island", "Swamp")
        dies(remains)
        chosenBy(carol)
        perform(Input.Concede(carol.id))
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
    }

    // CR 800.4g: with two other opponents Alice chooses which of them chooses
    @Test
    fun theAbilitysControllerChoosesWhoChooses() = scenario(players = 4) {
        alice.battlefield(remains)
        alice.library("Island", "Swamp")
        dies(remains)
        chosenBy(carol)
        perform(Input.Concede(carol.id))
        val d = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(bob.id, dave.id), d.options.toSet())
        answer(Answer.Player(dave.id))
        assertEquals(dave.id, decision<Decision.ChooseObjects>().player)
        dave.chooses("Swamp")
        expect { alice.hand has "Swamp" }
    }

    private val doom = Cards.invent("Quick Demise C16", "{B}", "Instant", "Destroy target creature.")

    private fun Scenario.dies(name: String) {
        bob.hand(doom)
        bob.castsWithoutCosts(doom, target = name)
        resolveStack()
    }

    /** Alice has [player] choose, when she is asked which opponent does. */
    private fun Scenario.chosenBy(player: ScenarioPlayer) {
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(player.id))
        assertEquals(player.id, decision<Decision.ChooseObjects>().player)
    }

    // CR 800.4g, 613.1b: the controller of a creature another player's effect took is that player, not its owner
    @Test
    fun aStolenSourcesControllerDecides() = scenario(players = 4) {
        bob.battlefield(bear)
        alice.hand(seize)
        alice.castsWithoutCosts(seize, target = bear)
        playOut()
        val s = state.deepCopy()
        s.apply(Change.Lost(carol.id, null, LossReason.Conceded))
        val d = assertFailsWith<NeedDecision> {
            Act(Recorder(s), Asker(emptyList(), "test")).ask { Decision.ChooseNumber(it, carol.id, card(bear), 0, 3) }
        }.decision
        assertIs<Decision.ChoosePlayer>(d)
        assertEquals(alice.id, d.player)
        assertEquals(setOf(bob.id, dave.id), d.options.toSet())
    }

    // ---- 6. Combat damage is assigned in APNAP order (CR 802.5)

    private val twin = Cards.invent("Twinned Sentry C16", "{2}{W}", "Creature — Human Soldier", "This creature can block an additional creature each combat.", "2/5")
    private val pair = Cards.invent("Doubled Guard C16", "{2}{W}", "Creature — Human Soldier", "This creature can block an additional creature each combat.", "3/5")

    // CR 802.5: Bob, next after the active player, divides his blocker's damage before Carol, whatever order the blockers became blocking in
    @Test
    fun blockersDamageIsAssignedInTurnOrder() = scenario(players = 3) {
        alice.battlefield(bear, ogre, wolf, fox)
        bob.battlefield(twin)
        carol.battlefield(pair)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(ogre), TargetRef.Player(bob.id)),
            Attack(card(wolf), TargetRef.Player(carol.id)), Attack(card(fox), TargetRef.Player(carol.id)))))
        allPass()
        bob.blocks(twin to bear, twin to ogre)
        carol.blocks(pair to wolf, pair to fox)
        val combat = state.combat!!
        change(Change.Combat(combat, combat.copy(blockers = combat.blockers.reversed())))
        allPass()
        assertEquals(bob.id, decision<Decision.Divide>().player)
        divideAsSuggested()
        assertEquals(carol.id, decision<Decision.Divide>().player)
    }

    // ---- 7. A player leaves once: the passes made after that keep counting (CR 800.4a, 800.4c, 117.4)

    private val calm = Cards.invent("Measured Calm C16", "{W}", "Instant", "You gain 3 life.")

    private fun Scenario.aliceLeavesBobsBearWithCarol(taking: String) {
        bob.graveyard(bear)
        alice.hand(theft)
        carol.hand(taking, calm)
        alice.castsWithoutCosts(theft, target = bear)
        playOut()
        carol.castsWithoutCosts(taking, target = bear)
        playOut()
        assertEquals(carol.id, controllerOf(bear))
        perform(Input.Concede(alice.id))
        assertEquals(carol.id, controllerOf(bear))
    }

    // CR 117.4: Carol casts a spell and passes, Bob passes: it resolves, though Carol has a creature Alice put onto the battlefield
    @Test
    fun passesCountWhileAnotherPlayerHasWhatTheOneWhoLeftControlled() = scenario(players = 3) {
        carol.battlefield("Plains")
        aliceLeavesBobsBearWithCarol(seize)
        bob.passes()
        carol.casts(calm)
        carol.passes()
        assertEquals(1, state.priority.passes)
        bob.passes()
        assertTrue(state.stack.isEmpty())
        expect { carol.life shouldBe 23 }
    }

    // CR 800.4c: as Carol's control of it ends, the player who controlled it by default having left, the Bear is exiled. Not a fix
    @Test
    fun itIsExiledAsTheLastControlEffectEnds() = scenario(players = 3) {
        aliceLeavesBobsBearWithCarol(borrow)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bob.exile has bear }
    }

    // ---- 8. A control of a player whose controller left has ended: an earlier one works (CR 800.4a, 724.1a)

    private val gambit = Cards.invent("Marionette Gambit C16", "{1}{U}", "Sorcery", "You control target opponent during their next turn.")

    private fun Scenario.aliceThenBobControlCarol(last: PlayerControl = PlayerControl(carol.id, bob.id)) {
        alice.hand(gambit)
        players.forEach { it.library("Island", "Island", "Island", "Island") }
        alice.castsWithoutCosts(gambit, target = "carol")
        playOut()
        change(Changes.step(state, state.turn.copy(controlNext = state.turn.controlNext + last)))
    }

    // CR 800.4a: Bob, whose later control would work, leaves before Carol's turn: Alice controls her
    @Test
    fun anEarlierControlWorksWhenTheLaterControllerLeft() = scenario(players = 4) {
        aliceThenBobControlCarol()
        perform(Input.Concede(bob.id))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(carol.id, state.turn.active)
        assertEquals(alice.id, Host.decider(state, carol.id))
    }

    // CR 800.4a, 724.1: Bob leaves during Carol's turn: his control ends, and Alice's, which lasts the entire turn, works
    @Test
    fun anEarlierControlWorksAsTheLaterControllerLeavesDuringTheTurn() = scenario(players = 4) {
        aliceThenBobControlCarol()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, Host.decider(state, carol.id))
        perform(Input.Concede(bob.id))
        assertEquals(alice.id, Host.decider(state, carol.id))
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(dave.id, state.turn.active)
        assertNull(state.turn.controlled)
        assertTrue(state.turn.controlledBefore.isEmpty())
    }

    // CR 724.1, 724.2: a later control for the combat phase only works in it; the rest of the turn is Alice's
    @Test
    fun aControlForTheCombatPhaseLeavesTheRestOfTheTurn() = scenario(players = 3) {
        aliceThenBobControlCarol(PlayerControl(carol.id, bob.id, combatOnly = true))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(alice.id, Host.decider(state, carol.id))
        advanceTo(TurnStep.BeginningOfCombat, turn = 3)
        assertEquals(bob.id, Host.decider(state, carol.id))
        advanceTo(TurnStep.PostcombatMain, turn = 3)
        assertEquals(alice.id, Host.decider(state, carol.id))
    }
}
