package arcanum.engine.sets.stx

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.Input
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.fin.choosePlayer
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.input.CastWay
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * STX chunk 07: a value that can't go below 0 (CR 107.1b), a found land that becomes a creature with counters for every land that entered
 * (CR 205.1b, 608.2h), a player who loses at ten counters (CR 104.3a), control of one target for each opponent (CR 601.2c, 613.1b), "they may
 * pay" before a copy (CR 707.10c), each player looking and revealing (CR 101.4), a payment of a card put on the bottom (CR 118.12), any number
 * put into a hand with life lost for each, creatures that entered under your control this turn, an alternative cost giving an opponent a land,
 * and abilities granted to a card in exile that cast it for {4} less (CR 113.6, 601.2f). Invented cards with the real cards' oracle text.
 */
class StxChunk07EffectsScenariosTest {
    private val bear = Cards.invent("Seminar Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("Seminar Cub", "{G}", "Creature — Bear", "", "1/1")
    private val colossus = Cards.invent("Seminar Colossus", "{4}{G}", "Creature — Giant", "", "5/5")
    private val tonic = Cards.invent("Campus Tonic", "{G}", "Instant", "You gain 2 life.")
    private val burst = Cards.invent("Lecture Burst", "{4}{R}", "Instant", "Lecture Burst deals 3 damage to each opponent.")
    private val marks = Cards.invent("Dismal Marks", "{1}{B}", "Instant",
        "Target creature gets -X/-X until end of turn, where X is 7 minus the number of cards in that creature's controller's hand.")
    private val unfolding = Cards.invent("Fractal Unfolding", "{1}{G}", "Sorcery",
        "Search your library for a basic land card, put it onto the battlefield tapped, then shuffle. That land becomes a 0/0 green and blue Fractal creature that's still a land. Put a +1/+1 counter on it for each land you had enter the battlefield under your control this turn.")
    private val arena = Cards.invent("Grand Scholar Arena", "{3}", "Artifact", """
        {T}: Add {C}. Put a point counter on this artifact.
        Whenever a creature deals combat damage to you, remove a point counter from this artifact.
        Whenever a creature you control deals combat damage to an opponent, put a point counter on this artifact. Then if it has ten or more point counters on it, remove them all and that player loses the game.
    """)
    private val lured = Cards.invent("Lured by the Cabal", "{1}{U}{U}{U}", "Sorcery",
        "For each opponent, gain control of up to one target creature or planeswalker that player controls with mana value 3 or less.")
    private val relic = Cards.inventFaces("ModalDoubleFaced",
        face("Roaming Relic", "{5}", "Creature — Avatar",
            "Whenever an opponent casts an instant or sorcery spell, they may pay {2}. If they don't, you may copy that spell. You may choose new targets for the copy.", "4/4", null, null),
        face("Scout the Wildlands", "{3}", "Sorcery",
            "Each player looks at the top five cards of their library and may reveal a land card and/or an instant or sorcery card from among them. Each player puts the cards they revealed this way into their hand and the rest on the bottom of their library in a random order. Each player gains 3 life.", null, null, null))
    private val ashreader = Cards.invent("Zealous Ashreader", "{4}{R}", "Creature — Minotaur Shaman",
        "Whenever this creature attacks, you may put an instant or sorcery card from your graveyard on the bottom of your library. If you do, exile the top two cards of your library. You may play those cards this turn.", "3/4")
    private val grubble = Cards.inventFaces("ModalDoubleFaced",
        face("Grubble, Pest Tyrant", "{2}{G}", "Legendary Creature — Pest", """
            Other Pests, Bats, Insects, Snakes, and Spiders you control get +1/+1.
            When Grubble dies, you gain 4 life.
        """, "3/2", null, null),
        face("Hunt for Grubble", "{2}{B}{B}", "Sorcery",
            "Look at the top five cards of your library. You may put any number of them into your hand and the rest into your graveyard. You lose 3 life for each card you put into your hand this way.", null, null, null))
    private val lumera = Cards.inventFaces("ModalDoubleFaced",
        face("Lumera, Dean of Light", "{1}{W}", "Legendary Creature — Bird Cleric", """
            Flying, vigilance
            {T}: Put a +1/+1 counter on each creature that entered the battlefield under your control this turn.
        """, "1/1", null, null),
        face("Duskar, Dean of Gloom", "{2}{B}{B}", "Legendary Creature — Human Warlock", """
            {T}: Put a +1/+1 counter on another target creature, then Duskar deals 2 damage to that creature.
            Whenever a creature you control with a +1/+1 counter on it dies, draw a card.
        """, "4/4", null, null))
    private val mastery = Cards.invent("Greenward Mastery", "{5}{G}", "Sorcery", """
        You may pay {3}{G} rather than pay this spell's mana cost.
        Search your library for up to four basic land cards and reveal them. Put one of them onto the battlefield tapped under an opponent's control if the {3}{G} cost was paid. Put two of them onto the battlefield tapped under your control and the rest into your hand. Then shuffle.
    """)
    private val quillith = Cards.inventFaces("ModalDoubleFaced",
        face("Quillith, Dean of Refinement", "{2}{U}", "Legendary Creature — Djinn Wizard",
            "{T}: You may exile an instant or sorcery card from your hand and put three refine counters on it. It gains \"At the beginning of your upkeep, if this card is exiled, remove a refine counter from it\" and \"When the last refine counter is removed from this card, if it's exiled, you may cast it. It costs {4} less to cast this way.\"",
            "2/2", null, null),
        face("Ozzamar, Dean of Fervor", "{3}{R}{R}", "Legendary Creature — Efreet Shaman", """
            At the beginning of your upkeep, exile the top card of each opponent's library. Until end of turn, you may cast spells from among those exiled cards, and you may spend mana as though it were mana of any color to cast those spells.
            Whenever you cast a spell from exile, put a +1/+1 counter on Ozzamar.
        """, "4/4", null, null))
    private val refine = CounterKind.Named("refine")
    private val point = CounterKind.Named("point")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 608.2h: five cards in the creature's controller's hand: -2/-2
    @Test
    fun dismalMarksCountsTheCreatureControllersHand() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(marks)
        bob.battlefield(bear)
        bob.hand("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(marks, target = bear)
        allPass()
        expect { bob.graveyard has bear }
    }

    // CR 107.1b: with eight cards in that hand X is 0, not -1: no +1/+1
    @Test
    fun dismalMarksNeverGivesABonus() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(marks)
        bob.battlefield(bear)
        bob.hand("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(marks, target = bear)
        allPass()
        expect {
            bear.power shouldBe 2
            bear.toughness shouldBe 2
        }
    }

    // CR 205.1b: a 0/0 Fractal creature that's still an Island; CR 608.2h: the played Forest and the found Island entered this turn
    @Test
    fun fractalUnfoldingCountsEveryLandThatEntered() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(unfolding, "Forest")
        alice.library("Island", "Plains")
        alice.plays("Forest")
        alice.casts(unfolding, paying = listOf("Forest", "Forest#1"))
        allPass()
        alice.chooses("Island")
        resolveAll()
        expect {
            "Island".zone shouldBe arcanum.api.Zone.Battlefield
            "Island".tapped shouldBe true
            assertTrue(CardType.Creature in "Island".types && CardType.Land in "Island".types)
            assertTrue(Subtype("Fractal") in "Island".subtypes && Subtype("Island") in "Island".subtypes)
            "Island".counters(p1p1) shouldBe 2
            "Island".power shouldBe 2
        }
    }

