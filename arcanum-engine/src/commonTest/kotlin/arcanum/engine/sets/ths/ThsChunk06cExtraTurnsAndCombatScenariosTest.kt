package arcanum.engine.sets.ths

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.salve
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.veil
import arcanum.engine.sets.ths.ThsPlain.votary
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 6c of THS: attacks during extra turns, a combat damage shield, devotion counters, cards put from exile, what the targets blocked. */
class ThsChunk06cExtraTurnsAndCombatScenariosTest {
    private val thessara = Cards.invent("Thessara the Foreseer", "{4}{W}{U}", "Legendary Creature — Sphinx", """
        Flying
        Whenever Thessara deals combat damage to a player, take an extra turn after this one.
        Thessara can't attack during extra turns.
    """.trimIndent(), "4/4")
    private val piper = Cards.invent("Thornvale Piper", "{2}{G}", "Creature — Satyr Rogue", "{3}{G}: Target creature must be blocked this turn if able.", "2/1")
    private val griffin = Cards.invent("Gilt-Harness Griffin", "{4}{W}", "Creature — Griffin", """
        Flying
        {1}{W}: Prevent the next 1 combat damage that would be dealt to you this turn.
    """.trimIndent(), "2/3")
    private val hunter = Cards.invent("Grove-Sworn Hunter", "{2}{G}", "Creature — Human Archer",
        "When this creature enters, put a number of +1/+1 counters on it equal to your devotion to green.", "1/1")
    private val kallistrate = Cards.invent("Kallistrate, the Reveler", "{2}{R}{G}", "Legendary Planeswalker — Xenagos", """
        [+1]: Add X mana in any combination of {R} and/or {G}, where X is the number of creatures you control.
        [0]: Create a 2/2 red and green Satyr creature token with haste.
        [−6]: Exile the top seven cards of your library. You may put any number of creature and/or land cards from among them onto the battlefield.
    """.trimIndent(), loyalty = "3")
    private val stratagemsTrigger = "At this turn's next end of combat, tap each creature that was blocked by one of those creatures this turn and it doesn't untap " +
        "during its controller's next untap step."
    private val stratagem = Cards.invent("Reefguard Stratagem", "{U}", "Instant",
        "Up to two target creatures each get +0/+3 until end of turn. Untap those creatures. $stratagemsTrigger")
    private val glyph = Cards.invent("Glyph of the Long Wall", "{B}", "Instant",
        "Choose target Wall creature. At this turn's next end of combat, destroy all creatures that were blocked by that creature this turn.")

    private val vigil = Cards.invent("Second Dawn Vigil", "{1}{U}", "Sorcery", "Take an extra turn after this one.")
    private val scorching = Cards.invent("Plain Scorching", "{R}", "Instant", "Plain Scorching deals 3 damage to any target.")
    private val charter = Cards.invent("Charter of the Glade", "{G}{G}", "Enchantment", "You have no maximum hand size.")
    private val breaking = Cards.invent("Breaking of the Altar", "{W}", "Instant", "Destroy target enchantment.")
    private val sapling = Cards.invent("Gladeheart Sapling", "{G}", "Creature — Dryad", "", "1/1")
    private val wall = Cards.invent("Meletian Wall", "{W}", "Creature — Wall", "Defender", "0/4")
    private val hoplite = Cards.invent("Tireless Hoplite", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }

    /** Goes on without attacks or blocks until combat has ended or a decision is open. */
    private fun Scenario.throughCombat() {
        var guard = 60
        while (pending == null && state.turn.step != TurnStep.EndOfCombat && guard-- > 0) {
            if (state.priority.holder == null) declareNone() else passPriority()
        }
    }

    // ---- Thessara the Foreseer

