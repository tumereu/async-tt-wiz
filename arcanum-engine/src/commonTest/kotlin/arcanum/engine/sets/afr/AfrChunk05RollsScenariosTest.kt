package arcanum.engine.sets.afr

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * AFR chunk 05: die rolls with results tables (CR 706.3): a roll's own modifier (CR 706.2), a die ability that works in the graveyard, a
 * delayed "when that creature dies, its owner loses the game", and copies of exiled cards cast for an alternative cost or free (CR 707.12).
 * Invented cards with the real cards' oracle text.
 */
class AfrChunk05RollsScenariosTest {
    private val box = Cards.invent("The Box of Many Fates", "{5}", "Legendary Artifact", """
        {2}, {T}: Roll a d20 and subtract the number of cards in your hand. If the result is 0 or less, discard your hand.
        1—9 | Return a card at random from your graveyard to your hand.
        10—19 | Draw two cards.
        20 | Put a creature card from any graveyard onto the battlefield under your control. When that creature dies, its owner loses the game.
    """.trimIndent())
    private val troll = Cards.invent("Bogrot Troll", "{3}{G}{G}", "Creature — Troll", """
        {3}{G}: Roll a d20. Activate only if this card is in your graveyard.
        1—9 | Put this card on top of your library.
        10—19 | Return this card to your hand.
        20 | Return this card to the battlefield tapped.
    """.trimIndent(), "6/2")
    private val tome = Cards.invent("Hollowmage's Tome", "{5}{U}{U}", "Artifact — Book", """
        {T}: Exile target instant or sorcery card from a graveyard. Roll a d20. Activate only as a sorcery.
        1—9 | Copy that card. You may cast the copy.
        10—19 | Copy that card. You may cast the copy by paying {1} rather than paying its mana cost.
        20 | Copy each card exiled with this artifact. You may cast any number of the copies without paying their mana costs.
    """.trimIndent())
    private val pinprick = Cards.invent("Searing Pinprick", "{R}", "Instant", "Searing Pinprick deals 2 damage to any target.")
    private val bear = Cards.invent("Gloomhollow Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val strider = Cards.invent("Ashen Strider", "{2}{B}", "Creature — Zombie", "", "3/3")
    private val insight = Cards.invent("Brightwater Insight", "{1}{U}", "Sorcery", "Draw two cards.")

    private fun Scenario.activateBox(vararg rolls: Answer) {
        random(*rolls)
        alice.activates(box)
        playOut()
    }

    // CR 706.2: the result is the natural 11 minus the two cards in hand, 9; CR 706.3a: so 1—9 returns a card at random
    @Test
    fun boxSubtractsTheHandFromTheRoll() = scenario {
        alice.battlefield(box, "Plains", "Plains")
        alice.hand("Island", "Forest")
        alice.graveyard(bear)
        alice.library("Island", "Island", "Island")
        activateBox(Answer.DieRolls(listOf(11)), Answer.RandomObjects(listOf(card(bear))))
        expect {
            alice.hand has bear
            alice.hand.size shouldBe 3
            alice.library.size shouldBe 3
        }
    }

    // CR 706.2: a natural 2 minus three cards in hand is -1: the hand is discarded, and no row of the table happens (CR 706.3a)
    @Test
    fun boxDiscardsTheHandWhenTheResultIsZeroOrLess() = scenario {
        alice.battlefield(box, "Plains", "Plains")
        alice.hand("Island", "Forest", "Swamp")
        alice.graveyard(bear)
        alice.library("Island", "Island", "Island")
        activateBox(Answer.DieRolls(listOf(2)))
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has bear
            alice.graveyard has "Swamp"
            alice.library.size shouldBe 3
        }
    }

