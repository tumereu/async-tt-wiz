package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 13: the two cards whose models the audit questioned. Both are read right. */
class EmnChunk13AuditFindingsTest {
    // CR 113.6m: the ability's effect moves its own card out of a graveyard, so it functions only there, and the model needn't say so (no
    // functionsIn); CR 118.1, 701.9a: discarding the two cards is part of the cost; CR 110.5b: it enters tapped
    @Test
    fun restitchedHarrier() = card(
        name = "Restitched Harrier",
        cost = "{3}{U}{U}",
        type = "Creature — Zombie Horror",
        pt = "3/4",
        text = """
            Flying
            {2}{U}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{2}{U}"), CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))),
            move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    // CR 707.9b, 205.1b: "in addition to its other types" adds Spirit and takes nothing away (replaceSubtypes stays false); CR 608.2c, 400.7: "that
    // card" is the card in exile, for the copy and for the Zombie's power and toughness alike
    @Test
    fun cleavingReliquary() = card(
        name = "Cleaving Reliquary",
        cost = "{3}",
        type = "Artifact",
        text = """
            {5}, {T}, Sacrifice this artifact: Exile target creature card from your graveyard. Create a token that's a copy of that card, except it's 1/1, it's a Spirit in addition to its other types, and it has flying. Create a black Zombie creature token with power equal to that card's power and toughness equal to that card's toughness.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{5}"), tap, sacrificeSelf),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            create(TokenSpec.CopyOf(Objects.Bound("exiled"), except = listOf(
                CopyException.PowerToughness(1, 1),
                CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Spirit"))), replaceSubtypes = false),
                CopyException.AddAbilities(listOf(Keyword.Flying))))),
            create(TokenSpec.Defined(
                FaceDefinition(name = "Zombie Token", colorIndicator = listOf(Color.Black), types = listOf(CardType.Creature), subtypes = listOf(Subtype("Zombie")),
                    power = PrintedNumber.X, toughness = PrintedNumber.X),
                power = power(Objects.Bound("exiled")), toughness = toughness(Objects.Bound("exiled")))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )
}
