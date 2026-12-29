package org.asyncttwiz.automatum

import arcanum.api.Zone
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Priority, resolution and the choices met on the way on a game's own engine state ([SharedFlow], [StepFlow]). */
class EngineSharedFlowTest {
    private val table = EngineTable()
    private val alice get() = table.alice
    private val bob get() = table.bob

    /** Alice's Glance Ahead cast and paid: the state after the cast alone. */
    private fun cast(): GameState {
        table.put(alice, Zone.Battlefield, "Island")
        table.put(alice, Zone.Library, "Island", "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val (glance) = table.put(alice, Zone.Hand, "Glance Ahead")
        val state = table.state()
        val flow = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(glance).first(), CastFlow.Seeds(table::seed))
        val payment = assertIs<Decision.ManaPayment>(flow.pending)
        return flow.sending(payment.suggestion).cast.working
    }

    // STK-060 (CR 701.44c, d): an explorer that left is offered beside one still there, by what it was: no longer an object, but public as it left
    @Test fun anExplorerThatLeftIsOfferedByWhatItWas() {
        val everyone = arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature)
        val goners = arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype("Goner"))
        val trek = arcanum.engine.cards.Cards.define("Parting Trail", arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition("Parting Trail",
            manaCost = arcanum.api.ManaCost.parse("{0}"), types = listOf(arcanum.api.CardType.Sorcery),
            abilities = listOf(arcanum.api.Ability.Spell(arcanum.api.Instructions(steps = listOf(
                arcanum.api.Step.Bind(arcanum.api.Objects.Each(everyone), "them"),
                arcanum.api.Step.Do(arcanum.api.Effect.Destroy(arcanum.api.Objects.Each(goners))),
                arcanum.api.Step.Do(arcanum.api.Effect.Action(arcanum.api.KeywordAction.Explore(arcanum.api.Objects.Bound("them")))),
            ))))))))
        val goner = arcanum.engine.cards.Cards.invent("Parting Goner", "{0}", "Creature — Goner", "", "1/1")
        val scout = arcanum.engine.cards.Cards.invent("Remaining Scout", "{0}", "Creature — Elf Scout", "", "1/1")
        val (gone) = table.put(alice, Zone.Battlefield, goner)
        table.put(alice, Zone.Battlefield, scout)
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island")
        val left = table.obj(gone)
        val (spell) = table.put(alice, Zone.Hand, trek)
        val state = table.state()
        val cast = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed)).sending(null).cast.working
        val resolved = table.flow(table.flow(cast).pass(alice).working).pass(bob).working
        val flow = table.flow(resolved)
        val choice = assertIs<Decision.ChooseObjects>(flow.decision)
        assertTrue(left in choice.options)
        assertNull(flow.state.obj(left))
        assertTrue(flow.offeredAfterLeaving(left))
        assertEquals("Parting Goner", arcanum.engine.Inspect.lastKnown(flow.state, left)?.characteristics?.name)
        // One still there isn't one that left
        assertTrue(!flow.offeredAfterLeaving(choice.options.first { it != left }))
    }

    // SYS-067 (CR 117.3a, 117.3d): the active player holds priority in their main phase; the step arrow passes it, so the
    // other player may act once the active player has passed
    @Test fun theActivePlayerPassesToTheOther() {
        table.put(alice, Zone.Library, "Island")
        table.put(bob, Zone.Library, "Island")
        val flow = table.flow()
        assertEquals(alice, flow.holder)
        val passed = flow.step(alice)
        assertEquals(listOf<Input>(Input.PassPriority(PlayerId(alice))), passed.inputs)
        assertEquals(PlayerId(bob), passed.working.priority.holder)
    }

    // SYS-067 (CR 117.3c, 117.4): after a cast its caster holds priority; both passing resolves the top of the Stack
    // ("Resolve", STK-027), and the active player gets priority again
    @Test fun bothPassingResolvesAndTheActivePlayerGetsPriority() {
        val cast = cast()
        val flow = table.flow(cast)
        assertEquals(alice, flow.priority, "the caster holds priority with the spell on the Stack")
        val bobsTurn = flow.pass(alice).working
        assertEquals(PlayerId(bob), bobsTurn.priority.holder)
        val resolving = table.flow(bobsTurn).pass(bob).working
        // STK-030: the scry met while resolving is the caster's own choice, which nobody makes for them
        val scry = assertNotNull(table.flow(resolving).decision)
        assertEquals(PlayerId(alice), scry.player)
        val answered = table.flow(resolving).let { it.answer(it.listedAnswers().first()) }.working
        assertNull(answered.pending)
        assertTrue(answered.stack.isEmpty())
        assertEquals(PlayerId(alice), answered.priority.holder, "the active player gets priority after a resolution")
    }
    // STK-030 (owner playtest 2026-11-19, N18; problem report MDLPM7), CR 608.2c: "You may cast that card" asked as the spell
    // resolves concerns the card its earlier step exiled: its resolution has named it, so the choice's "About:" can show it
    @Test fun aMayAskedWhileResolvingKnowsTheCardItsEarlierStepExiled() {
        val unearthing = arcanum.engine.cards.Cards.invent("Unearthing Gaze", "{0}", "Sorcery",
            "Exile cards from the top of your library until you exile a nonland card. You may cast that card without paying its mana cost.")
        val (found) = table.put(alice, Zone.Library, "Glance Ahead")
        table.put(bob, Zone.Library, "Island")
        val (spell) = table.put(alice, Zone.Hand, unearthing)
        val state = table.state()
        val cast = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed)).sending(null).cast.working
        val resolving = table.flow(table.flow(cast).pass(alice).working).pass(bob).working
        val flow = table.flow(resolving)
        assertIs<Decision.May>(flow.decision)
        val item = assertNotNull(flow.top)
        val named = SharedFlow.resolutionObjects(flow.state, item.id)
        assertEquals(listOf(found), named.mapNotNull(flow::atwCard), "the exiled card: $named")
        assertEquals(Zone.Exile, flow.state.obj(named.single())?.zone)
        assertEquals(emptyList(), SharedFlow.resolutionObjects(cast, item.id), "not resolving yet")
    }

    // STK-030, HIS-062 (CR 701.20e): "Look at the top card of your library. If it's a creature card, you may …": while the question about it
    // waits, the card is shown to the player who looked at it, never to the other one (push review 2026-12-24)
    @Test fun aCardLookedAtIsShownToItsLookerWhileTheQuestionAboutItWaits() {
        val glance = arcanum.engine.cards.Cards.invent("Hopeful Sidelong Glance", "{0}", "Sorcery",
            "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand.")
        val (top) = table.put(alice, Zone.Library, arcanum.engine.cards.Cards.invent("Sidelong Scout", "{0}", "Creature — Elf Scout", "", "1/1"), "Island")
        table.put(bob, Zone.Library, "Island")
        val (spell) = table.put(alice, Zone.Hand, glance)
        val state = table.state()
        val cast = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed)).sending(null).cast.working
        val flow = table.flow(table.flow(table.flow(cast).pass(alice).working).pass(bob).working)
        assertIs<Decision.May>(flow.decision)
        val card = table.obj(top)
        assertTrue(card in flow.visible(alice), "to the one who looked")
        assertTrue(card in org.asyncttwiz.automatum.boundary.SharedFlowValue.of(flow, alice, 0).visible, "and in what their panel is drawn from")
        assertTrue(card !in flow.visible(bob), "not to the other player")
        assertTrue(card !in table.flow(cast).visible(alice), "nor to anyone before the look")
    }

    // TRN-171, STK-030 (CR 616.1, 614.10a): Bob's untap step would be skipped by his enchantment and by a skip of his next one only: as his turn
    // begins he is asked which does, each with its card and words; the turn goes on to his upkeep, and the one he put last waits for a later step
    @Test fun thePlayerWhoseStepIsSkippedChoosesWhatSkipsIt() {
        val stupor = arcanum.engine.cards.Cards.invent("Endless Stupor", "{0}", "Enchantment", "Skip your untap step.")
        val nap = arcanum.engine.cards.Cards.invent("Passing Stupor", "{0}", "Instant", "Each opponent skips their next untap step.")
        val (every) = table.put(bob, Zone.Battlefield, stupor)
        table.put(alice, Zone.Library, "Island", "Island")
        table.put(bob, Zone.Library, "Island", "Island")
        val (spell) = table.put(alice, Zone.Hand, nap)
        table.step = arcanum.api.TurnStep.End
        val state = table.state()
        val cast = CastFlow.start(table.source(state), alice, HandPlays.of(state, alice, null).of(spell).first(), CastFlow.Seeds(table::seed)).sending(null).cast.working
        val resolved = table.flow(table.flow(cast).pass(alice).working).pass(bob).working
        assertTrue(resolved.stack.isEmpty())
        val asking = table.flow(table.flow(table.flow(resolved).pass(alice).working).pass(bob).working)
        val question = assertIs<Decision.ChooseReplacement>(asking.decision)
        assertEquals(PlayerId(bob), question.player)
        assertEquals(PlayerId(bob), asking.state.turn.active)
        assertEquals(listOf("Skip your untap step.", "Skip your next untap step"), question.options.map { it.text })
        assertEquals(listOf(every, spell), question.options.map { o -> asking.atwCard(assertNotNull(o.source)) })
        val answered = asking.answerReplacements(question.options).working
        assertNull(answered.pending)
        assertEquals(arcanum.api.TurnStep.Upkeep, answered.turn.step)
        assertEquals(PlayerId(bob), answered.priority.holder)
        assertEquals(1, answered.effects.size, "the skip of his next untap step waits")
    }
}
