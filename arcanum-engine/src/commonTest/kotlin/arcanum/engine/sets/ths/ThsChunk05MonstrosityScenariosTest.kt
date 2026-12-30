package arcanum.engine.sets.ths

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.veil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** Chunk 5 of THS: monstrosity (CR 701.37): what each creature does as it becomes monstrous, and what it can do while it is. */
class ThsChunk05MonstrosityScenariosTest {
    private fun monster(name: String, cost: String, type: String, pt: String, text: String): String = Cards.invent(name, cost, type, text.trimIndent(), pt)

    private val warder = monster("Hundredfold Warder", "{2}{W}{W}", "Creature — Giant", "3/5", """
        Vigilance
        {3}{W}{W}{W}: Monstrosity 3. (If this creature isn't monstrous, put three +1/+1 counters on it and it becomes monstrous.)
        As long as this creature is monstrous, it has reach and can block an additional ninety-nine creatures each combat.
    """)
    private val skorathos = monster("Skorathos, Devourer of Fields", "{2}{G}{G}", "Legendary Creature — Hydra", "5/5", """
        {X}{X}{G}: Monstrosity X. (If this creature isn't monstrous, put X +1/+1 counters on it and it becomes monstrous.)
        When Skorathos becomes monstrous, it deals X damage divided as you choose among any number of target creatures your opponents control. Each of those creatures deals damage equal to its power to Skorathos.
    """)
    private val kraken = monster("Hullcrusher Kraken", "{4}{U}{U}", "Creature — Kraken", "6/6", """
        {6}{U}{U}: Monstrosity 4. (If this creature isn't monstrous, put four +1/+1 counters on it and it becomes monstrous.)
        When this creature becomes monstrous, tap up to four target creatures. Those creatures don't untap during their controllers' untap steps for as long as you control this creature.
    """)
    private val wyrm = monster("Cinderstorm Wyrm", "{3}{R}{R}", "Creature — Dragon", "4/4", """
        Flying, haste, protection from white
        {5}{R}{R}: Monstrosity 3. (If this creature isn't monstrous, put three +1/+1 counters on it and it becomes monstrous.)
        When this creature becomes monstrous, it deals damage to each opponent equal to the number of cards in that player's hand.
    """)
    private val titan = monster("Bronze Titan of Meletis", "{8}", "Artifact Creature — Golem", "10/10", """
        Defender, indestructible
        {10}: Monstrosity 10. (If this creature isn't monstrous, put ten +1/+1 counters on it and it becomes monstrous.)
        As long as this creature is monstrous, it has trample and can attack as though it didn't have defender.
    """)
    private val breaker = monster("Acropolis Breaker", "{2}{R}{G}", "Creature — Cyclops", "4/4", """
        Trample, protection from enchantments
        {4}{R}{G}: Monstrosity 3. (If this creature isn't monstrous, put three +1/+1 counters on it and it becomes monstrous.)
        Whenever this creature deals combat damage to a player, if this creature is monstrous, destroy target enchantment that player controls.
    """)
    private val leviathan = monster("Straitlock Leviathan", "{3}{U}{U}", "Creature — Octopus", "5/5", """
        This creature can't attack unless defending player controls an Island.
        {5}{U}{U}: Monstrosity 3. (If this creature isn't monstrous, put three +1/+1 counters on it and it becomes monstrous.)
        When this creature becomes monstrous, target land becomes an Island in addition to its other types.
    """)
    private val giant = monster("Faultline Giant", "{3}{R}{R}", "Creature — Giant", "5/4", """
        {6}{R}{R}: Monstrosity 3. (If this creature isn't monstrous, put three +1/+1 counters on it and it becomes monstrous.)
        When this creature becomes monstrous, creatures without flying your opponents control can't block this turn.
    """)
    private val python = monster("Barrow Python", "{4}{G}{G}", "Creature — Snake", "5/5", """
        This spell costs {1} less to cast for each creature card in your graveyard.
        {7}{G}{G}: Monstrosity 5. This ability costs {1} less to activate for each creature card in your graveyard. (If this creature isn't monstrous, put five +1/+1 counters on it and it becomes monstrous.)
    """)
    private val harpy = Cards.invent("Skycleft Harpy", "{2}{B}", "Creature — Harpy", "Flying", "2/2")
    private val claim = Cards.invent("Wrongful Claim", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }
    private fun Scenario.damageOn(name: String): Int? = view()[card(name)]?.obj?.damage

    // ---- Hundredfold Warder

