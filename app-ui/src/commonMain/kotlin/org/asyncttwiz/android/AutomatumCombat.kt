package org.asyncttwiz.android

import org.asyncttwiz.protocol.Faults
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.asyncttwiz.automatum.AttackChoice
import org.asyncttwiz.automatum.AutomatumLog
import org.asyncttwiz.automatum.CombatFlow
import org.asyncttwiz.automatum.CombatRefused
import org.asyncttwiz.automatum.CombatShown
import org.asyncttwiz.automatum.DamageDivision
import org.asyncttwiz.automatum.Divisions
import org.asyncttwiz.automatum.EngineRun
import org.asyncttwiz.automatum.LaneAttack
import org.asyncttwiz.automatum.LaneBlock
import org.asyncttwiz.automatum.PreAnswer
import org.asyncttwiz.automatum.PreAnswers
import org.asyncttwiz.automatum.PreShare
import org.asyncttwiz.automatum.StepFlow
import org.asyncttwiz.protocol.*

/**
 * Combat through Automatum on today's lanes (integration spec §3 I3; the interim before the combat area redesign, I-D32):
 *
 * - while the engine waits for attackers or blockers the lanes are a draft of the declaration: cards join it by dragging
 *   (CMB-028) or Declare (CMB-017), checked against what the engine allows ([draftRefusal], I-D36);
 * - Attack / No attack, Block / No blocks and Deal damage are the step arrow's pass (TRN-057): with a declaration
 *   awaited it declares what the lanes hold, else the priority holder passes and the engine deals the combat damage,
 *   asking for a division only where there is a choice (the shared flow's panel, I-D29);
 * - what the table shows ([shown]): the damage preview, "+N" on a blocker blocking several attackers, and divisions
 *   still to come, which their player may give early ([giveEarly], a pre-event, I-D33).
 */
