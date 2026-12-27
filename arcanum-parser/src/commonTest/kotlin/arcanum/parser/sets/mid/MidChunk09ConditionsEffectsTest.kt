package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** MID chunk 09: conditions and effects the parser hadn't read (prevention from spells, noted life totals, cards with disturb, granted mana of
 * the creature's colours, tokens attacking each opponent, a draw during each opponent's draw step). Invented names, the real cards' oracle text. */
class MidChunk09ConditionsEffectsTest {
    private val spell = ObjectFilter.Category(ObjectCategory.Spell)
    private val permanent = ObjectFilter.Category(ObjectCategory.Permanent)
    private val noted = Value.Remembered("noted life total")
    private val noteLife = doing(Effect.Note("noted life total", Value.LifeOf(Players.You)))

    // CR 702.21a (ward); CR 614.12, 732.1 (day as it enters); CR 732.1a (day/night trigger); CR 701.20a (reveal)
    @Test
    fun gavonyNightwatch() = card(
        name = "Gavony Nightwatch",
        cost = "{1}{W}{W}",
        type = "Creature — Human Soldier",
        pt = "3/3",
        text = """
            Ward {1}
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, look at the top four cards of your library. You may reveal a creature card with mana value 3 or less from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Ward(manaCost("{1}")),
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(ifThen(Condition.And(listOf(Condition.Not(Condition.IsDay), Condition.Not(Condition.IsNight))),
                doing(Effect.BecomeDayOrNight(night = false)))))))), affects = Affected.Objects(Objects.Self)),
        triggered(on(EventPattern.DayNightChanges(toNight = null)),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(creature, manaValue(Comparison.AtMost, 3)), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 615.1a: damage a spell would deal is prevented (any spell, CR 609.7); CR 614.1a: a spell's damage to an opponent or their permanent is raised
    @Test
    fun remVoldaren() = card(
        name = "Rem Voldaren, Silver Warden",
        cost = "{1}{R}{W}",
        type = "Legendary Creature — Human Knight",
        pt = "2/3",
        text = """
            Flying, haste
            If a spell would deal damage to you or another permanent you control, prevent that damage.
            If a spell would deal damage to an opponent or a permanent an opponent controls, it deals that much damage plus 1 instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        static(Mechanic.Prevention(EventPattern.Damage(spell, RecipientFilter(objects = and(another, permanent, you), players = PlayerFilter.You)))),
        static(Mechanic.Replacement(EventPattern.Damage(spell, RecipientFilter(objects = and(permanent, opponents), players = PlayerFilter.Opponent)),
            modify = listOf(Modification.AddAmount(n(1))))),
    )

