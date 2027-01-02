package arcanum.engine.action

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ObjectFilter
import arcanum.api.Subtype
import arcanum.engine.Engine
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.decision.RandomKind
import arcanum.engine.query.Context
import arcanum.engine.query.Evaluator
import arcanum.engine.query.ViewBoard
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.TargetRef
import arcanum.engine.state.status
import arcanum.engine.view.View

/** Thrown when a step needs a decision it has no answer for yet: the step is taken back and redone from its start
 * once the decision is answered (D29, D31). [about]: the objects of the "for each" repetition asking it ([arcanum.engine.Pending.about]);
 * [secret]: a secret choice ([arcanum.engine.Pending.secret]). */
internal class NeedDecision(val decision: Decision, val about: List<ObjectId> = emptyList(), val secret: Boolean = false,
    /** The objects of every repetition of the step asking about [about] ([arcanum.engine.Pending.group]). */
    val group: List<List<ObjectId>> = emptyList()) :
    Exception("Waiting for ${decision.kind}")

/**
 * The answers given so far to the decisions of one step, handed out in the order the step asks (D29): a step asks the
 * same questions in the same order each time it is redone, so answer n belongs to question n. [prefix] makes each
 * decision's id.
 */
internal class Asker(
    all: List<Answer>,
    private val prefix: String,
) {
    private var used = 0

    // cr 49
    /** The answers given before a player left the game ([Answer.Given]) that no question has taken yet, and how many there were. */
    private val given: MutableList<Answer.Given> = all.filterIsInstance<Answer.Given>().toMutableList()
    private val givenCount = given.size
    /** The answers in the order of the questions. */
    private val answers: List<Answer> = if (given.isEmpty()) all else all.filter { it !is Answer.Given }

    /** The id the next question gets. */
    fun nextId(): DecisionId = DecisionId(if (givenCount == 0) "$prefix.$used" else "$prefix/$givenCount.${used + givenCount - given.size}")

    /** cr 49, CR 800.4: the answer [decision] was given before a player left the game, if it was and the answer still fits it. */
    fun given(state: GameState, decision: (DecisionId) -> Decision): Answer? {
        if (given.isEmpty()) return null
        val id = nextId()
        val now = decision(id)
        // CR 800.4f: a cost a player who left had chosen to pay isn't paid any more
        if (now is Decision.May && now.cost != null && state.player(now.player).lost) return null
        val at = given.indexOfFirst { arcanum.engine.setup.LeftPlayers.answers(state, it, now) }
        if (at < 0) return null
        last = { decision(id) }
        return given.removeAt(at).answer
    }

    // cr 66
    /** CR 800.4i, 701.38a: the answers given to questions [of] before a player left the game, as they were given, whether or not the one who gave it or what was
     * chosen is still there: actions already taken. Nothing asks those questions again. */
    fun takenAlready(of: (Decision) -> Boolean): List<Answer.Given> = given.filter { of(it.question) }.also { given.removeAll(it) }

    /** cr 54, CR 702.132a, 800.4f: the payments made to assist with spells before their players left the game ([Answer.Given.spent]). */
    val assisted: List<Answer.Given> = given.filter { it.spent != null }

    fun ask(decision: (DecisionId) -> Decision): Answer {
        val id = nextId()
        val answer = answers.getOrNull(used) ?: throw NeedDecision(decision(id))
        used++
        last = { decision(id) }
        return answer
    }

    /** The decision the last answer handed out answered, made when asked for. */
    var last: (() -> Decision)? = null
        private set

    /** The answers not used (yet). */
    val unused: List<Answer> get() = answers.drop(used)

    companion object {
        /** For flows that must not ask anything. */
        val NONE = Asker(emptyList(), "none")
    }
}

/**
 * Who does something (D19): [controller] is "you", [source] the object it comes from, [item] the Stack item being
 * resolved (its own replacements apply first, CR 614.15), [key] what token ids are made from (D35, D42). frf sweep: [says], with no
 * [item], the ability whose words its questions are asked in (a replacement effect's "instead", "as this enters").
 */
internal data class Cause(
    val controller: PlayerId,
    val source: ObjectId?,
    val item: StackItem? = null,
    val key: String,
    val says: arcanum.api.Ability? = null,
) {
    /** The ability a question asked now is of (CR 608.2d). */
    val words: arcanum.api.Ability? get() = item?.ability ?: says
}

// ogw fixes
/** The mana an ability of [source] has made so far, held back until all of it is known, for what replaces it as [source] is tapped for mana (CR 106.12b). */
internal class Producing(val source: ObjectId) {
    /** By who gets it (CR 106.4: "each player adds {R}"). */
    val units = LinkedHashMap<PlayerId, MutableList<arcanum.engine.state.ManaUnit>>()

