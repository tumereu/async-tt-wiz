package arcanum.parser.sets.khm

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Color
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM fixes: a supertype or colour beside a creature type in an "or" list describes the same creatures; a number chosen at random. */
class KhmFixesTest {
    // CR 205.4a, 205.3m: "snow or Zombie creatures" are creatures that are snow or Zombies, not every snow permanent
    @Test
    fun snowOrZombieCreatures() = card(
        name = "Khmfx Frost Banner", cost = "{2}{U}{B}", type = "Enchantment",
        text = "Snow or Zombie creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(ObjectFilter.Super(Supertype.Snow), sub("Zombie")), creature, you))),
    )

    // CR 105.2, 205.3m: likewise a colour: white creatures or Zombie creatures, not every white permanent
    @Test
    fun whiteOrZombieCreatures() = card(
        name = "Khmfx Pale Banner", cost = "{2}{W}{B}", type = "Enchantment",
        text = "White or Zombie creatures you control get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(or(ObjectFilter.OfColor(arcanum.api.ColorRef.Literal(Color.White)), sub("Zombie")), creature, you))),
    )

    // CR 701.6a (counter), 701.17a (mill), 608.2g (cast while it resolves), 608.2h ("its controller", "that spell" as it last existed): the number
    // is chosen at random, nobody chooses it and no die is rolled (CR 706); the cards exiled and not cast go to the bottom in a random order
    @Test
    fun tibaltsTrickery() = card(
        name = "Khmfx Trickster's Ruse", cost = "{1}{R}", type = "Instant",
        text = "Counter target spell. Choose 1, 2, or 3 at random. Its controller mills that many cards, then exiles cards from the top of their library until they exile a nonland card with a different name than that spell. They may cast that card without paying its mana cost. Then they put the exiled cards on the bottom of their library in a random order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            Step.Choose(Choice.Number(Value.Fixed(1), Value.Fixed(3)), bind = "random", chooser = Players.You, atRandom = true),
            doing(Effect.Mill(Players.ControllerOf(target("spell")), Value.Bound("random"))),
            doing(Effect.RevealUntil(and(nonland, ObjectFilter.Not(ObjectFilter.SameNameAs(target("spell")))), library = Players.ControllerOf(target("spell")),
                count = Value.Fixed(1), reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.ControllerOf(target("spell"))))),
                Players.ControllerOf(target("spell"))),
            doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), ObjectFilter.InZone(Zone.Exile)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(slot("spell", spellFilter)),
        ),
    )

    // CR 712 (modal double-faced); front: the exiled card gains a triggered ability that works in exile (its intervening if, CR 603.4, 113.6k),
    // X counted on it as the ability resolves (CR 608.2h); back: "that many" is the combat damage dealt (CR 120.3, 510.2), lands among the
    // exiled cards playable while they stay exiled (CR 305.1, 400.7)
    @Test
    fun cosimaGodOfTheVoyage() {
        val voyage = CounterKind.Named("voyage")
        val x = Value.Of(NumericProperty.Counters(voyage), Objects.Self, Combine.Single)
        val gained = triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(land, you), to = Zone.Battlefield))),
            Step.Pay(Cost(listOf(CostPart.PutCounters(voyage, Value.Fixed(1), CostObjects.Self))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(
                doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, counters = listOf(CountersToPut(CounterKind.PowerToughness(1, 1), x))))),
                doing(Effect.Draw(Players.You, x)))),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Exile)), functionsIn = listOf(Zone.Exile))
        cardFaces(Layout.ModalDoubleFaced,
            card(
                name = "Khmfx Voyager, God of Tides", cost = "{2}{U}", type = "Legendary Creature — God", pt = "2/4",
                text = "At the beginning of your upkeep, you may exile Khmfx Voyager. If you do, it gains \"Whenever a land you control enters, if Khmfx Voyager is exiled, you may put a voyage counter on it. If you don't, return Khmfx Voyager to the battlefield with X +1/+1 counters on it and draw X cards, where X is the number of voyage counters on it.\"",
            ) to abilities(
                triggered(Trigger.On(listOf(EventPattern.StepBegins(TurnStep.Upkeep, PlayerFilter.You))),
                    Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Self, from = Zone.Battlefield, postBind = "exiled"))), payer = Players.You, bind = "paid"),
                    Step.If(Condition.Did("paid"), then = listOf(doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(gained))),
                        Affected.Objects(Objects.Bound("exiled")), Duration.Indefinitely))))),
            ),
            card(
                name = "Khmfx Omen Keel", cost = "{1}{U}", type = "Legendary Artifact — Vehicle", pt = "3/3",
                text = """
                    Whenever a Vehicle you control deals combat damage to a player, that player exiles that many cards from the top of their library. You may play lands from among those cards for as long as they remain exiled.
                    Crew 1
                """,
            ) to abilities(
                triggered(Trigger.On(listOf(EventPattern.Damage(and(sub("Vehicle"), you), RecipientFilter(players = PlayerFilter.Any), combat = true))),
                    doing(Effect.Move(Objects.LibraryCards(Players.EventPlayer, Value.EventAmount, fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                    doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                        Affected.Objects(Objects.Where(Objects.Bound("exiled"), ObjectFilter.Type(CardType.Land))), Duration.Indefinitely))),
                Keyword.Crew(1),
            ),
        )
    }
}