    // CR 118.3, 608.2c: "you may discard your hand. If you do, …" (an empty hand can be discarded); CR 105.2 (the spell's colours); CR 105.4
    // (colours among permanents)
    @Test
    fun moonlitDrake() = card(
        name = "Moonlit Wyrmlord",
        cost = "{3}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever you cast a spell, you may discard your hand. If you do, draw a card for each of that spell's colors.
            When this creature dies, it deals X damage to any target, where X is the number of colors among permanents you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(ObjectFilter.Any),
            Step.Pay(Cost(listOf(CostPart.Discard(CostObjects.These(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))))),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.Draw(Players.You, Value.SharedColors(Objects.EventObject(EventRole.Object),
                listOf(ColorRef.Of(Objects.EventObject(EventRole.Object)))))))),
        triggered(diesSelf, damage(Value.CountDistinct(Objects.Each(and(permanent, you)), SharedQuality.Color), toAny), targets = listOf(anyTarget)),
    )

    // CR 608.2c: the damaged target is checked after the damage, only if damage was dealt (CR 615.1a)
    @Test
    fun silverLance() = card(
        name = "Silvered Quarrel",
        cost = "{1}",
        type = "Artifact",
        text = "{3}, {T}, Sacrifice this artifact: It deals 3 damage to target creature. If a Werewolf is dealt damage this way, destroy it.",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap, sacrificeSelf),
            Step.Do(Effect.DealDamage(toObjects(target("creature")), n(3), Objects.Self, bind = "dealt")),
            ifThen(Condition.And(listOf(Condition.Compare(Value.Bound("dealt"), Comparison.AtLeast, n(1)),
                Condition.ObjectMatches(target("creature"), sub("Werewolf")))), destroy(target("creature"))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.16 (protection from a subtype); CR 106.5, 105.2: mana of the granted creature's own colours
    @Test
    fun katildaDawnPriestess() = card(
        name = "Katrin, Dawnhart Elder",
        cost = "{G}{W}",
        type = "Legendary Creature — Human Warlock",
        pt = "1/1",
        text = """
            Protection from Werewolves
            Human creatures you control have "{T}: Add one mana of any of this creature's colors."
            {4}{G}{W}, {T}: Put a +1/+1 counter on each creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Protection(sub("Werewolf")),
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), listOf(ColorRef.Of(Objects.Self)))), Players.You)))),
            affects = Objects.Each(and(sub("Human"), creature, you))),
        activated(cost(mana("{4}{G}{W}"), tap), counters(Objects.Each(creatureYouControl))),
    )

    // CR 106.6 (mana only for spells from your graveyard); CR 702.34a: a card with flashback in exile
    @Test
    fun rootbindCreeper() = card(
        name = "Rootbind Creeper",
        cost = "{G}{U}",
        type = "Creature — Plant Horror",
        pt = "2/2",
        text = """
            {T}: Add one mana of any color.
            {T}: Add two mana of any one color. Spend this mana only to cast spells from your graveyard.
            {G}{U}, {T}, Exile this creature: Return target card with flashback you own from exile to your hand.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2)), restriction = and(spellFilter, ObjectFilter.OwnedBy(PlayerFilter.You),
            ObjectFilter.Where(Condition.CastFrom(Zone.Graveyard, Objects.Tested)))), Players.You))),
        activated(cost(mana("{G}{U}"), tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", and(inZone(Zone.Exile), kw(Keyword.Flashback.Kind), ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    // CR 601.2f: one less for each creature you declared as an attacker this turn, counted once each, even if gone (CR 508.1, 700.4)
    @Test
    fun searchPartyLeader() = card(
        name = "Search Party Leader",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            This spell costs {1} less to cast for each creature you attacked with this turn.
            When this creature enters, draw a card.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!,
            Value.EventsThisTurn(EventPattern.Attack(and(creature, you)), Measure.Objects)))),
        triggered(entersSelf, draw(1)),
    )

    // CR 115.1, 608.2b: up to one target of each kind, untapped or tapped by who controls it as it resolves; CR 114.2, 502.3, 504.1 (emblem)
    @Test
    fun teferiSunsetKeeper() = card(
        name = "Tevari, Who Stays the Dusk",
        cost = "{2}{W}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "4",
        text = """
            [+1]: Choose up to one target artifact, up to one target creature, and up to one target land. Untap the chosen permanents you control. Tap the chosen permanents you don't control. You gain 2 life.
            [−2]: Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
            [−7]: You get an emblem with "Untap all permanents you control during each opponent's untap step" and "You draw a card during each opponent's draw step."
        """,
    ) parsesTo abilities(
        Ability.Activated(Cost(listOf(CostPart.Loyalty(n(1)))), Instructions(
            targets = listOf(slot("artifact", artifact, min = 0), slot("creature", creature, min = 0), slot("land", land, min = 0)),
            steps = listOf(
                untapIt(Objects.Where(Objects.Union(listOf(target("artifact"), target("creature"), target("land"))), you)),
                tapIt(Objects.Where(Objects.Union(listOf(target("artifact"), target("creature"), target("land"))),
                    ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))),
                gainLife(2))), anyTime),
        Ability.Activated(Cost(listOf(CostPart.Loyalty(n(-2)))), Instructions(steps = listOf(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1))), anyTime),
        Ability.Activated(Cost(listOf(CostPart.Loyalty(n(-7)))), Instructions(steps = listOf(doing(Effect.CreateEmblem(listOf(
            static(Mechanic.UntapsDuringOtherUntapSteps, affects = Objects.Each(and(permanent, you))),
            playerStatic(Mechanic.DrawsDuringDrawSteps(PlayerFilter.Opponent, 1))), Players.You)))), anyTime),
    )

    // CR 122.1, 601.2h: "that much" is the number of counters removed as the cost was paid (announced, CR 107.3a)
    @Test
    fun geistflameCistern() = card(
        name = "Geistfire Cistern",
        cost = "{2}{R}",
        type = "Artifact",
        text = """
            Whenever you cast an instant or sorcery spell, put a charge counter on this artifact.
            {1}{R}, {T}, Remove any number of charge counters from this artifact: It deals that much damage to any target.
            {1}{R}, {T}: Exile the top card of your library. You may play that card this turn.
        """,
    ) parsesTo abilities(
        triggered(youCast(or(instant, sorcery)), counters(Objects.Self, kind = CounterKind.Named("charge"))),
        Ability.Activated(cost(mana("{1}{R}"), tap, CostPart.RemoveCounters(CounterKind.Named("charge"), Value.Announced("X"), CostObjects.Self)),
            Instructions(targets = listOf(anyTarget), steps = listOf(damage(Value.Announced("X"), toAny)), announced = listOf("X")), anyTime),
        activated(cost(mana("{1}{R}"), tap),
            Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 607.1: the life total noted as it enters (CR 614.12) and at each upkeep, the draw compared with the last one noted
    @Test
    fun sigardasRadiance() = card(
        name = "Sigrun's Radiance",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = """
            As this enchantment enters, note your life total.
            At the beginning of your upkeep, draw a card if your life total is greater than or equal to the last noted life total for this enchantment. Then note your life total.
            Whenever you cast a white spell, you gain 1 life.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(noteLife))))), affects = Affected.Objects(Objects.Self)),
        triggered(yourUpkeep, ifThen(Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, noted), draw(1)), noteLife),
        triggered(youCast(ObjectFilter.OfColor(ColorRef.Literal(Color.White))), gainLife(1)),
    )

    // CR 702.146a: a creature with disturb (its front face); CR 115.1
    @Test
    fun thrabenBanishing() = card(
        name = "Thraben Banishing",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target Spirit, creature with disturb, or enchantment.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", or(sub("Spirit"), and(creature, kw(Keyword.Disturb.Kind)), enchantment)))),
    )

    // CR 122.1 (slime counters); CR 613.1f, 613.4b: abilities lost and base power and toughness set for non-Horror creatures with them
    @Test
    fun sludgeHorror() = card(
        name = "Sludge Behemoth",
        cost = "{3}{U}{U}",
        type = "Creature — Horror",
        pt = "5/5",
        text = """
            Whenever this creature enters or attacks, put a slime counter on up to one other target creature.
            Non-Horror creatures with slime counters on them lose all abilities and have base power and toughness 2/2.
        """,
    ) parsesTo abilities(
        triggered(entersOrAttacksSelf, counters(target("creature"), kind = CounterKind.Named("slime")),
            targets = listOf(slot("creature", and(another, creature), min = 0))),
        static(Mechanic.LoseAbilities(), Mechanic.SetPowerToughness(n(2), n(2)),
            affects = Objects.Each(and(not(sub("Horror")), creature, ObjectFilter.HasCounter(CounterKind.Named("slime"), atLeast = 1)))),
    )

    // CR 402.2 (no maximum hand size); CR 603.4, 104.2b: the intervening if checked as it triggers and resolves
    @Test
    fun triskaidekaphobe() = card(
        name = "Thirteen-Card Savant",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "1/3",
        text = """
            You have no maximum hand size.
            At the beginning of your upkeep, if you have exactly thirteen cards in your hand, you win the game.
            {3}{U}: Draw a card.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.NoMaximumHandSize),
        triggered(yourUpkeep, doing(Effect.WinGame(Players.You)),
            interveningIf = Condition.Compare(Value.HandSize(Players.You), Comparison.Equal, n(13))),
        activated(manaCost("{3}{U}"), draw(1)),
    )

    // CR 505.1, 119.3: the life every opponent lost this turn added up; CR 401.4 (random order); the exiled card playable this turn (CR 400.7)
    @Test
    fun florianVoldaren() = card(
        name = "Florin, Voldaren Heir",
        cost = "{1}{B}{R}",
        type = "Legendary Creature — Vampire Noble",
        pt = "3/3",
        text = """
            First strike
            At the beginning of each of your postcombat main phases, look at the top X cards of your library, where X is the total amount of life your opponents lost this turn. Exile one of those cards and put the rest on the bottom of your library in a random order. You may play the exiled card this turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(stepBegins(TurnStep.PostcombatMain, PlayerFilter.You),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.EventsThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), Measure.Amount),
                fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("looked"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            untilEndOfTurn(whileExiled(), Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 604.3 (characteristic-defining power); CR 508.4: tokens put onto the battlefield attacking each opponent or a planeswalker they control
    @Test
    fun adelineCathar() = card(
        name = "Adelind, Radiant Cathar",
        cost = "{1}{W}{W}",
        type = "Legendary Creature — Human Knight",
        pt = "*/4",
        text = """
            Vigilance
            Adelind's power is equal to the number of creatures you control.
            Whenever you attack, for each opponent, create a 1/1 white Human creature token that's tapped and attacking that player or a planeswalker they control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.SetPowerToughness(count(creatureYouControl), null), characteristicDefining = true),
        triggered(youAttack, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
            Step.Do(Effect.CreateToken(creatureToken("Human", listOf(Color.White), 1, 1), n(1), Players.You, tapped = true,
                attacking = AttackTarget.PlayerOrTheirPlaneswalker(Players.Bound("opponent"))))))),
    )
}
