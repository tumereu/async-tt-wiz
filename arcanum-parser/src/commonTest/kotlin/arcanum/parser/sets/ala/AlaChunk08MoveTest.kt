package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 08: cards moved to a hand, out of a graveyard and into exile. */
class AlaChunk08MoveTest {
    private val creatureSlot = slot("creature", creature)
    private val cardInAGraveyard = slot("card", and(cardFilter, inZone(Zone.Graveyard)))
    private val yourArtifactCard = slot("card", inYourGraveyard(artifact))

    /** The cards in the graveyard of the target player */
    private val inTheirGraveyard = and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))

    private fun charm(vararg options: Pair<Step, TargetSlot?>) =
        Ability.Spell(Instructions(modes = modes(*options.map { (step, target) -> mode(step, targets = listOfNotNull(target)) }.toTypedArray())))

    // CR 400.3, 608.2h: its controller as it last existed on the battlefield
    @Test
    fun whistledBack() = card(
        name = "Whistled Back", cost = "{1}{U}", type = "Instant",
        text = "Return target creature to its owner's hand. Its controller draws a card.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), draw(1, Players.ControllerOf(target("creature"))), targets = listOf(creatureSlot)),
    )

    // CR 603.3d, 118.12: the target is chosen as the ability goes on the Stack, and the payment is optional; "another" than the card it became
    @Test
    fun offalThrasher() = card(
        name = "Offal Thrasher", cost = "{2}{B}{R}{G}", type = "Creature — Lizard Warrior", pt = "4/4",
        text = "When this creature dies, you may pay {2}. If you do, return another target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(
            diesSelf,
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(move(target("card"), Zone.Hand))),
            targets = listOf(slot("card", inYourGraveyard(not(ObjectFilter.Is(Objects.SelfAfter)), creature))),
        ),
    )

    // CR 700.2, 611.2c
    @Test
    fun dregswornCharm() = card(
        name = "Dregsworn Charm", cost = "{U}{B}{R}", type = "Instant",
        text = """
            Choose one —
            • Return target permanent to its owner's hand.
            • Target creature gets -4/-4 until end of turn.
            • Creatures you control get +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        charm(
            move(target("permanent"), Zone.Hand) to slot("permanent", permanentFilter),
            pump(target("creature"), -4, -4) to creatureSlot,
            pump(Objects.Each(creatureYouControl), 2, 0) to null,
        ),
    )

    // CR 700.2, 122.1a
    @Test
    fun maelscaleCharm() = card(
        name = "Maelscale Charm", cost = "{B}{R}{G}", type = "Instant",
        text = """
            Choose one —
            • Exile target player's graveyard.
            • Maelscale Charm deals 2 damage to each creature.
            • Put two +1/+1 counters on target creature.
        """,
    ) parsesTo abilities(
        charm(
            move(Objects.Each(inTheirGraveyard), Zone.Exile) to targetPlayer,
            damage(2, toObjects(Objects.Each(creature))) to null,
            counters(target("creature"), 2) to creatureSlot,
        ),
    )

    // CR 115.1, 111.4: a creature card in any graveyard
    @Test
    fun rotbloomGenesis() = card(
        name = "Rotbloom Genesis", cost = "{B}{G}", type = "Enchantment",
        text = "{2}: Exile target creature card from a graveyard. Create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), move(target("card"), Zone.Exile, postBind = "exiled"), create(saproling),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 602.2b, 701.21a
    @Test
    fun primalEtherDust() = card(
        name = "Primal Ether Dust", cost = "{2}{U}", type = "Artifact",
        text = "{4}{W}, {T}, Sacrifice this artifact: Return target artifact card from your graveyard to the battlefield.",
    ) parsesTo abilities(
        activated(cost(mana("{4}{W}"), tap, sacrificeSelf), move(target("card"), Zone.Battlefield), targets = listOf(yourArtifactCard)),
    )

    // CR 608.2d: the target player chooses the card, which isn't a target; 406.2
    @Test
    fun reliquaryOfTheFirstLine() = card(
        name = "Reliquary of the First Line", cost = "{1}", type = "Artifact",
        text = """
            {T}: Target player exiles a card from their graveyard.
            {1}, Exile this artifact: Exile all graveyards. Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap),
            Step.Choose(Choice.Objects(inTheirGraveyard, n(1), n(1)), bind = "chosen", chooser = Players.Target("player")),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetPlayer)),
        activated(cost(mana("{1}"), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(Objects.Each(inZone(Zone.Graveyard)), Zone.Exile), draw(1)),
    )

    // CR 603.5: the target is chosen, then "you may" as it resolves
    @Test
    fun chapelroofGargoyle() = card(
        name = "Chapelroof Gargoyle", cost = "{3}{W}", type = "Artifact Creature — Gargoyle", pt = "2/3",
        text = """
            Flying
            When this creature enters, you may return target artifact card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You), targets = listOf(yourArtifactCard)),
    )

    // CR 115.1, 119.3
    @Test
    fun umbralMeal() = card(
        name = "Umbral Meal", cost = "{B}", type = "Instant",
        text = "Exile target card from a graveyard. You gain 3 life.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile, postBind = "exiled"), gainLife(3), targets = listOf(cardInAGraveyard)),
    )

    // CR 201.5c: its short name is this object; 110.2a
    @Test
    fun nefretTheArchivist() = card(
        name = "Nefret the Archivist", cost = "{3}{W}{U}{B}", type = "Legendary Artifact Creature — Sphinx", pt = "5/5",
        text = """
            Flying
            When Nefret enters, you may return target artifact card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), player = Players.You), targets = listOf(yourArtifactCard)),
    )
}
