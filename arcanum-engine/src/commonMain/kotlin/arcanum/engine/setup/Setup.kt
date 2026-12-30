package arcanum.engine.setup

import arcanum.api.CardDefinition
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Pending
import arcanum.engine.Progress
import arcanum.engine.action.Act
import arcanum.engine.action.Actions
import arcanum.engine.action.Asker
import arcanum.engine.action.NeedDecision
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.change.GameEvent
import arcanum.engine.change.Meaning
import arcanum.engine.change.Recorder
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Input
import arcanum.engine.state.CardId
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.PlayerState
import arcanum.engine.state.PriorityState
import arcanum.engine.state.TurnState
import arcanum.engine.turn.Steps
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One card of a deck: the host's own card id and the card's definition. */
@Serializable
data class DeckCard(val card: CardId, val definition: CardDefinition)

/**
 * A player at the table, in seat order (clockwise, CR 103.1): their [deck], which becomes their library (CR 103.3), and
 * their [sideboard], the cards they own outside the game, a companion among them (CR 100.4, 103.2a, 400.11).
 */
@Serializable
data class Seat(val player: PlayerId, val deck: List<DeckCard>, val sideboard: List<DeckCard> = emptyList())

/**
 * How a game starts ([Input.StartGame], CR 103).
 *
 * - [startingPlayer]: given by the host (a variant or the players agreed): nobody chooses.
 * - [chooser]: who chooses the starting player, the loser of the previous game of a match (CR 103.1). Null: a random
 *   result the host answers (D25) picks the chooser, the "mutually agreeable method" of a match's first game.
 * - [handSize]: the starting hand size (CR 103.5); [handSizes]: a player's own (a variant's hand modifier, CR 103.5a). Effects
 *   that modify it ([arcanum.api.Mechanic.StartingHandSize]) change either.
 * - [freeFirstMulligan]: the first mulligan doesn't count (CR 103.5c); null: only in a multiplayer game.
 */
@Serializable
data class StartOptions(
    val startingPlayer: PlayerId? = null,
    val chooser: PlayerId? = null,
    val handSize: Int = 7,
    val freeFirstMulligan: Boolean? = null,
    /** A Conspiracy Draft game (CR 103.2e, 905.4): each player may put conspiracy cards from their sideboard into the command zone. */
    val conspiracies: Boolean = false,
    val handSizes: Map<PlayerId, Int> = emptyMap(),
    /**
     * A host variant of CR 103.5 for players who don't sit together: each player's mulligans are their own. A player's
     * declaration is taken as soon as it is made, in the order the players make them, not in rounds: a mulligan at once
     * (their hand shuffled back, a new hand drawn, then their choice of cards to put on the bottom), a keep ending their
     * process. The open decision is the next one in turn order of a player who hasn't kept (their declaration, or the
     * bottom choice their last mulligan owes); any other player who hasn't kept may make theirs ahead of it
     * ([Input.SetupAnswer]). Each player's hands and library come out as an order of declarations by the rules would give
     * them (each draws only from their own library); only who decides knowing what differs.
     * No player waits for another's companion either (CR 103.2b): a player to be asked about one ([companions]) answers it first of
     * their own opening ([Mulligans.companions]), with their opening hand drawn, before they keep or mulligan.
     */
    val simultaneousMulligans: Boolean = false,
    /** The format's minimum deck size (CR 100.2a: 60 in constructed play, 100.2b: 40 in limited play), which a companion condition
     * may count from ("at least twenty cards more than the minimum deck size", CR 702.139a); null when the host doesn't say,
     * and such a condition is then left to the player. */
    val minimumDeckSize: Int? = null,
    /** What players chose beforehand as their companion (CR 103.2b): the card outside the game, revealed without asking when its condition is
     * met, else not at all; null: none, and nothing is revealed. A player not in it is asked when a card of theirs outside the game could be. */
    val companions: Map<PlayerId, CardId?> = emptyMap(),
)

/** Where starting the game is ([Continuation.Setup]): each stage is done at once or waits for a decision. */
@Serializable
sealed interface SetupStage {
    /** CR 103.1: who takes the first turn. */
    @Serializable @SerialName("starting-player") data object StartingPlayer : SetupStage

    /** CR 103.2b: the next player in turn order not [asked] yet may reveal a companion, or has the one chosen beforehand revealed. */
    @Serializable @SerialName("companion") data class RevealCompanion(val asked: List<PlayerId> = emptyList()) : SetupStage