    /** Takes [made] when it is [from]'s, for [to]; false when it isn't its mana. */
    fun add(from: ObjectId?, to: PlayerId, made: List<arcanum.engine.state.ManaUnit>): Boolean {
        if (from != source) return false
        units.getOrPut(to) { mutableListOf() } += made
        return true
    }
}

/**
 * One flow's working context: the [recorder] whose state changes are made on, and the [asker] for its decisions. The
 * view of the game is worked out again only when something changed.
 */
internal class Act(val recorder: Recorder, val asker: Asker) {
    val state: GameState get() = recorder.state

    // jou fixes
    /** CR 121.8: how many spells are being cast and abilities activated right now, one while another's costs are paid: a card drawn meanwhile is
     * kept face down in its owner's hand until all of them are cast or activated ([Actions.turnUpDrawn]). */
    var underway: Int = 0
    /** The cards drawn since and kept face down, in the order drawn. */
    val drawnFaceDown: MutableList<DrawnFaceDown> = mutableListOf()

    /** Keys of the replacements whose "instead" instructions are running: they don't apply to their own events (CR 614.5). */
    val replacing: MutableSet<String> = mutableSetOf()
    // hob
    /** Names bound by the resolving spell's own replacement as it applied ("exile it instead … You may cast that card"): the
     * resolving steps take them after the effect that made the replaced event (CR 614.15). */
    val ownInsteadBinds: MutableMap<String, arcanum.engine.state.NamedValue> = mutableMapOf()
    // cr 05
    /** The actions begun so far that count as done for "if you do" and "if they don't" whatever replacements made of them (CR 118.11, 118.12): draws, each
     * one a card was drawn for, a replacement replaced, or an empty library left undone (CR 121.3); grn fixes: damage proposed to a player or permanent
     * still there, prevented or replaced too, and 0 damage; cr 47: counters put, life gained or lost and tokens created, replaced by fewer or none too;
     * m14 fixes 2: what is done to all of a group, also with nothing in it. */
    var actionsBegun: Int = 0
    // emn
    /** While a spell's total cost is paid (CR 601.2g, h), who is casting it and the spell: what that player sacrifices, for a cost of it or of a mana
     * ability, is marked [arcanum.engine.change.Meaning.WhileCasting]. */
    var casting: Pair<arcanum.engine.state.PlayerId, ObjectId>? = null

    // reaudit7 cr 23
    /** The searches of libraries that go on: those the instructions made since that library was last shuffled. More of them of the same
     * library are the same search (CR 701.23h). Kept between the steps of a resolution ([arcanum.engine.decision.Continuation.Resolving.searches]). */
    var searches: List<arcanum.engine.decision.LibrarySearch> = emptyList()

    // avr fixes
    /** The hidden cards the steps before these showed in this resolution ([arcanum.engine.decision.Continuation.Resolving.shown]). */
    var shownBefore: List<Change.Shown> = emptyList()
    private val began = recorder.changes.size

    /** The hidden cards this resolution showed so far, each while it is the same object (CR 701.20a, 701.20e). */
    fun shownSoFar(): List<Change.Shown> = Knowledge.shownSoFar(recorder, began, shownBefore)

    /** Cards being put on top of their library at the same time as what is happening now: a shuffle leaves them there (CR 701.24g). */
    var keptOnTop: List<ObjectId> = emptyList()
        private set

    fun <T> keepingOnTop(cards: List<ObjectId>, block: () -> T): T {
        val outer = keptOnTop
        keptOnTop = outer + cards
        try { return block() } finally { keptOnTop = outer }
    }

    /** Cards their owners arranged ahead of the event that puts them into their graveyards together (CR 404.3), topmost first ([arrangeAhead]). */
    private val arrangedAhead = mutableMapOf<PlayerId, List<ObjectId>>()

    /**
     * CR 404.3, 101.4: [player] arranges [cards], theirs, which they just chose to go to their graveyard, right after that choice instead of as they
     * go there: where other players still make theirs before anything moves, so that choice and order can be answered together.
     */
    fun arrangeAhead(player: PlayerId, source: ObjectId?, cards: List<ObjectId>) {
        if (state.arrangesGraveyards && cards.size > 1) arrangedAhead[player] = order(player, source, cards, Decision.ChooseObjects.ORDER_INTO_GRAVEYARD)
    }

    /** The order [player] put [cards] in ahead ([arrangeAhead]); null when they weren't asked about every one of them. */
    fun arrangedAhead(player: PlayerId, cards: List<ObjectId>): List<ObjectId>? =
        arrangedAhead[player]?.takeIf { it.containsAll(cards) }?.filter { it in cards }

    private var viewSize = -1
    private var viewLast: Change? = null
    private var cached: View? = null

