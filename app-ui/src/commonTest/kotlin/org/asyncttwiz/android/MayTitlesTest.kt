package org.asyncttwiz.android

import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.ManaCost
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import kotlin.test.Test
import kotlin.test.assertEquals

/** STK-285 (owner, 2026-12-25): the short title of a yes or no, from its keyword or the verb of its sentence, never a stand-in. */
class MayTitlesTest {
    private val faults = mutableListOf<Fault>()
    private fun title(text: String, cost: Cost? = null, keyword: String? = null): String {
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try { return choiceTitle(Decision.May(DecisionId("d"), PlayerId("a"), null, text, cost), emptyMap(), keyword) } finally { Faults.sink = sink }
    }
    private fun titled(vararg wanted: Pair<String, String>) {
        for ((text, title) in wanted) assertEquals(title, title(text), text)
        assertEquals(emptyList(), faults, "none is a stand-in")
    }

    // STK-285, STK-265: the ability's keyword, in the engine's own questions and as the host knows it
    @Test fun aKeywordIsTheTitle() {
        titled("You may reveal this card as you draw it." to "Miracle", "You may reveal this card as you draw it. (Miracle {U})" to "Miracle {U}",
            "Pay the Kicker cost?" to "Kicker", "Splice Ember Chant onto it?" to "Splice",
            "Apply Unleash?" to "Unleash", "Apply Dredge 3?" to "Dredge 3")
        assertEquals("Exploit", title("You may sacrifice a creature.", keyword = "Exploit"))
    }

    // STK-285: the object the sentence points at is "it" or "them"; one still to choose isn't said
    @Test fun theVerbIsTheQuestion() = titled(
        "Whenever this creature deals combat damage to a player, you may exile it, then return it to the battlefield." to "Exile it?",
        "You may cast that card without paying its mana cost." to "Cast it?", "Cast Dawnmend Prayer without paying its mana cost?" to "Cast it?",
        "You may cast a spell from among those cards." to "Cast a spell?", "You may play that card this turn." to "Play it?",
        "You may sacrifice this artifact. If you do, draw a card." to "Sacrifice it?", "You may sacrifice another creature." to "Sacrifice?",
        "You may reveal it and put it into your hand." to "Reveal it?", "You may reveal the first card you draw each turn as you draw it." to "Reveal it?",
        "When this creature enters, you may search your library for a basic land card, reveal it, then shuffle." to "Search your library?",
        "You may discard a card. If you do, draw a card." to "Discard?", "You may discard your hand." to "Discard your hand?", "Discard a nonland card?" to "Discard?",
        "Then that player may draw a card." to "Draw?", "You may exert this creature as it attacks." to "Exert it?",
        "You may return Ember Whelp to its owner's hand." to "Return it?", "You may tap or untap target permanent." to "Tap or untap it?",
        "You may tap an untapped artifact you control." to "Tap?", "You may destroy up to two target artifacts." to "Destroy them?",
        "You may exile the top card of your library." to "Exile the top card?", "You may look at that player's hand." to "Look at their hand?",
        "You may create a 1/1 green Squirrel creature token." to "Create a token?", "You may instead create that many tokens." to "Create tokens?",
        "You may gain 2 life." to "Gain 2 life?", "You may gain control of target creature." to "Gain control?", "You may transform Ember Whelp." to "Transform it?",
        "Choose new targets for the copy?" to "Choose new targets?", "Choose 2 modes?" to "Choose 2 modes?", "You may choose not to untap this creature during your untap step." to "Leave it tapped?",
        "You may remove a +1/+1 counter from this creature." to "Remove a counter?", "You may move all counters from this creature onto it." to "Move counters?",
        "You may collect evidence 4." to "Collect evidence?", "You may blight 2." to "Blight 2?", "You may forage. If you do, draw a card." to "Forage?",
        "You may turn it face up." to "Turn it face up?", "You may shuffle up to four target cards from your graveyard into your library." to "Shuffle into the library?")

    // STK-285: hand-written forms of "put" (where it goes) and "have" (what is done)
    @Test fun putAndHaveSayWhatComesOfThem() = titled(
        "You may put a land card from your hand onto the battlefield." to "Put onto the battlefield?", "Put it into your graveyard?" to "Put into your graveyard?",
        "You may put it into its owner's library third from the top." to "Put into the library?", "You may put that card on the bottom of your library." to "Put on the bottom?",
        "You may put that card on top of your library." to "Put on top?", "You may put one of them into your hand." to "Put into your hand?",
        "You may put a +1/+1 counter on this creature." to "Put a counter?", "You may put two +1/+1 counters on it." to "Put counters?",
        "Apply You may have this creature enter as a copy of any creature on the battlefield?" to "Enter as a copy?",
        "You may have this creature enter with a +1/+1 counter on it." to "Enter with a counter?",
        "You may have it deal 2 damage to target creature." to "Deal damage?", "You may have it fight another target creature." to "Fight?",
        "You may have this Equipment become a 2/1 Construct artifact creature." to "Become a creature?", "You may have it become a copy of that card." to "Become a copy?",
        "You may have target opponent draw a card." to "Have them draw?", "You may have your life total become the total toughness of creatures you control." to "Change your life total?",
        "You may have target creature block this creature this turn if able." to "Block?")

    // STK-285: "their" is the asked player's own when the sentence asks that player, the other's when it asks you
    @Test fun aPlayerAskedIsYou() = titled(
        "Its controller may search their library for a basic land card, put it onto the battlefield tapped, then shuffle." to "Search your library?",
        "You may search target opponent's library for a card and exile it." to "Search their library?",
        "That player may put a land card from their hand onto the battlefield." to "Put onto the battlefield?", "Each player may discard their hand." to "Discard your hand?",
        "Target opponent may have you create two Lander tokens." to "Have them create tokens?", "You may put that card into its owner's hand." to "Put into their hand?")

    // STK-285, CR 118.12: a cost by its words, else as it is; "unless" asks only for the paying
    @Test fun aCostIsPaid() {
        val two = Cost(listOf(CostPart.Mana(ManaCost.parse("{2}")!!)))
        titled("You may pay {2}. If you do, draw a card." to "Pay {2}?", "You may pay {1}{R} any number of times." to "Pay {1}{R}?", "You may pay 2 life." to "Pay 2 life?",
            "You may pay any amount of {E}." to "Pay any amount of {E}?", "Then you may pay an amount of {E} equal to that card's mana value." to "Pay that much {E}?",
            "For each of those cards, pay 4 life or put the card on top of your library." to "Pay 4 life?", "Counter target spell unless its controller pays {2}." to "Pay {2}?")
        assertEquals("Pay {2}?", title("Counter target spell unless its controller pays {2} plus an additional {1} for each Faerie you control.", two))
        assertEquals("Pay {2}?", title("Pay the optional cost?", two))
        assertEquals("Sacrifice?", title("You may sacrifice a creature. If you do, draw two cards.", two))
        assertEquals(emptyList(), faults)
    }

    // STK-285, LOB-090: a question no title is written for shows its verb and is reported
    @Test fun aVerbWithoutATitleIsReported() {
        assertEquals("Juggle?", title("You may juggle three cards."))
        assertEquals("You may juggle three cards.", faults.single().details["text"])
    }
}
