package arcanum.parser.sets.m13

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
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
import kotlin.test.Test

/** Magic 2013 chunk 03, second part: searches of libraries and hands, creatures put into libraries, and a life total that damage can't bring below 7. */
class M13Chunk03bLibrariesAndLifeTest {
    private val yourLife = Value.LifeOf(Players.You)
    private val found = Objects.Bound("found")

    // CR 603.4: "if" right after the trigger; CR 119.5: the life total becomes 7; CR 614.1a, 120.3a: damage only
    @Test
    fun wardscaleWurm() = card(
        name = "Wardscale Wurm",
        cost = "{4}{G}{G}{G}",
        type = "Creature — Wurm",
        pt = "7/7",
        text = """
            Trample
            When this creature enters, if your life total is less than 7, your life total becomes 7.
            As long as you have 7 or more life, damage that would reduce your life total to less than 7 reduces it to 7 instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, doing(Effect.SetLife(Players.You, n(7))), interveningIf = Condition.Compare(yourLife, Comparison.Less, n(7))),
        static(Mechanic.Replacement(EventPattern.LifeTotalReduced(PlayerFilter.You, toAtMost = 6, byDamage = true), modify = listOf(Modification.ReduceLifeTo(7))),
            condition = Condition.Compare(yourLife, Comparison.AtLeast, n(7))),
    )

    // CR 400.3: each to its owner's library; "those players" are both owners
    @Test
    fun hollowtideLurker() = card(
        name = "Hollowtide Lurker",
        cost = "{1}{U}",
        type = "Creature — Elemental",
        pt = "2/1",
        text = "{2}{U}, {T}: Put this creature and target creature on top of their owners' libraries, then those players shuffle their libraries.",
    ) parsesTo abilities(
        Objects.Union(listOf(Objects.Self, target("creature"))).let { both ->
            activated(cost(mana("{2}{U}"), tap), move(both, Zone.Library), doing(Effect.Shuffle(Players.OwnerOf(both))), targets = listOf(slot("creature", creature)))
        },
    )

    // CR 608.2c: "that card" is the card chosen, not this creature; CR 201.2a, 701.23b ("all": those in the graveyard must be found)
    @Test
    fun mournveilSpecter() {
        val hit = PlayerFilter.Is(Players.EventPlayer)
        val zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library)
        card(
            name = "Mournveil Specter",
            cost = "{2}{B}{B}",
            type = "Creature — Specter",
            pt = "2/2",
            text = """
                Flying
                Whenever this creature deals combat damage to a player, that player reveals their hand. You choose a nonland card from it. Search that player's graveyard, hand, and library for all cards with the same name as that card and exile them. Then that player shuffles.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            triggered(combatDamageToAPlayer,
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(hit))), bind = "revealed")),
                Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Search(Players.EventPlayer, ObjectFilter.SameNameAs(Objects.Bound("chosen")),
                    max = count(and(ObjectFilter.OwnedBy(hit), or(*zones.map { inZone(it) }.toTypedArray()))), zones = zones, bind = "found", searcher = Players.You)),
                move(found, Zone.Exile),
                doing(Effect.Shuffle(Players.EventPlayer))),
        )
    }

    // CR 107.3a: X as cast; CR 701.23d: "up to", so none need be found; CR 701.23e: nothing is revealed
    @Test
    fun umbralDisclosure() = card(
        name = "Umbral Disclosure",
        cost = "{X}{3}{B}{B}",
        type = "Sorcery",
        text = "Search your library for up to X cards, put those cards into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, cardFilter, max = Value.Announced("X"), zones = listOf(Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(found, Zone.Hand),
            shuffle,
            announced = listOf("X")),
    )

    // CR 701.23a, 701.23h: one card for each of the three, any land with that type (CR 205.3i), one shuffle
    @Test
    fun prismOfThreeShores() = card(
        name = "Prism of Three Shores",
        cost = "{3}",
        type = "Artifact",
        text = "{3}, {T}, Sacrifice this artifact: Search your library for an Island card, a Swamp card, and a Mountain card. Reveal those cards, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap, sacrificeSelf),
            search(sub("Island"), reveal = true),
            search(sub("Swamp"), reveal = true, bind = "found2"),
            search(sub("Mountain"), reveal = true, bind = "found3"),
            move(Objects.Union(listOf(found, Objects.Bound("found2"), Objects.Bound("found3"))), Zone.Hand),
            shuffle),
    )

    // CR 701.24b: the found card isn't shuffled; any one of the four abilities is enough
    @Test
    fun fernhollowTracker() = card(
        name = "Fernhollow Tracker",
        cost = "{1}{G}{G}",
        type = "Creature — Human Scout",
        pt = "2/1",
        text = "When this creature enters, search your library for a creature card with deathtouch, hexproof, reach, or trample and reveal it. Shuffle and put that card on top.",
    ) parsesTo abilities(
        triggered(entersSelf,
            search(and(creature, or(kw(Keyword.Deathtouch.kind), kw(Keyword.Hexproof.kind), kw(Keyword.Reach.kind), kw(Keyword.Trample.kind))), reveal = true),
            doing(Effect.Shuffle(Players.You, except = found)),
            move(found, Zone.Library, position = 0)),
    )
}
