package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.DamageOccurrence
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 11: flavor words before triggered, activated and static abilities, a second "up to one other target" pump that also grants a
 * keyword, returning every card exiled with this for a life each, draws replaced by face-down exile, and a target card exiled with this
 * put into its owner's graveyard. The test cards are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk11FlavorWordsTest {
    private val exiledWithThis = Objects.Where(Objects.Remembered("exiled"), ObjectFilter.InZone(Zone.Exile))

    // CR 207.2c (a flavor word has no rules meaning), 509.1b (can't be blocked)
    @Test
    fun guildhallPickpocket() = card(
        name = "Guildhall Pickpocket",
        cost = "{1}{U}",
        type = "Creature — Orc Rogue",
        pt = "1/1",
        text = """
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
            Cunning Action — {3}{U}: This creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, counters(Objects.Self, n(1))),
        activated(cost(mana("{3}{U}")), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked), abilityWord = "Cunning Action"),
    )

    // CR 207.2c, 120.3 (damage to each opponent)
    @Test
    fun emberWyrmOfTheCrags() = card(
        name = "Ember Wyrm of the Crags",
        cost = "{4}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Fire Breath — When this creature enters, it deals 4 damage to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, damage(4, eachOpponent), abilityWord = "Fire Breath"),
    )

    // CR 603.7a (a delayed trigger made by a resolving ability, every time until end of turn), 603.2c (once per creature dealt damage)
    @Test
    fun venomWyrmOfTheFens() = card(
        name = "Venom Wyrm of the Fens",
        cost = "{4}{G}{G}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Poison Breath — When this creature enters, until end of turn, whenever a creature an opponent controls is dealt damage, destroy it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            entersSelf,
            doing(Effect.CreateDelayedTrigger(
                trigger = on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = creatureOpponentControls), per = DamageOccurrence.Recipient)),
                instructions = Instructions(steps = listOf(destroy(Objects.EventObject(EventRole.Object)))),
                duration = Duration.EndOfTurn,
                repeats = true,
            )),
            abilityWord = "Poison Breath",
        ),
    )

    // CR 207.2c, 115.1 (a target dealt damage this turn)
    @Test
    fun spinetailProwler() = card(
        name = "Spinetail Prowler",
        cost = "{3}{B}",
        type = "Creature — Manticore",
        pt = "2/1",
        text = """
            Flash
            Flying
            Tail Spikes — When this creature enters, destroy target creature an opponent controls that was dealt damage this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash, Keyword.Flying,
        triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", and(creature, opponents,
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object)))), abilityWord = "Tail Spikes"),
    )

    // CR 614.1a, 614.6 (a draw replaced by exiling the top card face down, 406.3), 607.2a (those are the cards exiled with it), 119.3 (a life
    // for each card returned)
    @Test
    fun malvorothTheContractor() = card(
        name = "Malvoroth the Contractor",
        cost = "{4}{B}{B}",
        type = "Legendary Creature — Devil God",
        pt = "6/6",
        text = """
            Binding Contract — If you would draw a card, exile the top card of your library face down instead.
            {B}{B}{B}: Draw seven cards.
            {B}: Return all cards exiled with Malvoroth to their owner's hand and you lose that much life.
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You), instead = Instructions(steps = listOf(
                doing(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
                doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            )))),
            affects = Affected.Objects(Objects.Self),
            abilityWord = "Binding Contract",
        ),
        activated(cost(mana("{B}{B}{B}")), draw(7)),
        activated(cost(mana("{B}")),
            doing(Effect.Move(exiledWithThis, Destination(Zone.Hand), postBind = "returned")),
            doing(Effect.LoseLife(Players.You, Value.Count(Objects.Bound("returned"))))),
    )

    // CR 207.2c, 121.1
    @Test
    fun featheredMauler() = card(
        name = "Feathered Mauler",
        cost = "{3}{G}{G}",
        type = "Creature — Bird Bear",
        pt = "4/4",
        text = """
            Trample
            Keen Senses — When this creature enters, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, draw(1), abilityWord = "Keen Senses"),
    )

    // CR 610.3 (exiled until this leaves), 607.2a (the cards exiled with it, looked for in exile), 107.3a (X of the cost in the target)
    @Test
    fun quiveringGelBlock() = card(
        name = "Quivering Gel Block",
        cost = "{2}{B}{B}",
        type = "Creature — Ooze",
        pt = "4/3",
        text = """
            Engulf — When this creature enters, exile target non-Ooze creature an opponent controls until this creature leaves the battlefield.
            Dissolve — {X}{B}: Put target creature card with mana value X exiled with this creature into its owner's graveyard.
        """,
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("creature", and(not(sub("Ooze")), creature, opponents))),
            abilityWord = "Engulf",
        ),
        Ability.Activated(
            cost(mana("{X}{B}")),
            Instructions(
                targets = listOf(slot("card", and(creature, ObjectFilter.ManaValue(arcanum.api.Comparison.Equal, Value.Announced("X")),
                    ObjectFilter.InZone(Zone.Exile), ObjectFilter.Is(Objects.Remembered("exiled"))))),
                steps = listOf(move(target("card"), Zone.Graveyard)),
                announced = listOf("X"),
            ),
            anyTime,
            abilityWord = "Dissolve",
        ),
    )

    // CR 613.1b (control changed for as long as you control this, 611.2b)
    @Test
    fun thoughtDevourerOfIx() = card(
        name = "Thought Devourer of Ix",
        cost = "{3}{U}{U}",
        type = "Creature — Horror",
        pt = "3/3",
        text = "Dominate Monster — When this creature enters, gain control of target creature for as long as you control this creature.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("creature", creature)),
            abilityWord = "Dominate Monster",
        ),
    )

    // CR 207.2c, 613.4c
    @Test
    fun causticWyrmOfTheBog() = card(
        name = "Caustic Wyrm of the Bog",
        cost = "{5}{B}{B}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Acid Breath — When this creature enters, target creature an opponent controls gets -3/-3 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, pump(target("creature"), -3, -3), targets = listOf(slot("creature", creatureOpponentControls)), abilityWord = "Acid Breath"),
    )

    // CR 207.2c, 613.4c, 613.1f
    @Test
    fun steadfastOrcChampion() = card(
        name = "Steadfast Orc Champion",
        cost = "{4}{W}",
        type = "Creature — Orc Knight",
        pt = "4/4",
        text = "Beacon of Hope — When this creature enters, creatures you control get +1/+1 and gain vigilance until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Vigilance)), abilityWord = "Beacon of Hope"),
    )

    // CR 115.3 ("other": not the first target), 115.6 (up to one: none is legal), 613.4c, 613.1f
    @Test
    fun rallyingGambit() = card(
        name = "Rallying Gambit",
        cost = "{2}{W}",
        type = "Instant",
        text = "Target creature gets +2/+0 and gains first strike until end of turn. Up to one other target creature gets +0/+2 and gains lifelink until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 0, has(Keyword.FirstStrike)),
            pump(target("other creature"), 0, 2, has(Keyword.Lifelink)),
            targets = listOf(slot("creature", creature), slot("other creature", creature, min = 0).copy(distinctFrom = listOf("creature"))),
        ),
    )

    // CR 207.2c, 505.1 (beginning of combat on your turn)
    @Test
    fun courageChanter() = card(
        name = "Courage Chanter",
        cost = "{2}{R}",
        type = "Creature — Tiefling Bard",
        pt = "2/3",
        text = "Combat Inspiration — At the beginning of combat on your turn, target creature you control gets +1/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 1, 0), targets = listOf(slot("creature", creatureYouControl)),
            abilityWord = "Combat Inspiration"),
    )

    // CR 207.2c, 115.6
    @Test
    fun galeCultSpirit() = card(
        name = "Gale-Cult Spirit",
        cost = "{4}{U}{U}",
        type = "Creature — Elemental",
        pt = "2/5",
        text = """
            Flying
            Whirlwind — When this creature enters, return up to one other target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(another, creature), min = 0)),
            abilityWord = "Whirlwind"),
    )

    // CR 701.23a (search), 701.24a (shuffle, the found card put on top afterwards)
    @Test
    fun starTouchedAcolyte() = card(
        name = "Star-Touched Acolyte",
        cost = "{2}{W}",
        type = "Creature — Human Elf Cleric",
        pt = "3/2",
        text = "Divine Intervention — When this creature enters, you may search your library for an enchantment card, reveal it, then shuffle and put that card on top.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.May(
                steps = listOf(
                    doing(Effect.Search(library = Players.You, filter = enchantment, max = n(1), reveal = true, zones = listOf(Zone.Library),
                        bind = "found", searcher = Players.You)),
                    doing(Effect.Shuffle(library = Players.You, except = Objects.Bound("found"))),
                    doing(Effect.Move(objects = Objects.Bound("found"), to = Destination(zone = Zone.Library, libraryPosition = 0))),
                ),
                player = Players.You,
            ),
            abilityWord = "Divine Intervention",
        ),
    )

    // CR 207.2c, 701.26a (tap)
    @Test
    fun halfOrcAscetic() = card(
        name = "Half-Orc Ascetic",
        cost = "{3}{W}",
        type = "Creature — Human Elf Monk",
        pt = "1/4",
        text = """
            Vigilance
            Stunning Strike — {1}{W}, {T}: Tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature)), abilityWord = "Stunning Strike"),
    )

    // CR 502.3 (doesn't untap during its controller's next untap step)
    @Test
    fun frostWyrmOfThePeaks() = card(
        name = "Frost Wyrm of the Peaks",
        cost = "{4}{W}{W}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Cold Breath — When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            entersSelf,
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls)),
            abilityWord = "Cold Breath",
        ),
    )
}
