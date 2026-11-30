package org.asyncttwiz.android

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLQueryComponent
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.encodeToString
import org.asyncttwiz.protocol.*
import org.asyncttwiz.appui.Closeable
import org.asyncttwiz.appui.parseUri
import org.asyncttwiz.appui.AppBuild

class LobbyFailure(val code: String, cause: Throwable? = null) : Exception("Lobby request failed", cause)
interface Lobbies : Closeable {
    suspend fun search(token: String, query: String): UserSearch
    suspend fun contacts(token: String, after: String? = null): ContactList
    suspend fun add(token: String, input: AddContact): AccountIdentity
    suspend fun remove(token: String, accountId: String) { throw LobbyFailure("not_configured") }
    suspend fun create(token: String, input: CreateInvitation): GameSummary
    suspend fun challengeFromPod(token: String, podId: String, input: ChallengeFromPod): GameSummary { throw LobbyFailure("not_configured") }
    suspend fun games(token: String, invitations: Boolean = false, after: String? = null): GameList
    /** Switch-review #11: the games (or invitations) changed since [since], a token an earlier read answered; null when
     * this server can't say (then the whole list is read). */
    suspend fun gamesSince(token: String, invitations: Boolean, since: String, after: String? = null): GameList? = null
    suspend fun head(token: String, id: String): GameSummary
    /** Game history: the account's records (Stats), newest first. */
    suspend fun history(token: String): MatchHistory { throw LobbyFailure("not_configured") }
    /** Game history: [gameId]'s records (its lobby's History tab), newest first. */
    suspend fun gameHistory(token: String, gameId: String): MatchHistory { throw LobbyFailure("not_configured") }
    /** Game history: [podId]'s matches and its matches in play (the pod's Games tab), without decks. */
    suspend fun podMatches(token: String, podId: String): PodMatches { throw LobbyFailure("not_configured") }
    /** LOB-279: the account's kept drafts (Stats' Drafts tab), newest first. */
    suspend fun drafts(token: String): DraftRecordList { throw LobbyFailure("not_configured") }
    /** LOB-281: kept draft [id] with its draft history. */
    suspend fun draft(token: String, id: String): DraftRecord { throw LobbyFailure("not_configured") }
    /** HIS-260: finished match [matchId]'s replay, for its two players. */
    suspend fun replay(token: String, matchId: String): MatchReplay { throw LobbyFailure("not_configured") }
    /** HIS-260, HIS-172: the page of [matchId]'s replay ending at its event [through]. */
    suspend fun replayPage(token: String, matchId: String, through: String): EngineHistoryPage { throw LobbyFailure("not_configured") }
}

