package arcanum.parser.sets.kld

import arcanum.api.Ability
import arcanum.api.Affected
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
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaladesh chunk 03: Auras (CR 303.4) and milling (CR 701.17) beside targets changed, energy paid, free casts and the Gearhulks' choices. */
class KldChunk03EnchantMillTest {
    private val servo = creatureToken("Servo", emptyList(), 1, 1, types = listOf(arcanum.api.CardType.Artifact, arcanum.api.CardType.Creature))
    private val thatSpell = Objects.EventObject(EventRole.Object)

    // CR 303.4a, 508.1c (can't attack); CR 603.4 (the intervening if, checked as it triggers and resolves), 115.9a (a single target: each time a
    // target was chosen), 115.7a (changed only to a legal target; else it stays)
    @Test
    fun capturedByTheConsulate() = card(
        name = "Detained by the Assembly",
        cost = "{3}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature you don't control
            Enchanted creature can't attack.
            Whenever an opponent casts a spell, if it has a single target, change the target to enchanted creature if able.
        """,
    ) parsesTo abilities(
        enchant(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
        static(Mechanic.CantAttack(), affects = enchanted),
        triggered(on(EventPattern.Cast(ObjectFilter.Any, by = PlayerFilter.Opponent)),
            doing(Effect.ChangeTargets(thatSpell, Players.You, optional = false, to = enchanted)),
            interveningIf = Condition.ObjectMatches(thatSpell, ObjectFilter.SingleTarget())),
    )

    // CR 508.1c, 509.1b, 702.122a (never tapped to pay a crew cost)
    @Test
    fun revokePrivileges() = card(
        name = "Rescinded Licenses",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature can't attack, block, or crew Vehicles.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantTapFor(Keyword.Crew.Kind), affects = enchanted),
    )

    // CR 702.8a; CR 303.4a (a Vehicle, creature or not); CR 107.14; CR 613.4c (-4/-0 while it is a creature, CR 208.3)
    @Test
    fun aetherMeltdown() = card(
        name = "Aether Seizure",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature or Vehicle
            When this Aura enters, you get {E}{E} (two energy counters).
            Enchanted creature gets -4/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(or(creature, vehicle)),
        entersGetEnergy(2),
        static(pt(-4, 0), affects = enchanted),
    )

    // CR 613.4c, 613.1f (layer 6), 702.110a
    @Test
    fun giantSpectacle() = card(
        name = "Towering Showpiece",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+1 and has menace.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 1), has(Keyword.Menace), affects = enchanted),
    )

    // CR 701.26a (tap), 502.3 (doesn't untap)
    @Test
    fun malfunction() = card(
        name = "Sudden Breakdown",
        cost = "{3}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant artifact or creature
            When this Aura enters, tap enchanted permanent.
            Enchanted permanent doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(or(artifact, creature)),
        triggered(entersSelf, tapIt(enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 702.7a; CR 608.2d (the opponent chooses), 608.2c ("If the player doesn't"), 701.17a (mill), 202.3, 701.17c (the milled cards' total mana
    // value, in the zone they went to), 120.3 (damage to that player)
    @Test
    fun combustibleGearhulk() = card(
        name = "Volatile Gearhulk",
        cost = "{4}{R}{R}",
        type = "Artifact Creature — Construct",
        pt = "6/6",
        text = """
            First strike
            When this creature enters, target opponent may have you draw three cards. If the player doesn't, you mill three cards, then this creature deals damage to that player equal to the total mana value of those cards.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf,
            Step.Pay(steps = listOf(draw(3)), payer = Players.Target("opponent"), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")),
                mill(3, postBind = "milled"),
                damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("milled"), Combine.Total), Recipients(players = Players.Target("opponent")))),
            targets = listOf(targetOpponent)),
    )

    // CR 107.14, 118.3 (energy paid as a cost), 701.17a
    @Test
    fun ministerOfInquiries() = card(
        name = "Clerk of Enquiries",
        cost = "{U}",
        type = "Creature — Vedalken Advisor",
        pt = "1/2",
        text = """
            When this creature enters, you get {E}{E} (two energy counters).
            {T}, Pay {E}: Target player mills three cards.
        """,
    ) parsesTo abilities(
        entersGetEnergy(2),
        activated(cost(tap, payEnergy(1)), mill(3, players = Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 701.17a; CR 115.1 (any number of targets, none too), 701.24a (shuffled into the library), 602.2 (exiling it is part of the cost)
    @Test
    fun perpetualTimepiece() = card(
        name = "Endless Chronometer",
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}: Mill two cards. (Put the top two cards of your library into your graveyard.)
            {2}, Exile this artifact: Shuffle any number of target cards from your graveyard into your library.
        """,
    ) parsesTo abilities(
        activated(cost(tap), mill(2)),
        activated(cost(mana("{2}"), CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(target("cards"), Zone.Library), shuffle,
            targets = listOf(slot("cards", inYourGraveyard(cardFilter), min = 0, max = null))),
    )

    // CR 106.1 ({C}); CR 701.17a, 608.2d (an artifact card chosen as it resolves, none if you choose so), 401.4 (on top)
    @Test
    fun sequesteredStash() = card(
        name = "Smugglers' Hoard Vault",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}, {T}, Sacrifice this land: Mill five cards. Then you may put an artifact card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{4}"), tap, sacrificeSelf),
            mill(5),
            Step.Choose(Choice.Objects(and(artifact, ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen",
                chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Library, position = 0)),
    )

    // CR 702.110a; CR 115.1 (another target), 608.2c ("If a creature is destroyed this way": only one that was, not an indestructible one),
    // 608.2h (its toughness as it last existed on the battlefield)
    @Test
    fun noxiousGearhulk() = card(
        name = "Venomous Gearhulk",
        cost = "{4}{B}{B}",
        type = "Artifact Creature — Construct",
        pt = "5/4",
        text = """
            Menace
            When this creature enters, you may destroy another target creature. If a creature is destroyed this way, you gain life equal to its toughness.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf,
            Step.May(listOf(doing(Effect.Destroy(target("creature"), preBind = "destroyed"))), player = Players.You),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("destroyed"), creature)), Comparison.AtLeast, n(1)),
                doing(Effect.GainLife(Players.You, toughness(Objects.Bound("destroyed"))))),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 613.4c; CR 301.7b (a Vehicle is a creature only while crewed): each Vehicle while it is one; CR 701.26a (becomes tapped, for any reason),
    // 107.3f (X chosen as it is paid), 701.20a (reveal), 401.4 (the rest on the bottom in a random order)
    @Test
    fun depalaPilotExemplar() = card(
        name = "Brakka, Pilot Paragon",
        cost = "{1}{R}{W}",
        type = "Legendary Creature — Dwarf Pilot",
        pt = "3/3",
        text = """
            Other Dwarves you control get +1/+1.
            Each Vehicle you control gets +1/+1 as long as it's a creature.
            Whenever Brakka becomes tapped, you may pay {X}. If you do, reveal the top X cards of your library, put all Dwarf and Vehicle cards from among them into your hand, then put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Dwarf"), you))),
        static(pt(1, 1), affects = Objects.Each(and(vehicle, you, creature))),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))),
            Step.Pay(cost(mana("{X}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.Reveal(Objects.LibraryCards(Players.You, Value.Announced("X"), fromTop = true), bind = "seen")),
                move(Objects.Where(Objects.Bound("seen"), or(sub("Dwarf"), vehicle)), Zone.Hand),
                doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), or(sub("Dwarf"), vehicle))),
                    Destination(Zone.Library, libraryPosition = -1, randomOrder = true))))),
    )

    // CR 606.4; CR 611.2b (until your next turn), 602.5 (its activated abilities, mana abilities too), 613.4c; CR 114.2 (an emblem), 502.3 (each
    // opponent untaps at most two permanents in their untap step)
    @Test
    fun dovinBaan() = card(
        name = "Orvin Kast",
        cost = "{2}{W}{U}",
        type = "Legendary Planeswalker — Dovin",
        loyalty = "3",
        text = """
            [+1]: Until your next turn, up to one target creature gets -3/-0 and its activated abilities can't be activated.
            [−1]: You gain 2 life and draw a card.
            [−7]: You get an emblem with "Your opponents can't untap more than two permanents during their untap steps."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.ApplyMechanics(listOf(pt(-3, 0), Mechanic.CantBeActivated(manaAbilities = true)), Affected.Objects(target("creature")),
            Duration.UntilYourNextTurn)), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-1, gainLife(2), draw(1)),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(Ability.Static(listOf(Mechanic.UntapLimit(2, permanentFilter)),
            affects = Affected.Players(Players.Each(PlayerFilter.Opponent)))), Players.You))),
    )

    // CR 702.11a; CR 603.4 (checked as it triggers and resolves), 202.3: one of your artifacts has a mana value no artifact exceeds (none of yours:
    // no card)
    @Test
    fun padeemConsulOfInnovation() = card(
        name = "Tavek, Consul of Invention",
        cost = "{3}{U}",
        type = "Legendary Creature — Vedalken Artificer",
        pt = "1/4",
        text = """
            Artifacts you control have hexproof. (They can't be the targets of spells or abilities your opponents control.)
            At the beginning of your upkeep, if you control the artifact with the greatest mana value or tied for the greatest mana value, draw a card.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Hexproof), affects = Objects.Each(and(artifact, you))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), draw(1),
            interveningIf = Condition.Exists(and(artifact, you, ObjectFilter.ManaValue(Comparison.AtLeast,
                Value.Of(NumericProperty.ManaValue, Objects.Each(artifact), Combine.Greatest))), atLeast = 1)),
    )

    // CR 603.2 (your first spell each turn), 701.20a; CR 608.2g (cast while it resolves, without paying its mana cost, CR 118.9), 608.2h (the
    // spell's mana value as it last existed), 202.3; CR 608.2c ("If you don't cast it": a land, a greater one, or one you chose not to cast)
    @Test
    fun rashmiEternitiesCrafter() = card(
        name = "Ishani, Eternal Artisan",
        cost = "{2}{G}{U}",
        type = "Legendary Creature — Elf Druid",
        pt = "2/3",
        text = """
            Whenever you cast your first spell each turn, reveal the top card of your library. You may cast it without paying its mana cost if it's a spell with lesser mana value. If you don't cast it, put it into your hand.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 1),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            Step.Pay(steps = listOf(doing(Effect.Cast(Objects.Bound("revealed"), PlayKind.Cast, withoutPaying = true, caster = Players.You,
                resultingSpell = ObjectFilter.ManaValue(Comparison.Less, Value.Of(NumericProperty.ManaValue, thatSpell, Combine.Single))))),
                payer = Players.You, bind = "cast"),
            ifThen(Condition.Not(Condition.Did("cast")), move(Objects.Bound("revealed"), Zone.Hand))),
    )

    // CR 122.6 (one or more counters put, once per event), 118.12 (pay {1}: "If you do"), 111.1; CR 122.1 (a counter on a permanent or a player),
    // 608.2d (the kind chosen as it resolves)
    @Test
    fun animationModule() = card(
        name = "Vivification Engine",
        cost = "{1}",
        type = "Artifact",
        text = """
            Whenever one or more +1/+1 counters are put on a permanent you control, you may pay {1}. If you do, create a 1/1 colorless Servo artifact creature token.
            {3}, {T}: Choose a counter on target permanent or player. Give that permanent or player another counter of that kind.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.CountersPut(and(permanentFilter, you), p1p1), oneOrMore = true),
            Step.Pay(manaCost("{1}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), create(servo))),
        activated(cost(mana("{3}"), tap), doing(Effect.OneMoreCounterOfChosenKind(Recipients(target = "target"))),
            targets = listOf(TargetSlot("target", TargetKind.Either(permanentFilter, PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    // CR 107.14, 118.12 (an amount of energy equal to its mana value, as it resolves, CR 608.2h), 613.1b (control, for good)
    @Test
    fun confiscationCoup() = card(
        name = "Seizure Gambit",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Choose target artifact or creature. You get {E}{E}{E}{E} (four energy counters), then you may pay an amount of {E} equal to that permanent's mana value. If you do, gain control of it.",
    ) parsesTo abilities(
        spell(
            getEnergy(4),
            Step.Pay(cost(CostPart.PayEnergy(Value.Of(NumericProperty.ManaValue, target("permanent"), Combine.Single))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")),
                Duration.Indefinitely))),
            targets = listOf(slot("permanent", or(artifact, creature))),
        ),
    )

    // CR 107.14, 107.1b (any amount: 0 up to your energy), 613.4c (-1/-1 for each, fixed as it resolves, CR 608.2h)
    @Test
    fun dieYoung() = card(
        name = "Expire Early",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Choose target creature. You get {E}{E} (two energy counters), then you may pay any amount of {E}. The creature gets -1/-1 until end of turn for each {E} paid this way.",
    ) parsesTo abilities(
        spell(
            getEnergy(2),
            *payAnyAmountOfEnergy.toTypedArray(),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ModifyPowerToughness(Value.Times(energyPaid, -1), Value.Times(energyPaid, -1))),
                Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 700.2; CR 701.6a (counter), 115.7d (choose new targets: any may stay), 707.10, 707.10c (a copy, new targets may be chosen)
    @Test
    fun insidiousWill() = card(
        name = "Treacherous Intent",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = """
            Choose one —
            • Counter target spell.
            • You may choose new targets for target spell.
            • Copy target instant or sorcery spell. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
            mode(doing(Effect.ChangeTargets(target("spell"), Players.You, optional = true)), targets = listOf(slot("spell", spellFilter))),
            mode(doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true)), targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
        ))),
    )

    // CR 406.1 (exile), 608.2d (you choose as it resolves), 608.2c ("If you don't"), 120.3; CR 202.3 (the exiled card's mana value), 611.2a (play it
    // until end of turn: a land with a land play, CR 305.1)
    @Test
    fun sparkOfCreativity() = card(
        name = "Flicker of Invention",
        cost = "{R}",
        type = "Sorcery",
        text = "Choose target creature. Exile the top card of your library. You may have Flicker of Invention deal damage to that creature equal to the exiled card's mana value. If you don't, you may play that card until end of turn.",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Pay(steps = listOf(damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("exiled"), Combine.Single), toObjects(target("creature")))),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
