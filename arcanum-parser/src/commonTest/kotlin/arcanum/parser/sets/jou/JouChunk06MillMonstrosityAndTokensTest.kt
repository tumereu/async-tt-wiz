package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 06: mill (CR 701.17), monstrosity (CR 701.37), and single cards' mana, costs, restrictions and tokens. */
class JouChunk06MillMonstrosityAndTokensTest {
    private val eachPlayer: Players = Players.Each(PlayerFilter.Any)
    private fun monstrosity(count: Value): Step = doing(Effect.Action(KeywordAction.Monstrosity(count)))
    /** "When this creature becomes monstrous" (CR 701.37b) */
    private val becomesMonstrous: Trigger = on(EventPattern.GotMark(ObjectMark.Monstrous, ObjectFilter.Is(Objects.Self)))
    private val x: Value = Value.Announced("X")

    // CR 503.1a, 701.17a, 602.2b: the creature is exiled from the battlefield as a cost
    @Test
    fun loomfateSpinner() = card(
        name = "Loomfate Spinner",
        cost = "{1}{B}{G}",
        type = "Enchantment Creature — Spider",
        pt = "2/3",
        text = """
            Reach
            At the beginning of your upkeep, mill two cards. (Put the top two cards of your library into your graveyard.)
            {1}{B}{G}, Exile this creature: Return target card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), mill(2)),
        activated(cost(mana("{1}{B}{G}"), CostPart.Exile(CostObjects.Self, Zone.Battlefield)), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(cardFilter)))),
    )

    // CR 700.4, 701.17a
    @Test
    fun vineboundCarouser() = card(
        name = "Vinebound Carouser",
        cost = "{1}{B}",
        type = "Creature — Zombie Satyr",
        pt = "1/3",
        text = "When this creature dies, each player mills three cards.",
    ) parsesTo abilities(triggered(diesSelf, mill(3, eachPlayer)))

    // CR 701.37c: X of the trigger is the X announced for the monstrosity, in the number of tokens and in their power and toughness
    @Test
    fun spawnheartHydra() = card(
        name = "Spawnheart Hydra",
        cost = "{4}{G}{G}",
        type = "Creature — Hydra",
        pt = "7/7",
        text = """
            {X}{X}{G}: Monstrosity X. (If this creature isn't monstrous, put X +1/+1 counters on it and it becomes monstrous.)
            When this creature becomes monstrous, create X X/X green Hydra creature tokens.
        """,
    ) parsesTo abilities(
        Ability.Activated(manaCost("{X}{X}{G}"), Instructions(steps = listOf(monstrosity(x)), announced = listOf("X")), anyTime),
        triggered(becomesMonstrous, create(TokenSpec.Defined(FaceDefinition("Hydra Token", colorIndicator = listOf(Color.Green),
            types = listOf(CardType.Creature), subtypes = listOf(Subtype("Hydra")), power = PrintedNumber.X, toughness = PrintedNumber.X),
            power = Value.EventX, toughness = Value.EventX), count = Value.EventX)),
    )

    // CR 510.2, 603.2c: combat damage from several creatures at once is one time you're dealt it; CR 701.37b (monstrous)
    @Test
    fun swarmhideColossus() = card(
        name = "Swarmhide Colossus",
        cost = "{2}{G}{G}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            When you're dealt combat damage, sacrifice this creature.
            {4}{G}{G}: Monstrosity 2. (If this creature isn't monstrous, put two +1/+1 counters on it and it becomes monstrous.)
            As long as this creature is monstrous, it has reach.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You), combat = true)), oneOrMore = true), sacrificeIt),
        activated(manaCost("{4}{G}{G}"), monstrosity(n(2))),
        static(has(Keyword.Reach), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(Status.Marked(ObjectMark.Monstrous)))),
    )

    // CR 120.3, 608.2f: one instruction, so all of it is dealt at once
    @Test
    fun cinderhowlHound() = card(
        name = "Cinderhowl Hound",
        cost = "{4}{R}",
        type = "Creature — Dog",
        pt = "4/3",
        text = """
            {5}{R}{R}: Monstrosity 1. (If this creature isn't monstrous, put a +1/+1 counter on it and it becomes monstrous.)
            When this creature becomes monstrous, it deals 2 damage to each opponent and each creature they control.
        """,
    ) parsesTo abilities(
        activated(manaCost("{5}{R}{R}"), monstrosity(n(1))),
        triggered(becomesMonstrous, damage(2, Recipients(players = Players.Each(PlayerFilter.Opponent), objects = Objects.Each(creatureOpponentControls)))),
    )

    // CR 605.1b, 106.12a: a triggered mana ability; the player who tapped the land adds the mana
    @Test
    fun edictOfTheVerdantSeason() = card(
        name = "Edict of the Verdant Season",
        cost = "{3}{G}{G}",
        type = "Enchantment",
        text = """
            Flash
            Whenever a player taps a land for mana, that player adds one mana of any type that land produced.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(on(EventPattern.Tap(land, forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(n(1))), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // CR 601.2b, 601.2h, 608.2h: the sacrificed creature's power as it last was
    @Test
    fun anguishRemembered() = card(
        name = "Anguish Remembered",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Target player discards a number of cards equal to the sacrificed creature's power.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(doing(Effect.Discard(Players.Target("player"), power(Objects.Bound("sacrificed")), ObjectFilter.Any)), targets = listOf(targetPlayer)),
    )

    // CR 611.2d, 402.1: X is the size of your hand
    @Test
    fun grimForethought() {
        val hand = count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))
        card(
            name = "Grim Forethought",
            cost = "{2}{B}",
            type = "Instant",
            text = "Target creature gets -X/-X until end of turn, where X is the number of cards in your hand.",
        ) parsesTo abilities(
            spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(hand, -1), Value.Times(hand, -1))),
                targets = listOf(slot("creature", creature))),
        )
    }

