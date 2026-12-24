package arcanum.parser.sets.aer

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 05: effects that last until end of turn or for as long as something is true (CR 611.2): bonuses, granted keywords and abilities,
 * control for a turn, and two Expertises with a spell cast for free from the hand (CR 608.2g). */
class AerChunk05ApplyTest {
    /** "You may cast a spell with mana value [most] or less from your hand without paying its mana cost." (CR 601.3e, 608.2g; rulings register) */
    private fun mayCastFromHand(most: Int): Step = doing(Effect.Cast(
        Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
        PlayKind.Cast,
        withoutPaying = true,
        caster = Players.You,
        resultingSpell = and(nonland, manaValue(Comparison.AtMost, most)),
        upTo = 1,
    ))

    // CR 700.2 (choose one), 613.4c, 400.3 (its owner's hand)
    @Test
    fun backstreetDodge() = card(
        name = "Backstreet Dodge",
        cost = "{W}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature you control gets +1/+2 until end of turn.
            • Return target creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(target("creature"), 1, 2), targets = listOf(slot("creature", creatureYouControl))),
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creatureYouControl))),
        ),
    )

    // CR 109.2 (an artifact or creature: such a permanent), 605.1a: EventPattern.Activate leaves mana abilities out unless manaAbilities is set
    @Test
    fun clampdownColossus() = card(
        name = "Clampdown Colossus",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        text = "Whenever you activate an ability of an artifact or creature that isn't a mana ability, this creature gets +1/+1 until end of turn.",
        pt = "2/2",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(or(artifact, creature), permanentFilter), PlayerFilter.You, manaAbilities = false)),
            pump(Objects.Self, 1, 1)),
    )

    // CR 611.2c, 702.20a
    @Test
    fun daybreakHarrier() = card(
        name = "Daybreak Harrier",
        cost = "{4}{W}",
        type = "Creature — Bird",
        text = """
            Flying
            When this creature enters, creatures you control get +1/+1 and gain vigilance until end of turn.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Vigilance))),
    )

    // CR 603.4 (intervening "if"), 122.1
    @Test
    fun smelterWasp() = card(
        name = "Smelter Wasp",
        cost = "{3}{B}",
        type = "Creature — Insect",
        text = """
            Flying
            When this creature enters, if you control a creature with a +1/+1 counter on it, creatures your opponents control get -1/-1 until end of turn.
        """,
        pt = "2/3",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(Objects.Each(creatureOpponentControls), -1, -1),
            interveningIf = youControl(and(creature, ObjectFilter.HasCounter(p1p1, atLeast = 1)), atLeast = 1)),
    )

    // CR 603.3d (the target is chosen as it is put on the Stack), 603.5 ("you may" is decided as it resolves)
    @Test
    fun ninthSpanSkulker() = card(
        name = "Ninth Span Skulker",
        cost = "{B}",
        type = "Creature — Human Rogue",
        text = "When this creature enters, you may have target creature get -1/-1 until end of turn.",
        pt = "1/1",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(pump(target("creature"), -1, -1)), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 702.11b (hexproof), 702.12b (indestructible): every permanent, lands too
    @Test
    fun gallantInterposition() = card(
        name = "Gallant Interposition",
        cost = "{1}{G}",
        type = "Instant",
        text = "Permanents you control gain hexproof and indestructible until end of turn.",
    ) parsesTo abilities(
        spell(gains(Objects.Each(and(permanentFilter, you)), Keyword.Hexproof, Keyword.Indestructible)),
    )

    // CR 613.4c, 107.14 (energy)
    @Test
    fun aetherspireSurge() = card(
        name = "Aetherspire Surge",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +3/+3 until end of turn. You get {E}{E} (two energy counters).",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3), getEnergy(2), targets = listOf(slot("creature", creature))),
    )

    // CR 613.1b (control), 301.7 (a Vehicle that is no creature is a legal target), 701.26b, 702.10b, 608.2g
    @Test
    fun captainRheesExpertise() = card(
        name = "Captain Rhee's Expertise",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Gain control of target creature or Vehicle until end of turn. Untap it. It gains haste until end of turn.
            You may cast a spell with mana value 2 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("permanent"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("permanent")),
            gains(target("permanent"), Keyword.Haste),
            mayCastFromHand(2),
            targets = listOf(slot("permanent", or(creature, vehicle))),
        ),
    )

    // CR 611.2b (the duration), 113.10 (a granted ability), 602.1
    @Test
    fun swiftforgeInformant() = card(
        name = "Swiftforge Informant",
        cost = "{3}{U}",
        type = "Creature — Human Artificer",
        text = "When this creature enters, target artifact you control gains \"{T}: Draw a card\" for as long as you control this creature.",
        pt = "2/3",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(has(activated(cost(tap), draw(1)))), Affected.Objects(target("artifact")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("artifact", and(artifact, you)))),
    )

    // CR 602.1a, 701.21a
    @Test
    fun voraciousBurglar() = card(
        name = "Voracious Burglar",
        cost = "{1}{R}",
        type = "Creature — Gremlin",
        text = "Sacrifice an artifact: This creature gets +2/+2 until end of turn.",
        pt = "1/2",
    ) parsesTo abilities(
        activated(cost(sacrificeA(artifact)), pump(Objects.Self, 2, 2)),
    )

    // CR 701.26a ("becomes tapped" for any reason), 509.1b
    @Test
    fun outlawWheelwright() = card(
        name = "Outlaw Wheelwright",
        cost = "{1}{R}{W}",
        type = "Creature — Dwarf Pilot",
        text = "Whenever this creature becomes tapped, target creature can't block this turn.",
        pt = "3/2",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.12b, 111.4 (the token's name)
    @Test
    fun fugitivesEscape() = card(
        name = "Fugitive's Escape",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target permanent gains indestructible until end of turn. Create a 1/1 colorless Servo artifact creature token. (Effects that say \"destroy\" don't destroy a permanent with indestructible, and if it's a creature, it can't be destroyed by damage.)",
    ) parsesTo abilities(
        spell(
            gains(target("permanent"), Keyword.Indestructible),
            create(creatureToken("Servo", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature))),
            targets = listOf(slot("permanent", permanentFilter)),
        ),
    )

    // CR 507.1, 603.2b, 613.4c
    @Test
    fun rivetquickMechanic() = card(
        name = "Rivetquick Mechanic",
        cost = "{1}{B}{R}",
        type = "Creature — Human Artificer",
        text = "At the beginning of combat on your turn, target artifact creature you control gets +2/+0 until end of turn.",
        pt = "3/3",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 2, 0),
            targets = listOf(slot("creature", and(artifact, creature, you)))),
    )

    // CR 613.1b, 701.26b, 702.10b
    @Test
    fun ropeAndRide() = card(
        name = "Rope and Ride",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Gain control of target creature with power 4 or less until end of turn. Untap that creature. It gains haste until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 4)))),
        ),
    )

    // CR 611.2c, 613.4c, 608.2g
    @Test
    fun madameIrsasExpertise() = card(
        name = "Madame Irsa's Expertise",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            All creatures get -3/-3 until end of turn.
            You may cast a spell with mana value 3 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -3, -3), mayCastFromHand(3)),
    )
}
