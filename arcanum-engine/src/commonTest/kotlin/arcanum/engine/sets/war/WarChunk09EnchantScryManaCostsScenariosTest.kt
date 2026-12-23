package arcanum.engine.sets.war

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** War of the Spark chunk 09 in play: an Aura returning the creature or planeswalker it enchanted when it dies or is exiled (an opponent's
 * exile-until-leaves enchantment included), a planeswalker copying only the next instant and dealing damage for both the cast and the copy,
 * a land's animation cost dropping per legendary creature and legendary planeswalker, flash for the rest of the turn after the land is gone,
 * and a planeswalker's extra {G} per Forest, a land animated for good and an emblem making lands indestructible. */
class WarChunk09EnchantScryManaCostsScenariosTest {
    private val veil = Cards.invent("Wraithbound Veil", "{B}", "Enchantment — Aura", """
        Enchant creature or planeswalker you control
        When enchanted permanent dies or is put into exile, return that card to the battlefield under your control.
    """.trimIndent())
    private val oubliette = Cards.invent("Warden's Oubliette", "{2}{W}", "Enchantment", """
        When this enchantment enters, exile target creature or planeswalker an opponent controls until this enchantment leaves the battlefield.
        When this enchantment enters, scry 1.
    """.trimIndent())
    private val voss = Cards.invent("Voss, Tempest Channel", "{2}{U}{R}", "Legendary Planeswalker — Ral", """
        Whenever you cast or copy an instant or sorcery spell, Voss deals 1 damage to target opponent or planeswalker.
        [+2]: Scry 1.
        [−2]: When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.
    """.trimIndent(), loyalty = "4")
    private val grounds = Cards.invent("Quickening Grounds", null, "Land", """
        {T}: Add {C}.
        {1}, {T}, Sacrifice this land: You may cast spells this turn as though they had flash.
    """.trimIndent())
    private val quarter = Cards.invent("Rallied Quarter", null, "Land", """
        {T}: Add {C}.
        {4}: This land becomes a 3/3 Citizen creature with vigilance until end of turn. It's still a land. This ability costs {1} less to activate for each legendary creature and planeswalker you control.
    """.trimIndent())
    private val ysolde = Cards.invent("Ysolde, Who Wakes the Wilds", "{3}{G}{G}", "Legendary Planeswalker — Nissa", """
        Whenever you tap a Forest for mana, add an additional {G}.
        [+1]: Put three +1/+1 counters on up to one target noncreature land you control. Untap it. It becomes a 0/0 Elemental creature with vigilance and haste that's still a land.
        [−8]: You get an emblem with "Lands you control have indestructible." Search your library for any number of Forest cards, put them onto the battlefield tapped, then shuffle.
    """.trimIndent(), loyalty = "5")

