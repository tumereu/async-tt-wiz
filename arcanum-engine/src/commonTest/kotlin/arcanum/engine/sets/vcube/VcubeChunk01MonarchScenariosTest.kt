package arcanum.engine.sets.vcube

import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** VCUBE chunk 01: the monarch (CR 726) and the chunk's other new interactions. */
class VcubeChunk01MonarchScenariosTest {
    private val steward = Cards.invent("Oubliette Warder", "{2}{W}{W}", "Creature — Human Soldier", """
        When this creature enters, you become the monarch.
        When this creature enters, exile target creature an opponent controls until an opponent becomes the monarch.
    """, "2/2")
    private val coronation = Cards.invent("Hasty Coronation", "{W}", "Instant", "You become the monarch.")
    private val slay = Cards.invent("Curt Dismissal", "{B}", "Instant", "Destroy target creature.")
    private val runner = Cards.invent("Palace Runner", "{1}{R}", "Creature — Human Scout", "Haste", "2/2")
    private val ox = Cards.invent("Courtyard Ox", "{1}{G}", "Creature — Ox", "", "3/3")
    private val banner = Cards.invent("Charge of the Banners", "{X}{R}{W}", "Sorcery", """
        Create X 2/2 red Human Knight creature tokens with trample and haste.
        Whenever one or more creatures you control deal combat damage to one or more players this turn, you become the monarch.
    """)

