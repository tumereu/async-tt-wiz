package arcanum.parser.sets.avr

import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AVR chunk 04c: the spells a counterspell may target, a creature destroyed with its Equipment, draws by counters, a reveal that keeps two types. */
class AvrChunk04cCountersDestructionAndRevealsTest {
    private val charge = CounterKind.Named("charge")
    private val eachPlayer = Players.Each(PlayerFilter.Any)
    private val chargesOnThis = Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single)

    /** A cast spell with exactly [earlier] spells cast before it this turn, by whichever players. */
    private fun castAfter(earlier: Int): ObjectFilter =
        and(spellFilter, ObjectFilter.WasCast(), ObjectFilter.Where(Condition.Compare(Value.SpellsCastBefore(Objects.Tested), Comparison.Equal, n(earlier))))

    // CR 115.9b: any player is among its targets, the caster of this spell too
    @Test
    fun deftRetort() = card(
        name = "Deft Retort",
        cost = "{U}",
        type = "Instant",
        text = "Counter target spell that targets a player.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(players = eachPlayer)))),
        ),
    )

    // CR 115.9b, 102.2: the same with an opponent
    @Test
    fun deftRebuke() = card(
        name = "Deft Rebuke",
        cost = "{U}",
        type = "Instant",
        text = "Counter target spell that targets an opponent.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(players = Players.Each(PlayerFilter.Opponent))))),
        ),
    )

    // CR 601.2i, 707.10: the turn's spells of all players are counted together, and a copy wasn't cast
    @Test
    fun doubtTheEncore() = card(
        name = "Doubt the Encore",
        cost = "{1}{U}",
        type = "Instant",
        text = "Counter target spell that's the second spell cast this turn.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", castAfter(1))),
        ),
    )

    // CR 701.8a, 115.1: one target, and everything destroyed at once
    @Test
    fun snaredByWeavers() = card(
        name = "Snared by Weavers",
        cost = "{2}{G}",
        type = "Instant",
        text = "Destroy target creature with flying and all Equipment attached to that creature.",
    ) parsesTo abilities(
        spell(
            destroy(Objects.Union(listOf(target("creature"), Objects.AttachmentsOf(target("creature"), equipment)))),
            targets = listOf(slot("creature", and(creature, kw(Keyword.Flying)))),
        ),
    )

    // CR 121.2, 608.2h
    @Test
    fun atlasOfFarMoons() = card(
        name = "Atlas of Far Moons",
        cost = "{4}",
        type = "Artifact — Book",
        text = """
            {T}: Put a charge counter on this artifact.
            {T}: Each player draws a card for each charge counter on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(tap), counters(Objects.Self, 1, charge)),
        activated(cost(tap), doing(Effect.Draw(eachPlayer, chargesOnThis))),
    )

    // CR 701.20a, 401.4: each card that is either type goes to the hand
    @Test
    fun denExcavation() = card(
        name = "Den Excavation",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Reveal the top two cards of your library. Put all creature and land cards revealed this way into your hand and the rest on the bottom of your " +
            "library in any order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(of = Players.You, count = n(2), fromTop = true), bind = "seen")),
            move(creaturesAndLandsSeen, Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), creaturesAndLandsSeen), Zone.Library, position = -1),
        ),
    )

    private val creaturesAndLandsSeen = Objects.Where(Objects.Bound("seen"), or(creature, land))
}
