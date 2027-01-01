package arcanum.parser.sets.iko

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.Objects
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 11: cost reductions, a counter spell, tokens, damage and destroy spells. Invented names, the real cards' oracle text. */
class IkoChunk11CostsTokensDamageDestroyTest {
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private fun lessIfYouControl(amount: String, filter: ObjectFilter) =
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse(amount)!!, n(1))),
            condition = Condition.Exists(and(creature, filter, you), atLeast = 1))
    private val humanSoldier = creatureToken("Human Soldier", listOf(Color.White), 1, 1)

    // CR 601.2f (a cost reduction that depends on what you control), 400.3 (to its owner's hand), 121.1
    @Test
    fun updraftRebuff() = card(
        name = "Updraft Rebuff", cost = "{3}{U}", type = "Sorcery",
        text = """
            This spell costs {2} less to cast if you control a creature with flying.
            Return target nonland permanent you don't control to its owner's hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        lessIfYouControl("{2}", kw(Keyword.Flying)),
        spell(Step.Do(Effect.Move(target("permanent"), Destination(Zone.Hand))), draw(1),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, notYours)))),
    )

    // CR 601.2f, 702.111 (menace), 611.2 (control until end of turn), 502.3 (untap)
    @Test
    fun fleetingAllegiance() = card(
        name = "Fleeting Allegiance", cost = "{3}{R}", type = "Sorcery",
        text = """
            This spell costs {3} less to cast if you control a creature with menace.
            Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        lessIfYouControl("{3}", kw(Keyword.Menace)),
        spell(
            untilEndOfTurn(Objects.Target("creature"), Mechanic.ControlledBy(Players.You)),
            Step.Do(Effect.Untap(Objects.Target("creature"))),
            gains(Objects.Target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.6a (counter), 115.1 (a spell that targets a permanent you control), 121.1
    @Test
    fun denyTheAimed() = card(
        name = "Deny the Aimed", cost = "{1}{U}", type = "Instant",
        text = """
            Counter target spell that targets a permanent you control.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(Step.Do(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", and(spellFilter, ObjectFilter.Targets(objects = Objects.Each(and(permanentFilter, you))))))),
    )

    // CR 111.2 (create tokens), 111.4 (two tokens with different characteristics)
    // cr 64, CR 701.7a: one instruction creates them at the same time
    @Test
    fun matedPair() = card(
        name = "Mated Pair", cost = "{1}{R}", type = "Sorcery",
        text = "Create a 1/1 red Dinosaur creature token with haste and a 1/1 white Human Soldier creature token.",
    ) parsesTo abilities(
        spell(Step.Simultaneously(listOf(create(creatureToken("Dinosaur", listOf(Color.Red), 1, 1, listOf(Keyword.Haste))), create(humanSoldier)))),
    )

    // CR 700.4 (dies), 111.2
    @Test
    fun hearthCat() = card(
        name = "Hearth Cat", cost = "{W}", type = "Creature — Cat", pt = "1/1",
        text = "When this creature dies, create a 1/1 white Human Soldier creature token.",
    ) parsesTo abilities(triggered(diesSelf, create(humanSoldier)))

    // CR 603.4 (intervening if), 111.2
    @Test
    fun raidingScout() = card(
        name = "Raiding Scout", cost = "{2}{B}", type = "Creature — Human Soldier", pt = "2/3",
        text = "When this creature enters, if you attacked this turn, create a 1/1 white Human Soldier creature token.",
    ) parsesTo abilities(
        triggered(entersSelf, create(humanSoldier),
            interveningIf = Condition.HappenedThisTurn(EventPattern.Attack(you), atLeast = 1, measure = Measure.Events)),
    )

    // CR 602.1 (activated ability), 120.1, 603.6 (untap trigger)
    @Test
    fun sparkImp() = card(
        name = "Spark Imp", cost = "{R}", type = "Creature — Gremlin", pt = "1/1",
        text = """
            {1}, {T}: This creature deals 1 damage to each opponent.
            Whenever you cast a noncreature spell, untap this creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), damage(1, eachOpponent)),
        triggered(youCast(noncreatureSpell), untapIt(Objects.Self)),
    )

    // CR 120.1, 614.6 / 614.1a (exile instead of dying), 603.7 (this turn)
    @Test
    fun thunderTally() = card(
        name = "Thunder Tally", cost = "{1}{R}", type = "Instant",
        text = "Thunder Tally deals damage to target creature or planeswalker equal to the number of instant and sorcery cards in your graveyard. If that creature or planeswalker would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(damage(count(inYourGraveyard(or(instant, sorcery))), toObjects(target("permanent"))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("permanent")), from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn)),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(arcanum.api.CardType.Planeswalker))))),
    )

    // CR 120.4a: excess damage goes to the creature's controller
    @Test
    fun cindersplash() = card(
        name = "Cindersplash", cost = "{2}{R}", type = "Instant",
        text = "Cindersplash deals 4 damage to target creature. Excess damage is dealt to that creature's controller instead.",
    ) parsesTo abilities(
        spell(doing(Effect.DealDamage(toObjects(target("creature")), n(4), Objects.Self, excessTo = Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.4 (dies), 120.3 (damage), 119.1 (gain life)
    @Test
    fun venomTail() = card(
        name = "Venom Tail", cost = "{B}", type = "Creature — Scorpion", pt = "1/2",
        text = "When this creature dies, it deals 2 damage to each opponent and you gain 2 life.",
    ) parsesTo abilities(triggered(diesSelf, damage(2, eachOpponent), gainLife(2)))

    // CR 602.2, 120.3 (any target), 701.21 (sacrifice as a cost)
    @Test
    fun snapTrap() = card(
        name = "Snap Trap", cost = "{1}", type = "Artifact",
        text = """
            Flash
            {4}, {T}, Sacrifice this artifact: It deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        activated(cost(mana("{4}"), tap, sacrificeSelf), damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 701.21 (sacrifice another permanent as a cost), 120.3
    @Test
    fun weaponizeTheHerd() = card(
        name = "Arm the Herd", cost = "{R}", type = "Enchantment",
        text = "{2}, Sacrifice a creature: This enchantment deals 2 damage to any target.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), sacrificeA(creature)), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 701.8 (destroy), 122.1b (a menace counter), 608.2d (the creature you control is chosen on resolution, not targeted)
    @Test
    fun bloodCoagulate() = card(
        name = "Blood Coagulate", cost = "{3}{B}", type = "Instant",
        text = "Destroy target creature. Put a menace counter on a creature you control. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        spell(destroy(target("creature")),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.PutCounters(Objects.Bound("chosen"), arcanum.api.CounterKind.Keyword(Keyword.Menace.kind), n(1))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.8, 122.1 (counters), 115.1 (no counters on it)
    @Test
    fun lifelessAct() = card(
        name = "Lifeless Act", cost = "{1}{B}", type = "Instant",
        text = """
            Choose one —
            • Destroy target creature with no counters on it.
            • Remove up to three counters from target creature.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, not(ObjectFilter.HasCounter(null, atLeast = 1)))))),
            mode(Step.Choose(Choice.Number(n(0), n(3)), bind = "removed", chooser = Players.You),
                doing(Effect.RemoveCounters(target("creature"), null, Value.Bound("removed"))),
                targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 701.8, 700.4 / 120.1 (dealt damage this turn), 702.36 (flash)
    @Test
    fun lurkingMarksman() = card(
        name = "Lurking Marksman", cost = "{3}{B}", type = "Creature — Human Assassin", pt = "4/2",
        text = """
            Flash
            When this creature enters, destroy target creature that was dealt damage this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", and(creature,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object))))),
    )

    // CR 701.8, 109.5 (your opponents control), 205.2 (nonland permanents)
    @Test
    fun ruinousEnding() = card(
        name = "Ruinous Ending", cost = "{R}{R}{W}{W}{W}{B}{B}", type = "Sorcery",
        text = "Destroy all nonland permanents your opponents control.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(nonland, permanentFilter, opponents)))),
    )
}
