package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.AssumeResolves
import org.asyncttwiz.protocol.game.EnginePreferences
import org.asyncttwiz.protocol.game.GameDevice
import org.asyncttwiz.protocol.game.MacroEnd
import org.asyncttwiz.protocol.game.MacroShown
import org.asyncttwiz.protocol.game.PlaySettings
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Macros (owner, 2026-12-06), end to end on the owner's synergy-cube loops (invented cards): a persist creature with a sacrifice
 * outlet and a way to remove its counter; a land sacrificed and returned from the graveyard; an untapper on artifacts entering
 * with Thopter tokens and an artifact recycled through the graveyard. Each loop: recorded from Table actions, repeated to the
 * end, undone as one step, repeated again from Table actions → Macros until a changed state stops it (the Shards paying {1} run
 * out: the band and the game log say why and after how many rounds); and with Bob: his Stop here in his playback shortening the
 * repeat, and his question inside the loop (a trigger of his, even with his answer remembered) stopping it before its first round
 * (owner, 2026-12-12: a repeat runs deterministically, the other player's decisions left out of macros).
 */
class MacroFlowTest : E2e() {
    /** A loop: its [cards] cast (and [land] played) in Alice's turn, the [round] she records, the life it gains a round. */
    private class Loop(val name: String, val cards: List<TestCard>, val land: TestCard?, val gain: Int, val round: MacroFlowTest.() -> Unit)

    private val persist = Loop("persist", listOf(TestCards.revenant, TestCards.offerstone, TestCards.mender), null, 1) {
        activate(TestCards.offerstone, TestCards.revenant.name)
        activate(TestCards.mender, TestCards.revenant.name)
    }
    private val land = Loop("land", listOf(TestCards.pit, TestCards.excavator), TestCards.ruins, 1) {
        activate(TestCards.pit, TestCards.ruins.name)
        activate(TestCards.excavator, TestCards.ruins.name)
    }
    private val artifacts = Loop("artifact", listOf(TestCards.station, TestCards.recycler, TestCards.crane, TestCards.knickknack), null, 2) {
        activate(TestCards.station, TestCards.knickknack.name)
        activate(TestCards.station, "Thopter")
        activate(TestCards.crane, TestCards.knickknack.name)
    }

    private fun E2ePlayer.macros(): MacroShown? = engine { device.macroShown() }

    /** Bob's playback past his stops at Alice's moves (he holds Glimmers, so Quick stops where he could respond): passed on. */
    private fun bobPlaysOn() = playsOn(bob)

    /** [p]'s playback past their stops at the other player's moves outside a repeat (passed on, as their own press). */
    private fun playsOn(p: E2ePlayer) {
        (p.status as? GameDevice.Status.Stopped)?.takeIf { p.settled(this) && it.event.macro == null }?.let { p.game!!.act(it.assumed) }
        if (p.showsWatch() && p.status == GameDevice.Status.CatchUp) p.tapToWatch()
    }
    private fun E2ePlayer.life() = state.player(me).life
    private fun name(s: GameState, id: ObjectId) = s.obj(id)?.definition?.faces?.first()?.name.orEmpty()

    /** Alice's own "you may untap" answered yes on the way (with [bobAnswers] Bob's question answered yes with Remember on). */
    private fun answerOn(bobAnswers: Boolean) {
        val d = alice.state.pending?.decision
        if (d is Decision.May && d.player == alice.me && alice.settled(this)) alice.game!!.send(listOf(Input.Answer(d.id, Answer.YesNo(true))))
        if (bobAnswers) {
            val b = bob.game?.shown?.engine?.pending?.decision
            if (b is Decision.May && b.player == bob.me && bob.settled(this) && bob.showsControl("Remember")) {
                if (!bob.shows(hasContentDescription("Remember") and isOn())) bob.described("Remember").performClick()
                bob.text("Yes").performClick()
            }
        }
    }

    /** On until Alice's Main 1 with an empty Stack, everything of hers on the server. */
    private fun settle(what: String, bobAlong: Boolean = true) = waitUntil(what, along = if (bobAlong) listOf(bob) else emptyList()) {
        if (bobAlong && bob.game != null) bobPlaysOn()
        answerOn(bobAlong)
        // STK-213: where her phone doesn't pass over her own ability by itself (after an earlier action in the step) she presses Resolve
        alice.state.let { st -> if (st.stack.isNotEmpty() && st.pending == null && st.priority.holder == alice.me && alice.status == GameDevice.Status.YourMove &&
            alice.settled(this)) alice.game!!.act(Input.PassPriority(alice.me)) }
        alice.inOwnMain() && alice.state.stack.isEmpty() && alice.state.pending == null && alice.engine { device.session.pending.isEmpty() }
    }

    /** Alice activates [source]'s ability choosing the object whose name starts with [pick], her payment the suggested one. */
    private fun activate(source: TestCard, pick: String) {
        val s = alice.state
        val id = alice.field(source.name).first()
        val first = Engine.options(s, alice.me, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == id }
        val copy = s.deepCopy()
        val inputs = mutableListOf<Input>(first)
        var input: Input = first
        for (i in 0 until 10) {
            Engine.perform(copy, input, EnginePreferences.of(copy)).changes.forEach(copy::apply)
            val d = copy.pending?.decision ?: break
            if (d is Decision.Random || Host.decider(copy, d.player) != alice.me) break
            input = when (d) {
                is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.first { name(copy, it).startsWith(pick) })))
                is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { name(copy, it.id).startsWith(pick) })))
                is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
                else -> break
            }
            inputs += input
        }
        waitUntil("Alice's table settled before ${source.name}") { alice.settled(this) }
        assertTrue(alice.game!!.send(inputs) !is GameDevice.Acted.Refused, "${source.name} activated")
        settle("${source.name}'s ability resolved")
    }

    /** A game of [loop]: Alice holds its cards and three Shards (each pays {1} once); Bob's deck [bob]. */
    private fun start(loop: Loop, bob: List<Pair<TestCard, Int>> = listOf(TestCards.glimmer to 40), bobNeeds: List<String> = emptyList()) {
        val cards = loop.cards + listOfNotNull(loop.land)
        startGame(TestDeck("${loop.name} loop", cards.map { it to 4 } + (TestCards.shard to 40 - 4 * cards.size)), TestDeck("Bob's", bob),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always), bobSettings = PlaySettings(assume = AssumeResolves.Always),
            deal = { a, b -> cards.all { it.name in hand(a) } && hand(a).count { it == TestCards.shard.name } >= 3 && bobNeeds.all { it in hand(b) } })
        bothOpen()
        bothKeep(bobAway = false)
    }

    /** Alice casts the loop's cards and three Shards, and plays its land. */
    private fun castLoop(loop: Loop) {
        for (card in loop.cards + List(3) { TestCards.shard }) {
            val before = alice.field(card.name).size
            // The loop's cards from the hand on her table; the Shards (several alike, each entering asking the Station's "you may")
            // cast straight on her device
            if (card == TestCards.shard) {
                waitUntil("Alice's table settled before a Shard") { answerOn(false); alice.settled(this) && alice.state.pending == null }
                assertTrue(alice.game!!.send(listOf(Input.Cast(alice.me, alice.hand(card.name).first()))) !is GameDevice.Acted.Refused, "a Shard cast")
            } else alice.playFromHand(card.name, this)
            waitUntil("${card.name} on Alice's battlefield", along = listOf(bob)) { answerOn(false); alice.field(card.name).size > before && alice.inOwnMain() &&
                alice.state.stack.isEmpty() && alice.state.pending == null }
        }
        loop.land?.let { l ->
            waitUntil("Alice's table settled") { alice.settled(this) }
            assertTrue(alice.game!!.send(listOf(Input.PlayLand(alice.me, alice.hand(l.name).first()))) !is GameDevice.Acted.Refused)
            waitUntil("${l.name} on Alice's battlefield", along = listOf(bob)) { alice.field(l.name).isNotEmpty() }
        }
        settle("Alice's loop ready")
    }

    /** Table actions → Record macro, the [loop]'s round played, Stop recording: the review open. */
    private fun record(loop: Loop, bobAlong: Boolean = true) {
        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Record macro (experimental)") }
        alice.text("Record macro (experimental)").performClick()
        waitUntil("the recording band") { alice.shows(hasContentDescription("Recording · 0 steps", substring = true)) }
        loop.round(this)
        settle("the recorded round done", bobAlong)
        waitUntil("the recording counting her steps") { alice.macros()?.recording?.steps?.isNotEmpty() == true }
        // STK-247: the chips of her choices under the band
        waitUntil("the chips") { alice.shows(androidx.compose.ui.test.hasTestTag("macro-chip")) }
        alice.control("Stop recording").performClick()
        waitUntil("the review") { alice.showsText("Macro · ", substring = true) && alice.macros()?.recording?.reviewing == true }
    }

    /** In the review (or Table actions → Macros): the rounds set to [rounds] from 10, then "Repeat ×N". */
    private fun repeat(rounds: Int) {
        repeat(10 - rounds) { alice.control("Decrease rounds").performScrollTo().performClick(); run() }
        waitUntil("Repeat ×$rounds") { alice.showsText("Repeat ×$rounds") }
        alice.text("Repeat ×$rounds").performScrollTo().performClick()
    }

    private fun repeatEnded(): String {
        waitUntil("the repeat ended", timeoutSeconds = 120) { alice.macros()?.run?.ended != null && alice.engine { device.session.pending.isEmpty() } }
        return assertNotNull(alice.macros()?.run?.ended)
    }

    private fun logSays(player: E2ePlayer, text: String) {
        player.openGameLog(this)
        waitUntil("${player.name}'s game log saying \"$text\"") { player.gameLogLines().any { text in it } }
        player.control("Close").performClick()
        run()
    }

    /**
     * Each loop alone: recorded (its qualifier chips shown), repeated twice to the end ("Repeated 2 times" in the band and the game
     * log), undone as one step (the life back where the repeat began), then from Table actions → Macros repeated ×10 until the
     * Shards run out: stopped after 2 of 10, the band and the game log saying at which step and why.
     */
    private fun alone(loop: Loop) {
        start(loop)
        castLoop(loop)
        record(loop)
        val start = alice.life()
        val headBefore = alice.engine { device.session.head }
        repeat(2)
        assertEquals("Repeated 2 times", repeatEnded())
        waitUntil("the life the repeat gained", along = listOf(bob)) { alice.life() == start + 2 * loop.gain }
        assertEquals(MacroEnd.Done, alice.engine { device.session.events.last { it.macro != null }.macro?.end })
        waitUntil("the band saying so") { alice.shows(hasContentDescription("Repeated 2 times", substring = true)) }
        alice.control("Close").performClick()
        waitUntil("the band closed") { alice.macros()?.run == null }
        logSays(alice, "Repeated 2 times")
        // HIS-281: Undo takes the whole repeat back as one step
        waitUntil("Undo back to before the repeat") { alice.engine { device.undoTarget() } == headBefore }
        alice.tap("Undo")
        waitUntil("the repeat taken back", along = listOf(bob)) { alice.life() == start && alice.engine { device.session.head } == headBefore }
        // STK-250: repeated again from Table actions → Macros, ×10: the Shards stop it after 2 rounds
        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Macros (experimental)") }
        alice.text("Macros (experimental)").performClick()
        waitUntil("the Macros list") { alice.shows(hasContentDescription("Macro of ", substring = true)) }
        alice.text("Repeat ×10").performClick()
        val ended = repeatEnded()
        assertTrue(ended.startsWith("Stopped after 2 of 10: step "), ended)
        waitUntil("the life two rounds gained", along = listOf(bob)) { alice.life() == start + 2 * loop.gain }
        alice.control("Close").performClick()
        waitUntil("the band closed") { alice.macros()?.run == null }
        logSays(alice, "Stopped after 2 of 10: step ")
        // Bob's playback caught up (his stops at Alice's passes before the repeat confirmed), then his log says it too
        waitUntil("Bob caught up", timeoutSeconds = 120) { bobPlaysOn(); bob.game?.shown?.behind == false }
        logSays(bob, "Stopped after 2 of 10: step ")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /**
     * Each loop with Bob (he holds Glimmers, so he has points to respond at): he leaves; Alice records and repeats ×2. Back, his
     * playback shows her repeat as one band; Stop here stops it at his next point inside it, and acting there (a Glimmer)
     * branches: the rounds after it are taken back on Alice's table too.
     */
    private fun withBob(loop: Loop) {
        start(loop, bobNeeds = listOf(TestCards.glimmer.name))
        castLoop(loop)
        record(loop)
        alice.text("Repeat ×10").assertExists()
        waitUntil("everything of Bob's on the server") { bob.engine { device.session.pending.isEmpty() } }
        away(bob, alice)
        val aliceLife = alice.life()
        // Three Shards: the recorded round and two more
        repeat(2)
        assertEquals("Repeated 2 times", repeatEnded())
        assertEquals(aliceLife + 2 * loop.gain, alice.life())
        alice.control("Close").performClick()
        // HIS-279: back, his playback shows her repeat as one band
        bob.back()
        // His stops at Alice's moves before her repeat passed on; the band shows once her repeat's events are next
        waitUntil("Bob's band") { if (bob.macros()?.playback == null) playsOn(bob); bob.shows(hasContentDescription("${alice.name} repeats a", substring = true)) || bob.shows(hasContentDescription("${alice.name} repeats an", substring = true)) }
        bob.control("Stop here").performClick()
        waitUntil("Stop here pressed") { bob.macros()?.playback?.stopping == true }
        waitUntil("Bob's playback stopped inside her repeat") {
            if (bob.showsWatch() && bob.status == GameDevice.Status.CatchUp) bob.tapToWatch()
            bob.status is GameDevice.Status.Stopped
        }
        val stop = assertIs<GameDevice.Status.Stopped>(bob.status)
        assertNotNull(stop.event.macro, "a stop inside the repeat")
        val stoppedAt = stop.event.macro!!.round
        // CR 732.2a: acting at that point shortens the repeat (a branch): a Glimmer at his priority
        val acted = bob.game!!.send(listOf(Input.Cast(bob.me, bob.hand(TestCards.glimmer.name).first())))
        assertTrue(acted !is GameDevice.Acted.Refused, "Bob acted: $acted")
        waitUntil("the rounds after his point taken back on Alice's table", timeoutSeconds = 90, along = listOf(bob)) {
            alice.life() < aliceLife + 2 * loop.gain && alice.engine { device.session.events.none { it.macro?.end != null } }
        }
        assertTrue(stoppedAt <= 2)
    }

    /**
     * The loop with Bob's [watcher], which asks him "you may gain 1 life" inside the loop; in Alice's recorded round he answers
     * yes with Remember on. He leaves; Alice repeats ×2: his question stops the repeat before its first round (owner,
     * 2026-12-12: the other player's decisions are left out of macros, remembered answers too), nothing of it made, the band and
     * the game log saying at which step and why.
     */
    private fun stoppedByBobsQuestion(loop: Loop, watcher: TestCard) {
        start(loop, bob = listOf(watcher to 20, TestCards.glimmer to 20), bobNeeds = listOf(watcher.name, TestCards.glimmer.name))
        castLoop(loop)
        alice.hold("To combat")
        waitUntil("Bob's Main 1", along = listOf(alice)) { bobPlaysOn(); bob.inOwnMain() && bob.state.turn.active == bob.me }
        bob.playFromHand(watcher.name, this)
        waitUntil("Bob's ${watcher.name} on the battlefield", along = listOf(alice)) { bob.field(watcher.name).isNotEmpty() && bob.inOwnMain() }
        bob.hold("To combat")
        waitUntil("Alice's Main 1 again", along = listOf(bob)) { bobPlaysOn(); playsOn(alice); answerOn(true); alice.inOwnMain() && alice.state.stack.isEmpty() && alice.state.pending == null }
        record(loop)
        waitUntil("Bob's yes remembered") { bob.engine { device.settings.autoplay.remembered.isNotEmpty() } }
        alice.text("Repeat ×10").assertExists()
        waitUntil("everything of Bob's on the server") { bob.engine { device.session.pending.isEmpty() } }
        away(bob, alice)
        val bobLife = alice.state.player(bob.me).life
        val aliceLife = alice.life()
        repeat(2)
        val ended = repeatEnded()
        // the question may come inside the round ("step 3") or after its last step ("after step 7")
        assertTrue(Regex("Stopped after 0 of 2: (after )?step \\d+, the other player would be asked").containsMatchIn(ended), ended)
        assertEquals(bobLife, alice.state.player(bob.me).life)
        assertEquals(aliceLife, alice.life())
        waitUntil("the band saying so") { alice.shows(hasContentDescription("Stopped after 0 of 2", substring = true)) }
        alice.control("Close").performClick()
        waitUntil("the band closed") { alice.macros()?.run == null }
        logSays(alice, "the other player would be asked")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    // STK-246, STK-247, STK-249, STK-250, STK-251, STK-252, HIS-280, HIS-281, CR 400.7, CR 732.2a (Macros, owner 2026-12-06): the persist loop
    // ("This exact one" follows the Revenant through its returns) alone
    @Test fun persistLoop() = alone(persist)

    // STK-248, STK-251, STK-252, HIS-280, HIS-281, CR 400.7: the land loop (the Ruins sacrificed and returned from the graveyard) alone
    @Test fun landLoop() = alone(land)

    // STK-247, STK-248, STK-251, STK-252, HIS-280, HIS-281, CR 400.7, CR 704.5d: the artifact loop ("Made this round" Thopters, the Knickknack
    // recycled through the graveyard) alone
    @Test fun artifactLoop() = alone(artifacts)

    // STK-251, HIS-279, CR 732.2a: the persist loop with Bob, then his Stop here
    @Test fun persistLoopWithBob() = withBob(persist)

    // STK-251, HIS-279, CR 732.2a: the land loop with Bob, then his Stop here
    @Test fun landLoopWithBob() = withBob(land)

    // STK-251, HIS-279, CR 732.2a: the artifact loop with Bob, then his Stop here
    @Test fun artifactLoopWithBob() = withBob(artifacts)

    // STK-251, STK-252, STK-237, HIS-280 (owner, 2026-12-12): the persist loop with Bob's Onlooker (a creature entering) remembered: his
    // question stops the repeat before its first round
    @Test fun persistLoopStopsAtBobsQuestion() = stoppedByBobsQuestion(persist, TestCards.onlooker)

    // STK-251, STK-252, STK-237, HIS-280 (owner, 2026-12-12): the land loop with Bob's Surveyor (a land entering) remembered: his question
    // stops the repeat before its first round
    @Test fun landLoopStopsAtBobsQuestion() = stoppedByBobsQuestion(land, TestCards.surveyor)
}
