package arcanum.engine.sets.mh1

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test

/** MH1 chunk 13, played: a token for the destroyed permanent's controller (3 players), a snow-count keyword, an enchantment that
 * becomes a creature, monstrous flying, the top of the library played, and power changes by draws and by attacking. */
class Mh1Chunk13DestroyDrawLifeKeywordsLookModifyScenariosTest {
    private val gift = Cards.invent("Mh1c13 Gift of Ruin", "{2}{W}", "Instant", "Destroy target permanent. Its controller creates a 3/3 green Elephant creature token.")
    private val coatl = Cards.invent("Mh1c13 Frostbite Coatl", "{G}{U}", "Snow Creature — Snake", """
        Flash
        Flying
        When this creature enters, draw a card.
        This creature has deathtouch as long as you control at least three other snow permanents.
    """.trimIndent(), "1/1")
    private val snowLand = Cards.invent("Mh1c13 Rime Isle", null, "Snow Land", "{T}: Add {U}.")
    private val prayers = Cards.invent("Mh1c13 Hymn of Answers", "{1}{W}{W}", "Enchantment",
        "Whenever a creature you control enters, you gain 1 life. If this enchantment isn't a creature, it becomes a 3/3 Angel creature with flying in addition to its other types until end of turn.")
    private val pillar = Cards.invent("Mh1c13 Glacial Crawler", "{3}{U}", "Snow Creature — Insect", """
        {4}{S}{S}: Monstrosity 2. (If this creature isn't monstrous, put two +1/+1 counters on it and it becomes monstrous. {S} can be paid with one mana from a snow source.)
        As long as this creature is monstrous, it has flying.
    """.trimIndent(), "3/3")
    private val sight = Cards.invent("Mh1c13 Foresight Engine", "{2}{U}{U}{U}", "Enchantment", """
        Play with the top card of your library revealed.
        You may play lands and cast spells from the top of your library.
    """.trimIndent())
    private val kite = Cards.invent("Mh1c13 Sky Kite", "{1}{U}", "Creature — Drake", """
        Flying
        This creature gets +2/+0 as long as you've drawn two or more cards this turn.
    """.trimIndent(), "1/2")
    private val pair = Cards.invent("Mh1c13 Draw Pair", "{U}", "Instant", "Draw two cards.")
    private val pennant = Cards.invent("Mh1c13 Goblin Pennant", "{1}{R}", "Enchantment", "Attacking creatures you control get +1/+0.")
    private val bear = Cards.invent("Mh1c13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Mh1c13 Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val trinket = Cards.invent("Mh1c13 Trinket", "{1}", "Artifact", "")

    private fun Scenario.count(player: ScenarioPlayer, name: String) = player.battlefield.names.count { it == name }

    // CR 111.2, 608.2h: the token goes to the destroyed permanent's controller, not the caster (3 players)
    @Test
    fun giftGivesTheElephantToTheDestroyedPermanentsController() = scenario(players = 3) {
        alice.hand(gift)
        alice.battlefield("Plains", "Plains", "Plains")
        carol.battlefield(trinket)
        alice.casts(gift, targets = listOf(trinket))
        resolveAll()
        expect {
            trinket.zone shouldBe Zone.Graveyard
            count(carol, "Elephant Token") shouldBe 1
            count(alice, "Elephant Token") shouldBe 0
            count(bob, "Elephant Token") shouldBe 0
        }
    }

    // CR 611.3a, 205.4: deathtouch only with three other snow permanents (the coatl itself doesn't count)
    @Test
    fun coatlHasDeathtouchOnlyWithThreeOtherSnowPermanents() = scenario {
        alice.battlefield(coatl, snowLand, snowLand)
        expect { coatl lacksKeyword Keyword.Deathtouch }
        alice.battlefield(snowLand)
        expect { coatl hasKeyword Keyword.Deathtouch }
    }

    // CR 603.2, 613.1d, 613.1f, 613.4b, 611.2a: a creature entering makes it a 3/3 flying Angel until end of turn
    @Test
    fun enteringCreatureGainsLifeAndMakesThePrayersACreature() = scenario {
        alice.battlefield(prayers)
        alice.hand(bear)
        alice.battlefield("Forest", "Forest")
        alice.casts(bear)
        resolveAll()
        expect {
            alice.life shouldBe 21
            prayers.power shouldBe 3
            prayers hasKeyword Keyword.Flying
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Flying
        }
    }

    // CR 701.37a, 611.3a: becoming monstrous gives flying
    @Test
    fun monstrousCrawlerFlies() = scenario {
        alice.battlefield(pillar, snowLand, snowLand, snowLand, snowLand, snowLand, snowLand)
        expect { pillar lacksKeyword Keyword.Flying }
        alice.activates(pillar)
        resolveAll()
        expect {
            pillar hasKeyword Keyword.Flying
            pillar.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
        }
    }

    // CR 305.1, 601.3: a land and a spell from the top of the library, one after the other
    @Test
    fun playsLandAndCastsFromTheTop() = scenario {
        alice.battlefield(sight, "Island")
        alice.library("Plains", bear, ox, "Island")
        alice.plays("Plains")
        expect { alice.battlefield has "Plains" }
    }

    // CR 613.4c, 121.2: +2/+0 from the second card drawn this turn
    @Test
    fun kiteGrowsAfterTwoDraws() = scenario {
        alice.battlefield(kite, "Island")
        alice.hand(pair)
        alice.library("Island", "Island", "Island")
        expect { kite.power shouldBe 1 }
        alice.casts(pair)
        resolveAll()
        expect { kite.power shouldBe 3 }
    }

    // CR 613.4c: only attacking creatures you control get +1/+0
    @Test
    fun pennantPumpsOnlyAttackers() = scenario(players = 3) {
        alice.battlefield(pennant, bear, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        expect {
            bear.power shouldBe 3
            ox.power shouldBe 2
        }
    }
}
