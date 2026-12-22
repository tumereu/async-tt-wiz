package arcanum.parser.sets.xln

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The XLN raid cards (chunk 01). The invented names carry the oracle text of the real cards. */
class XlnChunk01RaidTest {
    /** "Raid — This creature enters with a +1/+1 counter on it if you attacked this turn." (CR 614.1c, 122.1) */
    private val raidEntersWithACounter = Ability.Static(
        listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))),
        )),
        affects = Affected.Objects(Objects.Self),
        condition = raid,
        abilityWord = "Raid",
    )

    /** "you may draw a card. If you do, discard a card." (CR 608.2c: the draw is the optional step the discard depends on) */
    private val mayLoot = arrayOf(
        Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
        ifThen(Condition.Did("paid"), discard(1)),
    )

    // CR 603.4 (raid checked as it triggers and resolves), 701.20 (reveal), 608.2h: the life lost is the mana value of the card the
    // ability revealed and put into your hand
    @Test
    fun ashenWreckRaider() = card(
        name = "Ashen Wreck Raider",
        cost = "{2}{B}",
        type = "Creature — Orc Pirate",
        pt = "3/2",
        text = "Raid — At the beginning of your end step, if you attacked this turn, reveal the top card of your library and put that card into your hand. You lose life equal to the card's mana value.",
    ) parsesTo abilities(
        triggered(
            yourEndStep,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            move(Objects.Bound("revealed"), Zone.Hand),
            doing(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single))),
            interveningIf = raid,
            abilityWord = "Raid",
        ),
    )

    // CR 603.4, 701.9a (the player discards a card of their choice)
    @Test
    fun bilgewaterTaunter() = card(
        name = "Bilgewater Taunter",
        cost = "{2}{B}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = "Raid — When this creature enters, if you attacked this turn, target opponent discards a card.",
    ) parsesTo abilities(
        triggered(entersSelf, discard(1, Players.Target("opponent")), targets = listOf(targetOpponent), interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 207.2c, 608.2c: 6 damage instead of 3 to the same target if you attacked this turn (checked on resolution)
    @Test
    fun cannonadeFlare() = card(
        name = "Cannonade Flare",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Cannonade Flare deals 3 damage to target creature.
            Raid — Cannonade Flare deals 6 damage instead if you attacked this turn.
        """,
    ) parsesTo abilities(
        spell(
            Step.If(raid, then = listOf(damage(6, toObjects(target("creature")))), otherwise = listOf(damage(3, toObjects(target("creature"))))),
            targets = listOf(slot("creature", creature)),
        ).copy(abilityWord = "Raid"),
    )

    // CR 701.9a, 608.2c (the paragraphs in order; the raid one checked as the spell resolves), 111.10a (Treasure)
    @Test
    fun ruthlessRansack() = card(
        name = "Ruthless Ransack",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent discards two cards.
            Raid — If you attacked this turn, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        spell(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
        spell(ifThen(raid, createTreasure())).copy(abilityWord = "Raid"),
    )

    // CR 603.4, 608.2c
    @Test
    fun brinerovingLooter() = card(
        name = "Brineroving Looter",
        cost = "{2}{U}{R}",
        type = "Creature — Human Pirate",
        pt = "4/3",
        text = "Raid — At the beginning of your end step, if you attacked this turn, you may draw a card. If you do, discard a card.",
    ) parsesTo abilities(
        triggered(yourEndStep, *mayLoot, interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 701.9a (a discard event per card), 603.2: the discarding opponent is "that player"; CR 603.4 for the raid trigger
    @Test
    fun plunderersWake() = card(
        name = "Plunderers' Wake",
        cost = "{3}{B}",
        type = "Enchantment",
        text = """
            Whenever an opponent discards a card, that player loses 2 life.
            Raid — At the beginning of your end step, if you attacked this turn, target opponent discards a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.Opponent)), loseLife(2, Players.EventPlayer)),
        triggered(yourEndStep, discard(1, Players.Target("opponent")), targets = listOf(targetOpponent), interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 602.1b (an activation instruction), 113.6m: the ability works from the graveyard and returns this card
    @Test
    fun recurringBroadside() = card(
        name = "Recurring Broadside",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Recurring Broadside deals 3 damage to any target.
            Raid — {3}{R}{R}: Return this card from your graveyard to your hand. Activate only if you attacked this turn.
        """,
    ) parsesTo abilities(
        spell(damage(3, toAny), targets = listOf(anyTarget)),
        activated(
            manaCost("{3}{R}{R}"),
            move(Objects.Self, Zone.Hand),
            rules = ActivationRules(condition = raid, timing = Timing.Any, activatedBy = PlayerFilter.You),
            functionsIn = listOf(Zone.Graveyard),
            abilityWord = "Raid",
        ),
    )

    // CR 702.7 (first strike), 614.1c
    @Test
    fun ratlineScamperer() = card(
        name = "Ratline Scamperer",
        cost = "{R}",
        type = "Creature — Goblin Pirate",
        pt = "1/1",
        text = """
            First strike
            Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        raidEntersWithACounter,
    )

    // CR 603.4, 608.2c
    @Test
    fun flotsamLooter() = card(
        name = "Flotsam Looter",
        cost = "{1}{U}",
        type = "Creature — Human Pirate",
        pt = "2/1",
        text = "Raid — When this creature enters, if you attacked this turn, you may draw a card. If you do, discard a card.",
    ) parsesTo abilities(
        triggered(entersSelf, *mayLoot, interveningIf = raid, abilityWord = "Raid"),
    )

    // CR 702.9 (flying), 614.1c
    @Test
    fun galeFleetSkyhand() = card(
        name = "Gale Fleet Skyhand",
        cost = "{1}{U}",
        type = "Creature — Human Pirate",
        pt = "1/2",
        text = """
            Flying
            Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        raidEntersWithACounter,
    )

    // CR 603.4, 701.21a: the targeted opponent chooses a permanent they control and sacrifices it
    @Test
    fun squallFleetTorcher() = card(
        name = "Squall Fleet Torcher",
        cost = "{4}{R}",
        type = "Creature — Orc Pirate",
        pt = "4/4",
        text = "Raid — When this creature enters, if you attacked this turn, target opponent sacrifices a permanent of their choice.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.Choose(Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("opponent")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent),
            interveningIf = raid,
            abilityWord = "Raid",
        ),
    )
}
