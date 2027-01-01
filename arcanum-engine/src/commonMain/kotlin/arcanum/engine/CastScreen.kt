package arcanum.engine

import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.view.View

/**
 * For a host's cast and activation screens (castability, CR 601.2): what the open cast or activation can still come to,
 * what may be picked next, its payment around a player's own choices, and why [Engine.perform] would refuse an action
 * at once. Stateless, like [Engine]: it reads the [GameState] it is given and changes nothing.
 */
object CastScreen {
    /**
     * What the open cast or activation can come to (castability §2): the smallest cost among the ways through its open choices,
     * whether it can have several, Autotap's suggestion for that smallest, and the answers leading to it. Blocking.
     */
    fun castCosts(state: GameState): CastCosts = Options.castCosts(state)

    /**
     * What may be picked next in the open choice of targets or objects with [picked] picked so far (castability §3, CR 601.2c,
     * 601.2f): a candidate is listed when some finished selection including it and [picked] can be paid and is legal, not when the
     * selection is payable right now, since a cost can fall as more are picked. A search bound keeps a candidate listed;
     * [Selection.done] is for [picked] itself, false until a total the choice asks is reached (at any later point too, CR 701.59a:
     * [arcanum.engine.decision.Decision.ChooseObjects.total]). Blocking: run it off the main thread. Picked candidates stay listed
     * (they can be taken back). What only its cost leaves out is told apart ([Selection.unpayable]), so a host can say why.
     */
    fun selection(state: GameState, picked: List<arcanum.engine.state.TargetRef>): Selection = Options.selection(state, picked)

    /**
     * Whether the open cast or activation can still be finished from here, as far as the search can tell (castability §1): false
     * only when it has shown there is no way; a search stopped by a bound, or a payment that may exist, says true. What
     * [Engine.options] lists a cast by, for a host working out a choice it made (a way with its extras).
     */
    fun finishable(state: GameState): Boolean = Options.finishable(state)

    /** [finishable] once [answer] is given to the open decision: false when it is refused or leaves no way. */
    fun finishableWith(state: GameState, answer: arcanum.engine.decision.Answer): Boolean = Options.finishableWith(state, answer)

    /**
     * The open [arcanum.engine.decision.Decision.ManaPayment] paid around a player's own choices (STK-024): [pinned] uses stay,
     * [removed] uses aren't used, Autotap's order fills in the rest; empty when the rest can't be filled. A pinned mana
     * ability's source stays, its colour (and what else it chooses) free; each of [exact] stays exactly as given (a player who
     * chose which way a source pays: its colour, its ability).
     */
    fun fillPayment(state: GameState, pinned: List<arcanum.engine.decision.ManaUse>, removed: List<arcanum.engine.decision.ManaUse>,
        exact: List<arcanum.engine.decision.ManaUse> = emptyList()): List<arcanum.engine.decision.ManaUse> =
        Options.fillPayment(state, pinned, removed, exact)

    /**
     * Whether [value], announced for the open announcement of a cost (an X, CR 107.3, 601.2b), might still be paid: its mana
     * found, or paid at the most every cost reduction could take (CR 601.2f) with all mana a choice may let be spent on it (CR 106.6), and as much of anything else as it asks ("Discard X cards"). False
     * is proof that neither it nor any larger value can be paid; true is no promise ([finishableWith] tells exactly).
     */
    fun announcedMayPay(state: GameState, value: Int): Boolean = Options.announcedMayPay(state, value)

    /** Whether a bigger X may be possible where a smaller one isn't, for the open cast or activation: a reduction may come to apply as its choices are made, there is mana that may be spent on
     * it only then ("only to cast spells with mana value 4 or greater"; CR 106.6, 202.3e, 601.2f), X says what may be chosen for it ("target permanent with mana value X", CR 601.2b, c), or
     * a rule prohibits spells of some mana values (CR 601.3a). */
    fun payableWithGaps(state: GameState): Boolean = Options.payableWithGaps(state)

