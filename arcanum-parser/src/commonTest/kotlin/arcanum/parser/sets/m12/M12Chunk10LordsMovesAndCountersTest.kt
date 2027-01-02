package arcanum.parser.sets.m12

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Magic 2012 chunk 10: lords, cards moved between zones, prevention, counters and searches. Ponder is tested with the cube (Chunk11LookScryAndMill),
 * Garruk's Horde with M14 (M14Chunk08), Elvish Archdruid and Solemn Simulacrum with FDN (FdnChunk19, 27), Thran Golem with DMR (DmrChunk05), Oblivion
 * Ring and Sphinx of Uthuun with M13 (M13Chunk09), Reclaim with ORI (OriChunk11), Time Reversal and Distress with RNA (RnaChunk04, 03), Dungrove Elder
 * with M15 (M15Chunk11).
 */
class M12Chunk10LordsMovesAndCountersTest {
    private fun colored(color: Color): ObjectFilter = ObjectFilter.OfColor(color)

    // ---- Lords (CR 613.4c, 613.1f)

    // CR 205.3m; CR 115.1, 608.2c: a creature card of any graveyard
    @Test
    fun wardenOfTheShallowGraves() = card(
        name = "Warden of the Shallow Graves",
        cost = "{1}{B}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = """
            Other Zombie creatures you control get +1/+1.
            {2}{B}, {T}: Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Zombie"), creature, you))),
        activated(cost(mana("{2}{B}"), tap),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 702.10b: its own haste is a separate ability, the others' comes with the bonus
    @Test
    fun cinderhillWarboss() = card(
        name = "Cinderhill Warboss",
        cost = "{1}{R}{R}",
        type = "Creature — Goblin",
        pt = "2/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            Other Goblin creatures you control get +1/+1 and have haste.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(pt(1, 1), has(Keyword.Haste), affects = Objects.Each(and(another, sub("Goblin"), creature, you))),
    )

    // CR 611.3a: both parts on the one condition
    @Test
    fun aerieLancerOfOrrowind() = card(
        name = "Aerie Lancer of Orrowind",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = "As long as you control a Griffin creature, this creature gets +3/+3 and has flying.",
    ) parsesTo abilities(
        static(pt(3, 3), has(Keyword.Flying), condition = Condition.Exists(and(sub("Griffin"), creature, you), atLeast = 1)),
    )

    @Test
    fun creedOfTheUnstained() = card(
        name = "Creed of the Unstained",
        cost = "{1}{W}",
        type = "Enchantment",
        text = "White creatures you control get +1/+1.",
    ) parsesTo abilities(static(pt(1, 1), affects = Objects.Each(and(colored(Color.White), creature, you))))

    // CR 702.11b: not "other": an Illusion copy of it would count itself
    @Test
    fun masterOfPaleMirages() = card(
        name = "Master of Pale Mirages",
        cost = "{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "Illusion creatures you control get +1/+1 and have hexproof. (They can't be the targets of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Hexproof), affects = Objects.Each(and(sub("Illusion"), creature, you))),
    )

    // ---- Cards moved

    // CR 700.4, 603.10a
    @Test
    fun arbiterOfLastVerdicts() = card(
        name = "Arbiter of Last Verdicts",
        cost = "{3}{W}{W}",
        type = "Creature — Archon",
        pt = "4/4",
        text = """
            Flying
            When this creature dies, exile target permanent.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 105.2, 115.1: a permanent of any type, of either colour
    @Test
    fun purifyingDaybreak() = card(
        name = "Purifying Daybreak",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target black or red permanent.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(or(colored(Color.Black), colored(Color.Red)), permanentFilter)))),
    )

    // CR 608.2d: one card or none, chosen as the ability resolves
    @Test
    fun mercurialLocket() = card(
        name = "Mercurial Locket",
        cost = "{4}",
        type = "Artifact",
        text = "{4}, {T}: You may put a creature card from your hand onto the battlefield.",
    ) parsesTo abilities(
        activated(cost(mana("{4}"), tap),
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen",
                chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 110.4a, 202.3: a permanent card (any of the permanent types, a land too), one ability with two events
    @Test
    fun dawnforgedTitan() = card(
        name = "Dawnforged Titan",
        cost = "{4}{W}{W}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Vigilance
            Whenever this creature enters or attacks, you may return target permanent card with mana value 3 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersOrAttacksSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(permanentCard, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 701.23a: any land cards, not only basic ones
    @Test
    fun rootboundTitan() = card(
        name = "Rootbound Titan",
        cost = "{4}{G}{G}",
        type = "Creature — Giant",
        pt = "6/6",
        text = """
            Trample
            Whenever this creature enters or attacks, you may search your library for up to two land cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersOrAttacksSelf,
            Step.May(listOf(search(land, max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), Players.You)),
    )

    // ---- Prevention and counters

    // CR 615.1a, 611.3a: any damage, combat or not, only to the player
    @Test
    fun hallowedRefugeWard() = card(
        name = "Hallowed Refuge Ward",
        cost = "{2}{W}",
        type = "Enchantment",
        text = "During your turn, prevent all damage that would be dealt to you.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You))), condition = Condition.YourTurn),
    )

    // CR 603.2e, 701.26a: tapped for any reason, to attack or to pay a cost
    @Test
    fun vigilSwornRetaliator() = card(
        name = "Vigil-Sworn Retaliator",
        cost = "{1}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "Whenever a creature an opponent controls becomes tapped, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(triggered(on(EventPattern.Tap(creatureOpponentControls)), counters(Objects.Self)))

    // CR 122.1, 608.2c: the counter first, so it is counted
    @Test
    fun boundlessLedger() = card(
        name = "Boundless Ledger",
        cost = "{4}{U}{U}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, put a lore counter on this enchantment, then draw a card for each lore counter on this enchantment.",
    ) parsesTo abilities(
        triggered(yourUpkeep,
            counters(Objects.Self, kind = CounterKind.Lore),
            doing(Effect.Draw(Players.You, Value.Of(NumericProperty.Counters(CounterKind.Lore), Objects.Self, Combine.Single)))),
    )
}
