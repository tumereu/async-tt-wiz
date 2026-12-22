package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class ZnrChunk04AurasEquipmentFightScryTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val notYours: ObjectFilter = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val kickedSpell: ObjectFilter = ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)
    private val opponentHasEightInGraveyard = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
        and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 8)))), atLeast = 1)

    /** "When this Equipment enters, attach it to target creature you control." (CR 603.2, 701.3a) */
    private val attachOnEnter: Ability = triggered(entersSelf, doing(Effect.Attach(Objects.Self, Recipients(target("creature")))),
        targets = listOf(slot("creature", creatureYouControl)))
    private val fight: Mode = mode(doing(Effect.Fight(target("creature"), target("second creature"))),
        targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))))

    // CR 303.4 (Aura); 613.1d (layer 4: no land type, so no intrinsic mana ability, CR 305.6), 613.1f (layer 6: the granted abilities are
    // added after the loss), 119.4 (paying life), 106.1b
    @Test
    fun lithoformBlight() = card(
        name = "Hollowstone Rot",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, draw a card.
            Enchanted land loses all land types and abilities and has "{T}: Add {C}" and "{T}, Pay 1 life: Add one mana of any color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, draw(1)),
        static(
            Mechanic.LoseAllLandTypes,
            Mechanic.LoseAbilities(),
            has(
                tapForColorless,
                activated(cost(tap, CostPart.PayLife(n(1))), add(ManaKind.Choose(n(1)))),
            ),
            affects = enchanted,
        ),
    )

    // CR 702.33a, d (kicked: an intervening if, CR 603.4), 502.3
    @Test
    fun bubbleSnare() = card(
        name = "Froth Trap",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
            Enchant creature
            When this Aura enters, if it was kicked, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        kicker("{2}{U}"),
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted), interveningIf = kicked),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 702.5a (one list of what it can enchant), 508.1c, 509.1a, 602.5 (no activated abilities: loyalty and mana abilities too)
    @Test
    fun nahirisBinding() = card(
        name = "Stonewright's Shackle",
        cost = "{1}{W}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature or planeswalker
            Enchanted permanent can't attack or block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        enchant(or(creature, planeswalker)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 205.1b (still a land), 613.1d-f, 613.4b; 603.6c, 603.10a (a leaves trigger looks back), 400.7 (the land card in the graveyard)
    @Test
    fun nissasZendikon() = card(
        name = "Rootwake Rousing",
        cost = "{3}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land is a 4/4 Elemental creature with reach and haste. It's still a land.
            When enchanted land dies, return that card to its owner's hand.
        """,
    ) parsesTo abilities(
        enchant(land),
        static(Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
            Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Reach, Keyword.Haste), affects = enchanted),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard)),
            move(Objects.EventObject(EventRole.After), Zone.Hand)),
    )

    // CR 700.8a-b (party), 613.4c; 702.110a (menace), 702.6a (equip)
    @Test
    fun ravagersMace() = card(
        name = "Plunderer's Flail",
        cost = "{1}{B}{R}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +1/+0 for each creature in your party and has menace. $partyReminder
            Equip {2}{B}{R}
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(Mechanic.ModifyPowerToughness(party, n(0)), has(Keyword.Menace), affects = equippedCreature),
        equip("{2}{B}{R}"),
    )

    // CR 611.3a: one static while the equipped creature isn't a Warrior, the other while it is (+2/+1 instead, not as well); 702.6a
    @Test
    fun relicAxe() = card(
        name = "Ruin Hatchet",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +1/+1. If it's a Warrior, it gets +2/+1 instead.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(pt(1, 1), affects = equippedCreature, condition = Condition.Not(Condition.ObjectMatches(equippedCreature, sub("Warrior")))),
        static(pt(2, 1), affects = equippedCreature, condition = Condition.ObjectMatches(equippedCreature, sub("Warrior"))),
        equip("{2}"),
    )

    // CR 603.2, 701.3a, 702.9a (flying), 702.6a
    @Test
    fun cliffhavenKitesail() = card(
        name = "Crag Gliderwing",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature has flying.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(has(Keyword.Flying), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 613.4c, 702.9a, 702.7b (first strike; the reminder text after the period isn't rules text), 702.6a
    @Test
    fun maulOfTheSkyclaves() = card(
        name = "Hammer of the Cloudspires",
        cost = "{2}{W}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +2/+2 and has flying and first strike.(It deals combat damage before creatures without first strike.)
            Equip {2}{W}{W}
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(pt(2, 2), has(Keyword.Flying, Keyword.FirstStrike), affects = equippedCreature),
        equip("{2}{W}{W}"),
    )

    // CR 611.3a: +1/+0 while no opponent has eight or more cards in their graveyard, +3/+1 instead while one does (any opponent, CR 102.2)
    @Test
    fun mindCarver() = card(
        name = "Thought Gouger",
        cost = "{B}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +1/+0. It gets +3/+1 instead as long as an opponent has eight or more cards in their graveyard.
            Equip {2}{B}
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(pt(1, 0), affects = equippedCreature, condition = Condition.Not(opponentHasEightInGraveyard)),
        static(pt(3, 1), affects = equippedCreature, condition = opponentHasEightInGraveyard),
        equip("{2}{B}"),
    )

    // CR 613.4c, 702.6a
    @Test
    fun scavengedBlade() = card(
        name = "Salvaged Cutlass",
        cost = "{1}{R}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +2/+0.
            Equip {2}{R} ({2}{R}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(pt(2, 0), affects = equippedCreature),
        equip("{2}{R}"),
    )

    // CR 207.2c (Landfall), 603.2, 611.2c (the equipped creature as the trigger resolves); 702.6a: Equip is activated only as a sorcery by
    // the keyword itself (audit (unsure) on the missing sorcery-speed restriction: a false alarm, the engine scenario plays it)
    @Test
    fun skyclavePickAxe() = card(
        name = "Cloudspire Mattock",
        cost = "{G}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Landfall — Whenever a land you control enters, equipped creature gets +2/+2 until end of turn.
            Equip {2}{G} ({2}{G}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        attachOnEnter,
        triggered(landfall, pump(equippedCreature, 2, 2), abilityWord = "Landfall"),
        equip("{2}{G}"),
    )

    // CR 613.4c, 702.6a
    @Test
    fun utilityKnife() = card(
        name = "Handy Shiv",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +1/+1.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        attachOnEnter,
        static(pt(1, 1), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 702.33d, 700.2 (kicked: any number of the modes, at least one); 107.3c, 608.2h ("they": the target player, their creatures as it
    // resolves); 701.14a (fight)
    @Test
    fun inscriptionOfAbundance() = card(
        name = "Glyph of Plenty",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Kicker {2}{G}
            Choose one. If this spell was kicked, choose any number instead.
            • Put two +1/+1 counters on target creature.
            • Target player gains X life, where X is the greatest power among creatures they control.
            • Target creature you control fights target creature you don't control.
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"),
        Ability.Spell(Instructions(modes = Modes(
            options = listOf(
                mode(counters(target("creature"), 2), targets = listOf(slot("creature", creature))),
                mode(doing(Effect.GainLife(Players.Target("player"),
                    Value.Of(NumericProperty.Power, Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))),
                        Combine.Greatest))), targets = listOf(targetPlayer)),
                fight,
            ),
            min = 1,
            max = 1,
            maxIf = kicked,
            maxIfCount = 3,
            upToMaxIf = true,
            chooser = Players.You,
            minIfCount = 0,
        ))),
    )

    // CR 712.8a (modal double-faced card: each face its own characteristics), 701.14a (fight), 305.1 (play the land face), 614.1c
    @Test
    fun khalniAmbush() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Vinelash Ambush",
            cost = "{2}{G}",
            type = "Instant",
            text = "Target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)",
        ) to abilities(
            spell(*fight.instructions.steps.toTypedArray(), targets = fight.instructions.targets),
        ),
        card(
            name = "Vinelash Thicket",
            cost = null,
            type = "Land",
            text = """
                This land enters tapped.
                {T}: Add {G}.
            """,
        ) to abilities(
            entersTapped,
            activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}")!!))),
        ),
    )

    // CR 118.12a (unless its controller pays), 608.2c (the condition as it resolves: if it holds, the spell is countered with no payment
    // offered), 701.22a (scry), 102.2 (any opponent)
    @Test
    fun anticognition() = card(
        name = "Thoughtsnuff",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target creature or planeswalker spell unless its controller pays {2}. If an opponent has eight or more cards in their graveyard, instead counter that spell, then scry 2.",
    ) parsesTo abilities(
        spell(
            ifThen(opponentHasEightInGraveyard,
                doing(Effect.Counter(target("spell"))),
                scry(2),
                otherwise = listOf(
                    Step.Pay(manaCost("{2}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                    ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
                )),
            targets = listOf(slot("spell", and(or(creature, planeswalker), spellFilter))),
        ),
    )

    // CR 700.8a-b (the number of creatures in your party, as the trigger resolves, CR 608.2h), 701.22a
    @Test
    fun cascadeSeer() = card(
        name = "Tumbling Seer",
        cost = "{3}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "3/3",
        text = "When this creature enters, scry X, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Scry(Players.You, party))),
    )

    // CR 702.33d (a kicked spell), 601.2i (cast), 701.22a
    @Test
    fun merfolkFalconer() = card(
        name = "Merfolk Hawkkeeper",
        cost = "{3}{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "4/4",
        text = """
            Flying
            Whenever you cast a kicked spell, scry 2.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(kickedSpell), scry(2)),
    )

    // CR 613.4c, 701.22a
    @Test
    fun inordinateRage() = card(
        name = "Seething Frenzy",
        cost = "{1}{R}",
        type = "Instant",
        text = "Target creature gets +3/+2 until end of turn. Scry 1.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 2), scry(1), targets = listOf(slot("creature", creature))),
    )
}
