package arcanum.parser.sets.m14

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 03, the rest of the cards that didn't read (the five Staves are M15's, `M15Chunk04bUnreadCardsTest`). */
class M14Chunk03bUnreadTest {
    // CR 205.1b, 613.1d, 613.1f: Illusion on top of the types they have, and the quoted ability, for every creature opponents control at the time;
    // CR 603.2e: becoming the target of any spell or ability, whoever controls it
    @Test
    fun dismissIntoDream() = card(
        name = "Lure of the Waking Dream",
        cost = "{6}{U}",
        type = "Enchantment",
        text = """
            Each creature your opponents control is an Illusion in addition to its other types and has "When this creature becomes the target of a spell or ability, sacrifice it."
        """,
    ) parsesTo abilities(
        static(
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Illusion")))),
            has(triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Any)), sacrificeIt)),
            affects = Objects.Each(creatureOpponentControls),
        ),
    )

    // CR 205.1b ("still a land"), 205.3m, 613.4b: a creature of every creature type with base power and toughness 2/2, and no keyword
    @Test
    fun mutavault() = card(
        name = "Shifterwell Vault",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}: This land becomes a 2/2 creature with all creature types until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(manaCost("{1}"), doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.AllCreatureTypes,
            Mechanic.SetPowerToughness(n(2), n(2))), Affected.Objects(Objects.Self), Duration.EndOfTurn))),
    )

    // CR 400.3: this artifact to its owner's library, the graveyard's cards to yours; CR 701.24c-d: both libraries are shuffled, once each
    @Test
    fun elixirOfImmortality() = card(
        name = "Draught of Lasting Years",
        cost = "{1}",
        type = "Artifact",
        text = "{2}, {T}: You gain 5 life. Shuffle this artifact and your graveyard into their owner's library.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap),
            gainLife(5),
            move(Objects.Union(listOf(Objects.Self, Objects.Each(inYourGraveyard()))), Zone.Library),
            doing(Effect.Shuffle(Players.Each(PlayerFilter.Or(listOf(PlayerFilter.You, PlayerFilter.Is(Players.OwnerOf(Objects.Self)))))))),
    )

    // CR 611.2f: all three about the next creature spell you cast; CR 400.7a, 614.1c: the counter is on the creature it becomes, as it enters
    @Test
    fun savageSummoning() = card(
        name = "Wild Beckoning",
        cost = "{G}",
        type = "Instant",
        text = """
            This spell can't be countered.
            The next creature spell you cast this turn can be cast as though it had flash. That spell can't be countered. That creature enters with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.InstantSpeed, Mechanic.CantBeCountered,
            Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
            Affected.NextSpells(and(creature, spellFilter, you), 1), Duration.EndOfTurn))),
    )

    // CR 603.4: an intervening "if", fewer than six = not six or more
    @Test
    fun shadowbornDemon() = card(
        name = "Gravebound Fiend",
        cost = "{3}{B}{B}",
        type = "Creature — Demon",
        pt = "5/6",
        text = """
            Flying
            When this creature enters, destroy target non-Demon creature.
            At the beginning of your upkeep, if there are fewer than six creature cards in your graveyard, sacrifice a creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", and(not(sub("Demon")), creature)))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(creatureYouControl, min = n(1), max = n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            interveningIf = Condition.Not(Condition.Exists(inYourGraveyard(creature), atLeast = 6))),
    )

    // CR 113.6m: only from the graveyard; CR 120.1, 603.2: a red spell of yours or a red planeswalker of yours damages an opponent, combat or not
    @Test
    fun chandrasPhoenix() {
        val red = ObjectFilter.OfColor(ColorRef.Literal(Color.Red))
        val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
        card(
            name = "Emberheart Phoenix",
            cost = "{1}{R}{R}",
            type = "Creature — Phoenix",
            pt = "2/2",
            text = """
                Flying
                Haste (This creature can attack and {T} as soon as it comes under your control.)
                Whenever an opponent is dealt damage by a red instant or sorcery spell you control or by a red planeswalker you control, return this card from your graveyard to your hand.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            Keyword.Haste,
            triggered(on(EventPattern.Damage(and(or(and(or(and(red, instant, spellFilter), and(red, sorcery, spellFilter)), you), and(red, planeswalker)), you),
                RecipientFilter(players = PlayerFilter.Opponent))), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
        )
    }
}
