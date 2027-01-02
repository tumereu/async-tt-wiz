package arcanum.parser.sets.ala

import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Status
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 05: exalted (CR 702.83) beside other keywords and abilities. Angelic Benediction's wording is read in M13Chunk04ExaltedTest. */
class AlaChunk05ExaltedTest {
    private val exalted = "Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)"

    /** "Whenever a creature you control attacks alone" (CR 506.5) */
    private val attacksAlone = on(EventPattern.Attack(creatureYouControl, alone = true))

    /** The creature that attacked: "it", whichever creature that is, not the source of the ability. */
    private val theAttacker = Objects.EventObject(EventRole.Object)

    // CR 702.83a
    @Test
    fun sunlitPage() = card(
        name = "Sunlit Page", cost = "{W}", type = "Creature — Human Soldier", pt = "1/1",
        text = exalted,
    ) parsesTo abilities(Keyword.Exalted)

    // CR 702.83a
    @Test
    fun outriderOfTheTidalCourt() = card(
        name = "Outrider of the Tidal Court", cost = "{3}{U}", type = "Creature — Human Knight", pt = "2/2",
        text = exalted,
    ) parsesTo abilities(Keyword.Exalted)

    // CR 702.17a, 702.83a
    @Test
    fun palaceBowmen() = card(
        name = "Palace Bowmen", cost = "{2}{G}", type = "Creature — Human Archer", pt = "1/3",
        text = """
            Reach (This creature can block creatures with flying.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Reach, Keyword.Exalted)

    // CR 702.3a, 702.83a
    @Test
    fun wardensOfTheSunfield() = card(
        name = "Wardens of the Sunfield", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "0/4",
        text = """
            Defender (This creature can't attack.)
            $exalted
        """,
    ) parsesTo abilities(Keyword.Defender, Keyword.Exalted)

    // CR 702.19a, 702.83a
    @Test
    fun rhinohornCharger() = card(
        name = "Rhinohorn Charger", cost = "{3}{G}", type = "Creature — Rhino Soldier", pt = "3/3",
        text = """
            Trample
            $exalted
        """,
    ) parsesTo abilities(Keyword.Trample, Keyword.Exalted)

    // CR 702.7a, 702.83a
    @Test
    fun crestmarkedPaladin() = card(
        name = "Crestmarked Paladin", cost = "{W}{W}", type = "Creature — Human Knight", pt = "2/2",
        text = """
            First strike
            $exalted
        """,
    ) parsesTo abilities(Keyword.FirstStrike, Keyword.Exalted)

    // CR 702.9a, 702.83a
    @Test
    fun foamskimmerAven() = card(
        name = "Foamskimmer Aven", cost = "{2}{G}{W}{U}", type = "Creature — Bird Soldier", pt = "2/4",
        text = """
            Flying
            $exalted
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Exalted)

    // CR 506.5, 702.15a: "it" is the creature that attacks alone
    @Test
    fun warblessedSeraph() = card(
        name = "Warblessed Seraph", cost = "{3}{W}{W}", type = "Creature — Angel", pt = "4/4",
        text = """
            Flying
            $exalted
            Whenever a creature you control attacks alone, it gains lifelink until end of turn.
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Exalted, triggered(attacksAlone, gains(theAttacker, Keyword.Lifelink)))

    // CR 506.5, 702.4a
    @Test
    fun tariqOfTheHundredBanners() = card(
        name = "Tariq of the Hundred Banners", cost = "{1}{G}{W}{U}", type = "Legendary Creature — Human Knight", pt = "3/3",
        text = """
            $exalted
            Whenever a creature you control attacks alone, it gains double strike until end of turn.
        """,
    ) parsesTo abilities(Keyword.Exalted, triggered(attacksAlone, gains(theAttacker, Keyword.DoubleStrike)))

    // CR 115.1, 506.4: an attacking creature or a blocking creature, anyone's
    @Test
    fun daybeamArcher() = card(
        name = "Daybeam Archer", cost = "{2}{U}", type = "Creature — Human Archer", pt = "1/1",
        text = """
            $exalted
            {W}, {T}: This creature deals 1 damage to target attacking or blocking creature.
        """,
    ) parsesTo abilities(
        Keyword.Exalted,
        activated(cost(mana("{W}"), tap), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
    )

    // CR 702.18a, 702.83a
    @Test
    fun clearsightSorcerer() = card(
        name = "Clearsight Sorcerer", cost = "{1}{W}", type = "Creature — Human Wizard Sorcerer", pt = "1/1",
        text = """
            $exalted
            {U}: This creature gains shroud until end of turn. (It can't be the target of spells or abilities.)
        """,
    ) parsesTo abilities(Keyword.Exalted, activated(manaCost("{U}"), gains(Objects.Self, Keyword.Shroud)))
}
