package arcanum.engine.action

import arcanum.api.Ability
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ReplacementOption
import arcanum.engine.decision.WaitingTrigger
import arcanum.engine.query.Board
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.EffectId
import arcanum.engine.state.GameObject
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TriggerEvent
import arcanum.engine.trigger.EventMatcher
import arcanum.engine.trigger.Triggers
import arcanum.engine.view.Characteristics

/**
 * One replacement effect that could apply (CR 614): its [mechanic], whose "you" is [controller], from [source] (a static
 * ability) or [effect] (an effect object, a shield), with the [names] it uses. [own] marks a spell's or ability's own
 * replacement (CR 614.15), applied first (CR 616.1a). [key] tells it apart, so each applies once per event (CR 614.5).
 * A [prevention] effect (CR 615) takes part in the same choice of order (CR 616.1): [mechanic] then holds only its event.
 */
internal data class Replacement(
    val mechanic: Mechanic.Replacement,
    val controller: PlayerId,
    val source: ObjectId?,
    val names: Bindings,
    val effect: EffectId?,
    val own: Boolean,
    val key: String,
    val prevention: Prevention? = null,
    /** The printed text of the ability it comes from, for a choice among replacements (CR 616.1). */
    val text: String? = null,
    /** reaudit cr 10: the [arcanum.engine.view.AbilityOrigin.key] of the ability of [source] it comes from, when it is a rule in force. */
    val origin: String? = null,
    /** frf sweep: what it does once the object went where [mechanic] sends it now ("exile that card instead. If you do, …"). */
    val rest: List<arcanum.api.Step> = emptyList(),
    /** ktk fixes: what the spell or ability that created the effect it is of says about it ([arcanum.engine.state.EffectObject.text]). */
    val said: String? = null,
)

/** What a prevention effect among the replacements of a damage event prevents (CR 615, 616.1). */
internal sealed interface Prevention {
    /** All damage to [recipient] from sources [from] matches (protection, CR 702.16e). [from] is judged as the protection's own ability sees it
     * ([self]: the object whose ability gives it, its [names]: "the chosen name" of the permanent that grants it, CR 607.2d), as targeting,
     * blocking and attaching judge it. */
    data class Protection(
        val from: arcanum.api.ObjectFilter, val recipient: arcanum.engine.state.TargetRef,
        val self: arcanum.engine.state.ObjectId? = null, val names: arcanum.engine.state.Bindings = arcanum.engine.state.Bindings.EMPTY,
    ) : Prevention

    /** All damage to [recipient], and a shield counter is removed from it once for the whole damage event (CR 122.1c, 615.1). */
    data class ShieldCounter(val recipient: arcanum.engine.state.TargetRef) : Prevention

    /** All of the damage, or [each] of each such damage event; then its [additional] effect (CR 615.5), [bind] naming the damage it prevented, [perSource] for
     * the damage of each source. */
    data class Amount(val each: arcanum.api.Value?, val additional: arcanum.api.Instructions? = null, val bind: String? = null, val perSource: Boolean = false) : Prevention

    /** Up to the amount left on a shield (CR 615.7, D26), used up as it prevents; then its [additional] effect (bng: "If damage is prevented this
     * way, …", CR 615.5), [bind] naming the damage it prevented of the event. */
    data class Shield(val effect: EffectId, val redirectTo: arcanum.api.Recipients? = null, val additional: arcanum.api.Instructions? = null, val bind: String? = null) : Prevention

    /** Prevents all of the damage, whatever the amount. */
    val all: Boolean get() = this is Protection || this is ShieldCounter || (this is Amount && each == null)

    /** Does more than prevent (CR 615.5), so the order it applies in can matter. */
    val hasAdditional: Boolean get() = this is Amount && additional != null || this is Shield && additional != null || isRedirect

    /** rvr: a redirection shield ([arcanum.api.Effect.PreventDamage.redirectTo]): a replacement, not prevention (CR 614.9). */
    val isRedirect: Boolean get() = this is Shield && redirectTo != null
}

/**
 * Finding and applying replacement effects to one event (CR 614, 616). The event is proposed as the change it would be;
 * replacements whose pattern matches it ([EventMatcher], tested on the objects as they are before the event, CR
 * 614.12) apply one at a time: the event's own replacements first, then those that decide who controls an entering
 * permanent, then copy effects, then entering transformed (CR 616.1a–d); when two or more others remain and their order
 * matters, the affected player chooses (CR 616.1e) among the different ones (identical effects, two copies of one card
 * under one controller, are one option and never asked among themselves), and the rest are checked again after each
 * (CR 616.1f, D36).
 */
