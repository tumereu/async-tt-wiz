package arcanum.engine.sets.iko

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.setup.StartOptions
import arcanum.engine.setup.cards
import arcanum.engine.setup.startGame
import arcanum.engine.setup.table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** IKO chunk 03: companion (CR 702.139) and the companions' other abilities. */
class IkoChunk03CompanionScenariosTest {
    private val thalassor = Cards.invent("Thalassor, Depth Tyrant", "{4}{U/B}{U/B}", "Legendary Creature — Demon Kraken", """
        Companion — Your starting deck contains only cards with even mana values. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        When Thalassor enters, each player mills four cards. Put a creature card with an even mana value from among the milled cards onto the battlefield under your control.
    """.trimIndent(), "6/6")
    private val oronthal = Cards.invent("Oronthal, the Fountainhead", "{4}{R/G}", "Legendary Creature — Elemental Elk", """
        Companion — No card in your starting deck has more than one of the same mana symbol in its mana cost. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        {T}: Add {W}{U}{B}{R}{G}. This mana can't be spent to pay generic mana costs.
    """.trimIndent(), "5/5")
    private val mirevale = Cards.invent("Mirevale, the Denwarden", "{1}{G/W}{G/W}", "Legendary Creature — Cat Beast", """
        Companion — Each creature card in your starting deck is a Cat, Elemental, Nightmare, Dinosaur, or Beast card. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        Vigilance
        Each other creature you control that's a Cat, Elemental, Nightmare, Dinosaur, or Beast gets +1/+1 and has vigilance.
    """.trimIndent(), "3/2")
    private val skarrith = Cards.invent("Skarrith, the Gorepiercer", "{3}{B/R}{B/R}", "Legendary Creature — Hellion Horror", """
        Companion — Your starting deck contains only cards with odd mana values and land cards. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        If a source you control with an odd mana value would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.
    """.trimIndent(), "3/5")
    private val varnis = Cards.invent("Varnis, Cloud Wanderer", "{3}{W/U}{W/U}", "Legendary Creature — Bird Serpent", """
        Companion — Your starting deck contains at least twenty cards more than the minimum deck size. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        Flying
        When Varnis enters, exile any number of other nonland permanents you own and control. Return those cards to the battlefield at the beginning of the next end step.
    """.trimIndent(), "4/5")
    private val pelliwen = Cards.invent("Pelliwen, the Firstlight", "{1}{R/W}{R/W}", "Legendary Creature — Elemental Fox", """
        Companion — Each permanent card in your starting deck has an activated ability. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)
        Abilities you activate that aren't mana abilities cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.
        {1}, {T}: Target creature can't block this turn.
    """.trimIndent(), "3/3")

    private val scuttler = Cards.invent("Brinefin Scuttler", "{1}{U}", "Creature — Crab", "", "2/2")
    private val hulk = Cards.invent("Tidecrag Hulk", "{3}{U}", "Creature — Elemental", "", "4/4")
    private val prowler = Cards.invent("Saltmarsh Prowler", "{2}{U}", "Creature — Crab", "", "3/3")
    private val flick = Cards.invent("Sparkpip Jab", "{R}", "Instant", "Sparkpip Jab deals 2 damage to any target.")
    private val lance = Cards.invent("Scorchbolt Twinge", "{1}{R}", "Instant", "Scorchbolt Twinge deals 2 damage to any target.")
    private val gearbox = Cards.invent("Whirring Gearbox", "{2}", "Artifact", "{3}: Draw a card.")
    private val cub = Cards.invent("Thornpaw Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Twinflame Brute", "{R}{R}", "Creature — Ogre", "", "3/2")
    private val duskmane = Cards.invent("Duskmane Cat", "{1}{W}", "Creature — Cat", "", "2/2")
    private val squire = Cards.invent("Plainsfolk Squire", "{W}", "Creature — Human Soldier", "", "1/1")

    /** Whether [companion] in Alice's sideboard may be revealed with [deck] as her starting deck (CR 103.2b, 702.139a). */
    private fun offered(companion: String, deck: List<String>): Boolean {
        var offered = false
        scenario(start = table(deck, cards(emptyList(), "Island", "Island"), sideboards = mapOf(0 to listOf(companion)))) {
            startGame(StartOptions(startingPlayer = alice.id))
            offered = (pending as? Decision.ChooseObjects)?.takeIf { it.player == alice.id }?.options?.isNotEmpty() == true
        }
        return offered
    }

    // CR 702.139a, 103.2b: each condition is checked against the starting deck: even mana values (lands are 0, even)
    @Test
    fun evenManaValuesCompanionNeedsOnlyEvenCards() {
        assertTrue(offered(thalassor, cards(emptyList(), "Island", scuttler)))
        assertFalse(offered(thalassor, cards(listOf(prowler), "Island", scuttler)))
    }

    // CR 702.139a: odd mana values and land cards
    @Test
    fun oddManaValuesCompanionAllowsLands() {
        assertTrue(offered(skarrith, cards(emptyList(), "Mountain", flick)))
        assertFalse(offered(skarrith, cards(listOf(lance), "Mountain", flick)))
    }

    // CR 702.139a, 107.4: a mana symbol twice in one card's mana cost ({R}{R}) fails the condition
    @Test
    fun noRepeatedManaSymbolCompanion() {
        assertTrue(offered(oronthal, cards(emptyList(), "Forest", cub)))
        assertFalse(offered(oronthal, cards(listOf(brute), "Forest", cub)))
    }

