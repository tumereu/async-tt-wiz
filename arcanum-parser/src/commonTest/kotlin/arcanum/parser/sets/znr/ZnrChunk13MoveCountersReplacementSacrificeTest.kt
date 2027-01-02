package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.paidInto
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 13: test-only cards (moving, counters, reflexive triggers, replacements, reveal, sacrifice, set power/toughness, tap). Invented names, the real cards' oracle text. */
class ZnrChunk13MoveCountersReplacementSacrificeTest {
    private val yourHand = ObjectFilter.And(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val cardsInYourHand = ObjectFilter.And(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))))
    private val entering = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)
    private val withCounter = ObjectFilter.HasCounter(p1p1, atLeast = 1)

    private fun landFace(name: String, color: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(entersTapped, activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))))

    private fun returnALand(): Step = Step.Choose(Choice.Objects(and(land, you), n(1), n(1)), bind = "chosen", chooser = Players.You)

    // CR 712.1 modal double-faced card, 305.7 (land face enters tapped), 404.1 (graveyard to hand)
    @Test
    fun rootwakeRecovery() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Rootwake Recovery", cost = "{2}{G}", type = "Sorcery", text = "Return target card from your graveyard to your hand.") to
            abilities(spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(cardFilter))))),
        landFace("Rootwake Sanctuary", "G"),
    )

    // CR 608.2c (exile, then "that card" may be played), 601.2 (play from exile), 510.2 (combat damage)
    @Test
    fun gritlockNightRunner() = card(name = "Gritlock Night-Runner", cost = "{2}{R}", type = "Creature — Goblin Rogue", pt = "2/3", text = """
        Whenever this creature deals combat damage to a player, exile the top card of your library. You may play that card this turn.
    """) parsesTo abilities(
        triggered(combatDamageToAPlayer,
            doing(Effect.Move(Objects.LibraryCards(of = Players.You, count = n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 305.1 (putting a land onto the battlefield is not playing it), 400.3
    @Test
    fun murkwoodRootgrazer() = card(name = "Murkwood Rootgrazer", cost = "{G}{W}", type = "Creature — Beast", pt = "2/3", text = """
        Vigilance
        {T}: You may put a basic land card from your hand onto the battlefield.
        {T}: Return target basic land you control to its owner's hand.
    """) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(tap), Step.Choose(Choice.Objects(and(basicLand(), yourHand), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
        activated(cost(tap), move(target("land"), Zone.Hand), targets = listOf(slot("land", and(basicLand(), you)))),
    )

    // CR 603.10a (leaves-the-battlefield look back): lesser mana value than the Cleric that died
    @Test
    fun orvahSkyfoldHierophant() = card(name = "Orvah, Skyfold Hierophant", cost = "{2}{W}{B}", type = "Legendary Creature — Kor Cleric", pt = "3/3", text = """
        Lifelink
        Whenever Orvah or another Cleric you control dies, return target Cleric card with lesser mana value from your graveyard to the battlefield.
    """) parsesTo abilities(
        Keyword.Lifelink,
        Ability.Triggered(
            Trigger.On(EventPattern.ZoneChange(
                ObjectFilter.Or(listOf(ObjectFilter.Is(Objects.Self), and(another, sub("Cleric"), you))),
                from = Zone.Battlefield, to = Zone.Graveyard)),
            Instructions(
                targets = listOf(slot("card", ObjectFilter.And(listOf(sub("Cleric"),
                    ObjectFilter.ManaValue(Comparison.Less, Value.Of(NumericProperty.ManaValue, Objects.EventObject(EventRole.Before), Combine.Single))) + yourGraveyard))),
                steps = listOf(move(target("card"), Zone.Battlefield)))),
    )

    // CR 610.3 (exile until), 603.6c, 111.1 (the owner of the exiled card makes the token), 202.3
    @Test
    fun skyfoldApparition() = card(name = "Skyfold Apparition", cost = "{1}{W}{W}", type = "Creature — Kor Spirit", pt = "2/2", text = """
        When this creature enters, exile up to one target nonland, nontoken permanent you don't control with mana value 4 or less.
        When this creature leaves the battlefield, the exiled card's owner creates an X/X blue Illusion creature token, where X is the mana value of the exiled card.
    """) parsesTo abilities(
        triggered(entersSelf,
            move(target("permanent"), Zone.Exile, postBind = "exiled"), doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", and(nonland, not(token), permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)),
                manaValue(Comparison.AtMost, 4)), min = 0))),
        triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            Step.Do(Effect.CreateToken(
                TokenSpec.Defined(FaceDefinition("Illusion Token", colorIndicator = listOf(Color.Blue), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Illusion")), power = PrintedNumber.X, toughness = PrintedNumber.X),
                    power = Value.Of(NumericProperty.ManaValue, Objects.Remembered("exiled"), Combine.Total),
                    toughness = Value.Of(NumericProperty.ManaValue, Objects.Remembered("exiled"), Combine.Total)),
                controller = Players.OwnerOf(Objects.Remembered("exiled")), count = n(1)))),
    )

    // CR 603.1, 400.3 (the owner's hand): a choice on resolution, not a target
    @Test
    fun tarsinRaptor() = card(name = "Tarsin Raptor", cost = "{2}{W}", type = "Creature — Bird", pt = "2/2", text = """
        Flying
        When this creature enters, you may return a land you control to its owner's hand.
    """) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.Choose(Choice.Objects(and(land, you), n(0), n(1)), bind = "chosen", chooser = Players.You), move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 712.1, 401.4 (cards put on the bottom of the library), 121.1 (draw)
    @Test
    fun vorlakAwakening() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Vorlak Awakening", cost = "{2}{R}", type = "Instant",
            text = "Put any number of cards from your hand on the bottom of your library, then draw that many cards plus one.") to
            abilities(spell(
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(0), null, from = Objects.Each(cardsInYourHand)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Library, position = -1, postBind = "put"),
                doing(Effect.Draw(Players.You, Value.Sum(listOf(Value.Count(Objects.Bound("put")), n(1))))))),
        landFace("Vorlak Stoneforge", "R"),
    )

    // CR 510.2, 603.2
    @Test
    fun wayfarerGuideBeast() = card(name = "Wayfarer Guide-Beast", cost = "{R}", type = "Creature — Beast", pt = "2/2", text = """
        Trample, haste
        Whenever this creature deals combat damage to a player, return a land you control to its owner's hand.
    """) parsesTo abilities(
        Keyword.Trample, Keyword.Haste,
        triggered(combatDamageToAPlayer, returnALand(), move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 122.1, 603.10a
    @Test
    fun gulletDrazMucklord() = card(name = "Gullet Draz Mucklord", cost = "{2}{B}", type = "Creature — Crocodile", pt = "2/3", text = """
        When this creature dies, put a +1/+1 counter on target creature you control.
    """) parsesTo abilities(
        triggered(diesSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 122.1, 508.1 (attack trigger), 608.2c (each attacking creature with a counter, as it resolves)
    @Test
    fun orinReefOoze() = card(name = "Orin-Reef Ooze", cost = "{2}{G}", type = "Creature — Ooze", pt = "2/2", text = """
        When this creature enters, put a +1/+1 counter on target creature you control.
        Whenever this creature attacks, put a +1/+1 counter on each attacking creature with a +1/+1 counter on it.
    """) parsesTo abilities(
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        triggered(attacksSelf, counters(Objects.Each(and(attacking, creature, withCounter)))),
    )

    // CR 122.1, 305.2 (additional land play), 119.1
    @Test
    fun scaleTheSpires() = card(name = "Scale the Spires", cost = "{2}{G}", type = "Sorcery", text = """
        Put a +1/+1 counter on up to one target creature. You gain 2 life. You may play an additional land this turn.
        Draw a card.
    """) parsesTo abilities(
        spell(counters(target("creature")), gainLife(2), doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(1)), Affected.Players(Players.You), Duration.EndOfTurn)), draw(1),
            targets = listOf(slot("creature", creature, min = 0))),
    )

    // CR 602.2 (sacrifice as a cost), 603.10a (dies with a counter: as it last existed)
    @Test
    fun skyfoldShadowcat() = card(name = "Skyfold Shadowcat", cost = "{3}{B}", type = "Creature — Cat Horror", pt = "3/3", text = """
        {1}{B}, Sacrifice another creature: Put a +1/+1 counter on this creature.
        Whenever a creature you control with a +1/+1 counter on it dies, draw a card.
    """) parsesTo abilities(
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, creature))), counters(Objects.Self)),
        triggered(on(EventPattern.ZoneChange(and(creature, you, withCounter), from = Zone.Battlefield, to = Zone.Graveyard)), draw(1)),
    )

    // CR 712.1, 122.1
    @Test
    fun vastmoorFortification() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Vastmoor Fortification", cost = "{G}", type = "Instant", text = "Put a +1/+1 counter on target creature.") to
            abilities(spell(counters(target("creature")), targets = listOf(slot("creature", creature)))),
        landFace("Vastmoor Thicket", "G"),
    )

    // CR 603.12 (reflexive trigger: "When you do")
    @Test
    fun pyrolasticHellion() = card(name = "Pyrolastic Hellion", cost = "{4}{R}", type = "Creature — Hellion", pt = "4/5", text = """
        When this creature enters, you may return a land you control to its owner's hand. When you do, this creature deals 2 damage to each opponent.
    """) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(Cost(listOf(CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(1)), postBind = "moved this way"))), steps = emptyList(), payer = Players.You,
                mandatory = false, bind = "paid"),
            ifThen(paidInto(Zone.Hand), reflexive(damage(2, eachOpponent)))),
    )

    // CR 712.1, 702.19 (trample)
    @Test
    fun akrumWarrior() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Akrum Warrior", cost = "{5}{R}", type = "Creature — Minotaur Warrior", pt = "4/5", text = "Trample") to abilities(Keyword.Trample),
        landFace("Akrum Teeth", "R"),
    )

    // CR 707.9 (copy exception: types added in addition to the copied ones), 712.1
    @Test
    fun glasswellMimic() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Glasswell Mimic", cost = "{2}{U}", type = "Creature — Shapeshifter Rogue", pt = "0/0",
            text = "You may have this creature enter as a copy of a creature you control, except it's a Shapeshifter Rogue in addition to its other types.") to
            abilities(Ability.Static(listOf(Mechanic.Replacement(entering,
                modify = listOf(Modification.EntersAsCopy(of = creatureYouControl, except = listOf(CopyException.Types(addSubtypes = listOf(
                    SubtypeRef.Literal(Subtype("Shapeshifter")), SubtypeRef.Literal(Subtype("Rogue"))))), optional = true)))),
                affects = Affected.Objects(Objects.Self))),
        landFace("Glasswell Shore", "U"),
    )

    // CR 614.1c (enters with counters), 603.10a, 122.1 (it had a counter as it last existed), 603.4
    @Test
    fun grakmoorSkyfoldRavager() = card(name = "Grakmoor, Skyfold Ravager", cost = "{1}{B}{G}", type = "Legendary Creature — Hydra Horror", pt = "0/0", text = """
        Grakmoor enters with three +1/+1 counters on it.
        Whenever another creature you control dies, if it had a +1/+1 counter on it, put a +1/+1 counter on Grakmoor.
        When Grakmoor dies, create an X/X black and green Hydra creature token, where X is the number of +1/+1 counters on Grakmoor.
    """) parsesTo abilities(
        entersWith(p1p1, n(3)),
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)), counters(Objects.Self),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), withCounter)),
        triggered(diesSelf, Step.Do(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Hydra Token", colorIndicator = listOf(Color.Black, Color.Green),
            types = listOf(CardType.Creature), subtypes = listOf(Subtype("Hydra")), power = PrintedNumber.X, toughness = PrintedNumber.X),
            power = Value.Of(NumericProperty.Counters(p1p1), Objects.EventObject(EventRole.Before), Combine.Single), toughness = Value.Of(NumericProperty.Counters(p1p1), Objects.EventObject(EventRole.Before), Combine.Single)),
            controller = Players.You, count = n(1)))),
    )

    // CR 614.1c, 702.110 (menace), 613.1f
    @Test
    fun hagriConstrictor() = card(name = "Hagri Constrictor", cost = "{2}{B}", type = "Creature — Snake", pt = "0/0", text = """
        This creature enters with two +1/+1 counters on it.
        Each creature you control with a +1/+1 counter on it has menace. (A creature with menace can't be blocked except by two or more creatures.)
    """) parsesTo abilities(
        entersWith(p1p1, n(2)),
        static(has(Keyword.Menace), affects = Objects.Each(and(creature, you, withCounter))),
    )

    // CR 614.1d / 305.7 style: an artifact that enters tapped, 603.1, 602.2
    @Test
    fun spareProvisions() = card(name = "Spare Provisions", cost = "{2}", type = "Artifact", text = """
        This artifact enters tapped.
        When this artifact enters, draw a card.
        {2}, {T}, Sacrifice this artifact: Draw a card.
    """) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, draw(1)),
        activated(cost(mana("{2}"), tap, sacrificeSelf), draw(1)),
    )

    // CR 614.1c, 601.2h (colors of mana spent)
    @Test
    fun springmoorCleric() = card(name = "Springmoor Cleric", cost = "{4}{G}", type = "Creature — Elf Cleric", pt = "2/3", text = """
        This creature enters with a +1/+1 counter on it for each color of mana spent to cast it.
    """) parsesTo abilities(
        entersWith(p1p1, Value.ManaSpent(distinctColors = true, of = Objects.Self)),
    )

    // CR 614.1c, 115.1 (becomes the target of a spell), 111.1
    @Test
    fun swarmStumbler() = card(name = "Swarm Stumbler", cost = "{G}", type = "Creature — Fungus Beast", pt = "0/0", text = """
        This creature enters with a +1/+1 counter on it.
        Whenever a creature you control with a +1/+1 counter on it becomes the target of a spell an opponent controls, create a 1/1 green Insect creature token.
        {1}, {T}: Put a +1/+1 counter on this creature.
    """) parsesTo abilities(
        entersWith(p1p1, n(1)),
        triggered(on(EventPattern.BecomesTarget(and(creature, you, withCounter), by = and(spellFilter, opponents))),
            create(creatureToken("Insect", listOf(Color.Green), 1, 1))),
        activated(cost(mana("{1}"), tap), counters(Objects.Self)),
    )

    // CR 712.1, 701.20 (reveal), 701.8 (discard)
    @Test
    fun pelekkaPredation() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Pelekka Predation", cost = "{2}{B}", type = "Sorcery",
            text = "Target opponent reveals their hand. You choose a card from it with mana value 3 or greater. That player discards that card.") to
            abilities(spell(Step.Do(Effect.Reveal(Objects.Each(ObjectFilter.And(listOf(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))))), bind = "revealed")),
                Step.Choose(Choice.Objects(and(cardFilter, manaValue(Comparison.AtLeast, 3)), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
                doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))), targets = listOf(targetOpponent))),
        landFace("Pelekka Caverns", "B"),
    )

    // CR 701.17 (sacrifice), 101.4 (each player in APNAP order chooses)
    @Test
    fun fiendsDisciple() = card(name = "Fiend's Disciple", cost = "{2}{B}", type = "Creature — Human Cleric", pt = "3/1", text = """
        When this creature enters, each player sacrifices a creature or planeswalker of their choice.
    """) parsesTo abilities(
        triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), bind = "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Bound("player")),
            Step.Do(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
    )

    // CR 604.3 (characteristic-defining), 305.6 / 205.3i (land types), 613.1d
    @Test
    fun ashoyaSoulOfTheGlade() = card(name = "Ashoya, Soul of the Glade", cost = "{3}{G}{G}", type = "Legendary Creature — Elemental", pt = "*/*", text = """
        Ashoya's power and toughness are each equal to the number of lands you control.
        Nontoken creatures you control are Forest lands in addition to their other types. (They're still affected by summoning sickness.)
    """) parsesTo abilities(
        static(Mechanic.SetPowerToughness(count(and(land, you)), count(and(land, you))), characteristicDefining = true),
        static(Mechanic.SetTypes(add = listOf(CardType.Land), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Forest")))), affects = Objects.Each(and(not(token), creature, you))),
    )

    // CR 701.26 (tap)
    @Test
    fun pressureSpike() = card(name = "Pressure Spike", cost = "{1}{W}", type = "Instant", text = """
        Tap target creature.
        Draw a card.
    """) parsesTo abilities(
        spell(tapIt(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
    )
}
