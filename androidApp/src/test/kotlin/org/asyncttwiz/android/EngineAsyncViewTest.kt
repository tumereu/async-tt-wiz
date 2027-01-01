package org.asyncttwiz.android

import arcanum.engine.input.Input
import arcanum.engine.state.PlayerId
import org.asyncttwiz.protocol.EngineSnapshot
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Owner playtest 2026-11-04: what each player is shown of assumptions (only the assumer reads them as assumed), how
 * playback paces events (§27: quiet passes go by at once) and pausing it (the next point where Full control stops).
 */
class EngineAsyncViewTest {
    private val f = EngineGameFixture()
    private val names = mapOf(f.a to "Alice", f.b to "Bob")

    /** Alice kept after Bob's keep while he was away (his passes assumed up to her main phase), and Bob's device catching
     * up. */
    private fun aliceAndBob(): Pair<EngineGame, EngineGame> {
        val alice = EngineGame(f.game.id, f.a, f.base, f.snapshot(otherKept = true))
        alice.tick(1_000)
        alice.keep()
        alice.tick(2_000)
        val events: List<GameEvent> = alice.device.session.pending
        val snapshot = f.behind(events, alice.device.model)
        return alice to EngineGame(f.game.id, f.b, f.base, snapshot)
    }

    // HIS-091, HIS-123 (owner playtest 2026-11-04 #1, #2): only the assumer reads an assumed answer as assumed; the player it was
    // assumed about reads it as their own ("You: no blocks"), never "(assumed)"; §29.2: an assumed pass reads as neither,
    // only as what it led to. Alice attacks with an Ember Cub while Bob is away and assumes his "No blocks".
    @Test fun onlyTheAssumerReadsAnAssumedAnswerAsAssumed() {
        val scenario = EngineCombatScenario()
        scenario.until(scenario::bothHaveCubs)
        scenario.online[f.b] = false
        val alice = scenario.alice
        val me = PlayerId(f.a)
        val cub = scenario.creatures(alice.device.model.engine, me, ready = true).first()
        assertIs<GameDevice.Acted.Sent>(alice.send(listOf(Input.DeclareAttackers(me,
            listOf(arcanum.engine.input.Attack(cub, arcanum.engine.state.TargetRef.Player(PlayerId(f.b))))))))
        // Bob's pass at her attack (he was online until now), then his blocks: "No blocks"
        var guard = 0
        while ((alice.device.status as? GameDevice.Status.Waiting)?.offer != null && guard++ < 5) assertIs<GameDevice.Acted.Sent>(alice.assume())
        val line = alice.device.session.events + alice.device.session.pending
        val all = line.filter { it.engine?.steps?.any { s -> s.assumedBy == me } == true }
        val (passes, assumed) = all.partition(EngineEventText::pass)
        assertTrue(assumed.isNotEmpty(), "the assumed blocks")
        assertTrue(passes.isNotEmpty(), "assumed passes")
        assertTrue(assumed.all { e -> e.assumed?.input is Input.DeclareBlockers }, "only blocks and passes are assumed")
        val state = alice.device.model.engine
        for (event in passes) for (viewer in listOf(f.a, f.b)) {
            val text = EngineEventText.of(event, state, viewer, names, Departed.NONE)
            assertTrue("passed" !in text && "assumed" !in text, text)
        }
        for (event in assumed) {
            val hers = EngineEventText.of(event, state, f.a, names, Departed.NONE)
            val his = EngineEventText.of(event, state, f.b, names, Departed.NONE)
            assertEquals("Bob: no blocks (assumed)", hers)
            assertTrue(his.startsWith("You") && "assumed" !in his, his)
        }
    }

