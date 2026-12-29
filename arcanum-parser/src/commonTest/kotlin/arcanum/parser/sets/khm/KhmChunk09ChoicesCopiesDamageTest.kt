package arcanum.parser.sets.khm

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * KHM chunk 09: choices, copies and damage: tokens with different names copied, "its activated abilities can't be activated", mana of one
 * colour and another, the greatest number sharing a creature type, a difference in lands, an untargeted distribution, removing all counters to
 * exile by mana value, a token copy with an extra counter, a snow token, casting one of the top cards free, crewing with toughness, damage to a
 * creature chosen at random, a this-turn damage trigger looking at a hand, a card from outside the game, every creature type everywhere, and
 * exiling the greatest-power creature of a target opponent.
 */
class KhmChunk09ChoicesCopiesDamageTest {
    private val yourUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val typeInCommon = Value.MostSharing(Objects.Each(creatureYouControl), SharedQuality.CreatureType)
    private val chosen = Objects.Bound("chosen")

    // CR 714.2b: chapter abilities; CR 201.2: "with different names" among the chosen tokens; CR 707.2: a copy of each
    @Test
    fun musterAtHrimgard() = card(
        name = "Muster at Hrimgard",
        cost = "{1}{G}{W}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Create a 1/1 white Human Warrior creature token.
            II — Create a 1/1 green Elf Warrior creature token.
            III — Choose any number of artifact tokens and/or creature tokens you control with different names. For each of them, create a token that's a copy of it.
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Human Warrior", listOf(Color.White), 1, 1))),
        chapter(2, create(creatureToken("Elf Warrior", listOf(Color.Green), 1, 1))),
        chapter(3,
            Step.Choose(Choice.Objects(and(or(and(artifact, token), and(creature, token)), you), n(0), null, distinct = SharedQuality.Name), bind = "chosen",
                chooser = Players.You),
            Step.ForEach(Each.Objects(chosen), bind = "entered", steps = listOf(create(TokenSpec.CopyOf(Objects.Bound("entered")))))),
    )

