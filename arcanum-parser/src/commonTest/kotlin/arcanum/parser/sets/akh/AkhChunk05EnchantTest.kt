package arcanum.parser.sets.akh

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AKH chunk 05: Auras. The Cartouche cycle (an Aura for a creature you control with an enters trigger and a bonus), Auras that grant
 * abilities, set base power and toughness or forbid combat, and Curses enchanting a player.
 */
class AkhChunk05EnchantTest {
    /** One of the Cartouche cycle: "Enchant creature you control", an enters trigger, and +1/+1 with [keyword] (CR 303.4a, 603.6a, 613.4c, 613.1f). */
    private fun cartouche(name: String, cost: String, trigger: String, keyword: String, effect: Ability, granted: Keyword) = card(
        name = name,
        cost = cost,
        type = "Enchantment — Aura Cartouche",
        text = """
            Enchant creature you control
            When this Aura enters, $trigger
            Enchanted creature gets +1/+1 and has $keyword
        """,
    ) parsesTo abilities(
        enchant(creatureYouControl),
        effect,
        static(pt(1, 1), has(granted), affects = enchanted),
    )

    // CR 701.14a: the enchanted creature, with its +1/+1, fights the target; CR 603.5: whether it fights is chosen as the trigger resolves,
    // the target as it is put on the stack (CR 603.3d); CR 303.4b: "enchanted creature" is the creature this Aura is attached to then
    @Test
    fun cartoucheOfStrength() = cartouche(
        name = "Sigil of Brawn",
        cost = "{2}{G}",
        trigger = "you may have enchanted creature fight target creature an opponent controls. (Each deals damage equal to its power to the other.)",
        keyword = "trample.",
        effect = triggered(entersSelf, Step.May(listOf(doing(Effect.Fight(enchanted, target("creature")))), Players.You),
            targets = listOf(slot("creature", creatureOpponentControls))),
        granted = Keyword.Trample,
    )

    // CR 122.1a: a -1/-1 counter; CR 603.5: "you may" is chosen as the trigger resolves; CR 702.15b: lifelink
    @Test
    fun cartoucheOfAmbition() = cartouche(
        name = "Sigil of Hunger",
        cost = "{2}{B}",
        trigger = "you may put a -1/-1 counter on target creature.",
        keyword = "lifelink.",
        effect = triggered(entersSelf, Step.May(listOf(counters(target("creature"), 1, m1m1)), Players.You),
            targets = listOf(slot("creature", creature))),
        granted = Keyword.Lifelink,
    )

    // CR 121.1: draw a card; CR 702.9a: flying
    @Test
    fun cartoucheOfKnowledge() = cartouche(
        name = "Sigil of Insight",
        cost = "{1}{U}",
        trigger = "draw a card.",
        keyword = "flying.",
        effect = triggered(entersSelf, draw(1)),
        granted = Keyword.Flying,
    )

    // CR 111.1: the token; CR 702.20a: vigilance; CR 702.7a: first strike
    @Test
    fun cartoucheOfSolidarity() = cartouche(
        name = "Sigil of Kinship",
        cost = "{W}",
        trigger = "create a 1/1 white Warrior creature token with vigilance.",
        keyword = "first strike. (It deals combat damage before creatures without first strike.)",
        effect = triggered(entersSelf, create(creatureToken("Warrior", listOf(Color.White), 1, 1, listOf(Keyword.Vigilance)))),
        granted = Keyword.FirstStrike,
    )

    // CR 509.1b: "can't block" until end of turn; CR 702.10a: haste
    @Test
    fun cartoucheOfZeal() = cartouche(
        name = "Sigil of Ardor",
        cost = "{R}",
        trigger = "target creature can't block this turn.",
        keyword = "haste. (It can attack and {T} no matter when it came under your control.)",
        effect = triggered(entersSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
        granted = Keyword.Haste,
    )

    // CR 508.1c, 509.1b: can't attack or block; CR 113.10, 602.2: the granted ability is the creature's, activated by its controller, who
    // gains the life
    @Test
    fun compulsoryRest() = card(
        name = "Enforced Slumber",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack or block.
            Enchanted creature has "{2}, Sacrifice this creature: You gain 2 life."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), affects = enchanted),
        static(has(activated(cost(mana("{2}"), sacrificeSelf), gainLife(2))), affects = enchanted),
    )

    // CR 613.4c: +3/+3; CR 113.10: the granted trigger is the creature's, so "your upkeep" is its controller's and "this creature" the creature
    @Test
    fun consumingFervor() = card(
        name = "Devouring Zeal",
        cost = "{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +3/+3 and has "At the beginning of your upkeep, put a -1/-1 counter on this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(3, 3), has(triggered(yourUpkeep, counters(Objects.Self, 1, m1m1))), affects = enchanted),
    )

    // CR 303.4b, 702.5d: enchanted player; CR 503.1: their upkeep, they are the active player; CR 701.21a: only a creature or planeswalker they
    // control; CR 118.12: "If the player can't" is whether they had one to sacrifice (the audit: one that can't be sacrificed isn't offered)
    @Test
    fun cruelReality() = card(
        name = "Bitter Verity",
        cost = "{5}{B}{B}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            At the beginning of enchanted player's upkeep, that player sacrifices a creature or planeswalker of their choice. If the player can't, they lose 5 life.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(enchantedPlayer)),
            Step.Choose(Choice.Objects(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Active))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Active),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            ifThen(Condition.Not(Condition.NonEmpty("sacrificed")), loseLife(5, Players.Active)),
        ),
    )

    // CR 603.6a, 119.3: 3 life as it enters; CR 113.10, 605.1a: the land's granted mana ability
    @Test
    fun giftOfParadise() = card(
        name = "Boon of the Oasis",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, you gain 3 life.
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, gainLife(3)),
        static(has(activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(2)), Players.You)))), affects = enchanted),
    )

    // CR 613.4b: base power and toughness (layer 7b)
    @Test
    fun illusoryWrappings() = card(
        name = "Gauze of Seeming",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has base power and toughness 0/2.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.SetPowerToughness(n(0), n(2)), affects = enchanted),
    )

    // CR 510.2, 603.2: combat damage to a player; CR 603.5: "you may" as it resolves; CR 113.10: the creature's own trigger
    @Test
    fun sixthSense() = card(
        name = "Keen Foresense",
        cost = "{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has "Whenever this creature deals combat damage to a player, you may draw a card."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(triggered(combatDamageToAPlayer, Step.May(listOf(draw(1)), Players.You))), affects = enchanted),
    )

    // CR 603.6a, 110.2: "that player" is the entering creature's controller, the enchanted player
    @Test
    fun trespassersCurse() = card(
        name = "Intruder's Hex",
        cost = "{1}{B}",
        type = "Enchantment — Aura Curse",
        text = """
            Enchant player
            Whenever a creature enchanted player controls enters, that player loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        enchantPlayer,
        triggered(enters(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(enchantedPlayer)))),
            loseLife(1, Players.ControllerOf(Objects.EventObject(EventRole.After))), gainLife(1)),
    )
}
