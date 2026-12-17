package arcanum.engine.sets.m20

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** M20 fixes, played: "a permanent dealt damage this way" is this effect's damage only, and "the rest on the bottom of your library in any order"
 * after a reveal is ordered by the player. Invented cards with the real cards' oracle wordings. */
class M20FixesScenariosTest {
    private val hurler = Cards.invent("Cinder Hurler M20fix", "{2}{R}", "Creature — Goblin", """
        {1}: This creature deals 1 damage to target creature.
        {X}{R}: This creature deals X damage to target creature or planeswalker. If a permanent dealt damage this way would die this turn, exile it instead.
    """.trimIndent(), "2/2")
    private val wall = Cards.invent("Stone Bulwark M20fix", "{2}{W}", "Creature — Wall", "Defender", "0/5")
    private val shield = Cards.invent("Brief Shield M20fix", "{W}", "Instant", "Prevent the next 2 damage that would be dealt to target creature this turn.")
    private val doom = Cards.invent("Sudden Doom M20fix", "{1}{B}", "Instant", "Destroy target creature.")
    private val taskmaster = Cards.invent("Gobbo Taskmaster M20fix", "{3}{R}", "Creature — Goblin", """
        Haste
        When this creature enters, reveal the top four cards of your library. Put all Goblin cards revealed this way into your hand and the rest on the bottom of your library in any order.
    """.trimIndent(), "2/2")
    private val gobbo = Cards.invent("Gobbo Runner M20fix", "{R}", "Creature — Goblin", "", "1/1")
    private val gobbo2 = Cards.invent("Gobbo Lookout M20fix", "{R}", "Creature — Goblin", "", "1/1")

    /** The second ability's damage is all prevented, so no permanent was dealt damage "this way"; the 1 damage the same creature dealt earlier in
     * the turn with its other ability doesn't count, and the destroyed creature goes to the graveyard. */
    // CR 608.2c, 120.1, 615.1a, 614.1a
    @Test
    fun preventedDamageDealsNoPermanentDamageThisWayEvenIfTheSourceDamagedItEarlier() = scenario {
        alice.battlefield(hurler)
        alice.hand(shield, doom)
        bob.battlefield(wall)
        alice.activatesWithoutCosts(hurler, ability = 0, target = wall)
        resolveAll()
        alice.castsWithoutCosts(shield, target = wall)
        resolveAll()
        alice.activatesWithoutCosts(hurler, ability = 1, target = wall, x = 2)
        resolveAll()
        alice.castsWithoutCosts(doom, target = wall)
        resolveAll()
        expect { bob.graveyard has wall }
    }

    /** The damage was dealt this way, so the creature destroyed later in the turn is exiled instead. */
    // CR 608.2c, 614.1a, 700.4
    @Test
    fun aPermanentDealtDamageThisWayIsExiledInsteadOfDying() = scenario {
        alice.battlefield(hurler)
        alice.hand(doom)
        bob.battlefield(wall)
        alice.activatesWithoutCosts(hurler, ability = 1, target = wall, x = 2)
        resolveAll()
        alice.castsWithoutCosts(doom, target = wall)
        resolveAll()
        expect { bob.exile has wall }
    }

    /** Goblin Ringleader: the revealed cards that aren't Goblins go to the bottom in the order the player picks (first: on top of the pair). */
    // CR 701.20a, 401.4
    @Test
    fun revealedNonGoblinsGoToTheBottomInTheOrderThePlayerPicks() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(taskmaster)
        alice.library(gobbo, "Forest", "Island", gobbo2, "Swamp", "Plains")
        alice.casts(taskmaster)
        resolveAll()
        alice.chooses("Island", "Forest")
        resolveAll()
        expect {
            gobbo.zone shouldBe Zone.Hand
            gobbo2.zone shouldBe Zone.Hand
            alice.library.names shouldBe listOf("Swamp", "Plains", "Island", "Forest")
        }
    }
}
