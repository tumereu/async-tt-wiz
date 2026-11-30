package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk15ReplacementRevealSacrificeSearchSurveilTapUntapTest {
    private fun bound(name: String) = Objects.Bound(name)
    private fun whenThisEnters(vararg steps: Step) = triggered(entersSelf, *steps)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val inkling = creatureToken("Inkling", listOf(Color.White, Color.Black), 2, 1, listOf(Keyword.Flying))
    private fun doesntUntapNext(objects: Objects): Step = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(objects),
        Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(objects))))
    private val chooseCreatureToSacrifice = Step.Choose(Choice.Objects(and(creature, you), n(1), n(1)), bind = "sacrificed", chooser = Players.You)

    // CR 701.20a (reveal), 701.9a (discard), 608.2c (the chosen card is discarded), 122.1 (a counter on a creature chosen on resolution)
    @Test
    fun humiliate() = card(
        name = "Shame and Ruin", cost = "{W}{B}", type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. Put a +1/+1 counter on a creature you control.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = bound("chosen"))),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            counters(bound("chosen")),
            targets = listOf(targetOpponent)),
    )

    // CR 508.1 / 509.1 (attacks or blocks: one ability, two events), 701.21a (sacrifice a creature you choose, this one included)
    @Test
    fun daemogothTitan() = card(
        name = "Hulking Devourer", cost = "{B/G}{B/G}{B/G}{B/G}", type = "Creature — Demon", pt = "11/10",
        text = "Whenever this creature attacks or blocks, sacrifice a creature.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))),
            chooseCreatureToSacrifice, doing(Effect.Sacrifice(bound("sacrificed")))),
    )

    // CR 701.21 (sacrifice), 603.2 / 701.21a ("when you sacrifice this creature" is its own trigger, not a death trigger), 119.1
    @Test
    fun daemogothWoeEater() = card(
        name = "Gloom Gorger", cost = "{1}{B}{B/G}{G}", type = "Creature — Demon", pt = "7/6",
        text = """
            At the beginning of your upkeep, sacrifice a creature.
            When you sacrifice this creature, each opponent discards a card, you draw a card, and you gain 2 life.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), chooseCreatureToSacrifice, doing(Effect.Sacrifice(bound("sacrificed")))),
        triggered(on(EventPattern.Sacrifice(ObjectFilter.Is(Objects.Self))),
            discard(1, Players.Each(PlayerFilter.Opponent)), draw(1), gainLife(2)),
    )

    // CR 700.2 (modes), 701.21a (the player chooses what to sacrifice), 111.1 (a token)
    @Test
    fun umbralJuke() = card(
        name = "Shadow Feint", cost = "{2}{B}", type = "Instant",
        text = """
            Choose one —
            • Target player sacrifices a creature or planeswalker of their choice.
            • Create a 2/1 white and black Inkling creature token with flying.
        """,
    ) parsesTo abilities(
        modal(
            mode(
                Step.Choose(Choice.Objects(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Target("player")),
                doing(Effect.Sacrifice(bound("sacrificed"))),
                targets = listOf(targetPlayer)),
            mode(create(inkling)),
        ),
    )

    // CR 701.23a (search), 701.20a (reveal), 701.24a (shuffle), 119.1
    @Test
    fun environmentalSciences() = card(
        name = "Field Studies", cost = "{2}", type = "Sorcery — Lesson",
        text = "Search your library for a basic land card, reveal it, put it into your hand, then shuffle. You gain 2 life.",
    ) parsesTo abilities(
        spell(search(basicLand(), reveal = true), move(bound("found"), Zone.Hand), shuffle, gainLife(2)),
    )

    // CR 701.23a, 205.3i (basic land types), 614.1 (put onto the battlefield untapped)
    @Test
    fun quandrixCultivator() = card(
        name = "Twin Root Druid", cost = "{1}{G}{G/U}{U}", type = "Creature — Turtle Druid", pt = "3/4",
        text = "When this creature enters, you may search your library for a basic Forest or Island card, put it onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        whenThisEnters(Step.May(listOf(
            search(and(or(sub("Forest"), sub("Island")), ObjectFilter.Super(Supertype.Basic))),
            move(bound("found"), Zone.Battlefield), shuffle), Players.You)),
    )

    // CR 701.26a (tap), 502.3 / 614.1 (doesn't untap during its controller's next untap step), 120.1 / 701.9a (loot)
    @Test
    fun snowDay() = card(
        name = "Cold Snap Draft", cost = "{4}{U}{U}", type = "Instant",
        text = """
            Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.
            Draw two cards, then discard a card.
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creatures")), doesntUntapNext(target("creatures")), draw(2), discard(1),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 701.26b (untap), 602.5b (activate only if), 701.26a (tap), 305.1
    @Test
    fun kelpieGuide() = card(
        name = "Reed Ferryman", cost = "{2}{U}", type = "Creature — Beast", pt = "2/2",
        text = """
            {T}: Untap another target permanent you control.
            {T}: Tap target permanent. Activate only if you control eight or more lands.
        """,
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("permanent")), targets = listOf(slot("permanent", and(another, permanentFilter, you)))),
        Ability.Activated(cost(tap), Instructions(targets = listOf(slot("permanent", permanentFilter)), steps = listOf(tapIt(target("permanent")))),
            anyTime.copy(condition = Condition.Exists(and(land, you), atLeast = 8))),
    )
}
