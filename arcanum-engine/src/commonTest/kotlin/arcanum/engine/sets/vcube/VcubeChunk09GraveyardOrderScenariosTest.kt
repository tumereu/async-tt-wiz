package arcanum.engine.sets.vcube

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals

/** VCUBE chunk 09: the top creature card of a graveyard. The order players put cards there in: [arcanum.engine.action.GraveyardOrderTest]. */
class VcubeChunk09GraveyardOrderScenariosTest {
    private val exhume = Cards.invent("Hasty Exhumation", "{1}{B}", "Instant",
        "Return the top creature card of your graveyard to the battlefield. That creature gains haste until end of turn. Exile it at the beginning of the next end step.")
    private val danse = Cards.invent("Danse of the Interred", "{2}{B}", "Instant", """
        Buyback {2} (You may pay an additional {2} as you cast this spell. If you do, put this card into your hand as it resolves.)
        Return the top creature card of your graveyard to the battlefield. That creature gains haste until end of turn. Exile it at the beginning of the next end step.
    """)
    private val low = Cards.invent("Vcube Buried Badger", "{G}", "Creature — Badger", "", "1/1")
    private val high = Cards.invent("Vcube Buried Heron", "{G}", "Creature — Bird", "", "2/2")
    private val rock = Cards.invent("Vcube Buried Rock", "{1}", "Artifact", "")

    // CR 404.2: the topmost creature card, though another card lies on top of it; only its controller's graveyard
    @Test
    fun returnsTheTopmostCreatureCard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(low, high, rock)
        bob.graveyard("Elvish Seer")
        alice.hand(exhume)
        alice.casts(exhume)
        allPass()
        expect {
            card(high).zone shouldBe Zone.Battlefield
            card(high).controller shouldBe alice.id
            card(low).zone shouldBe Zone.Graveyard
            card(rock).zone shouldBe Zone.Graveyard
        }
        assertEquals(true, view()[card(high)]!!.characteristics!!.hasKeyword(Keyword.Haste))
        // CR 603.7: exiled at the beginning of the next end step
        advanceTo(TurnStep.End)
        allPass()
        assertEquals(Zone.Exile, state.objOrThrow(card(high)).zone)
    }

    // CR 400.7, 603.7c: once it has left the battlefield it isn't exiled
    @Test
    fun notExiledOnceItHasLeft() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(low)
        alice.hand(exhume)
        alice.casts(exhume)
        allPass()
        move(low, Zone.Graveyard)
        advanceTo(TurnStep.End)
        allPass()
        assertEquals(Zone.Graveyard, state.objOrThrow(card(low)).zone)
    }

    // CR 608.2d, 702.27a: no creature card: nothing returns; bought back, it goes to its owner's hand
    @Test
    fun boughtBackWithNothingToReturn() = scenario {
        alice.battlefield(*Array(5) { "Swamp" })
        alice.graveyard(rock)
        alice.hand(danse)
        alice.casts(danse, kicked = 1)
        allPass()
        assertEquals(Zone.Hand, state.objOrThrow(card(danse)).zone)
        assertEquals(Zone.Graveyard, state.objOrThrow(card(rock)).zone)
    }
}
