package arcanum.parser.sets.iko

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 07: cycling, part 2. Invented names, the real cards' oracle text. */
class IkoChunk07CyclingTest {
    private val foreshadow = CounterKind.Named("foreshadow")

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun emberwildTrineGrotto() = card(
        name = "Emberwild Trine Grotto", cost = null, type = "Land — Forest Island Mountain",
        text = """
            ({T}: Add {G}, {U}, or {R}.)
            This land enters tapped.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(entersTapped, cycling("{3}"))

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun skyreachTrineGrotto() = card(
        name = "Skyreach Trine Grotto", cost = null, type = "Land — Island Mountain Plains",
        text = """
            ({T}: Add {U}, {R}, or {W}.)
            This land enters tapped.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(entersTapped, cycling("{3}"))

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun gravemoorTrineGrotto() = card(
        name = "Gravemoor Trine Grotto", cost = null, type = "Land — Mountain Plains Swamp",
        text = """
            ({T}: Add {R}, {W}, or {B}.)
            This land enters tapped.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(entersTapped, cycling("{3}"))

    // CR 305.6, 614.1c, 702.29a
    @Test
    fun mistvaleTrineGrotto() = card(
        name = "Mistvale Trine Grotto", cost = null, type = "Land — Swamp Forest Island",
        text = """
            ({T}: Add {B}, {G}, or {U}.)
            This land enters tapped.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(entersTapped, cycling("{3}"))

    // CR 106.1, 605.1a
    @Test
    fun skyfirePrism() = card(
        name = "Skyfire Prism", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {U}, {R}, or {W}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(tapForOneOf(Color.Blue, Color.Red, Color.White), cycling("{2}"))

    // CR 106.1, 605.1a
    @Test
    fun emberbonePrism() = card(
        name = "Emberbone Prism", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {R}, {W}, or {B}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(tapForOneOf(Color.Red, Color.White, Color.Black), cycling("{2}"))

    // CR 106.1, 605.1a
    @Test
    fun mirewoodPrism() = card(
        name = "Mirewood Prism", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add {B}, {G}, or {U}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(tapForOneOf(Color.Black, Color.Green, Color.Blue), cycling("{2}"))

    // CR 702.29a, 122.1: a counter of a name; CR 118.1: removing counters is a cost
    @Test
    fun gloomtideOmen() = card(
        name = "Gloomtide Omen", cost = "{1}{U}", type = "Enchantment",
        text = """
            Whenever you draw a card, put a foreshadow counter on this enchantment.
            Remove eight foreshadow counters from this enchantment: Create an 8/8 blue Kraken creature token.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), counters(Objects.Self, 1, foreshadow)),
        activated(cost(CostPart.RemoveCounters(foreshadow, amount = n(8), from = arcanum.api.CostObjects.Self)),
            create(creatureToken("Kraken", listOf(Color.Blue), 8, 8))),
        cycling("{2}"),
    )

    // CR 702.4a (double strike), 611.2a
    @Test
    fun rendingTalons() = card(
        name = "Rending Talons", cost = "{1}{R}", type = "Instant",
        text = """
            Target creature gains double strike until end of turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.DoubleStrike), targets = listOf(slot("creature", creature))),
        cycling("{2}"),
    )

    // CR 603.2, 603.5 (an optional trigger, a may-draw)
    @Test
    fun scoutingCharter() = card(
        name = "Scouting Charter", cost = "{2}{U}{U}", type = "Enchantment",
        text = """
            Whenever a creature you control deals combat damage to a player, you may draw a card.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(draw(1)), Players.You)),
        cycling("{2}"),
    )

    // CR 202.3 (mana value of a spell), 107.3 (X), 702.29c (cycle trigger), 111.1
    @Test
    fun maelstromHunter() = card(
        name = "Maelstrom Hunter", cost = "{5}{U}", type = "Enchantment",
        text = """
            Whenever you cast a noncreature spell, create an X/X blue Shark creature token with flying, where X is that spell's mana value.
            Cycling {X}{1}{U} ({X}{1}{U}, Discard this card: Draw a card.)
            When you cycle this card, create an X/X blue Shark creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell),
            sharkToken(Value.Of(arcanum.api.NumericProperty.ManaValue, Objects.EventObject(arcanum.api.EventRole.Object), arcanum.api.Combine.Single))),
        cycling("{X}{1}{U}"),
        triggered(youCycleThis, sharkToken(Value.EventX)),
    )

    // CR 700.2 (modes), 702.29a
    @Test
    fun tornRigging() = card(
        name = "Torn Rigging", cost = "{1}{R}", type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Torn Rigging deals 4 damage to target creature with flying.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
        ),
        cycling("{2}"),
    )

