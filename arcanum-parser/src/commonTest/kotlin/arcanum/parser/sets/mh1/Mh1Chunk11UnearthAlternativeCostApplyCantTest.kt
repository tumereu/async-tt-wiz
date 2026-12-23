package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 11: unearth, alternative costs, applied effects and "can't" restrictions. Invented names, the real oracle text. */
class Mh1Chunk11UnearthAlternativeCostApplyCantTest {

    private val unearth2 = Keyword.Unearth(manaCost("{2}"))

    /** "If it's not your turn, you may exile a [color] card from your hand rather than pay this spell's mana cost." */
    private fun forceCost(color: Color) = Ability.Static(
        mechanics = listOf(Mechanic.AlternativeCost(cost = Cost(listOf(CostPart.Exile(
            CostObjects.Choose(ObjectFilter.OfColor(color), count = Value.Fixed(1)), from = Zone.Hand))))),
        condition = Condition.Not(Condition.YourTurn),
        affects = Affected.Objects(Objects.Self),
    )

    private val snowPermanentsYouControl = Value.Count(Objects.Each(and(ObjectFilter.Super(Supertype.Snow), permanentFilter, you)))
    private val eot = Duration.EndOfTurn
    private fun pumpMechanic(p: Value, t: Value) = Mechanic.ModifyPowerToughness(p, t)


    // CR 702.84a (unearth), 613.1f (granted to cards in the graveyard)
    @Test
    fun gritscapeSliver() = card(name = "Gritscape Sliver", cost = "{1}{B}", type = "Creature — Sliver", pt = "2/2",
        text = """
            Each Sliver creature card in your graveyard has unearth {2}.
            Unearth {2} ({2}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
        """) parsesTo abilities(
        static(has(unearth2), affects = Objects.Each(inYourGraveyard(sub("Sliver"), creature))),
        unearth2,
    )

    // CR 702.84a
    @Test
    fun gloomsphereHulk() = card(name = "Gloomsphere Hulk", cost = "{4}{B}{B}", type = "Creature — Phyrexian Horror", pt = "5/4",
        text = """
            When this creature enters, you draw a card and you lose 1 life.
            Unearth {2}{B} ({2}{B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
        """) parsesTo abilities(
        triggered(entersSelf, draw(1), loseLife(1)),
        Keyword.Unearth(manaCost("{2}{B}")),
    )