    /** The view (CR 613) of the game as it is now. */
    fun view(): View {
        val last = recorder.changes.lastOrNull()
        if (cached == null || viewSize != recorder.changes.size || viewLast !== last) {
            cached = Engine.view(state)
            viewSize = recorder.changes.size
            viewLast = last
        }
        return cached!!
    }

    fun board(): ViewBoard = ViewBoard(state, view(), changingZones)

    /** reaudit cr 07: the objects of the zone change whose replacements are being applied now ([Actions.move]): a permanent entering, the
     * others entering or leaving with it (CR 614.13a, b). */
    var changingZones: Set<ObjectId> = emptySet()

    fun evaluator(ctx: Context): Evaluator = Evaluator(board(), ctx)

    fun record(change: Change) = recorder.record(change)

    fun obj(id: ObjectId): GameObject? = state.obj(id)

    /** The controller of [id] after layers, else its owner (CR 108.4a). */
    fun controllerOf(id: ObjectId): PlayerId? = board().controller(id)

    /** What everyone can see of [id] now (D33): its characteristics after layers, for last known information. */
    fun snapshot(id: ObjectId): ObjectSnapshot? {
        val o = state.obj(id) ?: return copySnapshot(id)
        val v = view()[id]
        return ObjectSnapshot(
            id = id, owner = o.owner, controller = v?.controller ?: o.controller, zone = o.zone,
            characteristics = v?.characteristics, counters = o.counters, damage = o.damage, tapped = o.tapped,
            token = o.isToken, attachedTo = o.attachedTo, cast = o.cast, linked = o.linked, statuses = arcanum.engine.state.snapshotStatuses(o),
            marks = o.marks,
            copiable = v?.copiable?.takeIf { it != arcanum.engine.view.Copiable.plain(o) },
            attachments = if (o.zone != arcanum.api.Zone.Battlefield) emptyList()
                else state.phasedIn.filter { other -> (state.obj(other)?.attachedTo as? TargetRef.Object)?.id == id },
            frontFaceCost = arcanum.engine.query.FrontFaces.cost(state, o),
            stationsWithToughness = v?.has { it == arcanum.api.Mechanic.StationsWithToughness } == true,
            cantBeCopied = v?.has { it == arcanum.api.Mechanic.CantBeCopied } == true,
            basePower = v?.modifiedBasePower,
        ).inCombatOf(state)
    }

    /** A copy of a spell on the Stack as everyone sees it (CR 707.10: a spell without a card). */
    private fun copySnapshot(id: ObjectId): ObjectSnapshot? {
        val item = state.stackItems[id]?.takeIf { it.kind is arcanum.engine.state.StackItemKind.SpellCopy } ?: return null
        val v = view()[id]
        return ObjectSnapshot(id = id, owner = item.controller, controller = v?.controller ?: item.controller, zone = arcanum.api.Zone.Stack,
            characteristics = v?.characteristics, cast = item.cast)
    }

    // ---- Decisions (each asked only when there is a choice, P5)

    // reaudit cr 16
    /** The Stack item whose instructions are being followed (CR 608.2), whose controller decides who makes a choice of its for a player who
     * left the game (CR 800.4g); null in other flows. */
    var resolving: arcanum.engine.state.StackItem? = null

    /** Asks [decision] through the [asker]; one of a player who left the game is decided as CR 800.4f–h say
     * ([arcanum.engine.setup.LeftPlayers]): a cost not paid, without asking; the next player, or a player the object's
     * controller chooses first, deciding it. */
    fun ask(decision: (DecisionId) -> Decision): Answer {
        val about = askingAbout
        val secret = askingSecretly
        if (about.isEmpty() && !secret) return askOf(decision)
        val answer = try {
            askOf(decision)
        } catch (n: NeedDecision) {
            throw if (n.about.isNotEmpty()) NeedDecision(n.decision, n.about, n.secret || secret, n.group)
                else NeedDecision(n.decision, about, n.secret || secret, askingGroup.takeIf { about.isNotEmpty() }.orEmpty())
        }
        if (about.isNotEmpty()) asker.last?.let { answeredFor += arcanum.engine.decision.AnsweredFor(about, it(), answer, secret) }
        return answer
    }

    /** Whether a secret choice ("secretly choose", [arcanum.api.Step.Choose.secret]) is asking now: a decision asked meanwhile is
     * one ([arcanum.engine.Pending.secret]). */
    var askingSecretly: Boolean = false

    /**
     * Problem report 6QKG9L: the objects of the "for each" repetition asking now (CR 608.2c), its innermost one's; empty outside
     * one. A decision asked meanwhile is asked about them ([arcanum.engine.Pending.about]) and, answered, listed in [answeredFor].
     */
    var askingAbout: List<ObjectId> = emptyList()

