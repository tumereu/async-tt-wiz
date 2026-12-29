package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 12: an additional cost, spells that can't be countered, a counterspell, tokens, damage, charms, draws and granted abilities. */
class KtkChunk12SpellsAndEnchantmentsTest {
    private val goblin = creatureToken("Goblin", listOf(Color.Red), 1, 1)
    private val warrior = creatureToken("Warrior", listOf(Color.White), 1, 1)
    private val x = Value.Announced("X")

    // CR 601.2b, f: discarding is part of the cost, a cost of its own and not an instruction
    @Test
    fun naggingTemptation() = card(
        name = "Nagging Temptation", cost = "{1}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(static(Mechanic.AdditionalCost(cost = cost(discardACard))), spell(draw(2)))

    // CR 113.6g, 101.2
    @Test
    fun torrakWyrmfist() = card(
        name = "Torrak, Wyrmfist", cost = "{2}{G}{U}{R}", type = "Legendary Creature — Human Warrior", pt = "6/6",
        text = """
            Flash
            This spell can't be countered.
            Creature spells you control can't be countered.
            Other creatures you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CantBeCountered),
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(creature, spellFilter, you))),
        static(has(Keyword.Trample), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 115.6: the second target is optional, and any player's creature
    @Test
    fun snareTheSpirit() = card(
        name = "Snare the Spirit", cost = "{G}{U}{R}", type = "Instant",
        text = "Counter target creature spell. Put two +1/+1 counters on up to one target creature.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), counters(target("creature"), 2),
            targets = listOf(slot("spell", and(creature, spellFilter)), slot("creature", creature, min = 0))),
    )

    // CR 118.12
    @Test
    fun goblinRockfall() = card(
        name = "Goblin Rockfall", cost = "{2}{R}", type = "Enchantment",
        text = "Whenever you cast a noncreature spell, you may pay {1}. If you do, create a 1/1 red Goblin creature token with haste.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Goblin", listOf(Color.Red), 1, 1, listOf(Keyword.Haste))))),
    )

    // CR 107.3i, 608.2h
    @Test
    fun elderTreeSummons() {
        val greatest = Value.Of(NumericProperty.Toughness, Objects.Each(creatureYouControl), Combine.Greatest)
        card(
            name = "Elder-Tree Summons", cost = "{B}{G}", type = "Sorcery",
            text = "Create an X/X black and green Spirit Warrior creature token, where X is the greatest toughness among creatures you control.",
        ) parsesTo abilities(
            spell(create(TokenSpec.Defined(FaceDefinition("Spirit Warrior Token", colorIndicator = listOf(Color.Black, Color.Green),
                types = listOf(CardType.Creature), subtypes = listOf(Subtype("Spirit"), Subtype("Warrior")), power = PrintedNumber.X,
                toughness = PrintedNumber.X), power = greatest, toughness = greatest))),
        )
    }

    // CR 508.4
    @Test
    fun warbandSupremacy() = card(
        name = "Warband Supremacy", cost = "{R}{W}{B}", type = "Enchantment",
        text = """
            Whenever a nontoken creature you control attacks, create a 1/1 red Goblin creature token that's tapped and attacking.
            Sacrifice this enchantment: Creatures you control get +0/+3 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(not(token), creature, you))),
            doing(Effect.CreateToken(goblin, n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
        activated(cost(sacrificeSelf), pump(Objects.Each(creatureYouControl), 0, 3)),
    )

    @Test
    fun answerTheMuster() = card(
        name = "Answer the Muster", cost = "{4}{W}", type = "Instant",
        text = "Create three 1/1 white Warrior creature tokens.",
    ) parsesTo abilities(spell(create(warrior, n(3))))

    // CR 608.2c: one or the other amount, never both
    @Test
    fun toppleTheTall() = card(
        name = "Topple the Tall", cost = "{3}{R}", type = "Instant",
        text = "Topple the Tall deals 3 damage to target creature. If that creature has a +1/+1 counter on it, Topple the Tall deals 5 damage to it instead.",
    ) parsesTo abilities(
        spell(ifThen(Condition.ObjectMatches(target("creature"), withP1p1), damage(5, toObjects(target("creature"))),
            otherwise = listOf(damage(3, toObjects(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.21a, 101.4: each opponent chooses among their own creatures only
    @Test
    fun thunderousVerdict() {
        val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))
        card(
            name = "Thunderous Verdict", cost = "{R}{W}{B}", type = "Instant",
            text = "Thunderous Verdict deals 2 damage to each opponent. Each opponent sacrifices a creature with the greatest power among creatures " +
                "that player controls.",
        ) parsesTo abilities(
            spell(damage(2, eachOpponent),
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(and(creature, theirs, ObjectFilter.Power(Comparison.Equal,
                        Value.Of(NumericProperty.Power, Objects.Each(and(creature, theirs)), Combine.Greatest))), n(1), n(1)),
                        bind = "sacrificed", chooser = Players.Bound("opponent")),
                    doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
        )
    }

    // CR 700.2; 608.2c: "they" are the two tokens; 701.9b: another player chooses the card discarded
    @Test
    fun warbandCharm() = card(
        name = "Warband Charm", cost = "{R}{W}{B}", type = "Instant",
        text = """
            Choose one —
            • Warband Charm deals 4 damage to target creature.
            • Create two 1/1 white Warrior creature tokens. They gain first strike until end of turn.
            • Target opponent reveals their hand. You choose a noncreature, nonland card from it. That player discards that card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
            mode(create(warrior, n(2), bind = "tokens"), gains(Objects.Bound("tokens"), Keyword.FirstStrike)),
            mode(
                doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
                Step.Choose(Choice.Objects(and(not(creature), nonland), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
                targets = listOf(targetOpponent)),
        ))),
    )

    // CR 107.3a
    @Test
    fun downburstGale() = card(
        name = "Downburst Gale", cost = "{X}{G}", type = "Instant",
        text = "Downburst Gale deals X damage to each creature with flying.",
    ) parsesTo abilities(spell(damage(x, toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind))))), announced = listOf("X")))

    // CR 105.2a: monocolored is exactly one colour
    @Test
    fun mirebroodCharm() = card(
        name = "Mirebrood Charm", cost = "{B}{G}{U}", type = "Instant",
        text = """
            Choose one —
            • Destroy target monocolored creature.
            • Destroy target artifact or enchantment.
            • Draw two cards, then discard a card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(ObjectFilter.Monocolored, creature)))),
            mode(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
            mode(draw(2), discard(1)),
        ))),
    )

    // CR 608.2c, h: the hand is counted after the draw
    @Test
    fun followTheCurrent() = card(
        name = "Follow the Current", cost = "{3}{U}{R}", type = "Sorcery",
        text = "Draw a card. Follow the Current deals damage to any target equal to the number of cards in your hand.",
    ) parsesTo abilities(
        spell(draw(1), damage(count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), toAny), targets = listOf(anyTarget)),
    )

    // CR 509.1b
    @Test
    fun withstandTheDunes() = card(
        name = "Withstand the Dunes", cost = "{1}{W}", type = "Enchantment",
        text = """
            Creatures you control have vigilance.
            Each creature you control can block an additional creature each combat.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Vigilance), affects = Objects.Each(creatureYouControl)),
        static(Mechanic.CanBlockAdditional(1), affects = Objects.Each(creatureYouControl)),
    )

    // CR 603.6a, 608.2d
    @Test
    fun frontierSupremacy() = card(
        name = "Frontier Supremacy", cost = "{G}{U}{R}", type = "Enchantment",
        text = """
            Creatures you control have haste.
            Whenever a creature you control with power 4 or greater enters, you may draw a card.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl)),
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 4))), Step.May(listOf(draw(1)), player = Players.You)),
    )
}
