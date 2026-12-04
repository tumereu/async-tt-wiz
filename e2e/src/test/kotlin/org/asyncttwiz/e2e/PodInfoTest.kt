package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.android.ShellDestination
import org.asyncttwiz.protocol.CreatePod
import org.asyncttwiz.protocol.DraftSettings
import org.asyncttwiz.protocol.PodRequest
import org.junit.Test
import java.util.UUID
import kotlin.test.assertTrue

/**
 * What a pod drafts (owner, 2026-12-04): Alice makes a Booster pod whose first pack is Thornwall Crossing and whose other two
 * are Test Set, and invites Bob. His invitation names both sets, on the Pods screen under the pod's name and in the side menu;
 * once the draft has started, Pod info in the pod's ⋮ menu shows each pack's set and the pod's settings, read-only.
 */
class PodInfoTest : E2e() {
    // DRF-012, LOB-018, DRF-341, DRF-076
    @Test fun anInvitationNamesWhatThePodDraftsAndPodInfoShowsEachPacksSet() {
        launchPlayers()
        val name = "E2E pod info ${UUID.randomUUID().toString().take(6)}"
        val pod = runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use {
                it.create(alice.account.token, CreatePod(UUID.randomUUID().toString(), name, packSets = listOf("TWL", "TST"),
                    settings = DraftSettings(packsPerPlayer = 3, cardsPerPack = 5))).id
            }
        }
        ServerSetup.invitePod(alice.account, bob.account, pod)
        bob.auth.navigate(ShellDestination.PODS)
        bob.pods.refresh()
        // DRF-012: the Pods screen's invitation names both sets under the pod's name
        waitUntil("Bob's invitation naming what the pod drafts") {
            bob.shows(hasTestTag("pod-invitation-source") and hasText("Thornwall Crossing, Test Set"))
        }
        val title = bob.node(hasText(name)).fetchSemanticsNode().boundsInRoot
        val source = bob.tagged("pod-invitation-source").fetchSemanticsNode().boundsInRoot
        assertTrue(source.top >= title.bottom, "under the name: $title, $source")
        // LOB-018: the side menu's invitation row reads "creator · mode · what it drafts"
        bob.described("Open navigation").performClick()
        waitUntil("the side menu's invitation row naming the sets") {
            bob.shows(hasText(" · Booster · Thornwall Crossing, Test Set", substring = true) and
                hasAnyAncestor(hasTestTag("navigation-pod-invitation-$pod")))
        }
        bob.tagged("navigation-pod-invitation-$pod").performClick()
        waitUntil("the side menu closed") { !bob.auth.state.drawerOpen }

        runBlocking {
            org.asyncttwiz.android.PodApi(E2eStack.origin, E2eHttp.client()).use { it.accept(bob.account.token, pod, PodRequest(UUID.randomUUID().toString())) }
        }
        ServerSetup.startPod(alice.account, pod)
        bob.pods.refresh()
        waitUntil("the pod in Bob's list") { bob.showsText(name) }
        bob.text(name).performScrollTo().performClick()
        waitUntil("Bob's draft") {
            if (bob.pods.state.selected != pod && bob.showsText(name)) bob.text(name).performClick()
            bob.pods.state.detail?.takeIf { it.id == pod }?.draft?.head != null && bob.shows(hasContentDescription("Pod actions"))
        }
        // DRF-341: Pod info, the ⋮ menu's first row
        bob.described("Pod actions").performClick()
        waitUntil("the pod's menu") { bob.shows(hasTestTag("pod-info")) }
        bob.tagged("pod-info").performClick()
        waitUntil("Pod info") { bob.shows(hasTestTag("pod-info-dialog")) }
        waitUntil("each pack's set in pack order") {
            bob.shows(hasTestTag("pod-info-source") and hasText("Drafts: Pack 1: Thornwall Crossing · Packs 2–3: Test Set"))
        }
        assertTrue(bob.shows(hasTestTag("pod-info-members")) && bob.shows(hasTestTag("pod-info-creator")), bob.screen())
        bob.tagged("pod-info-close").performClick()
        waitUntil("Pod info closed") { !bob.shows(hasTestTag("pod-info-dialog")) }
        assertTrue(!bob.refusalSeen, "no refusal")
    }
}
