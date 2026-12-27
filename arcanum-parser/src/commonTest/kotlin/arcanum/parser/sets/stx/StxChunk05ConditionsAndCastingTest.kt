package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWayAsItWas
import kotlin.test.Test

/** Strixhaven chunk 05: the Masteries' keywordless alternative cost (CR 118.9), conditions on what an effect found or destroyed, cost changes
 *  (CR 601.2f) and casting while an ability resolves (CR 608.2g). */
class StxChunk05ConditionsAndCastingTest {
    private val paidAlternative = Condition.Paid(times = 1, of = Objects.Self, alternative = true)
    private val chooseOpponent = Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You)
    private val opponent = Players.Bound("opponent")

    // CR 118.9, 608.2d: the opponent is chosen as the spell resolves, no target
    @Test
    fun grimProficiency() = card(
        name = "Grim Proficiency",
        cost = "{3}{B}",
        type = "Instant",
        text = """
            You may pay {1}{B} rather than pay this spell's mana cost.
            If the {1}{B} cost was paid, an opponent draws a card.
            Exile target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = manaCost("{1}{B}"))),
        spell(
            ifThen(paidAlternative, chooseOpponent, draw(1, opponent)),
            move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))),
        ),
    )

    // CR 118.9, 608.2d: the chosen opponent picks none to two of their nonland permanents
    @Test
    fun ruinousProficiency() = card(
        name = "Ruinous Proficiency",
        cost = "{2}{W}{W}{W}{W}",
        type = "Sorcery",
        text = """
            You may pay {2}{W}{W} rather than pay this spell's mana cost.
            If the {2}{W}{W} cost was paid, an opponent chooses up to two nonland permanents they control and returns them to their owner's hand.
            Destroy all nonland permanents.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = manaCost("{2}{W}{W}"))),
        spell(
            ifThen(paidAlternative,
                chooseOpponent,
                Step.Choose(Choice.Objects(and(nonland, permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))), n(0), n(2)),
                    bind = "chosen", chooser = opponent),
                move(Objects.Bound("chosen"), Zone.Hand)),
            destroy(Objects.Each(and(nonland, permanentFilter))),
        ),
    )

    // CR 118.9, 701.9a: the opponent discards any number, then draws as many; CR 701.23b: a search for any card isn't revealed
    @Test
    fun ardentProficiency() = card(
        name = "Ardent Proficiency",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = """
            You may pay {2}{R}{R} rather than pay this spell's mana cost.
            If the {2}{R}{R} cost was paid, an opponent discards any number of cards, then draws that many cards.
            Search your library for up to three cards, put them into your hand, shuffle, then discard three cards at random.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = manaCost("{2}{R}{R}"))),
        spell(
            ifThen(paidAlternative,
                chooseOpponent,
                Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent))), n(0), null), bind = "chosen", chooser = opponent),
                doing(Effect.Discard(opponent, n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"), postBind = "discarded")),
                doing(Effect.Draw(opponent, Value.Count(Objects.Bound("discarded"))))),
            // CR 701.23d: "up to": fewer than three may be found
            doing(Effect.Search(Players.You, cardFilter, max = n(3), zones = listOf(Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
            doing(Effect.Discard(Players.You, n(3), ObjectFilter.Any, random = true)),
        ),
    )

    // CR 400.7: "it" is the card in the graveyard, the object the move put there
    @Test
    fun vaultLorecaller() = card(
        name = "Vault Lorecaller",
        cost = "{2}{B}{B}",
        type = "Creature — Human Warlock",
        pt = "3/3",
        text = "{T}: Search your library for a card, put it into your graveyard, then shuffle. If it's an instant or sorcery card, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        activated(cost(tap),
            search(cardFilter),
            move(Objects.Bound("found"), Zone.Graveyard, postBind = "put"),
            shuffle,
            ifThen(Condition.ObjectMatches(Objects.Bound("put"), instantOrSorcery), counters(Objects.Self))),
    )

    // CR 602.5b: activated only with zero or seven cards in hand; CR 401.4: the card may go to the graveyard instead
    @Test
    fun theStackedAtrium() = card(
        name = "The Stacked Atrium",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: Look at the top card of your library. If it's an instant or sorcery card, you may reveal it and put it into your hand. If you don't put the card into your hand, you may put it into your graveyard. Activate only if you have exactly zero or seven cards in hand.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "top")),
            ifThen(Condition.ObjectMatches(Objects.Bound("top"), instantOrSorcery),
                Step.Pay(steps = listOf(doing(Effect.Reveal(Objects.Bound("top"))), move(Objects.Bound("top"), Zone.Hand).thisWayAsItWas("put into hand this way")), payer = Players.You, bind = "kept")),
            ifThen(Condition.Not(Condition.NonEmpty("put into hand this way")), Step.May(listOf(move(Objects.Bound("top"), Zone.Graveyard)), player = Players.You)),
            rules = anyTime.copy(condition = Condition.Or(listOf(
                Condition.Compare(Value.HandSize(Players.You), Comparison.Equal, n(0)),
                Condition.Compare(Value.HandSize(Players.You), Comparison.Equal, n(7))))),
        ),
    )

    // CR 608.2h: "its mana value" is the destroyed target's, as it last existed
    @Test
    fun wardedSpill() = card(
        name = "Warded Spill",
        cost = "{2}{G}",
        type = "Sorcery — Lesson",
        text = "Destroy target artifact or enchantment. If its mana value is 2 or less, create a 1/1 black and green Pest creature token with \"When this token dies, you gain 1 life.\"",
    ) parsesTo abilities(
        spell(
            destroy(target("permanent")),
            ifThen(Condition.Compare(Value.Of(NumericProperty.ManaValue, target("permanent"), Combine.Single), Comparison.AtMost, n(2)), create(pest)),
            targets = listOf(slot("permanent", or(artifact, enchantment))),
        ),
    )

    // CR 608.2d: the form chosen as it resolves; CR 205.1a: only a creature of that creature type; layers 4, 5, 6, 7b (CR 613.1)
    @Test
    fun fickleReshaping() = card(
        name = "Fickle Reshaping",
        cost = "{1}{U}",
        type = "Sorcery — Lesson",
        text = "Until end of turn, target nonland permanent loses all abilities and becomes your choice of a blue Frog creature with base power and toughness 1/1 or a blue Octopus creature with base power and toughness 4/4.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Option(listOf("Frog", "Octopus")), bind = "form", chooser = Players.You),
            ifThen(Condition.Chose("form", "Frog"),
                becomes(target("permanent"), "Frog", 1, 1),
                otherwise = listOf(becomes(target("permanent"), "Octopus", 4, 4))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
        ),
    )

    private fun becomes(objects: Objects, subtype: String, power: Int, toughness: Int) = untilEndOfTurn(objects,
        Mechanic.LoseAbilities(),
        Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue))),
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype(subtype))), replaceTypes = true, replaceSubtypes = true),
        Mechanic.SetPowerToughness(n(power), n(toughness)))

    // CR 106.1a: each mana black or green, chosen one by one; counted from the permanents actually destroyed (CR 701.8a)
    @Test
    fun thinningRite() = card(
        name = "Thinning Rite",
        cost = "{2}{B}{G}",
        type = "Sorcery",
        text = "Destroy each nonland permanent with mana value 2 or less. Add {B} or {G} for each permanent destroyed this way.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(Objects.Each(and(nonland, permanentFilter, manaValue(Comparison.AtMost, 2))), postBind = "destroyed")),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(Value.Count(Objects.Bound("destroyed")),
                listOf(ColorRef.Literal(Color.Black), ColorRef.Literal(Color.Green)), combination = true)), Players.You)),
        ),
    )

    // CR 601.2f, 513.1: cheaper during your own end step
    @Test
    fun lastWordGambit() = card(
        name = "Last Word Gambit",
        cost = "{3}{W}{B}",
        type = "Instant",
        text = """
            This spell costs {2} less to cast during your end step.
            Destroy target creature or planeswalker you don't control. Put a +1/+1 counter on up to one target creature you control.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1))),
            condition = Condition.And(listOf(Condition.YourTurn, Condition.StepIs(TurnStep.End)))),
        spell(
            destroy(target("permanent")),
            counters(target("creature")),
            targets = listOf(
                slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
                slot("creature", creatureYouControl, min = 0)),
        ),
    )

    // CR 601.2c, 601.2f: the targets are chosen before the cost is determined; any target that is a creature counts
    @Test
    fun quillFencerIsolde() = card(
        name = "Quill Fencer Isolde",
        cost = "{W}{B}",
        type = "Legendary Creature — Human Warlock",
        pt = "2/2",
        text = """
            Lifelink
            Menace (This creature can't be blocked except by two or more creatures.)
            Spells you cast that target a creature cost {2} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        Keyword.Menace,
        static(Mechanic.CostChange(and(spellFilter, you, ObjectFilter.Targets(objects = Objects.Each(creature))), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 608.2h: X is fixed as the ability resolves; CR 601.2f: only the next instant or sorcery spell
    @Test
    fun squallMuse() = card(
        name = "Squall Muse",
        cost = "{1}{U}{U/R}{R}",
        type = "Creature — Djinn Wizard",
        pt = "2/4",
        text = """
            Flying
            Whenever this creature attacks, the next instant or sorcery spell you cast this turn costs {X} less to cast, where X is this creature's power as this ability resolves.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, doing(Effect.ApplyMechanics(
            listOf(Mechanic.CostChange(and(instantOrSorcery, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, power(Objects.Self)))),
            Affected.NextSpells(and(instantOrSorcery, spellFilter, you), 1), Duration.EndOfTurn))),
    )

    // CR 608.2g: cast while the ability resolves; CR 601.2a: the cast card leaves the library, the rest go to the bottom
    @Test
    fun grubbDeanOfMayhem() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Grubb, Dean of Mayhem", cost = "{1}{R}", type = "Legendary Creature — Orc Shaman", pt = "2/2",
            text = """
                {T}, Discard a card: Draw a card.
                {4}{R}, {T}: Reveal cards from the top of your library until you reveal a nonlegendary, nonland card with mana value 3 or less. You may cast that card without paying its mana cost. Put all revealed cards not cast this way on the bottom of your library in a random order.
            """,
        ) to abilities(
            activated(cost(tap, discardACard), draw(1)),
            activated(cost(mana("{4}{R}"), tap),
                doing(Effect.RevealUntil(and(not(legendary), nonland, manaValue(Comparison.AtMost, 3)), Players.You, n(1), reveal = true,
                    foundBind = "found", restBind = "rest")),
                Step.May(listOf(doing(Effect.Cast(Objects.Bound("found"), PlayKind.Cast, withoutPaying = true, caster = Players.You))), Players.You),
                doing(Effect.Move(Objects.Where(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("rest"))), inZone(Zone.Library)),
                    Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        ),
        card(
            name = "Ottilie, Dean of Rules", cost = "{2}{W}", type = "Legendary Creature — Human Cleric", pt = "1/3",
            text = """
                Other tapped creatures you control get +1/+0.
                Other untapped creatures you control get +0/+1.
                Whenever you attack, untap each creature you control, then tap any number of creatures you control.
            """,
        ) to abilities(
            static(pt(1, 0), affects = Objects.Each(and(another, tapped, creature, you))),
            static(pt(0, 1), affects = Objects.Each(and(another, not(tapped), creature, you))),
            triggered(youAttack,
                untapIt(Objects.Each(creatureYouControl)),
                Step.Choose(Choice.Objects(creatureYouControl, n(0), null), bind = "tapped", chooser = Players.You),
                tapIt(Objects.Bound("tapped"))),
        ),
    )

    // CR 608.2g, 608.2h: cast while the trigger resolves, its mana value at most this creature's power then
    @Test
    fun ardonaxTruthmaw() = card(
        name = "Ardonax Truthmaw",
        cost = "{5}{R}{W}",
        type = "Legendary Creature — Elder Dragon",
        pt = "5/5",
        text = """
            Flying, vigilance, haste
            Whenever Ardonax Truthmaw attacks, look at the top seven cards of your library. You may cast an instant or sorcery spell with mana value less than or equal to Ardonax Truthmaw's power from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        Keyword.Haste,
        triggered(attacksSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "seen")),
            // reaudit fixes 12: the spell's types and mana value, judged on the face it is cast as (CR 601.3e); the rest are the cards looked at
            // still in the library (CR 400.7)
            doing(Effect.Cast(Objects.Bound("seen"), PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1,
                resultingSpell = and(instantOrSorcery, ObjectFilter.ManaValue(Comparison.AtMost, power(Objects.Self))))),
            doing(Effect.Move(Objects.Where(Objects.Bound("seen"), ObjectFilter.InZone(Zone.Library)), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )
}
