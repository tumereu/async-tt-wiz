package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** GRN chunk 06, played: an {X} creature counting the colors of the mana paid for X, X paid in mana and in counters, Gates counted
 * as it enters (only its controller's, three players), an entering land sacrificed when {1} can't be paid. Guildgates, shock lands and
 * the token replacement are played by earlier sets (FDN, RTR, RVR). The cards are invented, with the real cards' oracle text. */
class GrnChunk06ReplacementScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val sentry = Cards.invent("Vaultkeeper Construct", "{X}", "Artifact Creature — Construct", """
        This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
        {X}, {T}, Remove X +1/+1 counters from this creature: It deals X damage to any target.
        {W}{U}{B}{R}{G}: Return this card from your graveyard to your hand.
    """, "0/0")
    private val gargoyle = Cards.invent("Portal Gargoyle", "{6}", "Artifact Creature — Gargoyle", """
        Flying
        This creature enters with a +1/+1 counter on it for each Gate you control.
    """, "3/3")
    private val gate = Cards.invent("Wayfarer Gate", null, "Land — Gate", "{T}: Add {W}.")
    private val plaza = Cards.invent("Crossroads Market Gate", null, "Land — Gate", """
        This land enters tapped.
        When this land enters, sacrifice it unless you pay {1}.
        {T}: Add one mana of any color.
    """)

    // CR 601.2h, 614.1c, 107.3: X = 3 paid with white, blue and black mana: three colors, three counters
    @Test
    fun sentryCountsTheColorsPaidForX() = scenario {
        alice.battlefield("Plains", "Island", "Swamp")
        alice.hand(sentry)
        alice.casts(sentry, x = 3, paying = listOf("Plains", "Island", "Swamp"))
        playOut()
        expect {
            sentry.counters(p1p1) shouldBe 3
            sentry.power shouldBe 3
        }
    }

    // CR 601.2h, 614.1c: X = 3 paid with two white and one blue: two colors, two counters
    @Test
    fun sentryCountsEachColorOnce() = scenario {
        alice.battlefield("Plains", "Plains", "Island")
        alice.hand(sentry)
        alice.casts(sentry, x = 3, paying = listOf("Plains", "Plains", "Island"))
        playOut()
        expect { sentry.counters(p1p1) shouldBe 2 }
    }

    // CR 107.3a, 602.2b, 118.3: X = 2 is paid as {2} and as two of its three counters; it deals 2
    @Test
    fun sentryPaysXInManaAndCounters() = scenario {
        alice.battlefield("Plains", "Island")
        alice.battlefield(sentry, counters = listOf(p1p1 to 3))
        alice.activates(sentry, ability = 0, target = "bob", x = 2)
        playOut()
        expect {
            bob.life shouldBe 18
            sentry.counters(p1p1) shouldBe 1
            sentry.tapped shouldBe true
        }
    }

    // CR 113.6m: the return works from the graveyard
    @Test
    fun sentryReturnsFromTheGraveyard() = scenario {
        alice.battlefield("Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.graveyard(sentry)
        alice.activates(sentry, ability = 1)
        playOut()
        expect { alice.hand has sentry }
    }

    // CR 614.1c, 109.4: only the Gates its controller controls count (two of alice's, not bob's or carol's)
    @Test
    fun gargoyleCountsOnlyYourGates() = scenario(players = 3) {
        alice.battlefield(gate, gate, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(gate)
        carol.battlefield(gate)
        alice.hand(gargoyle)
        alice.casts(gargoyle)
        playOut()
        expect {
            gargoyle.counters(p1p1) shouldBe 2
            gargoyle.power shouldBe 5
        }
    }

    // CR 614.1c, 118.12: it enters tapped, so with no other mana {1} can't be paid and it is sacrificed
    @Test
    fun plazaIsSacrificedWhenOneCantBePaid() = scenario {
        alice.hand(plaza)
        alice.plays(plaza)
        playOut()
        expect { alice.graveyard has plaza }
    }
}
