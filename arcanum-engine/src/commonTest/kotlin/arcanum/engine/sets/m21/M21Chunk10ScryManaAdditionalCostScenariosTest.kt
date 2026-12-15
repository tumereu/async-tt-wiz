package arcanum.engine.sets.m21

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 10 of M21: scry with page counters and lands, spending restrictions on mana, mana counted by Shrines, additional costs. */
class M21Chunk10ScryManaAdditionalCostScenariosTest {
    private val primer = Cards.invent("Mazemind Primer", "{2}", "Artifact — Book", """
        {T}, Put a page counter on this artifact: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        {2}, {T}, Put a page counter on this artifact: Draw a card.
        When there are four or more page counters on this artifact, exile it. If you do, you gain 4 life.
    """)
    private val haven = Cards.invent("Beast Haven", null, "Land", """
        {T}: Add {C}.
        {2}, {T}: Put a +1/+1 counter on target Bird, Cat, Dog, Goat, Ox, or Snake.
    """)
    private val sanctum = Cards.invent("Sanctum of Rich Fields", "{2}{G}", "Legendary Enchantment — Shrine",
        "At the beginning of your first main phase, add X mana of any one color, where X is the number of Shrines you control.")
    private val shrine = Cards.invent("Loomwatch Shrine", "{1}", "Enchantment — Shrine", "")
    private val arcanist = Cards.invent("Mer Tutor", "{1}{U}", "Creature — Merfolk Wizard",
        "{T}: Add {C}. Spend this mana only to cast an instant or sorcery spell.", "1/3")
    private val gorerender = Cards.invent("Gorerender", "{4}{B}{B}", "Creature — Demon", """
        As an additional cost to cast this spell, sacrifice a creature.
        Flying
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        When this creature enters, each opponent sacrifices a creature.
    """, "5/5")
    private val thrill = Cards.invent("Thrill of Wonder", "{1}{R}", "Instant", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """)
    private val mending = Cards.invent("Village Mending", "{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Draw two cards.
    """)
    private val gain = Cards.invent("Small Mercy", "{1}", "Instant", "You gain 1 life.")
    private val hawk = Cards.invent("Ridge Hawk", "{1}", "Creature — Bird", "", "1/1")
    private val bear = Cards.invent("Mossy Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val page = CounterKind.Named("page")

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    private fun Scenario.libraryNames() = state.player(alice.id).library.map { nameOf(state.obj(it)!!) }
    private fun Scenario.scryToBottom(name: String) = answer(Answer.Objects(listOf(card(name))))

    // CR 701.22a, 118.3: tapping and adding a counter is the cost; the scry puts the top card on the bottom
    @Test
    fun primerScriesForATapAndACounter() = scenario {
        alice.battlefield(primer)
        alice.library("Island", "Forest")
        alice.activates(primer)
        allPass()
        scryToBottom("Island")
        expect {
            card(primer).counters(page) shouldBe 1
            card(primer).tapped shouldBe true
            libraryNames() shouldBe listOf("Forest", "Island")
        }
    }

    // CR 614.1c, 603.6a, 701.22a, 106.1: enters tapped, scries 1, then makes either of its two colors
    private fun temple(name: String, first: Color, second: Color) {
        val land = Cards.invent(name, null, "Land", """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {${first.symbol}} or {${second.symbol}}.
        """)
        for (color in listOf(first, second)) scenario {
            alice.hand(land)
            alice.library("Island", "Forest")
            alice.plays(land)
            expect { card(land).tapped shouldBe true }
            allPass()
            scryToBottom("Island")
            expect { libraryNames() shouldBe listOf("Forest", "Island") }
            assertFailsWith<Throwable> { alice.activates(land, color = color) }
            change(Changes.tap(state, card(land), tapped = false))
            alice.activates(land, color = color)
            assertEquals(listOf(color), state.player(alice.id).manaPool.map { it.color })
        }
    }

    @Test fun templeOfCognition() = temple("Temple of Cognition", Color.Blue, Color.Red)
    @Test fun templeOfRot() = temple("Temple of Rot", Color.Black, Color.Green)
    @Test fun templeOfReverie() = temple("Temple of Reverie", Color.Green, Color.Blue)
    @Test fun templeOfStillness() = temple("Temple of Stillness", Color.White, Color.Black)
    @Test fun templeOfValor() = temple("Temple of Valor", Color.Red, Color.White)

    // CR 602.2, 115.1: only the listed creature types are legal targets
    @Test
    fun havenPutsACounterOnABirdOnly() = scenario {
        alice.battlefield(haven, "Island", "Island", hawk, bear)
        alice.activates(haven, ability = 1)
        assertEquals(listOf(target(hawk)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(hawk))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect { hawk.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
    }

    // CR 106.1b, 603.2, 205.3: X is the number of Shrines, counting the Sanctum itself
    @Test
    fun sanctumAddsOneManaPerShrine() = scenario {
        alice.battlefield(sanctum, shrine)
        alice.library("Island", "Island", "Island", "Island")
        bob.library("Island", "Island", "Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        allPass()
        answer(Answer.ColorChoice(Color.Green))
        assertEquals(2, state.player(alice.id).manaPool.size)
    }

    // CR 106.6: the mana pays for an instant
    @Test
    fun arcanistManaPaysForAnInstant() = scenario {
        alice.battlefield(arcanist)
        alice.hand(gain)
        alice.casts(gain, paying = listOf(arcanist))
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // CR 106.6: it can't pay for a creature spell, so the one land-less payment is empty
    @Test
    fun arcanistManaCantPayForACreature() = scenario {
        alice.battlefield(arcanist)
        alice.hand(hawk)
        alice.casts(hawk)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "the restricted mana can't pay for a creature spell")
    }

    // CR 118.8: sacrificing a creature is paid on casting; CR 101.4: each of two opponents sacrifices theirs on entering
    @Test
    fun gorerenderSacrificesForCastingAndEveryOpponentSacrifices() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", hawk)
        alice.hand(gorerender)
        bob.battlefield(bear)
        carol.battlefield(Cards.invent("Dusk Hawk", "{1}", "Creature — Bird", "", "1/1"))
        alice.casts(gorerender)
        resolveAll()
        expect {
            alice.graveyard has hawk
            bob.graveyard has bear
            carol.graveyard has "Dusk Hawk"
            card(gorerender).zone shouldBe Zone.Battlefield
        }
    }

    // CR 118.8: the discard is a cost, so the card is gone before the draw
    @Test
    fun thrillDiscardsAsACostThenDraws() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(thrill, "Swamp")
        alice.library("Island", "Forest")
        alice.casts(thrill)
        resolveAll()
        expect {
            alice.graveyard has "Swamp"
            alice.hand has "Island"
            alice.hand has "Forest"
        }
    }

    // CR 118.8, 601.2b: with no creature to sacrifice the spell can't be cast
    @Test
    fun mendingCantBeCastWithoutACreature() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(mending)
        assertFailsWith<Throwable> { alice.casts(mending) }
    }

    // CR 118.8: the sacrificed creature is the cost, then the spell draws two
    @Test
    fun mendingSacrificesACreatureAsACost() = scenario {
        alice.battlefield("Swamp", "Swamp", hawk)
        alice.hand(mending)
        alice.library("Island", "Forest")
        alice.casts(mending)
        resolveAll()
        expect {
            alice.graveyard has hawk
            alice.hand has "Island"
            alice.hand has "Forest"
        }
    }
}
