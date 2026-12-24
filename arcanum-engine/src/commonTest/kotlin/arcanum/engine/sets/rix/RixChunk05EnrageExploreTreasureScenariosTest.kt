package arcanum.engine.sets.rix

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * The RIX Enrage and explore cards of chunk 05 in play: the invented names carry the oracle text of Trapjaw Tyrant, Polyraptor,
 * Silverclad Ferocidons and Enter the Unknown. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class RixChunk05EnrageExploreTreasureScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val warden = Cards.invent("Snapmaw Warden", "{3}{W}{W}", "Creature — Dinosaur",
        "Enrage — Whenever this creature is dealt damage, exile target creature an opponent controls until this creature leaves the battlefield.", "5/5")
    private val clawpack = Cards.invent("Endless Clawpack", "{6}{G}{G}", "Creature — Dinosaur",
        "Enrage — Whenever this creature is dealt damage, create a token that's a copy of this creature.", "5/5")
    private val tyrannos = Cards.invent("Ironhide Tyrannos", "{5}{R}{R}", "Creature — Dinosaur",
        "Enrage — Whenever this creature is dealt damage, each opponent sacrifices a permanent of their choice.", "8/5")
    private val verdantDeep = Cards.invent("Into the Verdant Deep", "{G}", "Sorcery", """
        Target creature you control explores. (Reveal the top card of your library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on the creature, then put the card back or put it into your graveyard.)
        You may play an additional land this turn.
    """)
    private val cub = Cards.invent("Trailside Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val jab = Cards.invent("Crackling Jab", "{R}", "Instant", "Crackling Jab deals 2 damage to any target.")
    private val torrent = Cards.invent("Molten Torrent", "{3}{R}", "Instant", "Molten Torrent deals 5 damage to target creature.")
    private val pulse = Cards.invent("Quaking Pulse", "{1}{R}", "Sorcery", "Quaking Pulse deals 1 damage to each creature.")
    private val hush = Cards.invent("Final Hush", "{1}{B}", "Instant", "Destroy target creature.")

    // CR 120.3, 610.3: dealt damage, it exiles an opposing creature until it leaves; when it's destroyed, the creature returns
    @Test
    fun wardenExilesACreatureUntilItLeaves() = scenario {
        alice.battlefield(warden)
        alice.hand(jab, hush)
        bob.battlefield(cub)
        alice.castsWithoutCosts(jab, target = warden)
        playOut(cub)
        expect {
            bob.exile has cub
            warden.view.obj?.damage shouldBe 2
        }
        alice.castsWithoutCosts(hush, target = warden)
        playOut()
        expect {
            alice.graveyard has warden
            bob.battlefield has cub
        }
    }

    // CR 610.3b, 704.5g: lethal damage kills it before its trigger resolves; it has already left, so the target isn't exiled
    @Test
    fun aWardenThatDiedFromTheDamageExilesNothing() = scenario {
        alice.battlefield(warden)
        alice.hand(torrent)
        bob.battlefield(cub)
        alice.castsWithoutCosts(torrent, target = warden)
        playOut(cub)
        expect {
            alice.graveyard has warden
            bob.battlefield has cub
            bob.exile.isEmpty()
        }
    }

    // CR 707.2, 111.10 (the token copies its Enrage too), 603.2c (one trigger per creature dealt damage)
    @Test
    fun clawpackCopiesItselfAndTheCopiesDoToo() = scenario {
        alice.battlefield(clawpack)
        alice.hand(jab, pulse)
        alice.castsWithoutCosts(jab, target = clawpack)
        playOut()
        expect { alice.battlefield.names.count { it == clawpack } shouldBe 2 }
        alice.castsWithoutCosts(pulse)
        playOut()
        expect { alice.battlefield.names.count { it == clawpack } shouldBe 4 }
    }

    // CR 701.21a, 101.4: each opponent chooses one of their own permanents, both are sacrificed; you sacrifice nothing
    @Test
    fun tyrannosMakesEachOpponentSacrifice() = scenario(players = 3) {
        alice.battlefield(tyrannos, "Forest")
        alice.hand(jab)
        bob.battlefield("Island", "Mountain")
        carol.battlefield("Plains", "Swamp")
        alice.castsWithoutCosts(jab, target = tyrannos)
        playOut("Island", "Swamp")
        expect {
            bob.battlefield.names shouldBe listOf("Mountain")
            carol.battlefield.names shouldBe listOf("Plains")
            alice.battlefield has "Forest"
            alice.battlefield has tyrannos
        }
    }

    // CR 701.44a (a nonland card revealed: a +1/+1 counter), 305.2 (a second land play this turn)
    @Test
    fun verdantDeepExploresAndAllowsASecondLand() = scenario {
        alice.battlefield(cub)
        alice.hand(verdantDeep, "Forest", "Plains")
        alice.library(torrent)
        alice.castsWithoutCosts(verdantDeep, target = cub)
        playOut()
        expect { cub.counters(p1p1) shouldBe 1 }
        alice.plays("Forest")
        alice.plays("Plains")
        expect {
            alice.battlefield has "Forest"
            alice.battlefield has "Plains"
            cub.zone shouldBe Zone.Battlefield
        }
    }
}
