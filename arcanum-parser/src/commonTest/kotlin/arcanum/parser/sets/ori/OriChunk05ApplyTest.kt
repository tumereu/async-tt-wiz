package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 05: effects that change creatures and rules until end of turn or for as long as something holds (CR 611.2). */
class OriChunk05ApplyTest {
    /** "for as long as you control this creature" */
    private val whileYouControlThis = Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you))

    // CR 611.2b: the duration ends for good once you don't control it; 702.12b
    @Test
    fun rampartSeraph() = card(
        name = "Rampart Seraph",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            When this creature enters, another target permanent gains indestructible for as long as you control this creature. (Effects that say "destroy" don't destroy it. A creature with indestructible can't be destroyed by damage.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Indestructible)), Affected.Objects(target("permanent")), whileYouControlThis)),
            targets = listOf(slot("permanent", and(another, permanentFilter)))),
    )

    // CR 205.1b: an artifact still, its creature types replaced; 608.2d (chosen as it resolves)
    @Test
    fun seraphsSepulcher() = card(
        name = "Seraph's Sepulcher",
        cost = "{3}",
        type = "Artifact",
        text = """
            Whenever a creature you control enters, you may have this artifact become a 3/3 white Angel artifact creature with flying until end of turn.
        """,
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), Step.May(listOf(untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Angel"))), replaceSubtypes = true),
            Mechanic.SetColors(listOf(ColorRef.Literal(Color.White))),
            Mechanic.SetPowerToughness(n(3), n(3)),
            has(Keyword.Flying))), Players.You)),
    )

    // CR 508.1k: any player's attacking creature
    @Test
    fun blesserOfChampions() = card(
        name = "Blesser of Champions",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            {T}: Target attacking creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(tap), pump(target("creature"), 1, 1), targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 603.3d: the target is chosen as the trigger goes on the stack, 608.2d: whether to do it as it resolves
    @Test
    fun blightInvoker() = card(
        name = "Blight Invoker",
        cost = "{3}{B}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = """
            Whenever you cast an enchantment spell, you may have target creature get -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(youCast(enchantment), Step.May(listOf(pump(target("creature"), -2, -2)), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 508.1m
    @Test
    fun plungingGriffin() = card(
        name = "Plunging Griffin",
        cost = "{3}{W}",
        type = "Creature — Griffin",
        pt = "2/2",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Whenever this creature attacks, it gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, pump(Objects.Self, 1, 1)),
    )

    // CR 615.1a, 702.112b (a designation asked of the target)
    @Test
    fun veilingHaze() = card(
        name = "Veiling Haze",
        cost = "{W}",
        type = "Instant",
        text = """
            Target creature gets +1/+1 until end of turn. Prevent all damage that would be dealt to it this turn. If it's renowned, untap it.
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 1, 1),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(target("creature")))))),
                affects = null, duration = Duration.EndOfTurn)),
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.HasStatus(Status.Marked(ObjectMark.Renowned))), untapIt(target("creature"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 115.1d, 613.1b (control), 702.10b
    @Test
    fun beguilingConqueror() = card(
        name = "Beguiling Conqueror",
        cost = "{3}{R}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = """
            When this creature enters, gain control of target creature an opponent controls with power 2 or less until end of turn. Untap that creature. It gains haste until end of turn. (It can attack and {T} this turn.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(creatureOpponentControls, power(Comparison.AtMost, 2))))),
    )

    // CR 611.2c, 205.3m: every player's creatures that aren't Elves
    @Test
    fun gloomleafSlaughter() = card(
        name = "Gloomleaf Slaughter",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            Non-Elf creatures get -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(not(sub("Elf")), creature)), -2, -2)),
    )

    // CR 702.16a; 608.2h: two for each, counted as the ability resolves
    @Test
    fun goblinSpearhead() = card(
        name = "Goblin Spearhead",
        cost = "{1}{R}",
        type = "Creature — Goblin Warrior",
        pt = "1/2",
        text = """
            Protection from blue (This creature can't be blocked, targeted, dealt damage, or enchanted by anything blue.)
            Whenever this creature attacks, it gets +2/+0 until end of turn for each other attacking Goblin.
        """,
    ) parsesTo abilities(
        Keyword.Protection(ObjectFilter.OfColor(ColorRef.Literal(Color.Blue))),
        triggered(attacksSelf, untilEndOfTurn(Objects.Self,
            Mechanic.ModifyPowerToughness(Value.Times(count(and(another, attacking, sub("Goblin"))), 2), n(0)))),
    )

    // CR 614.1a, 614.6, 111.1: tokens too, unlike a "nontoken creature" wording
    @Test
    fun consecratedMoonbeam() = card(
        name = "Consecrated Moonbeam",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Until end of turn, if a creature would enter and it wasn't cast, exile it instead.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(and(creature, not(ObjectFilter.WasCast())), to = Zone.Battlefield),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.EndOfTurn)),
            draw(1),
        ),
    )

    // CR 611.2c, 508.1k
    @Test
    fun undertowSurge() = card(
        name = "Undertow Surge",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Attacking creatures get -2/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(attacking, creature)), -2, 0), draw(1)),
    )

    // CR 611.2c, 704.5f
    @Test
    fun wiltingHour() = card(
        name = "Wilting Hour",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            All creatures get -4/-4 until end of turn.
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -4, -4)),
    )

    // CR 702.8a, 702.3b, 508.1k
    @Test
    fun phantomBulwark() = card(
        name = "Phantom Bulwark",
        cost = "{3}{U}",
        type = "Creature — Illusion Wall",
        pt = "0/4",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Defender (This creature can't attack.)
            When this creature enters, target attacking creature gets -4/-0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Defender,
        triggered(entersSelf, pump(target("creature"), -4, 0), targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 509.1b, 611.2c: a rule for the turn, of whichever creatures are without flying
    @Test
    fun tremorElemental() = card(
        name = "Tremor Elemental",
        cost = "{3}{R}{R}",
        type = "Creature — Elemental",
        pt = "4/4",
        text = """
            When this creature enters, creatures without flying can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying.kind)))), Mechanic.CantBlock(ObjectFilter.Any))),
    )

    // CR 509.3c: once for a creature however many block it, and "it" is that creature
    @Test
    fun duskwaldAlpha() = card(
        name = "Duskwald Alpha",
        cost = "{3}{G}",
        type = "Creature — Wolf",
        pt = "3/2",
        text = """
            Whenever a creature you control becomes blocked, it gets +1/+1 until end of turn.
            {1}{G}: Target creature you control gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(creatureYouControl, ObjectFilter.Any)), pump(Objects.EventObject(EventRole.Object), 1, 1)),
        activated(cost(mana("{1}{G}")), gains(target("creature"), Keyword.Trample), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 601.2i, 611.2c
    @Test
    fun runebladeDjinn() = card(
        name = "Runeblade Djinn",
        cost = "{3}{U}{U}",
        type = "Creature — Djinn",
        pt = "4/3",
        text = """
            Flying
            Whenever you cast a noncreature spell, creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell), pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 205.1a: only its creature types are replaced, its card types stay; layers 4, 5, 6, 7b (CR 613.1)
    @Test
    fun amphibianHex() = card(
        name = "Amphibian Hex",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Until end of turn, target creature loses all abilities and becomes a blue Frog with base power and toughness 1/1.
        """,
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"),
                Mechanic.LoseAbilities(),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Frog"))), replaceSubtypes = true),
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Blue))),
                Mechanic.SetPowerToughness(n(1), n(1))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 603.6a, 611.2c: the creature that entered as well
    @Test
    fun valorOfMeletis() = card(
        name = "Valor of Meletis",
        cost = "{3}{W}",
        type = "Enchantment",
        text = """
            Whenever a creature you control enters, creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(enters(creatureYouControl), pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 615.1a, 615.3
    @Test
    fun brambleSnare() = card(
        name = "Bramble Snare",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn by creatures with power 4 or less.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(and(creature, power(Comparison.AtMost, 4)), RecipientFilter(), combat = true))),
                affects = null, duration = Duration.EndOfTurn)),
        ),
    )

    // CR 701.14a
    @Test
    fun feralImpulses() = card(
        name = "Feral Impulses",
        cost = "{3}{G}",
        type = "Sorcery",
        text = """
            Target creature you control gets +2/+2 until end of turn. It fights target creature an opponent controls. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureOpponentControls)),
        ),
    )

    // CR 603.2e, 611.2b, 613.1b
    @Test
    fun mindbreakerAdept() = card(
        name = "Mindbreaker Adept",
        cost = "{3}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = """
            Whenever a creature an opponent controls becomes the target of a spell or ability you control, gain control of that creature for as long as you control this creature.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(creatureOpponentControls, by = you)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(Objects.EventObject(EventRole.Object)), whileYouControlThis))),
    )

    // CR 603.6a, 115.1d
    @Test
    fun sylvanForcemage() = card(
        name = "Sylvan Forcemage",
        cost = "{2}{G}",
        type = "Creature — Elf Shaman",
        pt = "2/2",
        text = """
            When this creature enters, target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )
}
