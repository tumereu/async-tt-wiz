package arcanum.engine.sets.m19

import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * M19 chunk 07, played: lords of one creature type (a two-group lord counting a creature in both groups once, a lord that fetches
 * another copy of itself, a lord that sacrifices a Goblin, itself included, to destroy an artifact, a lord granting double strike to
 * the Knights there as it resolves) and statics on "as long as you control" an artifact or a blue creature. The cards are invented,
 * with the real cards' oracle text.
 */
class M19Chunk07ModifyPtScenariosTest {
    private val aeronaut = Cards.invent("Cogwing Aeronaut", "{2}{W}{U}", "Creature — Human Artificer",
        "As long as you control an artifact, this creature gets +2/+0 and has flying.", "2/4")
    private val viscount = Cards.invent("Marrow Viscount", "{1}{B}{B}", "Creature — Zombie Wizard",
        "Skeletons you control and other Zombies you control get +1/+1 and have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)", "2/2")
    private val kinhorn = Cards.invent("Sylvan Kinhorn", "{G}{G}", "Creature — Elf Druid", """
        Other Elves you control get +1/+1.
        {4}{G}{G}, {T}: Search your library for a card named Sylvan Kinhorn, put it onto the battlefield, then shuffle.
    """, "1/1")
    private val sentinel = Cards.invent("Tidewrought Sentinel", "{5}", "Artifact Creature — Construct",
        "This creature gets +2/+0 as long as you control a blue creature.", "3/5")
    private val novice = Cards.invent("Brasswire Novice", "{U}", "Creature — Human Artificer",
        "This creature gets +1/+0 as long as you control an artifact.", "1/2")
    private val scrapboss = Cards.invent("Goblin Scrapboss", "{2}{R}{R}", "Creature — Goblin Warrior", """
        Other Goblins you control get +1/+1.
        Sacrifice a Goblin: Destroy target artifact.
    """, "3/3")
    private val wraith = Cards.invent("Paramount Wraith", "{1}{U}", "Creature — Spirit", """
        Flying
        Other Spirits you control get +1/+1.
    """, "1/3")
    private val banneret = Cards.invent("Stalwart Banneret", "{3}{W}", "Creature — Human Knight", """
        Other Knights you control get +1/+1.
        {3}{W}{W}: Knights you control gain double strike until end of turn.
    """, "3/4")