internal object Replacements {
    /** Every replacement effect in force now, the resolving [cause]'s own first. */
    fun candidates(act: Act, cause: Cause?): List<Replacement> {
        val own = cause?.item?.let { item ->
            // Its own names: targets, announced values and what its costs bound
            var names = item.names
            item.targets.forEach { (slot, refs) -> names = names.with(slot, arcanum.engine.state.NamedValue.Targets(refs)) }
            item.announced.forEach { (n, v) -> names = names.with(n, arcanum.engine.state.NamedValue.Number(v)) }
            // reaudit cr 13, CR 112.2: the resolving spell's, as its controller now
            val controller = arcanum.engine.resolution.Resolution.controllerOf(act, item)
            val instructions = instructionsOf(item.ability)
            fun own(r: Mechanic.Replacement, named: arcanum.engine.state.Bindings, key: String) =
                Replacement(r, controller, item.source, named, null, own = true, key = "own:${item.id}:$key", text = arcanum.engine.decision.Texts.of(item.ability))
            // cr 34, cr 54, CR 614.15, 700.2d, 702.47d: those of a chosen mode (a fused spell's half) and of a card spliced onto it read their own part's targets
            fun ofPart(replacements: List<Mechanic.Replacement>, key: String, vararg slots: Pair<List<arcanum.api.TargetSlot>, (String) -> String>): List<Replacement> {
                if (replacements.isEmpty()) return emptyList()
                val named = slots.fold(names) { all, (targets, keyOf) -> targets.fold(all) { n, slot ->
                    n.with(slot.name, arcanum.engine.state.NamedValue.Targets(item.targets[keyOf(slot.name)].orEmpty())) } }
                return replacements.mapIndexed { i, r -> own(r, named, "$key:$i") }
            }
            val parts = instructions?.let { arcanum.engine.casting.Targets.splicedParts(it) }.orEmpty()
            instructions?.replacements.orEmpty().mapIndexed { i, r -> own(r, names, "$i") } +
                item.modes.flatMapIndexed { at, index ->
                    val mode = instructions?.modes?.options?.getOrNull(index)?.instructions ?: return@flatMapIndexed emptyList()
                    ofPart(mode.replacements, "mode$at", mode.targets to { name -> arcanum.engine.casting.targetKey(instructions, item.modes, at, name) })
                } +
                parts.flatMap { part ->
                    val text = parts.first { it.position == part.text }
                    ofPart(part.instructions.replacements, "splice${-1 - part.position}", text.instructions.targets to text::key, part.instructions.targets to part::key)
                }
        }.orEmpty()
        val keys = Keys()
        val rules = act.view().game.rules.mapNotNull { applied ->
            val r = applied.mechanic as? Mechanic.Replacement ?: return@mapNotNull null
            val key = applied.effect?.let { "e:${it.value}:${applied.effect}/${r.hashCode()}" } ?: keys.of("s:${applied.source}:${applied.origin?.key}/${r.hashCode()}")
            Replacement(r, applied.controller, applied.source, applied.names, applied.effect, own = false, key = key,
                text = arcanum.engine.decision.Texts.of(null, applied.origin, applied.source?.let { act.view()[it]?.characteristics }), origin = applied.origin?.key,
                said = applied.effect?.let { act.state.effects[it]?.text })
        }
        return own + rules
    }

    /** cr 41: the keys of one list of candidates ([Replacement.key]), told apart by their place among equal ones only: worked out again during the
     * event, once another effect has been used up, each effect still has the key it had, so it doesn't apply again (CR 614.5). */
    class Keys {
        private val given = HashMap<String, Int>()
        fun of(key: String): String = ((given[key] ?: 0) + 1).let { n -> given[key] = n; if (n == 1) key else "$key#$n" }
    }

    fun instructionsOf(ability: Ability?): arcanum.api.Instructions? = when (ability) {
        is Ability.Spell -> ability.instructions
        is Ability.Activated -> ability.instructions
        is Ability.Triggered -> ability.instructions
        else -> null
    }

    /** The instances of the proposed [change] that [r] applies to (empty: it doesn't apply). */
    fun matches(act: Act, r: Replacement, change: Change, board: Board = act.board()): List<TriggerEvent> {
        val e = Evaluator(board, Context(you = r.controller, self = r.source, names = r.names))
        val shielded = r.prevention as? Prevention.ShieldCounter
        if (shielded != null) {
            val hit = (change as? Change.Damage)?.dealt.orEmpty().any { it.recipient == shielded.recipient }
            return if (hit) listOf(TriggerEvent()) else emptyList()
        }
        val protection = r.prevention as? Prevention.Protection
        if (protection != null) {
            // CR 702.16e: damage to the protected permanent from a source with the quality
            val hit = (change as? Change.Damage)?.dealt.orEmpty().any { d ->
                d.recipient == protection.recipient &&
                    e.with(Context(r.controller, protection.self ?: (protection.recipient as? arcanum.engine.state.TargetRef.Object)?.id,
                        protection.names)).matches(protection.from, d.source)
            }
            return if (hit) listOf(TriggerEvent()) else emptyList()
        }
        // blb: in an effect on locked objects (a spell and the permanent it becomes, CR 400.7d), "the affected object" is
        // each of them ("that creature enters with a finality counter on it")
        val locked = r.effect?.let { act.state.effects[it]?.locked }.orEmpty()
        val instances = if (locked.isNotEmpty()) locked.flatMap { id -> EventMatcher.instances(e.with(e.ctx.copy(affected = id)), r.mechanic.event, change, proposed = true) }
            else EventMatcher.instances(e, r.mechanic.event, change, proposed = true)
        // woe: "while your library has at least that many cards in it": only events for which its condition holds (CR 614.1a)
        val condition = r.mechanic.condition ?: return instances
        return instances.filter { instance -> e.with(e.ctx.copy(event = instance)).holds(condition) }
    }

    /**
     * Applies replacements to one event of type [T] (D29, D36): [proposed] builds the change the event would be (null:
     * nothing left to replace); [modify] applies one replacement's modifications, returning the changed event or null
     * when it no longer happens ([Modification.Skip]). An "instead" replacement runs its instructions in place of the
     * event ([instead]) and the event doesn't happen: the result is null. [affected] chooses among replacements whose
     * order matters (CR 616.1e). Linked "when applied" triggers (CR 603.11) are returned in [linked]. [extra] are
     * candidates of this event only (prevention effects, CR 616.1); [skip] leaves out candidates for the event as it is now.
     */
    fun <T> apply(
        act: Act, cause: Cause?, initial: T, affected: PlayerId, about: ObjectId?,
        proposed: (T) -> Change?,
        modify: (T, Replacement, TriggerEvent) -> T?,
        instead: (Replacement, TriggerEvent) -> Unit,
        linked: MutableList<WaitingTrigger>,
        board: (T) -> Board = { act.board() },
        skip: (Replacement, T) -> Boolean = { _, _ -> false },
        extra: List<Replacement> = emptyList(),
        more: (T) -> List<Replacement> = { emptyList() },
        // neo fixes: per-event shields used in this event, used up once when the whole event has been replaced ([endEvent])
        eventUses: MutableSet<arcanum.engine.state.EffectId>? = null,
        // cr 03: a replacement as it applies to the event as modified so far (an entering permanent's own, applied by the player it enters under)
        adjust: (Replacement, T) -> Replacement = { r, _ -> r },
        // reaudit cr 07, CR 614.5: the replacements already applied to the event this one is part of (damage a redirection moved to another
        // recipient), which don't apply again; those applied here are added
        used: MutableSet<String> = mutableSetOf(),
        // reaudit cr 07, CR 615.12, 615.8: a replacement applied to the event without being used up by it (a prevention effect applied to
        // damage that can't be prevented prevents none)
        keep: (Replacement, T) -> Boolean = { _, _ -> false },
        // cr 41, CR 615.7, 616.1f: whether the event waits where it is, before the replacement whose turn it is (the first) of those that apply now:
        // it is given back as modified so far, for the caller to go on with
        hold: (Pair<Replacement, TriggerEvent>, List<Pair<Replacement, TriggerEvent>>) -> Boolean = { _, _ -> false },
        // cr 41: the token the event is about, which doesn't exist yet: questions have what creates it ([about]) in its place
        token: ObjectId? = null,
        // cr 60, CR 616.1f: who chooses for the event as modified so far, when that isn't [affected] throughout (damage dealt to something else instead)
        affectedNow: (T) -> PlayerId = { affected },
        // emn, CR 603.11: whether the event as it ends up is what a replacement applied to it made it (null: it doesn't happen): "when this card is
        // exiled this way" doesn't trigger when a later replacement put the card elsewhere
        stands: (Replacement, T?) -> Boolean = { _, _ -> true },
    ): T? {
        val made = mutableListOf<Pair<Replacement, WaitingTrigger>>()
        val result = applyEach(act, cause, initial, affectedNow, about, proposed, modify, instead, made, board, skip, extra, more, eventUses, adjust, used, keep, hold, token)
        linked += made.filter { (r, _) -> stands(r, result) }.map { it.second }
        return result
    }

