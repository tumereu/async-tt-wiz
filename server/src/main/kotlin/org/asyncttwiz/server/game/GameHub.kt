package org.asyncttwiz.server.game

import jakarta.websocket.*
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.ServiceRuntime.UnavailabilityBoundary
import org.asyncttwiz.server.StoredData
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.database.OwnershipFailure
import org.asyncttwiz.server.database.UnreadableStoredData

/** Running admission, execution and publication workers, all included in readiness/recovery. */
class GameHub @JvmOverloads constructor(private val runtime: ServiceRuntime,
    private val workers: ScheduledExecutorService = Executors.newScheduledThreadPool(5) {
        Thread(it, "game-worker").apply { isDaemon = true }
    }) : AutoCloseable {
    val games = GameService(runtime)
    val dispatcher = GameDispatcher()
    private val accounts = AccountService(runtime)
    private val handlerTiming = GameHandlerTiming()
    private val sockets = ConcurrentHashMap.newKeySet<GameSocket>()
    private val tasks = CopyOnWriteArrayList<ScheduledFuture<*>>()
    fun start() {
        repeat(4) {
            tasks.add(workers.scheduleWithFixedDelay({ guarded(UnavailabilityBoundary.GAME_EXECUTION) { repeat(32) { if (!games.executeOne()) return@guarded } } }, 0, 100, TimeUnit.MILLISECONDS))
        }
        tasks.add(workers.scheduleWithFixedDelay({ guarded(UnavailabilityBoundary.GAME_PUBLICATION) {
            for (publication in games.publications()) {
                // Only committed rows are visible; delivery is retryable/duplicate-safe and outside SQL.
                for (socket in sockets) socket.publish(publication)
                games.published(publication.id)
            }
        } }, 0, 100, TimeUnit.MILLISECONDS))
        tasks.add(workers.scheduleWithFixedDelay({ guarded(UnavailabilityBoundary.GAME_PUBLICATION) {
            sockets.forEach { it.heartbeat() }
        } }, 30, 30, TimeUnit.SECONDS))
    }
    private fun guarded(boundary: UnavailabilityBoundary, action: () -> Unit) {
        try { if (runtime.admitting()) action() }
        catch (failure: OwnershipFailure) {
            // Ownership recovery still stops all workers until validation succeeds.
            runtime.recordUnavailability(boundary, failure)
        }
        catch (failure: Throwable) {
            runtime.invalidateWorkerRecovery()
            runtime.recordUnavailability(boundary, failure)
        }
    }
    fun available() = !workers.isShutdown && tasks.none { it.isDone } && dispatcher.available()
    fun validatePending() = games.validatePending()
    fun endpoint(token: String, accountId: String): Endpoint = GameSocket(token, accountId)
    /** A player's presence flipped: tell the opponent's open tables now (no SQL; heads re-check every 30 s). */
    fun presenceChanged(change: org.asyncttwiz.server.activity.PresenceChange) { sockets.forEach { it.presence(change) } }
    /** LOB-138: a chat read cursor of [gameId] moved: every table showing it (both players' devices) asks for its read state. */
    fun chatReadChanged(gameId: String) { sockets.forEach { it.chatRead(gameId) } }
    /** DRF-181, DRF-122: games changed outside a game request (pod challenges released by a deck submit, already committed):
     * every table subscribed to one gets its head now, as at a heartbeat, instead of waiting up to 30 s. */
    fun gamesChanged(gameIds: List<String>) { sockets.forEach { it.heads(gameIds) } }
    /** SYS-215: [GameService.adminRewind], and once it is made its revision goes to the open tables at once as any other does. A table it doesn't
     * reach learns it from its next head, as any it missed. */
    fun adminRewind(play: String, target: String?, reason: String, dryRun: Boolean, forceFinished: Boolean): GameService.AdminAnswer {
        val answer = games.adminRewind(play, target, reason, dryRun, forceFinished)
        if (!dryRun && answer.game != null && answer.revision != null) {
            // (no account's request: only the revision is sent)
            val publication = GameService.Publication(0, answer.game, "", answer.revision, "")
            for (socket in sockets) try { socket.publish(publication) }
                catch (failure: RuntimeException) { runtime.recordUnavailability(UnavailabilityBoundary.GAME_PUBLICATION, failure) }
        }
        return answer
    }
    override fun close() {
        workers.shutdownNow()
        // toArray is weakly consistent; toList() can throw when a socket leaves between size() and next().
        sockets.toTypedArray().forEach { it.stop() }
        dispatcher.close()
        try { workers.awaitTermination(5, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private inner class GameSocket(private val token: String, val accountId: String) : Endpoint() {
        private val connectionId = UUID.randomUUID()
        private lateinit var session: Session
        private var hello: GameHello? = null
        private val subscriptions = ConcurrentHashMap.newKeySet<String>()
        /** Switch-review #11: the subscriptions of the open game, whose revisions and head carry its engine state. */
        private val engineSubscriptions = ConcurrentHashMap.newKeySet<String>()
        private val streams = ConcurrentHashMap.newKeySet<String>()
        private val outgoing = ArrayDeque<String>()
        private var bytes = 0
        private var sending = false
        private var stopped = false
        @Volatile private var lastTraffic = System.nanoTime()
        override fun onOpen(session: Session, config: EndpointConfig) {
            this.session = session
            session.maxTextMessageBufferSize = GameWire.MAX_MESSAGE_BYTES
            session.maxIdleTimeout = 90000
            session.asyncRemote.sendTimeout = 5000
            sockets.add(this)
            session.addMessageHandler(String::class.java, MessageHandler.Whole<String> { receive(it) })
        }
        private fun principal(): AccountService.Principal {
            if (!runtime.admitting()) throw GameProtocolFailure("storageUnavailable", true)
            return accounts.authenticate(token) ?: throw GameProtocolFailure("unauthorized")
        }
        private fun receive(text: String) {
            lastTraffic = System.nanoTime()
            val message = try { GameWire.decodeClient(text) } catch (_: Exception) {
                send(GameAdmissionError("invalidInput", false)); return
            }
            if (message is GameHello) {
                if (hello != null) { send(GameAdmissionError("invalidInput", false)); return }
                // SYS-033: only the current protocol is served; an older app is told to update.
                if (message.protocolMajor != 1 || message.maxMinor < GAME_PROTOCOL_MINOR ||
                    1 !in message.engineVersions || 1 !in message.readFormats) {
                    send(GameUpgradeRequired()); return
                }
                if (!DeckValidation.uuid(message.installationId) || !DeckValidation.uuid(message.processId)) {
                    send(GameAdmissionError("invalidInput", false)); return
                }
                if (message.gameplayRulesVersion < CURRENT_GAMEPLAY_RULES_VERSION) {
                    send(GameAdmissionError("gameplayRulesUpgradeRequired", false)); return
                }
                hello = message
                send(GameWelcome(minor = GAME_PROTOCOL_MINOR, gameplayRulesVersion = CURRENT_GAMEPLAY_RULES_VERSION)); return
            }
            val negotiated = hello ?: run { send(GameAdmissionError("upgradeRequired", false)); return }
            if (message is GamePing) {
                message.presence?.let { presence ->
                    dispatcher.submit(presence.gameId, text.encodeToByteArray().size) {
                        org.asyncttwiz.server.activity.ActivityService(runtime).heartbeat(principal(), presence)?.let(::presenceChanged)
                    }
                }
                send(GamePong(message.correlationId)); return
            }
            if (negotiated.gameplayRulesVersion != CURRENT_GAMEPLAY_RULES_VERSION) {
                send(GameAdmissionError("serverUpdatePending", false)); return
            }
            val gameId = when (message) {
                is GameCommand -> message.scope.gameId
                is OpenGameStream -> message.gameId
                is ResumeGameStream -> message.gameId
                is SubscribeGame -> message.gameId
                else -> return
            }
            val requestId = (message as? GameCommand)?.requestId
            if (!DeckValidation.uuid(gameId)) { send(GameAdmissionError("invalidInput", false, requestId)); return }
            // This call enqueues before *any* asynchronous auth/admission DB work.
            val timed = handlerTiming.queued(gameId, message::class.simpleName ?: "Unknown")
            dispatcher.submit(gameId, text.encodeToByteArray().size) {
                timed {
                val principal = principal()
                when (message) {
                    is GameCommand -> send(games.admit(principal, negotiated, connectionId, message))
                    is OpenGameStream -> {
                        send(games.open(principal, negotiated, connectionId, gameId, message.streamId)); streams.add(gameId)
                    }
                    is ResumeGameStream -> {
                        send(games.open(principal, negotiated, connectionId, gameId, message.streamId, message.requestIds)); streams.add(gameId)
                    }
                    is SubscribeGame -> {
                        if (1 !in message.readFormats) throw GameProtocolFailure("upgradeRequired")
                        // Authorize before enabling any publication delivery (a summary: no play or engine state is read)
                        val authorized = games.subscriptionHead(principal, gameId, engine = false)
                        // Register before snapshot selection; duplicates/races are reconciled by revision IDs.
                        subscriptions.add(gameId)
                        // Switch-review #11: only the open game's revisions and head carry its engine state
                        if (message.engine) engineSubscriptions.add(gameId) else engineSubscriptions.remove(gameId)
                        try {
                            // A fresh subscription to a tombstone gets lifecycle only, no old board/history.
                            if (authorized.summary.lifecycle in listOf(GameLifecycle.LOBBY, GameLifecycle.ACTIVE)) {
                                try {
                                    games.revisions(principal, gameId, message.revision).revisions.forEach {
                                        send(games.publicationState(principal, it, engine = message.engine))
                                    }
                                } catch (failure: GameProtocolFailure) {
                                    if (failure.code != "accessDenied") throw failure
                                }
                            }
                            send(games.subscriptionHead(principal, gameId, presence = true, engine = message.engine))
                        } catch (failure: Exception) { subscriptions.remove(gameId); engineSubscriptions.remove(gameId); throw failure }
                    }
                    else -> Unit
                }
                }
            }.whenComplete { _, failure ->
                if (failure != null) {
                    val cause = (failure as? java.util.concurrent.CompletionException)?.cause ?: failure
                    val error = cause as? GameProtocolFailure
                    send(GameAdmissionError(error?.code ?: "storageUnavailable", error?.retryable ?: true, requestId, gameId))
                    if (error?.code == "unauthorized") stop()
                }
            }
        }
        fun publish(publication: GameService.Publication) {
            if (publication.gameId !in subscriptions && publication.gameId !in streams) return
            try {
                val principal = principal() // A revoked socket is not a permanent authorization subscription.
                if (publication.revision != null && publication.gameId in subscriptions) {
                    // An unreadable stored revision is skipped (the game's own reads report it); publication carries on (SYS-052).
                    StoredData.orSkip("game revision", publication.gameId) {
                        GameWire.stored(GameServerMessage.serializer(), publication.revision) as GameRevision
                    }?.let { send(games.publicationState(principal, it, engine = publication.gameId in engineSubscriptions)) }
                }
                if (publication.accountId == accountId) sendText(publication.result)
            } catch (failure: GameProtocolFailure) { if (failure.code == "unauthorized") stop() }
            catch (_: UnreadableStoredData) { /* Already logged; only this game's delivery is skipped. */ }
        }
        fun heartbeat() {
            if (System.nanoTime() - lastTraffic > TimeUnit.SECONDS.toNanos(90)) { stop(); return }
            // Switch-review #11: a summary with presence, never the play or its engine state (the open game catches up
            // from its revisions, and asks for its engine head when one is missing)
            for (gameId in subscriptions) dispatcher.submit(gameId) {
                send(games.subscriptionHead(principal(), gameId, presence = true, engine = false))
            }.whenComplete { _, failure -> if (failure != null) stop() }
            if (subscriptions.isEmpty()) send(GamePong("heartbeat"))
        }
        fun presence(change: org.asyncttwiz.server.activity.PresenceChange) {
            if (change.accountId != accountId && change.gameId in subscriptions)
                send(GamePresenceUpdate(change.gameId, change.presence))
        }
        fun chatRead(gameId: String) { if (gameId in subscriptions) send(GameChatReadUpdate(gameId)) }
        /** [gameIds]' heads to this socket, for those it is subscribed to ([gamesChanged]). */
        fun heads(gameIds: List<String>) {
            for (gameId in gameIds) if (gameId in subscriptions) dispatcher.submit(gameId) {
                send(games.subscriptionHead(principal(), gameId, presence = true, engine = false))
            }.whenComplete { _, failure -> if (failure != null) stop() }
        }
        private fun send(message: GameServerMessage) = sendText(GameWire.encode(message))
        @Synchronized private fun sendText(text: String) {
            if (stopped) return
            val size = text.encodeToByteArray().size
            if (outgoing.size >= 256 || bytes + size > 2 * GameWire.MAX_MESSAGE_BYTES) { stop(); return }
            outgoing.addLast(text); bytes += size
            if (!sending) { sending = true; sendNext() }
        }
        @Synchronized private fun sendNext() {
            val text = outgoing.peekFirst() ?: run { sending = false; return }
            if (stopped) return
            session.asyncRemote.sendText(text) { result ->
                synchronized(this) {
                    if (!result.isOK) { stop(); return@sendText }
                    if (stopped) return@sendText
                    outgoing.removeFirst(); bytes -= text.encodeToByteArray().size
                    sendNext()
                }
            }
        }
        @Synchronized fun stop() {
            if (stopped) return
            stopped = true; sockets.remove(this); outgoing.clear(); bytes = 0
            try { if (::session.isInitialized && session.isOpen) session.close(CloseReason(CloseReason.CloseCodes.GOING_AWAY, "Reconnect")) }
            catch (_: Exception) { /* Delivery never affects committed game state. */ }
        }
        override fun onClose(session: Session, reason: CloseReason) {
            org.slf4j.LoggerFactory.getLogger(GameHub::class.java).info(
                "Game socket closed connection={} code={} serverStopped={}", connectionId, reason.closeCode.code, stopped)
            stop()
        }
        override fun onError(session: Session?, failure: Throwable?) {
            org.slf4j.LoggerFactory.getLogger(GameHub::class.java).warn(
                "Game socket error connection={} type={}", connectionId, failure?.javaClass?.simpleName)
            stop()
        }
    }
}
