package arcanum.parser.sets.rna

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** RNA chunk 07a: the effects first left unread: a tap that isn't an attack declaration, coin flips until one is lost, an adapt as though without
 * counters, up to one tapped creature on top of its owner's library, a creature card from an opponent's graveyard, growth counters for the
 * +1/+1 counters put, and any number of +1/+1 counters removed from among your creatures. */
class RnaChunk07aEffectsTest {
    private fun searchLibraryAndGraveyardToHand(name: String): Step = Step.May(listOf(
        doing(Effect.Search(Players.You, ObjectFilter.Named(name), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
            searcher = Players.You, zonesChosen = true)),
        move(Objects.Bound("found"), Zone.Hand),
        ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You)

    // CR 508.1f, 603.4: a creature tapped as it's declared as an attacker doesn't trigger it (how it became tapped is the trigger event itself);
    // CR 115.1 (a target without flying)
    @Test
    fun verityCircle() = card(
        name = "Candor Ring",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            Whenever a creature an opponent controls becomes tapped, if it isn't being declared as an attacker, you may draw a card.
            {4}{U}: Tap target creature without flying.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(creatureOpponentControls, declaredAsAttacker = false)), Step.May(listOf(draw(1)), Players.You)),
        activated(cost(mana("{4}{U}")), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, not(kw(Keyword.Flying.kind)))))),
    )

    // CR 705.2 (called flips until one is lost, the wins counted), 707.2 (copies of the creature that entered), 608.2c (created at once),
    // 611.2a (haste with no duration), 603.7 (exiled at the next end step)
    @Test
    fun mirrorMarch() = card(
        name = "Looking-Glass Parade",
        cost = "{5}{R}",
        type = "Enchantment",
        text = "Whenever a nontoken creature you control enters, flip a coin until you lose a flip. For each flip you won, create a token that's a copy of " +
            "that creature. Those tokens gain haste. Exile them at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(enters(and(not(token), creature, you)),
            doing(Effect.FlipCoin(Players.You, bind = "flips", untilLost = true)),
            doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.EventObject(EventRole.After)), Value.FlipsWon("flips"), Players.You, bind = "tokens")),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("tokens")), Duration.Indefinitely)),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(move(Objects.Bound("tokens"), Zone.Exile)))))),
    )

    // CR 602.2b, 601.2f (at least one mana stays), 701.46a (the next adapt this turn puts its counters, counters or not; one use)
    @Test
    fun biomancersFamiliar() = card(
        name = "Gene-Splicer's Pet",
        cost = "{G}{U}",
        type = "Creature — Mutant",
        pt = "2/2",
        text = """
            Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.
            {T}: The next time target creature adapts this turn, it adapts as though it had no +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.AbilityOf(kind = arcanum.api.AbilityKind.Activated, source = and(creature, you, permanentFilter)),
            CostChange.Less(ManaCost.parse("{2}")!!, n(1)), minimum = 1)),
        activated(cost(tap), doing(Effect.ApplyMechanics(listOf(Mechanic.AdaptsAsThoughNoCounters), Affected.Objects(target("creature")), Duration.EndOfTurn,
            uses = 1)), targets = listOf(slot("creature", creature))),
    )

    // CR 115.6 (up to one target), 400.3 (on top of its owner's library), 701.23a (library and/or graveyard; a shuffle only after searching the
    // library)
    @Test
    fun dovinsDismissal() = card(
        name = "Architect's Refusal",
        cost = "{2}{W}{U}",
        type = "Instant",
        text = "Put up to one target tapped creature on top of its owner's library. You may search your library and/or graveyard for a card named Tovin, " +
            "Warden of Statutes, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Library, position = 0),
            searchLibraryAndGraveyardToHand("Tovin, Warden of Statutes"),
            targets = listOf(slot("creature", and(tapped, creature), min = 0))),
    )

    // CR 115.1 (a creature card in an opponent's graveyard), 400.7 (the permanent it became gets the bonus), 603.7 (sacrificed at the next end step)
    @Test
    fun macabreMockery() = card(
        name = "Grim Pantomime",
        cost = "{2}{B}{R}",
        type = "Instant",
        text = "Put target creature card from an opponent's graveyard onto the battlefield under your control. It gets +2/+0 and gains haste until end of " +
            "turn. Sacrifice it at the beginning of the next end step.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "moved-card", controller = Players.You),
            pump(Objects.Bound("moved-card"), 2, 0, has(Keyword.Haste)),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("moved-card"), by = Players.You)))))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))))),
    )

    // CR 122.6, 603.2c (once for each creature the counters are put on, as many as were put on it), 104.2b (twenty or more: you win)
    @Test
    fun simicAscendancy() = card(
        name = "Growth Vat Dominion",
        cost = "{G}{U}",
        type = "Enchantment",
        text = """
            {1}{G}{U}: Put a +1/+1 counter on target creature you control.
            Whenever one or more +1/+1 counters are put on a creature you control, put that many growth counters on this enchantment.
            At the beginning of your upkeep, if this enchantment has twenty or more growth counters on it, you win the game.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}{U}")), counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        triggered(arcanum.api.Trigger.On(EventPattern.CountersPut(creatureYouControl, p1p1), oneOrMore = true),
            counters(Objects.Self, Value.EventAmount, CounterKind.Named("growth"))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), doing(Effect.WinGame(Players.You)),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Named("growth"), atLeast = 20))),
    )

    // CR 608.2d (how many counters, then which, chosen as it resolves), 608.2c ("that many" is the number removed; removing none isn't doing it),
    // 702.19a (trample)
    @Test
    fun gallopingLizrog() = card(
        name = "Bounding Toadlizard",
        cost = "{3}{G}{U}",
        type = "Creature — Frog Lizard",
        pt = "3/3",
        text = """
            Trample
            When this creature enters, you may remove any number of +1/+1 counters from among creatures you control. If you do, put twice that many +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        whenThisEnters(
            Step.Choose(Choice.Number(n(0), Value.Of(NumericProperty.Counters(p1p1), Objects.Each(creatureYouControl), Combine.Total)), bind = "number",
                chooser = Players.You),
            doing(Effect.RemoveCounters(Objects.Each(creatureYouControl), p1p1, Value.Bound("number"), bind = "removed", distributed = true)),
            ifThen(Condition.Compare(Value.Bound("removed"), Comparison.AtLeast, n(1)), counters(Objects.Self, Value.Times(Value.Bound("removed"), 2)))),
    )
}