    /** Why [value] can't be announced for the open announcement where another value may be ([payableWithGaps]), as far as X itself says it; null when it doesn't ([finishableWith] tells exactly). */
    fun announcedRefusal(state: GameState, value: Int): AnnouncedRefusal? = Options.announcedRefusal(state, value)

    /**
     * Why [Engine.perform] would refuse [input] at once, worked out without performing it (no copy of [state] is made; with
     * [view], [state]'s view when the caller has it, the layers aren't worked out either): for a land play, a cast or an
     * activation (special actions included) the same reason, word for word, as the [IllegalArgumentException] [Engine.perform]
     * throws before doing anything (the game is over, a decision is open, or it can't be begun: priority, timing, uses
     * left this turn, what the card or ability allows, CR 116, 117.1, 305, 601.2, 602.5, 606.3). Null when it may be
     * begun ([Engine.perform] may still refuse it later, as it is announced: a target or a cost it can't have) and for any
     * other input. A host greys
     * an action out with this reason instead of trying it.
     */
    fun refusal(state: GameState, input: Input, view: View? = null): String? = Perform.refusal(state, input, view)

    /**
     * [player]'s activations of [ability] of [source] (special actions included) as [Engine.options] lists them, whether or not they may be begun now: one for
     * each cost where a free one may be paid rather than its own (CR 118.9b, [Input.Activate.paying]), its own first; else the one. A host shows each
     * as an action of its own, greyed with [leftOut]'s reason while it can't be done.
     */
    fun activations(state: GameState, player: arcanum.engine.state.PlayerId, source: arcanum.engine.state.ObjectId,
        ability: arcanum.engine.view.AbilityOrigin, view: View? = null): List<Input.Activate> =
        arcanum.engine.casting.Legality.activations(Options.snapshot(state, view), player, source, ability)

    /**
     * Which of [payment]'s costs, its own or one that may be paid instead ([arcanum.engine.decision.Decision.ManaPayment.orCosts]), [answer] paid while something
     * resolved, [changes] being what it did: the first that all of the mana it spent pays, as the engine takes them (CR 601.2b, 118.13a). For a host's
     * history; the payment's own cost when that mana pays none as it is (mana spent as though it were of another colour).
     */
    fun paidCost(payment: arcanum.engine.decision.Decision.ManaPayment, answer: arcanum.engine.decision.Answer.ManaPayment,
        changes: List<arcanum.engine.change.Change>): arcanum.api.ManaCost {
        if (payment.orCosts.isEmpty()) return payment.cost
        // CR 605.3a: what its mana abilities' own costs spent was spent before the cost was paid
        val spent = changes.filterIsInstance<arcanum.engine.change.Change.ManaPool>()
            .lastOrNull { it.player == payment.player && arcanum.engine.change.Meaning.ManaSpent in it.meanings }
            ?.let { paid -> paid.after.toMutableList().let { left -> paid.before.filterNot(left::remove) } }.orEmpty()
        val payers = spent.mapIndexed { i, unit -> arcanum.engine.mana.Mana.Payer(setOf(unit.color), unit.snow, arcanum.engine.decision.ManaUse.Pool(i), unit) }
        return (listOf(payment.cost) + payment.orCosts).firstOrNull { way ->
            val uses = arcanum.engine.casting.Costs.movedLife(answer.uses, payment.cost, way) ?: return@firstOrNull false
            val life = uses.filterIsInstance<arcanum.engine.decision.ManaUse.Life>().map { it.symbol }.toSet()
            arcanum.engine.mana.Mana.assign(arcanum.engine.mana.Mana.needs(way, life), payers)?.size == payers.size
        } ?: payment.cost
    }

