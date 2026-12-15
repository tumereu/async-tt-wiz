package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Constellation cards (chunk 04): "Whenever an enchantment you control enters" with its ability word. The invented names carry the
 * oracle text of the real cards. */
class ThbChunk04ConstellationTest {
    private val constellation = enters(and(enchantment, you))
    private fun constellation(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(constellation, *steps, targets = targets, abilityWord = "Constellation")
    private val targetCreature = slot("creature", creature)

    // CR 707.2 (a copy effect has no end here, layer 1), 707.9b (the exception keeps this ability), 115.3 ("another" target), 603.5 (may)
    @Test
    fun shapeshiftingScholar() = card(
        name = "Shapeshifting Scholar",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/1",
        text = "Constellation — Whenever an enchantment you control enters, you may have this creature become a copy of another target creature, except it has this ability.",
    ) parsesTo abilities(
        constellation(
            Step.May(listOf(doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(target("creature"), listOf(CopyException.ThisAbility))),
                Affected.Objects(Objects.Self), Duration.Indefinitely))), player = Players.You),
            targets = listOf(slot("creature", and(another, creature))),
        ),
    )

    // CR 613.1f (an ability-adding static for a subtype), 702.15 (lifelink), 111.1 (a token), 603.2
    @Test
    fun sunlitArchon() = card(
        name = "Sunlit Archon",
        cost = "{2}{W}{W}",
        type = "Creature — Archon",
        pt = "3/4",
        text = """
            Flying
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Pegasus creatures you control have lifelink.
            Constellation — Whenever an enchantment you control enters, create a 2/2 white Pegasus creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        static(has(Keyword.Lifelink), affects = Objects.Each(and(sub("Pegasus"), creature, you))),
        constellation(create(creatureToken("Pegasus", listOf(Color.White), 2, 2, listOf(Keyword.Flying)))),
    )

    // CR 701.26 (tap), 115.1 (a target an opponent controls)
    @Test
    fun enchantedStallion() = card(
        name = "Enchanted Stallion",
        cost = "{4}{W}",
        type = "Creature — Unicorn",
        pt = "4/4",
        text = "Constellation — Whenever an enchantment you control enters, tap target creature an opponent controls.",
    ) parsesTo abilities(
        constellation(tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 122.1 (a +1/+1 counter), 702.9 (flying), 611.2a
    @Test
    fun twiceCrownedSage() = card(
        name = "Twice-Crowned Sage",
        cost = "{1}{G}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/2",
        text = "Constellation — Whenever an enchantment you control enters, put a +1/+1 counter on target creature. That creature gains flying until end of turn.",
    ) parsesTo abilities(
        constellation(counters(target("creature")), gains(target("creature"), Keyword.Flying), targets = listOf(targetCreature)),
    )

    // CR 702.4 (double strike), 611.2a
    @Test
    fun warriorOfTheTwinBlow() = card(
        name = "Warrior of the Twin Blow",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "Constellation — Whenever an enchantment you control enters, this creature gains double strike until end of turn. (It deals both first-strike and regular combat damage.)",
    ) parsesTo abilities(constellation(gains(Objects.Self, Keyword.DoubleStrike)))

    // CR 701.20 (look, reveal), 401.4 (the bottom of the library in a random order)
    @Test
    fun fieldWatcher() = card(
        name = "Field Watcher",
        cost = "{1}{G}",
        type = "Creature — Satyr Scout",
        pt = "1/3",
        text = "Constellation — Whenever an enchantment you control enters, look at the top three cards of your library. You may reveal a land card from among them and put that card into your hand. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        constellation(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(land, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                to = Destination(zone = Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 119.1 (gain life)
    @Test
    fun groveSentinel() = card(
        name = "Grove Sentinel",
        cost = "{2}{G}",
        type = "Creature — Satyr Archer",
        pt = "1/4",
        text = """
            Reach
            Constellation — Whenever an enchantment you control enters, you gain 2 life.
        """,
    ) parsesTo abilities(Keyword.Reach, constellation(gainLife(2)))

    // CR 611.2a
    @Test
    fun devoutTraveler() = card(
        name = "Devout Traveler",
        cost = "{W}",
        type = "Creature — Human Scout",
        pt = "1/2",
        text = "Constellation — Whenever an enchantment you control enters, target creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(constellation(pump(target("creature"), 1, 1), targets = listOf(targetCreature)))

    // CR 701.17 (mill)
    @Test
    fun mistGazer() = card(
        name = "Mist Gazer",
        cost = "{U}",
        type = "Creature — Human Wizard",
        pt = "0/2",
        text = "Constellation — Whenever an enchantment you control enters, target player mills two cards.",
    ) parsesTo abilities(constellation(mill(2, Players.Target("player")), targets = listOf(targetPlayer)))

    // CR 122.1, 121.1
    @Test
    fun hopefulChampion() = card(
        name = "Hopeful Champion",
        cost = "{2}{G}",
        type = "Creature — Human Warrior",
        pt = "1/3",
        text = "Constellation — Whenever an enchantment you control enters, put a +1/+1 counter on this creature and draw a card.",
    ) parsesTo abilities(constellation(counters(Objects.Self), draw(1)))

    // CR 611.2a
    @Test
    fun eagerBrawler() = card(
        name = "Eager Brawler",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "Constellation — Whenever an enchantment you control enters, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(constellation(pump(Objects.Self, 1, 1)))

    // CR 701.9 (discard), 603.5 (an optional draw, then the discard only if it was drawn)
    @Test
    fun tidalLooter() = card(
        name = "Tidal Looter",
        cost = "{4}{U}",
        type = "Creature — Kraken",
        pt = "3/5",
        text = "Constellation — Whenever an enchantment you control enters, you may draw a card. If you do, discard a card.",
    ) parsesTo abilities(
        constellation(
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1)),
        ),
    )

    // CR 702.9 (flying), 611.2a
    @Test
    fun surfRider() = card(
        name = "Surf Rider",
        cost = "{3}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "3/3",
        text = "Constellation — Whenever an enchantment you control enters, this creature gains flying until end of turn.",
    ) parsesTo abilities(constellation(gains(Objects.Self, Keyword.Flying)))
}
