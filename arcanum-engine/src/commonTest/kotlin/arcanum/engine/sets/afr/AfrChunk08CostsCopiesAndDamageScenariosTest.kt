package arcanum.engine.sets.afr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AFR chunk 08: mana a Class grants that only casts instants and sorceries or gains a Class level, a spell dealing the damage of a cast
 * trigger, a cast restriction on a creature having died, a copy token entering with half the counters, a creature that must attack or
 * block, a coloured cost reduction per spell cast and damage divided among exactly X targets. Invented cards with the real cards' oracle text.
 */
class AfrChunk08CostsCopiesAndDamageScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val sorcerer = Cards.invent("Spellweaver Class", "{U}{R}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        When this Class enters, draw two cards, then discard two cards.
        {U}{R}: Level 2
        Creatures you control have "{T}: Add {U} or {R}. Spend this mana only to cast an instant or sorcery spell or to gain a Class level."
        {3}{U}{R}: Level 3
        Whenever you cast an instant or sorcery spell, that spell deals damage to each opponent equal to the number of instant and sorcery spells you've cast this turn.
    """.trimIndent())
    private val bear = Cards.invent("Afr08 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("Afr08 Plain Cub", "{G}", "Creature — Bear", "", "1/1")
    private val glint = Cards.invent("Afr08 Glint of Insight", "{U}", "Instant", "Draw a card.")
    private val mend = Cards.invent("Afr08 Quick Mend", "{R}", "Instant", "You gain 2 life.")
    private val roamer = Cards.invent("Bleak Roamer", "{1}{B}", "Creature — Goblin Warlock", """
        Flash
        Tragic Backstory — Cast this spell only if a creature died this turn.
    """.trimIndent(), "5/3")
    private val jolt = Cards.invent("Afr08 Searing Jolt", "{R}", "Instant", "Afr08 Searing Jolt deals 3 damage to any target.")
    private val jelly = Cards.invent("Amber Jelly", "{X}{G}", "Creature — Ooze", """
        Trample
        This creature enters with X +1/+1 counters on it.
        Split — When this creature dies, if it had two or more +1/+1 counters on it, create a token that's a copy of it at the beginning of the next end step. The token enters with half that many +1/+1 counters on it, rounded down.
    """.trimIndent(), "0/0")
    private val doom = Cards.invent("Afr08 Plain Doom", "{1}{B}", "Instant", "Destroy target creature.")
    private val golem = Cards.invent("Pig Iron Golem", "{4}", "Artifact Creature — Golem", """
        Vigilance
        This creature attacks or blocks each combat if able.
    """.trimIndent(), "5/3")
    private val lich = Cards.invent("Vaultskull Lich", "{U}{U}{U}{U}", "Creature — Skeleton Wizard", """
        This spell costs {U} less to cast for each instant and sorcery spell you've cast this turn.
        Whenever this creature attacks, exile up to one target instant or sorcery card from your graveyard. Copy it. You may cast the copy.
        You may cast this card from your graveyard by exiling four instant and/or sorcery cards from your graveyard in addition to paying its other costs.
    """.trimIndent(), "4/3")
    private val swarm = Cards.invent("Comet Hailstorm", "{X}{R}{R}{R}", "Sorcery",
        "Comet Hailstorm deals 8 damage divided as you choose among X target creatures and/or planeswalkers.")

    private fun Scenario.payable(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    /** Gains level 2 with the two lands named first. */
    private fun Scenario.level2() {
        alice.activates(sorcerer, ability = 0, paying = listOf("Island#0", "Mountain#0"))
        resolveAll()
    }

    // CR 717.2a, 106.6: the granted mana pays for gaining a Class level; CR 120.1, 603.2: the cast spell deals the damage to each opponent
    @Test
    fun spellweaverClassManaGainsALevelAndSpellsDealDamage() = scenario(players = 3) {
        alice.battlefield(sorcerer, bear, "Island", "Mountain", "Island", "Island", "Mountain", "Mountain", "Island")
        alice.hand(glint)
        alice.library("Island", "Island", "Island")
        level2()
        alice.activates(sorcerer, ability = 1, paying = listOf("$bear:U", "Island#1", "Island#2", "Mountain#1", "Mountain#2"))
        resolveAll()
        expect { bear.tapped shouldBe true }
        alice.casts(glint, paying = listOf("Island#3"))
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 106.6: the granted mana can't pay for a creature spell
    @Test
    fun spellweaverClassManaDoesNotCastCreatures() = scenario {
        alice.battlefield(sorcerer, bear, "Island", "Mountain")
        alice.hand(cub)
        level2()
        assertFalse(payable(cub), "only the bear's restricted mana is left")
    }

    // CR 601.3: castable only after a creature died this turn (CR 700.4)
    @Test
    fun bleakRoamerNeedsACreatureToHaveDied() = scenario {
        alice.battlefield("Swamp", "Swamp", "Mountain")
        bob.battlefield(cub)
        alice.hand(roamer, jolt)
        assertFalse(payable(roamer), "no creature died yet")
        alice.casts(jolt, target = cub)
        resolveAll()
        assertTrue(payable(roamer), "a creature died")
        alice.casts(roamer)
        resolveAll()
        expect { alice.battlefield has roamer }
    }

    // CR 603.10a: five counters as it last existed; CR 603.7: at the next end step; CR 122.6, 107.1a: the copy enters with two
    @Test
    fun amberJellySplitsWithHalfItsCounters() = scenario {
        alice.battlefield(jelly, counters = listOf(p1p1 to 5))
        alice.battlefield("Swamp", "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = jelly)
        resolveAll()
        expect { alice.graveyard has jelly }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.battlefield has jelly
            jelly.counters(p1p1) shouldBe 2
            jelly.power shouldBe 2
        }
    }

    // CR 603.4: with one counter it doesn't split
    @Test
    fun amberJellyWithOneCounterDoesNotSplit() = scenario {
        alice.battlefield(jelly, counters = listOf(p1p1 to 1))
        alice.battlefield("Swamp", "Swamp")
        alice.hand(doom)
        alice.casts(doom, target = jelly)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield lacks jelly }
    }

    // CR 509.1c: it must block if able
    @Test
    fun pigIronGolemMustBlock() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(golem)
        bob.battlefield(cub)
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(cub)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { alice.blocks() }
        alice.blocks(golem to cub)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.graveyard has cub }
    }

    // CR 601.2f: {U} less for each of the two instants cast this turn
    @Test
    fun vaultskullLichCostsLessForEachInstant() = scenario {
        alice.battlefield("Island", "Island", "Island", "Mountain")
        alice.hand(lich, glint, mend)
        alice.library("Island", "Island")
        alice.casts(glint, paying = listOf("Island#0"))
        resolveAll()
        alice.casts(mend, paying = listOf("Mountain"))
        resolveAll()
        alice.casts(lich)
        resolveAll()
        expect { alice.battlefield has lich }
    }

    // CR 601.2d: X = 2 targets share the 8 damage, each at least 1
    @Test
    fun cometHailstormDividesAmongXTargets() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(bear, golem)
        alice.hand(swarm)
        alice.casts(swarm, targets = listOf(bear, golem), x = 2)
        assertTrue(pending is Decision.Divide, "pending: $pending")
        answer(Answer.Division(listOf(Share(target(bear), 2), Share(target(golem), 6))))
        playOut()
        expect {
            bob.graveyard has bear
            bob.graveyard has golem
        }
    }
}
