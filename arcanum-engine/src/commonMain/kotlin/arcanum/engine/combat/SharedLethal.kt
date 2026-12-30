package arcanum.engine.combat

import arcanum.api.Mechanic
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Assignment
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef

// cr 51
/**
 * Lethal damage several attackers assign together (CR 702.19b, c, 510.1e): what is checked is the total assignment of a player's creatures, not each
 * one's alone, so a creature may trample over a blocker (or a planeswalker) that others still to be asked give lethal damage. They are asked one after
 * another: an assignment stands when those left ([Helper]) can still make it legal, and theirs then have to ([completes]).
 */
internal object SharedLethal {
    /** An attacker still to assign [amount] of damage: to its [blockers], or to the [walker] it attacks once they all have lethal damage; cr 58: or all of it to
     * the planeswalker it attacks "as though it weren't blocked" ([direct]). */
    class Helper(val amount: Int, val blockers: List<ObjectId>, val walker: ObjectId?, val deathtouch: Boolean, val direct: ObjectId? = null)

    /** The attackers among [later] whose damage [by] assigns. */
    fun helpers(snap: Snapshot, later: List<ObjectId>, by: PlayerId): List<Helper> =
        later.filter { Combat.assigner(snap, it) == by }.mapNotNull { id -> helper(snap, id, Combat.amount(snap, id)) }

    fun helper(snap: Snapshot, id: ObjectId, amount: Int): Helper? {
        val attack = snap.state.combat!!.attackers.firstOrNull { it.id == id }?.takeIf { amount > 0 } ?: return null
        val blockers = Combat.blockersOf(snap, attack)
        val attacked = (attack.target as? TargetRef.Object)?.id
            ?.takeIf { !attack.targetRemoved && Combat.stillAttackable(snap, attack.target) && Combat.isWalker(snap, it) }
        val asUnblocked = Combat.has(snap, id, Mechanic.AssignsDamageAsThoughUnblocked)
        val walker = attacked?.takeIf { !attack.blocked || Combat.trample(snap, id) || asUnblocked && blockers.isEmpty() }
        return Helper(amount, blockers, walker, Combat.has(snap, id, Mechanic.Deathtouch), attacked?.takeIf { asUnblocked && blockers.isNotEmpty() })
            .takeIf { blockers.isNotEmpty() || walker != null }
    }

    /** Whether [assigned], of [by]'s attackers, is legal once [helpers] have assigned theirs: each blocker and planeswalker one of them tramples over
     * has lethal damage. */
    fun completes(snap: Snapshot, assigned: List<Assignment>, helpers: List<Helper>, by: PlayerId): Boolean = needs(snap, assigned, by).let { needs ->
        needs.isEmpty() || cover(snap, needs, assigned, helpers) != null }

    /** The least damage [source] has to assign to [target] itself for it to have what it needs as a [blocker], as the attacked planeswalker ([walker])
     * or as both ([Combat.Need]), with all [helpers] may add. */
    fun least(snap: Snapshot, source: ObjectId, target: ObjectId, assigned: List<Assignment>, helpers: List<Helper>, blocker: Boolean = true, walker: Boolean = false): Int {
        val open = Combat.need(snap, target, assigned.filter { it.source != source }, blocker, walker)
        val deathtouch = Combat.has(snap, source, Mechanic.Deathtouch)
        val lethal = open.from(deathtouch)
        if (lethal == 0 || helpers.none { target in it.blockers || target == it.walker || target == it.direct }) return lethal
        fun enough(n: Int) = n >= lethal || cover(snap, mapOf(target to open.after(n, deathtouch)), assigned, helpers) != null
        var low = 0
        var high = lethal
        while (low < high) { val n = (low + high) / 2; if (enough(n)) high = n else low = n + 1 }
        return low
    }

    /** What [source] has to assign to whom for what is [assigned] to stand, when [helpers] do what they can (one way to do it); empty: nothing. */
    fun owed(snap: Snapshot, source: ObjectId, amount: Int, assigned: List<Assignment>, helpers: List<Helper>, by: PlayerId): Map<ObjectId, Int> {
        val needs = needs(snap, assigned, by)
        if (needs.isEmpty()) return emptyMap()
        return cover(snap, needs, assigned, helpers + listOfNotNull(helper(snap, source, amount)))?.getOrNull(helpers.size).orEmpty()
    }

    /** What the creatures and planeswalkers trampled over by [assigned], of [by]'s attackers, still need for lethal damage. */
    private fun needs(snap: Snapshot, assigned: List<Assignment>, by: PlayerId): Map<ObjectId, Combat.Need> {
        val over = LinkedHashSet<ObjectId>()
        val walkers = LinkedHashSet<ObjectId>()
        assigned.filter { it.amount > 0 }.groupBy { it.source }.forEach { (source, shares) ->
            val attack = snap.state.combat!!.attackers.firstOrNull { it.id == source }?.takeIf { Combat.assigner(snap, source) == by } ?: return@forEach
            val blockers = Combat.blockersOf(snap, attack)
            val beyond = shares.map { it.target }.filter { t -> blockers.none { TargetRef.Object(it) == t } }
            if (beyond.isEmpty()) return@forEach
            // "as though it weren't blocked" (CR 510.1c): its blockers need none
            val asUnblocked = Combat.has(snap, source, Mechanic.AssignsDamageAsThoughUnblocked) &&
                Combat.unblockedTargets(snap, attack).let { open -> shares.all { it.target in open } }
            if (!asUnblocked) over += blockers
            Combat.trampledWalker(snap, attack)?.takeIf { w -> beyond.any { it != TargetRef.Object(w) } }?.let { walkers += it }
        }
        return (over + walkers).associateWith { Combat.need(snap, it, assigned, blocker = it in over, walker = it in walkers) }.filterValues { it.amount > 0 }
    }

