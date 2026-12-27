package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * WAR chunk 12: borrowed loyalty abilities, life gain, looks at the library, blocker limits, moves between zones and replacements
 * as permanents enter. The cards are invented, with the real cards' oracle text and the names replaced.
 */
class WarChunk12LooksMovesReplacementsTest {

    private val creatureCardInYourGraveyard = inYourGraveyard(creature)
    private val opponentEach = arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent))
    private fun ofOpponent(filter: ObjectFilter) = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent"))).let { and(filter, it) }

    // ---- Gain abilities of

    // CR 613.1f, 606.2: it has the loyalty abilities of every other planeswalker; CR 101.4: each opponent chooses their own card;
    // CR 104.3e, 205.4e: "a legendary creature or planeswalker" is a legendary creature or a legendary planeswalker (audit: the model
    // reads "legendary" for both alternatives, so a nonlegendary planeswalker doesn't save an opponent; a false alarm on today's parser)
    @Test
    fun vexothDragonSovereign() = card(
        name = "Vexoth, Dragon-Sovereign",
        cost = "{U}{B}{B}{B}{R}",
        type = "Legendary Planeswalker — Bolas",
        loyalty = "4",
        text = """
            Vexoth has all loyalty abilities of all other planeswalkers on the battlefield.
            [+1]: You draw a card. Each opponent exiles a card from their hand or a permanent they control.
            [−3]: Destroy target creature or planeswalker.
            [−8]: Each opponent who doesn't control a legendary creature or planeswalker loses the game.
        """,
    ) parsesTo abilities(
        static(Mechanic.GainAbilitiesOf(Objects.Each(and(another, planeswalker)), onlyLoyalty = true)),
        loyalty(1, draw(1), Step.ForEach(opponentEach, bind = "opponent", together = true, steps = listOf(
            Step.Choose(Choice.Objects(or(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))),
                ofOpponent(permanentFilter)), n(1), n(1)), bind = "chosen", chooser = Players.Bound("opponent")),
            move(Objects.Bound("chosen"), Zone.Exile),
        ))),
        loyalty(-3, destroy(target("permanent")), targets = listOf(slot("permanent", or(creature, planeswalker)))),
        loyalty(-8, Step.ForEach(opponentEach, bind = "opponent", together = true, steps = listOf(
            ifThen(Condition.Not(Condition.Exists(ofOpponent(and(or(creature, planeswalker), legendary)), atLeast = 1)),
                doing(Effect.LoseGame(Players.Bound("opponent")))),
        ))),
    )

    // ---- Gain life

    // CR 602.2, 118.3: a creature or a planeswalker sacrificed as the cost; CR 119.1, 121.1
    @Test
    fun emberReaper() = card(
        name = "Ember Reaper",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = "{3}, Sacrifice a creature or planeswalker: You gain 1 life and draw a card.",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), sacrificeA(or(creature, planeswalker))), gainLife(1), draw(1)),
    )

    // ---- Look

    // CR 701.20a: the chosen card is revealed; CR 401.4: the rest on the bottom in the order you choose (not random)
    @Test
    fun tidewatchAugur() = card(
        name = "Tidewatch Augur",
        cost = "{1}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "1/3",
        text = "When this creature enters, look at the top three cards of your library. You may reveal an instant or sorcery card from among them and put it into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(instant, sorcery), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 107.3a, 601.2b: X announced as it is activated, the same X for the look and the mana value; CR 202.3; CR 401.4 random order
    @Test
    fun wildwoodArkbow() = card(
        name = "Wildwood Arkbow",
        cost = "{1}{G}",
        type = "Legendary Artifact",
        text = "{X}, {T}, Discard a card: Look at the top X cards of your library. You may put a creature card with mana value X or less from among them onto the battlefield. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        Ability.Activated(cost(mana("{X}"), tap, discardACard), Instructions(steps = listOf(
            doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = Value.Announced("X"), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X"))), n(0), n(1),
                from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
        ), announced = listOf("X")), anyTime),
    )

    // ---- Maximum blockers

    // CR 509.1b: a blocking restriction on each creature you control with power 4 or greater
    @Test
    fun contenderTroll() = card(
        name = "Contender Troll",
        cost = "{4}{G}",
        type = "Creature — Troll",
        pt = "6/5",
        text = "Each creature you control with power 4 or greater can't be blocked by more than one creature.",
    ) parsesTo abilities(
        static(Mechanic.MaximumBlockers(1), affects = Objects.Each(and(creature, you, power(Comparison.AtLeast, 4)))),
    )

    // ---- Move

    // CR 700.2: one or both modes, each with its own target (CR 700.2c)
    @Test
    fun succorTheFallen() = card(
        name = "Succor the Fallen",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Return target creature card from your graveyard to your hand.
            • Return target planeswalker card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", creatureCardInYourGraveyard))),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(planeswalker)))),
            min = 1, max = 2))),
    )

    // CR 400.7: "it" is the returned permanent; CR 611.2a: haste until your next turn (CR 500.7)
    @Test
    fun bondOfRekindling() = card(
        name = "Bond of Rekindling",
        cost = "{4}{B}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to the battlefield. It gains haste until your next turn.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield, postBind = "returned"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(Objects.Bound("returned")),
                Duration.UntilYourNextTurn)),
            targets = listOf(slot("card", creatureCardInYourGraveyard))),
    )

    // CR 107.3a; CR 614.1a: "instead" replaces the draw with the bigger effect at 10 or more; CR 402.2 no maximum hand size;
    // CR 701.20 (shuffle), 608.2c: then the spell exiles itself
    @Test
    fun finaleOfInsight() = card(
        name = "Finale of Insight",
        cost = "{X}{U}{U}",
        type = "Sorcery",
        text = """
            Draw X cards. If X is 10 or more, instead shuffle your graveyard into your library, draw X cards, untap up to five lands, and you have no maximum hand size for the rest of the game.
            Exile Finale of Insight.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(Condition.Compare(Value.Announced("X"), Comparison.AtLeast, n(10)),
                move(Objects.Each(and(inZone(Zone.Graveyard), yours)), Zone.Library), shuffle,
                doing(Effect.Draw(Players.You, Value.Announced("X"))),
                Step.Choose(Choice.Objects(land, n(0), n(5)), bind = "untapped", chooser = Players.You),
                untapIt(Objects.Bound("untapped")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.NoMaximumHandSize), Affected.Players(Players.You), Duration.Indefinitely)),
                otherwise = listOf(doing(Effect.Draw(Players.You, Value.Announced("X"))))),
            move(Objects.Self, Zone.Exile),
            announced = listOf("X"),
        ),
    )

    // CR 508.4: put onto the battlefield attacking (it was never declared); CR 603.7: the delayed trigger returns that permanent;
    // CR 603.6c, 603.10a: a leaves-the-battlefield trigger for either zone, the new object put third from the top (CR 400.7)
    @Test
    fun ulgrathTheRendBoar() = card(
        name = "Ulgrath, the Rend-Boar",
        cost = "{3}{R}{R}",
        type = "Legendary Creature — Boar God",
        pt = "6/6",
        text = """
            Trample
            Whenever Ulgrath attacks, you may put a creature card from your hand onto the battlefield tapped and attacking. Return that creature to your hand at the beginning of the next end step.
            When Ulgrath dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), yours), n(0), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, tapped = true, attacking = arcanum.api.AttackTarget.Chosen),
                postBind = "put")),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Where(Objects.Bound("put"), ObjectFilter.InZone(Zone.Battlefield)), Zone.Hand) /* CR 603.7c: the permanent, there */))))),
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
            Step.May(listOf(move(Objects.EventObject(EventRole.After), Zone.Library, position = 2)), player = Players.You)),
    )

    // CR 115.1d: up to two targets, each to its owner's hand; CR 701.23a, 701.20a: a search of the library and/or graveyard,
    // shuffled only when the library was searched
    @Test
    fun mirageRuse() = card(
        name = "Mirage Ruse",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Return up to two target creatures to their owner's hand. You may search your library and/or graveyard for a card named Varro, Arcane Strategist, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Hand),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Varro, Arcane Strategist"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 105.2b: multicolored permanents, any controller; CR 406.1
    @Test
    fun guildlandsAtWar() = card(
        name = "Guildlands at War",
        cost = "{3}{W}",
        type = "Sorcery",
        text = "Exile all multicolored permanents.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(ObjectFilter.Multicolored, permanentFilter)), Zone.Exile)),
    )

    // CR 602.2: the sacrifice is part of the cost; CR 115.1: an instant or sorcery card in your graveyard
    @Test
    fun spellhoardWeird() = card(
        name = "Spellhoard Weird",
        cost = "{2}{U}",
        type = "Creature — Weird",
        pt = "1/4",
        text = "{2}, {T}, Sacrifice this creature: Return target instant or sorcery card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap, sacrificeSelf), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 608.2d: the creature is chosen as it resolves (no target); CR 608.2c: returned first, then every creature is destroyed
    @Test
    fun hourWipe() = card(
        name = "Hour Wipe",
        cost = "{2}{W}{W}{U}",
        type = "Sorcery",
        text = "Return a creature you control to its owner's hand, then destroy all creatures.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            destroy(Objects.Each(creature))),
    )

    // ---- Replacement

    // CR 614.1c: a Wolf or a Werewolf you control enters with an additional +1/+1 counter (its own Wolf token too); CR 606.4
    @Test
    fun arvenaVoiceOfTheHowl() = card(
        name = "Arvena, Voice of the Howl",
        cost = "{4}{G}{G}",
        type = "Legendary Planeswalker — Arlinn",
        loyalty = "7",
        text = """
            Each creature you control that's a Wolf or a Werewolf enters with an additional +1/+1 counter on it.
            [−2]: Create a 2/2 green Wolf creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(creature, you, or(sub("Wolf"), sub("Werewolf"))), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
        loyalty(-2, create(creatureToken("Wolf", listOf(arcanum.api.Color.Green), 2, 2))),
    )

    // CR 614.1c, 122.1: it enters with a charge counter; CR 107.3a; CR 608.2h: the counters of the sacrificed land, last known
    @Test
    fun chargeCrater() = card(
        name = "Charge Crater",
        cost = null,
        type = "Land",
        text = """
            This land enters with a charge counter on it.
            {T}: Add {C}.
            {X}{X}, {T}: Put X charge counters on this land.
            {3}, {T}, Sacrifice this land: Destroy each nonland permanent with mana value equal to the number of charge counters on this land.
        """,
    ) parsesTo abilities(
        entersWith(charge, n(1)),
        tapForColorless,
        Ability.Activated(cost(mana("{X}{X}"), tap), Instructions(steps = listOf(counters(Objects.Self, Value.Announced("X"), charge)),
            announced = listOf("X")), anyTime),
        activated(cost(mana("{3}"), tap, sacrificeSelf), destroy(Objects.Each(and(nonland, permanentFilter,
            ObjectFilter.ManaValue(Comparison.Equal, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single)))))),
    )

    // CR 614.1c: enters tapped; CR 118.12: "you may pay {2}{B}. If you do" is an optional payment (Step.Pay is optional unless
    // marked mandatory; the audit's doubt is a false alarm, the scenarios decline it), CR 508.1m
    @Test
    fun endlessTaskmaster() = card(
        name = "Endless Taskmaster",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = """
            This creature enters tapped.
            Whenever this creature attacks, you may pay {2}{B}. If you do, return target creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(attacksSelf,
            Step.Pay(cost(mana("{2}{B}")), payer = Players.You, bind = "paid", mandatory = false),
            ifThen(Condition.Did("paid"), move(target("card"), Zone.Hand)),
            targets = listOf(slot("card", creatureCardInYourGraveyard))),
    )

    // CR 614.1c; CR 118.12: sacrificed unless {1} is paid as the trigger resolves; CR 106.1
    @Test
    fun gatewayConcourse() = card(
        name = "Gateway Concourse",
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            When this land enters, sacrifice it unless you pay {1}.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf,
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Sacrifice(Objects.Self, by = Players.You)))),
        add(ManaKind.Choose(n(1))).let { activated(cost(tap), it) },
    )

    // CR 614.1c; CR 106.1: one of two colors
    @Test
    fun cathedralGuildgate() = card(
        name = "Cathedral Guildgate",
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            {T}: Add {W} or {B}.
        """,
    ) parsesTo abilities(entersTapped, addEither("W", "B"))

    // CR 614.1c; CR 106.1: one of two colors
    @Test
    fun biolabGuildgate() = card(
        name = "Biolab Guildgate",
        cost = null,
        type = "Land — Gate",
        text = """
            This land enters tapped.
            {T}: Add {G} or {U}.
        """,
    ) parsesTo abilities(entersTapped, addEither("G", "U"))

    // CR 707.9b, 614.1c: the counter by what it enters as; CR 707.9b, 205.4: "it isn't legendary" removes the legendary supertype from the
    // copy (audit: a false alarm, the exception is removeSupertypes, nothing set or kept; RvrChunk04EffectsScenariosTest plays both kinds)
    @Test
    fun sparkMimic() = card(
        name = "Spark Mimic",
        cost = "{3}{U}",
        type = "Creature — Illusion",
        pt = "0/0",
        text = "You may have this creature enter as a copy of a creature or planeswalker you control, except it enters with an additional +1/+1 counter on it if it's a creature, it enters with an additional loyalty counter on it if it's a planeswalker, and it isn't legendary.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.EntersAsCopy(and(or(creature, planeswalker), you), listOf(CopyException.Types(removeSupertypes = listOf(Supertype.Legendary))),
                optional = true,
                withCounters = listOf(
                    Modification.EntersWithCounters(p1p1, n(1), ifEntersAs = creature),
                    Modification.EntersWithCounters(CounterKind.Loyalty, n(1), ifEntersAs = planeswalker),
                ))))),
    )

    private val charge = CounterKind.Named("charge")
}
