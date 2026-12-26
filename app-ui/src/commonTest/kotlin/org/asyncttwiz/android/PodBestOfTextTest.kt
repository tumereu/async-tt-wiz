package org.asyncttwiz.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.asyncttwiz.protocol.AccountIdentity
import org.asyncttwiz.protocol.MatchEnding
import org.asyncttwiz.protocol.MatchPlayer
import org.asyncttwiz.protocol.MatchRecord
import org.asyncttwiz.protocol.PodMatch
import org.asyncttwiz.protocol.PodMatchGame
import org.asyncttwiz.protocol.SuggestedResult

class PodBestOfTextTest {
    private val alex = AccountIdentity("a", "Alex")
    private val bob = AccountIdentity("b", "Bob")
    private val cy = AccountIdentity("c", "Cy")
    private val dee = AccountIdentity("d", "Dee")
    private val names = mapOf("a" to "Alex", "b" to "Bob")

    // LOB-284: the lobby's score, the viewer's side first, and who won once decided
    @Test fun lobbyScore() {
        val open = PodMatch(3, listOf(PodMatchGame("p1", "a"), PodMatchGame("p2", null)))
        assertEquals("Match (best of 3): You 1–0 Bob", PodBestOfText.lobby(open, "a", "b", names))
        assertEquals("Match (best of 3): You 0–1 Alex", PodBestOfText.lobby(open, "b", "a", names))
        val won = PodMatch(3, open.games + PodMatchGame("p3", "b") + PodMatchGame("p4", "b") + PodMatchGame("p5", "a"))
        assertEquals("Match (best of 3): You 1–2 Bob · Bob won the match", PodBestOfText.lobby(won, "a", "b", names),
            "the game after the match was decided doesn't count")
        assertEquals("Match (best of 1): You 0–0 Bob", PodBestOfText.lobby(PodMatch(1), "a", "b", names))
        // The bar's tab (owner, 2026-12-25): the game played now or next, then who won
        assertEquals("Game 3 · Best of 3", PodBestOfText.tab(open, "a", names), "a draw was a game too")
        assertEquals("Best of 3 · Bob won the match", PodBestOfText.tab(won, "a", names))
        assertEquals("Best of 3 · You won the match", PodBestOfText.tab(won, "b", names))
    }

    // TRN-169: only the game that decided the match says so, also before its record is written
    @Test fun resultLine() {
        val match = PodMatch(3, listOf(PodMatchGame("p1", "a"), PodMatchGame("p2", "b")))
        assertNull(PodBestOfText.result(PodMatch(3, listOf(PodMatchGame("p1", "a"))), "p1", "a", "a", names))
        assertEquals("You won the match 2–1", PodBestOfText.result(match, "p3", "a", "a", names))
        assertEquals("Alex won the match 2–1", PodBestOfText.result(match, "p3", "a", "b", names))
        assertEquals("Bob won the match 2–1", PodBestOfText.result(match + ("p3" to "b"), "p3", "b", "a", names), "the record already written")
        assertNull(PodBestOfText.result(match, "p3", null, "a", names), "a draw decides nothing")
        assertNull(PodBestOfText.result(match + ("p3" to "a"), "p4", "b", "a", names), "a game after the match was decided")
        assertEquals("You won the match 1–0", PodBestOfText.result(PodMatch(1), "p1", "a", "a", names))
    }

    // LOB-285: Ready asks only once the match is decided
    @Test fun readyQuestion() {
        val match = PodMatch(3, listOf(PodMatchGame("p1", "b"), PodMatchGame("p2", "a"), PodMatchGame("p3", "b")))
        assertEquals("Bob already won the match 2–1. Play another game anyway? It won't change the result.",
            PodBestOfText.readyQuestion(match, "a", names))
        assertEquals("You already won the match 2–1. Play another game anyway? It won't change the result.",
            PodBestOfText.readyQuestion(match, "b", names))
        assertNull(PodBestOfText.readyQuestion(PodMatch(5, match.games), "a", names))
    }

    // DRF-235, DRF-343: matches won–lost, then the games that count; games after a decided match, draws and Unfinished never
    @Test fun standings() {
        var n = 0
        fun game(id: String, winner: AccountIdentity?, loser: AccountIdentity, ending: MatchEnding = MatchEnding.ByRules): MatchRecord {
            n++
            val first = winner ?: cy
            fun result(p: AccountIdentity) = when {
                ending is MatchEnding.Unfinished -> null
                winner == null -> SuggestedResult.DRAW
                p == winner -> SuggestedResult.WIN
                else -> SuggestedResult.LOSS
            }
            return MatchRecord("r$n", id, "Pod #1", "pod", "Pod", "2026-12-14T10:00:00Z", "2026-12-14T10:${n.toString().padStart(2, '0')}:00Z", 5,
                listOf(MatchPlayer(first, result(first)), MatchPlayer(loser, result(loser))), ending)
        }
        val records = listOf(
            // Alex beats Bob 2–1, then a game after the match: not counted
            game("g1", alex, bob), game("g1", bob, alex), game("g1", alex, bob), game("g1", bob, alex),
            // Cy and Bob: a draw, then Cy 1–0 in an open match, and an Unfinished game
            game("g2", null, bob), game("g2", cy, bob), game("g2", cy, bob, MatchEnding.Unfinished),
        ).reversed()
        val standings = MatchStats.standings(records, listOf(dee, bob, alex, cy), 3)
        assertEquals(listOf("Alex" to "1–0 (2–1)", "Cy" to "0–0 (1–0)", "Dee" to "0–0 (0–0)", "Bob" to "0–1 (1–3)"),
            standings.map { it.account.username to it.text })
        assertEquals("Matches (games)", STANDINGS_HEADER)
        // Best of 1: every first game decides its match
        assertEquals(listOf("Alex" to "1–0 (1–0)", "Cy" to "1–0 (1–0)", "Dee" to "0–0 (0–0)", "Bob" to "0–2 (0–2)"),
            MatchStats.standings(records, listOf(dee, bob, alex, cy), 1).map { it.account.username to it.text })
    }

    private operator fun PodMatch.plus(game: Pair<String, String?>) = copy(games = games + PodMatchGame(game.first, game.second))
}