    /** What the blocker [id] still needs for lethal damage beyond what is [assigned]. */
    private fun lethal(snap: Snapshot, id: ObjectId, assigned: List<Assignment>): Int = Combat.need(snap, id, assigned, blocker = true, walker = false).lethal

    /** How [helpers] give each of [needs] what it needs: what each of them assigns to whom, in their order; null: they can't. */
    private fun cover(snap: Snapshot, needs: Map<ObjectId, Combat.Need>, assigned: List<Assignment>, helpers: List<Helper>): List<Map<ObjectId, Int>>? {
        // Blocked, it reaches the planeswalker only once its own blockers have lethal damage too (CR 702.19c); of very many such, those with the most to spare
        val through = helpers.indices.filter { i -> helpers[i].let { it.blockers.isNotEmpty() && it.walker != null && it.walker in needs } }
            .sortedByDescending { i -> helpers[i].amount - helpers[i].blockers.sumOf { lethal(snap, it, assigned) } }.take(MOST_THROUGH)
        // cr 58: or it assigns all of it to the planeswalker "as though it weren't blocked", whatever its blockers have
        val direct = helpers.indices.filter { i -> helpers[i].direct.let { it != null && it in needs } }.take(MOST_THROUGH)
        for (mask in 0 until (1 shl through.size)) for (past in 0 until (1 shl direct.size)) {
            val going = through.filterIndexed { bit, _ -> mask and (1 shl bit) != 0 }
            val unblocked = direct.filterIndexed { bit, _ -> past and (1 shl bit) != 0 }
            if (going.any { it in unblocked }) continue
            // (cr 53: such a blocker that is the planeswalker attacked too may need both, lethal damage and its loyalty)
            val all = needs + going.flatMap { helpers[it].blockers }.distinct().filter { needs[it].let { n -> n == null || n.lethal == 0 } }
                .associateWith { Combat.Need(lethal(snap, it, assigned), needs[it]?.loyalty ?: 0) }.filterValues { it.amount > 0 }
            val sources = helpers.mapIndexed { i, h -> Source(i, h.amount, if (i in unblocked) listOf(h.direct!!)
                else h.blockers + listOfNotNull(h.walker.takeIf { h.blockers.isEmpty() || i in going }), h.deathtouch) }
            divide(all, sources)?.let { found -> return helpers.indices.map { found[it].orEmpty() } }
        }
        return null
    }

    private class Source(val index: Int, val amount: Int, val reach: List<ObjectId>, val deathtouch: Boolean)

    /** Any damage from a source with deathtouch is lethal to a creature (CR 702.2c): tried for each creature that needs more; the rest adds up. */
    private fun divide(needs: Map<ObjectId, Combat.Need>, sources: List<Source>): Map<Int, Map<ObjectId, Int>>? {
        val target = needs.keys.firstOrNull { t -> needs.getValue(t).let { it.lethal > 1 && it.lethal > it.loyalty } && sources.any { it.deathtouch && it.amount > 0 && t in it.reach } }
            ?: return addUp(needs.mapValues { it.value.amount }, sources)
        val left = needs.getValue(target).after(1, deathtouch = true)
        for (one in sources) {
            if (!one.deathtouch || one.amount == 0 || target !in one.reach) continue
            divide(if (left.amount > 0) needs + (target to left) else needs - target, sources.map { if (it === one) Source(it.index, it.amount - 1, it.reach, true) else it })
                ?.let { found -> return found + (one.index to found[one.index].orEmpty().let { given -> given + (target to (given[target] ?: 0) + 1) }) }
        }
        return divide(needs, sources.map { if (it.deathtouch) Source(it.index, it.amount, it.reach - target, true) else it })
    }

    /** [needs] met from [sources] by moving damage between what they reach as long as it gets more of it met (a maximum flow); the last ones give only what
     * those before them can't. */
    private fun addUp(needs: Map<ObjectId, Int>, sources: List<Source>): Map<Int, Map<ObjectId, Int>>? {
        val left = sources.associateTo(HashMap()) { it.index to it.amount }
        val given = sources.associate { it.index to LinkedHashMap<ObjectId, Int>() }
        fun supply(target: ObjectId, wanted: Int, seen: MutableSet<Int>, among: List<Source>): Int {
            var got = 0
            for (s in among) {
                if (got == wanted) break
                if (target !in s.reach || !seen.add(s.index)) continue
                val own = given.getValue(s.index)
                var more = minOf(left.getValue(s.index), wanted - got)
                left[s.index] = left.getValue(s.index) - more
                for (other in own.keys.toList()) {
                    if (got + more == wanted) break
                    if (other == target) continue
                    val moved = supply(other, minOf(own.getValue(other), wanted - got - more), seen, among)
                    own[other] = own.getValue(other) - moved
                    more += moved
                }
                own[target] = (own[target] ?: 0) + more
                got += more
            }
            return got
        }
        val missing = LinkedHashMap(needs)
        for (count in 1..sources.size) for (target in needs.keys) while (missing.getValue(target) > 0) {
            val got = supply(target, missing.getValue(target), mutableSetOf(), sources.take(count))
            if (got == 0) break
            missing[target] = missing.getValue(target) - got
        }
        return if (missing.values.any { it > 0 }) null else given
    }

    private const val MOST_THROUGH = 10
}
