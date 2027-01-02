package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.android.COMPANION_OK_TAG
import org.asyncttwiz.android.COMPANION_OPTION_TAG
import org.asyncttwiz.android.ZONE_BADGE_TAG
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.GameAction
import org.asyncttwiz.protocol.GameLifecycle
import org.asyncttwiz.protocol.game.EngineJson
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Companions on two phones (owner, 2026-12-29; CR 103.2b, 702.139a): Alice's Ready asks for her companion, the game starts with it revealed
 * without asking anything, Bob sees it, and she puts it into her hand for {3} and casts it.
 */
class CompanionTest : E2e() {
    private val greyed = SemanticsMatcher("greyed") { "can't be paid now" in it.config.getOrElse(SemanticsProperties.StateDescription) { "" } }
    private val dialog = hasTestTag("companion-dialog")
    private val ok = hasTestTag(COMPANION_OK_TAG)
    private fun option(name: String) = hasTestTag("$COMPANION_OPTION_TAG-$name")
    private val inRow get() = "Ember Stowaway, owner ${alice.name}, untapped, Creature, 3/2, your companion"
    private val chip = hasContentDescription("Way Companion {3}")

    /** Alice in the lobby of a game with [deck] against Bob's Glimmers, Ready tapped: the companion dialog open. */
    private fun readyAsks(deck: TestDeck, deal: Deal.(TestAccount, TestAccount) -> Boolean = { _, _ -> true }) {
        startGame(deck, TestDeck.glimmers(), ready = false, deal = deal)
        prepared.chooseDeal()
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-GAMES")) }
        alice.tagged("menu-GAMES").performClick()
        waitUntil("Alice's Games screen") { alice.shows(hasTestTag("new-game")) && !alice.shows(hasTestTag("menu-GAMES")) && alice.showsText(game.gameName) }
        alice.nodes(hasText(game.gameName)).onLast().performScrollTo().performClick()
        waitUntil("Alice's Ready: ${alice.screen()}") { alice.shows(hasTestTag("lobby-ready") and isEnabled()) }
        alice.tagged("lobby-ready").performClick()
        waitUntil("the companion dialog: ${alice.screen()}") { alice.shows(dialog) }
        assertFalse(aliceReady(), "not ready before she has chosen")
    }

    private fun aliceReady() = ServerSetup.head(alice.account, game.id).preparation?.players?.single { it.accountId == alice.id }?.ready == true

    /** Alice's OK, then Bob's Ready (as his phone sends it): the game starts; both at its table. */
    private fun startWithOk() {
        waitUntil("OK can be pressed: ${alice.screen()}") { alice.shows(ok and isEnabled()) }
        alice.node(ok).performClick()
        waitUntil("Alice ready on the server") { aliceReady() }
        assertEquals(listOf("accepted"), ServerSetup.attempt(bob.account, ServerSetup.head(bob.account, game.id).summary, GameAction.Ready)
            .map { it.reason ?: it.outcome })
        game = ServerSetup.head(alice.account, game.id).summary
        assertEquals(GameLifecycle.ACTIVE, game.lifecycle)
        waitUntil("Alice's table") { alice.game?.shown != null }
        bob.openGame(game, this)
    }

    private fun stowaways(companion: List<Pair<TestCard, Int>> = listOf(TestCards.stowaway to 1), maybe: List<Pair<TestCard, Int>> = emptyList(),
        chosen: TestCard? = TestCards.stowaway) =
        TestDeck("Stowaways", listOf(TestCards.mountain to 14, TestCards.geode to 26), side = companion, maybe = maybe, companion = chosen)

    private fun companionOutside() = alice.named(alice.state.player(alice.me).outside, "Ember Stowaway")

