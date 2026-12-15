package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.fin.resolveAll
import kotlin.test.Test

/** Chunk 5 of THB, Mill: a planeswalker's gain-control ultimate aimed at one of two opponents, a mill that also fires a "put into your graveyard
 * from your library" trigger, and a "land card put into your graveyard from anywhere" lifegain. */
class ThbChunk05MillScenariosTest {
    private val carver = Cards.invent("Thb Eshiok, Carver of Dreads", "{4}{U}{B}", "Legendary Planeswalker — Ashiok", """
        [+2]: Draw a card. Each player mills two cards.
        [−5]: Put target creature card from a graveyard onto the battlefield under your control.
        [−11]: Gain control of all creatures target opponent controls.
    """.trimIndent(), loyalty = "4")
    private val devourer = Cards.invent("Thb Devourer of Recollection", "{U}{B}", "Creature — Nightmare", """
        Whenever one or more cards are put into your graveyard from your library, this creature gets +1/+1 until end of turn and can't be blocked this turn.
        {1}{U}{B}: Mill a card.
    """.trimIndent(), "2/1")
    private val dancer = Cards.invent("Thb Graveyard Dancer", "{1}{G}", "Enchantment Creature — Satyr Druid", """
        Whenever a land card is put into your graveyard from anywhere, you gain 1 life.
        {2}{G}: Mill a card.
    """.trimIndent(), "2/2")
    private val brute = Cards.invent("Thb Mill Brute", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val wisp = Cards.invent("Thb Mill Wisp", "{1}{U}", "Creature — Spirit", "", "2/2")

    // CR 613.1b, 115.1, 608.2c: only the creatures of the chosen opponent change hands, with three players
    @Test
    fun ultimateTakesOnlyTheChosenOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(carver, counters = listOf(CounterKind.Loyalty to 11))
        bob.battlefield(brute)
        carol.battlefield(wisp)
        alice.activates(carver, ability = 2, target = "bob")
        resolveAll()
        expect {
            brute.controller shouldBe alice.id
            wisp.controller shouldBe carol.id
        }
    }

    // CR 701.17a, 603.2c, 603.4: milling a card is cards put into the graveyard from the library: the creature grows and can't be blocked
    @Test
    fun millingFromTheLibraryTriggersTheDevourer() = scenario {
        alice.battlefield("Island", "Swamp", "Island", devourer)
        alice.library("Forest", "Forest")
        alice.activates(devourer, ability = 0)
        resolveAll()
        expect {
            devourer.power shouldBe 3
        }
    }

    // CR 603.2: a land milled is put into the graveyard from the library, a nonland is not a land card
    @Test
    fun onlyALandCardGainsLife() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", dancer)
        alice.library("Plains", brute)
        alice.activates(dancer, ability = 0)
        resolveAll()
        expect { alice.life shouldBe 21 }
        alice.activates(dancer, ability = 0)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }
}
