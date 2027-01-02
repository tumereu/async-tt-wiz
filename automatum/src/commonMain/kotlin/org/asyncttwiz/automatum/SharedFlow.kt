package org.asyncttwiz.automatum

import org.asyncttwiz.protocol.game.EnginePreferences
import arcanum.api.TurnStep
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.Inspect
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.setup.result
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.MtgRef

/**
 * Priority, resolution and triggers through the engine as **shared flows** (integration spec I-D8, I-D11, §3 I2): each
 * engine call is sent as its own batch as it happens, the open decision is kept in the game (the continuation record),
 * and either player may answer it (D11). Built on [board] with full information (I-D17, I-D27: the client holds
 * every card; what a player is shown is the app's business).
 *
 * [pass] ("Let it resolve"), [step] (the step button, §3 I3) and [answer] each give the [EngineRun] whose own inputs a
 * game on engine state sends ([of]); the device then makes the passes that follow by itself (I-D56 step C).
 */
class SharedFlow private constructor(
    /** The board the flow is on. */
    val board: BoardState,
    /** A fresh run on [board]'s engine state. */
    private val call: () -> EngineRun,
) {
    /** The board as the engine sees it (nothing of [board] is changed by looking). */
    private val view: EngineRun = call()

    /** The engine state of the board (names, options of the open decision). */
    val state: GameState get() = view.working

    /** The open decision of the board's shared flow, or null when none is open. A division given early ([early], I-D33) is
     * its suggestion, so the panel shows it pre-filled. */
    val decision: Decision? by lazy {
        val open = view.pending?.decision
        val given = early
        if (open is Decision.Divide && given is PreAnswer.Division)
            open.copy(suggested = given.shares.map { arcanum.engine.decision.Share(view.ids.target(it.target), it.amount) })
        else open
    }

    /** Who holds priority with something on the Stack and nothing to decide: the player who may respond or let the top
     * resolve. Null otherwise (on an empty Stack the step button passes, [step]). */
    val priority: String? get() = state.takeIf { it.pending == null && it.stack.isNotEmpty() && it.result == null }
        ?.priority?.holder?.value

    /** Who holds priority now with nothing to decide (an empty Stack too), or null. In an untap step nobody holds it
     * (CR 502.4): the active player is the one whose pass ends the step there ([StepFlow.resting]; the first turn
     * begins after the opening). */
    val holder: String? get() = state.takeIf { it.pending == null && it.result == null }?.let { s ->
        s.priority.holder?.value ?: s.turn.active.value.takeIf { StepFlow.resting(s) } }

    /** The player who declares attackers or blockers now (CR 508.1, 509.1; CMB-108: who chooses them, [Host.decider]): nobody holds priority until they do; null
     * when no declaration is awaited. */
    val declaring: String? get() = state.takeIf { it.pending == null && it.result == null && it.priority.holder == null }?.let { s ->
        Engine.options(s, s.turn.active, EnginePreferences.of(s)).firstOrNull { it is Input.DeclareAttackers }?.let { Host.decider(s, s.turn.active).value }
            ?: s.players.firstOrNull { p -> Engine.options(s, p.id, EnginePreferences.of(s)).any { it is Input.DeclareBlockers } }?.let { Host.decider(s, it.id).value }
    }

    /** The top of the Stack, which resolves next (CR 405.5); null when the Stack is empty. */
    val top: StackItem? get() = state.stack.lastOrNull()?.let { state.stackItems[it] }

    /** The printed text of [item]'s ability (a spell's text, an ability's line), when it has one. */
    fun text(item: StackItem): String? = CastFlow.text(item.ability)

    /** [player] passes priority ("Let it resolve", CR 117.3d); both passing in a row resolves the top of the Stack
     * (CR 117.4). */
    fun pass(player: String): EngineRun = call().apply { perform(Input.PassPriority(PlayerId(player))) }

    /**
     * The step button with Automatum on (§3 I3, TRN-007): [player], who holds priority, passes ([StepFlow.pass]).
     * @throws IllegalArgumentException when [player] doesn't hold priority or a decision is open (nothing changes).
     */
    fun step(player: String): EngineRun = call().apply { StepFlow.pass(this, player) }

    /**
     * Declares what ATW's lanes hold (the step button in the declare attackers or blockers step, CR 508.1, 509.1), with
     * the attacker's choices ([CombatFlow.withChoices]); with [autotap] the mana of costs to attack or block is paid with the engine's suggestion (CR 508.1h, 509.1d),
     * as [pick] takes it from the payment. CMB-098: [paying], the costs panel's payment of the declaration's mana (CR 508.1h–j,
     * 509.1d–f), is made with exactly those uses instead.
     * @throws CombatRefused when the engine refuses the declaration (nothing changes).
     * @throws IllegalArgumentException when [paying] is given and doesn't pay it, or the declaration asks no payment.
     */
    fun declare(autotap: Boolean = false, pick: (Decision.ManaPayment) -> List<ManaUse> = { it.suggestion },
        paying: List<ManaUse>? = null): EngineRun = call().apply {
        declareLanes(this, autotap && paying == null, pick)
        if (paying != null) {
            val asked = requireNotNull(pending?.decision as? Decision.ManaPayment) { "The declaration asks no payment" }
            perform(Input.Answer(asked.id, Answer.ManaPayment(paying)))
        }
    }

    /** The lanes' declaration with the attacker's choices made on [run], its costs' mana paid by itself with [autotap]. */
    private fun declareLanes(run: EngineRun, autotap: Boolean, pick: (Decision.ManaPayment) -> List<ManaUse> = { it.suggestion }) {
        val (attacks, blocks) = CombatFlow.lanes(board.combat)
        val s = run.working
        // CMB-036–CMB-038: with the attacker's choices; CMB-037: with [autotap] the costs' mana is paid by itself (I-D47)
        if (Engine.options(s, s.turn.active, EnginePreferences.of(s)).any { it is Input.DeclareAttackers })
            CombatFlow.declareAttackers(run, CombatFlow.withChoices(attacks, board), autotap, pick)
        else CombatFlow.declareBlockers(run, blocks, autotap, pick)
    }

    /**
     * CMB-098 (CR 508.1h, 509.1d): while attackers or blockers are awaited, the payment declaring what the lanes hold (with the
     * attacker's choices) asks of the declaring player, the mana of all its costs as one payment, which the costs panel makes
     * before anything is declared; null when nothing is declared now, the declaration asks no mana or the engine refuses it.
     */
    private val declarationPayment: Decision.ManaPayment? by lazy {
        if (decision != null) return@lazy null
        val player = declaring ?: return@lazy null
        try {
            call().run {
                declareLanes(this, autotap = false)
                (pending?.decision as? Decision.ManaPayment)?.takeIf { Host.decider(working, it.player).value == player }
            }
        } catch (_: IllegalArgumentException) {
            // A refused declaration too ([CombatRefused])
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    /**
     * Answers the open decision.
     * @throws IllegalArgumentException when the engine refuses [answer] (nothing changes).
     */
    fun answer(answer: Answer): EngineRun = answer(answer, emptyList())

    /**
     * Answers the open decision and then the orders that follow from the same choice ([then], I-D48). While the engine next asks the same player to put all the offered cards of the same source in order (a
     * [Decision.ChooseObjects] of all its options, as scry's "Order on top" and "Order on the bottom" after "Put on the
     * bottom", CR 701.22, or cards going to a graveyard together, STK-289), the order in [then] of those cards answers it in the same call;
     * so does one that also orders cards the engine doesn't ask about (a discarded card a replacement exiles instead, CR 614.6). An order the
     * engine doesn't ask (one card) is left out; whatever is still asked stays open. Piles made a question each (CR 700.3,
     * [arcanum.engine.Pending.separating]) are answered so too: [answer] the first asked now, [then] those after it but the last, in order.
     * @throws IllegalArgumentException when the engine refuses [answer] (nothing changes).
     */
    fun answer(answer: Answer, then: List<Answer.Objects>): EngineRun {
        val open = requireNotNull(decision) { "Nothing to answer" }
        return call().apply {
            perform(Input.Answer(open.id, answer))
            val left = then.toMutableList()
            // STK-296: the piles after the first, each of what is left then; one that has nothing left isn't asked
            while (left.isNotEmpty() && pending?.let { it.decision.player == open.player && it.separating?.now?.isNotEmpty() == true } == true) {
                val next = pending?.decision as? Decision.ChooseObjects ?: break
                perform(Input.Answer(next.id, Answer.Objects(left.removeAt(0).chosen.filter { it in next.options })))
            }
            while (left.isNotEmpty()) {
                val next = pending?.decision as? Decision.ChooseObjects ?: break
                if (next.player != open.player || next.source != open.source || next.min != next.options.size) break
                val order = left.firstOrNull { it.chosen.containsAll(next.options) } ?: break
                left.remove(order)
                perform(Input.Answer(next.id, Answer.Objects(order.chosen.filter { it in next.options })))
            }
        }
    }

    /**
     * Answers the open "which replacement applies first" (CR 616.1) with the player's preference list [preference] (its
     * options, the first applying first): the first of them applies, and while the engine asks the same player again
     * (CR 616.1f) among effects all in the list, the earliest of them in the list applies in the same call; a new one
     * stays asked ([ReplacementPreference]).
     * @throws IllegalArgumentException when the engine refuses an answer (nothing changes).
     */
    fun answerReplacements(preference: List<arcanum.engine.decision.ReplacementOption>): EngineRun {
        val open = requireNotNull(decision as? Decision.ChooseReplacement) { "No replacement to choose" }
        val first = requireNotNull(ReplacementPreference.preferred(open.options, preference)) { "Not a preference of these effects" }
        return call().apply {
            perform(Input.Answer(open.id, Answer.Replacement(first.index)))
            while (true) {
                val next = pending?.decision as? Decision.ChooseReplacement ?: break
                if (next.player != open.player) break
                val pick = ReplacementPreference.preferred(next.options, preference) ?: break
                perform(Input.Answer(next.id, Answer.Replacement(pick.index)))
            }
        }
    }

    /**
     * Answers the open division of combat damage with [shares] (null: the suggestion, I-D29, [CombatFlow.divide]): the damage
     * is dealt. A division a player gave early for the decision after it is applied on the way (I-D33).
     * @throws IllegalArgumentException when no division is open or the engine refuses [shares] (nothing changes).
     */
    fun divide(shares: Map<MtgRef, Int>?): EngineRun = call().apply { CombatFlow.divide(this, shares) }

    /** The early answer given for the open decision that the engine takes (I-D33, #8: given while the batch that opened
     * the decision was on its way); null when there is none. [answerEarly] answers with it. */
    val early: PreAnswer? by lazy { PreAnswers.forOpen(view) }

    /** Answers the open decision with its [early] answer.
     * @throws IllegalArgumentException when there is none (nothing changes). */
    fun answerEarly(): EngineRun = call().apply { StepFlow.answerEarly(this) }

    /** The open division of combat damage in ATW's terms, or null (also null for a division of a spell's damage). */
    val division: DamageDivision? get() {
        // cr 46: nor of what a shield prevents (CR 615.7), whatever its source does in combat
        val d = (decision as? Decision.Divide)?.takeIf { it.prompt == null } ?: return null
        val combat = state.combat ?: return null
        if (state.turn.step != TurnStep.CombatDamage || (combat.attackers.none { it.id == d.source } && combat.blockers.none { it.id == d.source }))
            return null
        return CombatFlow.division(view)
    }

    /** What may be picked in the open choice of objects with [picked] so far, and whether [picked] is a finished selection
     * ([CastScreen.selection]). Blocking: the app runs it on the Automatum worker. */
    fun selection(picked: List<TargetRef>): arcanum.engine.Selection = CastScreen.selection(state, picked)

    /** The answers the engine lists for the open decision (a working sample for choices of several, §7.0); card names
     * and creature types only of objects the deciding player may see ([ShownAnswers], I-D27). Worked out once per flow
     * (final cast review #9: a panel asks on every recomposition). */
    fun listedAnswers(): List<Answer> = listed

    private val listed: List<Answer> by lazy {
        val open = decision ?: return@lazy emptyList()
        ShownAnswers.of(state, open,
            Engine.options(state, open.player, EnginePreferences.of(state)).filterIsInstance<Input.Answer>().filter { it.decision == open.id }.map { it.answer })
    }

    /**
     * STK-049 (owner gallery review, 2026-11-06): the payment the open "you may pay" of a mana cost goes on to (CR 118.12:
     * "unless … pays {R}", "you may pay {2}"), asked with it in one panel whose "Don't pay" answers no; null when the open
     * decision is no such question, its cost can't be paid, or paying it asks nothing (worked out once per flow). CMB-098: with
     * no decision open while a declaration is awaited, the payment declaring what the lanes hold asks, which the costs panel
     * makes before anything is declared.
     */
    val payment: Decision.ManaPayment? by lazy { mayPayment ?: declarationPayment }

    private val mayPayment: Decision.ManaPayment? by lazy {
        val open = decision as? Decision.May ?: return@lazy null
        val cost = open.cost ?: return@lazy null
        if (!open.payable || cost.parts.isEmpty() || cost.parts.any { it !is arcanum.api.CostPart.Mana }) return@lazy null
        try {
            call().run {
                perform(Input.Answer(open.id, Answer.YesNo(true)))
                (pending?.decision as? Decision.ManaPayment)?.takeIf { it.player == open.player }
            }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    /** Says yes to the open "you may pay" and pays its [payment] with [uses], as one step.
     * @throws IllegalArgumentException when the engine refuses either answer (nothing changes). */
    fun payMay(uses: List<ManaUse>): EngineRun {
        val open = requireNotNull(decision as? Decision.May) { "No payment to make" }
        return call().apply {
            perform(Input.Answer(open.id, Answer.YesNo(true)))
            val asked = requireNotNull(pending?.decision as? Decision.ManaPayment) { "No payment asked" }
            perform(Input.Answer(asked.id, Answer.ManaPayment(uses)))
        }
    }

    /** STK-024: the open payment (or the open "you may pay"'s [payment]) around the player's own picks: [pinned] stay, [removed]
     * aren't used, Autotap fills in the rest ([CastScreen.fillPayment]); empty when the rest can't be filled. Each of [exact] stays exactly
     * as given (a way the player chose for a source, STK-024). */
    fun fill(pinned: List<ManaUse>, removed: List<ManaUse>, exact: List<ManaUse> = emptyList()): List<ManaUse> {
        if (decision is Decision.ManaPayment) return CastScreen.fillPayment(state, pinned, removed, exact)
        val open = decision as? Decision.May
        if (open == null && declarationPayment == null) return emptyList()
        return try {
            call().run {
                // CMB-098: the declaration's payment, the lanes declared first
                if (open != null) perform(Input.Answer(open.id, Answer.YesNo(true))) else declareLanes(this, autotap = false)
                CastScreen.fillPayment(working, pinned, removed, exact)
            }
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: IllegalStateException) {
            emptyList()
        }
    }

    /** Whether paying the open [Decision.ManaPayment] (or the open "you may pay"'s [payment]) with [uses] completes it; the
     * latest answer is kept, so asking again for the same tapping costs no engine call (#9). */
    fun pays(uses: List<ManaUse>): Boolean {
        lastPays?.takeIf { it.first == uses }?.let { return it.second }
        val open = decision as? Decision.ManaPayment
        if (open == null && payment == null) return false
        val pays = try {
            when {
                open != null -> Engine.perform(state, Input.Answer(open.id, Answer.ManaPayment(uses)), EnginePreferences.of(state))
                decision is Decision.May -> payMay(uses)
                // CMB-098: the lanes declared and their payment made with [uses]
                else -> declare(paying = uses)
            }
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
        lastPays = uses to pays
        return pays
    }

    @kotlin.concurrent.Volatile private var lastPays: Pair<List<ManaUse>, Boolean>? = null

    /** Works out what a panel showing this flow reads ([decision], [listedAnswers], whether the suggested mana pays), so
     * it can be done off the main thread before the flow is shown (SYS-025). Returns this flow. */
    fun prepared(): SharedFlow = also {
        val open = decision
        listedAnswers()
        if (open is Decision.ManaPayment) pays(open.suggestion)
        payment?.let { pays(it.suggestion) }
    }

    /** The objects whose identity [player] may be shown now (D60, I-D27): public cards and their own, and the hidden cards what is
     * resolving has shown them so far ([shownWhileResolving]). */
    fun visible(player: String): Set<ObjectId> = Host.visible(state, PlayerId(player)) + shownWhileResolving(state, PlayerId(player))

    /** Whether [id] is an option of the open choice that no longer exists and was face up as it last existed (an explorer that left the
     * battlefield, CR 701.44c, d): what it was stays public, so it is shown by what it was. */
    fun offeredAfterLeaving(id: ObjectId): Boolean = state.obj(id) == null &&
        (decision as? Decision.ChooseObjects)?.options?.contains(id) == true && Inspect.lastKnown(state, id)?.characteristics?.name != null

    /** The ATW reference of an engine object or player (target glow, labels). */
    fun ref(target: TargetRef): MtgRef = view.ids.ref(target)

    /** The ATW card of an engine object, when it is a card. */
    fun atwCard(id: ObjectId): String? = (id as? ObjectId.Card)?.let { view.ids.atw(it.card) }

    companion object {
        /**
         * The shared flow of a game on engine state (I-D56): [state] is its own state (full
         * information, never changed here) shown as [board]; every step runs on a copy of it ([EngineRun]), and only
         * the player's own inputs of it go out.
         */
        fun of(state: GameState, board: BoardState, gameId: String, seeds: () -> String): SharedFlow =
            SharedFlow(board) { EngineRun.of(state, board, gameId, seeds) }

        /**
         * STK-030 (owner playtest 2026-11-19, N18; problem report MDLPM7): the objects Stack item [item]'s resolution has
         * named so far, which a choice asked while it resolves may be about ("You may cast that card …": the card its earlier
         * step exiled, CR 608.2c): the objects (and object targets) bound by its costs and its committed steps, in the order
         * they were bound, each once. Empty when [state] isn't resolving [item].
         */
        fun resolutionObjects(state: GameState, item: ObjectId): List<ObjectId> {
            val now = resolving(state).firstOrNull { it.item == item } ?: return emptyList()
            return now.names.values.values.flatMap { value ->
                when (value) {
                    is arcanum.engine.state.NamedValue.Objects -> value.ids
                    is arcanum.engine.state.NamedValue.Targets -> value.refs.filterIsInstance<TargetRef.Object>().map { it.id }
                    else -> emptyList()
                }
            }.distinct()
        }

        /** What [state]'s open decision waits in the middle of resolving, the innermost first. */
        private fun resolving(state: GameState): Sequence<arcanum.engine.decision.Continuation.Resolving> =
            generateSequence(state.pending?.continuation) { it.then }.filterIsInstance<arcanum.engine.decision.Continuation.Resolving>()

        /**
         * STK-030, HIS-062 (CR 701.20a, 701.20e): the hidden cards the spell or ability resolving in [state] has shown [player] in its
         * earlier steps, looked at by them or revealed to everyone, so a later step's question may show the card it is about ("Look at
         * the top card of target player's library. You may …"). Never one only another player looked at.
         */
        fun shownWhileResolving(state: GameState, player: PlayerId): Set<ObjectId> =
            resolving(state).flatMap { it.shown }.filter { it.to == null || it.to == player }.flatMap { it.ids }
                .filter { state.obj(it) != null }.toSet()
    }
}
