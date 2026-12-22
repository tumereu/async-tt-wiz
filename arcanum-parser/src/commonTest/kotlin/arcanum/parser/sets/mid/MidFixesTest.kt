package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import kotlin.test.Test

/** MID fixes: the cards the chunks left for a fix worker. Invented names, the real cards' oracle text. */
class MidFixesTest {
    // CR 614.1a: a replacement of the life total being reduced to 0 or less (by loss, payment, damage or a new total, CR 119.3–119.5, 120.3a),
    // "instead" transforming it and setting the life total (CR 119.5); CR 701.27d: if it didn't transform (not a double-faced permanent),
    // you lose the game (CR 104.3a); CR 702.11c: you have hexproof; the back face's power and toughness are your life total (CR 604.3)
    @Test
    fun enduringAngel() = cardFaces(Layout.Transform,
        card(
            name = "Unyielding Seraph",
            cost = "{2}{W}{W}{W}",
            type = "Creature — Angel",
            pt = "3/3",
            text = """
                Flying, double strike
                You have hexproof.
                If your life total would be reduced to 0 or less, instead transform this creature and your life total becomes 3. Then if this creature didn't transform this way, you lose the game.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.DoubleStrike,
            playerStatic(Mechanic.CantBeTargeted(by = ObjectFilter.ControlledBy(PlayerFilter.Opponent), hexproof = true)),
            static(Mechanic.Replacement(EventPattern.LifeTotalReduced(PlayerFilter.You, 0), instead = Instructions(steps = listOf(
                doing(Effect.Transform(Objects.Self, bind = "transformed")),
                doing(Effect.SetLife(Players.You, n(3))),
                Step.If(Condition.Not(Condition.NonEmpty("transformed")), then = listOf(doing(Effect.LoseGame(Players.You)))),
            )))),
        ),
        card(
            name = "Unyielding Warden",
            cost = null,
            type = "Creature — Angel",
            pt = "*/*",
            colorIndicator = "W",
            text = """
                Flying
                You have hexproof.
                Unyielding Warden's power and toughness are each equal to your life total.
                Whenever this creature attacks, double your life total.
            """,
        ) to abilities(
            Keyword.Flying,
            playerStatic(Mechanic.CantBeTargeted(by = ObjectFilter.ControlledBy(PlayerFilter.Opponent), hexproof = true)),
            static(Mechanic.SetPowerToughness(Value.LifeOf(Players.You), Value.LifeOf(Players.You)), characteristicDefining = true),
            triggered(attacksSelf, doing(Effect.SetLife(Players.You, Value.Times(Value.LifeOf(Players.You), 2)))),
        ),
    )
}