class CombatController(
    private val current: () -> TableBoard?,
    private val submit: (PlayAction) -> Boolean,
    /** Where the engine's reasons for refused drafts are worked out (SYS-025): off the main thread in the app. */
    private val work: AutomatumWork = AutomatumWork.Inline,
    /** The engine's reason for a refusal, worked out after it: it takes the place of the words said meanwhile (TBL-212). */
    private val explain: (said: String, why: String) -> Unit = { _, _ -> },
    /** The board shown now (also while the viewer can't act), which the viewer's selection belongs to. */
    private val board: () -> TableBoard? = current,
    /** The game played (its device in the browser's engine worker: combat's engine work is asked of it). */
    private val game: () -> EngineGame? = { null },
    /** STK-034: sends an early answer, which goes out while the game waits for the other player ([submit] doesn't then). */
    private val submitEarly: (PlayAction) -> Boolean = submit,
    /** TBL-212: the engine's reason with the players it names called by name ([combatWords]). */
    private val named: (String) -> String = { it },
) {
    /** The board whose combat [view] shows. State, so what read [ready] before its combat was worked out (the quick actions,
     * the band's lanes) is drawn again once it is ([show]), not only when something else happens to recompose it (web frame
     * rate, 2026-11-15: a pan, a picture loading or an animation's frame did, and no longer does). */
    private var shownBoard: BoardState? by mutableStateOf(null, referentialEqualityPolicy())
    /** What the table shows of combat on the board last worked out ([show]). */
    var view by mutableStateOf(CombatShown.NONE); private set

    /** [value] is what the table shows of combat on [play]'s board. */
    fun show(play: TableBoard, value: CombatShown) {
        loads++
        shownBoard = play.board; view = value
        noteDivisions(play, value)
    }

    /** Bumped by each board's combat shown or asked for: an older answer isn't shown. */
    private var loads = 0

    /** What the table shows of combat on [play]'s board, asked of the device in the browser's engine
     * worker ([AutomatumBoards.askCombat]) and shown once it answers, unless another board's was shown or asked meanwhile. */
    fun load(play: TableBoard) {
        val run = ++loads
        AutomatumBoards.askCombat(play) { value -> if (run == loads) show(play, value) }
    }

    // ---- The viewer's own state of the combat area (I-D32): nothing of it is shared

    /** CMB-032, CMB-034: the combatant the viewer selected, by its real card's id; null when none. It belongs to the
     * combat step it was made in (combat review #7): once that declaration or step is over, by whoever's action, it is
     * gone. */
    val selected: String? get() = selection?.takeIf { it.second == step(board()) }?.first
    private var selection by mutableStateOf<Pair<String, String>?>(null)
    private fun step(play: TableBoard?): String = play?.board?.let { b -> "${b.turn.number}/${b.turn.phase}/${b.turn.step}/${b.combat?.id}" }.orEmpty()
    /** CMB-028: the attack target the viewer's taps stage to, with the turn it was chosen in (null target: the defending
     * player). */
    private var lane by mutableStateOf<Pair<String, String?>?>(null)
    /** CMB-029: the eye hid the preview's numbers. */
    var numbersHidden by mutableStateOf(false); private set

    // ---- CMB-098: the costs panel of the viewer's own declaration (personal UI, nothing of it is shared)

    /** The combat step ([step]) the costs panel was opened in, null while it is closed. */
    private var costs by mutableStateOf<String?>(null)

    /** CMB-098: whether the costs panel is open on [play]'s board: opened in this declaration step, which still awaits the
     * declaration (nobody holds priority, CMB-047, and no choice is open). */
    fun costPanelOpen(play: TableBoard): Boolean = costs != null && costs == step(play) && declarationAwaited(play)

    private fun declarationAwaited(play: TableBoard): Boolean = play.board.priority?.holder == null && !play.flowOpen &&
        TurnPosition.of(play.board.turn).let { it == TurnPosition.DECLARE_ATTACKERS || it == TurnPosition.DECLARE_BLOCKERS }

    /** CMB-098: the main button's declaration asks the costs panel first: it opens on [play]'s board. */
    fun openCosts(play: TableBoard) {
        val (attacks, blocks) = CombatFlow.lanes(play.board.combat)
        AutomatumLog.flow(play.gameId, "combat", "costs panel", "opened (turn ${play.board.turn.number}, ${play.board.turn.step}): " +
            if (TurnPosition.of(play.board.turn) == TurnPosition.DECLARE_ATTACKERS) "attackers ${attacks.map { it.cardId }}, " +
                "optional costs chosen ${CombatFlow.attackChoices(play.board).values.filter { it.paying.isNotEmpty() }.associate { it.cardId to it.paying }}"
            else "blocks ${blocks.map { "${it.blockerId}→${it.attackerId}" }}")
        costs = step(play)
        selection = null; picking = null
    }

    /** CMB-098: the costs panel closes ([why]: Back, the declaration made, the step over). */
    fun closeCosts(play: TableBoard?, why: String) {
        if (costs == null) return
        AutomatumLog.flow(play?.gameId ?: "?", "combat", "costs panel", "closed: $why")
        costs = null
    }

    /** CMB-098: closes a costs panel left open from a declaration [play]'s board no longer awaits (it was made, the step or turn
     * went on, an undo took the game back). */
    fun noteBoard(play: TableBoard) {
        if (costs != null && !costPanelOpen(play)) closeCosts(play, "the declaration it was opened for is no longer awaited " +
            "(turn ${play.board.turn.number}, ${play.board.turn.step}, priority ${play.board.priority?.holder?.take(8)})")
    }

    fun select(card: String?) { selection = card?.let { it to step(board()) } }
    fun clearSelection() { selection = null; picking = null }
    /** CMB-036, CMB-038: the viewer stops picking for a staged attacker (its selection stays). */
    fun stopPicking() { picking = null }
    fun toggleNumbers() { numbersHidden = !numbersHidden }

    // ---- The attacker's choices with their staged attackers (CMB-036–CMB-038): shared as an early answer of its own
    // ([PreAnswer.AttackChoices]); only which attacker the viewer is enlisting for or forming a band with is theirs

    /** What the viewer's taps pick for a staged attacker now: creatures to enlist ([Picking.Enlist], CMB-036) or the
     * members of its band ([Picking.Band], CMB-038); null otherwise. It belongs to the step it began in. */
    sealed interface Picking {
        val attacker: String
        data class Enlist(override val attacker: String) : Picking
        data class Band(override val attacker: String) : Picking
    }
    val picked: Picking? get() = picking?.takeIf { it.second == step(board()) }?.first
    private var picking by mutableStateOf<Pair<Picking, String>?>(null)

    /** CMB-036: begins (or ends) picking the creatures [attacker] enlists. */
    fun pickEnlisted(attacker: String) {
        picking = if (picked == Picking.Enlist(attacker)) null else Picking.Enlist(attacker) to step(board())
    }

    /** CMB-038: begins (or ends) forming [attacker]'s band; it joins a band of its own at once. */
    fun pickBand(attacker: String): Boolean {
        val play = current() ?: return false
        if (picked == Picking.Band(attacker)) { picking = null; return true }
        picking = Picking.Band(attacker) to step(board())
        val choices = CombatFlow.attackChoices(play.board)
        if (choices[attacker]?.band != null) return true
        val band = (choices.values.mapNotNull { it.band }.maxOrNull() ?: 0) + 1
        return changeChoice(play, attacker) { it.copy(band = band) }
    }

    /** CMB-037, CMB-098: [attacker] pays the optional cost to attack [key] (exert), or no longer does: a tap on its card in
     * the costs panel. */
    fun toggleOptional(attacker: String, key: String): Boolean = current()?.let { play ->
        changeChoice(play, attacker) { c -> c.copy(paying = if (key in c.paying) c.paying - key else c.paying + key) } } ?: false

    /** CMB-036: [attacker] enlists [creature] (as many as it has enlist abilities, [limit]: the first goes when full), or
     * no longer does when it already enlists it. */
    fun toggleEnlisted(play: TableBoard, attacker: String, creature: String, limit: Int): Boolean {
        val sent = changeChoice(play, attacker) { c ->
            if (creature in c.enlisted) c.copy(enlisted = c.enlisted - creature)
            else c.copy(enlisted = (c.enlisted + creature).takeLast(limit.coerceAtLeast(1)))
        }
        if (sent && CombatFlow.attackChoices(current()?.board ?: play.board)[attacker]?.enlisted.orEmpty().size >= limit) picking = null
        return sent
    }

    /** CMB-036: [attacker] enlists nothing. */
    fun clearEnlisted(attacker: String): Boolean = current()?.let { play -> changeChoice(play, attacker) { it.copy(enlisted = emptyList()) } } ?: false

    /** CMB-038: the staged [member] joins the band of the attacker being formed into one, or leaves it. */
    fun toggleBandMember(play: TableBoard, member: String): Boolean {
        val leader = (picked as? Picking.Band)?.attacker ?: return false
        val band = CombatFlow.attackChoices(play.board)[leader]?.band ?: return false
        return changeChoice(play, member) { c -> c.copy(band = if (c.band == band) null else band) }
    }

    /** The event that sets [card]'s choice to [change] of it on [play]'s board (the record withdrawn once nothing is
     * chosen), or null when nothing changes. */
    fun choiceAction(play: TableBoard, card: String, change: (AttackChoice) -> AttackChoice): PlayAction? {
        val given = CombatFlow.attackChoices(play.board)
        val before = given[card] ?: AttackChoice(card)
        val after = change(before)
        if (after == before) return null
        val rest = given.values.filter { it.cardId != card } + listOfNotNull(after.takeUnless { it.empty })
        // A band of one is no band (CMB-038): its last member leaves it too
        val bands = rest.mapNotNull { it.band }.groupingBy { it }.eachCount()
        val choices = rest.map { if (it.band != null && bands[it.band] == 1 && it.cardId != (picked as? Picking.Band)?.attacker) it.copy(band = null) else it }
            .filterNot { it.empty }
        if (choices.isEmpty()) return PreAnswers.withdraw(play.board, PreAnswer.ATTACK_CHOICES)
        return PreAnswers.set(play.board, PreAnswer.AttackChoices(play.board.turn.accountId, play.board.turn.number.toIntOrNull(), choices))
    }

    private fun changeChoice(play: TableBoard, card: String, change: (AttackChoice) -> AttackChoice): Boolean {
        val action = choiceAction(play, card, change) ?: return false
        AutomatumLog.preEvent(play.gameId, "attack choice", card)
        return submit(action)
    }

    /** CMB-028: the active target lane on [play]'s board: chosen this turn and still a target, else the defending player. */
    fun activeTarget(play: TableBoard): String? {
        val chosen = lane?.takeIf { it.first == play.board.turn.number }?.second ?: return null
        return chosen.takeIf { id -> play.board.cards.any { it.id == id } &&
            id in CombatStackPresentation.attackTargets(play.board, play.definitions, play.board.turn.accountId) }
    }
    fun chooseTarget(play: TableBoard, target: String?) { lane = play.board.turn.number to target }

    /** CMB-028 (owner, 2026-11-05): while [viewer] declares attackers on [play]'s board, their creatures that may attack
     * something (staged ones too), once worked out; empty otherwise. */
    fun attackable(play: TableBoard, viewer: String): Set<String> {
        val choices = readyOrLast(play)?.choices ?: return emptySet()
        if (!play.declares(choices, viewer) || !choices.attackers) return emptySet()
        return choices.attacks.filterValues { it.isNotEmpty() }.keys
    }

    /** CMB-095 (owner playtest 2026-11-21): what [viewer] declares now on [play]'s board, once worked out: attackers or blockers
     * (their own declaration, never blocks placed to assume); null otherwise. */
    fun declaring(play: TableBoard, viewer: String): CombatDeclaring? {
        val choices = readyOrLast(play)?.choices ?: return null
        if (!play.declares(choices, viewer)) return null
        return if (choices.attackers) CombatDeclaring.Attackers else CombatDeclaring.Blockers
    }

    /** CMB-034, CMB-040 (owner, 2026-11-08): while [viewer] declares blockers on [play]'s board, or places the defender's to
     * assume them ([assuming]), the creatures that may block something (placed ones too), once worked out; empty otherwise. */
    fun blockable(play: TableBoard, viewer: String, assuming: Boolean): Set<String> {
        val choices = readyOrLast(play)?.choices ?: return emptySet()
        if (choices.declaring == null || choices.attackers || (!play.declares(choices, viewer) && !assuming)) return emptySet()
        return choices.blocks.filterValues { it.isNotEmpty() }.keys
    }

    /** CMB-033: the divisions with a choice asked in a damage step, as first seen (turn, first-strike step) → sources,
     * so the dialog can say "2 of 3" after the first ones were answered. */
    private var stepDivisions: Pair<Pair<String, Boolean>, List<String>>? = null

    private fun noteDivisions(play: TableBoard, value: CombatShown) {
        val asked = value.preview?.divisions.orEmpty().map { it.first }
        for (step in listOf(true, false)) {
            val sources = asked.filter { it.firstStrike == step }.map { it.source }.distinct()
            if (sources.isEmpty()) continue
            val key = play.board.turn.number to step
            val known = stepDivisions?.takeIf { it.first == key }?.second.orEmpty()
            // A list from before any answer holds every one; a later look holds only those still to come
            if (known.isEmpty() || !known.containsAll(sources)) stepDivisions = key to (known.filterNot { it in sources } + sources).distinct()
            break
        }
    }

    /** CMB-033: "n of m" for the open [division] on [play]'s board, or null when it is the only one of its step. */
    fun divisionCount(play: TableBoard, division: DamageDivision): Pair<Int, Int>? {
        val known = stepDivisions?.takeIf { it.first == (play.board.turn.number to division.firstStrike) }?.second.orEmpty()
        val index = known.indexOf(division.source)
        val coming = view.early.map { it.source }.distinct()
        val (n, m) = if (index >= 0) index + 1 to maxOf(known.size, index + 1 + coming.size) else 1 to 1 + coming.size
        return (n to m).takeIf { m > 1 }
    }

    /**
     * What may be declared on [play]'s board, never worked out on the main thread in the app (#12, finalreview-combat #5,
     * SYS-025): the board's own when worked out, else the last shown board's while it awaits the same declaration
     * (drafting only moves cards in the lanes, which the engine doesn't read while a declaration is awaited); else
     * [WORKING] until [AutomatumCombatHost] has worked it out ([working] tells it). Worked out now only with
     * [AutomatumWork.Inline] (tests).
     */
    fun choices(play: TableBoard): CombatShown {
        ready(play)?.let { return it }
        val last = shownBoard
        if (last != null && sameDeclaration(last, play.board)) return view
        // A board whose combat the worker's device works out waits for its answer
        if (AutomatumBoards.remoteCombat(play)) return WORKING
        return if (work === AutomatumWork.Inline) shown(play) else WORKING
    }

    /** Whether [shown] is [WORKING]: what combat allows on the board isn't worked out yet. */
    fun working(shown: CombatShown): Boolean = shown === WORKING

    /** Whether [a] and [b] differ only in what a draft of a declaration changes (the lanes, what is only shown). */
    private fun sameDeclaration(a: BoardState, b: BoardState): Boolean =
        a.turn == b.turn && a.priority == b.priority &&
            // CMB-036: the attacker's choices are an early answer beside the board, which what may be declared doesn't read
            a.engineRecords.filter { it.kind != EngineRecordKind.PreAnswer } == b.engineRecords.filter { it.kind != EngineRecordKind.PreAnswer } &&
            a.cards.size == b.cards.size && a.cards.zip(b.cards).all { (x, y) -> x.id == y.id && x.containerId == y.containerId &&
                x.tapped == y.tapped && x.zoneChanges == y.zoneChanges }

    /** What the table shows of combat on [play]'s board: worked out already, or now (blocking). */
    fun shown(play: TableBoard): CombatShown =
        if (shownBoard === play.board) view else AutomatumBoards.combat(play)

    /** What is shown of combat on [play]'s board when already worked out (never blocks); null until then. */
    fun ready(play: TableBoard): CombatShown? = if (shownBoard === play.board) view else AutomatumBoards.cachedCombat(play)

    /** [ready], else the last shown board's while it awaits the same declaration (the combat area keeps its chips while a
     * draft change is worked out, CMB-036–CMB-038); null when neither. */
    fun readyOrLast(play: TableBoard): CombatShown? = ready(play) ?: shownBoard?.takeIf { sameDeclaration(it, play.board) }?.let { view }

    /** The early answer (I-D33, STK-034) to [division]: [shares] by target, given while the other player divides. One ordinary event,
     * undoable. */
    fun giveEarly(division: DamageDivision, shares: Map<MtgRef, Int>): Boolean {
        val play = board() ?: return false
        val card = play.board.cards.singleOrNull { it.id == division.source } ?: return false
        // Keyed to that division: this turn's, in its damage step (#3, CR 510.4)
        val answer = PreAnswer.Division(division.player, MtgRef.Card(card.id, card.zoneChanges),
            shares.map { (target, amount) -> PreShare(target, amount) }, play.board.turn.number.toIntOrNull(), division.firstStrike)
        AutomatumLog.preEvent(play.gameId, "given", answer.toString())
        return submitEarly(PreAnswers.set(play.board, answer)).also { if (!it) AppLog.warn("combat", "Early division of ${card.id} not taken") }
    }

    /** Withdraws the early answer to [division]. */
    fun withdrawEarly(division: DamageDivision): Boolean {
        val play = board() ?: return false
        val card = play.board.cards.singleOrNull { it.id == division.source } ?: return false
        AutomatumLog.preEvent(play.gameId, "withdrawn", "division of ${card.id}")
        return submitEarly(PreAnswers.withdraw(play.board, PreAnswer.divisionKey(MtgRef.Card(card.id, card.zoneChanges), division.firstStrike))
            ?: return false).also { if (!it) AppLog.warn("combat", "Early division of ${card.id} not withdrawn") }
    }

    /** STK-034: the division [viewer] may give early on [play]'s board while [divider] divides ([earlyDivision]), once worked out. */
    fun earlyFor(play: TableBoard, viewer: String, divider: String?, newest: Boolean): DamageDivision? =
        earlyDivision(viewer, divider, newest, ready(play)?.early.orEmpty()) { early(play, it) != null }

    /** The early answer given on [play]'s board for [division], if any. */
    fun early(play: TableBoard, division: DamageDivision): PreAnswer.Division? {
        val card = play.board.cards.singleOrNull { it.id == division.source } ?: return null
        return PreAnswers.find(play.board, PreAnswer.divisionKey(MtgRef.Card(card.id, card.zoneChanges), division.firstStrike)) as? PreAnswer.Division
    }

    /**
     * Why [sources] (Battlefield cards, or the cards of combat copies) can't join the draft in the lanes as [role] in
     * [pairId] (or a new pair attacking [attackTarget]) now (I-D36: a drag into the combat area means declaring an
     * attacker or a blocker); null when they can. Only what the engine allows: attackers while they are awaited, of the
     * creatures that may attack that target; blockers while they are awaited, in the pair of attackers they may block.
     */
    fun draftRefusal(play: TableBoard, sources: List<String>, role: CombatRole, pairId: String?, attackTarget: String?): String? {
        // CMB-098: the staging changes only back at it, never under the open costs panel
        if (costPanelOpen(play)) return COSTS_OPEN
        val shown = choices(play)
        if (working(shown)) return WORKING_OUT
        val choices = shown.choices
        val pair = pairId?.let { id -> play.board.combat?.pairs?.singleOrNull { it.id == id } }
        choices.declaring ?: return if (AutomatumBoards.throughEngine(play.board)) DECLARED else NOT_DECLARING
        fun name(id: String) = combatName(play, id)
        if (choices.attackers) {
            if (role != CombatRole.ATTACKER) return "Blockers are declared in the Declare blockers step."
            val target = pair?.attackTarget ?: attackTarget
            for (source in sources) {
                if (target in choices.attacks[source].orEmpty()) continue
                val whom = if (target != null) name(target)
                    else play.board.players.firstOrNull { it.accountId != choices.side }?.let { CombatFlow.playerMark(it.accountId) } ?: "the other player"
                return refused(play, named("${name(source)} can't attack $whom now."), attacks = listOf(LaneAttack(source, target)))
            }
            return null
        }
        if (role != CombatRole.BLOCKER) return DECLARED_ATTACKERS
        val attackers = pair?.attackers?.map { it.sourceId }.orEmpty()
        if (attackers.isEmpty()) return "Put a blocker into the pair of the attacker it blocks."
        for (source in sources) {
            if (attackers.all { it in choices.blocks[source].orEmpty() }) continue
            return refused(play, "${name(source)} can't block ${attackers.joinToString(" and ") { name(it) }}.",
                blocks = attackers.map { LaneBlock(source, it) })
        }
        return null
    }

    /** CMB-034, TBL-212: why [creature], picked to place its blocks on [play], can't block any attacker: the engine's reason when there is one
     * attacker or it is tapped; with several attackers each may have its own, told as it is dragged there. */
    fun noBlockRefusal(play: TableBoard, creature: String): String {
        val said = "${combatName(play, creature)} can't block now."
        val attackers = play.board.combat?.pairs.orEmpty().flatMap { it.attackers }.map { it.sourceId }.distinct()
        val tapped = play.board.cards.any { it.id == creature && it.tapped }
        if (attackers.isEmpty() || attackers.size > 1 && !tapped) return said
        return refused(play, said, blocks = listOf(LaneBlock(creature, attackers.first())))
    }

    /**
     * A refusal with the engine's reason for refusing [attacks] (or [blocks]) when it gives one, else [fallback]. The reason
     * is worked out on [work] (#12, SYS-025; in the browser's engine worker when the game's device is
     * there): meanwhile [fallback] is shown, replaced by the reason once it is ready unless another message replaced it.
     */
    private fun refused(play: TableBoard, fallback: String, attacks: List<LaneAttack>? = null, blocks: List<LaneBlock>? = null): String {
        val remote = game()?.takeIf { it.inWorker && play.values?.workerBoard == true }
        if (remote != null) {
            remote.combatRefusal(play, attacks, blocks) { why -> if (why != null) explain(fallback, named(why)) }
            return fallback
        }
        if (work === AutomatumWork.Inline) return reason(play, attacks, blocks)?.let(named) ?: fallback
        work.run({ reason(play, attacks, blocks) }) { why -> if (why != null) explain(fallback, named(why)) }
        return fallback
    }

    /** The engine's reason for refusing [attacks] (or [blocks]) on [play] (blocking: one engine call); null when it gives none. */
    private fun reason(play: TableBoard, attacks: List<LaneAttack>?, blocks: List<LaneBlock>?): String? = try {
        // On the game's own engine state
        val engine = play.engine ?: return null
        val call = EngineRun.of(engine.state, play.board, play.gameId) { error("No randomness") }
        attacks?.let { CombatFlow.attackRefusal(call, it) } ?: blocks?.let { CombatFlow.blockRefusal(call, it) }
    } catch (problem: Exception) { null }

    companion object {
        const val NOT_DECLARING = "Creatures join combat as attackers in the Declare attackers step, as blockers in the Declare blockers step."
        const val DECLARED = "Attackers and blockers are already declared."
        const val DECLARED_ATTACKERS = "Attackers are already declared."
        const val WORKING_OUT = "Automatum is still working out this combat: try again in a moment."
        /** CMB-098: why the staging can't change while the costs panel is open. */
        const val COSTS_OPEN = "Go Back to staging to change it."
        /** What [choices] gives while the board's combat isn't worked out yet (an identity, never equal to a result). */
        private val WORKING = CombatShown(CombatShown.NONE.choices)
    }
}

