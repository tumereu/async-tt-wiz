package org.asyncttwiz.server.history

import java.time.OffsetDateTime
import java.util.UUID
import org.asyncttwiz.protocol.*
import org.asyncttwiz.server.decks.StoredDefinitions
import org.asyncttwiz.server.generated.tables.PodDeckColours.POD_DECK_COLOURS
import org.jooq.DSLContext

/**
 * LOB-288 (owner, 2026-12-14: "add draft % for different colour cards, based on what gets included in main/side"; 2026-12-17: a
 * multicoloured card in each of its colours): per submitted pod deck, how many of its member's drafted cards of each colour
 * ([DraftColours]) went to Main and how many didn't, and how many were counted, written with the submit. No tie to its pod: it outlives the pod's deletion, by hand or by the cleanup (LOB-182).
 */
internal object PodDeckColourRecords {
    private fun log(message: String) = println("${java.time.Instant.now()} Pod deck colours: $message")

    /**
     * [account] submitted [build] in [pod]'s draft [attempt] ([mode], the pod's [members]) now ([at]): keeps its [pool]'s
     * (copy ids) counts by colour, [copies] giving each copy's card data digest. A deck already kept for that attempt stays.
     */
    fun write(sql: DSLContext, account: UUID, pod: UUID, attempt: UUID, mode: DraftMode, members: List<UUID>, build: PodDeckBuild,
        pool: List<String>, copies: Map<String, String>, at: OffsetDateTime) {
        val definitions = StoredDefinitions.read(sql, pool.mapNotNull(copies::get).toSet()).associate { it.digest to it.definition }
        val unknown = pool.filter { copies[it]?.let(definitions::get) == null }
        val (main, side, cards) = DraftColours.counts(build, pool) { copy -> copies[copy]?.let(definitions::get)?.let(DraftColours::places) }
        val written = sql.insertInto(POD_DECK_COLOURS).set(POD_DECK_COLOURS.ACCOUNT_ID, account)
            .set(POD_DECK_COLOURS.DRAFT_ATTEMPT_ID, attempt).set(POD_DECK_COLOURS.POD_ID, pod).set(POD_DECK_COLOURS.MODE, mode.name)
            .set(POD_DECK_COLOURS.SUBMITTED_AT, at).set(POD_DECK_COLOURS.MEMBERS, members.toTypedArray())
            .set(POD_DECK_COLOURS.MAIN, main.toTypedArray()).set(POD_DECK_COLOURS.SIDE, side.toTypedArray()).set(POD_DECK_COLOURS.CARDS, cards)
            .onConflict(POD_DECK_COLOURS.ACCOUNT_ID, POD_DECK_COLOURS.DRAFT_ATTEMPT_ID).doNothing().execute()
        log("pod $pod (${mode.name.lowercase()}) draft $attempt deck of $account: " + if (written == 0) "already kept" else
            "main $main, side $side (W U B R G C) of $cards counted of ${pool.size} drafted" + if (unknown.isEmpty()) "" else "; ${unknown.size} without stored card data left out")
    }

    /** [viewer]'s submitted pod decks by colour, newest first (GET /v1/history/drafts). */
    fun list(sql: DSLContext, viewer: UUID): List<PodDeckColours> =
        sql.selectFrom(POD_DECK_COLOURS).where(POD_DECK_COLOURS.ACCOUNT_ID.eq(viewer))
            .orderBy(POD_DECK_COLOURS.SUBMITTED_AT.desc(), POD_DECK_COLOURS.DRAFT_ATTEMPT_ID.desc()).fetch().map { row ->
                PodDeckColours(row.podId.toString(), row.mode?.let { mode -> DraftMode.entries.firstOrNull { it.name == mode } },
                    row.submittedAt.toInstant().toString(), row.members.mapNotNull { it?.toString() },
                    row.main.map { it ?: 0 }, row.side.map { it ?: 0 }, row.cards)
            }
}
