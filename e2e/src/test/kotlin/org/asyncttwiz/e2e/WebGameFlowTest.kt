package org.asyncttwiz.e2e

import arcanum.engine.state.PlayerId
import com.microsoft.playwright.options.BoundingBox
import org.asyncttwiz.protocol.PresenceState
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A game's turns end to end in a real browser against a phone (the core loop of CoreLoopTest, on the web build): Alice plays
 * in Chrome ([E2eBrowser], the desktop layout at 1440 × 900, her plays worked out by the engine's Web Worker), Bob on the
 * Android app's code ([E2ePlayer]). Everything Alice does goes through the page's canvas with the mouse and the keyboard.
 */
class WebGameFlowTest : E2e() {
    private val aliceName get() = aliceAccount.identity.username

    // WEB-007, WEB-013, WEB-023, WEB-031, HIS-084, HIS-094, TRN-057, CMB-028: Alice keeps in her browser, plays a Mountain and casts
    // an Ember Cub by clicks while Bob is away, takes the cast back with Undo (nothing after it is Bob's) and casts it again;
    // Bob comes back and lets it resolve; Shift+Space ends her turn. She hides the page while Bob plays his Mountain and ends
    // his turn; shown again, her table waits with "Bob has made moves · Click to watch" and her click plays his turn back. In
    // her next turn she goes to combat, a click stages her Cub, "Attack (1)" declares it, and its 2 damage reaches Bob's phone
    @Test fun aGameInTheBrowserAgainstAPhone() {
        startGame(alicePhone = false, bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, b -> "Mountain" in hand(a) && "Ember Cub" in hand(a) && "Mountain" in hand(b) })
        bob.openGame(game, this)
        val alice = PlayerId(aliceAccount.id)
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                web.signIn(aliceAccount, "/games/${game.id}")
                // The opening: both keep (TRN-062), Alice in her browser
                waitUntil("Keep among Alice's quick actions in her browser", timeoutSeconds = 180) { web.showsControl("Keep") }
                assertTrue(web.shows("#phase-track"), "Alice's table in the desktop layout")
                web.tap(web.control("Keep"))
                waitUntil("Bob's phone holding Alice's keep from her browser") {
                    bob.shown.held.any { it.author == aliceAccount.id && it.assumed == null }
                }
                bob.tap("Keep")
                waitUntil("Alice's Main 1 in her browser") { web.restsInMain() }
                // Bob leaves: what Alice casts waits for him, so taking it back is hers alone
                bob.away()
                bob.link.cut()
                // WEB-023: a click raises a hand card, a click on the raised card plays it
                playFromHand(web, "Mountain")
                waitUntil("the Mountain on Alice's battlefield in her browser") { web.onBattlefield("Mountain", aliceName).isNotEmpty() }
                playFromHand(web, "Ember Cub")
                // HIS-084: Undo takes the cast back: the Cub back in her hand, the Mountain Autotap tapped for it untapped
                waitUntil("Alice's Undo") { web.shows("#desktop-undo") }
                web.page.waitForTimeout(500.0)
                web.tap("#desktop-undo")
                waitUntil("the Cub back in Alice's hand in her browser") {
                    web.inHand("Ember Cub", aliceName).isNotEmpty() && web.shows("div[aria-label^='Mountain, owner $aliceName, untapped']")
                }
                // The same cast again
                playFromHand(web, "Ember Cub")
                // Bob comes back and lets it resolve
                bob.back()
                waitUntil("the Cub on Alice's battlefield on Bob's phone", along = listOf(bob)) {
                    bob.field("Ember Cub", alice).isNotEmpty() && bob.field("Mountain", alice).isNotEmpty()
                }
                assertEquals(1, bob.field("Ember Cub", alice).size, "one Cub: the cast taken back never reached Bob")
                waitUntil("the Cub on Alice's battlefield in her browser and her Main 1 again") {
                    web.onBattlefield("Ember Cub", aliceName).isNotEmpty() && web.mainWords()?.contains("To combat") == true
                }
                // WEB-031: Shift+Space is the main button's hold: End turn
                web.page.waitForTimeout(500.0)
                web.page.keyboard().press("Shift+Space")
                waitUntil("Bob's turn on his phone") { bob.state.turn.active == bob.me }
                // Alice hides the page (another tab in front): she is away while Bob plays his turn
                web.visible(false)
                waitUntil("Bob seeing Alice away") { bob.lobby.state.opponentPresence?.presence?.state != PresenceState.ONLINE }
                waitUntil("Bob's Main 1") { bob.inOwnMain() }
                bob.playFromHand("Mountain", this)
                waitUntil("Bob's Mountain on his battlefield") { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
                bob.hold("To combat")
                waitUntil("Bob's turn over, all of it on the server") {
                    bob.state.turn.active == alice && bob.engine { device.session.pending.isEmpty() }
                }
                // HIS-094: shown again, her table waits for her click on the centre text, then plays Bob's turn back
                web.visible(true)
                val centre = "#centre-action"
                waitUntil("Alice's centre text", timeoutSeconds = 60) { web.shows(centre) }
                val label = web.label(centre).orEmpty()
                assertTrue(label.startsWith("${bob.name} has made moves · Click to watch"), "the centre text says what waits: $label")
                web.tap(centre)
                var clicked = System.nanoTime()
                waitUntil("Bob's turn played back in Alice's browser, her Main 1", timeoutSeconds = 90) {
                    // A stop in the playback waits for her click on the centre text again
                    if (web.shows(centre) && System.nanoTime() - clicked > 2_000_000_000L) { web.tap(centre); clicked = System.nanoTime() }
                    !web.shows(centre) && web.mainWords()?.contains("To combat") == true && web.onBattlefield("Mountain", bob.name).isNotEmpty()
                }
                // TRN-057, CMB-028: to combat, a click on her Cub stages it, "Attack (1)" declares it
                web.page.waitForTimeout(500.0)
                tapMain(web)
                waitUntil("Alice declaring attackers in her browser") { web.mainWords()?.contains("No attack") == true }
                var staged = 0L
                waitUntil("the Cub staged in Alice's browser", timeoutSeconds = 60) {
                    // Until her table has worked the combat out a click only says so: clicked again after a while
                    if (System.nanoTime() - staged > 10_000_000_000L && web.mainWords()?.contains("Attack (1)") != true) {
                        web.click(web.onBattlefield("Ember Cub", aliceName).first())
                        staged = System.nanoTime()
                    }
                    web.mainWords()?.contains("Attack (1)") == true
                }
                val life = bob.state.player(bob.me).life
                web.page.waitForTimeout(500.0)
                tapMain(web)
                var pressed = System.nanoTime()
                waitUntil("the Cub's damage on Bob's phone", timeoutSeconds = 90, along = listOf(bob)) {
                    // Alice passes on with the main button where she holds priority until the damage
                    val s = bob.state
                    // (the main button goes while the combat's hold lasts: tapped only where the page places it)
                    if (s.priority.holder == alice && s.player(bob.me).life == life && System.nanoTime() - pressed > 2_000_000_000L &&
                        web.mainWords()?.let { it.startsWith("Next") || it.startsWith("Pass") || it.startsWith("To ") } == true &&
                        web.placed("#main-button")) {
                        tapMain(web)
                        pressed = System.nanoTime()
                    }
                    s.player(bob.me).life < life
                }
                assertEquals(life - 2, bob.state.player(bob.me).life, "the Cub's damage")
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebGameFlowTest.aGameInTheBrowserAgainstAPhone-browser")
                throw failure
            }
        }
    }

    // WEB-144, WEB-080, STK-024 (owner, 2026-12-24): with a Mountain and an Ember Shard out Alice casts Ember Burst in her browser and sets X to 1:
    // the panel's overlay dims her table and Autotap pays with one of the two. A click on the Mountain goes through the dimming: paying, it is taken out and
    // the Shard pays; not paying, it pays instead of the Shard. After Cast and a click on Bob's life, Bob's phone has just the one that paid tapped, and 1 damage
    @Test fun aClickOnALandPaysThroughTheDimming() {
        startGame(TestDeck("Bursts with two sources", listOf(TestCards.mountain to 13, TestCards.shard to 13, TestCards.burst to 14)), alicePhone = false,
            bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> listOf("Mountain", "Ember Shard", "Ember Burst").all { it in hand(a) } })
        bob.openGame(game, this)
        val alice = PlayerId(aliceAccount.id)
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                web.signIn(aliceAccount, "/games/${game.id}")
                waitUntil("Keep among Alice's quick actions in her browser", timeoutSeconds = 180) { web.showsControl("Keep") }
                web.tap(web.control("Keep"))
                waitUntil("Bob's phone holding Alice's keep from her browser") {
                    bob.shown.held.any { it.author == aliceAccount.id && it.assumed == null }
                }
                bob.tap("Keep")
                waitUntil("Alice's Main 1 in her browser") { web.restsInMain() }
                playFromHand(web, "Mountain")
                waitUntil("the Mountain on Alice's battlefield in her browser", along = listOf(bob)) { web.onBattlefield("Mountain", aliceName).isNotEmpty() && web.restsInMain() }
                playFromHand(web, "Ember Shard")
                waitUntil("the Shard on Alice's battlefield in her browser", along = listOf(bob)) { web.onBattlefield("Ember Shard", aliceName).isNotEmpty() && web.restsInMain() }
                var clicked = 0L
                waitUntil("the Burst's X panel in Alice's browser", timeoutSeconds = 60) {
                    if (web.showsControl("One more")) return@waitUntil true
                    if (System.nanoTime() - clicked > 1_500_000_000L) { web.click(web.inHand("Ember Burst", aliceName).first()); clicked = System.nanoTime() }
                    false
                }
                // (the panel moves to its place as it opens: "+" is clicked once it stands still)
                web.click(web.settledBox(web.control("One more")))
                waitUntil("X at 1 in Alice's browser") { web.shows("div[role=button][aria-label='Value 1']") }
                // (the chip names its card as the card's own label does: "Ember Shard, owner …, untapped, …")
                fun payer() = web.label("div[aria-label^='Pays {R}: ']")?.removePrefix("Pays {R}: ")?.substringBefore(", owner ")
                waitUntil("what pays X = 1 in Alice's browser") { payer() != null }
                val first = payer()
                val other = if (first == "Mountain") "Ember Shard" else "Mountain"
                web.click(web.onBattlefield("Mountain", aliceName).single())
                waitUntil("the $other paying instead of the $first after the click through the dimming") { payer() == other }
                tapMain(web)
                waitUntil("Alice choosing the target in her browser") { !web.showsControl("One more") && web.shows("div[aria-label='Choose targets']") }
                web.click(web.box("div[role=button][aria-label^='${bob.name}, life 20']"))
                waitUntil("the Burst's damage on Bob's phone", timeoutSeconds = 60, along = listOf(bob)) { bob.state.player(bob.me).life == 19 }
                for (name in listOf("Mountain", "Ember Shard"))
                    assertEquals(name == other, bob.state.obj(bob.field(name, alice).single())?.tapped, "$name tapped, the $other having paid")
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebGameFlowTest.aClickOnALandPaysThroughTheDimming-browser")
                throw failure
            }
        }
    }

    // WEB-144, WEB-080, CR 702.51a (owner, 2026-12-27): under Ember Swell's X panel in her browser Alice's Goat, which can only be tapped for convoke, takes a
    // click through the dimming and pays (she zoomed in first with the wheel so it stands beside the panel); Cast, for the X and then for the payment, sends it, and Bob's phone has the Goat tapped and Alice at 21 life
    @Test fun aClickOnACreaturePaysForConvokeThroughTheDimming() {
        startGame(TestDeck("Swells", listOf(TestCards.oneType to 20, TestCards.swell to 20)), alicePhone = false,
            aliceSettings = PlaySettings(autotap = false), bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, _ -> listOf("Lone Goat", "Ember Swell").all { it in hand(a) } })
        bob.openGame(game, this)
        val alice = PlayerId(aliceAccount.id)
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                web.signIn(aliceAccount, "/games/${game.id}")
                waitUntil("Keep among Alice's quick actions in her browser", timeoutSeconds = 180) { web.showsControl("Keep") }
                web.tap(web.control("Keep"))
                waitUntil("Bob's phone holding Alice's keep from her browser") {
                    bob.shown.held.any { it.author == aliceAccount.id && it.assumed == null }
                }
                bob.tap("Keep")
                waitUntil("Alice's Main 1 in her browser") { web.restsInMain() }
                playFromHand(web, "Lone Goat")
                waitUntil("the Goat on Alice's battlefield in her browser", along = listOf(bob)) { web.onBattlefield("Lone Goat", aliceName).isNotEmpty() && web.restsInMain() }
                // WEB-029: zoomed in around a place at the right, a little at a time, the Goat moves out to the left, where no panel will lie
                val goatInPlay = "div[role=button][aria-label^='Lone Goat, owner $aliceName, untapped, entered this turn']"
                waitUntil("the Goat at the left of where the panel opens") {
                    val goat = web.settledBox(goatInPlay)
                    if (goat.x + goat.width < 270) return@waitUntil true
                    web.cursorAt(1000.0, goat.y + goat.height / 2)
                    web.page.mouse().wheel(0.0, -25.0)
                    false
                }
                var clicked = 0L
                waitUntil("the Swell's X panel in Alice's browser", timeoutSeconds = 60) {
                    if (web.showsControl("One more")) return@waitUntil true
                    if (System.nanoTime() - clicked > 1_500_000_000L) { web.click(web.cards("Ember Swell", aliceName).minBy { it.x }); clicked = System.nanoTime() }
                    false
                }
                web.click(web.settledBox(web.control("One more")))
                waitUntil("X at 1 in Alice's browser") { web.shows("div[role=button][aria-label='Value 1']") }
                assertTrue(!web.shows("div[aria-label^='Pays Convoke: ']"), "nothing pays yet")
                web.click(web.settledBox(goatInPlay))
                waitUntil("the Goat paying after the click through the dimming") { web.shows("div[aria-label^='Pays Convoke: ']") }
                // STK-024: Cast takes the X, then the payment a convoke spell always shows, the Goat still paying
                var pressed = 0L
                waitUntil("the Swell resolved on Bob's phone", timeoutSeconds = 60, along = listOf(bob)) {
                    if (System.nanoTime() - pressed > 2_000_000_000L && web.label("#main-button") == "Cast") { tapMain(web); pressed = System.nanoTime() }
                    bob.state.player(alice).life == 21
                }
                assertEquals(true, bob.state.obj(bob.field("Lone Goat", alice).single())?.tapped, "the Goat tapped for it")
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebGameFlowTest.aClickOnACreaturePaysForConvokeThroughTheDimming-browser")
                throw failure
            }
        }
    }

    /**
     * WEB-023, ZON-079, ZON-102: Alice's hand card [name] played by clicks in her browser once her table rests in her Main 1:
     * a click raises it, a click on the raised card plays it. Done once her battlefield and the Stack together say they hold
     * a card more: the page's mirror leaves hand cards out for a moment now and then (a look found 0 Mountains after 3 and then 3
     * again, none played), so a card fewer in the hand alone once passed for a Shard only raised (2026-12-25).
     */
    private fun playFromHand(web: E2eBrowser, name: String) {
        waitUntil("Alice's table resting in her Main 1 before she plays $name") { web.restsInMain() }
        val before = checkNotNull(web.inPlay(aliceName)) { "no battlefield or Stack in Alice's browser" }
        var held = web.inHand(name, aliceName).size
        web.note("$name to be played: $held in hand, $before in play")
        var clicked = 0L
        waitUntil("$name played from Alice's hand in her browser", timeoutSeconds = 60) {
            val inPlay = web.inPlay(aliceName)
            if (inPlay != null && inPlay > before) return@waitUntil true
            val cards = web.inHand(name, aliceName)
            if (cards.size != held) { web.note("$name: ${cards.size} in hand after $held, $inPlay in play"); held = cards.size }
            // A click a moment after the last (the card's raise has been drawn), on where the card is now
            if (cards.isNotEmpty() && System.nanoTime() - clicked > 1_500_000_000L) {
                web.note("click on $name")
                web.click(cards.first()); clicked = System.nanoTime()
            }
            false
        }
    }

    /**
     * Whether Alice's table itself rests in her Main 1. The main button alone says "To combat" before that: it holds what she
     * will be offered once her table has played back Bob's moves and her browser's own passes (TRN-163), and a click on the
     * table meanwhile only pauses that playback (HIS-165), here before her Main 1, where no land can be played (2026-12-25).
     * So the phase track, which says the step drawn, has to be there too, with no centre text waiting for a click.
     */
    private fun E2eBrowser.restsInMain(): Boolean = mainWords()?.contains("To combat") == true &&
        label("#phase-track")?.contains(", Precombat main, Untap") == true && !shows("#centre-action")

    /** How many cards [owner]'s battlefield and the Stack say they hold together, null while the page has not both. */
    private fun E2eBrowser.inPlay(owner: String): Int? {
        fun count(selector: String) = label(selector)?.let { Regex(", (\\d+) (cards|entries)").find(it)?.groupValues?.get(1)?.toInt() }
        return (count("div[aria-label^='$owner Battlefield, ']") ?: return null) + (count("div[aria-label^='Stack, ']") ?: return null)
    }

    /** A click on the main button, then the mouse off it, over the empty battlefield: resting on it opens its tooltip, a layer
     * the page's mirror shows alone while it is open (WEB-059), which would hide the main button from the test. */
    private fun tapMain(web: E2eBrowser) {
        web.tap("#main-button")
        web.cursorAt(560.0, 300.0)
    }

    /** The page hidden or ([shown]) shown again, as the browser tells it when another tab comes to the front and back. */
    private fun E2eBrowser.visible(shown: Boolean) {
        page.evaluate("""shown => {
            Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => shown ? 'visible' : 'hidden' });
            Object.defineProperty(document, 'hidden', { configurable: true, get: () => !shown });
            document.dispatchEvent(new Event('visibilitychange'));
        }""", shown)
    }

    /** Where the page's semantics mirror places each card [name] of [owner]'s (hand, battlefield, Stack). */
    private fun E2eBrowser.cards(name: String, owner: String): List<BoundingBox> =
        boxes("div[aria-label^='$name, owner $owner, ']")

    /** [owner]'s battlefield on the page. */
    private fun E2eBrowser.battlefield(owner: String): BoundingBox = box("div[aria-label^='$owner Battlefield, ']")

    /** [owner]'s cards [name] on their battlefield on the page. */
    private fun E2eBrowser.onBattlefield(name: String, owner: String): List<BoundingBox> {
        val field = battlefield(owner)
        return cards(name, owner).filter { box ->
            val x = box.x + box.width / 2
            val y = box.y + box.height / 2
            x >= field.x && x <= field.x + field.width && y >= field.y && y <= field.y + field.height
        }.sortedBy { it.x }
    }

    /** Alice's cards [name] in her hand on the page: below her battlefield, left to right. */
    private fun E2eBrowser.inHand(name: String, owner: String): List<BoundingBox> {
        val field = battlefield(owner)
        return cards(name, owner).filter { it.y + it.height / 2 > field.y + field.height }.sortedBy { it.x }
    }

    /** Whether the page's semantics mirror places what [selector] finds now (attached and given a size). */
    private fun E2eBrowser.placed(selector: String): Boolean =
        boxes(selector).firstOrNull()?.let { box -> box.width > 0 } == true

    /** A click in the middle of [box] on the page's canvas. */
    private fun E2eBrowser.click(box: BoundingBox) = page.mouse().click(box.x + box.width / 2, box.y + box.height / 2)
}
