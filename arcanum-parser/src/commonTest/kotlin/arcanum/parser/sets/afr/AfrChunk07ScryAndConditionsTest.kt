package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/**
 * AFR chunk 07: scry in die results, conditions on the spell's own Treasure mana (CR 601.2h), "that permanent is <color>" after a target,
 * a turn-only creature type and base power and toughness, a granted cast from exile, "a creature not named …", and rolling with advantage
 * (CR 706.6). The test cards are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk07ScryAndConditionsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val treasureSpent = Condition.Compare(Value.ManaSpent(of = Objects.Self, source = sub("Treasure")), Comparison.Greater, n(0))
    private fun level(cost: String, level: Int, vararg abilities: Ability) = Keyword.ClassLevel(manaCost(cost), level, abilities.toList())
    private fun becomesLevel(level: Int) = Trigger.On(EventPattern.BecomesLevel(ObjectFilter.Is(Objects.Self), level))
    /** "If you would roll one or more dice, instead roll that many dice plus one and ignore the lowest roll." (CR 614.1a, 706.6) */
    private val advantage = static(Mechanic.Replacement(EventPattern.RollDie(PlayerFilter.You), modify = listOf(Modification.RollExtraIgnoreLowest)))

    // CR 706.3a: each result row is "If the result was in this range, …"; CR 701.22a: scry, then draw
    @Test
    fun contactFarPlane() = card(
        name = "Contact Far Plane",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Roll a d20.
            1—9 | Draw two cards.
            10—19 | Scry 2, then draw two cards.
            20 | Scry 3, then draw three cards.
        """,
    ) parsesTo abilities(
        spell(roll,
            results(1, 9, draw(2)),
            results(10, 19, scry(2), draw(2)),
            result(20, scry(3), draw(3))),
    )

    // CR 603.2, 706.3a
    @Test
    fun breezebornDjinni() = card(
        name = "Breezeborn Djinni",
        cost = "{3}{U}",
        type = "Creature — Djinn",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, roll a d20.
            1—9 | Scry 1.
            10—19 | Scry 2.
            20 | Scry 3.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, roll,
            results(1, 9, scry(1)),
            results(10, 19, scry(2)),
            result(20, scry(3))),
    )

    // CR 603.2: one trigger for each life gain event; the counter, then the scry
    @Test
    fun selvaraMoonDancer() = card(
        name = "Selvara, Moon Dancer",
        cost = "{G}{W}",
        type = "Legendary Creature — Elf Cleric",
        pt = "2/2",
        text = "Whenever you gain life, put a +1/+1 counter on Selvara and scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self, 1), scry(1)),
    )

    // CR 601.2f: the reduction reads the spell's target creature or planeswalker you don't control; CR 608.2c: the pumped creature deals the
    // damage with its power then
    @Test
    fun huntersBrand() = card(
        name = "Hunter's Brand",
        cost = "{3}{G}",
        type = "Instant",
        text = """
            This spell costs {3} less to cast if it targets a blue permanent you don't control.
            This spell can't be countered.
            Target creature you control gets +1/+1 until end of turn. Then it deals damage equal to its power to target creature or planeswalker you don't control.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), arcanum.api.CostChange.Less(arcanum.api.ManaCost.parse("{3}")!!, n(1))),
            condition = Condition.ObjectMatches(target("permanent"), and(ObjectFilter.OfColor(Color.Blue), permanentFilter, notYours))),
        static(Mechanic.CantBeCountered),
        spell(
            pump(target("creature"), 1, 1),
            damage(power(target("creature")), toObjects(target("permanent")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("permanent", and(or(creature, planeswalker), notYours)))),
    )

    // CR 601.2h, 106.3: mana from a Treasure spent on this spell; "instead" replaces the plain discard (CR 608.2c)
    @Test
    fun gorgeTheMind() = card(
        name = "Gorge the Mind",
        cost = "{B}",
        type = "Sorcery",
        text = "Target opponent discards a card. If mana from a Treasure was spent to cast this spell, instead that player reveals their hand, you choose a nonland card from it, then that player discards that card.",
    ) parsesTo abilities(
        spell(
            ifThen(treasureSpent,
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
                Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                otherwise = listOf(discard(1, Players.Target("opponent")))),
            targets = listOf(targetOpponent)),
    )

    // CR 601.2h, 106.3; CR 613.1b, 613.4c: control for the turn, then +2/+0 only with Treasure mana
    @Test
    fun boughtLoyalty() = card(
        name = "Bought Loyalty",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. If mana from a Treasure was spent to cast this spell, that creature gets +2/+0 until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            ifThen(treasureSpent, pump(target("creature"), 2, 0)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 400.7, 608.2c: "If you do" needs this card exiled from the graveyard; "those cards": this card and the top card, one of them played in
    // all (CR 611.2a)
    @Test
    fun ashenSkull() = card(
        name = "Ashen Skull",
        cost = "{1}{R}{R}",
        type = "Creature — Skeleton",
        pt = "3/1",
        text = """
            Flying
            This creature can't block.
            Rejuvenation — When this creature dies, exile it. If you do, exile the top card of your library. Until the end of your next turn, you may play one of those cards. (If you cast Ashen Skull this way, you can't play the other card, and vice versa.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        triggered(diesSelf,
            move(Objects.EventObject(arcanum.api.EventRole.After), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.Compare(Value.Count(Objects.Bound("exiled")), Comparison.AtLeast, n(1)),
                move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiledTop"),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You, total = 1)),
                    Affected.Objects(Objects.Union(listOf(Objects.Bound("exiled"), Objects.Bound("exiledTop")))), Duration.UntilEndOfYourNextTurn))),
            abilityWord = "Rejuvenation"),
    )

    // CR 205.1b: a creature type that replaces its other creature types (layer 4); CR 613.4b: base power and toughness (layer 7b); only during
    // your turn
    @Test
    fun moonbearDruid() = card(
        name = "Moonbear Druid",
        cost = "{2}{G}",
        type = "Creature — Human Elf Druid",
        pt = "2/4",
        text = "Bear Form — During your turn, this creature is a Bear with base power and toughness 4/2. (It loses all other creature types.)",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Bear"))), replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(4), n(2))), affects = Affected.Objects(Objects.Self), condition = Condition.YourTurn, abilityWord = "Bear Form"),
    )

    // CR 717: Class levels; CR 601.2f: the second spell each turn; CR 109.5, 611.2b: you may cast the exiled card while it stays exiled, once
    // you've cast another spell this turn
    @Test
    fun fistmonkClass() = card(
        name = "Fistmonk Class",
        cost = "{W}{U}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            The second spell you cast each turn costs {1} less to cast.
            {W}{U}: Level 2
            When this Class becomes level 2, return up to one target nonland permanent to its owner's hand.
            {1}{W}{U}: Level 3
            At the beginning of your upkeep, exile the top card of your library. For as long as it remains exiled, it has "You may cast this card from exile as long as you've cast another spell this turn."
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(ObjectFilter.NthSpellThisTurn(spells = ObjectFilter.Any, n = 2), you),
            arcanum.api.CostChange.Less(arcanum.api.ManaCost.parse("{1}")!!, n(1)), minimum = 0)),
        level("{W}{U}", 2, triggered(becomesLevel(2), move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter), min = 0)))),
        level("{1}{W}{U}", 3, triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You,
                condition = Condition.HappenedThisTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You), atLeast = 1, measure = Measure.Events))),
                Affected.Objects(whileExiled()), Duration.Indefinitely)))),
    )

    // CR 201.2: any creature but one with this name; CR 700.4: died = put into a graveyard from the battlefield
    @Test
    fun ashdeathDracolich() = card(
        name = "Ashdeath, Dracolich",
        cost = "{2}{B}{B}",
        type = "Legendary Creature — Zombie Dragon",
        pt = "5/2",
        text = """
            Flash
            Flying
            Ashdeath enters tapped.
            You may cast this card from your graveyard if a creature not named Ashdeath, Dracolich died this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        entersTapped,
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You)), affects = Affected.Objects(Objects.Self),
            condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(creature, not(ObjectFilter.Named("Ashdeath, Dracolich"))),
                from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)),
    )

    // CR 608.2h: the target's colour as the spell resolves decides 2 or 6 damage
    @Test
    fun searingPalms() = card(
        name = "Searing Palms",
        cost = "{1}{R}",
        type = "Instant",
        text = "Searing Palms deals 2 damage to target creature or planeswalker. If that permanent is green, Searing Palms deals 6 damage instead.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("permanent"), ObjectFilter.OfColor(Color.Green)), damage(6, toObjects(target("permanent"))),
                otherwise = listOf(damage(2, toObjects(target("permanent"))))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 702.26a: phasing out; CR 608.2h: exiled instead if it's black as the spell resolves
    @Test
    fun holySmite() = card(
        name = "Holy Smite",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature or planeswalker an opponent controls phases out. If that permanent is black, exile it instead. (If it phases out, treat it and anything attached to it as though they don't exist until its controller's next turn.)",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("permanent"), ObjectFilter.OfColor(Color.Black)), move(target("permanent"), Zone.Exile, postBind = "exiled"),
                otherwise = listOf(doing(Effect.PhaseOut(target("permanent"))))),
            targets = listOf(slot("permanent", and(or(creature, planeswalker), opponents)))),
    )

    // CR 111.4: a named legendary token; CR 613.4b, 205.1b: base X/X and a Giant in addition to its other types until end of turn
    @Test
    fun brinscBelovedRanger() = card(
        name = "Brinsc, Beloved Ranger",
        cost = "{R}{G}{W}",
        type = "Legendary Creature — Human Ranger",
        pt = "3/3",
        text = """
            When Brinsc enters, create Boo, a legendary 1/1 red Hamster creature token with trample and haste.
            {X}: Until end of turn, target creature you control has base power and toughness X/X and becomes a Giant in addition to its other types. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(TokenSpec.Defined(FaceDefinition("Boo", colorIndicator = listOf(Color.Red), supertypes = listOf(Supertype.Legendary),
            types = listOf(CardType.Creature), subtypes = listOf(Subtype("Hamster")), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
            abilities = listOf(Keyword.Trample, Keyword.Haste))))),
        // CR 602.2b, 601.2b: X is announced as the ability is activated
        Ability.Activated(manaCost("{X}"), arcanum.api.Instructions(targets = listOf(slot("creature", creatureYouControl)), announced = listOf("X"),
            steps = listOf(untilEndOfTurn(target("creature"), Mechanic.SetPowerToughness(Value.Announced(name = "X"), Value.Announced(name = "X")),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Giant"))))))), asSorcery),
    )

    // CR 614.1a, 706.6: rolling with advantage; CR 717: level 2's roll trigger, level 3's haste
    @Test
    fun berserkerClass() = card(
        name = "Berserker Class",
        cost = "{R}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            If you would roll one or more dice, instead roll that many dice plus one and ignore the lowest roll.
            {1}{R}: Level 2
            Whenever you roll one or more dice, target creature you control gets +2/+0 and gains menace until end of turn.
            {2}{R}: Level 3
            Creatures you control have haste.
        """,
    ) parsesTo abilities(
        advantage,
        level("{1}{R}", 2, triggered(on(EventPattern.RollDie(PlayerFilter.You)), pump(target("creature"), 2, 0, has(Keyword.Menace)),
            targets = listOf(slot("creature", creatureYouControl)))),
        level("{2}{R}", 3, static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl))),
    )

    // CR 614.1a, 706.6: "Grant an Advantage" is a flavor word (CR 207.2c)
    @Test
    fun spriteGuide() = card(
        name = "Sprite Guide",
        cost = "{1}{U}",
        type = "Creature — Faerie",
        pt = "1/3",
        text = """
            Flying
            Grant an Advantage — If you would roll one or more dice, instead roll that many dice plus one and ignore the lowest roll.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.RollDie(PlayerFilter.You), modify = listOf(Modification.RollExtraIgnoreLowest))),
            affects = Affected.Objects(Objects.Self), abilityWord = "Grant an Advantage"),
    )
}
