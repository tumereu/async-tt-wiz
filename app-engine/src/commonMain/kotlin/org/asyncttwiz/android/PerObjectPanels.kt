package org.asyncttwiz.android

import arcanum.engine.Engine
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import org.asyncttwiz.automatum.ObjectAnswers
import org.asyncttwiz.protocol.game.PerObjectAnswers

/**
 * STK-254 (owner, 2026-12-15, problem report 6QKG9L): the rows of the panel of a question asked once per object ("For each creature, its
 * controller sacrifices it unless they pay X life", [arcanum.engine.Pending.about]) for its chooser: the objects of the step they answer
 * for, one per row in the order asked, answered one at a time: those already answered with their answer in words (HIS-289's, as chosen:
 * "pay 4 life", "don't pay"), the one asked now ([current]), then those still to come ([PerObjectRow.Step.Later]).
 */
data class PerObjectChooser(val rows: List<PerObjectRow>) {
    /** The row of the object asked about now. */
    val current: PerObjectRow? get() = rows.firstOrNull { it.step == PerObjectRow.Step.Current }

    /** The rows in a few words, for the log. */
    val said: String get() = rows.joinToString { r -> "${r.about} ${when (val s = r.step) {
        is PerObjectRow.Step.Answered -> "\"${s.words}\""
        PerObjectRow.Step.Current -> "asked now"
        PerObjectRow.Step.Later -> "later"
    }}" }

    companion object {
        /**
         * The chooser panel's rows for [viewer] on [state], or null when its open decision isn't a per-object one of theirs. Those to come
         * are the step's later objects ([arcanum.engine.Pending.group]) that [viewer] will be asked about, as far as the board tells: the
         * objects of a controller whose earlier objects [viewer] answered for, or with no such answer yet, those [viewer] controls, unless
         * the step has asked one player about other players' objects (then all of them). [names]: the players' names, for an answer that
         * names a player; [controller]: who controls an object now.
         */
        fun of(state: GameState, viewer: PlayerId, names: Map<String, String> = emptyMap(),
            controller: (ObjectId) -> PlayerId? = viewController(state)): PerObjectChooser? {
            val pending = state.pending ?: return null
            if (pending.about.isEmpty() || pending.decision.player != viewer) return null
            val item = ObjectAnswers.item(pending, state)
            val asked = pending.answered.map { it.about to it.decision.player } + (pending.about to pending.decision.player)
            // Whose objects each player was asked about so far
            val answerer = HashMap<PlayerId, PlayerId>()
            for ((about, player) in asked) about.firstNotNullOfOrNull(controller)?.let { answerer.getOrPut(it) { player } }
            val acrossPlayers = answerer.entries.firstOrNull { it.key != it.value }?.value
            fun answers(about: List<ObjectId>): Boolean {
                val c = about.firstNotNullOfOrNull(controller) ?: return false
                return (answerer[c] ?: acrossPlayers ?: c) == viewer
            }
            val at = pending.group.indexOf(pending.about)
            val later = if (at < 0) emptyList() else pending.group.drop(at + 1).filter(::answers)
            val rows = pending.answered.filter { it.decision.player == viewer }.map { a ->
                PerObjectRow(a.about, PerObjectRow.Step.Answered(EngineEventText.objectAnswerWords(a.decision, a.answer, done = false,
                    sacrificed = false, hidden = false, item = item, objects = { ids -> objectNames(state, ids) },
                    player = { p -> playerName(p, viewer, names) })))
            } + PerObjectRow(pending.about, PerObjectRow.Step.Current) + later.map { PerObjectRow(it, PerObjectRow.Step.Later) }
            return PerObjectChooser(rows)
        }

        /** Who controls each object on [state] now, as its view says (CR 108.4), worked out once. */
        private fun viewController(state: GameState): (ObjectId) -> PlayerId? {
            val view by lazy { Engine.view(state) }
            return { id -> view[id]?.controller ?: state.obj(id)?.let { it.controller ?: it.owner } }
        }
    }
}

/** STK-254, STK-257: one object's row: the objects it is [about] and how far it is ([step]). */
data class PerObjectRow(val about: List<ObjectId>, val step: Step) {
    sealed interface Step {
        /** Answered: the answer in [words]. */
        data class Answered(val words: String) : Step
        /** Asked now. */
        data object Current : Step
        /** Still to come. */
        data object Later : Step
    }
}

/**
 * STK-257 (owner, 2026-12-15, problem report 6QKG9L): the panel every player who didn't give them all gets once a question asked once
 * per object is answered to its end ([PerObjectAnswers]): its [title] ("Alice chose · Killing Wave", "You chose" from the chooser's
 * side, every chooser in the order they answered) and every object's row with its answer as it came out ("paid 4 life", "sacrificed",
 * "didn't pay", HIS-289's words), all at once; a secret choice's answer "a secret choice" to all but its chooser (TBL-193).
 */
data class PerObjectReveal(val title: String, val rows: List<Row>) {
    /** One object's [about] and its answer in [words]. */
    data class Row(val about: List<ObjectId>, val words: String)

    companion object {
        /** [answers] for [viewer]: [sourceName] names what asked; [item] is it as it was on the Stack (its announced X); [state] names
         * the cards an answer chose. */
        fun of(answers: PerObjectAnswers, viewer: PlayerId, names: Map<String, String>, sourceName: String?, item: StackItem?,
            state: GameState?): PerObjectReveal {
            val who = answers.choosers.mapIndexed { i, p ->
                if (p == viewer) (if (i == 0) "You" else "you") else org.asyncttwiz.automatum.PlayerNames.of(names, p.value, "The other player", "PerObjectReveal")
            }
            val title = listed(who) + " chose" + (sourceName?.let { " · $it" } ?: "")
            val rows = answers.rows.map { r ->
                Row(r.about, EngineEventText.objectAnswerWords(r.decision, r.answer, done = true, sacrificed = r.sacrificed,
                    hidden = r.secret && r.decision.player != viewer, item = item, objects = { ids -> objectNames(state, ids) },
                    player = { p -> playerName(p, viewer, names) }))
            }
            return PerObjectReveal(title, rows)
        }
    }
}

/** [parts] as a natural list ("A", "A and B", "A, B and C"). */
private fun listed(parts: List<String>): String =
    if (parts.size <= 1) parts.firstOrNull().orEmpty() else parts.dropLast(1).joinToString(", ") + " and " + parts.last()

private fun objectNames(state: GameState?, ids: List<ObjectId>): String =
    if (ids.isEmpty()) "nothing" else listed(ids.map { id -> state?.obj(id)?.definition?.faces?.firstOrNull()?.name ?: "a card" })

private fun playerName(player: PlayerId, viewer: PlayerId, names: Map<String, String>): String =
    if (player == viewer) "you" else org.asyncttwiz.automatum.PlayerNames.of(names, player.value, "the other player", "PerObjectPanels")
