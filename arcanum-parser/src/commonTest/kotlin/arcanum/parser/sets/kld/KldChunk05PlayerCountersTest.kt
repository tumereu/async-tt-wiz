package arcanum.parser.sets.kld

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Kaladesh chunk 05: energy, the player counters (CR 107.14, 122.1): getting {E} on entering, attacking, casting and combat damage, and
 * paying it for costs, "you may pay … If you do" and "unless you pay".
 */
class KldChunk05PlayerCountersTest {
    private val addColorless = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!)), Players.You)))
    private val payEnergyAddAnyColor = activated(cost(tap, payEnergy(1)), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 122.1: energy counters are given to the player; CR 106.1, 107.14
    @Test
    fun sparkwellDepot() = card(
        name = "Sparkwell Depot",
        cost = null,
        type = "Land",
        text = """
            When this land enters, you get {E} (an energy counter).
            {T}: Add {C}.
            {T}, Pay {E}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersGetEnergy(1),
        addColorless,
        payEnergyAddAnyColor,
    )

    // CR 503.1a: an upkeep trigger; CR 602.5d: activate only as a sorcery
    @Test
    fun stormcurrentLeviathan() = card(
        name = "Stormcurrent Leviathan",
        cost = "{5}{U}{U}",
        type = "Creature — Leviathan",
        pt = "6/6",
        text = """
            Flying
            At the beginning of your upkeep, you get {E}{E}{E} (three energy counters).
            Pay eight {E}: Return all other creatures to their owners' hands. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), getEnergy(3)),
        activated(cost(payEnergy(8)), move(Objects.Each(and(another, creature)), Zone.Hand), rules = asSorcery),
    )

    // CR 603.2: "this creature or another creature you control enters"; CR 506.2: the defending player; CR 115.6: up to one
    @Test
    fun gustchargeRoc() = card(
        name = "Gustcharge Roc",
        cost = "{2}{W}{W}",
        type = "Creature — Bird",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature or another creature you control enters, you get {E} (an energy counter).
            Whenever this creature attacks, you may pay {E}{E}. If you do, put a +1/+1 counter on it and tap up to one target creature defending player controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(or(isSelf, and(another, creature, you))), getEnergy(1)),
        triggered(attacksSelf, *mayPayEnergy(2, counters(Objects.Self), tapIt(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self)))),
                min = 0))),
    )

    // CR 107.14: energy pays an activation cost beside {T}
    @Test
    fun coilflareRenegade() = card(
        name = "Coilflare Renegade",
        cost = "{2}{R}",
        type = "Creature — Human Rogue",
        pt = "1/2",
        text = """
            When this creature enters, you get {E}{E}{E}{E} (four energy counters).
            {T}, Pay {E}{E}: This creature deals 1 damage to target creature.
            {T}, Pay eight {E}: This creature deals 6 damage to target player or planeswalker.
        """,
    ) parsesTo abilities(
        entersGetEnergy(4),
        activated(cost(tap, payEnergy(2)), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        activated(cost(tap, payEnergy(8)), damage(6, Recipients(target = "player or planeswalker")),
            targets = listOf(TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 207.2c: landfall is an ability word; CR 111.4: the token's characteristics
    @Test
    fun shaperOfTheWildgrowth() = card(
        name = "Shaper of the Wildgrowth",
        cost = "{2}{G}",
        type = "Creature — Elf Artificer Druid",
        pt = "2/3",
        text = """
            Landfall — Whenever a land you control enters, you get {E} (an energy counter).
            Pay eight {E}: Create a 6/6 colorless Beast artifact creature token.
        """,
    ) parsesTo abilities(
        triggered(landfall, getEnergy(1), abilityWord = "Landfall"),
        activated(cost(payEnergy(8)), create(creatureToken("Beast", emptyList(), 6, 6, types = listOf(CardType.Artifact, CardType.Creature)))),
    )

    // CR 702.11: hexproof until end of turn beside a +1/+1 counter
    @Test
    fun quillbackHydra() = card(
        name = "Quillback Hydra",
        cost = "{2}{G}{G}",
        type = "Creature — Hydra",
        pt = "4/3",
        text = """
            When this creature enters, you get {E}{E}{E} (three energy counters).
            Pay {E}{E}{E}: Put a +1/+1 counter on this creature. It gains hexproof until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(3),
        activated(cost(payEnergy(3)), counters(Objects.Self), gains(Objects.Self, Keyword.Hexproof)),
    )

    // CR 118.12, 608.2c: "you may pay {E}. If you do"; CR 702.12: indestructible
    @Test
    fun envoysBulwarkguard() = card(
        name = "Envoy's Bulwarkguard",
        cost = "{3}{W}",
        type = "Creature — Dwarf Soldier",
        pt = "3/4",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}. If you do, another target attacking creature gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(1, gains(target("creature"), Keyword.Indestructible)),
            targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 603.2: a creature you control enters; CR 400.7: the returned card goes to its owner's hand
    @Test
    fun distilleryCoil() = card(
        name = "Distillery Coil",
        cost = "{2}",
        type = "Artifact",
        text = """
            Whenever a creature you control enters, you get {E} (an energy counter).
            {4}, {T}: Return target creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), getEnergy(1)),
        activated(cost(mana("{4}"), tap), move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 601.2i: a cast trigger
    @Test
    fun arcvoltSpire() = card(
        name = "Arcvolt Spire",
        cost = "{3}",
        type = "Artifact",
        text = """
            Whenever you cast an instant or sorcery spell, you get {E}{E} (two energy counters).
            {T}, Pay {E}{E}{E}{E}{E}: This artifact deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)), getEnergy(2)),
        activated(cost(tap, payEnergy(5)), damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 118.12, 608.2c; CR 702.9: flying until end of turn
    @Test
    fun driftcurrentHawk() = card(
        name = "Driftcurrent Hawk",
        cost = "{1}{W}",
        type = "Creature — Bird",
        pt = "1/2",
        text = """
            Flying
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}. If you do, another target attacking creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(1, gains(target("creature"), Keyword.Flying)),
            targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 608.2h: X (its power) is fixed as the ability resolves; CR 613.4c
    @Test
    fun staticcoilBruiser() = card(
        name = "Staticcoil Bruiser",
        cost = "{3}",
        type = "Artifact Creature — Construct",
        pt = "1/1",
        text = """
            When this creature enters, you get {E}{E}{E} (three energy counters).
            Pay {E}{E}{E}: This creature gets +X/+X until end of turn, where X is its power.
        """,
    ) parsesTo abilities(
        entersGetEnergy(3),
        activated(cost(payEnergy(3)), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(power(Objects.Self), power(Objects.Self)))),
    )

    // CR 205.3m: Artificer is a creature type; CR 118.12: "you may pay {1}. If you do"; sacrificing it is part of the cost (CR 602.2b)
    @Test
    fun ageOfTinkering() = card(
        name = "Age of Tinkering",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            Whenever an artifact or Artificer you control enters, you may pay {1}. If you do, you get {E}{E} (two energy counters).
            Pay six {E}, Sacrifice this enchantment: Draw three cards.
        """,
    ) parsesTo abilities(
        triggered(enters(and(or(artifact, sub("Artificer")), you)),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), getEnergy(2))),
        activated(cost(payEnergy(6), sacrificeSelf), draw(3)),
    )

    // CR 107.1b: any amount of energy, then that much damage
    @Test
    fun bridledThunderbolt() = card(
        name = "Bridled Thunderbolt",
        cost = "{1}{R}",
        type = "Instant",
        text = "Choose target creature. You get {E}{E}{E} (three energy counters), then you may pay any amount of {E}. Bridled Thunderbolt deals that much damage to that creature.",
    ) parsesTo abilities(
        spell(
            getEnergy(3),
            *payAnyAmountOfEnergy.toTypedArray(),
            damage(energyPaid, toObjects(target("creature"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.3b: attacking as though it didn't have defender
    @Test
    fun floodmarkHermit() = card(
        name = "Floodmark Hermit",
        cost = "{4}{U}",
        type = "Creature — Crab",
        pt = "4/4",
        text = """
            Defender
            When this creature enters, you get {E}{E}{E}{E} (four energy counters).
            Pay {E}{E}: This creature can attack this turn as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        entersGetEnergy(4),
        activated(cost(payEnergy(2)), untilEndOfTurn(Objects.Self, Mechanic.CanAttackDespiteDefender)),
    )

    // CR 701.26: tap or untap, the controller's choice as it resolves
    @Test
    fun brassgateSentry() = card(
        name = "Brassgate Sentry",
        cost = "{2}{U}",
        type = "Creature — Vedalken Soldier",
        pt = "2/3",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            {T}, Pay {E}{E}: You may tap or untap target artifact or creature.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        activated(cost(tap, payEnergy(2)),
            Step.May(listOf(Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                Step.If(Condition.Chose("tapOrUntap", "tap"), then = listOf(tapIt(target("permanent"))), otherwise = listOf(untapIt(target("permanent"))))),
                Players.You),
            targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 118.12a: "sacrifice this creature unless you pay {E}{E}"; CR 513.1a: your end step
    @Test
    fun scorchplainHellion() = card(
        name = "Scorchplain Hellion",
        cost = "{2}{R}",
        type = "Creature — Hellion",
        pt = "4/4",
        text = """
            Haste
            When this creature enters, you get {E}{E} (two energy counters).
            At the beginning of your end step, sacrifice this creature unless you pay {E}{E}.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        entersGetEnergy(2),
        triggered(yourEndStep, *unlessYouPayEnergy(2, sacrificeIt)),
    )

    // CR 510.3a: a combat damage trigger
    @Test
    fun broadtuskKitten() = card(
        name = "Broadtusk Kitten",
        cost = "{1}{G}",
        type = "Creature — Cat",
        pt = "2/2",
        text = """
            Whenever this creature deals combat damage to a player, you get {E}{E} (two energy counters).
            Pay {E}{E}: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, getEnergy(2)),
        activated(cost(payEnergy(2)), counters(Objects.Self)),
    )

    // CR 118.12, 608.2c; CR 509.1b: can't block
    @Test
    fun ironfistGatecrasher() = card(
        name = "Ironfist Gatecrasher",
        cost = "{3}{R}",
        type = "Creature — Human Warrior",
        pt = "4/2",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}. If you do, target creature can't block this turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(1, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2d: the choices are made as the ability resolves; CR 613.4c
    @Test
    fun shapeshiftMarvel() = card(
        name = "Shapeshift Marvel",
        cost = "{5}",
        type = "Artifact Creature — Construct",
        pt = "3/3",
        text = """
            When this creature enters, you get {E}{E}{E} (three energy counters).
            Pay {E}: This creature gains your choice of flying, vigilance, or lifelink until end of turn.
            Pay {E}: This creature gets +2/-2 or -2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(3),
        activated(cost(payEnergy(1)),
            Step.Choose(Choice.Option(listOf("flying", "vigilance", "lifelink")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "flying"), gains(Objects.Self, Keyword.Flying), otherwise = listOf(
                ifThen(Condition.Chose("keyword", "vigilance"), gains(Objects.Self, Keyword.Vigilance),
                    otherwise = listOf(gains(Objects.Self, Keyword.Lifelink)))))),
        activated(cost(payEnergy(1)),
            Step.Choose(Choice.Option(listOf("+2/-2", "-2/+2")), bind = "pt", chooser = Players.You),
            ifThen(Condition.Chose("pt", "+2/-2"), pump(Objects.Self, 2, -2), otherwise = listOf(pump(Objects.Self, -2, 2)))),
    )

    // CR 118.12, 608.2c; "it" is this creature
    @Test
    fun reedbankTiger() = card(
        name = "Reedbank Tiger",
        cost = "{3}{G}{G}",
        type = "Creature — Cat",
        pt = "4/4",
        text = """
            Trample
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}{E}. If you do, it gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(2, pump(Objects.Self, 2, 2))),
    )

    // CR 605.1a: a mana ability with an energy cost
    @Test
    fun acolyteOfTheLifeline() = card(
        name = "Acolyte of the Lifeline",
        cost = "{1}{G}",
        type = "Creature — Elf Druid",
        pt = "2/2",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            {T}, Pay {E}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        payEnergyAddAnyColor,
    )

    // CR 702.10: haste until end of turn
    @Test
    fun impulsivePainter() = card(
        name = "Impulsive Painter",
        cost = "{3}{R}",
        type = "Creature — Human Rogue",
        pt = "3/3",
        text = """
            When this creature enters, you get {E} (an energy counter).
            Pay {E}: Target creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(1),
        activated(cost(payEnergy(1)), gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", creature))),
    )

    // CR 118.12, 608.2c; CR 702.19: trample
    @Test
    fun sparkfistScrapper() = card(
        name = "Sparkfist Scrapper",
        cost = "{R}{G}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            Whenever this creature attacks, you may pay {E}. If you do, it gets +1/+1 and gains trample until end of turn.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        triggered(attacksSelf, *mayPayEnergy(1, pump(Objects.Self, 1, 1, has(Keyword.Trample)))),
    )

    // CR 111.4: a Thopter token with flying
    @Test
    fun spinnerProdigy() = card(
        name = "Spinner Prodigy",
        cost = "{1}{U}{R}",
        type = "Creature — Vedalken Artificer",
        pt = "2/3",
        text = """
            When this creature enters, you get {E}{E}{E} (three energy counters).
            Pay {E}{E}{E}: Create a 1/1 colorless Thopter artifact creature token with flying.
        """,
    ) parsesTo abilities(
        entersGetEnergy(3),
        activated(cost(payEnergy(3)), create(creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying),
            types = listOf(CardType.Artifact, CardType.Creature)))),
    )
}
