package arcanum.parser.sets.ths

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 06c: a restriction during extra turns, a combat damage shield, counters equal to devotion, cards exiled then put, what a creature blocked. */
class ThsChunk06cExtraTurnsAndCombatTest {
    /** Each creature one of the creatures bound [blockers] blocked this turn (CR 509.1g). */
    private fun blockedBy(blockers: String): Objects = Objects.Each(and(creature,
        ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Is(Objects.Bound(blockers)), ObjectFilter.Any), role = EventRole.OtherCombatant)))

    /** "At this turn's next end of combat, …": once, and never after this turn (CR 511.2, 603.7b). */
    private fun atThisTurnsNextEndOfCombat(vararg steps: Step): Step = doing(Effect.CreateDelayedTrigger(
        stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), Instructions(steps = steps.toList()), duration = Duration.EndOfTurn))

    // CR 500.7 (an extra turn, whoever gave it), 508.1c (a restriction)
    @Test
    fun thessaraTheForeseer() = card(
        name = "Thessara the Foreseer",
        cost = "{4}{W}{U}",
        type = "Legendary Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            Whenever Thessara deals combat damage to a player, take an extra turn after this one.
            Thessara can't attack during extra turns.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, doing(Effect.ExtraTurn(Players.You))),
        static(Mechanic.CantAttack(), condition = Condition.ExtraTurn),
    )

    // CR 509.1c: any creature may be the target; "if able" belongs to the requirement, it is no condition
    @Test
    fun thornvalePiper() = card(
        name = "Thornvale Piper",
        cost = "{2}{G}",
        type = "Creature — Satyr Rogue",
        pt = "2/1",
        text = "{3}{G}: Target creature must be blocked this turn if able.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{G}")), untilEndOfTurn(target("creature"), Mechanic.MustBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 615.7: a shield whose amount only combat damage uses up
    @Test
    fun giltHarnessGriffin() = card(
        name = "Gilt-Harness Griffin",
        cost = "{4}{W}",
        type = "Creature — Griffin",
        pt = "2/3",
        text = """
            Flying
            {1}{W}: Prevent the next 1 combat damage that would be dealt to you this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{W}")), doing(Effect.PreventDamage(Recipients(players = Players.You), n(1), from = ObjectFilter.Any,
            duration = Duration.EndOfTurn, combat = true))),
    )

    // CR 700.5, 603.6a: the counters come from the trigger, on the creature that entered
    @Test
    fun groveSwornHunter() = card(
        name = "Grove-Sworn Hunter",
        cost = "{2}{G}",
        type = "Creature — Human Archer",
        pt = "1/1",
        text = "When this creature enters, put a number of +1/+1 counters on it equal to your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        triggered(entersSelf, counters(Objects.EventObject(EventRole.After), Value.Devotion(listOf(Color.Green), Players.You))),
    )

    // CR 106.1b (any combination of the two), 608.2d (chosen as it resolves, among the exiled cards); the others stay in exile
    @Test
    fun kallistrateTheReveler() = card(
        name = "Kallistrate, the Reveler",
        cost = "{2}{R}{G}",
        type = "Legendary Planeswalker — Xenagos",
        loyalty = "3",
        text = """
            [+1]: Add X mana in any combination of {R} and/or {G}, where X is the number of creatures you control.
            [0]: Create a 2/2 red and green Satyr creature token with haste.
            [−6]: Exile the top seven cards of your library. You may put any number of creature and/or land cards from among them onto the battlefield.
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.AddMana(ManaProduction(ManaKind.Choose(count(creatureYouControl),
            colors = listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green)), combination = true)), Players.You))),
        loyalty(0, create(creatureToken("Satyr", listOf(Color.Red, Color.Green), 2, 2, listOf(Keyword.Haste)))),
        loyalty(-6,
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(7), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            Step.Choose(Choice.Objects(or(creature, land), n(0), null, from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 603.7c: the targets are named as the spell resolves; CR 502.3: each creature through its own controller's next untap step
    @Test
    fun reefguardStratagem() = card(
        name = "Reefguard Stratagem",
        cost = "{U}",
        type = "Instant",
        text = "Up to two target creatures each get +0/+3 until end of turn. Untap those creatures. At this turn's next end of combat, tap each creature that was blocked by one of those creatures this turn and it doesn't untap during its controller's next untap step.",
    ) parsesTo abilities(
        spell(
            pump(target("creatures"), 0, 3),
            untapIt(target("creatures")),
            Step.Bind(target("creatures"), "creatures"),
            atThisTurnsNextEndOfCombat(
                Step.Bind(blockedBy("creatures"), "those"), // named once, never a rule about whatever fits the words later (CR 611.2c)
                tapIt(Objects.Bound("those")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Bound("those")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Bound("those")))))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 701.8a: the same end of combat trigger about one target, destroying what it blocked
    @Test
    fun glyphOfTheLongWall() = card(
        name = "Glyph of the Long Wall",
        cost = "{B}",
        type = "Instant",
        text = "Choose target Wall creature. At this turn's next end of combat, destroy all creatures that were blocked by that creature this turn.",
    ) parsesTo abilities(
        spell(
            Step.Bind(target("creature"), "creature"),
            atThisTurnsNextEndOfCombat(destroy(blockedBy("creature"))),
            targets = listOf(slot("creature", and(sub("Wall"), creature)))),
    )
}
