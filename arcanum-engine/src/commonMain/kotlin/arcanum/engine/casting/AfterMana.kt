package arcanum.engine.casting

import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.Recorder
import arcanum.engine.decision.ManaUse
import arcanum.engine.mana.Mana
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId

// jou fixes 3
/**
 * The objects a cost takes that a mana ability of the same payment may bring first (CR 601.2g before 601.2h, 602.2b): an artifact sacrificed for mana that a card
 * exiled from the graveyard may then be, a card drawn that may be discarded. Those are chosen once the mana abilities have resolved ([Plan.waiting],
 * [Payment]); all others before the mana is paid, as the cast screen shows them. Whether the payment can then be made with what the mana leaves is worked out here
 * by trying payments on copies of the game.
 */
internal object AfterMana {
    /** Whether a mana ability or another way to pay for [plan] may bring something the objects [choice] of [part] doesn't offer yet. */
    fun mayBring(plan: Plan, part: CostPart, choice: Costs.ObjectChoice): Boolean {
        if (Costs.objectsOf(part) !is CostObjects.Choose || Costs.takesTapped(part)) return false
        val zones = Mana.choiceZones(part)
        val brought = plan.broughtByMana
        if (zones.any { it in brought.open }) return !readByMana(plan, part)
        val coming = zones.associateWith { brought.objects[it].orEmpty() - choice.options.toSet() }.filterValues { it.isNotEmpty() }
        if (coming.isEmpty() || readByMana(plan, part)) return false
        // Would the cost take one of them there?
        val then = plan.snap.state.deepCopy()
        coming.forEach { (zone, ids) -> then.apply(Changes.move(then, ids.filter { then.obj(it) != null && then.obj(it)?.zone != zone }.ifEmpty { return@forEach }, zone)) }
        val snap = Snapshot(then)
        val eval = snap.evaluator(plan.player, self = plan.sourceId, names = plan.names, stackItem = plan.item)
        return (Costs.randomDiscard(snap, plan.player, setOf(plan.itemId, plan.sourceId), part, eval)
            ?: Costs.objectChoice(snap, plan.player, if (plan.isSpell) plan.itemId else null, part, eval, plan.tappedByCost))?.options.orEmpty().any { it !in choice.options }
    }

    /** Whether the total mana cost is worked out from what is chosen for [part] (emerge, CR 601.2b, f): it is then chosen before the mana. */
    private fun readByMana(plan: Plan, part: CostPart): Boolean {
        val written = kotlinx.serialization.json.Json.encodeToString(CostPart.serializer(), part)
        val names = BINDS.findAll(written).map { it.groupValues[1] }.toList()
        return names.isNotEmpty() && plan.manaCostReads(names.map { "\"$it\"" })
    }

    private val BINDS = Regex("\"(?:preBind|postBind|bind|remember)\":\"([^\"]+)\"")

    /** A payment found for the mana of a plan that [Plan.needsMana]: [uses], null when there is none; [certain]: every payment that could do was tried. */
    class Found(val uses: List<ManaUse>?, val certain: Boolean = true)

    /** Whether the mana can be paid so that what is chosen after it can be; true when that is not known (deny only with proof). */
    fun payable(plan: Plan): Boolean = !plan.needsMana || plan.manaToPay.symbols.isEmpty() || payment(plan).let { it.uses != null || !it.certain }

