package arcanum.engine.sets.reaudit

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.CastWay
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.soulbond.Soulbond
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 35 (push 2026-12-22), played: a soulbond pair ends at once, within a resolution too, and as one of the two phases
 * out (CR 702.95e, 702.26f), and cards spliced onto an overloaded spell (CR 702.47a, 702.96a, b). The cards are invented, with real cards'
 * oracle wording.
 */
class ReauditCr35ScenariosTest {
    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 3, 4. A soulbond pair ends at once (CR 702.95e)

    private val packleader = Cards.invent("Silverbond Packleader C35", "{4}{G}{G}", "Creature — Wolf", """
        Soulbond
        As long as this creature is paired with another creature, each of those creatures gets +4/+4.
    """.trimIndent(), "4/4")
    private val bear = Cards.invent("Grove Bear C35", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Meadow Ox C35", "{1}{G}", "Creature — Ox", "", "3/3")
    private val reins = Cards.invent("Reins of Ruin C35", "{3}{R}{R}", "Sorcery", "Gain control of target creature until end of turn. Untap it. " +
        "It gains haste until end of turn. You may sacrifice it. If you do, draw cards equal to its power.")
    private val veil = Cards.invent("Veil Step C35", "{W}", "Instant", "Target creature phases out.")

    private fun Scenario.partnerOf(name: String): String? = Soulbond.partner(state, card(name))?.let { nameOf(state.objOrThrow(it)) }

    /** Bob's Packleader paired with his Bear as the Bear enters. */
    private fun Scenario.pairBobs() {
        bob.battlefield(packleader)
        bob.hand(bear)
        bob.castsWithoutCosts(bear)
        playOut()
        assertEquals(bear, partnerOf(packleader))
        expect { packleader.power shouldBe 8 }
    }

    // CR 702.95e: unpaired the moment Alice gains control of it, so it is sacrificed as a 4/4
    @Test
    fun aStolenCreatureIsUnpairedWithinTheSameResolution() = scenario(players = 3) {
        libraries()
        alice.hand(reins)
        pairBobs()
        alice.castsWithoutCosts(reins, target = packleader)
        playOut()
        expect {
            bob.graveyard has packleader
            alice.hand.size shouldBe 4
            bear.power shouldBe 2
        }
        assertEquals(null, partnerOf(bear))
    }

    // CR 702.26b, f, 702.95a, e: the pair ends as the partner phases out; the next creature can be paired, and the one phasing in is unpaired
    @Test
    fun aCreatureWhosePartnerPhasesOutIsUnpairedForGood() = scenario(players = 3) {
        libraries()
        alice.hand(veil)
        bob.hand(ox)
        pairBobs()
        alice.castsWithoutCosts(veil, target = bear)
        playOut()
        assertTrue(state.objOrThrow(card(bear)).phasedOut)
        expect { packleader.power shouldBe 4 }
        bob.castsWithoutCosts(ox)
        playOut()
        assertEquals(ox, partnerOf(packleader))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertTrue(!state.objOrThrow(card(bear)).phasedOut, "phased in during Bob's untap step")
        assertEquals(null, partnerOf(bear))
        expect {
            packleader.power shouldBe 8
            ox.power shouldBe 7
            bear.power shouldBe 2
        }
    }

    // CR 702.26f: nor does the old pair come back when nothing else was paired meanwhile
    @Test
    fun aPairDoesntComeBackAsThePartnerPhasesIn() = scenario {
        libraries()
        alice.hand(veil)
        pairBobs()
        alice.castsWithoutCosts(veil, target = packleader)
        playOut()
        expect { bear.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(null, partnerOf(packleader))
        expect { packleader.power shouldBe 4 }
    }

    // ---- 5. Splice onto an overloaded spell (CR 702.47a, 702.96a, 601.2b)

    private val overload = "(You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")"
    private fun splice(cost: String) = "Splice onto instant or sorcery $cost (As you cast an instant or sorcery spell, you may reveal this card " +
        "from your hand and pay its splice cost. If you do, add this card's effects to that spell.)"
    private val echo = Cards.invent("Hollow Echo C35", "{2}{B}", "Sorcery", "Target player discards two cards.\nOverload {3}{B}{B} $overload")
    private val glimmer = Cards.invent("Glimmerdraw C35", "{1}{U}", "Instant", "Draw a card.\n${splice("{2}{U}")}")
    private val growth = Cards.invent("Sudden Sprouting C35", "{G}", "Instant", "Target creature gets +2/+2 until end of turn.\n${splice("{G}")}")

    private fun Scenario.castEcho(way: CastWay) {
        perform(Input.Cast(alice.id, card(echo), way))
        assertTrue(pending is Decision.May, "a splice question: $pending")
        alice.answers(Answer.YesNo(true))
    }

    // CR 702.47a, b, 702.96a: each player discards two cards, then the caster draws one; both costs are paid, the spliced card stays in hand
    @Test
    fun aCardIsSplicedOntoAnOverloadedSpell() = scenario(players = 3) {
        libraries()
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Island", "Island", "Island")
        alice.hand(echo, glimmer, "Plains", "Forest")
        bob.hand("Plains", "Forest")
        carol.hand("Plains", "Forest", "Mountain")
        castEcho(ownAlternative(echo))
        playOut("Plains", "Forest")
        expect {
            bob.hand.size shouldBe 0
            carol.hand.names shouldBe listOf("Mountain")
            alice.hand.names.filterNotNull().sorted() shouldBe listOf(glimmer, "Island")
            alice.battlefield.names.filterNotNull().size shouldBe 8
        }
        assertEquals(8, state.battlefield.count { state.objOrThrow(it).tapped })
    }

    // CR 613.8a, 702.47c, 702.96a, b: "target" in the spliced text becomes "each" too, so the spell has no targets
    @Test
    fun aSplicedTextWithATargetIsOverloadedToo() = scenario(players = 3) {
        libraries()
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Forest", bear)
        bob.battlefield(ox)
        alice.hand(echo, growth)
        castEcho(ownAlternative(echo))
        playOut()
        expect {
            bear.power shouldBe 4
            ox.power shouldBe 5
        }
    }

    // CR 702.47d: not overloaded, the spliced text keeps its own target
    @Test
    fun notOverloadedTheSplicedTextKeepsItsTarget() = scenario(players = 3) {
        libraries()
        alice.battlefield("Swamp", "Swamp", "Swamp", "Forest", bear)
        bob.battlefield(ox)
        alice.hand(echo, growth)
        castEcho(CastWay())
        playOut("carol", bear)
        expect {
            bear.power shouldBe 4
            ox.power shouldBe 3
        }
    }
}
