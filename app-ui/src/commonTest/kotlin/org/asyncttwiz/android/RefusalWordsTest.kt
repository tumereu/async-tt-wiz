package org.asyncttwiz.android

import org.asyncttwiz.protocol.Fault
import org.asyncttwiz.protocol.Faults
import org.asyncttwiz.protocol.game.GameDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** TBL-212, TBL-213, HIS-235, HIS-236 (owner 2026-11-19): what a shake's bubble and an undo's reshuffle line say. */
class RefusalWordsTest {
    private fun reported(block: () -> Unit): List<Fault> {
        val faults = mutableListOf<Fault>()
        val sink = Faults.sink
        Faults.sink = { faults += it }
        try { block() } finally { Faults.sink = sink }
        return faults
    }

    // TBL-212: a known reason is said as it is, reporting nothing
    @Test fun aKnownReasonIsSaid() {
        assertEquals(emptyList(), reported { assertEquals(NOT_A_TARGET, refusalReason(NOT_A_TARGET, "table item")) })
    }

    // TBL-213: a shake without a reason says the stand-in and is reported with where it came from
    @Test fun aShakeWithoutAReasonIsReported() {
        val faults = reported { assertEquals(REFUSAL_STAND_IN, refusalReason(null, "table item")) }
        assertEquals(listOf("Refusal: shake without a reason"), faults.map { it.key })
        assertEquals("table item", faults.single().details["where"])
        assertEquals(1, reported { refusalReason(" ", "control") }.size, "a blank reason is none")
    }

    // CMB-047 (owner, 2026-12-01): an ability greyed while attackers or blockers are declared says which declaration is under way;
    // with no declaration and nobody holding priority it says so
    @Test fun aDeclarationIsSaid() {
        val ability = org.asyncttwiz.automatum.CardPlay.Kind.Ability
        fun said(declaring: org.asyncttwiz.automatum.CardPlay.Declaring?) =
            engineRefusal(org.asyncttwiz.automatum.CardPlay.Refusal.Priority(null, declaring), ability, "Grovewatch Druid", emptyMap())
        assertEquals(emptyList(), reported {
            assertEquals("Not while attackers are being declared.", said(org.asyncttwiz.automatum.CardPlay.Declaring.Attackers))
            assertEquals("Not while blockers are being declared.", said(org.asyncttwiz.automatum.CardPlay.Declaring.Blockers))
            assertEquals("Nobody holds priority now.", said(null))
        })
        assertEquals("Bob holds priority now.", engineRefusal(org.asyncttwiz.automatum.CardPlay.Refusal.Priority("b"), ability,
            "Grovewatch Druid", mapOf("b" to "Bob")))
    }

