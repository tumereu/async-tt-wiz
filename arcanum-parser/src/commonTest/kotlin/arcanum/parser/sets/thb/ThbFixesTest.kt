package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** THB fixes: general parser fixes found while working the set, each on an invented probe card. */
class ThbFixesTest {
    // CR 400.7j, 608.2c: the generic "[A], then [B]" reading: "it" after a target exiled by the first part is the card it became in exile,
    // not the trigger's object (the entering creature itself)
    @Test
    fun itAfterExilingAnotherTargetIsTheExiledCard() = card(
        name = "Thb Fixes Phasing Warden",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = "When this creature enters, exile another target creature, then return it to the battlefield tapped under its owner's control.",
    ) parsesTo abilities(
        triggered(entersSelf,
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 400.7j, 608.2c: also a counter put on "it": the exiled card, not the target left behind
    @Test
    fun counterOnItAfterExilingATargetGoesOnTheExiledCard() = card(
        name = "Thb Fixes Exile Brand",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target creature you control, then put a +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile, postBind = "exiled"),
            counters(Objects.Bound("exiled")),
            targets = listOf(slot("creature", and(creature, you)))),
    )
}
