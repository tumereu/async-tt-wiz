package org.asyncttwiz.android

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import org.asyncttwiz.appui.AppPlatform
import kotlin.math.hypot
import kotlin.math.roundToInt

/** SYS-212 (owner, 2026-12-24): "Pan to show choices", a trial: the table pans by itself to the cards the open choice lets you pick; off by
 * default, saved on the device. */
class PanToChoicesPreferences(platform: AppPlatform) {
    private val preferences = platform.preferences("table-display")
    var enabled: Boolean
        get() = preferences.getBoolean(KEY, false)
        set(value) {
            AppLog.info("settings", "Pan to show choices ${if (value) "on" else "off"}")
            preferences.edit().putBoolean(KEY, value).apply()
        }
    fun observe(onChange: () -> Unit): () -> Unit = preferences.observe { changed -> if (changed == null || changed == KEY) onChange() }
    private companion object { const val KEY = "pan-to-choices" }
}

@Composable
fun rememberPanToChoices(): Pair<State<Boolean>, PanToChoicesPreferences> {
    val platform = AppPlatform.current
    val preferences = remember(platform) { PanToChoicesPreferences(platform) }
    val state = remember(preferences) { mutableStateOf(preferences.enabled) }
    DisposableEffect(preferences) {
        val stop = preferences.observe { state.value = preferences.enabled }
        state.value = preferences.enabled
        onDispose { stop() }
    }
    return state to preferences
}

/** SYS-212: the Settings switch, in the Table section. */
@Composable
fun PanToChoicesSetting() {
    val (state, preferences) = rememberPanToChoices()
    val enabled = state.value
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pan-to-choices-setting")
        .toggleable(enabled, role = Role.Switch, onValueChange = { preferences.enabled = it }),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsLabel("Pan to show choices", "When you choose or pay, the table pans to the cards you can pick, then back",
            Modifier.weight(1f).padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
        Switch(checked = enabled, onCheckedChange = null)
    }
}

/** SYS-212: a pan the table makes by itself, to the camera [to]. */
sealed interface TablePan {
    val to: TableCamera
    /** To where more of the cards to pick are in view. */
    data class Show(override val to: TableCamera) : TablePan
    /** Back to where the player had the table before its first pan to them. */
    data class Back(override val to: TableCamera) : TablePan
}

/**
 * SYS-212 (owner, 2026-12-24): what the table remembers of the open choice to pan by itself: the cards it has looked for, where the player
 * had the table before the first pan, and whether they have moved it themselves since (then it pans no more for this choice, and
 * not back). A choice following another at once keeps where to go back to; one after the player's own move starts afresh.
 */
class ChoicePan {
    private var choice: String? = null
    private var looked: Set<String> = emptySet()
    /** Where the table goes back to once the choice closes; null before its first pan. */
    private var home: TableCamera? = null
    private var own = false

    /** The pan to make now that [choice] is open (null: none) with [picks] to pick, the table at [camera] (or on its way there);
     * [showing] works out the camera that brings hidden ones into view (null: nothing to bring), asked only when it may pan. */
    fun step(choice: String?, picks: Set<String>, camera: TableCamera, showing: () -> TableCamera?): TablePan? {
        if (choice == null) {
            val back = home
            forget()
            return back?.takeIf { it != camera }?.let { TablePan.Back(it) }
        }
        if (choice != this.choice) { this.choice = choice; looked = emptySet(); own = false }
        if (own || picks == looked) return null
        looked = picks
        val to = showing()?.takeIf { it != camera } ?: return null
        if (home == null) home = camera
        return TablePan.Show(to)
    }

    /** The player moved the table (told for each step of a pan). */
    fun moved() {
        if (choice != null && !own) AppLog.info("table", "Pan to show choices: you moved the table yourself during $choice: no more pans for it" +
            if (home != null) ", none back" else "")
        own = choice != null
        home = null
    }

    /** Nothing is remembered (the choice closed, or the setting is off). */
    fun forget() { choice = null; looked = emptySet(); home = null; own = false }
}

/**
 * TBL-250, SYS-212 (owner, 2026-12-24): the open choice's cards out of the battlefields' view: the glow at the window's borders toward them
 * ([HiddenChoicesGlow]), and with "Pan to show choices" on the table's own pans to them and back. Laid over the table, under its
 * panels. [flying]: cards are moving on the table now, which its own pan waits for.
 */
