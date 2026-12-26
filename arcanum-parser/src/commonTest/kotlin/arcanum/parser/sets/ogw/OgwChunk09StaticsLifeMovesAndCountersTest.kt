package arcanum.parser.sets.ogw

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Ability
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunks 09 and 10: additional land plays, conditional keywords and bonuses, life and board comparisons with an opponent, looking, milling,
 * moves between zones, a declined "instead" (CR 608.2c), lands that become creatures, a hand revealed, and untapping in other players' untap steps.
 */
class OgwChunk09StaticsLifeMovesAndCountersTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val leavesSelf: Trigger = on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield))
    private val equipped = ObjectFilter.Attached(attachments = equipment)

    /** "you may [do]. If you do, [then]" (CR 118.12, 608.2c) */
    private fun mayDo(action: Step, vararg then: Step): Array<Step> =
        arrayOf(Step.Pay(steps = listOf(action), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), *then))

    /** "[usual]. If [condition], you may [other] instead.": declining keeps the usual instruction (CR 608.2c, 608.2d) */
    private fun mayInstead(condition: Condition, usual: Step, other: Step): Step = ifThen(condition,
        Step.Pay(steps = listOf(other), payer = Players.You, bind = "paid"),
        ifThen(Condition.Not(Condition.Did("paid")), usual),
        otherwise = listOf(usual))

    /** "that land becomes a 0/0 Elemental creature with haste that's still a land" (CR 205.1b, 611.2a: no duration) */
    private val landBecomesElemental: Step = doing(Effect.ApplyMechanics(listOf(
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
        Mechanic.SetPowerToughness(n(0), n(0)), has(Keyword.Haste)), Affected.Objects(target("land")), Duration.Indefinitely))
    private val landYouControl = listOf(slot("land", and(land, you)))

    // ---- Statics

    // CR 305.2 (an additional land play), 118.3 (a land you control is returned as a cost), 702.19a
    @Test
    fun additionalLandAndReturningALandForTrample() = card(
        name = "Tessa and Brom, Wildkin",
        cost = "{2}{R}{G}",
        type = "Legendary Creature — Elf Ally",
        pt = "4/4",
        text = """
            You may play an additional land on each of your turns.
            {R}{G}, Return a land you control to its owner's hand: Target creature gains trample until end of turn.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.ExtraLandPlays(1)),
        activated(cost(mana("{R}{G}"), CostPart.ReturnToHand(CostObjects.Choose(and(land, you), count = n(1)))),
            gains(target("creature"), Keyword.Trample),
            targets = listOf(slot("creature", creature))),
    )

    // CR 604.1, 122.1: trample only while a +1/+1 counter is on it
    @Test
    fun trampleWithACounter() = card(
        name = "Thornmane Pup",
        cost = "{1}{G}",
        type = "Creature — Beast",
        pt = "3/1",
        text = "This creature has trample as long as it has a +1/+1 counter on it.",
    ) parsesTo abilities(
        static(has(Keyword.Trample), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1))),
    )

    // CR 604.1, 508.1k: first strike only while it's an attacking creature
    @Test
    fun firstStrikeWhileAttacking() = card(
        name = "Cliff Scytheblade",
        cost = "{2}{W}",
        type = "Creature — Kor Soldier Ally",
        pt = "3/1",
        text = "This creature has first strike as long as it's attacking.",
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 301.5 (equipped creatures), 603.10a (it was equipped as it last existed on the battlefield)
    @Test
    fun equippedCreaturesGetABonusAndDrawAsTheyDie() = card(
        name = "Cliffhaven Quartermaster",
        cost = "{1}{W}",
        type = "Creature — Kor Artificer Ally",
        pt = "2/2",
        text = """
            Equipped creatures you control get +1/+1.
            Whenever an equipped creature you control dies, draw a card.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(equipped, creature, you))),
        triggered(dies(and(creature, you, equipped)), draw(1)),
    )

    // CR 201.2, 613.4c: lands you control with that name, counted all the time
    @Test
    fun bonusForEachLandWithAName() = card(
        name = "Strider of the Barrens",
        cost = "{4}{C}",
        type = "Creature — Eldrazi",
        pt = "4/4",
        text = """
            ({C} represents colorless mana.)
            Trample
            This creature gets +1/+1 for each land you control named Barrenfield.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.ModifyPowerToughness(
            count(and(land, you, ObjectFilter.Named("Barrenfield"))),
            count(and(land, you, ObjectFilter.Named("Barrenfield"))))),
    )

    // CR 604.1, 613.4c: the other creatures only, only with an Equipment, attached or not
    @Test
    fun bonusWhileYouControlAnEquipment() = card(
        name = "Drillyard Instructor",
        cost = "{R}{W}",
        type = "Creature — Human Soldier Ally",
        pt = "3/2",
        text = "Other creatures you control get +1/+0 as long as you control an Equipment.",
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(another, creature, you)), condition = Condition.Exists(and(equipment, you), atLeast = 1)),
    )

    // CR 502.3 (untapped in the untap step of each other player), 107.4c ({C} costs), 508.1c, 509.1b
    @Test
    fun untapsInOtherUntapStepsWithThreeTapAbilities() = card(
        name = "Last Dawn Colossus",
        cost = "{5}{C}",
        type = "Creature — Eldrazi",
        pt = "5/5",
        text = """
            Untap this creature during each other player's untap step.
            {T}: This creature deals 1 damage to any target.
            {C}, {T}: Target creature can't attack or block this turn.
            {C}{C}, {T}: Draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.UntapsDuringOtherUntapSteps),
        activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{C}"), tap),
            untilEndOfTurn(target("creature"), Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
        activated(cost(mana("{C}{C}"), tap), draw(1)),
    )

    // ---- Life and comparisons

    // CR 608.2h (the sacrificed creature as it last existed), 602.5b, 103.4 (the starting life total)
    @Test
    fun sacrificesForLifeAndForExile() = card(
        name = "Selka, Penitent of Dusk",
        cost = "{W}{B}",
        type = "Legendary Creature — Kor Cleric",
        pt = "2/3",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            {1}, Sacrifice another creature: You gain life equal to the sacrificed creature's toughness.
            {1}{W}{B}, Sacrifice another creature: Exile target nonland permanent. Activate only if you have at least 10 life more than your starting life total.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        activated(cost(mana("{1}"), sacrificeA(and(another, creature), preBind = "sacrificed")),
            doing(Effect.GainLife(Players.You, toughness(Objects.Bound("sacrificed"))))),
        activated(cost(mana("{1}{W}{B}"), sacrificeA(and(another, creature))),
            move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
            rules = anyTime.copy(condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast,
                Value.Sum(listOf(Value.StartingLife(Players.You), n(10)))))),
    )

    // CR 603.4: each "if" is checked as its ability would trigger and as it resolves; one opponent alone must have more
    @Test
    fun entersCatchingUpWithAnOpponent() = card(
        name = "Aurelith, the Warden",
        cost = "{4}{W}{W}",
        type = "Legendary Creature — Angel",
        pt = "5/5",
        text = """
            Flying
            When Aurelith enters, if an opponent has more life than you, you gain 5 life.
            When Aurelith enters, if an opponent controls more creatures than you, create a 3/3 white Angel creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, gainLife(5), interveningIf = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent,
            PlayerFilter.Life(Comparison.Greater, Value.LifeOf(Players.You)))), atLeast = 1)),
        triggered(entersSelf, create(creatureToken("Angel", listOf(Color.White), 3, 3, abilities = listOf(Keyword.Flying))),
            interveningIf = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                count(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested)))), Comparison.Greater, count(creatureYouControl))))),
                atLeast = 1)),
    )

    // ---- Libraries

    // CR 701.20e (look), 401.4 (the rest in any order), 609.4b (mana as though of any colour, for planeswalker spells only)
    @Test
    fun looksForACreatureLandOrPlaneswalker() = card(
        name = "Vow of the Canopy",
        cost = "{G}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Canopy enters, look at the top three cards of your library. You may reveal a creature, land, or planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
            You may spend mana as though it were mana of any color to cast planeswalker spells.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, land, planeswalker), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
        playerStatic(Mechanic.SpendManaAsAnyColor(onlyFor = and(spellFilter, planeswalker))),
    )

    // CR 701.17a, 608.2d: any creature card in the graveyard, not only one just milled; no target
    @Test
    fun millsThenReturnsACreatureCard() = card(
        name = "Dredged Memories",
        cost = "{1}{B}",
        type = "Instant",
        text = "Mill three cards, then you may return a creature card from your graveyard to your hand. (To mill three cards, put the top three cards of your library into your graveyard.)",
    ) parsesTo abilities(
        spell(mill(3),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 701.23a, 701.24a
    @Test
    fun searchesForAPlaneswalkerCard() = card(
        name = "Rally the Guardians",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Search your library for a planeswalker card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(planeswalker, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // ---- Moves

    // CR 115.6 (up to two targets), 404.1
    @Test
    fun returnsUpToTwoCreatureCards() = card(
        name = "Carrion Thornback",
        cost = "{4}{B}{G}",
        type = "Creature — Zombie Beast",
        pt = "4/5",
        text = "When this creature enters, return up to two target creature cards from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2))),
    )

    // CR 610.3: exiled until this enchantment leaves; one target
    @Test
    fun exilesACreatureOrEnchantmentUntilItLeaves() = card(
        name = "Sealed Hedron Field",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = "When this enchantment enters, exile target creature or enchantment an opponent controls until this enchantment leaves the battlefield. (That permanent returns under its owner's control.)",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("permanent", and(or(creature, enchantment), opponents)))),
    )

    // CR 400.3, 115.1: any graveyard
    @Test
    fun returnsACreatureOrLandCardFromAnyGraveyard() = card(
        name = "Pulse of the Rootlands",
        cost = "{2}{G}",
        type = "Instant",
        text = "Return target creature or land card from a graveyard to its owner's hand. You gain 6 life.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), gainLife(6),
            targets = listOf(slot("card", and(or(creature, land), inZone(Zone.Graveyard))))),
    )

    // CR 115.6, 400.3: up to two creatures of one or more opponents, and a player
    @Test
    fun returnsUpToTwoCreaturesOfOpponentsAndDraws() = card(
        name = "Churning Breakers",
        cost = "{5}{U}{U}",
        type = "Sorcery",
        text = "Return up to two target creatures your opponents control to their owners' hands. Target player draws two cards.",
    ) parsesTo abilities(
        spell(move(target("creatures"), Zone.Hand), draw(2, Players.Target("player")),
            targets = listOf(slot("creatures", creatureOpponentControls, min = 0, max = 2), targetPlayer)),
    )

    // CR 608.2c, 608.2d (audit): for an attacking creature the spell's controller may choose the library; declining keeps the return to the hand
    @Test
    fun anAttackingCreatureMayGoOnTopOfTheLibraryInstead() = card(
        name = "Drag Under Tide",
        cost = "{2}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. If that creature is attacking, you may put it on top of its owner's library instead.",
    ) parsesTo abilities(
        spell(mayInstead(Condition.ObjectMatches(target("creature"), attacking),
            usual = move(target("creature"), Zone.Hand),
            other = move(target("creature"), Zone.Library, position = 0)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c, 608.2d: the same wording with another condition and place: declining leaves the first instruction, never nothing
    @Test
    fun aRedCreatureMayGoOnTheBottomInstead() = card(
        name = "Crimson Undertow",
        cost = "{3}{U}",
        type = "Instant",
        text = "Put target creature on top of its owner's library. If that creature is red, you may put it on the bottom of its owner's library instead.",
    ) parsesTo abilities(
        spell(mayInstead(Condition.ObjectMatches(target("creature"), ObjectFilter.OfColor(ColorRef.Literal(Color.Red))),
            usual = move(target("creature"), Zone.Library, position = 0),
            other = move(target("creature"), Zone.Library, position = -1)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c, 608.2d: the same choice when the creature's type decides
    @Test
    fun aCreatureOfATypeMayGoOnTheBottomInstead() = card(
        name = "Humbling Undertow",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. If that creature is an Eldrazi, you may put it on the bottom of its owner's library instead.",
    ) parsesTo abilities(
        spell(mayInstead(Condition.ObjectMatches(target("creature"), ObjectFilter.Sub(Subtype("Eldrazi"))),
            usual = move(target("creature"), Zone.Hand),
            other = move(target("creature"), Zone.Library, position = -1)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.2, 208.1 (power or toughness), 701.6a, 111.4
    @Test
    fun exilesASmallCreatureCountersASorceryOrMakesAScion() = card(
        name = "Reality Shriek",
        cost = "{1}{C}",
        type = "Instant",
        text = """
            ({C} represents colorless mana.)
            Choose one —
            • Exile target creature with power or toughness 1 or less.
            • Counter target sorcery spell.
            • Create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Exile), targets = listOf(slot("creature",
                and(creature, or(power(Comparison.AtMost, 1), ObjectFilter.Toughness(Comparison.AtMost, n(1))))))),
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(sorcery, spellFilter)))),
            mode(create(eldraziScion)),
        ))),
    )

    // ---- Counters

    // CR 603.6c, 118.12, 205.1b, 611.2a: the land stays a land, for good
    @Test
    fun diesPuttingCountersOnALandThatBecomesACreature() = card(
        name = "Tempest Progenitor",
        cost = "{4}{U}",
        type = "Creature — Elemental",
        pt = "3/4",
        text = """
            Flying
            When this creature dies, you may put three +1/+1 counters on target land you control. If you do, that land becomes a 0/0 Elemental creature with haste that's still a land.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, *mayDo(counters(target("land"), 3), landBecomesElemental), targets = landYouControl),
    )

    // CR 603.6a, 118.12, 205.1b
    @Test
    fun entersPuttingCountersOnALandThatBecomesACreature() = card(
        name = "Rampart of Renewal",
        cost = "{2}{W}",
        type = "Creature — Wall",
        pt = "0/6",
        text = """
            Defender
            When this creature enters, you may put three +1/+1 counters on target land you control. If you do, that land becomes a 0/0 Elemental creature with haste that's still a land.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(entersSelf, *mayDo(counters(target("land"), 3), landBecomesElemental), targets = landYouControl),
    )

    // CR 118.12, 701.21a: a creature or a land, itself included
    @Test
    fun maySacrificeACreatureOrLandForCounters() = card(
        name = "Reaping Troll",
        cost = "{3}{G}",
        type = "Creature — Troll",
        pt = "2/3",
        text = "When this creature enters, you may sacrifice a creature or land. If you do, put two +1/+1 counters on this creature.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(Cost(listOf(sacrificeA(or(creature, land)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), counters(Objects.Self, 2))),
    )

    // ---- Hands

    // CR 701.20a (reveal), 701.13a: exiled for good; CR 603.6c: the leaves trigger isn't linked to the exile and has its own target
    @Test
    fun exilesACardFromTheHandAndGivesOneBackAsItLeaves() = card(
        name = "Mindsnarl Oracle",
        cost = "{3}{C}",
        type = "Creature — Eldrazi",
        pt = "4/4",
        text = """
            ({C} represents colorless mana.)
            When this creature enters, target opponent reveals their hand. You choose a nonland card from it and exile that card.
            When this creature leaves the battlefield, target opponent draws a card.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetOpponent)),
        triggered(leavesSelf, draw(1, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // ---- Chunk 10

    // CR 602.2b, 118.3 (audit): an exile cost from a graveyard is always the payer's own graveyard, so the filter doesn't say it; CR 110.5b
    @Test
    fun exilesACreatureCardForATappedZombie() = card(
        name = "Hollow Summoner",
        cost = "{3}{B}",
        type = "Creature — Vampire Shaman",
        pt = "2/4",
        text = "{3}{B}, Exile a creature card from your graveyard: Create a tapped 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{B}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), Zone.Graveyard)),
            doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(1), Players.You, tapped = true))),
    )
}
