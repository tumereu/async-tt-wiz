package arcanum.parser.sets.khm

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import arcanum.parser.cube.whileExiled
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
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun cosimaGodOfTheVoyage() {
        val voyage = CounterKind.Named("voyage")
        val counters = Value.Of(NumericProperty.Counters(voyage), Objects.Self, Combine.Single)
        val x = Value.Bound("X")
        val gained = triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(land, you), to = Zone.Battlefield))),
            Step.Pay(Cost(listOf(CostPart.PutCounters(voyage, Value.Fixed(1), CostObjects.Self))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(
                Step.BindValue(counters, "X"),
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
                    doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Land, holder = PlayerFilter.You)),
                        Affected.Objects(whileExiled()), Duration.Indefinitely))),
                Keyword.Crew(1),
            ),
        )
    }

    // CR 610.3, 101.4: every opponent's hand is revealed; for each opponent you choose a creature card from it, and they are exiled together
    // until this leaves the battlefield, kept for "exiled with" (CR 607.2a). CR 107.3a, 707.2, 611.2a: the {X} ability chooses one of those
    // with mana value X and this becomes a copy of it for good. CR 614.12, 114.2, 607.1d: as the back face enters, its controller gets an
    // emblem whose "cards exiled with <name>" are the cards that permanent's loyalty abilities exiled; any colour pays for them (CR 609.4b)
    @Test
    fun velkaGodOfDeceit() {
        val exiled = Objects.Bound("exiled")
        val linked = Objects.Bound("linked-exiled")
        val opponent = Players.Bound("opponent")
        val playExiled = static(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You, manaAsAnyColorOnly = true),
            affects = Objects.Remembered("exiled", ofCreator = true))
        cardFaces(Layout.ModalDoubleFaced,
            card(
                name = "Khmfx Velka, God of Deceit", cost = "{1}{B}", type = "Legendary Creature — God", pt = "2/1",
                text = """
                    When Khmfx Velka enters, each opponent reveals their hand. For each opponent, exile a creature card they revealed this way until Khmfx Velka leaves the battlefield.
                    {X}: Choose a creature card exiled with Khmfx Velka with mana value X. Khmfx Velka becomes a copy of that card.
                """,
            ) to abilities(
                whenThisEnters(
                    doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Opponent))))),
                    Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                        Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent))), Value.Fixed(1), Value.Fixed(1)),
                            bind = "chosen", chooser = Players.You),
                        doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")))),
                    doing(Effect.Remember("exiled", exiled))),
                activated(cost(mana("{X}")),
                    Step.Choose(Choice.Objects(and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X")), inZone(Zone.Exile)),
                        Value.Fixed(1), Value.Fixed(1), from = Objects.Remembered("exiled")), bind = "chosen", chooser = Players.You, remember = true),
                    doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(Objects.Bound("chosen"))), Affected.Objects(Objects.Self), Duration.Indefinitely))).let { it.copy(instructions = it.instructions.copy(announced = listOf("X"))) },
            ),
            card(
                name = "Khmfx Tobalt, Starry Impostor", cost = "{5}{B}{R}", type = "Legendary Planeswalker — Tibalt", loyalty = "5",
                text = """
                    As Khmfx Tobalt enters, you get an emblem with "You may play cards exiled with Khmfx Tobalt, Starry Impostor, and you may spend mana as though it were mana of any color to cast those spells."
                    [+2]: Exile the top card of each player's library.
                    [−3]: Exile target artifact or creature.
                    [−8]: Exile all graveyards. Add {R}{R}{R}.
                """,
            ) to abilities(
                static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                    modify = listOf(Modification.AsEnters(listOf(emblem(playExiled)))))),
                loyalty(2,
                    doing(Effect.Move(Objects.LibraryCards(Players.Each(PlayerFilter.Any), Value.Fixed(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                    doing(Effect.Remember("exiled", exiled))),
                loyalty(-3,
                    doing(Effect.Move(Objects.Target("permanent"), Destination(Zone.Exile), postBind = "exiled")),
                    doing(Effect.Remember("exiled", exiled)),
                    targets = listOf(slot("permanent", or(artifact, creature)))),
                loyalty(-8,
                    doing(Effect.Move(Objects.Each(inZone(Zone.Graveyard)), Destination(Zone.Exile), postBind = "linked-exiled")),
                    doing(Effect.Remember("exiled", linked)),
                    doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}")!!)), Players.You))),
            ),
        )
    }
}
