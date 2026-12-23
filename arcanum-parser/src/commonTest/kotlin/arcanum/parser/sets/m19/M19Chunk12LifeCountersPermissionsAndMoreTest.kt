package arcanum.parser.sets.m19

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** Chunk 12 of M19: life loss, a blocker limit, play and cast permissions, no maximum hand size, counters, a reflexive trigger after an
 * optional payment, sacrificing any number of lands, a characteristic-defining power and tapping a defending player's creature. */
class M19Chunk12LifeCountersPermissionsAndMoreTest {
    private val eachOpponentPlayer = Players.Each(PlayerFilter.Opponent)
    private val gold = CounterKind.Named("gold")
    private val charge = CounterKind.Named("charge")

    // CR 508.1m, 603.2 (an attack trigger), 119.3 (each opponent loses life)
    @Test
    fun plaguebearerShambler() = card(
        name = "Plaguebearer Shambler", cost = "{3}{B}", type = "Creature — Zombie Horror", pt = "2/2",
        text = "Whenever this creature attacks, each opponent loses 2 life.",
    ) parsesTo abilities(
        triggered(attacksSelf, loseLife(2, eachOpponentPlayer)),
    )

    // CR 700.4 (dies: put into a graveyard from the battlefield): "another creature" is any other creature, whoever controls it
    @Test
    fun venomshaftSniper() = card(
        name = "Venomshaft Sniper", cost = "{2}{B}{G}", type = "Creature — Elf Archer", pt = "2/3",
        text = """
            Reach (This creature can block creatures with flying.)
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Whenever another creature dies, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Keyword.Deathtouch,
        triggered(on(EventPattern.ZoneChange(and(another, creature), from = Zone.Battlefield, to = Zone.Graveyard)), loseLife(1, eachOpponentPlayer)),
    )

    // CR 115.1, 603.3d (a target opponent), 119.3
    @Test
    fun duskwingLeecher() = card(
        name = "Duskwing Leecher", cost = "{2}{B}", type = "Creature — Vampire Soldier", pt = "2/2",
        text = """
            Flying
            When this creature enters, target opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, loseLife(1, Players.Target("opponent")), gainLife(1), targets = listOf(targetOpponent)),
    )

    // CR 700.4, 119.3
    @Test
    fun frayedWrappingHusk() = card(
        name = "Frayed Wrapping Husk", cost = "{1}{B}", type = "Creature — Zombie Jackal", pt = "1/2",
        text = "When this creature dies, each opponent loses 2 life.",
    ) parsesTo abilities(
        triggered(diesSelf, loseLife(2, eachOpponentPlayer)),
    )

    // CR 509.1b: a restriction on how many creatures may block it
    @Test
    fun quillbackTusker() = card(
        name = "Quillback Tusker", cost = "{3}{G}", type = "Creature — Boar", pt = "4/3",
        text = "This creature can't be blocked by more than one creature.",
    ) parsesTo abilities(
        static(Mechanic.MaximumBlockers(1)),
    )

    // CR 305.1, 305.2 (a land played from the graveyard is still the turn's land play), 601.3
    @Test
    fun kilnOfAges() = card(
        name = "Kiln of Ages", cost = "{3}", type = "Artifact",
        text = "You may play lands from your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Play, holder = PlayerFilter.You), affects = Objects.Each(inYourGraveyard(land))),
    )

    // CR 118.9, 601.2f: an alternative cost of nothing, from the hand
    @Test
    fun allknowingCalm() = card(
        name = "Allknowing Calm", cost = "{7}{U}{U}{U}", type = "Enchantment",
        text = "You may cast spells from your hand without paying their mana costs.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Hand, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )

    // CR 402.2 (no maximum hand size), 514.1 (no discard to hand size in the cleanup step), 106.1
    @Test
    fun hoardkeepSpire() = card(
        name = "Hoardkeep Spire", cost = null, type = "Land",
        text = """
            You have no maximum hand size.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.NoMaximumHandSize),
        tapForColorless,
    )

    // CR 122.1 (+1/+1 counters), 701.20a (reveal), 401.4 (the rest on the bottom in a random order)
    @Test
    fun mentorsUplift() = card(
        name = "Mentor's Uplift", cost = "{2}{W}{W}", type = "Sorcery",
        text = """
            Put two +1/+1 counters on target creature.
            Look at the top five cards of your library. You may reveal a white card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        spell(
            counters(target("creature"), 2),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), n(0), n(1), from = Objects.Bound("seen")),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 606.4 (loyalty abilities), 115.6 (up to two targets), 114.1 (an emblem), 603.6 / 513.1 (an end step trigger)
    @Test
    fun keshPridewarden() = card(
        name = "Kesh, Pridewarden", cost = "{2}{W}{W}", type = "Legendary Planeswalker — Ajani", loyalty = "4",
        text = """
            [+1]: Put a +1/+1 counter on each of up to two target creatures.
            [−2]: Return target creature card with mana value 2 or less from your graveyard to the battlefield.
            [−7]: You get an emblem with "At the beginning of your end step, create three 1/1 white Cat creature tokens with lifelink."
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creatures"), 1), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        loyalty(-2, move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2))))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.End, PlayerFilter.You), create(creatureToken("Cat", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)), n(3))),
        ), Players.You))),
    )

    /** The removal cost's span names what is removed, "Remove a gold counter", and stops before where it comes from, as every
     * cost part's span does ([arcanum.parser.CostSpans]): the audit's short span is the intended one. */
    // CR 122.1, 602.1a (a counter removed as a cost), 106.1a (one mana of any color)
    @Test
    fun wyrmsTrove() {
        val printed = card(
            name = "Wyrm's Trove", cost = "{3}", type = "Artifact",
            text = """
                Whenever a Dragon you control enters, put a gold counter on this artifact.
                {T}, Remove a gold counter from this artifact: Draw a card.
                {T}: Add one mana of any color.
            """,
        )
        printed parsesTo abilities(
            triggered(enters(and(sub("Dragon"), you)), counters(Objects.Self, 1, gold)),
            activated(cost(tap, CostPart.RemoveCounters(gold, n(1), CostObjects.Self)), draw(1)),
            activated(cost(tap), add(anyOneColor(1))),
        )
        val draw = arcanum.parser.OracleParser.parse(printed).abilities[1] as arcanum.api.Ability.Activated
        assertEquals(listOf("{T}", "Remove a gold counter"), draw.cost.spans.map { it.of(draw.text!!) })
    }

    // CR 122.1, 602.1a, 500.7 (an extra turn)
    @Test
    fun chancellorsRod() = card(
        name = "Chancellor's Rod", cost = "{3}", type = "Artifact",
        text = """
            {4}, {T}: Put a charge counter on this artifact.
            {T}, Remove three charge counters from this artifact: Take an extra turn after this one.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{4}"), tap), counters(Objects.Self, 1, charge)),
        activated(cost(tap, CostPart.RemoveCounters(charge, n(3), CostObjects.Self)), doing(Effect.ExtraTurn(Players.You))),
    )

    // CR 606.4, 115.6 (up to one target), 120.3 (the creature you control is the damage's source), 611.2c (the -9 affects the creatures
    // you control as it resolves)
    @Test
    fun taviBowstringKeeper() = card(
        name = "Tavi, Bowstring Keeper", cost = "{4}{G}{G}", type = "Legendary Planeswalker — Vivien", loyalty = "5",
        text = """
            [+2]: Put two +1/+1 counters on up to one target creature.
            [−3]: Target creature you control deals damage equal to its power to target creature you don't control.
            [−9]: Creatures you control get +4/+4 and gain trample until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(2, counters(target("creature"), 2), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, damage(power(target("creature")), toObjects(target("creature you don't control")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl),
                slot("creature you don't control", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
        loyalty(-9, untilEndOfTurn(Objects.Each(creatureYouControl), pt(4, 4), has(Keyword.Trample))),
    )

    /** "You may pay {2}{R}" is a [Step.Pay] (optional unless `mandatory`, CR 118.12): the audit's missing "may" is in the Pay itself. */
    // CR 603.12 (a reflexive trigger, its target chosen when it is put on the stack), 118.12
    @Test
    fun emberlashWyrm() = card(
        name = "Emberlash Wyrm", cost = "{3}{R}{R}", type = "Creature — Dragon", pt = "3/3",
        text = """
            Flying
            When this creature enters, you may pay {2}{R}. When you do, it deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.Pay(cost(mana("{2}{R}")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(reflexive(damage(3, toAny), targets = listOf(anyTarget))))),
    )

    // CR 701.21a (sacrifice), 701.23a, 701.23d (up to that many: the number sacrificed), 701.24a
    @Test
    fun terrashiftRite() = card(
        name = "Terrashift Rite", cost = "{2}{G}{G}", type = "Sorcery",
        text = "Sacrifice any number of lands. Search your library for up to that many land cards, put them onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(land, you), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("chosen"), postBind = "sacrificed")),
            doing(Effect.Search(Players.You, land, max = Value.Count(Objects.Bound("sacrificed")), zones = listOf(Zone.Library),
                bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
        ),
    )

    // CR 604.3, 208.2a: only the power is defined (the printed toughness is 4), counted in every zone
    @Test
    fun riddlewingDrake() = card(
        name = "Riddlewing Drake", cost = "{1}{U}{R}", type = "Creature — Drake", pt = "*/4",
        text = """
            Flying
            Riddlewing Drake's power is equal to the number of instant and sorcery cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(inYourGraveyard(or(instant, sorcery))), null), characteristicDefining = true),
    )

    // CR 508.5 (the defending player), 701.26a (tap)
    @Test
    fun starhornElk() = card(
        name = "Starhorn Elk", cost = "{3}{W}", type = "Creature — Elk", pt = "3/3",
        text = "Whenever this creature attacks, tap target creature defending player controls.",
    ) parsesTo abilities(
        triggered(attacksSelf, tapIt(target("creature")), targets = listOf(slot("creature", and(creature, defendingOf(Objects.Self))))),
    )
}
