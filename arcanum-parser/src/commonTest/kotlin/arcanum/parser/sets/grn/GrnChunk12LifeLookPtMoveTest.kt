package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 12: life gain (X life and X cards by the creatures you control, each player gaining life, a planeswalker's optional
 * sacrifice), looks at the top of the library (one to hand and one to the graveyard, a creature or enchantment revealed), power and
 * toughness changes (per Gate, during your turn, other creatures, counters then -4/-4 on a split card), moves (an exile from a
 * graveyard, a return on surveil for 3 life, a discard-cost return from the graveyard, a named-card search, multicolored cards
 * returned) and a creature every creature able to block must block. The test cards are invented, with the real cards' oracle text. */
class GrnChunk12LifeLookPtMoveTest {
    private val instantOrSorcery = or(instant, sorcery)

    // CR 107.3a (X from "where X is"), 608.2h (counted as the spell resolves), 611.2c (the creatures pumped are fixed then)
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun camaraderie() = card(
        name = "Guildhall Fellowship",
        cost = "{4}{G}{W}",
        type = "Sorcery",
        text = "You gain X life and draw X cards, where X is the number of creatures you control. Creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(
            Step.Bind(Objects.Each(creatureYouControl), "counted"),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Bound("counted")))),
            Step.Do(Effect.Draw(Players.You, Value.Count(Objects.Bound("counted")))),
            pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 603.6a, 119.1 (each player gains life)
    @Test
    fun centaurPeacemaker() = card(
        name = "Centaur Truce-Keeper",
        cost = "{1}{G}{W}",
        type = "Creature — Centaur Cleric",
        pt = "3/3",
        text = "When this creature enters, each player gains 4 life.",
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(4, Players.Each(PlayerFilter.Any))),
    )

    // CR 606.4 (loyalty abilities), 701.21a (sacrifice), 608.2c ("If you do"), 114.1 (an emblem), 104.3 (losing the game)
    @Test
    fun vraskaGolgariQueen() = card(
        name = "Vezhra, Undercity Sovereign",
        cost = "{2}{B}{G}",
        type = "Legendary Planeswalker — Vraska",
        loyalty = "4",
        text = """
            [+2]: You may sacrifice another permanent. If you do, you gain 1 life and draw a card.
            [−3]: Destroy target nonland permanent with mana value 3 or less.
            [−9]: You get an emblem with "Whenever a creature you control deals combat damage to a player, that player loses the game."
        """,
    ) parsesTo abilities(
        loyalty(2,
            Step.Pay(cost(sacrificeA(and(another, permanentFilter))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(1), draw(1))),
        loyalty(-3, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, manaValue(Comparison.AtMost, 3))))),
        loyalty(-9, Step.Do(Effect.CreateEmblem(listOf(
            triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
                doing(Effect.LoseGame(Players.EventPlayer)))), Players.You))),
    )

    // CR 606.4, 401.5 (looked at, one to hand, the other to the graveyard), 406.1 (cards in exile), 114.1
    @Test
    fun ralIzzetViceroy() = card(
        name = "Ralzek, Storm Viceroy",
        cost = "{3}{U}{R}",
        type = "Legendary Planeswalker — Ral",
        loyalty = "5",
        text = """
            [+1]: Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
            [−3]: Ralzek deals damage to target creature equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
            [−8]: You get an emblem with "Whenever you cast an instant or sorcery spell, this emblem deals 4 damage to any target and you draw two cards."
        """,
    ) parsesTo abilities(
        loyalty(1,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Zone.Graveyard)),
        loyalty(-3,
            damage(count(and(instantOrSorcery, or(inZone(Zone.Exile), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You))),
                toObjects(target("creature"))),
            targets = listOf(slot("creature", creature))),
        loyalty(-8, Step.Do(Effect.CreateEmblem(listOf(
            triggered(youCast(instantOrSorcery), damage(4, toAny), draw(2), targets = listOf(anyTarget))), Players.You))),
    )

    // CR 701.20a (reveal), 401.4 (the rest on the bottom in a random order)
    @Test
    fun sumalaWoodshaper() = card(
        name = "Sumvale Grovecaller",
        cost = "{2}{G}{W}",
        type = "Creature — Elf Druid",
        pt = "2/1",
        text = "When this creature enters, look at the top four cards of your library. You may reveal a creature or enchantment card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, enchantment), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 301.5 (equipped creature), 205.3i (Gate), 702.20a (vigilance), 702.110a (menace), 702.6a (equip)
    @Test
    fun glaiveOfTheGuildpact() = card(
        name = "Halberd of the Accord",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0 for each Gate you control and has vigilance and menace. (A creature with menace can't be blocked except by two or more creatures.)
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(sub("Gate"), you)), n(0)), has(Keyword.Vigilance, Keyword.Menace), affects = equippedCreature),
        equip("{3}"),
    )

    // CR 611.3a (a static ability's condition), 702.19a (trample)
    @Test
    fun streetRiot() = card(
        name = "Avenue Uprising",
        cost = "{4}{R}",
        type = "Enchantment",
        text = "During your turn, creatures you control get +1/+0 and have trample.",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Trample), affects = Objects.Each(creatureYouControl), condition = Condition.YourTurn),
    )

    // CR 613.4c (other creatures), 111.1 (tokens), 613.1b + 108.3 (each player gains control of what they own)
    @Test
    fun trostaniDiscordant() = card(
        name = "Trevani Concordant",
        cost = "{3}{G}{W}",
        type = "Legendary Creature — Dryad",
        pt = "1/4",
        text = """
            Other creatures you control get +1/+1.
            When Trevani enters, create two 1/1 white Soldier creature tokens with lifelink.
            At the beginning of your end step, each player gains control of all creatures they own.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you))),
        triggered(entersSelf, create(creatureToken("Soldier", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink)), n(2))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.Bound("player"))),
                    Affected.Objects(Objects.Each(and(creature, ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))))),
                    Duration.Indefinitely))))),
    )

    // CR 702.15a (lifelink), 603.5 ("you may" on resolution), 113.6m + 603.4 (a graveyard trigger whose intervening "if" is checked
    // on resolution), 119.4 + 608.2c ("you may pay 3 life. If you do": an optional payment; audit (unsure): a false alarm, Step.Pay is
    // optional unless mandatory)
    @Test
    fun bloodOperative() = card(
        name = "Crimson Infiltrator",
        cost = "{1}{B}{B}",
        type = "Creature — Vampire Assassin",
        pt = "3/1",
        text = """
            Lifelink
            When this creature enters, you may exile target card from a graveyard.
            Whenever you surveil, if this card is in your graveyard, you may pay 3 life. If you do, return this card to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Exile, postBind = "exiled")), Players.You),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        triggered(on(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You)),
            Step.Pay(Cost(listOf(CostPart.PayLife(n(3)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Hand)),
            interveningIf = Condition.ObjectMatches(Objects.Self, inZone(Zone.Graveyard)), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 700.2 (choose one or both), 115.1 (each mode its own target)
    @Test
    fun crushContraband() = card(
        name = "Seize the Smuggled",
        cost = "{3}{W}",
        type = "Instant",
        text = """
            Choose one or both —
            • Exile target artifact.
            • Exile target enchantment.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("artifact"), Zone.Exile), targets = listOf(slot("artifact", artifact))),
            mode(move(target("enchantment"), Zone.Exile), targets = listOf(slot("enchantment", enchantment))),
            max = 2))),
    )

    // CR 709.1 (two halves), 115.6 (up to two targets), 608.2d (a creature chosen as it resolves), 613.4c (-4/-4 after the counters)
    @Test
    fun findFinality() = cardFaces(
        Layout.Split,
        card(
            name = "Exhumation",
            cost = "{B/G}{B/G}",
            type = "Sorcery",
            text = "Return up to two target creature cards from your graveyard to your hand.",
        ) to abilities(
            spell(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2))),
        ),
        card(
            name = "Undoing",
            cost = "{4}{B}{G}",
            type = "Sorcery",
            text = "You may put two +1/+1 counters on a creature you control. Then all creatures get -4/-4 until end of turn.",
        ) to abilities(
            spell(
                Step.Choose(Choice.Objects(creatureYouControl, n(0), n(1)), bind = "chosen", chooser = Players.You),
                counters(Objects.Bound("chosen"), 2),
                pump(Objects.Each(creature), -4, -4)),
        ),
    )

    // CR 702.9a (flying), 602.2 (a discard cost), 113.6m (an ability of a card in the graveyard)
    @Test
    fun kraulSwarm() = card(
        name = "Kraul Hivecloud",
        cost = "{4}{B}",
        type = "Creature — Insect Warrior",
        pt = "4/1",
        text = """
            Flying
            {2}{B}, Discard a creature card: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{2}{B}"), CostPart.Discard(CostObjects.Choose(creature, count = n(1)))), move(Objects.Self, Zone.Hand),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 701.23a (search), 701.23b (only a searched library is shuffled), 201.2 (a card named)
    @Test
    fun ralsDispersal() = card(
        name = "Ralzek's Scattering",
        cost = "{3}{U}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. You may search your library and/or graveyard for a card named Ralzek, Caller of Storms, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Hand),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Ralzek, Caller of Storms"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 105.4 (multicolored), 115.6 (up to three), 608.2n (an instruction exiling the spell itself)
    @Test
    fun vividRevival() = card(
        name = "Vibrant Recall",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Return up to three target multicolored cards from your graveyard to your hand. Exile Vibrant Recall.",
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Hand), move(Objects.Self, Zone.Exile),
            targets = listOf(slot("cards", inYourGraveyard(ObjectFilter.Multicolored), min = 0, max = 3))),
    )

    // CR 702.2b (deathtouch), 509.1c (a requirement to block)
    @Test
    fun ochranAssassin() = card(
        name = "Ochre Stalker",
        cost = "{1}{B}{G}",
        type = "Creature — Elf Assassin",
        pt = "1/1",
        text = """
            Deathtouch
            All creatures able to block this creature do so.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)),
    )
}
