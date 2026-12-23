package org.asyncttwiz.e2e

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.runBlocking
import org.asyncttwiz.android.ActivityApi
import org.asyncttwiz.android.ActivityDelivery
import org.asyncttwiz.android.ActivityNotifications
import org.asyncttwiz.android.ActivityOwner
import org.asyncttwiz.android.ActivityWatermark
import org.asyncttwiz.android.ActivityWindowStore
import org.asyncttwiz.android.GAME_END_DIALOG_TAG
import org.asyncttwiz.android.GAME_END_OK_TAG
import org.asyncttwiz.protocol.*
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals

/**
 * Owner's report (2026-12-22): "if i concede, then after my opponent accepts and readies, i dont get notified that they are in
 * the lobby waiting for me". Alice has a second phone: the app's notification code and its feed poll (the path without push).
 */
class LobbyWaitNoticeTest : E2e() {
    /** Alice's second phone: its notifications, its delivery state, and the feed poll the app's worker makes. */
    private inner class SecondPhone(val account: TestAccount) {
        val owner = ActivityOwner(account.id, UUID.randomUUID().toString())
        val notifications = ActivityNotifications(alice.activity).also {
            org.robolectric.Shadows.shadowOf(alice.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            it.channels()
        }
        private var cursor: String? = null
        private val marks = mutableMapOf<String, ActivityWatermark>()
        private var pending = mapOf<String, PendingActivity>()
        val delivery = ActivityDelivery(object : ActivityWindowStore {
            override fun cursor() = cursor
            override fun watermark(key: String) = marks[key]
            override fun save(cursor: String, marks: Map<String, ActivityWatermark>): Boolean {
                this@SecondPhone.cursor = cursor; this@SecondPhone.marks += marks; return true
            }
            override fun pending() = pending
            override fun saveWindow(cursor: String, marks: Map<String, ActivityWatermark>, pending: Map<String, PendingActivity>): Boolean {
                this@SecondPhone.pending = pending; return save(cursor, marks)
            }
        }) { notice -> notifications.post(owner, notice) }.also { it.bind(owner) }

        /** One poll, as the app's worker makes it (ActivityWorker): pages applied, Android's channels asked. */
        fun poll() = runBlocking {
            ActivityApi(E2eStack.origin, E2eHttp.client()).use { api ->
                do {
                    val page = api.page(account.token, cursor)
                    check(delivery.apply(owner, page) { notifications.allowed(it) })
                    notifications.settle(owner, page, delivery)
                } while (page.hasMore)
            }
        }

        private var polled = 0L
        /** [poll] at most once a second, as a check in a wait (the server limits the feed's requests per minute). */
        fun pollNowAndThen() { if (System.nanoTime() - polled > 1_000_000_000L) { polled = System.nanoTime(); poll() } }

        private fun shown(key: String) = alice.activity.getSystemService(NotificationManager::class.java).activeNotifications
            .singleOrNull { it.tag == "activity:${owner.binding}:$key" }?.notification
        /** The text of the notification of [key] showing on this phone, null when none shows. */
        fun text(key: String): String? = shown(key)?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        /** Its channel (LOB-072). */
        fun channel(key: String): String? = shown(key)?.channelId
    }

    private val dialog = hasTestTag(GAME_END_DIALOG_TAG)

    // LOB-289, LOB-290, TRN-064 (owner, 2026-12-22): Alice concedes and leaves the app while she waits for Bob's OK. Bob's OK
    // takes them both to the lobby: Alice's phone tells her "Game over · Bob accepted your concession". Bob gets Ready there
    // and waits for her: her phone tells her "Bob is ready · waiting for you in the lobby", in the Your move channel
    @Test fun theConcederHearsHerConcessionAcceptedAndTheOtherPlayerWaitingInTheLobby() {
        startGame()
        bothOpen()
        bothKeep(bobAway = false)
        val phone = SecondPhone(alice.account)
        phone.poll() // the feed's first page: nothing shown from it
        val key = "game:${game.id}"

        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Concede") }
        alice.text("Concede").performClick()
        waitUntil("the Concede dialog") { alice.showsText("You lose this game at once.") }
        alice.text("Concede").performClick()
        waitUntil("Bob's result") { bob.shows(hasText("You won") and hasAnyAncestor(dialog)) }
        alice.away()

        // Bob's OK makes the result final; he leaves the app too
        val armed = hasTestTag(GAME_END_OK_TAG) and isEnabled()
        waitUntil("Bob's OK no longer greyed") { bob.shows(armed) }
        bob.node(armed).performClick()
        waitUntil("both OKs stand on the server") {
            ServerSetup.head(aliceAccount, game.id).summary.let { it.lifecycle == GameLifecycle.LOBBY && it.resultNotice == null }
        }
        bob.away()
        waitUntil("Alice's phone: her concession accepted (now ${phone.text(key)})") {
            phone.pollNowAndThen(); phone.text(key) == "Game over · ${bob.name} accepted your concession"
        }
        assertEquals("notice_game_over", phone.channel(key))

        // Bob comes back to the lobby and gets Ready; he stays there, waiting for her
        bob.back()
        waitUntil("Bob in the lobby") { bob.lobby.state.detail?.lifecycle == GameLifecycle.LOBBY && bob.shows(hasTestTag("lobby-history-tab")) }
        bob.lobby.ready()
        waitUntil("Bob Ready on the server") {
            ServerSetup.head(aliceAccount, game.id).preparation!!.players.single { it.accountId == bob.id }.ready
        }
        waitUntil("Alice's phone: Bob waiting for her in the lobby (now ${phone.text(key)})") {
            phone.pollNowAndThen(); phone.text(key) == "${bob.name} is ready · waiting for you in the lobby"
        }
        assertEquals("notice_your_move", phone.channel(key))
    }

    // LOB-290, LOB-075 (owner, 2026-12-23): Bob gets Ready in the lobby while Alice, away, isn't: her phone tells her he is waiting
    // for her there; five minutes on (the test moves the wait's server times back) its reminder replaces it, "Bob is waiting for you
    // in the lobby", in the Reminders channel
    @Test fun aWaitInTheLobbyIsRemindedAsAMoveIs() {
        startGame(ready = false)
        val phone = SecondPhone(alice.account)
        phone.poll() // the feed's first page: nothing shown from it
        val key = "game:${game.id}"
        alice.away()
        assertEquals("accepted", ServerSetup.attempt(bob.account, game, GameAction.Ready).single().outcome)
        waitUntil("Alice's phone: Bob waiting for her in the lobby (now ${phone.text(key)})") {
            phone.pollNowAndThen(); phone.text(key) == "${bob.name} is ready · waiting for you in the lobby"
        }
        assertEquals("notice_your_move", phone.channel(key))
        // Five minutes pass for the wait on the server: its start (with every other reminder time of the game, as the clock would
        // move them all) and Bob's last input in the game go six minutes back
        E2eStack.execute("UPDATE activity_summary SET reminder_move_at = reminder_move_at - interval '6 minutes' " +
            "WHERE game_id = '${game.id}' AND kind = 'GAME' AND reminder_move_at IS NOT NULL;\n" +
            "UPDATE activity_presence SET input_at = input_at - interval '6 minutes', heartbeat_at = heartbeat_at - interval '6 minutes' " +
            "WHERE game_id = '${game.id}' AND account_id = '${bob.id}';")
        waitUntil("Alice's phone: the wait's reminder (now ${phone.text(key)})") {
            phone.pollNowAndThen(); phone.text(key) == "${bob.name} is waiting for you in the lobby"
        }
        assertEquals("notice_reminders", phone.channel(key))
    }
}