    /** The objects of every repetition of the "for each" step [askingAbout] is one of, in its order ([arcanum.engine.Pending.group]). */
    var askingGroup: List<List<ObjectId>> = emptyList()

    /** The decisions asked about objects ([askingAbout]) and answered so far by this step ([arcanum.engine.Pending.answered]). */
    val answeredFor: MutableList<arcanum.engine.decision.AnsweredFor> = mutableListOf()

    // vcube
    /** The vote being taken now (CR 701.38), with the votes given before the one asked for ([arcanum.engine.Pending.voting]); null outside one. */
    var voting: arcanum.engine.decision.Voting? = null

    // bng chunk 05c
    /** The piles being made while one of them is asked for ([arcanum.engine.Pending.separating]); null otherwise. */
    var separating: arcanum.engine.decision.Separating? = null
        private set
    private val separated = mutableListOf<arcanum.engine.decision.SeparatedPiles>()
    private var pilesNow: List<List<ObjectId>> = emptyList()

    /** CR 700.3: [player]'s choice, [ask], of [pile] among [options]; the piles made so far are open to every player meanwhile. */
    fun makePile(player: PlayerId, pile: arcanum.api.Choice.Pile, options: List<ObjectId>, ask: () -> List<ObjectId>): List<ObjectId> {
        if (pile.number == 1) {
            pilesNow = emptyList()
            // A player's piles made before are those of another separation
            if (separated.any { it.player == player }) separated.clear()
        }
        separating = arcanum.engine.decision.Separating(separated.toList(), pilesNow, pile.of)
        val chosen = ask()
        separating = null
        pilesNow = pilesNow + listOf(chosen)
        if (pile.number == pile.of - 1) separated += arcanum.engine.decision.SeparatedPiles(player, pilesNow + listOf(options - chosen.toSet()))
        return chosen
    }

    private fun askOf(decision: (DecisionId) -> Decision): Answer {
        val id = asker.nextId()
        val answer = asker.given(state, decision) ?: askNow(decision)
        // cr 49: what was asked, of the player who was to decide it, whoever answered
        recorder.asked?.add(Answer.Given(decision(id), answer))
        return answer
    }

    /** cr 54: [player]'s payment to assist with the spell [source] is made, with [spent]: noted with their answer ([Answer.Given.spent]). */
    fun assisted(player: PlayerId, source: ObjectId?, spent: List<arcanum.engine.state.ManaUnit>) {
        val asked = recorder.asked ?: return
        val at = asked.indexOfLast { it.question is Decision.ManaPayment && it.question.player == player && it.question.source == source }
        if (at >= 0) asked[at] = asked[at].copy(spent = spent)
    }

    // cr 66
    /** The choices of objects [source] asked with the words [texts] before a player left the game, in the order they were made ([Asker.takenAlready]). */
    fun chosenAlready(source: ObjectId?, texts: Set<String>): List<Pair<PlayerId, List<ObjectId>>> =
        asker.takenAlready { it is Decision.ChooseObjects && it.source == source && it.text in texts }.map { g ->
            recorder.asked?.add(g) // another player may leave too
            g.question.player to (g.answer as Answer.Objects).chosen
        }

    private fun askNow(decision: (DecisionId) -> Decision): Answer {
        if (state.players.none { it.lost }) return asker.ask(decision)
        val first = decision(asker.nextId())
        return when (val r = arcanum.engine.setup.LeftPlayers.redirect(state, first, resolving)) {
            null -> asker.ask(decision)
            // A payment they were making isn't handed to anyone else (CR 800.4f): it stays theirs, for the host
            arcanum.engine.setup.LeftPlayers.Redirect.NotPaid -> if (first is Decision.May) Answer.YesNo(false) else asker.ask(decision)
            is arcanum.engine.setup.LeftPlayers.Redirect.To ->
                asker.ask { id -> arcanum.engine.setup.LeftPlayers.reassigned(decision(id), id, r.player) }
            is arcanum.engine.setup.LeftPlayers.Redirect.ChosenBy -> {
                val chosen = (asker.ask { id -> Decision.ChoosePlayer(id, r.chooser, first.source, r.options) } as? Answer.Player)?.player
                    ?.takeIf { it in r.options } ?: throw IllegalArgumentException("Choose who decides among ${r.options} (CR 800.4g)")
                asker.ask { id -> arcanum.engine.setup.LeftPlayers.reassigned(decision(id), id, chosen) }
            }
        }
    }

    fun yesNo(player: PlayerId, source: ObjectId?, text: String, cost: arcanum.api.Cost? = null, about: List<ObjectId> = emptyList()): Boolean =
        (ask { Decision.May(it, player, source, text, cost, about = about) } as Answer.YesNo).yes

