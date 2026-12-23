package arcanum.parser.sets.xln

import arcanum.api.Color
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordActionKind
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 07: Vehicles and crew (CR 301.7, 702.122a), one that returns transformed at end of combat (CR 603.7, 712.11a); Auras
 * (CR 303.4, 702.5a); enrage, an ability word on "is dealt damage" triggers (CR 207.2c, 603.2c). */
class XlnChunk07CrewEnchantEnrageTest {
    /** Crew's reminder text for crew [n] (CR 702.122a). */
    private fun crewReminder(n: Int) =
        "(Tap any number of creatures you control with total power $n or more: This Vehicle becomes an artifact creature until end of turn.)"
    /** "Enrage — Whenever this creature is dealt damage": once per damage event to it, whatever the number of sources (CR 207.2c, 603.2c,
     * 120.3). */
    private val enrage = on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), per = DamageOccurrence.Recipient))

    // CR 603.7a, 603.7e: the attack trigger makes a delayed trigger, which does both at end of combat (CR 511.2): it exiles the Vehicle and
    // returns the exiled card (a new object, CR 400.7) with its back face up (CR 712.11a) under the delayed trigger's controller's control
    // (CR 110.2a); CR 702.122a (crew); the land's loot and draw (CR 701.9a), and a target card in your graveyard (CR 115.1)
    @Test
    fun conquerorsGalleon() = cardFaces(Layout.Transform,
        card(
            name = "Marauder's Carrack",
            cost = "{4}",
            type = "Artifact — Vehicle",
            pt = "2/10",
            text = """
                When this Vehicle attacks, exile it at end of combat, then return it to the battlefield transformed under your control.
                Crew 4 ${crewReminder(4)}
            """,
        ) to abilities(
            triggered(attacksSelf, doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), Instructions(steps = listOf(
                doing(Effect.Move(Objects.Self, Destination(Zone.Exile), postBind = "exiled")),
                doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, controller = Players.You, transformed = true)))))))),
            Keyword.Crew(4),
        ),
        card(
            name = "Marauder's Cove",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Marauder's Carrack.)
                {T}: Add {C}.
                {2}, {T}: Draw a card, then discard a card.
                {4}, {T}: Draw a card.
                {6}, {T}: Return target card from your graveyard to your hand.
            """,
        ) to abilities(
            tapForColorless,
            activated(cost(mana("{2}"), tap), draw(1), discard(1)),
            activated(cost(mana("{4}"), tap), draw(1)),
            activated(cost(mana("{6}"), tap), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(cardFilter)))),
        ),
    )

    // CR 702.20b (vigilance), 702.122a
    @Test
    fun duskLegionDreadnought() = card(
        name = "Nightfleet Warship",
        cost = "{5}",
        type = "Artifact — Vehicle",
        pt = "4/6",
        text = """
            Vigilance
            Crew 2 ${crewReminder(2)}
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Crew(2),
    )

    // CR 613.4c (a creature type's lord, your Pirates only); CR 510.2, 603.2: "that player" is the player dealt the combat damage, who
    // chooses the card (CR 701.9b); CR 702.122a
    @Test
    fun fellFlagship() = card(
        name = "Blackwake Flagship",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "3/3",
        text = """
            Pirates you control get +1/+0.
            Whenever this Vehicle deals combat damage to a player, that player discards a card.
            Crew 3 ${crewReminder(3)}
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(sub("Pirate"), you))),
        triggered(combatDamageToAPlayer, discard(1, Players.EventPlayer)),
        Keyword.Crew(3),
    )

    // CR 701.44a, 701.44b: a creature you control explores; the counter goes on this Vehicle whether or not it is a creature (CR 122.1a)
    @Test
    fun shadowedCaravel() = card(
        name = "Shrouded Pinnace",
        cost = "{2}",
        type = "Artifact — Vehicle",
        pt = "2/2",
        text = """
            Whenever a creature you control explores, put a +1/+1 counter on this Vehicle.
            Crew 2 ${crewReminder(2)}
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.KeywordActionDone(KeywordActionKind.Explore, objects = creatureYouControl)), counters(Objects.Self)),
        Keyword.Crew(2),
    )

    // CR 702.122a, 301.7b (its printed 4/3 once it is a creature)
    @Test
    fun sleekSchooner() = card(
        name = "Swift Brigantine",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "4/3",
        text = "Crew 1 ${crewReminder(1)}",
    ) parsesTo abilities(
        Keyword.Crew(1),
    )

    // CR 702.5a (enchant), 303.4b (enchanted creature: the one it is attached to), 701.26a, 502.3 (it doesn't untap in its controller's
    // untap step)
    @Test
    fun castawaysDespair() = card(
        name = "Marooned Anguish",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 702.5a, 613.4c, 613.1f (it gains lifelink), 702.15b
    @Test
    fun markOfTheVampire() = card(
        name = "Sign of the Bloodkin",
        cost = "{3}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has lifelink.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Lifelink), affects = enchanted),
    )

    // CR 702.5a (enchant land); CR 603.3d (the enters trigger's target, a creature you control); CR 613.1f: the land gains a mana ability
    // that adds two mana of one colour chosen as it resolves, both of that colour (CR 106.1a, 605.1a; the audit's doubt is a false alarm:
    // `ManaKind.Choose` without `combination` is one colour for all of it)
    @Test
    fun newHorizons() = card(
        name = "Unseen Horizons",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, put a +1/+1 counter on target creature you control.
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        static(has(activated(cost(tap), add(anyOneColor(2)))), affects = enchanted),
    )

    // CR 702.5a, 613.4c, 702.9a
    @Test
    fun oneWithTheWind() = card(
        name = "Kin of the Gale",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Flying), affects = enchanted),
    )

    // CR 702.5a, 603.6a (it enters), 119.1 (life), 508.1c, 509.1b (it can't attack or block)
    @Test
    fun piousInterdiction() = card(
        name = "Devout Prohibition",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, you gain 2 life.
            Enchanted creature can't attack or block.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, gainLife(2)),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
    )

    // CR 702.5a, 613.4c, 702.10b (haste: it attacks the turn it comes under your control)
    @Test
    fun swashbuckling() = card(
        name = "Cutlass Flourish",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has haste.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Haste), affects = enchanted),
    )

    // CR 207.2c (enrage), 603.2c; CR 122.1a: a +1/+1 counter on each other creature you control, never on this one
    @Test
    fun bellowingAegisaur() = card(
        name = "Roaring Shieldsaur",
        cost = "{5}{W}",
        type = "Creature — Dinosaur",
        pt = "3/5",
        text = "Enrage — Whenever this creature is dealt damage, put a +1/+1 counter on each other creature you control.",
    ) parsesTo abilities(
        triggered(enrage, counters(Objects.Each(and(another, creature, you))), abilityWord = "Enrage"),
    )

    // CR 207.2c, 603.2c; CR 701.23a, 701.24a: a basic land card onto the battlefield tapped, then the shuffle, all of it optional (CR 608.2d)
    @Test
    fun rangingRaptors() = card(
        name = "Wandering Raptors",
        cost = "{2}{G}",
        type = "Creature — Dinosaur",
        pt = "2/3",
        text = "Enrage — Whenever this creature is dealt damage, you may search your library for a basic land card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        triggered(enrage, Step.May(listOf(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), Players.You),
            abilityWord = "Enrage"),
    )

    // CR 207.2c, 603.2c; CR 111.1, 111.4 (a 3/3 green Dinosaur token with trample, CR 702.19a)
    @Test
    fun raptorHatchling() = card(
        name = "Raptor Fledgling",
        cost = "{1}{R}",
        type = "Creature — Dinosaur",
        pt = "1/1",
        text = "Enrage — Whenever this creature is dealt damage, create a 3/3 green Dinosaur creature token with trample.",
    ) parsesTo abilities(
        triggered(enrage, create(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, abilities = listOf(Keyword.Trample))), abilityWord = "Enrage"),
    )

    // CR 207.2c, 603.2c, 119.1
    @Test
    fun ravenousDaggertooth() = card(
        name = "Famished Sawtooth",
        cost = "{2}{G}",
        type = "Creature — Dinosaur",
        pt = "3/2",
        text = "Enrage — Whenever this creature is dealt damage, you gain 2 life.",
    ) parsesTo abilities(
        triggered(enrage, gainLife(2), abilityWord = "Enrage"),
    )

    // CR 207.2c, 603.2c, 121.1
    @Test
    fun ripjawRaptor() = card(
        name = "Rendclaw Raptor",
        cost = "{2}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "4/5",
        text = "Enrage — Whenever this creature is dealt damage, draw a card.",
    ) parsesTo abilities(
        triggered(enrage, draw(1), abilityWord = "Enrage"),
    )

    // CR 702.8a (flash); CR 207.2c, 603.2c; CR 608.2c: "it" is the creature dealt the damage, which gets no counter once it has left the
    // battlefield (the reminder text, CR 400.7)
    @Test
    fun snappingSailback() = card(
        name = "Biting Sailback",
        cost = "{4}{G}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = """
            Flash
            Enrage — Whenever this creature is dealt damage, put a +1/+1 counter on it. (It must survive the damage to get the counter.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(enrage, counters(Objects.EventObject(EventRole.Object)), abilityWord = "Enrage"),
    )

    // CR 207.2c, 603.2c; CR 115.1: one target, an opponent or any planeswalker; CR 113.7a: this creature deals the damage, as it last
    // existed if the damage it was dealt destroyed it (CR 608.2h)
    @Test
    fun sunCrownedHunters() = card(
        name = "Sun-Helmed Stalkers",
        cost = "{4}{R}{R}",
        type = "Creature — Dinosaur",
        pt = "5/4",
        text = "Enrage — Whenever this creature is dealt damage, it deals 3 damage to target opponent or planeswalker.",
    ) parsesTo abilities(
        triggered(enrage, damage(3, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1))),
            abilityWord = "Enrage"),
    )
}
