package org.asyncttwiz.protocol

import kotlinx.serialization.Serializable

/**
 * The pack grid (multiset drafting, DRF-177): which set each pack of a set pod comes from. One row per round and one cell
 * per pack of that round, sized by the pod's settings; the grid read row by row is each player's packs in the order they
 * are opened (Grid: its grids, Sealed: its boosters), the same set for every player.
 *
 * Pods and presets keep it as that list, normalized ([normalize]): never longer than the grid, trailing repeats dropped,
 * so a pod of one set is just `[code]`; a cell past the list's end takes its last set ([cells]). Settings changes only
 * resize it: a grid that grows repeats the last set, one that shrinks drops its last packs.
 *
 * In a chaos pod ([DraftSettings.chaos]) the same list is the pool: each set once, in no pack's order ([ChaosPacks]).
 */
object PodPackGrid {
    /** The longest list a pod or preset sends: Arena's most picks, a row each (DRF-286, DRF-281); Grid's most grids is 60 (DRF-023). */
    const val MAX_PACKS = ArenaEngine.MAX_PICKS
    /** The most sets a chaos pool holds: more than there are draft sets. */
    const val MAX_POOL = 500

    /**
     * The grid's row lengths: Booster one row per round of open packs; Grid one per round of open grids; Rochester one per
     * pack each player opens; Winston, Winchester and Sealed one row of every pack (their packs are all opened at once).
     * Null when the mode takes one set for the whole pod (Rotisserie opens boosters until its pool is full).
     */
    fun rows(settings: DraftSettings): List<Int>? = when (settings.mode) {
        DraftMode.BOOSTER, DraftMode.GLIMPSE, DraftMode.CUSTOM_BOOSTER -> chunks(settings.packsPerPlayer, settings.packsOpenAtOnce)
        DraftMode.GRID -> chunks(settings.grids, settings.gridsOpenAtOnce)
        DraftMode.ROCHESTER -> List(settings.packsPerPlayer.coerceAtLeast(1)) { 1 }
        // DRF-286: a row per pick, the set its offers come from
        DraftMode.ARENA -> List(settings.packsPerPlayer.coerceAtLeast(1)) { 1 }
        DraftMode.WINSTON, DraftMode.WINCHESTER, DraftMode.SEALED -> listOf(settings.packsPerPlayer.coerceAtLeast(1))
        DraftMode.ROTISSERIE -> null
    }

    private fun chunks(total: Int, size: Int): List<Int> {
        val count = total.coerceAtLeast(1)
        val width = size.coerceIn(1, count)
        return List((count + width - 1) / width) { minOf(width, count - it * width) }
    }

    /** How many cells the grid has (1 without a grid). */
    fun count(settings: DraftSettings): Int = rows(settings)?.sum() ?: 1

    /** Each cell's set, the grid read row by row: [packSets] cut to the grid, or carried on with its last set. */
    fun cells(packSets: List<String>, settings: DraftSettings): List<String> {
        require(packSets.isNotEmpty()) { "No sets" }
        return List(count(settings)) { packSets.getOrElse(it) { packSets.last() } }
    }

    /** The stored form of [packSets] for [settings]: cut to the grid, trailing repeats dropped; a chaos pool: each set once. */
    fun normalize(packSets: List<String>, settings: DraftSettings): List<String> {
        if (settings.chaos) return packSets.distinct()
        val cells = cells(packSets, settings).toMutableList()
        while (cells.size > 1 && cells[cells.size - 1] == cells[cells.size - 2]) cells.removeAt(cells.lastIndex)
        return cells
    }

    /** Whether the packs come from more than one set. */
    fun mixed(packSets: List<String>): Boolean = packSets.distinct().size > 1

    /** The cell index of [row]'s pack [column] (both zero-based). */
    fun index(settings: DraftSettings, row: Int, column: Int): Int = rows(settings).orEmpty().take(row).sum() + column

