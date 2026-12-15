package arcanum.parser.sets.iko

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 05a: spells with a keyword cost less and can't be countered, casting only from hands, mutate spells, restricted colorless mana,
 * a random counter kind, a choice of counters as it enters, bounty counters. */
class IkoChunk05aCastCountersTest {
    private val lessOne = CostChange.Less(ManaCost.parse("{1}")!!, n(1))

    // CR 601.2f (cost reduction), 101.2 ("can't be countered" beats an effect that would counter it), 702.8a: only spells that have flash
    @Test
    fun wilyNightbonder() = card(
        name = "Wily Nightbonder",
        cost = "{U/B}{U/B}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = """
            Flash
            Spells with flash you cast cost {1} less to cast and can't be countered.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CostChange(and(spellFilter, kw(Keyword.Flash.kind), you), lessOne)),
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(spellFilter, kw(Keyword.Flash.kind), you))),
    )

    // CR 601.2a, 601.3 (a spell cast from anywhere but its owner's hand can't be cast)
    @Test
    fun drannithGatewarden() = card(
        name = "Drannith Gatewarden",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = "Your opponents can't cast spells from anywhere other than their hands.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(not(ObjectFilter.WasCast(Zone.Hand))), players = Players.Each(PlayerFilter.Opponent)),
    )

    // CR 702.140a (a creature spell with mutate, cast mutating or not), 601.2f, 603.4 (intervening if: the spell cast has mutate)
    @Test
    fun mudwogSymbiote() = card(
        name = "Mudwog Symbiote",
        cost = "{1}{U}",
        type = "Creature — Frog",
        pt = "1/3",
        text = """
            Each creature spell you cast costs {1} less to cast if it has mutate.
            Whenever you cast a creature spell, if it has mutate, draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(creature, spellFilter, kw(Keyword.Mutate.Kind), you), lessOne)),
        triggered(youCast(creature), draw(1), discard(1),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), kw(Keyword.Mutate.Kind))),
    )

    // CR 701.25a (surveil), 106.6 (spending restriction), 105.2c (colorless isn't a color), 107.3 ({X} in a mana cost)
    @Test
    fun titansHatchery() = card(
        name = "Titans' Hatchery",
        cost = "{1}{B}{G}{U}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, surveil 1. (Look at the top card of your library. You may put that card into your graveyard.)
            Exile a card from your graveyard: Add {C}. Spend this mana only to cast a spell that's one or more colors without {X} in its mana cost.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Step.Do(Effect.Surveil(Players.You, n(1)))),
        activated(cost(CostPart.Exile(CostObjects.Choose(cardFilter, count = n(1)), from = Zone.Graveyard)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!),
                restriction = and(spellFilter, not(ObjectFilter.Colorless), not(ObjectFilter.XInManaCost))), Players.You))),
    )

    // CR 122.1b (keyword counters), 609.3 (with every kind on it, nothing is chosen or put); chosen at random among the kinds it doesn't have
    @Test
    fun facetColossus() = card(
        name = "Facet Colossus",
        cost = "{3}",
        type = "Artifact Creature — Giant",
        pt = "3/3",
        text = "At the beginning of combat on your turn, choose a kind of counter at random that this creature doesn't have on it from among flying, first strike, deathtouch, hexproof, lifelink, menace, reach, trample, vigilance, and +1/+1. Put a counter of that kind on this creature.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, *randomCounterKind().toTypedArray()),
    )

    private fun randomCounterKind(): List<Step> {
        val kinds = listOf("flying" to Keyword.Flying, "first strike" to Keyword.FirstStrike, "deathtouch" to Keyword.Deathtouch,
            "hexproof" to Keyword.Hexproof, "lifelink" to Keyword.Lifelink, "menace" to Keyword.Menace, "reach" to Keyword.Reach,
            "trample" to Keyword.Trample, "vigilance" to Keyword.Vigilance).map { (name, keyword) -> name to CounterKind.Keyword(keyword) } + ("+1/+1" to p1p1)
        val available = kinds.map { (_, kind) -> Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(kind, 1))) }
        return listOf(Step.Choose(Choice.Option(kinds.map { it.first }, available), bind = "kind", chooser = Players.You, atRandom = true)) +
            kinds.map { (name, kind) -> ifThen(Condition.Chose("kind", name), counters(Objects.Self, 1, kind)) }
    }

    private fun entersWithChoiceOf(first: String, firstKind: CounterKind, second: String, secondKind: CounterKind) =
        static(Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Option(listOf(first, second)), bind = "counter", chooser = Players.You),
            Step.If(Condition.Chose("counter", first), then = listOf(Step.Modify(Modification.EntersWithCounters(firstKind, n(1)))),
                otherwise = listOf(Step.Modify(Modification.EntersWithCounters(secondKind, n(1))))),
        )))))

    // CR 614.1c, 614.12 (the choice is made as the replacement applies, however it enters), 122.1b
    @Test
    fun spurNipper() = card(
        name = "Spur Nipper",
        cost = "{1}{B}",
        type = "Creature — Beast",
        pt = "2/1",
        text = "This creature enters with your choice of a deathtouch counter or a lifelink counter on it.",
    ) parsesTo abilities(
        entersWithChoiceOf("a deathtouch counter", CounterKind.Keyword(Keyword.Deathtouch), "a lifelink counter", CounterKind.Keyword(Keyword.Lifelink)),
    )

    // CR 614.1c, 614.12, 122.1b, 702.111b (menace)
    @Test
    fun savageTigorilla() = card(
        name = "Savage Tigorilla",
        cost = "{3}{R}",
        type = "Creature — Cat Ape",
        pt = "4/3",
        text = "This creature enters with your choice of a trample counter or a menace counter on it. (A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        entersWithChoiceOf("a trample counter", CounterKind.Keyword(Keyword.Trample), "a menace counter", CounterKind.Keyword(Keyword.Menace)),
    )

    // CR 603.4 (intervening if: no opponent controls a permanent with a bounty counter), 122.1, 603.10a (dies: as it last existed)
    @Test
    fun varkisBaneOfBeasts() {
        val bounty = CounterKind.Named("bounty")
        card(
            name = "Varkis, Bane of Beasts",
            cost = "{B}{G}",
            type = "Legendary Creature — Human Rogue",
            pt = "1/3",
            text = """
                Deathtouch
                At the beginning of your upkeep, if your opponents control no permanents with bounty counters on them, put a bounty counter on target creature or planeswalker an opponent controls.
                Whenever a permanent an opponent controls with a bounty counter on it dies, you gain 3 life and draw a card.
            """,
        ) parsesTo abilities(
            Keyword.Deathtouch,
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), counters(target("permanent"), 1, bounty),
                targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents))),
                interveningIf = Condition.Not(Condition.Exists(and(permanentFilter, ObjectFilter.HasCounter(bounty, 1), opponents), atLeast = 1))),
            triggered(on(EventPattern.ZoneChange(and(permanentFilter, opponents, ObjectFilter.HasCounter(bounty, 1)), from = Zone.Battlefield, to = Zone.Graveyard)),
                gainLife(3), draw(1)),
        )
    }
}
