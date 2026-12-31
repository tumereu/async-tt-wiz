package arcanum.engine.action

import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.engine.casting.SlotOf
import arcanum.engine.casting.Targets
import arcanum.engine.query.Evaluator
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlinx.serialization.json.Json

// jou chunk 05
/**
 * Whether the targets chosen for the first of [slots] leave enough legal ones for the rest (CR 601.2c, 603.3d, 700.2b): a slot may be about the targets of an earlier
 * one ("target permanent an opponent controls that shares a card type with it", "target creature that player controls") or must differ from them ("another target
 * creature"). A target after which a later slot can't be filled isn't a legal choice, and with none the ability is removed or the mode can't be chosen.
 *
 * [options]: every legal target of a slot (for one of several players) given the targets chosen for the others, as it reads them ([Targets.others]); [evaluator]:
 * reads a filter with them.
 * Boards may be large, so only slots that others read are searched, what a slot asks whatever was chosen before is looked up once, and a search too long to
 * finish takes the targets as good (they are checked as they come).
 */
internal class LaterTargets(
    private val slots: List<SlotOf>,
    private val playersFor: (PlayerFilter) -> List<PlayerId>,
    private val options: (SlotOf, PlayerId?, Map<String, List<TargetRef>>) -> List<TargetRef>,
    private val evaluator: (PlayerId?, Map<String, List<TargetRef>>) -> Evaluator,
) {
    /** One choice of targets: [of], for [player] when it has targets for each of several. [read]: a later one is about its targets or differs from them. */
    private class Turn(val of: SlotOf, val player: PlayerId?, val lastOfSlot: Boolean, val read: Boolean)

    private val turns: List<Turn> = slots.flatMapIndexed { i, s ->
        val read = slots.drop(i + 1).any { Targets.readsTargetsOf(it, s) }
        s.slot.perPlayer?.let { f -> playersFor(f).let { all -> all.mapIndexed { n, p -> Turn(s, p, n == all.lastIndex, read) } } } ?: listOf(Turn(s, null, true, read))
    }

    /** A slot's targets whatever is chosen before it, with the part of its filter that reads earlier targets left out, and that part. */
    private class Wide(val refs: List<TargetRef>, val reading: List<ObjectFilter>)
    private val wide = mutableMapOf<Int, Wide?>()
    private var budget = 0

    /** Whether every slot can have its targets, chosen together (CR 603.3d, 700.2b). */
    fun canAllBeChosen(): Boolean { budget = SEARCH; return completes(0, emptyMap()) }

    /** Whether the slots after [slot] (or its next players after [player]) can still have their targets with [chosen]. */
    fun leavesEnough(slot: SlotOf, player: PlayerId?, chosen: Map<String, List<TargetRef>>): Boolean {
        budget = SEARCH
        return completes(1 + turns.indexOfFirst { it.of.key == slot.key && it.player == player }, chosen)
    }

    /**
     * Those of [among], the legal targets of [slot] (for [player]) after [chosen], that are part of a choice of [min] to [max] of them which leaves enough for the
     * later slots, and the fewest such a choice may have.
     */
    fun leavingEnough(slot: SlotOf, player: PlayerId?, chosen: Map<String, List<TargetRef>>, among: List<TargetRef>, min: Int, max: Int?): Pair<List<TargetRef>, Int> {
        val at = turns.indexOfFirst { it.of.key == slot.key && it.player == player }
        if (at < 0 || !turns[at].read) return among to min
        budget = SEARCH
        val before = chosen[slot.key].orEmpty()
        val e = evaluator(player, Targets.others(slot, slots, chosen))
        fun works(group: List<TargetRef>) = Targeting.groupRefusal(slot.slot, group, e) == null && completes(at + 1, chosen + (slot.key to before + group))
        var least = if (min <= 0 && works(emptyList())) 0 else Int.MAX_VALUE
        val top = minOf(max ?: among.size, among.size)
        val left = among.toMutableSet()
        for (size in maxOf(min, 1)..top) {
            if (left.isEmpty()) break
            for (ref in among) {
                if (ref !in left) continue
                if (groups(among.filter { it != ref }, size - 1).any { more -> spent() || works(listOf(ref) + more) }) { left -= ref; least = minOf(least, size) }
            }
        }
        return among.filter { it !in left } to if (least == Int.MAX_VALUE) min else least
    }

    /** Whether the choices from the [at]th on can all be made after [chosen]. */
    private fun completes(at: Int, chosen: Map<String, List<TargetRef>>): Boolean {
        val turn = turns.getOrNull(at) ?: return true
        val slot = turn.of.slot
        val seen = Targets.others(turn.of, slots, chosen)
        val e = evaluator(turn.player, seen)
        val min = e.value(slot.min)
        val max = Targeting.maxTargets(slot, e)
        if (max != null && min > max) return false
        val before = chosen[turn.of.key].orEmpty()
        val among = optionsAt(at, turn, seen, e)
        if (!turn.read) {
            // CR 601.2c, 603.3d: a player with nothing to choose gets no target, but one of them must
            if (turn.player != null && among.none()) return !(turn.lastOfSlot && min > 0 && before.isEmpty()) && completes(at + 1, chosen)
            val enough = if (min <= 0) true else if (!Targeting.limitsEachOther(slot)) among.take(min).count() == min else Targeting.possible(slot, among.toList(), min, e)
            return enough && completes(at + 1, if (turn.player == null) chosen else chosen + (turn.of.key to before + among.take(1)))
        }
        val all = among.toList()
        if (turn.player != null && all.isEmpty()) return !(turn.lastOfSlot && min > 0 && before.isEmpty()) && completes(at + 1, chosen)
        return (min..minOf(max ?: all.size, all.size)).any { size -> groups(all, size).any { group ->
            spent() || Targeting.groupRefusal(slot, group, e) == null && completes(at + 1, chosen + (turn.of.key to before + group))
        } }
    }

    /** The legal targets of the [at]th choice with the others' as it reads them ([seen]), looked up as they are needed. */
    private fun optionsAt(at: Int, turn: Turn, seen: Map<String, List<TargetRef>>, e: Evaluator): Sequence<TargetRef> {
        if (at !in wide) wide[at] = split(turn)
        val w = wide[at] ?: return options(turn.of, turn.player, seen).asSequence()
        val taken = turn.of.slot.distinctFrom.flatMap { seen[it].orEmpty() }.toSet()
        return w.refs.asSequence().filter { ref -> ref !in taken && w.reading.all { ref is TargetRef.Object && e.matches(it, ref.id) } }
    }

    /** [turn]'s slot told apart into what reads earlier targets and the rest; null when it can't be ("target creature [player] controls" as one part). */
    private fun split(turn: Turn): Wide? {
        val slot = turn.of.slot
        val earlier = slots.takeWhile { it.key != turn.of.key }
        fun plain(s: TargetSlot) = Wide(options(turn.of.copy(slot = s.copy(distinctFrom = emptyList())), turn.player, emptyMap()), emptyList())
        fun about(written: String) = earlier.any { Targets.isAbout(written, it.slot.name) || Targets.isAbout(written, it.key) }
        if (!about(Targets.written(slot))) return plain(slot)
        val parts = ((slot.what as? TargetKind.Objects)?.filter as? ObjectFilter.And)?.all ?: return null
        val (reading, rest) = parts.partition { about(Json.encodeToString(ObjectFilter.serializer(), it)) }
        // Only what says nothing of where to look (CR 109.2) and nothing else of the slot can be left for later
        val apart = rest.isNotEmpty() && reading.isNotEmpty() && reading.all {
            it is ObjectFilter.Shares || it is ObjectFilter.ControlledBy || it is ObjectFilter.OwnedBy || it is ObjectFilter.ManaValue || it is ObjectFilter.SameNameAs
        }
        return if (apart) Wide(plain(slot.copy(what = TargetKind.Objects(ObjectFilter.And(rest)))).refs, reading) else null
    }

    private fun spent(): Boolean = budget-- <= 0

    /** Every group of [size] of [all]. */
    private fun groups(all: List<TargetRef>, size: Int, from: Int = 0): Sequence<List<TargetRef>> = sequence {
        if (size == 0) yield(emptyList()) else for (i in from..all.size - size) for (rest in groups(all, size - 1, i + 1)) yield(listOf(all[i]) + rest)
    }

    companion object {
        private const val SEARCH = 2_000

        // jou sweep
        /**
         * The most of the [available] modes of [instructions], up to [max], whose targets can be chosen together, as [fit] says of some of them (CR 700.2a, b): [max] itself unless
         * a mode's targets must differ from another's or are about them ("Each mode must target a different player" with fewer players than modes).
         */
        fun mostModes(instructions: arcanum.api.Instructions, available: List<Int>, max: Int, fit: (List<Int>) -> Boolean): Int {
            val top = minOf(max, available.size)
            if (instructions.modes?.repeatable == true || top < 2) return max
            val slots = available.map { i -> instructions.modes!!.options[i].instructions.targets.map { SlotOf(it.name, it, i) } }
            val apart = slots.indices.none { i -> slots.indices.any { j -> i != j && slots[i].any { a -> slots[j].any { b -> b.slot.name in a.slot.distinctFrom || a.slot.name != b.slot.name &&
                slots[i].none { it.slot.name == b.slot.name } && Targets.readsTargetsOf(a, b) } } } }
            if (apart) return max
            fun some(size: Int, from: Int = 0): Sequence<List<Int>> = sequence {
                if (size == 0) yield(emptyList()) else for (i in from..available.size - size) for (rest in some(size - 1, i + 1)) yield(listOf(available[i]) + rest)
            }
            return (top downTo 1).firstOrNull { size -> some(size).any(fit) } ?: 0
        }
    }
}
