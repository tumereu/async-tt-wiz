package arcanum.engine.sets.khm

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * KHM chunk 09: choices, copies and damage the engine hadn't played: copies of chosen tokens with different names, mana of one colour and of
 * another, an untargeted distribution of counters, removing all counters to exile by mana value, a token copy entering with an extra counter,
 * casting one of the top cards free with the rest to the bottom, damage to a creature chosen at random as it dies, every creature type in every
 * zone, a difference in lands, and exiling the greatest-power creature of a target opponent.
 */
class KhmChunk09ChoicesCopiesDamageScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Khm09 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm09 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val brute = Cards.invent("Khm09 Plain Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wisp = Cards.invent("Khm09 Blue Wisp", "{U}", "Creature — Spirit", "", "1/1")
    private val titan = Cards.invent("Khm09 Plain Titan", "{4}{G}", "Creature — Giant", "", "5/5")
    private val doom = Cards.invent("Khm09 Doom", "{B}", "Instant", "Destroy target creature.")
    private val rimeGlade = Cards.invent("Khm09 Rime Glade", null, "Snow Land", "{T}: Add {G}.")
    private val warriors = Cards.invent("Khm09 Muster Call", "{0}", "Sorcery", "Create two 1/1 white Human Warrior creature tokens.")
    private val treasureCall = Cards.invent("Khm09 Treasure Call", "{0}", "Sorcery", "Create a Treasure token.")
    private val wurm = Cards.invent("Khm09 Tidegrove Wurm", "{G}{G}{U}{U}", "Creature — Wurm", "", "4/4")
    private val bretagard = Cards.invent("Mustering at Hrimgard", "{1}{G}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Create a 1/1 white Human Warrior creature token.
        II — Create a 1/1 green Elf Warrior creature token.
        III — Choose any number of artifact tokens and/or creature tokens you control with different names. For each of them, create a token that's a copy of it.
    """)
    private val omenpaths = Cards.invent("Unsealing the Waygates", "{2}{R}", "Instant", """
        Choose one —
        • Add two mana of any one color and two mana of any other color. Spend this mana only to cast creature or enchantment spells.
        • Creatures you control get +1/+0 until end of turn.
    """)
    private val blessing = Cards.invent("Gift of Deep Rime", "{3}{G}", "Snow Sorcery",
        "Distribute X +1/+1 counters among any number of creatures you control, where X is the amount of {S} spent to cast this spell. Then draw a card for each creature you control with power 4 or greater.")
    private val sarulf = Cards.invent("Hvarna, Realm Gnawer", "{1}{B}{G}", "Legendary Creature — Wolf", """
        Whenever a permanent an opponent controls is put into a graveyard from the battlefield, put a +1/+1 counter on Hvarna.
        At the beginning of your upkeep, if Hvarna has one or more +1/+1 counters on it, you may remove all of them. If you do, exile each other nonland permanent with mana value less than or equal to the number of counters removed this way.
    """, "3/3")
    private val mirrorlake = Cards.invent("Glimmerfjord Mere", null, "Land", """
        This land enters tapped.
        {T}: Add {U}.
        {2}{G}{G}{U}, {T}, Sacrifice this land: Create a token that's a copy of target creature you control, except it enters with an additional +1/+1 counter on it. Activate only as a sorcery.
    """)
    private val svella = Cards.invent("Brynhild, Ice Carver", "{1}{R}{G}", "Legendary Snow Creature — Troll Warrior", """
        {3}, {T}: Create a colorless snow artifact token named Rime Obelisk with "{T}: Add one mana of any color."
        {6}{R}{G}, {T}: Look at the top four cards of your library. You may cast a spell from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
    """, "2/4")
    private val cinderheart = Cards.invent("Emberheart Colossus", "{5}{R}{R}", "Creature — Giant Berserker", """
        Trample
        When this creature dies, it deals 7 damage to a creature an opponent controls chosen at random.
    """, "7/6")
    private val nexus = Cards.invent("Facewood Nexus", "{4}", "Artifact", """
        Creatures you control are every creature type. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
        {3}, {T}: Create a 2/2 blue Shapeshifter creature token with changeling. (It is every creature type.)
    """)
    private val trolls = Cards.invent("Rousing the Stonekin", "{4}{R}{G}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Destroy target land.
        II — Put target land card from a graveyard onto the battlefield under your control.
        III — Choose target opponent. If they control fewer lands than you, create a number of 4/4 green Troll Warrior creature tokens with trample equal to the difference.
    """)
    private val impostor = Cards.invent("Downfall of the Usurper", "{1}{G}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — Put a +1/+1 counter on up to one target creature.
        III — Exile a creature with the greatest power among creatures target opponent controls.
    """)

    // CR 714.2b, 201.2: the chosen tokens must have different names; CR 707.2: one copy of each
    @Test
    fun copiesEachChosenTokenWithADifferentName() = scenario {
        alice.battlefield(bretagard, counters = listOf(CounterKind.Lore to 2))
        alice.hand(warriors, treasureCall)
        libraries()
        alice.casts(warriors)
        allPass()
        alice.casts(treasureCall)
        allPass()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        while (pending !is Decision.ChooseObjects) resolve()
        val humans = tokens("Human Warrior Token")
        assertFails { answer(Answer.Objects(humans)) }
        playOut("Human Warrior Token", "Treasure Token")
        assertEquals(3, tokens("Human Warrior Token").size)
        assertEquals(2, tokens("Treasure Token").size)
    }

    // CR 105.1, 106.1: two mana of one colour and two of another, the second colour not the first; CR 106.6: spent on a creature spell
    @Test
    fun addsTwoOfOneColorAndTwoOfAnother() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(omenpaths, wurm)
        alice.casts(omenpaths, modes = listOf(0))
        allPass()
        answer(Answer.ColorChoice(Color.Green))
        val second = decision<Decision.ChooseColor>()
        assertTrue(Color.Green !in second.among, "the other colour isn't green: ${second.among}")
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(mapOf<Color?, Int>(Color.Green to 2, Color.Blue to 2), alice.pool.groupingBy { it.color }.eachCount())
        alice.casts(wurm)
        playOut()
        expect { wurm.zone shouldBe Zone.Battlefield }
    }

    // CR 608.2d: the creatures chosen and the counters divided as it resolves; CR 107.4h, 106.3: three {S} spent
    @Test
    fun distributesOneCounterPerSnowManaThenDraws() = scenario {
        alice.battlefield(rimeGlade, rimeGlade, rimeGlade, "Forest", bear, ogre)
        alice.hand(blessing)
        alice.library("Island", "Island")
        alice.casts(blessing, paying = listOf(rimeGlade, "$rimeGlade#1", "$rimeGlade#2", "Forest"))
        allPass()
        answer(Answer.Objects(listOf(card(bear), card(ogre))))
        assertEquals(3, decision<Decision.Divide>().amount)
        answer(Answer.Division(listOf(
            arcanum.engine.decision.Share(arcanum.engine.state.TargetRef.Object(card(bear)), 1),
            arcanum.engine.decision.Share(arcanum.engine.state.TargetRef.Object(card(ogre)), 2))))
        playOut()
        expect {
            bear.counters(p1p1) shouldBe 1
            ogre.counters(p1p1) shouldBe 2
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.4, 608.2c: all its +1/+1 counters removed; each other nonland permanent with mana value at most that many exiled
    @Test
    fun removesAllCountersToExileByManaValue() = scenario {
        alice.battlefield(sarulf, counters = listOf(p1p1 to 2))
        alice.battlefield(bear, ogre, "Forest")
        bob.battlefield(wisp, "Island")
        aliceUpkeep()
        playOut()
        expect {
            sarulf.counters(p1p1) shouldBe 0
            sarulf.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Exile
            wisp.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Battlefield
            "Forest".zone shouldBe Zone.Battlefield
            "Island".zone shouldBe Zone.Battlefield
        }
    }

    // CR 707.9b, 614.1c: the token copy enters with the additional counter, the original keeps none
    @Test
    fun tokenCopyEntersWithAnAdditionalCounter() = scenario {
        alice.battlefield(mirrorlake, "Forest", "Forest", "Island", "Plains", "Plains", bear)
        alice.activates(mirrorlake, ability = 1, target = bear)
        playOut()
        val bears = state.battlefield.filter { id -> state.obj(id)?.let { nameOf(it) } == bear }
        assertEquals(2, bears.size)
        val tokenBear = bears.single { state.obj(it)!!.token }
        expect {
            arcanum.engine.scenario.CardRef(tokenBear, "token").counters(p1p1) shouldBe 1
            mirrorlake.zone shouldBe Zone.Graveyard
        }
    }

    // CR 111.4, 205.4a: the token is a snow artifact
    @Test
    fun createsASnowArtifactToken() = scenario {
        alice.battlefield(svella, "Mountain", "Mountain", "Mountain")
        alice.activates(svella, ability = 0)
        playOut()
        val token = tokens("Rime Obelisk").single()
        expect { assertTrue(Supertype.Snow in arcanum.engine.scenario.CardRef(token, "obelisk").view.characteristics!!.supertypes) }
    }

    // CR 608.2g: a spell from among the top four cast free as it resolves (a land can't be, CR 305.9); the rest to the bottom
    @Test
    fun castsOneOfTheTopCardsFreeAndPutsTheRestOnTheBottom() = scenario {
        alice.battlefield(svella, "Mountain", "Mountain", "Mountain", "Mountain", "Forest", "Forest", "Forest", "Forest")
        alice.library(bear, "Island", "Island", "Island", "Plains")
        alice.activates(svella, ability = 1)
        resolve()
        val offered = decision<Decision.ChooseObjects>().options
        assertEquals(listOf(card(bear)), offered, "only the creature card can be cast")
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            alice.library.names.first() shouldBe "Plains"
            alice.library.size shouldBe 4
        }
    }

    // CR 608.2d: as it dies, a creature an opponent controls chosen at random (any opponent's, three players) is dealt 7 damage by it
    @Test
    fun diesAndDealsSevenToACreatureChosenAtRandom() = scenario(players = 3) {
        alice.battlefield(cinderheart, "Swamp")
        alice.hand(doom)
        bob.battlefield(bear)
        carol.battlefield(titan)
        random({ _ -> Answer.RandomObjects(listOf(card(titan))) })
        alice.casts(doom, target = cinderheart)
        allPass()
        playOut()
        expect {
            cinderheart.zone shouldBe Zone.Graveyard
            titan.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 205.3m, 613.1d: your creatures, on the battlefield and in your hand, are every creature type; an opponent's aren't
    @Test
    fun creaturesYouOwnAreEveryCreatureTypeEverywhere() = scenario {
        alice.battlefield(nexus, bear)
        alice.hand(wisp)
        bob.battlefield(ogre)
        expect {
            assertTrue(bear.view.characteristics!!.hasSubtype(Subtype("Elf")), "the Bear is an Elf")
            assertTrue(wisp.view.characteristics!!.hasSubtype(Subtype("Elf")), "the Spirit card in hand is an Elf")
            assertTrue(!ogre.view.characteristics!!.hasSubtype(Subtype("Elf")), "Bob's Ogre isn't an Elf")
        }
    }

    // CR 608.2h: as many Troll Warriors as the difference between your lands and the target opponent's
    @Test
    fun createsTrollsForTheDifferenceInLands() = scenario {
        alice.battlefield("Forest", "Forest", "Mountain", "Mountain")
        bob.battlefield("Island")
        loreChapter(trolls, 3)
        playOut("bob")
        assertEquals(3, tokens("Troll Warrior Token").size)
    }

    // CR 608.2d: you choose among the target opponent's creatures tied for the greatest power; another opponent's bigger one stays
    @Test
    fun exilesTheChosenGreatestPowerCreatureOfTheTargetOpponent() = scenario(players = 3) {
        bob.battlefield(bear, ogre, brute)
        carol.battlefield(titan)
        carol.library("Island", "Island")
        loreChapter(impostor, 3)
        playOut("bob", brute)
        expect {
            brute.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
            titan.zone shouldBe Zone.Battlefield
        }
    }
}
