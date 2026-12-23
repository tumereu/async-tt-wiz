package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class ZnrChunk03PartyAndCastTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val fullParty: Condition = Condition.Compare(party, Comparison.AtLeast, n(4))
    private val partyTypes: ObjectFilter = or(sub("Cleric"), sub("Rogue"), sub("Warrior"), sub("Wizard"))
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val kickedSpell: ObjectFilter = ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)

    // CR 601.2f, 700.8a: {1} less for each creature in your party
    private val lessForParty: Ability = static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, party)))

    // CR 106.6, 602.1: the mana only for spells or activated abilities (mana abilities too) of those creature types
    @Test
    fun outfittersCamp() = card(
        name = "Outfitters' Camp",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {C}.
            {T}: Add one mana of any color. Spend this mana only to cast a Cleric, Rogue, Warrior, or Wizard spell or to activate an ability of a Cleric, Rogue, Warrior, or Wizard.
        """,
    ) parsesTo abilities(
        entersTapped,
        tapForColorless,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1)),
            restriction = or(and(spellFilter, partyTypes), ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(partyTypes, permanentFilter)))), Players.You))),
    )

    // CR 601.2f, 700.8a; 700.8c (a full party), 608.2g (cast while resolving, without paying its mana cost, CR 118.9)
    @Test
    fun hoardOfTheDepths() = card(
        name = "Hoard of the Depths",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            Search your library for a card, put it into your hand, then shuffle. If you have a full party, you may cast a spell with mana value 4 or less from your hand without paying its mana cost.
        """,
    ) parsesTo abilities(
        lessForParty,
        spell(
            search(cardFilter),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
            ifThen(fullParty,
                // reaudit fixes 12: the spell's mana value, judged on the face it is cast as (CR 601.3e)
                doing(Effect.Cast(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))), PlayKind.Cast,
                    withoutPaying = true, caster = Players.You, upTo = 1, resultingSpell = and(nonland, manaValue(Comparison.AtMost, 4))))),
        ),
    )

    // CR 601.2f, 700.8a; 701.8a (destroy)
    @Test
    fun companionsVengeance() = card(
        name = "Companions' Vengeance",
        cost = "{4}{B}",
        type = "Instant",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            Destroy target creature or planeswalker.
        """,
    ) parsesTo abilities(
        lessForParty,
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 601.2f, 700.8a; 610.3 (exiled until this leaves the battlefield)
    @Test
    fun banishmentSigil() = card(
        name = "Banishment Sigil",
        cost = "{4}{W}",
        type = "Enchantment",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            When this enchantment enters, exile target nonland permanent an opponent controls until this enchantment leaves the battlefield.
        """,
    ) parsesTo abilities(
        lessForParty,
        triggered(entersSelf, doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("permanent", and(not(land), permanentFilter, opponents)))),
    )

    // CR 603.4 (intervening if: no mana spent to cast that spell, CR 601.2h), 119.7 (can't gain life), 503.1 (each player's upkeep)
    @Test
    fun churningCyclone() = card(
        name = "Churning Cyclone",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            At the beginning of each player's upkeep, this enchantment deals 1 damage to them.
            Whenever a player casts a spell, if no mana was spent to cast that spell, this enchantment deals 5 damage to that player.
            {R}: Your opponents can't gain life this turn.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), damage(1, Recipients(players = Players.EventPlayer))),
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Any)), damage(5, Recipients(players = Players.EventPlayer)),
            interveningIf = Condition.Compare(Value.ManaSpent(of = Objects.EventObject(EventRole.Object)), Comparison.Equal, n(0))),
        activated(cost(mana("{R}")), doing(Effect.ApplyMechanics(listOf(Mechanic.CantGainLife), Affected.Players(Players.Each(PlayerFilter.Opponent)),
            Duration.EndOfTurn))),
    )

    // CR 601.2f, 700.8a, 118.7 (a generic cost reduced)
    @Test
    fun harborGolem() = card(
        name = "Harbor Golem",
        cost = "{7}",
        type = "Artifact Creature — Golem Warrior",
        pt = "7/5",
        text = "This spell costs {1} less to cast for each creature in your party. $partyReminder",
    ) parsesTo abilities(lessForParty)

    // CR 601.2f, 700.8a; 702.10a (haste)
    @Test
    fun cragHornBrute() = card(
        name = "Craghorn Brute",
        cost = "{4}{R}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "5/4",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            Haste
        """,
    ) parsesTo abilities(lessForParty, Keyword.Haste)

    // CR 601.2f, 700.8a
    @Test
    fun rewardsOfTheRoad() = card(
        name = "Rewards of the Road",
        cost = "{4}{W}{U}",
        type = "Instant",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            You gain 3 life and draw three cards.
        """,
    ) parsesTo abilities(lessForParty, spell(gainLife(3), draw(3)))

    // CR 601.2f, 700.8a; 107.4f (hybrid {2/U}), 701.20a (reveal)
    @Test
    fun ilsaRallyingBanner() = card(
        name = "Ilsa, Rallying Banner",
        cost = "{4}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "4/6",
        text = """
            This spell costs {1} less to cast for each creature in your party.
            {2/U}{2/B}{2/R}{2/G}: Look at the top six cards of your library. You may reveal up to two Cleric, Rogue, Warrior, Wizard, and/or Ally cards from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        lessForParty,
        activated(manaCost("{2/U}{2/B}{2/R}{2/G}"),
            doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = n(6), fromTop = true), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(sub("Cleric"), sub("Rogue"), sub("Warrior"), sub("Wizard"), sub("Ally")), min = n(0), max = n(2),
                from = Objects.Bound("seen")), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            doing(Effect.Move(Objects.Bound("revealed"), to = Destination(Zone.Hand))),
            doing(Effect.Move(Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("revealed")),
                to = Destination(zone = Zone.Library, libraryPosition = -1, randomOrder = true))),
        ),
    )

    // CR 122.1 (charge counters), 106.6 (mana only for kicked spells, CR 702.33d), 106.1a (two mana of one color)
    @Test
    fun seatOfTheKickers() = card(
        name = "Seat of Embellishment",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Put a charge counter on this land.
            {T}, Remove a charge counter from this land: Add two mana of any one color. Spend this mana only to cast kicked spells.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap), counters(Objects.Self, 1, CounterKind.Named("charge"))),
        activated(cost(tap, CostPart.RemoveCounters(kind = CounterKind.Named("charge"), amount = n(1), from = CostObjects.Self)),
            doing(Effect.AddMana(ManaProduction(anyOneColor(2), restriction = and(spellFilter, kickedSpell)), Players.You))),
    )

    // CR 115.3 (two instances of "target": the same card may be chosen for both), 115.1 (the second optional), 400.7
    @Test
    fun reclaimTheFallen() = card(
        name = "Reclaim the Fallen",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = """
            This spell costs {1} less to cast for each creature in your party. $partyReminder
            Return target creature card and up to one target Cleric, Rogue, Warrior, or Wizard creature card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        lessForParty,
        spell(
            doing(Effect.Move(Objects.Union(listOf(target("creature card"), target("Cleric, Rogue, Warrior, or Wizard creature card"))),
                Destination(Zone.Battlefield))),
            targets = listOf(
                slot("creature card", inYourGraveyard(creature)),
                slot("Cleric, Rogue, Warrior, or Wizard creature card", inYourGraveyard(partyTypes, creature), min = 0),
            ),
        ),
    )

    // CR 601.2f: the first kicked spell each turn (none cast before this turn, CR 702.33d); 603.2 (cast trigger)
    @Test
    fun trellisGecko() = card(
        name = "Trellis Gecko",
        cost = "{1}{G}",
        type = "Creature — Elemental Lizard",
        pt = "2/2",
        text = """
            The first kicked spell you cast each turn costs {1} less to cast.
            Whenever you cast a kicked spell, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(kickedSpell, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1))),
            condition = Condition.Not(Condition.HappenedThisTurn(EventPattern.Cast(kickedSpell, by = PlayerFilter.You), atLeast = 1,
                measure = Measure.Events))),
        triggered(youCast(kickedSpell), counters(Objects.Self)),
    )

    // CR 601.2f, 700.8a; 702.2b (deathtouch), 120.3 (combat damage to a planeswalker), 701.8a (that planeswalker destroyed)
    @Test
    fun vossaHeartThief() = card(
        name = "Vossa, Heart Thief",
        cost = "{4}{B}{R}",
        type = "Legendary Creature — Vampire Rogue",
        pt = "4/4",
        text = """
            This spell costs {1} less to cast for each creature in your party.
            Flying, deathtouch, haste
            Other creatures you control have deathtouch.
            Whenever a creature you control deals combat damage to a planeswalker, destroy that planeswalker.
        """,
    ) parsesTo abilities(
        lessForParty,
        Keyword.Flying,
        Keyword.Deathtouch,
        Keyword.Haste,
        static(has(Keyword.Deathtouch), affects = Objects.Each(and(another, creature, you))),
        triggered(on(EventPattern.Damage(creatureYouControl, RecipientFilter(objects = planeswalker), combat = true)),
            destroy(Objects.EventObject(EventRole.Object))),
    )
}