    private val bear = Cards.invent("War09 Grave Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val doom = Cards.invent("War09 Doom Bolt", "{B}", "Instant", "Destroy target creature.")
    private val adept = Cards.invent("War09 Spark Adept", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val lesserAdept = Cards.invent("War09 Lesser Adept", "{2}{U}", "Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val knight = Cards.invent("War09 Legend Knight", "{1}{W}", "Legendary Creature — Human Knight", "", "2/2")
    private val ping = Cards.invent("War09 Quick Ping", "{R}", "Instant", "War09 Quick Ping deals 1 damage to any target.")
    private val spark = Cards.invent("War09 Brain Spark", "{R}", "Instant", "War09 Brain Spark deals 1 damage to any target.")
    private val smash = Cards.invent("War09 Land Smash", "{R}", "Sorcery", "Destroy target land.")

    // CR 603.10a: the Aura's trigger looks back at the enchanted creature leaving; CR 400.7: "that card" is the card in the graveyard, back
    // as a new object while the Aura, now attached to nothing, goes to the graveyard (CR 704.5m)
    @Test
    fun veilReturnsTheDestroyedCreature() = scenario {
        alice.battlefield(veil, bear, "Swamp")
        attach(veil, bear)
        alice.hand(doom)
        alice.casts(doom, target = bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.controller shouldBe alice.id
            veil.zone shouldBe Zone.Graveyard
        }
    }

    // CR 610.3, 603.3b: an opponent's enchantment exiles the planeswalker until it leaves; the Veil returns the card at once under its
    // controller's control, a new object with its printed loyalty (CR 400.7, 306.5b), which the enchantment's leaving won't touch (CR 610.3c)
    @Test
    fun veilReturnsAPlaneswalkerAnOpponentExiled() = scenario(players = 3) {
        alice.battlefield(veil)
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 5))
        attach(veil, adept)
        carol.battlefield(bear)
        bob.battlefield("Plains", "Plains", "Plains")
        bob.hand(oubliette)
        bob.library("Plains", "Island")
        turn(number = 2, active = bob)
        bob.casts(oubliette)
        playOut(adept)
        expect {
            adept.zone shouldBe Zone.Battlefield
            adept.controller shouldBe alice.id
            adept.counters(CounterKind.Loyalty) shouldBe 3
            veil.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
            oubliette.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.7b: "when you next cast" copies only the next instant or sorcery this turn; CR 707.10: the copy isn't cast, but "cast or copy"
    // triggers on it too, so the first spell deals Voss's 1 damage twice and the second spell once
    @Test
    fun vossCopiesOnlyTheNextSpellAndDealsDamageForTheCastAndTheCopy() = scenario(players = 3) {
        alice.battlefield(voss, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Mountain", "Mountain")
        alice.hand(ping, spark)
        alice.activates(voss, ability = 1)
        resolveAll()
        alice.casts(ping, target = "bob")
        playOut("carol", may = false)
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
        alice.casts(spark, target = "bob")
        playOut("carol", may = false)
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
            voss.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 601.2f, 602.2b: {4} less {1} for the legendary creature and {1} for the legendary planeswalker, not for the nonlegendary one
    // (CR 205.4e: "legendary" modifies both); CR 205.1b, 613.1d: a 3/3 Citizen creature that is still a land
    @Test
    fun quarterCostsLessPerLegendaryCreatureAndLegendaryPlaneswalker() = scenario {
        alice.battlefield(quarter, knight, "Plains", "Plains", "Plains")
        alice.battlefield(adept, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(lesserAdept, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(quarter, ability = 1)
        resolveAll()
        expect {
            assertEquals(2, listOf(card(quarter), card("Plains", 0), card("Plains", 1), card("Plains", 2)).count { it.tapped })
            quarter.power shouldBe 3
            quarter.toughness shouldBe 3
            (CardType.Creature in quarter.types && CardType.Land in quarter.types) shouldBe true
            (Subtype("Citizen") in quarter.subtypes) shouldBe true
            quarter hasKeyword Keyword.Vigilance.kind
        }
    }

    // CR 702.8a, 601.3b: after the land is sacrificed, a creature spell is cast on an opponent's turn
    @Test
    fun groundsLetYouCastACreatureOnAnOpponentsTurn() = scenario {
        alice.battlefield(grounds, "Forest", "Forest", "Forest")
        alice.hand(bear)
        turn(number = 2, active = bob, priority = alice)
        alice.activates(grounds, ability = 1, paying = listOf("Forest"))
        resolveAll()
        bob.passes()
        alice.casts(bear)
        resolveAll()
        expect {
            grounds.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 605.1b, 106.12a: a Forest tapped for mana adds an additional {G}, a Mountain nothing more
    @Test
    fun ysoldeAddsGreenForEachForestTappedForMana() = scenario {
        alice.battlefield(ysolde, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield("Forest", "Mountain")
        alice.activates("Forest")
        alice.activates("Mountain")
        expect { alice.pool.map { it.color }.sortedBy { it.toString() } shouldBe listOf<Color?>(Color.Green, Color.Green, Color.Red) }
    }

    // CR 122.1, 205.1b, 611.2a: the land untaps and stays a 0/0 Elemental creature land with three +1/+1 counters, vigilance and haste
    // after the turn ends (no duration)
    @Test
    fun ysoldeAnimatesATappedLandForGood() = scenario {
        alice.battlefield(ysolde, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield("Forest", tapped = true)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.activates(ysolde, ability = 0, target = "Forest")
        resolveAll()
        expect {
            "Forest".tapped shouldBe false
            "Forest".power shouldBe 3
            "Forest" hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            "Forest".power shouldBe 3
            "Forest".toughness shouldBe 3
            (CardType.Creature in "Forest".types && CardType.Land in "Forest".types) shouldBe true
            (Subtype("Elemental") in "Forest".subtypes) shouldBe true
            "Forest" hasKeyword Keyword.Vigilance.kind
            ysolde.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // CR 114.1, 701.23a: the emblem outlives Ysolde (gone at 0 loyalty, CR 704.5i); any number of Forests found enter tapped, and a land
    // you control can't be destroyed (CR 702.12b)
    @Test
    fun ysoldeEmblemMakesLandsIndestructibleAndFetchesForests() = scenario {
        alice.battlefield(ysolde, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield("Mountain")
        alice.library("Forest", "Forest", "Forest", "Island")
        alice.hand(smash)
        alice.activates(ysolde, ability = 1)
        resolveAll()
        alice.chooses("Forest", "Forest")
        resolveAll()
        alice.casts(smash, target = "Mountain")
        resolveAll()
        expect {
            ysolde.zone shouldBe Zone.Graveyard
            alice.battlefield.names.count { it == "Forest" } shouldBe 2
            alice.library.size shouldBe 2
            "Mountain".zone shouldBe Zone.Battlefield
            smash.zone shouldBe Zone.Graveyard
        }
    }
}
