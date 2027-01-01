package org.asyncttwiz.android

import androidx.compose.runtime.*
import org.asyncttwiz.appui.executeSuspending
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.ExecutorService
import kotlin.concurrent.Volatile
import org.asyncttwiz.appui.randomUuid
import org.asyncttwiz.appui.simpleClassName
import org.asyncttwiz.appui.synchronized

enum class PodTab { DRAFT, BUILD, STATS, GAMES }
/** DRF-076 (owner, 2026-11-21): Draft · Build · Stats while your own draft runs, Games joining them once it is done while
 * others still draft (DRF-119), Build · Stats · Games once the whole draft is. */
fun podTabs(phase: PodPhase, ownDraftDone: Boolean = phase != PodPhase.DRAFTING): List<PodTab> = when {
    phase != PodPhase.DRAFTING -> listOf(PodTab.BUILD, PodTab.STATS, PodTab.GAMES)
    ownDraftDone -> listOf(PodTab.DRAFT, PodTab.BUILD, PodTab.STATS, PodTab.GAMES)
    else -> listOf(PodTab.DRAFT, PodTab.BUILD, PodTab.STATS)
}
fun podTabs(detail: PodDetail): List<PodTab> = podTabs(detail.phase, podOwnDraftDone(detail))
/** DRF-077: Draft while your own draft runs, Build until your deck is submitted, then Games. */
fun podDefaultTab(phase: PodPhase, submitted: Boolean, draftDone: Boolean = phase != PodPhase.DRAFTING): PodTab = when {
    submitted -> PodTab.GAMES
    phase == PodPhase.DRAFTING && !draftDone -> PodTab.DRAFT
    else -> PodTab.BUILD
}
/** DRF-119 (owner, 2026-11-21): the caller's own draft is done, so they can submit, whatever the others still draft. */
fun podOwnDraftDone(detail: PodDetail): Boolean =
    detail.phase == PodPhase.DRAFTED || detail.phase == PodPhase.DRAFTING && detail.draftWait == null
fun podDefaultTab(detail: PodDetail): PodTab = podDefaultTab(detail.phase, detail.submitted, podOwnDraftDone(detail))
enum class PodConfirmation { DESTROY, LEAVE, CANCEL, SUBMIT, START }
/** [packSets]: the pack grid read row by row (DRF-177) or the chaos pool (DRF-344), normalized; empty while every pack is
 * [set]'s. A cell without a set yet is "" (DRF-198), and [set] is null while there is one. */
data class NewPodDraft(val name: String, val cubeId: String? = null, val mode: DraftMode = DraftMode.BOOSTER,
    val set: PodSetChoice? = null, val settings: DraftSettings = DraftSettings(), val packSets: List<String> = emptyList(),
    /** DRF-342: the pod's match length, best of 3 unless chosen. */
    val bestOf: Int = BestOf.DEFAULT) {
    /** Each pack's set, the grid read row by row (normalized); empty without a set. */
    val packs: List<String> get() = packSets.ifEmpty { listOfNotNull(set?.code) }
    /** [packs] as the form's pack grid or pool: without a set chosen yet, cells without one; empty for a cube. */
    val formPacks: List<String> get() = if (cubeId != null) emptyList() else packs.ifEmpty { listOf("") }
}
/** [packSets]: a pack grid edited in setup (DRF-178), sent as it is; null while unchanged (or a whole [set] is chosen). */
data class PodSetupEdit(val name: String, val settings: DraftSettings, val cubeId: String? = null, val revision: Long = 0,
    val set: PodSetChoice? = null, val packSets: List<String>? = null)
data class PodState(
    val pods: List<PodSummary> = emptyList(), val invitations: List<PodInvitation> = emptyList(),
    val loaded: Boolean = false, val selected: String? = null, val detail: PodDetail? = null,
    val cubes: List<CubeSummary> = emptyList(), val cubesLoaded: Boolean = false,
    val creating: NewPodDraft? = null, val setup: PodSetupEdit? = null,
    val tab: PodTab = PodTab.DRAFT, val choosingMember: Boolean = false,
    val confirmation: PodConfirmation? = null, val loading: Boolean = false,
    val pending: Int = 0, val picking: Boolean = false, val uncertain: Boolean = false,
    val error: String? = null, val notice: String? = null,
    val sourcePreview: PodSource? = null,
    /** Shown in the source picker: why the player is asked to choose a source (a preset's cube is gone). */
    val sourceHint: String? = null,
    /** Automatic refreshes have kept failing for a while; the shown pod data may be stale. */
    val unreachable: Boolean = false,
    /** DRF-170: the open pod's chat panel is showing (personal UI). */
    val chatOpen: Boolean = false,
    /** DRF-177: the creator's one set / mixed packs toggle in the open form (personal UI); null until toggled, which
     * shows mixed packs while the pack grid mixes sets. */
    val packMixing: Boolean? = null,
    /** DRF-308: the member whose removal the creator is asked to confirm. */
    val removing: AccountIdentity? = null,
)

/** Runs [task] after [delayMillis] off the main thread; the returned function cancels it if it has not started. */
fun interface PodMarksScheduler { fun schedule(delayMillis: Long, task: suspend () -> Unit): () -> Unit }
/** Local pick marks belong to one visit of a pack: the same pack can come back later with fewer cards. */
data class PodMarksKey(val pod: String, val attempt: String, val pack: String, val pick: Int)
const val PodMarksDelayMillis = 500L
/** Private deck notes belong to one draft attempt. */
data class PodNotesKey(val pod: String, val attempt: String)

/** One reversible Build change: where a copy was before a move, or the basics before a tap. */
sealed interface PodBuildStep {
    data class Move(val copyId: String, val from: PodDeckCategory, val to: PodDeckCategory) : PodBuildStep
    data class Basics(val previous: PodDeckBasics, val side: Boolean = false) : PodBuildStep
}
const val PodBuildUndoLimit = 50
private data class PodBuildHistory(val pod: String, val attempt: String, val steps: List<PodBuildStep>)

/** All operations are serialized, including a read after each write. Setup edits, build edits and queued picks predict.
 * An ambiguous write remains at the head with its original request id until retried. */
