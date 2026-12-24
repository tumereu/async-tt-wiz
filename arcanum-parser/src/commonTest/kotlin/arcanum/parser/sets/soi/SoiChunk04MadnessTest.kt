package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 04: madness (CR 702.35), with the spells that do something else, X included, when their madness cost was paid
 * (CR 107.3a, 601.2b): another amount divided among the same targets, another number of the same tokens, another limit for the same target.
 */
class SoiChunk04MadnessTest {
    private val x: Value = Value.Announced("X")
    private val targeted: Objects = target("creature")
    private fun paid(keyword: KeywordKind): Condition = Condition.Paid(keyword, times = 1, of = Objects.Self)
    private fun tokens(count: Value, tapped: Boolean = false): Step = doing(Effect.CreateToken(zombie, count, Players.You, tapped = tapped))
    /** "Gain control of target creature" (no duration, CR 611.2a) */
    private val control: Step = doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(targeted), Duration.Indefinitely))
    private fun toughnessOf(objects: Objects, comparison: Comparison, value: Value): Condition =
        Condition.ObjectMatches(objects, ObjectFilter.Toughness(comparison, value))
    private fun anyNumberDividing(amount: Value) = anyTarget.copy(min = n(0), max = null, divided = amount)

    // ---- "If this spell's madness cost was paid"

    // CR 601.2b-d, 107.3a: the cost paid and X are announced before the targets and the division of the damage among them
    @Test
    fun vessarasSentence() = card(
        name = "Vessara's Sentence",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Madness {X}{R} $MADNESS_TEXT
            Vessara's Sentence deals 2 damage divided as you choose among any number of targets. If this spell's madness cost was paid, it deals X damage divided as you choose among those permanents and/or players instead.
        """,
    ) parsesTo abilities(
        madness("{X}{R}"),
        spell(damage(Value.DividedShare, toAny), targets = listOf(anyNumberDividing(Value.If(madnessPaid, x, n(2))))),
    )

    // CR 608.2c: "instead" replaces the whole sentence; "those tokens" are tapped too
    @Test
    fun outOfTheCellarDark() = card(
        name = "Out of the Cellar Dark",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """
            Madness {X}{B}{B} $MADNESS_TEXT
            Create three tapped 2/2 black Zombie creature tokens and you gain 3 life. If this spell's madness cost was paid, instead create X of those tokens and you gain X life.
        """,
    ) parsesTo abilities(
        madness("{X}{B}{B}"),
        spell(ifThen(madnessPaid, tokens(x, tapped = true), doing(Effect.GainLife(Players.You, x)),
            otherwise = listOf(tokens(n(3), tapped = true), gainLife(3)))),
    )

    // CR 608.2c: the target's toughness is judged as the spell resolves, so any creature may be targeted (CR 115.1a); CR 611.2a: for good
    @Test
    fun embracedByTheChoir() = card(
        name = "Embraced by the Choir",
        cost = "{2}{U}{U}",
        type = "Sorcery",
        text = """
            Madness {X}{U}{U} $MADNESS_TEXT
            Gain control of target creature if its toughness is 2 or less. If this spell's madness cost was paid, instead gain control of that creature if its toughness is X or less.
        """,
    ) parsesTo abilities(
        madness("{X}{U}{U}"),
        spell(ifThen(madnessPaid, ifThen(toughnessOf(targeted, Comparison.AtMost, x), control),
            otherwise = listOf(ifThen(toughnessOf(targeted, Comparison.AtMost, n(2)), control))),
            targets = listOf(slot("creature", creature))),
    )

    // ---- The same wordings with other words

    // CR 601.2d, 702.33d: a number instead of X, the card's name instead of "it"
    @Test
    fun aKickedSpellDividesAnotherNumber() = card(
        name = "Splintering Verdict",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Kicker {2}{R}
            Splintering Verdict deals 2 damage divided as you choose among any number of target creatures. If this spell was kicked, Splintering Verdict deals 5 damage divided as you choose among those creatures instead.
        """,
    ) parsesTo abilities(
        Keyword.Kicker(listOf(manaCost("{2}{R}"))),
        spell(damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = Value.If(paid(Keyword.Kicker.Kind), n(5), n(2))))),
    )

    // CR 608.2c: a number of those tokens and nothing after them
    @Test
    fun anotherConditionCreatesMoreOfThoseTokens() = card(
        name = "Shallow Burials",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Create a 2/2 black Zombie creature token. If you control a Vampire, instead create four of those tokens.",
    ) parsesTo abilities(
        spell(ifThen(Condition.Exists(and(sub("Vampire"), you), atLeast = 1), tokens(n(4)), otherwise = listOf(tokens(n(1))))),
    )

    // CR 702.94a, 107.3a: a miracle cost is paid the same way, and has its X announced too
    @Test
    fun aMiracleCostWithX() = card(
        name = "Dawnlit Omen",
        cost = "{4}{W}",
        type = "Sorcery",
        text = """
            You gain 3 life. If this spell's miracle cost was paid, you gain X life instead.
            Miracle {X}{W} (You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)
        """,
    ) parsesTo abilities(
        spell(ifThen(paid(Keyword.Miracle.Kind), doing(Effect.GainLife(Players.You, x)), otherwise = listOf(gainLife(3)))),
        Keyword.Miracle(manaCost("{X}{W}")),
    )

    // CR 702.35a-b, 603.4: a creature cast for its madness cost says so as it enters
    @Test
    fun aCreatureSaysItsMadnessCostWasPaid() = card(
        name = "Crypt Rummager",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            Madness {1}{B} $MADNESS_TEXT
            When this creature enters, if its madness cost was paid, you may return target creature card from a graveyard to its owner's hand.
        """,
    ) parsesTo abilities(
        madness("{1}{B}"),
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You),
            targets = listOf(slot("card", and(creature, ObjectFilter.InZone(Zone.Graveyard)))), interveningIf = madnessPaid),
    )

    // CR 702.119a, 608.2h: an X that is a number of the creature sacrificed for emerge, which no ability of the permanent can name: the line stays unread
    // rather than make X of nothing
    @Test
    fun anXOfTheCreatureSacrificedForEmergeStaysUnread() = card(
        name = "Shedling Brood",
        cost = "{3}{W}",
        type = "Creature — Alien",
        pt = "2/2",
        text = """
            Emerge {5}{W} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)
            When this creature enters, create a 2/2 white Alien creature token. If this creature's emerge cost was paid, instead create X of those tokens, where X is the sacrificed creature's toughness.
        """,
    ) parsesTo abilities(
        Keyword.Emerge(manaCost("{5}{W}")),
        Ability.Unparsed("When this creature enters, create a 2/2 white Alien creature token. If this creature's emerge cost was paid, " +
            "instead create X of those tokens, where X is the sacrificed creature's toughness."),
    )

    // CR 608.2c, 613.4: "that creature's toughness", another comparison, as the ability of a permanent resolves
    @Test
    fun anAbilityJudgesToughness() = card(
        name = "Cellar Appraiser",
        cost = "{2}{B}",
        type = "Creature — Human Rogue",
        pt = "2/2",
        text = "When this creature enters, put a -1/-1 counter on target creature. Then draw a card if that creature's toughness is 1 or greater.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(targeted, kind = arcanum.api.CounterKind.PowerToughness(-1, -1)),
            ifThen(toughnessOf(targeted, Comparison.AtLeast, n(1)), draw(1)), targets = listOf(slot("creature", creature))),
    )

    // ---- The other madness cards

    @Test
    fun titheOfTheThroat() = card(
        name = "Tithe of the Throat",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent loses 3 life and you gain 3 life.
            Madness {B} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        spell(loseLife(3, Players.Target("opponent")), gainLife(3), targets = listOf(targetOpponent)),
        madness("{B}"),
    )

    // CR 603.4: the intervening "if" is about the player whose upkeep it is
    @Test
    fun sanatoriumCaller() = card(
        name = "Sanatorium Caller",
        cost = "{1}{B}",
        type = "Creature — Vampire Wizard",
        pt = "3/1",
        text = """
            At the beginning of each player's upkeep, if that player has no cards in hand, you draw a card and you lose 1 life.
            Madness {1}{B} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), draw(1), loseLife(1),
            interveningIf = Condition.Compare(Value.HandSize(Players.EventPlayer), Comparison.AtMost, n(0))),
        madness("{1}{B}"),
    )

    @Test
    fun flayingSleet() = card(
        name = "Flaying Sleet",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            All creatures get -2/-2 until end of turn.
            Madness {2}{B} $MADNESS_TEXT
        """,
    ) parsesTo abilities(spell(pump(Objects.Each(creature), -2, -2)), madness("{2}{B}"))

    @Test
    fun redveinedVampire() = card(
        name = "Redveined Vampire",
        cost = "{2}{R}",
        type = "Creature — Vampire Berserker",
        pt = "4/1",
        text = """
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
            Madness {1}{R} $MADNESS_TEXT
        """,
    ) parsesTo abilities(triggered(combatDamageToAPlayer, counters(Objects.Self)), madness("{1}{R}"))

    @Test
    fun shatteredFocus() = card(
        name = "Shattered Focus",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            Madness {3}{U} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
        madness("{3}{U}"),
    )

    @Test
    fun kindledGrudge() = card(
        name = "Kindled Grudge",
        cost = "{1}{R}{R}",
        type = "Instant",
        text = """
            Kindled Grudge deals 3 damage to any target.
            Madness {R} $MADNESS_TEXT
        """,
    ) parsesTo abilities(spell(damage(3, toAny), targets = listOf(anyTarget)), madness("{R}"))

    @Test
    fun gravecallersErrand() = card(
        name = "Gravecaller's Errand",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            Create two 2/2 black Zombie creature tokens.
            Madness {2}{B} $MADNESS_TEXT
        """,
    ) parsesTo abilities(spell(tokens(n(2))), madness("{2}{B}"))

    @Test
    fun unrulyHeirs() = card(
        name = "Unruly Heirs",
        cost = "{3}{R}{R}",
        type = "Creature — Vampire",
        pt = "4/3",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            Madness {2}{R} $MADNESS_TEXT
        """,
    ) parsesTo abilities(Keyword.Haste, madness("{2}{R}"))

    @Test
    fun onlyADraft() = card(
        name = "Only a Draft",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Return target creature to its owner's hand.
            Madness {U} $MADNESS_TEXT
        """,
    ) parsesTo abilities(spell(move(targeted, Zone.Hand), targets = listOf(slot("creature", creature))), madness("{U}"))

    // CR 611.2a, 613.1b, 613.4c
    @Test
    fun venomousSuggestions() = card(
        name = "Venomous Suggestions",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Gain control of target creature until end of turn. Untap that creature. It gets +2/+0 and gains haste until end of turn.
            Madness {3}{R} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        spell(untilEndOfTurn(targeted, Mechanic.ControlledBy(Players.You)), untapIt(targeted), pump(targeted, 2, 0, has(Keyword.Haste)),
            targets = listOf(slot("creature", creature))),
        madness("{3}{R}"),
    )

    @Test
    fun butchersUrge() = card(
        name = "Butcher's Urge",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Destroy target tapped creature.
            Madness {1}{B} $MADNESS_TEXT
        """,
    ) parsesTo abilities(spell(destroy(targeted), targets = listOf(slot("creature", and(tapped, creature)))), madness("{1}{B}"))

    // CR 401.5: cards looked at
    @Test
    fun needlingDoubts() = card(
        name = "Needling Doubts",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
            Madness {1}{U} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Zone.Graveyard)),
        madness("{1}{U}"),
    )

    // CR 510.3a: "it" is the Vampire that dealt the damage
    @Test
    fun vossgradMasque() = card(
        name = "Vossgrad Masque",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            Attacking creatures you control have first strike.
            Whenever a Vampire you control deals combat damage to a player, put a +1/+1 counter on it.
            Madness {2}{R} $MADNESS_TEXT
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), affects = Objects.Each(and(attacking, creature, you))),
        triggered(on(EventPattern.Damage(and(sub("Vampire"), you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            counters(Objects.EventObject(EventRole.Source))),
        madness("{2}{R}"),
    )

    @Test
    fun siblingsOfHarrowManor() = card(
        name = "Siblings of Harrow Manor",
        cost = "{4}{B}",
        type = "Creature — Vampire",
        pt = "3/5",
        text = "Madness {2}{B} $MADNESS_TEXT",
    ) parsesTo abilities(madness("{2}{B}"))
}
