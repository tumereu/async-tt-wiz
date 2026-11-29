package arcanum.engine.sets.mid

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** MID chunk 08: what the engine hadn't played among the investigate, mill and scry cards: the destroyed permanent's controller investigating,
 * a trigger on creatures dying or milled from any library, mana only for spells cast from your graveyard, a back face that becomes a copy of a
 * card the front face exiled, scry only if a player was dealt the damage, a sacrifice cost that offers only your own creatures. Invented names
 * carry the oracle text of the real cards. */
class MidChunk08InvestigateMillScryScenariosTest {
    private val vanishing = Cards.invent("Fated Vanishing", "{1}{W}", "Instant",
        "Destroy target creature or planeswalker. Its controller investigates. (They create a Clue token. It's an artifact with \"{2}, Sacrifice this token: Draw a card.\")")
    private val mastiff = Cards.invent("Dreadmastiff", "{4}{B}{B}", "Creature — Demon Dog", """
        When this creature enters, mill three cards. (Put the top three cards of your library into your graveyard.)
        Whenever a creature dies or a creature card is put into a graveyard from a library, each opponent loses 1 life.
    """.trimIndent(), "6/6")
    private val master = Cards.invent("Master of the Forsaken", "{4}{B}{B}", "Creature — Demon", """
        Flying, trample
        {B}, Sacrifice another creature: Target player mills three cards.
        Pay 1 life: Add {C}. Spend this mana only to cast a spell from your graveyard.
    """.trimIndent(), "6/6")
    private val ludovan = Cards.inventFaces("Transform",
        face("Ludovan, Necrosavant", "{U}{B}", "Legendary Creature — Human Wizard", """
            Whenever Ludovan enters or attacks, mill a card.
            {X}{U}{U}{B}{B}, Exile X creature cards from your graveyard: Transform Ludovan. X can't be 0. Activate only as a sorcery.
        """.trimIndent(), "2/3", null, null),
        face("Olgar, Ludovan's Folly", null, "Legendary Creature — Zombie",
            "As this creature transforms into Olgar, Ludovan's Folly, it becomes a copy of a creature card exiled with it, except its name is Olgar, Ludovan's Folly, it's 4/4, and it's a legendary blue and black Zombie in addition to its other colors and types. Put a number of +1/+1 counters on Olgar equal to the number of creature cards exiled with it.",
            "4/4", null, "UB"))
    private val sprout = Cards.inventFaces("Transform",
        face("Gravecap Sprout", "{G}", "Creature — Fungus",
            "At the beginning of your upkeep, mill a card. Then if there are three or more creature cards in your graveyard, transform this creature. (To mill a card, put the top card of your library into your graveyard.)",
            "1/1", null, null),
        face("Gravecap Brute", null, "Creature — Fungus Horror",
            "At the beginning of your upkeep, you may exile a card from a graveyard. If a creature card was exiled this way, put a +1/+1 counter on this creature.",
            "3/3", null, "G"))
    private val toy = Cards.invent("Toy with Flames", "{R}", "Instant",
        "Toy with Flames deals 2 damage to any target. If a player is dealt damage this way, scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val adept = Cards.invent("Fleshcarver Adept", "{W}{B}", "Creature — Human Assassin", """
        Whenever you sacrifice another creature, you gain 1 life and scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        {1}, Sacrifice another creature: This creature gets +2/+2 until end of turn.
    """.trimIndent(), "2/2")
    private val wolf = Cards.invent("Gloamfen Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val hound = Cards.invent("Gloamfen Hound", "{1}{B}", "Creature — Dog", "", "2/1")
    private val stalker = Cards.invent("Gloamfen Stalker", "{2}{G}", "Creature — Spider", "Reach\nDeathtouch", "1/3")
    private val bolt = Cards.invent("Gloamfen Bolt", "{R}", "Instant", "Gloamfen Bolt deals 3 damage to target creature.")
    private val echo = Cards.invent("Gloamfen Echo", "{1}{B}", "Sorcery", "Draw a card.\nFlashback {1} (You may cast this card from your graveyard for its flashback cost. Then exile it.)")
    private val rumor = Cards.invent("Gloamfen Rumor", "{1}", "Sorcery", "Draw a card.")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face
    private fun Scenario.libraries() { alice.library("Swamp", "Swamp", "Swamp", "Swamp"); bob.library("Swamp", "Swamp", "Swamp", "Swamp") }

    // CR 701.16a, 608.2h: the destroyed creature's controller (carol, of 3 players) creates the Clue, not the caster
    @Test
    fun theDestroyedCreaturesControllerInvestigates() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        carol.battlefield(wolf)
        alice.hand(vanishing)
        alice.casts(vanishing, target = wolf)
        resolveAll()
        val clues = tokens("Clue Token")
        assertEquals(1, clues.size)
        expect {
            wolf.zone shouldBe Zone.Graveyard
            CardRef(clues.single(), "Clue Token").controller shouldBe carol.id
        }
    }

    // CR 701.17a, 603.2: each creature card milled from the library is its own event (the land isn't one); CR 700.4: a creature dying is the
    // other; each opponent (bob and carol) loses 1 life for each
    @Test
    fun milledCreatureCardsAndDyingCreaturesDrainEachOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        alice.library(wolf, "Forest", hound, "Swamp")
        alice.hand(mastiff, bolt)
        bob.battlefield(stalker)
        alice.casts(mastiff)
        resolveAll()
        expect {
            alice.graveyard.size shouldBe 3
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.life shouldBe 20
        }
        alice.casts(bolt, target = stalker)
        resolveAll()
        expect {
            stalker.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
            carol.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // CR 701.17a: a creature card milled from an opponent's library counts too ("a graveyard from a library"); CR 700.4: a sacrificed creature
    // dies
    @Test
    fun aCreatureCardMilledFromAnOpponentsLibraryDrains() = scenario {
        alice.battlefield(mastiff, master, wolf, "Swamp")
        bob.library(hound, "Swamp", "Swamp", "Swamp")
        alice.activates(master, ability = 0, target = "bob", choosing = listOf(wolf))
        resolveAll()
        expect {
            wolf.zone shouldBe Zone.Graveyard
            hound.zone shouldBe Zone.Graveyard
            bob.life shouldBe 18
        }
    }

    // CR 106.6, 601.2a: the {C} pays for a spell cast from your graveyard (flashback, CR 702.34a)
    @Test
    fun graveyardManaPaysForAFlashbackSpell() = scenario {
        libraries()
        alice.battlefield(master)
        alice.graveyard(echo)
        alice.activates(master, ability = 1)
        expect { alice.life shouldBe 19 }
        alice.casts(echo)
        resolveAll()
        expect {
            echo.zone shouldBe Zone.Exile
            alice.hand.size shouldBe 1
        }
    }

    // CR 106.6: it can't pay for a spell cast from the hand
    @Test
    fun graveyardManaCantPayForASpellFromTheHand() = scenario {
        libraries()
        alice.battlefield(master)
        alice.hand(rumor)
        alice.activates(master, ability = 1)
        perform(Input.Cast(alice.id, card(rumor)))
        val pay = decision<Decision.ManaPayment>()
        assertTrue(pay.options.none { it is ManaUse.Pool })
    }

    // CR 607.1b, 607.2a: the cards the front face's cost exiled are "exiled with it" on the back face (the same object, CR 712.15); CR 701.27i:
    // as it transforms it becomes a copy of the chosen one (its abilities, colour and creature type), except its name, 4/4, legendary, blue and
    // black and a Zombie in addition (CR 707.9b), with a +1/+1 counter for each creature card exiled with it
    @Test
    fun olgarBecomesACopyOfACardTheFrontFaceExiled() = scenario {
        libraries()
        alice.battlefield(ludovan, "Island", "Island", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(stalker, wolf)
        alice.activates(ludovan, ability = 0, x = 2, choosing = listOf(stalker, wolf))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(stalker)
        resolveAll()
        assertEquals(1, face(ludovan))
        expect {
            stalker.zone shouldBe Zone.Exile
            wolf.zone shouldBe Zone.Exile
            ludovan.power shouldBe 6
            ludovan.toughness shouldBe 6
            ludovan hasKeyword Keyword.Reach.kind
            ludovan hasKeyword Keyword.Deathtouch.kind
            ludovan.colors.toSet() shouldBe setOf(Color.Green, Color.Blue, Color.Black)
            ludovan.subtypes.toSet() shouldBe setOf(Subtype("Spider"), Subtype("Zombie"))
            ludovan.types shouldBe listOf(CardType.Creature)
            ludovan.view.characteristics!!.name shouldBe "Olgar, Ludovan's Folly"
            ludovan.view.characteristics!!.supertypes shouldBe listOf(Supertype.Legendary)
        }
    }

    // CR 107.3: X can't be 0
    @Test
    fun ludovanCantTransformForXZero() = scenario {
        libraries()
        alice.battlefield(ludovan, "Island", "Island", "Swamp", "Swamp")
        alice.graveyard(stalker)
        assertFails { alice.activates(ludovan, ability = 0, x = 0) }
    }

    // CR 701.17a, 608.2c: the creature card milled at upkeep is the third, so the Sprout transforms (CR 701.27a)
    @Test
    fun theSproutTransformsOnceThreeCreatureCardsAreInTheGraveyard() = scenario {
        alice.battlefield(sprout)
        alice.graveyard(wolf, hound)
        alice.library(stalker, "Forest", "Forest", "Forest")
        bob.library("Swamp", "Swamp", "Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, face(sprout))
        expect {
            stalker.zone shouldBe Zone.Graveyard
            sprout.power shouldBe 3
        }
    }

    // CR 406.1, 400.7: the Brute exiles an opponent's creature card and grows; a land exiled this way gives nothing
    @Test
    fun theBruteGrowsOnlyFromACreatureCard() = scenario {
        alice.battlefield(sprout)
        backFaceUp(sprout)
        bob.graveyard(wolf, "Forest")
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.library("Swamp", "Swamp", "Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        alice.chooses(wolf)
        resolveAll()
        expect {
            wolf.zone shouldBe Zone.Exile
            sprout.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        expect { sprout.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
    }

    // CR 120.1, 701.22a: damage to a player lets its caster scry (the top card goes to the bottom)
    @Test
    fun scriesWhenAPlayerIsDealtTheDamage() = scenario {
        alice.battlefield("Mountain")
        alice.library("Island", "Forest")
        alice.hand(toy)
        alice.casts(toy, target = "bob")
        resolveAll()
        alice.chooses("Island")
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.library.names.first() shouldBe "Forest"
        }
    }

    // CR 120.1: damage to a creature lets nobody scry
    @Test
    fun noScryWhenACreatureIsDealtTheDamage() = scenario {
        alice.battlefield("Mountain")
        alice.library("Island", "Forest")
        bob.battlefield(wolf)
        alice.hand(toy)
        alice.casts(toy, target = wolf)
        resolveAll()
        expect {
            wolf.zone shouldBe Zone.Graveyard
            toy.zone shouldBe Zone.Graveyard
            alice.library.names.first() shouldBe "Island"
        }
        assertEquals(null, pending)
    }

    // CR 701.21a: the cost sacrifices only a creature its controller controls (the audit's missing control filter is implied by sacrifice):
    // the opponent's creature isn't taken, the only legal one is
    @Test
    fun theAdeptSacrificesOnlyItsControllersCreatures() = scenario {
        alice.battlefield(adept, wolf, "Plains")
        alice.library("Island")
        bob.battlefield(hound)
        alice.activates(adept, ability = 0, choosing = listOf(hound))
        paySuggested()
        resolveAll()
        expect {
            hound.zone shouldBe Zone.Battlefield
            wolf.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.21a, 603.2: sacrificing another creature for the cost triggers the life gain and scry; the pump lasts the turn
    @Test
    fun sacrificingForTheCostGainsLifeAndPumps() = scenario {
        alice.battlefield(adept, wolf, "Plains")
        alice.library("Island")
        alice.activates(adept, ability = 0, choosing = listOf(wolf))
        paySuggested()
        resolveAll()
        // the scry keeps the top card
        answer(Answer.Objects(emptyList()))
        resolveAll()
        expect {
            wolf.zone shouldBe Zone.Graveyard
            alice.life shouldBe 21
            adept.power shouldBe 4
            adept.toughness shouldBe 4
        }
    }
}
