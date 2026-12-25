package org.asyncttwiz.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.asyncttwiz.protocol.PlayZone
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Owner-approved casting rework (2026-11-07) on Alice's table: a raised hand card's chips are its complete ways to cast it
 * (ZON-080, ZON-111), a chip's tap casts at once, a tap on the raised card opens the cast panel when the card has any choice (the
 * chips flash) and casts one without any; in the panel the payment shows and is chosen by tapping sources on the table
 * (STK-024, STK-156, STK-158). Her deck: Ember Kits (free, offspring {R}), Ember Shards (a free mana rock), Mountains and Ember Broodraiders
 * (eight complete ways).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class CastChipsTest {
    @get:Rule val compose = createComposeRule()
    /** Alice's deck (in turn); a test holding a Broodraider sets it before the game begins. */
    private var deck = listOf(Choices.KIT, Choices.SHARD, "Mountain")
    private val kit by lazy { EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = deck))) }
    private val toolkit get() = kit.toolkit
    private var version by mutableIntStateOf(0)
    private val bubbles = RefusalBubbles()

    @After fun forget() = AutomatumBoards.reset()

    private fun render() {
        compose.setContent {
            MaterialTheme {
                NoRipples {
                    CompositionLocalProvider(LocalEngineRoutes provides kit.routes, LocalRefusalBubbles provides bubbles) {
                        Box(Modifier.fillMaxSize()) {
                            version
                            TableSurface(kit.f.game, kit.alice.play(), kit.f.a, false, Modifier.fillMaxSize(), connected = true,
                                onIntent = toolkit::handle, toolkit = toolkit,
                                runtime = TableRuntimeHooks(navigation = {}, chat = {}, undo = { kit.routes.undo() }, controlsConnected = true))
                            RefusalBubbleOverlay(bubbles, Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun refresh() { version++; compose.waitForIdle() }

    /** Alice's Main 1 with a Mountain and an Ember Shard on the battlefield; their ids. */
    private fun twoSources(): Pair<String, String> {
        kit.opening()
        val mountain = kit.playLand()
        val shard = kit.atw(kit.hand(Choices.SHARD).first())
        assertTrue(toolkit.cast.start(shard), "the Shard is cast: ${toolkit.error}")
        kit.playOn("the Shard on the battlefield") { shard in kit.field(Choices.SHARD).map(kit::atw) && kit.aliceMain() }
        return mountain to shard
    }

    private fun tapped(card: String) = kit.alice.play().board.cards.single { it.id == card }.tapped

    private fun raise(card: String) {
        kit.tap(kit.item(card, PlayZone.HAND))
        assertEquals(card, toolkit.hand.raised, "raised")
        assertNotNull(toolkit.hand.chips, "its chips")
    }

    // ZON-080, ZON-108, ZON-111 (owner 2026-11-07): an offspring creature's chips are its two complete ways, "Cast" and "Cast with offspring {R}";
    // a tap on the second casts it at once with Autotap: the Mountain taps and the Kit enters with its token copy
    @Test fun aChipTapCastsThatWayAtOnce() {
        kit.opening()
        val mountain = kit.playLand()
        val card = kit.atw(kit.hand(Choices.KIT).first())
        raise(card)
        val chips = toolkit.hand.chips!!
        assertEquals(listOf("Cast" to null, "Cast with offspring" to "{R}"), chips.chips.map { it.name to it.cost })
        assertFalse(chips.more)
        assertTrue(toolkit.hand.chip(1), "the chip casts")
        assertNull(toolkit.hand.raised, "lowered")
        assertFalse(toolkit.cast.open, "no panel: nothing left to ask")
        kit.playOn("the Kit and its token copy on the battlefield", rounds = 30) { kit.field(Choices.KIT).size >= 2 && kit.aliceMain() }
        assertTrue(tapped(mountain), "Autotap tapped the Mountain")
    }

    // ZON-079, ZON-102, ZON-080 (owner 2026-11-07): a tap on the raised Kit (two ways) opens the cast panel with its way and its extra
    // (offspring) instead of picking a chip, and the chips flash; nothing is sent
    @Test fun aTapOnTheRaisedCardOpensThePanelAndFlashesTheChips() {
        kit.opening()
        kit.playLand()
        val card = kit.atw(kit.hand(Choices.KIT).first())
        raise(card)
        val tip = kit.alice.device.session.tip
        val flashes = toolkit.hand.flash
        kit.tap(kit.item(card, PlayZone.HAND))
        assertEquals(flashes + 1, toolkit.hand.flash, "the chips flash")
        assertTrue(toolkit.cast.open, "the cast panel")
        val hand = assertNotNull(toolkit.cast.hand, "its ways and extras")
        assertEquals(listOf("Offspring"), hand.extras.map { it.name })
        assertTrue(toolkit.cast.choosing)
        assertEquals(tip, kit.alice.device.session.tip, "nothing sent")
    }

    // ZON-079, ZON-102 (owner 2026-11-07): a card without any choice (the Shard: one way, nothing to ask) is cast by the tap on the
    // raised card, no panel; the chips don't flash
    @Test fun aRetapCastsACardWithoutAnyChoice() {
        kit.opening()
        val shard = kit.atw(kit.hand(Choices.SHARD).first())
        raise(shard)
        assertFalse(toolkit.hand.chips!!.choice)
        val flashes = toolkit.hand.flash
        kit.tap(kit.item(shard, PlayZone.HAND))
        assertFalse(toolkit.cast.open, "no panel")
        assertEquals(flashes, toolkit.hand.flash)
        kit.playOn("the Shard on the battlefield") { shard in kit.field(Choices.SHARD).map(kit::atw) && kit.aliceMain() }
    }

    // ZON-080, ZON-111 (owner 2026-11-07): holding a chip outlines the sources Autotap would tap for it, without casting: none for the
    // free "Cast", one source for "Cast with offspring"
    @Test fun holdingAChipPreviewsItsSources() {
        val (mountain, shard) = twoSources()
        val card = kit.atw(kit.hand(Choices.KIT).first())
        raise(card)
        val play = kit.alice.play()
        toolkit.hand.held = 0
        assertEquals(emptySet(), toolkit.hand.sources(play), "the free cast taps nothing")
        toolkit.hand.held = 1
        val preview = toolkit.hand.sources(play)
        assertEquals(1, preview.size)
        assertTrue(preview.single() in setOf(mountain, shard))
        assertFalse(toolkit.cast.open, "nothing cast")
        assertEquals(card, toolkit.hand.raised)
    }

    // TBL-212, ZON-111 (review 2026-12-24): a greyed chip held says the engine's reason: Shattered Reason's cycling with no land out
    @Test fun aHeldGreyedChipSaysWhy() {
        deck = listOf(Choices.REASON, Choices.SHARD, "Mountain")
        kit.opening()
        val card = kit.atw(kit.hand(Choices.REASON).first())
        render()
        raise(card)
        toolkit.hand.held = 1
        refresh()
        compose.onNodeWithText("Not enough mana.").assertExists()
    }

    // ZON-112, TBL-252 (owner, 2026-12-24): a tap on a greyed chip shakes it, the reason rising from it; the card stays raised with its chips and
    // nothing is sent: Shattered Reason's cycling with no land out
    @Test fun aTappedGreyedChipShakesSayingWhy() {
        deck = listOf(Choices.REASON, Choices.SHARD, "Mountain")
        kit.opening()
        val card = kit.atw(kit.hand(Choices.REASON).first())
        render()
        raise(card)
        refresh()
        val greyed = toolkit.hand.chips!!.chips.single { !it.affordable }
        val tip = kit.alice.device.session.tip
        assertNull(bubbles.bubble)
        val chip = compose.onNodeWithContentDescription("Way ${greyed.name} ${greyed.shownCost}")
        val at = chip.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        chip.performTouchInput { click() }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val bubble = assertNotNull(bubbles.bubble, "a bubble")
        assertEquals("Not enough mana.", bubble.text)
        assertEquals(at.center.x, assertNotNull(bubble.anchor).center.x, 4f, "it rises from the chip")
        assertEquals(card, toolkit.hand.raised, "still raised")
        assertFalse(toolkit.cast.open)
        assertEquals(tip, kit.alice.device.session.tip, "nothing sent")
        captureShot("$SCREENSHOTS/chips/greyed-chip-says-why.png",
            "Alice raised Shattered Reason in her hand with no land out and tapped its greyed Cycling {R} chip: the chip only shook, a small dark bubble rises from it saying \"Not enough mana.\" for about two seconds, and the card stays raised with its chips.")
    }

    // ZON-080, ZON-112 (owner, 2026-12-24): a greyed chip held while the board changes (a Food of hers enters) stays held and lets go with the
    // finger, its details closing; so does one the new board makes payable (a Mountain enters)
    @Test fun aHeldGreyedChipLetsGoWithTheFingerOnANewBoard() {
        deck = listOf(Choices.REASON, Choices.PIE, "Mountain")
        kit.opening()
        val card = kit.atw(kit.hand(Choices.REASON).first())
        render()
        raise(card)
        refresh()
        val chips = toolkit.hand.chips!!.chips
        val greyed = chips.indexOfFirst { !it.affordable }
        val chip = compose.onNodeWithContentDescription("Way ${chips[greyed].name} ${chips[greyed].shownCost}")
        fun holdThrough(change: () -> Unit) {
            chip.performTouchInput { down(center); advanceEventTime(1000); move() }
            compose.waitForIdle()
            assertEquals(greyed, toolkit.hand.held, "held")
            val before = kit.alice.play()
            change()
            refresh()
            assertTrue(before !== kit.alice.play(), "another board")
            assertEquals(greyed, toolkit.hand.held, "still held on the new board")
            chip.performTouchInput { up() }
            compose.waitForIdle()
            assertNull(toolkit.hand.held, "let go")
            assertEquals(card, toolkit.hand.raised, "still raised")
        }
        holdThrough {
            val pie = kit.atw(kit.hand(Choices.PIE).first())
            assertTrue(toolkit.cast.start(pie), "the Food is cast: ${toolkit.error}")
            kit.playOn("the Food on the battlefield") { pie in kit.field(Choices.PIE).map(kit::atw) && kit.aliceMain() }
        }
        assertFalse(toolkit.hand.chips!!.chips[greyed].affordable, "nothing pays it yet")
        holdThrough { kit.playLand() }
        assertTrue(toolkit.hand.chips!!.chips[greyed].affordable, "the Mountain pays it")
    }

    // ZON-080, ZON-110 (owner 2026-11-07): the Broodraider's eight complete ways show as one "Cast…" chip with its cheapest cost the
    // mana pays (dash {R}); its tap opens the panel with both ways and both extras
    @Test fun moreThanFourWaysAreOneCastChip() {
        deck = listOf(Choices.BROODRAIDER, Choices.SHARD, "Mountain")
        twoSources()
        val card = kit.atw(kit.hand(Choices.BROODRAIDER).first())
        render()
        raise(card)
        val chips = toolkit.hand.chips!!
        assertTrue(chips.more)
        assertEquals(8, chips.count)
        assertEquals("{R}", chips.cheapest)
        refresh()
        compose.onNodeWithContentDescription("Way Cast… {R}").assertExists()
        captureShot("$SCREENSHOTS/chips/cast-more-chip.png",
            "Alice tapped her Ember Broodraider, which has eight ways to cast it (cast or dash, each with or without kicker and offspring): one \"Cast…\" chip with the cheapest cost, {R}, rises above it to open the cast panel.")
        assertTrue(toolkit.hand.more())
        val hand = assertNotNull(toolkit.cast.hand)
        assertEquals(listOf("Cast", "Dash"), hand.ways.map { it.name })
        assertEquals(listOf("Kicker", "Offspring"), hand.extras.map { it.name })
        assertEquals(1, hand.way, "the first way the mana pays: Dash")
    }

    // STK-024, STK-158, STK-156 (owner 2026-11-08, partial override): in the Kit's panel with offspring on, Autotap's source pays and is outlined; a tap
    // on it takes it out and Autotap fills in with the other; taking that out too leaves nothing (Cast greyed, not paid), a tap on it
    // picks it again; Cast pays with the source picked, the one taken out isn't used again
    @Test fun thePanelsPaymentIsChosenOnTheTable() {
        val (mountain, shard) = twoSources()
        val card = kit.atw(kit.hand(Choices.KIT).first())
        raise(card)
        kit.tap(kit.item(card, PlayZone.HAND))
        assertTrue(toolkit.cast.open)
        assertNull(toolkit.cast.payment, "the free cast pays nothing")
        assertTrue(toolkit.cast.handExtra(0), "offspring on")
        assertEquals("{R}", toolkit.cast.payment?.cost.toString())
        assertTrue(toolkit.cast.paid)
        val suggested = toolkit.cast.paySources().single()
        val other = if (suggested == mountain) shard else mountain
        kit.tap(kit.item(suggested))
        assertTrue(toolkit.cast.custom)
        assertTrue(toolkit.cast.paid, "Autotap fills in")
        assertEquals(setOf(other), toolkit.cast.paySources())
        kit.tap(kit.item(other))
        assertFalse(toolkit.cast.paid, "nothing pays now")
        assertEquals(emptySet(), toolkit.cast.paySources())
        assertTrue(toolkit.cast.open, "the panel stays")
        kit.tap(kit.item(other))
        assertTrue(toolkit.cast.paid)
        assertEquals(setOf(other), toolkit.cast.paySources())
        assertTrue(toolkit.cast.cast())
        kit.playOn("the Kit and its copy on the battlefield", rounds = 30) { kit.field(Choices.KIT).size >= 2 && kit.aliceMain() }
        assertTrue(tapped(other), "the hand-picked source paid")
        assertFalse(tapped(suggested), "Autotap's choice stayed untapped")
    }

    // STK-024 (owner 2026-11-07): with Autotap off nothing is chosen: Cast waits until a source on the table pays
    @Test fun withAutotapOffEverySourceIsPicked() {
        val (mountain, _) = twoSources()
        toolkit.cast.autotap = false
        val card = kit.atw(kit.hand(Choices.KIT).first())
        raise(card)
        kit.tap(kit.item(card, PlayZone.HAND))
        assertTrue(toolkit.cast.handExtra(0))
        assertEquals(emptyList(), toolkit.cast.mana, "nothing pre-chosen")
        assertFalse(toolkit.cast.paid)
        kit.tap(kit.item(mountain))
        assertTrue(toolkit.cast.paid)
        assertEquals(setOf(mountain), toolkit.cast.paySources())
    }

    // STK-024, STK-156, TBL-053, TBL-178 (owner, 2026-11-09): a source picked in a payment leaves its stack for a pile of its own, right of it, and
    // goes back when it is taken out
    @Test fun aPickedSourceLiesInItsOwnPileToTheRightOfItsStack() {
        kit.opening()
        kit.playLand()
        val shards = kit.hand(Choices.SHARD).map(kit::atw)
        assertTrue(shards.size >= 2, "two Shards dealt: $shards")
        for (shard in shards) {
            assertTrue(toolkit.cast.start(shard), "the Shard is cast: ${toolkit.error}")
            kit.playOn("the Shard on the battlefield") { shard in kit.field(Choices.SHARD).map(kit::atw) && kit.aliceMain() }
        }
        toolkit.cast.autotap = false
        val card = kit.atw(kit.hand(Choices.KIT).first())
        render()
        raise(card)
        kit.tap(kit.item(card, PlayZone.HAND))
        assertTrue(toolkit.cast.handExtra(0))
        toolkit.layoutState.value = toolkit.layoutState.value.copy(camera = TableCamera(y = 150f))
        refresh()
        fun piles() = BattlefieldLayout.groups(BattlefieldLayout.cards(kit.alice.play().board, kit.alice.play().definitions.associate { it.digest to it.definition },
            AutomatumBoards.compute(kit.alice.play(), kit.f.a)), toolkit.cast.paySources()).filter { it.members.any { id -> id in shards } }
        assertEquals(1, piles().size, "one stack of Shards before a pick")
        val top = piles().single().top
        kit.tap(kit.item(top))
        refresh()
        assertEquals(setOf(top), toolkit.cast.paySources())
        assertEquals(listOf(shards.size - 1, 1), piles().map { it.members.size }, "its own pile, right after the rest")
        captureShot("$SCREENSHOTS/cast-panel/payment-own-pile.png",
            "Alice opened her Ember Kit's cast panel with Autotap off, panned the table up and tapped her stack of Ember Shards: the Shard paying moved out of the stack into its own outlined pile to its right, easy to see and to tap to take back.")
        kit.tap(kit.item(top))
        refresh()
        assertEquals(1, piles().size, "taken out, back in its stack")
    }

    // STK-024, STK-160 (owner notes 2026-11-14): a closed pile of several paying sources carries one chip with all the mana it produces,
    // not a chip per card
    @Test fun aPileOfPayingSourcesShowsOneCombinedChip() {
        deck = listOf(Choices.BROODRAIDER, Choices.SHARD, "Mountain")
        kit.opening()
        val shards = kit.hand(Choices.SHARD).map(kit::atw)
        assertTrue(shards.size >= 2, "two Shards dealt: $shards")
        for (shard in shards) {
            assertTrue(toolkit.cast.start(shard), "the Shard is cast: ${toolkit.error}")
            kit.playOn("the Shard on the battlefield") { shard in kit.field(Choices.SHARD).map(kit::atw) && kit.aliceMain() }
        }
        toolkit.cast.autotap = false
        val card = kit.atw(kit.hand(Choices.BROODRAIDER).first())
        render()
        raise(card)
        kit.tap(kit.item(card, PlayZone.HAND))
        assertTrue(toolkit.cast.open, "the Broodraider's cast panel: ${toolkit.error}")
        toolkit.layoutState.value = toolkit.layoutState.value.copy(camera = TableCamera(y = 150f))
        refresh()
        kit.tap(kit.item(shards.first()))
        refresh()
        val first = toolkit.cast.paySources().single()
        // The kit's scene doesn't split off the paying pile: the second Shard is added as a tap on it would add it
        assertTrue(toolkit.cast.tapSource(shards.first { it != first }))
        refresh()
        assertEquals(2, toolkit.cast.paySources().size, "two Shards paying: ${toolkit.cast.paySources()}")
        compose.onNodeWithContentDescription("Pays {R}{R}: ${Choices.SHARD} ×2").assertExists()
        compose.onAllNodes(hasTestTag(PAY_CHIP_TAG)).assertCountEquals(1)
        captureShot("$SCREENSHOTS/cast-panel/payment-pile-chip.png",
            "Alice opened her Ember Broodraider's cast panel ({2}{R}) with Autotap off, panned the table up and tapped her Ember Shards twice: the two Shards paying lie in their own pile with one amber chip at its corner, \"{R}{R}\", all the mana the pile produces.")
        // TBL-240, TBL-130 (owner, 2026-11-26): the chip takes no touch of its own: a tap on its part past the pile's corner is the
        // pile's, taking the Shard added last out
        compose.onNode(hasTestTag(PAY_CHIP_TAG)).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .85f, height * .2f)) }
        compose.mainClock.advanceTimeBy(600)
        refresh()
        assertEquals(1, toolkit.cast.paySources().size, "the tap on the chip was the pile's: ${toolkit.cast.paySources()}")
    }

    // ZON-108, ZON-082 (owner 2026-11-29): with Vahor's Ember Defiler out, a red Ember Whelp's chips are "Cast" and the Defiler's
    // granted cost by what it costs, "Cast paying 2 life" ({R} less: {1}); the cast panel's extra says the Defiler's whole line
    // with the Defiler
    @Test fun aGrantedCostsChipIsItsShortNameAndThePanelItsWholeLine() {
        deck = listOf(Choices.DEFILER, Choices.WHELP, "Mountain")
        kit.opening()
        kit.playLand()
        val defiler = kit.atw(kit.hand(Choices.DEFILER).first())
        assertTrue(toolkit.cast.start(defiler), "the Defiler is cast: ${toolkit.error}")
        kit.playOn("the Defiler on the battlefield") { defiler in kit.field(Choices.DEFILER).map(kit::atw) && kit.aliceMain() }
        val whelp = kit.atw(kit.hand(Choices.WHELP).first())
        render()
        raise(whelp)
        val chips = toolkit.hand.chips!!
        assertEquals(listOf("Cast" to "{1}{R}", "Cast paying 2 life" to "{1}"), chips.chips.map { it.name to it.cost })
        refresh()
        compose.onNodeWithContentDescription("Way Cast paying 2 life {1}").assertExists()
        captureShot("$SCREENSHOTS/chips/cast-chips-granted-cost.png",
            "Alice has Vahor's Ember Defiler and one Mountain out and tapped her Ember Whelp in hand: its chips are \"Cast\" {1}{R} and the Defiler's cost by what it costs, \"Cast paying 2 life\" {1} (choice: \"paying\" after the way, as \"with\" for a keyword).")
        kit.tap(kit.item(whelp, PlayZone.HAND))
        val hand = assertNotNull(toolkit.cast.hand, "the panel's ways and extras")
        assertEquals(listOf("Pay 2 life"), hand.extras.map { it.name })
        val full = assertNotNull(hand.extras.single().full)
        assertTrue(full.startsWith("From ${Choices.DEFILER}: As an additional cost to cast red permanent spells, you may pay 2 life."), full)
        refresh()
        compose.onNodeWithText("+ $full").assertExists()
        captureShot("$SCREENSHOTS/cast-panel/granted-cost-extra.png",
            "Alice tapped her raised Ember Whelp to open its cast panel: its extra is the Defiler's cost, its whole line with the Defiler, \"+ From Vahor's Ember Defiler: As an additional cost to cast red permanent spells, you may pay 2 life. …\" (choice: \"From\" and the permanent, as a pool mana's rider says it; the chip up to 320 dp wide).")
    }

    // ZON-080, ZON-110 (owner 2026-11-07): the screenshots: the Kit's chips, the Broodraider's "Cast…" chip, and the Kit's panel
    // paying with the hand-picked Shard (outlined) with Cast enabled, then greyed with the reason while nothing pays
    @Test fun screenshots() {
        val (_, shard) = twoSources()
        val card = kit.atw(kit.hand(Choices.KIT).first())
        render()
        raise(card)
        refresh()
        compose.onNodeWithContentDescription("Way Cast with offspring {R}").assertExists()
        captureShot("$SCREENSHOTS/chips/cast-chips-offspring.png",
            "Alice tapped her Ember Kit in hand with a Mountain and an Ember Shard out: it rises with two chips above it, \"Cast\" and \"Cast with offspring\" with its {R}, each casting the Kit that way in one tap.")
        kit.tap(kit.item(card, PlayZone.HAND))
        assertTrue(toolkit.cast.handExtra(0))
        refresh()
        // STK-024, STK-157 (owner 2026-11-07; owner notes 2026-11-14): unpanned, the portrait cast panel covers her land row: the source
        // Autotap chose can't be seen, and the panel names no source even then (the eye and panning show it)
        assertEquals(1, toolkit.cast.paySources().size)
        compose.onNodeWithText("Out of view", substring = true).assertDoesNotExist()
        captureShot("$SCREENSHOTS/cast-panel/covers-lands.png",
            "Alice tapped her raised Ember Kit to open its cast panel and turned on its Offspring extra, the table not panned: the panel covers the bottom of her battlefield, so the source paying is hidden under it, and the panel names no source: \"Outlined sources pay. Tap sources on the table to change them.\" under \"Mana · {R}\".")
        // In portrait the panel covers the bottom of her battlefield: she pans the table up to see her sources above it
        toolkit.layoutState.value = toolkit.layoutState.value.copy(camera = TableCamera(y = 150f))
        val suggested = toolkit.cast.paySources().single()
        kit.tap(kit.item(suggested))
        val filled = toolkit.cast.paySources().single()
        kit.tap(kit.item(filled))
        refresh()
        compose.onNodeWithContentDescription("Not paid: Still owed {R}: produce the mana on the board.").assertExists()
        compose.onNode(hasText("Cast") and hasClickAction()).assertIsNotEnabled()
        kit.tap(kit.item(shard))
        refresh()
        assertEquals(setOf(shard), toolkit.cast.paySources())
        compose.onNodeWithContentDescription("Payment: Paid with ${Choices.SHARD}").assertExists()
        // STK-024, STK-156, STK-157 (owner gallery review 2026-11-09, gallery 102): what pays reads from the table's outline: no sentence naming it
        compose.onNodeWithText("Paid with", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Out of view", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Outlined sources pay. Tap sources on the table to change them.").assertExists()
        compose.onNode(hasText("Cast") and hasClickAction()).assertIsEnabled()
        captureShot("$SCREENSHOTS/cast-panel/payment-chosen.png",
            "Alice tapped her raised Ember Kit to open its cast panel, turned on its Offspring extra, panned the table up above the panel, took out both sources and tapped her Ember Shard on the table: the Shard is outlined in amber on the table, the panel says only \"Outlined sources pay. Tap sources on the table to change them.\" under \"Mana · {R}\" and Cast on the main button is enabled.")
    }
}
