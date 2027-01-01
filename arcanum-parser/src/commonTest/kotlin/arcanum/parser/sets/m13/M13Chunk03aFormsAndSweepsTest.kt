package arcanum.parser.sets.m13

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CounterKind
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
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 03, first part: a form chosen as a creature enters, sweeps of permanents, hands and life, and what a creature becomes for good. */
class M13Chunk03aFormsAndSweepsTest {
    /** "As this creature enters, it becomes your choice of …": each option's words with what it enters as. */
    private fun entersAsOneOf(vararg forms: Pair<String, List<Mechanic>>) = static(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(
            listOf<Step>(Step.Choose(Choice.Option(forms.map { it.first }), bind = "form", chooser = Players.You)) +
                forms.map { (words, form) -> ifThen(Condition.Chose("form", words), Step.Modify(Modification.EntersAs(form))) }))))

    private fun size(power: Int, toughness: Int): Mechanic = Mechanic.SetPowerToughness(n(power), n(toughness))
    private val wall = listOf(SubtypeRef.Literal(Subtype("Wall")))

    // CR 208.2b, 614.12, 205.1b: the types each form names are added, the Wall's subtype too; the ending is no part of the last option
    @Test
    fun mutableLoam() = card(
        name = "Mutable Loam",
        cost = "{4}",
        type = "Artifact Creature — Shapeshifter",
        pt = "*/*",
        text = "As this creature enters, it becomes your choice of a 3/3 artifact creature, a 2/2 artifact creature with flying, or a 1/6 Wall artifact creature " +
            "with defender in addition to its other types. (A creature with defender can't attack.)",
    ) parsesTo abilities(
        entersAsOneOf(
            "a 3/3 artifact creature" to listOf(size(3, 3), Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature))),
            "a 2/2 artifact creature with flying" to
                listOf(size(2, 2), Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), has(Keyword.Flying)),
            "a 1/6 Wall artifact creature with defender" to
                listOf(size(1, 6), Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = wall), has(Keyword.Defender)),
        ),
    )

    // CR 205.1b: only the third form names a type; the first names no ability
    @Test
    fun mutableEther() = card(
        name = "Mutable Ether",
        cost = "{3}{U}",
        type = "Creature — Elemental Shapeshifter",
        pt = "*/*",
        text = "As this creature enters, it becomes your choice of a 3/3 creature, a 2/2 creature with flying, or a 1/6 Wall creature with defender in addition to its other types.",
    ) parsesTo abilities(
        entersAsOneOf(
            "a 3/3 creature" to listOf(size(3, 3)),
            "a 2/2 creature with flying" to listOf(size(2, 2), has(Keyword.Flying)),
            "a 1/6 Wall creature with defender" to
                listOf(size(1, 6), Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = wall), has(Keyword.Defender)),
        ),
    )

    // CR 608.2c: three instructions in order; CR 119.5: each player's life total
    @Test
    fun skyfallPyre() = card(
        name = "Skyfall Pyre",
        cost = "{6}{R}{R}{R}",
        type = "Sorcery",
        text = "Exile all permanents. Exile all cards from all hands and graveyards. Each player's life total becomes 1.",
    ) parsesTo abilities(
        spell(
            move(Objects.Each(permanentFilter), Zone.Exile),
            move(Objects.Each(or(inZone(Zone.Hand), inZone(Zone.Graveyard))), Zone.Exile),
            doing(Effect.SetLife(Players.Each(PlayerFilter.Any), n(1))),
        ),
    )

    // CR 611.2a: no duration, and nothing about the counter; CR 205.1b, 105.2c; CR 602.5, 605.1a: mana abilities too
    @Test
    fun cragwarrenGorgon() = card(
        name = "Cragwarren Gorgon",
        cost = "{5}{B}",
        type = "Creature — Gorgon",
        pt = "3/6",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            {2}{B}, {T}: Put a petrification counter on target creature. It gains defender and becomes a colorless artifact in addition to its other types. Its activated abilities can't be activated. (A creature with defender can't attack.)
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        activated(cost(mana("{2}{B}"), tap),
            counters(target("creature"), kind = CounterKind.Named("petrification")),
            forGood(has(Keyword.Defender), Mechanic.SetColors(emptyList()), Mechanic.SetTypes(add = listOf(CardType.Artifact))),
            forGood(Mechanic.CantBeActivated(manaAbilities = true)),
            targets = listOf(slot("creature", creature))),
    )

    private fun forGood(vararg mechanics: Mechanic): Step =
        doing(Effect.ApplyMechanics(mechanics.toList(), Affected.Objects(target("creature")), Duration.Indefinitely))

    // CR 611.2a, 602.5: a duration that begins the sentence is both halves' ("Its activated abilities can't be activated." of its own, above, has none)
    @Test
    fun dullingEdict() = card(
        name = "Dulling Edict",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Until your next turn, target creature gets -2/-0 and its activated abilities can't be activated.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(pt(-2, 0), Mechanic.CantBeActivated(manaAbilities = true)), Affected.Objects(target("creature")),
            Duration.UntilYourNextTurn)), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2c, 608.2h, 613.4c: every creature, for the Swamps of the spell's controller only
    @Test
    fun witherTheField() {
        val each = Value.Times(count(and(sub("Swamp"), you)), -1)
        card(
            name = "Wither the Field",
            cost = "{2}{B}{B}",
            type = "Sorcery",
            text = "All creatures get -1/-1 until end of turn for each Swamp you control.",
        ) parsesTo abilities(spell(untilEndOfTurn(Objects.Each(creature), Mechanic.ModifyPowerToughness(each, each))))
    }

    // CR 702.16g: "protection from black and from red" is two abilities
    @Test
    fun seraphsReliquary() = card(
        name = "Seraph's Reliquary",
        cost = "{7}",
        type = "Legendary Artifact",
        text = "Creatures you control have flying, first strike, vigilance, trample, haste, and protection from black and from red.",
    ) parsesTo abilities(
        static(has(Keyword.Flying, Keyword.FirstStrike, Keyword.Vigilance, Keyword.Trample, Keyword.Haste, Keyword.Protection(ObjectFilter.OfColor(Color.Black)),
            Keyword.Protection(ObjectFilter.OfColor(Color.Red))), affects = Objects.Each(creatureYouControl)),
    )

    // CR 603.4, 104.2b: the cards of the library, not of the graveyard
    @Test
    fun contestOfScholars() = card(
        name = "Contest of Scholars",
        cost = "{3}{U}{U}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, if you have 200 or more cards in your library, you win the game.",
    ) parsesTo abilities(
        triggered(yourUpkeep, doing(Effect.WinGame(Players.You)), interveningIf = Condition.Exists(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 200)),
    )

    // CR 613.1f, 613.4c, 702.14c: read before this chunk's rules
    @Test
    fun regentOfTheCoralCrown() = card(
        name = "Regent of the Coral Crown",
        cost = "{U}{U}",
        type = "Creature — Merfolk",
        pt = "2/2",
        text = "Other Merfolk creatures you control get +1/+1 and have islandwalk. (They can't be blocked as long as defending player controls an Island.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Landwalk(sub("Island"), "Islandwalk")), affects = Objects.Each(and(another, sub("Merfolk"), creature, you))),
    )
}