    // CR 706.3a: with no cards in hand a natural 12 is 12: draw two
    @Test
    fun boxDrawsTwoOnTenToNineteen() = scenario {
        alice.battlefield(box, "Plains", "Plains")
        alice.library("Island", "Island", "Island")
        activateBox(Answer.DieRolls(listOf(12)))
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 706.3a: 20 (an empty hand subtracts nothing) puts a creature card from any graveyard onto the battlefield under your control
    // (CR 110.2); CR 603.7c: when it dies, its owner (bob, not its controller) loses the game; with three players the game goes on (CR 800.4a)
    @Test
    fun boxTwentyStealsACreatureWhoseOwnerLosesWhenItDies() = scenario(players = 3) {
        alice.battlefield(box, "Plains", "Plains")
        alice.library("Island", "Island", "Island")
        bob.graveyard(bear)
        carol.graveyard(strider)
        carol.battlefield("Mountain")
        carol.hand(pinprick)
        random(Answer.DieRolls(listOf(20)))
        alice.activates(box)
        playOut(bear)
        expect {
            alice.battlefield has bear
            bob.graveyard.size shouldBe 0
            carol.graveyard has strider
        }
        alice.passes()
        bob.passes()
        carol.casts(pinprick, target = bear)
        playOut()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(alice.id).lost shouldBe false
            state.player(carol.id).lost shouldBe false
            // CR 800.4a: the cards bob owned left the game with him
            (bear in alice.battlefield.names) shouldBe false
        }
    }

    private fun Scenario.trollActivates(roll: Int) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.graveyard(troll)
        alice.library("Island", "Island")
        random(Answer.DieRolls(listOf(roll)))
        alice.activates(troll)
        playOut()
    }

    // CR 113.6b: it works in the graveyard; CR 706.3a: 1—9 puts it on top of the library
    @Test
    fun trollGoesOnTopOfTheLibraryOnALowRoll() = scenario {
        trollActivates(4)
        expect { alice.library.names.first() shouldBe troll; alice.library.size shouldBe 3 }
    }

    // CR 706.3a: 10—19 returns it to its owner's hand
    @Test
    fun trollReturnsToHandOnAMiddleRoll() = scenario {
        trollActivates(15)
        expect { alice.hand has troll }
    }

    // CR 706.3a: 20 returns it to the battlefield tapped
    @Test
    fun trollReturnsToTheBattlefieldTappedOnTwenty() = scenario {
        trollActivates(20)
        expect { alice.battlefield has troll; troll.tapped shouldBe true }
    }

    // CR 113.6: on the battlefield it can't be activated ("Activate only if this card is in your graveyard", CR 602.5b)
    @Test
    fun trollCantBeActivatedOnTheBattlefield() = scenario {
        alice.battlefield(troll, "Forest", "Forest", "Forest", "Forest")
        expect { arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Activate>().none { it.source == card(troll) } shouldBe true }
    }

    // CR 707.12: a copy of the exiled card is made in exile and may be cast, paying its mana cost; CR 707.12a: the card itself stays exiled
    @Test
    fun tomeCopiesTheExiledCardOnALowRoll() = scenario(players = 3) {
        alice.battlefield(tome, "Mountain")
        bob.graveyard(pinprick)
        random(Answer.DieRolls(listOf(7)))
        alice.activates(tome, target = pinprick)
        playOut("bob")
        expect {
            bob.life shouldBe 18
            bob.exile has pinprick
            "Mountain".tapped shouldBe true
        }
    }

    // CR 118.9: 10—19 casts the copy for {1} rather than its mana cost (an Island pays it, which couldn't pay {R})
    @Test
    fun tomeCastsTheCopyForOneOnAMiddleRoll() = scenario {
        alice.battlefield(tome, "Island")
        bob.graveyard(pinprick)
        random(Answer.DieRolls(listOf(13)))
        alice.activates(tome, target = pinprick)
        playOut("bob")
        expect { bob.life shouldBe 18; "Island".tapped shouldBe true }
    }

    // CR 607.2a: the cards exiled with it by earlier activations are remembered; 20 copies each and casts any of them free (CR 118.9)
    @Test
    fun tomeTwentyCopiesEveryCardExiledWithIt() = scenario {
        alice.battlefield(tome)
        alice.graveyard(insight)
        alice.library(*Array(8) { "Island" })
        bob.library(*Array(4) { "Forest" })
        bob.graveyard(pinprick)
        random(Answer.DieRolls(listOf(3)))
        alice.activates(tome, target = insight)
        playOut(may = false)
        expect { alice.exile has insight; alice.hand.size shouldBe 0 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        random(Answer.DieRolls(listOf(20)))
        alice.activates(tome, target = pinprick)
        // the copies are cast in the order alice chooses (CR 608.2d): either one first
        playOut("bob")
        while (pending is Decision.ChooseObjects) answer(Answer.Objects(listOf((pending as Decision.ChooseObjects).options.first())))
        playOut("bob")
        expect {
            bob.life shouldBe 18
            alice.hand.size shouldBe 3
            alice.exile has insight
            bob.exile has pinprick
        }
    }
}
