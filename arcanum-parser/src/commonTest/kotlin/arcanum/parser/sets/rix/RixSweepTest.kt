package arcanum.parser.sets.rix

import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Layout
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * RIX sweep: siblings of the set's parser fixes. X in a payment a trigger offers is chosen as it is paid, unless a cost gave X a value (CR 107.3f,
 * 107.3m): the same in a mode, for life, lands and cards, and as a creature is turned face up or becomes monstrous. "The exiled cards" links
 * to the exile of the other face too (CR 607.1b).
 */
class RixSweepTest {
    private val x = Value.Announced(name = "X")
    private val payX = "you may pay {X}. If you do, draw X cards."

    private fun paying(cost: arcanum.api.Cost, count: Value): Array<Step> = arrayOf(
        Step.Pay(cost, payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), doing(Effect.Draw(Players.You, count))))

    private fun manaX(of: Value) = cost(CostPart.Mana(arcanum.api.ManaCost.parse("{X}")!!, x = of))

    // CR 107.3m: the spell had an X chosen for its mana cost, so the trigger's X is that X: neither the payment nor the cards are chosen anew
    @Test
    fun anEntersTriggersPayXOfASpellWithXIsTheSpellsX() = card(
        name = "Tollgate Hydra",
        cost = "{X}{G}",
        type = "Creature — Hydra",
        pt = "2/2",
        text = "When this creature enters, $payX",
    ) parsesTo abilities(
        triggered(entersSelf, *paying(manaX(Value.CastX(Objects.Self)), Value.CastX(Objects.Self))),
    )

    // CR 107.3m: "any of its costs": a kicker's X too
    @Test
    fun anEntersTriggersPayXOfASpellKickedWithXIsThatX() = card(
        name = "Tollgate Shaman",
        cost = "{1}{G}",
        type = "Creature — Elf Shaman",
        pt = "2/2",
        text = """
            Kicker {X}
            When this creature enters, $payX
        """,
    ) parsesTo abilities(
        arcanum.api.Keyword.Kicker(listOf(manaCost("{X}"))),
        triggered(entersSelf, *paying(manaX(Value.CastX(Objects.Self)), Value.CastX(Objects.Self))),
    )

    // CR 107.3f, 700.2: in a mode of an enters trigger
    @Test
    fun aModesPayXIsChosenAsItIsPaid() = card(
        name = "Haggling Sprite",
        cost = "{1}{U}",
        type = "Creature — Faerie",
        pt = "1/1",
        text = """
            When this creature enters, choose one —
            • You may pay {X}. If you do, draw X cards.
            • You gain 3 life.
        """,
    ) parsesTo abilities(
        modalEnters(mode(*paying(manaCost("{X}"), x)), mode(gainLife(3))),
    )

    // CR 107.3f, 119.4, 701.21a, 701.9a: X life, X lands, X cards
    @Test
    fun aPaymentOfXLifeLandsOrCardsIsChosenAsItIsPaid() = card(
        name = "Bargaining Imp",
        cost = "{2}{B}",
        type = "Creature — Imp",
        pt = "2/2",
        text = """
            When this creature enters, you may pay X life. If you do, draw X cards.
            When this creature enters, you may sacrifice X lands. If you do, draw X cards.
            When this creature enters, you may discard X cards. If you do, draw X cards.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *paying(cost(CostPart.PayLife(x)), x)),
        triggered(entersSelf, *paying(cost(CostPart.Sacrifice(arcanum.api.CostObjects.Choose(land, count = x))), x)),
        triggered(entersSelf, *paying(cost(CostPart.Discard(arcanum.api.CostObjects.Choose(cardFilter, count = x))), x)),
    )

    // CR 107.3f, 702.37e, 701.37b: no X in the morph cost, a number in the monstrosity: X is chosen as it is paid
    @Test
    fun turnedFaceUpOrMonstrousPayXIsChosenAsItIsPaid() = card(
        name = "Veiled Broker",
        cost = "{2}{U}",
        type = "Creature — Naga",
        pt = "2/2",
        text = """
            When this creature is turned face up, $payX
            When this creature becomes monstrous, $payX
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.TurnedFaceUp(ObjectFilter.Is(Objects.Self))), *paying(manaCost("{X}"), x)),
        triggered(on(EventPattern.GotMark(ObjectMark.Monstrous, ObjectFilter.Is(Objects.Self))), *paying(manaCost("{X}"), x)),
    )

    // CR 702.37f: with X in its morph cost, X is the X it was turned face up for, also in the payment
    @Test
    fun turnedFaceUpForXPayXIsThatX() = card(
        name = "Veiled Extorter",
        cost = "{2}{U}",
        type = "Creature — Naga",
        pt = "2/2",
        text = """
            Morph {X}{U}
            When this creature is turned face up, $payX
        """,
    ) parsesTo abilities(
        arcanum.api.Keyword.Morph(manaCost("{X}{U}")),
        triggered(on(EventPattern.TurnedFaceUp(ObjectFilter.Is(Objects.Self))), *paying(manaX(Value.EventX), Value.EventX)),
    )

    // CR 607.1b, 607.2a: both faces' abilities are printed on the object: the back face's "the exiled cards" are those the front face exiled
    @Test
    fun theExiledCardsOfTheOtherFaceAreKept() = cardFaces(Layout.Transform,
        card(
            name = "Keeper of Sealed Rites",
            cost = "{2}{B}",
            type = "Creature — Human Cleric",
            pt = "2/2",
            text = "When this creature enters, exile the top three cards of your library.",
        ) to abilities(
            triggered(entersSelf, doing(Effect.Move(Objects.LibraryCards(Players.You, n(3), fromTop = true), arcanum.api.Destination(Zone.Exile), postBind = "exiled")),
                doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        ),
        card(
            name = "Unsealed Revenant",
            cost = null,
            type = "Creature — Spirit",
            pt = "3/3",
            text = "When this creature dies, return the exiled cards to their owners' hands.",
        ) to abilities(
            triggered(diesSelf, move(Objects.Remembered("exiled"), Zone.Hand)),
        ),
    )
}
