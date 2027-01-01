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
        /** The most sets of targets [leadingOn] tries for one choice. */
        private const val SEARCH = 1_000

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
            val options = leadingOn(of, places, legal(of, places, now).filterKeys { it !in chosen }, now, mustChange = true)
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
                forPlayers(of, listOf(i), current).map { p -> current.with(of.key, listOf(i), listOf(fixed to p)) }.firstOrNull { !refused(it) }?.let { Triple(ref, of, it) }
            }
        }
        val refs = changes.map { it.first }.distinct()
        val ref = act.chooseOne(chooser, asking, Decision.Targets.CHANGED_TARGET, refs) ?: return current
        // cr 45, CR 115.3, 115.7b: the same object chosen for several instances of the word "target": which of those targets changes, by what the text does to each
        val places = changes.filter { it.first == ref }
        if (places.size == 1) return places.single().third
        val texts = places.map { (_, of) -> of.sentence() }
        val named = texts.mapIndexed { i, text -> if (text != null && texts.count { it == text } == 1) text else listOfNotNull("Target ${i + 1}", text).joinToString(": ") }
        val chosen = act.chooseOption(chooser, asking, named, text = Decision.Targets.WHICH_PLACE)
        return places[named.indexOf(chosen).coerceAtLeast(0)].third
    }

    // cr 45
    /** The sentence of the text of [item], or of its mode, that this slot's target is in; null when it isn't known where it is. */
    private fun SlotOf.sentence(): String? {
        val span = slot.span ?: return null
        val instructions = arcanum.engine.action.Replacements.instructionsOf(item.ability) ?: return null
        val text = when {
            modePosition != null -> item.modes.getOrNull(modePosition)?.let { instructions.modes?.options?.getOrNull(it)?.text }
            else -> when (val a = item.ability) {
                is arcanum.api.Ability.Spell -> a.text
                is arcanum.api.Ability.Activated -> a.text
                is arcanum.api.Ability.Triggered -> a.text
                else -> null
            }
        }?.takeIf { span.end <= it.length } ?: return null
        val from = maxOf(text.lastIndexOf(". ", span.start).let { if (it < 0) 0 else it + 2 }, text.lastIndexOf('\n', span.start) + 1)
        val to = listOf(text.indexOf(". ", span.end).let { if (it < 0) text.length else it + 1 }, text.indexOf('\n', span.end).let { if (it < 0) text.length else it }).min()
        return text.substring(from, to).trim().takeIf { it.isNotEmpty() }
    }

    /** mh2: "reselect the targets at random" (CR 115.7d): the host picks each, a die with a side for each legal target; with too few of those an illegal
     * one stays. jou fixes, CR 601.2c: a side only for those that go with the ones picked before and leave the later ones a legal choice, if any do. */
    fun atRandom(chooser: PlayerId, asking: ObjectId): Chosen {
        var now = current
        for (of in targeted) for (places in parts(of)) {
            val legal = legal(of, places, now)
            // cr 45, CR 115.7f: one that stays keeps its place, and with it its share of a divided amount
            val stay = places.filter { current.targets.getValue(of.key)[it] !in legal }.takeLast((places.size - legal.size).coerceAtLeast(0))
            val moving = places - stay.toSet()
            val picked = mutableListOf<TargetRef>()
            repeat(moving.size) {
                val fitting = leadingOn(of, moving, legal, now, picked = picked, together = true) - picked.toSet()
                val options = fitting.ifEmpty { legal - picked.toSet() }.keys.toList()
                picked += options[(act.random(chooser, asking, RandomKind.Die(options.size, 1)) as Answer.DieRolls).results.single() - 1]
            }
            now = now.with(of.key, moving, picked.map { it to legal[it] })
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
        val could = legal(of, places, now)
        val legal = leadingOn(of, places, could, now)
        val lost = places.filter { isLegal(of, it, current) && !isLegal(of, it, now) }
        if (lost.isEmpty() && legal.keys.all { ref -> places.any { refs[it] == ref } }) return null
        val differs = differs(of, now)
        val keep = if (refs.size < 2 && !stays) emptyList() else places.filter { it !in lost && refs[it] !in could && refs[it] !in differs }
        val options = keep.associate { refs[it] to now.player(of.key, it) } + legal
        return if (possible(of, places, options, now)) options else if (lost.isNotEmpty()) emptyMap() else null
    }

    // jou sweep
    /**
     * Those of [options] for the [places] of [of] after which the targets chosen later can still make a legal set (CR 115.7d, e, 707.10c), as when a spell is cast
     * ([arcanum.engine.action.LaterTargets]): each of them staying, unless it [mustChange], or becoming another. Only where a later one is about these or must differ from them; a
     * search too long to finish takes an option as good (the final set is checked, [refused]). [picked]: those picked for some of the places already;
     * [together]: also where only the limits of [of] on its own targets decide ("two target creatures controlled by the same player").
     */
    private fun leadingOn(of: SlotOf, places: List<Int>, options: Map<TargetRef, PlayerId?>, now: Chosen, mustChange: Boolean = false,
                          picked: List<TargetRef> = emptyList(), together: Boolean = false): Map<TargetRef, PlayerId?> {
        val later = targeted.drop(targeted.indexOfFirst { it.key == of.key } + 1)
        if (later.none { Targets.readsTargetsOf(it, of) } && !(together && Targeting.limitsEachOther(of.slot))) return options
        val turns = (parts(of).dropWhile { part -> part.none { it in places } }.drop(1).map { of to it }) + later.flatMap { slot -> parts(slot).map { slot to it } }
        var budget = SEARCH
        fun groups(all: List<TargetRef>, size: Int, from: Int = 0): Sequence<List<TargetRef>> = sequence {
            if (size == 0) yield(emptyList()) else for (i in from..all.size - size) for (rest in groups(all, size - 1, i + 1)) yield(listOf(all[i]) + rest)
        }
        fun completes(at: Int, chosen: Chosen): Boolean {
            if (budget-- <= 0) return true
            val (slot, its) = turns.getOrNull(at) ?: return !refused(chosen)
            if (!mustChange && completes(at + 1, chosen)) return true
            val refs = its.map { chosen.targets.getValue(slot.key)[it] }
            val others = legal(slot, its, chosen).filterKeys { it !in refs || !mustChange && its.size > 1 }
            return groups(others.keys.toList(), its.size).any { group -> completes(at + 1, chosen.with(slot.key, its, group.map { it to others[it] })) }
        }
        return options.filterKeys { ref -> ref !in picked && groups(options.keys.filter { it != ref && it !in picked }, places.size - 1 - picked.size).any { more ->
            completes(0, now.with(of.key, places, (picked + ref + more).map { it to options[it] })) } }
    }

    private fun possible(of: SlotOf, places: List<Int>, options: Map<TargetRef, PlayerId?>, now: Chosen): Boolean =
        Targeting.possible(of.slot, options.keys.toList(), places.size, evaluator(of, now, now.player(of.key, places.first())))

    /** mkm fixes: within the slot's limits on each other, as when first chosen (CR 601.2c); asked as while casting: a mode's or a player's own. */
    private fun choose(chooser: PlayerId, asking: ObjectId, of: SlotOf, places: List<Int>, options: Map<TargetRef, PlayerId?>, now: Chosen): Chosen {
        val player = options.values.distinct().singleOrNull()
        val picked = Targeting.choose(act, chooser, asking, of.slot, options.keys.toList(), places.size, places.size, evaluator(of, now, player),
            key = of.key + (player?.let { ":$it" } ?: ""), amounts = shares(of, places),
            present = places.map { current.targets.getValue(of.key)[it] })
        return now.with(of.key, places, picked.map { it to options[it] })
    }

    // cr 45
    /** The amounts the targets at [places] of [of] have of a divided one, in that order, when it matters which gets which (CR 115.7f); else none. */
    private fun shares(of: SlotOf, places: List<Int>): List<Int> =
        places.mapNotNull { at -> item.divided.firstOrNull { it.slot == of.key && it.target == current.targets.getValue(of.key)[at] }?.amount }
            .takeIf { it.size == places.size && it.distinct().size > 1 }.orEmpty()

    // ---- The final set (CR 115.7e)

    /** Whether the targets can't be what they are [now] (CR 115.7d, e): the same twice for one word "target" (CR 115.3), a limit of a slot on its
     * targets broken (cr 56: by a new target, or for the unchanged ones by the change only: they may stay though they broke it already), a new target that
     * isn't legal, or an old one that only the change made illegal. */
    private fun refused(now: Chosen): Boolean = targeted.any { of ->
        val refs = now.targets.getValue(of.key)
        val before = current.targets.getValue(of.key)
        refs.distinct().size != refs.size ||
            refs.indices.groupBy { now.player(of.key, it) }.any { (p, places) ->
                val group = places.map { refs[it] }
                val stood = before.indices.filter { current.player(of.key, it) == p }.map { before[it] }
                Targeting.groupRefusal(of.slot, group, evaluator(of, now, p)) != null &&
                    (group.toSet() != stood.toSet() || Targeting.groupRefusal(of.slot, stood, evaluator(of, current, p)) == null) } ||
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
