package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 04: Equipment (Equip), the Equipment that come with a creature, and the God Equipment halves. */
class KhmChunk04EquipTest {
    private val attachedAura: ObjectFilter = ObjectFilter.Attached(attachments = sub("Aura"))
    private val attachedEquipment: ObjectFilter = ObjectFilter.Attached(attachments = equipment)

    // CR 702.4 (double strike), 303.4, 301.5: creatures that have an Aura or Equipment attached; CR 701.3b: attach target to target
    // CR 400.7: the card in the graveyard is a new object, the one returned
    @Test
    fun hallbarGodOfBattle() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Hallbar, God of Battle",
            cost = "{2}{W}{W}",
            type = "Legendary Creature — God",
            text = """
                Creatures you control that are enchanted or equipped have double strike.
                At the beginning of each combat, you may attach target Aura or Equipment attached to a creature you control to target creature you control.
            """,
            pt = "4/4",
        ) to abilities(
            static(has(Keyword.DoubleStrike), affects = Objects.Each(and(creatureYouControl, or(attachedAura, attachedEquipment)))),
            triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any),
                Step.May(listOf(doing(Effect.Attach(target("Aura or Equipment"), toObjects(target("creature"))))), Players.You),
                targets = listOf(
                    slot("Aura or Equipment", and(or(sub("Aura"), equipment), ObjectFilter.Attached(to = Objects.Each(creatureYouControl)))),
                    slot("creature", creatureYouControl))),
        ),
        card(
            name = "Sword of the Hallbar",
            cost = "{1}{W}",
            type = "Legendary Artifact — Equipment",
            text = """
                Equipped creature gets +2/+0 and has vigilance.
                Whenever equipped creature dies, return it to its owner's hand.
                Equip {1}{W}
            """,
        ) to abilities(
            static(pt(2, 0), has(Keyword.Vigilance), affects = equippedCreature),
            triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(equippedCreature), from = Zone.Battlefield, to = Zone.Graveyard)),
                move(Objects.EventObject(EventRole.After), Zone.Hand)),
            equip("{1}{W}"),
        ),
    )

    // CR 701.3a, 303.4: put onto the battlefield attached to this Equipment; CR 701.23, 701.24: the shuffle only if the library was searched
    @Test
    fun runedCrownLike() = card(
        name = "Runed Diadem",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, you may search your library, hand, and/or graveyard for a Rune card and put it onto the battlefield attached to this Equipment. If you search your library this way, shuffle.
            Equipped creature gets +1/+1.
            Equip {2}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            Step.Do(Effect.Search(Players.You, sub("Rune"), max = n(1), zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found",
                searcher = Players.You, zonesChosen = true)),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, attachedTo = toObjects(Objects.Self)))),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
        static(pt(1, 1), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 701.23, 701.3, 113.10, 613.1f: a granted activated ability (its cost unattaches the Equipment, its text names the Equipment);
    // 613.4c: +3/+0 only while the equipped creature is legendary; 120.4a: excess noncombat damage, the excess goes to any other target
    @Test
    fun toralfLike() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Torgrim, God of Fury",
            cost = "{2}{R}{R}",
            type = "Legendary Creature — God",
            text = """
                Trample
                Whenever a creature or planeswalker an opponent controls is dealt excess noncombat damage, Torgrim deals damage equal to the excess to any target other than that permanent.
            """,
            pt = "5/4",
        ) to abilities(
            Keyword.Trample,
            triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)),
                combat = false, excess = true, per = DamageOccurrence.Recipient)),
                damage(Value.EventAmount, toAny),
                targets = listOf(TargetSlot("any", TargetKind.Either(and(or(creature, ObjectFilter.Type(CardType.Planeswalker), ObjectFilter.Type(CardType.Battle)),
                    not(ObjectFilter.Is(Objects.EventObject(EventRole.Object)))), PlayerFilter.Any), min = n(1), max = n(1)))),
        ),
        card(
            name = "Torgrim's Hammer",
            cost = "{1}{R}",
            type = "Legendary Artifact — Equipment",
            text = """
                Equipped creature has "{1}{R}, {T}, Unattach Torgrim's Hammer: It deals 3 damage to any target. Return Torgrim's Hammer to its owner's hand."
                Equipped creature gets +3/+0 as long as it's legendary.
                Equip {1}{R}
            """,
        ) to abilities(
            static(has(activated(cost(mana("{1}{R}"), tap, CostPart.Action(KeywordAction.Unattach(Objects.Granter))),
                damage(3, toAny), move(Objects.Granter, Zone.Hand), targets = listOf(anyTarget))), affects = equippedCreature),
            static(pt(3, 0), affects = equippedCreature, condition = Condition.ObjectMatches(equippedCreature, legendary)),
            equip("{1}{R}"),
        ),
    )

    // CR 613.4c: a count of Dwarves, Equipment and Vehicles you control (all of them, this Equipment too)
    @Test
    fun beardedAxeLike() = card(
        name = "Bristled Axe",
        cost = "{2}{R}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 for each Dwarf, Equipment, and/or Vehicle you control.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(or(sub("Dwarf"), equipment, vehicle), you)), count(and(or(sub("Dwarf"), equipment, vehicle), you))),
            affects = equippedCreature),
        equip("{2}"),
    )

    // CR 608.2c, 701.3a: pay as it resolves; if it was paid, create the token and attach this Equipment to it
    private fun enterPayToken(name: String, cost: String, payment: String, token: TokenSpec, effect: String, equipCost: String, vararg mechanics: Mechanic, tokenText: String) = card(
        name = name,
        cost = cost,
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, you may pay $payment. If you do, create $tokenText, then attach this Equipment to it.
            Equipped creature $effect.
            Equip $equipCost
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Pay(manaCost(payment), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), create(token, bind = "token"), doing(Effect.Attach(Objects.Self, toObjects(Objects.Bound("token")))))),
        static(*mechanics, affects = equippedCreature),
        equip(equipCost),
    )

    // CR 111.4: a creature token the Equipment brings; CR 613.4c: +2/+2 and menace
    @Test
    fun draugrHelmLike() = enterPayToken("Draugr Cowl", "{1}{B}", "{2}{B}", creatureToken("Zombie Berserker", listOf(Color.Black), 2, 2),
        "gets +2/+2 and has menace", "{4}", pt(2, 2), has(Keyword.Menace), tokenText = "a 2/2 black Zombie Berserker creature token")

    @Test
    fun dwarvenHammerLike() = enterPayToken("Dwarven Mallet", "{2}{R}", "{2}", creatureToken("Dwarf Berserker", listOf(Color.Red), 2, 1),
        "gets +3/+0 and has trample", "{3}", pt(3, 0), has(Keyword.Trample), tokenText = "a 2/1 red Dwarf Berserker creature token")

    @Test
    fun elvenBowLike() = enterPayToken("Elven Longbow", "{G}", "{2}", creatureToken("Elf Warrior", listOf(Color.Green), 1, 1),
        "gets +1/+2 and has reach", "{3}", pt(1, 2), has(Keyword.Reach), tokenText = "a 1/1 green Elf Warrior creature token")

    // CR 702.11 (hexproof), 113.10: the granted ability is a static of the equipped creature, only while it is untapped
    @Test
    fun giantsAmuletLike() = enterPayToken("Giant's Locket", "{U}", "{3}{U}", creatureToken("Giant Wizard", listOf(Color.Blue), 4, 4),
        "gets +0/+1 and has \"This creature has hexproof as long as it's untapped.\"", "{2}", pt(0, 1),
        has(static(has(Keyword.Hexproof), condition = Condition.ObjectMatches(Objects.Self, not(tapped)))), tokenText = "a 4/4 blue Giant Wizard creature token")

    @Test
    fun valkyriesSwordLike() = card(
        name = "Valkyrie's Blade",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, you may pay {4}{W}. If you do, create a 4/4 white Angel Warrior creature token with flying and vigilance, then attach this Equipment to it.
            Equipped creature gets +2/+1.
            Equip {3}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Pay(manaCost("{4}{W}"), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), create(creatureToken("Angel Warrior", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance)), bind = "token"),
                doing(Effect.Attach(Objects.Self, toObjects(Objects.Bound("token")))))),
        static(pt(2, 1), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 205.1b: "in addition to its other types" adds the subtype and keeps the others
    @Test
    fun ravenWingsLike() = card(
        name = "Crow Wings",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0, has flying, and is a Bird in addition to its other types.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Flying), Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Bird")))), affects = equippedCreature),
        equip("{2}"),
    )
}
