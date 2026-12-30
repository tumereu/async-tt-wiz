package arcanum.parser.sets.ths

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.CardType
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** THS chunk 09: a blocking restriction, counterspells, tokens, damage, destruction and draws. */
class ThsChunk09CounterTokensDamageDestroyDrawTest {
    private fun devotion(color: Color): Value = Value.Devotion(listOf(color), Players.You)
    private fun toControllerOf(slot: String): Recipients = Recipients(players = Players.ControllerOf(target(slot)))

    // ---- Blocking

    // CR 509.1b
    @Test
    fun mistborneWisp() = card(
        name = "Mistborne Wisp",
        cost = "{1}{U}",
        type = "Creature — Elemental",
        pt = "2/1",
        text = """
            Flying
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),
    )

    // ---- Counterspells

    // CR 701.6a, 105.2
    @Test
    fun contradictingWord() = card(
        name = "Contradicting Word",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target blue spell.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(ObjectFilter.OfColor(Color.Blue), spellFilter)))),
    )

    // CR 701.6a, 111.2, 608.2h: the countered spell's controller creates the token
    @Test
    fun requiemOfSwans() = card(
        name = "Requiem of Swans",
        cost = "{U}",
        type = "Instant",
        text = "Counter target enchantment, instant, or sorcery spell. Its controller creates a 2/2 blue Bird creature token with flying.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            doing(Effect.CreateToken(creatureToken("Bird", listOf(Color.Blue), 2, 2, abilities = listOf(Keyword.Flying)), n(1),
                Players.ControllerOf(target("spell")))),
            targets = listOf(slot("spell", and(or(enchantment, instant, sorcery), spellFilter))),
        ),
    )

    // ---- Tokens

    // CR 700.5, 111.4, 701.21a: you choose the creature among your own as the upkeep trigger resolves
    @Test
    fun harpyhostTyrant() = card(
        name = "Harpyhost Tyrant",
        cost = "{5}{B}{B}",
        type = "Creature — Demon",
        pt = "6/6",
        text = """
            Flying
            When this creature enters, create a number of 1/1 black Harpy creature tokens with flying equal to your devotion to black. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)
            At the beginning of your upkeep, sacrifice a creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(creatureToken("Harpy", listOf(Color.Black), 1, 1, abilities = listOf(Keyword.Flying)), count = devotion(Color.Black))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
    )

    // CR 606.4, 701.8a, 114.1: the emblem's static ability covers the creatures you control while it lasts (CR 611.3a)
    @Test
    fun ismeneDawnsVanguard() = card(
        name = "Ismene, Dawn's Vanguard",
        cost = "{4}{W}{W}",
        type = "Legendary Planeswalker — Elspeth",
        loyalty = "4",
        text = """
            [+1]: Create three 1/1 white Soldier creature tokens.
            [−3]: Destroy all creatures with power 4 or greater.
            [−7]: You get an emblem with "Creatures you control get +2/+2 and have flying."
        """,
    ) parsesTo abilities(
        loyalty(1, create(soldier, n(3))),
        loyalty(-3, destroy(Objects.Each(and(creature, power(Comparison.AtLeast, 4))))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(static(pt(2, 2), has(Keyword.Flying), affects = Objects.Each(creatureYouControl))), Players.You))),
    )

    // CR 700.5
    @Test
    fun preacherOfTheSunpath() = card(
        name = "Preacher of the Sunpath",
        cost = "{4}{W}{W}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = "When this creature enters, create a number of 1/1 white Soldier creature tokens equal to your devotion to white. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)",
    ) parsesTo abilities(
        triggered(entersSelf, create(soldier, count = devotion(Color.White))),
    )

    // ---- Damage

    // CR 601.2d, 115.6: divided as it is cast; "any number" may be none
    @Test
    fun cragfallBarrage() = card(
        name = "Cragfall Barrage",
        cost = "{6}{R}{R}",
        type = "Instant",
        text = "Cragfall Barrage deals 5 damage divided as you choose among any number of targets.",
    ) parsesTo abilities(
        spell(damage(Value.DividedShare, toAny), targets = listOf(anyTarget.copy(min = n(0), max = null, divided = n(5)))),
    )

    // CR 700.5, 120.1
    @Test
    fun zealotOfTheForgePits() = card(
        name = "Zealot of the Forge Pits",
        cost = "{3}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "4/2",
        text = "When this creature enters, it deals damage to each opponent equal to your devotion to red. (Each {R} in the mana costs of permanents you control counts toward your devotion to red.)",
    ) parsesTo abilities(
        triggered(entersSelf, damage(devotion(Color.Red), eachOpponent)),
    )

    // CR 701.21a: a cost sacrifices only what its payer controls, so its filter needn't say so; CR 113.6m: the second ability functions only in the
    // graveyard it returns the card from
    @Test
    fun tyrrhemonTheSlayerKing() = card(
        name = "Tyrrhemon, the Slayer King",
        cost = "{B}{R}",
        type = "Legendary Creature — Zombie Warrior",
        pt = "2/2",
        text = """
            {1}{R}, Sacrifice another creature: Tyrrhemon deals 2 damage to target player or planeswalker.
            {1}{B}, Sacrifice a creature: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}"), sacrificeA(and(another, creature))), damage(2, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
                min = n(1), max = n(1)))),
        activated(cost(mana("{1}{B}"), sacrificeA(creature)), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // ---- Destruction

    // CR 701.8a, 105.2
    @Test
    fun umbralTreachery() = card(
        name = "Umbral Treachery",
        cost = "{B}",
        type = "Instant",
        text = "Destroy target black creature.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(ObjectFilter.OfColor(Color.Black), creature)))),
    )

    // CR 608.2h: the damage doesn't ask whether the permanent was destroyed
    @Test
    fun ruinousFestivity() = card(
        name = "Ruinous Festivity",
        cost = "{R}{G}",
        type = "Instant",
        text = "Destroy target artifact or enchantment. Ruinous Festivity deals 2 damage to that permanent's controller.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), damage(2, toControllerOf("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 608.2c, 608.2h: "that land" is the target, destroyed or not (an indestructible Mountain's controller is dealt the damage too); a land type
    // names only lands (CR 205.3i)
    @Test
    fun summitOutburst() = card(
        name = "Summit Outburst",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Destroy target Mountain. Summit Outburst deals 3 damage to that land's controller.",
    ) parsesTo abilities(
        spell(destroy(target("Mountain")), damage(3, toControllerOf("Mountain")), targets = listOf(slot("Mountain", sub("Mountain")))),
    )

    // Cryoclasm's wording, CR 608.2c, 608.2h: the same with either of two land types
    @Test
    fun shorelineCataclysm() = card(
        name = "Shoreline Cataclysm",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Destroy target Plains or Island. Shoreline Cataclysm deals 3 damage to that land's controller.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), damage(3, toControllerOf("permanent")),
            targets = listOf(slot("permanent", or(sub("Plains"), sub("Island"))))),
    )

    // CR 602.2b, 701.21a
    @Test
    fun devoteeOfTheBattlefront() = card(
        name = "Devotee of the Battlefront",
        cost = "{R}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = "{3}{W}, Sacrifice this creature: Destroy target enchantment.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{W}"), sacrificeSelf), destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
    )

    // CR 701.8a, 119.3
    @Test
    fun beamOfUnbinding() = card(
        name = "Beam of Unbinding",
        cost = "{2}{W}",
        type = "Instant",
        text = "Destroy target enchantment. You gain 3 life.",
    ) parsesTo abilities(
        spell(destroy(target("enchantment")), gainLife(3), targets = listOf(slot("enchantment", enchantment))),
    )

    // ---- Draws

    // CR 510.3a, 508.1d
    @Test
    fun bidentOfTheDeepMother() = card(
        name = "Bident of the Deep Mother",
        cost = "{2}{U}{U}",
        type = "Legendary Enchantment Artifact",
        text = """
            Whenever a creature you control deals combat damage to a player, you may draw a card.
            {1}{U}, {T}: Creatures your opponents control attack this turn if able.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(draw(1)), Players.You)),
        activated(cost(mana("{1}{U}"), tap), untilEndOfTurn(Objects.Each(creatureOpponentControls), Mechanic.MustAttack())),
    )

    // CR 608.2c, 603.4: the "if" follows the instruction, so it isn't an intervening one: it is asked only as the trigger resolves
    @Test
    fun annalistOfGreatDeeds() = card(
        name = "Annalist of Great Deeds",
        cost = "{1}{G}{W}",
        type = "Creature — Centaur Wizard",
        pt = "3/3",
        text = "When this creature enters, draw a card if you control a creature with a +1/+1 counter on it.",
    ) parsesTo abilities(
        triggered(entersSelf, ifThen(Condition.Exists(and(creature, ObjectFilter.HasCounter(p1p1, atLeast = 1), you), atLeast = 1), draw(1))),
    )
}
