package arcanum.parser.sets.m13

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 09: cards moved between zones, searches for lands, sizes counted from the game, and an untap paid by tapping. */
class M13Chunk09MovesSearchesAndSizesTest {
    private val self = ObjectFilter.Is(Objects.Self)
    private val found = Objects.Bound("found")

    // ---- Exile, graveyards and piles

    // CR 607.2a: the leaves ability returns the card the enters ability exiled (two abilities, not an "until" exile: CR 610.3 doesn't apply)
    @Test
    fun banishingCirclet() = card(
        name = "Banishing Circlet", cost = "{2}{W}", type = "Enchantment",
        text = """
            When this enchantment enters, exile another target nonland permanent.
            When this enchantment leaves the battlefield, return the exiled card to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("permanent"), Zone.Exile, postBind = "exiled"), doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", and(another, nonland, permanentFilter)))),
        triggered(on(EventPattern.ZoneChange(self, from = Zone.Battlefield)),
            move(Objects.Remembered("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Remembered("exiled")))),
    )

    // CR 115.1, 105.2: a green card of any type
    @Test
    fun verdantRecollection() = card(
        name = "Verdant Recollection", cost = "{1}{G}", type = "Sorcery",
        text = "Return target green card from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(ObjectFilter.OfColor(ColorRef.Literal(Color.Green)))))),
    )

    // CR 115.1, 111.1: a creature card of any player's graveyard
    @Test
    fun charnelRenewal() = card(
        name = "Charnel Renewal", cost = "{B}", type = "Instant",
        text = "Exile target creature card from a graveyard. Create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile, postBind = "exiled"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 701.20a, 700.3: you choose which opponent separates the cards, then which pile you take
    @Test
    fun sphinxOfPartedPaths() = card(
        name = "Sphinx of Parted Paths", cost = "{5}{U}{U}", type = "Creature — Sphinx", pt = "5/6",
        text = """
            Flying
            When this creature enters, reveal the top five cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("seen"), separator = Players.Bound("opponent"), chooser = Players.You,
                chosenBind = "chosen pile", otherBind = "other pile")),
            move(Objects.Bound("chosen pile"), Zone.Hand),
            move(Objects.Bound("other pile"), Zone.Graveyard)),
    )

    // ---- Combat and the hand

    // CR 508.1d, 702.10b
    @Test
    fun headlongOgre() = card(
        name = "Headlong Ogre", cost = "{2}{R}", type = "Creature — Ogre Warrior", pt = "3/1",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(Keyword.Haste, static(Mechanic.MustAttack()))

    // CR 402.2, 605.1a
    @Test
    fun spireOfEndlessTomes() = card(
        name = "Spire of Endless Tomes", cost = null, type = "Land",
        text = """
            You have no maximum hand size.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(playerStatic(Mechanic.NoMaximumHandSize), addOne("{C}"))

    // CR 615.1a, 702.3b: combat damage dealt to it, and by it to anything
    @Test
    fun vaporousRampart() = card(
        name = "Vaporous Rampart", cost = "{1}{U}", type = "Creature — Wall", pt = "0/2",
        text = """
            Defender (This creature can't attack.)
            Flying
            Prevent all combat damage that would be dealt to and dealt by this creature.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        Keyword.Flying,
        static(
            Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = self), combat = true)),
            Mechanic.Prevention(EventPattern.Damage(self, RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any), combat = true))),
    )

    // ---- Counters and sizes

    // CR 603.6a, 608.2h: any player's creature; the counters go on this creature, as many as the other one's power
    @Test
    fun mountainbackColossus() = card(
        name = "Mountainback Colossus", cost = "{6}{R}", type = "Creature — Giant Warrior", pt = "6/6",
        text = "Whenever another creature enters, you may put X +1/+1 counters on this creature, where X is that creature's power.",
    ) parsesTo abilities(
        triggered(enters(and(another, creature)),
            Step.May(listOf(counters(Objects.Self, power(Objects.EventObject(EventRole.After)))), player = Players.You)),
    )

    // CR 604.3, 208.2a: this creature counts itself on the battlefield
    @Test
    fun marshalOfTheHost() = card(
        name = "Marshal of the Host", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "*/*",
        text = "Marshal of the Host's power and toughness are each equal to the number of creatures you control.",
    ) parsesTo abilities(static(Mechanic.SetPowerToughness(count(creatureYouControl), count(creatureYouControl)), characteristicDefining = true))

    // CR 604.3, 119; CR 603.6, 400.7: the card it became in the graveyard, from any zone, goes into its owner's library
    @Test
    fun avatarOfTheLivingFlame() = card(
        name = "Avatar of the Living Flame", cost = "{4}{W}{W}{W}", type = "Creature — Avatar", pt = "*/*",
        text = """
            Avatar of the Living Flame's power and toughness are each equal to your life total.
            When Avatar of the Living Flame is put into a graveyard from anywhere, shuffle it into its owner's library.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(Value.LifeOf(Players.You), Value.LifeOf(Players.You)), characteristicDefining = true),
        triggered(on(EventPattern.ZoneChange(self, to = Zone.Graveyard)),
            move(Objects.EventObject(EventRole.After), Zone.Library),
            doing(Effect.Shuffle(Players.OwnerOf(Objects.EventObject(EventRole.After))))),
    )

    // ---- Searches

    // CR 701.23a, 608.2h: the lands you control as it resolves
    @Test
    fun endlessFrontier() = card(
        name = "Endless Frontier", cost = "{6}{G}", type = "Sorcery",
        text = "Search your library for up to X basic land cards, where X is the number of lands you control, put them onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, basicLand(), max = count(and(land, you)), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(found, Zone.Battlefield, tapped = true),
            shuffle),
    )

    // CR 701.23a, 205.3i: a card with any of the four land types, basic or not
    @Test
    fun scoutTheLowlands() = card(
        name = "Scout the Lowlands", cost = "{1}{G}", type = "Sorcery",
        text = "Search your library for a Plains, Island, Swamp, or Mountain card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(search(or(sub("Plains"), sub("Island"), sub("Swamp"), sub("Mountain"))), move(found, Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 701.23a, 701.20a, 205.3i: a Swamp card, basic or not; without the search there is no shuffle
    @Test
    fun fenboundShade() = card(
        name = "Fenbound Shade", cost = "{2}{B}{B}", type = "Creature — Shade", pt = "1/1",
        text = """
            When this creature enters, you may search your library for a Swamp card, reveal it, put it into your hand, then shuffle.
            {B}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(sub("Swamp"), reveal = true), move(found, Zone.Hand), shuffle), player = Players.You)),
        activated(manaCost("{B}"), pump(Objects.Self, 1, 1)),
    )

    // CR 701.23a, 205.3i: Forest cards, basic or not
    @Test
    fun trailwardensPath() = card(
        name = "Trailwarden's Path", cost = "{3}{G}", type = "Sorcery",
        text = "Search your library for up to two Forest cards, put them onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(spell(search(sub("Forest"), max = 2), move(found, Zone.Battlefield, tapped = true), shuffle))

    // ---- Untapping

    // CR 602.1a, 118.3, 701.26b: the cost has no {T}; only your own artifacts can pay it (a cost's objects are the payer's; audit false alarm),
    // the target is anyone's artifact
    @Test
    fun chronometerOfPortents() = card(
        name = "Chronometer of Portents", cost = "{4}", type = "Artifact",
        text = "Tap two untapped artifacts you control: Untap target artifact.",
    ) parsesTo abilities(
        activated(cost(CostPart.TapObjects(CostObjects.Choose(artifact, count = n(2)))), untapIt(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )
}
