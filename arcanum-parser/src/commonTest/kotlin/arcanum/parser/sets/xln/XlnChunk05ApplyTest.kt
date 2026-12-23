package arcanum.parser.sets.xln

import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 05: until-end-of-turn changes (pumps, keywords, control, a copy, a granted dies trigger) and a prevention shield. */
class XlnChunk05ApplyTest {
    private val creatureSlot = slot("creature", creature)

    // CR 603.2 (trigger), 608.2c ("you may have": chosen on resolution), 613.4c
    @Test
    fun anointedDeacon() = card(
        name = "Consecrated Acolyte",
        cost = "{4}{B}",
        type = "Creature — Vampire Cleric",
        pt = "3/3",
        text = "At the beginning of combat on your turn, you may have target Vampire get +2/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, Step.May(listOf(pump(target("Vampire"), 2, 0)), player = Players.You),
            targets = listOf(slot("Vampire", sub("Vampire")))),
    )

    // CR 615.1a (prevention shield over this turn's damage to any creature, also one that becomes a creature later: audit unsure, false alarm,
    // see the engine scenario), 702.11a (hexproof), 611.2c (the creatures you control as it resolves gain it)
    @Test
    fun blindingFog() = card(
        name = "Veil of Blinding Haze",
        cost = "{2}{G}",
        type = "Instant",
        text = "Prevent all damage that would be dealt to creatures this turn. Creatures you control gain hexproof until end of turn. " +
            "(They can't be the targets of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
                RecipientFilter(objects = ObjectFilter.Is(Objects.Each(creature)))))), null, Duration.EndOfTurn)),
            gains(Objects.Each(creatureYouControl), Keyword.Hexproof),
        ),
    )

    // CR 602.5d (activate only as a sorcery), 613.1b (control until end of turn), 702.10b (haste)
    @Test
    fun captivatingCrew() = card(
        name = "Beguiling Corsairs",
        cost = "{3}{R}",
        type = "Creature — Human Pirate",
        pt = "4/3",
        text = "{3}{R}: Gain control of target creature an opponent controls until end of turn. Untap that creature. It gains haste until end of turn. " +
            "Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(manaCost("{3}{R}"),
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creatureOpponentControls)),
            rules = asSorcery),
    )

    // CR 509.3c ("becomes blocked": once per combat however many creatures block it; "it" is the attacker, the event's object: audit unsure,
    // false alarm, see the engine scenario)
    @Test
    fun deeprootWarrior() = card(
        name = "Rootdeep Brawler",
        cost = "{1}{G}",
        type = "Creature — Merfolk Warrior",
        pt = "2/2",
        text = "Whenever this creature becomes blocked, it gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any)), pump(Objects.EventObject(EventRole.Object), 1, 1)),
    )

    // CR 611.2c (the attacking creatures and Dinosaurs as it resolves), 702.19 (trample)
    @Test
    fun dinosaurStampede() = card(
        name = "Thundering Herd Charge",
        cost = "{2}{R}",
        type = "Instant",
        text = "Attacking creatures get +2/+0 until end of turn. Dinosaurs you control gain trample until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(and(attacking, creature)), 2, 0),
            gains(Objects.Each(and(sub("Dinosaur"), you)), Keyword.Trample),
        ),
    )

    // CR 608.2h (the number of other attacking Pirates is counted as it resolves), 508.1
    @Test
    fun direFleetCaptain() = card(
        name = "Black Sail Commodore",
        cost = "{B}{R}",
        type = "Creature — Orc Pirate",
        pt = "2/2",
        text = "Whenever this creature attacks, it gets +1/+1 until end of turn for each other attacking Pirate.",
    ) parsesTo abilities(
        count(and(another, attacking, sub("Pirate"))).let { pirates ->
            triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(pirates, pirates)))
        },
    )

    // CR 702.9 (flying), 602.2, 115.1 (an attacking Vampire as the target)
    @Test
    fun duskborneSkymarcher() = card(
        name = "Gloamwing Marcher",
        cost = "{W}",
        type = "Creature — Vampire Cleric",
        pt = "1/1",
        text = """
            Flying
            {W}, {T}: Target attacking Vampire gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{W}"), tap), pump(target("Vampire"), 1, 1), targets = listOf(slot("Vampire", and(attacking, sub("Vampire"))))),
    )

    // CR 509.1c (a requirement on the defending player's blocks), 613.4c
    @Test
    fun emergentGrowth() = card(
        name = "Surging Bloom",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Target creature gets +5/+5 until end of turn and must be blocked this turn if able.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), pt(5, 5), Mechanic.MustBeBlocked), targets = listOf(creatureSlot)),
    )

    // CR 702.7 (first strike), 602.2 (sacrificing itself is part of the cost), 611.2c
    @Test
    fun encampmentKeeper() = card(
        name = "Camp Warden Hound",
        cost = "{W}",
        type = "Creature — Dog",
        pt = "1/1",
        text = """
            First strike
            {7}{W}, {T}, Sacrifice this creature: Creatures you control get +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        activated(cost(mana("{7}{W}"), tap, sacrificeSelf), pump(Objects.Each(creatureYouControl), 2, 2)),
    )

    // CR 118.3, 119.4 (paying life as a cost), 702.9, 702.20
    @Test
    fun glorifierOfDusk() = card(
        name = "Herald of Twilight",
        cost = "{3}{W}{W}",
        type = "Creature — Vampire Soldier",
        pt = "4/4",
        text = """
            Pay 2 life: This creature gains flying until end of turn.
            Pay 2 life: This creature gains vigilance until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(CostPart.PayLife(n(2))), gains(Objects.Self, Keyword.Flying)),
        activated(cost(CostPart.PayLife(n(2))), gains(Objects.Self, Keyword.Vigilance)),
    )

    // CR 702.4 (double strike), 611.2c (the other creatures you control as it resolves)
    @Test
    fun goringCeratops() = card(
        name = "Impaling Horncrest",
        cost = "{5}{W}{W}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Double strike
            Whenever this creature attacks, other creatures you control gain double strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(attacksSelf, gains(Objects.Each(and(another, creature, you)), Keyword.DoubleStrike)),
    )

    // CR 613.1b (control until end of turn), 702.10b; "artifact or creature" is one target slot named "permanent"
    @Test
    fun hijack() = card(
        name = "Commandeer the Helm",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = "Gain control of target artifact or creature until end of turn. Untap it. It gains haste until end of turn.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("permanent"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("permanent")),
            gains(target("permanent"), Keyword.Haste),
            targets = listOf(slot("permanent", or(artifact, creature))),
        ),
    )

    // CR 608.2c ("... instead": +4/+0 replaces +2/+0 when you control a Huatli planeswalker as it resolves), 205.3j (planeswalker types)
    @Test
    fun huatlisSpurring() = card(
        name = "Quilla's Goading",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +2/+0 until end of turn. If you control a Huatli planeswalker, that creature gets +4/+0 until end of turn instead.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Exists(and(sub("Huatli"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1),
                pump(target("creature"), 4, 0),
                otherwise = listOf(pump(target("creature"), 2, 0))),
            targets = listOf(creatureSlot),
        ),
    )

    // CR 603.3d, 115.1 ("another target creature you control"), 702.9
    @Test
    fun imperialAerosaur() = card(
        name = "Sovereign Skyrex",
        cost = "{3}{W}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, another target creature you control gets +1/+1 and gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, untilEndOfTurn(target("creature"), pt(1, 1), has(Keyword.Flying)),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 602.2 (sacrificing itself is part of the cost), 702.19
    @Test
    fun ixallisKeeper() = card(
        name = "Verdant Tendkeeper",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = "{7}{G}, {T}, Sacrifice this creature: Target creature gets +5/+5 and gains trample until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{7}{G}"), tap, sacrificeSelf), untilEndOfTurn(target("creature"), pt(5, 5), has(Keyword.Trample)),
            targets = listOf(creatureSlot)),
    )

    // CR 611.2c, 701.26b (untap: "them" are the creatures you control)
    @Test
    fun rallyingRoar() = card(
        name = "Rousing Bellow",
        cost = "{2}{W}",
        type = "Instant",
        text = "Creatures you control get +1/+1 until end of turn. Untap them.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 1, 1), untapIt(Objects.Each(creatureYouControl))),
    )

    // CR 115.1 (two targets of different groups), 613.4c
    @Test
    fun skulduggery() = card(
        name = "Backalley Trickery",
        cost = "{B}",
        type = "Instant",
        text = "Until end of turn, target creature you control gets +1/+1 and target creature an opponent controls gets -1/-1.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 1, 1),
            pump(target("second creature"), -1, -1),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureOpponentControls)),
        ),
    )

    // CR 603.4 (intervening if: a Dinosaur as it triggers and as it resolves)
    @Test
    fun tilonallisKnight() = card(
        name = "Sunscale Lancer",
        cost = "{1}{R}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = "Whenever this creature attacks, if you control a Dinosaur, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, pump(Objects.Self, 1, 1), interveningIf = Condition.Exists(and(sub("Dinosaur"), you), atLeast = 1)),
    )

    // CR 707.2 (copiable values), 611.2b (until end of turn), 506.4 (it stays attacking), 702.10 (haste)
    @Test
    fun tilonallisSkinshifter() = card(
        name = "Mimic Hide-Dancer",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "0/1",
        text = """
            Haste
            Whenever this creature attacks, it becomes a copy of another target nonlegendary attacking creature until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.CopyOf(target("creature"))),
            targets = listOf(slot("creature", and(another, not(legendary), attacking, creature)))),
    )

    // CR 608.2c ("If it's a Vampire": the target as it resolves), 702.7
    @Test
    fun vampiresZeal() = card(
        name = "Bloodsworn Fervor",
        cost = "{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. If it's a Vampire, it gains first strike until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            ifThen(Condition.ObjectMatches(target("creature"), sub("Vampire")), gains(target("creature"), Keyword.FirstStrike)),
            targets = listOf(creatureSlot),
        ),
    )

    // CR 603.10a (a granted dies trigger looks back), 400.7 ("it": the card in the graveyard), 400.3 (its owner's hand)
    @Test
    fun verdantRebirth() = card(
        name = "Greenreturn Blessing",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Until end of turn, target creature gains "When this creature dies, return it to its owner's hand."
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            gains(target("creature"), triggered(diesSelf, move(Objects.EventObject(EventRole.After), Zone.Hand))),
            draw(1),
            targets = listOf(creatureSlot),
        ),
    )
}
