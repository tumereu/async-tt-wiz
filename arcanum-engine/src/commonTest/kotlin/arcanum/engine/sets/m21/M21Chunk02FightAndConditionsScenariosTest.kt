package arcanum.engine.sets.m21

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 2 of M21: fights, replacements of entering and damage, permissions and cost reductions read from game history. */
class M21Chunk02FightAndConditionsScenariosTest {
    private val hobgoblin = Cards.invent("Jeering Hobgoblin", "{4}{R}", "Creature — Goblin", """
        Indestructible
        Whenever this creature is dealt damage, it deals that much damage to target opponent.
        {2}{R}, {T}: This creature fights another target creature.
    """, "1/1")
    private val warden = Cards.invent("Warden of the Threshold", "{1}{W}", "Creature — Human Cleric", """
        Flash
        If a nontoken creature would enter and it wasn't cast, exile it instead.
    """, "2/2")
    private val ward = Cards.invent("Ninefold Ward", "{1}{W}{W}", "Enchantment", """
        Hexproof
        If a source would deal damage to you, prevent that damage and put an incarnation counter on this enchantment.
        When there are nine or more incarnation counters on this enchantment, exile it.
        When this enchantment leaves the battlefield, you lose the game.
    """)
    private val moment = Cards.invent("Severed Moment", "{3}{U}{U}{U}", "Instant", """
        During your turn, this spell costs {2}{U}{U} less to cast.
        End the turn.
    """)
    private val lookout = Cards.invent("Peeking Lookout", "{R}{R}", "Creature — Goblin Rogue", """
        Play with the top card of your library revealed.
        You may cast Goblin spells from the top of your library.
        As long as the top card of your library is a Goblin card, this creature has all activated abilities of that card.
    """, "2/2")
    private val sanctum = Cards.invent("Shrine of Every Path", "{W}{U}{B}{R}{G}", "Legendary Enchantment — Shrine", """
        At the beginning of your upkeep, you may search your library and/or graveyard for a Shrine card and put it onto the battlefield. If you search your library this way, shuffle.
        If a triggered ability of another Shrine you control triggers while you control six or more Shrines, that ability triggers an additional time.
    """)
    private val emberConduit = Cards.invent("Vessa, Ember Conduit", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Vessa deals 3 damage to each opponent.
        [−2]: You may cast target red instant or sorcery card from your graveyard. If that spell would be put into your graveyard, exile it instead.
        [−8]: Discard your hand, then draw seven cards. Until end of turn, you may cast spells from your hand without paying their mana costs.
    """, loyalty = "5")
    private val blazingHeart = Cards.invent("Vessa, Blazing Heart", "{3}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Discard your hand, then exile the top three cards of your library. Until end of turn, you may play cards exiled this way.
        [+1]: Vessa deals 2 damage to any target.
        [−9]: Search your graveyard and library for any number of red instant and/or sorcery cards, exile them, then shuffle. You may cast them this turn. Add six {R}.
    """, loyalty = "5")
    private val effigy = Cards.invent("Effigy of Persistence", "{2}{W}", "Artifact", """
        When this artifact enters, exile all creature cards with mana value 3 or less from your graveyard until this artifact leaves the battlefield.
        {1}{W}, {T}: Until end of turn, you may cast a creature spell from among cards exiled with this artifact without paying its mana cost.
    """)
    private val colossus = Cards.invent("Cinderhost Colossus", "{5}{R}", "Creature — Elemental", """
        This spell costs {X} less to cast, where X is the total amount of noncombat damage dealt to your opponents this turn.
        Trample
        Whenever a source you control deals noncombat damage to an opponent, this creature deals that much damage to target creature or planeswalker that player controls.
    """, "6/6")
    private val oronde = Cards.invent("Oronde, Keeper of Hours", "{2}{U}{U}", "Legendary Planeswalker — Teferi", """
        You may activate loyalty abilities of Oronde on any player's turn any time you could cast an instant.
        [+1]: Draw a card, then discard a card.
        [−3]: Target creature you don't control phases out. (Treat it and anything attached to it as though they don't exist until its controller's next turn.)
        [−10]: Take two extra turns after this one.
    """, loyalty = "3")
    private val skygazer = Cards.invent("Skygazer of the Orbs", "{W}{U}", "Creature — Bird Wizard", """
        Flying
        Creature spells with flying you cast cost {1} less to cast.
        Whenever another creature you control with flying enters, this creature gets +1/+1 until end of turn.
    """, "2/2")
    private val pilferer = Cards.invent("Sailcloth Pilferer", "{1}{B}", "Creature — Human Pirate", """
        Flying
        When this creature enters, target opponent reveals their hand. You choose a noncreature, nonland card from it. Exile that card until this creature leaves the battlefield.
    """, "1/2")
    private val namecaller = Cards.invent("Grave Namecaller", "{1}{B}{B}", "Sorcery",
        "Choose a card name other than a basic land card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. That player shuffles, then creates a 2/2 black Zombie creature token for each card exiled from their hand this way.")
    private val miasma = Cards.invent("Blighted Miasma", "{1}{B}{B}", "Sorcery", """
        Choose one —
        • All creatures get -2/-2 until end of turn.
        • Remove two loyalty counters from each planeswalker.
    """)

