package arcanum.parser.rules

import arcanum.api.Ability
import arcanum.api.Instructions
import arcanum.api.PlayerFilter
import arcanum.api.TargetKind
import arcanum.parser.OracleParser
import arcanum.parser.cube.card
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Each plain "target player" or "target opponent" phrase is its own target (CR 601.2c: "the same object or player can be chosen once for
 * each instance of the word 'target'"; CR 115.1), and "another target player" is a second one that must differ from the first (CR 115.3).
 * "That player", "they" keep naming the player before them.
 */
class TargetPlayerSlotsTest {
    private fun instructions(text: String, type: String = "Sorcery", cost: String = "{1}{U}"): Instructions =
        when (val ability = OracleParser.parse(card(name = "Ember Twofold", cost = cost, type = type, text = text)).abilities.single()) {
            is Ability.Spell -> ability.instructions
            is Ability.Activated -> ability.instructions
            else -> error("Not read: $ability")
        }

    /** The player targets each step names, in order. */
    private fun named(i: Instructions): List<String> =
        i.steps.map { step -> Regex("""Target\(slot=([^)]+)\)""").findAll(step.toString()).map { it.groupValues[1] }.distinct().joinToString() }

    /** The phrase of each slot. */
    private fun spans(text: String, i: Instructions) = i.targets.map { slot -> slot.span?.of(text) }

    // CR 601.2c, 115.1: two "target player" phrases are two targets, each step on its own
    @Test
    fun twoTargetPlayersAreTwoTargets() {
        val text = "Target player draws a card. Target player mills two cards."
        val i = instructions(text)
        assertEquals(listOf("player", "second player"), i.targets.map { it.name })
        assertTrue(i.targets.all { it.what == TargetKind.Players(PlayerFilter.Any) && it.distinctFrom.isEmpty() }, "${i.targets}")
        assertEquals(listOf("player", "second player"), named(i))
        assertEquals(listOf("Target player", "Target player"), spans(text, i))
    }

    // CR 601.2c, 115.1: two "target opponent" phrases are two targets
    @Test
    fun twoTargetOpponentsAreTwoTargets() {
        val text = "Target opponent loses 2 life. Target opponent discards a card."
        val i = instructions(text)
        assertEquals(listOf("opponent", "second opponent"), i.targets.map { it.name })
        assertTrue(i.targets.all { it.what == TargetKind.Players(PlayerFilter.Opponent) && it.distinctFrom.isEmpty() }, "${i.targets}")
        assertEquals(listOf("opponent", "second opponent"), named(i))
    }

    // CR 608.2c: "that player" is the target player named before: one target
    @Test
    fun thatPlayerIsTheSameTarget() {
        val i = instructions("Target player draws a card, then that player discards a card.")
        assertEquals(listOf("player"), i.targets.map { it.name })
    }

    // CR 115.1: a target player and a target opponent were two targets before and still are
    @Test
    fun aTargetPlayerAndATargetOpponentAreTwoTargets() {
        val i = instructions("Target player mills three cards, then target opponent draws a card.")
        assertEquals(listOf("player", "opponent"), i.targets.map { it.name })
    }

    // CR 115.3: "another target player" is a second target player, different from the first (Cybernetica Datasmith's wording)
    @Test
    fun anotherTargetPlayerDiffersFromTheFirst() {
        val text = "Field Reprogramming — {U}, {T}: Target player draws a card. Another target player creates a 4/4 colorless Robot artifact creature token with \"This token can't block.\""
        val i = instructions(text, type = "Artifact", cost = "{2}")
        assertEquals(listOf("player", "second player"), i.targets.map { it.name })
        assertEquals(listOf(emptyList(), listOf("player")), i.targets.map { it.distinctFrom })
        assertEquals(listOf("player", "second player"), named(i))
    }

    // CR 115.3: "another target player" in one sentence with the first (Biomantic Mastery's wording)
    @Test
    fun anotherTargetPlayerInTheSameSentence() {
        val i = instructions("Draw a card for each creature target player controls, then draw a card for each creature another target player controls.")
        assertEquals(listOf("player", "second player"), i.targets.map { it.name })
        assertEquals(listOf(emptyList(), listOf("player")), i.targets.map { it.distinctFrom })
    }
}
