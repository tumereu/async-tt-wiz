package arcanum.parser.sets.cubes4

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.m12.*
import kotlin.test.Test

/** CUBES4 chunk 08: artifacts, sacrifices and returns. */
class Cubes4Chunk08ThopterpaloozaTest {
    private val x: Value = Value.Announced("X")
    private val sacrificed = Objects.Bound("sacrificed")
    private val atMostX = ObjectFilter.ManaValue(Comparison.AtMost, x)

    private fun add(mana: String): Step = doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!)), Players.You))

    /** An activated ability whose cost or effect has an X chosen as it is activated (CR 107.3a). */
    private fun activatedWithX(cost: arcanum.api.Cost, step: Step, rules: arcanum.api.ActivationRules = anyTime) =
        Ability.Activated(cost, Instructions(steps = listOf(step), announced = listOf("X")), rules)

    // CR 115.6: any number, none too; 400.3: each to its owner's hand
    @Test
    fun herdsmansBargain() = card(
        name = "Herdsman's Bargain",
        cost = "{W}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Return any number of target creatures you control to their owner's hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creatureYouControl, min = 0, max = null))),
    )

    // CR 107.3a, 118.3, 605.1a: X is the number of counters removed; "it" is this artifact, exiled as part of the cost
    @Test
    fun sandglassOfTheVanished() {
        val time = CounterKind.Time
        card(
            name = "Sandglass of the Vanished",
            cost = "{2}{W}",
            type = "Artifact",
            text = """
                {T}: Add {W}. Put a time counter on this artifact.
                {T}, Remove X time counters from this artifact and exile it: Return each nonland permanent card with mana value X from your graveyard to the battlefield. Activate only as a sorcery.
            """,
        ) parsesTo abilities(
            activated(cost(tap), add("{W}"), counters(Objects.Self, 1, time)),
            activatedWithX(
                cost(tap, CostPart.RemoveCounters(time, x, CostObjects.Self), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
                move(Objects.Each(inYourGraveyard(nonland, permanentCard, ObjectFilter.ManaValue(Comparison.Equal, x))), Zone.Battlefield, postBind = "returned"),
                asSorcery,
            ),
        )
    }

    // CR 400.3
    @Test
    fun recallTheWorks() = card(
        name = "Recall the Works",
        cost = "{U}",
        type = "Instant",
        text = "Return all artifacts you control to their owner's hand.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(artifact, you)), Zone.Hand)),
    )

    // CR 108.3, 109.2: the artifacts on the battlefield the player owns, whoever controls them
    @Test
    fun tolvarsSummons() = card(
        name = "Tolvar's Summons",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return all artifacts target player owns to their hand.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(artifact, ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Hand),
            targets = listOf(targetPlayer)),
    )

    // CR 702.41a
    @Test
    fun cogwiseInsight() = card(
        name = "Cogwise Insight",
        cost = "{4}{U}",
        type = "Sorcery",
        text = """
            Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
            Draw two cards.
        """,
    ) parsesTo abilities(
        Keyword.Affinity(forWhat = artifact, printed = "artifacts"),
        spell(draw(2)),
    )

    // CR 601.2b, 601.2h, 701.21a: the payer's own creature (the audit's "no controlled by you" is a false alarm)
    @Test
    fun thinningTheMeek() = card(
        name = "Thinning the Meek",
        cost = "{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Add {B}{B}{B}{B}.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(add("{B}{B}{B}{B}")),
    )

    // CR 608.2c, 700.4: from the battlefield only, this turn only
    @Test
    fun noPeaceForTheFallen() = card(
        name = "No Peace for the Fallen",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "Sacrifice this enchantment: Return to your hand all creature cards in your graveyard that were put there from the battlefield this turn.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), move(Objects.Each(and(creature, *yourGraveyard.toTypedArray(),
            ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Battlefield, to = Zone.Graveyard)))), Zone.Hand)),
    )

    // CR 602.2b, 601.2c: the card is a target of the ability; 701.21a: "if you do" holds only when an artifact was sacrificed; 603.7c: the emblem's
    // trigger returns the card that was put into the graveyard; 903.3a
    @Test
    fun dorvaneScrapVisionary() = card(
        name = "Dorvane, Scrap Visionary",
        cost = "{3}{R}",
        type = "Legendary Planeswalker — Daretti",
        loyalty = "3",
        text = """
            [+2]: Discard up to two cards, then draw that many cards.
            [−2]: Sacrifice an artifact. If you do, return target artifact card from your graveyard to the battlefield.
            [−10]: You get an emblem with "Whenever an artifact is put into your graveyard from the battlefield, return that card to the battlefield at the beginning of the next end step."
            Dorvane, Scrap Visionary can be your commander.
        """,
    ) parsesTo abilities(
        loyalty(2,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(2)), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("chosen"))))),
        loyalty(-2,
            Step.Choose(Choice.Objects(and(artifact, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(sacrificed, postBind = "sacrificed")),
            ifThen(Condition.Compare(Value.Count(sacrificed), Comparison.AtLeast, n(1)), move(target("card"), Zone.Battlefield)),
            targets = listOf(slot("card", inYourGraveyard(artifact)))),
        loyalty(-10, doing(Effect.CreateEmblem(listOf(triggered(
            on(EventPattern.ZoneChange(and(artifact, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            delayed(nextEndStep, move(Objects.Bound("sacrificed"), Zone.Battlefield)))), players = Players.You))),
        Ability.Static(emptyList(), affects = Affected.Objects(Objects.Self), functionsIn = emptyList()),
    )

    // CR 608.2c, 608.2d: the number sacrificed as it resolves
    @Test
    fun finalThrow() = card(
        name = "Final Throw",
        cost = "{R}",
        type = "Instant",
        text = "Sacrifice any number of creatures. Final Throw deals that much damage to any target.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(creatureYouControl, n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("chosen"), postBind = "sacrificed")),
            damage(Value.Count(sacrificed), toAny),
            targets = listOf(anyTarget),
        ),
    )

    // CR 614.10, 602.2b, 701.26a: the payer's own untapped creatures (the audit's "no controlled by you" is a false alarm)
    @Test
    fun sporelingLevy() = card(
        name = "Sporeling Levy",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Skip your draw step.
            {1}, Tap two untapped creatures you control: Draw a card.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.SkipStep(TurnStep.Draw)),
        activated(cost(mana("{1}"), CostPart.TapObjects(CostObjects.Choose(creature, count = n(2)))), draw(1)),
    )

    // CR 107.3c: X is counted as the ability resolves
    @Test
    fun titanwrightVault() = card(
        name = "Titanwright Vault",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}, {T}, Discard a card: Look at the top X cards of your library, where X is the number of artifacts you control. Put one of those cards into your hand and the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{3}"), tap, discardACard),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, count(and(artifact, you)), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 106.7, 118.4
    @Test
    fun frontierOfProgress() = card(
        name = "Frontier of Progress",
        cost = null,
        type = "Land",
        text = """
            {T}, Pay 1 life: Add one mana of any type that a land you control could produce.
            {3}, {T}: You may put a land card from your hand onto the battlefield tapped.
            {1}, {T}, Sacrifice this land: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap, CostPart.PayLife(n(1))), doing(Effect.AddMana(ManaProduction(ManaKind.AsCouldProduce(and(land, you), n(1))), Players.You))),
        activated(cost(mana("{3}"), tap),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true)),
        activated(cost(mana("{1}"), tap, sacrificeSelf), draw(1)),
    )

    // CR 202.3, 702.29a
    @Test
    fun verminPurge() = card(
        name = "Vermin Purge",
        cost = "{W}{B}",
        type = "Sorcery",
        text = """
            Destroy all nonland permanents with mana value 1 or less.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(nonland, permanentFilter, manaValue(Comparison.AtMost, 1))))),
        Keyword.Cycling(manaCost("{2}")),
    )

    // CR 107.3a, 109.2: "artifact, creature, and enchantment" are three kinds of permanent, each of them one object however many it is
    @Test
    fun ruinousCompact() = card(
        name = "Ruinous Compact",
        cost = "{1}{B}{G}",
        type = "Enchantment",
        text = "{X}, Sacrifice this enchantment: Destroy each artifact, creature, and enchantment with mana value X or less.",
    ) parsesTo abilities(
        activatedWithX(cost(mana("{X}"), sacrificeSelf), destroy(Objects.Each(and(or(artifact, creature, enchantment), atMostX)))),
    )

    // CR 500.7, 701.21a: the payer's own artifacts (the audit's doubt is a false alarm)
    @Test
    fun hourStrainer() = card(
        name = "Hour Strainer",
        cost = "{U}{B}",
        type = "Artifact",
        text = "{T}, Sacrifice five artifacts: Take an extra turn after this one.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.Sacrifice(CostObjects.Choose(artifact, count = n(5)))), doing(Effect.ExtraTurn(Players.You))),
    )

    // CR 701.19a
    @Test
    fun solderFlask() = card(
        name = "Solder Flask",
        cost = "{0}",
        type = "Artifact",
        text = "Sacrifice this artifact: Regenerate target artifact.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), doing(Effect.Action(KeywordAction.Regenerate(target("artifact")))), targets = listOf(slot("artifact", artifact))),
    )
}
