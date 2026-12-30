package arcanum.engine.sets.frf

import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** FRF chunk 10h: "Creatures your opponents control block this turn if able, and you choose how those creatures block." ([Mechanic.YouChooseTheirBlocks]). */
class FrfChunk10hChosenBlocksScenariosTest {
    private val blockmaster = Cards.invent("Merciless Blockmaster", "{3}{B}", "Creature — Orc Warrior", """
        Whenever a creature you control attacks, defending player loses 1 life and you gain 1 life.
        {3}{R/W}{R/W}: Creatures your opponents control block this turn if able, and you choose how those creatures block.
    """.trimIndent(), "3/3")
    private val watchman = Cards.invent("Frf10h Watchman", "{W}", "Creature — Human", "Whenever this creature blocks, you gain 5 life.", "1/1")
    private val ambusher = Cards.invent("Frf10h Ambusher", "{0}", "Creature — Goblin", "Flash", "1/1")
    private val brute = Cards.invent("Frf10h Brute", "{R}", "Creature — Ogre", "Menace", "3/3")
    private val chains = Cards.invent("Frf10h Chains", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature can't attack or block unless its controller pays {3}.")
    private val encore = Cards.invent("Frf10h Encore", "{0}", "Sorcery", "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")

    private fun mountains() = Array(5) { "Mountain" }

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island") }

    /** [player]'s Blockmaster's ability, resolved. */
    private fun Scenario.command(player: ScenarioPlayer) {
        player.activates(blockmaster)
        playOut()
    }

    /** Who chooses [player]'s blocks now. */
    private fun Scenario.chooses(player: ScenarioPlayer) = Host.decider(state, player.id)

    // CR 509.1a, c: the ability's controller chooses, as an input of the defending player's, and leaves none that could block out; the block
    // trigger is its creature's controller's (CR 509.2a, 603.3a)
    @Test
    fun theAbilitysControllerChoosesTheBlocks() = scenario {
        libraries()
        alice.battlefield(blockmaster, Plain.elf, *mountains())
        bob.battlefield(watchman, Plain.giant)
        command(alice)
        assertEquals(bob.id, chooses(bob))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(blockmaster, Plain.elf)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        assertEquals(alice.id, chooses(alice))
        assertTrue(Engine.options(state, alice.id, prefs).isEmpty())
        assertTrue(Engine.options(state, bob.id, prefs).all { it is Input.DeclareBlockers && it.player == bob.id && it.blocks.map { b -> b.blocker }.toSet().size == 2 })
        assertFails { bob.blocks() }
        assertFails { bob.blocks(watchman to blockmaster) }
        bob.blocks(watchman to blockmaster, Plain.giant to Plain.elf)
        assertEquals(bob.id, chooses(bob))
        playOut()
        // 20 less 1 for each attacker, 5 gained by the blocking Watchman's controller
        expect { bob.life shouldBe 23; alice.life shouldBe 22 }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 23
            bob.graveyard has watchman
            alice.graveyard has Plain.elf
        }
    }

    // CR 509.1b: flying, menace and tapped creatures bind the chooser as they bind anyone; a lone creature isn't made to block one with menace
    @Test
    fun restrictionsBindTheChooser() = scenario {
        libraries()
        alice.battlefield(blockmaster, brute, Plain.flyer, *mountains())
        bob.battlefield(Plain.bear, Plain.ogre)
        bob.battlefield(Plain.giant, tapped = true)
        command(alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, Plain.flyer)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        assertFails { bob.blocks(Plain.bear to Plain.flyer, Plain.ogre to brute) }
        assertFails { bob.blocks(Plain.bear to brute) }
        assertFails { bob.blocks(Plain.bear to brute, Plain.ogre to brute, Plain.giant to brute) }
        assertFails { bob.blocks() }
        bob.blocks(Plain.bear to brute, Plain.ogre to brute)
    }

    // CR 802.4, 802.4a: an opponent attacks another and the ability's controller: the attacked opponent's blocks come first (APNAP) and are chosen for
    // them, only against what attacks them; the controller's own blocks stay theirs, with no requirement
    @Test
    fun oneOpponentAttacksAnother() = scenario(players = 3) {
        libraries()
        alice.battlefield(blockmaster, Plain.turtle, *mountains())
        bob.battlefield(Plain.ogre, Plain.elf)
        carol.battlefield(Plain.bear)
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        carol.passes()
        command(alice)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertEquals(bob.id, chooses(bob))
        perform(Input.DeclareAttackers(bob.id, listOf(
            arcanum.engine.input.Attack(card(Plain.ogre), arcanum.engine.state.TargetRef.Player(carol.id)),
            arcanum.engine.input.Attack(card(Plain.elf), arcanum.engine.state.TargetRef.Player(alice.id)))))
        advanceTo(TurnStep.DeclareBlockers, turn = 2)
        assertEquals(alice.id, chooses(carol))
        assertFails { alice.blocks() }
        assertFails { carol.blocks() }
        assertFails { carol.blocks(Plain.bear to Plain.elf) }
        carol.blocks(Plain.bear to Plain.ogre)
        assertEquals(alice.id, chooses(alice))
        assertEquals(carol.id, chooses(carol))
        alice.blocks()
        advanceTo(TurnStep.PostcombatMain, turn = 2)
        expect { carol.graveyard has Plain.bear; carol.life shouldBe 20; alice.life shouldBe 19 }
    }