/** Works out what combat allows and would do on the shown board, off the main thread (SYS-025), for the quick actions,
 * the drags, the damage preview and early divisions ([CombatController.show]). */
@Composable
fun AutomatumCombatHost(toolkit: TableToolkitController, play: TableBoard) {
    LaunchedEffect(IdentityKey(play.board)) {
        // CMB-098: a costs panel whose declaration is no longer awaited closes
        toolkit.combat.noteBoard(play)
        // In the browser asked of the engine worker beside the game's device, shown when it answers
        if (AutomatumBoards.remoteCombat(play) && AutomatumBoards.cachedCombat(play) == null) { toolkit.combat.load(play); return@LaunchedEffect }
        val shown = AutomatumBoards.cachedCombat(play)
            ?: toolkit.boardWork(AutomatumBoards.boardWorker) { AutomatumBoards.combat(play) }
        toolkit.combat.show(play, shown)
    }
}

/**
 * The quick actions of combat with Automatum on (CMB-028, CMB-029, CMB-034), or null when the manual ones
 * stay (Automatum off, outside these steps, or a board Automatum can't take over). Empty until what the engine allows
 * is worked out.
 */
/** CMB-048: the defending player's name (the player whose turn it isn't) for "Rest → <name>", from the game's players,
 * so it is there before any lane is drawn; null when the board names no such player. */
