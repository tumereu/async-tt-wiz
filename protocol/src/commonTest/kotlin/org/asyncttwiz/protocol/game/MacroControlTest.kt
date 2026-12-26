package org.asyncttwiz.protocol.game

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Macros (owner, 2026-12-24): while Alice records she is in Control and every choice is asked, also one that only one answer fits, so each is a
 * step of hers; her passes are kept but counted nowhere. In the rounds of a repeat a question with a single answer is no reason to stop, a
 * payment that takes more than the recorded one did is, and so is a game she would lose.
 */
internal class MacroControlTest : MacroTable() {
    private val pyre = Cards.invent("Opal Pyre", "{0}", "Artifact", "{0}: Each player sacrifices a creature of their choice. Create a 1/1 green Dog creature token.")
    private val vow = Cards.invent("Opal Vow", "{0}", "Artifact", "{0}: You lose 4 life.")
    private val plague = Cards.invent("Opal Plague", "{0}", "Artifact", "{0}: Each player loses 4 life.")
    private val thorn = Cards.invent("Opal Thorn", "{0}", "Artifact", "{T}: Add {R}. This artifact deals 1 damage to you.")
    private val bauble = Cards.invent("Opal Bauble", "{0}", "Artifact", "{T}, Sacrifice this artifact: Add {R}.")
    private val boon = Cards.invent("Opal Boon", "{0}", "Instant", "You gain 1 life.")
    private val toll = Cards.invent("Opal Toll", "{0}", "Enchantment", "Whenever a creature you control dies, you may pay {1}. If you do, you gain 1 life.")
    private val cowl = Cards.invent("Opal Cowl", "{5}", "Creature — Spirit",
        "Morph {2} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "4/4")

    private val regent = Cards.invent("Opal Regent", "{0}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3")
    private val barge = Cards.invent("Opal Barge", "{0}", "Artifact — Vehicle", "Crew 1", "3/3")
    private val galley = Cards.invent("Opal Galley", "{0}", "Artifact — Vehicle",
        "Crew 1\nYou may remove a loyalty counter from a planeswalker you control rather than pay Opal Galley's crew cost.", "4/4")

    /** Alice's table with [cards] cast, in her main phase; [hand]: how many more cards she holds. */
    private fun table(cards: List<String>, hand: Int = 3): DeviceSim {
        val sim = game(cards + List(10) { golem }, cards, hand = cards.size + hand)
        for (name in cards) cast(sim, name)
        return sim
    }

    /** How many choices of hers Alice's last activation holds: those the game asked her. */
    private fun choices(sim: DeviceSim): Int = sim.server.line().last { e -> e.author == sim.alice.value && e.engine?.steps.orEmpty().any { it.input is Input.Activate } }
        .engine!!.steps.count { it.input is Input.Answer }

    /** What Alice did and chose in the round recorded or under review, without her passes. */
    private fun done(sim: DeviceSim): List<String> = draft(sim).filter { it.input !is Input.PassPriority }.map { it.kind }

    /** Alice records [round] and stops, the review open. */
    private fun record(sim: DeviceSim, round: () -> Unit) {
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        round()
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(5)}")
        assertNotNull(alices.macroShown()?.recording, "${alices.recentRecord(5)}")
    }

    // STK-277, STK-278, STK-241, STK-036 (owner, 2026-12-24: "every choice is asked even when only one option fits (no automatic picks), so every choice becomes a step with its meaning
    // chip"): on Quick, the only creature there is to sacrifice is chosen without asking; while she records it is asked and a step of hers, and her ability waits for her own
    // pass; once she has stopped both are as before
    @Test
    fun everyChoiceIsAskedWhileSheRecords() {
        val sim = table(listOf(altar, revenant, freeMender))
        val alices = sim.device(sim.alice)
        activate(sim, altar, answers(sim))
        assertEquals(0, choices(sim), "the only creature: not asked")
        activate(sim, freeMender, answers(sim))
        assertEquals(ResponseMode.AutoSkip to false, alices.mode to alices.everyChoice)
        record(sim) {
            assertEquals(Triple(ResponseMode.FullControl, ResponseMode.AutoSkip, true), Triple(alices.mode, alices.settings.mode, alices.everyChoice))
            use(sim, altar, follow = answers(sim))
            assertEquals(1, choices(sim), "the only creature: asked")
            val s = sim.server.state().engine
            assertTrue(s.stack.isNotEmpty() && s.priority.holder == sim.alice && alices.status == GameDevice.Status.YourMove, "her ability waits for her: ${alices.status}")
            assertTrue(sim.alice in s.askedEveryChoice)
            resolve(sim)
            activate(sim, freeMender, answers(sim))
        }
        assertEquals(listOf("Activate", "ChooseObjects", "Activate", "Targets"), done(sim))
        assertEquals(4, Macros.count(draft(sim)))
        assertTrue(draft(sim).size > 4, "her passes are there too: ${draft(sim).map { it.text }}")
        // STK-266: the one that fit has its meaning
        assertEquals("Exactly this one", Macros.label(draft(sim)[1].picks.single().let { pick -> pick.slots.map { draft(sim)[1].slots[it].qualifier } }))
        assertEquals(ResponseMode.AutoSkip to false, alices.mode to alices.everyChoice)
        activate(sim, altar, answers(sim))
        assertEquals(0, choices(sim), "not asked again once the recording is over")
        assertTrue(sim.alice !in sim.server.state().engine.askedEveryChoice)
        assertEquals(emptyList(), sim.equivalence())
        assertTrue(!alices.needsReload && !sim.device(sim.bob).needsReload)
    }

