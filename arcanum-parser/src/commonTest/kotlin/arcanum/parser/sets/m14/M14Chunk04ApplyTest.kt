package arcanum.parser.sets.m14

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 04: power, toughness and abilities until end of turn, and what can't be done this turn. */
class M14Chunk04ApplyTest {
    // CR 602.1a: another creature is the cost, never this one; CR 611.2a: until end of turn
    @Test
    fun marrowThirster() = card(
        name = "Marrow Thirster",
        cost = "{2}{B}",
        type = "Creature — Vampire",
        pt = "2/2",
        text = "Sacrifice another creature: This creature gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(and(another, creature))), pump(Objects.Self, 2, 2)),
    )

    // CR 702.16a: protection from the colour chosen as it resolves; CR 611.2c: the white creatures you control then
    @Test
    fun aegisOfPaleKin() = card(
        name = "Aegis of Pale Kin",
        cost = "{W}",
        type = "Instant",
        text = "Choose a color. White creatures you control gain protection from the chosen color until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(Objects.Each(and(ObjectFilter.OfColor(ColorRef.Literal(Color.White)), creatureYouControl)),
                Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
        ),
    )

    // CR 702.8a, 603.6a
    @Test
    fun bramblepeltAlpha() = card(
        name = "Bramblepelt Alpha",
        cost = "{3}{G}",
        type = "Creature — Wolf",
        pt = "3/3",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 702.7a, 602.1a
    @Test
    fun keenbladeSquire() = card(
        name = "Keenblade Squire",
        cost = "{1}{W}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            {1}{W}: This creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        activated(manaCost("{1}{W}"), pump(Objects.Self, 1, 0)),
    )

    // CR 702.9a, 508.3a
    @Test
    fun onrushingGriffin() = card(
        name = "Onrushing Griffin",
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

    // CR 702.19a, 509.1c: "It" is the target
    @Test
    fun colossalSurge() = card(
        name = "Colossal Surge",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = "Target creature gets +7/+7 and gains trample until end of turn. It must be blocked this turn if able. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 7, 7, has(Keyword.Trample)),
            untilEndOfTurn(target("creature"), Mechanic.MustBeBlocked),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 700.2a: one mode, chosen as it's cast
    @Test
    fun holdTheRampart() = card(
        name = "Hold the Rampart",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Choose one —
            • Creatures you control get +2/+0 until end of turn.
            • Creatures you control get +0/+2 until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(pump(Objects.Each(creatureYouControl), 2, 0)),
            mode(pump(Objects.Each(creatureYouControl), 0, 2)),
        ))),
    )

    // CR 702.8a, 611.2f: the next sorcery spell only; CR 121.1
    @Test
    fun hurriedStudy() = card(
        name = "Hurried Study",
        cost = "{U}",
        type = "Instant",
        text = """
            The next sorcery spell you cast this turn can be cast as though it had flash. (It can be cast any time you could cast an instant.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.InstantSpeed), Affected.NextSpells(and(sorcery, spellFilter, you), 1), Duration.EndOfTurn)),
            draw(1),
        ),
    )

    // CR 702.11b, 611.2a
    @Test
    fun trailkeepersTrick() = card(
        name = "Trailkeeper's Trick",
        cost = "{G}",
        type = "Instant",
        text = "Target creature you control gets +1/+1 and gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Hexproof)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 611.2c: every creature on the battlefield as it resolves, whoever controls it
    @Test
    fun witheringPall() = card(
        name = "Withering Pall",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "All creatures get -1/-1 until end of turn.",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -1, -1)),
    )

    // CR 601.3, 102.3: each opponent, for the rest of the turn
    @Test
    fun enforcedHush() = card(
        name = "Enforced Hush",
        cost = "{W}",
        type = "Instant",
        text = "Your opponents can't cast spells this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.CantCast(spellFilter)), Affected.Players(Players.Each(PlayerFilter.Opponent)), Duration.EndOfTurn))),
    )

    // CR 702.20b, 702.15b
    @Test
    fun grayhornCantor() = card(
        name = "Grayhorn Cantor",
        cost = "{5}{W}",
        type = "Creature — Rhino Cleric",
        pt = "4/4",
        text = "{5}{W}: This creature gains vigilance and lifelink until end of turn. (Attacking doesn't cause it to tap. Damage dealt by it also causes you to gain that much life.)",
    ) parsesTo abilities(
        activated(manaCost("{5}{W}"), gains(Objects.Self, Keyword.Vigilance, Keyword.Lifelink)),
    )

    // CR 602.1a: the artifact is part of the cost; CR 702.2b
    @Test
    fun flaskOfVenom() = card(
        name = "Flask of Venom",
        cost = "{1}",
        type = "Artifact",
        text = "{1}, Sacrifice this artifact: Target creature gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeSelf), gains(target("creature"), Keyword.Deathtouch), targets = listOf(slot("creature", creature))),
    )

    // CR 702.3b, 509.3b: once for each creature it blocks; CR 502.3: that creature's controller's next untap step
    @Test
    fun rimeboundWall() = card(
        name = "Rimebound Wall",
        cost = "{1}{U}{U}",
        type = "Creature — Wall",
        pt = "0/7",
        text = """
            Defender
            Whenever this creature blocks a creature, that creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Block(blocker = ObjectFilter.Is(Objects.Self), attacker = creature, perAttacker = true)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.EventObject(EventRole.OtherCombatant)),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))))),
    )

    // CR 613.4c: two abilities, each with its own changes
    @Test
    fun tidalAttendant() = card(
        name = "Tidal Attendant",
        cost = "{2}{U}{U}",
        type = "Creature — Elemental",
        pt = "3/4",
        text = """
            {U}: This creature gets +1/-1 until end of turn.
            {U}: This creature gets -1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        activated(manaCost("{U}"), pump(Objects.Self, 1, -1)),
        activated(manaCost("{U}"), pump(Objects.Self, -1, 1)),
    )

    // CR 613.4c, 107.1b
    @Test
    fun sapTheFlesh() = card(
        name = "Sap the Flesh",
        cost = "{B}",
        type = "Instant",
        text = "Target creature gets -3/-1 until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), -3, -1), targets = listOf(slot("creature", creature))),
    )
}
