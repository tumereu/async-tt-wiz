package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards with copies, counterspells, token creation and cost changes (chunk 11). The invented names carry the oracle text of the real cards. */
class M21Chunk11CostsCountersTokensTest {
    private val instantOrSorcerySpell = and(or(instant, sorcery), spellFilter)
    private fun unlessPays(slotName: String, cost: String) = listOf(
        Step.Pay(Cost(listOf(mana(cost))), payer = Players.ControllerOf(target(slotName)), bind = "paid"),
        Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target(slotName))))),
    )
    private val instantOrSorceryCard = inYourGraveyard(or(instant, sorcery))
    private val inGraveyard = count(instantOrSorceryCard)
    private val spellSlot = slot("spell", spellFilter)

    // CR 707.10 (copy a spell), 603.2 (first spell each turn), 707.10c (new targets)
    @Test
    fun doubleVisionLike() = card(name = "Mirrored Sight", cost = "{3}{R}{R}", type = "Enchantment",
        text = "Whenever you cast your first instant or sorcery spell each turn, copy that spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(instantOrSorcerySpell, PlayerFilter.You)), nthThisTurn = 1),
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true))),
    )

    // CR 701.5a (counter), 118.12a (unless its controller pays), 608.2c: the "instead" version replaces the first
    @Test
    fun loftyDenialLike() = card(name = "Lofty Refusal", cost = "{1}{U}", type = "Instant",
        text = "Counter target spell unless its controller pays {1}. If you control a creature with flying, counter that spell unless its controller pays {4} instead.",
    ) parsesTo abilities(
        spell(listOf(spellSlot).let { Step.If(Condition.Exists(and(creature, kw(Keyword.Flying), you), atLeast = 1),
            then = unlessPays("spell", "{4}"), otherwise = unlessPays("spell", "{1}")) }, targets = listOf(spellSlot)),
    )

    // CR 701.5a, 118.12a: the target is only an instant or sorcery spell
    @Test
    fun miscastLike() = card(name = "Misfire", cost = "{U}", type = "Instant",
        text = "Counter target instant or sorcery spell unless its controller pays {3}.",
    ) parsesTo abilities(
        spell(*unlessPays("spell", "{3}").toTypedArray(), targets = listOf(slot("spell", instantOrSorcerySpell))),
    )

    // CR 701.5a, 701.26a (untap): "up to four lands" is chosen as the spell resolves, not a target
    @Test
    fun rewindLike() = card(name = "Wind Back", cost = "{2}{U}{U}", type = "Instant",
        text = "Counter target spell. Untap up to four lands.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))),
            Step.Choose(Choice.Objects(land, n(0), n(4)), bind = "untapped", chooser = Players.You),
            untapIt(Objects.Bound("untapped")), targets = listOf(spellSlot)),
    )

    // CR 700.2 (choose one or more), 701.5a, 114.1, 111.1, 707.2 (token copy), 121.1
    @Test
    fun sublimeEpiphanyLike() = card(name = "Grand Epiphany", cost = "{4}{U}{U}", type = "Instant",
        text = """
            Choose one or more —
            • Counter target spell.
            • Counter target activated or triggered ability.
            • Return target nonland permanent to its owner's hand.
            • Create a token that's a copy of target creature you control.
            • Target player draws a card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(spellSlot)),
            mode(doing(Effect.Counter(target("ability"))), targets = listOf(slot("ability", or(
                and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Activated)),
                and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Triggered)))))),
            mode(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
            mode(doing(Effect.CreateToken(TokenSpec.CopyOf(target("creature")), n(1), Players.You)),
                targets = listOf(slot("creature", and(creature, you)))),
            mode(draw(1, Players.Target("player")), targets = listOf(targetPlayer)),
            min = 1, max = 5)),
        ),
    )

    // CR 603.10a (leaves-the-battlefield trigger), 111.1, 700.4 (dies)
    @Test
    fun deathbloomLike() = card(name = "Sporebloom Thallid", cost = "{2}{B}", type = "Creature — Fungus", pt = "3/2",
        text = "When this creature dies, create a 1/1 green Saproling creature token.",
    ) parsesTo abilities(
        triggered(diesSelf, create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
    )

    // CR 700.2 (choose one), 508.1 / 509.1 (attacks or blocks), 111.1, 119.1 (gain life)
    @Test
    fun elderGargarothLike() = card(name = "Elder Garga", cost = "{3}{G}{G}", type = "Creature — Beast", pt = "6/6",
        text = """
            Reach, vigilance, trample
            Whenever this creature attacks or blocks, choose one —
            • Create a 3/3 green Beast creature token.
            • You gain 3 life.
            • Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Reach, Keyword.Vigilance, Keyword.Trample,
        modalTriggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)), EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))),
            mode(create(creatureToken("Beast", listOf(Color.Green), 3, 3))),
            mode(gainLife(3)),
            mode(draw(1))),
    )

    // CR 111.1, 700.4, 404.1, 400.7 (exile itself as part of the resolution), 608.2c
    @Test
    fun experimentalOverloadLike() = card(name = "Weird Overflow", cost = "{2}{U}{R}", type = "Sorcery",
        text = "Create an X/X blue and red Weird creature token, where X is the number of instant and sorcery cards in your graveyard. Then you may return an instant or sorcery card from your graveyard to your hand. Exile Weird Overflow.",
    ) parsesTo abilities(
        spell(
            doing(Effect.CreateToken(TokenSpec.Defined(
                (creatureToken("Weird", listOf(Color.Blue, Color.Red), 0, 0) as TokenSpec.Defined).face.copy(power = PrintedNumber.X, toughness = PrintedNumber.X),
                power = inGraveyard, toughness = inGraveyard), n(1), Players.You)),
            Step.Choose(Choice.Objects(instantOrSorceryCard, n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 508.4 (tapped and attacking: not declared as an attacker), 111.1
    @Test
    fun falconerAdeptLike() = card(name = "Hawk Adept", cost = "{3}{W}", type = "Creature — Human Soldier", pt = "2/3",
        text = "Whenever this creature attacks, create a 1/1 white Bird creature token with flying that's tapped and attacking.",
    ) parsesTo abilities(
        triggered(attacksSelf, doing(Effect.CreateToken(creatureToken("Bird", listOf(Color.White), 1, 1, listOf(Keyword.Flying)), n(1), Players.You,
            tapped = true, attacking = AttackTarget.Chosen))),
    )

    // CR 111.1, 111.4 (the token's abilities), 702.108 (prowess)
    @Test
    fun goblinWizardryLike() = card(name = "Goblin Sorcery", cost = "{3}{R}", type = "Instant",
        text = "Create two 1/1 red Goblin Wizard creature tokens with prowess. (Whenever you cast a noncreature spell, they get +1/+1 until end of turn.)",
    ) parsesTo abilities(
        spell(create(creatureToken("Goblin Wizard", listOf(Color.Red), 1, 1, listOf(Keyword.Prowess)), count = n(2))),
    )

    // CR 603.4 (intervening if), 603.2, 119.1 (life gained this turn), 111.1
    @Test
    fun griffinAerieLike() = card(name = "Eagle Aerie", cost = "{1}{W}", type = "Enchantment",
        text = "At the beginning of your end step, if you gained 3 or more life this turn, create a 2/2 white Griffin creature token with flying.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You), create(creatureToken("Griffin", listOf(Color.White), 2, 2, listOf(Keyword.Flying))),
            interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 3, measure = Measure.Amount)),
    )

    // CR 111.2 (the token's controller is the one told to create it), 506.4 / 508.1d (must attack), 509.1c (can't block), 601.2f
    @Test
    fun pursuedWhaleLike() = card(name = "Hunted Whale", cost = "{5}{U}{U}", type = "Creature — Whale", pt = "8/8",
        text = """
            When this creature enters, each opponent creates a 1/1 red Pirate creature token with "This token can't block" and "Creatures you control attack each combat if able."
            Spells your opponents cast that target this creature cost {3} more to cast.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.CreateToken(
            creatureToken("Pirate", listOf(Color.Red), 1, 1, abilities = listOf(
                Ability.Static(listOf(Mechanic.CantBlock(ObjectFilter.Any)), affects = Affected.Objects(Objects.Self)),
                Ability.Static(listOf(Mechanic.MustAttack()), affects = Affected.Objects(Objects.Each(creatureYouControl))))),
            n(1), Players.Each(PlayerFilter.Opponent)))),
        static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Self)), CostChange.More(ManaCost.parse("{3}")!!, n(1)))),
    )

    // CR 603.2, 111.1, 205.3m (creature types Dog and Cat)
    @Test
    fun rinAndSeriLike() = card(name = "Ren and Sera, Inseparable", cost = "{1}{R}{G}{W}", type = "Legendary Creature — Dog Cat", pt = "4/4",
        text = """
            Whenever you cast a Dog spell, create a 1/1 green Cat creature token.
            Whenever you cast a Cat spell, create a 1/1 white Dog creature token.
            {R}{G}{W}, {T}: Ren and Sera deals damage to any target equal to the number of Dogs you control. You gain life equal to the number of Cats you control.
        """,
    ) parsesTo abilities(
        triggered(youCast(sub("Dog")), create(creatureToken("Cat", listOf(Color.Green), 1, 1))),
        triggered(youCast(sub("Cat")), create(creatureToken("Dog", listOf(Color.White), 1, 1))),
        activated(cost(mana("{R}{G}{W}"), tap),
            damage(count(and(sub("Dog"), you)), toAny),
            Step.Do(Effect.GainLife(Players.You, count(and(sub("Cat"), you)))),
            targets = listOf(anyTarget)),
    )

    // CR 103.4 (starting life total), 602.5b, 117.1 (sorcery timing), 111.1; 118.3
    @Test
    fun speakerOfTheHeavensLike() = card(name = "Speaker of the Skies", cost = "{W}", type = "Creature — Human Cleric", pt = "1/1",
        text = """
            Vigilance, lifelink (Attacking doesn't cause this creature to tap. Damage dealt by this creature also causes you to gain that much life.)
            {T}: Create a 4/4 white Angel creature token with flying. Activate only if you have at least 7 life more than your starting life total and only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance, Keyword.Lifelink,
        activated(cost(tap), create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying))),
            rules = asSorcery.copy(condition = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast,
                Value.Sum(listOf(Value.StartingLife(Players.You), n(7)))))),
    )

    // Audit (incorrect) of Shacklegeist: "Tap two untapped Spirits you control" is a choice of two Spirits; the cost already
    // requires them to be untapped and yours (CR 701.26a, 118.3), so no extra filter is needed. A false alarm.
    // CR 509.1b ("can block only creatures with flying")
    @Test
    fun shacklegeistLike() = card(name = "Shackle Wraith", cost = "{1}{U}", type = "Creature — Spirit", pt = "2/2",
        text = """
            Flying
            This creature can block only creatures with flying.
            Tap two untapped Spirits you control: Tap target creature you don't control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying)))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Spirit"), n(2)))), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )
}
