package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/** RNA chunk 01, played: afterlife creatures with an extra block, a tax on opponents during your turn, a sacrifice cost of another
 * nontoken creature, and afterlife under another player's control. */
class RnaChunk01AfterlifeScenariosTest {
    private val knight = Cards.invent("Knight of Laments", "{4}{W}", "Creature — Human Knight", """
        This creature can block an additional creature each combat.
        Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
    """, "3/3")
    private val levy = Cards.invent("Levy Gatherer", "{1}{W}", "Creature — Human Soldier", """
        During your turn, spells your opponents cast cost {1} more to cast and abilities your opponents activate cost {1} more to activate unless they're mana abilities.
        Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
    """, "2/1")
    private val finalGasp = Cards.invent("Knight of the Final Gasp", "{5}{W}{B}", "Creature — Giant Knight", """
        {3}, Sacrifice another nontoken creature: Create a 1/1 white and black Spirit creature token with flying.
        Afterlife 3 (When this creature dies, create three 1/1 white and black Spirit creature tokens with flying.)
    """, "4/4")
    private val acolyte = Cards.invent("Acolyte of Indenture", "{2}{W}", "Creature — Human Cleric",
        "Afterlife 2 (When this creature dies, create two 1/1 white and black Spirit creature tokens with flying.)", "2/1")
    private val plutocrat = Cards.invent("Haughty Plutocrat", "{W}{B}", "Creature — Human Cleric", """
        Vigilance
        Afterlife 1 (When this creature dies, create a 1/1 white and black Spirit creature token with flying.)
    """, "2/1")
    private val pup = Cards.invent("Tollroad Pup", "{G}", "Creature — Dog", "", "1/1")
    private val ram = Cards.invent("Tollroad Ram", "{1}{G}", "Creature — Sheep", "", "2/2")
    private val goat = Cards.invent("Tollroad Goat", "{1}{G}", "Creature — Goat", "", "2/2")
    private val brute = Cards.invent("Tollroad Brute", "{1}{G}", "Creature — Ogre", "{G}: This creature gets +1/+1 until end of turn.", "2/2")
    private val druid = Cards.invent("Tollroad Druid", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val seize = Cards.invent("Seize the Debtor", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")

    private fun Scenario.tappedOf(player: ScenarioPlayer): Int =
        state.battlefield.count { state.obj(it)?.tapped == true && state.obj(it)?.controller == player.id }

    // CR 509.1a: one additional creature: blocking three attackers is refused, two are blocked; CR 510.1d: its 3 damage is divided between
    // them; CR 702.135a: dying from their 3 damage, it leaves its controller a white and black flying Spirit
    @Test
    fun knightBlocksTwoAttackersAndLeavesASpirit() = scenario {
        alice.battlefield(pup, ram, goat)
        bob.battlefield(knight)
        turn(step = TurnStep.DeclareAttackers)
        alice.attacks(pup, ram, goat)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(knight to pup, knight to ram, knight to goat) }
        bob.blocks(knight to pup, knight to ram)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        resolveAll()
        expect {
            alice.graveyard has pup
            alice.graveyard has ram
            bob.graveyard has knight
            bob.life shouldBe 18
            bob.battlefield has "Spirit Token"
            "Spirit Token".colors shouldBe listOf(Color.White, Color.Black)
            "Spirit Token" hasKeyword Keyword.Flying
        }
    }

    // CR 509.1a: the additional block is still of a creature attacking its controller: with three players it can't block one attacking carol
    @Test
    fun knightBlocksOnlyCreaturesAttackingItsController() = scenario(players = 3) {
        alice.battlefield(pup, ram)
        bob.battlefield(knight)
        turn(step = TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(pup), TargetRef.Player(bob.id)), Attack(card(ram), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(knight to pup, knight to ram) }
        bob.blocks(knight to pup)
        expect { knight.zone shouldBe arcanum.api.Zone.Battlefield }
    }

    // CR 601.2f, 602.2b: during alice's turn each opponent's spell and non-mana activated ability costs {1} more, alice's own don't;
    // CR 605.1a: a mana ability is left as it is
    @Test
    fun levyGathererTaxesEachOpponentDuringYourTurn() = scenario(players = 3) {
        alice.battlefield(levy, "Mountain", "Mountain")
        bob.battlefield("Mountain", "Mountain", "Mountain")
        carol.battlefield(brute, druid, "Forest", "Forest", "Forest")
        alice.hand("Magma Needle")
        bob.hand("Storm Spark")
        alice.casts("Magma Needle", target = "carol")
        assertEquals(1, tappedOf(alice))
        allPass()
        alice.passes()
        bob.casts("Storm Spark", target = "alice")
        assertEquals(2, tappedOf(bob))
        allPass()
        alice.passes()
        bob.passes()
        carol.activates(druid)
        assertEquals(1, tappedOf(carol))
        assertEquals(1, carol.pool.size)
        carol.activates(brute)
        assertEquals(2, tappedOf(carol))
        allPass()
        expect {
            carol.life shouldBe 19
            alice.life shouldBe 17
            brute.power shouldBe 3
        }
    }

    // CR 601.2f: "during your turn": on an opponent's own turn their spells cost what they cost
    @Test
    fun levyGathererLeavesOtherTurnsUntaxed() = scenario(players = 3) {
        alice.battlefield(levy)
        bob.battlefield("Mountain", "Mountain")
        bob.hand("Storm Spark")
        turn(number = 2, active = bob)
        bob.casts("Storm Spark", target = "alice")
        assertEquals(1, tappedOf(bob))
        allPass()
        expect { alice.life shouldBe 17 }
    }

    // CR 601.2h, 602.2b: the cost sacrifices another creature that isn't a token (CR 111.1); CR 702.135a, 603.10a: the sacrificed creature's
    // afterlife triggers as it dies and resolves first: three Spirits; then only tokens are left to sacrifice, and the ability can't be activated
    @Test
    fun knightSacrificesOnlyAnotherNontokenCreature() = scenario {
        alice.battlefield(finalGasp, acolyte, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.activates(finalGasp, choosing = listOf(acolyte))
        resolveAll()
        expect {
            alice.graveyard has acolyte
            alice.battlefield.names.count { it == "Spirit Token" } shouldBe 3
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(finalGasp) }
    }

    // CR 603.3a: afterlife is controlled by the player who controlled the creature as it died (CR 603.10a): carol, who took it, gets the
    // Spirit; the card goes to its owner's graveyard (CR 404.1)
    @Test
    fun afterlifeGoesToTheControllerAsItDied() = scenario(players = 3) {
        alice.battlefield(plutocrat)
        carol.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        carol.hand(seize, "Storm Spark")
        turn(number = 3, active = carol)
        carol.casts(seize, target = plutocrat)
        allPass()
        expect { plutocrat.controller shouldBe carol.id }
        carol.casts("Storm Spark", target = plutocrat)
        resolveAll()
        expect {
            alice.graveyard has plutocrat
            carol.battlefield has "Spirit Token"
            alice.battlefield lacks "Spirit Token"
            bob.battlefield lacks "Spirit Token"
        }
    }
}