    private fun Scenario.monarch(): List<ScenarioPlayer> = players.filter { Designation.Monarch in state.player(it.id).designations }
    private fun Scenario.crown(player: ScenarioPlayer) = change(Changes.designation(player.id, Designation.Monarch, true))
    private fun Scenario.stock() = players.forEach { it.library(*Array(8) { "Island" }) }
    /** [player] attacks [defender] with [attackers]. */
    private fun Scenario.attack(player: ScenarioPlayer, vararg attackers: String, defender: String) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*attackers, defender = defender)
    }

    // CR 726.2: at the beginning of the monarch's end step, that player draws a card; not at another player's end step
    @Test
    fun theMonarchDrawsAtTheirOwnEndStep() = scenario(players = 3) {
        stock()
        crown(alice)
        advanceTo(TurnStep.End)
        assertEquals(1, state.stack.size)
        allPass()
        assertEquals(1, state.player(alice.id).hand.size)
        advanceTo(TurnStep.End, turn = 2)
        assertTrue(state.stack.isEmpty())
        assertEquals(1, state.player(alice.id).hand.size)
    }

    // CR 726.2, 603.2c: each creature dealing combat damage to the monarch triggers; its controller becomes the monarch. The order of triggers
    // that name the same player isn't asked (CR 603.3b)
    @Test
    fun combatDamagePassesTheMonarchOn() = scenario(players = 3) {
        stock()
        alice.battlefield(runner, ox)
        crown(carol)
        attack(alice, runner, ox, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        assertEquals(null, pending)
        assertEquals(2, state.stack.size)
        assertEquals(listOf(carol), monarch())
        allPass()
        assertEquals(listOf(alice), monarch())
        allPass()
        assertEquals(listOf(alice), monarch())
        // the new monarch draws this same turn
        advanceTo(TurnStep.End)
        allPass()
        assertEquals(1, state.player(alice.id).hand.size)
    }

    // CR 726.2: combat damage to another player doesn't
    @Test
    fun combatDamageToAnotherPlayerDoesnt() = scenario(players = 3) {
        stock()
        alice.battlefield(runner)
        crown(carol)
        attack(alice, runner, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(listOf(carol), monarch())
    }

    // CR 608.2h: the creature left the battlefield before the ability resolved: its last controller becomes the monarch
    @Test
    fun theLastControllerOfACreatureThatLeftBecomesTheMonarch() = scenario {
        stock()
        alice.battlefield(runner)
        bob.hand(slay)
        bob.battlefield("Swamp")
        crown(bob)
        attack(alice, runner, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        alice.passes()
        bob.casts(slay, target = runner)
        allPass()
        expect { alice.graveyard has runner }
        allPass()
        assertEquals(listOf(alice), monarch())
    }

    // CR 726.4: the monarch leaves: the active player becomes the monarch
    @Test
    fun theActivePlayerBecomesTheMonarchAsTheMonarchLeaves() = scenario(players = 4) {
        crown(carol)
        perform(Input.Concede(carol.id))
        assertEquals(listOf(alice), monarch())
    }

    // CR 726.4, 800.4j: the active monarch leaves: the next player in turn order
    @Test
    fun theNextPlayerBecomesTheMonarchAsTheActiveMonarchLeaves() = scenario(players = 4) {
        crown(alice)
        perform(Input.Concede(alice.id))
        assertEquals(listOf(bob), monarch())
    }

    private fun Scenario.stewardEnters() {
        alice.hand(steward)
        alice.castsWithoutCosts(steward)
        playOut(ox)
    }

    // CR 610.3: the exiled creature stays away though the Warder has left, and returns as any opponent becomes the monarch
    @Test
    fun theWarderHoldsItsPrisonerUntilAnyOpponentIsTheMonarch() = scenario(players = 3) {
        bob.battlefield(ox)
        carol.hand(coronation)
        alice.hand(slay)
        stewardEnters()
        assertEquals(listOf(alice), monarch())
        expect { bob.exile has ox }
        alice.castsWithoutCosts(slay, target = steward)
        playOut()
        expect { alice.graveyard has steward; bob.exile has ox }
        carol.castsWithoutCosts(coronation)
        playOut()
        assertEquals(listOf(carol), monarch())
        expect { bob.battlefield has ox }
    }

    // CR 610.3b: an opponent became the monarch after the ability triggered: the creature isn't exiled
    @Test
    fun theWarderExilesNothingOnceAnOpponentHasBecomeTheMonarch() = scenario {
        bob.battlefield(ox)
        bob.hand(coronation)
        alice.hand(steward)
        alice.castsWithoutCosts(steward)
        // both triggers wait on the Stack: the exile resolves after Bob has become the monarch
        var guard = 10
        while (state.stack.size < 2 && guard-- > 0) when (val d = pending) {
            null -> if (state.priority.holder == null) resolve() else allPass()
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(ox))))
            else -> error("Unexpected $d")
        }
        bob.castsWithoutCosts(coronation)
        playOut(ox)
        expect { bob.battlefield has ox }
    }

    // CR 726.4, 610.3: the monarch who controls the Warder leaves the game: Bob, active next, becomes the monarch and his creature returns
    @Test
    fun thePrisonerReturnsAsTheMonarchLeavesTheGame() = scenario(players = 3) {
        bob.battlefield(ox)
        stewardEnters()
        perform(Input.Concede(alice.id))
        assertEquals(listOf(bob), monarch())
        expect { bob.battlefield has ox }
    }

    // CR 603.7b, 603.2c: once for all the damage of one combat damage step
    @Test
    fun theBannersMakeTheirPlayerTheMonarch() = scenario {
        stock()
        alice.battlefield(runner, ox)
        alice.hand(banner)
        alice.castsWithoutCosts(banner, x = 0)
        playOut()
        attack(alice, runner, ox, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        assertEquals(1, state.stack.size)
        allPass()
        assertEquals(listOf(alice), monarch())
    }

    private val duchess = Cards.invent("Candied Duchess", "{6}", "Legendary Artifact Creature — Food Noble", """
        When Candied Duchess enters, you become the monarch.
        {2}, {T}, Sacrifice Candied Duchess: You gain 6 life.
        At the beginning of each upkeep, if you're the monarch, create a Crumbrute token. (It's a {1} 1/1 Food Golem artifact creature with haste, "{1}: This token can't be blocked this turn except by creatures with haste," and "{2}, {T}, Sacrifice this token: You gain 3 life.")
    """, "6/4")

    // CR 603.4: only while its controller is the monarch, at each player's upkeep
    @Test
    fun theDuchessBakesWhileItsControllerIsTheMonarch() = scenario {
        stock()
        alice.battlefield(duchess)
        advanceTo(TurnStep.Draw, turn = 2)
        expect { alice.battlefield lacks "Crumbrute" }
        crown(alice)
        advanceTo(TurnStep.Draw, turn = 3)
        expect {
            alice.battlefield has "Crumbrute"
            "Crumbrute" hasKeyword Keyword.Haste
            "Crumbrute".power shouldBe 1
        }
    }

    private val spear = Cards.invent("Spear of the Throne", "{2}{G}{W}", "Legendary Creature — Human Warrior", """
        When Spear of the Throne enters, you become the monarch.
        At the beginning of combat on your turn, put a +1/+1 counter on target creature. Whenever that creature attacks the monarch this turn, it gains double strike and trample until end of turn.
    """, "3/3")

    private fun Scenario.spearAttacks(defender: String) {
        stock()
        alice.battlefield(spear, ox)
        crown(carol)
        advanceTo(TurnStep.BeginningOfCombat)
        answer(Answer.Targets(listOf(target(ox))))
        allPass()
        attack(alice, ox, defender = defender)
        while (state.stack.isNotEmpty()) allPass()
    }

    // CR 603.7b, 508.3a: the creature attacks the monarch
    @Test
    fun theSpearHelpsAnAttackOnTheMonarch() = scenario(players = 3) {
        spearAttacks("carol")
        expect { ox.power shouldBe 4; ox hasKeyword Keyword.DoubleStrike; ox hasKeyword Keyword.Trample }
    }

    @Test
    fun theSpearDoesntHelpAnAttackOnAnotherPlayer() = scenario(players = 3) {
        spearAttacks("bob")
        expect { ox.power shouldBe 4; ox lacksKeyword Keyword.DoubleStrike }
    }

    private val phoenix = Cards.invent("Ember of the Uprising", "{3}{R}{W}", "Legendary Creature — Phoenix", """
        Flying, lifelink, haste
        Whenever Ember of the Uprising attacks, you get an experience counter. Then create a 2/2 red Rebel creature token that's tapped and attacking for each experience counter you have.
    """, "3/3")

    // CR 122.1, 508.4: the counter just got counts too
    @Test
    fun thePhoenixCountsItsExperience() = scenario {
        alice.battlefield(phoenix)
        alice.counters(CounterKind.Named("experience"), 1)
        attack(alice, phoenix, defender = "bob")
        playOut()
        assertEquals(2, alice.counters(CounterKind.Named("experience")))
        expect { alice.battlefield.names.count { it == "Rebel Token" } shouldBe 2 }
        assertEquals(3, state.combat!!.attackers.size)
    }

    private val diadem = Cards.invent("Begrudged Diadem", "{6}", "Artifact", """
        When this artifact enters, draw three cards.
        {T}: Add three mana of any one color.
        Whenever one or more creatures an opponent controls attack you and aren't blocked, that player draws three cards and gains control of this artifact. Untap it.
    """)

    // CR 509.3g, 603.2c: once for two unblocked attackers; the attacking player draws and gains it, untapped
    @Test
    fun theDiademGoesToTheAttacker() = scenario(players = 3) {
        stock()
        alice.battlefield(runner, ox)
        carol.battlefield(diadem, tapped = true)
        attack(alice, runner, ox, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        assertEquals(1, state.stack.size)
        allPass()
        assertEquals(3, state.player(alice.id).hand.size)
        expect { diadem.controller shouldBe alice.id; diadem.tapped shouldBe false }
    }

    // CR 509.3g: every attacker blocked, or another player attacked: nothing
    @Test
    fun theDiademStaysWhenAnotherPlayerIsAttacked() = scenario(players = 3) {
        stock()
        alice.battlefield(runner)
        carol.battlefield(diadem)
        attack(alice, runner, defender = "bob")
        advanceTo(TurnStep.PostcombatMain)
        expect { diadem.controller shouldBe carol.id }
    }

    private val looter = Cards.invent("Sharing Looter", "{1}{R}", "Creature — Human Rogue", """
        Menace
        At the beginning of your upkeep, you may create a Treasure token. When you do, target opponent creates a tapped Treasure token.
        Whenever this creature attacks, it deals damage to defending player equal to the number of artifacts they control.
    """, "2/2")

    // CR 603.12, 508.5
    @Test
    fun theLooterSharesThenCharges() = scenario(players = 3) {
        stock()
        turn(number = 3, active = carol)
        alice.battlefield(looter)
        bob.battlefield(diadem)
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut("bob")
        expect {
            alice.battlefield has "Treasure Token"
            bob.battlefield has "Treasure Token"
            carol.battlefield lacks "Treasure Token"
        }
        attack(alice, looter, defender = "bob")
        playOut()
        expect { bob.life shouldBe 18 }
    }

    private val siegeglobe = Cards.invent("Myr Wrecking Globe", "{7}", "Artifact Creature — Myr Construct", """
        When this creature enters, create four 1/1 colorless Myr artifact creature tokens.
        Whenever this creature attacks, you may tap X untapped Myr you control. If you do, this creature gets +X/+0 until end of turn and deals X damage to the player or planeswalker it's attacking.
    """, "4/7")
    private val drone = Cards.invent("Myr Drone", "{2}", "Artifact Creature — Myr", "", "1/1")
    private val cog = Cards.invent("Myr Cogling", "{2}", "Artifact Creature — Myr", "", "1/1")

    // CR 107.3f
    @Test
    fun theGlobeTapsMyrForDamage() = scenario {
        alice.battlefield(siegeglobe, drone, cog)
        attack(alice, siegeglobe, defender = "bob")
        playOut(drone, cog)
        expect { siegeglobe.power shouldBe 6; bob.life shouldBe 18; drone.tapped shouldBe true }
    }

    private val hare = Cards.invent("Burly Hare", "{X}{1}{W}", "Creature — Rabbit Warrior", """
        Ravenous (This creature enters with X +1/+1 counters on it. If X is 5 or more, draw a card when it enters.)
        Whenever this creature attacks, create a number of 1/1 white Rabbit creature tokens equal to this creature's power.
    """, "1/2")

    // CR 702.156a
    @Test
    fun theHareGrowsAndBringsFriends() = scenario {
        stock()
        turn(number = 3)
        alice.battlefield(*Array(7) { "Plains" })
        alice.hand(hare)
        alice.casts(hare, x = 5)
        playOut()
        expect { hare.power shouldBe 6 }
        assertEquals(1, state.player(alice.id).hand.size)
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        alice.attacks(hare, defender = "bob")
        playOut()
        expect { alice.battlefield.names.count { it == "Rabbit Token" } shouldBe 6 }
    }

    private val bruin = Cards.invent("Bruin Aberration", "{2}{G}", "Creature — Bear Mutant", """
        Trample
        At the beginning of combat on your turn, mill a card and choose an opponent at random. This creature attacks that player this combat if able. Until end of turn, this creature gains indestructible and gets +1/+1 for each card type among cards in your graveyard.
    """, "3/3")

    // CR 508.1d: it must attack the player chosen at random (here the second opponent), no one else, nor stay home
    @Test
    fun theBruinAttacksTheOpponentChosenAtRandom() = scenario(players = 3) {
        alice.library("Island", "Island")
        alice.graveyard(slay)
        alice.battlefield(bruin)
        random(Answer.DieRolls(listOf(2)))
        advanceTo(TurnStep.BeginningOfCombat)
        allPass()
        expect { bruin.power shouldBe 5; bruin hasKeyword Keyword.Indestructible }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks() }
        assertFails { alice.attacks(bruin, defender = "bob") }
        alice.attacks(bruin, defender = "carol")
        assertEquals(TargetRef.Player(carol.id), state.combat!!.attackers.single().target)
    }

    private val vela = Cards.invent("Marquee Vela", "{3}{R}", "Legendary Creature — Human Warlock", """
        Haste
        When Marquee Vela enters, creatures target player controls can't block this turn.
        At the beginning of your upkeep, exile the top card of your library face down. You may look at and play that card this turn.
    """, "3/3")

    // CR 611.2c: also a creature that comes under that player's control later in the turn
    @Test
    fun velasAudienceCantBlock() = scenario {
        alice.hand(vela)
        alice.battlefield(runner)
        bob.battlefield(ox)
        alice.castsWithoutCosts(vela)
        playOut("bob")
        attack(alice, vela, defender = "bob")
        while (state.turn.step != TurnStep.DeclareBlockers && state.priority.holder != null) allPass()
        if (state.turn.step == TurnStep.DeclareBlockers && state.priority.holder == null) assertFails { bob.blocks(ox to vela) }
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 17 }
    }

    // CR 406.3, 400.7: played on the turn it is exiled, not on a later one; only its player sees it
    @Test
    fun velasEncoreIsPlayedThisTurnOnly() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(vela)
        alice.library("Mountain", runner, "Island", "Island")
        bob.library("Island", "Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.exile.size shouldBe 1 }
        fun playable() = arcanum.engine.Engine.options(state, alice.id).any { it is Input.PlayLand }
        assertTrue(playable())
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        // this turn's card only: the one of turn 3 stays in exile
        expect { alice.exile.size shouldBe 2 }
        assertEquals(1, arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.PlayLand>().count { state.obj(it.card)?.zone == arcanum.api.Zone.Exile })
    }
}
