package org.asyncttwiz.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.protocol.*
import org.asyncttwiz.storage.DraftableSet
import org.asyncttwiz.appui.AppPlatform

/** What the setup form shows of a set pod's pack grid (DRF-177): each pack's set read row by row (normalized), the card
 * records' sets for names and symbols, [choose] (null: read-only) to pick a set for some of its packs (DRF-178), whether
 * the form shows mixed packs ([mixing]: the grid) or one set, and [toggle] (null: can't be switched now) between them.
 * In chaos (DRF-344) [packs] is the pool, and [toggleChaos] switches it. A pack without a set yet is "" (DRF-198). */
class PodPackGridUi(val packs: List<String>, val set: (String) -> DraftableSet?, val choose: ((PodPackTarget) -> Unit)?,
    val mixing: Boolean = PodPackGrid.mixed(packs), val toggle: (() -> Unit)? = null, val toggleChaos: (() -> Unit)? = null) {
    /** The chaos pool's sets. */
    val pool: List<String> get() = packs.filter { it.isNotEmpty() }
}

/**
 * DRF-177: the creator's toggle beside the source button, between one set for every pack and mixed packs (the pack grid).
 * Always shown (the always-show rule for actions), greyed where packs can't be mixed (a cube, Rotisserie); holding it says
 * what it does, or why it is greyed. Before a set is chosen the grid opens with empty cells (DRF-198).
 */
@Composable
fun PodPackMixToggle(settings: DraftSettings, source: PodSource?, grid: PodPackGridUi?) {
    val why = podSetsOnly(settings, source, "Only sets can be mixed, not a cube")
    val mixing = why == null && grid?.mixing == true && !settings.chaos
    PodSetsToggle("Mix sets", "pack-grid", mixing, why ?: if (mixing) "One set for every pack" else "Mix sets: choose each pack's set",
        grid?.toggle.takeIf { why == null }, Modifier.testTag("mix-sets"))
}

/** DRF-344: the creator's Chaos toggle beside Mix sets: the pod's sets are a pool, and the start gives every pack a random set of it. */
@Composable
fun PodChaosToggle(settings: DraftSettings, source: PodSource?, grid: PodPackGridUi?) {
    val why = podSetsOnly(settings, source, "Only sets can be drafted as chaos, not a cube")
    val chaos = why == null && settings.chaos
    PodSetsToggle("Chaos", "chaos", chaos, why ?: if (chaos) "One set for every pack" else "Chaos: every pack gets a random set from the sets you pick",
        grid?.toggleChaos.takeIf { why == null }, Modifier.testTag("chaos"))
}

/** DRF-198: why the pod can't take several sets ([cube] for a cube), null when it can. */
private fun podSetsOnly(settings: DraftSettings, source: PodSource?, cube: String): String? = when {
    source?.kind == PodSourceKind.CUBE && source.cubeName.isNotBlank() -> cube
    PodPackGrid.rows(settings) == null -> "${podModeName(settings.mode)} takes one set"
    else -> null
}

@Composable
private fun PodSetsToggle(name: String, icon: String, checked: Boolean, tip: String, toggle: (() -> Unit)?, modifier: Modifier) {
    HoldTip(tip) {
        OutlinedIconToggleButton(checked, { toggle?.invoke() }, modifier.size(48.dp), enabled = toggle != null,
            shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, if (checked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = if (toggle != null) 1f else .4f)),
            colors = IconButtonDefaults.outlinedIconToggleButtonColors(checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.primary)) {
            EntryIcon(name, icon)
        }
    }
}

/** DRF-344: a chaos pod's pool under its source, each set a chip as in the pack grid, read-only: the source button changes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PodChaosPool(grid: PodPackGridUi) {
    if (grid.pool.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().testTag("chaos-pool"), horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        grid.pool.forEach { code -> PodPackCell(code, grid.set(code), Modifier.width(48.dp).testTag("chaos-set-$code"), null, grid.set(code)?.name ?: code) }
    }
}

/** DRF-177, DRF-178: the pod's pack grid, shown while the form shows mixed packs. Modes without a grid (Rotisserie) show nothing. */
@Composable
fun PodPackGridSection(settings: DraftSettings, grid: PodPackGridUi) {
    val rows = PodPackGrid.rows(settings) ?: return
    PodPackGridView(settings, rows, PodPackGrid.cells(grid.packs, settings), grid)
}

/**
 * The pack grid (DRF-177, DRF-178): a column label row ("Pack 1", "Pack 2"…), then one row per round under its label
 * ("Round 1"…; "All packs" for a grid of one row), each cell a set chip with the set's symbol (DRF-176) over its code.
 * Tapping a cell, a row label or a column label chooses a set for those packs. Scrolls sideways when wide.
 */
@Composable
private fun PodPackGridView(settings: DraftSettings, rows: List<Int>, cells: List<String>, grid: PodPackGridUi) {
    val labelWidth = 64.dp
    val cellWidth = 48.dp
    val columns = rows.max()
    Column(Modifier.fillMaxWidth().testTag("pack-grid").horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(labelWidth))
            repeat(columns) { column ->
                PodPackLabel(podPackColumnLabel(column), Modifier.width(cellWidth).testTag("pack-column-$column"),
                    grid.choose?.let { choose -> { choose(PodPackTarget.Column(column)) } })
            }
        }
        var index = 0
        rows.forEachIndexed { row, length ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                PodPackLabel(podPackRowLabel(settings, row), Modifier.width(labelWidth).testTag("pack-row-$row"),
                    grid.choose?.let { choose -> { choose(PodPackTarget.Row(row)) } })
                repeat(length) { column ->
                    val cell = index++
                    val code = cells[cell]
                    PodPackCell(code, grid.set(code), Modifier.width(cellWidth).testTag("pack-cell-$cell"),
                        grid.choose?.let { choose -> { choose(PodPackTarget.Cell(cell, row, column)) } },
                        "${PodPackTarget.Cell(cell, row, column).label(settings)}: ${grid.set(code)?.name ?: code.ifEmpty { "no set" }}")
                }
            }
        }
    }
}

/** A row or column label; tapping it (when [onClick]) chooses a set for every pack it names. */
@Composable
private fun PodPackLabel(text: String, modifier: Modifier, onClick: (() -> Unit)?) {
    if (onClick == null) Text(text, modifier, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    else TextButton(onClick, modifier, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** A cell: its set's symbol over its code, or the code alone when the font has no symbol for it (DRF-176); a + without a
 * set yet (DRF-198). */
@Composable
private fun PodPackCell(code: String, set: DraftableSet?, modifier: Modifier, onClick: (() -> Unit)?, description: String) {
    Surface(onClick = onClick ?: {}, enabled = onClick != null, modifier = modifier.height(52.dp).semantics { contentDescription = description },
        shape = MaterialTheme.shapes.small, border = BorderStroke(1.dp, ScreenBorder), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            if (code.isEmpty()) { EntryIcon(null, "add"); return@Column }
            val keyrune = set?.keyrune.orEmpty()
            val glyph = keyrune.isNotEmpty() && Keyrune.glyph(AppPlatform.current, keyrune) != null
            if (glyph) {
                SetSymbol(keyrune, code, size = 22.sp)
                Text(code, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            } else Text(code, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
