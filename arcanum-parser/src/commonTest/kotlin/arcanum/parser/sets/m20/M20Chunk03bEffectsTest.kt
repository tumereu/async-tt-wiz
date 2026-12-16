package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 03b: a life total becoming a number, "a player lost N or more life this turn", playing exiled cards for free, counters for each
 * token entering, returning one card then another from a graveyard, returning a creature with its Auras, returning another creature you control,
 * and a hand revealed for different mana values. */
class M20Chunk03bEffectsTest {
    private val aura = sub("Aura")

    // CR 119.5 (the life total becomes the number: gaining or losing the difference), 603.5 (may), 208.1
    @Test
    fun loxodonLifechanter() = card(
        name = "Ivory Lifewarden",
        cost = "{5}{W}",
        type = "Creature — Elephant Cleric",
        pt = "4/6",
        text = """
            When this creature enters, you may have your life total become the total toughness of creatures you control.
            {5}{W}: This creature gets +X/+X until end of turn, where X is your life total.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(doing(Effect.SetLife(Players.You,
            Value.Of(NumericProperty.Toughness, Objects.Each(creatureYouControl), Combine.Total)))), player = Players.You)),
        activated(manaCost("{5}{W}"), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(Value.LifeOf(Players.You), Value.LifeOf(Players.You)))),
    )

    // CR 603.4 (intervening if, checked as it triggers and resolves), 119.3 (one player's life lost this turn, not all players' added up)
    @Test
    fun knightOfTheEbonLegion() = card(
        name = "Ebon Lance Knight",
        cost = "{B}",
        type = "Creature — Vampire Knight",
        pt = "1/2",
        text = """
            {2}{B}: This creature gets +3/+3 and gains deathtouch until end of turn.
            At the beginning of your end step, if a player lost 4 or more life this turn, put a +1/+1 counter on this creature. (Damage causes loss of life.)
        """,
    ) parsesTo abilities(
        activated(manaCost("{2}{B}"), pump(Objects.Self, 3, 3, has(Keyword.Deathtouch))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), counters(Objects.Self),
            interveningIf = Condition.PlayerExists(PlayerFilter.Where(Condition.HappenedThisTurn(
                EventPattern.LoseLife(PlayerFilter.Is(Players.Tested)), atLeast = 4, measure = Measure.Amount)), atLeast = 1)),
    )

    // CR 701.23a, 614.1 (onto the battlefield tapped); 406.1, 611.2a (may play them this turn), 118.9 (without paying), 305.1 (a land is
    // still a land play)
    @Test
    fun golosTirelessPilgrim() = card(
        name = "Taro, Wandering Golem",
        cost = "{5}",
        type = "Legendary Artifact Creature — Scout",
        pt = "3/5",
        text = """
            When Taro enters, you may search your library for a land card, put that card onto the battlefield tapped, then shuffle.
            {2}{W}{U}{B}{R}{G}: Exile the top three cards of your library. You may play them this turn without paying their mana costs.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(land), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), player = Players.You)),
        activated(manaCost("{2}{W}{U}{B}{R}{G}"),
            move(Objects.LibraryCards(Players.You, n(3), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, withoutPaying = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
    )

    // CR 603.2c (one trigger for the tokens entering at once), 122.1a (a counter for each)
    @Test
    fun woodlandChampion() = card(
        name = "Sapling Champion",
        cost = "{1}{G}",
        type = "Creature — Elf Scout",
        pt = "2/2",
        text = "Whenever one or more tokens you control enter, put that many +1/+1 counters on this creature.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.ZoneChange(and(token, you), to = Zone.Battlefield), oneOrMore = true),
            counters(Objects.Self, Value.Count(Objects.EventObject(EventRole.After)))),
    )

    // CR 601.2b, 118.8 (sacrifice as an additional cost), 608.2c (no targets: each card chosen as its part happens, the second another card)
    @Test
    fun bloodForBones() = card(
        name = "Marrow for Sinew",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Return a creature card from your graveyard to the battlefield, then return another creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)),
        spell(
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            Step.Choose(Choice.Objects(and(not(ObjectFilter.Is(Objects.Bound("chosen"))), inYourGraveyard(creature)), n(1), n(1)), bind = "other",
                chooser = Players.You),
            move(Objects.Bound("other"), Zone.Hand)),
    )

    // CR 303.4 (the Auras attached to it, whoever controls them), 400.3 (each to its owner's hand), 602.5b (only during your turn)
    @Test
    fun portalOfSanctuary() = card(
        name = "Gate of Refuge",
        cost = "{2}{U}",
        type = "Artifact",
        text = "{1}, {T}: Return target creature you control and each Aura attached to it to their owners' hands. Activate only during your turn.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap),
            move(Objects.Union(listOf(target("creature"), Objects.AttachmentsOf(target("creature"), aura))), Zone.Hand),
            targets = listOf(slot("creature", creatureYouControl)),
            rules = anyTime.copy(condition = Condition.YourTurn)),
    )

    // CR 603.3d (no target: the creature is chosen as it resolves), 608.2c (another: not this one)
    @Test
    fun yaroksWavecrasher() = card(
        name = "Tidal Crasher Elemental",
        cost = "{3}{U}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = "When this creature enters, return another creature you control to its owner's hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, creatureYouControl), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 701.20a (reveal), 202.3 (each mana value once, a land's 0 too), 104.3a (that player loses), 603.2 (damage to an opponent)
    @Test
    fun atemsisAllSeeing() = card(
        name = "Ossiru, All-Knowing",
        cost = "{3}{U}{U}{U}",
        type = "Legendary Creature — Sphinx",
        pt = "4/5",
        text = """
            Flying
            {2}{U}, {T}: Draw two cards, then discard a card.
            Whenever Ossiru deals damage to an opponent, you may reveal your hand. If cards with at least six different mana values are revealed this way, that player loses the game.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{2}{U}"), tap), draw(2), discard(1)),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Opponent))),
            Step.May(listOf(doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), bind = "revealed"))),
                player = Players.You),
            ifThen(Condition.Compare(Value.CountDistinct(Objects.Bound("revealed"), SharedQuality.Number(NumericProperty.ManaValue)), Comparison.AtLeast, n(6)),
                doing(Effect.LoseGame(Players.EventPlayer)))),
    )
}
