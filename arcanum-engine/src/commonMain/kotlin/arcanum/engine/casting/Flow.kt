package arcanum.engine.casting

import arcanum.api.Zone
import arcanum.engine.Progress
import arcanum.engine.change.Change
import arcanum.engine.change.Recorder
import arcanum.engine.decision.DecisionId
import arcanum.engine.query.Board
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.state.Bindings
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.view.Layers
import arcanum.engine.view.View

/** The evaluator's board over a finished [View]: characteristics after all layers, controllers after layer 2. Off the
 * battlefield and the Stack the owner answers for a card (CR 108.4a); an ability on the Stack answers with its
 * controller. */
internal class ViewBoard(override val state: GameState, val view: View) : Board {
    /** An object that has left its zone reads as its last known information (CR 608.2h): "the same name as that
     * creature" after it was returned to its owner's hand. */
    override fun characteristics(id: ObjectId) =
        view[id]?.characteristics ?: if (state.obj(id) == null) snapshot(id)?.characteristics else null

    override fun controller(id: ObjectId): PlayerId? {
        val o = state.obj(id)
        // blb backfill: an object that left is read as it last existed (CR 608.2h): "if you've sacrificed a Food this
        // turn" asks who controlled the Food
        // cr 42: a copy of a spell another player gained control of is that player's (CR 112.2, 613.1b)
        if (o == null) return view[id]?.controller ?: state.stackItems[id]?.controller ?: snapshot(id)?.let { it.controller ?: it.owner }
        return if (o.zone == Zone.Battlefield || o.zone == Zone.Stack) view[id]?.controller ?: o.controller ?: o.owner else o.owner
    }
    override fun hasMechanic(id: ObjectId, mechanic: (arcanum.api.Mechanic) -> Boolean): Boolean =
        if (state.obj(id) == null && view[id] == null) snapshot(id)?.ruledBy(mechanic) == true else view[id]?.has(mechanic) == true
    // cr 61, CR 208.4b
    override fun basePower(id: ObjectId): Int? = view[id]?.basePower ?: if (state.obj(id) == null && view[id] == null) snapshot(id)?.basePower else null
    override fun appliedMechanicsOf(id: ObjectId): List<arcanum.engine.view.AppliedMechanic> = view[id]?.mechanics.orEmpty()
    override fun appliedMechanicsOf(player: PlayerId): List<arcanum.engine.view.AppliedMechanic> = view.players[player]?.mechanics.orEmpty()
    override fun devotionAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance> = view.devotionAbilities[id].orEmpty()

    private val faceUp = mutableMapOf<ObjectId, List<arcanum.engine.view.AbilityInstance>>()
    override fun faceUpAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance> = faceUp.getOrPut(id) {
        val turned = state.deepCopy()
        turned.apply(arcanum.engine.change.Change.Status(id, arcanum.engine.state.StatusFlag.FaceDown, before = true, after = false))
        Layers.view(turned)[id]?.characteristics?.abilities.orEmpty()
    }
}

/** A state and its view, worked out once for a step of a flow. */
internal class Snapshot(
    val state: GameState,
    /** The players' preferences trial inputs are performed with ([arcanum.engine.Engine.options]). */
    val prefs: arcanum.engine.Preferences = arcanum.engine.Preferences(),
    // ogw fix 14
    /** The game as a payment being looked for would leave it ([arcanum.engine.mana.PlayedMana]): what is paid while that is played isn't looked for by playing in its turn. */
    val trial: Boolean = false,
    private val viewOf: () -> View = { Layers.view(state) },
) {
    val view: View by lazy { viewOf() }
    val board: ViewBoard by lazy { ViewBoard(state, view) }
    // cr 45
    /** Whether an effect or an object's ability gives spells an alternative cost (CR 118.9), so which spell a card makes matters to what it may be cast for. */
    val givesAlternativeCosts: Boolean by lazy {
        val self = arcanum.api.Affected.Objects(arcanum.api.Objects.Self)
        fun gives(m: arcanum.api.Mechanic) = m is arcanum.api.Mechanic.AlternativeCost
        view.game.rules.any { gives(it.mechanic) } || view.objects.values.any { o -> o.characteristics?.abilities.orEmpty().any { a ->
            (a.ability as? arcanum.api.Ability.Static)?.let { s -> s.affects != self && s.mechanics.any(::gives) } == true } }
    }
    /** The abilities face-down permanent [id] would have if it were face up now (CR 702.37e, 708.8). */
    fun faceUpAbilities(id: ObjectId): List<arcanum.engine.view.AbilityInstance> = board.faceUpAbilities(id)

    fun evaluator(
        you: PlayerId, self: ObjectId? = null, names: Bindings = Bindings.EMPTY, stackItem: StackItem? = null,
        tested: ObjectId? = null, slotPlayer: PlayerId? = null, holder: PlayerId? = null, affected: ObjectId? = null,
    ) = Evaluator(board, Context(you = you, self = self, names = names, stackItem = stackItem, tested = tested,
        slotPlayer = slotPlayer, holder = holder, affected = affected))

    /** Last known information of [id] as everyone can see it now (CR 608.2h, D33). */
    fun snapshot(id: ObjectId): ObjectSnapshot? {
        val o = state.obj(id) ?: return null
        return ObjectSnapshot(
            id = id, owner = o.owner, controller = board.controller(id), zone = o.zone,
            characteristics = view[id]?.characteristics, counters = o.counters, damage = o.damage, tapped = o.tapped,
            token = o.isToken, attachedTo = o.attachedTo, cast = o.cast, linked = o.linked, statuses = arcanum.engine.state.snapshotStatuses(o),
            marks = o.marks,
            frontFaceCost = arcanum.engine.query.FrontFaces.cost(state, o),
            stationsWithToughness = view[id]?.has { it == arcanum.api.Mechanic.StationsWithToughness } == true,
            cantBeCopied = view[id]?.has { it == arcanum.api.Mechanic.CantBeCopied } == true,
            basePower = view[id]?.modifiedBasePower,
        ).inCombatOf(state)
    }
}

internal fun Recorder.snapshot(): Snapshot = Snapshot(state, trial = trial)

/**
 * A decision's id: [what] is asked of [player] after the game's [GameState.inputCount] inputs. Nothing but an input
 * changes it (not state-based actions, triggers, timestamps or a host's reorder of a library), so the same question asked
 * again after an undo is the same decision, and a question asked after another input is a new one.
 */
internal fun decisionId(state: GameState, player: PlayerId, what: String): DecisionId =
    DecisionId("$what@${player.value}#${state.inputCount}")

/** The prefix of the ids an [arcanum.engine.action.Asker] gives its questions in a step: [what], after the game's
 * [GameState.inputCount] inputs ([decisionId]'s rule; the questions of one step are numbered in the order asked). */
internal fun askerPrefix(state: GameState, what: String): String = "$what#${state.inputCount}"

/** The changes recorded since [from] that a cancel would take back: everything but the open decision's bookkeeping
 * and the input count. */
internal fun Recorder.madeSince(from: Int): List<Change> =
    changes.subList(from, changes.size).filterNot { it is Change.PendingSet || it is Change.InputCounted }

/** Shorthand for a finished flow. */
internal val done: Progress get() = Progress.Done
