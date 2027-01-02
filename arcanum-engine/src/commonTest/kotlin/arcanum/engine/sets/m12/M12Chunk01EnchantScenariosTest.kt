package arcanum.engine.sets.m12

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Magic 2012 chunk 01 in play: the invented names carry the oracle text of Arachnus Web, Brink of Disaster, Ice Cage and Lure. The chunk's other
 * Auras play as wordings other sets already play and are parser tests only.
 */
class M12Chunk01EnchantScenariosTest {
    private val heifer = Cards.invent("Thornback Heifer", "{1}{G}", "Creature — Ox", "", "2/2")
    private val finch = Cards.invent("Cloudskimmer Finch", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val warden = Cards.invent("Tireless Hedge Warden", "{2}{W}", "Creature — Human", "Vigilance", "2/2")
    private val flinger = Cards.invent("Needle Flinger", "{2}{R}", "Creature — Goblin", "{T}: Needle Flinger deals 1 damage to any target.", "1/1")
    private val charm = Cards.invent("Bracing Charm Stone", "{2}", "Artifact", "{T}: Target creature gets +1/+1 until end of turn.")
    private val bulk = Cards.invent("Sudden Bulk Surge", "{G}", "Instant", "Target creature gets +3/+0 until end of turn.")
    private val thinning = Cards.invent("Thinning Glance", "{U}", "Instant", "Target creature gets -2/-0 until end of turn.")

    private val snare = Cards.invent("Snare of the Lurker", "{2}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
        At the beginning of the end step, if enchanted creature's power is 4 or greater, destroy this Aura.
    """)
    private val verge = Cards.invent("Verge of Ruin", "{2}{B}{B}", "Enchantment — Aura", """
        Enchant creature or land
        When enchanted permanent becomes tapped, destroy it.
    """)
    private val cell = Cards.invent("Glacial Cell", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
        When enchanted creature becomes the target of a spell or ability, destroy this Aura.
    """)
    private val scent = Cards.invent("Beguiling Scent", "{1}{G}{G}", "Enchantment — Aura", """
        Enchant creature
        All creatures able to block enchanted creature do so.
    """)

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean {
        assertEquals(player.id, state.priority.holder)
        return Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }
    }

    // ---- Snare of the Lurker (Arachnus Web)

