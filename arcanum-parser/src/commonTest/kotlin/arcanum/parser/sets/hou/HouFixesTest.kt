package arcanum.parser.sets.hou

import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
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

    // CR 400.7j: "that card" is found where it went, so its name isn't narrowed
    @Test
    fun theCardExiledAndReturnedKeepsItsName() = card(
        name = "Mirage Slip", cost = "{1}{U}", type = "Instant",
        text = "Exile target creature you control, then return that card to the battlefield under its owner's control. If a Pirate was exiled this way, draw a card.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), sub("Pirate")), draw(1)),
            targets = listOf(slot("creature", and(creature, you)))),
    )
}
