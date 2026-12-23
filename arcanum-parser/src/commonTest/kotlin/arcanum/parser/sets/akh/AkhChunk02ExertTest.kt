package arcanum.parser.sets.akh

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordActionKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 02: exert. Invented names, the real cards' oracle text. */
class AkhChunk02ExertTest {
    /** "this creature has been exerted this turn" (CR 701.43a: by whoever exerted it). */
    private val exertedThisTurn = Condition.ObjectMatches(Objects.Self,
        ObjectFilter.ThisTurn(EventPattern.KeywordActionDone(KeywordActionKind.Exert, objects = ObjectFilter.Is(Objects.Self))))

    // CR 701.43b: a permanent can be exerted again in a turn, but this one's static ability works only while it hasn't been, so the optional
    // cost to attack is offered only then (CR 508.1g); CR 603.12, 607.2h: its "when you do" untaps your other creatures (not this one) and
    // adds a combat phase right after this one (CR 500.8)
    @Test
    fun festivalWarcaller() = card(
        name = "Festival Warcaller",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "4/1",
        text = "If this creature hasn't been exerted this turn, you may exert it as it attacks. When you do, untap all other creatures you control " +
            "and after this phase, there is an additional combat phase. (An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(
            untapIt(Objects.Each(and(another, creatureYouControl))),
            doing(Effect.ExtraCombat()),
            condition = Condition.Not(exertedThisTurn),
        ),
    )

    // akh batch check (chunks 01-03), Hellkite Charger's wording: "If you do" covers the untap and the added combat phase alike, so an
    // unpaid {5}{R}{R} adds no combat phase (CR 118.12, 608.2c, 500.8); the "… and after this phase" rule read the whole text as one
    // instruction, the pay and its "If you do, untap …" before the combat phase added unconditionally
    @Test
    fun emberkiteCharger() = card(
        name = "Emberkite Charger",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "5/5",
        text = """
            Flying, haste
            Whenever this creature attacks, you may pay {5}{R}{R}. If you do, untap all attacking creatures and after this phase, there is an additional combat phase.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(
            attacksSelf,
            Step.Pay(manaCost("{5}{R}{R}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(untapIt(Objects.Each(and(attacking, creature))), doing(Effect.ExtraCombat()))),
        ),
    )

    // CR 701.43d, 603.12, 607.2h: "When you do" is a triggered ability linked to the optional cost, put on the Stack once the cost is paid
    // (audit: a false alarm, the engine scenario responds to it); "other" spares this creature
    @Test
    fun sheafCropChampion() = card(
        name = "Sheaf-Crop Champion",
        cost = "{2}{G}{W}",
        type = "Creature — Human Warrior",
        pt = "4/4",
        text = "You may exert this creature as it attacks. When you do, untap all other creatures you control. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(untapIt(Objects.Each(and(another, creatureYouControl)))),
    )

    // CR 702.10b: haste lets it attack the turn it comes under your control; CR 603.12: the reflexive trigger's own target; CR 509.1b
    @Test
    fun sheafCropRammer() = card(
        name = "Sheaf-Crop Rammer",
        cost = "{2}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "3/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            You may exert this creature as it attacks. When you do, target creature can't block this turn. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        exertsAsItAttacks(
            untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.43a: exerting as it attacks is exerting, so "whenever you exert a creature" sees it; CR 118.12: "you may discard a card. If you do"
    @Test
    fun duneFieldScavenger() = card(
        name = "Dune Field Scavenger",
        cost = "{1}{R}",
        type = "Creature — Jackal Rogue",
        pt = "2/2",
        text = """
            You may exert this creature as it attacks. (It won't untap during your next untap step.)
            Whenever you exert a creature, you may discard a card. If you do, draw a card.
        """,
    ) parsesTo abilities(
        exertsAsItAttacks(),
        triggered(
            youExertACreature,
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(1))),
        ),
    )

    // CR 701.43d, 603.12; CR 702.2b: deathtouch until end of turn
    @Test
    fun sourbladeWarrior() = card(
        name = "Sourblade Warrior",
        cost = "{1}{G}",
        type = "Creature — Jackal Warrior",
        pt = "2/2",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+0 and gains deathtouch until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 1, 0, has(Keyword.Deathtouch))),
    )

    // CR 701.43d, 603.12; CR 608.2d: "you may put a creature card" is a choice of none or one as it resolves; CR 508.4 doesn't apply: it
    // isn't put onto the battlefield attacking
    @Test
    fun championOfTheAspGod() = card(
        name = "Champion of the Asp God",
        cost = "{3}{G}",
        type = "Creature — Jackal Warrior",
        pt = "3/3",
        text = "You may exert this creature as it attacks. When you do, you may put a creature card from your hand onto the battlefield. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(
            Step.Choose(
                choice = Choice.Objects(filter = and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), min = n(0), max = n(1)),
                bind = "chosen",
                chooser = Players.You,
            ),
            move(Objects.Bound("chosen"), Zone.Battlefield),
        ),
    )

    // CR 701.43d, 603.12; CR 202.3: the card's mana value limits the target
    @Test
    fun faithfulCropMate() = card(
        name = "Faithful Crop-Mate",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = "You may exert this creature as it attacks. When you do, return target creature card with mana value 2 or less from your " +
            "graveyard to the battlefield. (An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(
            move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2)))),
        ),
    )

    // CR 701.43d, 603.12, 607.2h: the bonus comes from the linked triggered ability on the Stack (audit: a false alarm, the engine scenario
    // sees it before and after it resolves); CR 702.111b: menace
    @Test
    fun cinderhornMinotaur() = card(
        name = "Cinderhorn Minotaur",
        cost = "{3}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "4/3",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+1 and gains menace until end of turn. " +
            "(An exerted creature won't untap during your next untap step. A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 1, 1, has(Keyword.Menace))),
    )

    // CR 701.43d, 603.12; CR 702.15b: lifelink until end of turn
    @Test
    fun honorBoundInitiate() = card(
        name = "Honor-Bound Initiate",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+3 and gains lifelink until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 1, 3, has(Keyword.Lifelink))),
    )

    // CR 702.10b: haste; CR 603.12, 115.1: the target is a non-Dragon creature of any opponent, not only the defending player; "it" deals the
    // damage: this creature
    @Test
    fun gloryflameWyrm() = card(
        name = "Gloryflame Wyrm",
        cost = "{3}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying, haste
            You may exert this creature as it attacks. When you do, it deals 4 damage to target non-Dragon creature an opponent controls. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        exertsAsItAttacks(
            damage(4, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(not(sub("Dragon")), creature, opponents))),
        ),
    )

    // CR 701.43d, 603.12; CR 702.9b: flying until end of turn, gained before blockers are declared
    @Test
    fun breezeStrider() = card(
        name = "Breeze Strider",
        cost = "{1}{W}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+1 and gains flying until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 1, 1, has(Keyword.Flying))),
    )

    // CR 701.43d, 603.12, 613.4c
    @Test
    fun cowledBrawler() = card(
        name = "Cowled Brawler",
        cost = "{2}{G}",
        type = "Creature — Snake Warrior",
        pt = "3/2",
        text = "You may exert this creature as it attacks. When you do, it gets +2/+2 until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 2, 2)),
    )

    // CR 702.19b: trample; CR 701.43d, 603.12, 613.4c
    @Test
    fun reedCropEntangler() = card(
        name = "Reed-Crop Entangler",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            You may exert this creature as it attacks. When you do, it gets +1/+2 until end of turn. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        exertsAsItAttacks(pump(Objects.Self, 1, 2)),
    )

    // CR 701.43d, 603.12; CR 702.7b: first strike gained before combat damage
    @Test
    fun rushCropSpearmaster() = card(
        name = "Rush-Crop Spearmaster",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "3/1",
        text = "You may exert this creature as it attacks. When you do, it gets +1/+0 and gains first strike until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(pump(Objects.Self, 1, 0, has(Keyword.FirstStrike))),
    )

    // CR 701.43d, 603.12; CR 611.2c: the creatures you control as it resolves get +1/+1
    @Test
    fun wingCropElite() = card(
        name = "Wing-Crop Elite",
        cost = "{3}{W}",
        type = "Creature — Bird Warrior",
        pt = "2/2",
        text = """
            Flying
            You may exert this creature as it attacks. When you do, creatures you control get +1/+1 until end of turn. (An exerted creature won't untap during your next untap step.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        exertsAsItAttacks(pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 701.43a: each creature you exert is one event, so exerting two triggers it twice (CR 603.2); CR 611.2c
    @Test
    fun truecrestTwins() = card(
        name = "Truecrest Twins",
        cost = "{4}{R}",
        type = "Creature — Jackal Warrior",
        pt = "4/4",
        text = """
            You may exert this creature as it attacks. (It won't untap during your next untap step.)
            Whenever you exert a creature, creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        exertsAsItAttacks(),
        triggered(youExertACreature, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // CR 701.43d, 603.12; CR 121.1
    @Test
    fun wakefulNaga() = card(
        name = "Wakeful Naga",
        cost = "{2}{G}",
        type = "Creature — Snake Wizard",
        pt = "2/2",
        text = "You may exert this creature as it attacks. When you do, draw a card. (An exerted creature won't untap during your next untap step.)",
    ) parsesTo abilities(
        exertsAsItAttacks(draw(1)),
    )
}
