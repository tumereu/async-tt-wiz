package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 09: limits on attacking, countering, targeting and blocking, changed costs and targets, counterspells and tokens. */
class OriChunk09RestrictionsCountersTokensTest {
    private val thopter: TokenSpec =
        creatureToken("Thopter", emptyList(), 1, 1, listOf(Keyword.Flying), types = listOf(CardType.Artifact, CardType.Creature))
    private val yourUpkeep: Trigger = stepBegins(TurnStep.Upkeep, PlayerFilter.You)

    // CR 508.1c
    @Test
    fun tidehulkSerpent() = card(
        name = "Tidehulk Serpent",
        cost = "{4}{U}{U}",
        type = "Creature — Serpent",
        pt = "6/6",
        text = "This creature can't attack unless there are seven or more cards in your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(ObjectFilter.And(yourGraveyard), atLeast = 7))),
    )

    // CR 508.1c, 506.5
    @Test
    fun frailAutomaton() = card(
        name = "Frail Automaton",
        cost = "{1}",
        type = "Artifact Creature — Construct",
        pt = "2/1",
        text = "This creature can't attack alone.",
    ) parsesTo abilities(
        static(Mechanic.CantAttackAlone),
    )

    // CR 101.2, 701.6a, 702.19
    @Test
    fun ravineStomper() = card(
        name = "Ravine Stomper",
        cost = "{3}{G}{G}{G}",
        type = "Creature — Beast",
        pt = "8/8",
        text = """
            This spell can't be countered.
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Trample,
    )

    // CR 702.11c, 615.1
    @Test
    fun wardkeepersOrrery() = card(
        name = "Wardkeeper's Orrery",
        cost = "{5}",
        type = "Artifact",
        text = """
            You have hexproof. (You can't be the target of spells or abilities your opponents control.)
            If a creature would deal damage to you, prevent 1 of that damage.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantBeTargeted(by = opponents, hexproof = true)),
        static(Mechanic.Prevention(EventPattern.Damage(creature, RecipientFilter(players = PlayerFilter.You)), each = n(1))),
    )

