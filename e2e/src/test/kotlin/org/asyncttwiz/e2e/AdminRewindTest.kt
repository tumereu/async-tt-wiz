package org.asyncttwiz.e2e

import arcanum.engine.input.Input
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The match the open game is playing, as the admin's command names it. */
internal fun E2e.playId(): String = E2eStack.query("SELECT current_play FROM game WHERE id = '${game.id}'").single()

/**
 * SYS-215 (owner, 2026-12-25): the server's admin takes a running game back to an earlier event with a command run beside the server. (A player away
 * meanwhile: [RewindOnReturnTest].)
 */
class AdminRewindTest : E2e() {
    // SYS-215, HIS-298, HIS-299: both at the table, Alice's Herald resolved: the list names its cast, a dry run changes nothing, and the rewind takes both
    // tables back to before it at once, with no question and no centre text; Alice casts it again and the game goes on. A refusal says why
    @Test fun theAdminTakesARunningGameBackAtBothTables() {
        startGame(TestDeck.thirds(TestCards.herald), deal = { a, _ -> "Mountain" in hand(a) && "Ember Herald" in hand(a) })
        bothOpen()
        bothKeep(bobAway = false)
        alice.playFromHand("Mountain", this)
        waitUntil("the Mountain on the battlefield", along = listOf(bob)) { alice.field("Mountain").isNotEmpty() && alice.inOwnMain() }
        val herald = atw(alice.hand("Ember Herald").first())
        fun casts(what: String) {
            alice.playFromHand("Ember Herald", this)
            waitUntil(what, along = listOf(bob)) {
                alice.field("Ember Herald").isNotEmpty() && alice.state.battlefield.any { alice.state.obj(it)?.token == true } && alice.inOwnMain() && quiet()
            }
        }
        casts("the Herald and its token on Alice's battlefield")
        val cast = alice.engine { device.session.events }.first { e ->
            e.engine?.steps.orEmpty().any { (it.input as? Input.Cast)?.card?.let(::atw) == herald } }
        val head = serverGame()?.headId
        val play = playId()
        val (listed, list) = E2eStack.rewind("--play", play, "--dry-run", "--reason", "looking")
        assertEquals(0, listed, list)
        assertTrue(list.lines().any { it.startsWith("${cast.id} by ${alice.id}") }, list)
        val command = arrayOf("--play", play, "--to", cast.parentId, "--reason", "e2e: a stuck game")
        val (dry, would) = E2eStack.rewind(*command, "--dry-run")
        assertEquals(0, dry, would)
        assertTrue(cast.id in would && "Dry run: nothing changed" in would, would)
        assertEquals(head, serverGame()?.headId, "a dry run changes nothing")

        var asked = false
        everyRun += { if (listOf(alice, bob).any { it.showsWatch() }) asked = true }
        val (done, did) = E2eStack.rewind(*command)
        assertEquals(0, done, did)
        waitUntil("the Herald back in Alice's hand on both tables") {
            listOf(alice, bob).all { p -> where(p.shown.board, herald) == "HAND" && !p.shown.behind } && quiet()
        }
        assertFalse(asked, "at the table it shows at once")
        everyRun.clear()
        for (player in listOf(alice, bob)) assertEquals(cast.parentId, player.shown.held.last { it.table.isNotEmpty() }.parentId, "${player.name} holds the admin's event")
        val (again, why) = E2eStack.rewind(*command)
        assertEquals(1, again, why)
        assertTrue("Refused: the admin already rewound" in why, why)
        casts("the Herald cast again")
        waitUntil("the token on Bob's table too") { bob.state.battlefield.any { bob.state.obj(it)?.token == true } }
        assertTrue(alice.leaks.leaks.isEmpty() && bob.leaks.leaks.isEmpty())
    }
}
