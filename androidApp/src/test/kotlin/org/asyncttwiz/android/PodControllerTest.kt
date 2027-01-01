package org.asyncttwiz.android

import org.asyncttwiz.protocol.*
import org.asyncttwiz.storage.*
import org.junit.Test
import java.util.UUID
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import kotlin.test.*

class PodControllerTest {
    private val self = AccountIdentity(UUID.randomUUID().toString(), "Alice")
    private val other = AccountIdentity(UUID.randomUUID().toString(), "Bob")
    private val id = UUID.randomUUID().toString()
    private val attempt = UUID.randomUUID().toString()
    private val cube = CubeSummary(UUID.randomUUID().toString(), "Cube", "1", "2026-10-26T00:00:00Z", "2026-10-26T00:00:00Z", 540)
    private val card = CardDefinition("Card", listOf(DefinitionFace(UUID.randomUUID().toString(), "Card")))
    private val definition = SubmittedDefinition(DeckJson.digest(card), card)
    private val copy = DraftCopy("copy", definition.digest)
    private val head = DraftPrivatePack("pack", 1, listOf(copy, copy.copy(id = "burn")))
    private val nextPack = head.copy(id = "next", cards = head.cards.map { it.copy(id = "next-${it.id}") })
    private fun detail(phase: PodPhase = PodPhase.DRAFTING) = PodDetail(id, "Pod", phase, self,
        DraftSettings(), PodSource("Cube", 540), DraftSupply(90, 540), listOf(PodMember(self, 2), PodMember(other)), emptyList(),
        if (phase == PodPhase.SETUP) null else attempt,
        if (phase == PodPhase.SETUP) null else DraftPrivateView(self.accountId, head, 1, listOf(copy), listOf(nextPack)),
        if (phase == PodPhase.SETUP) null else PodDeckBuild(listOf(PodDeckCopy(copy.id))),
        definitions = listOf(definition), updatedAt = "2026-10-26T00:00:00Z",
        // DRF-119: a pack waits for this member, so their own draft is not done
        draftWait = if (phase == PodPhase.DRAFTING) PodDraftWait.Picks else null)
    private fun summary(detail: PodDetail, attention: PodAttention = PodAttention.YOUR_PICK) = PodSummary(detail.id,
        detail.name, detail.phase, detail.creator, detail.members.map { it.account }, attention, 2, detail.updatedAt)

