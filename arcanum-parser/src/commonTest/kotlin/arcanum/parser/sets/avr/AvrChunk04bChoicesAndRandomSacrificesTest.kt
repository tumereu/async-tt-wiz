package arcanum.parser.sets.avr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 04b: a chosen order of types and the sacrifices it gives, a permanent sacrificed at random again and again, permanents and cards
 * in hand exiled together, protection from creatures of the chosen type and cards drawn for a target player's tapped creatures. Invented names, with the
 * oracle text of Rite of Ruin, Tyrant of Discord, Descent into Madness, Riders of Gavony and Tamiyo, the Moon Sage.
 */
class AvrChunk04bChoicesAndRandomSacrificesTest {
    private val each = Players.Bound("player")
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(each))

    /** If one of [orders] was chosen, each player sacrifices [count] of [type]; [text]: what they are asked. */
    private fun inOrders(vararg orders: String, type: ObjectFilter, count: Int, text: String): Step =
        ifThen(Condition.Or(orders.map { Condition.Chose("order", it) }),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(type, theirs), min = n(count), max = n(count)), bind = "sacrificed", chooser = each, text = text),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))))

    // CR 608.2d (the order chosen as it resolves), 608.2e (everybody's choices for one type, those sacrifices at once, then the next type), 101.4
    @Test
    fun riteOfRuin() {
        val acl = "artifacts, then creatures, then lands"
        val alc = "artifacts, then lands, then creatures"
        val cal = "creatures, then artifacts, then lands"
        val cla = "creatures, then lands, then artifacts"
        val lac = "lands, then artifacts, then creatures"
        val lca = "lands, then creatures, then artifacts"
        card(
            name = "Edict of Three Ruins",
            cost = "{5}{R}{R}",
            type = "Sorcery",
            text = "Choose an order for artifacts, creatures, and lands. Each player sacrifices one permanent of their choice of the first type, sacrifices two " +
                "of their choice of the second type, then sacrifices three of their choice of the third type.",
        ) parsesTo abilities(
            spell(
                Step.Choose(Choice.Option(listOf(acl, alc, cal, cla, lac, lca)), bind = "order", chooser = Players.You),
                inOrders(acl, alc, type = artifact, count = 1, text = "Each player sacrifices one artifact of their choice."),
                inOrders(cal, cla, type = creature, count = 1, text = "Each player sacrifices one creature of their choice."),
                inOrders(lac, lca, type = land, count = 1, text = "Each player sacrifices one land of their choice."),
                inOrders(cal, lac, type = artifact, count = 2, text = "Each player sacrifices two artifacts of their choice."),
                inOrders(acl, lca, type = creature, count = 2, text = "Each player sacrifices two creatures of their choice."),
                inOrders(alc, cla, type = land, count = 2, text = "Each player sacrifices two lands of their choice."),
                inOrders(cla, lca, type = artifact, count = 3, text = "Each player sacrifices three artifacts of their choice."),
                inOrders(alc, lac, type = creature, count = 3, text = "Each player sacrifices three creatures of their choice."),
                inOrders(acl, cal, type = land, count = 3, text = "Each player sacrifices three lands of their choice."),
            ),
        )
    }

    // CR 608.2c (repeated in full while the one sacrificed was a nonland permanent, as it last was, 608.2h), 701.21a (their own permanents)
    @Test
    fun tyrantOfDiscord() = card(
        name = "Despot of Clamor",
        cost = "{4}{R}{R}{R}",
        type = "Creature — Elemental",
        pt = "7/7",
        text = "When this creature enters, target opponent chooses a permanent they control at random and sacrifices it. If a nonland permanent is sacrificed " +
            "this way, repeat this process.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.RepeatWhile(
                steps = listOf(
                    Step.Bind(Objects.Random(Objects.Each(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))), n(1)), "chosen"),
                    doing(Effect.Sacrifice(Objects.Bound("chosen"), preBind = "sacrificed", by = Players.Target("opponent"))),
                ),
                condition = Condition.ObjectMatches(Objects.Bound("sacrificed"), and(nonland, permanentFilter)),
            ),
            targets = listOf(targetOpponent)),
    )

    // CR 101.4, 608.2e (everybody chooses in turn order, all exiled at once), 608.2h (X counted once), 108.3 (a hand's cards are their owner's)
    @Test
    fun descentIntoMadness() {
        val despair = CounterKind.Named("despair")
        val x = Value.Of(NumericProperty.Counters(despair), Objects.Self, Combine.Single)
        card(
            name = "Slide into Delirium",
            cost = "{3}{B}{B}",
            type = "Enchantment",
            text = "At the beginning of your upkeep, put a despair counter on this enchantment, then each player exiles X permanents they control and/or cards " +
                "from their hand, where X is the number of despair counters on this enchantment.",
        ) parsesTo abilities(
            triggered(yourUpkeep,
                counters(Objects.Self, 1, despair),
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(or(and(permanentFilter, theirs), and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(each)))), min = x, max = x),
                        bind = "chosen", chooser = each),
                    move(Objects.Bound("chosen"), Zone.Exile)))),
        )
    }

    // CR 702.16a (a quality of two parts: creature and the type), 607.2d (the type chosen as it entered)
    @Test
    fun ridersOfGavony() = card(
        name = "Lancers of Thornwick",
        cost = "{2}{W}{W}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = """
            Vigilance
            As this creature enters, choose a creature type.
            Human creatures you control have protection from creatures of the chosen type.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You)))))),
            affects = Affected.Objects(Objects.Self)),
        static(has(Keyword.Protection(and(creature, ObjectFilter.Sub(SubtypeRef.Remembered("type"))))), affects = Objects.Each(and(sub("Human"), creature, you))),
    )

    // CR 115.1 (any player, you too), 608.2h (counted once); 502.3; 114.1 (the emblem), 402.2, 603.2 (from anywhere)
    @Test
    fun tamiyoTheMoonSage() = card(
        name = "Kasumi, the Tide Sage",
        cost = "{3}{U}{U}",
        type = "Legendary Planeswalker — Tamiyo",
        loyalty = "4",
        text = """
            [+1]: Tap target permanent. It doesn't untap during its controller's next untap step.
            [−2]: Draw a card for each tapped creature target player controls.
            [−8]: You get an emblem with "You have no maximum hand size" and "Whenever a card is put into your graveyard from anywhere, you may return it to your hand."
        """,
    ) parsesTo abilities(
        loyalty(1, tapIt(target("permanent")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("permanent"))))),
            targets = listOf(slot("permanent", permanentFilter))),
        loyalty(-2, doing(Effect.Draw(Players.You, count(and(tapped, creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))))),
            targets = listOf(targetPlayer)),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(
            playerStatic(Mechanic.NoMaximumHandSize),
            triggered(on(EventPattern.ZoneChange(and(cardFilter, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard)),
                Step.May(player = Players.You, steps = listOf(move(Objects.EventObject(EventRole.After), Zone.Hand)))),
        ), Players.You))),
    )
}