    /** [apply]'s replacements one after another; [made]: the linked triggers of those applied. */
    private fun <T> applyEach(
        act: Act, cause: Cause?, initial: T, affected: (T) -> PlayerId, about: ObjectId?, proposed: (T) -> Change?, modify: (T, Replacement, TriggerEvent) -> T?,
        instead: (Replacement, TriggerEvent) -> Unit, made: MutableList<Pair<Replacement, WaitingTrigger>>, board: (T) -> Board, skip: (Replacement, T) -> Boolean,
        extra: List<Replacement>, more: (T) -> List<Replacement>, eventUses: MutableSet<arcanum.engine.state.EffectId>?, adjust: (Replacement, T) -> Replacement,
        used: MutableSet<String>, keep: (Replacement, T) -> Boolean, hold: (Pair<Replacement, TriggerEvent>, List<Pair<Replacement, TriggerEvent>>) -> Boolean,
        token: ObjectId?,
    ): T? {
        var all = candidates(act, cause) + extra
        if (all.isEmpty() && more(initial).isEmpty()) return initial
        // CR 616.1f, 702.82a: a static ability whose permanent one of the replacements applied since took away (devour sacrificed it) no longer applies
        val there = all.filter { r -> !r.own && r.effect == null && r.source != null && act.state.obj(r.source) != null }.map { it.key }.toSet()
        fun left(r: Replacement) = r.key in there && act.state.obj(r.source!!) == null
        var current = initial
        while (true) {
            val change = proposed(current) ?: return current
            // mh3 sweep: and those the event as modified so far brings (an entering copy's own "enters with", CR 614.12)
            val matching = (all + more(current)).filter { it.key !in used && it.key !in act.replacing && !left(it) && !skip(it, current) }.map { adjust(it, current) }.mapNotNull { r ->
                matches(act, r, change, board(current)).firstOrNull()?.let { r to it }
            }
            if (matching.isEmpty()) return current
            val picked = pick(act, matching, affected(current), about, token)
            if (hold(picked, matching)) return current
            val (r, instance) = picked
            used += r.key
            // snc fixes: an optional replacement offering several results asks once, "don't replace" among them (CR 614.1a); declined,
            // [modify] gives back the event itself and the replacement isn't applied
            val declinable = declinedInChoice(r)
            if (r.mechanic.optional && !declinable && cantBeDoneInstead(act, r, instance)) continue
            if (r.mechanic.optional && !declinable && !act.yesNo(r.controller, sourceShown(r, about, token), question(act, r, about.takeIf { token == null }))) continue
            if (declinable) {
                val next = modify(current, r, instance)
                if (next === current) continue
                if (!keep(r, current)) useUp(act, r, eventUses)
                r.mechanic.whenApplied?.let { made += r to linkedTrigger(r, it, instance) }
                current = next ?: return null
                continue
            }
            if (!keep(r, current)) useUp(act, r, eventUses)
            // spm: an entering copy's linked trigger is made when the copied object is chosen (it names it), and only if one is
            r.mechanic.whenApplied?.takeIf { r.mechanic.modify.none { m -> m is arcanum.api.Modification.EntersAsCopy && m.bind != null } }
                ?.let { made += r to linkedTrigger(r, it, instance) }
            if (r.mechanic.instead != null) {
                instead(r, instance)
                return null
            }
            val before = act.recorder.changes.size
            current = modify(current, r, instance) ?: return null
            // cr 70, CR 616.1f: where applying it did something (devour's sacrifices), those that would be applicable now: "if a creature died this turn" holds
            if (r.prevention == null && act.recorder.changes.size != before) all = candidates(act, cause) + extra
        }
    }

    /** The option of an optional [Modification.CreateInsteadChosen] that keeps the event's own tokens. */
    const val KEEP_ORIGINAL_TOKENS = "Keep the original tokens"

    // avr sweep
    /** CR 608.2d, 614.17d: whether what the optional [r] does instead of the event [instance] is impossible ("you may instead return this card to the battlefield", when
     * it can't enter): it isn't offered then. */
    private fun cantBeDoneInstead(act: Act, r: Replacement, instance: TriggerEvent): Boolean = r.mechanic.instead?.let { instead ->
        arcanum.engine.resolution.Impossible.cantChoose(arcanum.engine.resolution.Scope(act, Cause(r.controller, r.source, key = r.key), r.names, instance), r.controller, instead.steps)
    } == true

    /** An optional replacement whose choice among results includes not replacing ([Modification.CreateInsteadChosen]): asked as one
     * question by the event's [apply] modify, not a yes/no first. */
    private fun declinedInChoice(r: Replacement): Boolean = r.mechanic.optional && r.mechanic.instead == null &&
        r.mechanic.modify.any { it is Modification.CreateInsteadChosen }

