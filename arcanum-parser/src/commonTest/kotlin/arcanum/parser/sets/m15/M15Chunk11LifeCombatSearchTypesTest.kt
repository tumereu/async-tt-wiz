package arcanum.parser.sets.m15

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M15 chunk 11: life lost, blocking and attacking restrictions, counters, replacements as a creature enters, cards revealed, libraries
 * searched, power and toughness set by lands, types and untapping. The cards are invented, with the real cards' oracle text. */
class M15Chunk11LifeCombatSearchTypesTest {
    private val x: Value = Value.Announced("X")
    private val castX: Value = Value.CastX(of = Objects.Self)
    private val entersEvent = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    private fun asItEnters(modification: Modification) = static(Mechanic.Replacement(entersEvent, modify = listOf(modification)))
    private fun yourLands(type: String): Mechanic = Mechanic.SetPowerToughness(count(and(sub(type), you)), count(and(sub(type), you)))

    // ---- Life lost

    // CR 508.5: the player that Sliver attacks
    @Test
    fun drainingSliver() = card(
        name = "Draining Sliver",
        cost = "{1}{B}",
        type = "Creature — Sliver",
        pt = "1/1",
        text = "Whenever a Sliver you control attacks, defending player loses 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(sub("Sliver"), you))), loseLife(1, Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)))),
    )

    // CR 603.6a, 119.3
    @Test
    fun bileWingedHorror() = card(
        name = "Bile-Winged Horror",
        cost = "{2}{B}",
        type = "Creature — Phyrexian Horror",
        pt = "3/3",
        text = """
            Flying
            When this creature enters, you lose 3 life.
        """,
    ) parsesTo abilities(Keyword.Flying, triggered(entersSelf, loseLife(3)))

    // ---- Combat

    // CR 509.1b
    @Test
    fun tramplingRhinoceros() = card(
        name = "Trampling Rhinoceros",
        cost = "{3}{G}{G}",
        type = "Creature — Rhino",
        pt = "4/4",
        text = "This creature can't be blocked by more than one creature.",
    ) parsesTo abilities(static(Mechanic.MaximumBlockers(1)))

