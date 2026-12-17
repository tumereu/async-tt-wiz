package org.asyncttwiz.server.history

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import kotlinx.serialization.encodeToString
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.EphemeralPorts
import org.asyncttwiz.server.ServiceSettings
import org.asyncttwiz.server.SpringService
import org.asyncttwiz.server.TestPrintings
import org.asyncttwiz.server.startBound
import org.asyncttwiz.server.database.FoundationMigrations
import org.asyncttwiz.server.database.FreshDatabase
import org.asyncttwiz.server.database.TestPostgres
import org.flywaydb.core.Flyway
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** LOB-288 (owner, 2026-12-14; 2026-12-17: a multicoloured card in each of its colours): every submitted pod deck's drafted cards by
 * colour, Main or not, kept for Stats beyond its pod. */
class PodDeckColoursTest {
    private val json = DeckJson.format
    private fun id() = UUID.randomUUID().toString()

    private class Fixture(db: TestPostgres) : AutoCloseable {
        private val json = DeckJson.format
        private val config = EphemeralPorts.settings(db.settings)
        val service = SpringService(config)
        val settings: ServiceSettings
        val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
        val a: SessionCreated
        val b: SessionCreated
        init {
            settings = service.startBound(config)
            val deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos()
            while (client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:${settings.healthPort()}/health/ready")).build(),
                    HttpResponse.BodyHandlers.ofString()).statusCode() != 200) {
                check(System.nanoTime() < deadline); Thread.sleep(20)
            }
            a = account("colours-a"); b = account("colours-b")
        }
        private fun account(name: String): SessionCreated {
            send(null, "POST", "/accounts", RegisterAccount(name, "$name@example.invalid", "password😀"), 201)
            return json.decodeFromString(send(null, "POST", "/sessions", CreateSession("$name@example.invalid", "password😀"), 201))
        }
        fun request(who: SessionCreated?, method: String, path: String, body: String? = null): HttpResponse<String> {
            val builder = HttpRequest.newBuilder(URI("http://127.0.0.1:${settings.publicPort()}$path"))
                .timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json")
                .method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
            who?.let { builder.header("Authorization", "Bearer ${it.token}") }
            return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        }
        inline fun <reified T> send(who: SessionCreated?, method: String, path: String, input: T, status: Int = 200): String {
            val response = request(who, method, path, json.encodeToString(input))
            assertEquals(status, response.statusCode(), "$method $path ${response.body()}")
            return response.body()
        }
        fun pod(who: SessionCreated, pod: String): PodDetail = json.decodeFromString(request(who, "GET", "/v1/pods/$pod").body())
        fun list(who: SessionCreated): DraftRecordList = request(who, "GET", "/v1/history/drafts").let {
            assertEquals(200, it.statusCode(), it.body()); json.decodeFromString(it.body())
        }
        /** A cube pod of the test cards Alice drafts alone with two bots, drafted to its end. */
        fun drafted(name: String): String {
            val cube = json.decodeFromString<SavedCube>(send(a, "POST", "/v1/cubes", CreateCube(UUID.randomUUID().toString(), "Colours cube",
                TestPrintings.supported().take(60).map { TestPrintings.entry(it, 1) }), 201)).cube.id
            val settings = DraftSettings(packsPerPlayer = 2, cardsPerPack = 5, bots = 2)
            val pod = json.decodeFromString<PodDetail>(send(a, "POST", "/v1/pods",
                CreatePod(UUID.randomUUID().toString(), name, cube, settings.mode, settings = settings), 201)).id
            send(a, "POST", "/v1/pods/$pod/start", PodRequest(UUID.randomUUID().toString()))
            var picks = 0
            while (pod(a, pod).phase == PodPhase.DRAFTING) {
                check(picks++ < 50) { "the draft didn't end" }
                val detail = pod(a, pod)
                val head = checkNotNull(detail.draft?.head) { "no pick" }
                send(a, "POST", "/v1/pods/$pod/pick", PickPod(UUID.randomUUID().toString(), detail.draftAttemptId!!, head.id,
                    listOf(head.cards.first().id)))
            }
            return pod
        }
        override fun close() = service.close()
    }

    private fun fixture(test: (Fixture) -> Unit) = FreshDatabase().start().use { db ->
        FoundationMigrations.migrate(db.settings)
        Fixture(db).use(test)
    }

    // LOB-288, LOB-287, LOB-182: Alice's submitted deck keeps her whole pool by colour (a multicoloured card in each of its colours): her Main copies as Main, Side and Maybe as not;
    // the supplied basics don't count. It outlives the pod's deletion, and only she reads it
    @Test fun `a submitted pod deck is kept by colour and outlives its pod`() = fixture { f ->
        val pod = f.drafted("Colour night")
        assertEquals(emptyList<PodDeckColours>(), f.list(f.a).decks, "nothing before the submit")
        val detail = f.pod(f.a, pod)
        val attempt = detail.draftAttemptId!!
        val pool = detail.draft!!.pool
        assertTrue(pool.size > 2, "her pool")
        f.send(f.a, "PUT", "/v1/pods/$pod/build/move", MovePodCopy(id(), attempt, pool[0].id, PodDeckCategory.SIDE))
        f.send(f.a, "PUT", "/v1/pods/$pod/build/move", MovePodCopy(id(), attempt, pool[1].id, PodDeckCategory.MAYBE))
        f.send(f.a, "PUT", "/v1/pods/$pod/build/basics", SetPodBasics(id(), attempt, PodDeckBasics(plains = 40)))
        f.send(f.a, "POST", "/v1/pods/$pod/submit", SubmitPodDeck(id(), attempt))
        val build = f.pod(f.a, pod).deck!!
        val definitions = TestPrintings.supported().map(TestPrintings::definition).associateBy(DeckJson::digest)
        val (main, side, cards) = DraftColours.counts(build, pool.map { it.id }) { copy ->
            definitions.getValue(pool.single { it.id == copy }.definition).let(DraftColours::places) }
        assertEquals(pool.size, cards)
        val colours = pool.map { definitions.getValue(it.definition).let(DraftColours::places).size }
        assertEquals(colours.sum(), main.sum() + side.sum(), "each card once in each of its colours")
        val kept = f.list(f.a).decks.single()
        assertEquals(PodDeckColours(pod, DraftMode.BOOSTER, kept.submittedAt, listOf(f.a.account.accountId), main, side, cards), kept)
        assertEquals(emptyList<PodDeckColours>(), f.list(f.b).decks, "only hers")
        // Deleted by hand: still kept
        f.send(f.a, "DELETE", "/v1/pods/$pod", PodRequest(id()))
        assertEquals(listOf(kept), f.list(f.a).decks)
    }

    // LOB-288: the migration keeps the decks submitted before it: exactly from the pods still there (each copy's card data, Main
    // copies and drafted basics in the basics as Main, the rest of the pool not, the members then), and from the draft decks of pods
    // gone (Main as Main, Side and Maybe not, basic lands left out; members and mode from the kept draft of that pod, else only the
    // player and no mode); a card's group as the app's
    @Test fun `the migration backfills the decks submitted before it`() {
        FreshDatabase(migrated = false).start().use { db ->
            Flyway.configure().configuration(FoundationMigrations.flyway(db.settings).configuration).target("104").load().migrate()
            fun card(name: String, cost: String, type: String = "Creature — Bear", printing: String = id(), layout: String = "normal",
                parts: List<PrintedPart> = emptyList()) =
                CardDefinition(name, listOf(DefinitionFace("f", name, typeLine = type, manaCost = cost, parts = parts)), printingId = printing,
                    layout = layout)
            val white = card("Dawn Squire", "{1}{W}"); val blue = card("Tide Clerk", "{U}"); val gold = card("Ember Sage", "{R}{G}")
            val split = card("Fire // Ice", "{1}{R}", layout = "split", parts = listOf(PrintedPart("Fire", manaCost = "{1}{R}"),
                PrintedPart("Ice", manaCost = "{1}{U}")))
            val rock = card("Grey Stone", "{2}", type = "Artifact"); val plains = card("Plains", "", type = "Basic Land — Plains")
            val cards = listOf(white, blue, gold, split, rock, plains)
            val alice = UUID.randomUUID(); val bob = UUID.randomUUID(); val carol = UUID.randomUUID()
            val pod = UUID.randomUUID(); val attempt = UUID.randomUUID()
            val gone = UUID.randomUUID(); val goneAttempt = UUID.randomUUID(); val older = UUID.randomUUID()
            fun digest(card: CardDefinition) = DeckJson.digest(card)
            // Alice's pool in the pod: c1 white Main, c2 blue Side, c3 gold Maybe, c4 split Main, c5 a drafted Plains in the basics
            val state = """{"copies":[{"id":"c1","definition":"${digest(white)}"},{"id":"c2","definition":"${digest(blue)}"},
                {"id":"c3","definition":"${digest(gold)}"},{"id":"c4","definition":"${digest(split)}"},{"id":"c5","definition":"${digest(plains)}"},
                {"id":"c9","definition":"${digest(rock)}"}],"pools":{"$alice":["c1","c2","c3","c4","c5"],"$bob":["c9"]}}"""
            val deck = """{"copies":[{"copyId":"c1","category":"MAIN"},{"copyId":"c2","category":"SIDE"},{"copyId":"c3","category":"MAYBE"},
                {"copyId":"c4"}],"basics":{"plains":17},"landed":["c5"]}"""
            db.connection().use { connection ->
                val sql = connection.createStatement()
                for ((n, account) in listOf(alice, bob, carol).withIndex()) sql.execute("INSERT INTO account(id,username,username_key," +
                    "email_delivery,email_key,password_phc) VALUES ('$account','A$n','a$n','a$n@example.invalid','a$n@example.invalid','retained')")
                for (card in cards) sql.execute("INSERT INTO definition VALUES ('${digest(card)}', 1, '${DeckJson.canonical(card).replace("'", "''")}')")
                sql.execute("""INSERT INTO pod (id, name, creator_id, phase, settings, source_name, source_snapshot, draft_attempt_id, draft_state)
                    VALUES ('$pod', 'Still here', '$alice', 'DRAFTED', '{"mode":"WINSTON"}', 'Cube', '[]', '$attempt', '$state')""")
                sql.execute("INSERT INTO pod_member (pod_id, account_id, submitted_deck) VALUES ('$pod', '$alice', '$deck'), ('$pod', '$bob', NULL)")
                // Draft decks of pods gone: one with a kept draft (Bob and a bot with her), one without
                for ((deckId, podId) in listOf(UUID.randomUUID() to gone, UUID.randomUUID() to older)) {
                    sql.execute("INSERT INTO saved_deck (id, account_id, name, draft_pod_id, draft_pod_name) VALUES ('$deckId', '$alice', 'Deck', '$podId', 'Gone')")
                    val entries = listOf(Triple("MAINBOARD", white, 2), Triple("MAINBOARD", plains, 17), Triple("SIDEBOARD", rock, 1),
                        Triple("MAYBEBOARD", gold, 1), Triple("SIDEBOARD", plains, 5))
                    for ((position, entry) in entries.withIndex()) sql.execute("INSERT INTO deck_entry (deck_id, account_id, position, section, " +
                        "quantity, printing_id, name) VALUES ('$deckId', '$alice', $position, '${entry.first}', ${entry.third}, " +
                        "'${entry.second.printingId}', '${entry.second.name}')")
                }
                sql.execute("INSERT INTO draft_record VALUES ('${UUID.randomUUID()}', '$alice', '$gone', '$goneAttempt', now(), " +
                    "'{\"summary\":{\"settings\":{\"mode\":\"ARENA\"}},\"history\":{\"seating\":[\"$alice\",\"${PodBots.id(1)}\",\"$bob\"]}}')")
            }
            Flyway.configure().configuration(FoundationMigrations.flyway(db.settings).configuration).target("106").load().migrate()
            val rows = db.connection().use { connection -> DSL.using(connection, SQLDialect.POSTGRES).fetch(
                "SELECT pod_id, draft_attempt_id, mode, members, main, side FROM pod_deck_colours WHERE account_id = '$alice'") }
                .associate { row -> row.get(0, UUID::class.java) to listOf(row.get(1, UUID::class.java)?.toString(), row.get(2, String::class.java),
                    (row.get(3) as Array<*>).map { it.toString() }.toSet(), (row.get(4) as Array<*>).toList(), (row.get(5) as Array<*>).toList()) }
            // V106's groups: 0 white … 4 green, 5 multicolour, 6 colourless
            fun group(card: CardDefinition) = DraftColours.colours(card).let { if (it.length > 1) 5 else if (it.isEmpty()) 6 else DraftColours.ORDER.indexOf(it) }
            fun groups(vararg pairs: Pair<CardDefinition, Int>) = IntArray(7).also { counts ->
                for ((card, n) in pairs) counts[group(card)] += n }.toList()
            assertEquals(listOf(attempt.toString(), "WINSTON", setOf(alice.toString(), bob.toString()),
                groups(white to 1, split to 1, plains to 1), groups(blue to 1, gold to 1)), rows[pod])
            assertEquals(listOf(0, 1, 5, 5, 6), listOf(white, blue, gold, split, plains).map(::group))
            assertEquals(listOf(goneAttempt.toString(), "ARENA", setOf(alice.toString(), bob.toString()),
                groups(white to 2), groups(rock to 1, gold to 1)), rows[gone])
            val unknown = rows.getValue(older)
            assertEquals(listOf(null, setOf(alice.toString()), groups(white to 2), groups(rock to 1, gold to 1)), unknown.drop(1))
            assertEquals(3, rows.size)
            assertEquals(0, db.connection().use { connection -> DSL.using(connection, SQLDialect.POSTGRES)
                .fetchCount(DSL.table("pod_deck_colours"), DSL.field("account_id").eq(bob)) }, "Bob submitted nothing")

            // LOB-288 (owner, 2026-12-17): V107 counts every kept deck again by colour, a multicoloured card in each of its colours: from
            // its pod still there exactly, else from its draft deck (basic lands left out); a deck with neither left (here one kept by
            // V106 whose pod and draft deck are both gone) keeps its one-colour and colourless counts, its multicoloured cards in cards only
            val orphan = UUID.randomUUID()
            db.connection().use { connection -> connection.createStatement().execute("INSERT INTO pod_deck_colours (account_id, " +
                "draft_attempt_id, pod_id, mode, submitted_at, members, main, side) VALUES ('$alice', '${UUID.randomUUID()}', '$orphan', " +
                "'BOOSTER', now(), '{$alice}', '{1,0,0,0,0,2,3}', '{0,1,0,0,0,0,1}')") }
            FoundationMigrations.migrate(db.settings)
            val recounted = db.connection().use { connection -> DSL.using(connection, SQLDialect.POSTGRES).fetch(
                "SELECT pod_id, main, side, cards FROM pod_deck_colours WHERE account_id = '$alice'") }
                .associate { row -> row.get(0, UUID::class.java) to listOf((row.get(1) as Array<*>).toList(), (row.get(2) as Array<*>).toList(),
                    row.get(3, Int::class.java)) }
            fun colours(vararg pairs: Pair<CardDefinition, Int>) = IntArray(DraftColours.COUNT).also { counts ->
                for ((card, n) in pairs) for (place in DraftColours.places(card)) counts[place] += n }.toList()
            // In the pod: white, the split card (red and blue) and the drafted Plains in Main; blue and the gold card (red and green) not
            assertEquals(listOf(listOf(1, 1, 0, 1, 0, 1), listOf(0, 1, 0, 1, 1, 0), 5), recounted[pod])
            assertEquals(listOf(colours(white to 1, split to 1, plains to 1), colours(blue to 1, gold to 1), 5), recounted[pod])
            assertEquals(listOf(colours(white to 2), colours(rock to 1, gold to 1), 4), recounted[gone])
            assertEquals(listOf(colours(white to 2), colours(rock to 1, gold to 1), 4), recounted[older])
            assertEquals(listOf(listOf(1, 0, 0, 0, 0, 3), listOf(0, 1, 0, 0, 0, 1), 8), recounted[orphan])
            assertEquals(4, recounted.size)
        }
    }
}
