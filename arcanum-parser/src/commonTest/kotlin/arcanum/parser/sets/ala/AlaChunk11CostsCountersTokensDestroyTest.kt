package arcanum.parser.sets.ala

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Shards of Alara chunk 11: a cost reduction, counterspells, creature tokens, and things destroyed. */
class AlaChunk11CostsCountersTokensDestroyTest {
    private val artifactCreature: List<CardType> = listOf(CardType.Artifact, CardType.Creature)
    private val soldier = creatureToken("Soldier", listOf(Color.White), 1, 1)
    private val yourUpkeep: Trigger = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private val spellSlot = slot("spell", spellFilter)

    private fun counter(objects: Objects): Step = doing(Effect.Counter(objects))

    private fun loyalty(amount: Int, vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        Ability.Activated(cost(CostPart.Loyalty(n(amount))), Instructions(targets = targets, steps = steps.toList()), anyTime)

    private fun charm(vararg options: Pair<Step, TargetSlot?>) =
        Ability.Spell(Instructions(modes = modes(*options.map { (step, target) -> mode(step, targets = listOfNotNull(target)) }.toTypedArray())))

    // ---- Costs

    // CR 118.7a, 601.2f
    @Test
    fun ethersmithApprentice() = card(
        name = "Ethersmith Apprentice", cost = "{1}{U}", type = "Artifact Creature — Vedalken Artificer", pt = "1/2",
        text = "Artifact spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(what = and(artifact, spellFilter, you), change = CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // ---- Counterspells

    // CR 115.1, 608.2c: the draw is no part of the countering
    @Test
    fun interposingRadiance() = card(
        name = "Interposing Radiance", cost = "{W}{U}", type = "Instant",
        text = """
            Counter target spell that targets you or a permanent you control.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(counter(target("spell")), draw(1), targets = listOf(slot("spell", and(spellFilter,
            ObjectFilter.Targets(objects = Objects.Each(and(permanentFilter, you)), players = Players.You))))),
    )

    // CR 701.6a, 608.2h
    @Test
    fun rebukeTheUnlearned() = card(
        name = "Rebuke the Unlearned", cost = "{W}{U}{U}{B}", type = "Instant",
        text = "Counter target spell. Its controller loses 3 life and you gain 3 life.",
    ) parsesTo abilities(
        spell(counter(target("spell")), loseLife(3, Players.ControllerOf(target("spell"))), gainLife(3), targets = listOf(spellSlot)),
    )

    // ---- Tokens

    // CR 606.4, 611.2c, 114.1: the emblem's static ability covers four kinds of permanents, all of them yours
    @Test
    fun elspethOfTheBrightLance() = card(
        name = "Elspeth of the Bright Lance", cost = "{2}{W}{W}", type = "Legendary Planeswalker — Elspeth", loyalty = "4",
        text = """
            [+1]: Create a 1/1 white Soldier creature token.
            [+1]: Target creature gets +3/+3 and gains flying until end of turn.
            [−8]: You get an emblem with "Artifacts, creatures, enchantments, and lands you control have indestructible."
        """,
    ) parsesTo abilities(
        loyalty(1, create(soldier)),
        loyalty(1, pump(target("creature"), 3, 3, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
        loyalty(-8, doing(Effect.CreateEmblem(
            listOf(static(has(Keyword.Indestructible), affects = Objects.Each(and(or(artifact, creature, enchantment, land), you)))), Players.You))),
    )

    // CR 503.1a, 508.1d: every Goblin creature, whoever controls it
    @Test
    fun warrenOnslaught() = card(
        name = "Warren Onslaught", cost = "{2}{R}", type = "Enchantment",
        text = """
            At the beginning of your upkeep, create a 1/1 red Goblin creature token with haste.
            Goblin creatures attack each combat if able.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, create(creatureToken("Goblin", listOf(Color.Red), 1, 1, listOf(Keyword.Haste)))),
        static(Mechanic.MustAttack(), affects = Objects.Each(and(sub("Goblin"), creature))),
    )

    // CR 615.1a, 701.21a
    @Test
    fun knightMarshalOfValeron() = card(
        name = "Knight-Marshal of Valeron", cost = "{4}{W}", type = "Creature — Human Knight", pt = "2/2",
        text = """
            When this creature enters, create two 1/1 white Soldier creature tokens.
            {W}, Sacrifice a Soldier: Prevent all combat damage that would be dealt this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(soldier, n(2))),
        activated(cost(mana("{W}"), sacrificeA(sub("Soldier"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))),
                null, Duration.EndOfTurn))),
    )

    // CR 608.2h, 111.3: X is the power of the creature as it was sacrificed
    @Test
    fun gelatinousTerrarium() = card(
        name = "Gelatinous Terrarium", cost = "{1}{G}", type = "Enchantment",
        text = "{1}{G}, Sacrifice a non-Ooze creature: Create an X/X green Ooze creature token, where X is the sacrificed creature's power. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), sacrificeA(and(not(sub("Ooze")), creature), preBind = "sacrificed")),
            create(TokenSpec.Defined(
                FaceDefinition("Ooze Token", colorIndicator = listOf(Color.Green), types = listOf(CardType.Creature), subtypes = listOf(Subtype("Ooze")),
                    power = PrintedNumber.X, toughness = PrintedNumber.X),
                power = power(Objects.Bound("sacrificed")), toughness = power(Objects.Bound("sacrificed")))),
            rules = asSorcery),
    )

    // CR 701.21a: one of its controller's choice as the ability resolves
    @Test
    fun marionetteArtificer() = card(
        name = "Marionette Artificer", cost = "{1}{B}", type = "Artifact Creature — Human Wizard", pt = "1/2",
        text = """
            {U}, {T}: Create a 0/1 blue Homunculus artifact creature token.
            At the beginning of your upkeep, sacrifice a Homunculus.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{U}"), tap), create(creatureToken("Homunculus", listOf(Color.Blue), 0, 1, types = artifactCreature))),
        triggered(yourUpkeep,
            Step.Choose(Choice.Objects(and(sub("Homunculus"), you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
    )

    // CR 603.2c, 510.2
    @Test
    fun splinteringSphinx() = card(
        name = "Splintering Sphinx", cost = "{4}{U}{U}", type = "Artifact Creature — Sphinx", pt = "4/4",
        text = """
            Flying
            Whenever an artifact creature you control deals combat damage to a player, you may create a 1/1 blue Thopter artifact creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(and(artifact, creature, you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.May(listOf(create(creatureToken("Thopter", listOf(Color.Blue), 1, 1, listOf(Keyword.Flying), types = artifactCreature))), player = Players.You)),
    )

    // CR 700.4
    @Test
    fun burgeoningSkink() = card(
        name = "Burgeoning Skink", cost = "{B}{R}{G}", type = "Creature — Lizard", pt = "3/3",
        text = "When this creature dies, create three 1/1 green Saproling creature tokens.",
    ) parsesTo abilities(triggered(diesSelf, create(saproling, n(3))))

    // ---- Destroyed

    // CR 700.2, 115.1
    @Test
    fun brightgroveCharm() = card(
        name = "Brightgrove Charm", cost = "{G}{W}{U}", type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Put target creature on the bottom of its owner's library.
            • Counter target instant spell.
        """,
    ) parsesTo abilities(
        charm(
            destroy(target("artifact")) to slot("artifact", artifact),
            move(target("creature"), Zone.Library, position = -1) to slot("creature", creature),
            counter(target("spell")) to slot("spell", and(instant, spellFilter)),
        ),
    )

    // CR 602.1, 701.8a
    @Test
    fun unravelersCapsule() = card(
        name = "Unraveler's Capsule", cost = "{W}", type = "Artifact",
        text = "{2}{W}, {T}, Sacrifice this artifact: Destroy target artifact or enchantment.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{W}"), tap, sacrificeSelf), destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 700.2, 701.9b
    @Test
    fun glassworkCharm() = card(
        name = "Glasswork Charm", cost = "{W}{U}{B}", type = "Instant",
        text = """
            Choose one —
            • Destroy target enchantment.
            • Draw two cards.
            • Target player discards two cards.
        """,
    ) parsesTo abilities(
        charm(
            destroy(target("enchantment")) to slot("enchantment", enchantment),
            draw(2) to null,
            discard(2, Players.Target("player")) to targetPlayer,
        ),
    )

    // CR 602.1, 105.2
    @Test
    fun headsmansCapsule() = card(
        name = "Headsman's Capsule", cost = "{B}", type = "Artifact",
        text = "{1}{B}, {T}, Sacrifice this artifact: Destroy target nonblack creature.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap, sacrificeSelf), destroy(target("creature")),
            targets = listOf(slot("creature", and(not(ObjectFilter.OfColor(ColorRef.Literal(Color.Black))), creature)))),
    )

    // CR 602.5, 503.1: an artifact creature or a land of another type too is an artifact or a land
    @Test
    fun doomsandGlass() = card(
        name = "Doomsand Glass", cost = "{3}{W}{W}", type = "Artifact",
        text = "{T}, Sacrifice this artifact: Destroy all permanents except for artifacts and lands. Activate only during your upkeep.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf), destroy(Objects.Each(and(permanentFilter, not(or(artifact, land))))),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.And(listOf(Condition.YourTurn, Condition.StepIs(TurnStep.Upkeep))))),
    )

    // CR 601.2c: exactly three
    @Test
    fun savageUltimatum() = card(
        name = "Savage Ultimatum", cost = "{B}{B}{R}{R}{R}{G}{G}", type = "Sorcery",
        text = "Destroy three target permanents.",
    ) parsesTo abilities(spell(destroy(target("permanents")), targets = listOf(slot("permanents", permanentFilter, min = 3, max = 3))))
}