    /** CR 103.2e, 905.4: in a Conspiracy Draft game, the next player in turn order not [asked] yet puts conspiracies into the command
     * zone. */
    @Serializable @SerialName("conspiracies") data class Conspiracies(val asked: List<PlayerId> = emptyList()) : SetupStage

    /** CR 103.3: every deck is shuffled and becomes a library. */
    @Serializable @SerialName("shuffle") data object Shuffle : SetupStage

    /** CR 103.5: every player draws their starting hand. */
    @Serializable @SerialName("draw") data object Draw : SetupStage

    /** CR 103.5: the next player in turn order who hasn't kept declares keep or mulligan. */
    @Serializable @SerialName("declare") data class Declare(val mulligans: Mulligans) : SetupStage

    /** CR 103.5: everyone who declared a mulligan takes it at the same time: hands shuffled back, new hands drawn; with
     * [StartOptions.simultaneousMulligans], [player] alone takes theirs, as soon as they declared it. */
    @Serializable @SerialName("mulligan") data class Mulligan(val mulligans: Mulligans, val player: PlayerId? = null) : SetupStage

    /** CR 103.5: then each of them, in turn order, puts cards on the bottom; [done] already did. */
    @Serializable @SerialName("bottom") data class Bottom(val mulligans: Mulligans, val done: List<PlayerId> = emptyList()) : SetupStage

    /** CR 103.6: the next player in turn order not in [done] takes their opening-hand actions. */
    @Serializable @SerialName("opening-hand") data class OpeningHand(val done: List<PlayerId> = emptyList()) : SetupStage

    /** CR 103.8: the starting player's first turn begins. */
    @Serializable @SerialName("first-turn") data object FirstTurn : SetupStage
}

/** The mulligan process so far (CR 103.5): mulligans [taken] by each player, who [kept], and who declared a mulligan in
 * this round ([taking]); with [StartOptions.simultaneousMulligans], who took a mulligan and still owes the cards it puts
 * on the bottom. */
@Serializable
data class Mulligans(
    val taken: Map<PlayerId, Int> = emptyMap(),
    val kept: List<PlayerId> = emptyList(),
    val taking: List<PlayerId> = emptyList(),
    /** With [StartOptions.simultaneousMulligans]: the players who still choose their companion, before anything else of their opening. */
    val companions: Map<PlayerId, CompanionQuestion> = emptyMap(),
)

/** A player's choice of a companion while the others go on with their openings (CR 103.2b): one of [options], whose condition their starting deck
 * meets, or none; [others] are their companions whose condition it fails. */
@Serializable
data class CompanionQuestion(val options: List<ObjectId>, val others: List<ObjectId> = emptyList())

/** The game has begun: the first turn started (CR 103.8). Before that, [Input.StartGame] starts it. */
val GameState.started: Boolean get() = turn.number > 0

/**
 * Starting a game (CR 103): [newGame] builds the state before the game; [Input.StartGame] then runs CR 103.1–103.8 as
 * stages ([SetupStage]), each committed as it is done (D58), a stage waiting for a decision redone from its start with
 * the answers so far (D29):
 *
 * 1. The starting player (CR 103.1): given, or chosen by the [StartOptions.chooser], or by a player a die roll the host
 *    answers picks (D25). Turn order is seat order from the starting player (CR 103.1, 101.4).
 * 2. Companions (CR 103.2b, 702.139a): in turn order, each player with a companion outside the game whose condition
 *    their starting deck meets ([Companions]) may reveal one; one chosen beforehand ([StartOptions.companions]) is revealed
 *    without asking, or, when its condition fails or none was chosen, not at all. The question also names the companions whose condition
 *    fails ([Decision.ChooseObjects.others]). Sideboards are set aside from the start (CR 103.2a). A player with no companion among their cards
 *    outside the game isn't asked, even when they don't skip choices they don't have (a companion whose condition fails is still asked about, I-D18).
 *    With [StartOptions.simultaneousMulligans] the question comes first in that player's own opening (4), so that no hand waits for it.
 * 3. Libraries are shuffled by the host (CR 103.3, D25); each player draws their starting hand (CR 103.5).
 * 4. Mulligans (CR 103.5): the starting player, then each other player in turn order, declares keep or mulligan; then
 *    everyone who chose a mulligan takes it at once: hand shuffled back, a new hand drawn, then as many cards as
 *    mulligans taken (the first one free in multiplayer, CR 103.5c) put on the bottom of the library, in the order chosen
 *    (the last chosen lowest). This repeats until all have kept; a player whose hand is down to zero cards keeps. With
 *    [StartOptions.simultaneousMulligans] (a host variant) each player's declarations are taken as they come instead, a
 *    mulligan at once with its bottom choice, so each player's mulligans are their own.
 * 5. Opening-hand actions (CR 103.6): starting player first, each player may put cards with "if this card is in your
 *    opening hand, you may begin the game with it on the battlefield" onto the battlefield (CR 103.6a). Actions "any time you could mulligan" (CR 103.5b,
 *    [arcanum.api.Mechanic.WhenYouCouldMulligan]) are offered with each declaration, as further options ([USE] and the card's
 *    name): the action is taken, then the player declares.
 * 6. The first turn begins (CR 103.8): the starting player skips its draw when [GameState.skipFirstDraw] (CR 103.8a).
 */
