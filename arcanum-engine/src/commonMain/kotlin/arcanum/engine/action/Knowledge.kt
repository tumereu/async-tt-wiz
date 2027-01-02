package arcanum.engine.action

import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.cardsSeen
import arcanum.engine.state.lookedAtBy
import arcanum.engine.state.mergedAbove
import arcanum.engine.state.mergedBelow
import arcanum.engine.view.View

/**
 * What each player may know (spec §7.0 "Hidden information"). The state always has full information; this says what a
 * host may show each player of it ([arcanum.engine.Host.visible], [arcanum.engine.Host.revealed]), and a player looking
 * at hidden cards is said by a [Change.Shown] ([Act.show]).
 */
internal object Knowledge {
    private val PUBLIC_ZONES = setOf(Zone.Battlefield, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command)

    /** Everyone may see [o] where it is (CR 400.2): face up in a public zone. */
    fun public(o: GameObject): Boolean = o.zone in PUBLIC_ZONES && !o.faceDown

    // cubes4 chunk 07
    /** The cards of [o], a merged permanent's every component's, that everyone may see where they are (CR 400.2, 731.2e). */
    fun publicCards(o: GameObject): List<ObjectId.Card> = if (o.zone !in PUBLIC_ZONES) emptyList()
        else (listOf(o.id) + (o.mergedAbove + o.mergedBelow).map { it.id }) - o.faceDownCards.toSet()

    /** Whether [player] may see what [o] is where it is: a public card, a card in their own hand or outside the game
     * (CR 402.3), a face-down permanent or spell they control (CR 708.5), a card they foretold (CR 702.143a); never a card in a
     * library or otherwise exiled face down (CR 406.3: only where an ability lets them look, [lookable]). [controller]: who controls it
     * now, after control-changing effects (cr 04, CR 708.5), when a view says; else as last noticed. */
    fun mayKnow(o: GameObject, player: PlayerId, controller: PlayerId = o.heldBy): Boolean = when {
        public(o) -> true
        // CR 103.2b, 702.139a: a companion revealed as the game began, still outside the game
        o.zone == Zone.Outside && arcanum.engine.state.ObjectStatus.RevealedCompanion in o.statuses -> true
        // jou fixes, CR 121.8: not one drawn while a spell is being cast or an ability activated, until it is
        o.zone == Zone.Hand -> o.owner == player && !o.faceDown
        o.zone == Zone.Outside -> o.owner == player
        o.faceDown && (o.zone == Zone.Battlefield || o.zone == Zone.Stack) -> controller == player
        // CR 702.106b: a face-down conspiracy in the command zone, its owner's
        o.faceDown && o.zone == Zone.Command -> o.owner == player
        // CR 702.143a: its owner may look at a foretold card
        o.faceDown && arcanum.engine.foretell.Foretell.mayLook(o, player) -> true
        // cr 61, CR 406.3: one once allowed to look at it
        o.faceDown && o.zone == Zone.Exile && player in o.lookedAtBy -> true
        else -> false
    }

    /** Objects [player] may see the identity of now: public ones, their own hand and cards outside the game, face-down
     * cards they may look at, and cards a "you may look at" ability lets them look at (CR 401.5 cards such as "look at
     * the top card of your library any time"); revealed ones ("play with the top card revealed") for everyone. While
     * [player] controls another player, also what that player may see of objects in the game (CR 724.4: not their cards
     * outside the game). */
    fun visible(state: GameState, view: View, player: PlayerId): Set<ObjectId> {
        // CR 701.20a: cards the step waiting on the open decision revealed on its way to it (Pending.reveals), to everyone
        val own = ownVisible(state, view, player) + components(state) + state.pending?.revealedIds.orEmpty().filter { state.obj(it) != null } +
            revealedForTriggers(state) + revealedForCosts(state) + forecast(state)
        val controlled = arcanum.engine.turn.Control.controlledBy(state, player) ?: return own
        return own + ownVisible(state, view, controlled).filter { state.obj(it)?.zone != Zone.Outside }
    }

