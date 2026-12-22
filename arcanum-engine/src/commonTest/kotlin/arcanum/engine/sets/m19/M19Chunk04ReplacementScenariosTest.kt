package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * M19 chunk 04, played: a land and a creature that enter tapped, a land that pays either of its colours, an X creature that grows by
 * the damage it survives, and an artifact whose charge counters destroy a creature and give its controller an Ox, with three players.
 * The cards are invented, with the real cards' oracle text.
 */
class M19Chunk04ReplacementScenariosTest {
    private val flats = Cards.invent("Ashsmoke Flats", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {R}.
    """)
    private val shambler = Cards.invent("Gravemire Shambler", "{B}", "Creature — Zombie", "This creature enters tapped.", "2/2")
    private val prod = Cards.invent("Searing Prod", "{R}", "Instant", "Searing Prod deals 3 damage to target creature.")
    private val flick = Cards.invent("Stinging Flick", "{R}", "Instant", "Stinging Flick deals 1 damage to target creature.")
    private val hydra = Cards.invent("Gnawing Hydra", "{X}{G}", "Creature — Hydra", """
        This creature enters with X +1/+1 counters on it.
        This creature can't be blocked by more than one creature.
        Whenever this creature is dealt damage, put that many +1/+1 counters on it. (It must survive the damage to get the counters.)
    """, "0/0")
    private val rod = Cards.invent("Oxbinding Rod", "{3}", "Artifact", """
        This artifact enters with three charge counters on it.
        {1}, {T}, Remove a charge counter from this artifact: Destroy target creature. Its controller creates a 2/4 white Ox creature token. Activate only as a sorcery.
    """)
    private val grazer = Cards.invent("Tusked Grazer", "{2}{G}", "Creature — Boar", "", "3/3")
    private val charge = CounterKind.Named("charge")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 614.1c, 614.12: a land that enters tapped
    @Test
    fun taplandEntersTapped() = scenario {
        alice.hand(flats)
        alice.plays(flats)
        expect { flats.tapped shouldBe true }
    }

    /** Already in play, it pays a red spell with its red. */
    // CR 106.1, 605.1a: a mana ability of either colour
    @Test
    fun taplandPaysEitherColour() = scenario {
        alice.battlefield(flats)
        alice.hand(prod)
        bob.battlefield(grazer)
        alice.casts(prod, target = grazer, paying = listOf("$flats:R"))
        resolveAll()
        expect {
            bob.graveyard has grazer
            flats.tapped shouldBe true
        }
    }

    // CR 614.1c, 614.12: a creature that enters tapped
    @Test
    fun shamblerEntersTapped() = scenario {
        alice.battlefield("Swamp")
        alice.hand(shambler)
        alice.casts(shambler)
        resolveAll()
        expect { shambler.tapped shouldBe true }
    }

    /** X = 2: two counters; 1 damage makes three more toughness than damage; 3 more damage kills it and it gets nothing. */
    // CR 107.3m, 614.1c (X counters), 120.3, 603.2 (that many counters), 704.5g (lethal damage)
    @Test
    fun hydraGrowsByTheDamageItSurvives() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Mountain", "Mountain")
        alice.hand(hydra, flick, prod)
        alice.casts(hydra, x = 2, paying = listOf("Forest", "Forest#1", "Forest#2"))
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 2 }
        alice.casts(flick, target = hydra, paying = listOf("Mountain"))
        resolveAll()
        expect {
            hydra.counters(p1p1) shouldBe 3
            hydra.toughness shouldBe 3
        }
        alice.casts(prod, target = hydra, paying = listOf("Mountain#1"))
        resolveAll()
        expect { hydra.zone shouldBe Zone.Graveyard }
    }

    /** Alice destroys Carol's creature: Carol gets the Ox, Alice none, and the Rod keeps two counters. */
    // CR 701.8a, 608.2h (its controller as it last existed), 111.2, 602.1a (a counter removed as a cost)
    @Test
    fun rodGivesTheDestroyedCreaturesControllerAnOx() = scenario(players = 3) {
        alice.battlefield(rod, counters = listOf(charge to 3))
        alice.battlefield("Plains")
        carol.battlefield(grazer)
        alice.activates(rod, target = grazer)
        resolveAll()
        expect {
            carol.graveyard has grazer
            carol.battlefield has "Ox Token"
            alice.battlefield lacks "Ox Token"
            "Ox Token".power shouldBe 2
            "Ox Token".toughness shouldBe 4
            rod.counters(charge) shouldBe 2
        }
    }

    // CR 602.5d: activate only as a sorcery (not on another player's turn)
    @Test
    fun rodOnlyAsASorcery() = scenario {
        alice.battlefield(rod, counters = listOf(charge to 3))
        alice.battlefield("Plains")
        bob.battlefield(grazer)
        turn(number = 2, active = bob, priority = alice)
        assertFails { alice.activates(rod, target = grazer) }
    }
}
