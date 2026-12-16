package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 11: moving cards and permanents between zones (returns from the graveyard, exile, bounce, flicker, bottom of the library). The
 * invented names carry the oracle text of the real cards. */
class ThbChunk11MoveTest {
    private val cardInOpponentGraveyard = and(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))
    private val aura = sub("Aura")

    // CR 700.4 (dies), 603.6c, 110.2a: the optional return puts the enchantment card under your control
    @Test
    fun skyGuardianOfStars() = card(
        name = "Starfall Sentinel", cost = "{4}{W}{W}", type = "Creature — Archon", pt = "4/4",
        text = """
            Flying
            When this creature dies, you may return target enchantment card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 701.25 (surveil), 608.2c: the second sentence follows the exile
    @Test
    fun exileThenSurveil() = card(
        name = "Final Banishment", cost = "{3}{B}", type = "Instant",
        text = "Exile target creature or planeswalker. Surveil 1. (Look at the top card of your library. You may put that card into your graveyard.)",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), doing(Effect.Surveil(players = Players.You, count = n(1))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 400.7: it returns as a new object, under its owner's control (CR 110.2)
    @Test
    fun blinkAwayAnEnchantment() = card(
        name = "Twist of Fortune", cost = "{1}{W}", type = "Instant",
        text = "Exile target creature or enchantment, then return it to the battlefield under its owner's control.",
    ) parsesTo abilities(
        spell(
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", or(creature, enchantment))),
        ),
    )

    // CR 700.4: the card is in the graveyard of the opponent who owns it
    @Test
    fun lionOfThePride() = card(
        name = "Pridemate Scavenger", cost = "{1}{W}", type = "Creature — Cat Warrior", pt = "3/1",
        text = "When this creature dies, exile target card from an opponent's graveyard.",
    ) parsesTo abilities(
        triggered(diesSelf, move(target("card"), Zone.Exile), targets = listOf(slot("card", cardInOpponentGraveyard))),
    )

    // CR 401.4 (the owner puts it on the bottom), 122.1
    @Test
    fun bottomOfTheLibraryEnchantment() = card(
        name = "Vine Banishment", cost = "{G}", type = "Instant",
        text = "Put target enchantment on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(move(target("enchantment"), Zone.Library, position = -1), targets = listOf(slot("enchantment", enchantment))),
    )

    // CR 406.1
    @Test
    fun exileArtifactOrEnchantment() = card(
        name = "Quiet Dismissal", cost = "{1}{W}", type = "Sorcery",
        text = "Exile target artifact or enchantment.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 700.2d (choose one or both), 303.4 (an Aura card has the Aura subtype), 110.2a
    @Test
    fun graveyardReturnsOneOrBoth() = card(
        name = "Glory Restored", cost = "{3}{W}{B}", type = "Sorcery",
        text = """
            Choose one or both —
            • Return target creature card from your graveyard to the battlefield.
            • Return target Aura card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature)))),
            mode(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(aura)))),
            max = 2,
        ))),
    )

    // CR 700.4: as the card enters, exile target card from an opponent's graveyard
    @Test
    fun harpyExilesFromOpponentGraveyard() = card(
        name = "Gravepicker Harpy", cost = "{2}{B}", type = "Creature — Harpy", pt = "2/1",
        text = """
            Flying
            When this creature enters, exile target card from an opponent's graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Exile), targets = listOf(slot("card", cardInOpponentGraveyard))),
    )

    // CR 115.1 ("up to three" targets of two types), 400.3 (to their owners' hands)
    @Test
    fun upToThreeBounce() = card(
        name = "Tide's Scorn", cost = "{4}{U}{U}", type = "Sorcery",
        text = "Return up to three target creatures and/or enchantments to their owners' hands.",
    ) parsesTo abilities(
        spell(move(target("enchantments"), Zone.Hand), targets = listOf(slot("enchantments", or(creature, enchantment), min = 0, max = 3))),
    )

    // CR 603.2 (upkeep trigger), 115.1b ("up to one other target"), 400.3
    @Test
    fun chimeraReturnsAnEnchantment() = card(
        name = "Wavecrest Chimera", cost = "{3}{U}", type = "Enchantment Creature — Chimera", pt = "3/2",
        text = """
            Flying
            At the beginning of your upkeep, return up to one other target enchantment you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), move(target("enchantment"), Zone.Hand),
            targets = listOf(slot("enchantment", and(another, enchantment, you), min = 0, max = 1))),
    )

    // CR 602.2 (sacrifice as a cost), 400.3: each ability is its own
    @Test
    fun lanternExilesGraveyards() = card(
        name = "Gravecall Lantern", cost = "{1}", type = "Artifact",
        text = """
            When this artifact enters, exile target card from a graveyard.
            {T}, Sacrifice this artifact: Exile each opponent's graveyard.
            {1}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        activated(cost(tap, sacrificeSelf), move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Zone.Exile)),
        activated(cost(mana("{1}"), tap, sacrificeSelf), draw(1)),
    )

    // CR 400.3
    @Test
    fun bounceOpponentsCreatureOrEnchantment() = card(
        name = "Curt Refusal", cost = "{U}", type = "Instant",
        text = "Return target creature or enchantment an opponent controls to its owner's hand.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(or(creature, enchantment), opponents)))),
    )
}
