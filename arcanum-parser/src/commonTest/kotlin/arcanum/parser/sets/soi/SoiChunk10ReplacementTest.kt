package arcanum.parser.sets.soi

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 10: lands that enter tapped, always or unless a card of one of two land types is revealed, and creatures
 * that enter tapped or with counters. The test cards are invented (D15).
 */
class SoiChunk10ReplacementTest {
    private val asThisEnters = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)

    /** "As this land enters, you may reveal a [a] or [b] card from your hand. If you don't, this land enters tapped." */
    private fun revealLand(name: String, a: String, b: String, manaA: String, manaB: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            As this land enters, you may reveal ${if (a == "Island") "an" else "a"} $a or $b card from your hand. If you don't, this land enters tapped.
            {T}: Add {$manaA} or {$manaB}.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(asThisEnters, modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(
                Choice.Objects(and(or(sub(a), sub(b)), inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
                bind = "revealed",
                chooser = Players.You,
            ),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            ifThen(Condition.Not(Condition.NonEmpty("revealed")), Step.Modify(Modification.EntersTapped)),
        ))))),
        addEither(manaA, manaB),
    )

    // CR 614.1c, 614.12a: the choice is made before it enters; CR 205.3i: "Island card" is any card with that land type
    @Test
    fun drownedInlet() = revealLand("Drowned Inlet", "Island", "Swamp", "U", "B")

    // CR 614.1c, 614.12a
    @Test
    fun cinderHollows() = revealLand("Cinder Hollows", "Swamp", "Mountain", "B", "R")

    // CR 614.1c, 614.12a
    @Test
    fun palisadeHamlet() = revealLand("Palisade Hamlet", "Forest", "Plains", "G", "W")

    // CR 614.1c, 614.12a
    @Test
    fun boarsTrace() = revealLand("Boar's Trace", "Mountain", "Forest", "R", "G")

    // CR 614.1c, 614.12a
    @Test
    fun quaysideBurg() = revealLand("Quayside Burg", "Plains", "Island", "W", "U")

    /** "This land enters tapped." and one mana of either colour. */
    private fun tappedLand(name: String, manaA: String, manaB: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$manaA} or {$manaB}.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither(manaA, manaB),
    )

    // CR 614.1c
    @Test
    fun gloomvaultChapel() = tappedLand("Gloomvault Chapel", "W", "B")

    // CR 614.1c
    @Test
    fun rottingArboretum() = tappedLand("Rotting Arboretum", "B", "G")

    // CR 614.1c
    @Test
    fun stormtopTarn() = tappedLand("Stormtop Tarn", "U", "R")

    // CR 614.1c
    @Test
    fun crumblingStonepit() = tappedLand("Crumbling Stonepit", "R", "W")

    // CR 614.1c
    @Test
    fun thicketRill() = tappedLand("Thicket Rill", "G", "U")

    // CR 614.1c, 122.6a (enters with counters); CR 109.2a: a "Zombie card" in the graveyard needn't be a creature; CR 109.2b (Zombie spell)
    @Test
    fun gravetideBehemoth() = card(
        name = "Gravetide Behemoth",
        cost = "{2}{B}",
        type = "Creature — Zombie Giant",
        pt = "2/2",
        text = """
            This creature enters with a +1/+1 counter on it for each Zombie card in your graveyard.
            Whenever you cast a Zombie spell, create a tapped 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(asThisEnters, modify = listOf(
            Modification.EntersWithCounters(p1p1, count(inYourGraveyard(sub("Zombie"))))))),
        triggered(youCast(sub("Zombie")), doing(Effect.CreateToken(zombie, n(1), Players.You, tapped = true))),
    )

    // CR 614.1c, 502.3: only the next untap step of the player who controls the creature
    @Test
    fun sewnMangler() = card(
        name = "Sewn Mangler",
        cost = "{2}{U}",
        type = "Creature — Zombie Horror",
        pt = "2/3",
        text = """
            This creature enters tapped.
            When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(
            entersSelf,
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls)),
        ),
    )
}
