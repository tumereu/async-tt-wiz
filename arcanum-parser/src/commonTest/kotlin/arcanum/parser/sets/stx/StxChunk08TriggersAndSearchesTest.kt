package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk08TriggersAndSearchesTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val instantOrSorcerySpell: ObjectFilter = and(instantOrSorcery, spellFilter)
    private val thatAbility: Objects = Objects.EventObject(EventRole.Object)
    private val x: Value = Value.Announced("X")

    // CR 510.2, 603.2c: X is the damage of the event that triggered it; CR 115.1: the target's mana value checked as it is chosen
    @Test
    fun venerableWarsinger() = card(
        name = "Elder Battlecantor",
        cost = "{1}{R}{W}",
        type = "Creature — Spirit Cleric",
        pt = "3/3",
        text = """
            Vigilance, trample
            Whenever this creature deals combat damage to a player, you may return target creature card with mana value X or less from your graveyard to the battlefield, where X is the amount of damage this creature dealt to that player.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Trample,
        triggered(combatDamageToAPlayer, Step.May(listOf(move(target("card"), Zone.Battlefield)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(creature, ObjectFilter.ManaValue(Comparison.AtMost, Value.EventAmount))))),
    )

    // CR 608.2h: each keyword's condition is checked as the ability resolves
    // hou chunk 06: the keyword abilities creatures you control have then, each as it is (a "hexproof from" or trample over planeswalkers variant
    // is gained as that variant, CR 702.11d, 702.19c), kept whatever happens to them later (CR 611.2c)
    @Test
    fun thunderousOrator() = card(
        name = "Booming Lecturer",
        cost = "{1}{W}",
        type = "Creature — Kor Wizard",
        pt = "2/2",
        text = """
            Vigilance
            Whenever this creature attacks, it gains flying until end of turn if you control a creature with flying. The same is true for first strike, double strike, deathtouch, indestructible, lifelink, menace, and trample.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, doing(Effect.ApplyMechanics(listOf(Mechanic.GainAbilitiesOf(Objects.Each(and(creature, you)),
            onlyKeywords = listOf(Keyword.Flying, Keyword.FirstStrike, Keyword.DoubleStrike, Keyword.Deathtouch, Keyword.Indestructible, Keyword.Lifelink,
                Keyword.Menace, Keyword.Trample, Keyword.TrampleOverPlaneswalkers), asResolved = true)),
            Affected.Objects(Objects.Self), Duration.EndOfTurn))),
    )

    // CR 601.2b: X announced; CR 701.23a: both zones are searched, the library shuffled; an opponent of your choice chooses; the rest leave before the shuffle
    @Test
    fun ecologicalAppreciation() = card(
        name = "Biome Survey",
        cost = "{X}{2}{G}",
        type = "Sorcery",
        text = "Search your library and graveyard for up to four creature cards with different names that each have mana value X or less and reveal them. An opponent chooses two of those cards. Shuffle the chosen cards into your library and put the rest onto the battlefield. Exile Biome Survey.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Search(Players.You, and(creature, ObjectFilter.ManaValue(Comparison.AtMost, x)), max = n(4), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), differentNames = true, bind = "found", searcher = Players.You, min = n(0))),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(2), n(2), from = Objects.Bound("found")), bind = "chosen", chooser = Players.Each(PlayerFilter.Opponent)),
            move(Objects.Except(Objects.Bound("found"), Objects.Bound("chosen")), Zone.Battlefield),
            move(Objects.Bound("chosen"), Zone.Library),
            shuffle,
            move(Objects.Self, Zone.Exile),
            announced = listOf("X"),
        ),
    )

    // CR 608.2h: the countered spell's name and controller as it last existed; CR 701.23a: the searching player is you
    @Test
    fun testOfTalents(): Unit {
        val countered = Objects.Bound("countered spell")
        val player = Players.ControllerOf(countered)
        val zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library)
        val all = Value.Count(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.OwnedBy(PlayerFilter.Is(player)), ObjectFilter.Or(zones.map { inZone(it) })))))
        card(
            name = "Trial of Gifts",
            cost = "{1}{U}",
            type = "Instant",
            text = "Counter target instant or sorcery spell. Search its controller's graveyard, hand, and library for any number of cards with the same name as that spell and exile them. That player shuffles, then draws a card for each card exiled from their hand this way.",
        ) parsesTo abilities(
            spell(
                Step.Bind(target("spell"), "countered spell"),
                Step.Do(Effect.Counter(target("spell"))),
                Step.Do(Effect.Search(player, ObjectFilter.SameNameAs(countered), max = all, zones = zones, bind = "found", searcher = Players.You, min = n(0))),
                Step.Bind(Objects.Where(Objects.Bound("found"), inZone(Zone.Hand)), "from hand"),
                Step.Do(Effect.Move(Objects.Bound("found"), arcanum.api.Destination(Zone.Exile), preBind = "exiled", arrivedOnly = true)),
                Step.Do(Effect.Shuffle(player)),
                Step.Do(Effect.Draw(player, Value.Count(Objects.Where(Objects.Bound("from hand"), ObjectFilter.Is(Objects.Bound("exiled")))))),
                targets = listOf(slot("spell", instantOrSorcerySpell)),
            ),
        )
    }

    // CR 605.1a: mana abilities don't trigger it; CR 606.3: loyalty abilities are planeswalkers' activated abilities
    @Test
    fun flamescrollCelebrant() = cardFaces(
        Layout.ModalDoubleFaced,
        card(
            name = "Pyrescript Reveler", cost = "{1}{R}", type = "Creature — Human Shaman", pt = "2/1",
            text = """
                Whenever an opponent activates an ability that isn't a mana ability, this creature deals 1 damage to that player.
                {1}{R}: This creature gets +2/+0 until end of turn.
            """,
        ) to abilities(
            triggered(on(EventPattern.Activate(ObjectFilter.Any, PlayerFilter.Opponent)), damage(1, Recipients(players = Players.EventPlayer))),
            activated(cost(mana("{1}{R}")), pump(Objects.Self, 2, 0)),
        ),
        card(
            name = "Hush the Hall", cost = "{W}{W}", type = "Instant",
            text = """
                Your opponents can't cast spells or activate planeswalkers' loyalty abilities this turn.
                Exile Hush the Hall.
            """,
        ) to abilities(
            spell(
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantCast(spellFilter),
                    Mechanic.CantActivate(ObjectFilter.AbilityOf(kind = AbilityKind.Loyalty, source = planeswalker))),
                    Affected.Players(Players.Each(PlayerFilter.Opponent)), Duration.EndOfTurn)),
                move(Objects.Self, Zone.Exile),
            ),
        ),
    )

    // CR 508.1b, 508.3d: once for the attack declaration; CR 701.9a: the card the discard moved; CR 603.7b: the delayed trigger happens once
    @Test
    fun milaCraftyCompanion(): Unit {
        val returned = Objects.Bound("returned")
        val yourPlaneswalkers = and(planeswalker, you)
        cardFaces(
            Layout.ModalDoubleFaced,
            card(
                name = "Tova, Cunning Familiar", cost = "{1}{W}{W}", type = "Legendary Creature — Fox", pt = "2/3",
                text = """
                    Whenever an opponent attacks one or more planeswalkers you control, put a loyalty counter on each planeswalker you control.
                    Whenever a permanent you control becomes the target of a spell or ability an opponent controls, you may draw a card.
                """,
            ) to abilities(
                triggered(Trigger.On(EventPattern.Attack(opponents, target = RecipientFilter(objects = yourPlaneswalkers)), oneOrMore = true),
                    counters(Objects.Each(yourPlaneswalkers), 1, CounterKind.Loyalty)),
                triggered(on(EventPattern.BecomesTarget(and(permanentFilter, you), opponents)), Step.May(listOf(draw(1)), Players.You)),
            ),
            card(
                name = "Rakka, Errant Partner", cost = "{4}{R}{R}", type = "Legendary Planeswalker — Lukka", loyalty = "5",
                text = """
                    [+1]: You may discard a card. If you do, draw a card. If a creature card was discarded this way, draw two cards instead.
                    [−2]: Return target creature card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of your next upkeep.
                    [−7]: You get an emblem with "Whenever a creature you control enters, it deals damage equal to its power to any target."
                """,
            ) to abilities(
                loyalty(1,
                    Step.Pay(cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)), postBind = "discarded")), payer = Players.You, bind = "paid"),
                    ifThen(Condition.Did("paid"),
                        ifThen(Condition.Compare(Value.Count(Objects.Where(Objects.Bound("discarded"), creature)), Comparison.AtLeast, n(1)), draw(2),
                            otherwise = listOf(draw(1))))),
                loyalty(-2,
                    move(target("card"), Zone.Battlefield, postBind = "returned"),
                    Step.Do(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(returned), Duration.Indefinitely)),
                    Step.Do(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.StepBegins(TurnStep.Upkeep, PlayerFilter.You)),
                        Instructions(steps = listOf(move(returned, Zone.Exile))))),
                    targets = listOf(slot("card", inYourGraveyard(creature)))),
                loyalty(-7, emblem(triggered(enters(creatureYouControl),
                    damage(power(Objects.EventObject(EventRole.After)), toAny, Objects.EventObject(EventRole.After)), targets = listOf(anyTarget)))),
            ),
        )
    }

    // CR 707.10: copying a spell isn't casting it, so both events are named
    @Test
    fun mageHunter() = card(
        name = "Spellstalker Horror",
        cost = "{3}{B}",
        type = "Creature — Horror",
        pt = "3/4",
        text = "Whenever an opponent casts or copies an instant or sorcery spell, they lose 1 life.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(instantOrSorcerySpell, PlayerFilter.Opponent), EventPattern.Copy(instantOrSorcerySpell, PlayerFilter.Opponent))),
            loseLife(1, Players.EventPlayer)),
    )

    // CR 115.7: every target of the spell is this creature; CR 707.10c: new targets for the copy
    @Test
    fun reflectiveGolem() = card(
        name = "Mirrorplate Golem",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "2/3",
        text = "Whenever you cast an instant or sorcery spell that targets only this creature, you may pay {2}. If you do, copy that spell. You may choose new targets for the copy.",
    ) parsesTo abilities(
        triggered(youCast(and(instantOrSorcerySpell, ObjectFilter.SingleTarget(ObjectFilter.Is(Objects.Self), distinct = true /* reaudit cr 05: CR 115.9c */))),
            Step.Pay(cost(mana("{2}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.Do(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))),
    )

    // CR 601.2b, 603.12: the reflexive trigger as the cost is paid, one copy for each creature sacrificed; CR 707.10: copies aren't cast
    @Test
    fun plumbTheForbidden(): Unit {
        val name = KeywordExpansions.ADDITIONAL_COST_SACRIFICED
        val sacrificed = Value.Count(Objects.Bound(name))
        card(
            name = "Delve the Taboo",
            cost = "{1}{B}",
            type = "Instant",
            text = """
                As an additional cost to cast this spell, you may sacrifice one or more creatures. When you do, copy this spell for each creature sacrificed this way.
                You draw a card and lose 1 life.
            """,
        ) parsesTo abilities(
            static(Mechanic.AdditionalCost(cost = cost(CostPart.Sacrifice(CostObjects.Choose(creature, count = null), preBind = name)))),
            Ability.Triggered(on(EventPattern.Cast(ObjectFilter.Is(Objects.Self), by = PlayerFilter.Any)),
                Instructions(steps = listOf(Step.Repeat(sacrificed, listOf(Step.Do(Effect.CopySpell(Objects.Self, Players.You, newTargets = false)))))),
                interveningIf = Condition.Compare(sacrificed, Comparison.AtLeast, n(1))),
            spell(draw(1), loseLife(1)),
        )
    }

    // CR 603.7b, 603.7c: a delayed trigger about the target, for this turn; CR 700.4: "dies" is put into a graveyard from the battlefield
    @Test
    fun devouringTendrils() = card(
        name = "Gnawing Vines",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Target creature you control deals damage equal to its power to target creature or planeswalker you don't control. When the permanent you don't control dies this turn, you gain 2 life.",
    ) parsesTo abilities(
        spell(
            damage(power(target("creature")), toObjects(target("permanent")), target("creature")),
            Step.Do(Effect.CreateDelayedTrigger(on(EventPattern.ZoneChange(ObjectFilter.Is(target("permanent")), from = Zone.Battlefield, to = Zone.Graveyard)),
                Instructions(steps = listOf(gainLife(2))), duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creatureYouControl),
                slot("permanent", and(or(creature, planeswalker), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
        ),
    )

    // CR 603.2: any triggered ability a permanent entering triggers; CR 118.12a: countered unless its controller pays
    @Test
    fun strictProctor() = card(
        name = "Stern Invigilator",
        cost = "{1}{W}",
        type = "Creature — Spirit Cleric",
        pt = "1/3",
        text = """
            Flying
            Whenever a permanent entering causes a triggered ability to trigger, counter that ability unless its controller pays {2}.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.AbilityTriggers(ObjectFilter.Any, cause = EventPattern.ZoneChange(permanentFilter, to = Zone.Battlefield))),
            Step.Pay(cost(mana("{2}")), payer = Players.ControllerOf(thatAbility), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Counter(thatAbility)))),
    )

    // CR 603.2c: once for all the cards put into exile at once, from any zone; CR 603.4: only during your turn
    @Test
    fun stonebindersFamiliar() = card(
        name = "Rockwarden's Pup",
        cost = "{W}",
        type = "Creature — Spirit Dog",
        pt = "1/1",
        text = "Whenever one or more cards are put into exile during your turn, put a +1/+1 counter on this creature. This ability triggers only once each turn.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(cardFilter, to = Zone.Exile)), oneOrMore = true), counters(Objects.Self, 1),
            perTurn = 1, triggersOnlyIf = Condition.YourTurn),
    )
}
