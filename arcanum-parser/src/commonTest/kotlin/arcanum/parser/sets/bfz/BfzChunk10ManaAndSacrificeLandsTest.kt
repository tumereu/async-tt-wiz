package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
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

/*
 * BFZ chunk 10: mana that only some spells may be cast with, and permanents that tap for colorless mana and are sacrificed for something else.
 */
class BfzChunk10ManaAndSacrificeLandsTest {
    private val addOneColorless = activated(cost(tap), addMana("{C}"))

    /** "Add one mana of any color. Spend this mana only to cast [spells]": no colours listed is any of the five (CR 106.1b). */
    private fun addAnyColorOnlyFor(spells: ObjectFilter): Ability = activated(cost(tap),
        Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)), restriction = and(spellFilter, spells)), Players.You)))

    // CR 106.6, 205.3m (an Ally spell is any spell with the subtype), 115.1c, 400.3. The audit's doubt about the colour is a false alarm: Choose
    // without colours is any colour
    @Test
    fun kinhavenCamp() = card(
        name = "Kinhaven Camp",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add one mana of any color. Spend this mana only to cast an Ally spell.
            {1}, {T}, Sacrifice this land: Return target Ally you control to its owner's hand.
        """,
    ) parsesTo abilities(
        addOneColorless,
        addAnyColorOnlyFor(sub("Ally")),
        activated(cost(mana("{1}"), tap, sacrificeSelf), move(target("Ally"), Zone.Hand), targets = listOf(slot("Ally", and(sub("Ally"), you)))),
    )

    // CR 106.6, 702.10. The same false alarm of the audit about the colour
    @Test
    fun wildcallerAdept() = card(
        name = "Wildcaller Adept",
        cost = "{1}{G}",
        type = "Creature — Elf Shaman Ally",
        pt = "1/1",
        text = """
            Haste
            {T}: Add one mana of any color. Spend this mana only to cast a creature spell.
        """,
    ) parsesTo abilities(Keyword.Haste, addAnyColorOnlyFor(creature))

    // CR 602.1a: mana, tapping and sacrificing are all the cost
    @Test
    fun witheredFalls() = card(
        name = "Withered Falls",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {5}{U}, {T}, Sacrifice this land: Draw two cards.
        """,
    ) parsesTo abilities(addOneColorless, activated(cost(mana("{5}{U}"), tap, sacrificeSelf), draw(2)))

    // CR 115.1c, 701.21a: the targeted opponent chooses among their own creatures
    @Test
    fun witheredMire() = card(
        name = "Withered Mire",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}{B}, {T}, Sacrifice this land: Target opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        addOneColorless,
        activated(cost(mana("{4}{B}"), tap, sacrificeSelf),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("opponent")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent)),
    )

    // CR 115.4, 120.7: "it" is the land
    @Test
    fun witheredChasm() = card(
        name = "Withered Chasm",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}{R}, {T}, Sacrifice this land: It deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        addOneColorless,
        activated(cost(mana("{4}{R}"), tap, sacrificeSelf), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 119.3, 608.2h
    @Test
    fun witheredPrairie() = card(
        name = "Withered Prairie",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}{W}, {T}, Sacrifice this land: You gain 2 life for each creature you control.
        """,
    ) parsesTo abilities(
        addOneColorless,
        activated(cost(mana("{3}{W}"), tap, sacrificeSelf), Step.Do(Effect.GainLife(Players.You, Value.Times(count(creatureYouControl), 2)))),
    )

    // CR 701.23a, 701.24a
    @Test
    fun witheredGrove() = card(
        name = "Withered Grove",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}{G}, {T}, Sacrifice this land: Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        addOneColorless,
        activated(cost(mana("{3}{G}"), tap, sacrificeSelf),
            search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 107.4c, 602.1a
    @Test
    fun lithicRepository() = card(
        name = "Lithic Repository",
        cost = "{4}",
        type = "Artifact",
        text = """
            {T}: Add {C}{C}.
            {2}, {T}, Sacrifice this artifact: Draw two cards.
        """,
    ) parsesTo abilities(
        activated(cost(tap), addMana("{C}{C}")),
        activated(cost(mana("{2}"), tap, sacrificeSelf), draw(2)),
    )

    // CR 601.2i, 105.2c, 202.3, 118.12 (the sacrifice is paid as the trigger resolves), 701.23a
    @Test
    fun refugeOfTheHollowDragon() = card(
        name = "Refuge of the Hollow Dragon",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            Whenever you cast a colorless spell with mana value 7 or greater, you may sacrifice this land. If you do, search your library for a colorless creature card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        addOneColorless,
        triggered(youCast(and(colorless, spellFilter, manaValue(Comparison.AtLeast, 7))),
            Step.Pay(cost = cost(sacrificeSelf), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                search(and(colorless, creature), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle)),
    )

    // CR 106.6, 602.5: the restriction on spending and the one on activating belong to the second ability only
    @Test
    fun altarOfTheLostTitans() = card(
        name = "Altar of the Lost Titans",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add {C}{C}. Spend this mana only to cast colorless spells. Activate only if you control seven or more lands.
        """,
    ) parsesTo abilities(
        addOneColorless,
        activated(cost(tap),
            Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}{C}")!!), restriction = and(spellFilter, colorless)), Players.You)),
            rules = anyTime.copy(condition = Condition.Exists(and(land, you), atLeast = 7))),
    )

    // CR 111.4, 113.3
    @Test
    fun hatcheryPool() = card(
        name = "Hatchery Pool",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {6}, {T}, Sacrifice this land: Create three 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(addOneColorless, activated(cost(mana("{6}"), tap, sacrificeSelf), create(eldraziScion, n(3))))
}
