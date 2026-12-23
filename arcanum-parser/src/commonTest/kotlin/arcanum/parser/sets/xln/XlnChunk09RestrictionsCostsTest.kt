package arcanum.parser.sets.xln

import arcanum.api.CostChange
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.api.Each
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 09: mana abilities that share the land's {T} (CR 605.1a, 602.2), an additional sacrifice cost (CR 601.2b), blocking and attacking
 * restrictions (CR 509.1a-c, 508.1c-d), "can't be blocked" (CR 509.1b), "can't be countered" (CR 101.2), "can't gain life" (CR 119.7) and
 * cost reductions (CR 601.2f). */
class XlnChunk09RestrictionsCostsTest {
    private val less1 = CostChange.Less(ManaCost.parse("{1}")!!, n(1))
    private val anotherPirate = Condition.Exists(and(another, sub("Pirate"), you), atLeast = 1)

    // CR 605.1a: both are activated abilities paid with {T}; CR 701.23a, 110.2a: each player puts the land they found onto the battlefield
    // under their own control (audit "names no controller": a false alarm, the Move's controller defaults to the player who puts it there,
    // played with three players in MidChunk10PayAnyNumberSearchesScenariosTest.eachPlayerSearchesForABasicLand)
    @Test
    fun plainOfRuination() = card(
        name = "Plain of Ruination",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice this land: Destroy target nonbasic land an opponent controls. Each player searches their library for a basic land card, puts it onto the battlefield, then shuffles.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            destroy(target("land")),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
                doing(Effect.Search(Players.Bound("player"), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.Bound("player"))),
                move(Objects.Bound("found"), Zone.Battlefield),
                doing(Effect.Shuffle(Players.Bound("player")))), together = true),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land, opponents)))),
    )

    // CR 605.1a, 106.1b: one mana of a colour chosen as it resolves
    @Test
    fun unchartedStrand() = card(
        name = "Uncharted Strand",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap), add(ManaKind.Choose(n(1)))),
    )

    // CR 601.2b, 601.2h: the sacrifice is an additional cost paid while casting
    @Test
    fun dearlyBoughtHaul() = card(
        name = "Dearly Bought Haul",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice an artifact or creature.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(or(artifact, creature))))),
        spell(draw(2)),
    )

    // CR 509.1a: one additional creature to block
    @Test
    fun spineLashedCeratops() = card(
        name = "Spine-Lashed Ceratops",
        cost = "{4}{G}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = "This creature can block an additional creature each combat.",
    ) parsesTo abilities(
        static(Mechanic.CanBlockAdditional(1)),
    )

    // CR 509.1b: blocking only flyers; CR 603.4: the Pirate is checked as it triggers and resolves; CR 115.1, 601.2c: up to two targets
    @Test
    fun mistcallerSiren() = card(
        name = "Mistcaller Siren",
        cost = "{2}{U}{U}",
        type = "Creature — Siren Pirate",
        pt = "3/3",
        text = """
            Flash
            Flying
            This creature can block only creatures with flying.
            When this creature enters, if you control another Pirate, tap up to two target nonland permanents.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),
        triggered(entersSelf, tapIt(target("permanents")), targets = listOf(slot("permanents", and(nonland, permanentFilter), min = 0, max = 2)),
            interveningIf = anotherPirate),
    )

    // CR 508.1c: a restriction checked as attackers are declared
    @Test
    fun forlornCastaways() = card(
        name = "Forlorn Castaways",
        cost = "{1}{B}",
        type = "Creature — Human Pirate",
        pt = "2/3",
        text = "This creature can't attack unless you control an artifact.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(artifact, you), atLeast = 1))),
    )

    // CR 508.1c, 509.1b: it attacks or blocks only beside another creature
    @Test
    fun pairedHorncrest() = card(
        name = "Paired Horncrest",
        cost = "{3}{R}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = "This creature can't attack or block alone.",
    ) parsesTo abilities(
        static(Mechanic.CantAttackAlone, Mechanic.CantBlockAlone),
    )

    // CR 509.1b, 122.1: only your creatures with a +1/+1 counter, judged continuously (CR 611.3a)
    @Test
    fun heraldOfHiddenTides() = card(
        name = "Herald of Hidden Tides",
        cost = "{3}{U}",
        type = "Creature — Merfolk Warrior",
        pt = "2/3",
        text = "Creatures you control with +1/+1 counters on them can't be blocked.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked, affects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, atLeast = 1)))),
    )

    // CR 509.1b; CR 603.2: another Merfolk you control entering, CR 611.2a
    @Test
    fun brookSneak() = card(
        name = "Brook Sneak",
        cost = "{1}{U}",
        type = "Creature — Merfolk Warrior",
        pt = "1/1",
        text = """
            This creature can't be blocked.
            Whenever another Merfolk you control enters, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
        triggered(enters(and(another, sub("Merfolk"), you)), pump(Objects.Self, 1, 1)),
    )

    // CR 509.1b; CR 608.2d: the creature is chosen as the trigger resolves, it may be this one
    @Test
    fun tideSculptor() = card(
        name = "Tide Sculptor",
        cost = "{3}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "3/2",
        text = """
            This creature can't be blocked.
            When this creature enters, return a creature you control to its owner's hand.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
        triggered(entersSelf,
            Step.Choose(choice = arcanum.api.Choice.Objects(and(creature, you), min = n(1), max = n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 101.2: a counter effect can't counter it; CR 702.19a, 702.11a
    @Test
    fun ravagerTyrant() = card(
        name = "Ravager Tyrant",
        cost = "{4}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "7/6",
        text = """
            This spell can't be countered.
            Trample, hexproof
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Trample,
        Keyword.Hexproof,
    )

    // CR 509.1a; CR 611.3a: menace only while you control another Pirate (CR 702.111a)
    @Test
    fun hotheadedBrute() = card(
        name = "Hotheaded Brute",
        cost = "{2}{R}",
        type = "Creature — Orc Pirate",
        pt = "3/3",
        text = """
            This creature can't block.
            This creature has menace as long as you control another Pirate.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        static(has(Keyword.Menace), condition = anotherPirate),
    )

    // CR 119.7: no player gains life; CR 603.2: any other creature entering, its controller is dealt the damage (CR 110.2)
    @Test
    fun ragingFerocidon() = card(
        name = "Raging Ferocidon",
        cost = "{2}{R}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Menace
            Players can't gain life.
            Whenever another creature enters, this creature deals 1 damage to that creature's controller.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        playerStatic(Mechanic.CantGainLife, players = Players.Each(PlayerFilter.Any)),
        triggered(enters(and(another, creature)), damage(1, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.After))))),
    )

    // CR 601.2f: your Dinosaur spells only, the generic part
    @Test
    fun kinjallisSummoner() = card(
        name = "Kinjalli's Summoner",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "0/3",
        text = "Dinosaur spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Dinosaur"), spellFilter, you), less1)),
    )

    // CR 601.2f, 118.7: a reduction of its own cost if you control a Pirate as it's cast; CR 118.12: counter unless its controller pays {4}
    @Test
    fun spottersDispersal() = card(
        name = "Spotter's Dispersal",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            This spell costs {1} less to cast if you control a Pirate.
            Counter target spell unless its controller pays {4}.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), less1), condition = Condition.Exists(and(sub("Pirate"), you), atLeast = 1)),
        spell(Step.Pay(manaCost("{4}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 601.2f; CR 602.1, 702.10a: haste for a target Dinosaur
    @Test
    fun otepecBeastmaster() = card(
        name = "Otepec Beastmaster",
        cost = "{1}{R}",
        type = "Creature — Human Shaman",
        pt = "1/2",
        text = """
            Dinosaur spells you cast cost {1} less to cast.
            {T}: Target Dinosaur gains haste until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Dinosaur"), spellFilter, you), less1)),
        activated(cost(tap), gains(target("Dinosaur"), Keyword.Haste), targets = listOf(slot("Dinosaur", sub("Dinosaur")))),
    )
}
