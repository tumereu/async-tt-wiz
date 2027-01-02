package org.asyncttwiz.android

import org.asyncttwiz.protocol.game.EnginePreferences
import arcanum.engine.Engine
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.game.Attention

/**
 * LOB-089 (problem report KX8GYS): the app log's plain record of what a game shows this player, so that a report can be read
 * without decoding its bundle: a line for what each board changed (cards into and out of the hand, drawn or played, the
 * battlefields, graveyards, exile and the Stack, life) and the whole board when the game opens and at each new turn. Only what
 * the player sees: of the other player's hand and of libraries, only how many cards.
 */
class GameLog(gameId: String, private val me: PlayerId) {
    private val game = "Game ${gameId.take(8)} seat ${me.value.take(8)}"
    private var last: Map<String, List<String>>? = null
    private var lastTurn: Int? = null
    private var logged: GameState? = null

    /** The lines to log for [state] now being shown: none when it is the board logged last or nothing listed changed. */
    fun shown(state: GameState): List<String> {
        if (state === logged) return emptyList()
        logged = state
        val zones = zones(state)
        val before = last
        val newTurn = lastTurn != state.turn.number
        last = zones
        lastTurn = state.turn.number
        if (before == null || newTurn) return listOf(board(state))
        val changed = zones.mapNotNull { (zone, cards) ->
            diff(before[zone].orEmpty(), cards).takeIf { it.isNotEmpty() }?.let { "$zone ${it.joinToString(", ")}" }
        }
        return if (changed.isEmpty()) emptyList() else listOf("$game ${at(state)}: ${changed.joinToString("; ")}")
    }

    /** The whole board of [state]; with [options] (what the player may do now, [Engine.options]), those too. */
    fun board(state: GameState, options: List<Input>? = null): String = buildString {
        append("$game ${at(state)}, active ${state.turn.active.value.take(8)}, priority ${state.priority.holder?.value?.take(8)}")
        state.pending?.let { append(", waiting for ${it.decision.player.value.take(8)}") }
        zones(state).forEach { (zone, cards) -> append("; $zone [${cards.joinToString(", ")}]") }
        options?.let { append("; can do [${it.mapNotNull { input -> describe(state, input) }.joinToString(", ")}]") }
    }

    /**
     * TRN-057 (reports P2XUER, 3WWPA8): a press of the main button, so that a report can tell a press from the device's own
     * steps: a tap or a [hold] of what it says ([label]) on the board [state] it was pressed on; with [newest], the board the
     * device had reached by then when it is at another point.
     */
    fun press(state: GameState, label: String, hold: Boolean, newest: GameState? = null): String = buildString {
        append("$game ${at(state)}: main button ${if (hold) "hold" else "tap"} \"$label\"")
        if (newest != null && at(newest) != at(state)) append(" (the device is at ${at(newest)})")
    }

    /**
     * LOB-089, report DH3QX6: the decision open on [state] the first time a board shows it: whose, what it asks and the cards
     * it offers, by name when it is this player's to answer (what their panel shows them), else by id. Null when none is open
     * or it was logged.
     */
    fun decision(state: GameState): String? {
        val d = state.pending?.decision
        if (d?.id == loggedDecision) return null
        loggedDecision = d?.id
        if (d == null || d is Decision.Random) return null
        val mine = arcanum.engine.Host.decider(state, d.player) == me
        val asked = when (d) {
            is Decision.ChooseObjects -> "\"${d.text}\" ${d.min}..${d.max} of ${d.options.map { if (mine) "${name(state, it)} ($it)" else "$it" }}"
            is Decision.Targets -> "slot ${d.slot} ${d.min}..${d.max} of ${d.options}"
            is Decision.May -> "\"${d.text}\""
            // STK-229: a pile choice's piles, a face-down one's cards by id only
            is Decision.ChooseOption -> "${d.options}" + d.piles?.let { piles -> " piles " +
                "${piles.first.map { if (mine) "${name(state, it)} ($it)" else "$it" }} / " +
                if (piles.secondFaceDown) "face down ${piles.second}" else "${piles.second.map { if (mine) "${name(state, it)} ($it)" else "$it" }}" }.orEmpty() +
                // STK-284: the ways to pay that can't be paid now
                if (d.unpayable.isEmpty()) "" else ", can't be paid now: ${d.unpayable}"
            else -> ""
        }
        // 6QKG9L: a decision asked once per object ("for each creature … unless they pay"): the object it is about, and the answers
        // its step was given before it for the other objects; a secret choice said so
        val pending = state.pending!!
        val about = pending.about.takeIf { it.isNotEmpty() }?.let { ids -> " about ${ids.map { "${name(state, it)} ($it)" }}" }.orEmpty() +
            if (pending.secret) " (secret)" else ""
        val earlier = pending.answered.takeIf { it.isNotEmpty() }?.let { list -> "; its step answered before: " + list.joinToString { a ->
            "${a.decision.player.value.take(8)} about ${a.about.map { name(state, it) }}: ${a.answer.toString().take(80)}" } }.orEmpty()
        // STK-291: a vote, with the votes given before this one
        val voting = pending.voting?.let { v -> "; a vote of ${v.voters.map { it.value.take(8) }}, given so far: " +
            v.votes.joinToString(prefix = "[", postfix = "]") { "${it.voter.value.take(8)} for ${name(state, it.choice)} (${it.choice})" } }.orEmpty()
        // STK-296: piles being made: those of the players before, and this one's so far
        val separating = pending.separating?.let { s -> fun piles(of: List<List<ObjectId>>) = of.map { pile -> pile.map { "${name(state, it)} ($it)" } }
            "; one of ${s.of} piles, made before by others " + s.made.joinToString(prefix = "[", postfix = "]") { "${it.player.value.take(8)}: ${piles(it.piles)}" } +
                ", by this player so far ${piles(s.now)}" }.orEmpty()
        // D10: the object it asks about (a copy's new targets name the spell or ability it copies, CR 707.10c)
        return ("$game ${at(state)}: asks ${d.player.value.take(8)}: ${d.kind} ${d.id.value}$about $asked${d.source?.let { " (source $it)" }.orEmpty()}" +
            earlier + voting + separating).take(MAX_DECISION)
    }
    private var loggedDecision: arcanum.engine.decision.DecisionId? = null

