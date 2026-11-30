package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk05rLeftoversTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private fun manaValueOf(of: Objects): Value = Value.Of(NumericProperty.ManaValue, of, Combine.Single)

    // CR 702.21a: ward; CR 608.2d: the card exiled is chosen as the ability resolves (no target); CR 400.7: "that card" is the card in exile;
    // CR 107.1a: half, rounded up; CR 603.12: a reflexive trigger only when the discarded card is an instant or sorcery card
    @Test
    fun brineSculptorBlazecallSonata() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Brine Sculptor", cost = "{2}{U}{U}", type = "Creature — Merfolk Wizard", pt = "2/2",
            text = """
                Ward {2}
                When this creature enters, exile an instant or sorcery card from your graveyard. Put a number of +1/+1 counters on this creature equal to half that card's mana value, rounded up.
            """,
        ) to abilities(
            Keyword.Ward(manaCost("{2}")),
            triggered(entersSelf,
                Step.Choose(Choice.Objects(inYourGraveyard(instantOrSorcery), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                counters(Objects.Self, Value.Half(manaValueOf(Objects.Bound("exiled")), roundUp = true))),
        ),
        card(
            name = "Blazecall Sonata", cost = "{1}{R}", type = "Sorcery",
            text = "Discard a card, then draw a card. When you discard an instant or sorcery card this way, Blazecall Sonata deals damage equal to that card's mana value to target creature or planeswalker you don't control.",
        ) to abilities(
            spell(
                doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, preBind = "discarded")),
                draw(1),
                ifThen(Condition.ObjectMatches(Objects.Bound("discarded"), instantOrSorcery),
                    reflexive(damage(manaValueOf(Objects.Bound("discarded")), toObjects(target("permanent"))),
                        targets = listOf(slot("permanent", and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))))),
            ),
        ),
    )

    // CR 601.2c, 601.2f: the cost is set after the targets are chosen, {8} more unless one of them is a creature you control; CR 614.1a: exiled
    // instead of put into the graveyard; CR 602.5b: once each turn
    @Test
    fun ilsabetPupilsChampion() = card(
        name = "Ilsabet, Pupils' Champion",
        cost = "{2}{W}",
        type = "Legendary Creature — Bird Advisor",
        pt = "2/3",
        text = """
            Flying
            {0}: You may cast target instant or sorcery card from your graveyard this turn. If that spell doesn't target a creature you control, it costs {8} more to cast this way. If that spell would be put into your graveyard, exile it instead. Activate only once each turn. (You still pay the spell's costs. Timing rules for the spell still apply.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{0}")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You, then = Destination(Zone.Exile),
                thenInsteadOf = Zone.Graveyard, costChange = CostChange.More(ManaCost.parse("{8}")!!, Value.If(Condition.Not(Condition.ObjectMatches(Objects.Affected,
                    ObjectFilter.Targets(objects = Objects.Each(creatureYouControl)))), n(1))))), Affected.Objects(target("card")), Duration.EndOfTurn)),
            targets = listOf(slot("card", inYourGraveyard(instantOrSorcery))), rules = anyTime.copy(perTurn = 1)),
    )

    // CR 110.4b: permanent spells; CR 605.1a: still a mana ability; CR 603.7c: the delayed trigger once, for the next spell; CR 608.2c: lesser
    // than that spell's mana value; CR 601.2a: the found card stays exiled, castable free until end of turn, the rest go to the bottom
    @Test
    fun quillonClamorousTome() = card(
        name = "Quillon, Clamorous Tome",
        cost = "{3}",
        type = "Legendary Artifact Creature — Book Construct",
        pt = "1/4",
        text = """
            You can't cast permanent spells.
            {4}, {T}: Add {W}{U}{B}{R}{G}. When you next cast a spell this turn, exile cards from the top of your library until you exile an instant or sorcery card with lesser mana value. Until end of turn, you may cast that card without paying its mana cost. Put each other card exiled this way on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(and(or(artifact, ObjectFilter.Type(CardType.Battle), creature, enchantment, planeswalker), spellFilter))),
        activated(cost(mana("{4}"), tap),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{W}{U}{B}{R}{G}")!!)), Players.You)),
            doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.Cast(spellFilter, PlayerFilter.You)), Instructions(steps = listOf(
                doing(Effect.RevealUntil(and(instantOrSorcery, ObjectFilter.ManaValue(Comparison.Less, manaValueOf(Objects.EventObject(EventRole.Object)))),
                    Players.You, n(1), reveal = false, into = Zone.Exile, foundBind = "found", restBind = "rest")),
                untilEndOfTurn(Objects.Bound("found"), Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You)),
                doing(Effect.Move(Objects.Where(Objects.Bound("rest"), inZone(Zone.Exile)), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            )), Duration.EndOfTurn))),
    )

    // stx fixes: CR 603.10a (a dies trigger), 400.7 (the exiled card is a new object), 608.2h and 707.2 ("that creature": its copiable values as
    // it last existed on the battlefield), 707.9b (the exceptions), 118.12 ("If you do"), 603.6c (the token's leaves-the-battlefield trigger);
    // the token keeps the card its creating ability exiled, so "the exiled card" in its quoted ability is that card (CR 607.2a)
    @Test
    fun hofriGhostforge() = card(
        name = "Ghostkiln Smith",
        cost = "{3}{R}{W}",
        type = "Legendary Creature — Dwarf Cleric",
        pt = "4/5",
        text = """
            Spirits you control get +1/+1 and have trample and haste.
            Whenever another nontoken creature you control dies, exile it. If you do, create a token that's a copy of that creature, except it's a Spirit in addition to its other types and it has "When this token leaves the battlefield, return the exiled card to its owner's graveyard."
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Trample, Keyword.Haste), affects = Objects.Each(and(sub("Spirit"), you))),
        triggered(on(EventPattern.ZoneChange(and(another, not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.Compare(Value.Count(Objects.Bound("exiled")), Comparison.AtLeast, n(1)),
                create(TokenSpec.CopyOf(Objects.EventObject(EventRole.Before), listOf(
                    CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Spirit")))),
                    CopyException.AddAbilities(listOf(triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
                        move(Objects.Remembered("exiled"), Zone.Graveyard)))),
                )), bind = "token"),
                doing(Effect.Remember("exiled", Objects.Bound("exiled"), on = Objects.Bound("token"))),
            ),
        ),
    )
}
