package org.asyncttwiz.android

import arcanum.engine.decision.Decision
import arcanum.engine.state.PlayerId
import org.asyncttwiz.android.EngineGameFixture.Choices
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TBL-118, TBL-212, STK-047, STK-030 (independent review, 2026-12-24): a target tapped while the last answer is still worked out (off the
 * main thread in the app) shook saying "Not a legal target." although it was one. Here that work is held until the test lets it through.
 */
class TargetTapWhileWorkingTest {
    /** The engine work asked for while [held], waiting to be let through in order. */
    private val waiting = ArrayDeque<() -> Unit>()
    private var held = false
    private val work = object : AutomatumWork {
        override fun <T> run(work: () -> T, done: (T) -> Unit) { if (held) waiting.addLast { done(work()) } else done(work()) }
    }

    // Alice's Spark Seer entered: its trigger asks for any target. She taps Bob, and herself while that is worked out: her life square
    // shakes saying so, nothing more is picked, and the trigger targets Bob
    @Test fun aLegalTargetTappedMeanwhileIsntCalledIllegal() {
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(Choices.SEER))))
        kit.opening()
        assertTrue(kit.toolkit.cast.start(kit.atw(kit.hand(Choices.SEER).first())), "the Seer is cast: ${kit.toolkit.error}")
        kit.playOn("the Seer's trigger asking for its target") { kit.state().pending?.decision is Decision.Targets }
        val table = TableToolkitController(kit.f.a, { kit.alice.play() }, { kit.routes.canAct() }, { action, _ -> kit.routes.local(listOf(action)) },
            automatumWork = work, playBatch = { actions, id -> kit.routes.local(actions, id) }, engine = kit.routes)
        table.flows.load(kit.alice.play())
        assertTrue(table.flows.targeting, "the target is picked on the table")
        fun life(account: String) = kit.scene().items.single { it.kind == TableItemKind.LIFE && it.owner == account }
        held = true
        kit.tap(life(kit.f.b), by = table)
        assertTrue(table.flows.busy, "Bob is picked; the answer is worked out")
        assertNull(table.shaking, "nothing shook")
        kit.tap(life(kit.f.a), by = table)
        assertEquals(CAST_WORKING, table.shaking?.reason)
        assertEquals(life(kit.f.a).id, table.shaking?.id)
        assertEquals(emptyList(), table.flows.picked, "nothing is picked meanwhile")
        assertTrue(AppLog.text().lines().any { "is still worked out" in it }, "logged")
        held = false
        while (waiting.isNotEmpty()) waiting.removeFirst()()
        kit.playOn("the trigger resolved") { kit.state().player(PlayerId(kit.f.b)).life == 19 && kit.aliceMain() }
        assertEquals(20, kit.state().player(kit.me).life, "her own tap wasn't taken later either")
    }
}
