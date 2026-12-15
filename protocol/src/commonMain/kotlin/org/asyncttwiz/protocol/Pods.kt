package org.asyncttwiz.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

/** Pod HTTP v1. DraftState is deliberately not part of any response. */
@Serializable enum class PodPhase { SETUP, DRAFTING, DRAFTED }
@Serializable enum class PodAttention { YOUR_PICK, BUILD, NONE }
/** [packsWaiting] is the caller's [PodMember.packsWaiting]. */
@Serializable data class PodSummary(
    val id: String, val name: String, val phase: PodPhase, val creator: AccountIdentity,
    val members: List<AccountIdentity>, val attention: PodAttention, val packsWaiting: Int,
    val updatedAt: String,
    /** The pod's engine; turn-based engines read "Your pick" without a pack count. */
    val mode: DraftMode = DraftMode.BOOSTER,
    /** The other members' messages in the pod's chat the caller hasn't read (DRF-012). */
    val chatUnread: Int = 0,
    /** The caller has submitted their deck (DRF-013: "Deck submitted", also while others still draft, DRF-119). */
    val submitted: Boolean = false,
)
/**
 * DRF-119 (owner, 2026-11-21): why a member's own draft isn't done yet, so Submit stays locked: no more picks or cards can
 * reach a member whose draft is done, whatever the others still draft.
 */
@Serializable sealed interface PodDraftWait {
    /** Picks can still come to them. */
    @Serializable @SerialName("picks") data object Picks : PodDraftWait
    /** No pick is left for them, but a pack's last cards still come to them without a pick (Booster). */
    @Serializable @SerialName("cards") data object Cards : PodDraftWait
    /** Winston and Winchester: a pile can come to them until the last one is taken. */
    @Serializable @SerialName("piles") data object Piles : PodDraftWait
}
/** [mode] and, for a Custom booster, its [passes] (DRF-264), for Arena its [arena] format (DRF-287), tell the invitee the pod's
 * format before they accept. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class PodInvitation(val podId: String, val name: String, val creator: AccountIdentity, val invitedAt: String,
    val mode: DraftMode = DraftMode.BOOSTER,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val passes: List<DraftPass> = emptyList(),
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val arena: ArenaFormat? = null,
    /** DRF-012 (owner, 2026-12-04): what the pod drafts ([PodSource.label]). */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val source: String = "")
