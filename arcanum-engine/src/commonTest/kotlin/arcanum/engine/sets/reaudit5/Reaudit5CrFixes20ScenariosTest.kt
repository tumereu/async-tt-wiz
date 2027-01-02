package arcanum.engine.sets.reaudit5

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.EventRole
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 5 batch 20 (push 2026-12-22): the city's blessing (CR 702.131), ending the turn (CR 725), the
 * initiative (CR 727), controlling another player (CR 724) and merged permanents leaving the battlefield (CR 731.3). Each scenario fails
 * before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit5CrFixes20ScenariosTest {
    private val bear = Cards.invent("Thicket Bear C20", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravel Ogre C20", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island") }

    // ---- 2. Any number of players have the city's blessing (CR 702.131a, c)

    private val insight = Cards.invent("Gilded Insight C20", "{2}{U}", "Sorcery", """
        Ascend (If you control ten or more permanents, you get the city's blessing for the rest of the game.)
        Draw two cards. If you have the city's blessing, draw three cards instead.
    """)

    // CR 702.131c: Alice gets the city's blessing from her spell; Bob, who has it already, keeps it with fewer than ten permanents
    @Test
    fun theCitysBlessingIsNotTakenFromOthers() = scenario(players = 3) {
        alice.battlefield(*Array(10) { "Island" })
        alice.hand(insight)
        libraries()
        change(arcanum.engine.change.Changes.designation(bob.id, Designation.CitysBlessing, true))
        alice.casts(insight)
        playOut()
        assertEquals(3, state.player(alice.id).hand.size)
        assertEquals(listOf(true, true, false), players.map { Designation.CitysBlessing in state.player(it.id).designations })
    }

    // CR 702.131a: on a sorcery ascend is a spell ability: nothing while it is on the Stack, and nine permanents as it resolves are too few
    @Test
    fun ascendOnASorceryCountsAsItResolves() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Island" })
        alice.battlefield(bear)
        alice.hand(insight)
        bob.hand(slay)
        libraries()
        alice.casts(insight)
        assertTrue(Designation.CitysBlessing !in state.player(alice.id).designations, "not while the spell is on the Stack")
        bob.castsWithoutCosts(slay, target = bear)
        playOut()
        assertEquals(2, state.player(alice.id).hand.size)
        assertTrue(Designation.CitysBlessing !in state.player(alice.id).designations)
    }

    private val claim = Cards.invent("Bold Claim C20", "{W}", "Instant", "You take the initiative.")

    // CR 727.3: only one player has the initiative. Not a fix
    @Test
    fun theInitiativeIsStillTakenFromItsHolder() = scenario(players = 3) {
        alice.hand(claim)
        change(arcanum.engine.change.Changes.designation(bob.id, Designation.Initiative, true))
        alice.castsWithoutCosts(claim)
        playOut()
        assertEquals(listOf(true, false, false), players.map { Designation.Initiative in state.player(it.id).designations })
    }

    // ---- 4. What triggers while the turn is being ended goes on the Stack in the cleanup step (CR 725.1c, f)

    private val spite = Cards.invent("Spiteful Bond C20", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        When this Aura is put into a graveyard from the battlefield, destroy target creature with toughness 2 or less.
    """)
    private val swell = Cards.invent("Sudden Swell C20", "{G}", "Instant", "Target creature gets +2/+2 until end of turn.")
    private val verdict = Cards.invent("Closing Verdict C20", "{3}{W}{W}", "Sorcery", "Destroy target creature. End the turn.")

    // CR 725.1c, d, f: the Aura is put into the graveyard as state-based actions are checked during the process: its trigger goes on the Stack in
    // the cleanup step, once "until end of turn" effects have ended: the Bear is 2/2 again and can be destroyed; then another cleanup step
    @Test
    fun triggersDuringTheProcessWaitForTheCleanupStep() = scenario(players = 3) {
        alice.battlefield(bear)
        alice.hand(swell, verdict)
        bob.battlefield(ogre, spite)
        attach(spite, ogre)
        libraries()
        alice.castsWithoutCosts(swell, target = bear)
        playOut()
        expect { bear.toughness shouldBe 4 }
        alice.castsWithoutCosts(verdict, target = ogre)
        allPass()
        assertEquals(TurnStep.Cleanup, state.turn.step)
        assertEquals(1, state.turn.number)
        expect { bear.toughness shouldBe 2 }
        (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(bear)))) }
        assertEquals(1, state.stack.size)
        assertEquals(alice.id, state.priority.holder)
        allPass()
        expect { alice.graveyard has bear }
        allPass()
        assertEquals(2, state.turn.number)
    }

    // CR 725.1c: no player got priority in the main phase, so the mana left in Alice's pool is gone in the cleanup step
    @Test
    fun nobodyGetsPriorityBeforeTheCleanupStep() = scenario(players = 3) {
        alice.battlefield(bear, "Island")
        alice.hand(verdict)
        bob.battlefield(ogre, spite)
        attach(spite, ogre)
        libraries()
        alice.activates("Island")
        alice.castsWithoutCosts(verdict, target = ogre)
        allPass()
        assertEquals(TurnStep.Cleanup, state.turn.step)
        assertEquals(emptyList(), state.player(alice.id).manaPool)
    }

    // ---- 6. The initiative without an active player (CR 727.4, 800.4j)

    // CR 727.4: Alice left during her turn; as Carol, who has the initiative, leaves, the next player in turn order after Alice takes it: Bob
    @Test
    fun theInitiativeGoesToTheNextPlayerAfterTheActivePlayerWhoLeft() = scenario(players = 4) {
        change(arcanum.engine.change.Changes.designation(carol.id, Designation.Initiative, true))
        perform(Input.Concede(alice.id))
        perform(Input.Concede(carol.id))
        assertEquals(listOf(bob.id), players.map { it.id }.filter { Designation.Initiative in state.player(it).designations })
    }

    // ---- 7. The controller sees what the controlled player looks at (CR 724.4)

    private val gambit = Cards.invent("Puppet Gambit C20", "{1}{U}", "Sorcery", "You control target opponent during their next turn.")
    private val lens = Cards.invent("Scrying Lens C20", "{1}", "Artifact", "{1}, {T}: Look at the top card of your library.")

    @Test
    fun theControllerSeesWhatTheControlledPlayerLooksAt() = scenario(players = 3) {
        alice.hand(gambit)
        bob.battlefield(lens)
        libraries()
        bob.library(bear, ogre)
        alice.castsWithoutCosts(gambit, target = "bob")
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(alice.id, Host.decider(state, bob.id))
        val top = state.objOrThrow(state.player(bob.id).library.first()).card
        val before = state.deepCopy()
        val from = applied.size
        bob.activatesWithoutCosts(lens)
        allPass()
        val changes: List<Change> = applied.drop(from)
        assertTrue(top in Host.revealed(before, changes, alice.id))
        assertTrue(top in Host.revealed(before, changes, bob.id))
        assertTrue(top !in Host.revealed(before, changes, carol.id))
    }

    // ---- 8. "During their next combat phase" is one combat phase (CR 724.2, 500.8)

    private val veins = Cards.invent("Secret of Reins C20", "{U}{U}{U}{U}", "Sorcery", """
        As an additional cost to cast this spell, you may waterbend {10}.
        You control target opponent during their next combat phase. If this spell's additional cost was paid, you control that player during their next turn instead. (You see all cards that player could see and make all decisions for them.)
        Exile Secret of Reins C20.
    """)
    private val charge = Cards.invent("Renewed Charge C20", "{2}{R}", "Sorcery", "Untap one or two target creatures. After this phase, there is an additional combat phase.")

    // CR 724.2: Alice decides Bob's first combat phase; the additional one later that turn is his own again
    @Test
    fun anAdditionalCombatPhaseIsNotControlled() = scenario(players = 3) {
        alice.hand(veins)
        bob.battlefield(bear)
        bob.hand(charge)
        libraries()
        alice.castsWithoutCosts(veins, target = "bob")
        playOut()
        assertEquals(null, state.control)
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        assertEquals(alice.id, Host.decider(state, bob.id))
        assertEquals(listOf(bob.id, alice.id, true), state.control?.let { listOf(it.player, it.controller, it.combatOnly) })
        assertEquals(carol.id, Host.decider(state, carol.id))
        advanceTo(TurnStep.PostcombatMain, turn = 2)
        assertEquals(bob.id, Host.decider(state, bob.id))
        assertEquals(null, state.control)
        bob.castsWithoutCosts(charge, targets = listOf(bear))
        playOut()
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        assertEquals(bob.id, Host.decider(state, bob.id))
    }

    // CR 724.2: resolving in Bob's postcombat main phase with an additional combat phase to come, the control is for that one, his next, and it
    // is over after it
    @Test
    fun anAdditionalCombatPhaseStillToComeIsTheNextOne() = scenario(players = 3) {
        turn(2, active = bob, step = TurnStep.PostcombatMain)
        alice.hand(veins)
        bob.battlefield(bear)
        bob.hand(charge)
        libraries()
        bob.castsWithoutCosts(charge, targets = listOf(bear))
        playOut()
        alice.castsWithoutCosts(veins, target = "bob")
        playOut()
        assertEquals(bob.id, Host.decider(state, bob.id))
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        assertEquals(alice.id, Host.decider(state, bob.id))
        advanceTo(TurnStep.BeginningOfCombat, turn = 5)
        assertEquals(bob.id, state.turn.active)
        assertEquals(bob.id, Host.decider(state, bob.id))
    }

    // CR 724.2: Bob's turn ended before its combat phase: the control waits for the next combat phase he has
    @Test
    fun aTurnWithoutCombatDoesNotUseTheControlUp() = scenario(players = 3) {
        alice.hand(veins)
        bob.hand(verdict)
        bob.battlefield(ogre)
        libraries()
        alice.castsWithoutCosts(veins, target = "bob")
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(verdict, target = ogre)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        assertEquals(bob.id, Host.decider(state, bob.id))
        advanceTo(TurnStep.BeginningOfCombat, turn = 5)
        assertEquals(alice.id, Host.decider(state, bob.id))
        advanceTo(TurnStep.PostcombatMain, turn = 5)
        assertNull(state.turn.controlled)
    }

    // ---- 10, 11. A merged permanent leaves the battlefield (CR 731.3)

    private val mauler = Cards.invent("Mossback Mauler C20", "{3}{G}", "Creature — Beast", "Mutate {G}", "4/4")
    private val summon = Cards.invent("Wisp Calling C20", "{W}", "Sorcery", "Create a 1/1 white Spirit creature token.")
    private val slay = Cards.invent("Plain Slaying C20", "{1}{B}", "Instant", "Destroy target creature.")

    /** [player]'s Mauler, cast for its mutate cost, merges with their [target], [where]. */
    private fun Scenario.merges(player: ScenarioPlayer, target: String, where: String) {
        val way = CastWay(alternative = view()[card(mauler)]!!.characteristics!!.abilities.first { inst ->
            (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost } == true }.origin)
        player.casts(mauler, way = way, target = target)
        allPass()
        assertIs<Decision.ChooseOption>(pending)
        answer(Answer.Option(where))
    }

    private val leyline = Cards.invent("Hollow Leyline C20", "{2}{B}{B}", "Enchantment", "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")
    private val dauthi = Cards.invent("Voidwalk Stalker C20", "{B}{B}", "Creature — Rogue", "If a card would be put into an opponent's graveyard from anywhere, instead exile it with a void counter on it.", "3/2")
    private val mourner = Cards.invent("Wake Keeper C20", "{1}{W}", "Creature — Human Cleric", "Whenever a creature dies, you gain 1 life.", "1/1")

    private fun Scenario.spiritOverMauler() {
        alice.battlefield("Forest")
        alice.hand(summon, mauler)
        alice.castsWithoutCosts(summon)
        playOut()
        merges(alice, "Spirit Token", Mutate.UNDER)
        assertTrue(state.objOrThrow(card(mauler)).isToken)
    }

    // CR 731.3e: the merged permanent is a token: it dies (its token goes to the graveyard), and the Mauler card is exiled instead
    @Test
    fun theCardUnderATokenIsExiledInstead() = scenario(players = 3) {
        bob.battlefield(leyline, mourner)
        bob.hand(slay)
        spiritOverMauler()
        bob.castsWithoutCosts(slay, target = "Spirit Token")
        playOut()
        expect {
            alice.exile has mauler
            alice.graveyard lacks mauler
            bob.life shouldBe 21
        }
    }

    // CR 731.3e, 122.1: moved by the replacement effect as it says, with its counter
    @Test
    fun theCardUnderATokenIsExiledWithItsCounter() = scenario(players = 3) {
        bob.battlefield(dauthi)
        bob.hand(slay)
        spiritOverMauler()
        bob.castsWithoutCosts(slay, target = "Spirit Token")
        playOut()
        val exiled = state.objOrThrow(card(mauler, zone = Zone.Exile))
        assertEquals(listOf<Pair<CounterKind, Int>>(CounterKind.Named("void") to 1), exiled.counters.map { it.kind to it.count })
    }

    // CR 731.3e: a merged permanent that isn't a token moves as one: both cards are exiled, and no creature died. Not a fix
    @Test
    fun aMergedPermanentOfCardsIsExiledWhole() = scenario(players = 3) {
        bob.battlefield(leyline, mourner)
        bob.hand(slay)
        alice.battlefield("Forest", bear)
        alice.hand(mauler)
        merges(alice, bear, Mutate.ON_TOP)
        bob.castsWithoutCosts(slay, target = mauler)
        playOut()
        expect {
            alice.exile has mauler
            alice.exile has bear
            bob.life shouldBe 20
        }
    }

    private val tender = Cards.invent("Grave Tender C20", "{1}{B}", "Creature — Human Cleric", "Whenever a creature card is put into your graveyard from anywhere, you gain 1 life.", "2/2")

    // CR 731.3, 713.8 (its example): one creature dies; two creature cards are put into the graveyard
    @Test
    fun eachCardOfAMergedPermanentIsPutIntoTheGraveyard() = scenario(players = 3) {
        alice.battlefield("Forest", bear, tender)
        alice.hand(mauler)
        bob.battlefield(mourner)
        bob.hand(slay)
        merges(alice, bear, Mutate.ON_TOP)
        bob.castsWithoutCosts(slay, target = mauler)
        playOut()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 21
        }
    }

    // CR 731.3, 603.2c: each ability that triggered is about its own card
    @Test
    fun eachTriggerIsAboutItsOwnCard() = scenario(players = 3) {
        alice.battlefield("Forest", bear, tender)
        alice.hand(mauler)
        bob.hand(slay)
        merges(alice, bear, Mutate.ON_TOP)
        bob.castsWithoutCosts(slay, target = mauler)
        allPass()
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        val about = state.stack.map { id -> state.stackItems.getValue(id).event!!.objects.single { it.role == EventRole.After }.ids }
        assertEquals(setOf(listOf(card(bear)), listOf(card(mauler))), about.toSet())
        assertEquals(2, about.size)
        playOut()
    }

    // CR 731.3: a token among the components is no card; the Mauler card is one
    @Test
    fun aTokenOverACardIsOneCard() = scenario(players = 3) {
        alice.battlefield(tender)
        bob.hand(slay)
        spiritOverMauler()
        bob.castsWithoutCosts(slay, target = "Spirit Token")
        playOut()
        expect { alice.life shouldBe 21 }
    }
}
