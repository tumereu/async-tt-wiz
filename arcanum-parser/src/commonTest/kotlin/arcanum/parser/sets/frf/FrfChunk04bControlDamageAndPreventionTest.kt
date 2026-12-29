package arcanum.parser.sets.frf

import arcanum.api.Affected
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Mode
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 04b: two creatures dealing damage by toughness to each other, all creatures of a power taken for a turn, hands discarded and drawn less one, a
 * creature that gives itself away, a card that puts itself from exile onto the battlefield, damage by a card revealed at random, and prevented damage
 * dealt to a creature. */
class FrfChunk04bControlDamageAndPreventionTest {
    private val them = Objects.Bound("them")
    private fun handOf(player: Players) = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player)))
    private fun takeUntilEndOfTurn(which: ObjectFilter): Mode = mode(
        Step.Bind(Objects.Each(which), "them"),
        untilEndOfTurn(them, Mechanic.ControlledBy(Players.You)),
        untapIt(them),
        gains(them, Keyword.Haste))

    // CR 608.2f (both at once), 120.1 (each is the source of its own damage), 115.1a; not a fight (CR 701.14a)
    @Test
    fun toughnessTrial() = card(
        name = "Toughness Trial",
        cost = "{1}{B}{G}",
        type = "Instant",
        text = "Choose target creature you control and target creature an opponent controls. Each of those creatures deals damage equal to its toughness to the other.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Objects(Objects.Union(listOf(target("creature"), target("other creature")))), bind = "source", together = true, steps = listOf(
                doing(Effect.DealDamage(
                    toObjects(Objects.Except(Objects.Union(listOf(target("creature"), target("other creature"))), Objects.Bound("source"))),
                    toughness(Objects.Bound("source")), source = Objects.Bound("source"))))),
            targets = listOf(slot("creature", creatureYouControl), slot("other creature", creatureOpponentControls)),
        ),
    )

    // CR 700.2, 611.2c (the creatures are those there as the effect begins, whatever their power is afterwards), 613.1b
    @Test
    fun ruleOfTheRiot() = card(
        name = "Rule of the Riot",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = """
            Choose one —
            • Gain control of all creatures with power 4 or greater until end of turn. Untap those creatures. They gain haste until end of turn.
            • Gain control of all creatures with power 3 or less until end of turn. Untap those creatures. They gain haste until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            takeUntilEndOfTurn(and(creature, power(Comparison.AtLeast, 4))),
            takeUntilEndOfTurn(and(creature, power(Comparison.AtMost, 3)))))),
    )

    // CR 608.2e (every player discards at once), 107.1b (never less than none), 701.9a
    @Test
    fun penumbralBargain() = card(
        name = "Penumbral Bargain",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Each player discards all the cards in their hand, then draws that many cards minus one.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
            doing(Effect.Discard(Players.Bound("player"), n(1), ObjectFilter.Any, objects = Objects.Each(handOf(Players.Bound("player"))),
                postBind = "discarded")),
            doing(Effect.Draw(Players.Bound("player"), Value.Difference(Value.Count(Objects.Bound("discarded")), n(1))))))),
    )

    // CR 611.2a (no duration: for good), 115.1c (the opponent is a target), 602.5b
    @Test
    fun meekTurncoat() = card(
        name = "Meek Turncoat",
        cost = "{1}{R}",
        type = "Creature — Human Rogue",
        pt = "2/1",
        text = "{T}: Draw two cards. Target opponent gains control of this creature. Activate only during your turn.",
    ) parsesTo abilities(
        activated(cost(tap),
            draw(2),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Target("opponent"))), Affected.Objects(Objects.Self), Duration.Indefinitely)),
            targets = listOf(targetOpponent),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = Condition.YourTurn)),
    )

    // CR 615.5 (the damage is part of the prevention, not a trigger), 615.12 (none for damage that can't be prevented), 615.1, 611.2c (whatever you
    // control as the damage would be dealt), 120.1 (a source is any object); the question is asked after the spell is gone, so it keeps its words
    @Test
    fun harmRedirected() = card(
        name = "Harm Redirected",
        cost = "{5}{W}",
        type = "Instant",
        text = "Prevent all damage that would be dealt to you and permanents you control this turn by sources you don't control. If damage is prevented this way, " +
            "you may have Harm Redirected deal that much damage to target creature.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(
                listOf(Mechanic.Prevention(
                    EventPattern.Damage(ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)),
                        RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You)),
                    additional = Instructions(steps = listOf(
                        ifThen(Condition.Compare(Value.Bound("prevented"), Comparison.Greater, n(0)),
                            Step.May(listOf(damage(Value.Bound("prevented"), toObjects(target("creature")))), player = Players.You,
                                text = "If damage is prevented this way, you may have Harm Redirected deal that much damage to target creature.")))),
                    bind = "prevented")),
                affects = null, duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 113.6m (the ability works only in exile), 508.5 (the defending player), 602.5d
    @Test
    fun tideshaperExile() = card(
        name = "Tideshaper Exile",
        cost = "{4}{U}",
        type = "Creature — Elemental",
        pt = "3/5",
        text = """
            Flying
            Whenever this creature attacks, tap all creatures defending player controls.
            {3}{B/G}{B/G}: Put this card from exile onto the battlefield tapped. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, tapIt(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
        activated(manaCost("{3}{B/G}{B/G}"), doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, tapped = true))), rules = asSorcery,
            functionsIn = listOf(Zone.Exile)),
    )

    // CR 608.2h (its controller and the card's mana value as it resolves), 701.20a, 608.2f (one damage event, the same amount to each)
    @Test
    fun overfriendlyFire() = card(
        name = "Overfriendly Fire",
        cost = "{3}{R}",
        type = "Instant",
        text = "Target creature's controller reveals a card at random from their hand. Overfriendly Fire deals damage to that creature and that player equal to the revealed card's mana value.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Random(Objects.Each(handOf(Players.ControllerOf(target("creature")))), n(1)), bind = "revealed")),
            damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single),
                Recipients(objects = target("creature"), players = Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
