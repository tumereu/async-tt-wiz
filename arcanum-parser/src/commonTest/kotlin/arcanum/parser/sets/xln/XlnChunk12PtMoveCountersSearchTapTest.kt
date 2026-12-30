package arcanum.parser.sets.xln

import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** XLN chunk 12: power and toughness changes while a condition holds (CR 611.3a, 613.4c), moving objects (CR 400.7, 610.3), counters
 * (CR 122.1), searches (CR 701.23), power and toughness set by a characteristic-defining ability (CR 604.3), tapping and untapping (CR 701.26). */
class XlnChunk12PtMoveCountersSearchTapTest {
    private val dinosaur = sub("Dinosaur")
    private val merfolk = sub("Merfolk")
    private val merfolkYouControl = and(merfolk, you)
    private val cardsInYourHand = count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))

    // ---- Power and toughness

    // CR 611.3a: +2/+0 only while it's attacking; CR 119.4 (4 life paid only with 4 or more), 702.12b
    @Test
    fun sunfortVanguardLancer() = card(
        name = "Sunfort Vanguard Lancer",
        cost = "{1}{W}",
        type = "Creature — Vampire Soldier",
        pt = "1/1",
        text = """
            As long as this creature is attacking, it gets +2/+0.
            Pay 4 life: This creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        static(pt(2, 0), condition = Condition.ObjectMatches(Objects.Self, attacking)),
        activated(cost(CostPart.PayLife(n(4))), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 611.3a: while you control a Dinosaur; CR 106.1b, 605.1a: one mana of a colour chosen as it's activated
    @Test
    fun herderOfTheThunderous() = card(
        name = "Herder of the Thunderous",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "1/1",
        text = """
            This creature gets +2/+2 as long as you control a Dinosaur.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        static(pt(2, 2), condition = youControl(dinosaur, 1)),
        activated(cost(tap), add(anyOneColor(1))),
    )

    // CR 613.4c, 611.3a: each creature you control with flying at any moment
    @Test
    fun kindlyUpdrafts() = card(
        name = "Kindly Updrafts",
        cost = "{1}{U}",
        type = "Enchantment",
        text = "Creatures you control with flying get +1/+1.",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(creature, you, kw(Keyword.Flying)))),
    )

    // CR 205.3j (a Jace planeswalker), 611.3a: both statics only while you control one; CR 509.1b
    @Test
    fun tidewatchMindSentinel() = card(
        name = "Tidewatch Mind Sentinel",
        cost = "{1}{U}",
        type = "Creature — Merfolk Warrior",
        pt = "1/3",
        text = "As long as you control a Jace planeswalker, this creature gets +1/+0 and can't be blocked.",
    ) parsesTo abilities(
        static(pt(1, 0), Mechanic.CantBeBlocked, condition = Condition.Exists(and(sub("Jace"), planeswalker, you), atLeast = 1)),
    )

    // CR 109.2: "another" belongs to the Merfolk only: this creature, a Merfolk, doesn't count itself, but any Island you control does
    @Test
    fun riverchantSpeaker() = card(
        name = "Riverchant Speaker",
        cost = "{G}",
        type = "Creature — Merfolk Shaman",
        pt = "1/1",
        text = "This creature gets +1/+1 as long as you control another Merfolk or an Island.",
    ) parsesTo abilities(
        static(pt(1, 1), condition = Condition.Exists(and(or(and(another, merfolk), sub("Island")), you), atLeast = 1)),
    )

    // CR 611.3a, 613.4c: +2/+0 and trample (CR 702.19b) while you control another Dinosaur
    @Test
    fun stampedeOfTalons() = card(
        name = "Stampede of Talons",
        cost = "{3}{R}",
        type = "Creature — Dinosaur",
        pt = "3/3",
        text = "As long as you control another Dinosaur, this creature gets +2/+0 and has trample.",
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Trample), condition = Condition.Exists(and(another, dinosaur, you), atLeast = 1)),
    )

    // CR 613.4c: the other Dinosaurs, tokens it makes included (CR 611.3a); CR 111.1, 702.19b
    @Test
    fun rumblingRidgeback() = card(
        name = "Rumbling Ridgeback",
        cost = "{5}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "5/5",
        text = """
            Other Dinosaurs you control get +1/+1.
            {5}{G}: Create a 3/3 green Dinosaur creature token with trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, dinosaur, you))),
        activated(manaCost("{5}{G}"), create(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, abilities = listOf(Keyword.Trample)))),
    )

    // ---- Moving objects

    // CR 508.1m, 603.5: the target is chosen as it triggers, the return is optional on resolution; CR 202.3 (mana value 3 or less)
    @Test
    fun prelateOfRenewal() = card(
        name = "Prelate of Renewal",
        cost = "{3}{W}{W}",
        type = "Creature — Vampire Cleric",
        pt = "3/4",
        text = """
            Vigilance
            Whenever this creature attacks, you may return target creature card with mana value 3 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, Step.May(listOf(move(target("card"), Zone.Battlefield)), Players.You),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 113.6m: it works only from the graveyard; CR 118.3, 602.2b: three untapped Vampires you control (control and untapped are what the
    // tap cost demands, not the filter: an audit doubted the missing "you control", false alarm), summoning sick ones too (CR 302.6 is about
    // a creature's own {T} abilities)
    @Test
    fun undyingElderOfTheNight() = card(
        name = "Undying Elder of the Night",
        cost = "{4}{B}{B}",
        type = "Creature — Vampire Knight",
        pt = "4/4",
        text = """
            Flying
            Tap three untapped Vampires you control: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Vampire"), count = n(3)))), move(Objects.Self, Zone.Hand),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 601.2c (up to two targets), 400.3 (each to its owner's hand); CR 701.23a: a card of that name from the zones you choose,
    // the library shuffled only if searched
    @Test
    fun clutchingUndertow() = card(
        name = "Clutching Undertow",
        cost = "{4}{U}",
        type = "Sorcery",
        text = """
            Return up to two target creatures to their owner's hand.
            Search your library and/or graveyard for a card named Ossa, Ingenious Wave-Mage, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Hand),
            doing(Effect.Search(Players.You, ObjectFilter.Named("Ossa, Ingenious Wave-Mage"), max = n(1), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Hand),
            ifThen(Condition.Searched("found", Zone.Library), shuffle),
            targets = listOf(slot("creatures", creature, min = 0, max = 2)),
        ),
    )

    // CR 610.3 (until this creature leaves), 400.7 (that card, the new object in exile); CR 601.2a, 609.4b, 118.14: you may cast it while it
    // stays exiled, with mana of any type, so coloured mana pays its {C} too (an audit called it any colour only: false alarm, manaAsAnyColor
    // is any type, manaAsAnyColorOnly any colour)
    @Test
    fun ransomSeizer() = card(
        name = "Ransom Seizer",
        cost = "{2}{U}{B}",
        type = "Creature — Human Pirate",
        pt = "2/3",
        text = "When this creature enters, exile another target creature or artifact until this creature leaves the battlefield. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely)),
            targets = listOf(slot("permanent", and(another, or(creature, artifact))))),
    )

    // CR 610.3, 607.2a: the exiled card is the one the enters ability exiled; CR 101.2: each opponent can't cast a spell of its name
    @Test
    fun sunlandsShackle() = card(
        name = "Sunland's Shackle",
        cost = "{3}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, exile target nonland permanent an opponent controls until this enchantment leaves the battlefield.
            Your opponents can't cast spells with the same name as the exiled card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            Step.Do(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", and(not(land), permanentFilter, opponents)))),
        playerStatic(Mechanic.CantCast(and(spellFilter, ObjectFilter.SameNameAs(Objects.Where(Objects.Remembered("exiled"), ObjectFilter.InZone(Zone.Exile))))),
            players = Players.Each(PlayerFilter.Opponent)),
    )

    // CR 700.2a: one mode; the second needs two target Pirate cards (CR 601.2c)
    @Test
    fun processionOfTheSunken() = card(
        name = "Procession of the Sunken",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • Return target creature card from your graveyard to your hand.
            • Return two target Pirate cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(sub("Pirate")), min = 2, max = 2))),
        ),
    )

    // CR 400.3: on top of its owner's library, whoever controls it
    @Test
    fun strandAshore() = card(
        name = "Strand Ashore",
        cost = "{3}{U}",
        type = "Instant",
        text = "Put target artifact or creature on top of its owner's library.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Library, position = 0), targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 400.7j: the exiled card returns; CR 109.2, 608.2i: "a Pirate was exiled this way" is the permanent as it last was on the
    // battlefield
    @Test
    fun mermaidsGambit() = card(
        name = "Mermaid's Gambit",
        cost = "{1}{U}",
        type = "Instant",
        text = "Exile target creature you control, then return that card to the battlefield under its owner's control. If a Pirate was exiled this way, draw a card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("creature"), Destination(Zone.Exile), postBind = "exiled", arrivedBind = "permanents exiled this way")),
            doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("permanents exiled this way"), sub("Pirate"))), Comparison.AtLeast, n(1)), draw(1)),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 406.2 (exile), 119.3 (gain life)
    @Test
    fun gorgonsDisdain() = card(
        name = "Gorgon's Disdain",
        cost = "{2}{B}{B}",
        type = "Instant",
        text = "Exile target creature or planeswalker. You gain 2 life.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), gainLife(2), targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // ---- Counters

    // CR 606.3; 601.2c (up to one target), 122.1; CR 120.3 (the Dinosaur deals the damage, its power as the ability resolves, 608.2h);
    // CR 613.4c, 611.2c (the Dinosaurs you control as it resolves)
    @Test
    fun itzliSaurianKnight() = card(
        name = "Itzli, Saurian Knight",
        cost = "{4}{R}{W}",
        type = "Legendary Planeswalker — Huatli",
        loyalty = "4",
        text = """
            [+2]: Put two +1/+1 counters on up to one target Dinosaur you control.
            [−3]: Target Dinosaur you control deals damage equal to its power to target creature you don't control.
            [−7]: Dinosaurs you control get +4/+4 until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(2, counters(target("Dinosaur"), 2), targets = listOf(slot("Dinosaur", and(dinosaur, you), min = 0))),
        loyalty(-3, damage(power(target("Dinosaur")), toObjects(target("creature")), source = target("Dinosaur")),
            targets = listOf(slot("Dinosaur", and(dinosaur, you)), slot("creature", and(creature, notYours)))),
        loyalty(-7, untilEndOfTurn(Objects.Each(and(dinosaur, you)), pt(4, 4))),
    )

    // CR 702.11b; CR 603.6a, 122.1: a +1/+1 counter on a Merfolk you control, this one included
    @Test
    fun verdantJadeWarden() = card(
        name = "Verdant Jade Warden",
        cost = "{3}{G}",
        type = "Creature — Merfolk Shaman",
        pt = "2/2",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            When this creature enters, put a +1/+1 counter on target Merfolk you control.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        triggered(entersSelf, counters(target("Merfolk")), targets = listOf(slot("Merfolk", merfolkYouControl))),
    )

    // CR 122.1; CR 118.3, 602.2b: removing a +1/+1 counter from a creature you control is part of the cost
    @Test
    fun moldersOfTheWild() = card(
        name = "Molders of the Wild",
        cost = "{1}{G}{U}",
        type = "Creature — Merfolk Shaman",
        pt = "3/3",
        text = """
            {3}{G}: Put a +1/+1 counter on target creature.
            {2}{U}, Remove a +1/+1 counter from a creature you control: Draw a card.
        """,
    ) parsesTo abilities(
        activated(manaCost("{3}{G}"), counters(target("creature")), targets = listOf(slot("creature", creature))),
        activated(cost(mana("{2}{U}"), CostPart.RemoveCounters(p1p1, n(1), CostObjects.Choose(creatureYouControl, count = n(1)))), draw(1)),
    )

    // CR 601.2c (up to two targets, each different, 115.3), 122.1: one counter on each
    @Test
    fun tendrilshaperSeer() = card(
        name = "Tendrilshaper Seer",
        cost = "{2}{G}",
        type = "Creature — Merfolk Shaman",
        pt = "1/3",
        text = "When this creature enters, put a +1/+1 counter on each of up to two target Merfolk you control.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("Merfolk")), targets = listOf(slot("Merfolk", merfolkYouControl, min = 0, max = 2))),
    )

    // ---- Search

    // CR 603.5, 701.23a: an Equipment or Vehicle card revealed and put into your hand, then the shuffle
    @Test
    fun sharpeyePurser() = card(
        name = "Sharpeye Purser",
        cost = "{3}{U}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = "When this creature enters, you may search your library for an Equipment or Vehicle card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            search(or(sub("Equipment"), sub("Vehicle")), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ), Players.You)),
    )

    // ---- Set power and toughness

    // CR 604.3, 208.2a: the number of cards in your hand, in every zone; CR 402.2; CR 608.2h: the creatures you control as the trigger resolves
    @Test
    fun tzanaVoiceOfStorms() = card(
        name = "Tzana, Voice of Storms",
        cost = "{5}{G}{U}",
        type = "Legendary Creature — Merfolk Shaman",
        pt = "*/*",
        text = """
            Tzana's power and toughness are each equal to the number of cards in your hand.
            You have no maximum hand size.
            When Tzana enters, draw a card for each creature you control.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetPowerToughness(cardsInYourHand, cardsInYourHand), characteristicDefining = true),
        playerStatic(Mechanic.NoMaximumHandSize),
        triggered(entersSelf, doing(Effect.Draw(Players.You, count(creatureYouControl)))),
    )

    // ---- Tap and untap

    // CR 701.26a, 611.2c: the creatures the target opponent controls as it resolves, no other player's
    @Test
    fun squallSummoner() = card(
        name = "Squall Summoner",
        cost = "{2}{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/3",
        text = "When this creature enters, tap all creatures target opponent controls.",
    ) parsesTo abilities(
        triggered(entersSelf, tapIt(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))),
            targets = listOf(targetOpponent)),
    )

    // CR 701.26b: any land; CR 302.6: a {T} ability of a creature
    @Test
    fun bloomtenderDryad() = card(
        name = "Bloomtender Dryad",
        cost = "{2}{G}",
        type = "Creature — Dryad",
        pt = "2/2",
        text = "{T}: Untap target land.",
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("land")), targets = listOf(slot("land", land))),
    )
}
