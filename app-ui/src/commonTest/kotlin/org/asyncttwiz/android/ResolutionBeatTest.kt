package org.asyncttwiz.android

import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.StackEffect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Playtest Q (owner, 2026-11-29: "with multiple triggers on the stack, i suspect some anims play too fast. ex life gain, counters,
 * deaths. these usually feel like they just 'fly by'"): resolutions you can follow one by one: a beat after each resolution that
 * changed something you can see, a death's marker before a card flies to the graveyard, a higher repeat floor.
 */
class ResolutionBeatTest {
    private val base = TableFixture.play(board = 2, library = 2)
    private val entry = "entry:stack:trigger:1"
    /** [base] with a trigger on the Stack. */
    private val withEntry = base.copy(board = base.board.copy(
        containers = base.board.containers.map { if (it.zone == PlayZone.STACK) it.copy(cards = listOf(entry)) else it },
        stackEffects = listOf(StackEffect(entry, "a/BATTLEFIELD/0", controller = "a"))))
    private val before = tableBoard(withEntry)

    // TBL-150: an entry leaving the Stack with nothing else changed is no change you can see; life, a card moving or tapping is
    private fun resolved(change: (org.asyncttwiz.protocol.BoardState) -> org.asyncttwiz.protocol.BoardState) =
        tableBoard(base.copy(board = change(base.board)))

    // TBL-150: which resolutions get the beat after them
    @Test fun onlyAResolutionThatChangedSomethingYouCanSeeGetsTheBeat() {
        assertFalse(resolutionVisible(before, resolved { it }), "only the Stack changed")
        assertTrue(resolutionVisible(before, resolved { b -> b.copy(players = b.players.map { if (it.accountId == "a") it.copy(life = "21") else it }) }),
            "a life gain")
        assertTrue(resolutionVisible(before, resolved { b -> b.copy(cards = b.cards.map { if (it.id == "b/BATTLEFIELD/1") it.copy(tapped = true) else it }) }),
            "a creature tapped")
        assertTrue(resolutionVisible(before, resolved { b -> b.copy(cards = b.cards.map {
            if (it.id == "b/BATTLEFIELD/1") it.copy(containerId = TableFixture.container("b", PlayZone.GRAVEYARD)) else it }) }), "a creature died")
        assertTrue(resolutionVisible(before, resolved { b -> b.copy(cards = b.cards.map { if (it.id == "a/LIBRARY/0") it.copy(containerId = TableFixture.container("a", PlayZone.HAND)) else it }) }),
            "a card drawn")
    }

    // TBL-150, TBL-038 (owner, 2026-11-29): the beat is about 0.35 s at Card move speed 1×, scaled by it; a repeat's is shorter, down
    // to 0.3 s (never longer than the first)
    @Test fun theBeatIsAboutAThirdOfASecondScaledByCardMoveSpeed() {
        assertEquals(350L, StackSchedule.beatMillis(1f))
        assertEquals(175L, StackSchedule.beatMillis(2f))
        assertEquals(1_400L, StackSchedule.beatMillis(.25f))
        assertEquals(listOf(350L, 300L, 300L), (0..2).map { StackSchedule.beatMillis(1f, it) })
        assertEquals(listOf(117L, 100L), (0..1).map { StackSchedule.beatMillis(3f, it) })
    }

    // TBL-150, HIS-023: timeline mode's Auto keeps the beat after an event that resolved something you can see, none after others
    @Test fun timelineAutoKeepsTheBeatAfterAResolution() {
        val gained = tableBoard(base.copy(root = base.root.copy(id = "gained"), board = base.board.copy(
            players = base.board.players.map { if (it.accountId == "a") it.copy(life = "21") else it })))
        assertEquals(350L, reviewBeatMillis(before, gained, 1f))
        assertEquals(0L, reviewBeatMillis(before, tableBoard(base.copy(root = base.root.copy(id = "nothing"))), 1f), "nothing seen changed")
        assertEquals(0L, reviewBeatMillis(tableBoard(base), gained, 1f), "no entry left the Stack")
        assertEquals(0L, reviewBeatMillis(null, gained, 1f), "the first board looked at")
    }

    // TBL-125, TBL-038 (owner, 2026-11-29: "deaths read as deaths"): a card that died shows its marker where it was, shrinking a little in a
    // red wash, for about 0.25 s at 1× before it flies to the graveyard; one that only moves (bounced) flies at once
    @Test fun aCardThatDiedShowsItsMarkerBeforeItFlies() {
        val field = TableBounds(100f, 300f, 28f, 40f)
        val pile = TableBounds(20f, 700f, 28f, 40f)
        val card = TableItem("card/x", field, "Card", "", owner = "b", zone = PlayZone.BATTLEFIELD, kind = TableItemKind.CARD, cardId = "x")
        val graveyard = TableItem("pile/grave", pile, "Graveyard", "", owner = "b", zone = PlayZone.GRAVEYARD, kind = TableItemKind.PILE,
            cardId = "x", cards = listOf("x"))
        val emptyGraveyard = graveyard.copy(cards = emptyList(), cardId = null)
        val moveMillis = cardMoveDurationMillis(kotlin.math.hypot(80f, 400f))
        for (died in listOf(true, false)) {
            val animation = HistorySceneAnimation(TableScene(listOf(card, emptyGraveyard), emptyList()))
            assertTrue(animation.retarget(TableScene(listOf(graveyard), emptyList()), 1f, dying = if (died) setOf("x") else emptySet()))
            val total = animation.durationMillis
            assertEquals(if (died) DEATH_MARK_MILLIS + maxOf(moveMillis, CARD_FADE_DURATION_MILLIS) else maxOf(moveMillis, CARD_FADE_DURATION_MILLIS), total)
            fun at(ms: Int) = animation.frame(ms.toFloat() / total).single { it.item.id == "card/x" }
            if (died) {
                val marked = at(DEATH_MARK_MILLIS / 2)
                assertEquals(field.center.x, marked.bounds.center.x, .01f, "still where it was")
                assertEquals(field.center.y, marked.bounds.center.y, .01f)
                assertTrue(marked.bounds.width < field.width, "a little smaller")
                assertTrue(marked.item.dying in .1f..1f, "its red wash showing")
                assertEquals(1f, marked.alpha)
                val flying = at(DEATH_MARK_MILLIS + moveMillis / 2)
                assertTrue(flying.bounds.center.y > field.center.y + 10f, "then it flies")
                assertEquals(1f, flying.item.dying, "marked on its way")
            } else {
                assertTrue(at(DEATH_MARK_MILLIS / 2).bounds.center.y > field.center.y, "no marker: it flies at once")
                assertEquals(0f, at(DEATH_MARK_MILLIS / 2).item.dying)
            }
        }
    }
}
