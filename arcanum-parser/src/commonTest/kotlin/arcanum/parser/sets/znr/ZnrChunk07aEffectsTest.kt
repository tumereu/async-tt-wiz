package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class ZnrChunk07aEffectsTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val eventPlayer: ObjectFilter = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))
    private fun bound(name: String): Objects = Objects.Bound(name)
    private fun choose(filter: ObjectFilter, min: Int, max: Int, bind: String, chooser: Players = Players.You, from: Objects? = null): Step =
        Step.Choose(Choice.Objects(filter, n(min), n(max), from = from), bind = bind, chooser = chooser)
    private fun setPt(p: Int, t: Int): Step = untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(n(p), n(t)))
    private val restOnBottom = Destination(Zone.Library, libraryPosition = -1, randomOrder = true)

    // CR 603.4 (intervening if, checked as it triggers and resolves; "another land" is one other than the land whose entering triggered it,
    // "that player" its controller), 400.7 (a land that left and came back is another object)
    @Test
    fun confoundingConundrum() = card(
        name = "Baffling Quandary",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, draw a card.
            Whenever a land an opponent controls enters, if that player had another land enter the battlefield under their control this turn, they return a land they control to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        triggered(enters(and(land, opponents)),
            choose(and(land, eventPlayer), 1, 1, "returned", chooser = Players.EventPlayer),
            move(bound("returned"), Zone.Hand),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(
                and(not(ObjectFilter.Is(Objects.EventObject(EventRole.After))), land, eventPlayer), to = Zone.Battlefield),
                atLeast = 1, measure = Measure.Objects)),
    )

    // CR 608.2d (one of the two, chosen as it resolves), 613.4b (base power and toughness set, layer 7b), 611.2a (until end of turn)
    @Test
    fun masterOfWinds() = card(
        name = "Lord of Gales",
        cost = "{2}{U}{U}",
        type = "Creature — Sphinx Wizard",
        pt = "1/4",
        text = """
            Flying
            When this creature enters, draw two cards, then discard a card.
            Whenever you cast an instant, sorcery, or Wizard spell, you may have this creature's base power and toughness become 4/1 or 1/4 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, draw(2), discard(1)),
        triggered(youCast(or(instant, sorcery, sub("Wizard"))),
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("4/1", "1/4")), bind = "pt", chooser = Players.You),
                ifThen(Condition.Chose("pt", "4/1"), setPt(4, 1), otherwise = listOf(setPt(1, 4))),
            ), player = Players.You)),
    )

    // CR 700.8 (party), 107.1 (three plus that number), 401.4 (the rest on the bottom in a random order)
    @Test
    fun skyclavePlunder() = card(
        name = "Skyruin Pillage",
        cost = "{4}{U}",
        type = "Sorcery",
        text = "Look at the top X cards of your library, where X is three plus the number of creatures in your party. Put three of those cards into your hand and the rest on the bottom of your library in a random order. $partyReminder",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Sum(listOf(n(3), party)), fromTop = true), Players.You, bind = "seen")),
            choose(ObjectFilter.Any, 3, 3, "kept", from = bound("seen")),
            move(bound("kept"), Zone.Hand),
            doing(Effect.Move(Objects.Except(bound("seen"), bound("kept")), restOnBottom)),
        ),
    )

    // CR 604.3, 208.2a (a characteristic-defining ability, in every zone), 205.2a (card types), 107.1 (one plus that number)
    @Test
    fun nighthawkScavenger() = card(
        name = "Duskwing Gleaner",
        cost = "{1}{B}{B}",
        type = "Creature — Vampire Rogue",
        pt = "1+*/3",
        text = """
            Flying, deathtouch, lifelink
            Duskwing Gleaner's power is equal to 1 plus the number of card types among cards in your opponents' graveyards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        Keyword.Lifelink,
        static(Mechanic.SetPowerToughness(Value.Sum(listOf(n(1), Value.CountDistinct(Objects.Each(and(cardFilter, inZone(Zone.Graveyard),
            ObjectFilter.OwnedBy(PlayerFilter.Opponent))), SharedQuality.CardType))), null), characteristicDefining = true),
    )

    // CR 603.2c (once for each creature and player dealt combat damage), 120.3 (that much), 104.3e (an effect that says a player loses the game),
    // 506.3 (a creature attacking a planeswalker or battle isn't attacking its controller), 603.4 (intervening if)
    @Test
    fun angelOfDestiny() = card(
        name = "Seraph of Fortune",
        cost = "{3}{W}{W}",
        type = "Creature — Angel Cleric",
        pt = "2/6",
        text = """
            Flying, double strike
            Whenever a creature you control deals combat damage to a player, you and that player each gain that much life.
            At the beginning of your end step, if you have at least 15 life more than your starting life total, each player this creature attacked this turn loses the game.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.DoubleStrike,
        triggered(on(EventPattern.Damage(and(creature, you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            // CR 608.2f: one action on both players, who gain life simultaneously
            doing(Effect.GainLife(Players.Each(PlayerFilter.Or(listOf(PlayerFilter.You, PlayerFilter.Is(Players.EventPlayer)))), Value.EventAmount))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            doing(Effect.LoseGame(Players.Each(PlayerFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Is(Objects.Self),
                target = RecipientFilter(players = PlayerFilter.Any)))))),
            interveningIf = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.Sum(listOf(Value.StartingLife(Players.You), n(15))))),
    )

    // CR 106.4 (mana empties; this one keeps red), 603.12 (the reflexive trigger, only when some {R} was paid), 107.1b (any amount: 0 or more),
    // 603.10a (it deals the damage as it last existed)
    @Test
    fun leylineTyrant() = card(
        name = "Ley Current Despot",
        cost = "{2}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            You don't lose unspent red mana as steps and phases end.
            When this creature dies, you may pay any amount of {R}. When you do, it deals that much damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        playerStatic(Mechanic.KeepsUnspentMana(listOf(Color.Red))),
        triggered(diesSelf,
            Step.Pay(cost(CostPart.Mana(ManaCost.parse("{R}")!!, timesChosenAs = "times")), payer = Players.You, mandatory = true, bind = "paid"),
            ifThen(Condition.Compare(Value.Bound("times"), Comparison.AtLeast, n(1)),
                reflexive(damage(Value.Bound("times"), toAny), targets = listOf(anyTarget)))),
    )

    // CR 700.8 (party), 122.1 (+1/+1 counters), 608.2h (counted as it resolves)
    @Test
    fun emeriaCaptain() = card(
        name = "Cloudspire Marshal",
        cost = "{3}{W}",
        type = "Creature — Angel Warrior",
        pt = "1/1",
        text = """
            Flying, vigilance
            When this creature enters, put a +1/+1 counter on it for each creature in your party. $partyReminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        triggered(entersSelf, counters(Objects.EventObject(EventRole.After), party)),
    )

    // CR 614.1c (it enters with the counters: a replacement on the card's move, judged by the card's mana value), 401.4 (the rest in a random
    // order); the land face: CR 614.12, 119.4
    @Test
    fun turntimberSymbiosis() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Rootcoil Kinship",
            cost = "{4}{G}{G}{G}",
            type = "Sorcery",
            text = "Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. If that card has mana value 3 or less, it enters with three additional +1/+1 counters on it. Put the rest on the bottom of your library in a random order.",
        ) to abilities(
            spell(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "looked")),
                choose(creature, 0, 1, "chosen", from = bound("looked")),
                ifThen(Condition.ObjectMatches(bound("chosen"), manaValue(Comparison.AtMost, 3)),
                    doing(Effect.Move(bound("chosen"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(3)))))),
                    otherwise = listOf(move(bound("chosen"), Zone.Battlefield))),
                doing(Effect.Move(Objects.Except(bound("looked"), bound("chosen")), restOnBottom)),
            ),
        ),
        payLifeLand("Rootcoil, Coiling Grove", "G"),
    )

    // CR 601.2c (any number of targets, each with a different mana value: a choice made as it's cast), 107.3 (X), 608.2b (an illegal target
    // isn't returned); the land face: CR 614.12, 119.4
    @Test
    fun agadeemsAwakening() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Varkesh's Rising",
            cost = "{X}{B}{B}{B}",
            type = "Sorcery",
            text = "Return from your graveyard to the battlefield any number of target creature cards that each have a different mana value X or less.",
        ) to abilities(
            spell(
                move(target("cards"), Zone.Battlefield),
                targets = listOf(TargetSlot("cards", TargetKind.Objects(inYourGraveyard(creature, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))),
                    min = n(0), max = null, distinct = SharedQuality.Number(NumericProperty.ManaValue))),
                announced = listOf("X"),
            ),
        ),
        payLifeLand("Varkesh, the Deep Vault", "B"),
    )

    // CR 608.2d (up to two, chosen as it resolves, not targeted), 400.3 (to their owner's hand)
    @Test
    fun kazanduStomper() = card(
        name = "Thundertusk Trampler",
        cost = "{5}{G}",
        type = "Creature — Beast",
        pt = "6/5",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            When this creature enters, return up to two lands you control to their owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, choose(and(land, you), 0, 2, "chosen"), move(bound("chosen"), Zone.Hand)),
    )
}
