package arcanum.parser.sets.hou

import arcanum.api.Affected
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * HOU chunk 01, cycling: the invented names carry the oracle text of Hollow One, Imaginary Threats, the five Deserts of the cycle (Desert of
 * the Fervent, the Glorified, the Indomitable, the Mindful, the True), Inferno Jet, Nimble Obstructionist, Vile Manifestation and Without
 * Weakness.
 */
class HouChunk01CyclingTest {
    private val opponentOrPlaneswalker = TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent),
        min = n(1), max = n(1))

    // CR 601.2f: {2} less for each card you've discarded this turn; CR 702.29a, 702.29c: cycling a card discards it, so a cycled card is one
    // of those, counted once (CR 702.29d)
    @Test
    fun emptiedGolem() = card(
        name = "Emptied Golem",
        cost = "{5}",
        type = "Artifact Creature — Golem",
        pt = "4/4",
        text = """
            This spell costs {2} less to cast for each card you've cycled or discarded this turn.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!,
            Value.EventsThisTurn(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You), Measure.Objects)))),
        cycling("{2}"),
    )

    // CR 508.1d: an attack requirement for this turn; CR 502.3: they stay tapped through that player's next untap step; CR 611.2c: neither
    // changes characteristics, so both cover whatever creatures that player controls at the time
    @Test
    fun illusoryDangers() {
        val theirs = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))
        card(
            name = "Illusory Dangers",
            cost = "{2}{U}{U}",
            type = "Instant",
            text = """
                Creatures target opponent controls attack this turn if able. During that player's next untap step, creatures they control don't untap.
                Cycling {2} ({2}, Discard this card: Draw a card.)
            """,
        ) parsesTo abilities(
            spell(
                untilEndOfTurn(Objects.Each(theirs), Mechanic.MustAttack()),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Each(theirs)),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.Target("opponent")))),
                targets = listOf(targetOpponent),
            ),
            cycling("{2}"),
        )
    }

    /** A Desert of the cycle: enters tapped (CR 614.1d), taps for [color] (CR 605.1a), cycles for {1}[color] (CR 702.29a). */
    private fun desert(name: String, color: String) = card(
        name = name,
        cost = null,
        type = "Land — Desert",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
            Cycling {1}{$color} ({1}{$color}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{$color}"),
        cycling("{1}{$color}"),
    )

    // CR 614.1d, 605.1a, 702.29a
    @Test
    fun dunesOfAsh() = desert("Dunes of Ash", "R")

    // CR 614.1d, 605.1a, 702.29a
    @Test
    fun dunesOfGloom() = desert("Dunes of Gloom", "B")

    // CR 614.1d, 605.1a, 702.29a
    @Test
    fun dunesOfVigor() = desert("Dunes of Vigor", "G")

    // CR 614.1d, 605.1a, 702.29a
    @Test
    fun dunesOfInsight() = desert("Dunes of Insight", "U")

    // CR 614.1d, 605.1a, 702.29a
    @Test
    fun dunesOfValor() = desert("Dunes of Valor", "W")

    // CR 120.3a, 120.3c: 6 damage to an opponent or a planeswalker
    @Test
    fun pyreGeyser() = card(
        name = "Pyre Geyser",
        cost = "{5}{R}",
        type = "Sorcery",
        text = """
            Pyre Geyser deals 6 damage to target opponent or planeswalker.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(damage(6, Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
        cycling("{2}"),
    )

    // CR 702.29c: the trigger of discarding it to pay its cycling cost; CR 701.6a: an activated or triggered ability on the Stack another player
    // controls is countered
    @Test
    fun deftInterceptor() = card(
        name = "Deft Interceptor",
        cost = "{2}{U}",
        type = "Creature — Bird Wizard",
        pt = "3/1",
        text = """
            Flash
            Flying
            Cycling {2}{U} ({2}{U}, Discard this card: Draw a card.)
            When you cycle this card, counter target activated or triggered ability you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        cycling("{2}{U}"),
        triggered(youCycleThis, doing(Effect.Counter(target("ability"))), targets = listOf(slot("ability", and(or(
            and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = arcanum.api.AbilityKind.Activated)),
            and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = arcanum.api.AbilityKind.Triggered)),
        ), notYours)))),
    )

    // CR 613.4c: +1/+0 for each card with cycling in your graveyard; CR 702.29f: a card with typecycling is one
    @Test
    fun foulEmanation() = card(
        name = "Foul Emanation",
        cost = "{1}{B}",
        type = "Creature — Horror",
        pt = "0/4",
        text = """
            This creature gets +1/+0 for each card with cycling in your graveyard.
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(inYourGraveyard(cardFilter, kw(Keyword.Cycling.Kind))), n(0))),
        cycling("{2}"),
    )

    // CR 702.12b: indestructible until end of turn on a creature you control
    @Test
    fun beyondFrailty() = card(
        name = "Beyond Frailty",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            Target creature you control gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it. If its toughness is 0 or less, it still dies.)
            Cycling {2} ({2}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creatureYouControl))),
        cycling("{2}"),
    )
}
