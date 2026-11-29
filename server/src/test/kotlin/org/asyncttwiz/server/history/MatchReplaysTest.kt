package org.asyncttwiz.server.history

import jakarta.servlet.http.HttpServlet
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.server.accounts.AccountService
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory

/** Replays of finished matches (owner, 2026-11-29): kept per match for its two players, the last 20 of either, past the game. */
class MatchReplaysTest {
    private fun uuid(p: AccountService.Principal) = UUID.fromString(p.account.accountId)

    // HIS-260, HIS-261: a finished match has its replay: both players read it (the play as it started, the state at its last
    // event, the line's last events), nobody else does; it stays after its game is deleted (LOB-133, LOB-182)
    @Test fun `a finished match keeps its replay for its two players, also after its game is deleted`() = HistoryWorld.run { w ->
        val a = w.account("RepAlice"); val b = w.account("RepBob"); val c = w.account("RepCarol")
        val m = w.Match(a, b, "Replay Spark")
        m.start()
        m.aliceKeeps(); m.bobKeeps()
        m.concede()
        val record = w.sql { MatchRecords.forAccount(it, uuid(a)) }.single()
        assertTrue(record.replay, "the record says its replay is kept")
        assertTrue(w.sql { MatchRecords.forAccount(it, uuid(b)) }.single().replay)
        val replay = w.sql { MatchReplays.read(it, uuid(b), UUID.fromString(record.id)) }!!
        assertEquals(record.id, replay.record.id)
        assertTrue(replay.engine.replay)
        assertEquals(setOf(a.account.accountId, b.account.accountId), replay.engine.localHeads.keys)
        assertTrue(replay.engine.localHeads.values.all { it == replay.engine.headId })
        // The device loads it as a live game's head: the window's events end at the head
        val codec = EngineJson(EngineJson.decodeDefinitions(replay.engine.definitions))
        val events = replay.engine.events.map(codec::decodeEvent)
        assertEquals(replay.engine.headId, events.last().id)
        assertEquals(replay.engine.baseId, events.first().parentId)
        assertEquals(replay.engine.rootId, replay.engine.baseId, "a short match's window starts at the game's first event")
        val (device, _) = GameDevice.load(replay.engine, arcanum.engine.state.PlayerId(b.account.accountId)) { UUID.randomUUID().toString() }
        assertEquals(replay.engine.headId, device.session.tip)
        // A page of the line ending at its second event: from the root's checkpoint, the first two events
        val page = w.sql { MatchReplays.page(it, uuid(a), UUID.fromString(record.id), events[1].id) }!!
        assertEquals(replay.engine.rootId, page.baseId); assertTrue(page.fromStart)
        assertEquals(events.take(2).map(codec::encodeEvent), page.events)
        // Only the match's two players
        assertNull(w.sql { MatchReplays.read(it, uuid(c), UUID.fromString(record.id)) })
        assertNull(w.sql { MatchReplays.page(it, uuid(c), UUID.fromString(record.id), events[1].id) })
        assertNull(w.sql { MatchReplays.page(it, uuid(a), UUID.fromString(record.id), UUID.randomUUID().toString()) })
        // The game's deletion leaves it
        w.sql { GameRemoval.delete(it, listOf(m.id)) }
        assertFalse(m.exists())
        val kept = w.sql { MatchReplays.read(it, uuid(a), UUID.fromString(record.id)) }!!
        assertEquals(replay.engine.events, kept.engine.events)
        assertTrue(w.sql { MatchRecords.forAccount(it, uuid(a)) }.single().replay)
    }

    // HIS-262: a match deleted unfinished has no replay
    @Test fun `a game deleted in play leaves no replay`() = HistoryWorld.run { w ->
        val a = w.account("UnfAlice"); val b = w.account("UnfBob")
        val m = w.Match(a, b, "Unfinished Spark")
        m.start()
        m.alice.accepted(GameAction.DeleteGame)
        assertFalse(w.sql { MatchRecords.forAccount(it, uuid(a)) }.single().replay)
        assertEquals(0, w.sql { MatchReplays.count(it) })
    }

    /** A finished match of [x] and [y] that ended [daysAgo] days ago, with a replay row (its line isn't read here). */
    private fun HistoryWorld.storedReplay(x: AccountService.Principal, y: AccountService.Principal, daysAgo: Long): UUID {
        val match = UUID.randomUUID()
        val at = OffsetDateTime.now(ZoneOffset.UTC).minusDays(daysAgo)
        execute("INSERT INTO match_record (id, play_id, game_id, inviter_id, recipient_id, started_at, ended_at, finished, record) " +
            "VALUES (?, ?, ?, ?, ?, ?::timestamptz, ?::timestamptz, true, '{}')", match, UUID.randomUUID(), UUID.randomUUID(), uuid(x), uuid(y), "$at", "$at")
        execute("INSERT INTO match_replay (match_id, play_id, inviter_id, recipient_id, ended_at, root_id, head_id, head_depth, definitions, play) " +
            "VALUES (?, ?, ?, ?, ?::timestamptz, ?, ?, 0, '', '')", match, UUID.randomUUID(), uuid(x), uuid(y), "$at", UUID.randomUUID(), UUID.randomUUID())
        return match
    }

