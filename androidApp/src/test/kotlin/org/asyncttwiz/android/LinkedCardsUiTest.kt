package org.asyncttwiz.android

import androidx.compose.foundation.ScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import arcanum.api.RulesGlossary
import org.asyncttwiz.protocol.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.unit.dp
import kotlin.test.assertTrue

/**
 * TBL-241, TBL-242 (owner 2026-11-29, playtest N): the cards linked to a card in Inspect, at both ends, as small cards: Alice's
 * Banisher Cub exiled Bob's Ash Pup until it leaves the battlefield; Alice's Seer of Morrows keeps a face-down hideaway card.
 * TBL-209 (owner 2026-11-29): type chips first, a Saga's and a planeswalker's.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class LinkedCardsUiTest {
    @get:Rule val compose = createComposeRule()

    private fun card(name: String, typeLine: String, text: String = "", corner: String = "") = CardDefinition(name, listOf(DefinitionFace(
        name.lowercase().replace(' ', '-'), name, typeLine = typeLine, rulesText = text, corner = corner, scryfallId = placeholderPrinting(name))))

    private val banisher = card("Banisher Cub", "Creature — Cat Cleric", "When this creature enters, exile target creature an opponent " +
        "controls until this creature leaves the battlefield.", "2/2")
    private val pup = card("Ash Pup", "Creature — Elemental Dog", corner = "1/1")
    private val seer = card("Seer of Morrows", "Creature — Human Wizard", "Hideaway 4\nThis creature enters tapped.\nWhen this creature " +
        "leaves the battlefield, put the exiled card into its owner's hand.", "2/1")
    private val hidden = card("Doomfire", "Sorcery", "Doomfire deals 4 damage to each creature.")
    private val saga = card("Tale of Embers", "Enchantment — Saga", "(As this Saga enters and after your draw step, add a lore counter. " +
        "Sacrifice after III.)\nI — Scry 2.\nII — Draw a card.\nIII — Creatures you control get +1/+0 until end of turn.")
    private val walker = card("Ember Sage", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.\n[−3]: Destroy target creature.")

    /** A board of Alice's ("a") Cub and Seer, Bob's ("b") Pup in his exile and Alice's face-down hideaway card in hers. */
    private val board: TableBoard = run {
        val submitted = listOf(banisher, pup, seer, hidden).associateWith { SubmittedDefinition(DeckJson.digest(it), it) }
        fun play(id: String, definition: CardDefinition, owner: String, zone: PlayZone, faceDown: Boolean = false) = PlayCard(id,
            submitted.getValue(definition).digest, owner, "$owner/$zone", definition.faces[0].faceId, covered = faceDown, explicitlyCovered = faceDown)
        val cards = listOf(play("cub", banisher, "a", PlayZone.BATTLEFIELD), play("seer", seer, "a", PlayZone.BATTLEFIELD),
            play("pup", pup, "b", PlayZone.EXILE), play("doomfire", hidden, "a", PlayZone.EXILE, faceDown = true))
        val containers = listOf("a", "b").flatMap { owner -> PlayZone.entries.filter { it != PlayZone.STACK }.map { zone ->
            PlayContainer("$owner/$zone", zone, owner, cards.filter { it.containerId == "$owner/$zone" }.map { it.id }) } } +
            PlayContainer("stack", PlayZone.STACK)
        TableBoard(TableFixture.gameId, TableFixture.playId, "root", BoardState(listOf(PlayPlayer("a"), PlayPlayer("b")), cards, containers,
            TurnState("a")), submitted.values.toList())
    }

    private fun faces(definition: CardDefinition, own: Boolean, key: String = definition.name) =
        inspectFaces(InspectedCard.retained(definition), key = key, owner = if (own) OwnTableColor else OpponentTableColor)

    /** The board's card [id] as a small linked card for [viewer] ([shown]: they may look at it). */
    private fun small(id: String, viewer: String, shown: Boolean = true) = choiceCard(board, viewer, "linked/$id", id, shown, "a card")

    private fun show(groups: List<InspectGroup>, swipe: InspectSwipe? = null) = compose.setContent { MaterialTheme { NoRipples {
        InspectContent(groups, ScrollState(0), swipe)
    } } }

    private fun pin(swipe: InspectSwipe) {
        compose.runOnIdle { swipe.moved(-200f, 0f); assertTrue(swipe.released()) }
        compose.waitForIdle()
    }

    private fun section(title: String) = compose.onNode(hasContentDescription("Linked cards: $title"), useUnmergedTree = true)

    // TBL-241: held, the Cub's Inspect shows "Exiled with it" under the card with Bob's Pup as a small card in Bob's colour
    @Test fun theExilerShowsWhatItExiled() {
        show(listOf(InspectGroup("cub", faces(banisher, own = true), links = listOf(InspectLink("Exiled with it", listOf(small("pup", "a")))))),
            InspectSwipe())
        section("Exiled with it").assertExists()
        val picture = compose.onNodeWithContentDescription("Card image: Banisher Cub").getBoundsInRoot()
        assertTrue(section("Exiled with it").getBoundsInRoot().top >= picture.bottom, "under the card")
        compose.onNode(hasContentDescription("Ash Pup") and hasAnyAncestor(hasContentDescription("Linked cards: Exiled with it")),
            useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-exiler.png", "Alice holds her Banisher Cub, which exiled Bob's Ash Pup until it " +
            "leaves the battlefield, scrolled down: under the Cub's picture a dark panel titled \"Exiled with it\" with the Pup as a " +
            "small card outlined in Bob's colour (choice: one dark panel per link under the card's changes, the cards at the Panels card size).")
    }

    // TBL-242: the exiled Pup's Inspect says what holds it, with the Cub as a small card
    @Test fun theExiledCardNamesWhatHoldsIt() {
        val title = "Exiled by Banisher Cub until it leaves the battlefield"
        show(listOf(InspectGroup("pup", faces(pup, own = true), links = listOf(InspectLink(title, listOf(small("cub", "b")))))), InspectSwipe())
        section(title).assertExists()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-exiled.png", "Bob holds his Ash Pup in his exile view, scrolled down: under its picture " +
            "a dark panel says \"Exiled by Banisher Cub until it leaves the battlefield\" with Alice's Cub as a small card in her colour.")
    }

    // TBL-241 (owner, 2026-12-01): a crafted card's Inspect shows the cards used to craft it in their own panel, "Crafted from"
    @Test fun theCraftedCardShowsWhatItWasCraftedFrom() {
        show(listOf(InspectGroup("seer", faces(seer, own = true), links = listOf(InspectLink("Crafted from", listOf(small("pup", "a")))))),
            InspectSwipe())
        section("Crafted from").assertExists()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-crafted-from.png", "Alice holds her Seer of Morrows, crafted with Bob's Ash Pup, scrolled " +
            "down: under its picture a dark panel titled \"Crafted from\" with the Pup as a small card in Bob's colour.")
    }

    // TBL-242 (owner, 2026-12-01): a card used to craft another says so in its Inspect, with the crafted card as a small card
    @Test fun theMaterialNamesWhatItCrafted() {
        val title = "Used to craft Seer of Morrows"
        show(listOf(InspectGroup("pup", faces(pup, own = true), links = listOf(InspectLink(title, listOf(small("seer", "b")))))), InspectSwipe())
        section(title).assertExists()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-used-to-craft.png", "Bob holds his Ash Pup in exile, used to craft Alice's Seer of " +
            "Morrows, scrolled down: under its picture a dark panel says \"Used to craft Seer of Morrows\" with the Seer as a small card " +
            "in her colour (choice: the words \"Used to craft Seer of Morrows\").")
    }

    // TBL-241, TBL-131: pinned, the linked cards stay under the shrunk card, where a hold reaches them, the changes beside it
    @Test fun pinnedTheLinkedCardsStayUnderTheCard() {
        val swipe = InspectSwipe()
        show(listOf(InspectGroup("cub", faces(banisher, own = true), listOf(InspectChange("Entered this turn")),
            links = listOf(InspectLink("Exiled with it", listOf(small("pup", "a")))))), swipe)
        pin(swipe)
        val picture = compose.onNodeWithContentDescription("Card image: Banisher Cub").getBoundsInRoot()
        val panel = section("Exiled with it").getBoundsInRoot()
        assertTrue(panel.top >= picture.bottom && panel.right <= picture.right + 1.dp, "under the shrunk card: $panel, $picture")
        captureShot("$SCREENSHOTS/inspect/linked-pinned.png", "Alice's Banisher Cub in pinned Inspect: the shrunk card at the left with " +
            "\"Entered this turn\" beside it, and under it the \"Exiled with it\" panel with Bob's Ash Pup, which a hold inspects on top.")
    }

    // TBL-241, ZON-073: Alice's Seer of Morrows keeps a face-down hideaway card: Alice, who may look at it, sees it; Bob sees a card back
    @Test fun aFaceDownHideawayCardIsABackToTheOpponent() {
        show(listOf(InspectGroup("seer", faces(seer, own = true), links = listOf(InspectLink("Exiled with it", listOf(small("doomfire", "a")))))))
        compose.onNode(hasContentDescription("Doomfire") and hasAnyAncestor(hasContentDescription("Linked cards: Exiled with it")),
            useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-hideaway-own.png", "Alice holds her Seer of Morrows, scrolled down: \"Exiled with it\" " +
            "shows its face-down hideaway card, Doomfire, face up to her, who may look at it.")
    }

    @Test fun theOpponentSeesTheHideawayCardsBack() {
        show(listOf(InspectGroup("seer", faces(seer, own = false), links = listOf(InspectLink("Exiled with it",
            listOf(small("doomfire", "b", shown = false)))))))
        compose.onNode(hasContentDescription("Hidden card") and hasAnyAncestor(hasContentDescription("Linked cards: Exiled with it")),
            useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Doomfire", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Card inspection content").performTouchInput { swipeUp() }
        compose.waitForIdle()
        captureShot("$SCREENSHOTS/inspect/linked-hideaway-other.png", "Bob holds Alice's Seer of Morrows, scrolled down: \"Exiled with " +
            "it\" shows the face-down hideaway card as a card back, since he may not look at it.")
    }

    // TBL-209 (owner 2026-11-29): a Saga's type chip first, before the words of its text, though it prints its reminder text; pinned,
    // a tap shows what a Saga does
    @Test fun aSagaHasItsTypeChipFirst() {
        val swipe = InspectSwipe()
        show(listOf(InspectGroup("saga", faces(saga, own = true), reminders = cardReminders(saga))), swipe)
        val chips = compose.onAllNodesWithTag(RULES_REMINDER_TAG, useUnmergedTree = true)
        chips.assertCountEquals(2)
        chips[0].assertTextEquals("Saga")
        pin(swipe)
        chips[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText(RulesGlossary.types.getValue("saga").text, useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/inspect/type-chip-saga.png", "Pinned game Inspect of a Saga printing its own reminder text: under " +
            "the card the chips Saga, then Scry, and a tap on Saga shows what a Saga does in the dark rule popup above it (choice: " +
            "the explanation's words).")
    }

    // TBL-209 (owner 2026-11-29): a legendary planeswalker's Legendary and Planeswalker chips, Planeswalker explained when tapped
    @Test fun aPlaneswalkerHasItsTypeChips() {
        val swipe = InspectSwipe()
        show(listOf(InspectGroup("walker", faces(walker, own = true), reminders = cardReminders(walker))), swipe)
        val chips = compose.onAllNodesWithTag(RULES_REMINDER_TAG, useUnmergedTree = true)
        chips.assertCountEquals(2)
        pin(swipe)
        chips[1].performClick()
        compose.waitForIdle()
        compose.onNodeWithText(RulesGlossary.types.getValue("planeswalker").text, useUnmergedTree = true).assertExists()
        captureShot("$SCREENSHOTS/inspect/type-chip-planeswalker.png", "Pinned game Inspect of a legendary planeswalker: under the card " +
            "the chips Legendary and Planeswalker, and a tap on Planeswalker shows what a planeswalker does in the dark rule popup " +
            "(choice: the explanation's words).")
    }

}
