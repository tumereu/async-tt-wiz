package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 11: power and toughness changes, keywords and control given for a turn. */
class DtkChunk11ApplyTest {
    /** The creature that entered, as it is on the battlefield (CR 400.7). */
    private val entering: Objects = Objects.EventObject(EventRole.After)

    // CR 603.2, 702.4b: one ability with two events; "another": not itself
    @Test
    fun steppeVanguardCaptain() = card(
        name = "Steppe Vanguard Captain",
        cost = "{1}{W}{W}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Double strike
            Whenever this creature enters or attacks, another target Warrior creature you control gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(entersOrAttacksSelf, gains(target("creature"), Keyword.DoubleStrike),
            targets = listOf(slot("creature", and(another, sub("Warrior"), creature, you)))),
    )

    // CR 700.2d, 119.7, 102.3: two different modes; only the opponents can't gain life
    @Test
    fun atarnasCommand() = card(
        name = "Atarna's Command",
        cost = "{R}{G}",
        type = "Instant",
        text = """
            Choose two —
            • Your opponents can't gain life this turn.
            • Atarna's Command deals 3 damage to each opponent.
            • You may put a land card from your hand onto the battlefield.
            • Creatures you control get +1/+1 and gain reach until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(doing(Effect.ApplyMechanics(listOf(Mechanic.CantGainLife), Affected.Players(Players.Each(PlayerFilter.Opponent)), Duration.EndOfTurn))),
            mode(damage(3, eachOpponent)),
            mode(
                Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield)),
            mode(pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Reach))),
            min = 2, max = 2,
        ))),
    )

    // CR 611.2c, 702.111b: every Warrior creature you control, itself included
    @Test
    fun scarjawRaider() = card(
        name = "Scarjaw Raider",
        cost = "{1}{B}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Whenever this creature attacks, Warrior creatures you control gain menace until end of turn. (They can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        triggered(attacksSelf, gains(Objects.Each(and(sub("Warrior"), creature, you)), Keyword.Menace)),
    )

    // CR 603.6a: "another": not its own entering
    @Test
    fun boltscaleMarauder() = card(
        name = "Boltscale Marauder",
        cost = "{3}{B}{R}",
        type = "Creature — Dragon",
        pt = "5/4",
        text = """
            Flying
            Whenever another creature you control enters, target creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(and(another, creature, you)), pump(target("creature"), 2, 0), targets = listOf(slot("creature", creature))),
    )

    // CR 702.2b
    @Test
    fun laceWithVenom() = card(
        name = "Lace with Venom",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets +1/+2 and gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 2, has(Keyword.Deathtouch)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.2, 601.2i
    @Test
    fun cunningGaledancer() = card(
        name = "Cunning Galedancer",
        cost = "{4}{W}{U}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever you cast a noncreature spell, this creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell), pump(Objects.Self, 2, 2)),
    )

    // CR 603.6a, 608.2h, 120.1: "it" is the creature that entered: it gains haste, and the Dragon (not the enchantment) deals the damage
    @Test
    fun wyrmTempest() = card(
        name = "Wyrm Tempest",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            Whenever a creature you control with flying enters, it gains haste until end of turn.
            Whenever a Dragon you control enters, it deals X damage to any target, where X is the number of Dragons you control.
        """,
    ) parsesTo abilities(
        triggered(enters(and(creature, you, kw(Keyword.Flying))), gains(entering, Keyword.Haste)),
        triggered(enters(and(sub("Dragon"), you)), damage(count(and(sub("Dragon"), you)), toAny, source = entering), targets = listOf(anyTarget)),
    )

    // CR 611.2b
    @Test
    fun dragonlordSilumvar() = card(
        name = "Dragonlord Silumvar",
        cost = "{4}{U}{B}",
        type = "Legendary Creature — Elder Dragon",
        pt = "3/5",
        text = """
            Flying, deathtouch
            When Dragonlord Silumvar enters, gain control of target creature or planeswalker for as long as you control Dragonlord Silumvar.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        triggered(entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 603.2, 509.1b
    @Test
    fun evasivePalmfist() = card(
        name = "Evasive Palmfist",
        cost = "{1}{U}",
        type = "Creature — Human Monk",
        pt = "1/3",
        text = "Whenever you cast a noncreature spell, this creature gets +1/+0 until end of turn and can't be blocked this turn.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), pump(Objects.Self, 1, 0, Mechanic.CantBeBlocked)),
    )

    // CR 601.2f: only the next spell, cast this turn
    @Test
    fun callousedBerserker() = card(
        name = "Calloused Berserker",
        cost = "{2}{R}",
        type = "Creature — Human Berserker",
        pt = "3/2",
        text = "Whenever this creature attacks, the next spell you cast this turn costs {1} less to cast.",
    ) parsesTo abilities(
        triggered(attacksSelf, and(spellFilter, you).let { yourSpells ->
            doing(Effect.ApplyMechanics(listOf(Mechanic.CostChange(yourSpells, CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
                Affected.NextSpells(yourSpells, 1), Duration.EndOfTurn))
        }),
    )

    // CR 613.1b, 702.10b, 702.111b
    @Test
    fun stolenComposure() = card(
        name = "Stolen Composure",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste and menace until end of turn. (A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste, Keyword.Menace),
            targets = listOf(slot("creature", creature))),
    )

    // CR 115.6: "up to two" may be none
    @Test
    fun seizeTheUpperHand() = card(
        name = "Seize the Upper Hand",
        cost = "{2}{G}{G}",
        type = "Instant",
        text = "Up to two target creatures each get +2/+2 and gain trample until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 2, 2, has(Keyword.Trample)), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 702.17b
    @Test
    fun moldTheDunes() = card(
        name = "Mold the Dunes",
        cost = "{G}",
        type = "Instant",
        text = "Target creature gets +0/+5 and gains reach until end of turn. (It can block creatures with flying.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 0, 5, has(Keyword.Reach)), targets = listOf(slot("creature", creature))),
    )

    // CR 507.1, 611.2c
    @Test
    fun gazeOfTheScalekings() = card(
        name = "Gaze of the Scalekings",
        cost = "{4}{G}",
        type = "Enchantment",
        text = "At the beginning of combat on your turn, creatures you control with toughness 4 or greater get +2/+2 and gain vigilance until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            pump(Objects.Each(and(creature, you, ObjectFilter.Toughness(Comparison.AtLeast, Value.Fixed(4)))), 2, 2, has(Keyword.Vigilance))),
    )

    // CR 603.2, 611.2c
    @Test
    fun ironarmMonk() = card(
        name = "Ironarm Monk",
        cost = "{4}{W}",
        type = "Creature — Human Monk",
        pt = "3/3",
        text = "Whenever you cast a noncreature spell, creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 508.1k, 611.2c: whoever controls them
    @Test
    fun moltenStampede() = card(
        name = "Molten Stampede",
        cost = "{4}{R}",
        type = "Instant",
        text = "Attacking creatures get +2/+0 and gain trample until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(and(attacking, creature)), 2, 0, has(Keyword.Trample))),
    )
}
