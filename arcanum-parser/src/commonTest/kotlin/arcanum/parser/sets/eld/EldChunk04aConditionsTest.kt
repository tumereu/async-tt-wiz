package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 04a: "if that player can't" with a list of instructions, an "instead" settled by the mana spent, "you may have … If you do",
 * "if a player does" with a list, "if the player does" after a random discard, and a mass base power and toughness with trample. */
class EldChunk04aConditionsTest {
    private val opponentsMaySacrifice = Step.Pay(Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1))))),
        payer = Players.Each(PlayerFilter.Opponent), bind = "sacrificed")

    // CR 701.21a, 608.2c: "can't" = nothing was sacrificed; "they" is the upkeep's player, "you" this enchantment's controller, in order
    @Test
    fun omenOfDoom() = card(
        name = "Omen of Doom",
        cost = "{2}{W}{B}",
        type = "Enchantment",
        text = "At the beginning of each player's upkeep, that player sacrifices a nonland, nontoken permanent of their choice. If that player can't, they discard a card, they lose 2 life, you draw a card, you gain 2 life, you create a 2/2 white Knight creature token with vigilance, then you sacrifice this enchantment.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any),
            Step.Choose(Choice.Objects(and(nonland, not(token), permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Active))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Active),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            ifThen(Condition.Not(Condition.NonEmpty("sacrificed")),
                discard(1, Players.Active),
                loseLife(2, Players.Active),
                draw(1),
                gainLife(2),
                create(creatureToken("Knight", listOf(Color.White), 2, 2, listOf(Keyword.Vigilance))),
                doing(Effect.Sacrifice(Objects.Self, by = Players.You)),
            ),
        ),
    )

    // CR 601.2d (the division is still chosen as it is cast), 601.2h, 608.2c: seven red mana spent means 7 damage to each of the same targets
    @Test
    fun rivenStroke() = card(
        name = "Riven Stroke",
        cost = "{6}{R}",
        type = "Sorcery",
        text = "Riven Stroke deals 7 damage divided as you choose among one, two, or three targets. If at least seven red mana was spent to cast this spell, instead Riven Stroke deals 7 damage to each of those permanents and/or players.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Compare(Value.ManaSpent(color = Color.Red, of = Objects.Self), Comparison.AtLeast, n(7)),
                damage(7, toAny),
                otherwise = listOf(damage(Value.DividedShare, toAny))),
            targets = listOf(anyTarget.copy(min = n(1), max = n(3), divided = n(7))),
        ),
    )

    // CR 608.2d: one creature chosen as it resolves, not targeted and not each of them; CR 118.12: "if you do" = you chose to have it
    // deal the damage and could, prevented or not (aer fixes: was "damage was dealt")
    @Test
    fun balefulSteward() = card(
        name = "Baleful Steward",
        cost = "{3}{B}",
        type = "Creature — Human Noble",
        pt = "4/2",
        text = "When this creature enters, you may have it deal 2 damage to another creature you control. If you do, draw a card.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(steps = listOf(
                Step.Choose(Choice.Objects(and(another, creature, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
                damage(2, toObjects(Objects.Bound("chosen"))),
            ), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), draw(1)),
        ),
    )

    // CR 205.1b ("artifact creature" keeps its types), 613.4b, 122.1a; "it" is the target
    @Test
    fun tinkerhallElders() = card(
        name = "Tinkerhall Elders",
        cost = "{6}{U}",
        type = "Creature — Human Artificer",
        pt = "4/4",
        text = """
            Artifact creatures you control have flying.
            At the beginning of combat on your turn, you may have target noncreature artifact you control become a 0/0 artifact creature. If you do, put four +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying), affects = Objects.Each(and(artifact, creature, you))),
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(steps = listOf(doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(0), n(0))),
                Affected.Objects(target("artifact")), Duration.Indefinitely))), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), counters(target("artifact"), 4)),
            targets = listOf(slot("artifact", and(not(creature), artifact, you))),
        ),
    )

    // CR 118.12, 101.4: any opponent may sacrifice; "if a player does" = one did, then three instructions
    @Test
    fun gorgebridgeTroll() = card(
        name = "Gorgebridge Troll",
        cost = "{3}{B}{B}",
        type = "Creature — Troll",
        pt = "8/8",
        text = """
            Trample, haste
            When this creature enters, target opponent creates three 0/1 white Goat creature tokens.
            At the beginning of combat on your turn, any opponent may sacrifice a creature of their choice. If a player does, tap this creature, you gain 3 life, and you draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(entersSelf,
            doing(Effect.CreateToken(creatureToken("Goat", listOf(Color.White), 0, 1), n(3), Players.Target("opponent"))),
            targets = listOf(targetOpponent)),
        triggered(beginningOfCombatOnYourTurn,
            opponentsMaySacrifice,
            ifThen(Condition.Did("sacrificed"), tapIt(Objects.Self), gainLife(3), draw(1)),
        ),
    )

    // CR 701.9b, 608.2c: "if the player does" = a card was discarded (none from an empty hand)
    @Test
    fun headcrackerOgre() = card(
        name = "Headcracker Ogre",
        cost = "{3}{R}",
        type = "Creature — Ogre",
        pt = "4/3",
        text = "Whenever this creature deals damage to an opponent, that player discards a card at random. If the player does, they draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Opponent))),
            doing(Effect.Discard(Players.EventPlayer, n(1), ObjectFilter.Any, random = true, postBind = "discarded")),
            ifThen(Condition.NonEmpty("discarded"), draw(1, Players.EventPlayer)),
        ),
    )

    // CR 613.4b (base power and toughness), 611.2c (the creatures as it resolves), 707.2, 615.1
    @Test
    fun ivoTheTrickster() = card(
        name = "Ivo, the Trickster",
        cost = "{4}{G}{U}",
        type = "Legendary Planeswalker — Oko",
        loyalty = "4",
        text = """
            [+1]: Put two +1/+1 counters on up to one target creature you control.
            [0]: Until end of turn, Ivo becomes a copy of target creature you control. Prevent all damage that would be dealt to him this turn.
            [−7]: Until end of turn, each creature you control has base power and toughness 10/10 and gains trample.
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creature"), 2), targets = listOf(slot("creature", creatureYouControl, min = 0))),
        loyalty(0, untilEndOfTurn(Objects.Self, Mechanic.CopyOf(target("creature"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))),
                null, Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureYouControl))),
        loyalty(-7, untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.SetPowerToughness(n(10), n(10)), has(Keyword.Trample))),
    )
}