    /** CR 616.1a–e: the next replacement to apply. */
    /**
     * inr: a draw from an empty library (CR 614.11: replacements of drawing apply even when no card could be drawn): the first "instead"
     * replacement of [player]'s draw runs [instead] and the draw doesn't happen. Returns whether one did. One that spares the first draw of
     * a step ([arcanum.api.EventPattern.Draw.exceptFirstIn]) applies as it does to a draw with cards left (inr sweep).
     */
    fun replaceEmptyDraw(act: Act, cause: Cause?, player: PlayerId, instead: (Replacement, TriggerEvent) -> Unit): Boolean {
        val drawEvent = TriggerEvent(players = listOf(player))
        val drawCause = cause?.let { arcanum.engine.change.CausedBy(it.source, null, it.controller, it.item?.id) }
        val matching = candidates(act, cause).filter { r ->
            val pattern = r.mechanic.event as? arcanum.api.EventPattern.Draw ?: return@filter false
            val e = Evaluator(act.board(), Context(you = r.controller, self = r.source, names = r.names))
            // mkm: "skip that draw instead" applies with no card to draw too (CR 614.11)
            r.key !in act.replacing && (r.mechanic.instead != null || arcanum.api.Modification.Skip in r.mechanic.modify) &&
                (pattern.exceptFirstIn?.let { step -> !arcanum.engine.trigger.EventMatcher.firstDrawIn(act.state, step, player, card = null) } ?: true) &&
                e.matches(pattern.players, player) &&
                // reaudit cr 07, CR 614.11, 614.1a: only a replacement of this draw: one of draws a cycling ability causes doesn't replace the draw
                // step's, and one whose condition doesn't hold doesn't apply
                arcanum.engine.trigger.EventMatcher.causedBy(e, drawCause, pattern.causedBy) &&
                (r.mechanic.condition?.let { c -> e.with(e.ctx.copy(event = drawEvent)).holds(c) } ?: true)
        }.map { it to drawEvent }
        // ktk sweep, CR 616.1f: one declined leaves the others to apply
        var left = matching
        while (left.isNotEmpty()) {
            val (r, instance) = pick(act, left, player, null)
            left = left.filter { it.first.key != r.key }
            if (r.mechanic.optional && (cantBeDoneInstead(act, r, instance) || !act.yesNo(r.controller, r.source, question(act, r, null)))) continue
            useUp(act, r)
            if (r.mechanic.instead != null) instead(r, instance)
            return true
        }
        return false
    }

    /** ktk sweep: whether applying prevention [r] costs something that would otherwise be left for later damage: a shield counter, an amount, a use. */
    private fun usedUp(act: Act, r: Replacement): Boolean = r.prevention is Prevention.ShieldCounter || r.prevention is Prevention.Shield ||
        r.effect?.let { act.state.effects[it] }?.usesLeft != null

    private fun pick(act: Act, matching: List<Pair<Replacement, TriggerEvent>>, affected: PlayerId, about: ObjectId?,
                     token: ObjectId? = null): Pair<Replacement, TriggerEvent> {
        matching.firstOrNull { it.first.own }?.let { return it }
        matching.firstOrNull { (r, _) -> spellsInstruction(r) }?.let { return it }
        // rix sweep, CR 616.1b, c: one of these must be chosen first; which of several is the affected player's choice
        matching.filter { (r, _) -> r.mechanic.modify.any { it is Modification.EntersUnderControlOf } }.ifEmpty { null }?.let { return choose(act, it, affected, about, token) }
        matching.filter { (r, _) -> r.mechanic.modify.any { it is Modification.EntersAsCopy } }.ifEmpty { null }?.let { return choose(act, it, affected, about, token) }
        matching.firstOrNull { (r, _) -> r.mechanic.modify.any { it is Modification.ChangeDestination && it.to.transformed } }?.let { return it }
        // Only ask when the order can matter: modifications that just add to how something enters commute. cr 41: "enters untapped" goes last among
        // them, so one that taps it and comes to apply only once another has (it enters as a creature too) is still asked about
        if (matching.size < 2) return matching.first()
        devouring(act, matching, affected, about, token)?.let { return it }
        exiledAnyway(matching)?.let { return it }
        if (commute(matching.map { it.first })) return matching.firstOrNull { (r, _) -> Modification.EntersUntapped !in r.mechanic.modify } ?: matching.first()
        // CR 616.1e with prevention effects: the order can't matter when one prevents all of the damage and the others
        // only prevent or change the amount (none is left either way); among prevention effects only, those that aren't
        // used up go first, so no shield is used up for nothing (P5). ktk sweep: which of those that are used up applies is the affected
        // player's choice (a shield counter, "prevent the next 3 damage"), unless they are the same but for the amount left ([choose])
        val preventions = matching.filter { it.first.prevention != null }
        // dsk gaps: an additional effect depends on how much is left to prevent (CR 615.5), so its order matters
        if (preventions.isNotEmpty() && preventions.none { it.first.prevention!!.hasAdditional }) {
            val kept = preventions.filterNot { usedUp(act, it.first) }
            val all = kept.firstOrNull { it.first.prevention!!.all } ?: preventions.singleOrNull()?.takeIf { it.first.prevention!!.all }
            if (all != null && matching.all { (r, _) -> r.prevention != null || onlyAmount(r) }) return all
            // avr chunk 03: of those that prevent part of the damage, which applies first matters when what one prevents depends on the amount
            // ("prevent half that damage" and "prevent 1 of that damage": 7 damage is 2 or 3)
            // avr fixes: those that are used up among them too ("prevent half that damage" and "prevent the next 3 damage": 7 damage is 0 or 2); where the
            // damage left is the same, they still go last, so no more of them is used up than needed
            if (preventions.size == matching.size) {
                if (kept.isNotEmpty()) return if (sameInAnyOrder(act, matching)) kept.first() else choose(act, matching, affected, about, token)
            } else if (matching.none { usedUp(act, it.first) } && sameInAnyOrder(act, matching)) return matching.first()
        }
        return choose(act, matching, affected, about, token)
    }

