package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** Strixhaven chunk 04: doubling (CR 701.10), equip (CR 702.6), fight (CR 701.14), mill (CR 701.17) and Treasure (CR 111.10a). */
class StxChunk04DoubleEquipFightMillTreasureTest {
    private val treasureReminder = "(It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")"
    private val fightReminder = "(Each deals damage equal to its power to the other.)"
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private fun double(objects: Objects, kind: CounterKind?) = doing(Effect.Action(KeywordAction.Double(Doubled.Counters(objects, kind))))
    private val elemental = creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4)
    /** "{U/R}{U/R}, Discard this card: Create a Treasure token." (an activated ability of a card in hand, CR 602.1, 113.6) */
    private val discardForTreasure = activated(cost(mana("{U/R}{U/R}"), CostPart.Discard(CostObjects.Self)), createTreasure())
    private fun untilEndOfTurn(objects: Objects, mechanics: List<Mechanic>) =
        doing(Effect.ApplyMechanics(mechanics, Affected.Objects(objects), Duration.EndOfTurn))

    // CR 701.10b, 107.3: doubled X times, each time +N/+0 with N its power then (3 power, X = 2: +3, then +6)
    @Test
    fun exponentialGrowth() = card(
        name = "Compounding Bloom",
        cost = "{X}{X}{G}{G}",
        type = "Sorcery",
        text = "Until end of turn, double target creature's power X times.",
    ) parsesTo abilities(
        spell(
            Step.Repeat(Value.Announced("X"), listOf(untilEndOfTurn(target("creature"), listOf(Mechanic.ModifyPowerToughness(power(target("creature")), n(0), multiplied = true))))),
            targets = listOf(slot("creature", creature)),
            announced = listOf("X"),
        ),
    )

    // CR 701.10e (doubling counters), 613.4b (base power and toughness, layer 7b), 611.2c (the creatures fixed as it resolves), 608.2h
    @Test
    fun tanazirQuandrix() = card(
        name = "Ozrevan, Fractal Wyrm",
        cost = "{3}{G}{U}",
        type = "Legendary Creature — Elder Dragon",
        pt = "4/4",
        text = """
            Flying, trample
            When Ozrevan, Fractal Wyrm enters, double the number of +1/+1 counters on target creature you control.
            Whenever Ozrevan, Fractal Wyrm attacks, you may have the base power and toughness of other creatures you control become equal to Ozrevan, Fractal Wyrm's power and toughness until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        triggered(entersSelf, double(target("creature"), p1p1), targets = listOf(slot("creature", creatureYouControl))),
        triggered(attacksSelf, Step.May(listOf(untilEndOfTurn(Objects.Each(and(another, creature, you)),
            listOf(Mechanic.SetPowerToughness(power(Objects.Self), toughness(Objects.Self))))), Players.You)),
    )

    // CR 207.2c (ability word), 603.2, 701.10e
    @Test
    fun dragonsguardElite() = card(
        name = "Wyrmward Adept",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "2/2",
        text = """
            Magecraft — Whenever you cast or copy an instant or sorcery spell, put a +1/+1 counter on this creature.
            {4}{G}{G}: Double the number of +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        magecraft(counters(Objects.Self)),
        activated(manaCost("{4}{G}{G}"), double(Objects.Self, p1p1)),
    )

    // CR 701.10b: +X/+Y, its power and toughness as the ability resolves
    @Test
    fun recklessAmplimancer() = card(
        name = "Brash Swellcaster",
        cost = "{1}{G}",
        type = "Creature — Elf Druid",
        pt = "2/2",
        text = "{4}{G}: Double this creature's power and toughness until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{4}{G}"), untilEndOfTurn(Objects.Self, listOf(Mechanic.ModifyPowerToughness(power(Objects.Self), toughness(Objects.Self), multiplied = true)))),
    )

    // CR 702.6c: "Equip [quality] creature" targets only such a creature; 702.6d: either equip ability may be activated
    @Test
    fun teamPennant() = card(
        name = "Rally Streamer",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 and has vigilance and trample.
            Equip creature token {1}
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Vigilance, Keyword.Trample), affects = Objects.AttachedTo(Objects.Self)),
        Keyword.Equip(manaCost("{1}"), onto = and(creature, token)),
        Keyword.Equip(manaCost("{3}")),
    )

    // CR 701.48a (learn), 301.5, 702.6a
    @Test
    fun poetsQuill() = card(
        name = "Bard's Stylus",
        cost = "{1}{B}",
        type = "Artifact — Equipment",
        text = """
            When this Equipment enters, learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)
            Equipped creature gets +1/+1 and has lifelink.
            Equip {1}{B}
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Action(KeywordAction.Learn))),
        static(pt(1, 1), has(Keyword.Lifelink), affects = Objects.AttachedTo(Objects.Self)),
        Keyword.Equip(manaCost("{1}{B}")),
    )

    // CR 301.5, 510.3a (a combat damage trigger of the equipped creature; the Equipment's controller draws), 702.6a
    @Test
    fun zephyrBoots() = card(
        name = "Gustwalker Sandals",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has flying.
            Whenever equipped creature deals combat damage to a player, draw a card, then discard a card.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Flying), affects = Objects.AttachedTo(Objects.Self)),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.AttachedTo(Objects.Self)), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            draw(1), discard(1)),
        Keyword.Equip(manaCost("{2}")),
    )

    // CR 601.2f (a cost reduction judged while casting: another instant or sorcery spell cast this turn, not this one), 701.14a
    @Test
    fun mageDuel() = card(
        name = "Arcane Bout",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            This spell costs {2} less to cast if you've cast another instant or sorcery spell this turn.
            Target creature you control gets +1/+2 until end of turn. Then it fights target creature you don't control. $fightReminder
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.CostChange(what = ObjectFilter.Is(Objects.Self), change = CostChange.Less(ManaCost.parse("{2}")!!, times = n(1)))),
            affects = Affected.Objects(Objects.Self),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(and(another, instantOrSorcery, spellFilter), PlayerFilter.You), atLeast = 1,
                measure = Measure.Events),
        ),
        spell(
            pump(target("creature"), 1, 2),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
        ),
    )

    // CR 700.2 (modes), 701.14a, 118.12 (counter unless its controller pays)
    @Test
    fun decisiveDenial() = card(
        name = "Resolute Refusal",
        cost = "{G}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature you control fights target creature you don't control. $fightReminder
            • Counter target noncreature spell unless its controller pays {3}.
        """,
    ) parsesTo abilities(
        modal(
            mode(
                doing(Effect.Fight(target("creature"), target("second creature"))),
                targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
            ),
            mode(
                Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
                targets = listOf(slot("spell", and(not(creature), spellFilter))),
            ),
        ),
    )

    // CR 712.4 (modal double-faced), 701.17a (each opponent mills that many), 119.9 (life gained this turn), 115.1 (four targets in one graveyard),
    // 608.2c (Restorative Burst exiles itself)
    @Test
    fun pestilentCauldron() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Blighted Kettle",
            cost = "{2}{B}",
            type = "Artifact",
            text = """
                {T}, Discard a card: Create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
                {1}, {T}: Each opponent mills cards equal to the amount of life you gained this turn.
                {4}, {T}: Exile four target cards from a single graveyard. Draw a card.
            """,
        ) to abilities(
            activated(cost(tap, discardACard), create(pest)),
            activated(cost(mana("{1}"), tap), doing(Effect.Mill(Players.Each(PlayerFilter.Opponent),
                Value.EventsThisTurn(EventPattern.GainLife(PlayerFilter.You), Measure.Amount)))),
            activated(cost(mana("{4}"), tap),
                move(target("cards"), Zone.Exile),
                draw(1),
                targets = listOf(slot("cards", inZone(Zone.Graveyard), min = 4, max = 4).copy(sameOwner = true))),
        ),
        card(
            name = "Renewing Surge",
            cost = "{3}{G}{G}",
            type = "Sorcery",
            text = "Return up to two target creature, land, and/or planeswalker cards from your graveyard to your hand. Each player gains 4 life. Exile Renewing Surge.",
        ) to abilities(
            spell(
                move(target("cards"), Zone.Hand),
                gainLife(4, Players.Each(PlayerFilter.Any)),
                move(Objects.Self, Zone.Exile),
                targets = listOf(slot("cards", inYourGraveyard(or(creature, land, ObjectFilter.Type(CardType.Planeswalker))), min = 0, max = 2)),
            ),
        ),
    )

    // CR 702.3b (defender), 701.17a
    @Test
    fun excavatedWall() = card(
        name = "Unearthed Rampart",
        cost = "{1}",
        type = "Artifact Creature — Wall",
        pt = "0/4",
        text = """
            Defender
            {1}, {T}: Mill a card. (Put the top card of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{1}"), tap), mill(1)),
    )

    // CR 701.17c ("milled this way": the card that was milled), 513.1a; the exile cost takes a card of the payer's own graveyard (CR 601.2h,
    // 602.2b; audit: a false alarm, the engine scenario shows an opponent's creature card can't pay it)
    @Test
    fun loreholdExcavation() = card(
        name = "Ruinsite Dig",
        cost = "{R}{W}",
        type = "Enchantment",
        text = """
            At the beginning of your end step, mill a card. If a land card was milled this way, you gain 1 life. Otherwise, this enchantment deals 1 damage to each opponent. (To mill a card, put the top card of your library into your graveyard.)
            {5}, Exile a creature card from your graveyard: Create a tapped 3/2 red and white Spirit creature token.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            mill(1, postBind = "milled"),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("milled"), land)), Comparison.AtLeast, n(1)),
                gainLife(1),
                otherwise = listOf(damage(1, eachOpponent)))),
        activated(cost(mana("{5}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)),
            doing(Effect.CreateToken(creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2), n(1), Players.You, tapped = true))),
    )

    // CR 700.2 (choose two), 701.17a, 608.2c (the land card chosen as it resolves, no target)
    @Test
    fun witherbloomCommand() = card(
        name = "Mirevine Command",
        cost = "{B}{G}",
        type = "Sorcery",
        text = """
            Choose two —
            • Target player mills three cards, then you return a land card from your graveyard to your hand.
            • Destroy target noncreature, nonland permanent with mana value 2 or less.
            • Target creature gets -3/-1 until end of turn.
            • Target opponent loses 2 life and you gain 2 life.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(
                mill(3, Players.Target("player")),
                Step.Choose(Choice.Objects(inYourGraveyard(land), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Hand),
                targets = listOf(targetPlayer),
            ),
            mode(
                destroy(target("permanent")),
                targets = listOf(slot("permanent", and(not(creature), not(land), permanentFilter, manaValue(Comparison.AtMost, 2)))),
            ),
            mode(pump(target("creature"), -3, -1), targets = listOf(slot("creature", creature))),
            mode(loseLife(2, Players.Target("opponent")), gainLife(2), targets = listOf(targetOpponent)),
            min = 2, max = 2,
        ))),
    )

    private fun exiled(filter: ObjectFilter) = Value.Count(Objects.Where(Objects.Bound("exiled"), filter))

    // CR 406.3, 608.2c: each "for each … exiled this way" counts the cards the first sentence exiled, one instruction each (all the Treasures at
    // once, one damage event); 111.10a
    @Test
    fun culminationOfStudies() = card(
        name = "Capstone of Learning",
        cost = "{X}{U}{R}",
        type = "Sorcery",
        text = "Exile the top X cards of your library. For each land card exiled this way, create a Treasure token. For each blue card exiled this way, draw a card. For each red card exiled this way, Capstone of Learning deals 1 damage to each opponent.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, Value.Announced("X"), fromTop = true), Zone.Exile, postBind = "exiled").thisWay(),
            createTreasure(exiled(land)),
            doing(Effect.Draw(Players.You, exiled(ObjectFilter.OfColor(ColorRef.Literal(Color.Blue))))),
            damage(exiled(ObjectFilter.OfColor(ColorRef.Literal(Color.Red))), eachOpponent),
            announced = listOf("X"),
        ),
    )

    // CR 601.2d (4 damage divided among any number of targets, each at least 1), 115.1 (two target permanents), 602.1 (an ability of the card in hand)
    @Test
    fun magmaOpus() = card(
        name = "Molten Magnum",
        cost = "{6}{U}{R}",
        type = "Instant",
        text = """
            Molten Magnum deals 4 damage divided as you choose among any number of targets. Tap two target permanents. Create a 4/4 blue and red Elemental creature token. Draw two cards.
            {U/R}{U/R}, Discard this card: Create a Treasure token.
        """,
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toAny),
            tapIt(target("permanents")),
            create(elemental),
            draw(2),
            targets = listOf(anyTarget.copy(min = n(0), max = null, divided = n(4)), slot("permanents", permanentFilter, min = 2, max = 2)),
        ),
        discardForTreasure,
    )

    // CR 120.3, 401.4 (the rest on the bottom in a random order), 602.1
    @Test
    fun creativeOutburst() = card(
        name = "Inspired Eruption",
        cost = "{3}{U}{U}{R}{R}",
        type = "Instant",
        text = """
            Inspired Eruption deals 5 damage to any target. Look at the top five cards of your library. Put one of them into your hand and the rest on the bottom of your library in a random order.
            {U/R}{U/R}, Discard this card: Create a Treasure token.
        """,
    ) parsesTo abilities(
        spell(
            damage(5, toAny),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            targets = listOf(anyTarget),
        ),
        discardForTreasure,
    )

    // CR 111.4, 111.10a, 602.1
    @Test
    fun elementalMasterpiece() = card(
        name = "Elemental Showpiece",
        cost = "{5}{U}{R}",
        type = "Sorcery",
        text = """
            Create two 4/4 blue and red Elemental creature tokens.
            {U/R}{U/R}, Discard this card: Create a Treasure token. $treasureReminder
        """,
    ) parsesTo abilities(
        spell(create(elemental, n(2))),
        discardForTreasure,
    )

    // CR 111.10a, 613.1f (a granted mana ability, layer 6), 106.6 (mana spendable only on instant and sorcery spells)
    @Test
    fun galazethPrismari() = card(
        name = "Vorathel Prismwing",
        cost = "{2}{U}{R}",
        type = "Legendary Creature — Elder Dragon",
        pt = "3/4",
        text = """
            Flying
            When Vorathel Prismwing enters, create a Treasure token.
            Artifacts you control have "{T}: Add one mana of any color. Spend this mana only to cast an instant or sorcery spell."
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, createTreasure()),
        static(
            has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)), restriction = and(spellFilter, instantOrSorcery),
                words = listOf("Spend this mana only to cast an instant or sorcery spell.")), Players.You)))),
            affects = Objects.Each(and(artifact, you)),
        ),
    )

    // CR 700.2 (choose two), 111.2 (the target player creates the token), 701.9a
    @Test
    fun prismariCommand() = card(
        name = "Chromaflare Command",
        cost = "{1}{U}{R}",
        type = "Instant",
        text = """
            Choose two —
            • Chromaflare Command deals 2 damage to any target.
            • Target player draws two cards, then discards two cards.
            • Target player creates a Treasure token.
            • Destroy target artifact.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(damage(2, toAny), targets = listOf(anyTarget)),
            mode(draw(2, Players.Target("player")), discard(2, Players.Target("player")), targets = listOf(targetPlayer)),
            mode(doing(Effect.CreateToken(treasure, n(1), Players.Target("player"))), targets = listOf(targetPlayer)),
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            min = 2, max = 2,
        ))),
    )

    // CR 702.7b (first strike), 611.2a, 111.10a
    @Test
    fun suddenBreakthrough() = card(
        name = "Abrupt Insight",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Target creature gets +2/+0 and gains first strike until end of turn.
            Create a Treasure token. $treasureReminder
        """,
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 0, has(Keyword.FirstStrike)),
            createTreasure(),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
