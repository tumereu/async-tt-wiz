package arcanum.parser.sets.m12

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Each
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
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2012 chunk 04a: the six cards from Sorin Markov to Doubling Chant. */
class M12Chunk04aUnreadTest {
    private val everyPlayer = Players.Each(PlayerFilter.Any)
    private fun eachPlayerSacrifices(filter: ObjectFilter): Step = Step.ForEach(Each.Players(everyPlayer), bind = "player", together = true, steps = listOf(
        Step.Choose(Choice.Objects(and(filter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)), bind = "sacrificed", chooser = Players.Bound("player")),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))

    // CR 119.5 (life total becomes), 724.1, 724.9: an opponent for the second ability, any player for the third
    @Test
    fun sablethornVesh() = card(
        name = "Sablethorn Vesh",
        cost = "{3}{B}{B}{B}",
        type = "Legendary Planeswalker — Sorin",
        loyalty = "4",
        text = """
            [+2]: Sablethorn Vesh deals 2 damage to any target and you gain 2 life.
            [−3]: Target opponent's life total becomes 10.
            [−7]: You control target player during that player's next turn.
        """,
    ) parsesTo abilities(
        loyalty(2, damage(2, toAny), gainLife(2), targets = listOf(anyTarget)),
        loyalty(-3, doing(Effect.SetLife(Players.Target("opponent"), n(10))), targets = listOf(targetOpponent)),
        loyalty(-7, doing(Effect.ControlNextTurn(Players.Target("player"), Players.You)), targets = listOf(targetPlayer)),
    )

    // CR 614.1c, 107.1c (none too), 607.2a, 604.3: its size is the total of the cards it exiled, for as long as they stay in exile (CR 400.7)
    @Test
    fun patchworkGravehulk() = card(
        name = "Patchwork Gravehulk",
        cost = "{4}{B}{B}{B}",
        type = "Creature — Zombie",
        pt = "*/*",
        text = """
            Trample
            As this creature enters, exile any number of creature cards from your graveyard.
            Patchwork Gravehulk's power is equal to the total power of the exiled cards and its toughness is equal to their total toughness.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Choose(inYourGraveyard(creature), count = null), from = Zone.Graveyard,
                postBind = "exiled", remember = "exiled"))), payer = Players.You, mandatory = true, bind = "paid"),
        ))))),
        Objects.Where(Objects.Remembered("exiled"), inZone(Zone.Exile)).let { cards ->
            static(Mechanic.SetPowerToughness(Value.Of(NumericProperty.Power, cards, Combine.Total), Value.Of(NumericProperty.Toughness, cards, Combine.Total)),
                characteristicDefining = true)
        },
    )

    // CR 603.2, 608.2d: the player who controls the creature that entered loses the life; you choose
    @Test
    fun tallowStreetWatcher() = card(
        name = "Tallow Street Watcher",
        cost = "{1}{B}",
        type = "Creature — Vampire Shaman",
        pt = "1/1",
        text = "Whenever a creature an opponent controls enters, you may have that player lose 1 life.",
    ) parsesTo abilities(
        triggered(enters(creatureOpponentControls), Step.May(listOf(loseLife(1, Players.EventPlayer)), Players.You)),
    )

    // CR 608.2e: four actions, each finished by every player before the next one's choices
    @Test
    fun pockedReaping() = card(
        name = "Pocked Reaping",
        cost = "{B}{B}",
        type = "Sorcery",
        text = "Each player loses 1 life, discards a card, sacrifices a creature of their choice, then sacrifices a land of their choice.",
    ) parsesTo abilities(
        spell(loseLife(1, everyPlayer), discard(1, everyPlayer), eachPlayerSacrifices(creature), eachPlayerSacrifices(land)),
    )

    // CR 603.4, 701.21a: every player's upkeep and every end step; whoever controls the creatures
    @Test
    fun callOfTheDrownedBarrow() = card(
        name = "Call of the Drowned Barrow",
        cost = "{4}{B}",
        type = "Enchantment",
        text = """
            At the beginning of each player's upkeep, that player sacrifices a non-Zombie creature of their choice.
            At the beginning of the end step, if no creatures are on the battlefield, sacrifice this enchantment.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any),
            Step.Choose(Choice.Objects(and(not(sub("Zombie")), creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Active))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Active),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), sacrificeIt, interveningIf = Condition.Not(Condition.Exists(creature, atLeast = 1))),
    )

    // CR 608.2c, 201.2a, 701.23h: a search you may make for each creature, all the cards found put onto the battlefield at once, then the shuffle
    @Test
    fun herdcallCanticle() = card(
        name = "Herdcall Canticle",
        cost = "{5}{G}",
        type = "Sorcery",
        text = "For each creature you control, you may search your library for a creature card with the same name as that creature. Put those cards onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Objects(Objects.Each(creatureYouControl)), bind = "permanent", steps = listOf(
                Step.May(listOf(search(and(creature, ObjectFilter.SameNameAs(Objects.Bound("permanent"))))), Players.You))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle),
    )
}
