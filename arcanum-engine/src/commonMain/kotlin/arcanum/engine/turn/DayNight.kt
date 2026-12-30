package arcanum.engine.turn

import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.engine.action.Act
import arcanum.engine.casting.Snapshot
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.query.History
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.view.View

/**
 * Day and night (CR 732) with daybound and nightbound (CR 702.145): the game's designation is its
 * [arcanum.engine.state.GameStatus.DayNight] (read here as 0 neither, [Evaluator.DAY], [Evaluator.NIGHT]). It becomes day when a player controls a daybound
 * permanent and it's neither (702.145d), night when a nightbound one and no daybound one (702.145g); in the untap step the previous
 * turn's spells may change it (732.2); daybound permanents transform as it becomes night and nightbound ones as it becomes day (702.145b, e;
 * [set]), or at once when one doesn't match later (702.145c, f; [check]), and a daybound card enters transformed at night (702.145b).
 */
internal object DayNight {
    fun of(state: GameState): Int = when (state.statuses.firstOrNull { it is arcanum.engine.state.GameStatus.DayNight }
        ?.let { (it as arcanum.engine.state.GameStatus.DayNight).night }) {
        true -> Evaluator.NIGHT
        false -> Evaluator.DAY
        null -> 0
    }

    private fun status(value: Int): arcanum.engine.state.GameStatus? =
        if (value == 0) null else arcanum.engine.state.GameStatus.DayNight(night = value == Evaluator.NIGHT)

    /** It becomes day or night; "day becomes night" and "night becomes day" are events (CR 732.1a). cr 36, CR 702.145b, e: the front-face-up daybound
     * permanents transform as it becomes night, the back-face-up nightbound ones as it becomes day: part of that event, before anything else happens
     * and before what triggers on it is looked for. */
    fun set(act: Act, value: Int) {
        val before = of(act.state)
        if (before == value) return
        act.record(Change.GameStatusChanged(status(before), status(value)))
        transform(act, act.view())
        if (before != 0) act.record(Change.Happened(GameEvent.DayNightChanged(night = value == Evaluator.NIGHT)))
    }

    /** CR 732.2: as the turn of [state] begins, [previous]'s spells cast during the turn before decide. */
    fun untapCheck(act: Act, previous: arcanum.engine.state.PlayerId, previousTurn: Int) {
        val now = of(act.state)
        if (now == 0) return
        val snap = Snapshot(act.state)
        val cast = History.count(Evaluator(snap.board, Context(you = previous)), EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You), Measure.Events,
            turn = previousTurn)
        if (now == Evaluator.DAY && cast == 0) set(act, Evaluator.NIGHT)
        else if (now == Evaluator.NIGHT && cast >= 2) set(act, Evaluator.DAY)
    }

    // cr 54
    /** [check], where no state-based actions are checked: between the instructions of a resolving spell or ability and in the untap step (CR 702.145c, d, f, g:
     * "this happens immediately"). What transforms isn't what the instruction being followed made. */
    fun atOnce(act: Act) {
        if (of(act.state) == 0 && act.state.objects.values.none { o -> o.definition.faces.any { f -> f.abilities.any { it == Keyword.Daybound || it == Keyword.Nightbound } } }) return
        val by = act.recorder.by
        act.recorder.by = null
        try { check(act, act.view()) } finally { act.recorder.by = by }
    }

    /** Checked with the state-based actions (not one of them, CR 702.145c, d, f, g) and [atOnce]: it becomes day or night for the daybound
     * and nightbound permanents there are, and those that don't match transform. */
    fun check(act: Act, view: View) {
        if (of(act.state) != 0) return transform(act, view)
        if (having(act.state, view, Keyword.Daybound).isNotEmpty()) set(act, Evaluator.DAY)
        else if (having(act.state, view, Keyword.Nightbound).isNotEmpty()) set(act, Evaluator.NIGHT)
    }

    private fun having(state: GameState, view: View, keyword: Keyword) =
        state.phasedIn.filter { id -> view[id]?.characteristics?.abilities.orEmpty().any { it.ability == keyword } }

    /** The daybound permanents front face up at night, or the nightbound ones back face up by day, transform (CR 702.145b, c, e, f). */
    private fun transform(act: Act, view: View) {
        val state = act.state
        val night = of(state) == Evaluator.NIGHT
        val day = of(state) == Evaluator.DAY
        // reaudit cr 10, CR 613.7m: transforming together, they get their new timestamps in APNAP order
        arcanum.engine.action.Actions.inTimestampOrder(state, (if (night) having(state, view, Keyword.Daybound).filter { state.obj(it)?.face == 0 } else emptyList()).plus(
            if (day) having(state, view, Keyword.Nightbound).filter { state.obj(it)?.face == 1 } else emptyList()), act::controllerOf).forEach { id ->
            // One before it may have made it transform already ("as this creature transforms into …")
            val o = act.state.obj(id)?.takeIf { it.face == if (night) 0 else 1 } ?: return@forEach
            // cr 54, CR 701.27a, 712.1, 712.7: a modal double-faced permanent too (one that is a copy of a daybound one); never into an instant or sorcery (701.27e)
            if (!doubleFaced(o)) return@forEach
            if (view[id]?.has { it == arcanum.api.Mechanic.CantTransform } == true) return@forEach // CR 701.27, 101.2
            // mid chunk 02: "As this permanent transforms into [face], …" happens as day or night transforms it too (CR 701.27i, 702.145c, f)
            arcanum.engine.resolution.Effects.turnOver(act, id)
        }
    }

    /** Whether [o] is represented by a double-faced card or token whose other face a permanent can have (CR 701.27a, e, 712.1). */
    private fun doubleFaced(o: GameObject): Boolean = (o.definition.layout == Layout.Transform || o.definition.layout == Layout.ModalDoubleFaced) &&
        o.definition.faces.getOrNull(1 - o.face)?.types.orEmpty().let { it.isNotEmpty() && arcanum.api.CardType.Instant !in it && arcanum.api.CardType.Sorcery !in it }

    /** CR 702.145b: whether [o] would enter transformed if it had daybound there: a double-faced card, at night. */
    fun mayEnterTransformed(state: GameState, o: GameObject): Boolean = of(state) == Evaluator.NIGHT && o.face == 0 && doubleFaced(o)
}
