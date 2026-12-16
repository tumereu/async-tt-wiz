package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** ELD chunk 03: an Aura that reads the enchanted creature's controller's graveyard, a count that includes the Aura, a Knight-only bonus before a
 * fight, every player's hand size and draws, three death and graveyard events on one ability, and attacking and blocking restrictions. */
class EldChunk03EnchantFightMillScenariosTest {
    private val charm = Cards.invent("Dwindling Charm", "{U}", "Enchantment — Aura", """
        Flash
        Enchant creature
        Enchanted creature gets -2/-0. It gets -6/-0 instead as long as its controller has seven or more cards in their graveyard.
    """)
    private val tribute = Cards.invent("Gleaming Tribute", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1 for each artifact and/or enchantment you control.
    """)
    private val duel = Cards.invent("Lance Duel", "{1}{R}", "Sorcery",
        "Choose target creature you control and target creature you don't control. The creature you control gets +2/+1 until end of turn if it's a Knight. Then those creatures fight each other. (Each deals damage equal to its power to the other.)")
    private val wolf = Cards.invent("Hungry Wolf", "{2}{G}{G}", "Creature — Wolf", """
        When this creature enters, it fights up to one target creature you don't control.
        Sacrifice a Food: Put a +1/+1 counter on this creature. It gains indestructible until end of turn. Tap it.
    """, "3/3")
    private val folio = Cards.invent("Folio of Whims", "{1}{U}", "Artifact — Book", """
        Players have no maximum hand size.
        {X}{X}, {T}: Each player draws X cards.
        {2}{U}, {T}: Each opponent mills cards equal to the number of cards in their hand.
    """)
    private val mordrain = Cards.invent("Sir Mordrain, the Grim", "{3}{B}{B}", "Legendary Creature — Human Knight", """
        Whenever another creature dies, or a creature card is put into a graveyard from anywhere other than the battlefield, or a creature card leaves your graveyard, Sir Mordrain deals 1 damage to each opponent.
        {1}{B}: Each player mills a card. (They each put the top card of their library into their graveyard.)
    """, "5/4")
    private val watcher = Cards.invent("Vantress Watcher", "{1}{U}", "Artifact Creature — Gargoyle", """
        Flying
        This creature can't attack unless defending player has seven or more cards in their graveyard.
        This creature can't block unless you have four or more cards in hand.
        {T}: Each player mills a card.
    """, "5/4")

    private val ogre = Cards.invent("Eld Tiny Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val knight = Cards.invent("Eld Joust Knight", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val squire = Cards.invent("Eld Joust Squire", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val wall = Cards.invent("Eld Joust Bulwark", "{1}{G}", "Creature — Plant", "", "2/4")
    private val bear = Cards.invent("Eld Konrad Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val fodder = Cards.invent("Eld Konrad Fodder", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val trinket = Cards.invent("Eld Tribute Trinket", "{1}", "Artifact", "")
    private val bauble = Cards.invent("Eld Tribute Bauble", "{1}", "Artifact", "")
    private val doom = Cards.invent("Eld Konrad Doom", "{0}", "Instant", "Destroy target creature.")
    private val raise = Cards.invent("Eld Konrad Raise", "{0}", "Sorcery", "Return target creature card from your graveyard to your hand.")
    private val purge = Cards.invent("Eld Konrad Purge", "{0}", "Instant", "Exile target card from a graveyard.")

    private fun islands(n: Int) = Array(n) { "Island" }

    // CR 611.3a, 613.4c: -2/-0 while the enchanted creature's controller (Bob) has six cards in his graveyard, Alice's seven not counting
    // (CR 404.1); -6/-0 instead once his seventh card arrives
    @Test
    fun dwindlingCharmReadsTheEnchantedCreaturesControllersGraveyard() = scenario {
        alice.battlefield(charm)
        bob.battlefield(ogre)
        attach(charm, ogre)
        alice.graveyard(*islands(7))
        bob.graveyard(*islands(6))
        bob.hand("Swamp")
        expect { ogre.power shouldBe 2; ogre.toughness shouldBe 4 }
        move("Swamp", Zone.Graveyard)
        expect { ogre.power shouldBe -2; ogre.toughness shouldBe 4 }
    }

    // CR 613.4c: Alice's enchantments (the Aura itself) and artifacts count, also on Bob's creature; Bob's artifact doesn't ("you": the
    // Aura's controller)
    @Test
    fun gleamingTributeCountsItsControllersArtifactsAndEnchantments() = scenario {
        alice.battlefield(tribute, trinket)
        bob.battlefield(ogre, bauble)
        attach(tribute, ogre)
        expect { ogre.power shouldBe 6; ogre.toughness shouldBe 6 }
    }

    // CR 608.2b-c, 701.14a: the Knight gets +2/+1 first, so it deals 4 and kills the 2/4 and survives its 2 damage
    @Test
    fun lanceDuelGivesAKnightTheBonusBeforeTheFight() = scenario {
        alice.battlefield("Mountain", "Mountain", knight)
        alice.hand(duel)
        bob.battlefield(wall)
        alice.casts(duel, targets = listOf(knight, wall))
        allPass()
        expect {
            wall.zone shouldBe Zone.Graveyard
            knight.zone shouldBe Zone.Battlefield
            knight.power shouldBe 4
            knight.toughness shouldBe 3
        }
    }

    // CR 608.2c: a creature that isn't a Knight gets nothing: 2 damage leaves the 2/4 alive and kills the 2/2
    @Test
    fun lanceDuelGivesANonKnightNothing() = scenario {
        alice.battlefield("Mountain", "Mountain", squire)
        alice.hand(duel)
        bob.battlefield(wall)
        alice.casts(duel, targets = listOf(squire, wall))
        allPass()
        expect {
            wall.zone shouldBe Zone.Battlefield
            squire.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.14a (it fights on entering), 111.10b, 702.12b (indestructible), 701.26a
    @Test
    fun hungryWolfFightsThenFeedsOnAFood() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", Blb.food)
        alice.hand(wolf)
        bob.battlefield(bear)
        alice.casts(wolf)
        allPass()
        resolveAll()
        answer(arcanum.engine.decision.Answer.Targets((pending as arcanum.engine.decision.Decision.Targets).options))
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            wolf.view.obj?.damage shouldBe 2
        }
        alice.activates(wolf, ability = 0)
        resolveAll()
        expect {
            wolf.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            wolf hasKeyword Keyword.Indestructible.kind
            wolf.tapped shouldBe true
            Blb.food.zone shouldBe Zone.Graveyard
        }
    }

    // CR 107.3a: {X}{X} with X = 2 costs four mana and every player draws two (CR 121.2)
    @Test
    fun folioOfWhimsMakesEveryPlayerDrawX() = scenario(players = 3) {
        alice.battlefield(folio, *islands(4))
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains", "Plains", "Plains")
        carol.library("Plains", "Plains", "Plains")
        alice.activates(folio, ability = 0, x = 2)
        allPass()
        expect {
            alice.hand.size shouldBe 2
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 2
        }
    }

    // CR 701.17a: each opponent mills as many cards as are in their own hand; Alice, no opponent of hers, mills none
    @Test
    fun folioOfWhimsMillsEachOpponentByTheirOwnHand() = scenario(players = 3) {
        alice.battlefield(folio, *islands(3))
        alice.hand("Plains", "Plains")
        bob.hand("Plains", "Plains", "Plains")
        carol.hand("Plains")
        alice.library(*islands(5))
        bob.library(*islands(5))
        carol.library(*islands(5))
        alice.activates(folio, ability = 1)
        allPass()
        expect {
            alice.graveyard.size shouldBe 0
            bob.graveyard.size shouldBe 3
            carol.graveyard.size shouldBe 1
        }
    }

    // CR 402.2: an opponent of the Folio's controller has no maximum hand size either, so Bob keeps nine cards through his cleanup (CR 514.1)
    @Test
    fun folioOfWhimsLiftsEveryPlayersMaximumHandSize() = scenario {
        alice.battlefield(folio)
        bob.hand(*islands(9))
        alice.library(*islands(3))
        bob.library(*islands(3))
        turn(number = 2, active = bob)
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { bob.hand.size shouldBe 9 }
    }

    // CR 700.4: another creature dying deals 1 damage to each opponent (CR 102.2: both, with three players), never to its controller
    @Test
    fun sirMordrainDealsDamageWhenAnotherCreatureDies() = scenario(players = 3) {
        alice.battlefield(mordrain)
        alice.hand(doom)
        bob.battlefield(bear)
        alice.casts(doom, target = bear)
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    // CR 700.4: its own death is neither "another creature" nor a card put into a graveyard from anywhere but the battlefield
    @Test
    fun sirMordrainIgnoresItsOwnDeath() = scenario(players = 3) {
        alice.battlefield(mordrain)
        alice.hand(doom)
        alice.casts(doom, target = mordrain)
        resolveAll()
        expect {
            mordrain.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 701.17a, 603.2: each creature card milled (Alice's and Bob's, not Carol's land) is put into a graveyard from a library: two triggers
    @Test
    fun sirMordrainCountsEachMilledCreatureCard() = scenario(players = 3) {
        alice.battlefield(mordrain, "Swamp", "Swamp")
        alice.library(fodder)
        bob.library(fodder)
        carol.library("Plains")
        alice.activates(mordrain)
        allPass()
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
        }
    }

    // CR 603.10a: a creature card leaving Alice's graveyard triggers it; one leaving Bob's graveyard doesn't, and exiling it isn't putting a card
    // into a graveyard
    @Test
    fun sirMordrainSeesCreatureCardsLeaveOnlyItsControllersGraveyard() = scenario(players = 3) {
        alice.battlefield(mordrain)
        alice.hand(raise, purge)
        alice.graveyard(fodder)
        bob.graveyard(bear)
        alice.casts(purge, target = bear)
        resolveAll()
        expect { bob.life shouldBe 20; carol.life shouldBe 20 }
        alice.casts(raise, target = fodder)
        resolveAll()
        expect {
            fodder.zone shouldBe Zone.Hand
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 508.1c, 506.2: it can't attack Bob (six cards in his graveyard) but can attack Carol (seven)
    @Test
    fun vantressWatcherAttacksOnlyAPlayerWithSevenCardsInTheirGraveyard() = scenario(players = 3) {
        alice.battlefield(watcher)
        bob.graveyard(*islands(6))
        carol.graveyard(*islands(7))
        turn(step = TurnStep.DeclareAttackers)
        assertFailsWith<Throwable> { alice.attacks(watcher, defender = "bob") }
        alice.attacks(watcher, defender = "carol")
        expect { watcher.tapped shouldBe true }
    }

    // CR 509.1b: with three cards in Alice's hand it can't block
    @Test
    fun vantressWatcherCantBlockWithThreeCardsInHand() = scenario {
        alice.battlefield(watcher)
        alice.hand(*islands(3))
        bob.battlefield(bear)
        turn(number = 2, active = bob, step = TurnStep.DeclareAttackers)
        bob.attacks(bear, defender = "alice")
        allPass()
        assertFailsWith<Throwable> { alice.blocks(watcher to bear) }
    }

    // CR 509.1b: with four cards in hand it blocks, and the 2/2 dies
    @Test
    fun vantressWatcherBlocksWithFourCardsInHand() = scenario {
        alice.battlefield(watcher)
        alice.hand(*islands(4))
        bob.battlefield(bear)
        turn(number = 2, active = bob, step = TurnStep.DeclareAttackers)
        bob.attacks(bear, defender = "alice")
        allPass()
        alice.blocks(watcher to bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bear.zone shouldBe Zone.Graveyard }
    }
}
