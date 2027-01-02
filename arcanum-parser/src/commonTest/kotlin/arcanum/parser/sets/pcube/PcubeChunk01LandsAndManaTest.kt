package arcanum.parser.sets.pcube

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** PCUBE chunk 01: lands and mana. Invented names, the real cards' oracle text. */
class PcubeChunk01LandsAndManaTest {
    /** "This land becomes a P/T [color] [subtype] creature with [keyword] until end of turn. It's still a land." (CR 205.1b, 105.3, 613.4b) */
    private fun becomesCreature(power: Int, toughness: Int, color: Color, subtype: String, keyword: Keyword): Step = untilEndOfTurn(Objects.Self,
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype(subtype)))),
        Mechanic.SetColors(listOf(ColorRef.Literal(color))),
        Mechanic.SetPowerToughness(n(power), n(toughness)),
        Mechanic.GainAbilities(listOf(keyword)))

    /** "When this land enters, return a land you control to its owner's hand." (no target: chosen as it resolves, this land among them, CR 608.2d) */
    private val returnALand: Ability = triggered(entersSelf,
        Step.Choose(Choice.Objects(and(land, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
        move(Objects.Bound("chosen"), Zone.Hand))

    // CR 603.2e, 701.26a: whatever taps it; the damage is this land's, to its controller
    @Test
    fun cityOfVerdigris() = card(
        name = "City of Verdigris",
        cost = null,
        type = "Land",
        text = """
            Whenever this land becomes tapped, it deals 1 damage to you.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))), damage(1, Recipients(players = Players.You))),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 614.1c, 205.1b: it keeps its land type
    @Test
    fun gossamerMoot() = card(
        name = "Gossamer Moot",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}.
            {1}{U}: This land becomes a 2/1 blue Faerie creature with flying until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{U}"),
        activated(manaCost("{1}{U}"), becomesCreature(2, 1, Color.Blue, "Faerie", Keyword.Flying)),
    )

    // CR 614.1c, 205.1b, 702.19b
    @Test
    fun thornbackHamlet() = card(
        name = "Thornback Hamlet",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            {1}{G}: This land becomes a 3/3 green Ape creature with trample until end of turn. It's still a land. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{G}"),
        activated(manaCost("{1}{G}"), becomesCreature(3, 3, Color.Green, "Ape", Keyword.Trample)),
    )

    // CR 614.1c, 608.2d: one mana of each of the two colors, and no "may" in the return
    @Test
    fun mirefenOrchard() = card(
        name = "Mirefen Orchard",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, return a land you control to its owner's hand.
            {T}: Add {B}{G}.
        """,
    ) parsesTo abilities(entersTapped, returnALand, addOne("{B}{G}"))

    // CR 614.1c, 608.2d
    @Test
    fun tidefenNursery() = card(
        name = "Tidefen Nursery",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, return a land you control to its owner's hand.
            {T}: Add {G}{U}.
        """,
    ) parsesTo abilities(entersTapped, returnALand, addOne("{G}{U}"))

    // CR 602.2b, 701.24a: exiling this land is part of the cost; the creature's owner shuffles, whoever controls it
    @Test
    fun hollowmarchGraves() = card(
        name = "Hollowmarch Graves",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {5}, {T}, Exile this land: Target creature's owner shuffles it into their library.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{5}"), tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(target("creature"), Zone.Library),
            doing(Effect.Shuffle(Players.OwnerOf(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 605.1b, 106.12a: a triggered mana ability; the tapped land's controller adds the mana and chooses its color
    @Test
    fun bountifulAcre() = card(
        name = "Bountiful Acre",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // CR 602.1a, 602.5b, 605.1a: the counter is the whole cost, no {T}
    @Test
    fun rootboundBulwark() = card(
        name = "Rootbound Bulwark",
        cost = "{1}{G}",
        type = "Creature — Plant Wall",
        pt = "0/5",
        text = """
            Defender
            Put a -0/-1 counter on this creature: Add {G}. Activate only once each turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(CostPart.PutCounters(CounterKind.PowerToughness(0, -1), n(1), CostObjects.Self)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!)), Players.You)),
            rules = anyTime.copy(perTurn = 1)),
    )

    // CR 701.23a, 701.24a, 602.1a: the sacrifice is the whole cost
    @Test
    fun serpentkinPathfinder() = card(
        name = "Serpentkin Pathfinder",
        cost = "{1}{G}",
        type = "Creature — Snake Shaman",
        pt = "1/1",
        text = "Sacrifice this creature: Search your library for a basic land card, put that card onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )
}
