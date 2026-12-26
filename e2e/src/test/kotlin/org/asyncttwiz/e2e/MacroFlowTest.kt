package org.asyncttwiz.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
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
import org.asyncttwiz.protocol.game.MacroCause
import org.asyncttwiz.protocol.game.MacroEnd
import org.asyncttwiz.protocol.game.MacroShown
import org.asyncttwiz.protocol.game.Macros
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Macros (owner, 2026-12-06, 2026-12-23, 2026-12-24), end to end on the owner's synergy-cube loops (invented cards): a persist creature with a
 * sacrifice outlet and a way to remove its counter; a land sacrificed and returned from the graveyard; an untapper on artifacts
 * entering with Thopter tokens and an artifact recycled through the graveyard. Each loop: recorded from Table actions in Control (what a
 * Thopter chosen means asked as it is chosen), repeated to the end, undone as one step, repeated again from Table actions → Macros until a
 * changed state stops it (the Shards paying {1} run out: the bar and the game log say why and after how many rounds); and with Bob:
 * told of the repeat over his main button, he skips a round, resolves a step, goes back with Undo and responds there; his response undone,
 * and one that stays, after which the rounds left are repeated from the bar; and his question
 * inside the loop (a trigger of his, even with his answer remembered), with which the repeat doesn't begin (owner, 2026-12-12: a
 * repeat runs deterministically, the other player's decisions left out of macros).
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
        // STK-277: in Control she stops where Bob has already gone on for her too (after his answer to a question of his), and presses Resolve
        playsOn(alice)
        answerOn(bobAlong)
        // STK-213: where her phone doesn't pass over her own ability by itself (after an earlier action in the step) she presses Resolve, and so does Bob, once he
        // responded in it
        for (p in if (bobAlong && bob.game?.shown != null) listOf(alice, bob) else listOf(alice)) p.state.let { st ->
            if (st.stack.isNotEmpty() && st.pending == null && st.priority.holder == p.me && p.status == GameDevice.Status.YourMove && p.settled(this)) p.game!!.act(Input.PassPriority(p.me))
        }
        alice.inOwnMain() && alice.state.stack.isEmpty() && alice.state.pending == null && alice.engine { device.session.pending.isEmpty() }
    }

    /** Alice activates [source]'s ability choosing the object whose name starts with [pick], her payment the suggested one. */
    private fun activate(source: TestCard, pick: String) {
        val s = alice.state
        val id = alice.field(source.name).first()
        val first = Engine.options(s, alice.me, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == id }
        val copy = s.deepCopy()
        // As her action begins (STK-277): every choice asked of her while she records
        Host.askEveryChoice(copy, alice.me, alice.engine { device.everyChoice })?.let(copy::apply)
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
        answerMeaning()
        settle("${source.name}'s ability resolved")
    }

    /** The choices the recording has asked Alice about: their steps and places there. */
    private val asked = mutableSetOf<Pair<Int, List<Int>>>()
    /** Whether she says what she means as she is asked; false: she plays on (STK-268) and leaves it to the review. */
    private var says = true

    /** STK-247: while recording, a choice that can be meant in several ways is asked about as it is made: the likeliest way tapped. */
    private fun answerMeaning() {
        waitUntil("the recording read her action") { alice.macros()?.recording?.takeIf { !it.reviewing }?.steps?.let { it.isNotEmpty() } ?: true }
        val draft = alice.macros()?.recording ?: return
        val ask = draft.ask ?: return
        if (!asked.add(ask.step to ask.slots)) return
        val way = Macros.label(draft.steps[ask.step].picks.single { it.slots == ask.slots }.readings.first(), draft.steps)
        waitUntil("the question what she means") { alice.showsText("Which one each round?") && alice.showsText(way) }
        assertTrue(way.startsWith("The 1st made this round, by step "), way)
        if (!says) return
        alice.text(way).performClick()
        waitUntil("the question answered") { alice.macros()?.recording?.ask == null }
    }

    /** A game of [loop]: Alice holds its cards and three Shards (each pays {1} once); Bob's deck [bob], and whether his phone assumes her passes ([bobAssumes]). */
    private fun start(loop: Loop, bob: List<Pair<TestCard, Int>> = listOf(TestCards.glimmer to 40), bobNeeds: List<String> = emptyList(),
        bobAssumes: AssumeResolves = AssumeResolves.Always) {
        val cards = loop.cards + listOfNotNull(loop.land)
        startGame(TestDeck("${loop.name} loop", cards.map { it to 4 } + (TestCards.shard to 40 - 4 * cards.size)), TestDeck("Bob's", bob),
            aliceSettings = PlaySettings(assume = AssumeResolves.Always), bobSettings = PlaySettings(assume = bobAssumes),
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

    /** What [this] player's quick actions show as their response mode. */
    private fun E2ePlayer.modeCell(): String? = described("Response mode").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    /** Table actions → Record macro, the [loop]'s round played in Control (STK-277), Stop recording: the review open. */
    private fun record(loop: Loop, bobAlong: Boolean = true) {
        assertEquals("Quick", alice.modeCell(), "her own response mode")
        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Record macro (experimental)") }
        alice.text("Record macro (experimental)").performClick()
        waitUntil("the recording bar") { alice.shows(hasContentDescription("Recording")) }
        waitUntil("Control while she records") { alice.modeCell() == "Control" }
        assertEquals(ResponseMode.AutoSkip, alice.engine { device.settings.mode }, "her setting stays")
        asked.clear()
        loop.round(this)
        settle("the recorded round done", bobAlong)
        // STK-247: only what can be meant in more than one way is asked about: the Thopter, a token
        assertEquals(if (loop === artifacts) 1 else 0, asked.size, "questions while recording")
        waitUntil("the recording counting her steps") { alice.macros()?.recording?.steps?.isNotEmpty() == true }
        // STK-266: the chips of her choices in the bar
        if (says) waitUntil("the chips") { alice.shows(hasTestTag("macro-chip")) }
        alice.text("Stop recording").performClick()
        waitUntil("the review") { alice.showsText("Macro · ", substring = true) && alice.macros()?.recording?.reviewing == true }
        waitUntil("her own mode again") { alice.modeCell() == "Quick" }
        // STK-246: her passes between the steps aren't counted
        val steps = assertNotNull(alice.macros()?.recording).steps
        assertTrue(steps.any { it.input is Input.PassPriority } && Macros.count(steps) == steps.count { it.input !is Input.PassPriority }, "${steps.map { it.text }}")
        assertTrue(alice.showsText("Macro · ${Macros.count(steps)} steps"), alice.screen())
    }

    /** In the review (or Table actions → Macros): the rounds set to [rounds] from 10, then "Repeat ×N". */
    private fun repeat(rounds: Int) {
        repeat(10 - rounds) { alice.described("One less").performClick(); run() }
        waitUntil("Repeat ×$rounds") { alice.showsText("Repeat ×$rounds") }
        alice.text("Repeat ×$rounds").performClick()
    }

    private fun repeatEnded(): String {
        waitUntil("the repeat ended", timeoutSeconds = 120) { alice.macros()?.run?.ended != null && alice.engine { device.session.pending.isEmpty() } }
        return assertNotNull(alice.macros()?.run?.let { run -> Macros.ended(run, alice.me) { if (it == bob.me) bob.name else alice.name } })
    }

    private fun logSays(player: E2ePlayer, text: String) {
        player.openGameLog(this)
        waitUntil("${player.name}'s game log saying \"$text\"") { player.gameLogLines().any { text in it } }
        player.control("Close").performClick()
        run()
    }

    /**
     * Each loop alone: recorded (its chips shown), repeated twice to the end ("Repeated 2 times" in the bar and the game log), undone as
     * one step (the life back where the repeat began), then from Table actions → Macros repeated ×10 until the Shards run out: stopped
     * after 2 of 10, the bar and the game log saying at which step and why.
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
        alice.text("Close").performClick()
        waitUntil("the band closed") { alice.macros()?.run == null }
        logSays(alice, "Repeated 2 times")
        // HIS-281: Undo takes the whole repeat back as one step
        waitUntil("Undo back to before the repeat") { alice.engine { device.undoTarget() } == headBefore }
        alice.tap("Undo")
        waitUntil("the repeat taken back", along = listOf(bob)) { alice.life() == start && alice.engine { device.session.head } == headBefore }
        // STK-250: repeated again from Table actions → Macros, ×10: the Shards stop it after 2 rounds
        openList()
        alice.text("Repeat ×10").performClick()
        val ended = repeatEnded()
        assertTrue(ended.startsWith("Stopped after 2 of 10: step ") && ", not enough mana for " in ended, ended)
        waitUntil("the life two rounds gained", along = listOf(bob)) { alice.life() == start + 2 * loop.gain }
        alice.text("Close").performClick()
        waitUntil("the band closed") { alice.macros()?.run == null }
        logSays(alice, "Stopped after 2 of 10: step ")
        // HIS-279, HIS-292: Bob is told of her repeat at its first point, where his playback waits for him (his stops at Alice's moves before it passed on); he skips
        // to its end, and his log says it too
        waitUntil("Bob told of the repeat", timeoutSeconds = 120) { bobPlaysOn(); bob.showsText("Skip to end") }
        bob.text("Skip to end").performClick()
        waitUntil("Bob caught up", timeoutSeconds = 120) { bobPlaysOn(); bob.game?.shown?.behind == false }
        logSays(bob, "Stopped after 2 of 10: step ")
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /** Bob's table through what it is showing ("Tap to watch" tapped where he has just come back, HIS-006), up to his next point: his status there, inside Alice's repeat. */
    private fun bobStands(what: String): GameDevice.Status.Stopped {
        waitUntil(what) { bobPlaysOn(); bob.settled(this) && (bob.status as? GameDevice.Status.Stopped)?.event?.macro != null }
        val stop = assertIs<GameDevice.Status.Stopped>(bob.status, what)
        assertNotNull(stop.event.macro, "$what: a point inside the repeat")
        return stop
    }

    /**
     * Each loop with Bob (he holds Glimmers, so he has points to respond at): he leaves; Alice records and repeats ×2. Back, he is
     * told of her repeat over his main button at its first point, whatever his response mode. He skips a round and stands at the same
     * point of the second; Resolve goes on to his next point there; Undo takes him back to where he pressed Resolve, asking nobody, the
     * game itself staying as it is; and a Glimmer there branches: what Alice did after it is taken back on her table, her bar saying in
     * which round he responded.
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
        val head = alice.engine { device.session.head }
        // HIS-279: back, he is told of her repeat over his main button; his stops at her moves before it passed on
        bob.back()
        waitUntil("Bob told of the repeat") { bobPlaysOn(); bob.macros()?.playback != null &&
            bob.shows(hasContentDescription("${alice.name} repeats a", substring = true)) && bob.showsText("Round 1 of 2") }
        val first = bobStands("Bob's first point in the repeat")
        assertTrue(first.event.macro!!.first, "the repeat's first point, whatever his response mode")
        // HIS-292: a skip of one round (all that is left): the same point of the second round
        waitUntil("the skip offered") { bob.showsText("Skip 1 round") }
        bob.text("Skip 1 round").performClick()
        waitUntil("Bob in the second round") { bob.showsText("Round 2 of 2") }
        val landed = bobStands("the point the skip lands at")
        fun inputs(e: org.asyncttwiz.protocol.game.GameEvent) = e.engine!!.steps.map { it.input }
        assertEquals(2 to inputs(first.event), landed.event.macro!!.round to inputs(landed.event), "the same point a round later")
        // Resolve as in normal play: his next point (Quick stops where he could respond)
        bob.node(hasTestTag("main-button") and hasContentDescription("Resolve")).performClick()
        waitUntil("Bob past that point") { (bob.status as? GameDevice.Status.Stopped)?.event?.id != landed.event.id }
        val next = bobStands("his next point")
        assertEquals(2, next.event.macro!!.round)
        // HIS-294: Undo, back to where he pressed Resolve: at once, nobody asked, nothing taken back
        bob.tap("Undo")
        waitUntil("Bob back where he pressed Resolve") { (bob.status as? GameDevice.Status.Stopped)?.event?.id == landed.event.id }
        assertFalse(bob.showsText("Go back to just before"), "no Undo dialog")
        // Alice does nothing meanwhile: played along for, they would end their turn (playAlong)
        waitUntil("his step back on the server") { alice.engine { device.localHeads[bob.me] } == landed.event.parentId }
        assertNull(alice.engine { device.request }, "Alice isn't asked")
        assertEquals(head, alice.engine { device.session.head }, "her repeat stays")
        // CR 733.2a: acting at that point shortens the repeat (a branch): a Glimmer at his priority
        val stop = bobStands("Bob at that point again")
        val acted = bob.game!!.send(listOf(Input.Cast(bob.me, bob.hand(TestCards.glimmer.name).first())))
        assertTrue(acted !is GameDevice.Acted.Refused, "Bob acted: $acted")
        waitUntil("the rounds after his point taken back on Alice's table", timeoutSeconds = 90, along = listOf(bob)) {
            alice.engine { device.session.events.none { it.id == stop.event.id || it.macro?.end != null } }
        }
        // STK-252: her bar says in which round he responded, also after "Repeated 2 times"
        waitUntil("Alice told where Bob responded", along = listOf(bob)) { alice.shows(hasContentDescription("${bob.name} responded in round 2 of 2")) }
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /**
     * The loop with Bob's [watcher], which asks him "you may gain 1 life" inside the loop; in Alice's recorded round he answers
     * yes with Remember on. He leaves; Alice repeats ×2: with his question in its first round the repeat doesn't begin (owner,
     * 2026-12-12: the other player's decisions are left out of macros, remembered answers too), nothing of it made, the review saying
     * after which step and why.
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
        val head = alice.engine { device.session.head }
        // STK-269: at once, in plain words, over the review's buttons; Repeat does nothing
        waitUntil("the review saying why") { alice.showsText("Can't repeat it now: after step ", substring = true) }
        alice.text("Repeat ×10").performClick()
        run()
        val why = assertIs<MacroCause.TheirChoice>(alice.macros()?.recording?.refused)
        assertEquals(bob.me, why.player)
        assertTrue(alice.showsText("Can't repeat it now: after step ${why.step!! + 1}, ${bob.name} would have a choice to make"), alice.screen())
        assertNull(alice.macros()?.run, "no repeat began")
        assertEquals(bobLife, alice.state.player(bob.me).life)
        assertEquals(aliceLife, alice.life())
        assertEquals(head, alice.engine { device.session.head }, "nothing of it made")
        // STK-249 (owner, 2026-12-24): closed, the macro stays in Table actions → Macros
        alice.text("Close").performClick()
        waitUntil("the review closed") { alice.macros() == null }
        assertEquals(1, alice.engine { device.settings.macros.size }, "the macro kept")
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }

    /** Bob's Glimmer at the point of Alice's repeat he stands at, in [round] of 2: her later rounds are taken back, and her bar says where he responded. Nobody plays along: it stays on the Stack. */
    private fun bobResponds(round: Int) {
        val stop = bobStands("Bob at a point of round $round")
        assertEquals(round, stop.event.macro!!.round)
        val acted = bob.game!!.send(listOf(Input.Cast(bob.me, bob.hand(TestCards.glimmer.name).first())))
        assertTrue(acted !is GameDevice.Acted.Refused, "Bob acted: $acted")
        waitUntil("the rounds after his point taken back on Alice's table", timeoutSeconds = 90) {
            alice.engine { device.session.events.none { it.id == stop.event.id || it.macro?.end != null } }
        }
        waitUntil("Alice told where Bob responded") { alice.shows(hasContentDescription("${bob.name} responded in round $round of 2")) }
    }

    // HIS-297, STK-252, STK-282 (owner, 2026-12-24): Bob responds in the first round of Alice's repeat and takes it back with Undo: her rounds stand again, on
    // the server and on her table, nobody asked. He responds again and lets it resolve; once Alice has finished that round by hand her bar offers the
    // round left, "Repeat 1 more", which makes it
    @Test fun aResponseUndoneThenTheRestRepeated() {
        // His phone doesn't assume her passes: his Glimmer would resolve at once and show him a card, which only she may let him take back (HIS-087)
        start(persist, bobNeeds = listOf(TestCards.glimmer.name), bobAssumes = AssumeResolves.Never)
        castLoop(persist)
        record(persist)
        waitUntil("everything of Bob's on the server") { bob.engine { device.session.pending.isEmpty() } }
        away(bob, alice)
        val before = alice.life()
        repeat(2)
        assertEquals("Repeated 2 times", repeatEnded())
        val head = alice.engine { device.session.head }
        val life = alice.life()
        bob.back()
        waitUntil("Bob told of the repeat") { bobPlaysOn(); bob.macros()?.playback != null && bob.showsText("Round 1 of 2") }
        val point = bobStands("Bob's first point in the repeat")
        bobResponds(1)
        waitUntil("Undo offered") { bob.engine { device.undoTarget() } == point.event.parentId }
        bob.tap("Undo")
        waitUntil("her rounds back on the server and her table") { alice.engine { device.session.head } == head && alice.life() == life }
        waitUntil("her bar as before the response") { alice.shows(hasContentDescription("Repeated 2 times")) }
        assertNull(alice.engine { device.request }, "Alice isn't asked")
        waitUntil("Bob at that point again") { (bob.status as? GameDevice.Status.Stopped)?.event?.id == point.event.id }
        // Again, for good: his Glimmer resolves
        bobResponds(1)
        assertFalse(alice.showsText("Repeat 1 more"), "his response first, and the round")
        settle("Bob's response and what was on the Stack resolved")
        assertFalse(alice.showsText("Repeat 1 more"), "the round isn't finished")
        activate(TestCards.mender, TestCards.revenant.name)
        waitUntil("the rounds left offered", along = listOf(bob)) { alice.showsText("Repeat 1 more") }
        val one = alice.life()
        assertEquals(before + persist.gain, one, "one round's")
        alice.text("Repeat 1 more").performClick()
        waitUntil("the round left begun") { alice.macros()?.run?.rounds == 1 }
        assertEquals("Repeated 1 time", repeatEnded())
        assertEquals(one + persist.gain, alice.life())
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    /** Table actions → Macros. */
    private fun openList() {
        alice.tap("Table actions")
        waitUntil("Alice's table actions") { alice.showsText("Macros (experimental)") }
        alice.text("Macros (experimental)").performClick()
        waitUntil("the Macros list") { alice.shows(hasContentDescription("Macro of ", substring = true)) }
    }

    /** The button or menu row saying [way], not a chip that says it. */
    private fun choice(way: String) = hasText(way) and !hasAnyAncestor(hasTestTag("macro-chip"))

    // STK-249, STK-268, STK-269, STK-270 (owner, 2026-12-24): Alice leaves the question about her Thopter open and closes the review: the macro stays in
    // Table actions → Macros, which says a choice is still to be said; its Repeat opens the review at it. "Exactly this one", a Thopter that is gone,
    // is said at once not to be repeatable; "Made this round" again, it repeats
    @Test fun aClosedReviewKeepsTheMacro() {
        start(artifacts)
        castLoop(artifacts)
        says = false
        record(artifacts)
        waitUntil("the question at its step in the review") { alice.showsText("First say what you mean in step ", substring = true) }
        alice.text("Close").performClick()
        waitUntil("the review closed") { alice.macros() == null }
        openList()
        assertTrue(alice.showsText("1 choice still to say what you mean by"), alice.screen())
        alice.text("Repeat ×10").performClick()
        waitUntil("the review at the question") { alice.showsText("First say what you mean in step ", substring = true) && alice.shows(choice("Exactly this one")) }
        assertNull(alice.macros()?.run, "nothing repeated yet")
        alice.node(choice("Exactly this one")).performScrollTo().performClick()
        waitUntil("the reason at once") { alice.showsText("Can't repeat it now: step ", substring = true) }
        assertTrue(alice.showsText("The Thopter Token is gone"), alice.screen())
        val chosen = assertNotNull(alice.macros()?.recording).steps
        val made = Macros.label(chosen.flatMap { it.picks }.single { it.name == "Thopter Token" }.readings.first(), chosen)
        alice.node(hasTestTag("macro-chip") and hasContentDescription("Exactly this one", substring = true) and hasContentDescription("Thopter Token", substring = true))
            .performScrollTo().performClick()
        waitUntil("the ways it can be meant") { alice.shows(choice(made)) }
        alice.node(choice(made)).performClick()
        waitUntil("the reason gone") { !alice.showsText("Can't repeat it now", substring = true) }
        val life = alice.life()
        repeat(2)
        assertEquals("Repeated 2 times", repeatEnded())
        assertEquals(life + 2 * artifacts.gain, alice.life())
        assertFalse(alice.refusalSeen || bob.refusalSeen, "no refusal: ${alice.shownTexts} ${bob.shownTexts}")
    }

    // STK-246, STK-249, STK-250, STK-251, STK-252, STK-266, STK-277, HIS-280, HIS-281, CR 400.7, CR 733.2a (Macros, owner 2026-12-06): the persist loop
    // ("Exactly this one" follows the Revenant through its returns) alone
    @Test fun persistLoop() = alone(persist)

    // STK-248, STK-251, STK-252, HIS-280, HIS-281, CR 400.7: the land loop (the Ruins sacrificed and returned from the graveyard) alone
    @Test fun landLoop() = alone(land)

    // STK-247, STK-248, STK-251, STK-252, HIS-280, HIS-281, CR 400.7, CR 704.5d (owner 2026-12-23): the artifact loop (what the Thopter
    // sacrificed means asked as Alice chooses it, the Knickknack recycled through the graveyard) alone
    @Test fun artifactLoop() = alone(artifacts)

    // STK-251, STK-252, HIS-279, HIS-292, HIS-294, CR 733.2a (owner 2026-12-23): the persist loop with Bob: his skip, Resolve, Undo and response
    @Test fun persistLoopWithBob() = withBob(persist)

    // STK-251, STK-252, HIS-279, HIS-292, HIS-294, CR 733.2a (owner 2026-12-23): the land loop with Bob
    @Test fun landLoopWithBob() = withBob(land)

    // STK-251, STK-252, HIS-279, HIS-292, HIS-294, CR 733.2a (owner 2026-12-23): the artifact loop with Bob
    @Test fun artifactLoopWithBob() = withBob(artifacts)

    // STK-251, STK-269, STK-237 (owner, 2026-12-12, 2026-12-23): the persist loop with Bob's Onlooker (a creature entering) remembered: with
    // his question in its first round the repeat doesn't begin
    @Test fun persistLoopStopsAtBobsQuestion() = stoppedByBobsQuestion(persist, TestCards.onlooker)

    // STK-251, STK-269, STK-237 (owner, 2026-12-12, 2026-12-23): the land loop with Bob's Surveyor (a land entering) remembered: with his
    // question in its first round the repeat doesn't begin
    @Test fun landLoopStopsAtBobsQuestion() = stoppedByBobsQuestion(land, TestCards.surveyor)
}
