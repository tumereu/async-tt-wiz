package arcanum.parser.sets.avr

import arcanum.api.Choice
import arcanum.api.ColorRef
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
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/** AVR chunk 07: bonuses, keywords, protection, prevention and control until end of turn. */
class AvrChunk07ApplyTest {
    private val anotherCreatureYouControlEnters = enters(and(another, creature, you))

    // CR 611.2c
    @Test
    fun standardsLifted() = card(
        name = "Standards Lifted",
        cost = "{R}",
        type = "Instant",
        text = "Creatures you control get +1/+0 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // CR 613.4c, 121.1: one target, the draw has none
    @Test
    fun passingDiversion() = card(
        name = "Passing Diversion",
        cost = "{U}",
        type = "Instant",
        text = """
            Target creature gets -1/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -1, 0), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 115.6 (up to two targets), 509.1b
    @Test
    fun mistbody() = card(
        name = "Mistbody",
        cost = "{1}{U}",
        type = "Sorcery",
        text = "Up to two target creatures can't be blocked this turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creatures"), Mechanic.CantBeBlocked), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 603.6a, 611.2c: another creature triggers it, the bonus is for every creature you control, this one too
    @Test
    fun dawnhostCaptain() = card(
        name = "Dawnhost Captain",
        cost = "{3}{W}",
        type = "Creature — Human Cleric Soldier",
        pt = "2/2",
        text = "Whenever another creature you control enters, creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(anotherCreatureYouControlEnters, pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 603.6a, 702.19a
    @Test
    fun kessrinSkirmisher() = card(
        name = "Kessrin Skirmisher",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "Whenever another creature you control enters, this creature gets +1/+0 and gains trample until end of turn. " +
            "(It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        triggered(anotherCreatureYouControlEnters, pump(Objects.Self, 1, 0, has(Keyword.Trample))),
    )

    // CR 615.1a: all damage, not only combat damage, to the target creature alone
    @Test
    fun boundOfTrust() = card(
        name = "Bound of Trust",
        cost = "{2}{W}",
        type = "Instant",
        text = "Target creature gains flying until end of turn. Prevent all damage that would be dealt to that creature this turn.",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.Flying),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
                RecipientFilter(objects = ObjectFilter.Is(target("creature")))))), null, Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 608.2d: the colour is chosen on resolution; 702.16a
    @Test
    fun moorlandShieldmage() = card(
        name = "Moorland Shieldmage",
        cost = "{3}{W}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = "When this creature enters, target creature you control gains protection from the color of your choice until end of turn.",
    ) parsesTo abilities(
        whenThisEnters(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 508.3a, 205.3m: this creature is a Human itself
    @Test
    fun mobFirebrand() = card(
        name = "Mob Firebrand",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Whenever this creature attacks, Human creatures you control get +1/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(attacksSelf, pump(Objects.Each(and(sub("Human"), creature, you)), 1, 0)),
    )

    // CR 702.11b, 608.2h: the target's toughness as the spell resolves
    @Test
    fun wordOfHarboring() = card(
        name = "Word of Harboring",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature you control gains hexproof until end of turn. You gain life equal to that creature's toughness. " +
            "(A creature with hexproof can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.Hexproof),
            doing(Effect.GainLife(Players.You, toughness(target("creature")))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 702.17a
    @Test
    fun netTheHeavens() = card(
        name = "Net the Heavens",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +1/+1 and gains reach until end of turn. (It can block creatures with flying.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Reach)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.3d (the target is chosen as it is put on the Stack), 603.5 ("you may" is decided as it resolves), 700.4
    @Test
    fun shamblingHeadsman() = card(
        name = "Shambling Headsman",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "When this creature dies, you may have target creature get -2/-2 until end of turn.",
    ) parsesTo abilities(
        triggered(diesSelf, Step.May(listOf(pump(target("creature"), -2, -2)), Players.You), targets = listOf(slot("creature", creature))),
    )

    // CR 115.1, 603.2e: whoever casts the spell; the creature that became the target gets the bonus
    @Test
    fun feralResistance() = card(
        name = "Feral Resistance",
        cost = "{2}{G}",
        type = "Enchantment",
        text = "Whenever a creature you control becomes the target of an instant or sorcery spell, that creature gets +3/+3 until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(creatureYouControl, and(or(instant, sorcery), spellFilter))),
            pump(Objects.EventObject(EventRole.Object), 3, 3)),
    )

    // CR 608.2h: X is its power as the ability resolves
    @Test
    fun hemlockSpirit() = card(
        name = "Hemlock Spirit",
        cost = "{4}{G}",
        type = "Creature — Spirit Treefolk",
        pt = "3/3",
        text = "{2}{G}{G}: This creature gets +X/+X until end of turn, where X is its power.",
    ) parsesTo abilities(
        activated(manaCost("{2}{G}{G}"), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(power(Objects.Self), power(Objects.Self)))),
    )

    // CR 613.1b, 702.10a: any permanent, lands and planeswalkers too
    @Test
    fun fanaticalLevies() = card(
        name = "Fanatical Levies",
        cost = "{4}{R}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = """
            Haste
            When this creature enters, gain control of target permanent until end of turn. Untap that permanent. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        whenThisEnters(
            untilEndOfTurn(target("permanent"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("permanent")),
            gains(target("permanent"), Keyword.Haste),
            targets = listOf(slot("permanent", permanentFilter)),
        ),
    )

    // CR 702.7a
    @Test
    fun ardentBlow() = card(
        name = "Ardent Blow",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 and gains first strike until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.FirstStrike)), targets = listOf(slot("creature", creature))),
    )
}
