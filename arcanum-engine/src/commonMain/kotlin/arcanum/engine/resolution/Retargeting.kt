package arcanum.engine.resolution

import arcanum.engine.action.Act
import arcanum.engine.action.Asker
import arcanum.engine.action.Targeting
import arcanum.engine.casting.SlotOf
import arcanum.engine.casting.Targets
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.TargetRef

/**
 * cr 42: other targets for [item], a spell or ability on the Stack, or a copy of one about to be put there (CR 115.7, 707.10c).
 * Every target it has may change: each chosen mode's, though two modes call theirs the same (CR 700.2d); one chosen for each of several players
 * (CR 601.2c); and the one a keyword gives a spell, an Aura spell's or a mutating creature spell's ([Targeting.slotsOf]). They are judged for
 * [controller], each with the others as they are by then, and only the final set counts (CR 115.7e). [allowed]: those of the legal targets the
 * effect allows ("The new targets can't be you or a permanent you control"). cr 40: [judged]: the game they are judged in, for a new copy one with it
 * on the Stack already ([withCopy]): what it may target is asked of the copy, with its controller and exceptions, not of what it copies (CR 702.16k).
 */
internal class Retargeting(
    private val act: Act,
    private val item: StackItem,
    private val controller: PlayerId,
    private val judged: Act = act,
    private val allowed: (List<TargetRef>) -> List<TargetRef> = { it },
) {
    companion object {
        /** [act]'s game with [copy] put on top of the Stack, to judge targets in; the game itself stays as it is. */
        fun withCopy(act: Act, copy: StackItem): Act =
            Act(Recorder(act.state.deepCopy(), act.view(), act.recorder.prefs), Asker.NONE).also { it.record(Change.StackItemAdded(copy, it.state.stack.size, listOf(Meaning.Copied))) }
    }

    /** Targets by the key of their slot, and the player each of a per-player slot's is for ([StackItem.targetPlayers]). */
    data class Chosen(val targets: Map<String, List<TargetRef>>, val players: Map<String, List<PlayerId>>) {
        fun player(key: String, place: Int): PlayerId? = players[key]?.getOrNull(place)

        /** With [new], each target with the player it is for, at the [places] of slot [key] (a place left over is dropped). */
        fun with(key: String, places: List<Int>, new: List<Pair<TargetRef, PlayerId?>>): Chosen {
            val next = targets.getValue(key).mapIndexedNotNull { i, ref -> if (i in places) new.getOrNull(places.indexOf(i)) else ref to player(key, i) }
            return Chosen(targets + (key to next.map { it.first }), if (key !in players) players else players + (key to next.mapNotNull { it.second }))
        }
    }

    /** The targets it has. */
    val current = Chosen(item.targets, item.targetPlayers)

    private val self: ObjectId = item.id
    private val source = Resolution.selfOf(item)
    private val slots = Targeting.slotsOf(judged, item)

    /** The slots it has targets for, in the order they were chosen. */
    private val targeted: List<SlotOf> = item.targets.filterValues { it.isNotEmpty() }.keys.mapNotNull { key -> slots.firstOrNull { it.key == key } }

    /** "Choose new targets" (CR 115.7d): slot by slot, where another target could be chosen, [chooser] says whether to and which. Any
     * target may stay, even an illegal one, but not one the change made illegal; without a legal set at the end all stay as they were. */
    fun chooseNew(chooser: PlayerId, asking: ObjectId, question: String): Chosen {
        var now = current
        for (of in targeted) {
            val changes = parts(of).mapNotNull { mayBecome(of, it, now) }
            if (changes.isEmpty()) continue
            if (changes.any { it.isEmpty() }) return current
            if (!act.yesNo(chooser, asking, question)) continue
            for (places in parts(of)) {
                val options = mayBecome(of, places, now) ?: continue
                if (options.isEmpty()) return current
                now = choose(chooser, asking, of, places, options, now)
            }
        }
        return if (refused(now)) current else now
    }

    /** "You may choose new targets for the copy" (CR 707.10c): as [chooseNew], but [chooser] says once, for the copy, whether to (owner, 2026-12-25), and then
     * chooses its targets one slot after another as a cast's are, the present ones among them. Asked only when some target of it could be another. */
    fun chooseNewForCopy(chooser: PlayerId, asking: ObjectId, question: String): Chosen {
        val places = targeted.flatMap { of -> parts(of).map { of to it } }
        val changeable = places.count { (of, at) -> mayBecome(of, at, current) != null }
        if (changeable == 0 || !act.yesNo(chooser, asking, question)) return current
        var now = current
        for ((of, at) in places) {
            // A target asked about together with others stays by being chosen again, one illegal already too
            val options = mayBecome(of, at, now, stays = changeable > 1 || now != current) ?: continue
            if (options.isEmpty()) return current
            now = choose(chooser, asking, of, at, options, now)
        }
        return if (refused(now)) current else now
    }

    /** "Change the target(s)" (CR 115.7a): each to another legal target; if they can't all be changed, none is. */
    fun changeAll(chooser: PlayerId, asking: ObjectId): Chosen {
        var now = current
        for (of in targeted) for (places in parts(of)) {
            val chosen = places.map { now.targets.getValue(of.key)[it] }
            val options = legal(of, places, now).filterKeys { it !in chosen }
            if (!possible(of, places, options, now)) return current
            now = choose(chooser, asking, of, places, options, now)
        }
        return if (refused(now)) current else now
    }

    /** "Change a target of … to [fixed]" (CR 115.7b): one target, [chooser]'s choice among those [fixed] could take; none when there is none. */
    fun changeOneTo(fixed: TargetRef, chooser: PlayerId, asking: ObjectId): Chosen {
        val changes = targeted.flatMap { of ->
            val refs = current.targets.getValue(of.key)
            if (fixed in refs) emptyList() else refs.mapIndexedNotNull { i, ref ->
                forPlayers(of, listOf(i), current).map { p -> current.with(of.key, listOf(i), listOf(fixed to p)) }.firstOrNull { !refused(it) }?.let { ref to it }
            }
        }
        val refs = changes.map { it.first }.distinct()
        val ref = act.chooseOne(chooser, asking, Decision.Targets.CHANGED_TARGET, refs) ?: return current
        // The same object targeted in several places: the first of them (one change either way)
        return changes.first { it.first == ref }.second
    }

    /** mh2: "reselect the targets at random" (CR 115.7d): the host picks each, a die with a side for each legal target; with too few of those an illegal
     * one stays. */
    fun atRandom(chooser: PlayerId, asking: ObjectId): Chosen {
        var now = current
        for (of in targeted) for (places in parts(of)) {
            val legal = legal(of, places, now)
            val stay = places.map { current.targets.getValue(of.key)[it] to current.player(of.key, it) }.filter { it.first !in legal }
            val options = legal.toList().toMutableList()
            val picked = List(minOf(places.size, options.size)) {
                options.removeAt((act.random(chooser, asking, RandomKind.Die(options.size, 1)) as Answer.DieRolls).results.single() - 1)
            }
            now = now.with(of.key, places, picked + stay)
        }
        return now
    }

    /** Every target [ref] (CR 707.10d, e), or null when it isn't a legal one for each instance of the word "target". */
    fun allOn(ref: TargetRef): Chosen? {
        var now = current.takeIf { targeted.isNotEmpty() } ?: return null
        for (of in targeted) {
            val whose = parts(of).map { places ->
                forPlayers(of, places, current).filter { isTarget(of, ref, it, now) }.ifEmpty { return null }.first()
            }
            now = now.with(of.key, now.targets.getValue(of.key).indices.toList(), listOf(ref to whose.first()))
        }
        return now
    }

    // ---- One slot's targets

    /** The places of [of]'s targets chosen together: all of them, or each player's. */
    private fun parts(of: SlotOf): List<List<Int>> = current.targets.getValue(of.key).indices.groupBy { current.player(of.key, it) }.values.toList()

    /** Who the targets at [places] of [of] may be for: nobody in particular (null), or the player they were chosen for; when that player isn't one of
     * "each opponent" any more, as another player controls the spell now or its copy, one of those who are and have no target (CR 601.2c, 115.7d). */
    private fun forPlayers(of: SlotOf, places: List<Int>, now: Chosen): List<PlayerId?> {
        val filter = of.slot.perPlayer ?: return listOf(null)
        val e = evaluator(of, now)
        val all = judged.state.playersFrom(controller).filter { e.matches(filter, it) }
        val theirs = now.player(of.key, places.first())
        if (theirs != null && theirs in all) return listOf(theirs)
        val others = now.players[of.key].orEmpty().filterIndexed { i, _ -> i !in places }
        return all.filter { it !in others }
    }

    /** The legal targets for the [places] of [of] with the other targets as they are [now], each with the player it would be for; not one another place
     * of the same word "target" has (CR 115.3). */
    private fun legal(of: SlotOf, places: List<Int>, now: Chosen): Map<TargetRef, PlayerId?> {
        val elsewhere = now.targets.getValue(of.key).filterIndexed { i, _ -> i !in places }
        val legal = LinkedHashMap<TargetRef, PlayerId?>()
        forPlayers(of, places, now).forEach { p ->
            allowed(Targeting.options(judged, of.slot, controller, source, names(of, now), others(of, now), self, item, slotPlayer = p))
                .forEach { if (it !in elsewhere && it !in legal) legal[it] = p }
        }
        return legal
    }

    /**
     * cr 05: what the targets at [places] of [of] may become when new ones are chosen (CR 115.7d, 707.10c): null when nothing can change there (no
     * question); nothing when a target the change made illegal ("another target" now the same, "that player" another) can't be replaced; else the
     * legal targets, and in a slot of several targets those that were illegal already, which may stay. A single target stays by
     * declining, unless it [stays] by being chosen again.
     */
    private fun mayBecome(of: SlotOf, places: List<Int>, now: Chosen, stays: Boolean = false): Map<TargetRef, PlayerId?>? {
        val refs = now.targets.getValue(of.key)
        val legal = legal(of, places, now)
        val lost = places.filter { isLegal(of, it, current) && !isLegal(of, it, now) }
        if (lost.isEmpty() && legal.keys.all { ref -> places.any { refs[it] == ref } }) return null
        val differs = differs(of, now)
        val keep = if (refs.size < 2 && !stays) emptyList() else places.filter { it !in lost && refs[it] !in legal && refs[it] !in differs }
        val options = keep.associate { refs[it] to now.player(of.key, it) } + legal
        return if (possible(of, places, options, now)) options else if (lost.isNotEmpty()) emptyMap() else null
    }

    private fun possible(of: SlotOf, places: List<Int>, options: Map<TargetRef, PlayerId?>, now: Chosen): Boolean =
        Targeting.possible(of.slot, options.keys.toList(), places.size, evaluator(of, now, now.player(of.key, places.first())))

    /** mkm fixes: within the slot's limits on each other, as when first chosen (CR 601.2c); asked as while casting: a mode's or a player's own. */
    private fun choose(chooser: PlayerId, asking: ObjectId, of: SlotOf, places: List<Int>, options: Map<TargetRef, PlayerId?>, now: Chosen): Chosen {
        val player = options.values.distinct().singleOrNull()
        val picked = Targeting.choose(act, chooser, asking, of.slot, options.keys.toList(), places.size, places.size, evaluator(of, now, player),
            key = of.key + (player?.let { ":$it" } ?: ""))
        return now.with(of.key, places, picked.map { it to options[it] })
    }

    // ---- The final set (CR 115.7e)

    /** Whether the targets can't be what they are [now] (CR 115.7d, e): the same twice for one word "target" (CR 115.3), a limit of a slot on its
     * targets broken, a new target that isn't legal, or an old one that only the change made illegal. */
    private fun refused(now: Chosen): Boolean = targeted.any { of ->
        val refs = now.targets.getValue(of.key)
        val before = current.targets.getValue(of.key)
        refs.distinct().size != refs.size ||
            refs.indices.groupBy { now.player(of.key, it) }.any { (p, places) -> Targeting.groupRefusal(of.slot, places.map { refs[it] }, evaluator(of, now, p)) != null } ||
            refs.indices.any { i -> !isLegal(of, i, now) && before.indexOf(refs[i]).let { it < 0 || isLegal(of, it, current) } }
    }

    /** Whether the target at [place] of [of] is legal with the others as they are [now]. */
    private fun isLegal(of: SlotOf, place: Int, now: Chosen): Boolean = isTarget(of, now.targets.getValue(of.key)[place], now.player(of.key, place), now)

    /** Whether [ref] would be a legal target of [of], for [player] in a per-player slot, with the others as they are [now], as it is checked on resolution
     * (CR 608.2b); it can't be the spell or ability itself (CR 115.5) or what it must differ from ("another target"). */
    private fun isTarget(of: SlotOf, ref: TargetRef, player: PlayerId?, now: Chosen): Boolean = (ref as? TargetRef.Object)?.id != self && ref !in differs(of, now) &&
        Targeting.legal(judged, of.slot, ref, controller, source, names(of, now), item, player)

    // ---- What a slot reads of the others

    private fun others(of: SlotOf, now: Chosen): Map<String, List<TargetRef>> = Targets.others(of, slots, now.targets)

    /** The targets [of] must differ from ("another target", CR 601.2c). */
    private fun differs(of: SlotOf, now: Chosen): List<TargetRef> = others(of, now).let { others -> of.slot.distinctFrom.flatMap { others[it].orEmpty() } }

    private fun names(of: SlotOf, now: Chosen): Bindings = others(of, now).entries.fold(item.names) { names, (key, refs) -> names.with(key, NamedValue.Targets(refs)) }

    private fun evaluator(of: SlotOf, now: Chosen, player: PlayerId? = null): Evaluator =
        judged.evaluator(Context(controller, source, names(of, now), slotPlayer = player, event = item.event, stackItem = item))
}
