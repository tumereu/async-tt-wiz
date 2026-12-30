package arcanum.parser.sets.m15

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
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
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 04b: a return at the owner's next upkeep, an Aura searched for in three zones, a mana value equal to this creature's counters, every
 * hand and graveyard shuffled away, lands found that become creatures, "an Aura becomes attached to this creature", a spell of a colour or a land of its
 * type, combat damage dealt to this creature. */
class M15Chunk04bUnreadCardsTest {
    private val found = Objects.Bound("found")
    private val eachPlayer = Players.Each(PlayerFilter.Any)
    private fun elementals(what: Objects) = doing(Effect.ApplyMechanics(listOf(
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
        Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Trample)), Affected.Objects(what), Duration.Indefinitely))

    // CR 603.7b, 603.7c, 110.2a: "their" upkeep is its owner's
    @Test
    fun phytotitan() = card(
        name = "Mossgrave Colossus",
        cost = "{4}{G}{G}",
        type = "Creature — Plant Elemental",
        pt = "7/2",
        text = "When this creature dies, return it to the battlefield tapped under its owner's control at the beginning of their next upkeep.",
    ) parsesTo abilities(
        triggered(diesSelf,
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            delayed(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(Players.OwnerOf(Objects.Bound("sacrificed")))),
                move(Objects.Bound("sacrificed"), Zone.Battlefield, tapped = true, controller = Players.OwnerOf(Objects.Bound("sacrificed"))))),
    )

    // CR 701.23a, 303.4f; the shuffle only if the library was searched
    @Test
    fun boonweaverGiant() = card(
        name = "Loomwise Giant",
        cost = "{6}{W}",
        type = "Creature — Giant Monk",
        pt = "4/4",
        text = """
            When this creature enters, you may search your graveyard, hand, and/or library for an Aura card and put it onto the battlefield attached to this creature. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.Search(Players.You, sub("Aura"), max = n(1), zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found",
                searcher = Players.You, zonesChosen = true)),
            doing(Effect.Move(found, Destination(Zone.Battlefield, attachedTo = toObjects(Objects.Self)))),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 202.3, 608.2h
    @Test
    fun yisan() = card(
        name = "Orsan, Ballad Keeper",
        cost = "{2}{G}",
        type = "Legendary Creature — Human Rogue Bard",
        pt = "2/3",
        text = """
            {2}{G}, {T}, Put a verse counter on Orsan: Search your library for a creature card with mana value equal to the number of verse counters on Orsan, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}{G}"), tap, CostPart.PutCounters(CounterKind.Named("verse"), n(1), CostObjects.Self)),
            search(and(creature, ObjectFilter.ManaValue(Comparison.Equal,
                Value.Of(NumericProperty.Counters(CounterKind.Named("verse")), Objects.Self, Combine.Single)))),
            move(found, Zone.Battlefield), shuffle),
    )

    // CR 701.24a, 701.24d: every player shuffles, only you draw
    @Test
    fun jaceTheLivingGuildpact() = card(
        name = "Vaelin, Pact of Ages",
        cost = "{2}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "5",
        text = """
            [+1]: Look at the top two cards of your library. Put one of them into your graveyard.
            [−3]: Return another target nonland permanent to its owner's hand.
            [−8]: Each player shuffles their hand and graveyard into their library. You draw seven cards.
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), bind = "looked", players = Players.You)),
            Step.Choose(arcanum.api.Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Graveyard)),
        loyalty(-3, move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(another, nonland, permanentFilter)))),
        loyalty(-8,
            doing(Effect.Move(Objects.Each(or(inZone(Zone.Hand), inZone(Zone.Graveyard))), Destination(Zone.Library))),
            doing(Effect.Shuffle(eachPlayer)),
            draw(7)),
    )

    // CR 205.1b, 611.2a, 400.7j: the lands the search put onto the battlefield, for good
    @Test
    fun nissaWorldwaker() = card(
        name = "Sylwen, Rootcaller",
        cost = "{3}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "3",
        text = """
            [+1]: Target land you control becomes a 4/4 Elemental creature with trample. It's still a land.
            [+1]: Untap up to four target Forests.
            [−7]: Search your library for any number of basic land cards, put them onto the battlefield, then shuffle. Those lands become 4/4 Elemental creatures with trample. They're still lands.
        """,
    ) parsesTo abilities(
        loyalty(1, elementals(target("land")), targets = listOf(slot("land", and(land, you)))),
        loyalty(1, untapIt(target("Forest")), targets = listOf(slot("Forest", sub("Forest"), min = 0, max = 4))),
        loyalty(-7,
            doing(Effect.Search(Players.You, basicLand(), max = count(and(basicLand(), inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))),
                zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(found, Zone.Battlefield), shuffle, elementals(found)),
    )

    // CR 603.2e, 701.3a: any player's Aura
    @Test
    fun broodKeeper() = card(
        name = "Clutchward Shaman",
        cost = "{3}{R}",
        type = "Creature — Human Shaman",
        pt = "2/3",
        text = """
            Whenever an Aura becomes attached to this creature, create a 2/2 red Dragon creature token with flying. It has "{R}: This creature gets +1/+0 until end of turn."
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attach(sub("Aura"), to = ObjectFilter.Is(Objects.Self))),
            create(creatureToken("Dragon", listOf(Color.Red), 2, 2, abilities = listOf(Keyword.Flying,
                activated(cost(mana("{R}")), pump(Objects.Self, 1, 0)))))),
    )

    // CR 603.2: one ability, two events (the five Staves)
    private fun rod(name: String, color: Color, word: String, landType: String, article: String = "a") = card(
        name = name,
        cost = "{3}",
        type = "Artifact",
        text = "Whenever you cast a $word spell or $article $landType you control enters, you gain 1 life.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.Cast(ObjectFilter.OfColor(ColorRef.Literal(color)), PlayerFilter.You),
            EventPattern.ZoneChange(and(sub(landType), you), to = Zone.Battlefield))), gainLife(1)),
    )

    @Test fun staffOfTheDeathMagus() = rod("Rod of the Grave Adept", Color.Black, "black", "Swamp")
    @Test fun staffOfTheFlameMagus() = rod("Rod of the Ember Adept", Color.Red, "red", "Mountain")
    @Test fun staffOfTheMindMagus() = rod("Rod of the Tide Adept", Color.Blue, "blue", "Island", "an")
    @Test fun staffOfTheSunMagus() = rod("Rod of the Dawn Adept", Color.White, "white", "Plains")
    @Test fun staffOfTheWildMagus() = rod("Rod of the Grove Adept", Color.Green, "green", "Forest")

    // CR 510.2, 603.2c: all the combat damage it is dealt at once is one event
    @Test
    fun wallOfEssence() = card(
        name = "Rampart of Vitality",
        cost = "{1}{W}",
        type = "Creature — Wall",
        pt = "0/4",
        text = """
            Defender (This creature can't attack.)
            Whenever this creature is dealt combat damage, you gain that much life.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true, per = DamageOccurrence.Recipient)),
            doing(Effect.GainLife(Players.You, Value.EventAmount))),
    )
}
