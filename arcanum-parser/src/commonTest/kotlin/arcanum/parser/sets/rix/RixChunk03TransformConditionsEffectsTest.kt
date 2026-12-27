package arcanum.parser.sets.rix

import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** The RIX transforming legends and the chunk's conditions and effects (chunk 03). The invented names carry the oracle text of the real cards. */
class RixChunk03TransformConditionsEffectsTest {
    private val handCard = Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))), min = n(1), max = n(1)),
        bind = "chosen", chooser = Players.You)
    private val rememberExiled = doing(Effect.Remember("exiled", Objects.Bound("exiled")))
    private val firstStrike = kw(Keyword.FirstStrike.kind)
    private val doubleStrike = kw(Keyword.DoubleStrike.kind)
    private val vigilance = kw(Keyword.Vigilance.kind)
    private val haste = kw(Keyword.Haste.kind)

    // ---- Transforming legends

    // CR 607.2a, 202.3: five different mana values among the cards still exiled with it (each value once, a land's 0 too); 701.27a: it untaps
    // and transforms in the same instruction
    @Test
    fun azorsGateway() = cardFaces(Layout.Transform,
        card(
            name = "Lorekeeper's Portal",
            cost = "{2}",
            type = "Legendary Artifact",
            text = """
                {1}, {T}: Draw a card, then exile a card from your hand. If cards with five or more different mana values are exiled with Lorekeeper's Portal, you gain 5 life, untap Lorekeeper's Portal, and transform it.
            """,
        ) to abilities(
            activated(cost(mana("{1}"), tap),
                draw(1), handCard, move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"), rememberExiled,
                ifThen(Condition.Compare(Value.CountDistinct(exiledWith, SharedQuality.Number(NumericProperty.ManaValue)), Comparison.AtLeast, n(5)),
                    gainLife(5), untapIt(Objects.Self), transformSelf)),
        ),
        card(
            name = "Sanctum of the Noon Ember",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Lorekeeper's Portal.)
                {T}: Add X mana of any one color, where X is your life total.
            """,
        ) to abilities(
            activated(cost(tap), add(ManaKind.Choose(Value.LifeOf(Players.You)))),
        ),
    )

    // CR 608.2c, 608.2h: "that creature" is the target, its counters counted as the ability resolves; 701.27a; back face, CR 608.2h: X is the
    // target creature's power as the ability resolves, not this land's (fixed: "where X is its power" after a target read this object's)
    @Test
    fun hadanasClimb() = cardFaces(Layout.Transform,
        card(
            name = "Oleander's Ascent",
            cost = "{1}{G}{U}",
            type = "Legendary Enchantment",
            text = """
                At the beginning of combat on your turn, put a +1/+1 counter on target creature you control. Then if that creature has three or more +1/+1 counters on it, transform Oleander's Ascent.
            """,
        ) to abilities(
            triggered(beginningOfCombatOnYourTurn,
                counters(target("creature")),
                ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.HasCounter(p1p1, atLeast = 3)), transformSelf),
                targets = listOf(slot("creature", creatureYouControl))),
        ),
        card(
            name = "Skyroost Shrine of Quilla",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Oleander's Ascent.)
                {T}: Add one mana of any color.
                {1}{G}{U}, {T}: Target creature you control gains flying and gets +X/+X until end of turn, where X is its power.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(1))),
            activated(cost(mana("{1}{G}{U}"), tap),
                untilEndOfTurn(target("creature"), has(Keyword.Flying), Mechanic.ModifyPowerToughness(power(target("creature")), power(target("creature")))),
                targets = listOf(slot("creature", creatureYouControl))),
        ),
    )

    // CR 120.2: one damage event to every creature without any of the four keywords; 508.1, 603.2: two or more of the declared attackers
    // with any of them; 608.2c: a creature chosen at random among those that attacked this turn, whoever controls it
    @Test
    fun pathOfMettle() = cardFaces(Layout.Transform,
        card(
            name = "Trail of Valor",
            cost = "{R}{W}",
            type = "Legendary Enchantment",
            text = """
                When Trail of Valor enters, it deals 1 damage to each creature that doesn't have first strike, double strike, vigilance, or haste.
                Whenever you attack with at least two creatures that have first strike, double strike, vigilance, and/or haste, transform Trail of Valor.
            """,
        ) to abilities(
            triggered(entersSelf, damage(1, toObjects(Objects.Each(and(creature, not(firstStrike), not(doubleStrike), not(vigilance), not(haste)))))),
            triggered(Trigger.On(listOf(EventPattern.Attack(and(creature, or(firstStrike, doubleStrike, vigilance, haste), you))), oneOrMore = true, atLeast = 2),
                transformSelf),
        ),
        card(
            name = "Tezzol, Spire of Triumph",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Trail of Valor.)
                {T}: Add one mana of any color.
                {1}{R}, {T}: Tezzol deals 2 damage to each opponent.
                {2}{W}, {T}: Choose a creature at random that attacked this turn. Destroy that creature.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(1))),
            activated(cost(mana("{1}{R}"), tap), damage(2, eachOpponent)),
            activated(cost(mana("{2}{W}"), tap),
                Step.Bind(Objects.Random(Objects.Each(and(creature, ObjectFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Any)))), n(1)), "chosen"),
                destroy(Objects.Bound("chosen"))),
        ),
    )

    // CR 607.2a: "it" is this enchantment, which the condition names; the cards still exiled with it are counted as the ability resolves
    // (608.2c, a token exiled ceases to exist, 111.7); 607.1b: the back face's "exiled with this permanent" are the same cards
    @Test
    fun profaneProcession() = cardFaces(Layout.Transform,
        card(
            name = "Grim Procession of Ashes",
            cost = "{1}{W}{B}",
            type = "Legendary Enchantment",
            text = """
                {3}{W}{B}: Exile target creature. Then if there are three or more cards exiled with Grim Procession of Ashes, transform it.
            """,
        ) to abilities(
            activated(manaCost("{3}{W}{B}"),
                move(target("creature"), Zone.Exile, postBind = "exiled"), rememberExiled,
                ifThen(Condition.Compare(Value.Count(exiledWith), Comparison.AtLeast, n(3)), transformSelf),
                targets = listOf(slot("creature", creature))),
        ),
        card(
            name = "Crypt of the Ashen Rose",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Grim Procession of Ashes.)
                {T}: Add one mana of any color.
                {2}{W}{B}, {T}: Put a creature card exiled with this permanent onto the battlefield under your control.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(1))),
            activated(cost(mana("{2}{W}{B}"), tap),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Where(Objects.Remembered("exiled"), creature)), bind = "chosen",
                    chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "returned", controller = Players.You)),
        ),
    )

    // CR 510.3a, 603.2c: once for each player dealt combat damage by its creatures at once; 603.4: five or more artifacts as it triggers and
    // resolves; 106.4: {U} for each artifact you control
    @Test
    fun stormTheVault() = cardFaces(Layout.Transform,
        card(
            name = "Raid on the Coffers",
            cost = "{2}{U}{R}",
            type = "Legendary Enchantment",
            text = """
                Whenever one or more creatures you control deal combat damage to a player, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
                At the beginning of your end step, if you control five or more artifacts, transform Raid on the Coffers.
            """,
        ) to abilities(
            triggered(Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
                oneOrMore = true, batchPerPlayer = true), createTreasure()),
            triggered(yourEndStep, transformSelf, interveningIf = Condition.Exists(and(artifact, you), atLeast = 5)),
        ),
        card(
            name = "Coffers of Catlan",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Raid on the Coffers.)
                {T}: Add one mana of any color.
                {T}: Add {U} for each artifact you control.
            """,
        ) to abilities(
            activated(cost(tap), add(anyOneColor(1))),
            activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{U}")!!, times = count(and(artifact, you))))),
        ),
    )

    // ---- Damage

    // CR 614.1a: only the combat damage it would deal to a player is doubled (a blocker's share isn't, 510.1c); 702.19b
    @Test
    fun chargingTuskodon() = card(
        name = "Thundering Hornsnout",
        cost = "{3}{R}{R}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = """
            Trample
            If this creature would deal combat damage to a player, it deals double that damage to that player instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true),
            modify = listOf(Modification.MultiplyAmount(2)))),
    )

    // CR 615.1a, 615.7: of each damage event to another Dinosaur you control, all but 1 is prevented (none of 1 damage); not this creature
    @Test
    fun templeAltisaur() = card(
        name = "Sanctum Warden Saurian",
        cost = "{4}{W}",
        type = "Creature — Dinosaur",
        pt = "3/4",
        text = "If a source would deal damage to another Dinosaur you control, prevent all but 1 of that damage.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(another, sub("Dinosaur"), you))),
            each = Value.Difference(Value.EventAmount, n(1)))),
    )

    // CR 120.3, 608.2h: the target creature deals the damage, its power as it does; 119.5: the life total becomes 15
    @Test
    fun formOfTheDinosaur() = card(
        name = "Shape of the Saurian",
        cost = "{4}{R}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, your life total becomes 15.
            At the beginning of your upkeep, this enchantment deals 15 damage to target creature an opponent controls and that creature deals damage equal to its power to you.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.SetLife(Players.You, n(15)))),
        triggered(yourUpkeep, damage(15, toObjects(target("creature"))),
            damage(power(target("creature")), Recipients(players = Players.You), source = target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 115.1, 120.2: one damage event to the target and to each creature of that player (or of the planeswalker's controller); 608.2h:
    // "their total power" is that of all those creatures, as they last existed for those destroyed
    @Test
    fun angrathMinotaurPirate() = card(
        name = "Kragga, Bull of the Seas",
        cost = "{4}{B}{R}",
        type = "Legendary Planeswalker — Angrath",
        loyalty = "5",
        text = """
            [+2]: Kragga deals 1 damage to target opponent or planeswalker and each creature that player or that planeswalker's controller controls.
            [−3]: Return target Pirate card from your graveyard to the battlefield.
            [−11]: Destroy all creatures target opponent controls. Kragga deals damage to that player equal to their total power.
        """,
    ) parsesTo abilities(
        loyalty(2, damage(1, Recipients(target = "opponent or planeswalker", objects = Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Or(listOf(
            PlayerFilter.Is(Players.Target("opponent or planeswalker")), PlayerFilter.Is(Players.ControllerOf(Objects.Target("opponent or planeswalker")))))))))),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
                min = n(1), max = n(1)))),
        loyalty(-3, move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(sub("Pirate"))))),
        loyalty(-11,
            Step.Bind(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent"))))), "creatures"),
            destroy(Objects.Bound("creatures")),
            damage(Value.Of(NumericProperty.Power, Objects.Bound("creatures"), Combine.Total), Recipients(players = Players.Target("opponent"))),
            targets = listOf(targetOpponent)),
    )

    // ---- Planeswalkers and their effects

    // CR 608.2c, 603.7: the mana value is checked as the ability resolves, the sacrifice then a delayed trigger; 404.1: each opponent's own
    // graveyard
    @Test
    fun angrathTheFlameChained() = card(
        name = "Kragga, Ember-Chained",
        cost = "{3}{B}{R}",
        type = "Legendary Planeswalker — Angrath",
        loyalty = "4",
        text = """
            [+1]: Each opponent discards a card and loses 2 life.
            [−3]: Gain control of target creature until end of turn. Untap it. It gains haste until end of turn. Sacrifice it at the beginning of the next end step if it has mana value 3 or less.
            [−8]: Each opponent loses life equal to the number of cards in their graveyard.
        """,
    ) parsesTo abilities(
        loyalty(1, discard(1, Players.Each(PlayerFilter.Opponent)), loseLife(2, Players.Each(PlayerFilter.Opponent))),
        loyalty(-3,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)), untapIt(target("creature")), gains(target("creature"), Keyword.Haste),
            ifThen(Condition.ObjectMatches(target("creature"), manaValue(Comparison.AtMost, 3)),
                doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)),
                    Instructions(steps = listOf(Step.Do(Effect.Sacrifice(target("creature"), by = Players.You))))))),
            targets = listOf(slot("creature", creature))),
        loyalty(-8, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true, steps = listOf(
            Step.Do(Effect.LoseLife(Players.Bound("opponent"), Value.Count(Objects.Each(and(ObjectFilter.Category(ObjectCategory.Card), inZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent"))))))))))),
    )

    // CR 606.3: no player activates a planeswalker's loyalty abilities; 504.1, 121.1: one more card in the draw step; 601.2f; 613.4c
    @Test
    fun theImmortalSun() = card(
        name = "The Undying Ember",
        cost = "{6}",
        type = "Legendary Artifact",
        text = """
            Players can't activate planeswalkers' loyalty abilities.
            At the beginning of your draw step, draw an additional card.
            Spells you cast cost {1} less to cast.
            Creatures you control get +1/+1.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantActivate(ObjectFilter.AbilityOf(kind = AbilityKind.Loyalty, source = ObjectFilter.Type(CardType.Planeswalker))),
            players = Players.Each(PlayerFilter.Any)),
        triggered(stepBegins(TurnStep.Draw, PlayerFilter.You), draw(1)),
        static(Mechanic.CostChange(and(spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        static(pt(1, 1), affects = Objects.Each(creatureYouControl)),
    )

    // ---- Restrictions and permissions

    // CR 611.2a, 500.1: each opponent's own next turn, whichever comes first; 601.2: a spell they can't cast (instants and sorceries only);
    // 107.3f, 118.12: X is chosen as the cost is paid
    @Test
    fun azorTheLawbringer() = card(
        name = "Ozar, the Edictbearer",
        cost = "{2}{W}{W}{U}{U}",
        type = "Legendary Creature — Sphinx",
        pt = "6/6",
        text = """
            Flying
            When Ozar enters, each opponent can't cast instant or sorcery spells during that player's next turn.
            Whenever Ozar attacks, you may pay {X}{W}{U}{U}. If you do, you gain X life and draw X cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, noInstantsOrSorceriesNextTurn),
        triggered(attacksSelf,
            Step.Pay(manaCost("{X}{W}{U}{U}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                doing(Effect.GainLife(Players.You, Value.Announced(name = "X"))), doing(Effect.Draw(Players.You, Value.Announced(name = "X"))))),
    )

    // CR 611.2a, 500.1 (as Ozar's enters trigger)
    @Test
    fun sphinxsDecree() = card(
        name = "Edict of the Sphinx",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Each opponent can't cast instant or sorcery spells during that player's next turn.",
    ) parsesTo abilities(
        spell(noInstantsOrSorceriesNextTurn),
    )

    // CR 611.2a, 400.7, 118.9: the card's owner, whoever cast this spell, may cast it free while it stays in exile
    @Test
    fun releaseToTheWind() = card(
        name = "Unbinding Gale",
        cost = "{2}{U}",
        type = "Instant",
        text = "Exile target nonland permanent. For as long as that card remains exiled, its owner may cast it without paying its mana cost.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true,
                holder = PlayerFilter.Is(Players.OwnerOf(Objects.Bound("exiled"))))), Affected.Objects(whileExiled()), Duration.Indefinitely)),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 400.11: one card of the caster's own from outside the game; 701.23: the search mode
    @Test
    fun mastermindsAcquisition() = card(
        name = "Schemer's Retrieval",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = """
            Choose one —
            • Search your library for a card, put it into your hand, then shuffle.
            • Put a card you own from outside the game into your hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(search(cardFilter), move(Objects.Bound("found"), Zone.Hand), shuffle),
            mode(Step.Choose(Choice.Objects(and(cardFilter, inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)), n(1), n(1)), bind = "chosen",
                chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Hand)),
        ),
    )

    // CR 601.2c, 608.2b: the target's power against the caster's life total, as it's cast and as it resolves
    @Test
    fun blazingHope() = card(
        name = "Searing Faith",
        cost = "{W}",
        type = "Instant",
        text = "Exile target creature with power greater than or equal to your life total.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.AtLeast, Value.LifeOf(Players.You)))))),
    )

    // ---- Exile and linked abilities

    // CR 406.3, 607.2a: the cards exiled face down are this enchantment's, "that many" counts them (608.2c); they return to their owner's hand
    @Test
    fun inducedAmnesia() = card(
        name = "Forced Forgetting",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            When this enchantment enters, target player exiles all cards from their hand face down, then draws that many cards.
            When this enchantment is put into a graveyard from the battlefield, return the exiled cards to their owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Move(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))),
                Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            rememberExiled,
            Step.Do(Effect.Draw(Players.Target("player"), Value.Count(Objects.Bound("exiled")))),
            targets = listOf(targetPlayer)),
        triggered(diesSelf, move(exiledWith, Zone.Hand)),
    )

    // CR 115.1: cards in graveyards can't be targeted; 608.2c: one exile of this artifact and every card in every graveyard
    @Test
    fun silentGravestone() = card(
        name = "Hushed Tombstone",
        cost = "{1}",
        type = "Artifact",
        text = """
            Cards in graveyards can't be the targets of spells or abilities.
            {4}, {T}: Exile this artifact and all cards from all graveyards. Draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeTargeted(by = ObjectFilter.Any), affects = Objects.Each(and(cardFilter, inZone(Zone.Graveyard)))),
        activated(cost(mana("{4}"), tap),
            Step.Do(Effect.Move(Objects.Union(listOf(Objects.Self, Objects.Each(and(cardFilter, inZone(Zone.Graveyard))))), Destination(Zone.Exile),
                postBind = "exiled")),
            draw(1)),
    )

    // CR 610.3, 607.2a: the creature exiled until this leaves is "the exiled card"; 208.1: its printed power in exile, as the trigger resolves
    @Test
    fun bishopOfBinding() = card(
        name = "Abbot of Shackles",
        cost = "{3}{W}",
        type = "Creature — Vampire Cleric",
        pt = "1/1",
        text = """
            When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.
            Whenever this creature attacks, target Vampire gets +X/+X until end of turn, where X is the power of the exiled card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")), rememberExiled,
            targets = listOf(slot("creature", creatureOpponentControls))),
        triggered(attacksSelf,
            untilEndOfTurn(target("Vampire"), Mechanic.ModifyPowerToughness(exiledPower, exiledPower)),
            targets = listOf(slot("Vampire", sub("Vampire")))),
    )
    private val exiledPower = Value.Of(NumericProperty.Power, Objects.Remembered("exiled"), Combine.Total)

    // ---- Static abilities and replacements

    // CR 605.1a, 613.1f: every land keeps only its mana abilities; 614.12: an entering land's own "enters tapped" is gone too
    @Test
    fun bloodSun() = card(
        name = "Crimson Sun",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, draw a card.
            All lands lose all abilities except mana abilities.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        static(Mechanic.LoseAbilities(exceptMana = true), affects = Objects.Each(land)),
    )

    // CR 603.4, 119.3: life lost during the previous turn, whoever's turn it was; 603.10a: its toughness as it last existed
    @Test
    fun paladinOfAtonement() = card(
        name = "Knight of Penance",
        cost = "{1}{W}",
        type = "Creature — Vampire Knight",
        pt = "1/1",
        text = """
            At the beginning of each upkeep, if you lost life last turn, put a +1/+1 counter on this creature.
            When this creature dies, you gain life equal to its toughness.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any), counters(Objects.Self),
            interveningIf = Condition.HappenedLastTurn(EventPattern.LoseLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
        triggered(diesSelf, doing(Effect.GainLife(Players.You, toughness(Objects.EventObject(EventRole.Before))))),
    )

    // CR 614.1a, 616.1b: under whose control the tokens are created is replaced, for the rest of the turn; 111.2: their creator still owns them
    @Test
    fun craftyCutpurse() = card(
        name = "Sly Pursecutter",
        cost = "{3}{U}",
        type = "Creature — Human Pirate",
        pt = "2/2",
        text = """
            Flash
            When this creature enters, each token that would be created under an opponent's control this turn is created under your control instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.CreateToken(opponents),
            modify = listOf(Modification.EntersUnderControlOf(Players.You)))), null, Duration.EndOfTurn))),
    )

    // ---- Batch check 01-03: cards of other sets these chunks' rules now read

    // CR 608.2c: "it" is the creature the counter is put on, the one you control, checked as the spell resolves; 701.14a: then they fight
    // (fixed: "it" was the opponent's creature, the last target named)
    @Test
    fun trailingIfItHasIsTheObjectActedOn() = card(
        name = "Boarmonkey Stampede",
        cost = "{1}{R/G}",
        type = "Instant",
        text = "Choose target creature you control and target creature an opponent controls. Put a +1/+1 counter on the creature you control if it has power 4 or greater. Then those creatures fight each other.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), power(Comparison.AtLeast, 4)), counters(target("creature"))),
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("other creature", creatureOpponentControls))),
    )

    // CR 607.2a: "the exiled cards" are the cards this creature's enters ability exiled, kept as its card memory (fixed: that exile kept
    // nothing, so leaving returned no card); 603.10a: the leaves ability looks back at that memory; 400.3: to their owner's hand
    @Test
    fun theExiledCardsLinkTheExile() = card(
        name = "Hollowmaw Leviathan",
        cost = "{3}{U}{U}",
        type = "Creature — Nightmare Fish Beast",
        pt = "5/5",
        text = """
            When this creature enters, exile all cards from your hand.
            When this creature leaves the battlefield, return the exiled cards to their owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Move(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))), Destination(Zone.Exile), postBind = "exiled")),
            rememberExiled),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), move(exiledWith, Zone.Hand)),
    )

    // CR 608.2c: "It" is this creature, which the sentence before untaps, not the spell cast; 702.16a: protection from the chosen color
    @Test
    fun itAfterUntapThisCreature() = card(
        name = "Unblemished Skydrake",
        cost = "{4}{W}{U}",
        type = "Creature — Dragon",
        pt = "6/4",
        text = """
            Flying
            Whenever you cast a noncreature spell, untap this creature. It gains protection from the color of your choice until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell),
            untapIt(Objects.Self),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))))),
                Affected.Objects(Objects.Self), Duration.EndOfTurn))),
    )

    // CR 608.2h: X is the target creature's power as the spell resolves, not this spell's (fixed: "where X is its power" after a target)
    @Test
    fun whereXIsItsPowerInASpell() = card(
        name = "Blood Rage Surge",
        cost = "{2}{R}",
        type = "Instant",
        text = "Target creature gets +X/+0 until end of turn, where X is its power.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(target("creature")), n(0))), targets = listOf(slot("creature", creature))),
    )
}
