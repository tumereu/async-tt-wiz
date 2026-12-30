package arcanum.parser.sets.jou

import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.CopyException
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 01: strive, a cost counting every target of the spell (CR 601.2f, 207.2c), and what its cards do to any number of targets. */
class JouChunk01StriveTest {
    private val sphinx = creatureToken("Sphinx", listOf(Color.Blue), 4, 4, listOf(Keyword.Flying))

    // CR 601.2f, 611.2c: the creatures are those targeted, as it resolves
    @Test
    fun massedAscent() = card(
        name = "Massed Ascent",
        cost = "{U}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{U} more to cast for each target beyond the first.
            Any number of target creatures each get +1/+1 and gain flying until end of turn.
        """,
    ) parsesTo abilities(
        strive("{2}{U}"),
        spell(pump(target("creatures"), 1, 1, has(Keyword.Flying)), targets = listOf(anyCreatures)),
    )

    @Test
    fun prideguardsPresence() = card(
        name = "Prideguard's Presence",
        cost = "{W}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{W} more to cast for each target beyond the first.
            Any number of target creatures each get +1/+1 and gain indestructible until end of turn. (Damage and effects that say "destroy" don't destroy them.)
        """,
    ) parsesTo abilities(
        strive("{2}{W}"),
        spell(pump(target("creatures"), 1, 1, has(Keyword.Indestructible)), targets = listOf(anyCreatures)),
    )

    // CR 509.1b
    @Test
    fun dazzlingBrand() = card(
        name = "Dazzling Brand",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Strive — This spell costs {R} more to cast for each target beyond the first.
            Any number of target creatures can't block this turn.
        """,
    ) parsesTo abilities(
        strive("{R}"),
        spell(untilEndOfTurn(target("creatures"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(anyCreatures)),
    )

    // CR 701.26b
    @Test
    fun toweringValor() = card(
        name = "Towering Valor",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Strive — This spell costs {1}{G} more to cast for each target beyond the first.
            Any number of target creatures each get +2/+2 until end of turn. Untap those creatures.
        """,
    ) parsesTo abilities(
        strive("{1}{G}"),
        spell(pump(target("creatures"), 2, 2), untapIt(target("creatures")), targets = listOf(anyCreatures)),
    )

    @Test
    fun grimRepast() = card(
        name = "Grim Repast",
        cost = "{B}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{B} more to cast for each target beyond the first.
            Any number of target creatures each get +1/+0 and gain lifelink until end of turn. (Damage dealt by a creature with lifelink also causes its controller to gain that much life.)
        """,
    ) parsesTo abilities(
        strive("{2}{B}"),
        spell(pump(target("creatures"), 1, 0, has(Keyword.Lifelink)), targets = listOf(anyCreatures)),
    )

    @Test
    fun recklessHold() = card(
        name = "Reckless Hold",
        cost = "{R}{W}",
        type = "Sorcery",
        text = """
            Strive — This spell costs {R}{W} more to cast for each target beyond the first.
            Any number of target creatures each get +2/+0 and gain first strike and vigilance until end of turn.
        """,
    ) parsesTo abilities(
        strive("{R}{W}"),
        spell(pump(target("creatures"), 2, 0, has(Keyword.FirstStrike, Keyword.Vigilance)), targets = listOf(anyCreatures)),
    )

    @Test
    fun kindleTheCrowd() = card(
        name = "Kindle the Crowd",
        cost = "{R}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{R} more to cast for each target beyond the first.
            Any number of target creatures each get +2/+0 and gain trample until end of turn.
        """,
    ) parsesTo abilities(
        strive("{2}{R}"),
        spell(pump(target("creatures"), 2, 0, has(Keyword.Trample)), targets = listOf(anyCreatures)),
    )

    // CR 613.1b, 701.26b, 702.10b
    @Test
    fun yokedByFury() = card(
        name = "Yoked by Fury",
        cost = "{1}{R}{R}",
        type = "Sorcery",
        text = """
            Strive — This spell costs {2}{R} more to cast for each target beyond the first.
            Gain control of any number of target creatures until end of turn. Untap those creatures. They gain haste until end of turn.
        """,
    ) parsesTo abilities(
        strive("{2}{R}"),
        spell(untilEndOfTurn(target("creatures"), Mechanic.ControlledBy(Players.You)), untapIt(target("creatures")), gains(target("creatures"), Keyword.Haste),
            targets = listOf(anyCreatures)),
    )

    // CR 508.4: the token was never declared as an attacker
    @Test
    fun beachTheTriremes() = card(
        name = "Beach the Triremes",
        cost = "{W}",
        type = "Sorcery",
        text = """
            Strive — This spell costs {1} more to cast for each target beyond the first.
            Until end of turn, any number of target creatures each gain "Whenever this creature attacks, create a 1/1 white Soldier creature token that's tapped and attacking."
        """,
    ) parsesTo abilities(
        strive("{1}"),
        spell(gains(target("creature"), triggered(attacksSelf, doing(Effect.CreateToken(soldier, n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen)))),
            targets = listOf(slot("creature", creature, min = 0, max = null))),
    )

