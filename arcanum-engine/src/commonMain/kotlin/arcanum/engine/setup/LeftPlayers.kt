package arcanum.engine.setup

import arcanum.engine.decision.Decision
import arcanum.engine.decision.DecisionId
import arcanum.engine.casting.Plan
import arcanum.engine.casting.Snapshot
import arcanum.engine.resolution.Resolution
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem

/**
 * Decisions of a player who left the game (CR 800.4f–h), as a flow asks them ([arcanum.engine.action.Act.ask]):
 * - a cost they would pay or choose whether to pay ([Decision.May] with a cost) isn't paid (800.4f); a payment they were making
 *   ([Decision.ManaPayment]) is never handed to another player (an assisting player's part becomes 0, the caster paying the rest);
 * - another choice an object asks of them is made by a player the object's controller chooses: another opponent of the
 *   controller when the one who left was one, if there is one, else any other player in the game (800.4g);
 * - a choice the rules ask of them (no source, or its controller left too) is made by the next player in turn order (800.4h).
 * Random results and named cards stay the host's.
 */
internal object LeftPlayers {
    sealed interface Redirect {
        /** CR 800.4f: the cost isn't paid. */
        data object NotPaid : Redirect
        /** CR 800.4h: [player] makes the choice. */
        data class To(val player: PlayerId) : Redirect
        /** CR 800.4g: [chooser] chooses among [options] who makes it. */
        data class ChosenBy(val chooser: PlayerId, val options: List<PlayerId>) : Redirect
    }

    /** How [d] is decided when its player has left the game; null when they haven't (or the host answers it). [resolving]: the Stack item
     * whose instructions ask it, if any. */
    fun redirect(s: GameState, d: Decision, resolving: StackItem? = null): Redirect? {
        if (!s.player(d.player).lost) return null
        if (d is Decision.Random || d is Decision.NamedCard) return null
        // CR 800.4f: nor a payment they were making: it is never handed to another player (paid with the left player's objects)
        if (d is Decision.May && d.cost != null || d is Decision.ManaPayment) return Redirect.NotPaid
        val left = d.player
        // reaudit cr 16: the resolving spell's or ability's controller, though its source may have left its zone or changed control since;
        // another object's (a replacement effect's) is its controller now, or as it last existed (CR 608.2h)
        val controller = d.source?.let { id ->
            // cr 42, CR 112.2: a spell's is who controls it now, though another player cast it
            if (resolving != null && (id == resolving.id || id == Resolution.selfOf(resolving))) Resolution.controllerOf(Snapshot(s).board, resolving)
            else Snapshot(s).board.controller(id)
        }?.takeIf { !s.player(it).lost }
            ?: return Redirect.To(arcanum.engine.turn.Priority.nextPlayer(s, left))
        val inGame = s.players.filter { !it.lost }.map { it.id }
        val opponents = s.opponents(controller)
        val options = if (left != controller) inGame.filter { it in opponents }.ifEmpty { inGame } else inGame
        return if (options.size == 1) Redirect.To(options.single()) else Redirect.ChosenBy(controller, options)
    }

    // cr 49
    /** Whether what [given] answered is the question [now], asked again as its flow is redone without a player who left the game, and the answer
     * is one it still allows. The same question may offer less than before (what that player owned is gone, CR 800.4a), but not something else
     * under the same number or word. */
    fun answers(s: GameState, given: arcanum.engine.decision.Answer.Given, now: Decision): Boolean {
        val before = given.question
        if (before.kind != now.kind || before.player != now.player || before.source != now.source) return false
        val was = reassigned(before, now.id, now.player)
        // cr 52, CR 800.4f: the player chosen to assist left: they stay the one chosen, whose part isn't paid, and nobody else is asked
        if (now is Decision.ChooseOption && now.text == Plan.ASSIST && (was as Decision.ChooseOption).copy(options = now.options) == now) {
            val chosen = (given.answer as? arcanum.engine.decision.Answer.Option)?.chosen
            return chosen in now.options || s.players.any { it.lost && it.id.value == chosen }
        }
        val same = when (now) {
            is Decision.Targets -> (was as Decision.Targets).copy(options = now.options) == now
            is Decision.ChooseObjects -> (was as Decision.ChooseObjects).copy(options = now.options, others = now.others) == now
            is Decision.ChoosePlayer -> (was as Decision.ChoosePlayer).copy(options = now.options) == now
            else -> was == now
        }
        return same && runCatching { arcanum.engine.decision.AnswerCheck.check(s, now, given.answer) }.isSuccess
    }

    /** [d] asked of [player] under [id]. */
    fun reassigned(d: Decision, id: DecisionId, player: PlayerId): Decision = when (d) {
        is Decision.Targets -> d.copy(id = id, player = player)
        is Decision.Modes -> d.copy(id = id, player = player)
        is Decision.Announce -> d.copy(id = id, player = player)
        is Decision.ManaPayment -> d.copy(id = id, player = player)
        is Decision.May -> d.copy(id = id, player = player)
        is Decision.ChooseObjects -> d.copy(id = id, player = player)
        is Decision.ChooseOption -> d.copy(id = id, player = player)
        is Decision.ChooseColor -> d.copy(id = id, player = player)
        is Decision.ChooseColors -> d.copy(id = id, player = player)
        is Decision.ChooseSubtype -> d.copy(id = id, player = player)
        is Decision.ChooseCardType -> d.copy(id = id, player = player)
        is Decision.ChooseCardName -> d.copy(id = id, player = player)
        is Decision.ChooseNumber -> d.copy(id = id, player = player)
        is Decision.ChoosePlayer -> d.copy(id = id, player = player)
        is Decision.Divide -> d.copy(id = id, player = player)
        is Decision.OrderTriggers -> d.copy(id = id, player = player)
        is Decision.ChooseReplacement -> d.copy(id = id, player = player)
        is Decision.LegendRule -> d.copy(id = id, player = player)
        is Decision.Random -> d.copy(id = id, player = player)
        is Decision.NamedCard -> d.copy(id = id, player = player)
        is Decision.Manual -> d.copy(id = id, player = player)
    }
}
