package org.asyncttwiz.protocol

import org.asyncttwiz.protocol.game.CompanionChoices
import kotlin.test.*

/** Owner, 2026-12-29 (LOB-293, LOB-294, LOB-295): the companion chosen with the Ready of a deck that holds any outside its Main. Invented cards. */
class CompanionReadyTest {
    private fun id(n: Int) = "00000000-0000-4000-8000-${n.toString().padStart(12, '0')}"
    private val a = AccountIdentity(id(1), "A")
    private val b = AccountIdentity(id(2), "B")
    private val lobby = GameSummary(id(3), "Companions", "2026-12-29T00:00:00Z", a, b, id(4), id(5), InvitationState.ACCEPTED)
    private val scope = GameScope(lobby.id, lobby.preparationRound)

    private fun card(name: String, type: String, cost: String, text: String = "") = CardDefinition(name, listOf(DefinitionFace("face-$name", name,
        typeLine = type, manaCost = cost, rulesText = text, power = "2", toughness = "2"))).let { SubmittedDefinition(DeckJson.digest(it), it) }
    private val reminder = "(If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)"
    private val stowaway = card("Ember Stowaway", "Legendary Creature — Cat Nightmare", "{1}{R}",
        "Companion — Each permanent card in your starting deck has mana value 2 or less. $reminder\nHaste")
    private val hoarder = card("Ashen Hoarder", "Legendary Creature — Dragon", "{4}{R}",
        "Companion — Your starting deck contains at least twenty cards more than the minimum deck size. $reminder")
    private val cub = card("Ember Cub", "Creature — Cat", "{R}")
    private val brute = card("Ember Brute", "Creature — Giant", "{4}{R}")
    /** Names companions without being one. */
    private val herald = card("Ember Herald", "Creature — Human", "{1}{R}", "When this creature enters, draw a card.\nCompanions of yours cost {1} less.")
    private val cards = listOf(stowaway, hoarder, cub, brute, herald)

    private fun deck(main: List<Pair<SubmittedDefinition, Int>>, side: List<SubmittedDefinition> = emptyList(), maybe: List<SubmittedDefinition> = emptyList()): PreparedDeck {
        var at = 0
        fun entry(card: SubmittedDefinition, section: SavedDeckSection, n: Int) = PreparedEntry(card.digest, section, "$at", n).also { at += n }
        return PreparedDeck(id(20), id(21), "1", "Deck", null, id(22), main.map { (card, n) -> entry(card, SavedDeckSection.MAINBOARD, n) } +
            side.map { entry(it, SavedDeckSection.SIDEBOARD, 1) } + maybe.map { entry(it, SavedDeckSection.MAYBEBOARD, 1) })
    }
    private fun preparation(deck: PreparedDeck, pod: Boolean = false) = PreparationRules.empty(lobby).copy(definitions = cards,
        players = listOf(PlayerPreparation(a.accountId, deck = deck), PlayerPreparation(b.accountId)), podRules = if (pod) PodGameRules() else null)
    private fun ready(deck: PreparedDeck, action: GameAction) = StartRules.change(lobby, preparation(deck), a.accountId, scope, action)
    private fun with(card: SubmittedDefinition?) = GameAction.ReadyCompanion(CompanionChoice(card?.digest))

    // LOB-293: the cards with companion in Side and Maybe, each once; not Main's, nor one that only mentions the word
    @Test fun theChoicesAreTheCompanionsOutsideMain() {
        val both = deck(listOf(cub to 60, hoarder to 1), side = listOf(stowaway, herald), maybe = listOf(stowaway, cub))
        assertEquals(listOf(stowaway), CompanionChoices.cards(preparation(both), both))
        val none = deck(listOf(stowaway to 1, cub to 59), side = listOf(herald))
        assertTrue(CompanionChoices.cards(preparation(none), none).isEmpty())
        assertTrue(CompanionChoices.cards(preparation(none), null).isEmpty())
        assertEquals("Each permanent card in your starting deck has mana value 2 or less.", CompanionChoices.condition(stowaway.definition))
    }

