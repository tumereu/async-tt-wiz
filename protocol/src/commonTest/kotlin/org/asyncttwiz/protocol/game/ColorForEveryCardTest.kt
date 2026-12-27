package org.asyncttwiz.protocol.game

import arcanum.api.Color
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** TBL-254, CR 105.3, 614.12: Bob's Tinter adds a color of his choice to every card in the game; what Undo does to that choice. */
class ColorForEveryCardTest {
    private val tinter = Cards.invent("Ember Tinter", "{0}", "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\n" +
        "All cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1/3")

    private fun name(model: GameModel, id: ObjectId) = model.engine.obj(id)!!.definition.faces.first().name

    /** Bob at his Tinter's question, both devices live; the game as it was before he cast it. */
    private fun atTheColor(): Pair<DeviceSim, GameModel> {
        val sim = (1L..50L).firstNotNullOf { seed ->
            DeviceSim(EngineGames(seed, List(40) { "Forest" } to List(10) { tinter } + List(30) { "Island" })).also { it.start(it.bob) }
                .takeIf { s -> s.server.state().let { m -> m.engine.player(s.bob).hand.any { name(m, it) == tinter } } }
        }
        sim.keepWhileAway(sim.bob)
        sim.device(sim.alice).play()
        sim.settle()
        val before = sim.device(sim.bob).model.copy()
        sim.casts()
        return sim to before
    }

    private fun DeviceSim.casts() {
        val bobs = device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(bob, bobs.model.engine.player(bob).hand.first { name(bobs.model, it) == tinter })))
        settle()
        assertIs<Decision.ChooseColor>(bobs.model.engine.pending?.decision)
    }

    private fun DeviceSim.chooses(color: Color) {
        val bobs = device(bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(bobs.model.engine.pending!!.decision.id, Answer.ColorChoice(color))))
        settle()
    }

    /** Bob's Undo, Alice agreeing if it needs her. */
    private fun DeviceSim.undoes() {
        val bobs = device(bob)
        when (val undo = bobs.undo()) {
            is GameDevice.Undo.Free -> {}
            is GameDevice.Undo.Request -> { bobs.requestUndo(undo.target); settle(); device(alice).answerRequest(true) }
            else -> error("$undo")
        }
        settle()
    }

    /** The colors of every object in the game, as the engine computes them. */
    private fun colors(model: GameModel): Map<ObjectId, List<Color>?> {
        val view = arcanum.engine.Engine.view(model.engine)
        return model.engine.objects.keys.associateWith { view[it]?.characteristics?.colors }
    }

    // TBL-254, HIS-084, HIS-086: Undo takes the choice back with the color it gave every card and asks again, a second one the cast too; on both
    // devices. Another color can be chosen then, and only that one is added
    @Test
    fun undoTakesTheColorBackFromEveryCard() {
        val (sim, before) = atTheColor()
        val asked = sim.device(sim.bob).model.copy()
        sim.chooses(Color.Red)
        for (p in listOf(sim.alice, sim.bob)) assertEquals(setOf(listOf(Color.Red)), colors(sim.device(p).model).values.toSet(), p.value)
        for (was in listOf(asked, before)) {
            sim.undoes()
            for (p in listOf(sim.alice, sim.bob)) {
                val now = sim.device(p).model
                assertEquals(was.engine.pending?.decision, now.engine.pending?.decision, p.value)
                assertEquals(was.engine.player(sim.bob), now.engine.player(sim.bob), p.value)
                assertEquals(was.engine.battlefield.toList(), now.engine.battlefield.toList(), p.value)
                assertEquals(setOf(emptyList<Color>()), colors(now).values.toSet(), p.value)
            }
        }
        sim.casts()
        sim.chooses(Color.Red)
        sim.undoes()
        sim.chooses(Color.Blue)
        for (p in listOf(sim.alice, sim.bob)) assertEquals(setOf(listOf(Color.Blue)), colors(sim.device(p).model).values.toSet(), p.value)
        assertEquals(emptyList(), sim.leaks)
    }
}