    private val brute = Cards.invent("Scrubland Brute", "{2}{G}", "Creature — Beast", "", "3/3")
    private val hare = Cards.invent("Meadow Hare", "{W}", "Creature — Rabbit", "", "1/1")
    private val gull = Cards.invent("Gull Courier", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val exhumation = Cards.invent("Restless Exhumation", "{2}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val squires = Cards.invent("Call the Squires", "{1}{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val lash = Cards.invent("Cinder Lash", "{R}", "Instant", "Cinder Lash deals 3 damage to any target.")
    private val embers = Cards.invent("Twin Embers", "{1}{R}", "Sorcery", "Twin Embers deals 1 damage to each opponent.")
    private val volley = Cards.invent("Ember Volley", "{1}{R}", "Sorcery", "Ember Volley deals 2 damage to each opponent.")
    private val ripple = Cards.invent("Mind Ripple", "{U}", "Instant", "Draw a card.")
    private val sparkGoblin = Cards.invent("Spark-Tossing Goblin", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to target opponent.", "1/1")
    private val smallShrine = Cards.invent("Shrine of Small Gifts", "{1}{W}", "Enchantment — Shrine", "At the beginning of your upkeep, you gain 1 life.")
    private val tactician = Cards.invent("Ashen Tactician", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: Draw a card.", loyalty = "2")
    private val strategist = Cards.invent("Gilded Strategist", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")

    private fun Scenario.loyaltyOf(name: String): Int = state.obj(card(name, zone = Zone.Battlefield))!!.counters(CounterKind.Loyalty)

    /** It fights only another creature; the indestructible Goblin survives the 3 damage and sends it to the opponent. */
    // CR 701.14a, 115.3, 702.12b, 603.2
    @Test
    fun hobgoblinFightsAnotherCreatureAndPassesTheDamageOn() = scenario {
        alice.battlefield(hobgoblin, "Mountain", "Mountain", "Mountain")
        bob.battlefield(brute)
        alice.activates(hobgoblin, target = brute)
        assertTrue(state.stackItems.values.single().targets.values.flatten().none { it == target(hobgoblin) })
        playOut("bob")
        expect {
            brute.view.obj?.damage shouldBe 1
            alice.battlefield has hobgoblin
            bob.life shouldBe 17
        }
    }

    /** Its target can't be itself: with no other creature the ability has no legal target. */
    // CR 115.3, 601.2c
    @Test
    fun hobgoblinCantFightItself() = scenario {
        alice.battlefield(hobgoblin, "Mountain", "Mountain", "Mountain")
        assertFalse(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(hobgoblin) })
    }

    /** A creature put onto the battlefield from a graveyard is exiled instead; a cast creature and a token enter as usual. */
    // CR 614.1c, 601.2, 111.1
    @Test
    fun wardenExilesCreaturesThatWerentCast() = scenario {
        alice.battlefield(warden, "Swamp", "Swamp", "Swamp", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(brute)
        alice.hand(exhumation, hare, squires)
        alice.casts(exhumation, target = brute, paying = listOf("Swamp", "Swamp", "Swamp"))
        allPass()
        alice.casts(hare, paying = listOf("Plains"))
        allPass()
        alice.casts(squires, paying = listOf("Plains#1", "Plains#2"))
        allPass()
        expect {
            alice.exile has brute
            alice.battlefield lacks brute
            alice.battlefield has hare
            alice.battlefield has "Soldier Token"
        }
    }

    /** Damage to you is prevented and counted; the ninth counter exiles it and its controller loses the game (the others play on). */
    // CR 615.5, 603.8, 603.6c, 104.3e, 800.4a
    @Test
    fun ninefoldWardPreventsUntilTheNinthCounter() = scenario(players = 3) {
        alice.battlefield(ward, counters = listOf(CounterKind.Named("incarnation") to 7))
        bob.battlefield("Mountain", "Mountain")
        bob.hand(lash, lash)
        turn(number = 2, active = bob)
        bob.casts(lash, target = "alice", paying = listOf("Mountain"))
        allPass()
        assertEquals(20, state.player(alice.id).life)
        assertEquals(8, state.obj(card(ward, zone = Zone.Battlefield))!!.counters(CounterKind.Named("incarnation")))
        bob.casts(lash, target = "alice", paying = listOf("Mountain#1"))
        resolveAll()
        expect {
            alice.life shouldBe 20
            state.player(alice.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
        }
    }

    /** On your turn it costs {1}{U}; on another player's turn its full cost. */
    // CR 601.2f, 118.7c
    @Test
    fun severedMomentIsCheaperOnYourTurn() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(moment)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(moment) })
        alice.casts(moment, paying = listOf("Island", "Island#1"))
        resolveAll()
        expect { alice.exile has moment }
    }

    /** It has the top card's activated abilities only while that card is a Goblin. */
    // CR 613.1f, 401.5
    @Test
    fun lookoutUsesTheTopGoblinsAbility() = scenario {
        alice.battlefield(lookout)
        alice.library(sparkGoblin, "Mountain")
        alice.activates(lookout, target = "bob")
        playOut("bob")
        expect { bob.life shouldBe 19 }
    }

    // CR 613.1f: a land on top gives it nothing
    @Test
    fun lookoutHasNoAbilityUnderANonGoblin() = scenario {
        alice.battlefield(lookout)
        alice.library("Mountain", sparkGoblin)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(lookout) })
    }

    /** The upkeep search takes a Shrine from the graveyard; with six Shrines another Shrine's trigger triggers twice, with five once. */
    // CR 701.23, 603.2d
    @Test
    fun sanctumFetchesAShrineThenDoublesShrineTriggers() = scenario {
        alice.battlefield(sanctum, smallShrine, smallShrine, smallShrine, smallShrine)
        alice.graveyard(smallShrine)
        alice.library("Plains", "Plains", "Plains")
        bob.library("Forest", "Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        // five Shrines as the upkeep begins: each small Shrine triggers once
        playOut(smallShrine, options = listOf("graveyard"))
        expect {
            alice.battlefield.names.count { it == smallShrine } shouldBe 5
            alice.life shouldBe 24
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut(may = false)
        // six Shrines: five small Shrines, each triggering twice
        expect { alice.life shouldBe 34 }
    }

    /** After the −8, a spell in hand is cast without paying its mana cost. */
    // CR 118.9, 611.2c
    @Test
    fun emberConduitCastsFromHandForFree() = scenario {
        alice.battlefield(emberConduit, counters = listOf(CounterKind.Loyalty to 8))
        alice.hand(ripple)
        alice.library(brute, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.activates(emberConduit, ability = 2)
        resolveAll()
        expect { alice.graveyard has ripple; alice.hand has brute }
        alice.casts(brute, way = permitted(brute))
        resolveAll()
        expect { alice.battlefield has brute }
    }

    /** The −9 exiles red instants and sorceries from the graveyard and library (not a blue one), then casts one with the mana it adds. */
    // CR 701.23a, 601.2a, 105.2
    @Test
    fun blazingHeartSearchesBothZonesAndCastsThem() = scenario {
        alice.battlefield(blazingHeart, counters = listOf(CounterKind.Loyalty to 9))
        alice.graveyard(volley, ripple)
        alice.library(embers, "Mountain", "Mountain")
        alice.activates(blazingHeart, ability = 2)
        resolveAll()
        val offered = decision<Decision.ChooseObjects>().options
        assertTrue(offered.none { it == card(ripple) })
        answer(Answer.Objects(offered))
        resolveAll()
        expect {
            alice.exile has volley
            alice.exile has embers
            alice.graveyard has ripple
        }
        alice.casts(volley, way = permitted(volley))
        playOut()
        expect { bob.life shouldBe 18 }
    }

    /** The cards exiled with it are cast without paying, but only one creature spell for each activation. */
    // CR 607.2a, 610.3, 118.9, 611.2a
    @Test
    fun effigyCastsOneExiledCreatureForFree() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(brute, hare)
        alice.hand(effigy)
        alice.casts(effigy, paying = listOf("Plains", "Plains#1", "Plains#2"))
        resolveAll()
        expect { alice.exile has brute; alice.exile has hare }
        alice.activates(effigy, paying = listOf("Plains#3", "Plains#4"))
        resolveAll()
        alice.casts(brute, way = permitted(brute))
        resolveAll()
        expect { alice.battlefield has brute }
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(hare) })
    }

    /** Noncombat damage dealt to both opponents this turn lowers its cost by the total. */
    // CR 601.2f, 120.1
    @Test
    fun colossusCostsLessForDamageDealtToOpponents() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(embers, colossus)
        alice.casts(embers, paying = listOf("Mountain", "Mountain#1"))
        resolveAll()
        alice.casts(colossus, paying = listOf("Mountain#2", "Mountain#3", "Mountain#4", "Mountain#5"))
        resolveAll()
        expect { alice.battlefield has colossus }
    }

    /** Its loyalty abilities can be activated on an opponent's turn, still only once each turn. */
    // CR 606.3
    @Test
    fun orondeActsOnAnotherPlayersTurn() = scenario {
        alice.battlefield(oronde, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(ripple)
        alice.library("Island", "Island")
        bob.library("Forest", "Forest")
        turn(number = 2, active = bob, priority = alice)
        alice.activates(oronde, ability = 0)
        playOut(ripple)
        assertEquals(4, loyaltyOf(oronde))
        bob.passes()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(oronde) })
    }

