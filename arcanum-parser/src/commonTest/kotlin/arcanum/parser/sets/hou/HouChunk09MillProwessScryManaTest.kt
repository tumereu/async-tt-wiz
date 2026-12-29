package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunk 09: mill, prowess and scry, a God that raises creature cards as Zombies and comes back when it dies, and lands and a
 * creature with mana abilities: the Deserts that cost life for a color and sacrifice a Desert, and a Desert that becomes a creature. */
class HouChunk09MillProwessScryManaTest {
    /** "{T}, Pay 1 life: Add {color}." (CR 119.4: the life is part of the cost; still a mana ability, CR 605.1a) */
    private fun payLifeFor(color: String) = activated(cost(tap, CostPart.PayLife(n(1))), add(ManaKind.Fixed(arcanum.api.ManaCost.parse(color)!!)))
    /** "Sacrifice a Desert": any Desert you control, this one included (CR 701.21a) */
    private val sacrificeADesert = sacrificeA(sub("Desert"))
    private fun removeA(counter: String) = CostPart.RemoveCounters(CounterKind.Named(counter), n(1), CostObjects.Self)

    // ---- Mill

    // CR 701.17a, 602.1a (the discard is part of the cost)
    @Test
    fun seerOfTheLastTomorrow() = card(
        name = "Prophet of the Final Dawn",
        cost = "{2}{U}",
        type = "Creature — Snake Cleric",
        pt = "1/4",
        text = "{U}, {T}, Discard a card: Target player mills three cards.",
    ) parsesTo abilities(
        activated(cost(mana("{U}"), tap, discardACard), mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 119.4, 605.1a, 701.21a, 701.17a
    @Test
    fun ipnuRivulet() = card(
        name = "Saltmirror Rivulet",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add {U}.
            {1}{U}, {T}, Sacrifice a Desert: Target player mills four cards. (They put the top four cards of their library into their graveyard.)
        """,
    ) parsesTo abilities(
        tapForColorless,
        payLifeFor("{U}"),
        activated(cost(mana("{1}{U}"), tap, sacrificeADesert), mill(4, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // ---- Prowess

    // CR 702.108a; the target is mandatory, the move optional (CR 603.5, 603.3d)
    @Test
    fun bloodwaterEntity() = card(
        name = "Emberwater Elemental",
        cost = "{1}{U}{R}",
        type = "Creature — Elemental",
        pt = "2/2",
        text = """
            Flying
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            When this creature enters, you may put target instant or sorcery card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Prowess,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Library, position = 0)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 702.108a, 611.3a (first strike only while it attacks)
    @Test
    fun thornedMoloch() = card(
        name = "Spinebacked Skink",
        cost = "{2}{R}",
        type = "Creature — Lizard",
        pt = "2/2",
        text = """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            This creature has first strike as long as it's attacking.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        static(has(Keyword.FirstStrike), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // ---- Scry

    // CR 701.6a, 608.2h (the spell as it was on the stack), 701.22a
    @Test
    fun jacesDefeat() = card(
        name = "Tolvane's Undoing",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target blue spell. If it was a Jace planeswalker spell, scry 2.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            ifThen(Condition.ObjectMatches(target("spell"), and(sub("Jace"), planeswalker)), scry(2)),
            targets = listOf(slot("spell", and(ObjectFilter.OfColor(ColorRef.Literal(Color.Blue)), spellFilter))),
        ),
    )

    // CR 205.1b (an enchantment still), 611.2a, 613.4b, 701.22a
    @Test
    fun riddleform() = card(
        name = "Conundrum Shape",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            Whenever you cast a noncreature spell, you may have this enchantment become a 3/3 Sphinx creature with flying in addition to its other types until end of turn.
            {2}{U}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), Step.May(listOf(becomes("Sphinx", 3, 3, has(Keyword.Flying))), player = Players.You)),
        activated(cost(mana("{2}{U}")), scry(1)),
    )

    // CR 701.22a, 701.20a, 202.3 (the revealed card's mana value)
    @Test
    fun sifterWurm() = card(
        name = "Dunesifter Wurm",
        cost = "{5}{G}{G}",
        type = "Creature — Wurm",
        pt = "7/7",
        text = """
            Trample
            When this creature enters, scry 3, then reveal the top card of your library. You gain life equal to that card's mana value.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, scry(3), doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single)))),
    )

    // CR 614.1c, 122.1, 602.1a (the counter is part of the cost)
    @Test
    fun sunsetPyramid() = card(
        name = "Duskfall Ziggurat",
        cost = "{2}",
        type = "Artifact",
        text = """
            This artifact enters with three brick counters on it.
            {2}, {T}, Remove a brick counter from this artifact: Draw a card.
            {2}, {T}: Scry 1.
        """,
    ) parsesTo abilities(
        entersWith(CounterKind.Named("brick"), n(3)),
        activated(cost(mana("{2}"), tap, removeA("brick")), draw(1)),
        activated(cost(mana("{2}"), tap), scry(1)),
    )

    // CR 107.3i (one X), 707.9b (the exceptions are copiable; "a 4/4 black Zombie" replaces its colors and creature types, CR 205.1a), 603.7c
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun theScarabGod() = card(
        name = "The Locust Sovereign",
        cost = "{3}{U}{B}",
        type = "Legendary Creature — God",
        pt = "5/5",
        text = """
            At the beginning of your upkeep, each opponent loses X life and you scry X, where X is the number of Zombies you control.
            {2}{U}{B}: Exile target creature card from a graveyard. Create a token that's a copy of it, except it's a 4/4 black Zombie.
            When The Locust Sovereign dies, return it to its owner's hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Bind(Objects.Each(and(sub("Zombie"), you)), "counted"),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Count(Objects.Bound("counted")))),
            doing(Effect.Scry(Players.You, Value.Count(Objects.Bound("counted"))))),
        activated(cost(mana("{2}{U}{B}")),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            create(TokenSpec.CopyOf(Objects.Bound("exiled"), except = listOf(
                CopyException.PowerToughness(4, 4),
                CopyException.Colors(listOf(ColorRef.Literal(Color.Black))),
                CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie"))), replaceSubtypes = true),
            ))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
        triggered(diesSelf,
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(move(Objects.Bound("sacrificed"), Zone.Hand)))))),
    )

    // ---- Mana

    // CR 605.1a (no target: the whole ability is a mana ability, the life included), 608.2c
    @Test
    fun avidReclaimer() = card(
        name = "Eager Renewer",
        cost = "{2}{G}",
        type = "Creature — Human Druid",
        pt = "2/2",
        text = "{T}: Add {G} or {U}. If you control a Nissa planeswalker, you gain 2 life.",
    ) parsesTo abilities(
        activated(cost(tap),
            add(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(Color.Green), ColorRef.Literal(Color.Blue)))),
            ifThen(Condition.Exists(and(sub("Nissa"), planeswalker, you), atLeast = 1), gainLife(2))),
    )

    // CR 603.6c
    @Test
    fun dunesOfTheDead() = card(
        name = "Barrow Dunes",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            When this land is put into a graveyard from the battlefield, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(tapForColorless, triggered(diesSelf, create(creatureToken("Zombie", listOf(Color.Black), 2, 2))))

    // CR 602.5d
    @Test
    fun hashepOasis() = card(
        name = "Verdant Dune Oasis",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add {G}.
            {1}{G}{G}, {T}, Sacrifice a Desert: Target creature gets +3/+3 until end of turn. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        payLifeFor("{G}"),
        activated(cost(mana("{1}{G}{G}"), tap, sacrificeADesert), pump(target("creature"), 3, 3), targets = listOf(slot("creature", creature)),
            rules = asSorcery),
    )

    // CR 205.1b (it's still a land), 613.4b, 602.1a
    @Test
    fun hostileDesert() = card(
        name = "Vengeful Desert",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {2}, Exile a land card from your graveyard: This land becomes a 3/4 Elemental creature until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), CostPart.Exile(CostObjects.Choose(land, count = n(1)), from = Zone.Graveyard)), becomes("Elemental", 3, 4)),
    )

    // CR 122.1a, 602.5d
    @Test
    fun ifnirDeadlands() = card(
        name = "Bleakwind Deadlands",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add {B}.
            {2}{B}{B}, {T}, Sacrifice a Desert: Put two -1/-1 counters on target creature an opponent controls. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        payLifeFor("{B}"),
        activated(cost(mana("{2}{B}{B}"), tap, sacrificeADesert), counters(target("creature"), 2, m1m1),
            targets = listOf(slot("creature", creatureOpponentControls)), rules = asSorcery),
    )

    // CR 120.1 (this land is the damage's source)
    @Test
    fun ramunapRuins() = card(
        name = "Emberfall Ruins",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add {R}.
            {2}{R}{R}, {T}, Sacrifice a Desert: This land deals 2 damage to each opponent.
        """,
    ) parsesTo abilities(
        tapForColorless,
        payLifeFor("{R}"),
        activated(cost(mana("{2}{R}{R}"), tap, sacrificeADesert), damage(2, eachOpponent)),
    )

    // CR 404.1 (every player's graveyard)
    @Test
    fun scavengerGrounds() = card(
        name = "Carrion Flats",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice a Desert: Exile all graveyards.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap, sacrificeADesert), move(Objects.Each(inZone(Zone.Graveyard)), Zone.Exile)),
    )