    // CR 509.1a, 702.17b: before it's monstrous, one attacker and none that flies
    @Test
    fun warderBlocksOneCreatureWithoutFlying() = scenario {
        alice.battlefield(calf, ogre, harpy)
        bob.battlefield(warder)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, ogre, harpy)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(warder to calf, warder to ogre) }
        assertFails { bob.blocks(warder to harpy) }
        bob.blocks(warder to ogre)
    }

    // CR 611.3a, 509.1b
    @Test
    fun monstrousWarderBlocksThemAll() = scenario {
        alice.battlefield(calf, ogre, harpy)
        bob.battlefield(warder)
        bob.activatesWithoutCosts(warder)
        playOut()
        expect { warder.counters(p1p1) shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, ogre, harpy)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(warder to calf, warder to ogre, warder to harpy)
    }

    // ---- Skorathos

    /** Skorathos becomes monstrous with X = [x]; its trigger is put on the Stack with [shares] of the damage. */
    private fun Scenario.devours(x: Int, vararg shares: Pair<String, Int>) {
        alice.activatesWithoutCosts(skorathos, x = x)
        resolve()
        answer(Answer.Targets(shares.map { target(it.first) }))
        if (pending is Decision.Divide) answer(Answer.Division(shares.map { Share(target(it.first), it.second) }))
        assertEquals(1, state.stack.size)
    }

    // CR 608.2c, 608.2f, 704.3: the Calf, dealt lethal damage, deals its own before it dies
    @Test
    fun theDevouredBiteBack() = scenario(players = 3) {
        alice.battlefield(skorathos)
        bob.battlefield(calf)
        carol.battlefield(ogre)
        devours(3, calf to 2, ogre to 1)
        playOut()
        expect {
            skorathos.counters(p1p1) shouldBe 3
            calf.zone shouldBe Zone.Graveyard
        }
        assertEquals(1, damageOn(ogre))
        assertEquals(6, damageOn(skorathos))
    }

    // CR 608.2b: the target that is gone isn't dealt damage and deals none; the other's share stays
    @Test
    fun aTargetGoneDealsNothing() = scenario(players = 3) {
        alice.battlefield(skorathos)
        bob.battlefield(calf)
        carol.battlefield(ogre)
        devours(3, calf to 2, ogre to 1)
        move(calf, Zone.Graveyard)
        playOut()
        assertEquals(1, damageOn(ogre))
        assertEquals(4, damageOn(skorathos))
    }

    // CR 608.2c: the creature deals its damage although Skorathos's to it was prevented
    @Test
    fun aProtectedCreatureStillBites() = scenario {
        alice.battlefield(skorathos)
        bob.battlefield(ogre)
        bob.hand(veil)
        devours(2, ogre to 2)
        bob.castsWithoutCosts(veil, target = ogre)
        playOut()
        assertEquals(0, damageOn(ogre))
        assertEquals(4, damageOn(skorathos))
    }

    // CR 113.7a, 608.2h: Skorathos gone still deals its damage
    @Test
    fun skorathosGoneStillDevours() = scenario {
        alice.battlefield(skorathos)
        bob.battlefield(ogre)
        devours(2, ogre to 2)
        move(skorathos, Zone.Graveyard)
        playOut()
        assertEquals(2, damageOn(ogre))
    }

    // CR 701.37a, b, 601.2d: X = 0 makes it monstrous, with no damage to divide and so no targets; later it can't become monstrous again
    @Test
    fun zeroIsMonstrousToo() = scenario {
        alice.battlefield(skorathos)
        bob.battlefield(ogre)
        alice.activatesWithoutCosts(skorathos, x = 0)
        playOut()
        alice.activatesWithoutCosts(skorathos, x = 2)
        playOut(ogre)
        assertEquals(0, damageOn(ogre))
        expect { skorathos.counters(p1p1) shouldBe 0 }
    }

    // ---- Hullcrusher Kraken

    // CR 502.3: each through its own controller's untap steps; the Calf isn't held
    @Test
    fun krakenHoldsCreaturesOfTwoPlayers() = scenario(players = 3) {
        libraries()
        alice.battlefield(kraken)
        bob.battlefield(ogre)
        bob.battlefield(calf, tapped = true)
        carol.battlefield(behemoth)
        alice.activatesWithoutCosts(kraken)
        playOut(ogre, behemoth)
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            ogre.tapped shouldBe true
            calf.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { behemoth.tapped shouldBe true }
    }

    // CR 611.2b: over for good once Alice loses control of the Kraken, also when she gets it back
    @Test
    fun theHoldEndsWithControlOfTheKraken() = scenario {
        libraries()
        alice.battlefield(kraken)
        bob.battlefield(ogre)
        alice.hand(claim)
        bob.hand(claim)
        alice.activatesWithoutCosts(kraken)
        playOut(ogre)
        bob.castsWithoutCosts(claim, target = kraken)
        playOut()
        alice.castsWithoutCosts(claim, target = kraken)
        playOut()
        expect {
            kraken.controller shouldBe alice.id
            ogre.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre.tapped shouldBe false }
    }

    // CR 611.2b: the duration never starts, the tap still happens
    @Test
    fun krakenGoneOnlyTaps() = scenario {
        libraries()
        alice.battlefield(kraken)
        bob.battlefield(ogre)
        alice.activatesWithoutCosts(kraken)
        resolve()
        answer(Answer.Targets(listOf(target(ogre))))
        move(kraken, Zone.Graveyard)
        playOut()
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre.tapped shouldBe false }
    }

    // ---- Cinderstorm Wyrm

    // CR 608.2h, 701.37b: each opponent's hand as the trigger resolves; becoming monstrous happens once
    @Test
    fun wyrmBurnsEachForTheirOwnHand() = scenario(players = 3) {
        alice.battlefield(wyrm)
        alice.hand("Forest", "Forest")
        bob.hand("Forest", "Forest", "Island")
        carol.hand("Swamp")
        alice.activatesWithoutCosts(wyrm)
        resolve()
        move("Island", Zone.Graveyard)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 19
        }
        alice.activatesWithoutCosts(wyrm)
        playOut()
        expect { bob.life shouldBe 18 }
    }

    // ---- The others

    // CR 702.3b, 702.19b
    @Test
    fun titanDefends() = scenario {
        alice.battlefield(titan)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(titan) }
    }

    @Test
    fun monstrousTitanAttacks() = scenario {
        alice.battlefield(titan)
        alice.activatesWithoutCosts(titan)
        playOut()
        expect {
            titan hasKeyword Keyword.Trample
            titan hasKeyword Keyword.Defender
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan)
    }

    // CR 603.4
    @Test
    fun breakerDestroysOnlyWhileMonstrous() = scenario {
        libraries()
        alice.battlefield(breaker)
        bob.battlefield(seal)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(breaker)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 16
            seal.zone shouldBe Zone.Battlefield
        }
        alice.activatesWithoutCosts(breaker)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(breaker)
        advanceTo(TurnStep.DeclareBlockers)
        while (state.turn.step == TurnStep.DeclareBlockers && pending == null) if (state.priority.holder == null) declareNone() else passPriority()
        playOut(seal)
        expect {
            bob.life shouldBe 9
            seal.zone shouldBe Zone.Graveyard
        }
    }

    // CR 508.1c, 305.6, 611.2a: Carol's Swamp is an Island too from then on, and Carol can be attacked
    @Test
    fun leviathanMakesItsOwnIsland() = scenario(players = 3) {
        libraries()
        alice.battlefield(leviathan)
        carol.battlefield("Swamp")
        alice.activatesWithoutCosts(leviathan)
        playOut("Swamp")
        val land = card("Swamp")
        assertEquals(listOf(Subtype("Swamp"), Subtype("Island")), view()[land]!!.characteristics!!.subtypes.toList())
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        assertFails { alice.attacks(leviathan, defender = "bob") }
        alice.attacks(leviathan, defender = "carol")
    }

    // CR 509.1b: the fliers may, and Alice's own creatures aren't touched
    @Test
    fun giantGroundsTheBlockers() = scenario {
        alice.battlefield(giant)
        bob.battlefield(calf, harpy)
        alice.activatesWithoutCosts(giant)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(giant)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(calf to giant) }
        bob.blocks(harpy to giant)
    }

    // CR 602.2b, 601.2f: two creature cards take {2} off the activation; a noncreature card and Bob's graveyard take nothing
    @Test
    fun pythonsAbilityCostsLess() = scenario {
        val lands = Array(7) { "Forest" }
        alice.battlefield(python, *lands)
        alice.graveyard(calf, ogre, "Island")
        bob.graveyard(behemoth)
        alice.activates(python)
        playOut()
        expect {
            python.counters(p1p1) shouldBe 5
        }
        assertEquals(0, state.battlefield.count { state.objOrThrow(it).let { o -> !o.tapped && o.id != card(python) } })
    }
}
