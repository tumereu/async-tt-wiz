package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 10: life lost this turn as an amount, an artifact animated for as long as this stays tapped, a reduction of coloured mana
 * only, playing a card from outside the game, returning every card exiled with this, targets with different mana values, room abilities
 * triggering twice, a count of the others for each affected creature, tapping this and a target that each stay tapped through their own
 * controller's untap step, "blocks it" in an attack trigger, a target without any of several keywords, and ability words. The test
 * cards are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk10PermissionsTapsAndRoomsTest {
    private val endStep = stepBegins(TurnStep.End, PlayerFilter.You)
    private val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)
    private val dies = EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard)
    private val creatureDiedThisTurn = Condition.HappenedThisTurn(dies, atLeast = 1, measure = Measure.Events)
    private val classReminder = "(Gain the next level as a sorcery to add its ability.)"

    // CR 603.4 (an intervening if), 119.3 (life lost counted as an amount); afr fixes: CR 601.2h, 602.2b (the cost exiles this and one
    // artifact of each name together), 111.3, 707.2 (the named legendary token also has the exiled cards' triggered abilities)
    @Test
    fun tomeOfGrimShadows() = card(
        name = "Tome of Grim Shadows",
        cost = "{B}{B}{B}",
        type = "Legendary Artifact — Book",
        text = """
            At the beginning of your end step, if you lost 2 or more life this turn, create a 2/2 black Zombie creature token.
            {T}, Exile Tome of Grim Shadows and artifacts you control named Orb of Malgrath and Claw of Malgrath: Create Malgrath, a legendary 8/8 black Zombie God creature token with indestructible and all triggered abilities of the exiled cards.
        """,
    ) parsesTo abilities(
        triggered(endStep, create(zombie),
            interveningIf = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.You), atLeast = 2, measure = Measure.Amount)),
        activated(cost(tap, arcanum.api.CostPart.Exile(arcanum.api.CostObjects.Self, Zone.Battlefield, remember = "exiled"),
            *listOf("Orb of Malgrath", "Claw of Malgrath").map { name ->
                // CR 118.1, 608.2f: one instruction, so all three are exiled at once
                arcanum.api.CostPart.Exile(arcanum.api.CostObjects.Choose(and(artifact, you, ObjectFilter.Named(name)), n(1)), Zone.Battlefield,
                    remember = "exiled", together = true)
            }.toTypedArray()),
            create(arcanum.api.TokenSpec.Defined(creatureToken("Zombie God", listOf(Color.Black), 8, 8, listOf(Keyword.Indestructible),
                name = "Malgrath").face.copy(supertypes = listOf(arcanum.api.Supertype.Legendary)), triggeredAbilitiesOf = Objects.Bound("exiled")))),
    )

    // CR 502.3 (choosing not to untap), 611.2b (for as long as it remains tapped), 205.1b (an artifact creature keeps its types), 115.3
    // (another target)
    @Test
    fun theIronwoodRod() = card(
        name = "The Ironwood Rod",
        cost = "{U}",
        type = "Legendary Artifact",
        text = """
            You may choose not to untap The Ironwood Rod during your untap step.
            Animate Walking Statue — {1}{U}, {T}: Another target nontoken artifact you control becomes a 4/4 artifact creature for as long as The Ironwood Rod remains tapped. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        static(Mechanic.MayChooseNotToUntap),
        activated(cost(mana("{1}{U}"), tap),
            doing(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature)), Mechanic.SetPowerToughness(n(4), n(4))),
                Affected.Objects(target("artifact")), Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, tapped)))),
            targets = listOf(slot("artifact", and(another, not(token), artifact, you))), rules = asSorcery, abilityWord = "Animate Walking Statue"),
    )

    // CR 717 (a Class), 614.1c (enters with a counter), 601.2f (a cost reduction) with no generic mana for a missing colour (unlike
    // CR 118.7b, c), 603.2 (a cast trigger), 601.2a / 305.1 (playing the exiled cards this turn)
    @Test
    fun minstrelClass() = card(
        name = "Minstrel Class",
        cost = "{R}{G}",
        type = "Enchantment — Class",
        text = """
            $classReminder
            Legendary creatures you control enter with an additional +1/+1 counter on them.
            {R}{G}: Level 2
            Legendary spells you cast cost {R}{G} less to cast. This effect reduces only the amount of colored mana you pay.
            {3}{R}{G}: Level 3
            Whenever you cast a legendary spell, exile the top two cards of your library. You may play them this turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(legendary, creature, you), to = Zone.Battlefield),
            modify = listOf(arcanum.api.Modification.EntersWithCounters(p1p1, n(1))))),
        classLevel("{R}{G}", 2, static(Mechanic.CostChange(and(legendary, spellFilter, you), CostChange.Less(ManaCost.parse("{R}{G}")!!, n(1)),
            coloredOnly = true))),
        classLevel("{3}{R}{G}", 3, triggered(youCast(legendary),
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(2), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)))),
    )

    // CR 400.11a (outside the game), 305.2 (a land played this way is the land play); one card (CR 611.2a)
    @Test
    fun wishUponAStar() = card(
        name = "Wish Upon a Star",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "You may play a card you own from outside the game this turn.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Outside, PlayKind.Play, holder = PlayerFilter.You, total = 1)),
            Affected.Objects(Objects.Each(and(cardFilter, inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)))), Duration.EndOfTurn))),
    )

    // CR 607.2a (cards exiled with this artifact), 400.3 (each to its owner's hand), 701.9 (discard), 602.2 (a sacrifice cost)
    @Test
    fun satchelOfEndlessFolds() = card(
        name = "Satchel of Endless Folds",
        cost = "{1}",
        type = "Artifact",
        text = """
            Whenever you discard a card, exile that card from your graveyard.
            {2}, {T}: Draw a card, then discard a card.
            {4}, {T}, Sacrifice this artifact: Return all cards exiled with this artifact to their owner's hand.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Discard(cards = ObjectFilter.Any, players = PlayerFilter.You)),
            doing(Effect.Move(Objects.Where(Objects.EventObject(EventRole.After), inZone(Zone.Graveyard)), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        activated(cost(mana("{2}"), tap), draw(1), discard(1)),
        activated(cost(mana("{4}"), tap, sacrificeSelf),
            doing(Effect.Move(Objects.Where(Objects.Remembered("exiled"), inZone(Zone.Exile)), Destination(Zone.Hand)))),
    )

    // CR 601.2c (targets with different mana values, X of them as announced, CR 601.2b), 608.2b (only legal targets are returned), 119.5
    // (a life total becomes a number), 103.4 (the starting life total)
    @Test
    fun restfulNight() = card(
        name = "Restful Night",
        cost = "{X}{G}{G}{G}",
        type = "Sorcery",
        text = "Return X target cards with different mana values from your graveyard to your hand. If eight or more cards were returned to your hand this way, your life total becomes equal to your starting life total. Exile Restful Night.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Hand, postBind = "returned"),
            ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("returned"), and(cardFilter, inZone(Zone.Hand)))), Comparison.AtLeast, n(8)),
                doing(Effect.SetLife(Players.You, Value.StartingLife(Players.You)))),
            move(Objects.Self, Zone.Exile),
            targets = listOf(TargetSlot("card", TargetKind.Objects(inYourGraveyard(cardFilter)), min = Value.Announced("X"), max = Value.Announced("X"),
                distinct = SharedQuality.Number(NumericProperty.ManaValue))),
            announced = listOf("X")),
    )

    // CR 309.4c (a dungeon's room abilities are its triggered abilities), 603.2d (triggering an additional time)
    @Test
    fun ilsaVarnetTombDelver() = card(
        name = "Ilsa Varnet, Tomb Delver",
        cost = "{1}{W}{U}",
        type = "Legendary Creature — Human Wizard",
        pt = "2/3",
        text = "Room abilities of dungeons you own trigger an additional time.",
    ) parsesTo abilities(
        static(Mechanic.TriggersAdditionalTime(null, and(ObjectFilter.Type(CardType.Dungeon), ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )

    // CR 613.4c (+X/+0 for each, counted for each Skeleton: the others than it), 508.1d (attacks if able), 702.19 (trample); CR 603.4 / 608.2c
    // ("instead": two tokens if a creature died)
    @Test
    fun ossuarySurge() = card(
        name = "Ossuary Surge",
        cost = "{3}{B}{G}",
        type = "Enchantment",
        text = """
            Each Skeleton you control has trample, attacks each combat if able, and gets +X/+0, where X is the number of other Skeletons you control.
            At the beginning of your end step, create a tapped 1/1 black Skeleton creature token. If a creature died this turn, create two of those tokens instead.
        """,
    ) parsesTo run {
        val skeletons = and(sub("Skeleton"), you)
        val others = count(and(not(ObjectFilter.Is(Objects.Affected)), sub("Skeleton"), you))
        val skeleton = creatureToken("Skeleton", listOf(Color.Black), 1, 1)
        abilities(
            static(has(Keyword.Trample), Mechanic.MustAttack(), Mechanic.ModifyPowerToughness(others, n(0)), affects = Objects.Each(skeletons)),
            triggered(endStep, ifThen(creatureDiedThisTurn,
                doing(Effect.CreateToken(skeleton, n(2), Players.You, tapped = true)),
                otherwise = listOf(doing(Effect.CreateToken(skeleton, n(1), Players.You, tapped = true))))),
        )
    }

    // CR 613.4c: "each other" is counted for each affected creature, the others than it (not other than this artifact); a line of
    // Heroes' Podium, read since "Each <noun>" subjects read
    @Test
    fun hallOfLaurelledHeroes() = card(
        name = "Hall of Laurelled Heroes",
        cost = "{5}",
        type = "Legendary Artifact",
        text = "Each legendary creature you control gets +1/+1 for each other legendary creature you control.",
    ) parsesTo run {
        val others = count(and(not(ObjectFilter.Is(Objects.Affected)), legendary, creature, you))
        abilities(static(Mechanic.ModifyPowerToughness(others, others), affects = Objects.Each(and(legendary, creature, you))))
    }

    // CR 702.8 (flash), 701.26a (tap), 502.3 (each doesn't untap during its own controller's next untap step), 115.6 (up to one)
    @Test
    fun abyssalSnapjaw() = card(
        name = "Abyssal Snapjaw",
        cost = "{1}{U}{U}",
        type = "Creature — Dragon Turtle",
        pt = "3/5",
        text = """
            Flash
            Drag Below — When this creature enters, tap it and up to one target creature an opponent controls. They don't untap during their controllers' next untap steps.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            tapIt(Objects.Union(listOf(Objects.Self, target("creature")))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Self),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Self)))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls, min = 0)), abilityWord = "Drag Below"),
    )

    // CR 701.26b (untap), 201.2 (not named this card), 602.5d (activate only as a sorcery)
    @Test
    fun nimbleTrickster() = card(
        name = "Nimble Trickster",
        cost = "{2}{U}",
        type = "Creature — Gnome Wizard",
        pt = "2/3",
        text = "Mage Hand — {T}: Untap target permanent not named Nimble Trickster. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("permanent")),
            targets = listOf(slot("permanent", and(permanentFilter, not(ObjectFilter.Named("Nimble Trickster"))))), rules = asSorcery,
            abilityWord = "Mage Hand"),
    )

    // CR 701.23 (a search), 601.2f (equip abilities cost less), 509.1c (a target creature must block the attacker if able), 115.6 (up to one)
    @Test
    fun duelistClass() = card(
        name = "Duelist Class",
        cost = "{R}{W}",
        type = "Enchantment — Class",
        text = """
            $classReminder
            When this Class enters, search your library for an Equipment card, reveal it, put it into your hand, then shuffle.
            {1}{R}{W}: Level 2
            Equip abilities you activate cost {2} less to activate.
            {3}{R}{W}: Level 3
            Whenever a creature you control attacks, up to one target creature blocks it this combat if able.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, search(equipment, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
        classLevel("{1}{R}{W}", 2, static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(keyword = Keyword.Equip.Kind), you),
            CostChange.Less(ManaCost.parse("{2}")!!, n(1))))),
        classLevel("{3}{R}{W}", 3, triggered(on(EventPattern.Attack(creatureYouControl)),
            Step.Bind(Objects.EventObject(EventRole.Object), "attacker"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Is(Objects.Bound("attacker")))), Affected.Objects(target("creature")),
                Duration.EndOfCombat)),
            targets = listOf(slot("creature", creature, min = 0)))),
    )

    // CR 306.5b (loyalty), 613.1d (becomes a creature while it has seven or more), 702.7 / 702.4 / 702.20 (without any of these keywords),
    // 611.2b (until your next turn), 701.23 (library and/or graveyard)
    // reaudit2 fixes 05: "he's a 7/7 Dragon God creature" (no "still a planeswalker") sets his card type and creature types: a creature, not a
    // planeswalker (CR 205.1a, 205.1b)
    @Test
    fun elderOfLotusPetals() = card(
        name = "Elder of Lotus Petals",
        cost = "{2}{W}{W}",
        type = "Legendary Planeswalker — Bahamut",
        loyalty = "3",
        text = """
            As long as Elder of Lotus Petals has seven or more loyalty counters on him, he's a 7/7 Dragon God creature with flying and indestructible.
            [+1]: Target creature without first strike, double strike, or vigilance can't attack or block until your next turn.
            [+1]: Search your library and/or graveyard for a card named Novice of the Empty Palm, reveal it, and put it into your hand. If you search your library this way, shuffle.
        """,
    ) parsesTo abilities(
        Ability.Static(
            mechanics = listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(arcanum.api.SubtypeRef.Literal(Subtype("Dragon")),
                    arcanum.api.SubtypeRef.Literal(Subtype("God"))), replaceTypes = true, replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(7), n(7)),
                Mechanic.GainAbilities(listOf(Keyword.Flying, Keyword.Indestructible)),
            ),
            affects = Affected.Objects(Objects.Self),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(arcanum.api.CounterKind.Loyalty, atLeast = 7)),
        ),
        loyalty(1, doing(Effect.ApplyMechanics(listOf(Mechanic.CantAttack(), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("creature", and(creature, not(kw(Keyword.FirstStrike.kind)), not(kw(Keyword.DoubleStrike.kind)),
                not(kw(Keyword.Vigilance.kind)))))),
        loyalty(1,
            doing(Effect.Search(Players.You, ObjectFilter.Named("Novice of the Empty Palm"), max = n(1), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(Objects.Bound("found"), Zone.Hand),
            Step.If(Condition.Searched("found", Zone.Library), then = listOf(shuffle))),
    )

    // CR 509.1c (blocks this turn if able), 603.4 (an intervening if), 119.4 / 603.5 (you may pay life; if you do), 207.2c (ability words)
    @Test
    fun velkaGraveMurmur() = card(
        name = "Velka, Grave Murmur",
        cost = "{2}{B}{G}",
        type = "Legendary Creature — Human Elf Warlock",
        pt = "1/3",
        text = """
            Bewitching Whispers — When Velka enters, target creature blocks this turn if able.
            Whispers of the Grave — At the beginning of your end step, if a creature died this turn, you may pay 2 life. If you do, draw a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Any)), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature)), abilityWord = "Bewitching Whispers"),
        triggered(endStep, Step.Pay(arcanum.api.Cost(listOf(arcanum.api.CostPart.PayLife(n(2)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1)),
            interveningIf = creatureDiedThisTurn, abilityWord = "Whispers of the Grave"),
    )

    // CR 603.2 (the second spell each turn), 122.1 (a +1/+1 counter), 207.2c (an ability word)
    @Test
    fun noviceOfTheEmptyPalm() = card(
        name = "Novice of the Empty Palm",
        cost = "{W}",
        type = "Creature — Elf Monk",
        pt = "1/1",
        text = "Flurry of Blows — Whenever you cast your second spell each turn, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        Ability.Triggered(arcanum.api.Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2),
            arcanum.api.Instructions(steps = listOf(counters(Objects.Self, 1))), abilityWord = "Flurry of Blows"),
    )

    // CR 614.1c (enters tapped), 603.10a (dealt damage by this creature this turn, then died), 400.7 (that card is the one in the graveyard)
    @Test
    fun barrowWight() = card(
        name = "Barrow Wight",
        cost = "{1}{B}",
        type = "Creature — Zombie Soldier",
        pt = "3/2",
        text = """
            This creature enters tapped.
            Life Drain — Whenever a creature dealt damage by this creature this turn dies, create a tapped 2/2 black Zombie creature token and exile that card.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(on(EventPattern.ZoneChange(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), arcanum.api.RecipientFilter()),
            role = EventRole.Object)), from = Zone.Battlefield, to = Zone.Graveyard)),
            doing(Effect.CreateToken(zombie, n(1), Players.You, tapped = true)),
            move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled"),
            abilityWord = "Life Drain"),
    )
}
