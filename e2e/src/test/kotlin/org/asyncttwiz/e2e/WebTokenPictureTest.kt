package org.asyncttwiz.e2e

import com.microsoft.playwright.Page
import com.microsoft.playwright.Route
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Predicate
import javax.imageio.ImageIO
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Owner, desktop playtest 2026-11-15 (problem report VSVLSK): "Web UI token arts don't seem to load correctly, they're just
 * blank art." On the phone a token Automatum makes shows the best matching token picture of the card records (SYS-072); in
 * the browser the same token was drawn with the plain frame.
 */
class WebTokenPictureTest : E2e() {
    // SYS-072, WEB-026: Alice casts an Ember Herald on her phone, which makes a 1/1 red Elemental token. She opens the game in
    // her browser (desktop layout), whose card records find the test cards' Elemental token picture for it: the browser asks
    // for that picture, draws it on the token on the table, and resting the pointer on the token shows it large in the quick
    // look.
    // Scryfall's answers are the test's own: the token's picture is a plain magenta one, every other card has none
    @Test fun aTokensPictureLoadsOnTheWebTable() {
        startGame(TestDeck.thirds(TestCards.herald), deal = { a, _ -> "Mountain" in hand(a) && "Ember Herald" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Herald", this)
        fun token() = alice.shown.board.let { play -> play.board.cards.firstOrNull { it.token }?.let { card ->
            play.definitions.single { it.digest == card.definition }.definition
        } }
        waitUntil("the Herald's token on Alice's battlefield", along = listOf(bob)) { token() != null && alice.inOwnMain() && alice.settled(this) }
        // The phone here has no card records of its own (the test phones' token pictures stay plain): it only makes the token
        val made = assertNotNull(token())
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                val asked = CopyOnWriteArrayList<String>()
                web.page.route(Predicate { it.startsWith("https://api.scryfall.com/") || it.startsWith("https://cards.scryfall.io/") }) {
                    route -> answer(route, asked)
                }
                web.signIn(aliceAccount, "/games/${game.id}")
                web.waitFor("#main-button", 180_000.0)
                val label = "div[aria-label^='${made.name}, owner ${alice.name}, ']"
                waitUntil("the token on Alice's web table", timeoutSeconds = 120) { web.shows(label) }
                waitUntil("the browser asking for the token's picture (asked: $asked)", timeoutSeconds = 60) {
                    asked.any { ELEMENTAL in it && it.startsWith("https://cards.scryfall.io/") }
                }
                val box = web.box(label)
                waitUntil("the token drawn with its picture", timeoutSeconds = 30) { magenta(web.page, box) > .25 }
                // WEB-026: the quick look shows the token's picture large beside it
                val before = magentaOutside(web.page, box)
                web.cursorAt(box.x + box.width / 2, box.y + box.height / 2)
                waitUntil("the quick look showing the token's picture", timeoutSeconds = 30) {
                    magentaOutside(web.page, box) > before + box.width * box.height
                }
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebTokenPictureTest")
                throw failure
            }
        }
    }

