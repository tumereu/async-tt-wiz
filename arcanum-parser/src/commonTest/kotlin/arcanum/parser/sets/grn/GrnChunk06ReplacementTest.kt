package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class GrnChunk06ReplacementTest {
    private val selfEnters = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    private val x: Value = Value.Announced("X")
    private val anyColorMana = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))

    /** "As this land enters, you may pay 2 life. If you don't, it enters tapped." (CR 614.1c, 614.12) */
    private val payTwoLifeOrTapped = static(Mechanic.Replacement(selfEnters, modify = listOf(Modification.AsEnters(listOf(
        Step.Pay(cost = Cost(listOf(CostPart.PayLife(n(2)))), payer = Players.You, bind = "paid"),
        Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.Modify(Modification.EntersTapped))),
    )))))

    /** A Guildgate: enters tapped (CR 614.1c), taps for either of two colors (CR 106.1). */
    private fun gate(name: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    /** A shock land: its basic land types give its mana (CR 305.6); the reminder text is no ability. */
    private fun shockLand(name: String, types: String, a: String, b: String) = card(
        name = name,
        cost = null,
        type = "Land — $types",
        text = """
            ({T}: Add {$a} or {$b}.)
            As this land enters, you may pay 2 life. If you don't, it enters tapped.
        """,
    ) parsesTo abilities(payTwoLifeOrTapped)

    // CR 614.1c, 106.1
    @Test
    fun borosGuildgate() = gate("Sunforge Gate", "R", "W")

    // CR 614.1c, 106.1
    @Test
    fun dimirGuildgate() = gate("Shadowveil Gate", "U", "B")

    // CR 614.1c, 106.1
    @Test
    fun golgariGuildgate() = gate("Rotbloom Gate", "B", "G")

    // CR 614.1c, 106.1
    @Test
    fun izzetGuildgate() = gate("Sparkcoil Gate", "U", "R")

    // CR 614.1c, 106.1
    @Test
    fun selesnyaGuildgate() = gate("Grovechant Gate", "G", "W")

    // CR 614.1c, 614.12, 305.6
    @Test
    fun overgrownTomb() = shockLand("Rootmire Crypt", "Swamp Forest", "B", "G")

    // CR 614.1c, 614.12, 305.6
    @Test
    fun sacredFoundry() = shockLand("Hallowed Kiln", "Mountain Plains", "R", "W")

    // CR 614.1c, 614.12, 305.6
    @Test
    fun steamVents() = shockLand("Scalding Rift", "Island Mountain", "U", "R")

    // CR 614.1c, 614.12, 305.6
    @Test
    fun templeGarden() = shockLand("Shrine Meadow", "Forest Plains", "G", "W")

    // CR 614.1c, 614.12, 305.6
    @Test
    fun wateryGrave() = shockLand("Drowned Ossuary", "Island Swamp", "U", "B")

    // CR 614.1c; 603.6a, 118.12: sacrificed unless {1} is paid as the trigger resolves; CR 106.1: any one color
    @Test
    fun gatewayPlaza() = card(
        name = "Crossroads Market Gate",
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            When this land enters, sacrifice it unless you pay {1}.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf,
            Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You))))),
        anyColorMana,
    )

    // CR 614.1c, 601.2h: a counter per color of mana spent; CR 107.3a, 602.2b: X announced, then paid in mana and in counters;
    // CR 113.6m: the return works from the graveyard
    @Test
    fun chamberSentry() = card(
        name = "Vaultkeeper Construct",
        cost = "{X}",
        type = "Artifact Creature — Construct",
        pt = "0/0",
        text = """
            This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
            {X}, {T}, Remove X +1/+1 counters from this creature: It deals X damage to any target.
            {W}{U}{B}{R}{G}: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, Value.ManaSpent(distinctColors = true, of = Objects.Self)),
        Ability.Activated(
            cost(mana("{X}"), tap, CostPart.RemoveCounters(p1p1, x, from = CostObjects.Self)),
            Instructions(targets = listOf(anyTarget), steps = listOf(damage(x, toAny)), announced = listOf("X")),
            anyTime,
        ),
        activated(manaCost("{W}{U}{B}{R}{G}"), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 614.1a, 111.1: each creature token is replaced by a 4/4 Angel
    @Test
    fun divineVisitation() = card(
        name = "Choir of Descent",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = "If one or more creature tokens would be created under your control, that many 4/4 white Angel creature tokens with flying and vigilance are created instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CreateToken(and(creature, you)),
            modify = listOf(Modification.CreateInstead(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying, Keyword.Vigilance)))))),
    )

    // CR 702.9 (flying); CR 614.1c: the Gates you control are counted as it enters
    @Test
    fun gatekeeperGargoyle() = card(
        name = "Portal Gargoyle",
        cost = "{6}",
        type = "Artifact Creature — Gargoyle",
        pt = "3/3",
        text = """
            Flying
            This creature enters with a +1/+1 counter on it for each Gate you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        entersWith(p1p1, count(and(sub("Gate"), you))),
    )

    // CR 702.19 (trample); CR 614.1c: three counters as it enters; CR 105.2c, 603.2: a multicolored spell cast adds one
    @Test
    fun rampagingMonument() = card(
        name = "Stampeding Effigy",
        cost = "{4}",
        type = "Artifact Creature — Cleric",
        pt = "0/0",
        text = """
            Trample
            This creature enters with three +1/+1 counters on it.
            Whenever you cast a multicolored spell, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        entersWith(p1p1, n(3)),
        triggered(youCast(ObjectFilter.Multicolored), counters(Objects.Self)),
    )
}
