package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 03: Auras (a bonus while another Aura is attached, a Coward with no colour named, a return attached to the Ninja that entered,
 * umbra armor, snow), entwine (CR 702.42) and Equipment (every creature type, two "up to one" targets, proliferate). Invented names, the real
 * oracle text. */
class Mh1Chunk03EnchantEntwineEquipTest {
    private val aura: ObjectFilter = sub("Aura")
    private val snow: ObjectFilter = ObjectFilter.Super(Supertype.Snow)
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    // CR 303.4, 613.4c, 702.7 (first strike), 702.15 (lifelink): only while an Aura other than this one is attached to the same creature
    @Test
    fun faceOfDivinity() = card(
        name = "Visage of Grace",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2.
            As long as another Aura is attached to enchanted creature, it has first strike and lifelink.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), affects = enchanted),
        static(has(Keyword.FirstStrike, Keyword.Lifelink), affects = enchanted,
            condition = Condition.Compare(Value.Count(Objects.AttachmentsOf(enchanted, and(another, aura))), Comparison.AtLeast, n(1))),
    )

    // CR 613.1d, 205.1a (a creature type replacing the others, supertypes kept), 613.4b (base 0/1), 105.3 (no colour named: colours stay)
    @Test
    fun reprobation() = card(
        name = "Reproving Brand",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature loses all abilities and is a Coward creature with base power and toughness 0/1. (It keeps all supertypes but loses all other types and creature types.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(
            Mechanic.LoseAbilities(),
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Coward"))), replaceTypes = true, replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(0), n(1)),
            affects = enchanted,
        ),
    )

    // CR 113.6m (works from the graveyard), 303.4f (put onto the battlefield attached, not cast: no target), 603.2
    @Test
    fun smokeShroud() = card(
        name = "Veil of Drifting Smoke",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has flying.
            When a Ninja you control enters, you may return this card from your graveyard to the battlefield attached to that creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Flying), affects = enchanted),
        triggered(enters(and(sub("Ninja"), you)),
            Step.May(listOf(doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, attachedTo = Recipients(objects = Objects.EventObject(EventRole.After)))))), Players.You),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 510.1c (toughness assigns the damage), 702.89a (umbra armor)
    @Test
    fun treefolkUmbra() = card(
        name = "Barkhide Umbra",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +0/+2 and assigns combat damage equal to its toughness rather than its power.
            Umbra armor (If enchanted creature would be destroyed, instead remove all damage from it and destroy this Aura.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(0, 2), Mechanic.AssignsDamageByToughness, affects = enchanted),
        Keyword.UmbraArmor,
    )

    // CR 303.4a (enchant snow land you control), 610.3 (exiled until this Aura leaves)
    @Test
    fun onThinIce() = card(
        name = "Brittle Frost Trap",
        cost = "{W}",
        type = "Snow Enchantment — Aura",
        text = """
            Enchant snow land you control
            When this Aura enters, exile target creature an opponent controls until this Aura leaves the battlefield.
        """,
    ) parsesTo abilities(
        enchant(and(snow, land, you)),
        triggered(entersSelf, doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 613.1f (a granted activated ability), 122.1 (a -1/-1 counter)
    @Test
    fun sadisticObsession() = card(
        name = "Cruel Fixation",
        cost = "{3}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "{B}, {T}: Put a -1/-1 counter on target creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(activated(cost(mana("{B}"), tap), counters(target("creature"), 1, CounterKind.PowerToughness(-1, -1)),
            targets = listOf(slot("creature", creature)))), affects = enchanted),
    )

    // CR 603.10a (looks back: the enchanted creature dies), 701.40a (manifest the top card of your library)
    @Test
    fun soulStrikeTechnique() = card(
        name = "Spirit-Palm Form",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1 and has vigilance.
            When enchanted creature dies, manifest the top card of your library. (Put it onto the battlefield face down as a 2/2 creature. Turn it face up any time for its mana cost if it's a creature card.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), has(Keyword.Vigilance), affects = enchanted),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            doing(Effect.Action(KeywordAction.Manifest(n(1))))),
    )

    // CR 613.1f (a granted ability), 111.1 (a token)
    @Test
    fun squirrelNest() = card(
        name = "Acorn Hollow Grove",
        cost = "{1}{G}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land has "{T}: Create a 1/1 green Squirrel creature token."
        """,
    ) parsesTo abilities(
        enchant(land),
        static(has(activated(cost(tap), create(creatureToken("Squirrel", listOf(Color.Green), 1, 1)))), affects = enchanted),
    )

    // CR 502.3 (doesn't untap), only while you control a snow permanent other than this Aura
    @Test
    fun wintersRest() = card(
        name = "Frostbound Slumber",
        cost = "{1}{U}",
        type = "Snow Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            As long as you control another snow permanent, enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted, condition = Condition.Exists(and(another, snow, permanentFilter, you), atLeast = 1)),
    )

    // CR 700.2 (choose two), 702.42a (entwine: all four), 701.21a (each opponent sacrifices), 404.1 (opponents' graveyards)
    @Test
    fun kayasGuile() = card(
        name = "Wraithbinder's Ruse",
        cost = "{1}{W}{B}",
        type = "Instant",
        text = """
            Choose two —
            • Each opponent sacrifices a creature of their choice.
            • Exile all opponents' graveyards.
            • Create a 1/1 white and black Spirit creature token with flying.
            • You gain 4 life.
            Entwine {3} (Choose all if you pay the entwine cost.)
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(min = 2, max = 2, options = arrayOf(
            mode(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", steps = listOf(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Bound("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
            mode(doing(Effect.Move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Destination(Zone.Exile)))),
            mode(create(creatureToken("Spirit", listOf(Color.White, Color.Black), 1, 1, abilities = listOf(Keyword.Flying)))),
            mode(gainLife(4)),
        )))),
        Keyword.Entwine(manaCost("{3}")),
    )

    // CR 613.4c (-6/-0), 613.4d (switching power and toughness), 702.42a (entwine)
    @Test
    fun twistedReflection() = card(
        name = "Warped Mirror Image",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature gets -6/-0 until end of turn.
            • Switch target creature's power and toughness until end of turn.
            Entwine {B} (Choose both if you pay the entwine cost.)
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(target("creature"), -6, 0), targets = listOf(slot("creature", creature))),
            mode(untilEndOfTurn(target("creature"), Mechanic.SwitchPowerToughness), targets = listOf(slot("creature", creature))),
        ),
        Keyword.Entwine(manaCost("{B}")),
    )

    // CR 111.1 (three tokens), 613.4c and 702.10 (haste) for creatures you control, 702.42a (entwine)
    @Test
    fun goblinWarParty() = card(
        name = "Goblin Raid Muster",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Choose one —
            • Create three 1/1 red Goblin creature tokens.
            • Creatures you control get +1/+1 and gain haste until end of turn.
            Entwine {2}{R} (Choose both if you pay the entwine cost.)
        """,
    ) parsesTo abilities(
        modal(
            mode(create(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(3))),
            mode(pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Haste))),
        ),
        Keyword.Entwine(manaCost("{2}{R}")),
    )

    // CR 205.3m (every creature type), 613.1d, 613.4c; 702.6a (equip)
    @Test
    fun amorphousAxe() = card(
        name = "Shapeless Hatchet",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +3/+0 and is every creature type.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(3, 0), Mechanic.AllCreatureTypes, affects = equippedCreature),
        equip("{3}"),
    )

    // CR 702.16 (protection from black and from red), 115.1d and 701.8a (two "up to one" targets destroyed at once)
    @Test
    fun swordOfSinewAndSteel() = card(
        name = "Blade of Bone and Iron",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2 and has protection from black and from red.
            Whenever equipped creature deals combat damage to a player, destroy up to one target planeswalker and up to one target artifact.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(2, 2), has(Keyword.Protection(ObjectFilter.OfColor(Color.Black)), Keyword.Protection(ObjectFilter.OfColor(Color.Red))), affects = equippedCreature),
        triggered(
            on(EventPattern.Damage(source = ObjectFilter.Is(equippedCreature), to = RecipientFilter(players = PlayerFilter.Any), combat = true)),
            destroy(Objects.Union(listOf(target("planeswalker"), target("artifact")))),
            targets = listOf(slot("planeswalker", planeswalker, min = 0), slot("artifact", artifact, min = 0)),
        ),
        equip("{2}"),
    )

    // CR 702.16 (protection from white and from blue), 701.34a (proliferate after the counter)
    @Test
    fun swordOfTruthAndJustice() = card(
        name = "Blade of Honor and Law",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2 and has protection from white and from blue.
            Whenever equipped creature deals combat damage to a player, put a +1/+1 counter on a creature you control, then proliferate. (Choose any number of permanents and/or players, then give each another counter of each kind already there.)
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(2, 2), has(Keyword.Protection(ObjectFilter.OfColor(Color.White)), Keyword.Protection(ObjectFilter.OfColor(Color.Blue))), affects = equippedCreature),
        triggered(
            on(EventPattern.Damage(source = ObjectFilter.Is(equippedCreature), to = RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen")),
            doing(Effect.Action(KeywordAction.Proliferate)),
        ),
        equip("{2}"),
    )
}
