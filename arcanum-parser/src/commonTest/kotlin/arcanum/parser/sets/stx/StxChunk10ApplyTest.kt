package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk10ApplyTest {
    private val creatureSlot = slot("creature", creature)
    private val spiritToken = creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2)

    // CR 118.12 (an optional payment of life), 603.4 ("if you do"), 702.9 (flying)
    @Test
    fun arrogantPoet() = card(
        name = "Haughty Rhymer",
        cost = "{1}{B}",
        type = "Creature — Human Warlock",
        pt = "2/1",
        text = "Whenever this creature attacks, you may pay 2 life. If you do, it gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost(CostPart.PayLife(n(2))), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), gains(Objects.Self, Keyword.Flying))),
    )

    // CR 702.17 (reach), 122.1 (counters)
    @Test
    fun bigPlay() = card(
        name = "Grand Gesture",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains reach until end of turn. Put a +1/+1 counter on it. (A creature with reach can block creatures with flying.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Reach)), counters(target("creature")), targets = listOf(creatureSlot)),
    )

    // CR 506.2 / 508.1 (attacking creatures), 205.3m (creature type)
    @Test
    fun bloodAgeGeneral() = card(
        name = "Crimson Era Marshal",
        cost = "{1}{R}",
        type = "Creature — Spirit Warrior",
        pt = "2/2",
        text = "{T}: Attacking Spirits get +1/+0 until end of turn.",
    ) parsesTo abilities(
        activated(cost(tap), pump(Objects.Each(and(attacking, sub("Spirit"))), 1, 0)),
    )

    // CR 702.19 (trample), 121.1 (drawing)
    @Test
    fun chargeThrough() = card(
        name = "Rush Forward",
        cost = "{G}",
        type = "Instant",
        text = """
            Target creature gains trample until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Trample), draw(1), targets = listOf(creatureSlot)),
    )

    // CR 507.1 (beginning of combat), 702.20 (vigilance)
    @Test
    fun combatProfessor() = card(
        name = "Skirmish Lecturer",
        cost = "{3}{W}",
        type = "Creature — Bird Cleric",
        pt = "2/3",
        text = """
            Flying
            At the beginning of combat on your turn, target creature you control gets +1/+0 and gains vigilance until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 1, 0, has(Keyword.Vigilance)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 700.2 (modes), 208.1 (power)
    @Test
    fun defendTheCampus() = card(
        name = "Guard the Quad",
        cost = "{3}{W}",
        type = "Instant",
        text = """
            Choose one —
            • Creatures you control get +1/+1 until end of turn.
            • Destroy target creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(Objects.Each(creatureYouControl), 1, 1)),
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
        ))),
    )

    // CR 509.1b (can't block), 602.5 (tap cost), 702.10 (haste)
    @Test
    fun hallMonitor() = card(
        name = "Corridor Warden",
        cost = "{R}",
        type = "Creature — Lizard Shaman",
        pt = "1/1",
        text = """
            Haste
            {1}{R}, {T}: Target creature can't block this turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(mana("{1}{R}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(creatureSlot)),
    )

    // CR 113.2c: the granted trigger returns the card that died (CR 400.7) under its owner's control; 702.2 (deathtouch)
    @Test
    fun infuseWithVitality() = card(
        name = "Vital Infusion",
        cost = "{B}{G}",
        type = "Instant",
        text = """
            Until end of turn, target creature gains deathtouch and "When this creature dies, return it to the battlefield tapped under its owner's control."
            You gain 2 life.
        """,
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.GainAbilities(listOf(Keyword.Deathtouch,
            triggered(diesSelf, move(enteredOne, Zone.Battlefield, tapped = true, controller = Players.OwnerOf(enteredOne)))))),
            gainLife(2),
            targets = listOf(creatureSlot)),
    )

    // CR 603.7c (a delayed trigger for this turn on that creature), 111.4
    @Test
    fun makeYourMark() = card(
        name = "Leave a Legacy",
        cost = "{R/W}",
        type = "Instant",
        text = "Target creature gets +1/+0 until end of turn. When that creature dies this turn, create a 3/2 red and white Spirit creature token.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.ZoneChange(ObjectFilter.Is(target("creature")), from = Zone.Battlefield, to = Zone.Graveyard)),
                Instructions(steps = listOf(create(spiritToken))), duration = Duration.EndOfTurn)),
            targets = listOf(creatureSlot)),
    )

    // CR 603.2 (triggers on each attacking creature), 208.1, 702.19
    @Test
    fun masterSymmetrist() = card(
        name = "Balanced Geometer",
        cost = "{2}{G}{G}",
        type = "Creature — Rhino Druid",
        pt = "4/4",
        text = """
            Reach
            Whenever a creature you control with power equal to its toughness attacks, it gains trample until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(on(EventPattern.Attack(and(creatureYouControl, ObjectFilter.Power(Comparison.Equal, Value.Of(NumericProperty.Toughness, Objects.Tested, Combine.Single))))),
            gains(Objects.EventObject(EventRole.Object), Keyword.Trample)),
    )

    // CR 712.2 (modal double-faced), 701.8 (destroy), 702.12 (indestructible), 608.2d (choosing as it resolves)
    @Test
    fun selflessGlyphweaver() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Devoted Weaver",
            cost = "{2}{W}",
            type = "Creature — Human Cleric",
            pt = "2/3",
            text = "Exile this creature: Creatures you control gain indestructible until end of turn.",
        ) to abilities(
            activated(cost(CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), gains(Objects.Each(creatureYouControl), Keyword.Indestructible)),
        ),
        card(
            name = "Vain Reckoning",
            cost = "{5}{B}{B}{B}",
            type = "Sorcery",
            text = "Choose a creature or planeswalker, then destroy all other creatures and planeswalkers.",
        ) to abilities(
            spell(
                Step.Choose(Choice.Objects(or(creature, ObjectFilter.Type(CardType.Planeswalker)), n(1), n(1)), bind = "chosen", chooser = Players.You),
                destroy(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("chosen"))), or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
            ),
        ),
    )

    // CR 700.2d (choose two, different modes), 701.8, 701.21 (sacrifice), 120.3 (life loss)
    @Test
    fun silverquillCommand() = card(
        name = "Quill and Ink Directive",
        cost = "{2}{W}{B}",
        type = "Sorcery",
        text = """
            Choose two —
            • Target creature gets +3/+3 and gains flying until end of turn.
            • Return target creature card with mana value 2 or less from your graveyard to the battlefield.
            • Target player draws a card and loses 1 life.
            • Target opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(target("creature"), 3, 3, has(Keyword.Flying)), targets = listOf(creatureSlot)),
            mode(move(target("card"), Zone.Battlefield),
                targets = listOf(slot("card", and(creature, manaValue(Comparison.AtMost, 2), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            mode(draw(1, Players.Target("player")), loseLife(1, Players.Target("player")), targets = listOf(targetPlayer)),
            mode(
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Target("opponent")),
                Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
                targets = listOf(targetOpponent)),
            min = 2, max = 2,
        ))),
    )

    // CR 613.4b (setting base power and toughness)
    @Test
    fun squareUp() = card(
        name = "Even It Out",
        cost = "{1}{G/U}",
        type = "Instant",
        text = "Target creature has base power and toughness 4/4 until end of turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.SetPowerToughness(n(4), n(4))), targets = listOf(creatureSlot)),
    )

    // CR 118.3 (exiling a card from your graveyard as a cost), 702.9
    @Test
    fun stoneriseSpirit() = card(
        name = "Cairn Spirit",
        cost = "{1}{W}",
        type = "Creature — Spirit Bird",
        pt = "1/2",
        text = """
            Flying
            {4}, Exile a card from your graveyard: Target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{4}"), CostPart.Exile(CostObjects.Choose(cardFilter, count = n(1)), from = Zone.Graveyard)),
            gains(target("creature"), Keyword.Flying), targets = listOf(creatureSlot)),
    )
}
