package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 12: can't block, cost changes, counters, tokens and damage. Invented names, the real oracle text. */
class Mh1Chunk12CantBlockCostChangeCounterTokensDamageTest {

    private val goblins = Value.Count(Objects.Each(and(sub("Goblin"), you)))
    private fun goblinTokens(n: Int) = create(creatureToken("Goblin", listOf(Color.Red), 1, 1), n(n))
    private val morbid = Condition.HappenedThisTurn(
        EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events)
    private fun playerOrPlaneswalker(name: String) = TargetSlot(name, TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
        min = Value.Fixed(1), max = Value.Fixed(1))
    private fun dies(filter: ObjectFilter): Trigger = on(EventPattern.ZoneChange(filter, from = Zone.Battlefield, to = Zone.Graveyard))
    private fun addManaStep(symbols: String): Step = Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(symbols)!!)), Players.You))
    private val landsInGraveyard = count(inYourGraveyard(land))

    // CR 509.1b (can't block), 602.2 (sacrifice as a cost)
    @Test
    fun carrionEater() = card(name = "Carrion Eater", cost = "{B}", type = "Creature — Zombie", pt = "1/1",
        text = """
            This creature can't block.
            Sacrifice a creature: Put a +1/+1 counter on this creature.
        """) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        activated(cost(sacrificeA(creature)), counters(Objects.Self)),
    )

    // CR 601.2f (a cost reduction that applies when the condition holds), 700.4
    @Test
    fun smolderingElemental() = card(name = "Smoldering Elemental", cost = "{4}{R}{R}", type = "Creature — Elemental", pt = "4/3",
        text = """
            This spell costs {2} less to cast if there is a land card in your graveyard.
            When this creature enters, you may have it deal 2 damage to target creature.
        """) parsesTo abilities(
        Ability.Static(listOf(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
            affects = Affected.Objects(Objects.Self), condition = Condition.Exists(inYourGraveyard(land), atLeast = 1)),
        triggered(entersSelf, Step.May(listOf(damage(2, toObjects(target("creature")))), Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f (a reduction for each matching card)
    @Test
    fun scaleGuardian() = card(name = "Scale Guardian", cost = "{5}{R}{R}", type = "Creature — Dragon", pt = "4/4",
        text = """
            This spell costs {1} less to cast for each land card in your graveyard.
            Flying, haste
        """) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, landsInGraveyard))),
        Keyword.Flying,
        Keyword.Haste,
    )

    // CR 700.2 (modal), 701.6a (counter), 701.10 (gain control)
    @Test
    fun wizardsCharm() = card(name = "Wizard's Charm", cost = "{U}{U}{U}", type = "Instant",
        text = """
            Choose one —
            • Counter target spell.
            • Target player draws two cards.
            • Gain control of target nonland permanent with mana value 1 or less.
        """) parsesTo abilities(
        modal(
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
            mode(Step.Do(Effect.Draw(Players.Target("player"), n(2))), targets = listOf(targetPlayer)),
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(Objects.Target("permanent")), Duration.Indefinitely)),
                targets = listOf(slot("permanent", and(not(land), permanentFilter, manaValue(Comparison.AtMost, 1))))),
        ),
    )

    // CR 701.6a, 114.1
    @Test
    fun omit() = card(name = "Omit", cost = "{2}{U}", type = "Instant",
        text = """
            Counter target creature spell.
            Draw a card.
        """) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )

    // CR 701.6a, 119.1 (fateful hour: your life total is 5 or less)
    @Test
    fun spellEntrap() = card(name = "Spell Entrap", cost = "{1}{U}{U}", type = "Instant",
        text = """
            Counter target spell.
            Fateful hour — If you have 5 or less life, draw a card.
        """) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
        spell(Step.If(Condition.Compare(Value.LifeOf(Players.You), Comparison.AtMost, n(5)), then = listOf(draw(1)))).copy(abilityWord = "Fateful hour"),
    )

    // CR 701.9 (discard as a cost), 111.1
    @Test
    fun bearInfluence() = card(name = "Bear Influence", cost = "{G}{G}{G}", type = "Enchantment",
        text = "Discard a land card: Create a 2/2 green Bear creature token.") parsesTo abilities(
        activated(cost(CostPart.Discard(CostObjects.Choose(land, count = n(1)))), create(creatureToken("Bear", listOf(Color.Green), 2, 2))),
    )

    // CR 111.1, 702.73a (changeling)
    @Test
    fun birthingFont() = card(name = "Birthing Font", cost = "{3}", type = "Artifact",
        text = "{4}, {T}: Create a 2/2 colorless Shapeshifter creature token with changeling. (It is every creature type.)") parsesTo abilities(
        activated(cost(mana("{4}"), tap), create(creatureToken("Shapeshifter", emptyList(), 2, 2, abilities = listOf(Keyword.Changeling)))),
    )

    // CR 702.63a (vanishing), 111.1, 613.4c
    @Test
    fun deepWoodHermit() = card(name = "Deep Wood Hermit", cost = "{3}{G}{G}", type = "Creature — Elf Druid", pt = "1/1",
        text = """
            Vanishing 3 (This creature enters with three time counters on it. At the beginning of your upkeep, remove a time counter from it. When the last is removed, sacrifice it.)
            When this creature enters, create four 1/1 green Squirrel creature tokens.
            Squirrels you control get +1/+1.
        """) parsesTo abilities(
        Keyword.Vanishing(3),
        triggered(entersSelf, create(creatureToken("Squirrel", listOf(Color.Green), 1, 1), n(4))),
        static(pt(1, 1), affects = Objects.Each(and(sub("Squirrel"), you))),
    )

    // CR 602.5b (sorcery-speed activation), 406.1 (exile from the graveyard as a cost)
    @Test
    fun grandmotherBear() = card(name = "Grandmother Bear", cost = "{1}{G}", type = "Creature — Bear", pt = "2/2",
        text = "{3}{G}{G}, Exile this card from your graveyard: Create two 2/2 green Bear creature tokens. Activate only as a sorcery.") parsesTo abilities(
        activated(cost(mana("{3}{G}{G}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)),
            create(creatureToken("Bear", listOf(Color.Green), 2, 2), n(2)), rules = asSorcery),
    )

    // CR 608.2c ("if you do" depends on the optional discard), 701.9
    @Test
    fun rankSergeant() = card(name = "Rank Sergeant", cost = "{3}{B}", type = "Creature — Zombie Soldier", pt = "3/1",
        text = """
            When this creature enters, you may discard a card. If you do, create a 2/2 black Zombie creature token.
            {1}{B}, {T}, Exile a creature card from your graveyard: Each opponent loses 2 life.
        """) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)))), payer = Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(create(creatureToken("Zombie", listOf(Color.Black), 2, 2))))),
        activated(cost(mana("{1}{B}"), tap, CostPart.Exile(CostObjects.Choose(creature, count = n(1)), Zone.Graveyard)),
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(2)))),
    )

    // CR 111.1, 603.6a
    @Test
    fun goblinPackLeader() = card(name = "Goblin Pack Leader", cost = "{3}{B}", type = "Creature — Goblin", pt = "1/1",
        text = """
            When this creature enters, create two 1/1 red Goblin creature tokens.
            Sacrifice a Goblin: Target player loses 1 life and you gain 1 life.
        """) parsesTo abilities(
        triggered(entersSelf, goblinTokens(2)),
        activated(cost(sacrificeA(sub("Goblin"))), Step.Do(Effect.LoseLife(Players.Target("player"), n(1))), gainLife(1),
            targets = listOf(targetPlayer)),
    )

    // CR 111.1, 702.17a (reach)
    @Test
    fun webSpinner() = card(name = "Web Spinner", cost = "{2}{G}", type = "Creature — Spider", pt = "1/2",
        text = """
            Reach
            When this creature enters, create a 1/2 green Spider creature token with reach.
        """) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf, create(creatureToken("Spider", listOf(Color.Green), 1, 2, listOf(Keyword.Reach)))),
    )

    // CR 111.1, 605.1a (mana ability with a tap cost), 117.1d, 701.20a, 608.2c
    @Test
    fun urzaLordHighEngineer() = card(name = "Urza, Lord High Engineer", cost = "{2}{U}{U}", type = "Legendary Creature — Human Artificer", pt = "1/4",
        text = """
            When Urza enters, create a 0/0 colorless Construct artifact creature token with "This token gets +1/+1 for each artifact you control."
            Tap an untapped artifact you control: Add {U}.
            {5}: Shuffle your library, then exile the top card. Until end of turn, you may play that card without paying its mana cost.
        """) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Construct", emptyList(), 0, 0,
            abilities = listOf(static(Mechanic.ModifyPowerToughness(count(and(artifact, you)), count(and(artifact, you))))),
            types = listOf(CardType.Artifact, CardType.Creature)))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(artifact, count = n(1)))), addManaStep("{U}")),
        activated(cost(mana("{5}")),
            Step.Do(Effect.Shuffle(Players.You)),
            Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), to = Destination(Zone.Exile), postBind = "exiled")),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, withoutPaying = true, holder = PlayerFilter.You)),
        ),
    )

    // CR 120.3, 603.6a (the number counts when it resolves)
    @Test
    fun goblinSniper() = card(name = "Goblin Sniper", cost = "{B}{R}", type = "Creature — Goblin", pt = "1/1",
        text = """
            Flash
            When this creature enters, you may have it deal damage to target creature or planeswalker equal to the number of Goblins you control.
        """) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, Step.May(listOf(damage(goblins, toObjects(target("permanent")))), Players.You),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 700.4, 603.10a (dies triggers look back), 120.3
    @Test
    fun orcishFirestarter() = card(name = "Orcish Firestarter", cost = "{1}{R}", type = "Creature — Orc Warrior", pt = "3/2",
        text = """
            Echo {R} (At the beginning of your upkeep, if this came under your control since the beginning of your last upkeep, sacrifice it unless you pay its echo cost.)
            When this creature dies, it deals 2 damage to target player or planeswalker.
        """) parsesTo abilities(
        Keyword.Echo(manaCost("{R}")),
        triggered(diesSelf, damage(2, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker("player or planeswalker"))),
    )

    // CR 700.4, 603.10a (dies triggers of itself or another Goblin), 602.2 (sacrifice as a cost)
    @Test
    fun pashalikHill() = card(name = "Pashalik Hill", cost = "{2}{R}", type = "Legendary Creature — Goblin Warrior", pt = "2/2",
        text = """
            Whenever Pashalik Hill or another Goblin you control dies, Pashalik Hill deals 1 damage to any target.
            {3}{R}, Sacrifice a Goblin: Create two 1/1 red Goblin creature tokens.
        """) parsesTo abilities(
        triggered(dies(or(isSelf, and(another, sub("Goblin"), you))), damage(1, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{3}{R}"), sacrificeA(sub("Goblin"))), goblinTokens(2)),
    )

    // CR 120.3, 509.1b (cowards can't block this turn)
    @Test
    fun pyrophobiaLookalike() = card(name = "Flame of Fear", cost = "{1}{R}", type = "Sorcery",
        text = "Flame of Fear deals 3 damage to target creature. Cowards can't block this turn.") parsesTo abilities(
        spell(damage(3, toObjects(target("creature"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(Objects.Each(sub("Coward"))), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.4, 603.10a, 120.3 (the number of lands counts when it resolves)
    @Test
    fun ruinRioter() = card(name = "Ruin Rioter", cost = "{R}{G}", type = "Creature — Human Berserker", pt = "2/2",
        text = "When this creature dies, you may have it deal damage to any target equal to the number of land cards in your graveyard.") parsesTo abilities(
        triggered(diesSelf, Step.May(listOf(damage(landsInGraveyard, toAny)), Players.You), targets = listOf(anyTarget)),
    )

    // CR 120.3, 603.2 (attack trigger), 121.1
    @Test
    fun roaringDjinn() = card(name = "Roaring Djinn", cost = "{3}{U}{R}", type = "Creature — Djinn", pt = "3/4",
        text = """
            Flying
            Whenever this creature attacks, it deals damage to any target equal to the number of cards you've drawn this turn.
        """) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, damage(Value.EventsThisTurn(EventPattern.Draw(PlayerFilter.You), Measure.Events), toAny), targets = listOf(anyTarget)),
    )

    // CR 602.5b (activate only if), 700.4, 120.3
    @Test
    fun vengefulImp() = card(name = "Vengeful Imp", cost = "{1}{R}", type = "Creature — Devil", pt = "1/1",
        text = """
            Haste
            Morbid — {T}: This creature deals 1 damage to any target. Activate only if a creature died this turn.
        """) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = morbid), abilityWord = "Morbid"),
    )
}
