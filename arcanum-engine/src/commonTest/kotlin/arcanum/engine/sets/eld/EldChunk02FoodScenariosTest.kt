package arcanum.engine.sets.eld

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertFails

/** ELD chunk 02: Food tokens made by triggers and abilities, Foods sacrificed as costs and by effects, Foods counted. */
class EldChunk02FoodScenariosTest {
    private val ox = Cards.invent("Bartered Ox", "{3}{W}", "Creature — Ox",
        "When this creature dies and when you discard this card, create a Food token.", "3/3")
    private val pitfall = Cards.invent("Sinkhole Snare", "{B}", "Instant", "Destroy target creature.")
    private val purge = Cards.invent("Purge of Cards", "{B}", "Sorcery", "Discard a card.")
    private val ogre = Cards.invent("Gluttonous Ogre", "{2}{B}{G}", "Creature — Troll", """
        Trample
        When this creature enters, create a number of Food tokens equal to the number of opponents you have.
        {1}{G}, Sacrifice another nonland permanent: This creature gets +2/+2 until end of turn.
    """, "3/3")
    private val trail = Cards.invent("Trail of Breadcrumbs", "{1}{G}", "Enchantment", """
        When this enchantment enters, create a Food token.
        Whenever you sacrifice a Food, you may pay {1}. If you do, look at the top two cards of your library. You may reveal a permanent card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
    """)
    private val queen = Cards.invent("Feasting Troll Queen", "{2}{G}{G}{G}{G}", "Creature — Troll Noble", """
        Vigilance, trample
        When this creature enters, if you cast it from your hand, create three Food tokens.
        Sacrifice three Foods: Return this card from your graveyard to the battlefield. Activate only during your turn.
    """, "7/6")
    private val oko = Cards.invent("Oko, Trickster of Crowns", "{1}{G}{U}", "Legendary Planeswalker — Oko", """
        [+2]: Create a Food token.
        [+1]: Target artifact or creature loses all abilities and becomes a green Elk creature with base power and toughness 3/3.
        [−5]: Exchange control of target artifact or creature you control and target creature an opponent controls with power 3 or less.
    """, loyalty = "4")
    private val forager = Cards.invent("Savvy Forager", "{1}{B}{G}", "Creature — Human Warrior", """
        Whenever this creature attacks or blocks, create a Food token.
        Sacrifice two Foods: Draw a card.
    """, "3/3")
    private val feast = Cards.invent("Feast of Death", "{4}{B}{B}", "Sorcery",
        "Each player sacrifices three creatures of their choice. You create three Food tokens.")
    private val gander = Cards.invent("Gilded Gander", "{G}", "Creature — Bird", """
        Flying
        When this creature enters, create a Food token.
        {1}{G}, {T}: Create a Food token.
        {T}, Sacrifice a Food: Add one mana of any color.
    """, "0/2")
    private val cottage = Cards.invent("Cottage of Sweets", null, "Land — Forest", """
        ({T}: Add {G}.)
        This land enters tapped unless you control three or more other Forests.
        When this land enters untapped, create a Food token.
    """)
    private val giantAppetite = Cards.invent("Giant Appetite", "{2}{G}", "Sorcery",
        "You may sacrifice two Foods. If you do, create a 7/7 green Giant creature token. Otherwise, create three Food tokens.")
    private val quarry = Cards.invent("Boars' Quarry", "{4}{G}{G}", "Sorcery",
        "Create three 1/1 green Boar creature tokens with \"When this token dies, create a Food token.\"")

    private val pie = Blb.food

