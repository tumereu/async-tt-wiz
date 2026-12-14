package org.asyncttwiz.e2e

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.api.RulesGlossary
import org.asyncttwiz.android.RULES_REMINDER_ICON_TAG
import org.asyncttwiz.android.RULES_REMINDER_TAG
import org.junit.Test
import java.util.UUID
import kotlin.test.assertTrue

/**
 * Owner decision 2026-11-19 (playtest N8): rules reminders as chips in Inspect, in a game and in a draft, for the keywords a
 * card prints without explaining them. The Cinder Lark prints "Flying, haste" without reminder text (its bestow and collect
 * evidence have theirs).
 */
class RulesRemindersTest : E2e() {
    private val chip = hasTestTag(RULES_REMINDER_TAG)
    private val flying = RulesGlossary.keywords.getValue("flying").text

    /** TBL-210 (owner, 2026-12-04): every chip shown carries its ⓘ right before its word. */
    private fun eachChipHasItsInfoIcon() {
        val words = alice.nodes(chip).fetchSemanticsNodes().map { it.boundsInRoot }
        val icons = alice.nodes(hasTestTag(RULES_REMINDER_ICON_TAG)).fetchSemanticsNodes().map { it.boundsInRoot }
        assertTrue(words.isNotEmpty() && icons.size == words.size, "one ⓘ per chip: $words, $icons")
        for (word in words) assertTrue(icons.any { it.right <= word.left + .5f && it.top < word.bottom && it.bottom > word.top },
            "an ⓘ before $word: $icons")
    }

    // TBL-209, TBL-210: holding Alice's Lark on the battlefield shows its Flying and Haste chips under it, each with its ⓘ, without
    // their explanations; pinned by a drag to the left, a tap on Flying explains it in the dark rule popup
    @Test fun inAGameTheLarksKeywordsAreRemindedUnderIt() {
        startGame(TestDeck.larks(), deal = { a, _ -> "Mountain" in hand(a) && "Cinder Lark" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Cinder Lark", this)
        waitUntil("the Lark on the battlefield", along = listOf(bob)) { alice.field("Cinder Lark").isNotEmpty() && alice.inOwnMain() }
        run(skip = java.time.Duration.ofMillis(500))
        val lark = alice.battlefieldCard("Cinder Lark")
        holding(lark) {
            assertTrue(alice.shows(chip and hasText("Flying")) && alice.shows(chip and hasText("Haste")), alice.screen())
            assertTrue(!alice.shows(chip and hasText("Bestow")) && !alice.shows(chip and hasText("Collect evidence")), "explained by its reminder text")
            assertTrue(!alice.showsText(flying), "no explanation while held")
            // TBL-210 (owner, 2026-12-04)
            eachChipHasItsInfoIcon()
        }
        holding(lark) { moveHeldFinger(lark, Offset(-200f, 0f)) }
        run(skip = java.time.Duration.ofMillis(400))
        assertTrue(alice.showsControl("Close inspection"), "pinned: ${alice.screen()}")
        alice.node(chip and hasText("Flying")).performClick()
        waitUntil("Flying explained") { alice.shows(hasContentDescription("Rule explanation")) && alice.showsText(flying) }
        assertTrue(!alice.refusalSeen, "no refusal")
    }

    // TBL-209 (owner 2026-11-21, E6: Disturb had no chip on a retro printing): the reminders follow what the shown printing prints:
    // the Gloam Wisp's printing leaves out the reminder text its Oracle text gives Ward, so holding it in Alice's pack reminds Ward
    // as well as Flying, each explained in reminder-text words
    @Test fun aPrintingWithoutReminderTextHasItsWordReminded() {
        holdTheOnlyCardOfAPack(TestCards.gloamWisp) {
            assertTrue(alice.shows(chip and hasText("Flying")) && alice.shows(chip and hasText("Ward")), alice.screen())
            assertTrue(alice.showsText(RulesGlossary.keywords.getValue("ward").text), "Ward explained: ${alice.screen()}")
        }
    }

    // TBL-209 (playtest 2026-11-30: a borderless showcase Leonardo's Technique had no Sneak explanation in the draft): a printing in
    // an alternate frame leaves out the reminder text its Oracle text gives, so holding the showcase Moonlit Technique in Alice's
    // pack reminds Sneak, explained in reminder-text words
    @Test fun anAlternateFramePrintingHasItsKeywordReminded() {
        holdTheOnlyCardOfAPack(TestCards.moonlitTechnique) {
            assertTrue(alice.shows(chip and hasText("Sneak")), alice.screen())
            assertTrue(alice.showsText(RulesGlossary.keywords.getValue("sneak").text), "Sneak explained: ${alice.screen()}")
        }
    }

    // TBL-209, TBL-210, DRF-063: holding a Lark in Alice's pack shows Flying and Haste under it, each explained, since a release
    // closes this Inspect
    @Test fun inADraftThePackCardsKeywordsAreExplained() {
        holdTheOnlyCardOfAPack(TestCards.lark) {
            assertTrue(alice.shows(chip and hasText("Flying")) && alice.shows(chip and hasText("Haste")), alice.screen())
            assertTrue(alice.showsText(flying) && alice.showsText(RulesGlossary.keywords.getValue("haste").text), "each explained: ${alice.screen()}")
            // TBL-210 (owner, 2026-12-04)
            eachChipHasItsInfoIcon()
        }
    }

    // TBL-209 (owner 2026-11-29: card type explanations): holding the Ember Sage, a legendary planeswalker, in Alice's pack shows
    // Legendary and Planeswalker chips first, each explained
    @Test fun aPlaneswalkersTypesAreExplainedFirst() {
        holdTheOnlyCardOfAPack(TestCards.sage) {
            val chips = alice.nodes(chip).fetchSemanticsNodes().sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
                .map { node -> node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString { it.text } }
            assertTrue(chips.take(2) == listOf("Legendary", "Planeswalker"), "the types first: $chips")
            assertTrue(alice.showsText(RulesGlossary.types.getValue("planeswalker").text) &&
                alice.showsText(RulesGlossary.types.getValue("legendary").text), "each explained: ${alice.screen()}")
        }
    }

    /** A pod drafting packs of only [card]: Alice holds the first card of her pack ([held] while held), and Inspect closes on the
     * release. */
    private fun holdTheOnlyCardOfAPack(card: TestCard, held: () -> Unit) {
        launchPlayers()
        val name = "E2E reminders ${UUID.randomUUID().toString().take(6)}"
        val pod = ServerSetup.draftingPod(alice.account, bob.account, name, cards = listOf(card))
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-PODS")) }
        alice.tagged("menu-PODS").performClick()
        waitUntil("the pod in Alice's list") { alice.showsText(name) }
        alice.text(name).performScrollTo().performClick()
        waitUntil("Alice's pack") { alice.pods.state.detail?.takeIf { it.id == pod }?.draft?.head != null }
        val copy = alice.pods.state.detail!!.draft!!.head!!.cards.first().id
        val shown = hasTestTag("pod-pick-card-$copy")
        waitUntil("the ${card.name} on Alice's pick screen") { alice.shows(shown) }
        holding(alice.node(shown)) { held() }
        assertTrue(!alice.shows(hasTestTag("card-inspection")), "closed once the finger lifted")
    }
}