    // LOB-294, TRN-170, CR 702.139a: Main alone counts; one counting from the minimum deck size counts from 40 in a pod game, 60 in any other
    @Test fun aConditionIsAskedOfMain() {
        fun met(deck: PreparedDeck, pod: Boolean = false) = CompanionChoices.met(preparation(deck, pod), deck, listOf(stowaway.definition, hoarder.definition))
        assertEquals(listOf(true, false), met(deck(listOf(cub to 60), side = listOf(stowaway, brute))))
        assertEquals(listOf(false, false), met(deck(listOf(cub to 59, brute to 1), side = listOf(stowaway))))
        assertEquals(listOf(true, true), met(deck(listOf(cub to 60), side = listOf(hoarder)), pod = true))
        assertEquals(listOf(true, true), met(deck(listOf(cub to 80), side = listOf(hoarder))))
    }

    // LOB-293: a deck with companions outside Main can't be Ready without its player's choice; the choice stays with the deck
    @Test fun readyNeedsTheChoice() {
        val deck = deck(listOf(cub to 60), side = listOf(stowaway))
        assertEquals("companionNotChosen", ready(deck, GameAction.Ready).reason)
        val chosen = ready(deck, with(stowaway)).state!!.players.first()
        assertTrue(chosen.ready)
        assertEquals(CompanionChoice(stowaway.digest), chosen.deck!!.companion)
        assertEquals(chosen.deck!!.let { it.card(it.entries.last(), 0) }, chosen.deck!!.companionCard())
        val none = ready(deck, with(null)).state!!.players.first()
        assertTrue(none.ready)
        assertEquals(CompanionChoice(), none.deck!!.companion)
        assertNull(none.deck!!.companionCard())
        assertEquals("inapplicable", ready(deck, with(hoarder)).reason, "not one of the deck's")
    }

    // LOB-293: a deck without any takes a plain Ready only
    @Test fun aDeckWithoutCompanionsTakesNoChoice() {
        val deck = deck(listOf(cub to 60), side = listOf(herald))
        assertTrue(ready(deck, GameAction.Ready).state!!.players.first().ready)
        assertEquals("inapplicable", ready(deck, with(null)).reason)
    }

    // LOB-295: the only valid companion is preselected, none of several; the last game's choice while it can still be chosen
    @Test fun whatIsPreselected() {
        assertEquals(CompanionChoice("x"), CompanionChoices.preselected(listOf("x"), null))
        assertNull(CompanionChoices.preselected(listOf("x", "y"), null))
        assertNull(CompanionChoices.preselected(emptyList(), null))
        assertEquals(CompanionChoice("y"), CompanionChoices.preselected(listOf("x", "y"), CompanionChoice("y")))
        assertEquals(CompanionChoice(), CompanionChoices.preselected(listOf("x"), CompanionChoice()))
        assertEquals(CompanionChoice("x"), CompanionChoices.preselected(listOf("x"), CompanionChoice("z")))
    }

    // LOB-295, DRF-342: the last game's choice counts within an undecided match of several games
    @Test fun theLastChoiceIsTheMatchs() {
        val deck = deck(listOf(cub to 60), side = listOf(stowaway)).copy(companion = CompanionChoice(stowaway.digest))
        fun game(bestOf: Int, vararg winners: String?) = lobby.copy(podMatch = PodMatch(bestOf, winners.mapIndexed { i, w -> PodMatchGame(id(30 + i), w) }))
        assertNull(CompanionChoices.last(lobby, deck), "no match")
        assertNull(CompanionChoices.last(game(3), deck), "its first game")
        assertEquals(deck.companion, CompanionChoices.last(game(3, a.accountId), deck))
        assertNull(CompanionChoices.last(game(3, a.accountId, a.accountId), deck), "decided")
        assertNull(CompanionChoices.last(game(1, a.accountId), deck), "one game is no match of several")
    }

    @Test fun theReadyWithACompanionTravels() {
        val command = GameCommand(id(16), scope, with(stowaway), id(11), "1")
        assertTrue(GameWire.valid(command))
        assertEquals(command, GameWire.decodeClient(GameWire.json.encodeToString<GameClientMessage>(command)))
        assertFalse(GameWire.valid(command.copy(action = GameAction.ReadyCompanion(CompanionChoice("")))))
        assertFalse("companion" in GameWire.json.encodeToString(deck(listOf(cub to 60))), "omitted while nothing was chosen")
    }
}
