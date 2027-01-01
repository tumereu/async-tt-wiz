package arcanum.engine.sets.jou

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.ManaPaymentWay
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU fixes: what a cost takes that is chosen once the payment's mana abilities have resolved (CR 601.2g, h), beside a card discarded at random, which is paid after all others, and beside
 * delve, also of what the cost itself puts into the graveyard (CR 702.66a). */
class JouFixesAfterTheManaScenariosTest {
    /** "Whenever you tap a Swamp for mana, add an additional {B} and you draw a card": made from the wording that gains 1 life. */
    private val rite = Cards.definition(Cards.invent("Peat Rite Pattern", "{2}", "Enchantment", "Whenever you tap a Swamp for mana, add an additional {B} and you gain 1 life.")).let { read ->
        Cards.define("Peat Rite", read.copy(faces = read.faces.map { f -> f.copy(name = "Peat Rite", abilities = f.abilities.map { a -> (a as Ability.Triggered).copy(text = null,
            instructions = a.instructions.copy(steps = a.instructions.steps.map { if ((it as? Step.Do)?.effect is Effect.GainLife) Step.Do(Effect.Draw(Players.You, Value.Fixed(1))) else it })) }) })) }
    private val lantern = Cards.invent("Peat Lantern", "{0}", "Artifact", "{T}, Sacrifice this artifact: Add one mana of any color.")
    private val wager = Cards.invent("Peat Wager", "{B}", "Sorcery", "As an additional cost to cast this spell, discard a card at random.\nYou gain 3 life.\nJump-start")
    private val trickster = Cards.invent("Peat Trickster", "{1}", "Artifact", "{1}, Discard a card at random: You gain 1 life.")
    private val exhuming = Cards.invent("Peat Exhuming", "{2}{B}", "Sorcery", "Delve\nAs an additional cost to cast this spell, exile a card from your graveyard.\nYou gain 3 life.")
    private val rendering = Cards.invent("Peat Rendering", "{2}{B}", "Sorcery", "Delve\nAs an additional cost to cast this spell, sacrifice a creature.\n" +
        "As an additional cost to cast this spell, exile a card from your graveyard.\nYou gain 3 life.")
    private val recollection = Cards.invent("Peat Recollection", "{2}{B}", "Sorcery", "Delve\nAs an additional cost to cast this spell, discard a card.\nYou gain 3 life.")

    private fun Scenario.moved(meaning: Meaning): List<String?> =
        applied.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.filter { meaning in it.meanings }.map { nameOf(it.after) }

    private fun Scenario.uses(vararg sources: String): List<ManaUse> = decision<Decision.ManaPayment>().let { pay -> sources.map { name ->
        pay.options.filterIsInstance<ManaUse.Ability>().filter { it.source == card(name) }.let { ways -> ways.firstOrNull { it.color == arcanum.api.Color.Black } ?: ways.first() } } }

    private fun Scenario.delving(vararg names: String): List<ManaUse> = names.map { name -> ManaUse.Special(ManaPaymentWay.ExileFromGraveyard, listOf(card(name)))
        .also { assertTrue(it in decision<Decision.ManaPayment>().options, "$name can't be delved") } }

    private fun cardOf(id: ObjectId) = (id as ObjectId.Card).card