    /** Cell [index] (the grid read row by row) set to [code]. */
    fun setCell(packSets: List<String>, settings: DraftSettings, index: Int, code: String): List<String> =
        set(packSets, settings, setOf(index), code)

    /** Every pack of round [row] set to [code] (a row label, "Round 2"). */
    fun setRow(packSets: List<String>, settings: DraftSettings, row: Int, code: String): List<String> {
        val rows = rows(settings) ?: return listOf(code)
        if (row !in rows.indices) return normalize(packSets, settings)
        val start = rows.take(row).sum()
        return set(packSets, settings, (start until start + rows[row]).toSet(), code)
    }

    /** Pack [column] of every round set to [code] (a column label, "Pack 1"); rounds without that pack are left alone. */
    fun setColumn(packSets: List<String>, settings: DraftSettings, column: Int, code: String): List<String> {
        val rows = rows(settings) ?: return listOf(code)
        var start = 0
        val indices = rows.mapNotNull { length -> (start + column).takeIf { column in 0 until length }.also { start += length } }
        return set(packSets, settings, indices.toSet(), code)
    }

    private fun set(packSets: List<String>, settings: DraftSettings, indices: Set<Int>, code: String): List<String> =
        normalize(cells(packSets, settings).mapIndexed { index, set -> if (index in indices) code else set }, settings)

    /**
     * The set of each pack an engine deals, in its order, for [players]: Booster, Rochester, Winston and Winchester deal
     * every player's first pack, then every player's second (pack i is each player's pack i / players); Sealed deals each
     * player's boosters together (booster i % boosters); Grid one per grid. Rotisserie has one set.
     */
    fun packSets(packSets: List<String>, settings: DraftSettings, players: Int): List<String> {
        val cells = cells(packSets, settings)
        return when (settings.mode) {
            DraftMode.GRID -> cells
            DraftMode.ROTISSERIE -> cells
            // Arena: each pick's set, the same for every player
            DraftMode.ARENA -> cells
            DraftMode.SEALED -> List(players * settings.packsPerPlayer) { cells[it % settings.packsPerPlayer] }
            else -> List(players * settings.packsPerPlayer) { cells[it / players] }
        }
    }

    /** Whether [packSets] is a list of set codes a pod or preset may send: a pack grid, or a pool with [chaos]. */
    fun valid(packSets: List<String>, chaos: Boolean = false): Boolean =
        packSets.size in 1..(if (chaos) MAX_POOL else MAX_PACKS) && packSets.all(PodPresetValidation::setCode)
}

/** Chaos draft (owner 2027-01-01): which set of the pool each pack comes from, drawn by the server when the draft starts. */
object ChaosPacks {
    /** Whether a pool of [pool] sets has one for each of a player's packs, so No repeats can be on. */
    fun canAvoidRepeats(settings: DraftSettings, pool: Int): Boolean = pool >= PodPackGrid.count(settings)

    /** Whether the draft repeats no set among one player's packs: as chosen, and only when the pool has enough sets. */
    fun noRepeats(settings: DraftSettings, pool: Int): Boolean = settings.noRepeats && canAvoidRepeats(settings, pool)

