package arcanum.parser.sets.m13

import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Doubled
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 05: how a permanent enters (tapped, tapped unless, as a copy, with counters, CR 614.1c-d, 614.12) and life gained twice over. */
class M13Chunk05ReplacementTest {
    /** What happens to this permanent as it enters (CR 614.1c-d). */
    private fun asItEnters(modification: Modification): Mechanic =
        Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(modification))

    /** A check land: enters tapped unless you control a land of either type (CR 614.1d; the basic land types, CR 205.3i), then taps for one mana of either colour. */
    private fun checkLand(name: String, types: Pair<String, String>, colors: Pair<String, String>) {
        fun one(type: String) = if (type.first() in "AEIOU") "an $type" else "a $type"
        card(
            name = name, cost = null, type = "Land",
            text = """
                This land enters tapped unless you control ${one(types.first)} or ${one(types.second)}.
                {T}: Add {${colors.first}} or {${colors.second}}.
            """,
        ) parsesTo abilities(
            static(asItEnters(Modification.EntersTapped),
                condition = Condition.Not(Condition.Exists(and(or(sub(types.first), sub(types.second)), you), atLeast = 1))),
            addEither(colors.first, colors.second),
        )
    }

    // CR 707.2, 614.1c, 614.12
    @Test
    fun borrowedCountenance() = card(
        name = "Borrowed Countenance", cost = "{3}{U}", type = "Creature — Shapeshifter", pt = "0/0",
        text = "You may have this creature enter as a copy of any creature on the battlefield.",
    ) parsesTo abilities(static(asItEnters(Modification.EntersAsCopy(of = creature, optional = true))))

    // CR 614.1d, 104.3e
    @Test
    fun portalToOblivionsEnd() = card(
        name = "Portal to Oblivion's End", cost = "{5}", type = "Artifact",
        text = """
            This artifact enters tapped.
            {W}{W}{U}{U}{B}{B}{R}{R}{G}{G}, {T}, Sacrifice this artifact: Target player loses the game.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(mana("{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}"), tap, sacrificeSelf), doing(Effect.LoseGame(Players.Target("player"))),
            targets = listOf(targetPlayer)),
    )

    @Test
    fun wyrmjawPinnacle() = checkLand("Wyrmjaw Pinnacle", "Swamp" to "Mountain", "B" to "R")

    @Test
    fun floodedCharnel() = checkLand("Flooded Charnel", "Island" to "Swamp", "U" to "B")

    @Test
    fun rimeboundCitadel() = checkLand("Rimebound Citadel", "Plains" to "Island", "W" to "U")

    @Test
    fun tanglecleftBluff() = checkLand("Tanglecleft Bluff", "Mountain" to "Forest", "R" to "G")

    @Test
    fun dawnpetalOrchard() = checkLand("Dawnpetal Orchard", "Forest" to "Plains", "G" to "W")

    // CR 614.1c (the counter goes on as it enters), 603.8 (a state trigger), 702.12b (sacrificed though indestructible)
    @Test
    fun reliquaryHusk() {
        val phylactery = CounterKind.Named("phylactery")
        card(
            name = "Reliquary Husk", cost = "{B}{B}{B}", type = "Creature — Zombie", pt = "5/5",
            text = """
                Indestructible
                As this creature enters, put a phylactery counter on an artifact you control.
                When you control no permanents with phylactery counters on them, sacrifice this creature.
            """,
        ) parsesTo abilities(
            Keyword.Indestructible,
            static(asItEnters(Modification.AsEnters(listOf(
                Step.Choose(Choice.Objects(and(artifact, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
                counters(Objects.Bound("chosen"), 1, phylactery))))),
            triggered(Trigger.State(Condition.Not(Condition.Exists(and(permanentFilter, ObjectFilter.HasCounter(phylactery, 1), you), atLeast = 1))),
                sacrificeIt),
        )
    }

    // CR 107.3m (the X it was cast with), 701.10e (doubling counters), 613.1f
    @Test
    fun everdoublingHydra() = card(
        name = "Everdoubling Hydra", cost = "{X}{G}{G}", type = "Creature — Hydra", pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            At the beginning of your upkeep, double the number of +1/+1 counters on this creature.
            This creature has trample as long as it has ten or more +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(asItEnters(Modification.EntersWithCounters(p1p1, Value.CastX(of = Objects.Self)))),
        triggered(yourUpkeep, doing(Effect.Action(KeywordAction.Double(Doubled.Counters(Objects.Self, p1p1))))),
        static(has(Keyword.Trample), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 10))),
    )

    // CR 614.1a, 119.10: lifelink's gain is doubled as any other is
    @Test
    fun rhinarLifemender() = card(
        name = "Rhinar Lifemender", cost = "{3}{W}", type = "Creature — Rhino Monk", pt = "1/5",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            If you would gain life, you gain twice that much life instead.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(Mechanic.Replacement(EventPattern.GainLife(PlayerFilter.You), modify = listOf(Modification.MultiplyAmount(2)))),
    )
}
