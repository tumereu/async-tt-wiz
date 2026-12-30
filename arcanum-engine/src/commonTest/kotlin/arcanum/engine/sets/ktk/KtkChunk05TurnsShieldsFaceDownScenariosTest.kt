package arcanum.engine.sets.ktk

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 05: extra turns skipped and given, damage from a chosen source prevented and dealt back, face-down creatures looked at, a creature
 * returned at random for a while, and one that returns attacking on the next turn. */
class KtkChunk05TurnsShieldsFaceDownScenariosTest {
    private val ogre = Cards.invent("Duskfen Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val imp = Cards.invent("Duskfen Imp", "{1}{B}", "Creature — Imp", "", "2/2")
    private val sleeper = Cards.invent("Duskfen Sleeper", "{4}{G}", "Creature — Beast", "Morph {2}{G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "5/5")
    private val sands = Cards.invent("Duskfen Sands", "{U}", "Sorcery", "Take an extra turn after this one.")
    private val gift = Cards.invent("Duskfen Gift", "{U}", "Sorcery", "Target player takes two extra turns after this one.")
    private val conclusion = Cards.invent("Duskfen Conclusion", "{U}", "Instant", "End the turn.")
    private val unmaking = Cards.invent("Duskfen Unmaking", "{B}", "Instant", "Destroy target permanent.")
    private val dismissal = Cards.invent("Duskfen Dismissal", "{U}", "Instant", "Return target permanent to its owner's hand.")
    private val spike = Cards.invent("Duskfen Spike", "{R}", "Instant", "Duskfen Spike deals 4 damage to any target.")
    private val certainty = Cards.invent("Duskfen Certainty", "{R}", "Instant", "Damage can't be prevented this turn.")

    private val keel = Cards.invent("Keel of Unspent Hours", "{5}", "Legendary Artifact",
        "If a player would begin an extra turn, that player skips that turn instead.\n" +
            "If Keel of Unspent Hours would be put into a graveyard from the battlefield, instead exile it and take an extra turn after this one.")
    private val rebuke = Cards.invent("Turning Palm Rebuke", "{R}{W}", "Instant",
        "The next time a source of your choice would deal damage to you this turn, prevent that damage. If damage is prevented this way, " +
            "Turning Palm Rebuke deals that much damage to that source's controller.")
    private val lens = Cards.invent("Lens of Candor", "{1}", "Artifact",
        "You may look at the top card of your library and at face-down creatures you don't control any time.")
    private val whisperer = Cards.invent("Haze Whisperer", "{1}{G}", "Creature — Human Shaman", "{1}{U}: Look at target face-down creature.", "2/2")
    private val regent = Cards.invent("Zerai Lich Regent", "{3}{B}{G}{U}", "Creature — Zombie Wizard",
        "At the beginning of your upkeep, you may pay {2}{B}. If you do, return a creature card at random from your graveyard to the battlefield. " +
            "It gains flying, trample, and haste. Exile that card at the beginning of your next end step. " +
            "If it would leave the battlefield, exile it instead of putting it anywhere else.", "4/4")
    private val shoreback = Cards.invent("Ambling Shoreback", "{3}{G}{G}", "Creature — Turtle",
        "Islandwalk (This creature can't be blocked as long as defending player controls an Island.)\n" +
            "Whenever this creature attacks, exile it. Return it to the battlefield under your control tapped and attacking at the beginning of the " +
            "declare attackers step on your next turn.", "5/9")
    private val groundfinder = Cards.invent("Duskfen Groundfinder", "{2}{R}", "Creature — Goblin",
        "When this creature enters, create a Lander token. At the beginning of the end step on your next turn, sacrifice that token. (It's an artifact with \"{2}, {T}, Sacrifice this token: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.\")", "2/2")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.activeAt(turns: IntRange): List<PlayerId> = turns.map { n -> advanceTo(TurnStep.Upkeep, turn = n); state.turn.active }

    /** [player] casts [spell] now, whoever has priority, and everything resolves. */
    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String? = null) {
        player.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    // ---- Extra turns

    // CR 614.10, 500.7, 500.11: Alice's own extra turn and both of the ones she gives Carol never begin; the turn order goes on from her turn
    @Test
    fun keelSkipsEveryPlayersExtraTurns() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        alice.hand(sands, gift)
        play(alice, sands)
        play(alice, gift, "carol")
        assertEquals(listOf(bob.id, carol.id, alice.id), activeAt(2..4))
    }

    // CR 614.1a, 614.6: destroyed in Bob's turn, it is exiled, and its controller, not the player who destroyed it, takes the extra turn after this
    // one; with the Keel gone nothing skips it. CR 500.7: then the order goes on from Bob's turn
    @Test
    fun keelsControllerTakesTheExtraTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        bob.hand(unmaking)
        turn(2, active = bob)
        play(bob, unmaking, keel)
        expect {
            keel.zone shouldBe Zone.Exile
        }
        assertEquals(listOf(alice.id), state.turn.extraTurns)
        assertEquals(listOf(alice.id, carol.id, alice.id), activeAt(3..5))
    }

