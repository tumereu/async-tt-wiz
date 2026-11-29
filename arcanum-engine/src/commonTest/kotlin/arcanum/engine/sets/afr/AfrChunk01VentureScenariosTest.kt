package arcanum.engine.sets.afr

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.dungeon.Dungeons
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * AFR chunk 01: venture into the dungeon (CR 701.49), part 1. Invented cards with the real cards' oracle text; the dungeons are invented
 * one- and two-room dungeons, entered from outside the game (CR 309.2a).
 */
class AfrChunk01VentureScenariosTest {
    private val crypt = AfrDungeons.crypt
    private val warren = AfrDungeons.warren
    private val stair = AfrDungeons.stair
    private val map = AfrDungeons.map
    private val hillbrute = Cards.invent("Bulky Hillbrute", "{1}{G}", "Creature — Ogre", "", "2/2")
    private val golem = Cards.invent("Brass Sentinel Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val warden = Cards.invent("Grand Warden Ostrava", "{2}{W}", "Legendary Creature — Human Soldier", "", "2/3")
    private val shrew = Cards.invent("Lantern Shrew", "{1}{B}", "Creature — Rat", "", "1/1")
    private val bogBrute = Cards.invent("Hulking Bog Brute", "{4}{B}", "Creature — Horror", "", "5/5")

    private val vexorak = Cards.invent("Vexorak the Dread Lich", "{2}{B}", "Legendary Creature — Zombie Wizard", """
        When Vexorak enters, if you haven't completed Crypt of Unmaking, return Vexorak to its owner's hand and venture into the dungeon.
        Whenever Vexorak attacks, for each opponent, you create a 2/2 black Zombie creature token unless that player sacrifices a creature of their choice.
    """.trimIndent(), "5/5")
    private val pupil = Cards.invent("Quirky Pupil", "{2}{U}", "Creature — Tiefling Wizard", """
        Flying
        When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
        At the beginning of combat on your turn, if you've completed a dungeon, up to one target creature becomes a Bird with base power and toughness 1/1 and flying until end of turn.
    """.trimIndent(), "2/2")
    private val pellawyn = Cards.invent("Pellawyn Tumblewhistle", "{2}{G}{G}", "Legendary Planeswalker — Ellywick", """
        [+1]: Venture into the dungeon. (Enter the first room or advance to the next room.)
        [−2]: Look at the top six cards of your library. You may reveal a creature card from among them and put it into your hand. If it's legendary, you gain 3 life. Put the rest on the bottom of your library in a random order.
        [−7]: You get an emblem with "Creatures you control have trample and haste and get +2/+2 for each differently named dungeon you've completed."
    """.trimIndent(), loyalty = "4")
    private val lookout = Cards.invent("Sharp-Eared Lookout", "{1}{W}", "Creature — Human Soldier", """
        You have hexproof. (You can't be the target of spells or abilities your opponents control.)
        Each opponent can't venture into the dungeon more than once each turn.
    """.trimIndent(), "2/1")
    private val harrowin = Cards.invent("Harrowin of Clan Durrak", "{2}{W}{B}", "Legendary Creature — Dwarf Cleric", """
        When Harrowin enters, venture into the dungeon. (Enter the first room or advance to the next room.)
        Whenever Harrowin attacks, return up to one creature card with mana value 3 or less from your graveyard to the battlefield if you've completed a dungeon.
    """.trimIndent(), "3/3")
    private val gargoyle = Cards.invent("Abbey Gargoyle", "{2}{W}", "Artifact Creature — Gargoyle", """
        When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)
        As long as you've completed a dungeon, this creature gets +3/+0 and has flying.
    """.trimIndent(), "0/4")
    private val stairwell = Cards.invent("Dungeon Stairwell", null, "Land", """
        This land enters tapped.
        {T}: Add {C}.
        {4}, {T}, Tap an untapped legendary creature you control: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
    """.trimIndent())

    // CR 603.4, 201.2: completing another dungeon doesn't count; once Crypt of Unmaking is completed (CR 309.7), the enters trigger doesn't
    // trigger and Vexorak stays
    @Test
    fun vexorakReturnsUntilItsNamedDungeonIsCompleted() = scenario {
        alice.battlefield(*Array(9) { "Swamp" })
        alice.hand(vexorak)
        alice.outside(warren, crypt)
        alice.casts(vexorak)
        settleVenture(warren)
        expect { alice.hand has vexorak; alice.life shouldBe 21 }
        assertEquals(1, Dungeons.completed(state, alice.id))
        alice.casts(vexorak)
        settleVenture(crypt)
        expect { alice.hand has vexorak; alice.life shouldBe 22 }
        alice.casts(vexorak)
        settleVenture()
        expect { alice.battlefield has vexorak; alice.life shouldBe 22 }
    }

    // CR 101.4, 118.12a: each opponent may sacrifice a creature; for Carol, who doesn't, Alice creates a Zombie; Bob's sacrifice
    // stops his
    @Test
    fun vexorakMakesAZombieForEachOpponentWhoDoesntSacrifice() = scenario(players = 3) {
        alice.battlefield(vexorak)
        bob.battlefield(hillbrute)
        carol.battlefield(golem)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vexorak, defender = "bob")
        var guard = 20
        while (guard-- > 0) {
            resolveAll()
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(d.player == bob.id))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(1)))
                null -> if (state.stack.isEmpty()) break
                else -> error("Unexpected $d")
            }
        }
        expect {
            bob.graveyard has hillbrute
            carol.battlefield has golem
            alice.battlefield.names.count { it == "Zombie Token" } shouldBe 1
        }
    }

    // CR 205.1b: the target becomes a Bird (its other creature types gone, its artifact type kept), base 1/1 (CR 613.4b), with flying,
    // only once Alice has completed a dungeon (CR 603.4)
    @Test
    fun pupilMakesABirdOnceADungeonIsCompleted() = scenario {
        alice.battlefield(pupil, "Plains")
        alice.hand(map)
        alice.outside(crypt)
        bob.battlefield(golem)
        completeWithMap(crypt)
        advanceTo(TurnStep.BeginningOfCombat)
        answer(Answer.Targets(listOf(target(golem))))
        resolveAll()
        expect {
            golem.power shouldBe 1
            golem.toughness shouldBe 1
            golem hasKeyword Keyword.Flying.kind
            golem.subtypes shouldBe listOf(Subtype("Bird"))
            assertTrue(CardType.Artifact in golem.types && CardType.Creature in golem.types)
        }
    }

    // CR 603.4: without a completed dungeon the trigger doesn't trigger
    @Test
    fun pupilDoesNothingWithoutACompletedDungeon() = scenario {
        alice.battlefield(pupil)
        bob.battlefield(golem)
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(null, pending)
        expect { golem.power shouldBe 3; golem.subtypes shouldBe listOf(Subtype("Golem")) }
    }

    // CR 606.3, 701.20a: the revealed creature goes to the hand; it's legendary, so Alice gains 3 life; the rest go to the bottom
    @Test
    fun pellawynGainsLifeForALegendaryCreature() = scenario {
        alice.battlefield(pellawyn, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(warden, "Forest", "Forest", "Forest", "Forest", "Forest", "Island")
        alice.activates(pellawyn, ability = 1)
        resolveAll()
        alice.chooses(warden)
        resolveAll()
        expect {
            alice.hand has warden
            alice.life shouldBe 23
            alice.library.names.first() shouldBe "Island"
        }
    }

    // CR 606.3: a nonlegendary creature gains no life
    @Test
    fun pellawynGainsNoLifeForANonlegendaryCreature() = scenario {
        alice.battlefield(pellawyn, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(hillbrute, "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.activates(pellawyn, ability = 1)
        resolveAll()
        alice.chooses(hillbrute)
        resolveAll()
        expect { alice.hand has hillbrute; alice.life shouldBe 20 }
    }

    // CR 114.4, 201.2: Crypt of Unmaking completed twice and Warren of Gloom once are two differently named dungeons: +4/+4, trample, haste
    @Test
    fun pellawynsEmblemCountsDifferentlyNamedDungeons() = scenario {
        alice.battlefield(pellawyn, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield("Plains", "Plains", "Plains", hillbrute)
        alice.hand(map, map, map)
        alice.outside(crypt, warren)
        completeWithMap(crypt)
        completeWithMap(crypt)
        completeWithMap(warren)
        assertEquals(3, Dungeons.completed(state, alice.id))
        alice.activates(pellawyn, ability = 2)
        resolveAll()
        expect {
            hillbrute.power shouldBe 6
            hillbrute.toughness shouldBe 6
            hillbrute hasKeyword Keyword.Trample.kind
            hillbrute hasKeyword Keyword.Haste.kind
        }
    }

    // CR 101.2, 701.49: Bob's second venture this turn doesn't happen (no second room); Alice, who controls the Lookout, isn't limited
    @Test
    fun lookoutStopsAnOpponentsSecondVenture() = scenario(players = 3) {
        alice.battlefield(lookout)
        turn(number = 2, active = bob)
        bob.battlefield("Plains", "Plains")
        bob.hand(map, map)
        bob.outside(stair)
        bob.casts(map)
        settleVenture()
        expect { bob.life shouldBe 21 }
        bob.casts(map)
        settleVenture()
        expect { bob.life shouldBe 21; bob.graveyard.names.count { it == map } shouldBe 2 }
    }

    @Test
    fun lookoutDoesntLimitItsController() = scenario(players = 3) {
        alice.battlefield(lookout, "Plains", "Plains")
        alice.hand(map, map)
        alice.outside(stair)
        alice.casts(map)
        settleVenture()
        alice.casts(map)
        settleVenture()
        expect { alice.life shouldBe 23 }
    }

    // CR 701.49a (enters trigger), 603.4 (checked as it resolves), 115.1: up to one creature card with mana value 3 or less returns
    @Test
    fun harrowinReturnsACheapCreatureOnceADungeonIsCompleted() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp")
        alice.hand(harrowin)
        alice.graveyard(shrew, bogBrute)
        alice.outside(crypt)
        alice.library(*Array(4) { "Plains" })
        bob.library(*Array(4) { "Island" })
        alice.casts(harrowin)
        settleVenture(crypt)
        assertEquals(1, Dungeons.completed(state, alice.id))
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(harrowin)
        resolveAll()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(listOf(shrew), d.options.map { state.obj(it)?.definition?.faces?.first()?.name })
        answer(Answer.Objects(d.options))
        resolveAll()
        expect { alice.battlefield has shrew; alice.graveyard has bogBrute }
    }

    // CR 611.3a: +3/+0 and flying only while Alice has completed a dungeon (CR 309.7)
    @Test
    fun gargoyleGrowsOnceADungeonIsCompleted() = scenario {
        alice.battlefield(gargoyle, "Plains")
        alice.hand(map)
        alice.outside(crypt)
        expect { gargoyle.power shouldBe 0; gargoyle lacksKeyword Keyword.Flying.kind }
        completeWithMap(crypt)
        expect { gargoyle.power shouldBe 3; gargoyle.toughness shouldBe 4; gargoyle hasKeyword Keyword.Flying.kind }
    }

    // Audit (false alarm): CR 602.2b, 118.3: "Tap an untapped legendary creature you control" taps only one of Alice's own; Bob's
    // legendary creature can't pay it
    @Test
    fun stairwellTapsOnlyALegendaryCreatureAliceControls() = scenario {
        alice.battlefield(stairwell, "Plains", "Plains", "Plains", "Plains")
        alice.outside(crypt)
        bob.battlefield(warden)
        val e = assertFailsWith<IllegalArgumentException> { alice.activates(stairwell, ability = 1) }
        assertTrue("tap" in e.message.orEmpty(), "${e.message}")
    }

    @Test
    fun stairwellVenturesTappingAliceLegendaryCreature() = scenario {
        alice.battlefield(stairwell, "Plains", "Plains", "Plains", "Plains", warden)
        alice.outside(crypt)
        bob.battlefield(vexorak)
        alice.activates(stairwell, ability = 1)
        // only Alice's legendary creature can pay: nothing to choose
        assertEquals(null, pending)
        settleVenture(crypt)
        expect { warden.tapped shouldBe true; vexorak.tapped shouldBe false; alice.life shouldBe 21 }
    }
}
