package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 08b: a creature shrinking for each card in the opponents' hands, a pump for an enchanted or enchantment creature, a Saga forcing
 * attacks and making tapped creatures hurt themselves, a blocking restriction for sea monsters, a pile split by a target opponent, a tax on
 * opponents' loyalty abilities and escape for every nonland card in the graveyard. The invented names carry the oracle text of the real
 * cards. */
class ThbChunk08bEffectsTest {
    // CR 613.4c (a P/T change in layer 7c, counted continuously: every opponent's hand together); CR 503.1a + 701.9a (each player discards)
    @Test
    fun enemyOfInsight() = card(
        name = "Enemy of Insight",
        cost = "{5}{B}",
        type = "Enchantment Creature — Demon",
        pt = "5/5",
        text = """
            Flying
            This creature gets -1/-1 for each card in your opponents' hands.
            At the beginning of your upkeep, each player discards a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.ModifyPowerToughness(Value.Times(Value.HandSize(Players.Each(PlayerFilter.Opponent)), -1),
            Value.Times(Value.HandSize(Players.Each(PlayerFilter.Opponent)), -1))),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), discard(1, Players.Each(PlayerFilter.Any))),
    )

    // CR 303.4 (an enchanted creature: one with an Aura attached), 115.1 (the target), 611.2c (until end of turn)
    @Test
    fun nyxProclaimer() = card(
        name = "Nyx Proclaimer",
        cost = "{2}{G}",
        type = "Enchantment Creature — Centaur Shaman",
        pt = "2/3",
        text = "At the beginning of combat on your turn, target enchanted creature or enchantment creature you control gets +1/+1 and gains trample until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, pump(target("permanent"), 1, 1, has(Keyword.Trample)),
            targets = listOf(slot("permanent", and(or(and(creature, ObjectFilter.Attached(attachments = sub("Aura"))), and(enchantment, creature)), you)))),
    )

    // CR 714.2b (chapter abilities); 611.2b (control for as long as the Saga remains); 611.2c + 508.1d (an attack requirement on every
    // creature an opponent controls while it lasts); 120.3 (each tapped creature damages itself, all at once, CR 608.2f)
    @Test
    fun theAkroanSiege() = card(
        name = "The Akroan Siege",
        cost = "{3}{R}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Gain control of target creature for as long as this Saga remains on the battlefield.
            II — Until your next turn, creatures your opponents control attack each combat if able.
            III — Each tapped creature deals damage to itself equal to its power.
        """,
    ) parsesTo abilities(
        chapter(1, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")),
            Duration.AsLongAs(arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Battlefield))))), targets = listOf(slot("creature", creature))),
        chapter(2, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.MustAttack()), Affected.Objects(Objects.Each(and(creature, opponents))),
            Duration.UntilYourNextTurn))),
        chapter(3, Step.ForEach(Each.Objects(Objects.Each(and(tapped, creature))), bind = "source", together = true, steps = listOf(
            damage(power(Objects.Bound("source")), toObjects(Objects.Bound("source")), source = Objects.Bound("source"))))),
    )

    // CR 509.1b (a blocking restriction on each of the creatures, blockers judged by their subtypes)
    @Test
    fun serpentOfTheDeepGulf() = card(
        name = "Serpent of the Deep Gulf",
        cost = "{4}{U}{U}",
        type = "Enchantment Creature — Serpent",
        pt = "6/6",
        text = "Krakens, Leviathans, Octopuses, and Serpents you control can't be blocked except by Krakens, Leviathans, Octopuses, and Serpents.",
    ) parsesTo abilities(
        static(Mechanic.CanBeBlockedOnlyBy(or(sub("Kraken"), sub("Leviathan"), sub("Octopus"), sub("Serpent"))),
            affects = Objects.Each(and(or(sub("Kraken"), sub("Leviathan"), sub("Octopus"), sub("Serpent")), you))),
    )

    // CR 700.3 (piles: the target opponent separates them, one face down), 115.1 (the target); you choose which pile goes to your hand
    @Test
    fun atrixOracleOfHalfLies() = card(
        name = "Atrix, Oracle of Half-Lies",
        cost = "{2}{U}{B}",
        type = "Legendary Creature — Human Advisor",
        pt = "3/2",
        text = """
            Menace
            When Atrix enters, target opponent looks at the top three cards of your library and separates them into a face-down pile and a face-up pile. Put one pile into your hand and the other into your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        whenThisEnters(
            Step.Do(Effect.SeparatePiles(Objects.LibraryCards(Players.You, n(3), fromTop = true), separator = Players.Target("opponent"),
                chooser = Players.You, chosenBind = "chosen", otherBind = "other", faceDownPile = true)),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Bound("other"), Zone.Graveyard),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 601.2f + 602.2b (a cost increase on activating), 606.3 (loyalty abilities)
    @Test
    fun eidolonOfHindrance() = card(
        name = "Eidolon of Hindrance",
        cost = "{1}{W}",
        type = "Enchantment Creature — Spirit",
        pt = "2/1",
        text = """
            First strike
            Loyalty abilities of planeswalkers your opponents control cost {1} more to activate.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(Mechanic.CostChange(ObjectFilter.AbilityOf(kind = AbilityKind.Loyalty, source = and(ObjectFilter.Type(CardType.Planeswalker), opponents)),
            CostChange.More(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 702.138a (escape: cast from the graveyard for its escape cost), 118.9 (the card's own mana cost plus the exile); CR 513.1a (the
    // end step trigger)
    @Test
    fun underworldRupture() = card(
        name = "Underworld Rupture",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            Each nonland card in your graveyard has escape. The escape cost is equal to the card's mana cost plus exile three other cards from your graveyard. (You may cast cards from your graveyard for their escape cost.)
            At the beginning of the end step, sacrifice this enchantment.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Escape(cost(CostPart.ItsManaCost,
            CostPart.Exile(CostObjects.Choose(and(another, cardFilter), count = n(3)), from = Zone.Graveyard)))),
            affects = Objects.Each(and(not(land), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You))),
    )
}
