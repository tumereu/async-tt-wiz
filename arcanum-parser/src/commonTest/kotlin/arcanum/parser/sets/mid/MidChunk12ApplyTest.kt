package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 12: instants and one artifact that pump, grant keywords or make an object a creature. Invented names, the real cards' oracle text. */
class MidChunk12ApplyTest {
    // CR 702.2 (deathtouch), 608.2c
    @Test
    fun grimGift() = card(
        name = "Barbed Boon", cost = "{1}{B}", type = "Instant",
        text = """
            Target creature gains deathtouch until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Deathtouch), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 603.7c (a delayed trigger for this turn on that creature), 702.15 (lifelink), 111.4
    @Test
    fun shieldOfSpirits() = card(
        name = "Warded Blessing", cost = "{W}", type = "Instant",
        text = "Target creature you control gets +2/+0 and gains lifelink until end of turn. When that creature dies this turn, create a 1/1 white Spirit creature token with flying.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 0, has(Keyword.Lifelink)),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard)),
                Instructions(steps = listOf(create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))))), duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 700.2 (modes), 111.1 (tokens are creatures when they're creature tokens)
    @Test
    fun cullingRite() = card(
        name = "Gravedigger's Cull", cost = "{1}{B}{B}", type = "Instant",
        text = """
            Choose one —
            • Target creature gets -5/-5 until end of turn.
            • Creature tokens get -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), -5, -5), targets = listOf(slot("creature", creature))),
            mode(untilEndOfTurn(Objects.Each(and(creature, token)), pt(-2, -2))),
        ))),
    )

    // CR 608.2c: the pumped creature deals the damage, with its power after the pump
    @Test
    fun steadyAim() = card(
        name = "Unerring Aim Test", cost = "{2}{G}", type = "Instant",
        text = "Target creature you control gets +1/+1 until end of turn. It deals damage equal to its power to target creature you don't control.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 1, 1),
            damage(power(target("creature")), toObjects(target("creature you don't control")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("creature you don't control", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
        ),
    )

    // CR 107.3 (X), 702.7 (first strike), 702.19 (trample)
    @Test
    fun moonlitRush() = card(
        name = "Howling Rush", cost = "{X}{R}", type = "Instant",
        text = "Target creature you control gets +X/+0 and gains first strike and trample until end of turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Announced("X"), n(0)), has(Keyword.FirstStrike, Keyword.Trample)),
            targets = listOf(slot("creature", creatureYouControl)), announced = listOf("X")),
    )

    // CR 601.2c ("up to one" target), 702.9 (flying), 702.8 (flash)
    @Test
    fun hauntingSkulker() = card(
        name = "Misty Skulker", cost = "{2}{U}", type = "Creature — Spirit", pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, up to one target creature an opponent controls gets -2/-0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash, Keyword.Flying,
        triggered(entersSelf, pump(target("creature"), -2, 0), targets = listOf(slot("creature", creatureOpponentControls, min = 0))),
    )

    // CR 725 / 726 (day and night), 608.2c, 614 ("instead")
    @Test
    fun midnightSnare() = card(
        name = "Witching Hour Snare", cost = "{1}{B}", type = "Instant",
        text = "Target creature gets -2/-2 until end of turn. If it's night, that creature gets -13/-13 until end of turn instead.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.IsNight, pump(target("creature"), -13, -13), otherwise = listOf(pump(target("creature"), -2, -2))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.147a (decayed), 111.4
    @Test
    fun jarringBlow() = card(
        name = "Jolting Blow", cost = "{1}{U}", type = "Instant",
        text = """
            Target creature gets -2/-0 until end of turn. Create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -2, 0),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2, listOf(Keyword.Decayed))), draw(1),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c (the condition is checked as it resolves), 702.19 (trample), 702.7 (first strike)
    @Test
    fun borrowedStrength() = card(
        name = "Thief of Vigor", cost = "{1}{R}", type = "Instant",
        text = "Target creature gets +3/+1 until end of turn. If it's your turn, that creature gains trample until end of turn. Otherwise, it gains first strike until end of turn. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking. A creature with first strike deals combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1),
            ifThen(Condition.YourTurn, gains(target("creature"), Keyword.Trample), otherwise = listOf(gains(target("creature"), Keyword.FirstStrike))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 205.1b, 613.1d-e (the type and the base power and toughness change together; the colour and subtype too)
    @Test
    fun plushToy() = card(
        name = "Stitched Teddy", cost = "{2}", type = "Artifact",
        text = "{2}: This artifact becomes a 4/4 green Bear artifact creature until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Bear"))), replaceSubtypes = true),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.Green))), Mechanic.SetPowerToughness(n(4), n(4)))),
    )
}