    /** avr chunk 03, CR 616.1e: whether the damage left is the same in whatever order [matching] apply to this damage event, each of them only
     * preventing it or changing its amount; what is left of those that are used up doesn't count. False when one may do more or has a condition of its own. */
    private fun sameInAnyOrder(act: Act, matching: List<Pair<Replacement, TriggerEvent>>): Boolean {
        // as much is prevented whatever the amount: a fixed number, what is left of a shield (CR 615.7), or all of it
        fun fixed(r: Replacement) = r.prevention?.let { it.all || it is Prevention.Shield || (it as? Prevention.Amount)?.each is arcanum.api.Value.Fixed } == true
        if (matching.size < 2 || matching.all { (r, _) -> fixed(r) }) return true
        if (matching.size > MOST_ORDERED || matching.any { (r, _) -> if (r.prevention != null) r.prevention.hasAdditional
            else !onlyAmount(r) || r.mechanic.condition != null }) return false
        // what may be left once the effects of each subset have applied; none left ends it (CR 120.8)
        val left = List(1 shl matching.size) { mutableSetOf<Int>() }
        left[0] += matching.first().second.amount ?: return false
        for (applied in left.indices) for (amount in left[applied]) {
            if (amount <= 0) left.last() += 0
            else matching.forEachIndexed { i, (r, instance) ->
                if (applied and (1 shl i) != 0) return@forEachIndexed
                left[applied or (1 shl i)] += when (val p = r.prevention) {
                    null -> Actions.modifyAmount(act, amount, r)?.takeIf { it > 0 } ?: return false
                    is Prevention.Shield -> maxOf(0, amount - (effectOf(act, r)?.amountLeft ?: 0))
                    is Prevention.Amount -> p.each?.let { maxOf(0, amount - Actions.preventedOf(act, r, amount, instance, it)) } ?: 0
                    is Prevention.Protection, is Prevention.ShieldCounter -> 0
                }
            }
        }
        return left.last().size == 1
    }

    /** More effects than this on one damage event aren't tried in every order ([sameInAnyOrder]): the player is asked. */
    private const val MOST_ORDERED = 8

    /** frf sweep, CR 616.1e, 702.34a: "exile this card instead of putting it anywhere else any time it would leave the stack" (flashback, jump-start,
     * harmonize, aftermath), when all the others only have the spell go to its owner's hand or to exile too: it is exiled in any order, so none is
     * asked. Null when another does more ("If you do, return it to your hand …") or shuffles it into a library: then the order matters. */
    private fun exiledAnyway(matching: List<Pair<Replacement, TriggerEvent>>): Pair<Replacement, TriggerEvent>? {
        fun goes(r: Replacement): arcanum.api.Destination? = (r.mechanic.modify.singleOrNull() as? Modification.ChangeDestination)
            ?.takeIf { r.rest.isEmpty() && r.mechanic.instead == null && r.mechanic.whenApplied == null && !r.mechanic.optional && it.remember == null }?.to
        val exile = arcanum.api.Destination(arcanum.api.Zone.Exile)
        val always = matching.firstOrNull { (r, _) -> r.effect != null && goes(r) == exile &&
            (r.mechanic.event as? arcanum.api.EventPattern.ZoneChange)?.let { it.from == arcanum.api.Zone.Stack && it.to == null } == true } ?: return null
        return always.takeIf { matching.all { (r, _) -> goes(r).let { it == exile || it == arcanum.api.Destination(arcanum.api.Zone.Hand) } } }
    }

    /**
     * CR 616.1e, 702.82a (owner, 2026-12-27): with a devour among [matching], ways to enter that would otherwise commute: another permanent's ability whose
     * permanent the devour could sacrifice, after which it no longer applies. The order is [affected]'s to choose where that ability is a [drawback] for
     * them; any other goes first unasked, so they keep what it gives and may still sacrifice its permanent. cr 70: counters whose number the sacrifices
     * change ("for each creature that died this turn", "for each other creature you control") go unasked on the side of the devour that gives their player
     * the better of it, before or after (an ability whose permanent may be devoured always before). Null: nothing here depends on the order.
     */
    private fun devouring(act: Act, matching: List<Pair<Replacement, TriggerEvent>>, affected: PlayerId, about: ObjectId?, token: ObjectId?): Pair<Replacement, TriggerEvent>? {
        if (!commute(matching.map { it.first })) return null
        val devours = matching.filter { devoured(it.first) != null }
        if (devours.isEmpty()) return null
        fun edible(r: Replacement) = r.effect == null && r.source != null && act.state.obj(r.source)?.zone == arcanum.api.Zone.Battlefield && devours.any { (d, _) ->
            Evaluator(act.board(), Context(you = affected, self = d.source, names = d.names)).matches(devoured(d)!!, r.source) } &&
            !Actions.cantBeSacrificed(act, r.source, null)
        val others = matching - devours.toSet()
        val better = others.associateWith { (r, _) -> afterDevouring(act, r, devours.map { it.first }, affected) }
        val asked = others.filter { (r, _) -> drawback(r) && edible(r) }
        val after = others.filter { m -> !edible(m.first) && better.getValue(m) > 0 }
        others.firstOrNull { m -> m !in asked && m !in after && (edible(m.first) || better.getValue(m) < 0) }?.let { return it }
        if (asked.isNotEmpty()) return others.firstOrNull { it !in asked && it !in after } ?: choose(act, matching - after.toSet(), affected, about, token)
        return if (after.isEmpty()) null else devours.first()
    }

    // cr 70
    /** How much better for its player the counters [r] has a creature enter with are once the [devours] have sacrificed all they may than before (CR 616.1e): tried on
     * a copy of the game; negative: worse, 0: the same, or not known. */
    private fun afterDevouring(act: Act, r: Replacement, devours: List<Replacement>, player: PlayerId): Int {
        val counters = r.mechanic.modify.filterIsInstance<Modification.EntersWithCounters>().filter { it.amount !is arcanum.api.Value.Fixed }
        if (counters.isEmpty()) return 0
        fun worth(board: Board) = Evaluator(board, Context(you = r.controller, self = r.source, names = r.names)).let { e ->
            counters.sumOf { c -> if (harmful(c.kind)) -e.value(c.amount) else e.value(c.amount) } }
        val here = Evaluator(act.board(), Context(you = player))
        val eaten = act.state.battlefield.filter { id -> id !in act.changingZones && devours.any { d ->
            here.with(Context(you = player, self = d.source, names = d.names)).matches(devoured(d)!!, id) } && !Actions.cantBeSacrificed(act, id, null) }
        if (eaten.isEmpty()) return 0
        val alone = Act(arcanum.engine.change.Recorder(act.state.deepCopy(), act.view(), act.recorder.prefs), Asker(emptyList(), "devour"))
        alone.replacing += act.replacing
        alone.changingZones = act.changingZones
        return try { Actions.sacrifice(alone, null, eaten, player); worth(alone.board()) - worth(act.board()) } catch (_: NeedDecision) { 0 }
    }