    /** war sweep, CR 701.20a: "If the cost to cast a spell or activate an ability includes revealing a card, … the card remains revealed from
     * the time the spell or ability is announced until the time it leaves the stack": the cards the costs of the spells and abilities on the
     * Stack revealed ([arcanum.engine.casting.Payment.REVEALED_FOR_COST]; a copy of a spell revealed nothing), while each is the same object
     * (CR 400.7). */
    private fun revealedForCosts(state: GameState): List<ObjectId> = state.stack.mapNotNull { state.stackItems[it] }
        .filter { it.kind !is arcanum.engine.state.StackItemKind.SpellCopy }
        .flatMap { (it.names[arcanum.engine.casting.Payment.REVEALED_FOR_COST] as? arcanum.engine.state.NamedValue.Objects)?.ids.orEmpty() }
        .filter { state.obj(it) != null }

    // cr 69
    /** CR 702.57b: the cards in hands that a forecast ability was activated of during this upkeep step. */
    private fun forecast(state: GameState): List<ObjectId> = state.players.flatMap { it.hand }.filter { arcanum.engine.state.ObjectStatus.ForecastRevealed in state.obj(it)?.statuses.orEmpty() }

    /** CR 702.57b: [step] begins: unless it is an upkeep step, no card stays revealed for a forecast ability. */
    fun endForecast(recorder: arcanum.engine.change.Recorder, step: arcanum.api.TurnStep) {
        if (step != arcanum.api.TurnStep.Upkeep) forecast(recorder.state).forEach { id ->
            arcanum.engine.change.Changes.status(recorder.state, id, arcanum.engine.state.ObjectStatus.ForecastRevealed.key, null)?.let(recorder::record)
        }
    }

    /** war fixes, CR 701.20a: "If revealing a card causes a triggered ability to trigger, the card remains revealed until that triggered
     * ability leaves the stack": the cards revealed for the triggered abilities ("Whenever you reveal …", miracle's) waiting to be put on the
     * Stack or on it, while each is the same object (CR 400.7). */
    private fun revealedForTriggers(state: GameState): List<ObjectId> {
        fun onReveal(ability: arcanum.api.Ability?) = ((ability as? arcanum.api.Ability.Triggered)?.trigger as? arcanum.api.Trigger.On)?.events
            ?.let { events -> events.isNotEmpty() && events.all { it is arcanum.api.EventPattern.Reveal } } == true
        val placing = generateSequence(state.pending?.continuation) { it.then }
            .filterIsInstance<arcanum.engine.decision.Continuation.PlacingTriggers>().flatMap { it.waiting }
        val events = state.stack.mapNotNull { state.stackItems[it] }.filter { onReveal(it.ability) }.mapNotNull { it.event } +
            (state.triggered + placing).filter { onReveal(it.ability) }.map { it.event }
        return events.flatMap { e -> e.objects.filter { it.role == arcanum.api.EventRole.Object }.flatMap { it.ids } }.filter { state.obj(it) != null }
    }

    /** cr 04: a merged permanent's other cards that lie face up are seen by everyone, each as the object it was as it merged
     * ([arcanum.engine.state.MergedPart.id]), under a face-down card too (CR 731.2e): their owner orders them as they leave (CR 731.3a). */
    private fun components(state: GameState): List<ObjectId> = state.battlefield.mapNotNull { state.obj(it) }.filter { it.merged }
        .flatMap { o -> (o.mergedAbove + o.mergedBelow).filterNot(o::faceDown).map { it.id } }

    private fun ownVisible(state: GameState, view: View, player: PlayerId): Set<ObjectId> {
        fun controller(o: GameObject) = view[o.id]?.controller?.takeIf { !o.phasedOut } ?: o.heldBy
        val seen = state.objects.values.filter { o -> mayKnow(o, player, controller(o)) }.map { it.id }.toSet() +
            lookable(state, view).filter { (_, looker) -> looker == null || looker == player }.map { it.first }
        val hidden = state.battlefield.mapNotNull { state.obj(it) }.filter { it.merged && faceDownSeen(it, player, controller(it), it.id in seen) }
        return if (hidden.isEmpty()) seen else seen + hidden.flatMap(::covered)
    }

