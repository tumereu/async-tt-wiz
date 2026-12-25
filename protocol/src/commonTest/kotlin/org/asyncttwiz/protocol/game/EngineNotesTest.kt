package org.asyncttwiz.protocol.game

import kotlin.test.Test
import kotlin.test.assertTrue

/** What the engine decides by itself, for the log ([arcanum.engine.Outcome.notes]). */
internal class EngineNotesTest : MacroTable() {
    // LOB-231: two effects alike aren't asked about (CR 616.1). The device that makes the event says so in its record, which a problem report's bundle carries
    @Test
    fun theRecordSaysWhatTheEngineDecidedByItself() {
        val cards = listOf(scales, scales, ember, pup)
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards) cast(sim, name)
        activate(sim, ember, answers(sim, pup))
        bothPass(sim)
        val said = listOf(sim.alice, sim.bob).flatMap { sim.device(it).repro(sim.server.history.codec).log }.filter { it.startsWith("engine, by itself in ") }
        assertTrue(said.any { "Identical replacement effects" in it && scales in it }, "$said")
    }
}
