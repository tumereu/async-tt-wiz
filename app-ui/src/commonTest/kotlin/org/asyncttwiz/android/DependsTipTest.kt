package org.asyncttwiz.android

import org.asyncttwiz.automatum.AssumedChoice
import kotlin.test.Test
import kotlin.test.assertEquals

/** CMB-102 (problem report EZZ6PF): the "Depends on a choice" chip's hold tip names each choice the damage preview assumed. */
class DependsTipTest {
    private val names = mapOf("a" to "Alice", "b" to "Bob")

    // CMB-102: whose choice it is ("your" for the viewer), its source and kind, its question and the answer taken, players by name
    @Test fun theTipNamesTheChoiceAndTheAnswer() {
        val target = AssumedChoice("Targets", "b", "Ember Raider", "trigger", "targets", "Ember Cub")
        assertEquals("Assumes Bob's Ember Raider trigger: targets → Ember Cub", dependsTip(listOf(target), "a", names))
        assertEquals("Assumes your Ember Raider trigger: targets → Ember Cub", dependsTip(listOf(target), "b", names))
        val may = AssumedChoice("May", "a", "Siege of Emberfall", "trigger", "Cast it transformed?", "Yes")
        val player = AssumedChoice("Targets", "a", "Storm Spark", "spell", "targets", "b")
        assertEquals("Assumes Alice's Siege of Emberfall trigger: Cast it transformed? → Yes\nAssumes Alice's Storm Spark spell: targets → you",
            dependsTip(listOf(may, player), "b", names))
        assertEquals("Assumes Alice's choice: which replacement applies → the suggested answer",
            dependsTip(listOf(AssumedChoice("ChooseReplacement", "a", null, null, "which replacement applies", "the suggested answer")), "b", names))
    }
}