    // CR 602.5: "its activated abilities can't be activated" covers mana abilities too; CR 611.2a: this turn; CR 700.2: modes
    @Test
    fun vornaTideWyrm() = card(
        name = "Vorna, Tide Wyrm",
        cost = "{3}{G}{G}{U}{U}",
        type = "Legendary Creature — Serpent",
        pt = "6/6",
        text = """
            This spell can't be countered.
            At the beginning of each upkeep, create a 3/3 blue Serpent creature token named Vorna's Coil.
            Sacrifice another Serpent: Choose one —
            • Tap target permanent. Its activated abilities can't be activated this turn.
            • Vorna gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), create(creatureToken("Serpent", listOf(Color.Blue), 3, 3, name = "Vorna's Coil"), bind = "created")),
        Ability.Activated(cost(sacrificeA(and(another, sub("Serpent")))), Instructions(modes = modes(
            mode(tapIt(target("permanent")), untilEndOfTurn(target("permanent"), Mechanic.CantBeActivated(manaAbilities = true)),
                targets = listOf(slot("permanent", permanentFilter))),
            mode(gains(Objects.Self, Keyword.Indestructible)))), anyTime),
    )

    // CR 105.1, 106.1: one colour chosen, then another; CR 106.6: the restriction on all four mana
    @Test
    fun unsealTheWaygates() {
        val restriction = and(spellFilter, or(creature, enchantment))
        val words = listOf("Spend this mana only to cast creature or enchantment spells.")
        fun add(color: ColorRef) = doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2), listOf(color)), restriction = restriction, words = words),
            Players.You))
        card(
            name = "Unseal the Waygates",
            cost = "{2}{R}",
            type = "Instant",
            text = """
                Choose one —
                • Add two mana of any one color and two mana of any other color. Spend this mana only to cast creature or enchantment spells.
                • Creatures you control get +1/+0 until end of turn.
            """,
        ) parsesTo abilities(
            modal(
                mode(Step.Choose(Choice.Color(), bind = "color", chooser = Players.You), add(ColorRef.Chosen("color")),
                    add(ColorRef.Other(ColorRef.Chosen("color")))),
                mode(pump(Objects.Each(creatureYouControl), 1, 0))),
        )
    }

    // CR 205.3m: the most creatures you control sharing one creature type; CR 700.2: modes of a triggered ability
    @Test
    fun grimwoodKinseer() = card(
        name = "Grimwood Kinseer",
        cost = "{3}{B}",
        type = "Creature — Elf Cleric",
        pt = "2/5",
        text = """
            When this creature enters, choose one —
            • Each opponent loses X life, where X is the greatest number of creatures you control that have a creature type in common.
            • You gain X life, where X is the greatest number of creatures you control that have a creature type in common.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), typeInCommon))),
            mode(doing(Effect.GainLife(Players.You, typeInCommon)))),
    )

    // CR 714.2b; CR 608.2h: the lands counted as it resolves, "the difference" yours less theirs
    @Test
    fun rousingTheStonefolk() {
        val lands = { player: Players -> count(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(player)))) }
        val theirs = lands(Players.Target("opponent"))
        val yours = count(and(land, you))
        card(
            name = "Rousing the Stonefolk",
            cost = "{4}{R}{G}",
            type = "Enchantment — Saga",
            text = """
                $sagaReminder
                I — Destroy target land.
                II — Put target land card from a graveyard onto the battlefield under your control.
                III — Choose target opponent. If they control fewer lands than you, create a number of 4/4 green Troll Warrior creature tokens with trample equal to the difference.
            """,
        ) parsesTo abilities(
            chapter(1, destroy(target("land")), targets = listOf(slot("land", land))),
            chapter(2, move(target("card"), Zone.Battlefield, controller = Players.You), targets = listOf(slot("card", and(land, inZone(Zone.Graveyard))))),
            chapter(3, ifThen(Condition.Compare(theirs, Comparison.Less, yours),
                create(creatureToken("Troll Warrior", listOf(Color.Green), 4, 4, abilities = listOf(Keyword.Trample)), count = Value.Difference(yours, theirs))),
                targets = listOf(targetOpponent)),
        )
    }

    // CR 608.2d: the creatures chosen and the counters divided as it resolves, one or more each; CR 107.4h, 106.3: {S} spent
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun giftOfRime() {
        val x = Value.Bound("X")
        card(
            name = "Gift of Rime",
            cost = "{3}{G}",
            type = "Snow Sorcery",
            text = "Distribute X +1/+1 counters among any number of creatures you control, where X is the amount of {S} spent to cast this spell. Then draw a card for each creature you control with power 4 or greater.",
        ) parsesTo abilities(
            spell(
                Step.BindValue(Value.ManaSpent(of = Objects.Self, source = ObjectFilter.Super(Supertype.Snow)), "X"),
                Step.Choose(Choice.Objects(and(creatureYouControl, inZone(Zone.Battlefield)), Value.Min(listOf(n(1), x)), x), bind = "chosen", chooser = Players.You),
                doing(Effect.PutCounters(chosen, p1p1, x, distributed = true)),
                Step.Do(Effect.Draw(Players.You, count(and(creature, you, power(Comparison.AtLeast, 4)))))),
        )
    }

    // CR 603.4: the intervening if; CR 608.2c: "them" the +1/+1 counters it names, the number actually removed
    @Test
    fun hvarnWorldGnawer() = card(
        name = "Hvarn, World Gnawer",
        cost = "{1}{B}{G}",
        type = "Legendary Creature — Wolf",
        pt = "3/3",
        text = """
            Whenever a permanent an opponent controls is put into a graveyard from the battlefield, put a +1/+1 counter on Hvarn.
            At the beginning of your upkeep, if Hvarn has one or more +1/+1 counters on it, you may remove all of them. If you do, exile each other nonland permanent with mana value less than or equal to the number of counters removed this way.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(permanentFilter, opponents), from = Zone.Battlefield, to = Zone.Graveyard)), counters(Objects.Self)),
        triggered(yourUpkeep,
            Step.May(listOf(
                doing(Effect.RemoveCounters(Objects.Self, p1p1, Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single), bind = "removed")),
                move(Objects.Each(and(another, nonland, permanentFilter, ObjectFilter.ManaValue(Comparison.AtMost, Value.Bound("removed")))), Zone.Exile)),
                player = Players.You),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1))),
    )

    // CR 707.9b, 614.1c: the extra counter isn't a copiable value but one the token enters with; CR 602.5d: as a sorcery
    @Test
    fun glimmerfjordPool() = card(
        name = "Glimmerfjord Pool",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}.
            {2}{G}{G}{U}, {T}, Sacrifice this land: Create a token that's a copy of target creature you control, except it enters with an additional +1/+1 counter on it. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(arcanum.api.ManaCost.parse("{U}")!!)), Players.You))),
        activated(cost(mana("{2}{G}{G}{U}"), tap, sacrificeSelf),
            doing(Effect.CreateToken(TokenSpec.CopyOf(target("creature")), n(1), Players.You, counters = listOf(CountersToPut(p1p1, n(1))))),
            targets = listOf(slot("creature", creatureYouControl)), rules = asSorcery),
    )

    // CR 111.4, 205.4a: a snow artifact token with its name; CR 608.2g: a spell cast as it resolves, the cards not cast to the bottom; CR 601.3e: each card
    // judged as the spell it would be (a land's Adventure too)
    @Test
    fun brynjaFrostCarver() {
        val looked = Objects.Bound("looked")
        val manalith = FaceDefinition("Rime Monolith", colorIndicator = emptyList(), types = listOf(CardType.Artifact), supertypes = listOf(Supertype.Snow),
            abilities = listOf(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))))
        card(
            name = "Brynja, Frost Carver",
            cost = "{1}{R}{G}",
            type = "Legendary Snow Creature — Troll Warrior",
            pt = "2/4",
            text = """
                {3}, {T}: Create a colorless snow artifact token named Rime Monolith with "{T}: Add one mana of any color."
                {6}{R}{G}, {T}: Look at the top four cards of your library. You may cast a spell from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
            """,
        ) parsesTo abilities(
            activated(cost(mana("{3}"), tap), create(TokenSpec.Defined(manalith))),
            activated(cost(mana("{6}{R}{G}"), tap),
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "looked")),
                doing(Effect.Cast(looked, PlayKind.Cast, withoutPaying = true, caster = Players.You, upTo = 1, resultingSpell = nonland)),
                doing(Effect.Move(Objects.Where(looked, inZone(Zone.Library)), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        )
    }

    // CR 702.122a: crewing counts its toughness instead
    @Test
    fun burlyYak() = card(
        name = "Burly Yak",
        cost = "{1}{W}",
        type = "Creature — Ox",
        pt = "0/6",
        text = "This creature crews Vehicles using its toughness rather than its power.",
    ) parsesTo abilities(
        static(Mechanic.UsesToughnessFor(Keyword.Crew.Kind)),
    )

    // CR 205.3m; CR 115.4: any target
    @Test
    fun cinderstoneWrecker() = card(
        name = "Cinderstone Wrecker",
        cost = "{3}{R}",
        type = "Creature — Giant Wizard",
        pt = "4/2",
        text = "When this creature enters, it deals X damage to any target, where X is the greatest number of creatures you control that have a creature type in common.",
    ) parsesTo abilities(
        whenThisEnters(damage(typeInCommon, toAny), targets = listOf(anyTarget)),
    )

    // CR 608.2d: chosen at random as it resolves, not targeted; CR 609.3: none if there is none
    @Test
    fun emberhulkGiant() = card(
        name = "Emberhulk Giant",
        cost = "{5}{R}{R}",
        type = "Creature — Giant Berserker",
        pt = "7/6",
        text = """
            Trample
            When this creature dies, it deals 7 damage to a creature an opponent controls chosen at random.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(diesSelf,
            Step.Bind(Objects.Random(Objects.Each(and(creatureOpponentControls, inZone(Zone.Battlefield))), n(1)), "chosen"),
            damage(7, toObjects(chosen))),
    )

    // CR 603.7c: a delayed trigger lasting this turn; CR 603.2c: one or more creatures; CR 400.11a: a card from outside the game
    @Test
    fun theCrowsOmen() {
        val flyers = and(creature, you, kw(Keyword.Flying.kind))
        val damage = EventPattern.Damage(flyers, RecipientFilter(players = PlayerFilter.Any), combat = true)
        val hand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.EventPlayer)))
        card(
            name = "The Crow's Omen",
            cost = "{1}{W}{U}",
            type = "Enchantment — Saga",
            text = """
                $sagaReminder
                I — Create a 1/1 blue Bird creature token with flying. You gain 2 life.
                II — Whenever one or more creatures you control with flying deal combat damage to a player this turn, look at that player's hand and draw a card.
                III — You may put a card you own from outside the game on top of your library.
            """,
        ) parsesTo abilities(
            chapter(1, create(creatureToken("Bird", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying))), gainLife(2)),
            // CR 603.2c: once for each player dealt damage, "that player" the one it was dealt to
            chapter(2, doing(Effect.CreateDelayedTrigger(Trigger.On(listOf(damage), oneOrMore = true, batchPerPlayer = true),
                Instructions(steps = listOf(doing(Effect.LookAt(Objects.Each(hand), Players.You)), draw(1))), duration = Duration.EndOfTurn, repeats = true))),
            chapter(3,
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(0), n(1), from = Objects.Each(and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                    bind = "chosen", chooser = Players.You),
                move(chosen, Zone.Library, position = 0)),
        )
    }

    // CR 205.3m, 613.1d: every creature type, for spells and cards outside the battlefield too
    // reaudit2 fixes 05: a card you own on the stack too, as another player's spell (CR 112.1), not a copy (CR 112.1a)
    @Test
    fun facewoodHub() {
        val yours = and(creature, you)
        val elsewhere = or(*listOf(Zone.Hand, Zone.Library, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command).map { inZone(it) }.toTypedArray())
        card(
            name = "Facewood Hub",
            cost = "{4}",
            type = "Artifact",
            text = """
                Creatures you control are every creature type. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
                {3}, {T}: Create a 2/2 blue Shapeshifter creature token with changeling. (It is every creature type.)
            """,
        ) parsesTo abilities(
            static(Mechanic.AllCreatureTypes, affects = Objects.Union(listOf(Objects.Each(yours), Objects.Each(and(creature, spellFilter, you)),
                Objects.Each(and(creature, ObjectFilter.OwnedBy(PlayerFilter.You), elsewhere, cardFilter))))),
            activated(cost(mana("{3}"), tap), create(creatureToken("Shapeshifter", listOf(Color.Blue), 2, 2, abilities = listOf(Keyword.Changeling)))),
        )
    }

    // CR 714.2b; CR 608.2d: you choose among the opponent's creatures tied for the greatest power
    @Test
    fun downfallOfThePretender() {
        val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))
        val greatest = Value.Of(NumericProperty.Power, Objects.Each(and(creature, theirs)), Combine.Greatest)
        card(
            name = "Downfall of the Pretender",
            cost = "{1}{G}{W}",
            type = "Enchantment — Saga",
            text = """
                $sagaReminder
                I, II — Put a +1/+1 counter on up to one target creature.
                III — Exile a creature with the greatest power among creatures target opponent controls.
            """,
        ) parsesTo abilities(
            chapters(listOf(1, 2), counters(target("creature")), targets = listOf(slot("creature", creature, min = 0))),
            chapter(3,
                Step.Choose(Choice.Objects(and(creature, theirs, ObjectFilter.Power(Comparison.Equal, greatest)), n(1), n(1)), bind = "chosen", chooser = Players.You),
                move(chosen, Zone.Exile),
                targets = listOf(targetOpponent)),
        )
    }
}