/** An Arena pod's format in brief (DRF-287): its number of picks, cards per offer and picks per offer. */
@Serializable data class ArenaFormat(val picks: Int, val cards: Int, val take: Int) {
    companion object { fun of(settings: DraftSettings) = ArenaFormat(settings.packsPerPlayer, settings.cardsPerPack, settings.keep) }
}
@Serializable data class PodList(val pods: List<PodSummary>, val invitations: List<PodInvitation>)
@Serializable enum class PodSourceKind { CUBE, SET }
/** A cube source's [totalCopies] counts the pod's prepared Main (what gets drafted); [maybeCopies] its Maybe. A set
 * source's [packSets] is its pack grid read row by row (DRF-177, [PodPackGrid], normalized: `[setCode]` for one set);
 * [setCode], [setName] and [boosterName] are its first pack's set's, and [boosterKind] is approximate when any of its sets
 * has no booster recipe. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class PodSource(
    val cubeName: String = "", val totalCopies: Long = 0,
    val kind: PodSourceKind = PodSourceKind.CUBE,
    val setCode: String? = null, val setName: String? = null, val boosterKind: SetBoosterKind? = null,
    val boosterName: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val maybeCopies: Long = 0,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val packSets: List<String> = emptyList(),
    /** Arena pods in setup: the cards of each rarity the source holds, for the setup summary (DRF-285). */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val rarities: ArenaCounts? = null,
    /** DRF-312: the pod's bots pick by card ratings (a pod of one set the server's card catalog has ratings for); false
     * for a cube, a draft of several sets or a set without ratings, where bot seats show a warning (DRF-314). */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val botRatings: Boolean = false,
    /** Owner, 2026-12-04: what the pod drafts in words: a cube's name, a set's name, or several sets' names (distinct, in pack
     * order) joined with ", ". */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val label: String = "",
    /** Owner, 2026-12-04 (Pod info): the name of each of [packSets]' sets, in the same order. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val packSetNames: List<String> = emptyList(),
)
/** Boards/log of the grids the caller has seen, plus only the caller's pool and pickable grids. */
@Serializable data class PodGridView(val publicView: GridPublicView, val mine: GridPrivateView)
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class PodMember(
    /**
     * packsWaiting: picks the member can make in a row if nobody else does anything (DraftEngine/GridEngine
     * consecutivePicks): their queue plus next-round packs (GRID: grids) they would open themselves. Positive exactly
     * when their queue is not empty.
     */
    val account: AccountIdentity, val packsWaiting: Int = 0, val picksMade: Int = 0,
    /** Their own draft is done (DRF-119: no more picks or cards can reach them), and their deck isn't submitted yet. */
    val building: Boolean = false, val submitted: Boolean = false,
    val picking: Boolean = false,
    /** A bot seat ([PodBots]): listed once the draft has started; it only drafts, never builds or plays. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val bot: Boolean = false,
)
@Serializable data class PodDetail(
    val id: String, val name: String, val phase: PodPhase, val creator: AccountIdentity,
    val settings: DraftSettings, val source: PodSource,
    /** SET sources have unlimited supply, represented by available == Long.MAX_VALUE. */
    val supply: DraftSupply,
    /** The members, then (once a draft has started) its bot seats in number order ([PodMember.bot]). */
    val members: List<PodMember>, val pendingInvitations: List<AccountIdentity>,
    val draftAttemptId: String? = null, val draft: DraftPrivateView? = null,
    val build: PodDeckBuild? = null, val submitted: Boolean = false,
    val deck: PodDeckBuild? = null, val definitions: List<SubmittedDefinition> = emptyList(),
    val updatedAt: String, val grid: PodGridView? = null,
    /** Caller-only; never included in member projections or shared game state. */
    val deckName: String = "$name deck",
    /** Setup only: the server starts the draft when the last pending invitation is accepted. */
    val autoStart: Boolean = false,
    /** Creator-only: why auto-start last switched itself off, until it is armed again or the draft starts. */
    val autoStartOff: PodAutoStartOff? = null,
    /** Caller-only notes for the current draft attempt; null until first saved. */
    val notes: PodDeckNotes? = null,
    /** Rochester, Rotisserie, Winston, Winchester and Sealed: what the caller may see of the draft. */
    val limited: LimitedView? = null,
    /** Caller-only: the definition chosen as this deck's cover (DRF-166); null until chosen. */
    val deckCover: String? = null,
    /** Caller-only, while the pod drafts: why the caller's own draft isn't done yet (DRF-119); null once it is. */
    val draftWait: PodDraftWait? = null,
    /** Caller-only, while the pod drafts: their saved unconfirmed Grid, Rochester, Rotisserie or Winchester choice (DRF-069). */
    val draftChoice: DraftChoice? = null,
    /** DRF-342 (owner, 2026-12-14): the pod's match length, best of 1, 3 or 5 ([BestOf]), chosen when the pod is made. */
    val bestOf: Int = BestOf.DEFAULT,
)
/** A member's private deck notes and tally counters (W, U, B, R, G, C, gold, neutral) for one draft attempt. */
@Serializable data class PodDeckNotes(val text: String = "", val counters: List<Int> = List(COUNTERS) { 0 }) {
    val valid: Boolean get() = text.length <= MAX_TEXT && DeckValidation.text(text) &&
        text.none { it.isISOControl() && it != '\n' } && counters.size == COUNTERS && counters.all { it in 0..MAX_COUNTER }
    companion object { const val MAX_TEXT = 2000; const val COUNTERS = 8; const val MAX_COUNTER = 99 }
}
/** reason is "declined" (account = who declined) or the start error code that prevented the automatic start. */
@Serializable data class PodAutoStartOff(val reason: String, val account: AccountIdentity? = null)
/** POST /v1/pods: exactly one of cubeId/setCode/packSets is required. [setCode]: a draft set the server builds the packs
 * of from its card catalog (DRF-169), for every pack. [packSets]: the pack grid read row by
 * row (DRF-177, [PodPackGrid]), each pack's set by its code; every set must be draftable. GET /v1/pods returns PodList,
 * GET /v1/pods/{id} returns PodDetail. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class CreatePod(val requestId: String, val name: String, val cubeId: String? = null,
    val mode: DraftMode = DraftMode.BOOSTER,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val settings: DraftSettings? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val setCode: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val packSets: List<String>? = null,
    /** DRF-342 (owner, 2026-12-14): the pod's match length ([BestOf.CHOICES]); fixed once the pod is made. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val bestOf: Int = BestOf.DEFAULT)
/** PUT /v1/pods/{id}. Omitted fields are unchanged; settings replace the complete settings object (a set pod's pack grid
 * is then resized to them). At most one of cubeId/setCode/packSets may be supplied, replacing the entire source snapshot
 * in setup. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class UpdatePod(val requestId: String, val name: String? = null, val cubeId: String? = null,
    val settings: DraftSettings? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val setCode: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val packSets: List<String>? = null)
/** POST /v1/pods/{id}/invitations. */
@Serializable data class InviteToPod(val requestId: String, val accountId: String)
/** POST /v1/pods/{id}/invitations/cancel (DRF-307) and /v1/pods/{id}/members/remove (DRF-308): the creator, in setup,
 * cancels [accountId]'s pending invitation or removes that member (never the creator). */
