package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 01: cycling cards (CR 702.29). The test cards are invented: new names, the real cards' oracle text. */
class Mh1Chunk01CyclingTest {

    // CR 614.1c (enters tapped), 702.29a (cycling)
    @Test
    fun barrenMoor() = card(
        name = "Barren Fen",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B}.
            Cycling {B} ({B}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapFor("B"),
        cycling("{B}"),
    )

    // CR 614.1c (enters tapped), 702.29a (cycling)
    @Test
    fun forgottenCave() = card(
        name = "Forgotten Hollow",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R}.
            Cycling {R} ({R}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapFor("R"),
        cycling("{R}"),
    )

    // CR 614.1c (enters tapped), 702.29a (cycling)
    @Test
    fun lonelySandbar() = card(
        name = "Lonely Shoal",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}.
            Cycling {U} ({U}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapFor("U"),
        cycling("{U}"),
    )

    // CR 614.1c (enters tapped), 702.29a (cycling)
    @Test
    fun secludedSteppe() = card(
        name = "Secluded Plain",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W}.
            Cycling {W} ({W}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapFor("W"),
        cycling("{W}"),
    )

    // CR 614.1c (enters tapped), 702.29a (cycling)
    @Test
    fun tranquilThicket() = card(
        name = "Tranquil Hollow",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            Cycling {G} ({G}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        tapFor("G"),
        cycling("{G}"),
    )

    // CR 702.29c (cycle this card), 603.2 (any other card cycled), 113.6 (the second part only on the battlefield), 400.7 (the exiled card returns as a new object under its owner's control), 603.7 (delayed trigger), 608.2c (If you do)
    @Test
    fun astralDrift() = card(
        name = "Astral Eddy",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            Whenever you cycle this card or cycle another card while this enchantment is on the battlefield, you may exile target creature. If you do, return that card to the battlefield under its owner's control at the beginning of the next end step.
            Cycling {2}{W} ({2}{W}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        triggered(
            Trigger.On(listOf(EventPattern.Cycle(isSelf, PlayerFilter.You), EventPattern.Cycle(not(isSelf), PlayerFilter.You))),
            Step.Pay(null, steps = listOf(move(target("creature"), Zone.Exile, postBind = "exiled")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                    move(Objects.Bound("exiled"), Zone.Battlefield, postBind = "returned", controller = Players.OwnerOf(Objects.Bound("exiled")))))))),
            targets = listOf(slot("creature", creature)),
        ),
        cycling("{2}{W}"),
    )

    // CR 702.18b (shroud: can't be the target of spells or abilities), 702.29a
    @Test
    fun gildedLight() = card(
        name = "Gilded Ray",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            You gain shroud until end of turn. (You can't be the target of spells or abilities.)
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.CantBeTargeted(by = ObjectFilter.Any)), Affected.Players(Players.You), Duration.EndOfTurn))),
        cycling("{2}"),
    )

    // CR 702.29c, 601.2c (up to four targets)
    @Test
    fun chokingTethers() = card(
        name = "Binding Tethers",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Tap up to four target creatures.
            Cycling {1}{U} ({1}{U}, Discard this card: Draw a card.)
            When you cycle this card, you may tap target creature.
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 4))),
        cycling("{1}{U}"),
        triggered(youCycleThis, Step.May(listOf(tapIt(target("creature"))), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 702.29c, 701.23 (search before the draw)
    @Test
    fun krosanTusker() = card(
        name = "Krosan Hauler",
        cost = "{5}{G}{G}",
        type = "Creature — Boar Beast",
        pt = "6/5",
        text = """
            Cycling {2}{G} ({2}{G}, Discard this card: Draw a card.)
            When you cycle this card, you may search your library for a basic land card, reveal that card, put it into your hand, then shuffle. (Do this before you draw.)
        """,
    ) parsesTo abilities(
        cycling("{2}{G}"),
        triggered(youCycleThis, Step.May(listOf(search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
    )

    // CR 506.4? no: CR 509.1b (can't block), 702.29c; up to two targets (CR 601.2c)
    @Test
    fun quakefootCyclops() = card(
        name = "Quakehoof Cyclops",
        cost = "{4}{R}",
        type = "Creature — Cyclops",
        pt = "4/4",
        text = """
            When this creature enters, up to two target creatures can't block this turn.
            Cycling {1}{R} ({1}{R}, Discard this card: Draw a card.)
            When you cycle this card, target creature can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(attackers = ObjectFilter.Any)), Affected.Objects(target("creatures")), Duration.EndOfTurn)),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        cycling("{1}{R}"),
        triggered(youCycleThis,
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(attackers = ObjectFilter.Any)), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 400.3 (to owners' hands)
    @Test
    fun rebuild() = card(
        name = "Reassemble",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Return all artifacts to their owners' hands.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(move(Objects.Each(artifact), Zone.Hand)),
        cycling("{2}"),
    )

    // CR 113.6 / 702.29a: the granted cycling works from the hand
    @Test
    fun tectonicReformation() = card(
        name = "Tectonic Reshaping",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            Each land card in your hand has cycling {R}.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(has(cycling("{R}")), affects = Objects.Each(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        cycling("{2}"),
    )

    // CR 202.3 (mana value), 400.7
    @Test
    fun unearth() = card(
        name = "Unburrow",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Return target creature card with mana value 3 or less from your graveyard to the battlefield.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
        cycling("{2}"),
    )

    // CR 603.2 (the end step of any turn), 702.29a
    @Test
    fun viashinoSandsprinter() = card(
        name = "Viashino Dashrunner",
        cost = "{1}{R}{R}",
        type = "Creature — Lizard Warrior",
        pt = "4/1",
        text = """
            Trample, haste
            At the beginning of the end step, return this creature to its owner's hand. (Return it only if it's on the battlefield.)
            Cycling {R} ({R}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Self, Zone.Hand)),
        cycling("{R}"),
    )

    // CR 702.29c, 702.9
    @Test
    fun windcallerAven() = card(
        name = "Gustcaller Aven",
        cost = "{4}{U}{U}",
        type = "Creature — Bird Wizard",
        pt = "4/3",
        text = """
            Flying
            Cycling {U} ({U}, Discard this card: Draw a card.)
            When you cycle this card, target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        cycling("{U}"),
        triggered(youCycleThis, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creature))),
    )
}
