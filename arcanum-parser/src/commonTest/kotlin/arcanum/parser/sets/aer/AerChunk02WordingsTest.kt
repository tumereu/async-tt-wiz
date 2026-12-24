package arcanum.parser.sets.aer

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 02: the cards whose wording the parser didn't read. The names are invented, the oracle text the real cards'. */
class AerChunk02WordingsTest {
    private val nonlandPermanentsSeen: Objects = Objects.Where(Objects.Bound("seen"), and(nonland, permanentCard))

    // CR 118.12a: "[do something] unless [a player does something else]" is that player's choice as the ability resolves, not a cost; CR 400.7: "that
    // card" is the card in the graveyard
    @Test
    fun sannasUprising() = card(
        name = "Sanna's Uprising",
        cost = "{2}{R}",
        type = "Enchantment",
        text = "Whenever a nontoken artifact is put into your graveyard from the battlefield, return that card to your hand unless target opponent has this enchantment deal 3 damage to them.",
    ) parsesTo abilities(
        triggered(
            on(EventPattern.ZoneChange(and(not(token), artifact, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Choose(Choice.Option(listOf("damage", "return")), bind = "choice", chooser = Players.Target("opponent")),
            ifThen(Condition.Chose("choice", "damage"), damage(3, Recipients(players = Players.Target("opponent"))),
                otherwise = listOf(move(Objects.EventObject(EventRole.After), Zone.Hand))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 614.1a, 122.1: counters on a permanent, and counters a player gets, of every kind
    @Test
    fun coilingMarshback() = card(
        name = "Coiling Marshback",
        cost = "{B}{G}",
        type = "Creature — Snake",
        pt = "2/3",
        text = """
            If one or more counters would be put on an artifact or creature you control, that many plus one of each of those kinds of counters are put on that permanent instead.
            If you would get one or more counters, you get that many plus one of each of those kinds of counters instead.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.CountersPut(and(or(artifact, creature), you)), modify = listOf(Modification.AddAmount(n(1))))),
        static(Mechanic.Replacement(EventPattern.PlayerCountersPut(PlayerFilter.You, null), modify = listOf(Modification.AddAmount(n(1))))),
    )

    // CR 614.1a, 704.7: losing the game replaced; CR 119.5, 103.4: the life total becomes the starting life total
    @Test
    fun radiantLifewarden() = card(
        name = "Radiant Lifewarden",
        cost = "{5}{W}{W}",
        type = "Creature — Angel",
        pt = "5/5",
        text = """
            Flying
            If you would lose the game, instead exile this creature and your life total becomes equal to your starting life total.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.LoseGame(PlayerFilter.You), instead = Instructions(steps = listOf(
            move(Objects.Self, Zone.Exile),
            doing(Effect.SetLife(Players.You, Value.StartingLife(Players.You))),
        )))),
    )

    // CR 601.2c: the second mode has exactly two targets
    @Test
    fun frenziedStampeding() = card(
        name = "Frenzied Stampeding",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Choose one —
            • Target creature gets +4/+0 and gains trample until end of turn.
            • Two target creatures each get +2/+0 and gain trample until end of turn.
        """,
    ) parsesTo abilities(
        modal(
            mode(pump(target("creature"), 4, 0, has(Keyword.Trample)), targets = listOf(slot("creature", creature))),
            mode(pump(target("creatures"), 2, 0, has(Keyword.Trample)), targets = listOf(slot("creatures", creature, min = 2, max = 2))),
        ),
    )

    // CR 113.6: the trigger works in the graveyard only; CR 614.1c: the spell's permanent enters with the counter
    @Test
    fun grimForetokens() = card(
        name = "Grim Foretokens",
        cost = "{2}{U}{B}{R}",
        type = "Sorcery",
        text = """
            Each opponent sacrifices a creature or planeswalker of their choice, then discards a card. You return a creature or planeswalker card from your graveyard to your hand, then draw a card.
            When you cast a Bolas planeswalker spell, exile this card from your graveyard. That planeswalker enters with an additional loyalty counter on it.
        """,
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
                Step.Choose(Choice.Objects(and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                    bind = "sacrificed", chooser = Players.Bound("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            ), together = true),
            discard(1, Players.Each(PlayerFilter.Opponent)),
            Step.Choose(Choice.Objects(inYourGraveyard(or(creature, planeswalker)), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            draw(1),
        ),
        triggered(
            youCast(and(sub("Bolas"), planeswalker)),
            move(Objects.Self, Zone.Exile),
            doing(Effect.SpellGets(Objects.EventObject(EventRole.Object), listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(CounterKind.Loyalty, n(1))))))),
            functionsIn = listOf(Zone.Graveyard),
        ),
    )

    // CR 122.5: moving counters; CR 107.1c: any number is 0 or more, so the number is the one question
    @Test
    fun rummagingCivet() = card(
        name = "Rummaging Civet",
        cost = "{1}{G}",
        type = "Creature — Cat Monkey",
        pt = "0/0",
        text = """
            This creature enters with two +1/+1 counters on it.
            At the beginning of your upkeep, you may move any number of +1/+1 counters from this creature onto another target creature.
        """,
    ) parsesTo abilities(
        entersWith(p1p1, n(2)),
        triggered(
            yourUpkeep,
            Step.Choose(Choice.Number(n(0), Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single)), bind = "moved", chooser = Players.You),
            doing(Effect.MoveCounters(Objects.Self, target("creature"), p1p1, Value.Bound("moved"))),
            targets = listOf(slot("creature", and(another, creature))),
        ),
    )

    // CR 608.2d, 609.7: the creature is chosen as the ability resolves, not targeted; CR 615.1a
    @Test
    fun leoninsSuccor() = card(
        name = "Leonin's Succor",
        cost = "{2}{G}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you may search your library and/or graveyard for a card named Orsan, Valiant Keeper, reveal it, and put it into your hand. If you search your library this way, shuffle.
            Sacrifice this enchantment: Prevent all combat damage a creature of your choice would deal this turn.
        """,
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Orsan, Valiant Keeper"), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
                    searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle),
            ), Players.You),
        ),
        activated(
            cost(sacrificeSelf),
            Step.Choose(Choice.Objects(creature, n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(Objects.Bound("chosen")), RecipientFilter(), combat = true))),
                null, Duration.EndOfTurn)),
        ),
    )

    // CR 601.2d: the damage is divided as the spell is cast, at least 1 to each of one to three targets
    @Test
    fun nimbleRebuke() = card(
        name = "Nimble Rebuke",
        cost = "{3}{W}",
        type = "Instant",
        text = "Nimble Rebuke deals 3 damage divided as you choose among one, two, or three target attacking or blocking creatures.",
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(and(or(attacking, ObjectFilter.HasStatus(arcanum.api.Status.Blocking)), creature)), min = n(1), max = n(3),
                divided = n(3))),
        ),
    )

    // CR 601.2d: X is the greatest power as the damage is divided, as the spell is cast; CR 115.6: any number of targets
    @Test
    fun titanicBarrage() = card(
        name = "Titanic Barrage",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = "Titanic Barrage deals X damage divided as you choose among any number of target creatures, where X is the greatest power among creatures you control as you cast this spell.",
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creature), min = n(0), max = null,
                divided = Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest))),
        ),
    )

    // CR 611.2b: for as long as you control the creature; CR 113.7a: the artifact is the source of the damage
    @Test
    fun quickforgeInsurgent() = card(
        name = "Quickforge Insurgent",
        cost = "{3}{R}",
        type = "Creature — Human Artificer",
        pt = "3/2",
        text = "When this creature enters, target artifact you control gains \"{T}: This artifact deals 2 damage to any target\" for as long as you control this creature.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.ApplyMechanics(listOf(has(activated(cost(tap), damage(2, toAny), targets = listOf(anyTarget)))), Affected.Objects(target("artifact")),
                Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, you)))),
            targets = listOf(slot("artifact", and(artifact, you))),
        ),
    )

    // CR 107.14, 122.1: energy counters, as many as the word says
    @Test
    fun skytideLeviathan() = card(
        name = "Skytide Leviathan",
        cost = "{4}{U}{U}",
        type = "Creature — Whale",
        pt = "6/4",
        text = """
            Flying
            When this creature enters, you get six {E} (energy counters).
            Pay {E}{E}{E}{E}: Return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        entersGetEnergy(6),
        activated(cost(payEnergy(4)), move(Objects.Self, Zone.Hand)),
    )

    // CR 608.2h: the creatures are counted as the ability resolves
    @Test
    fun galewindSunscale() = card(
        name = "Galewind Sunscale",
        cost = "{4}{G}{G}{G}",
        type = "Creature — Lizard",
        pt = "7/7",
        text = """
            Trample
            Whenever this creature enters or attacks, you get {E} (an energy counter) for each creature you control.
            Pay {E}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersOrAttacksSelf, getEnergy(count(creatureYouControl))),
        activated(cost(payEnergy(1)), pump(Objects.Self, 1, 1)),
    )

    // CR 105.2c, 111.4: a colorless token with its own name; CR 114.1, 611.2a: the emblem's effect has no duration, so it lasts; CR 205.1b: the artifact keeps its other types
    @Test
    fun varrikTheContriver() = card(
        name = "Varrik the Contriver",
        cost = "{2}{U}{B}",
        type = "Legendary Planeswalker — Tezzeret",
        loyalty = "5",
        text = """
            [+1]: Create a colorless artifact token named Brightmetal Cell with "{T}, Sacrifice this token: Add one mana of any color."
            [−2]: Target creature gets +X/-X until end of turn, where X is the number of artifacts you control.
            [−7]: You get an emblem with "At the beginning of combat on your turn, target artifact you control becomes an artifact creature with base power and toughness 5/5."
        """,
    ) parsesTo abilities(
        loyalty(1, create(TokenSpec.Defined(FaceDefinition("Brightmetal Cell", colorIndicator = emptyList(), types = listOf(CardType.Artifact),
            abilities = listOf(activated(cost(tap, sacrificeSelf), add(anyOneColor(1)))))))),
        loyalty(-2,
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(and(artifact, you)), Value.Times(count(and(artifact, you)), -1))),
            targets = listOf(slot("creature", creature))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(triggered(
            beginningOfCombatOnYourTurn,
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(5), n(5))),
                Affected.Objects(target("artifact")), Duration.Indefinitely)),
            targets = listOf(slot("artifact", and(artifact, you))),
        )), Players.You))),
    )

    // CR 119.3; CR 701.20a, 401.4: reveal until, the rest on the bottom in a random order
    @Test
    fun varrikLordOfAlloys() = card(
        name = "Varrik, Lord of Alloys",
        cost = "{4}{U}{B}",
        type = "Legendary Planeswalker — Tezzeret",
        loyalty = "5",
        text = """
            [+1]: Reveal cards from the top of your library until you reveal an artifact card. Put that card into your hand and the rest on the bottom of your library in a random order.
            [−3]: Target opponent loses life equal to the number of artifacts you control.
            [−8]: Gain control of all artifacts and creatures target opponent controls.
        """,
    ) parsesTo abilities(
        loyalty(1,
            doing(Effect.RevealUntil(artifact, library = Players.You, count = n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Hand),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-3, doing(Effect.LoseLife(Players.Target("opponent"), count(and(artifact, you)))), targets = listOf(targetOpponent)),
        loyalty(-8,
            doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)),
                Affected.Objects(Objects.Each(and(or(artifact, creature), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))), Duration.Indefinitely)),
            targets = listOf(targetOpponent)),
    )

    // CR 118.3: paid without a choice when it can be; the rest only when it can't
    @Test
    fun verdantStomper() = card(
        name = "Verdant Stomper",
        cost = "{G}",
        type = "Creature — Elephant",
        pt = "3/4",
        text = "When this creature enters, pay {E}{E} (two energy counters). If you can't, return this creature to its owner's hand and you get {E}.",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.Pay(cost(payEnergy(2)), payer = Players.You, mandatory = true, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), move(Objects.Self, Zone.Hand), getEnergy(1)),
        ),
    )

    // CR 118.12: "If you pay" is the choice made just before; CR 500.8: the additional combat phase
    @Test
    fun thunderousSprinter() = card(
        name = "Thunderous Sprinter",
        cost = "{3}{R}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Double strike, haste
            Whenever this creature attacks, you get {E}{E} (two energy counters), then you may pay eight {E}. If you pay, untap all creatures you control, and after this phase, there is an additional combat phase.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        Keyword.Haste,
        triggered(
            attacksSelf,
            getEnergy(2),
            *mayPayEnergy(8, untapIt(Objects.Each(creatureYouControl)), doing(Effect.ExtraCombat())),
        ),
    )

    // CR 122.6, 608.2c: one instruction, all the counters put at once
    @Test
    fun orsanUnbowed() = card(
        name = "Orsan Unbowed",
        cost = "{4}{G}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "4",
        text = """
            [+2]: Reveal the top three cards of your library. Put all nonland permanent cards revealed this way into your hand and the rest on the bottom of your library in any order.
            [−2]: Exile target creature. Its controller gains life equal to its power.
            [−9]: Put five +1/+1 counters on each creature you control and five loyalty counters on each other planeswalker you control.
        """,
    ) parsesTo abilities(
        loyalty(2,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(3), fromTop = true), bind = "seen")),
            move(nonlandPermanentsSeen, Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), nonlandPermanentsSeen), Destination(Zone.Library, libraryPosition = -1)))),
        loyalty(-2,
            move(target("creature"), Zone.Exile),
            doing(Effect.GainLife(Players.ControllerOf(target("creature")), power(target("creature")))),
            targets = listOf(slot("creature", creature))),
        loyalty(-9, Step.Simultaneously(listOf(
            counters(Objects.Each(creatureYouControl), 5),
            counters(Objects.Each(and(another, planeswalker, you)), 5, CounterKind.Loyalty),
        ))),
    )

    // CR 111.4: a named token; CR 508.4: it enters attacking a player or planeswalker its controller chooses; CR 603.7: exiled at end of combat
    @Test
    fun mirraVaneSkyCorsair() = card(
        name = "Mirra Vane, Sky Corsair",
        cost = "{1}{R}",
        type = "Legendary Creature — Human Pirate",
        pt = "1/3",
        text = """
            First strike, menace
            Whenever Mirra Vane attacks, create Tikko, a legendary 2/1 red Monkey creature token. Tikko enters tapped and attacking. Exile that token at end of combat.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Menace,
        triggered(
            attacksSelf,
            doing(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Tikko", colorIndicator = listOf(Color.Red), supertypes = listOf(Supertype.Legendary),
                types = listOf(CardType.Creature), subtypes = listOf(Subtype("Monkey")), power = PrintedNumber.Fixed(2), toughness = PrintedNumber.Fixed(1))),
                n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen, bind = "token")),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any),
                Instructions(steps = listOf(move(Objects.Bound("token"), Zone.Exile))))),
        ),
    )

    // CR 400.7: the exiled cards return as new permanents, both at once, each under its owner's control
    @Test
    fun conjurersGambit() = card(
        name = "Conjurer's Gambit",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Exile up to two target creatures you control, then return those cards to the battlefield under their owner's control.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            draw(1),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = 2)),
        ),
    )

    // CR 601.2b, 601.2c: X is announced, and is the number of targets; CR 701.8b, 608.2h: once for each permanent destroyed, by its last controller; CR 608.2f: the cards enter at once
    @Test
    fun boundlessInvention() = card(
        name = "Boundless Invention",
        cost = "{X}{R}{R}{R}",
        type = "Sorcery",
        text = "Destroy X target artifacts and/or creatures. For each permanent destroyed this way, its controller reveals cards from the top of their library until an artifact or creature card is revealed and exiles that card. Those players put the exiled cards onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(target("permanent"), preBind = "destroyed")),
            Step.ForEach(Each.Objects(Objects.Bound("destroyed")), "permanent", listOf(
                doing(Effect.RevealUntil(or(artifact, creature), library = Players.ControllerOf(Objects.Bound("permanent")), count = n(1), reveal = true,
                    foundBind = "found", restBind = "rest")),
                move(Objects.Bound("found"), Zone.Exile, postBind = "this one"),
                Step.Bind(Objects.Union(listOf(Objects.Bound("exiled"), Objects.Bound("this one"))), "exiled"),
            )),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            doing(Effect.Shuffle(Players.ControllerOf(Objects.Bound("destroyed")))),
            targets = listOf(TargetSlot("permanent", TargetKind.Objects(or(artifact, creature)), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X"),
        ),
    )

    // CR 701.21a, 609.3: two different creatures, or the one kind an opponent has
    @Test
    fun direQuandary() = card(
        name = "Dire Quandary",
        cost = "{4}{B}",
        type = "Instant",
        text = "Each opponent sacrifices an artifact creature and a nonartifact creature of their choice.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
                Step.Choose(Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(2), n(2),
                    oneEach = listOf(and(artifact, creature), and(not(artifact), creature))), bind = "sacrificed", chooser = Players.Bound("opponent")),
                doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            ), together = true),
        ),
    )

    // CR 201.2: the same name as the exiled card; CR 701.23b: any number of them
    @Test
    fun hiddenReclamation() = card(
        name = "Hidden Reclamation",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Exile target nonland card from your graveyard. Search your library for any number of cards with the same name as that card, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        ObjectFilter.SameNameAs(Objects.Bound("exiled")).let { sameName ->
            spell(
                move(target("card"), Zone.Exile, postBind = "exiled"),
                doing(Effect.Search(Players.You, and(cardFilter, sameName), reveal = true, zones = listOf(Zone.Library), bind = "found", searcher = Players.You,
                    max = count(and(cardFilter, sameName, ObjectFilter.InZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))))),
                move(Objects.Bound("found"), Zone.Hand),
                shuffle,
                targets = listOf(slot("card", inYourGraveyard(nonland))),
            )
        },
    )

    // CR 502.3: the land, not the creature
    @Test
    fun sannasBlaze() = card(
        name = "Sanna's Blaze",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Sanna's Blaze deals 4 damage to target creature. Tap target land. That land doesn't untap during its controller's next untap step.",
    ) parsesTo abilities(
        spell(
            damage(4, toObjects(target("creature"))),
            tapIt(target("land")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("land")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("land"))))),
            targets = listOf(slot("creature", creature), slot("land", land)),
        ),
    )

    // CR 701.6a: a spell countered by a spell or ability you control
    @Test
    fun torvaldWardenOfEdicts() = card(
        name = "Torvald, Warden of Edicts",
        cost = "{1}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "1/3",
        text = """
            Instant and sorcery spells you cast cost {1} less to cast.
            Whenever a spell or ability you control counters a spell, you may draw a card. If you do, discard a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        triggered(
            on(EventPattern.Countered(spellFilter, causedBy = you)),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1)),
        ),
    )
}
