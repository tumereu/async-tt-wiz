package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation's fixes: "exiled (returned) this way" names only the objects that really went there ([Effect.Move.arrivedOnly]). */
class HouFixesTest {
    private val sphinx = creatureToken("Sphinx", listOf(Color.Blue), 4, 4, listOf(Keyword.Flying))

    // CR 608.2c, 614.6: a creature a replacement effect put elsewhere wasn't exiled this way; its last controller gets the token (CR 608.2h)
    @Test
    fun forEachCreatureExiledThisWayItsControllerCreates() = card(
        name = "Remaking of the Hour", cost = "{2}{U}", type = "Instant",
        text = "Exile any number of target creatures. For each creature exiled this way, its controller creates a 4/4 blue Sphinx creature token with flying.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("creatures"), Destination(Zone.Exile), preBind = "permanent", postBind = "exiled", arrivedOnly = true)),
            Step.ForEach(Each.Objects(Objects.Bound("permanent")), "each", listOf(doing(Effect.CreateToken(sphinx, n(1),
                Players.ControllerOf(Objects.Bound("each")))))),
            targets = listOf(slot("creatures", and(creature), min = 0, max = null))),
    )

    // CR 608.2c, 614.6: an unearthed permanent exiled instead (CR 702.84a) wasn't returned
    @Test
    fun ifAPermanentWasReturnedThisWay() = card(
        name = "Beckoning Pixie", cost = "{W}", type = "Creature — Faerie", pt = "1/1",
        text = "When this creature enters, return up to one target non-Faerie, nonland permanent you control to its owner's hand. If a permanent was returned this way, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        triggered(enters(ObjectFilter.Is(Objects.Self)),
            doing(Effect.Move(target("permanent"), Destination(Zone.Hand), postBind = "returned", arrivedOnly = true)),
            ifThen(Condition.NonEmpty("returned"), counters(Objects.Self)),
            targets = listOf(slot("permanent", and(not(sub("Faerie")), nonland, permanentFilter, you), min = 0))),
    )

    // CR 608.2c, 608.2h, 614.6: the land as it last existed, if it was really returned
    @Test
    fun ifAnotherDesertWasReturnedThisWay() = card(
        name = "Sunken Archway", cost = null, type = "Land — Desert",
        text = "When this land enters, return a land you control to its owner's hand. If another Desert was returned this way, surveil 1.",
    ) parsesTo abilities(
        triggered(enters(ObjectFilter.Is(Objects.Self)),
            Step.Choose(arcanum.api.Choice.Objects(and(land, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand), preBind = "returned", arrivedOnly = true)),
            ifThen(Condition.ObjectMatches(Objects.Bound("returned"), and(not(ObjectFilter.Is(Objects.Self)), sub("Desert"))),
                doing(Effect.Surveil(Players.You, n(1))))),
    )

    // CR 400.7j, 614.6: "that card" is found where it went, but only one really exiled was "exiled this way": two names; CR 109.2, 608.2i: "a Pirate" is the
    // permanent as it last was on the battlefield, not the card in exile
    @Test
    fun theCardExiledAndReturnedKeepsItsName() = card(
        name = "Mirage Slip", cost = "{1}{U}", type = "Instant",
        text = "Exile target creature you control, then return that card to the battlefield under its owner's control. If a Pirate was exiled this way, draw a card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("creature"), Destination(Zone.Exile), postBind = "exiled", arrivedBind = "permanents exiled this way")),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("permanents exiled this way"), sub("Pirate"))), Comparison.AtLeast, n(1)), draw(1)),
            targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 614.6: what is counted after the move is only what was really exiled
    @Test
    fun forEachCardExiledThisWay() = card(
        name = "Crypt Foray", cost = "{2}{B}", type = "Instant",
        text = "Exile all creature cards from target player's graveyard. You gain 3 life for each card exiled this way.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(Objects.Each(ObjectFilter.And(listOf(creature, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))))),
                Destination(Zone.Exile), postBind = "exiled", arrivedOnly = true)),
            doing(Effect.GainLife(Players.You, Value.Times(Value.Count(Objects.Bound("exiled")), 3))),
            targets = listOf(TargetSlot("player", TargetKind.Players(PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 614.6: the card chosen may not have reached the hand (a commander, CR 903.9b): a name of its own for the one that did
    @Test
    fun ifYouDidntPutACardIntoYourHandThisWay() = card(
        name = "Foray Awaits", cost = "{1}{G}", type = "Sorcery",
        text = "Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the " +
            "bottom of your library in a random order. If you didn't put a card into your hand this way, draw a card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand), preBind = "put into hand this way", arrivedOnly = true)),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            ifThen(Condition.Not(Condition.NonEmpty("put into hand this way")), draw(1))),
    )

    // CR 614.6: a shuffle into the library counts what arrived there (a commander may go to the command zone instead, CR 903.9b)
    @Test
    fun forEachCardShuffledIntoYourLibraryThisWay() = card(
        name = "Hourglass Tonic", cost = "{1}", type = "Artifact",
        text = "{5}, {T}, Exile this artifact: Shuffle all nonland cards from your graveyard into your library. You gain life equal to the number of cards " +
            "shuffled into your library this way.",
    ) parsesTo abilities(
        activated(cost(mana("{5}"), tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            doing(Effect.Move(Objects.Each(ObjectFilter.And(listOf(nonland, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                Destination(Zone.Library), postBind = "shuffled", arrivedOnly = true)),
            doing(Effect.Shuffle(Players.You)),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Bound("shuffled"))))),
    )

    // CR 101.4, 122.6: each player decides, chooses and puts the counters; CR 508.1c, 611.2c: those who did can't attack you
    @Test
    fun eachPlayerMayPutCounters() = card(
        name = "Oasis Advocate", cost = "{2}{W}", type = "Creature — Human Advisor", pt = "1/4",
        text = "At the beginning of your upkeep, each player may put two +1/+1 counters on a creature they control. If a player does, creatures that player " +
            "controls can't attack you or planeswalkers you control until your next turn.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(ObjectFilter.And(listOf(creature, inZone(Zone.Battlefield), theirs)), n(0), n(1)), bind = "chosen", chooser = Players.Bound("player")),
                doing(Effect.PutCounters(Objects.Bound("chosen"), p1p1, n(2), by = Players.Bound("player"), postBind = "countered")),
                ifThen(Condition.NonEmpty("countered"), doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(Recipients(
                    objects = Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Planeswalker), you))), players = Players.You))),
                    Affected.Objects(Objects.Each(ObjectFilter.And(listOf(creature, theirs)))), Duration.UntilYourNextTurn)))))),
    )
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))

    // CR 400.7j, 614.6: each of the permanents those cards became, not one exiled instead; its counter is put on that permanent
    @Test
    fun forEachCreaturePutOntoTheBattlefieldThisWay() = card(
        name = "Feast of the Hour", cost = "{3}{G}", type = "Sorcery",
        text = "Look at the top five cards of your library. You may put any number of creature cards from among them onto the battlefield. Put the rest on the bottom of your library in a random order. For each creature put onto the battlefield this way, put a +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), null, from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield), postBind = "put onto the battlefield this way", arrivedOnly = true)),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            Step.ForEach(Each.Objects(Objects.Where(Objects.Bound("put onto the battlefield this way"), creature)), "permanent", listOf(counters(Objects.Bound("permanent")))),
        ),
    )
}