    /** A payment of [plan]'s mana after which its costs can take what they ask, with the player's own [pinned] picks and none of [removed]: the one Autotap suggests anyway when that
     * does, else one that leaves alone what is there to take, or uses what brings more. [waiting]: the parts of the cost that wait for it. */
    fun payment(plan: Plan, pinned: List<ManaUse> = emptyList(), removed: List<ManaUse> = emptyList(), exact: List<ManaUse> = emptyList(), waiting: List<KeyedPart> = plan.waiting): Found {
        var left = TRIES
        val plain = plan.reserved
        fun attempt(pins: List<ManaUse>, reserved: Mana.Reserved): List<ManaUse>? {
            left--
            return plan.suggestion(reserved, pinned + pins, removed, exact).uses.takeIf { it.isNotEmpty() && works(plan, it, waiting) }
        }
        attempt(emptyList(), plain)?.let { return Found(it) }
        val choices = waiting.mapNotNull { kp -> plan.choiceOf(kp) }
        val there = choices.flatMap { it.options }.toSet()
        val kept = plain.copy(leaving = plain.leaving + there, needed = plain.needed + there)
        if (there.isNotEmpty()) attempt(emptyList(), kept)?.let { return Found(it) }
        val bringing = plan.manaOptions().filter { use -> use is ManaUse.Ability && plan.broughtByMana.by.any { it == use.source } && use !in removed }.distinctBy { (it as ManaUse.Ability).copy(color = null) }
        for (size in 1..bringing.size) for (some in Answers.groups(bringing, size, again = false)) {
            if (left <= 0) return Found(null, certain = false)
            attempt(some, plain)?.let { return Found(it) }
            if (there.isNotEmpty()) attempt(some, kept)?.let { return Found(it) }
        }
        // Fewer of those there could be left alone
        choices.singleOrNull()?.takeIf { it.options.size > it.min }?.let { choice ->
            for (some in Answers.groups(choice.options, choice.min, again = false)) {
                if (left <= 0) return Found(null, certain = false)
                attempt(emptyList(), plain.copy(leaving = plain.leaving + some, needed = plain.needed + some))?.let { return Found(it) }
            }
        }
        return Found(null, certain = bringing.none { plan.broughtByMana.unsure(it as ManaUse.Ability) })
    }

    /** Whether, with the mana paid with [uses], the parts of the cost that wait for it can take what they ask, tried on a copy of the game. */
    private fun works(plan: Plan, uses: List<ManaUse>, waiting: List<KeyedPart>): Boolean = try {
        val then = Payment.manaPaid(plan, uses)
        then == null || Plan(then, plan.c, paid = true).let { after -> waiting.all { after.lacks(it) == null } && after.distinctObjectsSuffice() }
    } catch (_: IllegalArgumentException) {
        false
    }

    private const val TRIES = 60

    // ---- A question after the mana: what was done stays done while it waits

    /** The game as it was before [kept], the last changes made to [state], and with its timestamp counter at [counter] then: taking changes back leaves that where it is (CR 613.7). */
    fun before(state: GameState, kept: List<Change>, counter: Long): GameState = state.deepCopy().also { s ->
        kept.asReversed().forEach { s.revert(it) }
        s.rewindTimestampCounter(counter)
    }

    /** [recorder], where [kept] was done before the question now answered, brought to what [redone] has done since the same start (D29): the changes both have stay, others are
     * taken back, and what is new is passed on, with the triggered abilities found then. */
    fun passOn(recorder: Recorder, kept: List<Change>, redone: Recorder) {
        val now = redone.changes
        val same = kept.indices.takeWhile { now.getOrNull(it) == kept[it] }.size
        if (same < kept.size) recorder.notes += "What was paid before the question isn't the same redone: ${kept.size - same} of ${kept.size} changes taken back, first ${kept[same].toString().take(200)}"
        kept.drop(same).asReversed().forEach { recorder.record(Change.Reverted(it)) }
        now.drop(same).forEach(recorder::append)
        recorder.notes += redone.notes
    }

    /** What [Recorder.keepUpTo] keeps of the changes since [mark] of a step that asks, the later ones taken back. */
    fun keep(recorder: Recorder, mark: Int): List<Change> {
        val upTo = maxOf(recorder.keepUpTo ?: mark, mark)
        recorder.keepUpTo = null
        recorder.rollback(upTo)
        return recorder.changes.subList(mark, upTo).toList()
    }
}