    /**
     * CMB-108: a declaration of blockers another player makes for the defending player ("you choose how those creatures block"): whose
     * blocks, who chooses them, and the creatures whose controller didn't pay their cost to block. Null when none is awaited or it was logged.
     */
    fun chosenBlocks(state: GameState): String? {
        val said = state.players.firstNotNullOfOrNull { p -> Attention.blocksChosenFor(state, p.id)?.let { chooser ->
            "$game ${at(state)}: the blocks of ${p.id.value.take(8)} are chosen by ${chooser.value.take(8)}" + (if (chooser == me) " (this player)" else "") +
                " against ${state.combat?.attackers.orEmpty().map { "${name(state, it.id)} (${it.id})" }}" +
                state.combat?.blockCostsDeclined.orEmpty().takeIf { it.isNotEmpty() }?.let { ids -> ", not paid for: ${ids.map { "${name(state, it)} ($it)" }}" }.orEmpty() } }
        if (said == loggedChosenBlocks) return null
        loggedChosenBlocks = said
        return said?.take(MAX_DECISION)
    }
    private var loggedChosenBlocks: String? = null

    /** TRN-172, TRN-174: whose turn (or combat) another player controls on [state] and who sees the table from whose side ([seat]), once per change; null when it
     * was logged or nobody has been controlled yet. */
    fun control(state: GameState, seat: String): String? {
        val now = state.control?.let { "${it.controller.value.take(8)}${if (it.controller == me) " (this player)" else ""} controls " +
            "${it.player.value.take(8)}${if (it.player == me) " (this player)" else ""}'s ${if (it.combatOnly) "combat" else "turn"} ${state.turn.number}" } ?: "nobody's turn is controlled"
        val said = "$now; the table from ${if (seat == me.value) "this player's own" else "${seat.take(8)}'s"} side"
        if (said == loggedControl) return null
        val first = loggedControl == null
        loggedControl = said
        return if (first && state.control == null && seat == me.value) null else "$game ${at(state)}: $said"
    }
    private var loggedControl: String? = null

    /**
     * HIS-288, HIS-289 (problem report 6QKG9L): the answers [event] (the board's last one) gave, once per event: whose decision, what it
     * was about (a decision asked once per object), whether secret, whether assumed, and the answer. Null when it gave none or was logged.
     */
    fun answers(event: org.asyncttwiz.protocol.game.GameEvent, state: GameState): String? {
        if (event.id == loggedAnswers) return null
        val answered = event.engine?.steps.orEmpty().mapNotNull { s ->
            val a = s.input as? Input.Answer ?: return@mapNotNull null
            val before = s.changes.firstNotNullOfOrNull { (it as? arcanum.engine.change.Change.PendingSet)?.before?.takeIf { p -> p.decision.id == a.decision } }
            "${a.decision.value} (${before?.decision?.kind ?: "decision not in the event"} of ${before?.decision?.player?.value?.take(8)}" +
                before?.about?.takeIf { it.isNotEmpty() }?.let { ids -> " about ${ids.map { "${name(state, it)} ($it)" }}" }.orEmpty() +
                (if (before?.secret == true) ", secret" else "") + (s.assumedBy?.let { ", assumed by ${it.value.take(8)}" }.orEmpty()) +
                "): ${a.answer.toString().take(200)}"
        }
        if (answered.isEmpty()) return null
        loggedAnswers = event.id
        return "$game ${at(state)}: event ${event.id.take(8)} by ${event.author.take(8)} answered ${answered.joinToString("; ")}".take(MAX_DECISION)
    }
    private var loggedAnswers: String? = null

