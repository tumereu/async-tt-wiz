package arcanum.parser.sets.rix

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Rivals of Ixalan (RIX) chunks 09 and 10: attack and block requirements, prevention, counters, lands that enter tapped, searches,
 * power and toughness set by a count, untapping, and casting from among exiled cards. The invented names carry the oracle text of
 * Relentless Raptor, Everdawn Champion, Deeproot Elite, Elenda, the Dusk Rose, Huatli, Radiant Champion, Jade Bearer, Sanguine
 * Glorifier, Tetzimoc, Primal Death, Cinder Barrens, Forsaken Sanctuary, Foul Orchard, Highland Lake, Oathsworn Vampire, Stone
 * Quarry, Woodland Stream, the Forerunners of the Coalition, Empire, Heralds and Legion, Awakened Amalgam, Zacama, Primal Calamity
 * and Etali, Primal Storm.
 */
class RixChunk09CombatCountersSearchLandsTest {
    private val prey = CounterKind.Named("prey")

    /** "When this creature enters, you may search your library for a <subtype> card, reveal it, then shuffle and put that card on top."
     * (CR 701.23a, 701.24b: the card found isn't shuffled) */
    private fun mayFindOnTop(subtype: String): Ability = triggered(entersSelf, Step.May(listOf(
        search(sub(subtype), reveal = true),
        doing(Effect.Shuffle(Players.You, except = Objects.Bound("found"))),
        doing(Effect.Move(Objects.Bound("found"), Destination(Zone.Library, libraryPosition = 0))),
    ), Players.You))

    /** A land "This land enters tapped. / {T}: Add {A} or {B}." (CR 614.1d, 605.1a) */
    private fun tappedLand(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    // CR 508.1d, 509.1c
    @Test
    fun tirelessRaptor() = card(
        name = "Tireless Raptor",
        cost = "{R}{W}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Vigilance
            This creature attacks or blocks each combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.MustAttack(), Mechanic.MustBlock(ObjectFilter.Any)),
    )