    // CR 513.1, 603.4, 701.8a: the end step of a player who controls neither; the pump still lasts (CR 514.2), and only the Aura goes
    @Test
    fun snareLetsGoOfAStrongCreatureInAnyPlayersEndStep() = scenario(players = 3) {
        alice.battlefield(snare)
        bob.battlefield(heifer)
        bob.hand(bulk)
        attach(snare, heifer)
        turn(number = 3, active = carol, priority = bob)
        bob.castsWithoutCosts(bulk, target = heifer)
        playOut()
        expect {
            heifer.power shouldBe 5
            snare.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        playOut()
        expect {
            alice.graveyard has snare
            heifer.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4, 513.2: power 2 triggers nothing, and a power that reaches 4 only once the end step has begun is too late for this turn
    @Test
    fun snareHoldsACreatureThatGrowsTooLate() = scenario {
        alice.battlefield(snare)
        bob.battlefield(heifer)
        bob.hand(bulk)
        attach(snare, heifer)
        beginStep(TurnStep.End, active = bob)
        expect { stack.size shouldBe 0 }
        bob.castsWithoutCosts(bulk, target = heifer)
        allPass()
        expect {
            heifer.power shouldBe 5
            stack.size shouldBe 0
            snare.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4: asked again as the ability resolves
    @Test
    fun snareHoldsACreatureShrunkInResponse() = scenario {
        alice.battlefield(snare)
        bob.battlefield(heifer)
        bob.hand(bulk)
        alice.hand(thinning)
        attach(snare, heifer)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(bulk, target = heifer)
        playOut()
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        alice.castsWithoutCosts(thinning, target = heifer)
        playOut()
        expect {
            heifer.power shouldBe 3
            stack.size shouldBe 0
            snare.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Verge of Ruin (Brink of Disaster)

    // CR 603.2e, 605.3a: the land is tapped for mana, the mana is spent, and then the land is destroyed
    @Test
    fun vergeDestroysALandTappedForMana() = scenario {
        alice.battlefield(verge)
        bob.battlefield("Forest", heifer)
        bob.hand(bulk)
        attach(verge, "Forest")
        turn(number = 2, active = bob)
        bob.casts(bulk, target = heifer)
        expect { stack.size shouldBe 2 }
        playOut()
        expect {
            bob.graveyard has "Forest"
            alice.graveyard has verge
            heifer.power shouldBe 5
        }
    }

    // CR 508.1f: attacking taps it, and it is gone before blocks and damage
    @Test
    fun vergeDestroysAnAttacker() = scenario(players = 3) {
        alice.battlefield(verge)
        bob.battlefield(heifer)
        attach(verge, heifer)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(heifer, defender = "carol")
        expect { stack.size shouldBe 1 }
        playOut()
        expect {
            bob.graveyard has heifer
            alice.graveyard has verge
            carol.life shouldBe 20
        }
    }

    // CR 702.20b: an attacker with vigilance doesn't become tapped
    @Test
    fun vergeSparesAnAttackerWithVigilance() = scenario {
        alice.battlefield(verge)
        bob.battlefield(warden)
        attach(verge, warden)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(warden)
        expect { stack.size shouldBe 0 }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            warden.zone shouldBe Zone.Battlefield
            alice.life shouldBe 18
        }
    }

    // ---- Glacial Cell (Ice Cage)

    // CR 603.2e, 603.3b: a third player's ability counts too; the trigger resolves first, so the freed creature can act before that ability resolves
    @Test
    fun cellBreaksBeforeTheTargetingAbilityResolves() = scenario(players = 3) {
        alice.battlefield(cell)
        bob.battlefield(flinger)
        carol.battlefield(charm)
        attach(cell, flinger)
        turn(number = 3, active = carol)
        carol.activates(charm, target = flinger)
        expect { stack.size shouldBe 2 }
        while (state.priority.holder != bob.id) passPriority()
        assertEquals(false, canActivate(bob, flinger))
        resolve()
        expect {
            alice.graveyard has cell
            stack.size shouldBe 1
            flinger.power shouldBe 1
        }
        while (state.priority.holder != bob.id) passPriority()
        assertEquals(true, canActivate(bob, flinger))
        playOut()
        expect { flinger.power shouldBe 2 }
    }

    // ---- Beguiling Scent (Lure)

    // CR 509.1c: every creature of the defending player that can block it must, all of them at once
    @Test
    fun scentDrawsEveryBlockerOfTheDefendingPlayer() = scenario(players = 3) {
        scentedAttack(heifer)
        assertFailsWith<IllegalArgumentException> { carol.blocks(finch to heifer) }
    }

    // CR 509.1c, 802.4: the third player's creature has nothing to do with it
    @Test
    fun scentAsksNothingOfTheThirdPlayer() = scenario(players = 3) {
        scentedAttack(heifer)
        carol.blocks(finch to heifer, flinger to heifer)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 20
            alice.graveyard has heifer
            warden.zone shouldBe Zone.Battlefield
        }
    }

    private fun Scenario.scentedAttack(attacker: String) {
        alice.battlefield(attacker, scent)
        bob.battlefield(warden)
        carol.battlefield(finch, flinger)
        attach(scent, attacker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 509.1c, 702.9b: only creatures able to block: one without flying can't block a flyer, and a declaration without it is legal
    @Test
    fun scentDoesntAskACreatureThatCantBlock() = scenario {
        alice.battlefield(finch, scent)
        bob.battlefield(heifer)
        attach(scent, finch)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(finch)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 19 }
    }
}
