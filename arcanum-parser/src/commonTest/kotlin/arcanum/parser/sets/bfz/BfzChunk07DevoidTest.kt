package arcanum.parser.sets.bfz

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 07: the second part of the devoid cards (CR 702.114): makers of Eldrazi Scions (CR 111.4), ingest (CR 702.115) and cards that look
 * for colorless creatures or spells (CR 105.2c).
 */
class BfzChunk07DevoidTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(arcanum.api.CardType.Planeswalker)
    private val itsController: Players = Players.ControllerOf(target("land"))

    // CR 603.6a, 111.4
    @Test
    fun broodMonitor() = card(
        name = "Clutch Overseer",
        cost = "{4}{G}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create three 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion, n(3))),
    )

    // CR 700.2, 115.3: one or both modes, each with a target of its own; CR 614.1a: exiled instead of dying, whatever kills it this turn
    @Test
    fun brutalExpulsion() = card(
        name = "Savage Eviction",
        cost = "{2}{U}{R}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Choose one or both —
            • Return target spell or creature to its owner's hand.
            • Savage Eviction deals 2 damage to target creature or planeswalker. If that creature or planeswalker would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        devoid,
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", or(spellFilter, creature)))),
            mode(damage(2, toObjects(target("permanent"))), exiledInstead(ObjectFilter.Is(target("permanent"))),
                targets = listOf(slot("permanent", or(creature, planeswalker)))),
            min = 1, max = 2,
        ))),
    )

    // CR 111.4
    @Test
    fun callTheScions() = card(
        name = "Summon the Offspring",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        spell(create(eldraziScion, n(2))),
    )

    // CR 700.4: another creature, a token too; CR 701.22a
    @Test
    fun catacombSifter() = card(
        name = "Ossuary Sifter",
        cost = "{1}{B}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
            Whenever another creature you control dies, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion)),
        triggered(dies(and(another, creature, you)), scry(1)),
    )

    // CR 208.1, 701.13a
    @Test
    fun completeDisregard() = card(
        name = "Utter Indifference",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Exile target creature with power 3 or less.
        """,
    ) parsesTo abilities(
        devoid,
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3))))),
    )

    // CR 608.2h: the land's name and controller as it last existed; CR 701.23b: any number, none too
    @Test
    fun crumbleToDust() = card(
        name = "Grind to Powder",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Exile target nonbasic land. Search its controller's graveyard, hand, and library for any number of cards with the same name as that land and exile them. Then that player shuffles.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            move(target("land"), Zone.Exile),
            doing(Effect.Search(itsController, ObjectFilter.SameNameAs(target("land")),
                max = count(and(ObjectFilter.OwnedBy(PlayerFilter.Is(itsController)), or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(Objects.Bound("found"), Zone.Exile),
            doing(Effect.Shuffle(itsController)),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land))),
        ),
    )

    // CR 702.115a
    @Test
    fun cullingDrone() = card(
        name = "Winnowing Drone",
        cost = "{1}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "2/2",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
    )

    // CR 603.4, 105.2c: "another colorless creature" is a condition of the trigger
    @Test
    fun dominatorDrone() = card(
        name = "Subjugator Drone",
        cost = "{2}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            When this creature enters, if you control another colorless creature, each opponent loses 2 life.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
        triggered(entersSelf, loseLife(2, Players.Each(PlayerFilter.Opponent)),
            interveningIf = Condition.Exists(and(another, colorless, creature, you), atLeast = 1)),
    )

    // CR 205.3m: Eldrazi and Scion are two creature types; CR 602.1a
    @Test
    fun drownerOfHope() = card(
        name = "Smotherer of Hope",
        cost = "{5}{U}",
        type = "Creature — Eldrazi",
        pt = "5/5",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
            Sacrifice an Eldrazi Scion: Tap target creature.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion, n(2))),
        activated(cost(sacrificeA(and(sub("Eldrazi"), sub("Scion")))), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 603.4, 513.1: every player's end step
    @Test
    fun dustStalker() = card(
        name = "Ash Stalker",
        cost = "{2}{B}{R}",
        type = "Creature — Eldrazi",
        pt = "5/3",
        text = """
            Devoid (This card has no color.)
            Haste
            At the beginning of each end step, if you control no other colorless creatures, return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Self, Zone.Hand),
            interveningIf = Condition.Not(Condition.Exists(and(another, colorless, creature, you), atLeast = 1))),
    )

    // CR 603.6a, 111.4
    @Test
    fun eldraziSkyspawner() = card(
        name = "Cloud Spawner",
        cost = "{2}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/1",
        text = """
            Devoid (This card has no color.)
            Flying
            When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(entersSelf, create(eldraziScion)),
    )

    // CR 603.6a, 111.4
    @Test
    fun eyelessWatcher() = card(
        name = "Sightless Watcher",
        cost = "{3}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "1/1",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion, n(2))),
    )

    // CR 105.2c, 702.10
    @Test
    fun forerunnerOfSlaughter() = card(
        name = "Harbinger of Carnage",
        cost = "{B}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            {1}: Target colorless creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{1}"), gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", and(colorless, creature)))),
    )

    // CR 503.1a, 701.23a: any Eldrazi card, creature or not
    @Test
    fun fromBeyond() = card(
        name = "Out of the Void",
        cost = "{3}{G}",
        type = "Enchantment",
        text = """
            Devoid (This card has no color.)
            At the beginning of your upkeep, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
            {1}{G}, Sacrifice this enchantment: Search your library for an Eldrazi card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), create(eldraziScion)),
        activated(cost(mana("{1}{G}"), sacrificeSelf),
            search(sub("Eldrazi"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 608.2d: the opponent chooses the card
    @Test
    fun graveBirthing() = card(
        name = "Tomb Spawning",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Target opponent exiles a card from their graveyard. You create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
            Draw a card.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Choose(Choice.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "chosen", chooser = Players.Target("opponent")),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            create(eldraziScion),
            draw(1),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 601.2f, 118.7a: generic mana only
    @Test
    fun heraldOfKozilek() = card(
        name = "Herald of the Distortion",
        cost = "{1}{U}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "2/4",
        text = """
            Devoid (This card has no color.)
            Colorless spells you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        devoid,
        static(Mechanic.CostChange(and(colorless, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 701.6a, 614.1a, 202.3
    @Test
    fun horriblyAwry() = card(
        name = "Dreadfully Amiss",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Counter target creature spell with mana value 4 or less. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", and(creature, spellFilter, manaValue(Comparison.AtMost, 4)))),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        ),
    )

    // CR 603.6a, 111.4
    @Test
    fun incubatorDrone() = card(
        name = "Hatchery Drone",
        cost = "{3}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion)),
    )

    // CR 105.2c, 603.2
    @Test
    fun kozileksSentinel() = card(
        name = "Butcher's Sentinel",
        cost = "{1}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "1/4",
        text = """
            Devoid (This card has no color.)
            Whenever you cast a colorless spell, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(youCast(and(colorless, spellFilter)), pump(Objects.Self, 1, 0)),
    )
}
