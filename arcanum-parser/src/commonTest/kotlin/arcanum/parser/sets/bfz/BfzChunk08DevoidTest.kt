package arcanum.parser.sets.bfz

import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 08: the third part of the devoid cards (CR 702.114): ingest (CR 702.115), cards that look for colorless creatures or spells
 * (CR 105.2c), and devoid spells.
 */
class BfzChunk08DevoidTest {
    /** "Whenever you cast a colorless spell" */
    private val castsColorless: Trigger = youCast(and(colorless, spellFilter))
    /** "Other colorless creatures you control" */
    private val otherColorlessCreatures: Objects = Objects.Each(and(another, colorless, creature, you))

    // CR 702.9, 702.115a
    @Test
    fun mistProwler() = card(
        name = "Mist Prowler",
        cost = "{1}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "1/2",
        text = """
            Devoid (This card has no color.)
            Flying
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        Keyword.Ingest,
    )

    // CR 105.2c, 603.2, 115.4
    @Test
    fun seethingBrood() = card(
        name = "Seething Brood",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            Devoid (This card has no color.)
            Whenever you cast a colorless spell, this enchantment deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(castsColorless, damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 105.2c, 603.2, 701.26b
    @Test
    fun prickleDrone() = card(
        name = "Prickle Drone",
        cost = "{2}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "3/1",
        text = """
            Devoid (This card has no color.)
            {T}: This creature deals 1 damage to each opponent.
            Whenever you cast a colorless spell, untap this creature.
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(tap), damage(1, eachOpponent)),
        triggered(castsColorless, untapIt(Objects.Self)),
    )

    // CR 105.2c, 613.4c
    @Test
    fun wreckageGuide() = card(
        name = "Wreckage Guide",
        cost = "{2}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            Other colorless creatures you control get +1/+0.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
        static(pt(1, 0), affects = otherColorlessCreatures),
    )

    // CR 700.4, 118.12: the draw is what "if you do" asks about
    @Test
    fun flotsamDrone() = card(
        name = "Flotsam Drone",
        cost = "{U}",
        type = "Creature — Eldrazi Drone",
        pt = "1/1",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            When this creature dies, you may draw a card. If you do, discard a card.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
        triggered(diesSelf,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
    )

    // CR 508.5: the player this creature attacks
    @Test
    fun hushedGlider() = card(
        name = "Hushed Glider",
        cost = "{3}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "0/4",
        text = """
            Devoid (This card has no color.)
            Flying
            Whenever this creature attacks, defending player loses 2 life.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(attacksSelf, loseLife(2, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)))),
    )

    // CR 603.6a: "that player" is the land's controller
    @Test
    fun sireOfStillness() = card(
        name = "Sire of Stillness",
        cost = "{4}{U}{B}",
        type = "Creature — Eldrazi",
        pt = "5/7",
        text = """
            Devoid (This card has no color.)
            Whenever a land an opponent controls enters, that player exiles the top two cards of their library and you draw two cards.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(enters(and(land, opponents)),
            move(Objects.LibraryCards(Players.EventPlayer, n(2), fromTop = true), Zone.Exile, postBind = "exiled"),
            draw(2)),
    )

    // CR 509.1b, 602.5b, 701.19a
    @Test
    fun slitherhide() = card(
        name = "Slitherhide",
        cost = "{3}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "4/3",
        text = """
            Devoid (This card has no color.)
            This creature can't block.
            {1}{B}: Regenerate this creature. Activate only if you control another colorless creature.
        """,
    ) parsesTo abilities(
        devoid,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        activated(manaCost("{1}{B}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self))),
            rules = anyTime.copy(condition = Condition.Exists(and(another, colorless, creature, you), atLeast = 1))),
    )

    // CR 613.4c, 702.115a
    @Test
    fun muckCreeper() = card(
        name = "Muck Creeper",
        cost = "{B}",
        type = "Creature — Eldrazi Drone",
        pt = "1/1",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            {2}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
        activated(manaCost("{2}"), pump(Objects.Self, 1, 1)),
    )

    // CR 503.1a, 701.21a: any creature of yours, this one too
    @Test
    fun stiflingHorror() = card(
        name = "Stifling Horror",
        cost = "{2}{B}{B}",
        type = "Creature — Eldrazi",
        pt = "4/3",
        text = """
            Devoid (This card has no color.)
            Flying
            At the beginning of your upkeep, sacrifice a creature.
            Whenever you sacrifice a creature, draw a card.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        triggered(on(EventPattern.Sacrifice(creatureYouControl)), draw(1)),
    )

    // CR 118.12a, 701.6a, 614.1a
    @Test
    fun spellWither() = card(
        name = "Spell Wither",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Counter target spell unless its controller pays {4}. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Pay(manaCost("{4}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", spellFilter)),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        ),
    )

    // CR 611.2c, 105.2c
    @Test
    fun swarmSurfeit() = card(
        name = "Swarm Surfeit",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Creatures you control get +2/+0 until end of turn. Colorless creatures you control also gain first strike until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            pump(Objects.Each(creatureYouControl), 2, 0),
            gains(Objects.Each(and(colorless, creature, you)), Keyword.FirstStrike),
        ),
    )

    // CR 105.2c, 613.4c
    @Test
    fun driftDrone() = card(
        name = "Drift Drone",
        cost = "{1}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "0/5",
        text = """
            Devoid (This card has no color.)
            Other colorless creatures you control get +0/+1.
        """,
    ) parsesTo abilities(
        devoid,
        static(pt(0, 1), affects = otherColorlessCreatures),
    )

    // CR 115.4, 614.1a: only a creature that was dealt the damage
    @Test
    fun touchOfNothing() = card(
        name = "Touch of Nothing",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Touch of Nothing deals 3 damage to any target. If a creature dealt damage this way would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            doing(Effect.DealDamage(toAny, n(3), Objects.Self, postBind = "damaged")),
            exiledInstead(and(ObjectFilter.Is(Objects.Bound("damaged")), creature)),
            targets = listOf(anyTarget),
        ),
    )

    // CR 613.1b, 701.26b, 702.10
    @Test
    fun turnAsideTheMind() = card(
        name = "Turn Aside the Mind",
        cost = "{4}{R}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.114a, 702.19
    @Test
    fun relicOfTheTitan() = card(
        name = "Relic of the Titan",
        cost = "{3}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "3/4",
        text = """
            Devoid (This card has no color.)
            Trample
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Trample,
    )

    // CR 604.3, 208.2
    @Test
    fun foulAmalgam() = card(
        name = "Foul Amalgam",
        cost = "{2}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "*/5",
        text = """
            Devoid (This card has no color.)
            Foul Amalgam's power is equal to the number of colorless creatures you control.
            Trample
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        """,
    ) parsesTo abilities(
        devoid,
        static(Mechanic.SetPowerToughness(count(and(colorless, creature, you)), null), characteristicDefining = true),
        Keyword.Trample,
        Keyword.Ingest,
    )
}
