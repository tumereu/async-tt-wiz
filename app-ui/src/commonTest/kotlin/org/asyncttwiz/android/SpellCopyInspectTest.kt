package org.asyncttwiz.android

import arcanum.api.Color
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.Bindings
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import org.asyncttwiz.protocol.CombatStackRules
import org.asyncttwiz.protocol.game.EnginePreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Inspect of a copy of a spell on the Stack, which has no card of its own (CR 707.10). */
class SpellCopyInspectTest {
    private val scene = EngineScene()

    /** Alice casts [card] with the first answer offered to each question, paying as suggested. */
    private fun cast(card: ObjectId) {
        scene.cast(EngineScene.ALICE, card)
        while (true) answerFirst(scene.state.pending?.decision ?: return)
    }

    private fun answerFirst(d: Decision) = scene.answer(if (d is Decision.ManaPayment) Answer.ManaPayment(d.suggestion)
        else Engine.options(scene.state, d.player, EnginePreferences.of(scene.state)).filterIsInstance<Input.Answer>().first { it.decision == d.id }.answer)

    // TBL-254: the colour an effect adds to every card is named on the copy, to both players
    @Test fun theColourAddedToEveryCardIsNamedOnTheCopy() {
        scene.put(EngineScene.BOB, Zone.Battlefield, EngineScene.Card("Straw Tinter", "{2}", "Artifact Creature — Scarecrow",
            "As this creature enters, choose a color.\nAll cards that aren't on the battlefield, spells, and permanents are the chosen color in " +
                "addition to their other colors.", "1", "3")) { it.copy(linked = Bindings.EMPTY.with("color", NamedValue.Colors(listOf(Color.Blue)))) }
        val mountain = EngineScene.Card("Mountain", null, "Basic Land — Mountain")
        scene.put(EngineScene.ALICE, Zone.Battlefield, mountain, mountain)
        val (tide, echo) = scene.put(EngineScene.ALICE, Zone.Hand, EngineScene.Card("Ember Tide", "{R}", "Instant", "You gain 2 life."),
            EngineScene.Card("Ember Echo", "{R}", "Instant", "Copy target instant or sorcery spell."))
        cast(tide)
        cast(echo)
        while (scene.state.stack.none { it is ObjectId.StackItem }) scene.state.pending?.decision?.let(::answerFirst) ?: scene.pass()
        for (viewer in listOf(EngineScene.ALICE, EngineScene.BOB)) {
            val table = scene.board(viewer)
            val entry = table.board.stackEffects.single { it.isCopy }.id
            val card = assertNotNull(CombatStackRules.inspection(table.board, entry))
            val inspection = ManualInspection(table.gameId, table.playId, entry, listOf(card.faceId), stackEntryId = entry)
            val lines = gameInspectGroups(table, viewer, inspection, card, EngineScene.NAMES).single().changes.map { it.text }
            assertEquals(1, lines.count { it == "Red, also blue: Straw Tinter" }, "$viewer reads $lines")
        }
    }
}
