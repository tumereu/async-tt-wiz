package arcanum.parser.sets.akh

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 01: cycling. Invented names, the real cards' oracle text. */
class AkhChunk01CyclingTest {
    private val minusOne = CounterKind.PowerToughness(-1, -1)
    private val zombie = creatureToken("Zombie", listOf(arcanum.api.Color.Black), 2, 2)

    // CR 702.29a, 702.29d: "cycle or discard another card" is the discard alone (a cycled card is discarded as the cost), so a card cycled
    // triggers it once; CR 122.1: a -1/-1 counter on each creature an opponent controls
    @Test
    fun fiendOfTheSunkenDunes() = card(
        name = "Fiend of the Sunken Dunes",
        cost = "{3}{B}{B}",
        type = "Creature — Demon",
        pt = "5/4",
        text = """
            Flying
            Whenever you cycle or discard another card, put a -1/-1 counter on each creature your opponents control.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCycleOrDiscardAnother, counters(Objects.Each(creatureOpponentControls), 1, minusOne)),
        cycling("{2}"),
    )

    // CR 702.29d, 701.22a: scry 1 once for a card cycled
    @Test
    fun keeperOfRiddledScrolls() = card(
        name = "Keeper of Riddled Scrolls",
        cost = "{2}{U}{U}",
        type = "Creature — Sphinx",
        pt = "4/4",
        text = """
            Flying
            Whenever you cycle or discard another card, scry 1.
            Cycling {U} ({U}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCycleOrDiscardAnother, scry(1)),
        cycling("{U}"),
    )

