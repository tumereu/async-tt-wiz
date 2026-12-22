package arcanum.parser.sets.khm

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardTypeRef
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Measure
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.whenThisEnters
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 07: scry, Treasure and "cast" conditions. Invented names, the real cards' oracle text. */
class KhmChunk07ScryTreasureTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val planeswalker: ObjectFilter = ObjectFilter.Type(arcanum.api.CardType.Planeswalker)
    private val snowSpent = Value.ManaSpent(of = Objects.Self, source = ObjectFilter.Super(Supertype.Snow))
    private val ofChosenCardType = and(cardFilter, ObjectFilter.Type(CardTypeRef.Chosen("type")))
    /** "each card in your hand and each foretold card you own in exile" (CR 402.1, 702.143a) */
    private val foretoldPlusHand = Value.Sum(listOf(Value.HandSize(Players.You), count(ObjectFilter.And(listOf(
        ObjectFilter.HasStatus(Status.Marked(arcanum.api.ObjectMark.Foretold)), ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.InZone(Zone.Exile))))))
    private fun addMana(text: String) = doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(text)!!)), Players.You))

    // CR 402.1 (a hand's cards), CR 702.143a (foretold cards in exile); CR 205.2a (a card type chosen), CR 401.4 (the rest on the bottom in any
    // order); CR 120.3 / 510.1 (combat damage to a player), CR 701.22a (scry)
    @Test
    fun vorundGodOfTheSpheres() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Vorund, God of the Spheres",
            cost = "{3}{U}{U}",
            type = "Legendary Creature — God",
            pt = "1/1",
            text = """
                Vorund gets +1/+1 for each card in your hand and each foretold card you own in exile.
                At the beginning of your end step, choose a card type, then reveal the top two cards of your library. Put all cards of the chosen type revealed this way into your hand and the rest on the bottom of your library in any order.
            """,
        ) to abilities(
            static(Mechanic.ModifyPowerToughness(
                foretoldPlusHand,
                foretoldPlusHand)),
            triggered(stepBegins(TurnStep.End, PlayerFilter.You),
                Step.Choose(Choice.CardType(), bind = "type", chooser = Players.You),
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(2), fromTop = true), bind = "seen")),
                move(Objects.Where(Objects.Bound("seen"), ofChosenCardType), Zone.Hand),
                move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), ofChosenCardType)),
                    Zone.Library, position = -1)),
        ),
        card(
            name = "Skrikka, Murmuring Crow",
            cost = "{1}{U}",
            type = "Legendary Creature — Bird",
            pt = "2/3",
            text = """
                Flying
                Whenever Skrikka deals combat damage to a player, return it to its owner's hand, then scry 2.
            """,
        ) to abilities(
            Keyword.Flying,
            triggered(combatDamageToAPlayer, move(Objects.Self, Zone.Hand), scry(2)),
        ),
    )

    // CR 715.2b (chapter abilities), CR 120.3 (each non-Giant creature and each planeswalker dealt damage); CR 603.7c (a delayed trigger that
    // lasts this turn), CR 202.3 (mana value)
    @Test
    fun clashOfRimeAndFlame() = card(
        name = "Clash of Rime and Flame",
        cost = "{3}{U}{R}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — This Saga deals 4 damage to each non-Giant creature and each planeswalker.
            II — Scry 3.
            III — Whenever you cast a spell with mana value 5 or greater this turn, draw two cards, then discard a card.
        """,
    ) parsesTo abilities(
        chapter(1, damage(4, toObjects(Objects.Each(or(and(not(sub("Giant")), creature), planeswalker))))),
        chapter(2, scry(3)),
        chapter(3, doing(Effect.CreateDelayedTrigger(youCast(and(spellFilter, manaValue(Comparison.AtLeast, 5))), Instructions(steps = listOf(draw(2), discard(1))),
            duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 107.4h ({S}: mana from a snow source), CR 601.2h (mana spent to cast it), CR 701.22a (scry X, then draw)
    @Test
    fun etchedWisdom() = card(
        name = "Etched Wisdom",
        cost = "{3}{U}{U}",
        type = "Snow Instant",
        text = "Scry X, where X is the amount of {S} spent to cast this spell, then draw three cards. ({S} is mana from a snow source.)",
    ) parsesTo abilities(
        spell(doing(Effect.Scry(Players.You, snowSpent)), draw(3)),
    )

    // CR 601.2 / 608.2g (cast while the trigger resolves), CR 110.4b (a permanent spell: a card of a permanent type in a hand), CR 202.3; "If you
    // don't": no spell cast (CR 608.2c)
    @Test
    fun seekingTheSummit() = card(
        name = "Seeking the Summit",
        cost = "{G}{G}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, you may cast a permanent spell from your hand with mana value equal to 1 plus the greatest mana value among other permanents you control without paying its mana cost. If you don't, scry 1.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            // reaudit fixes 02: the spell's types and mana value, judged on the face it is cast as (CR 601.3e)
            doing(Effect.Cast(Objects.Each(and(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), PlayKind.Cast, withoutPaying = true,
                bind = "cast", caster = Players.You, upTo = 1, resultingSpell = and(permanentCard, ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(n(1),
                    Value.Of(NumericProperty.ManaValue, Objects.Each(and(another, permanentFilter, you)), Combine.Greatest))))))),
            ifThen(Condition.Not(Condition.NonEmpty("cast")), scry(1))),
    )

    // CR 606.4 (loyalty abilities), CR 120.3 (one amount: 2 times the cards drawn this turn, CR 121.2), CR 509.1b (can't be blocked), CR 603.7
    // (a delayed trigger for that creature this turn); CR 111.10 (Shard tokens)
    @Test
    fun tamoVeris() = card(
        name = "Tamo Veris",
        cost = "{X}{W}{U}{U}",
        type = "Legendary Planeswalker — Niko",
        loyalty = "3",
        text = """
            When Tamo Veris enters, create X Shard tokens. (They're enchantments with "{2}, Sacrifice this token: Scry 1, then draw a card.")
            [+1]: Up to one target creature you control can't be blocked this turn. Whenever that creature deals damage this turn, return it to its owner's hand.
            [−1]: Tamo Veris deals 2 damage to target tapped creature for each card you've drawn this turn.
            [−1]: Create a Shard token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(arcanum.api.TokenSpec.Predefined("Shard"), Value.CastX(of = Objects.Self))),
        loyalty(1,
            untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.Damage(ObjectFilter.Is(target("creature")), arcanum.api.RecipientFilter())),
                Instructions(steps = listOf(move(Objects.EventObject(arcanum.api.EventRole.Source), Zone.Hand))), duration = Duration.EndOfTurn, repeats = true)),
            targets = listOf(slot("creature", creatureYouControl, min = 0))),
        loyalty(-1, damage(Value.Times(Value.EventsThisTurn(EventPattern.Draw(PlayerFilter.You), Measure.Events), 2), toObjects(target("creature"))),
            targets = listOf(slot("creature", and(tapped, creature)))),
        loyalty(-1, create(arcanum.api.TokenSpec.Predefined("Shard"))),
    )

    // CR 603.10a (a dies trigger looks back), CR 700.4 (died: put into a graveyard from the battlefield), the condition checked as it resolves
    // (not an intervening if, CR 603.4); CR 701.22a
    @Test
    fun sigraFrostEyes() = card(
        name = "Sigra Frost-Eyes",
        cost = "{3}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/3",
        text = """
            When Sigra Frost-Eyes enters, scry 3.
            When Sigra Frost-Eyes dies, draw three cards if three or more creatures died this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, scry(3)),
        triggered(diesSelf, ifThen(Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard),
            atLeast = 3, measure = Measure.Objects), draw(3))),
    )

    // CR 715.2b; CR 603.12 (a reflexive trigger: "When you do"), revealing a card from the hand (CR 701.20a; audit: the reveal cost's cards are
    // the payer's hand, a false alarm); CR 601.2f (the next Giant spell costs {2} less)
    @Test
    fun marchOfTheJotuns() = card(
        name = "March of the Jotuns",
        cost = "{U}{R}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Scry 2.
            II — Draw a card. Then you may reveal a Giant card from your hand. When you do, this Saga deals 2 damage to target opponent or planeswalker.
            III — The next Giant spell you cast this turn costs {2} less to cast.
        """,
    ) parsesTo abilities(
        chapter(1, scry(2)),
        chapter(2, draw(1),
            Step.Pay(cost(CostPart.Reveal(CostObjects.Choose(sub("Giant"), n(1)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(damage(2, Recipients(target = "opponent or planeswalker")),
                targets = listOf(arcanum.api.TargetSlot("opponent or planeswalker", arcanum.api.TargetKind.Either(planeswalker, PlayerFilter.Opponent),
                    min = n(1), max = n(1)))))),
        chapter(3, doing(Effect.ApplyMechanics(listOf(Mechanic.CostChange(and(sub("Giant"), spellFilter, you),
            arcanum.api.CostChange.Less(ManaCost.parse("{2}")!!, n(1)))),
            Affected.NextSpells(and(sub("Giant"), spellFilter, you), 1), Duration.EndOfTurn))),
    )

    // CR 614.1c (enters tapped), CR 605.1a (a mana ability), CR 602.5d (activate only as a sorcery), CR 120.3 (each creature dealt damage)
    @Test
    fun muspelCinderspire() = card(
        name = "Muspel Cinderspire",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R}.
            {2}{U}{U}{R}, {T}, Sacrifice this land: Scry 2. This land deals 2 damage to each creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{R}")),
        activated(cost(mana("{2}{U}{U}{R}"), tap, sacrificeSelf), scry(2), damage(2, toObjects(Objects.Each(creature))), rules = asSorcery),
    )

    // CR 603.2 (one ability, two events: attacks, or becomes the target of a spell, CR 115.10); CR 111.10a (Treasure); CR 613.1f (an ability
    // Treasures have)
    @Test
    fun gildwingDrake() = card(
        name = "Gildwing Drake",
        cost = "{3}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying, haste
            Whenever this creature attacks or becomes the target of a spell, create a Treasure token.
            Treasures you control have "{T}, Sacrifice this artifact: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)),
            EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), spellFilter))), createTreasure()),
        static(has(activated(cost(tap, sacrificeSelf), doing(Effect.AddMana(ManaProduction(anyOneColor(2)), Players.You)))),
            affects = Objects.Each(and(sub("Treasure"), you))),
    )

    // CR 701.8a (destroy), CR 608.2h (what was destroyed, as it last existed); CR 111.10a
    @Test
    fun shatteringWindfall() = card(
        name = "Shattering Windfall",
        cost = "{3}{R}",
        type = "Instant",
        text = "Destroy target artifact or land. If an artifact is destroyed this way, create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(target("permanent"), preBind = "destroyed")),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("destroyed"), artifact)), Comparison.AtLeast, n(1)), createTreasure()),
            targets = listOf(slot("permanent", or(artifact, land))),
        ),
    )

    // CR 715.2b; CR 701.23a (search for a card named so, or an Equipment card: audit, "an Equipment card" is a kind, not a name, CR 201.2)
    @Test
    fun smeltingTheRuneBlade() = card(
        name = "Smelting the Rune Blade",
        cost = "{1}{R}{W}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Create a Treasure token.
            III — Search your library for a card named Brodir, God of Strife or an Equipment card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), createTreasure()),
        chapter(3, search(or(ObjectFilter.Named("Brodir, God of Strife"), equipment), reveal = true), move(Objects.Bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 613.4c (other Dwarves +1/+0), CR 701.26a (becomes tapped), CR 701.21a (sacrifice five Treasures as a cost), CR 701.23a
    @Test
    fun hildaBrashBandit() = card(
        name = "Hilda, Brash Bandit",
        cost = "{1}{R}",
        type = "Legendary Creature — Dwarf Berserker",
        pt = "2/1",
        text = """
            Other Dwarves you control get +1/+0.
            Whenever a Dwarf you control becomes tapped, create a Treasure token.
            Sacrifice five Treasures: Search your library for an artifact or Dragon card, put that card onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(another, sub("Dwarf"), you))),
        triggered(on(EventPattern.Tap(and(sub("Dwarf"), you))), createTreasure()),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(sub("Treasure"), n(5)))), search(or(artifact, sub("Dragon"))),
            move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 601.2b / 601.2h (discard a card as an additional cost); CR 111.10a
    @Test
    fun grabTheHoard() = card(
        name = "Grab the Hoard",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards and create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2), createTreasure()),
    )

    // CR 602.2 / 601.2h (an exile cost from the activator's own graveyard; audit: a false alarm, CR 404.1); CR 111.10a
    @Test
    fun strongroomThief() = card(
        name = "Strongroom Thief",
        cost = "{1}{R}",
        type = "Creature — Dwarf Rogue",
        pt = "1/3",
        text = "{1}, {T}, Exile a creature card from your graveyard: Create a Treasure token. (It's an artifact with \"{T}, Sacrifice this token: Add one mana of any color.\")",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard)), createTreasure()),
    )

    // CR 701.26a (tap), CR 502.3 (doesn't untap during its controller's next untap step), CR 107.4h / 601.2h ({S} spent to cast it; a
    // permanent keeps it, CR 400.7d)
    @Test
    fun floeWader() = card(
        name = "Floe Wader",
        cost = "{4}{U}",
        type = "Snow Creature — Giant Wizard",
        pt = "4/4",
        text = "When this creature enters, tap target artifact or creature an opponent controls. If {S} was spent to cast this spell, that permanent doesn't untap during its controller's next untap step. ({S} is mana from a snow source.)",
    ) parsesTo abilities(
        whenThisEnters(
            tapIt(target("permanent")),
            ifThen(Condition.Compare(snowSpent, Comparison.Greater, n(0)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("permanent")),
                    Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("permanent")))))),
            targets = listOf(slot("permanent", and(or(artifact, creature), opponents))),
        ),
    )

    // CR 601.2b, 118.9 (an alternative cost from the graveyard while you control a Giant); CR 614.1a (exiled instead of put into the graveyard)
    @Test
    fun peekAtTheStars() = card(
        name = "Peek at the Stars",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
            As long as you control a Giant, you may cast this card from your graveyard by paying {U} rather than paying its mana cost. If you cast this card this way and it would be put into your graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1),
        ),
        static(Mechanic.MayPlay(from = Zone.Graveyard, how = PlayKind.Cast, cost = cost(mana("{U}")), holder = PlayerFilter.You,
            then = Destination(Zone.Exile), thenInsteadOf = Zone.Graveyard),
            condition = Condition.Exists(and(sub("Giant"), you), atLeast = 1)),
    )
}