    // CR 508.1d: the others, not this one; CR 608.2h: any other attacking Goblin, counted as the ability resolves
    @Test
    fun goblinMobBoss() = card(
        name = "Goblin Mob-Boss",
        cost = "{2}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = """
            Other Goblin creatures you control attack each combat if able.
            At the beginning of combat on your turn, create a 1/1 red Goblin creature token with haste.
            Whenever this creature attacks, it gets +1/+0 until end of turn for each other attacking Goblin.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack(), affects = Objects.Each(and(another, sub("Goblin"), creature, you))),
        triggered(beginningOfCombatOnYourTurn, create(creatureToken("Goblin", listOf(Color.Red), 1, 1, listOf(Keyword.Haste)))),
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(another, attacking, sub("Goblin"))), n(0)))),
    )

    // CR 508.1d, 509.1b
    @Test
    fun relentlessRamEngine() = card(
        name = "Relentless Ram Engine",
        cost = "{4}",
        type = "Artifact Creature — Juggernaut",
        pt = "5/3",
        text = """
            This creature attacks each combat if able.
            This creature can't be blocked by Walls.
        """,
    ) parsesTo abilities(static(Mechanic.MustAttack()), static(Mechanic.CantBeBlockedBy(sub("Wall"))))

    // ---- Counters

    // CR 602.1a. Audit (incorrect) of its cost span, a false alarm: a cost part that chooses objects sits at the objects' phrase
    @Test
    fun sanguineHost() = card(
        name = "Sanguine Host",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire",
        pt = "3/3",
        text = "{1}{B}, Sacrifice another creature: Put a +1/+1 counter on this creature and you gain 2 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, creature))), counters(Objects.Self), gainLife(2)),
    )

    // CR 107.3a, 602.2b: X is announced and paid in counters
    @Test
    fun pettyTormentor() = card(
        name = "Petty Tormentor",
        cost = "{B}",
        type = "Creature — Human Assassin",
        pt = "1/1",
        text = """
            {B}, {T}, Pay 1 life: Put a +1/+1 counter on this creature.
            {2}{B}, {T}, Remove X +1/+1 counters from this creature: It deals X damage to target creature.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{B}"), tap, CostPart.PayLife(n(1))), counters(Objects.Self)),
        Ability.Activated(
            cost(mana("{2}{B}"), tap, CostPart.RemoveCounters(p1p1, x, from = CostObjects.Self)),
            Instructions(targets = listOf(slot("creature", creature)), steps = listOf(damage(x, toObjects(target("creature")))), announced = listOf("X")),
            anyTime,
        ),
    )

    // CR 603.4, 119.3: whether any opponent lost life during the previous turn
    @Test
    fun banquetOfTheFallen() = card(
        name = "Banquet of the Fallen",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "At the beginning of each upkeep, if an opponent lost life last turn, put a +1/+1 counter on target creature you control.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), counters(target("creature")),
            targets = listOf(slot("creature", creatureYouControl)),
            interveningIf = Condition.HappenedLastTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)),
    )

    // CR 608.2h: its power as it last existed on the battlefield
    @Test
    fun wallOfSeveredArms() = card(
        name = "Wall of Severed Arms",
        cost = "{2}{B}",
        type = "Creature — Zombie Wall",
        pt = "0/3",
        text = """
            Defender (This creature can't attack.)
            Whenever you gain life, put a +1/+1 counter on this creature.
            {5}{B}{B}, Sacrifice this creature: Target player loses X life, where X is this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), counters(Objects.Self)),
        activated(cost(mana("{5}{B}{B}"), sacrificeSelf), doing(Effect.LoseLife(Players.Target("player"), power(Objects.Self))), targets = listOf(targetPlayer)),
    )

    // ---- As it enters

    // CR 614.1d
    @Test
    fun gravefieldCrow() = card(
        name = "Gravefield Crow",
        cost = "{2}{B}",
        type = "Creature — Zombie Bird",
        pt = "2/2",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            This creature enters tapped.
        """,
    ) parsesTo abilities(Keyword.Flying, entersTapped)

    // CR 614.1c, 707.9a: the ability is part of the copy
    @Test
    fun shiftingPretender() = card(
        name = "Shifting Pretender",
        cost = "{4}{U}",
        type = "Creature — Shapeshifter",
        pt = "0/0",
        text = "You may have this creature enter as a copy of a creature you control, except it has \"{2}{U}{U}: Return this creature to its owner's hand.\"",
    ) parsesTo abilities(
        asItEnters(Modification.EntersAsCopy(creatureYouControl,
            listOf(CopyException.AddAbilities(listOf(activated(manaCost("{2}{U}{U}"), move(Objects.Self, Zone.Hand))))), optional = true)),
    )

    // CR 201.4, 607.2d: the name is kept; CR 113.7: sources in every zone, mana abilities too
    @Test
    fun nullspikeRevoker() = card(
        name = "Nullspike Revoker",
        cost = "{2}",
        type = "Artifact Creature — Phyrexian Horror",
        pt = "2/1",
        text = """
            As this creature enters, choose a nonland card name.
            Activated abilities of sources with the chosen name can't be activated.
        """,
    ) parsesTo abilities(
        asItEnters(Modification.AsEnters(listOf(Step.Choose(Choice.CardName(nonland), bind = "name", remember = true, chooser = Players.You)))),
        static(Mechanic.CantBeActivated(manaAbilities = true), affects = Objects.Each(and(ObjectFilter.RememberedName("name"),
            ObjectFilter.Or(listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command).map { inZone(it) })))),
    )

    // CR 614.1c, 404.1: every player's graveyard
    @Test
    fun moldgroveScavenger() = card(
        name = "Moldgrove Scavenger",
        cost = "{3}{G}",
        type = "Creature — Fungus Horror",
        pt = "0/0",
        text = "This creature enters with a number of +1/+1 counters on it equal to the number of creature cards in all graveyards.",
    ) parsesTo abilities(asItEnters(Modification.EntersWithCounters(p1p1, count(and(creature, inZone(Zone.Graveyard))))))

    // ---- Cards revealed

    // CR 107.3i, 107.3m: X, in the cast trigger as in the counters it enters with, is the X chosen for this spell; CR 608.2c: the rest is
    // every card revealed but the one put onto the battlefield. Audit (unsure), a real misread: the rest named two sets nothing had bound
    @Test
    fun primordialRootwyrm() = card(
        name = "Primordial Rootwyrm",
        cost = "{X}{G}{G}",
        type = "Creature — Plant Hydra",
        pt = "0/0",
        text = """
            When you cast this spell, reveal the top X cards of your library. You may put a nonland permanent card with mana value X or less from among them onto the battlefield. Then shuffle the rest into your library.
            This creature enters with X +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Is(Objects.Self)),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, castX, fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(and(nonland, permanentCard, ObjectFilter.ManaValue(Comparison.AtMost, castX)), n(0), n(1),
                from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library),
            shuffle),
        asItEnters(Modification.EntersWithCounters(p1p1, castX)),
    )

    // CR 701.20a, 205.4: until a creature card without the supertype legendary
    @Test
    fun marelleMasterShaper() = card(
        name = "Marelle, Master Shaper",
        cost = "{3}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/2",
        text = "{2}{U}, {T}, Sacrifice another creature: Reveal cards from the top of your library until you reveal a nonlegendary creature card. Put that card onto the battlefield and the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{U}"), tap, sacrificeA(and(another, creature))),
            doing(Effect.RevealUntil(and(not(legendary), creature), library = Players.You, count = n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Battlefield),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // ---- Libraries searched

    // CR 701.23, 701.21a: that opponent chooses among their own creatures
    @Test
    fun vorKazrithUnchained() = card(
        name = "Vor Kazrith, Unchained",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Demon",
        pt = "4/4",
        text = """
            Flying, trample
            Whenever an opponent searches their library, that player sacrifices a creature of their choice and loses 10 life.
            Whenever another creature dies, put a +1/+1 counter on Vor Kazrith.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(on(EventPattern.Search(PlayerFilter.Opponent, ownLibrary = true)),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))), n(1), n(1)), bind = "sacrificed",
                chooser = Players.EventPlayer),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            loseLife(10, Players.EventPlayer)),
        triggered(dies(and(another, creature)), counters(Objects.Self)),
    )

    // CR 701.23a
    @Test
    fun sunforgedPilgrim() = card(
        name = "Sunforged Pilgrim",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "1/2",
        text = "When this creature enters, you may search your library for an Aura card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(sub("Aura"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
    )

    // CR 607.2a: the card its first ability exiled
    @Test
    fun troveDragon() = card(
        name = "Trove Dragon",
        cost = "{3}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, you may search your library for an artifact card, exile it, then shuffle.
            When this creature dies, you may put the exiled card into its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(search(artifact), move(Objects.Bound("found"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))), shuffle), Players.You)),
        triggered(diesSelf, Step.May(listOf(move(Objects.Remembered("exiled"), Zone.Hand)), Players.You)),
    )

    // ---- Lands counted, and their types

    // CR 604.3: characteristic-defining, the token's too
    @Test
    fun verdantTwingrove() = card(
        name = "Verdant Twingrove",
        cost = "{5}{G}",
        type = "Creature — Treefolk Warrior",
        pt = "*/*",
        text = """
            Verdant Twingrove's power and toughness are each equal to the number of Forests you control.
            When this creature enters, create a green Treefolk Warrior creature token with "This token's power and toughness are each equal to the number of Forests you control."
        """,
    ) parsesTo abilities(
        static(yourLands("Forest"), characteristicDefining = true),
        triggered(entersSelf, create(TokenSpec.Defined(FaceDefinition("Treefolk Warrior Token", colorIndicator = listOf(Color.Green),
            types = listOf(CardType.Creature), subtypes = listOf(Subtype("Treefolk"), Subtype("Warrior")), power = PrintedNumber.Star(),
            toughness = PrintedNumber.Star(), abilities = listOf(static(yourLands("Forest"), characteristicDefining = true)))))),
    )

    // CR 604.3
    @Test
    fun dreadCharger() = card(
        name = "Dread Charger",
        cost = "{5}{B}",
        type = "Creature — Nightmare Horse",
        pt = "*/*",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Dread Charger's power and toughness are each equal to the number of Swamps you control.
        """,
    ) parsesTo abilities(Keyword.Flying, static(yourLands("Swamp"), characteristicDefining = true))

    // CR 305.6, 305.7: every player's lands keep their own types
    @Test
    fun ormendahlTombOfTheMire() = card(
        name = "Ormendahl, Tomb of the Mire",
        cost = null,
        type = "Legendary Land",
        text = "Each land is a Swamp in addition to its other land types.",
    ) parsesTo abilities(static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Swamp")))), affects = Objects.Each(land)))

    // ---- Tapping and untapping

    // CR 603.2: this creature entering, or another creature you control
    @Test
    fun kelpshoalKitefins() = card(
        name = "Kelpshoal Kitefins",
        cost = "{4}{U}{U}",
        type = "Creature — Fish",
        pt = "3/3",
        text = """
            Flying
            Whenever this creature or another creature you control enters, tap target creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))), tapIt(target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 603.6a: any player's
    @Test
    fun vigilantNightguard() = card(
        name = "Vigilant Nightguard",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = "Whenever another creature enters, untap this creature.",
    ) parsesTo abilities(triggered(enters(and(another, creature)), untapIt(Objects.Self)))
}
