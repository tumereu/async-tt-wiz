package arcanum.parser.sets.afr

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 13: venture into the dungeon (CR 701.49), part 2. The test cards are invented: new names, the real cards' exact oracle text.
 */
class AfrChunk13VentureTest {
    private val isSelf: ObjectFilter = ObjectFilter.Is(Objects.Self)


    // CR 122.1 (+1/+1 counter), 702.10 (haste), 509.1b ("can't be blocked by Walls"), 701.49a
    @Test
    fun kickInTheWindow() = card(
        name = "Kick in the Window",
        cost = "{R}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on target creature. That creature gains haste until end of turn and can't be blocked by Walls this turn. Venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            untilEndOfTurn(target("creature"), Mechanic.GainAbilities(listOf(Keyword.Haste)), Mechanic.CantBeBlockedBy(sub("Wall"))),
            venture,
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 603.2 (one trigger for two events), 701.49a; CR 611.3 ("as long as you've completed a dungeon", CR 309.7)
    @Test
    fun nadirSelflessKnight() = card(
        name = "Nadir, Selfless Knight",
        cost = "{2}{W}",
        type = "Legendary Creature — Dragon Knight",
        pt = "3/3",
        text = """
            Vigilance
            Whenever Nadir enters or attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
            Other creatures you control get +1/+1 as long as you've completed a dungeon.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersOrAttacksSelf, venture),
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you)), condition = completedADungeon),
    )

    // CR 508.1m (attack trigger), 701.49a
    @Test
    fun planarWingmate() = card(
        name = "Planar Wingmate",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(Keyword.Flying, triggered(attacksSelf, venture))

    // CR 602.2b, 701.26a, 118.3: the tapped creature is another untapped creature you control (the cost's choice takes only untapped
    // creatures of the activator, never the source); CR 602.5d. Audit (incorrect): false alarm, "untapped" and "you control" are
    // the cost choice's own rule, as for the stairwell land of chunk 01
    @Test
    fun rangersFalcon() = card(
        name = "Ranger's Falcon",
        cost = "{W}",
        type = "Creature — Bird",
        pt = "1/1",
        text = """
            Flying
            {3}, {T}, Tap another untapped creature you control: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{3}"), tap, CostPart.TapObjects(CostObjects.Choose(and(another, creature), count = n(1)))), venture, rules = asSorcery),
    )

    // CR 602.5d, 701.49a
    @Test
    fun hiddenDoor() = card(
        name = "Hidden Door",
        cost = "{U}",
        type = "Artifact Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            {4}{U}: Venture into the dungeon. Activate only as a sorcery. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(Keyword.Defender, activated(cost(mana("{4}{U}")), venture, rules = asSorcery))

    // CR 510.2, 603.2, 701.49a
    @Test
    fun shortcutFinder() = card(
        name = "Shortcut Finder",
        cost = "{3}{U}",
        type = "Creature — Human Rogue",
        pt = "2/5",
        text = "Whenever this creature deals combat damage to a player, venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(triggered(combatDamageToAPlayer, venture))

    // CR 702.2 (deathtouch), 702.7 (first strike), 611.3 ("during your turn"), 508.1m, 701.49a
    @Test
    fun triumphantAdventuress() = card(
        name = "Triumphant Adventuress",
        cost = "{W}{B}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = """
            Deathtouch
            During your turn, this creature has first strike.
            Whenever this creature attacks, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
        triggered(attacksSelf, venture),
    )

    // CR 702.21a (ward), 603.2, 603.2c (once each turn), 309.7 ("complete a dungeon" event), 111.1 (Wolf token)
    @Test
    fun varisOfTheWilds() = card(
        name = "Varis of the Wilds",
        cost = "{1}{G}{G}",
        type = "Legendary Creature — Human Elf Ranger",
        pt = "3/3",
        text = """
            Reach, ward {1}
            Whenever you cast a creature or planeswalker spell, venture into the dungeon. This ability triggers only once each turn. (To venture into the dungeon, enter the first room or advance to the next room.)
            Whenever you complete a dungeon, create a 2/2 green Wolf creature token.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Ward(manaCost("{1}")),
        triggered(youCast(or(creature, ObjectFilter.Type(CardType.Planeswalker))), venture, perTurn = 1),
        triggered(on(EventPattern.CompletesDungeon(PlayerFilter.You)), create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
    )

    // CR 603.2, 701.49a
    @Test
    fun veteranTrapfinder() = card(
        name = "Veteran Trapfinder",
        cost = "{3}{W}",
        type = "Creature — Human Warrior",
        pt = "3/4",
        text = "When this creature enters, venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(triggered(entersSelf, venture))

    // CR 702.2 (deathtouch), 510.2, 701.49a
    @Test
    fun yuanTiFangEdge() = card(
        name = "Yuan-Ti Fang-Edge",
        cost = "{2}{B}",
        type = "Creature — Snake Rogue",
        pt = "2/2",
        text = """
            Deathtouch
            Whenever this creature deals combat damage to a player, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(Keyword.Deathtouch, triggered(combatDamageToAPlayer, venture))

    // CR 506.5 (attacking alone), 509.1b, 510.2, 701.49a
    @Test
    fun yuanTiMalaise() = card(
        name = "Yuan-Ti Malaise",
        cost = "{1}{U}",
        type = "Creature — Snake Rogue",
        pt = "2/1",
        text = """
            This creature can't be blocked as long as it's attacking alone.
            Whenever this creature deals combat damage to a player, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.AttackingAlone)),
        triggered(combatDamageToAPlayer, venture),
    )

    // CR 120.3 ("is dealt damage": all damage from one event is one occurrence), 603.2, 701.49a
    @Test
    fun zaltoOfTheEmbers() = card(
        name = "Zalto of the Embers",
        cost = "{3}{R}{R}",
        type = "Legendary Creature — Giant Barbarian",
        pt = "7/3",
        text = """
            Trample
            Whenever Zalto is dealt damage, venture into the dungeon. (Enter the first room or advance to the next room.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = isSelf), per = DamageOccurrence.Recipient)), venture),
    )

    // CR 603.4 (intervening "if"), 603.2 (end step trigger), 701.49a
    @Test
    fun zombieBruiser() = card(
        name = "Zombie Bruiser",
        cost = "{3}{B}{B}",
        type = "Creature — Zombie Ogre",
        pt = "3/5",
        text = "At the beginning of your end step, if a creature died this turn, venture into the dungeon. (Enter the first room or advance to the next room.)",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), venture,
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )
}