    // CR 509.1b, 113.6m (works in the graveyard), 118.3: a player pays only with the cards of their own graveyard, so the cost's filter
    // needs no owner (audit false alarm, played in the scenarios)
    @Test
    fun hollowOfGhouls() = card(
        name = "Hollow of Ghouls",
        cost = "{B}{B}",
        type = "Creature — Horror",
        pt = "3/1",
        text = """
            This creature can't block.
            {B}{B}, Exile two other creature cards from your graveyard: Return this card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        activated(cost(mana("{B}{B}"), CostPart.Exile(CostObjects.Choose(and(another, creature, cardFilter), n(2)), from = Zone.Graveyard)),
            move(Objects.Self, Zone.Battlefield, postBind = "returned")),
    )

    // CR 115.7b, 603.3d
    @Test
    fun lodestoneTrickster() = card(
        name = "Lodestone Trickster",
        cost = "{2}{U}",
        type = "Creature — Vedalken Wizard",
        pt = "1/4",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, you may change a target of target spell or ability to this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.May(listOf(Step.Do(Effect.ChangeTargets(target("spell"), chooser = Players.You, optional = false, to = Objects.Self))), Players.You),
            targets = listOf(slot("spell", or(spellFilter, ObjectFilter.Category(ObjectCategory.StackAbility))))),
    )

    // CR 601.2f, 603.2
    @Test
    fun votaryOfTheShrines() = card(
        name = "Votary of the Shrines",
        cost = "{1}{G}",
        type = "Creature — Centaur Shaman",
        pt = "2/2",
        text = """
            Enchantment spells you cast cost {1} less to cast.
            Whenever you cast an enchantment spell, you gain 1 life.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(what = and(enchantment, spellFilter, you), change = CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(youCast(enchantment), gainLife(1)),
    )

    // CR 601.2f: every player's noncreature spells
    @Test
    fun skysteedOfTolls() = card(
        name = "Skysteed of Tolls",
        cost = "{2}{W}",
        type = "Creature — Pegasus",
        pt = "2/1",
        text = """
            Flying
            Noncreature spells cost {1} more to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(what = and(not(creature), spellFilter), change = CostChange.More(ManaCost.parse("{1}")!!, times = n(1)))),
    )

    // CR 701.6a, 608.2c: one spell ability, in the order written
    @Test
    fun cindersToSilence() = card(
        name = "Cinders to Silence",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = """
            Counter target creature spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )

    // CR 700.2a, 602.1a, 118.12
    @Test
    fun acolyteOfSevenRings() = card(
        name = "Acolyte of Seven Rings",
        cost = "{3}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "3/4",
        text = """
            {1}, Exile an instant or sorcery card from your graveyard: Choose one —
            • Counter target noncreature spell unless its controller pays {2}.
            • This creature gets +1/+1 until end of turn.
            • Tap target creature.
            • Untap target creature.
        """,
    ) parsesTo abilities(
        Ability.Activated(
            cost(mana("{1}"), CostPart.Exile(CostObjects.Choose(and(or(instant, sorcery), cardFilter), n(1)), from = Zone.Graveyard)),
            Instructions(modes = modes(
                mode(
                    Step.Pay(cost = manaCost("{2}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                    ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
                    targets = listOf(slot("spell", and(noncreatureSpell, spellFilter)))),
                mode(pump(Objects.Self, 1, 1)),
                mode(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
                mode(untapIt(target("creature")), targets = listOf(slot("creature", creature))),
            )),
            anyTime,
        ),
    )

    // CR 603.2, 707.2, 608.2c ("it" is the token), 603.7b
    @Test
    fun emberglassMirroring() = card(
        name = "Emberglass Mirroring",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever a nontoken creature you control enters, you may pay {R}. If you do, create a token that's a copy of that creature. That token gains haste. Exile it at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(enters(and(not(token), creature, you)),
            Step.Pay(manaCost("{R}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                create(TokenSpec.CopyOf(Objects.EventObject(EventRole.After)), bind = "tokens"),
                doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("tokens")), Duration.Indefinitely)),
                delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile)))),
    )

    // CR 111.4, 601.2h, 201.5 (its own name)
    @Test
    fun daliaAndJorenVashk() = card(
        name = "Dalia and Joren Vashk",
        cost = "{2}{R}{R}",
        type = "Legendary Creature — Human Artificer",
        pt = "2/2",
        text = """
            When Dalia and Joren Vashk enters, create two 1/1 colorless Thopter artifact creature tokens with flying.
            {2}{R}, Sacrifice an artifact: Dalia and Joren Vashk deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(thopter, n(2))),
        activated(cost(mana("{2}{R}"), sacrificeA(artifact)), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 111.4, 503.1a, 119.3
    @Test
    fun celebrantOfTheRedRite() = card(
        name = "Celebrant of the Red Rite",
        cost = "{3}{B}{B}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            When this creature enters, create a 5/5 black Demon creature token with flying.
            At the beginning of your upkeep, you lose 2 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Demon", listOf(Color.Black), 5, 5, listOf(Keyword.Flying)))),
        triggered(yourUpkeep, loseLife(2)),
    )

    // CR 603.2, 111.4
    @Test
    fun sealOfTheVacantDais() = card(
        name = "Seal of the Vacant Dais",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = "Whenever you cast an enchantment spell, create a 4/4 white Angel creature token with flying.",
    ) parsesTo abilities(
        triggered(youCast(enchantment), create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying)))),
    )

    // CR 111.4, 702.10, 205.2b (both an artifact and a creature)
    @Test
    fun thopterwingMechanic() = card(
        name = "Thopterwing Mechanic",
        cost = "{2}{R}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = """
            When this creature enters, create a 1/1 colorless Thopter artifact creature token with flying.
            Artifact creatures you control have haste. (They can attack and {T} as soon as they come under your control.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(thopter)),
        static(has(Keyword.Haste), affects = Objects.Each(and(artifact, creature, you))),
    )

    // CR 603.4, 603.2c (one or more: once for each player dealt damage)
    @Test
    fun thopterEyeLattice() = card(
        name = "Thopter Eye Lattice",
        cost = "{2}{U}{U}",
        type = "Enchantment",
        text = """
            At the beginning of your upkeep, if you control an artifact, create a 1/1 colorless Thopter artifact creature token with flying.
            Whenever one or more artifact creatures you control deal combat damage to a player, draw a card.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, create(thopter), interveningIf = Condition.Exists(and(artifact, you), atLeast = 1)),
        triggered(
            Trigger.On(listOf(EventPattern.Damage(and(artifact, creature, you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                oneOrMore = true, batchPerPlayer = true),
            draw(1),
        ),
    )

    // CR 111.4, 118.3: only untapped permanents can be tapped to pay a cost, which the cost itself says (audit false alarm, played in the
    // scenarios); 509.1b
    @Test
    fun gearwingSmuggler() = card(
        name = "Gearwing Smuggler",
        cost = "{2}{U}{U}",
        type = "Creature — Human Rogue Artificer",
        pt = "2/2",
        text = """
            When this creature enters, create two 1/1 colorless Thopter artifact creature tokens with flying.
            Tap two untapped artifacts you control: Target creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(thopter, n(2))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(artifact, count = n(2)))), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", creature))),
    )

    // CR 207.2c, 603.2, 111.4
    @Test
    fun zerrinsUpheaval() = card(
        name = "Zerrin's Upheaval",
        cost = "{3}{G}{G}",
        type = "Enchantment",
        text = "Landfall — Whenever a land you control enters, create a 2/2 green Elemental creature token.",
    ) parsesTo abilities(
        triggered(landfall, create(creatureToken("Elemental", listOf(Color.Green), 2, 2)), abilityWord = "Landfall"),
    )
}
