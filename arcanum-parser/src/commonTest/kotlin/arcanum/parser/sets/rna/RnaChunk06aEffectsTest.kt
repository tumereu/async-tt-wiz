package arcanum.parser.sets.rna

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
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

/** RNA chunk 06a: the unread wordings of the first half of chunk 06: a base power and toughness set from a revealed card until your next turn,
 * mana of a type a Gate could produce, a counter moved onto another target, a number counted for a can't-block, tokens counted by name in the
 * graveyard, tokens for each permanent destroyed, and damage to the player or planeswalker an attacker is attacking. */
class RnaChunk06aEffectsTest {
    private val gate = and(sub("Gate"), you)
    private val found = Objects.Bound("found")

    // CR 701.20a (reveal until), 613.4b (layer 7b, base power and toughness), 608.2h (the card's numbers as the ability resolves), 611.2a (until your
    // next turn); no creature card revealed: "that card" is undefined and nothing changes; CR 701.20a (all the revealed cards to the bottom)
    @Test
    fun amplifire() = card(
        name = "Rna06 Doubling Flame",
        cost = "{2}{R}{R}",
        type = "Creature — Elemental",
        pt = "1/1",
        text = """
            At the beginning of your upkeep, reveal cards from the top of your library until you reveal a creature card. Until your next turn, this creature's base power becomes twice that card's power and its base toughness becomes twice that card's toughness. Put the revealed cards on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.RevealUntil(creature, library = Players.You, count = n(1), reveal = true, foundBind = "found", restBind = "rest")),
            ifThen(Condition.NonEmpty("found"), doing(Effect.ApplyMechanics(
                listOf(Mechanic.SetPowerToughness(Value.Times(power(found), 2), Value.Times(toughness(found), 2))),
                Affected.Objects(Objects.Self), Duration.UntilYourNextTurn))),
            doing(Effect.Move(Objects.Union(listOf(found, Objects.Bound("rest"))), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 603.4 (intervening if); CR 106.7 (the types a Gate you control could produce: none without a Gate)
    @Test
    fun plazaOfHarmony() = card(
        name = "Rna06 Gatehouse Plaza",
        cost = null,
        type = "Land",
        text = """
            When this land enters, if you control two or more Gates, you gain 3 life.
            {T}: Add {C}.
            {T}: Add one mana of any type that a Gate you control could produce.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(3), interveningIf = Condition.Exists(gate, atLeast = 2)),
        tapForColorless,
        activated(cost(tap), add(ManaKind.AsCouldProduce(gate, n(1)))),
    )

    // CR 614.1c (each creature you control enters with an extra counter this turn); CR 122.5 (move: removed from one, put on the other), 115.3
    // ("another target": not the first target, this creature allowed)
    @Test
    fun combineGuildmage() = card(
        name = "Rna06 Combine Adept",
        cost = "{G}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = """
            {1}{G}, {T}: This turn, each creature you control enters with an additional +1/+1 counter on it.
            {1}{U}, {T}: Move a +1/+1 counter from target creature you control onto another target creature you control.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), tap), doing(Effect.ApplyMechanics(
            listOf(Mechanic.Replacement(EventPattern.ZoneChange(creatureYouControl, to = Zone.Battlefield), modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
            affects = null, duration = Duration.EndOfTurn))),
        activated(cost(mana("{1}{U}"), tap), doing(Effect.MoveCounters(target("creature"), target("other creature"), p1p1, n(1))),
            targets = listOf(slot("creature", creatureYouControl),
                TargetSlot("other creature", TargetKind.Objects(creatureYouControl), min = n(1), max = n(1), distinctFrom = listOf("creature")))),
    )

    // CR 608.2h, 611.2d (the number counted once, as the ability resolves); CR 611.2c (can't block: a rule change, so it covers every creature an
    // opponent controls with that little power while the turn lasts); CR 122.1 (+1/+1 counters on all creatures you control, this one too)
    @Test
    fun rumblingRuin() = card(
        name = "Rna06 Rumbling Wreck",
        cost = "{5}{R}",
        type = "Creature — Elemental",
        pt = "6/6",
        text = """
            When this creature enters, count the number of +1/+1 counters on creatures you control. Creatures your opponents control with power less than or equal to that number can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(Objects.Each(and(creatureOpponentControls,
            ObjectFilter.Power(Comparison.AtMost, Value.AsResolved(Value.Of(NumericProperty.Counters(p1p1), Objects.Each(creatureYouControl), arcanum.api.Combine.Total)))))),
            Duration.EndOfTurn))),
    )

    // CR 201.2 (cards named that name: every card with it, this one only once it is in the graveyard), CR 111.1, 107.1 (two plus the count)
    @Test
    fun goblinGathering() = card(
        name = "Rna06 Goblin Muster",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Create a number of 1/1 red Goblin creature tokens equal to two plus the number of cards named Rna06 Goblin Muster in your graveyard.",
    ) parsesTo abilities(
        spell(create(creatureToken("Goblin", listOf(Color.Red), 1, 1),
            Value.Sum(listOf(n(2), count(inYourGraveyard(ObjectFilter.Named("Rna06 Goblin Muster"))))))),
    )

    // CR 701.8a (only what was destroyed: not an indestructible or regenerated one), 608.2h (each one's controller as it last existed), 111.2
    @Test
    fun rampageOfTheClans() = card(
        name = "Rna06 Clan Rampage",
        cost = "{3}{G}",
        type = "Instant",
        text = "Destroy all artifacts and enchantments. For each permanent destroyed this way, its controller creates a 3/3 green Centaur creature token.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(Objects.Each(or(artifact, enchantment)), preBind = "destroyed")),
            Step.ForEach(Each.Objects(Objects.Bound("destroyed")), bind = "permanent", steps = listOf(
                doing(Effect.CreateToken(creatureToken("Centaur", listOf(Color.Green), 3, 3), n(1), controller = Players.ControllerOf(Objects.Bound("permanent")))))),
        ),
    )

    // CR 508.1 (an attack trigger of another creature); the player or planeswalker that creature attacks as the ability resolves (a battle is
    // neither, CR 506.3)
    @Test
    fun cavalcadeOfCalamity() = card(
        name = "Rna06 Calamity Parade",
        cost = "{1}{R}",
        type = "Enchantment",
        text = "Whenever a creature you control with power 1 or less attacks, this enchantment deals 1 damage to the player or planeswalker that creature is attacking.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(creatureYouControl, power(Comparison.AtMost, 1)))), damage(1, attackedBy(Objects.EventObject(EventRole.Object)))),
    )

    // CR 509.1h, 509.3c (becomes blocked, once a combat); CR 506.4 (a blocked creature is still attacking that player or planeswalker)
    @Test
    fun rakdosRoustabout() = card(
        name = "Rna06 Carnival Bruiser",
        cost = "{1}{B}{R}",
        type = "Creature — Ogre Warrior",
        pt = "3/2",
        text = "Whenever this creature becomes blocked, it deals 1 damage to the player or planeswalker it's attacking.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any)), damage(1, attackedBy(Objects.EventObject(EventRole.Object)))),
    )

    private fun attackedBy(attacker: Objects) = Recipients(objects = Objects.Where(Objects.AttackedBy(attacker), ObjectFilter.Type(arcanum.api.CardType.Planeswalker)),
        players = Players.AttackedBy(attacker))
}