    /** I-D18: [player] is asked a decision the rules leave them no choice in when they turned "Skip when I have no
     * choice" off and the skip depends on cards only they may see ([hiddenDecides]). */
    fun asksAnyway(player: PlayerId, hiddenDecides: Boolean): Boolean = hiddenDecides && !recorder.prefs.skipsWhenNoChoice(player)

    /** Whether [player] is asked a choice with a single possible answer too ([GameState.askedEveryChoice]). */
    fun asksEvery(player: PlayerId): Boolean = state.asksEvery(player)

    /** A cost [player] can't pay ("you may discard a land card", CR 118.3): asked anyway when [asksAnyway] (I-D18), or when paying is theirs to choose ([may])
     * and they [asksEvery], with only "no" accepted ([Decision.May.payable]). */
    fun cannotPay(player: PlayerId, source: ObjectId?, text: String, cost: arcanum.api.Cost?, hiddenDecides: Boolean, may: Boolean) {
        if (!asksAnyway(player, hiddenDecides) && !(may && asksEvery(player))) return
        val yes = (ask { Decision.May(it, player, source, text, cost, payable = false) } as Answer.YesNo).yes
        require(!yes) { "The cost can't be paid" }
    }

    /**
     * Whether what [player] may choose among [pool] depends on cards only they may see (I-D18): a card of the pool in
     * their hand, outside the game or that only they may look at (not a face-down permanent or spell, which everyone
     * sees as it is, CR 708.2a) for which [decides] (whether it would be offered depends on what card it is).
     */
    fun hiddenDecides(player: PlayerId, pool: List<ObjectId>, decides: (ObjectId) -> Boolean): Boolean {
        if (pool.isEmpty()) return false
        val private = Knowledge.privateTo(state, view(), player)
        val deciding = pool.filter { id ->
            id in private && state.obj(id)?.zone.let { it != arcanum.api.Zone.Battlefield && it != arcanum.api.Zone.Stack } && decides(id)
        }
        return deciding.isNotEmpty()
    }

    /**
     * Chooses [min]..[max] of [options]; with no more options than [min] all are chosen without asking (CR 609.3: the one
     * combination that is legal), and with none nothing is asked, unless [asksAnyway] for [hiddenDecides] (I-D18): then the forced
     * choice is asked with only that answer (all of them, or none). With a [max] of 0 ("discard X cards", X = 0) nothing is asked whatever is
     * hidden: the number, not the cards, leaves no choice, so [max] is always the number asked for, never one worked out from [options].
     * A player who [asksEvery] is asked a forced choice too where there is something to choose. Any other count leaves more than one combination ("up to", a "you may", more options than are chosen) and is asked. [others]: the cards of the group chosen from that can't be chosen
     * ([Decision.ChooseObjects.others]); [among]: the choice is from among such a group ([Decision.ChooseObjects.among]), and one
     * made without asking is recorded as [GameEvent.ChosenWithoutAsking] for the hosts to show. [they]: the players [text]'s "they"
     * means ([Decision.ChooseObjects.they]).
     */
    fun chooseObjects(
        player: PlayerId, source: ObjectId?, options: List<ObjectId>, min: Int, max: Int?, text: String,
        hiddenDecides: Boolean = false, others: List<ObjectId> = emptyList(), among: Boolean = false, they: List<PlayerId> = emptyList(),
    ): List<ObjectId> {
        // cr 30, CR 107.1b: up to a negative number is none
        val top = max?.coerceIn(0, options.size) ?: options.size
        val forced = when {
            options.isEmpty() || top == 0 -> emptyList()
            options.size <= min -> options
            else -> null
        }
        if (forced != null) {
            if (max != null && max <= 0 || !asksAnyway(player, hiddenDecides) && !(forced.isNotEmpty() && asksEvery(player))) {
                if (among) record(Change.Happened(GameEvent.ChosenWithoutAsking(player, forced, options, others, text)))
                return forced
            }
            val chosen = (ask { Decision.ChooseObjects(it, player, source, forced, forced.size, forced.size, text, others = others, among = among, they = they) } as Answer.Objects).chosen
            require(chosen.toSet() == forced.toSet()) { "Not a valid choice: $chosen" }
            return forced
        }
        val chosen = (ask { Decision.ChooseObjects(it, player, source, options, min.coerceAtMost(top), top, text, others = others, among = among, they = they) } as Answer.Objects).chosen
        require(chosen.all { it in options } && chosen.size in min.coerceAtMost(top)..top) { "Not a valid choice: $chosen" }
        return fromPiles(player, source, chosen, options)
    }

