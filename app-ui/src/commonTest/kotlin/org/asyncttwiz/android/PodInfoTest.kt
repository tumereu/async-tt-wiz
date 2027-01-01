package org.asyncttwiz.android

import org.asyncttwiz.protocol.AccountIdentity
import org.asyncttwiz.protocol.DraftMode
import org.asyncttwiz.protocol.DraftSettings
import org.asyncttwiz.protocol.DraftSupply
import org.asyncttwiz.protocol.PodDetail
import org.asyncttwiz.protocol.PodMember
import org.asyncttwiz.protocol.PodPhase
import org.asyncttwiz.protocol.PodSource
import org.asyncttwiz.protocol.PodSourceKind
import kotlin.test.Test
import kotlin.test.assertEquals

class PodInfoTest {
    private val alice = AccountIdentity("alice", "Alice")
    private val bob = AccountIdentity("bob", "Bob")
    private fun detail(source: PodSource, settings: DraftSettings = DraftSettings(packsPerPlayer = 3)) = PodDetail("pod", "Friday",
        PodPhase.DRAFTING, alice, settings, source, DraftSupply(0, 0), listOf(PodMember(alice), PodMember(bob)), emptyList<AccountIdentity>(), updatedAt = "2026-12-04T00:00:00Z")
    private fun sets(packs: List<String>, names: List<String>) = PodSource(kind = PodSourceKind.SET, setCode = packs.first(),
        setName = names.first(), packSets = packs, packSetNames = names, label = names.distinct().joinToString(", "))

    // DRF-341 (owner, 2026-12-04): Pod info says what the pod drafts: a cube's name, one set's name, or each pack's set in pack
    // order, a run of packs of one set together
    @Test fun podInfoNamesWhatThePodDrafts() {
        assertEquals("Vintage cube", podInfoSource(detail(PodSource("Vintage cube", 540, label = "Vintage cube"))))
        assertEquals("Bloomburrow", podInfoSource(detail(sets(listOf("BLB"), listOf("Bloomburrow")))))
        assertEquals("Pack 1: Bloomburrow · Pack 2: Duskmourn · Pack 3: Bloomburrow",
            podInfoSource(detail(sets(listOf("BLB", "DSK", "BLB"), listOf("Bloomburrow", "Duskmourn", "Bloomburrow")))))
        // The stored grid drops trailing repeats: the last set carries on to the last pack
        assertEquals("Pack 1: Bloomburrow · Packs 2–3: Duskmourn",
            podInfoSource(detail(sets(listOf("BLB", "DSK"), listOf("Bloomburrow", "Duskmourn")))))
        assertEquals("Picks 1–2: Bloomburrow · Pick 3: Duskmourn", podInfoSource(detail(sets(listOf("BLB", "BLB", "DSK"),
            listOf("Bloomburrow", "Bloomburrow", "Duskmourn")), DraftSettings.arena().copy(packsPerPlayer = 3))))
        // DRF-344: a chaos pod's pool, never which pack got which set
        assertEquals("Chaos · 2 sets: Bloomburrow, Duskmourn", podInfoSource(detail(sets(listOf("BLB", "DSK"),
            listOf("Bloomburrow", "Duskmourn")).copy(label = "Chaos · 2 sets"), DraftSettings(chaos = true))))
    }

    // DRF-341 (owner, 2027-01-01): three setting tiles fit in a row at any dialog width, full size where they can be
    @Test fun podInfoTilesFitThreePerRow() {
        assertEquals(192, podTileSide(width = 696, gap = 16, full = 192))
        assertEquals(192, podTileSide(width = 608, gap = 16, full = 192))
        assertEquals(186, podTileSide(width = 592, gap = 16, full = 192))
        for (width in 400..607) assertEquals(true, 3 * podTileSide(width, 16, 192) + 2 * 16 <= width, "width $width")
    }

    // DRF-341: the members, the bot seats after them
    @Test fun podInfoListsTheMembersAndBots() {
        assertEquals("Alice, Bob", podInfoMembers(detail(PodSource("Cube", 1))))
        assertEquals("Alice, Bob · 2 bots", podInfoMembers(detail(PodSource("Cube", 1), DraftSettings(bots = 2)).let { pod ->
            pod.copy(members = pod.members + PodMember(AccountIdentity("bot-1", "Bot 1"), bot = true) +
                PodMember(AccountIdentity("bot-2", "Bot 2"), bot = true)) }))
    }
}
