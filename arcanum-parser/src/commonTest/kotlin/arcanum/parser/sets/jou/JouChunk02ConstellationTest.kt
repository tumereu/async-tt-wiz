package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 02: constellation (an ability word, CR 207.2c) on "Whenever this creature or another enchantment you control enters". */
class JouChunk02ConstellationTest {
    /** One ability with one event: this permanent, enchantment or not, or another enchantment you control entering (CR 603.2, 603.6a). */
    private fun constellation(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, enchantment, you))), *steps, targets = targets, abilityWord = "Constellation")
    private val targetCreature = slot("creature", creature)

    // CR 509.1c: any creature may be the target, and one able creature blocking it is enough (not "all creatures able to block it", MustBlock)
    @Test
    fun tawnyShrineOx() = card(
        name = "Tawny Shrine-Ox",
        cost = "{5}{G}",
        type = "Enchantment Creature — Ox",
        pt = "5/4",
        text = "Constellation — Whenever this creature or another enchantment you control enters, target creature must be blocked this turn if able.",
    ) parsesTo abilities(
        constellation(untilEndOfTurn(target("creature"), Mechanic.MustBeBlocked), targets = listOf(targetCreature)),
    )

    // CR 115.1d, 404.1: the player is the target, not the cards
    @Test
    fun envoyOfTheDimGate() = card(
        name = "Envoy of the Dim Gate",
        cost = "{3}{B}",
        type = "Enchantment Creature — Zombie",
        pt = "2/2",
        text = "Constellation — Whenever this creature or another enchantment you control enters, exile target player's graveyard.",
    ) parsesTo abilities(
        constellation(
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), Zone.Exile),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 611.2c, 109.5: every opponent's creatures
    @Test
    fun nightfallColossus() = card(
        name = "Nightfall Colossus",
        cost = "{4}{B}",
        type = "Enchantment Creature — Giant",
        pt = "4/6",
        text = "Constellation — Whenever this creature or another enchantment you control enters, creatures your opponents control get -1/-1 until end of turn.",
    ) parsesTo abilities(
        constellation(pump(Objects.Each(creatureOpponentControls), -1, -1)),
    )

    // CR 702.13
    @Test
    fun lampbearerOfDread() = card(
        name = "Lampbearer of Dread",
        cost = "{4}{B}",
        type = "Enchantment Creature — Nymph",
        pt = "4/2",
        text = "Constellation — Whenever this creature or another enchantment you control enters, target creature gains intimidate until end of turn. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
    ) parsesTo abilities(
        constellation(gains(target("creature"), Keyword.Intimidate), targets = listOf(targetCreature)),
    )

    // CR 121.1
    @Test
    fun eidolonOfSeedlings() = card(
        name = "Eidolon of Seedlings",
        cost = "{2}{G}{G}",
        type = "Enchantment Creature — Spirit",
        pt = "2/2",
        text = "Constellation — Whenever this creature or another enchantment you control enters, draw a card.",
    ) parsesTo abilities(
        constellation(draw(1)),
    )

    // CR 120.1, 115.4: this creature is the source
    @Test
    fun kilnbornMaiden() = card(
        name = "Kilnborn Maiden",
        cost = "{2}{R}{R}",
        type = "Enchantment Creature — Nymph",
        pt = "4/2",
        text = "Constellation — Whenever this creature or another enchantment you control enters, this creature deals 1 damage to any target.",
    ) parsesTo abilities(
        constellation(damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 119.3
    @Test
    fun gravePorchWatcher() = card(
        name = "Grave-Porch Watcher",
        cost = "{2}{B}",
        type = "Enchantment Creature — Zombie",
        pt = "1/4",
        text = "Constellation — Whenever this creature or another enchantment you control enters, each opponent loses 1 life.",
    ) parsesTo abilities(
        constellation(loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 615.1: all damage, combat or not, whoever deals it
    @Test
    fun reapfieldGuardians() = card(
        name = "Reapfield Guardians",
        cost = "{2}{W}",
        type = "Enchantment Creature — Nymph",
        pt = "2/3",
        text = "Constellation — Whenever this creature or another enchantment you control enters, prevent all damage that would be dealt to target creature this turn.",
    ) parsesTo abilities(
        constellation(
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
                RecipientFilter(objects = ObjectFilter.Is(target("creature")))))), affects = null, duration = Duration.EndOfTurn)),
            targets = listOf(targetCreature),
        ),
    )

    // CR 611.2c, 702.19
    @Test
    fun lowlyHumbler() = card(
        name = "Lowly Humbler",
        cost = "{4}{G}{G}",
        type = "Enchantment Creature — Elemental",
        pt = "5/5",
        text = "Constellation — Whenever this creature or another enchantment you control enters, creatures you control gain trample until end of turn.",
    ) parsesTo abilities(
        constellation(gains(Objects.Each(creatureYouControl), Keyword.Trample)),
    )

    // CR 611.2a
    @Test
    fun acornheartMaidens() = card(
        name = "Acornheart Maidens",
        cost = "{2}{G}",
        type = "Enchantment Creature — Nymph Dryad",
        pt = "2/3",
        text = "Constellation — Whenever this creature or another enchantment you control enters, target creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        constellation(pump(target("creature"), 1, 1), targets = listOf(targetCreature)),
    )

    // CR 603.7a, 400.7: the card exiled returns at the next end step, whoever's turn it is
    @Test
    fun skyknot() = card(
        name = "Skyknot",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = "Constellation — Whenever this enchantment or another enchantment you control enters, exile target nonenchantment permanent. Return that card to the battlefield under its owner's control at the beginning of the next end step.",
    ) parsesTo abilities(
        constellation(
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            delayed(nextEndStep, move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")))),
            targets = listOf(slot("permanent", and(not(enchantment), permanentFilter))),
        ),
    )

    // CR 608.2h: X is counted once, as the ability resolves (the amounts of an apply effect are fixed when it is made)
    @Test
    fun vigorOfTheDeparted() = card(
        name = "Vigor of the Departed",
        cost = "{1}{G}",
        type = "Enchantment",
        text = "Constellation — Whenever this enchantment or another enchantment you control enters, target creature gets +X/+X until end of turn, where X is the number of creature cards in your graveyard.",
    ) parsesTo abilities(
        constellation(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(inYourGraveyard(creature)), count(inYourGraveyard(creature)))),
            targets = listOf(targetCreature),
        ),
    )

    // CR 701.17
    @Test
    fun devourerInTheTides() = card(
        name = "Devourer in the Tides",
        cost = "{4}{U}",
        type = "Enchantment Creature — Elemental",
        pt = "2/6",
        text = "Constellation — Whenever this creature or another enchantment you control enters, target player mills two cards.",
    ) parsesTo abilities(
        constellation(mill(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 701.9b, 101.4: each opponent chooses
    @Test
    fun mindcoilLamia() = card(
        name = "Mindcoil Lamia",
        cost = "{4}{B}{B}",
        type = "Enchantment Creature — Lamia",
        pt = "5/3",
        text = "Constellation — Whenever this creature or another enchantment you control enters, each opponent discards a card.",
    ) parsesTo abilities(
        constellation(discard(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 119.3, 119.4
    @Test
    fun netherpathMoneyer() = card(
        name = "Netherpath Moneyer",
        cost = "{W}{B}",
        type = "Enchantment Creature — Human Cleric",
        pt = "2/2",
        text = """
            Constellation — Whenever this creature or another enchantment you control enters, you gain 1 life.
            {W}{B}, Pay 1 life: Each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        constellation(gainLife(1)),
        activated(cost(mana("{W}{B}"), CostPart.PayLife(n(1))), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 509.1b
    @Test
    fun rapidwaterMaidens() = card(
        name = "Rapidwater Maidens",
        cost = "{3}{U}{U}",
        type = "Enchantment Creature — Nymph",
        pt = "4/4",
        text = "Constellation — Whenever this creature or another enchantment you control enters, target creature can't be blocked this turn.",
    ) parsesTo abilities(
        constellation(untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(targetCreature)),
    )
}
