package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The XLN Treasure cards (chunk 02). The invented names carry the oracle text of the real cards. */
class XlnChunk02TreasureTest {
    // CR 508.1d (a requirement on each opponent: one of their creatures attacks you or a planeswalker you control), 513.1, 111.10a
    @Test
    fun hoardOfEnticement() = card(
        name = "Hoard of Enticement",
        cost = "{3}{R}",
        type = "Enchantment",
        text = """
            Each opponent must attack you or a planeswalker you control with at least one creature each combat if able.
            At the beginning of your end step, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.MustAttackWithACreature(Recipients(objects = Objects.Each(and(planeswalker, you)), players = Players.You))),
            affects = Affected.Players(Players.Each(PlayerFilter.Opponent)),
        ),
        triggered(yourEndStep, createTreasure()),
    )

    // CR 606.3 (loyalty abilities), 115.1 (target player), 119.5 (a life total becoming a number), 111.10a
    @Test
    fun zarnakaRelicHunter() = card(
        name = "Zarnaka, Relic Hunter",
        cost = "{4}{B}{G}",
        type = "Legendary Planeswalker — Vraska",
        loyalty = "6",
        text = """
            [+2]: Create a 2/2 black Pirate creature token with menace.
            [−3]: Destroy target artifact, creature, or enchantment. Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            [−10]: Target player's life total becomes 1.
        """,
    ) parsesTo abilities(
        loyalty(2, create(creatureToken("Pirate", listOf(Color.Black), 2, 2, listOf(Keyword.Menace)))),
        loyalty(-3, destroy(target("permanent")), createTreasure(), targets = listOf(slot("permanent", or(artifact, creature, enchantment)))),
        loyalty(-10, doing(Effect.SetLife(Players.Target("player"), n(1))), targets = listOf(targetPlayer)),
    )

    // CR 702.10 (haste), 508.1m (attack trigger), 701.21 (sacrifice), 111.10a
    @Test
    fun captainBrinnaGale() = card(
        name = "Captain Brinna Gale",
        cost = "{2}{R}",
        type = "Legendary Creature — Human Pirate",
        pt = "2/2",
        text = """
            Haste
            Whenever Captain Brinna Gale attacks, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            Whenever you sacrifice a Treasure, Captain Brinna Gale gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf, createTreasure()),
        triggered(on(EventPattern.Sacrifice(and(treasures, you))), pump(Objects.Self, 1, 0)),
    )

    // CR 701.8 (destroy), 111.10a
    @Test
    fun commissionedKilling() = card(
        name = "Commissioned Killing",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """Destroy target creature. Create two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")""",
    ) parsesTo abilities(
        spell(destroy(target("creature")), createTreasure(n(2)), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c (a +1/+1 per artifact, counted continuously), 602.1, 111.10a
    @Test
    fun sharpshotLooters() = card(
        name = "Sharpshot Looters",
        cost = "{3}{U}{B}",
        type = "Creature — Human Pirate",
        pt = "3/3",
        text = """
            This creature gets +1/+1 for each artifact you control.
            {2}{U}{B}: Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(artifact, you)), count(and(artifact, you)))),
        activated(manaCost("{2}{U}{B}"), createTreasure()),
    )

    // CR 400.7 (a return to hand), 111.10a
    @Test
    fun fathomsOfLonging() = card(
        name = "Fathoms of Longing",
        cost = "{2}{U}",
        type = "Instant",
        text = """Return target creature to its owner's hand. Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")""",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), createTreasure(), targets = listOf(slot("creature", creature))),
    )

    // CR 700.4 (dies), 603.4 (an intervening if), 104.2b (an effect that says a player wins), 111.10a
    @Test
    fun wallowInWealth() = card(
        name = "Wallow in Wealth",
        cost = "{4}{B}",
        type = "Enchantment",
        text = """
            Whenever a creature an opponent controls dies, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
            At the beginning of your upkeep, if you control ten or more Treasures, you win the game.
        """,
    ) parsesTo abilities(
        triggered(dies(and(creature, opponents)), createTreasure()),
        triggered(yourUpkeep, doing(Effect.WinGame(Players.You)), interveningIf = youControl(treasures, 10)),
    )

    // CR 602.1, 701.21 (sacrifice costs), 111.10a
    @Test
    fun mercilessCutthroat() = card(
        name = "Merciless Cutthroat",
        cost = "{2}{B}",
        type = "Creature — Orc Pirate",
        pt = "3/2",
        text = """
            {2}{B}, Sacrifice a creature: Create two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")
            Sacrifice three Treasures: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), sacrificeA(creature)), createTreasure(n(2))),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(treasures, count = n(3)))), draw(1)),
    )

    // CR 701.6 (counter), 608.2h (the countered spell's mana value as it last existed), 111.10a
    @Test
    fun charmEmbezzlement() {
        val mv = Value.Of(NumericProperty.ManaValue, Objects.Target("spell"), Combine.Single)
        card(
            name = "Charm Embezzlement",
            cost = "{3}{U}{U}",
            type = "Instant",
            text = """Counter target spell. Create X Treasure tokens, where X is that spell's mana value. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")""",
        ) parsesTo abilities(
            spell(Step.Do(Effect.Counter(Objects.Target("spell"))), createTreasure(mv), targets = listOf(slot("spell", spellFilter))),
        )
    }

    // CR 700.4 (dies), 115.1 (target opponent), 111.2 (the opponent creates the tokens and controls them), 111.10a
    @Test
    fun bountiedBrigands() = card(
        name = "Bountied Brigands",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "4/3",
        text = """When this creature dies, target opponent creates two Treasure tokens. (They're artifacts with "{T}, Sacrifice this token: Add one mana of any color.")""",
    ) parsesTo abilities(
        triggered(diesSelf, Step.Do(Effect.CreateToken(treasure, n(2), Players.Target("opponent"))), targets = listOf(targetOpponent)),
    )
}
