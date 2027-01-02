package arcanum.engine.sets.reaudit

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 77 (from an independent review), played: the one "defending player" of several attacked (CR 508.5a), targets and modes that depend on each other
 * for triggered abilities and spliced cards (CR 603.3d, 700.2b, 702.47b), a creature's first attack or damage of a turn whoever it is on (CR 603.2), a copy effect that lasts
 * while you control its source (CR 611.2b, 613.1b), actions that can't be simultaneous in turn order (CR 608.2f), tokens for a player who left (CR 800.4b) and which shield
 * prevents damage (CR 616.1e). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr77ScenariosTest {
    private val bear = Cards.invent("Brook Bear C77", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Stone Ogre C77", "{2}{G}", "Creature — Ogre", "", "3/3")
    private val dragon = Cards.invent("Cliff Dragon C77", "{4}{R}", "Creature — Dragon", "Flying", "5/5")
    private val relic = Cards.invent("Dull Relic C77", "{2}", "Artifact", "")

    private fun Scenario.libraries(count: Int = 8) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.life(player: ScenarioPlayer) = state.player(player.id).life
    private fun Scenario.declares(vararg attacks: Pair<String, ScenarioPlayer>) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, attacks.map { (name, player) -> Attack(card(name), TargetRef.Player(player.id)) }))
    }

    // ---- 1. A token created attacking is attacking as it enters (CR 508.4, 603.4)

    private val ambusher = Cards.invent("Vault Ambusher C77", "{2}{R}", "Creature — Goblin Rogue", "When this creature enters, if it's attacking, each opponent loses 2 life.", "2/2")
    private val doubler = Cards.invent("Mirror Rider C77", "{2}{R}", "Creature — Human Knight",
        "Whenever this creature attacks, create a tapped and attacking token that's a copy of another target attacking creature.", "2/2")

    @Test
    fun aTokenCreatedAttackingIsAttackingAsItEnters() = scenario(players = 3) {
        libraries()
        alice.battlefield(ambusher, doubler)
        declares(ambusher to bob, doubler to bob)
        playOut(ambusher, "carol")
        assertEquals(3, state.combat!!.attackers.size)
        assertEquals(listOf(20, 18, 18), players.map { life(it) })
    }

    // ---- 2. One defending player of several (CR 508.5a, 802.2a)

    private val toll = Cards.invent("Toll of War C77", "{2}{B}", "Enchantment", "Whenever you attack, defending player loses 2 life and you gain 2 life.")

    @Test
    fun theAbilitysControllerChoosesTheDefendingPlayer() = scenario(players = 3) {
        libraries()
        alice.battlefield(toll, bear, ogre)
        declares(bear to bob, ogre to carol)
        playOut()
        val d = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(bob.id, carol.id), d.options.toSet())
        answer(Answer.Player(carol.id))
        playOut()
        assertEquals(listOf(22, 20, 18), players.map { life(it) })
    }

    @Test
    fun theOnlyDefendingPlayerIsntAskedFor() = scenario(players = 3) {
        libraries()
        alice.battlefield(toll, bear, ogre)
        declares(bear to carol, ogre to carol)
        playOut()
        assertNull(pending)
        assertEquals(listOf(22, 20, 18), players.map { life(it) })
    }

    // ---- 3. A first target that leaves none for the next can't be chosen (CR 603.3d, 601.2c)

    private val prowler = Cards.invent("Cinderlane Prowler C77", "{2}{R}", "Creature — Human Rogue",
        "Whenever this creature deals combat damage to a player, choose target opponent. Destroy target artifact that player controls.", "2/2")

    @Test
    fun anOpponentWithoutAnArtifactIsntOfferedForTheTrigger() = scenario(players = 3) {
        libraries()
        alice.battlefield(prowler)
        carol.battlefield(relic)
        declares(prowler to bob)
        while (state.turn.step != TurnStep.CombatDamage && pending == null) if (state.priority.holder == null) declareNone() else passPriority()
        if (pending is Decision.Targets) {
            assertEquals(listOf<TargetRef>(TargetRef.Player(carol.id)), decision<Decision.Targets>().options)
            answer(Answer.Targets(listOf(target("carol"))))
        }
        playOut(relic)
        expect { relic.zone shouldBe Zone.Graveyard }
    }

    // ---- 4, 5. Modes judged by their targets together (CR 700.2a, 700.2b, 603.3c), and a spliced card's text (CR 702.47b)

    private val verdict = Cards.invent("Verdict of the Low Court C77", "{1}{R}", "Sorcery",
        "Choose one —\n• Choose target opponent. Destroy target artifact that player controls.\n• Draw a card.")
    private val arbiter = Cards.invent("Mossgate Arbiter C77", "{2}{G}", "Creature — Elf Warrior",
        "When this creature enters, choose one —\n• Target creature fights another target creature.\n• You gain 4 life.", "2/2")
    private val calm = Cards.invent("Still Calm C77", "{W}", "Instant — Arcane", "You gain 3 life.")
    private val quarrel = Cards.invent("Kindred Quarrel C77", "{1}{R}", "Instant — Arcane",
        "Choose target opponent. Destroy target artifact that player controls.\nSplice onto Arcane {1}{R} " +
            "(As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")

    @Test
    fun aModeWhoseSecondTargetDependsOnItsFirstCanBeChosen() = listOf(true, false).forEach { there ->
        scenario(players = 3) {
            libraries()
            alice.battlefield("Mountain", "Mountain")
            alice.hand(verdict)
            if (there) carol.battlefield(relic)
            perform(Input.Cast(alice.id, card(verdict)))
            assertEquals(listOf(there, true), decision<Decision.Modes>().options.map { it.available })
        }
    }

    @Test
    fun aLoneCreatureCantBeChosenToFight() = scenario(players = 3) {
        libraries()
        alice.hand(arbiter)
        alice.castsWithoutCosts(arbiter)
        resolve()
        assertEquals(listOf(false, true), decision<Decision.Modes>().options.map { it.available })
        answer(Answer.Modes(listOf(1)))
        playOut()
        assertEquals(24, life(alice))
    }

    @Test
    fun aCardWhoseSecondTargetDependsOnItsFirstIsOfferedForSplicing() = scenario(players = 3) {
        libraries()
        alice.battlefield("Plains", "Mountain", "Mountain")
        carol.battlefield(relic)
        alice.hand(calm, quarrel)
        perform(Input.Cast(alice.id, card(calm)))
        answer(Answer.YesNo(true))
        playOut("carol", relic)
        expect {
            relic.zone shouldBe Zone.Graveyard
            alice.life shouldBe 23
        }
    }

    // ---- 6. The first attack, and the first damage, of a creature in a turn (CR 603.2)

    private val marshal = Cards.invent("Dawnwing Captain C77", "{2}{R}{W}", "Creature — Angel",
        "Flying, haste\nWhenever this creature attacks for the first time each turn, untap all creatures you control. After this phase, there is an additional combat phase.", "3/3")
    private val reader = Cards.invent("Tide Reader C77", "{2}{U}", "Creature — Merfolk",
        "Flying\nWhenever this creature deals combat damage to a player for the first time each turn, draw a card.", "1/1")

    private fun Scenario.toNextCombat() {
        var guard = 60
        while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) if (pending != null) playOut() else if (state.priority.holder == null) declareNone() else passPriority()
        allPass()
    }

    @Test
    fun anAttackOnAnotherPlayerIsntItsFirst() = scenario(players = 3) {
        libraries()
        alice.battlefield(marshal, reader)
        declares(marshal to bob, reader to bob)
        playOut()
        toNextCombat()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        assertEquals(1, state.player(alice.id).hand.size)
        declares(marshal to carol, reader to carol)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        toNextCombat()
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
        assertEquals(listOf(20, 16, 16), players.map { life(it) })
        assertEquals(1, state.player(alice.id).hand.size)
    }

    // Each creature has a first attack of its own, also those that attack together
    private val drums = Cards.invent("Vanguard Drums C77", "{2}{W}", "Enchantment", "Whenever a creature you control attacks for the first time each turn, you gain 1 life.")

    @Test
    fun eachCreatureHasAFirstAttack() = scenario(players = 3) {
        libraries()
        alice.battlefield(drums, bear, ogre)
        declares(bear to bob, ogre to bob)
        playOut()
        assertEquals(22, life(alice))
    }

    // ---- 7. "For as long as you control this creature", controlled by an effect (CR 611.2b, 613.1b)

    private val theft = Cards.invent("Quiet Theft C77", "{2}{U}", "Sorcery", "Gain control of target creature.")
    private val brief = Cards.invent("Brief Theft C77", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")
    private val warden = Cards.invent("Mimic Warden C77", "{3}{U}", "Creature — Shapeshifter",
        "{2}{U}: Each Bear you control becomes a copy of target creature for as long as you control this creature.", "2/3")

    private fun Scenario.names(player: ScenarioPlayer) = view().let { v -> state.battlefield.filter { v[it]?.controller == player.id }
        .mapNotNull { v[it]!!.characteristics?.takeIf { c -> arcanum.api.CardType.Creature in c.types }?.name }.sorted() }

    @Test
    fun aCopyEffectLastsWhileAnEffectGivesYouItsSource() = scenario(players = 3) {
        turn(6, active = carol)
        libraries()
        alice.battlefield(warden)
        bob.battlefield(dragon)
        carol.battlefield(bear, ogre, "Island", "Island", "Island")
        carol.hand(theft)
        bob.hand(brief)
        carol.castsWithoutCosts(theft, target = warden)
        resolve()
        carol.activates(warden, target = dragon)
        playOut()
        assertEquals(listOf(dragon, warden, ogre), names(carol))
        assertTrue(view()[card(bear)]!!.characteristics!!.hasKeyword(Keyword.Flying))
        // another effect takes the Warden: it is over, and doesn't begin again
        bob.castsWithoutCosts(brief, target = warden)
        playOut()
        assertEquals(listOf(bear, ogre), names(carol))
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        assertEquals(listOf(bear, ogre, warden).sorted(), names(carol))
    }

    // ---- 8. "For each permanent exiled this way, its controller reveals …": in turn order, and as the spell's controller chooses for one player's (CR 608.2f)

    private val shapes = Cards.invent("Shifting Shapes C77", "{5}{U}", "Sorcery", "Exile up to one target artifact, up to one target creature, and/or up to one target land. " +
        "For each permanent exiled this way, its controller reveals cards from the top of their library until they reveal a card that shares a card type with it, puts that card onto " +
        "the battlefield, then shuffles.")
    private val listener = Cards.invent("Scrap Listener C77", "{1}{U}", "Creature — Vedalken", "Whenever another artifact enters, you gain 5 life.", "1/1")

    @Test
    fun theActivePlayersPermanentIsReplacedFirst() = scenario(players = 3) {
        alice.battlefield(bear)
        carol.battlefield(relic)
        alice.library(listener)
        bob.library("Island")
        carol.library(relic)
        alice.hand(shapes)
        alice.castsWithoutCosts(shapes, targets = listOf(relic, bear))
        playOut()
        expect { listener.zone shouldBe Zone.Battlefield }
        assertEquals(25, life(alice))
    }

    @Test
    fun theSpellsControllerOrdersOnePlayersPermanents() = listOf(true, false).forEach { creatureFirst ->
        scenario(players = 3) {
            bob.battlefield(relic, bear)
            bob.library(listener, relic, relic, "Island")
            alice.library("Island")
            alice.hand(shapes)
            alice.castsWithoutCosts(shapes, targets = listOf(relic, bear))
            playOut()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(alice.id, d.player)
            assertEquals(setOf(card(relic, zone = Zone.Exile), card(bear, zone = Zone.Exile)), d.options.toSet())
            alice.chooses(if (creatureFirst) bear else relic)
            playOut()
            assertNull(pending)
            expect { listener.zone shouldBe Zone.Battlefield }
            // the artifact enters while the Listener is there only when the creature was first
            assertEquals(if (creatureFirst) 25 else 20, life(bob))
        }
    }

    // ---- 9. Tokens that would be a departed player's (CR 800.4b)

    private val pilferer = Cards.invent("Sly Pilferer C77", "{3}{U}", "Creature — Human Pirate",
        "Flash\nWhen this creature enters, each token that would be created under an opponent's control this turn is created under your control instead.", "2/2")
    private val muster = Cards.invent("Muster the Watch C77", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val bells = Cards.invent("Watch Bells C77", "{1}{W}", "Enchantment", "Whenever a creature enters, you gain 1 life.")

    @Test
    fun noTokenIsCreatedForAPlayerWhoLeft() = listOf(true, false).forEach { leaves ->
        scenario(players = 3) {
            turn(5, active = bob)
            libraries()
            alice.hand(pilferer)
            bob.hand(muster)
            carol.battlefield(bells)
            alice.castsWithoutCosts(pilferer)
            playOut()
            if (leaves) perform(Input.Concede(alice.id))
            bob.castsWithoutCosts(muster)
            playOut()
            assertEquals(if (leaves) 0 else 2, state.battlefield.count { state.obj(it)!!.isToken })
            assertEquals(if (leaves) 21 else 23, life(carol))
        }
    }

    // ---- 10. Which shield prevents the damage (CR 616.1e, 615.7)

    private val light = Cards.invent("Warding Light C77", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
    private val single = Cards.invent("Singled Out C77", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn by a source of your choice.")
    private val sparker = Cards.invent("Spark Engine C77", "{3}", "Artifact", "{T}: This artifact deals 3 damage to any target.")

    @Test
    fun theDamagedPlayerChoosesWhichShieldIsUsed() = scenario(players = 3) {
        libraries()
        bob.battlefield(sparker)
        alice.hand(light, single)
        alice.castsWithoutCosts(light)
        playOut()
        alice.castsWithoutCosts(single)
        playOut()
        if (pending is Decision.ChooseObjects) alice.chooses(sparker)
        alice.passes()
        bob.activates(sparker, target = "alice")
        playOut()
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, d.player)
        assertEquals(2, d.options.size)
        answer(Answer.Replacement(d.options.first { o -> (o.source as? ObjectId.Card)?.let { state.current(it.card) }?.let(::nameOf) == single }.index))
        playOut()
        assertEquals(20, life(alice))
        assertEquals(listOf(3), state.effects.values.mapNotNull { it.amountLeft }.filter { it > 0 })
    }
}