internal object Setup {
    const val KEEP = "Keep"
    const val MULLIGAN = "Mulligan"
    /** The start of an option taking an action "any time you could mulligan" (CR 103.5b): "Use 1: [card name]". */
    const val USE = "Use"

    fun newGame(seats: List<Seat>, startingLife: Int, skipFirstDraw: Boolean, arrangeGraveyards: Boolean = false): GameState {
        require(seats.isNotEmpty()) { "A game needs players" }
        require(seats.map { it.player }.distinct().size == seats.size) { "Every player sits once" }
        val cards = seats.flatMap { it.deck + it.sideboard }.map { it.card }
        require(cards.distinct().size == cards.size) { "Every card has its own id" }
        var stamp = 0L
        val objects = LinkedHashMap<ObjectId, GameObject>()
        fun place(owner: PlayerId, deck: List<DeckCard>, zone: Zone): List<ObjectId> = deck.map { c ->
            val id = ObjectId.Card(c.card, 0)
            objects[id] = GameObject(id = id, owner = owner, zone = zone, definition = c.definition, timestamp = ++stamp)
            id
        }
        val players = seats.map { seat ->
            PlayerState(
                id = seat.player, life = startingLife, startingLife = startingLife,
                library = place(seat.player, seat.deck, Zone.Library),
                outside = place(seat.player, seat.sideboard, Zone.Outside),
            )
        }
        return GameState(
            _players = players.toMutableList(),
            _objects = objects,
            _turn = TurnState(0, seats.first().player, TurnStep.Untap),
            _priority = PriorityState(null),
            _timestampCounter = stamp,
            _skipFirstDraw = skipFirstDraw,
            _arrangesGraveyards = arrangeGraveyards,
        )
    }

    fun start(recorder: Recorder, input: Input.StartGame): Progress {
        val s = recorder.state
        require(!s.started) { "The game has started already" }
        val o = input.options
        val ids = s.players.map { it.id }
        require(o.startingPlayer == null || o.startingPlayer in ids) { "${o.startingPlayer} isn't in the game" }
        require(o.chooser == null || o.chooser in ids) { "${o.chooser} isn't in the game" }
        require(o.handSize >= 0) { "A starting hand size can't be negative" }
        return run(recorder, SetupStage.StartingPlayer, o, emptyList())
    }

    fun resume(recorder: Recorder, continuation: Continuation.Setup, answer: Answer): Progress =
        run(recorder, continuation.stage, continuation.options, continuation.answers + answer)