    /** Answers what a card asks until nothing is left to resolve: yes to "you may", the engine's mana suggestion, the cards named in [prefer] (else the fewest allowed). */
    private fun Scenario.go(vararg prefer: String, yes: Boolean = true) {
        var guard = 40
        while (guard-- > 0) {
            resolveAll()
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(yes))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.ChooseObjects -> {
                    val taken = mutableListOf<arcanum.engine.state.ObjectId>()
                    for (name in prefer) {
                        val id = d.options.firstOrNull { o -> o !in taken && state.obj(o)?.let { nameOf(it) } == name } ?: continue
                        if (taken.size < (d.max ?: Int.MAX_VALUE)) taken += id
                    }
                    for (o in d.options) if (taken.size < d.min && o !in taken) taken += o
                    answer(Answer.Objects(taken))
                }
                else -> return
            }
        }
    }

    private fun ScenarioPlayer.count(name: String) = battlefield.names.count { if (name == "Food") it?.startsWith("Food") == true else it == name }

    // CR 603.10a (dies: looks back), 111.10b
    @Test
    fun oxDyingCreatesAFood() = scenario {
        alice.battlefield(ox, "Swamp")
        alice.hand(pitfall)
        alice.casts(pitfall, target = ox)
        go()
        expect {
            alice.graveyard has ox
            alice.count("Food") shouldBe 1
        }
    }

    // CR 701.9a, 603.2: discarding this card from the hand triggers its own ability (the card is in the graveyard by then)
    @Test
    fun oxDiscardedCreatesAFood() = scenario {
        alice.battlefield("Swamp")
        alice.hand(purge, ox)
        alice.casts(purge)
        go(ox)
        expect {
            alice.graveyard has ox
            alice.count("Food") shouldBe 1
        }
    }

    // CR 102.2, 111.10b: one Food for each of the two opponents; one in a two-player game
    @Test
    fun ogreMakesAFoodForEachOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", "Forest", "Forest")
        alice.hand(ogre)
        alice.casts(ogre)
        go()
        expect { alice.count("Food") shouldBe 2 }
    }

    @Test
    fun ogreMakesOneFoodInATwoPlayerGame() = scenario {
        alice.battlefield("Swamp", "Forest", "Forest", "Forest")
        alice.hand(ogre)
        alice.casts(ogre)
        go()
        expect { alice.count("Food") shouldBe 1 }
    }

    // CR 701.21a, 602.2b, 613.4c: another nonland permanent is sacrificed to the cost; the Ogre gets +2/+2
    @Test
    fun ogreSacrificesAnotherNonlandPermanent() = scenario {
        alice.battlefield(ogre, "Forest", "Forest", Blb.idol)
        alice.activates(ogre, choosing = listOf(Blb.idol))
        go()
        expect {
            alice.graveyard has Blb.idol
            ogre.power shouldBe 5
            ogre.toughness shouldBe 5
        }
    }

    // CR 602.2: no other nonland permanent: the cost can't be paid (a land is no choice)
    @Test
    fun ogreCannotSacrificeALand() = scenario {
        alice.battlefield(ogre, "Forest", "Forest", "Forest")
        assertFails { alice.activates(ogre) }
    }

    // CR 701.21 (the trigger on sacrificing a Food), 118.12 (the optional {1}), 701.20 (look; reveal a permanent card; rest on the bottom)
    @Test
    fun trailPaysToLookAtTwoAndTakesAPermanent() = scenario {
        alice.battlefield(trail, pie, "Forest", "Forest", "Forest")
        alice.library(Blb.bear, Blb.unsummon, "Island")
        alice.activates(pie)
        go(Blb.bear)
        expect {
            alice.hand has Blb.bear
            alice.library.names shouldBe listOf("Island", Blb.unsummon)
        }
    }

    @Test
    fun trailDeclinedLeavesTheLibrary() = scenario {
        alice.battlefield(trail, pie, "Forest", "Forest", "Forest")
        alice.library(Blb.bear, Blb.unsummon, "Island")
        alice.activates(pie)
        go(yes = false)
        expect {
            alice.library.names shouldBe listOf(Blb.bear, Blb.unsummon, "Island")
            alice.hand.isEmpty()
        }
    }

    // CR 601.2 (cast from hand), 603.4 (intervening if): three Foods only when cast
    @Test
    fun queenCastFromHandMakesThreeFoods() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(queen)
        alice.casts(queen)
        go()
        expect { alice.count("Food") shouldBe 3 }
    }

    // CR 113.6m, 602.5d: the graveyard ability sacrifices three Foods on your turn; the returned Queen made no Foods (not cast)
    @Test
    fun queenReturnsFromTheGraveyardForThreeFoods() = scenario {
        alice.graveyard(queen)
        alice.battlefield(pie, pie, pie)
        alice.activates(queen, choosing = listOf(pie, pie, pie))
        go()
        expect {
            alice.battlefield has queen
            alice.count("Food") shouldBe 0
            alice.graveyard has pie
        }
    }

    // CR 602.5d: only during your turn
    @Test
    fun queenDoesNotReturnOnAnOpponentsTurn() = scenario {
        turn(active = bob, priority = alice)
        alice.graveyard(queen)
        alice.battlefield(pie, pie, pie)
        assertFails { alice.activates(queen, choosing = listOf(pie, pie, pie)) }
        expect { alice.graveyard has queen }
    }

    // CR 606.3 (a loyalty ability), 111.10b: the +2 makes a Food
    @Test
    fun okoPlusTwoCreatesAFood() = scenario {
        alice.battlefield("Forest", "Island", "Forest")
        alice.hand(oko)
        alice.casts(oko)
        go()
        alice.activates(oko, 0)
        go()
        expect {
            alice.count("Food") shouldBe 1
            oko.loyalty shouldBe 6
        }
    }

    // CR 205.1a, 613.1d: an artifact becomes a creature and stops being an artifact (and a Food); it loses its abilities
    @Test
    fun okoPlusOneTurnsAFoodIntoAnElk() = scenario {
        alice.battlefield("Forest", "Island", "Forest", pie)
        alice.hand(oko)
        alice.casts(oko)
        go()
        alice.activates(oko, 1, target = pie)
        go()
        expect {
            pie.types shouldBe listOf(CardType.Creature)
            pie.subtypes shouldBe listOf(Subtype("Elk"))
            pie.colors shouldBe listOf(Color.Green)
            pie.power shouldBe 3
            pie.toughness shouldBe 3
        }
        assertFails { alice.activates(pie) }
    }

    // CR 602.2: a cost that sacrifices two Foods; CR 121.1
    @Test
    fun foragerSacrificesTwoFoodsToDraw() = scenario {
        alice.battlefield(forager, pie, pie)
        alice.library("Island", "Forest")
        alice.activates(forager, choosing = listOf(pie, pie))
        go()
        expect {
            alice.hand has "Island"
            alice.graveyard has pie
            alice.count(pie) shouldBe 0
        }
    }

    // CR 701.21a (a player sacrifices only a permanent they control): an opponent's Food can't pay (audit: no controller restriction)
    @Test
    fun foragerCannotSacrificeAnOpponentsFood() = scenario {
        alice.battlefield(forager, pie)
        bob.battlefield(pie)
        assertFails { alice.activates(forager) }
    }

    // CR 508.1m: the attack trigger creates a Food
    @Test
    fun foragerAttackingCreatesAFood() = scenario {
        alice.battlefield(forager)
        unblocked(forager)
        go()
        expect { alice.count("Food") shouldBe 1 }
    }

    // CR 701.21a (each player sacrifices as many as they have, up to three), 102.2 (three players), 111.10b
    @Test
    fun feastTakesThreeCreaturesFromEachPlayerOrAll() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", Blb.bear, Blb.bear)
        bob.battlefield(Blb.bear, Blb.bear, Blb.bear, Blb.bear)
        carol.battlefield(Blb.bear, Blb.bear, Blb.bear)
        alice.hand(feast)
        alice.casts(feast)
        go()
        expect {
            alice.count(Blb.bear) shouldBe 0
            bob.count(Blb.bear) shouldBe 1
            carol.count(Blb.bear) shouldBe 0
            alice.count("Food") shouldBe 3
            bob.count("Food") shouldBe 0
        }
    }

    // CR 605.1a, 602.2: both abilities need {T}: sacrificing a Food for mana taps it, so it can't also make a Food
    @Test
    fun ganderTapForManaBlocksTheOtherAbility() = scenario {
        alice.battlefield(gander, pie, "Forest", "Forest")
        alice.activates(gander, 1, choosing = listOf(pie), color = Color.Blue)
        go()
        expect {
            alice.graveyard has pie
            gander.tapped shouldBe true
        }
        assertFails { alice.activates(gander, 0) }
    }

    @Test
    fun ganderMakesAFoodForTwoMana() = scenario {
        alice.battlefield(gander, "Forest", "Forest")
        alice.activates(gander, 0)
        go()
        expect {
            alice.count("Food") shouldBe 1
            gander.tapped shouldBe true
        }
    }

    // CR 614.1c, 603.6a: with three other Forests the land is untapped and makes a Food
    @Test
    fun cottageUntappedMakesAFood() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(cottage)
        alice.plays(cottage)
        go()
        expect {
            cottage.tapped shouldBe false
            alice.count("Food") shouldBe 1
        }
    }

    // CR 614.1c: with fewer than three other Forests it enters tapped and makes no Food
    @Test
    fun cottageTappedMakesNoFood() = scenario {
        alice.battlefield("Forest", "Forest", "Island")
        alice.hand(cottage)
        alice.plays(cottage)
        go()
        expect {
            cottage.tapped shouldBe true
            alice.count("Food") shouldBe 0
        }
    }

    // CR 118.12: the optional sacrifice of two Foods, then a Giant (the Foods are gone) ...
    @Test
    fun giantAppetiteSacrificesTwoFoodsForAGiant() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", pie, pie)
        alice.hand(giantAppetite)
        alice.casts(giantAppetite)
        go(pie, pie)
        expect {
            alice.count(pie) shouldBe 0
            alice.count("Food") shouldBe 0
            alice.battlefield.size shouldBe 4
        }
    }

    // ... and otherwise three Foods; with one Food the sacrifice can't be made
    @Test
    fun giantAppetiteOtherwiseMakesThreeFoods() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", pie)
        alice.hand(giantAppetite)
        alice.casts(giantAppetite)
        go()
        expect {
            alice.count(pie) shouldBe 1
            alice.count("Food") shouldBe 3
        }
    }

    // CR 111.4, 603.10a: each Boar token has its own dies trigger
    @Test
    fun boarTokenDyingCreatesAFood() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Swamp")
        alice.hand(quarry, pitfall)
        alice.casts(quarry)
        go()
        alice.casts(pitfall, target = alice.battlefield.names.first { it?.contains("Boar") == true }!!)
        go()
        expect { alice.count("Food") shouldBe 1 }
    }
}
