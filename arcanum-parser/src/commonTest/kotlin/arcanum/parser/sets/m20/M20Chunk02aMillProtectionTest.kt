package arcanum.parser.sets.m20

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 02a: mill, protection and the wordings around them (milled this way, "spell that targets you", hexproof from colours). */
class M20Chunk02aMillProtectionTest {
    private fun ofColor(color: Color): ObjectFilter = ObjectFilter.OfColor(color)
    private val enteredOne = Objects.EventObject(EventRole.After)

    // CR 701.17a, 701.17c (each creature card milled this way, wherever it went), 119.1
    @Test
    fun feastingBuzzard() = card(
        name = "Feasting Buzzard", cost = "{2}{B}", type = "Creature — Bird", pt = "2/2",
        text = """
            Flying
            When this creature enters, mill four cards. You gain 1 life for each creature card milled this way. (To mill four cards, put the top four cards of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, mill(4, postBind = "milled"),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Where(Objects.Bound("milled"), creature))))),
    )

    // CR 702.16b (protection from green), 122.1 + 101.2: no +1/+1 counters are put on creatures its controller's opponents control
    @Test
    fun rotgrubScarab() = card(
        name = "Rotgrub Scarab", cost = "{1}{B}", type = "Creature — Insect", pt = "1/1",
        text = """
            Protection from green (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything green.)
            Creatures your opponents control can't have +1/+1 counters put on them.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ofColor(Color.Green)),
        static(Mechanic.Replacement(EventPattern.CountersPut(creatureOpponentControls, p1p1), modify = listOf(Modification.Skip))),
    )

    // CR 702.16b, 115.1 (a spell one of whose targets is you), 701.6a
    @Test
    fun azureWardenDrake() = card(
        name = "Azure Warden Drake", cost = "{1}{U}", type = "Creature — Drake", pt = "1/1",
        text = """
            Flying
            Protection from red (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything red.)
            Sacrifice this creature: Counter target spell that targets you.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Protection(ofColor(Color.Red)),
        activated(cost(sacrificeSelf), doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(players = Players.You))))),
    )

    // CR 115.1: one of the spell's targets is you or a permanent you control (the whole "you or a permanent you control" names what it targets,
    // not "a permanent you control" as a second kind of target)
    @Test
    fun barringGlimmer() = card(
        name = "Barring Glimmer", cost = "{W}{U}", type = "Instant",
        text = "Counter target spell that targets you or a permanent you control.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(objects = Objects.Each(and(permanentFilter, you)), players = Players.You))))),
    )

    // CR 702.16b, 115.1 (a card in any graveyard)
    @Test
    fun acolyteOfCleansingDawn() = card(
        name = "Acolyte of Cleansing Dawn", cost = "{1}{W}", type = "Creature — Human Cleric", pt = "2/1",
        text = """
            Protection from black (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything black.)
            {2}: Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ofColor(Color.Black)),
        activated(manaCost("{2}"), move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 101.2 (can't be countered), 702.16b, 608.2d (the choice of keyword made as the ability resolves)
    @Test
    fun adaptiveHornedBrute() = card(
        name = "Adaptive Horned Brute", cost = "{2}{G}{G}", type = "Creature — Dinosaur", pt = "5/4",
        text = """
            This spell can't be countered.
            Protection from blue (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything blue.)
            {G}: This creature gains your choice of reach, trample, or haste until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Protection(ofColor(Color.Blue)),
        activated(cost(mana("{G}")),
            Step.Choose(Choice.Option(listOf("reach", "trample", "haste")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "reach"), gains(Objects.Self, Keyword.Reach),
                otherwise = listOf(ifThen(Condition.Chose("keyword", "trample"), gains(Objects.Self, Keyword.Trample),
                    otherwise = listOf(gains(Objects.Self, Keyword.Haste)))))),
    )

    // CR 702.16b, 611.3a (+2/+0 only while it's attacking)
    @Test
    fun unboundRager() = card(
        name = "Unbound Rager", cost = "{1}{R}", type = "Creature — Human Berserker", pt = "1/1",
        text = """
            Protection from white (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything white.)
            This creature gets +2/+0 as long as it's attacking.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ofColor(Color.White)),
        static(pt(2, 0), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 608.2c (the draw only if an opponent cast a blue or black spell this turn), 101.2 + 611.2c (spells you control at any time this
    // turn can't be countered), 702.11d-e (hexproof from each colour; for you, opponents' spells and abilities from such sources can't target you)
    @Test
    fun shroudOfMidsummer() = card(
        name = "Shroud of Midsummer", cost = "{G}", type = "Instant",
        text = "Draw a card if an opponent has cast a blue or black spell this turn. Spells you control can't be countered this turn. You and permanents you control gain hexproof from blue and from black until end of turn. (You and they can't be the targets of blue or black spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.HappenedThisTurn(EventPattern.Cast(or(ofColor(Color.Blue), ofColor(Color.Black)), PlayerFilter.Opponent), atLeast = 1,
                measure = Measure.Events), draw(1)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CantBeCountered), arcanum.api.Affected.Objects(Objects.Each(and(spellFilter, you))), Duration.EndOfTurn)),
            doing(Effect.ApplyMechanics(listOf(Color.Blue, Color.Black).map {
                Mechanic.CantBeTargeted(by = ObjectFilter.ControlledBy(PlayerFilter.Opponent), fromSource = ofColor(it), hexproof = true)
            }, arcanum.api.Affected.Players(Players.You), Duration.EndOfTurn)),
            untilEndOfTurn(Objects.Each(and(permanentFilter, you)), has(Keyword.HexproofFrom(ofColor(Color.Blue)), Keyword.HexproofFrom(ofColor(Color.Black)))),
        ),
    )

