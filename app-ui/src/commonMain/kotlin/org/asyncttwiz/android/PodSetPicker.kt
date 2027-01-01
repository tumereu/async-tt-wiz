package org.asyncttwiz.android

import androidx.compose.runtime.*
import org.asyncttwiz.protocol.*
import arcanum.parser.OracleParser
import org.asyncttwiz.storage.*
import org.asyncttwiz.appui.ExecutorService

/** The draft sets of the card records with their support marks (SYS-082). Blocking: the picker's worker only. */
fun interface PodSetRepository {
    fun sets(): List<DraftableSet>
}

/** The device's card records as the pickers' set list. */
class StoredPodSets(private val repository: () -> CardCatalog) : PodSetRepository {
    override fun sets() = repository().draftableSets()
}

/** A draft set chosen as a pod's source: the server builds its packs from its card catalog (DRF-169). */
data class PodSetChoice(val code: String, val name: String)

fun PodSetChoice.podSource() = PodSource(kind = PodSourceKind.SET, setCode = code, setName = name, packSets = listOf(code))

/** A set's support as a list's (LOB-115's icon and hold): its unsupported cards (DRF-161), from the card catalog's marks. */
fun DraftableSet.support(): CardListSupport =
    CardListSupport(OracleParser.VERSION, unsupported, arcanum.engine.CardSupport.SUPPORT_VERSION)

/** Which packs of the pack grid (DRF-178) a set is being chosen for: one cell, a round's row or a pack's column. */
sealed interface PodPackTarget {
    /** The cell of round [row]'s pack [column] (zero-based), [index] in the grid read row by row. */
    data class Cell(val index: Int, val row: Int, val column: Int) : PodPackTarget
    /** Every pack of round [row] (a row label). */
    data class Row(val row: Int) : PodPackTarget
    /** Pack [column] of every round (a column label). */
    data class Column(val column: Int) : PodPackTarget
}

/** The packs [this] target names, as the set picker's title says them: "Round 2 · Pack 1", "Round 2", "Pack 1". */
fun PodPackTarget.label(settings: DraftSettings): String = when (this) {
    is PodPackTarget.Cell -> if (settings.mode == DraftMode.ARENA) podPackRowLabel(settings, row)
        else if (PodPackGrid.rows(settings)?.size == 1) podPackColumnLabel(column)
        else "${podPackRowLabel(settings, row)} · ${podPackColumnLabel(column)}"
    is PodPackTarget.Row -> podPackRowLabel(settings, row)
    is PodPackTarget.Column -> podPackColumnLabel(column)
}
/** A row label: "Round 2"; a grid of one row (Sealed, Winston, Winchester) reads "All packs". */
fun podPackRowLabel(settings: DraftSettings, row: Int) = when {
    // DRF-286: Arena's rows are its picks
    settings.mode == DraftMode.ARENA -> "Pick ${row + 1}"
    PodPackGrid.rows(settings)?.size == 1 -> "All packs"
    else -> "Round ${row + 1}"
}
/** A column label: "Pack 1". */
fun podPackColumnLabel(column: Int) = "Pack ${column + 1}"

/** [packSets] with [target]'s packs set to [code] (DRF-178). */
fun PodPackTarget.apply(packSets: List<String>, settings: DraftSettings, code: String): List<String> = when (this) {
    is PodPackTarget.Cell -> PodPackGrid.setCell(packSets, settings, index, code)
    is PodPackTarget.Row -> PodPackGrid.setRow(packSets, settings, row, code)
    is PodPackTarget.Column -> PodPackGrid.setColumn(packSets, settings, column, code)
}

data class PodSetPickerState(
    val open: Boolean = false, val sets: List<DraftableSet> = emptyList(), val query: String = "",
    val loaded: Boolean = false, val busy: Boolean = false, val error: String? = null,
    /** The pack grid's packs the set is chosen for (DRF-178); null: the whole pod's source. */
    val target: PodPackTarget? = null,
    /** DRF-344: the sets of the chaos pool being chosen, when the list chooses several; null: it chooses one. */
    val pool: Set<String>? = null,
) {
    /** A set's Automatum support (DRF-161), null when the card records don't list it. */
    fun support(code: String?): CardListSupport? = sets.firstOrNull { it.code == code }?.support()

    /** Set [code] of the card records, if they list it. */
    fun set(code: String): DraftableSet? = sets.firstOrNull { it.code == code }

    /** DRF-344: whether every set the search shows that can be drafted is in the pool: what All would take out of it. */
    val allChosen: Boolean get() = filtered.filter { it.automatum }.let { shown -> shown.isNotEmpty() && shown.all { it.code in pool.orEmpty() } }

    val filtered get() = sets.filter { set ->
        set.releaseDate <= isoDateToday(AppClock.clock()) && query.trim().let { it.isEmpty() || set.name.contains(it, true) ||
            set.code.contains(it, true) || set.releaseDate.contains(it, true) }
    }.sortedWith(compareByDescending<DraftableSet> { it.releaseDate }.thenBy { it.name }.thenBy { it.code })
}

