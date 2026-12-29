package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** GRN chunk 04: permanents: a surveil that may look at more cards, a draw replaced by a look, play from the top of the library with play
 * from hand forbidden, intervening "if"s comparing the creature entering or dying with this one and counting this one's counters, an
 * optional fight with the chosen target, an exile-or-sacrifice upkeep, combat damage triggers exiling with hit counters, stealing a
 * face-down card or redrawing the hand, planeswalker conditions, a loyalty ability counting the graveyard and mana whose spending adds a
 * counter. The test cards are invented, with the real cards' oracle text. */
class GrnChunk04PermanentsTest {
    private val yourGraveyardCards = Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val creatureCards: Value = count(inYourGraveyard(creature))
    private val hit = CounterKind.Named("hit")
    private val thatPlayer = Players.EventPlayer
    private fun Ability.Triggered.undergrowth() = copy(abilityWord = "Undergrowth")

    // CR 614.1a, 701.25a: each surveil of yours may look at two more cards (Alice chooses each time); CR 701.24a: exiling it pays for the
    // shuffle of your graveyard into your library
    @Test
    fun enhancedSurveillance() = card(
        name = "Heightened Watch",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            You may look at an additional two cards each time you surveil.
            Exile this enchantment: Shuffle your graveyard into your library.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You),
            modify = listOf(Modification.AddAmount(n(2))), optional = true)),
        activated(cost(CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), move(yourGraveyardCards, Zone.Library), shuffle),
    )

    // CR 701.9a: all the cards in your hand (an empty hand discards none); "that many": the cards discarded; CR 702.19b
    @Test
    fun bookDevourer() = card(
        name = "Tome Gorger",
        cost = "{5}{R}",
        type = "Creature — Beast",
        pt = "4/5",
        text = """
            Trample
            Whenever this creature deals combat damage to a player, you may discard all the cards in your hand. If you do, draw that many cards.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(combatDamageToAPlayer, Step.May(listOf(
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))),
                postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded"))))), player = Players.You)),
    )

    // CR 401.5: you may look at the top card any time; CR 601.2a, 305.1: lands and spells from the top of your library; CR 101.2: playing
    // from your hand is forbidden (the "can't" wins), a spell tested by where it is cast from
    @Test
    fun experimentalFrenzy() = card(
        name = "Frenzied Tinkering",
        cost = "{3}{R}",
        type = "Enchantment",
        text = """
            You may look at the top card of your library any time.
            You may play lands and cast spells from the top of your library.
            You can't play lands or cast spells from your hand.
            {3}{R}: Destroy this enchantment.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Land, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        // xln fixes: "your hand", a card you own (CR 400.3)
        playerStatic(Mechanic.CantPlayLands(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), asPlayed = true),
            Mechanic.CantCast(and(ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        activated(manaCost("{3}{R}"), destroy(Objects.Self)),
    )

    // CR 603.4: the counters are counted as a red spell is cast and again as the trigger resolves; CR 605.1a: a mana ability whose cost
    // removes three counters
    @Test
    fun runawaySteamKin() = card(
        name = "Boilover Kin",
        cost = "{1}{R}",
        type = "Creature — Elemental",
        pt = "1/1",
        text = """
            Whenever you cast a red spell, if this creature has fewer than three +1/+1 counters on it, put a +1/+1 counter on this creature.
            Remove three +1/+1 counters from this creature: Add {R}{R}{R}.
        """,
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.OfColor(Color.Red)), counters(Objects.Self),
            interveningIf = Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 3)))),
        activated(cost(CostPart.RemoveCounters(kind = p1p1, amount = n(3), from = CostObjects.Self)), add(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}")!!))),
    )

    // CR 115.1: up to one target, a creature with flying you don't control; CR 608.2h: X counted as it resolves; "that creature" is the
    // target, fought only if chosen and Alice wants (CR 701.14a, b); CR 207.2c: undergrowth is an ability word
    @Test
    fun kraulHarpooner() = card(
        name = "Bog Harpooner",
        cost = "{1}{G}",
        type = "Creature — Insect Warrior",
        pt = "3/2",
        text = """
            Reach
            Undergrowth — When this creature enters, choose up to one target creature you don't control with flying. This creature gets +X/+0 until end of turn, where X is the number of creature cards in your graveyard, then you may have this creature fight that creature.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf,
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(creatureCards, n(0))),
            Step.May(listOf(doing(Effect.Fight(Objects.Self, target("creature")))), player = Players.You),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)), kw(Keyword.Flying)), min = 0)))
            .undergrowth(),
    )

    // CR 610.3, 400.7: "that card" is the card the exile moved, a new object in exile, not this creature; CR 601.2a, 609.4b: it may be cast
    // with mana of any type while it stays exiled (a card cast or returned is a new object again, so the permission ends)
    @Test
    fun mayCastThatCardOfAnEntersTrigger() = card(
        name = "Ransom Warden",
        cost = "{3}{U}{B}",
        type = "Creature — Human Rogue",
        pt = "2/4",
        text = "When this creature enters, exile another target creature or artifact until this creature leaves the battlefield. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely)),
            targets = listOf(slot("permanent", and(another, or(creature, artifact))))),
    )

    // CR 603.4, 603.6a: "that creature" is the other creature entering or dying (its power as it last existed when it died, CR 603.10a),
    // compared with this one's on trigger and on resolution; CR 613.4c: trample while it has three counters
    @Test
    fun peltCollector() = card(
        name = "Hide Collector",
        cost = "{G}",
        type = "Creature — Elf Warrior",
        pt = "1/1",
        text = """
            Whenever another creature you control enters or dies, if that creature's power is greater than this creature's, put a +1/+1 counter on this creature.
            As long as this creature has three or more +1/+1 counters on it, it has trample.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(and(another, creatureYouControl), to = Zone.Battlefield),
            EventPattern.ZoneChange(and(another, creatureYouControl), from = Zone.Battlefield, to = Zone.Graveyard))),
            counters(Objects.Self),
            interveningIf = Condition.Compare(power(Objects.EventObject(EventRole.Object)), Comparison.Greater, power(Objects.Self))),
        static(has(Keyword.Trample), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 3))),
    )

    // CR 608.2c: "If you do": a creature card was exiled; otherwise (none in your graveyard) Alice sacrifices this creature; CR 702.19b
    @Test
    fun charnelTroll() = card(
        name = "Ossuary Troll",
        cost = "{1}{B}{G}",
        type = "Creature — Troll",
        pt = "4/4",
        text = """
            Trample
            At the beginning of your upkeep, exile a creature card from your graveyard. If you do, put a +1/+1 counter on this creature. Otherwise, sacrifice it.
            {B}{G}, Discard a creature card: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.Compare(Value.Count(Objects.Bound("exiled")), Comparison.AtLeast, n(1)), counters(Objects.Self),
                otherwise = listOf(doing(Effect.Sacrifice(Objects.Self, by = Players.You))))),
        activated(cost(mana("{B}{G}"), CostPart.Discard(CostObjects.Choose(creature, count = n(1)))), counters(Objects.Self)),
    )

    // CR 611.3a: the abilities apply while Alice has surveilled this turn (CR 701.25a); the granted trigger is the creature's own
    @Test
    fun darkbladeAgent() = card(
        name = "Shadowknife Agent",
        cost = "{1}{U}{B}",
        type = "Creature — Human Assassin",
        pt = "2/3",
        text = "As long as you've surveilled this turn, this creature has deathtouch and \"Whenever this creature deals combat damage to a player, you draw a card.\"",
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch, triggered(combatDamageToAPlayer, draw(1))),
            condition = Condition.HappenedThisTurn(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You), atLeast = 1,
                measure = Measure.Events)),
    )

    // CR 115.1: a creature the damaged player controls; CR 400.7, 122.1: the hit counter goes on the card in exile; CR 104.3e: that player
    // loses with three exiled cards they own with hit counters, checked as it resolves; CR 701.24a: then Ixtra is shuffled into its
    // owner's library
    @Test
    fun etrataTheSilencer() = card(
        name = "Ixtra, the Quieter",
        cost = "{2}{U}{B}",
        type = "Legendary Creature — Vampire Assassin",
        pt = "3/5",
        text = """
            Ixtra can't be blocked.
            Whenever Ixtra deals combat damage to a player, exile target creature that player controls and put a hit counter on that card. That player loses the game if they own three or more exiled cards with hit counters on them. Ixtra's owner shuffles Ixtra into their library.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlocked),
        triggered(combatDamageToAPlayer,
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            counters(Objects.Bound("exiled"), kind = hit),
            ifThen(Condition.Exists(and(inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Is(thatPlayer)), ObjectFilter.HasCounter(hit, atLeast = 1)),
                atLeast = 3), doing(Effect.LoseGame(thatPlayer))),
            move(Objects.Self, Zone.Library),
            doing(Effect.Shuffle(Players.OwnerOf(Objects.Self))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(thatPlayer)))))),
    )

    // CR 406.3: Alice looked at the card she exiles face down, so she may go on looking at it; CR 601.2a, 609.4b: she may cast it while it
    // stays exiled, with mana of any type; the other two go to their owner's graveyard
    @Test
    fun thiefOfSanity() = card(
        name = "Thief of Reason",
        cost = "{1}{U}{B}",
        type = "Creature — Specter",
        pt = "2/2",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, look at the top three cards of that player's library, exile one of them face down, then put the rest into their graveyard. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            doing(Effect.LookAt(Objects.LibraryCards(thatPlayer, n(3), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Graveyard))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayLookAt(Objects.Bound("exiled"))), Affected.Players(Players.You), Duration.Indefinitely)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(whileExiled()), Duration.Indefinitely))),
    )

    // CR 614.1a, 614.11: each draw of yours is replaced, also with an empty library; the card is put into your hand, not drawn (CR 121.1)
    @Test
    fun underrealmLich() = card(
        name = "Deepvault Lich",
        cost = "{3}{B}{G}",
        type = "Creature — Zombie Elf Shaman",
        pt = "4/3",
        text = """
            If you would draw a card, instead look at the top three cards of your library, then put one into your hand and the rest into your graveyard.
            Pay 4 life: This creature gains indestructible until end of turn. Tap it.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Draw(PlayerFilter.You), instead = Instructions(steps = listOf(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), bind = "seen", players = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Graveyard))))))),
        activated(cost(CostPart.PayLife(n(4))), gains(Objects.Self, Keyword.Indestructible), tapIt(Objects.Self)),
    )

    // CR 106.6: the colored mana's spell, if a multicolored creature spell, becomes a creature that enters with an additional counter
    // (CR 614.1c); the colorless mana has no rider
    @Test
    fun guildmagesForum() = card(
        name = "Conclave Forum",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color. If that mana is spent on a multicolored creature spell, that creature enters with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)),
            spellGets = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
            spellGetsIf = and(ObjectFilter.Multicolored, creature, spellFilter)), Players.You))),
    )

    // CR 603.4: the attack trigger needs a Ral planeswalker on trigger and on resolution; CR 608.2h: the cards in Alice's hand counted as
    // it resolves; CR 702.19b
    @Test
    fun ralsStaticaster() = card(
        name = "Ral's Arcbinder",
        cost = "{2}{U}{R}",
        type = "Creature — Lizard Wizard",
        pt = "3/3",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            Whenever this creature attacks, if you control a Ral planeswalker, this creature gets +1/+0 for each card in your hand until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf,
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(Value.HandSize(Players.You), n(0))),
            interveningIf = Condition.Exists(and(sub("Ral"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1)),
    )

    // CR 606.4: loyalty abilities; "That creature" is the target of the +2; CR 608.2h: the −10 puts one counter on each creature you
    // control for each creature card in your graveyard as it resolves
    @Test
    fun vraskaRegalGorgon() = card(
        name = "Sisska, Marble Gorgon",
        cost = "{5}{B}{G}",
        type = "Legendary Planeswalker — Vraska",
        loyalty = "5",
        text = """
            [+2]: Put a +1/+1 counter on up to one target creature. That creature gains menace until end of turn.
            [−3]: Destroy target creature.
            [−10]: For each creature card in your graveyard, put a +1/+1 counter on each creature you control.
        """,
    ) parsesTo abilities(
        loyalty(2, counters(target("creature")), gains(target("creature"), Keyword.Menace), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, destroy(target("creature")), targets = listOf(slot("creature", creature))),
        loyalty(-10, counters(Objects.Each(creatureYouControl), creatureCards)),
    )

    // CR 603.10a: its power as it last existed on the battlefield; CR 603.4: only while you control a Vraska planeswalker
    @Test
    fun attendantOfVraska() = card(
        name = "Acolyte of Vraska",
        cost = "{1}{B}{G}",
        type = "Creature — Zombie Soldier",
        pt = "3/3",
        text = "When this creature dies, if you control a Vraska planeswalker, you gain life equal to this creature's power.",
    ) parsesTo abilities(
        triggered(diesSelf, doing(Effect.GainLife(Players.You, power(Objects.Self))),
            interveningIf = Condition.Exists(and(sub("Vraska"), ObjectFilter.Type(CardType.Planeswalker), you), atLeast = 1)),
    )
}
