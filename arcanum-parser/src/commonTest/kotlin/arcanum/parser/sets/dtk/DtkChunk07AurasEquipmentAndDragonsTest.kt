package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 07: Auras, Equipment, fights, and the instants and creatures that look for a Dragon revealed or controlled as they were cast. */
class DtkChunk07AurasEquipmentAndDragonsTest {
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private val notYours: ObjectFilter = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val theEntering: Objects = Objects.EventObject(EventRole.After)

    // ---- Auras

    // CR 613.1b (control), 603.6a, 701.3a: "that creature" is the one that entered
    @Test
    fun stolenFancy() = card(
        name = "Stolen Fancy",
        cost = "{3}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            You control enchanted creature.
            Whenever a creature an opponent controls enters, attach this Aura to that creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        triggered(enters(creatureOpponentControls), doing(Effect.Attach(Objects.Self, Recipients(objects = theEntering)))),
    )

    // CR 608.2c: "that token" is the one the "you may" created, so nothing is exiled later without one; CR 603.7a, 511.1
    @Test
    fun jeeringReflection() = card(
        name = "Jeering Reflection",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Whenever enchanted creature attacks, you may create a token that's a copy of that creature. Exile that token at end of combat.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(enchanted))), Step.May(listOf(
            create(TokenSpec.CopyOf(Objects.EventObject(EventRole.Object)), bind = "token"),
            delayed(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), doing(Effect.Move(Objects.Bound("token"), Destination(Zone.Exile)))),
        ), Players.You)),
    )

    // CR 702.4a
    @Test
    fun twinbladeLesson() = card(
        name = "Twinblade Lesson",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has double strike. (It deals both first-strike and regular combat damage.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.DoubleStrike), affects = enchanted),
    )

    // CR 702.5a: a creature of either colour; CR 502.3
    @Test
    fun glacialCasement() = card(
        name = "Glacial Casement",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant red or green creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(and(or(ObjectFilter.OfColor(Color.Red), ObjectFilter.OfColor(Color.Green)), creature)),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 603.3d, 613.4c
    @Test
    fun dazzlingBulwark() = card(
        name = "Dazzling Bulwark",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap target creature an opponent controls.
            Enchanted creature gets +1/+3.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
        static(pt(1, 3), affects = enchanted),
    )

    // CR 508.1c, 509.1b
    @Test
    fun quietConviction() = card(
        name = "Quiet Conviction",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 613.4b
    @Test
    fun dwindlingPride() = card(
        name = "Dwindling Pride",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has base power and toughness 0/2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.SetPowerToughness(n(0), n(2)), affects = enchanted),
    )

    // CR 106.1b, 605.1a: two mana of the one colour chosen (audit "unsure": the model is right, see the scenario)
    @Test
    fun nestledEyrie() = card(
        name = "Nestled Eyrie",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(2)), Players.You)))), affects = enchanted),
    )

    // ---- Equipment

    // CR 301.5, 301.5c, 701.3a: a limit on what it can be attached to, not on what equip can target
    @Test
    fun portcullisRam() = card(
        name = "Portcullis Ram",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            This Equipment can be attached only to a creature with toughness 4 or greater.
            Equipped creature gets +3/+0 and has trample.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(Mechanic.CanAttachOnlyTo(and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(4))))),
        static(pt(3, 0), has(Keyword.Trample), affects = enchanted),
        equip("{3}"),
    )

    // CR 613.4c, 702.17b
    @Test
    fun gossamerMesh() = card(
        name = "Gossamer Mesh",
        cost = "{0}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+2 and has reach. (It can block creatures with flying.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(0, 2), has(Keyword.Reach), affects = enchanted),
        equip("{2}"),
    )

    // CR 603.6a, 701.3a: "it" is the creature that entered
    @Test
    fun galeriderHarness() = card(
        name = "Galerider Harness",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Whenever a creature you control enters, you may attach this Equipment to it.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = enchanted),
        triggered(enters(creatureYouControl), Step.May(listOf(doing(Effect.Attach(Objects.Self, Recipients(objects = theEntering)))), Players.You)),
        equip("{2}"),
    )

    // ---- Fight

    // CR 701.14a, 603.2: "it" is the creature that fought; CR 603.7c: the delayed trigger remembers it
    @Test
    fun rivalShredderMatriarch() = card(
        name = "Rival-Shredder Matriarch",
        cost = "{5}{G}{G}",
        type = "Creature — Dragon",
        pt = "4/5",
        text = """
            Flying
            When this creature enters, you may have it fight target creature you don't control.
            Whenever a creature you control fights, put two +1/+1 counters on it at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(doing(Effect.Fight(theEntering, target("creature")))), Players.You),
            targets = listOf(slot("creature", and(creature, notYours)))),
        triggered(on(EventPattern.Fights(creatureYouControl)),
            Step.Bind(Objects.EventObject(EventRole.Object), "event object"),
            delayed(nextEndStep, counters(Objects.Bound("event object"), 2))),
    )

    // CR 700.2d: two different modes; CR 615.1 (all the spell's damage, for the turn), 701.21a, 701.14a
    @Test
    fun sunwingsDecree() = card(
        name = "Sunwing's Decree",
        cost = "{G}{W}",
        type = "Instant",
        text = """
            Choose two —
            • Prevent all damage target instant or sorcery spell would deal this turn.
            • Target player sacrifices an enchantment of their choice.
            • Put a +1/+1 counter on target creature.
            • Target creature you control fights target creature you don't control.
        """,
    ) parsesTo abilities(
        Ability.Spell(arcanum.api.Instructions(modes = modes(
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(target("spell")), RecipientFilter()))),
                null, Duration.EndOfTurn)), targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
            mode(Step.Choose(Choice.Objects(and(enchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("player")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))), targets = listOf(targetPlayer)),
            mode(counters(target("creature")), targets = listOf(slot("creature", creature))),
            mode(doing(Effect.Fight(target("creature"), target("second creature"))),
                targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
            min = 2, max = 2,
        ))),
    )

    // ---- "If you revealed a Dragon card or controlled a Dragon as you cast this spell"

    private val dragon = sub("Dragon")
    /** "As an additional cost to cast this spell, you may reveal a Dragon card from your hand." (CR 601.2b) */
    private val mayRevealADragon: Ability = static(Mechanic.AdditionalCost(cost =
        cost(CostPart.Reveal(CostObjects.Choose(dragon, n(1)))), optional = true))
    /** The cost was paid (true of a copy of the spell too, CR 707.10), or a Dragon was controlled as the spell was cast (CR 601.2i). */
    private val dragonBonus: Condition = Condition.Or(listOf(
        Condition.Paid(null, times = 1, of = Objects.Self),
        Condition.AsCast(Condition.Exists(and(dragon, you), atLeast = 1)),
    ))
    private val revealText = "As an additional cost to cast this spell, you may reveal a Dragon card from your hand."

    // CR 608.2c: that creature's controller, once more 3
    @Test
    fun wyrmkinBellow() = card(
        name = "Wyrmkin Bellow",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            $revealText
            Wyrmkin Bellow deals 3 damage to target creature. If you revealed a Dragon card or controlled a Dragon as you cast this spell, Wyrmkin Bellow deals 3 damage to that creature's controller.
        """,
    ) parsesTo abilities(
        mayRevealADragon,
        spell(damage(3, toObjects(target("creature"))),
            ifThen(dragonBonus, damage(3, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 101.2, 604.1: a static ability of the spell on the Stack
    @Test
    fun elderwyrmsPrivilege() = card(
        name = "Elderwyrm's Privilege",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = """
            $revealText
            If you revealed a Dragon card or controlled a Dragon as you cast this spell, this spell can't be countered.
            Draw four cards.
        """,
    ) parsesTo abilities(
        mayRevealADragon,
        static(Mechanic.CantBeCountered, condition = dragonBonus),
        spell(draw(4)),
    )

    @Test
    fun hissingIncantation() = card(
        name = "Hissing Incantation",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            $revealText
            Target player sacrifices a creature of their choice. If you revealed a Dragon card or controlled a Dragon as you cast this spell, you gain 4 life.
        """,
    ) parsesTo abilities(
        mayRevealADragon,
        spell(Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
            bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            ifThen(dragonBonus, gainLife(4)),
            targets = listOf(targetPlayer)),
    )

    // CR 614.1c
    @Test
    fun hatcheryWardens() = card(
        name = "Hatchery Wardens",
        cost = "{G}{G}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            $revealText
            This creature enters with a +1/+1 counter on it if you revealed a Dragon card or controlled a Dragon as you cast this spell.
        """,
    ) parsesTo abilities(
        mayRevealADragon,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1)))), condition = dragonBonus),
    )

    // CR 608.2c: "instead": no payment is offered
    @Test
    fun venomscalesContempt() = card(
        name = "Venomscale's Contempt",
        cost = "{U}{U}",
        type = "Instant",
        text = """
            $revealText
            Counter target spell unless its controller pays {1}. If you revealed a Dragon card or controlled a Dragon as you cast this spell, counter that spell instead.
        """,
    ) parsesTo abilities(
        mayRevealADragon,
        spell(ifThen(dragonBonus, doing(Effect.Counter(target("spell"))), otherwise = listOf(
            Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
        )), targets = listOf(slot("spell", spellFilter))),
    )
}
