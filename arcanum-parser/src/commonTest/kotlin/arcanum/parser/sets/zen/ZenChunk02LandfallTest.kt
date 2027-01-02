package arcanum.parser.sets.zen

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN landfall cards (an ability word, CR 207.2c), with invented names and the real cards' oracle text. */
class ZenChunk02LandfallTest {
    private val charge = CounterKind.Named("charge")
    private val quest = CounterKind.Named("quest")
    private val blocksThis = Mechanic.MustBlock(ObjectFilter.Is(Objects.Self))

    private fun onLandfall(vararg steps: Step, targets: List<TargetSlot> = emptyList()) = triggered(landfall, *steps, targets = targets, abilityWord = "Landfall")
    /** "you may …" alone (CR 603.5, 608.2d) */
    private fun youMay(vararg steps: Step): Step = Step.May(steps.toList(), player = Players.You)
    /** "Remove three quest counters from this enchantment and sacrifice it: …" (CR 602.1a), under the landfall ability that puts them on it */
    private fun expedition(vararg steps: Step, targets: List<TargetSlot> = emptyList()): List<Ability> = abilities(
        onLandfall(youMay(counters(Objects.Self, 1, quest))),
        activated(cost(CostPart.RemoveCounters(quest, n(3), CostObjects.Self), sacrificeSelf), *steps, targets = targets),
    )