    // CR 702.139a, 205.3m: each creature card has one of the creature types; noncreature cards don't matter
    @Test
    fun creatureTypesCompanion() {
        assertTrue(offered(mirevale, cards(listOf(flick), "Plains", duskmane)))
        assertFalse(offered(mirevale, cards(listOf(squire), "Plains", duskmane)))
    }

    // CR 702.139a, 605.1a: basic lands have activated (mana) abilities (CR 305.6); a vanilla creature card has none
    @Test
    fun activatedAbilityCompanion() {
        assertTrue(offered(pelliwen, cards(emptyList(), "Mountain", gearbox)))
        assertFalse(offered(pelliwen, cards(listOf(cub), "Mountain", gearbox)))
    }

    // CR 701.17a: each player mills four; CR 110.2a: a creature card with an even mana value from any player's milled cards enters under your
    // control; an odd one can't be chosen
    @Test
    fun thalassorTakesAnEvenCreatureFromAnyMilledCards() = scenario(players = 3) {
        alice.hand(thalassor)
        alice.library("Island", "Island", "Island", "Island")
        bob.library(prowler, "Island", scuttler, "Island")
        carol.library("Swamp", hulk, "Swamp", "Swamp")
        alice.castsWithoutCosts(thalassor)
        allPass()
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(scuttler), card(hulk)), choice.options.toSet())
        assertEquals(1, choice.min)
        alice.chooses(hulk)
        expect {
            hulk.zone shouldBe Zone.Battlefield
            hulk.controller shouldBe alice.id
            bob.graveyard has prowler
            bob.graveyard has scuttler
        }
    }

    // CR 106.6, 107.4b: Oronthal's mana pays coloured symbols only; generic mana needs other mana
    @Test
    fun oronthalManaCantPayGeneric() = scenario {
        alice.battlefield(oronthal)
        alice.hand(cub)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(cub) })
    }

    // CR 106.6, 601.2h: with a Forest for the generic mana, Oronthal's green pays {G}
    @Test
    fun oronthalPaysTheColoredPart() = scenario {
        alice.battlefield(oronthal, "Forest")
        alice.hand(cub)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(cub) })
        alice.casts(cub)
        allPass()
        expect {
            alice.battlefield has cub
            oronthal.tapped shouldBe true
            "Forest".tapped shouldBe true
        }
    }

    // CR 614.1a, 609.7: a source Skarrith's controller controls with an odd mana value deals double damage; mana value 2 doesn't
    @Test
    fun skarrithDoublesOddSourcesOnly() = scenario {
        alice.battlefield(skarrith)
        alice.hand(flick, lance)
        alice.castsWithoutCosts(flick, target = "bob")
        allPass()
        expect { bob.life shouldBe 16 }
        alice.castsWithoutCosts(lance, target = "bob")
        allPass()
        expect { bob.life shouldBe 14 }
    }

    // CR 614.1a: an opponent's source with an odd mana value isn't doubled ("a source you control")
    @Test
    fun skarrithDoublesOnlyItsControllersSources() = scenario {
        alice.battlefield(skarrith)
        bob.hand(flick)
        turn(active = bob)
        bob.castsWithoutCosts(flick, target = "alice")
        allPass()
        expect { alice.life shouldBe 18 }
    }

    // CR 603.7, 400.7: any number of your other nonland permanents are exiled, chosen as it resolves, and return at the next end step;
    // a land or an opponent's permanent can't be chosen
    @Test
    fun varnisBlinksChosenPermanentsUntilTheEndStep() = scenario {
        alice.battlefield("Plains", scuttler, gearbox)
        alice.hand(varnis)
        bob.battlefield(cub)
        alice.castsWithoutCosts(varnis)
        allPass()
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(scuttler), card(gearbox)), choice.options.toSet())
        alice.chooses(scuttler, gearbox)
        expect {
            alice.exile has scuttler
            alice.exile has gearbox
        }
        advanceTo(TurnStep.End)
        allPass()
        expect {
            alice.battlefield has scuttler
            alice.battlefield has gearbox
            varnis.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2f, 118.7, 602.2b: abilities Pelliwen's controller activates cost {2} less, never below one mana; an opponent's don't
    @Test
    fun pelliwenReducesYourActivationsToOneMana() = scenario {
        alice.battlefield(pelliwen, gearbox, "Mountain", "Mountain")
        alice.library("Island", "Island")
        bob.battlefield(cub)
        // Alice's {3} costs {1}
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(gearbox) })
        alice.activates(gearbox)
        expect { (card("Mountain", 0).tapped != card("Mountain", 1).tapped) shouldBe true }
        allPass()
        expect { alice.hand has "Island" }
        // {1}, {T} stays {1}: no reduction below one mana
        alice.activates(pelliwen, target = cub)
        expect {
            card("Mountain", 0).tapped shouldBe true
            card("Mountain", 1).tapped shouldBe true
        }
    }

    // CR 601.2f: "abilities you activate": an opponent's abilities cost what they cost
    @Test
    fun pelliwenDoesntReduceAnOpponentsActivations() = scenario {
        alice.battlefield(pelliwen)
        bob.battlefield(gearbox, "Swamp", "Swamp")
        turn(active = bob)
        assertEquals(bob.id, state.priority.holder)
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.Activate>().none { it.source == card(gearbox) })
    }
}