class PodController(private val api: Pods, private val cubes: Cubes, private val credential: () -> String?,
    private val worker: ExecutorService, private val post: (() -> Unit) -> Unit,
    private val suggest: () -> String = ::gameNameSuggestion,
    private val wait: (suspend (Long) -> Unit)? = null,
    setRepository: PodSetRepository? = null,
    clock: () -> Long = ::monotonicMillis,
    /** Saves head-pack marks on the server, outside the serialized queue so a pick never waits for them. */
    private val marksScheduler: PodMarksScheduler? = null,
    /** Where pod chat requests run, beside the serialized pod requests. */
    chatWorker: ExecutorService = worker,
    /** The main thread's clock [watch]'s re-reads run on: by default the main looper's handler. */
    private val delayed: MainDelayed = mainLooperDelayed,
    /** Each pod's quick filters over the Rotisserie pool and Build (DRF-255): personal, local, never sent. */
    val filters: PodCardFilters = PodCardFilters()) : AutoCloseable {
    var state by mutableStateOf(PodState())
        private set
    /** DRF-181: told on the main thread when the server confirmed a deck submit, with the pod's id
     * ([LobbyController.podDeckSubmitted]). */
    var onDeckSubmitted: ((String) -> Unit)? = null
    @Volatile private var epoch = 0L
    @Volatile private var closed = false
    private var active = false
    private var lastCredential = credential()
    private var refreshPending = false
    /** The pending refresh was asked for by the player (Retry), so its failure is reported at once. */
    private var refreshRequested = false
    private val quietFailures = QuietRefreshFailures(clock, tag = "pods")
    /** Why the pending refresh is [watch]'s re-read, if it is: its result is logged when it changes something. */
    private var watchReason: String? = null
    /** LOB-270: the pending refresh is only a [watch] of the list (outside the pod screens): no open pod's detail is read.
     * Any other refresh asked for meanwhile clears it. */
    private var listOnlyPending = false
    /** [watch]'s re-reads since one was last logged, and why they last failed (logged once per stretch of failures). */
    private var quietReads = 0
    private var watchFailing: String? = null
    private var cubesPending = false
    private var accepted: PodDetail? = null
    /** The tab [open] asked for, shown when the pod first loads. */
    private var openTab: PodTab? = null
    private var editRevision = 0L
    private val notices = mutableMapOf<String, String>()
    private data class Write(val pod: String?, val attempt: String? = null, val pick: Boolean = false,
        val draftPick: PickPod? = null,
        val predict: ((PodDeckBuild) -> PodDeckBuild)? = null, val exit: Boolean = false,
        val select: Boolean = false, val setupRevision: Long? = null,
        val createdFrom: NewPodDraft? = null,
        val deckName: String? = null, val deckCover: String? = null, val submit: Boolean = false,
        /** A Rotisserie pick queue being set (DRF-164): shown at once until the server's answer comes. */
        val pickQueue: List<String>? = null,
        /** DRF-030: a player being invited, shown as invited at once until the server's answer comes. */
        val invitee: AccountIdentity? = null,
        /** DRF-307, DRF-308: the account whose invitation is being cancelled, or who is being removed: gone from the list at
         * once until the server's answer comes. */
        val leaving: String? = null,
        val send: suspend (String) -> PodDetail?)
    private val writes = mutableListOf<Write>()
    /** Keep/burn/Librarian marks survive tab switches here, and app restarts through the server copy. */
    private val pickMarks = mutableStateMapOf<PodMarksKey, PodPickMarks>()
    private data class MarksWrite(val key: PodMarksKey, val marks: PodPickMarks, val token: String, val retries: Int = 0)
    private val marksLock = Any()
    /** Latest unsent marks (coalesced) and packs already picked locally; shared with the scheduler thread. */
    private var marksPending: MarksWrite? = null
    private val pickedPacks = mutableSetOf<PodMarksKey>()
    private var marksCancel: (() -> Unit)? = null
    /** Deck notes, saved like marks: debounced, latest wins, off the serialized queue; adopted from the server when absent. */
    private val deckNotes = mutableStateMapOf<PodNotesKey, PodDeckNotes>()
    private data class NotesWrite(val key: PodNotesKey, val notes: PodDeckNotes, val token: String, val retries: Int = 0)
    private var notesPending: NotesWrite? = null
    private var notesCancel: (() -> Unit)? = null
    /**
     * DRF-069: the unconfirmed Grid, Rochester, Rotisserie or Winchester choice per pod and attempt (a null value: cleared on
     * purpose), saved like marks: debounced, latest wins, off the serialized queue; adopted from the server when absent.
     */
    private val draftChoices = mutableStateMapOf<PodNotesKey, DraftChoice?>()
    private data class ChoiceWrite(val key: PodNotesKey, val choice: DraftChoice?, val token: String, val retries: Int = 0)
    private var choicePending: ChoiceWrite? = null
    private var choiceCancel: (() -> Unit)? = null
    /** The choices a move was just sent for: dropped without a warning once the server's answer has moved past them. */
    private val choicesMoved = mutableMapOf<PodNotesKey, DraftChoice>()
    /** Build undo for the open pod's current attempt; survives tab switches, not restarts. */
    private var buildHistory by mutableStateOf<PodBuildHistory?>(null)
    // DRF-169: a set goes to the pod by its code; the server builds its packs from its card catalog
    val setPicker: PodSetPickerController = PodSetPickerController(setRepository, worker, post, ::choosePool) { set, target ->
        // DRF-177: the form stays in the mode it shows (mixed packs or one set) when a set is chosen
        val mixing = formPacks()?.second?.let(::packMixing)
        state = state.copy(sourcePreview = null, sourceHint = null, packMixing = mixing ?: state.packMixing)
        if (target != null) choosePackSet(target, set)
        else if (state.creating != null) state = state.copy(creating = state.creating?.copy(cubeId = null, set = set, packSets = emptyList()))
        else editSetup(set = set)
    }
    /** The open form's settings and pack grid (DRF-177), read row by row and normalized; null when its source isn't a set. */
    private fun formPacks(): Pair<DraftSettings, List<String>>? {
        state.creating?.let { draft -> return draft.formPacks.takeIf { it.isNotEmpty() }?.let { draft.settings to it } }
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return null
        val edit = state.setup
        val settings = edit?.settings ?: detail.settings
        val packs = edit?.packSets ?: edit?.set?.let { listOf(it.code) } ?: if (edit?.cubeId != null) null
            else detail.source.takeIf { it.kind == PodSourceKind.SET }?.let { it.packSets.ifEmpty { listOfNotNull(it.setCode) } }
        return packs?.takeIf { it.isNotEmpty() }?.let { settings to PodPackGrid.normalize(it, settings) }
    }
    /** A set's name from the card records, else the one the pod or form already shows, else its code. */
    private fun setName(code: String): String = setPicker.state.set(code)?.name
        ?: state.creating?.set?.takeIf { it.code == code }?.name ?: state.setup?.set?.takeIf { it.code == code }?.name
        ?: state.detail?.source?.takeIf { it.setCode == code }?.setName ?: code
    /** Opens the set list for [target]'s packs of the open form's pack grid (DRF-178). */
    fun choosePacks(target: PodPackTarget) {
        if (formPacks() == null || state.uncertain) return
        if (state.creating == null && state.detail?.phase != PodPhase.SETUP) return
        setPicker.open(target)
    }
    /** DRF-178: [target]'s packs of the pack grid take [set]; every pack of one set again is a pod of that set. */
    private fun choosePackSet(target: PodPackTarget, set: PodSetChoice) {
        val (settings, packs) = formPacks() ?: return
        val next = target.apply(packs, settings, set.code)
        AppLog.info("pods", "Pack grid: ${target.label(settings)} -> ${set.code}: $packs -> $next")
        state.creating?.let { draft -> state = state.copy(creating = draft.withPacks(next)); return }
        editSetup(packSets = next)
    }
    /** New pod's form with its settings' pack grid or pool [packs]; a pod of sets only once every pack has one (DRF-198). */
    private fun NewPodDraft.withPacks(packs: List<String>, settings: DraftSettings = this.settings): NewPodDraft {
        val next = if (packs.isEmpty()) packs else PodPackGrid.normalize(packs, settings)
        val first = next.firstOrNull()?.takeIf { "" !in next }
        return copy(settings = settings, mode = settings.mode, cubeId = null, set = first?.let { PodSetChoice(it, setName(it)) },
            packSets = next.takeIf { PodPackGrid.mixed(it) }.orEmpty())
    }
    /** DRF-344: switches the open form between chaos and one set for every pack: the pool starts with the sets the form
     * has, and the pool's first set fills every pack again. */
    fun toggleChaos(mixing: Boolean = false) {
        val (settings, packs) = formPacks() ?: return
        if (state.uncertain || PodPackGrid.rows(settings) == null) return
        val next = settings.copy(chaos = !settings.chaos)
        val sets = packs.filter { it.isNotEmpty() }.distinct().let { if (next.chaos) it else it.take(1) }
        AppLog.info("pods", "Chaos ${if (next.chaos) "on" else "off"}: $packs -> $sets${if (mixing) ", mixed packs" else ""}")
        state = state.copy(packMixing = mixing)
        state.creating?.let { draft -> state = state.copy(creating = draft.withPacks(sets, next)); return }
        editSetup(settings = next, packSets = sets)
    }
    /** DRF-344: the chaos pool chosen in the set list. */
    private fun choosePool(sets: List<PodSetChoice>) {
        val (settings, packs) = formPacks() ?: return
        if (!settings.chaos || sets.isEmpty()) return
        val pool = sets.map { it.code }
        AppLog.info("pods", "Chaos pool: $packs -> $pool")
        state.creating?.let { draft -> state = state.copy(creating = draft.withPacks(pool)); return }
        editSetup(packSets = pool)
    }
    /** Whether the open form shows mixed packs (DRF-177): as toggled, else while its pack grid mixes sets. */
    fun packMixing(packs: List<String>): Boolean = state.packMixing ?: PodPackGrid.mixed(packs)
    /** DRF-177: switches the open form between one set for every pack and mixed packs (the pack grid). Only the form
     * changes: the pod's packs stay as they are until a set is chosen. In chaos it switches to mixed packs (DRF-344). */
    fun togglePackMixing() {
        val (settings, packs) = formPacks() ?: return
        if (settings.chaos) { toggleChaos(mixing = true); return }
        val mixing = !packMixing(packs)
        AppLog.info("pods", "Pack grid: ${if (mixing) "mixed packs" else "one set"} (packs $packs)")
        state = state.copy(packMixing = mixing)
    }
    /** Pod chats (owner, 2026-11-08), also read by a pod game's table. */
    val chat = PodChatController(api, credential, chatWorker, post)
    /** Prepare cube for the open pod's setup (creator). */
    val cubePreparation = PodCubePreparation(api, credential, worker, post) { refresh() }
    /** The phone's card records, which the prepared cube's cards are built from (owner 2026-11-10). */
    var cardRecords: SavedCardRecords
        get() = cubePreparation.cardRecords
        set(value) { cubePreparation.cardRecords = value }
    /** Draft table presets for the New pod form and the creator's setup form. */
    val presets = PodPresetController(api, credential, worker, post, ::presetForm, ::applyPreset)

    fun clear() {
        epoch++; active = false; refreshPending = false; refreshRequested = false; cubesPending = false
        watchReason = null; quietReads = 0; watchFailing = null
        quietFailures.succeeded()
        cubePreparation.reset()
        setPicker.clear()
        presets.clear()
        chat.clear()
        lastCredential = credential()
        writes.clear(); notices.clear(); accepted = null; state = PodState()
        away = null; picksSent.clear(); landing = false; lookingAt = null
        pickMarks.clear(); marksCancel?.invoke(); marksCancel = null
        deckNotes.clear(); notesCancel?.invoke(); notesCancel = null; buildHistory = null
        draftChoices.clear(); choiceCancel?.invoke(); choiceCancel = null; choicesMoved.clear()
        synchronized(marksLock) { marksPending = null; pickedPacks.clear(); notesPending = null; choicePending = null }
    }
    fun dismissError() { state = state.copy(error = null, notice = null) }
    /** [tab]: the tab to show once the pod has loaded, when it has that tab (else the usual one). */
    fun open(id: String, tab: PodTab? = null) {
        openTab = tab
        // Problem report YRVZNM: a request left unconfirmed by a connection failure never keeps a pod from opening; opening
        // retries it (with its original request id) and the pod loads after it
        if (state.uncertain) retry()
        flushSetup(leaving = true)
        setPicker.dismiss()
        presets.dismiss()
        cubePreparation.reset()
        accepted = null
        if (buildHistory?.pod != id) buildHistory = null
        away = null
        state = state.copy(selected = id, detail = null, creating = null, setup = null,
            confirmation = null, removing = null, choosingMember = false, error = null, notice = notices.remove(id), sourcePreview = null, chatOpen = false,
            packMixing = null)
        refresh()
    }
    /** DRF-170: opens the open pod's chat. */
    fun openChat() {
        val pod = state.selected ?: return
        AppLog.info("pod-chat", "Pod $pod: chat opened"); state = state.copy(chatOpen = true); chat.refresh(pod)
    }
    fun closeChat() { if (state.chatOpen) { AppLog.info("pod-chat", "Pod ${state.selected}: chat closed"); state = state.copy(chatOpen = false) } }
    fun back() {
        if (setPicker.state.open) { setPicker.dismiss(); return }
        if (state.confirmation != null) { dismissConfirmation(); return }
        if (state.choosingMember) { chooseMember(false); return }
        showList()
    }
    fun showList() {
        flushSetup(leaving = true)
        setPicker.dismiss()
        presets.dismiss()
        cubePreparation.reset()
        // Keep pending writes attached to their pod; navigation does not discard them.
        accepted = null; away = null
        state = state.copy(selected = null, detail = null, creating = null, setup = null,
            confirmation = null, removing = null, choosingMember = false, error = null, sourcePreview = null, chatOpen = false)
        refresh()
    }
    fun refresh(requested: Boolean = false) {
        if (!closed) { refreshPending = true; listOnlyPending = false; refreshRequested = refreshRequested || requested; pump() }
    }
    /**
     * The pod list and the open pod read again every [everyMillis] on the main thread's clock, for [where] (the pod list, an
     * open pod), until the returned closer is called; the first one interval from now. On the main thread's clock, not a
     * composition's frame clock, which stands still in the e2e harness while nothing on the screen animates. A re-read that
     * changes something is logged, with the quiet ones counted; failures stay quiet on the screen ([QuietRefreshFailures]).
     * With [listOnly] only the pod list is read, never the open pod's detail (LOB-270: the waiting dots outside the pod screens).
     */
    fun watch(where: String, everyMillis: Long = 10_000, listOnly: Boolean = false): () -> Unit {
        var active = true
        AppLog.info("pods", "Re-read every ${everyMillis / 1000} s ($where)")
        val cancel = repeatEvery(everyMillis, delayed) {
            if (!closed) {
                watchReason = "every ${everyMillis / 1000} s, $where"
                // LOB-270: only the list, unless another refresh is already waiting
                if (listOnly && !refreshPending) { refreshPending = true; listOnlyPending = true; pump() } else refresh()
            }
        }
        return {
            if (active) {
                active = false; cancel()
                AppLog.info("pods", "Re-reads stopped ($where) after $quietReads quiet ones")
                quietReads = 0
            }
        }
    }
    fun hint(hint: ActivityHint) {
        if (!hint.kind.isPodActivity()) return
        if (hint.kind == ActivityKind.POD_DRAFT_CANCELLED || hint.kind == ActivityKind.POD_DESTROYED) {
            val text = podActivityText(hint.kind)
            if (state.selected == hint.gameId) state = state.copy(notice = text) else notices[hint.gameId] = text
        }
        // Always refresh the list (Quick continue too); refresh the open detail in the same pass.
        refresh()
    }
    fun retry() { syncCredential(); state = state.copy(uncertain = false, error = null); refreshPending = true; listOnlyPending = false; refreshRequested = true; pump() }
    fun tab(tab: PodTab) { state = state.copy(tab = tab) }
    fun newPod(cubeId: String? = null) {
        if (writes.isNotEmpty()) return
        accepted = null
        setPicker.dismiss()
        state = state.copy(selected = null, detail = null, creating = NewPodDraft(suggest(), cubeId), setup = null,
            confirmation = null, removing = null, choosingMember = false, error = null, notice = null, sourcePreview = null, packMixing = null)
        loadCubes()
    }
    fun newName(name: String) { state = state.copy(creating = state.creating?.copy(name = name)) }
    /** DRF-342 (owner, 2026-12-14): New pod's match length, best of 1, 3 or 5; fixed once the pod is made. */
    fun newBestOf(bestOf: Int) {
        if (!BestOf.valid(bestOf)) return
        AppLog.info("pods", "New pod's match length: best of $bestOf")
        state = state.copy(creating = state.creating?.copy(bestOf = bestOf))
    }
    fun reroll() = newName(suggest())
    fun newCube(id: String) {
        setPicker.dismiss()
        state = state.copy(sourcePreview = null, sourceHint = null, creating = state.creating?.let {
            it.copy(cubeId = id, set = null, packSets = emptyList(), settings = it.settings.copy(chaos = false)) })
    }
    /** The source button: the Source dialog, or in chaos the set list as the pool (DRF-344). */
    fun chooseSet() {
        if (state.creating != null || state.detail?.phase == PodPhase.SETUP) {
            state = state.copy(sourcePreview = null, sourceHint = null)
            formPacks()?.let { (settings, packs) -> if (settings.chaos) { setPicker.openPool(packs); return } }
            loadCubes(); setPicker.open()
        }
    }
    /** The open form's preset contents: the New pod form, or the setup form of a pod still in setup. */
    private fun presetForm(): PodPresetForm? {
        fun cubeName(id: String?) = state.cubes.firstOrNull { it.id == id }?.name
        // DRF-032, DRF-177: a set preset keeps the pack grid, or the chaos pool (DRF-344); one with a pack still without a
        // set has no source to keep
        formPacks()?.let { (settings, packs) ->
            if ("" in packs) return PodPresetForm(settings.copy(chaos = false))
            val first = packs.first()
            return PodPresetForm(settings, setCode = first, setName = setName(first),
                sourceName = if (settings.chaos) chaosLabel(packs.size) else if (PodPackGrid.mixed(packs)) podMixedSetsName(packs) else setName(first),
                packSets = packs.takeIf { PodPackGrid.mixed(it) }.orEmpty())
        }
        state.creating?.let { draft ->
            return PodPresetForm(draft.settings, draft.cubeId, sourceName = cubeName(draft.cubeId))
        }
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return null
        val edit = state.setup
        val settings = edit?.settings ?: detail.settings
        edit?.cubeId?.let { return PodPresetForm(settings, cubeId = it, sourceName = cubeName(it)) }
        val source = detail.source
        // A pod keeps a copy of its cube, not a link: find the player's cube by its name, if exactly one matches.
        val cube = state.cubes.singleOrNull { it.name == source.cubeName }
        return PodPresetForm(settings, cubeId = cube?.id, sourceName = cube?.name)
    }
    /** Fills the form from [preset]. A set is loaded from the catalog; a deleted cube leaves the source to choose. The
     * pod's Game settings stay as they are: a preset holds draft settings (DRF-032). */
    fun applyPreset(preset: PodPreset) {
        val current = state.creating?.settings ?: state.setup?.settings ?: state.detail?.settings
        // A preset saved without a source keeps the source already chosen, a chaos pool included.
        val keep = preset.cubeId == null && preset.setCode == null
        val settings = preset.settings.copy(gameSettings = current?.gameSettings ?: preset.settings.gameSettings).let {
            if (keep) it.chaos(current?.chaos == true, current?.noRepeats == true) else it.chaos(it.chaos && preset.setCode != null, it.noRepeats) }
        val cube = preset.cubeId?.takeUnless { preset.cubeMissing }
        val draft = state.creating
        if (draft != null) {
            setPicker.dismiss()
            state = state.copy(sourcePreview = null, sourceHint = null, error = null, notice = null,
                creating = if (keep && draft.cubeId == null) draft.withPacks(draft.packs, settings)
                    else draft.copy(settings = settings, mode = settings.mode, cubeId = if (keep) draft.cubeId else cube,
                        set = null, packSets = emptyList()))
        } else {
            if (state.detail?.phase != PodPhase.SETUP || state.uncertain) return
            setPicker.dismiss()
            state = state.copy(sourcePreview = null, sourceHint = null)
            editSetup(settings = settings, cubeId = cube)
        }
        val setCode = preset.setCode
        when {
            setCode != null -> {
                setPicker.load(setCode, preset.setName ?: setCode)
                // DRF-032, DRF-177: the preset's pack grid
                if (PodPackGrid.mixed(preset.packSets)) {
                    AppLog.info("pods", "Preset ${preset.name}: pack grid ${preset.packSets}")
                    state.creating?.let { state = state.copy(creating = it.copy(packSets = PodPackGrid.normalize(preset.packSets, settings))) }
                        ?: editSetup(packSets = PodPackGrid.normalize(preset.packSets, settings))
                }
            }
            preset.cubeMissing -> {
                chooseSet()
                state = state.copy(sourceHint = "The cube of “${preset.name}” no longer exists. Choose a set or cube.")
            }
        }
        // DRF-032, DRF-177: a preset's grid of several sets shows as mixed packs, one set as one set
        state = state.copy(packMixing = null)
    }
    fun newMode(mode: DraftMode) = newSettings { podModeSettings(mode, it) }
    fun newSettings(change: (DraftSettings) -> DraftSettings) {
        state.creating?.let { draft -> val settings = change(draft.settings)
            // DRF-179: the pack grid follows the settings
            state = state.copy(creating = if (draft.cubeId != null) draft.copy(settings = settings, mode = settings.mode)
                else draft.withPacks(draft.packs, settings)) }
    }
    fun chooseCube(id: String) {
        if (state.creating != null) newCube(id) else {
            setPicker.dismiss(); state = state.copy(sourcePreview = null, sourceHint = null); editSetup(cubeId = id)
        }
    }
    fun loadCubes() { cubesPending = true; pump() }
    /** Called whenever this destination returns to composition, including after managing cubes. */
    fun shown() {
        if (state.creating != null) cubesPending = true
        refresh()
    }
    private fun validPodName(name: String) =
        name.isNotBlank() && DeckValidation.text(name) && name.length <= 120 && name.none { it.isISOControl() }
    fun create() {
        val draft = state.creating ?: return
        if (state.pending > 0 || state.uncertain || state.sourcePreview != null) return
        if (!validPodName(draft.name) || (draft.cubeId == null && draft.set == null)) {
            state = state.copy(error = "Enter a name and select a cube or MTG set."); return
        }
        if (draft.settings.let { it.validate(it.seats(2)) }.isNotEmpty()) { state = state.copy(error = "Invalid settings."); return }
        val mixed = draft.packSets.takeIf { draft.cubeId == null && PodPackGrid.mixed(it) }
        val input = CreatePod(requestId(), draft.name, draft.cubeId, draft.mode, draft.settings,
            setCode = draft.set?.code?.takeIf { mixed == null }, packSets = mixed, bestOf = draft.bestOf)
        enqueue(Write(null, select = true, createdFrom = draft, send = { api.create(it, input) }))
    }
    fun respond(id: String, accept: Boolean) {
        if (state.pending > 0) return
        val input = PodRequest(requestId())
        enqueue(Write(id, select = accept, send = {
            if (accept) api.accept(it, id, input) else { api.decline(it, id, input); null }
        }))
    }
    fun editSetup(name: String? = null, settings: DraftSettings? = null, cubeId: String? = null, set: PodSetChoice? = null,
        packSets: List<String>? = null) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return
        val base = accepted ?: detail
        val old = state.setup ?: PodSetupEdit(base.name, base.settings)
        // Chaos is for sets only (DRF-344)
        val nextSettings = (settings ?: old.settings).let { if (cubeId != null) it.copy(chaos = false) else it }
        // A new source replaces an edited pack grid; new settings resize it (DRF-179)
        val packs = when {
            packSets != null -> packSets
            set != null || cubeId != null -> null
            else -> old.packSets
        }?.let { PodPackGrid.normalize(it, nextSettings) }
        state = state.copy(setup = old.copy(name = name ?: old.name, settings = nextSettings,
            cubeId = if (set != null || packSets != null) null else cubeId ?: old.cubeId,
            set = if (cubeId != null || packSets != null) null else set ?: old.set, packSets = packs,
            revision = ++editRevision), error = null)
        render()
    }
    /** Apply field edits to the latest pending settings, not a UI snapshot awaiting recomposition. */
    fun editSettings(change: (DraftSettings) -> DraftSettings) {
        val settings = state.setup?.settings ?: state.detail?.settings ?: return
        editSetup(settings = change(settings))
    }
    /**
     * Saves the pending edits. DRF-029 (report NZTPS6): a name the server would refuse, such as the empty field on the way
     * to typing a new one, stays in the field unsent, since a refusal would throw the edit away; [leaving] the pod sends
     * the other edits and the last saved name stays.
     */
    fun flushSetup(leaving: Boolean = false) {
        val detail = state.detail ?: return
        val edit = state.setup ?: return
        if (state.uncertain || writes.any { it.setupRevision == edit.revision }) return
        val named = validPodName(edit.name)
        if (!named && !leaving) return
        val input = UpdatePod(requestId(), edit.name.takeIf { named }, edit.cubeId, edit.settings, setCode = edit.set?.code,
            packSets = edit.packSets)
        enqueue(Write(detail.id, setupRevision = edit.revision, send = { api.update(it, detail.id, input) }))
    }
    fun chooseMember(value: Boolean) {
        if (value != state.choosingMember) AppLog.info("pods", "Pod ${state.selected}: invite picker ${if (value) "opened" else "closed"}")
        state = state.copy(choosingMember = value)
    }
    /** DRF-030 (owner, 2026-11-22): the invite picker stays open, the player shown as invited; the creator closes it. */
    fun invite(account: AccountIdentity) {
        val detail = state.detail ?: return
        if (state.uncertain) return
        // Shown invited at once, so a second tap before the server's answer sends nothing
        if (detail.pendingInvitations.any { it.accountId == account.accountId }) {
            AppLog.info("pods", "Pod ${detail.id}: ${account.username} is already invited"); return
        }
        AppLog.info("pods", "Pod ${detail.id}: inviting ${account.username} (${account.accountId}); the picker stays open")
        val input = InviteToPod(requestId(), account.accountId)
        enqueue(Write(detail.id, invitee = account, send = { api.invite(it, detail.id, input) }))
    }
    /** DRF-307 (owner, 2026-11-22): the creator's ✕ on a pending invitation cancels it at once, gone from the list until the
     * server's answer comes. */
    fun cancelInvitation(account: AccountIdentity) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return
        if (state.uncertain) return
        if (detail.pendingInvitations.none { it.accountId == account.accountId }) {
            AppLog.info("pods", "Pod ${detail.id}: ${account.username}'s invitation is no longer pending; nothing to cancel"); return
        }
        AppLog.info("pods", "Pod ${detail.id}: cancelling ${account.username}'s invitation (${account.accountId})")
        val input = PodAccountRequest(requestId(), account.accountId)
        enqueue(Write(detail.id, leaving = account.accountId, send = { api.cancelInvitation(it, detail.id, input) }))
    }
    /** DRF-308: the creator's ✕ on a member asks to confirm their removal. */
    fun requestRemoval(account: AccountIdentity) {
        if (state.detail?.phase != PodPhase.SETUP || state.uncertain) return
        AppLog.info("pods", "Pod ${state.selected}: asked to confirm removing ${account.username} (${account.accountId})")
        state = state.copy(removing = account)
    }
    fun dismissRemoval() {
        state.removing?.let { AppLog.info("pods", "Pod ${state.selected}: removing ${it.username} not confirmed") }
        state = state.copy(removing = null)
    }
    /** DRF-308 (owner, 2026-11-22): removes the member confirmed, gone from the list until the server's answer comes (the
     * server refuses once the draft has started). */
    fun confirmRemoval() {
        val account = state.removing ?: return
        state = state.copy(removing = null)
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return
        if (state.uncertain) return
        AppLog.info("pods", "Pod ${detail.id}: removing the member ${account.username} (${account.accountId})")
        val input = PodAccountRequest(requestId(), account.accountId)
        enqueue(Write(detail.id, leaving = account.accountId, send = { api.removeMember(it, detail.id, input) }))
    }
    /** DRF-296 (owner, 2026-11-22): Add bot, one bot seat more within the mode's most. */
    fun addBot() {
        val settings = state.setup?.settings ?: state.detail?.settings ?: return
        if (settings.bots >= podBotRange(settings).last) return
        AppLog.info("pod", "Setup: bot seats ${settings.bots} -> ${settings.bots + 1} (Add bot)")
        editSettings { it.withBots(it.bots + 1) }
    }
    /** DRF-296 (owner, 2026-11-22): a bot row's ✕ ([bot] its name), one bot seat fewer; the bots left are numbered 1, 2… */
    fun removeBot(bot: String) {
        val settings = state.setup?.settings ?: state.detail?.settings ?: return
        if (settings.bots <= 0) return
        AppLog.info("pod", "Setup: bot seats ${settings.bots} -> ${settings.bots - 1} (✕ on $bot)")
        editSettings { it.withBots(it.bots - 1) }
    }
    fun start() {
        val detail = state.detail ?: return
        if (state.pending > 0 || state.setup != null || state.sourcePreview != null || !podCanStart(detail)) return
        val input = PodRequest(requestId())
        enqueue(Write(detail.id, send = { api.start(it, detail.id, input) }))
    }
    /** Arms (or cancels) the server-side start that fires when the last pending invitation is accepted. */
    fun autoStart(enabled: Boolean) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.SETUP } ?: return
        if (state.pending > 0 || state.uncertain || state.setup != null || state.sourcePreview != null) return
        if (enabled && detail.pendingInvitations.isEmpty()) return
        val input = SetPodAutoStart(requestId(), enabled)
        enqueue(Write(detail.id, send = { api.autoStart(it, detail.id, input) }))
    }
    fun pick(keep: List<String>, burn: List<String>, librarians: List<String> = emptyList()) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.DRAFTING } ?: return
        val pack = detail.draft?.head ?: return
        val attempt = detail.draftAttemptId ?: return
        val owned = detail.draft?.pool.orEmpty().filter { it.librarian }.map { it.id }
        if (librarians.distinct().size != librarians.size || librarians.any { it !in owned }) return
        if (state.uncertain || !PodPickRules(pack, detail.settings, librarians)
                .canConfirm(PodPickMarks(keeps = keep, burns = burn, librarians = librarians), false)) return
        val input = PickPod(requestId(), attempt, pack.id, keep.toList(), burn.toList(), librarians.toList())
        // The pick supersedes any unsent marks for this pack; a marks write already in flight is refused by the server.
        val key = PodMarksKey(detail.id, attempt, pack.id, pack.pick)
        synchronized(marksLock) { pickedPacks += key; if (marksPending?.key == key) marksPending = null }
        enqueue(Write(detail.id, attempt, pick = true, draftPick = input, send = { api.pick(it, detail.id, input) }))
    }
    private fun marksKey(detail: PodDetail?, pack: DraftPrivatePack?): PodMarksKey? {
        val attempt = detail?.draftAttemptId ?: return null
        return pack?.let { PodMarksKey(detail.id, attempt, it.id, it.pick) }
    }
    /** The marks shown for [pack] in the open pod. */
    fun marks(pack: DraftPrivatePack?): PodPickMarks =
        marksKey(state.detail, pack)?.let { pickMarks[it] } ?: PodPickMarks(pack?.id)
    /** Local intent for the head pack; saved to the server ~[PodMarksDelayMillis] after the last change, latest wins. */
    fun mark(pack: DraftPrivatePack?, marks: PodPickMarks) {
        val detail = state.detail ?: return
        if (pack == null || detail.draft?.head?.id != pack.id) return
        val key = marksKey(detail, pack) ?: return
        val value = marks.copy(packId = pack.id)
        if (pickMarks[key] == value) return
        pickMarks[key] = value
        val scheduler = marksScheduler ?: return
        val token = credential() ?: return
        synchronized(marksLock) {
            if (key in pickedPacks) return
            marksPending = MarksWrite(key, value, token)
        }
        scheduleMarks(scheduler, PodMarksDelayMillis)
    }
    private fun scheduleMarks(scheduler: PodMarksScheduler, delay: Long) {
        marksCancel?.invoke()
        marksCancel = scheduler.schedule(delay, ::sendMarks)
    }
    /** Runs on the scheduler thread; never touches Compose state directly. */
    private suspend fun sendMarks() {
        val write = synchronized(marksLock) { marksPending.also { marksPending = null } } ?: return
        val input = SetPodDraftMarks(write.key.attempt, write.key.pack, write.marks.keeps, write.marks.burns, write.marks.librarians)
        val what = "pack ${write.key.pack} pick ${write.key.pick}: ${write.marks.keeps.size} keep, ${write.marks.burns.size} burn, " +
            "${write.marks.librarians.size} Librarian"
        try {
            api.marks(write.token, write.key.pod, input)
            AppLog.info("pod", "Pod ${write.key.pod.take(8)}: marks saved on the server ($what)")
        }
        catch (failure: Exception) {
            // Marks are a convenience: a refusal (pack already picked, attempt over) is dropped; a lost connection retries a little.
            val retrying = transientServiceFailure(failure) && write.retries < 3
            AppLog.info("pod", "Pod ${write.key.pod.take(8)}: marks not saved ($what): ${failure.message ?: failure::class.simpleName}" +
                if (retrying) "; retrying" else "; dropped")
            if (!retrying) return
            post {
                if (closed) return@post
                val scheduler = marksScheduler ?: return@post
                val retry = synchronized(marksLock) {
                    if (marksPending != null || write.key in pickedPacks) false
                    else { marksPending = write.copy(retries = write.retries + 1); true }
                }
                if (retry) scheduleMarks(scheduler, PodMarksDelayMillis * 10)
            }
        }
    }
    /** Keeps local marks only for the pod's current packs and adopts saved head marks when there are none locally. */
    private fun syncMarks(detail: PodDetail) {
        val draft = detail.draft
        val current = (listOfNotNull(draft?.head) + draft?.queuedPacks.orEmpty()).mapNotNull { marksKey(detail, it) }.toSet()
        pickMarks.keys.filter { it.pod == detail.id && it !in current }.forEach {
            AppLog.info("pod", "Pod ${detail.id.take(8)}: marks of pack ${it.pack} pick ${it.pick} dropped: that pack has moved on")
            pickMarks.remove(it)
        }
        val head = draft?.head ?: return
        val key = marksKey(detail, head) ?: return
        synchronized(marksLock) { pickedPacks.removeAll { it.pod == detail.id && it !in current }; if (key in pickedPacks) return }
        val saved = draft.marks?.takeIf { it.packId == head.id } ?: return
        if (key in pickMarks) return
        val owned = draft.pool.filter { it.librarian }.map { it.id }.toSet()
        val librarians = saved.librarians.filter { it in owned }
        // Spent Librarians are cards of the pack for this pick, so their keep/burn marks come back with them.
        val cards = head.cards.map { it.id }.toSet() + librarians
        pickMarks[key] = PodPickMarks(head.id, saved.keeps.filter { it in cards }, saved.burns.filter { it in cards }, librarians)
        AppLog.info("pod", "Pod ${detail.id.take(8)}: marks of pack ${head.id} pick ${head.pick} restored from the server " +
            "(${pickMarks[key]?.keeps?.size} keep, ${pickMarks[key]?.burns?.size} burn, ${librarians.size} Librarian; " +
            "${saved.keeps.size + saved.burns.size - (pickMarks[key]?.keeps?.size ?: 0) - (pickMarks[key]?.burns?.size ?: 0)} no longer in it)")
    }
    private fun notesKey(detail: PodDetail?): PodNotesKey? =
        detail?.takeIf { it.phase != PodPhase.SETUP }?.draftAttemptId?.let { PodNotesKey(detail.id, it) }
    /** The open pod's notes for its current attempt; null when there is no attempt to keep notes for. */
    fun notes(): PodDeckNotes? = notesKey(state.detail)?.let { deckNotes[it] ?: PodDeckNotes() }
    /** Relative, like basics taps; saved ~[PodMarksDelayMillis] after the last change, also after submitting. */
    fun editNotes(change: (PodDeckNotes) -> PodDeckNotes) {
        val key = notesKey(state.detail) ?: return
        val current = deckNotes[key] ?: PodDeckNotes()
        val next = change(current).podNotesSanitized()
        if (next == current || !next.valid) return
        deckNotes[key] = next
        val scheduler = marksScheduler ?: return
        val token = credential() ?: return
        synchronized(marksLock) { notesPending = NotesWrite(key, next, token) }
        scheduleNotes(scheduler, PodMarksDelayMillis)
    }
    private fun scheduleNotes(scheduler: PodMarksScheduler, delay: Long) {
        notesCancel?.invoke()
        notesCancel = scheduler.schedule(delay, ::sendNotes)
    }
    private suspend fun sendNotes() {
        val write = synchronized(marksLock) { notesPending.also { notesPending = null } } ?: return
        try { api.notes(write.token, write.key.pod, SetPodDeckNotes(write.key.attempt, write.notes)) }
        catch (failure: Exception) {
            if (!transientServiceFailure(failure) || write.retries >= 3) return
            post {
                if (closed) return@post
                val scheduler = marksScheduler ?: return@post
                val retry = synchronized(marksLock) {
                    if (notesPending != null) false else { notesPending = write.copy(retries = write.retries + 1); true }
                }
                if (retry) scheduleNotes(scheduler, PodMarksDelayMillis * 10)
            }
        }
    }
    private fun syncNotes(detail: PodDetail) {
        val key = notesKey(detail)
        deckNotes.keys.filter { it.pod == detail.id && it != key }.forEach { deckNotes.remove(it) }
        if (key == null || key in deckNotes) return
        detail.notes?.let { deckNotes[key] = it.podNotesSanitized() }
    }
    private fun choiceKey(detail: PodDetail?): PodNotesKey? = detail?.takeIf {
        it.phase == PodPhase.DRAFTING && (it.settings.mode == DraftMode.GRID || it.settings.mode.limited && it.settings.mode != DraftMode.SEALED)
    }?.draftAttemptId?.let { PodNotesKey(detail.id, it) }
    /** DRF-069: the open pod's unconfirmed Grid, Rochester, Rotisserie or Winchester choice, kept across tabs and restarts. */
    fun draftChoice(): DraftChoice? = choiceKey(state.detail)?.let { draftChoices[it] }
    /** DRF-069: local intent made before Confirm (null clears it); saved to the server ~[PodMarksDelayMillis] after the last
     * change, latest wins. Never confirms anything by itself. */
    fun choose(choice: DraftChoice?) {
        val detail = state.detail ?: return
        val key = choiceKey(detail) ?: return
        if (key in draftChoices && draftChoices[key] == choice) return
        choice?.unavailable(detail.grid, detail.limited)?.let { why ->
            AppLog.warn("pod", "Pod ${detail.id.take(8)}: unconfirmed choice ${choice.describe()} not kept: $why"); return
        }
        draftChoices[key] = choice
        AppLog.info("pod", "Pod ${detail.id.take(8)}: unconfirmed choice ${choice?.describe() ?: "cleared"}; saved in $PodMarksDelayMillis ms")
        val scheduler = marksScheduler ?: return
        val token = credential() ?: return
        synchronized(marksLock) { choicePending = ChoiceWrite(key, choice, token) }
        scheduleChoice(scheduler, PodMarksDelayMillis)
    }
    private fun scheduleChoice(scheduler: PodMarksScheduler, delay: Long) {
        choiceCancel?.invoke()
        choiceCancel = scheduler.schedule(delay, ::sendChoice)
    }
    /** Runs on the scheduler thread; never touches Compose state directly. */
    private suspend fun sendChoice() {
        val write = synchronized(marksLock) { choicePending.also { choicePending = null } } ?: return
        val what = write.choice?.describe() ?: "cleared"
        try {
            api.choice(write.token, write.key.pod, SetPodDraftChoice(write.key.attempt, write.choice))
            AppLog.info("pod", "Pod ${write.key.pod.take(8)}: unconfirmed choice saved on the server ($what)")
        } catch (failure: Exception) {
            // A convenience like marks: a refusal (its turn moved on, the attempt is over) is dropped; a lost connection retries a little.
            val retrying = transientServiceFailure(failure) && write.retries < 3
            AppLog.info("pod", "Pod ${write.key.pod.take(8)}: unconfirmed choice not saved ($what): " +
                "${failure.message ?: failure::class.simpleName}" + if (retrying) "; retrying" else "; dropped")
            if (!retrying) return
            post {
                if (closed) return@post
                val scheduler = marksScheduler ?: return@post
                val retry = synchronized(marksLock) {
                    if (choicePending != null) false else { choicePending = write.copy(retries = write.retries + 1); true }
                }
                if (retry) scheduleChoice(scheduler, PodMarksDelayMillis * 10)
            }
        }
    }
    /** A move was sent: its choice is spent (the server clears its copy with the move), and no unsent save of it goes out. */
    private fun choiceMoved(detail: PodDetail) {
        val key = choiceKey(detail) ?: return
        draftChoices[key]?.let { choicesMoved[key] = it }
        synchronized(marksLock) { if (choicePending?.key == key) choicePending = null }
    }
    /**
     * DRF-069: keeps the local choice only while it is still possible (the grid, pack, pile or turn may have moved on; dropped
     * quietly, logged with why) and adopts the server's saved one when there is none locally.
     */
    private fun syncChoice(detail: PodDetail) {
        val key = choiceKey(detail)
        draftChoices.keys.filter { it.pod == detail.id && it != key }.forEach { draftChoices.remove(it) }
        choicesMoved.keys.filter { it.pod == detail.id && it != key }.forEach { choicesMoved.remove(it) }
        if (key == null) return
        val id = detail.id.take(8)
        draftChoices[key]?.let { local ->
            val why = local.unavailable(detail.grid, detail.limited) ?: return@let
            draftChoices.remove(key)
            if (choicesMoved.remove(key) == local) AppLog.info("pod", "Pod $id: unconfirmed choice ${local.describe()} taken by your move")
            else AppLog.info("pod", "Pod $id: unconfirmed choice ${local.describe()} dropped: $why")
        }
        if (key in draftChoices) return
        val saved = detail.draftChoice ?: return
        val why = saved.unavailable(detail.grid, detail.limited)
        if (why != null) { AppLog.info("pod", "Pod $id: saved unconfirmed choice ${saved.describe()} dropped: $why"); return }
        draftChoices[key] = saved
        AppLog.info("pod", "Pod $id: unconfirmed choice ${saved.describe()} restored from the server")
    }
    fun gridSelect(gridId: String, line: GridLineType, index: Int) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.DRAFTING && it.settings.mode == DraftMode.GRID } ?: return
        val grid = detail.grid ?: return
        val board = grid.publicView.grids.firstOrNull { it.id == gridId } ?: return
        val attempt = detail.draftAttemptId ?: return
        if (state.picking || state.uncertain || !PodGridRules(board, grid.mine).canSelect(GridLine(line, index))) return
        val input = SelectPodGrid(requestId(), attempt, gridId, line, index)
        choiceMoved(detail)
        enqueue(Write(detail.id, attempt, pick = true, send = { api.gridSelect(it, detail.id, input) }))
    }
    /** A Rochester, Rotisserie, Winston or Winchester move; nothing is predicted, the server's answer shows. */
    fun turn(action: LimitedAction, turn: Int, card: String? = null, packId: String? = null, pile: Int? = null, table: Int = 0) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.DRAFTING && it.limited != null } ?: return
        val attempt = detail.draftAttemptId ?: return
        if (state.picking || state.uncertain) return
        val input = PodTurn(requestId(), attempt, action, turn, card, packId, pile, table)
        choiceMoved(detail)
        enqueue(Write(detail.id, attempt, pick = true, send = { api.turn(it, detail.id, input) }))
    }
    /** The open pod's draft history (DRF-165) once loaded; null while loading or after a failure ([historyFailed]). */
    var history by mutableStateOf<PodDraftHistory?>(null)
        private set
    var historyFailed by mutableStateOf(false)
        private set
    /** Loads the caller's Booster or Glimpse draft history from the server, replacing any shown one. */
    fun loadHistory() {
        val pod = state.detail?.id ?: return
        val token = credential() ?: return
        history = null; historyFailed = false
        worker.executeSuspending {
            val result = runCatching { serviceRetry(wait, { !closed }) { api.history(token, pod) } }
            post {
                if (closed || state.detail?.id != pod) return@post
                history = result.getOrNull()
                historyFailed = result.isFailure
            }
        }
    }
    /** DRF-239: "While you were away" of the open Rotisserie pod, shown until dismissed (personal UI). */
    var away by mutableStateOf<PodRotisserieAway?>(null)
        private set
    /** DRF-239: the pod whose screen is in front (the app in front with it open); its picks are seen only then. */
    private var lookingAt: String? = null
    /** DRF-239: the next server read of [lookingAt] since it came to the front tells what happened while you were away. */
    private var landing = false
    /** DRF-239: picks of each pod told to the server as seen (or being told), so each count is sent once. */
    private val picksSent = mutableMapOf<String, Int>()

    /** DRF-239: [pod]'s screen came to the front (opened, or the app back in front); the returned function is called when it
     * leaves the front. Its next read shows what happened since you last looked. */
    fun inFront(pod: String): () -> Unit {
        lookingAt = pod; landing = true
        AppLog.info("pods", "Pod $pod in front: its next read tells the picks made since you last looked")
        refresh()
        return { if (lookingAt == pod) { lookingAt = null; landing = false } }
    }
    fun dismissAway() {
        away?.let { AppLog.info("pods", "Pod ${state.selected}: \"While you were away\" dismissed (${it.picks.size} picks)") }
        away = null
    }
    /**
     * DRF-239: a server read of a Rotisserie pod in front: the first after it came to the front shows "While you were away"
     * when others picked (or your queue picked for you) since you last looked; every read tells the server the picks shown
     * are seen, so another device doesn't tell them again.
     */
    private fun seePicks(detail: PodDetail) {
        val view = detail.limited?.takeIf { it.mode == DraftMode.ROTISSERIE } ?: return
        if (lookingAt != detail.id) return
        val seen = maxOf(view.picksSeen, picksSent[detail.id] ?: 0)
        if (landing) {
            landing = false
            podRotisserieAway(view, seen)?.let { summary ->
                away = summary
                AppLog.info("pods", "Pod ${detail.id}: while you were away ${summary.picks.size} picks since pick $seen (" +
                    summary.picks.joinToString { "${it.number} ${it.player} ${it.card.id}${if (it.fromQueue) " from your queue" else ""}" } + ")" +
                    (summary.clearedBy?.let { "; queue cleared by pick ${it.number}" } ?: "") +
                    (summary.ranOutAt?.let { "; queue ran out at pick ${it.number}" } ?: ""))
            }
        }
        val count = view.picks.size
        if (count <= seen) return
        val token = credential() ?: return
        val pod = detail.id
        picksSent[pod] = count
        worker.executeSuspending {
            val result = runCatching { api.seePicks(token, pod, SeePodPicks(count)) }
            post {
                if (result.isSuccess) AppLog.info("pods", "Pod $pod: seen $count picks (server had ${view.picksSeen})")
                else {
                    AppLog.info("pods", "Pod $pod: seen $count picks not saved (${(result.exceptionOrNull() as? PodFailure)?.code ?: "failure"}); the next read retries")
                    if (picksSent[pod] == count) picksSent.remove(pod)
                }
            }
        }
    }
    /** Sets your Rotisserie pick queue to [cards], in order (DRF-164); it shows at once and the server keeps it. */
    fun queue(cards: List<String>) {
        val detail = state.detail?.takeIf { it.phase == PodPhase.DRAFTING && it.settings.mode == DraftMode.ROTISSERIE && it.limited != null } ?: return
        val attempt = detail.draftAttemptId ?: return
        if (state.uncertain) return
        val input = PodPickQueue(requestId(), attempt, cards)
        enqueue(Write(detail.id, attempt, pickQueue = cards, send = { api.queue(it, detail.id, input) }))
    }
    fun move(copyId: String, category: PodDeckCategory) {
        val detail = editable() ?: return
        val from = detail.build?.copies?.firstOrNull { it.copyId == copyId }?.category ?: return
        if (from != category) record(detail, PodBuildStep.Move(copyId, from, category))
        sendMove(detail, copyId, category)
    }
    /** The review feed's own Undo: moves the copy back and drops that move from the Build undo stack. */
    fun revertMove(copyId: String, category: PodDeckCategory) {
        val detail = editable() ?: return
        if (detail.build?.copies?.none { it.copyId == copyId } != false) return
        val steps = buildSteps(detail)
        val index = steps.indexOfLast { it is PodBuildStep.Move && it.copyId == copyId && it.from == category }
        if (index >= 0) buildHistory = buildHistory?.copy(steps = steps.filterIndexed { i, _ -> i != index })
        sendMove(detail, copyId, category)
    }
    private fun sendMove(detail: PodDetail, copyId: String, category: PodDeckCategory) {
        val input = MovePodCopy(requestId(), (attemptOf(detail) ?: return), copyId, category)
        enqueue(Write(detail.id, input.draftAttemptId, predict = { build -> build.copy(copies = build.copies.map {
            if (it.copyId == copyId) it.copy(category = category) else it
        }) }, send = { api.move(it, detail.id, input) }))
    }
    fun basics(basics: PodDeckBasics, side: Boolean = false) {
        val detail = editable() ?: return
        if (!basics.valid) return
        detail.build?.let { if (side) it.sideBasics else it.basics }?.takeIf { it != basics }?.let {
            record(detail, PodBuildStep.Basics(it, side))
        }
        sendBasics(detail, basics, side)
    }
    private fun sendBasics(detail: PodDetail, basics: PodDeckBasics, side: Boolean) {
        val input = SetPodBasics(requestId(), (attemptOf(detail) ?: return), basics, side)
        enqueue(Write(detail.id, input.draftAttemptId, predict = { if (side) it.copy(sideBasics = basics) else it.copy(basics = basics) },
            send = { api.basics(it, detail.id, input) }))
    }
    private fun buildSteps(detail: PodDetail?): List<PodBuildStep> =
        buildHistory?.takeIf { detail != null && it.pod == detail.id && it.attempt == detail.draftAttemptId }?.steps.orEmpty()
    private fun record(detail: PodDetail, step: PodBuildStep) {
        buildHistory = PodBuildHistory(detail.id, (attemptOf(detail) ?: return), (buildSteps(detail) + step).takeLast(PodBuildUndoLimit))
    }
    val canUndoBuild: Boolean get() = editable()?.let { buildSteps(it).isNotEmpty() } == true
    /** Sends the inverse of the latest Build change as an ordinary edit. Returns the moved copy and its destination. */
    fun undoBuild(): Pair<String, PodDeckCategory>? {
        val detail = editable() ?: return null
        val steps = buildSteps(detail)
        val step = steps.lastOrNull() ?: return null
        buildHistory = buildHistory?.copy(steps = steps.dropLast(1))
        return when (step) {
            is PodBuildStep.Move -> { sendMove(detail, step.copyId, step.from); step.copyId to step.from }
            is PodBuildStep.Basics -> { sendBasics(detail, step.previous, step.side); null }
        }
    }
    /** Relative so taps faster than recomposition each count against the latest predicted build. */
    fun adjustBasic(index: Int, delta: Int, side: Boolean = false) {
        val current = state.detail?.build?.let { if (side) it.sideBasics else it.basics } ?: return
        basics(current.podBuildAdjust(index, delta), side)
    }
    fun deckName(name: String) {
        val detail = state.detail?.takeIf { it.draftAttemptId != null && it.phase != PodPhase.SETUP } ?: return
        if (name.isBlank() || name.length > 120 || !DeckValidation.text(name) || name.any { it.isISOControl() }) return
        val input = SetPodDeckName(requestId(), (attemptOf(detail) ?: return), name)
        enqueue(Write(detail.id, input.draftAttemptId, deckName = name, send = { api.deckName(it, detail.id, input) }))
    }
    /** DRF-166: shown at once, like the name; the server keeps it. */
    fun deckCover(definition: String) {
        val detail = state.detail?.takeIf { it.draftAttemptId != null && it.phase != PodPhase.SETUP } ?: return
        val input = SetPodDeckCover(requestId(), (attemptOf(detail) ?: return), definition)
        enqueue(Write(detail.id, input.draftAttemptId, deckCover = definition, send = { api.deckCover(it, detail.id, input) }))
    }
    private fun editable() = state.detail?.takeIf { it.draftAttemptId != null && !it.submitted &&
        it.phase != PodPhase.SETUP && !state.uncertain && state.confirmation == null }
    fun requestConfirmation(action: PodConfirmation) {
        if (state.detail != null && !state.uncertain) state = state.copy(confirmation = action)
    }
    fun dismissConfirmation() { if (!state.uncertain) state = state.copy(confirmation = null) }
    fun confirm() { perform(state.confirmation ?: return) }
    /** The Build view already asked for confirmation; submit without a second dialog. */
    fun submit() { perform(PodConfirmation.SUBMIT) }
    private fun perform(action: PodConfirmation) {
        val detail = state.detail ?: return
        if ((state.pending > 0 && action != PodConfirmation.SUBMIT) || state.uncertain) return
        val input = PodRequest(requestId())
        val submit = detail.draftAttemptId?.let { PodDraftRequest(input.requestId, it) }
        // Every retry resends the identical request.
        val submission = submit?.let { SubmitPodDeck(it.requestId, it.draftAttemptId) }
        if (action in listOf(PodConfirmation.SUBMIT, PodConfirmation.CANCEL) && submit == null) return
        if (action == PodConfirmation.START && (state.setup != null || state.sourcePreview != null || !podCanStart(detail))) return
        enqueue(Write(detail.id, attempt = detail.draftAttemptId, submit = action == PodConfirmation.SUBMIT,
            exit = action in listOf(PodConfirmation.LEAVE, PodConfirmation.DESTROY), send = { token ->
            when (action) {
                PodConfirmation.DESTROY -> { api.destroy(token, detail.id, input); null }
                PodConfirmation.LEAVE -> { api.leave(token, detail.id, input); null }
                PodConfirmation.CANCEL -> submit?.let { api.cancel(token, detail.id, it) }
                PodConfirmation.SUBMIT -> submission?.let { api.submit(token, detail.id, it) }
                PodConfirmation.START -> api.start(token, detail.id, input)
            }
        }))
        if (action == PodConfirmation.SUBMIT) { buildHistory = null; state = state.copy(tab = PodTab.GAMES) }
    }
    private fun requestId() = randomUuid()
    /** [detail]'s draft attempt, which every build write names; null (reported, the write not made) when it has none. */
    private fun attemptOf(detail: PodDetail): String? = detail.draftAttemptId ?: null.also {
        Faults.report("PodController", "build write without a draft attempt", mapOf("pod" to detail.id, "phase" to detail.phase.toString()))
    }

    private fun enqueue(write: Write) {
        syncCredential()
        if (closed || state.uncertain || credential() == null) return
        writes += write; state = state.copy(error = null); render(); pump()
    }
    private fun render() {
        var detail = accepted?.takeIf { it.id == state.selected }
        for (write in writes) {
            val input = write.draftPick ?: continue
            val base = detail?.takeIf { it.id == write.pod && it.draftAttemptId == write.attempt } ?: continue
            val draft = base.draft ?: continue
            val pack = draft.head?.takeIf { it.id == input.packId } ?: continue
            // A spent Librarian kept back from the pack returns to the pool.
            val kept = pack.withSpentLibrarians(input.librarians, draft.pool).cards.filter { it.id in input.keep }
            val pool = draft.pool.filterNot { it.id in input.librarians } + kept
            detail = base.copy(
                draft = draft.copy(head = draft.queuedPacks.firstOrNull(), queuedPacks = draft.queuedPacks.drop(1),
                    packsBehind = (draft.packsBehind - 1).coerceAtLeast(0), pool = pool),
                // DRF-093: a drafted basic land goes to Main's count, as the server will put it
                build = base.build?.let { PodDeckRules.withDraftPool(it, pool.map { copy -> copy.id }) { id ->
                    pool.firstOrNull { copy -> copy.id == id }?.let { copy -> base.definitions.firstOrNull { d -> d.digest == copy.definition } }
                        ?.let { d -> BasicLand.named(d.definition.name) }
                } },
                members = base.members.map { if (it.account.accountId == draft.player)
                    it.copy(packsWaiting = (it.packsWaiting - 1).coerceAtLeast(0), picksMade = it.picksMade + 1) else it })
        }
        val baseBuild = detail?.build
        if (detail != null && baseBuild != null && !detail.submitted) {
            val base = detail
            val predicted = writes.filter { it.pod == base.id && it.attempt == base.draftAttemptId }
                .fold(baseBuild) { build, write -> write.predict?.invoke(build) ?: build }
            detail = base.copy(build = predicted)
        }
        val edit = state.setup
        if (detail?.phase == PodPhase.SETUP && edit != null) {
            // DRF-177: an edited pack grid shows at once, named by its first pack's set
            val source = edit.packSets?.let { packs -> PodSource(kind = PodSourceKind.SET, setCode = packs.first(),
                setName = setName(packs.first()), boosterKind = detail.source.boosterKind.takeIf { detail.source.kind == PodSourceKind.SET },
                packSets = packs) } ?: edit.set?.podSource() ?: state.cubes.find { it.id == edit.cubeId }
                ?.let { PodSource(it.name, it.totalCopies) } ?: detail.source
            val needed = edit.settings.supply(edit.settings.seats(detail.members.size), emptyList()).needed
            detail = detail.copy(name = edit.name, settings = edit.settings, source = source,
                supply = DraftSupply(needed, if (source.kind == PodSourceKind.SET) Long.MAX_VALUE else source.totalCopies))
        }
        detail?.let { base ->
            // DRF-030: players being invited show as invited at once
            val invited = writes.filter { it.pod == base.id }.mapNotNull { it.invitee }.filter { account ->
                base.members.none { it.account.accountId == account.accountId } && base.pendingInvitations.none { it.accountId == account.accountId } }
            if (invited.isNotEmpty() && base.phase == PodPhase.SETUP) detail = base.copy(pendingInvitations = base.pendingInvitations + invited)
        }
        detail?.takeIf { it.phase == PodPhase.SETUP }?.let { base ->
            // DRF-307, DRF-308: an invitation being cancelled and a member being removed are gone at once (an account's
            // latest queued invite, cancel or removal decides)
            val latest = mutableMapOf<String, Write>()
            writes.filter { it.pod == base.id }.forEach { write -> (write.invitee?.accountId ?: write.leaving)?.let { latest[it] = write } }
            val gone = latest.filterValues { it.leaving != null }.keys
            if (gone.isNotEmpty()) detail = base.copy(members = base.members.filterNot { it.account.accountId in gone },
                pendingInvitations = base.pendingInvitations.filterNot { it.accountId in gone })
        }
        detail?.let { base ->
            val pending = writes.filter { it.pod == base.id && it.attempt == base.draftAttemptId }
            detail = base.copy(deckName = pending.lastOrNull { it.deckName != null }?.deckName ?: base.deckName,
                deckCover = pending.lastOrNull { it.deckCover != null }?.deckCover ?: base.deckCover,
                submitted = base.submitted || pending.any { it.submit })
            // DRF-164: the latest pick queue being set shows at once.
            val queue = pending.lastOrNull { it.pickQueue != null }?.pickQueue
            val view = base.limited
            if (queue != null && view != null) {
                val copies = view.board.associate { it.copy.id to it.copy }
                detail = detail?.copy(limited = view.copy(pickQueue = queue.mapNotNull(copies::get), queueCleared = null))
            }
        }
        state = state.copy(detail = detail, pending = writes.size, picking = writes.any { it.pick })
    }
    private fun applyDetail(detail: PodDetail) {
        if (state.selected != detail.id) return
        val previous = accepted
        val changed = previous?.phase != detail.phase || previous.submitted != detail.submitted ||
            podOwnDraftDone(previous) != podOwnDraftDone(detail)
        // DRF-119: the caller's own draft ending, maybe while others still draft, opens Submit
        if (previous?.id == detail.id && previous.phase == PodPhase.DRAFTING && !podOwnDraftDone(previous) && podOwnDraftDone(detail))
            AppLog.info("pod", "Pod ${detail.id.take(8)}: your own draft is done (pod ${detail.phase.name.lowercase()}); Submit opens")
        accepted = detail
        syncMarks(detail)
        syncNotes(detail)
        syncChoice(detail)
        if (buildHistory?.pod == detail.id && (detail.submitted || buildHistory?.attempt != detail.draftAttemptId)) buildHistory = null
        val tabs = podTabs(detail)
        // DRF-076: a challenge's notification asks for Games (DRF-122), which a member still drafting doesn't have yet
        openTab?.takeIf { it !in tabs }?.let { AppLog.info("pod", "Pod ${detail.id.take(8)}: ${it.name.lowercase()} asked for, " +
            "not one of its tabs now (${tabs.joinToString { tab -> tab.name.lowercase() }}): opens on ${podDefaultTab(detail).name.lowercase()}") }
        if (changed) state = state.copy(tab = openTab?.takeIf { it in tabs } ?: podDefaultTab(detail))
        openTab = null
        if (detail.phase != PodPhase.SETUP) state = state.copy(setup = null)
        seePicks(detail)
    }
    private fun syncCredential(): String? {
        val token = credential()
        if (token != lastCredential) {
            lastCredential = token
            epoch++
            // A rejected credential can disappear before the request's posted completion.
            // Fence its result, but retain ambiguous writes and their original request IDs.
            if (active) {
                refreshPending = true; listOnlyPending = false
                cubesPending = cubesPending || state.creating != null
                state = state.copy(loading = false, uncertain = writes.isNotEmpty())
            }
            active = false
        }
        return token
    }
    /** [watch]'s re-read ([why]) logged when its [list] or [detail] differs from what is shown, else counted as quiet. */
    private fun logWatched(why: String, list: PodList?, detail: PodDetail?) {
        watchFailing = null
        val listChanged = list != null && (list.pods != state.pods || list.invitations != state.invitations)
        val shown = state.detail
        val detailChanged = detail != null && (shown == null || detail.updatedAt != shown.updatedAt || detail.phase != shown.phase)
        if (!listChanged && !detailChanged) { quietReads++; return }
        val parts = listOfNotNull(
            list?.takeIf { listChanged }?.let { "list changed: ${it.pods.size} pods (" +
                it.pods.joinToString { pod -> "${pod.id} ${pod.phase} ${pod.attention} ${pod.packsWaiting} waiting" } +
                "), ${it.invitations.size} invitations" },
            detail?.takeIf { detailChanged }?.let { "pod ${it.id} changed: ${shown?.phase ?: "none"} → ${it.phase}, " +
                "updated ${shown?.updatedAt ?: "–"} → ${it.updatedAt}, ${it.members.size} members" })
        AppLog.info("pods", "Re-read ($why, after $quietReads quiet ones): ${parts.joinToString("; ")}")
        quietReads = 0
    }
    private fun pump() {
        val token = syncCredential()
        if (closed || active || state.uncertain || token == null) return
        val write = writes.firstOrNull()
        val read = write == null && refreshPending
        val readCubes = cubesPending
        if (write == null && !read && !readCubes) return
        active = true
        val requested = read && refreshRequested
        val watched = watchReason.takeIf { read }
        // LOB-270: a list-only re-read leaves the open pod's detail alone
        val listOnly = read && listOnlyPending
        if (read) { refreshPending = false; refreshRequested = false; watchReason = null; listOnlyPending = false }
        cubesPending = false
        val generation = epoch; val selected = state.selected.takeUnless { listOnly }
        // Nothing shown yet: ride out a short outage on the loading indicator instead of failing fast.
        val firstLoad = read && (if (selected != null) state.detail == null else !state.loaded)
        val readDelays = if (firstLoad) firstLoadRetryDelays else quickRetryDelays
        val previousError = state.error
        state = state.copy(loading = true)
        worker.executeSuspending {
            fun current() = !closed && generation == epoch && credential() == token
            fun complete(): Boolean {
                // Never reset a newer request when an older completion arrives late.
                if (closed || generation != epoch) return false
                syncCredential()
                if (generation != epoch) return false
                active = false
                state = state.copy(loading = false)
                return true
            }
            try {
                val result = run {
                    var detail: PodDetail? = null
                    if (write != null) {
                        detail = serviceRetry(wait, ::current) { write.send(token) }
                        // Even mutation responses are followed by a fresh authorized read.
                        val id = detail?.id ?: write.pod
                        if (id != null) try { detail = serviceRetry(wait, ::current) { api.detail(token, id) } }
                        catch (failure: PodFailure) { if (failure.code != "not_found") throw failure else detail = null }
                    } else if (read && selected != null) {
                        try { detail = serviceRetry(wait, ::current, readDelays) { api.detail(token, selected) } }
                        catch (failure: PodFailure) { if (failure.code != "not_found") throw failure }
                    }
                    val list = if (read || write != null) serviceRetry(wait, ::current, readDelays) { api.list(token) } else null
                    val sources = if (readCubes) {
                        val all = linkedMapOf<String, CubeSummary>(); val cursors = mutableSetOf<String>(); var after: String? = null
                        do {
                            val page = serviceRetry(wait, ::current) { cubes.listCubes(token, after) }
                            page.cubes.forEach { all[it.id] = it }; after = page.next
                            if (after != null && !cursors.add(after)) throw PodFailure("invalid_response")
                        } while (after != null)
                        all.values.toList()
                    } else null
                    Triple(detail, list, sources)
                }
                post { if (complete()) {
                    quietFailures.succeeded()
                    // A queued refresh must not erase a newer source-preparation failure.
                    state = state.copy(loading = false, unreachable = false, error = state.error.takeUnless { it == previousError })
                    if (write != null) {
                        writes.removeAt(0)
                        // DRF-181, DRF-122: the server released the pod's challenges waiting for this deck; the lobby counts
                        // them acceptable at once
                        if (write.submit) {
                            AppLog.info("pods", "Pod ${write.pod?.take(8)}: deck submit confirmed")
                            write.pod?.let { onDeckSubmitted?.invoke(it) }
                        }
                        if (write.setupRevision == state.setup?.revision) state = state.copy(setup = null)
                        state = state.copy(confirmation = null)
                        // Leaving a pod closes it, not another pod opened while the request was retried (open())
                        if (write.exit && (state.selected == null || state.selected == write.pod)) {
                            accepted = null; state = state.copy(selected = null, detail = null, setup = null)
                        }
                        val created = result.first
                        if (write.select && created != null) {
                            // Creation leaves the form live too. Carry edits made in flight into setup.
                            val newer = write.createdFrom?.let { sent -> state.creating?.takeIf { it != sent } }
                            state = state.copy(selected = created.id, creating = null, setup = newer?.let {
                                PodSetupEdit(it.name, it.settings,
                                    cubeId = it.cubeId.takeIf { id -> id != write.createdFrom?.cubeId },
                                    set = it.set.takeIf { set -> set != write.createdFrom?.set },
                                    revision = ++editRevision)
                            })
                        }
                    }
                    if (watched != null) logWatched(watched, result.second, result.first)
                    result.second?.let { state = state.copy(pods = it.pods, invitations = it.invitations, loaded = true) }
                    result.third?.let { state = state.copy(cubes = it, cubesLoaded = true) }
                    result.first?.let(::applyDetail)
                    if ((read || write != null && !write.exit) && selected != null && result.first == null && state.selected == selected) {
                        accepted = null; state = state.copy(selected = null, setup = null, notice = state.notice ?: "This pod is no longer available.")
                    }
                    render(); pump()
                } }
            } catch (failure: Exception) {
                post { if (complete()) {
                    if (watched != null) {
                        val cause = (failure as? PodFailure)?.code ?: simpleClassName(failure)
                        if (watchFailing != cause) AppLog.info("pods", "Re-read failed ($watched): $cause")
                        watchFailing = cause
                    }
                    if (write == null && !requested && !firstLoad && transientServiceFailure(failure)) {
                        // An automatic refresh of shown data: keep it and let the next poll retry. A write the player made
                        // meanwhile (a pick, a setting) goes out now, not at the next poll (DRF-068).
                        state = state.copy(unreachable = quietFailures.failed())
                        if (readCubes) cubesPending = true
                        render()
                        sendQueuedAfterFailedRead(failure)
                        return@post
                    }
                    val uncertain = write != null && (transientServiceFailure(failure) || (failure as? PodFailure)?.code == "invalid_response")
                    if (write != null && !uncertain) {
                        writes.removeAt(0)
                        // Later queued picks depend on this head having been accepted. Restore the
                        // authoritative queue instead of sending them out of order after a rejection.
                        if (write.draftPick != null) {
                            writes.removeAll { it.draftPick != null && it.pod == write.pod && it.attempt == write.attempt }
                            // The head comes back; its marks may be saved again.
                            synchronized(marksLock) { pickedPacks.removeAll { it.pod == write.pod && it.attempt == write.attempt } }
                        }
                        if (write.setupRevision != null) {
                            // Later full-settings snapshots depend on this rejected edit; drop them too.
                            writes.removeAll { it.pod == write.pod && it.setupRevision != null }
                            if (state.selected == write.pod) state = state.copy(setup = null)
                        }
                        if (write.leaving != null) {
                            // DRF-307, DRF-308: the refused cancel or removal's row comes back with the reason; the next
                            // re-read shows what changed meanwhile (the draft started, the invitation was answered)
                            AppLog.info("pods", "Pod ${write.pod}: cancelling or removing ${write.leaving} refused: " +
                                ((failure as? PodFailure)?.code ?: simpleClassName(failure)))
                        }
                    }
                    if ((failure as? PodFailure)?.code in listOf("draft_attempt_expired", "not_drafting", "not_found", "deck_submitted")) {
                        writes.clear(); refreshPending = true; listOnlyPending = false
                    }
                    state = state.copy(loading = false, uncertain = uncertain,
                        error = if (write?.draftPick != null && !uncertain) "Pick rejected."
                            else if (write?.setupRevision != null && !uncertain) "Settings not saved."
                            else if (write?.leaving != null && !uncertain) podLeavingError(failure) else podError(failure))
                    if (readCubes) cubesPending = true
                    render()
                    // Do not spin on failing reads. Explicit retry or the next visibility tick retries; only a write the
                    // player queued during the read goes out now.
                    if (write != null && !uncertain) pump() else if (write == null) sendQueuedAfterFailedRead(failure)
                } }
            }
        }
    }
    /** After a failed read: the writes queued behind it are sent at once (they report their own failure), never left for
     * the next re-read, which may be 10 s away or, with the screen gone, never. */
    private fun sendQueuedAfterFailedRead(failure: Exception) {
        val next = writes.firstOrNull() ?: return
        AppLog.info("pods", "A read failed (${failureKind(failure)}) with ${writes.size} write(s) queued behind it; " +
            "sending ${if (next.draftPick != null) "the pick of pack ${next.draftPick.packId}" else "the next one"} now")
        pump()
    }
    override fun close() { closed = true; clear(); worker.execute { api.close(); cubes.close() }; worker.shutdown(); filters.close() }
}