    /**
     * For a host's log when [refusal] says a player "can't cast it": each rule that prohibits [input]'s player casting its card now
     * (CR 101.2), as "<source name> (<source id>)[, effect <id> <duration>], controlled by <player>: can't cast <the spells it names>", the card
     * tested as the spell it would be cast from where it is (CR 601.2a, 601.3). Empty for any other input and when none does.
     */
    fun prohibitions(state: GameState, input: Input, view: View? = null): List<String> {
        val cast = input as? Input.Cast ?: return emptyList()
        val snap = Options.snapshot(state, view)
        return arcanum.engine.casting.Legality.prohibitions(snap, cast.player, cast.card, cast.way.face).map { applied ->
            val effect = applied.effect?.let { state.effects[it] }
            val source = effect?.source ?: applied.source
            // A spell's effect names the spell, which has moved on since (a new object, CR 400.7): its card's name then
            val card = (source as? arcanum.engine.state.ObjectId.Card)?.card
            val now = source?.let { state.obj(it) } ?: card?.let { c -> state.objects.values.firstOrNull { (it.id as? arcanum.engine.state.ObjectId.Card)?.card == c } }
            val name = source?.let { id -> snap.view[id]?.characteristics?.name } ?: now?.definition?.faces?.joinToString(" // ") { it.name }
            val by = listOfNotNull(name, source?.let { "($it)" }).joinToString(" ").ifEmpty { "an unknown source" }
            val lasting = effect?.let { ", effect ${it.id} ${it.duration}" }.orEmpty()
            "$by$lasting, controlled by ${applied.controller}: can't cast ${(applied.mechanic as arcanum.api.Mechanic.CantCast).spells}"
        }
    }

    /**
     * Why [Engine.options] doesn't list [input], a cast or an activation (special actions included), for a host that greys it
     * out: [refusal]'s reason when it can't be begun; else, tried on a copy of [state] (blocking: as long as one trial cast
     * of the options' search, whose own reasons [Engine.options] hands out), what refuses it as it is begun, word for word (not enough legal
     * targets, CR 601.2c, ending with [NOTHING_TO_TARGET] when nothing is; nothing to pay a cost with, CR 601.2h; an unpayable cost,
     * CR 118.6), "Not enough mana: …" ([MANA_UNPAYABLE]; [MANA_BARRED] for a spell only some mana, or none, may be spent on) when no
     * payment may exist for its mana cost as it stands, or [NO_WAY] when none of its choices leads to its end. Null when
     * [Engine.options] would list it, and for any other input. [prefs] as for [Engine.options].
     */
    fun leftOut(state: GameState, input: Input, view: View? = null, prefs: Preferences = Preferences()): String? =
        Options.leftOut(state, input, view, prefs)

    /** [leftOut]'s words when no payment may exist for the mana cost as it stands; they begin "Not enough mana". */
    const val MANA_UNPAYABLE: String = Options.MANA_UNPAYABLE

    /** [leftOut]'s words when no payment may exist for the mana cost of a spell no mana, or only some, may be spent on: more mana needn't help. */
    const val MANA_BARRED: String = Options.MANA_BARRED

    /** [leftOut]'s words when none of the choices of a cast or activation begun leads to its end. */
    const val NO_WAY: String = Options.NO_WAY

    /** How [leftOut]'s "Not enough legal targets …" ends when its only target slot finds none, so nothing at all is a legal target (CR 601.2c);
     * without it there may be some: too few of them, or for another of its targets. */
    const val NOTHING_TO_TARGET: String = Options.NOTHING_TO_TARGET
}

/** What rules out one value of an X (or another number announced for a cost, CR 107.3, 601.2b), but not every other ([CastScreen.announcedRefusal]). */
sealed interface AnnouncedRefusal {
    /** There aren't targets enough with it ("target permanent with mana value X", CR 601.2c). */
    data object Targets : AnnouncedRefusal
    /** There is nothing to pay with that has it ("Sacrifice a creature with mana value X", CR 601.2h). */
    data object Objects : AnnouncedRefusal
    /** The spell is prohibited with it: X counts in its mana value (CR 202.3e, 601.2e). */
    data object Prohibited : AnnouncedRefusal
}
