package arcanum.engine.casting

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Each "target player" phrase is its own target (CR 601.2c: the same player may be chosen once for each "target"), and "another target
 * player" must be a different player from the first (CR 115.3).
 */
class TargetPlayersTest {
    private val twofold = Cards.invent("Ember Twofold", "{1}", "Sorcery", "Target player draws a card. Target player mills two cards.")
    private val relay = Cards.invent("Twofold Relay", "{1}", "Artifact",
        "{T}: Target player draws a card. Another target player creates a 4/4 colorless Robot artifact creature token with \"This token can't block.\"")

    // CR 601.2c: Alice draws, Bob mills
    @Test
    fun eachTargetPlayerIsChosenOnItsOwn() = scenario {
        alice.battlefield("Mountain")
        alice.hand(twofold)
        alice.library("Island")
        bob.library("Forest", "Forest", "Forest")
        alice.casts(twofold, targets = listOf("alice", "bob"))
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Island")
            bob.graveyard.size shouldBe 2
            bob.hand.size shouldBe 0
        }
    }

    // CR 601.2c: the same player for both: Bob draws and mills
    @Test
    fun theSamePlayerMayBeChosenForBoth() = scenario {
        alice.battlefield("Mountain")
        alice.hand(twofold)
        bob.library("Forest", "Forest", "Forest")
        alice.casts(twofold, targets = listOf("bob", "bob"))
        allPass()
        expect {
            bob.hand.size shouldBe 1
            bob.graveyard.size shouldBe 2
        }
    }

    // CR 115.3: "another target player": Alice draws, Bob gets the Robot; Alice can't be chosen again (with two players, Bob is then the
    // only choice and is chosen by itself)
    @Test
    fun anotherTargetPlayerIsADifferentPlayer() = scenario {
        alice.battlefield(relay)
        alice.library("Island")
        alice.activates(relay)
        answer(Answer.Targets(listOf(target("alice"))))
        val second = pending as? Decision.Targets
        if (second != null) {
            assertEquals(listOf<TargetRef>(target("bob")), second.options)
            assertFailsWith<IllegalArgumentException> { answer(Answer.Targets(listOf(target("alice")))) }
            answer(Answer.Targets(listOf(target("bob"))))
        }
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Island")
            bob.battlefield.names shouldBe listOf("Robot Token")
            alice.battlefield.names shouldBe listOf("Twofold Relay")
        }
    }

    // CR 115.3: with three players, the second may be either other player
    @Test
    fun anotherTargetPlayerAmongThree() = scenario(players = 3) {
        alice.battlefield(relay)
        bob.library("Island")
        alice.activates(relay)
        answer(Answer.Targets(listOf(target("bob"))))
        assertEquals(setOf<TargetRef>(target("alice"), target("carol")), decision<Decision.Targets>().options.toSet())
        assertFailsWith<IllegalArgumentException> { answer(Answer.Targets(listOf(target("bob")))) }
        answer(Answer.Targets(listOf(target("carol"))))
        allPass()
        expect {
            bob.hand.names shouldBe listOf("Island")
            carol.battlefield.names shouldBe listOf("Robot Token")
        }
    }
}
