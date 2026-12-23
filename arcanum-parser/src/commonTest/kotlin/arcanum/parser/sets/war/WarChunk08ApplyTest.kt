package arcanum.parser.sets.war

import arcanum.api.Combine
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.Destination
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** War of the Spark chunk 08: effects until end of turn: a borrowed creature, pumps of one or two targets, keywords for the other creatures you
 * control, a power bonus by the greatest power, a shrink whose death becomes an exile, and a granted damage trigger. */
class WarChunk08ApplyTest {
    // CR 613.1b, 702.10a: control until end of turn, untapped, haste; CR 115.3: "any other target" is another object or player than the
    // creature targeted first (the spell can never target itself, CR 115.4)
    @Test
    fun bondOfPassion() = card(
        name = "Pact of Fervor",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Pact of Fervor deals 2 damage to any other target.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            damage(2, toAny),
            targets = listOf(slot("creature", creature), anyTarget.copy(distinctFrom = listOf("creature")))),
    )

    // CR 611.2a, 608.2c
    @Test
    fun defiantStrike() = card(
        name = "Brave Prod",
        cost = "{W}",
        type = "Instant",
        text = """
            Target creature gets +1/+0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2a, 702.9a (flying), 119.3
    @Test
    fun desperateLunge() = card(
        name = "Frantic Leap",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains flying until end of turn. You gain 2 life.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Flying)), gainLife(2), targets = listOf(slot("creature", creature))),
    )

    // CR 702.20a (vigilance), 611.2c: the other creatures you control as it resolves
    @Test
    fun loxodonSergeant() = card(
        name = "Tusked Sergeant",
        cost = "{3}{W}",
        type = "Creature — Elephant Soldier",
        pt = "3/3",
        text = """
            Vigilance
            When this creature enters, other creatures you control gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, gains(Objects.Each(and(another, creature, you)), Keyword.Vigilance)),
    )

    // CR 601.2c (up to two targets), 611.2a
    @Test
    fun nahirisStoneblades() = card(
        name = "Stonecarved Edges",
        cost = "{1}{R}",
        type = "Instant",
        text = "Up to two target creatures each get +2/+0 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 2, 0), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 611.2a, 614.1a: the death of that creature this turn is replaced by an exile (CR 700.4)
    @Test
    fun obNixilissCruelty() = card(
        name = "Fiendlord's Malice",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target creature gets -5/-5 until end of turn. If that creature would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), -5, -5),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 508.1m, 608.2h: X is the greatest power among creatures you control (this one included) as the trigger resolves
    @Test
    fun rubblebeltRioters() = card(
        name = "Rubblestreet Brawlers",
        cost = "{1}{R}{G}",
        type = "Creature — Human Berserker",
        pt = "0/4",
        text = """
            Haste
            Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the greatest power among creatures you control.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf, untilEndOfTurn(Objects.Self,
            Mechanic.ModifyPowerToughness(Value.Of(NumericProperty.Power, Objects.Each(and(creature, you)), Combine.Greatest), n(0)))),
    )

    // CR 602.1, 702.10a (haste)
    @Test
    fun shriekdiver() = card(
        name = "Howlswooper",
        cost = "{2}{B}",
        type = "Creature — Zombie Bird Warrior",
        pt = "2/1",
        text = """
            Flying
            {1}: This creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{1}"), gains(Objects.Self, Keyword.Haste)),
    )

    // CR 601.2i, 603.2: a noncreature spell cast
    @Test
    fun skyTheaterStrix() = card(
        name = "Gallery Owlet",
        cost = "{1}{U}",
        type = "Creature — Bird",
        pt = "1/2",
        text = """
            Flying
            Whenever you cast a noncreature spell, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell), pump(Objects.Self, 1, 0)),
    )

    // CR 611.2c (the creatures you control as it resolves), 613.1f (a granted ability), 510.3a, 508.5 (defending player)
    @Test
    fun stormTheCitadel() = card(
        name = "Breach the Keep",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Until end of turn, creatures you control get +2/+2 and gain \"Whenever this creature deals combat damage to a player or planeswalker, destroy target artifact or enchantment defending player controls.\"",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 2, 2, has(triggered(
            on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = planeswalker, players = PlayerFilter.Any), combat = true)),
            destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), defendingOf(Objects.Self)))))))),
    )

    // CR 702.19a (trample), 611.2c
    @Test
    fun thunderingCeratok() = card(
        name = "Rumbling Hornback",
        cost = "{4}{G}",
        type = "Creature — Rhino",
        pt = "4/5",
        text = """
            Trample
            When this creature enters, other creatures you control gain trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, gains(Objects.Each(and(another, creature, you)), Keyword.Trample)),
    )

    // CR 602.1, 611.2c: the other creatures you control as it resolves
    @Test
    fun warScreecher() = card(
        name = "Battle Shrieker",
        cost = "{1}{W}",
        type = "Creature — Bird",
        pt = "1/3",
        text = """
            Flying
            {5}{W}, {T}: Other creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{5}{W}"), tap), pump(Objects.Each(and(another, creature, you)), 1, 1)),
    )
}
