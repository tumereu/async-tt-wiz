package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Autoplay (owner, 2026-12-06): which remembered answer answers which question. The same ability is the same ability of a
 * card with the same name, or of a token copy of it; a trigger order is remembered as a group, used when every trigger to
 * order belongs to it (the smallest such group, of the same size the one remembered last), and a group identical to one
 * remembered replaces it. The server takes a remembered answer from any device, never while its player is in Control.
 */
class AutoplayTest {
    private val trio = arcanum.engine.cards.Cards.invent("Opal Trio", "{0}", "Creature — Elemental",
        "When this creature enters, you gain 1 life.\nWhen this creature enters, you gain 2 life.\nWhen this creature enters, you may draw a card.", "1/1")
    private val duo = arcanum.engine.cards.Cards.invent("Opal Duo", "{0}", "Creature — Elemental",
        "When this creature enters, you gain 1 life.\nWhen this creature enters, you gain 2 life.\nWhen this creature enters, you may draw a card.", "1/1")
    private val mirror = arcanum.engine.cards.Cards.invent("Opal Mirror", "{0}", "Sorcery", "Create a token that's a copy of target creature you control.")

    private val reading = arcanum.engine.cards.Cards.invent("Opal Reading", "{0}", "Sorcery", "Draw a card.")
    private val sight = arcanum.engine.cards.Cards.invent("Opal Sight", "{4}", "Sorcery", "You gain 3 life.\nMiracle {1}")
    private val echo = arcanum.engine.cards.Cards.invent("Opal Echo", "{5}", "Sorcery", "You gain 4 life.\nMiracle {1}")
    private val augur = arcanum.engine.cards.Cards.invent("Opal Augur", "{0}", "Creature — Elemental",
        "You may reveal the first card you draw each turn as you draw it. Whenever you reveal an instant or sorcery card this way, " +
            "copy that card and you may cast the copy. That copy costs {2} less to cast.", "1/1")
    private val trail = arcanum.engine.cards.Cards.invent("Opal Trail", "{0}", "Sorcery", "Target creature you control explores.")

    private class Game(val server: AsyncServer) {
        val alice = server.alice
        val bob = server.bob
        fun s() = server.state().engine
        fun name(id: ObjectId) = s().obj(id)?.definition?.faces?.first()?.name

        /** Passes (Bob's assumed by Alice) until Alice's main phase with an empty Stack. */
        fun toMain() {
            repeat(60) {
                val s = s()
                if (s.turn.active == alice && s.turn.step == TurnStep.PrecombatMain && s.priority.holder == alice && s.stack.isEmpty() && s.pending == null) return
                val holder = s.priority.holder ?: error("no priority at ${s.turn} ${s.pending?.decision}")
                server.act(alice, Input.PassPriority(holder), assumed = holder != alice).getOrThrow()
            }
            error("never reached Alice's main phase")
        }

        /** Passes until a decision opens or the Stack is empty. */
        fun resolve() {
            repeat(20) {
                val s = s()
                if (s.pending != null || s.stack.isEmpty()) return
                val holder = s.priority.holder!!
                server.act(alice, Input.PassPriority(holder), assumed = holder != alice).getOrThrow()
            }
        }

        fun cast(name: String, target: ObjectId? = null) {
            val card = s().player(alice).hand.first { name(it) == name }
            server.act(alice, Input.Cast(alice, card), follow = { m ->
                val d = m.engine.pending?.decision
                if (d !is Decision.Targets || target == null) null
                else Engine.options(m.engine, alice, EnginePreferences.of(m.engine)).filterIsInstance<Input.Answer>()
                    .first { (it.answer as Answer.Targets).chosen == listOf(TargetRef.Object(target)) }
            }).getOrThrow()
            resolve()
        }

        fun answer(answer: Answer) { server.act(alice, Input.Answer(server.pending()!!.id, answer)).getOrThrow(); resolve() }

        fun pending(): Decision = assertNotNull(server.pending(), "a decision at ${s().turn}")
    }

    private fun game(alice: List<String>, seed: Long = 5): Game {
        val server = AsyncServer(EngineGames(seed, alice to List(40) { "Forest" }))
        server.start(server.alice)
        server.keepAndAssumeKeep(server.alice)
        return Game(server).also { it.toMain() }
    }

