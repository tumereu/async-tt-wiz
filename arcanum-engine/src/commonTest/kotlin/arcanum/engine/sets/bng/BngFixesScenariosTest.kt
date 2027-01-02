package arcanum.engine.sets.bng

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** Born of the Gods fixes in play: a creature chosen to block (or attack) that is gone, another player's or no creature any more once the costs to
 * block are paid never becomes a blocking creature (CR 509.1g), and what follows from that. */
class BngFixesScenariosTest {
    private val gatekeeper = Cards.invent("Tollgate Butcher", "{1}{B}", "Creature — Human Warrior",
        "This creature can't block unless you sacrifice a creature.", "1/4")
    private val sentry = Cards.invent("Votive Sentry", "{1}{B}", "Creature — Human Soldier",
        "This creature can't block unless you sacrifice an enchantment.\nWhenever this creature blocks, you gain 5 life.", "1/4")
    private val herald = Cards.invent("Causeway Herald", "{W}", "Creature — Human", "Whenever this creature blocks, you gain 1 life.", "1/4")
    private val twin = Cards.invent("Twinspear Lookout", "{1}{G}", "Creature — Human Scout",
        "This creature can block an additional creature each combat.", "1/6")
    private val runner = Cards.invent("Causeway Runner", "{1}{R}", "Creature — Satyr",
        "Whenever this creature becomes blocked, you gain 5 life.\nWhenever this creature attacks and isn't blocked, you gain 2 life.", "3/3")
    private val terror = Cards.invent("Causeway Terror", "{1}{B}", "Creature — Horror",
        "Menace\nWhenever this creature becomes blocked by a creature, you gain 1 life.", "3/3")
    private val leash = Cards.invent("Siren's Tether", "{2}{U}{U}", "Enchantment — Aura", "Enchant creature\nYou control enchanted creature.")
    private val spark = Cards.invent("Forge-Breath Waking", "{1}{U}", "Enchantment — Aura",
        "Enchant artifact\nEnchanted artifact is a creature with base power and toughness 4/4 in addition to its other types.")
    private val relic = Cards.invent("Cracked Votive Bowl", "{2}", "Artifact", "")
    private val god = Cards.invent("Ianthe, Keeper of Thresholds", "{2}{W}", "Legendary Enchantment Creature — God", """
        As long as your devotion to white is less than three, Ianthe isn't a creature.
        Whenever Ianthe attacks or blocks, you gain 5 life.
    """, "4/4")
    private val altar = Cards.invent("Whitestone Votary Altar", "{W}{W}", "Enchantment", "")
    private val banner = Cards.invent("Plain Votive Banner", "{1}", "Enchantment", "")
    private val zealot = Cards.invent("Offering Zealot", "{1}{R}", "Creature — Human Warrior",
        "This creature can't attack unless you sacrifice an enchantment.", "2/2")
    private val turncoat = Cards.invent("Homesick Marauder", "{1}{R}", "Creature — Human Pirate",
        "This creature can't attack unless you return a creature you control to its owner's hand.", "2/2")

    /** The blocking creatures, each with what it blocks. */
    private fun Scenario.blocking() = state.combat!!.blockers.associate { it.id to it.attackers.toSet() }

    private fun Scenario.isBlocked(name: String) = state.combat!!.attackers.single { it.id == card(name) }.blocked

    // CR 509.1g–i, 509.3a, c, g: a chosen blocker sacrificed to pay another's cost to block never becomes a blocking creature: it doesn't "block", and
    // the attacker it was chosen for isn't blocked and deals its damage to the player. With a creature that wasn't chosen sacrificed, both block
    @Test
    fun aBlockerSacrificedToPayDoesntBlock() {
        for ((paid, lives) in listOf(herald to (22 to 17), ox to (25 to 21))) scenario {
            alice.battlefield(runner, bear)
            bob.battlefield(gatekeeper, herald, ox)
            attacksToBlocks(alice, runner, bear)
            bob.blocks(gatekeeper to bear, herald to runner)
            playOut(paid)
            assertEquals(paid == ox, isBlocked(runner))
            assertEquals(true, isBlocked(bear))
            assertEquals(mapOf(gatekeeper to bear, herald to runner).filterKeys { it != paid }.map { (b, a) -> card(b) to setOf(card(a)) }.toMap(), blocking())
            advanceTo(TurnStep.EndOfCombat)
            expect {
                bob.graveyard has paid
                alice.life shouldBe lives.first
                bob.life shouldBe lives.second
            }
        }
    }

    // CR 509.1f, g: also one sacrificed to pay its own cost
    @Test
    fun aBlockerSacrificedToItsOwnCostDoesntBlock() = scenario {
        alice.battlefield(runner)
        bob.battlefield(gatekeeper)
        attacksToBlocks(alice, runner)
        bob.blocks(gatekeeper to runner)
        playOut(gatekeeper)
        assertEquals(emptyMap(), blocking())
        assertEquals(false, isBlocked(runner))
        expect {
            bob.graveyard has gatekeeper
            alice.life shouldBe 22
        }
    }

