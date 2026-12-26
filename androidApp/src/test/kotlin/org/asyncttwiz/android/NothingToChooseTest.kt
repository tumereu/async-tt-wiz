package org.asyncttwiz.android

import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.After
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A question nothing can be chosen for ("up to 0 targets", as with X = 0) is never shown (owner, 2026-12-24). */
class NothingToChooseTest {
    @After fun forget() = AutomatumBoards.reset()

    // STK-241 (CR 601.2c, d): X damage divided among any number of targets, X set to 0: no target can be chosen, so the table asks for none and the spell is cast
    @Test fun aSpellForZeroIsCastWithoutAskingForTargets() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SCATTER, "Mountain"))))
        kit.opening()
        val cast = CastController(kit.f.a, { kit.alice.play() }, { }, engineSend = kit.routes::send, port = LocalCastPort(kit.f.a) { work, done -> done(work()) })
        assertTrue(cast.start(kit.atw(kit.hand(Choices.SCATTER).first())))
        assertIs<Decision.Announce>(assertNotNull(cast.flow, "the panel").pending, "X is asked")
        assertTrue(cast.answer(Answer.Number(0)), "Cast answers X")
        assertFalse(cast.targeting, "asked for targets: ${cast.flow?.pending}")
        assertFalse(cast.open, "nothing else to answer: ${cast.flow?.pending}")
    }
}
