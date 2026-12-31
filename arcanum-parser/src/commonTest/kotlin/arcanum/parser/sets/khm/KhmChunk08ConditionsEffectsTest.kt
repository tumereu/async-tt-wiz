package arcanum.parser.sets.khm

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 08: unread conditions and effects (replacements, redirection, mana riders, cast conditions). Invented names, the real cards'
 * oracle text. */
class KhmChunk08ConditionsEffectsTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val ice = CounterKind.Named("ice")
    private val snow = ObjectFilter.Super(Supertype.Snow)
    private val thatSpell = Objects.EventObject(EventRole.Object)
    private val permanentYouControl = and(permanentFilter, you)
    private fun addMana(text: String, restriction: ObjectFilter? = null, times: Value? = null) =
        doing(Effect.AddMana(ManaProduction(if (times == null) ManaKind.Fixed(ManaCost.parse(text)!!) else ManaKind.Fixed(ManaCost.parse(text)!!, times = times),
            restriction = restriction), Players.You))

    // CR 614.1a (a replacement that doubles damage), CR 609.7 (a source of damage: any object of that subtype you control)
    @Test
    fun cataclysmCarrier() = card(
        name = "Cataclysm Carrier",
        cost = "{2}{R}{R}",
        type = "Creature — Giant Berserker",
        pt = "3/4",
        text = "If a Giant source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Damage(and(sub("Giant"), you), RecipientFilter(objects = permanentFilter, players = PlayerFilter.Any)),
            modify = listOf(Modification.MultiplyAmount(2)))),
    )

    // CR 614.1a, 700.4 (dies: from the battlefield to a graveyard), CR 122.6 (the card enters exile with the counter); CR 601.2a (cast from
    // exile with permission), CR 609.4b (snow mana spent as though any colour), CR 106.3
    @Test
    fun rimeboundGravecaller() = card(
        name = "Rimebound Gravecaller",
        cost = "{3}{B}",
        type = "Snow Creature — Zombie Cleric",
        pt = "4/4",
        text = """
            If a nontoken creature an opponent controls would die, exile that card with an ice counter on it instead.
            You may cast spells from among cards in exile your opponents own with ice counters on them, and you may spend mana from snow sources as though it were mana of any color to cast those spells.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(not(token), creature, opponents), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile, counters = listOf(CountersToPut(ice, n(1)))))))),
        static(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, snowAsAnyColor = true),
            affects = Objects.Each(and(inZone(Zone.Exile), ObjectFilter.OwnedBy(PlayerFilter.Opponent), ObjectFilter.HasCounter(ice, 1)))),
    )

    // CR 614.1a (counters a player would put, permanents and players alike), CR 107.1a (half, rounded down), CR 616.1 (with both, the affected
    // object's controller or the player orders them)
    @Test
    fun vorvexLopsidedRaider() = card(
        name = "Vorvex, Lopsided Raider",
        cost = "{4}{G}{G}",
        type = "Legendary Creature — Phyrexian Praetor",
        pt = "6/6",
        text = """
            Trample, haste
            If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.
            If an opponent would put one or more counters on a permanent or player, they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        static(Mechanic.Replacement(EventPattern.CountersPut(permanentFilter, causedBy = you), modify = listOf(Modification.MultiplyAmount(2))),
            Mechanic.Replacement(EventPattern.PlayerCountersPut(PlayerFilter.Any, causedBy = you), modify = listOf(Modification.MultiplyAmount(2)))),
        static(Mechanic.Replacement(EventPattern.CountersPut(permanentFilter, causedBy = opponents), modify = listOf(Modification.DivideAmount(2))),
            Mechanic.Replacement(EventPattern.PlayerCountersPut(PlayerFilter.Any, causedBy = opponents), modify = listOf(Modification.DivideAmount(2)))),
    )

    // CR 715.2b (chapter abilities); CR 614.1a, 614.9 (a redirection until your next turn; which creatures are yours is checked as damage would
    // be dealt, CR 611.2c); CR 205.1b (subtypes in addition to its other types, for as long as it stays, CR 611.2a), CR 122.1b (a flying counter)
    @Test
    fun climbOfTheValiant() = card(
        name = "Climb of the Valiant",
        cost = "{1}{W}{B}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I, II — Choose a creature you control. Until your next turn, all damage that would be dealt to creatures you control is dealt to that creature instead.
            III — Return target creature card from your graveyard to the battlefield with a flying counter on it. That creature is an Angel Warrior in addition to its other types.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2),
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = creatureYouControl)),
                modify = listOf(Modification.ChangeRecipient(Recipients(objects = Objects.Bound("chosen")))))), null, Duration.UntilYourNextTurn))),
        chapter(3,
            doing(Effect.Move(target("card"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(CounterKind.Keyword(Keyword.Flying), n(1))),
                entersAs = listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Angel")), SubtypeRef.Literal(Subtype("Warrior")))))))),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 613.1b (control until end of turn), CR 701.26b (untap); CR 613.1f (a granted triggered ability), CR 301.5 ("Equipment attached to it":
    // to this creature), CR 115.1 (its target chosen as it triggers)
    @Test
    fun fettersOfBetrayal() = card(
        name = "Fetters of Betrayal",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. Until end of turn, it gains haste and \"Whenever this creature deals damage, destroy target Equipment attached to it.\"",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste, triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(),
                per = arcanum.api.DamageOccurrence.Source)), destroy(target("Equipment")), targets = listOf(slot("Equipment", and(equipment, ObjectFilter.Attached(to = Objects.Self)))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 614.1c (enters tapped), CR 605.1a (mana abilities); CR 613.1f (lands you control gain a mana ability while you control six or more
    // lands, CR 611.3a); CR 701.23 (search for any number of God cards)
    @Test
    fun theRootspire() = card(
        name = "The Rootspire",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            As long as you control six or more lands, lands you control have "{T}: Add one mana of any color."
            {W}{W}{U}{U}{B}{B}{R}{R}{G}{G}, {T}, Sacrifice this land: Search your library for any number of God cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{G}")),
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))), affects = Objects.Each(and(land, you)),
            condition = Condition.Exists(and(land, you), atLeast = 6)),
        activated(cost(mana("{W}{W}{U}{U}{B}{B}{R}{R}{G}{G}"), tap, sacrificeSelf),
            Step.Do(Effect.Search(Players.You, sub("God"), max = Value.Count(Objects.Each(and(sub("God"), inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 603.10a (dies: "if it was a creature" as it last existed), CR 400.7 (the card returned); CR 205.1a (an Aura enchantment only), CR 303.4f
    // (attached as it enters to a Forest you control; none: it stays), CR 613.1f (the quoted abilities the enchanted Forest has)
    @Test
    fun elderbarkTroll() = card(
        name = "Elderbark Troll",
        cost = "{G}{G}{G}",
        type = "Creature — Troll Warrior",
        pt = "4/4",
        text = """
            Trample
            When Elderbark Troll dies, if it was a creature, return it to the battlefield. It's an Aura enchantment with enchant Forest you control and "Enchanted Forest has '{T}: Add {G}{G}' and '{1}, {T}, Sacrifice this land: Create a tapped 4/4 green Troll Warrior creature token with trample.'"
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(diesSelf,
            doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, entersAs = listOf(
                Mechanic.SetTypes(add = listOf(CardType.Enchantment), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Aura"))), replaceTypes = true, replaceSubtypes = true),
                Mechanic.GainAbilities(listOf(enchant(and(sub("Forest"), you)), static(has(
                    activated(cost(tap), addMana("{G}{G}")),
                    activated(cost(mana("{1}"), tap, sacrificeSelf), Step.Do(Effect.CreateToken(creatureToken("Troll Warrior", listOf(arcanum.api.Color.Green), 4, 4,
                        listOf(Keyword.Trample)), n(1), Players.You, tapped = true))),
                ), affects = enchanted))))))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), creature)),
    )

    // CR 120.3 (damage), CR 106.3 / 107.4h (mana from snow sources spent to cast it), CR 106.4 (kept until end of turn)
    @Test
    fun permafrostVent() = card(
        name = "Permafrost Vent",
        cost = "{1}{R}{R}",
        type = "Snow Sorcery",
        text = "Permafrost Vent deals 4 damage to target creature or planeswalker. Add {C} for each {S} spent to cast this spell. Until end of turn, you don't lose this mana as steps and phases end. ({S} is mana from a snow source.)",
    ) parsesTo abilities(
        spell(
            damage(4, toObjects(target("permanent"))),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!, times = Value.ManaSpent(of = Objects.Self, source = snow)),
                keptUntil = Duration.EndOfTurn), Players.You)),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))),
        ),
    )

    // CR 205.1b (Vehicles become artifact creatures until end of turn); CR 701.3 (attach any number of Equipment you control to the chosen Dwarf,
    // none included)
    @Test
    fun gearedAndGuarded() = card(
        name = "Geared and Guarded",
        cost = "{1}{W}",
        type = "Instant",
        text = "Vehicles you control become artifact creatures until end of turn. Choose a Dwarf you control. Attach any number of Equipment you control to it.",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(and(sub("Vehicle"), you)), Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature))),
            Step.Choose(Choice.Objects(and(sub("Dwarf"), you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            Step.Choose(Choice.Objects(and(equipment, you, ObjectFilter.AttachableTo(Objects.Bound("chosen"))), n(0), null), bind = "equipment", chooser = Players.You),
            doing(Effect.Attach(Objects.Bound("equipment"), Recipients(objects = Objects.Bound("chosen")))),
        ),
    )

    // CR 509.1b (a creature that can't block alone)
    @Test
    fun timidBrute() = card(
        name = "Timid Brute",
        cost = "{3}{R}",
        type = "Creature — Giant Coward",
        pt = "4/4",
        text = "This creature can't block alone.",
    ) parsesTo abilities(
        static(Mechanic.CantBlockAlone),
    )

    // CR 603.4 (an intervening if), CR 105.2 / 106.3 / 107.4h (snow mana of one of that spell's colours), CR 614.1c (enters with a counter)
    @Test
    fun hoarfrostRider() = card(
        name = "Hoarfrost Rider",
        cost = "{2}{G}",
        type = "Snow Creature — Elf Warrior",
        pt = "3/2",
        text = "Whenever you cast a creature spell, if {S} of any of that spell's colors was spent to cast it, that creature enters with an additional +1/+1 counter on it. ({S} is mana from a snow source.)",
    ) parsesTo abilities(
        triggered(youCast(creature),
            doing(Effect.SpellGets(thatSpell, listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))))),
            interveningIf = Condition.Compare(Value.ManaSpent(of = thatSpell, source = snow, colorsOf = thatSpell), Comparison.Greater, n(0))),
    )

    // CR 603.4 (an intervening if), CR 400.7d / 601.2i (the second spell you cast this turn: the spell it was), CR 122.1
    @Test
    fun runewordAcolyte() = card(
        name = "Runeword Acolyte",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            Vigilance
            When this creature enters, if it was the second spell you cast this turn, put a +1/+1 counter on target creature.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creature)),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.NthSpellThisTurn(ObjectFilter.Any, 2))),
    )

    // CR 603.4 (an intervening if: cast from your hand, CR 601.2a), CR 400.3 (to their owners' hands)
    @Test
    fun galecallerGiant() = card(
        name = "Galecaller Giant",
        cost = "{5}{U}{U}",
        type = "Creature — Giant Wizard",
        pt = "7/7",
        text = "When this creature enters, if you cast it from your hand, return all permanents to their owners' hands except for Giants, Wizards, and lands.",
    ) parsesTo abilities(
        triggered(entersSelf,
            move(Objects.Each(and(permanentFilter, not(or(sub("Giant"), sub("Wizard"), land)))), Zone.Hand),
            interveningIf = Condition.CastFrom(Zone.Hand, Objects.Self, by = PlayerFilter.You, owner = PlayerFilter.You)),
    )

    // CR 106.6 (a restriction on spending), CR 702.143a / 116.2h (foretelling's special action)
    @Test
    fun fjordHerald() = card(
        name = "Fjord Herald",
        cost = "{1}{U}",
        type = "Creature — Zombie Wizard",
        pt = "1/3",
        text = "{T}: Add {U}. Spend this mana only to foretell a card from your hand or cast an instant or sorcery spell.",
    ) parsesTo abilities(
        activated(cost(tap), addMana("{U}", restriction = or(ObjectFilter.AbilityOf(keyword = Keyword.Foretell.Kind), and(spellFilter, or(instant, sorcery))))),
    )

    // CR 712 (modal double-faced); CR 614.1c (enters tapped), CR 601.2f (costs more: noncreature spells with mana value 4 or greater); CR 615.1a,
    // 615.7 (prevent 1 of each such damage); CR 115.10 / 603.2 (you or another permanent you control becomes a target), CR 118.12 (unless paid)
    @Test
    fun valdisGodOfTheDeserving() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Valdis, God of the Deserving",
            cost = "{2}{W}",
            type = "Legendary Creature — God",
            pt = "2/3",
            text = """
                Flying, vigilance
                Snow lands your opponents control enter tapped.
                Noncreature spells your opponents cast with mana value 4 or greater cost {2} more to cast.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.Vigilance,
            static(Mechanic.Replacement(EventPattern.ZoneChange(and(snow, land, opponents), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
            static(Mechanic.CostChange(and(not(creature), spellFilter, manaValue(Comparison.AtLeast, 4), opponents),
                arcanum.api.CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        ),
        card(
            name = "Skjoldra, Warden's Bulwark",
            cost = "{3}{W}",
            type = "Legendary Artifact",
            text = """
                If a source an opponent controls would deal damage to you or a permanent you control, prevent 1 of that damage.
                Whenever you or another permanent you control becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
            """,
        ) to abilities(
            static(Mechanic.Prevention(EventPattern.Damage(opponents, RecipientFilter(objects = permanentYouControl, players = PlayerFilter.You)), each = n(1))),
            triggered(on(EventPattern.BecomesTarget(and(another, permanentYouControl), by = opponents, players = PlayerFilter.You)),
                Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{1}")!!))), payer = Players.ControllerOf(Objects.EventObject(EventRole.Source)), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(Objects.EventObject(EventRole.Source))))),
        ),
    )
}