    // SYS-072, LOB-283 (problem reports U93P7L, YVXYVD: Incubator tokens and their Phyrexian side drawn plain, no fault): Alice casts
    // Ember Strongbox and Ember Incubation on her phone, which incubates; in her browser the Incubator token is drawn with the test cards'
    // Incubator picture (its front, magenta); she transforms it on her phone with the Coffer's mana, and the browser draws its
    // Phyrexian side with that printing's back (green); the page reports no faults
    @Test fun aDoubleFacedTokensPicturesLoadOnTheWebTable() {
        startGame(TestDeck("Broods", listOf(TestCards.strongbox to 20, TestCards.incubation to 20)),
            deal = { a, _ -> "Ember Strongbox" in hand(a) && "Ember Incubation" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Strongbox", this)
        waitUntil("the Strongbox on the battlefield", along = listOf(bob)) { alice.field("Ember Strongbox").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Incubation", this)
        fun token() = alice.state.battlefield.mapNotNull { alice.state.obj(it) }.firstOrNull { it.token }
        waitUntil("the Incubator token on Alice's battlefield", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            token() != null && alice.state.stack.isEmpty() && alice.inOwnMain() && alice.settled(this)
        }
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                val asked = CopyOnWriteArrayList<String>()
                web.page.route(Predicate { it.startsWith("https://api.scryfall.com/") || it.startsWith("https://cards.scryfall.io/") }) {
                    route -> answerIncubator(route, asked)
                }
                web.signIn(aliceAccount, "/games/${game.id}")
                web.waitFor("#main-button", 180_000.0)
                val front = "div[aria-label^='Incubator Token, owner ${alice.name}, ']"
                waitUntil("the Incubator on Alice's web table", timeoutSeconds = 120) { web.shows(front) }
                waitUntil("the browser asking for the Incubator's picture (asked: $asked)", timeoutSeconds = 60) {
                    asked.any { INCUBATOR in it && it.startsWith("https://cards.scryfall.io/") }
                }
                waitUntil("the Incubator drawn with its front picture", timeoutSeconds = 30) { magenta(web.page, web.box(front)) > .25 }
                // Transformed on her phone ({2}: the Coffer's {C}{C})
                alice.battlefieldCard("Incubator Token").performClick()
                waitUntil("the token transformed on Alice's phone", along = listOf(bob)) {
                    if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
                    token()?.face == 1 && alice.state.stack.isEmpty() && alice.inOwnMain()
                }
                val back = "div[aria-label^='Phyrexian Token, owner ${alice.name}, ']"
                waitUntil("the Phyrexian on Alice's web table", timeoutSeconds = 120) { web.shows(back) }
                waitUntil("the Phyrexian drawn with the printing's back picture", timeoutSeconds = 60) { green(web.page, web.box(back)) > .25 }
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebTokenPictureTest")
                throw failure
            }
        }
    }

    // SYS-072 (problem reports YGBZ39, X9232L, Z88YNY, G7ME9B: a Young Hero Role drawn with the plain frame, a fault): Alice casts Ember
    // Heroics on her phone, making a Young Hero Role token attached to her Ash Pup. The test cards print that Role only as the second
    // half of a token of two Roles (Cursed // Young Hero), as Role tokens are printed; her browser's card records take that half for
    // it, so the browser asks for that token's picture for the Young Hero on her table; the page reports no faults
    @Test fun aRolePrintedOnlyAsASecondHalfGetsThatTokensPicture() {
        startGame(TestDeck("Heroes", listOf(TestCards.pup to 20, TestCards.heroics to 20)),
            deal = { a, _ -> "Ash Pup" in hand(a) && "Ember Heroics" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ash Pup", this)
        waitUntil("the Pup on the battlefield", along = listOf(bob)) { alice.field("Ash Pup").isNotEmpty() && alice.inOwnMain() }
        alice.playFromHand("Ember Heroics", this)
        // The Pup is her only creature: Quick may choose it itself (SYS-063)
        waitUntil("Alice's target bar or the Heroics cast: ${alice.screen()}", along = listOf(bob)) {
            alice.shows(hasContentDescription("Choose targets")) || alice.state.stack.isNotEmpty()
        }
        if (alice.shows(hasContentDescription("Choose targets"))) alice.battlefieldCard("Ash Pup").performClick()
        fun role() = alice.state.battlefield.mapNotNull { alice.state.obj(it) }.firstOrNull { it.token }
        waitUntil("the Young Hero on Alice's Pup", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            role() != null && alice.state.stack.isEmpty() && alice.inOwnMain() && alice.settled(this)
        }
        val roles = assertNotNull(TestCards.roles.scryfallId)
        E2eBrowser(width = 1440, height = 900).use { web ->
            try {
                val asked = CopyOnWriteArrayList<String>()
                web.page.route(Predicate { it.startsWith("https://api.scryfall.com/") || it.startsWith("https://cards.scryfall.io/") }) {
                    route -> answerRoles(route, roles, asked)
                }
                web.signIn(aliceAccount, "/games/${game.id}")
                web.waitFor("#main-button", 180_000.0)
                waitUntil("the Young Hero on Alice's web table", timeoutSeconds = 120) { web.shows("div[aria-label^='Young Hero, owner ${alice.name}, ']") }
                waitUntil("the browser asking for the Roles token's picture for it", timeoutSeconds = 60) {
                    asked.any { roles in it && it.startsWith("https://cards.scryfall.io/") }
                }
                val faults = web.faults()
                assertTrue(faults.isEmpty(), "The page reported faults:\n${faults.joinToString("\n")}")
            } catch (failure: Throwable) {
                web.evidence("WebTokenPictureTest")
                throw failure
            }
        }
    }

    /** The test's Scryfall for the token of two Roles [id]: one picture (magenta) for both, as a "flip" card has (its halves share it). */
    private fun answerRoles(route: Route, id: String, asked: MutableList<String>) {
        val url = route.request().url()
        asked += url
        val cors = mapOf("Access-Control-Allow-Origin" to "*")
        when {
            url == "https://api.scryfall.com/cards/$id" -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "application/json")).setBody(
                    """{"object":"card","id":"$id","name":"Cursed // Young Hero","layout":"flip","image_uris":{""" +
                        listOf("small", "normal", "large", "png", "art_crop").joinToString(",") {
                            "\"$it\":\"https://cards.scryfall.io/$it/front/1/2/$id.png\""
                        } + """},"card_faces":[{"object":"card_face","name":"Cursed"},{"object":"card_face","name":"Young Hero"}]}"""))
            url.startsWith("https://cards.scryfall.io/") && id in url -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "image/png")).setBodyBytes(PICTURE))
            else -> route.fulfill(Route.FulfillOptions().setStatus(404).setHeaders(cors + ("Content-Type" to "application/json"))
                .setBody("""{"object":"error","status":404}"""))
        }
    }

    /** The test's Scryfall for the Incubator: a double-faced token, its front's pictures magenta, its back's green. */
    private fun answerIncubator(route: Route, asked: MutableList<String>) {
        val url = route.request().url()
        asked += url
        val cors = mapOf("Access-Control-Allow-Origin" to "*")
        fun uris(side: String) = listOf("small", "normal", "large", "png", "art_crop").joinToString(",") {
            "\"$it\":\"https://cards.scryfall.io/$it/$side/7/d/$INCUBATOR.png\"" }
        when {
            url == "https://api.scryfall.com/cards/$INCUBATOR" -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "application/json")).setBody(
                    """{"object":"card","id":"$INCUBATOR","name":"Incubator // Phyrexian","layout":"double_faced_token","card_faces":[""" +
                        """{"object":"card_face","name":"Incubator","image_uris":{${uris("front")}}},""" +
                        """{"object":"card_face","name":"Phyrexian","image_uris":{${uris("back")}}}]}"""))
            url.startsWith("https://cards.scryfall.io/") && INCUBATOR in url -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "image/png")).setBodyBytes(if ("/back/" in url) BACK else PICTURE))
            else -> route.fulfill(Route.FulfillOptions().setStatus(404).setHeaders(cors + ("Content-Type" to "application/json"))
                .setBody("""{"object":"error","status":404}"""))
        }
    }

    /** The share of the page's pixels inside [box] that are the back picture's green. */
    private fun green(page: Page, box: com.microsoft.playwright.options.BoundingBox): Double {
        val image = screenshot(page)
        var all = 0; var hits = 0
        for (x in box.x.toInt() until (box.x + box.width).toInt()) for (y in box.y.toInt() until (box.y + box.height).toInt()) {
            if (x !in 0 until image.width || y !in 0 until image.height) continue
            all++
            val rgb = image.getRGB(x, y)
            if ((rgb shr 16 and 255) < 60 && (rgb shr 8 and 255) > 200 && (rgb and 255) < 60) hits++
        }
        return if (all == 0) 0.0 else hits.toDouble() / all
    }

    /** The test's Scryfall: card data and a magenta picture for the Elemental token, nothing for any other card. */
    private fun answer(route: Route, asked: MutableList<String>) {
        val url = route.request().url()
        asked += url
        val cors = mapOf("Access-Control-Allow-Origin" to "*")
        when {
            url == "https://api.scryfall.com/cards/$ELEMENTAL" -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "application/json")).setBody(
                    """{"object":"card","id":"$ELEMENTAL","name":"Elemental","layout":"token","image_uris":{""" +
                        listOf("small", "normal", "large", "png", "art_crop").joinToString(",") {
                            "\"$it\":\"https://cards.scryfall.io/$it/front/6/3/$ELEMENTAL.png\""
                        } + "}}"))
            url.startsWith("https://cards.scryfall.io/") && ELEMENTAL in url -> route.fulfill(Route.FulfillOptions().setStatus(200)
                .setHeaders(cors + ("Content-Type" to "image/png")).setBodyBytes(PICTURE))
            else -> route.fulfill(Route.FulfillOptions().setStatus(404).setHeaders(cors + ("Content-Type" to "application/json"))
                .setBody("""{"object":"error","status":404}"""))
        }
    }

    private fun screenshot(page: Page): BufferedImage = ImageIO.read(page.screenshot().inputStream())

    private fun isMagenta(rgb: Int): Boolean {
        val red = (rgb shr 16) and 255; val green = (rgb shr 8) and 255; val blue = rgb and 255
        return red > 200 && blue > 200 && green < 60
    }

    /** The share of the page's pixels inside [box] that are the token picture's magenta. */
    private fun magenta(page: Page, box: com.microsoft.playwright.options.BoundingBox): Double {
        val image = screenshot(page)
        var all = 0; var hits = 0
        for (x in box.x.toInt() until (box.x + box.width).toInt()) for (y in box.y.toInt() until (box.y + box.height).toInt()) {
            if (x !in 0 until image.width || y !in 0 until image.height) continue
            all++
            if (isMagenta(image.getRGB(x, y))) hits++
        }
        return if (all == 0) 0.0 else hits.toDouble() / all
    }

    /** How many of the page's pixels outside [box] are the token picture's magenta. */
    private fun magentaOutside(page: Page, box: com.microsoft.playwright.options.BoundingBox): Int {
        val image = screenshot(page)
        var hits = 0
        for (x in 0 until image.width) for (y in 0 until image.height) {
            if (x >= box.x && x < box.x + box.width && y >= box.y && y < box.y + box.height) continue
            if (isMagenta(image.getRGB(x, y))) hits++
        }
        return hits
    }

    private companion object {
        /** The test cards' Elemental token (TST T1, tests/fixtures/card-catalog), the best match for Ember Herald's token. */
        const val ELEMENTAL = "6312ffc2-54f2-5922-b5ac-a64cd065503c"
        /** The test cards' Incubator token (E2E, TestCards.incubator): its picture id, both sides'. */
        const val INCUBATOR = "7d7015fa-56b7-304d-b5f1-0d6ca59098a6"
        /** A plain green card picture: the Incubator's back. */
        val BACK: ByteArray = BufferedImage(488, 680, BufferedImage.TYPE_INT_RGB).let { image ->
            val graphics = image.createGraphics()
            graphics.color = java.awt.Color(0, 255, 0)
            graphics.fillRect(0, 0, image.width, image.height)
            graphics.dispose()
            ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        }
        /** A plain magenta card picture. */
        val PICTURE: ByteArray = BufferedImage(488, 680, BufferedImage.TYPE_INT_RGB).let { image ->
            val graphics = image.createGraphics()
            graphics.color = java.awt.Color(255, 0, 255)
            graphics.fillRect(0, 0, image.width, image.height)
            graphics.dispose()
            ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        }
    }
}