    // LOB-293, LOB-294, LOB-296, HIS-301, ZON-146, ZON-147, ZON-148, HIS-091, TRN-170, CR 103.2b, 702.139a: the whole flow. Alice's only companion meets
    // its condition, so it is selected as her Ready's dialog opens; the game starts with nothing asked; Bob is shown the reveal and finds it in the
    // list of her cards usable from outside her hand; in her hand row its chip is greyed without the mana, then puts it into her hand, and she casts it
    @Test fun aCompanionIsChosenAtReadyRevealedPutIntoHandAndCast() {
        readyAsks(stowaways()) { a, _ -> hand(a).count { it == "Ember Geode" } >= 3 }
        waitUntil("the Stowaway selected: ${alice.screen()}") { alice.shows(option("Ember Stowaway") and isSelected()) }
        assertTrue(alice.showsText("Each permanent card in your starting deck has mana value 2 or less."), alice.screen())
        assertTrue(alice.shows(option("No companion")), alice.screen())
        startWithOk()
        assertTrue(arcanum.engine.state.ObjectStatus.RevealedCompanion in alice.state.obj(companionOutside().single())!!.statuses, "revealed")
        waitUntil("Bob is shown the reveal: ${bob.screen()}") { bob.showsRevealOk() }
        assertTrue(bob.showsText("${alice.name} revealed their companion"), bob.screen())
        assertFalse(alice.showsRevealOk(), "nothing to OK for Alice: ${alice.screen()}")
        // The choice came with the Ready, so nothing of the opening waited for it: both hands are dealt and both may mulligan at once
        for (player in listOf(alice, bob)) assertEquals(7, player.state.player(player.me).hand.size, "${player.name}'s hand")
        bob.revealOk()
        waitUntil("the reveal closed") { !bob.showsRevealOk() }
        for (player in listOf(alice, bob)) waitUntil("${player.name} may mulligan at once: ${player.screen()}") { player.showsControl("Mulligan") && player.showsControl("Keep") }
        bothKeep(bobAway = false)
        // Bob's table: the chip of her cards usable from outside her hand lists it, badged; holding it inspects it
        val others = hasContentDescription("${alice.name} may play 1 card from other zones")
        waitUntil("Alice's chip on Bob's table: ${bob.screen()}", along = listOf(alice)) { bob.shows(others) }
        bob.node(others).performClick()
        val listed = hasContentDescription("Ember Stowaway, Companion")
        waitUntil("the list names it: ${bob.screen()}") { bob.shows(listed) }
        assertTrue(bob.shows(hasTestTag("$ZONE_BADGE_TAG/companion")), "the companion badge: ${bob.screen()}")
        holding(bob.node(listed)) { assertTrue(bob.shows(hasContentDescription("Card inspection content")), "inspected: ${bob.screen()}") }
        // Alice's table: at the end of her hand row; without mana its chip is greyed and it says why
        waitUntil("Alice in her main phase, the Stowaway in her hand row: ${alice.screen()}", along = listOf(bob)) {
            alice.inOwnMain() && alice.settled(this) && alice.shows(hasContentDescription(inRow))
        }
        alice.described(inRow).performClick()
        waitUntil("raised with its chip greyed: ${alice.screen()}") { alice.raisedInHand() == "Ember Stowaway" && alice.shows(chip and greyed) }
        waitUntil("told why: ${alice.shownTexts}") { alice.told("Not enough mana.") }
        // ZON-147, ZON-111 (owner, 2027-01-01): held, the chip's popup says the card's companion line, not its other text
        holding(alice.node(chip)) {
            assertTrue(alice.shows(hasContentDescription("Details Companion {3}")), "the chip's popup: ${alice.screen()}")
            assertTrue(alice.showsText("Companion — Each permanent card in your starting deck has mana value 2 or less.", substring = true), alice.screen())
            assertFalse(alice.showsText("Haste", substring = true), alice.screen())
        }
        for (n in 1..3) {
            alice.playFromHand("Ember Geode", this)
            waitUntil("Geode $n on the battlefield", along = listOf(bob)) { alice.field("Ember Geode").size == n && alice.inOwnMain() && alice.settled(this) }
        }
        alice.described(inRow).performClick()
        waitUntil("raised with its chip: ${alice.screen()}") { alice.raisedInHand() == "Ember Stowaway" && alice.shows(chip) && !alice.shows(chip and greyed) }
        alice.node(chip).performClick()
        waitUntil("in her hand, on the server", along = listOf(bob)) {
            alice.hand("Ember Stowaway").size == 1 && alice.inOwnMain() && alice.engine { device.session.pending.isEmpty() }
        }
        assertTrue(companionOutside().isEmpty())
        waitUntil("Alice is told: ${alice.shownTexts}") { alice.told("You put Ember Stowaway into your hand ({3})") }
        // Alice waits too: playing along she would end her turn whenever this reaches Bob's table a moment late
        waitUntil("Bob is told: ${bob.shownTexts}") { bob.told("${alice.name} put Ember Stowaway into their hand ({3})") }
        waitUntil("no longer on Bob's chip: ${bob.screen()}") { !bob.shows(others) }
        // An ordinary hand card from then on
        alice.playFromHand("Ember Stowaway", this)
        waitUntil("the Stowaway cast", along = listOf(bob)) { alice.field("Ember Stowaway").size == 1 && alice.inOwnMain() }
    }

