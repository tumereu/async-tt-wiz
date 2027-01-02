package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 07: spells and abilities that deal damage. */
class AlaChunk07DamageTest {
    /** "target player or planeswalker": one target */
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker",
        TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any), min = n(1), max = n(1))
    private val toPlayerOrPlaneswalker = Recipients(target = "player or planeswalker")
    private val creatureSlot = slot("creature", creature)
    private val toCreature = toObjects(target("creature"))
    private val flying = kw(Keyword.Flying.kind)

    private fun may(step: Step) = Step.May(listOf(step), player = Players.You)

    // CR 115.4, 608.2c: a targeted player discards, or the targeted planeswalker's controller does: a player has no controller, so never both
    @Test
    fun blackforkRuin() = card(
        name = "Blackfork Ruin", cost = "{1}{B}{R}", type = "Sorcery",
        text = "Blackfork Ruin deals 3 damage to target player or planeswalker. That player or that planeswalker's controller discards two cards.",
    ) parsesTo abilities(
        spell(
            damage(3, toPlayerOrPlaneswalker),
            discard(2, Players.Target("player or planeswalker")),
            discard(2, Players.ControllerOf(target("player or planeswalker"))),
            targets = listOf(playerOrPlaneswalker),
        ),
    )

    // CR 603.10a, 120.1: the creature as it died, dealt damage by this creature this turn
    @Test
    fun scarletcupAcolyte() = card(
        name = "Scarletcup Acolyte", cost = "{1}{B}{R}", type = "Creature — Human Wizard", pt = "1/1",
        text = """
            {T}: This creature deals 1 damage to target creature.
            Whenever a creature dealt damage by this creature this turn dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        activated(cost(tap), damage(1, toCreature), targets = listOf(creatureSlot)),
        triggered(
            dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object))),
            counters(Objects.Self, 1),
        ),
    )

    // CR 602.5d, 701.21a
    @Test
    fun gorepyreElemental() = card(
        name = "Gorepyre Elemental", cost = "{4}{R}", type = "Creature — Elemental", pt = "4/1",
        text = "Sacrifice this creature: It deals 4 damage to target creature. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), damage(4, toCreature), targets = listOf(creatureSlot), rules = asSorcery),
    )

    // CR 700.2, 115.3: one or both, each mode with its own target
    @Test
    fun splitboughBolt() = card(
        name = "Splitbough Bolt", cost = "{1}{R}{G}", type = "Instant",
        text = """
            Choose one or both —
            • Splitbough Bolt deals 3 damage to target creature with flying.
            • Splitbough Bolt deals 3 damage to target creature without flying.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(3, toCreature), targets = listOf(slot("creature", and(creature, flying)))),
            mode(damage(3, toCreature), targets = listOf(slot("creature", and(creature, not(flying))))),
            min = 1, max = 2,
        ))),
    )

    // CR 603.4, 513.1
    @Test
    fun giddyEmberkeeper() = card(
        name = "Giddy Emberkeeper", cost = "{2}{R}", type = "Creature — Human Druid Shaman", pt = "1/1",
        text = """
            At the beginning of your end step, if you control a creature with power 5 or greater, you may have this creature deal 2 damage to target player or planeswalker.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        triggered(
            stepBegins(TurnStep.End, PlayerFilter.You),
            may(damage(2, toPlayerOrPlaneswalker)),
            targets = listOf(playerOrPlaneswalker),
            interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 5), you), atLeast = 1),
        ),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You))),
    )

    // CR 700.4, 603.5
    @Test
    fun spittingBasker() = card(
        name = "Spitting Basker", cost = "{2}{R}", type = "Creature — Lizard", pt = "3/1",
        text = "Whenever another creature dies, you may have this creature deal 1 damage to target player or planeswalker.",
    ) parsesTo abilities(
        triggered(dies(and(another, creature)), may(damage(1, toPlayerOrPlaneswalker)), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 700.2, 400.3 (its owner's hand), 701.26a
    @Test
    fun sunwildCharm() = card(
        name = "Sunwild Charm", cost = "{R}{G}{W}", type = "Instant",
        text = """
            Choose one —
            • Sunwild Charm deals 3 damage to target creature.
            • Return target card from a graveyard to its owner's hand.
            • Tap all creatures target player controls.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(3, toCreature), targets = listOf(creatureSlot)),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
            mode(tapIt(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))))), targets = listOf(targetPlayer)),
        ))),
    )

    // CR 120.1: one damage event to the creatures and the players
    @Test
    fun boulderhurlPlatoon() = card(
        name = "Boulderhurl Platoon", cost = "{5}{W}{W}", type = "Creature — Rhino Soldier", pt = "5/7",
        text = "{4}{G}: This creature deals 2 damage to each creature with flying and each player.",
    ) parsesTo abilities(
        activated(manaCost("{4}{G}"),
            damage(2, Recipients(objects = Objects.Each(and(creature, flying)), players = Players.Each(PlayerFilter.Any)))),
    )

    // CR 608.2h: the hand is counted as the ability resolves
    @Test
    fun gnashingGloom() = card(
        name = "Gnashing Gloom", cost = "{6}{R}", type = "Enchantment",
        text = "Whenever a creature dies, you may have this enchantment deal damage to target player equal to the number of cards in that player's hand.",
    ) parsesTo abilities(
        triggered(
            dies(creature),
            may(damage(Value.HandSize(Players.Target("player")), Recipients(players = Players.Target("player")))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 603.6a
    @Test
    fun whereTitansStride() = card(
        name = "Where Titans Stride", cost = "{4}{R}", type = "Enchantment",
        text = "Whenever a creature you control with power 5 or greater enters, you may have this enchantment deal 5 damage to any target.",
    ) parsesTo abilities(
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 5))), may(damage(5, toAny)), targets = listOf(anyTarget)),
    )
}