/** DRF-035 (owner, 2026-11-23): two seats at least, the creator alone with bots too ([podSoloWarning]). */
fun podCanStart(detail: PodDetail) = detail.phase == PodPhase.SETUP && detail.settings.seats(detail.members.size) >= 2 &&
    detail.settings.validate(detail.settings.seats(detail.members.size)).isEmpty() && detail.supply.sufficient

/** DRF-296 (owner, 2026-11-23): setup's warning under its members while the creator is the only member, with bots and no
 * invitation pending: bots play no games (DRF-301). Null otherwise. [settings]: as setup shows them. */
fun podSoloWarning(detail: PodDetail, settings: DraftSettings = detail.settings): String? =
    if (detail.phase == PodPhase.SETUP && detail.members.size == 1 && detail.pendingInvitations.isEmpty() && settings.bots > 0)
        "No one to play against: bots only draft, so this pod plays no games." else null

/**
 * Why Start (too many members) or auto-start (too many members plus invitations) is not offered for this engine's
 * player limit (DRF-035, DRF-036); null within the limit.
 */
fun podPlayerLimitText(detail: PodDetail): String? {
    val most = detail.settings.mode.players.last
    val name = podModeName(detail.settings.mode)
    val members = detail.members.size
    val invited = members + detail.pendingInvitations.size
    // DRF-150, DRF-163: bot seats count as players
    val bots = detail.settings.bots
    val with = if (bots > 0) ", with $bots ${if (bots == 1) "bot" else "bots"}" else ""
    return when {
        members + bots > most -> "$name takes at most $most players; $members have joined$with."
        detail.pendingInvitations.isNotEmpty() && !detail.autoStart && invited + bots > most ->
            "$name takes at most $most players; $invited are joined or invited$with."
        else -> null
    }
}

