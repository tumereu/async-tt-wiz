package arcanum.parser.sets.m12

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2012 chunk 03b: the eight cards from Fireball to Combust, with Scepter of Empires. */
class M12Chunk03bUnreadTest {
    private fun becomes(type: String, power: Int, toughness: Int, vararg more: Mechanic): Step = untilEndOfTurn(Objects.Self,
        Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype(type))), replaceSubtypes = true), Mechanic.SetPowerToughness(n(power), n(toughness)), *more)
    private fun artifactsNamed(first: String, second: String): Condition = Condition.And(listOf(first, second).map {
        Condition.Exists(and(artifact, ObjectFilter.Named(it), you), atLeast = 1) })

    // CR 601.2f, 107.1a, 608.2b: no target's share is chosen (the slot isn't divided); the amount is X by the number of targets, objects and players
    @Test
    fun cinderfallBarrage() = card(
        name = "Cinderfall Barrage",
        cost = "{X}{R}",
        type = "Sorcery",
        text = """
            This spell costs {1} more to cast for each target beyond the first.
            Cinderfall Barrage deals X damage divided evenly, rounded down, among any number of targets.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.More(ManaCost.parse("{1}")!!,
            Value.Max(listOf(n(0), Value.Difference(Value.TargetsOf(Objects.Self), n(1))))))),
        spell(
            damage(Value.DividedBy(Value.Announced(name = "X"), Value.Sum(listOf(Value.Count(Objects.Target("any")), Value.CountPlayers(Players.Target("any"))))), toAny),
            targets = listOf(anyTarget.copy(min = n(0), max = null)),
            announced = listOf("X"),
        ),
    )

    // CR 603.7b, 603.7c
    @Test
    fun trailfindersLesson() = card(
        name = "Trailfinder's Lesson",
        cost = "{2}{G}",
        type = "Instant",
        text = "Choose target creature you control. Whenever that creature deals combat damage to a player or planeswalker this turn, draw that many cards.",
    ) parsesTo abilities(
        spell(
            doing(Effect.CreateDelayedTrigger(
                on(EventPattern.Damage(ObjectFilter.Is(target("creature")),
                    RecipientFilter(objects = ObjectFilter.Type(CardType.Planeswalker), players = PlayerFilter.Any), combat = true)),
                Instructions(steps = listOf(doing(Effect.Draw(Players.You, Value.EventAmount)))),
                duration = Duration.EndOfTurn, repeats = true,
            )),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 608.2d, 701.9a: the card kept is the one chosen
    @Test
    fun singleObsession() = card(
        name = "Single Obsession",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Target player chooses a card in their hand and discards the rest.",
    ) parsesTo abilities(
        Players.Target("player").let { them ->
            val hand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(them)))
            spell(
                Step.Choose(Choice.Objects(hand, n(1), n(1)), bind = "kept", chooser = them),
                doing(Effect.Discard(them, n(1), ObjectFilter.Any, objects = Objects.Except(Objects.Each(hand), Objects.Bound("kept")))),
                targets = listOf(targetPlayer),
            )
        },
    )

    // CR 608.2c, 608.2f, 611.2a
    @Test
    fun topsyTurvyRealm() = card(
        name = "Topsy-Turvy Realm",
        cost = "{6}{R}{R}",
        type = "Sorcery",
        text = "For each nonland permanent, choose a player at random. Then each player gains control of each permanent for which they were chosen. Untap those permanents.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Objects(Objects.Each(and(nonland, permanentFilter))), bind = "permanent", together = true, steps = listOf(
            Step.Choose(Choice.Player(PlayerFilter.Any), bind = "chosen", chooser = Players.You, atRandom = true),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Bound("chosen"))), Affected.Objects(Objects.Bound("permanent")), Duration.Indefinitely)),
            untapIt(Objects.Bound("permanent")),
        ))),
    )

    // CR 700.2a, 602.5b, 205.1a
    @Test
    fun wyrdskinChanger() = card(
        name = "Wyrdskin Changer",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = """
            {G}: Choose one. Activate only once each turn.
            • Until end of turn, this creature becomes a Rhino with base power and toughness 4/4 and gains trample.
            • Until end of turn, this creature becomes a Bird with base power and toughness 2/2 and gains flying.
            • Until end of turn, this creature becomes a Plant with base power and toughness 0/8.
        """,
    ) parsesTo abilities(
        Ability.Activated(manaCost("{G}"), Instructions(modes = modes(
            mode(becomes("Rhino", 4, 4, has(Keyword.Trample))),
            mode(becomes("Bird", 2, 2, has(Keyword.Flying))),
            mode(becomes("Plant", 0, 8)),
        )), anyTime.copy(perTurn = 1)),
    )

    // CR 608.2c, 201.2
    @Test
    fun gildedSeat() = card(
        name = "Gilded Seat of Aldrath",
        cost = "{4}",
        type = "Artifact",
        text = "{1}, {T}: Create a 1/1 white Soldier creature token. Create five of those tokens instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Rod of Aldrath.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), ifThen(artifactsNamed("Gilded Circlet of Aldrath", "Gilded Rod of Aldrath"), create(soldier, n(5)),
            otherwise = listOf(create(soldier)))),
    )

    // CR 608.2c, 201.2
    @Test
    fun gildedRod() = card(
        name = "Gilded Rod of Aldrath",
        cost = "{3}",
        type = "Artifact",
        text = "{T}: This artifact deals 1 damage to target player or planeswalker. It deals 3 damage instead if you control artifacts named Gilded Circlet of Aldrath and Gilded Seat of Aldrath.",
    ) parsesTo abilities(
        Recipients(target = "player or planeswalker").let { to ->
            activated(cost(tap), ifThen(artifactsNamed("Gilded Circlet of Aldrath", "Gilded Seat of Aldrath"), damage(3, to), otherwise = listOf(damage(1, to))),
                targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))))
        },
    )

    // CR 615.12, 101.2
    @Test
    fun sunderThePale() = card(
        name = "Sunder the Pale",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Sunder the Pale deals 5 damage to target white or blue creature. The damage can't be prevented.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(
            doing(Effect.DealDamage(toObjects(target("permanent")), n(5), Objects.Self, cantBePrevented = true)),
            targets = listOf(slot("permanent", and(or(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), ObjectFilter.OfColor(ColorRef.Literal(Color.Blue))), creature))),
        ),
    )
}
