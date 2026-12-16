package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 13: counter, create-token, damage and destroy wordings. The invented names carry the oracle text of the real cards. */
class ThbChunk13CounterTokensDamageDestroyTest {
    private val targetsSelf = youCast(ObjectFilter.Targets(objects = Objects.Self))

    // CR 701.6a, 614.1a: the countered spell is exiled instead of going to the graveyard
    @Test
    fun denyTheDivine() = card(
        name = "Refuse the Holy", cost = "{2}{U}", type = "Instant",
        text = "Counter target creature or enchantment spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(or(creature, enchantment), spellFilter))),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile)))))),
    )

    @Test
    fun aphemia() = card(
        name = "Aphemia, the Din", cost = "{1}{B}", type = "Legendary Enchantment Creature — Harpy", pt = "2/1",
        text = """
            Flying
            At the beginning of your end step, you may exile an enchantment card from your graveyard. If you do, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            Step.Pay(cost(CostPart.Exile(CostObjects.Choose(enchantment, n(1)), from = Zone.Graveyard)), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(create(creatureToken("Zombie", listOf(Color.Black), 2, 2))))),
    )

    // CR 603.2: an opponent casting an instant or sorcery spell
    @Test
    fun arasta() = card(
        name = "Arasta of the Tangled Web", cost = "{2}{G}{G}", type = "Legendary Enchantment Creature — Spider", pt = "3/5",
        text = """
            Reach
            Whenever an opponent casts an instant or sorcery spell, create a 1/2 green Spider creature token with reach.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(on(EventPattern.Cast(or(instant, sorcery), PlayerFilter.Opponent)),
            create(creatureToken("Spider", listOf(Color.Green), 1, 2, listOf(Keyword.Reach)))),
    )

    // CR 700.4 (dies), 111.1
    @Test
    fun discordantPiper() = card(
        name = "Jarring Piper", cost = "{1}{B}", type = "Creature — Zombie Satyr", pt = "2/1",
        text = "When this creature dies, create a 0/1 white Goat creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(creatureToken("Goat", listOf(Color.White), 0, 1))),
    )

