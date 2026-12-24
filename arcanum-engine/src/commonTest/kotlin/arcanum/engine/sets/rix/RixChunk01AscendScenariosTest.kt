package arcanum.engine.sets.rix

import arcanum.api.Designation
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The RIX ascend cards, played: the invented names carry the oracle text of Dusk Charger, Orazca Relic, Timestream Navigator, Secrets of
 * the Golden City, Golden Demise, Kumena's Awakening, Expel from Orazca, Tilonalli's Summoner, Vona's Hunger, Twilight Prophet and Radiant
 * Destiny.
 */
class RixChunk01AscendScenariosTest {
    private val ascend = "Ascend (If you control ten or more permanents, you get the city's blessing for the rest of the game.)"
    private val squire = Cards.invent("Gilded Squire", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val ram = Cards.invent("Golden Ram", "{2}{W}", "Creature — Goat", "", "3/3")
    private val jackal = Cards.invent("Sunlit Jackal", "{B}", "Creature — Jackal", "", "1/1")

    private val courser = Cards.invent("Gloam Courser", "{3}{B}", "Creature — Horse", """
        $ascend
        This creature gets +2/+2 as long as you have the city's blessing.
    """, "3/3")
    private val idol = Cards.invent("Golden Idol of Zahl", "{3}", "Artifact", """
        $ascend
        {T}: Add {C}.
        {T}, Sacrifice this artifact: You gain 3 life and draw a card. Activate only if you have the city's blessing.
    """)
    private val pilot = Cards.invent("Chronotide Pilot", "{1}{U}", "Creature — Human Pirate Wizard", """
        $ascend
        {2}{U}{U}, {T}, Put this creature on the bottom of its owner's library: Take an extra turn after this one. Activate only if you have the city's blessing.
    """, "1/1")
    private val lore = Cards.invent("Lore of the Gilded Spire", "{1}{U}{U}", "Sorcery", """
        $ascend
        Draw two cards. If you have the city's blessing, draw three cards instead.
    """)
    private val doom = Cards.invent("Gilded Doom", "{1}{B}{B}", "Sorcery", """
        $ascend
        All creatures get -2/-2 until end of turn. If you have the city's blessing, instead only creatures your opponents control get -2/-2 until end of turn.
    """)
    private val rousing = Cards.invent("Rousing of the Deep Seer", "{2}{U}{U}", "Enchantment", """
        $ascend
        At the beginning of your upkeep, each player draws a card. If you have the city's blessing, instead only you draw a card.
    """)
    private val castOut = Cards.invent("Cast Out of the Golden City", "{1}{U}", "Instant", """
        $ascend
        Return target nonland permanent to its owner's hand. If you have the city's blessing, you may put that permanent on top of its owner's library instead.
    """)
    private val caller = Cards.invent("Emberkin Caller", "{1}{R}", "Creature — Human Shaman", """
        $ascend
        Whenever this creature attacks, you may pay {X}{R}. If you do, create X 1/1 red Elemental creature tokens that are tapped and attacking. At the beginning of the next end step, exile those tokens unless you have the city's blessing.
    """, "1/1")
    private val craving = Cards.invent("Bloodqueen's Craving", "{2}{B}", "Instant", """
        $ascend
        Each opponent sacrifices a creature of their choice. If you have the city's blessing, instead each opponent sacrifices half the creatures they control of their choice, rounded up.
    """)
    private val oracle = Cards.invent("Dusk Oracle of Torrezon", "{2}{B}{B}", "Creature — Vampire Cleric", """
        Flying
        $ascend
        At the beginning of your upkeep, if you have the city's blessing, reveal the top card of your library and put it into your hand. Each opponent loses X life and you gain X life, where X is that card's mana value.
    """, "2/4")
    private val fate = Cards.invent("Shining Fate", "{2}{W}", "Enchantment", """
        $ascend
        As this enchantment enters, choose a creature type.
        Creatures you control of the chosen type get +1/+1. As long as you have the city's blessing, they also have vigilance.
    """)

    private val sprite = Cards.invent("Coinpurse Sprite", "{1}{U}", "Creature — Faerie",
        "When this creature enters, you may pay {X}. If you do, draw X cards.", "1/1")

    private fun lands(name: String, n: Int): Array<String> = Array(n) { name }
    private fun Scenario.blessed(player: ScenarioPlayer): Boolean = Designation.CitysBlessing in state.player(player.id).designations

    // CR 702.131b, 702.131c: the tenth permanent you control gives the blessing at once (an opponent's permanents don't count, and a player
    // without ascend gets none), and it stays when you control fewer again, for the rest of the game
    @Test
    fun aPermanentsAscendGivesTheBlessingForTheRestOfTheGame() = scenario {
        alice.battlefield(courser, idol, *lands("Swamp", 7))
        alice.hand("Swamp")
        alice.library("Island")
        bob.battlefield(*lands("Plains", 12))
        expect { courser.power shouldBe 3 }
        alice.plays("Swamp")
        expect { courser.power shouldBe 5; courser.toughness shouldBe 5 }
        // CR 602.5b: now the relic's ability may be activated; sacrificing it leaves nine permanents
        alice.activates(idol, ability = 1)
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.hand has "Island"
            alice.battlefield lacks idol
            courser.power shouldBe 5
        }
        assertTrue(blessed(alice))
        assertFalse(blessed(bob))
    }

