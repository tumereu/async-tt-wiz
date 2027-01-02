package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 09: mana abilities, a triggered one among them, and the lands that fetch a basic land of three types. */
class AlaChunk09ManaTest {
    private val basic = ObjectFilter.Super(Supertype.Basic)

    /** "{T}: Add [symbol]." */
    private fun taps(symbol: String): Ability =
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(symbol)!!)), Players.You)))

    /** "{T}: Add {A}, {B}, or {C}.": one mana, its color chosen (CR 106.1) */
    private fun tapsForOneOf(vararg colors: Color): Ability =
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })), Players.You)))

    // CR 305.6, 305.8, 701.23a: a card with the supertype basic and any one of the three land types
    private fun overlook(name: String, first: String, second: String, third: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}, Sacrifice this land: Search your library for a basic $first, $second, or $third card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        taps("{C}"),
        activated(cost(mana("{1}"), tap, sacrificeSelf),
            search(and(basic, or(sub(first), sub(second), sub(third)))),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle),
    )

    @Test
    fun avenOverlook() = overlook("Aven Overlook", "Forest", "Plains", "Island")

    @Test
    fun seraphsOverlook() = overlook("Seraph's Overlook", "Plains", "Island", "Swamp")

    @Test
    fun lichgateOverlook() = overlook("Lichgate Overlook", "Island", "Swamp", "Mountain")

    @Test
    fun drakescaleOverlook() = overlook("Drakescale Overlook", "Swamp", "Mountain", "Forest")

    @Test
    fun behemothsOverlook() = overlook("Behemoth's Overlook", "Mountain", "Forest", "Plains")

    @Test
    fun druidOfTheThreeWinds() = card(
        name = "Druid of the Three Winds", cost = "{1}{G}", type = "Creature — Elf Druid", pt = "1/1",
        text = "{T}: Add {R}, {G}, or {W}.",
    ) parsesTo abilities(tapsForOneOf(Color.Red, Color.Green, Color.White))

    // CR 106.12a, 605.1b: a triggered mana ability of every player's Mountains, Forests and Plains; who tapped the land adds the mana
    @Test
    fun wardenOfThePrimalGrove() = card(
        name = "Warden of the Primal Grove", cost = "{3}{G}", type = "Creature — Elf Druid", pt = "1/3",
        text = "Whenever a player taps a Mountain, Forest, or Plains for mana, that player adds one mana of any type that land produced.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(or(sub("Mountain"), sub("Forest"), sub("Plains")), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(n(1))), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    @Test
    fun pillarOfTheSunkenArchive() = card(
        name = "Pillar of the Sunken Archive", cost = "{3}", type = "Artifact",
        text = "{T}: Add {W}, {U}, or {B}.",
    ) parsesTo abilities(tapsForOneOf(Color.White, Color.Blue, Color.Black))

    @Test
    fun pillarOfTheRoaringPlains() = card(
        name = "Pillar of the Roaring Plains", cost = "{3}", type = "Artifact",
        text = "{T}: Add {R}, {G}, or {W}.",
    ) parsesTo abilities(tapsForOneOf(Color.Red, Color.Green, Color.White))

    // CR 702.20a
    @Test
    fun shieldmateOfVael() = card(
        name = "Shieldmate of Vael", cost = "{G}{W}", type = "Creature — Human Druid Knight", pt = "2/2",
        text = """
            Vigilance
            {T}: Add {G}.
        """,
    ) parsesTo abilities(Keyword.Vigilance, taps("{G}"))
}