fun defendingPlayerName(game: GameSummary, play: TableBoard): String? {
    val defender = play.board.players.firstOrNull { it.accountId != play.board.turn.accountId }?.accountId ?: return null
    return when (defender) {
        game.inviter.accountId -> game.inviter.username
        game.recipient.accountId -> game.recipient.username
        else -> null
    }
}

/** CMB-028: [this] context with the viewer's active attack target lane and its name ([playerName]: the defending
 * player's). */
fun QuickContext.withCombatTarget(combat: CombatController, play: TableBoard, playerName: String?): QuickContext {
    if (play.board.combat == null && TurnPosition.of(play.board.turn) != TurnPosition.DECLARE_ATTACKERS) return this
    val target = combat.activeTarget(play)
    return copy(combatTarget = target, combatTargetName = if (target == null) playerName ?: "the player" else CastController.cardName(play, target))
}

fun automatumCombatQuickActions(play: TableBoard, context: QuickContext, scope: TableActionScope): List<QuickAction>? {
    val position = TurnPosition.of(play.board.turn)
    if (position !in setOf(TurnPosition.DECLARE_ATTACKERS, TurnPosition.DECLARE_BLOCKERS, TurnPosition.FIRST_STRIKE_DAMAGE, TurnPosition.COMBAT_DAMAGE)) return null
    // CMB-040 (owner, 2026-11-05): while the attacker waits for the defender's blocks they place assumed ones on the lanes,
    // with Clear as the defender has (CMB-034)
    context.assumedBlockers?.let { placed ->
        return listOf(QuickAction("Clear", "", TableActionIntent.Combat(scope, CombatTool.ASSUME_CLEAR, context.combatAreaId),
            enabled = placed > 0, refused = if (placed > 0) null else "Nothing blocks yet."))
    }
    val shown = context.automatumCombat ?: return emptyList()
    // A combat declared by hand (not through Automatum) keeps its manual quick actions (Close + next, CMB-022)
    if (position == TurnPosition.COMBAT_DAMAGE && !AutomatumBoards.throughEngine(play.board) && shown.passing == null) return null
    val viewer = context.viewer
    val area = context.combatAreaId
    val choices = shown.choices
    val pairs = play.board.combat?.pairs.orEmpty()
    fun greyed(name: String, tool: CombatTool, reason: String?, ids: List<String> = emptyList()) =
        QuickAction(name, "", TableActionIntent.Combat(scope, tool, area, ids), enabled = reason == null, refused = reason)
    // UI review round 2 #1 (decided for the owner): the step arrow alone declares and passes ("Attack (N)" / "No attack",
    // "Block (N)" / "No blocks", "Next"); combat's quick actions are only the staging helpers
    return buildList {
        when {
            // CMB-028: the attacker's staging
            choices.declaring != null && choices.attackers -> if (play.declares(choices, viewer)) {
                val staged = pairs.flatMap { it.attackers }.map { it.sourceId }
                val target = context.combatTarget
                val name = context.combatTargetName.ifEmpty { "target" }
                val rest = choices.attacks.filter { (card, targets) -> target in targets && card !in staged }.keys.toList()
                // CMB-098: greyed while the costs panel is open
                val costs = CombatController.COSTS_OPEN.takeIf { context.costsOpen }
                add(greyed("Rest → $name", CombatTool.AUTOMATUM_STAGE,
                    costs ?: if (rest.isEmpty()) "No other creature can attack $name now." else null, rest))
                add(greyed("Clear", CombatTool.AUTOMATUM_CLEAR, costs ?: if (staged.isEmpty()) "Nothing is staged." else null))
            }
            // CMB-034: the defender's blocks
            choices.declaring != null -> if (play.declares(choices, viewer)) {
                val blocks = CombatStackRules.blocks(play.board.combat)
                add(greyed("Clear", CombatTool.AUTOMATUM_CLEAR, CombatController.COSTS_OPEN.takeIf { context.costsOpen }
                    ?: if (blocks.isEmpty()) "Nothing blocks yet." else null))
            }
        }
    }
}

