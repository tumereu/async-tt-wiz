package org.asyncttwiz.android

import kotlin.test.*
import kotlin.test.Test
import org.asyncttwiz.protocol.*

class ActivityDeliveryTest {
    private class Store : ActivityDeliveryStore {
        var cursor: String? = null
        val marks = mutableMapOf<String, ActivityWatermark>()
        var writable = true
        override fun cursor() = cursor
        override fun watermark(key: String) = marks[key]
        override fun save(cursor: String, marks: Map<String, ActivityWatermark>): Boolean {
            if (!writable) return false
            this.cursor = cursor; this.marks.putAll(marks); return true
        }
    }
    private val alice = ActivityOwner("alice", "session-1")
    private val bob = ActivityOwner("bob", "session-2")
    private fun hint(id: Long, group: String = "group-1", kind: ActivityKind = ActivityKind.GAME, game: String = "game") =
        ActivityHint(id.toString(), kind, game, group, "opponent")
    private fun page(vararg hints: ActivityHint, reset: Boolean = false, cursor: String = hints.lastOrNull()?.activityId ?: "0") =
        ActivityPage(hints.toList(), cursor, "0", reset, false)

    @Test fun serverReadyNoticesSurviveAnAdvancedSyncCursorAndAlertAgainOnlyOnNewYourMove() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val content = GameNoticeContent("Game", "Opponent", "2026-10-27T12:00:00Z", false)
        val first = hint(1).copy(notice = content)
        delivery.apply(alice, page(first).copy(readyNotices = emptyList())) { true }
        assertEquals("1", store.cursor); assertTrue(posted.isEmpty())
        delivery.apply(alice, page(cursor = "1").copy(readyNotices = listOf(first))) { true }
        assertEquals(1, posted.size); assertFalse(posted.last().silent)
        delivery.apply(alice, page(cursor = "1").copy(readyNotices = listOf(first))) { true }
        assertEquals(1, posted.size)
        fun next(id: Long, move: Boolean) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "new-group-$id").copy(notice = content.copy(yourMove = move))))) { true }
        next(2, false); assertTrue(posted.last().silent)
        next(3, true); assertFalse(posted.last().silent)
        next(4, true); assertTrue(posted.last().silent)
        delivery.display("game", true)
        next(5, true); assertEquals(4, posted.size)
        delivery.display("game", false)
        next(6, true); assertEquals(5, posted.size); assertFalse(posted.last().silent)
    }

    // LOB-074
    @Test fun firstNoticeAfterOpeningTheGameAndWaitingRemindersAlertAgain() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val content = GameNoticeContent("Game", "Opponent", "2026-10-27T12:00:00Z", false)
        fun next(id: Long, notice: GameNoticeContent = content) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "group-$id").copy(notice = notice)))) { true }
        next(1); next(2)
        assertEquals(listOf(false, true), posted.map { it.silent })
        // Opened mid-way through the opponent's moves, then closed: their next move alerts again.
        delivery.display("game", true); delivery.display(null, true)
        next(3); assertFalse(posted.last().silent)
        next(4); assertTrue(posted.last().silent, "Later updates of that shown notice stay quiet")
        // The waiting reminder replaces the shown notice under the same key and alerts.
        next(5, content.copy(reminder = true))
        assertFalse(posted.last().silent); assertEquals("game:game", posted.last().key)
        assertEquals(1, posted.map { it.key }.distinct().size)
        // A reminder and a newer move in one poll: the newer text is shown, still alerting.
        delivery.apply(alice, page(cursor = "7").copy(readyNotices = listOf(hint(7, "group-7").copy(notice = content),
            hint(6, "group-6").copy(notice = content.copy(reminder = true))))) { true }
        assertEquals("7", posted.last().hint.activityId); assertFalse(posted.last().silent)
    }

    // LOB-111
    @Test fun gameOverNoticeAlertsEvenWhenReplacingAShownMoveNotice() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val content = GameNoticeContent("Game", "Opponent", "2026-10-27T12:00:00Z", false)
        fun next(id: Long, notice: GameNoticeContent = content) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "group-$id").copy(notice = notice)))) { true }
        next(1); next(2)
        assertTrue(posted.last().silent)
        next(3, content.copy(gameOver = SuggestedResult.WIN))
        assertFalse(posted.last().silent); assertEquals("game:game", posted.last().key)
    }

    // LOB-114
    @Test fun opponentReadyNoticeAlertsEvenWhenReplacingAShownMoveNotice() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val content = GameNoticeContent("Game", "Opponent", "2026-10-27T12:00:00Z", false)
        fun next(id: Long, notice: GameNoticeContent = content) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "group-$id").copy(notice = notice)))) { true }
        next(1); next(2)
        assertTrue(posted.last().silent)
        next(3, content.copy(opponentReady = true))
        assertFalse(posted.last().silent); assertEquals("game:game", posted.last().key)
    }

    // LOB-289, LOB-290 (owner, 2026-12-22): your concession accepted, and the other player waiting for you in the lobby: their
    // words, their kinds (Game over & warnings; Your move), and each alerts even when it replaces a notice still shown
    @Test fun concessionAcceptedAndLobbyWaitNoticesReadAlertAndTakeTheirKinds() {
        val content = GameNoticeContent("Friday", "Alex", "2026-12-22T12:00:00Z", false)
        val accepted = content.copy(gameOver = SuggestedResult.LOSS, concessionAccepted = true)
        assertEquals("Game over · Alex accepted your concession", gameNotificationText(accepted).text)
        assertEquals("Friday · vs Alex", gameNotificationText(accepted).title)
        val waiting = content.copy(yourMove = true, lobbyWaiting = true)
        assertEquals("Alex is ready · waiting for you in the lobby", gameNotificationText(waiting).text)
        assertEquals("Alex is ready · waiting for you in the lobby · new message", gameNotificationText(waiting.copy(newMessage = true)).text)
        fun kind(notice: GameNoticeContent) = NotificationKind.of(ActivityHint("1", ActivityKind.GAME, "g", "i", notice = notice))
        assertEquals(NotificationKind.GameOver, kind(accepted))
        assertEquals(NotificationKind.YourMove, kind(waiting))

        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val shown = content.copy(yourMove = true)
        fun next(id: Long, notice: GameNoticeContent) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "group-$id").copy(notice = notice)))) { true }
        next(1, shown); next(2, shown)
        assertTrue(posted.last().silent)
        next(3, waiting)
        assertFalse(posted.last().silent, "the lobby wait alerts")
        next(4, accepted)
        assertFalse(posted.last().silent, "so does the concession accepted")
    }

    // LOB-290, LOB-075, LOB-076 (owner, 2026-12-23): the lobby wait's reminder: its words, the Reminders kind, and it alerts though
    // it replaces the wait's notice still shown
    @Test fun aLobbyWaitsReminderReadsAndAlertsAsAReminder() {
        val waiting = GameNoticeContent("Friday", "Alex", "2026-12-23T12:00:00Z", true, lobbyWaiting = true)
        val reminder = waiting.copy(reminder = true)
        assertEquals("Alex is waiting for you in the lobby", gameNotificationText(reminder).text)
        assertEquals("Alex is waiting for you in the lobby · new message", gameNotificationText(reminder.copy(newMessage = true)).text)
        assertEquals("Friday · vs Alex", gameNotificationText(reminder).title)
        assertEquals(NotificationKind.Reminders, NotificationKind.of(ActivityHint("1", ActivityKind.GAME, "g", "i", notice = reminder)))
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        fun next(id: Long, notice: GameNoticeContent) = delivery.apply(alice, page(cursor = id.toString()).copy(
            readyNotices = listOf(hint(id, "group-$id").copy(notice = notice)))) { true }
        next(1, waiting); next(2, reminder)
        assertFalse(posted.last().silent, "the reminder alerts")
        assertEquals("Alex is waiting for you in the lobby", gameNotificationText(posted.last().hint.notice!!).text)
    }

    @Test fun pollPushOverlapRestartAndGroupExtensionUseOneReplacement() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        fun delivery() = ActivityDelivery(store) { notice ->
            assertEquals(notice.hint.identity, store.watermark(notice.key)?.identity)
            assertEquals(notice.hint.activityId.toLong(), store.watermark(notice.key)?.activity)
            posted += notice
        }.also { it.bind(alice) }
        val first = delivery()
        assertTrue(first.apply(alice, page(hint(1), hint(2), hint(3))) { true })
        assertEquals(1, posted.size); assertFalse(posted.last().silent)
        assertTrue(first.apply(alice, page(hint(3))) { true }); assertEquals(1, posted.size)
        val restarted = delivery()
        assertTrue(restarted.apply(alice, page(hint(4))) { true }); assertTrue(posted.last().silent)
        assertTrue(restarted.apply(alice, page(hint(5, "group-2"))) { true }); assertFalse(posted.last().silent)
        assertEquals(1, posted.map { it.key }.distinct().size)
    }
    // DRF-135
    @Test fun laterPodPickAndCompletionAlertAgainWithSameAttemptAndReplacementKey() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        listOf(ActivityKind.POD_YOUR_PICK, ActivityKind.POD_YOUR_PICK, ActivityKind.POD_DRAFT_COMPLETE).forEachIndexed { index, kind ->
            val page = page(hint(index + 1L, "same-attempt", kind, "pod"))
            delivery.apply(alice, page) { true }
            delivery.apply(alice, page) { true } // Poll/push overlap must not alert twice.
        }
        assertEquals(listOf(false, false, false), posted.map { it.silent })
        assertEquals(listOf("pod:pod", "pod:pod", "pod:pod"), posted.map { it.key })
    }
    // LOB-074
    @Test fun reviewIsActiveDisplayButBackgroundIsNotAndInvitesRemainIndependent() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice); it.display("game", true) }
        delivery.apply(alice, page(hint(1), hint(2, "attempt", ActivityKind.INVITATION), hint(3, game = "other"))) { true }
        assertEquals(setOf(ActivityKind.INVITATION, ActivityKind.GAME), posted.map { it.hint.kind }.toSet())
        assertTrue(posted.none { it.hint.kind == ActivityKind.GAME && it.hint.gameId == "game" })
        assertEquals(1L, store.marks["game:game"]?.activity)
        delivery.display("game", false)
        delivery.apply(alice, page(hint(4, "next-group"))) { true }
        assertEquals("game", posted.last().hint.gameId)
    }
    // DRF-138
    @Test fun openPodAndPodListSuppressTheirNotificationsOnlyWhileResumed() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        delivery.display(ActivityScreen(pod = "pod"), true)
        delivery.apply(alice, page(hint(1, "a", ActivityKind.POD_YOUR_PICK, "pod"),
            hint(2, "b", ActivityKind.POD_YOUR_PICK, "other"), hint(3, "c", ActivityKind.POD_INVITATION, "invited"))) { true }
        assertEquals(listOf("pod:other", "pod-invite:invited"), posted.map { it.key })
        assertEquals(1L, store.marks["pod:pod"]?.activity)
        delivery.display(ActivityScreen(podList = true), true)
        delivery.apply(alice, page(hint(4, "d", ActivityKind.POD_INVITATION, "another"),
            hint(5, "e", ActivityKind.POD_DRAFT_COMPLETE, "pod"))) { true }
        assertEquals(listOf("pod:other", "pod-invite:invited", "pod:pod"), posted.map { it.key })
        assertEquals(4L, store.marks["pod-invite:another"]?.activity)
        delivery.display(ActivityScreen(pod = "pod"), false)
        delivery.apply(alice, page(hint(6, "f", ActivityKind.POD_YOUR_PICK, "pod"))) { true }
        assertEquals("pod:pod", posted.last().key); assertEquals(4, posted.size)
    }
    // LOB-277 (owner, 2026-11-26): one notification per chat, a game's and a pod's apart from the game's and the pod's own; none
    // posted while that game or pod is shown in front, and opening it clears them (its keys); a filtered kind posts nothing
    @Test fun aChatHasItsOwnNotificationNotPostedWhileItsGameOrPodIsShown() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        assertEquals(listOf("game:g", "chat:g"), ActivityScreen(game = "g").keys())
        assertEquals(listOf("pod:p", "pod-chat:p"), ActivityScreen(pod = "p").keys())
        assertTrue(ActivityScreen(game = "g").shows("chat:g")); assertTrue(ActivityScreen(pod = "p").shows("pod-chat:p"))
        delivery.display(ActivityScreen(game = "g"), true)
        delivery.apply(alice, page(hint(1, "m1", ActivityKind.CHAT, "g"), hint(2, "m2", ActivityKind.CHAT, "other"),
            hint(3, "m3", ActivityKind.POD_CHAT, "p"))) { true }
        assertEquals(listOf("chat:other", "pod-chat:p"), posted.map { it.key })
        delivery.display(ActivityScreen(pod = "p"), true)
        delivery.apply(alice, page(hint(4, "m4", ActivityKind.POD_CHAT, "p"), hint(5, "m5", ActivityKind.CHAT, "g"))) { true }
        assertEquals(listOf("chat:other", "pod-chat:p", "chat:g"), posted.map { it.key })
        delivery.apply(alice, page(hint(6, "m6", ActivityKind.CHAT, "g"))) { it.kind != ActivityKind.CHAT }
        assertEquals(3, posted.size, "the Chat kind filtered out")
    }
    // DRF-135, DRF-122 (owner, 2026-11-20): one notification per pod: a challenge of the pod shows in the pod's notification,
    // replacing "Draft complete: build your deck", and the newer always shows; an older one coming late replaces nothing;
    // a game invitation keeps its own
    @Test fun aPodChallengeIsThePodsOneNotificationTheNewerShowing() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        val complete = hint(1, "attempt", ActivityKind.POD_DRAFT_COMPLETE, "pod")
        val challenge = hint(2, "invitation", ActivityKind.INVITATION, "challenge-game").copy(podId = "pod", held = true)
        delivery.apply(alice, page(complete, challenge).copy(readyNotices = listOf(complete, challenge))) { true }
        assertEquals(listOf("pod:pod"), posted.map { it.key }.distinct())
        assertEquals(ActivityKind.INVITATION, posted.last().hint.kind, "the newer shows")
        assertFalse(posted.last().silent)
        delivery.apply(alice, page(cursor = "2").copy(readyNotices = listOf(complete))) { true }
        assertEquals(ActivityKind.INVITATION, posted.last().hint.kind, "the older doesn't come back over it")
        assertEquals("invite:other", hint(3, "other", ActivityKind.INVITATION, "game").notificationKey())
        // Opening the pod clears it, challenge and all (DRF-138)
        assertTrue(ActivityScreen(pod = "pod").shows(challenge.notificationKey()))
    }

    // LOB-243 (owner, 2026-11-20): a pod open in front (or the Pods list) is told to the server once per version shown, so its
    // news clears on every device; nothing while in the background or before it has loaded; one that failed goes again
    @Test fun podSeenIsToldOncePerVersionShownInFront() = kotlinx.coroutines.test.runTest {
        val sent = mutableListOf<PodSeen>(); val queued = mutableListOf<suspend () -> Unit>(); val posted = mutableListOf<() -> Unit>()
        var fail = false
        val reporter = PodSeenReporter({ token, seen -> assertEquals("token", token); if (fail) error("offline"); sent += seen },
            { posted += it }, { queued += it })
        suspend fun flush() { queued.toList().also { queued.clear() }.forEach { it() }; posted.toList().also { posted.clear() }.forEach { it() } }
        val pod = ActivityScreen(pod = "p")
        reporter.display(pod, null, "token", true); flush()
        assertEquals(emptyList(), sent, "not loaded yet")
        reporter.display(pod, "v1", "token", false); flush()
        assertEquals(emptyList(), sent, "in the background")
        reporter.display(pod, "v1", "token", true); reporter.display(pod, "v1", "token", true); flush()
        assertEquals(listOf(PodSeen("p")), sent)
        reporter.display(pod, "v2", "token", true); flush()
        assertEquals(listOf(PodSeen("p"), PodSeen("p")), sent, "a change while it is open (news seen too)")
        reporter.display(ActivityScreen(game = "g"), "v2", "token", true); flush()
        assertEquals(2, sent.size)
        fail = true
        reporter.display(ActivityScreen(podList = true), "a,b", "token", true); flush()
        fail = false
        reporter.display(ActivityScreen(podList = true), "a,b", "token", true); flush()
        assertEquals(PodSeen(), sent.last(), "the Pods list, sent again after it failed")
        assertEquals(3, sent.size)
        assertNull(podSeenVersion(pod, PodState(selected = "p")), "the pod not loaded")
        assertNull(podSeenVersion(ActivityScreen(podList = true), PodState()), "the list not loaded")
        assertEquals("", podSeenVersion(ActivityScreen(podList = true), PodState(loaded = true)))
    }

    @Test fun displayedScreenFollowsDestinationAndSelection() {
        assertEquals(ActivityScreen(game = "g"), ActivityScreen.of(ShellDestination.GAMES, "g", PodState(selected = "p")))
        assertEquals(ActivityScreen(pod = "p"), ActivityScreen.of(ShellDestination.PODS, "g", PodState(selected = "p")))
        assertEquals(ActivityScreen(podList = true), ActivityScreen.of(ShellDestination.PODS, null, PodState()))
        assertEquals(ActivityScreen.NONE, ActivityScreen.of(ShellDestination.MENU, "g", PodState(selected = "p")))
        assertTrue(ActivityScreen(game = "g").shows("game:g")); assertFalse(ActivityScreen(game = "g").shows("pod:g"))
        assertTrue(ActivityScreen(pod = "p").shows("pod:p")); assertFalse(ActivityScreen(pod = "p").shows("pod-invite:p"))
        assertTrue(ActivityScreen(podList = true).shows("pod-invite:any")); assertFalse(ActivityScreen(podList = true).shows("pod:any"))
        assertFalse(ActivityScreen.NONE.shows("invite:any"))
    }
    @Test fun permissionChannelAndResetSuppressionAdvanceDeliveryOnly() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        delivery.apply(alice, page(hint(1))) { false }
        delivery.apply(alice, page(hint(2, "old"), reset = true, cursor = "r:200:2")) { true }
        assertEquals("r:200:2", store.cursor); assertTrue(posted.isEmpty())
        delivery.apply(alice, page(hint(3, "old"), reset = true, cursor = "200")) { true }
        delivery.apply(alice, page(hint(201, "fresh"))) { true }
        assertEquals(1, posted.size); assertFalse(posted.single().silent)
    }
    @Test fun logoutSwitchRevocationAndStorageFailureFenceLateCallbacksBeforeWritingOrPosting() {
        val store = Store(); val posted = mutableListOf<ActivityNotice>()
        val delivery = ActivityDelivery(store, posted::add).also { it.bind(alice) }
        delivery.bind(null)
        assertFalse(delivery.apply(alice, page(hint(1))) { true }); assertNull(store.cursor)
        delivery.bind(bob)
        assertFalse(delivery.apply(alice, page(hint(2))) { true }); assertTrue(store.marks.isEmpty())
        delivery.bind(alice.copy(binding = "new-session"))
        assertFalse(delivery.apply(alice, page(hint(3))) { true }); assertTrue(posted.isEmpty())
        delivery.bind(alice); store.writable = false
        assertFalse(delivery.apply(alice, page(hint(4))) { true }); assertTrue(posted.isEmpty())
    }
    @Test fun cursorFetchIsIndependentOfNotificationPermissionAndRetriesAreBounded() {
        assertEquals(15L, ActivityPolling.PERIOD_MINUTES)
        assertTrue(ActivityPolling.NETWORK_REQUIRED)
        assertEquals(30L, ActivityPolling.retrySeconds(0)); assertEquals(60L, ActivityPolling.retrySeconds(1))
        assertEquals(120L, ActivityPolling.retrySeconds(1, 120))
        assertEquals(15360L, ActivityPolling.retrySeconds(9)); assertEquals(21600L, ActivityPolling.retrySeconds(10))
        assertNull(ActivityPolling.retrySeconds(11))
        assertNull(ActivityPolling.retrySeconds(0, 21601))
        val store = Store(); val delivery = ActivityDelivery(store) { fail("Muted notification must not post") }
        delivery.bind(alice); delivery.apply(alice, page(hint(1))) { false }
        assertEquals("1", delivery.cursor(alice)); assertNull(delivery.cursor(bob))
    }
}
