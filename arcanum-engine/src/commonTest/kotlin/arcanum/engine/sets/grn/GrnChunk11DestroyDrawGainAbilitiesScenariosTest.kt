package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** GRN chunk 11, played: a destroyed permanent's controller searching for a basic land (3 players); a destroy of legendary
 * permanents of three types only; a mass destroy by toughness after a pump; life equal to a destroyed creature's toughness as it
 * last existed; an optional payment on life gain; an enters draw and each opponent's discard, then a return on surveil (3
 * players); a reflexive damage only after a nonland discard; a copy of a spell with mana value X; a tapped source sacrificed for
 * its own cost; a planeswalker's divided damage and its ultimate (3 players). The cards are invented, with the real cards'
 * oracle text. */
class GrnChunk11DestroyDrawGainAbilitiesScenariosTest {
    private val trophy = Cards.invent("Trophy of the Hunt Test", "{B}{G}", "Instant",
        "Destroy target permanent an opponent controls. Its controller may search their library for a basic land card, put it onto the battlefield, then shuffle.")
    private val writCollector = Cards.invent("Writ Collector", "{1}{W}", "Creature — Human Soldier", """
        Vigilance
        {T}, Sacrifice this creature: Destroy target legendary permanent that's an artifact, creature, or enchantment.
    """, "2/2")
    private val sweep = Cards.invent("Districtwide Sweep", "{1}{W}{W}", "Sorcery", "Destroy all creatures with toughness 4 or greater.")
    private val gaze = Cards.invent("Petrifying Gaze", "{4}{B}{G}", "Sorcery",
        "Destroy target creature. You gain life equal to its toughness. You may search your library and/or graveyard for a card named Vaszra, Stone Matron, reveal it, and put it into your hand. If you search your library this way, shuffle.")
    private val vaszra = Cards.invent("Vaszra, Stone Matron", "{2}{B}{G}", "Legendary Creature — Gorgon Assassin", "", "3/3")
    private val hope = Cards.invent("Hope of Daybreak", "{1}{W}", "Enchantment", """
        Whenever you gain life, you may pay {2}. If you do, draw a card.
        {3}{W}: Create a 1/1 white Soldier creature token with lifelink.
    """)
    private val rumorCampaign = Cards.invent("Rumor Campaign", "{1}{U}{B}", "Enchantment", """
        When this enchantment enters, you draw a card and each opponent discards a card.
        Whenever you surveil, return this enchantment to its owner's hand.
    """)
    private val theorize = Cards.invent("Theorize and Blaze", "{3}{U}{R}", "Instant",
        "Draw two cards. Then you may discard a nonland card. When you do, Theorize and Blaze deals 4 damage to target creature.")
    private val accordGuildmage = Cards.invent("Accord Guildmage", "{U}{R}", "Creature — Human Wizard", """
        {3}{U}, {T}: Draw a card.
        {X}{R}, {T}: Copy target instant or sorcery spell you control with mana value X. You may choose new targets for the copy.
    """, "2/2")
    private val gatebarVine = Cards.invent("Gatebar Vine", "{G}", "Creature — Plant Wall", """
        Defender (This creature can't attack.)
        {2}, {T}, Sacrifice a creature with defender: Draw a card.
    """, "0/3")
    private val rakal = Cards.invent("Rakal, Storm Summoner", "{4}{U}{R}", "Legendary Planeswalker — Ral", """
        [+1]: Draw a card.
        [−2]: Rakal deals 3 damage divided as you choose among one, two, or three targets.
        [−7]: Draw seven cards. Rakal deals 7 damage to each creature your opponents control.
    """, loyalty = "4")

