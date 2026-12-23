package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 10: draw wordings (cast and combat-damage triggers, X cards, loot effects, Adventure faces, a planeswalker). */
class EldChunk10DrawTest {
    private val nonHuman = not(sub("Human"))
    private val yourHandLand = ObjectFilter.And(listOf(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    // CR 603.2 (cast trigger), 121.1 (draw), 701.? "then you may put": a land card from your hand onto the battlefield (CR 400.7), 602.2 (activated)
    @Test
    fun chulaneLikeStoryteller() = card(
        name = "Brindle Storyteller",
        cost = "{2}{G}{W}{U}",
        type = "Legendary Creature — Human Druid",
        pt = "2/4",
        text = """
            Vigilance
            Whenever you cast a creature spell, draw a card, then you may put a land card from your hand onto the battlefield.
            {3}, {T}: Return target creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(youCast(creature),
            draw(1),
            Step.Choose(Choice.Objects(yourHandLand, n(0), n(1)), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield)))),
        activated(cost(mana("{3}"), tap), move(target("creature"), Zone.Hand),
            targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 603.2 (cast trigger), 716.2a (a creature spell that has an Adventure), 121.1
    @Test
    fun innkeeperOfTales() = card(
        name = "Hearthside Innkeeper",
        cost = "{G}",
        type = "Creature — Human Peasant",
        pt = "1/1",
        text = "Whenever you cast a creature spell that has an Adventure, draw a card. (It doesn't need to have gone on the adventure first.)",
    ) parsesTo abilities(
        triggered(youCast(and(creature, spellFilter, ObjectFilter.HasAdventure)), draw(1)),
    )

    // CR 716.2 (Adventure faces), 702.2 (deathtouch), 121.1 and 119.3 (draw and lose life in one instruction list)
    @Test
    fun foulmireLikeKnight() = cardFaces(Layout.Adventure,
        card(
            name = "Mirefen Knight",
            cost = "{B}",
            type = "Creature — Zombie Knight",
            text = "Deathtouch",
            pt = "1/1",
        ) to abilities(Keyword.Deathtouch),
        card(
            name = "Dark Insight",
            cost = "{2}{B}",
            type = "Instant — Adventure",
            text = "You draw a card and you lose 1 life. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(draw(1), loseLife(1))),
    )

    // CR 107.3a/107.3m (X of a permanent's enter trigger is the X it was cast with), 121.1, 603.2 (cast trigger), 701.21a (tap)
    @Test
    fun wizenedGadfly() = card(
        name = "Gadfly the Wizened",
        cost = "{X}{U}{U}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/3",
        text = """
            When this creature enters, draw X cards.
            Whenever you cast a blue spell, tap target nonland permanent an opponent controls.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.Draw(Players.You, Value.CastX(Objects.Self)))),
        triggered(youCast(ObjectFilter.OfColor(Color.Blue)), tapIt(target("permanent")),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
    )

    // CR 603.6a (enters trigger), 111.10 (Food), 605.1a (mana ability that sacrifices), 119.1 (gain life)
    @Test
    fun silverEgg() = card(
        name = "Silver Egg",
        cost = "{2}",
        type = "Artifact — Food",
        text = """
            When this artifact enters, draw a card.
            {1}, {T}, Sacrifice this artifact: Add one mana of any color.
            {2}, {T}, Sacrifice this artifact: You gain 3 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        activated(cost(mana("{1}"), tap, sacrificeSelf), add(anyOneColor(1))),
        activated(cost(mana("{2}"), tap, sacrificeSelf), gainLife(3)),
    )

    // CR 603.2c (one or more creatures dealing combat damage trigger once), 510.2, 121.1
    @Test
    fun keeperOfTales() = card(
        name = "Warden of Tales",
        cost = "{3}{G}{G}",
        type = "Creature — Cat",
        pt = "4/5",
        text = "Whenever one or more non-Human creatures you control deal combat damage to a player, draw a card.",
    ) parsesTo abilities(
        triggered(
            Trigger.On(listOf(EventPattern.Damage(and(nonHuman, creatureYouControl), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                oneOrMore = true, batchPerPlayer = true),
            draw(1)),
    )

    // CR 603.2 (enters or attacks: one trigger), 701.9 (discard), 121.1, 608.2c ("if you do" refers to the optional discard)
    @Test
    fun lochDrake() = card(
        name = "Marsh Drake",
        cost = "{U/R}{U/R}{U/R}{U/R}",
        type = "Creature — Dragon",
        pt = "3/2",
        text = """
            Flying
            Whenever this creature enters or attacks, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersOrAttacksSelf, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 716.2 (Adventure faces), 602.2 (discard as a cost), 701.9 (discard), 608.2c
    @Test
    fun merchantOfTheMeadow() = cardFaces(Layout.Adventure,
        card(
            name = "Peddler of the Meadow",
            cost = "{2}{R}",
            type = "Creature — Human Peasant",
            text = "{2}{R}, Discard a card: Draw a card.",
            pt = "2/3",
        ) to abilities(activated(cost(mana("{2}{R}"), discardACard), draw(1))),
        card(
            name = "Windfall Haggle",
            cost = "{R}",
            type = "Instant — Adventure",
            text = "You may discard a card. If you do, draw a card. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), draw(1)))),
    )

    // CR 700.2 (modal), 121.1, 208.1 (power), 611.2c (until end of turn, only the creatures at resolution)
    @Test
    fun returnOfTheWildKeeper() = card(
        name = "Return of the Wildkeeper",
        cost = "{4}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Draw cards equal to the greatest power among non-Human creatures you control.
            • Non-Human creatures you control get +3/+3 until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(Step.Do(Effect.Draw(Players.You, Value.Of(NumericProperty.Power, Objects.Each(and(nonHuman, creatureYouControl)), Combine.Greatest)))),
            mode(pump(Objects.Each(and(nonHuman, creatureYouControl)), 3, 3)),
        ),
    )

    // CR 603.2 (one trigger for this creature or another), 121.1, 701.9, 608.2c
    @Test
    fun sageOfTheCascade() = card(
        name = "Sage of the Cascade",
        cost = "{4}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/5",
        text = "Whenever this creature or another non-Human creature you control enters, you may draw a card. If you do, discard a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(or(ObjectFilter.Is(Objects.Self), and(another, nonHuman, creatureYouControl)), to = Zone.Battlefield)),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), discard(1))),
    )

    // CR 503.1 (upkeep), 101.4 (each player), 121.1, 119.3
    @Test
    fun stormfistCrusader() = card(
        name = "Stormblade Crusader",
        cost = "{B}{R}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            Menace
            At the beginning of your upkeep, each player draws a card and loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), draw(1, eachPlayer), loseLife(1, eachPlayer)),
    )

    // CR 606 (loyalty abilities), 121.1, 701.9, 611.2c, 603.12 (reflexive trigger, "when you do", only when a card was drawn: war fixes 3,
    // this encoded it unchecked; a draw from an empty library draws nothing, CR 121.1, 121.4), 702.7 first strike, 702.19 trample
    @Test
    fun theRoyalHeirs() = card(
        name = "The Royal Heirs",
        cost = "{1}{U}{R}",
        type = "Legendary Planeswalker — Will Rowan",
        loyalty = "5",
        text = """
            [+1]: Draw a card, then discard a card.
            [+1]: Target creature gets +2/+0 and gains first strike and trample until end of turn.
            [−8]: Draw four cards. When you do, The Royal Heirs deals damage to any target equal to the number of cards in your hand.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), discard(1)),
        loyalty(1, pump(target("creature"), 2, 0, has(Keyword.FirstStrike, Keyword.Trample)), targets = listOf(slot("creature", creature))),
        loyalty(-8, Step.Do(Effect.Draw(Players.You, n(4), postBind = "done this way")), ifThen(Condition.NonEmpty("done this way"),
            reflexive(damage(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), toAny), targets = listOf(anyTarget)))),
    )
}
