package arcanum.engine.change

import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.start
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A loop repeated many times (a host's shortcut, CR 732.2a) can grow a life total, counters or marked damage past what a number
 * holds: they stay at the largest number instead of wrapping around to a negative one (a player at a huge life total never
 * loses for it, CR 104.3b, 704.5a).
 */
@OptIn(arcanum.engine.state.ArcanumTestSetup::class)
class LargeNumbersTest {
    private val alice = PlayerId("alice")
    private val state = GameState.start(listOf(alice, PlayerId("bob")))

    // CR 104.3b, CR 704.5a: a life total gaining past the largest number stays positive
    @Test
    fun lifeGainHoldsAtTheLargestNumber() {
        val change = Changes.life(state, alice, Int.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, change.after)
        state.apply(change)
        assertEquals(Int.MAX_VALUE, Changes.life(state, alice, 1000).after)
        assertEquals(Int.MAX_VALUE - 5, Changes.life(state, alice, -5).after)
    }

    // CR 122.1: counters (rad counters on a player here) added past the largest number stay at it
    @Test
    fun countersHoldAtTheLargestNumber() {
        val kind = arcanum.api.CounterKind.Rad
        val first = Changes.counters(state, arcanum.engine.state.TargetRef.Player(alice), kind, Int.MAX_VALUE)
        state.apply(first)
        assertEquals(Int.MAX_VALUE, Changes.counters(state, arcanum.engine.state.TargetRef.Player(alice), kind, 7).after?.count)
    }
}