    // STK-277, STK-173, STK-213 (owner, 2026-12-24): the point she stands at as she stops recording stays hers; from the next one on her own mode counts
    @Test
    fun herOwnModeIsBackFromTheNextPointOn() {
        for (mode in listOf(ResponseMode.AutoSkip, ResponseMode.Normal)) {
            val sim = table(listOf(chime))
            val alices = sim.device(sim.alice)
            alices.settings(alices.settings.copy(mode = mode)); sim.settle()
            val life = life(sim, sim.alice)
            record(sim) { repeat(2) { use(sim, chime) { null } } }
            sim.settle()
            assertEquals(2 to sim.alice, sim.server.state().engine.let { it.stack.size to it.priority.holder }, "nothing passed for her: ${alices.recentRecord(5)}")
            assertEquals(GameDevice.Status.YourMove to mode, alices.status to alices.mode)
            resolve(sim)
            assertEquals(life + 2, life(sim, sim.alice))
            // On her own mode her device lets her ability resolve by itself
            use(sim, chime) { null }
            assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
            assertEquals(life + 3, life(sim, sim.alice))
        }
    }

    // STK-277 (owner, 2026-12-24): a question she answered before it came is answered by her phone as it comes; while she records that is a choice of hers as any other, a step made again each round
    @Test
    fun anAnswerGivenEarlyIsAStep() {
        val sim = table(listOf(cradle))
        val alices = sim.device(sim.alice)
        // Once before she records: the question asks her, and tells what an answer to it is kept under
        use(sim, cradle) { null }
        repeat(4) { if (alices.model.engine.pending == null) { assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}"); sim.settle() } }
        val key = EarlyAnswer.keyOf(assertIs<Decision.May>(alices.model.engine.pending?.decision, "${alices.status} ${alices.recentRecord(5)}"))
        answersMay(sim, yes = true)
        record(sim) {
            assertIs<GameDevice.Acted.Sent>(alices.earlyAnswer(key, EarlyAnswer(sim.alice, key, Answer.YesNo(true), turn = 1)), "${alices.recentRecord(5)}"); sim.settle()
            activate(sim, cradle) { null }
            assertTrue(mainOf(sim, sim.alice), "answered by itself: ${alices.recentRecord(8)}")
        }
        assertEquals(listOf("Activate", "May"), done(sim))
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(5, tokens(sim))
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // STK-271, STK-278, CR 708.2a: a spell cast face down has no name; it is part of the round as any other, what her pass let resolve told without one
    @Test
    fun aFaceDownSpellIsPartOfARound() {
        val cards = listOf(well, well, well, cowl)
        val sim = game(cards + List(10) { golem }, cards, hand = 7)
        repeat(3) { cast(sim, well) }
        val alices = sim.device(sim.alice)
        record(sim) {
            val s = alices.model.engine
            val card = s.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == cowl }
            val faceDown = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Cast>().first { it.card == card && it.way.alternative != null }
            assertIs<GameDevice.Acted.Sent>(alices.act(faceDown, follow = answers(sim)), "${alices.recentRecord(5)}"); sim.settle()
            assertTrue(sim.server.state().engine.let { it.obj(it.stack.single())!!.faceDown }, "$faceDown")
            resolve(sim)
            assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        }
        assertEquals(listOf("Cast", "ManaPayment"), done(sim))
        assertEquals("A face-down spell resolves", Macros.lines(draft(sim)).filterIsInstance<MacroLine.Passes>().single().text)
        // STK-252: Bob reads why a round stops at a step in its words, and he never saw the card
        assertEquals("Cast a card face down", draft(sim).first().text)
        assertTrue(draft(sim).none { cowl in it.text }, "${draft(sim).map { it.text }}")
        assertTrue(alices.macro(MacroCommand.CloseReview), "${alices.recentRecord(5)}")
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    /** Alice's Chime has its ability on the Stack and she began to record; Bob answered it with Opal Boon and passed, which the server has. Both devices leave the other player's passes to them. */
    private fun boonAnswersHerChime(): DeviceSim {
        val cards = listOf(chime, altar, pup)
        val sim = game(cards + List(10) { golem }, cards, bob = List(30) { boon }, hand = 6)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        // He has seen all that came before it: his response is made at the head, where her recording goes on
        catchUp(sim, sim.bob)
        // Her own mode is Control: Bob's phone takes no pass of hers for granted
        alices.settings(alices.settings.assuming(AssumeResolves.Never).copy(mode = ResponseMode.FullControl))
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never))
        bobInControl(sim)
        use(sim, chime) { null }
        passes(sim)
        assertEquals(sim.bob, sim.server.state().engine.priority.holder, "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.Record))
        bobCasts(sim, boon)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob)), "${bobs.recentRecord(5)}"); sim.settle(only = listOf(sim.bob))
        return sim
    }

    /** [boonAnswersHerChime], and Bob assumes that she lets it resolve; she has heard of the response alone and passes too: his event, which the server has, and hers, not sent yet, are the
     * same but for her switch. */
    private fun passesCrossing(): Pair<DeviceSim, GameEvent> {
        val sim = boonAnswersHerChime()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        assertIs<GameDevice.Acted.Sent>(bobs.assume(), "${bobs.status} ${bobs.recentRecord(5)}"); sim.settle(only = listOf(sim.bob))
        val his = sim.server.line().last()
        assertEquals(Input.PassPriority(sim.alice), his.assumed?.input, "${bobs.status} ${bobs.recentRecord(5)}")
        while (alices.session.head != his.parentId) sim.deliver(sim.alice, 1)
        alices.playToStop()
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.status} ${alices.recentRecord(5)}")
        assertEquals(true to null, alices.session.pending.single().everyChoice to his.everyChoice, "${alices.recentRecord(8)}")
        return sim to his
    }

    // STK-277, SYS-077, HIS-232 (owner, 2026-12-24): her pass, the first thing she does while recording, crosses Bob's assumption of it on the wire. His is the same event but for her switch: it takes
    // hers' place with nothing taken back, it is a pass of her round, and her next event says again that every choice is asked
    @Test
    fun herPassCrossesBobsAssumptionOfIt() {
        val (sim, his) = passesCrossing()
        val alices = sim.device(sim.alice)
        val hers = alices.session.pending.single()
        sim.settle()
        assertEquals(his.id, alices.adoptedAs(hers.id), "${alices.recentRecord(8)}")
        assertTrue(alices.everyChoice)
        assertTrue(alices.model.engine.askedEveryChoice.isEmpty(), "as his event left it")
        sound(sim)
        alices.settings(alices.settings.assuming(AssumeResolves.Always))
        bothPass(sim)
        assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        assertTrue(sim.alice in sim.server.state().engine.askedEveryChoice, "said by her next event")
        use(sim, altar, follow = answers(sim, pup))
        assertEquals(1, choices(sim), "the only creature: asked")
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "ChooseObjects"), done(sim))
        assertEquals(Input.PassPriority(sim.alice), draft(sim).first().input, "the pass that crossed is there too")
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // STK-277, SYS-077 (owner, 2026-12-24): what she does while her pass that crossed his is still on its way: the server makes it after his event, which says nothing of her choices, so it says itself
    // that each is asked (or, once she has stopped recording, needn't say that none is any more). Her phone has it so too, whether it hears of his event before hers is sent or after
    @Test
    fun whatSheDoesRightAfterAPassThatCrossedIsAskedAlike() {
        for (records in listOf(true, false)) for (heard in listOf(true, false)) {
            val case = "records $records, heard of his before hers went out $heard"
            val (sim, his) = passesCrossing()
            val alices = sim.device(sim.alice)
            val hers = alices.session.pending.single()
            if (!records) assertTrue(alices.macro(MacroCommand.StopRecording), "$case: ${alices.recentRecord(5)}")
            use(sim, altar, only = emptyList(), follow = answers(sim, pup))
            val next = alices.session.pending.last()
            assertEquals(listOf(hers.id, next.id), alices.session.pending.map { it.id }, case)
            assertEquals(if (records) null else false, next.everyChoice, "$case: after her own pass")
            if (heard) sim.deliver(sim.alice)
            sim.settle()
            assertEquals(his.id, alices.adoptedAs(hers.id), "$case: ${alices.recentRecord(8)}")
            assertEquals(if (records) true else null, sim.server.line().single { it.id == next.id }.everyChoice, "$case: after his")
            assertEquals(if (records) 1 else 0, choices(sim), "$case: the only creature")
            assertEquals(records, sim.alice in sim.server.state().engine.askedEveryChoice, case)
            sound(sim)
        }
    }

    // STK-277, SYS-077 (owner, 2026-12-24): the same for what she was still choosing for as his event came
    @Test
    fun whatSheWasChoosingForAsAPassCrossedIsAskedAlike() {
        val (sim, his) = passesCrossing()
        val alices = sim.device(sim.alice)
        val hers = alices.session.pending.single()
        val s = alices.model.engine
        val activation = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == onField(alices.model, altar) }
        val flow = assertNotNull(alices.begin(), "${alices.status} ${alices.recentRecord(5)}")
        flow.perform(activation)
        sim.flush(sim.alice); sim.deliver(sim.alice)
        assertEquals(his.id, alices.adoptedAs(hers.id), "${alices.recentRecord(8)}")
        flow.perform(assertNotNull(answers(sim, pup)(alices.model), "the only creature: asked"))
        val next = assertIs<GameDevice.Acted.Sent>(alices.send(), "${alices.recentRecord(8)}").event
        assertEquals(true, next.everyChoice)
        sim.settle()
        assertEquals(next, sim.server.line().last())
        sound(sim)
    }

    // STK-277, SYS-077, HIS-107 (owner, 2026-12-24): she is asked every choice already and goes back a step, so her pass starts a line and says nothing of her choices. Bob's assumption of it starts
    // that line too and, his own, leaves her asked no more: what she did after her pass says again that she is, on the server as on her phone
    @Test
    fun herPassThatStartsALineCrossesBobsAssumptionOfIt() {
        val sim = table(listOf(chime, altar, pup))
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        catchUp(sim, sim.bob)
        bobs.settings(bobs.settings.assuming(AssumeResolves.Never)); sim.settle()
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        use(sim, chime) { null }
        use(sim, altar, follow = answers(sim, pup))
        assertIs<GameDevice.Undo.Free>(alices.undo(), "${alices.recentRecord(5)}"); sim.settle()
        assertTrue(sim.alice in sim.server.state().engine.askedEveryChoice)
        val his = assertIs<GameDevice.Acted.Sent>(bobs.assume(), "${bobs.status} ${bobs.recentRecord(5)}").event
        sim.flush(sim.bob)
        val hers = assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.status} ${alices.recentRecord(5)}").event
        sim.automatically { alices.advance(sim.now) }
        val next = alices.session.pending.last()
        assertEquals(listOf(hers.id, next.id), alices.session.pending.map { it.id }, "Bob's pass assumed after hers: ${alices.recentRecord(5)}")
        assertEquals(Input.PassPriority(sim.bob), next.assumed?.input)
        assertEquals(listOf(null, null), listOf(hers, next).map { it.everyChoice }, "said before")
        assertTrue(hers.startsLine != null && hers.startsLine == his.startsLine, "${hers.startsLine} ${his.startsLine}")
        sim.settle()
        assertEquals(his.id, alices.adoptedAs(hers.id), "${alices.recentRecord(8)}")
        assertEquals(true, sim.server.line().single { it.id == next.id }.everyChoice)
        sound(sim)
        use(sim, altar, follow = answers(sim, pup))
        assertEquals(1, choices(sim), "the only creature: asked")
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(5)}")
        assertEquals(listOf("Activate", "Activate", "ChooseObjects"), done(sim))
        catchUp(sim, sim.bob); sim.settle()
        sound(sim)
    }

    // STK-277, SYS-077, HIS-096 (owner, 2026-12-24): the other way round: her pass comes first, and says that she is asked every choice from there on. It takes the place of the pass Bob's phone had
    // assumed of her, and what he did since stays as he did it
    @Test
    fun whatBobDidSinceAPassThatCrossedStays() {
        val sim = boonAnswersHerChime()
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        sim.deliver(sim.alice)
        alices.playToStop()
        val hers = assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.status} ${alices.recentRecord(5)}").event
        assertEquals(true, hers.everyChoice)
        sim.flush(sim.alice)
        repeat(2) { assertIs<GameDevice.Acted.Sent>(bobs.assume(), "${bobs.status} ${bobs.recentRecord(5)}") }
        bobCasts(sim, boon)
        val his = bobs.session.pending
        assertEquals(3, his.size)
        sim.settle()
        assertEquals(hers.id, bobs.adoptedAs(his.first().id), "${bobs.recentRecord(8)}")
        assertEquals(listOf(hers.id) + his.drop(1).map { it.id }, sim.server.line().takeLast(3).map { it.id })
        assertTrue(sim.alice in bobs.model.engine.askedEveryChoice)
        sound(sim)
    }

    // STK-277 (owner, 2026-12-24: "the macro is in full control"): with the game open on another device of hers that one is in Control too from her first step on, and passes nothing for her while she
    // records. It stays so once the recording is over, until she acts again on either: from then on it is in her own mode
    @Test
    fun herOtherDeviceLeavesEveryPointToHerToo() {
        for (there in listOf(false, true)) {
            val sim = table(listOf(chime))
            val phone = sim.device(sim.alice)
            val browser = sim.second(sim.alice)
            fun waits(case: String) {
                browser.playToStop()
                sim.automatically { browser.advance(sim.now) }
                assertEquals(emptyList(), browser.take(sim.now).filterIsInstance<org.asyncttwiz.protocol.GameAction.Submit>(), "$case: ${browser.recentRecord(5)}")
                assertEquals(Triple(GameDevice.Status.YourMove, ResponseMode.FullControl, true), Triple(browser.status, browser.mode, browser.macroShown()?.elsewhere), "$case: ${browser.recentRecord(5)}")
            }
            assertTrue(phone.macro(MacroCommand.Record))
            assertEquals(ResponseMode.AutoSkip, browser.mode)
            use(sim, chime) { null }
            waits("while she records")
            assertEquals(false, phone.macroShown()?.elsewhere)
            assertTrue(phone.macro(MacroCommand.StopRecording) && phone.macro(MacroCommand.CloseReview))
            assertEquals(ResponseMode.AutoSkip, phone.mode)
            waits("once she has stopped")
            if (there) {
                assertIs<GameDevice.Acted.Sent>(browser.act(Input.PassPriority(sim.alice)), "${browser.recentRecord(5)}")
                sim.flushOther(sim.alice, browser)
                sim.settle()
            } else resolve(sim)
            assertTrue(mainOf(sim, sim.alice), "${phone.status} ${phone.recentRecord(5)}")
            assertTrue(sim.alice !in sim.server.state().engine.askedEveryChoice)
            browser.playToStop()
            for (d in listOf(phone, browser)) assertEquals(ResponseMode.AutoSkip to null, d.mode to d.macroShown(), "${d.recentRecord(5)}")
            assertTrue(!browser.needsReload)
            sound(sim)
        }
    }

    // STK-277 (owner, 2026-12-24: "the macro is in full control"): a phone she used a macro on, asleep while she records on another device, hears of what she did there only as it loads the game: it is in
    // Control too then and passes nothing for her, also where the game it is sent begins after all of that. With nothing done elsewhere meanwhile it knows that the macro was its own
    @Test
    fun aPhoneAsleepWhileSheRecordsElsewhereLeavesEveryPointToHer() {
        for (meanwhile in listOf("nothing", "her step", "her step, seen by Bob")) {
            val sim = table(listOf(chime))
            val phone = sim.device(sim.alice)
            val browser = sim.second(sim.alice)
            record(sim) { use(sim, chime) { null }; resolve(sim) }
            assertTrue(phone.macro(MacroCommand.CloseReview))
            assertEquals(ResponseMode.AutoSkip, phone.mode)
            browser.playToStop()
            if (meanwhile != "nothing") {
                assertTrue(browser.macro(MacroCommand.Record), "${browser.recentRecord(5)}")
                val s = browser.model.engine
                val step = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == onField(browser.model, chime) }
                assertIs<GameDevice.Acted.Sent>(browser.act(step), "${browser.recentRecord(5)}")
                sim.flushOther(sim.alice, browser)
                if (meanwhile != "her step") sim.settle(only = listOf(sim.bob))
            }
            assertTrue(sim.alice in sim.server.state().engine.askedEveryChoice, meanwhile)
            val again = sim.load(sim.alice)
            again.carryMacros(phone)
            again.playToStop()
            sim.automatically { again.advance(sim.now) }
            assertEquals(emptyList(), again.take(sim.now).filterIsInstance<org.asyncttwiz.protocol.GameAction.Submit>(), "$meanwhile: ${again.recentRecord(5)}")
            val elsewhere = meanwhile != "nothing"
            assertEquals((if (elsewhere) ResponseMode.FullControl else ResponseMode.AutoSkip) to elsewhere, again.mode to (again.macroShown()?.elsewhere ?: false),
                "$meanwhile: ${again.recentRecord(5)}")
        }
    }

    // STK-277, TRN-057, CMB-047, STK-036 (owner, 2026-12-24): an End turn going on ends as she begins to record: Control stops at her next point instead of the turn going by
    @Test
    fun anEndTurnGoingOnEndsAsSheBeginsToRecord() {
        val sim = table(listOf(chime))
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.assuming(AssumeResolves.Never))
        bobInControl(sim)
        alices.endTurn(sim.now); sim.settle(only = listOf(sim.alice))
        assertEquals(sim.bob, sim.server.state().engine.priority.holder, "her pass waits for his: ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        sim.deliver(sim.bob); catchUp(sim, sim.bob)
        assertIs<GameDevice.Acted.Sent>(sim.device(sim.bob).act(Input.PassPriority(sim.bob)), "${sim.device(sim.bob).recentRecord(5)}"); sim.settle()
        // Bob's phone assumed her pass there already (HIS-096): hers waits for her at it
        val s = alices.model.engine
        assertEquals(Triple(1, TurnStep.BeginningOfCombat, sim.alice), Triple(s.turn.number, s.turn.step, s.priority.holder), "${alices.recentRecord(8)}")
        assertEquals(Input.PassPriority(sim.alice), assertIs<GameDevice.Status.Stopped>(alices.status, "${alices.recentRecord(8)}").assumed)
    }

    // STK-277, SYS-063 (owner, 2026-12-24): the other player's device neither passes for her nor answers her one-answer question while she records, though its settings say she is on Quick:
    // his own pass lets her ability resolve, and her only creature is asked for as it does
    @Test
    fun theOtherDeviceDecidesNothingForHer() {
        val sim = table(listOf(pyre, pup))
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.assuming(AssumeResolves.Never))
        bobInControl(sim)
        assertTrue(alices.macro(MacroCommand.Record))
        use(sim, pyre) { null }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}"); sim.settle()
        bobPasses(sim)
        val asked = assertIs<Decision.ChooseObjects>(alices.model.engine.pending?.decision, "${alices.status} ${alices.recentRecord(8)}")
        assertEquals(1 to sim.alice, asked.options.size to asked.player)
        assertEquals(GameDevice.Status.YourMove, alices.status)
        assertIs<GameDevice.Acted.Sent>(alices.act(answers(sim, pup)(alices.model)!!), "${alices.recentRecord(5)}"); sim.settle()
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "ChooseObjects"), done(sim))
        assertEquals(1, tokens(sim), "the Dog")
        assertTrue(!alices.needsReload && !sim.device(sim.bob).needsReload)
    }

    // STK-277, STK-251, HIS-097 (owner, 2026-12-24): in a repeat her every choice is asked as in the recorded round, so the same steps answer it; the other player's response ends that
    // for the line it begins
    @Test
    fun aRepeatIsAskedAsTheRecordedRoundWas() {
        val sim = repeatedWhileAway(4, ResponseMode.FullControl)
        val bobs = sim.device(sim.bob)
        assertTrue(sim.alice in sim.server.state().engine.askedEveryChoice)
        assertEquals(ResponseMode.AutoSkip, sim.device(sim.alice).mode, "her own mode stays hers")
        bobs.playToStop()
        bobCasts(sim, snare, altar)
        sim.settle()
        assertTrue(sim.server.state().engine.askedEveryChoice.isEmpty())
        assertEquals("Bob responded in round 1 of 4", ended(sim))
        assertEquals(emptyList(), sim.equivalence())
    }

    // STK-277 (owner, 2026-12-24): what the table works out ahead of her action (a cast, a declaration) begins from the state her event begins from: every choice asked from the first
    // action of a recording on, and no longer from the first one after it
    @Test
    fun whatTheTableWorksOutAheadAsksTheSame() {
        val sim = table(listOf(altar, revenant))
        val alices = sim.device(sim.alice)
        fun asks(): Boolean {
            val view = EngineView(alices.model.engine, alices.model.table, sim.alice, everyChoice = alices.everyChoice)
            assertEquals(alices.model.engine, view.state, "the board shown is the line's own state")
            val s = view.acting.deepCopy()
            val input = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == onField(alices.model, altar) }
            Engine.perform(s, input, EnginePreferences.of(s)).changes.forEach(s::apply)
            return s.pending?.decision is Decision.ChooseObjects
        }
        assertTrue(!asks())
        assertTrue(alices.macro(MacroCommand.Record))
        assertTrue(asks(), "before her first event of it")
        activate(sim, altar, answers(sim))
        assertTrue(asks())
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(!asks(), "the state still says so, her next event won't")
    }

    // STK-277 (owner, 2026-12-24): an input the engine refuses leaves nothing behind, whether every choice is asked included
    @Test
    fun aRefusedInputLeavesNothingBehind() {
        val sim = table(listOf(chime))
        val m = sim.server.state()
        val before = m.engine.deepCopy()
        val b = EventBuilder(m, "refused", sim.server.head, sim.alice.value)
        b.everyChoice = true
        assertFails { b.perform(Input.PassPriority(sim.bob)) }
        assertTrue(b.empty, "${b.engineSteps}")
        assertEquals(before, m.engine)
        b.perform(Input.PassPriority(sim.alice))
        assertEquals(listOf(null, Input.PassPriority(sim.alice)), b.engineSteps.map { it.input })
        assertNotNull(Host.askEveryChoice(m.engine, sim.alice, false), "asked from here on")
        b.abandon()
        assertEquals(before, m.engine)
    }

    // STK-281, STK-251 (owner, 2026-12-24): each player sacrifices a creature, then a Dog comes: the recorded round had none to sacrifice and was asked nothing, each later one has the Dog
    // of the round before, the only one there is: it is given by itself and the repeat goes on. With another creature there is something to decide: it stops
    @Test
    fun aNewQuestionWithOneAnswerIsAnsweredByItself() {
        val sim = table(listOf(pyre))
        val alices = sim.device(sim.alice)
        record(sim) { activate(sim, pyre) { null } }
        assertEquals(listOf("Activate"), done(sim))
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(1, tokens(sim), "the last round's Dog")
        val repeated = sim.server.line().filter { it.macro != null }
        assertEquals(3, repeated.sumOf { e -> e.engine!!.steps.count { it.input is Input.Answer } }, "asked each time, given by itself")
        // STK-278: her passes are kept, and counted nowhere
        assertEquals(setOf(1), repeated.map { it.macro!!.steps }.toSet())
        cast(sim, golem)
        assertTrue(!alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 3)))
        val told = assertNotNull(alices.macroShown()?.notice).let { Macros.said(it, sim.alice) { _ -> "Bob" } }
        assertTrue(told.startsWith("Can't repeat it now: after step 1, the game asks for ") && told.endsWith("at this point, which it didn't in the recorded round"), told)
        assertEquals(emptyList(), sim.equivalence())
    }

    // STK-279, STK-266 (owner, 2026-12-24): autotapped anew each round, a repeat's mana never takes more from her than the recorded payment did: with a Well recorded it stops before the
    // round only a Thorn (1 life) or a Bauble (sacrificed) could pay; recorded with a Thorn, the next Thorn's life is the same price
    @Test
    fun aCostlierPaymentStopsTheRepeat() {
        for ((source, cost) in listOf(thorn to "1 life", bauble to bauble)) {
            val sim = table(listOf(chanter, well, well, source))
            record(sim) { activate(sim, chanter, answers(sim)) }
            assertEquals(listOf("Activate", "ManaPayment"), done(sim))
            assertEquals("Autotap mana", Macros.answerLabel(draft(sim).first { it.kind == "ManaPayment" }, Qualifier.AnyFits))
            val life = life(sim, sim.alice)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(10)), "${refused(sim)}")
            sim.settle()
            assertEquals("Stopped after 1 of 10: step 2, paying the mana would cost $cost this time", ended(sim))
            assertEquals(life + 1, life(sim, sim.alice))
            assertTrue(sim.server.state().let { m -> !m.engine.obj(onField(m, source))!!.tapped }, "nothing of the round made")
        }
        for (source in listOf(thorn, bauble)) {
            val sim = table(listOf(chanter, source, source, source))
            record(sim) { activate(sim, chanter, answers(sim)) }
            val life = life(sim, sim.alice)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(10)), "${refused(sim)}")
            sim.settle()
            assertEquals("Stopped after 2 of 10: step 1, not enough mana for $chanter's ability", ended(sim), "the same price goes on")
            assertEquals(life + (if (source == thorn) 0 else 2), life(sim, sim.alice))
        }
    }

    // STK-279, CR 605.3a, 118.12 (owner, 2026-12-24): so does a payment one of her triggers asks as it resolves, its mana paid as in any other
    @Test
    fun aCostlierPaymentAsSomethingResolvesStopsTheRepeat() {
        for ((source, cost) in listOf(thorn to "1 life", bauble to bauble)) {
            val cards = listOf(altar, toll) + List(4) { pup } + listOf(well, well, source)
            val sim = game(cards + List(4) { golem }, cards, hand = cards.size + 3)
            for (name in cards) cast(sim, name)
            meaning = "Any $pup"
            val alices = sim.device(sim.alice)
            record(sim) {
                activate(sim, altar, answers(sim, pup))
                val payment = assertIs<Decision.ManaPayment>(alices.model.engine.pending?.decision, "${alices.status} ${alices.recentRecord(5)}")
                assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(payment.id, Answer.ManaPayment(payment.suggestion))), "${alices.recentRecord(5)}"); sim.settle()
                resolve(sim)
            }
            assertEquals(listOf("Activate", "ChooseObjects", "May", "ManaPayment"), done(sim))
            val life = life(sim, sim.alice)
            assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
            sim.settle()
            assertEquals("Stopped after 1 of 10: step 4, paying the mana would cost $cost this time", ended(sim))
            assertEquals(life + 2, life(sim, sim.alice))
            assertTrue(sim.server.state().let { m -> !m.engine.obj(onField(m, source))!!.tapped }, "nothing of the round made")
        }
    }

    // STK-283, STK-281, STK-279 (owner, 2026-12-24): a loyalty counter that pays in the recorded round pays in each later one, until there is none left. Where that round paid otherwise a
    // repeat takes none: the next round's Vehicle, crewed by the same words, could only be crewed with one, so the game asks what it didn't ask then; and the way taken then can't be paid now
    @Test
    fun aLoyaltyCounterPaysInARepeatOnlyAsInTheRecordedRound() {
        fun loyalty(sim: DeviceSim) = sim.server.state().let { m ->
            m.engine.battlefield.firstOrNull { Macros.nameOf(m, it) == regent }?.let { m.engine.obj(it)!!.counters(CounterKind.Loyalty) } ?: 0 }
        val sim = table(listOf(galley, regent))
        record(sim) {
            activate(sim, galley) { m -> (m.engine.pending?.decision as? Decision.ChooseOption)?.let { d -> Input.Answer(d.id, Answer.Option(d.options.single { "loyalty" in it })) }
                ?: answers(sim, regent)(m) }
        }
        assertEquals(listOf("Activate", "ChooseOption", "ChooseObjects"), done(sim))
        assertEquals(2, loyalty(sim))
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals("Stopped after 2 of 10: step 1, $galley's ability can't be activated", ended(sim))
        assertEquals(0, loyalty(sim))
        assertEquals(emptyList(), sim.equivalence())

        val other = table(listOf(barge, galley, forge, pup, regent))
        record(other) {
            activate(other, barge, answers(other, pup))
            activate(other, forge, answers(other, barge))
        }
        assertEquals(listOf("Activate", "ChooseObjects", "Activate", "ChooseObjects"), done(other))
        val alices = other.device(other.alice)
        assertTrue(alices.macro(MacroCommand.SetQualifier(0, listOf(0), listOf(Qualifier.AnyFits))), "${draft(other).first().picks}")
        assertTrue(!alices.macro(MacroCommand.Repeat(10)))
        assertEquals("step 2, the game asks for a choice for $galley at this point, which it didn't in the recorded round", refused(other))
        assertEquals(3, loyalty(other), "none taken")

        // Crewed by the Cub though the counter could have paid: with the Cub tapped only the counter still could
        val third = table(listOf(galley, pup, regent))
        record(third) {
            activate(third, galley) { m -> (m.engine.pending?.decision as? Decision.ChooseOption)?.let { d -> Input.Answer(d.id, Answer.Option(d.options.single { "creatures" in it })) }
                ?: answers(third, pup)(m) }
        }
        assertEquals(listOf("Activate", "ChooseOption", "ChooseObjects"), done(third))
        assertTrue(!third.device(third.alice).macro(MacroCommand.Repeat(10)))
        assertEquals("step 2, “${draft(third)[1].text}” isn't possible", refused(third))
        assertEquals(3, loyalty(third), "none taken")
    }

    // STK-280, HIS-280, CR 104.3b (owner, 2026-12-24): the round that wins her the game is made, up to the win; one she would lose by, or that ends in a draw, isn't
    @Test
    fun theRoundThatEndsTheGame() {
        for ((source, said) in listOf(brand to "the game is over", vow to "after step 1, you would lose the game", plague to "after step 1, the game would end in a draw")) {
            val sim = table(listOf(source))
            val alices = sim.device(sim.alice)
            record(sim) { activate(sim, source) { null } }
            assertEquals(16, minOf(life(sim, sim.alice), life(sim, sim.bob)))
            assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
            sim.settle()
            // His device is told of the repeat at its first point and waits for him there
            catchUp(sim, sim.bob); sim.settle()
            val wins = source == brand
            val rounds = if (wins) 4 else 3
            assertEquals("Stopped after $rounds of 10: $said", ended(sim))
            val end = assertNotNull(sim.server.line().last { it.macro != null }.macro)
            assertEquals("Stopped after $rounds of 10: ${said.replace("you would", "Alice would")}", Macros.ended(end, sim.bob) { _ -> "Alice" })
            assertEquals(wins, Engine.result(sim.server.state().engine) != null)
            assertEquals(if (wins) 0 else 4, minOf(life(sim, sim.alice), life(sim, sim.bob)))
            assertNull(alices.macroShown()?.run?.rest, "no rounds offered: nobody responded")
        }
    }
}