    // HIS-086 (owner 2026-11-04): an undo adds no event; a rewind's own line start that older games stored is shown nowhere
    // (strip, timeline, event chip)
    @Test fun anOldRewindLineStartIsShownNowhere() {
        val (alice, _) = aliceAndBob()
        val head = alice.device.session.tip
        val lineStart = org.asyncttwiz.protocol.game.EventBuilder(alice.device.model.copy(), "line1", head, f.a).also { it.startLine(1) }.build()
        assertTrue(EngineEventText.hidden(lineStart, f.a))
        // (§29.2: of the other events only passes that led to nothing are hidden)
        assertTrue(alice.device.session.pending.none { EngineEventText.hidden(it, f.a) && !EngineEventText.pass(it) })
    }

    // HIS-104 (§27, §29.3): playback lets passes that changed nothing visible go by at once (under Full control they keep
    // the delay); a land play, a cast, a new turn keep the playback delay after them
    @Test fun quietPassesGoByAtOnce() {
        val (alice, _) = aliceAndBob()
        val events = alice.device.session.pending
        val quiet = events.filter(EnginePlaybackPace::quiet)
        assertTrue(quiet.isNotEmpty(), "an upkeep pass changes nothing visible")
        assertTrue(quiet.all { e -> e.engine!!.steps.all { it.input == null || it.input is Input.PassPriority } })
        for (event in quiet) assertEquals(0L, playbackWait(event, 330, ResponseMode.AutoSkip))
        for (event in quiet) assertEquals(330L, playbackWait(event, 330, ResponseMode.FullControl))
        // The keeps (an answer) and the pass into the draw step (a card drawn) aren't quiet
        val keep = events.first { e -> e.engine?.steps?.any { it.input is Input.Answer || it.input is Input.SetupAnswer } == true }
        assertFalse(EnginePlaybackPace.quiet(keep))
        assertEquals(330L, playbackWait(keep, 330, ResponseMode.Normal))
        val draw = events.firstOrNull { e -> e.engine?.changes.orEmpty().any { it is arcanum.engine.change.Change.ZoneChange } &&
            e.engine?.steps?.all { it.input == null || it.input is Input.PassPriority } == true }
        if (draw != null) assertFalse(EnginePlaybackPace.quiet(draw))
    }

    // HIS-161 (backlog "opening a game from its very first event", e2e OpeningKeepTest): while the board shown is in the
    // opening, playback waits nothing after the event shown last, the game's start held at the local head of a game loaded
    // from before it included: the other player's keep shows at once, and the player's own Keep isn't refused for playback
    @Test fun theOpeningWaitsNoPlaybackDelay() {
        val (alice, _) = aliceAndBob()
        val keep = alice.device.session.pending.first { e -> e.engine?.steps?.any { it.input is Input.Answer || it.input is Input.SetupAnswer } == true }
        assertEquals(0L, playbackWait(f.start, 330, ResponseMode.Normal, opening = true))
        assertEquals(0L, playbackWait(keep, 330, ResponseMode.FullControl, opening = true))
        assertEquals(330L, playbackWait(f.start, 330, ResponseMode.Normal), "past the opening its delay stays")
    }