    private val bear = Cards.invent("Grn Eleven Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Grn Eleven Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val wall = Cards.invent("Grn Eleven Wall", "{1}{W}", "Creature — Wall", "Defender", "0/4")
    private val warlord = Cards.invent("Grn Eleven Warlord", "{2}{R}", "Legendary Creature — Human Warrior", "", "3/3")
    private val shrine = Cards.invent("Grn Eleven Shrine", "{1}{W}", "Legendary Enchantment", "")
    private val vale = Cards.invent("Grn Eleven Vale", null, "Legendary Land", "")
    private val idol = Cards.invent("Grn Eleven Idol", "{2}", "Artifact", "")
    private val balm = Cards.invent("Grn Eleven Balm", "{W}", "Instant", "You gain 3 life.")
    private val glimpse = Cards.invent("Grn Eleven Glimpse", "{U}", "Instant", "Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)")
    private val spark = Cards.invent("Grn Eleven Spark", "{1}{R}", "Instant", "Grn Eleven Spark deals 2 damage to any target.")

    // CR 701.8a, 701.23a: the destroyed permanent's controller (carol), not the caster, may search their own library, and the land
    // enters under carol's control; bob is untouched
    @Test
    fun trophyLetsTheDestroyedPermanentsControllerSearch() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest")
        alice.hand(trophy)
        bob.battlefield(bear)
        carol.battlefield(ox)
        carol.library("Plains", "Island")
        alice.casts(trophy, target = ox)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        playOut("Plains")
        expect {
            carol.graveyard has ox
            carol.battlefield has "Plains"
            "Plains".controller shouldBe carol.id
            bob.battlefield has bear
        }
    }

    // CR 205.4a, 115.1: only a legendary artifact, creature or enchantment can be chosen, not a legendary land or a nonlegendary
    // artifact; CR 602.2: the source is sacrificed as the cost
    @Test
    fun writCollectorDestroysOnlyLegendaryArtifactsCreaturesOrEnchantments() = scenario {
        alice.battlefield(writCollector)
        bob.battlefield(warlord, shrine, vale, idol, bear)
        alice.activates(writCollector)
        val options = decision<Decision.Targets>().options
        assertEquals(setOf(target(warlord), target(shrine)), options.toSet())
        answer(Answer.Targets(listOf(target(shrine))))
        resolveAll()
        expect {
            alice.graveyard has writCollector
            bob.graveyard has shrine
            bob.battlefield has warlord
            bob.battlefield has vale
        }
    }