    // CR 614.1c (enters with counters), 119.5 (the life total becomes the number of counters on this artifact)
    @Test
    fun urnOfLongAges() = card(
        name = "Urn of Long Ages", cost = "{6}", type = "Artifact",
        text = """
            This artifact enters with X charge counters on it, where X is your life total.
            Landfall — Whenever a land you control enters, you may have your life total become the number of charge counters on this artifact.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(charge, Value.LifeOf(Players.You))))),
        onLandfall(youMay(doing(Effect.SetLife(Players.You, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))))),
    )

    // CR 509.1c (a requirement to block this creature), 603.3d (the target is chosen before the "may", 603.5)
    @Test
    fun brambleholdBasilisk() = card(
        name = "Bramblehold Basilisk", cost = "{1}{G}{G}", type = "Creature — Basilisk", pt = "2/1",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Landfall — Whenever a land you control enters, you may have target creature block this creature this turn if able.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        onLandfall(youMay(untilEndOfTurn(target("creature"), blocksThis)), targets = listOf(slot("creature", creature))),
    )

    // CR 509.1c: the same words after an attack trigger: "it" is the attacking creature, not the Equipment
    @Test
    fun forayGrapnel() = card(
        name = "Foray Grapnel", cost = "{4}", type = "Artifact — Equipment",
        text = "Whenever equipped creature attacks, you may have target creature block it this turn if able.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped))), youMay(Step.Bind(Objects.EventObject(EventRole.Object), "attacker"),
            untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Is(Objects.Bound("attacker"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 611.2a, 702.19
    @Test
    fun brambleholdCrasher() = card(
        name = "Bramblehold Crasher", cost = "{4}{G}{G}", type = "Creature — Beast", pt = "4/4",
        text = "Landfall — Whenever a land you control enters, this creature gets +4/+4 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        onLandfall(pump(Objects.Self, 4, 4, has(Keyword.Trample))),
    )

    // CR 113.6m (the ability returning the card functions in the graveyard), 509.1b, 604.1 (haste while any one opponent is that low)
    @Test
    fun nightsoilRevenant() = card(
        name = "Nightsoil Revenant", cost = "{B}{B}", type = "Creature — Vampire Spirit", pt = "2/1",
        text = """
            This creature can't block.
            This creature has haste as long as an opponent has 10 or less life.
            Landfall — Whenever a land you control enters, you may return this card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        static(has(Keyword.Haste), condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Life(Comparison.AtMost, n(10)))), atLeast = 1)),
        onLandfall(youMay(move(Objects.Self, Zone.Battlefield, postBind = "returned"))).copy(functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 111.4, 702.9a
    @Test
    fun roostwardenAngel() = card(
        name = "Roostwarden Angel", cost = "{2}{W}{W}", type = "Creature — Angel", pt = "3/3",
        text = """
            Flying
            Landfall — Whenever a land you control enters, you may create a 1/1 white Bird creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        onLandfall(youMay(create(creatureToken("Bird", listOf(Color.White), 1, 1, listOf(Keyword.Flying))))),
    )

    // CR 611.2a, 702.9a
    @Test
    fun steamventGlider() = card(
        name = "Steamvent Glider", cost = "{3}{R}{R}", type = "Creature — Elemental Beast", pt = "4/4",
        text = "Landfall — Whenever a land you control enters, this creature gains flying until end of turn.",
    ) parsesTo abilities(
        onLandfall(gains(Objects.Self, Keyword.Flying)),
    )

    // CR 119.3, 603.5
    @Test
    fun browsingMeadowhart() = card(
        name = "Browsing Meadowhart", cost = "{2}{G}", type = "Creature — Antelope", pt = "2/2",
        text = "Landfall — Whenever a land you control enters, you may gain 2 life.",
    ) parsesTo abilities(
        onLandfall(youMay(gainLife(2))),
    )

    // CR 509.1b, 611.2a
    @Test
    fun fenmawCrocodile() = card(
        name = "Fenmaw Crocodile", cost = "{3}{B}", type = "Creature — Crocodile", pt = "3/1",
        text = """
            This creature can't block.
            Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        onLandfall(pump(Objects.Self, 2, 2)),
    )

    // CR 115.1, 701.17a
    @Test
    fun runestoneCrab() = card(
        name = "Runestone Crab", cost = "{U}", type = "Creature — Crab", pt = "0/2",
        text = "Landfall — Whenever a land you control enters, target player mills three cards. (They put the top three cards of their library into their graveyard.)",
    ) parsesTo abilities(
        onLandfall(mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 122.1, 602.1a
    @Test
    fun sunkenRuinForay() = card(
        name = "Sunken Ruin Foray", cost = "{1}{U}", type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: Draw two cards.
        """,
    ) parsesTo expedition(draw(2))

    // CR 701.23 ("up to two"), 110.5b
    @Test
    fun verdantHeartForay() = card(
        name = "Verdant Heart Foray", cost = "{1}{G}", type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo expedition(search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle)

    // CR 115.6 ("up to two" targets)
    @Test
    fun ghoststairForay() = card(
        name = "Ghoststair Foray", cost = "{B}", type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: Return up to two target creature cards from your graveyard to your hand.
        """,
    ) parsesTo expedition(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2)))

    // CR 119.3
    @Test
    fun dawnspringForay() = card(
        name = "Dawnspring Foray", cost = "{W}", type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: You gain 8 life.
        """,
    ) parsesTo expedition(gainLife(8))

    // CR 111.4, 603.7b (the next end step, whoever's turn it is)
    @Test
    fun emberShrineForay() = card(
        name = "Ember Shrine Foray", cost = "{1}{R}", type = "Enchantment",
        text = """
            Landfall — Whenever a land you control enters, you may put a quest counter on this enchantment.
            Remove three quest counters from this enchantment and sacrifice it: Create a 7/1 red Elemental creature token with trample and haste. Exile it at the beginning of the next end step.
        """,
    ) parsesTo expedition(
        create(creatureToken("Elemental", listOf(Color.Red), 7, 1, listOf(Keyword.Trample, Keyword.Haste)), bind = "tokens"),
        delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile)),
    )

    // CR 106.1b: no colours named, so any of the five
    @Test
    fun bloomscaleCobra() = card(
        name = "Bloomscale Cobra", cost = "{1}{G}", type = "Creature — Snake", pt = "2/1",
        text = "Landfall — Whenever a land you control enters, add one mana of any color.",
    ) parsesTo abilities(
        onLandfall(doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 118.12: an optional action (not mandatory), and "if you do" asks whether it was done; CR 201.5c: the short name is the card itself
    @Test
    fun vorKessithTheFallen() = card(
        name = "Vor Kessith, the Fallen", cost = "{3}{B}{B}", type = "Legendary Creature — Demon", pt = "3/3",
        text = "Landfall — Whenever a land you control enters, you may have target player lose 3 life. If you do, put three +1/+1 counters on Vor Kessith.",
    ) parsesTo abilities(
        onLandfall(Step.Pay(steps = listOf(loseLife(3, Players.Target("player"))), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), counters(Objects.Self, 3)),
            targets = listOf(targetPlayer)),
    )

    // CR 611.2a, 702.7
    @Test
    fun copperplateGeopede() = card(
        name = "Copperplate Geopede", cost = "{1}{R}", type = "Creature — Insect", pt = "1/1",
        text = """
            First strike
            Landfall — Whenever a land you control enters, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        onLandfall(pump(Objects.Self, 2, 2)),
    )

    // CR 611.2b, 613.1b: for as long as you control this creature
    @Test
    fun undercurrentPurloiner() = card(
        name = "Undercurrent Purloiner", cost = "{3}{U}{U}{U}", type = "Creature — Elemental", pt = "3/2",
        text = """
            Flying
            Landfall — Whenever a land you control enters, you may gain control of target creature for as long as you control this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        onLandfall(youMay(doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")),
            Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 613.1f, 702.3b
    @Test
    fun shallowsSerpent() = card(
        name = "Shallows Serpent", cost = "{5}{U}", type = "Creature — Serpent", pt = "5/5",
        text = """
            Defender
            Landfall — Whenever a land you control enters, this creature loses defender until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        onLandfall(untilEndOfTurn(Objects.Self, Mechanic.LoseAbilities(Keyword.Defender.kind))),
    )

    // CR 611.2a, 702.13
    @Test
    fun duskhideMarauder() = card(
        name = "Duskhide Marauder", cost = "{1}{B}", type = "Creature — Surrakar", pt = "2/1",
        text = "Landfall — Whenever a land you control enters, this creature gains intimidate until end of turn. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
    ) parsesTo abilities(
        onLandfall(gains(Objects.Self, Keyword.Intimidate)),
    )
}