    /** The Trio's three enters triggers to order (Alice cast it). */
    private fun Game.trioOrder(): Decision.OrderTriggers {
        cast(trio)
        return assertIs(pending())
    }

    private fun order(answer: Input.Answer?) = (answer?.answer as Answer.Order?)?.order

    // STK-233, STK-185, CR 603.3b (Autoplay, owner 2026-12-06): the order sent with Remember on is the group's, used again for the same
    // triggers: the entry names each ability by its card's name and its text, in the order they went on the Stack
    @Test
    fun aRememberedGroupOrdersTheSameTriggers() {
        val g = game(List(40) { trio })
        val d = g.trioOrder()
        val sent = Answer.Order(d.triggers.map { it.index }.reversed())
        val entry = assertIs<Remembered.Order>(Autoplays.entry(g.server.state(), d, sent))
        assertEquals(3, entry.abilities.size)
        assertTrue(entry.abilities.all { it.name == trio })
        assertEquals(d.triggers.reversed().map { it.text }, entry.abilities.map { it.text })
        assertTrue(entry.cards.all { it != null }, "each ability with its card: ${entry.cards}")
        assertTrue(Autoplays.rememberable(g.server.state(), d))
        assertEquals(sent.order, order(Autoplays.answerOf(g.server.state(), d, Autoplay().with(entry))))
        assertNull(Autoplays.answerOf(g.server.state(), d, Autoplay()), "nothing remembered: asked")
    }

    // STK-233: every trigger to order must belong to a remembered group: a group of two of the three (a superset asked) answers
    // nothing; of the groups holding them all the smallest decides; of the same size, the one remembered last
    @Test
    fun theSmallestCoveringGroupDecidesAndOfTheSameSizeTheLater() {
        val g = game(List(40) { trio })
        val d = g.trioOrder()
        val model = g.server.state()
        val keys = assertIs<Remembered.Order>(Autoplays.entry(model, d, Answer.Order(d.triggers.map { it.index }))).abilities
        val (a, b, c) = keys
        val x = AbilityKey("Opal Other", "When this creature enters, you gain 3 life.")
        val y = AbilityKey("Opal Another", "When this creature enters, you gain 4 life.")
        fun indexOf(key: AbilityKey) = d.triggers[keys.indexOf(key)].index
        assertNull(Autoplays.answerOf(model, d, Autoplay().with(Remembered.Order(listOf(a, b)))), "a group of two of them: the three are asked")
        val big = Remembered.Order(listOf(x, c, b, a))
        val small = Remembered.Order(listOf(b, a, c))
        // The smallest covering group, whichever was remembered first
        for (autoplay in listOf(Autoplay().with(big).with(small), Autoplay().with(small).with(big)))
            assertEquals(listOf(b, a, c).map(::indexOf), order(Autoplays.answerOf(model, d, autoplay)))
        // Of the same size, the later
        val other = Remembered.Order(listOf(a, y, c, b))
        assertEquals(listOf(a, c, b).map(::indexOf), order(Autoplays.answerOf(model, d, Autoplay().with(big).with(other))))
        assertEquals(listOf(c, b, a).map(::indexOf), order(Autoplays.answerOf(model, d, Autoplay().with(other).with(big))))
    }

    // STK-234: remembering a group identical to one already remembered (the same abilities, whatever their order) replaces it
    @Test
    fun anIdenticalGroupReplacesTheEarlierOne() {
        val first = Remembered.Order(listOf(AbilityKey("A", "a"), AbilityKey("B", "b")))
        val again = Remembered.Order(listOf(AbilityKey("B", "b"), AbilityKey("A", "a")))
        val wider = Remembered.Order(listOf(AbilityKey("B", "b"), AbilityKey("A", "a"), AbilityKey("C", "c")))
        val autoplay = Autoplay().with(first).with(wider).with(again)
        assertEquals(listOf(wider, again), autoplay.remembered)
        assertEquals(listOf(wider), autoplay.without(first).remembered, "clearing it clears the identical group")
        // A "you may" answered again for the same ability and question replaces its earlier answer
        val yes = Remembered.May(AbilityKey("A", "a"), "Draw a card?", true)
        assertEquals(listOf(yes.copy(yes = false)), Autoplay().with(yes).with(yes.copy(yes = false)).remembered)
    }

