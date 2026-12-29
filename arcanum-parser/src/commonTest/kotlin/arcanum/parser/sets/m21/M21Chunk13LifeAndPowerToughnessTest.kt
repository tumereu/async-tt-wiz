package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards with gaining and losing life and power/toughness changes (chunk 13). The invented names carry the oracle text of the real cards. */
class M21Chunk13LifeAndPowerToughnessTest {
    private val opponentLoses1 = loseLife(1, Players.Each(PlayerFilter.Opponent))
    private val creatureDied = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1,
        measure = Measure.Events)
    private val drewTwo = Condition.HappenedThisTurn(EventPattern.Draw(PlayerFilter.You), atLeast = 2, measure = Measure.Events)
    private val deathtouchYouControl = and(creature, you, kw(Keyword.Deathtouch.kind))

    // CR 119.1, 603.1; 702.9 (creatures with flying you control, counted as it resolves)
    @Test
    fun skyMarshal() = card(name = "Sky Marshal", cost = "{3}{W}{W}", type = "Creature — Bird Warrior", pt = "4/3", text = """
        Flying
        When this creature enters, you gain 2 life for each creature you control with flying.
    """) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(Step.Do(Effect.GainLife(Players.You, Value.Times(count(and(creature, you, kw(Keyword.Flying.kind))), 2)))),
    )

    // CR 614.1a/608.2 (an "instead" replaces the 4 life as the spell resolves), 700.4 (died this turn)
    @Test
    fun hardyRecovery() = card(name = "Hardy Recovery", cost = "{G}", type = "Instant",
        text = "You gain 4 life. If a creature died this turn, you gain 8 life instead.") parsesTo abilities(
        spell(ifThen(creatureDied, gainLife(8), otherwise = listOf(gainLife(4)))),
    )

    // CR 119.1, 121.1
    @Test
    fun brightRestoration() = card(name = "Bright Restoration", cost = "{1}{W}", type = "Instant", text = """
        You gain 3 life.
        Draw a card.
    """) parsesTo abilities(spell(gainLife(3), draw(1)))

    // CR 602.1, 701.21a (the cost sacrifices a creature of its controller)
    @Test
    fun bonePot() = card(name = "Bone Pot", cost = "{B}", type = "Artifact",
        text = "{1}{B}, {T}, Sacrifice a creature: You gain 1 life and draw a card.") parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap, sacrificeA(creature)), gainLife(1), draw(1)),
    )

    // CR 602.5b (activate only if), 700.4
    @Test
    fun tombZombie() = card(name = "Tomb Zombie", cost = "{2}{B}", type = "Creature — Zombie", pt = "2/3",
        text = "{1}{B}, {T}: Each opponent loses 2 life. Activate only if a creature died this turn.") parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap), loseLife(2, Players.Each(PlayerFilter.Opponent)), rules = anyTime.copy(condition = creatureDied)),
    )

    // CR 603.2, 508.1m (attacks), 120.3 (damage to a planeswalker), 701.8
    @Test
    fun venomThorn() = card(name = "Venom Thorn", cost = "{2}{B}", type = "Creature — Snake", pt = "1/4", text = """
        Deathtouch
        Whenever a creature you control with deathtouch attacks, each opponent loses 1 life and you gain 1 life.
        Whenever a creature you control with deathtouch deals damage to a planeswalker, destroy that planeswalker.
    """) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(on(EventPattern.Attack(deathtouchYouControl)), opponentLoses1, gainLife(1)),
        triggered(on(EventPattern.Damage(deathtouchYouControl, RecipientFilter(objects = ObjectFilter.Type(CardType.Planeswalker)))),
            destroy(Objects.EventObject(EventRole.Object))),
    )

    // CR 603.4 (intervening if), 119.3, 702.15
    @Test
    fun duskPatrician() = card(name = "Dusk Patrician", cost = "{1}{W}{B}", type = "Creature — Vampire Noble", pt = "1/4", text = """
        Flying
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        At the beginning of your end step, if you gained 3 or more life this turn, each opponent loses 3 life.
    """) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), loseLife(3, Players.Each(PlayerFilter.Opponent)),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 3, measure = Measure.Amount)),
    )

    // CR 505.1a (first main phase), 119.3, 119.1
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun shrineOfDuskFangs() = card(name = "Shrine of Dusk Fangs", cost = "{1}{B}", type = "Legendary Enchantment — Shrine",
        text = "At the beginning of your first main phase, each opponent loses X life and you gain X life, where X is the number of Shrines you control.") parsesTo abilities(
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            Step.Bind(Objects.Each(and(sub("Shrine"), you)), "counted"),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Count(Objects.Bound("counted")))),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Bound("counted"))))),
    )

    // CR 700.4, 119.3
    @Test
    fun graveSpirit() = card(name = "Grave Spirit", cost = "{1}{B}", type = "Creature — Spirit", pt = "2/1",
        text = "When this creature dies, each opponent loses 1 life and you gain 1 life.") parsesTo abilities(
        triggered(diesSelf, opponentLoses1, gainLife(1)),
    )

    // CR 119.3, 603.2 (that much = the life gained), 702.15 (lifelink), 611.2a
    @Test
    fun thornOfTheNight() = card(name = "Thorn of the Night", cost = "{2}{B}", type = "Legendary Creature — Vampire Cleric", pt = "1/3", text = """
        Whenever you gain life, target opponent loses that much life.
        {3}{B}{B}: Creatures you control gain lifelink until end of turn.
    """) parsesTo abilities(
        Ability.Triggered(Trigger.On(EventPattern.GainLife(PlayerFilter.You)), Instructions(
            targets = listOf(targetOpponent.copy(name = "opponent")),
            steps = listOf(Step.Do(Effect.LoseLife(Players.Target("opponent"), Value.EventAmount))))),
        activated(cost(mana("{3}{B}{B}")), gains(Objects.Each(and(creature, you)), Keyword.Lifelink)),
    )

    // CR 613.4c, 702.16 (protection), 603.2c (one or more: triggers once for each player dealt damage), 120.3
    @Test
    fun cobblePrince() = card(name = "Cobble Prince", cost = "{2}{G}", type = "Creature — Cat", pt = "2/3", text = """
        Other Cats you control get +1/+1 and have protection from Dogs.
        Whenever one or more Cats you control deal combat damage to a player, destroy up to one target artifact or enchantment that player controls.
    """) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Protection(sub("Dog"))), affects = Objects.Each(and(another, sub("Cat"), you))),
        triggered(Trigger.On(listOf(EventPattern.Damage(and(sub("Cat"), you), RecipientFilter(players = PlayerFilter.Any), combat = true)), oneOrMore = true, batchPerPlayer = true),
            destroy(target("permanent")),
            targets = listOf(slot("permanent", and(or(artifact, enchantment), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))), min = 0))),
    )

    // CR 613.4c
    @Test
    fun gildedAnthem() = card(name = "Gilded Anthem", cost = "{1}{W}{W}", type = "Enchantment", text = "Creatures you control get +1/+1.") parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(creature, you))),
    )

    // CR 613.4c, 702.21 (vigilance), 121.1 (cards drawn this turn), 611.3a
    @Test
    fun learnedTreant() = card(name = "Learned Treant", cost = "{3}{G}{G}", type = "Creature — Treefolk Druid", pt = "4/4", text = """
        Reach (This creature can block creatures with flying.)
        As long as you've drawn two or more cards this turn, this creature gets +0/+2 and has vigilance. (Attacking doesn't cause it to tap.)
    """) parsesTo abilities(
        Keyword.Reach,
        static(pt(0, 2), has(Keyword.Vigilance), condition = drewTwo),
    )

    // CR 613.4c, 611.3a (affects every other creature, whoever controls it)
    @Test
    fun gloomTyrant() = card(name = "Gloom Tyrant", cost = "{2}{B}{B}", type = "Legendary Creature — Human Warlock", pt = "3/2",
        text = "Other creatures get -1/-1.") parsesTo abilities(
        static(pt(-1, -1), affects = Objects.Each(and(another, creature))),
    )

    // CR 613.4c, 205.3, 603.4, 118.12 (pay as it resolves)
    @Test
    fun deathsApprentice() = card(name = "Death's Apprentice", cost = "{2}{B}", type = "Creature — Human Warlock", pt = "2/3", text = """
        Zombies you control get +1/+0.
        At the beginning of your end step, if a creature died this turn, you may pay {1}{B}. If you do, create a 2/2 black Zombie creature token.
    """) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(sub("Zombie"), you))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.Pay(cost(mana("{1}{B}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
            interveningIf = creatureDied),
    )

    // CR 613.4c, 611.3a (a condition that is checked continually), 205.3 (planeswalker type)
    @Test
    fun stalwartWurm() = card(name = "Stalwart Wurm", cost = "{3}{G}", type = "Creature — Wurm", pt = "4/4", text = """
        Vigilance (Attacking doesn't cause this creature to tap.)
        This creature gets +2/+2 as long as you control a Garruk planeswalker.
    """) parsesTo abilities(
        Keyword.Vigilance,
        static(pt(2, 2), condition = Condition.Exists(and(sub("Garruk"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1)),
    )

    // CR 613.4c, 602.2 (an ability that works only from the hand), 701.9
    @Test
    fun tideLeviathan() = card(name = "Tide Leviathan", cost = "{5}{U}{U}", type = "Creature — Whale", pt = "7/7", text = """
        Creatures your opponents control get -1/-0.
        {1}{U}, Discard this card: Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
    """) parsesTo abilities(
        static(pt(-1, 0), affects = Objects.Each(creatureOpponentControls)),
        activated(cost(mana("{1}{U}"), CostPart.Discard(CostObjects.Self)),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Destination(Zone.Graveyard)))),
    )

    // CR 613.4c, 506.2 (attacking creatures)
    @Test
    fun banneredWall() = card(name = "Bannered Wall", cost = "{2}{W}", type = "Creature — Wall", pt = "0/3", text = """
        Defender (This creature can't attack.)
        Attacking creatures you control get +1/+0.
    """) parsesTo abilities(
        Keyword.Defender,
        static(pt(1, 0), affects = Objects.Each(and(attacking, creature, you))),
    )
}
