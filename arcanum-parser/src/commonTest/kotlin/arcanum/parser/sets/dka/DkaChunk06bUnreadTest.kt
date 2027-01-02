package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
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
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertTrue

/** DKA chunk 06, second half: a creature card cast from any graveyard whose activated abilities are lent, a brawl of one against the rest, permanents away until
 * the end step, a look as deep as the counters removed, and destroyed cards returned under your control. */
class DkaChunk06bUnreadTest {
    // CR 109.2a (a card in any player's graveyard), 601.3, 603.7b, c (the next cast of that card this turn), 400.7h ("that card" is the spell it became), 608.2h,
    // 611.2c, 613.1f (its activated abilities as they are then, until end of turn)
    @Test
    fun gravemarshLich() = card(
        name = "Gravemarsh Lich",
        cost = "{3}{U}{B}",
        type = "Creature — Zombie Wizard",
        pt = "4/4",
        text = "{1}: You may cast target creature card in a graveyard this turn. When you cast it this turn, this creature gains all activated abilities of that card until end of turn.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You)),
                Affected.Objects(target("card")), Duration.EndOfTurn)),
            doing(Effect.CreateDelayedTrigger(
                youCast(ObjectFilter.Is(target("card"))),
                Instructions(steps = listOf(
                    untilEndOfTurn(Objects.Self, Mechanic.GainAbilitiesOf(Objects.EventObject(EventRole.Object), asResolved = true)),
                )),
                duration = Duration.EndOfTurn,
            )),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))),
        ),
    )

    // CR 608.2c (one instruction, then the other), 608.2f (each half is one damage event), 608.2h (each power read as its damage is dealt); "that player" is the
    // opponent who controls the target
    @Test
    fun kinsfolkMelee() {
        val others = Objects.Bound("those creatures")
        card(
            name = "Kinsfolk Melee",
            cost = "{6}{R}{R}",
            type = "Sorcery",
            text = "Target creature an opponent controls deals damage equal to its power to each other creature that player controls, then each of those creatures deals damage equal to its power to that creature.",
        ) parsesTo abilities(
            spell(
                Step.Bind(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))),
                    not(ObjectFilter.Is(target("creature"))))), "those creatures"),
                damage(power(target("creature")), toObjects(others), source = target("creature")),
                Step.ForEach(Each.Objects(others), bind = "source", together = true, steps = listOf(
                    damage(power(Objects.Bound("source")), toObjects(target("creature")), source = Objects.Bound("source")),
                )),
                targets = listOf(slot("creature", creatureOpponentControls)),
            ),
        )
    }

    // CR 603.7, 400.7, 110.2a: the exiled cards return under each one's owner's control
    @Test
    fun abruptVanishing() = card(
        name = "Abrupt Vanishing",
        cost = "{5}{W}",
        type = "Sorcery",
        text = "Exile all nonland permanents target player controls. Return the exiled cards to the battlefield under their owner's control at the beginning of the next end step.",
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(nonland, permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile, postBind = "exiled"),
            delayed(nextEndStep, doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")))))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 107.3c, 602.2b: X is the number of counters the cost removed, which nobody announces; 401.4: the rest in any order
    @Test
    fun jarOfWatchfulEyes() {
        val eyeball = CounterKind.Named("eyeball")
        card(
            name = "Jar of Watchful Eyes",
            cost = "{3}",
            type = "Artifact",
            text = """
                Whenever a creature you control dies, put two eyeball counters on this artifact.
                {3}, {T}, Remove all eyeball counters from this artifact: Look at the top X cards of your library, where X is the number of eyeball counters removed this way. Put one of them into your hand and the rest on the bottom of your library in any order.
            """,
        ) parsesTo abilities(
            triggered(dies(creatureYouControl), counters(Objects.Self, 2, eyeball)),
            activated(
                cost(mana("{3}"), tap, CostPart.RemoveCounters(eyeball, Value.Of(NumericProperty.Counters(eyeball), Objects.Self, Combine.Single), CostObjects.Self, bind = "removed")),
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Bound("removed"), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                doing(Effect.Move(Objects.Bound("kept"), Destination(Zone.Hand))),
                doing(Effect.Move(Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1))),
            ),
        )
    }

    // CR 122.1: counters of another kind than the cost removed are not "removed this way"
    @Test
    fun countersOfAnotherKindWerentRemovedThisWay() = assertTrue(OracleParser.parse(OracleCard("Jar of Watchful Eyes", "{3}", "Artifact",
        "{3}, {T}, Remove all eyeball counters from this artifact: Draw X cards, where X is the number of charge counters removed this way."))
        .abilities.single() is Ability.Unparsed)

    // CR 701.8a, 110.2a: every card that is in a graveyard, whoever owns it, all at once
    @Test
    fun varekLordOfTheMoor() = card(
        name = "Varek, Lord of the Moor",
        cost = "{2}{W}{B}",
        type = "Legendary Planeswalker — Sorin",
        loyalty = "3",
        text = """
            [+1]: Create a 1/1 black Vampire creature token with lifelink.
            [−2]: You get an emblem with "Creatures you control get +1/+0."
            [−6]: Destroy up to three target creatures and/or other planeswalkers. Return each card put into a graveyard this way to the battlefield under your control.
        """,
    ) parsesTo abilities(
        loyalty(1, create(creatureToken("Vampire", listOf(Color.Black), 1, 1, abilities = listOf(Keyword.Lifelink)))),
        loyalty(-2, doing(Effect.CreateEmblem(listOf(static(pt(1, 0), affects = Objects.Each(creatureYouControl))), Players.You))),
        loyalty(-6,
            doing(Effect.Destroy(target("planeswalkers"), postBind = "destroyed")),
            doing(Effect.Move(Objects.Where(Objects.Bound("destroyed"), and(cardFilter, inZone(Zone.Graveyard))), Destination(Zone.Battlefield, controller = Players.You))),
            targets = listOf(slot("planeswalkers", or(creature, and(another, ObjectFilter.Type(CardType.Planeswalker))), min = 0, max = 3)),
        ),
    )
}