    /**
     * The set of each pack an engine deals, in its order ([PodPackGrid.packSets]'s), for [players] seats, drawn from [pool]
     * with [seed]. Everyone's packs of one number come from different sets while the pool has enough of them (as few
     * sharing as possible otherwise); with [noRepeats] no player gets a set twice. Grid's grids are everyone's, so they
     * are dealt as one player's packs.
     */
    fun deal(pool: List<String>, settings: DraftSettings, players: Int, seed: String): List<String> {
        require(pool.isNotEmpty() && pool.distinct().size == pool.size) { "Invalid pool" }
        val count = PodPackGrid.count(settings)
        val seats = if (settings.mode == DraftMode.GRID) 1 else players
        val once = noRepeats(settings, pool.size)
        val words = RandomV1.Words(seed, "chaos-v1")
        fun <T> shuffled(values: List<T>): List<T> {
            val result = values.toMutableList()
            for (i in result.lastIndex downTo 1) {
                val j = RandomV1.sample(i + 1, words::next)
                val value = result[i]; result[i] = result[j]; result[j] = value
            }
            return result
        }
        // Seats in groups of the pool's size (the last one filled up with seats nobody has): each pack number gives a
        // group every set of the pool once. Without repeats a seat never gets a set it had, which always works out: with
        // r packs dealt, each seat may still get pool - r sets and each set go to pool - r seats.
        val rows = List(count) { mutableListOf<String>() }
        repeat((seats + pool.size - 1) / pool.size) {
            val had = List(pool.size) { mutableSetOf<String>() }
            for (row in rows) {
                val given = if (!once) shuffled(pool) else {
                    val seatOf = mutableMapOf<String, Int>()
                    val wanted = pool.indices.map { seat -> shuffled(pool.filter { it !in had[seat] }) }
                    fun place(seat: Int, tried: MutableSet<String>): Boolean = wanted[seat].any { code ->
                        tried.add(code) && (seatOf[code]?.let { place(it, tried) } != false) && run { seatOf[code] = seat; true }
                    }
                    for (seat in shuffled(pool.indices.toList())) check(place(seat, mutableSetOf())) { "No set left for a pack" }
                    val sets = seatOf.entries.associate { (code, seat) -> seat to code }
                    pool.indices.map(sets::getValue)
                }
                given.forEachIndexed { seat, code -> had[seat] += code }
                row += given
            }
        }
        return if (settings.mode == DraftMode.SEALED) List(seats * count) { rows[it % count][it / count] }
            else List(seats * count) { rows[it / seats][it % seats] }
    }
}

/** What a chaos pod drafts in brief: "Chaos · 12 sets" (DRF-344). */
fun chaosLabel(pool: Int): String = "Chaos · $pool ${if (pool == 1) "set" else "sets"}"

/** A set of a chaos pod's pool as the pod keeps it: its name and its booster [recipe]'s name (null: approximate packs). */
@Serializable data class PodPoolSet(val code: String, val name: String, val recipe: String? = null)

/**
 * A set pod's source, server-only: the pack grid read row by row ([packs], normalized as [PodPackGrid.normalize]) and the
 * snapshot of every set it names, each kept when it was chosen. The engines build each pack from its own set.
 *
 * A chaos pod's [packs] are its pool, described by [pool], and its draft's start fills in [dealt] ([ChaosPacks.deal]). The
 * pod never stores a chaos pod's [sets] (the pool may be every set): the engines get the dealt ones at the start.
 */
@Serializable data class SetPackSources(val packs: List<String>, val sets: List<SetSourceSnapshot>,
    val pool: List<PodPoolSet> = emptyList(), val dealt: List<String> = emptyList()) {
    /** Set [code]'s snapshot. */
    fun set(code: String): SetSourceSnapshot = sets.first { it.setCode == code }

    /** The set the pod's first pack comes from: what a pod of one set is named by. */
    val first: SetSourceSnapshot get() = set(packs.first())

    /** Set [code]'s name. */
    fun name(code: String): String = pool.firstOrNull { it.code == code }?.name ?: set(code).setName

    /** The name of set [code]'s booster recipe, null without one. */
    fun recipe(code: String): String? = pool.firstOrNull { it.code == code }.let { if (it != null) it.recipe else set(code).recipe?.name }

    /** The set of each pack an engine deals, in its order ([PodPackGrid.packSets]): a chaos draft's as they were drawn. */
    fun packSets(settings: DraftSettings, players: Int): List<String> =
        dealt.ifEmpty { PodPackGrid.packSets(packs, settings, players) }

    companion object {
        /** One set for every pack. */
        fun of(set: SetSourceSnapshot) = SetPackSources(listOf(set.setCode), listOf(set))
    }
}
