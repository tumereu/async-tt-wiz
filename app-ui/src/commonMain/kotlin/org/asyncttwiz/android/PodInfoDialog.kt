package org.asyncttwiz.android

import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.asyncttwiz.protocol.DraftMode
import org.asyncttwiz.protocol.PodDetail
import org.asyncttwiz.protocol.PodPackGrid
import org.asyncttwiz.protocol.PodSourceKind
import org.asyncttwiz.storage.DraftableSet

/**
 * DRF-341 (owner, 2026-12-04): what a pod drafts, in words: the cube's name; one set's name; or, for packs of several sets
 * (DRF-177), each pack's set in pack order, a run of packs from one set together ("Pack 1: Bloomburrow · Packs 2–3: Duskmourn").
 * An Arena pod's packs are its picks ("Pick 1"), a Grid pod's its grids. A chaos pod's pool (DRF-344): "Chaos · 2 sets:
 * Bloomburrow, Duskmourn".
 */
fun podInfoSource(detail: PodDetail): String {
    val source = detail.source
    if (source.kind != PodSourceKind.SET) return source.label.ifBlank { source.cubeName }
    val names = source.packSets.zip(source.packSetNames).toMap()
    fun name(code: String) = names[code] ?: code
    // DRF-344: a chaos pod's pool; which pack got which set shows only as packs are opened
    if (detail.settings.chaos) return "${source.label}: ${source.packSets.joinToString { name(it) }}"
    if (source.packSets.size <= 1 || !PodPackGrid.mixed(source.packSets) || PodPackGrid.rows(detail.settings) == null)
        return source.label.ifBlank { source.setName ?: source.setCode.orEmpty() }
    val cells = PodPackGrid.cells(source.packSets, detail.settings)
    val (one, many) = when (detail.settings.mode) {
        DraftMode.ARENA -> "Pick" to "Picks"
        DraftMode.GRID -> "Grid" to "Grids"
        else -> "Pack" to "Packs"
    }
    val runs = mutableListOf<Triple<Int, Int, String>>()
    cells.forEachIndexed { index, code ->
        val last = runs.lastOrNull()
        if (last != null && last.third == code) runs[runs.lastIndex] = last.copy(second = index) else runs += Triple(index, index, code)
    }
    return runs.joinToString(" · ") { (from, to, code) ->
        (if (from == to) "$one ${from + 1}" else "$many ${from + 1}–${to + 1}") + ": " + name(code)
    }
}

/** DRF-341: the pod's creator and members, the bot seats after them ("Alice, Bob · 2 bots"). */
fun podInfoMembers(detail: PodDetail): String =
    detail.members.filterNot { it.bot }.joinToString { it.account.username } + when (val bots = detail.settings.bots) {
        0 -> ""
        1 -> " · 1 bot"
        else -> " · $bots bots"
    }

/**
 * DRF-341 (owner, 2026-12-04): Pod info, from the started pod's ⋮ menu (DRF-076): read-only, the pod's creator, members and
 * what it drafts ([podInfoSource]), then the setup form (DRF-018 to DRF-030) as its members saw it before the start, nothing
 * in it changeable, so every setting shows in the setup's own words, its tiles three per row as in
 * the setup on a phone, smaller where the dialog is narrow (owner, 2027-01-01); one Close button. [set] names a pack grid's sets.
 */
@Composable
fun PodInfoDialog(detail: PodDetail, set: (String) -> DraftableSet?, dismiss: () -> Unit) {
    val drafts = podInfoSource(detail)
    LaunchedEffect(detail.id) {
        AppLog.info("pod", "Pod ${detail.id.take(8)}: Pod info opened: ${podModeName(detail.settings.mode)}, drafts \"$drafts\", " +
            "${detail.members.count { !it.bot }} members, ${detail.settings.bots} bots")
    }
    ScreenDialog(dismiss, Modifier.testTag("pod-info-dialog"), title = "Pod info", maxWidth = 480.dp, actions = {
        DialogMainButton("Close", dismiss, Modifier.testTag("pod-info-close"), icon = "close")
    }) {
        Text("Created by ${detail.creator.username}", Modifier.testTag("pod-info-creator"), style = MaterialTheme.typography.bodyMedium)
        Text("Members: ${podInfoMembers(detail)}", Modifier.testTag("pod-info-members"), style = MaterialTheme.typography.bodyMedium)
        if (drafts.isNotBlank()) Text("Drafts: $drafts", Modifier.testTag("pod-info-source").widthIn(max = 448.dp),
            style = MaterialTheme.typography.bodyMedium)
        val grid = detail.source.packSets.takeIf { detail.source.kind == PodSourceKind.SET && it.isNotEmpty() }
            ?.let { PodPackGridUi(it, set, choose = null) }
        PodSettingsForm(detail.name, detail.settings, detail.source, detail.members.count { !it.bot }, editable = false, rename = {},
            chooseSource = {}, change = {}, grid = grid, threePerRow = true)
    }
}
