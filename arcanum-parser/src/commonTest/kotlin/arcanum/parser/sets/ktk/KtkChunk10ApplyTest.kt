package arcanum.parser.sets.ktk

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 10: changes until end of turn, to one creature or to a group (CR 611.2c). */
class KtkChunk10ApplyTest {
    // CR 508.1m, 702.7a, 702.2a
    @Test
    fun shinbiteBerserker() = card(
        name = "Shinbite Berserker", cost = "{2}{R}{W}{B}", type = "Creature — Goblin Berserker", pt = "2/2",
        text = """
            Haste
            Whenever this creature attacks, creatures you control gain first strike and deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf, gains(Objects.Each(creatureYouControl), Keyword.FirstStrike, Keyword.Deathtouch)),
    )

    // CR 509.1c, 508.5: a requirement on a creature of the player this creature attacks
    @Test
    fun snowslideMammoth() = card(
        name = "Snowslide Mammoth", cost = "{2}{G}{U}{R}", type = "Creature — Elephant Warrior", pt = "6/4",
        text = "Whenever this creature attacks, target creature defending player controls blocks it this combat if able.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Bind(Objects.EventObject(EventRole.Object), "attacker"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Is(Objects.Bound("attacker")))), Affected.Objects(target("creature")),
                Duration.EndOfCombat)),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // CR 608.2c: both paragraphs are one spell's instructions
    @Test
    fun stingingInk() = card(
        name = "Stinging Ink", cost = "{4}{U}", type = "Instant",
        text = """
            Creatures your opponents control get -4/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(spell(pump(Objects.Each(creatureOpponentControls), -4, 0), draw(1)))

    // CR 608.2d: the keyword is chosen as the ability resolves
    @Test
    fun reaverOfTheWarband() = card(
        name = "Reaver of the Warband", cost = "{1}{R}{W}{B}", type = "Creature — Demon", pt = "5/4",
        text = """
            Flying
            Sacrifice another creature: This creature gains your choice of vigilance, lifelink, or haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeA(and(another, creature))),
            Step.Choose(Choice.Option(listOf("vigilance", "lifelink", "haste")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "vigilance"), gains(Objects.Self, Keyword.Vigilance), otherwise = listOf(
                ifThen(Condition.Chose("keyword", "lifelink"), gains(Objects.Self, Keyword.Lifelink),
                    otherwise = listOf(gains(Objects.Self, Keyword.Haste)))))),
    )

    // CR 603.7b: "this turn" is a stated duration, so it triggers for each creature
    @Test
    fun throesOfFamine() = card(
        name = "Throes of Famine", cost = "{3}{B}{G}", type = "Sorcery",
        text = "All creatures get -2/-2 until end of turn. Whenever a creature dies this turn, you gain 1 life.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -2, -2),
            doing(Effect.CreateDelayedTrigger(dies(creature), Instructions(steps = listOf(gainLife(1))), duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 608.2b, c
    @Test
    fun unbowedBlow() = card(
        name = "Unbowed Blow", cost = "{W}", type = "Instant",
        text = """
            Target creature gets +1/+0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(spell(pump(target("creature"), 1, 0), draw(1), targets = listOf(slot("creature", creature))))

    // CR 602.1, 702.19a
    @Test
    fun cinderhoofRiders() = card(
        name = "Cinderhoof Riders", cost = "{W}", type = "Creature — Human Berserker", pt = "1/1",
        text = "{3}{R}: This creature gets +2/+0 and gains trample until end of turn.",
    ) parsesTo abilities(activated(manaCost("{3}{R}"), pump(Objects.Self, 2, 0, has(Keyword.Trample))))

    // CR 509.1b: a restriction; any creature is a legal target
    @Test
    fun warbandRoughneck() = card(
        name = "Warband Roughneck", cost = "{2}{R}{W}{B}", type = "Creature — Orc Warrior", pt = "5/4",
        text = "Whenever this creature attacks, target creature can't block this turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creature", creature))),
    )

    // CR 205.3m, 702.15a
    @Test
    fun surgeOfTheWarband() = card(
        name = "Surge of the Warband", cost = "{3}{W}", type = "Sorcery",
        text = "Creatures you control get +2/+1 until end of turn. Warrior creatures you control gain lifelink until end of turn. " +
            "(Damage dealt by those Warriors also causes their controller to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 2, 1), gains(Objects.Each(and(sub("Warrior"), creature, you)), Keyword.Lifelink)),
    )

    // CR 603.2, 702.15a
    @Test
    fun seerOfTheOpenedEye() = card(
        name = "Seer of the Opened Eye", cost = "{2}{U}{R}{W}", type = "Creature — Djinn Wizard", pt = "3/4",
        text = """
            Flying
            Whenever you cast a noncreature spell, creatures you control gain lifelink until end of turn.
        """,
    ) parsesTo abilities(Keyword.Flying, triggered(youCast(noncreatureSpell), gains(Objects.Each(creatureYouControl), Keyword.Lifelink)))
}
