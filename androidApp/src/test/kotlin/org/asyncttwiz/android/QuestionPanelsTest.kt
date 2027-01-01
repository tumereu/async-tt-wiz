package org.asyncttwiz.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.api.CardType
import arcanum.api.Subtype
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.Share
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.setup
import org.asyncttwiz.protocol.AccountIdentity
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width

/**
 * STK-030, STK-181, STK-182 (owner playtest 2026-11-06): every question panel shows, without holding, the sentence it asks about and any
 * cost in its symbols. One picture per decision kind the app shows in an open choice's panel ([DecisionPanelContent])
 * that no game screenshot covers: the panel as Alice sees it above her hand, its source a Storm Spark of hers, asking
 * the question of an invented sentence. The kinds a game reaches are pictured elsewhere: May, ChooseOption,
 * ChooseObjects and OrderTriggers in OffspringForageWalkthroughTest, Targets and Modes in ChoiceSourceTest, Announce in
 * CastPanelChoicesTest, a combat Divide in EngineChoiceScreenTest. Random and NamedCard are never shown: the host
 * answers them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class QuestionPanelsTest {
    @get:Rule val compose = createComposeRule()
    private val kit = EngineTableKit()

    @After fun forget() = AutomatumBoards.reset()

    /** The questions of a panel: the engine's state, the answers given, the listed answers and the mana picked. */
    private class Questions(override val engine: GameState, private val listed: List<Answer> = emptyList(),
        /** The payment a "you may pay" goes on to (STK-049, STK-168), its suggestion picked as with Autotap on. */
        private val payment: Decision.ManaPayment? = null) : FlowQuestions {
        val answers = mutableListOf<Answer>()
        var preference: List<ReplacementOption>? = null
        override val mana = mutableStateListOf<ManaUse>().apply { payment?.let { addAll(it.suggestion) } }
        override fun atwCard(id: ObjectId): String? = (id as? ObjectId.Card)?.card?.value
        override fun answer(answer: Answer): Boolean { answers += answer; return true }
        /** The orders sent with the last answer (I-D48). */
        var orders: List<Answer.Objects> = emptyList()
        override fun answerWith(answer: Answer, then: List<Answer.Objects>): Boolean { orders = then; return answer(answer) }
        override fun listedAnswers(): List<Answer> = listed
        override val paid: Boolean get() = mana.isNotEmpty()
        override fun toggleMana(group: List<ManaUse>) { if (mana.any { it in group }) mana.removeAll(group) else mana += group.first() }
        override fun paymentAfter(decision: Decision): Decision.ManaPayment? = payment.takeIf { decision is Decision.May }
        override fun payMana(): Boolean { answers += Answer.ManaPayment(mana.toList()); return true }
        override fun answerReplacements(decision: Decision.ChooseReplacement, preference: List<ReplacementOption>): Boolean {
            this.preference = preference; return answer(Answer.Replacement(preference.first().index))
        }
    }

    private fun spark(): ObjectId = kit.hand("Storm Spark").first()

    /** Shows [decision]'s panel above an empty table, its source the Storm Spark, the sentence [line] under its title; [slot]: the main
     * button's, which then holds its OK (TRN-114); [perObject]: the rows of a question asked once per object (STK-254). */
    private fun show(decision: Decision, line: String?, listed: List<Answer> = emptyList(), withSource: Boolean = true,
        payment: Decision.ManaPayment? = null, catalog: CardNameSuggestions? = null, slot: MainSlot? = null,
        perObject: PerObjectChooser? = null, state: GameState = kit.state()): Questions {
        val questions = Questions(state, listed, payment)
        val play = kit.alice.play()
        val source = if (withSource) choiceCardOf(questions, play, kit.f.a, spark()) else null
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalChoiceFrame provides ChoiceFrame(kit.f.a), LocalMainSlot provides slot,
                        LocalPlayerAccounts provides mapOf(kit.f.a to AccountIdentity(kit.f.a, "Alice"), kit.f.b to AccountIdentity(kit.f.b, "Bob")),
                        LocalCardNameSuggestions provides (catalog ?: CardNameSuggestions { _, _ -> emptyList() })) {
                        // STK-044: in landscape a panel is at most 420 dp wide from the table's left edge
                        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xffe6ece9)), contentAlignment = Alignment.BottomStart) {
                            Box(Modifier.width(if (maxWidth > maxHeight) 420.dp else maxWidth)) {
                                DecisionPanelContent(questions, false, {}, play, mapOf(kit.f.a to "Alice", kit.f.b to "Bob"), decision, source, line,
                                    perObject = perObject)
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        if (line != null) compose.onNodeWithContentDescription("Question: $line").assertExists()
        return questions
    }

    private fun id(name: String) = DecisionId("question/$name")

    private fun redPayment(mountain: ObjectId) = Decision.ManaPayment(id("pay"), kit.me, spark(), arcanum.api.ManaCost.parse("{R}")!!,
        listOf(ManaUse.Ability(mountain, arcanum.engine.view.AbilityOrigin.Printed(0, 0), arcanum.api.Color.Red)),
        listOf(ManaUse.Ability(mountain, arcanum.engine.view.AbilityOrigin.Printed(0, 0), arcanum.api.Color.Red)))

    // STK-030, STK-187, CR 118.12 (owner gallery review, 2026-11-06, bug: no decline): the choice panel's own form of "unless its controller
    // pays {R}": "Pay {R}" with the sources Autotap picks already tapped (changeable) and "Don't pay" beside Pay. On the table such a
    // payment is the slim bar with its sources tapped there (STK-049, STK-168, owner playtest 2026-11-09: PayOnTableTest)
    @Test fun aCostYouMayPayOrDecline() {
        kit.opening()
        kit.playLand()
        val mountain = kit.field("Mountain").first()
        val text = "Counter target spell unless its controller pays {R}."
        val may = Decision.May(id("may-pay"), kit.me, spark(), text, arcanum.api.Cost(listOf(arcanum.api.CostPart.Mana(arcanum.api.ManaCost.parse("{R}")!!))))
        val q = show(may, null, payment = redPayment(mountain))
        compose.onNodeWithContentDescription("Question: $text").assertExists()
        compose.onNode(hasText("Pay {R}") and isHeading()).assertExists()
        compose.onNodeWithContentDescription("Mana source Mountain R, tapped", substring = true).assertExists()
        compose.onNodeWithText("Don't pay").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/mana-payment.png",
            "A cost to pay as something resolves: the panel is titled \"Pay\" with the red mana symbol, the sentence asking for it under the title, Alice's Mountain already tapped sideways by Autotap, \"Paid\" under it, and Don't pay beside Pay in the bottom row.")
        compose.onNodeWithText("Don't pay").performClick()
        assertEquals(listOf<Answer>(Answer.YesNo(false)), q.answers)
        compose.onNodeWithText("Pay").performClick()
        assertEquals(Answer.ManaPayment(redPayment(mountain).suggestion), q.answers.last())
    }

    // STK-030, STK-049, CR 508.1h: a cost the rules make one pay (no "you may") has no decline: only Pay
    @Test fun aCostYouMustPayHasNoDecline() {
        kit.opening()
        kit.playLand()
        val mountain = kit.field("Mountain").first()
        val q = show(redPayment(mountain).copy(suggestion = emptyList()), null)
        compose.onNode(hasText("Pay {R}") and isHeading()).assertExists()
        compose.onNodeWithText("Don't pay").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mana source Mountain R", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pay").performClick()
        assertEquals(1, q.answers.size)
    }

    // STK-259, STK-254 (independent review, 2026-12-24: No and Yes stood under no question): "you may cast the copy" of each card exiled, asked
    // card by card: the question naming the card asked about now stands once above the rows, which keep one height; Yes answers it
    @Test fun aYesOrNoPerCardShowsItsQuestion() {
        kit.opening()
        val sparks = kit.hand("Storm Spark").let { listOf(it[0], it.getOrNull(1) ?: it[0]) }
        val question = "Cast Storm Spark without paying its mana cost?"
        val q = show(Decision.May(id("cast-copy"), kit.me, spark(), question),
            "Exile each instant and sorcery card from your graveyard. For each card exiled this way, copy it, and you may cast the copy without paying its mana cost.",
            perObject = PerObjectChooser(listOf(PerObjectRow(listOf(sparks[0]), PerObjectRow.Step.Answered("don't cast it")),
                PerObjectRow(listOf(sparks[1]), PerObjectRow.Step.Current))))
        compose.onAllNodesWithContentDescription("Question: $question").assertCountEquals(1)
        // STK-254 (owner, 2026-12-24): these cards aren't on the battlefield, so the hint doesn't send her there
        compose.onNodeWithText("Answer for each card in turn. Tap a card to find it on the table.").assertExists()
        val asked = compose.onNodeWithContentDescription("Question: $question").fetchSemanticsNode().boundsInRoot
        val rows = (0..1).map { compose.onNodeWithTag(perObjectRowTag(it), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        assertTrue(asked.bottom <= rows[0].top + 1f, "above the rows: $asked, ${rows[0]}")
        assertEquals(rows[0].height, rows[1].height, "one height for every row")
        compose.onRoot().captureShot("$SCREENSHOTS/per-object/cast-each.png",
            "A spell lets Alice cast a copy of each card it exiled, asked card by card: the question \"$question\" stands above the rows, the first card answered, the second highlighted with No and Yes.")
        compose.onNodeWithText("Yes").performClick()
        assertEquals(listOf<Answer>(Answer.YesNo(true)), q.answers)
    }

    // STK-181, STK-259: a question that only repeats a clause of the text above it isn't shown again
    @Test fun aYesOrNoPerCardInTheTextIsntRepeated() {
        kit.opening()
        val question = "You may pay 2 life."
        show(Decision.May(id("pay-each"), kit.me, spark(), question), "For each creature you control, draw a card. You may pay 2 life.",
            perObject = PerObjectChooser(listOf(PerObjectRow(listOf(spark()), PerObjectRow.Step.Current))))
        compose.onNodeWithContentDescription("Question: $question").assertDoesNotExist()
    }

    // STK-030, STK-181: choosing a colour: the sentence, then a swatch button per colour
    @Test fun aColour() {
        kit.opening()
        val line = "Choose a color. Creatures you control of the chosen color get +1/+1 until end of turn."
        val q = show(Decision.ChooseColor(id("color"), kit.me, spark(), arcanum.api.Color.all), line)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/color.png",
            "Choosing a colour: the panel is titled \"Choose a colour\" with the sentence under it, \"Tap one.\", and a button with a swatch for each of the five colours.")
        // STK-287, CR 105.4: colourless is no colour
        compose.onNodeWithText("Colorless").assertDoesNotExist()
        compose.onNodeWithText("Green").performClick()
        assertEquals(listOf<Answer>(Answer.ColorChoice(arcanum.api.Color.Green)), q.answers)
    }

    // STK-287 (owner, 2026-12-23), CR 106.7: "one mana of any type that a land you control could produce" with a land that makes {C}: a
    // {C} button after the colours, which answers colourless
    @Test fun aColourOrColorless() {
        kit.opening()
        val line = "{T}: Add one mana of any type that a land you control could produce."
        val q = show(Decision.ChooseColor(id("color-colorless"), kit.me, spark(), listOf(arcanum.api.Color.Blue, arcanum.api.Color.Green), colorless = true), line)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/color-colorless.png",
            "Choosing the type of mana a land could produce: the panel is titled \"Choose a type of mana\", with the swatch buttons Blue and Green, then a {C} button, Colorless, after them.")
        // owner, 2026-12-27: colourless is no colour
        compose.onNode(hasText("Choose a type of mana") and isHeading()).assertExists()
        compose.onNodeWithText("Colorless").performClick()
        assertEquals(listOf<Answer>(Answer.Colorless), q.answers)
    }

    // STK-263 (owner, 2026-12-23), CR 106.1a: two mana of different colours: one panel where two colours are tapped on, then OK; OK
    // waits for exactly two, and a tap takes a colour back off
    @Test fun twoDifferentColours() {
        kit.opening()
        val line = "{T}: Add two mana of different colors."
        val q = show(Decision.ChooseColors(id("colors"), kit.me, spark(), arcanum.api.Color.all, 2, 2), line)
        compose.onNode(hasText("Choose two colours") and isHeading()).assertExists()
        compose.onNodeWithText("Tap two different colours, then OK.").assertExists()
        compose.onNodeWithText("Red").performClick()
        compose.onNodeWithText("OK").assertIsNotEnabled()
        compose.onNodeWithText("Blue").performClick()
        compose.onNodeWithText("Blue").performClick()
        compose.onNodeWithText("Green").performClick()
        compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/colors-two.png",
            "Two mana of different colours: the panel is titled \"Choose two colours\" with the ability under it, \"Tap two different colours, then OK.\", a chip with a swatch for each colour, Red and Green tapped on (Blue tapped on and off again), and OK.")
        compose.onNodeWithText("OK").assertIsEnabled().performClick()
        assertEquals(listOf<Answer>(Answer.Colors(listOf(arcanum.api.Color.Red, arcanum.api.Color.Green))), q.answers)
    }

    // STK-263 (owner, 2026-12-23), CR 105.1: the color or colors of your choice: any number of colours but none, then OK
    @Test fun oneOrMoreColours() {
        kit.opening()
        val line = "{T}: Target creature becomes the color or colors of your choice until end of turn."
        val q = show(Decision.ChooseColors(id("colors-any"), kit.me, spark(), arcanum.api.Color.all, 1, 5), line)
        compose.onNode(hasText("Choose one or more colours") and isHeading()).assertExists()
        compose.onNodeWithText("OK").assertIsNotEnabled()
        for (color in listOf("White", "Blue", "Black")) compose.onNodeWithText(color).performClick()
        compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/colors-any.png",
            "The color or colors of your choice: the panel is titled \"Choose one or more colours\" with the ability under it, \"Tap one or more colours, then OK.\", and White, Blue and Black tapped on.")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Colors(listOf(arcanum.api.Color.White, arcanum.api.Color.Blue, arcanum.api.Color.Black))), q.answers)
    }

    // STK-030, STK-181, STK-041, STK-194: a creature type: the sentence, a field narrowing every creature type of the rules
    @Test fun aCreatureType() {
        kit.opening()
        val line = "As this creature enters, choose a creature type."
        show(Decision.ChooseSubtype(id("creature-type"), kit.me, spark(), null), line)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/creature-type.png",
            "Choosing a creature type: the panel is titled \"Choose a creature type\" with the sentence under it, a field to narrow the list and the rules' creature types to tap.")
    }

    // STK-030, STK-181: one of listed types (a basic land type): the sentence, a button per type
    @Test fun aListedType() {
        kit.opening()
        val line = "Choose a basic land type. This land becomes that type until end of turn."
        val types = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").map(::Subtype)
        show(Decision.ChooseSubtype(id("land-type"), kit.me, spark(), types), line, listed = types.map { Answer.SubtypeChoice(it) })
        compose.onNodeWithText("Forest").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/land-type.png",
            "Choosing a basic land type: the panel is titled \"Choose a type\" with the sentence under it and a button for each of the five basic land types.")
    }

    // STK-030, STK-181: a card type: the sentence, a button per type
    @Test fun aCardType() {
        kit.opening()
        val line = "Choose a card type. Reveal the top card of your library; if it's the chosen type, put it into your hand."
        val types = listOf(CardType.Artifact, CardType.Creature, CardType.Enchantment, CardType.Instant, CardType.Land, CardType.Sorcery)
        show(Decision.ChooseCardType(id("card-type"), kit.me, spark(), types), line, listed = types.map { Answer.CardTypeChoice(it) })
        compose.onRoot().captureShot("$SCREENSHOTS/questions/card-type.png",
            "Choosing a card type: the panel is titled \"Choose a card type\" with the sentence under it and a button for each type offered.")
    }

    /** Every card's name as the card records would offer them (invented). */
    private val catalog = CardNameSuggestions { text, _ ->
        listOf("Spark Elemental", "Spark Lantern", "Sparkwing Drake", "Storm Spark", "Mountain Sprite").filter { it.contains(text, ignoreCase = true) }
    }

    // STK-030, STK-041, STK-193, CR 201.4 (owner gallery review, 2026-11-06): naming a card is a search field autocompleting card
    // names, never free text: Alice's own library first (a card-stack icon), then cards she sees (an eye), then every card;
    // the effect's "nonland" leaves out the Mountains; OK only once a name is chosen
    @Test fun aCardName() {
        kit.opening()
        val line = "Choose a nonland card name. Spells with the chosen name cost {2} more to cast."
        val q = show(Decision.ChooseCardName(id("card-name"), kit.me, spark(),
            arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Land))), line, catalog = catalog)
        compose.onNodeWithText("OK").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Storm Spark, in your library").assertExists()
        compose.onNodeWithContentDescription("Mountain, in your library").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mountain, seen this game").assertDoesNotExist()
        compose.onNodeWithContentDescription("Card name").performTextInput("spar")
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Spark Lantern, a card").fetchSemanticsNodes().isNotEmpty() }
        // Each name once, in its first group
        compose.onAllNodesWithContentDescription("Storm Spark, ", substring = true).assertCountEquals(1)
        compose.onNodeWithContentDescription("Storm Spark, in your library").performClick()
        // The tap writes the name in the field; the card records' search for it runs off the main thread: wait until its
        // result is shown (only Storm Spark left, the other names gone) before the picture
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(", a card", substring = true).fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithContentDescription("Storm Spark, in your library, chosen").fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("OK").assertIsEnabled()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/card-name.png",
            "Naming a card: the panel is titled \"Name a card\" with the sentence under it, the search field holding Storm Spark, and the names containing it: Storm Spark from Alice's library with a card-stack icon, chosen; OK is enabled.")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.CardName("Storm Spark")), q.answers)
    }

    // STK-041, STK-193, CR 201.4 (owner gallery review, 2026-11-06): a name only written, not one of the cards, isn't taken
    @Test fun aWrittenNameMustBeACard() {
        kit.opening()
        show(Decision.ChooseCardName(id("card-name"), kit.me, spark(), arcanum.api.ObjectFilter.Any), null, catalog = catalog)
        compose.onNodeWithContentDescription("Card name").performTextInput("Sparkly Nonsense")
        compose.waitForIdle()
        compose.onNodeWithText("OK").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Card name").performTextReplacement("storm spark")
        compose.waitForIdle()
        compose.onNodeWithText("OK").assertIsEnabled()
    }

    // STK-041 (independent review, 2026-12-24: "No card's name has that in it." also stood there while the card records were searched and when
    // they couldn't be): nothing is said while they are searched; a search that fails says why, with Retry; an empty one says that no name has it
    @Test fun aNameSearchSaysWhatBecameOfIt() {
        kit.opening()
        val none = "No card's name has that in it."
        val unread = "Card records could not be read. Try again."
        val gate = java.util.concurrent.CountDownLatch(1)
        var broken = true
        show(Decision.ChooseCardName(id("card-name"), kit.me, spark(), arcanum.api.ObjectFilter.Any), null, catalog = CardNameSuggestions { text, _ ->
            when {
                text == "slowly" -> gate.await(20, java.util.concurrent.TimeUnit.SECONDS)
                text == "broken" && broken -> error("the records' file is damaged")
                text == "missing" -> throw org.asyncttwiz.storage.CatalogNotInstalledException()
            }
            emptyList()
        })
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        compose.onNodeWithContentDescription("Card name").performTextInput("slowly")
        compose.waitForIdle()
        assertTrue(!shown(none), "still searching: nothing is said")
        gate.countDown()
        compose.waitUntil(5_000) { shown(none) }
        compose.onNodeWithContentDescription("Card name").performTextReplacement("missing")
        compose.waitUntil(5_000) { shown("Card records are not installed. Download card records, then search.") }
        compose.onNodeWithContentDescription("Card name").performTextReplacement("broken")
        compose.waitUntil(5_000) { shown(unread) }
        assertTrue(!shown(none))
        broken = false
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(5_000) { shown(none) }
        assertTrue(!shown(unread), "searched again")
    }

    // STK-041 (owner gallery review, 2026-11-06): the name search while typing, in landscape (the panel 420 dp wide at the
    // table's left): Alice's own library's names first, then every card's
    @Test @Config(qualifiers = "w892dp-h412dp-land-mdpi") fun aCardNameInLandscape() {
        kit.opening()
        show(Decision.ChooseCardName(id("card-name"), kit.me, spark(),
            arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Land))), "Choose a nonland card name.", catalog = catalog)
        compose.onNodeWithContentDescription("Card name").performTextInput("sp")
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Spark Lantern, a card").fetchSemanticsNodes().isNotEmpty() }
        // The field's cursor blinks on the test clock, which the wait above moved on by a varying amount: the clock stops
        // and the cursor is set anew after "sp" (restarting its blink, shown), so the picture always has it
        compose.mainClock.autoAdvance = false
        val field = compose.onNodeWithContentDescription("Card name")
        field.performTextInputSelection(androidx.compose.ui.text.TextRange(0))
        compose.mainClock.advanceTimeByFrame()
        field.performTextInputSelection(androidx.compose.ui.text.TextRange(2))
        compose.mainClock.advanceTimeByFrame()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/card-name-landscape.png",
            "Naming a card in landscape while typing: the panel at the table's left holds the search field with \"sp\" and the names to tap: Storm Spark from Alice's library with a card-stack icon first, then every card's names; OK waits for a tap.")
    }

    // STK-030, STK-186, STK-181: a number: the sentence, − value +, OK; the value's area keeps its width for up to 4 digits (owner gallery
    // review, 2026-11-06)
    @Test fun aNumber() {
        kit.opening()
        val line = "Choose a number from 0 to 5. Each player mills that many cards."
        show(Decision.ChooseNumber(id("number"), kit.me, spark(), 0, 5), line)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/number.png",
            "Choosing a number: the panel is titled \"Choose a number\" with the sentence under it, − 0 + with the 0 in a box wide enough for four digits, and OK.")
    }

    // STK-023, STK-139, STK-030, STK-186 (owner gallery review, 2026-11-06): a tap on the number opens a numeric input in its place for any
    // value; − and + stay where they are up to 4 digits
    @Test fun aNumberIsTyped() {
        kit.opening()
        val q = show(Decision.ChooseNumber(id("number"), kit.me, spark(), 0, null), "Choose a number. Each player mills that many cards.")
        val plus = compose.onNodeWithContentDescription("One more").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("Value 0").performClick()
        compose.onNodeWithContentDescription("Number").performTextReplacement("1234")
        compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/number-input.png",
            "A tap on the number of \"Choose a number\" opens the numeric input in its place: 1234 written in its field, a check and a cross beside it and \"0 or more\" under it.")
        compose.onNodeWithContentDescription("Use this number").performClick()
        compose.onNodeWithContentDescription("Value 1234").assertExists()
        assertEquals(plus, compose.onNodeWithContentDescription("One more").fetchSemanticsNode().boundsInRoot, "+ stays put at 4 digits")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Number(1234)), q.answers)
    }

    // STK-023, STK-139, STK-030, STK-186: a written number outside the range isn't taken: the range says why
    @Test fun aNumberOutOfRangeIsRefused() {
        assertEquals("At most 5.", numberProblem("7", 0, 5))
        assertEquals("At least 1.", numberProblem("0", 1, null))
        assertEquals(null, numberProblem("3", 0, 5))
        assertEquals("Write a number.", numberProblem(" ", 0, 5))
        assertEquals("From 0 to 5", numberRange(0, 5))
        assertEquals("0 or more", numberRange(0, null))
    }

    // STK-139, STK-186, TRN-114 (independent review, 2026-12-24: OK dropped a number written in the numeric input unless its check was
    // pressed first): OK takes the number as written; one that can't be taken greys OK with the input's own words
    @Test fun okTakesTheNumberAsWritten() {
        kit.opening()
        val slot = MainSlot()
        val q = show(Decision.ChooseNumber(id("number"), kit.me, spark(), 0, 5), "Choose a number from 0 to 5. Each player mills that many cards.", slot = slot)
        compose.onNodeWithContentDescription("Value 0").performClick()
        fun write(text: String) { compose.onNodeWithContentDescription("Number").performTextReplacement(text); compose.waitForIdle() }
        write("7")
        assertEquals("At most 5.", slot.action!!.refusal)
        write("")
        assertEquals("Write a number.", slot.action!!.refusal)
        write("4")
        assertEquals(null, slot.action!!.refusal)
        compose.runOnIdle { slot.action!!.run() }
        assertEquals(listOf<Answer>(Answer.Number(4)), q.answers)
    }

    // STK-139, TRN-114, CR 601.2d (independent review, 2026-12-24): the shares of a division as written, once they add up
    @Test fun okDividesAsWritten() {
        kit.opening()
        val slot = MainSlot()
        val (bob, alice) = TargetRef.Player(kit.other) to TargetRef.Player(kit.me)
        val q = show(Decision.Divide(id("divide"), kit.me, spark(), 3, listOf(bob, alice), 1, suggested = listOf(Share(bob, 2), Share(alice, 1))),
            "Storm Spark deals 3 damage divided as you choose among one or two targets.", slot = slot)
        compose.onNodeWithContentDescription("Value 2").performClick()
        compose.onNodeWithContentDescription("Number").performTextReplacement("1")
        compose.waitForIdle()
        assertEquals(CHOICE_INCOMPLETE, slot.action!!.refusal, "1 and 1 of 3")
        compose.onNodeWithContentDescription("Value 1").performClick()
        compose.onAllNodesWithContentDescription("Number")[1].performTextReplacement("2")
        compose.waitForIdle()
        assertEquals(null, slot.action!!.refusal)
        compose.runOnIdle { slot.action!!.run() }
        assertEquals(listOf<Answer>(Answer.Division(listOf(Share(bob, 1), Share(alice, 2)))), q.answers)
    }

    // STK-030, STK-186: a player: the sentence, a button per player with their avatar
    @Test fun aPlayer() {
        kit.opening()
        val line = "Choose a player. That player draws two cards."
        val q = show(Decision.ChoosePlayer(id("player"), kit.me, spark(), listOf(kit.me, kit.other)), line)
        // Owner gallery review (2026-11-06, bug): each player's avatar, not a generic icon
        compose.onNodeWithContentDescription("Alice's avatar", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Bob's avatar", useUnmergedTree = true).assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/player.png",
            "Choosing a player: the panel is titled \"Choose a player\" with the sentence under it and a button for Alice and one for Bob, each with their round avatar.")
        compose.onNodeWithText("Bob").performClick()
        assertEquals(listOf<Answer>(Answer.Player(kit.other)), q.answers)
    }

    // STK-186, CR 702.132a (independent review, 2026-12-24): the players a spell with assist asks about are buttons with their avatar and name
    // beside Nobody; their account ids aren't shown
    @Test fun aPlayerToAssistIsShownByName() {
        kit.opening()
        val q = show(Decision.ChooseOption(id("assist"), kit.me, spark(), listOf("nobody", kit.other.value), "Choose a player to assist"), null)
        compose.onNodeWithText("Nobody").assertExists()
        compose.onNodeWithContentDescription("Bob's avatar", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText(kit.other.value, substring = true, ignoreCase = true).assertCountEquals(0)
        compose.onNodeWithText("Bob").performClick()
        assertEquals(listOf<Answer>(Answer.Option(kit.other.value)), q.answers)
    }

    // STK-030, CR 601.2d: dividing a spell's damage among its targets: the sentence, a row per target with − share +
    @Test fun aDivision() {
        kit.opening()
        val line = "Storm Spark deals 3 damage divided as you choose among one or two targets."
        show(Decision.Divide(id("divide"), kit.me, spark(), 3, listOf(TargetRef.Player(kit.other), TargetRef.Player(kit.me)), 1,
            suggested = listOf(Share(TargetRef.Player(kit.other), 2), Share(TargetRef.Player(kit.me), 1))), line)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/divide.png",
            "Dividing a spell's damage: the panel is titled \"Divide 3\" with the sentence under it, a row for Bob with 2 and one for Alice with 1, each with − and +, and OK.")
    }

    // STK-295, CR 615.7: a prevention shield several sources hit at once: a row per source, no more prevented of one than it deals
    @Test fun aShieldsDivision() {
        kit.opening()
        val library = kit.state().player(kit.me).library
        val (spark, cub) = listOf("Storm Spark", "Ember Cub").map { TargetRef.Object(kit.scenario.cards(kit.state(), kit.me, library, it).first()) }
        val slot = MainSlot()
        val q = show(Decision.Divide(id("divide"), kit.me, null, 4, listOf(spark, cub), 0, suggested = listOf(Share(spark, 3), Share(cub, 1)),
            most = listOf(Share(spark, 3), Share(cub, 2)), prompt = "How much of the damage from each source is prevented? 4 in all."), null,
            withSource = false, slot = slot)
        // Owner, 2026-12-31: titled by what is divided
        compose.onNodeWithText("Divide 4 prevented damage").assertExists()
        compose.onNodeWithText("How much of the damage from each source is prevented? 4 in all.").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/divide-shield.png",
            "Dividing what a shield prevents: the panel is titled \"Divide 4 prevented damage\", asks how much of the damage from each source is prevented, and has a row for Storm Spark with 3 and one for Ember Cub with 1, each with − and +.")
        compose.onNodeWithContentDescription("Value 1").performClick()
        compose.onNodeWithContentDescription("Number").performTextReplacement("3")
        compose.waitForIdle()
        assertEquals("At most 2.", slot.action!!.refusal)
        compose.onNodeWithContentDescription("Number").performTextReplacement("2")
        compose.waitForIdle()
        assertEquals(CHOICE_INCOMPLETE, slot.action!!.refusal, "3 and 2 of 4")
        compose.onNodeWithContentDescription("Value 3").performClick()
        compose.onAllNodesWithContentDescription("Number")[0].performTextReplacement("2")
        compose.waitForIdle()
        compose.runOnIdle { slot.action!!.run() }
        assertEquals(listOf<Answer>(Answer.Division(listOf(Share(spark, 2), Share(cub, 2)))), q.answers)
    }

    // STK-030, STK-183, STK-184, CR 616.1 (owner gallery review, 2026-11-06): which replacement effects apply first is a drag-to-reorder
    // preference list, each row its card and whole text with a handle, in the engine's order at first; dragging the second
    // above the first and OK gives that order
    @Test fun aReplacementOrder() {
        kit.opening()
        val (a, b) = kit.hand("Storm Spark").take(2).let { it[0] to (it.getOrNull(1) ?: it[0]) }
        val prevent = ReplacementOption(0, a, "If a source would deal damage to you, prevent 1 of that damage.")
        val double = ReplacementOption(1, b, "If a source would deal damage to you, it deals double that damage to you instead.")
        val q = show(Decision.ChooseReplacement(id("replacement"), kit.me, null, listOf(prevent, double)), null)
        compose.onAllNodesWithContentDescription("Drag to reorder").assertCountEquals(2)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/replacement.png",
            "Which replacement effect applies first: the panel is titled \"Which applies first\" with its instruction and a full-width row per effect, numbered 1 and 2, each with a drag handle at its left, its card and its whole text, then OK.")
        val height = compose.onNodeWithContentDescription("Replacement: ${double.text}").fetchSemanticsNode().size.height.toFloat()
        compose.onAllNodesWithContentDescription("Drag to reorder")[1].performTouchInput {
            down(center)
            repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(0f, -height / 8)) }
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf(double, prevent), q.preference)
        assertEquals(listOf<Answer>(Answer.Replacement(1)), q.answers)
    }

    // CR 616.1, 616.1f (owner gallery review, 2026-11-06): the preference list answers later questions among the same
    // effects (matched by source and text, numbered anew), skipping those no longer there; a new effect is asked
    @Test fun aReplacementPreferenceAnswersLaterQuestions() {
        val x = ObjectId.Card(arcanum.engine.state.CardId("x"), 0); val y = ObjectId.Card(arcanum.engine.state.CardId("y"), 0)
        val z = ObjectId.Card(arcanum.engine.state.CardId("z"), 0)
        val preference = listOf(ReplacementOption(1, y, "Y"), ReplacementOption(0, x, "X"), ReplacementOption(2, z, "Z"))
        val preferred = org.asyncttwiz.automatum.ReplacementPreference
        assertEquals(ReplacementOption(0, x, "X"), preferred.preferred(listOf(ReplacementOption(0, x, "X"), ReplacementOption(1, z, "Z")), preference))
        assertEquals(ReplacementOption(1, z, "Z"), preferred.preferred(listOf(ReplacementOption(1, z, "Z")), preference))
        assertEquals(null, preferred.preferred(listOf(ReplacementOption(0, x, "X"), ReplacementOption(1, z, "W")), preference))
    }

    // STK-030, STK-186, CR 704.5j: the legend rule: no source, its sentence its instruction, the cards to keep one of
    @Test fun theLegendRule() {
        kit.opening()
        // Owner gallery review (2026-11-06, bug): the picture showed one card; its fixture took two Mountains of a hand
        // holding one
        val cards = kit.scenario.cards(kit.state(), kit.me, kit.state().player(kit.me).library, "Mountain").take(2)
        assertEquals(2, cards.size)
        show(Decision.LegendRule(id("legend"), kit.me, null, "Mountain", cards), null, withSource = false)
        compose.onNodeWithText("Tap the Mountain to keep; the others go to the graveyard.").assertExists()
        compose.onAllNodesWithContentDescription("Mountain").assertCountEquals(2)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/legend-rule.png",
            "The legend rule: the panel is titled \"Legend rule\", says \"Tap the Mountain to keep; the others go to the graveyard.\", shows the two cards and Keep.")
    }

    /** Three spells of Alice's library, a Storm Spark and two Ember Cubs, to be put in order by the engine's [question]; [line]: the sentence that asks. */
    private fun showOrder(question: String, line: String): Pair<Questions, List<ObjectId>> {
        kit.opening()
        val library = kit.state().player(kit.me).library
        val cards = kit.scenario.cards(kit.state(), kit.me, library, "Storm Spark").take(1) + kit.scenario.cards(kit.state(), kit.me, library, "Ember Cub").take(2)
        assertEquals(3, cards.size)
        return show(Decision.ChooseObjects(id("order"), kit.me, spark(), cards, 3, 3, question), line) to cards
    }

    // STK-054, CR 608.2g (owner, 2026-12-24): several spells to cast one after another: the title says what is put in order and the hint that 1 is
    // cast first, so it resolves last; OK answers them from 1 on
    @Test fun anOrderOfSpellsToCast() {
        val (q, cards) = showOrder("Order to cast, first cast first", "You may cast any number of spells from among them without paying their mana costs.")
        compose.onNode(hasText("Order to cast") and isHeading()).assertExists()
        compose.onNodeWithText("Drag them by their handles into order, then OK: 1 is cast first, so it resolves last.").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/order-to-cast.png",
            "Several spells to cast one after another as something resolves: the panel is titled \"Order to cast\", its hint says \"1 is cast first, so it resolves last.\", and the three spells are rows with their card and text, 1 at the top, each with a handle to drag it by.")
        // The first row dragged under the second, by its handle
        compose.onAllNodesWithContentDescription("Drag to reorder").onFirst().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, 8f)) }; up() }
        compose.waitForIdle()
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Objects(listOf(cards[1], cards[0], cards[2]))), q.answers)
    }

    // STK-054, CR 707.10d (owner, 2026-12-24): several copies to put on the Stack, 1 the first there, so it resolves last
    @Test fun anOrderOfCopies() {
        showOrder("Order the copies: the first one chosen goes on the Stack first", "Copy target instant or sorcery spell for each other target it could have.")
        compose.onNode(hasText("Order the copies") and isHeading()).assertExists()
        compose.onNodeWithText("Drag them by their handles into order, then OK: 1 goes on the Stack first, so it resolves last.").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/order-copies.png",
            "Several copies to put on the Stack: the panel is titled \"Order the copies\", its hint says \"1 goes on the Stack first, so it resolves last.\", and there is a row for each copy with its card and text, 1 at the top, each with a handle to drag it by.")
    }

    /** The card described [name] (the [nth] of them) in the panel's area [area]. */
    private fun inArea(area: String, name: String, nth: Int = 0) =
        compose.onAllNodes(hasContentDescription(name, substring = true) and hasAnyAncestor(hasContentDescription("$area area")))[nth]

    // STK-289, STK-054, CR 404.3 (owner, 2026-12-27): the cards going to your graveyard together: the one-area screen of cards put into a library, 1 the
    // top of the graveyard; OK answers them from the top down
    @Test fun anOrderOfAGraveyard() {
        val (q, cards) = showOrder(Decision.ChooseObjects.ORDER_INTO_GRAVEYARD, "Destroy all creatures.")
        compose.onNode(hasText("Order graveyard") and isHeading()).assertExists()
        compose.onNodeWithText("Drag the cards into order, or tap them in order: 1 goes on top.").assertExists()
        compose.onNodeWithText("Graveyard · 3").assertExists()
        compose.onAllNodesWithContentDescription("Drag to reorder").assertCountEquals(0)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/order-graveyard.png",
            "Three of your cards go to your graveyard together: the panel is titled \"Order graveyard\", its hint says \"1 goes on top.\", and its one area \"Graveyard\" holds the cards, numbered in the order they would lie in by themselves.")
        // Dragged past the last card: the Ember Cubs move up
        val from = inArea("Graveyard", "Storm Spark").fetchSemanticsNode().boundsInRoot
        val to = inArea("Graveyard", "Ember Cub", 1).fetchSemanticsNode().boundsInRoot
        inArea("Graveyard", "Storm Spark").performTouchInput {
            down(center)
            val way = androidx.compose.ui.geometry.Offset(to.right - from.center.x, to.center.y - from.center.y)
            repeat(20) { moveBy(way / 20f) }
            up()
        }
        compose.waitForIdle()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/order-graveyard-dragged.png",
            "The same panel after the first card, the Storm Spark, was dragged behind the others: an Ember Cub is now 1, on top of the graveyard, and the Storm Spark 3.")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Objects(listOf(cards[1], cards[2], cards[0]))), q.answers)
    }

    // STK-289, STK-178, CR 704.3: creatures that die together with no one card destroying them: the same panel without a source
    @Test fun anOrderOfAGraveyardOfNoOneCard() {
        kit.opening()
        val library = kit.state().player(kit.me).library
        val cards = kit.scenario.cards(kit.state(), kit.me, library, "Ember Cub").take(1) + kit.scenario.cards(kit.state(), kit.me, library, "Storm Spark").take(1)
        show(Decision.ChooseObjects(id("order"), kit.me, null, cards, 2, 2, Decision.ChooseObjects.ORDER_INTO_GRAVEYARD), null, withSource = false)
        compose.onNode(hasText("Order graveyard") and isHeading()).assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/order-graveyard-no-source.png",
            "Two cards go to your graveyard together and no one card put them there (creatures dying of damage at the same time): the same \"Order graveyard\" screen, with no source card at its right.")
    }

    // STK-289, STK-054, STK-043, CR 701.25a (owner, 2026-12-27): surveil in a game that asks for the order of graveyards: its Graveyard area is numbered too,
    // and OK sends the choice with the order of both areas
    @OptIn(arcanum.engine.state.ArcanumTestSetup::class)
    @Test fun aSurveilOrdersItsGraveyard() {
        kit.opening()
        val library = kit.state().player(kit.me).library
        val cards = kit.scenario.cards(kit.state(), kit.me, library, "Storm Spark").take(2) + kit.scenario.cards(kit.state(), kit.me, library, "Ember Cub").take(2)
        assertEquals(4, cards.size)
        val arranging = kit.state().deepCopy().also { it.setup.arrangesGraveyards = true }
        val q = show(Decision.ChooseObjects(id("surveil"), kit.me, spark(), cards, 0, 4, "Put into your graveyard"), "Surveil 4.", state = arranging)
        compose.onNodeWithText("Tap a card to move it between Top and Graveyard; drag to order them (1 on top).").assertExists()
        inArea("Top", "Ember Cub").performClick()
        compose.waitForIdle()
        inArea("Top", "Storm Spark").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Graveyard · 2").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/surveil-graveyard-order.png",
            "Surveil 4 in a game where the order of a graveyard matters: an Ember Cub, then a Storm Spark were tapped into the Graveyard area, which is numbered like Top: the Ember Cub 1, on top of the graveyard.")
        compose.onNodeWithText("OK").performClick()
        assertEquals(listOf<Answer>(Answer.Objects(listOf(cards[2], cards[0]))), q.answers)
        assertEquals(listOf(listOf(cards[1], cards[3]), listOf(cards[2], cards[0])), q.orders.map { it.chosen })
    }

    // STK-182, CR 118.12 (owner, 2026-12-24): the ways to pay a cost say on their buttons what each takes, on as many lines as that needs (a button's
    // text was cut to one line); a tap on one answers it
    @Test fun theWaysToPayACostAreSaidWhole() {
        val ways = listOf("sacrifice an artifact or creature", "return two other untapped creatures you control to their owner's hand", "pay 5 life")
        val q = show(Decision.ChooseOption(id("ways"), kit.me, spark(), ways), "You may ${ways[0]}, ${ways[1]}, or ${ways[2]}. If you do, draw a card.")
        val lines = ways.map { way ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithText(way.replaceFirstChar { it.uppercase() }, useUnmergedTree = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
            assertTrue(!layouts.single().hasVisualOverflow && layouts.single().let { !it.isLineEllipsized(it.lineCount - 1) }, "\"$way\" is cut off")
            layouts.single().lineCount
        }
        assertEquals(listOf(1, 2, 1), lines)
        compose.onRoot().captureShot("$SCREENSHOTS/questions/ways-to-pay.png",
            "A cost that can be paid in three ways: each button says what its way takes (\"Sacrifice an artifact or creature\", \"Pay 5 life\"), the longest on two lines.")
        compose.onNodeWithText("Pay 5 life").performClick()
        assertEquals(listOf<Answer>(Answer.Option("pay 5 life")), q.answers)
    }

    // STK-030, STK-181, STK-023, STK-136, STK-047, STK-142 (owner gallery review 2026-11-25: every choice shows its ability's whole
    // text): a spell's question shows the spell's whole text; a permanent's the abilities naming what is chosen, else its whole text
    @Test fun aSpellsQuestionShowsItsWholeText() {
        val text = "Ember Burst deals X damage to any target.\nYou gain 1 life."
        assertEquals("Ember Burst deals X damage to any target.\nYou gain 1 life.", spellText(text))
        assertEquals(null, spellText(null))
        val permanent = "Flying\nAs this creature enters, choose a color. It gets +1/+1 while you control a permanent of that color."
        val color = Decision.ChooseColor(id("c"), kit.me, null, arcanum.api.Color.all)
        assertEquals("As this creature enters, choose a color. It gets +1/+1 while you control a permanent of that color.",
            askedAbilities(permanent, color))
        val x = Decision.Announce(id("x"), kit.me, null, "X", 0)
        assertEquals(permanent, askedAbilities(permanent, x))
        assertEquals(null, askedAbilities(null, color))
    }

    // STK-030, SYS-064: a step Automatum can't do: its text, skipped
    @Test fun aSkippedStep() {
        kit.opening()
        show(Decision.Manual(id("manual"), kit.me, spark(), "Exchange control of two target creatures."), null)
        compose.onNodeWithText("Exchange control of two target creatures.").assertExists()
        compose.onRoot().captureShot("$SCREENSHOTS/questions/skipped.png",
            "A step Automatum can't do yet: the panel is titled \"Skipped\", says \"Automatum can't do this part yet: it is skipped.\" and shows the step's own text, with Done.")
    }
}
