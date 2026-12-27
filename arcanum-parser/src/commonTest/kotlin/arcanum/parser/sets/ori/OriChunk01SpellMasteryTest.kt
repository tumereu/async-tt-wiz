package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 01: spell mastery (an ability word, CR 207.2c), a later paragraph of a spell that adds to or changes the one before. */
class OriChunk01SpellMasteryTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val basicForest = and(ObjectFilter.Super(Supertype.Basic), sub("Forest"))
    private fun bound(name: String) = Objects.Bound(name)
    private fun topOfLibrary(count: Value, of: Players = Players.You) = Objects.LibraryCards(of, count, fromTop = true)
    /** A spell mastery paragraph that reads on its own. */
    private fun mastery(vararg steps: Step) =
        Ability.Spell(Instructions(steps = listOf(ifThen(spellMastery, *steps))), abilityWord = SPELL_MASTERY)

    // CR 701.20a, 401.4, 400.7j: "those lands" are the permanents just put onto the battlefield; 107.3a: X
    @Test
    fun verdantStirring() = card(
        name = "Verdant Stirring",
        cost = "{X}{G}",
        type = "Sorcery",
        text = """
            Reveal the top X cards of your library. Put all land cards from among them onto the battlefield tapped and the rest on the bottom of your library in a random order.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, untap those lands.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(topOfLibrary(Value.Announced("X")), bind = "seen")),
            move(Objects.Where(bound("seen"), land), Zone.Battlefield, tapped = true, postBind = "put"),
            doing(Effect.Move(Objects.Except(bound("seen"), Objects.Where(bound("seen"), land)),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            ifThen(spellMastery, untapIt(bound("put"))),
            announced = listOf("X"),
        ),
    )

    // CR 604.1, 101.2: a static ability of the spell while it's on the stack
    @Test
    fun artfulScorching() = card(
        name = "Artful Scorching",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Artful Scorching deals 4 damage to any target.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, this spell can't be countered.
        """,
    ) parsesTo abilities(
        spell(damage(4, toAny), targets = listOf(anyTarget)),
        Ability.Static(listOf(Mechanic.CantBeCountered), affects = Affected.Objects(Objects.Self), condition = spellMastery, abilityWord = SPELL_MASTERY),
    )

    // CR 608.2c: the later sentence changes how many may be chosen; the rest go to the graveyard
    @Test
    fun callTheDen() = card(
        name = "Call the Den",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Reveal the top five cards of your library. You may put a creature card from among them into your hand. Put the rest into your graveyard.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, put up to two creature cards from among the revealed cards into your hand instead of one.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(topOfLibrary(n(5)), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), Value.If(spellMastery, n(2), n(1)), from = bound("seen")), bind = "chosen", chooser = Players.You),
            move(bound("chosen"), Zone.Hand),
            move(Objects.Except(bound("seen"), bound("chosen")), Zone.Graveyard),
        ),
    )

    // CR 614.1c, 122.6: the counters are put on it as it enters
    @Test
    fun graveboundAccord() = card(
        name = "Gravebound Accord",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            Put target creature card from a graveyard onto the battlefield under your control.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, that creature enters with two additional +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(spellMastery,
                doing(Effect.Move(target("card"), Destination(Zone.Battlefield, controller = Players.You, counters = listOf(CountersToPut(p1p1, n(2)))))),
                otherwise = listOf(move(target("card"), Zone.Battlefield, controller = Players.You))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))),
        ),
    )

    // CR 701.23d: up to that many; one onto the battlefield, every other one into the hand
    @Test
    fun pilgrimOfTheDeepGrove() = card(
        name = "Pilgrim of the Deep Grove",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            Search your library for up to two basic Forest cards, reveal those cards, and put one onto the battlefield tapped and the rest into your hand. Then shuffle.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, search your library for up to three basic Forest cards instead of two.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(spellMastery, search(basicForest, max = 3, reveal = true), otherwise = listOf(search(basicForest, max = 2, reveal = true))),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = bound("found")), bind = "chosen", chooser = Players.You),
            move(bound("chosen"), Zone.Battlefield, tapped = true),
            move(Objects.Except(bound("found"), bound("chosen")), Zone.Hand),
            shuffle,
        ),
    )

    // CR 707.10, 707.10c: new targets because the text says so; a spell that can't be countered wasn't countered this way (CR 101.2)
    @Test
    fun mindsBacklash() = card(
        name = "Mind's Backlash",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Counter target instant or sorcery spell that targets you.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, you may copy the spell countered this way. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            ifThen(Condition.And(listOf(spellMastery, Condition.Not(Condition.ObjectMatches(target("spell"), inZone(Zone.Stack))))),
                Step.May(listOf(doing(Effect.CopySpell(target("spell"), Players.You, newTargets = true))), player = Players.You)),
            targets = listOf(slot("spell", and(instantOrSorcery, spellFilter, ObjectFilter.Targets(players = Players.You)))),
        ),
    )

    // CR 608.2h: the controller of the creature the paragraph before damaged
    @Test
    fun ragingCinderstorm() = card(
        name = "Raging Cinderstorm",
        cost = "{X}{R}{R}",
        type = "Instant",
        text = """
            Raging Cinderstorm deals X damage to target creature.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, Raging Cinderstorm also deals X damage to that creature's controller.
        """,
    ) parsesTo abilities(
        spell(
            damage(Value.Announced("X"), toObjects(target("creature"))),
            ifThen(spellMastery, damage(Value.Announced("X"), Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature)),
            announced = listOf("X"),
        ),
    )

    // CR 502.3, 611.2: each through its own controller's next untap step
    @Test
    fun lullTheWatch() = card(
        name = "Lull the Watch",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Tap up to two target creatures.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, those creatures don't untap during their controllers' next untap steps.
        """,
    ) parsesTo abilities(
        spell(
            tapIt(target("creatures")),
            ifThen(spellMastery, doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creatures")))))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2)),
        ),
    )

    // CR 608.2g: cast as this resolves; 701.20a; the cards not cast go to the graveyard
    @Test
    fun giftOfTheMindreader() {
        val revealed = bound("revealed")
        fun castUpTo(count: Int) = doing(Effect.Cast(revealed, PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = count, resultingSpell = instantOrSorcery))
        card(
            name = "Gift of the Mindreader",
            cost = "{2}{U}{U}",
            type = "Sorcery",
            text = """
                Target opponent reveals the top seven cards of their library. You may cast an instant or sorcery spell from among them without paying its mana cost. Then that player puts the rest into their graveyard.
                Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, you may cast up to two instant and/or sorcery spells from among the revealed cards instead of one.
            """,
        ) parsesTo abilities(
            spell(
                doing(Effect.Reveal(topOfLibrary(n(7), Players.Target("opponent")), bind = "revealed")),
                ifThen(spellMastery, castUpTo(2), otherwise = listOf(castUpTo(1))),
                move(Objects.Where(revealed, inZone(Zone.Library)), Zone.Graveyard),
                targets = listOf(targetOpponent),
            ),
        )
    }

    // CR 106.4: mana added as the spell resolves
    @Test
    fun shadowedPlea() = card(
        name = "Shadowed Plea",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """
            Search your library for a card, put that card into your hand, then shuffle.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, add {B}{B}{B}.
        """,
    ) parsesTo abilities(
        spell(search(cardFilter), move(bound("found"), Zone.Hand), shuffle),
        mastery(doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}{B}{B}")!!)), Players.You))),
    )

    // CR 608.2c: one amount of damage or the other
    @Test
    fun kindledReflex() = card(
        name = "Kindled Reflex",
        cost = "{R}",
        type = "Instant",
        text = """
            Kindled Reflex deals 2 damage to target creature.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, Kindled Reflex deals 3 damage instead.
        """,
    ) parsesTo abilities(
        Ability.Spell(
            Instructions(
                targets = listOf(slot("creature", creature)),
                steps = listOf(ifThen(spellMastery, damage(3, toObjects(target("creature"))), otherwise = listOf(damage(2, toObjects(target("creature")))))),
            ),
            abilityWord = SPELL_MASTERY,
        ),
    )

    // CR 611.2c: the creatures you control as it resolves, the tokens just created among them
    @Test
    fun marshalsBulwark() = card(
        name = "Marshal's Bulwark",
        cost = "{5}{W}{W}",
        type = "Instant",
        text = """
            Create four 2/2 white Knight creature tokens with vigilance.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, creatures you control gain indestructible until end of turn.
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance)), n(4))),
        mastery(gains(Objects.Each(creatureYouControl), Keyword.Indestructible)),
    )

    // CR 608.2c: "those creatures" are the ones the paragraph before affected
    @Test
    fun hopliteManeuvers() = card(
        name = "Hoplite Maneuvers",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = """
            Creatures you control get +2/+1 until end of turn.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, those creatures also gain vigilance until end of turn. (Attacking doesn't cause them to tap.)
        """,
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(creatureYouControl), 2, 1),
            ifThen(spellMastery, gains(Objects.Each(creatureYouControl), Keyword.Vigilance)),
        ),
    )

    // CR 702.8a, 601.3b: as though it had flash while the condition holds
    @Test
    fun suddenVerdict() = card(
        name = "Sudden Verdict",
        cost = "{1}{W}",
        type = "Sorcery",
        text = """
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, you may cast this spell as though it had flash. (You may cast it any time you could cast an instant.)
            Destroy target tapped creature.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.InstantSpeed), affects = Affected.Objects(Objects.Self), condition = spellMastery, abilityWord = SPELL_MASTERY),
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 119.3
    @Test
    fun uncleanAppetite() = card(
        name = "Unclean Appetite",
        cost = "{3}{B}{B}",
        type = "Instant",
        text = """
            Destroy target creature.
            Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard, you gain 2 life.
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
        mastery(gainLife(2)),
    )
}
