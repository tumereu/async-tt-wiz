package arcanum.engine.sets.dka

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** DKA chunk 02a: Curses played by three players: the enchanted player (CR 303.4b), the Curse's controller (CR 303.4e) and a third player each get
 * what is theirs. Invented names carry the real cards' oracle text. */
class DkaChunk02aCursesScenariosTest {
    private val voices = Cards.invent("Curse of Borrowed Voices", "{4}{U}", "Enchantment — Aura Curse", """
        Enchant player
        Whenever enchanted player casts an instant or sorcery spell, each other player may copy that spell and may choose new targets for the copy they control.
    """)
    private val halting = Cards.invent("Curse of Halting Speech", "{2}{W}{W}", "Enchantment — Aura Curse", """
        Enchant player
        Enchanted player can't cast more than one spell each turn.
    """)
    private val woes = Cards.invent("Curse of Compounding Woes", "{4}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of your upkeep, you may search your library for a Curse card that doesn't have the same name as a Curse attached to enchanted player, put it onto the battlefield attached to that player, then shuffle.
    """)
    private val tongues = Cards.invent("Curse of Parched Tongues", "{4}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, this Aura deals damage to that player equal to the number of Curses attached to them.
    """)
    private val veins = Cards.invent("Curse of Opened Veins", "{3}{R}{R}", "Enchantment — Aura Curse", """
        Enchant player
        If a source would deal damage to enchanted player, it deals double that damage to that player instead.
    """)

    private val hex = Cards.invent("Dka02a Hex", "{B}", "Enchantment — Aura Curse", "Enchant player")
    private val jinx = Cards.invent("Dka02a Jinx", "{B}", "Enchantment — Aura Curse", "Enchant player")
    private val ember = Cards.invent("Dka02a Ember", "{R}", "Enchantment — Aura Curse", "Enchant player")
    private val spite = Cards.invent("Dka02a Spite", "{B}", "Enchantment — Aura Curse", "Enchant opponent")
    private val sigil = Cards.invent("Dka02a Sigil", "{W}{W}", "Enchantment", """
        As this enchantment enters, choose a card name.
        You have protection from the chosen card name.
    """)
    private val veil = Cards.invent("Dka02a Veil", "{W}", "Enchantment — Aura", "Enchant player")
    private val jolt = Cards.invent("Dka02a Jolt", "{R}", "Instant", "Dka02a Jolt deals 3 damage to any target.")
    private val hush = Cards.invent("Dka02a Hush", "{U}", "Instant", "Counter target spell.")
    private val rebuke = Cards.invent("Dka02a Rebuke", "{W}", "Instant", "Destroy target enchantment.")
    private val bear = Cards.invent("Dka02a Bear", "{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka02a Ox", "{2}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Dka02a Elk", "{2}{G}", "Creature — Elk", "", "2/5")

    private fun Scenario.asked() = decision<Decision.May>().player
    private fun Scenario.controllersOnTheStack() = state.stack.map { state.stackItems.getValue(it).controller }
    /** What [player] has attached to them, by name, with its controller. */
    private fun Scenario.cursesOn(player: ScenarioPlayer) = state.battlefield.mapNotNull { state.obj(it) }
        .filter { it.attachedTo == TargetRef.Player(player.id) }.map { nameOf(it) to it.controller }.sortedBy { it.first }

    // ---- Each other player may copy