    // HIS-104, HIS-130 (owner 2026-11-07: a manual resolve is indistinguishable): under Full control a player's pass right after
    // their own cast goes by at once too, as the pass a lower mode makes inside the cast's event; after their pass, after
    // an assumption or after the other player's event it keeps the delay
    @Test fun aPassRightAfterTheSamePlayersCastGoesByAtOnce() {
        fun step(input: Input) = org.asyncttwiz.protocol.game.EngineStep(input, emptyList())
        fun event(id: String, parent: String, author: String, input: Input, assumedBy: PlayerId? = null) =
            GameEvent(id, parent, author, org.asyncttwiz.protocol.game.EnginePart(0, listOf(step(input).copy(assumedBy = assumedBy))))
        val bob = PlayerId("bob"); val alice = PlayerId("alice")
        val cast = event("c", "r", bob.value, Input.Cast(bob, arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("x"), 0)))
        val pass = event("p", "c", bob.value, Input.PassPriority(bob))
        assertTrue(EnginePlaybackPace.quiet(pass))
        assertEquals(0L, playbackWait(pass, 330, ResponseMode.FullControl, cast))
        assertEquals(330L, playbackWait(event("p2", "p", bob.value, Input.PassPriority(bob)), 330, ResponseMode.FullControl, pass))
        assertEquals(330L, playbackWait(event("p3", "c", alice.value, Input.PassPriority(alice)), 330, ResponseMode.FullControl, cast))
        assertEquals(330L, playbackWait(event("p4", "c", alice.value, Input.PassPriority(bob), assumedBy = alice), 330, ResponseMode.FullControl, cast))
        assertEquals(330L, playbackWait(pass, 330, ResponseMode.FullControl))
    }

    // HIS-185 (problem report DY6VCM; owner 2026-11-22: shown nowhere, only logged): a branch's log line, when it took back none of
    // Alice's own actions (only her phone's passes and assumptions), says just "Bob responded"; when it took back actions of
    // hers it names the first ("your attack was taken back"; an End turn's first pass: "your End turn")
    @Test fun theBranchLogLineNamesTheFirstOwnActionTakenBack() {
        fun event(id: String, input: Input, assumedBy: PlayerId? = null) = GameEvent(id, "r", f.a,
            org.asyncttwiz.protocol.game.EnginePart(0, listOf(org.asyncttwiz.protocol.game.EngineStep(input, emptyList(), assumedBy))))
        fun card(id: String) = arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId(id), 0)
        val alice = PlayerId(f.a); val bob = PlayerId(f.b)
        val assumedPass = event("a", Input.PassPriority(bob), assumedBy = alice)
        val endTurn = event("p", Input.PassPriority(alice))
        val attack = event("x", Input.DeclareAttackers(alice, listOf(arcanum.engine.input.Attack(card("cub"), arcanum.engine.state.TargetRef.Player(bob)))))
        val noBlocks = event("b", Input.DeclareBlockers(bob, emptyList()), assumedBy = alice)
        val blocks = event("c", Input.DeclareBlockers(alice, listOf(arcanum.engine.input.Block(card("pup"), card("cub")))))
        assertEquals("Bob responded", EngineEventText.branched("Bob", assumedPass, emptyList(), null, f.a))
        assertEquals("Bob responded — your attack was taken back", EngineEventText.branched("Bob", assumedPass, listOf(attack, endTurn), null, f.a))
        assertEquals("Bob blocked differently", EngineEventText.branched("Bob", noBlocks, emptyList(), null, f.a))
        assertEquals("Bob blocked differently — your End turn was taken back", EngineEventText.branched("Bob", noBlocks, listOf(endTurn), null, f.a))
        assertEquals("Bob responded — your blocks were taken back", EngineEventText.branched("Bob", assumedPass, listOf(blocks), null, f.a))
    }

    // HIS-021 (§29.3): the playback delay is a third of a second at Card move speed 1×, scaled by it
    @Test fun thePlaybackDelayFollowsTheCardMoveSpeed() {
        assertEquals(330L, playbackDelay(1f))
        assertEquals(110L, playbackDelay(3f))
        assertEquals(1_320L, playbackDelay(.25f))
    }

    // HIS-095, HIS-165 (§27): pausing playback (a tap on the table) goes on to the next point where Full control would stop (here
    // Alice's assumed pass in her upkeep, which Bob's Auto-skip goes past), stops there for good until he plays on
    @Test fun pausingStopsAtTheNextFullControlPoint() {
        val (_, bob) = aliceAndBob()
        bob.startPlayback()
        var guard = 0
        bob.pause()
        assertTrue(bob.shown!!.pausing)
        while (bob.device.status is GameDevice.Status.Playing && guard++ < 100) bob.step()
        val stop = assertIs<GameDevice.Status.Stopped>(bob.device.status)
        assertTrue(stop.paused, "Auto-skip alone wouldn't stop here")
        assertIs<Input.PassPriority>(stop.assumed)
        // Playing on answers the same as assumed and ends the pause
        assertEquals(GameDevice.Acted.Confirmed, bob.act(stop.assumed))
        assertFalse(bob.shown!!.pausing)
    }
}
