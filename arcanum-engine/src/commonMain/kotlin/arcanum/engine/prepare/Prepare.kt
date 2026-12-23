package arcanum.engine.prepare

import arcanum.engine.state.prepareSpellOf
import arcanum.api.CardDefinition
import arcanum.api.Layout
import arcanum.api.ObjectMark
import arcanum.api.Zone
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.casting.snapshot
import arcanum.engine.change.Change
import arcanum.engine.change.Placed
import arcanum.engine.change.Recorder
import arcanum.engine.state.CopiableValues
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StatusFlag
import arcanum.engine.state.TokenIds

/**
 * Preparation cards (CR 723): a permanent with a prepare spell (copiable values of [Layout.Prepare], their second face, CR
 * 723.2b) becomes prepared ([ObjectMark.Prepared]); as it does, its controller creates a copy of it in exile with only the
 * prepare spell's characteristics (723.3c), a copy of a card ([GameObject.copyOfCard]) linked to it by
 * [GameObject.prepareSpellOf]; phasing in prepared, it creates a new one. The copy stays in exile while the permanent stays on the battlefield prepared (an exception to
 * CR 704.5e), and its controller may cast it then; the permanent loses the designation as the copy becomes cast (723.3c, 601.2i).
 */
internal object Prepare {
    /** Whether copiable values have a prepare spell (CR 723.2a, b): of a double-faced object whose faces are multi-part, its face up
     * (CR 712.6). */
    fun hasPrepareSpell(values: CopiableValues?): Boolean = values != null && values.faceUp.let { it.layout == Layout.Prepare && it.faces.size > 1 }

    /** [id] becomes prepared (CR 723.3a, c): only with a prepare spell and not when it already is. */
    fun becomePrepared(act: Act, id: ObjectId) {
        val o = act.obj(id) ?: return
        val shown = act.view()[id]
        val values = shown?.copiable?.faceUp
        if (o.zone != Zone.Battlefield || !hasPrepareSpell(values) || ObjectMark.Prepared in o.marks) return
        // A copy left from an earlier designation goes first (the designation can't be held twice)
        removeCopies(act.recorder, id)
        Actions.tapStatus(act, id, StatusFlag.Marked(ObjectMark.Prepared), true)
        createCopy(act.recorder, id, values, act.controllerOf(id) ?: o.owner)
    }

    /** cr 15: [ids] have just phased in: the controller of each prepared one creates a copy of its prepare spell anew, the one from before it
     * phased out having ceased to exist (CR 723.3c, 702.26b). */
    fun phasedIn(recorder: Recorder, ids: Collection<ObjectId>) {
        val prepared = ids.filter { id -> recorder.state.obj(id)?.let { ObjectMark.Prepared in it.marks && !it.phasedOut } == true }
        if (prepared.isEmpty()) return
        val snap = recorder.snapshot()
        prepared.forEach { id ->
            val values = snap.view[id]?.copiable?.faceUp
            removeCopies(recorder, id)
            if (hasPrepareSpell(values)) createCopy(recorder, id, values, snap.board.controller(id) ?: recorder.state.objOrThrow(id).owner)
        }
    }

    /** CR 723.3c: [controller] creates the copy of [id], of copiable [values], in exile. */
    private fun createCopy(recorder: Recorder, id: ObjectId, values: CopiableValues?, controller: arcanum.engine.state.PlayerId) {
        val card = id as? ObjectId.Card ?: return
        val state = recorder.state
        val copy = GameObject(
            id = ObjectId.Card(TokenIds.token("prepare:${card.card.value}@${state.nextTimestamp()}", 0), 0),
            owner = controller, zone = Zone.Exile,
            definition = CardDefinition(Layout.Normal, listOf(values!!.faces[1])),
            timestamp = state.nextTimestamp(), statuses = listOf(arcanum.engine.state.ObjectStatus.CopyOfCard, arcanum.engine.state.ObjectStatus.PrepareSpellOf(card)).sortedBy { it.key },
        )
        recorder.record(Change.Created(listOf(Placed(copy, state.zone(Zone.Exile, controller).size)), listOf(arcanum.engine.change.Meaning.CardCopied)))
    }

    /** [id] becomes unprepared (CR 723.3b); its copy ceases to exist. */
    fun unprepare(act: Act, id: ObjectId) {
        val o = act.obj(id) ?: return
        if (ObjectMark.Prepared !in o.marks) return
        Actions.tapStatus(act, id, StatusFlag.Marked(ObjectMark.Prepared), false)
        removeCopies(act.recorder, id)
    }

    private fun removeCopies(recorder: Recorder, id: ObjectId) {
        recorder.state.objects.values.filter { it.prepareSpellOf == id && it.zone == Zone.Exile }.forEach { copy ->
            recorder.record(Change.Removed(listOf(Placed(copy, recorder.state.positionOf(copy.id)))))
        }
    }

    /** CR 601.2i, 723.3c: the permanent whose prepare spell [spell] is loses the designation as it becomes cast. */
    fun onCast(recorder: Recorder, spell: ObjectId) {
        val of = recorder.state.obj(spell)?.prepareSpellOf ?: return
        val permanent = recorder.state.obj(of) ?: return
        if (ObjectMark.Prepared in permanent.marks) recorder.record(Change.Status(of, StatusFlag.Marked(ObjectMark.Prepared), true, false))
    }

    /** Whether [o] is a prepared permanent's copy that stays in exile (CR 723.3c, an exception to 704.5e): not while that permanent is phased
     * out, treated as though it didn't exist (cr 15, CR 702.26b). */
    fun keptInExile(state: GameState, o: GameObject): Boolean {
        if (o.zone != Zone.Exile) return false
        val of = o.prepareSpellOf ?: return false
        val permanent = state.obj(of) ?: return false
        return permanent.zone == Zone.Battlefield && !permanent.phasedOut && ObjectMark.Prepared in permanent.marks
    }
}
