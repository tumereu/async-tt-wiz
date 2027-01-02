package arcanum.parser.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 02a: Curses (CR 303.4b: the player the Aura is attached to is the enchanted player). Invented names, the real cards' oracle text. */
class DkaChunk02aCursesTest {
    private val isEnchantedPlayer = PlayerFilter.Is(enchantedPlayer)

    // CR 101.4 (each decides in turn order), 707.10 (each controls their own copy), 707.10c (and may aim it anew); "other" than the player who cast it
    @Test
    fun curseOfBorrowedVoices() = card(
        name = "Curse of Borrowed Voices",
        cost = "{4}{U}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever enchanted player casts an instant or sorcery spell, each other player may copy that spell and may choose new targets for the copy they control.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(on(EventPattern.Cast(or(instant, sorcery), isEnchantedPlayer)),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Not(PlayerFilter.Is(Players.EventPlayer)))), bind = "player", together = true, steps = listOf(
                Step.May(listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.Bound("player"), newTargets = true))),
                    player = Players.Bound("player"))))),
    )

    // CR 101.2, 601.2i: none once that player has cast one this turn, whoever's turn it is
    @Test
    fun curseOfHaltingSpeech() = card(
        name = "Curse of Halting Speech",
        cost = "{2}{W}{W}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Enchanted player can't cast more than one spell each turn.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        Ability.Static(listOf(Mechanic.CantCast(ObjectFilter.Any)), affects = Affected.Players(enchantedPlayer),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Is(Players.Affected)), atLeast = 1, measure = Measure.Events)),
    )

    // CR 201.2a (no name in common with any Curse on that player), 303.4f (put there attached, no target); "that player" is the enchanted one, not the
    // one whose upkeep it is
    @Test
    fun curseOfCompoundingWoes() = card(
        name = "Curse of Compounding Woes",
        cost = "{4}{B}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of your upkeep, you may search your library for a Curse card that doesn't have the same name as a Curse attached to enchanted player, put it onto the battlefield attached to that player, then shuffle.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(yourUpkeep, Step.May(listOf(
            search(and(sub("Curse"), not(ObjectFilter.SameNameAs(Objects.Each(and(sub("Curse"), ObjectFilter.Attached(toPlayers = enchantedPlayer))))))),
            doing(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, attachedTo = Recipients(players = enchantedPlayer)))),
            shuffle,
        ), player = Players.You)),
    )

    // CR 608.2h: every Curse on that player as it resolves, whoever controls it
    @Test
    fun curseOfParchedTongues() = card(
        name = "Curse of Parched Tongues",
        cost = "{4}{B}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of enchanted player's upkeep, this Aura deals damage to that player equal to the number of Curses attached to them.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(stepBegins(TurnStep.Upkeep, isEnchantedPlayer),
            damage(count(and(sub("Curse"), ObjectFilter.Attached(toPlayers = Players.EventPlayer))), Recipients(players = Players.EventPlayer))),
    )

    // CR 614.1a, 701.10g: any source, damage to that player alone
    @Test
    fun curseOfOpenedVeins() = card(
        name = "Curse of Opened Veins",
        cost = "{3}{R}{R}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            If a source would deal damage to enchanted player, it deals double that damage to that player instead.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        static(Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = isEnchantedPlayer)), modify = listOf(Modification.MultiplyAmount(2)))),
    )
}
