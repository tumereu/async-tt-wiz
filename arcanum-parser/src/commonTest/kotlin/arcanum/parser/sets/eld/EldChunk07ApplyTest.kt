package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 07: pumps and keyword grants until end of turn aimed at Knights, attackers, the second draw and a creature-with-Adventure cast
 * trigger; two Adventure cards; a cost reduction for Equip; a gain-control-and-untap spell; a conditional base power and toughness. */
class EldChunk07ApplyTest {
    // CR 716.2 (Adventure), 702.9 (flying), 611.2c (the becoming is fixed as the spell resolves), 205.1b, 122.1
    @Test
    fun animatingFaerie() = cardFaces(Layout.Adventure,
        card(name = "Sparkling Pixie", cost = "{2}{U}", type = "Creature — Faerie", pt = "2/2", text = "Flying",
        ) to abilities(Keyword.Flying),
        card(name = "Wake the Trinket", cost = "{2}{U}", type = "Sorcery — Adventure",
            text = "Target noncreature artifact you control becomes a 0/0 artifact creature. Put four +1/+1 counters on it.",
        ) to abilities(
            spell(
                doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(0), n(0))),
                    arcanum.api.Affected.Objects(target("artifact")), Duration.Indefinitely)),
                counters(target("artifact"), 4),
                targets = listOf(slot("artifact", and(not(creature), artifact, you))),
            ),
        ),
    )

    // CR 508.1 (attacking), 702.19a (trample), 611.2c
    @Test
    fun bargeIn() = card(
        name = "Rally the Attackers",
        cost = "{R}",
        type = "Instant",
        text = "Target attacking creature gets +2/+2 until end of turn. Each attacking non-Human creature gains trample until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            gains(Objects.Each(and(attacking, not(sub("Human")), creature)), Keyword.Trample),
            targets = listOf(slot("creature", and(attacking, creature))),
        ),
    )

    // CR 508.2 (attack triggers), 205.3m (Knight), 611.2c
    @Test
    fun belleOfTheBrawl() = card(
        name = "Banner Brawler",
        cost = "{2}{B}",
        type = "Creature — Human Knight",
        pt = "3/2",
        text = """
            Menace
            Whenever this creature attacks, other Knights you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(attacksSelf, pump(Objects.Each(and(another, sub("Knight"), you)), 1, 0)),
    )

    // CR 702.8a (flash), 702.2 (deathtouch), 702.15 (lifelink), 611.2c
    @Test
    fun blacklanceParagon() = card(
        name = "Darklance Warden",
        cost = "{1}{B}",
        type = "Creature — Human Knight",
        pt = "3/1",
        text = """
            Flash
            When this creature enters, target Knight gains deathtouch and lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, gains(target("Knight"), Keyword.Deathtouch, Keyword.Lifelink), targets = listOf(slot("Knight", sub("Knight")))),
    )

    // CR 603.2 (a trigger on the second card drawn in a turn), 702.7a (first strike), 611.2c
    @Test
    fun bloodhazeWolverine() = card(
        name = "Quickdraw Wolverine",
        cost = "{1}{R}",
        type = "Creature — Wolverine",
        pt = "2/1",
        text = "Whenever you draw your second card each turn, this creature gets +1/+1 and gains first strike until end of turn.",
    ) parsesTo abilities(
        triggered(drawSecondCard, pump(Objects.Self, 1, 1, has(Keyword.FirstStrike))),
    )

    // CR 602.1 (an activated ability with a cost), 701.21a (sacrifice), 205.3g (Food), 611.2c
    @Test
    fun bogNaughty() = card(
        name = "Pond Naughty",
        cost = "{3}{B}{B}",
        type = "Creature — Faerie",
        pt = "3/3",
        text = """
            Flying
            {2}{B}, Sacrifice a Food: Target creature gets -3/-3 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{2}{B}"), sacrificeA(aFood)), pump(target("creature"), -3, -3), targets = listOf(slot("creature", creature))),
    )

    // CR 602.5b (activate only if), 613.4b (sets base power and toughness), 205.4 (planeswalker subtype Oko)
    @Test
    fun bramblefortFink() = card(
        name = "Thornfort Sprite",
        cost = "{1}{G}",
        type = "Creature — Ouphe",
        pt = "2/2",
        text = "{8}: This creature has base power and toughness 10/10 until end of turn. Activate only if you control an Oko planeswalker.",
    ) parsesTo abilities(
        activated(cost(mana("{8}")), untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(n(10), n(10))),
            rules = anyTime.copy(condition = Condition.Exists(and(sub("Oko"), ObjectFilter.Type(CardType.Planeswalker), you), 1))),
    )

    // CR 508.2, 702.19a, 702.10a (haste), 611.2c
    @Test
    fun burningYardTrainer() = card(
        name = "Forgeyard Instructor",
        cost = "{4}{R}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = """
            Trample, haste
            When this creature enters, another target Knight you control gets +2/+2 and gains trample and haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        triggered(entersSelf, pump(target("Knight"), 2, 2, has(Keyword.Trample, Keyword.Haste)),
            targets = listOf(slot("Knight", and(another, sub("Knight"), you)))),
    )

    // CR 611.2 (control for a duration), 701.26a (untap), 702.10a (haste), 202.3 (mana value)
    @Test
    fun claimTheFirstborn() = card(
        name = "Seize the Youngling",
        cost = "{R}",
        type = "Sorcery",
        text = "Gain control of target creature with mana value 3 or less until end of turn. Untap that creature. It gains haste until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 3)))),
        ),
    )

    // CR 702.3a (defender), 602.5a, 611.2c
    @Test
    fun crashingDrawbridge() = card(
        name = "Rattling Portcullis",
        cost = "{2}",
        type = "Artifact Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            {T}: Creatures you control gain haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap), gains(Objects.Each(creatureYouControl), Keyword.Haste)),
    )

    // CR 716.2 (Adventure), 702.9, 611.2c
    @Test
    fun faerieGuidemother() = cardFaces(Layout.Adventure,
        card(name = "Sprite Chaperone", cost = "{W}", type = "Creature — Faerie", pt = "1/1", text = "Flying",
        ) to abilities(Keyword.Flying),
        card(name = "Blessing of the Wing", cost = "{1}{W}", type = "Sorcery — Adventure",
            text = "Target creature gets +2/+1 and gains flying until end of turn. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(pump(target("creature"), 2, 1, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 702.7a (first strike), 508.2, 611.2c, 601.2f (a cost reduction for Equip abilities), 702.6 (Equip)
    @Test
    fun ferventChampion() = card(
        name = "Eager Contender",
        cost = "{R}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = """
            First strike, haste
            Whenever this creature attacks, another target attacking Knight you control gets +1/+0 until end of turn.
            Equip abilities you activate that target this creature cost {3} less to activate.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Haste,
        triggered(attacksSelf, pump(target("Knight"), 1, 0), targets = listOf(slot("Knight", and(another, attacking, sub("Knight"), you)))),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(keyword = Keyword.Equip.Kind), you, ObjectFilter.Targets(objects = Objects.Self)),
            CostChange.Less(ManaCost.parse("{3}")!!, n(1)))),
    )

    // CR 107.3 (X defined by the card), 700.4 (graveyard count), 611.2c
    @Test
    fun festiveFuneral() = card(
        name = "Wake of Sorrows",
        cost = "{4}{B}",
        type = "Instant",
        text = "Target creature gets -X/-X until end of turn, where X is the number of cards in your graveyard.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(count(inYourGraveyard()), -1), Value.Times(count(inYourGraveyard()), -1))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.4a (double strike), 107.4e (hybrid mana), 611.2c
    @Test
    fun firebornKnight() = card(
        name = "Twinflame Cavalier",
        cost = "{R/W}{R/W}{R/W}{R/W}",
        type = "Creature — Human Knight",
        pt = "2/3",
        text = """
            Double strike
            {R/W}{R/W}{R/W}{R/W}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        activated(cost(mana("{R/W}{R/W}{R/W}{R/W}")), pump(Objects.Self, 1, 1)),
    )

    // CR 716.2 (Adventure), 611.2c
    @Test
    fun garenbrigCarver() = cardFaces(Layout.Adventure,
        card(name = "Hillfield Reaper", cost = "{3}{G}", type = "Creature — Human Warrior", pt = "3/2",
        ) to abilities(),
        card(name = "Strength of the Field", cost = "{1}{G}", type = "Instant — Adventure",
            text = "Target creature gets +2/+2 until end of turn. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 601.2 (casting), 716.2a (a permanent spell that has an Adventure), 603.2, 611.2c
    @Test
    fun garenbrigSquire() = card(
        name = "Meadowfield Squire",
        cost = "{1}{G}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "Whenever you cast a creature spell that has an Adventure, this creature gets +1/+1 until end of turn. (It doesn't need to have gone on the adventure first.)",
    ) parsesTo abilities(
        triggered(youCast(and(creature, spellFilter, ObjectFilter.HasAdventure)), pump(Objects.Self, 1, 1)),
    )

    // CR 508.2, 702.9a, 611.2c
    @Test
    fun garrisonGriffin() = card(
        name = "Barracks Griffin",
        cost = "{2}{W}",
        type = "Creature — Griffin",
        pt = "2/2",
        text = """
            Flying
            Whenever this creature attacks, target Knight you control gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("Knight"), Keyword.Flying), targets = listOf(slot("Knight", and(sub("Knight"), you)))),
    )
}
