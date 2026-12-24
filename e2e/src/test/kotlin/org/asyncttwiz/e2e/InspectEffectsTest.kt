package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner playtest, 2026-11-12 (Scheming Fence): Inspect missed what the card gained and what was chosen for it. It lists every
 * effect on a card from the engine's view of its effects, and a card an effect applies to carries a violet sparkle. Alice's
 * Ember Cairn ({T}: Add {R}. {5}: You gain 1 life.) is chosen by her Scheming Warden as it enters.
 */
class InspectEffectsTest : E2e() {
    private val changes = hasAnyAncestor(hasContentDescription("Card changes"))
    private val bar = hasContentDescription("Choose on the table")

    /** The change lines Inspect shows [player] now, top to bottom. */
    private fun lines(player: E2ePlayer = alice): List<String> = player.nodes(hasText("", substring = true) and changes).fetchSemanticsNodes()
        .sortedBy { it.positionInRoot.y }.flatMap { node ->
            if (SemanticsProperties.Text in node.config) node.config[SemanticsProperties.Text].map { it.text } else emptyList() }

    private fun marked(player: E2ePlayer, name: String) = player.shows(hasContentDescription("$name, owner ${alice.name}, ", substring = true) and
        hasContentDescription(", changed by effects", substring = true))

    // TBL-104, TBL-183, TBL-133, TBL-192, TBL-134, TBL-136 (owner 2026-11-12: Scheming Fence): holding the Warden lists what was chosen for it and the
    // abilities it has from the Cairn; holding the Cairn lists that its abilities can't be activated; both carry the effects
    // marker, on Bob's table too
    @Test fun inspectListsGainedAbilitiesAndWhatWasChosen() {
        startGame(TestDeck("Fence", listOf(TestCards.mountain to 14, TestCards.cairn to 13, TestCards.schemer to 13)),
            deal = { a, _ -> "Ember Cairn" in hand(a) && "Scheming Warden" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Ember Cairn", this)
        waitUntil("the Cairn on the battlefield", along = listOf(bob)) { alice.field("Ember Cairn").isNotEmpty() && alice.inOwnMain() }
        assertFalse(marked(alice, "Ember Cairn"), "no marker while nothing applies to it")
        alice.playFromHand("Scheming Warden", this)
        waitUntil("the Warden asking for a permanent: ${alice.screen()}", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.shows(bar)
        }
        alice.battlefieldCard("Ember Cairn").performClick()
        waitUntil("the Warden on the battlefield: ${alice.screen()}", along = listOf(bob)) {
            if (alice.shows(bar) && alice.shows(hasTestTag("main-button") and isEnabled())) alice.once { alice.node(hasTestTag("main-button")).performClick() }
            alice.field("Scheming Warden").isNotEmpty() && alice.state.stack.isEmpty() && alice.inOwnMain()
        }
        run(skip = java.time.Duration.ofMillis(500))
        holding(alice.battlefieldCard("Scheming Warden")) {
            assertEquals(listOf("Chosen: Ember Cairn", "Has the activated abilities of Ember Cairn", "Entered this turn"), lines(), alice.screen())
        }
        holding(alice.battlefieldCard("Ember Cairn")) {
            assertTrue("Its abilities can't be activated" in lines(), "${lines()}")
        }
        // The effects marker on both, read aloud as "changed by effects"
        assertTrue(marked(alice, "Scheming Warden") && marked(alice, "Ember Cairn"), alice.screen())
        waitUntil("Bob's table marks them too", along = listOf(alice)) { marked(bob, "Scheming Warden") && marked(bob, "Ember Cairn") }
    }

    // TBL-134, CR 508.1d (owner, 2026-12-01: "a certain player" was a stand-in; the card's words kept, the player in brackets): Alice's
    // Ember Warcry makes Bob's Ember Cub attack a player other than her: holding the Cub, both read "other than you (Alice)".
    // CMB-107, TBL-212 (owner, 2026-12-24): in Bob's next turn his Cub's badge "must attack" shows on both tables while he declares attackers; going on
    // without it is refused in plain words, and staged it carries the badge no more
    @Test fun aRequirementNamesThePlayer() {
        startGame(TestDeck("Warcries", listOf(TestCards.mountain to 20, TestCards.warcry to 20)),
            TestDeck("Cubs", listOf(TestCards.mountain to 20, TestCards.cub to 20)), bobStarts = true,
            deal = { a, b -> "Ember Warcry" in hand(a) && "Mountain" in hand(b) && "Ember Cub" in hand(b) })
        bothOpen()
        alice.tap("Keep")
        bob.tap("Keep")
        waitUntil("Bob's first Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.number == 1 }
        bob.playFromHand("Mountain", this)
        waitUntil("Bob's Mountain on the battlefield", along = listOf(alice)) { bob.field("Mountain").isNotEmpty() && bob.inOwnMain() }
        bob.playFromHand("Ember Cub", this)
        waitUntil("Bob's Cub on the battlefield", along = listOf(alice)) { bob.field("Ember Cub").isNotEmpty() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's Main 1", along = listOf(bob)) { alice.inOwnMain() && alice.field("Ember Cub", bob.me).size == 1 }
        alice.playFromHand("Ember Warcry", this)
        waitUntil("the Warcry resolved: ${alice.screen()}", along = listOf(bob)) {
            if (alice.stepArrow() == "Resolve") alice.once { alice.tap("Resolve") }
            alice.state.stack.isEmpty() && alice.state.effects.isNotEmpty() && alice.inOwnMain()
        }
        run(skip = java.time.Duration.ofMillis(500))
        holding(alice.battlefieldCard("Ember Cub", owner = bob)) {
            assertTrue(lines().any { it.startsWith("Attacks a player other than you (${alice.name}) if able") }, "${lines()}")
            assertFalse(lines().any { "certain" in it }, "${lines()}")
        }
        waitUntil("Bob's table has the effect", along = listOf(alice)) { bob.state.effects.isNotEmpty() }
        run(skip = java.time.Duration.ofMillis(500))
        holding(bob.battlefieldCard("Ember Cub")) {
            assertTrue(lines(bob).any { it.startsWith("Attacks a player other than you (${alice.name}) if able") }, "${lines(bob)}")
        }
        val mustAttack = hasContentDescription("must attack")
        alice.hold("To combat")
        waitUntil("Bob's next Main 1", along = listOf(alice)) { bob.inOwnMain() && bob.state.turn.number == 3 }
        assertFalse(bob.shows(mustAttack), "no badge in his main phase: ${bob.screen()}")
        bob.tap("To combat")
        waitUntil("Bob declaring attackers", along = listOf(alice)) {
            bob.state.turn.step == TurnStep.DeclareAttackers && bob.stepArrow() == "No attack"
        }
        bob.combatWorkedOut(this)
        waitUntil("the Cub's badge on both tables: ${bob.screen()} ${alice.screen()}", along = listOf(alice)) {
            bob.shows(mustAttack) && alice.shows(mustAttack)
        }
        run(skip = java.time.Duration.ofSeconds(1))
        bob.node(hasTestTag("main-button")).performClick()
        waitUntil("why he can't go on without it: ${bob.screen()}") { bob.showsText("Ember Cub must attack if able.") }
        assertEquals(TurnStep.DeclareAttackers, bob.state.turn.step, "nothing declared")
        bob.stageAttacker("Ember Cub", this)
        waitUntil("the Cub staged, its badge gone: ${bob.screen()}") { bob.stepArrow() == "Attack (1)" && !bob.shows(mustAttack) }
    }
}
