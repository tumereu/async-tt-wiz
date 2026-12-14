package org.asyncttwiz.android

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.Job
import org.asyncttwiz.storage.ArtworkReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.asyncttwiz.protocol.*
import kotlin.math.abs
import kotlin.math.roundToInt
import org.asyncttwiz.appui.passThroughPopupProperties

private val PodBuildSidePadding = 48.dp
/** Vertical gap between whole cards in one column. */
val PodBuildCardGap = 1.dp
val PodBuildBlue = Color(0xFF1F5FAF)
private const val PodBuildSettleMillis = 250

/** Section colours, shared by the headers, buttons and review: Main green, Side blue, Maybe amber (SYS-054, the card list
 * sections' colours). */
fun PodDeckCategory.podBuildColor(): Color = when (this) {
    PodDeckCategory.MAIN -> PodPickGreen
    PodDeckCategory.SIDE -> PodBuildBlue
    PodDeckCategory.MAYBE -> SectionMaybeAmber
}

/** Translucent tints (the swipe copy) use Maybe's brighter yellow, as the card list sections do. */
fun PodDeckCategory.podBuildFill(): Color = if (this == PodDeckCategory.MAYBE) SectionMaybeYellow else podBuildColor()

/** Where a horizontal drag of [dragX] px would move a card of [category]; null before any movement. */
fun podBuildSwipeTarget(category: PodDeckCategory, dragX: Float): PodDeckCategory? = when {
    dragX > 0f -> PodDeckRules.swipe(category, PodDeckSwipe.RIGHT)
    dragX < 0f -> PodDeckRules.swipe(category, PodDeckSwipe.LEFT)
    else -> null
}

private data class PodBuildLeaving(val sequence: Int, val tile: PodBuildTile, val bounds: Rect)

private class PodBuildAnchor { var coordinates: LayoutCoordinates? = null }

