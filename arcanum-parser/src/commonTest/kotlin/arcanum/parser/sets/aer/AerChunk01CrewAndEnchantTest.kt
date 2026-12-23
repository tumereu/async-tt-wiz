package arcanum.parser.sets.aer

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 01: Vehicles and crew (CR 301.7, 702.122a), one whose crew cost has an alternative (CR 118.9); Auras (CR 303.4, 702.5a) on
 * artifacts, on creatures or Vehicles, on creatures and on lands. */
class AerChunk01CrewAndEnchantTest {
    private val velocity = CounterKind.Named("velocity")
    private val itself = ObjectFilter.Is(Objects.Self)
    /** "When enchanted artifact is put into a graveyard": from the battlefield, where an enchanted permanent is (CR 303.4b, 603.6e). */
    private val whenEnchantedIsPutIntoAGraveyard: Trigger =
        on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard))
    private val enchantCreatureOrVehicle = enchant(or(creature, vehicle))
    /** "As long as enchanted permanent is a Vehicle, it's a creature in addition to its other types." (CR 205.1b, 611.3a, 613.1d) */
    private val vehicleIsACreature = static(Mechanic.SetTypes(add = listOf(CardType.Creature)), affects = enchanted,
        condition = Condition.ObjectMatches(enchanted, vehicle))

    // ---- Crew

    // CR 511.2 (every end of combat step), 603.4 (the intervening "if", checked again as it resolves); "attacked or blocked": declared as an
    // attacker or as a blocker (CR 508.1, 509.1g); CR 608.2c ("Then if", once the counter is on it), 701.21a (sacrificed by its controller)
    @Test
    fun daredevilDragster() = card(
        name = "Breakneck Roadster",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "4/4",
        text = """
            At end of combat, if this Vehicle attacked or blocked this combat, put a velocity counter on it. Then if it has two or more velocity counters on it, sacrifice it and draw two cards.
            Crew 2 ${crewReminder(2)}
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any),
            counters(Objects.Self, 1, velocity),
            ifThen(hasCounters(velocity, atLeast = 2), sacrificeIt, draw(2)),
            interveningIf = Condition.ObjectMatches(Objects.Self, or(ObjectFilter.AttackedThisCombat,
                ObjectFilter.ThisCombat(EventPattern.Block(itself, ObjectFilter.Any), role = EventRole.Object)))),
        Keyword.Crew(2),
    )

    // CR 118.9, 602.2b: an alternative cost of this object's own crew ability only; CR 702.122a; CR 306.5b (loyalty counters), 109.5 ("you")
    @Test
    fun heartOfKiran() = card(
        name = "Pride of Savelle",
        cost = "{2}",
        type = "Legendary Artifact — Vehicle",
        pt = "4/4",
        text = """
            Flying, vigilance
            Crew 3 ${crewReminder(3)}
            You may remove a loyalty counter from a planeswalker you control rather than pay Pride of Savelle's crew cost.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        Keyword.Crew(3),
        playerStatic(Mechanic.AbilityAlternativeCost(
            ObjectFilter.AbilityOf(source = itself, keyword = Keyword.Crew.Kind),
            cost(CostPart.RemoveCounters(CounterKind.Loyalty, n(1), CostObjects.Choose(and(planeswalker, you), count = n(1)))))),
    )

    // CR 115.1 ("another target": any but this Vehicle), 205.1b, 301.7b
    @Test
    fun peacewalkerColossus() = card(
        name = "Quietstride Titan",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "6/6",
        text = """
            {1}{W}: Another target Vehicle you control becomes an artifact creature until end of turn.
            Crew 4 ${crewReminder(4)}
        """,
    ) parsesTo abilities(
        activated(manaCost("{1}{W}"), becomesArtifactCreature(target("Vehicle")), targets = listOf(slot("Vehicle", and(another, vehicle, you)))),
        Keyword.Crew(4),
    )

    // CR 107.14 ({E} in a cost: one energy counter), 122.1, 702.15b (lifelink)
    @Test
    fun aethersphereHarvester() = card(
        name = "Cloudreach Gatherer",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "3/5",
        text = """
            Flying
            When this Vehicle enters, you get {E}{E} (two energy counters).
            Pay {E}: This Vehicle gains lifelink until end of turn.
            Crew 1 ${crewReminder(1)}
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        entersGetEnergy(2),
        activated(cost(payEnergy(1)), gains(Objects.Self, Keyword.Lifelink)),
        Keyword.Crew(1),
    )

    // CR 702.122a
    @Test
    fun consulateDreadnought() = card(
        name = "Ministry Juggernaut",
        cost = "{1}",
        type = "Artifact — Vehicle",
        pt = "7/11",
        text = "Crew 6 ${crewReminder(6)}",
    ) parsesTo abilities(Keyword.Crew(6))

    // CR 702.122a
    @Test
    fun irontreadCrusher() = card(
        name = "Heavywheel Grinder",
        cost = "{4}",
        type = "Artifact — Vehicle",
        pt = "6/6",
        text = "Crew 3 ${crewReminder(3)}",
    ) parsesTo abilities(Keyword.Crew(3))

    // CR 508.3a (it attacks), 115.1 ("another target": any but this Vehicle), 701.26b (untap)
    @Test
    fun mobileGarrison() = card(
        name = "Roving Barracks",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "3/4",
        text = """
            Whenever this Vehicle attacks, untap another target artifact or creature you control.
            Crew 2 ${crewReminder(2)}
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, untapIt(target("permanent")), targets = listOf(slot("permanent", and(another, or(artifact, creature), you)))),
        Keyword.Crew(2),
    )

    // CR 702.19a (trample), 508.3a, 122.1a
    @Test
    fun untetheredExpress() = card(
        name = "Unbound Locomotive",
        cost = "{4}",
        type = "Artifact — Vehicle",
        pt = "4/4",
        text = """
            Trample
            Whenever this Vehicle attacks, put a +1/+1 counter on it.
            Crew 1 ${crewReminder(1)}
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf, counters(Objects.Self)),
        Keyword.Crew(1),
    )

    // ---- Enchant

    // CR 702.5a, 205.1b, 611.3a, 613.1d (a creature, layer 4), 613.4c (+2/+2, layer 7c), 702.9a
    @Test
    fun aerialModification() = card(
        name = "Skyward Refit",
        cost = "{4}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature or Vehicle
            As long as enchanted permanent is a Vehicle, it's a creature in addition to its other types.
            Enchanted creature gets +2/+2 and has flying.
        """,
    ) parsesTo abilities(
        enchantCreatureOrVehicle,
        vehicleIsACreature,
        static(pt(2, 2), has(Keyword.Flying), affects = enchanted),
    )

    // CR 702.5a, 205.1b, 611.3a, 613.1d, 613.4c, 702.7a (first strike)
    @Test
    fun siegeModification() = card(
        name = "Warpath Refit",
        cost = "{1}{R}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature or Vehicle
            As long as enchanted permanent is a Vehicle, it's a creature in addition to its other types.
            Enchanted creature gets +3/+0 and has first strike.
        """,
    ) parsesTo abilities(
        enchantCreatureOrVehicle,
        vehicleIsACreature,
        static(pt(3, 0), has(Keyword.FirstStrike), affects = enchanted),
    )

    // CR 513.1 (your end step), 303.4e (the Aura's controller and the enchanted artifact's may differ), 120.1; CR 603.6c, 603.10a (a leaves
    // trigger, judged with the board before the event), 111.4 (a token named Gremlin Token)
    @Test
    fun gremlinInfestation() = card(
        name = "Gnawing Nuisance",
        cost = "{3}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact
            At the beginning of your end step, this Aura deals 2 damage to enchanted artifact's controller.
            When enchanted artifact is put into a graveyard, create a 2/2 red Gremlin creature token.
        """,
    ) parsesTo abilities(
        enchant(artifact),
        triggered(yourEndStep, damage(2, Recipients(players = Players.ControllerOf(enchanted)))),
        triggered(whenEnchantedIsPutIntoAGraveyard, create(creatureToken("Gremlin", listOf(Color.Red), 2, 2))),
    )

    // CR 503.1a (your upkeep), 707.2 (a copy of its copiable values), 608.2c ("Then if", with the token); CR 201.2a (objects with one name),
    // 104.2b (an effect says you win)
    @Test
    fun mechanizedProduction() = card(
        name = "Ceaseless Assembly",
        cost = "{2}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact you control
            At the beginning of your upkeep, create a token that's a copy of enchanted artifact. Then if you control eight or more artifacts with the same name as one another, you win the game.
        """,
    ) parsesTo abilities(
        enchant(and(artifact, you)),
        triggered(yourUpkeep,
            create(TokenSpec.CopyOf(enchanted)),
            ifThen(Condition.Compare(Value.MostSharing(Objects.Each(and(artifact, you)), SharedQuality.Name), Comparison.AtLeast, n(8)),
                doing(Effect.WinGame(Players.You)))),
    )

    // CR 205.1b (still an artifact), 613.1d (layer 4), 613.4b (layer 7b); CR 603.6c, 603.10a, 603.6e (the card the artifact became in the
    // graveyard)
    @Test
    fun tezzeretsTouch() = card(
        name = "Artificer's Stirring",
        cost = "{1}{U}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact
            Enchanted artifact is a creature with base power and toughness 5/5 in addition to its other types.
            When enchanted artifact is put into a graveyard, return that card to its owner's hand.
        """,
    ) parsesTo abilities(
        enchant(artifact),
        static(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5)), affects = enchanted),
        triggered(whenEnchantedIsPutIntoAGraveyard, move(Objects.EventObject(EventRole.After), Zone.Hand)),
    )

    // The same trigger on cards outside the set, whose Aura returns itself: the card it became in the graveyard, put there after the permanent it
    // enchanted or with it (CR 400.7f, 704.5m), so not an ability that works in the graveyard (113.6m)
    @Test
    fun genjuOfTheCedars() = card(
        name = "Drowsing Copse",
        cost = "{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant Forest
            When enchanted Forest is put into a graveyard, you may return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        enchant(sub("Forest")),
        triggered(whenEnchantedIsPutIntoAGraveyard, Step.May(listOf(move(Objects.Where(Objects.SelfAfter, inYourGraveyard()), Zone.Hand)), Players.You)),
    )

    // CR 201.5 (its name means this object), 400.7f
    @Test
    fun genjuOfTheRealm() = card(
        name = "Slumber of Five Valleys",
        cost = "{W}{U}{B}{R}{G}",
        type = "Legendary Enchantment — Aura",
        text = """
            Enchant land
            When enchanted land is put into a graveyard, you may return Slumber of Five Valleys from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(whenEnchantedIsPutIntoAGraveyard, Step.May(listOf(move(Objects.Where(Objects.SelfAfter, inYourGraveyard()), Zone.Hand)), Players.You)),
    )

    // CR 508.1c, 509.1b (it can't attack or block), 508.3a (each Vehicle that attacks), 303.4e ("you": the Aura's controller), 406.1
    @Test
    fun caughtInTheBrights() = card(
        name = "Pinned by Headlamps",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
            When a Vehicle you control attacks, exile enchanted creature.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        triggered(on(EventPattern.Attack(vehicleYouControl)), move(enchanted, Zone.Exile)),
    )

    // CR 613.4c; CR 602.1: this Aura, not the enchanted creature, returns to its owner's hand
    @Test
    fun conviction() = card(
        name = "Steady Resolve",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+3.
            {W}: Return this Aura to its owner's hand.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 3), affects = enchanted),
        activated(manaCost("{W}"), move(Objects.Self, Zone.Hand)),
    )

    // CR 702.5a, 502.3 (untap step)
    @Test
    fun iceOver() = card(
        name = "Rime Casing",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact or creature
            Enchanted permanent doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(or(artifact, creature)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 113.10 (the land has the ability), 605.1a (a mana ability), 106.1b (any of the five colors); CR 701.21a, 602.1
    @Test
    fun unbridledGrowth() = card(
        name = "Rampant Tendrils",
        cost = "{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land has "{T}: Add one mana of any color."
            Sacrifice this Aura: Draw a card.
        """,
    ) parsesTo abilities(
        enchant(land),
        static(has(activated(cost(tap), add(ManaKind.Choose(n(1))))), affects = enchanted),
        activated(cost(sacrificeSelf), draw(1)),
    )
}
