package org.asyncttwiz.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.decision.Decision
import org.asyncttwiz.android.TableProbes
import org.asyncttwiz.android.TableToolkitController
import org.asyncttwiz.android.suggestedTriggerOrder
import org.asyncttwiz.android.triggerAbouts
import org.asyncttwiz.protocol.game.PlaySettings
import org.asyncttwiz.protocol.game.ResponseMode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Owner, 2026-12-23: by CR 603.3b one ability's triggers about different objects are ordered ("Whenever a creature attacks, it gets
 * -1/-0" with several attackers), and their rows looked the same. Alice (Normal) attacks with two Ember Dashers past her Wearying Gale:
 * each row of the order shows the Dasher its trigger is about; a tap on that Dasher blinks it on her battlefield, the panel stepping aside
 * and coming back; OK puts them on, and each Dasher gets -1/-0.
 */
class TriggerAboutRowsTest : E2e() {
    private val order = hasText("Order triggers") and isHeading()

    // STK-183, STK-262, STK-185, CR 603.3b: the rows of one ability's triggers each show what that trigger is about; a tap finds it
    @Test fun eachRowShowsTheAttackerItIsAboutAndATapFindsIt() {
        startGame(TestDeck("Gales", listOf(TestCards.mountain to 14, TestCards.gale to 6, TestCards.dasher to 20)),
            aliceSettings = PlaySettings(mode = ResponseMode.Normal),
            deal = { a, _ -> "Wearying Gale" in hand(a) && hand(a).count { it == "Ember Dasher" } >= 2 })
        bothOpen()
        bothKeep(bobAway = false)
        for (name in listOf("Wearying Gale", "Ember Dasher", "Ember Dasher")) {
            val before = alice.field(name).size
            alice.playFromHand(name, this)
            waitUntil("$name on Alice's battlefield", along = listOf(bob)) { alice.field(name).size == before + 1 && alice.inOwnMain() }
        }
        // Her table's toolkit, as her table composes: where a tap's blink is asked
        var toolkit: TableToolkitController? = null
        TableProbes.composedWith = { me, inputs ->
            if (me == alice.me.value) inputs.filterIsInstance<TableToolkitController>().firstOrNull()?.let { toolkit = it }
        }
        try {
            waitUntil("Alice's game settled") { alice.settled(this) }
            alice.tap("To combat")
            waitUntil("Alice declaring attackers", along = listOf(bob)) {
                alice.state.turn.step == TurnStep.DeclareAttackers && alice.stepArrow() == "No attack"
            }
            alice.combatWorkedOut(this)
            alice.stageAttacker("Ember Dasher", this)
            waitUntil("the first Dasher staged") { alice.stepArrow() == "Attack (1)" }
            alice.combatWorkedOut(this)
            alice.stageAttacker("Ember Dasher", this)
            waitUntil("both Dashers staged") { alice.stepArrow() == "Attack (2)" && alice.settled(this) }
            alice.declare("Attack (2)", this)
            waitUntil("Alice asked the order of the Gale's two triggers", along = listOf(bob)) {
                alice.state.pending?.decision is Decision.OrderTriggers && alice.shows(order) && alice.settled(this)
            }
            val decision = alice.state.pending!!.decision as Decision.OrderTriggers
            val abouts = triggerAbouts(decision.triggers)
            assertEquals(alice.field("Ember Dasher").toSet(), abouts.values.map { it.objects.single() }.toSet(), "each trigger about its Dasher")
            val about = alice.nodes(hasContentDescription("Ember Dasher") and hasAnyAncestor(hasContentDescription("(about Ember Dasher)", substring = true)))
            assertEquals(2, about.fetchSemanticsNodes().size, "each row shows its Dasher: ${alice.screen()}")
            // The top row resolves first: the last trigger the engine offers
            val top = abouts.getValue(suggestedTriggerOrder(decision).first()).objects.single()
            about[0].performClick()
            waitUntil("the top row's Dasher blinking on Alice's battlefield") { toolkit?.locate?.blinking?.first == atw(top) }
            waitUntil("the panel back") { toolkit?.locate?.peeking == false && alice.shows(order) }
            alice.text("OK").performClick()
            waitUntil("the Gale's triggers resolved", along = listOf(bob)) {
                alice.state.stack.isEmpty() && alice.state.pending?.decision !is Decision.OrderTriggers &&
                    Engine.view(alice.state).let { view -> alice.field("Ember Dasher").all { view[it]?.characteristics?.power == 0 } }
            }
        } finally {
            TableProbes.composedWith = null
        }
        assertFalse(alice.refusalSeen, "no refusal: ${alice.shownTexts}")
    }
}