    /** HIS-110: a reveal panel opening on [state], with the cards named as the panel shows them. */
    fun reveal(state: GameState, reveal: org.asyncttwiz.protocol.game.GameDevice.Reveal): String {
        val cards = reveal.cards.map { c -> state.current(c)?.definition?.faces?.firstOrNull()?.name ?: "hidden card" }
        // STK-257 (6QKG9L): every object's answer to a question asked once per object, as the panel words it
        reveal.answers?.let { answers ->
            // LOB-090 (fault report T2RDKG): every player it may name, by their account id as the log's other lines name them
            val ids = state.players.associate { it.id.value to it.id.value.take(8) }
            val shown = PerObjectReveal.of(answers, me, ids, null, reveal.item, state)
            return "$game ${at(state)}: per-object answers panel by ${answers.choosers.map { it.value.take(8) }} in ${reveal.event.take(8)}: " +
                answers.rows.zip(shown.rows).joinToString("; ") { (r, s) -> "${r.cards.map { c -> state.current(c)?.definition?.faces?.firstOrNull()?.name ?: "hidden card" }} " +
                    "(${r.decision.player.value.take(8)}${if (r.secret) ", secret" else ""}): ${s.words}" }
        }
        // STK-297: every player's piles and the picks
        reveal.piles?.let { p -> return "$game ${at(state)}: piles panel in ${reveal.event.take(8)}, by ${p.item}: " + p.picks.joinToString("; ") { pick ->
            "${pick.separated.player.value.take(8)} ${pick.separated.piles.map { pile -> pile.map { "${pick.nameOf(it)} ($it)" } }}, Pile ${pick.picked + 1} picked at random" } }
        // STK-291: a finished vote
        reveal.votes?.let { v -> return "$game ${at(state)}: votes panel in ${reveal.event.take(8)}, called by ${v.item}: " +
            v.votes.joinToString { "${it.voter.value.take(8)} for ${(it.choice as? ObjectId.Card)?.card?.let { c -> state.current(c) }?.definition?.faces?.firstOrNull()?.name} (${it.choice})" } }
        // STK-241..STK-245: a choice from among the cards, how it was answered, and what was bordered
        reveal.choice?.let { c ->
            fun named(ids: List<arcanum.engine.state.CardId>) = ids.map { id -> state.current(id)?.definition?.faces?.firstOrNull()?.name ?: "hidden card" }
            return "$game ${at(state)}: choice panel of ${c.chooser.value.take(8)}'s choice \"${c.text.take(80)}\" · ${reveal.sourceName}" +
                " (${if (c.chooser == me) "own" else "shown to this player"}${if (c.merged) ", in the place of ${reveal.by.value.take(8)}'s reveal" else ""}): " +
                "could be chosen ${named(c.options)}, all $cards, chosen ${c.chosen?.let(::named) ?: "not yet"} (${c.how})" +
                (if (reveal.random.isEmpty()) "" else ", at random ${named(reveal.random)}")
        }
        // HIS-114: why a move shows as a reveal: it took the cards out of a public pile into a zone hidden from the player
        // HIS-233: cards exiled face up from a library show as a reveal
        reveal.exiled?.let { return "$game ${at(state)}: reveal panel for cards exiled face up from ${it.owner.value.take(8)}'s library by " +
            "${reveal.by.value.take(8)} · ${reveal.sourceName}: $cards" }
        val left = reveal.left ?: return "$game ${at(state)}: reveal by ${reveal.by.value.take(8)} · ${reveal.sourceName}: $cards"
        return "$game ${at(state)}: reveal panel for cards that left a public pile for a hidden zone: ${reveal.by.value.take(8)} moved " +
            "$cards from ${left.owner.value.take(8)}'s ${left.from} to ${left.to} · ${reveal.sourceName}"
    }