    // CR 509.1b, g, h: with menace, one of two chosen blockers sacrificed: the restriction was obeyed before the costs and isn't checked again, so the
    // other one blocks it alone; CR 509.3d: "becomes blocked by a creature" triggers for that one only
    @Test
    fun theOtherBlockerOfAMenacingAttackerStillBlocks() = scenario {
        alice.battlefield(terror)
        bob.battlefield(gatekeeper, herald)
        attacksToBlocks(alice, terror)
        bob.blocks(gatekeeper to terror, herald to terror)
        playOut(herald)
        assertEquals(mapOf(card(gatekeeper) to setOf(card(terror))), blocking())
        assertEquals(true, isBlocked(terror))
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
    }

    // CR 509.1g, h: a blocker chosen for two attackers and sacrificed blocks neither: the one another creature blocks too is blocked by that one
    @Test
    fun aSacrificedBlockerOfTwoAttackersBlocksNeither() = scenario {
        alice.battlefield(runner, bear)
        bob.battlefield(gatekeeper, twin)
        attacksToBlocks(alice, runner, bear)
        bob.blocks(gatekeeper to bear, twin to runner, twin to bear)
        playOut(twin)
        assertEquals(mapOf(card(gatekeeper) to setOf(card(bear))), blocking())
        assertEquals(listOf(false, true), listOf(isBlocked(runner), isBlocked(bear)))
        expect { alice.life shouldBe 22 }
    }

    // CR 509.1g: the Tether sacrificed, the Herald Bob chose is Carol's again as blocks are made, so it doesn't block for Bob; CR 802.4: Carol, who had nothing
    // to block with before, declares after him, with it. The attackers become unblocked or blocked once she has (CR 509.1h)
    @Test
    fun aBlockerBackUnderItsOwnersControlBlocksForItsOwnerInstead() = scenario(players = 3) {
        alice.battlefield(runner, ox, bear)
        bob.battlefield(sentry, leash)
        carol.battlefield(herald)
        attach(leash, herald)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(runner to bob, ox to bob, bear to carol).map { (a, d) -> Attack(card(a), TargetRef.Player(d.id)) }))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sentry to ox, herald to runner)
        playOut(leash)
        assertEquals(mapOf(card(sentry) to setOf(card(ox))), blocking())
        assertEquals(setOf(herald to bear), pairsOf(carol))
        carol.blocks(herald to bear)
        playOut()
        assertEquals(mapOf(card(sentry) to setOf(card(ox)), card(herald) to setOf(card(bear))), blocking())
        assertEquals(listOf(false, true, true), listOf(isBlocked(runner), isBlocked(ox), isBlocked(bear)))
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 25
            carol.life shouldBe 21
        }
    }

    // CR 509.1g, 506.4, 509.3a: the attacker stopped being a creature as the cost was paid and was removed from combat: the Sentry blocks (its ability
    // triggers), but nothing (CR 510.1d)
    @Test
    fun aBlockerOfAnAttackerThatLeftCombatBlocksNothing() = scenario {
        alice.battlefield(relic)
        bob.battlefield(sentry, spark)
        attach(spark, relic)
        attacksToBlocks(alice, relic)
        bob.blocks(sentry to relic)
        playOut(spark)
        assertEquals(emptyList(), state.combat!!.attackers)
        assertEquals(mapOf(card(sentry) to emptySet()), blocking())
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 25 }
    }

    // CR 506.3, 508.1k, 509.1g: only a creature can attack or block: with the Altar sacrificed the God isn't one as blockers (attackers) are made; with
    // the Banner sacrificed it still is
    @Test
    fun aGodNoLongerACreatureNeitherBlocksNorAttacks() {
        for ((paid, life) in listOf(altar to 25, banner to 30)) scenario {
            alice.battlefield(runner, bear)
            bob.battlefield(sentry, god, altar, banner)
            attacksToBlocks(alice, runner, bear)
            bob.blocks(sentry to bear, god to runner)
            playOut(paid)
            assertEquals(paid == banner, isBlocked(runner))
            expect { bob.life shouldBe life }
        }
        for ((paid, life) in listOf(altar to 20, banner to 25)) scenario {
            alice.battlefield(zealot, god, altar, banner)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(zealot, god)
            playOut(paid)
            assertEquals(listOf(zealot, god).filter { paid == banner || it != god }.map { card(it) }, state.combat?.attackers?.map { it.id })
            expect { alice.life shouldBe life }
        }
    }

    // CR 508.1k, 508.8: the only chosen attacker returned to pay its own cost: no creature is declared as an attacker, so there is no declare blockers step
    @Test
    fun theOnlyAttackerReturnedToPaySkipsToTheEndOfCombat() = scenario {
        alice.battlefield(turncoat)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(turncoat)
        playOut(turncoat)
        expect { alice.hand has turncoat }
        assertEquals(TurnStep.DeclareAttackers, state.turn.step)
        allPass()
        assertEquals(TurnStep.EndOfCombat, state.turn.step)
    }
}
