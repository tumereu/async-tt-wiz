package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 7b of THB: the Interventions' X modes (exactly X targets, up to twice X targets, twice X life and damage, a counter unless its
 * controller pays twice {X}), a number chosen at random giving protection from every other mana value, a toughness equal to devotion, and a
 * planeswalker whose abilities make the returned permanent's owner exile a card and cast opponents' face-up exiled cards for free. */
class ThbChunk07bInterventionsScenariosTest {
    private val umbral = Cards.invent("Thb Umbral Intercession", "{X}{B}", "Instant", """
        Choose one —
        • Target creature gets -X/-X until end of turn. You gain X life.
        • Exile up to twice X target cards from graveyards.
    """.trimIndent())
    private val dawnward = Cards.invent("Thb Dawnward Intercession", "{X}{W}{W}", "Instant", """
        Choose one —
        • Destroy X target artifacts and/or enchantments.
        • Target player gains twice X life.
    """.trimIndent())
    private val wildgrove = Cards.invent("Thb Wildgrove Intercession", "{X}{G}{G}", "Sorcery", """
        Choose one —
        • Search your library for up to X land cards, reveal them, put them into your hand, then shuffle.
        • Thb Wildgrove Intercession deals twice X damage to each creature with flying.
    """.trimIndent())
    private val tidewise = Cards.invent("Thb Tidewise Intercession", "{X}{U}{U}", "Instant", """
        Choose one —
        • Look at the top X cards of your library. Put up to two of them into your hand and the rest on the bottom of your library in a random order.
        • Counter target spell unless its controller pays twice {X}.
    """.trimIndent())
    private val tarkos = Cards.invent("Thb Tarkos the Unbroken", "{R}{R}{W}{W}", "Legendary Creature — Human Warrior", """
        Thb Tarkos the Unbroken attacks each combat if able.
        As Thb Tarkos the Unbroken enters, choose 2, 3, or 4 at random.
        Thb Tarkos the Unbroken has protection from each mana value other than the chosen number.
    """.trimIndent(), "6/1")
    private val pelion = Cards.invent("Thb Pelion, Sunward Demigod", "{W}{W}", "Legendary Enchantment Creature — Demigod", """
        Thb Pelion's toughness is equal to your devotion to white.
        Whenever another creature you control enters or dies, you gain 1 life.
    """.trimIndent(), "2/*")
    private val lyssa = Cards.invent("Thb Lyssa, Dreamwoven Muse", "{3}{U}{B}", "Legendary Planeswalker — Lyssa", """
        [+1]: Create a 2/3 blue and black Nightmare creature token with "Whenever this token attacks or blocks, each opponent exiles the top two cards of their library."
        [−3]: Return target nonland permanent to its owner's hand, then that player exiles a card from their hand.
        [−7]: You may cast up to three spells from among face-up cards your opponents own from exile without paying their mana costs.
    """.trimIndent(), loyalty = "5")

    private val relic = Cards.invent("Thb Chunk07b Relic", "{1}", "Artifact", "")
    private val ward = Cards.invent("Thb Chunk07b Ward", "{1}{W}", "Enchantment", "")
    private val bear = Cards.invent("Thb Chunk07b Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val squire = Cards.invent("Thb Chunk07b Squire", "{1}{W}", "Creature — Human Soldier", "", "1/1")
    private val roc = Cards.invent("Thb Chunk07b Roc", "{3}{W}", "Creature — Bird", "Flying", "3/4")
    private val drake = Cards.invent("Thb Chunk07b Drake", "{3}{U}", "Creature — Drake", "Flying", "3/5")
    private val ogre = Cards.invent("Thb Chunk07b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val insight = Cards.invent("Thb Chunk07b Insight", "{2}{U}", "Sorcery", "Draw a card.")
    private val spark = Cards.invent("Thb Chunk07b Spark", "{R}", "Instant", "Thb Chunk07b Spark deals 2 damage to target creature.")
    private val flare = Cards.invent("Thb Chunk07b Flare", "{1}{R}{R}", "Instant", "Thb Chunk07b Flare deals 2 damage to target creature.")

    // CR 601.2c, 107.3a: with X 2, exactly two targets: an artifact and an enchantment of two different opponents are destroyed (701.8)
    @Test
    fun dawnwardDestroysExactlyXTargets() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(dawnward)
        bob.battlefield(relic)
        carol.battlefield(ward, relic)
        alice.casts(dawnward, targets = listOf(relic, ward), x = 2, modes = listOf(0))
        playOut()
        expect {
            bob.graveyard has relic
            carol.graveyard has ward
            carol.battlefield has relic
        }
    }

    // CR 601.2c: X 2 needs two targets; one target isn't a legal choice
    @Test
    fun dawnwardNeedsXTargets() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(dawnward)
        bob.battlefield(relic)
        assertFailsWith<Throwable> { alice.casts(dawnward, targets = listOf(relic), x = 2, modes = listOf(0)) }
    }

