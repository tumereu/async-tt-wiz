package arcanum.parser.sets.m12

import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 07: damage (CR 120). Chandra's Outrage and Lava Axe are tested with M14 (M14Chunk07), Chandra, the Firebrand and Goblin Arsonist
 * with M13 (M13Chunk07), Circle of Flame with M15 (M15Chunk09), Warstorm Surge with STX (StxChunk08); of the audited cards, Fog (GrnChunk07), Frost
 * Breath (M14Chunk10), Grim Lavamancer (DmrChunk15), Reassembling Skeleton (M19Chunk13) and Sengir Vampire (FdnChunk11c).
 */
class M12Chunk07DamageTest {
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker",
        TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))

    // CR 107.3f, 118.12, 603.3d: the target is chosen as it triggers, X as it is paid; "it" is the Dragon
    @Test
    fun furnacewingTyrant() = card(
        name = "Furnacewing Tyrant",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            Whenever this creature attacks, you may pay {X}{R}. If you do, it deals X damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf,
            Step.Pay(manaCost("{X}{R}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), damage(Value.Announced("X"), toAny)), targets = listOf(anyTarget)),
    )

    // CR 106.12a, 605.1b: any land and any player; "that player" is the one who tapped it
    @Test
    fun tithingFlame() = card(
        name = "Tithing Flame",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever a player taps a land for mana, this enchantment deals 1 damage to that player.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(land, forMana = true)), damage(1, Recipients(players = Players.EventPlayer))),
    )

    // CR 115.1, 608.2c: one target for the damage; the life isn't "that much", it is always 10
    @Test
    fun voskarsRetribution() = card(
        name = "Voskar's Retribution",
        cost = "{4}{B}{B}{B}",
        type = "Sorcery",
        text = "Voskar's Retribution deals 10 damage to target player or planeswalker and you gain 10 life.",
    ) parsesTo abilities(
        spell(damage(10, Recipients(target = "player or planeswalker")), gainLife(10), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 115.1, 608.2c
    @Test
    fun sipOfCrimson() = card(
        name = "Sip of Crimson",
        cost = "{B}",
        type = "Sorcery",
        text = "Sip of Crimson deals 1 damage to target player or planeswalker and you gain 1 life.",
    ) parsesTo abilities(
        spell(damage(1, Recipients(target = "player or planeswalker")), gainLife(1), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 207.1: a creature with an empty text box has no abilities
    @Test
    fun creaturesWithoutText() {
        card(name = "Brinefen Knifer", cost = "{3}{U}", type = "Creature — Salamander Rogue", pt = "2/4") parsesTo none
        card(name = "Rampart Tusker", cost = "{4}{W}", type = "Creature — Elephant", pt = "3/5") parsesTo none
    }
}