    // CR 500.7, 508.1c: she earns Alice an extra turn, in which only the others attack; Bob's and Carol's turns follow it, and in Alice's next
    // turn, which isn't an extra one, Thessara attacks and earns another
    @Test
    fun thessaraRestsDuringTheExtraTurnSheEarns() = scenario(players = 3) {
        libraries()
        alice.battlefield(thessara, calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thessara, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { bob.life shouldBe 16 }

        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertEquals(alice.id, state.turn.active)
        assertFailsWith<IllegalArgumentException> { alice.attacks(thessara, defender = "bob") }
        assertFailsWith<IllegalArgumentException> { alice.attacks(thessara, calf, defender = "carol") }
        alice.attacks(calf, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 18 }

        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(carol.id, state.turn.active)
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        assertEquals(alice.id, state.turn.active)
        alice.attacks(thessara, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { carol.life shouldBe 14 }
        advanceTo(TurnStep.Upkeep, turn = 6)
        assertEquals(alice.id, state.turn.active)
    }

    // CR 500.7: extra turns something else gave count too, each of several in a row
    @Test
    fun thessaraRestsDuringEveryExtraTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(thessara, calf)
        alice.hand(vigil, vigil)
        repeat(2) {
            alice.castsWithoutCosts(vigil)
            resolveAll()
        }
        for (turn in 2..3) {
            advanceTo(TurnStep.DeclareAttackers, turn = turn)
            assertEquals(alice.id, state.turn.active)
            assertFailsWith<IllegalArgumentException> { alice.attacks(thessara, defender = "bob") }
            alice.attacks(calf, defender = "bob")
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(bob.id, state.turn.active)
    }

    // ---- Thornvale Piper

    // CR 509.1c, 509.1a: both creatures named must be blocked, by Carol, whom they attack; her tapped creature can't, and Bob isn't asked to
    @Test
    fun theAttackedPlayerBlocksEachCreatureThePiperNamed() = scenario(players = 3) {
        alice.battlefield(piper, calf, behemoth)
        bob.battlefield(sapling)
        carol.battlefield(ogre, wall)
        carol.battlefield(hoplite, tapped = true)
        alice.activatesWithoutCosts(piper, target = calf)
        alice.activatesWithoutCosts(piper, target = behemoth)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, behemoth, defender = "carol")
        while (state.priority.holder != null) passPriority()
        assertFailsWith<IllegalArgumentException> { carol.blocks() }
        assertFailsWith<IllegalArgumentException> { carol.blocks(ogre to calf) }
        assertFailsWith<IllegalArgumentException> { carol.blocks(ogre to calf, wall to calf) }
        carol.blocks(ogre to calf, wall to behemoth)
        assertEquals(2, state.combat?.blockers?.size)
    }

    // ---- Gilt-Harness Griffin

    // CR 615.7: damage of a spell isn't combat damage: all of it is dealt and the shield is still there for the attack
    @Test
    fun theGriffinsShieldWaitsForCombatDamage() = scenario {
        alice.battlefield(griffin)
        bob.battlefield(ogre)
        bob.hand(scorching)
        turn(number = 2, active = bob)
        alice.activatesWithoutCosts(griffin)
        resolveAll()
        bob.castsWithoutCosts(scorching, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 17 }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        throughCombat()
        expect { alice.life shouldBe 14 }
    }

    // CR 510.2, 615.7: of what several attackers deal at once 1 is prevented in all, not 1 of each; Alice chooses of which
    @Test
    fun oneActivationPreventsOneDamageInAll() = scenario {
        alice.battlefield(griffin)
        bob.battlefield(ogre, calf)
        turn(number = 2, active = bob)
        alice.activatesWithoutCosts(griffin)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, calf, defender = "alice")
        throughCombat()
        val asked = decision<Decision.Divide>()
        assertEquals(alice.id, asked.player)
        assertEquals(1, asked.amount)
        divideAsSuggested()
        throughCombat()
        expect { alice.life shouldBe 15 }
    }

