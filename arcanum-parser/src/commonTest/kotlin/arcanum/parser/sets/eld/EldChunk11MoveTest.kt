package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** ELD chunk 11: moves (returns to hand, exile until leaves), play-from-exile permissions, two Adventure cards, a returning graveyard card. */
class EldChunk11MoveTest {
    private val faerie = creatureToken("Faerie", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying))

    // CR 603.2 (enters trigger), 400.7 (a new object), 701.? return to hand
    @Test
    fun graveyardKnightReturner() = card(
        name = "Gravemoor Witch",
        cost = "{4}{B}",
        type = "Creature — Human Warlock",
        pt = "3/4",
        text = "When this creature enters, return target Knight card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(sub("Knight"))))),
    )

    // CR 113.6m (works from the graveyard), 603.2 + 603.2c ("for the first time each turn"), 119.3 (life gain)
    @Test
    fun skeletalKnightComesBack() = card(
        name = "Restless Bone Knight",
        cost = "{B/G}{B/G}{B/G}{B/G}",
        type = "Creature — Skeleton Knight",
        pt = "4/2",
        text = """
            Haste
            When you gain life for the first time each turn, return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(Trigger.On(listOf(EventPattern.GainLife(PlayerFilter.You)), nthThisTurn = 1),
            move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 305.2 (an additional land play), 611.2a/c (the permission lasts until the end of your next turn), 406.3 (exile)
    @Test
    fun wildsExplorationSorcery() = card(
        name = "Dash for the Frontier",
        cost = "{3}{R}{G}",
        type = "Sorcery",
        text = """
            Exile the top five cards of your library. You may play cards exiled this way until the end of your next turn.
            You may play an additional land this turn.
        """,
    ) parsesTo abilities(spell(
        move(Objects.LibraryCards(Players.You, n(5), fromTop = true), Zone.Exile, postBind = "exiled").thisWay(),
        doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
            Affected.Objects(Objects.Bound("exiled")), Duration.UntilEndOfYourNextTurn)),
        doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(1)), Affected.Players(Players.You), Duration.EndOfTurn)),
    ))

    // CR 610.3 (exile until it leaves the battlefield), 603.6a, 202.3 (mana value)
    @Test
    fun containmentArtifact() = card(
        name = "Quartz Casket",
        cost = "{1}{W}",
        type = "Artifact",
        text = "When this artifact enters, exile target creature an opponent controls with mana value 3 or less until this artifact leaves the battlefield.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", and(creature, opponents, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 603.4 (intervening if), 701.? return to hand
    @Test
    fun scavengingMerfolk() = card(
        name = "Moonlit Gleaners",
        cost = "{5}{U}",
        type = "Creature — Merfolk Rogue",
        pt = "4/5",
        text = "When this creature enters, if you control an artifact or enchantment, return target creature an opponent controls to its owner's hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(creature, opponents))),
            interveningIf = Condition.Exists(and(or(artifact, enchantment), you), atLeast = 1)),
    )

    // CR 716.2 (Adventure faces), 702.15 (lifelink), 400.7 (it is a new object in the library), 119.3, 701.8 (destroy)
    @Test
    fun murderousHorsemanRider() = cardFaces(Layout.Adventure,
        card(
            name = "Graveborne Rider",
            cost = "{1}{B}{B}",
            type = "Creature — Zombie Knight",
            text = """
                Lifelink
                When this creature dies, put it on the bottom of its owner's library.
            """,
            pt = "2/3",
        ) to abilities(
            Keyword.Lifelink,
            triggered(diesSelf, Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Library, libraryPosition = -1)))),
        ),
        card(
            name = "Final Stride",
            cost = "{1}{B}{B}",
            type = "Instant — Adventure",
            text = "Destroy target creature or planeswalker. You lose 2 life. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(destroy(target("permanent")), loseLife(2),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))))),
    )

    // CR 716.2 (Adventure faces), 400.7
    @Test
    fun peasantShepherd() = cardFaces(Layout.Adventure,
        card(name = "Pasture Keeper", cost = "{1}{W}", type = "Creature — Human Peasant", pt = "3/1") to abilities(),
        card(
            name = "Safe Passage Home",
            cost = "{W}",
            type = "Instant — Adventure",
            text = "Return target permanent you control to its owner's hand. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(permanentFilter, you))))),
    )

    // CR 107.3 (X in a spell), 202.3, 111.1 (create tokens), 702.9 (flying)
    @Test
    fun faeriesInExchange() = card(
        name = "Swapped by the Sprites",
        cost = "{X}{U}{U}",
        type = "Sorcery",
        text = "Return target creature with mana value X to its owner's hand. You create X 1/1 blue Faerie creature tokens with flying.",
    ) parsesTo abilities(spell(
        move(target("creature"), Zone.Hand),
        create(faerie, Value.Announced("X")),
        targets = listOf(slot("creature", and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))),
        announced = listOf("X"),
    ))

    // CR 120.2 (damage from a source), 603.2, 406.3, 611.2a (may play this turn), 602.2 (activated, tap)
    @Test
    fun pingingKnightCaptain() = card(
        name = "Sir Kestrel the Reckless",
        cost = "{3}{R}{R}",
        type = "Legendary Creature — Human Knight",
        pt = "3/3",
        text = """
            Whenever Sir Kestrel the Reckless or an instant or sorcery spell you control deals damage to a player, exile the top card of your library. You may play that card this turn.
            {T}: Sir Kestrel the Reckless deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(or(ObjectFilter.Is(Objects.Self), and(or(instant, sorcery), spellFilter, you)), RecipientFilter(players = PlayerFilter.Any))),
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
        activated(cost(tap), damage(n(1), toAny), targets = listOf(anyTarget)),
    )

    // CR 701.? exile, 121.1 (draw)
    @Test
    fun exileAndDraw() = card(
        name = "Fond Farewell Kiss",
        cost = "{2}{W}{W}",
        type = "Instant",
        text = """
            Exile target artifact or enchantment.
            Draw a card.
        """,
    ) parsesTo abilities(spell(
        doing(Effect.Move(target("permanent"), to = Destination(Zone.Exile))), draw(1),
        targets = listOf(slot("permanent", or(artifact, enchantment))),
    ))
}