@Composable
fun ChoicesInView(toolkit: TableToolkitController, play: TableBoard, sceneNow: State<LaidScene>, panels: DockedPanels,
    coordinator: TableGestureCoordinator, reviewing: Boolean, landscape: Boolean, moveSpeed: Float, flying: () -> Boolean) {
    val choice = if (reviewing) null else toolkit.openChoice(play)
    val picks = if (reviewing) emptySet() else toolkit.choicePicks(play)
    val laidNow = rememberUpdatedState(sceneNow)
    // WEB-080, WEB-144: not under a centred overlay, whose dimming takes the clicks: that draws its own over it ([DesktopPrompt])
    HiddenChoicesGlow(picks, { laidNow.value.value.scene }, { panels.covering }, shows = { !panels.blocking })
    val on = rememberPanToChoices().first.value
    val pan = toolkit.choicePan
    SideEffect { coordinator.onNavigate = pan::moved }
    val now by rememberUpdatedState(sceneNow)
    val speed by rememberUpdatedState(moveSpeed)
    val wide by rememberUpdatedState(landscape)
    val moving by rememberUpdatedState(flying)
    var glides by remember(coordinator) { mutableIntStateOf(0) }
    LaunchedEffect(coordinator) {
        // The table's own pan has its own frames: the gestures' clock starts again with every pointer move
        try {
            snapshotFlow { glides }.collectLatest { while (coordinator.gliding) withFrameNanos { coordinator.glide(it / 1_000_000, moving()) } }
        } finally { coordinator.finishGlide() }
    }
    // A panel is open that lets the table be touched (WEB-019: not a centred overlay that shows)
    val open by remember(panels) { derivedStateOf { panels.open.any { !it.blocks } } }
    LaunchedEffect(coordinator, on, reviewing, choice, picks, open) {
        if (!on) { pan.forget(); return@LaunchedEffect }
        if (reviewing || choice != null && !open) return@LaunchedEffect
        // Its panel measured and standing still; a choice that follows at once is seen as one with the last
        panels.settle()
        val scene = now.value.scene
        // Where the table is, or is on its way to
        val from = coordinator.heading?.takeIf { it.zoom == scene.camera.zoom } ?: scene.camera
        val next = pan.step(choice, picks, coordinator.headingEnd ?: toolkit.layoutState.value.camera) {
            showingCamera(scene, panels, picks, from, choice.orEmpty()) } ?: return@LaunchedEffect
        val to = if (next is TablePan.Back) scene.shownCamera(next.to, wide) else next.to
        val shown = scene.camera
        val distance = hypot(to.x - shown.x, to.y - shown.y) * shown.zoom
        val millis = cardMoveDurationMillis(distance, speed)
        AppLog.info("table", (if (next is TablePan.Back) "Pan to show choices: the choice closed, the table pans back to where you had it: "
            else "Pan to show choices: the table pans for $choice: ") + "${distance.roundToInt()} dp over $millis ms, from ${cameraSaid(shown)} to ${cameraSaid(to)}")
        coordinator.glideTo(shown, to, end = next.to, millis)
        glides++
    }
}

/** SYS-212: the camera that brings the cards of [picks] out of view into it ([ChoiceWindow.cameraShowing]) with the table at [from]; null:
 * none can be, or none is out of view. Logged either way, with what decided it. */
private fun showingCamera(scene: TableScene, panels: DockedPanels, picks: Set<String>, from: TableCamera, choice: String): TableCamera? {
    val world = scene.world ?: return null
    val window = ChoiceWindow.of(scene, panels.covering) ?: return null
    // As the table will lie once a pan still under way is there
    val choices = scene.choicePlaces(picks).map { it.shownAt(from, scene.camera) }
    if (choices.isEmpty()) return null
    val hidden = window.hidden(choices)
    val to = window.cameraShowing(choices, world.withBottomInset(panels.height), from)
    AppLog.info("table", "Pan to show choices: $choice has ${choices.size} cards to pick on the battlefields, out of view: " +
        "${sidesSaid(hidden)} (window ${boundsSaid(window.bounds)}, panel ${window.panel?.let { boundsSaid(it) } ?: "none over it"})" + when {
            hidden.isEmpty() -> ""
            to == null -> ": no pan can show more of them"
            else -> ": after the pan ${sidesSaid(window.hidden(choices.map { it.shownAt(to, from) }))}"
        })
    return to
}

/** These places, where the camera [from] has them, as the camera [to] of the same zoom has them. */
private fun ChoicePlaces.shownAt(to: TableCamera, from: TableCamera) = moved((from.x - to.x) * from.zoom, (from.y - to.y) * from.zoom)
private fun sidesSaid(sides: Map<WindowSide, List<TableBounds>>) =
    if (sides.isEmpty()) "none" else sides.entries.joinToString { "${it.value.size} ${it.key.where}" }
private fun boundsSaid(b: TableBounds) = "${b.x.roundToInt()},${b.y.roundToInt()} ${b.width.roundToInt()}x${b.height.roundToInt()}"

/** The camera this scene shows for the layout's [camera]: one never touched opens on the whole table in landscape (TBL-121). */
private fun TableScene.shownCamera(camera: TableCamera, landscape: Boolean): TableCamera = when {
    world == null -> camera
    landscape && camera == TableCamera() -> world.landscapeHome()
    else -> world.normalize(camera)
}

private fun cameraSaid(c: TableCamera) = "${c.x.roundToInt()},${c.y.roundToInt()} at ${(c.zoom * 100).roundToInt()} %"

/** SYS-212: waits until the open panels have stood still for a couple of frames (one just opened is measured first), half a second at most. */
private suspend fun DockedPanels.settle() {
    var before: List<DockedPanels.Place>? = null
    var still = 0
    var frames = 0
    while (still < 2 && frames++ < 30) {
        withFrameNanos { }
        if (open == before) still++ else { still = 0; before = open }
    }
}