    /** ktk fixes 3: whether [player] may look at the face-down cards of merged permanent [o]: of a face-down one, whoever may look at it ([looked];
     * ktk sweep, CR 708.5); under a face-up card (CR 731.2e), its [controller] (CR 708.5) and nobody else: it is no face-down permanent, which an effect
     * could let others look at. */
    private fun faceDownSeen(o: GameObject, player: PlayerId, controller: PlayerId, looked: Boolean): Boolean = if (o.faceDown) looked else controller == player

    /** The face-down cards of merged permanent [o] by the ids they are seen by, but for a face-down permanent's own (its [GameObject.id]). */
    private fun covered(o: GameObject): List<ObjectId.Card> = o.faceDownCards.filter { it != o.id } + listOfNotNull(o.coveredCard.takeIf { o.coversOwnCard })

    /** Objects only [player] may see (I-D18): visible to them and not to some other player still in the game (their
     * hand and cards outside the game, face-down cards they control, cards only they may look at). Library cards nobody
     * may look at aren't among them. What a controlling player sees of them (CR 724.4) doesn't count. */
    fun privateTo(state: GameState, view: View, player: PlayerId): Set<ObjectId> {
        val others = state.players.filter { it.id != player && !it.lost }.map { ownVisible(state, view, it.id) }
        return ownVisible(state, view, player).filter { id -> others.any { id !in it } }.toSet()
    }

    /** The reveals ([GameEvent.Revealed]) [recorder] recorded since [mark]: those of a step about to be taken back as it stops for a
     * decision, kept with it ([arcanum.engine.Pending.reveals]). */
    fun revealsSince(recorder: arcanum.engine.change.Recorder, mark: Int): List<Change.Happened> =
        recorder.changes.subList(mark.coerceAtMost(recorder.changes.size), recorder.changes.size)
            .filterIsInstance<Change.Happened>().filter { it.event is GameEvent.Revealed }

    // jou fixes
    /** Whether what [recorder] recorded since [mark] moved a card from a library to where a player sees it (not one drawn face down, CR 121.8), or
     * revealed or showed one: an action that did can't be reversed (CR 734.1). */
    fun libraryCardsSeen(recorder: arcanum.engine.change.Recorder, mark: Int): Boolean {
        val made = recorder.changes.subList(mark.coerceAtMost(recorder.changes.size), recorder.changes.size)
        val moves = made.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.filter { it.before.zone == Zone.Library && it.after.zone != Zone.Library }
        fun ofLibrary(id: ObjectId) = recorder.state.obj(id)?.zone == Zone.Library || moves.any { it.before.id == id }
        // drawn face down and turned up since, once the ability it was drawn for was activated
        val turnedUp = made.filterIsInstance<Change.Status>().filter { it.flag == arcanum.engine.state.StatusFlag.FaceDown && !it.after }.map { it.id }.toSet()
        return moves.any { !it.after.faceDown || it.after.id in turnedUp } || made.any { c ->
            (c as? Change.Shown)?.ids?.any(::ofLibrary) == true || ((c as? Change.Happened)?.event as? GameEvent.Revealed)?.ids?.any(::ofLibrary) == true }
    }

    /** CR 701.20a, 701.20e: the hidden cards a resolution's committed steps showed ([arcanum.engine.decision.Continuation.Resolving.shown]):
     * [before] and what [recorder] recorded since [mark], each card while it is the same object (one moved or shuffled away is a new one,
     * CR 400.7, 701.20d). One put back in another order stays: which cards they were is known, where each lies isn't said here. */
    fun shownSoFar(recorder: arcanum.engine.change.Recorder, mark: Int, before: List<Change.Shown>): List<Change.Shown> {
        val made = recorder.changes.subList(mark.coerceAtMost(recorder.changes.size), recorder.changes.size).filterIsInstance<Change.Shown>().map { Change.Shown(it.to, it.ids) }
        if (before.isEmpty() && made.isEmpty()) return before
        return (before + made).distinct().mapNotNull { shown ->
            shown.ids.filter { recorder.state.obj(it) != null }.takeIf { it.isNotEmpty() }?.let { Change.Shown(shown.to, it) }
        }
    }

