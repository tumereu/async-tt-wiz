package arcanum.engine.sets.jou

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.GameState
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU chunk 05a: the Gods of Thalvorn's cycle (unspent mana kept as colorless, a creature returned unless a target opponent pays, a token for a card's owner), a search that
 * depends on the card exiled, a revealed card's mana value as damage, and an attack condition. */
class JouChunk05aGodsAndConditionsScenariosTest {
    private val thalvorn = Cards.invent("Thalvorn, God of Far Edges", "{3}{G}{U}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to green and blue is less than seven, Thalvorn isn't a creature.
        You have no maximum hand size.
        If you would lose unspent mana, that mana becomes colorless instead.
    """, "4/7")
    private val ashmane = Cards.invent("Ashmane, the Kindled Sky", "{3}{R}{R}", "Creature — Dragon", "If you would lose unspent mana, that mana becomes red instead.", "4/4")
    private val oskarrin = Cards.invent("Oskarrin, God of Ferries", "{1}{W}{B}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to white and black is less than seven, Oskarrin isn't a creature.
        Whenever another creature you own dies, return it to your hand unless target opponent pays 3 life.
    """, "5/4")
    private val velassa = Cards.invent("Velassa, God of Venoms", "{1}{B}{G}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to black and green is less than seven, Velassa isn't a creature.
        {B}{G}: Exile target creature card from a graveyard. Its owner creates a 1/1 black and green Snake enchantment creature token with deathtouch.
    """, "5/5")
    private val octopus = Cards.invent("Shrinebreaker Octopus", "{5}{U}", "Creature — Octopus",
        "This creature can't attack unless defending player controls an enchantment or an enchanted permanent.", "5/5")
    private val unmake = Cards.invent("Unmake the Divine", "{1}{W}", "Instant",
        "Exile target enchantment. If the exiled card is a God card, search its controller's graveyard, hand, and library for any number of cards with the same name as that card and exile them. Then that player shuffles.")
    private val riddle = Cards.invent("Riddle of Embers", "{3}{R}{R}", "Instant",
        "Choose any target. Scry 3, then reveal the top card of your library. Riddle of Embers deals damage equal to that card's mana value to that permanent or player.")
    private val acolyte = Cards.invent("Acolyte of Switched Pages", "{U}{B}", "Creature — Human Rogue",
        "Inspired — Whenever this creature becomes untapped, you may discard a nonland card. If you do, search your library for a card with the same mana value as that card, reveal it, put it into your hand, then shuffle.", "1/3")
    private val shackle = Cards.invent("Ropewalk Shackle", "{W}", "Enchantment — Aura", "Enchant creature")
    private val mail = Cards.invent("Gilded Votary Mail", "{1}", "Artifact — Equipment", "Equip {1}")
    private val relic = Cards.invent("Lowfen Tortoise", "{0}", "Artifact Creature — Turtle", "", "0/1")
    private val curfew = Cards.invent("Snapdusk Turning", "{U}", "Instant", "End the turn.")

    private fun ScenarioPlayer.floating(): List<Color?> = pool.map { it.color }

    // ---- Thalvorn

    // CR 106.4, 614.1a, 106.1b: green and blue mana stays as colorless mana, step after step and into the next turn, while it isn't a creature too; others' mana empties
    @Test
    fun thalvornKeepsUnspentManaAsColorless() = scenario(players = 3) {
        alice.battlefield(thalvorn, "Forest", "Island")
        bob.battlefield("Forest")
        alice.hand(Plain.idol)
        alice.activates("Forest")
        alice.activates("Island")
        alice.passes()
        bob.activates("Forest")
        assertEquals(listOf<Color?>(Color.Green), bob.floating())
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(listOf<Color?>(null, null), alice.floating())
        assertEquals(emptyList(), bob.floating())
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(Plain.idol)
        assertEquals(emptyList(), alice.floating())
        expect { (CardType.Creature in thalvorn.types) shouldBe false }
    }

    // CR 614.1a, 106.4: once it is gone, the mana it kept is lost as the step ends; CR 402.2, 514.1: no maximum hand size while it is there
    @Test
    fun withoutThalvornTheManaIsLost() = scenario {
        listOf(alice, bob).forEach { p -> p.library("Island", "Island") }
        alice.battlefield(thalvorn, "Forest")
        alice.hand(*Array(9) { "Island" })
        turn(step = TurnStep.End)
        alice.activates("Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(listOf<Color?>(null), alice.floating())
        assertEquals(9, alice.hand.size)
        move(thalvorn, Zone.Graveyard)
        assertEquals(listOf<Color?>(null), alice.floating())
        advanceTo(TurnStep.Draw, turn = 2)
        assertEquals(emptyList(), alice.floating())
    }

    /** The open question is [player]'s: what their unspent mana becomes. They choose the effect saying [text]. */
    private fun Scenario.manaBecomes(player: ScenarioPlayer, text: String) {
        val d = decision<Decision.ChooseReplacement>()
        assertEquals(player.id, d.player)
        assertEquals(setOf("If you would lose unspent mana, that mana becomes colorless instead.", "If you would lose unspent mana, that mana becomes red instead."),
            d.options.map { it.text }.toSet())
        assertEquals(state, Json.decodeFromString(GameState.serializer(), Json.encodeToString(GameState.serializer(), state)))
        answer(Answer.Replacement(d.options.first { it.text.orEmpty().contains("becomes $text") }.index))
    }

    // CR 616.1, 616.1e, f: the affected player chooses which applies, the active player first (CR 101.4); the mana isn't lost then, so the other has nothing to replace
    @Test
    fun eachPlayerChoosesWhatTheirManaBecomes() = scenario(players = 3) {
        for (p in listOf(bob, alice)) p.battlefield(thalvorn, ashmane)
        alice.battlefield("Forest")
        bob.battlefield("Island")
        carol.battlefield(ashmane, "Swamp")
        alice.activates("Forest")
        alice.passes()
        bob.activates("Island")
        bob.passes()
        carol.activates("Swamp")
        while (pending == null && state.turn.step == TurnStep.PrecombatMain) passPriority()
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        manaBecomes(alice, "colorless")
        manaBecomes(bob, "red")
        assertNull(pending)
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        assertEquals(listOf(listOf(null), listOf(Color.Red), listOf(Color.Red)), listOf(alice, bob, carol).map { it.floating() })
    }

    // CR 616.1: nothing to choose without unspent mana, nor between two effects with one outcome
    @Test
    fun nothingIsAskedWithoutAChoice() = scenario {
        alice.battlefield(thalvorn, ashmane)
        bob.battlefield(ashmane, ashmane, "Forest")
        alice.passes()
        bob.activates("Forest")
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(listOf<Color?>(Color.Red), bob.floating())
    }

    // CR 725.1d, 106.4, 616.1: a turn ended by an effect ends its step too; the choice is made before the cleanup step begins
    @Test
    fun theChoiceIsMadeAsAnEffectEndsTheTurn() = scenario {
        listOf(alice, bob).forEach { p -> p.library("Island", "Island") }
        alice.battlefield(thalvorn, ashmane, "Forest")
        alice.hand(curfew)
        alice.activates("Forest")
        alice.castsWithoutCosts(curfew)
        allPass()
        assertEquals(1, state.turn.number)
        assertEquals(TurnStep.PrecombatMain, state.turn.step)
        // The main phase's end, then the cleanup step's and the untap step's: the mana would be lost each time
        repeat(3) { manaBecomes(alice, "red") }
        assertNull(pending)
        assertEquals(2 to TurnStep.Upkeep, state.turn.number to state.turn.step)
        assertEquals(listOf<Color?>(Color.Red), alice.floating())
    }

    // CR 800.4a: the player asked leaves the game: the step ends without their choice
    @Test
    fun thePlayerAskedLeaves() = scenario(players = 3) {
        alice.battlefield("Forest")
        bob.battlefield(thalvorn, ashmane, "Island")
        alice.passes()
        bob.activates("Island")
        while (pending == null && state.turn.step == TurnStep.PrecombatMain) passPriority()
        assertEquals(bob.id, decision<Decision.ChooseReplacement>().player)
        perform(Input.Concede(bob.id))
        assertNull(pending)
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
    }

    // ---- Oskarrin

    // CR 118.12a, 119.4, 603.3d: only the target opponent is asked, and at 2 life can't pay
    @Test
    fun theTargetOpponentMayPayToKeepItInTheGraveyard() {
        for ((life, pays) in listOf(20 to true, 20 to false, 2 to false)) scenario(players = 3) {
            alice.battlefield(oskarrin, Plain.bear)
            alice.hand(Plain.doom)
            bob.life = life
            alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
            allPass()
            targets("bob")
            resolveAll()
            (pending as? Decision.May)?.let { d ->
                assertEquals(bob.id, d.player)
                assertEquals(life >= 3, d.payable)
                answer(Answer.YesNo(pays))
            }
            resolveAll()
            expect {
                bob.life shouldBe if (pays) life - 3 else life
                carol.life shouldBe 20
                Plain.bear.zone shouldBe if (pays) Zone.Graveyard else Zone.Hand
            }
        }
    }

    // CR 108.3, 110.2: "you own": yours that another player controls, not another's that you control
    @Test
    fun ownershipDecidesWhatOskarrinReturns() = scenario {
        alice.battlefield(oskarrin, Plain.bear)
        alice.hand(Plain.doom, Plain.doom)
        bob.battlefield(Plain.ogre)
        effect(bob, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(Plain.bear), duration = arcanum.api.Duration.Indefinitely)
        effect(alice, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(Plain.ogre), duration = arcanum.api.Duration.Indefinitely)
        expect {
            Plain.bear.controller shouldBe bob.id
            Plain.ogre.controller shouldBe alice.id
        }
        alice.castsWithoutCosts(Plain.doom, target = Plain.ogre)
        allPass()
        assertTrue(state.stack.isEmpty())
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        allPass()
        assertEquals(1, state.stack.size)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.hand has Plain.bear
            bob.graveyard has Plain.ogre
        }
    }

    // ---- Velassa

    // CR 108.3, 111.2: the card's owner, one of three players, creates and controls the Snake; 608.2b: none when the card is gone
    @Test
    fun theCardsOwnerGetsTheSnake() {
        for (gone in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(velassa, "Swamp", "Forest")
            bob.graveyard(Plain.ogre)
            alice.activates(velassa, target = Plain.ogre)
            if (gone) move(Plain.ogre, Zone.Hand)
            resolveAll()
            expect {
                if (gone) bob.battlefield.size shouldBe 0 else {
                    bob.exile has Plain.ogre
                    bob.battlefield.names shouldBe listOf("Snake Token")
                    "Snake Token".colors.toSet() shouldBe setOf(Color.Black, Color.Green)
                    "Snake Token".types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
                    "Snake Token" hasKeyword Keyword.Deathtouch
                }
                carol.battlefield.size shouldBe 0
                alice.battlefield lacks "Snake Token"
            }
        }
    }

    // ---- Shrinebreaker Octopus

    // CR 508.1c, 508.5a: each defending player for itself: an enchantment (Bob), a creature enchanted by whoever's Aura (Carol)
    @Test
    fun theOctopusAttacksWhereThereIsAnEnchantment() {
        for (way in listOf("enchantment", "enchanted", "equipped")) scenario(players = 3) {
            alice.battlefield(octopus, shackle, mail)
            carol.battlefield(Plain.bear)
            if (way == "enchantment") bob.battlefield(Plain.charm)
            attach(if (way == "equipped") mail else shackle, if (way == "enchantment") octopus else Plain.bear)
            if (way == "equipped") move(shackle, Zone.Graveyard)
            advanceTo(TurnStep.DeclareAttackers)
            val legal = when (way) { "enchantment" -> "bob"; "enchanted" -> "carol"; else -> null }
            for (defender in listOf("bob", "carol") - listOfNotNull(legal).toSet()) assertFails { alice.attacks(octopus, defender = defender) }
            legal?.let { alice.attacks(octopus, defender = it) }
        }
    }

    // ---- Unmake the Divine

    // CR 400.7j, 201.2a, 608.2h, 701.23b: a God that wasn't a creature: its controller's zones, though Carol owns it; any number may be found; that player shuffles
    @Test
    fun aGodsNamesakesAreSearchedForInItsControllersZones() {
        for (found in listOf(3, 1)) scenario(players = 3) {
            alice.hand(unmake)
            alice.battlefield("Plains", "Plains")
            carol.battlefield(thalvorn)
            effect(bob, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(thalvorn), duration = arcanum.api.Duration.Indefinitely)
            bob.graveyard(thalvorn)
            bob.hand(thalvorn, "Island")
            bob.library(thalvorn, "Forest")
            carol.graveyard(thalvorn)
            alice.casts(unmake, target = thalvorn)
            resolveAll()
            val search = decision<Decision.ChooseObjects>()
            assertEquals(alice.id to 3, search.player to search.options.size)
            answer(Answer.Objects(search.options.take(found)))
            resolveAll()
            assertTrue(applied.any { it is Change.Shuffle && it.player == bob.id })
            expect {
                bob.exile.size shouldBe found
                carol.exile.names shouldBe listOf(thalvorn)
                carol.graveyard has thalvorn
            }
        }
    }

    // CR 608.2c: another enchantment is only exiled: no search and no shuffle
    @Test
    fun anotherEnchantmentIsOnlyExiled() = scenario {
        alice.hand(unmake)
        alice.battlefield("Plains", "Plains")
        bob.battlefield(Plain.charm)
        bob.hand(Plain.charm)
        bob.library("Forest", "Island")
        alice.casts(unmake, target = Plain.charm)
        resolveAll()
        assertNull(pending)
        assertTrue(applied.none { it is Change.Shuffle })
        expect {
            bob.exile.names shouldBe listOf(Plain.charm)
            bob.hand has Plain.charm
        }
    }

    // ---- Riddle of Embers

    // CR 701.22a, 701.20a, 202.3: the card left on top after the scry says the damage, 0 for a land
    @Test
    fun theRiddleDealsTheRevealedCardsManaValue() {
        for ((top, dealt) in listOf(Plain.giant to 5, "Island" to 0)) scenario {
            alice.battlefield(*Array(5) { "Mountain" })
            alice.hand(riddle)
            alice.library(*(listOf("Swamp") + top + "Swamp" + "Swamp").toTypedArray())
            alice.casts(riddle, target = "bob")
            resolveAll()
            alice.chooses("Swamp", "Swamp")
            var guard = 5
            while (pending is Decision.ChooseObjects && guard-- > 0) decision<Decision.ChooseObjects>().let { answer(Answer.Objects(it.options)) }
            resolveAll()
            expect {
                bob.life shouldBe 20 - dealt
                alice.library.names.first() shouldBe top
            }
        }
    }

    // ---- Acolyte of Switched Pages

    // CR 603.2e, 502.4, 608.2h, 701.23b: untapped in the untap step, it asks in the upkeep: a nonland card, then any card with that mana value (lands for 0)
    @Test
    fun theAcolyteFindsACardOfTheDiscardedManaValue() {
        for ((discarded, offered) in listOf(Plain.bear to listOf(Plain.idol, Plain.turtle), relic to listOf("Forest"))) scenario {
            alice.battlefield(acolyte, tapped = true)
            alice.hand(discarded, "Island")
            alice.library(Plain.turtle, "Forest", Plain.idol, Plain.giant)
            turn(number = 2, active = bob, step = TurnStep.End)
            advanceTo(TurnStep.Upkeep, turn = 3)
            resolveAll()
            may(true)
            if (alice.graveyard.size == 0) (pending as? Decision.ChooseObjects)?.takeIf { state.obj(it.options.first())?.zone == Zone.Hand }?.let { d ->
                assertEquals(1, d.options.size, "the land can't be discarded")
                alice.chooses(discarded)
            }
            val search = decision<Decision.ChooseObjects>()
            assertEquals(offered.sorted(), search.options.map { nameOf(state.objOrThrow(it))!! }.sorted())
            alice.chooses(offered.first())
            resolveAll()
            expect {
                alice.hand has offered.first()
                alice.graveyard.names shouldBe listOf(discarded)
            }
        }
    }

    // CR 118.12: nothing to discard but a land, or declined: no search
    @Test
    fun theAcolyteNeedsANonlandCard() = scenario {
        alice.battlefield(acolyte, tapped = true)
        alice.hand("Island")
        alice.library(Plain.turtle, "Forest")
        turn(number = 2, active = bob, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        (pending as? Decision.May)?.let { assertEquals(false, it.payable); answer(Answer.YesNo(false)) }
        resolveAll()
        assertTrue(applied.none { it is Change.Shuffle })
        expect { alice.hand.names shouldBe listOf("Island") }
    }
}