    // CR 118.9 (alternative cost, only when it's not your turn), 400.7 (entered this turn)
    @Test
    fun hushOfDread() = card(name = "Hush of Dread", cost = "{1}{B}{B}", type = "Instant",
        text = """
            If it's not your turn, you may exile a black card from your hand rather than pay this spell's mana cost.
            Destroy all creatures that entered this turn.
        """) parsesTo abilities(
        forceCost(Color.Black),
        spell(destroy(Objects.Each(and(creature, ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield)))))),
    )

    // CR 118.9, 601.2c (up to two targets)
    @Test
    fun hushOfOvergrowth() = card(name = "Hush of Overgrowth", cost = "{2}{G}{G}", type = "Instant",
        text = """
            If it's not your turn, you may exile a green card from your hand rather than pay this spell's mana cost.
            Destroy up to two target artifacts and/or enchantments.
        """) parsesTo abilities(
        forceCost(Color.Green),
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment), min = 0, max = 2))),
    )

    // CR 118.9, 702.8a (flash), 613.4c
    @Test
    fun hushOfGrace() = card(name = "Hush of Grace", cost = "{2}{W}{W}", type = "Enchantment",
        text = """
            If it's not your turn, you may exile a white card from your hand rather than pay this spell's mana cost.
            Flash
            Creatures you control get +1/+1.
        """) parsesTo abilities(
        forceCost(Color.White),
        Keyword.Flash,
        static(pt(1, 1), affects = Objects.Each(creatureYouControl)),
    )

    // CR 205.4 (snow), 702.19 (trample): X counts snow permanents when the ability resolves
    @Test
    fun frostboundWurm() = card(name = "Frostbound Wurm", cost = "{4}{G}", type = "Snow Creature — Wurm", pt = "4/4",
        text = """
            Trample
            {3}{G}: This creature gets +X/+X until end of turn, where X is the number of snow permanents you control.
        """) parsesTo abilities(
        Keyword.Trample,
        activated(cost(mana("{3}{G}")), untilEndOfTurn(Objects.Self, pumpMechanic(snowPermanentsYouControl, snowPermanentsYouControl))),
    )

    // CR 205.4, 613.4c: nonsnow creatures get -X/-X
    @Test
    fun midwinterDirge() = card(name = "Midwinter Dirge", cost = "{2}{B}", type = "Sorcery",
        text = "All nonsnow creatures get -X/-X until end of turn, where X is the number of snow permanents you control.") parsesTo abilities(
        spell(untilEndOfTurn(Objects.Each(and(not(ObjectFilter.Super(Supertype.Snow)), creature)),
            pumpMechanic(Value.Times(snowPermanentsYouControl, -1), Value.Times(snowPermanentsYouControl, -1)))),
    )

    // CR 613.4c: -1/-1 for each Swamp you control
    @Test
    fun foulden() = card(name = "Foulden", cost = "{B}", type = "Instant",
        text = "Target creature gets -1/-1 until end of turn for each Swamp you control.") parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), pumpMechanic(Value.Times(swamps, -1), Value.Times(swamps, -1))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.16a (protection from a colour chosen on resolution)
    @Test
    fun wardingGift() = card(name = "Warding Gift", cost = "{1}{W}", type = "Instant",
        text = """
            Target creature you control gains protection from the color of your choice until end of turn.
            Draw a card.
        """) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            draw(1),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 615.1, 510.2: prevent all combat damage this turn, to anything
    @Test
    fun marshHopper() = card(name = "Marsh Hopper", cost = "{G}", type = "Creature — Frog", pt = "1/1",
        text = "Sacrifice this creature: Prevent all combat damage that would be dealt this turn.") parsesTo abilities(
        activated(cost(sacrificeSelf),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true))), null, eot))),
    )

    // CR 702.109a (dash: haste and returns to hand at the next end step)
    @Test
    fun quickdashElf() = card(name = "Quickdash Elf", cost = "{1}{G}", type = "Creature — Elf Berserker", pt = "2/1",
        text = """
            Dash {1}{G} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)
            Whenever this creature attacks, target creature you control gets +1/+1 until end of turn.
        """) parsesTo abilities(
        Keyword.Dash(manaCost("{1}{G}")),
        triggered(attacksSelf, pump(target("creature"), 1, 1), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 700.2 (modal spell)
    @Test
    fun vorlaksCharm() = card(name = "Vorlak's Charm", cost = "{1}{B}", type = "Instant",
        text = """
            Choose one —
            • Target creature gets +2/+2 until end of turn.
            • Target creature gets -1/-1 until end of turn.
            • You gain 2 life.
        """) parsesTo abilities(
        modal(
            mode(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
            mode(pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
            mode(gainLife(2)),
        ),
    )

    // CR 602.5 (a player can't activate abilities of artifacts), 605.1a (mana abilities are activated abilities too)
    @Test
    fun gearlockImp() = card(name = "Gearlock Imp", cost = "{1}{G}", type = "Creature — Ouphe", pt = "2/2",
        text = "Activated abilities of artifacts can't be activated.") parsesTo abilities(
        playerStatic(Mechanic.CantActivate(ObjectFilter.AbilityOf(source = and(or(artifact), permanentFilter))), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 509.1b (can't be blocked)
    @Test
    fun shadowDancer() = card(name = "Shadow Dancer", cost = "{1}{U}{U}", type = "Creature — Illusion Ninja", pt = "2/2",
        text = "This creature can't be blocked.") parsesTo abilities(
        static(Mechanic.CantBeBlocked),
    )

    private val swamps = Value.Count(Objects.Each(and(sub("Swamp"), you)))
}