    // CR 101.4: Carol, then Alice decide, Bob's turn; CR 707.10, 707.10c: each controls and aims their own copy; a copy isn't cast, so nothing triggers again
    @Test
    fun voicesAsksEachOtherPlayerInTurnOrder() = scenario(players = 3) {
        alice.battlefield(voices)
        attach(voices, "bob")
        bob.battlefield("Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        allPass()
        assertEquals(carol.id, asked())
        assertTrue("copy that spell" in decision<Decision.May>().text, decision<Decision.May>().text)
        may(true)
        assertEquals(alice.id, asked())
        may(true)
        assertEquals(carol.id, asked())
        may(true)
        targets("bob")
        assertEquals(alice.id, asked())
        may(true)
        targets("carol")
        // CR 405.3: the active player's spell lowest, then in turn order
        assertEquals(listOf(bob.id, carol.id, alice.id), controllersOnTheStack())
        allPass()
        expect { carol.life shouldBe 17 }
        allPass()
        expect { bob.life shouldBe 17 }
        allPass()
        expect { alice.life shouldBe 17 }
        assertTrue(state.stack.isEmpty() && pending == null)
    }

    // CR 608.2h: the spell was countered before the ability resolved: it is copied as it last was on the Stack. Alice declines, Carol keeps the target
    @Test
    fun voicesCopiesASpellCounteredInResponse() = scenario(players = 3) {
        alice.battlefield(voices, "Island")
        attach(voices, "bob")
        alice.hand(hush)
        bob.battlefield("Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        bob.passes()
        carol.passes()
        alice.casts(hush, target = jolt)
        allPass()
        expect { bob.graveyard has jolt }
        allPass()
        assertEquals(carol.id, asked())
        may(true)
        assertEquals(alice.id, asked())
        may(false)
        assertEquals(carol.id, asked())
        may(false)
        assertEquals(listOf(carol.id), controllersOnTheStack())
        allPass()
        expect { alice.life shouldBe 17 }
    }

    // Only the enchanted player's instants and sorceries: not Bob's creature spell, nor Carol's instant
    @Test
    fun voicesHearsOnlyTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield(voices)
        attach(voices, "bob")
        bob.battlefield("Forest")
        bob.hand(bear)
        carol.battlefield("Mountain")
        carol.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(bear)
        assertEquals(1, state.stack.size)
        resolveAll()
        bob.passes()
        carol.casts(jolt, target = "bob")
        assertEquals(1, state.stack.size)
        resolveAll()
        expect { bob.life shouldBe 17 }
    }

    // "Each other player" is other than the player who cast it: on its own controller, the Curse gives Bob and Carol the copies and Alice none
    @Test
    fun voicesOnItsOwnControllerServesTheOthers() = scenario(players = 3) {
        alice.battlefield(voices, "Mountain")
        attach(voices, "alice")
        alice.hand(jolt)
        alice.casts(jolt, target = "bob")
        allPass()
        assertEquals(bob.id, asked())
        may(false)
        assertEquals(carol.id, asked())
        may(false)
        assertTrue(pending == null)
        assertEquals(listOf(alice.id), controllersOnTheStack())
    }

    // ---- One spell each turn

    // CR 101.2: Bob's second spell is refused, Alice and Carol cast two; each turn anew, other players' turns too
    @Test
    fun haltingStopsOnlyTheEnchantedPlayersSecondSpell() = scenario(players = 3) {
        alice.battlefield(halting, "Mountain", "Mountain")
        attach(halting, "bob")
        alice.hand(jolt, jolt)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(jolt, jolt, jolt)
        carol.battlefield("Mountain", "Mountain")
        carol.hand(jolt, jolt)
        carol.library("Forest", "Forest")
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        bob.passes()
        carol.casts(jolt, target = "bob")
        carol.casts(jolt, target = "bob")
        carol.passes()
        alice.casts(jolt, target = "carol")
        alice.casts(jolt, target = "carol")
        resolveAll()
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 14
            carol.life shouldBe 14
        }
        assertFailsWith<IllegalArgumentException> { bob.casts(jolt, target = "alice") }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.passes()
        alice.passes()
        bob.casts(jolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 14 }
        carol.passes()
        alice.passes()
        assertFailsWith<IllegalArgumentException> { bob.casts(jolt, target = "alice") }
    }

