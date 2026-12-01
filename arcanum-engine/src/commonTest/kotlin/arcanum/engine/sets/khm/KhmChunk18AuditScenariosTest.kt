package arcanum.engine.sets.khm

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** KHM chunk 18 audit: the tap cost's creature must be untapped and controlled by the activating player. */
class KhmChunk18AuditScenariosTest {
    private val sentinel = Cards.invent("Khm18s Mana Sentinel", "{G}", "Creature — Elf Rogue",
        "Reach\n{T}, Tap an untapped creature you control: Add one mana of any color.", "1/2")
    private val helper = Cards.invent("Khm18s Helper Cub", "{G}", "Creature — Bear", "", "1/1")

    // CR 602.2b, 701.26a, 106.1b
    @Test
    fun tapsOwnUntappedCreatureForMana() = scenario(players = 3) {
        alice.battlefield(sentinel, helper)
        alice.activates(sentinel, choosing = listOf(helper), color = Color.Blue)
        expect {
            helper.tapped shouldBe true
            alice.pool.size shouldBe 1
        }
    }

    // CR 602.2b: tapped or other players' creatures can't pay
    @Test
    fun tappedOrOpposingCreaturesCantPay() = scenario(players = 3) {
        alice.battlefield(sentinel)
        alice.battlefield(helper, tapped = true)
        bob.battlefield("Khm18s Helper Cub")
        assertFailsWith<IllegalArgumentException> { alice.activates(sentinel) }
    }

    // CR 602.2b, 701.26a: the {T} of the same cost already tapped the source, so it isn't an untapped creature to tap again
    @Test
    fun cantTapItselfForBothParts() = scenario {
        alice.battlefield(sentinel)
        assertFailsWith<IllegalArgumentException> { alice.activates(sentinel) }
    }
}
