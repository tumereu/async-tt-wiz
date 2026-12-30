package arcanum.parser.sets.m19

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M19 chunk 03: pumps, keyword grants, "can't be blocked" and type changes for a while. The cards are invented, with the real cards' oracle text. */
class M19Chunk03ApplyTest {
    // CR 611.2a (until end of turn), 613.1f (a granted ability), 603.6c (dies), 400.7 (the card in the graveyard returns)
    @Test
    fun abnormalEndurance() = card(
        name = "Unseemly Persistence",
        cost = "{1}{B}",
        type = "Instant",
        text = "Until end of turn, target creature gets +2/+0 and gains \"When this creature dies, return it to the battlefield tapped under its owner's control.\"",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), pt(2, 0), has(triggered(diesSelf,
                doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, tapped = true,
                    controller = Players.OwnerOf(Objects.EventObject(EventRole.After)))))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 611.2a, 613.4c (+N/+N until end of turn)
    @Test
    fun aegisOfTheHeavens() = card(
        name = "Ward of the Skies",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +1/+7 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 7), targets = listOf(slot("creature", creature))),
    )

    // CR 507.1 (beginning of combat), 702.12 (indestructible)
    @Test
    fun aethershieldArtificer() = card(
        name = "Aegisforge Tinker",
        cost = "{3}{W}",
        type = "Creature — Dwarf Artificer",
        pt = "3/3",
        text = "At the beginning of combat on your turn, target artifact creature you control gets +2/+2 and gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 2, 2, has(Keyword.Indestructible)),
            targets = listOf(slot("creature", and(artifact, creature, you)))),
    )

    // CR 603.6a, 611.2c (creatures you control as it resolves), 702.20 (vigilance)
    @Test
    fun angelOfTheDawn() = card(
        name = "Daybreak Seraph",
        cost = "{4}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, creatures you control get +1/+1 and gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Vigilance))),
    )

    // CR 603.2, 601.2i (a cast trigger)
    @Test
    fun avenWindMage() = card(
        name = "Stormwing Adept",
        cost = "{2}{U}",
        type = "Creature — Bird Wizard",
        pt = "2/2",
        text = """
            Flying
            Whenever you cast an instant or sorcery spell, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(or(instant, sorcery)), pump(Objects.Self, 1, 1)),
    )

    // CR 608.2c (a spell's lines in order), 613.4c
    @Test
    fun befuddle() = card(
        name = "Muddle the Mind",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -4, 0), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 702.111 (menace), 608.2c ("If you do" after an optional sacrifice)
    @Test
    fun brawlBashOgre() = card(
        name = "Scrapfist Ogre",
        cost = "{2}{B}{R}",
        type = "Creature — Ogre Warrior",
        pt = "3/3",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            Whenever this creature attacks, you may sacrifice another creature. If you do, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(attacksSelf,
            Step.Pay(cost(sacrificeA(and(another, creature))), emptyList(), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(Objects.Self, 2, 2))),
    )

    // CR 603.6a, 702.7 (first strike)
    @Test
    fun cavalryDrillmaster() = card(
        name = "Lancer Drillmaster",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "2/1",
        text = "When this creature enters, target creature gets +2/+0 and gains first strike until end of turn. (It deals combat damage before creatures without first strike.)",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 0, has(Keyword.FirstStrike)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.19 (trample), 611.2c
    @Test
    fun crashThrough() = card(
        name = "Shoulder Through",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Creatures you control gain trample until end of turn. (Each of those creatures can deal excess combat damage to the player or planeswalker it's attacking.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.Trample), draw(1)),
    )

    // CR 509.1b (a blocking restriction), 208.1 (power)
    @Test
    fun ghirapurGuide() = card(
        name = "Thornpath Guide",
        cost = "{2}{G}",
        type = "Creature — Elf Scout",
        pt = "3/2",
        text = "{2}{G}: Target creature you control can't be blocked by creatures with power 2 or less this turn.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}")), untilEndOfTurn(target("creature"), Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 115.6 (up to two targets), 509.1b
    @Test
    fun ghostform() = card(
        name = "Wraithshape",
        cost = "{1}{U}",
        type = "Sorcery",
        text = "Up to two target creatures can't be blocked this turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creatures"), Mechanic.CantBeBlocked), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 702.9 (flying), 613.1f
    @Test
    fun mightyLeap() = card(
        name = "Soaring Bound",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains flying until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    // CR 614.1a (exiled instead of entering), 611.2a (until end of turn), 601.2 (cast), 111.1 (tokens)
    @Test
    fun mistcaller() = card(
        name = "Fogwarden Merrow",
        cost = "{U}",
        type = "Creature — Merfolk Wizard",
        pt = "1/1",
        text = "Sacrifice this creature: Until end of turn, if a nontoken creature would enter and it wasn't cast, exile it instead.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(and(not(token), creature, not(ObjectFilter.WasCast())), to = Zone.Battlefield),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.EndOfTurn))),
    )

    // CR 508.1 (attacking creatures), 702.9b (flying)
    @Test
    fun pegasusCourser() = card(
        name = "Skyharness Steed",
        cost = "{2}{W}",
        type = "Creature — Pegasus",
        pt = "1/3",
        text = """
            Flying
            Whenever this creature attacks, another target attacking creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 205.1b ("artifact creature" keeps the artifact's other types), 613.4b (base P/T), 611.2b (for as long as)
    @Test
    fun skilledAnimator() = card(
        name = "Tinker Animist",
        cost = "{2}{U}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = "When this creature enters, target artifact you control becomes an artifact creature with base power and toughness 5/5 for as long as this creature remains on the battlefield.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5))),
                Affected.Objects(target("artifact")), Duration.AsLongAs(arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Battlefield))))),
            targets = listOf(slot("artifact", and(artifact, you)))),
    )

    // CR 702.3b (defender: can't attack, may still tap), 302.6 ({T} of a creature under control since the turn began)
    @Test
    fun suspiciousBookcase() = card(
        name = "Curious Shelfwall",
        cost = "{2}",
        type = "Artifact Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            {3}, {T}: Target creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{3}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 102.3 (opponents), 613.4c
    @Test
    fun uncomfortableChill() = card(
        name = "Shivering Draft",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Creatures your opponents control get -2/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureOpponentControls), -2, 0), draw(1)),
    )
}
