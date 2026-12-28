package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 06: renown (CR 702.112) beside other abilities, and abilities that ask whether a creature is or becomes renowned. */
class OriChunk06RenownTest {
    /** "if it's renowned", "as long as this creature is renowned" */
    private val thisIsRenowned = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(Status.Marked(ObjectMark.Renowned)))

    // CR 509.3d (once for each creature blocking it), 509.3e (that creature is the blocker)
    @Test
    fun emberpathNovice() = card(
        name = "Emberpath Novice",
        cost = "{2}{R}",
        type = "Creature — Human Monk",
        pt = "3/1",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            Whenever this creature becomes blocked by a creature, it deals 2 damage to that creature.
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            damage(2, toObjects(Objects.EventObject(EventRole.OtherCombatant)))),
    )

    // CR 702.7, 702.112a
    @Test
    fun ironcrestSergeant() = card(
        name = "Ironcrest Sergeant",
        cost = "{2}{R}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Renown(1),
    )

    // CR 702.20, 702.112a
    @Test
    fun rampartCastellan() = card(
        name = "Rampart Castellan",
        cost = "{1}{G}{W}",
        type = "Creature — Human Knight",
        pt = "2/3",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            Renown 2 (When this creature deals combat damage to a player, if it isn't renowned, put two +1/+1 counters on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Renown(2),
    )

    // CR 603.4 (an intervening "if" about the designation, 702.112b)
    @Test
    fun praetorsLieutenant() = card(
        name = "Praetor's Lieutenant",
        cost = "{W}{W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            First strike
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            Whenever this creature attacks, if it's renowned, other attacking creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Renown(1),
        triggered(attacksSelf, pump(Objects.Each(and(another, attacking, creature, you)), 1, 1), interveningIf = thisIsRenowned),
    )

    // CR 702.10, 702.112a
    @Test
    fun ashfiendElemental() = card(
        name = "Ashfiend Elemental",
        cost = "{3}{R}",
        type = "Creature — Elemental",
        pt = "3/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        Keyword.Renown(1),
    )

    // CR 611.3a, 702.111 (menace), 702.112b
    @Test
    fun goblinFameHunter() = card(
        name = "Goblin Fame Hunter",
        cost = "{R}",
        type = "Creature — Goblin Warrior",
        pt = "1/1",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            As long as this creature is renowned, it has menace. (It can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        static(has(Keyword.Menace), condition = thisIsRenowned),
    )

    // CR 611.3a, 605.1a (the ability it has is a mana ability), 702.112b
    @Test
    fun laudedGrovekeeper() = card(
        name = "Lauded Grovekeeper",
        cost = "{G}",
        type = "Creature — Human Druid",
        pt = "1/1",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            As long as this creature is renowned, it has vigilance and "{T}: Add one mana of any color."
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        static(has(Keyword.Vigilance, activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))), condition = thisIsRenowned),
    )

    // CR 702.112a
    @Test
    fun knightOfTheDustyRoad() = card(
        name = "Knight of the Dusty Road",
        cost = "{2}{W}",
        type = "Creature — Human Knight",
        pt = "3/2",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
    )

    // CR 702.112a, 701.26a (tap)
    @Test
    fun wardensIrregulars() = card(
        name = "Warden's Irregulars",
        cost = "{2}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "4/3",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            {W}{W}: Tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        activated(manaCost("{W}{W}"), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 702.112a, 509.1b
    @Test
    fun borderlandColossus() = card(
        name = "Borderland Colossus",
        cost = "{3}{G}{G}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Renown 6 (When this creature deals combat damage to a player, if it isn't renowned, put six +1/+1 counters on it and it becomes renowned.)
            This creature can't be blocked by more than one creature.
        """,
    ) parsesTo abilities(
        Keyword.Renown(6),
        static(Mechanic.MaximumBlockers(1)),
    )

    // CR 702.2, 702.112a
    @Test
    fun serpentsDisciple() = card(
        name = "Serpent's Disciple",
        cost = "{3}{G}",
        type = "Creature — Centaur Warrior",
        pt = "2/3",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        Keyword.Renown(1),
    )

    // CR 702.112b (becoming renowned is an event), 701.23a
    @Test
    fun armorySeeker() = card(
        name = "Armory Seeker",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            When this creature becomes renowned, you may search your library for an Equipment card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Renown(1),
        triggered(on(EventPattern.GotMark(ObjectMark.Renowned, ObjectFilter.Is(Objects.Self))),
            Step.May(listOf(search(equipment, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), player = Players.You)),
    )

    // CR 702.19, 702.112a
    @Test
    fun bullhideMaulers() = card(
        name = "Bullhide Maulers",
        cost = "{4}{G}",
        type = "Creature — Rhino Soldier",
        pt = "4/4",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            Renown 2 (When this creature deals combat damage to a player, if it isn't renowned, put two +1/+1 counters on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Renown(2),
    )

    // CR 603.4, 702.112b: "that player" is the opponent who cast the spell
    @Test
    fun ragebloodBerserker() = card(
        name = "Rageblood Berserker",
        cost = "{1}{R}{R}",
        type = "Creature — Human Berserker",
        pt = "2/2",
        text = """
            Haste
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
            Whenever an opponent casts a noncreature spell, if this creature is renowned, this creature deals 2 damage to that player.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        Keyword.Renown(1),
        triggered(on(EventPattern.Cast(noncreatureSpell, PlayerFilter.Opponent)), damage(2, Recipients(players = Players.EventPlayer)), interveningIf = thisIsRenowned),
    )

    // CR 702.9, 702.112a
    @Test
    fun steadfastAven() = card(
        name = "Steadfast Aven",
        cost = "{2}{W}",
        type = "Creature — Bird Soldier",
        pt = "1/3",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Renown(1),
    )

    // CR 702.20, 702.112a
    @Test
    fun hallowedFreeblade() = card(
        name = "Hallowed Freeblade",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Renown(1),
    )

    // CR 702.112b: this creature itself too
    @Test
    fun grovemistWardens() = card(
        name = "Grovemist Wardens",
        cost = "{2}{G}",
        type = "Creature — Human Monk",
        pt = "1/3",
        text = """
            Renown 2 (When this creature deals combat damage to a player, if it isn't renowned, put two +1/+1 counters on it and it becomes renowned.)
            Whenever a creature you control becomes renowned, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Renown(2),
        triggered(on(EventPattern.GotMark(ObjectMark.Renowned, creatureYouControl)), draw(1)),
    )

    // CR 702.15, 702.112a
    @Test
    fun battleOracle() = card(
        name = "Battle Oracle",
        cost = "{2}{W}{W}",
        type = "Creature — Human Cleric",
        pt = "3/3",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Renown 1 (When this creature deals combat damage to a player, if it isn't renowned, put a +1/+1 counter on it and it becomes renowned.)
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        Keyword.Renown(1),
    )
}