    // LOB-293, LOB-294, LOB-141: a companion in Maybe is asked about as one in Side is; Ember Vanguard's deck holds a card of mana value 4, so the Stowaway
    // is greyed, nothing is selected and OK waits; "No companion" starts the game without one, and nothing of it is told
    @Test fun aCompanionInMaybeWhoseConditionFailsIsGreyedAndNoneIsChosen() {
        readyAsks(TestDeck("Vanguards", listOf(TestCards.mountain to 20, TestCards.vanguard to 20), maybe = listOf(TestCards.stowaway to 1)))
        waitUntil("its condition shown: ${alice.screen()}") { alice.showsText("Each permanent card in your starting deck has mana value 2 or less.") }
        assertFalse(alice.shows(option("Ember Stowaway") and isEnabled()), "greyed: ${alice.screen()}")
        assertFalse(alice.shows(ok and isEnabled()), "nothing selected yet: ${alice.screen()}")
        alice.node(option("No companion")).performClick()
        startWithOk()
        assertEquals(1, companionOutside().size)
        assertTrue(arcanum.engine.state.ObjectStatus.RevealedCompanion !in alice.state.obj(companionOutside().single())!!.statuses, "not revealed")
        assertEquals(null, bob.game?.shown?.reveal, "nothing revealed to Bob")
        assertFalse(alice.shows(hasContentDescription("your companion", substring = true)), "none in her hand row: ${alice.screen()}")
    }

    /** A Random game with Alice's lent [decks], Alice starting, dealt until Bob has the one with a Side when [bobsHasSide] (whose it is comes out at random);
     * both at its table. */
    private fun randomGame(decks: List<TestDeck>, sameDeck: Boolean, bobsHasSide: Boolean = false) {
        launchPlayers()
        val (a, b) = alice.account to bob.account
        val box = ServerSetup.category(a, "Battle box")
        for (deck in decks) ServerSetup.deck(a, deck, box.id)
        val settings = org.asyncttwiz.protocol.DeckSettings(org.asyncttwiz.protocol.DeckLending.Categories(listOf(box.id)), onlyLent = true,
            sameDeck = sameDeck, random = true, redeal = true)
        fun accepted(account: TestAccount, vararg actions: GameAction) =
            assertEquals(List(actions.size) { "accepted" }, ServerSetup.attempt(account, game, *actions).map { it.reason ?: it.outcome })
        for (n in 1..30) {
            game = ServerSetup.invite(a, b, "E2E random companions $n ${java.util.UUID.randomUUID().toString().take(6)}")
            accepted(a, GameAction.SetDeckSettings(settings), GameAction.SetStarter(org.asyncttwiz.protocol.StarterChoice(a.id)), GameAction.Ready)
            accepted(b, GameAction.AcceptInvitation, GameAction.Ready)
            val head = ServerSetup.head(b, game.id)
            game = head.summary
            assertEquals(GameLifecycle.ACTIVE, game.lifecycle)
            // The one deck with cards outside the game tells whose is whose
            val engine = checkNotNull(head.engine).let { EngineJson(EngineJson.decodeDefinitions(it.definitions)).decodeModel(it.state).engine }
            if (!bobsHasSide || engine.player(PlayerId(b.id)).outside.isNotEmpty()) break
            check(n < 30) { "Bob was never dealt the deck with a Side" }
        }
        alice.openGame(game, this)
        bob.openGame(game, this)
    }

    // LOB-297, LOB-250, HIS-301, HIS-091: in a Random game both are dealt Alice's lent deck as the game starts, so nothing is asked at Ready: each table asks at
    // once with the lobby's dialog, the Stowaway selected; Bob takes none, which Alice's table tells her nothing of, in no chip and not on her timeline
    // (owner, 2026-12-31; it said "Bob chose"); Alice takes it, and Bob is shown that
    @Test fun aRandomGameAsksForTheCompanionOnTheTable() {
        randomGame(listOf(stowaways()), sameDeck = true)
        for (player in listOf(alice, bob)) {
            waitUntil("${player.name}'s dialog: ${player.screen()}") { player.shows(option("Ember Stowaway") and isSelected()) }
            assertFalse(player.showsText("Cancel"), "the game's question has no Cancel: ${player.screen()}")
        }
        // Bob answers first though Alice starts
        bob.node(option("No companion")).performClick()
        for (player in listOf(bob, alice)) {
            waitUntil("OK can be pressed") { player.shows(ok and isEnabled()) }
            player.node(ok).performClick()
            waitUntil("${player.name}'s dialog closed: ${player.screen()}") { !player.shows(dialog) }
        }
        waitUntil("Bob is shown the reveal: ${bob.screen()}", along = listOf(alice)) { bob.showsRevealOk() }
        assertFalse(alice.showsRevealOk(), "nothing to OK for Alice")
        for (p in listOf(alice, bob)) assertEquals(listOf(true, false), listOf(alice, bob).map { of -> p.state.player(of.me).outside
            .any { arcanum.engine.state.ObjectStatus.RevealedCompanion in p.state.obj(it)!!.statuses } }, "Alice's alone, on ${p.name}'s table")
        assertTrue(bob.showsText("${alice.name} revealed their companion"), bob.screen())
        bob.revealOk()
        waitUntil("both answers on Alice's phone", along = listOf(bob)) { listOf(alice, bob).all { it.engine { device.session.pending.isEmpty() } } && !alice.shown.behind }
        fun chose(event: org.asyncttwiz.protocol.game.GameEvent) = org.asyncttwiz.android.EngineEventText.noCompanionOfAnother(event, alice.id)
        val choices = alice.game!!.shown!!.line.filter(::chose)
        assertTrue(choices.isNotEmpty(), "Bob's choice is on her line")
        assertTrue(choices.none { org.asyncttwiz.android.EngineEventText.onTimeline(it, alice.id) }, "not on her timeline")
        assertFalse(alice.told("${bob.name} chose"), "told nothing of it: ${alice.shownTexts}")
    }