    // CR 111.1, 603.2 (heroic wording)
    @Test
    fun heroOfTheNyxborn() = card(
        name = "Hero of the Dawnborn", cost = "{1}{R}{W}", type = "Enchantment Creature — Human Soldier", pt = "2/2",
        text = """
            When this creature enters, create a 1/1 white Human Soldier creature token.
            Whenever you cast a spell that targets this creature, creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
        triggered(targetsSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // CR 111.4, 509.1b
    @Test
    fun heroesOfTheRevel() = card(
        name = "Heroes of the Feast", cost = "{4}{R}", type = "Creature — Satyr Soldier", pt = "4/4",
        text = """
            When this creature enters, create a 1/1 red Satyr creature token with "This token can't block."
            Whenever you cast a spell that targets this creature, creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Satyr", listOf(Color.Red), 1, 1, abilities = listOf(Ability.Static(
            listOf(Mechanic.CantBlock(ObjectFilter.Any)), affects = Affected.Objects(Objects.Self)))))),
        triggered(targetsSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    @Test
    fun nightmareShepherd() = card(
        name = "Dream Shepherd", cost = "{2}{B}{B}", type = "Enchantment Creature — Demon", pt = "4/4",
        text = """
            Flying
            Whenever another nontoken creature you control dies, you may exile it. If you do, create a token that's a copy of that creature, except it's 1/1 and it's a Nightmare in addition to its other types.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.ZoneChange(and(another, not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Pay(cost(CostPart.Exile(CostObjects.These(Objects.EventObject(EventRole.After)), from = Zone.Graveyard, postBind = "exiled")),
                payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.EventObject(EventRole.Before),
                listOf(CopyException.PowerToughness(1, 1), CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Nightmare")))))), n(1), Players.You))))),
    )

    @Test
    fun purphorosIntervention() = card(
        name = "Forge-God's Intercession", cost = "{X}{R}", type = "Sorcery",
        text = """
            Choose one —
            • Create an X/1 red Elemental creature token with trample and haste. Sacrifice it at the beginning of the next end step.
            • Forge-God's Intercession deals twice X damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(
                create(TokenSpec.Defined(FaceDefinition(name = "Elemental Token", colorIndicator = listOf(Color.Red), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Elemental")), power = PrintedNumber.X, toughness = PrintedNumber.Fixed(1), abilities = listOf(Keyword.Trample, Keyword.Haste)),
                    power = Value.Announced("X")), bind = "token"),
                doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                    Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("token"), by = Players.You)))))),
            ),
            mode(damage(Value.Times(Value.Announced("X"), 2), toObjects(target("permanent"))),
                targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
        ))),
    )

    @Test
    fun reverentHoplite() = card(
        name = "Devout Hoplite", cost = "{4}{W}", type = "Creature — Human Soldier", pt = "1/2",
        text = "When this creature enters, create a number of 1/1 white Human Soldier creature tokens equal to your devotion to white. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1), count = Value.Devotion(listOf(Color.White), Players.You))),
    )

    @Test
    fun firstIroanGames() = card(
        name = "The First Games of Iros", cost = "{2}{G}", type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after IV.)
            I — Create a 1/1 white Human Soldier creature token.
            II — Put three +1/+1 counters on target creature you control.
            III — If you control a creature with power 4 or greater, draw two cards.
            IV — Create a Gold token. (It's an artifact with "Sacrifice this token: Add one mana of any color.")
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
        chapter(2, counters(target("creature"), 3), targets = listOf(slot("creature", creatureYouControl))),
        chapter(3, ifThen(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1), draw(2))),
        chapter(4, create(TokenSpec.Predefined("Gold"))),
    )

    @Test
    fun carelessCelebrant() = card(
        name = "Rash Merrymaker", cost = "{1}{R}", type = "Creature — Satyr Shaman", pt = "2/1",
        text = "When this creature dies, it deals 2 damage to target creature or planeswalker an opponent controls.",
    ) parsesTo abilities(
        triggered(diesSelf, damage(2, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), opponents)))),
    )

    @Test
    fun stormsWrath() = card(
        name = "Tempest's Fury", cost = "{2}{R}{R}", type = "Sorcery",
        text = "Tempest's Fury deals 4 damage to each creature and each planeswalker.",
    ) parsesTo abilities(spell(damage(4, toObjects(Objects.Each(or(creature, ObjectFilter.Type(CardType.Planeswalker)))))))

    @Test
    fun tectonicGiant() = card(
        name = "Seismic Giant", cost = "{2}{R}{R}", type = "Creature — Elemental Giant", pt = "3/4",
        text = """
            Whenever this creature attacks or becomes the target of a spell an opponent controls, choose one —
            • This creature deals 3 damage to each opponent.
            • Exile the top two cards of your library. Choose one of them. Until the end of your next turn, you may play that card.
        """,
    ) parsesTo abilities(
        Ability.Triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)),
            EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), and(spellFilter, opponents)))), Instructions(modes = modes(
            mode(damage(3, eachOpponent)),
            mode(
                doing(Effect.Move(Objects.LibraryCards(of = Players.You, count = n(2), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                Step.Choose(Choice.Objects(filter = ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("exiled")), bind = "chosen", chooser = Players.You),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You)),
                    Affected.Objects(Objects.Bound("chosen")), Duration.UntilEndOfYourNextTurn)),
            ),
        ))),
    )

    @Test
    fun underworldFires() = card(
        name = "Hadal Fires", cost = "{1}{R}", type = "Sorcery",
        text = "Hadal Fires deals 1 damage to each creature and each planeswalker. If a permanent dealt damage this way would die this turn, exile it instead.",
    ) parsesTo abilities(
        spell(damage(1, toObjects(Objects.Each(or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(and(ObjectFilter.Is(Objects.Each(or(creature, ObjectFilter.Type(CardType.Planeswalker)))),
                    ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object)),
                    from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn))),
    )

    @Test
    fun irreverentRevelers() = card(
        name = "Insolent Revelers", cost = "{2}{R}", type = "Creature — Satyr", pt = "2/2",
        text = """
            When this creature enters, choose one —
            • Destroy target artifact.
            • This creature gains haste until end of turn.
        """,
    ) parsesTo abilities(
        modalEnters(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(gains(Objects.Self, Keyword.Haste)),
        ),
    )

    @Test
    fun returnToNature() = card(
        name = "Back to the Wild", cost = "{1}{G}", type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    @Test
    fun triumphantSurge() = card(
        name = "Glorious Surge", cost = "{3}{W}", type = "Instant",
        text = "Destroy target creature with power 4 or greater. You gain 3 life.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), gainLife(3),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )
}
