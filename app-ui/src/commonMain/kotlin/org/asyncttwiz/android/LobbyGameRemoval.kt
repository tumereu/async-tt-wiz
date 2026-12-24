package org.asyncttwiz.android

import org.asyncttwiz.protocol.*

/** LobbyController's ways to end a game from the Games list: the game menu, deleting a game and
 * cancelling a game's setup, each captured against the game it was offered for. Main thread. */
class LobbyGameRemoval(private val scope: LobbyScope, private val accountId: () -> String?,
    private val session: GameSession?, private val setupCancellation: SetupCancellation) {
    private var state: LobbyState
        get() = scope.state
        set(value) { scope.state = value }
    private val closed get() = scope.closed
    private val latest get() = scope.latest
    /** LOB-026, LOB-148: the game menu of a game in play (Chat and Delete game), or of a game whose chat is all it offers (a game
     * whose setup can be cancelled has the setup's menu instead, [showGameContext], its chat in it). */
    fun gameContext(game: GameSummary) {
        if (offersGameDeletion(game) || offersListChat(game) && !offersSetupCancellation(game)) {
            setupCancellation.clear()
            state = state.copy(gameContext = game)
            // LOB-148: the menu's Chat counts the game's unread messages: its read state is asked for now
            session?.askChatRead(game.id)
        }
    }
    /** LOB-148 (owner, 2026-11-22): the row menu offers the game's chat in play and before it starts (setup, preparing). */
    fun offersListChat(game: GameSummary): Boolean {
        val current = session?.summary(game) ?: latest[game.id] ?: game
        return !closed && session != null && sessionAvailable(game.id) && gameChatOpen(game) && gameChatOpen(current) &&
            current.lifecycle == game.lifecycle
    }
    fun dismissGameContext() { state = state.copy(gameContext = null) }
    fun offersGameDeletion(game: GameSummary): Boolean {
        val actor = accountId() ?: return false
        val current = session?.summary(game) ?: latest[game.id] ?: game
        return !closed && sessionAvailable(game.id) && GameDeletion(game, actor).matches(current, actor)
    }
    fun requestGameDeletion(game: GameSummary) {
        val actor = accountId() ?: return
        if (!offersGameDeletion(game)) return
        setupCancellation.clear()
        state = state.copy(gameContext = null, deletion = GameDeletion(game, actor))
    }
    fun dismissGameDeletion() { state = state.copy(deletion = null) }
    fun confirmGameDeletion(): Boolean {
        val capture = state.deletion ?: return false
        val dispatched = capture.actorId == accountId() && deleteGame(capture.game)
        state = state.copy(deletion = null, error = if (dispatched) null else "This game changed or is disconnected. Reconnect and choose Delete game again.")
        return dispatched
    }
    fun deleteGame(game: GameSummary): Boolean {
        val current = (listOfNotNull(state.detail) + state.games).find { it.id == game.id }?.let { session?.summary(it) ?: it }
        val capture = accountId()?.let { GameDeletion(game, it) } ?: return false
        return !closed && capture.matches(current, accountId()) && session?.deleteGame(game) == true
    }
    fun offersSetupCancellation(game: GameSummary): Boolean {
        val current = session?.summary(game) ?: game
        return !closed && sessionAvailable(game.id) && setupCancellationAllowed(game, accountId()) && setupCancellationAllowed(current, accountId()) &&
            current.preparationRound == game.preparationRound
    }
    fun showGameContext(game: GameSummary) {
        if (offersSetupCancellation(game)) {
            state = state.copy(gameContext = null, deletion = null)
            setupCancellation.context(game)
            // LOB-148: its Chat counts the game's unread messages
            if (offersListChat(game)) session?.askChatRead(game.id)
        }
    }
    fun requestCancelSetup(game: GameSummary) {
        if (offersSetupCancellation(game)) {
            // LOB-026: Cancel game while unstarted, Delete game once a match of it has ended
            AppLog.info("lobby", "${SetupRemovalWords(game).action} asked for game ${game.id} (round ${game.preparationRound}, " +
                "a match ended: ${game.matchesPlayed})")
            state = state.copy(gameContext = null, deletion = null)
            setupCancellation.request(game)
        }
    }
    fun confirmCancelSetup() = setupCancellation.confirm(::cancelSetup)
    /** Always submit the captured game/round, never replace it with the currently selected row. */
    fun cancelSetup(game: GameSummary): Boolean {
        val current = session?.summary(game) ?: return false
        if (!offersSetupCancellation(game) || !setupCancellationAllowed(current, accountId()) ||
            current.preparationRound != game.preparationRound) return false
        return session.submit(game, GameAction.CancelSetup)
    }
    private fun sessionAvailable(id: String) = scope.sessionAvailable(id)
}
