package arcanum.engine.sets.emn

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * EMN fixes in play. A cost an opponent's spell or ability contains can't be paid by a sacrifice or discard it can't cause (CR 614.17b, 118.1): ward and a cost to
 * attack, beside the "unless" of [arcanum.engine.sets.znr.ZnrSweepScenariosTest].
 */
class EmnFixesScenariosTest {
    private val squire = Cards.invent("Plain Squire F01", "{1}{W}", "Creature — Human Soldier", "", "2/2")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    private val Scenario.tokens: List<ObjectId> get() = state.battlefield.filter { state.objOrThrow(it).token }

    // ---- 1. Costs an opponent's ability contains, under "can't cause you to"

    private val archivist = Cards.invent("Quiet Archivist F01", "{2}{U}", "Creature — Human Wizard",
        "Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents.", "2/3")
    private val thornelk = Cards.invent("Thorned Elk F01", "{1}{G}", "Creature — Elk", "Ward—Discard a card.", "4/4")
    private val sting = Cards.invent("Spite Sting F01", "{R}", "Instant", "Spite Sting F01 deals 1 damage to target creature.")
    private val idol = Cards.invent("Hungry Idol F01", "{1}{B}", "Creature — Horror",
        "At the beginning of your upkeep, sacrifice this creature unless you sacrifice another creature.", "3/3")
    private val reclaiming = Cards.invent("Ashen Reclaiming F01", "{2}{B}", "Enchantment",
        "Black creatures can't attack unless their controller sacrifices a land of their choice for each black creature they control that's attacking. " +
            "(This cost is paid as attackers are declared.)")
    private val knight = Cards.invent("Dusk Knight F01", "{1}{B}", "Creature — Human Knight", "", "2/2")

    // CR 702.21a, 118.1, 614.17b: ward's cost is its ability's instruction, so with a discard it can't cause it can't be paid: the spell is countered and the card
    // kept; without the Archivist the cost is Alice's to pay
    @Test
    fun anOpponentsWardCantBePaidWithADiscardItCantCause() = scenario(players = 3) {
        alice.battlefield(archivist, "Mountain")
        alice.hand(sting, squire)
        bob.battlefield(thornelk)
        alice.casts(sting, target = thornelk)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand has squire
            alice.graveyard has sting
            alice.graveyard.size shouldBe 1
        }
    }

    // CR 702.21a: the same ward with nothing to shield Alice's hand
    @Test
    fun anOpponentsWardIsPaidWithADiscard() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(sting, squire)
        bob.battlefield(thornelk)
        alice.casts(sting, target = thornelk)
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.graveyard has squire }
        assertEquals(1, view()[card(thornelk)]?.obj?.damage)
    }

    // CR 118.12a: a cost of one's own ability isn't one an opponent's causes: it can still be paid with a sacrifice
    @Test
    fun onesOwnUnlessIsStillPaid() = scenario {
        libraries()
        alice.battlefield(archivist, idol)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.battlefield has idol
            alice.graveyard has archivist
        }
    }

    // CR 508.1d, 508.1h, 118.1, 614.17b: the cost to attack is the instruction of the ability asking it, Bob's here: Alice can't sacrifice a land for it, so she can't
    // attack with her black creature
    @Test
    fun anOpponentsCostToAttackCantBePaidWithASacrificeItCantCause() = scenario(players = 3) {
        alice.battlefield(archivist, knight, "Swamp")
        bob.battlefield(reclaiming)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(knight) }
        expect { alice.battlefield has "Swamp" }
    }

    // CR 508.1h: asked by her own enchantment, the same cost is hers to pay
    @Test
    fun onesOwnCostToAttackIsStillPaid() = scenario(players = 3) {
        alice.battlefield(archivist, knight, reclaiming, "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(knight)
        expect { alice.graveyard has "Swamp" }
        assertEquals(listOf(card(knight)), state.combat!!.attackers.map { it.id })
    }
}
