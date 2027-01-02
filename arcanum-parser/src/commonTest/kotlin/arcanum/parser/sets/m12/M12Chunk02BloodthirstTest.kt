package arcanum.parser.sets.m12

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2012 chunk 02: bloodthirst (CR 702.54). */
class M12Chunk02BloodthirstTest {
    // CR 702.54a, 603.2: "it" is the spell that was cast; the ability stays with the permanent it becomes (CR 400.7a)
    @Test
    fun crimsonCourtSovereign() = card(
        name = "Crimson Court Sovereign",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire Warrior",
        pt = "3/3",
        text = """
            Bloodthirst 3 (If an opponent was dealt damage this turn, this creature enters with three +1/+1 counters on it.)
            Flying
            Whenever you cast a Vampire creature spell, it gains bloodthirst 3.
        """,
    ) parsesTo abilities(
        Keyword.Bloodthirst(3),
        Keyword.Flying,
        triggered(youCast(and(sub("Vampire"), creature)),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Bloodthirst(3))), Affected.Objects(Objects.EventObject(EventRole.Object)), Duration.Indefinitely))),
    )

    // CR 702.54a, 702.7
    @Test
    fun cinderfistOgre() = card(
        name = "Cinderfist Ogre",
        cost = "{2}{R}",
        type = "Creature — Ogre Warrior",
        pt = "2/2",
        text = """
            Bloodthirst 1 (If an opponent was dealt damage this turn, this creature enters with a +1/+1 counter on it.)
            First strike (This creature deals combat damage before creatures without first strike.)
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(1), Keyword.FirstStrike)

    // CR 702.54a
    @Test
    fun wrathfulNightStalker() = card(
        name = "Wrathful Night Stalker",
        cost = "{2}{B}",
        type = "Creature — Vampire",
        pt = "3/1",
        text = "Bloodthirst 1 (If an opponent was dealt damage this turn, this creature enters with a +1/+1 counter on it.)",
    ) parsesTo abilities(Keyword.Bloodthirst(1))

    // CR 702.54a, 702.19
    @Test
    fun ruinousHedgeWurm() = card(
        name = "Ruinous Hedge Wurm",
        cost = "{6}{G}",
        type = "Creature — Wurm",
        pt = "6/6",
        text = """
            Bloodthirst 3 (If an opponent was dealt damage this turn, this creature enters with three +1/+1 counters on it.)
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(3), Keyword.Trample)

    // CR 702.54a, 702.9
    @Test
    fun gloamwingBat() = card(
        name = "Gloamwing Bat",
        cost = "{1}{B}",
        type = "Creature — Bat",
        pt = "1/1",
        text = """
            Bloodthirst 1 (If an opponent was dealt damage this turn, this creature enters with a +1/+1 counter on it.)
            Flying
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(1), Keyword.Flying)

    // CR 702.54a, 702.9
    @Test
    fun furnacebornTyrant() = card(
        name = "Furnaceborn Tyrant",
        cost = "{4}{R}{R}{R}",
        type = "Creature — Dragon",
        pt = "6/6",
        text = """
            Bloodthirst 6 (If an opponent was dealt damage this turn, this creature enters with six +1/+1 counters on it.)
            Flying
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(6), Keyword.Flying)

    // CR 702.54a
    @Test
    fun spikehornRavagers() = card(
        name = "Spikehorn Ravagers",
        cost = "{2}{R}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "3/3",
        text = "Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)",
    ) parsesTo abilities(Keyword.Bloodthirst(2))

    // CR 702.54a, 702.14 (islandwalk)
    @Test
    fun mireLurkCrocodile() = card(
        name = "Mire-Lurk Crocodile",
        cost = "{2}{G}",
        type = "Creature — Crocodile",
        pt = "2/2",
        text = """
            Bloodthirst 1 (If an opponent was dealt damage this turn, this creature enters with a +1/+1 counter on it.)
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(1), Keyword.Landwalk(sub("Island"), "Islandwalk"))

    // CR 702.54a, 702.111
    @Test
    fun warcryBerserker() = card(
        name = "Warcry Berserker of Kell",
        cost = "{1}{R}",
        type = "Creature — Human Berserker",
        pt = "1/1",
        text = """
            Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)
            Menace (This creature can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(2), Keyword.Menace)

    // CR 702.54a, 702.15
    @Test
    fun gutterbloodPair() = card(
        name = "Gutterblood Pair",
        cost = "{2}{B}{B}",
        type = "Creature — Vampire",
        pt = "2/2",
        text = """
            Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        """,
    ) parsesTo abilities(Keyword.Bloodthirst(2), Keyword.Lifelink)
}