    // CR 615.1a: only combat damage, and only to it
    @Test
    fun sunriseChampion() = card(
        name = "Sunrise Champion",
        cost = "{1}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "Prevent all combat damage that would be dealt to this creature.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true))),
    )

    // CR 603.6a, 115.1
    @Test
    fun tiderootElite() = card(
        name = "Tideroot Elite",
        cost = "{1}{G}",
        type = "Creature — Merfolk Warrior",
        pt = "1/1",
        text = "Whenever another Merfolk you control enters, put a +1/+1 counter on target Merfolk you control.",
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Merfolk"), you)), counters(target("Merfolk")),
            targets = listOf(slot("Merfolk", and(sub("Merfolk"), you)))),
    )

    // CR 603.10a, 608.2h: X is its power as it last existed on the battlefield
    @Test
    fun velandaTheGloamingRose() = card(
        name = "Velanda, the Gloaming Rose",
        cost = "{2}{W}{B}",
        type = "Legendary Creature — Vampire Knight",
        pt = "1/1",
        text = """
            Lifelink
            Whenever another creature dies, put a +1/+1 counter on Velanda.
            When Velanda dies, create X 1/1 white Vampire creature tokens with lifelink, where X is Velanda's power.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(dies(and(another, creature)), counters(Objects.Self)),
        triggered(diesSelf, create(creatureToken("Vampire", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)),
            count = power(Objects.EventObject(EventRole.Before)))),
    )

    // CR 606.4, 608.2h, 114.1 (an emblem), 113.6p
    @Test
    fun itzelShiningChampion() = card(
        name = "Itzel, Shining Champion",
        cost = "{2}{G}{W}",
        type = "Legendary Planeswalker — Huatli",
        loyalty = "3",
        text = """
            [+1]: Put a loyalty counter on Itzel for each creature you control.
            [−1]: Target creature gets +X/+X until end of turn, where X is the number of creatures you control.
            [−8]: You get an emblem with "Whenever a creature you control enters, you may draw a card."
        """,
    ) parsesTo abilities(
        loyalty(1, counters(Objects.Self, count(creatureYouControl), CounterKind.Loyalty)),
        loyalty(-1, untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl))),
            targets = listOf(slot("creature", creature))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(triggered(enters(creatureYouControl), Step.May(listOf(draw(1)), Players.You))), Players.You))),
    )

    // CR 603.6a, 115.1
    @Test
    fun opalBearer() = card(
        name = "Opal Bearer",
        cost = "{G}",
        type = "Creature — Merfolk Shaman",
        pt = "1/1",
        text = "When this creature enters, put a +1/+1 counter on another target Merfolk you control.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("Merfolk")), targets = listOf(slot("Merfolk", and(another, sub("Merfolk"), you)))),
    )

    // CR 603.6a, 115.1
    @Test
    fun crimsonGlorifier() = card(
        name = "Crimson Glorifier",
        cost = "{3}{W}",
        type = "Creature — Vampire Cleric",
        pt = "3/3",
        text = "When this creature enters, put a +1/+1 counter on another target Vampire you control.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("Vampire")), targets = listOf(slot("Vampire", and(another, sub("Vampire"), you)))),
    )

    // CR 113.6j (revealing it from the hand can be paid only there), 602.5b, 122.1
    @Test
    fun tezcatlPrimevalDoom() = card(
        name = "Tezcatl, Primeval Doom",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Elder Dinosaur",
        pt = "6/6",
        text = """
            Deathtouch
            {B}, Reveal this card from your hand: Put a prey counter on target creature. Activate only during your turn.
            When Tezcatl enters, destroy each creature your opponents control with a prey counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        activated(cost(mana("{B}"), CostPart.Reveal(CostObjects.Self)), counters(target("creature"), kind = prey),
            targets = listOf(slot("creature", creature)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
        triggered(entersSelf, destroy(Objects.Each(and(creature, opponents, ObjectFilter.HasCounter(prey, atLeast = 1))))),
    )

    @Test
    fun sootfallBarrens() = tappedLand("Sootfall Barrens", "B", "R")

    @Test
    fun defiledSanctuary() = tappedLand("Defiled Sanctuary", "W", "B")

    @Test
    fun rottenOrchard() = tappedLand("Rotten Orchard", "B", "G")

    @Test
    fun uplandLake() = tappedLand("Upland Lake", "U", "R")

    @Test
    fun marbleQuarry() = tappedLand("Marble Quarry", "R", "W")

    @Test
    fun forestStream() = tappedLand("Forest Stream", "G", "U")

    // CR 614.1d, 113.6f, 601.3b
    @Test
    fun oathboundVampire() = card(
        name = "Oathbound Vampire",
        cost = "{1}{B}",
        type = "Creature — Vampire Knight",
        pt = "2/2",
        text = """
            This creature enters tapped.
            You may cast this card from your graveyard if you gained life this turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        static(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Cast, holder = PlayerFilter.You),
            condition = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 119.3, 603.6a
    @Test
    fun outriderOfTheCoalition() = card(
        name = "Outrider of the Coalition",
        cost = "{2}{B}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            When this creature enters, you may search your library for a Pirate card, reveal it, then shuffle and put that card on top.
            Whenever another Pirate you control enters, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        mayFindOnTop("Pirate"),
        triggered(enters(and(another, sub("Pirate"), you)), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 120.3, 603.6a: "a Dinosaur", itself too if it is one
    @Test
    fun outriderOfTheEmpire() = card(
        name = "Outrider of the Empire",
        cost = "{3}{R}",
        type = "Creature — Human Soldier",
        pt = "1/3",
        text = """
            When this creature enters, you may search your library for a Dinosaur card, reveal it, then shuffle and put that card on top.
            Whenever a Dinosaur you control enters, you may have this creature deal 1 damage to each creature.
        """,
    ) parsesTo abilities(
        mayFindOnTop("Dinosaur"),
        triggered(enters(and(sub("Dinosaur"), you)), Step.May(listOf(damage(1, toObjects(Objects.Each(creature)))), Players.You)),
    )

    // CR 122.1, 603.6a
    @Test
    fun outriderOfTheHeralds() = card(
        name = "Outrider of the Heralds",
        cost = "{3}{G}",
        type = "Creature — Merfolk Scout",
        pt = "3/2",
        text = """
            When this creature enters, you may search your library for a Merfolk card, reveal it, then shuffle and put that card on top.
            Whenever another Merfolk you control enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        mayFindOnTop("Merfolk"),
        triggered(enters(and(another, sub("Merfolk"), you)), counters(Objects.Self)),
    )

    // CR 611.2a, 603.6a
    @Test
    fun outriderOfTheLegion() = card(
        name = "Outrider of the Legion",
        cost = "{2}{W}",
        type = "Creature — Vampire Knight",
        pt = "2/2",
        text = """
            When this creature enters, you may search your library for a Vampire card, reveal it, then shuffle and put that card on top.
            Whenever another Vampire you control enters, target creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        mayFindOnTop("Vampire"),
        triggered(enters(and(another, sub("Vampire"), you)), pump(target("creature"), 1, 1), targets = listOf(slot("creature", creature))),
    )

    // CR 604.3 (characteristic-defining), 201.2b (different names)
    @Test
    fun rousedAmalgam() {
        val named = Value.CountDiffering(Objects.Each(and(land, you)), SharedQuality.Name)
        card(
            name = "Roused Amalgam",
            cost = "{4}",
            type = "Artifact Creature — Golem",
            pt = "*/*",
            text = "Roused Amalgam's power and toughness are each equal to the number of differently named lands you control.",
        ) parsesTo abilities(static(Mechanic.SetPowerToughness(named, named), characteristicDefining = true))
    }

    // CR 603.4 (an intervening "if": it was cast, from any zone), 701.26b, 115.1
    @Test
    fun zatlaniPrimevalRuin() = card(
        name = "Zatlani, Primeval Ruin",
        cost = "{6}{R}{G}{W}",
        type = "Legendary Creature — Elder Dinosaur",
        pt = "9/9",
        text = """
            Reach, vigilance, trample
            When Zatlani enters, if you cast it, untap all lands you control.
            {2}{R}: Zatlani deals 3 damage to target creature.
            {2}{G}: Destroy target artifact or enchantment.
            {2}{W}: You gain 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Vigilance,
        Keyword.Trample,
        triggered(entersSelf, untapIt(Objects.Each(and(land, you))), interveningIf = Condition.CastFrom(null, Objects.Self, by = PlayerFilter.You)),
        activated(manaCost("{2}{R}"), damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        activated(manaCost("{2}{G}"), destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
        activated(manaCost("{2}{W}"), gainLife(3)),
    )

    // Chunk 10. CR 608.2g, 118.9, 601.3e: one instruction to cast any number of them; the engine asks their order
    // (RixChunk09…ScenariosTest)
    @Test
    fun etzaliPrimevalStorm() = card(
        name = "Etzali, Primeval Storm",
        cost = "{4}{R}{R}",
        type = "Legendary Creature — Elder Dinosaur",
        pt = "6/6",
        text = "Whenever Etzali attacks, exile the top card of each player's library, then you may cast any number of spells from among those cards without paying their mana costs.",
    ) parsesTo abilities(
        triggered(
            attacksSelf,
            move(Objects.LibraryCards(Players.Each(PlayerFilter.Any), n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You, anyNumber = true, resultingSpell = not(land))),
        ),
    )
}