    // bfz
    /**
     * CR 406.4: a player who chooses a card exiled face down that they may not look at chooses its pile, and the card is picked at random from it:
     * [chosen] with each such card replaced by one of its pile among [options]. Nothing is picked where all of the pile's are chosen.
     */
    fun fromPiles(player: PlayerId, source: ObjectId?, chosen: List<ObjectId>, options: List<ObjectId>): List<ObjectId> {
        fun pile(id: ObjectId): Long? = state.obj(id)?.takeIf { it.zone == arcanum.api.Zone.Exile && it.faceDown }
            ?.let { o -> o.statuses.status<arcanum.engine.state.ObjectStatus.FaceDownPile>()?.number }
        if (chosen.none { pile(it) != null }) return chosen
        val seen = Knowledge.visible(state, view(), player)
        val picked = chosen.filter { it !in seen && pile(it) != null }.groupBy { pile(it) }.values.associate { mine ->
            val among = options.filter { it !in seen && pile(it) == pile(mine.first()) }
            mine to if (among.size <= mine.size) mine else randomObjects(player, source, among, mine.size)
        }.flatMap { (mine, random) -> mine.zip(random) }.toMap()
        return chosen.map { picked[it] ?: it }
    }

    /**
     * Chooses at least [min] of [options] whose [total] is reached, any number beyond that, as one selection (CR 701.59a; the
     * answer is checked as it comes, [AnswerCheck]). Asked whenever there is anything to choose: unlike [chooseObjects] nothing
     * is forced, since which cards go is the player's to confirm even when only all of them reach the total. With a public
     * pool nothing hidden decides anything ([asksAnyway]).
     */
    fun chooseReaching(player: PlayerId, source: ObjectId?, options: List<ObjectId>, min: Int, total: arcanum.api.Total, text: String): List<ObjectId> {
        if (options.isEmpty()) return emptyList()
        return (ask { Decision.ChooseObjects(it, player, source, options, min, null, text, total) } as Answer.Objects).chosen
    }

    /** Puts all of [options] in an order (first: top of a library). */
    fun order(player: PlayerId, source: ObjectId?, options: List<ObjectId>, text: String): List<ObjectId> {
        if (options.size < 2) return options
        check(text.startsWith(Decision.ChooseObjects.ORDER)) { "Not the words of an order: $text" }
        val chosen = (ask { Decision.ChooseObjects(it, player, source, options, options.size, options.size, text) } as Answer.Objects).chosen
        require(chosen.toSet() == options.toSet() && chosen.size == options.size) { "Order every one once: $chosen" }
        return chosen
    }

    /** Where in this call's changes [id] was last tapped for mana. */
    private fun lastTapForMana(id: ObjectId): Int? = recorder.changes.indexOfLast { it is Change.Status && it.id == id && it.flag == arcanum.engine.state.StatusFlag.Tapped && it.after &&
        arcanum.engine.change.Meaning.ManaAdded in it.meanings }.takeIf { it >= 0 }

    // ogw chunk 07
    /**
     * The mana made by the ability that last tapped [id] for mana (CR 106.12), in any player's pool and also if spent since: not what an earlier
     * one made and is still in a pool. Null when [id] wasn't tapped for mana in this call (triggered mana abilities resolve in the same one).
     */
    fun madeByTapping(id: ObjectId): List<arcanum.engine.state.ManaUnit>? {
        val added = arcanum.engine.change.Meaning.ManaAdded
        val tapped = lastTapForMana(id) ?: return null
        return recorder.changes.drop(tapped + 1).filterIsInstance<Change.ManaPool>().filter { added in it.meanings }
            .flatMap { it.after.drop(it.before.size) }.filter { it.source == id }
    }

    // ogw fixes
    /** How many triggered abilities waited as [id] was last tapped for mana in this call: those after them triggered since. Null when none did. */
    fun waitingAsTapped(id: ObjectId): Int? = lastTapForMana(id)?.let { tapped ->
        recorder.changes.drop(tapped + 1).firstNotNullOfOrNull { it as? Change.TriggersWaiting }?.before?.size }

    /** The mana an ability tapping its permanent for mana makes, while it resolves and something replaces it ([arcanum.engine.mana.Mana.TapReplacements]). */
    var producing: Producing? = null

    /** Colours (null: colorless) already said for the choices coming (a payment's triggered mana abilities, CR 605.4a). */
    var colorsAhead: MutableList<Color?>? = null

    fun chooseColor(player: PlayerId, source: ObjectId?, among: List<Color>): Color =
        checkNotNull(chooseManaType(player, source, among, colorless = false)) { "Colorless isn't a colour (CR 105.4)" }