    /** What the devour ability [r] is of lets its player sacrifice (CR 702.82a, c); null for any other replacement. */
    private fun devoured(r: Replacement): arcanum.api.ObjectFilter? = r.mechanic.modify.filterIsInstance<Modification.AsEnters>().flatMap { it.steps }
        .filterIsInstance<arcanum.api.Step.Choose>().firstOrNull { it.bind == arcanum.api.KeywordExpansions.DEVOURED }?.let { (it.choice as? arcanum.api.Choice.Objects)?.filter }

    /** Whether how [r] has a creature enter is a drawback for its player, whatever else it gives: tapped, or with counters that lower its power or
     * toughness, keep it tapped (stun) or exile it once it dies (finality). */
    private fun drawback(r: Replacement): Boolean = r.mechanic.modify.any { mayTap(it) || it is Modification.EntersWithCounters && harmful(it.kind) }

    private fun harmful(kind: arcanum.api.CounterKind): Boolean = kind == arcanum.api.CounterKind.Stun || kind == arcanum.api.CounterKind.Finality ||
        kind is arcanum.api.CounterKind.PowerToughness && (kind.power < 0 || kind.toughness < 0)

    /** CR 616.1e: the one of [matching] that applies first, chosen by [affected] when they differ. */
    fun choose(act: Act, matching: List<Pair<Replacement, TriggerEvent>>, affected: PlayerId, about: ObjectId?, token: ObjectId? = null): Pair<Replacement, TriggerEvent> {
        if (matching.size < 2) return matching.first()
        // CR 616.1 (owner, 2026-12-01): identical effects (two copies of one card under one controller) give the same result in
        // any order, so they aren't asked about: the first of them stands for them all, and the player is asked only among the
        // different ones (the rest are checked again after each, CR 616.1f). ktk fixes: of effects that are used up the oldest
        val first = matching.first()
        val amounts = matching.any { it !== first && !identical(act, first, it, amounts = false) }
        val groups = mutableListOf<MutableList<Pair<Replacement, TriggerEvent>>>()
        matching.forEach { m -> (groups.firstOrNull { identical(act, it.first(), m, amounts) } ?: mutableListOf<Pair<Replacement, TriggerEvent>>().also { groups += it }) += m }
        val distinct = groups.map { g -> g.minBy { (r, _) -> effectOf(act, r)?.timestamp ?: 0L } }
        if (distinct.size < matching.size) {
            val said = groups.zip(distinct).joinToString("; ") { (g, d) -> "${g.size}× ${named(act, d.first)}" }
            act.recorder.notes += if (distinct.size == 1) "Identical replacement effects applied without asking for $affected (CR 616.1): $said"
                else "Identical replacement effects asked once for $affected (CR 616.1): ${distinct.size} different of ${matching.size}: $said"
            if (distinct.size == 1) return distinct.single()
        }
        val options = distinct.map { d -> ReplacementOption(matching.indexOfFirst { it === d }, sourceShown(d.first, about, token), describe(d.first)) }
        val chosen = (act.ask { Decision.ChooseReplacement(it, affected, about, options) } as Answer.Replacement).index
        return matching.getOrNull(chosen) ?: throw IllegalArgumentException("No replacement $chosen")
    }

    /** ktk fixes: the effect object [r] is of, a prevention shield with an amount included; null: a static ability's, or a rule's. */
    private fun effectOf(act: Act, r: Replacement): arcanum.engine.state.EffectObject? =
        ((r.prevention as? Prevention.Shield)?.effect ?: r.effect)?.let { act.state.effects[it] }

    /**
     * CR 616.1: [a] and [b] give the same result in either order: the same effect (its mechanic, printed text, names and
     * prevention) applying to the same instance of the event, under the same controller, from sources alike in everything
     * an effect may read (same-named, with the same characteristics, counters, damage, attachment and memory). Of two effect
     * objects, only what they read counts ([AlikeEffects], with [amounts]). Anything else may differ, so it is asked.
     */
    private fun identical(act: Act, a: Pair<Replacement, TriggerEvent>, b: Pair<Replacement, TriggerEvent>, amounts: Boolean): Boolean {
        val (ra, ia) = a
        val (rb, ib) = b
        if (ra.own || rb.own || ia != ib) return false
        val ea = effectOf(act, ra)
        val eb = effectOf(act, rb)
        if ((ea == null) != (eb == null)) return false
        if (ea != null && eb != null) {
            // which of the effect's mechanics it is, when it has several
            if (ea.mechanics.size > 1 && (ra.mechanic != rb.mechanic || ra.rest != rb.rest || ra.prevention != rb.prevention)) return false
            return AlikeEffects.are(ea, eb, amounts) { sourcesAlike(act, ra.source, rb.source) }
        }
        return ra.controller == rb.controller && ra.mechanic == rb.mechanic && ra.text == rb.text && ra.names == rb.names && ra.rest == rb.rest && ra.prevention == rb.prevention &&
            sourcesAlike(act, ra.source, rb.source)
    }

    /** Whether [a] and [b] are one object, or two alike in everything an effect may read. */
    private fun sourcesAlike(act: Act, a: ObjectId?, b: ObjectId?): Boolean {
        if (a == b) return true
        if (a == null || b == null) return false
        val view = act.view()
        val ca = view[a]?.characteristics ?: return false
        val cb = view[b]?.characteristics ?: return false
        if (ca.name == null || alike(ca) != alike(cb)) return false
        val oa = act.state.obj(a)
        val ob = act.state.obj(b)
        return oa?.counters == ob?.counters && oa?.damage == ob?.damage && oa?.attachedTo == ob?.attachedTo && oa?.linked == ob?.linked
    }