    // STK-235: the same ability is that of a card with the same name or of a token copy of it: the Trio's group orders its token
    // copy's triggers, but not the Opal Duo's, whose abilities read the same
    @Test
    fun aTokenCopyHasTheSameAbilitiesAndAnotherNameDoesNot() {
        // The first seed whose opening hand holds the three
        val g = (1L..40L).asSequence().map { game(List(40) { i -> listOf(trio, mirror, duo)[i % 3] }, it) }
            .first { g -> listOf(trio, mirror, duo).all { n -> g.s().player(g.alice).hand.any { g.name(it) == n } } }
        val d = g.trioOrder()
        val group = assertIs<Remembered.Order>(Autoplays.entry(g.server.state(), d, Answer.Order(d.triggers.map { it.index })))
        val autoplay = Autoplay().with(group)
        g.answer(Answer.Order(d.triggers.map { it.index }))
        // The may trigger: answered no
        while (g.s().pending != null) g.answer(if (g.pending() is Decision.May) Answer.YesNo(false) else error("${g.pending()}"))
        g.resolve()
        val trioId = g.s().battlefield.single { g.name(it) == trio }
        g.cast(mirror, target = trioId)
        val copy = assertIs<Decision.OrderTriggers>(g.pending(), "the token's triggers")
        assertTrue(copy.triggers.all { t -> g.s().obj(t.source!!)?.token == true }, "the token's own")
        assertNotNull(Autoplays.answerOf(g.server.state(), copy, autoplay), "the token copy's triggers belong to the Trio's group")
        g.answer(Answer.Order(copy.triggers.map { it.index }))
        while (g.s().pending != null) g.answer(Answer.YesNo(false))
        g.resolve()
        g.cast(duo)
        val other = assertIs<Decision.OrderTriggers>(g.pending(), "the Duo's triggers")
        assertNull(Autoplays.answerOf(g.server.state(), other, autoplay), "another card's name: asked")
    }

    // STK-232: a "you may" of a resolving ability remembers its yes or no for that ability and question; a yes it can't pay
    // is never given, and the question is asked again once it is cleared
    @Test
    fun aRememberedYesOrNoAnswersTheSameMay() {
        val g = game(List(40) { trio })
        val d = g.trioOrder()
        g.answer(Answer.Order(d.triggers.map { it.index }))
        val may = assertIs<Decision.May>(g.server.pending()?.takeIf { it is Decision.May } ?: run { g.resolve(); g.pending() })
        val model = g.server.state()
        assertTrue(Autoplays.rememberable(model, may))
        val yes = assertIs<Remembered.May>(Autoplays.entry(model, may, Answer.YesNo(true)))
        assertEquals(trio, yes.ability.name)
        assertEquals("When this creature enters, you may draw a card.", yes.ability.text)
        assertEquals(may.text, yes.question)
        assertEquals(Answer.YesNo(true), Autoplays.answerOf(model, may, Autoplay().with(yes))?.answer)
        val no = assertIs<Remembered.May>(Autoplays.entry(model, may, Answer.YesNo(false)))
        assertEquals(Answer.YesNo(false), Autoplays.answerOf(model, may, Autoplay().with(yes).with(no))?.answer)
        assertNull(Autoplays.answerOf(model, may, Autoplay().with(yes).without(yes)), "cleared: asked")
        assertNull(Autoplays.answerOf(model, may, Autoplay().with(yes.copy(ability = yes.ability.copy(name = duo)))), "another card's ability")
        assertNull(Autoplays.answerOf(model, may.copy(payable = false), Autoplay().with(yes)), "a yes that can't be paid")
    }

    /** Alice's first turn (nothing drawn in it yet, CR 103.8a), [drawn] on top of her library and [held] in her hand, of a deck of [deck]. */
    private fun first(deck: List<String>, drawn: String, vararg held: String): Game = (1L..400L).asSequence()
        .map { seed -> game(List(40) { deck[it % deck.size] }, seed) }
        .first { g -> g.s().player(g.alice).let { p -> g.name(p.library.first()) == drawn && held.all { n -> p.hand.any { g.name(it) == n } } } }