    /** rna fixes: a type of mana among [among] and colourless when [colorless] ("one mana of any type that a land you control could
     * produce", "… that land produced", CR 106.1b, 106.7): null is colourless; the only one there is without asking, unless the player is
     * asked every choice. */
    fun chooseManaType(player: PlayerId, source: ObjectId?, among: List<Color>, colorless: Boolean): Color? {
        val types: List<Color?> = if (colorless) among + null else among
        // A payment asks nothing new ([asksEvery] is for choices of their own)
        if (types.size == 1 && (colorsAhead != null || !asksEvery(player))) return types.single()
        colorsAhead?.let { ahead ->
            // Colorless said ahead goes first: only a choice of a type can take it, a colour any choice
            val said = if (colorless && null in ahead) ahead.indexOf(null) else ahead.indexOfFirst { it in types }
            if (said >= 0) return ahead.removeAt(said)
        }
        return when (val answer = ask { Decision.ChooseColor(it, player, source, among, colorless) }) {
            is Answer.Colorless -> null
            else -> (answer as Answer.ColorChoice).color
        }
    }

    /**
     * [min] to [max] different colours among [among], chosen at once ([Decision.ChooseColors]; CR 105.1, 106.1a): those [colorsAhead]
     * says first (a payment's triggered mana abilities, CR 605.4a), the rest asked; all that are offered without asking when no more
     * are offered than must be chosen, and none when none can be.
     */
    fun chooseColors(player: PlayerId, source: ObjectId?, among: List<Color>, min: Int, max: Int): List<Color> {
        val offered = among.distinct()
        val most = minOf(max, offered.size)
        val least = minOf(min, most)
        if (most <= 0) return emptyList()
        val said = mutableListOf<Color>()
        colorsAhead?.let { ahead -> ahead.toList().forEach { c -> if (c != null && said.size < most && c in offered && c !in said) { said += c; ahead.remove(c) } } }
        if (said.isNotEmpty() && said.size >= least) return said
        val rest = offered - said.toSet()
        if (rest.size <= least - said.size && (rest.isEmpty() || colorsAhead != null || !asksEvery(player))) return said + rest
        return said + (ask { Decision.ChooseColors(it, player, source, rest, least - said.size, most - said.size) } as Answer.Colors).chosen
    }

    /** A number from [min] to [max] (null: any), never a negative one (CR 107.1b): cr 53: where the most there is would be less than the least, the least
     * is the only choice ("pay any amount of life" with a life total below 0: 0, CR 119.4b). */
    fun chooseNumber(player: PlayerId, source: ObjectId?, min: Int, max: Int?): Int {
        val least = min.coerceAtLeast(0)
        val most = max?.coerceAtLeast(least)
        return if (most == least && !(most > 0 && asksEvery(player))) least else (ask { Decision.ChooseNumber(it, player, source, least, most) } as Answer.Number).value
    }

    fun choosePlayer(player: PlayerId, source: ObjectId?, options: List<PlayerId>): PlayerId? = when {
        options.isEmpty() -> null
        options.size == 1 && !asksEvery(player) -> options.single()
        else -> (ask { Decision.ChoosePlayer(it, player, source, options) } as Answer.Player).player
    }

    /** Which of [options] makes a choice ("an opponent chooses"): [player] picks one of several (CR 102.3). Whose choice it is isn't one of theirs where only
     * one could make it, so that is never asked ([asksEvery]). */
    fun whoChooses(player: PlayerId, source: ObjectId?, options: List<PlayerId>): PlayerId? = options.singleOrNull() ?: choosePlayer(player, source, options)

    /** [naming]: the object an option names ([Decision.ChooseOption.naming]); [piles]: the piles a pile choice is between
     * ([Decision.ChooseOption.piles]). */
    fun chooseOption(player: PlayerId, source: ObjectId?, options: List<String>, naming: Map<String, ObjectId> = emptyMap(), text: String? = null,
        piles: Decision.Piles? = null): String =
        if (options.size == 1 && !asksEvery(player)) options.single() else (ask { Decision.ChooseOption(it, player, source, options, text, naming, piles) } as Answer.Option).chosen

    fun chooseSubtype(player: PlayerId, source: ObjectId?, among: List<Subtype>?): Subtype =
        (ask { Decision.ChooseSubtype(it, player, source, among) } as Answer.SubtypeChoice).subtype

    fun chooseCardType(player: PlayerId, source: ObjectId?, among: List<CardType>): CardType =
        if (among.size == 1 && !asksEvery(player)) among.single() else (ask { Decision.ChooseCardType(it, player, source, among) } as Answer.CardTypeChoice).cardType

    fun chooseCardName(player: PlayerId, source: ObjectId?, filter: ObjectFilter): String =
        (ask { Decision.ChooseCardName(it, player, source, filter) } as Answer.CardName).name