    // CR 615.7, 109.5: two shields prevent 2; only what is dealt to Alice, not to Carol
    @Test
    fun eachActivationIsAShieldForAliceOnly() = scenario(players = 3) {
        alice.battlefield(griffin)
        bob.battlefield(ogre, calf)
        turn(number = 2, active = bob)
        repeat(2) { alice.activatesWithoutCosts(griffin) }
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(ogre), TargetRef.Player(alice.id)), Attack(card(calf), TargetRef.Player(carol.id)))))
        throughCombat()
        expect {
            alice.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // ---- Grove-Sworn Hunter

    // CR 700.5: its own {G} and the {G}{G} of Alice's enchantment, not the green mana symbols of the other players' permanents
    @Test
    fun theHunterCountsAlicesGreenManaSymbols() = scenario(players = 3) {
        alice.battlefield(charter, "Forest", "Forest", "Forest")
        alice.hand(hunter)
        bob.battlefield(calf)
        carol.battlefield(behemoth)
        alice.casts(hunter)
        resolveAll()
        expect {
            hunter.counters(CounterKind.PowerToughness(1, 1)) shouldBe 3
            hunter.power shouldBe 4
        }
    }

    // CR 608.2h: it enters as a 1/1, and the devotion is counted only as the trigger resolves, once the enchantment has gone
    @Test
    fun theHuntersDevotionIsCountedAsTheTriggerResolves() = scenario {
        alice.battlefield(charter, "Forest", "Forest", "Forest")
        alice.hand(hunter)
        bob.hand(breaking)
        alice.casts(hunter)
        allPass()
        expect { hunter.power shouldBe 1 }
        bob.castsWithoutCosts(breaking, target = charter)
        resolveAll()
        expect {
            alice.graveyard has charter
            hunter.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            hunter.power shouldBe 2
        }
    }

    // ---- Kallistrate, the Reveler

    // CR 608.2d, 305.4: any number of the creature and land cards among the seven, the land without using the turn's land play; the rest stay in
    // exile and the eighth card in the library; CR 704.5i: at no loyalty Kallistrate is put into the graveyard
    @Test
    fun kallistratePutsWhatIsChosenOfTheExiledCards() = scenario {
        alice.battlefield(kallistrate, counters = listOf(CounterKind.Loyalty to 6))
        alice.hand("Plains")
        alice.library(calf, "Island", ogre, veil, votary, "Forest", salve, seal)
        alice.activates(kallistrate, ability = 2)
        resolveAll()
        assertEquals(setOf(calf, "Island", ogre, votary, "Forest"), decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet())
        alice.chooses(calf, "Island", ogre)
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(calf, "Island", ogre)
            alice.exile.names.toSet() shouldBe setOf(veil, votary, "Forest", salve)
            alice.library.names shouldBe listOf(seal)
            alice.graveyard.names shouldBe listOf(kallistrate)
        }
        assertTrue(Engine.options(state, alice.id).any { it is Input.PlayLand })
    }

    // CR 608.2d, 609.3: none may be chosen; a library of three cards is exiled whole
    @Test
    fun kallistrateMayLeaveEveryCardInExile() = scenario {
        alice.battlefield(kallistrate, counters = listOf(CounterKind.Loyalty to 7))
        alice.library(calf, "Island", veil)
        alice.activates(kallistrate, ability = 2)
        resolveAll()
        alice.chooses()
        expect {
            alice.exile.size shouldBe 3
            alice.library.size shouldBe 0
            alice.battlefield.names shouldBe listOf(kallistrate)
            kallistrate.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 605.1a, 606.1, 106.1b: a loyalty ability is no mana ability, so it uses the Stack; one mana for each creature Alice controls as it resolves,
    // each red or green
    @Test
    fun kallistratesManaIsAnyMixOfRedAndGreen() = scenario {
        alice.battlefield(kallistrate, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(calf, sapling)
        bob.battlefield(ogre)
        alice.activates(kallistrate, ability = 0)
        assertEquals(1, state.stack.size)
        resolveAll()
        for (color in listOf(Color.Red, Color.Green)) if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(color))
        expect {
            alice.pool.map { it.color }.toSet() shouldBe setOf<Color?>(Color.Red, Color.Green)
            alice.pool.size shouldBe 2
            kallistrate.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // ---- Reefguard Stratagem

    // CR 603.7c, 509.1g, 502.3: untapped by the spell, both creatures block; at end of combat what they blocked is tapped (the Hoplite, which attacked
    // with vigilance) and stays tapped through Bob's next untap step, also the Ogre whose blocker died; the Calf, not blocked, untaps
    @Test
    fun whatTheTwoBlockedStaysTapped() = scenario(players = 3) {
        libraries()
        alice.battlefield(sapling, wall, tapped = true)
        alice.hand(stratagem)
        bob.battlefield(ogre, hoplite, calf)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, hoplite, calf, defender = "alice")
        alice.castsWithoutCosts(stratagem, targets = listOf(sapling, wall))
        resolveAll()
        expect {
            sapling.tapped shouldBe false
            wall.tapped shouldBe false
            sapling.toughness shouldBe 4
        }
        assertEquals(listOf<String?>(stratagemsTrigger), state.delayedTriggers.values.map { it.text })
        while (state.priority.holder != null) passPriority()
        alice.blocks(sapling to ogre, wall to hoplite)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has sapling
            hoplite.tapped shouldBe false
        }
        resolveAll()
        expect { hoplite.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        assertEquals(bob.id, state.turn.active)
        expect {
            ogre.tapped shouldBe true
            hoplite.tapped shouldBe true
            calf.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 8)
        expect {
            ogre.tapped shouldBe false
            hoplite.tapped shouldBe false
        }
    }

    // CR 608.2b: a target that is no longer legal isn't one of "those creatures": the Ogre it blocked untaps; blocks made before the spell count
    @Test
    fun onlyWhatALegalTargetBlockedStaysTapped() = scenario {
        libraries()
        alice.battlefield(sapling, wall)
        alice.hand(stratagem)
        bob.battlefield(ogre, hoplite)
        bob.hand(unmaking)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, hoplite, defender = "alice")
        while (state.priority.holder != null) passPriority()
        alice.blocks(sapling to ogre, wall to hoplite)
        alice.castsWithoutCosts(stratagem, targets = listOf(sapling, wall))
        bob.castsWithoutCosts(unmaking, target = sapling)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(bob.id, state.turn.active)
        expect {
            alice.graveyard has sapling
            ogre.tapped shouldBe false
            hoplite.tapped shouldBe true
        }
    }

    // CR 603.7b, 511.2: cast after combat, it waits for an end of combat that doesn't come this turn, and never triggers in a later one
    @Test
    fun afterCombatTheStratagemHoldsNothing() = scenario {
        libraries()
        alice.battlefield(wall)
        alice.hand(stratagem)
        bob.battlefield(hoplite)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(hoplite, defender = "alice")
        while (state.priority.holder != null) passPriority()
        alice.blocks(wall to hoplite)
        advanceTo(TurnStep.PostcombatMain)
        alice.castsWithoutCosts(stratagem, targets = listOf(wall))
        resolveAll()
        assertEquals(1, state.delayedTriggers.size)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(0, state.delayedTriggers.size)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { hoplite.tapped shouldBe false }
    }

    // ---- Glyph of the Long Wall

    // CR 701.8a, 509.1g: what the Wall blocked is destroyed, though the Wall died in the combat; not an attacker it did not block
    @Test
    fun theGlyphDestroysWhatTheWallBlocked() = scenario {
        alice.battlefield(wall, behemoth)
        alice.hand(glyph)
        bob.battlefield(ogre, hoplite)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, hoplite, defender = "alice")
        while (state.priority.holder != null) passPriority()
        alice.blocks(wall to ogre)
        alice.castsWithoutCosts(glyph, target = wall)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect { ogre.zone shouldBe Zone.Battlefield }
        resolveAll()
        expect {
            bob.graveyard has ogre
            hoplite.zone shouldBe Zone.Battlefield
            alice.life shouldBe 18
        }
    }
}
