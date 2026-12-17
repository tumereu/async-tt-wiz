package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** ELD chunk 12: affinity, Equipment (equip, attach on entering, counters), protection, scry (also in a mode and on a land). */
class EldChunk12AffinityEquipProtectionScryTest {
    private fun equipment(vararg mechanics: Mechanic) = static(*mechanics, affects = equippedCreature)
    private val attachToTarget = Step.Do(Effect.Attach(Objects.Self, Recipients(objects = target("creature"))))

    // CR 702.41a (affinity), 701.17a (mill), 601.3 (cast permission this turn)
    @Test
    fun lurkerOfTheReeds() = card(
        name = "Weir, Lurker of the Reeds",
        cost = "{2}{U}",
        type = "Legendary Creature — Merfolk Wizard",
        pt = "1/2",
        text = """
            Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
            When Weir enters, mill four cards.
            {T}: Choose target artifact card in your graveyard. You may cast that card this turn. (You still pay its costs. Timing rules still apply.)
        """,
    ) parsesTo abilities(
        Keyword.Affinity(forWhat = artifact, printed = "artifacts"),
        whenThisEnters(mill(4)),
        activated(cost(tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You)),
                Affected.Objects(target("card")), Duration.EndOfTurn)),
            targets = listOf(slot("card", inYourGraveyard(artifact)))),
    )

    // CR 702.41a (affinity for a creature type), 611.3a (static anthem), 603.2 (cast trigger), 111.1 (token)
    @Test
    fun circleOfFealty() = card(
        name = "The Circle of Fealty",
        cost = "{4}{W}{W}",
        type = "Legendary Artifact",
        text = """
            Affinity for Knights (This spell costs {1} less to cast for each Knight you control.)
            Creatures you control get +1/+1.
            Whenever you cast a legendary spell, create a 2/2 white Knight creature token with vigilance.
            {3}{W}, {T}: Create a 2/2 white Knight creature token with vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Affinity(forWhat = sub("Knight"), printed = "Knights"),
        static(pt(1, 1), affects = Objects.Each(and(creature, you))),
        triggered(youCast(legendary), create(knight)),
        activated(cost(mana("{3}{W}"), tap), create(knight)),
    )

    // CR 702.6a (equip), 301.5 (Equipment), 613.4c
    @Test
    fun glassSlipper() = card(
        name = "Glass Slipper Charm",
        cost = "{1}{R}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 and has haste.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(1, 0), has(Keyword.Haste)),
        equip("{1}"),
    )

    // CR 601.2f (cost reduction by attackers), 702.8 (flash), 603.6a (attach on entering), 702.4 / 702.19
    @Test
    fun cleaverOfDawn() = card(
        name = "Cleaver of Dawn",
        cost = "{4}{R}{R}",
        type = "Legendary Artifact — Equipment",
        text = """
            Flash
            This spell costs {1} less to cast for each attacking creature you control.
            When Cleaver of Dawn enters, attach it to target creature you control.
            Equipped creature gets +1/+1 and has double strike and trample.
            Equip {3}
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CostChange(isSelf, CostChange.Less(ManaCost.parse("{1}")!!, Value.Count(Objects.Each(and(attacking, creature, you)))), minimum = 0)),
        triggered(entersSelf, attachToTarget, targets = listOf(slot("creature", creatureYouControl))),
        equipment(pt(1, 1), has(Keyword.DoubleStrike, Keyword.Trample)),
        equip("{3}"),
    )

    // CR 120.2 (combat damage to a creature), 111.10b (Food), 603.2
    @Test
    fun thornSkewer() = card(
        name = "Thorn Skewer",
        cost = "{1}{B}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+1.
            Whenever equipped creature deals combat damage to a creature, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(2, 1)),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equippedCreature), RecipientFilter(objects = creature), combat = true)), createFood),
        equip("{3}"),
    )

    // CR 122.1 (counters), 613.4c, 603.2 (creature enters trigger), 702.20 (vigilance)
    @Test
    fun maceOfTheBrave() = card(
        name = "Mace of the Brave",
        cost = "{2}{W}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 for each charge counter on this Equipment and has vigilance. (Attacking doesn't cause it to tap.)
            Whenever a creature you control enters, put a charge counter on this Equipment.
            Equip {3}
        """,
    ) parsesTo abilities(
        Value.Of(NumericProperty.Counters(CounterKind.Named("charge")), Objects.Self, Combine.Single).let { charge ->
            equipment(Mechanic.ModifyPowerToughness(charge, charge), has(Keyword.Vigilance))
        },
        triggered(enters(and(creature, you)), counters(Objects.Self, 1, CounterKind.Named("charge"))),
        equip("{3}"),
    )

    // CR 702.6c (attach), 603.2c (second draw each turn)
    @Test
    fun tideMantle() = card(
        name = "Tide Mantle",
        cost = "{U}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+2.
            Whenever you draw your second card each turn, attach this Equipment to target creature you control.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        equipment(pt(1, 2)),
        triggered(drawSecondCard, attachToTarget, targets = listOf(slot("creature", creatureYouControl))),
        equip("{3}"),
    )

    // CR 603.6a, 701.3b (attach), 205.3 (non-Human)
    @Test
    fun briarHalberd() = card(
        name = "Briar Halberd",
        cost = "{G}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target non-Human creature you control.
            Equipped creature gets +2/+1.
            Equip {5} ({5}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, attachToTarget, targets = listOf(slot("creature", and(not(sub("Human")), creature, you)))),
        equipment(pt(2, 1)),
        equip("{5}"),
    )

    // CR 603.6a, 702.8 (flash), 702.20 (vigilance)
    @Test
    fun gleamingArmor() = card(
        name = "Gleaming Armor",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            Flash
            When this Equipment enters, attach it to target Knight you control.
            Equipped creature gets +0/+2 and has vigilance.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, Step.Do(Effect.Attach(Objects.Self, Recipients(objects = target("Knight")))), targets = listOf(slot("Knight", and(sub("Knight"), you))),
        ),
        equipment(pt(0, 2), has(Keyword.Vigilance)),
        equip("{3}"),
    )

    // CR 702.6a (equip with a restriction: Equip Knight), 702.6d
    @Test
    fun ironclawLance() = card(
        name = "Ironclaw Lance",
        cost = "{B}{R}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2.
            Equip Knight {1}
            Equip {3}
        """,
    ) parsesTo abilities(
        equipment(pt(2, 2)),
        Keyword.Equip(manaCost("{1}"), onto = sub("Knight")),
        equip("{3}"),
    )

    // CR 702.16b (protection from a colour), 508.1h (cost to attack), 702.9 (flying)
    @Test
    fun archonOfMercy() = card(
        name = "Archon of Mercy",
        cost = "{3}{W}",
        type = "Creature — Archon",
        pt = "3/2",
        text = """
            Flying
            Protection from white (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything white.)
            Creatures can't attack you or planeswalkers you control unless their controller pays {1} for each of those creatures.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Protection(ObjectFilter.OfColor(Color.White)),
        Ability.Static(listOf(Mechanic.AttackCost(manaCost("{1}"), Recipients(players = Players.You,
            objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), you))))), Affected.Objects(Objects.Each(creature))),
    )

    // CR 702.16b (protection from multicolored), 107.3 (X), 614.1c (enters with counters), 702.17 (reach), 702.19 (trample)
    @Test
    fun stonecoilBasilisk() = card(
        name = "Stonecoil Basilisk",
        cost = "{X}",
        type = "Artifact Creature — Snake",
        pt = "0/0",
        text = """
            Reach, trample, protection from multicolored
            This creature enters with X +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Trample,
        Keyword.Protection(ObjectFilter.Multicolored),
        entersWith(p1p1, Value.CastX(of = Objects.Self)),
    )

    // CR 614.1d (enters tapped unless), 701.22 (scry), 605.1a (mana ability)
    @Test
    fun castleMarsh() = card(
        name = "Castle Marsh",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control an Island.
            {T}: Add {U}.
            {2}{U}{U}, {T}: Scry 2.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersTapped))), affects = Affected.Objects(Objects.Self),
            condition = Condition.Not(Condition.Exists(and(sub("Island"), you), atLeast = 1))),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{U}")!!)), Players.You))),
        activated(cost(mana("{2}{U}{U}"), tap), scry(2)),
    )

    // CR 700.2 (modes), 701.22 (scry), 119.1 (life), 406.3 + 400.7 (exile and return: a new object), 603.7 (delayed trigger)
    @Test
    fun winsomePrince() = card(
        name = "Winsome Prince",
        cost = "{1}{W}",
        type = "Creature — Human Noble",
        pt = "2/2",
        text = """
            When this creature enters, choose one —
            • Scry 2.
            • You gain 3 life.
            • Exile another target creature you own. Return it to the battlefield under your control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(scry(2)),
            mode(gainLife(3)),
            mode(
                move(target("creature"), Zone.Exile, postBind = "exiled"),
                doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                    Instructions(steps = listOf(move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.You))))),
                targets = listOf(slot("creature", and(not(isSelf), creature, ObjectFilter.OwnedBy(PlayerFilter.You)))),
            ),
        ),
    )

    // CR 602.2 (exile as a cost), 111.1 (token)
    @Test
    fun curiousMarionette() = card(
        name = "Curious Marionette",
        cost = "{1}",
        type = "Artifact Creature — Construct",
        pt = "0/2",
        text = """
            When this creature enters, scry 1.
            Exile this creature: Create a 1/1 white Human creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, scry(1)),
        activated(cost(CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), create(creatureToken("Human", listOf(Color.White), 1, 1))),
    )

    // CR 701.22 (scry), 121.1 (draw): two sentences are two steps of one spell
    @Test
    fun peekAndDraw() = card(
        name = "Peek and Draw",
        cost = "{U}",
        type = "Instant",
        text = """
            Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(scry(1), draw(1)),
    )

    private val knight = creatureToken("Knight", listOf(Color.White), 2, 2, abilities = listOf(Keyword.Vigilance))
}