    // CR 115.1a, 122.1
    @Test
    fun wildsArmory() = card(
        name = "Wilds' Armory",
        cost = "{G}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{G} more to cast for each target beyond the first.
            Choose any number of target creatures. Put a +1/+1 counter on each of them.
        """,
    ) parsesTo abilities(
        strive("{2}{G}"),
        spell(counters(target("creatures")), targets = listOf(anyCreatures)),
    )

    @Test
    fun lockedShields() = card(
        name = "Locked Shields",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Strive — This spell costs {1}{W} more to cast for each target beyond the first.
            Any number of target creatures each gain double strike until end of turn. (They deal both first-strike and regular combat damage.)
        """,
    ) parsesTo abilities(
        strive("{1}{W}"),
        spell(gains(target("creatures"), Keyword.DoubleStrike), targets = listOf(anyCreatures)),
    )

    // CR 707.2, 608.2d: the creature copied is chosen as it resolves; it isn't a target (CR 115.10a)
    @Test
    fun shapeshiftingSurge() = card(
        name = "Shapeshifting Surge",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Strive — This spell costs {1}{U} more to cast for each target beyond the first.
            Choose a creature on the battlefield. Any number of target creatures you control each become a copy of that creature until end of turn.
        """,
    ) parsesTo abilities(
        strive("{1}{U}"),
        spell(
            Step.Choose(Choice.Objects(creature, n(1), n(1)), bind = "chosen", chooser = Players.You),
            untilEndOfTurn(target("creatures"), Mechanic.CopyOf(Objects.Bound("chosen"))),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = null))),
    )

    // CR 608.2f: one move, so no Aura is put into a graveyard first (CR 704.5m); whoever controls the Auras
    @Test
    fun hushTheDevout() = card(
        name = "Hush the Devout",
        cost = "{2}{B}{B}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{B} more to cast for each target beyond the first.
            Exile any number of target creatures and all Auras attached to them.
        """,
    ) parsesTo abilities(
        strive("{2}{B}"),
        spell(move(Objects.Union(listOf(target("creatures"), Objects.AttachmentsOf(target("creatures"), sub("Aura")))), Zone.Exile), targets = listOf(anyCreatures)),
    )

    // CR 707.9b (haste is copiable), 603.7b
    @Test
    fun mirroredBlaze() = card(
        name = "Mirrored Blaze",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Strive — This spell costs {2}{R} more to cast for each target beyond the first.
            Choose any number of target creatures you control. For each of them, create a token that's a copy of that creature, except it has haste. Exile those tokens at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        strive("{2}{R}"),
        spell(
            Step.ForEach(Each.Objects(target("creatures")), bind = "creature", steps = listOf(
                doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Bound("creature"), listOf(CopyException.AddAbilities(listOf(Keyword.Haste)))), n(1), Players.You, bind = "tokens")))),
            delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile)),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = null))),
    )

    // CR 601.2f: the cost counts the targets, whatever their slot is named (it read a slot that didn't exist)
    @Test
    fun reduceToCinders() = card(
        name = "Reduce to Cinders",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Strive — This spell costs {2}{G} more to cast for each target beyond the first.
            Destroy any number of target artifacts and/or enchantments.
        """,
    ) parsesTo abilities(
        strive("{2}{G}"),
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment), min = 0, max = null))),
    )

    // CR 608.2c, 608.2h
    @Test
    fun hourOfTheRiddle() = card(
        name = "Hour of the Riddle",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Strive — This spell costs {1}{U} more to cast for each target beyond the first.
            Exile any number of target creatures. For each creature exiled this way, its controller creates a 4/4 blue Sphinx creature token with flying.
        """,
    ) parsesTo abilities(
        strive("{1}{U}"),
        spell(
            doing(Effect.Move(target("creatures"), Destination(Zone.Exile), preBind = "permanent", postBind = "exiled", arrivedOnly = true)),
            Step.ForEach(Each.Objects(Objects.Bound("permanent")), "each", listOf(doing(Effect.CreateToken(sphinx, n(1), Players.ControllerOf(Objects.Bound("each")))))),
            targets = listOf(slot("creatures", and(creature), min = 0, max = null))),
    )

    @Test
    fun tidecallersRebuke() = card(
        name = "Tidecaller's Rebuke",
        cost = "{U}",
        type = "Instant",
        text = """
            Strive — This spell costs {U} more to cast for each target beyond the first.
            Return any number of target enchantments to their owners' hands.
        """,
    ) parsesTo abilities(
        strive("{U}"),
        spell(move(target("enchantments"), Zone.Hand), targets = listOf(slot("enchantments", enchantment, min = 0, max = null))),
    )

    // CR 601.2f, 701.14a
    @Test
    fun bowmaidensDrill() = card(
        name = "Bowmaidens' Drill",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Strive — This spell costs {G} more to cast for each target beyond the first.
            Until end of turn, any number of target creatures each get +1/+1 and gain "{T}: This creature fights another target creature."
        """,
    ) parsesTo abilities(
        strive("{G}"),
        spell(
            pump(target("creature"), 1, 1, has(activated(cost(tap),
                doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", and(another, creature)))))),
            targets = listOf(slot("creature", creature, min = 0, max = null))),
    )
}
