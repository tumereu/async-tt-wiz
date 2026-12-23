package arcanum.parser.sets.reaudit2

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Comprehensive Rules review fixes, lane 2 batch 06 (push 2026-12-22): an "if" right after a delayed trigger's condition is an intervening one,
 * checked as it triggers and as it resolves (CR 603.4). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes06Test {
    // CR 603.4
    @Test
    fun atTheNextEndStepIf() = card(
        name = "Sweepdusk Omen P06", cost = "{U}", type = "Instant",
        text = "At the beginning of the next end step, if you control an artifact, draw a card.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(draw(1))),
            interveningIf = Condition.Exists(and(artifact, you), atLeast = 1)))),
    )

    // CR 603.4, 603.7b: each time this turn
    @Test
    fun wheneverThatCreatureDealsDamageIf() = card(
        name = "Vigorous Rush P06", cost = "{G}", type = "Instant",
        text = """
            Kicker {W} (You may pay an additional {W} as you cast this spell.)
            Target creature gains trample until end of turn. Whenever that creature deals combat damage this turn, if this spell was kicked, you gain life equal to that damage.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{W}"))),
        spell(gains(target("creature"), Keyword.Trample),
            Step.Do(Effect.CreateDelayedTrigger(on(EventPattern.Damage(ObjectFilter.Is(target("creature")), RecipientFilter(), combat = true)),
                Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.EventAmount)))), Duration.EndOfTurn, repeats = true,
                interveningIf = Condition.Paid(Keyword.Kicker.Kind, times = 1, of = Objects.Self))),
            targets = listOf(slot("creature", creature))),
    )
}
