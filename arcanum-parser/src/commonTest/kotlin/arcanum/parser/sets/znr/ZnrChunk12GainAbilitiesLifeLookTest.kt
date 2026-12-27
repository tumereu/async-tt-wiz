package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWayAsItWas
import kotlin.test.Test

/** ZNR chunk 12: test-only cards (gaining abilities, life, looking at cards, may-play, power/toughness changes). Invented names, the real cards' oracle text. */
class ZnrChunk12GainAbilitiesLifeLookTest {
    private val opponentHasEightInGraveyard = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
        and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 8)))), atLeast = 1)

    private fun landFace(name: String, color: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(entersTapped, activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))))

    private val anotherNontokenDies = Trigger.On(EventPattern.ZoneChange(and(another, not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard))

    private fun anotherYouControl(subtype: String) = Condition.Exists(and(another, sub(subtype), you), atLeast = 1)

    // CR 613.1f, 611.3a: the granted triggered ability exists only while another Wizard is controlled
    @Test
    fun trekDiviner() = card(name = "Trek Diviner", cost = "{3}{U}", type = "Creature — Merfolk Wizard", pt = "3/2", text = """
        Flying
        As long as you control another Wizard, this creature has "When this creature dies, draw a card."
    """) parsesTo abilities(
        Keyword.Flying,
        static(has(triggered(diesSelf, draw(1))), condition = anotherYouControl("Wizard")),
    )

    // CR 613.1f, 611.3a, 702.15a
    @Test
    fun trekHealer() = card(name = "Trek Healer", cost = "{1}{W}", type = "Creature — Kor Cleric", pt = "2/2", text = """
        Vigilance
        This creature has lifelink as long as you control another Cleric.
    """) parsesTo abilities(
        Keyword.Vigilance,
        static(has(Keyword.Lifelink), condition = anotherYouControl("Cleric")),
    )

    // CR 613.1f, 611.3a, 702.2a
    @Test
    fun trekSkulker() = card(name = "Trek Skulker", cost = "{1}{B}", type = "Creature — Vampire Rogue", pt = "2/2", text = """
        This creature has deathtouch as long as you control another Rogue. (Any amount of damage it deals to a creature is enough to destroy it.)
    """) parsesTo abilities(
        static(has(Keyword.Deathtouch), condition = anotherYouControl("Rogue")),
    )

    // CR 301.5 (equipped), 611.3a, 702.10a; 603.10a (dies: its power as it last existed)
    @Test
    fun sparkCharger() = card(name = "Spark Charger", cost = "{R}", type = "Creature — Goblin Warrior", pt = "1/1", text = """
        As long as this creature is equipped, it has haste.
        When this creature dies, it deals damage equal to its power to any target.
    """) parsesTo abilities(
        static(has(Keyword.Haste), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.Attached(attachments = equipment))),
        triggered(diesSelf, damage(power(Objects.Self), toAny), targets = listOf(anyTarget)),
    )

    // CR 613.1f, 611.3a, 702.15a, 122.1 (counters), 603.10a, 608.2h (that creature was a Cleric)
    @Test
    fun torvaxHopesFall() = card(name = "Torvax, Hope's Fall", cost = "{2}{B}", type = "Legendary Creature — Demon Cleric", pt = "2/2", text = """
        Flying
        Torvax has lifelink as long as it has five or more +1/+1 counters on it.
        Whenever another nontoken creature you control dies, put a +1/+1 counter on Torvax. If that creature was a Cleric, you may draw a card. If you do, you lose 1 life.
    """) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Lifelink), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 5))),
        Ability.Triggered(anotherNontokenDies, Instructions(steps = listOf(
            Step.Do(Effect.PutCounters(Objects.Self, CounterKind.PowerToughness(1, 1), n(1))),
            Step.If(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.Sub(Subtype("Cleric"))), then = listOf(
                Step.Pay(null, steps = listOf(Step.Do(Effect.Draw(Players.You, Value.Fixed(1)))), payer = Players.You, mandatory = false, bind = "paid"),
                Step.If(Condition.Did("paid"), then = listOf(Step.Do(Effect.LoseLife(Players.You, Value.Fixed(1))))))),
        ))),
    )

    // CR 613.1f, 702.10a: every creature the controller has gets haste
    @Test
    fun rubbleWallHaste() = card(name = "Rubble Wall", cost = "{2}{R}", type = "Creature — Wall", pt = "0/3", text = """
        Defender, reach
        Creatures you control have haste.
    """) parsesTo abilities(
        Keyword.Defender, Keyword.Reach,
        static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl)),
    )

    // CR 603.2 (another Cleric entering), 119.1 (gain life), "the first time each turn" = nthThisTurn 1 of the gain-life event
    @Test
    fun clericOfBondedLife() = card(name = "Cleric of Bonded Life", cost = "{W}{B}", type = "Creature — Vampire Cleric", pt = "2/2", text = """
        Whenever another Cleric you control enters, you gain 1 life.
        Whenever you gain life for the first time each turn, put a +1/+1 counter on this creature.
    """) parsesTo abilities(
        triggered(enters(and(another, sub("Cleric"), you)), gainLife(1)),
        triggered(Trigger.On(listOf(EventPattern.GainLife(PlayerFilter.You)), nthThisTurn = 1), counters(Objects.Self, 1)),
    )

    // CR 712.1 / 715: modal double-faced card; 119.1 (gain life), 305.7 (land face enters tapped)
    @Test
    fun clericOfTheBasilica() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Cleric of the Basilica", cost = "{1}{W}", type = "Creature — Kor Cleric", pt = "1/3",
            text = "When this creature enters, you gain 2 life.") to abilities(triggered(entersSelf, gainLife(2))),
        landFace("Basilica of Cleric", "W"),
    )

    // CR 701.20 (look), 701.20 reveal, 401.4 (random order), 608.2c ("If you didn't put a card into your hand this way")
    @Test
    fun questAwaits() = card(name = "Quest Awaits", cost = "{1}{G}", type = "Sorcery", text = """
        Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order. If you didn't put a card into your hand this way, draw a card.
    """) parsesTo abilities(spell(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(creature, min = n(0), max = n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))),
        move(Objects.Bound("chosen"), Zone.Hand).thisWayAsItWas("put into hand this way"),
        doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        Step.If(Condition.Not(Condition.NonEmpty("put into hand this way")), then = listOf(draw(1))),
    ))

    // CR 401.4 (bottom in any order), 119.3 (lose life)
    @Test
    fun bloodDebt() = card(name = "Blood Debt", cost = "{3}{B}", type = "Sorcery", text = """
        Look at the top four cards of your library. Put two of them into your hand and the rest on the bottom of your library in any order. You lose 2 life.
    """) parsesTo abilities(spell(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
        move(Objects.Bound("kept"), Zone.Hand),
        move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1),
        loseLife(2),
    ))

    // CR 712.1, 701.20, 401.4, 305.7
    @Test
    fun visionOfTheIsle() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Vision of the Isle", cost = "{2}{U}", type = "Instant", text = """
            Look at the top six cards of your library. You may reveal an instant or sorcery card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """) to abilities(spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(instant, sorcery), min = n(0), max = n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        )),
        landFace("Isle of Vision", "U"),
    )

    // CR 712.1, 119.3, 119.1, 305.7; "each opponent" = every opponent (3+ players)
    @Test
    fun drainOfTheBog() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Drain of the Bog", cost = "{4}{B}{B}", type = "Sorcery", text = "Each opponent loses 4 life and you gain 4 life.") to
            abilities(spell(loseLife(4, Players.Each(PlayerFilter.Opponent)), gainLife(4))),
        landFace("Bog of Drain", "B"),
    )

    // CR 305.2 / 305.1 (play lands from the graveyard), 603.2d (additional trigger)
    @Test
    fun grovekeeperAncient() = card(name = "Grovekeeper Ancient", cost = "{4}{G}{G}", type = "Creature — Elemental", pt = "5/7", text = """
        Reach (This creature can block creatures with flying.)
        You may play lands from your graveyard.
        If a land entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
    """) parsesTo abilities(
        Keyword.Reach,
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Land, holder = PlayerFilter.You)),
            affects = Affected.Objects(Objects.Each(inYourGraveyard()))),
        static(Mechanic.TriggersAdditionalTime(EventPattern.ZoneChange(land, to = Zone.Battlefield), and(permanentFilter, you))),
    )

    // CR 712.1, 702.110 (menace), 613.4c (+3/+0 while an opponent has eight cards in their graveyard)
    @Test
    fun rogueOfTheBog() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Rogue of the Bog", cost = "{2}{B}", type = "Creature — Human Rogue", pt = "2/3", text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            This creature gets +3/+0 as long as an opponent has eight or more cards in their graveyard.
        """) to abilities(Keyword.Menace, static(pt(3, 0), condition = opponentHasEightInGraveyard)),
        landFace("Bog of Rogues", "B"),
    )

    // CR 613.4c, 611.3a
    @Test
    fun trekChampion() = card(name = "Trek Champion", cost = "{2}{R}", type = "Creature — Human Warrior", pt = "2/3", text =
        "This creature gets +2/+0 as long as you control another Warrior.") parsesTo abilities(
        static(pt(2, 0), condition = anotherYouControl("Warrior")),
    )

    // CR 613.4c: the lord excludes itself ("Other")
    @Test
    fun warbandLeader() = card(name = "Warband Leader", cost = "{1}{R}{W}", type = "Creature — Human Warrior", pt = "3/3", text =
        "Other Warriors you control get +1/+1.") parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Warrior"), you))),
    )

    // CR 613.4c, 611.3a, (exile top two, choose one, may play it this turn: 117.1, 406.2)
    @Test
    fun emberChanneler() = card(name = "Ember Channeler", cost = "{1}{R}", type = "Creature — Human Wizard", pt = "1/3", text = """
        As long as there are four or more instant and/or sorcery cards in your graveyard, this creature gets +3/+1.
        {T}, Discard a card: Exile the top two cards of your library, then choose one of them. You may play that card this turn.
    """) parsesTo abilities(
        static(pt(3, 1), condition = Condition.Exists(inYourGraveyard(or(instant, sorcery)), atLeast = 4)),
        activated(cost(tap, discardACard),
            move(Objects.LibraryCards(Players.You, n(2), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("chosen")),
                Duration.EndOfTurn)),
        ),
    )

    // CR 611.3a, 613.4c: only during turns other than its controller's
    @Test
    fun hillLynx() = card(name = "Hill Lynx", cost = "{1}{W}", type = "Creature — Cat", pt = "2/1", text =
        "During turns other than yours, this creature gets +0/+2.") parsesTo abilities(
        static(pt(0, 2), condition = Condition.Not(Condition.YourTurn)),
    )

    // CR 613.4c, 613.1f, 702.110
    @Test
    fun skitterSneakLookalike() = card(name = "Skulk Sneaker", cost = "{3}{B}", type = "Creature — Human Rogue", pt = "3/4", text = """
        As long as an opponent has eight or more cards in their graveyard, this creature gets +1/+0 and has menace. (It can't be blocked except by two or more creatures.)
    """) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Menace), condition = opponentHasEightInGraveyard),
    )
}
