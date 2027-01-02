package arcanum.parser.sets.ala

import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 06: creatures with unearth (CR 702.84). */
class AlaChunk06UnearthTest {
    /** "Unearth [cost]" with its reminder text */
    private fun unearth(cost: String) = "Unearth $cost ($cost: Return this card from your graveyard to the battlefield. It gains haste. " +
        "Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)"

    // CR 702.84a, 603.5, 701.23b: one "may" over the search, the card put into the graveyard and the shuffle
    @Test
    fun boneloreCurator() = card(
        name = "Bonelore Curator", cost = "{4}{B}", type = "Creature — Zombie Wizard", pt = "3/3",
        text = """
            When this creature enters, you may search your library for a creature card, put that card into your graveyard, then shuffle.
            ${unearth("{3}{B}")}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(creature), move(Objects.Bound("found"), Zone.Graveyard), shuffle), player = Players.You)),
        Keyword.Unearth(manaCost("{3}{B}")),
    )

    // CR 702.84a
    @Test
    fun ashmireShambler() = card(
        name = "Ashmire Shambler", cost = "{1}{B}", type = "Creature — Zombie", pt = "2/1",
        text = unearth("{B}"),
    ) parsesTo abilities(Keyword.Unearth(manaCost("{B}")))

    // CR 702.7a, 702.84a
    @Test
    fun cinderfieldOgre() = card(
        name = "Cinderfield Ogre", cost = "{1}{U}{B}{R}", type = "Creature — Ogre Mutant", pt = "4/2",
        text = """
            First strike
            ${unearth("{U}{B}{R}")}
        """,
    ) parsesTo abilities(Keyword.FirstStrike, Keyword.Unearth(manaCost("{U}{B}{R}")))

    // CR 513.1, 603.2: the end step, whoever's turn it is
    @Test
    fun perditionsSquall() = card(
        name = "Perdition's Squall", cost = "{1}{R}{R}", type = "Creature — Elemental", pt = "4/4",
        text = """
            Flying, haste
            At the beginning of the end step, sacrifice this creature.
            ${unearth("{4}{R}")}
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
        Keyword.Unearth(manaCost("{4}{R}")),
    )

    // CR 702.9a, 702.84a
    @Test
    fun skyshriekHarrier() = card(
        name = "Skyshriek Harrier", cost = "{2}{U}", type = "Creature — Bird Soldier", pt = "2/2",
        text = """
            Flying
            ${unearth("{2}{U}")}
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Unearth(manaCost("{2}{U}")))

    // CR 400.3, 110.1: every other permanent that isn't a land, each to its owner's hand
    @Test
    fun drownreefLeviathan() = card(
        name = "Drownreef Leviathan", cost = "{6}{U}{U}", type = "Creature — Leviathan", pt = "5/5",
        text = """
            When this creature enters, return all other nonland permanents to their owners' hands.
            ${unearth("{6}{U}")}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(Objects.Each(and(another, nonland, permanentFilter)), Zone.Hand)),
        Keyword.Unearth(manaCost("{6}{U}")),
    )

    // CR 611.2c
    @Test
    fun goadwhipDevil() = card(
        name = "Goadwhip Devil", cost = "{4}{R}", type = "Creature — Devil", pt = "3/3",
        text = """
            When this creature enters, creatures you control get +1/+0 until end of turn.
            ${unearth("{2}{R}")}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
        Keyword.Unearth(manaCost("{2}{R}")),
    )

    // CR 510.2, 701.9b: "that player" is the one dealt the damage, who chooses the card
    @Test
    fun ruinwailSpecter() = card(
        name = "Ruinwail Specter", cost = "{U}{B}{R}", type = "Creature — Specter", pt = "3/2",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, that player discards a card.
            ${unearth("{1}{B}")}
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            discard(1, Players.EventPlayer)),
        Keyword.Unearth(manaCost("{1}{B}")),
    )

    // CR 602.1, 613.4c
    @Test
    fun gravepeltPanther() = card(
        name = "Gravepelt Panther", cost = "{5}{B}", type = "Creature — Zombie Cat", pt = "3/4",
        text = """
            {R}: This creature gets +1/-1 until end of turn.
            ${unearth("{2}{B}")}
        """,
    ) parsesTo abilities(
        activated(manaCost("{R}"), pump(Objects.Self, 1, -1)),
        Keyword.Unearth(manaCost("{2}{B}")),
    )

    // CR 115.4
    @Test
    fun embertongueStinger() = card(
        name = "Embertongue Stinger", cost = "{2}{R}", type = "Creature — Human Shaman", pt = "0/1",
        text = """
            {T}: This creature deals 1 damage to any target.
            ${unearth("{1}{R}")}
        """,
    ) parsesTo abilities(
        activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget)),
        Keyword.Unearth(manaCost("{1}{R}")),
    )
}