    /**
     * [Input.SetupAnswer] while [open] waits ([StartOptions.simultaneousMulligans]): [Input.SetupAnswer.player]'s own
     * declaration or bottom choice of this round, made ahead of the open decision, which is then asked again from the
     * stage as it now is (or not, once nobody needs it).
     */
    fun early(recorder: Recorder, open: Pending, input: Input.SetupAnswer): Progress {
        val c = open.continuation as? Continuation.Setup ?: throw IllegalArgumentException("Only a game's setup takes setup answers")
        require(c.options.simultaneousMulligans) { "Mulligan decisions are made in turn order (CR 103.5)" }
        val s = recorder.state
        val p = input.player
        require(!s.player(p).lost) { "$p has left the game" }
        val next: SetupStage = when (val stage = c.stage) {
            is SetupStage.Declare -> {
                val m = stage.mulligans
                require(p !in m.kept) { "$p has kept already" }
                val companions = m.companions[p]
                if (companions != null) {
                    val chosen = (input.answer as? Answer.Objects)?.chosen ?: throw IllegalArgumentException("Answer with the companion, or none")
                    require(chosen.size <= 1 && chosen.all { it in companions.options }) { "Choose one of $p's companions, or none" }
                    recorder.record(Changes.pending(s, null))
                    chosen.singleOrNull()?.let { reveal(Act(recorder, Asker(emptyList(), "companion")), p, it) }
                    SetupStage.Declare(m.copy(companions = m.companions - p))
                } else if (p in m.taking) {
                    // The cards [p]'s last mulligan puts on the bottom (CR 103.5)
                    val hand = s.player(p).hand
                    val n = bottomCount(s, m, p, c.options)
                    val chosen = (input.answer as? Answer.Objects)?.chosen ?: throw IllegalArgumentException("Answer with the cards")
                    require(chosen.size == n && chosen.distinct().size == n && chosen.all { it in hand }) { "Choose $n cards of $p's hand" }
                    recorder.record(Changes.pending(s, null))
                    if (chosen.isNotEmpty()) {
                        recorder.record(Changes.move(s, chosen, Zone.Library, Changes.Position.Bottom, meanings = listOf(Meaning.PutIntoLibrary)))
                    }
                    SetupStage.Declare(m.copy(taking = m.taking - p))
                } else {
                    val choice = (input.answer as? Answer.Option)?.chosen
                    require(choice == KEEP || (choice == MULLIGAN && canMulligan(s, m, p, c.options))) { "Answer $KEEP or $MULLIGAN" }
                    recorder.record(Changes.pending(s, null))
                    // Taken at once: [p]'s mulligans are their own
                    if (choice == MULLIGAN) SetupStage.Mulligan(m, p)
                    else {
                        recorder.record(Change.Happened(GameEvent.Kept(p, s.player(p).hand.size)))
                        SetupStage.Declare(m.copy(kept = m.kept + p))
                    }
                }
            }
            else -> throw IllegalArgumentException("No mulligan decision is open")
        }
        return run(recorder, next, c.options, emptyList())
    }

    /** The [Input.SetupAnswer]s [player] may give while [pending] is open: their declaration, or the bottom choice their
     * last mulligan owes (the first cards of their hand; any such choice is accepted), while another player's is open and
     * they haven't kept. */
    fun earlyAnswers(s: GameState, pending: Pending, player: PlayerId): List<Input> {
        val c = pending.continuation as? Continuation.Setup ?: return emptyList()
        if (!c.options.simultaneousMulligans || pending.decision.player == player || s.player(player).lost) return emptyList()
        val m = (c.stage as? SetupStage.Declare)?.mulligans ?: return emptyList()
        m.companions[player]?.let { q ->
            return (listOf(emptyList<ObjectId>()) + q.options.map { listOf(it) }).map { Input.SetupAnswer(player, Answer.Objects(it)) }
        }
        return when (player) {
            in m.kept -> emptyList()
            in m.taking -> listOf(Input.SetupAnswer(player, Answer.Objects(s.player(player).hand.take(bottomCount(s, m, player, c.options)))))
            else -> listOfNotNull(Input.SetupAnswer(player, Answer.Option(KEEP)),
                if (canMulligan(s, m, player, c.options)) Input.SetupAnswer(player, Answer.Option(MULLIGAN)) else null)
        }
    }

    /** A hand already down to zero cards can't be mulliganed again (CR 103.5). */
    private fun canMulligan(s: GameState, m: Mulligans, player: PlayerId, options: StartOptions): Boolean =
        counted(m.taken[player] ?: 0, freeFirst(s, options)) < handSize(arcanum.engine.view.Layers.view(s), player, options)

    /** How many cards [player] puts on the bottom in this round (CR 103.5, 103.5c). */
    private fun bottomCount(s: GameState, m: Mulligans, player: PlayerId, options: StartOptions): Int =
        counted(m.taken[player] ?: 0, freeFirst(s, options)).coerceAtMost(s.player(player).hand.size)

