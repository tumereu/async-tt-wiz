package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 08: Equipment (enters with a token, attached), cost reduction and fight triggers, X counters with modes, scry. */
class M20Chunk08EquipFightScryTest {
    private val soldierToken = creatureToken("Soldier", listOf(Color.White), 1, 1)

    // CR 301.5c (Equipment attached to a creature), 111.2 (created token), 702.6a (equip)
    @Test
    fun enterTokenAndAttachEquipment() = card(
        name = "Soldier Blade M20c8", cost = "{1}{W}", type = "Artifact — Equipment",
        text = """
            When this Equipment enters, create a 1/1 white Soldier creature token, then attach this Equipment to it.
            Equipped creature gets +1/+1.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(soldierToken, bind = "token"), doing(Effect.Attach(Objects.Self, toObjects(Objects.Bound("token"))))),
        static(pt(1, 1), affects = equippedCreature),
        equip("{1}"),
    )

    // CR 613.4c (+10/+10), 702.9b (loses flying), 702.6a
    @Test
    fun equipmentBigPumpLosesFlying() = card(
        name = "Heavy Maul M20c8", cost = "{1}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +10/+10 and loses flying.
            Equip {8} ({8}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(10, 10), Mechanic.LoseAbilities(Keyword.Flying), affects = equippedCreature),
        equip("{8}"),
    )

    // CR 508.1, 603.2 (equipped creature attacks), 120.3 (damage from the Equipment)
    @Test
    fun equippedAttackDamagesDefendersCreature() = card(
        name = "Needle Bow M20c8", cost = "{2}", type = "Artifact — Equipment",
        text = """
            Whenever equipped creature attacks, this Equipment deals 1 damage to target creature defending player controls.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature))), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, defendingOf(Objects.EventObject(EventRole.Object)))))),
        equip("{1}"),
    )

    // CR 613.4c (+2/+0)
    @Test
    fun equipmentPlusTwoPower() = card(
        name = "Brute Axe M20c8", cost = "{2}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+0.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 301.5c, 702.6a, 113.3 (granted ability), 701.17 (sacrifice), 120.3
    @Test
    fun enterTokenEquipmentGrantsSacrificePing() = card(
        name = "Ember Mask M20c8", cost = "{1}{R}", type = "Artifact — Equipment",
        text = """
            When this Equipment enters, create a 1/1 red Elemental creature token, then attach this Equipment to it.
            Equipped creature has "Sacrifice this creature: It deals 1 damage to any target."
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Elemental", listOf(Color.Red), 1, 1), bind = "token"),
            doing(Effect.Attach(Objects.Self, toObjects(Objects.Bound("token"))))),
        static(has(activated(cost(sacrificeSelf), damage(1, toAny), targets = listOf(anyTarget))), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 301.5c, 702.6a, 509.1b (can't be blocked by more than one creature)
    @Test
    fun enterTokenEquipmentLimitsBlockers() = card(
        name = "Pack Harness M20c8", cost = "{3}{G}", type = "Artifact — Equipment",
        text = """
            When this Equipment enters, create a 2/2 green Wolf creature token, then attach this Equipment to it.
            Equipped creature gets +1/+1 and can't be blocked by more than one creature.
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Wolf", listOf(Color.Green), 2, 2), bind = "token"),
            doing(Effect.Attach(Objects.Self, toObjects(Objects.Bound("token"))))),
        static(pt(1, 1), Mechanic.MaximumBlockers(1), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 601.2f (cost reduction of {4}), 702.20 (vigilance), 701.14 (fight), 115.9 (becomes the target of a spell)
    @Test
    fun hydraCostReducerFightsWhenTargeted() = card(
        name = "Hydra Matriarch M20c8", cost = "{3}{G}{G}{G}", type = "Legendary Creature — Hydra", pt = "8/7",
        text = """
            Vigilance
            Hydra spells you cast cost {4} less to cast.
            Whenever a creature you control becomes the target of a spell, this creature fights up to one target creature you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.CostChange(and(sub("Hydra"), spellFilter, you), CostChange.Less(ManaCost.parse("{4}")!!, n(1)))),
        triggered(on(EventPattern.BecomesTarget(creatureYouControl, by = spellFilter)),
            doing(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))), min = 0))),
    )

    // CR 107.3 (X), 122.1 (counters), 614.1c (enters with), 700.2 (modal), 701.14 (fight)
    @Test
    fun hydraEntersWithXCountersAndModes() = card(
        name = "Gorging Hydra M20c8", cost = "{X}{G}{G}", type = "Creature — Hydra", pt = "0/1",
        text = """
            Trample
            This creature enters with X +1/+1 counters on it.
            When this creature enters, choose one —
            • Double the number of +1/+1 counters on this creature.
            • This creature fights target creature you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersWith(p1p1, Value.CastX(of = Objects.Self)),
        modalEnters(
            mode(doing(Effect.Action(KeywordAction.Double(Doubled.Counters(Objects.Self, p1p1))))),
            mode(doing(Effect.Fight(Objects.Self, target("creature"))),
                targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
        ),
    )

    // CR 121.1 (draw), 401.4 (put on top in any order), 701.24 (shuffle), 701.22a (scry), 700.4 (dies)
    @Test
    fun drawThenPutBackAndShuffleScryOnDeath() = card(
        name = "Gale Knight M20c8", cost = "{2}{U}{U}{U}", type = "Creature — Elemental Knight", pt = "5/5",
        text = """
            Flying
            When this creature enters, draw three cards, then put two cards from your hand on top of your library in any order.
            When this creature dies, shuffle it into its owner's library, then scry 2. (Look at the top two cards of your library. Then put any number of them on the bottom and the rest on top in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, draw(3),
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(2), n(2)), bind = "put", chooser = Players.You),
            move(Objects.Bound("put"), Zone.Library, position = 0)),
        triggered(diesSelf, move(Objects.EventObject(EventRole.After), Zone.Library),
            doing(Effect.Shuffle(Players.OwnerOf(Objects.EventObject(EventRole.After)))), scry(2)),
    )

    // CR 702.16 (protection from the color of your choice), 701.22a (scry)
    @Test
    fun protectionOfChosenColorThenScry() = card(
        name = "Warded Prayer M20c8", cost = "{W}", type = "Instant",
        text = """
            Target creature you control gains protection from the color of your choice until end of turn. (It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)
            Scry 1.
        """,
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))))),
                Affected.Objects(target("creature")), Duration.EndOfTurn)),
            scry(1),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 603.2 (creature enters), 701.22a (scry), 115.9 (spell that targets), 121.1
    @Test
    fun creatureEntersScryTargetedSpellDraws() = card(
        name = "Spring Omen M20c8", cost = "{1}{G}", type = "Enchantment",
        text = """
            Whenever a creature you control enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            Whenever you cast a spell that targets a creature you control, draw a card.
        """,
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), scry(1)),
        triggered(youCast(ObjectFilter.Targets(objects = Objects.Each(creatureYouControl))), draw(1)),
    )

    // CR 614.1c (enters tapped), 603.6a, 701.22a, 106.1 (one color of two)
    @Test
    fun scryLandsOfTwoColors() {
        for ((name, colors) in listOf("Temple of Fog M20c8" to ("U" to "R"), "Temple of Rot M20c8" to ("B" to "G"), "Temple of Gloom M20c8" to ("G" to "U"),
            "Temple of Hush M20c8" to ("W" to "B"), "Temple of Dawn M20c8" to ("R" to "W"))) {
            card(
                name = name, cost = null, type = "Land",
                text = """
                    This land enters tapped.
                    When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
                    {T}: Add {${colors.first}} or {${colors.second}}.
                """,
            ) parsesTo abilities(
                entersTapped,
                triggered(entersSelf, scry(1)),
                addEither(colors.first, colors.second),
            )
        }
    }
}
