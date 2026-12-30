package arcanum.parser.sets.frf

import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 04a: abilities that hold only while something is so, a storage land for Dragons, the next spell returned to hand, a creature that passes
 * on the damage it is dealt, and creatures an opponent may keep. */
class FrfChunk04aConditionsAndDamageTest {
    private val storage = CounterKind.Named("storage")
    private val instantOrSorcery = or(instant, sorcery)

    // CR 611.3a, 613.1f: both keywords while your graveyard has a card of each kind
    @Test
    fun emberpathEnforcers() = card(
        name = "Emberpath Enforcers",
        cost = "{3}{R}",
        type = "Creature — Human Monk",
        pt = "5/2",
        text = "This creature has first strike and trample as long as an instant card and a sorcery card are in your graveyard.",
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike, Keyword.Trample), condition = Condition.And(listOf(
            Condition.Exists(inYourGraveyard(instant), atLeast = 1),
            Condition.Exists(inYourGraveyard(sorcery), atLeast = 1),
        ))),
    )

    // CR 601.3d, 702.8a
    @Test
    fun raveningFrostYeti() = card(
        name = "Ravening Frost Yeti",
        cost = "{4}{R}",
        type = "Creature — Yeti",
        pt = "4/4",
        text = "As long as you control a green or blue permanent, you may cast this spell as though it had flash. " +
            "(You may cast it any time you could cast an instant.)",
    ) parsesTo abilities(
        static(Mechanic.InstantSpeed, condition = Condition.Exists(
            and(or(ObjectFilter.OfColor(ColorRef.Literal(Color.Green)), ObjectFilter.OfColor(ColorRef.Literal(Color.Blue))), permanentFilter, you), atLeast = 1)),
    )

    // CR 508.5, 101.2: only the player this creature attacks (or whose planeswalker or battle it attacks)
    @Test
    fun shieldscaleWyrm() = card(
        name = "Shieldscale Wyrm",
        cost = "{4}{W}{W}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            As long as this creature is attacking, defending player can't cast spells.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        playerStatic(Mechanic.CantCast(ObjectFilter.Any), players = Players.DefendingPlayerOf(Objects.Self),
            condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 605.1a, 107.3a, 106.6: X is announced; the mana pays for Dragon spells and abilities of Dragon permanents (CR 109.2)
    @Test
    fun reliquaryOfTheWyrmSpirit() = card(
        name = "Reliquary of the Wyrm Spirit",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Put a storage counter on this land.
            {T}, Remove X storage counters from this land: Add X mana in any combination of colors. Spend this mana only to cast Dragon spells or activate abilities of Dragons.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{1}"), tap), counters(Objects.Self, 1, storage)),
        arcanum.api.Ability.Activated(
            cost(tap, CostPart.RemoveCounters(storage, Value.Announced("X"), CostObjects.Self)),
            Instructions(announced = listOf("X"), steps = listOf(doing(Effect.AddMana(
                ManaProduction(ManaKind.Choose(Value.Announced("X"), combination = true), restriction = or(and(spellFilter, sub("Dragon")),
                    ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(sub("Dragon"), permanentFilter)))),
                Players.You)))),
            anyTime,
        ),
    )

    // CR 611.2f, 614.1a, 608.2n: the next such spell cast from your own hand goes back there as it resolves; CR 702.15b: lifelink on the spells
    @Test
    fun flamesoulAbbess() = card(
        name = "Flamesoul Abbess",
        cost = "{1}{W}",
        type = "Creature — Human Monk",
        pt = "2/2",
        text = """
            Lifelink
            Instant and sorcery spells you control have lifelink.
            {2}{U/R}{U/R}: The next time you cast an instant or sorcery spell from your hand this turn, put that card into your hand instead of into your graveyard as it resolves.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(has(Keyword.Lifelink), affects = Objects.Each(and(instantOrSorcery, spellFilter, you))),
        activated(cost(mana("{2}{U/R}{U/R}")), doing(Effect.ApplyMechanics(
            listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), from = Zone.Stack, to = Zone.Graveyard, resolving = true),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Hand))),
            )),
            Affected.NextSpells(and(instantOrSorcery, spellFilter, ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You), you), 1),
            Duration.EndOfTurn,
        ))),
    )

    // CR 603.7a-c: a delayed trigger each time this turn, once for all the damage dealt at once (CR 603.2c); the creature, not the spell, deals the
    // damage, and "other" is other than it (CR 608.2c)
    @Test
    fun painbond() {
        val it = Objects.EventObject(EventRole.Object)
        card(
            name = "Painbond",
            cost = "{2}{R}",
            type = "Instant",
            text = "Choose target creature. Whenever that creature is dealt damage this turn, it deals that much damage to each other creature and each player.",
        ) parsesTo abilities(
            spell(
                doing(Effect.CreateDelayedTrigger(
                    on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(target("creature"))), per = DamageOccurrence.Recipient)),
                    Instructions(steps = listOf(damage(Value.EventAmount,
                        Recipients(objects = Objects.Each(and(not(ObjectFilter.Is(it)), creature)), players = Players.Each(PlayerFilter.Any)), source = it))),
                    duration = Duration.EndOfTurn, repeats = true,
                )),
                targets = listOf(slot("creature", creature)),
            ),
        )
    }

    // CR 608.2d, 701.21a: that player chooses none to two of their creatures as it resolves and sacrifices their other creatures at once
    @Test
    fun archfiendOfDissolution() {
        val theirs = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer)))
        card(
            name = "Archfiend of Dissolution",
            cost = "{3}{B}{B}",
            type = "Creature — Demon",
            pt = "5/4",
            text = """
                Flying
                At the beginning of each opponent's end step, that player chooses up to two creatures they control, then sacrifices the rest.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            triggered(stepBegins(TurnStep.End, PlayerFilter.Opponent),
                Step.Choose(Choice.Objects(theirs, n(0), n(2)), bind = "kept", chooser = Players.EventPlayer, text = "Choose up to two creatures you control, then sacrifice the rest."),
                doing(Effect.Sacrifice(Objects.Except(Objects.Each(theirs), Objects.Bound("kept"))))),
        )
    }
}
