package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.engine.EngineProbes
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner-reported prod bug (2026-12-24, play 87f7ade3): the app froze, and Android closed it, each time TjamTjam pressed Resolve on the
 * other player's Tidehollow Sculler's enter trigger ("target opponent reveals their hand and you choose a nonland card from it"), which
 * resolves on the revealing player's device. Every land of his was tapped and his hand held March of Otherworldly Light ({X}{W}, "you may
 * exile any number of white cards from your hand. This spell costs {2} less …"): whether he could cast it was searched through every X
 * with every target on each of the many looks his device takes around a press, seconds on a phone, while the main thread waited.
 * Here Bob, with no land, holds an invented March as Alice's invented Sculler enters.
 */
class RevealedHandXSpellTest : E2e() {
    private val inChoice = hasAnyAncestor(hasContentDescription("Automatum choice"))

    // CR 601.2f, 117.3: Bob can't cast his Procession at any X; the trigger resolves (on his device) without the phones searching every X
    // and target, Alice chooses the Procession from his revealed hand and it is exiled
    @Test fun theRevealingPlayersXSpellDoesNotFreezeTheResolve() {
        startGame(TestDeck("Sextons", listOf(TestCards.mountain to 20, TestCards.sexton to 20)),
            TestDeck("Processions", listOf(TestCards.plains to 20, TestCards.procession to 10, TestCards.cub to 10)),
            deal = { a, b -> "Hollow Sexton" in hand(a) && "Procession of Ashen Dawn" in hand(b) && "Ember Cub" in hand(b) })
        bothOpen()
        bothKeep(bobAway = false)
        var layers = 0
        EngineProbes.layersWorkedOut = { layers++ }
        try {
            alice.playFromHand("Hollow Sexton", this)
            waitUntil("Bob's Procession in Alice's choice panel", along = listOf(bob)) {
                if (alice.shows(hasText("Choose target opponent") and isHeading()))
                    alice.once { alice.node(hasContentDescription("${bob.name}, life 20", substring = true)).performClick() }
                for (p in listOf(alice, bob)) if (p.stepArrow() == "Resolve" || p.stepArrow() == "Pass") p.once { p.tap(p.stepArrow()!!) }
                // Alice's reveal panel of his hand, answered with OK, then her choice
                for (p in listOf(alice, bob)) if (p.showsRevealOk()) p.once { p.revealOk() }
                alice.nodes(hasContentDescription("Procession of Ashen Dawn", substring = true) and inChoice).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            EngineProbes.layersWorkedOut = null
        }
        // About 280 here; before, about 1400 (each look at whether Bob could cast it searched every X and target)
        assertTrue(layers < LAYERS, "the layers worked out $layers times from the cast to Alice's choice")
        alice.nodes(hasContentDescription("Procession of Ashen Dawn", substring = true) and inChoice)[0].performClick()
        run(skip = java.time.Duration.ofMillis(300))
        if (alice.showsControl("OK")) alice.tap("OK")
        waitUntil("the Procession exiled on both tables", along = listOf(bob)) {
            if (bob.showsRevealOk()) bob.once { bob.revealOk() }
            listOf(alice, bob).all { p -> p.state.exile.any { cardName(p.state, it) == "Procession of Ashen Dawn" } }
        }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal")
    }

    private companion object {
        const val LAYERS = 700
    }
}
