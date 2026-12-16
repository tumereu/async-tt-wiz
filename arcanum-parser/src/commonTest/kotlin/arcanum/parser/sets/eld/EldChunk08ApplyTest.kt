package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 08: more until-end-of-turn pumps and grants (Knights, attackers, blockers, the second draw), "can't be blocked", a conditional
 * attack-trigger tap, a planeswalker with three effects, two Adventure cards and a named-card search. */
class EldChunk08ApplyTest {
    // CR 702.10 (haste), 509.1b (can't be blocked except by creatures with haste), 602.2, 119.1 (gain life)
    @Test
    fun gingerloafBrute() = card(
        name = "Gingerloaf Brute",
        cost = "{1}",
        type = "Artifact Creature — Food Golem",
        pt = "1/1",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            {1}: This creature can't be blocked this turn except by creatures with haste.
            {2}, {T}, Sacrifice this creature: You gain 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(mana("{1}")), untilEndOfTurn(Objects.Self, Mechanic.CanBeBlockedOnlyBy(kw(Keyword.Haste.kind)))),
        activated(cost(mana("{2}"), tap, sacrificeSelf), gainLife(3)),
    )

    // CR 702.2 (deathtouch), 611.2c
    @Test
    fun thornLash() = card(
        name = "Briar Lash",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets +2/+1 and gains deathtouch until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 1, has(Keyword.Deathtouch)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.9a (flying), 602.2, 611.2c
    @Test
    fun stoneGargoyle() = card(
        name = "Hollowstone Gargoyle",
        cost = "{1}",
        type = "Artifact Creature — Gargoyle",
        pt = "0/3",
        text = "{4}: This creature gets +2/+0 and gains flying until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{4}")), pump(Objects.Self, 2, 0, has(Keyword.Flying))),
    )

    // CR 509.1b (can't be blocked), 508.2, 205.3m (a non-Human creature), 611.2c
    @Test
    fun riverTurtle() = card(
        name = "Brookford River Turtle",
        cost = "{3}{U}",
        type = "Creature — Turtle",
        pt = "1/5",
        text = "Whenever this creature attacks, another target attacking non-Human creature can't be blocked this turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", and(another, attacking, not(sub("Human")), creature)))),
    )

    // CR 716.2 (Adventure), 111.1 (tokens), 205.3m, 611.2c
    @Test
    fun oakwoodRanger() = cardFaces(Layout.Adventure,
        card(name = "Oakwood Warden", cost = "{G/W}{G/W}{G/W}{G/W}", type = "Creature — Elf Knight Ranger", pt = "2/2",
            text = "{T}: Creatures you control get +1/+1 until end of turn.",
        ) to abilities(
            activated(cost(tap), pump(Objects.Each(creatureYouControl), 1, 1)),
        ),
        card(name = "Call Them Home", cost = "{G/W}{G/W}{G/W}{G/W}", type = "Sorcery — Adventure",
            text = "Create two 1/1 white Human creature tokens. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(create(creatureToken("Human", listOf(Color.White), 1, 1), n(2))),
        ),
    )

    // CR 508.2, 205.3m (Knight), 702.110 (menace), 611.2c
    @Test
    fun ogreWanderer() = card(
        name = "Ogre Wanderer",
        cost = "{3}{R}",
        type = "Creature — Ogre Knight",
        pt = "3/4",
        text = "Whenever this creature attacks, another target attacking Knight gains menace until end of turn. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        triggered(attacksSelf, gains(target("Knight"), Keyword.Menace),
            targets = listOf(slot("Knight", and(another, attacking, sub("Knight"))))),
    )

    // CR 701.23 (search), 701.20 (reveal), 701.24a (shuffle only if the library was searched), 613.4b (base power and toughness), 611.2c
    @Test
    fun trickstersFeast() = card(
        name = "Trickster's Feast",
        cost = "{3}{G}{U}",
        type = "Instant",
        text = "Creatures you control have base power and toughness 3/3 until end of turn. You may search your library and/or graveyard for a card named Oko, the Trickster, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.SetPowerToughness(n(3), n(3))),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Oko, the Trickster"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You),
        ),
    )

    // CR 508.2, 701.26a-b (tap), 702.19a (trample), 205.3m, 608.2c ("if you do")
    @Test
    fun redcapMarauders() = card(
        name = "Redcap Marauders",
        cost = "{2}{R}",
        type = "Creature — Goblin Warrior",
        pt = "3/2",
        text = "Whenever this creature attacks, you may tap an untapped non-Human creature you control. If you do, this creature gets +1/+1 and gains trample until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost(CostPart.TapObjects(CostObjects.Choose(and(not(sub("Human")), creature), count = n(1)))), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(Objects.Self, 1, 1, has(Keyword.Trample)))),
    )

    // CR 702.15a (lifelink), 702.12 (indestructible), 107.4e (hybrid), 602.2, 611.2c
    @Test
    fun steadfastRider() = card(
        name = "Steadfast Rider",
        cost = "{W/B}{W/B}{W/B}{W/B}",
        type = "Creature — Human Knight",
        pt = "4/2",
        text = """
            {W/B}{W/B}: This creature gains lifelink until end of turn.
            {W/B}{W/B}{W/B}: This creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{W/B}{W/B}")), gains(Objects.Self, Keyword.Lifelink)),
        activated(cost(mana("{W/B}{W/B}{W/B}")), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 509.1 (blocking creatures), 611.2c
    @Test
    fun rightfulStand() = card(
        name = "Rightful Stand",
        cost = "{W}",
        type = "Instant",
        text = "Target blocking creature gets +7/+7 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 7, 7), targets = listOf(slot("creature", and(ObjectFilter.HasStatus(Status.Blocking), creature)))),
    )

    // CR 702.3a (defender), 508.1c (attacking as though it didn't have defender), 613.4c, 702.19a, 611.2c
    @Test
    fun roamingBastion() = card(
        name = "Roaming Bastion",
        cost = "{7}",
        type = "Artifact Creature — Wall",
        pt = "5/7",
        text = """
            Defender
            {7}: This creature gets +2/+0 and gains trample until end of turn. It can attack this turn as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{7}")),
            pump(Objects.Self, 2, 0, has(Keyword.Trample)),
            untilEndOfTurn(Objects.Self, Mechanic.CanAttackDespiteDefender)),
    )

    // CR 606.3 (loyalty abilities), 120.3 (damage), 509.1b (can't block), 701.26a (untap), 611.2c, 715 none
    @Test
    fun rowanLikeSparkmage() = card(
        name = "Ronan, Fearless Emberweaver",
        cost = "{3}{R}{R}",
        type = "Legendary Planeswalker — Ronan",
        loyalty = "5",
        text = """
            [+1]: Up to one target creature gets +3/+0 and gains first strike until end of turn.
            [−2]: Ronan deals 1 damage to each of up to two target creatures. Those creatures can't block this turn.
            [−9]: Gain control of all creatures until end of turn. Untap them. They gain haste until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(1, pump(target("creature"), 3, 0, has(Keyword.FirstStrike)), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2,
            damage(1, toObjects(target("creatures"))),
            untilEndOfTurn(target("creatures"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        loyalty(-9,
            Step.Bind(Objects.Each(creature), "them"),
            untilEndOfTurn(Objects.Bound("them"), Mechanic.ControlledBy(Players.You)),
            untapIt(Objects.Bound("them")),
            gains(Objects.Bound("them"), Keyword.Haste)),
    )

    // CR 716.2 (Adventure), 611.2c, 701.26a (untap)
    @Test
    fun silverflameSoldier() = cardFaces(Layout.Adventure,
        card(name = "Silverlance Soldier", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "2/1",
        ) to abilities(),
        card(name = "Rally Up", cost = "{2}{W}", type = "Instant — Adventure",
            text = "Target creature gets +2/+2 until end of turn. Untap it. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(pump(target("creature"), 2, 2), untapIt(target("creature")), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 603.2 (a trigger on the second card drawn in a turn), 702.9a, 611.2c
    @Test
    fun steelgazeGryphon() = card(
        name = "Steelglance Gryphon",
        cost = "{4}{U}",
        type = "Creature — Griffin",
        pt = "2/4",
        text = """
            Flying
            Whenever you draw your second card each turn, this creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(drawSecondCard, pump(Objects.Self, 2, 0)),
    )

    // CR 702.7a (first strike, with the creature's power and toughness), 508.2, 611.2c
    @Test
    fun syrLionsClaw() = card(
        name = "Syr Anwen, the Lion's Fang",
        cost = "{3}{W}{W}",
        type = "Legendary Creature — Human Knight",
        pt = "4/4",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Whenever Syr Anwen attacks, other creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(attacksSelf, pump(Objects.Each(and(another, creature, you)), 1, 1)),
    )

    // CR 508.2, 107.3 / 208.1 (X is the creature's power), 611.2c
    @Test
    fun syrHammerhand() = card(
        name = "Syr Haren, the Hammerhand",
        cost = "{G}{G}",
        type = "Legendary Creature — Human Knight",
        pt = "2/2",
        text = "Whenever Syr Haren attacks, another target attacking creature gets +X/+X until end of turn, where X is Syr Haren's power.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(Objects.Self), power(Objects.Self))),
            targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 508.2, 509.1 (attacks or blocks), 603.4 (intervening if), 205.3m, 611.2c
    @Test
    fun woodlandScout() = card(
        name = "Woodland Scout",
        cost = "{G}",
        type = "Creature — Elf Warrior",
        pt = "1/1",
        text = "Whenever this creature attacks or blocks, if you control another non-Human creature, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), attacker = ObjectFilter.Any))),
            pump(Objects.Self, 1, 1),
            interveningIf = Condition.Exists(and(another, not(sub("Human")), creature, you), 1)),
    )
}