    private val ghoul = Cards.invent("Rattling Ghoul", "{1}{B}", "Creature — Zombie Skeleton", "", "1/1")
    private val walker = Cards.invent("Mirebound Walker", "{1}{B}", "Creature — Zombie", "", "1/1")
    private val kinwoodElf = Cards.invent("Kinwood Elf", "{G}", "Creature — Elf", "", "1/1")
    private val grunt = Cards.invent("Scrap Grunt", "{1}{R}", "Creature — Goblin", "", "2/1")
    private val kettle = Cards.invent("Rusted Kettle", "{2}", "Artifact", "")
    private val bauble = Cards.invent("Cogwork Bauble", "{1}", "Artifact", "")
    private val errantWisp = Cards.invent("Errant Wisp", "{U}", "Creature — Spirit", "", "1/1")
    private val shade = Cards.invent("Wandering Shade", "{U}", "Creature — Spirit", "", "1/1")
    private val squire = Cards.invent("Squire Errant", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val secondSquire = Cards.invent("Second Squire", "{W}", "Creature — Human Knight", "", "1/1")
    private val footman = Cards.invent("Hedge Footman", "{1}{W}", "Creature — Human Soldier", "", "2/2")

    // CR 611.3a, 613.4c, 613.1f: +2/+0 and flying while you control an artifact, both gone once it leaves
    @Test
    fun aeronautFliesOnlyWhileYouControlAnArtifact() = scenario {
        alice.battlefield(aeronaut, bauble)
        expect {
            aeronaut.power shouldBe 4
            aeronaut.toughness shouldBe 4
            aeronaut hasKeyword Keyword.Flying.kind
        }
        move(bauble, Zone.Graveyard)
        expect {
            aeronaut.power shouldBe 2
            aeronaut lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 604.2, 613.4c: audit (false alarm, one ability since reaudit2): a Skeleton that is also another Zombie gets +1/+1 once, not
    // +2/+2; the source itself isn't one of the "other Zombies"
    @Test
    fun viscountCountsACreatureInBothGroupsOnce() = scenario {
        alice.battlefield(viscount, ghoul, walker)
        expect {
            ghoul.power shouldBe 2
            ghoul.toughness shouldBe 2
            ghoul hasKeyword Keyword.Deathtouch.kind
            walker.power shouldBe 2
            walker hasKeyword Keyword.Deathtouch.kind
            viscount.power shouldBe 2
            viscount lacksKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 613.4c, 109.5 ("you control"): two Viscounts boost each other (each is another Zombie to the other); the opponent's Zombie is
    // left out
    @Test
    fun twoViscountsBoostEachOtherButNotTheOpponentsZombie() = scenario {
        alice.battlefield(viscount, viscount)
        bob.battlefield(walker)
        expect {
            card(viscount, 0).power shouldBe 3
            card(viscount, 1).toughness shouldBe 3
            card(viscount, 0) hasKeyword Keyword.Deathtouch.kind
            walker.power shouldBe 1
            walker lacksKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 201.2, 701.23a: the search finds only a card of that name, puts it onto the battlefield, then shuffles; CR 613.4c: the two
    // Kinhorns then boost each other and both boost the other Elf
    @Test
    fun kinhornFetchesAnotherKinhornAndTheLordsStack() = scenario {
        alice.battlefield(kinhorn, kinwoodElf, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library(kinwoodElf, kinhorn, "Forest")
        alice.activates(kinhorn)
        resolveAll()
        assertEquals(1, (pending as Decision.ChooseObjects).options.size)
        alice.chooses(kinhorn)
        resolveAll()
        expect {
            alice.library lacks kinhorn
            alice.library.size shouldBe 2
            card(kinhorn, 0).power shouldBe 2
            card(kinhorn, 1).power shouldBe 2
            card(kinhorn, 0).tapped shouldBe true
            card(kinhorn, 1).tapped shouldBe false
            card(kinwoodElf, 0).power shouldBe 3
        }
    }

    // CR 611.3a, 613.4c, 105.2c (an artifact creature is colorless): each boosts the other; the opponent's blue creature doesn't count
    @Test
    fun sentinelAndNoviceBoostEachOther() = scenario {
        alice.battlefield(sentinel, novice)
        bob.battlefield(errantWisp)
        expect {
            sentinel.power shouldBe 5
            novice.power shouldBe 2
            novice.toughness shouldBe 2
        }
        move(novice, Zone.Graveyard)
        expect { sentinel.power shouldBe 3 }
    }

    // CR 109.5: only a blue creature or an artifact you control turns either bonus on
    @Test
    fun theOpponentsArtifactAndBlueCreatureDontCount() = scenario {
        alice.battlefield(sentinel)
        bob.battlefield(novice, kettle)
        expect {
            sentinel.power shouldBe 3
            novice.power shouldBe 2
        }
    }

    // CR 613.4c (other Goblins), 118.3 + 602.2 (the sacrifice is a cost), 701.8a
    @Test
    fun scrapbossSacrificesAnotherGoblinToDestroyAnArtifact() = scenario {
        alice.battlefield(scrapboss, grunt, bauble)
        bob.battlefield(kettle)
        expect {
            grunt.power shouldBe 3
            grunt.toughness shouldBe 2
            scrapboss.power shouldBe 3
        }
        alice.activates(scrapboss, target = kettle, choosing = listOf(grunt))
        resolveAll()
        expect {
            alice.graveyard has grunt
            bob.graveyard has kettle
            alice.battlefield has bauble
        }
    }

    // CR 113.7a, 602.2: the Scrapboss is a Goblin and may sacrifice itself; the ability still resolves without its source
    @Test
    fun scrapbossMaySacrificeItself() = scenario {
        alice.battlefield(scrapboss)
        bob.battlefield(kettle)
        alice.activates(scrapboss, target = kettle, choosing = listOf(scrapboss))
        resolveAll()
        expect {
            alice.graveyard has scrapboss
            bob.graveyard has kettle
        }
    }

    // CR 613.4c: other Spirits you control, not the Wraith itself and not the opponent's Spirit
    @Test
    fun wraithBoostsOnlyYourOtherSpirits() = scenario {
        alice.battlefield(wraith, errantWisp)
        bob.battlefield(shade)
        expect {
            errantWisp.power shouldBe 2
            errantWisp.toughness shouldBe 2
            wraith.power shouldBe 1
            wraith.toughness shouldBe 3
            wraith hasKeyword Keyword.Flying.kind
            shade.power shouldBe 1
        }
    }

    // CR 611.2c: the Knights you control as the ability resolves gain double strike, the Banneret included; a Knight that enters later,
    // a non-Knight and the opponent's Knight don't; CR 613.4c: other Knights get +1/+1
    @Test
    fun banneretGivesDoubleStrikeToTheKnightsThereAsItResolves() = scenario {
        alice.battlefield(banneret, squire, footman, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(secondSquire)
        bob.battlefield(squire)
        alice.activates(banneret)
        resolveAll()
        alice.casts(secondSquire)
        resolveAll()
        expect {
            banneret hasKeyword Keyword.DoubleStrike.kind
            card(squire, 0) hasKeyword Keyword.DoubleStrike.kind
            card(squire, 0).power shouldBe 3
            card(squire, 1) lacksKeyword Keyword.DoubleStrike.kind
            card(squire, 1).power shouldBe 2
            footman lacksKeyword Keyword.DoubleStrike.kind
            secondSquire lacksKeyword Keyword.DoubleStrike.kind
            secondSquire.power shouldBe 2
            banneret.power shouldBe 3
        }
    }
}
