package org.asyncttwiz.server.pods

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.ServiceRuntime
import org.asyncttwiz.server.accounts.AccountRateLimits
import org.asyncttwiz.server.accounts.AccountService
import org.asyncttwiz.server.database.OwnershipFailure
import org.asyncttwiz.server.decks.DeckService.Result

class PodHttp @JvmOverloads constructor(private val runtime: ServiceRuntime,
    /** DRF-181: the game tables to tell of pod games changed outside a game request ([PodService]). */
    gamesChanged: PodGamesListener = PodGamesListener {}) {
    private val accounts = AccountService(runtime)
    private val pods = PodService(runtime, gamesChanged)
    private val presets = PodPresetService(runtime)
    private val limits = AccountRateLimits()
    private val json = DeckJson.format

    fun handle(request: HttpServletRequest, response: HttpServletResponse): Boolean {
        val path = request.requestURI
        val preset = path == "/v1/pod-presets" || path.startsWith("/v1/pod-presets/")
        if (!preset && path != "/v1/pods" && !path.startsWith("/v1/pods/")) return false
        response.setHeader("Cache-Control", "no-store")
        response.setHeader("X-Content-Type-Options", "nosniff")
        try {
            if (!runtime.admitting()) { error(response, 503, "unavailable"); return true }
            val token = request.getHeaders("Authorization").toList().singleOrNull()
                ?.takeIf { it.startsWith("Bearer ", true) }?.substring(7)
            val principal = token?.let(accounts::authenticate)
            if (principal == null) { error(response, 401, "authentication_required"); return true }
            if (!limits.allow("pod-http", principal.account.accountId, 600, 60, shown = "account ${principal.account.accountId}")) {
                response.setHeader("Retry-After", "60"); error(response, 429, "try_later"); return true
            }
            if (preset) { reply(response, presets(principal, request, response) ?: return true); return true }
            val parts = path.removePrefix("/v1/pods").removePrefix("/").split('/')
            val id = parts[0]
            val action = parts.drop(1).joinToString("/")
            val allowed = when {
                path == "/v1/pods" -> "GET, POST"
                parts.size == 1 && id.isNotEmpty() -> "GET, PUT, DELETE"
                action == "cube" || action == "draft/history" -> "GET"
                action == "chat" -> "GET, POST"
                action == "chat/read" -> "GET, PUT"
                action in listOf("invitations", "invitations/cancel", "members/remove", "accept", "decline", "start", "auto-start", "pick", "grid/select", "turn", "submit", "leave", "cancel", "challenge") -> "POST"
                // DRF-039: a deck in an orphaned game's lobby
                parts.size == 4 && parts[1] == "games" && parts[3] == "deck" -> "PUT"
                action in listOf("cube/move", "build/move", "build/basics", "build/name", "build/cover", "build/notes", "draft/marks", "draft/choice", "rotisserie/queue", "rotisserie/seen") -> "PUT"
                else -> { error(response, 404, "not_found"); return true }
            }
            if (request.method !in allowed.split(", ")) {
                response.setHeader("Allow", allowed); error(response, 405, "method_not_allowed"); return true
            }
            val result = if (request.method == "GET") {
                if (path == "/v1/pods") pods.list(principal) else if (action == "cube") pods.cube(principal, id)
                else if (action == "draft/history") pods.history(principal, id)
                else if (action == "chat") pods.chat(principal, id, request.getParameter("before"), request.getParameter("after"))
                else if (action == "chat/read") pods.chatRead(principal, id, null) else pods.read(principal, id)
            } else {
                val media = request.contentType.orEmpty().split(';').map(String::trim)
                if (!media.first().equals("application/json", true) || media.drop(1).any {
                    !it.equals("charset=UTF-8", true) && !it.equals("charset=\"UTF-8\"", true)
                }) { error(response, 415, "json_required"); return true }
                // A chat message may be as long as a game chat's (its text escaped in JSON)
                val maxBytes = if (action == "chat") DeckValidation.FIELD_BYTES * 6 + 1024 else 65536
                val bytes = request.inputStream.readNBytes(maxBytes + 1)
                if (bytes.size > maxBytes) { error(response, 413, "request_too_large"); return true }
                val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
                when {
                    path == "/v1/pods" -> pods.create(principal, json.decodeFromString<CreatePod>(text))
                    request.method == "DELETE" -> pods.destroy(principal, id, json.decodeFromString<PodRequest>(text))
                    action == "" -> pods.update(principal, id, json.decodeFromString<UpdatePod>(text))
                    action == "cube/move" -> pods.moveCube(principal, id, json.decodeFromString<MovePodCubeCards>(text))
                    action == "invitations" -> pods.invite(principal, id, json.decodeFromString<InviteToPod>(text))
                    // DRF-307, DRF-308: the creator cancels an invitation or removes a member in setup
                    action == "invitations/cancel" -> pods.cancelInvitation(principal, id, json.decodeFromString<PodAccountRequest>(text))
                    action == "members/remove" -> pods.removeMember(principal, id, json.decodeFromString<PodAccountRequest>(text))
                    action == "accept" || action == "decline" -> pods.invitation(principal, id, json.decodeFromString<PodRequest>(text), action == "accept")
                    action == "start" -> pods.start(principal, id, json.decodeFromString<PodRequest>(text))
                    action == "auto-start" -> pods.autoStart(principal, id, json.decodeFromString<SetPodAutoStart>(text))
                     action == "pick" -> pods.pick(principal, id, json.decodeFromString<PickPod>(text))
                     action == "grid/select" -> pods.selectGrid(principal, id, json.decodeFromString<SelectPodGrid>(text))
                    action == "turn" -> pods.turn(principal, id, json.decodeFromString<PodTurn>(text))
                    action == "rotisserie/queue" -> pods.queue(principal, id, json.decodeFromString<PodPickQueue>(text))
                    action == "rotisserie/seen" -> pods.seePicks(principal, id, json.decodeFromString<SeePodPicks>(text))
                    action == "build/move" -> pods.move(principal, id, json.decodeFromString<MovePodCopy>(text))
                     action == "build/basics" -> pods.basics(principal, id, json.decodeFromString<SetPodBasics>(text))
                     action == "build/name" -> pods.deckName(principal, id, json.decodeFromString<SetPodDeckName>(text))
                     action == "build/cover" -> pods.deckCover(principal, id, json.decodeFromString<SetPodDeckCover>(text))
                    parts.size == 4 && parts[1] == "games" -> pods.gameDeck(principal, id, parts[2], json.decodeFromString<SetPodGameDeck>(text))
                    action == "chat" -> pods.sendChat(principal, id, json.decodeFromString<SendPodChat>(text))
                    action == "chat/read" -> pods.chatRead(principal, id, json.decodeFromString<ReadChat>(text))
                    action == "draft/marks" -> pods.saveMarks(principal, id, json.decodeFromString<SetPodDraftMarks>(text))
                    action == "draft/choice" -> pods.saveChoice(principal, id, json.decodeFromString<SetPodDraftChoice>(text))
                    action == "build/notes" -> pods.saveNotes(principal, id, json.decodeFromString<SetPodDeckNotes>(text))
                     action == "submit" -> pods.submit(principal, id, json.decodeFromString<SubmitPodDeck>(text))
                     action == "challenge" -> pods.challenge(principal, id, json.decodeFromString<ChallengeFromPod>(text))
                    action == "leave" -> pods.leave(principal, id, json.decodeFromString<PodRequest>(text))
                    else -> pods.cancel(principal, id, json.decodeFromString<PodDraftRequest>(text))
                }
            }
            reply(response, result)
        } catch (_: SerializationException) { error(response, 400, "invalid_request")
        } catch (_: java.nio.charset.CharacterCodingException) { error(response, 400, "invalid_request")
        } catch (_: java.io.IOException) { error(response, 400, "invalid_request")
        } catch (_: OwnershipFailure) { error(response, 503, "unavailable")
        } catch (_: RuntimeException) { error(response, 500, "internal_error") }
        return true
    }

    /** GET/POST /v1/pod-presets, PUT/DELETE /v1/pod-presets/{id}. Null when a response was already written. */
    private fun presets(principal: AccountService.Principal, request: HttpServletRequest, response: HttpServletResponse): Result? {
        val id = request.requestURI.removePrefix("/v1/pod-presets").removePrefix("/")
        val allowed = when {
            id.isEmpty() && !request.requestURI.endsWith("/") -> "GET, POST"
            id.isNotEmpty() && '/' !in id -> "PUT, DELETE"
            else -> { error(response, 404, "not_found"); return null }
        }
        if (request.method !in allowed.split(", ")) {
            response.setHeader("Allow", allowed); error(response, 405, "method_not_allowed"); return null
        }
        return when (request.method) {
            "GET" -> presets.list(principal)
            "DELETE" -> presets.delete(principal, id)
            else -> {
                val text = body(request, response, 65536) ?: return null
                if (request.method == "POST") presets.save(principal, json.decodeFromString<SavePodPreset>(text))
                else presets.rename(principal, id, json.decodeFromString<RenamePodPreset>(text))
            }
        }
    }
    private fun body(request: HttpServletRequest, response: HttpServletResponse, maxBytes: Int): String? {
        val media = request.contentType.orEmpty().split(';').map(String::trim)
        if (!media.first().equals("application/json", true) || media.drop(1).any {
            !it.equals("charset=UTF-8", true) && !it.equals("charset=\"UTF-8\"", true)
        }) { error(response, 415, "json_required"); return null }
        val bytes = request.inputStream.readNBytes(maxBytes + 1)
        if (bytes.size > maxBytes) { error(response, 413, "request_too_large"); return null }
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    }
    private fun error(response: HttpServletResponse, status: Int, code: String) = reply(response, Result(status, json.encodeToString(PodError(code))))
    private fun reply(response: HttpServletResponse, result: Result) {
        response.status = result.status
        response.contentType = "application/json;charset=UTF-8"
        response.writer.write(result.body)
    }
}
