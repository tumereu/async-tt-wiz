package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 15: can't be countered, cost changes, token creation, damage, destroy. Invented names, the real cards' oracle text. */
class KhmChunk15CostsTokensDamageTest {
    private val isSelf = ObjectFilter.Is(Objects.Self)
    private fun spellOf(type: ObjectFilter) = and(type, spellFilter, you)
    private val warriorToken = creatureToken("Human Warrior", listOf(Color.White), 1, 1)
    private val elfWarrior = creatureToken("Elf Warrior", listOf(Color.Green), 1, 1)
    private val angel44 = creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance))

    // CR 101.2 / 701.6 (can't be countered), 702.12 (indestructible), 508.1d (attacks each combat if able), 510.2 (combat damage), 121.1
    @Test
    fun toski() = card(
        name = "Khm15 Nut Keeper", cost = "{3}{G}", type = "Legendary Creature — Squirrel", pt = "1/1",
        text = """
            This spell can't be countered.
            Indestructible
            This creature attacks each combat if able.
            Whenever a creature you control deals combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Indestructible,
        static(Mechanic.MustAttack()),
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)), draw(1)),
    )

    // CR 601.2f: a cost reduction of this spell while you control a Giant
    @Test
    fun squash() = card(
        name = "Khm15 Crushing Blow", cost = "{4}{R}", type = "Instant",
        text = """
            This spell costs {3} less to cast if you control a Giant.
            This spell deals 6 damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(isSelf, CostChange.Less(ManaCost.parse("{3}")!!, n(1))),
            condition = Condition.Exists(and(sub("Giant"), you), atLeast = 1)),
        spell(damage(6, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 601.2f: Angel spells you cast
    @Test
    fun starnheimAspirant() = card(
        name = "Khm15 Halo Novice", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "2/2",
        text = "Angel spells you cast cost {2} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(spellOf(sub("Angel")), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 601.2f: artifact and enchantment spells you cast
    @Test
    fun starnheimCourser() = card(
        name = "Khm15 Halo Rider", cost = "{2}{W}", type = "Creature — Pegasus", pt = "2/2",
        text = """
            Flying
            Artifact and enchantment spells you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(spellOf(or(artifact, enchantment)), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 111.2, 603.6c (leaves-the-battlefield trigger on dying)
    @Test
    fun beskirShieldmate() = card(
        name = "Khm15 Shield Fellow", cost = "{1}{W}", type = "Creature — Human Warrior", pt = "2/1",
        text = "When this creature dies, create a 1/1 white Human Warrior creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(warriorToken)),
    )

    // CR 603.2 (second spell each turn), 111.2
    @Test
    fun clarionSpirit() = card(
        name = "Khm15 Bright Wisp", cost = "{1}{W}", type = "Creature — Spirit", pt = "2/2",
        text = "Whenever you cast your second spell each turn, create a 1/1 white Spirit creature token with flying.",
    ) parsesTo abilities(
        Ability.Triggered(
            trigger = Trigger.On(events = listOf(EventPattern.Cast(spell = ObjectFilter.Any, by = PlayerFilter.You)), nthThisTurn = 2),
            instructions = Instructions(steps = listOf(create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))))),
        ),
    )

    // CR 111.2
    @Test
    fun elderleafMentor() = card(
        name = "Khm15 Leaf Teacher", cost = "{3}{G}", type = "Creature — Elf Warrior", pt = "3/2",
        text = "When this creature enters, create a 1/1 green Elf Warrior creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(elfWarrior)),
    )

    // CR 111.2, 107.1 (a number of tokens equal to a count)
    @Test
    fun elvenAmbush() = card(
        name = "Khm15 Leaf Ambush", cost = "{3}{G}", type = "Instant",
        text = "Create a 1/1 green Elf Warrior creature token for each Elf you control.",
    ) parsesTo abilities(
        spell(create(elfWarrior, count(and(sub("Elf"), you)))),
    )

    // CR 714.2 (Saga chapters), 702.9 / 702.2 (flying, vigilance), 611.2 (a continuous effect granting an ability), 509.1
    @Test
    fun firjasRetribution() = card(
        name = "Khm15 Angelic Vengeance", cost = "{1}{W}{W}{B}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Create a 4/4 white Angel Warrior creature token with flying and vigilance.
            II — Until end of turn, Angels you control gain "{T}: Destroy target creature with power less than this creature's power."
            III — Angels you control gain double strike until end of turn.
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Angel Warrior", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance)))),
        chapter(2, untilEndOfTurn(Objects.Each(and(sub("Angel"), you)), Mechanic.GainAbilities(listOf(
            activated(cost(tap), doing(Effect.Destroy(target("creature"))),
                targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.Less, power(Objects.Self)))))))))),
        chapter(3, gains(Objects.Each(and(sub("Angel"), you)), Keyword.DoubleStrike)),
    )

    // CR 111.2, 700.4 (dies), 701.21 (sacrifice), 603.2
    @Test
    fun rampageOfTheValkyries() = card(
        name = "Khm15 Winged Fury", cost = "{3}{W}{B}", type = "Enchantment",
        text = """
            When this enchantment enters, create a 4/4 white Angel creature token with flying and vigilance.
            Whenever an Angel you control dies, each other player sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(angel44)),
        triggered(on(EventPattern.ZoneChange(and(sub("Angel"), you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Not(PlayerFilter.You))), "player", listOf(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Bound("player")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
    )

    // CR 714.2, 603.7 (a delayed effect lasting this turn), 106.4 (mana lasts, kept until end of turn)
    @Test
    fun theBloodskyMassacre() = card(
        name = "Khm15 Red Sky Slaughter", cost = "{1}{B}{R}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Create a 2/3 red Demon Berserker creature token with menace.
            II — Whenever a Berserker attacks this turn, you draw a card and you lose 1 life.
            III — Add {R} for each Berserker you control. Until end of turn, you don't lose this mana as steps and phases end.
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Demon Berserker", listOf(Color.Red), 2, 3, listOf(Keyword.Menace)))),
        chapter(2, doing(Effect.CreateDelayedTrigger(on(EventPattern.Attack(sub("Berserker"))),
            Instructions(steps = listOf(draw(1), loseLife(1))), duration = Duration.EndOfTurn, repeats = true))),
        chapter(3, doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!, times = count(and(sub("Berserker"), you))),
            keptUntil = Duration.EndOfTurn), Players.You))),
    )

    // CR 603.4 (intervening if), 119.3 / 118.5, 111.2: each end step, gained 4 or more life this turn
    @Test
    fun valkyrieHarbinger() = card(
        name = "Khm15 Dawn Herald", cost = "{4}{W}{W}", type = "Creature — Angel Cleric", pt = "4/5",
        text = """
            Flying
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            At the beginning of each end step, if you gained 4 or more life this turn, create a 4/4 white Angel creature token with flying and vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(angel44),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 4, measure = Measure.Amount)),
    )

    // CR 702.2... snow permanents (205.4g), 120.3 (damage), 608.2 (instead)
    @Test
    fun frostBite() = card(
        name = "Khm15 Cold Snap", cost = "{R}", type = "Snow Instant",
        text = "This spell deals 2 damage to target creature or planeswalker. If you control three or more snow permanents, it deals 3 damage instead.",
    ) parsesTo abilities(
        spell(ifThen(Condition.Exists(and(ObjectFilter.Super(Supertype.Snow), permanentFilter, you), atLeast = 3),
            damage(3, toObjects(target("permanent"))), otherwise = listOf(damage(2, toObjects(target("permanent"))))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 120.3, 603.4 / 608.2c: it gets +5/+0 only if it is a creature that was dealt damage
    @Test
    fun provokeTheTrolls() = card(
        name = "Khm15 Rile the Giants", cost = "{3}{R}", type = "Instant",
        text = "This spell deals 3 damage to any target. If a creature is dealt damage this way, it gets +5/+0 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.DealDamage(toAny, n(3), Objects.Self, bind = "dealt")),
            ifThen(Condition.And(listOf(Condition.Compare(Value.Bound("dealt"), Comparison.AtLeast, n(1)), Condition.ObjectMatches(target("any"), creature))),
                pump(target("any"), 5, 0)),
            targets = listOf(anyTarget)),
    )

    // CR 714.2, 701.7 (destroy), 701.23 (search), 702.2 (deathtouch)
    @Test
    fun bindingTheOldGods() = card(
        name = "Khm15 Binding of Titans", cost = "{2}{B}{G}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Destroy target nonland permanent an opponent controls.
            II — Search your library for a Forest card, put it onto the battlefield tapped, then shuffle.
            III — Creatures you control gain deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        chapter(1, destroy(target("permanent")), targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
        chapter(2, search(sub("Forest")), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
        chapter(3, gains(Objects.Each(creatureYouControl), Keyword.Deathtouch)),
    )

    // CR 701.7, 119.1
    @Test
    fun invokeTheDivine() = card(
        name = "Khm15 Call Down Grace", cost = "{2}{W}", type = "Instant",
        text = "Destroy target artifact or enchantment. You gain 4 life.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), gainLife(4), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )
}
