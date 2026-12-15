package arcanum.parser.sets.iko

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 06c: removing all counters from a creature targeted before, an untargeted return of cards with different names, a sacrifice of
 * a creature blocking the blocked one, a search whose found cards an opponent splits before the rest are cast for free, a cast trigger for
 * another spell that has flash, an optional discard whose nonland card sets a reflexive trigger's damage. */
class IkoChunk06cEffectsTest {
    private val chosen = Objects.Bound("chosen")

    // CR 608.2c ("that creature" is the target of the sentence before), 122.8 (removing every counter), 603.6a
    @Test
    fun blitzLeech() = card(
        name = "Sapping Lamprey",
        cost = "{5}{B}",
        type = "Creature — Leech",
        pt = "5/2",
        text = """
            Flash
            When this creature enters, target creature an opponent controls gets -2/-2 until end of turn. Remove all counters from that creature.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            pump(target("creature"), -2, -2),
            doing(Effect.RemoveCounters(target("creature"), null, Value.Of(NumericProperty.Counters(null), target("creature"), Combine.Single))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 608.2d (not targeted: the cards are chosen as it resolves), 110.4b (a permanent card is one of a permanent type), 201.2
    @Test
    fun eerieUltimatum() = card(
        name = "Uncanny Culmination",
        cost = "{W}{W}{B}{B}{B}{G}{G}",
        type = "Sorcery",
        text = "Return any number of permanent cards with different names from your graveyard to the battlefield.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(inYourGraveyard(permanentCard), n(0), null, distinct = SharedQuality.Name), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Battlefield)),
    )

    // CR 509.1h, 508.5 (defending player of the blocked creature), 509.1g (blocking it), 701.21a (sacrifice of their choice)
    @Test
    fun labyrinthRaptor() = card(
        name = "Maze Stalker Saurian",
        cost = "{B}{R}",
        type = "Creature — Nightmare Dinosaur",
        pt = "2/2",
        text = """
            Menace
            Whenever a creature you control with menace becomes blocked, defending player sacrifices a creature of their choice that's blocking it.
            {B}{R}: Creatures you control with menace get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(on(EventPattern.BecomesBlocked(and(creature, you, kw(Keyword.Menace.kind)), ObjectFilter.Any)),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.Blocking(Objects.EventObject(EventRole.Object)),
                ObjectFilter.ControlledBy(PlayerFilter.Is(defending))), n(1), n(1)), bind = "sacrificed", chooser = defending),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        activated(manaCost("{B}{R}"), pump(Objects.Each(and(creature, you, kw(Keyword.Menace.kind))), 1, 0)),
    )
    private val defending = Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object))

    // CR 701.23b (fewer may be found), 400.7 (the exiled cards are new objects), 608.2d (an opponent chooses; with several, the controller picks
    // which), 608.2g, 118.9 (cast as it resolves without paying), 305.9 (a land can't be cast)
    @Test
    fun emergentUltimatum() = card(
        name = "Arising Culmination",
        cost = "{B}{B}{G}{G}{G}{U}{U}",
        type = "Sorcery",
        text = "Search your library for up to three monocolored cards with different names and exile them. An opponent chooses one of those cards. " +
            "Shuffle that card into your library. You may cast the other cards without paying their mana costs. Exile Arising Culmination.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Search(Players.You, ObjectFilter.Monocolored, max = n(3), zones = listOf(Zone.Library), differentNames = true, bind = "found",
                searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Exile, postBind = "exiled"),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.Each(PlayerFilter.Opponent)),
            move(chosen, Zone.Library),
            shuffle,
            Step.Choose(Choice.Objects(nonland, n(0), null, from = Objects.Except(Objects.Bound("exiled"), chosen)), bind = "toCast", chooser = Players.You),
            doing(Effect.Cast(Objects.Bound("toCast"), PlayKind.Cast, withoutPaying = true, caster = Players.You)),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 601.2i (cast trigger), 702.8 (a spell that has flash), 109.1 (another: not this card)
    @Test
    fun slitherwisp() = card(
        name = "Slinkwraith",
        cost = "{U}{B}{B}",
        type = "Creature — Elemental Nightmare",
        pt = "3/2",
        text = """
            Flash
            Whenever you cast another spell that has flash, you draw a card and each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(youCast(and(another, spellFilter, kw(Keyword.Flash.kind))), draw(1), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 606.4 (loyalty abilities), 106.6 (spending restriction), 603.12 (reflexive trigger only when a nonland card was discarded), 202.3, 114.1
    @Test
    fun narsetOfTheAncientWay() = card(
        name = "Kaleth of the Old Path",
        cost = "{1}{U}{R}{W}",
        type = "Legendary Planeswalker — Kaleth",
        loyalty = "4",
        text = """
            [+1]: You gain 2 life. Add {U}, {R}, or {W}. Spend this mana only to cast a noncreature spell.
            [−2]: Draw a card, then you may discard a card. When you discard a nonland card this way, Kaleth deals damage equal to that card's mana value to target creature or planeswalker.
            [−6]: You get an emblem with "Whenever you cast a noncreature spell, this emblem deals 2 damage to any target."
        """,
    ) parsesTo abilities(
        loyalty(1, gainLife(2), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = listOf(Color.Blue, Color.Red, Color.White).map { ColorRef.Literal(it) }),
            restriction = and(spellFilter, not(creature))), Players.You))),
        loyalty(-2, draw(1),
            Step.Pay(Cost(listOf(CostPart.Discard(CostObjects.Choose(ObjectFilter.Any, n(1)), postBind = "discarded"))), payer = Players.You, bind = "paid"),
            ifThen(Condition.And(listOf(Condition.Did("paid"), Condition.ObjectMatches(Objects.Bound("discarded"), nonland))),
                reflexive(damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("discarded"), Combine.Single), toObjects(target("permanent"))),
                    targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(arcanum.api.CardType.Planeswalker))))))),
        loyalty(-6, doing(Effect.CreateEmblem(listOf(triggered(youCast(noncreatureSpell), damage(2, toAny), targets = listOf(anyTarget))),
            Players.You))),
    )
}
