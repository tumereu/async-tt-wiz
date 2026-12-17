package arcanum.engine.sets.m20

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.targets
import kotlin.test.Test

/** M20 chunk 07, played: damage to each creature except one's own fliers, a mode choice between damage and destroy, and an artifact that pings and then deals damage as it goes to the graveyard. The cards are invented, with the real cards' oracle text. */
class M20Chunk07DamageScenariosTest {
    private val sweep = Cards.invent("Scorch Sweep M20", "{2}{R}", "Instant",
        "Scorch Sweep M20 deals 2 damage to each creature except for creatures you control with flying.")
    private val airStrike = Cards.invent("Sudden Air Raid M20", "{R}", "Sorcery", """
        Choose one —
        • Sudden Air Raid M20 deals 3 damage to target creature with flying.
        • Destroy target artifact.
    """)
    private val rod = Cards.invent("Parting Rod M20", "{3}", "Artifact", """
        {3}, {T}: This artifact deals 1 damage to any target.
        When this artifact is put into a graveyard from the battlefield, it deals 5 damage to any target.
    """)
    private val smash = Cards.invent("Plain Smash M20c7", "{1}{R}", "Instant", "Destroy target artifact.")
    private val bat = Cards.invent("Dusk Bat M20c7", "{1}{B}", "Creature — Bat", "Flying", "2/2")
    private val cub = Cards.invent("Hollow Cub M20c7", "{1}{G}", "Creature — Bear", "", "2/2")
    private val idol = Cards.invent("Dull Idol M20c7", "{2}", "Artifact", "")

    // CR 120.3, 608.2: the exception spares only the caster's fliers; the opponents' fliers are dealt damage (3 players)
    @Test
    fun sweepSparesOnlyYourOwnFliers() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", bat, cub)
        bob.battlefield(bat, cub)
        carol.battlefield(cub)
        alice.hand(sweep)
        alice.casts(sweep)
        resolveAll()
        expect {
            alice.battlefield has bat
            alice.graveyard has cub
            bob.graveyard has bat
            bob.graveyard has cub
            carol.graveyard has cub
        }
    }

    // CR 700.2: the mode with damage kills a flier
    @Test
    fun airStrikeDamagesAFlier() = scenario {
        alice.battlefield("Mountain")
        bob.battlefield(bat, idol)
        alice.hand(airStrike)
        alice.casts(airStrike, modes = listOf(0), target = bat)
        resolveAll()
        expect {
            bob.graveyard has bat
            bob.battlefield has idol
        }
    }

    // CR 700.2: the other mode destroys an artifact
    @Test
    fun airStrikeDestroysAnArtifact() = scenario {
        alice.battlefield("Mountain")
        bob.battlefield(bat, idol)
        alice.hand(airStrike)
        alice.casts(airStrike, modes = listOf(1), target = idol)
        resolveAll()
        expect {
            bob.graveyard has idol
            bob.battlefield has bat
        }
    }

    // CR 602.2: the activated ability pings any target
    @Test
    fun rodPings() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", rod)
        alice.activates(rod, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }

    // CR 700.4, 603.10a: put into a graveyard from the battlefield, it deals 5 damage to any target
    @Test
    fun rodDealsFiveWhenDestroyed() = scenario {
        alice.battlefield(rod)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(smash)
        turn(active = bob)
        bob.casts(smash, target = rod)
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            alice.graveyard has rod
            bob.life shouldBe 15
        }
    }
}