/** Turn-based engines have one turn at a time, so "Your pick" has no pack count (Rochester counts its packs). */
fun podStatus(pod: PodSummary): String = when (pod.attention) {
    PodAttention.YOUR_PICK -> if (pod.mode.limited && pod.mode != DraftMode.ROCHESTER || pod.mode == DraftMode.ARENA) "Your pick"
        else "Your pick · ${podPackCount(pod.packsWaiting)}"
    PodAttention.BUILD -> "Build your deck"
    // DRF-119: a deck submitted while others still draft reads "Deck submitted" too
    PodAttention.NONE -> when {
        pod.phase == PodPhase.SETUP -> "Setup"
        pod.submitted || pod.phase == PodPhase.DRAFTED -> "Deck submitted"
        else -> "Drafting"
    }
}
fun podMemberStatus(member: PodMember, phase: PodPhase, mode: DraftMode = DraftMode.BOOSTER): String = when {
    member.submitted -> "submitted"
    phase == PodPhase.SETUP -> "accepted"
    // DRF-119: done early, building while others still draft
    member.building -> "building"
    (mode == DraftMode.GRID || mode.limited || mode == DraftMode.ARENA) && phase == PodPhase.DRAFTING -> if (member.picking) "picking" else "waiting"
    member.packsWaiting > 0 -> "picking · ${podPackCount(member.packsWaiting)}"
    phase == PodPhase.DRAFTED || member.building -> "building"
    else -> "waiting"
}
fun podPackCount(count: Int) = "$count ${if (count == 1) "pack" else "packs"}"
fun podConfirmationText(action: PodConfirmation, detail: PodDetail): String = when (action) {
    PodConfirmation.DESTROY -> "Destroy this pod for everyone?"
    PodConfirmation.LEAVE -> if (detail.phase == PodPhase.DRAFTING)
        "This cancels the draft for all ${detail.members.count { !it.bot }} players and discards all picks." else "Leave this pod?"
    PodConfirmation.CANCEL -> "Discard all picks and return to setup?"
    PodConfirmation.SUBMIT -> "Submit and lock your deck? Main, Side and basics cannot be changed afterwards."
    PodConfirmation.START -> "Start the draft now with the ${detail.members.size} accepted members? " +
        "${podPendingCount(detail.pendingInvitations.size)} will be cancelled."
}
private fun podPendingCount(count: Int) = if (count == 1) "The pending invitation" else "The $count pending invitations"
/** The creator's Start control while invitations are pending: arm, or show progress and cancel. */
fun podAutoStartLabel(detail: PodDetail): String =
    if (detail.autoStart) "Starts when ${detail.pendingInvitations.size} more accept · Cancel" else "Start when everyone accepts"