    /** [c] without its abilities' timestamps, which tell copies of one card apart but nothing an effect reads. */
    private fun alike(c: Characteristics) = c.copy(abilities = c.abilities.map { it.copy(timestamp = null) })

    /** [r] for a log: its words and its source's name. */
    private fun named(act: Act, r: Replacement): String =
        "\"${describe(r)}\"" + (r.source?.let { s -> " from ${act.view()[s]?.characteristics?.name ?: s}" } ?: "") + " (${r.controller})"

    /** Only changes the amount: doubling, "that much plus one". */
    private fun onlyAmount(r: Replacement): Boolean = r.prevention == null && r.mechanic.instead == null && r.mechanic.whenApplied == null &&
        !r.mechanic.optional && r.mechanic.modify.isNotEmpty() && r.mechanic.modify.all { it is Modification.MultiplyAmount || it is Modification.DivideAmount || it is Modification.AddAmount }

    /** cr 18: an instruction of the resolving spell about its own card (cipher's "you may exile this card encoded", CR 702.99a), modelled as a
     * replacement of its card leaving the Stack for wherever it goes: followed before the card is put anywhere (CR 608.2c, n), so before what
     * replaces that ("exile it instead", CR 702.34a), without a choice of order. */
    private fun spellsInstruction(r: Replacement): Boolean = r.effect == null && r.mechanic.instead != null &&
        (r.mechanic.event as? arcanum.api.EventPattern.ZoneChange)?.let { it.resolving && it.to == null && it.objects == arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self) } == true

    /** Whether [all] give the same result in any order: each only adds to how something enters. cr 41, CR 616.1e: "enters untapped" too, but not
     * with one that may have it enter tapped, where the last to apply decides. */
    private fun commute(all: List<Replacement>): Boolean = all.all { r -> r.prevention == null && r.mechanic.instead == null && r.mechanic.modify.all(::addsToEntering) } &&
        (all.none { r -> Modification.EntersUntapped in r.mechanic.modify } || all.none { r -> r.mechanic.modify.any(::mayTap) })

    private fun addsToEntering(m: Modification): Boolean = m is Modification.EntersTapped || m is Modification.EntersWithCounters ||
        m is Modification.EntersWithAbilities || m is Modification.AsEnters || m is Modification.EntersAs || m is Modification.EntersMarked ||
        m == Modification.EntersAttacking || m == Modification.EntersUntapped ||
        // afr: one more die each, the same whichever applies first (CR 616.1)
        m == Modification.RollExtraIgnoreLowest

    /** "Enters tapped", as such or among the steps of an "as this enters" ("you may pay 2 life. If you don't, it enters tapped"). */
    private fun mayTap(m: Modification): Boolean = m == Modification.EntersTapped ||
        m is Modification.AsEnters && "${Modification.EntersTapped}" in m.steps.toString()

    /** cr 41: whether [r] changes how each token of a creation event enters (CR 701.7b): a replacement of its entering, or one of the creation that says
     * how the tokens enter. An "instead" applies to the creation; whose control it enters under and what it enters as a copy of come before
     * (CR 616.1b, c). */
    fun changesTokenEntering(r: Mechanic.Replacement): Boolean = r.instead == null &&
        r.modify.none { it is Modification.EntersUnderControlOf || it is Modification.EntersAsCopy } &&
        (r.event is arcanum.api.EventPattern.ZoneChange || r.event is arcanum.api.EventPattern.CreateToken && r.modify.any(::addsToEntering))

    /** What a player reads for [r]: its ability's printed text, else plain words (API review 3). ktk fixes: or the words of what created it; for a
     * definition without any, what it does. */
    fun describe(r: Replacement): String = when {
        // CR 702.89a: the keyword's name doesn't say what is lost
        r.text == arcanum.api.Keyword.UmbraArmor.text -> "Umbra armor: remove all damage from it and destroy this Aura instead"
        r.text != null -> r.text
        // CR 701.19a
        Actions.isRegeneration(r) -> "Regenerate it: tap it, remove all damage from it and remove it from combat"
        else -> elsewhere(r) ?: r.said ?: if (r.prevention != null) "Prevent damage"
            else r.mechanic.instead?.let { "Instead: ${arcanum.engine.decision.Texts.describe(it.steps)}" }
                ?: if (r.mechanic.modify.isEmpty()) "It doesn't happen"
                else "Change it: ${r.mechanic.modify.joinToString("; ") { arcanum.engine.decision.Texts.words(arcanum.engine.decision.Texts.className(it) ?: "event") }}"
    }

    /** frf sweep, CR 608.2d: what [r] says, as the ability doing [steps] of it, for the questions they ask with nothing on the Stack ([Cause.says]):
     * its ability's printed text or the words of what created it ([Replacement.said]); null when no sentence says them (a keyword's name). */
    fun says(r: Replacement, steps: List<arcanum.api.Step>): Ability? =
        (r.text ?: r.said)?.takeIf { '.' in it }?.let { Ability.Spell(arcanum.api.Instructions(steps = steps), text = it) }

    /** frf chunk 04a: an effect with no text of its own that only has the object go elsewhere, in plain words. */
    private fun elsewhere(r: Replacement): String? = if (r.mechanic.instead != null || r.rest.isNotEmpty()) null else
        when ((r.mechanic.modify.singleOrNull() as? Modification.ChangeDestination)?.to?.zone) {
            arcanum.api.Zone.Hand -> "Put it into its owner's hand instead"
            arcanum.api.Zone.Library -> "Put it into its owner's library instead"
            arcanum.api.Zone.Exile -> "Exile it instead"
            else -> null
        }

    /** cr 41: the object a question shows as [r]'s source: for one of the [token]'s own what creates it ([about]), as it doesn't exist yet. */
    private fun sourceShown(r: Replacement, about: ObjectId?, token: ObjectId?): ObjectId? = if (token != null && r.source == token) about else r.source

    /** The question an optional replacement asks its controller. Emn: about another object than its source it names that one: of two cards discarded at
     * once, each is asked about ("you may reveal that card and put it on top of your library"). */
    private fun question(act: Act, r: Replacement, about: ObjectId?): String {
        val name = about?.takeIf { it != r.source }?.let { act.view()[it]?.characteristics?.name }
        return if (name == null) "Apply ${describe(r)}?" else "Apply to $name: ${describe(r)}"
    }

    /** A shield with a count ("the next time …", regeneration) is used once more (D26). */
    fun useUp(act: Act, r: Replacement, eventUses: MutableSet<arcanum.engine.state.EffectId>? = null) {
        val id = r.effect ?: return
        val effect = act.state.effects[id] ?: return
        // neo fixes: a per-event shield covers every object of the event (CR 614.1, 616.1); it is used once, after the event's replacements
        // ogw chunk 02, CR 615.8: as "the next time … would deal damage" covers all the damage dealt at once, to however many recipients
        // ogw sweep: whatever it does to that damage, preventing it or not
        if ((effect.usesPerEvent || r.prevention != null || r.mechanic.event is arcanum.api.EventPattern.Damage) && eventUses != null) { eventUses += id; return }
        useUpEffect(act, id)
    }

    /** neo fixes: uses up each per-event shield applied in the event just replaced once ([apply]'s eventUses). */
    fun endEvent(act: Act, used: Set<arcanum.engine.state.EffectId>) = used.forEach { useUpEffect(act, it) }

    /** An effect with a count is used once more: removed at its last use (rna: also an adapt's "the next time … adapts", CR 701.46a). */
    fun useUpEffect(act: Act, id: arcanum.engine.state.EffectId) {
        val effect = act.state.effects[id] ?: return
        val left = effect.usesLeft ?: return
        if (left <= 1) act.record(Change.EffectRemoved(effect, listOf(Meaning.ShieldUsed)))
        else act.record(Change.EffectUpdated(effect, effect.copy(usesLeft = left - 1)))
    }

    private fun linkedTrigger(r: Replacement, instructions: arcanum.api.Instructions, instance: TriggerEvent) = WaitingTrigger(
        controller = r.controller,
        ability = whenApplied(r, instructions),
        origin = null, source = r.source, event = instance, names = r.names,
    )

    /** [r]'s "when you do" trigger (CR 603.11) doing [instructions], with its own words. */
    fun whenApplied(r: Replacement, instructions: arcanum.api.Instructions) = Ability.Triggered(arcanum.api.Trigger.On(emptyList()), instructions,
        text = arcanum.engine.decision.Texts.reflexive(says(r, r.mechanic.instead?.steps.orEmpty()), instructions))

    /** Puts [linked] triggers among those waiting to go on the Stack (CR 603.2, 603.11). */
    fun addLinked(act: Act, linked: List<WaitingTrigger>) {
        if (linked.isNotEmpty()) Triggers.addWaiting(act.recorder, linked)
    }
}

