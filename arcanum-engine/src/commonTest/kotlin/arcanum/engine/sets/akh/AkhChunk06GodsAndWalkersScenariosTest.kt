package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AKH chunk 06, played: noncombat damage to an opponent's creature turned into -1/-1 counters, cycling for {0} that still discards, an
 * opponent's search of only the top four cards, a spell that wins when it is cast a second time, opponents keeping two graveyard cards, a
 * free spell once each turn by mana value, an emblem that keeps its owner in the game while they control a Gideon, and prevention of damage
 * from sources with a chosen name. */
class AkhChunk06GodsAndWalkersScenariosTest {
    private val adept = Cards.invent("Emberhex Adept", "{R}", "Creature — Human Wizard", """
        Prowess
        If a source you control would deal noncombat damage to a creature an opponent controls, put that many -1/-1 counters on that creature instead.
    """, "1/2")
    private val jolt = Cards.invent("Akh Hex Jolt", "{R}", "Instant", "This spell deals 2 damage to target creature.")
    private val ox = Cards.invent("Akh Hex Ox", "{3}{G}", "Creature — Ox", "", "3/4")
    private val calf = Cards.invent("Akh Hex Calf", "{2}{G}", "Creature — Ox", "", "2/3")

    private val vantage = Cards.invent("Shifted Vantage", "{5}{U}", "Enchantment", """
        When this enchantment enters, draw three cards.
        As long as you have seven or more cards in hand, you may pay {0} rather than pay cycling costs.
    """)
    private val drake = Cards.invent("Akh Vantage Drake", "{3}{U}", "Creature — Drake", "Cycling {2}", "2/2")

    private val censor = Cards.invent("Aven Searchwarden", "{2}{W}", "Creature — Bird Wizard", """
        Flash
        Flying
        If an opponent would search a library, that player searches the top four cards of that library instead.
    """, "2/1")
    private val seeking = Cards.invent("Akh Censor Seeking", "{G}", "Sorcery", "Search your library for a basic land card, reveal it, put it into your hand, then shuffle.")
    private val relic = Cards.invent("Akh Censor Relic", "{1}", "Artifact", "")

    private val dawn = Cards.invent("Rise of the Last Dawn", "{6}{W}", "Sorcery",
        "If this spell was cast from your hand and you've cast another spell named Rise of the Last Dawn this game, you win the game. Otherwise, put Rise of the Last Dawn into its owner's library seventh from the top and you gain 7 life.")

