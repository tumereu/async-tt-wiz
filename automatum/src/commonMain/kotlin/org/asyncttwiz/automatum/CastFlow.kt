package org.asyncttwiz.automatum

import org.asyncttwiz.protocol.game.EnginePreferences
import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.action.PlannedEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.View
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.MtgRef

/**
 * Casting a spell, playing a land or activating an ability (a special action too) through the engine as a **private flow** (integration spec I-D11, §3 I2): the
 * acting client keeps its engine calls on the device and sends the player's inputs as one submission ([sending]) when the
 * cast is complete; cancelling before that only drops these local steps, and nothing reaches the other player.
 *
 * A flow is immutable: [answer] and [change] give a new flow, replayed from [source] with [begin] and the answers so far
 * (the engine names its decisions after the state, so a replay meets the same decisions again; random results are kept
 * by [Seeds] and repeat). Changing an earlier answer ([change]) keeps the later answers that still fit and drops the
 * rest, so a choice made before (a target) survives a toggle above it (kicker) whenever the engine still accepts it.
 *
 * The engine state holds full information (I-D17, I-D27: the client holds every card; the cast panel shows only what
 * [player] may see); [EngineRun] answers the host's decisions on the way.
 */
class CastFlow private constructor(
    /** Where the flow runs: the board it was begun on and its engine state. */
    val source: Source,
    val player: String,
    /** [Input.Cast], [Input.PlayLand] or [Input.Activate] of [player]. */
    val begin: Input,
    /** The answers given, in order. */
    val answers: List<Answer>,
    private val seeds: Seeds,
    /** The engine run holding every change so far. */
    val call: EngineRun,
    /** Each answered decision with its answer, in order. */
    val steps: List<Pair<Decision, Answer>>,
    /** How many objects the Stack held before [begin]. */
    internal val stackBefore: Int,
    /**
     * I-D50: the times each optional additional cost of the spell is paid (kicker, buyback, offspring, gift, …; in the
     * order of [HandCasts.extras]), chosen before the cast with the hand's cost chips: the flow answers those questions
     * itself, so they are neither [pending] nor [steps]. Null: they are asked like any other question (a cast begun from a
     * card menu).
     */
    val extras: List<Int>? = null,
    /** STK-140 (problem report 9RSRF5): which extra each of [extras] counts, as the engine names it ([HandCasts.extraKeys]): the
     * counts reach their own extras also where the extras before them differ (another permanent's extra offered or gone when
     * the board changed, [on]); null: by place. */
    val extraKeys: List<String>? = null,
    /** STK-283: whether its player was on Quick as the cast was begun: the flow then takes the only way left to pay a cost itself where the engine
     * asks about it all the same ([takeOnlyWay]), so that question is neither [pending] nor among [steps], as with [extras]. */
    val quick: Boolean = false,
    /** STK-283: the ways to pay the flow took itself, for the log. */
    val taken: List<String> = emptyList(),
) {
    /** The open question of the cast or land play itself, or null when it is complete and can be sent ([plan]). A
     * decision after it (the order or targets of triggers it caused, the legend rule) belongs to the shared flow that
     * follows (I-D11) and goes out with the batch as the game's open decision. */
    val pending: Decision? get() = call.pending?.takeIf { private(it.continuation) }?.decision

    /** True when nothing is left to decide in the cast or land play itself. */
    val complete: Boolean get() = pending == null

    /** The ATW card being cast or played, or whose ability is activated. */
    val cardId: String get() = call.ids.atw(when (begin) {
        is Input.Cast -> begin.card
        is Input.PlayLand -> begin.card
        is Input.Activate -> begin.source
        else -> error("Not a cast, land play or activation")
    }.let { (it as ObjectId.Card).card })

    /** Whether this flow activates an ability or takes a special action (not a cast or land play). */
    val activation: Boolean get() = begin is Input.Activate

    /** The engine state the cast is at now (after every step so far). */
    val state: GameState get() = call.working

    /**
     * Answers the open decision with [answer].
     * @throws IllegalArgumentException when the engine refuses it.
     */
    fun answer(answer: Answer): CastFlow {
        val open = requireNotNull(pending) { "Nothing to answer" }
        // Checked on the current state first, so a refusal doesn't cost a replay
        Engine.perform(call.working, Input.Answer(open.id, answer), EnginePreferences.of(call.working))
        return replayOn(begin, answers + answer, strict = true)
    }

    /**
     * Changes the answer of step [index] to [answer]: the flow is replayed with it; the later answers are kept while the
     * engine accepts them in order, the rest are dropped.
     * @throws IllegalArgumentException when the engine refuses [answer] there.
     */
    fun change(index: Int, answer: Answer): CastFlow {
        require(index in answers.indices) { "No step $index" }
        val next = replayOn(begin, answers.take(index) + answer + answers.drop(index + 1), strict = false)
        require(next.answers.size > index) { "The engine refuses that answer" }
        return next
    }

    /** The flow back at step [index]: that decision is open again, its answer and the later ones dropped. */
    fun back(index: Int): CastFlow = replayOn(begin, answers.take(index.coerceIn(0, answers.size)), strict = true)

    /** The same cast begun another way ([ways]: another face or cost), keeping the answers that still fit. */
    fun withBegin(input: Input): CastFlow = replayOn(input, answers, strict = false)

    /** The same cast begun [input] with the optional extras [extras] (the cast panel's way and extra chips, ZON-080: times
     * each is paid, in the engine's order), keeping the answers that still fit.
     * @throws IllegalArgumentException when the engine refuses to begin it so. */
    fun withChoice(input: Input, extras: List<Int>, keys: List<String>? = null): CastFlow =
        replay(context(extras = extras, extraKeys = keys), input, answers, strict = false)

    /** The flow replayed on [newPlay] (the board changed underneath, D32): the same answers while they still fit.
     * @throws IllegalArgumentException when the cast can't be begun there any more. */
    fun on(newSource: Source): CastFlow = replay(context(newSource), begin, answers, strict = false)

    /** The board the flow was begun on. */
    val board: BoardState get() = source.board

    /** Whether paying the open [Decision.ManaPayment] with [uses] completes it (the engine accepts the payment). */
    fun pays(uses: List<arcanum.engine.decision.ManaUse>): Boolean {
        val open = pending as? Decision.ManaPayment ?: return false
        return try {
            Engine.perform(call.working, Input.Answer(open.id, Answer.ManaPayment(uses)), EnginePreferences.of(call.working))
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    /** Castability §3: what may be picked in the open choice of targets or objects with [picked] so far, and whether [picked] is
     * a selection that can be finished ([CastScreen.selection]). Blocking: the app runs it on the Automatum worker. */
    fun selection(picked: List<arcanum.engine.state.TargetRef>): arcanum.engine.Selection = CastScreen.selection(call.working, picked)

    /** STK-024: the open payment around the player's own picks: [pinned] stay, [removed] aren't used, Autotap fills in the rest
     * ([CastScreen.fillPayment]); empty when the rest can't be filled. Each of [exact] stays exactly as given (a way the player chose
     * for a source, STK-024), a pinned source's colour is free. */
    fun fill(pinned: List<arcanum.engine.decision.ManaUse>, removed: List<arcanum.engine.decision.ManaUse>,
        exact: List<arcanum.engine.decision.ManaUse> = emptyList()): List<arcanum.engine.decision.ManaUse> =
        CastScreen.fillPayment(call.working, pinned, removed, exact)

    /** The answers the engine lists for the open decision (a working sample for choices of several, §7.0); card names
     * and creature types only of objects the player may see ([ShownAnswers], I-D27). */
    fun listedAnswers(): List<Answer> {
        val open = pending ?: return emptyList()
        return ShownAnswers.of(call.working, open, Engine.options(call.working, open.player, EnginePreferences.of(call.working)).filterIsInstance<Input.Answer>()
            .filter { it.decision == open.id }.map { it.answer })
    }

    /**
     * The flow completed with [payment] (the open [Decision.ManaPayment] answered with it; null when nothing is open) in
     * one replay, ready to send (I-D47, "Autotap mana sources"): [Sending.cast] is the cast alone.
     * @throws IllegalArgumentException when the engine refuses [payment], or something else is still open.
     */
    fun sending(payment: List<arcanum.engine.decision.ManaUse>?): Sending {
        val all = if (payment != null) {
            require(pending is Decision.ManaPayment) { "No payment is open" }
            answers + Answer.ManaPayment(payment)
        } else answers
        val done = replay(context(), begin, all, strict = true)
        require(done.complete) { "The cast isn't complete" }
        return Sending(done)
    }

    /** For the log: the modes as tapped and as the engine keeps them on the Stack item (CR 700.2d, 608.2c: printed order,
     * STK-040), e.g. "modes [2, 0] tapped, done as [0, 2]"; null when no modes were chosen. */
    val modesDone: String? get() {
        val tapped = steps.mapNotNull { (it.second as? Answer.Modes)?.chosen }
        if (tapped.isEmpty()) return null
        val item = state.stack.drop(stackBefore).mapNotNull { state.stackItems[it] }.firstOrNull { it.modes.isNotEmpty() }
        return "modes ${tapped.joinToString()} tapped, done as ${item?.modes ?: "(none on the Stack)"}"
    }

    /** A complete flow on its way out (I-D47): [cast] is the engine run of the cast alone, whose own inputs go out (the
     * device makes the passes that follow by itself). */
    class Sending internal constructor(val flow: CastFlow) {
        /** The engine run of the cast alone. */
        val cast: EngineRun get() = flow.call
    }

    /** The ATW reference of an engine object or player (target glow, labels). */
    fun ref(target: TargetRef): MtgRef = call.ids.ref(target)

    /** The ATW card of an engine object, when it is a card. */
    fun atwCard(id: ObjectId): String? = (id as? ObjectId.Card)?.let { call.ids.atw(it.card) }

    private fun replayOn(begin: Input, answers: List<Answer>, strict: Boolean): CastFlow = replay(context(), begin, answers, strict)

    /** What this flow is replayed with, but for the given. */
    private fun context(source: Source = this.source, extras: List<Int>? = this.extras, extraKeys: List<String>? = this.extraKeys) =
        Context(source, player, seeds, extras, extraKeys, quick)

    /**
     * Where a flow runs: the [board] of the game [gameId] it is begun on and a fresh engine run on it for each replay
     * ([run], given the flow's seeds).
     */
    sealed class Source(val board: BoardState, val gameId: String) {
        internal abstract fun run(seeds: () -> String): EngineRun

        /** A game on engine state (I-D56): its own [state] (full information, never changed
         * here) shown as [board]. */
        class Engine internal constructor(val state: GameState, board: BoardState, gameId: String) : Source(board, gameId) {
            override fun run(seeds: () -> String): EngineRun = EngineRun.of(state, board, gameId, seeds)
        }

        companion object {
            /** A game on engine state: [state] shown as [board]. */
            fun engine(state: GameState, board: BoardState, gameId: String): Source = Engine(state, board, gameId)
        }
    }

    /** Random results of a flow, kept so a replay repeats them. */
    class Seeds(private val fresh: () -> String) {
        private val used = mutableListOf<String>()
        internal fun reader(): () -> String {
            var next = 0
            return { (used.getOrNull(next) ?: fresh().also { used += it }).also { next++ } }
        }
    }

    companion object {
        /**
         * Begins [begin] ([Input.Cast], [Input.PlayLand] or [Input.Activate]) for [player] on [source] (a game on engine
         * state: [Source.engine]), then gives [answers] in order. [quick]: whether [player] is on Quick (STK-283).
         * @throws IllegalArgumentException when the engine refuses to begin it, or one of [answers].
         */
        fun start(source: Source, player: String, begin: Input, seeds: Seeds, answers: List<Answer> = emptyList(),
            extras: List<Int>? = null, extraKeys: List<String>? = null, quick: Boolean = false): CastFlow =
            replay(Context(source, player, seeds, extras, extraKeys, quick), begin, answers, strict = true)

        /** Whether [continuation] is part of casting or playing the card (CR 601.2, 305.1), which the caster's device
         * keeps to itself (I-D11), rather than what is no longer theirs to drop: what follows it, such as revealing a card drawn while casting it, which is
         * seen only once the spell is cast (CR 121.8, [PlannedEvent.RevealDrawn]), and a payment that has shown a card from a library, which the
         * engine doesn't take back either (CR 734.1, [Input.Cancel], [arcanum.engine.decision.Paying.seen]: a land tapped for mana whose
         * triggered mana ability drew a card with miracle). */
        internal fun private(continuation: Continuation): Boolean = when (continuation) {
            is Continuation.Announcing -> continuation.choices.paying?.seen != true
            is Continuation.Event -> continuation.planned !is PlannedEvent.RevealDrawn
            else -> false
        }

        internal class Context(val source: Source, val player: String, val seeds: Seeds, val extras: List<Int>? = null,
            val extraKeys: List<String>? = null, val quick: Boolean = false)

        /**
         * STK-283 (owner, 2026-12-24): what Quick does with a cost the engine asks about although only one way to pay it is left, since that way
         * takes a loyalty counter ([Decision.ChooseOption.unpayable]; Normal and Control ask their player): it is paid that way. Null when that
         * isn't what [call] waits for. Only the way: which planeswalker gives the counter is still asked when several could.
         */
        private fun takeOnlyWay(call: EngineRun): String? {
            val open = call.pending?.takeIf { private(it.continuation) }?.decision as? Decision.ChooseOption ?: return null
            if (open.unpayable.isEmpty()) return null
            val way = (open.options - open.unpayable.toSet()).singleOrNull() ?: return null
            call.perform(Input.Answer(open.id, Answer.Option(way)))
            return way
        }

        /**
         * STK-289, CR 404.3, 601.2h: cards discarded together for the cost go to their owner's graveyard in the order the player put them in as they
         * chose them (the choice's Discard area, numbered from the top), so nothing more is asked. Cards of the hand no one choice of [steps]
         * holds (all of a hand discarded without a choice) stay asked.
         */
        private fun arrangeDiscarded(call: EngineRun, steps: List<Pair<Decision, Answer>>) {
            val open = call.pending?.takeIf { private(it.continuation) }?.decision as? Decision.ChooseObjects ?: return
            if (open.text != Decision.ChooseObjects.ORDER_INTO_GRAVEYARD || open.options.any { call.working.obj(it)?.zone != arcanum.api.Zone.Hand }) return
            val chosen = steps.flatMap { (_, answer) -> when (answer) {
                is Answer.Objects -> listOf(answer.chosen)
                // STK-211: chosen for the cost of a mana ability that pays
                is Answer.ManaPayment -> answer.uses.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>()
                    .flatMap { it.answers }.filterIsInstance<Answer.Objects>().map { it.chosen }
                else -> emptyList()
            } }.firstOrNull { it.containsAll(open.options) } ?: return
            call.perform(Input.Answer(open.id, Answer.Objects(chosen.filter { it in open.options })))
        }

        internal fun replay(c: Context, begin: Input, answers: List<Answer>, strict: Boolean): CastFlow {
            val call = c.source.run(c.seeds.reader())
            val stackBefore = call.working.stack.size
            val before = call.working
            try {
                call.perform(begin)
            } catch (problem: IllegalArgumentException) {
                prohibited(c.source.gameId, before, begin, problem)
                throw problem
            }
            val given = mutableListOf<Answer>()
            val steps = mutableListOf<Pair<Decision, Answer>>()
            val taken = mutableListOf<String>()
            fun chosen() {
                if (c.extras != null) HandCasts.answerExtras(call, c.extras, c.extraKeys)
                // A cost's ways are asked after the extras (CR 601.2b): nothing of theirs follows
                while (c.quick) taken += takeOnlyWay(call) ?: break
                arrangeDiscarded(call, steps)
            }
            chosen()
            for (answer in answers) {
                val open = call.pending?.takeIf { private(it.continuation) }?.decision ?: break
                try {
                    // Checked before anything changes: a refused answer leaves the call as it was
                    Engine.perform(call.working, Input.Answer(open.id, answer), EnginePreferences.of(call.working))
                } catch (problem: IllegalArgumentException) {
                    if (strict) throw problem else break
                }
                call.perform(Input.Answer(open.id, answer))
                given += answer
                steps += open to answer
                chosen()
            }
            return CastFlow(c.source, c.player, begin, given, c.seeds, call, steps, stackBefore, c.extras, c.extraKeys, c.quick, taken)
        }

        /** Problem-report rule (SQNUTD): a cast refused because a rule says its player can't cast it ("… can't cast it", CR 101.2) is
         * logged with each rule that does, its source card and the spells it names ([CastScreen.prohibitions]), as [state] was. */
        internal fun prohibited(gameId: String, state: GameState, begin: Input, problem: IllegalArgumentException) {
            if (begin !is Input.Cast || problem.message?.endsWith("can't cast it") != true) return
            val by = runCatching { CastScreen.prohibitions(state, begin) }.getOrElse { listOf("not worked out: ${it.message}") }
            val card = state.obj(begin.card)?.let { o -> "${o.definition.faces.joinToString(" // ") { it.name }} in ${o.zone}" }
            AutomatumLog.refusal(gameId, "cast", "${problem.message} (${begin.card}${card?.let { ": $it" }.orEmpty()}); prohibited by " +
                by.joinToString("; ").ifEmpty { "no rule found" })
        }

        /** What [Input.Cast] [way] says beside the plain cast: its face when the card has several to cast ("Reel // Rend
         * (fused)" for both halves of a fuse card, CR 702.102a), its alternative cost ("Flashback", "Evoke") and where it
         * is cast from; null for the plain cast of the front face. [granted]: see [abilityText]. */
        fun wayLabel(definition: CardDefinition?, way: Input.Cast, granted: GrantedAbilities = GrantedAbilities.None): String? {
            val parts = mutableListOf<String>()
            if (way.way.fused) fusedName(definition)?.let { parts += it }
            else if (way.way.face != 0 || (definition?.faces?.size ?: 1) > 1) definition?.faces?.getOrNull(way.way.face)?.name?.let { parts += it }
            if (way.way.prototyped) prototypeText(definition)?.let { parts += it }
            way.way.alternative?.let { parts += abilityText(definition, it, granted) ?: unnamedWay("alternative cost without its ability's text", definition, way, granted) }
            permissionPart(definition, way, granted)?.let { parts += it }
            return parts.joinToString(" · ").ifEmpty { null }
        }

        /** ZON-107, ZON-108 (owner playtest 2026-11-19, N9): what [cast]'s permission adds to its way's name: the card's own
         * permission ability by its printed text ("Flashback {R}"); nothing for a permission without an ability of the card's
         * (an Adventure's card cast from exile, CR 716.3d; another object's or a rule's "you may cast it": a foretold or plotted
         * card's, CR 702.143a, 702.170d), which is a plain cast from where the card is (its zone badge says where). An own
         * ability whose text can't be found is a fault. An ability an effect gave the card ("gains flashback", problem report JNS5SC) is
         * its own too, named from the card's abilities now ([granted]). */
        fun permissionPart(definition: CardDefinition?, cast: Input.Cast, granted: GrantedAbilities = GrantedAbilities.None): String? {
            val permission = cast.way.permission ?: return null
            if (permission.source != cast.card || permission.ability == null) return null
            // Problem reports GNSKNT, 8BQ8T5: a mark's permission (foretold, plotted) has a rule's origin, no text of the card's
            if (permission.ability is AbilityOrigin.Rule) return null
            return permissionText(definition, cast, granted) ?: unnamedWay("own permission ability without its text", definition, cast, granted)
        }

        /** The placeholder rule (owner, 2026-11-11): a way that can't be named is shown by its generic word and reported. */
        internal fun unnamedWay(what: String, definition: CardDefinition?, cast: Input.Cast, granted: GrantedAbilities = GrantedAbilities.None): String =
            org.asyncttwiz.protocol.Faults.placeholder("CastFlow", what, "Cast",
                mapOf("card" to (definition?.faces?.joinToString(" // ") { it.name } ?: "?"), "way" to cast.way.toString().take(300),
                    "abilities now" to granted.said().take(300)))

        /** ZON-079: the printed text of the card's own ability whose permission [cast] uses ("Flashback {R}"), null for a
         * permission from elsewhere (another object's, a rule's) or none. */
        fun permissionText(definition: CardDefinition?, cast: Input.Cast, granted: GrantedAbilities = GrantedAbilities.None): String? {
            val permission = cast.way.permission ?: return null
            if (permission.source != cast.card) return null
            return permission.ability?.let { abilityText(definition, it, granted) }?.ifBlank { null }
        }

        /** The prototype of a card cast prototyped for another alternative cost ([arcanum.engine.input.CastWay.prototyped], CR 719.3) by its
         * printed text ("Prototype {1}{B}{B} — 3/3"). */
        internal fun prototypeText(definition: CardDefinition?): String? =
            definition?.faces?.firstOrNull()?.abilities?.firstOrNull { it is arcanum.api.Keyword.Prototype }?.let(::text)

        /**
         * TBL-257, ZON-108 (owner, 2026-12-31): the printed [text] of an ability activated for the cost [paying] rather than [own], its own
         * (CR 118.9b): its words without that cost, then the one paid: "Equip {0}" for "Equip {2}" or "Equip—Discard a card."; for its own cost [text] as it
         * is, a keyword's that doesn't say it with it: "Cycling {1}", "Cycling—Pay 2 life".
         */
        fun payingText(text: String, own: arcanum.api.Cost?, paying: arcanum.api.Cost?): String {
            if (paying == null) return text
            // "{2}: Foretell", an ability without a keyword's words: its whole cost before what it does
            val plain = text.substringBefore(" (").trim()
            if (paying.parts == own?.parts && ('{' in plain || '—' in plain || ": " in plain)) return text
            if (": " in plain) return "${AbilityText.cost(paying)}: ${plain.substringAfter(": ")}"
            // CR 702.29a: discarding the card itself goes without saying
            val said = arcanum.api.Cost(paying.parts.filterNot { it is arcanum.api.CostPart.Discard && it.what == arcanum.api.CostObjects.Self })
            return HandCasts.withoutSymbols(plain) + (HandCasts.manaOf(said)?.let { " $it" } ?: AbilityText.cost(said).ifEmpty { null }?.let { "—$it" }.orEmpty())
        }

        /** The printed text (or keyword) of the ability at [origin] of [definition]; one the card doesn't have printed, which an effect or
         * another object's static ability gives it (CR 613.1f), from its abilities now ([granted]). */
        fun abilityText(definition: CardDefinition?, origin: AbilityOrigin, granted: GrantedAbilities = GrantedAbilities.None): String? = when (origin) {
            is AbilityOrigin.Printed -> definition?.faces?.getOrNull(origin.face)?.abilities?.getOrNull(origin.index)?.let(::text)
            is AbilityOrigin.Expansion -> abilityText(definition, origin.keyword, granted)
            is AbilityOrigin.Rule -> ruleText(definition, origin)
            else -> text(granted.of(origin))
        }

        /**
         * The words of a special action the rules give an object rather than a printed ability (CR 116.2; prod faults
         * 9SF97R, P86WUK: a door's unlocking showed as the placeholder "Special action"), as an ability reads
         * ([specialActionText]): "{3}{R}: Unlock Prop Room" (CR 709.5e), "{2}{U}: Turn face up" for a manifested or cloaked
         * creature card (CR 701.40b), "{2}: Foretell" (CR 702.143b); null for a rule it doesn't know.
         */
        fun ruleText(definition: CardDefinition?, origin: AbilityOrigin.Rule): String? = specialActionText(definition, origin)

        /**
         * TBL-115 (owner, 2026-11-20): a special action (CR 116.2) named as an ability reads: its cost first, then ":", then
         * what it does: "{3}{R}: Unlock Dusty Attic" (CR 709.5e), "{2}{U}: Turn face up" (a manifested or cloaked card's mana
         * cost, CR 701.40b; a morph's or disguise's cost, CR 702.37e, 702.168d), "{2}: Foretell" (CR 702.143b), "{1}{R}: Plot"
         * (CR 702.170a), "{R}: Suspend 3" (CR 702.62a). The printed cost (an effect changing it shows in the payment); one
         * without a cost is only what it does. [action] is the ability when the caller has it. Null for anything that isn't a
         * special action, or one it can't name.
         */
        fun specialActionText(definition: CardDefinition?, origin: AbilityOrigin, action: Ability.SpecialAction? = null): String? {
            val (cost, words) = specialActionParts(definition, origin, action) ?: return null
            return if (cost.isEmpty()) words else "$cost: $words"
        }

        /** [specialActionText]'s cost as printed ("" for none) and words. */
        private fun specialActionParts(definition: CardDefinition?, origin: AbilityOrigin, given: Ability.SpecialAction?): Pair<String, String>? {
            if (origin is AbilityOrigin.Rule) return when (origin.name) {
                UNLOCK_LEFT, UNLOCK_RIGHT -> {
                    val half = definition?.faces?.getOrNull(if (origin.name == UNLOCK_LEFT) 0 else 1)
                    half?.name?.takeIf { it.isNotBlank() }?.let { (half.manaCost?.toString() ?: "") to "Unlock $it" }
                }
                MANIFESTED -> (definition?.faces?.firstOrNull()?.manaCost?.toString() ?: "") to "Turn face up"
                FORETELL -> "{2}" to "Foretell"
                else -> null
            }
            val printed = when (origin) {
                is AbilityOrigin.Printed -> origin
                is AbilityOrigin.Expansion -> origin.keyword as? AbilityOrigin.Printed
                else -> null
            } ?: return null
            val ability = definition?.faces?.getOrNull(printed.face)?.abilities?.getOrNull(printed.index)
            val keyword = ability as? Keyword
            val action = given ?: when {
                ability is Ability.SpecialAction -> ability
                keyword != null && origin is AbilityOrigin.Expansion ->
                    arcanum.engine.view.KeywordMeanings.expand(keyword).getOrNull(origin.index) as? Ability.SpecialAction
                else -> null
            } ?: return null
            val words = when {
                action.instructions.steps.any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.TurnFaceUp } -> "Turn face up"
                keyword is Keyword.CompanionAbility -> PUT_INTO_HAND
                keyword is Keyword.Suspend -> "Suspend ${keyword.amount}"
                keyword != null -> keyword.text
                else -> action.text?.ifBlank { null }
            } ?: return null
            return AbilityText.cost(action.cost) to words
        }

        /**
         * HIS-091: what a special action (CR 116.2) did, for its event text after its player's name: "unlocked Prop Room",
         * "turned Ember Mask face up", "foretold a card" (the card stays hidden), "plotted Ember Rider", "suspended Ember
         * Comet", "put Ember Stowaway into their hand ({3})" (a companion, which both players know; [own]: the reader did it, "your
         * hand"); [name] is the card's name when the reader may see it. Null for an ability that isn't one of these (it reads
         * as an activated ability).
         */
        fun specialActionDone(definition: CardDefinition?, origin: AbilityOrigin, name: String?, own: Boolean): String? {
            if (companionAction(definition, origin)) return "put ${name ?: definition?.faces?.firstOrNull()?.name ?: "a card"} into ${if (own) "your" else "their"} hand" +
                specialActionParts(definition, origin, null)?.first?.takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
            val card = name ?: "a card"
            if (origin is AbilityOrigin.Rule) return when (origin.name) {
                UNLOCK_LEFT, UNLOCK_RIGHT -> definition?.faces?.getOrNull(if (origin.name == UNLOCK_LEFT) 0 else 1)?.name
                    ?.takeIf { it.isNotBlank() }?.let { "unlocked $it" } ?: "unlocked a door"
                MANIFESTED -> "turned $card face up"
                FORETELL -> "foretold a card"
                else -> null
            }
            val printed = when (origin) {
                is AbilityOrigin.Printed -> origin
                is AbilityOrigin.Expansion -> origin.keyword as? AbilityOrigin.Printed
                else -> null
            } ?: return null
            val ability = definition?.faces?.getOrNull(printed.face)?.abilities?.getOrNull(printed.index) ?: return null
            val action = when {
                ability is Ability.SpecialAction -> ability
                ability is arcanum.api.Keyword && origin is AbilityOrigin.Expansion ->
                    arcanum.engine.view.KeywordMeanings.expand(ability).getOrNull(origin.index) as? Ability.SpecialAction
                else -> null
            } ?: return null
            return when {
                ability is arcanum.api.Keyword.Plot -> "plotted $card"
                ability is arcanum.api.Keyword.Suspend -> "suspended $card"
                ability is arcanum.api.Keyword.Foretell -> "foretold a card"
                action.instructions.steps.any { (it as? arcanum.api.Step.Do)?.effect is arcanum.api.Effect.TurnFaceUp } -> "turned $card face up"
                else -> null
            }
        }

        /** What a revealed companion's special action (CR 702.139a) does, where a special action reads as an ability ([specialActionText]). */
        const val PUT_INTO_HAND = "Put into hand"

        /** ZON-147 (owner, 2027-01-01): the same action on its chip: the keyword, as "Cycling" and "Plot" name theirs. */
        const val COMPANION = "Companion"

        /** Whether [origin] is the special action [definition]'s companion ability gives it outside the game (CR 702.139a, 116.2g). */
        fun companionAction(definition: CardDefinition?, origin: AbilityOrigin): Boolean {
            val printed = (origin as? AbilityOrigin.Expansion)?.keyword as? AbilityOrigin.Printed ?: return false
            return definition?.faces?.getOrNull(printed.face)?.abilities?.getOrNull(printed.index) is Keyword.CompanionAbility
        }

        /** The engine's rule names of the special actions [ruleText] names (arcanum.engine Rooms, SpecialActions, Foretell). */
        const val UNLOCK_LEFT = "unlock-left"
        const val UNLOCK_RIGHT = "unlock-right"
        const val MANIFESTED = "manifested"
        const val FORETELL = "foretell"

        /** The name of a fused split spell (CR 702.102a): both halves' names, "Reel // Rend (fused)". */
        fun fusedName(definition: CardDefinition?): String? =
            definition?.faces?.takeIf { it.size > 1 }?.joinToString(" // ") { it.name }?.let { "$it (fused)" }

        /** The printed text players read for [ability] (a keyword's name for a keyword). */
        fun text(ability: Ability?): String? = when (ability) {
            is Keyword -> ability.text
            is Ability.Static -> ability.text
            is Ability.Activated -> ability.text
            is Ability.Triggered -> ability.text
            is Ability.Spell -> ability.text
            is Ability.SpecialAction -> ability.text
            is Ability.Unparsed -> ability.text
            else -> null
        }
    }
}

/**
 * The abilities a card has now, to name those it doesn't have printed ([CastFlow.abilityText]): flashback an effect gave it until end of turn
 * (problem report JNS5SC). Worked out only when one is asked for.
 */
class GrantedAbilities(abilities: () -> List<arcanum.engine.view.AbilityInstance>) {
    private val now by lazy(LazyThreadSafetyMode.NONE, abilities)
    internal fun of(origin: AbilityOrigin): Ability? = now.firstOrNull { it.origin == origin }?.ability
    /** Every ability with where it is from, for a report. */
    internal fun said(): String = now.joinToString { "${CastFlow.text(it.ability) ?: it.ability.toString().take(60)} (${it.origin.key})" }

    companion object {
        val None = GrantedAbilities { emptyList() }
        fun of(view: arcanum.engine.view.View, card: ObjectId?) = GrantedAbilities { card?.let { view[it] }?.characteristics?.abilities.orEmpty() }
        fun of(state: GameState, card: ObjectId?) = GrantedAbilities { card?.let { Engine.view(state)[it] }?.characteristics?.abilities.orEmpty() }
    }
}

/**
 * What a player may cast or play now from their hand row (§3 I2, I-D28, ZON-079): the engine's [Input.Cast] and
 * [Input.PlayLand] options by ATW card id, in the engine's order (the plain way first), for the cards in their hand and
 * the cards elsewhere they may cast or play now and may see ([offZone]). A card without any is not castable now.
 */
class HandPlays private constructor(
    val byCard: Map<String, List<Input>>,
    /** ZON-079 (owner, 2026-11-12): the cards outside the player's hand they may cast or play now (flashback, a foretold card,
     * the top of their library under a permission, …) or use an ability or special action of now (unearth, embalm) and may see (I-D27, [OffZoneCards.shown]), by ATW card id: a
     * graveyard's first, then exile's, then a library's, each in the engine's order. */
    val offZone: List<String> = emptyList(),
) {
    fun of(cardId: String): List<Input> = byCard[cardId].orEmpty()

    companion object {
        val NONE = HandPlays(emptyMap())

        /** These plays as the engine boundary carried them ([org.asyncttwiz.automatum.boundary.HandPlaysSerializer]). */
        internal fun restored(byCard: Map<String, List<Input>>, offZone: List<String>): HandPlays = HandPlays(byCard, offZone)

        /**
         * [of] for a game on engine state (I-D56): [state] is its own state (full
         * information, not changed here; the card ids are the game's) and [view] its view when the caller already has it
         * (worked out on the engine thread, nothing copied).
         */
        fun of(state: GameState, viewer: String, view: View?): HandPlays = of(state, CardIds(), viewer, view)

        private fun of(state: GameState, ids: CardIds, viewer: String, view: View?): HandPlays {
            val player = PlayerId(viewer)
            val hand = state.players.firstOrNull { it.id.value == viewer }?.hand.orEmpty().toSet()
            val byObject = LinkedHashMap<ObjectId, MutableList<Input>>()
            // ZON-079: cards outside a hand, the Stack and the battlefield with an ability or special action usable now
            val usable = LinkedHashSet<ObjectId>()
            for (input in Engine.options(state, player, view, EnginePreferences.of(state))) {
                val card = when (input) {
                    is Input.Cast -> input.card
                    is Input.PlayLand -> input.card
                    is Input.Activate -> {
                        val zone = state.obj(input.source)?.zone
                        if (input.source is ObjectId.Card && zone != null && zone != Zone.Hand && zone != Zone.Stack && zone != Zone.Battlefield)
                            usable += input.source
                        continue
                    }
                    else -> continue
                }
                if (card !is ObjectId.Card) continue
                byObject.getOrPut(card) { mutableListOf() } += input
            }
            // ZON-079, I-D27: a card elsewhere only when the viewer may see it (a public card face up needs no look; the
            // top of a library or a card face down in exile asks the engine)
            // SYS-207 (owner playtest 2026-11-19, N24): a prepared permanent's spell is offered on the permanent, not in the hand row
            val elsewhere = (byObject.keys.filter { it !in hand } + usable).distinct().filter { !OffZoneCards.preparedSpell(state, it) }
            val shown = if (elsewhere.isEmpty()) emptyList() else OffZoneCards.shown(state, view, player, elsewhere)
            val byCard = LinkedHashMap<String, List<Input>>()
            for ((id, inputs) in byObject) if (id in hand || id in shown) byCard[ids.atw((id as ObjectId.Card).card)] = inputs
            return HandPlays(byCard, shown.map(OffZoneCards::atw))
        }
    }
}

