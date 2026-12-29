package arcanum.parser.sets.iko

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** IKO chunk 06a: an attack trigger's "if it doesn't have", odd or even mana values (exile, protection), a planeswalker's exiled cards that
 * may be cast while you control a Lukka, reveal until a greater mana value, damage from each creature to each opponent, a count of cycling
 * cards, base power and toughness of a target, lethal damage by power, more blockers for creatures with menace. */
class IkoChunk06aEffectsTest {
    private val firstStrike = ObjectFilter.HasKeyword(Keyword.FirstStrike)
    private val odd = Condition.Odd(Value.Of(NumericProperty.ManaValue, Objects.Tested, Combine.Single))

    /** "with mana value of the chosen quality": [chosen] reads the choice "odd" or "even" (made now or remembered as it entered). */
    private fun ofChosenQuality(chosen: (String) -> Condition) = ObjectFilter.Where(Condition.Or(listOf(
        Condition.And(listOf(chosen("odd"), odd)),
        Condition.And(listOf(chosen("even"), Condition.Not(odd))))))

    // CR 603.4 (intervening "if", checked as it triggers and resolves), 122.1b (a first strike counter), 702.4 (double strike)
    @Test
    fun surgingStomper() = card(
        name = "Surging Stomper",
        cost = "{3}{R}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Whenever this creature attacks, if it doesn't have first strike, put a first strike counter on it.
            Whenever this creature attacks, if it has first strike, it gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, counters(Objects.Self, 1, CounterKind.Keyword(Keyword.FirstStrike)),
            interveningIf = Condition.Not(Condition.ObjectMatches(Objects.Self, firstStrike))),
        triggered(attacksSelf, gains(Objects.Self, Keyword.DoubleStrike), interveningIf = Condition.ObjectMatches(Objects.Self, firstStrike)),
    )

    // CR 700.2 (choose as it resolves), 406.2 (exile), zero is even
    @Test
    fun parityPurge() = card(
        name = "Parity Purge",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Choose odd or even. Exile each creature with mana value of the chosen quality. (Zero is even.)",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Option(listOf("odd", "even")), bind = "quality", chooser = Players.You),
            move(Objects.Each(and(creature, ofChosenQuality { Condition.Chose("quality", it) })), Zone.Exile),
        ),
    )

    // CR 606.4; +1: the exiled cards' permission to cast from exile, while you control a Lukka (CR 113.6f, 611.2b); −2: CR 701.20 (reveal
    // until), the exiled creature's mana value as it last existed (CR 608.2h); −7: every creature deals its damage at once (CR 120.3, 608.2f)
    @Test
    fun tobbinCopperhideExile() = card(
        name = "Tobbin, Copperhide Exile",
        cost = "{3}{R}{R}",
        type = "Legendary Planeswalker — Lukka",
        loyalty = "5",
        text = """
            [+1]: Exile the top three cards of your library. Creature cards exiled this way gain "You may cast this card from exile as long as you control a Lukka planeswalker."
            [−2]: Exile target creature you control, then reveal cards from the top of your library until you reveal a creature card with greater mana value. Put that card onto the battlefield and the rest on the bottom of your library in a random order.
            [−7]: Each creature you control deals damage equal to its power to each opponent.
        """,
    ) parsesTo abilities(
        loyalty(1,
            move(Objects.LibraryCards(Players.You, n(3), fromTop = true), Zone.Exile, postBind = "exiled").thisWay(),
            Step.Do(Effect.ApplyMechanics(
                listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You,
                    condition = Condition.Exists(and(sub("Lukka"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1))),
                Affected.Objects(Objects.Where(Objects.Bound("exiled"), creature)),
                Duration.Indefinitely,
            )),
        ),
        loyalty(-2,
            move(target("creature"), Zone.Exile),
            Step.Do(Effect.RevealUntil(
                and(creature, ObjectFilter.ManaValue(Comparison.Greater, Value.Of(NumericProperty.ManaValue, target("creature"), Combine.Single))),
                Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest",
            )),
            move(Objects.Bound("found"), Zone.Battlefield),
            Step.Do(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
        loyalty(-7,
            Step.ForEach(Each.Objects(Objects.Each(creatureYouControl)), bind = "source", together = true, steps = listOf(
                damage(power(Objects.Bound("source")), eachOpponent, source = Objects.Bound("source")),
            )),
        ),
    )

    // CR 107.3c (X defined by the text), 702.29 (a cycling ability, typecycling too)
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun apexGlare() = card(
        name = "Apex Glare",
        cost = "{2}{R}{W}",
        type = "Instant",
        text = "Apex Glare deals X damage to any target and you gain X life, where X is the number of cards with a cycling ability in your graveyard.",
    ) parsesTo abilities(
        spell(
            Step.Bind(Objects.Each(inYourGraveyard(cardFilter, kw(Keyword.Cycling.Kind))), "counted"),
            damage(Value.Count(Objects.Where(Objects.Bound("counted"), ObjectFilter.Category(ObjectCategory.Card))), toAny),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Where(Objects.Bound("counted"), ObjectFilter.Category(ObjectCategory.Card))))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 614.12 (chosen as it enters), 607.2a, 702.16a (protection from a quality: mana values, zero is even)
    @Test
    fun cinderstepWayfarer() = card(
        name = "Cinderstep Wayfarer",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "3/3",
        text = """
            As this creature enters, choose odd or even. (Zero is even.)
            This creature has protection from each mana value of the chosen quality.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Option(listOf("odd", "even")), bind = "quality", chooser = Players.You, remember = true)))))),
        static(has(Keyword.Protection(ofChosenQuality { Condition.RememberedOption("quality", it) }))),
    )

    // CR 603.3d (targeted as it triggers), 613.4b (base power and toughness, layer 7b), 608.2h (this creature's numbers as it resolves)
    @Test
    fun gleefulUrsine() = card(
        name = "Gleeful Ursine",
        cost = "{3}{G}",
        type = "Creature — Wolf Bear",
        pt = "4/4",
        text = "Whenever this creature attacks, you may have the base power and toughness of target Human you control become equal to this creature's power and toughness until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.May(listOf(untilEndOfTurn(target("Human"), Mechanic.SetPowerToughness(power(Objects.Self), toughness(Objects.Self)))), player = Players.You),
            targets = listOf(slot("Human", and(sub("Human"), you)))),
    )

    // CR 704.5g, 120.6 (lethal damage), 702.19b (trample's lethal assignment)
    @Test
    fun krovathMightUnbound() = card(
        name = "Krovath, Might Unbound",
        cost = "{3}{R}{G}",
        type = "Legendary Creature — Dinosaur",
        pt = "7/3",
        text = """
            Trample
            Lethal damage dealt to creatures you control is determined by their power rather than their toughness.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.LethalDamageByPower, affects = Objects.Each(creatureYouControl)),
    )

    // CR 509.1b (a blocking restriction), 702.111b (menace)
    @Test
    fun droningPackbinder() = card(
        name = "Droning Packbinder",
        cost = "{1}{B/R}{B/R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Menace
            Each creature you control with menace can't be blocked except by three or more creatures.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        static(Mechanic.MinimumBlockers(3), affects = Objects.Each(and(creature, you, kw(Keyword.Menace)))),
    )
}
