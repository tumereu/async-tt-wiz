package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 01: cycling, part 1. Invented names, the real cards' oracle text. */
class IkoChunk01CyclingTest {
    // CR 701.20a, 400.7: the opponent reveals their hand; you choose one nonland card from their graveyard or the revealed hand and exile it
    @Test
    fun recallSeep() = card(
        name = "Recall Seep",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent reveals their hand. You choose a nonland card from that player's graveyard or hand and exile it.
            Cycling {1} ({1}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(
                Choice.Objects(
                    nonland, n(1), n(1),
                    from = Objects.Union(listOf(
                        Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))),
                        Objects.Bound("revealed"),
                    )),
                ),
                bind = "chosen",
                chooser = Players.You,
            ),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetOpponent),
        ),
        cycling("{1}"),
    )

    // CR 115.3: "other target creature" isn't the first target; CR 509.1c: it blocks the first target if able
    @Test
    fun titanicStride() = card(
        name = "Titanic Stride",
        cost = "{4}{G}",
        type = "Sorcery",
        text = """
            Target creature gets +7/+7 until end of turn. Up to one other target creature blocks it this turn if able.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 7, 7),
            untilEndOfTurn(target("other creature"), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))),
            targets = listOf(
                slot("creature", creature),
                TargetSlot("other creature", TargetKind.Objects(creature), min = n(0), max = n(1), distinctFrom = listOf("creature")),
            ),
        ),
        cycling("{2}"),
    )

    // CR 702.29f: a card with typecycling has a cycling ability too; CR 400.7: "that card" is the exiled card
    @Test
    fun rummagingSalamander() = card(
        name = "Rummaging Salamander",
        cost = "{4}{R}",
        type = "Creature — Lizard",
        pt = "4/4",
        text = """
            When this creature enters, exile target card with a cycling ability from your graveyard. Until the end of your next turn, you may play that card.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), arcanum.api.Affected.Objects(Objects.Bound("exiled")),
                Duration.UntilEndOfYourNextTurn)),
            targets = listOf(slot("card", inYourGraveyard(cardFilter, kw(Keyword.Cycling.Kind))))),
        cycling("{2}"),
    )

    // CR 122.1b: a first strike counter is a keyword counter; CR 702.29c
    @Test
    fun havenCrusher() = card(
        name = "Haven Crusher",
        cost = "{4}{R}{R}",
        type = "Creature — Rhino Beast",
        pt = "6/4",
        text = """
            First strike
            Cycling {2}{R} ({2}{R}, Discard this card: Draw a card.)
            When you cycle this card, put a first strike counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        cycling("{2}{R}"),
        triggered(youCycleThis, counters(target("creature"), 1, CounterKind.Keyword(Keyword.FirstStrike)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.29c: "it" is this card where cycling put it, moved only from the graveyard; the count of cycles includes this one
    @Test
    fun ombraxRoamingColossus() = card(
        name = "Ombrax, Roaming Colossus",
        cost = "{5}{R}{R}",
        type = "Legendary Creature — Dinosaur Turtle",
        pt = "8/8",
        text = """
            Trample, haste
            Cycling {1}{R}
            When you cycle this card, shuffle it into your library from your graveyard. If you've cycled a card named Ombrax, Roaming Colossus four or more times this game, put it onto the battlefield from your graveyard instead. (Do this before you draw.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        cycling("{1}{R}"),
        triggered(youCycleThis,
            ifThen(Condition.Compare(Value.CycledThisGame(Players.You, "Ombrax, Roaming Colossus"), Comparison.AtLeast, n(4)),
                move(Objects.Where(Objects.Self, inZone(Zone.Graveyard)), Zone.Battlefield),
                otherwise = listOf(move(Objects.Where(Objects.Self, inZone(Zone.Graveyard)), Zone.Library), shuffle))),
    )

    // CR 614.1a, 702.29a: the draw of another nonland card's cycling ability is replaced; CR 608.2h: "the cycled card" is that ability's source
    // as it last existed
    @Test
    fun erraticGale() = card(
        name = "Erratic Gale",
        cost = "{3}{R}{R}",
        type = "Enchantment",
        text = """
            If a cycling ability of another nonland card would cause you to draw a card, instead exile cards from the top of your library until you exile a card that shares a card type with the cycled card. You may cast that card without paying its mana cost. Then put the exiled cards that weren't cast this way on the bottom of your library in a random order.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(
            EventPattern.Draw(PlayerFilter.You, causedBy = ObjectFilter.AbilityOf(AbilityKind.Activated, source = and(another, nonland), keyword = Keyword.Cycling.Kind)),
            instead = Instructions(steps = listOf(
                Step.Bind(Objects.SourceOf(Objects.EventObject(EventRole.Source)), "cycled"),
                doing(Effect.RevealUntil(ObjectFilter.Shares(SharedQuality.CardType, Objects.Bound("cycled")), Players.You, n(1), reveal = true, into = Zone.Exile,
                    foundBind = "found", restBind = "rest")),
                Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
                doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), inZone(Zone.Exile)),
                    Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            )),
        )),
        cycling("{2}"),
    )

    // CR 122.1b: a flying counter; CR 702.29c
    @Test
    fun peculiarFowl() = card(
        name = "Peculiar Fowl",
        cost = "{3}{U}",
        type = "Creature — Bird",
        pt = "2/4",
        text = """
            Flying
            Cycling {2}{U} ({2}{U}, Discard this card: Draw a card.)
            When you cycle this card, put a flying counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        cycling("{2}{U}"),
        triggered(youCycleThis, counters(target("creature"), 1, CounterKind.Keyword(Keyword.Flying)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 115.1: up to three targets
    @Test
    fun wardRupture() = card(
        name = "Ward Rupture",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Exile up to three target enchantments.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(move(target("enchantments"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("enchantments", ObjectFilter.And(listOf(enchantment)), min = 0, max = 3))),
        cycling("{2}"),
    )

    // CR 702.29c: another card cycled
    @Test
    fun cinderkeepMender() = card(
        name = "Cinderkeep Mender",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            Whenever you cycle another card, you gain 1 life.
            Cycling {1} ({1}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(youCycleAnother, gainLife(1)),
        cycling("{1}"),
    )

    // CR 702.29c
    @Test
    fun cinderkeepNeedler() = card(
        name = "Cinderkeep Needler",
        cost = "{1}{R}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            Whenever you cycle another card, this creature deals 1 damage to each opponent.
            Cycling {1} ({1}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(youCycleAnother, damage(1, eachOpponent)),
        cycling("{1}"),
    )

    // CR 202.3
    @Test
    fun simpleQuarry() = card(
        name = "Simple Quarry",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            Destroy target creature with mana value 2 or less.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 2))))),
        cycling("{2}"),
    )

    // CR 702.29c, 122.1a
    @Test
    fun thrivingVixen() = card(
        name = "Thriving Vixen",
        cost = "{W}",
        type = "Creature — Fox",
        pt = "1/1",
        text = """
            Whenever you cycle another card, put a +1/+1 counter on this creature.
            Cycling {1} ({1}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(youCycleAnother, counters(Objects.Self, 1)),
        cycling("{1}"),
    )

    // CR 303.4, 613.1f: the enchanted land has the quoted ability
    @Test
    fun stompingPit() = card(
        name = "Stomping Pit",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land has "{T}: Target creature gains trample and haste until end of turn."
            Cycling {1} ({1}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        enchant(land),
        static(Mechanic.GainAbilities(listOf(activated(cost(tap), gains(target("creature"), Keyword.Trample, Keyword.Haste),
            targets = listOf(slot("creature", creature))))), affects = enchanted),
        cycling("{1}"),
    )

    // CR 509.1b
    @Test
    fun grandDunewyrm() = card(
        name = "Grand Dunewyrm",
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

    // CR 611.2c: the creatures are fixed as it resolves
    @Test
    fun hobblingNoose() = card(
        name = "Hobbling Noose",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Creatures your opponents control get -2/-0 until end of turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureOpponentControls), -2, 0)),
        cycling("{2}"),
    )

    // CR 106.1, 605.1a
    @Test
    fun indrathPrism() = card(
        name = "Indrath Prism",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {W}, {B}, or {G}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        tapForOneOf(Color.White, Color.Black, Color.Green),
        cycling("{2}"),
    )

    // CR 305.6: the basic land types give the mana ability; CR 614.1c
    @Test
    fun verdantTrineGrotto() = card(
        name = "Verdant Trine Grotto",
        cost = null,
        type = "Land — Plains Swamp Forest",
        text = """
            ({T}: Add {W}, {B}, or {G}.)
            This land enters tapped.
            Cycling {3} ({3}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        cycling("{3}"),
    )

    // CR 106.1, 605.1a
    @Test
    fun keldraPrism() = card(
        name = "Keldra Prism",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {G}, {U}, or {R}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        tapForOneOf(Color.Green, Color.Blue, Color.Red),
        cycling("{2}"),
    )
}
