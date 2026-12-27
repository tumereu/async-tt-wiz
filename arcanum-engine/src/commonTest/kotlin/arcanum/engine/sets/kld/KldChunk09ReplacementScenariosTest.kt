package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Kaladesh chunk 09 in play: permanents that enter tapped (CR 614.1c), and an artifact that stops a permanent's activated abilities. The
 * invented names carry the oracle text of Authority of the Consuls, Blooming Marsh, Woodland Stream, Deadlock Trap and Embraal Bruiser.
 */
class KldChunk09ReplacementScenariosTest {
    private val energy = CounterKind.Energy

    private val edict = Cards.invent("Provosts' Edict", "{W}", "Enchantment", """
        Creatures your opponents control enter tapped.
        Whenever a creature an opponent controls enters, you gain 1 life.
    """)
    private val fen = Cards.invent("Gloamreed Fen", null, "Land", """
        This land enters tapped unless you control two or fewer other lands.
        {T}: Add {B} or {G}.
    """)
    private val refuge = Cards.invent("Glasshouse Refuge", null, "Land", """
        This land enters tapped unless you control two or fewer other lands.
        {T}: Add {G} or {U}.
    """)
    private val brook = Cards.invent("Fernshade Brook", null, "Land", """
        This land enters tapped.
        {T}: Add {G} or {U}.
    """)
    private val snare = Cards.invent("Stasis Snare Engine", "{3}", "Artifact", """
        This artifact enters tapped.
        When this artifact enters, you get {E}{E} (two energy counters).
        {T}, Pay {E}: Tap target creature or planeswalker. Its activated abilities can't be activated this turn.
    """)
    private val bruiser = Cards.invent("Foundry Bruiser", "{1}{B}", "Creature — Human Warrior", """
        This creature enters tapped.
        This creature has menace as long as you control an artifact.
    """, "3/1")

    private val exhume = Cards.invent("Kld09 Exhuming", "{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control.")
    private val homestead = Cards.invent("Sudden Homestead", "{G}", "Sorcery",
        "Put any number of land cards from your hand onto the battlefield.")
    private val gearWarden = Cards.invent("Warden of Idle Gears", "{G}", "Creature — Elf Druid", """
        {0}: Add {G}. Activate only once each turn.
        {0}: You gain 1 life.
    """, "1/1")

    /** How many abilities of [name] [player] may activate now. */
    private fun Scenario.activatable(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).count { it is Input.Activate && it.source == card(name) }

    // CR 614.1c, 603.6a: each opponent's creature enters tapped and gives Alice 1 life
    @Test
    fun edictTapsACreatureOfEachOpponent() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(edict)
        carol.battlefield("Forest", "Forest")
        carol.hand(Plain.bear)
        carol.casts(Plain.bear)
        resolveAll()
        expect {
            Plain.bear.tapped shouldBe true
            alice.life shouldBe 21
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 614.12: who controls the creature is judged as it would enter: Alice's own card, put onto the battlefield by Bob, enters tapped
    @Test
    fun edictTapsAnOwnCardAnOpponentReanimates() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(edict)
        alice.graveyard(Plain.bear)
        bob.battlefield("Swamp")
        bob.hand(exhume)
        bob.casts(exhume, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.controller shouldBe bob.id
            Plain.bear.tapped shouldBe true
            alice.life shouldBe 21
        }
    }

    // CR 614.12: and an opponent's card that Alice puts onto the battlefield is hers, so it enters untapped and gives no life
    @Test
    fun edictSparesAnOpponentsCardAliceReanimates() = scenario {
        alice.battlefield(edict, "Swamp")
        bob.graveyard(Plain.bear)
        alice.hand(exhume)
        alice.casts(exhume, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.controller shouldBe alice.id
            Plain.bear.tapped shouldBe false
            alice.life shouldBe 20
        }
    }

