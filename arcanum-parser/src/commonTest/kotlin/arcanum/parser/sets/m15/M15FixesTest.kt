package arcanum.parser.sets.m15

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M15's fix step: a protection, or a landwalk, lost by its quality; "protection from each color" wherever it is given. */
class M15FixesTest {
    private fun losing(keyword: arcanum.api.KeywordKind, quality: ObjectFilter? = null) = Mechanic.LoseAbilities(keyword, quality = quality)

    // CR 702.16g, h: only the protection from that color; the others stay
    @Test
    fun losesProtectionFromOneColor() = card(
        name = "Brass Informer", cost = "{2}", type = "Artifact Creature — Construct", pt = "1/1",
        text = "Sacrifice this creature: Target creature loses protection from black until end of turn.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), untilEndOfTurn(target("creature"), losing(Keyword.Protection.Kind, ObjectFilter.OfColor(Color.Black))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.14a: islandwalk, not every landwalk
    @Test
    fun losesOneLandwalk() = card(
        name = "Low Tide Decree", cost = "{U}", type = "Instant", text = "Target creature loses islandwalk until end of turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), losing(Keyword.Landwalk.Kind, sub("Island"))), targets = listOf(slot("creature", creature))),
    )

    // CR 702.11e: "loses hexproof" is every hexproof ability, those from a quality too
    @Test
    fun losesEveryHexproof() = card(
        name = "Veil Piercer's Mark", cost = "{1}", type = "Instant", text = "Target creature loses hexproof until end of turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), losing(Keyword.Hexproof)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.16h: the same five in what an effect gives
    @Test
    fun gainsProtectionFromEachColor() = card(
        name = "Prism Immunity", cost = "{W}", type = "Instant", text = "Target creature you control gains protection from each color until end of turn.",
    ) parsesTo abilities(
        spell(gains(Objects.Target("creature"), *protectionFromEachColor()), targets = listOf(slot("creature", creatureYouControl))),
    )
}
