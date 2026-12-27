package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 16: draw, exchange control, gain abilities, life gain and loss, look, modify power and toughness. Invented names, the real cards' oracle text. */
class KhmChunk16DrawLifeLookTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val elfWarrior = creatureToken("Elf Warrior", listOf(Color.Green), 1, 1)
    private val humanWarrior = creatureToken("Human Warrior", listOf(Color.White), 1, 1)
    private fun addMana(text: String) = Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(text)!!)), Players.You))
    private fun lifeAbove(extra: Int): Condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast,
        Value.Sum(listOf(Value.StartingLife(Players.You), n(extra))))

    // CR 103.4 (starting life total), 119.3 (gain life), 121.1 (draw), 603.2 (end step trigger), 608.2c (otherwise)
    @Test
    fun cosmosElixir() = card(
        name = "Khm16 Life Urn", cost = "{4}", type = "Artifact",
        text = "At the beginning of your end step, draw a card if your life total is greater than your starting life total. Otherwise, you gain 2 life.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            ifThen(Condition.Compare(Value.LifeOf(Players.You), Comparison.Greater, Value.StartingLife(Players.You)), draw(1), otherwise = listOf(gainLife(2)))),
    )

    // CR 700.4 (dies), 111.1 (nontoken), 119.3 (lose life)
    @Test
    fun skemfarAvenger() = card(
        name = "Khm16 Kin Avenger", cost = "{1}{B}", type = "Creature — Elf Berserker", pt = "3/1",
        text = "Whenever another nontoken Elf or Berserker you control dies, you draw a card and you lose 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(another, or(sub("Elf"), sub("Berserker")), not(token), you), from = Zone.Battlefield, to = Zone.Graveyard)),
            draw(1), loseLife(1)),
    )

    // CR 601.2 (casting a spell), 603.2, 121.1; "from anywhere other than your hand"
    @Test
    fun vega() = card(
        name = "Khm16 Watcher Bird", cost = "{1}{W}{U}", type = "Legendary Creature — Bird Spirit", pt = "2/2",
        text = """
            Flying
            Whenever you cast a spell from anywhere other than your hand, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(not(ObjectFilter.And(listOf(ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))), draw(1)),
    )

    // CR 715.2b (chapters), 701.12 (exchange control), 608.2d (may), 205.2a (share a card type), 119.3
    @Test
    fun tricksterGodsHeist() = card(
        name = "Khm16 Trick Heist", cost = "{2}{U}{B}", type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — You may exchange control of two target creatures.
            II — You may exchange control of two target nonbasic, noncreature permanents that share a card type.
            III — Target player loses 3 life and you gain 3 life.
        """,
    ) parsesTo abilities(
        chapter(1, Step.May(listOf(doing(Effect.ExchangeControl(target("creature"), target("other creature")))), Players.You),
            targets = listOf(slot("creature", creature), TargetSlot("other creature", TargetKind.Objects(creature), min = n(1), max = n(1), distinctFrom = listOf("creature")))),
        chapter(2, Step.May(listOf(doing(Effect.ExchangeControl(target("permanent"), target("other permanent")))), Players.You),
            targets = listOf(
                slot("permanent", and(not(ObjectFilter.Super(Supertype.Basic)), not(creature), permanentFilter)),
                TargetSlot("other permanent", TargetKind.Objects(and(not(ObjectFilter.Super(Supertype.Basic)), not(creature), permanentFilter,
                    ObjectFilter.Shares(SharedQuality.CardType, target("permanent")))), min = n(1), max = n(1), distinctFrom = listOf("permanent")))),
        chapter(3, Step.Do(Effect.LoseLife(Players.Target("player"), n(3))), gainLife(3), targets = listOf(targetPlayer)),
    )

    // CR 113.3 (granting an ability), 605.1a (mana ability), 306.5 (loyalty), 606.4, 114.1 (emblem), 702.2 (deathtouch)
    @Test
    fun tyvarKell() = card(
        name = "Khm16 Elf Walker", cost = "{2}{G}{G}", type = "Legendary Planeswalker — Tyvar", loyalty = "3",
        text = """
            Elves you control have "{T}: Add {B}."
            [+1]: Put a +1/+1 counter on up to one target Elf. Untap it. It gains deathtouch until end of turn.
            [0]: Create a 1/1 green Elf Warrior creature token.
            [−6]: You get an emblem with "Whenever you cast an Elf spell, it gains haste until end of turn and you draw two cards."
        """,
    ) parsesTo abilities(
        static(Mechanic.GainAbilities(listOf(activated(cost(tap), addMana("{B}")))), affects = Objects.Each(and(sub("Elf"), you))),
        loyalty(1,
            Step.Do(Effect.PutCounters(target("Elf"), p1p1, n(1))),
            Step.Do(Effect.Untap(target("Elf"))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Deathtouch))), Affected.Objects(target("Elf")), Duration.EndOfTurn)),
            targets = listOf(slot("Elf", sub("Elf"), min = 0))),
        loyalty(0, create(elfWarrior)),
        loyalty(-6, emblem(
            triggered(youCast(sub("Elf")),
                Step.Do(Effect.SpellGets(Objects.EventObject(EventRole.Object), listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Duration.EndOfTurn)),
                draw(2)))),
    )

    // CR 119.3
    @Test
    fun revitalize() = card(
        name = "Khm16 Sudden Boon", cost = "{1}{W}", type = "Instant",
        text = """
            You gain 3 life.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gainLife(3), draw(1)),
    )

    // CR 603.2 (enters trigger), 119.3 (life equal to toughness), 103.4, 604.1 (static ability with a condition), 613.4c
    @Test
    fun righteousValkyrie() = card(
        name = "Khm16 Angel Cleric", cost = "{2}{W}", type = "Creature — Angel Cleric", pt = "2/4",
        text = """
            Flying
            Whenever another Angel or Cleric you control enters, you gain life equal to that creature's toughness.
            As long as you have at least 7 life more than your starting life total, creatures you control get +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(and(another, or(sub("Angel"), sub("Cleric")), you)),
            Step.Do(Effect.GainLife(Players.You, Value.Of(NumericProperty.Toughness, Objects.EventObject(EventRole.After), Combine.Single)))),
        static(Mechanic.ModifyPowerToughness(n(2), n(2)), affects = Objects.Each(creatureYouControl), condition = lifeAbove(7)),
    )

    // CR 603.2, 700.2 / 701.19 (look at the top cards), 603.2 (second spell each turn), 702.15 (lifelink)
    @Test
    fun firja() = card(
        name = "Khm16 Judge Angel", cost = "{2}{W}{B}{B}", type = "Legendary Creature — Angel Cleric", pt = "2/4",
        text = """
            Flying, lifelink
            Whenever you cast your second spell each turn, look at the top three cards of your library. Put one of them into your hand and the rest into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "picked", chooser = Players.You),
            move(Objects.Bound("picked"), Zone.Hand),
            move(Objects.Except(Objects.Bound("looked"), Objects.Bound("picked")), Zone.Graveyard)),
    )

    // CR 107.4h ({S} cost), 205.4g (snow), 701.20 (reveal), 608.2c
    @Test
    fun frostAugur() = card(
        name = "Khm16 Frost Seer", cost = "{U}", type = "Snow Creature — Human Wizard", pt = "1/2",
        text = "{S}, {T}: Look at the top card of your library. If it's a snow card, you may reveal it and put it into your hand. ({S} can be paid with one mana from a snow source.)",
    ) parsesTo abilities(
        activated(cost(mana("{S}"), tap),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), ObjectFilter.Super(Supertype.Snow)),
                Step.May(listOf(doing(Effect.Reveal(Objects.Bound("seen"))), move(Objects.Bound("seen"), Zone.Hand)), Players.You))),
    )

    // CR 205.3 (Tyvar is a planeswalker subtype), 401.4 (the rest on the bottom in a random order), 701.20
    @Test
    fun haraldKingOfSkemfar() = card(
        name = "Khm16 Elf King", cost = "{1}{B}{G}", type = "Legendary Creature — Elf Warrior", pt = "3/2",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature enters, look at the top five cards of your library. You may reveal an Elf, Warrior, or Tyvar card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(sub("Elf"), sub("Warrior"), sub("Tyvar")), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 603.2, 119.3, 119.4
    @Test
    fun doggedPursuit() = card(
        name = "Khm16 Drain Vow", cost = "{3}{B}", type = "Enchantment",
        text = "At the beginning of your end step, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 602.1 (activated ability), 118.12 / 602.2b (cost: exile a creature card from your own graveyard), 119.3
    @Test
    fun draggedRider() = card(
        name = "Khm16 Pale Rider", cost = "{5}{B}", type = "Creature — Spirit Knight", pt = "3/7",
        text = "{1}{B}, {T}, Exile a creature card from your graveyard: Target opponent loses 3 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}"), tap, CostPart.Exile(CostObjects.Choose(creature, count = n(1)), Zone.Graveyard)),
            Step.Do(Effect.LoseLife(Players.Target("opponent"), n(3))), targets = listOf(targetOpponent)),
    )

    // CR 613.4c (power/toughness modifying effects), 605.1a ({T}: Add {G}{G}{G})
    @Test
    fun canopyTactician() = card(
        name = "Khm16 Elf Captain", cost = "{3}{G}", type = "Creature — Elf Warrior", pt = "3/3",
        text = """
            Other Elves you control get +1/+1.
            {T}: Add {G}{G}{G}.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(n(1), n(1)), affects = Objects.Each(and(another, sub("Elf"), you))),
        activated(cost(tap), addMana("{G}{G}{G}")),
    )

    // CR 712 (modal double-faced), 205.2a (choose a creature type), 106.6 (spend this mana only to cast ...), 613.4c
    @Test
    fun kolvoriGodOfKinship() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Khm16 Kin God", cost = "{2}{G}{G}", type = "Legendary Creature — God", pt = "2/4",
            text = """
                As long as you control three or more legendary creatures, this creature gets +4/+2 and has vigilance.
                {1}{G}, {T}: Look at the top six cards of your library. You may reveal a legendary creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            """,
        ) to abilities(
            static(Mechanic.ModifyPowerToughness(n(4), n(2)), Mechanic.GainAbilities(listOf(Keyword.Vigilance)),
                condition = Condition.Exists(and(legendary, creature, you), atLeast = 3)),
            activated(cost(mana("{1}{G}"), tap),
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "seen")),
                Step.Choose(Choice.Objects(and(legendary, creature), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
                doing(Effect.Reveal(Objects.Bound("chosen"))),
                move(Objects.Bound("chosen"), Zone.Hand),
                Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        ),
        card(
            name = "Khm16 Kin Crest", cost = "{1}{G}", type = "Legendary Artifact",
            text = """
                As this artifact enters, choose a creature type.
                {T}: Add {G}. Spend this mana only to cast a creature spell of the chosen type or a legendary creature spell.
            """,
        ) to abilities(
            static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", chooser = Players.You, remember = true)))))),
            activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!),
                restriction = and(spellFilter, or(and(creature, spellFilter, ObjectFilter.Sub(SubtypeRef.Remembered("type"))), and(legendary, creature))),
                words = listOf("Spend this mana only to cast a creature spell of the chosen type or a legendary creature spell.")), Players.You))),
        ),
    )

    // CR 613.4c, 603.2, 111.2 (token)
    @Test
    fun majaBretagardProtector() = card(
        name = "Khm16 Banner Bearer", cost = "{2}{G}{W}{W}", type = "Legendary Creature — Human Warrior", pt = "2/3",
        text = """
            Other creatures you control get +1/+1.
            Landfall — Whenever a land you control enters, create a 1/1 white Human Warrior creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(n(1), n(1)), affects = Objects.Each(and(another, creature, you))),
        triggered(landfall, create(humanWarrior), abilityWord = "Landfall"),
    )
}
