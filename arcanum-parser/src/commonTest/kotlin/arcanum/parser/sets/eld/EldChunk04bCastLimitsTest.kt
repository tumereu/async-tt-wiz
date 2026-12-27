package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** ELD chunk 04b: a commander's color identity, "blocks this creature if able", limits on casting spells (only during your turn, no more than
 * two each turn, only one more this turn), spells cast without paying from wherever they may be cast, the first spell of the game cast free,
 * and an exiled card cast with mana of any color. */
class EldChunk04bCastLimitsTest {
    private val commanderMana = doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = listOf(ColorRef.CommanderIdentity(Players.You)))), Players.You))
    private val youCastASpell = EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)

    // CR 903.4f, 106.5: no commander, no colour, no mana
    @Test
    fun spireOfCommand() = card(
        name = "Spire of Command",
        cost = null,
        type = "Land",
        text = "{T}: Add one mana of any color in your commander's color identity.",
    ) parsesTo abilities(
        activated(cost(tap), commanderMana),
    )

    // CR 903.4f, 106.5
    @Test
    fun banneretSigil() = card(
        name = "Banneret Sigil",
        cost = "{2}",
        type = "Artifact",
        text = "{T}: Add one mana of any color in your commander's color identity.",
    ) parsesTo abilities(
        activated(cost(tap), commanderMana),
    )

    // CR 509.1c: the requirement is to block this creature (the ability's source), until end of turn
    @Test
    fun hedgeTrailRider() = card(
        name = "Hedge-Trail Rider",
        cost = "{1}{G}",
        type = "Creature — Elf Knight",
        pt = "3/1",
        text = "Sacrifice a Food: Target creature blocks this creature this turn if able.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(sub("Food"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self))), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 101.2 (a prohibition outside your turn and once two spells were cast this turn), 118.9 (an alternative cost of nothing for the spells
    // you cast, from any zone you may cast them from, CR 601.2a)
    @Test
    fun kilnOfInspiration() = card(
        name = "Kiln of Inspiration",
        cost = "{3}{R}",
        type = "Enchantment",
        text = """
            You can cast spells only during your turn and you can cast no more than two spells each turn.
            You may cast spells with mana value less than or equal to the number of lands you control without paying their mana costs.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(ObjectFilter.Any),
            condition = Condition.Or(listOf(Condition.Not(Condition.YourTurn), Condition.HappenedThisTurn(youCastASpell, atLeast = 2, measure = Measure.Events)))),
        Ability.Static(listOf(Mechanic.AlternativeCost(cost = Cost(emptyList()), withoutPaying = true)),
            affects = Affected.Objects(Objects.Each(and(ObjectFilter.ManaValue(Comparison.AtMost, count(and(land, you))), ObjectFilter.WasCast())))),
    )

    // CR 101.2, 608.2h: spells cast before it resolves (this one included) don't count; the next one does, then no more this turn
    @Test
    fun forgeflareFeat() = card(
        name = "Forgeflare Feat",
        cost = "{1}{R}{R}{R}",
        type = "Sorcery",
        text = "Add seven {R}. You can cast only one more spell this turn.",
    ) parsesTo abilities(
        spell(
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}{R}{R}{R}{R}")!!)), Players.You)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantCast(ObjectFilter.Where(Condition.Compare(
                Value.EventsThisTurn(youCastASpell, Measure.Events), Comparison.AtLeast,
                Value.Sum(listOf(Value.AsResolved(Value.EventsThisTurn(youCastASpell, Measure.Events)), n(1))))))),
                Affected.Players(Players.You), Duration.EndOfTurn)),
        ),
    )

    // CR 118.9, 601.2b, 601.2i: the free cast is chosen before this spell counts as cast, so it is offered while you've cast no spell this game;
    // the card's own alternative cost, wherever it is cast from (CR 113.6d); CR 701.20a, 401.4 (a random order)
    @Test
    fun onceInAFairyTale() = card(
        name = "Once in a Fairy Tale",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            If this spell is the first spell you've cast this game, you may cast it without paying its mana cost.
            Look at the top five cards of your library. You may reveal a creature or land card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AlternativeCost(cost = Cost(emptyList()), withoutPaying = true)), affects = Affected.Objects(Objects.Self),
            condition = Condition.Compare(Value.SpellsCastThisGame(Players.You), Comparison.Equal, n(0))),
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, land), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 701.20a (the hand revealed), 400.7 (the exiled card is a new object), 601.2a (cast from exile), 609.4b (mana as though of any colour:
    // not colorless)
    @Test
    fun greedOfTheThicket() = card(
        name = "Greed of the Thicket",
        cost = "{U/B}{U/B}{U/B}{U/B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonland card from that player's graveyard or hand and exile it. You may cast that card for as long as it remains exiled, and you may spend mana as though it were mana of any color to cast that spell.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(
                Choice.Objects(
                    nonland, n(1), n(1),
                    from = Objects.Union(listOf(
                        Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))),
                        Objects.Bound("revealed"),
                    )),
                ),
                bind = "chosen",
                chooser = Players.You,
            ),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
                Affected.Objects(whileExiled()), Duration.Indefinitely)),
            targets = listOf(targetOpponent),
        ),
    )
}