    /** Runs the stages from [from] until one waits for a decision or the first turn has begun. */
    fun run(recorder: Recorder, from: SetupStage, options: StartOptions, given: List<Answer>): Progress {
        var stage: SetupStage? = from
        var answers = given
        while (stage != null) {
            val mark = recorder.changes.size
            val act = Act(recorder, Asker(answers, arcanum.engine.casting.askerPrefix(recorder.state, "setup:${key(stage)}")))
            val next = try {
                step(act, stage, options)
            } catch (n: NeedDecision) {
                recorder.rollback(mark)
                return Progress.Waiting(Pending(n.decision, Continuation.Setup(stage, options, answers)))
            }
            stage = next
            answers = emptyList()
        }
        // CR 103.8: the untap step of the first turn has nothing to do; the game goes on to its upkeep
        return Steps.endStep(recorder)
    }

    private fun key(stage: SetupStage): String = when (stage) {
        SetupStage.StartingPlayer -> "starting-player"
        is SetupStage.RevealCompanion -> "companion:${stage.asked.size}"
        is SetupStage.Conspiracies -> "conspiracies:${stage.asked.size}"
        SetupStage.Shuffle -> "shuffle"
        SetupStage.Draw -> "draw"
        is SetupStage.Declare -> stage.mulligans.let { "declare:${it.taken.values.sum()}:${it.kept.size}:${it.taking.size}:${it.companions.size}" }
        is SetupStage.Mulligan -> "mulligan:${stage.mulligans.taken.values.sum()}${stage.player?.let { ":${it.value}" }.orEmpty()}"
        is SetupStage.Bottom -> "bottom:${stage.mulligans.taken.values.sum()}:${stage.done.size}"
        is SetupStage.OpeningHand -> "opening-hand:${stage.done.size}"
        SetupStage.FirstTurn -> "first-turn"
    }

    /** Does [stage] and returns the next one; null once the first turn has begun. */
    private fun step(act: Act, stage: SetupStage, options: StartOptions): SetupStage? = when (stage) {
        SetupStage.StartingPlayer -> startingPlayer(act, options)
        is SetupStage.RevealCompanion -> companion(act, stage.asked, options) ?: if (options.conspiracies) SetupStage.Conspiracies() else SetupStage.Shuffle
        is SetupStage.Conspiracies -> {
            val player = order(act.state).firstOrNull { it !in stage.asked }
            if (player == null) SetupStage.Shuffle
            else {
                arcanum.engine.conspiracy.Conspiracies.putIntoCommand(act, player)
                SetupStage.Conspiracies(stage.asked + player)
            }
        }
        SetupStage.Shuffle -> {
            order(act.state).forEach { Actions.shuffle(act, it) }
            SetupStage.Draw
        }
        SetupStage.Draw -> {
            // Asked of the starting deck, before anything is drawn from it
            val companions = if (options.simultaneousMulligans) companionQuestions(act, options) else emptyMap()
            order(act.state).forEach { Actions.draw(act, null, it, handSize(act, it, options)) }
            SetupStage.Declare(Mulligans(companions = companions))
        }
        is SetupStage.Declare -> declare(act, stage.mulligans, options)
        is SetupStage.Mulligan -> mulligan(act, stage.mulligans, options, stage.player)
        is SetupStage.Bottom -> bottom(act, stage, options)
        is SetupStage.OpeningHand -> openingHand(act, stage)
        SetupStage.FirstTurn -> {
            // CR 103.8, 800.4k: the starting player (or, if they left, the next player) takes the first turn
            val s = act.state
            val first = order(s).first()
            act.record(Changes.step(s, TurnState(1, first, TurnStep.Untap, turnStarted = mapOf(first to 1)),
                listOf(Meaning.TurnBegan, Meaning.StepBegan)))
            null
        }
    }

    /** Players still in the game in turn order, from the starting player (CR 103.1). */
    private fun order(s: GameState): List<PlayerId> = s.playersFrom(s.turn.active)

    // ---- CR 103.1

