package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 05b: fateful hour, an ability word (CR 207.2c): "if/as long as you have 5 or less life". */
class DkaChunk05bFatefulHourTest {
    private val fatefulHour: Condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtMost, n(5))
    private val othersYouControl: Objects = Objects.Each(and(another, creature, you))
    private val protectionFromTheColor: Mechanic = has(Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color"))))
    private val chooseColor: Step = Step.Choose(Choice.Color(), bind = "color", chooser = Players.You)

    // ---- Spells

    // CR 608.2c: in the order written, the condition as it is reached; "those creatures" are the ones the sentence before affected
    @Test
    fun dawnReprieve() = card(
        name = "Dawn Reprieve",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Creatures you control get +1/+1 until end of turn.
            Fateful hour — If you have 5 or less life, those creatures gain indestructible until end of turn. (Damage and effects that say "destroy" don't destroy them.)
        """,
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(creatureYouControl), 1, 1),
            ifThen(fatefulHour, gains(Objects.Each(creatureYouControl), Keyword.Indestructible)),
        ),
    )

    // CR 615.1a (prevention); 608.2c: "those creatures" are the ones told to tap, and only if the condition holds; 502.3, 611.2a: through
    // each one's own controller's next untap step
    @Test
    fun encirclingMists() = card(
        name = "Encircling Mists",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn.
            Fateful hour — If you have 5 or less life, tap all attacking creatures. Those creatures don't untap during their controller's next untap step.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
            null, Duration.EndOfTurn))),
        spell(ifThen(fatefulHour,
            Step.Bind(Objects.Each(and(attacking, creature)), "tapped"),
            tapIt(Objects.Bound("tapped")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Bound("tapped")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Bound("tapped"))))),
        )).copy(abilityWord = "Fateful hour"),
    )

    // CR 608.2c-d: the second paragraph replaces the whole first one; one colour, chosen as it resolves, for the player and the permanents
    // (CR 702.16); the target is still a target (CR 601.2c)
    @Test
    fun pilgrimsLastWard() = card(
        name = "Pilgrim's Last Ward",
        cost = "{W}",
        type = "Instant",
        text = """
            Target permanent you control gains protection from the color of your choice until end of turn.
            Fateful hour — If you have 5 or less life, instead you and each permanent you control gain protection from the color of your choice until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(fatefulHour,
                chooseColor,
                doing(Effect.ApplyMechanics(listOf(protectionFromTheColor), Affected.Players(Players.You), Duration.EndOfTurn)),
                untilEndOfTurn(Objects.Each(and(permanentFilter, you)), protectionFromTheColor),
                otherwise = listOf(chooseColor, untilEndOfTurn(target("permanent"), protectionFromTheColor))),
            targets = listOf(slot("permanent", and(permanentFilter, you))),
        ).copy(abilityWord = "Fateful hour"),
    )

    // ---- Creatures: a static ability that applies while the condition holds (CR 611.3a)

    @Test
    fun hearthgateIronwright() = card(
        name = "Hearthgate Ironwright",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "1/4",
        text = "Fateful hour — As long as you have 5 or less life, other creatures you control get +1/+4.",
    ) parsesTo abilities(
        static(pt(1, 4), affects = othersYouControl, condition = fatefulHour).word(),
    )

    // CR 111.1 (the token), 613.4c
    @Test
    fun wailingDoomsayer() = card(
        name = "Wailing Doomsayer",
        cost = "{1}{W}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            {T}: Create a 1/1 white Human creature token.
            Fateful hour — As long as you have 5 or less life, other creatures you control get +2/+2.
        """,
    ) parsesTo abilities(
        activated(cost(tap), create(creatureToken("Human", listOf(Color.White), 1, 1))),
        static(pt(2, 2), affects = othersYouControl, condition = fatefulHour).word(),
    )

    // CR 702.20a
    @Test
    fun hollowSurvivors() = card(
        name = "Hollow Survivors",
        cost = "{4}{G}",
        type = "Creature — Human",
        pt = "4/5",
        text = """
            Vigilance
            Fateful hour — As long as you have 5 or less life, other creatures you control have vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(has(Keyword.Vigilance), affects = othersYouControl, condition = fatefulHour).word(),
    )

    private fun Ability.Static.word(): Ability = copy(abilityWord = "Fateful hour")
}