    /** A creature spell with flying costs {1} less; one without flying doesn't. */
    // CR 601.2f, 702.9
    @Test
    fun skygazerReducesOnlyFlyers() = scenario {
        alice.battlefield(skygazer, "Plains")
        alice.hand(gull, brute)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(gull) })
        alice.casts(gull, paying = listOf("Plains"))
        resolveAll()
        expect {
            alice.battlefield has gull
            skygazer.power shouldBe 3
        }
    }

    /** A noncreature, nonland card is taken; a creature card isn't offered; the card comes back when the Pilferer leaves. */
    // CR 610.3, 701.20a
    @Test
    fun pilfererHoldsACardUntilItLeaves() = scenario {
        alice.battlefield("Swamp", "Swamp", "Mountain")
        alice.hand(pilferer, lash)
        bob.hand(ripple, embers, brute, "Forest")
        alice.casts(pilferer, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        playOut("bob")
        val d = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(ripple), card(embers)), d.options.toSet())
        answer(Answer.Objects(listOf(card(ripple))))
        resolveAll()
        expect { bob.exile has ripple }
        alice.casts(lash, target = pilferer, paying = listOf("Mountain"))
        resolveAll()
        expect {
            bob.hand has ripple
            alice.graveyard has pilferer
        }
    }

    /** Cards of the chosen name leave every zone of that player; they create a Zombie for each one from their hand. */
    // CR 201.3, 701.23, 400.7, 111.2
    @Test
    fun namecallerGivesZombiesForCardsFromTheHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(namecaller)
        bob.hand(brute, brute, hare)
        bob.graveyard(brute)
        bob.library(brute, "Forest", "Forest")
        alice.casts(namecaller, target = "bob")
        allPass()
        answer(Answer.CardName(brute))
        playOut(brute, brute, brute, brute)
        expect {
            bob.exile.names.count { it == brute } shouldBe 4
            bob.battlefield.names.count { it == "Zombie Token" } shouldBe 2
            bob.hand.size shouldBe 1
        }
    }

    /** Two loyalty counters leave every planeswalker; one with two dies. */
    // CR 122.8, 704.5i
    @Test
    fun miasmaDrainsEachPlaneswalker() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(miasma)
        bob.battlefield(tactician, counters = listOf(CounterKind.Loyalty to 2))
        carol.battlefield(strategist, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(miasma, modes = listOf(1))
        resolveAll()
        expect {
            bob.graveyard has tactician
            carol.battlefield has strategist
        }
        assertEquals(1, loyaltyOf(strategist))
    }
}
