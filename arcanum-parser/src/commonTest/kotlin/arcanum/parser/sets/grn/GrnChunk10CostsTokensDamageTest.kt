package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 10: an additional sacrifice cost read by the spell, defender lifted after an instant or sorcery, uncounterable
 * spells, a "can't cast noncreature spells" creature anyone can strip, a free cast from hand, split cards, a cost reduction,
 * Soldier, Elf Knight and Bird tokens, modal damage, attack-trigger damage to the defending player's creatures, and a
 * first-surveil-each-turn trigger. */
class GrnChunk10CostsTokensDamageTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val lifelinkSoldier = creatureToken("Soldier", listOf(Color.White), 1, 1, listOf(Keyword.Lifelink))

    // CR 601.2b, 601.2h (the sacrifice is an additional cost), 608.2h (its toughness as it last existed)
    @Test
    fun severedStrands() = card(
        name = "Cleaved Tethers",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            You gain life equal to the sacrificed creature's toughness. Destroy target creature an opponent controls.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(Step.Do(Effect.GainLife(Players.You, toughness(Objects.Bound("sacrificed")))), destroy(target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 702.3b (defender), 508.1c (it can attack while you've cast an instant or sorcery spell this turn)
    @Test
    fun pistonFistCyclops() = card(
        name = "Rivet-Fist Cyclops",
        cost = "{1}{U/R}{U/R}",
        type = "Creature — Cyclops",
        pt = "4/3",
        text = """
            Defender
            As long as you've cast an instant or sorcery spell this turn, this creature can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        static(Mechanic.CanAttackDespiteDefender,
            condition = Condition.HappenedThisTurn(EventPattern.Cast(instantOrSorcery, PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 101.2 (can't beats can), 701.6a (counter)
    @Test
    fun inescapableBlaze() = card(
        name = "Unquenchable Pyre",
        cost = "{4}{R}{R}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Unquenchable Pyre deals 6 damage to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(damage(6, toAny), targets = listOf(anyTarget)),
    )

    // CR 101.2, 121.1 (draw trigger), 603.2 (any player's instant or sorcery cast); the short name is the part before the comma
    @Test
    fun nivMizzetParun() = card(
        name = "Vizzet, Storm Savant",
        cost = "{U}{U}{U}{R}{R}{R}",
        type = "Legendary Creature — Dragon Wizard",
        pt = "5/5",
        text = """
            This spell can't be countered.
            Flying
            Whenever you draw a card, Vizzet deals 1 damage to any target.
            Whenever a player casts an instant or sorcery spell, you draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Flying,
        triggered(on(EventPattern.Draw(PlayerFilter.You)), damage(1, toAny), targets = listOf(anyTarget)),
        triggered(on(EventPattern.Cast(instantOrSorcery, PlayerFilter.Any)), draw(1)),
    )

    // CR 101.2 (you can't cast noncreature spells), 602.2 (any player may activate), 613.1f (loses all abilities, layer 6),
    // 614.1a, 702.11 (hexproof); the discard replacement works from the hand
    @Test
    fun nullhideFerox() = card(
        name = "Nullscale Brute",
        cost = "{2}{G}{G}",
        type = "Creature — Beast",
        pt = "6/6",
        text = """
            Hexproof
            You can't cast noncreature spells.
            {2}: This creature loses all abilities until end of turn. Any player may activate this ability.
            If a spell or ability an opponent controls causes you to discard this card, put it onto the battlefield instead of putting it into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        playerStatic(Mechanic.CantCast(and(not(creature), spellFilter))),
        activated(cost(mana("{2}")), untilEndOfTurn(Objects.Self, Mechanic.LoseAbilities()),
            rules = ActivationRules(activatedBy = PlayerFilter.Any, timing = Timing.Any)),
        Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.Discard(ObjectFilter.Is(Objects.Self), PlayerFilter.You, causedBy = ObjectFilter.ControlledBy(PlayerFilter.Opponent), to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Battlefield))))),
            affects = Affected.Objects(Objects.Self), functionsIn = listOf(Zone.Hand)),
    )

    // CR 601.2a, 118.9 (cast without paying its mana cost, while the ability resolves, CR 608.2g)
    @Test
    fun omnispellAdept() = card(
        name = "Allspell Savant",
        cost = "{4}{U}",
        type = "Creature — Human Wizard",
        pt = "3/4",
        text = "{2}{U}, {T}: You may cast an instant or sorcery spell from your hand without paying its mana cost.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{U}"), tap),
            doing(Effect.Cast(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true,
                caster = Players.You, resultingSpell = instantOrSorcery, upTo = 1))),
    )

    // CR 709.3 (each half on its own), 707.10c (new targets for the copy), 107.3a (X)
    @Test
    fun expansionExplosion() = cardFaces(
        layout = Layout.Split,
        card(
            name = "Widening", cost = "{U/R}{U/R}", type = "Instant",
            text = "Copy target instant or sorcery spell with mana value 4 or less. You may choose new targets for the copy.",
        ) to abilities(
            spell(doing(Effect.CopySpell(Objects.Target("spell"), controller = Players.You, newTargets = true)),
                targets = listOf(slot("spell", and(instantOrSorcery, spellFilter, manaValue(Comparison.AtMost, 4))))),
        ),
        card(
            name = "Bursting", cost = "{X}{U}{U}{R}{R}", type = "Instant",
            text = "Bursting deals X damage to any target. Target player draws X cards.",
        ) to abilities(
            spell(damage(Value.Announced("X"), toAny), Step.Do(Effect.Draw(Players.Target("player"), Value.Announced("X"))),
                targets = listOf(anyTarget, targetPlayer), announced = listOf("X")),
        ),
    )

    // CR 601.2f (cost reduction)
    @Test
    fun goblinElectromancer() = card(
        name = "Goblin Sparkwright",
        cost = "{U}{R}",
        type = "Creature — Goblin Wizard",
        pt = "2/2",
        text = "Instant and sorcery spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(instantOrSorcery, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 700.4 (dies), 111.1, 702.20 (vigilance)
    @Test
    fun conclaveCavalier() = card(
        name = "Concord Cavalier",
        cost = "{G}{G}{W}{W}",
        type = "Creature — Centaur Knight",
        pt = "4/4",
        text = """
            Vigilance
            When this creature dies, create two 2/2 green and white Elf Knight creature tokens with vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(diesSelf, create(creatureToken("Elf Knight", listOf(Color.Green, Color.White), 2, 2, listOf(Keyword.Vigilance)), n(2))),
    )

    // CR 701.26a ("becomes tapped" for any reason), 111.1, 702.15 (lifelink)
    @Test
    fun emmaraSoulOfTheAccord() = card(
        name = "Ennara, Voice of the Pact",
        cost = "{G}{W}",
        type = "Legendary Creature — Elf Cleric",
        pt = "2/2",
        text = "Whenever Ennara becomes tapped, create a 1/1 white Soldier creature token with lifelink.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))), create(lifelinkSoldier)),
    )

    // CR 508.1, 603.2 (it and at least two other creatures are declared as attackers)
    @Test
    fun haazdaMarshal() = card(
        name = "Haazda Watchcaptain",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = "Whenever this creature and at least two other creatures attack, create a 1/1 white Soldier creature token with lifelink.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(Objects.Self), withOthers = 2)), create(lifelinkSoldier)),
    )

    // CR 700.4, 111.1
    @Test
    fun huntedWitness() = card(
        name = "Hounded Bystander",
        cost = "{W}",
        type = "Creature — Human",
        pt = "1/1",
        text = "When this creature dies, create a 1/1 white Soldier creature token with lifelink.",
    ) parsesTo abilities(
        triggered(diesSelf, create(lifelinkSoldier)),
    )

    // CR 601.2i (a spell is cast), 111.1
    @Test
    fun murmuringMystic() = card(
        name = "Murmuring Seer",
        cost = "{3}{U}",
        type = "Creature — Human Wizard",
        pt = "1/5",
        text = "Whenever you cast an instant or sorcery spell, create a 1/1 blue Bird Illusion creature token with flying.",
    ) parsesTo abilities(
        triggered(youCast(instantOrSorcery), create(creatureToken("Bird Illusion", listOf(Color.Blue), 1, 1, listOf(Keyword.Flying)))),
    )

    // CR 111.1, 702.15
    @Test
    fun swornCompanions() = card(
        name = "Oathbound Comrades",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Create two 1/1 white Soldier creature tokens with lifelink.",
    ) parsesTo abilities(
        spell(create(lifelinkSoldier, n(2))),
    )

    // CR 603.10 (looks back from the graveyard), 608.2c ("you may exile it. If you do")
    @Test
    fun creepingChill() = card(
        name = "Creeping Rime",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            Creeping Rime deals 3 damage to each opponent and you gain 3 life.
            When Creeping Rime is put into your graveyard from your library, you may exile it. If you do, Creeping Rime deals 3 damage to each opponent and you gain 3 life.
        """,
    ) parsesTo abilities(
        spell(damage(3, eachOpponent), gainLife(3)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Library, to = Zone.Graveyard)),
            Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.These(Objects.EventObject(EventRole.After)), from = Zone.Graveyard))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), damage(3, eachOpponent), gainLife(3))),
    )

    // CR 700.2 (choose one or both), 120.3, 702.15
    @Test
    fun deafeningClarion() = card(
        name = "Thundering Clarion",
        cost = "{1}{R}{W}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Thundering Clarion deals 3 damage to each creature.
            • Creatures you control gain lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(3, toObjects(Objects.Each(creature)))),
            mode(gains(Objects.Each(creatureYouControl), Keyword.Lifelink)),
            min = 1, max = 2))),
    )

    // CR 702.3 (defender), 601.2i, 120.3
    @Test
    fun electrostaticField() = card(
        name = "Static Bulwark",
        cost = "{1}{R}",
        type = "Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            Whenever you cast an instant or sorcery spell, this creature deals 1 damage to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(youCast(instantOrSorcery), damage(1, eachOpponent)),
    )

    // CR 700.2, 602.2 (sacrifice as a cost), 105.2c (colorless), 608.2h (the sacrificed creature deals the damage as it last existed)
    @Test
    fun goblinCratermaker() = card(
        name = "Goblin Pitdigger",
        cost = "{1}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = """
            {1}, Sacrifice this creature: Choose one —
            • This creature deals 2 damage to target creature.
            • Destroy target colorless nonland permanent.
        """,
    ) parsesTo abilities(
        Ability.Activated(
            Cost(listOf(mana("{1}"), sacrificeSelf)),
            Instructions(modes = modes(
                mode(damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
                mode(destroy(target("permanent")), targets = listOf(slot("permanent", and(ObjectFilter.Colorless, nonland, permanentFilter)))),
            )),
            anyTime,
        ),
    )

    // CR 508.1, 506.2 (defending player), 120.3
    @Test
    fun hellkiteWhelp() = card(
        name = "Hellkite Fledgling",
        cost = "{4}{R}",
        type = "Creature — Dragon",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature attacks, it deals 1 damage to target creature defending player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, defendingOf(Objects.Self))))),
    )

    // CR 602.2, 120.3, 701.26a; "another target creature" excludes this one (CR 115.1)
    @Test
    fun legionGuildmage() = card(
        name = "Legion Wardmage",
        cost = "{R}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            {5}{R}, {T}: This creature deals 3 damage to each opponent.
            {2}{W}, {T}: Tap another target creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{5}{R}"), tap), damage(3, eachOpponent)),
        activated(cost(mana("{2}{W}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 709.3, 500.8 (an additional combat phase followed by an additional main phase), 702.7, 702.20
    @Test
    fun responseResurgence() = cardFaces(
        Layout.Split,
        card(name = "Rebuttal", cost = "{R/W}{R/W}", type = "Instant", text = "Rebuttal deals 5 damage to target attacking or blocking creature.") to abilities(
            spell(damage(5, toObjects(target("creature"))),
                targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature))))),
        card(name = "Rally Anew", cost = "{3}{R}{W}", type = "Sorcery",
            text = "Creatures you control gain first strike and vigilance until end of turn. After this main phase, there is an additional combat phase followed by an additional main phase.") to abilities(
            spell(gains(Objects.Each(creatureYouControl), Keyword.FirstStrike, Keyword.Vigilance), // CR 500.8: only after a main phase under way
                Step.If(Condition.Or(listOf(Condition.StepIs(TurnStep.PrecombatMain), Condition.StepIs(TurnStep.PostcombatMain))), then = listOf(doing(Effect.ExtraCombat(followedByMain = true)))))),
    )

    // CR 508.1, 506.2 (each creature the defending player controls), 120.3, 702.20
    @Test
    fun swathcutterGiant() = card(
        name = "Swathreaper Giant",
        cost = "{4}{R}{W}",
        type = "Creature — Giant Soldier",
        pt = "5/5",
        text = """
            Vigilance
            Whenever this creature attacks, it deals 1 damage to each creature defending player controls.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, damage(1, toObjects(Objects.Each(and(creature, defendingOf(Objects.Self)))))),
    )

    // CR 701.25a (surveil), 603.2 (the first time each turn)
    @Test
    fun whisperingSnitch() = card(
        name = "Murmuring Informant",
        cost = "{1}{B}",
        type = "Creature — Vampire Rogue",
        pt = "1/3",
        text = "Whenever you surveil for the first time each turn, this creature deals 1 damage to each opponent and you gain 1 life.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You)), nthThisTurn = 1),
            damage(1, eachOpponent), gainLife(1)),
    )
}
