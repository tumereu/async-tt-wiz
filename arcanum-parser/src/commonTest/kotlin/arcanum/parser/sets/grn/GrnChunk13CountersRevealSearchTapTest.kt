package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 13: +1/+1 and charge counters (on surveil, on casting instants and sorceries, by sacrificing a creature), a revealed
 * hand, searches (a basic land, a chosen name in three zones), a power set by the instants and sorceries you own, and taps (one or
 * both modes, up to two opponents' creatures, any number of Gates or creatures you control). */
class GrnChunk13CountersRevealSearchTapTest {
    private val charge = CounterKind.Named("charge")
    private val surveilled: Trigger = on(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You))
    private fun drawFor(amount: Value): Step = Step.Do(Effect.Draw(Players.You, amount))

    // CR 708 / 709 (split cards), 122.1 (counters), 702.12 (indestructible), 111.1 (tokens), 702.20 (vigilance)
    @Test
    fun assureAssemble() = cardFaces(
        Layout.Split,
        card(
            name = "Steady Ward", cost = "{G/W}{G/W}", type = "Instant",
            text = "Put a +1/+1 counter on target creature. That creature gains indestructible until end of turn.",
        ) to abilities(spell(counters(target("creature")), gains(target("creature"), Keyword.Indestructible),
            targets = listOf(slot("creature", creature)))),
        card(
            name = "Mass Muster", cost = "{4}{G}{W}", type = "Instant",
            text = "Create three 2/2 green and white Elf Knight creature tokens with vigilance.",
        ) to abilities(spell(create(creatureToken("Elf Knight", listOf(Color.Green, Color.White), 2, 2, listOf(Keyword.Vigilance)), n(3)))),
    )

    // CR 701.25 (surveil), 702.110 (menace), 122.1
    @Test
    fun dimirSpybug() = card(
        name = "Veilwatch Mite",
        cost = "{U}{B}",
        type = "Creature — Insect",
        pt = "1/1",
        text = """
            Flying
            Menace (This creature can't be blocked except by two or more creatures.)
            Whenever you surveil, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Menace,
        triggered(surveilled, counters(Objects.Self)),
    )

    // CR 122.1 (charge counters), 602.1a (removing counters as a cost), 601.2 (cast trigger)
    @Test
    fun firemindsResearch() = card(
        name = "Sparkmind's Study",
        cost = "{U}{R}",
        type = "Enchantment",
        text = """
            Whenever you cast an instant or sorcery spell, put a charge counter on this enchantment.
            {1}{U}, Remove two charge counters from this enchantment: Draw a card.
            {1}{R}, Remove five charge counters from this enchantment: It deals 5 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)), counters(Objects.Self, kind = charge)),
        activated(cost(mana("{1}{U}"), CostPart.RemoveCounters(charge, n(2), CostObjects.Self)), draw(1)),
        activated(cost(mana("{1}{R}"), CostPart.RemoveCounters(charge, n(5), CostObjects.Self)), damage(5, toAny), targets = listOf(anyTarget)),
    )

    // CR 700.2 (modal triggered ability), 603.3c (the mode is chosen as it is put on the stack)
    @Test
    fun knightOfAutumn() = card(
        name = "Harvest Paladin",
        cost = "{1}{G}{W}",
        type = "Creature — Dryad Knight",
        pt = "2/1",
        text = """
            When this creature enters, choose one —
            • Put two +1/+1 counters on this creature.
            • Destroy target artifact or enchantment.
            • You gain 4 life.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(counters(Objects.Self, 2)),
            mode(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
            mode(gainLife(4)),
        ),
    )

    // CR 701.25 (surveil), 702.3b (attacking as though it didn't have defender), 122.1
    @Test
    fun thoughtboundPhantasm() = card(
        name = "Mindbound Wisp",
        cost = "{U}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = """
            Defender
            Whenever you surveil, put a +1/+1 counter on this creature.
            As long as this creature has three or more +1/+1 counters on it, it can attack as though it didn't have defender.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(surveilled, counters(Objects.Self)),
        static(Mechanic.CanAttackDespiteDefender, condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 3))),
    )

    // CR 602.2b (sacrificing another creature as a cost), 602.5d (activate only as a sorcery), 702.110 (menace)
    @Test
    fun undercityNecrolisk() = card(
        name = "Sewerdeep Necrosaur",
        cost = "{3}{B}",
        type = "Creature — Zombie Lizard",
        pt = "3/3",
        text = "{1}, Sacrifice another creature: Put a +1/+1 counter on this creature. It gains menace until end of turn. Activate only as a sorcery. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(and(another, creature))), counters(Objects.Self), gains(Objects.Self, Keyword.Menace), rules = asSorcery),
    )

    // CR 701.20 (reveal), 701.9b (the discarding player discards the card another player chose), 602.5d
    @Test
    fun pilferingImp() = card(
        name = "Pocketing Imp",
        cost = "{B}",
        type = "Creature — Imp",
        pt = "1/1",
        text = """
            Flying
            {1}{B}, {T}, Sacrifice this creature: Target opponent reveals their hand. You choose a nonland card from it. That player discards that card. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{B}"), tap, sacrificeSelf),
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetOpponent), rules = asSorcery),
    )

    // CR 708 / 709 (split cards), 701.23 (search), 205.4c (basic), 611.2c (only creatures you control as it resolves)
    @Test
    fun flowerFlourish() = cardFaces(
        Layout.Split,
        card(
            name = "Seedling Call", cost = "{G/W}", type = "Sorcery",
            text = "Search your library for a basic Forest or Plains card, reveal it, put it into your hand, then shuffle.",
        ) to abilities(spell(search(and(or(sub("Forest"), sub("Plains")), ObjectFilter.Super(Supertype.Basic)), reveal = true),
            move(Objects.Bound("found"), Zone.Hand), shuffle)),
        card(
            name = "Verdant Flourishing", cost = "{4}{G}{W}", type = "Sorcery",
            text = "Creatures you control get +2/+2 until end of turn.",
        ) to abilities(spell(pump(Objects.Each(creatureYouControl), 2, 2))),
    )

    // CR 701.23 (searching hidden zones of another player), 201.3 (choosing a card name)
    @Test
    fun unmooredEgo() = card(
        name = "Unanchored Psyche",
        cost = "{1}{U}{B}",
        type = "Sorcery",
        text = "Choose a card name. Search target opponent's graveyard, hand, and library for up to four cards with that name and exile them. That player shuffles, then draws a card for each card exiled from their hand this way.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You),
            doing(Effect.Search(Players.Target("opponent"), ObjectFilter.ChosenName("name"), max = n(4),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            Step.Bind(Objects.Where(Objects.Bound("found"), inZone(Zone.Hand)), "exiled from hand"),
            Step.Do(Effect.Move(Objects.Bound("found"), arcanum.api.Destination(Zone.Exile), preBind = "exiled this way", arrivedOnly = true)),
            doing(Effect.Shuffle(Players.Target("opponent"))),
            doing(Effect.Draw(Players.Target("opponent"), Value.Count(Objects.Where(Objects.Bound("exiled from hand"), ObjectFilter.Is(Objects.Bound("exiled this way")))))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 604.3 (characteristic-defining ability: cards you own in exile and in your graveyard), 603.3
    @Test
    fun cracklingDrake() = card(
        name = "Sizzlewing Drake",
        cost = "{U}{U}{R}{R}",
        type = "Creature — Drake",
        pt = "*/4",
        text = """
            Flying
            Sizzlewing Drake's power is equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
            When this creature enters, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(and(or(instant, sorcery), or(inZone(Zone.Exile), inZone(Zone.Graveyard)), ObjectFilter.OwnedBy(PlayerFilter.You))), null),
            characteristicDefining = true),
        triggered(entersSelf, draw(1)),
    )

    // CR 700.2 (choose one or both), 115.3 (each mode keeps its own "creature" slot: one creature or two different ones)
    @Test
    fun artfulTakedown() = card(
        name = "Elegant Ambush",
        cost = "{2}{U}{B}",
        type = "Instant",
        text = """
            Choose one or both —
            • Tap target creature.
            • Target creature gets -2/-4 until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
            mode(pump(target("creature"), -2, -4), targets = listOf(slot("creature", creature))),
            max = 2))),
    )

    // CR 701.26a (tap), 608.2c ("tapped this way"; "you may tap any number" is a choice of zero or more), 603.2 (a Gate you control entering)
    @Test
    fun guildSummit() = card(
        name = "Guild Conclave Meeting",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you may tap any number of untapped Gates you control. Draw a card for each Gate tapped this way.
            Whenever a Gate you control enters, draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(not(tapped), sub("Gate"), you), n(0), null), bind = "tapped", chooser = Players.You),
            tapIt(Objects.Bound("tapped")),
            drawFor(Value.Count(Objects.Bound("tapped")))),
        triggered(enters(and(sub("Gate"), you)), draw(1)),
    )

    // CR 701.26a (tap), 115.1 (up to two targets, each controlled by any opponent)
    @Test
    fun intrusivePackbeast() = card(
        name = "Meddling Pack-Ox",
        cost = "{4}{W}",
        type = "Creature — Beast",
        pt = "3/3",
        text = """
            Vigilance
            When this creature enters, tap up to two target creatures your opponents control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, tapIt(target("creatures")), targets = listOf(slot("creatures", creatureOpponentControls, min = 0, max = 2))),
    )

    // CR 508.1 (attack trigger), 608.2c ("tapped this way"), 702.15 (lifelink token), 111.1
    @Test
    fun ledevChampion() = card(
        name = "Ledev Paragon",
        cost = "{1}{G}{W}",
        type = "Creature — Elf Knight",
        pt = "2/2",
        text = """
            Whenever this creature attacks, you may tap any number of untapped creatures you control. This creature gets +1/+1 until end of turn for each creature tapped this way.
            {3}{G}{W}: Create a 1/1 white Soldier creature token with lifelink.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.May(listOf(
                Step.Choose(Choice.Objects(and(not(tapped), creature, you), n(0), null), bind = "tapped", chooser = Players.You),
                tapIt(Objects.Bound("tapped"))), Players.You),
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(Value.Count(Objects.Bound("tapped")), Value.Count(Objects.Bound("tapped"))))),
        activated(manaCost("{3}{G}{W}"), create(creatureToken("Soldier", listOf(Color.White), 1, 1, listOf(Keyword.Lifelink)))),
    )
}
