package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import arcanum.parser.sets.fdn.addEither
import kotlin.test.Test

/** The M21 cards with scry, add-mana wordings and additional costs (chunk 10). The invented names carry the oracle text of the real cards. */
class M21Chunk10ScryManaAdditionalCostTest {
    private val pageCounter = CounterKind.Named("page")
    private val instantOrSorcery = or(instant, sorcery)
    private fun eachOpponentSacrifices(filter: ObjectFilter) = Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
        Step.Choose(Choice.Objects(and(filter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
            bind = "sacrificed", chooser = Players.Bound("opponent")),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)

    // CR 701.22a (scry), 118.3 (a cost that adds counters), 603.8 (state trigger), 400.7
    @Test
    fun mazemindPrimer() = card(name = "Mazemind Primer", cost = "{2}", type = "Artifact — Book",
        text = """
            {T}, Put a page counter on this artifact: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {2}, {T}, Put a page counter on this artifact: Draw a card.
            When there are four or more page counters on this artifact, exile it. If you do, you gain 4 life.
        """) parsesTo abilities(
        activated(cost(tap, CostPart.PutCounters(pageCounter, n(1), CostObjects.Self)), scry(1)),
        activated(cost(mana("{2}"), tap, CostPart.PutCounters(pageCounter, n(1), CostObjects.Self)), draw(1)),
        Ability.Triggered(
            Trigger.State(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(pageCounter, atLeast = 4))),
            Instructions(steps = listOf(
                doing(Effect.Move(Objects.Self, Destination(Zone.Exile), postBind = "exiled")),
                Step.If(Condition.Compare(Value.Count(Objects.Bound("exiled")), Comparison.AtLeast, n(1)), then = listOf(gainLife(4))),
            )),
        ),
    )

    // CR 701.22a, 608.2c: two sentences of one spell
    @Test
    fun opticGambit() = card(name = "Optic Gambit", cost = "{U}", type = "Instant",
        text = """
            Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            Draw a card.
        """) parsesTo abilities(spell(scry(1), draw(1)))

    // CR 205.1b (becomes a creature in addition to its types), 613.1d, 611.2a (until end of turn), 701.22a
    @Test
    fun riddlecast() = card(name = "Riddlecast", cost = "{1}{U}", type = "Enchantment",
        text = """
            Whenever you cast a noncreature spell, you may have this enchantment become a 3/3 Sphinx creature with flying in addition to its other types until end of turn.
            {2}{U}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """) parsesTo abilities(
        triggered(youCast(noncreatureSpell),
            Step.May(listOf(doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Sphinx")))),
                Mechanic.SetPowerToughness(n(3), n(3)),
                Mechanic.GainAbilities(listOf(Keyword.Flying))),
                Affected.Objects(Objects.Self), Duration.EndOfTurn))), player = Players.You)),
        activated(cost(mana("{2}{U}")), scry(1)),
    )

    // CR 614.1c (enters tapped), 603.6a, 701.22a, 106.1 (one color of the two)
    private fun temple(name: String, a: String, b: String) = card(name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {$a} or {$b}.
        """) parsesTo abilities(entersTapped, triggered(entersSelf, scry(1)), addEither(a, b))

    @Test fun templeOfCognition() = temple("Temple of Cognition", "U", "R")
    @Test fun templeOfRot() = temple("Temple of Rot", "B", "G")
    @Test fun templeOfReverie() = temple("Temple of Reverie", "G", "U")
    @Test fun templeOfStillness() = temple("Temple of Stillness", "W", "B")
    @Test fun templeOfValor() = temple("Temple of Valor", "R", "W")

    // CR 701.22a (scry 3), 701.20a (reveal), 608.2c (a condition on the revealed card)
    @Test
    fun traceForward() = card(name = "Trace Forward", cost = "{1}{G}", type = "Sorcery",
        text = "Scry 3, then reveal the top card of your library. If it's a creature or land card, draw a card. (To scry 3, look at the top three cards of your library, then put any number of them on the bottom and the rest on top in any order.)") parsesTo abilities(
        spell(scry(3), doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            Step.If(Condition.ObjectMatches(Objects.Bound("revealed"), or(creature, land)), then = listOf(draw(1)))),
    )

    // CR 106.1 (colorless mana), 602.1, 122.1 (counters), 205.3 (creature types)
    @Test
    fun beastHaven() = card(name = "Beast Haven", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: Put a +1/+1 counter on target Bird, Cat, Dog, Goat, Ox, or Snake.
        """) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap), counters(target("permanent"), n(1)),
            targets = listOf(slot("permanent", or(sub("Bird"), sub("Cat"), sub("Dog"), sub("Goat"), sub("Ox"), sub("Snake"))))),
    )

    // CR 106.1b (mana of one color), 505.1a (the first main phase), 603.2, 208.1 (count of Shrines)
    @Test
    fun sanctumOfRichFields() = card(name = "Sanctum of Rich Fields", cost = "{2}{G}", type = "Legendary Enchantment — Shrine",
        text = "At the beginning of your first main phase, add X mana of any one color, where X is the number of Shrines you control.") parsesTo abilities(
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(count(and(sub("Shrine"), you)))), Players.You))),
    )

    // CR 106.6 (mana with a spending restriction)
    @Test
    fun mermaidArcanist() = card(name = "Mer Tutor", cost = "{1}{U}", type = "Creature — Merfolk Wizard", pt = "1/3",
        text = "{T}: Add {C}. Spend this mana only to cast an instant or sorcery spell.") parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!),
            restriction = and(spellFilter, instantOrSorcery)), Players.You))),
    )

    // CR 118.8 (an additional cost: sacrifice), 702.9 (flying), 702.19 (trample), 701.21 (sacrifice), 603.6a
    @Test
    fun gorerender() = card(name = "Gorerender", cost = "{4}{B}{B}", type = "Creature — Demon", pt = "5/5",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Flying
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            When this creature enters, each opponent sacrifices a creature.
        """) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)),
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf, eachOpponentSacrifices(creature)),
    )

    // CR 118.8, 701.9 (discard)
    @Test
    fun thrillOfWonder() = card(name = "Thrill of Wonder", cost = "{1}{R}", type = "Instant",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """) parsesTo abilities(Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(discardACard))), affects = Affected.Objects(Objects.Self)), spell(draw(2)))

    // CR 118.8, 701.21 (sacrifice)
    @Test
    fun villageMending() = card(name = "Village Mending", cost = "{B}", type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw two cards.
        """) parsesTo abilities(Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)), spell(draw(2)))
}