    // CR 601.2i: a spell cast before the Curse came, and countered at that, was cast this turn
    @Test
    fun haltingCountsASpellCastBeforeItCame() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(halting)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(jolt, jolt)
        carol.battlefield("Island")
        carol.hand(hush)
        alice.passes()
        bob.casts(jolt, target = "alice")
        bob.passes()
        carol.casts(hush, target = jolt)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.casts(halting, target = "bob")
        resolveAll()
        assertEquals(listOf(halting to alice.id), cursesOn(bob))
        alice.passes()
        assertEquals(bob.id, state.priority.holder)
        assertFailsWith<IllegalArgumentException> { bob.casts(jolt, target = "alice") }
    }

    // ---- A Curse from the library

    // CR 201.2a: not another of itself, nor one named like Bob's Curse on Carol; the one named like a Curse on Bob may be found, a plain Aura may not.
    // CR 303.4f: it enters attached to the enchanted player, not to the player whose upkeep it is, under the searcher's control
    @Test
    fun woesFindsACurseTheEnchantedPlayerLacks() = scenario(players = 3) {
        alice.battlefield(woes, jinx)
        attach(woes, "carol")
        attach(jinx, "bob")
        bob.battlefield(hex)
        attach(hex, "carol")
        alice.library(woes, hex, jinx, veil, "Swamp")
        turn(number = 3, active = carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        allPass()
        assertEquals(alice.id, asked())
        may(true)
        val found = decision<Decision.ChooseObjects>()
        assertEquals(listOf<String?>(jinx), found.options.map { nameOf(state.objOrThrow(it)) })
        // CR 701.23b: a card with a stated quality needn't be found
        assertEquals(0, found.min)
        alice.chooses(jinx)
        resolveAll()
        assertEquals(listOf(woes to alice.id, hex to bob.id, jinx to alice.id), cursesOn(carol))
        assertEquals(listOf(jinx to alice.id), cursesOn(bob))
        assertTrue(cursesOn(alice).isEmpty())
    }

    // CR 113.7a, 608.2h: destroyed in response, it still names the player it enchanted, on whom it no longer is: another of it may be found
    @Test
    fun woesDestroyedInResponseStillFindsACurse() = scenario(players = 3) {
        alice.battlefield(woes)
        attach(woes, "carol")
        alice.library(woes, "Swamp")
        bob.battlefield("Plains")
        bob.hand(rebuke)
        turn(number = 3, active = carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        alice.passes()
        bob.casts(rebuke, target = woes)
        allPass()
        expect { alice.graveyard has woes }
        allPass()
        may(true)
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
        resolveAll()
        assertEquals(listOf(woes to alice.id), cursesOn(carol))
    }

    /** Alice's Curse of Compounding Woes is on [player] in Carol's turn; in Alice's upkeep, after what [before] does, its trigger resolves and she is asked
     * whether to search [library]. */
    private fun Scenario.woesAsks(player: ScenarioPlayer, vararg library: String, before: Scenario.() -> Unit = {}) {
        alice.battlefield(woes)
        attach(woes, player.id.value)
        alice.library(*library)
        turn(number = 3, active = carol)
        before()
        advanceTo(TurnStep.Upkeep, turn = 4)
        allPass()
        assertEquals(alice.id, asked())
    }
    private fun Scenario.shuffles() = applied.filterIsInstance<Change.Shuffle>().map { it.player }

    // CR 608.2d: not searched, so not shuffled either
    @Test
    fun woesMayNotSearch() = scenario(players = 3) {
        woesAsks(carol, "Swamp", jinx, "Island")
        may(false)
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(listOf(woes to alice.id), cursesOn(carol))
        expect { alice.library.names shouldBe listOf("Swamp", jinx, "Island") }
        assertTrue(shuffles().isEmpty())
    }

    // CR 701.23b: the Curse that is there needn't be found; CR 701.24d: the library is shuffled all the same
    @Test
    fun woesMayFindNothing() = scenario(players = 3) {
        woesAsks(carol, "Swamp", jinx, "Island")
        may(true)
        alice.chooses()
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(listOf(woes to alice.id), cursesOn(carol))
        expect { alice.library.names.toSet() shouldBe setOf("Swamp", jinx, "Island") }
        assertEquals(listOf(alice.id), shuffles())
    }

    // CR 303.4i: on Alice herself, who is not her own opponent: a Curse with "Enchant opponent" can't be attached to her, and it isn't put on anyone else: it
    // stays in the library, never in a graveyard; CR 701.23g: it may still be the card found
    @Test
    fun aCurseThatCantEnchantThatPlayerStaysInTheLibrary() = scenario(players = 3) {
        woesAsks(alice, "Swamp", spite, "Island")
        may(true)
        alice.chooses(spite)
        assertTrue(pending == null && state.stack.isEmpty())
        assertEquals(listOf(woes to alice.id), cursesOn(alice))
        assertTrue(cursesOn(bob).isEmpty() && cursesOn(carol).isEmpty())
        expect {
            alice.library.names.toSet() shouldBe setOf("Swamp", spite, "Island")
            alice.graveyard.names shouldBe emptyList<String>()
        }
        assertEquals(listOf(alice.id), shuffles())
    }

    // CR 702.16c, 303.4i: Carol has protection from one Curse by its name: it stays in the library, the other enters
    @Test
    fun aCurseThePlayerIsProtectedFromStaysInTheLibrary() {
        for ((found, enters) in listOf(ember to false, jinx to true)) scenario(players = 3) {
            carol.hand(sigil)
            woesAsks(carol, "Swamp", ember, jinx) {
                carol.castsWithoutCosts(sigil)
                allPass()
                answer(Answer.CardName(ember))
            }
            may(true)
            alice.chooses(found)
            assertTrue(pending == null && state.stack.isEmpty())
            assertEquals(listOfNotNull(woes to alice.id, (found to alice.id).takeIf { enters }), cursesOn(carol))
            expect {
                alice.library.names.toSet() shouldBe setOf("Swamp", ember, jinx) - setOfNotNull(found.takeIf { enters })
                alice.graveyard.names shouldBe emptyList<String>()
            }
            assertEquals(listOf(alice.id), shuffles())
        }
    }

    // ---- Damage for each Curse

    // CR 608.2h: Bob's two Curses, Carol's among them, not the one on Carol; in Bob's upkeep only
    @Test
    fun tonguesCountsEveryonesCursesOnTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield(tongues, jinx)
        attach(tongues, "bob")
        attach(jinx, "carol")
        carol.battlefield(hex)
        attach(hex, "bob")
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 20
            log mentions "$tongues dealt 2 damage"
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertTrue(state.stack.isEmpty())
    }

    // CR 113.7a, 608.2h: destroyed in response, it still deals the damage, no longer counting itself
    @Test
    fun tonguesDestroyedInResponseCountsTheOthers() = scenario(players = 3) {
        alice.battlefield(tongues)
        attach(tongues, "bob")
        carol.battlefield(hex)
        attach(hex, "bob")
        bob.battlefield("Plains")
        bob.hand(rebuke)
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.casts(rebuke, target = tongues)
        resolveAll()
        expect {
            alice.graveyard has tongues
            bob.life shouldBe 19
        }
    }

    // CR 120.8: the only one, destroyed in response: no Curse left, no damage
    @Test
    fun tonguesDestroyedInResponseAloneDealsNothing() = scenario(players = 3) {
        alice.battlefield(tongues)
        attach(tongues, "bob")
        bob.battlefield("Plains")
        bob.hand(rebuke)
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(1, state.stack.size)
        bob.casts(rebuke, target = tongues)
        resolveAll()
        expect {
            alice.graveyard has tongues
            bob.life shouldBe 20
        }
    }

    // ---- Double damage

    // CR 614.1a: any player's source, combat or not, doubled to Bob alone: not to his creature, nor to the Curse's controller or Carol
    @Test
    fun veinsDoublesDamageToTheEnchantedPlayerAlone() = scenario(players = 3) {
        alice.battlefield(veins, bear, ox, "Mountain")
        attach(veins, "bob")
        alice.hand(jolt)
        bob.battlefield(elk, "Mountain")
        bob.hand(jolt)
        carol.battlefield("Mountain", "Mountain")
        carol.hand(jolt, jolt)
        alice.casts(jolt, target = "bob")
        alice.passes()
        bob.casts(jolt, target = "bob")
        bob.passes()
        carol.casts(jolt, target = "alice")
        carol.casts(jolt, target = elk)
        resolveAll()
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 8
        }
        assertEquals(3, state.objOrThrow(card(elk)).damage)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(ox), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 4
            carol.life shouldBe 18
        }
    }

    // CR 614.5, 616.1: two of them on one player each apply once: 3, 6, 12
    @Test
    fun twoVeinsQuadrupleTheDamage() = scenario(players = 3) {
        alice.battlefield(veins, "Mountain")
        attach(veins, "bob")
        alice.hand(jolt)
        carol.battlefield(veins)
        card(veins, owner = carol).let { state._objects[it] = state.objOrThrow(it).copy(attachedTo = TargetRef.Player(bob.id)) }
        alice.casts(jolt, target = "bob")
        resolveAll()
        // CR 616.1: the affected player says which applies first, whoever controls the Curses
        assertEquals(bob.id, decision<Decision.ChooseReplacement>().player)
        answer(Answer.Replacement(0))
        resolveAll()
        expect { bob.life shouldBe 8 }
    }
}
