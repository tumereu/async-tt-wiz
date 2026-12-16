package arcanum.engine.sets.iko

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.setup.StartOptions
import arcanum.engine.setup.startGame
import arcanum.engine.setup.table
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** IKO fixes: copy exceptions that set a characteristic don't copy the characteristic-defining abilities defining it (CR 707.9d);
 * companion conditions on the starting deck as a whole (CR 702.139a). */
class IkoFixesScenariosTest {
    private val revenge = Cards.invent("IkoFix Vengeance of the Brood", "{2}{R}{W}{B}", "Enchantment",
        "At the beginning of combat on your turn, exile target red, white, or black creature card from your graveyard. Create a token that's a copy of that card, except it's 1/1. It gains haste until your next turn.")
    private val handHorror = Cards.invent("IkoFix Hoarding Horror", "{3}{B}", "Creature — Horror",
        "This creature's power and toughness are each equal to the number of cards in your hand.", "*/*")
    private val drone = Cards.invent("IkoFix Shapeless Drone", "{2}{U}", "Creature — Shapeshifter", """
        Devoid
        Changeling
    """.trimIndent(), "3/3")
    private val insectCopy = Cards.invent("IkoFix Swarm Mirror", "{1}{B}{G}", "Sorcery",
        "Create a token that's a copy of target creature you control, except it's a 1/1 black and green Insect.")
    private val spiritCopy = Cards.invent("IkoFix Spirit Mirror", "{1}{W}", "Sorcery",
        "Create a token that's a copy of target creature you control, except it's a 1/1 white Spirit creature with flying in addition to its other types.")
    private val bear = Cards.invent("IkoFix Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val mimic = Cards.invent("IkoFix Lazotep Mimic", "{5}{U}", "Creature — Zombie",
        "You may have this creature enter as a copy of a creature card in a graveyard, except it's a 4/4 black Zombie in addition to its other colors and types.", "0/0")

