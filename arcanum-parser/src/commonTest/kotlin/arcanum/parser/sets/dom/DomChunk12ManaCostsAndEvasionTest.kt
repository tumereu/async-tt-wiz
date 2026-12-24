package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 12: hexproof from a colour (CR 702.11d), mill and scry (CR 701.17a, 701.22a), cast triggers of historic spells
 * (CR 700.6), mana abilities with a count or a spending restriction (CR 106.1, 106.6), loyalty abilities adding mana (CR 606.4),
 * alternative costs (CR 118.9), attack costs (CR 508.1h) and unblockability (CR 509.1b).
 */
class DomChunk12ManaCostsAndEvasionTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val historic = or(artifact, legendary, sub("Saga"))
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private fun addFixed(mana: String, restriction: ObjectFilter? = null) =
        doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!), restriction = restriction), Players.You))

    // CR 702.11d (hexproof from black), 702.7 (first strike), 611.3a: +1/+0 while any player controls a black permanent
    @Test
    fun knightOfGrace() = card(
        name = "Dawnvigil Knight",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Hexproof from black (This creature can't be the target of black spells or abilities your opponents control.)
            This creature gets +1/+0 as long as any player controls a black permanent.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.HexproofFrom(ObjectFilter.OfColor(Color.Black)),
        static(pt(1, 0), condition = Condition.Exists(and(ObjectFilter.OfColor(Color.Black), permanentFilter), atLeast = 1)),
    )

    // CR 702.11d (hexproof from white), 702.7, 611.3a
    @Test
    fun knightOfMalice() = card(
        name = "Duskvigil Knight",
        cost = "{1}{B}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Hexproof from white (This creature can't be the target of white spells or abilities your opponents control.)
            This creature gets +1/+0 as long as any player controls a white permanent.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.HexproofFrom(ObjectFilter.OfColor(Color.White)),
        static(pt(1, 0), condition = Condition.Exists(and(ObjectFilter.OfColor(Color.White), permanentFilter), atLeast = 1)),
    )

    // CR 700.6 (historic), 603.2 (a cast trigger), 701.17a (mill), 115.1 (target player)
    @Test
    fun diligentExcavator() = card(
        name = "Careful Digsite Artificer",
        cost = "{1}{U}",
        type = "Creature — Human Artificer",
        pt = "1/3",
        text = "Whenever you cast a historic spell, target player mills two cards. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(youCast(historic), mill(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 715.2b (chapter abilities), 701.17a (mill); CR 400.3: only land cards return; then the whole graveyard is shuffled in (CR 701.24a)
    @Test
    fun theMendingOfDominaria() = card(
        name = "The Renewal of the Wildlands",
        cost = "{3}{G}{G}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Mill two cards, then you may return a creature card from your graveyard to your hand.
            III — Return all land cards from your graveyard to the battlefield, then shuffle your graveyard into your library.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), mill(2),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
        chapter(3,
            move(Objects.Each(inYourGraveyard(land)), Zone.Battlefield),
            move(Objects.Each(ObjectFilter.And(yourGraveyard)), Zone.Library),
            shuffle),
    )

    // CR 121.1 (draw), 701.17a (mill), 115.1
    @Test
    fun weightOfMemory() = card(
        name = "Burden of Recollection",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Draw three cards. Target player mills three cards.",
    ) parsesTo abilities(
        spell(draw(3), mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 700.6, 603.2, 701.22a (scry), 702.9 (flying)
    @Test
    fun artificersAssistant() = card(
        name = "Tinkerer's Kestrel",
        cost = "{U}",
        type = "Creature — Bird",
        pt = "1/1",
        text = """
            Flying
            Whenever you cast a historic spell, scry 1. (Artifacts, legendaries, and Sagas are historic. To scry 1, look at the top card of your library, then you may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(historic), scry(1)),
    )

    // CR 701.22a, 121.1: two separate instructions of one spell, in printed order (CR 608.2c)
    @Test
    fun opt() = card(
        name = "Fleeting Foresight",
        cost = "{U}",
        type = "Instant",
        text = """
            Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(scry(1), draw(1)),
    )

    // CR 106.1, 605.1a: {B} once for each basic Swamp (CR 205.4a: basic is a supertype, a nonbasic Swamp doesn't count)
    @Test
    fun cabalStronghold() = card(
        name = "Cult Fortress",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {3}, {T}: Add {B} for each basic Swamp you control.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{3}"), tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}")!!,
            times = count(and(ObjectFilter.Super(Supertype.Basic), sub("Swamp"), you)))), Players.You))),
    )

    // CR 606.4 (loyalty abilities), 605.1a (a loyalty ability with a target isn't a mana ability), 120.3; CR 608.2h: "they" is the target player
    @Test
    fun chandraBoldPyromancer() = card(
        name = "Kessa, Fearless Firebrand",
        cost = "{4}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "5",
        text = """
            [+1]: Add {R}{R}. Kessa deals 2 damage to target player.
            [−3]: Kessa deals 3 damage to target creature or planeswalker.
            [−7]: Kessa deals 10 damage to target player and each creature and planeswalker they control.
        """,
    ) parsesTo abilities(
        loyalty(1, addFixed("{R}{R}"), damage(2, Recipients(players = Players.Target("player"))), targets = listOf(targetPlayer)),
        loyalty(-3, damage(3, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, planeswalker)))),
        loyalty(-7,
            damage(10, Recipients(objects = Objects.Each(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player"))))),
                players = Players.Target("player"))),
            targets = listOf(targetPlayer)),
    )

    // CR 106.6: mana spendable only on a spell whose kicker cost was paid (CR 702.33d)
    @Test
    fun elfhameDruid() = card(
        name = "Thornhall Druid",
        cost = "{1}{G}",
        type = "Creature — Elf Druid",
        pt = "0/2",
        text = """
            {T}: Add {G}.
            {T}: Add {G}{G}. Spend this mana only to cast kicked spells.
        """,
    ) parsesTo abilities(
        activated(cost(tap), addFixed("{G}")),
        activated(cost(tap), addFixed("{G}{G}", restriction = and(spellFilter, ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)))),
    )

    // CR 605.1a (a mana ability), 118.3: the sacrificed Goblin may be this creature itself
    @Test
    fun skirkProspector() = card(
        name = "Cinderpit Prospector",
        cost = "{R}",
        type = "Creature — Goblin",
        pt = "1/1",
        text = "Sacrifice a Goblin: Add {R}.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(sub("Goblin"))), addFixed("{R}")),
    )

    // CR 118.9 (an alternative cost for every spell its controller casts), 702.9
    @Test
    fun jodahArchmageEternal() = card(
        name = "Velmir, Eternal Archmage",
        cost = "{1}{U}{R}{W}",
        type = "Legendary Creature — Human Wizard",
        pt = "4/3",
        text = """
            Flying
            You may pay {W}{U}{B}{R}{G} rather than pay the mana cost for spells you cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Static(
            mechanics = listOf(Mechanic.AlternativeCost(cost = Cost.mana(ManaCost.parse("{W}{U}{B}{R}{G}")!!))),
            affects = Affected.Objects(Objects.Each(ObjectFilter.WasCast())),
        ),
    )

    // CR 118.9, 118.9a: {3}{U} and tapping an untapped artifact you control (CR 701.26a) instead of {4}{U}{U}
    @Test
    fun zahidDjinnOfTheLamp() = card(
        name = "Qasim, Djinn of the Urn",
        cost = "{4}{U}{U}",
        type = "Legendary Creature — Djinn",
        pt = "5/6",
        text = """
            You may pay {3}{U} and tap an untapped artifact you control rather than pay this spell's mana cost.
            Flying
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = cost(mana("{3}{U}"), CostPart.TapObjects(CostObjects.Choose(artifact, count = n(1)))))),
        Keyword.Flying,
    )

    // CR 508.1h (a cost to attack you or your planeswalkers), 702.20 (vigilance)
    @Test
    fun bairdStewardOfArgive() = card(
        name = "Ostrem, Warden of Argive",
        cost = "{2}{W}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "2/4",
        text = """
            Vigilance
            Creatures can't attack you or planeswalkers you control unless their controller pays {1} for each of those creatures.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Ability.Static(listOf(Mechanic.AttackCost(manaCost("{1}"), Recipients(players = Players.You,
            objects = Objects.Each(and(planeswalker, you))))), Affected.Objects(Objects.Each(creature))),
    )

    // CR 509.1b, 700.6: unblockable while you've cast an artifact, legendary or Saga spell this turn
    @Test
    fun relicRunner() = card(
        name = "Ruin Runner",
        cost = "{1}{U}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = "This creature can't be blocked if you've cast a historic spell this turn. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked,
            condition = Condition.HappenedThisTurn(EventPattern.Cast(historic, PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )

    // CR 509.1b: each creature you control with power 1 or less, or toughness 1 or less
    @Test
    fun tetsukoUmezawaFugitive() = card(
        name = "Shiori Takeda, Fugitive",
        cost = "{1}{U}",
        type = "Legendary Creature — Human Rogue",
        pt = "1/3",
        text = "Creatures you control with power or toughness 1 or less can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, affects = Objects.Each(and(creature, you,
            or(ObjectFilter.Power(Comparison.AtMost, n(1)), ObjectFilter.Toughness(Comparison.AtMost, n(1)))))),
    )
}
