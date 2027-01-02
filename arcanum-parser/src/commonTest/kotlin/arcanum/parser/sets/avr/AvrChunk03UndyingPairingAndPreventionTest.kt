package arcanum.parser.sets.avr

import arcanum.api.Affected
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * Avacyn Restored chunk 03a: undying (CR 702.93), "paired with" outside soulbond (CR 702.95b), half of the damage prevented and the top card cast or put
 * on the bottom. Invented names, with the oracle text of Treacherous Pit-Dweller, Butcher Ghoul, Demonlord of Ashmouth, Evernight Shade, Hound of
 * Griselbrand, Howlgeist, Gisela, Blade of Goldnight, Descendants' Path, Joint Assault and Flowering Lumberknot.
 */
class AvrChunk03UndyingPairingAndPreventionTest {
    private val undyingLine = "Undying (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)"
    private val permanentYouControl = and(permanentFilter, you)

    // CR 603.6a (only from a graveyard), 603.3a, 613.1b: the permanent itself, for good
    @Test
    fun treacherousPitDweller() = card(
        name = "Pitbound Turncoat",
        cost = "{B}{B}",
        type = "Creature — Demon",
        pt = "4/3",
        text = """
            When this creature enters from a graveyard, target opponent gains control of it.
            $undyingLine
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Graveyard, to = Zone.Battlefield)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Target("opponent"))), Affected.Objects(Objects.Self), Duration.Indefinitely)),
            targets = listOf(targetOpponent)),
        Keyword.Undying,
    )

    // CR 702.93a
    @Test
    fun butcherGhoul() = card(
        name = "Cleaver Ghoul",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = undyingLine,
    ) parsesTo abilities(Keyword.Undying)

    // CR 118.12, 701.21a: "unless you sacrifice another creature" is a choice made as it resolves
    @Test
    fun demonlordOfAshmouth() = card(
        name = "Tyrant of Cinder Maw",
        cost = "{2}{B}{B}",
        type = "Creature — Demon",
        pt = "5/4",
        text = """
            Flying
            When this creature enters, exile it unless you sacrifice another creature.
            $undyingLine
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(
            Step.Pay(cost(sacrificeA(and(another, creature))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled")),
        ),
        Keyword.Undying,
    )

    // CR 613.4c, 702.93a
    @Test
    fun evernightShade() = card(
        name = "Gloamwood Shade",
        cost = "{3}{B}",
        type = "Creature — Shade",
        pt = "1/1",
        text = """
            {B}: This creature gets +1/+1 until end of turn.
            $undyingLine
        """,
    ) parsesTo abilities(
        activated(manaCost("{B}"), pump(Objects.Self, 1, 1)),
        Keyword.Undying,
    )

    // CR 702.4, 702.93a
    @Test
    fun houndOfGriselbrand() = card(
        name = "Twin-Fanged Hellhound",
        cost = "{2}{R}{R}",
        type = "Creature — Elemental Dog",
        pt = "2/2",
        text = """
            Double strike
            $undyingLine
        """,
    ) parsesTo abilities(Keyword.DoubleStrike, Keyword.Undying)

    // CR 509.1b: its power as blockers are declared
    @Test
    fun howlgeist() = card(
        name = "Moonlit Howlspirit",
        cost = "{5}{G}",
        type = "Creature — Spirit Wolf",
        pt = "4/2",
        text = """
            Creatures with power less than this creature's power can't block it.
            $undyingLine
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.Power(Comparison.Less, power(Objects.Self))))),
        Keyword.Undying,
    )

    // CR 614.1a, 701.10g (any source's damage to an opponent or their permanent, doubled); CR 615.1a, 615.10, 107.1a (half of each damage event, rounded up)
    @Test
    fun giselaBladeOfGoldnight() = card(
        name = "Serah, Edge of Sunrise",
        cost = "{4}{R}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "5/5",
        text = """
            Flying, first strike
            If a source would deal damage to an opponent or a permanent an opponent controls, that source deals double that damage to that player or permanent instead.
            If a source would deal damage to you or a permanent you control, prevent half that damage, rounded up.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.FirstStrike,
        static(Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(permanentFilter, opponents), players = PlayerFilter.Opponent)),
            modify = listOf(Modification.MultiplyAmount(2)))),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = permanentYouControl, players = PlayerFilter.You)),
            each = Value.Half(Value.EventAmount, roundUp = true))),
    )

    // CR 701.20a, 205.3m (shared creature types as it resolves, CR 608.2h), 608.2g, 118.9; CR 608.2c: "If you don't cast it" is every case it isn't cast:
    // not such a card, declined or impossible
    @Test
    fun descendantsPath() = card(
        name = "Lineage Trail",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, reveal the top card of your library. If it's a creature card that shares a creature type with a creature you control, you may cast it without paying its mana cost. If you don't cast it, put it on the bottom of your library.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), and(creature, ObjectFilter.Shares(SharedQuality.CreatureType, Objects.Each(creatureYouControl)))),
                Step.Pay(steps = listOf(doing(Effect.Cast(Objects.Bound("revealed"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), payer = Players.You, bind = "cast"),
                ifThen(Condition.Not(Condition.Did("cast")), move(Objects.Bound("revealed"), Zone.Library, position = -1)),
                otherwise = listOf(move(Objects.Bound("revealed"), Zone.Library, position = -1)))),
    )

    // CR 702.95b, 608.2h: the creature the target is paired with as this resolves, which isn't a target (CR 115.10a)
    @Test
    fun jointAssault() = card(
        name = "Paired Offensive",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. If it's paired with a creature, that creature also gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Paired), pump(Objects.PairedWith(target("creature")), 2, 2)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 508.1c, 509.1b, 702.95b: about what the creature it is paired with has now
    @Test
    fun floweringLumberknot() = card(
        name = "Blooming Knotwood",
        cost = "{3}{G}",
        type = "Creature — Treefolk",
        pt = "5/5",
        text = "This creature can't attack or block unless it's paired with a creature with soulbond.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any),
            condition = Condition.Not(Condition.ObjectMatches(Objects.PairedWith(Objects.Self), and(creature, kw(Keyword.Soulbond.kind))))),
    )
}
