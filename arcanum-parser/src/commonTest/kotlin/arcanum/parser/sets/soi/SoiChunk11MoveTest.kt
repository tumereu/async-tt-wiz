package arcanum.parser.sets.soi

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 11: exiles and returns to hand from the battlefield, a graveyard or a hand, with what happens to the
 * permanent's player. The test cards are invented (D15).
 */
class SoiChunk11MoveTest {
    // CR 406.2, 119.3
    @Test
    fun harrowedUndoing() = card(
        name = "Harrowed Undoing",
        cost = "{1}{W}{B}",
        type = "Instant",
        text = "Exile target nonland permanent. You lose 3 life.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Exile),
            loseLife(3),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    // CR 108.3: "that player" is the owner; CR 608.2c: the condition is checked after the permanent has left
    @Test
    fun cowingRebuff() = card(
        name = "Cowing Rebuff",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target nonland permanent to its owner's hand. Then that player discards a card if you control a Zombie.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Hand),
            ifThen(Condition.Exists(and(sub("Zombie"), you), atLeast = 1), discard(1, Players.OwnerOf(target("permanent")))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    // CR 205.4c: a basic land card has the supertype basic
    @Test
    fun lawnwarden() = card(
        name = "Lawnwarden",
        cost = "{G}",
        type = "Creature — Human Druid",
        pt = "1/1",
        text = "{1}{G}: Return target basic land card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}{G}")),
            move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(ObjectFilter.Super(Supertype.Basic), land))),
        ),
    )

    // CR 400.7: "it" is the card it became in the graveyard, and "another" excludes that card; CR 603.3d: the target is chosen before {X}
    // is paid, so X is that card's mana value
    @Test
    fun unyieldingDead() = card(
        name = "Unyielding Dead",
        cost = "{B}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature dies, you may pay {B}. If you do, return it to its owner's hand.
            When this creature dies, you may pay {X}. If you do, return another target Zombie creature card with mana value X from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(
            diesSelf,
            Step.Pay(manaCost("{B}"), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), move(Objects.EventObject(EventRole.After), Zone.Hand)),
        ),
        triggered(
            diesSelf,
            Step.Pay(
                Cost(listOf(CostPart.Mana(ManaCost.parse("{X}")!!, x = Value.Of(NumericProperty.ManaValue, target("card"), Combine.Single)))),
                bind = "paid",
                payer = Players.You,
            ),
            ifThen(Condition.Did("paid"), move(target("card"), Zone.Battlefield)),
            targets = listOf(slot("card", inYourGraveyard(not(ObjectFilter.Is(Objects.SelfAfter)), sub("Zombie"), creature))),
        ),
    )

    // CR 608.2d: chosen as it resolves, no targets; CR 608.2m: the spell puts itself into the library while it resolves
    @Test
    fun harvestsRemembered() = card(
        name = "Harvests Remembered",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = "Return any number of cards with different mana values from your graveyard to your hand. " +
            "Put Harvests Remembered on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(
            Step.Choose(
                Choice.Objects(inYourGraveyard(cardFilter), n(0), null, distinct = SharedQuality.Number(NumericProperty.ManaValue)),
                bind = "chosen",
                chooser = Players.You,
            ),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Self, Zone.Library, position = -1),
        ),
    )

    // CR 115.1: any player's graveyard; CR 111.1
    @Test
    fun lurchHome() = card(
        name = "Lurch Home",
        cost = "{B}",
        type = "Sorcery",
        text = "Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token. You gain 2 life.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Exile, postBind = "exiled"),
            create(zombie),
            gainLife(2),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))),
        ),
    )

    // CR 109.2: "target Spirit" is a permanent, itself included
    @Test
    fun phantomHerder() = card(
        name = "Phantom Herder",
        cost = "{2}{W}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = """
            Flying
            {1}{U}: Return target Spirit you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(
            cost(mana("{1}{U}")),
            move(target("Spirit"), Zone.Hand),
            targets = listOf(slot("Spirit", and(sub("Spirit"), you))),
        ),
    )

    // CR 603.5: whether to return it is chosen as the ability resolves
    @Test
    fun unshakenMason() = card(
        name = "Unshaken Mason",
        cost = "{2}{G}",
        type = "Creature — Human",
        pt = "2/3",
        text = "When this creature enters, you may return target land card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(land))),
        ),
    )

    // CR 608.2h: the controller it last had on the battlefield
    @Test
    fun girderRupture() = card(
        name = "Girder Rupture",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Exile target artifact or land. Girder Rupture deals 2 damage to that permanent's controller.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Exile),
            damage(2, Recipients(players = Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(artifact, land))),
        ),
    )

    // CR 608.2d: the opponent chooses the cards; CR 602.5d (only as a sorcery)
    @Test
    fun urnOfSpite() = card(
        name = "Urn of Spite",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "{1}{B}, Sacrifice this enchantment: Target opponent exiles two cards from their hand. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}{B}"), sacrificeSelf),
            Step.Choose(
                Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))), n(2), n(2)),
                bind = "chosen",
                chooser = Players.Target("opponent"),
            ),
            move(Objects.Bound("chosen"), Zone.Exile),
            targets = listOf(targetOpponent),
            rules = asSorcery,
        ),
    )
}
