package arcanum.parser.sets.kld

import arcanum.api.ActivationRules
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 12: destroying, drawing, an exchange of control, life and prowess. */
class KldChunk12DestroyDrawTest {
    private val youControlAnArtifact: Condition = Condition.Exists(and(artifact, you), atLeast = 1)
    private val youControlThreeArtifacts: Condition = Condition.Exists(and(artifact, you), atLeast = 3)

    // CR 701.8a
    @Test
    fun spreadingVerdigris() = card(
        name = "Spreading Verdigris",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = "Destroy target artifact, enchantment, or land.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment, land)))),
    )

    @Test
    fun levelTheWorks() = card(
        name = "Level the Works",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Destroy target artifact or land.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, land)))),
    )

    // CR 202.3: the mana value limits artifacts and enchantments alike
    @Test
    fun splinterApart() = card(
        name = "Splinter Apart",
        cost = "{W}",
        type = "Sorcery",
        text = "Destroy target artifact or enchantment with mana value 4 or less.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), manaValue(Comparison.AtMost, 4))))),
    )

    // CR 602.1a
    @Test
    fun wirechewerGremlin() = card(
        name = "Wirechewer Gremlin",
        cost = "{R}",
        type = "Creature — Gremlin",
        pt = "1/1",
        text = "{2}{R}, Sacrifice this creature: Destroy target artifact.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{R}"), sacrificeSelf), destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )

    // CR 608.2c, 119.3
    @Test
    fun orderlyEnding() = card(
        name = "Orderly Ending",
        cost = "{3}{B}{B}",
        type = "Instant",
        text = "Destroy target creature. You gain 1 life for each artifact you control.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), doing(Effect.GainLife(Players.You, count(and(artifact, you)))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c, 608.2h: the condition is read after the destruction; "that creature's controller" is the target's
    @Test
    fun unsanctionedUnmaking() = card(
        name = "Unsanctioned Unmaking",
        cost = "{1}{B}{R}",
        type = "Instant",
        text = "Destroy target creature. If you control an artifact, Unsanctioned Unmaking deals 3 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            ifThen(youControlAnArtifact, damage(3, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 122.1
    @Test
    fun plateworkArbiter() = card(
        name = "Platework Arbiter",
        cost = "{3}{G}",
        type = "Creature — Elf Artificer",
        pt = "3/3",
        text = "When this creature enters, draw a card for each creature you control with a +1/+1 counter on it.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Draw(Players.You, count(and(creatureYouControl, ObjectFilter.HasCounter(p1p1, atLeast = 1)))))),
    )

    // CR 107.14
    @Test
    fun burnBrightTonight() = card(
        name = "Burn Bright Tonight",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "You draw two cards, lose 2 life, and get {E}{E} (two energy counters).",
    ) parsesTo abilities(
        spell(draw(2), loseLife(2), getEnergy(2)),
    )

    // CR 603.6a, 602.1a
    @Test
    fun wirespinnersRiddleknot() = card(
        name = "Wirespinner's Riddleknot",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, you draw a card and you lose 1 life.
            {2}{B}, Sacrifice this artifact: You draw a card and you lose 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), loseLife(1)),
        activated(cost(mana("{2}{B}"), sacrificeSelf), draw(1), loseLife(1)),
    )

    // CR 608.2c: the draw only if a card was discarded
    @Test
    fun hastewrightProdigy() = card(
        name = "Hastewright Prodigy",
        cost = "{2}{R}",
        type = "Creature — Human Artificer",
        pt = "3/2",
        text = "Whenever an artifact you control enters, you may discard a card. If you do, draw a card.",
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)),
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 608.2c
    @Test
    fun velkarrsAspiration() = card(
        name = "Velkarr's Aspiration",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Draw three cards. If you control no artifacts, discard a card.",
    ) parsesTo abilities(
        spell(draw(3), ifThen(Condition.Not(youControlAnArtifact), discard(1))),
    )

    // CR 701.12b; "you don't control" is any other player's
    @Test
    fun cannyBargain() = card(
        name = "Canny Bargain",
        cost = "{4}{U}",
        type = "Sorcery",
        text = "Exchange control of target artifact you control and target artifact or creature you don't control.",
    ) parsesTo abilities(
        spell(doing(Effect.ExchangeControl(target("artifact"), target("permanent"))),
            targets = listOf(slot("artifact", and(artifact, you)), slot("permanent", and(or(artifact, creature), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 603.4 (intervening if), 602.5b (the activation condition), 701.23a
    @Test
    fun tinkerersBazaar() = card(
        name = "Tinkerers' Bazaar",
        cost = null,
        type = "Legendary Land",
        text = """
            At the beginning of your upkeep, if you control three or more artifacts, you gain 1 life.
            {T}: Add {C}.
            {4}, {T}, Sacrifice Tinkerers' Bazaar: Search your library for an artifact card, reveal it, put it into your hand, then shuffle. Activate only if you control three or more artifacts.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), gainLife(1), interveningIf = youControlThreeArtifacts),
        addOne("{C}"),
        activated(cost(mana("{4}"), tap, sacrificeSelf),
            search(artifact, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle,
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = youControlThreeArtifacts)),
    )

    // CR 107.14
    @Test
    fun vinewrightsRiddleknot() = card(
        name = "Vinewright's Riddleknot",
        cost = "{2}",
        type = "Artifact",
        text = """
            When this artifact enters, you gain 3 life and get {E}{E}{E} (three energy counters).
            {2}{G}, Sacrifice this artifact: You gain 3 life and get {E}{E}{E}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3), getEnergy(3)),
        activated(cost(mana("{2}{G}"), sacrificeSelf), gainLife(3), getEnergy(3)),
    )

    // CR 702.108a
    @Test
    fun vedalkenEdgedancer() = card(
        name = "Vedalken Edgedancer",
        cost = "{2}{U}",
        type = "Creature — Vedalken Soldier",
        pt = "2/3",
        text = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)",
    ) parsesTo abilities(Keyword.Prowess)
}
