@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ManaCost
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.view.Characteristics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * TBL-245 (owner, 2026-11-29): a card's frame takes a faint tint of its colours as Automatum works them out: mono its colour,
 * multicoloured gold, a hybrid card the gradient of its two colours, colourless silver; a land the colours of mana it can make.
 * TBL-246: the mana cost its frame shows.
 */
class CardFramesTest {
    init {
        Cards.invent("Ashen Vigil", "{1}{B}", "Creature — Zombie", "", "2/1")
        Cards.invent("Tidecaller Pact", "{W}{U}", "Instant", "Draw a card.")
        Cards.invent("Cinderhorn Mediator", "{R/W}{R/W}", "Creature — Minotaur", "", "2/2")
        Cards.invent("Hollow Lantern", "{3}", "Artifact", "")
        Cards.invent("Mossy Hollow", null, "Land — Forest", "")
        Cards.invent("Tidegrove Ford", null, "Land", "{T}: Add {G} or {U}.")
        Cards.invent("Prism Hollow", null, "Land", "{T}: Add one mana of any color.")
        Cards.invent("Dustwind Flats", null, "Land", "{T}: Add {C}.")
        Cards.invent("Triad Crossing", null, "Land", "{T}: Add {R}, {W}, or {B}.")
    }
    private val table = EngineTable()

    private fun frameOf(name: String): ComputedCard {
        val card = table.put(table.alice, Zone.Hand, name).single()
        val state = table.state()
        return ComputedBoard.of(table.board(state, table.alice), table.base().definitions, table.definitions, table.alice, state,
            Engine.view(state)).offBattlefield.getValue(card)
    }

    // TBL-245: one colour, its own tint
    @Test fun aMonocolouredCardTakesItsColour() = assertEquals(FrameTint.Mono('B'), frameOf("Ashen Vigil").frame)

    // TBL-245: two or more colours, gold
    @Test fun aMulticolouredCardIsGold() = assertEquals(FrameTint.Gold, frameOf("Tidecaller Pact").frame)

    // TBL-245: a hybrid card, the gradient of its colours in its symbol's order
    @Test fun aHybridCardIsTheGradientOfItsColours() = assertEquals(FrameTint.Pair('R', 'W'), frameOf("Cinderhorn Mediator").frame)

    // TBL-245: no colour, silver
    @Test fun aColourlessCardIsSilver() = assertEquals(FrameTint.Colorless, frameOf("Hollow Lantern").frame)

    // TBL-245: a land with a basic land type, the colour of its mana (CR 305.6)
    @Test fun aBasicTypedLandTakesItsManasColour() = assertEquals(FrameTint.Mono('G'), frameOf("Mossy Hollow").frame)

    // TBL-245: a land making two colours, their gradient as a dual land's frame
    @Test fun aDualLandIsTheGradientOfItsTwoColours() = assertEquals(FrameTint.Pair('G', 'U'), frameOf("Tidegrove Ford").frame)

    // TBL-245: a land making three colours or any colour, gold
    @Test fun aLandOfThreeOrAnyColourIsGold() {
        assertEquals(FrameTint.Gold, frameOf("Triad Crossing").frame)
        assertEquals(FrameTint.Gold, frameOf("Prism Hollow").frame)
    }

    // TBL-245: a land making only colourless mana, silver
    @Test fun aColourlessLandIsSilver() = assertEquals(FrameTint.Colorless, frameOf("Dustwind Flats").frame)

    // TBL-245: the colours as Automatum works them out: an effect that makes a green card blue makes it blue's tint
    @Test fun theTintFollowsTheColoursNotTheCost() {
        val greenMadeBlue = Characteristics(name = "Grove Stalker", manaCost = ManaCost.parse("{1}{G}"), colors = listOf(Color.Blue),
            types = listOf(CardType.Creature), power = 2, toughness = 2)
        assertEquals(FrameTint.Mono('U'), CardFrames.tint(greenMadeBlue))
        // a hybrid card made one colour is that colour; made three, gold
        val hybrid = Characteristics(name = "Mediator", manaCost = ManaCost.parse("{R/W}{R/W}"), colors = listOf(Color.White, Color.Blue, Color.Red),
            types = listOf(CardType.Creature))
        assertEquals(FrameTint.Gold, CardFrames.tint(hybrid))
    }

    // TBL-246: the mana cost as its symbols; none for a land
    @Test fun theManaCostIsItsSymbols() {
        assertEquals("{R/W}{R/W}", frameOf("Cinderhorn Mediator").manaCost)
        assertEquals("{1}{B}", frameOf("Ashen Vigil").manaCost)
        assertNull(frameOf("Dustwind Flats").manaCost)
    }
}