    // CR 601.2f (creature spells cost {1} less), 603.2 + 608.2c: the creature that entered is dealt the damage; the bonus only if a Dinosaur was
    // dealt damage (prevented damage isn't dealt, CR 615.1a)
    @Test
    fun ravenousClawfoot() = card(
        name = "Ravenous Clawfoot", cost = "{1}{R}", type = "Creature — Dinosaur", pt = "2/3",
        text = """
            Creature spells you cast cost {1} less to cast.
            Whenever another creature you control enters, this creature deals 2 damage to it. If a Dinosaur is dealt damage this way, this creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(creature, spellFilter, you), arcanum.api.CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(enters(and(another, creatureYouControl)),
            doing(Effect.DealDamage(toObjects(enteredOne), n(2), Objects.Self, bind = "dealt")),
            ifThen(Condition.And(listOf(Condition.Compare(Value.Bound("dealt"), Comparison.AtLeast, n(1)), Condition.ObjectMatches(enteredOne, sub("Dinosaur")))),
                pump(Objects.Self, 2, 0))),
    )

    // CR 603.6c, 603.10a (a dies trigger), 400.7 ("another target card": not this card, a new object in the graveyard), 608.2c (the card is put on
    // top only if this card was exiled)
    @Test
    fun paladinOfBrambles() = card(
        name = "Paladin of Brambles", cost = "{2}{G}{G}{G}", type = "Creature — Elemental Knight", pt = "5/6",
        text = """
            Reach
            When this creature enters, reveal the top five cards of your library. Put a land card from among them onto the battlefield and the rest into your graveyard.
            When this creature dies, you may exile it. If you do, put another target card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(land, min = n(1), max = n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard)),
        triggered(diesSelf,
            Step.Pay(cost(CostPart.Exile(CostObjects.These(enteredOne), from = Zone.Graveyard)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(target("card"), Zone.Library, position = 0)),
            targets = listOf(slot("card", and(cardFilter, *yourGraveyard.toTypedArray(), not(ObjectFilter.Is(Objects.SelfAfter)))))),
    )
}