    // CR 119.3, 107.3a: the target player gains twice X life
    @Test
    fun dawnwardGivesTwiceXLife() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(dawnward)
        alice.casts(dawnward, target = "carol", x = 3, modes = listOf(1))
        playOut()
        expect {
            carol.life shouldBe 26
            alice.life shouldBe 20
        }
    }

    // CR 115.1, 601.2c: with X 2, up to four target cards from any graveyards are exiled
    @Test
    fun umbralExilesUpToTwiceXCardsFromGraveyards() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(umbral)
        bob.graveyard(bear, ogre)
        carol.graveyard(insight, spark, flare)
        alice.casts(umbral, targets = listOf(bear, ogre, insight, spark), x = 2, modes = listOf(1))
        playOut()
        expect {
            bob.exile has bear
            bob.exile has ogre
            carol.exile has insight
            carol.exile has spark
            carol.graveyard has flare
        }
    }

    // CR 120.3, 107.3a: twice X (4) damage to each creature with flying, any controller's; a creature without flying is dealt none
    @Test
    fun wildgroveDealsTwiceXToEachFlyer() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(wildgrove)
        alice.battlefield(bear)
        bob.battlefield(roc)
        carol.battlefield(drake)
        alice.casts(wildgrove, x = 2, modes = listOf(1))
        playOut()
        expect {
            bob.graveyard has roc
            carol.battlefield has drake
            alice.battlefield has bear
        }
    }

    // CR 118.12, 107.3a: X 1: the spell's controller may pay twice X ({2}) and does, so the spell isn't countered
    @Test
    fun tidewiseCounterIsPaidOffWithTwiceX() = scenario {
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(bear)
        alice.battlefield("Island", "Island", "Island")
        alice.hand(tidewise)
        turn(active = bob)
        bob.casts(bear)
        bob.passes()
        alice.casts(tidewise, target = bear, x = 1, modes = listOf(1))
        playOut(may = true)
        expect {
            bob.battlefield has bear
            alice.graveyard has tidewise
        }
    }

    // CR 118.12, 107.3a: X 2: twice X is {4}, more than the two lands left, so the spell is countered
    @Test
    fun tidewiseCountersWhenTwiceXCantBePaid() = scenario {
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(bear)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tidewise)
        turn(active = bob)
        bob.casts(bear)
        bob.passes()
        alice.casts(tidewise, target = bear, x = 2, modes = listOf(1))
        playOut(may = true)
        expect { bob.graveyard has bear }
    }

    // CR 614.12, 607.2d: the number chosen at random (3) as it enters; 702.16b: a spell of mana value 1 can't target it, one of mana value 3 can
    @Test
    fun tarkosHasProtectionFromEveryOtherManaValue() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains", "Mountain", "Mountain", "Mountain")
        alice.hand(tarkos, spark, flare)
        random(Answer.DieRolls(listOf(2))) // the second of 2, 3, 4: 3
        alice.casts(tarkos)
        playOut()
        expect { alice.battlefield has tarkos }
        assertFailsWith<Throwable> { alice.casts(spark, target = tarkos) }
        alice.casts(flare, target = tarkos)
        playOut()
        expect { alice.graveyard has tarkos }
    }

    // CR 604.3, 700.5: its toughness counts the white symbols among its controller's permanents ({W}{W} and a {1}{W} creature: 3), not an
    // opponent's
    @Test
    fun pelionToughnessIsDevotionToWhite() = scenario {
        alice.battlefield(pelion, squire)
        bob.battlefield(squire, squire)
        expect {
            pelion.power shouldBe 2
            pelion.toughness shouldBe 3
        }
    }

    // CR 608.2c: the returned permanent's owner (not its controller, not the activating player) chooses a card from their hand and exiles it
    @Test
    fun lyssaMinusThreeMakesTheOwnerExileACard() = scenario(players = 3) {
        alice.battlefield(lyssa, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(bear)
        bob.hand(ogre)
        carol.hand(spark)
        alice.activates(lyssa, ability = 1, target = bear)
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        playOut(ogre)
        expect {
            bob.hand has bear
            bob.exile has ogre
            carol.hand has spark
            lyssa.loyalty shouldBe 2
        }
    }

    // CR 608.2g, 118.9: up to three spells from among cards opponents own in exile, cast free as it resolves; its controller's own exiled card
    // and a land (CR 305.9) aren't among them
    @Test
    fun lyssaMinusSevenCastsOpponentsExiledCardsFree() = scenario(players = 3) {
        alice.battlefield(lyssa, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Island", "Island")
        alice.exile(ogre)
        bob.exile(insight, "Forest")
        carol.exile(bear)
        alice.activates(lyssa, ability = 2)
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(insight, owner = bob, zone = Zone.Exile), card(bear, owner = carol, zone = Zone.Exile)), choice.options.toSet())
        playOut(insight, bear)
        expect {
            alice.battlefield has bear
            bear.controller shouldBe alice.id
            bob.graveyard has insight
            alice.hand.size shouldBe 1
            alice.exile has ogre
        }
    }
}