    /** [arcanum.engine.Host.revealed]. */
    fun revealed(before: GameState, changes: List<Change>, viewer: PlayerId, beforeView: View? = null, afterView: View? = null): Set<CardId> {
        // ktk fixes 3: a merged permanent's cards each by itself (CR 731.2e), also those it hasn't become yet
        val known = before.cardsSeen(visible(before, beforeView ?: arcanum.engine.Engine.view(before), viewer))
        fun parts(o: GameObject) = o.mergedAbove + o.mergedBelow
        val existing = before.objects.values.flatMap { o -> listOf(o.card) + parts(o).map { it.id.card } }.toSet()
        val state = before.deepCopy()
        val shown = mutableSetOf<CardId>()
        // cr 20, CR 724.4: and what the player the viewer controls at that moment sees of objects in the game
        fun controlled(): PlayerId? = arcanum.engine.turn.Control.controlledBy(state, viewer)
        fun see(id: ObjectId) { state.obj(id)?.let { o ->
            fun look(player: PlayerId) {
                val looked = mayKnow(o, player)
                val under = o.merged && faceDownSeen(o, player, o.heldBy, looked)
                if (if (o.coversOwnCard) under else looked) shown += o.card
                if (looked || under) parts(o).forEach { if (under || !o.faceDown(it)) shown += it.id.card }
            }
            look(viewer)
            if (o.zone != Zone.Outside) controlled()?.let(::look)
        } }
        for (change in changes) {
            state.apply(change)
            val plain = (change as? Change.Reverted)?.change?.inverse() ?: change
            when (plain) {
                is Change.Shown -> {
                    val own = plain.to == null || plain.to == viewer
                    if (own || plain.to == controlled()) plain.ids.forEach { id -> shownCard(state, id)?.takeIf { own || state.obj(id)?.zone != Zone.Outside }?.let { shown += it } }
                }
                is Change.Happened -> (plain.event as? GameEvent.Revealed)?.ids?.forEach { id -> shownCard(state, id)?.let { shown += it } }
                is Change.ZoneChange -> plain.moves.forEach { see(it.after.id) }
                is Change.Status -> see(plain.id)
                is Change.Face -> see(plain.id)
                is Change.ControlStart -> see(plain.id)
                is Change.ObjectUpdated -> see(plain.after.id)
                // CR 701.20a: revealed by the step that waits on the decision set
                is Change.PendingSet -> plain.after?.revealedIds?.forEach { id -> state.obj(id)?.let { shown += it.card } }
                else -> {}
            }
        }
        shown += state.cardsSeen(visible(state, afterView ?: arcanum.engine.Engine.view(state), viewer))
        return shown.filterTo(mutableSetOf()) { it in existing && it !in known }
    }

    /** The card [id] names in [state]: an object there, or a component of a merged permanent on the battlefield; null when there is none. */
    private fun shownCard(state: GameState, id: ObjectId): CardId? = state.obj(id)?.card
        ?: state.battlefield.firstNotNullOfOrNull { on -> state.obj(on)?.let { o -> (o.mergedAbove + o.mergedBelow).firstOrNull { it.id == id } } }?.id?.card

    /** Cards a "you may look at … any time" ability lets a player look at (CR 401.5), with who may look (null: revealed
     * to everyone): applied to a player ("the top card of your library") or to the cards themselves. reaudit cr 13, CR 401.5: while a spell is
     * being cast or an ability activated (an open [Continuation.Announcing]) that changed a library (the card cast from its top), a library card
     * that is looked at or revealed only since then isn't, until it becomes cast or activated. */
    fun lookable(state: GameState, view: View): List<Pair<ObjectId, PlayerId?>> {
        val now = looks(state, view)
        val open = state.pending?.continuation as? arcanum.engine.decision.Continuation.Announcing ?: return now
        if (now.none { state.obj(it.first)?.zone == Zone.Library }) return now
        val changedLibrary = open.made.any { c -> c is Change.ZoneChange && c.moves.any { it.before.zone == Zone.Library || it.after.zone == Zone.Library } ||
            c is Change.Reorder && c.zone == Zone.Library }
        if (!changedLibrary) return now
        val before = state.deepCopy().also { s -> open.made.asReversed().forEach { s.apply(Change.Reverted(it)) } }
        val then = looks(before, arcanum.engine.Engine.view(before)).map { it.first }.toSet()
        return now.filter { (id, _) -> state.obj(id)?.zone != Zone.Library || id in then }
    }

