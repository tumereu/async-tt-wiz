package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.asyncttwiz.protocol.PodPhase
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Mixing sets before one is chosen (owner, 2027-01-01): in a new pod without a set Alice taps Mix sets, which used to say
 * "Choose a set first", fills the empty grid from its row labels, and creates the pod once no cell is empty.
 */
class MixBeforeSetTest : E2e() {
    // DRF-198, DRF-178
    @Test fun aNewPodMixesSetsWithoutChoosingOneFirst() {
        launchPlayers(aliceCatalog = true)
        waitUntil("Alice's card records installed") { alice.catalog!!.state.ready }
        waitUntil("Alice's menu") { alice.shows(hasTestTag("menu-PODS")) }
        alice.tagged("menu-PODS").performClick()
        waitUntil("Alice's Pods") { alice.shows(hasTestTag("new-pod")) }
        alice.tagged("new-pod").performClick()
        waitUntil("Mix sets") { alice.shows(hasTestTag("mix-sets")) }
        assertNull(alice.pods.state.creating!!.set)
        alice.tagged("mix-sets").performScrollTo().performClick()
        waitUntil("the empty pack grid") { alice.shows(hasTestTag("pack-grid")) }
        for ((row, set) in listOf("Test Set", "Thornwall Crossing", "Test Set").withIndex()) {
            assertNull(alice.pods.state.creating!!.set, "no pod to create while a cell is empty")
            alice.tagged("pack-row-$row").performScrollTo().performClick()
            waitUntil("$set in the list for row $row") { alice.shows(hasTestTag("pack-set-title")) && alice.showsText(set) }
            alice.node(hasClickAction() and hasAnyDescendant(hasText(set))).performScrollTo().performClick()
            waitUntil("the set list closed") { !alice.pods.setPicker.state.open }
        }
        alice.nodes(hasClickAction() and hasAnyDescendant(hasText("Create"))).onFirst().performClick()
        waitUntil("the pod from the grid") { alice.pods.state.detail?.source?.packSets == listOf("TST", "TWL", "TST") }
        assertEquals(PodPhase.SETUP, alice.pods.state.detail!!.phase)
    }
}
