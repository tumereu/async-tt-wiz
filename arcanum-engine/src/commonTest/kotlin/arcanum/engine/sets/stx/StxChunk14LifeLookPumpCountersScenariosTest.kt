package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * STX chunk 14: life gain with a draw as a creature enters, an Inkling for the first nontoken creature to die each turn with a +1/+1 for
 * tokens, a conditional bonus for eight lands, counters on every creature that has one, an attack trigger that drains each opponent (three
 * players), and a graveyard-exile cost that takes only the payer's own graveyard. Invented cards with the real cards' oracle text.
 */
class StxChunk14LifeLookPumpCountersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val wurm = Cards.invent("Tome Wurm", "{7}{G}", "Creature — Wurm",
        "Trample\nWhen this creature enters, you gain 3 life and draw a card.\n{2}{G}: Put this card from your graveyard into your library third from the top.", "7/7")
    private val finale = Cards.invent("Grand Curtain Call", "{W/B}{W/B}{W/B}{W/B}", "Enchantment",
        "Creature tokens you control get +1/+1.\nWhenever one or more nontoken creatures you control die, create a 2/1 white and black Inkling creature token with flying. This ability triggers only once each turn.")
    private val colony = Cards.invent("Burrow Colony", "{1}{G}", "Creature — Squirrel",
        "Reach\nThis creature gets +2/+2 as long as you control eight or more lands.", "2/2")
    private val runner = Cards.invent("Gale Sprinter", "{2}{U}", "Creature — Human Wizard",
        "As long as you control eight or more lands, this creature gets +1/+0 and can't be blocked.", "2/3")
    private val coach = Cards.invent("Sparring Mentor", "{3}{W}", "Creature — Human Monk",
        "When this creature enters, put a +1/+1 counter on target creature.\n{4}{W}, {T}: Put a +1/+1 counter on each creature you control with a +1/+1 counter on it.", "2/2")
    private val inkcaster = Cards.invent("Veteran Penman", "{4}{B}", "Creature — Vampire Warlock",
        "When this creature enters, put a +1/+1 counter on target creature.\nWhenever a creature you control with a +1/+1 counter on it attacks, each opponent loses 1 life and you gain 1 life.", "2/2")
    private val shredder = Cards.invent("Page Gnasher", "{2}{R}", "Creature — Wolf",
        "Haste\n{T}, Exile an instant or sorcery card from your graveyard: Put a +1/+1 counter on this creature.", "2/2")
    private val historian = Cards.invent("Quintia, Record Keeper", "{3}{R}{W}", "Legendary Creature — Elephant Cleric",
        "Spirits you control get +1/+0.\nWhenever one or more cards leave your graveyard, create a 3/2 red and white Spirit creature token.", "2/4")
    private val smite = Cards.invent("Plain Smite", "{B}", "Instant", "Destroy target creature.")
    private val bear = Cards.invent("Quiet Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dull Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val bolt = Cards.invent("Spark Bolt", "{R}", "Instant", "Spark Bolt deals 1 damage to any target.")

    // CR 603.6a, 119.1, 121.1: gain 3 life and draw as it enters
    @Test
    fun wurmGainsLifeAndDrawsWhenItEnters() = scenario {
        alice.battlefield(*Array(8) { "Forest" })
        alice.hand(wurm)
        alice.library(bear)
        alice.casts(wurm)
        playOut()
        expect {
            alice.life shouldBe 23
            alice.hand has bear
        }
    }

    // CR 613.4c, 111.1, 603.2h: the Inkling is 3/2 with the +1/+1 for tokens; a second death the same turn makes no second token
    @Test
    fun finaleMakesOneBuffedInklingEachTurn() = scenario {
        alice.battlefield(finale, bear, ox, "Swamp", "Swamp")
        alice.hand(smite, smite)
        alice.casts(smite, target = bear)
        playOut()
        alice.casts(smite, target = ox)
        playOut()
        expect {
            tokens("Inkling Token").size shouldBe 1
            card("Inkling Token").power shouldBe 3
            card("Inkling Token").toughness shouldBe 2
        }
    }

    // CR 700.4: a token dying isn't a nontoken creature dying
    @Test
    fun finaleIgnoresADyingToken() = scenario {
        alice.battlefield(finale, bear, "Swamp", "Swamp")
        alice.hand(smite, smite)
        alice.casts(smite, target = bear)
        playOut()
        alice.casts(smite, target = "Inkling Token")
        playOut()
        expect { tokens("Inkling Token").size shouldBe 0 }
    }

    // CR 604.2, 613.4c: +2/+2 only with eight lands
    @Test
    fun colonyGrowsWithEightLands() = scenario {
        alice.battlefield(colony, *Array(7) { "Forest" })
        expect { colony.power shouldBe 2 }
        alice.battlefield("Forest")
        expect {
            colony.power shouldBe 4
            colony.toughness shouldBe 4
        }
    }

    // CR 604.2, 613.4c, 509.1b: +1/+0 with eight lands
    @Test
    fun runnerGainsPowerWithEightLands() = scenario {
        alice.battlefield(runner, *Array(7) { "Island" })
        expect { runner.power shouldBe 2 }
        alice.battlefield("Island")
        expect { runner.power shouldBe 3 }
    }

    // CR 122.1, 608.2c: the ability puts a counter on each creature that has one and on no other
    @Test
    fun coachDoublesOnlyCreaturesWithCounters() = scenario {
        alice.battlefield(coach, bear, *Array(5) { "Plains" })
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        alice.activates(coach)
        playOut()
        expect {
            ox.counters(p1p1) shouldBe 2
            bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 508.1, 603.2, 119.3: three players, a creature with a counter attacks: each opponent loses 1, alice gains 1; one without doesn't trigger
    @Test
    fun inkcasterDrainsEachOpponentWhenACounteredCreatureAttacks() = scenario(players = 3) {
        alice.battlefield(inkcaster, ox, counters = listOf(p1p1 to 1))
        alice.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    @Test
    fun inkcasterDrainsWhenAttackerHasACounter() = scenario(players = 3) {
        alice.battlefield(inkcaster)
        alice.battlefield(ox, counters = listOf(p1p1 to 1))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        playOut()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 702.10a, 602.5, 118.3: haste lets it use {T} at once; the exile cost is paid from alice's graveyard
    @Test
    fun shredderExilesFromItsControllersGraveyard() = scenario {
        alice.battlefield(shredder, sick = true)
        alice.graveyard(bolt)
        alice.activates(shredder)
        playOut()
        expect {
            shredder.counters(p1p1) shouldBe 1
            alice.exile has bolt
        }
    }

    // CR 118.3: a cost can only take cards from the payer's own graveyard (the audit's "any player's" was a false alarm)
    @Test
    fun shredderCantExileFromAnOpponentsGraveyard() = scenario {
        alice.battlefield(shredder)
        bob.graveyard(bolt)
        assertFailsWith<IllegalArgumentException> { alice.activates(shredder) }
    }

    // CR 118.3: a creature card isn't an instant or sorcery
    @Test
    fun shredderNeedsAnInstantOrSorcery() = scenario {
        alice.battlefield(shredder)
        alice.graveyard(bear)
        assertFailsWith<IllegalArgumentException> { alice.activates(shredder) }
    }

    // CR 613.4c, 603.10: the exiled card leaves the graveyard, the token is a 3/2 Spirit that gets +1/+0
    @Test
    fun historianSpiritsGetPowerFromHisOwnToken() = scenario {
        alice.battlefield(historian, shredder)
        alice.graveyard(bolt)
        alice.activates(shredder)
        playOut()
        expect {
            tokens("Spirit Token").size shouldBe 1
            card("Spirit Token").power shouldBe 4
            card("Spirit Token").toughness shouldBe 2
        }
    }
}