    /** [min] to [max] of the legal targets [options] (CR 601.2c); not asked when there is none or none can be chosen ("up to X", X = 0). */
    fun chooseTargets(player: PlayerId, source: ObjectId?, slot: String, options: List<TargetRef>, min: Int, max: Int?, amounts: List<Int> = emptyList()): List<TargetRef> {
        if (options.isEmpty() || max != null && max <= 0) return emptyList()
        val chosen = (ask { Decision.Targets(it, player, source, slot, options, min, max, amounts) } as Answer.Targets).chosen
        require(chosen.all { it in options }) { "Not a legal target: $chosen" }
        return chosen
    }

    /** Chooses one of [options] for [slot] where only several leave a choice (or one, of a player who [asksEvery]); null with none. */
    fun chooseOne(player: PlayerId, source: ObjectId?, slot: String, options: List<TargetRef>): TargetRef? =
        if (options.isEmpty() || options.size == 1 && !asksEvery(player)) options.firstOrNull() else chooseTargets(player, source, slot, options, 1, 1).single()

    /** A random result, answered by the host at once (D25). */
    fun random(player: PlayerId, source: ObjectId?, what: RandomKind): Answer =
        ask { Decision.Random(it, player, source, what) }.also { if (what !is RandomKind.Objects || what.count < what.among.size) randomSeen = true }

    // jou sweep
    /** Whether something was decided at random here, which a player knows by now: what is done with it isn't taken back for another result (CR 734.1). */
    var randomSeen: Boolean = false
        private set

    /** [player] pays mana [cost] while something resolves (CR 118.12, 608.2g): how is asked ([Decision.ManaPayment], with
     * the engine's suggestion, §7.8), then it is paid. [xCost]: the cost contains {X} (mh3 fixes, CR 106.6). [reserved]: what the rest of the
     * cost could be paid with, which the suggestion leaves for it (aer sweep). */
    fun payMana(player: PlayerId, source: ObjectId?, cost: arcanum.api.ManaCost, xCost: Boolean = false,
                reserved: arcanum.engine.mana.Mana.Reserved = arcanum.engine.mana.Mana.Reserved.NONE, or: List<arcanum.api.ManaCost> = emptyList()) {
        val ways = listOf(cost) + or
        if (ways.any { arcanum.engine.mana.Mana.needs(it).isEmpty() }) return
        val snap = arcanum.engine.casting.Snapshot(state, trial = recorder.trial)
        val uses = (ask {
            val options = arcanum.engine.mana.Mana.options(snap, player, cost, null, xCost = xCost)
            val suggested = arcanum.engine.casting.Costs.suggested(ways, emptyList()) { way, _ -> arcanum.engine.mana.Mana.suggestion(snap, player, way, null, reserved = reserved, xCost = xCost) }
            Decision.ManaPayment(it, player, source, cost, options, suggested.uses,
                xCost = xCost, costChoices = arcanum.engine.mana.Mana.costChoices(snap, player, options), keptOpen = suggested.keptOpen, orCosts = or)
        } as Answer.ManaPayment).uses
        fun pay(act: Act, way: arcanum.api.ManaCost, with: List<arcanum.engine.decision.ManaUse>) =
            arcanum.engine.casting.Payment.payOnResolution(act, player, way, with, xCost = xCost, life = reserved.life)
        // cr 47: the first of the costs they pay, tried on a copy of the game; when they pay none, the first is refused as it is paid
        val (way, with) = (if (ways.size == 1) null else ways.firstNotNullOfOrNull { way ->
            val with = arcanum.engine.casting.Costs.movedLife(uses, cost, way) ?: return@firstNotNullOfOrNull null
            try { pay(Act(Recorder(state.deepCopy()), Asker.NONE), way, with); way to with }
            catch (_: NeedDecision) { way to with }
            catch (_: IllegalArgumentException) { null }
        }) ?: (cost to uses)
        pay(this, way, with)
    }

    /** [player] looks at [ids], or everyone sees them when [public]: a [Change.Shown] of those not public already (a
     * search, scry, look or reveal; what a host shows each player, [arcanum.engine.Host.revealed]). [look]: [Change.Shown.look]. */
    fun show(player: PlayerId, ids: List<ObjectId>, public: Boolean = false, look: Boolean = false) {
        val hidden = ids.distinct().filter { id -> state.obj(id)?.let { !Knowledge.public(it) } == true }
        if (hidden.isNotEmpty()) record(Change.Shown(if (public) null else player, hidden, look))
    }

    /** Ids for "[count] of [among] at random"; [library]: the whole library a shuffle is of ([RandomKind.Objects.library]). */
    fun randomObjects(player: PlayerId, source: ObjectId?, among: List<ObjectId>, count: Int, library: List<ObjectId> = emptyList()): List<ObjectId> =
        (random(player, source, RandomKind.Objects(among, count, library)) as Answer.RandomObjects).chosen
}
