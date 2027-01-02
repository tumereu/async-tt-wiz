package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 13: a damage shield, counters, lands that enter tapped, a sacrifice, searches, a life total set, untapping and its limit. */
class AlaChunk13CountersLandsSearchesTest {
    /** "[this permanent] enters [as modified]" (CR 614.1c, 614.1d) */
    private fun asItEnters(modification: Modification): Ability =
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(modification)))

    /** "{T}: Add {A}, {B}, or {C}.": one mana, its color chosen (CR 106.1) */
    private fun tapsForOneOf(vararg colors: Color): Ability =
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })), Players.You)))

    /** "you may [do this]" */
    private fun youMay(vararg steps: Step): Step = Step.May(steps.toList(), player = Players.You)

    /** A loyalty ability (CR 606.4). */
    private fun loyalty(amount: Value, vararg steps: Step, targets: List<TargetSlot> = emptyList(), announced: List<String> = emptyList()) =
        Ability.Activated(Cost(listOf(CostPart.Loyalty(amount))), Instructions(targets = targets, steps = steps.toList(), announced = announced), anyTime)

    // ---- Prevention

    // CR 615.7: a shield of 2 for the player who activated it
    @Test
    fun battlemageOfTheSunkenArchive() = card(
        name = "Battlemage of the Sunken Archive", cost = "{2}{U}", type = "Artifact Creature — Human Wizard", pt = "2/2",
        text = """
            {W}, {T}: Prevent the next 2 damage that would be dealt to you this turn.
            {B}, {T}: Target creature gets -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{W}"), tap),
            doing(Effect.PreventDamage(Recipients(players = Players.You), n(2), from = ObjectFilter.Any, duration = Duration.EndOfTurn))),
        activated(cost(mana("{B}"), tap), pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
    )

    // ---- Counters

    /** "Whenever another creature dies, you may put a +1/+1 counter on this creature.": any player's creature (CR 700.4) */
    private val growsOnDeaths: Ability = triggered(dies(and(another, creature)), youMay(counters(Objects.Self)))

    @Test
    fun mirefedGharial() = card(
        name = "Mirefed Gharial", cost = "{3}{G}", type = "Creature — Crocodile", pt = "1/1",
        text = """
            Shroud (This creature can't be the target of spells or abilities.)
            Whenever another creature dies, you may put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(Keyword.Shroud, growsOnDeaths)

    @Test
    fun screeElemental() = card(
        name = "Scree Elemental", cost = "{2}{R}", type = "Creature — Elemental", pt = "1/1",
        text = """
            First strike
            Whenever another creature dies, you may put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(Keyword.FirstStrike, growsOnDeaths)

    @Test
    fun carrionDrake() = card(
        name = "Carrion Drake", cost = "{3}{B}", type = "Creature — Drake", pt = "1/1",
        text = """
            Flying
            Whenever another creature dies, you may put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(Keyword.Flying, growsOnDeaths)

    // CR 603.10a, 608.2h: the power it last had on the battlefield
    @Test
    fun kaelithTheScarbound() = card(
        name = "Kaelith the Scarbound", cost = "{2}{B}{R}{G}", type = "Legendary Creature — Human Warrior", pt = "3/3",
        text = "Whenever another creature dies, you may put X +1/+1 counters on Kaelith, where X is that creature's power.",
    ) parsesTo abilities(
        triggered(dies(and(another, creature)), youMay(counters(Objects.Self, power(Objects.EventObject(EventRole.Before))))),
    )

    // CR 603.6a: "it" is the creature that entered
    @Test
    fun thunderousArrival() = card(
        name = "Thunderous Arrival", cost = "{2}{G}", type = "Enchantment",
        text = "Whenever a creature you control with power 5 or greater enters, you may put two +1/+1 counters on it.",
    ) parsesTo abilities(
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 5))), youMay(counters(Objects.EventObject(EventRole.After), 2))),
    )

    // CR 608.2h: "that creature" is the target, its power read as the spell resolves
    @Test
    fun swellOfSinew() = card(
        name = "Swell of Sinew", cost = "{4}{G}", type = "Sorcery",
        text = "Put X +1/+1 counters on target creature, where X is that creature's power.",
    ) parsesTo abilities(
        spell(counters(target("creature"), power(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 107.3m: the X it was cast with; 602.2: any player may activate the other ability
    @Test
    fun hydraOfTheCommonWell() = card(
        name = "Hydra of the Common Well", cost = "{X}{G}", type = "Creature — Hydra Beast", pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            {3}: Put a +1/+1 counter on this creature. Any player may activate this ability.
        """,
    ) parsesTo abilities(
        asItEnters(Modification.EntersWithCounters(p1p1, Value.CastX(Objects.Self))),
        activated(cost(mana("{3}")), counters(Objects.Self), rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.Any)),
    )

    // ---- Lands that enter tapped

    // CR 614.1d
    private fun tappedLand(name: String, mana: String, vararg colors: Color) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add $mana.
        """,
    ) parsesTo abilities(asItEnters(Modification.EntersTapped), tapsForOneOf(*colors))

    @Test
    fun spirefenSanctum() = tappedLand("Spirefen Sanctum", "{W}, {U}, or {B}", Color.White, Color.Blue, Color.Black)

    @Test
    fun ashenNecropolis() = tappedLand("Ashen Necropolis", "{U}, {B}, or {R}", Color.Blue, Color.Black, Color.Red)

    @Test
    fun thornsunShrine() = tappedLand("Thornsun Shrine", "{R}, {G}, or {W}", Color.Red, Color.Green, Color.White)

    @Test
    fun emberfangWilds() = tappedLand("Emberfang Wilds", "{B}, {R}, or {G}", Color.Black, Color.Red, Color.Green)

    @Test
    fun tidewindCitadel() = tappedLand("Tidewind Citadel", "{G}, {W}, or {U}", Color.Green, Color.White, Color.Blue)

    // ---- Sacrifice, search, life

    // CR 701.21a, 608.2c: "then", not "if you do": the token comes whether or not anything was sacrificed
    @Test
    fun archdemonOfVael() = card(
        name = "Archdemon of Vael", cost = "{5}{B}{B}", type = "Creature — Demon", pt = "6/6",
        text = """
            Flying, trample
            At the beginning of your upkeep, sacrifice a non-Zombie creature, then create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(and(not(sub("Zombie")), creature, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
    )

    // CR 701.23a
    @Test
    fun wardenOfSmallOaths() = card(
        name = "Warden of Small Oaths", cost = "{3}{W}", type = "Creature — Human Soldier Ranger", pt = "3/2",
        text = "When this creature enters, you may search your library for up to two creature cards with mana value 1 or less, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, youMay(
            search(and(creature, manaValue(Comparison.AtMost, 1)), max = 2, reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle)),
    )

    // CR 119.5
    @Test
    fun uncountedHymn() = card(
        name = "Uncounted Hymn", cost = "{6}{W}{W}", type = "Sorcery",
        text = "Count the number of cards in your library. Your life total becomes that number.",
    ) parsesTo abilities(
        spell(doing(Effect.SetLife(Players.You, count(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))))),
    )

    // ---- Untapping

    // CR 115.1: any player's artifact
    @Test
    fun filigreeTinkers() = card(
        name = "Filigree Tinkers", cost = "{3}{U}", type = "Artifact Creature — Vedalken Wizard", pt = "2/3",
        text = "{2}{U}: Untap target artifact.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{U}")), untapIt(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )

    // CR 606.4, 107.3a: [−X]; CR 205.1b, 613.4b: "artifact creatures" keep their other types, base 5/5
    @Test
    fun maelisTheRelicSeeker() = card(
        name = "Maelis the Relic Seeker", cost = "{3}{U}{U}", type = "Legendary Planeswalker — Tezzeret", loyalty = "4",
        text = """
            [+1]: Untap up to two target artifacts.
            [−X]: Search your library for an artifact card with mana value X or less, put it onto the battlefield, then shuffle.
            [−5]: Artifacts you control become artifact creatures with base power and toughness 5/5 until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(n(1), untapIt(target("artifact")), targets = listOf(slot("artifact", artifact, min = 0, max = 2))),
        loyalty(Value.Times(Value.Announced("X"), -1),
            search(and(artifact, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
            announced = listOf("X")),
        loyalty(n(-5), untilEndOfTurn(Objects.Each(and(artifact, you)),
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5)))),
    )

    // CR 502.3: every player, this creature's controller too
    @Test
    fun angelOfHeldBreath() = card(
        name = "Angel of Held Breath", cost = "{1}{G}{W}{U}", type = "Creature — Angel", pt = "3/4",
        text = """
            Flying, vigilance
            Players can't untap more than one creature during their untap steps.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        playerStatic(Mechanic.UntapLimit(1, creature), players = Players.Each(PlayerFilter.Any)),
    )
}