    // CR 602.5b: without the blessing the ability can't be activated
    @Test
    fun theNavigatorNeedsTheBlessing() = scenario {
        alice.battlefield(pilot, *lands("Island", 4))
        assertFailsWith<IllegalArgumentException> { alice.activates(pilot) }
    }

    // CR 601.2h (the cost puts it on the bottom of its owner's library), 500.7: with the blessing, an extra turn after this one
    @Test
    fun theNavigatorGoesToTheBottomOfTheLibraryForAnExtraTurn() = scenario {
        alice.battlefield(pilot, *lands("Island", 9))
        alice.library("Plains", "Plains")
        settle()
        alice.activates(pilot)
        resolveAll()
        expect {
            alice.battlefield lacks pilot
            alice.library.names.last() shouldBe pilot
        }
        assertEquals(listOf(alice.id), state.turn.extraTurns)
    }

    // CR 702.131a, 608.2c: the sorcery's ascend gives the blessing as it resolves, before its draw: three cards
    @Test
    fun theSorcerysAscendDrawsThreeWithTenPermanents() = scenario {
        alice.battlefield(*lands("Island", 10))
        alice.hand(lore)
        alice.library("Plains", "Plains", "Plains", "Plains")
        alice.casts(lore)
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
        assertTrue(blessed(alice))
    }

    // CR 702.131a, 110.1: the spell itself isn't a permanent: with nine permanents it draws two and gives no blessing
    @Test
    fun theSpellIsntOneOfTheTen() = scenario {
        alice.battlefield(*lands("Island", 9))
        alice.hand(lore)
        alice.library("Plains", "Plains", "Plains", "Plains")
        alice.casts(lore)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
        assertFalse(blessed(alice))
    }

    // CR 702.131c: each player's blessing is their own: Bob's doesn't change Alice's spell, so every creature gets -2/-2
    @Test
    fun withoutTheBlessingEveryCreatureGetsMinusTwo() = scenario(players = 3) {
        alice.battlefield(squire, *lands("Swamp", 3))
        alice.hand(doom)
        bob.battlefield(courser, *lands("Plains", 9))
        carol.battlefield(ram)
        alice.casts(doom)
        resolveAll()
        expect {
            alice.graveyard has squire
            courser.power shouldBe 3
            ram.power shouldBe 1
        }
        assertTrue(blessed(bob))
        assertFalse(blessed(alice))
    }

    // CR 702.131a, 608.2c: with the blessing only the creatures Alice's opponents control get -2/-2
    @Test
    fun withTheBlessingOnlyTheOpponentsCreaturesGetMinusTwo() = scenario(players = 3) {
        alice.battlefield(squire, *lands("Swamp", 9))
        alice.hand(doom)
        bob.battlefield(jackal)
        carol.battlefield(ram)
        alice.casts(doom)
        resolveAll()
        expect {
            squire.power shouldBe 2
            bob.graveyard has jackal
            ram.power shouldBe 1
        }
    }

    // CR 503.1, 608.2c: at the beginning of Alice's upkeep, with the blessing, only she draws
    @Test
    fun withTheBlessingOnlyYouDrawInYourUpkeep() = scenario(players = 3) {
        alice.battlefield(rousing, *lands("Island", 9))
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        carol.library("Plains", "Plains")
        turn(number = 3, active = carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.hand.size shouldBe 1
            bob.hand.size shouldBe 0
            carol.hand.size shouldBe 0
        }
    }

    // CR 702.131a, 608.2d: with the blessing Alice may put the permanent on top of its owner's library instead
    @Test
    fun withTheBlessingThePermanentGoesOnTopOfItsOwnersLibrary() = scenario {
        alice.battlefield(*lands("Island", 10))
        alice.hand(castOut)
        bob.battlefield(ram)
        bob.library("Plains")
        alice.casts(castOut, target = ram)
        playOut(may = true)
        expect {
            bob.library.names.first() shouldBe ram
            bob.hand lacks ram
        }
    }

