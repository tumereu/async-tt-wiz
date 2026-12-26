package arcanum.parser.sets.ogw

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** OGW chunk 07: support on permanents and spells, lands and other mana sources, an additional cost, and effects until end of turn. */
class OgwChunk07SupportManaCostsEffectsTest {
    private val withP1p1 = ObjectFilter.HasCounter(p1p1, 1)
    private val yourCreaturesWithP1p1 = and(creature, you, withP1p1)

    /** The targets of support [upTo] (CR 701.41a): "other" ones on a permanent, any on a spell. */
    private fun supported(upTo: Int, onPermanent: Boolean): TargetSlot =
        TargetSlot("supported", TargetKind.Objects(if (onPermanent) and(another, creature) else creature), min = n(0), max = n(upTo))
    private fun support(upTo: Int): Step = doing(Effect.Action(KeywordAction.Support(n(upTo), "supported")))

    /** "Add one mana of any color", limited to spells matching [onlyFor] when given (CR 106.6). */
    private fun addAnyColor(onlyFor: ObjectFilter? = null): Step =
        doing(Effect.AddMana(ManaProduction(anyOneColor(1), restriction = onlyFor), Players.You))

    // ---- Support (CR 701.41a)

    // CR 701.41a (up to six other target creatures), 603.10a (the dying creature as it last was)
    @Test
    fun supportSixAndLifeForCounteredCreatures() = card(
        name = "Thornmane Vanguard",
        cost = "{5}{G}{G}",
        type = "Creature — Elf Knight",
        pt = "6/6",
        text = """
            When this creature enters, support 6. (Put a +1/+1 counter on each of up to six other target creatures.)
            Whenever a creature you control with a +1/+1 counter on it dies, you gain 2 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, support(6), targets = listOf(supported(6, onPermanent = true))),
        triggered(dies(yourCreaturesWithP1p1), gainLife(2)),
    )

    // CR 701.41a: an activated ability of a permanent: "other" target creatures
    @Test
    fun supportAsAnActivatedAbility() = card(
        name = "Thornhold Auxiliary",
        cost = "{1}{G}{W}",
        type = "Creature — Elf Soldier Ally",
        pt = "2/3",
        text = "{4}{G}{W}: Support 2. (Put a +1/+1 counter on each of up to two other target creatures.)",
    ) parsesTo abilities(
        activated(manaCost("{4}{G}{W}"), support(2), targets = listOf(supported(2, onPermanent = true))),
    )

    // CR 701.41a: on a spell, any target creatures
    @Test
    fun supportAloneOnAnInstant() = card(
        name = "Shown the Way",
        cost = "{1}{G}",
        type = "Instant",
        text = "Support 2. (Put a +1/+1 counter on each of up to two target creatures.)",
    ) parsesTo abilities(
        spell(support(2), targets = listOf(supported(2, onPermanent = false))),
    )

    // CR 701.41a, 608.2c (support first), 608.2f (all the damage at once), 115.1a ("up to one")
    @Test
    fun supportThenCounteredCreaturesDealDamage() = card(
        name = "Verdict of the Grove",
        cost = "{4}{G}",
        type = "Sorcery",
        text = """
            Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
            Choose up to one target creature an opponent controls. Each creature you control with a +1/+1 counter on it deals damage equal to its power to that creature.
        """,
    ) parsesTo abilities(
        spell(
            support(2),
            Step.ForEach(Each.Objects(Objects.Each(yourCreaturesWithP1p1)), bind = "source", together = true, steps = listOf(
                damage(power(Objects.Bound("source")), toObjects(target("creature")), source = Objects.Bound("source")),
            )),
            targets = listOf(supported(2, onPermanent = false), slot("creature", creatureOpponentControls, min = 0)),
        ),
    )

    // CR 701.41a, 613.1b (control), 115.3 (another instance of "target")
    @Test
    fun supportThenGainControl() = card(
        name = "Pressed to the Cause",
        cost = "{4}{R}",
        type = "Sorcery",
        text = """
            Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
            Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            support(2),
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(supported(2, onPermanent = false), slot("creature", creature)),
        ),
    )

    // CR 701.41a, 121.1
    @Test
    fun supportThenDraw() = card(
        name = "Arm in Arm Together",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(support(2), draw(1), targets = listOf(supported(2, onPermanent = false))),
    )

    // CR 701.41a, 701.26b
    @Test
    fun supportThenUntapCounteredCreatures() = card(
        name = "Shared Resolve of Tides",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
            Untap each creature you control with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        spell(support(2), untapIt(Objects.Each(yourCreaturesWithP1p1)), targets = listOf(supported(2, onPermanent = false))),
    )

    // ---- Mana (CR 106, 605)

    // CR 106.6 (spent only on a spell with devoid), 119.4 (life as a cost)
    @Test
    fun manaOnlyForSpellsWithDevoid() = card(
        name = "Tainted Crossways",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}. ({C} represents colorless mana.)
            {T}, Pay 1 life: Add one mana of any color. Spend this mana only to cast a spell with devoid.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap, CostPart.PayLife(n(1))), addAnyColor(onlyFor = and(spellFilter, kw(Keyword.Devoid)))),
    )

    // CR 118.3, 701.26a (audit unsure: false alarm): the cost part itself is "tap untapped objects you control" (CostPart.TapObjects), so its
    // filter says only what they are; who controls them and that they are untapped is played in the scenarios
    @Test
    fun manaForTappingACreatureToo() = card(
        name = "Holdfast Hamlet",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}. ({C} represents colorless mana.)
            {T}, Tap an untapped creature you control: Add one mana of any color.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))), addAnyColor()),
    )

    // CR 602.1b (an activation instruction), 107.4c ({C} in a cost)
    @Test
    fun drawOnlyWithNoCardsInHand() = card(
        name = "Drowned Gate Ruins",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}. ({C} represents colorless mana.)
            {2}{C}, {T}: Draw a card. Activate only if you have no cards in hand.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}{C}"), tap), draw(1), rules = anyTime.copy(condition =
            Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1)))),
    )

    // CR 605.1a, 605.3: a mana ability with a mana cost of its own
    @Test
    fun manaOfAnyColorForOneMore() = card(
        name = "Unmapped Strand",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{1}"), tap), addAnyColor()),
    )

    // CR 702.20, 605.1a
    @Test
    fun vigilantManaCreature() = card(
        name = "Angle Warden",
        cost = "{4}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Vigilance
            {T}: Add {C}. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        addOne("{C}"),
    )

    // CR 605.1b, 106.12 (tapped for mana), 106.1b (the six types), 601.2i (cast)
    @Test
    fun landsAddOneMoreOfATypeTheyProduced() = card(
        name = "Wilds Reawakened",
        cost = "{5}{G}{G}",
        type = "Enchantment",
        text = """
            Whenever you tap a land for mana, add one mana of any type that land produced. (The types of mana are white, blue, black, red, green, and colorless.)
            Whenever you cast a creature spell, draw a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(and(land, you), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.SameAsProduced(n(1))), Players.You))),
        triggered(youCast(creature), draw(1)),
    )

    // ---- An additional cost (CR 118.8)

    // CR 118.8, 601.2b
    @Test
    fun returnALandAsAnAdditionalCost() = card(
        name = "Swallowed by Embers",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, return a land you control to its owner's hand.
            Swallowed by Embers deals 5 damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(1)))))),
        spell(damage(5, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // ---- Effects until end of turn (CR 611.2, 514.2)

    // CR 613.4c, 702.19
    @Test
    fun pumpAndTrample() = card(
        name = "Brutish Vigor",
        cost = "{1}{R}",
        type = "Instant",
        text = "Target creature gets +3/+1 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
    )

    // CR 205.1b (still a land), 613.1d, 613.4b, 509.1c
    @Test
    fun landBecomesACreatureThatMustBeBlocked() = card(
        name = "Rouse the Bedrock",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target land you control becomes a 4/4 Elemental creature with haste until end of turn. It's still a land. It must be blocked this turn if able.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("land"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(4), n(4)),
                has(Keyword.Haste)),
            untilEndOfTurn(target("land"), Mechanic.MustBeBlocked),
            targets = listOf(slot("land", and(land, you))),
        ),
    )

    // CR 702.10, 121.1
    @Test
    fun hasteAndADraw() = card(
        name = "Hurry Along",
        cost = "{R}",
        type = "Instant",
        text = """
            Target creature gains haste until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Haste), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 205.1a (the new creature type replaces its creature types), 105.3 (the new color its colors), 613.1f, 613.4b
    @Test
    fun becomesAGreenElephantWithoutAbilities() = card(
        name = "Curse of Tusks",
        cost = "{U}",
        type = "Instant",
        text = "Until end of turn, target creature loses all abilities and becomes a green Elephant with base power and toughness 3/3.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"),
                Mechanic.LoseAbilities(),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elephant"))), replaceSubtypes = true),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Green))),
                Mechanic.SetPowerToughness(n(3), n(3))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 613.4c, 702.9
    @Test
    fun pumpAndFlying() = card(
        name = "Soaring Vault",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains flying until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c, 702.19: its own activated pump
    @Test
    fun pumpsItselfAndTramples() = card(
        name = "Unyielding Stalker",
        cost = "{1}{R}{G}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = "{1}{R}{G}: This creature gets +1/+1 and gains trample until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}{R}{G}"), pump(Objects.Self, 1, 1, has(Keyword.Trample))),
    )

    // CR 115.1c, 122.1: only a creature with a +1/+1 counter on it
    @Test
    fun counteredCreatureGainsFlyingAndVigilance() = card(
        name = "Mesa Skimmer",
        cost = "{4}{W}",
        type = "Creature — Elemental",
        pt = "2/4",
        text = """
            Flying, vigilance
            {1}{W}: Target creature with a +1/+1 counter on it gains flying and vigilance until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        activated(manaCost("{1}{W}"), gains(target("creature"), Keyword.Flying, Keyword.Vigilance),
            targets = listOf(slot("creature", and(creature, withP1p1)))),
    )
}
