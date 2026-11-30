package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 12: foretell, part 2 (CR 702.143). Invented names, the real cards' oracle text. */
class KhmChunk12Foretell2Test {
    private val reminder = "(During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)"

    // CR 601.2f-ish delayed trigger: the next instant or sorcery spell with MV 4 or less this turn; CR 707.10c: new targets may be chosen
    @Test
    fun dualStrike() = card(
        name = "Twin Flare", cost = "{R}{R}", type = "Instant",
        text = """
            When you next cast an instant or sorcery spell with mana value 4 or less this turn, copy that spell. You may choose new targets for the copy.
            Foretell {R} $reminder
        """,
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(youCast(and(or(instant, sorcery), spellFilter, manaValue(Comparison.AtMost, 4))),
            Instructions(steps = listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))),
            duration = Duration.EndOfTurn))),
        foretell("{R}"),
    )

    // CR 111.1: two tokens
    @Test
    fun dwarvenReinforcements() = card(
        name = "Axe Muster", cost = "{3}{R}", type = "Sorcery",
        text = """
            Create two 2/1 red Dwarf Berserker creature tokens.
            Foretell {1}{R} $reminder
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Dwarf Berserker", listOf(Color.Red), 2, 1), n(2))),
        foretell("{1}{R}"),
    )

    // CR 702.143a: foretell with a vanilla-keyword creature
    @Test
    fun godsHallGuardian() = card(
        name = "Hall Sentinel", cost = "{5}{W}", type = "Creature — Cat", pt = "3/6",
        text = """
            Vigilance
            Foretell {3}{W} $reminder
        """,
    ) parsesTo abilities(Keyword.Vigilance, foretell("{3}{W}"))

    // CR 120.3: damage to a tapped creature
    @Test
    fun ironVerdict() = card(
        name = "Steel Sentence", cost = "{2}{W}", type = "Instant",
        text = """
            Steel Sentence deals 5 damage to target tapped creature.
            Foretell {W} $reminder
        """,
    ) parsesTo abilities(
        spell(damage(5, Recipients(target("creature"))), targets = listOf(slot("creature", and(tapped, creature)))),
        foretell("{W}"),
    )

    // CR 120.1, 603.4: was dealt damage this turn, any source
    @Test
    fun jarlOfTheForsaken() = card(
        name = "Jarl of the Fallen", cost = "{3}{B}", type = "Creature — Zombie Cleric", pt = "3/2",
        text = """
            Flash
            When this creature enters, destroy target creature or planeswalker an opponent controls that was dealt damage this turn.
            Foretell {1}{B} $reminder
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object))))),
        foretell("{1}{B}"),
    )

    // CR 701.13a (exile), 109.4/608.2: its controller creates the token
    @Test
    fun ravenform() = card(
        name = "Crowtide", cost = "{2}{U}", type = "Sorcery",
        text = """
            Exile target artifact or creature. Its controller creates a 1/1 blue Bird creature token with flying.
            Foretell {U} $reminder
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(creatureToken("Bird", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying)), n(1),
                Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(artifact, creature)))),
        foretell("{U}"),
    )

    // CR 400.7: "it" is the returned card as it is on the battlefield (bound after the move); Elf check on it
    @Test
    fun returnUponTheTide() = card(
        name = "Ebb Recall", cost = "{4}{B}", type = "Sorcery",
        text = """
            Return target creature card from your graveyard to the battlefield. If it's an Elf, create two 1/1 green Elf Warrior creature tokens.
            Foretell {3}{B} $reminder
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            ifThen(Condition.ObjectMatches(Objects.Bound("moved-card"), sub("Elf")),
                create(creatureToken("Elf Warrior", listOf(Color.Green), 1, 1), n(2))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
        foretell("{3}{B}"),
    )

    // CR 700.4: nontoken creatures that died this turn
    @Test
    fun riseOfTheDreadMarn() = card(
        name = "Rise of the Dim Fen", cost = "{2}{B}", type = "Instant",
        text = """
            Create X 2/2 black Zombie Berserker creature tokens, where X is the number of nontoken creatures that died this turn.
            Foretell {B} $reminder
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Zombie Berserker", listOf(Color.Black), 2, 2),
            Value.EventsThisTurn(EventPattern.ZoneChange(and(not(token), creature), from = Zone.Battlefield, to = Zone.Graveyard), Measure.Objects))),
        foretell("{B}"),
    )

    // CR 603.6a: return from the graveyard onto the battlefield, mana value 2 or less
    @Test
    fun shepherdOfTheCosmos() = card(
        name = "Shepherd of the Stars", cost = "{4}{W}{W}", type = "Creature — Angel Warrior", pt = "3/3",
        text = """
            Flying
            When this creature enters, return target permanent card with mana value 2 or less from your graveyard to the battlefield.
            Foretell {3}{W} $reminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(permanentCard, manaValue(Comparison.AtMost, 2))))),
        foretell("{3}{W}"),
    )
}
