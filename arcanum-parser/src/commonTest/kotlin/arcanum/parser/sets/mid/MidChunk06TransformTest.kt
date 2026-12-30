package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.manaCost
import arcanum.parser.sets.lci.addOne
import kotlin.test.Test

/** MID chunk 06: transforming double-faced cards (CR 701.27, 712). Invented names, the real cards' oracle text. */
class MidChunk06TransformTest {
    private val soul = CounterKind.Named("soul")
    private val ember = CounterKind.Named("ember")
    private val decayedZombie = creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))
    private val human = creatureToken("Human", listOf(Color.White), 1, 1)

    /** "the number of creature cards exiled with this creature" (CR 607.2a: the cards it exiled that are still in exile) */
    private val exiledCreatures = Value.Count(Objects.Where(Objects.Remembered("exiled"), and(creature, inZone(Zone.Exile))))

    private fun removeAll(kind: CounterKind) =
        doing(Effect.RemoveCounters(Objects.Self, kind, Value.Of(NumericProperty.Counters(kind), Objects.Self, Combine.Single)))

    // CR 701.27a, 701.21a (sacrifice as a cost), 122.1, 608.2c ("Then if" counts the counter just put), 701.26 (untap it after it transforms), 602.5d
    // (sorcery timing); the back face's exile is remembered (607.2a), its X counted as it resolves (CR 107.3), "phases out" is 702.26b
    // CR 107.3i, 608.2h: one X, found once: it is named before the first instruction with it
    @Test
    fun hollowCellar() = cardFaces(Layout.Transform,
        card(
            name = "Hollow Cellar",
            cost = null,
            type = "Land",
            text = """
                {T}: Add {C}.
                {1}, {T}, Sacrifice a creature: Put a soul counter on this land. Then if there are three or more soul counters on it, remove those counters, transform it, then untap it. Activate only as a sorcery.
            """,
        ) to abilities(
            addOne("{C}"),
            activated(cost(mana("{1}"), tap, sacrificeA(creature)), counters(Objects.Self, 1, soul),
                ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(soul, atLeast = 3)), removeAll(soul), transformSelf, untapIt(Objects.Self)),
                rules = asSorcery),
        ),
        card(
            name = "Creeping Warren",
            cost = null,
            type = "Artifact Creature — Horror Construct",
            text = """
                Whenever this creature attacks, you may exile a creature card from your graveyard. If you do, each opponent loses X life and you gain X life, where X is the number of creature cards exiled with this creature.
                {4}: This creature phases out.
            """,
            pt = "3/7",
        ) to abilities(
            triggered(attacksSelf,
                Step.Pay(Cost(listOf(CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard, remember = "exiled"))), payer = Players.You, bind = "paid"),
                Step.If(Condition.Did("paid"), then = listOf(
                    Step.BindValue(exiledCreatures, "X"),
                    doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), Value.Bound("X"))),
                    doing(Effect.GainLife(Players.You, Value.Bound("X")))))),
            activated(manaCost("{4}"), doing(Effect.PhaseOut(Objects.Self))),
        ),
    )

    // CR 603.4 (intervening "if": checked on trigger and on resolution), 608.2d (the may-pay), 701.27a, 603.10a, 205.3
    @Test
    fun maldricFallenBishop() = cardFaces(Layout.Transform,
        card(
            name = "Maldric, Fallen Bishop",
            cost = "{2}{B}",
            type = "Legendary Creature — Human Cleric",
            text = """
                Whenever Maldric enters or another nontoken Human you control dies, you lose 1 life and create a 1/1 white Human creature token.
                {2}: Target Human you control gains lifelink until end of turn.
                At the beginning of your end step, if you have exactly 13 life, you may pay {4}{B}{B}. If you do, transform Maldric.
            """,
            pt = "2/3",
        ) to abilities(
            triggered(Trigger.On(listOf(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                EventPattern.ZoneChange(and(another, not(token), sub("Human"), you), from = Zone.Battlefield, to = Zone.Graveyard))),
                loseLife(1), create(human)),
            activated(manaCost("{2}"), gains(target("Human"), Keyword.Lifelink), targets = listOf(slot("Human", and(sub("Human"), you)))),
            triggered(yourEndStep,
                Step.Pay(manaCost("{4}{B}{B}"), payer = Players.You, bind = "paid"),
                Step.If(Condition.Did("paid"), then = listOf(transformSelf)),
                interveningIf = Condition.Compare(Value.LifeOf(Players.You), Comparison.Equal, n(13))),
        ),
        card(
            name = "Vorthendal, the Corrupter",
            cost = null,
            type = "Legendary Creature — Demon",
            text = """
                Flying, trample, lifelink
                Sacrifice another creature: Draw a card.
            """,
            pt = "6/6",
            colorIndicator = "B",
        ) to abilities(
            Keyword.Flying, Keyword.Trample, Keyword.Lifelink,
            activated(cost(sacrificeA(and(another, creature))), draw(1)),
        ),
    )

    // CR 613.1f, 613.4b (layers 6 and 7b: it keeps no abilities and is 3/3 whatever else changes it), 111.1, 701.27a
    @Test
    fun puppetWright() = cardFaces(Layout.Transform,
        card(
            name = "Puppet Wright",
            cost = "{2}{U}",
            type = "Creature — Human Wizard",
            text = """
                Whenever you cast an instant or sorcery spell, create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
                At the beginning of your upkeep, if you control three or more creature tokens, you may transform this creature.
            """,
            pt = "2/3",
        ) to abilities(
            triggered(youCast(or(instant, sorcery)), create(decayedZombie)),
            triggered(yourUpkeep, Step.May(listOf(transformSelf), Players.You), interveningIf = Condition.Exists(and(creature, token, you), atLeast = 3)),
        ),
        card(
            name = "Puppet Works",
            cost = null,
            type = "Artifact",
            text = """
                Creature tokens you control lose all abilities and have base power and toughness 3/3.
                At the beginning of your upkeep, you may transform this artifact.
            """,
            colorIndicator = "U",
        ) to abilities(
            static(Mechanic.LoseAbilities(), Mechanic.SetPowerToughness(n(3), n(3)), affects = Objects.Each(and(creature, token, you))),
            triggered(yourUpkeep, Step.May(listOf(transformSelf), Players.You)),
        ),
    )

    // CR 601.2h (mana spent to cast it, as it was cast), 122.1, 608.2c, 701.27a; the other face's trigger is an ordinary one
    @Test
    fun cindershellEgg() = cardFaces(Layout.Transform,
        card(
            name = "Cindershell Egg",
            cost = "{1}{R}",
            type = "Creature — Dragon Egg",
            text = """
                Defender
                Whenever you cast an instant or sorcery spell, put a number of ember counters on this creature equal to the amount of mana spent to cast that spell. Then if this creature has seven or more ember counters on it, remove them and transform this creature.
            """,
            pt = "0/4",
        ) to abilities(
            Keyword.Defender,
            triggered(youCast(or(instant, sorcery)),
                counters(Objects.Self, Value.ManaSpent(of = Objects.EventObject(EventRole.Object)), ember),
                ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(ember, atLeast = 7)), removeAll(ember), transformSelf)),
        ),
        card(
            name = "Cindershell Dragon",
            cost = null,
            type = "Creature — Dragon",
            text = """
                Flying
                Whenever you cast an instant or sorcery spell, this creature deals 2 damage to any target.
            """,
            pt = "4/4",
            colorIndicator = "R",
        ) to abilities(
            Keyword.Flying,
            triggered(youCast(or(instant, sorcery)), damage(2, toAny), targets = listOf(anyTarget)),
        ),
    )

    private val flame = CounterKind.Named("flame")
    private val spellDealsDamage = on(EventPattern.Damage(and(spellFilter, you), RecipientFilter(), per = DamageOccurrence.Source))
    private val anyColorMana = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))

    // CR 701.27a, 603.10a (a creature that died is looked back at), 508.4 (returned tapped and attacking: it was never declared as an attacker), 400.7
    @Test
    fun grievingSurvivor() = cardFaces(Layout.Transform,
        card(
            name = "Grieving Survivor",
            cost = "{2}{W}",
            type = "Creature — Human Peasant",
            text = "When another creature you control dies, transform this creature.",
            pt = "2/1",
        ) to abilities(
            triggered(dies(and(another, creature, you)), transformSelf),
        ),
        card(
            name = "Vengeful Defender",
            cost = null,
            type = "Creature — Human Soldier",
            text = "Whenever this creature attacks, return target creature card with mana value 2 or less from your graveyard to the battlefield tapped and attacking.",
            pt = "3/2",
            colorIndicator = "W",
        ) to abilities(
            triggered(attacksSelf,
                Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen))),
                targets = listOf(slot("card", and(creature, manaValue(Comparison.AtMost, 2), ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
        ),
    )

    // CR 701.20a, 701.20e, 701.27a
    @Test
    fun scryerOfSecrets() = cardFaces(Layout.Transform,
        card(
            name = "Scryer of Secrets",
            cost = "{U}",
            type = "Creature — Human Wizard",
            text = "At the beginning of your upkeep, look at the top card of your library. You may reveal that card. If an instant or sorcery card is revealed this way, transform this creature.",
            pt = "1/1",
        ) to abilities(
            triggered(yourUpkeep,
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You)),
                Step.May(listOf(doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed"))), Players.You),
                Step.If(Condition.ObjectMatches(Objects.Bound("revealed"), or(instant, sorcery)), then = listOf(transformSelf))),
        ),
        card(
            name = "Winged Aberration",
            cost = null,
            type = "Creature — Human Insect",
            text = "Flying",
            pt = "3/2",
            colorIndicator = "U",
        ) to abilities(Keyword.Flying),
    )

    // CR 701.27a, 602.5d (once each turn), 701.21a (a sacrifice is of a permanent you control: "another creature" is one of yours; the engine's sacrifice
    // cost offers only those), 608.2c (draw, then transform)
    @Test
    fun eagerAwakener() = cardFaces(Layout.Transform,
        card(
            name = "Eager Awakener",
            cost = "{B}",
            type = "Creature — Human Wizard",
            text = "{2}{B}, Sacrifice another creature: Draw a card, then transform this creature. Activate only once each turn.",
            pt = "1/1",
        ) to abilities(
            activated(cost(mana("{2}{B}"), sacrificeA(and(another, creature))), draw(1), transformSelf,
                rules = ActivationRules(Timing.Any, PlayerFilter.You, perTurn = 1)),
        ),
        card(
            name = "Awoken Fiend",
            cost = null,
            type = "Creature — Demon",
            text = "",
            pt = "4/4",
            colorIndicator = "B",
        ) to abilities(),
    )

    // CR 120.1, 700.4 (a spell deals damage), 701.27a, 122.1, 118.12 (removing a counter as a cost)
    @Test
    fun spellFlameChanneler() = cardFaces(Layout.Transform,
        card(
            name = "Spell Flame Channeler",
            cost = "{1}{R}",
            type = "Creature — Human Wizard",
            text = "When a spell you control deals damage, transform this creature.",
            pt = "2/2",
        ) to abilities(
            triggered(spellDealsDamage, transformSelf),
        ),
        card(
            name = "Flame Embodied",
            cost = null,
            type = "Creature — Elemental Wizard",
            text = """
                Whenever a spell you control deals damage, put a flame counter on this creature.
                {1}, Remove a flame counter from this creature: Exile the top card of your library. You may play that card this turn.
            """,
            pt = "3/3",
            colorIndicator = "R",
        ) to abilities(
            triggered(spellDealsDamage, counters(Objects.Self, 1, flame)),
            activated(cost(mana("{1}"), CostPart.RemoveCounters(flame, n(1), CostObjects.Self)),
                move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
                untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You))),
        ),
    )

    // CR 701.27a (a transformed permanent stays the same object: it stays tapped), 602.5d, 115.1 (targets chosen as the ability is put on the stack)
    @Test
    fun mysteriousVolume() = cardFaces(Layout.Transform,
        card(
            name = "Mysterious Volume",
            cost = "{2}{U}",
            type = "Artifact — Book",
            text = "{2}, {T}: Draw a card. Transform this artifact.",
        ) to abilities(
            activated(cost(mana("{2}"), tap), draw(1), transformSelf),
        ),
        card(
            name = "Chilling Chapter",
            cost = null,
            type = "Artifact — Book",
            text = "{1}, {T}: Tap target nonland permanent. Transform this artifact.",
            colorIndicator = "U",
        ) to abilities(
            activated(cost(mana("{1}"), tap), tapIt(target("permanent")), transformSelf, targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        ),
    )

    // CR 701.27a, 613.1f (a granted ability while the back face is on the battlefield), 605.1a
    @Test
    fun mysticIdol() = cardFaces(Layout.Transform,
        card(
            name = "Mystic Idol",
            cost = "{2}",
            type = "Artifact",
            text = """
                {1}, {T}: Add one mana of any color.
                {5}, {T}: Transform this artifact.
            """,
        ) to abilities(
            activated(cost(mana("{1}"), tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
            activated(cost(mana("{5}"), tap), transformSelf),
        ),
        card(
            name = "Mystic Colossus",
            cost = null,
            type = "Artifact Creature — Construct",
            text = "Lands you control have \"{T}: Add one mana of any color.\"",
            pt = "5/6",
        ) to abilities(
            static(Mechanic.GainAbilities(listOf(anyColorMana)), affects = Objects.Each(and(land, you))),
        ),
    )
}
