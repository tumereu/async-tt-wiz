package arcanum.parser.sets.soi

import arcanum.api.Choice
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 17: cards whose models the audit questioned, all read right. An ability whose effect returns this card to the
 * battlefield names no zone in the model: the engine gives it the graveyard (CR 113.6m). The flicker that asks for a Spirit is
 * `InrChunk16MoveSearchTapTest`'s. And two piles separated by you with nothing after them.
 */
class SoiChunk17AuditFindingsTest {
    private val returnTapped = move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")
    private val discardTwo = CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))

    // CR 113.6m: the second ability functions only in the graveyard
    @Test
    fun drownpoolSanctum() = card(
        name = "Drownpool Sanctum",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{3}")), returnTapped),
    )

    // CR 113.6m, 118.3
    @Test
    fun ghoulishCharger() = card(
        name = "Ghoulish Charger",
        cost = "{4}{B}",
        type = "Creature — Zombie Horse",
        pt = "4/4",
        text = "{2}{B}, Discard two cards: Return this card from your graveyard to the battlefield tapped.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), discardTwo), returnTapped),
    )

    // CR 113.6m, 118.3
    @Test
    fun seamwingSkaab() = card(
        name = "Seamwing Skaab",
        cost = "{3}{U}",
        type = "Creature — Zombie Horror",
        pt = "3/1",
        text = """
            Flying
            {1}{U}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{U}"), discardTwo), returnTapped),
    )

    // CR 118.3, 701.26a: only an untapped permanent its player controls can be tapped for a cost, so the model needn't say either
    @Test
    fun humusDryad() = card(
        name = "Humus Dryad",
        cost = "{G}",
        type = "Creature — Dryad Horror",
        pt = "1/2",
        text = "{T}, Tap an untapped creature you control: Add one mana of any color.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))),
            doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 700.3, 608.2c: you separate, an opponent you choose as it resolves picks the pile you get
    @Test
    fun vaporOmens() = card(
        name = "Vapor Omens",
        cost = "{2}{U}{R}",
        type = "Instant",
        text = "Reveal the top five cards of your library and separate them into two piles. An opponent chooses one of those piles. Put that pile into your hand " +
            "and the other into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "revealed")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("revealed"), separator = Players.You, chooser = Players.Bound("opponent"), chosenBind = "chosen pile",
                otherBind = "other pile")),
            move(Objects.Bound("chosen pile"), Zone.Hand),
            move(Objects.Bound("other pile"), Zone.Graveyard)),
    )
}