    // CR 611.2c, 509.1c: a rule, not a change of characteristics: a creature that arrives after it resolved blocks too, and in each combat of the turn
    @Test
    fun laterCreaturesAndLaterCombatsAreCovered() = scenario {
        libraries()
        alice.battlefield(blockmaster, Plain.turtle, *mountains())
        alice.hand(encore)
        bob.battlefield(Plain.wall)
        bob.hand(ambusher)
        command(alice)
        alice.casts(encore)
        playOut()
        alice.passes()
        bob.casts(ambusher)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.turtle)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        assertFails { bob.blocks(Plain.wall to Plain.turtle) }
        bob.blocks(Plain.wall to Plain.turtle, ambusher to Plain.turtle)
        while (pending == null) passPriority()
        divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(blockmaster)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(alice.id, chooses(bob))
        assertFails { bob.blocks() }
    }

    // Two players' effects on one player's blocks: the latest works (as CR 613.7, 724.1a); one whose controller left the game no longer does, and with
    // none left the defending player chooses (CR 509.1a), their creatures still made to block (CR 509.1c)
    @Test
    fun theLatestChooserInTheGameChooses() = scenario(players = 4) {
        libraries()
        alice.battlefield(Plain.ogre, blockmaster, *mountains())
        bob.battlefield(Plain.bear)
        listOf(carol, dave).forEach { effect(it, Mechanic.YouChooseTheirBlocks, affects = arcanum.api.Affected.Players(
            arcanum.api.Players.Each(arcanum.api.PlayerFilter.Opponent))) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, defender = "bob")
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertEquals(dave.id, chooses(bob))
        perform(Input.Concede(dave.id))
        assertEquals(carol.id, chooses(bob))
        perform(Input.Concede(carol.id))
        assertEquals(bob.id, chooses(bob))
    }

    // CR 509.1c, d: a creature with a cost to block isn't made to block; chosen all the same, its controller pays or not, and if not the blocks are chosen
    // again without it
    @Test
    fun theCostToBlockIsItsControllersToPay() {
        fun Scenario.board() {
            libraries()
            alice.battlefield(blockmaster, *mountains())
            bob.battlefield(Plain.ogre, "Plains", "Plains", "Plains")
            alice.battlefield(chains)
            attach(chains, Plain.ogre)
            command(alice)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(blockmaster)
            playOut()
            advanceTo(TurnStep.DeclareBlockers)
            assertEquals(alice.id, chooses(bob))
        }
        scenario { board(); bob.blocks(); expect { Plain.ogre.zone shouldBe Zone.Battlefield } }
        scenario {
            board()
            bob.blocks(Plain.ogre to blockmaster)
            val asked = assertIs<Decision.May>(pending)
            assertEquals(bob.id, asked.player)
            assertEquals(bob.id, chooses(bob))
            answer(Answer.YesNo(false))
            assertEquals(null, pending)
            // Nothing else can block, so nothing is left to choose (P5)
            assertEquals(true, state.combat?.blocksDecided)
            assertEquals(alice.id, state.priority.holder)
            expect { "Plains".tapped shouldBe false }
        }
        scenario {
            bob.battlefield(Plain.bear)
            board()
            bob.blocks(Plain.ogre to blockmaster, Plain.bear to blockmaster)
            answer(Answer.YesNo(false))
            assertEquals(alice.id, chooses(bob))
            assertFails { bob.blocks(Plain.ogre to blockmaster, Plain.bear to blockmaster) }
            bob.blocks(Plain.bear to blockmaster)
            assertEquals(listOf(card(Plain.bear)), state.combat?.blockers?.map { it.id })
        }
        scenario {
            board()
            bob.blocks(Plain.ogre to blockmaster)
            answer(Answer.YesNo(true))
            while (pending is Decision.ManaPayment) answer(Answer.ManaPayment((pending as Decision.ManaPayment).suggestion))
            assertEquals(listOf(card(Plain.ogre)), state.combat?.blockers?.map { it.id })
            expect { "Plains".tapped shouldBe true }
        }
    }
}
