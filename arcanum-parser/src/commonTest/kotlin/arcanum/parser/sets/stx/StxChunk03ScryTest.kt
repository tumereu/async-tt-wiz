package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Strixhaven chunk 03: scry (CR 701.22a) on lands, creatures and spells. */
class StxChunk03ScryTest {
    private val scryReminder = "(Look at the top card of your library. You may put that card on the bottom.)"

    /** The college lands: "This land enters tapped. {T}: Add {A} or {B}. {4}, {T}: Scry 1." (CR 614.1c, 106.1a, 701.22a) */
    private fun campus(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add $a or $b.
            {4}, {T}: Scry 1. $scryReminder
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither(a.removePrefix("{"), b.removePrefix("{")),
        activated(cost(mana("{4}"), tap), scry(1)),
    )

    // CR 614.1c, 106.1a, 701.22a
    @Test
    fun loreholdCampus() = campus("Ashvale Commons", "{R}", "{W}")

    // CR 614.1c, 106.1a, 701.22a
    @Test
    fun prismariCampus() = campus("Stormglass Commons", "{U}", "{R}")

    // CR 614.1c, 106.1a, 701.22a
    @Test
    fun quandrixCampus() = campus("Fernmath Commons", "{G}", "{U}")

    // CR 614.1c, 106.1a, 701.22a
    @Test
    fun silverquillCampus() = campus("Inkspire Commons", "{W}", "{B}")

    // CR 614.1c, 106.1a, 701.22a
    @Test
    fun witherbloomCampus() = campus("Bogroot Commons", "{B}", "{G}")

    // CR 702.10a, 602.1, 701.22a
    @Test
    fun oggyarBattleSeer() = card(
        name = "Ogrevast Omen-Reader",
        cost = "{3}{U}{R}",
        type = "Creature — Ogre Shaman",
        pt = "3/4",
        text = """
            Haste
            {T}: Scry 1.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap), scry(1)),
    )

    // CR 603.10a, 603.2c: one trigger for one or more cards leaving together
    @Test
    fun stoneboundMentor() = card(
        name = "Cairnbound Elder",
        cost = "{1}{R}{W}",
        type = "Creature — Spirit Advisor",
        pt = "3/3",
        text = "Whenever one or more cards leave your graveyard, scry 1.",
    ) parsesTo abilities(
        triggered(leaveYourGraveyard, scry(1)),
    )

    private val x: Value = Value.Announced(name = "X")
    private fun xIs(comparison: Comparison, n: Int): Condition = Condition.Compare(x, comparison, n(n))

    // CR 118.9, 601.2b: an alternative cost; CR 107.3, 601.2f: X is 0 when the alternative cost is paid; CR 608.2d: "an opponent" is chosen
    // as it resolves, not targeted; CR 111.2, 701.22a
    @Test
    fun ingeniousMastery() = card(
        name = "Cunning Erudition",
        cost = "{X}{2}{U}",
        type = "Sorcery",
        text = """
            You may pay {2}{U} rather than pay this spell's mana cost.
            If the {2}{U} cost was paid, you draw three cards, then an opponent creates two Treasure tokens and they scry 2. If that cost wasn't paid, you draw X cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = manaCost("{2}{U}"))),
        spell(
            ifThen(
                Condition.Paid(times = 1, of = Objects.Self, alternative = true),
                draw(3),
                Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
                doing(Effect.CreateToken(treasure, n(2), Players.Bound("opponent"))),
                doing(Effect.Scry(Players.Bound("opponent"), n(2))),
                otherwise = listOf(doing(Effect.Draw(Players.You, x))),
            ),
            announced = listOf("X"),
        ),
    )

    // CR 613.1f, 606.2: the other planeswalkers have its loyalty abilities; CR 113.7: "this planeswalker" is the one activating it;
    // CR 105.4: shares a color; CR 608.2h: as it last existed if it has left
    @Test
    fun kasminaEnigmaSage() = card(
        name = "Vasmira, Riddle Sage",
        cost = "{1}{G}{U}",
        type = "Legendary Planeswalker — Vasmira",
        loyalty = "2",
        text = """
            Each other planeswalker you control has the loyalty abilities of Vasmira.
            [+2]: Scry 1.
            [−X]: Create a 0/0 green and blue Fractal creature token. Put X +1/+1 counters on it.
            [−8]: Search your library for an instant or sorcery card that shares a color with this planeswalker, exile that card, then shuffle. You may cast that card without paying its mana cost.
        """,
    ) parsesTo abilities(
        static(Mechanic.GainAbilitiesOf(Objects.Self, onlyLoyalty = true),
            affects = Objects.Each(and(another, ObjectFilter.Type(CardType.Planeswalker), you))),
        loyalty(2, scry(1)),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(x, -1))), Instructions(
            steps = listOf(create(creatureToken("Fractal", listOf(Color.Green, Color.Blue), 0, 0), bind = "token"), counters(Objects.Bound("token"), x)),
            announced = listOf("X"),
        ), anyTime),
        loyalty(-8,
            search(and(instantOrSorcery, ObjectFilter.Shares(SharedQuality.Color, Objects.Self))),
            move(Objects.Bound("found"), Zone.Exile, postBind = "exiled"),
            shuffle,
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
        ),
    )

    // CR 107.3m: the X it was cast with; CR 608.2c: "If X is 4 or more, do all of the above": every paragraph, in order;
    // CR 608.2d: the player is chosen as it resolves (not targeted), and that player chooses the creature
    @Test
    fun multipleChoice() = card(
        name = "Quiz Question",
        cost = "{X}{U}",
        type = "Sorcery",
        text = """
            If X is 1, scry 1, then draw a card.
            If X is 2, you may choose a player. They return a creature they control to its owner's hand.
            If X is 3, create a 4/4 blue and red Elemental creature token.
            If X is 4 or more, do all of the above.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Or(listOf(xIs(Comparison.Equal, 1), xIs(Comparison.AtLeast, 4))), scry(1), draw(1)),
            ifThen(Condition.Or(listOf(xIs(Comparison.Equal, 2), xIs(Comparison.AtLeast, 4))),
                Step.May(listOf(
                    Step.Choose(Choice.Player(PlayerFilter.Any), bind = "player", chooser = Players.You),
                    Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)),
                        bind = "returned", chooser = Players.Bound("player")),
                    move(Objects.Bound("returned"), Zone.Hand),
                ), Players.You),
            ),
            ifThen(Condition.Or(listOf(xIs(Comparison.Equal, 3), xIs(Comparison.AtLeast, 4))),
                create(creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4))),
            announced = listOf("X"),
        ),
    )

    // CR 603.4: "if you control …" at the end is checked as the trigger resolves (not an intervening if); CR 707.10: the copy;
    // CR 707.12: a spell cast triggers while the spell is on the stack
    @Test
    fun mentorsGuidance() = card(
        name = "Tutor's Counsel",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            When you cast this spell, copy it if you control a planeswalker, Cleric, Druid, Shaman, Warlock, or Wizard.
            Scry 1, then draw a card.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            ifThen(Condition.Exists(and(or(ObjectFilter.Type(CardType.Planeswalker), sub("Cleric"), sub("Druid"), sub("Shaman"), sub("Warlock"),
                sub("Wizard")), you), atLeast = 1),
                doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = false)))),
        spell(scry(1), draw(1)),
    )
}