    /** Who may look at what ([lookable]); [ending]: only by what may stop applying to them: a static ability, an effect that ends, "the player who controls …". */
    private fun looks(state: GameState, view: View, ending: Boolean = false): List<Pair<ObjectId, PlayerId?>> {
        fun reads(applied: arcanum.engine.view.AppliedMechanic, m: Mechanic.MayLookAt) = !ending || m.by != null ||
            applied.effect?.let { state.effects[it] }?.duration != arcanum.api.Duration.Indefinitely
        val board = arcanum.engine.query.ViewBoard(state, view)
        val toPlayers = view.players.values.flatMap { p ->
            p.mechanics.flatMap { applied ->
                val m = (applied.mechanic as? Mechanic.MayLookAt)?.takeIf { reads(applied, it) } ?: return@flatMap emptyList()
                val e = arcanum.engine.query.Evaluator(board, arcanum.engine.query.Context(applied.controller, applied.source, applied.names, affectedPlayer = p.id))
                e.objects(m.objects).map { it to (if (m.reveal) null else p.id) }
            }
        }
        val toObjects = view.objects.values.flatMap { o ->
            o.mechanics.flatMap { applied ->
                val m = (applied.mechanic as? Mechanic.MayLookAt)?.takeIf { reads(applied, it) } ?: return@flatMap emptyList()
                if (m.reveal) listOf(o.id to null) else lookers(state, board, applied, m).map { o.id to it }
            }
        }
        return (toPlayers + toObjects).filter { state.obj(it.first) != null }.distinct()
    }

    // cr 61
    /** CR 406.3: once a player is allowed to look at a card exiled face down, they may go on looking at it until it leaves exile, "even if the instruction allowing the
     * player to do so no longer applies": kept with the card ([arcanum.engine.state.ObjectStatus.LookedAtBy]) before anything can end that permission, but for one
     * an effect gives the same players for as long as the game lasts. */
    fun keepLooking(recorder: arcanum.engine.change.Recorder) {
        val state = recorder.state
        if (state.exile.none { state.obj(it)?.faceDown == true }) return
        looks(state, arcanum.engine.casting.Snapshot(state).view, ending = true).groupBy({ it.first }, { it.second }).forEach { (id, lookers) ->
            val o = state.obj(id)?.takeIf { it.zone == Zone.Exile && it.faceDown } ?: return@forEach
            val all = (o.lookedAtBy + lookers.filterNotNull()).distinct()
            arcanum.engine.change.Changes.status(state, id, arcanum.engine.state.ObjectStatus.LookedAtBy.KEY,
                arcanum.engine.state.ObjectStatus.LookedAtBy(all).takeIf { all.isNotEmpty() })?.let(recorder::record)
        }
    }

    /** cr 40: who may look at the card [m] is given to ([Mechanic.MayLookAt.by]). "The player who controls the permanent that exiled this card"
     * (CR 702.75a) is nobody once that permanent has left the battlefield: it is a new object then (CR 400.7); those it was go on looking ([keepLooking]). */
    private fun lookers(state: GameState, board: arcanum.engine.query.Board, applied: arcanum.engine.view.AppliedMechanic, m: Mechanic.MayLookAt): List<PlayerId> {
        val by = m.by ?: return listOf(applied.controller)
        if (by == Players.ControllerOf(Objects.Self) && applied.source?.let { state.obj(it) } == null) return emptyList()
        return arcanum.engine.query.Evaluator(board, arcanum.engine.query.Context(applied.controller, applied.source, applied.names)).players(by)
    }
}