    // CR 608.2c: declining the library keeps the instruction it would have replaced: back to its owner's hand
    @Test
    fun decliningTheLibraryReturnsItToItsOwnersHand() = scenario {
        alice.battlefield(*lands("Island", 10))
        alice.hand(castOut)
        bob.battlefield(ram)
        bob.library("Plains")
        alice.casts(castOut, target = ram)
        playOut(may = false)
        expect {
            bob.hand has ram
            bob.library.names shouldBe listOf("Plains")
        }
    }

    /** Alice attacks with the summoner and pays {X}{R} with X = [x] as its trigger resolves; Bob doesn't block; combat ends. */
    private fun Scenario.summonerAttacksPaying(x: Int) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(caller)
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        val chosen = decision<Decision.ChooseNumber>()
        assertEquals(0, chosen.min)
        answer(Answer.Number(x))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
    }

    // CR 107.3f (X chosen as it is paid), 508.4 (tapped and attacking), 603.7a: two Elementals attack, and without the blessing the delayed
    // trigger exiles them at the beginning of the end step
    @Test
    fun theSummonersTokensAreExiledAtTheEndStepWithoutTheBlessing() = scenario {
        alice.battlefield(caller, *lands("Mountain", 3))
        summonerAttacksPaying(2)
        expect {
            bob.life shouldBe 17
            alice.battlefield.names.count { it == "Elemental Token" } shouldBe 2
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield lacks "Elemental Token" }
    }

    // CR 702.131b, 608.2c: the two tokens make ten permanents, so Alice gets the blessing as they enter, and the end step trigger keeps them
    @Test
    fun theTokensThemselvesBringTheBlessingThatKeepsThem() = scenario {
        alice.battlefield(caller, *lands("Mountain", 7))
        summonerAttacksPaying(2)
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Elemental Token" } shouldBe 2 }
        assertTrue(blessed(alice))
    }

    // CR 107.1a, 101.4, 701.21a: with the blessing each opponent sacrifices half the creatures they control, rounded up: two of Bob's three,
    // Carol's only one; Alice's own creature stays
    @Test
    fun withTheBlessingEachOpponentSacrificesHalfRoundedUp() = scenario(players = 3) {
        alice.battlefield(courser, *lands("Swamp", 9))
        alice.hand(craving)
        bob.battlefield(squire, ram, jackal)
        carol.battlefield(ram)
        alice.casts(craving)
        playOut(squire, jackal, ram)
        expect {
            bob.battlefield.names shouldBe listOf(ram)
            carol.battlefield lacks ram
            alice.battlefield has courser
        }
    }

    // CR 603.4, 608.2h: with the blessing, the revealed card's mana value: each opponent loses 3 and Alice gains 3, once
    @Test
    fun theOracleDrainsEachOpponentByTheRevealedCardsManaValue() = scenario(players = 3) {
        alice.battlefield(oracle, *lands("Swamp", 9))
        alice.library(ram, "Plains")
        turn(number = 3, active = carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            alice.hand has ram
            alice.life shouldBe 23
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 107.3f, 118.12, 107.3m: the creature's spell had no X, so its enters trigger's X is chosen as {X} is paid: up to the three Islands left
    // after casting it; two paid, two cards
    @Test
    fun anEntersTriggersXIsChosenAsItIsPaid() = scenario {
        alice.battlefield(*lands("Island", 5))
        alice.hand(sprite)
        alice.library("Plains", "Plains", "Plains")
        alice.casts(sprite)
        resolveAll()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        val x = decision<Decision.ChooseNumber>()
        assertEquals(0 to 3, x.min to x.max)
        answer(Answer.Number(2))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.battlefield has sprite
        }
    }

    // CR 702.131b, 614.12, 611.3a: the enchantment is the tenth permanent, so as soon as it is on the battlefield Alice has the blessing: the
    // chosen type gets +1/+1 and vigilance
    @Test
    fun theTenthPermanentsOwnAscendCounts() = scenario {
        alice.battlefield(squire, *lands("Plains", 8))
        alice.hand(fate)
        alice.casts(fate)
        resolveAll()
        answer(Answer.SubtypeChoice(Subtype("Soldier")))
        resolveAll()
        expect {
            squire.power shouldBe 3
            squire hasKeyword Keyword.Vigilance.kind
        }
        assertTrue(blessed(alice))
    }
}
