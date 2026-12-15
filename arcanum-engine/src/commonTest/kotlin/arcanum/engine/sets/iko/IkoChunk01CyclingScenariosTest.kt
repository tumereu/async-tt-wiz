package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** IKO chunk 01: cycling, part 1. */
class IkoChunk01CyclingScenariosTest {
    private val recallSeep = Cards.invent("Recall Seep", "{2}{B}", "Sorcery", """
        Target opponent reveals their hand. You choose a nonland card from that player's graveyard or hand and exile it.
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """.trimIndent())
    private val titanicStride = Cards.invent("Titanic Stride", "{4}{G}", "Sorcery", """
        Target creature gets +7/+7 until end of turn. Up to one other target creature blocks it this turn if able.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val salamander = Cards.invent("Rummaging Salamander", "{4}{R}", "Creature — Lizard", """
        When this creature enters, exile target card with a cycling ability from your graveyard. Until the end of your next turn, you may play that card.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent(), "4/4")
    private val havenCrusher = Cards.invent("Haven Crusher", "{4}{R}{R}", "Creature — Rhino Beast", """
        First strike
        Cycling {2}{R} ({2}{R}, Discard this card: Draw a card.)
        When you cycle this card, put a first strike counter on target creature you control.
    """.trimIndent(), "6/4")
    private val ombrax = Cards.invent("Ombrax, Roaming Colossus", "{5}{R}{R}", "Legendary Creature — Dinosaur Turtle", """
        Trample, haste
        Cycling {1}{R}
        When you cycle this card, shuffle it into your library from your graveyard. If you've cycled a card named Ombrax, Roaming Colossus four or more times this game, put it onto the battlefield from your graveyard instead. (Do this before you draw.)
    """.trimIndent(), "8/8")
    private val erraticGale = Cards.invent("Erratic Gale", "{3}{R}{R}", "Enchantment", """
        If a cycling ability of another nonland card would cause you to draw a card, instead exile cards from the top of your library until you exile a card that shares a card type with the cycled card. You may cast that card without paying its mana cost. Then put the exiled cards that weren't cast this way on the bottom of your library in a random order.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val needler = Cards.invent("Cinderkeep Needler", "{1}{R}", "Creature — Human Wizard", """
        Whenever you cycle another card, this creature deals 1 damage to each opponent.
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """.trimIndent(), "2/2")
    private val quarry = Cards.invent("Simple Quarry", "{1}{B}", "Instant", """
        Destroy target creature with mana value 2 or less.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val noose = Cards.invent("Hobbling Noose", "{1}{U}", "Instant", """
        Creatures your opponents control get -2/-0 until end of turn.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """.trimIndent())
    private val vixen = Cards.invent("Thriving Vixen", "{W}", "Creature — Fox", """
        Whenever you cycle another card, put a +1/+1 counter on this creature.
        Cycling {1} ({1}, Discard this card: Draw a card.)
    """.trimIndent(), "1/1")
    private val grotto = Cards.invent("Verdant Trine Grotto", null, "Land — Plains Swamp Forest", """
        ({T}: Add {W}, {B}, or {G}.)
        This land enters tapped.
        Cycling {3} ({3}, Discard this card: Draw a card.)
    """.trimIndent())
    private val duneStrider = Cards.invent("Dune Ambler", "{3}{W}", "Creature — Camel", """
        Plainscycling {2} ({2}, Discard this card: Search your library for a Plains card, reveal it, put it into your hand, then shuffle.)
    """.trimIndent(), "3/3")
    private val bear = Cards.invent("Fernback Cub", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 701.20a, 400.7: you choose among the nonland cards of the opponent's graveyard and revealed hand, and exile the one chosen
    @Test
    fun recallSeepChoosesFromGraveyardOrHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(recallSeep)
        bob.hand(bear, "Forest")
        bob.graveyard(quarry, "Island")
        alice.casts(recallSeep, target = "bob")
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(bear), card(quarry)), choice.options.toSet())
        alice.chooses(quarry)
        expect {
            bob.exile has quarry
            bob.hand has bear
        }
    }

    // CR 115.3, 509.1c: the other target must block the pumped creature if able
    @Test
    fun titanicStrideMakesTheOtherTargetBlockIt() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(titanicStride)
        bob.battlefield(vixen, needler)
        alice.casts(titanicStride, targets = listOf(bear, vixen))
        allPass()
        expect { bear.power shouldBe 9 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        assertFails { declareNone() }
        assertFails { bob.blocks(needler to bear) }
        bob.blocks(vixen to bear)
        expect { vixen.zone shouldBe Zone.Battlefield }
    }

    // CR 702.29f: a card with typecycling has a cycling ability; CR 400.7: the exiled card may be played
    @Test
    fun salamanderExilesATypecyclingCardToPlay() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Plains", "Plains", "Plains", "Plains")
        alice.hand(salamander)
        alice.graveyard(duneStrider, bear)
        alice.casts(salamander, paying = listOf("Mountain", "Mountain#1", "Mountain#2", "Mountain#3", "Mountain#4"))
        allPass()
        resolveAll()
        // the only legal target (the card without cycling isn't one) is chosen without asking
        targetsIfAsked(duneStrider)
        resolveAll()
        expect {
            alice.exile has duneStrider
            alice.graveyard has bear
        }
        alice.casts(duneStrider, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        allPass()
        expect { alice.battlefield has duneStrider }
    }

    // CR 702.29c, 122.1b: the cycled card's trigger puts a first strike counter on a creature of yours
    @Test
    fun havenCrusherCycledGivesAFirstStrikeCounter() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", bear)
        alice.hand(havenCrusher)
        alice.library("Island")
        alice.activates(havenCrusher)
        resolveAll()
        if (pending is Decision.Targets) targets(bear)
        resolveAll()
        expect {
            bear.counters(CounterKind.Keyword(Keyword.FirstStrike)) shouldBe 1
            bear hasKeyword Keyword.FirstStrike.kind
            alice.hand has "Island"
        }
    }

    // CR 702.29c, 400.7: cycled the first time, the card in the graveyard is shuffled into the library; the cycle is counted
    @Test
    fun ombraxShufflesItselfBackOnTheFirstCycle() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(ombrax)
        alice.library("Island", "Island")
        alice.activates(ombrax)
        resolveAll()
        expect {
            alice.library has ombrax
            alice.graveyard lacks ombrax
            alice.hand has "Island"
        }
        assertEquals(1, state.ledgers[alice.id]?.get(Evaluator.cycledKey(ombrax)))
    }

    // CR 702.29c: the fourth cycle of a card with that name puts it onto the battlefield instead
    @Test
    fun ombraxEntersOnTheFourthCycle() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(ombrax)
        alice.library("Island", "Island")
        change(Change.Ledger(alice.id, Evaluator.cycledKey(ombrax), 0, 3))
        alice.activates(ombrax)
        resolveAll()
        expect {
            alice.battlefield has ombrax
            alice.hand has "Island"
        }
    }

    // CR 614.1a, 608.2h: another nonland card's cycling draw is replaced: exile until a card sharing a type with the cycled card, cast it free,
    // the rest go to the bottom
    @Test
    fun erraticGaleReplacesTheCyclingDraw() = scenario {
        alice.battlefield(erraticGale, "Swamp", "Swamp")
        alice.hand(quarry)
        alice.library("Island", "Forest", noose, "Plains")
        bob.battlefield(bear)
        alice.activates(quarry)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has noose
            bear.power shouldBe 0
            alice.exile.size shouldBe 0
        }
        assertEquals(listOf("Plains"), state.player(alice.id).library.take(1).map { state.obj(it)!!.definition.faces[0].name })
    }

    // CR 614.1a: a land's cycling draw is not replaced (only another nonland card's)
    @Test
    fun erraticGaleLeavesALandsCyclingDraw() = scenario {
        alice.battlefield(erraticGale, "Swamp", "Swamp", "Swamp")
        alice.hand(grotto)
        alice.library("Island", noose)
        alice.activates(grotto)
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.exile.size shouldBe 0
        }
    }

    // CR 702.29c: cycling another card deals 1 damage to each opponent
    @Test
    fun needlerHitsEachOpponentWhenAnotherCardIsCycled() = scenario(players = 3) {
        alice.battlefield(needler, "Swamp", "Swamp")
        alice.hand(quarry)
        alice.library("Island")
        alice.activates(quarry)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }
}
