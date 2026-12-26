package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards with move, reflexive triggers, reveal, search, set power/toughness and tap (chunk 14). The invented names carry the oracle text of the real cards. */
class M21Chunk14MoveReflexiveRevealSearchSetPtTapTest {
    // CR 701.13a (exile), 111.2 and 608.2h: the token goes to the exiled permanent's controller as it last existed
    @Test fun angelicAscension() = card(name = "Gilded Ascension", cost = "{1}{W}", type = "Instant",
        text = "Exile target creature or planeswalker. Its controller creates a 4/4 white Angel creature token with flying.") parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying)), n(1),
                Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 603.4 (intervening if), 603.12 ("if you do" after an exile), 702.15
    @Test fun archfiendsVessel() = card(name = "Hollow Vessel", cost = "{B}", type = "Creature — Human Cleric", pt = "1/1", text = """
        Lifelink (Damage dealt by this creature also causes you to gain that much life.)
        When this creature enters, if it entered from your graveyard or you cast it from your graveyard, exile it. If you do, create a 5/5 black Demon creature token with flying.
    """) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf,
            move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.Compare(Value.Count(Objects.Bound("exiled")), Comparison.AtLeast, n(1)),
                create(creatureToken("Demon", listOf(Color.Black), 5, 5, abilities = listOf(Keyword.Flying)))),
            interveningIf = Condition.Or(listOf(
                Condition.ObjectMatches(Objects.Self, and(ObjectFilter.OwnedBy(PlayerFilter.You),
                    ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Graveyard, to = Zone.Battlefield), EventRole.After))),
                Condition.CastFrom(Zone.Graveyard, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You)))),
    )

    // CR 603.4, 607.2a (cards exiled with this), 611.2b (the permission lasts until another card is exiled)
    @Test fun furiousRise() = card(name = "Blazing Rise", cost = "{2}{R}", type = "Enchantment",
        text = "At the beginning of your end step, if you control a creature with power 4 or greater, exile the top card of your library. You may play that card until you exile another card with this enchantment.") parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            ifThen(Condition.NonEmpty("exiled"),
                doing(Effect.Remember("exiled", Objects.Bound("exiled"), replace = true)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                    Duration.AsLongAs(Condition.ObjectMatches(Objects.Bound("exiled"), ObjectFilter.Is(Objects.Remembered("exiled"))))))),
            interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1)),
    )

    // CR 608.2h (the returned creature's mana value as it last existed), 119.1, 400.3; 602.1 (discard cost)
    @Test fun niambi() = card(name = "Niamba the Speaker", cost = "{W}{U}", type = "Legendary Creature — Human Cleric", pt = "2/1", text = """
        Flash
        When this creature enters, you may return another target creature you control to its owner's hand. If you do, you gain life equal to that creature's mana value.
        {1}{W}{U}, {T}, Discard a legendary card: Draw two cards.
    """) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.Pay(null, listOf(move(target("creature"), Zone.Hand)), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, target("creature"), Combine.Single)))),
            targets = listOf(slot("creature", and(another, creature, you)))),
        activated(cost(mana("{1}{W}{U}"), tap, CostPart.Discard(CostObjects.Choose(legendary, count = n(1)))), draw(2)),
    )

    // CR 115.1 (up to one target), 400.3 (its owner's hand)
    @Test fun roamingGhostlight() = card(name = "Drifting Ghostlight", cost = "{3}{U}{U}", type = "Creature — Spirit", pt = "3/2", text = """
        Flying
        When this creature enters, return up to one target non-Spirit creature to its owner's hand.
    """) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("creature"), Zone.Hand),
            targets = listOf(slot("creature", and(not(sub("Spirit")), creature), min = 0))),
    )

    // CR 701.13a, 111.2, 608.2h: its controller as it last existed
    @Test fun secureTheScene() = card(name = "Secure the Hall", cost = "{4}{W}", type = "Sorcery",
        text = "Exile target nonland permanent. Its controller creates a 1/1 white Soldier creature token.") parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(soldier, n(1), Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 603.4, 603.6c and 113.6k (works from the graveyard), 119.1 (life gained this turn), 701.21a (sacrifice cost)
    @Test fun silversmoteGhoul() = card(name = "Silverlight Ghoul", cost = "{2}{B}", type = "Creature — Zombie Vampire", pt = "3/1", text = """
        At the beginning of your end step, if you gained 3 or more life this turn, return this card from your graveyard to the battlefield tapped.
        {1}{B}, Sacrifice this creature: Draw a card.
    """) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned"),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 3, measure = Measure.Amount),
            functionsIn = listOf(Zone.Graveyard)),
        activated(cost(mana("{1}{B}"), sacrificeSelf), draw(1)),
    )

    // CR 115.1, 400.3 (its owner's hand; a spell on the stack is returned too)
    @Test fun unsubstantiate() = card(name = "Unsubstantiate Twice", cost = "{1}{U}", type = "Instant",
        text = "Return target spell or creature to its owner's hand.") parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", or(spellFilter, creature)))),
    )

    // CR 603.12 (reflexive trigger "When you do"), 701.26a (tap and untap)
    @Test fun tolarianKraken() = card(name = "Tidal Warden Kraken", cost = "{4}{U}{U}", type = "Creature — Kraken", pt = "4/6",
        text = "Whenever you draw a card, you may pay {1}. When you do, you may tap or untap target creature.") parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)),
            Step.Pay(cost(mana("{1}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(
                Step.May(listOf(
                    Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                    ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("creature")), otherwise = listOf(untapIt(target("creature"))))), Players.You),
                targets = listOf(slot("creature", creature))))),
    )

    // CR 701.20a (reveal), 400.2 / 701.24 (bottom of the library), 120.3 (damage by power), 510.1c (assign as though unblocked), 606
    @Test fun garrukSavageHerald() = card(name = "Garruk the Herald", cost = "{4}{G}{G}", type = "Legendary Planeswalker — Garruk", loyalty = "5", text = """
        [+1]: Reveal the top card of your library. If it's a creature card, put it into your hand. Otherwise, put it on the bottom of your library.
        [−2]: Target creature you control deals damage equal to its power to another target creature.
        [−7]: Until end of turn, creatures you control gain "You may have this creature assign its combat damage as though it weren't blocked."
    """) parsesTo abilities(
        loyalty(1,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), creature),
                move(Objects.Bound("revealed"), Zone.Hand),
                otherwise = listOf(move(Objects.Bound("revealed"), Zone.Library, position = -1)))),
        loyalty(-2, damage(power(target("creature")), toObjects(target("second creature")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), TargetSlot("second creature", TargetKind.Objects(creature), min = n(1), max = n(1),
                distinctFrom = listOf("creature")))),
        loyalty(-7, untilEndOfTurn(Objects.Each(creatureYouControl), has(static(Mechanic.AssignsDamageAsThoughUnblocked)))),
    )

    // CR 701.23 (search), 701.20 (reveal), 701.24a (shuffle only if the library was searched)
    @Test fun chandrasFiremaw() = card(name = "Ember Maw", cost = "{3}{R}{R}", type = "Creature — Hellion", pt = "4/2", text = """
        Haste
        When this creature enters, you may search your library and/or graveyard for a card named Chandra, Flame's Catalyst, reveal it, and put it into your hand. If you search your library this way, shuffle.
    """) parsesTo abilities(
        Keyword.Haste,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Chandra, Flame's Catalyst"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23, 701.20 (reveal), 701.24a
    @Test fun cultivate() = card(name = "Sow Twice", cost = "{2}{G}", type = "Sorcery",
        text = "Search your library for up to two basic land cards, reveal those cards, put one onto the battlefield tapped and the other into your hand, then shuffle.") parsesTo abilities(
        spell(
            doing(Effect.Search(Players.You, basicLand(), max = n(2), reveal = true, zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("found")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true),
            move(Objects.Except(Objects.Bound("found"), Objects.Bound("chosen")), Zone.Hand),
            shuffle),
    )

    // CR 701.23, 701.20, 701.24a
    @Test fun garruksWarsteed() = card(name = "Wild Rhino", cost = "{3}{G}{G}", type = "Creature — Rhino", pt = "3/5", text = """
        Vigilance
        When this creature enters, you may search your library and/or graveyard for a card named Garruk, Savage Herald, reveal it, and put it into your hand. If you search your library this way, shuffle.
    """) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Garruk, Savage Herald"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 701.23, 701.24a, 119.3
    @Test fun grimTutor() = card(name = "Dire Tutorial", cost = "{1}{B}{B}", type = "Sorcery",
        text = "Search your library for a card, put that card into your hand, then shuffle. You lose 3 life.") parsesTo abilities(
        spell(search(cardFilter), move(Objects.Bound("found"), Zone.Hand), shuffle, loseLife(3)),
    )

    // CR 701.23, 603.6c (dies trigger leaves the battlefield), 701.24a
    @Test fun solemnSimulacrum() = card(name = "Grave Machine", cost = "{4}", type = "Artifact Creature — Golem", pt = "2/2", text = """
        When this creature enters, you may search your library for a basic land card, put that card onto the battlefield tapped, then shuffle.
        When this creature dies, you may draw a card.
    """) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), Players.You)),
        triggered(diesSelf, Step.May(listOf(draw(1)), Players.You)),
    )

    // CR 701.23, 701.20, 701.24a
    @Test fun teferisWavecaster() = card(name = "Tide Caster", cost = "{3}{U}{U}", type = "Creature — Merfolk Wizard", pt = "3/3", text = """
        Flash
        When this creature enters, you may search your library and/or graveyard for a card named Teferi, Timeless Voyager, reveal it, and put it into your hand. If you search your library this way, shuffle.
    """) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Teferi, Timeless Voyager"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
    )

    // CR 604.3 and 613.4a (a characteristic-defining power), 701.9 (discard), 121.1; the cards discarded set how many are drawn
    @Test fun kineticAugur() = card(name = "Kinetic Auger", cost = "{3}{R}", type = "Creature — Human Shaman", pt = "*/4", text = """
        Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
        Kinetic Auger's power is equal to the number of instant and sorcery cards in your graveyard.
        When this creature enters, discard up to two cards, then draw that many cards.
    """) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.SetPowerToughness(count(and(or(instant, sorcery), inYourGraveyard())), null), characteristicDefining = true),
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(2)), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any, Objects.Bound("chosen"))),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("chosen"))))),
    )

    // CR 602.5b (activate only if), 701.26
    @Test fun celestialEnforcer() = card(name = "Skyward Enforcer", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "2/3",
        text = "{1}{W}, {T}: Tap target creature. Activate only if you control a creature with flying.") parsesTo abilities(
        activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature)),
            rules = anyTime.copy(condition = Condition.Exists(and(creature, kw(Keyword.Flying.kind), you), atLeast = 1))),
    )

    // CR 601.2f (an ability's cost reduced), 701.26
    @Test fun sanctumOfTranquilLight() = card(name = "Shrine of Calm Light", cost = "{W}", type = "Legendary Enchantment — Shrine",
        text = "{5}{W}: Tap target creature. This ability costs {1} less to activate for each Shrine you control.") parsesTo abilities(
        activated(cost(mana("{5}{W}")), tapIt(target("creature")), targets = listOf(slot("creature", creature)),
            rules = anyTime.copy(costChange = CostChange.Less(ManaCost.parse("{1}")!!, count(and(sub("Shrine"), you))))),
    )

    // CR 602.1 (discard cost), 702.12 (indestructible), 701.26
    @Test fun seasonedHallowblade() = card(name = "Seasoned Warder", cost = "{1}{W}", type = "Creature — Human Warrior", pt = "3/1",
        text = "Discard a card: Tap this creature. It gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)") parsesTo abilities(
        activated(cost(discardACard), tapIt(Objects.Self), untilEndOfTurn(Objects.Self, has(Keyword.Indestructible))),
    )

    // CR 508.1, 702.4 (double strike), 701.26 (tap), 608.2c ("tapped this way")
    @Test fun siegeStriker() = card(name = "Siege Breaker", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "1/1", text = """
        Double strike (This creature deals both first-strike and regular combat damage.)
        Whenever this creature attacks, you may tap any number of untapped creatures you control. This creature gets +1/+1 until end of turn for each creature tapped this way.
    """) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(attacksSelf,
            Step.May(listOf(
                Step.Choose(Choice.Objects(and(not(tapped), creature, you), n(0), null), bind = "tapped", chooser = Players.You),
                tapIt(Objects.Bound("tapped"))), Players.You),
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(Value.Count(Objects.Bound("tapped")), Value.Count(Objects.Bound("tapped"))))),
    )
}