    private val dawnbreak = Cards.invent("Akh First Dawnbreak", "{W}", "Instant", "If this spell is the first spell you've cast this game, you gain 5 life.")
    private val cowled = Cards.invent("Akh Cowled Acolyte", "{4}{W}", "Creature — Human Cleric",
        "Morph {W} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "3/3")

    // each half counts the spells of its own name; the left one also gains life if it is the first spell cast this game
    private val lightWater = Cards.inventFaces("Split",
        face("Akh Early Light", "{W}", "Sorcery", """
            If this spell is the first spell you've cast this game, you gain 5 life.
            If this spell was cast from your hand and you've cast another spell named Akh Early Light this game, you win the game.
            Fuse (You may cast one or both halves of this card from your hand.)
        """.trimIndent(), null, null, null),
        face("Akh Late Water", "{U}", "Sorcery", """
            If this spell was cast from your hand and you've cast another spell named Akh Late Water this game, you win the game.
            Fuse (You may cast one or both halves of this card from your hand.)
        """.trimIndent(), null, null, null),
    )

    private val sentries = Cards.invent("Gravewatch Sentries", "{2}", "Artifact Creature — Cat",
        "Exile this creature: Each opponent chooses two cards in their graveyard and exiles the rest.", "2/2")

    private val hour = Cards.invent("Foretold Hour", "{2}{U}", "Enchantment", """
        At the beginning of your upkeep, put a time counter on this enchantment.
        Once each turn, you may pay {0} rather than pay the mana cost for a spell you cast with mana value X or less, where X is the number of time counters on this enchantment.
    """)
    private val hourDrake = Cards.invent("Akh Hour Drake", "{1}{U}", "Creature — Drake", "", "2/2")
    private val hourWurm = Cards.invent("Akh Hour Wurm", "{2}{G}", "Creature — Wurm", "", "3/3")

    private val gauntlet = Cards.invent("Gideon of the Gauntlet", "{1}{W}{W}", "Legendary Planeswalker — Gideon", """
        [+1]: Until your next turn, prevent all damage target permanent would deal.
        [0]: Until end of turn, Gideon becomes a 4/4 Human Soldier creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
        [0]: You get an emblem with "As long as you control a Gideon planeswalker, you can't lose the game and your opponents can't win the game."
    """, loyalty = "3")

    private val aegis = Cards.invent("Gideon's Aegis", "{2}{W}{W}", "Enchantment", """
        As this enchantment enters, choose a card name.
        Your opponents can't cast spells with the chosen name.
        Prevent all damage that would be dealt to you and permanents you control by sources with the chosen name.
    """)
    private val pinger = Cards.invent("Akh Aegis Pinger", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val sparker = Cards.invent("Akh Aegis Sparker", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")

    // CR 614.1a, 120.3: Alice's spell's 2 damage to Carol's creature becomes two -1/-1 counters (no damage marked, CR 122.1, 613.4c), while
    // damage to her own creature is dealt as usual (3 players)
    @Test
    fun noncombatDamageToAnOpponentsCreatureBecomesCounters() = scenario(players = 3) {
        alice.battlefield(adept, calf)
        carol.battlefield(ox)
        alice.hand(jolt, jolt)
        alice.castsWithoutCosts(jolt, target = ox)
        resolveAll()
        alice.castsWithoutCosts(jolt, target = calf)
        resolveAll()
        expect {
            ox.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 2
            ox.view.obj?.damage shouldBe 0
            ox.toughness shouldBe 2
            calf.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 0
            calf.view.obj?.damage shouldBe 2
        }
    }

    // CR 702.29a, 118.9: with seven cards in hand, cycling costs {0} instead of {2}, and the card is still discarded as part of the cost
    @Test
    fun cyclingForZeroStillDiscardsTheCard() = scenario {
        alice.battlefield(vantage, "Island", "Island")
        alice.hand(drake, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.library("Swamp")
        // CR 118.9b: she may pay its own {2} instead
        alice.activates(drake, option = "Pay {0}")
        resolveAll()
        expect {
            alice.graveyard has drake
            alice.hand has "Swamp"
            card("Island").tapped shouldBe false
        }
    }

    // CR 702.29a: with six cards in hand, the cycling cost is its own {2}
    @Test
    fun withSixCardsInHandCyclingCostsItsMana() = scenario {
        alice.battlefield(vantage, "Island", "Island")
        alice.hand(drake, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.library("Swamp")
        alice.activates(drake)
        resolveAll()
        expect {
            alice.graveyard has drake
            card("Island", 0).tapped shouldBe true
            card("Island", 1).tapped shouldBe true
        }
    }

    // CR 701.23f, 614.1a: Bob, an opponent, searches only his library's top four cards: the Forest fourth is found, the Plains fifth isn't
    // offered (3 players)
    @Test
    fun anOpponentSearchesOnlyTheTopFourCards() = scenario(players = 3) {
        alice.battlefield(censor)
        bob.library(relic, relic, relic, "Forest", "Plains")
        bob.hand(seeking)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(seeking)
        resolveAll()
        assertEquals(setOf(card("Forest", zone = Zone.Library)), decision<Decision.ChooseObjects>().options.toSet())
        bob.chooses("Forest")
        resolveAll()
        expect {
            bob.hand has "Forest"
            bob.library has "Plains"
        }
    }

    // CR 701.23f: the replacement is only for opponents; Alice, its controller, searches her whole library and finds the Plains fifth
    @Test
    fun itsControllerSearchesTheWholeLibrary() = scenario(players = 3) {
        alice.battlefield(censor)
        alice.library(relic, relic, relic, relic, "Plains")
        alice.hand(seeking)
        alice.castsWithoutCosts(seeking)
        resolveAll()
        assertEquals(setOf(card("Plains", zone = Zone.Library)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses("Plains")
        resolveAll()
        expect { alice.hand has "Plains" }
    }

    // CR 601.2i: cast once, it is the only one cast, so it goes seventh from the top (CR 401.7) and Alice gains 7 life
    @Test
    fun theFirstCastGoesSeventhFromTheTop() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.library("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(dawn)
        alice.casts(dawn)
        resolveAll()
        expect {
            alice.life shouldBe 27
            state.zone(Zone.Library, alice.id).indexOf(card(dawn, zone = Zone.Library)) shouldBe 6
        }
    }

    // CR 201.2, 601.2i, 104.2b: the second one cast from her hand this game wins the game for Alice
    @Test
    fun theSecondCastFromHandWins() = scenario {
        alice.battlefield(*Array(14) { "Plains" })
        alice.hand(dawn, dawn)
        alice.casts(dawn)
        resolveAll()
        alice.casts(dawn)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(alice.id).lost shouldBe false
        }
    }

    // CR 201.2, 601.2i: neither Bob's spell of that name nor Alice's own spell of another name is another one she cast (3 players)
    @Test
    fun onlyYourOwnSpellsOfThatNameCount() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Plains" })
        alice.hand(dawnbreak, dawn)
        alice.library(*Array(9) { "Island" })
        bob.battlefield(*Array(7) { "Plains" })
        bob.hand(dawn)
        carol.library("Island", "Island")
        turn(number = 2, active = bob)
        bob.casts(dawn)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.casts(dawnbreak)
        resolveAll()
        alice.casts(dawn)
        resolveAll()
        expect {
            alice.life shouldBe 32
            bob.life shouldBe 27
            state.player(bob.id).lost shouldBe false
            state.player(carol.id).lost shouldBe false
        }
    }

    /** Alice casts the split card fused, then half [face] of another one: she wins. */
    private fun fusedThenHalf(face: Int) = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Plains", "Island")
        alice.hand(lightWater, lightWater)
        alice.casts(lightWater, way = CastWay(fused = true))
        resolveAll()
        // one spell, though it has two names: the first she cast this game (CR 702.102a)
        expect {
            alice.life shouldBe 25
            state.player(bob.id).lost shouldBe false
        }
        alice.casts(lightWater, way = CastWay(face = face))
        resolveAll()
        expect {
            state.player(alice.id).lost shouldBe false
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe true
        }
    }

    // CR 702.102b, 709.4a, 709.4d, 201.2: a fused split spell has both its halves' names, so it is another spell of the left half's name
    @Test
    fun aFusedSpellCountsForItsLeftHalfsName() = fusedThenHalf(face = 0)

    // CR 702.102b, 709.4a, 709.4d, 201.2: and of the right half's name
    @Test
    fun aFusedSpellCountsForItsRightHalfsName() = fusedThenHalf(face = 1)

    // CR 709.3b, 201.2: a half cast alone has only its own name: the other half isn't another spell of that name, a fused one is
    @Test
    fun aHalfCastAloneCountsOnlyForItsOwnName() = scenario {
        alice.battlefield("Plains", "Island", "Plains", "Island")
        alice.hand(lightWater, lightWater, lightWater)
        alice.casts(lightWater, way = CastWay(face = 0))
        resolveAll()
        alice.casts(lightWater, way = CastWay(face = 1))
        resolveAll()
        expect { state.player(bob.id).lost shouldBe false }
        alice.casts(lightWater, way = CastWay(fused = true))
        resolveAll()
        expect { state.player(bob.id).lost shouldBe true }
    }

    // CR 601.2i, 708.4: a spell cast face down has no name, but is a spell cast this game all the same: the next one isn't the first
    @Test
    fun aNamelessSpellIsCountedAmongTheSpellsCastThisGame() = scenario {
        alice.battlefield(*Array(4) { "Plains" })
        alice.hand(cowled, dawnbreak)
        val down = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
            .single { it.card == card(cowled, zone = Zone.Hand) && it.way.alternative != null }
        alice.casts(cowled, way = down.way)
        resolveAll()
        alice.casts(dawnbreak)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 101.4: Bob, then Carol, choose two cards of their own graveyards; then the rest of each opponent's graveyard is exiled at once;
    // Carol's one card stays (CR 609.3) and Alice's graveyard isn't touched (3 players)
    @Test
    fun eachOpponentKeepsTwoGraveyardCards() = scenario(players = 3) {
        alice.battlefield(sentries)
        alice.graveyard("Plains")
        bob.graveyard("Island", "Swamp", "Mountain")
        carol.graveyard("Forest")
        alice.activates(sentries)
        resolveAll()
        bob.chooses("Island", "Swamp")
        if (pending is Decision.ChooseObjects) carol.chooses("Forest")
        resolveAll()
        expect {
            alice.exile has sentries
            bob.graveyard has "Island"
            bob.graveyard has "Swamp"
            bob.exile has "Mountain"
            carol.graveyard has "Forest"
            alice.graveyard has "Plains"
        }
    }

    // CR 118.9, 601.2f: with two time counters, a spell of mana value 2 may be cast for {0}, one of mana value 3 may not; once each turn
    @Test
    fun aFreeSpellOfManaValueUpToTheCountersOnceEachTurn() = scenario {
        alice.battlefield(hour)
        alice.hand(hourDrake, hourDrake, hourWurm)
        change(Changes.counters(state, TargetRef.Object(card(hour)), CounterKind.Time, 2))
        fun free(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
            .filter { it.card == card(name, zone = Zone.Hand) && it.way.alternative is AbilityOrigin.FromAbility }
        assertTrue(free(hourWurm).isEmpty(), "Mana value 3 is more than the counters")
        alice.casts(hourDrake, way = free(hourDrake).first().way)
        resolveAll()
        expect { alice.battlefield has hourDrake }
        assertTrue(free(hourDrake).isEmpty(), "Once each turn")
    }

    // CR 114.2, 104.3b: at 0 life Alice stays in the game while she controls a Gideon; without one she loses (CR 704.5a, 3 players)
    @Test
    fun theEmblemKeepsItsOwnerInTheGameWhileSheControlsAGideon() = scenario(players = 3) {
        alice.battlefield(gauntlet, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(gauntlet, ability = 2)
        resolveAll()
        change(Changes.life(state, alice.id, -state.player(alice.id).life))
        alice.passes()
        expect { state.player(alice.id).lost shouldBe false }
        move(gauntlet, Zone.Graveyard)
        bob.passes()
        expect { state.player(alice.id).lost shouldBe true }
    }

    // CR 607.2d, 615.1: damage from a permanent with the chosen name to Alice and to her creature is prevented; another source's isn't
    @Test
    fun damageFromSourcesWithTheChosenNameIsPrevented() = scenario(players = 3) {
        alice.battlefield(calf)
        alice.hand(aegis)
        bob.battlefield(pinger, sparker)
        alice.castsWithoutCosts(aegis)
        resolveAll()
        answer(Answer.CardName(pinger))
        resolveAll()
        alice.passes()
        bob.activates(pinger, target = "alice")
        resolveAll()
        change(Changes.tap(state, card(pinger), tapped = false))
        alice.passes()
        bob.activates(pinger, target = calf)
        resolveAll()
        alice.passes()
        bob.activates(sparker, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            calf.view.obj?.damage shouldBe 0
        }
    }
}
