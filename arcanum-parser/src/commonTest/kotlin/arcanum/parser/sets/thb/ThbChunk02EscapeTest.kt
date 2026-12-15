package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Escape cards (chunk 02). The invented names carry the oracle text of the real cards. */
class ThbChunk02EscapeTest {
    /** "Escape—[cost], Exile [n] other cards from your graveyard." (CR 702.138a) */
    private fun escape(cost: String, exile: Int) =
        Keyword.Escape(Cost(listOf(mana(cost), CostPart.Exile(CostObjects.Choose(and(another, cardFilter), count = n(exile)), from = Zone.Graveyard))))

    /** "This creature escapes with [counters]": only if it escaped (CR 702.138c) it enters with them (CR 614.1c). */
    private fun escapesWith(amount: Int) = Ability.Static(
        mechanics = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(amount))))),
        condition = Condition.Paid(Keyword.Escape.Kind, times = 1, of = Objects.Self),
        affects = Affected.Objects(Objects.Self),
    )

    private fun eachOpponentSacrifices(filter: ObjectFilter) = Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
        Step.Choose(Choice.Objects(and(filter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
            bind = "sacrificed", chooser = Players.Bound("opponent")),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed")))), together = true)
    private val cardInAGraveyard = and(cardFilter, inZone(Zone.Graveyard))
    private fun exileTargetCard() = move(target("card"), Zone.Exile, postBind = "exiled")
    private val escaped = Condition.Paid(Keyword.Escape.Kind, times = 1, of = Objects.Self)
    private val eachOpponent = Players.Each(PlayerFilter.Opponent)

    // CR 702.138c: "unless it escaped"; CR 701.9b, 608.2c: each opponent's own discard is judged
    @Test
    fun marraxTitanOfHollowHunger() = card(
        name = "Marrax, Titan of Hollow Hunger",
        cost = "{B}{R}",
        type = "Legendary Creature — Elder Giant",
        pt = "6/6",
        text = """
            When Marrax enters, sacrifice it unless it escaped.
            Whenever Marrax enters or attacks, each opponent discards a card, then each opponent who didn't discard a nonland card this way loses 3 life.
            Escape—{B}{B}{R}{R}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, ifThen(Condition.Not(escaped), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You)))),
        triggered(entersOrAttacksSelf,
            Step.Do(Effect.Discard(eachOpponent, n(1), ObjectFilter.Any, preBind = "discarded")),
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                Value.Count(Objects.Where(Objects.Bound("discarded"), and(nonland, ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))))),
                Comparison.Less, n(1)))))), n(3)))),
        escape("{B}{B}{R}{R}", 5),
    )

    // CR 702.138c: "when it enters this way" is a trigger only if it escaped; CR 701.21a: each opponent sacrifices their own choice
    @Test
    fun serpentBroodOfOrsa() = card(
        name = "Serpent Brood of Orsa",
        cost = "{3}{B}",
        type = "Creature — Gorgon",
        pt = "3/4",
        text = """
            Escape—{5}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with two +1/+1 counters on it. When it enters this way, each opponent sacrifices a non-Gorgon creature of their choice.
        """,
    ) parsesTo abilities(
        escape("{5}{B}", 3),
        escapesWith(2),
        triggered(entersSelf, eachOpponentSacrifices(and(not(sub("Gorgon")), creature)), interveningIf = escaped),
    )

    // CR 702.138c, 614.1c: six counters, or twelve if it escaped; CR 615.5: the prevented damage is removed as counters; CR 701.14a: fight
    @Test
    fun hydraxUnfettered() = card(
        name = "Hydrax, Unfettered",
        cost = "{2}{B}{G}",
        type = "Legendary Creature — Zombie Hydra",
        pt = "0/0",
        text = """
            Hydrax enters with six +1/+1 counters on it. It escapes with twelve +1/+1 counters on it instead.
            If damage would be dealt to Hydrax while it has a +1/+1 counter on it, prevent that damage and remove that many +1/+1 counters from it.
            {1}{B}{G}: Hydrax fights another target creature.
            Escape—{4}{B}{G}, Exile six other cards from your graveyard.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(6))))), condition = Condition.Not(escaped), affects = Affected.Objects(Objects.Self)),
        escapesWith(12),
        Ability.Static(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))),
            additional = Instructions(steps = listOf(Step.Do(Effect.RemoveCounters(Objects.Self, p1p1, Value.EventAmount)))))),
            condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1)), affects = Affected.Objects(Objects.Self)),
        activated(manaCost("{1}{B}{G}"), Step.Do(Effect.Fight(Objects.Self, target("creature"))),
            targets = listOf(slot("creature", and(another, creature)))),
        escape("{4}{B}{G}", 6),
    )

    // CR 120.3 (damage from its power), 702.9a (flying), 702.17a (reach)
    @Test
    fun rafterWeaver() = card(
        name = "Rafter Weaver",
        cost = "{G}",
        type = "Creature — Spider",
        pt = "1/2",
        text = """
            Reach
            When this creature enters, it deals damage equal to its power to target creature with flying an opponent controls.
            Escape—{3}{G}{G}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with three +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf, damage(power(Objects.Self), toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind), opponents)))),
        escape("{3}{G}{G}", 4),
        escapesWith(3),
    )

    // CR 400.7j: "it" is the exiled card; CR 608.2c: otherwise is the card not being a creature card
    @Test
    fun clingToAshes() = card(
        name = "Cling to Ashes",
        cost = "{B}",
        type = "Instant",
        text = """
            Exile target card from a graveyard. If it was a creature card, you gain 3 life. Otherwise, you draw a card.
            Escape—{3}{B}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(exileTargetCard(),
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), creature), gainLife(3), otherwise = listOf(draw(1))),
            targets = listOf(slot("card", cardInAGraveyard))),
        escape("{3}{B}", 5),
    )

    // CR 606.4 (loyalty abilities), 111.1 (tokens), 119.1 (gain life), 702.138a (escape)
    @Test
    fun ilmaraDawnsFoe() = card(
        name = "Ilmara, Dawn's Foe",
        cost = "{2}{W}{W}",
        type = "Legendary Planeswalker — Ilmara",
        loyalty = "5",
        text = """
            [−1]: Up to two target creatures you control each get +2/+1 until end of turn.
            [−2]: Create two 1/1 white Human Soldier creature tokens.
            [−3]: You gain 5 life.
            Escape—{4}{W}{W}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        loyalty(-1, pump(Objects.Target("creatures"), 2, 1), targets = listOf(slot("creatures", and(creature, you), min = 0, max = 2))),
        loyalty(-2, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1), n(2))),
        loyalty(-3, gainLife(5)),
        escape("{4}{W}{W}", 4),
    )

    // CR 119.3 (lose life), 701.21a
    @Test
    fun fruitOfCalmerus() = card(
        name = "Fruit of Calmerus",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Target player loses 2 life.
            Escape—{3}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(loseLife(2, Players.Target("player")), targets = listOf(targetPlayer)),
        escape("{3}{B}", 3),
    )

    // CR 702.138a
    @Test
    fun glimpseOfDaybreak() = card(
        name = "Glimpse of Daybreak",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Draw a card.
            Escape—{2}{U}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(draw(1)),
        escape("{2}{U}", 5),
    )

    // CR 702.138c, 614.1c
    @Test
    fun foulChimera() = card(
        name = "Foul Chimera",
        cost = "{2}{G}",
        type = "Creature — Chimera",
        pt = "4/1",
        text = """
            Escape—{4}{G}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        escape("{4}{G}", 3),
        escapesWith(1),
    )

    // CR 701.9a (discard your hand), 702.138c
    @Test
    fun oxOfBrindle() = card(
        name = "Ox of Brindle",
        cost = "{3}{R}{R}",
        type = "Creature — Ox",
        pt = "4/2",
        text = """
            When this creature enters, discard your hand, then draw three cards.
            Escape—{R}{R}, Exile eight other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        whenThisEnters(
            Step.Do(Effect.Discard(Players.You, objects = Objects.Each(allOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
                count = n(1), filter = ObjectFilter.Any)),
            drawCards(3),
        ),
        escape("{R}{R}", 8),
        escapesWith(1),
    )

    // CR 702.138c, 613.4c (+2/+0 until end of turn)
    @Test
    fun phoenixOfCinders() = card(
        name = "Phoenix of Cinders",
        cost = "{1}{R}{R}",
        type = "Creature — Phoenix",
        pt = "2/2",
        text = """
            Flying, haste
            {2}{R}: This creature gets +2/+0 until end of turn.
            Escape—{2}{R}{R}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        activated(manaCost("{2}{R}"), pump(Objects.Self, 2, 0)),
        escape("{2}{R}{R}", 3),
        escapesWith(1),
    )

    // CR 111.4 (a token's own ability), 702.138a
    @Test
    fun satyrsGuile() = card(
        name = "Satyr's Guile",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Create a 1/1 red Satyr creature token with "This token can't block."
            Escape—{2}{R}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Satyr", listOf(Color.Red), 1, 1, listOf(static(Mechanic.CantBlock(ObjectFilter.Any)))))),
        escape("{2}{R}", 2),
    )

    // CR 502.3 (doesn't untap during the next untap step), 701.26a (tap)
    @Test
    fun slumberOfTheFallen() = card(
        name = "Slumber of the Fallen",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            Escape—{2}{U}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
        escape("{2}{U}", 3),
    )

    // CR 701.17a (mill), 702.138a
    @Test
    fun bitterOblivion() = card(
        name = "Bitter Oblivion",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Target player mills four cards.
            Escape—{3}{U}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        spell(mill(4, players = Players.Target("player")), targets = listOf(targetPlayer)),
        escape("{3}{U}", 4),
    )

    // CR 509.1a (a creature that can't block), 702.138c
    @Test
    fun underhillCharger() = card(
        name = "Underhill Charger",
        cost = "{2}{B}",
        type = "Creature — Nightmare Horse",
        pt = "3/3",
        text = """
            This creature can't block.
            Escape—{4}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        escape("{4}{B}", 3),
        escapesWith(2),
    )

    // CR 508.1d (a requirement to attack), 702.138c
    @Test
    fun underhillRager() = card(
        name = "Underhill Rager",
        cost = "{1}{R}",
        type = "Creature — Elemental Dog",
        pt = "3/1",
        text = """
            This creature attacks each combat if able.
            Escape—{3}{R}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
        escape("{3}{R}", 3),
        escapesWith(1),
    )

    // CR 702.138c: "unless it escaped"; CR 119.1, 121.1, 400.7 (put onto the battlefield from hand)
    @Test
    fun kuroTitanOfWildWrath() = card(
        name = "Kuro, Titan of Wild Wrath",
        cost = "{1}{G}{U}",
        type = "Legendary Creature — Elder Giant",
        pt = "6/6",
        text = """
            When Kuro enters, sacrifice it unless it escaped.
            Whenever Kuro enters or attacks, you gain 3 life and draw a card, then you may put a land card from your hand onto the battlefield.
            Escape—{G}{G}{U}{U}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, ifThen(Condition.Not(escaped), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You)))),
        triggered(entersOrAttacksSelf, gainLife(3), draw(1),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
        escape("{G}{G}{U}{U}", 5),
    )

    // CR 702.138c, 614.1c
    @Test
    fun gluttonousTyphoon() = card(
        name = "Gluttonous Typhoon",
        cost = "{2}{G}{G}",
        type = "Creature — Snake Beast",
        pt = "4/4",
        text = """
            Escape—{5}{G}{G}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with three +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        escape("{5}{G}{G}", 4),
        escapesWith(3),
    )

    // CR 111.1 (a token), 701.22a (scry), 701.21a (sacrifice as a cost), 702.138c
    @Test
    fun griefStrider() = card(
        name = "Grief Strider",
        cost = "{2}{B}",
        type = "Creature — Horror",
        pt = "3/2",
        text = """
            When this creature enters, create a 0/1 white Goat creature token.
            Sacrifice another creature: Scry 1.
            Escape—{3}{B}{B}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
            This creature escapes with two +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Goat", listOf(Color.White), 0, 1))),
        activated(cost(sacrificeA(and(another, creature))), scry(1)),
        escape("{3}{B}{B}", 4),
        escapesWith(2),
    )
}
