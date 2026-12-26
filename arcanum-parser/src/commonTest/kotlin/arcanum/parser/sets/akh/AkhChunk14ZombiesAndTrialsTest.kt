package arcanum.parser.sets.akh

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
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

/**
 * AKH chunk 14: the top of the library, power and toughness, moves, prevention, reveals, sacrifices, searches, tapping and untapping.
 * Invented names, the real cards' oracle text.
 */
class AkhChunk14ZombiesAndTrialsTest {
    private val brick: CounterKind = CounterKind.Named("brick")
    private val zombie: ObjectFilter = sub("Zombie")
    private val oneOrFewerCardsInHand: Condition =
        Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 2))
    private val seen: Objects = Objects.Bound("seen")
    private val chosen: Objects = Objects.Bound("chosen")

    /** "Exile the top card of your library. Until end of turn, you may play that card [without paying its mana cost]." (CR 611.2a) */
    private fun exileTopAndMayPlay(free: Boolean): Array<Step> = arrayOf(
        move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
        doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, withoutPaying = free, holder = PlayerFilter.You)),
            Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)),
    )

    // ---- The top of the library

    // CR 401.5, 601.2a, 609.4b (mana of any type)
    @Test
    fun vizierOfTheMenagerie() = card(
        name = "Keeper of the Royal Beasts",
        cost = "{3}{G}",
        type = "Creature — Snake Cleric",
        pt = "3/4",
        text = """
            You may look at the top card of your library any time.
            You may cast creature spells from the top of your library.
            You can spend mana of any type to cast creature spells.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You, resultingSpell = creature),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        playerStatic(Mechanic.SpendManaAsAnyColor(onlyFor = and(spellFilter, creature), anyType = true)),
    )

    // ---- Power and toughness

    // CR 613.4c, 107.1b
    @Test
    fun grimStrider() = card(
        name = "Gaunt Wanderer",
        cost = "{3}{B}",
        type = "Creature — Horror",
        pt = "6/6",
        text = "This creature gets -1/-1 for each card in your hand.",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(Value.Times(Value.HandSize(Players.You), -1), Value.Times(Value.HandSize(Players.You), -1))),
    )

    // CR 301.5a, 613.4c, 702.6a
    @Test
    fun honedKhopesh() = card(
        name = "Whetted Khopesh",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = equippedCreature),
        equip("{1}"),
    )

    // CR 613.4c, 603.6a, 111.4 (the tokens' name)
    @Test
    fun lilianasMastery() = card(
        name = "Mastery of the Dead",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = """
            Zombies you control get +1/+1.
            When this enchantment enters, create two 2/2 black Zombie creature tokens.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(zombie, you))),
        triggered(entersSelf, create(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(2))),
    )

    // CR 613.4c, 109.2 ("all Zombies": every player's), 611.2c, 702.111 (menace)
    @Test
    fun lordOfTheAccursed() = card(
        name = "Lord of the Withered",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = """
            Other Zombies you control get +1/+1.
            {1}{B}, {T}: All Zombies gain menace until end of turn.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, zombie, you))),
        activated(cost(mana("{1}{B}"), tap), gains(Objects.Each(zombie), Keyword.Menace)),
    )

    // CR 613.1f, 613.4c, 702.15 (lifelink), 603.6a
    @Test
    fun regalCaracal() = card(
        name = "Royal Dune Caracal",
        cost = "{3}{W}{W}",
        type = "Creature — Cat",
        pt = "3/3",
        text = """
            Other Cats you control get +1/+1 and have lifelink. (Damage dealt by those creatures also causes you to gain that much life.)
            When this creature enters, create two 1/1 white Cat creature tokens with lifelink.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Lifelink), affects = Objects.Each(and(another, sub("Cat"), you))),
        triggered(entersSelf, create(creatureToken("Cat", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)), n(2))),
    )

    // CR 611.3a, 613.4c
    @Test
    fun thresherLizard() = card(
        name = "Threshing Lizard",
        cost = "{2}{R}",
        type = "Creature — Lizard",
        pt = "3/2",
        text = "This creature gets +1/+2 as long as you have one or fewer cards in hand.",
    ) parsesTo abilities(
        static(pt(1, 2), condition = oneOrFewerCardsInHand),
    )

    // CR 604.3, 208.2a: only the power is defined
    @Test
    fun enigmaDrake() = card(
        name = "Riddle Drake",
        cost = "{1}{U}{R}",
        type = "Creature — Drake",
        pt = "*/4",
        text = """
            Flying
            Riddle Drake's power is equal to the number of instant and sorcery cards in your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(inYourGraveyard(or(instant, sorcery))), null), characteristicDefining = true),
    )

    // ---- Moves

    // CR 601.2c, 400.3 (its owner's hand), 121.1
    @Test
    fun galestrike() = card(
        name = "Gale of Return",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Return target tapped creature to its owner's hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), draw(1), targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 611.2a (until end of turn), 118.9 (without paying), 602.5b (activate only if), 122.1
    @Test
    fun oraclesVault() = card(
        name = "Seer's Vault",
        cost = "{4}",
        type = "Artifact",
        text = """
            {2}, {T}: Exile the top card of your library. Until end of turn, you may play that card. Put a brick counter on this artifact.
            {T}: Exile the top card of your library. Until end of turn, you may play that card without paying its mana cost. Activate only if there are three or more brick counters on this artifact.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap), *exileTopAndMayPlay(free = false), counters(Objects.Self, 1, brick)),
        activated(cost(tap), *exileTopAndMayPlay(free = true),
            rules = anyTime.copy(condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(brick, atLeast = 3)))),
    )

    // CR 115.6 (up to two), 702.29f (the keyword filter finds typecycling too)
    @Test
    fun sacredExcavation() = card(
        name = "Hallowed Excavation",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Return up to two target cards with cycling from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(cardFilter, kw(Keyword.Cycling.Kind)), min = 0, max = 2))),
    )

    // CR 602.1a, 701.21a
    @Test
    fun scribeOfTheMindful() = card(
        name = "Scribe of the Studious",
        cost = "{2}{U}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = "{1}, {T}, Sacrifice this creature: Return target instant or sorcery card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 509.1g-h, 608.2i: a creature that blocked a Zombie, or one a Zombie blocked
    @Test
    fun timeToReflect() = card(
        name = "Moment to Reflect",
        cost = "{W}",
        type = "Instant",
        text = "Exile target creature that blocked or was blocked by a Zombie this turn.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(creature, or(
            ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Any, zombie), role = EventRole.Object),
            ObjectFilter.ThisTurn(EventPattern.Block(zombie, ObjectFilter.Any), role = EventRole.OtherCombatant)))))),
    )

    // ---- Prevention, reveals and sacrifices

    // CR 615.1a, 615.7: 1 of each source's damage, each time
    @Test
    fun protectionOfTheHekma() = card(
        name = "Ward of the Hekma",
        cost = "{4}{W}",
        type = "Enchantment",
        text = "If a source an opponent controls would deal damage to you, prevent 1 of that damage.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(opponents, RecipientFilter(players = PlayerFilter.You)), each = n(1))),
    )

    // CR 701.20a, 608.2d
    @Test
    fun benefactionOfRhonas() = card(
        name = "Bounty of Rhonas",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Reveal the top five cards of your library. You may put a creature card and/or an enchantment card from among them into your hand. Put the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = seen), bind = "chosen", chooser = Players.You),
            Step.Choose(Choice.Objects(enchantment, n(0), n(1), from = Objects.Except(seen, chosen)), bind = "chosen second", chooser = Players.You),
            Step.Bind(Objects.Union(listOf(chosen, Objects.Bound("chosen second"))), "picked both"),
            move(Objects.Bound("picked both"), Zone.Hand),
            move(Objects.Except(seen, Objects.Bound("picked both")), Zone.Graveyard),
        ),
    )

    // CR 701.20a, 205.4a (nonlegendary), 701.9b (another player chooses)
    @Test
    fun layBareTheHeart() = card(
        name = "Lay the Heart Bare",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonlegendary, nonland card from it. That player discards that card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(not(legendary), nonland), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = chosen)),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 701.21a, 608.2d, 603.6a, 205.3h (Cartouche)
    @Test
    fun trialOfAmbition() = card(
        name = "Ordeal of Ambition",
        cost = "{1}{B}",
        type = "Enchantment",
        text = """
            When this enchantment enters, target opponent sacrifices a creature of their choice.
            When a Cartouche you control enters, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)), bind = "sacrificed",
                chooser = Players.Target("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent)),
        triggered(enters(and(sub("Cartouche"), you)), move(Objects.Self, Zone.Hand)),
    )

    // ---- Searches, tapping and untapping

    // CR 701.23a, 701.24a, 201.2 (a card's name), 613.4c
    @Test
    fun gideonsResolve() = card(
        name = "Resolve of the Champion",
        cost = "{4}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you may search your library and/or graveyard for a card named Gideon, Dune Exemplar, reveal it, and put it into your hand. If you search your library this way, shuffle.
            Creatures you control get +1/+1.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.Search(Players.You, ObjectFilter.Named("Gideon, Dune Exemplar"), max = n(1), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Hand),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
        static(pt(1, 1), affects = Objects.Each(creatureYouControl)),
    )

    // CR 603.6a, 608.2d, 701.26a
    @Test
    fun bindingMummy() = card(
        name = "Wrapping Mummy",
        cost = "{1}{W}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "Whenever another Zombie you control enters, you may tap target artifact or creature.",
    ) parsesTo abilities(
        triggered(enters(and(another, zombie, you)), Step.May(listOf(tapIt(target("permanent"))), player = Players.You),
            targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 602.5b, 701.26b, 205.3j (Gideon, a planeswalker type)
    @Test
    fun companionOfTheTrials() = card(
        name = "Falcon of the Trials",
        cost = "{2}{W}",
        type = "Creature — Bird Soldier",
        pt = "2/2",
        text = """
            Flying
            {1}{W}: Untap target creature. Activate only if you control a Gideon planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{1}{W}"), untapIt(target("creature")), targets = listOf(slot("creature", creature)),
            rules = anyTime.copy(condition = Condition.Exists(and(sub("Gideon"), planeswalker, you), atLeast = 1))),
    )

    // CR 510.2, 603.2, 701.26b
    @Test
    fun initiatesCompanion() = card(
        name = "Initiate's Prowler",
        cost = "{1}{G}",
        type = "Creature — Cat",
        pt = "3/1",
        text = "Whenever this creature deals combat damage to a player, untap target creature or land.",
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, untapIt(target("permanent")), targets = listOf(slot("permanent", or(creature, land)))),
    )

    // CR 603.6a, 701.26b
    @Test
    fun sparringMummy() = card(
        name = "Duelling Mummy",
        cost = "{3}{W}",
        type = "Creature — Zombie",
        pt = "3/3",
        text = "When this creature enters, untap target creature.",
    ) parsesTo abilities(
        triggered(entersSelf, untapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )
}