    // CR 109.5: "you" is the Keel's controller, Carol, not its owner
    @Test
    fun aStolenKeelGivesTheTurnToItsController() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(keel), duration = Duration.Indefinitely)
        bob.hand(unmaking)
        turn(2, active = bob)
        play(bob, unmaking, keel)
        assertEquals(listOf(carol.id, carol.id, alice.id), activeAt(3..5))
    }

    // CR 614.1a: returned to a hand it isn't put into a graveyard: no exile, no turn
    @Test
    fun aReturnedKeelGivesNoTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        bob.hand(dismissal)
        turn(2, active = bob)
        play(bob, dismissal, keel)
        expect { alice.hand has keel }
        assertEquals(listOf(carol.id, alice.id), activeAt(3..4))
    }

    // CR 704.5j: the legend rule puts one of two into the graveyard: exiled instead, an extra turn comes, and the Keel that stayed skips it
    @Test
    fun theKeelThatStaysSkipsTheOthersTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        alice.hand(keel)
        alice.castsWithoutCosts(keel)
        allPass()
        answer(Answer.Keep(decision<Decision.LegendRule>().among.first()))
        assertEquals(1, state.battlefield.size)
        assertEquals(1, state.exile.size)
        assertEquals(listOf(alice.id), state.turn.extraTurns)
        assertEquals(listOf(bob.id, carol.id, alice.id), activeAt(2..4))
    }

    // CR 616.1, 616.1e, 614.10a: a skip of Bob's next turn would skip the extra turn too: he chooses, and satisfied by it, his own next turn is taken
    @Test
    fun aSkipOfTheNextTurnIsUsedUpByTheSkippedExtraTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(keel)
        state._turn = state.turn.copy(extraTurns = listOf(bob.id), skippedTurns = listOf(bob.id))
        advanceTo(TurnStep.End)
        allPass()
        assertEquals(bob.id, pending?.player)
        answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first { it.text == "Skip your next turn" }.index))
        assertEquals(listOf(bob.id, carol.id), activeAt(2..3))
        assertEquals(emptyList(), state.turn.skippedTurns)
    }

    // ---- Damage from a chosen source

    // CR 615.5: the damage back comes at once, without the stack, to the source's controller; CR 615.8: the next damage of that source is dealt;
    // CR 609.7a: only the source chosen as the spell resolved
    @Test
    fun rebukeDealsThePreventedDamageBackAtOnce() = scenario(players = 3) {
        libraries()
        alice.hand(rebuke)
        bob.battlefield(ogre, imp)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, imp, defender = "alice")
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.chooses(ogre)
        advanceTo(TurnStep.CombatDamage)
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
        assertTrue(state.stack.isEmpty())
        assertTrue(state.effects.values.none { e -> e.mechanics.any { it is Mechanic.Prevention } }, "used up")
    }

    // CR 609.7a: a spell on the Stack as the source: its controller, Carol
    @Test
    fun rebukeAnswersASpell() = scenario(players = 3) {
        libraries()
        alice.hand(rebuke)
        carol.hand(spike)
        turn(3, active = carol)
        carol.castsWithoutCosts(spike, target = "alice")
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.chooses(spike)
        resolveAll()
        expect {
            alice.life shouldBe 20
            carol.life shouldBe 16
            bob.life shouldBe 20
        }
    }

    // CR 615.12, 609.7b: damage that can't be prevented is dealt, none is dealt back, and the effect waits for damage it can prevent
    @Test
    fun rebukePreventsNothingOfUnpreventableDamage() = scenario(players = 3) {
        libraries()
        alice.hand(rebuke)
        carol.hand(certainty, spike)
        turn(3, active = carol)
        play(carol, certainty)
        carol.castsWithoutCosts(spike, target = "alice")
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.chooses(spike)
        resolveAll()
        expect {
            alice.life shouldBe 16
            carol.life shouldBe 20
        }
        assertTrue(state.effects.values.any { e -> e.mechanics.any { it is Mechanic.Prevention } }, "not used up")
    }

    // ---- Face-down cards

    // CR 708.5, 401.5: with the Lens Alice sees every other player's face-down creature and the top card of her library; nobody else sees either
    @Test
    fun lensShowsItsControllerFaceDownCreatures() = scenario(players = 3) {
        alice.library("Island", "Forest")
        alice.battlefield(lens)
        bob.battlefield(sleeper, faceDown = true)
        val hidden = card(sleeper)
        val library = state.player(alice.id).library.toList()
        val seen = Host.visible(state, alice.id)
        assertTrue(hidden in seen)
        assertEquals(1, library.count { it in seen })
        assertTrue(hidden in Host.visible(state, bob.id), "its controller")
        assertFalse(hidden in Host.visible(state, carol.id))
        assertTrue(Host.visible(state, carol.id).none { it in library })
    }

    // CR 701.20e: Alice alone is shown the card, once; CR 115.1: only a face-down creature is a target
    @Test
    fun whispererLooksAtAFaceDownCreature() = scenario(players = 3) {
        alice.battlefield(whisperer, "Island", "Forest")
        bob.battlefield(sleeper, faceDown = true)
        bob.battlefield(imp)
        val hidden = card(sleeper)
        val before = state.deepCopy()
        val mark = applied.size
        assertFalse(hidden in Host.visible(state, alice.id))
        alice.activates(whisperer, target = sleeper)
        playOut()
        assertEquals(listOf(alice.id to listOf(hidden)), applied.filterIsInstance<Change.Shown>().map { it.to to it.ids })
        val changes = applied.drop(mark)
        val card = state.obj(hidden)!!.card
        assertTrue(card in Host.revealed(before, changes, alice.id))
        assertFalse(card in Host.revealed(before, changes, carol.id))
        assertTrue(state.obj(hidden)!!.faceDown)
        assertFalse(hidden in Host.visible(state, alice.id), "one look, not any time")
    }

    // ---- Returned at random for a while

    private fun Scenario.regentReturnsTheImp() {
        libraries()
        alice.battlefield(regent, "Swamp", "Swamp", "Swamp")
        alice.graveyard(imp, "Forest")
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut()
        expect {
            imp.zone shouldBe Zone.Battlefield
            imp.controller shouldBe alice.id
            imp hasKeyword Keyword.Flying.kind
            imp hasKeyword Keyword.Trample.kind
            imp hasKeyword Keyword.Haste.kind
        }
    }

    // CR 603.7: created in her upkeep, "your next end step" is that turn's
    @Test
    fun regentsCreatureIsExiledAtTheEndStep() = scenario(players = 3) {
        regentReturnsTheImp()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { imp.zone shouldBe Zone.Exile }
    }

    // CR 614.1a: destroyed or returned to a hand, it is exiled instead; CR 603.7c: at the end step there is nothing left to exile
    @Test
    fun regentsCreatureIsExiledWhereverItWouldGo() {
        for (spell in listOf(unmaking, dismissal)) scenario(players = 3) {
            bob.hand(spell)
            regentReturnsTheImp()
            play(bob, spell, imp)
            expect { imp.zone shouldBe Zone.Exile }
            advanceTo(TurnStep.End)
            resolveAll()
            expect { imp.zone shouldBe Zone.Exile }
        }
    }

    // CR 118.12: the payment is optional; without it nothing returns
    @Test
    fun regentUnpaidReturnsNothing() = scenario(players = 3) {
        libraries()
        alice.battlefield(regent, "Swamp", "Swamp", "Swamp")
        alice.graveyard(imp)
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut(may = false)
        expect { alice.graveyard has imp }
    }

    // ---- Returning on the next turn

    /** Alice attacks Bob with the Shoreback, which is exiled. */
    private fun Scenario.shorebackAttacks() {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shoreback, defender = "bob")
        resolveAll()
        expect { shoreback.zone shouldBe Zone.Exile }
    }

    /** No attackers are declared, where a declaration is awaited: with no creature that could attack the engine asks for none. */
    private fun Scenario.noAttackers() { if (state.priority.holder == null) declareNone() }

    /** Alice declares no attackers in turn [turn] and the Shoreback's delayed trigger resolves, attacking [defender]. */
    private fun Scenario.shorebackReturns(turn: Int, defender: ScenarioPlayer) {
        advanceTo(TurnStep.DeclareAttackers, turn = turn)
        noAttackers()
        allPass()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(TargetRef.Player(defender.id))))
        expect {
            shoreback.zone shouldBe Zone.Battlefield
            shoreback.tapped shouldBe true
            shoreback.controller shouldBe alice.id
        }
        assertEquals(listOf(card(shoreback)), state.combat?.attackers.orEmpty().map { it.id })
        assertTrue(state.stack.isEmpty(), "it never attacked, so it isn't exiled again (CR 508.4)")
    }

    // CR 508.4: attacking whom she chooses now, Carol, though it attacked Bob; CR 508.8: with no attacker declared, combat goes on for it
    @Test
    fun shorebackReturnsAttackingOnTheNextTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(shoreback)
        shorebackAttacks()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertTrue(state.stack.isEmpty(), "not in Bob's turn")
        noAttackers()
        shorebackReturns(4, carol)
        advanceTo(TurnStep.CombatDamage)
        expect {
            carol.life shouldBe 15
            bob.life shouldBe 20
        }
        assertTrue(state.delayedTriggers.isEmpty())
    }

    // "Under your control": Bob's creature that Alice attacked with returns under hers (CR 110.2a)
    @Test
    fun aBorrowedShorebackReturnsUnderTheAttackersControl() = scenario(players = 3) {
        libraries()
        bob.battlefield(shoreback)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(shoreback), duration = Duration.Indefinitely)
        effect(alice, Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(shoreback), duration = Duration.Indefinitely)
        shorebackAttacks()
        shorebackReturns(4, bob)
    }

    // CR 614.10a: what was scheduled for a step that turn doesn't have doesn't happen; CR 603.7b: a later turn isn't "your next turn"
    @Test
    fun shorebackStaysExiledWhenTheNextTurnHasNoCombat() = scenario(players = 3) {
        libraries()
        alice.battlefield(shoreback)
        alice.hand(conclusion)
        shorebackAttacks()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.castsWithoutCosts(conclusion)
        allPass()
        assertEquals(5, state.turn.number)
        assertTrue(state.delayedTriggers.isEmpty())
        advanceTo(TurnStep.DeclareAttackers, turn = 7)
        assertEquals(alice.id, state.turn.active)
        noAttackers()
        expect { shoreback.zone shouldBe Zone.Exile }
        assertTrue(state.stack.isEmpty())
    }

    // CR 614.10a: "the first occurrence that isn't skipped": her next turn skipped, it returns in the one she takes
    @Test
    fun shorebackWaitsForATurnThatIsntSkipped() = scenario(players = 3) {
        libraries()
        alice.battlefield(shoreback)
        state._turn = state.turn.copy(skippedTurns = listOf(alice.id))
        shorebackAttacks()
        assertEquals(listOf(bob.id, carol.id, bob.id, carol.id), activeAt(2..5))
        shorebackReturns(6, bob)
    }

    // Along the way, CR 725.1e, 614.10a, 603.7b: the next turn ended before its end step: the Lander isn't sacrificed in a later turn
    @Test
    fun aLanderOutlastsANextTurnWithoutAnEndStep() = scenario(players = 3) {
        libraries()
        alice.hand(groundfinder, conclusion)
        play(alice, groundfinder)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.castsWithoutCosts(conclusion)
        allPass()
        advanceTo(TurnStep.End, turn = 7)
        resolveAll()
        expect { alice.battlefield has "Lander Token" }
    }
}