    // LOB-297, TRN-027, TRN-062 (prod, 2026-12-29: one player's companion question held back both players' hands): Bob alone has a companion to choose;
    // while his question is open Alice has her hand and her Keep and Mulligan, keeps, assumes his opening and plays a Mountain in turn 1; the
    // companion he takes then is shown to her and her turn stands
    @Test fun aCompanionToChooseHoldsBackNobody() {
        randomGame(listOf(stowaways(), TestDeck("Mountains", listOf(TestCards.mountain to 40))), sameDeck = false, bobsHasSide = true)
        waitUntil("Alice's hand and her Keep and Mulligan while Bob chooses: ${alice.screen()}", along = listOf(bob)) {
            alice.showsControl("Keep") && alice.showsControl("Mulligan") && alice.state.player(alice.me).hand.size == 7
        }
        waitUntil("Bob's dialog: ${bob.screen()}") { bob.shows(option("Ember Stowaway") and isSelected()) }
        assertEquals(7, bob.state.player(bob.me).hand.size, "Bob's hand is dealt too")
        alice.tap("Keep")
        waitUntil("Premove turn 1: ${alice.screen()}") { alice.showsControl("Premove turn 1") }
        alice.tap("Premove turn 1")
        waitUntil("Alice's main phase: ${alice.screen()}") { alice.inOwnMain() && alice.settled(this) }
        alice.playFromHand("Mountain", this)
        waitUntil("her land played, on the server") { alice.field("Mountain").size == 1 && alice.engine { device.session.pending.isEmpty() } }
        assertTrue(bob.shows(dialog), "Bob still chooses: ${bob.screen()}")
        bob.node(ok).performClick()
        // Nobody plays along from here: that would press Bob's Keep, or end Alice's turn, before they are looked at
        waitUntil("Alice is shown the reveal: ${alice.screen()}") { alice.showsRevealOk() }
        assertTrue(alice.showsText("${bob.name} revealed their companion"), alice.screen())
        alice.revealOk()
        assertEquals(1, alice.field("Mountain").size, "her land stands")
        assertTrue(alice.inOwnMain(), "still her main phase")
        waitUntil("Bob's own Keep and Mulligan: ${bob.screen()}") { bob.showsControl("Keep") && bob.showsControl("Mulligan") }
        bob.tap("Keep")
        waitUntil("Bob's keep on the server") { bob.engine { device.session.pending.isEmpty() } && bob.state.turn.number == 1 }
        assertEquals(1, alice.field("Mountain").size, "her land stands on his keep too")
    }

    // LOB-293, LOB-141: a companion in Maybe can be chosen as one in Side can; Cancel leaves her not ready
    @Test fun aCompanionInMaybeIsChosen() {
        readyAsks(stowaways(companion = emptyList(), maybe = listOf(TestCards.stowaway to 1)))
        alice.text("Cancel").performClick()
        waitUntil("the dialog closed") { !alice.shows(dialog) }
        assertFalse(aliceReady(), "Cancel leaves her not ready")
        alice.tagged("lobby-ready").performClick()
        waitUntil("the Stowaway selected: ${alice.screen()}") { alice.shows(option("Ember Stowaway") and isSelected()) }
        startWithOk()
        assertTrue(arcanum.engine.state.ObjectStatus.RevealedCompanion in alice.state.obj(companionOutside().single())!!.statuses, "revealed")
        waitUntil("Bob is shown the reveal: ${bob.screen()}") { bob.showsRevealOk() }
    }
}