/** TBL-212: the refusal [text] of a declaration on [play] with the players it names ([CombatFlow.playersNamed]) as [viewer] reads them: "you",
 * the other player [other]. */
fun combatWords(text: String, play: TableBoard, viewer: String?, other: String?): String =
    CombatFlow.playersNamed(text, play.board.players.map { it.accountId }) {
        if (it == viewer) "you" else if (other == null || other == "The other player") "the other player" else other
    }

/** A card in combat as everyone may see it named in combat's messages (I-D27, combat review #6): a face-down card stays
 * hidden. */
fun combatName(play: TableBoard, cardId: String): String =
    if (play.board.cards.singleOrNull { it.id == cardId }?.isFaceDown == true) "A face-down creature" else CastController.cardName(play, cardId)

/** A card or player as the viewer may see it named (I-D27: a face-down card stays hidden). */
fun refName(play: TableBoard, names: Map<String, String>, ref: MtgRef): String = when (ref) {
    is MtgRef.Player -> names[ref.accountId] ?: Faults.placeholder("AutomatumCombat", "player to name without a name", "A player", mapOf("player" to ref.accountId))
    is MtgRef.Card -> play.board.cards.singleOrNull { it.id == ref.cardId }?.let { card ->
        if (card.isFaceDown) "A face-down creature" else CastController.cardName(play, card.id) }
        ?: Faults.placeholder("AutomatumCombat", "card to name not on the board", "A card", mapOf("card" to ref.cardId))
    // Combat's messages name creatures, players and planeswalkers, never a Stack entry
    is MtgRef.StackItem -> Faults.placeholder("AutomatumCombat", "Stack entry named in combat", "An ability", mapOf("entry" to ref.id))
}
