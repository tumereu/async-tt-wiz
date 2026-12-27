package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWayAsItWas
import kotlin.test.Test

/** M20 chunk 11: discard and draw triggers, groups granted keywords, "during your turn" keywords, life gain and looking at the top of the library. */
class M20Chunk11DiscardDrawGainLookTest {
    private val swamp = sub("Swamp")
    private val elemental = sub("Elemental")
    private val angel = sub("Angel")
    private fun dies(filter: ObjectFilter) = on(EventPattern.ZoneChange(filter, from = Zone.Battlefield, to = Zone.Graveyard))
    private val spirit = creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))

    // CR 503.1a (upkeep step), 701.9a (discard)
    @Test
    fun upkeepDiscard() = card(
        name = "Rotting Lizard Lord", cost = "{2}{B}", type = "Creature — Zombie Dinosaur", pt = "7/6",
        text = "At the beginning of your upkeep, discard a card.",
    ) parsesTo abilities(triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), discard(1)))

    // CR 700.2 (modes), 603.1, 121.1, 119.3 (lose life), 120.3 (damage), 119.1 (gain life)
    @Test
    fun landTriggerModesDrawOrDamage() = card(
        name = "Marsh Presence", cost = "{3}{B}", type = "Creature — Nightmare", pt = "3/3",
        text = """
            Whenever a Swamp you control enters, choose one —
            • You draw a card and you lose 1 life.
            • This creature deals 2 damage to any target and you gain 2 life.
        """,
    ) parsesTo abilities(
        modalTriggered(enters(and(swamp, you)),
            mode(draw(1), loseLife(1)),
            mode(damage(2, toAny), gainLife(2), targets = listOf(anyTarget))),
    )

    // CR 603.4 (intervening if), 201.2 (same name), 121.1
    @Test
    fun enterDrawIfAnotherSameName() = card(
        name = "Pixie Twin", cost = "{U}", type = "Creature — Faerie Rogue", pt = "1/1",
        text = """
            Flying
            When this creature enters, if you control another creature named Pixie Twin, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, draw(1), interveningIf = Condition.Exists(and(another, creature, ObjectFilter.Named("Pixie Twin"), you), 1)),
    )

    // CR 603.1 (one ability, two events), 121.1, 701.9a
    @Test
    fun entersOrCombatDamageLoot() = card(
        name = "Grave Reader Lich", cost = "{1}{U}{B}", type = "Creature — Zombie Wizard", pt = "1/3",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Whenever this creature enters or deals combat damage to a player, draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch, Keyword.Lifelink,
        Ability.Triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true))),
            Instructions(steps = listOf(draw(1), discard(1)))),
    )

    // CR 613.1f, 702.19 (trample): a group of other creatures
    @Test
    fun otherCreaturesHaveTrample() = card(
        name = "Towering Tusker", cost = "{3}{G}{G}{G}", type = "Creature — Elephant", pt = "8/8",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            Other creatures you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 613.1f, 702.15 (lifelink), 611.3 (a static ability that works on your turn)
    @Test
    fun duringYourTurnLifelink() = card(
        name = "Crimson Leech", cost = "{1}{B}", type = "Creature — Vampire Rogue", pt = "2/2",
        text = "During your turn, this creature has lifelink.(Damage dealt by this creature also causes you to gain that much life.)",
    ) parsesTo abilities(static(has(Keyword.Lifelink), condition = Condition.YourTurn))

    // CR 613.1f, 702.9 (flying)
    @Test
    fun duringYourTurnFlying() = card(
        name = "Skyfarer Imp", cost = "{3}{R}", type = "Creature — Goblin", pt = "3/2",
        text = "During your turn, this creature has flying.",
    ) parsesTo abilities(static(has(Keyword.Flying), condition = Condition.YourTurn))

    // CR 613.1f, 702.20 (vigilance)
    @Test
    fun otherCreaturesHaveVigilance() = card(
        name = "Watchful Seraph", cost = "{4}{W}{W}", type = "Creature — Angel", pt = "5/5",
        text = """
            Flying
            Vigilance (Attacking doesn't cause this creature to tap.)
            Other creatures you control have vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Vigilance,
        static(has(Keyword.Vigilance), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 613.1f, 205.3m (creature types): the group is the other Elementals
    @Test
    fun otherElementalsHaveTrample() = card(
        name = "Bramble Smasher", cost = "{3}{G}", type = "Creature — Elemental Rhino", pt = "4/3",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            Other Elementals you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(another, elemental, you))),
    )

    // CR 606.4 (loyalty costs), 119.1, 122.1 (counters), 701.13 (exile), 613.1f, 702.4 (double strike), 514.2 (until end of turn)
    @Test
    fun planeswalkerLifeCountersExileAndGrant() = card(
        name = "Ajani, Guiding Voice", cost = "{4}{W}{W}", type = "Legendary Planeswalker — Ajani", loyalty = "5",
        text = """
            [+2]: You gain 2 life. Put two +1/+1 counters on up to one target creature.
            [−3]: Exile target creature. Its controller gains 2 life.
            [−10]: Creatures you control gain flying and double strike until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(2, gainLife(2), counters(target("creature"), 2), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, move(target("creature"), Zone.Exile),
            gainLife(2, Players.ControllerOf(target("creature"))), targets = listOf(slot("creature", creature))),
        loyalty(-10, gains(Objects.Each(creatureYouControl), Keyword.Flying, Keyword.DoubleStrike)),
    )

    // CR 603.1, 119.1, 111.1, 700.1 (dies)
    @Test
    fun angelsGainLifeAndMakeSpirits() = card(
        name = "Cleric of Pinions", cost = "{W}{W}", type = "Creature — Human Cleric", pt = "1/4",
        text = """
            Whenever an Angel you control enters, you gain 4 life.
            Whenever an Angel you control dies, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(enters(and(angel, you)), gainLife(4)),
        triggered(dies(and(angel, you)), create(spirit)),
    )

    // CR 603.1, 119.1, 121.1
    @Test
    fun creatureDiesGainLifeAndDraw() = card(
        name = "Mulchbed Reclamation", cost = "{3}{B}{G}", type = "Enchantment",
        text = "Whenever a creature you control dies, you gain 1 life and draw a card.",
    ) parsesTo abilities(triggered(dies(creatureYouControl), gainLife(1), draw(1)))

    private fun lookFour(vararg tail: Step) = arrayOf(
        Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        *tail)

    // CR 701.20 (reveal), 401.4 (library order), 602.2
    @Test
    fun lookFourTakeCreatureForMana() = card(
        name = "Hollow Pathfinder", cost = "{3}{G}", type = "Creature — Elf Scout", pt = "2/4",
        text = "{5}{G}, {T}: Look at the top four cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        activated(cost(mana("{5}{G}"), tap), *lookFour(
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))))),
    )

    // CR 701.20, 401.4, 608.2d (put two of them into your hand)
    @Test
    fun lookSevenTakeTwo() = card(
        name = "Gleaned from Visions", cost = "{2}{U}{U}", type = "Sorcery",
        text = "Look at the top seven cards of your library. Put two of them into your hand and the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(steps = listOf(
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ))),
    )

    // CR 603.1, 701.20, 608.2c ("If you don't put the card onto the battlefield"), 305.2 (put a land onto the battlefield)
    @Test
    fun lookTopLandOrHand() = card(
        name = "Brook Warden", cost = "{1}{G}{U}", type = "Creature — Elemental", pt = "1/1",
        text = "Whenever this creature or another Elemental you control enters, look at the top card of your library. If it's a land card, you may put it onto the battlefield tapped. If you don't put the card onto the battlefield, put it into your hand.",
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, elemental, you))),
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), land),
                Step.Pay(steps = listOf(move(Objects.Bound("seen"), Zone.Battlefield, tapped = true).thisWayAsItWas("put onto the battlefield this way")), payer = Players.You, bind = "put")),
            ifThen(Condition.Not(Condition.NonEmpty("put onto the battlefield this way")), move(Objects.Bound("seen"), Zone.Hand))),
    )
}
