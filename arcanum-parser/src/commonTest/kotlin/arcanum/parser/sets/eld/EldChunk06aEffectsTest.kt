package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 06a: an optional payment in an attack trigger pumping by the number of opponents, any number of creature cards put on top of the
 * library, a creature card from any graveyard put onto the battlefield under its owner's control, up to X cards returned that become 4/4
 * creatures if X is 6 or more, and a noncreature card from outside the game. */
class EldChunk06aEffectsTest {
    // CR 611.3a (flying only during your turn), 508.1m (attack trigger), 118.12 ("you may pay … If you do"), 608.2h (X, the number of opponents,
    // fixed as it resolves), 102.2
    @Test
    fun embrethSkyblazer() = card(
        name = "Cinderhall Skyrider",
        cost = "{3}{R}",
        type = "Creature — Human Knight",
        pt = "4/3",
        text = """
            During your turn, this creature has flying.
            Whenever this creature attacks, you may pay {2}{R}. If you do, creatures you control get +X/+0 until end of turn, where X is the number of opponents you have.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.YourTurn),
        triggered(attacksSelf,
            Step.Pay(manaCost("{2}{R}"), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"),
                untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.ModifyPowerToughness(Value.CountPlayers(Players.Each(PlayerFilter.Opponent)), n(0))))),
    )

    // CR 115.6 (any number of targets: zero or more), 401.4 (cards put on top of the library together are ordered by their owner), 121.1
    @Test
    fun foreverYoung() = card(
        name = "Rewound Youth",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Put any number of target creature cards from your graveyard on top of your library.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Library, position = 0), draw(1),
            targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = null))),
    )

    // CR 602.1 (activated abilities), 702.19 (trample), 702.10 (haste), 122.1, 119.1, 121.1; 110.2 (the card from any graveyard enters under its
    // owner's control), 400.7 (it's a new object)
    @Test
    fun kenrithTheReturnedKing() = card(
        name = "Halvard, the Restored Sovereign",
        cost = "{4}{W}",
        type = "Legendary Creature — Human Noble",
        pt = "5/5",
        text = """
            {R}: All creatures gain trample and haste until end of turn.
            {1}{G}: Put a +1/+1 counter on target creature.
            {2}{W}: Target player gains 5 life.
            {3}{U}: Target player draws a card.
            {4}{B}: Put target creature card from a graveyard onto the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        activated(manaCost("{R}"), gains(Objects.Each(creature), Keyword.Trample, Keyword.Haste)),
        activated(manaCost("{1}{G}"), counters(target("creature")), targets = listOf(slot("creature", creature))),
        activated(manaCost("{2}{W}"), gainLife(5, Players.Target("player")), targets = listOf(targetPlayer)),
        activated(manaCost("{3}{U}"), draw(1, Players.Target("player")), targets = listOf(targetPlayer)),
        activated(manaCost("{4}{B}"),
            move(target("card"), Zone.Battlefield, postBind = "returned", controller = Players.OwnerOf(target("card"))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 107.3a, 601.2c (up to X targets, X announced), 115.6; 205.1b, 613.1d, 613.4b (if X is 6 or more, the returned permanents are also 4/4
    // creatures, for as long as they stay: they are new objects, CR 400.7, 611.2a); reaudit2 fixes 05: they are as they enter, not after (CR 611.2e)
    @Test
    fun danceOfTheManse() = card(
        name = "Waltz of the Estate",
        cost = "{X}{W}{U}",
        type = "Sorcery",
        text = "Return up to X target artifact and/or non-Aura enchantment cards each with mana value X or less from your graveyard to the battlefield. " +
            "If X is 6 or more, those permanents are 4/4 creatures in addition to their other types.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Compare(Value.Announced("X"), Comparison.AtLeast, n(6)),
                Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, entersAs = listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)),
                    Mechanic.SetPowerToughness(n(4), n(4)))), postBind = "returned")),
                otherwise = listOf(move(target("card"), Zone.Battlefield, postBind = "returned"))),
            targets = listOf(TargetSlot("card", TargetKind.Objects(inYourGraveyard(
                or(artifact, and(not(sub("Aura")), enchantment)), ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))),
                min = n(0), max = Value.Announced("X"))),
            announced = listOf("X")),
    )

    // CR 702.9 (flying), 602.1 (discard two cards as a cost), 715.3 (Adventure); 400.11a (a card you own from outside the game, here only a
    // noncreature one), 701.20a (reveal)
    @Test
    fun faeOfWishes() = cardFaces(Layout.Adventure,
        card(name = "Sprite of Boons", cost = "{1}{U}", type = "Creature — Faerie Wizard", pt = "1/4",
            text = """
                Flying
                {1}{U}, Discard two cards: Return this creature to its owner's hand.
            """,
        ) to abilities(
            Keyword.Flying,
            activated(cost(mana("{1}{U}"), CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))), move(Objects.Self, Zone.Hand)),
        ),
        card(name = "Boon Granted", cost = "{3}{U}", type = "Sorcery — Adventure",
            text = "You may reveal a noncreature card you own from outside the game and put it into your hand.",
        ) to abilities(
            spell(
                Step.Choose(Choice.Objects(not(creature), n(0), n(1), from = Objects.Each(and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                    bind = "chosen", chooser = Players.You),
                doing(Effect.Reveal(Objects.Bound("chosen"))),
                move(Objects.Bound("chosen"), Zone.Hand)),
        ),
    )
}
