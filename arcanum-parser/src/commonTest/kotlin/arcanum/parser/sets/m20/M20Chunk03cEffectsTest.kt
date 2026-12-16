package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 03c: one card of each of several kinds revealed from the top cards, a creature exiled with its namesakes from hand and graveyard,
 * a planeswalker's card from outside the game, a search for a card named like another creature, "permanents you don't own", a creature that
 * doesn't untap while you control this one, a copy of the next instant, sorcery or loyalty ability, and a trigger on you and/or your permanents
 * becoming targets. */
class M20Chunk03cEffectsTest {
    private fun bound(name: String) = Objects.Bound(name)
    private val seen = bound("seen")
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private fun top(n: Int) = Objects.LibraryCards(Players.You, Value.Fixed(n), fromTop = true)

    // CR 701.20 (looked at, revealed only when taken), 608.2c (one card of each kind, each a different card), 401.4 (the rest in a random order)
    @Test
    fun kaaliaZenithSeeker() = card(
        name = "Vessa, Zenith Caller",
        cost = "{R}{W}{B}",
        type = "Legendary Creature — Human Cleric",
        pt = "3/3",
        text = """
            Flying, vigilance
            When Vessa enters, look at the top six cards of your library. You may reveal an Angel card, a Demon card, and/or a Dragon card from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        triggered(entersSelf,
            doing(Effect.LookAt(top(6), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(sub("Angel"), min = n(0), max = n(1), from = seen), bind = "revealed 1", chooser = Players.You),
            Step.Choose(Choice.Objects(sub("Demon"), min = n(0), max = n(1), from = Objects.Except(seen, Objects.Union(listOf(bound("revealed 1"))))),
                bind = "revealed 2", chooser = Players.You),
            Step.Choose(Choice.Objects(sub("Dragon"), min = n(0), max = n(1),
                from = Objects.Except(seen, Objects.Union(listOf(bound("revealed 1"), bound("revealed 2"))))), bind = "revealed 3", chooser = Players.You),
            Step.Bind(Objects.Union(listOf(bound("revealed 1"), bound("revealed 2"), bound("revealed 3"))), "revealed"),
            doing(Effect.Reveal(bound("revealed"))),
            move(bound("revealed"), Zone.Hand),
            doing(Effect.Move(Objects.Except(seen, bound("revealed")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 406.2 (exiled at once), 201.2 (the same name), 608.2h (the target's name and controller as it last existed), 701.20a (reveal)
    @Test
    fun legionsEnd() = card(
        name = "Phalanx Erasure",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Exile target creature an opponent controls with mana value 2 or less and all other creatures that player controls with the same name as that creature. Then that player reveals their hand and exiles all cards with that name from their hand and graveyard.",
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(target("creature"), Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature, ObjectFilter.SameNameAs(target("creature")),
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))))), Zone.Exile),
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))))),
            move(Objects.Each(and(ObjectFilter.SameNameAs(target("creature")), or(inZone(Zone.Hand), inZone(Zone.Graveyard)),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))), Zone.Exile),
            targets = listOf(slot("creature", and(creature, opponents, manaValue(Comparison.AtMost, 2)))),
        ),
    )

    // CR 122.1, 601.2d (two counters divided among up to two targets), 400.11 (a card from outside the game), 606 (loyalty abilities)
    @Test
    fun vivienArkbowRanger() = card(
        name = "Vela, Arkbow Warden",
        cost = "{1}{G}{G}{G}",
        type = "Legendary Planeswalker — Vivien",
        loyalty = "4",
        text = """
            [+1]: Distribute two +1/+1 counters among up to two target creatures. They gain trample until end of turn.
            [−3]: Target creature you control deals damage equal to its power to target creature or planeswalker.
            [−5]: You may reveal a creature card you own from outside the game and put it into your hand.
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creatures"), Value.DividedShare), gains(target("creatures"), Keyword.Trample),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creature), min = n(0), max = n(2), divided = n(2)))),
        loyalty(-3, damage(power(target("creature")), toObjects(target("permanent")), target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("permanent", or(creature, planeswalker)))),
        loyalty(-5,
            Step.Choose(Choice.Objects(creature, min = n(0), max = n(1),
                from = Objects.Each(and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)))), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(bound("chosen"))),
            move(bound("chosen"), Zone.Hand)),
    )

    // CR 701.23a, 201.2 (a card sharing its name with one of your other creatures), 603.5 (may)
    @Test
    fun patternMatcher() = card(
        name = "Echo Seeker Golem",
        cost = "{4}",
        type = "Artifact Creature — Golem",
        pt = "3/3",
        text = "When this creature enters, you may search your library for a card with the same name as another creature you control, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            search(and(cardFilter, ObjectFilter.SameNameAs(Objects.Each(and(another, creature, you)))), reveal = true),
            move(bound("found"), Zone.Hand),
            shuffle), player = Players.You)),
    )

    // CR 108.3, 108.4 (controlled but owned by another player), 603.4 (intervening if)
    @Test
    fun agentOfTreachery() = card(
        name = "Envoy of Perfidy",
        cost = "{5}{U}{U}",
        type = "Creature — Human Rogue",
        pt = "2/3",
        text = """
            When this creature enters, gain control of target permanent.
            At the beginning of your end step, if you control three or more permanents you don't own, draw three cards.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")), Duration.Indefinitely)), targets = listOf(slot("permanent", permanentFilter))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), draw(3),
            interveningIf = Condition.Exists(and(permanentFilter, not(ObjectFilter.OwnedBy(PlayerFilter.You)), you), atLeast = 3)),
    )

    // CR 502.3 (doesn't untap), 611.2b (for as long as you control this creature: ends when you lose control of it or it leaves)
    @Test
    fun dungeonGeists() = card(
        name = "Cellar Wraiths",
        cost = "{2}{U}{U}",
        type = "Creature — Spirit",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's untap step for as long as you control this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 603.7c (a delayed trigger, once), 707.10 (copies of a spell or an ability), 707.10c (new targets), 606 (loyalty abilities)
    @Test
    fun repeatedReverberation() = card(
        name = "Echoing Resonance",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = "When you next cast an instant spell, cast a sorcery spell, or activate a loyalty ability this turn, copy that spell or ability twice. You may choose new targets for the copies.",
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(
            Trigger.On(listOf(EventPattern.Cast(instant, PlayerFilter.You), EventPattern.Cast(sorcery, PlayerFilter.You),
                EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, kind = AbilityKind.Loyalty))),
            Instructions(steps = listOf(Step.Repeat(n(2), listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))))),
            duration = Duration.EndOfTurn))),
    )

    // CR 103.6 (begins the game on the battlefield); 603.2c (once for each spell or ability, however many of you and your permanents it targets),
    // 115.10, 608.2h (that player: the controller of that spell or ability)
    @Test
    fun leylineOfCombustion() = card(
        name = "Leyline of Cinders",
        cost = "{2}{R}{R}",
        type = "Enchantment",
        text = """
            If this card is in your opening hand, you may begin the game with it on the battlefield.
            Whenever you and/or at least one permanent you control becomes the target of a spell or ability an opponent controls, this enchantment deals 2 damage to that player.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.MayBeginOnBattlefield), affects = Affected.Objects(Objects.Self), functionsIn = listOf(Zone.Hand)),
        triggered(Trigger.On(listOf(EventPattern.BecomesTarget(and(permanentFilter, you), opponents, players = PlayerFilter.You)), oneOrMore = true),
            damage(2, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Source))))),
    )
}