    private class Worker : AbstractExecutorService() {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.add(command) }
        fun one() { tasks.removeFirst().run() }
        fun drain() { while (tasks.isNotEmpty()) one() }
        override fun shutdown() = Unit
        override fun shutdownNow() = mutableListOf<Runnable>()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = false
    }
    private inner class Api : Pods {
        var saved = detail()
        var listed: PodList? = null
        val calls = mutableListOf<Pair<String, Any>>()
        var reads = 0
        val readIds = mutableListOf<String>()
        var secondPod: PodDetail? = null
        var missing = false
        var failMoves = false
        var failName = false
        var failSourceWrites = false
        var updateFailure: String? = null
        var gridFailure: String? = null
        var pickFailure: String? = null
        var marksFailure: String? = null
        var afterRead: () -> Unit = {}
        var readFailure: String? = null
        override suspend fun list(token: String) = readFailure?.let { throw PodFailure(it) } ?: listed ?: PodList(if (missing) emptyList() else listOf(summary(saved)), emptyList())
        override suspend fun detail(token: String, id: String): PodDetail {
            reads++; readIds += id; if (missing) throw PodFailure("not_found"); readFailure?.let { throw PodFailure(it) }; afterRead()
            return secondPod?.takeIf { it.id == id } ?: saved
        }
        override suspend fun create(token: String, input: CreatePod): PodDetail {
            calls += "create" to input
            if (failSourceWrites) throw PodFailure("network")
            saved = detail(PodPhase.SETUP).copy(name = input.name, settings = input.settings ?: podModeSettings(input.mode, DraftSettings()),
                source = input.packSets?.let(::gridSource) ?: input.setCode?.let { PodSetChoice(it, "Test set").podSource() } ?: PodSource("Cube", 540))
            return saved
        }
        override suspend fun update(token: String, id: String, input: UpdatePod): PodDetail {
            calls += "update" to input
            updateFailure?.let { throw PodFailure(it) }
            if (failSourceWrites) throw PodFailure("network")
            saved = saved.copy(name = input.name ?: saved.name, settings = input.settings ?: saved.settings,
                source = input.packSets?.let(::gridSource) ?: input.setCode?.let { PodSetChoice(it, "Test set").podSource() } ?: saved.source)
            return saved
        }
        override suspend fun invite(token: String, id: String, input: InviteToPod): PodDetail { calls += "invite" to input; return saved }
        var leavingFailure: String? = null
        override suspend fun cancelInvitation(token: String, id: String, input: PodAccountRequest): PodDetail {
            calls += "cancelInvitation" to input
            leavingFailure?.let { throw PodFailure(it) }
            saved = saved.copy(pendingInvitations = saved.pendingInvitations.filterNot { it.accountId == input.accountId }); return saved
        }
        override suspend fun removeMember(token: String, id: String, input: PodAccountRequest): PodDetail {
            calls += "removeMember" to input
            leavingFailure?.let { throw PodFailure(it) }
            saved = saved.copy(members = saved.members.filterNot { it.account.accountId == input.accountId }); return saved
        }
        override suspend fun accept(token: String, id: String, input: PodRequest): PodDetail { calls += "accept" to input; return saved }
        override suspend fun decline(token: String, id: String, input: PodRequest): PodAcknowledged { calls += "decline" to input; return PodAcknowledged(id) }
        override suspend fun start(token: String, id: String, input: PodRequest): PodDetail { calls += "start" to input; saved = detail(); return saved }
        override suspend fun autoStart(token: String, id: String, input: SetPodAutoStart): PodDetail {
            calls += "autoStart" to input; saved = saved.copy(autoStart = input.enabled, autoStartOff = null); return saved
        }
        override suspend fun pick(token: String, id: String, input: PickPod): PodDetail {
            calls += "pick" to input
            pickFailure?.let { throw PodFailure(it) }
            val draft = saved.draft!!
            check(input.packId == draft.head!!.id)
            val kept = (draft.head!!.cards + draft.pool.filter { it.id in input.librarians }).filter { it.id in input.keep }
            val pool = draft.pool.filterNot { it.id in input.librarians } + kept
            saved = saved.copy(draft = draft.copy(head = draft.queuedPacks.firstOrNull(),
                queuedPacks = draft.queuedPacks.drop(1), packsBehind = (draft.packsBehind - 1).coerceAtLeast(0), pool = pool),
                build = PodDeckRules.withDraftPool(saved.build!!, pool.map { it.id }))
            return saved
        }
        override suspend fun gridSelect(token: String, id: String, input: SelectPodGrid): PodDetail {
            calls += "grid" to input
            gridFailure?.let { throw PodFailure(it) }
            saved = saved.copy(grid = saved.grid!!.copy(mine = saved.grid!!.mine.copy(headGridId = null)))
            return saved
        }
        override suspend fun move(token: String, id: String, input: MovePodCopy): PodDetail {
            calls += "move" to input
            if (failMoves) throw PodFailure("network")
            saved = saved.copy(build = saved.build!!.copy(copies = saved.build!!.copies.map { if (it.copyId == input.copyId) it.copy(category = input.category) else it }))
            return saved
        }
        override suspend fun basics(token: String, id: String, input: SetPodBasics): PodDetail {
            calls += "basics" to input; saved = saved.copy(build = saved.build!!.copy(basics = input.basics)); return saved
        }
        override suspend fun deckName(token: String, id: String, input: SetPodDeckName): PodDetail {
            calls += "name" to input
            if (failName) throw PodFailure("invalid_name")
            saved = saved.copy(deckName = input.name); return saved
        }
        override suspend fun deckCover(token: String, id: String, input: SetPodDeckCover): PodDetail {
            calls += "cover" to input
            if (failName) throw PodFailure("invalid_cover")
            saved = saved.copy(deckCover = input.definition); return saved
        }
        override suspend fun submit(token: String, id: String, input: SubmitPodDeck): PodDetail { calls += "submit" to input; saved = saved.copy(submitted = true); return saved }
        override suspend fun cancel(token: String, id: String, input: PodDraftRequest): PodDetail { calls += "cancel" to input; saved = detail(PodPhase.SETUP); return saved }
        override suspend fun leave(token: String, id: String, input: PodRequest): PodAcknowledged { calls += "leave" to input; missing = true; return PodAcknowledged(id) }
        override suspend fun destroy(token: String, id: String, input: PodRequest): PodAcknowledged { calls += "destroy" to input; missing = true; return PodAcknowledged(id) }
        override suspend fun marks(token: String, id: String, input: SetPodDraftMarks): PodAcknowledged {
            calls += "marks" to input
            marksFailure?.let { throw PodFailure(it) }
            return PodAcknowledged(id)
        }
        var choiceFailure: String? = null
        override suspend fun choice(token: String, id: String, input: SetPodDraftChoice): PodAcknowledged {
            calls += "choice" to input
            choiceFailure?.let { throw PodFailure(it) }
            return PodAcknowledged(id)
        }
        override suspend fun turn(token: String, id: String, input: PodTurn): PodDetail {
            calls += "turn" to input
            saved = saved.copy(limited = saved.limited!!.copy(turn = saved.limited!!.turn + 1, currentPlayer = other.accountId))
            return saved
        }
        var notesFailure: String? = null
        override suspend fun notes(token: String, id: String, input: SetPodDeckNotes): PodAcknowledged {
            calls += "notes" to input
            notesFailure?.let { throw PodFailure(it) }
            return PodAcknowledged(id)
        }
        val presets = mutableListOf<PodPreset>()
        /** Thrown once by the next preset change. */
        var presetFailure: String? = null
        override suspend fun presets(token: String) = PodPresetList(presets.sortedBy { PodPresetValidation.key(it.name) })
        override suspend fun savePreset(token: String, input: SavePodPreset): PodPreset {
            calls += "savePreset" to input
            presetFailure?.let { presetFailure = null; throw PodFailure(it) }
            val existing = presets.firstOrNull { PodPresetValidation.key(it.name) == PodPresetValidation.key(input.name) }
            if (existing != null && !input.overwrite) throw PodFailure("preset_exists")
            val preset = PodPreset(existing?.id ?: UUID.randomUUID().toString(), input.name, input.settings, input.cubeId,
                if (input.cubeId == cube.id) cube.name else null, input.cubeId != null && input.cubeId != cube.id,
                input.setCode, input.setName, "2026-10-30T00:00:00Z", input.packSets)
            presets.removeAll { it.id == preset.id }; presets += preset
            return preset
        }
        override suspend fun renamePreset(token: String, id: String, input: RenamePodPreset): PodPreset {
            calls += "renamePreset" to input
            presetFailure?.let { presetFailure = null; throw PodFailure(it) }
            val preset = presets.firstOrNull { it.id == id }?.copy(name = input.name) ?: throw PodFailure("not_found")
            presets.replaceAll { if (it.id == id) preset else it }
            return preset
        }
        override suspend fun deletePreset(token: String, id: String): PodPresetDeleted {
            calls += "deletePreset" to id
            presetFailure?.let { presetFailure = null; throw PodFailure(it) }
            if (!presets.removeAll { it.id == id }) throw PodFailure("not_found")
            return PodPresetDeleted(id)
        }
        override fun close() = Unit
    }
    // SYS-020
    @Test fun automaticRefreshFailuresStayQuietForThirtySeconds(): Unit = Fixture().use { f ->
        f.open()
        f.api.readFailure = "network"
        f.controller.refresh(); f.deliver()
        assertNull(f.controller.state.error); assertFalse(f.controller.state.unreachable)
        assertNotNull(f.controller.state.detail)
        f.now += 29_000; f.controller.refresh(); f.deliver()
        assertFalse(f.controller.state.unreachable)
        f.now += 1_000; f.controller.refresh(); f.deliver()
        assertTrue(f.controller.state.unreachable); assertNull(f.controller.state.error)
        f.api.readFailure = null; f.controller.refresh(); f.deliver()
        assertFalse(f.controller.state.unreachable)
        // The outage clock restarts after a success.
        f.api.readFailure = "network"; f.now += 60_000; f.controller.refresh(); f.deliver()
        assertFalse(f.controller.state.unreachable)
    }

    // SYS-021, SYS-022
    @Test fun requestedRefreshAndFirstLoadReportFailures(): Unit = Fixture().use { f ->
        f.api.readFailure = "network"
        f.open()
        // Nothing shown yet: the read keeps retrying for about ten seconds before reporting.
        assertEquals(firstLoadRetryDelays, f.waits)
        assertNull(f.controller.state.detail); assertNotNull(f.controller.state.error)
        f.api.readFailure = null; f.controller.refresh(requested = true); f.deliver()
        assertNotNull(f.controller.state.detail); assertNull(f.controller.state.error)
        f.api.readFailure = "network"; f.waits.clear()
        f.controller.refresh(requested = true); f.deliver()
        assertEquals(quickRetryDelays, f.waits)
        assertNotNull(f.controller.state.error)
    }

    // DRF-166: shown at once and undone when the server refuses it, as the name is
    @Test fun coverEditsPredictImmediatelyAndRevertOnRejection(): Unit = Fixture().use { f ->
        f.open()
        f.controller.deckCover("chosen")
        assertEquals("chosen", f.controller.state.detail!!.deckCover)
        f.deliver()
        assertEquals("chosen", f.controller.state.detail!!.deckCover)
        assertEquals("chosen", (f.api.calls.single { it.first == "cover" }.second as SetPodDeckCover).definition)
        f.api.failName = true
        f.controller.deckCover("refused")
        assertEquals("refused", f.controller.state.detail!!.deckCover)
        f.deliver()
        assertEquals("chosen", f.controller.state.detail!!.deckCover)
    }

    @Test fun nameEditsPredictImmediatelyAndRevertOnRejection(): Unit = Fixture().use { f ->
        f.open()
        f.controller.deckName("My private deck")
        assertEquals("My private deck", f.controller.state.detail!!.deckName)
        assertTrue(f.api.calls.isEmpty())
        f.deliver()
        assertEquals("My private deck", f.controller.state.detail!!.deckName)
        f.api.failName = true
        f.controller.deckName("Rejected name")
        assertEquals("Rejected name", f.controller.state.detail!!.deckName)
        f.deliver()
        assertEquals("My private deck", f.controller.state.detail!!.deckName)
        assertNotNull(f.controller.state.error)
    }

    @Test fun librarianExchangePredictsOneAtomicRequestAndRejectionRestoresOwnership(): Unit = Fixture().use { f ->
        val librarian = copy.copy(id = "librarian", librarian = true)
        val pack = head.copy(cards = List(5) { copy.copy(id = "pick-$it") })
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(head = pack, pool = listOf(librarian)),
            build = PodDeckBuild(listOf(PodDeckCopy(librarian.id, PodDeckCategory.SIDE))))
        f.open()
        val keep = pack.cards.take(2).map { it.id }
        f.api.pickFailure = "invalid_librarians"
        f.controller.pick(keep, emptyList(), listOf(librarian.id))
        assertEquals(keep, f.controller.state.detail!!.draft!!.pool.map { it.id })
        assertEquals(keep, f.controller.state.detail!!.build!!.copies.map { it.copyId })
        assertEquals(nextPack, f.controller.state.detail!!.draft!!.head)
        assertTrue(f.api.calls.isEmpty())
        f.deliver()
        assertEquals(pack, f.controller.state.detail!!.draft!!.head)
        assertEquals(listOf(librarian), f.controller.state.detail!!.draft!!.pool)
        assertEquals(PodDeckCategory.SIDE, f.controller.state.detail!!.build!!.copies.single().category)
        assertEquals(1, f.api.calls.size)
        assertEquals(listOf(librarian.id), (f.api.calls.single().second as PickPod).librarians)
        assertEquals("Pick rejected.", f.controller.state.error)
    }

    // DRF-051 (owner 2026-11-10: card data from the server's catalog): the phone asks for Librarians; the server supplies
    // the Cogwork Librarian's card data
    @Test fun librariansGoWithoutCardDataForCreateAndSettingsUpdates() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver()
        f.controller.newSettings { it.copy(librarians = 2) }
        f.controller.create()
        assertEquals(2, f.controller.state.creating!!.settings.librarians)
        f.deliver()
        val created = f.api.calls.single { it.first == "create" }.second as CreatePod
        assertEquals(2, created.settings!!.librarians); assertNull(created.settings!!.librarianDefinition)
        f.controller.editSettings { it.copy(librarians = 3) }; f.controller.flushSetup()
        assertEquals(3, f.controller.state.detail!!.settings.librarians)
        f.deliver()
        val updated = f.api.calls.single { it.first == "update" }.second as UpdatePod
        assertEquals(3, updated.settings!!.librarians); assertNull(updated.settings!!.librarianDefinition)
    }

    // DRF-077
    @Test fun submissionPredictsWithoutBlockingEarlierBuildEditsAndDefaultsToGamesOnReopen() = Fixture(PodPhase.DRAFTED).use { f ->
        f.open()
        assertEquals(PodTab.BUILD, f.controller.state.tab)
        f.controller.adjustBasic(0, 40)
        f.controller.submit()
        assertTrue(f.controller.state.detail!!.submitted)
        assertEquals(PodTab.GAMES, f.controller.state.tab)
        f.deliver()
        assertEquals(listOf("basics", "submit"), f.api.calls.map { it.first })
        f.controller.open(id); f.deliver()
        assertEquals(PodTab.GAMES, f.controller.state.tab)
    }

    // DRF-137: a challenge that waits for your deck opens its pod in the Games tab, though you are still building; a tab the
    // pod's phase hasn't got gives the usual one
    @Test fun openingWithATabShowsItOnceThePodLoads() {
        Fixture(PodPhase.DRAFTED).use { f ->
            f.controller.open(id, PodTab.GAMES); f.deliver()
            assertFalse(f.controller.state.detail!!.submitted)
            assertEquals(PodTab.GAMES, f.controller.state.tab)
            f.controller.tab(PodTab.BUILD); f.controller.refresh(); f.deliver()
            assertEquals(PodTab.BUILD, f.controller.state.tab, "asked once, at opening")
        }
        // DRF-076, DRF-122 (owner, 2026-11-21): a member still drafting has no Games tab yet, so a challenge's notice opens the
        // pod on Draft; a tab the phase hasn't got (Draft after the draft) gives the usual one
        Fixture(PodPhase.DRAFTING).use { f ->
            f.controller.open(id, PodTab.GAMES); f.deliver()
            assertEquals(PodTab.DRAFT, f.controller.state.tab)
        }
        Fixture(PodPhase.DRAFTED).use { f ->
            f.controller.open(id, PodTab.DRAFT); f.deliver()
            assertEquals(PodTab.BUILD, f.controller.state.tab)
        }
    }

    // LOB-052, LOB-055, LOB-210: the server gives the draft deck its basics; a submission sends no card data
    @Test fun submissionSendsNoCardData() = Fixture(PodPhase.DRAFTED).use { f ->
        f.open(); f.controller.submit(); f.deliver()
        val input = f.api.calls.single { it.first == "submit" }.second as SubmitPodDeck
        assertEquals(SubmitPodDeck(input.requestId, f.controller.state.detail!!.draftAttemptId!!), input)
    }

    // DRF-069
    @Test fun marksSurviveTabSwitchesAndSaveDebouncedLatestWinsOffThePickQueue(): Unit = Fixture().use { f ->
        f.open()
        val pack = f.controller.state.detail!!.draft!!.head!!
        f.controller.mark(pack, PodPickMarks(keeps = listOf("burn")))
        f.controller.mark(pack, PodPickMarks(keeps = listOf(copy.id), burns = listOf("burn")))
        assertEquals(PodPickMarks(pack.id, listOf(copy.id), listOf("burn")), f.controller.marks(pack))
        assertEquals(listOf(PodMarksDelayMillis), f.timers.map { it.first }) // the earlier change was coalesced
        assertTrue(f.worker.tasks.isEmpty() && f.api.calls.isEmpty())
        f.controller.tab(PodTab.BUILD); f.controller.tab(PodTab.DRAFT); f.controller.refresh(); f.deliver()
        assertEquals(PodPickMarks(pack.id, listOf(copy.id), listOf("burn")), f.controller.marks(pack))
        f.fire()
        assertEquals(listOf(SetPodDraftMarks(attempt, pack.id, listOf(copy.id), listOf("burn"))),
            f.api.calls.filter { it.first == "marks" }.map { it.second })
        // Only the head can be marked.
        f.controller.mark(nextPack, PodPickMarks(keeps = listOf("next-copy")))
        assertTrue(f.timers.isEmpty())
        assertEquals(PodPickMarks(nextPack.id), f.controller.marks(nextPack))
    }

    @Test fun aPickSupersedesUnsentMarksAndDropsTheirPack(): Unit = Fixture().use { f ->
        f.open()
        val pack = f.controller.state.detail!!.draft!!.head!!
        f.controller.mark(pack, PodPickMarks(keeps = listOf(copy.id)))
        f.controller.pick(listOf(copy.id), emptyList())
        f.fire() // the debounce fires after the confirm: nothing is sent for the picked pack
        f.deliver()
        assertEquals(listOf("pick"), f.api.calls.map { it.first })
        assertEquals(nextPack.id, f.controller.state.detail!!.draft!!.head!!.id)
        assertEquals(PodPickMarks(pack.id), f.controller.marks(pack))
        // A refused marks write (e.g. a pack picked meanwhile) is dropped quietly.
        f.api.marksFailure = "not_head_of_queue"
        f.controller.mark(nextPack, PodPickMarks(keeps = listOf("next-copy")))
        f.fire(); f.deliver()
        assertNull(f.controller.state.error)
        assertTrue(f.timers.isEmpty())
    }

    // DRF-106
    @Test fun buildUndoRevertsMovesAndBasicTapsInReverseAsOrdinaryEditsDuringTheDraft(): Unit = Fixture().use { f ->
        f.open()
        assertFalse(f.controller.canUndoBuild); assertNull(f.controller.undoBuild())
        f.controller.move("copy", PodDeckCategory.SIDE)
        f.controller.adjustBasic(0, 1); f.controller.adjustBasic(0, 1)
        f.controller.move("copy", PodDeckCategory.SIDE) // no change, no step
        f.controller.tab(PodTab.STATS); f.controller.tab(PodTab.BUILD)
        assertTrue(f.controller.canUndoBuild)
        assertNull(f.controller.undoBuild()); assertEquals(1, f.controller.state.detail!!.build!!.basics.plains)
        assertNull(f.controller.undoBuild()); assertEquals(0, f.controller.state.detail!!.build!!.basics.plains)
        assertEquals("copy" to PodDeckCategory.MAIN, f.controller.undoBuild())
        assertEquals(PodDeckCategory.MAIN, f.controller.state.detail!!.build!!.copies.single().category)
        assertFalse(f.controller.canUndoBuild); assertNull(f.controller.undoBuild())
        f.deliver()
        assertEquals(listOf(PodDeckCategory.SIDE, PodDeckCategory.SIDE, PodDeckCategory.MAIN),
            f.api.calls.filter { it.first == "move" }.map { (it.second as MovePodCopy).category })
        assertEquals(listOf(1, 2, 1, 0), f.api.calls.filter { it.first == "basics" }.map { (it.second as SetPodBasics).basics.plains })
        assertEquals(f.api.saved.build, f.controller.state.detail!!.build)
    }

    // DRF-106
    @Test fun buildUndoRestoresTheBasicsRowThatChanged(): Unit = Fixture().use { f ->
        f.open()
        f.controller.adjustBasic(1, 1, side = true); f.controller.adjustBasic(0, 1)
        f.controller.undoBuild(); f.controller.undoBuild()
        assertEquals(PodDeckBasics(), f.controller.state.detail!!.build!!.basics)
        assertEquals(PodDeckBasics(), f.controller.state.detail!!.build!!.sideBasics)
        f.deliver()
        assertEquals(listOf(true, false, false, true), f.api.calls.filter { it.first == "basics" }.map { (it.second as SetPodBasics).side })
    }

    @Test fun feedRevertDropsItsMoveFromTheBuildUndoStack(): Unit = Fixture().use { f ->
        f.open()
        f.controller.adjustBasic(2, 1)
        f.controller.move("copy", PodDeckCategory.SIDE)
        f.controller.revertMove("copy", PodDeckCategory.MAIN)
        assertEquals(PodDeckCategory.MAIN, f.controller.state.detail!!.build!!.copies.single().category)
        assertNull(f.controller.undoBuild()) // the basics tap, not the reverted move
        assertEquals(0, f.controller.state.detail!!.build!!.basics.swamp)
        assertFalse(f.controller.canUndoBuild)
        f.deliver()
        assertEquals(listOf(PodDeckCategory.SIDE, PodDeckCategory.MAIN),
            f.api.calls.filter { it.first == "move" }.map { (it.second as MovePodCopy).category })
    }

    @Test fun buildUndoKeepsTheLatestFiftyStepsAndClearsWithAnotherPodOrAttemptAndOnSubmit(): Unit = Fixture(PodPhase.DRAFTED).use { f ->
        f.open()
        repeat(PodBuildUndoLimit + 10) { f.controller.adjustBasic(0, 1) }
        var undone = 0
        while (f.controller.canUndoBuild) { f.controller.undoBuild(); undone++ }
        assertEquals(PodBuildUndoLimit, undone)
        assertEquals(10, f.controller.state.detail!!.build!!.basics.plains)
        f.deliver()
        f.controller.adjustBasic(0, 1); f.deliver()
        val other = UUID.randomUUID().toString()
        f.api.secondPod = f.api.saved.copy(id = other)
        f.controller.open(other); f.deliver(); f.open()
        assertFalse(f.controller.canUndoBuild)
        f.controller.adjustBasic(0, 1); f.deliver()
        f.api.saved = f.api.saved.copy(draftAttemptId = UUID.randomUUID().toString())
        f.controller.refresh(); f.deliver()
        assertFalse(f.controller.canUndoBuild)
        f.api.saved = f.api.saved.copy(draftAttemptId = attempt)
        f.controller.refresh(); f.deliver()
        f.controller.adjustBasic(0, 30)
        assertTrue(f.controller.canUndoBuild)
        f.controller.submit(); f.deliver()
        assertTrue(f.controller.state.detail!!.submitted)
        assertFalse(f.controller.canUndoBuild); assertNull(f.controller.undoBuild())
    }

    // DRF-118
    @Test fun deckNotesSurviveTabSwitchesSaveDebouncedLatestWinsAndStayEditableAfterSubmit(): Unit = Fixture(PodPhase.DRAFTED).use { f ->
        f.open()
        assertEquals(PodDeckNotes(), f.controller.notes())
        f.controller.editNotes { it.copy(text = "Splash red") }
        f.controller.editNotes { it.podNotesAdjust(0, 1) }
        f.controller.editNotes { it.podNotesAdjust(0, -5) }
        f.controller.editNotes { it.podNotesAdjust(7, 1) }
        f.controller.editNotes { it.podNotesAdjust(6, 200) }
        val expected = PodDeckNotes("Splash red", listOf(0, 0, 0, 0, 0, 0, PodDeckNotes.MAX_COUNTER, 1))
        assertEquals(listOf(PodMarksDelayMillis), f.timers.map { it.first })
        f.controller.tab(PodTab.BUILD); f.controller.tab(PodTab.STATS)
        assertEquals(expected, f.controller.notes())
        assertTrue(f.api.calls.none { it.first == "notes" })
        f.fire()
        assertEquals(listOf(SetPodDeckNotes(attempt, expected)), f.api.calls.filter { it.first == "notes" }.map { it.second })
        f.controller.adjustBasic(0, 40); f.controller.submit(); f.deliver()
        f.controller.editNotes { it.copy(text = "After submit") }
        f.fire()
        assertEquals("After submit", (f.api.calls.last { it.first == "notes" }.second as SetPodDeckNotes).notes.text)
        // A lost connection retries a little later.
        f.api.notesFailure = "network"
        f.controller.editNotes { it.copy(text = "Retry") }
        f.fire(); f.deliver()
        assertEquals(listOf(PodMarksDelayMillis * 10), f.timers.map { it.first })
        f.api.notesFailure = null; f.fire()
        assertEquals(listOf("After submit", "Retry", "Retry"), f.api.calls.filter { it.first == "notes" }.map { (it.second as SetPodDeckNotes).notes.text }.drop(1))
    }

    @Test fun savedNotesAreAdoptedOnlyWithoutLocalNotesAndEditsAreSanitized(): Unit = Fixture().use { f ->
        val saved = PodDeckNotes("Saved", (1..8).toList())
        f.api.saved = f.api.saved.copy(notes = saved)
        f.open()
        assertEquals(saved, f.controller.notes())
        f.controller.editNotes { it.copy(text = "Local\r\nline\u0007") }
        assertEquals("Local\nline", f.controller.notes()!!.text)
        f.api.saved = f.api.saved.copy(notes = PodDeckNotes("Other device"))
        f.controller.refresh(); f.deliver()
        assertEquals("Local\nline", f.controller.notes()!!.text)
        f.controller.editNotes { it.copy(text = "x".repeat(3000)) }
        assertEquals(PodDeckNotes.MAX_TEXT, f.controller.notes()!!.text.length)
        assertTrue(f.controller.notes()!!.valid)
        Fixture(PodPhase.SETUP).use { setup -> setup.open(); assertNull(setup.controller.notes()) }
    }

    // DRF-069
    @Test fun savedMarksAreAdoptedOnlyWithoutLocalMarks(): Unit = Fixture().use { f ->
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(
            marks = DraftMarks(head.id, keeps = listOf(copy.id, "unknown"), burns = listOf("burn"))))
        f.open()
        assertEquals(PodPickMarks(head.id, listOf(copy.id), listOf("burn")), f.controller.marks(head))
        f.controller.mark(head, PodPickMarks(keeps = listOf("burn")))
        f.controller.refresh(); f.deliver()
        assertEquals(PodPickMarks(head.id, listOf("burn")), f.controller.marks(head))
        // Marks saved for another pack are never shown.
        f.controller.clear()
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(marks = DraftMarks(nextPack.id, listOf("next-copy"))))
        f.open()
        assertEquals(PodPickMarks(head.id), f.controller.marks(head))
    }

    @Test fun savedMarksOnASpentLibrarianComeBackOnlyWhileItIsSpent(): Unit = Fixture().use { f ->
        val librarian = copy.copy(id = "librarian", librarian = true)
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(pool = listOf(librarian),
            marks = DraftMarks(head.id, keeps = listOf(copy.id, librarian.id), burns = listOf("burn"), librarians = listOf(librarian.id))))
        f.open()
        assertEquals(PodPickMarks(head.id, listOf(copy.id, librarian.id), listOf("burn"), listOf(librarian.id)), f.controller.marks(head))
        // A mark on a Librarian that is not spent (or no longer owned) is dropped.
        f.controller.clear()
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(pool = emptyList()))
        f.open()
        assertEquals(PodPickMarks(head.id, listOf(copy.id), listOf("burn")), f.controller.marks(head))
    }

    @Test fun keepingASpentLibrarianBackPredictsItStaysInThePool(): Unit = Fixture().use { f ->
        val librarian = copy.copy(id = "librarian", librarian = true)
        val pack = head.copy(cards = List(5) { copy.copy(id = "pick-$it") })
        f.api.saved = f.api.saved.copy(draft = f.api.saved.draft!!.copy(head = pack, pool = listOf(librarian)),
            build = PodDeckBuild(listOf(PodDeckCopy(librarian.id, PodDeckCategory.SIDE))))
        f.open()
        val keep = listOf(librarian.id, pack.cards.first().id)
        f.controller.pick(keep, emptyList(), listOf(librarian.id))
        assertEquals(keep.toSet(), f.controller.state.detail!!.draft!!.pool.map { it.id }.toSet())
        assertEquals(PodDeckCategory.SIDE, f.controller.state.detail!!.build!!.copies.single { it.copyId == librarian.id }.category)
        f.deliver()
        assertEquals(keep, (f.api.calls.single().second as PickPod).keep)
        assertEquals(keep.toSet(), f.controller.state.detail!!.draft!!.pool.map { it.id }.toSet())
    }

    private fun cubes(sources: () -> List<CubeSummary> = { listOf(cube) }) = object : Cubes {
        override suspend fun listCubes(token: String, after: String?) = CubeList(sources())
        override suspend fun create(token: String, value: CreateCube): SavedCube = error("unused")
        override suspend fun readCube(token: String, id: String): SavedCube = error("unused")
        override suspend fun update(token: String, id: String, value: UpdateCube): SavedCube = error("unused")
        override suspend fun delete(token: String, id: String, value: DeleteCube): CubeDeleted = error("unused")
        override fun close() = Unit
    }
    private inner class Fixture(phase: PodPhase = PodPhase.DRAFTING) : AutoCloseable {
        val api = Api().also { it.saved = detail(phase) }
        val worker = Worker()
        val posts = ArrayDeque<() -> Unit>()
        var token: String? = "token"
        var sources = listOf(cube)
        val sets = Sets()
        val waits = mutableListOf<Long>()
        var now = 0L
        /** Pending marks timers by delay; cancelling removes them. */
        val timers = mutableListOf<Pair<Long, suspend () -> Unit>>()
        /** Pending main-thread clock timers ([PodController.watch]) by delay; cancelling removes them. */
        val mainTimers = mutableListOf<Pair<Long, () -> Unit>>()
        val controller = PodController(api, cubes { sources }, { token }, worker, { posts.add(it) }, { "Fantasy name" }, { waits.add(it) }, sets,
            clock = { now }, marksScheduler = { delay, task ->
                val timer = delay to task; timers += timer; { timers.remove(timer); Unit }
            }, delayed = { delay, task -> val timer = delay to task; mainTimers += timer; { mainTimers.remove(timer); Unit } })
        /** The main thread's clock reaches the next pending timer. */
        fun tickMain() = mainTimers.removeAt(0).second()
        fun fire() { while (timers.isNotEmpty()) timers.removeAt(0).second.let { task -> kotlinx.coroutines.runBlocking { task() } } }
        fun deliver() {
            while (worker.tasks.isNotEmpty() || posts.isNotEmpty()) {
                worker.drain(); while (posts.isNotEmpty()) posts.removeFirst()()
            }
        }
        fun open() { controller.open(id); deliver() }
        override fun close() { controller.close(); deliver() }
    }

    private inner class Sets : PodSetRepository {
        val calls = mutableListOf<String>()
        var fail = false
        override fun sets(): List<DraftableSet> {
            calls += "sets"; if (fail) error("offline")
            return listOf(DraftableSet("TST", "Test set", "2026-10-01", 1, true), DraftableSet("BAD", "Broken set", "2026-09-01", 2, false, listOf("Odd Cub")),
                DraftableSet("TWO", "Second set", "2026-08-01", 1, true, keyrune = "two"))
        }
    }

    // The pod screen's re-reads (backlog 2026-11-10): every 10 s on the main thread's clock, not a composition's frame
    // clock, the first one interval from now, until stopped
    @Test fun watchReadsAgainEveryTenSecondsOnTheMainClockUntilStopped() = Fixture().use { f ->
        f.open()
        val reads = f.api.reads
        val stop = f.controller.watch("pod $id")
        f.deliver()
        assertEquals(listOf(10_000L), f.mainTimers.map { it.first })
        assertEquals(reads, f.api.reads, "nothing read at once")
        f.tickMain(); f.deliver()
        assertEquals(reads + 1, f.api.reads)
        f.api.saved = f.api.saved.copy(updatedAt = "2026-10-26T00:01:00Z")
        f.tickMain(); f.deliver()
        assertEquals(reads + 2, f.api.reads)
        assertEquals("2026-10-26T00:01:00Z", f.controller.state.detail!!.updatedAt)
        stop()
        assertTrue(f.mainTimers.isEmpty(), "stopped")
    }

    // LOB-270: outside the pod screens the list is read again as often, for the waiting dots, never the pod still selected;
    // a refresh asked for meanwhile reads it as before
    @Test fun aListOnlyWatchReadsTheListButNotTheSelectedPod() = Fixture().use { f ->
        f.open()
        val reads = f.api.reads
        val stop = f.controller.watch("waiting dots", listOnly = true)
        f.deliver()
        assertEquals(listOf(10_000L), f.mainTimers.map { it.first })
        f.api.listed = PodList(listOf(summary(f.api.saved).copy(attention = PodAttention.BUILD)), emptyList())
        f.tickMain(); f.deliver()
        assertEquals(reads, f.api.reads, "the selected pod's detail isn't read")
        assertEquals(PodAttention.BUILD, f.controller.state.pods.single().attention, "the list is")
        assertEquals(id, f.controller.state.selected, "the pod stays selected")
        assertNull(f.controller.state.notice)
        f.controller.refresh(); f.deliver()
        assertEquals(reads + 1, f.api.reads, "another refresh reads it")
        stop()
        assertTrue(f.mainTimers.isEmpty(), "stopped")
    }

    // DRF-068 (PodReopenTest's intermittent, backlog 2026-11-10): a pick made while a re-read is on its way, when the
    // connection has gone, goes out as soon as that re-read fails and shows unconfirmed with Retry; it doesn't wait for
    // the next re-read (10 s away; it never came in the e2e harness while re-reads ran on the frame clock)
    @Test fun aPickQueuedBehindAFailingReReadGoesOutWhenTheReadFails() = Fixture().use { f ->
        f.open()
        f.controller.watch("pod $id")
        f.tickMain()
        f.api.readFailure = "network"; f.api.pickFailure = "network"
        val pack = f.controller.state.detail!!.draft!!.head!!
        f.controller.pick(listOf(pack.cards.first().id), emptyList())
        assertEquals(emptyList(), f.api.calls.map { it.first }, "queued behind the re-read")
        f.deliver()
        assertEquals(listOf("pick"), f.api.calls.map { it.first }.distinct())
        assertEquals(1, f.api.calls.map { it.second }.distinct().size, "the one pick, retried as itself")
        assertTrue(f.controller.state.uncertain)
        assertFalse(f.controller.state.loading)
        f.api.readFailure = null; f.api.pickFailure = null
        f.controller.retry(); f.deliver()
        assertFalse(f.controller.state.uncertain)
        assertEquals(nextPack.id, f.controller.state.detail!!.draft!!.head!!.id)
    }

    // DRF-161, DRF-187, DRF-088: the sets' support comes from the card catalog's marks; a set Automatum can't play every card
    // of can't be chosen
    @Test fun setSupportComesFromTheMarksAndAnUnsupportedSetCantBeChosen() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver(); f.controller.chooseSet(); f.deliver()
        assertEquals(true, f.controller.setPicker.state.support("TST")?.supported)
        assertEquals(listOf("Odd Cub"), f.controller.setPicker.state.support("BAD")?.byHand)
        f.controller.setPicker.choose("BAD"); f.deliver()
        assertTrue(f.controller.setPicker.state.open, "the unsupported set is not chosen")
        assertEquals(cube.id, f.controller.state.creating!!.cubeId)
        f.controller.setPicker.choose("TST"); f.deliver()
        assertFalse(f.controller.setPicker.state.open)
        assertEquals(PodSetChoice("TST", "Test set"), f.controller.state.creating!!.set)
        assertNull(f.controller.state.creating!!.cubeId)
    }

    /** A set pod as the server answers it: the pack grid as sent, named by its first pack's set. */
    private fun gridSource(packs: List<String>) = PodSource(kind = PodSourceKind.SET, setCode = packs.first(), setName = "Test set",
        packSets = packs)

    // DRF-177, DRF-195, DRF-178: New pod's pack grid: a row label, a column label and a cell each choose a set for their packs; the
    // grid goes to the server as the list of set codes, read row by row
    @Test fun newPodsPackGridShortcutsSetTheirPacksAndCreateSendsTheGrid() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(); f.deliver(); f.controller.chooseSet(); f.deliver()
        f.controller.setPicker.choose("TST"); f.deliver()
        f.controller.newSettings { it.copy(packsPerPlayer = 4, packsOpenAtOnce = 2) } // rows: [0 1] [2 3]
        assertEquals(listOf("TST"), f.controller.state.creating!!.packs)
        f.controller.choosePacks(PodPackTarget.Row(1)); f.deliver()
        assertEquals(PodPackTarget.Row(1), f.controller.setPicker.state.target)
        f.controller.setPicker.choose("BAD"); f.deliver()
        assertTrue(f.controller.setPicker.state.open, "an undraftable set can't be chosen for a pack either")
        f.controller.setPicker.choose("TWO"); f.deliver()
        assertFalse(f.controller.setPicker.state.open)
        assertEquals(listOf("TST", "TST", "TWO"), f.controller.state.creating!!.packs)
        f.controller.choosePacks(PodPackTarget.Column(0)); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        assertEquals(listOf("TWO", "TST", "TWO"), f.controller.state.creating!!.packs)
        f.controller.choosePacks(PodPackTarget.Cell(1, 0, 1)); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        assertEquals(listOf("TWO"), f.controller.state.creating!!.packs, "every pack of one set again")
        assertEquals(PodSetChoice("TWO", "Second set"), f.controller.state.creating!!.set)
        f.controller.choosePacks(PodPackTarget.Cell(3, 1, 1)); f.deliver(); f.controller.setPicker.choose("TST"); f.deliver()
        assertEquals(listOf("TWO", "TWO", "TWO", "TST"), f.controller.state.creating!!.packs)
        // Fewer packs drop the last ones (DRF-179)
        f.controller.newSettings { it.copy(packsPerPlayer = 3) }
        assertEquals(listOf("TWO"), f.controller.state.creating!!.packs)
        f.controller.newSettings { it.copy(packsPerPlayer = 4) }
        f.controller.choosePacks(PodPackTarget.Row(0)); f.deliver(); f.controller.setPicker.choose("TST"); f.deliver()
        f.controller.create(); f.deliver()
        val created = f.api.calls.single { it.first == "create" }.second as CreatePod
        assertEquals(listOf("TST", "TST", "TWO"), created.packSets)
        assertNull(created.setCode)
        // Choosing a set in the Source dialog makes the whole pod that set again
        f.controller.newPod(); f.deliver(); f.controller.chooseSet(); f.deliver(); f.controller.setPicker.choose("TST"); f.deliver()
        f.controller.choosePacks(PodPackTarget.Row(1)); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        f.controller.chooseSet(); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        assertEquals(listOf("TWO"), f.controller.state.creating!!.packs)
    }

    // DRF-178, DRF-177: in setup the creator's grid edits show at once and are sent as the grid; a preset saves it and
    // brings it back (DRF-032, DRF-202)
    @Test fun setupPackGridEditsSaveAndAPresetKeepsTheGrid() = Fixture(PodPhase.SETUP).use { f ->
        f.api.saved = f.api.saved.copy(source = gridSource(listOf("TST")))
        f.open()
        f.controller.choosePacks(PodPackTarget.Row(2)); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        assertEquals(listOf("TST", "TST", "TWO"), f.controller.state.detail!!.source.packSets, "predicted at once")
        f.controller.flushSetup(); f.deliver()
        assertEquals(listOf("TST", "TST", "TWO"), (f.api.calls.single().second as UpdatePod).packSets)
        assertEquals(listOf("TST", "TST", "TWO"), f.controller.state.detail!!.source.packSets)
        f.controller.presets.open(); f.deliver()
        f.controller.presets.startSave(); f.controller.presets.submitName("Two-set night"); f.deliver()
        val saved = f.api.calls.single { it.first == "savePreset" }.second as SavePodPreset
        assertEquals(listOf("TST", "TST", "TWO"), saved.packSets)
        assertEquals("TST", saved.setCode)
        val preset = f.api.presets.single { it.name == "Two-set night" }
        assertEquals("Booster · TST, TWO · 3 packs", podPresetSummary(preset))
        // A pod of one set takes the preset's grid back
        f.controller.newPod(); f.deliver()
        f.controller.applyPreset(preset); f.deliver()
        assertEquals(listOf("TST", "TST", "TWO"), f.controller.state.creating!!.packs)
    }

    // DRF-198: New pod opens the pack grid before any set is chosen, its cells empty; the pod can be created once each has a set
    @Test fun newPodMixesSetsBeforeOneIsChosen() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(); f.deliver()
        f.controller.togglePackMixing()
        assertTrue(f.controller.packMixing(f.controller.state.creating!!.formPacks))
        assertEquals(listOf(""), f.controller.state.creating!!.formPacks)
        f.controller.choosePacks(PodPackTarget.Row(1)); f.deliver(); f.controller.setPicker.choose("TWO"); f.deliver()
        assertEquals(listOf("", "TWO", ""), f.controller.state.creating!!.packs)
        assertNull(f.controller.state.creating!!.set)
        f.controller.create(); f.deliver()
        assertTrue(f.api.calls.none { it.first == "create" }, "not with an empty cell")
        assertNull(f.controller.presets.formSummary?.takeIf { "TWO" in it }, "nor is half a grid a preset's source")
        f.controller.choosePacks(PodPackTarget.Row(0)); f.deliver(); f.controller.setPicker.choose("TST"); f.deliver()
        // Dropping the last, empty pack leaves a full grid (DRF-179)
        f.controller.newSettings { it.copy(packsPerPlayer = 2) }
        assertEquals(listOf("TST", "TWO"), f.controller.state.creating!!.packs)
        f.controller.create(); f.deliver()
        assertEquals(listOf("TST", "TWO"), (f.api.calls.single { it.first == "create" }.second as CreatePod).packSets)
    }

    // DRF-344, DRF-346: New pod's chaos pool is chosen in the set list, goes to the server with the settings, and a preset
    // brings it back; a preset without a source keeps it
    @Test fun newPodsChaosPoolIsCreatedAndKeptByPresets() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(); f.deliver()
        f.controller.toggleChaos()
        assertTrue(f.controller.state.creating!!.settings.chaos)
        f.controller.chooseSet(); f.deliver()
        assertEquals(emptySet(), f.controller.setPicker.state.pool, "the source button opens the pool's list")
        f.controller.setPicker.toggleAll(); f.controller.setPicker.confirmPool(); f.deliver()
        assertEquals(listOf("TST", "TWO"), f.controller.state.creating!!.packs)
        f.controller.newSettings { it.copy(noRepeats = true, packsPerPlayer = 2) }
        assertEquals(listOf("TST", "TWO"), f.controller.state.creating!!.packs, "the packs don't cut the pool")
        f.controller.create(); f.deliver()
        val created = f.api.calls.single { it.first == "create" }.second as CreatePod
        assertEquals(listOf("TST", "TWO"), created.packSets)
        assertTrue(created.settings!!.chaos && created.settings!!.noRepeats)
        // The created pod's setup: saved as a preset
        f.controller.presets.open(); f.deliver()
        f.controller.presets.startSave(); f.controller.presets.submitName("Chaos night"); f.deliver()
        val preset = f.api.presets.single { it.name == "Chaos night" }
        assertEquals("Booster · Chaos · 2 sets · 2 packs", podPresetSummary(preset))
        f.controller.presets.dismiss()
        f.controller.newPod(); f.deliver()
        f.controller.applyPreset(preset); f.deliver()
        f.controller.state.creating!!.let { assertEquals(listOf("TST", "TWO"), it.packs); assertTrue(it.settings.chaos && it.settings.noRepeats) }
        f.controller.applyPreset(PodPreset("g", "Glimpse", DraftSettings.glimpse(), updatedAt = "2026-11-14T00:00:00Z")); f.deliver()
        f.controller.state.creating!!.let { assertEquals(listOf("TST", "TWO"), it.packs); assertTrue(it.settings.chaos); assertEquals(9, it.settings.packsPerPlayer) }
        // Rotisserie takes one set
        f.controller.newMode(DraftMode.ROTISSERIE)
        f.controller.state.creating!!.let { assertFalse(it.settings.chaos); assertEquals(listOf("TST"), it.packs) }
    }

    // DRF-344: in setup, chaos starts from the pod's own sets, and switching it off fills every pack with the pool's first set
    @Test fun setupTogglesChaosFromThePodsSetsAndBack() = Fixture(PodPhase.SETUP).use { f ->
        f.api.saved = f.api.saved.copy(source = gridSource(listOf("TST", "TWO", "TST")))
        f.open()
        f.controller.toggleChaos()
        assertEquals(listOf("TST", "TWO"), f.controller.state.detail!!.source.packSets, "predicted at once")
        f.controller.flushSetup(); f.deliver()
        (f.api.calls.single().second as UpdatePod).let { assertEquals(listOf("TST", "TWO"), it.packSets); assertTrue(it.settings!!.chaos) }
        // Mix sets switches straight to the pack grid, one of the two on at a time
        f.controller.togglePackMixing()
        assertFalse(f.controller.state.detail!!.settings.chaos)
        assertTrue(f.controller.packMixing(listOf("TST")))
        assertEquals(listOf("TST"), f.controller.state.detail!!.source.packSets)
    }

    @Test fun setupFieldTransformsMergeIntoLatestPendingSettingsAndSaveTogether() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.editSettings { it.copy(packsPerPlayer = 4) }
        f.controller.editSettings { it.copy(cardsPerPack = 12) }
        f.controller.editSettings { it.copy(sideboardLimit = 5) }
        f.controller.flushSetup(); f.deliver()
        val saved = (f.api.calls.single().second as UpdatePod).settings!!
        assertEquals(DraftSettings().copy(packsPerPlayer = 4, cardsPerPack = 12, sideboardLimit = 5), saved)
        assertEquals(saved, f.controller.state.detail!!.settings)
    }

    // DRF-029, report NZTPS6: the emptied name field waits for the new name; nothing is sent that the server would refuse
    @Test fun aBlankPodNameStaysInTheFieldUnsentUntilANameIsTyped() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.editSetup(name = "   ")
        f.controller.flushSetup()
        assertTrue(f.api.calls.isEmpty())
        assertEquals("   ", f.controller.state.detail!!.name)
        f.controller.editSetup(name = "Riders")
        f.controller.flushSetup(); f.deliver()
        assertEquals("Riders", (f.api.calls.single().second as UpdatePod).name)
        assertEquals("Riders", f.controller.state.detail!!.name)
    }

    // DRF-029, report NZTPS6: leaving with the field empty still saves the other edits, without a name
    @Test fun leavingWithABlankPodNameSavesTheOtherEdits() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.editSetup(name = "")
        f.controller.editSettings { it.copy(keep = 2) }
        f.controller.showList(); f.deliver()
        val saved = f.api.calls.single().second as UpdatePod
        assertEquals(null, saved.name)
        assertEquals(2, saved.settings!!.keep)
    }

    // DRF-029
    @Test fun setupPredictsImmediatelyAndAcknowledgementsDoNotReplaceNewerEdits() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.editSetup(name = "Renamed")
        f.controller.editSettings { it.copy(keep = 2) }
        assertEquals("Renamed", f.controller.state.detail!!.name)
        assertEquals(2, f.controller.state.detail!!.settings.keep)
        assertTrue(f.api.calls.isEmpty())
        f.controller.flushSetup()
        f.controller.editSettings { it.copy(burn = 3) }
        assertEquals(3, f.controller.state.detail!!.settings.burn)
        f.deliver()
        assertEquals(3, f.controller.state.detail!!.settings.burn)
        f.controller.flushSetup(); f.deliver()
        assertEquals(f.api.saved.settings, f.controller.state.detail!!.settings)
        assertNull(f.controller.state.setup)
    }

    @Test fun rejectedSetupRevertsDependentEditsAndReleasesControlsForNextSave() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        val original = f.controller.state.detail!!
        f.api.updateFailure = "invalid_settings"
        f.controller.editSettings { it.copy(keep = 2) }; f.controller.flushSetup()
        f.controller.editSetup(name = "Later edit"); f.controller.flushSetup()
        assertEquals(2, f.controller.state.pending)
        assertEquals("Later edit", f.controller.state.detail!!.name)
        f.deliver()
        assertEquals(original, f.controller.state.detail)
        assertNull(f.controller.state.setup)
        assertEquals(0, f.controller.state.pending)
        assertEquals("Settings not saved.", f.controller.state.error)
        assertEquals(1, f.api.calls.size)
        f.api.updateFailure = null
        f.controller.editSettings { it.copy(sideboardLimit = 0) }; f.controller.flushSetup(); f.deliver()
        assertEquals(0, f.controller.state.detail!!.settings.sideboardLimit)
    }

    @Test fun ambiguousSettingsSaveStillAllowsLocalEditsAndRetriesOriginalRequest() = Fixture(PodPhase.SETUP).use { f ->
        f.open(); f.api.failSourceWrites = true
        f.controller.editSettings { it.copy(keep = 2) }; f.controller.flushSetup(); f.deliver()
        val original = f.api.calls.first().second
        assertTrue(f.controller.state.uncertain)
        f.controller.editSettings { it.copy(burn = 3) }
        assertEquals(3, f.controller.state.detail!!.settings.burn)
        f.api.failSourceWrites = false; f.controller.retry(); f.deliver()
        assertEquals(original, f.api.calls.last().second)
        assertEquals(3, f.controller.state.detail!!.settings.burn)
        f.controller.flushSetup(); f.deliver()
        assertEquals(3, f.api.saved.settings.burn)
    }

    @Test fun creationSendsEverySettingInOneRequest() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver()
        val settings = DraftSettings.glimpse().copy(cardsPerPack = 12, keep = 2, burn = 3,
            discardRemainingAt = 1, packsOpenAtOnce = 3, colorBalance = false, sideboardLimit = 7)
        f.controller.newSettings { settings }
        assertEquals(settings, f.controller.state.creating!!.settings)
        f.controller.create(); f.deliver()
        assertEquals(settings, (f.api.calls.single().second as CreatePod).settings)
        assertEquals(settings, f.controller.state.detail!!.settings)
    }

    @Test fun creationPreservesEditsMadeWhileTheRequestIsPending() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver()
        f.controller.create()
        f.controller.newName("Changed during creation")
        f.controller.newSettings { it.copy(keep = 2, sideboardLimit = 7) }
        f.deliver()
        assertEquals("Changed during creation", f.controller.state.detail!!.name)
        assertEquals(2, f.controller.state.detail!!.settings.keep)
        assertEquals(7, f.controller.state.detail!!.settings.sideboardLimit)
        assertNotNull(f.controller.state.setup)
        f.controller.flushSetup(); f.deliver()
        assertEquals(listOf("create", "update"), f.api.calls.map { it.first })
        assertEquals("Changed during creation", f.api.saved.name)
        assertEquals(2, f.api.saved.settings.keep)
    }

    // DRF-019
    @Test fun setSelectionDuringPendingSaveClosesImmediatelyAndSurvivesQueuedRefresh() = Fixture(PodPhase.SETUP).use { f ->
        f.open(); f.controller.chooseSet(); f.deliver(); f.controller.setPicker.dismiss()
        f.controller.editSetup(name = "Renamed"); f.controller.flushSetup()
        f.controller.chooseSet(); f.deliver()
        f.controller.setPicker.choose("TST")
        assertFalse(f.controller.setPicker.state.open)
        f.deliver()
        assertEquals("Renamed", f.controller.state.detail!!.name)
        assertEquals("Test set", f.controller.state.detail!!.source.setName)
        assertEquals(PodSetChoice("TST", "Test set"), f.controller.state.setup!!.set)
        f.controller.flushSetup(); f.deliver()
        assertEquals("TST", (f.api.calls.last().second as UpdatePod).setCode)
        assertNull(f.controller.state.setup)
    }

    // DRF-169: a set pod sends only the set's code, the same request on retries
    @Test fun setCreateSendsOnlyTheCodeAndKeepsRequestIdentityAcrossRetries() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver()
        f.controller.chooseSet()
        assertTrue(f.sets.calls.isEmpty()) // No repository IO on the caller/main thread.
        f.deliver()
        f.controller.setPicker.choose("TST"); f.deliver()
        assertNull(f.controller.state.creating!!.cubeId)
        f.api.failSourceWrites = true
        f.controller.create()
        assertEquals(1, f.controller.state.pending)
        f.deliver()
        assertTrue(f.controller.state.uncertain)
        val original = f.api.calls.first().second as CreatePod
        assertNull(original.cubeId)
        assertEquals("TST", original.setCode)
        assertTrue(f.api.calls.all { it.second == original })
        f.api.failSourceWrites = false; f.controller.retry(); f.deliver()
        assertEquals(original, f.api.calls.last().second)
        assertEquals(PodSourceKind.SET, f.controller.state.detail!!.source.kind)
        assertFalse(f.controller.state.uncertain)
    }

    // DRF-169
    @Test fun setUpdateSendsTheCodeWithStableRetryAndSettingsOnlyUpdatesDont() = Fixture(PodPhase.SETUP).use { f ->
        f.open(); f.controller.chooseSet(); f.deliver()
        f.controller.setPicker.choose("TST"); f.deliver()
        f.api.failSourceWrites = true; f.controller.flushSetup(); f.deliver()
        val original = f.api.calls.first().second as UpdatePod
        assertEquals("TST", original.setCode)
        f.api.failSourceWrites = false; f.controller.retry(); f.deliver()
        assertEquals(original, f.api.calls.last().second)
        f.controller.editSetup(name = "Set draft"); f.controller.flushSetup(); f.deliver()
        assertNull((f.api.calls.last().second as UpdatePod).setCode)
        assertEquals(PodSourceKind.SET, f.controller.state.detail!!.source.kind)
    }

    @Test fun setsThatCantBeReadSayWhyAndAChosenCubeReplacesASet() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(); f.deliver()
        f.sets.fail = true; f.controller.chooseSet(); f.deliver()
        assertEquals("Could not load the sets.", f.controller.setPicker.state.error)
        f.sets.fail = false; f.controller.setPicker.retry(); f.deliver()
        f.controller.setPicker.choose("TST"); f.deliver()
        assertNotNull(f.controller.state.creating!!.set)
        assertTrue(f.api.calls.isEmpty())
        f.controller.newCube(cube.id)
        assertNull(f.controller.state.creating!!.set)
        assertEquals(cube.id, f.controller.state.creating!!.cubeId)
    }

    @Test fun listKeepsServerOrderingAndPrivateDetailMapsDefinitionsAndStatus() = Fixture().use { f ->
        val first = summary(f.api.saved).copy(id = "first")
        val second = summary(f.api.saved, PodAttention.NONE).copy(id = "second")
        f.api.listed = PodList(listOf(first, second), listOf(PodInvitation(id, "Invite", other, "now")))
        f.controller.refresh(); f.deliver()
        assertEquals(listOf(first, second), f.controller.state.pods)
        assertEquals("Invite", f.controller.state.invitations.single().name)
        assertEquals("Your pick · 2 packs", podStatus(first))
        f.open()
        assertEquals(definition, f.controller.state.detail!!.definitions.single())
        assertEquals(PodTab.DRAFT, f.controller.state.tab)
        assertEquals("picking · 2 packs", podMemberStatus(f.api.saved.members.first(), PodPhase.DRAFTING))
    }

    @Test fun rapidRelativeBasicTapsAllCountBeforeAnyResponse() = Fixture().use { f ->
        f.open()
        repeat(5) { f.controller.adjustBasic(0, 1) }
        f.controller.adjustBasic(0, -1)
        assertEquals(4, f.controller.state.detail!!.build!!.basics.plains)
        f.deliver()
        assertEquals(listOf(1, 2, 3, 4, 5, 4), f.api.calls.filter { it.first == "basics" }.map { (it.second as SetPodBasics).basics.plains })
    }

    @Test fun buildMovesAndBasicsPredictImmediatelyAndSendInOrderWithoutFlicker() = Fixture().use { f ->
        f.open()
        f.controller.move("copy", PodDeckCategory.SIDE)
        f.controller.move("copy", PodDeckCategory.MAYBE)
        f.controller.basics(PodDeckBasics(plains = 20))
        assertEquals(PodDeckCategory.MAYBE, f.controller.state.detail!!.build!!.copies.single().category)
        assertEquals(20, f.controller.state.detail!!.build!!.basics.plains)
        assertTrue(f.api.calls.isEmpty())
        f.worker.one(); f.posts.removeFirst()()
        assertEquals(PodDeckCategory.MAYBE, f.controller.state.detail!!.build!!.copies.single().category)
        assertEquals(20, f.controller.state.detail!!.build!!.basics.plains)
        f.deliver()
        assertEquals(listOf("move", "move", "basics"), f.api.calls.map { it.first })
        assertEquals(f.api.saved.build, f.controller.state.detail!!.build)
        assertEquals(4, f.api.reads) // open and every mutation
        assertEquals(0, f.controller.state.pending)
    }

    @Test fun failedWriteBlocksLaterSendsAndRetriesTheOriginalIdentity() = Fixture().use { f ->
        f.open(); f.api.failMoves = true
        f.controller.move("copy", PodDeckCategory.SIDE)
        f.controller.basics(PodDeckBasics(island = 12))
        f.deliver()
        assertTrue(f.controller.state.uncertain)
        assertEquals(listOf("move", "move", "move"), f.api.calls.map { it.first })
        assertEquals(1, f.api.calls.map { (it.second as MovePodCopy).requestId }.distinct().size)
        assertEquals(12, f.controller.state.detail!!.build!!.basics.island)
        f.api.failMoves = false; f.controller.retry(); f.deliver()
        assertEquals(listOf("move", "move", "move", "move", "basics"), f.api.calls.map { it.first })
        assertFalse(f.controller.state.uncertain)
        assertEquals(f.api.saved.build, f.controller.state.detail!!.build)
    }

    // DRF-067
    @Test fun queuedPicksAdvanceImmediatelyAndSendInOrderWithoutResponseFlicker() = Fixture().use { f ->
        f.open()
        f.controller.pick(listOf("copy"), emptyList())
        assertEquals(nextPack, f.controller.state.detail!!.draft!!.head)
        assertEquals(0, f.controller.state.detail!!.draft!!.packsBehind)
        assertEquals(1, f.controller.state.detail!!.members.first().packsWaiting)
        f.controller.pick(listOf("next-copy"), emptyList())
        f.controller.pick(listOf("next-copy"), emptyList()) // No pack: no duplicate write.
        assertNull(f.controller.state.detail!!.draft!!.head)
        assertTrue(f.controller.state.detail!!.draft!!.queuedPacks.isEmpty())
        assertEquals(0, f.controller.state.detail!!.members.first().packsWaiting)
        assertTrue(f.controller.state.detail!!.build!!.copies.any { it.copyId == "next-copy" })
        assertEquals(2, f.controller.state.pending)
        assertTrue(f.api.calls.isEmpty())
        assertTrue(f.controller.state.picking)
        f.worker.one()
        assertNull(f.controller.state.detail!!.draft!!.head)
        f.posts.removeFirst()()
        assertNull(f.controller.state.detail!!.draft!!.head) // The second prediction survives the first ack.
        val request = f.api.calls.single().second as PickPod
        assertEquals(attempt, request.draftAttemptId); assertEquals("pack", request.packId)
        assertEquals(listOf("copy"), request.keep)
        f.deliver()
        assertEquals(listOf("pack", "next"), f.api.calls.map { (it.second as PickPod).packId })
        assertEquals(f.api.saved.draft, f.controller.state.detail!!.draft)
        assertFalse(f.controller.state.picking)
    }

    // DRF-068
    @Test fun rejectedPickRestoresItsPackAndDropsDependentUnsentPicks() = Fixture().use { f ->
        f.open(); f.api.pickFailure = "wrong_counts"
        val original = f.controller.state.detail
        f.controller.pick(listOf("copy"), emptyList())
        f.controller.pick(listOf("next-copy"), emptyList())
        assertNull(f.controller.state.detail!!.draft!!.head)
        f.deliver()
        assertEquals(original, f.controller.state.detail)
        assertEquals(1, f.api.calls.size)
        assertEquals("Pick rejected.", f.controller.state.error)
        assertFalse(f.controller.state.uncertain)
        assertFalse(f.controller.state.picking)
        assertEquals(0, f.controller.state.pending)
        f.api.pickFailure = null
        f.controller.pick(listOf("copy"), emptyList())
        assertEquals(nextPack, f.controller.state.detail!!.draft!!.head)
        f.deliver()
        assertNull(f.controller.state.error)
    }

    // DRF-068
    @Test fun laterPickRejectionRestoresOnlyTheRejectedPack() = Fixture().use { f ->
        f.open()
        f.controller.pick(listOf("copy"), emptyList())
        f.controller.pick(listOf("next-copy"), emptyList())
        f.worker.one(); f.posts.removeFirst()()
        val accepted = f.api.saved
        f.api.pickFailure = "not_head_of_queue"; f.deliver()
        assertEquals(accepted.draft, f.controller.state.detail!!.draft)
        assertEquals(accepted.build, f.controller.state.detail!!.build)
        assertEquals(nextPack, f.controller.state.detail!!.draft!!.head)
        assertEquals("Pick rejected.", f.controller.state.error)
    }

    // DRF-068
    @Test fun ambiguousQueuedPickKeepsPredictionsAndRetriesOriginalIdentityBeforeLaterPicks() = Fixture().use { f ->
        f.open(); f.api.pickFailure = "network"
        f.controller.pick(listOf("copy"), emptyList())
        f.controller.pick(listOf("next-copy"), emptyList())
        f.deliver()
        assertTrue(f.controller.state.uncertain)
        assertNull(f.controller.state.detail!!.draft!!.head)
        val original = f.api.calls.first().second
        assertTrue(f.api.calls.all { it.second == original })
        f.api.pickFailure = null; f.controller.retry(); f.deliver()
        assertEquals(original, f.api.calls[f.api.calls.lastIndex - 1].second)
        assertEquals("next", (f.api.calls.last().second as PickPod).packId)
        assertFalse(f.controller.state.uncertain)
        assertEquals(0, f.controller.state.pending)
    }

    @Test fun navigationRefreshIsNotLostBehindQueuedWritesToPreviousPod() = Fixture().use { f ->
        f.open()
        val next = UUID.randomUUID().toString()
        f.api.secondPod = detail().copy(id = next)
        f.controller.refresh() // an active read is ahead of the edit
        f.controller.move("copy", PodDeckCategory.SIDE)
        f.controller.open(next)
        f.deliver()
        assertEquals(next, f.controller.state.selected)
        assertEquals(next, f.controller.state.detail!!.id)
        assertEquals(next, f.api.readIds.last())
        assertEquals(1, f.api.calls.size)
    }

    private fun gridDetail(): PodDetail {
        val boards = listOf(GridPublicBoard("grid-0", 1, List(9) { copy.copy(id = "copy-$it") }, self.accountId, 1, false,
            List(9) { org.asyncttwiz.protocol.GridPublicSlot(copy.copy(id = "copy-$it")) }),
            GridPublicBoard("grid-1", 2, List(9) { copy.copy(id = "later-$it") }, self.accountId, 1, false,
                List(9) { org.asyncttwiz.protocol.GridPublicSlot(copy.copy(id = "later-$it")) }))
        return detail().copy(settings = DraftSettings.grid(), draft = null,
            grid = org.asyncttwiz.protocol.PodGridView(GridPublicView(1, 9, false, listOf(self.accountId, other.accountId), boards, emptyList()),
                GridPrivateView(self.accountId, listOf(copy), "grid-0", round = 1, rounds = 9)))
    }

    @Test fun gridSelectSendsAttemptAndLineOnlyOnceAndDoesNotPredict() = Fixture().use { f ->
        f.api.saved = gridDetail(); f.open()
        val before = f.controller.state.detail!!.grid
        f.controller.gridSelect("grid-1", GridLineType.ROW, 0) // Only the head can be selected.
        f.controller.gridSelect("grid-0", GridLineType.ROW, 3)
        assertEquals(0, f.controller.state.pending)
        f.controller.gridSelect("grid-0", GridLineType.COLUMN, 1)
        f.controller.gridSelect("grid-0", GridLineType.ROW, 0)
        assertTrue(f.controller.state.picking)
        assertEquals(before, f.controller.state.detail!!.grid)
        f.worker.one()
        assertEquals(before, f.controller.state.detail!!.grid)
        f.posts.removeFirst()()
        val input = f.api.calls.single().second as SelectPodGrid
        assertTrue(DeckValidation.uuid(input.requestId))
        assertEquals(attempt, input.draftAttemptId)
        assertEquals("grid-0", input.gridId)
        assertEquals(GridLineType.COLUMN, input.line)
        assertEquals(1, input.index)
        assertNull(f.controller.state.detail!!.grid!!.mine.headGridId)
        assertFalse(f.controller.state.picking)
        assertEquals(2, f.api.reads)
    }

    // DRF-069, DRF-083 (owner, 2026-11-29: "Selected grid column/row choice disappears if you e.g. go to build tab"): the selected
    // line survives tab switches, is saved about half a second after the last change, comes back from the server after a
    // restart without being taken, and is dropped once its grid has moved on
    @Test fun gridLineSurvivesTabSwitchesSavesDebouncedAndComesBackFromTheServer(): Unit = Fixture().use { f ->
        f.api.saved = gridDetail(); f.open()
        val row = DraftChoice.Line("grid-0", 0, GridLine(GridLineType.ROW, 1))
        val column = row.copy(line = GridLine(GridLineType.COLUMN, 2))
        f.controller.choose(row); f.controller.choose(column)
        assertEquals(column, f.controller.draftChoice())
        assertEquals(listOf(PodMarksDelayMillis), f.timers.map { it.first }) // the earlier change was coalesced
        assertTrue(f.api.calls.isEmpty())
        f.controller.tab(PodTab.BUILD); f.controller.tab(PodTab.DRAFT); f.controller.refresh(); f.deliver()
        assertEquals(column, f.controller.draftChoice())
        f.fire()
        assertEquals(listOf<Any>(SetPodDraftChoice(attempt, column)), f.api.calls.filter { it.first == "choice" }.map { it.second })
        // Only the grid you pick from now takes a choice
        f.controller.choose(DraftChoice.Line("grid-1", 0, GridLine(GridLineType.ROW, 0)))
        assertEquals(column, f.controller.draftChoice())
        // After a restart the server's copy comes back, and nothing is taken by itself
        f.controller.clear()
        f.api.saved = gridDetail().copy(draftChoice = row); f.api.calls.clear(); f.open()
        assertEquals(row, f.controller.draftChoice())
        assertTrue(f.api.calls.none { it.first == "grid" })
        // A saved line of a grid that has moved on is dropped
        f.controller.clear()
        f.api.saved = gridDetail().copy(draftChoice = row.copy(picks = 1)); f.open()
        assertNull(f.controller.draftChoice())
        // The pick spends the choice: no save of it goes out, and it is gone once the grid has moved on
        f.controller.choose(column); f.controller.gridSelect("grid-0", GridLineType.COLUMN, 2); f.api.calls.clear(); f.fire(); f.deliver()
        assertEquals(listOf("grid"), f.api.calls.map { it.first })
        assertNull(f.controller.draftChoice())
    }

    private fun rotisserieDetail(turn: Int = 0, choice: DraftChoice? = null) = detail().copy(settings = DraftSettings.rotisserie(), draft = null,
        limited = LimitedView(DraftMode.ROTISSERIE, self.accountId, listOf(self.accountId, other.accountId), emptyList(), false,
            currentPlayer = self.accountId, turn = turn, turns = 10, board = List(4) { LimitedSlot(copy.copy(id = "pool-$it")) }),
        draftChoice = choice)

    // DRF-069, DRF-152: a Rotisserie card chosen before Confirm is kept like a Grid line, and a refused save is dropped quietly
    @Test fun rotisserieCardIsKeptUntilItsTurnMovesOnAndARefusedSaveIsDropped(): Unit = Fixture().use { f ->
        f.api.saved = rotisserieDetail(); f.open()
        val card = DraftChoice.Card(0, "pool-2")
        f.controller.choose(card)
        f.controller.tab(PodTab.BUILD); f.controller.tab(PodTab.DRAFT)
        assertEquals(card, f.controller.draftChoice())
        f.api.choiceFailure = "choice_unavailable"
        f.fire(); f.deliver()
        assertNull(f.controller.state.error)
        assertTrue(f.timers.isEmpty())
        assertEquals(card, f.controller.draftChoice())
        // A card of another turn is not taken; clearing on purpose is kept over the server's copy
        f.controller.choose(DraftChoice.Card(1, "pool-1"))
        assertEquals(card, f.controller.draftChoice())
        f.controller.choose(null)
        f.api.saved = rotisserieDetail(choice = card); f.controller.refresh(); f.deliver()
        assertNull(f.controller.draftChoice())
        // Restored after a restart while its turn lasts, dropped once it has moved on
        f.controller.clear(); f.open()
        assertEquals(card, f.controller.draftChoice())
        f.api.saved = rotisserieDetail(turn = 1, choice = card); f.controller.refresh(); f.deliver()
        assertNull(f.controller.draftChoice())
    }

    @Test fun rejectedGridSelectionKeepsBoardAndReleasesControls() = Fixture().use { f ->
        f.api.saved = gridDetail(); f.api.gridFailure = "empty_line"; f.open()
        val before = f.controller.state.detail!!.grid
        f.controller.gridSelect("grid-0", GridLineType.ROW, 0); f.deliver()
        assertEquals(before, f.controller.state.detail!!.grid)
        assertNotNull(f.controller.state.error)
        assertFalse(f.controller.state.uncertain)
        assertFalse(f.controller.state.picking)
        assertEquals(0, f.controller.state.pending)
    }

    @Test fun ambiguousGridSelectionRetriesOriginalRequestAndExpiredAttemptRefreshes() {
        Fixture().use { f ->
            f.api.saved = gridDetail(); f.api.gridFailure = "network"; f.open()
            f.controller.gridSelect("grid-0", GridLineType.ROW, 2); f.deliver()
            assertTrue(f.controller.state.uncertain)
            assertTrue(f.controller.state.picking)
            val original = f.api.calls.first().second as SelectPodGrid
            assertTrue(f.api.calls.all { it.second == original })
            f.api.gridFailure = null; f.controller.retry(); f.deliver()
            assertEquals(original, f.api.calls.last().second)
            assertFalse(f.controller.state.uncertain)
            assertFalse(f.controller.state.picking)
        }
        Fixture().use { f ->
            f.api.saved = gridDetail(); f.open()
            f.api.gridFailure = "draft_attempt_expired"
            f.api.saved = detail(PodPhase.SETUP)
            f.controller.gridSelect("grid-0", GridLineType.ROW, 0); f.deliver()
            assertEquals(PodPhase.SETUP, f.controller.state.detail!!.phase)
            assertNull(f.controller.state.detail!!.grid)
            assertEquals(0, f.controller.state.pending)
        }
    }

    // DRF-035
    @Test fun gridMemberStatusUsesPickingFlagAndStartRequiresTwoToFourMembers() {
        assertEquals("picking", podMemberStatus(PodMember(self, picking = true), PodPhase.DRAFTING, DraftMode.GRID))
        assertEquals("waiting", podMemberStatus(PodMember(self, packsWaiting = 3), PodPhase.DRAFTING, DraftMode.GRID))
        for (count in 1..8) {
            val pod = detail(PodPhase.SETUP).copy(settings = DraftSettings.grid(), members = List(count) { PodMember(self) })
            assertEquals(count in 2..4, podCanStart(pod))
        }
    }

    // DRF-093
    @Test fun freshAwardsJoinMainWithoutLosingQueuedBuildIntents() = Fixture().use { f ->
        f.open()
        f.controller.move("copy", PodDeckCategory.MAYBE)
        f.api.saved = f.api.saved.copy(build = PodDeckRules.withAwards(f.api.saved.build!!, listOf("copy", "new-award")))
        f.deliver()
        val build = f.controller.state.detail!!.build!!
        assertEquals(PodDeckCategory.MAYBE, build.copies.first { it.copyId == "copy" }.category)
        assertEquals(PodDeckCategory.MAIN, build.copies.first { it.copyId == "new-award" }.category)
    }

    // DRF-319, DRF-032: the creator's Game settings in setup go to the server with the pod's settings; a preset (draft settings
    // and source) applied afterwards keeps them
    @Test fun setupSendsThePodsGameSettingsAndAPresetKeepsThem() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        val games = AssumeReveals(reshuffleOnUndo = false, hands = true)
        f.controller.editSettings { it.copy(gameSettings = games) }
        f.controller.applyPreset(preset("Glimpse", DraftSettings.glimpse()))
        assertEquals(DraftSettings.glimpse().copy(gameSettings = games), f.controller.state.setup!!.settings)
        f.controller.flushSetup(); f.deliver()
        assertEquals(DraftSettings.glimpse().copy(gameSettings = games), (f.api.calls.single { it.second is UpdatePod }.second as UpdatePod).settings)
    }

    @Test fun setupSendsLatestFullSettingsAndRetainsNewerUnsentEdits() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.editSetup(name = "Changed", settings = DraftSettings.glimpse())
        assertTrue(f.api.calls.isEmpty())
        f.controller.flushSetup()
        f.controller.editSetup(name = "Newer")
        f.deliver()
        val request = f.api.calls.single().second as UpdatePod
        assertEquals("Changed", request.name); assertEquals(DraftSettings.glimpse(), request.settings)
        assertEquals("Newer", f.controller.state.setup!!.name)
        f.controller.flushSetup(); f.deliver()
        assertNull(f.controller.state.setup)
        assertEquals("Newer", f.controller.state.detail!!.name)
    }

    @Test fun createUsesSuggestedNameAndPreselectedCubeAndAcceptDeclineUseTheirRoutes() = Fixture(PodPhase.SETUP).use { f ->
        f.controller.newPod(cube.id); f.deliver()
        assertEquals(cube.id, f.controller.state.creating!!.cubeId)
        assertEquals(listOf(cube), f.controller.state.cubes)
        f.controller.applyPreset(preset("Glimpse", DraftSettings.glimpse())); f.controller.create(); f.deliver()
        assertEquals(CreatePod((f.api.calls.single().second as CreatePod).requestId, "Fantasy name", cube.id, DraftMode.BOOSTER,
            settings = DraftSettings.glimpse()), f.api.calls.single().second)
        assertEquals(id, f.controller.state.selected)
        f.controller.back(); f.deliver()
        f.controller.respond(id, false); f.deliver()
        f.controller.respond(id, true); f.deliver()
        assertEquals(listOf("create", "decline", "accept"), f.api.calls.map { it.first })
        assertEquals(id, f.controller.state.selected)
    }

    private val invitee = AccountIdentity(UUID.randomUUID().toString(), "Carol")

    // DRF-036
    @Test fun autoStartArmsOnlyWithPendingInvitationsAndCancels() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.autoStart(true); f.deliver()
        assertTrue(f.api.calls.isEmpty()) // nobody pending: the ordinary Start draft applies
        f.api.saved = f.api.saved.copy(pendingInvitations = listOf(invitee)); f.controller.refresh(); f.deliver()
        assertEquals("Start when everyone accepts", podAutoStartLabel(f.controller.state.detail!!))
        f.controller.autoStart(true); f.deliver()
        assertEquals(SetPodAutoStart((f.api.calls.single().second as SetPodAutoStart).requestId, true), f.api.calls.single().second)
        assertTrue(f.controller.state.detail!!.autoStart)
        assertEquals("Starts when 1 more accept · Cancel", podAutoStartLabel(f.controller.state.detail!!))
        f.controller.autoStart(false); f.deliver()
        assertEquals(listOf(true, false), f.api.calls.map { (it.second as SetPodAutoStart).enabled })
        assertFalse(f.controller.state.detail!!.autoStart)
        // Unsaved setup edits block arming like they block Start.
        f.controller.editSetup(name = "Renamed"); f.controller.autoStart(true)
        assertEquals(2, f.api.calls.count { it.first == "autoStart" })
    }

    // DRF-038
    @Test fun startNowConfirmationStartsWithPendingInvitationsAndSaysTheyAreCancelled() = Fixture(PodPhase.SETUP).use { f ->
        f.api.saved = f.api.saved.copy(pendingInvitations = listOf(invitee))
        f.open()
        val text = podConfirmationText(PodConfirmation.START, f.controller.state.detail!!)
        assertEquals("Start the draft now with the 2 accepted members? The pending invitation will be cancelled.", text)
        f.controller.requestConfirmation(PodConfirmation.START); f.controller.confirm(); f.deliver()
        assertEquals("start", f.api.calls.single().first)
        assertEquals(PodPhase.DRAFTING, f.controller.state.detail!!.phase)
        assertNull(f.controller.state.confirmation)
    }

    // DRF-037, DRF-137
    @Test fun autoStartOffHintRefreshesAndNoticeTextExplainsWhy() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        val reads = f.api.reads
        f.api.saved = f.api.saved.copy(autoStartOff = PodAutoStartOff("declined", other))
        f.controller.hint(ActivityHint("4", ActivityKind.POD_AUTO_START_OFF, id, UUID.randomUUID().toString())); f.deliver()
        assertTrue(f.api.reads > reads)
        assertEquals(PodAutoStartOff("declined", other), f.controller.state.detail!!.autoStartOff)
        assertEquals("Bob declined; auto-start is off", podAutoStartOffText(f.controller.state.detail!!.autoStartOff!!))
        assertEquals("Could not start automatically: the source does not have enough cards. Auto-start is off",
            podAutoStartOffText(PodAutoStartOff("insufficient_supply")))
        assertEquals("Auto-start off — Pod", podActivityText(ActivityKind.POD_AUTO_START_OFF, "Pod"))
    }

    // DRF-030 (owner, 2026-11-22): inviting from the pod's picker keeps it open and shows the player invited at once; a second
    // tap on someone invited sends nothing; Back closes the picker
    @Test fun invitingKeepsThePickerOpenAndShowsThePlayerInvitedAtOnce() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.chooseMember(true)
        f.controller.invite(invitee)
        assertTrue(f.controller.state.choosingMember)
        // Before the server's answer
        assertEquals(listOf(invitee), f.controller.state.detail!!.pendingInvitations)
        f.controller.invite(invitee)
        f.api.saved = f.api.saved.copy(pendingInvitations = listOf(invitee)); f.deliver()
        assertEquals(listOf("invite"), f.api.calls.map { it.first })
        assertEquals(InviteToPod((f.api.calls.single().second as InviteToPod).requestId, invitee.accountId), f.api.calls.single().second)
        assertTrue(f.controller.state.choosingMember)
        assertEquals(listOf(invitee), f.controller.state.detail!!.pendingInvitations)
        f.controller.back()
        assertFalse(f.controller.state.choosingMember)
    }

    // DRF-307 (owner, 2026-11-22): the creator's ✕ on a pending invitation cancels it, gone from the list at once; a refusal
    // brings the row back with its reason
    @Test fun cancellingAnInvitationRemovesItsRowAtOnce() = Fixture(PodPhase.SETUP).use { f ->
        f.api.saved = f.api.saved.copy(pendingInvitations = listOf(invitee))
        f.open()
        f.controller.cancelInvitation(invitee)
        assertEquals(emptyList(), f.controller.state.detail!!.pendingInvitations, "gone before the server's answer")
        f.deliver()
        assertEquals(PodAccountRequest((f.api.calls.single().second as PodAccountRequest).requestId, invitee.accountId), f.api.calls.single().second)
        assertEquals(emptyList(), f.controller.state.detail!!.pendingInvitations)
        // Refused (here: the draft started meanwhile): the row comes back with the reason
        f.api.saved = f.api.saved.copy(pendingInvitations = listOf(invitee)); f.controller.refresh(); f.deliver()
        f.api.leavingFailure = "not_setup"
        f.controller.cancelInvitation(invitee); f.deliver()
        assertEquals(listOf(invitee), f.controller.state.detail!!.pendingInvitations)
        assertEquals("The draft has already started.", f.controller.state.error)
    }

    // DRF-308 (owner, 2026-11-22): the creator's ✕ on a member asks first; confirmed, the member is gone at once and the server
    // asked to remove them; not confirmed, nothing is sent
    @Test fun removingAMemberIsConfirmedFirst() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.controller.requestRemoval(other)
        assertEquals(other, f.controller.state.removing)
        assertEquals("Remove Bob from Pod?", podRemovalText(other, f.controller.state.detail!!))
        f.controller.dismissRemoval()
        assertNull(f.controller.state.removing)
        f.deliver()
        assertEquals(emptyList(), f.api.calls)
        f.controller.requestRemoval(other)
        f.controller.confirmRemoval()
        assertNull(f.controller.state.removing)
        assertEquals(listOf(self), f.controller.state.detail!!.members.map { it.account }, "gone before the server's answer")
        f.deliver()
        assertEquals(listOf("removeMember"), f.api.calls.map { it.first })
        assertEquals(other.accountId, (f.api.calls.single().second as PodAccountRequest).accountId)
        assertEquals(listOf(self), f.controller.state.detail!!.members.map { it.account })
    }

    // DRF-308, DRF-137: the removed member's open pod closes at its next read, as a destroyed pod's does; their notice names it
    @Test fun aRemovedMembersOpenPodCloses() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        f.api.missing = true
        f.controller.refresh(); f.deliver()
        assertNull(f.controller.state.selected)
        assertEquals("This pod is no longer available.", f.controller.state.notice)
        assertEquals("Removed from Pod", podActivityText(ActivityKind.POD_MEMBER_REMOVED, "Pod"))
    }

    // DRF-296 (owner, 2026-11-22 and 2026-11-23): Add bot adds a bot seat up to the mode's most (Booster 7); a bot row's ✕ removes one
    @Test fun addBotAndTheBotCrossChangeTheBotSeats() = Fixture(PodPhase.SETUP).use { f ->
        f.open()
        repeat(8) { f.controller.addBot() }
        assertEquals(7, f.controller.state.detail!!.settings.bots)
        f.controller.removeBot("Bot 2")
        assertEquals(6, f.controller.state.detail!!.settings.bots)
        f.controller.flushSetup(); f.deliver()
        assertEquals(6, f.api.saved.settings.bots)
    }

    // DRF-039
    @Test fun startInviteAndConfirmedLifecycleActionsHaveRequestsAndRefresh() {
        Fixture(PodPhase.SETUP).use { f ->
            f.open(); assertTrue(podCanStart(f.controller.state.detail!!))
            f.controller.invite(other); f.deliver(); f.controller.start(); f.deliver()
            assertEquals(listOf("invite", "start"), f.api.calls.map { it.first })
            assertEquals(PodPhase.DRAFTING, f.controller.state.detail!!.phase)
        }
        for (action in PodConfirmation.entries - PodConfirmation.START) Fixture(if (action == PodConfirmation.SUBMIT) PodPhase.DRAFTED else PodPhase.DRAFTING).use { f ->
            f.open(); f.controller.requestConfirmation(action)
            assertTrue(f.api.calls.isEmpty())
            val text = podConfirmationText(action, f.api.saved)
            if (action == PodConfirmation.LEAVE) assertEquals("This cancels the draft for all 2 players and discards all picks.", text)
            f.controller.dismissConfirmation(); assertNull(f.controller.state.confirmation)
            f.controller.confirm(); assertTrue(f.api.calls.isEmpty())
            f.controller.requestConfirmation(action); f.controller.confirm(); f.deliver()
            val expected = when (action) { PodConfirmation.DESTROY -> "destroy"; PodConfirmation.LEAVE -> "leave"; PodConfirmation.CANCEL -> "cancel"; PodConfirmation.SUBMIT -> "submit"; PodConfirmation.START -> "start" }
            assertEquals(expected, f.api.calls.single().first)
            val input = f.api.calls.single().second
            if (input is PodDraftRequest) { assertEquals(attempt, input.draftAttemptId); assertTrue(DeckValidation.uuid(input.requestId)) }
            else if (input is SubmitPodDeck) { assertEquals(attempt, input.draftAttemptId); assertTrue(DeckValidation.uuid(input.requestId)) }
            else assertTrue(DeckValidation.uuid((input as PodRequest).requestId))
            assertNull(f.controller.state.confirmation)
            if (action in listOf(PodConfirmation.DESTROY, PodConfirmation.LEAVE)) assertNull(f.controller.state.selected)
            if (action == PodConfirmation.SUBMIT) { assertTrue(f.controller.state.detail!!.submitted); f.controller.move("copy", PodDeckCategory.SIDE); assertEquals(1, f.api.calls.size) }
        }
    }

    @Test fun podHintsRefreshDetailAndListAndMissingPodFallsBackToList() = Fixture().use { f ->
        f.open(); f.api.saved = f.api.saved.copy(name = "Other device")
        f.controller.hint(ActivityHint("1", ActivityKind.GAME, id, attempt)); f.deliver()
        assertEquals(1, f.api.reads)
        f.controller.hint(ActivityHint("2", ActivityKind.POD_YOUR_PICK, id, attempt)); f.deliver()
        assertEquals("Other device", f.controller.state.detail!!.name)
        assertEquals("Other device", f.controller.state.pods.single().name)
        f.api.missing = true
        f.controller.hint(ActivityHint("3", ActivityKind.POD_DESTROYED, id, attempt)); f.deliver()
        assertNull(f.controller.state.selected); assertEquals("Pod destroyed", f.controller.state.notice)
    }

    @Test fun logoutFencesLatePrivateDetailAndStopsSubsequentCalls() = Fixture().use { f ->
        f.api.afterRead = { f.controller.clear(); f.token = null }
        f.controller.open(id); f.deliver()
        assertNull(f.controller.state.detail); assertTrue(f.controller.state.pods.isEmpty())
        assertFalse(f.controller.state.loading)
    }

    @Test fun rejectedCredentialBeforeFailureCompletionDoesNotLeavePodLoadingAfterSignIn() = Fixture().use { f ->
        f.api.afterRead = { f.token = null; throw PodFailure("authentication_required") }
        f.controller.open(id); f.deliver()
        assertFalse(f.controller.state.loading)
        assertNull(f.controller.state.detail)
        f.api.afterRead = {}; f.token = "new-token"
        f.controller.shown(); f.deliver()
        assertEquals(id, f.controller.state.detail?.id)
        assertFalse(f.controller.state.loading)
    }

    @Test fun credentialChangeBeforeSuccessfulCompletionAlsoReleasesFlight() = Fixture().use { f ->
        f.controller.open(id); f.worker.drain()
        f.token = "new-token"
        f.posts.removeFirst()()
        assertFalse(f.controller.state.loading)
        assertNull(f.controller.state.detail)
        f.controller.refresh(); f.deliver()
        assertEquals(id, f.controller.state.detail?.id)
    }

    @Test fun rejectedWriteRetainsItsIdentityAndCanBeRetriedAfterSigningBackIn() = Fixture().use { f ->
        f.open()
        f.api.afterRead = { f.token = null; throw PodFailure("authentication_required") }
        f.controller.move("copy", PodDeckCategory.SIDE); f.deliver()
        assertFalse(f.controller.state.loading)
        assertTrue(f.controller.state.uncertain)
        assertEquals(1, f.controller.state.pending)
        val original = f.api.calls.single().second as MovePodCopy
        f.token = "new-token"; f.api.afterRead = {}
        f.controller.retry(); f.deliver()
        assertEquals(listOf(original, original), f.api.calls.map { it.second })
        assertFalse(f.controller.state.loading)
        assertFalse(f.controller.state.uncertain)
        assertEquals(0, f.controller.state.pending)
        assertEquals(PodDeckCategory.SIDE, f.controller.state.detail?.build?.copies?.single()?.category)
    }

    @Test fun lateOldCompletionCannotResetOrPopulateNewFlightAfterCredentialChangeOrClear() {
        for (clear in listOf(false, true)) Fixture().use { f ->
            f.controller.open(id); f.worker.drain()
            f.token = "new-token"
            if (clear) f.controller.clear()
            f.api.saved = f.api.saved.copy(name = "Fresh")
            f.controller.open(id)
            f.posts.removeFirst()()
            assertTrue(f.controller.state.loading)
            assertNull(f.controller.state.detail)
            f.deliver()
            assertEquals("Fresh", f.controller.state.detail?.name)
            assertFalse(f.controller.state.loading)
        }
    }

    @Test fun returningToNewPodReloadsCubesWithoutDiscardingTheDraft() = Fixture().use { f ->
        f.sources = emptyList()
        f.controller.newPod(); f.deliver()
        assertTrue(f.controller.state.cubesLoaded)
        assertTrue(f.controller.state.cubes.isEmpty())
        f.controller.newName("My draft")
        f.sources = listOf(cube)
        f.controller.shown(); f.deliver()
        assertEquals(listOf(cube), f.controller.state.cubes)
        assertEquals("My draft", f.controller.state.creating?.name)
        f.controller.newCube(cube.id); f.controller.create(); f.deliver()
        assertEquals(cube.id, (f.api.calls.single().second as CreatePod).cubeId)
    }

    // DRF-074
    @Test fun avatarBadgeShowsCheckDigitsAndNinePlus() {
        assertEquals(listOf("✓", "1", "9", "9+", "9+"), listOf(0, 1, 9, 10, 270).map(::podBadgeText))
    }

    @Test fun packCountsUseSingularOnlyForOneInRowsAndMemberBadges() {
        for (count in listOf(0, 1, 2, 12)) {
            val text = "$count ${if (count == 1) "pack" else "packs"}"
            assertEquals(text, podPackCount(count))
            assertEquals("Your pick · $text", podStatus(summary(detail()).copy(packsWaiting = count)))
            if (count > 0) assertEquals("picking · $text", podMemberStatus(PodMember(self, count), PodPhase.DRAFTING))
        }
    }

    // DRF-077
    @Test fun completionOpensBuildAndCancellationNoticeSurvivesUntilNextOpen() = Fixture().use { f ->
        f.open(); f.api.saved = f.api.saved.copy(phase = PodPhase.DRAFTED)
        f.controller.hint(ActivityHint("1", ActivityKind.POD_DRAFT_COMPLETE, id, attempt)); f.deliver()
        assertEquals(PodTab.BUILD, f.controller.state.tab)
        f.controller.back(); f.deliver()
        f.api.saved = detail(PodPhase.SETUP)
        f.controller.hint(ActivityHint("2", ActivityKind.POD_DRAFT_CANCELLED, id, attempt)); f.deliver()
        f.open()
        assertEquals("Draft cancelled", f.controller.state.notice)
        assertNull(f.controller.state.detail!!.draft)
    }

    private fun preset(name: String, settings: DraftSettings = DraftSettings(), cubeId: String? = null, missing: Boolean = false,
        setCode: String? = null) = PodPreset(UUID.randomUUID().toString(), name, settings, cubeId,
        if (cubeId != null && !missing) cube.name else null, missing, setCode, setCode?.let { "Test set" }, "2026-10-30T00:00:00Z")

    // DRF-032
    @Test fun savingAPresetStoresTheNewPodFormWithoutItsName() = Fixture().use { f ->
        f.controller.newPod(cube.id); f.deliver()
        f.controller.applyPreset(preset("Glimpse", DraftSettings.glimpse()))
        f.controller.newSettings { it.copy(librarians = 2, librarianDefinition = definition, sideboardLimit = 7) }
        val presets = f.controller.presets
        presets.open(); f.deliver()
        assertTrue(presets.state.loaded); assertTrue(presets.state.presets.isEmpty())
        assertEquals("Booster · Cube · 9×15", presets.formSummary)
        presets.startSave()
        assertEquals(PodPresetPrompt.Name(), presets.state.prompt)
        presets.submitName("   ")
        assertNotNull(presets.state.error); assertTrue(f.api.calls.isEmpty())
        presets.submitName("  Cube glimpse ")
        assertEquals("Saving…", presets.state.busy)
        f.deliver()
        val input = f.api.calls.single().second as SavePodPreset
        // The form's settings as they are: the server keeps a preset without the Librarian's card data
        assertEquals(SavePodPreset("Cube glimpse", DraftSettings.glimpse().copy(librarians = 2, librarianDefinition = definition, sideboardLimit = 7), cube.id), input)
        assertNull(presets.state.prompt); assertNull(presets.state.busy)
        assertEquals(listOf("Cube glimpse"), presets.state.presets.map { it.name })
        assertEquals("Booster · Cube · 9×15", podPresetSummary(presets.state.presets.single()))
        // The list stays open; the form itself is untouched.
        assertTrue(presets.state.open)
        assertEquals(DraftMode.BOOSTER, f.controller.state.creating!!.mode)
    }

    // DRF-031, DRF-200, DRF-032, DRF-202, DRF-033 (owner, 2026-11-14): Glimpse is an ordinary preset of the account's: without a source it keeps
    // the chosen one, its settings are its own, and it is replaced, renamed and deleted like any other
    @Test fun glimpseIsAnOrdinaryPreset() = Fixture().use { f ->
        f.api.presets += preset("Glimpse", DraftSettings.glimpse())
        f.controller.newPod(cube.id); f.deliver()
        f.controller.newSettings { it.copy(packsPerPlayer = 5, librarians = 2, sideboardLimit = 7) }
        val presets = f.controller.presets
        presets.open(); f.deliver()
        assertEquals(listOf("Glimpse"), presets.state.filtered.map { it.name })
        presets.choose(presets.state.filtered.single { it.name == "Glimpse" })
        val draft = f.controller.state.creating!!
        assertEquals(cube.id, draft.cubeId)
        assertEquals(DraftSettings.glimpse(), draft.settings)
        presets.open(); f.deliver()
        presets.startSave(); presets.submitName("glimpse")
        assertEquals(PodPresetPrompt.Overwrite("glimpse", "Glimpse"), presets.state.prompt)
        presets.cancelPrompt()
        val glimpse = presets.state.filtered.single()
        presets.startRename(glimpse); assertEquals(PodPresetPrompt.Name(glimpse), presets.state.prompt)
        presets.cancelPrompt()
        presets.startDelete(glimpse); assertEquals(PodPresetPrompt.Delete(glimpse), presets.state.prompt)
    }

    // DRF-033
    @Test fun savingUnderAnExistingNameAsksBeforeReplacingIt() = Fixture().use { f ->
        val old = preset("Weekly cube", cubeId = cube.id)
        f.api.presets += old
        f.controller.newPod(cube.id); f.deliver()
        f.controller.newSettings { it.copy(packsPerPlayer = 4) }
        val presets = f.controller.presets
        presets.open(); f.deliver()
        presets.startSave(); presets.submitName("WEEKLY CUBE")
        assertEquals(PodPresetPrompt.Overwrite("WEEKLY CUBE", "Weekly cube"), presets.state.prompt)
        assertTrue(f.api.calls.isEmpty())
        presets.cancelPrompt()
        assertNull(presets.state.prompt)
        presets.startSave(); presets.submitName("Weekly cube"); presets.confirmOverwrite(); f.deliver()
        assertTrue((f.api.calls.single().second as SavePodPreset).overwrite)
        assertEquals(4, presets.state.presets.single().settings.packsPerPlayer)
        assertEquals(old.id, presets.state.presets.single().id)
        // Another device took the name between listing and saving: the server's refusal leads to the same question.
        f.api.calls.clear(); f.api.presetFailure = "preset_exists"
        presets.startSave(); presets.submitName("Fresh name"); f.deliver()
        assertEquals(PodPresetPrompt.Overwrite("Fresh name"), presets.state.prompt)
        assertFalse((f.api.calls.single().second as SavePodPreset).overwrite)
    }

    // DRF-033
    @Test fun presetsAreRenamedAndDeletedAfterConfirmation() = Fixture().use { f ->
        val first = preset("Alpha"); val second = preset("Beta")
        f.api.presets += listOf(first, second)
        f.controller.newPod(); f.deliver()
        val presets = f.controller.presets
        presets.open(); f.deliver()
        presets.startRename(first)
        presets.submitName("beta")
        assertEquals("Another preset is already called “Beta”.", presets.state.error)
        assertTrue(f.api.calls.isEmpty())
        presets.submitName("Gamma"); f.deliver()
        assertEquals(RenamePodPreset("Gamma"), f.api.calls.single().second)
        assertEquals(listOf("Beta", "Gamma"), presets.state.presets.map { it.name })
        presets.startDelete(second)
        assertEquals(PodPresetPrompt.Delete(second), presets.state.prompt)
        presets.confirmDelete(); f.deliver()
        assertEquals(listOf("Gamma"), presets.state.presets.map { it.name })
        assertNull(presets.state.prompt)
        // A preset deleted elsewhere: say so and show the current list.
        f.api.presets.clear()
        presets.startDelete(presets.state.presets.single()); presets.confirmDelete(); f.deliver()
        assertEquals("That preset no longer exists.", presets.state.error)
        assertTrue(presets.state.presets.isEmpty())
    }

    @Test fun loadingACubePresetFillsTheNewPodFormButKeepsTheName() = Fixture().use { f ->
        f.controller.newPod(); f.deliver()
        f.controller.newName("Friday")
        val settings = DraftSettings.grid().copy(grids = 12, twoPicks = true)
        f.api.presets += preset("Grid night", settings, cube.id)
        val presets = f.controller.presets
        presets.open(); f.deliver()
        presets.choose(presets.state.presets.single())
        assertFalse(presets.state.open)
        assertEquals(NewPodDraft("Friday", cube.id, DraftMode.GRID, null, settings), f.controller.state.creating)
        f.controller.create(); f.deliver()
        val created = f.api.calls.last().second as CreatePod
        assertEquals(listOf("Friday", cube.id, settings), listOf(created.name, created.cubeId, created.settings))
    }

    @Test fun loadingASetPresetChoosesTheSetByItsCode() = Fixture().use { f ->
        f.controller.newPod(cube.id); f.deliver()
        f.controller.presets.open(); f.deliver()
        f.controller.applyPreset(preset("Set booster", DraftSettings().copy(packsPerPlayer = 4), setCode = "TST"))
        assertNull(f.controller.state.creating!!.cubeId)
        assertNull(f.controller.state.sourcePreview)
        f.deliver()
        assertTrue(f.sets.calls.isEmpty(), "a set goes by its code: nothing is loaded")
        assertEquals("TST", f.controller.state.creating!!.set?.code)
        assertEquals(4, f.controller.state.creating!!.settings.packsPerPlayer)
        assertNull(f.controller.state.sourcePreview)
        // Saving again remembers the set by its code.
        val presets = f.controller.presets
        presets.startSave(); presets.submitName("Again"); f.deliver()
        val input = f.api.calls.last().second as SavePodPreset
        assertEquals(listOf<Any?>("TST", "Test set", null), listOf(input.setCode, input.setName, input.cubeId))
    }

    @Test fun loadingAPresetWhoseCubeIsGoneAsksForAnotherSource() = Fixture().use { f ->
        f.controller.newPod(cube.id); f.deliver()
        val settings = DraftSettings.glimpse()
        f.controller.applyPreset(preset("Old cube", settings, UUID.randomUUID().toString(), missing = true))
        val draft = f.controller.state.creating!!
        assertEquals(listOf(null, null, settings), listOf(draft.cubeId, draft.set, draft.settings))
        assertTrue(f.controller.setPicker.state.open)
        assertEquals("The cube of “Old cube” no longer exists. Choose a set or cube.", f.controller.state.sourceHint)
        f.deliver()
        f.controller.chooseCube(cube.id)
        assertNull(f.controller.state.sourceHint)
        assertEquals(cube.id, f.controller.state.creating!!.cubeId)
    }

    @Test fun setupPresetsSaveThePodSourceAndLoadIntoPendingSetupEdits() = Fixture(PodPhase.SETUP).use { f ->
        f.open(); f.controller.loadCubes(); f.deliver()
        val presets = f.controller.presets
        presets.open(); f.deliver()
        // The pod keeps a copy of its cube; the player's cube of the same name is the one remembered.
        presets.startSave(); presets.submitName("From setup"); f.deliver()
        assertEquals(SavePodPreset("From setup", DraftSettings(), cube.id), f.api.calls.single().second)
        f.api.calls.clear()
        presets.choose(preset("Glimpse", DraftSettings.glimpse()))
        assertEquals(DraftSettings.glimpse(), f.controller.state.detail!!.settings)
        f.controller.flushSetup(); f.deliver()
        val update = f.api.calls.single().second as UpdatePod
        assertEquals(listOf(DraftSettings.glimpse(), null, null), listOf(update.settings, update.cubeId, update.setCode))
    }
}