    private fun startingPlayer(act: Act, options: StartOptions): SetupStage {
        val s = act.state
        val seats = s.players.filterNot { it.lost }.map { it.id }
        var chooser: PlayerId? = null
        val starter = options.startingPlayer ?: run {
            val given = options.chooser?.let { c -> if (s.player(c).lost) arcanum.engine.turn.Priority.nextPlayer(s, c) else c }
            // CR 800.4h: a chooser who left is replaced by the next player in turn order
            val by = given ?: seats[
                (act.random(seats.first(), null, RandomKind.Die(seats.size, 1)) as Answer.DieRolls).results.single() - 1]
            chooser = by
            act.choosePlayer(by, null, seats) ?: by
        }
        act.record(Change.Happened(GameEvent.StartingPlayer(starter, chooser)))
        if (s.turn.active != starter) act.record(Changes.step(s, s.turn.copy(active = starter)))
        return SetupStage.RevealCompanion()
    }

    // ---- CR 103.2b, 702.139a

    private fun companion(act: Act, asked: List<PlayerId>, options: StartOptions): SetupStage? {
        val player = order(act.state).firstOrNull { it !in asked } ?: return null
        val next = SetupStage.RevealCompanion(asked + player)
        val outside = act.state.player(player).outside.filter { Companions.ability(act.state.obj(it)) != null }
        if (outside.isEmpty()) return next
        if (outside.any { id -> Companions.ability(act.state.obj(id))?.let { it.eachCard != null || it.deck != null } == true }) {
            act.show(player, act.state.player(player).library)
        }
        // With simultaneous mulligans one still to be asked is asked in their own opening ([companionQuestions])
        if (options.simultaneousMulligans && player !in options.companions) return next
        val met = Companions.met(act.state, player, outside, options.minimumDeckSize)
        val chosen = (if (player in options.companions) met.firstOrNull { it is ObjectId.Card && it.card == options.companions[player] }
            // I-D18: whether a companion's condition is met is the player's to know; those that fail are named with the question
            else chooseCompanion(act, player, CompanionQuestion(met, outside - met.toSet()))) ?: return next
        reveal(act, player, chosen)
        return next
    }

    private fun chooseCompanion(act: Act, player: PlayerId, q: CompanionQuestion): ObjectId? {
        val all = q.options + q.others
        return act.chooseObjects(player, null, q.options, 0, 1,
            Decision.ChooseObjects.revealCompanion(all.map { act.state.objOrThrow(it).definition.faces.first().name }),
            act.hiddenDecides(player, all) { true }, others = q.others).singleOrNull()
    }

    private fun reveal(act: Act, player: PlayerId, companion: ObjectId) {
        act.show(player, listOf(companion), public = true)
        act.record(Change.ObjectStatusChanged(companion, null, arcanum.engine.state.ObjectStatus.RevealedCompanion))
        act.record(Change.Happened(GameEvent.Revealed(player, listOf(companion))))
    }

    /** With [StartOptions.simultaneousMulligans]: whom to ask about a companion in their own opening, those who chose none beforehand and whom
     * [companion] would ask, while each library is still the whole starting deck. */
    private fun companionQuestions(act: Act, options: StartOptions): Map<PlayerId, CompanionQuestion> = buildMap {
        for (player in order(act.state)) if (player !in options.companions) {
            val outside = act.state.player(player).outside.filter { Companions.ability(act.state.obj(it)) != null }
            if (outside.isEmpty()) continue
            val met = Companions.met(act.state, player, outside, options.minimumDeckSize)
            if (met.isNotEmpty() || act.asksAnyway(player, act.hiddenDecides(player, outside) { true })) put(player, CompanionQuestion(met, outside - met.toSet()))
        }
    }

    // ---- CR 103.6

