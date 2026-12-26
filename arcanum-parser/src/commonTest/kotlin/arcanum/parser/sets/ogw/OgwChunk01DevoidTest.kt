package arcanum.parser.sets.ogw

import arcanum.api.AbilityKind
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Ability
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 01: the first half of the devoid cards (CR 702.114), with colourless mana in their costs ({C}, CR 107.4c), cast triggers
 * (CR 601.2i), Eldrazi Scion tokens (CR 111.4) and "the top card of their library" exiled (CR 701.13a).
 */
class OgwChunk01DevoidTest {
    private val opponent = Players.Target("opponent")
    /** "Target opponent exiles the top card of their library." (CR 701.13a) */
    private val opponentExilesTheirTopCard = move(Objects.LibraryCards(opponent, n(1), fromTop = true), Zone.Exile, postBind = "exiled")
    private val planeswalkerOrPlayer = TargetSlot("player or planeswalker",
        TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))

    // CR 601.2i, 118.12 (paid as the trigger resolves), 701.21a (the opponent chooses what they sacrifice)
    @Test
    fun bearerOfSilence() = card(
        name = "Herald of the Hush",
        cost = "{1}{B}",
        type = "Creature — Eldrazi",
        pt = "2/1",
        text = """
            Devoid (This card has no color.)
            When you cast this spell, you may pay {1}{C}. If you do, target opponent sacrifices a creature. ({C} represents colorless mana.)
            Flying
            This creature can't block.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(youCastThis,
            *mayPay("{1}{C}",
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))), n(1), n(1)), bind = "sacrificed", chooser = opponent),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
            targets = listOf(targetOpponent)),
        Keyword.Flying,
        static(Mechanic.CantBlock(ObjectFilter.Any)),
    )

    // CR 111.4, 113.3 ("They have" gives the tokens the ability as they're created), 701.19a
    @Test
    fun birthingHulk() = card(
        name = "Brooding Colossus",
        cost = "{6}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "5/4",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
            {1}{C}: Regenerate this creature.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion, n(2))),
        activated(manaCost("{1}{C}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
    )

    // CR 106.6, 601.2f–h, 602.2b: three uses for the mana; "an ability of a colorless permanent" is an activated ability of one (CR 109.2)
    @Test
    fun cultivatorDrone() = card(
        name = "Gardener Drone",
        cost = "{2}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            {T}: Add {C}. Spend this mana only to cast a colorless spell, activate an ability of a colorless permanent, or pay a cost that contains {C}. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!),
            restriction = or(and(spellFilter, colorless), ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(colorless, permanentFilter))),
            alsoCostsWithColorless = true), Players.You))),
    )

    // CR 701.13a, 608.2c ("it" is the exiled card)
    @Test
    fun dimensionalInfiltrator() = card(
        name = "Planar Trespasser",
        cost = "{1}{U}",
        type = "Creature — Eldrazi",
        pt = "2/1",
        text = """
            Devoid (This card has no color.)
            Flash
            Flying
            {1}{C}: Target opponent exiles the top card of their library. If it's a land card, you may return this creature to its owner's hand. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flash,
        Keyword.Flying,
        activated(manaCost("{1}{C}"),
            opponentExilesTheirTopCard,
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), land), Step.May(listOf(move(Objects.Self, Zone.Hand)), Players.You)),
            targets = listOf(targetOpponent)),
    )

    // CR 602.2b, 400.7j, 608.2h: the power of the card exiled as the cost
    @Test
    fun dreadDefiler() = card(
        name = "Dread Desecrator",
        cost = "{6}{B}",
        type = "Creature — Eldrazi",
        pt = "6/8",
        text = """
            Devoid (This card has no color.)
            {3}{C}, Exile a creature card from your graveyard: Target opponent loses life equal to the exiled card's power. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{3}{C}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), Zone.Graveyard, postBind = "exiled")),
            doing(Effect.LoseLife(opponent, power(Objects.Bound("exiled")))),
            targets = listOf(targetOpponent)),
    )

    // CR 611.2c, 509.1b: "its" is each creature's own power
    @Test
    fun immobilizerEldrazi() = card(
        name = "Paralyzer Eldrazi",
        cost = "{1}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "2/1",
        text = """
            Devoid (This card has no color.)
            {2}{C}: Each creature with toughness greater than its power can't block this turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{2}{C}"), untilEndOfTurn(
            Objects.Each(and(creature, ObjectFilter.Toughness(Comparison.Greater, Value.Of(NumericProperty.Power, Objects.Tested, Combine.Single)))),
            Mechanic.CantBlock(ObjectFilter.Any))),
    )

    // CR 406.3 (exiled face down), 701.24a, 701.24d (the library is shuffled even with an empty graveyard)
    @Test
    fun inverterOfTruth() = card(
        name = "Reverser of Verity",
        cost = "{2}{B}{B}",
        type = "Creature — Eldrazi",
        pt = "6/6",
        text = """
            Devoid (This card has no color.)
            Flying
            When this creature enters, exile all cards from your library face down, then shuffle all cards from your graveyard into your library.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(entersSelf,
            Step.Do(Effect.Move(Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            Step.Do(Effect.Move(Objects.Each(inYourGraveyard()), Destination(Zone.Library), preBind = "shuffled")),
            shuffle),
    )

    // CR 701.23a, 201.2 (a land named …), 608.2c: "Otherwise" is both "you control no such land" and "you didn't put it there"
    @Test
    fun ruinInTheirWake() = card(
        name = "Waste in Their Path",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Search your library for a basic land card and reveal it. You may put that card onto the battlefield tapped if you control a land named Barrenfield. Otherwise, put that card into your hand. Then shuffle.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            search(basicLand()),
            doing(Effect.Reveal(Objects.Bound("found"))),
            ifThen(Condition.Exists(and(land, ObjectFilter.Named("Barrenfield"), you), atLeast = 1),
                Step.Pay(steps = listOf(move(Objects.Bound("found"), Zone.Battlefield, tapped = true)), payer = Players.You, bind = "optional"),
                ifThen(Condition.Not(Condition.Did("optional")), move(Objects.Bound("found"), Zone.Hand)),
                otherwise = listOf(move(Objects.Bound("found"), Zone.Hand))),
            shuffle),
    )

    // CR 105.2c, 603.2, 701.13a
    @Test
    fun thoughtHarvester() = card(
        name = "Mind Reaper Drone",
        cost = "{3}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/4",
        text = """
            Devoid (This card has no color.)
            Flying
            Whenever you cast a colorless spell, target opponent exiles the top card of their library.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(youCast(and(colorless, spellFilter)), opponentExilesTheirTopCard, targets = listOf(targetOpponent)),
    )

    // CR 700.4 (died), 603.10a, 111.4
    @Test
    fun vileRedeemer() = card(
        name = "Foul Deliverer",
        cost = "{2}{G}",
        type = "Creature — Eldrazi",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            Flash
            When you cast this spell, you may pay {C}. If you do, create a 1/1 colorless Eldrazi Scion creature token for each nontoken creature that died under your control this turn. Those tokens have "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flash,
        triggered(youCastThis,
            *mayPay("{C}", create(eldraziScion,
                Value.EventsThisTurn(EventPattern.ZoneChange(and(not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard), Measure.Objects)))),
    )

    // CR 120.3, 603.2c (all the damage it deals at once is one trigger), 603.10a
    @Test
    fun visionsOfBrutality() = card(
        name = "Dreams of Cruelty",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Devoid (This card has no color.)
            Enchant creature
            Enchanted creature can't block.
            Whenever enchanted creature deals damage, its controller loses that much life.
        """,
    ) parsesTo abilities(
        devoid,
        enchant(creature),
        static(Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(), per = DamageOccurrence.Source)),
            doing(Effect.LoseLife(Players.ControllerOf(Objects.EventObject(EventRole.Source)), Value.EventAmount))),
    )

    // CR 118.12a, 701.6a, 111.4
    @Test
    fun abstruseInterference() = card(
        name = "Obscure Obstruction",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Counter target spell unless its controller pays {1}. You create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            create(eldraziScion),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 107.4c, 602.5a
    @Test
    fun blindingDrone() = card(
        name = "Dazzling Drone",
        cost = "{1}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "1/3",
        text = """
            Devoid (This card has no color.)
            {C}, {T}: Tap target creature. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{C}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 700.2a, 115.4
    @Test
    fun consumingSinkhole() = card(
        name = "Devouring Chasm",
        cost = "{3}{R}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Choose one —
            • Exile target land creature.
            • Devouring Chasm deals 4 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        devoid,
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(land, creature)))),
            mode(damage(4, Recipients(target = "player or planeswalker")), targets = listOf(planeswalkerOrPlayer))))),
    )

    // CR 510.2, 603.2c, 509.1b
    @Test
    fun deepfathomSkulker() = card(
        name = "Fathomless Lurker",
        cost = "{5}{U}",
        type = "Creature — Eldrazi",
        pt = "4/4",
        text = """
            Devoid (This card has no color.)
            Whenever a creature you control deals combat damage to a player, you may draw a card.
            {3}{C}: Target creature can't be blocked this turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(draw(1)), Players.You)),
        activated(manaCost("{3}{C}"), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 604.1, 105.2c
    @Test
    fun eldraziAggressor() = card(
        name = "Eldrazi Assailant",
        cost = "{2}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            This creature has haste as long as you control another colorless creature.
        """,
    ) parsesTo abilities(
        devoid,
        static(has(Keyword.Haste), condition = Condition.Exists(and(another, colorless, creature, you), atLeast = 1)),
    )

    // CR 400.7j ("it" is the exiled card), 110.5b
    @Test
    fun eldraziDisplacer() = card(
        name = "Eldrazi Relocator",
        cost = "{2}{W}",
        type = "Creature — Eldrazi",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            {2}{C}: Exile another target creature, then return it to the battlefield tapped under its owner's control. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{2}{C}"),
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 608.2c: "it gains haste" is the creature taken, not the spell being cast
    @Test
    fun eldraziObligator() = card(
        name = "Eldrazi Coercer",
        cost = "{2}{R}",
        type = "Creature — Eldrazi",
        pt = "3/1",
        text = """
            Devoid (This card has no color.)
            When you cast this spell, you may pay {1}{C}. If you do, gain control of target creature until end of turn, untap that creature, and it gains haste until end of turn. ({C} represents colorless mana.)
            Haste
        """,
    ) parsesTo abilities(
        devoid,
        triggered(youCastThis,
            *mayPay("{1}{C}",
                untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
                untapIt(target("creature")),
                gains(target("creature"), Keyword.Haste)),
            targets = listOf(slot("creature", creature))),
        Keyword.Haste,
    )

    // CR 119.3
    @Test
    fun essenceDepleter() = card(
        name = "Vitality Drainer",
        cost = "{2}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            {1}{C}: Target opponent loses 1 life and you gain 1 life. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{1}{C}"), loseLife(1, opponent), gainLife(1), targets = listOf(targetOpponent)),
    )

    // CR 105.2c, 603.6a
    @Test
    fun flayerDrone() = card(
        name = "Skinner Drone",
        cost = "{1}{B}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "3/1",
        text = """
            Devoid (This card has no color.)
            First strike
            Whenever another colorless creature you control enters, target opponent loses 1 life.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.FirstStrike,
        triggered(enters(and(another, colorless, creature, you)), loseLife(1, opponent), targets = listOf(targetOpponent)),
    )

    // CR 614.1a, 614.6, 611.2c (a replacement for the rest of the turn, for every creature)
    @Test
    fun flayingTendrils() = card(
        name = "Skinning Tentacles",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            All creatures get -2/-2 until end of turn. If a creature would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            pump(Objects.Each(creature), -2, -2),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.EndOfTurn))),
    )

    // CR 508.3a, 118.12
    @Test
    fun gravityNegator() = card(
        name = "Weight Canceller",
        cost = "{3}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            Flying
            Whenever this creature attacks, you may pay {C}. If you do, another target creature gains flying until end of turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(attacksSelf, *mayPay("{C}", gains(target("creature"), Keyword.Flying)), targets = listOf(slot("creature", and(another, creature)))),
    )
}
