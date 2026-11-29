package arcanum.engine.sets.afr

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * AFR chunk 12: a creature land with an X/X activation and one granting menace and an attack trigger aimed at the defending player's
 * graveyard, a cast trigger copying creature spells that share no creature type, a reflexive trigger when a pump leaves the power at exactly
 * 20, and die-roll triggers reading the natural result ("a natural 20") and the results after modifiers ("any of those results"). Invented
 * cards with the real cards' oracle text.
 */
class AfrChunk12LandsAndDiceTriggersScenariosTest {
    private val hydraLand = Cards.invent("Den of the Many Heads", null, "Land", """
        If you control two or more other lands, this land enters tapped.
        {T}: Add {G}.
        {X}{G}: Until end of turn, this land becomes an X/X green Hydra creature. It's still a land. X can't be 0.
    """.trimIndent())
    private val beholderLand = Cards.invent("Nest of the Many Eyes", null, "Land", """
        If you control two or more other lands, this land enters tapped.
        {T}: Add {B}.
        {3}{B}: Until end of turn, this land becomes a 3/3 black Beholder creature with menace and "Whenever this creature attacks, exile target card from defending player's graveyard." It's still a land.
    """.trimIndent())
    private val vessa = Cards.invent("Vessa, Curator of Beasts", "{2}{G}{U}", "Legendary Creature — Human Wizard",
        "Whenever you cast a creature spell that doesn't share a creature type with a creature you control or a creature card in your graveyard, " +
            "copy that spell. (A copy of a creature spell becomes a token.)", "3/2")
    private val blaze = Cards.invent("Blaze of the High Peaks", "{4}{R}{R}", "Legendary Creature — Dragon", """
        This spell can't be countered.
        Flying, haste
        {R}: Blaze of the High Peaks gets +1/+0 until end of turn. When its power becomes 20 this way, it deals 20 damage to any target.
    """.trimIndent(), "6/6")
    private val luckyStrike = Cards.invent("Lucky Strike", "{1}{R}", "Instant", """
        Target creature gains double strike until end of turn.
        When you roll a natural 20, return this card from your graveyard to your hand. (A natural 20 is a roll that displays 20 on the die.)
    """.trimIndent())
    private val farida = Cards.invent("Farida, Fiend's Favored", "{2}{U}{R}", "Legendary Creature — Tiefling Warlock",
        "Dark One's Own Luck — Whenever you roll one or more dice, Farida gains flying and menace until end of turn. If any of those results " +
            "was 10 or higher, draw a card.", "3/3")
    private val fateDie = Cards.invent("Afr12 Fate Die", "{1}", "Instant",
        "Roll a d20 and subtract the number of cards in your hand. If the result is 0 or less, discard your hand.")
    private val bear = Cards.invent("Afr12 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val caveBear = Cards.invent("Afr12 Cave Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wolf = Cards.invent("Afr12 Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")

    // CR 107.3a, 205.1b, 613.4b: X = 3 makes a 3/3 Hydra land creature until end of turn
    @Test
    fun hydraLandBecomesAnXByXCreature() = scenario {
        alice.battlefield(hydraLand, "Forest", "Forest", "Forest", "Forest")
        alice.activates(hydraLand, ability = 1, x = 3)
        resolveAll()
        expect {
            hydraLand.power shouldBe 3
            hydraLand.toughness shouldBe 3
            assertTrue(CardType.Creature in hydraLand.types && CardType.Land in hydraLand.types)
        }
    }

    // CR 614.1c: two other lands make it enter tapped, one doesn't
    @Test
    fun creatureLandEntersTappedOnlyWithTwoOtherLands() {
        scenario {
            alice.battlefield("Forest", "Forest")
            alice.hand(hydraLand)
            alice.plays(hydraLand)
            expect { hydraLand.tapped shouldBe true }
        }
        scenario {
            alice.battlefield("Forest")
            alice.hand(hydraLand)
            alice.plays(hydraLand)
            expect { hydraLand.tapped shouldBe false }
        }
    }

    // CR 506.2, 604.3a, 115.1: the granted attack trigger targets only cards in the graveyard of the player attacked (bob), not carol's
    @Test
    fun beholderLandExilesFromTheDefendingPlayersGraveyard() = scenario(players = 3) {
        alice.battlefield(beholderLand, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.graveyard(bear, caveBear)
        carol.graveyard(wolf)
        alice.activates(beholderLand, ability = 1, paying = listOf("Swamp", "Swamp#1", "Swamp#2", "Swamp#3"))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(beholderLand, defender = "bob")
        assertEquals(setOf(card(bear), card(caveBear)), decision<Decision.Targets>().options.map { (it as arcanum.engine.state.TargetRef.Object).id }.toSet())
        answer(Answer.Targets(listOf(arcanum.engine.state.TargetRef.Object(card(bear)))))
        resolveAll()
        expect {
            beholderLand hasKeyword Keyword.Menace.kind
            bob.exile has bear
            bob.graveyard has caveBear
            carol.graveyard has wolf
        }
    }

    // CR 603.2, 205.3d, 707.10f: a Bear shares no type with Vessa (Human Wizard): its copy becomes a token Bear
    @Test
    fun vessaCopiesACreatureSpellSharingNoType() = scenario {
        alice.battlefield(vessa, "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        expect { alice.battlefield.names.count { it == bear } shouldBe 2 }
    }

    // CR 205.3d: a Bear card in your graveyard shares the type: no copy
    @Test
    fun vessaDoesntCopyWhenAGraveyardCreatureCardSharesAType() = scenario {
        alice.battlefield(vessa, "Forest", "Forest")
        alice.graveyard(bear)
        alice.hand(caveBear)
        alice.casts(caveBear)
        resolveAll()
        expect { alice.battlefield.names.count { it == caveBear } shouldBe 1 }
    }

    // CR 603.12, 613.4c: from 19 power the pump makes 20: the reflexive trigger deals 20 damage to bob
    @Test
    fun blazeDealsTwentyWhenItsPowerBecomesTwenty() = scenario {
        alice.battlefield(blaze, counters = listOf(CounterKind.PowerToughness(1, 1) to 13))
        alice.battlefield("Mountain")
        bob.life = 25
        alice.activates(blaze, ability = 0)
        resolve()
        answer(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect {
            blaze.power shouldBe 20
            bob.life shouldBe 5
        }
    }

    // CR 603.12: from 20 the pump makes 21: its power didn't become 20, no trigger
    @Test
    fun blazeDoesNothingPastTwenty() = scenario {
        alice.battlefield(blaze, counters = listOf(CounterKind.PowerToughness(1, 1) to 14))
        alice.battlefield("Mountain")
        alice.activates(blaze, ability = 0)
        resolveAll()
        expect {
            blaze.power shouldBe 21
            bob.life shouldBe 20
            stack.isEmpty()
        }
    }

    // CR 706.2: the natural result is 20 even though the hand subtracts 1 (result 19): the card returns from the graveyard
    @Test
    fun luckyStrikeReturnsOnANatural20() = scenario {
        alice.battlefield("Plains")
        alice.graveyard(luckyStrike)
        alice.hand(fateDie, "Island")
        random(Answer.DieRolls(listOf(20)))
        alice.casts(fateDie)
        resolveAll()
        expect { alice.hand has luckyStrike }
    }

    // CR 706.2: a 19 isn't a natural 20
    @Test
    fun luckyStrikeStaysOnA19() = scenario {
        alice.battlefield("Plains")
        alice.graveyard(luckyStrike)
        alice.hand(fateDie)
        random(Answer.DieRolls(listOf(19)))
        alice.casts(fateDie)
        resolveAll()
        expect { alice.graveyard has luckyStrike }
    }

    // CR 706.2: a natural 11 less the two cards in hand is a 9: Farida gains flying and menace but draws nothing
    @Test
    fun faridaReadsTheResultAfterModifiers() = scenario {
        alice.battlefield(farida, "Plains")
        alice.hand(fateDie, "Island", "Island")
        alice.library("Forest")
        random(Answer.DieRolls(listOf(11)))
        alice.casts(fateDie)
        resolveAll()
        expect {
            farida hasKeyword Keyword.Flying.kind
            farida hasKeyword Keyword.Menace.kind
            alice.hand.size shouldBe 2
        }
    }

    // CR 706.2: a natural 12 less two is 10: Farida draws a card
    @Test
    fun faridaDrawsOnTenOrHigher() = scenario {
        alice.battlefield(farida, "Plains")
        alice.hand(fateDie, "Island", "Island")
        alice.library("Forest")
        random(Answer.DieRolls(listOf(12)))
        alice.casts(fateDie)
        resolveAll()
        expect { alice.hand has "Forest" }
    }
}
