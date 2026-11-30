package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.decision.Answer
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.decision.Decision
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** AFR fixes: engine fixes found during the set's chunks. Invented cards with the real cards' oracle text. */
class AfrFixesScenariosTest {
    private val squall = Cards.invent("Sudden Squall", "{3}{U}", "Instant",
        "Tap up to two target creatures. Those creatures don't untap during their controllers' next untap steps. Scry 1.")
    private val kraken = Cards.invent("Breaching Kraken", "{7}{U}{U}", "Creature — Kraken",
        "When this creature enters, if you cast it from your hand, tap all nonblue creatures. Those creatures don't untap during their controllers' next untap steps.",
        "9/9")
    private val bear = Cards.invent("AfrFix Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("AfrFix Plain Cub", "{G}", "Creature — Bear", "", "1/1")
    private val delvara = Cards.invent("Delvara, Chaos Mage", "{3}{R}", "Legendary Creature — Elf Shaman", """
        Whenever Delvara attacks, choose target creature you control, then roll a d20.
        1—14 | Create a tapped and attacking token that's a copy of that creature, except it's not legendary and it has "At end of combat, exile this token."
        15—20 | Create one of those tokens. You may roll again.
    """.trimIndent(), "3/2")
    private val tome = Cards.invent("Tome of Grim Shadows", "{B}{B}{B}", "Legendary Artifact — Book", """
        At the beginning of your end step, if you lost 2 or more life this turn, create a 2/2 black Zombie creature token.
        {T}, Exile Tome of Grim Shadows and artifacts you control named Orb of Malgrath and Claw of Malgrath: Create Malgrath, a legendary 8/8 black Zombie God creature token with indestructible and all triggered abilities of the exiled cards.
    """.trimIndent())
    private val orb = Cards.invent("Orb of Malgrath", "{6}", "Legendary Artifact", "At the beginning of your upkeep, you gain 2 life.")
    private val claw = Cards.invent("Claw of Malgrath", "{6}", "Legendary Artifact — Equipment", "Equip {3}")

    // CR 611.2, 502.3: each target stays tapped through its own controller's next untap step: Bob's creature in his turn (2), Carol's in
    // hers (3), not only until the first of those steps
    @Test
    fun squallKeepsEachCreatureTappedThroughItsOwnControllersNextUntap() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(squall)
        alice.library("Island", "Island", "Island")
        bob.battlefield(bear)
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield(cub)
        carol.library("Forest", "Forest", "Forest")
        alice.casts(squall, targets = listOf(bear, cub))
        resolveAll()
        answer(Answer.Objects(emptyList()))
        resolveAll()
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { bear.tapped shouldBe false; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { cub.tapped shouldBe false }
    }

    // CR 603.4, 608.2c, 611.2, 502.3: every nonblue creature is tapped and each skips its own controller's next untap step; the blue
    // Kraken isn't tapped
    @Test
    fun krakenTapsEveryNonblueCreatureUntilEachControllersNextUntap() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Island" })
        alice.hand(kraken)
        alice.library("Island", "Island", "Island")
        bob.battlefield(bear)
        bob.library("Forest", "Forest", "Forest")
        carol.battlefield(cub)
        carol.library("Forest", "Forest", "Forest")
        alice.casts(kraken)
        resolveAll()
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true; kraken.tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { bear.tapped shouldBe true; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect { bear.tapped shouldBe false; cub.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect { cub.tapped shouldBe false }
    }

    private fun delvaraAttacks(vararg rolls: Int, block: arcanum.engine.scenario.Scenario.() -> Unit) = scenario {
        alice.battlefield(delvara, bear)
        bob.library("Forest", "Forest")
        random(*rolls.map { Answer.DieRolls(listOf(it)) }.toTypedArray())
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(delvara)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(bear))))
        resolveAll()
        block()
    }

    // CR 706.3a: 1—14 makes one tapped and attacking copy (CR 508.4), not legendary (CR 707.9b), exiled at end of combat (CR 511.2)
    @Test
    fun delvaraMakesOneAttackingCopyOnALowRoll() = delvaraAttacks(9) {
        val copies = tokens("AfrFix Plain Bear")
        assertEquals(1, copies.size)
        assertTrue(state.combat!!.attackers.any { it.id == copies.single() }, "the copy is attacking")
        assertTrue(state.obj(copies.single())!!.tapped)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        assertEquals(0, tokens("AfrFix Plain Bear").size)
    }

    // CR 706.3c: 15—20 makes a copy and may roll again: the same d20 and table again, until a 1—14 or Alice stops
    @Test
    fun delvaraRollsAgainUntilALowRoll() = delvaraAttacks(17, 20, 3) {
        repeat(2) { answer(Answer.Option("roll again")); resolveAll() }
        assertEquals(3, tokens("AfrFix Plain Bear").size)
        assertTrue(pending !is Decision.ChooseOption, "a 1—14 ends the rolls")
    }

    // CR 706.3c: "may": stopping after a high roll makes just that copy
    @Test
    fun delvaraStopsWhenAliceDeclinesToRollAgain() = delvaraAttacks(16) {
        answer(Answer.Option("stop"))
        resolveAll()
        assertEquals(1, tokens("AfrFix Plain Bear").size)
    }

    // CR 601.2h, 602.2b: the cost exiles the Tome and one artifact of each name; CR 111.3, 707.2: Malgrath is an indestructible legendary
    // 8/8 with the exiled cards' triggered abilities: the Orb's upkeep life and the Tome's end-step Zombie
    @Test
    fun tomeMakesMalgrathWithTheExiledCardsTriggeredAbilities() = scenario {
        alice.battlefield(tome, orb, claw)
        alice.library("Swamp", "Swamp", "Swamp")
        bob.library("Forest", "Forest", "Forest")
        alice.activates(tome)
        resolveAll()
        expect { alice.exile has tome; alice.exile has orb; alice.exile has claw }
        val malgrath = tokens("Malgrath").single()
        val c = view()[malgrath]!!.characteristics!!
        assertEquals(8, c.power); assertEquals(8, c.toughness)
        assertTrue(arcanum.api.Supertype.Legendary in c.supertypes)
        assertEquals(2, c.abilities.count { it.ability is arcanum.api.Ability.Triggered }, "the Tome's and the Orb's triggered abilities")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 602.2b, 601.2h: without an artifact of each name the cost can't be paid
    @Test
    fun tomeNeedsBothNamedArtifacts() = scenario {
        alice.battlefield(tome, orb)
        assertFailsWith<IllegalArgumentException> { alice.activates(tome) }
    }
}