    private fun HistoryWorld.kept(match: UUID): Boolean = number("SELECT count(*) FROM match_replay WHERE match_id = ?", match) == 1L

    // HIS-261: each player's last 20 finished matches keep their replays; a 21st drops the oldest unless it is among the other
    // player's last 20
    @Test fun `a 21st replay drops the oldest that neither player keeps`() = HistoryWorld.run { w ->
        val a = w.account("RetAlice"); val b = w.account("RetBob"); val c = w.account("RetCarol")
        // Carol's only match with Alice, older than all of Alice's matches with Bob
        val carols = w.storedReplay(a, c, 40)
        // Alice and Bob: 19 more, the oldest first
        val older = (0 until 19).map { w.storedReplay(a, b, 30L - it) }
        assertEquals(20, w.sql { MatchReplays.count(it) })
        val m = w.Match(a, b, "Twentieth Spark")
        m.start(); m.concede()
        // Alice has 21 now: her oldest (Carol's) is still Carol's, so it stays; Bob has 20: all stay
        assertTrue(w.kept(carols), "among Carol's last 20")
        assertTrue(older.all { w.kept(it) })
        assertEquals(21, w.sql { MatchReplays.count(it) })
        val n = w.Match(a, b, "Twenty-first Spark")
        n.start(); n.concede()
        // Bob has 21: his oldest is among neither his nor Alice's last 20 (Alice's last 20 are the newest with Bob), so it goes
        assertFalse(w.kept(older.first()), "the oldest of Bob's, kept by neither")
        assertTrue(w.kept(carols), "still among Carol's last 20")
        assertTrue(older.drop(1).all { w.kept(it) })
        assertEquals(21, w.sql { MatchReplays.count(it) })
        // The records stay (LOB-126)
        assertEquals(22L, w.number("SELECT count(*) FROM match_record"))
    }

    // HIS-260: GET /v1/history/replays/{match} and its timeline pages answer the match's two players only
    @Test fun `the replay endpoints answer its players only`() = HistoryWorld.run { w ->
        val (a, aliceToken) = w.session("RhAlice"); val (b, _) = w.session("RhBob"); val (_, carolToken) = w.session("RhCarol")
        val m = w.Match(a, b, "Http Replay")
        m.start(); m.aliceKeeps(); m.concede()
        val record = w.sql { MatchRecords.forAccount(it, uuid(a)) }.single()
        val http = HistoryHttp(w.runtime)
        val server = TomcatServletWebServerFactory(0).apply { setAddress(InetAddress.getLoopbackAddress()) }.getWebServer({ context ->
            context.addServlet("routes", object : HttpServlet() {
                override fun service(request: HttpServletRequest, response: HttpServletResponse) {
                    if (!http.handle(request, response)) response.status = 404
                }
            }).addMapping("/")
        })
        server.start()
        try {
            val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
            fun get(path: String, token: String?): HttpResponse<String> = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:${server.port}$path"))
                .apply { token?.let { header("Authorization", "Bearer $it") } }.timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString())
            val read = get("/v1/history/replays/${record.id}", aliceToken)
            assertEquals(200, read.statusCode(), read.body())
            val replay = GameWire.json.decodeFromString<MatchReplay>(read.body())
            assertEquals("Http Replay", replay.record.gameName)
            assertTrue(replay.record.replay)
            val first = EngineJson(EngineJson.decodeDefinitions(replay.engine.definitions)).decodeEvent(replay.engine.events.first())
            val page = get("/v1/history/replays/${record.id}/timeline?through=${first.id}", aliceToken)
            assertEquals(200, page.statusCode(), page.body())
            assertEquals(1, GameWire.json.decodeFromString<EngineHistoryPage>(page.body()).events.size)
            assertEquals(404, get("/v1/history/replays/${record.id}", carolToken).statusCode())
            assertEquals(404, get("/v1/history/replays/${record.id}/timeline?through=${first.id}", carolToken).statusCode())
            assertEquals(400, get("/v1/history/replays/${record.id}/timeline", aliceToken).statusCode())
            assertEquals(404, get("/v1/history/replays/not-a-match", aliceToken).statusCode())
            assertEquals(401, get("/v1/history/replays/${record.id}", null).statusCode())
        } finally { server.stop() }
    }
}
