package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** MID chunk 13: Equipment, surveil, add mana, additional costs, "can't block", cost changes and counterspells. Invented names, the real cards' oracle text. */
class MidChunk13EquipSurveilCostsTest {
    private val equipped = Objects.AttachedTo(Objects.Self)
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private val lastPower = Value.Of(NumericProperty.Power, Objects.EventObject(EventRole.Before), Combine.Single)
    private val targetSpell = Objects.Target("spell")
    private val opponentLostLife = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)
    private fun selfCostChange(change: CostChange) = Mechanic.CostChange(ObjectFilter.Is(Objects.Self), change)

    // CR 301.5, 603.3d, 702.6: the trigger attaches on entering, the static bonus goes to what it is attached to
    @Test
    fun brambleArmor() = card(
        name = "Thornwrap Armor", cost = "{1}{G}", type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target creature you control.
            Equipped creature gets +2/+1.
            Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.Attach(Objects.Self, Recipients(objects = target("creature")))),
            targets = listOf(slot("creature", creatureYouControl))),
        static(pt(2, 1), affects = equipped),
        equip("{4}"),
    )

    // CR 509.1b (a restriction on blockers), 613.4c
    @Test
    fun hedgewitchsMask() = card(
        name = "Warlock's Mask", cost = "{W}", type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Equipped creature can't be blocked by creatures with power 4 or greater.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equipped),
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtLeast, 4))), affects = equipped),
        equip("{2}"),
    )

    // CR 702.15 (lifelink), 702.9 (flying), 700.4 (dies), 119.4 (paying life), 608.2h
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun maskOfGriselbrand() = card(
        name = "Mask of Tarvoth", cost = "{1}{B}{B}", type = "Legendary Artifact — Equipment",
        text = """
            Equipped creature has flying and lifelink.
            Whenever equipped creature dies, you may pay X life, where X is its power. If you do, draw X cards.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying, Keyword.Lifelink), affects = equipped),
        // "you may pay": the payment is optional (mandatory = false); the draw follows only if it was paid, for the power the creature had
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(equipped), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.BindValue(lastPower, "X"),
            Step.Pay(Cost(listOf(CostPart.PayLife(Value.Bound("X")))), payer = Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.Draw(Players.You, Value.Bound("X")))))),
        equip("{3}"),
    )

    // CR 701.25a (surveil), 608.2c: two sentences, a surveil then a draw
    @Test
    fun consider() = card(
        name = "Ponder Anew", cost = "{U}", type = "Instant",
        text = """
            Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Surveil(players = Players.You, count = n(1))), draw(1)),
    )

    // CR 701.25a, 118.3 (tapping untapped creatures you control as a cost), 702.3 (defender)
    @Test
    fun larderZombie() = card(
        name = "Pantry Zombie", cost = "{U}", type = "Creature — Zombie", pt = "1/3",
        text = """
            Defender
            Tap three untapped creatures you control: Surveil 1. (Look at the top card of your library. You may put that card into your graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(CostPart.TapObjects(CostObjects.Choose(creature, count = n(3)))), doing(Effect.Surveil(players = Players.You, count = n(1)))),
    )

    // CR 605.1b: a triggered ability that adds mana but doesn't trigger from mana isn't a mana ability; 603.4 (intervening if)
    @Test
    fun famishedForagers() = card(
        name = "Hungry Scavengers", cost = "{3}{R}", type = "Creature — Vampire", pt = "4/3",
        text = """
            When this creature enters, if an opponent lost life this turn, add {R}{R}{R}.
            {2}{R}, Discard a card: Draw a card.
        """,
    ) parsesTo abilities(
        whenThisEnters(Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}")!!)), Players.You)),
            interveningIf = opponentLostLife),
        activated(cost(mana("{2}{R}"), discardACard), draw(1)),
    )

    // CR 601.2b, 601.2f: a sacrifice or a mana payment, chosen as the spell is cast
    @Test
    fun eatenAlive() = card(
        name = "Devoured Whole", cost = "{B}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or pay {3}{B}.
            Exile target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.OneOf(listOf(Cost(listOf(sacrificeA(creature))), manaCost("{3}{B}"))))))),
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 601.2b, 601.2f, 702.110 (menace)
    @Test
    fun morkrutBehemoth() = card(
        name = "Gravemoor Behemoth", cost = "{4}{B}", type = "Creature — Zombie Giant", pt = "7/6",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or pay {1}{B}.
            Menace (This creature can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.OneOf(listOf(Cost(listOf(sacrificeA(creature))), manaCost("{1}{B}"))))))),
        Keyword.Menace,
    )

    // CR 601.2b, 601.2f
    @Test
    fun vivisection() = card(
        name = "Grim Dissection", cost = "{3}{U}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw three cards.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)),
        spell(draw(3)),
    )

    // CR 509.1b: this creature can't block
    @Test
    fun vampireInterloper() = card(
        name = "Vampire Prowler", cost = "{1}{B}", type = "Creature — Vampire Scout", pt = "2/1",
        text = """
            Flying
            This creature can't block.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
    )

    // CR 601.2f, 726.2: the reduction applies only while it's night
    @Test
    fun moonragersSlash() = card(
        name = "Nightfall Slash", cost = "{2}{R}", type = "Instant",
        text = """
            This spell costs {2} less to cast if it's night.
            Nightfall Slash deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(selfCostChange(CostChange.Less(ManaCost.parse("{2}")!!, n(1)))), affects = Affected.Objects(Objects.Self), condition = Condition.IsNight),
        spell(damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 601.2f: a reduction while you control a creature of the type
    @Test
    fun neonatesRush() = card(
        name = "Fledgling Rush", cost = "{2}{R}", type = "Instant",
        text = """
            This spell costs {1} less to cast if you control a Vampire.
            Fledgling Rush deals 1 damage to target creature and 1 damage to its controller. Draw a card.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(selfCostChange(CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            affects = Affected.Objects(Objects.Self), condition = Condition.Exists(and(sub("Vampire"), you), atLeast = 1)),
        spell(
            atOnce(damage(1, toObjects(target("creature"))), damage(1, Recipients(players = Players.ControllerOf(target("creature"))))),
            draw(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 601.2f, 603.2: spells of two types cost less; a cast trigger pumps this creature
    @Test
    fun stormSkreelix() = card(
        name = "Squall Drake Test", cost = "{3}{U}{R}", type = "Creature — Drake Horror", pt = "2/4",
        text = """
            Flying
            Instant and sorcery spells you cast cost {1} less to cast.
            Whenever you cast an instant or sorcery spell, this creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(youCast(or(instant, sorcery)), pump(Objects.Self, 2, 0)),
    )

    // CR 601.2f: one less for each creature on the battlefield
    @Test
    fun vanquishTheHorde() = card(
        name = "Rout of the Horde", cost = "{6}{W}{W}", type = "Sorcery",
        text = """
            This spell costs {1} less to cast for each creature on the battlefield.
            Destroy all creatures.
        """,
    ) parsesTo abilities(
        static(selfCostChange(CostChange.Less(ManaCost.parse("{1}")!!, count(creature)))),
        spell(destroy(Objects.Each(creature))),
    )

    // CR 701.6a, 614.6 (exile instead), 701.24 (shuffle into the library)
    @Test
    fun deviousCoverUp() = card(
        name = "Cunning Cover", cost = "{2}{U}{U}", type = "Instant",
        text = "Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard. You may shuffle up to four target cards from your graveyard into your library.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("spell", spellFilter),
                slot("cards", ObjectFilter.And(listOf(ObjectFilter.Category(ObjectCategory.Card)) + yourGraveyard), min = 0, max = 4)),
            steps = listOf(doing(Effect.Counter(targetSpell)),
                Step.May(listOf(Step.Do(Effect.Move(Objects.Target("cards"), Destination(Zone.Library))), Step.Do(Effect.Shuffle(Players.You))), player = Players.You)),
            replacements = listOf(Mechanic.Replacement(
                event = EventPattern.ZoneChange(ObjectFilter.Is(targetSpell), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        )),
    )

    // CR 701.6a, 614.6
    @Test
    fun dissipate() = card(
        name = "Dissolve Away", cost = "{1}{U}{U}", type = "Instant",
        text = "Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("spell", spellFilter)),
            steps = listOf(doing(Effect.Counter(targetSpell))),
            replacements = listOf(Mechanic.Replacement(
                event = EventPattern.ZoneChange(ObjectFilter.Is(targetSpell), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        )),
    )

    // CR 118.12a (unless pays), 702.147a (decayed), 111.4
    @Test
    fun flipTheSwitch() = card(
        name = "Toll of the Dead", cost = "{2}{U}", type = "Instant",
        text = "Counter target spell unless its controller pays {4}. Create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)",
    ) parsesTo abilities(spell(
        Step.Pay(Cost.mana(ManaCost.parse("{4}")!!), payer = Players.ControllerOf(target("spell")), bind = "paid"),
        Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
        create(creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))),
        targets = listOf(slot("spell", spellFilter)),
    ))
}
