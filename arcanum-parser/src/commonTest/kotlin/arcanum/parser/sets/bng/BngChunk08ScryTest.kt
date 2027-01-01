package arcanum.parser.sets.bng

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 08: scry (CR 701.22), also "If it's your turn, scry 2", judged as the spell resolves (CR 608.2c). */
class BngChunk08ScryTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val scryTwoOnYourTurn = ifThen(Condition.YourTurn, scry(2))

    // CR 611.2c, 701.22a
    @Test
    fun drenchedInSorrow() = card(
        name = "Drenched in Sorrow",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = "All creatures get -2/-2 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -2, -2), scry(1)),
    )

    // CR 120.3, 608.2c
    @Test
    fun foretoldConflagration() = card(
        name = "Foretold Conflagration",
        cost = "{1}{R}{R}{R}",
        type = "Instant",
        text = "Foretold Conflagration deals 5 damage to target creature or planeswalker. If it's your turn, scry 2.",
    ) parsesTo abilities(
        spell(damage(5, toObjects(target("permanent"))), scryTwoOnYourTurn, targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 707.2, 608.2c
    @Test
    fun foretoldReflection() = card(
        name = "Foretold Reflection",
        cost = "{U}{U}{U}",
        type = "Instant",
        text = "Create a token that's a copy of target creature you control. If it's your turn, scry 2.",
    ) parsesTo abilities(
        spell(create(TokenSpec.CopyOf(target("creature"))), scryTwoOnYourTurn, targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 111.4, 608.2c
    @Test
    fun foretoldIntercession() = card(
        name = "Foretold Intercession",
        cost = "{2}{G}{G}{G}",
        type = "Instant",
        text = "Create two 3/3 green Centaur enchantment creature tokens. If it's your turn, scry 2.",
    ) parsesTo abilities(
        spell(create(enchantmentCreatureToken("Centaur", Color.Green, 3, 3), n(2)), scryTwoOnYourTurn),
    )

    // CR 701.8a, 608.2c
    @Test
    fun foretoldReckoning() = card(
        name = "Foretold Reckoning",
        cost = "{4}{W}{W}{W}",
        type = "Instant",
        text = "Destroy all creatures and planeswalkers. If it's your turn, scry 2.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(or(creature, planeswalker))), scryTwoOnYourTurn),
    )

    // CR 400.7j ("it" is the permanent the card became), 611.2a (no duration stated: until the end of the game)
    @Test
    fun foretoldHomecoming() = card(
        name = "Foretold Homecoming",
        cost = "{4}{B}{B}{B}",
        type = "Instant",
        text = "Put target creature card from a graveyard onto the battlefield under your control. It gains indestructible. If it's your turn, scry 2.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "returned", controller = Players.You),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Indestructible)), Affected.Objects(Objects.Bound("returned")), Duration.Indefinitely)),
            scryTwoOnYourTurn,
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard)))),
        ),
    )

    // CR 107.3a, 601.2c: exactly X targets
    @Test
    fun glareOfTheNoonGod() = card(
        name = "Glare of the Noon God",
        cost = "{X}{W}",
        type = "Instant",
        text = "Tap X target creatures. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(tapIt(target("creature")), scry(1), announced = listOf("X"),
            targets = listOf(TargetSlot("creature", TargetKind.Objects(creature), min = Value.Announced("X"), max = Value.Announced("X")))),
    )

    // CR 120.3, 701.22a
    @Test
    fun gritLadenGale() = card(
        name = "Grit-Laden Gale",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Grit-Laden Gale deals 1 damage to each creature your opponents control. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(damage(1, toObjects(Objects.Each(creatureOpponentControls))), scry(1)),
    )

    // CR 614.1c (enters tapped), 603.6a (the trigger), 106.1 (one mana of either colour)
    @Test
    fun sanctumOfClearThought() = card(
        name = "Sanctum of Clear Thought",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {W} or {U}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, scry(1)),
        addEither("W", "U"),
    )

    // CR 614.1c (enters tapped), 603.6a (the trigger), 106.1 (one mana of either colour)
    @Test
    fun sanctumOfSpite() = card(
        name = "Sanctum of Spite",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {B} or {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, scry(1)),
        addEither("B", "R"),
    )

    // CR 614.1c (enters tapped), 603.6a (the trigger), 106.1 (one mana of either colour)
    @Test
    fun sanctumOfBounty() = card(
        name = "Sanctum of Bounty",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {T}: Add {G} or {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, scry(1)),
        addEither("G", "W"),
    )
}
