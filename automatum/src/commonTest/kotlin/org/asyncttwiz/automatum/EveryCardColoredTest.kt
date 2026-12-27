package org.asyncttwiz.automatum

import arcanum.api.Color
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TBL-254 (owner, 2026-12-25; Painter's Servant's wording): an effect that colours every card. Its permanent has a chip with the chosen
 * colour, Inspect names the added colour on every card with what adds it, and no card's frame takes the colour (TBL-245).
 */
class EveryCardColoredTest {
    private companion object {
        const val TINTER = "Straw Tinter"
        const val SAGE = "Tinted Sage"
        const val GOLEM = "Tinted Golem"
        const val WARD = "Tinted Accord"
        /** Makes its controller's creatures black (their other colours gone). */
        val MOSS = arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition("Tinted Moss",
            arcanum.api.ManaCost.parse("{B}"), types = listOf(arcanum.api.CardType.Enchantment), abilities = listOf(arcanum.api.Ability.Static(
                listOf(arcanum.api.Mechanic.SetColors(listOf(arcanum.api.ColorRef.Literal(Color.Black)))),
                arcanum.api.Affected.Objects(arcanum.api.Objects.Each(arcanum.api.ObjectFilter.And(listOf(
                    arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature), arcanum.api.ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.You))))))))))
        init {
            Cards.invent(TINTER, "{2}", "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\n" +
                "All cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1/3")
            Cards.invent(SAGE, "{W}", "Creature — Human", "", "1/1")
            Cards.invent(GOLEM, "{1}", "Artifact Creature — Golem", "", "2/2")
            Cards.invent(WARD, "{G}", "Enchantment", "Creature spells you control can't be countered.")
        }
    }

    private val table = EngineTable()
    private val tinter = table.put(table.alice, Zone.Battlefield, TINTER).single().also { chosen(it, Color.Blue) }
    private val sage = table.put(table.bob, Zone.Battlefield, SAGE).single()
    private val inHand = table.put(table.alice, Zone.Hand, SAGE).single()
    private val inGraveyard = table.put(table.bob, Zone.Graveyard, GOLEM).single()
    private val inExile = table.put(table.bob, Zone.Exile, SAGE).single()
    private val bobsHand = table.put(table.bob, Zone.Hand, GOLEM).single()

    private fun chosen(card: String, color: Color) = table.update(card) { it.copy(linked = it.linked.with("color", NamedValue.Colors(listOf(color)))) }
    private fun computed(state: GameState = table.state()) =
        ComputedBoard.of(table.board(state, table.alice), table.base().definitions, table.definitions, table.alice, state, Engine.view(state))
    private fun ComputedBoard.lines(card: String) = effects(listOf(card), table.alice)[card].orEmpty().map { it.text }
    private fun ComputedBoard.added(card: String) = addedColors(listOf(card))[card].orEmpty().map { it.text }

    // TBL-254
    @Test
    fun theChosenColorIsAChipOnItsPermanentOnly() {
        val board = computed()
        assertEquals(listOf("Blue"), board.cards.getValue(tinter).marks)
        assertEquals(emptyList(), board.cards.getValue(sage).states)
        // Another Tinter that chose red: each names its own choice, and is the other's colour too
        val second = table.put(table.bob, Zone.Battlefield, TINTER).single().also { chosen(it, Color.Red) }
        val both = computed()
        assertEquals(listOf("Blue"), both.cards.getValue(tinter).states)
        assertEquals(listOf("Red"), both.cards.getValue(second).marks)
        assertEquals(listOf("White, also blue: $TINTER", "White and blue, also red: $TINTER"), both.lines(sage))
    }

    // TBL-254, TBL-113, TBL-136 (owner, 2026-12-27): no other permanent has a chip or a sparkle for it; one whose colours something else changed keeps both
    @Test
    fun noOtherPermanentIsMarkedForIt() {
        val golem = table.put(table.bob, Zone.Battlefield, GOLEM).single()
        val board = computed()
        for (card in listOf(sage, golem)) assertEquals(emptyList(), board.cards.getValue(card).marks)
        assertEquals(setOf(tinter), board.withEffects)
        assertEquals(setOf(tinter), board.wire().withEffects)
        // Bob's Moss makes his creatures black (their other colours gone), then the Tinter's blue is added
        table.putDefinition(table.bob, Zone.Battlefield, MOSS)
        table.update(tinter) { it.copy(timestamp = 1_000) }
        val both = computed()
        assertEquals(listOf("black"), both.cards.getValue(sage).marks)
        assertEquals(setOf(sage, golem, tinter), both.withEffects)
        assertTrue("Black, also blue: $TINTER" in both.lines(sage), "${both.lines(sage)}")
    }

    // TBL-254, TBL-104: the colours it had, the one added and what adds it; a card that is that colour already has no line
    @Test
    fun inspectNamesTheAddedColorInEveryZone() {
        val board = computed()
        assertEquals(listOf("White, also blue: $TINTER"), board.lines(sage))
        assertEquals(TINTER, board.effects(listOf(sage), table.alice).getValue(sage).single().source)
        assertEquals(listOf("Also blue: $TINTER"), board.lines(tinter))
        assertEquals(listOf("White, also blue: $TINTER"), board.added(inHand))
        assertEquals(listOf("Also blue: $TINTER"), board.added(inGraveyard))
        assertEquals(listOf("White, also blue: $TINTER"), board.added(inExile))
        chosen(tinter, Color.White)
        assertEquals(emptyList(), computed().added(inHand))
        // No colour chosen: nothing is added anywhere
        table.update(tinter) { it.copy(linked = arcanum.engine.state.Bindings.EMPTY) }
        val without = computed()
        assertEquals(emptyList(), without.lines(sage) + without.added(inHand) + without.cards.getValue(tinter).marks + without.cards.getValue(sage).marks)
    }

    // TBL-254, TBL-134, CR 707.10, 613.1e: a spell on the Stack and a copy of it, which is a spell without a card, each of the added colour
    @Test
    fun inspectNamesTheAddedColorOnASpellAndItsCopy() {
        val spell = table.put(table.bob, Zone.Stack, SAGE).single()
        table.put(table.bob, Zone.Battlefield, WARD)
        val state = table.state()
        val copy = ObjectId.StackItem("copy:1")
        fun item(id: ObjectId, kind: StackItemKind, copyOf: ObjectId? = null) =
            StackItem(id, kind, PlayerId(table.bob), table.obj(spell), null, timestamp = 100, copyOf = copyOf)
        state.apply(Change.StackItemAdded(item(table.obj(spell), StackItemKind.Spell), 0))
        state.apply(Change.StackItemAdded(item(copy, StackItemKind.SpellCopy(table.obj(spell)), table.obj(spell)), 1))
        val seen = Engine.view(state)[copy]!!
        assertEquals(listOf(Color.White, Color.Blue), seen.characteristics!!.colors)
        assertEquals(listOf(Color.White) to listOf<ObjectId>(table.obj(tinter)), seen.coloredWithAll!!.let { it.otherwise to it.by })
        val shown = table.board(state).stackEffects.single { it.isCopy }.frozen!!.id
        val board = computed(state)
        assertEquals(listOf("White, also blue: $TINTER"), board.added(spell))
        assertEquals(listOf("White, also blue: $TINTER"), board.added(shown))
        // What effects tell it is listed for the copy as for the spell
        val told = board.restrictions(listOf(spell, shown), table.alice)
        assertEquals(listOf(EffectChange("Can't be countered", WARD)), told[spell])
        assertEquals(told[spell], told[shown])
    }

    // TBL-254, TBL-245: the frames keep the tint of the colours the cards have without it, on the battlefield and off it
    @Test
    fun framesKeepTheirTint() {
        val board = computed()
        assertEquals(FrameTint.Mono('W'), board.cards.getValue(sage).frame)
        assertEquals(FrameTint.Colorless, board.cards.getValue(tinter).frame)
        assertEquals(FrameTint.Mono('W'), board.offBattlefield.getValue(inHand).frame)
        assertEquals(FrameTint.Colorless, board.offBattlefield.getValue(inGraveyard).frame)
        // Nothing is shown of the other player's hand
        assertEquals(null, board.offBattlefield[bobsHand])
    }
}