    // CR 702.29d, 611.2a: +2/+1 until end of turn for each card cycled or discarded
    @Test
    fun horrorOfTheShatteredPlain() = card(
        name = "Horror of the Shattered Plain",
        cost = "{4}{B}",
        type = "Creature — Horror",
        pt = "4/4",
        text = """
            Whenever you cycle or discard another card, this creature gets +2/+1 until end of turn.
            Cycling {B} ({B}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(youCycleOrDiscardAnother, pump(Objects.Self, 2, 1)),
        cycling("{B}"),
    )

    // CR 508.1c: it can't attack while fewer than five cards are in your graveyard
    @Test
    fun siltBedSerpent() = card(
        name = "Silt-Bed Serpent",
        cost = "{5}{U}",
        type = "Creature — Serpent",
        pt = "5/5",
        text = """
            This creature can't attack unless there are five or more cards in your graveyard.
            Cycling {U} ({U}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(ObjectFilter.And(yourGraveyard), atLeast = 5))),
        cycling("{U}"),
    )

    /** One of the cycle of dual lands with cycling: the mana ability comes from its land types (CR 305.6), the rest is printed. */
    private fun cyclingDual(name: String, types: String, reminder: String) = card(
        name = name,
        cost = null,
        type = "Land — $types",
        text = """
            ($reminder)
            This land enters tapped.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(entersTapped, cycling("{2}"))

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun gorgeMire() = cyclingDual("Gorge Mire", "Swamp Mountain", "{T}: Add {B} or {R}.")

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun brackishTarns() = cyclingDual("Brackish Tarns", "Island Swamp", "{T}: Add {U} or {B}.")

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun wateredTerraces() = cyclingDual("Watered Terraces", "Plains Island", "{T}: Add {W} or {U}.")

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun strewnOrchards() = cyclingDual("Strewn Orchards", "Forest Plains", "{T}: Add {G} or {W}.")

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun hiddenCopse() = cyclingDual("Hidden Copse", "Mountain Forest", "{T}: Add {R} or {G}.")

    // CR 702.29c: "it" in the cycling trigger is this card where cycling put it, the damage's source (CR 120.3)
    @Test
    fun weighedInTrial() = card(
        name = "Weighed in Trial",
        cost = "{4}{R}",
        type = "Instant",
        text = """
            Weighed in Trial deals 7 damage to target creature.
            Cycling {3}{R} ({3}{R}, Discard this card: Draw a card.)
            When you cycle this card, you may have it deal 2 damage to target creature.
        """,
    ) parsesTo abilities(
        spell(damage(7, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        cycling("{3}{R}"),
        triggered(youCycleThis, Step.May(listOf(damage(2, toObjects(target("creature")))), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 701.26b, 615.1a: "it" after the untap is the target creature
    @Test
    fun steadfastReprieve() = card(
        name = "Steadfast Reprieve",
        cost = "{W}",
        type = "Instant",
        text = """
            Untap target creature. Prevent all damage that would be dealt to it this turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(
            untapIt(target("creature")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(target("creature")))))),
                affects = null, duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature)),
        ),
        cycling("{2}"),
    )

    // CR 115.6, 400.3: up to two targets, each to its owner's hand
    @Test
    fun risingInundation() = card(
        name = "Rising Inundation",
        cost = "{4}{U}{U}",
        type = "Sorcery",
        text = """
            Return up to two target creatures to their owners' hands.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        cycling("{2}"),
    )

    // CR 509.1b
    @Test
    fun vastDuneWurm() = card(
        name = "Vast Dune Wurm",
        cost = "{5}{G}{G}",
        type = "Creature — Wurm",
        pt = "7/7",
        text = """
            This creature can't be blocked by creatures with power 2 or less.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        cycling("{2}"),
    )

    // CR 303.4a, 613.1b: an Aura on any permanent; its controller controls the enchanted permanent
    @Test
    fun usurpedDominion() = card(
        name = "Usurped Dominion",
        cost = "{5}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            You control enchanted permanent.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        static(Mechanic.ControlledBy(Players.You), affects = enchanted),
        cycling("{2}"),
    )

    // CR 702.128a: embalm beside cycling
    @Test
    fun sunwingAttendant() = card(
        name = "Sunwing Attendant",
        cost = "{3}{W}{W}",
        type = "Creature — Bird Soldier",
        pt = "3/3",
        text = """
            Flying
            Cycling {2} ({2}, Discard this card: Draw a card.)
            Embalm {3}{W}{W} ({3}{W}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Bird Soldier with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        cycling("{2}"),
        Keyword.Embalm(manaCost("{3}{W}{W}")),
    )

    // CR 115.1, 404.1: up to three target cards, all from one graveyard (one owner)
    @Test
    fun beetleBanquet() = card(
        name = "Beetle Banquet",
        cost = "{B}",
        type = "Instant",
        text = """
            Exile up to three target cards from a single graveyard.
            Cycling {B} ({B}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Exile),
            targets = listOf(slot("card", and(ObjectFilter.Category(ObjectCategory.Card), inZone(Zone.Graveyard)), min = 0, max = 3).copy(sameOwner = true)),
        ),
        cycling("{B}"),
    )

    // CR 702.29c, 701.23a: the search happens as the cycling trigger resolves, before the cycling draw
    @Test
    fun shorelineMonitor() = card(
        name = "Shoreline Monitor",
        cost = "{5}{G}",
        type = "Creature — Lizard",
        pt = "6/5",
        text = """
            Cycling {3}{G} ({3}{G}, Discard this card: Draw a card.)
            When you cycle this card, you may search your library for a basic land card or a Desert card, put it onto the battlefield, then shuffle. (Do this before you draw.)
        """,
    ) parsesTo abilities(
        cycling("{3}{G}"),
        triggered(youCycleThis, Step.May(listOf(
            search(or(basicLand(), sub("Desert"))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
        ), Players.You)),
    )

    // CR 122.1, 702.9: three -1/-1 counters on a creature with flying
    @Test
    fun barbedVolley() = card(
        name = "Barbed Volley",
        cost = "{G}",
        type = "Instant",
        text = """
            Put three -1/-1 counters on target creature with flying.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(counters(target("creature"), 3, minusOne), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
        cycling("{2}"),
    )

    // CR 111.1, 702.29c
    @Test
    fun raiseTheDunes() = card(
        name = "Raise the Dunes",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = """
            Create three 2/2 black Zombie creature tokens.
            Cycling {3}{B} ({3}{B}, Discard this card: Draw a card.)
            When you cycle this card, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        spell(create(zombie, n(3))),
        cycling("{3}{B}"),
        triggered(youCycleThis, create(zombie)),
    )

    // CR 115.1: an artifact or a land
    @Test
    fun crushingCollapse() = card(
        name = "Crushing Collapse",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Destroy target artifact or land.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, land)))),
        cycling("{2}"),
    )

    // CR 115.3 (another target permanent), 702.29c (any target permanent, the cycled card being in a graveyard)
    @Test
    fun vizierOfShiftingDunes() = card(
        name = "Vizier of Shifting Dunes",
        cost = "{2}{U}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = """
            {T}: Untap another target permanent.
            Cycling {1}{U} ({1}{U}, Discard this card: Draw a card.)
            When you cycle this card, untap target permanent.
        """,
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("permanent")), targets = listOf(slot("permanent", and(another, permanentFilter)))),
        cycling("{1}{U}"),
        triggered(youCycleThis, untapIt(target("permanent")), targets = listOf(slot("permanent", permanentFilter))),
    )
}
