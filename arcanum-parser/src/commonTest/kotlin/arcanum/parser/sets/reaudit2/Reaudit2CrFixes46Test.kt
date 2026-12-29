package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 46: every wording of a delayed trigger keeps the "if" right after its condition as an intervening one
 * (CR 603.4), and "this creature is put into exile" is about leaving the battlefield (CR 603.6c). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes46Test {
    private val ifArtifact = Condition.Exists(and(artifact, you), atLeast = 1)
    private val drawOne = Instructions(steps = listOf(draw(1)))
    private val dies = EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard)

    private fun instant(name: String, text: String) = card(name = name, cost = "{B}", type = "Instant", text = text)
    private fun delayed(event: Trigger, repeats: Boolean = false) =
        Step.Do(Effect.CreateDelayedTrigger(event, drawOne, Duration.EndOfTurn, repeats = repeats, interveningIf = ifArtifact))

    // CR 603.4, 603.7c
    @Test
    fun whenItDiesThisTurnIf() = instant("Last Bargain P46",
        "Target creature gets +2/+0 until end of turn. When it dies this turn, if you control an artifact, draw a card.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 0), delayed(on(dies)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.4, 603.7b
    @Test
    fun untilEndOfTurnWheneverIf() = instant("Long Vigil P46",
        "Until end of turn, whenever you gain life, if you control an artifact, draw a card.",
    ) parsesTo abilities(spell(delayed(on(EventPattern.GainLife(PlayerFilter.You)), repeats = true)))

    // CR 603.4, 603.7b, 508.3d
    @Test
    fun wheneverYouAttackThisTurnIf() = instant("Rallying Cry P46",
        "Whenever you attack this turn, if you control an artifact, draw a card.",
    ) parsesTo abilities(spell(delayed(Trigger.On(EventPattern.Attack(ObjectFilter.ControlledBy(PlayerFilter.You)), oneOrMore = true), repeats = true)))

    // CR 603.4, 603.7
    @Test
    fun atTheNextCombatThisTurnIf() = instant("Warcamp Omen P46",
        "At the beginning of the next combat phase this turn, if you control an artifact, draw a card.",
    ) parsesTo abilities(spell(delayed(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any))))

    // CR 607.5: of two abilities an Equipment gives together, the one that exiles is linked to the one that names the cards exiled
    @Test
    fun abilitiesGivenTogetherAreLinked() {
        val given = arcanum.parser.OracleParser.parse(card("Thief's Lantern P46", "{2}", "Artifact — Equipment",
            "Equipped creature has \"Whenever this creature deals combat damage to a player, exile the top card of that player's library\" and " +
                "\"This creature gets +1/+1 for each card exiled with it.\"\nEquip {1}")).toString()
        assertTrue("Remember(" in given, given)
    }
}
