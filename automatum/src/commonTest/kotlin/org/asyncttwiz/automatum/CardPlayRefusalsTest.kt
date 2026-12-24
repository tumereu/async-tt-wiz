package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.state.ControlSince
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * TBL-123, LOB-090: a greyed menu row says the engine's own reason, never the catch-all, for what the prod faults of
 * 2026-11-22–26 showed it for (2VLVQG, NNJWE3, S2AJML: a creature's {T} ability; 8M35M6, WCT9GA, HMZSXN: every mana source
 * tapped; T3CN7C: a face-up permanent's disguise; TP6NRM: a flashback card that can't be cast now had no row at all).
 */
class CardPlayRefusalsTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val druid = Cards.invent("Plays Druid", "{1}{G}", "Creature — Elf Druid", "{T}: Add {G}.", "2/2")
    private val spinner = Cards.invent("Plays Spinner", "{3}{G}", "Creature — Spider",
        "{2}{G}: Put a +1/+1 counter on target creature you control. Activate only as a sorcery.", "2/4")
    private val snare = Cards.invent("Plays Snare", "{2}", "Artifact", "{T}: Tap target creature an opponent controls.")
    private val blade = Cards.invent("Plays Blade", "{1}{R}", "Artifact — Equipment",
        "Equipped creature gets +3/+0.\nDisguise {2}{R}\nEquip {1}{R}")
    private val days = Cards.invent("Plays Days", "{2}{B}{B}", "Sorcery",
        "Create two tapped 2/2 black Horror creature tokens.\nFlashback {4}{B}{B}")
    private val sage = Cards.invent("Plays Sage", "{2}{U}{B}", "Legendary Planeswalker — Dellian",
        "[+1]: You gain 1 life.\n[−3]: Destroy target creature.", loyalty = "3")
    private val coffer = Cards.invent("Plays Coffer", "{2}", "Artifact", "{T}, Remove a charge counter from this artifact: Draw a card.")
    private val buster = Cards.invent("Plays Buster", "{2}", "Artifact", "{2}, {T}, Remove a charge counter from this artifact: Draw a card.")

    // TBL-123 (CR 107.5): a tapped creature's {T}: Add {G} says it is tapped
    @Test fun aTappedPermanentIsTapped() {
        val (card) = table.put(alice, Zone.Battlefield, druid, tapped = true)
        assertEquals(CardPlay.Refusal.Tapped, table.plays().of(card).single().refusal)
    }

    // TBL-123 (CR 302.6): a creature cast this turn says summoning sickness
    @Test fun aCreatureCastThisTurnIsSummoningSick() {
        val (card) = table.put(alice, Zone.Battlefield, druid)
        table.update(card) { it.copy(controlSince = ControlSince(PlayerId(alice), table.turn)) }
        assertEquals(CardPlay.Refusal.SummoningSick, table.plays().of(card).single().refusal)
    }

    // TBL-123 (CR 601.2g, 601.2h): with every land tapped, "Not enough mana"; with the mana, the row is usable
    @Test fun withoutTheManaItIsNotEnoughMana() {
        val (card) = table.put(alice, Zone.Battlefield, spinner)
        val (a, b, c) = table.put(alice, Zone.Battlefield, "Forest", "Forest", "Forest", tapped = true)
        assertEquals(CardPlay.Refusal.Mana, table.plays().of(card).single().refusal)
        listOf(a, b, c).forEach { id -> table.update(id) { it.copy(tapped = false) } }
        val usable = table.plays().of(card).single()
        assertNull(usable.refusal)
        assertEquals(true, usable.legal)
    }

    // TBL-123 (CR 601.2c): without a creature of the other player's to tap, "Nothing it can target now"
    @Test fun withoutATargetThereIsNothingToTarget() {
        val (card) = table.put(alice, Zone.Battlefield, snare)
        assertEquals(CardPlay.Refusal.NoTarget, table.plays().of(card).single().refusal)
    }

    // TBL-123 (CR 702.168d): a face-up Equipment's "Turn face up" says it is face up already
    @Test fun aFaceUpPermanentIsFaceUpAlready() {
        val (card) = table.put(alice, Zone.Battlefield, blade)
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain", "Mountain")
        val turn = table.plays().of(card).single { it.kind == CardPlay.Kind.Special }
        assertEquals(CardPlay.Refusal.FaceUp, turn.refusal)
    }

    // TBL-123 (prod faults BQHYNK, YNLNTX; CR 606.6): a planeswalker with 2 loyalty: its −3 says there isn't enough loyalty,
    // not the catch-all; its +1 is usable
    @Test fun aLoyaltyAbilityCostingMoreThanItsLoyaltyIsNotEnoughLoyalty() {
        val (card) = table.put(alice, Zone.Battlefield, sage)
        table.update(card) { it.copy(counters = listOf(arcanum.engine.state.CounterEntry(arcanum.api.CounterKind.Loyalty, 2, 1))) }
        val plays = table.plays().of(card)
        assertEquals(CardPlay.Refusal.LoyaltyCounters, plays.single { it.text.startsWith("[−3]") }.refusal, "$plays")
        assertNull(plays.single { it.text.startsWith("[+1]") }.refusal, "$plays")
    }

    // TBL-123 (prod faults BQHYNK, YNLNTX, 2026-11-29): each specific reason the engine gives for an activation, word for word, is its
    // own refusal; only the engine's own catch-alls stay Other
    @Test fun eachEngineReasonForAnActivationIsItsOwnRefusal() {
        fun of(message: String) = CardPlays.activation("Can't activate that: $message", loyalty = false)
        // CR 606.6
        assertEquals(CardPlay.Refusal.LoyaltyCounters, CardPlays.activation("Can't activate that: not enough loyalty (CR 606.6)", loyalty = true))
        assertEquals(CardPlay.Refusal.AsCast, of("only when this card could be cast"))
        // CR 113.6
        assertEquals(CardPlay.Refusal.NotHere("the graveyard"), of("it doesn't work from Graveyard (CR 113.6)"))
        assertEquals(CardPlay.Refusal.NotHere("exile"), of("it doesn't work from Exile"))
        // CR 602.2
        assertEquals(CardPlay.Refusal.NotTheirs, of("alice may not activate it (CR 602.2)"))
        // CR 602.5
        assertEquals(CardPlay.Refusal.Stopped, of("an effect says it can't be activated (CR 602.5)"))
        assertEquals(CardPlay.Refusal.Stopped, of("an effect says alice can't activate it (CR 602.5)"))
        assertEquals(CardPlay.Refusal.OffBattlefield, of("it isn't on the battlefield"))
        // CR 701.21
        assertEquals(CardPlay.Refusal.CantSacrifice, of("it can't be sacrificed (CR 701.21)"))
        // CR 119.4, 119.8
        assertEquals(CardPlay.Refusal.Life, of("alice can't pay that life (CR 119.4, 119.8)"))
        // CR 602.2b, 118.6
        assertEquals(CardPlay.Refusal.Cost, of("its cost can't be paid (CR 602.2b)"))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("it has no mana cost, an unpayable cost (CR 118.6)", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("None of Sacrifice or Discard can be paid", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("Not 4 different card types among them", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("Their total power can't reach 6", false))
        // TBL-123, CR 602.2b (problem report S9FE4U: Reckoner Bankbuster without charge counters said the catch-all)
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("Can't pay Remove counters from", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("No choice adds up to a total mana value of exactly 5", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("No object can pay two parts of the cost (CR 601.2h)", false))
        assertEquals(CardPlay.Refusal.Cost, CardPlays.activation("Not enough counters on alice.0#0", false))
        // CR 601.2h, 602.2b
        assertEquals(CardPlay.Refusal.CostObjects("discard"), CardPlays.activation("Not enough to discard: 1 of 2", false))
        // CR 700.2
        assertEquals(CardPlay.Refusal.NoMode, CardPlays.activation("No mode can be chosen with what it needs (CR 700.2, 601.2c)", false))
        assertEquals(CardPlay.Refusal.CantTurnFaceUp, of("it can't be turned face up"))
        // Already mapped before (TBL-123), still mapped
        assertEquals(CardPlay.Refusal.Tapped, of("it's tapped (CR 107.5)"))
        assertEquals(CardPlay.Refusal.Used(), of("only 1 time(s) each turn (CR 602.5b)"))
        assertEquals(CardPlay.Refusal.Timing, of("only as a sorcery (CR 602.5d)"))
        assertEquals(CardPlay.Refusal.Loyalty, CardPlays.activation("Can't activate that: a loyalty ability: once each turn, as a sorcery (CR 606.3)", true))
        // The engine's own catch-alls stay the catch-all, reported with its words (LOB-241)
        val vague = "Can't activate that: it can't be activated now (zone, cost, condition or who may activate)"
        assertEquals(CardPlay.Refusal.Other(vague), CardPlays.activation(vague, false))
        val noWay = arcanum.engine.CastScreen.NO_WAY
        assertEquals(CardPlay.Refusal.Other(noWay), CardPlays.activation(noWay, false))
    }

    // TBL-123, CR 602.2b (problem report S9FE4U, Reckoner Bankbuster): an artifact whose ability removes a charge counter it doesn't have says
    // its cost can't be paid, not the catch-all
    @Test fun anAbilityRemovingACounterItDoesntHaveCantBePaid() {
        val (card) = table.put(alice, Zone.Battlefield, coffer)
        assertEquals(CardPlay.Refusal.Cost, table.plays().of(card).single().refusal)
    }

    // TBL-123, CR 602.2b (problem report S9FE4U): the same with mana to pay first, as Reckoner Bankbuster's "{2}, {T}, Remove a charge counter"
    @Test fun anAbilityWithManaRemovingACounterItDoesntHaveCantBePaid() {
        val (card) = table.put(alice, Zone.Battlefield, buster)
        table.put(alice, Zone.Battlefield, "Mountain", "Mountain")
        assertEquals(CardPlay.Refusal.Cost, table.plays().of(card).single().refusal)
    }

    // ZON-107, TBL-118: a flashback card in the graveyard that can't be cast now has its greyed Cast, with the engine's
    // reason, as a hand card has; with the mana its flashback is offered instead
    @Test fun aFlashbackCardThatCantBeCastNowIsGreyed() {
        val (card) = table.put(alice, Zone.Graveyard, days)
        val greyed = table.plays().of(card).single()
        assertEquals(CardPlay.Kind.Cast, greyed.kind)
        assertNull(greyed.input)
        assertEquals(CardPlay.Refusal.Other(), greyed.refusal)
        table.put(alice, Zone.Battlefield, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        val offered = table.plays().of(card)
        assertEquals(true, offered.isNotEmpty() && offered.all { it.legal && it.refusal == null }, "$offered")
    }

    private val reef = Cards.inventFaces("ModalDoubleFaced",
        face("Plays Scholar", "{1}{U}", "Creature — Human Wizard", "", "2/1", null, null),
        face("Plays Reef", null, "Land", "{T}: Add {U}.", null, null, null))
    private val harbor = Cards.inventFaces("Adventure",
        face("Plays Harbor", null, "Land — Town", "{T}: Add {U}.", null, null, null),
        face("Plays Aria", "{4}{U}{U}", "Sorcery — Adventure", "Draw two cards.", null, null, null))
    private val orchard = Cards.invent("Plays Orchard", null, "Land", "{T}: Add {G}.\nDisguise {3}")
    private val archivist = Cards.invent("Plays Archivist", "{4}{G}{G}", "Creature — Elf Druid", "You may play lands from your graveyard.", "4/4")
    private val seer = Cards.invent("Plays Seer", "{3}{U}{U}{U}", "Enchantment",
        "You may look at the top card of your library any time.\nYou may play lands and cast spells from the top of your library.")
    private val tally = Cards.invent("Plays Tally", "{1}{G}{W}{U}", "Enchantment", "You may look at the top card of your library any time.\n" +
        "You may cast spells from the top of your library by removing a counter from a creature you control in addition to paying their other costs.")
    private val scout = Cards.invent("Plays Scout", "{G}", "Enchantment", "You may play lands from the top of your library.")

    /** What [card], in Alice's [zone] with [permission] on her battlefield, lists on Bob's turn (nothing is offered). */
    private fun listed(permission: String, zone: Zone, card: String): List<CardPlay> {
        val table = EngineTable().apply { active = bob }
        table.put(table.alice, Zone.Battlefield, permission)
        val (id) = table.put(table.alice, zone, card)
        return table.plays().of(id)
    }

    /** [listed] is one greyed way: [kind] with [text], "only in your main phase". */
    private fun greyed(permission: String, zone: Zone, card: String, kind: CardPlay.Kind, text: String) =
        assertEquals(listOf(CardPlay(kind, text, null, CardPlay.Refusal.Timing)), listed(permission, zone, card), "$card under $permission")

    // ZON-107, TBL-118 (CR 712.9, 305.9): a card outside the hand is greyed as the part of it a permission is for, with that part's reason: a
    // modal double-faced card's land back under "You may play lands", its creature front not
    @Test fun aCardIsGreyedAsThePartItsPermissionIsFor() {
        greyed(archivist, Zone.Graveyard, reef, CardPlay.Kind.Play, "Play Plays Reef")
        greyed(archivist, Zone.Graveyard, harbor, CardPlay.Kind.Play, "Play")
    }

    // TBL-212, ZON-105, ZON-107 (CR 716.3a, 702.168b): so is the top card of the library, which listed nothing, so its card in the hand row shook
    // without a reason: a land, or under "You may cast spells" its Adventure or the land face down for its disguise, the land itself not
    @Test fun theTopCardOfTheLibraryIsGreyedWithItsReason() {
        greyed(seer, Zone.Library, harbor, CardPlay.Kind.Play, "Play")
        greyed(tally, Zone.Library, harbor, CardPlay.Kind.Cast, "Plays Aria")
        greyed(tally, Zone.Library, orchard, CardPlay.Kind.Cast, "Disguise")
    }

    // ZON-105 (CR 401.5): a top card its player may play but not see lists nothing: it would tell what the card is. Passes before the fix too
    @Test fun aTopCardThatCantBeSeenListsNothing() =
        assertEquals(emptyList(), listed(scout, Zone.Library, harbor))
}
