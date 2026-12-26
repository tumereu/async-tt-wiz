package arcanum.engine.decision

import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A choice "from among" a group of cards lists the group's cards it can't choose ([Decision.ChooseObjects.others]), so a host
 * can show the whole group with the choice: the cards revealed, looked at, exiled or milled just before. The invented cards carry
 * the oracle wording of Squad Rallier's look, a reveal of the same shape, Light Up the Stage's kin's "choose one of them", a mill of
 * the same shape.
 * (ATW shows them under "Other cards", STK-224.)
 */
class ChoiceAmongOthersTest {
    private val reveal = Cards.invent("Ember Unveiling", "{0}", "Sorcery",
        "Reveal the top four cards of your library. You may put a creature card from among them into your hand. Put the rest on the bottom of your library in a random order.")
    private val look = Cards.invent("Ember Glimpse", "{0}", "Sorcery",
        "Look at the top four cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.")
    private val exile = Cards.invent("Ember Excavation", "{0}", "Sorcery",
        "Exile the top three cards of your library. Choose one of them. You may play that card this turn.")
    private val mill = Cards.invent("Ember Sifting", "{0}", "Sorcery",
        "Mill four cards. You may put a creature card from among them into your hand.")
    private val sweep = Cards.invent("Rift Sweep", "{0}", "Sorcery", "Each player exiles cards from the top of their library until they " +
        "exile a nonland card. You may cast any number of spells from among the nonland cards exiled this way without paying their mana costs.")
    private val discard = Cards.invent("Ember Purge", "{0}", "Sorcery", "Discard a card.")
    private val bear = Cards.invent("Gray Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val knight = Cards.invent("Pale Knight", "{1}{W}", "Creature — Human Knight", "", "2/2")

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    /** The open choice of cards, with its options and other cards by name. */
    private fun Scenario.choice(): Triple<Decision.ChooseObjects, List<String?>, List<String?>> {
        val d = assertIs<Decision.ChooseObjects>(pending, "a choice of cards")
        fun names(ids: List<arcanum.engine.state.ObjectId>) = ids.map { id -> state.obj(id)?.let { nameOf(it) } }
        return Triple(d, names(d.options), names(d.others))
    }

    @Test
    fun aRevealThenChooseListsTheRevealedCardsItCantChoose() = scenario {
        alice.library(bear, "Forest", knight, "Swamp", "Island")
        alice.hand(reveal)
        alice.casts(reveal)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(setOf(bear, knight), options.toSet())
        assertEquals(setOf("Forest", "Swamp"), others.toSet())
        alice.chooses(knight)
        resolveAll()
        expect { alice.hand has knight }
    }

    @Test
    fun aLookThenChooseListsTheLookedAtCardsItCantChoose() = scenario {
        alice.library("Forest", bear, "Swamp", "Plains", "Island")
        alice.hand(look)
        alice.casts(look)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(listOf<String?>(bear), options)
        assertEquals(setOf("Forest", "Swamp", "Plains"), others.toSet())
    }

    @Test
    fun anExileThenChooseAnyOfThemListsNoOtherCards() = scenario {
        alice.library("Forest", bear, "Swamp", "Island")
        alice.hand(exile)
        alice.casts(exile)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(setOf("Forest", bear, "Swamp"), options.toSet())
        assertTrue(others.isEmpty(), "every exiled card may be chosen: $others")
    }

    @Test
    fun aMillThenChooseListsTheMilledCardsItCantChoose() = scenario {
        alice.library("Forest", bear, "Swamp", "Plains", "Island")
        alice.hand(mill)
        alice.casts(mill)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(listOf<String?>(bear), options)
        assertEquals(setOf("Forest", "Swamp", "Plains"), others.toSet())
    }

    @Test
    fun aChoiceFromAZoneListsNoOtherCards() = scenario {
        alice.library("Island", "Island")
        alice.hand(discard, bear, "Forest")
        alice.casts(discard)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(setOf(bear, "Forest"), options.toSet())
        assertTrue(others.isEmpty(), "no group chosen from: $others")
    }

    // CR 101.4, 406.3 (an Etali-like "each player exiles … until they exile a nonland card. You may cast … from among the nonland cards
    // exiled this way"): the choice is among every card exiled this way, so the lands exiled before each nonland card are its other cards
    @Test
    fun anExileUntilANonlandCardListsTheLandsExiledBeforeIt() = scenario {
        alice.library("Forest", "Swamp", bear, "Island")
        bob.library("Plains", knight, "Mountain")
        alice.hand(sweep)
        alice.casts(sweep)
        resolveAll()
        val (_, options, others) = choice()
        assertEquals(setOf(bear, knight), options.toSet())
        assertEquals(setOf("Forest", "Swamp", "Plains"), others.toSet())
        alice.chooses(knight)
        resolveAll()
        expect { knight.controller shouldBe alice.id }
    }

    private val conjuring = Cards.invent("Ember Conjuring", "{0}", "Sorcery", "Exile the top six cards of your library. You may cast up to two sorcery spells " +
        "with mana value 3 or less from among them without paying their mana costs. Put the exiled cards not cast this way on the bottom of your library in a random order.")
    private val lesson = Cards.invent("Ember Lesson", "{1}{R}", "Sorcery", "You gain 2 life.")
    private val treatise = Cards.invent("Ember Treatise", "{4}{R}", "Sorcery", "You gain 5 life.")

    // CR 608.2g, 601.3e: which of the exiled cards to cast is a choice from among them too, asked in the card's words
    @Test
    fun aCastFromAmongListsTheCardsThatCantBeCast() = scenario {
        alice.library("Forest", lesson, bear, treatise, "Swamp", knight, "Island")
        alice.hand(conjuring)
        alice.casts(conjuring)
        resolveAll()
        val (d, options, others) = choice()
        assertTrue(d.among)
        assertEquals("You may cast up to two sorcery spells with mana value 3 or less from among them without paying their mana costs.", d.text)
        assertEquals(listOf<String?>(lesson), options)
        assertEquals(setOf("Forest", bear, treatise, "Swamp", knight), others.toSet())
        alice.chooses(lesson)
        resolveAll()
        expect { alice.life shouldBe 22 }
        assertTrue(chosenWithoutAsking().isEmpty(), "one choice, asked")
    }

    // CR 609.3, 608.2g: none of the exiled cards can be cast: nothing is asked, and the empty choice is recorded with all of them
    @Test
    fun aGroupWithNothingToCastIsRecordedAsAnEmptyChoice() = scenario {
        alice.library("Forest", treatise, bear, "Swamp", knight, "Plains", "Island")
        alice.hand(conjuring)
        alice.casts(conjuring)
        resolveAll()
        assertEquals(null, pending)
        val chosen = chosenWithoutAsking().single()
        assertTrue(chosen.chosen.isEmpty() && chosen.options.isEmpty())
        assertEquals(setOf<String?>("Forest", treatise, bear, "Swamp", knight, "Plains"), names(chosen.others).toSet())
    }

    // ---- One combination: chosen without asking (CR 609.3), and recorded for the hosts

    private val inquisition = Cards.invent("Ember Inquisition", "{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it with mana value 2 or less. That player discards that card.")
    private val ogre = Cards.invent("Hulking Emberbrute", "{3}{R}{R}", "Creature — Ogre", "", "5/5")
    private val pup = Cards.invent("Ember Pup", "{R}", "Creature — Dog", "", "1/1")
    private val mayMill = Cards.invent("Ember Gleaning", "{0}", "Sorcery",
        "Mill four cards. You may put a creature card from among them into your hand.")

    /** "Ember Inquisition" with its choice of two cards instead of one ("You choose two nonland cards from it …", written in the
     * model: the parser reads no such wording). */
    private val doubleInquisition: String by lazy {
        val base = Cards.definition(inquisition)
        Cards.define("Ember Double Inquisition", base.copy(faces = base.faces.map { face ->
            face.copy(name = "Ember Double Inquisition", abilities = face.abilities.map { ability ->
                val spell = ability as arcanum.api.Ability.Spell
                spell.copy(instructions = spell.instructions.copy(steps = spell.instructions.steps.map { step ->
                    val choice = (step as? arcanum.api.Step.Choose)?.choice as? arcanum.api.Choice.Objects
                    if (choice == null) step else step.copy(choice = choice.copy(min = arcanum.api.Value.Fixed(2), max = arcanum.api.Value.Fixed(2)))
                }))
            })
        }))
    }

    /** The choices made without asking so far. */
    private fun Scenario.chosenWithoutAsking() = applied.mapNotNull {
        (it as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.ChosenWithoutAsking
    }

    /** The names of [ids]' cards, wherever they are now (a discarded card is a new object, CR 400.7). */
    private fun Scenario.names(ids: List<arcanum.engine.state.ObjectId>) = ids.map { id ->
        state.objects.values.firstOrNull { it.card == (id as? arcanum.engine.state.ObjectId.Card)?.card }?.let { nameOf(it) }
    }

    // CR 609.3: of the revealed hand only one card can be chosen (Gray Wolf; the Ogre's mana value is too high, the Forest is a land):
    // that one combination is chosen without asking, recorded with the cards that could be chosen and the hand's other cards
    @Test
    fun theOnlyLegalCardIsChosenWithoutAskingAndRecorded() = scenario {
        bob.hand(bear, ogre, "Forest")
        alice.hand(inquisition)
        alice.battlefield("Swamp")
        alice.casts(inquisition, target = "bob")
        resolveAll()
        assertEquals(null, pending, "nothing asked")
        expect { bob.graveyard has bear }
        val chosen = chosenWithoutAsking().single()
        assertEquals(alice.id, chosen.player)
        assertEquals(listOf<String?>(bear), names(chosen.chosen))
        assertEquals(listOf<String?>(bear), names(chosen.options))
        assertEquals(setOf<String?>(ogre, "Forest"), names(chosen.others).toSet())
    }

    // CR 609.3: "choose two" with exactly two cards that can be chosen is one combination, both of them: chosen without asking
    @Test
    fun choosingTwoOfExactlyTwoIsOneCombinationChosenWithoutAsking() = scenario {
        bob.hand(bear, knight, ogre)
        alice.hand(doubleInquisition)
        alice.battlefield("Swamp")
        alice.casts(doubleInquisition, target = "bob")
        resolveAll()
        assertEquals(null, pending, "nothing asked")
        expect { bob.graveyard has bear; bob.graveyard has knight }
        assertEquals(setOf<String?>(bear, knight), names(chosenWithoutAsking().single().chosen).toSet())
    }

    // CR 609.3: "choose two" of three that can be chosen leaves three combinations: asked, the group marked as one chosen from among
    @Test
    fun choosingTwoOfThreeIsAsked() = scenario {
        bob.hand(bear, knight, pup, "Island")
        alice.hand(doubleInquisition)
        alice.battlefield("Swamp")
        alice.casts(doubleInquisition, target = "bob")
        resolveAll()
        val (d, options, others) = choice()
        assertTrue(d.among, "a choice from among the revealed hand")
        assertEquals(2, d.min)
        assertEquals(3, options.size)
        assertEquals(listOf<String?>("Island"), others)
        assertTrue(chosenWithoutAsking().isEmpty())
    }

    // CR 609.3: "you may put a creature card from among them" with one creature milled is two combinations (it, or none): asked
    @Test
    fun aMayWithOneLegalCardIsStillAsked() = scenario {
        alice.library("Forest", bear, "Swamp", "Plains", "Island")
        alice.hand(mayMill)
        alice.casts(mayMill)
        resolveAll()
        val (d, options, _) = choice()
        assertEquals(0, d.min)
        assertEquals(listOf<String?>(bear), options)
        assertTrue(d.among)
        assertTrue(chosenWithoutAsking().isEmpty(), "nothing chosen without asking")
    }

    // CR 609.3: nothing in the group can be chosen (no creature milled): nothing is asked, and the empty choice is recorded with
    // every card of the group as another card
    @Test
    fun aGroupWithNothingToChooseIsRecordedAsAnEmptyChoice() = scenario {
        alice.library("Forest", "Swamp", "Plains", "Island", "Island")
        alice.hand(mayMill)
        alice.casts(mayMill)
        resolveAll()
        assertEquals(null, pending)
        val chosen = chosenWithoutAsking().single()
        assertTrue(chosen.chosen.isEmpty() && chosen.options.isEmpty())
        assertEquals(setOf<String?>("Forest", "Swamp", "Plains", "Island"), names(chosen.others).toSet())
    }

    // A choice from a zone (not from among a group) made without asking records nothing: only group choices are shown by hosts
    @Test
    fun aForcedChoiceFromAZoneRecordsNothing() = scenario {
        alice.library("Island", "Island")
        alice.hand(discard, bear)
        alice.casts(discard)
        resolveAll()
        expect { alice.graveyard has bear }
        assertTrue(chosenWithoutAsking().isEmpty())
    }
}
