package arcanum.parser.sets.dtk

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Ability
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 13: damage, damage by toughness, destroying, drawing and abilities gained. */
class DtkChunk13DamageDestroyDrawAbilitiesTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val dragon: ObjectFilter = sub("Dragon")
    private val withFlying: ObjectFilter = kw(Keyword.Flying.kind)
    private val x: Value = Value.Announced("X")
    private val withP1p1Counter: Condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1))

    // CR 601.2d, 115.1
    @Test
    fun dragonlordVharka() = card(
        name = "Dragonlord Vharka",
        cost = "{5}{R}{G}",
        type = "Legendary Creature — Elder Dragon",
        pt = "8/8",
        text = """
            Flying, trample
            When Dragonlord Vharka enters, it deals 5 damage divided as you choose among any number of target creatures and/or planeswalkers your opponents control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf, damage(Value.DividedShare, toObjects(target("planeswalkers"))),
            targets = listOf(TargetSlot("planeswalkers", TargetKind.Objects(and(or(creature, planeswalker), opponents)), min = n(0), max = null, divided = n(5)))),
    )

    // CR 120.3e, 109.2
    @Test
    fun omenOfTheChase() = card(
        name = "Omen of the Chase",
        cost = "{3}{R}{G}",
        type = "Creature — Dragon",
        pt = "5/3",
        text = """
            Flying
            {2}{R}: This creature deals 1 damage to each creature without flying.
            {2}{G}: This creature deals 1 damage to each other creature with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{2}{R}"), damage(1, toObjects(Objects.Each(and(creature, not(withFlying)))))),
        activated(manaCost("{2}{G}"), damage(1, toObjects(Objects.Each(and(another, creature, withFlying))))),
    )

    // CR 509.3d: once for each creature blocking it
    @Test
    fun vharkanHopeful() = card(
        name = "Vharkan Hopeful",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "Whenever this creature becomes blocked by a creature, this creature deals 1 damage to that creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), creature, perBlocker = true)),
            damage(1, toObjects(Objects.EventObject(EventRole.OtherCombatant)))),
    )

    // CR 115.4, 608.2c
    @Test
    fun sorrinsRage() = card(
        name = "Sorrin's Rage",
        cost = "{4}{R}",
        type = "Instant",
        text = "Sorrin's Rage deals 5 damage to any target. If you control no Dragons, Sorrin's Rage deals 2 damage to you.",
    ) parsesTo abilities(
        spell(damage(5, toAny),
            ifThen(Condition.Not(Condition.Exists(and(dragon, you), atLeast = 1)), damage(2, Recipients(players = Players.You))),
            targets = listOf(anyTarget)),
    )

    // CR 603.2, 115.1
    @Test
    fun stormcragRegent() = card(
        name = "Stormcrag Regent",
        cost = "{2}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever a Dragon you control becomes the target of a spell or ability an opponent controls, this creature deals 3 damage to that player.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.BecomesTarget(and(dragon, you), by = opponents)),
            damage(3, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Source))))),
    )

    // CR 510.1a, 702.3b, 611.2c
    @Test
    fun rampartFormation() = card(
        name = "Rampart Formation",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            Each creature you control assigns combat damage equal to its toughness rather than its power.
            {G}: Target creature with defender can attack this turn as though it didn't have defender.
            {2}{G}: Creatures you control get +0/+1 until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.AssignsDamageByToughness, affects = Objects.Each(creatureYouControl)),
        activated(manaCost("{G}"), untilEndOfTurn(target("creature"), Mechanic.CanAttackDespiteDefender),
            targets = listOf(slot("creature", and(creature, kw(Keyword.Defender.kind))))),
        activated(manaCost("{2}{G}"), pump(Objects.Each(creatureYouControl), 0, 1)),
    )

    // CR 603.4: both conditions, as it enters and as it resolves
    @Test
    fun doomcallerRegent() = card(
        name = "Doomcaller Regent",
        cost = "{5}{B}{B}",
        type = "Creature — Dragon",
        pt = "5/6",
        text = """
            Flying
            When this creature enters, if you cast it from your hand and there are five or more other creatures on the battlefield, destroy all other creatures.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, destroy(Objects.Each(and(another, creature))), interveningIf = Condition.And(listOf(
            Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You),
            Condition.Exists(and(another, creature), atLeast = 5)))),
    )

    // CR 506.4, 105.2
    @Test
    fun waveOfRighteousness() = card(
        name = "Wave of Righteousness",
        cost = "{1}{W}",
        type = "Instant",
        text = "Destroy target black or red creature that's attacking or blocking. You gain 2 life.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), gainLife(2), targets = listOf(slot("permanent", and(
            or(attacking, ObjectFilter.HasStatus(Status.Blocking)), or(ObjectFilter.OfColor(Color.Black), ObjectFilter.OfColor(Color.Red)), creature)))),
    )

    // CR 700.2d
    @Test
    fun wreckAndRuin() = card(
        name = "Wreck and Ruin",
        cost = "{4}{R}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Destroy target artifact.
            • Destroy target land.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("land")), targets = listOf(slot("land", land))),
            min = 1, max = 2,
        ))),
    )

    // CR 107.3a
    @Test
    fun damningPact() = card(
        name = "Damning Pact",
        cost = "{X}{B}{B}",
        type = "Sorcery",
        text = "Target player draws X cards and loses X life.",
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.Target("player"), x)), doing(Effect.LoseLife(Players.Target("player"), x)),
            targets = listOf(targetPlayer), announced = listOf("X")),
    )

    // CR 606.4, 605.1a (a loyalty ability is no mana ability), 701.23d (any number)
    @Test
    fun sorrinUnbroken() = card(
        name = "Sorrin Unbroken",
        cost = "{2}{G}{U}{R}",
        type = "Legendary Planeswalker — Sorrin",
        loyalty = "4",
        text = """
            [+1]: Draw a card, then add one mana of any color.
            [−2]: Create a 4/4 red Dragon creature token with flying.
            [−8]: Search your library for any number of Dragon creature cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
        loyalty(-2, create(creatureToken("Dragon", listOf(Color.Red), 4, 4, listOf(Keyword.Flying)))),
        loyalty(-8,
            doing(Effect.Search(Players.You, and(dragon, creature),
                max = count(and(dragon, creature, inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))),
                zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle),
    )

    // CR 602.5b
    @Test
    fun tapestryOfTheEras() = card(
        name = "Tapestry of the Eras",
        cost = "{4}",
        type = "Artifact",
        text = "{2}, {T}: Draw a card. Activate only if you've cast a noncreature spell this turn.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), draw(1), rules = anyTime.copy(
            condition = Condition.HappenedThisTurn(EventPattern.Cast(not(creature), PlayerFilter.You), atLeast = 1, measure = Measure.Events))),
    )

    // CR 602.1, 603.2
    @Test
    fun breezeScribe() = card(
        name = "Breeze Scribe",
        cost = "{2}{U}",
        type = "Creature — Human Monk",
        pt = "2/1",
        text = """
            {U}, {T}: Draw a card, then discard a card.
            Whenever you cast a noncreature spell, untap this creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{U}"), tap), draw(1), discard(1)),
        triggered(youCast(noncreatureSpell), untapIt(Objects.Self)),
    )

    // CR 611.3a, 702.17
    @Test
    fun ainarArtillerist() = card(
        name = "Ainar Artillerist",
        cost = "{2}{G}",
        type = "Creature — Dog Archer",
        pt = "4/1",
        text = "This creature has reach as long as it has a +1/+1 counter on it. (It can block creatures with flying.)",
    ) parsesTo abilities(static(has(Keyword.Reach), condition = withP1p1Counter))

    // CR 611.3a, 702.4
    @Test
    fun reaversOnslaught() = card(
        name = "Reavers' Onslaught",
        cost = "{3}{R}{R}",
        type = "Enchantment",
        text = "Attacking creatures you control have double strike.",
    ) parsesTo abilities(static(has(Keyword.DoubleStrike), affects = Objects.Each(and(attacking, creature, you))))

    // CR 702.11b, 510.2; audit unsure: false alarm, the engine asks for the order of the cards put on the bottom (CR 401.4), played in
    // DtkChunk13DamageDestroyDrawAbilitiesScenariosTest
    @Test
    fun dragonlordOjuran() = card(
        name = "Dragonlord Ojuran",
        cost = "{3}{W}{U}",
        type = "Legendary Creature — Elder Dragon",
        pt = "5/4",
        text = """
            Flying
            Dragonlord Ojuran has hexproof as long as it's untapped.
            Whenever Dragonlord Ojuran deals combat damage to a player, look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(has(Keyword.Hexproof), condition = Condition.ObjectMatches(Objects.Self, not(tapped))),
        triggered(combatDamageToAPlayer,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1)))),
    )

    // CR 702.20
    @Test
    fun envoyOfDromana() = card(
        name = "Envoy of Dromana",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Vigilance
            Other Warrior creatures you control have vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(has(Keyword.Vigilance), affects = Objects.Each(and(another, sub("Warrior"), creature, you))),
    )

    // CR 611.3a, 702.9
    @Test
    fun dawnstrider() = card(
        name = "Dtk Dawnstrider",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = "This creature has flying as long as it has a +1/+1 counter on it.",
    ) parsesTo abilities(static(has(Keyword.Flying), condition = withP1p1Counter))
}