    // CR 614.1c: two other lands of yours; the opponents' lands don't count
    @Test
    fun fenEntersUntappedAsTheThirdLand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest")
        bob.battlefield("Island", "Island")
        carol.battlefield("Plains", "Plains")
        alice.hand(fen)
        alice.plays(fen)
        expect { fen.tapped shouldBe false }
    }

    // CR 614.1c: with three other lands it enters tapped
    @Test
    fun fenEntersTappedAsTheFourthLand() = scenario {
        alice.battlefield("Swamp", "Forest", "Forest")
        alice.hand(fen)
        alice.plays(fen)
        expect { fen.tapped shouldBe true }
    }

    // CR 614.12: a land entering at the same time isn't on the battlefield yet: with two lands there, both enter untapped
    @Test
    fun landsEnteringTogetherDontCountEachOther() = scenario {
        alice.battlefield("Forest", "Swamp")
        alice.hand(homestead, fen, refuge)
        alice.casts(homestead)
        allPass()
        alice.chooses(fen, refuge)
        expect {
            fen.zone shouldBe Zone.Battlefield
            refuge.zone shouldBe Zone.Battlefield
            fen.tapped shouldBe false
            refuge.tapped shouldBe false
        }
    }

    // CR 614.1c, 602.5a: the land enters tapped and can't make mana until it untaps in Alice's next untap step (CR 502.3)
    @Test
    fun brookMakesManaFromTheNextTurn() = scenario {
        alice.hand(brook)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.plays(brook)
        expect { brook.tapped shouldBe true }
        assertFalse(activatable(alice, brook) > 0)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { brook.tapped shouldBe false }
        assertTrue(activatable(alice, brook) > 0)
    }

    // CR 614.1c, 107.14: it enters tapped with two energy for Alice, so its {T} ability waits for her next turn
    @Test
    fun snareEntersTappedAndGivesEnergy() = scenario {
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield(Plain.bear)
        alice.hand(snare)
        alice.casts(snare)
        resolveAll()
        expect {
            snare.tapped shouldBe true
            alice.counters(energy) shouldBe 2
        }
        assertFalse(activatable(alice, snare) > 0)
    }

    // CR 602.5, 605.1a: neither the mana ability nor the other one can be activated, though neither needs {T}; the next turn both can (CR 514.2)
    @Test
    fun snareStopsManaAbilitiesTooUntilEndOfTurn() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(snare)
        alice.counters(energy, 2)
        alice.library("Island", "Island")
        bob.battlefield(gearWarden, Plain.bear)
        assertTrue(activatable(bob, gearWarden) == 2)
        bob.passes()
        alice.activates(snare, target = gearWarden)
        resolve()
        expect {
            gearWarden.tapped shouldBe true
            snare.tapped shouldBe true
            alice.counters(energy) shouldBe 1
        }
        assertTrue(activatable(bob, gearWarden) == 0)
        advanceTo(TurnStep.Upkeep, turn = 3)
        alice.passes()
        assertTrue(activatable(bob, gearWarden) == 2)
    }

    // CR 606.1, 606.3: loyalty abilities are activated abilities; only the targeted planeswalker is stopped
    @Test
    fun snareStopsAPlaneswalkersLoyaltyAbilities() = scenario(players = 3) {
        turn(number = 3, active = carol, step = TurnStep.Upkeep)
        alice.battlefield(snare)
        alice.counters(energy, 1)
        carol.library("Island", "Island")
        carol.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(gearWarden)
        carol.passes()
        alice.activates(snare, target = Plain.walker)
        resolve()
        advanceTo(TurnStep.PrecombatMain)
        expect {
            Plain.walker.tapped shouldBe true
            alice.counters(energy) shouldBe 0
        }
        assertTrue(activatable(carol, Plain.walker) == 0)
        assertTrue(activatable(carol, gearWarden) == 2)
    }

    // CR 614.1c, 611.3a: it enters tapped; an opponent's artifact gives no menace, Alice's own does as soon as it enters
    @Test
    fun bruiserEntersTappedAndGainsMenaceWithAnOwnArtifact() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(Plain.golem)
        alice.hand(bruiser, Plain.idol)
        alice.casts(bruiser)
        resolveAll()
        expect {
            bruiser.tapped shouldBe true
            bruiser lacksKeyword Keyword.Menace.kind
        }
        alice.casts(Plain.idol)
        resolveAll()
        expect { bruiser hasKeyword Keyword.Menace.kind }
    }
}