    // CR 701.8a, 613.4c: toughness is judged with effects applied, so a pumped 2/2 at 2/4 dies beside a 2/4 and a 0/4; a 2/2 stays
    @Test
    fun sweepDestroysCreaturesWithToughnessFourOrGreater() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", wall)
        alice.hand(sweep)
        bob.battlefield(ox, bear, warlord)
        effect(bob, Mechanic.ModifyPowerToughness(Value.Fixed(0), Value.Fixed(2)), on = listOf(bear))
        alice.casts(sweep)
        resolveAll()
        expect {
            alice.graveyard has wall
            bob.graveyard has ox
            bob.graveyard has bear
            bob.battlefield has warlord
        }
    }

    // CR 608.2h: "its toughness" after the destroy is the creature's as it last existed (3: a +1/+1 counter on a 2/2); CR 701.23a:
    // the named card is found in the graveyard
    @Test
    fun gazeGainsTheDestroyedCreaturesLastToughnessAndFindsTheNamedCard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Forest", "Forest")
        alice.hand(gaze)
        alice.graveyard(vaszra)
        alice.library("Plains")
        bob.battlefield(bear, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.casts(gaze, target = bear)
        resolveAll()
        playOut(vaszra, options = listOf("graveyard"))
        expect {
            bob.graveyard has bear
            alice.life shouldBe 23
            alice.hand has vaszra
        }
    }

    // CR 119.9, 603.2: gaining life triggers it; the payment of {2} is optional (CR 118.1) and the card is drawn only when paid
    @Test
    fun hopeDrawsWhenTheTwoIsPaid() = scenario {
        alice.battlefield(hope, "Plains", "Plains", "Plains")
        alice.hand(balm)
        alice.library("Island", "Island")
        alice.casts(balm)
        resolveAll()
        playOut()
        expect {
            alice.life shouldBe 23
            alice.hand has "Island"
        }
    }

    // CR 603.5: the payment declined, nothing is drawn
    @Test
    fun hopeDrawsNothingWhenDeclined() = scenario {
        alice.battlefield(hope, "Plains", "Plains", "Plains")
        alice.hand(balm)
        alice.library("Island", "Island")
        alice.casts(balm)
        resolveAll()
        playOut(may = false)
        expect {
            alice.life shouldBe 23
            alice.hand lacks "Island"
        }
    }

    // CR 603.6a: you draw and each opponent (bob and carol) discards; CR 701.25a, 603.2: surveilling returns it to hand
    @Test
    fun rumorCampaignDrawsMakesEachOpponentDiscardAndReturnsOnSurveil() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Swamp", "Island")
        alice.hand(rumorCampaign, glimpse)
        alice.library("Plains", "Plains", "Plains")
        bob.hand(bear)
        carol.hand(ox)
        alice.casts(rumorCampaign)
        resolveAll()
        playOut()
        expect {
            alice.battlefield has rumorCampaign
            alice.hand has "Plains"
            bob.graveyard has bear
            carol.graveyard has ox
        }
        alice.casts(glimpse)
        resolveAll()
        chooseNone()
        playOut()
        expect { alice.hand has rumorCampaign }
    }

    // CR 603.12: discarding a nonland card makes the reflexive trigger, and it deals 4 damage to the target creature
    @Test
    fun theorizeDealsFourAfterANonlandDiscard() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", "Mountain")
        alice.hand(theorize, bear)
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield(ox)
        alice.casts(theorize)
        resolveAll()
        playOut(bear, ox)
        expect {
            alice.graveyard has bear
            bob.graveyard has ox
            alice.hand has "Plains"
        }
    }

    // CR 603.12: with only lands in hand nothing nonland can be discarded, so there is no reflexive trigger
    @Test
    fun theorizeDealsNothingWithoutANonlandCard() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", "Mountain")
        alice.hand(theorize, "Forest")
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield(ox)
        alice.casts(theorize)
        resolveAll()
        playOut(ox)
        expect {
            alice.hand has "Forest"
            bob.battlefield has ox
        }
    }

    // CR 107.3a, 601.2b: X announced as 2 matches the instant's mana value; CR 707.10: the copy keeps its target
    @Test
    fun accordGuildmageCopiesASpellWithManaValueX() = scenario {
        alice.battlefield(accordGuildmage, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = "bob")
        alice.activates(accordGuildmage, ability = 1, x = 2, target = spark)
        resolveAll()
        playOut(may = false)
        resolveAll()
        expect { bob.life shouldBe 16 }
    }

    // CR 115.1, 202.3: with X announced as 1 the mana value 2 spell is no legal target
    @Test
    fun accordGuildmageCantCopyASpellOfAnotherManaValue() = scenario {
        alice.battlefield(accordGuildmage, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = "bob")
        assertFails { alice.activates(accordGuildmage, ability = 1, x = 1, target = spark) }
    }

    // CR 602.2, 601.2h: the vine taps and sacrifices itself (it has defender); another creature with defender can be sacrificed
    // instead, a creature without defender can't
    @Test
    fun gatebarVineSacrificesItselfForItsOwnCost() = scenario {
        alice.battlefield(gatebarVine, bear, "Forest", "Forest")
        alice.library("Plains")
        alice.activates(gatebarVine)
        resolveAll()
        expect {
            alice.graveyard has gatebarVine
            alice.battlefield has bear
            alice.hand has "Plains"
        }
    }

    @Test
    fun gatebarVineSacrificesAnotherCreatureWithDefender() = scenario {
        alice.battlefield(gatebarVine, wall, bear, "Forest", "Forest")
        alice.library("Plains")
        alice.activates(gatebarVine, choosing = listOf(wall))
        resolveAll()
        expect {
            alice.graveyard has wall
            alice.battlefield has gatebarVine
            alice.battlefield has bear
            alice.hand has "Plains"
        }
    }

    // CR 601.2d, 606.3: the -2 divides 3 damage between bob's creature and carol as it is activated (3 players)
    @Test
    fun rakalDividesThreeDamage() = scenario(players = 3) {
        alice.battlefield(rakal, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(bear)
        alice.activates(rakal, ability = 1, targets = listOf(bear, "carol"))
        if (pending is Decision.Divide) answer(Answer.Division(listOf(Share(target(bear), 2), Share(target("carol"), 1))))
        resolveAll()
        expect {
            bob.graveyard has bear
            carol.life shouldBe 19
            bob.life shouldBe 20
            rakal.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 120.3: the -7 draws seven and deals 7 to each creature bob and carol control, not alice's
    @Test
    fun rakalUltimateHitsEveryOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(rakal, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(ox)
        alice.library("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear)
        carol.battlefield(warlord)
        alice.activates(rakal, ability = 2)
        resolveAll()
        expect {
            alice.hand.size shouldBe 7
            bob.graveyard has bear
            carol.graveyard has warlord
            alice.battlefield has ox
        }
    }
}
