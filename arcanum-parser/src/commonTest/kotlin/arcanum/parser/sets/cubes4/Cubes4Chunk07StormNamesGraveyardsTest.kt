package arcanum.parser.sets.cubes4

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Designation
import arcanum.api.Destination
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
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.m12.*
import kotlin.test.Test

/** CUBES4 chunk 07: storm, ripple, the same name and replaced graveyards. */
class Cubes4Chunk07StormNamesGraveyardsTest {
    private fun sameNameAs(objects: Objects): ObjectFilter = ObjectFilter.SameNameAs(objects)

    // CR 702.40a, 303.4a, 611.3a: each enchantment you control, this Aura too
    @Test
    fun gustwovenForm() = card(
        name = "Gustwoven Form",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies. Copies become tokens.)
            Enchant creature you control
            Enchanted creature gets +1/+1 for each enchantment you control.
        """,
    ) parsesTo abilities(
        Keyword.Storm,
        enchant(creatureYouControl),
        static(Mechanic.ModifyPowerToughness(count(and(enchantment, you)), count(and(enchantment, you))), affects = enchanted),
    )

    // CR 702.27a, 702.40a, 611.2c
    @Test
    fun feverOfEmbers() = card(
        name = "Fever of Embers",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Buyback {2} (You may pay an additional {2} as you cast this spell. If you do, put this card into your hand as it resolves.)
            Creatures you control get +1/+0 until end of turn.
            Storm (When you cast this spell, copy it for each spell cast before it this turn.)
        """,
    ) parsesTo abilities(
        Keyword.Buyback(manaCost("{2}")),
        spell(pump(Objects.Each(creatureYouControl), 1, 0)),
        Keyword.Storm,
    )

    // CR 702.40a
    @Test
    fun gatheringTheFallen() = card(
        name = "Gathering the Fallen",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Return target creature card from your graveyard to your hand.
            Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies.)
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
        Keyword.Storm,
    )

    // CR 702.60a, 613.1f: the spells you cast, whoever controls them later
    @Test
    fun resonantPillar() = card(
        name = "Resonant Pillar",
        cost = "{5}",
        type = "Legendary Artifact",
        text = "Spells you cast have ripple 4. (Whenever you cast a spell, you may reveal the top four cards of your library. You may cast spells with the same name as that spell from among the revealed cards without paying their mana costs. Put the rest on the bottom of your library.)",
    ) parsesTo abilities(
        static(has(Keyword.Ripple(4)), affects = Objects.Each(and(spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You)))),
    )

    // CR 201.2a, 115.10a: only the first is a target
    @Test
    fun repeatingWreckage() = card(
        name = "Repeating Wreckage",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Destroy target artifact and all other artifacts with the same name as that artifact.",
    ) parsesTo abilities(
        spell(
            destroy(Objects.Union(listOf(
                target("artifact"),
                Objects.Each(and(not(ObjectFilter.Is(target("artifact"))), artifact, sameNameAs(target("artifact")))),
            ))),
            targets = listOf(slot("artifact", artifact)),
        ),
    )

    // CR 201.2a, 608.2h (the spell's name, also once it is gone), 109.2a, 110.2a (each player's own cards, under their own control)
    @Test
    fun rootkinProcession() = card(
        name = "Rootkin Procession",
        cost = "{2}{B}{G}",
        type = "Enchantment",
        text = "Whenever a player casts a creature spell, each player returns all cards with the same name as that spell from their graveyard to the battlefield.",
    ) parsesTo abilities(
        Objects.Each(and(cardFilter, sameNameAs(Objects.EventObject(EventRole.Object)), inZone(Zone.Graveyard))).let { namesakes ->
            triggered(on(EventPattern.Cast(creature, PlayerFilter.Any)), move(namesakes, Zone.Battlefield, controller = Players.OwnerOf(namesakes)))
        },
    )

    // CR 603.10a: the name it had on the battlefield; CR 701.23a
    @Test
    fun kindredRecollection() = card(
        name = "Kindred Recollection",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "Whenever a nontoken creature you control dies, you may search your library for a card with the same name as that creature, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(dies(and(not(token), creature, you)), Step.May(listOf(
            search(and(cardFilter, sameNameAs(Objects.EventObject(EventRole.Before))), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle), player = Players.You)),
    )

    // CR 614.1a, 400.3 (a card goes only to its owner's graveyard), 303.4b, 701.20a
    @Test
    fun cycleOfDawnAndDusk() = card(
        name = "Cycle of Dawn and Dusk",
        cost = "{G/W}{G/W}",
        type = "Enchantment — Aura",
        text = """
            Enchant player
            If a card would be put into enchanted player's graveyard from anywhere, instead that card is revealed and put on the bottom of that player's library.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.Is(enchantedPlayer))), to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = -1), reveal = true)))),
    )

    // CR 726.1, 603.4, 115.6
    @Test
    fun cryptHomage() = card(
        name = "Crypt Homage",
        cost = "{3}{B}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you become the monarch.
            At the beginning of your end step, if you're the monarch, return up to one target creature card from your graveyard to your hand.
            Whenever a creature you control dies, each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GiveDesignation(Players.You, Designation.Monarch))),
        triggered(yourEndStep, move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0)),
            interveningIf = Condition.PlayerMatches(Players.You, PlayerFilter.Has(Designation.Monarch))),
        triggered(dies(creatureYouControl), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 109.2, 608.2i: "the permanent exiled this way" as it last was on the battlefield; CR 115.3 (two instances of "target")
    @Test
    fun wreckingEncroachment() = card(
        name = "Wrecking Encroachment",
        cost = "{3}{G}",
        type = "Instant",
        text = "Exile target artifact or enchantment. Put X +1/+1 counters on target creature you control, where X is the mana value of the permanent exiled this way.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("permanent"), Destination(Zone.Exile), arrivedBind = "permanents exiled this way")),
            counters(target("creature"), Value.Of(NumericProperty.ManaValue, Objects.Bound("permanents exiled this way"), Combine.Single)),
            targets = listOf(slot("permanent", or(artifact, enchantment)), slot("creature", creatureYouControl)),
        ),
    )
}
