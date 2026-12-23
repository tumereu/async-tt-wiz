package arcanum.parser.sets.xln

import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.CostObjects
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.KeywordActionKind
import arcanum.api.Layout
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 08: Equipment (CR 301.5, 702.6a), one that transforms into a land (CR 701.27a); explore (CR 701.44) and "whenever a creature
 * you control explores" triggers (CR 603.2); mill (CR 701.17a) and scry (CR 701.22a). */
class XlnChunk08EquipExploreMillScryTest {
    private val equipReminder = "Attach to target creature you control. Equip only as a sorcery."
    private val exploreReminder = "(Reveal the top card of your library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on " +
        "this creature, then put the card back or put it into your graveyard.)"
    private val scryReminder = "(Look at the top card of your library. You may put that card on the bottom.)"
    private val treasureReminder = "(It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")"
    private fun explore(objects: Objects) = Step.Do(Effect.Action(KeywordAction.Explore(objects)))
    /** "Whenever a creature you control explores" (CR 701.44a). */
    private val aCreatureYouControlExplores = on(EventPattern.KeywordActionDone(KeywordActionKind.Explore, objects = creatureYouControl))
    /** "Whenever equipped creature deals combat damage to a player" (CR 510.3a). */
    private val equippedHitsAPlayer = on(EventPattern.Damage(ObjectFilter.Is(equippedCreature), RecipientFilter(players = PlayerFilter.Any), combat = true))
    private val landmark = CounterKind.Named("landmark")

    // CR 702.6a, 613.1f: flying for the creature it is attached to
    @Test
    fun cobbledWings() = card(
        name = "Gullwing Harness",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has flying.
            Equip {1} ({1}: $equipReminder)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying), affects = equippedCreature),
        equip("{1}"),
    )

    // CR 111.2: the target opponent creates and controls the Plants; CR 510.3a, 701.27a: a hit by the equipped creature may transform it;
    // CR 106.1b: three mana of one chosen colour (an audit doubted it: ManaKind.Choose without combination is one colour, false alarm)
    @Test
    fun dowsingDagger() = cardFaces(Layout.Transform,
        card(
            name = "Saltmarsh Dagger",
            cost = "{2}",
            type = "Artifact — Equipment",
            text = """
                When this Equipment enters, target opponent creates two 0/2 green Plant creature tokens with defender.
                Equipped creature gets +2/+1.
                Whenever equipped creature deals combat damage to a player, you may transform this Equipment.
                Equip {2}
            """,
        ) to abilities(
            triggered(entersSelf, doing(Effect.CreateToken(creatureToken("Plant", listOf(Color.Green), 0, 2, abilities = listOf(Keyword.Defender)), n(2),
                Players.Target("opponent"))), targets = listOf(targetOpponent)),
            static(pt(2, 1), affects = equippedCreature),
            triggered(equippedHitsAPlayer, mayTransformSelf),
            equip("{2}"),
        ),
        card(
            name = "Glimmer Hollow",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Saltmarsh Dagger.)
                {T}: Add three mana of any one color.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(3))),
        ),
    )

    // CR 603.2, 701.3a: it attaches to the target Pirate as the trigger resolves
    @Test
    fun piratesCutlass() = card(
        name = "Cutthroat's Hanger",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, attach it to target Pirate you control.
            Equipped creature gets +2/+1.
            Equip {2} ({2}: $equipReminder)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Attach(Objects.Self, Recipients(objects = target("Pirate")))),
            targets = listOf(slot("Pirate", and(sub("Pirate"), you)))),
        static(pt(2, 1), affects = equippedCreature),
        equip("{2}"),
    )

    // CR 510.3a, 111.10a: a Treasure for each hit of the equipped creature
    @Test
    fun pryingBlade() = card(
        name = "Prybar Shiv",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0.
            Whenever equipped creature deals combat damage to a player, create a Treasure token. $treasureReminder
            Equip {2} ({2}: $equipReminder)
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = equippedCreature),
        triggered(equippedHitsAPlayer, createTreasure()),
        equip("{2}"),
    )

    // CR 115.1, 400.7: two target cards of one opponent's graveyard (both in the same graveyard); CR 701.44a: then it explores
    @Test
    fun deadeyeTracker() = card(
        name = "Grave Tracker",
        cost = "{B}",
        type = "Creature — Human Pirate",
        pt = "1/1",
        text = "{1}{B}, {T}: Exile two target cards from an opponent's graveyard. This creature explores. $exploreReminder",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap), move(target("cards"), Zone.Exile), explore(Objects.Self),
            targets = listOf(slot("cards", and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent)), min = 2, max = 2).copy(sameOwner = true))),
    )

    // CR 702.7a; CR 701.44a: it explores as it enters
    @Test
    fun emissaryOfSunrise() = card(
        name = "Dawnwake Emissary",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "2/1",
        text = """
            First strike
            When this creature enters, it explores. $exploreReminder
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf, explore(Objects.Self)),
    )

    // CR 510.3a, 701.44a: it explores after its combat damage to a player
    @Test
    fun emperorsVanguard() = card(
        name = "Vanguard of the Sunken Road",
        cost = "{3}{G}",
        type = "Creature — Human Scout",
        pt = "4/3",
        text = "Whenever this creature deals combat damage to a player, it explores. $exploreReminder",
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, explore(Objects.Self)),
    )

    // CR 701.44a, 603.2: each explore of a creature you control; CR 611.2a
    @Test
    fun lurkingChupacabra() = card(
        name = "Hollowmaw Stalker",
        cost = "{3}{B}",
        type = "Creature — Beast Horror",
        pt = "2/3",
        text = "Whenever a creature you control explores, target creature an opponent controls gets -2/-2 until end of turn.",
    ) parsesTo abilities(
        triggered(aCreatureYouControlExplores, pump(target("creature"), -2, -2), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 701.44a, 603.2: a counter on this creature and 3 life for each explore of a creature you control
    @Test
    fun wildgrowthWalker() = card(
        name = "Tidegrown Walker",
        cost = "{1}{G}",
        type = "Creature — Elemental",
        pt = "1/3",
        text = "Whenever a creature you control explores, put a +1/+1 counter on this creature and you gain 3 life.",
    ) parsesTo abilities(
        triggered(aCreatureYouControlExplores, counters(Objects.Self), gainLife(3)),
    )

    // CR 701.17a, 107.1a: half the target player's library, rounded up
    @Test
    fun fleetSwallower() = card(
        name = "Deepmaw Glutton",
        cost = "{5}{U}{U}",
        type = "Creature — Fish",
        pt = "6/6",
        text = "Whenever this creature attacks, target player mills half their library, rounded up.",
    ) parsesTo abilities(
        triggered(attacksSelf, doing(Effect.Mill(Players.Target("player"), Value.Half(Value.Count(Objects.Each(
            and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))), roundUp = true))),
            targets = listOf(targetPlayer)),
    )

    // CR 207.2c, 603.4: raid, an intervening if on the end step trigger; CR 701.17a
    @Test
    fun navigatorsRuin() = card(
        name = "Wreckwater Omen",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Raid — At the beginning of your end step, if you attacked this turn, target opponent mills four cards.",
    ) parsesTo abilities(
        triggered(yourEndStep, mill(4, Players.Target("opponent")), targets = listOf(targetOpponent), interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 701.22a, 121.1: two lines, two instructions of one spell ability
    @Test
    fun opt() = card(
        name = "Glance Forward",
        cost = "{U}",
        type = "Instant",
        text = """
            Scry 1. $scryReminder
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(scry(1), draw(1)),
    )

    // CR 608.2h: "its mana value was" is the returned permanent as it last existed on the battlefield
    @Test
    fun perilousVoyage() = card(
        name = "Treacherous Crossing",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target nonland permanent you don't control to its owner's hand. If its mana value was 2 or less, scry 2.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Hand),
            Step.If(Condition.ObjectMatches(target("permanent"), manaValue(Comparison.AtMost, 2)), then = listOf(scry(2))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, notYours))),
        ),
    )

    // CR 701.22a; CR 118.3, 406.1: exiling itself is part of the cost; every graveyard's cards are exiled
    @Test
    fun sentinelTotem() = card(
        name = "Driftwatch Totem",
        cost = "{1}",
        type = "Artifact",
        text = """
            When this artifact enters, scry 1. $scryReminder
            {T}, Exile this artifact: Exile all graveyards.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, scry(1)),
        activated(cost(tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), move(Objects.Each(inZone(Zone.Graveyard)), Zone.Exile)),
    )

    // CR 702.12b, 611.2a; CR 701.22a: the reminder text after "Scry 1." is indestructible's
    @Test
    fun shelteringLight() = card(
        name = "Shelter of Dawn",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gains indestructible until end of turn. Scry 1. (Damage and effects that say \"destroy\" don't destroy the creature.)",
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Indestructible), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 122.1, 701.27a: the third landmark counter removes them, transforms it and creates three Treasures
    @Test
    fun treasureMap() = cardFaces(Layout.Transform,
        card(
            name = "Cartographer's Map",
            cost = "{2}",
            type = "Artifact",
            text = """
                {1}, {T}: Scry 1. Put a landmark counter on this artifact. Then if there are three or more landmark counters on it, remove those counters, transform this artifact, and create three Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")
            """,
        ) to abilities(
            activated(cost(mana("{1}"), tap), scry(1), counters(Objects.Self, 1, landmark),
                ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(landmark, atLeast = 3)),
                    doing(Effect.RemoveCounters(Objects.Self, landmark, Value.Of(NumericProperty.Counters(landmark), Objects.Self, Combine.Single))),
                    transformSelf,
                    createTreasure(n(3)))),
        ),
        card(
            name = "Sunken Cache Cove",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Cartographer's Map.)
                {T}: Add {C}.
                {T}, Sacrifice a Treasure: Draw a card.
            """,
        ) to abilities(
            tapForColorless,
            activated(cost(tap, sacrificeA(treasures)), draw(1)),
        ),
    )
}
