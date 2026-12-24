package arcanum.parser.sets.aer

import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * AER chunk 06: energy. "You get {E}" gives energy counters to you (CR 122.1); "Pay {E}" is a cost paid with them (CR 107.14), in an
 * activation cost or on resolution ("you may pay {E}{E}. If you do, …", CR 118.12).
 */
class AerChunk06EnergyTest {
    /** "a 1/1 colorless Servo artifact creature token" */
    private val servo: TokenSpec = creatureToken("Servo", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature))
    /** "Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token." */
    private val attacksMayPayForAServo = triggered(attacksSelf, *mayPayEnergy(2, create(servo)))

    // ---- The Servo makers: CR 603.6a (enters), 508.3a (attacks), 118.12 (a cost paid on resolution), 111.3 (the token)

    @Test
    fun rivetgatePursuer() = card(
        name = "Rivetgate Pursuer",
        cost = "{1}{R}",
        type = "Creature — Human Artificer",
        pt = "2/1",
        text = """
            First strike
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(Keyword.FirstStrike, entersGetEnergy(2), attacksMayPayForAServo)

    @Test
    fun rivetgateDrover() = card(
        name = "Rivetgate Drover",
        cost = "{3}{G}",
        type = "Creature — Elf Artificer Druid",
        pt = "3/3",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(entersGetEnergy(2), attacksMayPayForAServo)

    // CR 109.5: "you" get the energy, the controller and not an opponent
    @Test
    fun rivetgateExaminer() = card(
        name = "Rivetgate Examiner",
        cost = "{3}{W}",
        type = "Creature — Dwarf Artificer",
        pt = "2/3",
        text = """
            Vigilance
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(Keyword.Vigilance, entersGetEnergy(2), attacksMayPayForAServo)

    @Test
    fun rivetgateVenomist() = card(
        name = "Rivetgate Venomist",
        cost = "{1}{B}",
        type = "Creature — Human Artificer",
        pt = "1/1",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(Keyword.Deathtouch, entersGetEnergy(2), attacksMayPayForAServo)

    @Test
    fun rivetgateSkimmer() = card(
        name = "Rivetgate Skimmer",
        cost = "{1}{U}",
        type = "Creature — Vedalken Artificer",
        pt = "1/2",
        text = """
            Flying
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, create a 1/1 colorless Servo artifact creature token.
        """,
    ) parsesTo abilities(Keyword.Flying, entersGetEnergy(2), attacksMayPayForAServo)

    // ---- Other attackers

    // CR 508.3a; CR 400.7: the returned card is a new object, found as the one just exiled; CR 107.14: energy is the whole cost
    @Test
    fun blinkstoneProspector() = card(
        name = "Blinkstone Prospector",
        cost = "{1}{W}",
        type = "Creature — Dwarf Scout",
        pt = "3/1",
        text = """
            Whenever this creature attacks, you get {E}{E} (two energy counters).
            Pay {E}{E}: Exile this creature, then return it to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, getEnergy(2)),
        activated(cost(payEnergy(2)),
            move(Objects.Self, Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")))),
    )

    // CR 118.12, 613.4c: "it" is this creature
    @Test
    fun arcfurPanther() = card(
        name = "Arcfur Panther",
        cost = "{2}{G}",
        type = "Creature — Cat",
        pt = "2/3",
        text = """
            Trample
            When this creature enters, you get {E} (an energy counter).
            Whenever this creature attacks, you may pay {E}. If you do, it gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersGetEnergy(1),
        triggered(attacksSelf, *mayPayEnergy(1, pump(Objects.Self, 2, 0))),
    )

    // CR 702.4a, 118.12
    @Test
    fun junkringChampion() = card(
        name = "Junkring Champion",
        cost = "{3}{R}",
        type = "Creature — Human Artificer",
        pt = "2/2",
        text = """
            Double strike (This creature deals both first-strike and regular combat damage.)
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, put a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(2, counters(Objects.Self))),
    )

    // CR 603.2: one ability with two events; CR 118.12: the upkeep payment is optional ([Step.Pay] is, unless marked mandatory)
    @Test
    fun cufflinkLeech() = card(
        name = "Cufflink Leech",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = """
            Menace
            Whenever this creature enters or attacks, you get {E} (an energy counter).
            At the beginning of your upkeep, you may pay {E}{E}. If you do, you draw a card and you lose 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersOrAttacksSelf, getEnergy(1)),
        triggered(yourUpkeep, *mayPayEnergy(2, draw(1), loseLife(1))),
    )

    // ---- Activated abilities paid with energy (CR 107.14, 602.1a)

    @Test
    fun precinctSparkgun() = card(
        name = "Precinct Sparkgun",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: You get {E} (an energy counter).
            {T}, Pay {E}{E}{E}: This artifact deals 2 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        activated(cost(tap), getEnergy(1)),
        activated(cost(tap, payEnergy(3)), damage(2, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 509.3a: once each time it blocks, whatever it blocks
    @Test
    fun umbralCurrentThief() = card(
        name = "Umbral Current Thief",
        cost = "{1}{U}",
        type = "Creature — Vedalken Rogue",
        pt = "0/4",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Whenever this creature blocks, you get {E} (an energy counter).
            {T}, Pay {E}{E}{E}: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any)), getEnergy(1)),
        activated(cost(tap, payEnergy(3)), draw(1)),
    )

    // CR 613.4c
    @Test
    fun hullbreachEel() = card(
        name = "Hullbreach Eel",
        cost = "{3}{U}",
        type = "Creature — Fish",
        pt = "0/5",
        text = """
            When this creature enters, you get {E}{E}{E}{E} (four energy counters).
            Pay {E}: This creature gets +2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(4),
        activated(cost(payEnergy(1)), pump(Objects.Self, 2, -2)),
    )

    // CR 608.2h: the greatest power is worked out as the ability resolves; CR 509.1c: a requirement to block, whichever creature attacks
    @Test
    fun rootwayCurrentSeer() = card(
        name = "Rootway Current-Seer",
        cost = "{3}{G}",
        type = "Creature — Elf Druid",
        pt = "3/2",
        text = """
            When this creature enters, you get an amount of {E} (energy counters) equal to the greatest power among creatures you control.
            Pay {E}{E}{E}: Target creature blocks this turn if able.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, getEnergy(Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest))),
        activated(cost(payEnergy(3)), untilEndOfTurn(target("creature"), Mechanic.MustBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a: itself or another artifact you control; CR 500.7: an extra turn after this one; "eight {E}" is a number of energy (CR 107.14)
    @Test
    fun vorrelsHummingHeart() = card(
        name = "Vorrel's Humming Heart",
        cost = "{6}",
        type = "Legendary Artifact",
        text = """
            Whenever Vorrel's Humming Heart or another artifact you control enters, you get {E}{E} (two energy counters).
            Pay eight {E}, Exile Vorrel's Humming Heart: Take an extra turn after this one.
        """,
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, artifact, you))), getEnergy(2)),
        activated(cost(payEnergy(8), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), doing(Effect.ExtraTurn(Players.You))),
    )

    // CR 603.2 (the first time each turn), 119.3; "the life lost this way" is what every opponent lost, added up (CR 608.2c)
    @Test
    fun vorrelsSchemes() = card(
        name = "Vorrel's Schemes",
        cost = "{B}",
        type = "Enchantment",
        text = """
            Whenever you lose life for the first time each turn, you get {E}. (You get an energy counter. Damage causes loss of life.)
            Pay {E}{E}, Sacrifice this enchantment: Each opponent loses 3 life. You gain life equal to the life lost this way.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.LoseLife(PlayerFilter.You)), nthThisTurn = 1), getEnergy(1)),
        activated(cost(payEnergy(2), sacrificeSelf),
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(3), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )
}
