package arcanum.parser.sets.dom

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.DamageOccurrence
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 15: attacking each combat if able (CR 508.1d), must be blocked (CR 509.1c), putting counters (CR 122.1), revealing a hand
 * (CR 701.20b), sacrificing (CR 701.21a), tapping and untapping (CR 701.26), triggering an additional time (CR 603.2d).
 */
class DomChunk15AttackCountersTapUntapTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val historic = or(artifact, legendary, sub("Saga"))
    private val opponent = Players.Bound("opponent")

    // CR 508.1d (attacks if able), 509.1b (can't be blocked by Walls)
    @Test
    fun juggernaut() = card(
        name = "Ironclad Rampager",
        cost = "{4}",
        type = "Artifact Creature — Juggernaut",
        pt = "5/3",
        text = """
            This creature attacks each combat if able.
            This creature can't be blocked by Walls.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        static(Mechanic.CantBeBlockedBy(sub("Wall"))),
    )

    // CR 509.1c: a requirement on the defending player's blocks
    @Test
    fun gaeasProtector() = card(
        name = "Grovewarden Decoy",
        cost = "{3}{G}",
        type = "Creature — Elemental Warrior",
        pt = "4/2",
        text = "This creature must be blocked if able.",
    ) parsesTo abilities(
        static(Mechanic.MustBeBlocked),
    )

    // CR 122.1, 608.2c ("that creature" is the target), 702.17 (reach)
    @Test
    fun arborArmament() = card(
        name = "Canopy Bracing",
        cost = "{G}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature. That creature gains reach until end of turn. (It can block creatures with flying.)",
    ) parsesTo abilities(
        spell(counters(target("creature")), gains(target("creature"), Keyword.Reach), targets = listOf(slot("creature", creature))),
    )

    // CR 603.2, 120.3: once per damage event to each of an opponent's creatures; CR 120.2b, 602.2
    @Test
    fun kazarov() = card(
        name = "Vethrin, Bloodline Heir",
        cost = "{5}{B}{B}",
        type = "Legendary Creature — Vampire",
        pt = "4/4",
        text = """
            Flying
            Whenever a creature an opponent controls is dealt damage, put a +1/+1 counter on Vethrin.
            {3}{R}: Vethrin deals 2 damage to target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = creatureOpponentControls), per = DamageOccurrence.Recipient)),
            counters(Objects.Self),
        ),
        activated(cost(mana("{3}{R}")), damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 714.2c, 714.3b: a lore counter put on a Saga triggers its chapter; CR 508.1m, 603.2
    @Test
    fun keldonWarcaller() = card(
        name = "Emberhorn Chanter",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = "Whenever this creature attacks, put a lore counter on target Saga you control.",
    ) parsesTo abilities(
        triggered(attacksSelf, counters(target("Saga"), 1, CounterKind.Lore), targets = listOf(slot("Saga", and(sub("Saga"), you)))),
    )

    // CR 603.6a, 106.1, 605.1a (the amount is the power as the ability resolves)
    @Test
    fun marwyn() = card(
        name = "Ilsa, the Fosterer",
        cost = "{2}{G}",
        type = "Legendary Creature — Elf Druid",
        pt = "1/1",
        text = """
            Whenever another Elf you control enters, put a +1/+1 counter on Ilsa.
            {T}: Add an amount of {G} equal to Ilsa's power.
        """,
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Elf"), you)), counters(Objects.Self)),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!, times = power(Objects.Self))), Players.You))),
    )

    // CR 701.20b (reveal a hand), 701.9b (the chosen card is discarded)
    @Test
    fun divest() = card(
        name = "Strip Holdings",
        cost = "{B}",
        type = "Sorcery",
        text = "Target player reveals their hand. You choose an artifact or creature card from it. That player discards that card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(or(artifact, creature), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("player"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 714.2b (chapters), 701.21a (each opponent sacrifices one of their own, chosen in APNAP order, CR 101.4), 701.9a, 110.2 (under your control)
    @Test
    fun theEldestReborn() = card(
        name = "The Elder Returned",
        cost = "{4}{B}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Each opponent sacrifices a creature or planeswalker of their choice.
            II — Each opponent discards a card.
            III — Put target creature or planeswalker card from a graveyard onto the battlefield under your control.
        """,
    ) parsesTo abilities(
        chapter(1, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", steps = listOf(
            Step.Choose(Choice.Objects(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(opponent))), n(1), n(1)),
                bind = "sacrificed", chooser = opponent),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)),
        chapter(2, discard(1, Players.Each(PlayerFilter.Opponent))),
        chapter(3, move(target("card"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("card", and(or(creature, planeswalker), inZone(Zone.Graveyard))))),
    )

    // CR 700.6 (historic), 603.2 (a cast trigger), 701.26a
    @Test
    fun davenantTrapper() = card(
        name = "Valcourt Snareman",
        cost = "{2}{W}",
        type = "Creature — Human Archer",
        pt = "3/2",
        text = "Whenever you cast a historic spell, tap target creature an opponent controls. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(youCast(historic), tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 701.26a (tapping an untapped permanent), 702.12b, 611.2a
    @Test
    fun drudgeSentinel() = card(
        name = "Crypt Picket",
        cost = "{2}{B}",
        type = "Creature — Skeleton Warrior",
        pt = "2/1",
        text = "{3}: Tap this creature. It gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        activated(cost(mana("{3}")), tapIt(Objects.Self), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 702.8 (flash), 613.1f (loses all abilities, layer 6), 608.2c ("it" is the target)
    @Test
    fun merfolkTrickster() = card(
        name = "Tidepool Deceiver",
        cost = "{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = """
            Flash
            When this creature enters, tap target creature an opponent controls. It loses all abilities until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, tapIt(target("creature")), untilEndOfTurn(target("creature"), Mechanic.LoseAbilities()),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 714.2b ("I, II"), 502.3 (doesn't untap), 611.2b (for as long as you control this Saga), 400.7 (back to the owner's hand)
    @Test
    fun timeOfIce() = card(
        name = "Season of Frost",
        cost = "{3}{U}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Tap target creature an opponent controls. It doesn't untap during its controller's untap step for as long as you control this Saga.
            III — Return all tapped creatures to their owners' hands.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2),
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("creature", creatureOpponentControls))),
        chapter(3, move(Objects.Each(and(tapped, creature)), Zone.Hand)),
    )

    // CR 603.2d (an additional trigger), 603.6a (entering)
    @Test
    fun naban() = card(
        name = "Orrin, Dean of Recursion",
        cost = "{1}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/1",
        text = "If a Wizard you control entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.",
    ) parsesTo abilities(
        static(Mechanic.TriggersAdditionalTime(EventPattern.ZoneChange(and(sub("Wizard"), you), to = Zone.Battlefield), and(permanentFilter, you))),
    )

    // CR 606.3 (loyalty abilities), 115.1d ("up to one"), 701.26b, 500.7 (an extra turn)
    @Test
    fun teferiTimebender() = card(
        name = "Tavrin, Chronobender",
        cost = "{4}{W}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "5",
        text = """
            [+2]: Untap up to one target artifact or creature.
            [−3]: You gain 2 life and draw two cards.
            [−9]: Take an extra turn after this one.
        """,
    ) parsesTo abilities(
        loyalty(2, untapIt(target("permanent")), targets = listOf(slot("permanent", or(artifact, creature), min = 0))),
        loyalty(-3, gainLife(2), draw(2)),
        loyalty(-9, doing(Effect.ExtraTurn(Players.You))),
    )

    // CR 513.1 (end step), 603.2, 701.26b
    @Test
    fun voltaicServant() = card(
        name = "Sparkwire Attendant",
        cost = "{2}",
        type = "Artifact Creature — Construct",
        pt = "1/3",
        text = "At the beginning of your end step, untap target artifact.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), untapIt(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )
}
