package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Measure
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

/**
 * Dominaria chunk 08: replacement. Lands entering tapped, always or unless you control a land of either of two types (CR 614.1c,
 * 614.12), a mana replacement and a cost increase (CR 106.12, 601.2f), and a creature that enters tapped and doesn't untap
 * (CR 502.3) but untaps whenever you cast a historic spell (CR 700.6).
 */
class DomChunk08ReplacementTest {
    private val historic = or(artifact, legendary, sub("Saga"))

    /** "This land enters tapped unless you control a [a] or a [b]." (CR 614.1c) */
    private fun entersTappedUnless(a: String, b: String): Ability = Ability.Static(
        listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersTapped))),
        affects = Affected.Objects(Objects.Self),
        condition = Condition.Not(Condition.Exists(and(or(sub(a), sub(b)), you), atLeast = 1)),
    )

    private fun addOne(symbol: String): Ability = activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse(symbol)!!)))

    // CR 614.1c, 614.12: the land enters tapped unless a Mountain or a Plains is already there
    @Test
    fun cragsideRefuge() = card(
        name = "Cragside Refuge",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control a Mountain or a Plains.
            {T}: Add {R} or {W}.
        """,
    ) parsesTo abilities(entersTappedUnless("Mountain", "Plains"), addEither("R", "W"))

    // CR 106.12, 614.1a: a land tapped for two or more mana produces {C} instead; CR 601.2f: a cost increase counting the other spells
    // the spell's own caster cast this turn
    @Test
    fun quietingSphere() = card(
        name = "Quieting Sphere",
        cost = "{2}",
        type = "Artifact",
        text = """
            If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.
            Each spell a player casts costs {1} more to cast for each other spell that player has cast this turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Tap(land, forMana = true),
            modify = listOf(Modification.ProducesInstead(ManaCost.parse("{C}")!!)),
            condition = Condition.Compare(Value.EventAmount, Comparison.AtLeast, Value.Fixed(2)))),
        static(Mechanic.CostChange(spellFilter, CostChange.More(ManaCost.parse("{1}")!!,
            Value.EventsThisTurn(EventPattern.Cast(ObjectFilter.Not(ObjectFilter.Is(Objects.Tested)),
                PlayerFilter.Is(Players.ControllerOf(Objects.Tested))), Measure.Events)))),
    )

    // CR 614.1c, 614.12
    @Test
    fun thicketHaven() = card(
        name = "Thicket Haven",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control a Forest or an Island.
            {T}: Add {G} or {U}.
        """,
    ) parsesTo abilities(entersTappedUnless("Forest", "Island"), addEither("G", "U"))

    // CR 614.1c, 614.12
    @Test
    fun shroudedSanctum() = card(
        name = "Shrouded Sanctum",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control a Plains or a Swamp.
            {T}: Add {W} or {B}.
        """,
    ) parsesTo abilities(entersTappedUnless("Plains", "Swamp"), addEither("W", "B"))

    // CR 614.1c
    @Test
    fun windingEstuary() = card(
        name = "Winding Estuary",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W} or {U}.
        """,
    ) parsesTo abilities(entersTapped, addEither("W", "U"))

    // CR 614.1c; CR 602.2b, 701.21a (sacrificing it is part of the cost), 115.1 (a card in your graveyard as the target)
    @Test
    fun cenotaphOfRegret() = card(
        name = "Cenotaph of Regret",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B}.
            {2}{B}, {T}, Sacrifice this land: Return target creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{B}"),
        activated(cost(mana("{2}{B}"), tap, sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 614.1c, 602.2b
    @Test
    fun cenotaphOfInsight() = card(
        name = "Cenotaph of Insight",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}.
            {4}{U}, {T}, Sacrifice this land: Draw two cards.
        """,
    ) parsesTo abilities(entersTapped, addOne("{U}"), activated(cost(mana("{4}{U}"), tap, sacrificeSelf), draw(2)))

    // CR 614.1c, 602.2b, 111.1 (two tokens)
    @Test
    fun cenotaphOfValor() = card(
        name = "Cenotaph of Valor",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W}.
            {3}{W}, {T}, Sacrifice this land: Create two 1/1 white Soldier creature tokens.
        """,
    ) parsesTo abilities(entersTapped, addOne("{W}"), activated(cost(mana("{3}{W}"), tap, sacrificeSelf), create(soldier, n(2))))

    // CR 614.1c, 602.2b; CR 701.20a (the revealed card), 401.4 (the rest on the bottom in a random order)
    @Test
    fun cenotaphOfKinship() = card(
        name = "Cenotaph of Kinship",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            {2}{G}, {T}, Sacrifice this land: Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Then put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{G}"),
        activated(cost(mana("{2}{G}"), tap, sacrificeSelf),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 614.1c, 602.2b, 701.8a (destroy)
    @Test
    fun cenotaphOfStrife() = card(
        name = "Cenotaph of Strife",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R}.
            {4}{R}, {T}, Sacrifice this land: Destroy target land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{R}"),
        activated(cost(mana("{4}{R}"), tap, sacrificeSelf), destroy(target("land")), targets = listOf(slot("land", land))),
    )

    // CR 614.1c, 614.12
    @Test
    fun spraywindCascade() = card(
        name = "Spraywind Cascade",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control an Island or a Mountain.
            {T}: Add {U} or {R}.
        """,
    ) parsesTo abilities(entersTappedUnless("Island", "Mountain"), addEither("U", "R"))

    // CR 614.1c
    @Test
    fun emberGulch() = card(
        name = "Ember Gulch",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R} or {G}.
        """,
    ) parsesTo abilities(entersTapped, addEither("R", "G"))

    // CR 702.19a (trample), 614.1c (enters tapped), 502.3 (doesn't untap during your untap step), 603.2 and 700.6 (untaps whenever you
    // cast a historic spell)
    @Test
    fun vorgath() = card(
        name = "Vorgath, Bane of Kalvar",
        cost = "{4}",
        type = "Legendary Artifact Creature — Dragon Construct",
        pt = "7/7",
        text = """
            Trample
            Vorgath enters tapped and doesn't untap during your untap step.
            Whenever you cast a historic spell, untap Vorgath. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersTapped,
        static(Mechanic.DoesntUntap),
        triggered(youCast(historic), untapIt(Objects.Self)),
    )

    // CR 614.1c, 614.12
    @Test
    fun mossgraveHollow() = card(
        name = "Mossgrave Hollow",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped unless you control a Swamp or a Forest.
            {T}: Add {B} or {G}.
        """,
    ) parsesTo abilities(entersTappedUnless("Swamp", "Forest"), addEither("B", "G"))
}