    // TBL-123, LOB-090 (prod faults 2VLVQG, 8M35M6, T3CN7C and more, 2026-11-26): an ability's specific reasons are said in the
    // menu and on a chip, reporting nothing; only the catch-all is reported
    @Test fun anAbilitysSpecificReasonsAreSaidWithoutAReport() {
        val ability = org.asyncttwiz.automatum.CardPlay.Kind.Ability
        fun said(refusal: org.asyncttwiz.automatum.CardPlay.Refusal) =
            engineRefusal(refusal, ability, "Grovewatch Druid", emptyMap()).also {
                assertEquals(it, chipRefusal(refusal, ability, "Grovewatch Druid", emptyMap()))
            }
        assertEquals(emptyList(), reported {
            assertEquals("Grovewatch Druid is tapped.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Tapped))
            assertEquals("Grovewatch Druid is untapped.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Untapped))
            assertEquals("Grovewatch Druid came under your control this turn (summoning sickness).",
                said(org.asyncttwiz.automatum.CardPlay.Refusal.SummoningSick))
            assertEquals("Not enough mana.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Mana))
            assertEquals("Nothing it can target now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NoTarget))
            assertEquals("Grovewatch Druid is face up already.", said(org.asyncttwiz.automatum.CardPlay.Refusal.FaceUp))
            assertEquals("Its condition isn't met now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Condition))
        })
        // TBL-123 (prod faults BQHYNK, YNLNTX, 2026-11-29): the engine's other specific reasons, each said, none reported
        assertEquals(emptyList(), reported {
            assertEquals("Not enough loyalty.", said(org.asyncttwiz.automatum.CardPlay.Refusal.LoyaltyCounters))
            assertEquals("Only when Grovewatch Druid could be cast.", said(org.asyncttwiz.automatum.CardPlay.Refusal.AsCast))
            assertEquals("It doesn't work from the graveyard.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NotHere("the graveyard")))
            assertEquals("It doesn't work from where Grovewatch Druid is.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NotHere(null)))
            assertEquals("You can't activate it.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NotTheirs))
            assertEquals("An effect stops it now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Stopped))
            assertEquals("Grovewatch Druid isn't on the battlefield.", said(org.asyncttwiz.automatum.CardPlay.Refusal.OffBattlefield))
            assertEquals("Grovewatch Druid can't be sacrificed.", said(org.asyncttwiz.automatum.CardPlay.Refusal.CantSacrifice))
            assertEquals("You can't pay that life.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Life))
            assertEquals("Its cost can't be paid now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Cost))
            assertEquals("Not enough to discard.", said(org.asyncttwiz.automatum.CardPlay.Refusal.CostObjects("discard")))
            assertEquals("No mode can be chosen now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NoMode))
            assertEquals("Grovewatch Druid can't be turned face up.", said(org.asyncttwiz.automatum.CardPlay.Refusal.CantTurnFaceUp))
        })
        val faults = reported { engineRefusal(org.asyncttwiz.automatum.CardPlay.Refusal.Other("x"), ability, "Grovewatch Druid", emptyMap(), "c1", "{T}: Add {G}.") }
        assertEquals(listOf("Refusal: catch-all reason for Grovewatch Druid: {T}: Add {G}."), faults.map { it.key })
    }

    // TBL-252 (owner, 2026-12-24): a spell says a certain reason in an ability's words, a land its own; not certain, only that it can't be cast or
    // played; none of it is reported
    @Test fun aSpellsAndALandsReasonsAreSaidWithoutAReport() {
        fun said(refusal: org.asyncttwiz.automatum.CardPlay.Refusal, kind: org.asyncttwiz.automatum.CardPlay.Kind = org.asyncttwiz.automatum.CardPlay.Kind.Cast) =
            engineRefusal(refusal, kind, "Storm Spark", emptyMap())
        assertEquals(emptyList(), reported {
            assertEquals("Not enough mana.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Mana))
            assertEquals("Nothing it can target now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.NoTarget))
            assertEquals("Not enough to sacrifice.", said(org.asyncttwiz.automatum.CardPlay.Refusal.CostObjects("sacrifice")))
            assertEquals("Storm Spark can't be cast now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Other("no way")))
            val land = org.asyncttwiz.automatum.CardPlay.Kind.Play
            assertEquals("You've already played a land this turn.", said(org.asyncttwiz.automatum.CardPlay.Refusal.LandPlayed, land))
            // CR 116.2a (owner, 2026-12-31): the land is what the effect stops
            assertEquals("It can't enter the battlefield.", said(org.asyncttwiz.automatum.CardPlay.Refusal.CantEnter, land))
            assertEquals("Storm Spark can't be played now.", said(org.asyncttwiz.automatum.CardPlay.Refusal.Other("no way"), land))
        })
    }

    // TBL-123 (owner, 2026-11-29: a once-per-game special action refused said "Already used as often as allowed this turn."):
    // each limit on uses says its own period
    @Test fun aUsedUpAbilitySaysItsLimitsPeriod() {
        val special = org.asyncttwiz.automatum.CardPlay.Kind.Special
        fun said(per: org.asyncttwiz.automatum.CardPlay.UsePeriod) =
            engineRefusal(org.asyncttwiz.automatum.CardPlay.Refusal.Used(per), special, "Ember Companion", emptyMap())
        assertEquals("Already used as often as allowed this turn.", said(org.asyncttwiz.automatum.CardPlay.UsePeriod.Turn))
        assertEquals("Already used this game.", said(org.asyncttwiz.automatum.CardPlay.UsePeriod.Game))
        assertEquals("Already used: it can be used only once.", said(org.asyncttwiz.automatum.CardPlay.UsePeriod.Ever))
    }

    // TBL-212, HIS-089: an Undo that can't do anything says why in plain words; an unknown reason is reported (TBL-213)
    @Test fun anUndoThatCantSaysWhy() {
        assertEquals("Nothing to undo yet.", undoRefusal("nothing"))
        assertEquals("An undo request is open: wait for the answer.", undoRefusal(GameDevice.REWIND_REQUESTED))
        assertEquals("Your last move is still on its way: try again in a moment.", undoRefusal("sending"))
        val faults = reported { assertEquals(REFUSAL_STAND_IN, undoRefusal("failed")) }
        assertEquals("undo: failed", faults.single().details["where"])
    }

    // SYS-139, TBL-213: a refusal of your own action the game took as allowed says the catch-all and is reported with the reason
    @Test fun aRefusalOfYourOwnActionWithoutWordsIsReported() {
        assertEquals(emptyList(), reported {
            assertEquals("An undo request is open: wait for the answer.", refusedShakeText(GameDevice.REWIND_REQUESTED)) })
        val faults = reported { assertEquals(REFUSED_NOW, refusedShakeText("illegal")) }
        assertEquals("illegal", faults.single().details["reason"])
    }

    // SYS-139, TBL-213, HIS-210 (owner problem report FRY44N): a refused step of a choice the table runs (Block at a stop while an
    // undo request was open) says why in plain words, never the bare "Automatum doesn't allow that choice"; a reason without
    // words is the reported catch-all
    @Test fun aRefusedChoiceStepSaysWhy() {
        assertEquals(emptyList(), reported {
            assertEquals("An undo request is open: wait for the answer.", flowRefusalText(GameDevice.REWIND_REQUESTED))
            assertEquals(NOT_TAKEN, flowRefusalText("stale"))
        })
        val faults = reported { assertEquals(REFUSED_NOW, flowRefusalText("illegal")) }
        assertEquals("illegal", faults.single().details["reason"])
    }

    // TBL-212: a newer bubble replaces the one shown; an old one's time running out leaves the newer
    @Test fun theNewestBubbleShows() {
        val bubbles = RefusalBubbles()
        bubbles.show("First", null)
        val first = bubbles.bubble!!.serial
        bubbles.show("Second", null)
        bubbles.expire(first)
        assertEquals("Second", bubbles.bubble?.text)
        bubbles.expire(bubbles.bubble!!.serial)
        assertNull(bubbles.bubble)
    }

    // TBL-212, TBL-118 (independent review, 2026-12-24): the engine's reason, worked out a moment after the refusal, takes the place of the
    // bubble's words; one whose bubble is gone, or gave way to a newer one, shows nowhere
    @Test fun aReasonThatComesLaterTakesTheBubblesWordsPlace() {
        val bubbles = RefusalBubbles()
        bubbles.show("Not now.", null)
        val shown = bubbles.bubble!!.serial
        bubbles.reword("Not now.", "It is tapped.")
        assertEquals("It is tapped.", bubbles.bubble?.text)
        assertEquals(shown, bubbles.bubble?.serial, "the same bubble")
        bubbles.show("Newer", null)
        bubbles.reword("Not now.", "It is tapped.")
        assertEquals("Newer", bubbles.bubble?.text)
        bubbles.expire(bubbles.bubble!!.serial)
        bubbles.reword("Newer", "Too late.")
        assertNull(bubbles.bubble)
    }

    // HIS-235: the dialogs' line names whose library the undo reshuffles; none touched, no line
    @Test fun theReshuffleWarningNamesTheLibraries() {
        val names = mapOf("a" to "Alice", "b" to "Bob")
        assertNull(EngineEventText.reshuffleWarning(emptySet(), "a", names))
        assertEquals("Undoing this reshuffles your library: the next cards drawn may change.",
            EngineEventText.reshuffleWarning(setOf("a"), "a", names))
        assertEquals("Undoing this reshuffles Bob's library: the next cards drawn may change.",
            EngineEventText.reshuffleWarning(setOf("b"), "a", names))
        assertEquals("Undoing this reshuffles both libraries: the next cards drawn may change.",
            EngineEventText.reshuffleWarning(setOf("a", "b"), "b", names))
    }

    // HIS-236, HIS-168: after a free undo that touched library cards the undo's logged words have a second line; after an
    // approved request (its dialogs said it) and after one that touched none, only the undo's words. Only logged (owner,
    // 2026-11-22 the other player's forms "Alice undid …", 2026-11-23 your own): no table shows a text for an undo
    @Test fun aFreeUndoNoteSaysTheLibrariesReshuffled() {
        val names = mapOf("a" to "Alice", "b" to "Bob")
        assertEquals("Undid\nYour library reshuffled: the next draws may change.",
            EngineEventText.undoNote(org.asyncttwiz.android.EngineGame.Undone("a", null, null, libraries = setOf("a")), "a", names))
        assertEquals("Alice undid\nAlice's library reshuffled: the next draws may change.",
            EngineEventText.undoNote(org.asyncttwiz.android.EngineGame.Undone("a", null, null, libraries = setOf("a")), "b", names))
        assertEquals("Undid", EngineEventText.undoNote(
            org.asyncttwiz.android.EngineGame.Undone("a", null, null, libraries = setOf("a", "b"), requested = true), "a", names))
        assertEquals("Alice undid", EngineEventText.undoNote(org.asyncttwiz.android.EngineGame.Undone("a", null, null), "b", names))
    }
}
