package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CounterKind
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
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 09: lands that enter tapped, always or without two basic lands, some with an enters trigger or becoming a creature, and permanents
 * that enter with X counters.
 */
class BfzChunk09LandsAndReplacementTest {
    private val thisEntering = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    private val creatureSlot = slot("creature", creature)

    /** "This land enters tapped unless you control two or more basic lands." */
    private val entersTappedUnlessTwoBasics = static(Mechanic.Replacement(thisEntering, modify = listOf(Modification.EntersTapped)),
        condition = Condition.Not(Condition.Exists(and(basicLand(), you), atLeast = 2)))

    private fun entersWithX(kind: CounterKind): Ability =
        static(Mechanic.Replacement(thisEntering, modify = listOf(Modification.EntersWithCounters(kind, Value.CastX(of = Objects.Self)))))

    // CR 305.6: the mana ability in the reminder text is the basic land types' own, so the card's text gives none
    private fun checkTypedLand(name: String, types: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land — $types",
        text = """
            ({T}: Add {$a} or {$b}.)
            This land enters tapped unless you control two or more basic lands.
        """,
    ) parsesTo abilities(entersTappedUnlessTwoBasics)

    // CR 614.1c, 614.12, 205.4c, 305.6
    @Test fun leafcrownLookout() = checkTypedLand("Leafcrown Lookout", "Forest Plains", "G", "W")
    @Test fun emberfernHollow() = checkTypedLand("Emberfern Hollow", "Mountain Forest", "R", "G")
    @Test fun reedgrassShallows() = checkTypedLand("Reedgrass Shallows", "Plains Island", "W", "U")
    @Test fun scorchmudFen() = checkTypedLand("Scorchmud Fen", "Swamp Mountain", "B", "R")
    @Test fun drownlightVale() = checkTypedLand("Drownlight Vale", "Island Swamp", "U", "B")

    // CR 107.3m, 614.1c
    @Test
    fun boundlessSpawnling() = card(
        name = "Boundless Spawnling",
        cost = "{X}",
        type = "Creature — Eldrazi",
        pt = "0/0",
        text = "This creature enters with X +1/+1 counters on it.",
    ) parsesTo abilities(entersWithX(p1p1))

    // CR 614.1c, 603.6a, 115.1d, 702.7
    @Test
    fun jagfireOverlook() = card(
        name = "Jagfire Overlook",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, target creature gets +1/+1 and gains first strike until end of turn.
            {T}: Add {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, pump(target("creature"), 1, 1, has(Keyword.FirstStrike)), targets = listOf(creatureSlot)),
        addOne("{R}"),
    )

    // CR 614.1c, 603.6a, 115.1d, 702.20
    @Test
    fun palestoneSpan() = card(
        name = "Palestone Span",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, target creature gets +1/+1 and gains vigilance until end of turn.
            {T}: Add {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, pump(target("creature"), 1, 1, has(Keyword.Vigilance)), targets = listOf(creatureSlot)),
        addOne("{W}"),
    )

    /** "Until end of turn, this land becomes a [p]/[t] [a] and [b] Elemental creature with [keyword]. It's still a land." */
    private fun becomesElemental(p: Int, t: Int, a: Color, b: Color, keyword: Keyword): Step = untilEndOfTurn(Objects.Self,
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
        Mechanic.SetColors(listOf(ColorRef.Literal(a), ColorRef.Literal(b))),
        Mechanic.SetPowerToughness(n(p), n(t)),
        Mechanic.GainAbilities(listOf(keyword)))

    // CR 205.1b (still a land), 613.1d–f, 613.4b, 702.11
    @Test
    fun slumbermistCataract() = card(
        name = "Slumbermist Cataract",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G} or {U}.
            {2}{G}{U}: Until end of turn, this land becomes a 3/3 green and blue Elemental creature with hexproof. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("G", "U"),
        activated(cost(mana("{2}{G}{U}")), becomesElemental(3, 3, Color.Green, Color.Blue, Keyword.Hexproof)),
    )

    // CR 205.1b, 613.1d–f, 613.4b, 702.15
    @Test
    fun creepsoulFissure() = card(
        name = "Creepsoul Fissure",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W} or {B}.
            {1}{W}{B}: Until end of turn, this land becomes a 2/3 white and black Elemental creature with lifelink. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("W", "B"),
        activated(cost(mana("{1}{W}{B}")), becomesElemental(2, 3, Color.White, Color.Black, Keyword.Lifelink)),
    )

    // CR 603.6a, 603.5 ("you may" is decided on resolution)
    @Test
    fun gravesiltBog() = card(
        name = "Gravesilt Bog",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you may put target creature card from your graveyard on top of your library.
            {T}: Add {B}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, Step.May(listOf(doing(Effect.Move(target("card"), Destination(Zone.Library, libraryPosition = 0)))), Players.You),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
        addOne("{B}"),
    )

    // CR 502.3, 611.2a: it isn't tapped by this
    @Test
    fun mistveilTerraces() = card(
        name = "Mistveil Terraces",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, target creature an opponent controls doesn't untap during its controller's next untap step.
            {T}: Add {U}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, doesntUntapNext(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
        addOne("{U}"),
    )

    // CR 107.3m, 614.1c, 115.1d, 601.2c (up to one target for each counter), 610.3
    @Test
    fun containmentMeadow() = card(
        name = "Containment Meadow",
        cost = "{X}{X}{W}{W}",
        type = "Enchantment",
        text = """
            This enchantment enters with X isolation counters on it.
            When this enchantment enters, for each isolation counter on it, exile up to one target nonland permanent an opponent controls until this enchantment leaves the battlefield.
        """,
    ) parsesTo abilities(
        entersWithX(CounterKind.Named("isolation")),
        triggered(entersSelf, doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(and(nonland, permanentFilter, opponents)), min = n(0),
                max = Value.Of(NumericProperty.Counters(CounterKind.Named("isolation")), Objects.EventObject(EventRole.After), Combine.Single)))),
    )
}