/** Private HTTP transport, no redirect/caching or provider clients. Existing-game writes join I09b's socket. */
class LobbyApi(private val origin: String, private val client: HttpClient = AccountApi.client(),
    private val authenticationRequired: (String) -> Unit = {}) : Lobbies {
    init { require(origin.isEmpty() || parseUri(origin).let { it.host != null && it.rawUserInfo == null &&
        it.rawQuery == null && it.rawFragment == null && it.rawPath.isNullOrEmpty() &&
        (it.scheme == "https" || (AppBuild.LOOPBACK_API && it.scheme == "http" && it.host == "127.0.0.1")) }) }
    override suspend fun search(token: String, query: String): UserSearch = call(token, "/v1/users?username=${query.encodeURLQueryComponent()}")
    override suspend fun contacts(token: String, after: String?): ContactList = call(token, page("contacts", after))
    override suspend fun add(token: String, input: AddContact): AccountIdentity = call(token, "/v1/contacts", DeckJson.format.encodeToString(input))
    override suspend fun remove(token: String, accountId: String) {
        if (!DeckValidation.uuid(accountId)) throw LobbyFailure("invalid_request")
        call<Unit>(token, "/v1/contacts/$accountId", verb = HttpMethod.Delete)
    }
    override suspend fun create(token: String, input: CreateInvitation): GameSummary = call(token, "/v1/invitations", DeckJson.format.encodeToString(input))
    override suspend fun challengeFromPod(token: String, podId: String, input: ChallengeFromPod): GameSummary {
        if (!DeckValidation.uuid(podId)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/pods/$podId/challenge", DeckJson.format.encodeToString(input))
    }
    override suspend fun games(token: String, invitations: Boolean, after: String?): GameList = call(token, page(if (invitations) "invitations" else "games", after))
    override suspend fun gamesSince(token: String, invitations: Boolean, since: String, after: String?): GameList {
        if (since.toLongOrNull()?.takeIf { it >= 0 } == null) throw LobbyFailure("invalid_request")
        val path = page(if (invitations) "invitations" else "games", after)
        return call(token, path + (if ('?' in path) "&" else "?") + "since=$since")
    }
    override suspend fun head(token: String, id: String): GameSummary {
        if (!DeckValidation.uuid(id)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/games/$id/head")
    }
    override suspend fun history(token: String): MatchHistory = call(token, "/v1/history")
    override suspend fun gameHistory(token: String, gameId: String): MatchHistory {
        if (!DeckValidation.uuid(gameId)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/games/$gameId/history")
    }
    override suspend fun podMatches(token: String, podId: String): PodMatches {
        if (!DeckValidation.uuid(podId)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/pods/$podId/matches")
    }
    override suspend fun drafts(token: String): DraftRecordList = call(token, "/v1/history/drafts")
    override suspend fun draft(token: String, id: String): DraftRecord {
        if (!DeckValidation.uuid(id)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/history/drafts/$id")
    }
    override suspend fun replay(token: String, matchId: String): MatchReplay {
        if (!DeckValidation.uuid(matchId)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/history/replays/$matchId")
    }
    override suspend fun replayPage(token: String, matchId: String, through: String): EngineHistoryPage {
        if (!DeckValidation.uuid(matchId) || !DeckValidation.uuid(through)) throw LobbyFailure("invalid_request")
        return call(token, "/v1/history/replays/$matchId/timeline?through=$through")
    }
    private fun page(route: String, after: String?): String {
        if (after != null && !DeckValidation.uuid(after)) throw LobbyFailure("invalid_request")
        return "/v1/$route" + (after?.let { "?after=$it" } ?: "")
    }
    private suspend inline fun <reified T> call(token: String, path: String, body: String? = null, verb: HttpMethod? = null): T {
        if (origin.isEmpty()) throw LobbyFailure("not_configured")
        if (!AccountApi.validToken(token)) throw LobbyFailure("authentication_required")
        try {
            val response = client.request(origin + path) {
                method = verb ?: if (body == null) HttpMethod.Get else HttpMethod.Post
                header("Authorization", "Bearer $token"); header("Accept", "application/json")
                if (body != null) { header("Content-Type", "application/json; charset=UTF-8"); setBody(body) }
            }
            if (response.status.value == 401) { authenticationRequired(token); throw LobbyFailure("authentication_required") }
            val bytes = response.bodyAsChannel().readRemaining(4L * 1024 * 1024 + 1).readByteArray()
            if (bytes.size > 4 * 1024 * 1024) throw LobbyFailure("invalid_response")
            val text = bytes.decodeToString(throwOnInvalidSequence = true)
            if (response.status.value !in 200..299)
                throw LobbyFailure(runCatching { DeckJson.format.decodeFromString<LobbyError>(text).code }.getOrDefault("unavailable"))
            return try { DeckJson.format.decodeFromString<T>(text) } catch (_: Exception) { throw LobbyFailure("invalid_response") }
        } catch (failure: LobbyFailure) { throw failure
        } catch (failure: Exception) {
            AppLog.warn("http", "${path.substringBefore('?')} failed", failure)
            throw LobbyFailure("network", failure)
        }
    }
    override fun close() = client.close()
}
