package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 07a: conditions and effects the set's cards needed. The invented names carry the oracle text of the real cards. */
class ThbChunk07aEffectsTest {
    // CR 508.1 (attacks), 115.3 (another target), 613.4b (base power and toughness, layer 7b), 613.1f (indestructible, layer 6), 611.2a
    @Test
    fun velisaAkroanCaptain() = card(
        name = "Velisa, Akroan Captain",
        cost = "{1}{W}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "3/3",
        text = """
            Vigilance
            Whenever Velisa attacks, untap another target creature you control. Until end of turn, that creature has base power and toughness 4/4 and gains indestructible.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, untapIt(target("creature")),
            untilEndOfTurn(target("creature"), Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Indestructible)),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 614.1c (enters tapped), 605.1a (mana ability), 700.5 (devotion to the chosen colour), 106.1
    @Test
    fun starfallLotus() = card(
        name = "Starfall Lotus",
        cost = "{4}",
        type = "Legendary Artifact",
        text = """
            Starfall Lotus enters tapped.
            {T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color. (Your devotion to a color is the number of mana symbols of that color in the mana costs of permanents you control.)
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            add(ManaKind.Choose(Value.DevotionTo(listOf(ColorRef.Chosen("color")), Players.You), listOf(ColorRef.Chosen("color"))))),
    )

    // CR 603.4 (intervening if), 603.10a (the creature that died as it last existed, with what was attached to it), 303.4
    @Test
    fun auraMourner() = card(
        name = "Aura Mourner",
        cost = "{2}{W}",
        type = "Enchantment Creature — Human Cleric",
        pt = "2/3",
        text = "Whenever a creature dies, if an Aura you controlled was attached to it, return target creature card with mana value 2 or less from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard)), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2)))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.Attached(attachments = and(sub("Aura"), you)))),
    )

    // CR 508.1 (two or more creatures attack), 509.1b (can't block), 511.3 (this combat: until the end of combat step ends)
    @Test
    fun bewilderedCyclops() = card(
        name = "Bewildered Cyclops",
        cost = "{3}{R}",
        type = "Creature — Cyclops",
        pt = "4/4",
        text = """
            Reach
            Whenever two or more creatures your opponents control attack, this creature can't block this combat.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(Trigger.On(listOf(EventPattern.Attack(and(creature, opponents))), oneOrMore = true, atLeast = 2),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantBlock(ObjectFilter.Any)), Affected.Objects(Objects.Self), Duration.EndOfCombat))),
    )

    // CR 607.2a (the exiled card, linked abilities), 101.2 (can't cast), 201.2 (same name), 400.7
    @Test
    fun phobetorsErasure() = card(
        name = "Phobetor's Erasure",
        cost = "{2}{U}{U}",
        type = "Enchantment",
        text = """
            Flash
            When this enchantment enters, exile target spell.
            Your opponents can't cast spells with the same name as the exiled card.
            When this enchantment leaves the battlefield, return the exiled card to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, move(target("spell"), Zone.Exile, postBind = "exiled"), Step.Do(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("spell", spellFilter))),
        playerStatic(Mechanic.CantCast(and(spellFilter, ObjectFilter.SameNameAs(Objects.Where(Objects.Remembered("exiled"), ObjectFilter.InZone(Zone.Exile))))), players = Players.Each(PlayerFilter.Opponent)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), move(Objects.Remembered("exiled"), Zone.Hand)),
    )

    // CR 714.2 (chapters), 601.2f (cost increase), 611.2a (until your next turn), 608.2d (the controller chooses the kind of counter), 122.1
    @Test
    fun velisaConquersTheGrave() = card(
        name = "Velisa Conquers the Grave",
        cost = "{3}{W}{W}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Exile target permanent an opponent controls with mana value 3 or greater.
            II — Noncreature spells your opponents cast cost {2} more to cast until your next turn.
            III — Return target creature or planeswalker card from your graveyard to the battlefield. Put a +1/+1 counter or a loyalty counter on it.
        """,
    ) parsesTo abilities(
        chapter(1, move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(permanentFilter, opponents, manaValue(Comparison.AtLeast, 3))))),
        chapter(2, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CostChange(and(not(creature), spellFilter, opponents),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))), null, Duration.UntilYourNextTurn))),
        chapter(3, move(target("card"), Zone.Battlefield, postBind = "returned"),
            Step.Choose(Choice.Option(listOf("a +1/+1 counter", "a loyalty counter")), bind = "counter", chooser = Players.You),
            ifThen(Condition.Chose("counter", "a +1/+1 counter"), counters(Objects.Bound("returned")),
                otherwise = listOf(counters(Objects.Bound("returned"), kind = CounterKind.Loyalty))),
            targets = listOf(slot("card", inYourGraveyard(or(creature, ObjectFilter.Type(CardType.Planeswalker)))))),
    )

    // CR 608.2d, 122.1: the same target for either kind of counter (one target slot)
    @Test
    fun forgePlater() = card(
        name = "Forge Plater",
        cost = "{R}",
        type = "Creature — Dwarf",
        pt = "0/2",
        text = "{R}, {T}, Discard a card: Put a +0/+1 counter or a +1/+0 counter on target creature.",
    ) parsesTo abilities(
        activated(cost(mana("{R}"), tap, discardACard),
            Step.Choose(Choice.Option(listOf("a +0/+1 counter", "a +1/+0 counter")), bind = "counter", chooser = Players.You),
            ifThen(Condition.Chose("counter", "a +0/+1 counter"), counters(target("creature"), kind = CounterKind.PowerToughness(0, 1)),
                otherwise = listOf(counters(target("creature"), kind = CounterKind.PowerToughness(1, 0)))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f (cost reduction), 101.2 (can't be countered), 202.3 (mana value)
    // cr 50, CR 601.2i, 707.10: "spells you cast" are the ones you cast, copies not among them
    @Test
    fun vrynnTheSuddenGale() = card(
        name = "Vrynn, the Sudden Gale",
        cost = "{3}{U}{U}",
        type = "Legendary Creature — Elemental Giant",
        pt = "4/5",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Flying
            Spells you cast with mana value 5 or greater cost {1} less to cast and can't be countered.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        static(Mechanic.CostChange(and(spellFilter, you, manaValue(Comparison.AtLeast, 5)), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(spellFilter, ObjectFilter.WasCast(by = PlayerFilter.You), manaValue(Comparison.AtLeast, 5)))),
    )

    // CR 701.20a (reveal), 608.2d (you choose one card: a nonland card from the hand or any card from the graveyard), 406.2, 119.3
    @Test
    fun gnawingRegret() = card(
        name = "Gnawing Regret",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a nonland card from it or a card from their graveyard. Exile that card. You lose 1 life.",
    ) parsesTo abilities(
        run {
            val theirs = ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))
            spell(Step.Do(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), theirs)), bind = "revealed")),
                Step.Choose(Choice.Objects(or(and(inZone(Zone.Hand), nonland), and(inZone(Zone.Graveyard), cardFilter)), n(1), n(1),
                    from = Objects.Union(listOf(Objects.Bound("revealed"), Objects.Each(and(inZone(Zone.Graveyard), theirs))))),
                    bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
                loseLife(1),
                targets = listOf(targetOpponent))
        },
    )
}