    private val reminder = "(If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)"
    private val sizeCompanion = Cards.invent("IkoFix Roaming Leviathan", "{3}{W/U}{W/U}", "Legendary Creature — Bird Serpent",
        "Companion — Your starting deck contains at least twenty cards more than the minimum deck size. $reminder", "4/5")
    private val namesCompanion = Cards.invent("IkoFix Singular Otter", "{1}{U/R}{U/R}", "Legendary Creature — Elemental Otter",
        "Companion — Each nonland card in your starting deck has a different name. $reminder", "3/2")
    private val typeCompanion = Cards.invent("IkoFix Hoarding Ooze", "{2}{B/G}{B/G}", "Legendary Creature — Ooze",
        "Companion — Each nonland card in your starting deck shares a card type. $reminder", "4/5")
    private val wolf = Cards.invent("IkoFix Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val golem = Cards.invent("IkoFix Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val trinket = Cards.invent("IkoFix Trinket", "{1}", "Artifact", "{1}, {T}: You gain 1 life.")
    private val jolt = Cards.invent("IkoFix Jolt", "{R}", "Instant", "IkoFix Jolt deals 1 damage to any target.")

    /** Whether [companion] in Alice's sideboard may be revealed with [deck] as her starting deck (CR 103.2b, 702.139a). */
    private fun offered(companion: String, deck: List<String>, minimumDeckSize: Int? = null): Boolean {
        var offered = false
        scenario(start = table(deck, List(40) { "Island" }, sideboards = mapOf(0 to listOf(companion)))) {
            startGame(StartOptions(startingPlayer = alice.id, minimumDeckSize = minimumDeckSize))
            offered = (pending as? Decision.ChooseObjects)?.takeIf { it.player == alice.id }?.options?.isNotEmpty() == true
        }
        return offered
    }

    // CR 702.139a, 100.2b: twenty cards more than the format's minimum deck size (40 in limited play); not given, it's the player's to know
    @Test
    fun deckSizeCompanionCountsFromTheMinimumDeckSize() {
        assertFalse(offered(sizeCompanion, List(59) { "Island" }, minimumDeckSize = 40))
        assertTrue(offered(sizeCompanion, List(60) { "Island" }, minimumDeckSize = 40))
        assertFalse(offered(sizeCompanion, List(60) { "Island" }, minimumDeckSize = 60))
        assertTrue(offered(sizeCompanion, List(40) { "Island" }))
    }

    // CR 702.139a, 201.2: no two nonland cards share a name; lands may repeat
    @Test
    fun differentNamesCompanionAllowsRepeatedLandsOnly() {
        assertTrue(offered(namesCompanion, List(20) { "Island" } + listOf(wolf, golem, jolt)))
        assertFalse(offered(namesCompanion, List(20) { "Island" } + listOf(wolf, golem, wolf)))
    }

    // CR 702.139a, 205.2a: one card type all the nonland cards share (an artifact creature shares with a creature and with an
    // artifact, but those two share none); lands don't count
    @Test
    fun sharedCardTypeCompanionNeedsOneTypeCommonToAll() {
        assertTrue(offered(typeCompanion, List(20) { "Island" } + listOf(wolf, golem, wolf)))
        assertTrue(offered(typeCompanion, List(20) { "Island" } + listOf(trinket, golem)))
        assertFalse(offered(typeCompanion, List(20) { "Island" } + listOf(wolf, golem, trinket)))
        assertFalse(offered(typeCompanion, List(20) { "Island" } + listOf(wolf, jolt)))
    }

    private fun Scenario.theCopy(name: String): CardRef {
        val tokens = state.battlefield.filter { state.obj(it)?.let { o -> nameOf(o) } == name && state.obj(it)?.token == true }
        check(tokens.size == 1) { "one copy token of $name expected: $tokens" }
        return CardRef(tokens.single(), "the copy")
    }

    // CR 707.9d: "except it's 1/1" provides power and toughness, so the copied card's characteristic-defining ability that
    // defines them isn't copied (the token is 1/1, not the number of cards in hand)
    @Test
    fun oneOneCopyDoesntCopyAPowerToughnessDefiningAbility() = scenario {
        alice.battlefield(revenge)
        alice.graveyard(handHorror)
        alice.hand(bear, "Forest", "Forest")
        bob.library("Forest", "Forest")
        alice.library("Forest", "Forest")
        advanceTo(TurnStep.BeginningOfCombat)
        targetsIfAsked(handHorror)
        resolveAll()
        expect {
            handHorror.zone shouldBe Zone.Battlefield
            handHorror.power shouldBe 1
            handHorror.toughness shouldBe 1
        }
    }

    // CR 707.9d: "it's a 1/1 black and green Insect" provides colours and subtypes, so devoid (a colour-defining ability, CR 702.114a)
    // and changeling (a subtype-defining one, CR 702.73a) aren't copied: the copy is black and green and only an Insect
    @Test
    fun insectCopyDoesntCopyColorOrSubtypeDefiningAbilities() = scenario {
        alice.battlefield(drone, "Swamp", "Forest", "Forest")
        alice.hand(insectCopy)
        alice.casts(insectCopy, target = drone)
        resolveAll()
        expect {
            val copy = theCopy(drone)
            copy.power shouldBe 1
            copy.toughness shouldBe 1
            copy.colors shouldBe listOf(Color.Black, Color.Green)
            copy.subtypes shouldBe listOf(Subtype("Insect"))
            copy.view.characteristics?.allCreatureTypes shouldBe false
            // the original keeps both
            drone.colors shouldBe emptyList()
            drone.view.characteristics?.allCreatureTypes shouldBe true
        }
    }

    // CR 707.9d: a white Spirit "in addition to its other types": the colour is provided (devoid isn't copied), but the types are
    // added, so changeling is copied and the copy still has every creature type
    @Test
    fun spiritInAdditionKeepsChangelingButNotDevoid() = scenario {
        alice.battlefield(drone, "Plains", "Plains")
        alice.hand(spiritCopy)
        alice.casts(spiritCopy, target = drone)
        resolveAll()
        expect {
            val copy = theCopy(drone)
            copy.colors shouldBe listOf(Color.White)
            copy.types shouldBe listOf(CardType.Creature)
            (Subtype("Spirit") in copy.subtypes) shouldBe true
            copy.view.characteristics?.allCreatureTypes shouldBe true
        }
    }

    // CR 707.9d: "black ... in addition to its other colors" still provides the colour (the rule's exception is only for types added
    // "in addition to its other types"), so devoid isn't copied and the copy is its mana cost's blue and black; the Zombie type is
    // added, so changeling is copied
    @Test
    fun blackInAdditionToItsOtherColorsDoesntCopyDevoid() = scenario {
        alice.graveyard(drone)
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        resolve()
        alice.chooses(drone)
        settle()
        expect {
            card(mimic).power shouldBe 4
            card(mimic).colors shouldBe listOf(Color.Blue, Color.Black)
            (Subtype("Zombie") in card(mimic).subtypes) shouldBe true
            card(mimic).view.characteristics?.allCreatureTypes shouldBe true
        }
    }
}
