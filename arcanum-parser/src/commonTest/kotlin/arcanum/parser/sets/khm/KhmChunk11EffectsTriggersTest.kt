package arcanum.parser.sets.khm

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * KHM chunk 11: effects and triggers: counters that make named tokens, playing a card from a graveyard that enters tapped, a dies trigger on
 * power, the exiled permanent's controller putting a card onto the battlefield, a looked-at card put into a graveyard, an Aura and/or Equipment
 * search, a two-card search an opponent splits, a same-name search, a sacrifice-fed search, tokens equipped one by one, a player's permanents
 * not untapping, attack requirements, an enchanted-or-equipped dies trigger, boast activations, a damage delayed trigger, doubled reflexive
 * damage, excess damage with a damage history, and sacrifice-or-discard triggers.
 */
class KhmChunk11EffectsTriggersTest {
    private val anyColor = Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))
    private val tapForAnyColor = activated(cost(tap), anyColor)

    // CR 122.1: named counters; CR 608.2c: the counters are counted as this part resolves; CR 111.4: a named token with the quoted ability
    @Test
    fun duplicatingBand() = card(
        name = "Duplicating Band",
        cost = "{3}",
        type = "Snow Artifact",
        text = """
            {T}: Add one mana of any color.
            At the beginning of your upkeep, put a night counter on this artifact. Then if it has eight or more night counters on it, remove all of them and create eight colorless snow artifact tokens named Duplicated Band with "{T}: Add one mana of any color."
        """,
    ) parsesTo abilities(
        tapForAnyColor,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Do(Effect.PutCounters(Objects.Self, CounterKind.Named("night"), n(1))),
            Step.If(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Named("night"), 8)), then = listOf(
                Step.Do(Effect.RemoveCounters(Objects.Self, CounterKind.Named("night"),
                    Value.Of(NumericProperty.Counters(CounterKind.Named("night")), Objects.Self, arcanum.api.Combine.Single))),
                Step.Do(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Duplicated Band", colorIndicator = emptyList(), supertypes = listOf(Supertype.Snow),
                    types = listOf(CardType.Artifact), abilities = listOf(tapForAnyColor))), n(8), controller = Players.You))))),
    )

    // CR 305.1: a land played with the permission uses a land play; CR 400.7d, 614.1c: what is played with it enters tapped
    @Test
    fun frostrimeStaff() = card(
        name = "Frostrime Staff",
        cost = "{1}{U}{B}",
        type = "Legendary Snow Artifact",
        text = "{T}: You may play target snow permanent card from your graveyard this turn. If you do, it enters tapped.",
    ) parsesTo abilities(
        activated(cost(tap),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Play, holder = PlayerFilter.You,
                spellGets = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
                    modify = listOf(Modification.EntersTapped))))),
                Affected.Objects(target("card")), Duration.EndOfTurn)),
            targets = listOf(slot("card", inYourGraveyard(ObjectFilter.Super(Supertype.Snow), permanentCard)))),
    )

    // CR 603.10a: the dead creature's power as it last existed
    @Test
    fun deathsongReaver() = card(
        name = "Deathsong Reaver",
        cost = "{1}{B}",
        type = "Creature — Elf Berserker",
        pt = "2/2",
        text = "When this creature dies, if its power was 3 or greater, create a 2/2 black Zombie Berserker creature token.",
    ) parsesTo abilities(
        triggered(diesSelf,
            Step.Do(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Zombie Berserker Token", colorIndicator = listOf(arcanum.api.Color.Black),
                types = listOf(CardType.Creature), subtypes = listOf(arcanum.api.Subtype("Zombie"), arcanum.api.Subtype("Berserker")),
                power = arcanum.api.PrintedNumber.Fixed(2), toughness = arcanum.api.PrintedNumber.Fixed(2))), n(1), controller = Players.You)),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), power(Comparison.AtLeast, 3))),
    )

    // CR 608.2h: "that player" is the exiled permanent's controller as it last existed; CR 110.2: the card enters under that player's control
    @Test
    fun holyWager() = card(
        name = "Holy Wager",
        cost = "{W}{W}",
        type = "Sorcery",
        text = "Exile target artifact, creature, or enchantment an opponent controls. That player may put a permanent card from their hand onto the battlefield.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Move(target("permanent"), Destination(Zone.Exile))),
            Step.Choose(Choice.Objects(and(permanentCard, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.ControllerOf(target("permanent"))))),
                min = n(0), max = n(1)), bind = "chosen", chooser = Players.ControllerOf(target("permanent"))),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, controller = Players.ControllerOf(target("permanent"))))),
            targets = listOf(slot("permanent", and(or(artifact, creature, enchantment), opponents)))),
    )

    // CR 401.2: the card looked at; CR 400.3: it goes to its owner's graveyard
    @Test
    fun draugrMindrobber() = card(
        name = "Draugr Mindrobber",
        cost = "{2}{U}",
        type = "Creature — Zombie Rogue",
        pt = "3/2",
        text = "When this creature enters, look at the top card of target player's library. You may put that card into their graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.Target("player"), n(1), fromTop = true), players = Players.You)),
            Step.May(listOf(Step.Do(Effect.Move(Objects.LibraryCards(Players.Target("player"), n(1), fromTop = true), Destination(Zone.Graveyard)))),
                player = Players.You),
            targets = listOf(targetPlayer)),
    )

    // CR 700.2: the steps after the modes happen whichever mode is chosen; {S} spent counts mana from snow sources
    @Test
    fun snowbloodReckoning() = card(
        name = "Snowblood Reckoning",
        cost = "{4}{B}{B}",
        type = "Snow Sorcery",
        text = """
            Choose one —
            • Destroy all creatures.
            • Destroy all planeswalkers.
            Then return a creature or planeswalker card with mana value X or less from your graveyard to the battlefield, where X is the amount of {S} spent to cast this spell. ({S} is mana from a snow source.)
        """,
    ) parsesTo abilities(
        arcanum.api.Ability.Spell(arcanum.api.Instructions(
            modes = modes(
                mode(Step.Do(Effect.Destroy(Objects.Each(creature)))),
                mode(Step.Do(Effect.Destroy(Objects.Each(ObjectFilter.Type(CardType.Planeswalker)))))),
            steps = listOf(
                Step.Choose(Choice.Objects(inYourGraveyard(or(creature, ObjectFilter.Type(CardType.Planeswalker)),
                    ObjectFilter.ManaValue(Comparison.AtMost, Value.ManaSpent(of = Objects.Self, source = ObjectFilter.Super(Supertype.Snow)))),
                    min = n(1), max = n(1)), bind = "chosen", chooser = Players.You),
                Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield)))))),
    )

    // CR 701.23b: a search for an Aura card and/or an Equipment card finds up to one of each; CR 701.20a: both revealed
    @Test
    fun axholdArsenal() = card(
        name = "Axhold Arsenal",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W}.
            {1}{R}{R}{W}, {T}, Sacrifice this land: Search your library for an Aura card and/or an Equipment card, reveal them, put them into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(arcanum.api.ManaKind.Fixed(arcanum.api.ManaCost.parse("{W}")!!)), Players.You))),
        activated(cost(mana("{1}{R}{R}{W}"), tap, sacrificeSelf),
            Step.Do(Effect.Search(Players.You, sub("Aura"), bind = "found", max = n(1), zones = listOf(Zone.Library), searcher = Players.You)),
            Step.Do(Effect.Search(Players.You, sub("Equipment"), bind = "found2", max = n(1), zones = listOf(Zone.Library), searcher = Players.You)),
            Step.Do(Effect.Reveal(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("found2"))))),
            Step.Do(Effect.Move(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("found2"))), Destination(Zone.Hand), postBind = "moved")),
            Step.Do(Effect.Shuffle(Players.You))),
    )

    // CR 701.23b: cards of a stated quality: up to two, with different names; CR 608.2d: an opponent chooses one of them
    @Test
    fun searingGlyphFiend() = card(
        name = "Searing-Glyph Fiend",
        cost = "{4}{B}{B}",
        type = "Creature — Demon Berserker",
        pt = "6/6",
        text = """
            Flying
            When this creature enters, you may search your library for exactly two cards not named Searing-Glyph Fiend that have different names. If you do, reveal those cards. An opponent chooses one of them. Put the chosen card into your hand and the other into your graveyard, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(
            Step.Do(Effect.Search(Players.You, not(ObjectFilter.Named("Searing-Glyph Fiend")), max = n(2), reveal = true, zones = listOf(Zone.Library),
                differentNames = true, bind = "found", searcher = Players.You)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("found")), bind = "chosen", chooser = Players.Each(PlayerFilter.Opponent)),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand))),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("found"), Objects.Bound("chosen")), Destination(Zone.Graveyard))),
            Step.Do(Effect.Shuffle(Players.You))), player = Players.You)),
    )

    // CR 201.2: a card with the same name as a card in your graveyard
    @Test
    fun rimeflameSavant() = card(
        name = "Rimeflame Savant",
        cost = "{4}{U}",
        type = "Creature — Giant Wizard",
        pt = "2/5",
        text = "When this creature enters, search your library for an instant or sorcery card with the same name as a card in your graveyard, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Search(Players.You, and(or(instant, sorcery), ObjectFilter.SameNameAs(Objects.Each(and(cardFilter, inZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.You))))), max = n(1), reveal = true, zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Hand))),
            Step.Do(Effect.Shuffle(Players.You))),
    )

    // CR 608.2h: the sacrificed creature as it last existed; CR 205.3d: sharing a creature type
    @Test
    fun pyreOfChampions() = card(
        name = "Pyre of Champions",
        cost = "{2}",
        type = "Artifact",
        text = "{2}, {T}, Sacrifice a creature: Search your library for a creature card that shares a creature type with the sacrificed creature and has mana value equal to 1 plus that creature's mana value. Put that card onto the battlefield, then shuffle. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap, sacrificeA(creature, preBind = "sacrificed")),
            Step.Do(Effect.Search(Players.You, and(creature, ObjectFilter.Shares(SharedQuality.CreatureType, Objects.Bound("sacrificed")),
                ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(n(1), Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), arcanum.api.Combine.Single))))),
                max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield))),
            Step.Do(Effect.Shuffle(Players.You)),
            rules = asSorcery),
    )

    // CR 701.3a: attach; one token at a time, zero or one Equipment each
    @Test
    fun headlongCrew() = card(
        name = "Headlong Crew",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Create X 2/1 red Dwarf Berserker creature tokens, where X is the number of Vehicles you control plus the number of Equipment you control. For each of those tokens, you may attach an Equipment you control to it.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.CreateToken(TokenSpec.Defined(FaceDefinition("Dwarf Berserker Token", colorIndicator = listOf(arcanum.api.Color.Red),
                types = listOf(CardType.Creature), subtypes = listOf(arcanum.api.Subtype("Dwarf"), arcanum.api.Subtype("Berserker")),
                power = arcanum.api.PrintedNumber.Fixed(2), toughness = arcanum.api.PrintedNumber.Fixed(1))),
                Value.Sum(listOf(Value.Count(Objects.Each(and(sub("Vehicle"), you))), Value.Count(Objects.Each(and(equipment, you))))),
                controller = Players.You, bind = "tokens")),
            Step.ForEach(Each.Objects(Objects.Bound("tokens")), bind = "token", steps = listOf(
                Step.Choose(Choice.Objects(and(equipment, you, ObjectFilter.AttachableTo(Objects.Bound("token"))), min = n(0), max = n(1)), bind = "attached", chooser = Players.You),
                Step.Do(Effect.Attach(Objects.Bound("attached"), Recipients(objects = Objects.Bound("token"))))))),
    )

    // CR 502.3: through that player's next untap step; CR 611.2c: the permanents are fixed as it resolves
    @Test
    fun floebreakerLeviathan() = card(
        name = "Floebreaker Leviathan",
        cost = "{10}{U}{U}",
        type = "Snow Creature — Kraken",
        pt = "8/8",
        text = """
            When this creature enters, artifacts and creatures target opponent controls don't untap during that player's next untap step.
            Return three snow lands you control to their owner's hand: Return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap),
                Affected.Objects(Objects.Each(and(or(artifact, creature), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))),
                Duration.ThroughNextStep(TurnStep.Untap, Players.Target("opponent")))),
            targets = listOf(targetOpponent)),
        activated(cost(CostPart.ReturnToHand(CostObjects.Choose(and(ObjectFilter.Super(Supertype.Snow), land, you), count = n(3)))),
            Step.Do(Effect.Move(Objects.Self, Destination(Zone.Hand)))),
    )

    // CR 508.1d: two attack requirements; CR 611.2c: not a change of characteristics, so later creatures are affected too
    @Test
    fun kardonWarscourge() = card(
        name = "Kardon, Warscourge",
        cost = "{2}{B}{R}",
        type = "Legendary Creature — Demon Berserker",
        pt = "4/3",
        text = """
            When Kardon enters, until your next turn, creatures your opponents control attack each combat if able and attack a player other than you if able.
            Whenever an attacking creature dies, each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MustAttack(), Mechanic.MustAttack(playerOtherThan = Players.You)),
                Affected.Objects(Objects.Each(creatureOpponentControls)), Duration.UntilYourNextTurn))),
        triggered(on(EventPattern.ZoneChange(and(attacking, creature), from = Zone.Battlefield, to = Zone.Graveyard)),
            loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 603.10a: enchanted or equipped as it last existed; CR 303.4, 301.5
    @Test
    fun kolmTheAnvilmaster() = card(
        name = "Kolm, the Anvilmaster",
        cost = "{R}{W}",
        type = "Legendary Creature — Dwarf Warrior",
        pt = "2/2",
        text = """
            Whenever another nontoken creature you control dies, if it was enchanted or equipped, return it to its owner's hand.
            Creature tokens you control that are enchanted or equipped get +1/+1.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(another, not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Hand))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), or(
                ObjectFilter.Attached(attachments = sub("Aura")), ObjectFilter.Attached(attachments = equipment)))),
        static(Mechanic.ModifyPowerToughness(n(1), n(1)), affects = Objects.Each(and(creature, token, you,
            or(ObjectFilter.Attached(attachments = sub("Aura")), ObjectFilter.Attached(attachments = equipment))))),
    )

    // CR 702.142a: boast abilities, by their label
    @Test
    fun ravingMarauder() = card(
        name = "Raving Marauder",
        cost = "{1}{R}",
        type = "Creature — Demon Berserker",
        pt = "2/2",
        text = "Whenever you activate a boast ability, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, manaAbilities = true, label = arcanum.api.AbilityLabel.Boast)),
            Step.Do(Effect.PutCounters(Objects.Self, CounterKind.PowerToughness(1, 1), n(1)))),
    )

    // CR 603.7b: a delayed trigger for the rest of the turn, each time; CR 603.7c: its creature fixed as it is made
    @Test
    fun flameGiantsWrath() = card(
        name = "Flame Giant's Wrath",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Target Giant you control gets +2/+2 and gains trample until end of turn. Whenever it deals combat damage to a player this turn, exile that many cards from the top of your library. Until the end of your next turn, you may play those cards.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ModifyPowerToughness(n(2), n(2)), Mechanic.GainAbilities(listOf(Keyword.Trample))),
                Affected.Objects(target("Giant")), Duration.EndOfTurn)),
            Step.Do(Effect.CreateDelayedTrigger(
                Trigger.On(EventPattern.Damage(ObjectFilter.Is(target("Giant")), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                arcanum.api.Instructions(steps = listOf(
                    Step.Do(Effect.Move(Objects.LibraryCards(Players.You, Value.EventAmount, fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                    Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You)),
                        Affected.Objects(Objects.Bound("exiled")), Duration.UntilEndOfYourNextTurn)))),
                duration = Duration.EndOfTurn, repeats = true)),
            targets = listOf(slot("Giant", and(sub("Giant"), you)))),
    )

    // CR 603.12: the reflexive trigger; CR 608.2h: the sacrificed creature as it last existed, its power doubled if it was a Giant
    @Test
    fun surtheimHurler() = card(
        name = "Surtheim Hurler",
        cost = "{3}{R}{R}",
        type = "Creature — Giant Berserker",
        pt = "4/6",
        text = "Whenever this creature attacks, you may sacrifice another creature. When you do, this creature deals damage equal to the sacrificed creature's power to any target. If the sacrificed creature was a Giant, this creature deals twice that much damage instead.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(arcanum.api.Cost(listOf(sacrificeA(and(another, creature), preBind = "sacrificed"))), bind = "paid", payer = Players.You),
            Step.If(Condition.Did("paid"), then = listOf(Step.Do(Effect.ReflexiveTrigger(arcanum.api.Instructions(targets = listOf(anyTarget), steps = listOf(
                Step.If(Condition.ObjectMatches(Objects.Bound("sacrificed"), sub("Giant")),
                    then = listOf(damage(Value.Times(Value.Of(NumericProperty.Power, Objects.Bound("sacrificed"), arcanum.api.Combine.Single), 2), toAny)),
                    otherwise = listOf(damage(Value.Of(NumericProperty.Power, Objects.Bound("sacrificed"), arcanum.api.Combine.Single), toAny)))))))))),
    )

    // CR 120.4a: excess damage; CR 603.4: the intervening if reads this turn's damage, its sources as they dealt it (CR 608.2h)
    @Test
    fun agnarTheRimeFlame() = card(
        name = "Agnar, the Rime Flame",
        cost = "{1}{U}{R}",
        type = "Legendary Creature — Giant Wizard",
        pt = "3/3",
        text = "Whenever a creature or planeswalker an opponent controls is dealt excess damage, if a Giant, Wizard, or spell you controlled dealt damage to it this turn, draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)),
            excess = true, per = DamageOccurrence.Recipient)),
            draw(1),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), ObjectFilter.ThisTurn(EventPattern.Damage(
                and(or(sub("Giant"), sub("Wizard"), spellFilter), you), RecipientFilter()), role = EventRole.Object))),
    )

    // CR 603.2: either event; CR 400.7: the card where it went, only from a graveyard; CR 118.12: the Lamp's "unless"
    @Test
    fun terrgraGodOfDread() = arcanum.parser.cube.cardFaces(
        arcanum.api.Layout.ModalDoubleFaced,
        card(
            name = "Terrgra, God of Dread",
            cost = "{3}{B}{B}",
            type = "Legendary Creature — God",
            pt = "4/5",
            text = """
                Menace
                Whenever an opponent sacrifices a nontoken permanent or discards a permanent card, you may put that card from a graveyard onto the battlefield under your control.
            """,
        ) to abilities(
            Keyword.Menace,
            triggered(Trigger.On(listOf(EventPattern.Sacrifice(and(not(token), permanentFilter, opponents)), EventPattern.Discard(permanentCard, PlayerFilter.Opponent))),
                Step.May(listOf(Step.Do(Effect.Move(Objects.Where(Objects.EventObject(EventRole.After), inZone(Zone.Graveyard)),
                    Destination(Zone.Battlefield, controller = Players.You)))), player = Players.You)),
        ),
        card(
            name = "Terrgra's Lamp",
            cost = "{3}{B}",
            type = "Legendary Artifact",
            text = """
                {T}: Target player loses 3 life unless they sacrifice a nonland permanent of their choice or discard a card.
                {3}{B}: Untap Terrgra's Lamp.
            """,
        ) to abilities(
            activated(cost(tap),
                Step.Pay(arcanum.api.Cost(listOf(CostPart.OneOf(listOf(
                    arcanum.api.Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(and(nonland, permanentFilter), count = n(1))))),
                    arcanum.api.Cost(listOf(discardACard)))))), bind = "paid", payer = Players.Target("player")),
                Step.If(Condition.Not(Condition.Did("paid")), then = listOf(loseLife(3, Players.Target("player")))),
                targets = listOf(targetPlayer)),
            activated(cost(mana("{3}{B}")), Step.Do(Effect.Untap(Objects.Self))),
        ),
    )
}
