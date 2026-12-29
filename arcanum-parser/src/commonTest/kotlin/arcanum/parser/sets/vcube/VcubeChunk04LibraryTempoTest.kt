package arcanum.parser.sets.vcube

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.CostObjects
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modes
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 04: planeswalkers, libraries and blue tempo. */
class VcubeChunk04LibraryTempoTest {
    private val player = Players.Target("player")
    private val nonlandPermanent = and(nonland, permanentFilter)
    private fun cardsOf(who: Players, zone: Zone) = Objects.Each(and(inZone(zone), ObjectFilter.OwnedBy(PlayerFilter.Is(who))))
    private fun may(vararg steps: Step, who: Players = Players.You) = Step.May(steps.toList(), player = who)
    private fun gainControl(of: Objects) = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(of), Duration.Indefinitely))

    // CR 401.2 (the card looked at), 401.4 (any order), 701.24d (the library is shuffled with an empty hand too)
    @Test
    fun orlenTheThoughtSmith() = card(
        name = "Orlen, the Thought Smith",
        cost = "{2}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "3",
        text = """
            [+2]: Look at the top card of target player's library. You may put that card on the bottom of that player's library.
            [0]: Draw three cards, then put two cards from your hand on top of your library in any order.
            [−1]: Return target creature to its owner's hand.
            [−12]: Exile all cards from target player's library, then that player shuffles their hand into their library.
        """,
    ) parsesTo abilities(
        loyalty(2,
            Step.Do(Effect.LookAt(Objects.LibraryCards(player, n(1), fromTop = true), players = Players.You)),
            may(move(Objects.LibraryCards(player, n(1), fromTop = true), Zone.Library, position = -1)),
            targets = listOf(targetPlayer)),
        loyalty(0,
            draw(3),
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(2), n(2)), bind = "put", chooser = Players.You),
            move(Objects.Bound("put"), Zone.Library, position = 0)),
        loyalty(-1, move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
        loyalty(-12,
            move(cardsOf(player, Zone.Library), Zone.Exile),
            move(cardsOf(player, Zone.Hand), Zone.Library),
            Step.Do(Effect.Shuffle(player)),
            targets = listOf(targetPlayer)),
    )

    // CR 114.1 (the emblem), 601.2c (the permanents targeted as it was cast), 611.2a (for good)
    @Test
    fun vexorTheArtThief() = card(
        name = "Vexor, the Art Thief",
        cost = "{1}{U}{R}",
        type = "Legendary Planeswalker — Dack",
        loyalty = "3",
        text = """
            [+1]: Target player draws two cards, then discards two cards.
            [−2]: Gain control of target artifact.
            [−6]: You get an emblem with "Whenever you cast a spell that targets one or more permanents, gain control of those permanents."
        """,
    ) parsesTo abilities(
        loyalty(1, draw(2, player), discard(2, player), targets = listOf(targetPlayer)),
        loyalty(-2, gainControl(target("artifact")), targets = listOf(slot("artifact", artifact))),
        loyalty(-6, Step.Do(Effect.CreateEmblem(listOf(
            triggered(youCast(ObjectFilter.Targets(objects = Objects.Each(permanentFilter))),
                gainControl(Objects.Where(Objects.EventObject(EventRole.Targeted), permanentFilter))),
        ), players = Players.You))),
    )

    // CR 903.3a, 113.6n (the last line works only before the game), 603.12 (reflexive), 608.2h (the sacrificed creature as it last existed)
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun brannAndPip() = card(
        name = "Brann & Pip, Ageless Heroes",
        cost = "{2}{R}{G}",
        type = "Legendary Planeswalker — Minsc",
        loyalty = "3",
        text = """
            When Brann & Pip enters and at the beginning of your upkeep, you may create Pip, a legendary 1/1 red Hamster creature token with trample and haste.
            [+1]: Put three +1/+1 counters on up to one target creature with trample or haste.
            [−2]: Sacrifice a creature. When you do, Brann & Pip deals X damage to any target, where X is that creature's power. If the sacrificed creature was a Hamster, draw X cards.
            Brann & Pip, Ageless Heroes can be your commander.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.StepBegins(TurnStep.Upkeep, PlayerFilter.You))),
            may(create(TokenSpec.Defined(FaceDefinition("Pip", colorIndicator = listOf(Color.Red), supertypes = listOf(Supertype.Legendary),
                types = listOf(CardType.Creature), subtypes = listOf(Subtype("Hamster")), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
                abilities = listOf(Keyword.Trample, Keyword.Haste)))))),
        loyalty(1, counters(target("creature"), 3),
            targets = listOf(slot("creature", and(creature, or(kw(Keyword.Trample.kind), kw(Keyword.Haste.kind))), min = 0))),
        loyalty(-2,
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"), postBind = "done this way")),
            ifThen(Condition.NonEmpty("done this way"), reflexive(
                Step.BindValue(power(Objects.Bound("sacrificed")), "X"),
                damage(Value.Bound("X"), toAny),
                ifThen(Condition.ObjectMatches(Objects.Bound("sacrificed"), sub("Hamster")),
                    Step.Do(Effect.Draw(Players.You, Value.Bound("X")))),
                targets = listOf(anyTarget)))),
        Ability.Static(emptyList(), affects = Affected.Objects(Objects.Self), functionsIn = emptyList()),
    )

    // CR 702.122 (crew), 111.1
    @Test
    fun hoshunSkyEngine() = card(
        name = "Hoshun, Sky Engine",
        cost = "{2}{W}{U}",
        type = "Legendary Artifact — Vehicle",
        pt = "8/8",
        text = """
            {1}, {T}: Draw two cards, then discard a card. Create a 1/1 colorless Pilot creature token with "This token crews Vehicles as though its power were 2 greater."
            Crew 8 ${crewReminder(8)}
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), draw(2), discard(1),
            create(creatureToken("Pilot", emptyList(), 1, 1, abilities = listOf(static(Mechanic.PowerGreaterFor(Keyword.Crew.Kind, 2)))))),
        Keyword.Crew(8),
    )

    // CR 603.2 (the fourth such spell of the turn), 205.1b (it stays a Vehicle)
    @Test
    fun theWondrousCoupe() = card(
        name = "The Wondrous Coupe",
        cost = "{3}",
        type = "Legendary Artifact — Vehicle",
        pt = "4/4",
        text = """
            Flying
            Whenever you cast a noncreature spell, you may have The Wondrous Coupe become an artifact creature until end of turn.
            Whenever you cast your fourth noncreature spell each turn, you may sacrifice The Wondrous Coupe. If you do, create four 4/4 colorless Construct artifact creature tokens with flying and haste.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell), may(becomesArtifactCreature(Objects.Self))),
        triggered(Trigger.On(listOf(EventPattern.Cast(and(noncreatureSpell, spellFilter), PlayerFilter.You)), nthThisTurn = 4),
            Step.Pay(cost(CostPart.Sacrifice(CostObjects.Self)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Construct", emptyList(), 4, 4, abilities = listOf(Keyword.Flying, Keyword.Haste),
                types = listOf(CardType.Artifact, CardType.Creature)), count = n(4)))),
    )

    // CR 608.2h (its last controller), 707.2 (as it last existed)
    @Test
    fun sharedLikeness() = card(
        name = "Shared Likeness",
        cost = "{3}{W}{U}",
        type = "Sorcery",
        text = "Exile target nonland permanent. Each player other than its controller creates a token that's a copy of it.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(TokenSpec.CopyOf(target("permanent")), n(1),
                controller = Players.Each(PlayerFilter.Not(PlayerFilter.Is(Players.ControllerOf(target("permanent"))))))),
            targets = listOf(slot("permanent", nonlandPermanent)),
        ),
    )

    // CR 401.7 (the owner chooses), 603.2c (once for each library)
    @Test
    fun shenLuKeeperOfScrolls() = card(
        name = "Shen Lu, Keeper of Scrolls",
        cost = "{3}{U}{U}",
        type = "Legendary Creature — Bird Spirit",
        pt = "4/4",
        text = """
            Flying
            When Shen Lu enters, target nonland permanent's owner puts it into their library second from the top or on the bottom.
            Whenever one or more cards are put into a library from anywhere, create two 1/1 colorless Spirit creature tokens with "This token can't block or be blocked by non-Spirit creatures."
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.Choose(Choice.Option(listOf("second from the top", "bottom")), bind = "position", chooser = Players.OwnerOf(target("permanent"))),
            ifThen(Condition.Chose("position", "second from the top"), move(target("permanent"), Zone.Library, position = 1),
                otherwise = listOf(move(target("permanent"), Zone.Library, position = -1))),
            targets = listOf(slot("permanent", nonlandPermanent))),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(cardFilter, to = Zone.Library)), oneOrMore = true, batchPerPlayer = true),
            create(creatureToken("Spirit", emptyList(), 1, 1, abilities = listOf(static(
                Mechanic.CantBlock(and(not(sub("Spirit")), creature)), Mechanic.CantBeBlockedBy(and(not(sub("Spirit")), creature))))), count = n(2))),
    )

    // CR 107.3a (X announced), 401.7
    @Test
    fun abruptlyElsewhere() = card(
        name = "Abruptly Elsewhere",
        cost = "{X}{W}{W}",
        type = "Instant",
        text = "Put target nonland permanent into its owner's library just beneath the top X cards of that library.",
    ) parsesTo abilities(
        spell(Step.Do(Effect.Move(target("permanent"), Destination(Zone.Library, beneathTop = Value.Announced("X")))),
            targets = listOf(slot("permanent", nonlandPermanent)), announced = listOf("X")),
    )

    // CR 614.1a, 614.11, 504.1: every draw but the draw step's first is replaced
    @Test
    fun reefSnapper() = card(
        name = "Reef Snapper",
        cost = "{2}{U}",
        type = "Creature — Merfolk Pirate",
        pt = "3/2",
        text = """
            Flash
            If an opponent would draw a card except the first one they draw in each of their draw steps, instead you create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.Opponent, exceptFirstIn = TurnStep.Draw), instead = Instructions(steps = listOf(createTreasure())))),
    )

    // CR 700.2d (the same mode more than once)
    @Test
    fun riddlingConvergence() = card(
        name = "Riddling Convergence",
        cost = "{3}{U}{U}",
        type = "Instant",
        text = """
            Choose three. You may choose the same mode more than once.
            • Counter target spell unless its controller pays {3}.
            • Return target creature to its owner's hand.
            • Draw a card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = Modes(listOf(
            mode(Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Counter(target("spell")))),
                targets = listOf(slot("spell", spellFilter))),
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
            mode(draw(1)),
        ), min = 3, max = 3, repeatable = true, chooser = Players.You))),
    )

    // CR 707.10, 707.10c: the targeted player decides, and controls the copy
    @Test
    fun chainOfSoot() = card(
        name = "Chain of Soot",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Target player discards two cards. That player may copy this spell and may choose a new target for that copy.",
    ) parsesTo abilities(
        spell(discard(2, player), may(Step.Do(Effect.CopySpell(Objects.Self, controller = player, newTargets = true)), who = player),
            targets = listOf(targetPlayer)),
    )
}
