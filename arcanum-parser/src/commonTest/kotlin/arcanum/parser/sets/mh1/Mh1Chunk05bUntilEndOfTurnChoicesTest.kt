package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 05b: leading "Until end of turn," effects (a pump counted from the turn's draws, a base power and toughness with a colour and a
 * type added, every creature type), the untap symbol {Q}, casting up to two exiled sorceries free, an "As this enters, choose A or B"
 * enchantment and a modal discard. Invented names, the real oracle text. */
class Mh1Chunk05bUntilEndOfTurnChoicesTest {

    // CR 608.2h (the number of cards drawn this turn, the card this spell drew included, fixed as it resolves), 702.19, 611.2a
    @Test
    fun fistsOfFlame() = card(
        name = "Kindled Grasp",
        cost = "{1}{R}",
        type = "Instant",
        text = "Draw a card. Until end of turn, target creature gains trample and gets +1/+0 for each card you've drawn this turn. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        spell(
            draw(1),
            untilEndOfTurn(target("creature"),
                Mechanic.ModifyPowerToughness(Value.EventsThisTurn(EventPattern.Draw(PlayerFilter.You), Measure.Events), n(0)),
                has(Keyword.Trample)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 613.4b (base power and toughness, layer 7b), 105.3 (blue added), 205.1b (Illusion added), 115.1 (up to two targets)
    @Test
    fun phantasmalForm() = card(
        name = "Spectral Guise",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Until end of turn, up to two target creatures each have base power and toughness 3/3, gain flying, and become blue Illusions in addition to their other colors and types.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creatures"),
                Mechanic.SetPowerToughness(n(3), n(3)),
                has(Keyword.Flying),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Illusion"))))),
            draw(1),
            targets = listOf(slot("creatures", creature, min = 0, max = 2)),
        ),
    )

    // CR 205.3m (every creature type, layer 4), 611.2c (only the creatures you control as it resolves)
    @Test
    fun volatileClaws() = card(
        name = "Shiftclaw Frenzy",
        cost = "{2}{R}",
        type = "Instant",
        text = "Until end of turn, creatures you control get +2/+0 and gain all creature types.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(Objects.Each(creatureYouControl), pt(2, 0), Mechanic.AllCreatureTypes)),
    )

    // CR 107.6 ({Q}: untap this permanent as a cost), 302.6 (not with summoning sickness), 502.3
    @Test
    fun farmsteadGleaner() = card(
        name = "Gristfield Gleaner",
        cost = "{3}",
        type = "Artifact Creature — Scarecrow",
        pt = "2/2",
        text = """
            This creature doesn't untap during your untap step.
            {2}, {Q}: Put a +1/+1 counter on this creature. ({Q} is the untap symbol.)
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        activated(cost(mana("{2}"), CostPart.UntapSelf), counters(Objects.Self)),
    )

    // CR 608.2g (cast while it resolves, up to two of them, chosen then), 118.9 (without paying), 401.4 (the rest to the bottom in a random order)
    @Test
    fun collectedConjuring() = card(
        name = "Gathered Conjury",
        cost = "{2}{U}{R}",
        type = "Sorcery",
        text = "Exile the top six cards of your library. You may cast up to two sorcery spells with mana value 3 or less from among them without paying their mana costs. Put the exiled cards not cast this way on the bottom of your library in a random order.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, n(6), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            // reaudit fixes 12: each spell's type and mana value, judged on the face it is cast as (CR 601.3e)
            doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 2,
                resultingSpell = and(sorcery, manaValue(Comparison.AtMost, 3)))),
            doing(Effect.Move(Objects.Where(Objects.Bound("exiled"), inZone(Zone.Exile)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 614.12 (chosen as it enters), 607.2a (each bulleted ability works only for its option), 104.3a, 603.3d (the opponent targeted
    // whether or not the graveyard holds fifteen artifact cards; checked as it resolves, CR 608.2c)
    @Test
    fun mirrodinBesieged() = card(
        name = "Mirrored Siege",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Mirran or Phyrexian.
            • Mirran — Whenever you cast an artifact spell, create a 1/1 colorless Myr artifact creature token.
            • Phyrexian — At the beginning of your end step, draw a card, then discard a card. Then if there are fifteen or more artifact cards in your graveyard, target opponent loses the game.
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
                Step.Choose(Choice.Option(listOf("Mirran", "Phyrexian")), bind = "option", chooser = Players.You, remember = true)))))),
            affects = Affected.Objects(Objects.Self),
        ),
        Ability.Triggered(
            youCast(artifact),
            Instructions(steps = listOf(create(creatureToken("Myr", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature))))),
            triggersOnlyIf = Condition.RememberedOption("option", "Mirran"),
        ),
        Ability.Triggered(
            stepBegins(TurnStep.End, PlayerFilter.You),
            Instructions(
                targets = listOf(targetOpponent),
                steps = listOf(
                    draw(1),
                    discard(1),
                    ifThen(Condition.Exists(inYourGraveyard(artifact), atLeast = 15), doing(Effect.LoseGame(Players.Target("opponent")))),
                ),
            ),
            triggersOnlyIf = Condition.RememberedOption("option", "Phyrexian"),
        ),
    )

    /** Each mode: the opponent reveals the hand, then discards every revealed card of that kind (CR 701.9a; colorless and multicolored, CR 105.2). */
    private fun revealAndDiscard(kind: ObjectFilter) = mode(
        doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
        doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Where(Objects.Bound("revealed"), kind))),
        targets = listOf(targetOpponent),
    )

    // CR 700.2 (choose one), 701.9a, 105.2c (colorless), 105.2b (multicolored)
    @Test
    fun shatterAssumptions() = card(
        name = "Shattered Premise",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • Target opponent reveals their hand and discards all colorless nonland cards.
            • Target opponent reveals their hand and discards all multicolored cards.
        """,
    ) parsesTo abilities(
        modal(
            revealAndDiscard(and(ObjectFilter.Colorless, nonland)),
            revealAndDiscard(ObjectFilter.Multicolored),
        ),
    )
}