    /** CR 103.6a: the next player puts any of their opening-hand cards that may begin the game on the battlefield there; CR 103.6b: then
     * reveals any they may reveal from their opening hand. */
    private fun openingHand(act: Act, stage: SetupStage.OpeningHand): SetupStage {
        val s = act.state
        val player = order(s).firstOrNull { it !in stage.done } ?: return SetupStage.FirstTurn
        val cards = s.player(player).hand.filter { id ->
            s.obj(id)?.definition?.faces?.firstOrNull()?.abilities.orEmpty()
                .any { (it as? arcanum.api.Ability.Static)?.mechanics?.contains(arcanum.api.Mechanic.MayBeginOnBattlefield) == true }
        }
        if (cards.isNotEmpty()) {
            val chosen = act.chooseObjects(player, null, cards, 0, cards.size, "Begin the game with any of these on the battlefield (CR 103.6a)")
            if (chosen.isNotEmpty()) Actions.move(act, null, chosen.map { arcanum.engine.action.PlannedMove(it, Zone.Battlefield, controller = player) })
        }
        // mh3 fixes: CR 103.6b: "You may reveal this card from your opening hand. If you do, …": revealed, then its instructions happen
        val reveals = act.state.player(player).hand.mapNotNull { id ->
            act.state.obj(id)?.definition?.faces?.firstOrNull()?.abilities.orEmpty().filterIsInstance<arcanum.api.Ability.Static>()
                .flatMap { static -> static.mechanics.filterIsInstance<arcanum.api.Mechanic.OpeningHandReveal>().map { said(static, it.instructions) } }.firstOrNull()?.let { id to it }
        }
        if (reveals.isNotEmpty()) {
            val chosen = act.chooseObjects(player, null, reveals.map { it.first }, 0, reveals.size, "Reveal any of these from your opening hand (CR 103.6b)")
            if (chosen.isNotEmpty()) act.record(Change.Happened(GameEvent.Revealed(player, chosen)))
            reveals.filter { it.first in chosen }.forEach { (card, instructions) ->
                val cause = arcanum.engine.action.Cause(player, card, key = "opening-hand:$card", says = instructions)
                arcanum.engine.resolution.Steps.run(arcanum.engine.resolution.Scope(act, cause, arcanum.engine.state.Bindings.EMPTY, null), instructions.instructions.steps)
            }
        }
        return stage.copy(done = stage.done + player)
    }

    // ---- CR 103.5

    /** CR 103.5, 103.5a: [player]'s starting hand size: the options' (their own, else everyone's) changed by the effects that
     * modify it ([arcanum.api.Mechanic.StartingHandSize]); not below zero. */
    private fun handSize(act: Act, player: PlayerId, options: StartOptions): Int = handSize(act.view(), player, options)

    private fun handSize(view: arcanum.engine.view.View, player: PlayerId, options: StartOptions): Int {
        val change = view.players[player]?.mechanics.orEmpty().sumOf { (it.mechanic as? arcanum.api.Mechanic.StartingHandSize)?.change ?: 0 }
        return ((options.handSizes[player] ?: options.handSize) + change).coerceAtLeast(0)
    }

    /** CR 103.5b: the cards in [player]'s hand with an action they may take any time they could mulligan, and its instructions. */
    private fun mulliganActions(act: Act, player: PlayerId): List<Pair<ObjectId, arcanum.api.Ability.Spell>> =
        act.state.player(player).hand.flatMap { id ->
            act.view()[id]?.characteristics?.abilities.orEmpty().mapNotNull { (it.ability as? arcanum.api.Ability.Static) }
                .flatMap { static -> static.mechanics.filterIsInstance<arcanum.api.Mechanic.WhenYouCouldMulligan>().map { id to said(static, it.instructions) } }
        }

    /** [instructions] with [static]'s words, which their questions are asked in ([arcanum.engine.action.Cause.says]). */
    private fun said(static: arcanum.api.Ability.Static, instructions: arcanum.api.Instructions) = arcanum.api.Ability.Spell(instructions, text = static.text)

    /** Mulligans that count towards cards put on the bottom and the limit (CR 103.5c: the first is free in multiplayer). */
    private fun counted(taken: Int, free: Boolean): Int = if (free) (taken - 1).coerceAtLeast(0) else taken

    private fun freeFirst(s: GameState, options: StartOptions): Boolean = options.freeFirstMulligan ?: (s.players.size > 2)