    /** TRN-057, STK-053: the device itself passed this player's own main phase on [state], for [why] ([org.asyncttwiz.protocol.game.GameDevice.ownMainPass]). */
    fun ownMainPass(state: GameState, why: String) = "$game ${at(state)}: the device passed the player's own main phase: $why"

    /** TRN-057 (problem report UJP7DE): the player's End turn on [state] began, ended, was taken back or goes on, as [line]
     * says ([org.asyncttwiz.protocol.game.GameDevice.endTurnSaid]). */
    fun endTurn(state: GameState, line: String) = "$game ${at(state)}: End turn $line"

    /** SYS-063 (problem report DH9MW5): whether Quick answers a decision on [state] by itself, and why
     * ([org.asyncttwiz.protocol.game.GameDevice.quickAnswers]). */
    fun quickAnswer(state: GameState, line: String) = "$game ${at(state)}: $line"

    private fun at(s: GameState) = "turn ${s.turn.number} ${s.turn.step}"

    private fun zones(s: GameState): Map<String, List<String>> {
        val mine = s.player(me)
        val other = s.players.firstOrNull { it.id != me }
        return buildMap {
            put("life", listOf(mine.life.toString()))
            put("hand", mine.hand.map { name(s, it) })
            put("library", listOf("${mine.library.size} cards"))
            put("battlefield", s.battlefield.filter { s.obj(it)?.heldBy == me }.map { onTable(s, it) })
            put("graveyard", mine.graveyard.map { name(s, it) })
            other?.let { o ->
                put("their life", listOf(o.life.toString()))
                put("their hand", listOf("${o.hand.size} cards"))
                put("their library", listOf("${o.library.size} cards"))
                put("their battlefield", s.battlefield.filter { s.obj(it)?.heldBy == o.id }.map { onTable(s, it) })
                put("their graveyard", o.graveyard.map { name(s, it) })
            }
            put("exile", s.exile.map { name(s, it) })
            // Problem report WGEG3N: the crimes committed this turn (CR 700.13), for "as long as you've committed a crime this turn"
            s.eventsOf(s.turn.number).mapNotNull { (it as? arcanum.engine.change.Change.StackItemAdded)
                ?.takeIf { added -> arcanum.engine.change.Meaning.Crime in added.meanings }?.item?.controller }
                .takeIf { it.isNotEmpty() }?.let { crimes ->
                    put("crimes this turn", crimes.groupingBy { it }.eachCount().map { (p, n) -> "${if (p == me) "yours" else p.value.take(8)} $n" })
                }
            // D10 (MDLPM7): an entry that is no card by its id, what it is and what it copies, so copies and originals read apart
            put("stack", s.stack.map { id -> s.stackItems[id]?.takeIf { s.obj(id) == null }?.let { item ->
                org.asyncttwiz.automatum.ShownNames.logged(s, item) { source -> source?.let { name(s, it) }?.takeIf { it != "?" } } } ?: name(s, id) })
        }
    }

    private fun onTable(s: GameState, id: ObjectId) = name(s, id) + if (s.obj(id)?.tapped == true) " (tapped)" else ""

    private fun name(s: GameState, id: ObjectId): String {
        // Problem report JN5UQN: an option the step made before asking (connive's drawn card) is that card as it was before it
        val o: GameObject = s.obj(id) ?: return (id as? ObjectId.Card)?.let { c -> s.objects.values.firstOrNull { it.card == c.card } }
            ?.let { "${it.definition?.faces?.getOrNull(it.face)?.name ?: "hidden card"} (made in this step; before it in ${it.zone})" } ?: "?"
        if (o.faceDown && o.heldBy != me) return "face-down card"
        val name = o.definition?.faces?.getOrNull(o.face)?.name ?: return "hidden card"
        return if (o.faceDown) "$name (face down)" else name
    }

    private fun describe(s: GameState, input: Input): String? = when (input) {
        is Input.Cast -> "cast ${name(s, input.card)}"
        is Input.PlayLand -> "play ${name(s, input.card)}"
        is Input.Activate -> "activate ${name(s, input.source)}"
        is Input.PassPriority -> "pass"
        else -> null
    }

    private fun diff(old: List<String>, new: List<String>): List<String> {
        val gone = old.toMutableList()
        val came = new.filterNot { gone.remove(it) }
        return came.map { "+$it" } + gone.map { "-$it" }
    }

    companion object {
        private const val MAX_DECISION = 1200

        /** What [Engine.options] lists now, for the report's last board; none when it can't be worked out. */
        fun options(state: GameState, me: PlayerId): List<Input> = runCatching {
            (Engine.options(state, me, EnginePreferences.of(state)) + Attention.declarationsBy(state, me)).distinct() }.getOrDefault(emptyList())
    }
}