@Composable
fun PodBuildView(
    build: PodDeckBuild,
    copies: Map<String, DraftCopy>,
    definitions: Map<String, CardDefinition>,
    sideboardLimit: Int?,
    editable: Boolean,
    canSubmit: Boolean,
    onMove: (copyId: String, category: PodDeckCategory) -> Unit,
    onAdjustBasic: (index: Int, delta: Int) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    deckName: String = "Deck",
    onRename: (String) -> Unit = {},
    submitted: Boolean = !editable,
    columnPreference: PodBuildColumns = rememberPodBuildColumns(),
    sideBySide: PodBuildColumns = rememberPodBuildSideBySide(),
    canUndo: Boolean = false,
    /** Reverts the latest Build change; returns the moved copy and where it went back to. */
    onUndo: () -> Pair<String, PodDeckCategory>? = { null },
    /** The review feed's Undo moving a copy back, which also drops that move from [onUndo]'s history. */
    onRevert: (copyId: String, category: PodDeckCategory) -> Unit = onMove,
    onAdjustSideBasic: (index: Int, delta: Int) -> Unit = { _, _ -> },
    /** The definition chosen as the deck's cover, if any (DRF-166). */
    deckCover: String? = null,
    onCover: (String) -> Unit = {},
    /** Build's filter (DRF-254) and the pod's filters it reads rarities through (DRF-252). */
    filter: PodCardFilterState = remember { PodCardFilterState() },
    filters: PodCardFilters = remember { PodCardFilters() },
    /** DRF-119: why your own draft isn't done yet; Submit stays locked and says so. Null once it is (or once submitted). */
    draftWait: PodDraftWait? = null,
) {
    val columns = columnPreference.count
    val desktop = desktopLayout()
    val submitEnabled = podBuildSubmitEnabled(build, copies, sideboardLimit, editable, canSubmit)
    // DRF-119 (MT74XQ): every change of Submit's state, and why it is locked, goes to the app log
    val submitState = podBuildSubmitState(build, copies, sideboardLimit, editable, canSubmit, submitted, draftWait)
    LaunchedEffect(submitState) { AppLog.info("pod", "Build: Submit $submitState") }
    var confirmSubmit by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var choosingCover by remember { mutableStateOf(false) }
    val coverChoices = remember(build, copies) { PodDeckRules.coverChoices(build) { copies[it]?.definition } }
    val cover = podBuildCover(coverChoices, deckCover)
    // One card popup at a time: a menu or the hold preview, whichever came last.
    val menus = remember { PodCardMenuOwner() }
    var inspected by remember { mutableStateOf<Pair<String, InspectedCard>?>(null) }
    val previewScroll = rememberScrollState()
    val previewScreen = holdPreviewScreenHeight()
    var feedback by remember { mutableStateOf<PodBuildFeedback?>(null) }
    var feedbackId by remember { mutableIntStateOf(0) }
    LaunchedEffect(feedback) { feedback?.let { delay(it.millis); feedback = null } }
    // A confirmed move fades the card out where it was, fades it in where it lands and slides the rest.
    var leaving by remember { mutableStateOf<PodBuildLeaving?>(null) }
    var arriving by remember { mutableStateOf(emptySet<String>()) }
    var sliding by remember { mutableStateOf(false) }
    var settle by remember { mutableIntStateOf(0) }
    LaunchedEffect(settle) {
        if (settle > 0) { delay(PodBuildSettleMillis + 150L); sliding = false; arriving = emptySet() }
    }
    val origin = remember { PodBuildAnchor() }
    // WEB-063 (desktop layout): the card under the pointer ("<section>/<digest>"), drawn in front of its column
    var front by remember { mutableStateOf<String?>(null) }
    val move: (String, PodDeckCategory) -> Unit = { id, destination ->
        if (editable) {
            feedback = PodBuildFeedback(++feedbackId, "→ ${destination.podBuildLabel()}")
            arriving = setOf(id)
            sliding = true
            settle++
            onMove(id, destination)
        }
    }
    var feed by remember { mutableStateOf<PodBuildFeed?>(null) }
    // DRF-254: the columns show (and the review goes through) only the cards matching the filter
    val shownFilter = filter.filter
    val printings = filters.printings
    val shownColumns: (PodDeckCategory) -> List<List<PodBuildTile>> = { category ->
        podBuildFiltered(podBuildColumns(build, category, copies, definitions, columns), shownFilter, printings)
    }
    val openFeed: (PodDeckCategory, Int?) -> Unit = { category, column ->
        // A section the filter shows none of has nothing to review
        val shown = shownColumns(category)
        if (editable && shown.any { it.isNotEmpty() }) feed = podBuildFeed(category, shown,
            PodDeckColumns.buckets(columns).map { it.label }, column)
    }
    Box(modifier.onGloballyPositioned { origin.coordinates = it }) {
      Column(Modifier.fillMaxSize()) {
       Box(Modifier.weight(1f).fillMaxWidth()) {
        // Nothing sticks: the name, headers and columns all scroll away together; the end scrolls clear of the filter button.
        LazyColumn(Modifier.fillMaxSize().testTag("pod-build"), contentPadding = PaddingValues(bottom = PodFilterButtonRoom)) {
            item("name") {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = PodBuildSidePadding),
                    verticalAlignment = Alignment.CenterVertically) {
                    // DRF-166: the cover beside the name; a tap chooses it from the Main and Side cards
                    PodBuildCoverThumbnail(cover?.let(definitions::get), Modifier.testTag("pod-build-cover")
                        .clickable(enabled = coverChoices.isNotEmpty(), onClickLabel = "Choose deck cover") { choosingCover = true }
                        .semantics { contentDescription = "Choose deck cover" })
                    Text(deckName, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    HoldTip("Name deck") { IconButton({ naming = true }) { EntryIcon("Name deck", "edit") } }
                }
            }
            for (category in PodDeckCategory.entries) {
                val count = podBuildCount(build, category)
                val buckets = shownColumns(category)
                val sectionColor = category.podBuildColor()
                // DRF-107: every section has a review, Maybe too; WEB-045: none on the desktop layout (§5)
                val feedable = editable && !desktop
                item(key = "header-$category") {
                    Surface(color = sectionColor.copy(alpha = .16f).compositeOver(MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().then(if (sliding) Modifier.animateItem(fadeInSpec = null,
                            fadeOutSpec = null, placementSpec = tween(PodBuildSettleMillis)) else Modifier)) {
                        val reviewable = feedable && count > 0
                        Row(Modifier.fillMaxWidth().padding(horizontal = PodBuildSidePadding).heightIn(min = 40.dp)
                            .then(if (reviewable) Modifier.testTag("pod-build-feed-header-$category")
                                .clickable(onClickLabel = "Review one by one") { openFeed(category, null) } else Modifier),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(when (category) { PodDeckCategory.MAIN -> podBuildMainTitle(build, copies, definitions); PodDeckCategory.SIDE -> podBuildSideTitle(build, copies, definitions, sideboardLimit)
                                else -> "${category.podBuildLabel()} $count" },
                                Modifier.padding(vertical = 8.dp), color = sectionColor,
                                style = MaterialTheme.typography.titleSmall)
                            podBuildHeaderWarning(category, build, copies, sideboardLimit)?.let { why ->
                                HoldWarningIcon(why, Modifier.padding(start = 4.dp).testTag("pod-build-warning-$category"),
                                    onTap = if (reviewable) ({ openFeed(category, null) }) else null)
                            }
                            Spacer(Modifier.weight(1f))
                            if (reviewable) Text("Review ›", color = sectionColor.copy(alpha = .8f),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (category == PodDeckCategory.MAIN) item("basics") { PodBuildBasics(build.basics, podBuildBasicsLine(build, category, copies, definitions), editable, onAdjustBasic) }
                if (category == PodDeckCategory.SIDE) item("side-basics") { PodBuildBasics(build.sideBasics, podBuildBasicsLine(build, category, copies, definitions), editable, onAdjustSideBasic, side = true) }
                item("columns-$category") {
                    BoxWithConstraints(Modifier.fillMaxWidth().then(if (sliding) Modifier.animateItem(fadeInSpec = null,
                        fadeOutSpec = null, placementSpec = tween(PodBuildSettleMillis)) else Modifier)
                        .padding(horizontal = PodBuildSidePadding, vertical = 12.dp)) {
                        val width by animateDpAsState((maxWidth - (columns - 1).dp * 2) / columns, label = "column-width")
                        val tint = MaterialTheme.colorScheme.primary.copy(alpha = .045f)
                        Row(Modifier.fillMaxWidth().animateContentSize().drawBehind {
                            repeat(columns) { index -> drawRect(tint, Offset(index * (width.toPx() + 2.dp.toPx()), 0f), Size(width.toPx(), size.height)) }
                        }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            buckets.forEachIndexed { index, bucket ->
                                Column(Modifier.width(width).testTag("pod-build-column-$category-$index"),
                                    verticalArrangement = Arrangement.spacedBy(PodBuildCardGap)) {
                                    val label = PodDeckColumns.buckets(columns)[index].label
                                    val reviewable = feedable && bucket.isNotEmpty()
                                    // Tappable labels read in the section colour on a faint chip; touch expands to 48dp.
                                    // The copy count sits on its own line under the label.
                                    Column(Modifier.fillMaxWidth().then(if (reviewable) Modifier
                                        .testTag("pod-build-feed-label-$category-$index")
                                        .clip(RoundedCornerShape(4.dp)).background(sectionColor.copy(alpha = .1f))
                                        .clickable(onClickLabel = "Review ${podBuildFeedColumnLabel(label)} one by one") {
                                            openFeed(category, index)
                                        } else Modifier).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        val color = if (reviewable) sectionColor else Color.Unspecified
                                        Text(label, fontSize = 11.sp, color = color, textAlign = TextAlign.Center)
                                        Text("${bucket.sumOf { it.copyIds.size }}", Modifier.testTag("pod-build-column-count-$category-$index"),
                                            fontSize = 10.sp, lineHeight = 12.sp, textAlign = TextAlign.Center,
                                            color = if (reviewable) sectionColor.copy(alpha = .8f) else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    // WEB-063 (owner playtest 2026-11-16): on the desktop layout a column's cards overlap, only
                                    // their name strips showing, and the one under the pointer comes to the front, whole
                                    // (drawn again over the column, not raised: the cards under it keep the pointer on their
                                    // strips, as only the drawing moves to the front)
                                    val drawn = remember { PodBuildFrontDrawing() }
                                    PodBuildGrid(sideBySide.count, overlap = desktop, overlay = { drawn.draw(this, front) }) {
                                        val lastRow = (bucket.size - 1) / sideBySide.count
                                        // Keyed by card, not copy, so a stack that loses one copy stays in place.
                                        bucket.forEachIndexed { index, tile -> key(tile.digest) {
                                            val tileKey = tile.copyIds.first()
                                            val frontKey = "$category/${tile.digest}"
                                            val layer = if (desktop) rememberGraphicsLayer() else null
                                            val place = remember { PodBuildPlace() }
                                            if (layer != null && front == frontKey) SideEffect { drawn.show(frontKey, layer, place) }
                                            Box(Modifier.podBuildSlide(sliding).onPlaced { place.at = it.positionInParent() }
                                                .then(if (layer == null) Modifier else Modifier.drawWithContent {
                                                    layer.record { this@drawWithContent.drawContent() }
                                                    if (front != frontKey) drawLayer(layer)
                                                })) {
                                                PodBuildCard(tile, category, editable, move,
                                                    covered = desktop && index / sideBySide.count < lastRow,
                                                    onHover = { over ->
                                                        if (over) front = frontKey else if (front == frontKey) front = null
                                                    }, onInspect = { open ->
                                                    val card = tile.definition?.takeIf { it.faces.isNotEmpty() }
                                                        ?.let { InspectedCard.retained(it) }
                                                    if (open && card != null) {
                                                        menus.open = null
                                                        previewScroll.dispatchRawDelta(-previewScroll.value.toFloat())
                                                        inspected = tileKey to card
                                                    } else if (!open && inspected?.first == tileKey) inspected = null
                                                }, onInspectScroll = { previewScroll.holdPreviewScroll(it, previewScreen) }, menus = menus,
                                                    fadeIn = tile.copyIds.any { it in arriving },
                                                    onLeave = { bounds ->
                                                        val offset = origin.coordinates?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                                                        leaving = PodBuildLeaving((leaving?.sequence ?: 0) + 1, tile, bounds.translate(-offset))
                                                    })
                                            }
                                        } }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        PodCardFilterButton(filter, filters, remember(copies, definitions) { copies.values.mapNotNull { definitions[it.definition] } },
            "pod-build-filter", Modifier.align(Alignment.BottomEnd).padding(PodFilterButtonInset))
       }
        // DRF-119: while your own draft isn't done, a line over the bar says when Submit opens
        if (!submitted && draftWait != null) Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Text(podSubmitWaitText(draftWait), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("pod-build-submit-wait"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        // DRF-106: the bar spans the full width (not inset like the columns), Undo at its left edge.
        Surface(Modifier.fillMaxWidth().height(48.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            if (submitted) Box(contentAlignment = Alignment.Center) { Text("✓ Submitted", style = MaterialTheme.typography.labelLarge) }
            else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                HoldTip("Undo last change") { IconButton({
                    onUndo()?.let { (id, destination) ->
                        feedback = PodBuildFeedback(++feedbackId, "→ ${destination.podBuildLabel()}")
                        arriving = setOf(id)
                    }
                    sliding = true
                    settle++
                }, Modifier.size(48.dp).testTag("pod-build-undo").semantics { contentDescription = "Undo last change" },
                    enabled = editable && canUndo) { TableChromeIcon("undo") } }
                Button({ confirmSubmit = true }, Modifier.weight(1f).fillMaxHeight(), enabled = submitEnabled,
                    shape = MaterialTheme.shapes.extraSmall) { ButtonLabel("send", "Submit deck (${podBuildCount(build, PodDeckCategory.MAIN) + build.basics.total})") }
            }
        }
      }
        leaving?.let { gone -> key(gone.sequence) {
            PodBuildLeavingCard(gone) { if (leaving?.sequence == gone.sequence) leaving = null }
        } }
        feedback?.let { shown ->
            Surface(Modifier.align(Alignment.TopCenter).padding(top = 8.dp), color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small, shadowElevation = 4.dp) {
                Text(shown.text, Modifier.padding(12.dp))
            }
        }
    }
    if (confirmSubmit && submitEnabled) ScreenDialog({ confirmSubmit = false }, title = "Submit deck?", actions = {
        DialogCancelButton("Cancel", { confirmSubmit = false })
        DialogMainButton("Submit", { confirmSubmit = false; onSubmit() }, icon = "send")
    })
    if (naming) PodDeckNameDialog(deckName, { onRename(it); naming = false }) { naming = false }
    if (choosingCover) PodDeckCoverDialog(coverChoices, definitions, cover, "pod-build-cover", { onCover(it); choosingCover = false }) {
        choosingCover = false
    }
    LaunchedEffect(submitEnabled) { if (!submitEnabled) confirmSubmit = false }
    feed?.let { current ->
        PodBuildFeedDialog(current, podBuildCount(build, PodDeckCategory.MAIN) + build.basics.total, editable,
            onChange = { feed = it }, onMove = { id, category -> if (editable) onMove(id, category) },
            onRevert = { id, category -> if (editable) onRevert(id, category) }, onClose = { feed = null },
            // Reaching the end closes the review; its summary lingers on the Build screen (Build undo still reverts).
            onFinish = { done -> feed = null; feedback = PodBuildFeedback(++feedbackId, done.summary, 2000) })
    }
    inspected?.second?.let { PodCardArtPreview(it, it.definition.shownName, previewScroll) }
}

/** The pod deck's name dialog (DRF-105), from Build or a pod game's Prepare deck: [current] to start from, [onSave] with
 * the trimmed name. */
@Composable
internal fun PodDeckNameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val name = rememberDialogField(current)
    val save = { onSave(name.text.trim()) }
    ScreenDialog(onDismiss, title = "Deck name", actions = {
        DialogCancelButton("Cancel", onDismiss)
        DialogMainButton("Save name", save, enabled = name.text.isNotBlank(), icon = "rename")
    }) {
        OutlinedTextField(name.value, { name.value = it.copy(text = it.text.take(120)) }, Modifier.fillMaxWidth().dialogField(name),
            singleLine = true, label = { Text("Name") }, keyboardOptions = imeOptions(ImeAction.Done),
            keyboardActions = submitKeyboardActions(name.text.isNotBlank(), submit = save))
    }
}

/** The pod deck's cover chooser (DRF-166), from Build or a pod game's Prepare deck: [choices] (digests) listed
 * alphabetically, [cover] marked; tagged [tag]-dialog and [tag]-<digest>. */
@Composable
internal fun PodDeckCoverDialog(choices: List<String>, definitions: Map<String, CardDefinition>, cover: String?, tag: String,
    onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    ScreenDialog(onDismiss, Modifier.testTag("$tag-dialog"), title = "Choose cover",
        actions = { DialogCancelButton("Cancel", onDismiss) }) {
        // LOB-058, DRF-166 (owner playtest 2026-11-09): listed alphabetically
        choices.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { definitions[it]?.name.orEmpty() }).forEach { digest ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("$tag-$digest")
                .clickable { onChoose(digest) }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val card = definitions[digest]
                PodBuildCoverThumbnail(card)
                Text(card?.name ?: "Card", Modifier.weight(1f))
                if (digest == cover) EntryIcon("Selected cover", "ready")
            }
        }
    }
}

/** A deck cover's picture in the Build's name row and its chooser (DRF-166), as a saved deck's header draws it. */
@Composable
internal fun PodBuildCoverThumbnail(card: CardDefinition?, modifier: Modifier = Modifier) {
    val face = card?.faces?.firstOrNull()
    // A 48 dp touch target with the picture at its start, in line with the Build's other content (DRF-097)
    Box(modifier.size(48.dp), contentAlignment = Alignment.CenterStart) {
        DeckThumbnail(face?.let { ArtworkReference(it.scryfallId, 0, "small", it.imageUri) }, card?.name ?: "No deck cover", 32.dp, 44.dp)
    }
}

/** WEB-063: the share of a card's height that shows of a covered card in the desktop layout's overlapping columns: its name
 * strip (the title row). */
const val PodBuildStripFraction = .11f

/** WEB-063: where a Build card lies in its column's grid. */
@Stable
private class PodBuildPlace { var at by mutableStateOf(Offset.Zero) }

/**
 * WEB-063: the card of a column drawn in front of the others: its picture ([layer], recorded as it draws) drawn again over the
 * column at its place. Only the drawing comes forward, so the cards lying over it keep taking the pointer on their strips
 * (a raised card would take it over its whole picture, and its art's surfaces would hide the strips below from the mouse).
 */
@Stable
private class PodBuildFrontDrawing {
    private var key by mutableStateOf<String?>(null)
    private var layer by mutableStateOf<GraphicsLayer?>(null)
    private var place by mutableStateOf<PodBuildPlace?>(null)

    fun show(key: String, layer: GraphicsLayer, place: PodBuildPlace) {
        this.key = key; this.layer = layer; this.place = place
    }

    /** Draws the card [front] names in [scope], if it is this column's. */
    fun draw(scope: DrawScope, front: String?) {
        val shown = layer ?: return
        val at = place?.at ?: return
        if (front == null || front != key) return
        scope.translate(at.x, at.y) { drawLayer(shown) }
    }
}

/** Lays its cards out [perRow] wide, row-major, all of one width with [PodBuildCardGap] between them; with [overlap] (WEB-063,
 * the desktop layout) each row covers the one above it but for that row's name strips ([PodBuildStripFraction]).
 * A single layout parent keeps keyed cards (and their slide animation) when they change rows. */
@Composable
private fun PodBuildGrid(perRow: Int, overlap: Boolean = false, overlay: DrawScope.() -> Unit = {}, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth().drawWithContent { drawContent(); overlay() }) { measurables, constraints ->
        val gap = PodBuildCardGap.roundToPx()
        val width = constraints.maxWidth
        val cardWidth = podBuildCardWidth(width, perRow, gap)
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(cardWidth)) }
        val rows = placeables.chunked(perRow)
        val heights = rows.map { row -> row.maxOf { it.height } }
        // Overlapping, a row's next one starts under its name strip; the last row shows whole
        val strides = heights.map { height -> if (overlap) podBuildStrip(height) else height + gap }
        val tops = strides.runningFold(0) { top, stride -> top + stride }
        val total = if (rows.isEmpty()) 0 else tops[rows.size - 1] + heights.last()
        layout(width, total.coerceAtLeast(0)) {
            placeables.forEachIndexed { index, placeable ->
                val (row, column) = podBuildGridSlot(index, perRow)
                placeable.place(column * (cardWidth + gap), tops[row])
            }
        }
    }
}

/** WEB-063: how much of a covered card [height] px tall shows: its name strip, at least one px. */
fun podBuildStrip(height: Int): Int = (height * PodBuildStripFraction).roundToInt().coerceAtLeast(1)

/** While [enabled], a changed position within the parent slides from the old place instead of jumping. */
private fun Modifier.podBuildSlide(enabled: Boolean): Modifier = composed {
    val scope = rememberCoroutineScope()
    val active by rememberUpdatedState(enabled)
    val offset = remember { Animatable(IntOffset.Zero, IntOffset.VectorConverter) }
    var placed by remember { mutableStateOf<IntOffset?>(null) }
    onPlaced { coordinates ->
        val now = coordinates.positionInParent().round()
        val previous = placed
        placed = now
        if (previous != null && previous != now && active) scope.launch {
            offset.snapTo(offset.value + previous - now)
            offset.animateTo(IntOffset.Zero, tween(PodBuildSettleMillis))
        }
    }.offset { offset.value }
}

/** The moved card fading out at its old place; it never takes touches. */
@Composable
private fun PodBuildLeavingCard(leaving: PodBuildLeaving, done: () -> Unit) {
    val alpha = remember { Animatable(1f) }
    val currentDone by rememberUpdatedState(done)
    LaunchedEffect(Unit) { alpha.animateTo(0f, tween(PodBuildSettleMillis)); currentDone() }
    val density = LocalDensity.current
    val name = leaving.tile.definition?.shownName ?: "Card details unavailable"
    val reference = remember(leaving.tile) { podTileArtwork(leaving.tile.definition) }
    Box(Modifier.offset { leaving.bounds.topLeft.round() }
        .size(with(density) { leaving.bounds.width.toDp() }, with(density) { leaving.bounds.height.toDp() })
        .graphicsLayer { this.alpha = alpha.value }.testTag("pod-build-leaving-${leaving.tile.copyIds.first()}")
        .clearAndSetSemantics {}) {
        CardArtwork(reference, name, leaving.bounds.width.roundToInt().coerceAtLeast(1),
            leaving.bounds.height.roundToInt().coerceAtLeast(1), Modifier.fillMaxSize(),
            placeholder = { PodCardPlaceholder(name) }, previewReference = reference)
    }
}

@Composable
private fun PodBuildBasics(basics: PodDeckBasics, countLine: String, editable: Boolean, onAdjust: (Int, Int) -> Unit, side: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = PodBuildSidePadding, vertical = 4.dp)) {
        Surface(onClick = { open = true }, enabled = editable, shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()
                .height(48.dp).testTag(if (side) "pod-build-side-basics" else "pod-build-basics")
                .semantics { contentDescription = if (side) "Edit Side basic lands" else "Edit basic lands" }) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                DraftColor.entries.forEachIndexed { index, color ->
                    CardText("{${color.name}} ${basics.podBuildValues()[index]}", Modifier.weight(1f), maxLines = 1)
                }
            }
        }
    }
    if (open && editable) ScreenDialog({ open = false }, title = if (side) "Side basic lands" else "Basic lands",
        actions = {
            Text(countLine, Modifier.weight(1f).testTag("pod-build-basics-count"), style = MaterialTheme.typography.labelLarge)
            DialogMainButton("Done", { open = false })
        }) {
            listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEachIndexed { index, name ->
                val count = basics.podBuildValues()[index]
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CardText("{${DraftColor.entries[index].name}}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    HoldTip("Remove $name") { OutlinedIconButton({ onAdjust(index, -1) }, enabled = count > 0) { Text("−", Modifier.semantics { contentDescription = "Remove $name" }) } }
                    Text("$count", Modifier.width(48.dp), textAlign = TextAlign.Center)
                    HoldTip("Add $name") { OutlinedIconButton({ onAdjust(index, 1) }, enabled = count < Int.MAX_VALUE) { Text("+", Modifier.semantics { contentDescription = "Add $name" }) } }
                }
            }
    }
}

@Composable
fun PodBuildCard(
    tile: PodBuildTile,
    category: PodDeckCategory,
    editable: Boolean,
    onMove: (String, PodDeckCategory) -> Unit,
    onInspect: (Boolean) -> Unit,
    onInspectScroll: (Float) -> Unit = {},
    menus: PodCardMenuOwner = remember { PodCardMenuOwner() },
    fadeIn: Boolean = false,
    onLeave: (Rect) -> Unit = {},
    /** WEB-063 (desktop layout): the card lies under the next one of its column, only its name strip showing, which alone
     * takes the mouse. */
    covered: Boolean = false,
    /** WEB-063 (desktop layout): the mouse came onto the card (true) or left it. */
    onHover: (Boolean) -> Unit = {},
) {
    val key = tile.copyIds.first()
    // The card stays in place; a projection follows the finger and snaps back below the threshold.
    var drag by remember { mutableFloatStateOf(0f) }
    var snapBack by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    // The tap menu stays open on a submitted deck, its moves disabled; holding still inspects.
    LaunchedEffect(editable) { if (!editable) { snapBack?.cancel(); drag = 0f } }
    val appear = remember { Animatable(if (fadeIn) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(PodBuildSettleMillis)) }
    val anchor = remember { PodBuildAnchor() }
    val latestMove by rememberUpdatedState(onMove)
    val latestLeave by rememberUpdatedState(onLeave)
    val latestInspect by rememberUpdatedState(onInspect)
    val latestInspectScroll by rememberUpdatedState(onInspectScroll)
    val latestCopies by rememberUpdatedState(tile.copyIds.size)
    val latestCopyIds by rememberUpdatedState(tile.copyIds)
    val latestHover by rememberUpdatedState(onHover)
    val threshold = with(LocalDensity.current) { 20.dp.toPx() }
    val right = PodDeckRules.swipe(category, PodDeckSwipe.RIGHT)
    val left = PodDeckRules.swipe(category, PodDeckSwipe.LEFT)
    val name = tile.definition?.shownName ?: "Card details unavailable"
    val confirm: (PodDeckCategory) -> Unit = { destination ->
        // Only a card that leaves its place entirely fades out there; a stack just loses one copy.
        if (latestCopies == 1) anchor.coordinates?.takeIf { it.isAttached }?.let {
            latestLeave(Rect(it.positionInRoot(), it.size.toSize()))
        }
        latestMove(key, destination)
    }
    // WEB-045 (owner playtest 2026-11-16): a Shift+click on an edge zone moves every copy; the whole card leaves its place
    val confirmAll: (PodDeckCategory) -> Unit = { destination ->
        anchor.coordinates?.takeIf { it.isAttached }?.let { latestLeave(Rect(it.positionInRoot(), it.size.toSize())) }
        latestCopyIds.forEach { latestMove(it, destination) }
    }
    // WEB-045, WEB-046 (desktop layout): the edge zones are the swipes' destinations (DRF-099); the card has no menu there
    // (owner playtest 2026-11-16: its two moves are the edge zones', moving all copies a Shift+click on one)
    val zones = rememberEdgeZones("$name (${category.podBuildLabel()})",
        left = EdgeTarget(left.podBuildLabel(), left.podBuildColor(), moveAll = { confirmAll(left) }) { confirm(left) }.takeIf { editable },
        right = EdgeTarget(right.podBuildLabel(), right.podBuildColor(), moveAll = { confirmAll(right) }) { confirm(right) }.takeIf { editable },
        menu = null, hold = { latestInspect(it) })
    val hovered = zones?.at != null
    LaunchedEffect(hovered) { latestHover(hovered) }
    // The part taking the pointer changes (or the card goes): it no longer hears the pointer leave, so it counts as gone
    LaunchedEffect(covered) { zones?.at = null }
    DisposableEffect(Unit) { onDispose { latestHover(false) } }
    // The mouse and touch: on the whole card, or only on its name strip while the next card covers the rest (WEB-063)
    val input = Modifier.edgeZoneHover(zones)
            // Same recognizer as the pick screen: tap menu, horizontal swipe, release-to-close hold.
            .pointerInput(key, category, threshold, editable, zones) {
                podPickGestures(onTap = { menus.open = key },
                    onInspect = { latestInspect(it) }, onInspectScroll = { latestInspectScroll(it) },
                    mouseClick = zones?.let { edges -> { at -> edges.click(at.x / size.width.coerceAtLeast(1)) } },
                    onDrag = if (editable) { x -> snapBack?.cancel(); drag = x } else null,
                    onDragEnd = { x ->
                        podBuildSwipeTarget(category, x)?.takeIf { abs(x) >= threshold }?.let {
                            drag = 0f
                            confirm(it)
                        }
                    },
                    onEnd = {
                        val from = drag
                        if (from != 0f) snapBack = scope.launch {
                            animate(from, 0f, animationSpec = tween(150)) { value, _ -> drag = value }
                        }
                    })
            }
            .semantics {
                contentDescription = "$name, ${tile.copyIds.size} copies, ${category.podBuildLabel()}"
                if (zones == null) onClick("Card menu") { menus.open = key; true }
            }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("pod-build-card-$key")) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val height = (width * 1.4f).roundToInt().coerceAtLeast(1)
        val reference = remember(tile.digest, tile.definition) { podTileArtwork(tile.definition) }
        Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.4f)
            .onGloballyPositioned { anchor.coordinates = it }
            .graphicsLayer { alpha = appear.value }
            .then(if (covered) Modifier else input)) {
            CardArtwork(reference, name, width, height, Modifier.fillMaxSize(), placeholder = { PodCardPlaceholder(name) })
            if (tile.copyIds.size > 1) Surface(Modifier.align(Alignment.TopEnd), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("×${tile.copyIds.size}", Modifier.padding(2.dp), fontSize = 11.sp)
            }
            EdgeZoneOverlay(zones)
            if (covered) Box(Modifier.align(Alignment.TopStart).fillMaxWidth().fillMaxHeight(PodBuildStripFraction)
                .testTag("pod-build-strip-$key").then(input))
        }
        podBuildSwipeTarget(category, drag)?.let { target ->
            PodBuildSwipeCopy(key, reference, name, width, drag, (abs(drag) / threshold).coerceIn(0f, 1f), target)
        }
        if (zones == null) PodCardMenu(expanded = menus.open == key, dismiss = { if (menus.open == key) menus.open = null }) {
            listOf(right, left).forEach { destination ->
                DropdownMenuItem(text = { Text("→ ${destination.podBuildLabel()}") }, enabled = editable, onClick = {
                    menus.open = null
                    confirm(destination)
                })
            }
        }
    }
}

/** A non-touchable window escapes the list's clipping, like the pick screen's swipe copy. */
@Composable
fun PodBuildSwipeCopy(
    key: String, reference: ArtworkReference?, name: String, width: Int, drag: Float, progress: Float,
    target: PodDeckCategory, tint: Color = target.podBuildFill(), label: String = target.podBuildLabel(),
) {
    val density = LocalDensity.current
    val cardWidth = with(density) { width.toDp() }
    val cardHeight = cardWidth * 1.4f
    // Reserve space for the rotated corners instead of clipping them to the popup window.
    val padding = cardHeight * .1f
    val paddingPx = with(density) { padding.roundToPx() }
    val position = remember(drag, paddingPx) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
            layoutDirection: LayoutDirection, popupContentSize: IntSize) =
            anchorBounds.topLeft + IntOffset(drag.roundToInt() - paddingPx, -paddingPx)
    } }
    Popup(position, properties = passThroughPopupProperties()) {
        Box(Modifier.requiredSize(cardWidth + padding * 2, cardHeight + padding * 2).padding(padding)) {
            Box(Modifier.fillMaxSize().testTag("pod-build-swipe-copy-$key")
                .clearAndSetSemantics { stateDescription = label }
                .graphicsLayer {
                    alpha = .7f
                    rotationZ = 8f * progress * if (drag >= 0f) 1f else -1f
                    shadowElevation = with(density) { 8.dp.toPx() }
                    shape = RoundedCornerShape(4.dp)
                    clip = true
                }) {
                CardArtwork(reference, name, width, (width * 1.4f).roundToInt().coerceAtLeast(1), Modifier.fillMaxSize(),
                    placeholder = { PodCardPlaceholder(name) }, previewReference = reference)
                Box(Modifier.matchParentSize().background(tint.copy(alpha = .35f * progress)))
            }
        }
    }
}

/** The Build screen's brief top chip: where a card went, or a finished review's summary. */
private data class PodBuildFeedback(val id: Int, val text: String, val millis: Long = 850)
