package arcanum.parser.sets.iko

import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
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
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Color
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 06b: prevention of all damage by a kind of source, look-at-the-top choices (two to hand, any number of permanents onto the
 * battlefield, a Human tapped and attacking), keyword counters put on a target, chosen by an opponent or chosen among kinds, a counter on
 * the creature tapped for an additional cost, a search for a lesser mana value when you next cast a creature spell. */
class IkoChunk06bEffectsTest {
    private val looked = Objects.Bound("looked")
    private val chosen = Objects.Bound("chosen")
    private fun keyword(keyword: Keyword) = CounterKind.Keyword(keyword.kind)

    // CR 615.1a (prevention of the damage those sources would deal as it would be dealt), 611.2c (the affected sources aren't locked in)
    @Test
    fun thwartTheEnemy() = card(
        name = "Stymie the Foe",
        cost = "{2}{G}",
        type = "Instant",
        text = "Prevent all damage that would be dealt this turn by creatures your opponents control.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(creatureOpponentControls, RecipientFilter()))),
            null, Duration.EndOfTurn))),
    )

    // CR 701.16 (look at), 401.4: two of the three cards into your hand, the third into your graveyard; 120.3 (damage to you)
    @Test
    fun darkBargain() = card(
        name = "Grim Wager",
        cost = "{3}{B}",
        type = "Instant",
        text = "Look at the top three cards of your library. Put two of them into your hand and the other into your graveyard. Grim Wager deals 2 damage to you.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = looked), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Hand),
            move(Objects.Except(looked, chosen), Zone.Graveyard),
            damage(2, Recipients(players = Players.You)),
        ),
    )

    // CR 701.16, 110.4b (permanent cards: artifact, battle, creature, enchantment, land and planeswalker cards), 701.20a; 608.2c (exile
    // this spell as its last instruction)
    @Test
    fun genesisUltimatum() = card(
        name = "Wellspring Ultimatum",
        cost = "{G}{G}{U}{U}{U}{R}{R}",
        type = "Sorcery",
        text = "Look at the top five cards of your library. Put any number of permanent cards from among them onto the battlefield and the rest into your hand. Exile Wellspring Ultimatum.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "revealed")),
            Step.Choose(Choice.Objects(permanentCard, n(0), null, from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Battlefield),
            move(Objects.Except(Objects.Bound("revealed"), chosen), Zone.Hand),
            move(Objects.Self, Zone.Exile),
        ),
    )

    // CR 613.4c (+1/+0 until end of turn), 122.1b (a first strike counter: the creature has first strike as long as it's on it)
    @Test
    fun heightenedReflexes() = card(
        name = "Sharpened Instincts",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +1/+0 until end of turn. Put a first strike counter on it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0), counters(target("creature"), 1, keyword(Keyword.FirstStrike)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 115.1 (target opponent), 608.2d (that player chooses one of their creatures as it resolves: not a target), 122.1b, 702.110 (menace)
    @Test
    fun huntedNightmare() = card(
        name = "Stalking Dread",
        cost = "{1}{B}{B}",
        type = "Creature — Nightmare",
        pt = "4/5",
        text = """
            Menace
            When this creature enters, target opponent puts a deathtouch counter on a creature they control.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "chosen", chooser = Players.Target("opponent")),
            // CR 122.6: that player puts it
            doing(Effect.PutCounters(chosen, keyword(Keyword.Deathtouch), n(1), by = Players.Target("opponent"))),
            targets = listOf(targetOpponent)),
    )

    // CR 601.2b, 601.2h (the additional cost taps a creature as the spell is cast), 608.2b; the creature tapped is the one the cost names
    @Test
    fun swallowWhole() = card(
        name = "Gulp Down",
        cost = "{W}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, tap an untapped creature you control.
            Exile target tapped creature. Put a +1/+1 counter on the creature tapped to pay this spell's additional cost.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)), bind = "tapped for cost")))),
        spell(move(target("creature"), Zone.Exile), counters(Objects.Bound("tapped for cost")),
            targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 306.5 (loyalty), 401.5 (look at the top card any time), 601.3 (cast from the top of your library), 122.1b (one kind of keyword
    // counter of your choice); 603.7c (a delayed trigger, once), 202.3 (the mana value of the spell cast), 701.23 (search)
    @Test
    fun vivienMonstersAdvocate() = card(
        name = "Vessa, Beastcaller Envoy",
        cost = "{3}{G}{G}",
        type = "Legendary Planeswalker — Vivien",
        loyalty = "3",
        text = """
            You may look at the top card of your library any time.
            You may cast creature spells from the top of your library.
            [+1]: Create a 3/3 green Beast creature token. Put your choice of a reach counter, a vigilance counter, or a trample counter on it.
            [−2]: When you next cast a creature spell this turn, search your library for a creature card with lesser mana value, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, resultingSpell = creature),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        loyalty(1,
            create(creatureToken("Beast", listOf(Color.Green), 3, 3), bind = "token"),
            Step.Choose(Choice.Option(listOf("reach", "vigilance", "trample")), bind = "counter", chooser = Players.You),
            ifThen(Condition.Chose("counter", "reach"), counters(Objects.Bound("token"), 1, keyword(Keyword.Reach)), otherwise = listOf(
                ifThen(Condition.Chose("counter", "vigilance"), counters(Objects.Bound("token"), 1, keyword(Keyword.Vigilance)),
                    otherwise = listOf(counters(Objects.Bound("token"), 1, keyword(Keyword.Trample))))))),
        loyalty(-2, doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.Cast(and(creature, spellFilter), PlayerFilter.You)), Instructions(steps = listOf(
            search(and(creature, ObjectFilter.ManaValue(Comparison.Less,
                Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Object), Combine.Single)))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle)), Duration.EndOfTurn))),
    )

    // CR 508.4 (put onto the battlefield attacking: not declared as an attacker; its controller chooses what it attacks), 400.7 ("it" is the
    // permanent the card became), 702.12 (indestructible), 401.4 (the rest on the bottom in a random order)
    @Test
    fun winotaJoinerOfForces() = card(
        name = "Talia, Rallier of Packs",
        cost = "{2}{R}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "4/4",
        text = "Whenever a non-Human creature you control attacks, look at the top six cards of your library. You may put a Human creature card from among them onto the battlefield tapped and attacking. It gains indestructible until end of turn. Put the rest of the cards on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(not(sub("Human")), creature, you))),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), bind = "looked", players = Players.You)),
            Step.Choose(Choice.Objects(and(sub("Human"), creature), n(0), n(1), from = looked), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(chosen, Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen), postBind = "put")),
            gains(Objects.Bound("put"), Keyword.Indestructible),
            doing(Effect.Move(Objects.Except(looked, chosen), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )
}