/**
 * The Sets tab of a pod's source picker (DRF-088): the draft sets of the card records, newest first, each with its symbol
 * (DRF-176). A set Automatum can't play every card of (the card catalog's marks, DRF-088) is greyed and can't be
 * chosen; a chosen set goes to the pod by its code ([selected], with the pack grid's packs it was chosen for, DRF-178).
 */
class PodSetPickerController(private val repository: PodSetRepository?, private val worker: ExecutorService,
    private val post: (() -> Unit) -> Unit, private val pooled: (List<PodSetChoice>) -> Unit = {}, private val selected: (PodSetChoice, PodPackTarget?) -> Unit) {
    var state by mutableStateOf(PodSetPickerState())
        private set
    private var generation = 0L

    /** Opens the list for the whole pod's source, or for [target]'s packs of the pack grid. */
    fun open(target: PodPackTarget? = null) {
        if (state.open) return
        AppLog.info("sets", "Set list opened for ${target ?: "the source"}")
        state = state.copy(open = true, query = "", error = null, target = target, pool = null)
        load()
    }
    /** DRF-344: opens the list for the chaos pool, [chosen] its sets so far. */
    fun openPool(chosen: List<String>) {
        if (state.open) return
        AppLog.info("sets", "Set list opened for the chaos pool: $chosen")
        state = state.copy(open = true, query = "", error = null, target = null, pool = chosen.filter { it.isNotEmpty() }.toSet())
        load()
    }
    /** DRF-344: takes set [code] into the pool or out of it. */
    private fun togglePool(code: String, pool: Set<String>) { state = state.copy(pool = if (code in pool) pool - code else pool + code) }
    /** DRF-344: All: every set the search shows into the pool, or out of it when they all are in it. */
    fun toggleAll() {
        val pool = state.pool ?: return
        val shown = state.filtered.filter { it.automatum }.map { it.code }
        AppLog.info("sets", "Chaos pool: all ${shown.size} sets shown ${if (state.allChosen) "out" else "in"} (search \"${state.query}\")")
        state = state.copy(pool = if (state.allChosen) pool - shown.toSet() else pool + shown)
    }
    /** DRF-344: the chosen sets become the pool, in the list's order; nothing without one. */
    fun confirmPool() {
        val pool = state.pool ?: return
        val chosen = state.copy(query = "").filtered.filter { it.automatum && it.code in pool }.map { PodSetChoice(it.code, it.name) }
        if (chosen.isEmpty()) return
        dismiss()
        pooled(chosen)
    }
    fun dismiss() { generation++; state = state.copy(open = false, busy = false, error = null, target = null, pool = null) }
    fun clear() { dismiss(); state = PodSetPickerState() }
    fun query(value: String) { state = state.copy(query = value) }
    fun retry() { if (!state.busy) load() }

    /** Reads the sets (for a chosen source's warning sign and the pack grid's symbols too, DRF-161) when they aren't read yet. */
    fun loadSupport() { if (!state.loaded && !state.busy) load() }

    private fun load() {
        val source = repository ?: return
        val current = ++generation
        state = state.copy(busy = true, error = null)
        worker.execute {
            val sets = runCatching { source.sets() }
                .onSuccess { sets -> AppLog.info("sets", "${sets.size} draft sets, ${sets.count { it.automatum }} Automatum can play, " +
                    "${sets.count { it.keyrune.isNotEmpty() }} with a symbol code") }
                .onFailure { AppLog.warn("sets", "Reading the draft sets failed", it) }
            post {
                if (current != generation) return@post
                state = sets.fold({ state.copy(sets = it, loaded = true, busy = false) },
                    { state.copy(busy = false, error = "Could not load the sets.") })
            }
        }
    }

    /** Chooses set [code] (the chaos pool: in or out, DRF-344) when Automatum can play every card of it; an unsupported set
     * can't be chosen (DRF-088). */
    fun choose(code: String) {
        val set = state.sets.firstOrNull { it.code == code } ?: return
        if (!set.automatum) { AppLog.info("sets", "$code not chosen: Automatum can't play ${set.unsupported.size} of its cards"); return }
        state.pool?.let { togglePool(code, it); return }
        val target = state.target
        AppLog.info("sets", "$code (${set.name}) chosen for ${target ?: "the source"}")
        dismiss()
        selected(PodSetChoice(set.code, set.name), target)
    }

    /** A preset's set, by its code: chosen without showing the list, reported like a picked set. */
    fun load(code: String, name: String) {
        dismiss()
        selected(PodSetChoice(code, name), null)
    }
}
