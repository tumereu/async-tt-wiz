package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 01: surveil (CR 701.25a) after or beside other effects. The test cards are invented, with the real cards' oracle text. */
class GrnChunk01SurveilTest {
    private fun surveil(count: Int): Step = doing(Effect.Surveil(Players.You, n(count)))
    private val opponent = Players.Bound("opponent")
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))
    private val creatureSlot = slot("creature", creature)

    // CR 709.1 (two halves), 701.25a; CR 608.2e, 101.4: each opponent chooses in turn order, all return at once, then each discards the same
    // way (the returned card is in their hand by then); the greatest mana value among all permanents they control, lands included
    @Test
    fun discoveryDispersal() = cardFaces(
        Layout.Split,
        card(
            name = "Unearthing",
            cost = "{1}{U/B}",
            type = "Sorcery",
            text = "Surveil 2, then draw a card. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)",
        ) to abilities(
            spell(surveil(2), draw(1)),
        ),
        card(
            name = "Scattering",
            cost = "{3}{U}{B}",
            type = "Instant",
            text = "Each opponent returns a nonland permanent they control with the greatest mana value among permanents they control to its owner's hand, then discards a card.",
        ) to abilities(
            spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
                Step.Choose(Choice.Objects(and(nonland, permanentFilter, theirs, ObjectFilter.ManaValue(Comparison.Equal,
                    Value.Of(NumericProperty.ManaValue, Objects.Each(and(permanentFilter, theirs)), Combine.Greatest))), n(1), n(1)),
                    bind = "returned", chooser = opponent),
                move(Objects.Bound("returned"), Zone.Hand),
                discard(1, opponent),
            ), together = true)),
        ),
    )

    // CR 603.6c, 700.4: a dies trigger; CR 701.25a
    @Test
    fun citywatchSphinx() = card(
        name = "Spireward Sphinx",
        cost = "{5}{U}",
        type = "Creature — Sphinx",
        pt = "5/4",
        text = """
            Flying
            When this creature dies, surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, surveil(2)),
    )

    // CR 709.1; CR 613.1b, 611.2a: control gained with no duration lasts for the rest of the game; CR 608.2d: the creature card is chosen as
    // the spell resolves, after the surveil (one just put into the graveyard may be chosen)
    @Test
    fun conniveConcoct() = cardFaces(
        Layout.Split,
        card(
            name = "Plotwork",
            cost = "{2}{U/B}{U/B}",
            type = "Sorcery",
            text = "Gain control of target creature with power 2 or less.",
        ) to abilities(
            spell(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
                targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 2))))),
        ),
        card(
            name = "Mixwork",
            cost = "{3}{U}{B}",
            type = "Sorcery",
            text = "Surveil 3, then return a creature card from your graveyard to the battlefield.",
        ) to abilities(
            spell(surveil(3),
                Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield)),
        ),
    )

    // CR 613.4c, 701.25a
    @Test
    fun dazzlingLights() = card(
        name = "Glaring Lamps",
        cost = "{U}",
        type = "Instant",
        text = """
            Target creature gets -3/-0 until end of turn.
            Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -3, 0), surveil(2), targets = listOf(creatureSlot)),
    )

    // CR 701.8a, 701.25a
    @Test
    fun deadlyVisit() = card(
        name = "Fatal Calling",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """
            Destroy target creature.
            Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), surveil(2), targets = listOf(creatureSlot)),
    )

    // CR 119.4, 118.3: 2 life paid as the cost, only with 2 or more life; CR 702.19 (trample)
    @Test
    fun doomWhisperer() = card(
        name = "Dread Murmurer",
        cost = "{3}{B}{B}",
        type = "Creature — Nightmare Demon",
        pt = "6/6",
        text = """
            Flying, trample
            Pay 2 life: Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        activated(cost(CostPart.PayLife(n(2))), surveil(2)),
    )

    // CR 603.12: "When you do" triggers once the surveil happened (CR 701.25d); the target is chosen as that trigger is put on the Stack;
    // CR 608.2d: returning it is optional
    @Test
    fun dreamEater() = card(
        name = "Slumber Devourer",
        cost = "{4}{U}{U}",
        type = "Creature — Nightmare Sphinx",
        pt = "4/3",
        text = """
            Flash
            Flying
            When this creature enters, surveil 4. When you do, you may return target nonland permanent an opponent controls to its owner's hand. (To surveil 4, look at the top four cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf, surveil(4),
            reflexive(Step.May(listOf(move(target("permanent"), Zone.Hand)), Players.You),
                targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents))))),
    )

    // CR 502.3: it stays tapped through its controller's next untap step; CR 602.2, 701.25a
    @Test
    fun houseGuildmage() = card(
        name = "Manor Guildmage",
        cost = "{U}{B}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            {1}{U}, {T}: Target creature doesn't untap during its controller's next untap step.
            {2}{B}, {T}: Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{U}"), tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(creatureSlot)),
        activated(cost(mana("{2}{B}"), tap), surveil(2)),
    )

    // CR 611.2c: the creatures on the battlefield as it resolves; CR 613.4c, 701.25a
    @Test
    fun mephiticVapors() = card(
        name = "Fetid Mists",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            All creatures get -1/-1 until end of turn.
            Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -1, -1), surveil(2)),
    )

    // CR 608.2d: the card is chosen as it resolves, after the surveil; CR 601.2a: cast from the graveyard, where it was chosen (timing and
    // costs as usual); CR 614.1a: the spell cast this way goes to exile instead of the graveyard
    @Test
    fun missionBriefing() = card(
        name = "Operation Outline",
        cost = "{U}{U}",
        type = "Instant",
        text = "Surveil 2, then choose an instant or sorcery card in your graveyard. You may cast it this turn. If that spell would be put into your graveyard, exile it instead. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)",
    ) parsesTo abilities(
        spell(surveil(2),
            Step.Choose(Choice.Objects(inYourGraveyard(or(instant, sorcery)), n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, then = Destination(Zone.Exile),
                thenInsteadOf = Zone.Graveyard, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("chosen")), Duration.EndOfTurn))),
    )

    // CR 701.25a, 121.1; CR 120.3a: the damage to you is life lost
    @Test
    fun notionRain() = card(
        name = "Thought Drizzle",
        cost = "{1}{U}{B}",
        type = "Sorcery",
        text = "Surveil 2, then draw two cards. Thought Drizzle deals 2 damage to you. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)",
    ) parsesTo abilities(
        spell(surveil(2), draw(2), damage(2, Recipients(players = Players.You))),
    )

    // CR 601.2f: {2} less while its target is a legendary creature; CR 701.8a, 701.25a
    @Test
    fun priceOfFame() = card(
        name = "Cost of Renown",
        cost = "{3}{B}",
        type = "Instant",
        text = """
            This spell costs {2} less to cast if it targets a legendary creature.
            Destroy target creature.
            Surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1))),
            condition = Condition.ObjectMatches(target("creature"), legendary)),
        spell(destroy(target("creature")), surveil(2), targets = listOf(creatureSlot)),
    )

    // CR 701.6a, 701.25a
    @Test
    fun sinisterSabotage() = card(
        name = "Wicked Undermining",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), surveil(1), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 701.20a (reveal), 701.9a: the chosen card is discarded; CR 701.25a
    @Test
    fun thoughtErasure() = card(
        name = "Memory Scrub",
        cost = "{U}{B}",
        type = "Sorcery",
        text = """
            Target opponent reveals their hand. You choose a nonland card from it. That player discards that card.
            Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            surveil(1),
            targets = listOf(targetOpponent)),
    )

    // CR 400.3: to its owner's hand; CR 701.25a (the reminder's "put that card" wording)
    @Test
    fun unexplainedDisappearance() = card(
        name = "Baffling Vanishing",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Return target creature to its owner's hand.
            Surveil 1. (Look at the top card of your library. You may put that card into your graveyard.)
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), surveil(1), targets = listOf(creatureSlot)),
    )
}
