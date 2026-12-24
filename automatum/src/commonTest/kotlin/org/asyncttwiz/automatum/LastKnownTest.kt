package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.EnginePreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a gone object may be shown as ([LastKnown]): problem report 3UE2NW, a trigger whose source died. */
class LastKnownTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val bob get() = table.bob

    // CR 608.2h, CR 400.7, STK-030, STK-183: a creature that died was public on the battlefield, so it is shown by what it was (its
    // death trigger to order names it); a card that left the hand (a hidden zone) isn't, nor is an object that still exists
    @Test fun aCreatureThatDiedIsPublicACardThatLeftTheHandIsNot() {
        val martyr = Cards.invent("Lingering Martyr", "{0}", "Creature — Elemental", "When this creature dies, you gain 2 life.", "1/1")
        val sweep = Cards.invent("Sweeping Ash", "{0}", "Sorcery", "Destroy all creatures.")
        val (dying) = table.put(alice, Zone.Battlefield, martyr)
        val (land) = table.put(alice, Zone.Battlefield, "Island")
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island")
        val (spell) = table.put(alice, Zone.Hand, sweep)
        val died = table.obj(dying)
        val cast = table.obj(spell)
        val state = table.state()
        val working = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed))
            .sending(null).cast.working
        val resolved = table.flow(table.flow(working).pass(alice).working).pass(bob).working
        assertNull(resolved.obj(died))
        assertTrue(LastKnown.public(resolved, died), "the Martyr died from the battlefield")
        assertEquals("Lingering Martyr", arcanum.engine.Inspect.lastKnown(resolved, died)?.characteristics?.name)
        assertNull(resolved.obj(cast))
        assertFalse(LastKnown.public(resolved, cast), "the Sweep left Alice's hand")
        assertFalse(LastKnown.public(resolved, table.obj(land)), "the Island is still there")
    }

    // STK-189, CR 608.2g, 601.2h, 716.3a: the second of two spells is chosen once the first has been cast, from the graveyard as it is
    // then: the creature sacrificed for the first one's cost is offered there, for its Adventure. The step is redone with the
    // answer, so the state still has it on the battlefield, where everyone saw it. A face-down one was revealed as it left
    // (CR 708.9); a card discarded for the cost came from a hand
    @Test fun aCardTheWaitingStepMovedIsPublicWhenItWasSeenBefore() {
        val brute = Cards.inventFaces("Adventure", face("Hearthside Brute", "{2}{R}", "Creature — Giant", "", "4/3", null, null),
            face("Toss Embers", "{1}{R}", "Instant — Adventure", "You gain 2 life.", null, null, null))
        val draught = Cards.invent("Warming Draught", "{W}", "Sorcery", "You gain 3 life.")
        val offering = Cards.invent("Kindled Offering", "{R}", "Instant", "As an additional cost to cast this spell, sacrifice a creature.\nDraw two cards.")
        val wager = Cards.invent("Burnt Wager", "{R}", "Instant", "As an additional cost to cast this spell, discard a card.\nDraw two cards.")
        val (sacrificed) = table.put(alice, Zone.Battlefield, brute)
        val sacrifice = secondChoice(table, offering)
        assertEquals(listOf<ObjectId>(table.obj(sacrificed).next()), assertIs<Decision.ChooseObjects>(sacrifice.pending?.decision).options)
        assertTrue(LastKnown.publicBefore(sacrifice, table.obj(sacrificed).next()), "the Brute was on the battlefield")
        assertFalse(LastKnown.publicBefore(sacrifice, table.obj(sacrificed)), "the Brute as it still is")
        val hidden = EngineTable()
        val (manifested) = hidden.put(alice, Zone.Battlefield, draught)
        hidden.update(manifested) { it.copy(faceDown = true) }
        val revealed = secondChoice(hidden, offering)
        assertEquals(listOf<ObjectId>(hidden.obj(manifested).next()), assertIs<Decision.ChooseObjects>(revealed.pending?.decision).options)
        assertTrue(LastKnown.publicBefore(revealed, hidden.obj(manifested).next()), "the face-down Draught was revealed as it was sacrificed")
        val other = EngineTable()
        val (discarded) = other.put(alice, Zone.Hand, draught)
        val discard = secondChoice(other, wager)
        assertEquals(listOf<ObjectId>(other.obj(discarded).next()), assertIs<Decision.ChooseObjects>(discard.pending?.decision).options)
        assertFalse(LastKnown.publicBefore(discard, other.obj(discarded).next()), "the Draught was in Alice's hand")
    }

    /** Alice's spell that lets her cast two resolves and she casts [first] of her hand: the state as she is asked for the second. */
    private fun secondChoice(table: EngineTable, first: String): arcanum.engine.state.GameState {
        val summons = Cards.invent("Twofold Summons", "{0}", "Sorcery", "You may cast up to two instant and/or sorcery spells with total mana value 6 or less " +
            "from your graveyard and/or hand without paying their mana costs. If those spells would be put into your graveyard, exile them instead.")
        val (spell) = table.put(alice, Zone.Hand, summons)
        val (cost) = table.put(alice, Zone.Hand, first)
        val state = table.state()
        fun perform(input: Input) = Engine.perform(state, input, EnginePreferences.of(state)).changes.forEach(state::apply)
        perform(Input.Cast(PlayerId(alice), table.obj(spell)))
        perform(Input.PassPriority(PlayerId(alice)))
        perform(Input.PassPriority(PlayerId(bob)))
        // the card its cost takes is the only one there is, so it isn't asked
        perform(Input.Answer(assertIs<Decision.ChooseObjects>(state.pending?.decision).id, Answer.Objects(listOf(table.obj(cost)))))
        return state
    }
}
