package arcanum.parser.sets.avr

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 08: drawing cards (CR 121). Invented names, with the oracle text of Alchemist's Apprentice, Amass the Components, Harvester of Souls,
 * Lunar Mystic, Mad Prophet, Mass Appeal, Scroll of Avacyn, Soul of the Harvest and Triumph of Ferocity. Griselbrand is in `InrChunk15DrawGainLifeLookPtTest`
 * (Morvessar the Insatiable).
 */
class AvrChunk08DrawTest {
    private val anotherNontokenCreature = and(another, not(token), creature)
    private val mayDraw = Step.May(listOf(draw(1)), Players.You)

    // CR 602.1a
    @Test
    fun alchemistsApprentice() = card(
        name = "Flaskwright's Novice",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = "Sacrifice this creature: Draw a card.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), draw(1)),
    )

    // CR 608.2c: the card is chosen after the draws, from the whole hand
    @Test
    fun amassTheComponents() = card(
        name = "Gather the Reagents",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Draw three cards, then put a card from your hand on the bottom of your library.",
    ) parsesTo abilities(
        spell(draw(3),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1),
                from = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))), bind = "put", chooser = Players.You),
            move(Objects.Bound("put"), Zone.Library, position = -1)),
    )

    // CR 700.4, 111.1 (any player's nontoken creature), 702.2
    @Test
    fun harvesterOfSouls() = card(
        name = "Soulgleaner Demon",
        cost = "{4}{B}{B}",
        type = "Creature — Demon",
        pt = "5/5",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Whenever another nontoken creature dies, you may draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(dies(anotherNontokenCreature), mayDraw),
    )

    // CR 601.2i, 118.12
    @Test
    fun lunarMystic() = card(
        name = "Moonlit Savant",
        cost = "{2}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "Whenever you cast an instant spell, you may pay {1}. If you do, draw a card.",
    ) parsesTo abilities(
        triggered(youCast(instant), Step.Pay(manaCost("{1}"), bind = "paid", payer = Players.You), ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 602.1a, 702.10c
    @Test
    fun madProphet() = card(
        name = "Raving Doomsayer",
        cost = "{3}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            Haste
            {T}, Discard a card: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap, discardACard), draw(1)),
    )

    // CR 608.2h
    @Test
    fun massAppeal() = card(
        name = "Rallying Oratory",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Draw a card for each Human you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, count(and(sub("Human"), you))))),
    )

    // CR 608.2c: the "if" is asked after the draw
    @Test
    fun scrollOfAvacyn() = card(
        name = "Scroll of Seraphs",
        cost = "{1}",
        type = "Artifact",
        text = "{1}, Sacrifice this artifact: Draw a card. If you control an Angel, you gain 5 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeSelf), draw(1), ifThen(Condition.Exists(and(sub("Angel"), you), atLeast = 1), gainLife(5))),
    )

    // CR 603.6a, 111.1, 702.19
    @Test
    fun soulOfTheHarvest() = card(
        name = "Heart of the Orchard",
        cost = "{4}{G}{G}",
        type = "Creature — Elemental",
        pt = "6/6",
        text = """
            Trample
            Whenever another nontoken creature you control enters, you may draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(enters(and(anotherNontokenCreature, you)), mayDraw),
    )

    // CR 603.4: an "if" after the effect is checked only as the ability resolves
    @Test
    fun triumphOfFerocity() = card(
        name = "Exultation of Might",
        cost = "{2}{G}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, draw a card if you control the creature with the greatest power or tied for the greatest power.",
    ) parsesTo abilities(
        triggered(yourUpkeep,
            ifThen(Condition.Exists(and(creature, you, ObjectFilter.Power(Comparison.AtLeast,
                Value.Of(NumericProperty.Power, Objects.Each(creature), Combine.Greatest))), atLeast = 1), draw(1))),
    )
}
