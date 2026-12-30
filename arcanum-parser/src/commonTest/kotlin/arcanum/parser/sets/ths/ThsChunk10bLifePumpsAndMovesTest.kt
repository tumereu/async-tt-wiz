package arcanum.parser.sets.ths

import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 10b: life lost and gained, a pump for one creature type, exiles and cards returned from the graveyard. */
class ThsChunk10bLifePumpsAndMovesTest {
    // CR 119.3, 608.2c: the life really lost, by every opponent together
    @Test
    fun almsbearerOfTheShore() = card(
        name = "Almsbearer of the Shore",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "1/4",
        text = "{2}{B}: Each opponent loses 1 life. You gain life equal to the life lost this way.",
    ) parsesTo abilities(
        activated(manaCost("{2}{B}"),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )

    // CR 613.1f, 613.4c: one static ability in two layers
    @Test
    fun bullwrathShaman() = card(
        name = "Bullwrath Shaman",
        cost = "{1}{R}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "2/3",
        text = """
            Trample
            Other Minotaur creatures you control get +1/+1 and have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(pt(1, 1), has(Keyword.Trample), affects = Objects.Each(and(another, sub("Minotaur"), creature, you))),
    )

    // CR 603.2: one ability with two events; "target permanent" may be a land, or the Archon itself
    @Test
    fun cinderArchon() = card(
        name = "Cinder Archon",
        cost = "{4}{W}{W}{B}{B}",
        type = "Creature — Archon",
        pt = "5/5",
        text = """
            Flying
            When this creature enters or dies, exile target permanent.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
        )), move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 601.2c, 608.2c, 608.2h, 614.6: exactly X targets; for each one that really went to exile, its last controller creates the Boar
    @Test
    fun riteOfTheSty() = card(
        name = "Rite of the Sty",
        cost = "{X}{U}{U}",
        type = "Sorcery",
        text = "Exile X target creatures. For each creature exiled this way, its controller creates a 2/2 green Boar creature token.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("creatures"), Destination(Zone.Exile), preBind = "permanent", postBind = "exiled", arrivedOnly = true)),
            Step.ForEach(Each.Objects(Objects.Bound("permanent")), "each", listOf(doing(Effect.CreateToken(
                creatureToken("Boar", listOf(Color.Green), 2, 2), n(1), Players.ControllerOf(Objects.Bound("each")))))),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(and(creature)), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X")),
    )

    // CR 105.2, 115.1a
    @Test
    fun glareOfImpiety() = card(
        name = "Glare of Impiety",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Exile target white permanent.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), permanentFilter)))),
    )

    // CR 608.2h: the controller it last had gains the life
    @Test
    fun finalExhalation() = card(
        name = "Final Exhalation",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target creature with power 2 or less. Its controller gains 4 life.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), gainLife(4, Players.ControllerOf(target("creature"))),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 603.5: the choice is made as the ability resolves
    @Test
    fun recitingWall() = card(
        name = "Reciting Wall",
        cost = "{4}{U}",
        type = "Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            When this creature enters, you may return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 603.5
    @Test
    fun gravebloomGorgon() = card(
        name = "Gravebloom Gorgon",
        cost = "{3}{B}{G}",
        type = "Creature — Gorgon",
        pt = "4/3",
        text = "When this creature enters, you may return target creature or enchantment card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(or(creature, enchantment))))),
    )
}