    // CR 104.3a, 800.4a: the opponent dealt damage loses at ten counters, the counters are removed; the game goes on for the others
    @Test
    fun grandScholarArenaTenthCounterLosesTheGame() = scenario(players = 3) {
        alice.battlefield(arena, counters = listOf(point to 9))
        alice.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
            arena.counters(point) shouldBe 0
        }
    }

    // CR 601.2c: one target for each opponent; CR 613.1b: control for good; a mana value 5 creature isn't a legal target
    @Test
    fun luredByTheCabalTakesOneCreatureFromEachOpponent() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(lured)
        bob.battlefield(bear)
        carol.battlefield(cub, colossus)
        perform(Input.Cast(alice.id, card(lured)))
        while (pending is Decision.Targets) {
            val d = pending as Decision.Targets
            assertTrue(target(colossus) !in d.options)
            answer(Answer.Targets(d.options.filter { it == target(bear) || it == target(cub) }))
        }
        playOut()
        allPass()
        expect {
            bear.controller shouldBe alice.id
            cub.controller shouldBe alice.id
            colossus.controller shouldBe carol.id
        }
    }

    // CR 707.10: bob doesn't pay, so alice copies his spell and gains the life too
    @Test
    fun roamingRelicCopiesWhenTheyDontPay() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(relic)
        bob.battlefield("Forest", "Forest", "Forest")
        bob.hand(tonic)
        bob.casts(tonic, paying = listOf("Forest"))
        allPass()
        answer(Answer.YesNo(false))
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 22
        }
    }

    // CR 118.12: bob pays {2}, so there is no copy
    @Test
    fun roamingRelicNoCopyWhenTheyPay() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(relic)
        bob.battlefield("Forest", "Forest", "Forest")
        bob.hand(tonic)
        bob.casts(tonic, paying = listOf("Forest"))
        allPass()
        answer(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 22
        }
    }

    // CR 101.4: each player in turn picks up to a land and an instant or sorcery card from their own top five; the rest go to the bottom
    @Test
    fun scoutTheWildlandsEachPlayerRevealsAndGains() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(relic)
        alice.library("Forest", tonic, "Plains", "Swamp", "Mountain", "Island")
        bob.library(burst, "Mountain", "Mountain", "Mountain", "Mountain", "Forest")
        alice.casts(relic, way = CastWay(face = 1))
        allPass()
        playOut("Forest", tonic, "Mountain", burst)
        expect {
            alice.hand.names.sortedBy { it } shouldBe listOf(tonic, "Forest").sortedBy { it }
            bob.hand.names.sortedBy { it } shouldBe listOf(burst, "Mountain").sortedBy { it }
            alice.life shouldBe 23
            bob.life shouldBe 23
            alice.library.size shouldBe 4
        }
    }

    // CR 118.12: with no instant or sorcery card in the graveyard nothing is put on the bottom, so nothing is exiled
    @Test
    fun zealousAshreaderNeedsACardToPutOnTheBottom() = scenario {
        alice.battlefield(ashreader)
        alice.library("Forest", "Island", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ashreader)
        playOut()
        expect {
            alice.exile.isEmpty()
            alice.library.size shouldBe 3
        }
    }

    // CR 118.12: the instant goes to the bottom, then the top two are exiled and may be played this turn
    @Test
    fun zealousAshreaderExilesTheTopTwoToPlay() = scenario {
        alice.battlefield(ashreader)
        alice.graveyard(tonic)
        alice.library("Forest", "Island", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ashreader)
        playOut(tonic)
        expect {
            alice.exile.names.sortedBy { it } shouldBe listOf("Forest", "Island")
            alice.library.names shouldBe listOf("Plains", tonic)
        }
    }

    // CR 107.1c: any number, here two; 3 life for each of them
    @Test
    fun huntForGrubbleLosesLifeForEachCardKept() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(grubble)
        alice.library("Forest", "Island", "Plains", "Mountain", "Swamp", "Forest")
        alice.casts(grubble, way = CastWay(face = 1))
        allPass()
        alice.chooses("Island", "Plains")
        resolveAll()
        expect {
            alice.hand.names.sortedBy { it } shouldBe listOf("Island", "Plains")
            alice.graveyard.size shouldBe 4
            alice.life shouldBe 14
        }
    }

    // the creature that entered under alice's control this turn gets the counter, the one that was there doesn't
    @Test
    fun lumeraCountersOnlyWhatEnteredThisTurn() = scenario {
        alice.battlefield(lumera, bear, "Forest")
        alice.hand(cub)
        alice.casts(cub)
        allPass()
        alice.activates(lumera)
        allPass()
        expect {
            cub.counters(p1p1) shouldBe 1
            bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 118.9: cast for {3}{G}, one land goes to the chosen opponent tapped, two to alice tapped, the rest to her hand
    @Test
    fun greenwardMasteryGivesAnOpponentALandForTheCheapCost() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(mastery)
        alice.library("Island", "Plains", "Mountain", "Swamp", "Island")
        alice.casts(mastery, way = ownAlternative(mastery))
        allPass()
        alice.chooses("Island", "Plains", "Mountain", "Swamp")
        alice.chooses("Swamp")
        choosePlayer(carol)
        alice.chooses("Plains", "Mountain")
        resolveAll()
        expect {
            "Swamp".controller shouldBe carol.id
            "Swamp".tapped shouldBe true
            "Plains".controller shouldBe alice.id
            "Mountain".tapped shouldBe true
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // CR 113.6, 400.7: the exiled card keeps the granted abilities in exile; three upkeeps later it may be cast for {4} less (CR 601.2f)
    @Test
    fun quillithCastsTheRefinedCardForFourLess() = scenario {
        alice.battlefield(quillith, "Mountain")
        alice.hand(burst)
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.library("Forest", "Forest", "Forest", "Forest")
        alice.activates(quillith)
        allPass()
        alice.chooses(burst)
        resolveAll()
        expect {
            alice.exile has burst
            burst.counters(refine) shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 5)
        resolveAll()
        expect { burst.counters(refine) shouldBe 1 }
        advanceTo(TurnStep.Upkeep, turn = 7)
        playOut()
        expect {
            alice.graveyard has burst
            bob.life shouldBe 17
        }
    }

    // CR 609.4b: the exiled card of bob's is cast with mana of any colour; CR 603.2: Ozzamar gets a counter for a spell cast from exile
    @Test
    fun ozzamarCastsTheOpponentsExiledCard() = scenario {
        alice.battlefield(quillith, "Island")
        backFaceUp(quillith)
        alice.library("Forest", "Forest")
        bob.library("Forest", tonic, "Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { bob.exile has tonic }
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(tonic, paying = listOf("Island"))
        allPass()
        resolveAll()
        expect {
            alice.life shouldBe 22
            "Ozzamar, Dean of Fervor".counters(p1p1) shouldBe 1
        }
    }
}
