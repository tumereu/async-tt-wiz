package arcanum.parser.sets.avr

import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.drawCards
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 05: soulbond (CR 702.95). Invented names, with the oracle text of Deadeye Navigator, Diregraf Escort, Druid's Familiar, Elgaud
 * Shieldmate, Galvanic Alchemist, Geist Trappers, Hanweir Lancer, Lightning Mauler, Nearheath Pilgrim, Nightshade Peddler, Pathbreaker Wurm, Silverblade
 * Paladin, Spectral Gateguards, Stonewright, Tandem Lookout, Trusted Forcemage, Wingcrafter and Wolfir Silverheart.
 */
class AvrChunk05SoulbondTest {
    private val soulbondLine = "Soulbond (You may pair this creature with another unpaired creature when either enters. They remain paired for as long as you control both of them.)"

    /** Soulbond, and [mechanic] for the creature and its partner while it is paired (CR 702.95a, b). */
    private fun bonded(mechanic: Mechanic) = abilities(
        Keyword.Soulbond,
        arcanum.api.Ability.Static(listOf(mechanic), Affected.Objects(Objects.Union(listOf(Objects.Self, Objects.PairedWith(Objects.Self)))),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Paired)),
    )

    // CR 400.7: the granted ability returns a new object under the control of the player who activated it
    @Test
    fun rimegateNavigator() = card(
        name = "Rimegate Navigator",
        cost = "{4}{U}{U}",
        type = "Creature — Spirit",
        pt = "5/5",
        text = """
            $soulbondLine
            As long as Rimegate Navigator is paired with another creature, each of those creatures has "{1}{U}: Exile this creature, then return it to the battlefield under your control."
        """,
    ) parsesTo bonded(has(activated(cost(mana("{1}{U}")),
            move(Objects.Self, Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.You))))

    // CR 702.16a: protection from a creature type
    @Test
    fun gravewatchEscort() = card(
        name = "Gravewatch Escort",
        cost = "{G}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have protection from Zombies.
        """,
    ) parsesTo bonded(has(Keyword.Protection(sub("Zombie"))))

    // CR 613.4c
    @Test
    fun brindlepawFamiliar() = card(
        name = "Brindlepaw Familiar",
        cost = "{3}{G}",
        type = "Creature — Bear",
        pt = "2/2",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, each of those creatures gets +2/+2.
        """,
    ) parsesTo bonded(pt(2, 2))

    // CR 702.11
    @Test
    fun moorhavenShieldmate() = card(
        name = "Moorhaven Shieldmate",
        cost = "{3}{U}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have hexproof. (They can't be the targets of spells or abilities your opponents control.)
        """,
    ) parsesTo bonded(has(Keyword.Hexproof))

    // CR 701.26b: each untaps itself
    @Test
    fun coilsparkAlchemist() = card(
        name = "Coilspark Alchemist",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "1/4",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, each of those creatures has "{2}{U}: Untap this creature."
        """,
    ) parsesTo bonded(has(activated(cost(mana("{2}{U}")), untapIt(Objects.Self))))

    // CR 702.17
    @Test
    fun gloomwoodTrappers() = card(
        name = "Gloomwood Trappers",
        cost = "{4}{G}",
        type = "Creature — Human Warrior",
        pt = "3/5",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have reach.
        """,
    ) parsesTo bonded(has(Keyword.Reach))

    // CR 702.7
    @Test
    fun ashmouthGateLancer() = card(
        name = "Ashmouth Gate Lancer",
        cost = "{2}{R}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have first strike.
        """,
    ) parsesTo bonded(has(Keyword.FirstStrike))

    // CR 702.10
    @Test
    fun flashfireMauler() = card(
        name = "Flashfire Mauler",
        cost = "{1}{R}",
        type = "Creature — Human Berserker",
        pt = "2/1",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have haste.
        """,
    ) parsesTo bonded(has(Keyword.Haste))

    // CR 702.15
    @Test
    fun roadsidePilgrim() = card(
        name = "Roadside Pilgrim",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "2/1",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have lifelink.
        """,
    ) parsesTo bonded(has(Keyword.Lifelink))

    // CR 702.2
    @Test
    fun mothduskPeddler() = card(
        name = "Mothdusk Peddler",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "1/1",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have deathtouch.
        """,
    ) parsesTo bonded(has(Keyword.Deathtouch))

    // CR 702.19
    @Test
    fun canopyBreakerWurm() = card(
        name = "Canopy-Breaker Wurm",
        cost = "{4}{G}{G}",
        type = "Creature — Wurm",
        pt = "6/4",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have trample.
        """,
    ) parsesTo bonded(has(Keyword.Trample))

    // CR 702.4
    @Test
    fun gleambladePaladin() = card(
        name = "Gleamblade Paladin",
        cost = "{1}{W}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have double strike.
        """,
    ) parsesTo bonded(has(Keyword.DoubleStrike))

    // CR 702.20
    @Test
    fun lychgateGateguards() = card(
        name = "Lychgate Gateguards",
        cost = "{4}{W}",
        type = "Creature — Spirit Soldier",
        pt = "2/5",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have vigilance.
        """,
    ) parsesTo bonded(has(Keyword.Vigilance))

    // CR 702.95b: "this creature" in the granted ability is the creature that has it
    @Test
    fun flintwright() = card(
        name = "Flintwright",
        cost = "{R}",
        type = "Creature — Human Shaman",
        pt = "1/1",
        text = """
            $soulbondLine
            As long as Flintwright is paired with another creature, each of those creatures has "{R}: This creature gets +1/+0 until end of turn."
        """,
    ) parsesTo bonded(has(activated(cost(mana("{R}")), pump(Objects.Self, 1, 0))))

    // CR 120.3a: any damage to an opponent, not only combat damage
    @Test
    fun twinnedLookout() = card(
        name = "Twinned Lookout",
        cost = "{2}{U}",
        type = "Creature — Human Scout",
        pt = "2/1",
        text = """
            $soulbondLine
            As long as Twinned Lookout is paired with another creature, each of those creatures has "Whenever this creature deals damage to an opponent, draw a card."
        """,
    ) parsesTo bonded(has(triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Opponent))), drawCards(1))))

    // CR 613.4c
    @Test
    fun steadfastForcemage() = card(
        name = "Steadfast Forcemage",
        cost = "{2}{G}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, each of those creatures gets +1/+1.
        """,
    ) parsesTo bonded(pt(1, 1))

    // CR 702.9
    @Test
    fun thermalWingcrafter() = card(
        name = "Thermal Wingcrafter",
        cost = "{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, both creatures have flying.
        """,
    ) parsesTo bonded(has(Keyword.Flying))

    // CR 613.4c
    @Test
    fun wolfenArgentheart() = card(
        name = "Wolfen Argentheart",
        cost = "{3}{G}{G}",
        type = "Creature — Wolf Warrior",
        pt = "4/4",
        text = """
            $soulbondLine
            As long as this creature is paired with another creature, each of those creatures gets +4/+4.
        """,
    ) parsesTo bonded(pt(4, 4))
}
