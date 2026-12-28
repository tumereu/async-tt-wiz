package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 07: the lands that enter tapped, and creatures, an artifact and an enchantment with replacement effects (CR 614.1). */
class KtkChunk07ReplacementsTest {
    /** "[This permanent] enters ..." (CR 614.1c, d) */
    private fun asItEnters(modification: Modification): Ability =
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(modification)))

    /** "{T}: Add {A}, {B}, or {C}." (one mana of one of [colors], CR 106.1) */
    private fun addOneOf(vararg colors: Color): Ability = activated(cost(tap), doing(Effect.AddMana(
        ManaProduction(ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })), Players.You)))

    // ---- Lands (CR 614.1d, 110.5b: enters tapped; 605.1a: a mana ability)

    @Test
    fun cinderfellGrotto() = card(
        name = "Cinderfell Grotto",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {B} or {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Black, Color.Red),
    )

    @Test
    fun petalStrewnSands() = card(
        name = "Petal-Strewn Sands",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {G} or {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Green, Color.White),
    )

    @Test
    fun bleakwaterInlet() = card(
        name = "Bleakwater Inlet",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {U} or {B}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Blue, Color.Black),
    )

    @Test
    fun fernshadeHollow() = card(
        name = "Fernshade Hollow",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {B} or {G}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Black, Color.Green),
    )

    @Test
    fun craghornHeights() = card(
        name = "Craghorn Heights",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {R} or {G}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Red, Color.Green),
    )

    @Test
    fun ashsweptBarrens() = card(
        name = "Ashswept Barrens",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {W} or {B}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.White, Color.Black),
    )

    @Test
    fun rushwaterBluffs() = card(
        name = "Rushwater Bluffs",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {U} or {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Blue, Color.Red),
    )

    @Test
    fun bramblerootFalls() = card(
        name = "Brambleroot Falls",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {G} or {U}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Green, Color.Blue),
    )

    @Test
    fun stillwaterCove() = card(
        name = "Stillwater Cove",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {W} or {U}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.White, Color.Blue),
    )

    @Test
    fun galecutCrag() = card(
        name = "Galecut Crag",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, you gain 1 life.
            {T}: Add {R} or {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, gainLife(1)),
        addOneOf(Color.Red, Color.White),
    )

    @Test
    fun borderlandCamp() = card(
        name = "Borderland Camp",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}, {U}, or {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOneOf(Color.Green, Color.Blue, Color.Red),
    )

    @Test
    fun cloudpeakAbbey() = card(
        name = "Cloudpeak Abbey",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}, {R}, or {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOneOf(Color.Blue, Color.Red, Color.White),
    )

    @Test
    fun wanderersOutpost() = card(
        name = "Wanderer's Outpost",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R}, {W}, or {B}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOneOf(Color.Red, Color.White, Color.Black),
    )

    @Test
    fun lotusCrownedPalace() = card(
        name = "Lotus-Crowned Palace",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B}, {G}, or {U}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOneOf(Color.Black, Color.Green, Color.Blue),
    )

    @Test
    fun dustplainCitadel() = card(
        name = "Dustplain Citadel",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W}, {B}, or {G}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOneOf(Color.White, Color.Black, Color.Green),
    )

    // ---- Counters

    // CR 107.3m: X is the value chosen for the spell it was; CR 602.2b, 118.3: the counter is part of the cost
    @Test
    fun subornersPouch() = card(
        name = "Suborner's Pouch",
        cost = "{X}",
        type = "Artifact",
        text = """
            This artifact enters with X gem counters on it.
            {1}, {T}, Remove a gem counter from this artifact: Target creature can't attack or block this turn.
        """,
    ) parsesTo abilities(
        asItEnters(Modification.EntersWithCounters(gem, Value.CastX(of = Objects.Self))),
        activated(cost(mana("{1}"), tap, CostPart.RemoveCounters(gem, n(1), from = CostObjects.Self)),
            untilEndOfTurn(target("creature"), Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )
    private val gem = CounterKind.Named("gem")

    // CR 614.1a: "that many plus one"
    @Test
    fun toughenedHide() = card(
        name = "Toughened Hide",
        cost = "{G}",
        type = "Enchantment",
        text = "If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CountersPut(creatureYouControl, p1p1), modify = listOf(Modification.AddAmount(n(1))))),
    )

    // CR 122.6 (enters with counters), 700.4 (dies)
    @Test
    fun carrionFlySwarm() = card(
        name = "Carrion Fly Swarm",
        cost = "{4}{B}",
        type = "Creature — Insect",
        pt = "0/0",
        text = """
            Flying
            This creature enters with two +1/+1 counters on it.
            Whenever another creature dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        asItEnters(Modification.EntersWithCounters(p1p1, n(2))),
        triggered(dies(and(another, creature)), counters(Objects.Self)),
    )

    // ---- Copies

    // CR 707.2, 614.1c: any player's permanent that isn't a land, whatever its other types; "you may"
    @Test
    fun cunningPretender() = card(
        name = "Cunning Pretender",
        cost = "{2}{U}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/0",
        text = "You may have this creature enter as a copy of any nonland permanent on the battlefield.",
    ) parsesTo abilities(
        asItEnters(Modification.EntersAsCopy(of = and(nonland, permanentFilter), optional = true)),
    )
}
