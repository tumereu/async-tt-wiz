package arcanum.parser.sets.ths

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 06b: cards exiled with a permanent, a permanent given to an opponent, a card cast from another player's library, X targets. */
class ThsChunk06bLinkedExileAndControlTest {
    private val rememberExiled = doing(Effect.Remember("exiled", Objects.Bound("exiled")))
    private val exiledWithThis = Objects.Remembered("exiled")
    private val eachPlayer = Players.Each(PlayerFilter.Any)
    private fun exileTop(players: Players, count: Int = 1, faceDown: Boolean = false) =
        doing(Effect.Move(Objects.LibraryCards(players, n(count), fromTop = true), Destination(Zone.Exile, faceDown = faceDown), postBind = "exiled"))

    // CR 120.1: the source of damage dealt to this ability's controller, combat or not; CR 109.5 ("you")
    @Test
    fun spearOfTheSunlitHost() = card(
        name = "Spear of the Sunlit Host",
        cost = "{1}{W}{W}",
        type = "Legendary Enchantment Artifact",
        text = """
            Creatures you control get +1/+1.
            {1}{W}{W}, {T}: Destroy target creature that dealt damage to you this turn.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(creatureYouControl)),
        activated(cost(mana("{1}{W}{W}"), tap), destroy(target("creature")), targets = listOf(slot("creature", and(creature,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You)), role = EventRole.Source))))),
    )

    // CR 607.2a: both exiles are linked to "exiled with Orrin"; CR 107.3a, 606.4 (−X); CR 110.2a; CR 205.1b, 611.2e: a Nightmare as it enters
    @Test
    fun orrinWeaverOfDread() = card(
        name = "Orrin, Weaver of Dread",
        cost = "{1}{U}{B}",
        type = "Legendary Planeswalker — Ashiok",
        loyalty = "3",
        text = """
            [+2]: Exile the top three cards of target opponent's library.
            [−X]: Put a creature card with mana value X exiled with Orrin onto the battlefield under your control. That creature is a Nightmare in addition to its other types.
            [−10]: Exile all cards from all opponents' hands and graveyards.
        """,
    ) parsesTo abilities(
        loyalty(2, exileTop(Players.Target("opponent"), 3), rememberExiled, targets = listOf(targetOpponent)),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced("X"), -1))), Instructions(steps = listOf(
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Where(exiledWithThis,
                and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, controller = Players.You,
                entersAs = listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Nightmare")))))), postBind = "returned"))),
            announced = listOf("X")), anyTime),
        loyalty(-10,
            move(Objects.Each(and(or(inZone(Zone.Hand), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Zone.Exile, postBind = "linked-exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("linked-exiled")))),
    )

    // CR 406.3, 406.3a: exiled face down; CR 607.2a: the cards exiled with it. They are turned up first: a face-down card has no types, so what is a
    // permanent card (CR 110.4) is asked afterwards; all of those enter at once, each under its owner's control (CR 110.2a)
    @Test
    fun cofferOfCalamities() = card(
        name = "Coffer of Calamities",
        cost = "{1}",
        type = "Artifact",
        text = """
            {T}: Each player exiles the top card of their library face down.
            {7}, {T}, Sacrifice this artifact: Each player turns face up all cards they own exiled with this artifact, then puts all permanent cards among them onto the battlefield.
        """,
    ) parsesTo abilities(
        activated(cost(tap), exileTop(eachPlayer, faceDown = true), rememberExiled),
        activated(cost(mana("{7}"), tap, sacrificeSelf),
            doing(Effect.TurnFaceUp(exiledWithThis)),
            move(exiledPermanentCards, Zone.Battlefield, controller = Players.OwnerOf(exiledPermanentCards))),
    )
    private val exiledPermanentCards: Objects = Objects.Where(exiledWithThis, and(permanentCard, inZone(Zone.Exile)))

    // CR 603.10a, 400.7 (the card in the graveyard is exiled), 608.2c: first the exile, then each player's cards, all at once
    @Test
    fun houndOfTheNetherGate() = card(
        name = "Hound of the Nether Gate",
        cost = "{3}{B}{R}",
        type = "Creature — Dog",
        pt = "6/6",
        text = """
            This creature can't be blocked except by three or more creatures.
            Cards in graveyards can't be the targets of spells or abilities.
            When this creature dies, exile it and each player returns all creature cards from their graveyard to their hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.MinimumBlockers(3)),
        static(Mechanic.CantBeTargeted(by = ObjectFilter.Any), affects = Objects.Each(and(cardFilter, inZone(Zone.Graveyard)))),
        triggered(diesSelf,
            move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled"),
            move(Objects.Each(and(creature, inZone(Zone.Graveyard))), Zone.Hand)),
    )

    // CR 608.2d: the opponent is chosen as it resolves, not a target; CR 611.2a: for good; "it" is this creature
    @Test
    fun giftOfTheLongSiege() = card(
        name = "Gift of the Long Siege",
        cost = "{4}",
        type = "Artifact Creature — Horse",
        pt = "0/4",
        text = """
            Defender
            When this creature enters, an opponent gains control of it.
            At the beginning of your upkeep, each opponent creates a 1/1 white Soldier creature token.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(entersSelf,
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Bound("opponent"))), Affected.Objects(Objects.Self), Duration.Indefinitely))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.CreateToken(soldier, n(1), controller = Players.Each(PlayerFilter.Opponent)))),
    )

    // CR 510.3a, 202.3 (that card's mana value); CR 601.3b, 611.2a: that card, as a spell only and at its normal timing, this turn; CR 609.4b: any color
    @Test
    fun dorieusOfMeletis() = card(
        name = "Dorieus of Meletis",
        cost = "{1}{W}{U}",
        type = "Legendary Creature — Human Soldier",
        pt = "2/2",
        text = """
            Dorieus can't be blocked by creatures with power 3 or greater.
            Whenever Dorieus deals combat damage to a player, exile the top card of that player's library. You gain life equal to that card's mana value. Until end of turn, you may cast that card and you may spend mana as though it were mana of any color to cast that spell.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtLeast, 3)))),
        triggered(combatDamageToAPlayer,
            exileTop(Players.EventPlayer),
            doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("exiled"), Combine.Single))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
    )

    // CR 601.2c, 603.3d: none to X targets, X counted as they are chosen; CR 700.5
    @Test
    fun marauderOfTheRedSire() = card(
        name = "Marauder of the Red Sire",
        cost = "{2}{B}",
        type = "Creature — Human Berserker",
        pt = "2/2",
        text = "When this creature enters, up to X target creatures each gain intimidate and haste until end of turn, where X is your devotion to black. (A creature with intimidate can't be blocked except by artifact creatures and/or creatures that share a color with it. Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        triggered(entersSelf, gains(target("creatures"), Keyword.Intimidate, Keyword.Haste),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creature), min = n(0), max = Value.Devotion(listOf(Color.Black), Players.You)))),
    )

    // CR 202.3, 608.2c: also of a card the ability itself put into a hand; the rule isn't about exile
    @Test
    fun oracleOfTheTithe() = card(
        name = "Oracle of the Tithe",
        cost = "{2}{W}{U}",
        type = "Creature — Human Advisor",
        pt = "2/3",
        text = "Whenever this creature deals combat damage to a player, reveal the top card of your library and put that card into your hand. You gain life equal to its mana value.",
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            move(Objects.Bound("revealed"), Zone.Hand),
            doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single)))),
    )
}
