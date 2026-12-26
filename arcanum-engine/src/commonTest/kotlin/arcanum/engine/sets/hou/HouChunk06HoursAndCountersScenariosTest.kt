package arcanum.engine.sets.hou

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.abilityIndex
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 06 in play: cards with cycling exiled instead of put into their owner's graveyard unless cycled (typecycled too), and
 * cast from there; a -1/-1 counter on your own creature as an additional cost, which can't be paid without one that can take it; no counters on
 * players or on such permanents (a 0/0 that would enter with counters dies, a planeswalker still gets loyalty); black 4/4 Zombie copies of the
 * cards exiled, none for a target gone; indestructible lost before 5 damage to each creature and each non-Bolas planeswalker (3 players); a
 * process repeated X times, each opponent choosing each time (3 players); free casts of the exiled spells of mana value 5 or less and your lands,
 * one played later too, staying tapped through your next untap step; the creature cards a land exiled returned under their owners' control; the
 * keywords your creatures have gained as they are as the trigger resolves, kept after their source is gone; a white attacker exiled, a Gideon
 * planeswalker creature's controller's opponent gaining 5 life. */
class HouChunk06HoursAndCountersScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val reliquary = Cards.invent("Hou06 Forsaken Reliquary", "{3}", "Artifact", """
        You may cast spells that have a cycling ability from your graveyard.
        If a card that has a cycling ability would be put into your graveyard from anywhere and it wasn't cycled, exile it instead.
    """)
    private val lance = Cards.invent("Hou06 Venom Lance", "{2}{B}", "Sorcery", """
        As an additional cost to cast this spell, put a -1/-1 counter on a creature you control.
        Destroy target creature.
    """)
    private val stillness = Cards.invent("Hou06 Grave Stillness", "{2}{W}", "Enchantment", """
        Players can't get counters.
        Counters can't be put on artifacts, creatures, enchantments, or lands.
    """)
    private val endlessRest = Cards.invent("Hou06 Hour of Endless Rest", "{X}{X}{U}{U}{U}", "Sorcery",
        "Exile X target creature cards from your graveyard. For each card exiled this way, create a token that's a copy of that card, except it's a 4/4 black Zombie.")
    private val cinders = Cards.invent("Hou06 Hour of Cinders", "{3}{R}{R}", "Sorcery",
        "All creatures lose indestructible until end of turn. Hou06 Hour of Cinders deals 5 damage to each creature and each non-Bolas planeswalker.")
    private val torment = Cards.invent("Hou06 Torment of Searing Sleet", "{X}{B}{B}", "Sorcery",
        "Repeat the following process X times. Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.")
    private val fury = Cards.invent("Hou06 Fury of the Undying Flame", "{4}{R}{R}", "Sorcery",
        "Shuffle your library, then exile the top four cards. You may cast any number of spells with mana value 5 or less from among them without paying their mana costs. Lands you control don't untap during your next untap step.")
    private val dunesText = """
        {T}: Add {C}.
        {2}, {T}: Exile target creature you control.
        {4}, {T}, Sacrifice this land: Return each creature card exiled with this land to the battlefield under its owner's control.
    """
    private val dunes = Cards.invent("Hou06 Shifting Dunes", null, "Land — Desert", dunesText)
    private val otherDunes = Cards.invent("Hou06 Drifting Dunes", null, "Land — Desert", dunesText)
    private val manifold = Cards.invent("Hou06 Regal Manifold", "{4}{G}", "Creature — Chimera", """
        Hou06 Regal Manifold's power and toughness are each equal to twice the number of creatures you control.
        At the beginning of each combat, this creature gains flying until end of turn if you control a creature with flying. The same is true for first strike, double strike, deathtouch, haste, hexproof, indestructible, lifelink, menace, reach, trample, and vigilance.
    """, "*/*")
    private val downfall = Cards.invent("Hou06 Champion's Downfall", "{W}", "Instant",
        "Exile target white creature that's attacking or blocking. If it was a Gideon planeswalker, you gain 5 life.")

    private val cindershot = Cards.invent("Hou06 Cindershot", "{R}", "Instant", """
        Hou06 Cindershot deals 2 damage to any target.
        Cycling {2} ({2}, Discard this card: Draw a card.)
    """)
    private val wisp = Cards.invent("Hou06 Sand Wisp", "{1}{U}", "Creature — Spirit", "Cycling {2} ({2}, Discard this card: Draw a card.)", "1/1")
    private val shambler = Cards.invent("Hou06 Bog Shambler", "{4}{B}", "Creature — Zombie",
        "Swampcycling {2} ({2}, Discard this card: Search your library for a Swamp card, reveal it, put it into your hand, then shuffle.)", "4/4")
    private val wave = Cards.invent("Hou06 Flame Wave", "{1}{R}", "Sorcery", "Hou06 Flame Wave deals 2 damage to each creature.")
    private val study = Cards.invent("Hou06 Hasty Study", "{U}", "Sorcery", "Draw two cards, then discard two cards.")
    private val spark = Cards.invent("Hou06 Spark", "{R}", "Instant", "Hou06 Spark deals 2 damage to any target.")
    private val bear = Cards.invent("Hou06 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou06 Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val warden = Cards.invent("Hou06 Sky Warden", "{1}{W}", "Creature — Bird Soldier", "Flying\nHexproof from black", "1/1")
    private val watchman = Cards.invent("Hou06 Watchful Guard", "{1}{W}", "Creature — Human Soldier", "Vigilance", "2/2")
    private val knight = Cards.invent("Hou06 Sun Knight", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val squire = Cards.invent("Hou06 Sun Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val guardian = Cards.invent("Hou06 Stone Guardian", "{3}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val titan = Cards.invent("Hou06 Dune Titan", "{5}{G}", "Creature — Giant", "", "6/6")
    private val colossus = Cards.invent("Hou06 Ancient Colossus", "{6}", "Artifact Creature — Golem", "", "6/6")
    private val flats = Cards.invent("Hou06 Ashen Flats", null, "Land", "This land enters tapped.\n{T}: Add {R}.")
    private val treason = Cards.invent("Hou06 Brief Treason", "{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val hatchling = Cards.invent("Hou06 Shell Hatchling", "{2}", "Creature — Hydra", "This creature enters with two +1/+1 counters on it.", "0/0")
    private val courier = Cards.invent("Hou06 Spark Courier", "{2}", "Creature — Human", "When this creature enters, you get {E}{E} (two energy counters).", "2/2")
    private val liliana = Cards.invent("Hou06 Liliana, Dusk Mourner", "{3}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "3")
    private val gideon = Cards.invent("Hou06 Gideon, Dawn Sentinel", "{2}{W}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "4")
    private val bolas = Cards.invent("Hou06 Nicol Bolas, the Patient", "{2}{U}{B}", "Legendary Planeswalker — Bolas", "[+1]: You gain 1 life.", loyalty = "5")

    // ---- The Reliquary (Abandoned Sarcophagus)

    // CR 702.29a + 702.29c (cycling discards the card: it was cycled), 702.29e + 702.29f (typecycling is a cycling ability), 614.1a: the
    // replacement leaves both cycled cards in Alice's graveyard
    @Test
    fun cycledAndTypecycledCardsStayInTheGraveyard() = scenario {
        alice.battlefield(reliquary, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(wisp, shambler)
        alice.library("Island", "Swamp", "Plains")
        alice.activates(wisp)
        resolveAll()
        alice.activates(shambler)
        resolveAll()
        alice.chooses("Swamp")
        resolveAll()
        expect {
            alice.graveyard has wisp
            alice.graveyard has shambler
            alice.exile.isEmpty()
            alice.hand has "Island"
            alice.hand has "Swamp"
        }
    }

    // CR 614.1a + 700.4 (a creature with cycling that dies) and 701.9a (one discarded by a spell, not cycled): exiled instead; a card without
    // cycling and Bob's own card with cycling go to their owners' graveyards ("your graveyard"); 3 players
    @Test
    fun cardsWithCyclingPutIntoTheGraveyardOtherwiseAreExiled() = scenario(players = 3) {
        alice.battlefield(reliquary, "Mountain", "Mountain", "Island", wisp, bear)
        alice.hand(wave, study, shambler)
        alice.library("Island", "Island")
        bob.battlefield(wisp)
        alice.casts(wave, paying = listOf("Mountain", "Mountain#1"))
        resolveAll()
        alice.casts(study)
        resolveAll()
        alice.chooses(shambler, "Island")
        resolveAll()
        expect {
            alice.exile has wisp
            alice.exile has shambler
            alice.exile.size shouldBe 2
            alice.graveyard has bear
            alice.graveyard has wave
            alice.graveyard has "Island"
            bob.graveyard has wisp
        }
    }

    // CR 601.2a + 601.3 (the permission: a spell with cycling may be cast from her graveyard), 608.2n + 614.1a (as it resolves it would go to her
    // graveyard: exiled instead); a spell without cycling there isn't castable
    @Test
    fun aSpellWithCyclingIsCastFromTheGraveyardThenExiled() = scenario {
        alice.battlefield(reliquary, "Mountain")
        alice.graveyard(cindershot, spark)
        alice.casts(cindershot, target = "bob", way = permitted(cindershot))
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.exile has cindershot
            alice.graveyard lacks cindershot
        }
        assertFailsWith<NoSuchElementException> { permitted(spark) }
    }

    // ---- The Lance (Lethal Sting)

    // CR 601.2b + 601.2h (the additional cost: a -1/-1 counter on a creature Alice controls), 701.8a
    @Test
    fun lancePutsACounterOnYourCreatureAndDestroys() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        alice.hand(lance)
        bob.battlefield(ogre)
        alice.casts(lance, target = ogre, choosing = listOf(bear))
        resolveAll()
        expect {
            bob.graveyard has ogre
            bear.counters(m1m1) shouldBe 1
            bear.power shouldBe 1
        }
    }

    // CR 601.2h, 118.3: without a creature of her own to take the counter, Alice can't pay the cost (an opponent's creature doesn't do)
    @Test
    fun lanceCantBeCastWithoutACreatureOfYourOwn() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(lance)
        bob.battlefield(ogre)
        assertFailsWith<IllegalArgumentException> { alice.casts(lance, target = ogre) }
    }

    // ---- The Stillness (Solemnity)

    // CR 118.3, 122.1: counters can't be put on her creature, so the Lance's cost can't be paid
    @Test
    fun stillnessMakesTheLancesCostUnpayable() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        alice.hand(lance)
        bob.battlefield(ogre, stillness)
        assertFailsWith<IllegalArgumentException> { alice.casts(lance, target = ogre, choosing = listOf(bear)) }
    }

    // CR 614.1a + 614.1c + 122.6 (a creature doesn't enter with its counters: the 0/0 dies, CR 704.5f), 122.1 (no energy for a player); a
    // planeswalker isn't named: it enters with its loyalty and its [+1] adds one (CR 306.5b, 606.4); 3 players, Carol's Stillness
    @Test
    fun stillnessStopsCountersOnCreaturesAndPlayersButNotPlaneswalkers() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(hatchling, courier, liliana)
        carol.battlefield(stillness)
        alice.casts(hatchling)
        resolveAll()
        alice.casts(courier)
        resolveAll()
        alice.casts(liliana)
        resolveAll()
        alice.activates(liliana)
        resolveAll()
        expect {
            alice.graveyard has hatchling
            alice.counters(CounterKind.Energy) shouldBe 0
            liliana.counters(CounterKind.Loyalty) shouldBe 4
            alice.life shouldBe 21
        }
    }

    // ---- The Hour of Endless Rest (Hour of Eternity)

    // CR 707.9b (a copy except a 4/4 black Zombie: its other creature types replaced, its abilities and mana cost kept), 111.1, 608.2c
    @Test
    fun hourMakesBlackZombieCopiesOfTheExiledCards() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.graveyard(warden, bear)
        alice.hand(endlessRest)
        alice.casts(endlessRest, targets = listOf(warden, bear), x = 2)
        resolveAll()
        val wardenCopy = CardRef(tokens(warden).single(), "the Warden's copy")
        val bearCopy = CardRef(tokens(bear).single(), "the Bear's copy")
        expect {
            alice.exile has warden
            alice.exile has bear
            wardenCopy.power shouldBe 4
            wardenCopy.toughness shouldBe 4
            wardenCopy.colors shouldBe listOf(Color.Black)
            wardenCopy.subtypes shouldBe listOf(Subtype("Zombie"))
            wardenCopy hasKeyword Keyword.Flying.kind
            wardenCopy.view.characteristics?.manaCost.toString() shouldBe "{1}{W}"
            bearCopy.subtypes shouldBe listOf(Subtype("Zombie"))
            bearCopy.power shouldBe 4
        }
    }

    // CR 608.2b (a target gone from the graveyard is illegal and isn't exiled), 608.2c: a token only for each card exiled this way
    @Test
    fun hourMakesNoTokenForATargetThatLeftTheGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.graveyard(warden, bear)
        alice.hand(endlessRest)
        alice.casts(endlessRest, targets = listOf(warden, bear), x = 2)
        move(bear, Zone.Hand)
        resolveAll()
        expect {
            alice.exile has warden
            alice.hand has bear
        }
        assertEquals(1, tokens(warden).size)
        assertTrue(tokens(bear).isEmpty(), "No copy of the Bear")
    }

    // ---- The Hour of Cinders (Hour of Devastation)

    // CR 613.1f + 611.2c (indestructible lost first), 120.3e + 704.5g (lethal damage destroys the Guardian), 120.3c + 704.5i (Carol's Gideon loses
    // its loyalty), 205.3j (Bob's Bolas is spared); the 6/6 survives; 3 players
    @Test
    fun cindersKillsIndestructibleCreaturesAndSparesBolas() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(cinders)
        bob.battlefield(guardian)
        bob.battlefield(bolas, counters = listOf(CounterKind.Loyalty to 5))
        carol.battlefield(titan)
        carol.battlefield(gideon, counters = listOf(CounterKind.Loyalty to 4))
        alice.casts(cinders)
        resolveAll()
        expect {
            bob.graveyard has guardian
            bob.battlefield has bolas
            bolas.counters(CounterKind.Loyalty) shouldBe 5
            carol.graveyard has gideon
            carol.battlefield has titan
        }
    }

    // ---- The Torment (Torment of Hailfire)

    /** Answers every "unless" payment: each player pays when they can (Bob by sacrificing, Carol by discarding, CR 118.12). */
    private fun Scenario.payWhenAble() {
        var guard = 0
        while (guard++ < 20) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(d.payable))
                is Decision.ChooseOption -> answer(Answer.Option(d.options.first { if (d.player == bob.id) "acrifice" in it else "iscard" in it }))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(maxOf(d.min, 1))))
                else -> return
            }
            resolveAll()
        }
    }

    // CR 107.3a + 608.2c (the process twice, each time on its own), 101.4 + 118.12 (each opponent chooses each time: Bob sacrifices his Bear,
    // his land isn't a nonland permanent, Carol discards her card; neither can the second time, CR 701.21a, 701.9a), 119.3; 3 players
    @Test
    fun tormentRepeatsAndEachOpponentChoosesEachTime() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(torment)
        bob.battlefield("Island", bear)
        carol.hand("Plains")
        alice.casts(torment, x = 2)
        allPass()
        payWhenAble()
        expect {
            bob.graveyard has bear
            bob.battlefield has "Island"
            bob.life shouldBe 17
            carol.graveyard has "Plains"
            carol.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // ---- The Fury (Hazoret's Undying Fury)

    // CR 608.2g + 601.3e (any number of the exiled cards cast free: only spells of mana value 5 or less, no land), 118.9; CR 502.3 + 611.2c: the
    // lands Alice controls at her next untap step stay tapped, one played after the Fury too; Bob's untap step doesn't end it
    @Test
    fun furyCastsTheSmallSpellsFreeAndKeepsYourLandsTapped() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(fury, flats)
        alice.library(spark, colossus, "Mountain", bear)
        bob.library("Island")
        alice.casts(fury)
        allPass()
        val offered = decision<Decision.ChooseObjects>().options.toSet()
        assertEquals(setOf(card(spark), card(bear)), offered)
        playOut(spark, bear, "bob")
        alice.plays(flats)
        expect {
            bob.life shouldBe 18
            alice.battlefield has bear
            alice.exile has colossus
            alice.exile has "Mountain"
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            (0..5).forEach { card("Mountain", it).tapped shouldBe true }
            flats.tapped shouldBe true
        }
    }

    // ---- The Dunes (Endless Sands)

    // CR 607.2a (only the creature cards this land exiled: not the other Dunes', nor one exiled before), 110.2a (each under its owner's control:
    // Bob's Bear, exiled while Alice controlled it, CR 400.7), 602.2 (the sacrifice is a cost)
    @Test
    fun dunesReturnsTheCardsItExiledUnderTheirOwnersControl() = scenario {
        alice.battlefield(dunes, otherDunes, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", warden)
        alice.exile(wisp)
        alice.hand(treason)
        alice.library("Plains")
        bob.battlefield(bear)
        bob.library("Island")
        alice.casts(treason, target = bear, paying = listOf("Mountain"))
        resolveAll()
        alice.activates(dunes, ability = abilityIndex(dunes, "Exile target"), target = bear, paying = listOf("Mountain#1", "Mountain#2"))
        resolveAll()
        alice.activates(otherDunes, ability = abilityIndex(otherDunes, "Exile target"), target = warden, paying = listOf("Mountain#3", "Mountain#4"))
        resolveAll()
        expect {
            bob.exile has bear
            alice.exile has warden
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(dunes, ability = abilityIndex(dunes, "Return each"), paying = listOf("Mountain", "Mountain#1", "Mountain#2", "Mountain#3"))
        resolveAll()
        expect {
            bob.battlefield has bear
            bear.controller shouldBe bob.id
            alice.exile has warden
            alice.exile has wisp
            alice.graveyard has dunes
        }
    }

    // ---- The Manifold (Majestic Myriarch)

    // CR 603.2 (each combat), 608.2h + 611.2c (the keywords Alice's creatures have as it resolves: flying, and hexproof from black as it is,
    // CR 702.11d; not Bob's vigilance), kept until end of turn once the Warden is gone; CR 604.3 + 613.4a: its size follows the count
    @Test
    fun manifoldGainsYourCreaturesKeywordsAsTheyAreAndKeepsThem() = scenario {
        alice.battlefield(manifold, warden, "Mountain")
        alice.hand(spark)
        bob.battlefield(watchman)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut()
        fun keywords() = view()[card(manifold)]?.characteristics?.keywords.orEmpty()
        expect {
            manifold hasKeyword Keyword.Flying.kind
            manifold lacksKeyword Keyword.Vigilance.kind
            manifold.power shouldBe 4
        }
        assertTrue(keywords().any { it is Keyword.HexproofFrom }, "Hexproof from black: ${keywords()}")
        assertFalse(Keyword.Hexproof in keywords(), "Plain hexproof: ${keywords()}")
        alice.casts(spark, target = warden)
        resolveAll()
        expect {
            alice.graveyard has warden
            manifold hasKeyword Keyword.Flying.kind
            manifold.power shouldBe 2
        }
        assertTrue(keywords().any { it is Keyword.HexproofFrom }, "Hexproof from black kept: ${keywords()}")
    }

    // ---- The Downfall (Gideon's Defeat)

    // CR 115.1 + 508.1k (only a white creature that's attacking: not Bob's white creature at home, nor his green attacker), 701.13a; it wasn't a
    // Gideon planeswalker: no life (CR 608.2h)
    @Test
    fun downfallTargetsOnlyAWhiteAttackerOrBlocker() = scenario {
        alice.battlefield("Plains")
        alice.hand(downfall)
        bob.battlefield(knight, squire, bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(knight, bear, defender = "alice")
        bob.passes()
        alice.casts(downfall)
        assertEquals(listOf(target(knight)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(knight))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            bob.exile has knight
            alice.life shouldBe 20
        }
    }

    // CR 608.2h + 400.7: a Gideon planeswalker that is a white creature attacking was one as it last existed: Alice gains 5 life
    @Test
    fun downfallOnAGideonCreatureGainsFiveLife() = scenario {
        alice.battlefield("Plains")
        alice.hand(downfall)
        bob.battlefield(gideon, counters = listOf(CounterKind.Loyalty to 4))
        turn(number = 2, active = bob)
        effect(bob, Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(Value.Fixed(4), Value.Fixed(4)), on = listOf(gideon))
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(gideon, defender = "alice")
        bob.passes()
        alice.casts(downfall, target = gideon)
        resolveAll()
        expect {
            bob.exile has gideon
            alice.life shouldBe 25
            bob.life shouldBe 20
        }
    }
}
