package arcanum.parser.sets.m15

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 10: discarding and drawing, abilities the Slivers and artifact spells get, and life gained. The cards are invented, with the
 * real cards' oracle text. */
class M15Chunk10DiscardDrawGrantsLifeTest {
    private val yourSlivers = Objects.Each(and(sub("Sliver"), creature, you))

    /** A Sliver creature giving all of your Sliver creatures [keyword]. */
    private fun sliver(name: String, cost: String, pt: String, text: String, keyword: Keyword, type: String = "Creature — Sliver") =
        card(name = name, cost = cost, type = type, pt = pt, text = text) parsesTo abilities(static(has(keyword), affects = yourSlivers))

    // CR 700.4, 701.9b
    @Test
    fun ashenCat() = card(
        name = "Ashen Cat",
        cost = "{1}{B}",
        type = "Creature — Zombie Cat",
        pt = "1/1",
        text = "When this creature dies, target opponent discards a card at random.",
    ) parsesTo abilities(
        triggered(diesSelf, doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, random = true)), targets = listOf(targetOpponent)),
    )

    // CR 606.3; CR 701.24a: the library is shuffled without the card found, which then goes on top; CR 110.2a: under your control
    @Test
    fun selvaraVoss() = card(
        name = "Selvara Voss",
        cost = "{3}{B}{B}",
        type = "Legendary Planeswalker — Selvara",
        loyalty = "5",
        text = """
            [+1]: Target player discards a card.
            [−2]: Search your library for a card, then shuffle and put that card on top.
            [−8]: Put all creature cards from all graveyards onto the battlefield under your control.
        """,
    ) parsesTo abilities(
        loyalty(1, discard(1, Players.Target("player")), targets = listOf(targetPlayer)),
        loyalty(-2, search(cardFilter), doing(Effect.Shuffle(Players.You, except = Objects.Bound("found"))),
            move(Objects.Bound("found"), Zone.Library, position = 0)),
        loyalty(-8, move(Objects.Each(and(creature, inZone(Zone.Graveyard))), Zone.Battlefield, controller = Players.You)),
    )

    // CR 603.6a
    @Test
    fun packHerald() = card(
        name = "Pack Herald",
        cost = "{4}{G}",
        type = "Creature — Beast",
        pt = "4/4",
        text = "Whenever another creature you control with power 3 or greater enters, you may draw a card.",
    ) parsesTo abilities(
        triggered(enters(and(another, creature, you, power(Comparison.AtLeast, 3))), Step.May(listOf(draw(1)), Players.You)),
    )

    // CR 508.3d, 603.2c: once for the whole attack
    @Test
    fun battlefieldReports() = card(
        name = "Battlefield Reports",
        cost = "{1}{U}",
        type = "Enchantment",
        text = "Whenever you attack with two or more creatures, draw a card.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(creatureYouControl)), oneOrMore = true, atLeast = 2), draw(1)),
    )

    // CR 608.2h: the condition is about the card discarded as the cost, as it was
    @Test
    fun corpsewrightsStockpile() = card(
        name = "Corpsewright's Stockpile",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "{1}{B}, Discard a creature card: Draw a card. If the discarded card was a Zombie card, create a tapped 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), CostPart.Discard(CostObjects.Choose(creature, count = n(1)), preBind = "discarded")),
            draw(1),
            ifThen(Condition.ObjectMatches(Objects.Bound("discarded"), sub("Zombie")),
                doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(1), Players.You, tapped = true)))),
    )

    // CR 105.2: the colors among permanents, a multicolored one counting for each of its colors; CR 113.6m
    @Test
    fun avatarOfTheTidelitCity() {
        val drawForEachColor = doing(Effect.Draw(Players.You, Value.CountDistinct(Objects.Each(and(permanentFilter, you)), SharedQuality.Color)))
        card(
            name = "Avatar of the Tidelit City",
            cost = "{4}{U}{U}",
            type = "Creature — Avatar",
            pt = "6/6",
            text = """
                Flying
                {5}{U}{U}: Draw a card for each color among permanents you control.
                {5}{U}{U}, Exile this card from your graveyard: Draw a card for each color among permanents you control.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            activated(manaCost("{5}{U}{U}"), drawForEachColor),
            activated(cost(mana("{5}{U}{U}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), drawForEachColor),
        )
    }

    // CR 701.21a: any Wall, itself too
    @Test
    fun wallOfLoam() = card(
        name = "Wall of Loam",
        cost = "{1}{G}",
        type = "Creature — Wall",
        pt = "0/4",
        text = """
            Defender (This creature can't attack.)
            {G}, Sacrifice a Wall: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{G}"), sacrificeA(sub("Wall"))), draw(1)),
    )

    // CR 611.3a, 613.1f
    @Test
    fun skyshipTinkerer() = card(
        name = "Skyship Tinkerer",
        cost = "{2}{U}",
        type = "Creature — Human Artificer",
        pt = "2/3",
        text = "This creature has flying as long as you control an artifact. (It can't be blocked except by creatures with flying or reach.)",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.Exists(and(artifact, you), atLeast = 1)),
    )

    // CR 613.1f, 702.111b
    @Test
    fun snarlingSliver() = sliver("Snarling Sliver", "{2}{R}", "2/2",
        "Sliver creatures you control have menace. (They can't be blocked except by two or more creatures.)", Keyword.Menace)

    // CR 613.1f, 702.12b
    @Test
    fun sliverOverqueen() = sliver("Sliver Overqueen", "{W}{U}{B}{R}{G}", "5/5",
        "Sliver creatures you control have indestructible. (Damage and effects that say \"destroy\" don't destroy them.)", Keyword.Indestructible,
        type = "Legendary Creature — Sliver")

    // CR 613.1f, 702.2b
    @Test
    fun blightbiteSliver() = sliver("Blightbite Sliver", "{1}{G}", "1/1",
        "Sliver creatures you control have deathtouch. (Any amount of damage a creature with deathtouch deals to a creature is enough to destroy it.)",
        Keyword.Deathtouch)

    // CR 702.51a: spells, so on the Stack and as they are cast
    @Test
    fun masterArtificer() = card(
        name = "Master Artificer",
        cost = "{1}{U}",
        type = "Creature — Vedalken Artificer",
        pt = "1/3",
        text = "Artifact spells you cast have convoke. (Your creatures can help cast those spells. Each creature you tap while casting an artifact " +
            "spell pays for {1} or one mana of that creature's color.)",
    ) parsesTo abilities(
        static(has(Keyword.Convoke), affects = Objects.Each(and(artifact, spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You)))),
    )

    // CR 610.3: until the Sliver whose ability it is leaves, not until this one does
    @Test
    fun bindingSliver() = card(
        name = "Binding Sliver",
        cost = "{5}{W}",
        type = "Creature — Sliver",
        pt = "3/3",
        text = "Sliver creatures you control have \"When this creature enters, you may exile target creature an opponent controls until this creature " +
            "leaves the battlefield.\"",
    ) parsesTo abilities(
        static(has(triggered(entersSelf,
            Step.May(listOf(doing(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self))), Players.You),
            targets = listOf(slot("creature", creatureOpponentControls)))), affects = yourSlivers),
    )

    // CR 603.6c: from any zone; a card, so not a token
    @Test
    fun grimKeepsake() = card(
        name = "Grim Keepsake",
        cost = "{1}",
        type = "Artifact",
        text = "Whenever a creature card is put into an opponent's graveyard from anywhere, you gain 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(creature, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.Opponent)), to = Zone.Graveyard)), gainLife(1)),
    )
}