@Serializable data class PodAccountRequest(val requestId: String, val accountId: String)
/** POST /v1/pods/{id}/{start,accept,decline,leave}; DELETE /v1/pods/{id} destroys.
 * Leave is membership-scoped, even while drafting: it cancels whichever draft is current. */
@Serializable data class PodRequest(val requestId: String)
/** POST /v1/pods/{id}/auto-start (creator, setup). Arming needs a pending invitation and members plus invitations within
 * the engine's player limit (409 too_many_players); settings edits keep it armed unless they put the pod over the new
 * engine's limit. A decline, going over the limit, or a start failure at the last acceptance switches it off and
 * notifies the creator. */
@Serializable data class SetPodAutoStart(val requestId: String, val enabled: Boolean)
/** POST /v1/pods/{id}/cancel (and submit, see [SubmitPodDeck]). The attempt must still be current, including on retries. */
@Serializable data class PodDraftRequest(val requestId: String, val draftAttemptId: String)
/** POST /v1/pods/{id}/submit. The server gives the submitter's draft deck its basics from its catalog (LOB-052). */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class SubmitPodDeck(val requestId: String, val draftAttemptId: String)
/** POST /v1/pods/{id}/pick. Counts and ownership are checked by the server engine. */
@Serializable data class PickPod(val requestId: String, val draftAttemptId: String, val packId: String, val keep: List<String>, val burn: List<String> = emptyList(), val librarians: List<String> = emptyList())
/** PUT /v1/pods/{id}/draft/marks. Saves the caller's marks for their current head pack only (409 otherwise); latest wins.
 * Not request-identified: the marks are local intent, cleared when that pack is picked, and the pick is validated as before. */
@Serializable data class SetPodDraftMarks(val draftAttemptId: String, val packId: String, val keeps: List<String> = emptyList(),
    val burns: List<String> = emptyList(), val librarians: List<String> = emptyList())
/** PUT /v1/pods/{id}/build/notes. Caller-private, allowed while the attempt is current (also after submitting).
 * Not request-identified: latest wins, like draft marks. */
@Serializable data class SetPodDeckNotes(val draftAttemptId: String, val notes: PodDeckNotes)
/** POST /v1/pods/{id}/grid/select; index is zero-based (0..2). */
@Serializable data class SelectPodGrid(val requestId: String, val draftAttemptId: String, val gridId: String,
    val line: GridLineType, val index: Int)
/** POST /v1/pods/{id}/turn: a Rochester, Rotisserie, Winston or Winchester move ([LimitedMove] without the player). */
@Serializable data class PodTurn(val requestId: String, val draftAttemptId: String, val action: LimitedAction, val turn: Int,
    val card: String? = null, val packId: String? = null, val pile: Int? = null, val table: Int = 0)
/** GET /v1/pods/{id}/draft/history: the caller's Booster, Glimpse or Arena picks in order (DRF-165), the definitions of their
 * cards, and the draft's [seating] (account ids in seat order, DRF-043): a round's packs pass to the next seat, or the
 * previous one ([DraftEngine.direction]). */
@Serializable data class PodDraftHistory(val picks: List<DraftHistoryPick>, val definitions: List<SubmittedDefinition> = emptyList(),
    val seating: List<String> = emptyList())
/**
 * One of the drafts the server keeps for a player's Stats (LOB-279): a draft with card ratings (DRF-315) of any mode with
 * picks (Booster, Glimpse, Custom booster, Arena, Winston, Winchester, Grid, Rochester or Rotisserie), kept from when their
 * own draft was done, whatever later becomes of its pod. [podId] is the pod's, which may be gone; [finishedAt] (ISO-8601)
 * when their own draft was done; [players] the seating's people and bots, as they are named now.
 */
@Serializable data class DraftRecordSummary(val id: String, val podId: String, val podName: String, val source: PodSource,
    val settings: DraftSettings, val finishedAt: String, val players: List<AccountIdentity> = emptyList())