    // STK-232, STK-265, CR 702.94a (push review 2026-12-24): the reveal of a card as it is drawn is the drawn card's own question (miracle), not the
    // spell's that draws it: her answer is remembered for that card, and another miracle card the same spell draws is still asked about
    @Test
    fun aRememberedRevealIsTheDrawnCardsOwn() {
        val deck = listOf(reading, sight, echo)
        fun reveal(card: String): Pair<GameModel, Decision.May> {
            val g = first(deck, card, reading)
            g.cast(reading)
            return g.server.state() to assertIs<Decision.May>(g.pending(), "the reveal of $card")
        }
        val (drawnSight, may) = reveal(sight)
        assertTrue(Autoplays.rememberable(drawnSight, may), "a \"you may\" as a spell resolves: it has the switch")
        val no = assertIs<Remembered.May>(Autoplays.entry(drawnSight, may, Answer.YesNo(false)))
        assertEquals(AbilityKey(sight, "You may reveal this card as you draw it."), no.ability)
        assertEquals(listOf((may.source as ObjectId.Card).card.value), no.cards, "listed with the card itself")
        assertEquals(Answer.YesNo(false), Autoplays.answerOf(drawnSight, may, Autoplay().with(no))?.answer)
        val (drawnEcho, other) = reveal(echo)
        assertEquals(may.text, other.text, "asked in the same words")
        assertNull(Autoplays.answerOf(drawnEcho, other, Autoplay().with(no)), "another miracle card: asked")
        val yes = assertIs<Remembered.May>(Autoplays.entry(drawnEcho, other, Answer.YesNo(true)))
        val both = Autoplay().with(no).with(yes)
        assertEquals(2, both.remembered.size, "each card's own")
        assertEquals(Answer.YesNo(false), Autoplays.answerOf(drawnSight, may, both)?.answer)
        assertEquals(Answer.YesNo(true), Autoplays.answerOf(drawnEcho, other, both)?.answer)
    }

    // STK-232, STK-265 (push review 2026-12-24): a permanent's "You may reveal the first card you draw each turn as you draw it." is that
    // permanent's, whatever draws the card; an explore's question stays the spell's that has the creature explore (CR 701.44a)
    @Test
    fun aRememberedAnswerIsForTheAbilityThatAsks() {
        val drawing = first(listOf(augur, reading), reading, augur, reading)
        drawing.cast(augur)
        drawing.cast(reading)
        val reveal = assertIs<Decision.May>(drawing.pending(), "the Augur's reveal")
        val kept = assertIs<Remembered.May>(Autoplays.entry(drawing.server.state(), reveal, Answer.YesNo(true)))
        assertEquals(AbilityKey(augur, "You may reveal the first card you draw each turn as you draw it."), kept.ability)
        assertEquals(Answer.YesNo(true), Autoplays.answerOf(drawing.server.state(), reveal, Autoplay().with(kept))?.answer)
        val exploring = first(listOf(augur, trail), trail, augur, trail)
        exploring.cast(augur)
        exploring.cast(trail, target = exploring.s().battlefield.single { exploring.name(it) == augur })
        val explore = assertIs<Decision.May>(exploring.pending(), "the explorer's card")
        val entry = assertIs<Remembered.May>(Autoplays.entry(exploring.server.state(), explore, Answer.YesNo(true)))
        assertEquals(trail, entry.ability.name)
    }

    // STK-237, STK-238, SYS-071, STK-036: the server takes another device's assumption of Alice's "you may" only as her remembered
    // answer, and never while she is in Control
    @Test
    fun theServerTakesARememberedAnswerFromAnyDeviceOutsideControl() {
        val g = game(List(40) { trio })
        val d = g.trioOrder()
        g.answer(Answer.Order(d.triggers.map { it.index }))
        val may = assertIs<Decision.May>(g.pending())
        val yes = assertIs<Remembered.May>(Autoplays.entry(g.server.state(), may, Answer.YesNo(true)))
        val server = g.server
        server.seen(g.bob, server.head)
        fun answer(id: String, value: Boolean) = Submission(id, server.head, listOf(Act.Perform(Input.Answer(may.id, Answer.YesNo(value)), assumed = true)))
        assertTrue(server.submit(answer("none", true), g.bob).isFailure, "nothing remembered: only Alice decides")
        server.autoplay = Autoplays.counted(mapOf(g.alice to (ResponseMode.FullControl to Autoplay().with(yes))))
        assertTrue(server.submit(answer("control", true), g.bob).isFailure, "Alice in Control: nothing autoplayed")
        server.autoplay = Autoplays.counted(mapOf(g.alice to (ResponseMode.Normal to Autoplay().with(yes))))
        assertTrue(server.submit(answer("other", false), g.bob).isFailure, "only the remembered answer")
        assertTrue(server.submit(answer("remembered", true), g.bob).isSuccess, "her remembered yes, by Bob's device")
    }