    // CR 122.1b (a lifelink counter), 702.29c
    @Test
    fun gleamingFilly() = card(
        name = "Gleaming Filly", cost = "{2}{W}", type = "Creature — Elk Unicorn", pt = "3/3",
        text = """
            Lifelink
            Cycling {1}{W} ({1}{W}, Discard this card: Draw a card.)
            When you cycle this card, put a lifelink counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        cycling("{1}{W}"),
        triggered(youCycleThis, counters(target("creature"), 1, CounterKind.Keyword(Keyword.Lifelink)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 611.2a (-1/-1 to each creature opponents control, until end of turn)
    @Test
    fun chokingHaze() = card(
        name = "Choking Haze", cost = "{2}{B}", type = "Instant",
        text = """
            Creatures your opponents control get -1/-1 until end of turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(untilEndOfTurn(Objects.Each(creatureOpponentControls), pt(-1, -1))),
        cycling("{2}"),
    )

    // CR 122.1b (a trample counter), 702.29c
    @Test
    fun tremorfallRex() = card(
        name = "Tremorfall Rex", cost = "{7}{G}{G}", type = "Creature — Dinosaur Beast", pt = "11/11",
        text = """
            Trample
            Cycling {1}{G} ({1}{G}, Discard this card: Draw a card.)
            When you cycle this card, put a trample counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        cycling("{1}{G}"),
        triggered(youCycleThis, counters(target("creature"), 1, CounterKind.Keyword(Keyword.Trample)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.29c: "another card for the first time each turn" counts only the first cycling of another card in a turn; CR 603.2
    @Test
    fun braveLifeguard() = card(
        name = "Brave Lifeguard", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "3/1",
        text = """
            Whenever you cycle another card for the first time each turn, create a 1/1 white Human Soldier creature token.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cycle(another, PlayerFilter.You)), nthThisTurn = 1), create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
        cycling("{2}"),
    )

    // CR 122.1b (a deathtouch counter), 702.29c
    @Test
    fun abyssCaller() = card(
        name = "Abyss Caller", cost = "{6}{B}{B}", type = "Creature — Nightmare Horror", pt = "8/8",
        text = """
            Deathtouch
            Cycling {2}{B} ({2}{B}, Discard this card: Draw a card.)
            When you cycle this card, put a deathtouch counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        cycling("{2}{B}"),
        triggered(youCycleThis, counters(target("creature"), 1, CounterKind.Keyword(Keyword.Deathtouch)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2c ("instead" replaces the pump when the target is blocking), 122.1 (counters)
    @Test
    fun packhunterResolve() = card(
        name = "Packhunter Resolve", cost = "{1}{W}", type = "Instant",
        text = """
            Target creature gets +2/+2 until end of turn. If it's blocking, instead put two +1/+1 counters on it.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.HasStatus(arcanum.api.Status.Blocking)),
                counters(target("creature"), 2),
                otherwise = listOf(pump(target("creature"), 2, 2))),
            targets = listOf(slot("creature", creature)),
        ),
        cycling("{2}"),
    )

    private fun sharkToken(x: Value): Step = Step.Do(arcanum.api.Effect.CreateToken(
        arcanum.api.TokenSpec.Defined(arcanum.api.FaceDefinition("Shark Token", colorIndicator = listOf(Color.Blue),
            types = listOf(arcanum.api.CardType.Creature), subtypes = listOf(arcanum.api.Subtype("Shark")),
            power = arcanum.api.PrintedNumber.X, toughness = arcanum.api.PrintedNumber.X, abilities = listOf(Keyword.Flying)),
            power = x, toughness = x), n(1), Players.You))
}
