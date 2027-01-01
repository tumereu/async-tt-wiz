package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk09CreateTokenTest {
    private val x: Value = Value.Announced("X")
    private val fractal = creatureToken("Fractal", listOf(Color.Green, Color.Blue), 0, 0)
    private val inkling = creatureToken("Inkling", listOf(Color.White, Color.Black), 2, 1, listOf(Keyword.Flying))
    private val spirit = creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2)
    private val elemental = creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4)
    private fun tokenWithCounters(amount: Value) = listOf(create(fractal, bind = "token"), counters(Objects.Bound("token"), amount))
    private fun createTapped(token: TokenSpec, count: Value = n(1)): Step = Step.Do(Effect.CreateToken(token, count, Players.You, tapped = true))

    // CR 603.2, 502 (each upkeep: every player's), 602.5b (once each turn), 119.4 (paying life), 701.26 (untap)
    @Test
    fun beledrosWitherbloom() = card(
        name = "Ancient Witherwyrm",
        cost = "{5}{B}{G}",
        type = "Legendary Creature — Elder Dragon",
        pt = "4/4",
        text = """
            Flying
            At the beginning of each upkeep, create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
            Pay 10 life: Untap all lands you control. Activate only once each turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), create(pest)),
        activated(cost(CostPart.PayLife(n(10))), untapIt(Objects.Each(and(land, you))), rules = anyTime.copy(perTurn = 1)),
    )

    // CR 111.4, 122.1: "each Fractal you control" includes the new token
    @Test
    fun biomathematician() = card(
        name = "Fractal Analyst",
        cost = "{1}{G}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, create a 0/0 green and blue Fractal creature token. Put a +1/+1 counter on each Fractal you control.",
    ) parsesTo abilities(
        triggered(entersSelf, create(fractal), counters(Objects.Each(and(sub("Fractal"), you)))),
    )

    // CR 107.3b (X on the stack), 608.2c (the condition is checked on resolution)
    @Test
    fun blotOutTheSky() = card(
        name = "Cloak the Heavens",
        cost = "{X}{W}{B}",
        type = "Sorcery",
        text = "Create X tapped 2/1 white and black Inkling creature tokens with flying. If X is 6 or more, destroy all noncreature, nonland permanents.",
    ) parsesTo abilities(
        spell(
            createTapped(inkling, x),
            Step.If(Condition.Compare(x, Comparison.AtLeast, n(6)), then = listOf(
                doing(Effect.Destroy(Objects.Each(and(not(creature), nonland, permanentFilter)))))),
            announced = listOf("X"),
        ),
    )

    // CR 402.1 (cards in your library)
    @Test
    fun bodyOfResearch() = card(
        name = "Corpus of Study",
        cost = "{G}{G}{G}{U}{U}{U}",
        type = "Sorcery",
        text = "Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it, where X is the number of cards in your library.",
    ) parsesTo abilities(
        spell(*tokenWithCounters(count(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))).toTypedArray()),
    )

    // CR 700.2: the second mode has no target; the third targets a player's graveyard
    @Test
    fun callousBloodmage() = card(
        name = "Cruel Sanguimage",
        cost = "{2}{B}",
        type = "Creature — Vampire Warlock",
        pt = "2/1",
        text = """
            When this creature enters, choose one —
            • Create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
            • You draw a card and you lose 1 life.
            • Exile target player's graveyard.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(create(pest)),
            mode(draw(1), loseLife(1)),
            mode(move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile),
                targets = listOf(targetPlayer)),
        ),
    )

    @Test
    fun elementalSummoning() = card(
        name = "Elemental Calling",
        cost = "{3}{U/R}{U/R}",
        type = "Sorcery — Lesson",
        text = "Create a 4/4 blue and red Elemental creature token.",
    ) parsesTo abilities(spell(create(elemental)))

    // CR 107.3b
    @Test
    fun fractalSummoning() = card(
        name = "Fractal Calling",
        cost = "{X}{G/U}{G/U}",
        type = "Sorcery — Lesson",
        text = "Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it.",
    ) parsesTo abilities(spell(*tokenWithCounters(x).toTypedArray(), announced = listOf("X")))

    // CR 602.2: the cost exiles the card from the graveyard, so it can only be activated there
    @Test
    fun illustriousHistorian() = card(
        name = "Renowned Chronicler",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "2/1",
        text = "{5}, Exile this card from your graveyard: Create a tapped 3/2 red and white Spirit creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{5}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), createTapped(spirit)),
    )

    @Test
    fun inklingSummoning() = card(
        name = "Inkling Calling",
        cost = "{1}{W/B}{W/B}",
        type = "Sorcery — Lesson",
        text = "Create a 2/1 white and black Inkling creature token with flying.",
    ) parsesTo abilities(spell(create(inkling)))

    @Test
    fun leylineInvocation() = card(
        name = "Ley Invocation Echo",
        cost = "{5}{G}",
        type = "Sorcery",
        text = "Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it, where X is the number of lands you control.",
    ) parsesTo abilities(spell(*tokenWithCounters(count(and(land, you))).toTypedArray()))

    // CR 700.2d: choose two, different modes; CR 702.12 (indestructible granted until end of turn)
    @Test
    fun loreholdCommand() = card(
        name = "Lorehold Command Variant",
        cost = "{3}{R}{W}",
        type = "Instant",
        text = """
            Choose two —
            • Create a 3/2 red and white Spirit creature token.
            • Creatures you control get +1/+0 and gain indestructible and haste until end of turn.
            • Lorehold Command Variant deals 3 damage to any target. Target player gains 3 life.
            • Sacrifice a permanent, then draw two cards.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = Modes(listOf(
            mode(create(spirit)),
            mode(untilEndOfTurn(Objects.Each(creatureYouControl), pt(1, 0), has(Keyword.Indestructible, Keyword.Haste))),
            mode(damage(3, toAny), gainLife(3, Players.Target("player")), targets = listOf(anyTarget, targetPlayer)),
            mode(Step.Choose(Choice.Objects(and(permanentFilter, you), min = n(1), max = n(1)), bind = "sacrificed", chooser = Players.You),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))), draw(2)),
        ), min = 2, max = 2, chooser = Players.You))),
    )

    // CR 400.7 (the hand size is read on resolution)
    @Test
    fun manifestationSage() = card(
        name = "Manifest Savant",
        cost = "{G/U}{G/U}{G/U}{G/U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it, where X is the number of cards in your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, *tokenWithCounters(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))).toTypedArray()),
    )

    // CR 111.2, 701.7: three different tokens at once
    // cr 64, CR 701.7a: one instruction creates them at the same time
    @Test
    fun mascotExhibition() = card(
        name = "Mascot Showcase",
        cost = "{7}",
        type = "Sorcery — Lesson",
        text = "Create a 2/1 white and black Inkling creature token with flying, a 3/2 red and white Spirit creature token, and a 4/4 blue and red Elemental creature token.",
    ) parsesTo abilities(spell(Step.Simultaneously(listOf(create(inkling), create(spirit), create(elemental)))))

    @Test
    fun pestSummoning() = card(
        name = "Pest Calling",
        cost = "{1}{B/G}{B/G}",
        type = "Sorcery — Lesson",
        text = "Create two 1/1 black and green Pest creature tokens with \"When this token dies, you gain 1 life.\"",
    ) parsesTo abilities(spell(create(pest, n(2))))

    @Test
    fun professorOfZoomancy() = card(
        name = "Doctor of Zoomancy",
        cost = "{3}{G}",
        type = "Creature — Bear Druid",
        pt = "4/3",
        text = "When this creature enters, create a 1/1 black and green Pest creature token with \"When this token dies, you gain 1 life.\"",
    ) parsesTo abilities(triggered(entersSelf, create(pest)))

    // CR 400.1 (instant and sorcery cards you own in exile and in your graveyard), 107.1 (one plus)
    @Test
    fun serpentineCurve() = card(
        name = "Winding Curve",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it, where X is one plus the total number of instant and sorcery cards you own in exile and in your graveyard.",
    ) parsesTo abilities(
        spell(*tokenWithCounters(Value.Sum(listOf(n(1), count(and(instantOrSorcery, or(inZone(Zone.Exile), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You)))))).toTypedArray()),
    )
}