/**
 * A board with objects that don't exist yet (tokens about to be created), so replacement patterns can be tested on
 * them (CR 614.12): their characteristics are their printed ones.
 */
internal class ProposedBoard(private val base: Board, private val extra: Map<ObjectId, GameObject>) : Board {
    override val state get() = base.state
    override fun characteristics(id: ObjectId): Characteristics? =
        extra[id]?.let { arcanum.engine.query.Lki.printed(it) } ?: base.characteristics(id)

    override fun controller(id: ObjectId): PlayerId? = extra[id]?.let { it.controller ?: it.owner } ?: base.controller(id)
    override fun devotionAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance>? = base.devotionAbilities(id)
    // cr 61
    override fun basePower(id: ObjectId): Int? = if (id in extra) null else base.basePower(id)

    override fun snapshot(id: ObjectId): ObjectSnapshot? = extra[id]?.let {
        ObjectSnapshot(it.id, it.owner, it.controller, it.zone, arcanum.engine.query.Lki.printed(it), it.counters, token = it.token)
    } ?: base.snapshot(id)

    override fun proposedZone(id: ObjectId): arcanum.api.Zone? = extra[id]?.zone ?: base.proposedZone(id)

    override fun castFacts(id: ObjectId): arcanum.engine.state.CastFacts? = extra[id]?.cast ?: base.castFacts(id)

    override fun enteringTypes(id: ObjectId): List<arcanum.api.CardType>? =
        extra[id]?.let { it.definition.faces.getOrNull(it.face)?.types } ?: base.enteringTypes(id)

    override fun createdBy(id: ObjectId): ObjectId? = extra[id]?.statuses?.filterIsInstance<arcanum.engine.state.ObjectStatus.CreatedBy>()?.firstOrNull()?.source
        ?: base.createdBy(id)

    override val changingZones: Set<ObjectId> get() = base.changingZones
}

/**
 * reaudit cr 07: a [base] board on which the object [id] about to enter the battlefield under [player] is as it will exist there (CR 614.12): its
 * characteristics and controller [there] (null: as it is now), so other objects' replacements of its entering judge that permanent. cr 41: worked
 * out only when one of them reads it.
 */
internal class EnteringBoard(
    private val base: Board, private val id: ObjectId, private val player: PlayerId,
    /** cr 14: its types there before type-changing effects ([Board.enteringTypes]), worked out when read; null: as printed. */
    private val types: () -> List<arcanum.api.CardType>? = { null },
    // cr 33
    /** Its characteristics there, when they are known without its view. */
    private val characteristics: () -> Characteristics? = { null },
    there: () -> arcanum.engine.view.ObjectView? = { null },
) : Board by base {
    private val there by lazy(LazyThreadSafetyMode.NONE, there)

    override fun enteringTypes(id: ObjectId): List<arcanum.api.CardType>? = (if (id == this.id) types() else null) ?: base.enteringTypes(id)

    override fun characteristics(id: ObjectId): Characteristics? = (if (id == this.id) characteristics() ?: there?.characteristics else null) ?: base.characteristics(id)

    override fun controller(id: ObjectId): PlayerId? = if (id == this.id) there?.controller ?: player else base.controller(id)

    // cr 61
    override fun basePower(id: ObjectId): Int? = if (id == this.id) there?.basePower else base.basePower(id)
}
