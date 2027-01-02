package arcanum.engine.sets.m12

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2012 chunk 06 in play: the invented names carry the oracle text of Pentavus, Primordial Hydra and the five lands that look for two
 * basic land types. Adaptive Automaton and Rusted Sentinel are played under FDN, Djinn of Wishes under M19, Phantasmal Image under VCUBE.
 */
class M12Chunk06ReplacementScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val pentavite = "Pentavite Token"
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val pentarion = Cards.invent("Pentarion", "{7}", "Artifact Creature — Construct", """
        This creature enters with five +1/+1 counters on it.
        {1}, Remove a +1/+1 counter from this creature: Create a 1/1 colorless Pentavite artifact creature token with flying.
        {1}, Sacrifice a Pentavite: Put a +1/+1 counter on this creature.
    """, "0/0")
    private val hydra = Cards.invent("Everdoubling Hydra", "{X}{G}{G}", "Creature — Hydra", """
        This creature enters with X +1/+1 counters on it.
        At the beginning of your upkeep, double the number of +1/+1 counters on this creature.
        This creature has trample as long as it has ten or more +1/+1 counters on it.
    """, "0/0")

    private fun checkLand(name: String, types: String, first: String, second: String) = Cards.invent(name, null, "Land", """
        This land enters tapped unless you control $types.
        {T}: Add {$first} or {$second}.
    """)
    /** Each land with the two basic lands it looks for. */
    private val checkLands = listOf(
        checkLand("Blackscale Crest", "a Swamp or a Mountain", "B", "R") to listOf("Swamp", "Mountain"),
        checkLand("Drowned Reliquary Vault", "an Island or a Swamp", "U", "B") to listOf("Island", "Swamp"),
        checkLand("Rimewall Bastion", "a Plains or an Island", "W", "U") to listOf("Plains", "Island"),
        checkLand("Cinderroot Gorge", "a Mountain or a Forest", "R", "G") to listOf("Mountain", "Forest"),
        checkLand("Goldpetal Glade", "a Forest or a Plains", "G", "W") to listOf("Forest", "Plains"),
    )

    // ---- Pentarion (Pentavus)

    // CR 122.6a, 602.2b: a counter becomes a flying Pentavite, and the Pentavite a counter again; the Ox is no Pentavite
    @Test
    fun countersBecomePentavitesAndBack() = scenario {
        alice.battlefield(ox, *Array(10) { "Plains" })
        alice.hand(pentarion)
        alice.casts(pentarion)
        playOut()
        expect {
            pentarion.counters(p1p1) shouldBe 5
            pentarion.power shouldBe 5
        }
        alice.activates(pentarion, ability = 0)
        playOut()
        alice.activates(pentarion, ability = 0)
        playOut()
        val made = tokens(pentavite).map { CardRef(it, pentavite) }
        assertEquals(2, made.size)
        expect {
            pentarion.counters(p1p1) shouldBe 3
            made[0].power shouldBe 1
            made[0].types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            made[0].colors shouldBe emptyList()
            made[0] hasKeyword Keyword.Flying.kind
        }
        alice.activates(pentarion, ability = 1, choosing = listOf(pentavite))
        playOut()
        assertEquals(1, tokens(pentavite).size)
        expect {
            pentarion.counters(p1p1) shouldBe 4
            alice.battlefield has ox
        }
    }

    // CR 704.5f, 113.7a: taking its last counter kills it, and the ability still makes the Pentavite
    @Test
    fun theLastCounterStillMakesAPentavite() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(pentarion, counters = listOf(p1p1 to 1))
        alice.activates(pentarion, ability = 0)
        playOut()
        assertEquals(1, tokens(pentavite).size)
        expect { alice.graveyard has pentarion }
    }

    // ---- Everdoubling Hydra (Primordial Hydra)

    // CR 107.3m, 701.10e: five for X = 5, doubled only in its controller's upkeep; ten give it trample
    @Test
    fun theHydraDoublesInItsControllersUpkeep() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(hydra)
        alice.library(*Array(4) { "Forest" })
        bob.library(*Array(4) { "Island" })
        alice.casts(hydra, x = 5)
        playOut()
        advanceTo(TurnStep.Draw, turn = 2)
        expect {
            hydra.counters(p1p1) shouldBe 5
            hydra lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            hydra.counters(p1p1) shouldBe 10
            hydra.power shouldBe 10
            hydra hasKeyword Keyword.Trample.kind
        }
    }

    // ---- The five lands (Dragonskull Summit, Drowned Catacomb, Glacial Fortress, Rootbound Crag, Sunpetal Grove)

    // CR 614.12, 109.5: an opponent's lands of both types and your own of a third don't count
    @Test
    fun theLandsEnterTappedWithoutEitherType() = checkLands.forEach { (land, types) ->
        scenario {
            alice.battlefield(listOf("Plains", "Island", "Swamp", "Mountain", "Forest").first { it !in types })
            alice.hand(land)
            bob.battlefield(*types.toTypedArray())
            alice.plays(land)
            expect { land.tapped shouldBe true }
        }
    }

    // CR 614.1d: either type is enough
    @Test
    fun theLandsEnterUntappedWithEitherType() = checkLands.forEach { (land, types) ->
        types.forEach { type ->
            scenario {
                alice.battlefield(type)
                alice.hand(land)
                alice.plays(land)
                expect { land.tapped shouldBe false }
            }
        }
    }
}