    // CR 601.2g, 601.2h, 701.9b: the card drawn for the mana may be the one chosen for jump-start, and the random discard comes after it, so it is the other card
    @Test
    fun theRandomDiscardComesAfterTheOneChosenAfterTheMana() {
        for (drawnOne in listOf(true, false)) for (seed in 1L..4L) scenario(players = 3, seed = seed) {
            alice.battlefield(rite, "Swamp")
            alice.graveyard(wager)
            alice.hand(Plain.ogre)
            alice.library(Plain.bear, "Island", "Island")
            val drawn = cardOf(state.player(alice.id).library.first())
            assertTrue(wager in castable(), "one card in hand, but the mana draws another")
            perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single { it.card == card(wager) })
            answer(Answer.ManaPayment(uses("Swamp")))
            val asked = decision<Decision.ChooseObjects>()
            assertEquals(2, asked.options.size)
            answer(Answer.Objects(listOf(asked.options.single { (cardOf(it) == drawn) == drawnOne })))
            assertNull(pending)
            assertEquals(if (drawnOne) listOf(Plain.bear, Plain.ogre) else listOf(Plain.ogre, Plain.bear), moved(Meaning.Discarded))
            resolveAll()
            expect {
                alice.life shouldBe 23
                alice.hand.names shouldBe emptyList()
            }
        }
    }

    // CR 601.2h, 118.3: a payment that leaves too few cards for both discards is refused at once, not after the choice; the one suggested draws
    @Test
    fun aPaymentThatLeavesTooFewForBothDiscardsIsRefused() = scenario(players = 3) {
        alice.battlefield(rite, "Swamp", lantern)
        alice.graveyard(wager)
        alice.hand(Plain.ogre)
        alice.library(Plain.bear, "Island", "Island")
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single { it.card == card(wager) })
        val pay = decision<Decision.ManaPayment>()
        assertEquals(uses("Swamp"), pay.suggestion)
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(uses(lantern))) }
        assertEquals(pay, pending)
    }

    // ... and with no card in hand not even the one drawn is enough for both
    @Test
    fun oneCardDrawnDoesntPayBothDiscards() = scenario(players = 3) {
        alice.battlefield(rite, "Swamp")
        alice.graveyard(wager)
        alice.library(Plain.bear, "Island", "Island")
        assertTrue(wager !in castable())
    }

    // CR 601.2g, 601.2h, 602.2b: with no card in hand the one drawn for the mana is discarded at random; without the draw there is none
    @Test
    fun aCardDrawnForTheManaIsDiscardedAtRandom() {
        for (draws in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(trickster, "Swamp")
            if (draws) alice.battlefield(rite)
            alice.library(Plain.bear, "Island", "Island")
            assertEquals(draws, Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(trickster) })
            if (!draws) return@scenario
            alice.activates(trickster)
            assertNull(pending)
            assertEquals(listOf(Plain.bear), moved(Meaning.Discarded))
            resolveAll()
            expect { alice.life shouldBe 21 }
        }
    }

    // CR 601.2g, 601.2h, 702.66a: the cards there are delved, the artifact sacrificed for the mana is exiled for the additional cost: each card once
    @Test
    fun delveLeavesTheArtifactSacrificedForTheManaToTheRestOfTheCost() {
        for (there in listOf(listOf(Plain.bear, Plain.ogre), listOf(Plain.bear))) scenario(players = 3) {
            alice.battlefield(lantern)
            alice.hand(exhuming)
            alice.graveyard(*there.toTypedArray())
            assertEquals(there.size == 2, exhuming in castable())
            if (there.size < 2) return@scenario
            perform(Input.Cast(alice.id, card(exhuming)))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            assertNull(pending)
            expect {
                stack.names shouldBe listOf(exhuming)
                alice.exile.names.filterNotNull().sorted() shouldBe listOf(Plain.bear, Plain.ogre, lantern).sorted()
                alice.graveyard.names shouldBe emptyList()
            }
            resolveAll()
            expect { alice.life shouldBe 23 }
        }
    }

    // CR 601.2g, 601.2h, 702.66a: a creature sacrificed for the cost is delved after the card exiled for it was chosen, which can be the artifact sacrificed for the mana and not what was delved
    @Test
    fun whatTheCostPutsIntoTheGraveyardIsDelvedBesideAChoiceAfterTheMana() = scenario(players = 3) {
        alice.battlefield(lantern, Plain.ogre, Plain.bear)
        alice.hand(rendering)
        alice.graveyard("Forest", "Island")
        perform(Input.Cast(alice.id, card(rendering)))
        answer(Answer.Objects(listOf(card(Plain.ogre))))
        answer(Answer.ManaPayment(uses(lantern) + delving(Plain.ogre, "Island")))
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(setOf("Forest", lantern), asked.options.map { nameOf(state.objOrThrow(it)) }.toSet())
        val chosen = Input.Answer(asked.id, Answer.Objects(listOf(asked.options.first { nameOf(state.objOrThrow(it)) == lantern })))
        assertTrue(Engine.perform(state, chosen).let { o -> o.notes.none { "redone" in it } && o.changes.none { it is Change.Reverted } }, "what was paid before the question stays")
        perform(chosen)
        assertNull(pending)
        expect {
            stack.names shouldBe listOf(rendering)
            alice.exile.names.filterNotNull().sorted() shouldBe listOf("Island", Plain.ogre, lantern).sorted()
            alice.graveyard.names shouldBe listOf("Forest")
            alice.battlefield.names shouldBe listOf(Plain.bear)
        }
    }

    // CR 601.2h, 702.66a: where the mana is there only with the discarded card delved, that is chosen first though the mana draws another
    @Test
    fun theDiscardedCardIsDelvedWhereTheManaNeedsIt() = scenario(players = 3) {
        alice.battlefield(rite, "Swamp")
        alice.hand(recollection, Plain.bear, Plain.ogre)
        alice.library("Forest", "Island", "Island")
        assertTrue(recollection in castable())
        perform(Input.Cast(alice.id, card(recollection)))
        answer(Answer.Objects(listOf(card(Plain.bear))))
        answer(Answer.ManaPayment(uses("Swamp") + delving(Plain.bear)))
        assertNull(pending)
        expect {
            stack.names shouldBe listOf(recollection)
            alice.exile.names shouldBe listOf(Plain.bear)
            alice.hand.names.filterNotNull().sorted() shouldBe listOf("Forest", Plain.ogre).sorted()
        }
    }

    // CR 601.2g, 601.2h: with mana enough without it, the discard waits for the card the mana draws
    @Test
    fun theDiscardWaitsWhereTheManaIsEnoughWithoutDelvingIt() = scenario(players = 3) {
        alice.battlefield(rite, "Swamp", "Mountain")
        alice.hand(recollection, Plain.bear)
        alice.library("Forest", "Island", "Island")
        perform(Input.Cast(alice.id, card(recollection)))
        answer(Answer.ManaPayment(uses("Swamp", "Mountain")))
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(setOf("Forest", Plain.bear), asked.options.map { nameOf(state.objOrThrow(it)) }.toSet())
        answer(Answer.Objects(listOf(asked.options.first { nameOf(state.objOrThrow(it)) == "Forest" })))
        expect {
            alice.graveyard.names shouldBe listOf("Forest")
            alice.hand.names shouldBe listOf(Plain.bear)
        }
    }

    // CR 601.2g, 601.2h, 702.66a: the artifact sacrificed for the mana is a card in the graveyard to delve, for one mana only
    @Test
    fun theArtifactSacrificedForTheManaCanBeDelvedOnce() {
        for (times in 1..2) scenario(players = 3) {
            val divining = Cards.invent("Peat Divining $times", "{$times}{B}", "Sorcery", "Delve\nYou gain 3 life.")
            alice.battlefield(lantern)
            alice.hand(divining)
            perform(Input.Cast(alice.id, card(divining)))
            val sacrificed = (card(lantern) as ObjectId.Card).next()
            val payment = Answer.ManaPayment(uses(lantern) + List(times) { ManaUse.Special(ManaPaymentWay.ExileFromGraveyard, listOf(sacrificed)) })
            if (times == 2) assertFailsWith<IllegalArgumentException> { answer(payment) } else {
                answer(payment)
                assertNull(pending)
                expect {
                    stack.names shouldBe listOf(divining)
                    alice.exile.names shouldBe listOf(lantern)
                }
            }
        }
    }
}