    private fun declare(act: Act, m: Mulligans, options: StartOptions): SetupStage {
        val s = act.state
        val own = options.simultaneousMulligans
        val player = (if (own) order(s).firstOrNull { it !in m.kept } else order(s).firstOrNull { it !in m.kept && it !in m.taking })
            // CR 103.6: opening-hand actions, once nobody takes a mulligan any more
            ?: return if (order(s).none { it in m.taking }) SetupStage.OpeningHand() else SetupStage.Mulligan(m)
        // The host variant: their companion first (CR 103.2b)
        m.companions[player]?.let { q ->
            chooseCompanion(act, player, q)?.let { reveal(act, player, it) }
            return SetupStage.Declare(m.copy(companions = m.companions - player))
        }
        // The host variant: the cards [player]'s last mulligan puts on the bottom (CR 103.5), before their next declaration
        if (own && player in m.taking) {
            bottomOf(act, m, player, options)
            return SetupStage.Declare(m.copy(taking = m.taking - player))
        }
        // A hand already down to zero cards can't be mulliganed again (CR 103.5)
        val canMulligan = counted(m.taken[player] ?: 0, freeFirst(s, options)) < handSize(act, player, options)
        // CR 103.5b: actions "any time you could mulligan" of cards in their hand, then they declare
        val uses = mulliganActions(act, player)
        val labels = uses.mapIndexed { i, (id, _) -> "$USE ${i + 1}: ${act.state.obj(id)?.definition?.faces?.firstOrNull()?.name ?: "a card"}" }
        // P7: each "Use" option names a card of a hidden hand: not listed to the other players ([Decision.ChooseOption.naming])
        val choice = if (canMulligan || uses.isNotEmpty()) act.chooseOption(player, null, listOf(KEEP) + (if (canMulligan) listOf(MULLIGAN) else emptyList()) + labels,
            labels.zip(uses.map { it.first }).toMap()) else KEEP
        labels.indexOf(choice).takeIf { it >= 0 }?.let { i ->
            val (card, instructions) = uses[i]
            val cause = arcanum.engine.action.Cause(player, card, key = "mulligan-action:$card", says = instructions)
            arcanum.engine.resolution.Steps.run(arcanum.engine.resolution.Scope(act, cause, arcanum.engine.state.Bindings.EMPTY, null), instructions.instructions.steps)
            return SetupStage.Declare(m)
        }
        require(choice == KEEP || (choice == MULLIGAN && canMulligan)) { "Answer $KEEP or $MULLIGAN" }
        // The host variant: taken at once, [player]'s mulligans being their own
        if (choice == MULLIGAN && own) return SetupStage.Mulligan(m, player)
        if (choice == MULLIGAN) return SetupStage.Declare(m.copy(taking = m.taking + player))
        act.record(Change.Happened(GameEvent.Kept(player, s.player(player).hand.size)))
        return SetupStage.Declare(m.copy(kept = m.kept + player))
    }

    private fun mulligan(act: Act, m: Mulligans, options: StartOptions, only: PlayerId?): SetupStage {
        val s = act.state
        val players = if (only != null) listOf(only) else order(s).filter { it in m.taking }
        val taken = m.taken + players.associateWith { (m.taken[it] ?: 0) + 1 }
        // All at the same time (CR 103.5): hands shuffled back and new hands drawn, committed before anyone chooses
        players.forEach { p ->
            act.record(Change.Happened(GameEvent.Mulliganed(p, taken.getValue(p))))
            val hand = s.player(p).hand
            if (hand.isNotEmpty()) act.record(Changes.move(s, hand, Zone.Library, meanings = listOf(Meaning.PutIntoLibrary)))
            Actions.shuffle(act, p)
            Actions.draw(act, null, p, handSize(act, p, options))
        }
        // The host variant: [only] owes the cards it puts on the bottom (none: they declare again at once)
        if (only != null) {
            val after = m.copy(taken = taken)
            val owes = bottomCount(act.state, after, only, options) > 0
            return SetupStage.Declare(after.copy(taking = if (owes) m.taking + only else m.taking))
        }
        return SetupStage.Bottom(m.copy(taken = taken))
    }

    private fun bottom(act: Act, stage: SetupStage.Bottom, options: StartOptions): SetupStage {
        val s = act.state
        val m = stage.mulligans
        val p = order(s).firstOrNull { it in m.taking && it !in stage.done }
            ?: return SetupStage.Declare(m.copy(taking = emptyList()))
        bottomOf(act, m, p, options)
        return stage.copy(done = stage.done + p)
    }

    /** CR 103.5: [p] puts as many cards from their hand on the bottom of their library as their mulligans count, in the order
     * they choose. */
    private fun bottomOf(act: Act, m: Mulligans, p: PlayerId, options: StartOptions) {
        val s = act.state
        val hand = s.player(p).hand
        val n = bottomCount(s, m, p, options)
        val chosen = act.chooseObjects(p, null, hand, n, n, "Put $n ${if (n == 1) "card" else "cards"} on the bottom of your library (CR 103.5)")
        if (chosen.isNotEmpty()) {
            act.record(Changes.move(s, chosen, Zone.Library, Changes.Position.Bottom, meanings = listOf(Meaning.PutIntoLibrary)))
        }
    }
}
