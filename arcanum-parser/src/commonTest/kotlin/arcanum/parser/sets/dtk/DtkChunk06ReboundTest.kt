package arcanum.parser.sets.dtk

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 06: spells with rebound (CR 702.88). */
class DtkChunk06ReboundTest {
    private val rebound = "Rebound (If you cast this spell from your hand, exile it as it resolves. At the beginning of your next upkeep, " +
        "you may cast this card from exile without paying its mana cost.)"
    private val itsController = Players.ControllerOf(target("creature"))

    // CR 608.2c, 608.2h ("that player" is the exiled creature's controller, as it last existed), 701.20a, 110.2a (that player puts the card
    // onto the battlefield, so it's theirs to control), 701.24a
    @Test
    fun graciousReturning() = card(
        name = "Gracious Returning",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Exile target creature an opponent controls. That player reveals cards from the top of their library until a creature card is revealed. The player puts that card onto the battlefield, then shuffles the rest into their library.
            $rebound
        """,
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile),
            doing(Effect.RevealUntil(creature, itsController, n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Battlefield, controller = itsController),
            move(Objects.Bound("rest"), Zone.Library),
            doing(Effect.Shuffle(itsController)),
            targets = listOf(slot("creature", creatureOpponentControls))),
        Keyword.Rebound,
    )

    // CR 613.4c, 702.88a
    @Test
    fun cunningParry() = card(
        name = "Cunning Parry",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Target creature gets +2/+2 until end of turn.
            $rebound
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
        Keyword.Rebound,
    )

    // CR 702.16a, 608.2d: the colour is chosen as the spell resolves
    @Test
    fun stillTheSpirit() = card(
        name = "Still the Spirit",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Target creature you control gains protection from the color of your choice until end of turn.
            $rebound
        """,
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("creature", creatureYouControl))),
        Keyword.Rebound,
    )

    // CR 611.2c, 613.4c
    @Test
    fun wiseMastersEdict() = card(
        name = "Wise Master's Edict",
        cost = "{3}{W}",
        type = "Sorcery",
        text = """
            Creatures you control get +2/+1 until end of turn.
            $rebound
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 2, 1)),
        Keyword.Rebound,
    )

    // CR 701.26a, 502.3
    @Test
    fun frostOfTheElder() = card(
        name = "Frost of the Elder",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            $rebound
        """,
    ) parsesTo abilities(
        spell(
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, itsController))),
            targets = listOf(slot("creature", creature))),
        Keyword.Rebound,
    )

    // CR 111.3, 111.4
    @Test
    fun elderDragonsCall() = card(
        name = "Elder Dragon's Call",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = """
            Create a 2/2 blue Djinn Monk creature token with flying.
            $rebound
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Djinn Monk", listOf(Color.Blue), 2, 2, listOf(Keyword.Flying)))),
        Keyword.Rebound,
    )

    // CR 110.4a: a permanent card, of any permanent type
    @Test
    fun longWayHome() = card(
        name = "Long Way Homeward",
        cost = "{5}{W}{W}",
        type = "Sorcery",
        text = """
            Return target permanent card from your graveyard to the battlefield.
            $rebound
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(permanentCard)))),
        Keyword.Rebound,
    )

    // CR 608.2c; one card on the bottom needs no order (CR 401.4)
    @Test
    fun visionPastVision() = card(
        name = "Vision Past Vision",
        cost = "{3}{U}",
        type = "Sorcery",
        text = """
            Look at the top two cards of your library. Put one of them into your hand and the other on the bottom of your library.
            $rebound
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1)))),
        Keyword.Rebound,
    )

    // CR 613.4c, 509.1b: both changes in one effect until end of turn
    @Test
    fun tricksterStrike() = card(
        name = "Unseen Heel Strike",
        cost = "{3}{U}",
        type = "Sorcery",
        text = """
            Target creature gets +2/+0 until end of turn and can't be blocked this turn.
            $rebound
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 0, Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
        Keyword.Rebound,
    )

    // CR 400.3: its owner's hand
    @Test
    fun nullGale() = card(
        name = "Null Gale",
        cost = "{4}{U}",
        type = "Sorcery",
        text = """
            Return target nonland permanent to its owner's hand.
            $rebound
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        Keyword.Rebound,
    )
}
