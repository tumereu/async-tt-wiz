package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 09: lands that enter tapped unless you control three or more other lands of their type, enters-with-a-counter replacements for
 * other creatures, an enters-as-a-copy enchantment and a damage-plus-2 replacement. */
class EldChunk09ReplacementTest {
    private val enters = ObjectFilter.Is(Objects.Self)
    private fun entersTappedUnlessThreeOther(type: String): Ability = static(
        Mechanic.Replacement(EventPattern.ZoneChange(enters, to = Zone.Battlefield), modify = listOf(Modification.EntersTapped)),
        condition = Condition.Not(Condition.Exists(and(another, sub(type), you), atLeast = 3)))
    private fun whenEntersUntapped(vararg steps: Step, targets: List<TargetSlot> = emptyList()): Ability =
        Ability.Triggered(on(EventPattern.ZoneChange(and(enters, not(tapped)), to = Zone.Battlefield)), Instructions(targets = targets, steps = steps.toList()))
    private fun entersWithExtra(who: ObjectFilter): Ability = static(Mechanic.Replacement(EventPattern.ZoneChange(who, to = Zone.Battlefield),
        modify = listOf(Modification.EntersWithCounters(p1p1, n(1)))))

    // CR 614.1c, 205.3i, 603.6a, 111.1
    @Test
    fun hollowOfTheForgeLand() = card(
        name = "Forge Hollow",
        cost = null,
        type = "Land — Mountain",
        text = """
            ({T}: Add {R}.)
            This land enters tapped unless you control three or more other Mountains.
            When this land enters untapped, create a 1/1 red Dwarf creature token.
        """,
    ) parsesTo abilities(
        entersTappedUnlessThreeOther("Mountain"),
        whenEntersUntapped(create(creatureToken("Dwarf", listOf(Color.Red), 1, 1))),
    )

    // CR 614.1c, 205.3i, 603.6a, 122.1
    @Test
    fun meadowGrange() = card(
        name = "Dawnfield Meadow",
        cost = null,
        type = "Land — Plains",
        text = """
            ({T}: Add {W}.)
            This land enters tapped unless you control three or more other Plains.
            When this land enters untapped, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        entersTappedUnlessThreeOther("Plains"),
        whenEntersUntapped(counters(target("creature")), targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 614.1c, 205.3i, 603.6a, 401.4 (on top of the library)
    @Test
    fun tidalSanctum() = card(
        name = "Tidal Sanctum",
        cost = null,
        type = "Land — Island",
        text = """
            ({T}: Add {U}.)
            This land enters tapped unless you control three or more other Islands.
            When this land enters untapped, you may put target instant or sorcery card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        entersTappedUnlessThreeOther("Island"),
        whenEntersUntapped(Step.May(listOf(doing(Effect.Move(target("card"), Destination(Zone.Library, libraryPosition = 0)))), Players.You),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)))))
    )

    // CR 614.1c, 205.3i, 603.6a, 401.4
    @Test
    fun cottageOfBones() = card(
        name = "Bone Cottage",
        cost = null,
        type = "Land — Swamp",
        text = """
            ({T}: Add {B}.)
            This land enters tapped unless you control three or more other Swamps.
            When this land enters untapped, you may put target creature card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        entersTappedUnlessThreeOther("Swamp"),
        whenEntersUntapped(Step.May(listOf(doing(Effect.Move(target("card"), Destination(Zone.Library, libraryPosition = 0)))), Players.You),
            targets = listOf(slot("card", inYourGraveyard(creature))))
    )

    // CR 614.1c, 614.12, 122.6, 205.3m
    @Test
    fun generousGoblin() = card(
        name = "Gruntgully the Giving",
        cost = "{1}{R}{G}",
        type = "Legendary Creature — Goblin Shaman",
        pt = "3/3",
        text = "Each other non-Human creature you control enters with an additional +1/+1 counter on it.",
    ) parsesTo abilities(
        entersWithExtra(and(another, not(sub("Human")), creature, you)),
    )

    // CR 614.1c, 614.12, 716.2a (an Adventure card has an Adventure whether or not it went on the adventure)
    @Test
    fun adventureLantern() = card(
        name = "Questing Lantern",
        cost = "{2}{W}",
        type = "Creature — Faerie",
        pt = "2/2",
        text = """
            Flying
            Each creature you control that has an Adventure enters with an additional +1/+1 counter on it. (It doesn't need to have gone on the adventure first.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        entersWithExtra(and(creature, you, ObjectFilter.HasAdventure)),
    )

    // CR 614.12 (enters as a copy), 707.2, 707.9
    @Test
    fun mirrorWeave() = card(
        name = "Mirror Weave",
        cost = "{1}{U}{U}",
        type = "Enchantment",
        text = "You may have this enchantment enter as a copy of any artifact or enchantment on the battlefield.",
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(enters, to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(of = or(artifact, enchantment), optional = true)))), affects = Affected.Objects(Objects.Self)),
    )

    // CR 614.1a, 120.3, 202.2 (red source), 109.4
    @Test
    fun redDwarfKing() = card(
        name = "Brazier Lord of Embers",
        cost = "{1}{R}{R}{R}",
        type = "Legendary Creature — Dwarf Noble",
        pt = "2/4",
        text = "If a red source you control would deal damage to an opponent or a permanent an opponent controls, it deals that much damage plus 2 instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(
            EventPattern.Damage(and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), you),
                RecipientFilter(objects = and(permanentFilter, opponents), players = PlayerFilter.Opponent)),
            modify = listOf(Modification.AddAmount(n(2))))),
    )
}
