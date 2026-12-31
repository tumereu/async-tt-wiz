@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Ability
import arcanum.api.Effect
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU fixes, CR 121.8, 734.1: a card drawn while a spell is cast is offered for its miracle only once the spell is cast. The cast is complete by then and goes out with that
 * question open, as the game's own: the caster can't look at the card and then drop the cast, which nobody else would hear of (I-D11). */
class DrawnWhileCastingFlowTest {
    private val table = EngineTable()
    private val alice get() = table.alice

    /** "Whenever you tap a Swamp for mana, add an additional {B} and draw a card." */
    private fun putMire() {
        val read = Cards.definition(Cards.invent("Flow Mire Rite", "{2}", "Enchantment", "Whenever you tap a Swamp for mana, add an additional {B} and you gain 1 life."))
        table.putDefinition(alice, Zone.Battlefield, read.copy(faces = read.faces.map { f -> f.copy(abilities = f.abilities.map { a ->
            (a as Ability.Triggered).copy(instructions = a.instructions.copy(steps = a.instructions.steps.map {
                if ((it as? Step.Do)?.effect is Effect.GainLife) Step.Do(Effect.Draw(Players.You, Value.Fixed(1))) else it })) }) }))
    }

    private fun putEpiphany(): String =
        table.put(alice, Zone.Library, Cards.invent("Flow Epiphany", "{4}{U}", "Sorcery", "You gain 5 life.\nMiracle {0}"), "Island").first()

    @Test
    fun theCastGoesOutBeforeTheDrawnCardIsSeen() {
        putMire()
        table.put(alice, Zone.Battlefield, "Swamp")
        val drawn = putEpiphany()
        val spell = table.put(alice, Zone.Hand, Cards.invent("Flow Dirge", "{B}{B}", "Sorcery", "You gain 2 life.")).single()
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed))
        val payment = assertIs<Decision.ManaPayment>(flow.pending).suggestion
        val sent = flow.sending(payment)
        assertNull(sent.flow.pending)
        assertEquals(listOf(spell), sent.flow.state.stack.map { (it as ObjectId.Card).card.value })
        val asked = assertIs<Decision.May>(table.flow(sent.cast.working).decision)
        assertEquals(PlayerId(alice), asked.player)
        assertEquals(drawn, (asked.source as ObjectId.Card).card.value)
    }

    // CR 605.3b, 734.1: tapped for mana by itself, the land has made its mana and the card is seen as it is drawn: the activation goes out with the question open
    @Test
    fun aManaAbilityThatShowedACardGoesOutToo() {
        putMire()
        val swamp = table.put(alice, Zone.Battlefield, "Swamp").single()
        val drawn = putEpiphany()
        val state = table.state()
        val source = state.battlefield.first { (it as? ObjectId.Card)?.card?.value == swamp }
        val tap = Engine.options(state, PlayerId(alice)).filterIsInstance<Input.Activate>().first { it.source == source }
        val flow = CastFlow.start(table.source(state), alice, tap, CastFlow.Seeds(table::seed))
        assertTrue(Input.Cancel(PlayerId(alice)) !in Engine.options(flow.state, PlayerId(alice)))
        assertNull(flow.pending)
        val asked = assertIs<Decision.May>(table.flow(flow.sending(null).cast.working).decision)
        assertEquals(PlayerId(alice), asked.player)
        assertEquals(drawn, (asked.source as ObjectId.Card).card.value)
    }
}