    // CR 611.2c
    @Test
    fun frenzyOfTheThiasos() = card(
        name = "Frenzy of the Thiasos",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = "All creatures get +2/-2 until end of turn.",
    ) parsesTo abilities(spell(pump(Objects.Each(creature), 2, -2)))

    // CR 509.1b
    @Test
    fun tideslipProwler() = card(
        name = "Tideslip Prowler",
        cost = "{U}",
        type = "Creature — Merfolk Rogue",
        pt = "1/1",
        text = "This creature can't be blocked.",
    ) parsesTo abilities(static(Mechanic.CantBeBlocked))

    // CR 702.11c: hexproof on a player
    @Test
    fun votaryOfTheUnseenShield() = card(
        name = "Votary of the Unseen Shield",
        cost = "{1}{W}",
        type = "Enchantment Creature — Human Soldier",
        pt = "2/1",
        text = "You have hexproof. (You can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(playerStatic(Mechanic.CantBeTargeted(by = opponents, hexproof = true)))

    // CR 101.2, 601.2: each player counts their own spells
    @Test
    fun eidolonOfMeasuredWords() = card(
        name = "Eidolon of Measured Words",
        cost = "{2}{W}",
        type = "Enchantment Creature — Spirit",
        pt = "1/4",
        text = "Each player can't cast more than one spell each turn.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(ObjectFilter.Any), players = eachPlayer,
            condition = Condition.HappenedThisTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Is(Players.Affected)), atLeast = 1, measure = Measure.Events)),
    )

    // CR 111.3
    @Test
    fun horncallStampede() = card(
        name = "Horncall Stampede",
        cost = "{4}{R}",
        type = "Sorcery",
        text = "Create two 2/3 red Minotaur creature tokens with haste.",
    ) parsesTo abilities(spell(create(creatureToken("Minotaur", listOf(Color.Red), 2, 3, listOf(Keyword.Haste)), n(2))))

    // CR 111.3, 602.2b: an enchantment creature token
    @Test
    fun threadwiseMystic() = card(
        name = "Threadwise Mystic",
        cost = "{G}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = "{1}{G}, Sacrifice this creature: Create a 1/3 green Spider enchantment creature token with reach. (It can block creatures with flying.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), sacrificeSelf), create(creatureToken("Spider", listOf(Color.Green), 1, 3, listOf(Keyword.Reach),
            types = listOf(CardType.Enchantment, CardType.Creature)))),
    )

    // CR 111.3, 105.2b: tokens of two colors
    @Test
    fun revelOfTheWildVine() = card(
        name = "Revel of the Wild Vine",
        cost = "{3}{R}{R}{G}{G}",
        type = "Sorcery",
        text = "Create four 2/2 red and green Satyr creature tokens with haste.",
    ) parsesTo abilities(spell(create(creatureToken("Satyr", listOf(Color.Red, Color.Green), 2, 2, listOf(Keyword.Haste)), n(4))))
}
