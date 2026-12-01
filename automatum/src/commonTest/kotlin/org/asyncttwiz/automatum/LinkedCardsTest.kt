@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.state.Bindings
import arcanum.engine.state.DelayedTrigger
import arcanum.engine.state.EffectId
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerId
import arcanum.engine.state.setup
import kotlin.test.Test
import kotlin.test.assertEquals

/** TBL-241, TBL-242 (owner, 2026-11-29): the cards Inspect shows linked to a card, at both ends, with each section's title. */
class LinkedCardsTest {
    init {
        Cards.invent("Banisher Cub", "{1}{W}", "Creature — Cat", "When this creature enters, exile target creature an opponent controls " +
            "until this creature leaves the battlefield.", "2/2")
        Cards.invent("Ember Lens", "{2}", "Artifact", "{1}, {T}: Exile target card from a graveyard.\n{T}, Sacrifice this artifact: Put a " +
            "card exiled with this artifact into its owner's hand.")
        Cards.invent("Ember Cub", "{R}", "Creature — Cat", "", "1/1")
        Cards.invent("Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    }
    private val table = EngineTable()
    private val banisher = table.put(table.alice, Zone.Battlefield, "Banisher Cub").single()
    private val lens = table.put(table.alice, Zone.Battlefield, "Ember Lens").single()
    private val cub = table.put(table.bob, Zone.Battlefield, "Ember Cub").single()
    private val ogre = table.put(table.bob, Zone.Exile, "Hill Ogre").single()
    private val lensed = table.put(table.bob, Zone.Exile, "Ember Cub").single()

    private fun board(state: GameState) =
        ComputedBoard.of(table.board(state, table.alice), table.base().definitions, table.definitions, table.alice, state, Engine.view(state))

    private fun links(state: GameState, vararg cards: String) = board(state).links(cards.toList(), table.alice)
        .mapValues { (_, sections) -> sections.map { it.title to it.cardIds } }

    /** The engine's return of an "exile … until this leaves the battlefield" (CR 610.3): a one-shot delayed trigger naming the
     * source and the exiled cards (the engine's own names for them). */
    private fun GameState.exiledUntilBanisherLeaves(vararg exiled: String) {
        setup.delayedTriggers[EffectId("d1")] = DelayedTrigger(EffectId("d1"),
            Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("\$until-source")), from = Zone.Battlefield)),
            Instructions(steps = listOf(Step.Do(arcanum.api.Effect.Move(Objects.Bound("\$until-returned"), arcanum.api.Destination(Zone.Battlefield))))),
            source = table.obj(banisher), controller = PlayerId(table.alice), timestamp = 50, createdTurn = turn.number, oneShot = true,
            names = Bindings(mapOf("\$until-source" to NamedValue.Objects(listOf(table.obj(banisher))),
                "\$until-returned" to NamedValue.Objects(exiled.map { table.obj(it) }))))
    }

    // TBL-241, TBL-242, CR 610.3: the creature exiled until the Banisher leaves: "Exiled with it" on the Banisher, "Exiled by Banisher Cub
    // until it leaves the battlefield" on the exiled Ogre; CR 607.2a: the card exiled with the Lens, "Exiled with Ember Lens" on it
    @Test fun eachEndNamesTheOther() {
        table.update(lens) { it.copy(linked = Bindings.EMPTY.with("exiled", NamedValue.Objects(listOf(table.obj(lensed))))) }
        val state = table.state().apply { exiledUntilBanisherLeaves(ogre) }
        assertEquals(mapOf(
            banisher to listOf("Exiled with it" to listOf(ogre)),
            lens to listOf("Exiled with it" to listOf(lensed)),
            ogre to listOf("Exiled by Banisher Cub until it leaves the battlefield" to listOf(banisher)),
            lensed to listOf("Exiled with Ember Lens" to listOf(lens)),
        ), links(state, banisher, lens, ogre, lensed, cub))
    }

    // TBL-241, TBL-242, CR 702.167c (owner, 2026-12-01): the card the Lens was crafted from (remembered under craft's key) is in its own
    // section, "Crafted from"; on that card, "Used to craft Ember Lens"
    @Test fun theCardsUsedToCraftIt() {
        table.update(lens) { it.copy(linked = Bindings.EMPTY.with(arcanum.api.Keyword.Craft.Kind.id, NamedValue.Objects(listOf(table.obj(lensed))))) }
        assertEquals(mapOf(
            lens to listOf("Crafted from" to listOf(lensed)),
            lensed to listOf("Used to craft Ember Lens" to listOf(lens)),
        ), links(table.state(), lens, lensed))
    }

    // TBL-241, TBL-242: a chosen permanent stays a chosen value (TBL-133), never a link; a card remembered once but gone since links
    // nothing (CR 400.7)
    @Test fun aChosenPermanentIsNoLink() {
        table.update(lens) { it.copy(linked = Bindings.EMPTY.with("chosen", NamedValue.Objects(listOf(table.obj(cub))))) }
        assertEquals(emptyMap(), links(table.state(), banisher, lens, cub))
    }

    // TBL-241, TBL-242, CR 702.55b, 702.95b: a card haunting a creature, and a soulbond pair
    @Test fun hauntingAndPairs() {
        table.update(ogre) { it.copy(linked = Bindings.EMPTY.with(arcanum.api.Keyword.Haunt.id, NamedValue.Objects(listOf(table.obj(cub))))) }
        table.update(banisher) { it.copy(statuses = listOf(ObjectStatus.PairedWith(table.obj(cub), PlayerId(table.alice)))) }
        table.update(cub) { it.copy(statuses = listOf(ObjectStatus.PairedWith(table.obj(banisher), PlayerId(table.alice)))) }
        assertEquals(mapOf(
            banisher to listOf("Paired with" to listOf(cub)),
            cub to listOf("Haunted by" to listOf(ogre), "Paired with" to listOf(banisher)),
            ogre to listOf("Haunting Ember Cub" to listOf(cub)),
        ), links(table.state(), banisher, cub, ogre))
    }
}
