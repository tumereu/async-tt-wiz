package arcanum.parser.sets.ogw

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 06: the cohort cards (an ability word, CR 207.2c, on "{T}, Tap an untapped Ally you control"), three Auras (one with surge, CR
 * 702.117), the two Embodiments that make lands into creatures (landfall) and two prowess creatures (CR 702.108).
 *
 * The cohort cost names only the kind of permanent, an Ally: tapping as a cost is always of the payer's own untapped permanents
 * (CostPart.TapObjects; CR 118.3, 701.26a), as OgwChunk06CohortLandfallAurasScenariosTest plays (audit unsure on all nine: false alarm).
 */
class OgwChunk06CohortLandfallAurasTest {
    /** "Cohort — {T}, Tap an untapped Ally you control: …" */
    private fun cohort(vararg steps: Step, targets: List<TargetSlot> = emptyList()): Ability =
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(sub("Ally"), count = n(1)))), *steps, targets = targets)
            .copy(abilityWord = "Cohort")

    /** "Landfall — Whenever a land you control enters, you may have target land you control become a 3/3 Elemental creature with haste until
     * end of turn. It's still a land." (CR 205.1b: it keeps its types) */
    private val landfallAnimatesALand: Ability = triggered(landfall,
        Step.May(listOf(untilEndOfTurn(target("land"),
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
            Mechanic.SetPowerToughness(n(3), n(3)),
            has(Keyword.Haste))), player = Players.You),
        targets = listOf(slot("land", and(land, you))), abilityWord = "Landfall")

    // ---- Cohort (CR 207.2c, 602.1a)

    // CR 118.12: a mandatory discard; the draw only if a card was discarded
    @Test
    fun akoumFlameseeker() = card(
        name = "Cinderpath Seeker",
        cost = "{2}{R}",
        type = "Creature — Human Shaman Ally",
        pt = "3/2",
        text = "Cohort — {T}, Tap an untapped Ally you control: Discard a card. If you do, draw a card.",
    ) parsesTo abilities(
        cohort(
            Step.Pay(cost(discardACard), payer = Players.You, mandatory = true, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 111.4 (the token), 110.5b (it's created tapped)
    @Test
    fun dranasChosen() = card(
        name = "Bloodchief's Elect",
        cost = "{3}{B}",
        type = "Creature — Vampire Shaman Ally",
        pt = "2/2",
        text = "Cohort — {T}, Tap an untapped Ally you control: Create a tapped 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        cohort(doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(1), Players.You, tapped = true))),
    )

    // CR 121.1, 119.3
    @Test
    fun malakirSoothsayer() = card(
        name = "Guul Draz Augur",
        cost = "{4}{B}",
        type = "Creature — Vampire Shaman Ally",
        pt = "4/4",
        text = "Cohort — {T}, Tap an untapped Ally you control: You draw a card and you lose 1 life.",
    ) parsesTo abilities(
        cohort(draw(1), loseLife(1)),
    )

    // CR 122.1a: a counter on each creature you control as it resolves, the tapped ones too
    @Test
    fun mundasVanguard() = card(
        name = "Vanguard of the Skyclave",
        cost = "{4}{W}",
        type = "Creature — Kor Knight Ally",
        pt = "3/3",
        text = "Cohort — {T}, Tap an untapped Ally you control: Put a +1/+1 counter on each creature you control.",
    ) parsesTo abilities(
        cohort(counters(Objects.Each(creatureYouControl))),
    )

    // CR 119.3
    @Test
    fun onduWarCleric() = card(
        name = "Seagate Field Cleric",
        cost = "{1}{W}",
        type = "Creature — Human Cleric Ally",
        pt = "2/2",
        text = "Cohort — {T}, Tap an untapped Ally you control: You gain 2 life.",
    ) parsesTo abilities(
        cohort(gainLife(2)),
    )

    // CR 115.1c, 701.26a: the creature tapped by the effect is a target, the Ally tapped for the cost isn't
    @Test
    fun spawnbinderMage() = card(
        name = "Netcaster Magus",
        cost = "{3}{W}",
        type = "Creature — Human Wizard Ally",
        pt = "2/4",
        text = "Cohort — {T}, Tap an untapped Ally you control: Tap target creature.",
    ) parsesTo abilities(
        cohort(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 701.20a (reveal), 401.4 (the rest to the bottom in an order you choose)
    @Test
    fun stoneforgeAcolyte() = card(
        name = "Forgehand Acolyte",
        cost = "{W}",
        type = "Creature — Kor Artificer Ally",
        pt = "1/2",
        text = "Cohort — {T}, Tap an untapped Ally you control: Look at the top four cards of your library. You may reveal an Equipment card from among them and put it into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        cohort(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(equipment, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1)))),
    )

    // CR 115.1c, 120.3: one target, an opponent or any planeswalker
    @Test
    fun zadasCommando() = card(
        name = "Tuktuk Sharpshot",
        cost = "{1}{R}",
        type = "Creature — Goblin Archer Ally",
        pt = "2/1",
        text = """
            First strike
            Cohort — {T}, Tap an untapped Ally you control: This creature deals 1 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        cohort(damage(1, Recipients(target = "opponent or planeswalker")), targets = listOf(TargetSlot("opponent or planeswalker",
            TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 115.1c, 119.3
    @Test
    fun zulaportChainmage() = card(
        name = "Hagra Chainwitch",
        cost = "{3}{B}",
        type = "Creature — Human Shaman Ally",
        pt = "4/2",
        text = "Cohort — {T}, Tap an untapped Ally you control: Target opponent loses 2 life.",
    ) parsesTo abilities(
        cohort(loseLife(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // ---- Auras (CR 303.4, 702.5a)

    // CR 702.117a (surge), 502.3
    @Test
    fun containmentMembrane() = card(
        name = "Sealing Membrane",
        cost = "{2}{U}",
        type = "Enchantment — Aura",
        text = """
            Surge {U} (You may cast this spell for its surge cost if you or a teammate has cast another spell this turn.)
            Enchant creature
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        Keyword.Surge(manaCost("{U}")),
        enchant(creature),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 613.4c, 702.20b, 509.1a
    @Test
    fun ionasBlessing() = card(
        name = "Archangel's Favor",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2, has vigilance, and can block an additional creature each combat.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Vigilance), Mechanic.CanBlockAdditional(1), affects = enchanted),
    )

    // CR 613.4c, 702.111b
    @Test
    fun untamedHunger() = card(
        name = "Ravening Hunger",
        cost = "{2}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+1 and has menace. (It can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), has(Keyword.Menace), affects = enchanted),
    )

    // ---- Landfall (CR 207.2c, 603.6a)

    // CR 604.1: whatever land creatures you control now; CR 608.2d ("you may have": chosen as it resolves), 205.1b
    @Test
    fun embodimentOfFury() = card(
        name = "Embodiment of Embers",
        cost = "{3}{R}",
        type = "Creature — Elemental",
        pt = "4/3",
        text = """
            Trample
            Land creatures you control have trample.
            Landfall — Whenever a land you control enters, you may have target land you control become a 3/3 Elemental creature with haste until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(land, creature, you))),
        landfallAnimatesALand,
    )

    // CR 604.1, 608.2d, 205.1b
    @Test
    fun embodimentOfInsight() = card(
        name = "Embodiment of Roots",
        cost = "{4}{G}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = """
            Vigilance
            Land creatures you control have vigilance.
            Landfall — Whenever a land you control enters, you may have target land you control become a 3/3 Elemental creature with haste until end of turn. It's still a land.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(has(Keyword.Vigilance), affects = Objects.Each(and(land, creature, you))),
        landfallAnimatesALand,
    )

    // ---- Prowess (CR 702.108a)

    // CR 702.9a, 702.10a, 702.108a
    @Test
    fun stormchaserMage() = card(
        name = "Galeborne Mage",
        cost = "{U}{R}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            Flying, haste
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Haste, Keyword.Prowess)

    // CR 702.108a
    @Test
    fun umaraEntangler() = card(
        name = "Reefknot Trickster",
        cost = "{1}{U}",
        type = "Creature — Merfolk Rogue Ally",
        pt = "2/1",
        text = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)",
    ) parsesTo abilities(Keyword.Prowess)
}
