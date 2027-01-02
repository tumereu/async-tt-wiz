package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.getOrNull
import org.asyncttwiz.android.ChoiceCardValues
import org.asyncttwiz.android.CombatStackPresentation
import org.asyncttwiz.android.HandRow
import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.PlayCard
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner, 2026-11-08 (outside the game = Side + Maybe): in every game a player's cards outside the game, what wishes and the
 * like can fetch, are their deck's Side and Maybe. Alice's deck has a Cinder Hound in Side and an Ember Herald in Maybe;
 * she casts an Ember Wish ("You may put a card you own from outside the game into your hand").
 */
class OutsideTheGameWishTest : E2e() {
    private val inPanel = hasAnyAncestor(hasContentDescription("Automatum choice"))
    private val inRow get() = "Ember Comet, owner ${alice.name}, untapped, Sorcery, from outside the game"
    private val faults = Collections.synchronizedList(mutableListOf<Fault>())
    private var sink: ((Fault) -> Unit)? = null
    @Before fun watchFaults() { sink = Faults.sink; Faults.sink = { faults += it; sink?.invoke(it) } }
    @After fun stopWatching() { Faults.sink = sink }

    // LOB-141: the Wish's choice offers both cards outside the game, the Side's Hound and the Maybe's Herald; the Herald
    // she takes goes to her hand
    @Test fun aWishOffersTheSideAndMaybeCards() {
        startGame(TestDeck.wishes(), deal = { a, _ -> "Ember Wish" in hand(a) })
        bothOpen()
        assertEquals(listOf("Cinder Hound", "Ember Herald"),
            alice.state.player(alice.me).outside.map { cardName(alice.state, it) }, "Alice's cards outside the game")
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Wish", this)
        waitUntil("Alice's choice among her cards outside the game", along = listOf(bob)) {
            // Alice passes her own spell on (STK-026) as the main button says
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.shows(hasContentDescription("Ember Herald") and inPanel)
        }
        assertTrue(alice.shows(hasContentDescription("Cinder Hound") and inPanel), "the Side's Hound offered too: ${alice.screen()}")
        // STK-299 (ROE pre-plan, 2027-01-01: shown by name only): each is drawn as a card with its values, and a hold inspects it
        val hound = alice.nodes(hasContentDescription("Cinder Hound") and inPanel)[0]
        assertEquals("Creature, 2/1", hound.fetchSemanticsNode().config.getOrNull(ChoiceCardValues))
        run(skip = java.time.Duration.ofMillis(500))
        holding(hound) {
            assertTrue(alice.shows(hasContentDescription("Card image: Cinder Hound")), "the Hound inspected: ${alice.screen()}")
        }
        alice.nodes(hasContentDescription("Ember Herald") and inPanel)[0].performClick()
        waitUntil("the Herald picked") { alice.shows(hasContentDescription("Ember Herald, chosen") and inPanel) }
        alice.text("OK").performClick()
        waitUntil("the Herald in Alice's hand, on the server", along = listOf(bob)) {
            alice.hand("Ember Herald").size == 1 && alice.engine { device.session.pending.isEmpty() }
        }
        assertEquals(listOf("Cinder Hound"), alice.state.player(alice.me).outside.map { cardName(alice.state, it) })
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // ZON-149, ZON-107 (owner, 2027-01-01), STK-298, STK-001 (ROE pre-plan, 2027-01-01: no card on the Stack and the fault "Stack entry without its
    // card"): Alice's Rift lets her play a card from outside the game: her Side's Comet is in her hand row, not in Bob's view; two taps cast it, it is
    // drawn on the Stack on both phones with its own card data, and resolves
    @Test fun aCardIsPlayedFromOutsideTheGameFromTheHandRow() {
        startGame(TestDeck("Rifts", listOf(TestCards.mountain to 20, TestCards.rift to 20), side = listOf(TestCards.comet to 1)),
            deal = { a, _ -> "Ember Rift" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        assertFalse(alice.shows(hasContentDescription("from outside the game", substring = true)), "not in her hand row before the Rift")
        alice.playFromHand("Ember Rift", this)
        waitUntil("the Rift resolved and the Comet in her hand row", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.inOwnMain() && alice.named(alice.state.player(alice.me).graveyard, "Ember Rift").isNotEmpty() &&
                alice.shows(hasContentDescription(inRow)) && alice.settled(this)
        }
        assertFalse(bob.shows(hasContentDescription("Ember Comet", substring = true)), "Bob isn't shown the Comet: ${bob.screen()}")
        val comet = alice.named(alice.state.player(alice.me).outside, "Ember Comet").single()
        // In the Control response mode her own spell waits on the Stack for her to resolve it
        alice.game!!.settings(alice.shown.settings.copy(mode = ResponseMode.FullControl))
        waitUntil("Alice in Control", along = listOf(bob)) { alice.engine { device.settings.mode } == ResponseMode.FullControl && alice.settled(this) }
        alice.described(inRow).performClick()
        waitUntil("the Comet raised in her hand row") { alice.raisedInHand() == "Ember Comet" && alice.settled(this) }
        alice.described(inRow).performClick()
        fun stacked(p: E2ePlayer): PlayCard? = p.game?.shown?.board?.board?.let { board ->
            CombatStackPresentation.stack(board, 28f, 40f).visible.singleOrNull()?.card?.takeIf { it.id == atw(comet) } }
        waitUntil("the Comet drawn on both Stacks, face up with its own card data", along = listOf(bob)) {
            listOf(alice, bob).all { p -> stacked(p)?.let { it.definition == TestCards.comet.digest && !it.covered } == true &&
                p.shows(hasContentDescription("Projection, Ember Comet", substring = true)) }
        }
        waitUntil("the Comet resolved", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.named(alice.state.player(alice.me).graveyard, "Ember Comet").size == 1 && alice.engine { device.session.pending.isEmpty() }
        }
        assertTrue(HandRow.cards(alice.shown.board, alice.id).isEmpty(), "out of her hand row")
        assertTrue(faults.none { it.area in setOf("TableScene", "CombatStackPresentation", "TablePresentation", "ChoiceScreens") }, "$faults")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-294, LOB-117 (owner, 2026-12-27), CR 309.2c: a deck that ventures has its dungeons outside the game too, brought by the server: the Wish offers only the
    // Hound in its Side
    @Test fun aWishOffersNoDungeon() {
        startGame(TestDeck("Wishes and maps", listOf(TestCards.torchMap to 20, TestCards.wish to 20), side = listOf(TestCards.hound to 1)),
            deal = { a, _ -> "Ember Wish" in hand(a) })
        bothOpen()
        val outside = alice.state.player(alice.me).outside.map { cardName(alice.state, it) }
        assertTrue("Dungeon Test Crypt" in outside && "Cinder Hound" in outside, "Alice's cards outside the game: $outside")
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Wish", this)
        waitUntil("Alice's choice among her cards outside the game", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve" || alice.stepArrow() == "Pass") alice.once { alice.tap(alice.stepArrow()!!) }
            alice.shows(hasContentDescription("Cinder Hound") and inPanel)
        }
        assertFalse(alice.shows(hasContentDescription("Dungeon Test", substring = true) and inPanel), "no dungeon offered: ${alice.screen()}")
        alice.nodes(hasContentDescription("Cinder Hound") and inPanel)[0].performClick()
        waitUntil("the Hound picked") { alice.shows(hasContentDescription("Cinder Hound, chosen") and inPanel) }
        alice.text("OK").performClick()
        waitUntil("the Hound in Alice's hand, on the server", along = listOf(bob)) {
            alice.hand("Cinder Hound").size == 1 && alice.engine { device.session.pending.isEmpty() }
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
