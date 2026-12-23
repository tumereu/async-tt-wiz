package arcanum.parser.sets.rna

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** RNA chunk 08: effects that apply until end of turn: pumps with keywords, a one-or-both modal spell, a land animated with haste, a
 * conditional return from your graveyard, a sweep exiling what died this turn, a planeswalker's three abilities, sacrifice costs.
 * Bedeck // Bedazzle, Bladebrand and Tin Street Dodger have the very wording of RVR's tested lookalikes (RvrChunk11…Test), Gift of Strength
 * THB's (ThbChunk10ApplyTest). */
class RnaChunk08ApplyTest {

    // CR 700.2 (choose one or both: modes chosen as it's cast, each mode its own target, CR 115.3), 613.4c, 110.2 (its owner's hand)
    @Test
    fun appliedBiomancy() = card(
        name = "Grafted Insight",
        cost = "{G}{U}",
        type = "Instant",
        text = """
            Choose one or both —
            • Target creature gets +1/+1 until end of turn.
            • Return target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), 1, 1), targets = listOf(slot("creature", creature))),
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
            min = 1, max = 2))),
    )

    // CR 508.1m (attack trigger), 118.12, 701.21a (you may sacrifice another creature; "if you do"), 509.1b (can't be blocked this turn)
    @Test
    fun bloodmistInfiltrator() = card(
        name = "Haze-Cloak Stalker",
        cost = "{2}{B}",
        type = "Creature — Vampire",
        pt = "3/1",
        text = "Whenever this creature attacks, you may sacrifice another creature. If you do, this creature can't be blocked this turn.",
    ) parsesTo abilities(
        triggered(
            attacksSelf,
            Step.Pay(cost = cost(sacrificeA(and(another, creature))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked))),
        ),
    )

    // CR 602.1 (mana and {T} costs), 509.1a (can't block this turn); CR 205.1b, 613.1d, 613.4b (a land that becomes a 4/4 Elemental creature
    // and is still a land), 702.10a (haste)
    @Test
    fun clanGuildmage() = card(
        name = "Stomp-Clan Mystic",
        cost = "{R}{G}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            {1}{R}, {T}: Target creature can't block this turn.
            {2}{G}, {T}: Target land you control becomes a 4/4 Elemental creature with haste until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
        activated(cost(mana("{2}{G}"), tap),
            untilEndOfTurn(target("land"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Haste)),
            targets = listOf(slot("land", and(land, you)))),
    )

    // CR 613.4c; CR 601.2c (the graveyard target is chosen as it's cast, "up to one": none allowed, CR 115.1d); CR 608.2b, 608.2c (the
    // condition checked as it resolves, the return optional)
    @Test
    fun clearTheStage() = card(
        name = "Sweep the Arena",
        cost = "{4}{B}",
        type = "Instant",
        text = "Target creature gets -3/-3 until end of turn. If you control a creature with power 4 or greater, you may return up to one target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), -3, -3),
            Step.If(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), 1), then = listOf(
                Step.May(listOf(move(target("cards"), Zone.Hand)), Players.You))),
            targets = listOf(slot("creature", creature), slot("cards", inYourGraveyard(creature), min = 0)),
        ),
    )

    // CR 613.4c, 611.2c (every creature on the battlefield as it resolves); CR 400.7 (a creature card put into a graveyard from the battlefield
    // this turn is the object that arrived there); CR 614.1a, 614.6 (die this turn: exiled instead), 700.4
    @Test
    fun cryOfTheCarnarium() = card(
        name = "Wail of the Rot Pits",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "All creatures get -2/-2 until end of turn. Exile all creature cards in all graveyards that were put there from the battlefield this turn. If a creature would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(creature), pt(-2, -2)),
            move(Objects.Each(and(creature, inZone(Zone.Graveyard),
                ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Battlefield, to = Zone.Graveyard), role = EventRole.After))),
                Zone.Exile),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.EndOfTurn)),
        ),
    )

    // CR 606.4 (loyalty abilities); 613.4c, 702.10a; 120.3 (3 damage to any target, CR 115.4); CR 122.1a, 611.2c ("those creatures": the
    // creatures given counters, each creature you control as it resolves), 702.19a
    @Test
    fun domriCitySmasher() = card(
        name = "Dravo, Wall Breaker",
        cost = "{4}{R}{G}",
        type = "Legendary Planeswalker — Domri",
        loyalty = "4",
        text = """
            [+2]: Creatures you control get +1/+1 and gain haste until end of turn.
            [−3]: Dravo deals 3 damage to any target.
            [−8]: Put three +1/+1 counters on each creature you control. Those creatures gain trample until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(2, pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Haste))),
        loyalty(-3, damage(3, toAny), targets = listOf(anyTarget)),
        loyalty(-8, counters(Objects.Each(creatureYouControl), 3), gains(Objects.Each(creatureYouControl), Keyword.Trample)),
    )

    // CR 702.20a, 702.19a, 702.10a; CR 603.6a (enters trigger), 613.4c, 611.2c ("other creatures you control": not this one)
    @Test
    fun endRazeForerunners() = card(
        name = "Ruin-Path Stampeders",
        cost = "{5}{G}{G}{G}",
        type = "Creature — Boar",
        pt = "7/7",
        text = """
            Vigilance, trample, haste
            When this creature enters, other creatures you control get +2/+2 and gain vigilance and trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Trample,
        Keyword.Haste,
        whenThisEnters(pump(Objects.Each(and(another, creature, you)), 2, 2, has(Keyword.Vigilance, Keyword.Trample))),
    )

    // CR 118.12, 701.21a (sacrifice another creature as a cost), 702.2b, 702.12b (deathtouch and indestructible until end of turn)
    @Test
    fun pitilessPontiff() = card(
        name = "Remorseless Abbot",
        cost = "{W}{B}",
        type = "Creature — Vampire Cleric",
        pt = "2/2",
        text = "{1}, Sacrifice another creature: This creature gains deathtouch and indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(and(another, creature))), gains(Objects.Self, Keyword.Deathtouch, Keyword.Indestructible)),
    )

    // CR 613.4c, 611.2c; CR 701.26b ("untap them": the creatures you control it pumped)
    @Test
    fun rallyToBattle() = card(
        name = "Muster for War",
        cost = "{3}{W}",
        type = "Instant",
        text = "Creatures you control get +1/+3 until end of turn. Untap them.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 1, 3), untapIt(Objects.Each(creatureYouControl))),
    )

    // CR 702.3a (defender); CR 118.12 (sacrifice this creature as a cost), 702.12b
    @Test
    fun resoluteWatchdog() = card(
        name = "Steadfast Hound",
        cost = "{W}",
        type = "Creature — Dog",
        pt = "1/3",
        text = """
            Defender
            {1}, Sacrifice this creature: Target creature you control gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{1}"), sacrificeSelf), gains(target("creature"), Keyword.Indestructible),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 613.1b, 613.2 (control changed until end of turn), 701.26b, 702.10a; CR 602.5d (activate only as a sorcery)
    @Test
    fun smeltWardIgnus() = card(
        name = "Forge-Gate Sprite",
        cost = "{1}{R}",
        type = "Creature — Elemental",
        pt = "2/1",
        text = "{2}{R}, Sacrifice this creature: Gain control of target creature with power 3 or less until end of turn. Untap that creature. It gains haste until end of turn. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{R}"), sacrificeSelf),
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3)))),
            rules = asSorcery),
    )

    // CR 702.8a (flash), 702.9a (flying); CR 603.6a, 115.1 (a creature you control with flying), 613.4c
    @Test
    fun spireMangler() = card(
        name = "Tower Shredder",
        cost = "{2}{B}",
        type = "Creature — Insect",
        pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, target creature you control with flying gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        whenThisEnters(pump(target("creature"), 2, 0), targets = listOf(slot("creature", and(creature, you, kw(Keyword.Flying))))),
    )

    // CR 603.6a, 603.10 (the entering creature's power as it is on the battlefield), 613.4c, 702.20a
    @Test
    fun territorialBoar() = card(
        name = "Proud Tusker",
        cost = "{1}{G}",
        type = "Creature — Boar",
        pt = "2/2",
        text = "Whenever a creature you control with power 4 or greater enters, this creature gets +1/+1 and gains vigilance until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 4))), pump(Objects.Self, 1, 1, has(Keyword.Vigilance))),
    )
}
