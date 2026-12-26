package org.asyncttwiz.protocol.game

import arcanum.api.CardDefinition
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.engine.setup.Seat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * STK-289 (owner, 2026-12-25): whether a game's players arrange the cards that go to their graveyards at the same time (CR 404.3): only where a
 * card some player may play cares about a graveyard's order, decided once from the decks as the game starts and the same for every player.
 */
object GraveyardOrder {
    /** What a game's decks come to: whether its players are asked, and the names of the cards that make it so. */
    data class Judged(val arranged: Boolean, val because: List<String>)

    /**
     * [seats]' decks: a card of any player's main deck that reads a graveyard's order ([reads]) counts. One outside the game (Side, Maybe) only
     * where a card of its owner's main deck brings cards in from there (a wish): it can't be played otherwise.
     */
    fun judge(seats: List<Seat>): Judged {
        val reads = HashMap<CardDefinition, Boolean>()
        val fetches = HashMap<CardDefinition, Boolean>()
        val because = seats.flatMap { seat ->
            val wishes = seat.sideboard.isNotEmpty() && seat.deck.any { card -> fetches.getOrPut(card.definition) { has(card.definition, OUTSIDE) } }
            (seat.deck + if (wishes) seat.sideboard else emptyList()).map { it.definition }.filter { reads.getOrPut(it) { reads(it) } }
        }.map { it.faces.first().name }.distinct()
        return Judged(because.isNotEmpty(), because)
    }

    /** Whether something [definition] says reads which card lies above another in a graveyard, by its parsed model
     * ([Objects.TopOfGraveyard]), wherever in it that stands: in a mode, a granted ability, a delayed trigger. */
    fun reads(definition: CardDefinition): Boolean = has(definition, TOP)

    private val TOP = Objects.TopOfGraveyard.serializer().descriptor.serialName
    private val OUTSIDE = Zone.Outside.serializer().descriptor.serialName

    private fun has(definition: CardDefinition, type: String) = has(Json.encodeToJsonElement(CardDefinition.serializer(), definition), type)
    private fun has(element: JsonElement, type: String): Boolean = when (element) {
        is JsonArray -> element.any { has(it, type) }
        is JsonObject -> (element["type"] as? JsonPrimitive)?.content == type || element.values.any { has(it, type) }
        is JsonPrimitive -> false
    }
}