fun podAutoStartOffText(off: PodAutoStartOff, mode: DraftMode = DraftMode.BOOSTER): String = when (off.reason) {
    "declined" -> "${off.account?.username ?: "An invitee"} declined; auto-start is off"
    "too_many_players" -> "Too many players for ${podModeName(mode)} (at most ${mode.players.last}); auto-start is off"
    "too_many_members" -> "Could not start automatically: too many members for ${podModeName(mode)}. Auto-start is off"
    "not_enough_members" -> "Could not start automatically: not enough members. Auto-start is off"
    "invalid_settings" -> "Could not start automatically: the settings do not fit the members. Auto-start is off"
    "insufficient_supply" -> "Could not start automatically: the source does not have enough cards. Auto-start is off"
    "librarian_definition_unavailable", "invalid_definition" -> "Could not start automatically: Librarian unavailable. Auto-start is off"
    else -> "Could not start automatically (${off.reason}). Auto-start is off"
}
/** DRF-307, DRF-308: why the creator's cancel of an invitation or removal of a member was refused. */
fun podLeavingError(failure: Exception): String = when ((failure as? PodFailure)?.code) {
    "not_setup" -> "The draft has already started."
    "invitation_not_found" -> "That invitation is no longer pending."
    "member_not_found" -> "That player is no longer a member of this pod."
    "creator_cannot_be_removed" -> "The pod's creator can't be removed."
    else -> podError(failure)
}
private fun podError(failure: Exception): String = when ((failure as? PodFailure)?.code) {
    "invalid_settings" -> "Invalid settings."
    "librarian_definition_unavailable" -> "Librarian unavailable."
    "insufficient_supply" -> "The source cube does not have enough cards."
    "too_many_members" -> "Too many members for this draft mode."
    "not_your_turn", "stale_turn", "wrong_pile", "wrong_table", "unknown_card", "empty_pile", "cannot_pass" ->
        "That move is no longer possible; the draft has moved on."
    "too_many_players" -> "Too many players are joined or invited for this draft mode."
    "main_too_small" -> "Main must contain at least 40 cards including basics."
    "sideboard_limit" -> "Move surplus sideboard cards to Maybe before submitting."
    "not_found" -> "This pod is no longer available."
    "automatum_unsupported" -> AUTOMATUM_SOURCE_BLOCKED
    else -> "Could not complete the pod request (${(failure as? PodFailure)?.code ?: "connection"}). Retry to check the outcome."
}