    // STK-238: the players' autoplays counted are those outside Control with something remembered
    @Test
    fun onlyAutoplaysOutsideControlCount() {
        val some = Autoplay().with(Remembered.May(AbilityKey("A", "a"), "q", true))
        val counted = Autoplays.counted(mapOf(PlayerId("a") to (ResponseMode.AutoSkip to some), PlayerId("b") to (ResponseMode.FullControl to some),
            PlayerId("c") to (ResponseMode.Normal to Autoplay())))
        assertEquals(setOf(PlayerId("a")), counted.keys)
    }

    // STK-236, TRN-059, WEB-031: settings changes are made on the device's settings as they are then: two quick ones keep each other, a
    // hold key's release changes the mode back only while it is still Control
    @Test
    fun settingsChangesKeepEachOther() {
        val a = Remembered.May(AbilityKey("A", "a"), "q", true)
        val b = Remembered.Order(listOf(AbilityKey("B", "b"), AbilityKey("C", "c")))
        var settings = PlaySettings()
        for (change in listOf(SettingsChange.Remember(a), SettingsChange.Remember(b), SettingsChange.Mode(ResponseMode.FullControl), SettingsChange.Forget(a)))
            settings = change.of(settings)
        assertEquals(listOf<Remembered>(b), settings.autoplay.remembered)
        assertEquals(ResponseMode.FullControl, settings.mode)
        assertEquals(ResponseMode.AutoSkip, SettingsChange.Mode(ResponseMode.AutoSkip, onlyFrom = ResponseMode.FullControl).of(settings).mode)
        assertEquals(ResponseMode.Normal, SettingsChange.Mode(ResponseMode.AutoSkip, onlyFrom = ResponseMode.FullControl)
            .of(settings.copy(mode = ResponseMode.Normal)).mode, "changed meanwhile: kept")
        assertEquals(ResponseMode.Normal, SettingsChange.NextMode.of(settings).mode)
    }

    // STK-236: the server's limit holds on the device: past the most entries the oldest goes (so the server never refuses the list)
    @Test
    fun theLimitsHold() {
        var autoplay = Autoplay()
        repeat(Autoplay.MAX_ENTRIES + 5) { autoplay = autoplay.with(Remembered.May(AbilityKey("A", "a"), "q$it", true)) }
        assertEquals(Autoplay.MAX_ENTRIES, autoplay.remembered.size)
        assertEquals("q5", (autoplay.remembered.first() as Remembered.May).question, "the oldest went")
    }

    // Problem reports (I-D43): a bundle's replay takes a past assumption of a remembered answer whatever is remembered now
    @Test
    fun aReplayTakesPastRememberedAnswers() {
        val g = game(List(40) { trio })
        val d = g.trioOrder()
        g.answer(Answer.Order(d.triggers.map { it.index }))
        val may = assertIs<Decision.May>(g.pending())
        val yes = assertIs<Remembered.May>(Autoplays.entry(g.server.state(), may, Answer.YesNo(true)))
        g.server.autoplay = mapOf(g.alice to Autoplay().with(yes))
        g.server.seen(g.bob, g.server.head)
        val base = g.server.head
        assertTrue(g.server.submit(Submission("assumed", base, listOf(Act.Perform(Input.Answer(may.id, Answer.YesNo(true)), assumed = true))), g.bob).isSuccess)
        val codec = g.server.history.codec
        val bundle = GameRepro(me = g.bob.value, definitions = codec.encodeDefinitions(), lineStart = "root",
            base = codec.encodeModel(g.server.stateAt("root")), events = g.server.line().map(codec::encodeEvent), localHead = g.server.head)
        assertEquals(emptyList(), bundle.check().filter { it.event == "assumed" }, "the assumption made again (nothing remembered in the bundle)")
    }
}
