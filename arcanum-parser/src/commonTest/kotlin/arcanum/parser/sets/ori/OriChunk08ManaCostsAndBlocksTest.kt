package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 08: mana abilities (CR 605.1a), additional costs (CR 601.2b, 601.2f), costs to attack and block (CR 508.1h, 509.1d) and evasion (CR 509.1b). */
class OriChunk08ManaCostsAndBlocksTest {
    private val flying: ObjectFilter = kw(Keyword.Flying)
    private val addColorless: Ability = addOne("{C}")
    private fun additional(part: CostPart): Ability = static(Mechanic.AdditionalCost(cost = cost(part)))

    /** "{T}: Add {C}." and "{T}: Add {A} or {B}. This land deals 1 damage to you." */
    private fun painland(name: String, a: Color, b: Color, kinds: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add $kinds. This land deals 1 damage to you.
        """,
    ) parsesTo abilities(
        addColorless,
        activated(cost(tap),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(a), ColorRef.Literal(b)))), Players.You)),
            damage(1, Recipients(players = Players.You))),
    )

    // CR 605.1a, 120.3: five painlands, one pattern
    @Test
    fun shatteredAnvilyard() = painland("Shattered Anvilyard", Color.Red, Color.White, "{R} or {W}")

    @Test
    fun grottosOfSalt() = painland("Grottos of Salt", Color.White, Color.Black, "{W} or {B}")

    @Test
    fun rotwoodBarrens() = painland("Rotwood Barrens", Color.Black, Color.Green, "{B} or {G}")

    @Test
    fun emberwyrmReef() = painland("Emberwyrm Reef", Color.Blue, Color.Red, "{U} or {R}")

    @Test
    fun mistfernShore() = painland("Mistfern Shore", Color.Green, Color.Blue, "{G} or {U}")

    // CR 602.1a, 111.4
    @Test
    fun thopterwrightYard() = card(
        name = "Thopterwright Yard",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {5}, {T}, Sacrifice this land: Create two 1/1 colorless Thopter artifact creature tokens with flying.
        """,
    ) parsesTo abilities(
        addColorless,
        activated(cost(mana("{5}"), tap, sacrificeSelf),
            create(creatureToken("Thopter", emptyList(), 1, 1, listOf(Keyword.Flying), types = listOf(CardType.Artifact, CardType.Creature)), n(2))),
    )

    // CR 106.6 (an Elf that is a creature spell), 508.1k (attacking), 702.2
    @Test
    fun briarrootSnarer() = card(
        name = "Briarroot Snarer",
        cost = "{B}",
        type = "Creature — Elf Druid",
        pt = "1/1",
        text = """
            {T}, Pay 1 life: Add {G}. Spend this mana only to cast an Elf creature spell.
            {T}: Target attacking Elf you control gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)
        """,
    ) parsesTo abilities(
        activated(cost(tap, CostPart.PayLife(n(1))),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!), restriction = and(spellFilter, sub("Elf"), creature)), Players.You))),
        activated(cost(tap), gains(target("Elf"), Keyword.Deathtouch), targets = listOf(slot("Elf", and(attacking, sub("Elf"), you)))),
    )

    // CR 509.1b, 611.2c
    @Test
    fun footpadsCulvert() = card(
        name = "Footpad's Culvert",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}, {T}: Target creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        addColorless,
        activated(cost(mana("{4}"), tap), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2b, 701.21a
    @Test
    fun scorchingEpilogue() = card(
        name = "Scorching Epilogue",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Scorching Epilogue deals 5 damage to target creature.
        """,
    ) parsesTo abilities(
        additional(sacrificeA(creature)),
        spell(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2b, 601.2f, 702.8a
    @Test
    fun usherOfTheRiptide() = card(
        name = "Usher of the Riptide",
        cost = "{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = """
            You may cast this spell as though it had flash if you pay {2} more to cast it. (You may cast it any time you could cast an instant.)
            When this creature enters, you may return target tapped creature an opponent controls to its owner's hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(mana("{2}")), optional = true, flash = true)),
        triggered(entersSelf, Step.May(listOf(move(target("creature"), Zone.Hand)), Players.You),
            targets = listOf(slot("creature", and(tapped, creature, opponents)))),
    )

    // CR 601.2b, 701.9a: a land card
    @Test
    fun lavaflowInsight() = card(
        name = "Lavaflow Insight",
        cost = "{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a land card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        additional(CostPart.Discard(CostObjects.Choose(land, count = n(1)))),
        spell(draw(2)),
    )

    // CR 601.2b, 118.3: a cost to exile cards from a graveyard is always from the payer's own (the scenario plays it)
    @Test
    fun stitchedGoliath() = card(
        name = "Stitched Goliath",
        cost = "{5}{U}",
        type = "Creature — Zombie Giant",
        pt = "6/9",
        text = """
            As an additional cost to cast this spell, exile two creature cards from your graveyard.
            Trample
        """,
    ) parsesTo abilities(
        additional(CostPart.Exile(CostObjects.Choose(creature, count = n(2)), from = Zone.Graveyard)),
        Keyword.Trample,
    )

    // CR 508.1h, 509.1d: a cost for each attacker while untapped, for each blocker while attacking
    @Test
    fun seraphOfLevies() = card(
        name = "Seraph of Levies",
        cost = "{1}{W}{W}{W}",
        type = "Creature — Angel",
        pt = "3/5",
        text = """
            Flying
            As long as this creature is untapped, creatures can't attack you or planeswalkers you control unless their controller pays {1} for each of those creatures.
            As long as this creature is attacking, creatures can't block unless their controller pays {1} for each of those creatures.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Static(listOf(Mechanic.AttackCost(manaCost("{1}"), Recipients(players = Players.You,
            objects = Objects.Each(and(ObjectFilter.Type(CardType.Planeswalker), you))))), Affected.Objects(Objects.Each(creature)),
            condition = Condition.ObjectMatches(Objects.Self, not(tapped))),
        Ability.Static(listOf(Mechanic.BlockCost(manaCost("{1}"))), Affected.Objects(Objects.Each(creature)),
            condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 509.1b
    @Test
    fun hedgerowSpirit() = card(
        name = "Hedgerow Spirit",
        cost = "{2}{G}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = "This creature can't be blocked except by creatures with flying or reach.",
    ) parsesTo abilities(static(Mechanic.CanBeBlockedOnlyBy(and(creature, or(flying, kw(Keyword.Reach))))))

    // CR 509.1b, 702.9b
    @Test
    fun patchskinDrake() = card(
        name = "Patchskin Drake",
        cost = "{2}{U}",
        type = "Creature — Zombie Drake",
        pt = "2/3",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(Keyword.Flying, static(Mechanic.CanBlockOnly(and(creature, flying))))
}