    // CR 611.2c, 602.5d
    @Test
    fun shefetDunes() = card(
        name = "Alabaster Dunes",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Pay 1 life: Add {W}.
            {2}{W}{W}, {T}, Sacrifice a Desert: Creatures you control get +1/+1 until end of turn. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        payLifeFor("{W}"),
        activated(cost(mana("{2}{W}{W}"), tap, sacrificeADesert), pump(Objects.Each(creatureYouControl), 1, 1), rules = asSorcery),
    )

    // CR 605.1a, 106.1b
    @Test
    fun survivorsEncampment() = card(
        name = "Refugees' Bivouac",
        cost = null,
        type = "Land — Desert",
        text = """
            {T}: Add {C}.
            {T}, Tap an untapped creature you control: Add one mana of any color.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))), add(ManaKind.Choose(n(1)))),
    )

    /** "This permanent becomes a [p]/[t] [subtype] creature [with …] until end of turn", keeping its other types (CR 205.1b). */
    private fun becomes(subtype: String, p: Int, t: Int, vararg also: Mechanic): Step = doing(Effect.ApplyMechanics(
        listOf(Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype(subtype)))),
            Mechanic.SetPowerToughness(n(p), n(t))) + also,
        Affected.Objects(Objects.Self), Duration.EndOfTurn))
}