/** GET /v1/history/drafts: the caller's kept drafts (LOB-279), newest first, at most [DraftRecords.KEPT], and every pod deck they
 * submitted by colour ([decks], LOB-286, newest first). */
@Serializable data class DraftRecordList(val drafts: List<DraftRecordSummary>, val decks: List<PodDeckColours> = emptyList())
/** One take of a kept Winston, Winchester, Grid, Rochester or Rotisserie draft as its drafter's Picks showed it (DRF-160):
 * [player]'s cards of the take, in order, a card the drafter never saw null (a card back). */
@Serializable data class DraftRecordTake(val player: String, val cards: List<DraftCopy?>)
/**
 * GET /v1/history/drafts/{id}: one kept draft (LOB-279): its draft history as the pod's own read gave it (Booster, Glimpse,
 * Custom booster and Arena: [PodDraftHistory.picks]; the others: no picks, only the seating), and for Winston, Winchester,
 * Grid, Rochester and Rotisserie every take as its Picks showed it ([takes], oldest first: to the draft's end while the pod
 * was there) and each of the drafter's own picks with what they could choose from then ([review], in order, DRF-333;
 * Rotisserie: with its whole face-up [pool]). [PodDraftHistory.definitions] has the cards of all of them.
 */
@Serializable data class DraftRecord(val summary: DraftRecordSummary, val history: PodDraftHistory,
    val takes: List<DraftRecordTake> = emptyList(), val review: List<DraftReviewPick> = emptyList(),
    val pool: List<DraftCopy> = emptyList())
/** LOB-279: the drafts kept per player. */
object DraftRecords { const val KEPT = 20 }
/** PUT /v1/pods/{id}/rotisserie/queue: the caller's whole Rotisserie pick queue, in order (DRF-164); empty empties it. */
@Serializable data class PodPickQueue(val requestId: String, val draftAttemptId: String, val cards: List<String>)
/** PUT /v1/pods/{id}/rotisserie/seen: the caller has seen the first [picks] picks of the Rotisserie draft (DRF-239); the
 * server keeps the largest it was told (at most the picks so far) and answers [PodAcknowledged]. */
@Serializable data class SeePodPicks(val picks: Int)
/** PUT /v1/pods/{id}/build/move. */
@Serializable data class MovePodCopy(val requestId: String, val draftAttemptId: String, val copyId: String, val category: PodDeckCategory)
/** PUT /v1/pods/{id}/build/basics. [side] sets the Side lands instead of Main. */
@Serializable data class SetPodBasics(val requestId: String, val draftAttemptId: String, val basics: PodDeckBasics,
    val side: Boolean = false)
/** PUT /v1/pods/{id}/build/name. Changes only the caller's private deck name. */
@Serializable data class SetPodDeckName(val requestId: String, val draftAttemptId: String, val name: String)
/** PUT /v1/pods/{id}/build/cover. Changes only the caller's private deck cover: [definition] must be among their
 * [PodDeckRules.coverChoices] (DRF-166). */
@Serializable data class SetPodDeckCover(val requestId: String, val draftAttemptId: String, val definition: String)
/** PUT /v1/pods/{id}/games/{gameId}/deck (DRF-039, owner 2026-11-23): in the lobby of a game a cancelled draft orphaned from pod {id},
 * the caller's own deck of that game alone gets [name] (1–120 characters) and/or the cover [cover] (a card of its Main or Side). */
@Serializable data class SetPodGameDeck(val requestId: String, val name: String? = null, val cover: String? = null)
/** GET /v1/pods/{id}/cube (creator): the pod's prepared cube, Main (drafted) and Maybe (not drafted). The saved cube
 * is never changed by preparing. */
@Serializable data class PodCube(val cubeName: String, val entries: List<PodCubeEntry>)
/** One card of a pod's prepared cube: [definition] is the card data the pod keeps (its digest, what moves name); the phone
 * shows it from its own card records by [printingId] (owner 2026-11-10), or by [name] alone without one. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable data class PodCubeEntry(val definition: String, val printingId: String?, val name: String, val quantity: Int,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val section: SavedDeckSection = SavedDeckSection.MAINBOARD)
/** PUT /v1/pods/{id}/cube/move (creator, setup, cube source): moves [quantity] copies of [definition] from [from] to the
 * other section (Main ↔ Maybe) of this pod's prepared cube. Answers the updated [PodCube]. */
@Serializable data class MovePodCubeCards(val requestId: String, val definition: String, val from: SavedDeckSection, val quantity: Int = 1)
@Serializable data class PodAcknowledged(val podId: String)
@Serializable data class PodError(val code: String)
